import re
from contextlib import asynccontextmanager
from datetime import date, datetime, timedelta, timezone
from typing import Optional

from fastapi import Depends, FastAPI, File, Form, HTTPException, UploadFile
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import FileResponse

from . import auth, placement, rag
from .db import DATA_DIR, get_store, new_id
from .models import *  # noqa

@asynccontextmanager
async def lifespan(_app):
    AVATAR_DIR.mkdir(parents=True, exist_ok=True)
    UPLOAD_DIR.mkdir(parents=True, exist_ok=True)
    rag.ingest_local_dir()
    yield


app = FastAPI(title="CampusMate AI", version="1.0.0", lifespan=lifespan)
app.add_middleware(CORSMiddleware, allow_origins=["*"], allow_methods=["*"], allow_headers=["*"])

AVATAR_DIR = DATA_DIR / "avatars"
DOC_DIR = DATA_DIR / "documents"      # drop-in folder, auto-indexed as official handbooks
UPLOAD_DIR = DATA_DIR / "uploads"     # files uploaded through the API (faculty + personal)
MAX_UPLOAD = 15 * 1024 * 1024
DOC_EXTS = (".pdf", ".txt", ".pptx")
DOC_EXT_MSG = "Only PDF, TXT or PPTX files are supported (save old .ppt files as .pptx first)"
ROOMS = {"room_students": "student", "room_faculty": "teacher"}
ROOM_TITLES = {"room_students": "Student Community Hub", "room_faculty": "Faculty Lounge"}


def now() -> str:
    return datetime.now(timezone.utc).isoformat()


@app.get("/health")
def health():
    return {"status": "ok", "store": get_store().kind}


# ---------------------------------------------------------------- auth
def _new_profile(uid: str, email: str, name: str, role: str, pw_hash: Optional[str], photo: Optional[str] = None) -> dict:
    base = {"id": uid, "email": email, "full_name": name, "role": role, "is_profile_completed": False,
            "password_hash": pw_hash, "photo_url": photo, "created_at": now()}
    return base


def _session(user: dict) -> dict:
    return {"token": auth.make_token(user["id"]),
            "user": {**auth.public_user(user), "profile_completion": _completion(user)}}


@app.post("/auth/register")
def register(body: RegisterIn):
    if auth.find_user_by_email(body.email):
        raise HTTPException(409, "Email already registered")
    uid = new_id()
    u = _new_profile(uid, body.email, body.name.strip(), body.role, auth.hash_password(body.password))
    get_store().set(auth.col_for(body.role), uid, u)
    return _session(u)


@app.post("/auth/login")
def login(body: LoginIn):
    u = auth.find_user_by_email(body.email)
    if not u or not u.get("password_hash") or not auth.verify_password(body.password, u["password_hash"]):
        raise HTTPException(401, "Invalid email or password")
    return _session(u)


@app.post("/auth/google")
def google_login(body: GoogleLoginIn):
    """Exchange a Google/Firebase ID token for a CampusMate session. Creates the account on first sign-in."""
    claims = auth.verify_firebase_token(body.id_token)
    if not claims or not claims.get("email"):
        raise HTTPException(401, "Invalid Google token")
    email = claims["email"].lower()
    u = auth.find_user_by_email(email)
    if not u:
        u = _new_profile(claims["uid"], email, claims.get("name") or email.split("@")[0], body.role, None,
                         claims.get("picture"))
        get_store().set(auth.col_for(body.role), u["id"], u)
    return _session(u)


@app.post("/auth/reset-password")
def reset_password(body: ResetIn):
    """Dev-mode reset (production uses Firebase password-reset email)."""
    u = auth.find_user_by_email(body.email)
    if u and body.new_password:
        validate_password(body.new_password)
        get_store().update(auth.col_for(u["role"]), u["id"], {"password_hash": auth.hash_password(body.new_password)})
    return {"ok": True, "message": "If the account exists, a reset has been processed."}


# ---------------------------------------------------------------- profile
STUDENT_REQUIRED = ["full_name", "reg_no", "phone", "university", "degree", "department", "graduation_year", "cgpa"]
TEACHER_REQUIRED = ["full_name", "employee_id", "phone", "designation", "department", "institutional_email"]


def _completion(u: dict) -> int:
    req = STUDENT_REQUIRED if u["role"] == "student" else TEACHER_REQUIRED
    extra = ["skills", "github"] if u["role"] == "student" else ["qualification", "subjects", "experience_years", "cabin"]
    keys = req + extra
    filled = sum(1 for k in keys if u.get(k) not in (None, "", []))
    return round(100 * filled / len(keys))


@app.get("/users/me")
def me(user: dict = Depends(auth.current_user)):
    out = auth.public_user(user)
    out["profile_completion"] = _completion(user)
    return out


@app.patch("/users/me")
def patch_me(body: ProfilePatch, user: dict = Depends(auth.current_user)):
    fields = body.model_dump(exclude_none=True)
    allowed_student = {"full_name", "phone", "department", "reg_no", "dob", "gender", "university", "degree",
                       "specialization", "graduation_year", "cgpa", "backlogs", "reappears", "skills", "languages",
                       "tools", "soft_skills", "preferred_roles", "github", "linkedin", "portfolio"}
    allowed_teacher = {"full_name", "phone", "department", "employee_id", "designation", "institutional_email",
                       "qualification", "research", "experience_years", "subjects", "cabin"}
    allowed = allowed_student if user["role"] == "student" else allowed_teacher
    bad = set(fields) - allowed
    if bad:
        raise HTTPException(422, f"Fields not valid for role {user['role']}: {sorted(bad)}")
    user.update(fields)
    req = STUDENT_REQUIRED if user["role"] == "student" else TEACHER_REQUIRED
    user["is_profile_completed"] = all(user.get(k) not in (None, "") for k in req)
    get_store().set(auth.col_for(user["role"]), user["id"], user)
    return me(user)


@app.post("/users/me/role")
def change_role(body: RoleChangeIn, user: dict = Depends(auth.current_user)):
    """Migrates the profile between students/ and teachers/ collections."""
    if body.role == user["role"]:
        return me(user)
    s = get_store()
    s.delete(auth.col_for(user["role"]), user["id"])
    student_only = {"reg_no", "dob", "gender", "university", "degree", "specialization", "graduation_year", "cgpa",
                    "backlogs", "reappears", "skills", "languages", "tools", "soft_skills", "preferred_roles",
                    "github", "linkedin", "portfolio"}
    teacher_only = {"employee_id", "designation", "institutional_email", "qualification", "research",
                    "experience_years", "subjects", "cabin"}
    drop = student_only if body.role == "teacher" else teacher_only
    user = {k: v for k, v in user.items() if k not in drop}
    user["role"] = body.role
    user["is_profile_completed"] = False
    s.set(auth.col_for(body.role), user["id"], user)
    return me(user)


@app.post("/users/me/photo")
async def upload_photo(file: UploadFile = File(...), user: dict = Depends(auth.current_user)):
    ext = {"image/jpeg": "jpg", "image/png": "png", "image/webp": "webp"}.get(file.content_type or "")
    if not ext:
        raise HTTPException(415, "Only JPG, PNG or WebP allowed")
    data = await file.read()
    if len(data) > 5 * 1024 * 1024:
        raise HTTPException(413, "Image must be 5MB or smaller")
    AVATAR_DIR.mkdir(parents=True, exist_ok=True)
    for old in AVATAR_DIR.glob(f"{user['id']}.*"):
        old.unlink()
    (AVATAR_DIR / f"{user['id']}.{ext}").write_bytes(data)
    user["photo_url"] = f"/users/photo/{user['id']}.{ext}"
    get_store().set(auth.col_for(user["role"]), user["id"], user)
    return {"photo_url": user["photo_url"]}


@app.get("/users/photo/{filename}")
def get_photo(filename: str):
    path = (AVATAR_DIR / filename).resolve()
    if AVATAR_DIR.resolve() not in path.parents or not path.is_file():
        raise HTTPException(404, "Not found")
    mime = {".jpg": "image/jpeg", ".png": "image/png", ".webp": "image/webp"}.get(path.suffix, "application/octet-stream")
    return FileResponse(path, media_type=mime)


# ---------------------------------------------------------------- notifications helper
def display_name(u: dict) -> str:
    return (u.get("full_name") or u.get("email") or "Faculty").strip()


def notify(title: str, body: str, kind: str, audience: str = "student", user_id: Optional[str] = None, by: Optional[str] = None):
    n = {"id": new_id(), "title": title, "body": body, "kind": kind, "audience": audience, "user_id": user_id, "by": by,
         "created_at": now(), "read_by": []}
    get_store().set("notifications", n["id"], n)
    return n


@app.get("/notifications")
def notifications(user: dict = Depends(auth.current_user)):
    s = get_store()
    rows = s.list("notifications", lambda n: n["audience"] in ("all", user["role"]) and n.get("user_id") in (None, user["id"]))
    out = []
    for n in rows:
        out.append({**{k: v for k, v in n.items() if k != "read_by"}, "read": user["id"] in n["read_by"]})
    # deadline reminders: items due tomorrow (1 day before cutoff)
    tomorrow = date.today() + timedelta(days=1)
    if user["role"] == "student":
        for t in s.list("tasks", lambda t: t["user_id"] == user["id"] and t["status"] == "Pending" and t.get("due") and placement.parse_date(t["due"]) == tomorrow):
            out.append({"id": f"due_{t['id']}", "title": "Due tomorrow", "body": t["title"], "kind": "deadline", "read": False, "created_at": now()})
        regs = {r["drive_id"] for r in s.list("registrations", lambda r: r["user_id"] == user["id"])}
        for d in s.list("placement_drives", lambda d: placement.parse_date(d["deadline"]) == tomorrow and d["id"] not in regs):
            out.append({"id": f"drive_{d['id']}", "title": "Registration closes tomorrow", "body": f"{d['company']} - {d['title']}", "kind": "deadline", "read": False, "created_at": now()})
        for nt in s.list("notices", lambda n: n.get("deadline") and placement.parse_date(n["deadline"]) == tomorrow):
            out.append({"id": f"notice_{nt['id']}", "title": "Notice deadline tomorrow", "body": nt["title"], "kind": "deadline", "read": False, "created_at": now()})
    mine = "student_id" if user["role"] == "student" else "teacher_id"
    for m in s.list("meetings", lambda m: m[mine] == user["id"] and m["status"] == "Accepted" and placement.parse_date(m["date"]) == tomorrow):
        who = m["teacher_name"] if user["role"] == "student" else m["student_name"]
        out.append({"id": f"meet_{m['id']}", "title": "Meeting tomorrow", "body": f"{who} at {m['time']}", "kind": "deadline", "read": False, "created_at": now()})
    out.sort(key=lambda n: n["created_at"], reverse=True)
    return {"unread": sum(1 for n in out if not n["read"]), "items": out}


@app.post("/notifications/{nid}/read")
def read_notification(nid: str, user: dict = Depends(auth.current_user)):
    n = get_store().get("notifications", nid)
    if n and user["id"] not in n["read_by"]:
        n["read_by"].append(user["id"])
        get_store().set("notifications", nid, n)
    return {"ok": True}


# ---------------------------------------------------------------- documents
@app.get("/documents")
def list_documents(doc_type: Optional[str] = None, user: dict = Depends(auth.current_user)):
    docs = [rag.public_doc(d) for d in get_store().list("documents") if rag.visible(d, user["role"], user["id"])]
    if doc_type:
        docs = [d for d in docs if d["doc_type"] == doc_type]
    return docs


@app.post("/admin/docs")
async def upload_doc(file: UploadFile = File(...), title: str = Form(""), doc_type: str = Form("study_material"),
                     audience: str = Form("all"), user: dict = Depends(auth.require_teacher)):
    if audience not in ("all", "student", "teacher"):
        raise HTTPException(422, "audience must be all|student|teacher")
    if not (file.filename or "").lower().endswith(DOC_EXTS):
        raise HTTPException(415, DOC_EXT_MSG)
    data = await file.read()
    if len(data) > MAX_UPLOAD:
        raise HTTPException(413, "File must be 15MB or smaller")
    UPLOAD_DIR.mkdir(parents=True, exist_ok=True)
    dest = UPLOAD_DIR / f"{new_id()}_{re.sub(r'[^A-Za-z0-9._-]', '_', file.filename)}"
    dest.write_bytes(data)
    try:
        doc = rag.ingest_file(dest, title or None, doc_type, uploader=user["id"], audience=audience)
        doc["uploader_name"] = display_name(user)
        get_store().set("documents", doc["id"], doc)
    except Exception:
        dest.unlink(missing_ok=True)
        raise HTTPException(422, "Couldn't read this file. Is it a valid PDF, TXT or PPTX?")
    if audience in ("all", "student"):
        notify("New document uploaded", doc["title"], "document", "student", by=display_name(user))
    return rag.public_doc(doc)


@app.post("/documents/personal")
async def upload_personal(file: UploadFile = File(...), title: str = Form(""), user: dict = Depends(auth.current_user)):
    """Any signed-in user can upload a private study file (PDF/TXT) for practice quizzes. Never used by official chat."""
    name = file.filename or ""
    if not name.lower().endswith(DOC_EXTS):
        raise HTTPException(415, DOC_EXT_MSG)
    data = await file.read()
    if len(data) > MAX_UPLOAD:
        raise HTTPException(413, "File must be 15MB or smaller")
    UPLOAD_DIR.mkdir(parents=True, exist_ok=True)
    dest = UPLOAD_DIR / f"{new_id()}_{re.sub(r'[^A-Za-z0-9._-]', '_', name)}"
    dest.write_bytes(data)
    try:
        doc = rag.ingest_file(dest, title.strip() or None, "study_material", uploader=user["id"],
                              audience="private", owner_id=user["id"], require_text=True)
    except ValueError:
        dest.unlink(missing_ok=True)
        raise HTTPException(422, "No readable text found (scanned/image-only files aren't supported)")
    except Exception:
        dest.unlink(missing_ok=True)
        raise HTTPException(422, "Couldn't read this file. Is it a valid PDF, TXT or PPTX?")
    return rag.public_doc(doc)


@app.delete("/documents/{doc_id}")
def delete_personal(doc_id: str, user: dict = Depends(auth.current_user)):
    d = get_store().get("documents", doc_id)
    if not d or d.get("audience") != "private" or d.get("owner_id") != user["id"]:
        raise HTTPException(404, "Document not found")
    get_store().delete("documents", doc_id)
    (UPLOAD_DIR / d["filename"]).unlink(missing_ok=True)
    return {"ok": True}


@app.get("/documents/{doc_id}/pages")
def doc_pages(doc_id: str, user: dict = Depends(auth.current_user)):
    """Readable text of a document, one entry per page/slide, for the in-app reader."""
    d = get_store().get("documents", doc_id)
    if not d or not rag.visible(d, user["role"], user["id"]):
        raise HTTPException(404, "Document not found")
    return {**rag.public_doc(d), "text_pages": [{"page": i + 1, "text": t} for i, t in enumerate(rag.doc_pages(d))]}


@app.get("/documents/{doc_id}/file")
def doc_file(doc_id: str, user: dict = Depends(auth.current_user)):
    d = get_store().get("documents", doc_id)
    if not d or not rag.visible(d, user["role"], user["id"]):
        raise HTTPException(404, "Document not found")
    for base in (UPLOAD_DIR, DOC_DIR):
        path = (base / d["filename"]).resolve()
        if base.resolve() in path.parents and path.is_file():
            return FileResponse(path)
    raise HTTPException(404, "File missing")


@app.delete("/admin/docs/{doc_id}")
def delete_doc(doc_id: str, user: dict = Depends(auth.require_teacher)):
    get_store().delete("documents", doc_id)
    return {"ok": True}


# ---------------------------------------------------------------- chat
@app.post("/chat/ask")
def chat_ask(body: AskIn, user: dict = Depends(auth.current_user)):
    s = get_store()
    chat = s.get("chats", body.session_id) if body.session_id else None
    if chat and chat["user_id"] != user["id"]:
        raise HTTPException(403, "Not your chat")
    if not chat:
        chat = {"id": new_id(), "user_id": user["id"], "title": body.question[:50], "messages": [], "created_at": now()}
    doc_id = body.document_id or chat.get("document_id")
    only = None
    if doc_id:
        only = s.get("documents", doc_id)
        if not only or not rag.visible(only, user["role"], user["id"]):
            raise HTTPException(404, "Attached document not found")
        chat["document_id"], chat["document_title"] = doc_id, only["title"]
    res = rag.answer(body.question, user["role"], only=only)
    chat["messages"] += [{"role": "user", "text": body.question, "at": now()},
                         {"role": "assistant", "text": res["answer"], "sources": res["sources"], "at": now()}]
    s.set("chats", chat["id"], chat)
    return {"session_id": chat["id"], "document_id": chat.get("document_id"), "document_title": chat.get("document_title"), **res}


@app.get("/chat/sessions")
def chat_sessions(user: dict = Depends(auth.current_user)):
    rows = get_store().list("chats", lambda c: c["user_id"] == user["id"])
    rows.sort(key=lambda c: c["created_at"], reverse=True)
    return [{"id": c["id"], "title": c["title"], "created_at": c["created_at"], "count": len(c["messages"]),
             "document_title": c.get("document_title")} for c in rows]


@app.get("/chat/sessions/{sid}")
def chat_get(sid: str, user: dict = Depends(auth.current_user)):
    c = get_store().get("chats", sid)
    if not c or c["user_id"] != user["id"]:
        raise HTTPException(404, "Chat not found")
    return c


@app.delete("/chat/sessions/{sid}")
def chat_delete(sid: str, user: dict = Depends(auth.current_user)):
    c = get_store().get("chats", sid)
    if not c or c["user_id"] != user["id"]:
        raise HTTPException(404, "Chat not found")
    get_store().delete("chats", sid)
    return {"ok": True}


# ---------------------------------------------------------------- placements
def _drive_view(d: dict, student: Optional[dict], reg_ids: set, plans: dict) -> dict:
    out = dict(d)
    out["open"] = placement.deadline_open(d)
    if student is not None:
        ev = placement.evaluate(student, d)
        out.update(eligible=ev["eligible"], reasons=ev["reasons"], registered=d["id"] in reg_ids,
                   readiness=placement.readiness(plans.get(d["id"])))
    return out


@app.get("/placement/drives")
def drives(category: Optional[str] = None, q: Optional[str] = None, user: dict = Depends(auth.current_user)):
    s = get_store()
    student = user if user["role"] == "student" else None
    reg_ids = {r["drive_id"] for r in s.list("registrations", lambda r: r["user_id"] == user["id"])}
    plans = {p["drive_id"]: p for p in s.list("prep_plans", lambda p: p["student_id"] == user["id"])}
    rows = s.list("placement_drives")
    if category and category != "All":
        rows = [d for d in rows if d["category"] == category]
    if q:
        rows = [d for d in rows if q.lower() in (d["company"] + d["title"]).lower()]
    rows.sort(key=lambda d: d["deadline"])
    return [_drive_view(d, student, reg_ids, plans) for d in rows]


@app.post("/placement/drives")
def create_drive(body: DriveIn, user: dict = Depends(auth.require_teacher)):
    if not placement.parse_date(body.deadline):
        raise HTTPException(422, "deadline must be YYYY-MM-DD")
    d = {**body.model_dump(), "id": new_id(), "created_by": user["id"], "created_by_name": display_name(user), "created_at": now()}
    get_store().set("placement_drives", d["id"], d)
    notify("New placement drive", f"{d['company']} - {d['title']} (deadline {d['deadline']})", "drive", "student", by=display_name(user))
    return d


@app.post("/placement/drives/{drive_id}/register")
def register_drive(drive_id: str, user: dict = Depends(auth.require_student)):
    s = get_store()
    d = s.get("placement_drives", drive_id)
    if not d:
        raise HTTPException(404, "Drive not found")
    if not placement.deadline_open(d):
        raise HTTPException(400, "Registration deadline has passed")
    ev = placement.evaluate(user, d)
    if not ev["eligible"]:
        raise HTTPException(403, {"message": "Not eligible", "reasons": ev["reasons"]})
    if s.list("registrations", lambda r: r["user_id"] == user["id"] and r["drive_id"] == drive_id):
        raise HTTPException(409, "Already registered")
    reg = {"id": new_id(), "user_id": user["id"], "drive_id": drive_id, "company": d["company"], "title": d["title"],
           "status": "Confirmed", "applied_on": date.today().isoformat()}
    s.set("registrations", reg["id"], reg)
    plan = placement.build_plan(d, user["id"])
    s.set("prep_plans", f"{user['id']}_{drive_id}", plan)
    return reg


@app.get("/placement/registrations")
def registrations(user: dict = Depends(auth.require_student)):
    rows = get_store().list("registrations", lambda r: r["user_id"] == user["id"])
    return sorted(rows, key=lambda r: r["applied_on"], reverse=True)


@app.get("/placement/drives/{drive_id}/plan")
def get_plan(drive_id: str, user: dict = Depends(auth.require_student)):
    s = get_store()
    plan = s.get("prep_plans", f"{user['id']}_{drive_id}")
    if not plan:
        d = s.get("placement_drives", drive_id)
        if not d:
            raise HTTPException(404, "Drive not found")
        plan = placement.build_plan(d, user["id"])
        s.set("prep_plans", f"{user['id']}_{drive_id}", plan)
    return {**plan, "readiness": placement.readiness(plan)}


@app.post("/placement/drives/{drive_id}/plan/{topic_id}/toggle")
def toggle_topic(drive_id: str, topic_id: str, user: dict = Depends(auth.require_student)):
    s = get_store()
    plan = s.get("prep_plans", f"{user['id']}_{drive_id}")
    if not plan:
        raise HTTPException(404, "Plan not found")
    for t in plan["topics"]:
        if t["id"] == topic_id:
            t["done"] = not t["done"]
            s.set("prep_plans", f"{user['id']}_{drive_id}", plan)
            return {**plan, "readiness": placement.readiness(plan)}
    raise HTTPException(404, "Topic not found")


# ---------------------------------------------------------------- practice
@app.post("/practice/quizzes")
def create_quiz(body: QuizIn, user: dict = Depends(auth.current_user)):
    s = get_store()
    doc = s.get("documents", body.document_id) if body.document_id else None
    if body.document_id and (not doc or not rag.visible(doc, user["role"], user["id"])):
        raise HTTPException(404, "Document not found")
    if not doc:
        raise HTTPException(422, "document_id is required: quizzes are generated from uploaded documents")
    qz = placement.make_quiz(doc, body.topic, body.num_questions, body.difficulty)
    if not qz["questions"]:
        raise HTTPException(422, "Document has too little text to generate questions")
    quiz = {"id": new_id(), "user_id": user["id"], "title": doc["title"], "document_id": doc["id"],
            "difficulty": body.difficulty, **qz, "created_at": now()}
    s.set("quizzes", quiz["id"], quiz)
    return _quiz_public(quiz)


def _quiz_public(q: dict) -> dict:
    return {**{k: v for k, v in q.items() if k != "questions"},
            "questions": [{"id": x["id"], "q": x["q"], "options": x["options"]} for x in q["questions"]]}


@app.get("/practice/quizzes")
def list_quizzes(user: dict = Depends(auth.current_user)):
    rows = get_store().list("quizzes", lambda q: q["user_id"] == user["id"])
    return [{"id": q["id"], "title": q["title"], "difficulty": q["difficulty"], "count": len(q["questions"]),
             "created_at": q["created_at"]} for q in sorted(rows, key=lambda q: q["created_at"], reverse=True)]


@app.get("/practice/quizzes/{qid}")
def get_quiz(qid: str, user: dict = Depends(auth.current_user)):
    q = get_store().get("quizzes", qid)
    if not q or q["user_id"] != user["id"]:
        raise HTTPException(404, "Quiz not found")
    return _quiz_public(q)


@app.post("/practice/quizzes/{qid}/attempts")
def submit_attempt(qid: str, body: AttemptIn, user: dict = Depends(auth.current_user)):
    s = get_store()
    q = s.get("quizzes", qid)
    if not q or q["user_id"] != user["id"]:
        raise HTTPException(404, "Quiz not found")
    res = placement.grade(q, body.answers)
    att = {"id": new_id(), "quiz_id": qid, "user_id": user["id"], "title": q["title"], **res, "created_at": now()}
    s.set("attempts", att["id"], att)
    return att


@app.get("/practice/attempts")
def attempts(user: dict = Depends(auth.current_user)):
    rows = get_store().list("attempts", lambda a: a["user_id"] == user["id"])
    rows.sort(key=lambda a: a["created_at"], reverse=True)
    weak: dict[str, dict] = {}
    for a in rows:
        for w in a["weak_topics"]:
            cur = weak.setdefault(w["topic"], {**w, "missed": 0})
            cur["missed"] += w["missed"]
    avg = round(sum(a["percent"] for a in rows) / len(rows)) if rows else 0
    return {"attempts": [{k: v for k, v in a.items() if k != "results"} for a in rows], "average": avg,
            "weak_topics": sorted(weak.values(), key=lambda w: -w["missed"])[:5]}


# ---------------------------------------------------------------- discussions
def _room_check(room_id: str, user: dict):
    if room_id not in ROOMS:
        raise HTTPException(404, "Room not found")
    if ROOMS[room_id] != user["role"]:
        raise HTTPException(403, "This room is restricted to " + ROOMS[room_id] + "s")


@app.get("/discussions/rooms")
def rooms(user: dict = Depends(auth.current_user)):
    return [{"id": r, "title": ROOM_TITLES[r], "role": role} for r, role in ROOMS.items() if role == user["role"]]


@app.get("/discussions/rooms/{room_id}/messages")
def room_messages(room_id: str, user: dict = Depends(auth.current_user)):
    _room_check(room_id, user)
    rows = get_store().list("discussion_messages", lambda m: m["room_id"] == room_id)
    return sorted(rows, key=lambda m: m["created_at"])[-200:]


@app.post("/discussions/rooms/{room_id}/messages")
def post_message(room_id: str, body: MessageIn, user: dict = Depends(auth.current_user)):
    _room_check(room_id, user)
    text = body.text.strip()
    if not text:
        raise HTTPException(422, "Message is empty")
    m = {"id": new_id(), "room_id": room_id, "user_id": user["id"], "sender": user.get("full_name") or user["email"],
         "role": user["role"], "text": text[:2000], "created_at": now(), "state": "sent"}
    get_store().set("discussion_messages", m["id"], m)
    return m


# ---------------------------------------------------------------- tasks + notices
DATE_RE = re.compile(r"(\d{4}-\d{2}-\d{2})")
KEYWORDS = [("fee", "Submit fee"), ("hall ticket", "Collect hall ticket"), ("registration", "Complete registration"),
            ("register", "Complete registration"), ("submit", "Submit documents"), ("drive", "Prepare for drive")]


def extract_actions(title: str, body: str, deadline: Optional[str] = None) -> list[dict]:
    text = f"{title}. {body}"
    out, seen = [], set()
    for sent in re.split(r"(?<=[.!?\n])\s+", text):
        low = sent.lower()
        m = DATE_RE.search(sent)
        due = m.group(1) if m else deadline  # notice-level deadline is the fallback
        for kw, label in KEYWORDS:
            if kw in low and label not in seen and (due or "deadline" in low or "last date" in low or "due" in low):
                seen.add(label)
                d = placement.parse_date(due) if due else None
                out.append({"title": f"{label}: {title}"[:120], "due": due,
                            "priority": "High" if d and d <= date.today() + timedelta(days=3) else "Medium"})
                break
    return out


@app.post("/notices")
def post_notice(body: NoticeIn, user: dict = Depends(auth.require_teacher)):
    if body.deadline and not placement.parse_date(body.deadline):
        raise HTTPException(422, "deadline must be YYYY-MM-DD")
    s = get_store()
    notice = {"id": new_id(), **body.model_dump(), "created_by": user["id"], "created_by_name": display_name(user), "created_at": now()}
    s.set("notices", notice["id"], notice)
    note = body.body[:200] + (f" (Deadline: {body.deadline})" if body.deadline else "")
    notify(body.title, note, body.kind, "student", by=display_name(user))
    proposals = extract_actions(body.title, body.body, body.deadline)
    for st in s.list("students"):
        for p in proposals:
            pid = new_id()
            s.set("task_proposals", pid, {"id": pid, "user_id": st["id"], "notice_id": notice["id"], **p, "status": "Proposed"})
    return {**notice, "proposed_tasks": len(proposals)}


@app.get("/notices")
def list_notices(user: dict = Depends(auth.current_user)):
    """Short notice cards (newest first) with an optional deadline and days left."""
    today = date.today()
    out = []
    for n in get_store().list("notices"):
        dl = placement.parse_date(n["deadline"]) if n.get("deadline") else None
        out.append({"id": n["id"], "title": n["title"], "body": n.get("body", ""), "kind": n.get("kind", "notice"),
                    "deadline": n.get("deadline"), "days_left": (dl - today).days if dl else None, "by": n.get("created_by_name"),
                    "created_at": n["created_at"]})
    out.sort(key=lambda n: n["created_at"], reverse=True)
    return out


@app.delete("/notices/{nid}")
def delete_notice(nid: str, user: dict = Depends(auth.require_teacher)):
    if not get_store().get("notices", nid):
        raise HTTPException(404, "Notice not found")
    get_store().delete("notices", nid)
    return {"ok": True}


@app.get("/tasks")
def tasks(user: dict = Depends(auth.require_student)):
    rows = get_store().list("tasks", lambda t: t["user_id"] == user["id"])
    order = {"High": 0, "Medium": 1, "Low": 2}
    rows.sort(key=lambda t: (t["status"] == "Completed", order[t["priority"]], t.get("due") or "9999"))
    return {"pending": sum(t["status"] == "Pending" for t in rows), "completed": sum(t["status"] == "Completed" for t in rows),
            "items": rows}


@app.post("/tasks")
def add_task(body: TaskIn, user: dict = Depends(auth.require_student)):
    if body.due and not placement.parse_date(body.due):
        raise HTTPException(422, "due must be YYYY-MM-DD")
    t = {"id": new_id(), "user_id": user["id"], **body.model_dump(), "status": "Pending", "created_at": now()}
    get_store().set("tasks", t["id"], t)
    return t


@app.patch("/tasks/{tid}")
def patch_task(tid: str, body: TaskPatch, user: dict = Depends(auth.require_student)):
    t = get_store().get("tasks", tid)
    if not t or t["user_id"] != user["id"]:
        raise HTTPException(404, "Task not found")
    t.update(body.model_dump(exclude_none=True))
    get_store().set("tasks", tid, t)
    return t


@app.delete("/tasks/{tid}")
def del_task(tid: str, user: dict = Depends(auth.require_student)):
    t = get_store().get("tasks", tid)
    if not t or t["user_id"] != user["id"]:
        raise HTTPException(404, "Task not found")
    get_store().delete("tasks", tid)
    return {"ok": True}


@app.get("/tasks/proposals")
def proposals(user: dict = Depends(auth.require_student)):
    return get_store().list("task_proposals", lambda p: p["user_id"] == user["id"] and p["status"] == "Proposed")


@app.post("/tasks/proposals/{pid}/{action}")
def resolve_proposal(pid: str, action: str, user: dict = Depends(auth.require_student)):
    if action not in ("accept", "reject"):
        raise HTTPException(404, "Unknown action")
    s = get_store()
    p = s.get("task_proposals", pid)
    if not p or p["user_id"] != user["id"] or p["status"] != "Proposed":
        raise HTTPException(404, "Proposal not found")
    p["status"] = "Accepted" if action == "accept" else "Rejected"
    s.set("task_proposals", pid, p)
    if action == "accept":
        t = {"id": new_id(), "user_id": user["id"], "title": p["title"], "due": p["due"], "priority": p["priority"],
             "status": "Pending", "created_at": now()}
        s.set("tasks", t["id"], t)
        return t
    return {"ok": True}


# ---------------------------------------------------------------- home
DEADLINE_DAYS = 2


def _deadline_items(user: dict) -> list[dict]:
    """Everything a student must act on within the next 2 days: tasks, notice deadlines, open drives, meetings."""
    st, today = get_store(), date.today()
    limit = today + timedelta(days=DEADLINE_DAYS)

    def inside(iso) -> Optional[int]:
        d = placement.parse_date(iso) if iso else None
        return (d - today).days if d and today <= d <= limit else None

    out = []
    for t in st.list("tasks", lambda t: t["user_id"] == user["id"] and t["status"] == "Pending"):
        if (n := inside(t.get("due"))) is not None:
            out.append({"id": t["id"], "kind": "task", "title": t["title"], "due": t["due"], "days_left": n, "detail": f"{t['priority']} priority"})
    for nt in st.list("notices"):
        if (n := inside(nt.get("deadline"))) is not None:
            out.append({"id": nt["id"], "kind": "notice", "title": nt["title"], "due": nt["deadline"], "days_left": n, "detail": nt.get("created_by_name") or "Notice"})
    regs = {r["drive_id"] for r in st.list("registrations", lambda r: r["user_id"] == user["id"])}
    for d in st.list("placement_drives"):
        if d["id"] not in regs and (n := inside(d["deadline"])) is not None:
            out.append({"id": d["id"], "kind": "drive", "title": f"{d['company']} - {d['title']}", "due": d["deadline"], "days_left": n, "detail": "Registration closes"})
    for m in st.list("meetings", lambda m: m["student_id"] == user["id"] and m["status"] == "Accepted"):
        if (n := inside(m["date"])) is not None:
            out.append({"id": m["id"], "kind": "meeting", "title": f"Meeting with {m['teacher_name']}", "due": m["date"], "days_left": n, "detail": f"at {m['time']}"})
    out.sort(key=lambda x: (x["days_left"], x["title"]))
    return out


@app.get("/deadlines")
def deadlines(user: dict = Depends(auth.require_student)):
    return _deadline_items(user)


@app.get("/home")
def home(user: dict = Depends(auth.require_student)):
    s = get_store()
    reg_ids = {r["drive_id"] for r in s.list("registrations", lambda r: r["user_id"] == user["id"])}
    plans = {p["drive_id"]: p for p in s.list("prep_plans", lambda p: p["student_id"] == user["id"])}
    open_drives = [d for d in s.list("placement_drives") if placement.deadline_open(d)]
    open_drives.sort(key=lambda d: d["deadline"])
    elig = [d for d in open_drives if placement.evaluate(user, d)["eligible"]]
    featured = next((d for d in elig if d["id"] not in reg_ids), elig[0] if elig else None)
    my_tasks = s.list("tasks", lambda t: t["user_id"] == user["id"] and t["status"] == "Pending")
    tomorrow = (date.today() + timedelta(days=1))
    deadlines = _deadline_items(user)
    closing = next((d for d in open_drives if placement.parse_date(d["deadline"]) == tomorrow and d["id"] not in reg_ids), None)
    return {"name": user.get("full_name"), "photo_url": user.get("photo_url"), "drives": len(elig), "tasks": len(my_tasks),
            "deadlines": len(deadlines),
            "banner": f"{closing['company']} registration closes tomorrow" if closing else None,
            "featured_drive": _drive_view(featured, user, reg_ids, plans) if featured else None,
            "unread": notifications(user)["unread"]}


# ---------------------------------------------------------------- faculty directory
def _teacher_card(t: dict) -> dict:
    keys = ["id", "full_name", "department", "designation", "cabin", "subjects", "experience_years", "qualification",
            "photo_url", "institutional_email"]
    return {k: t.get(k) for k in keys}


@app.get("/teachers")
def teachers(q: Optional[str] = None, user: dict = Depends(auth.current_user)):
    """Searchable faculty directory (name, department, subject, designation or cabin)."""
    rows = [t for t in get_store().list("teachers") if t.get("full_name")]
    if q and q.strip():
        needle = q.strip().lower()

        def hay(t):
            return " ".join(str(x) for x in [t.get("full_name"), t.get("department"), t.get("designation"), t.get("cabin"),
                                            " ".join(t.get("subjects") or [])] if x).lower()
        rows = [t for t in rows if needle in hay(t)]
    rows.sort(key=lambda t: t["full_name"].lower())
    return [_teacher_card(t) for t in rows]


# ---------------------------------------------------------------- meetings
def _slot_taken(teacher_id: str, d: str, t: str, ignore: Optional[str] = None) -> bool:
    return bool(get_store().list("meetings", lambda m: m["teacher_id"] == teacher_id and m["date"] == d and m["time"] == t
                                 and m["status"] == "Accepted" and m["id"] != ignore))


def _fmt_when(d: str, t: str) -> str:
    dd = placement.parse_date(d)
    return f"{dd.strftime('%d %b %Y')} at {t}" if dd else f"{d} at {t}"


@app.post("/meetings")
def request_meeting(body: MeetingIn, user: dict = Depends(auth.require_student)):
    s = get_store()
    teacher = s.get("teachers", body.teacher_id)
    if not teacher:
        raise HTTPException(404, "Teacher not found")
    d = placement.parse_date(body.date)
    if not d or d < date.today():
        raise HTTPException(422, "Pick today or a future date")
    if s.list("meetings", lambda m: m["student_id"] == user["id"] and m["teacher_id"] == teacher["id"]
              and m["date"] == body.date and m["time"] == body.time and m["status"] in ("Pending", "Accepted")):
        raise HTTPException(409, "You already requested this slot")
    if _slot_taken(teacher["id"], body.date, body.time):
        raise HTTPException(409, "The teacher already has a meeting at that time. Pick another slot.")
    m = {"id": new_id(), "student_id": user["id"], "student_name": display_name(user), "teacher_id": teacher["id"],
         "teacher_name": display_name(teacher), "cabin": teacher.get("cabin"), "date": body.date, "time": body.time,
         "purpose": body.purpose.strip()[:300], "status": "Pending", "note": "", "created_at": now()}
    s.set("meetings", m["id"], m)
    notify("New meeting request", f"{m['student_name']} wants to meet on {_fmt_when(m['date'], m['time'])}"
           + (f": {m['purpose']}" if m["purpose"] else ""), "meeting", "teacher", user_id=teacher["id"], by=m["student_name"])
    return m


@app.get("/meetings")
def my_meetings(user: dict = Depends(auth.current_user)):
    key = "student_id" if user["role"] == "student" else "teacher_id"
    rows = get_store().list("meetings", lambda m: m[key] == user["id"])
    rows.sort(key=lambda m: (m["date"], m["time"]))
    return rows


@app.patch("/meetings/{mid}")
def update_meeting(mid: str, body: MeetingPatch, user: dict = Depends(auth.current_user)):
    s = get_store()
    m = s.get("meetings", mid)
    if not m or user["id"] not in (m["student_id"], m["teacher_id"]):
        raise HTTPException(404, "Meeting not found")
    if m["status"] in ("Declined", "Cancelled"):
        raise HTTPException(409, f"This meeting is already {m['status'].lower()}")
    if user["role"] == "student":
        if body.status != "Cancelled":
            raise HTTPException(403, "Students can only cancel a meeting")
        m["status"] = "Cancelled"
        s.set("meetings", mid, m)
        notify("Meeting cancelled", f"{m['student_name']} cancelled the meeting on {_fmt_when(m['date'], m['time'])}",
               "meeting", "teacher", user_id=m["teacher_id"], by=m["student_name"])
        return m
    if body.status == "Cancelled":
        raise HTTPException(403, "Use Decline to turn down a request")
    if body.status == "Accepted":
        d, t = body.date or m["date"], body.time or m["time"]
        pd = placement.parse_date(d)
        if not pd or pd < date.today():
            raise HTTPException(422, "Pick today or a future date")
        if _slot_taken(m["teacher_id"], d, t, ignore=mid):
            raise HTTPException(409, "You already have an accepted meeting at that time")
        m.update(date=d, time=t, status="Accepted", note=body.note.strip()[:300])
        where = f" in cabin {m['cabin']}" if m.get("cabin") else ""
        notify("Meeting confirmed", f"{m['teacher_name']} accepted: {_fmt_when(d, t)}{where}"
               + (f". Note: {m['note']}" if m["note"] else ""), "meeting", "student", user_id=m["student_id"], by=m["teacher_name"])
    else:
        m.update(status="Declined", note=body.note.strip()[:300])
        notify("Meeting declined", f"{m['teacher_name']} can't meet on {_fmt_when(m['date'], m['time'])}"
               + (f". {m['note']}" if m["note"] else ""), "meeting", "student", user_id=m["student_id"], by=m["teacher_name"])
    s.set("meetings", mid, m)
    return m
