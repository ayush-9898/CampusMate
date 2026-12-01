import io
from datetime import date, timedelta

from conftest import make_pdf, signup


# ---------- validation / auth
def test_register_password_rules(client):
    for pw in ["short", "nouppercase1!", "NoSpecial123"]:
        r = client.post("/auth/register", json={"email": "a@b.com", "password": pw, "name": "A"})
        assert r.status_code == 422
    assert client.post("/auth/register", json={"email": "bad-email", "password": "Passw0rd!", "name": "A"}).status_code == 422


def test_register_login_duplicate(client):
    signup(client, "a@b.com")
    assert client.post("/auth/register", json={"email": "a@b.com", "password": "Passw0rd!", "name": "A"}).status_code == 409
    assert client.post("/auth/login", json={"email": "a@b.com", "password": "wrong"}).status_code == 401
    r = client.post("/auth/login", json={"email": "a@b.com", "password": "Passw0rd!"})
    assert r.status_code == 200 and r.json()["user"]["is_profile_completed"] is False
    assert "password_hash" not in r.json()["user"]


def test_requires_token(client):
    assert client.get("/users/me").status_code == 401
    assert client.get("/users/me", headers={"Authorization": "Bearer dev.x.1.bad"}).status_code == 401


def test_google_login_creates_and_reuses_account(client):
    r = client.post("/auth/google", json={"id_token": "test-google:g@gmail.com:Gee Oh", "role": "student"})
    assert r.status_code == 200
    uid = r.json()["user"]["id"]
    assert r.json()["user"]["full_name"] == "Gee Oh" and r.json()["user"]["is_profile_completed"] is False
    r2 = client.post("/auth/google", json={"id_token": "test-google:g@gmail.com:Gee Oh"})
    assert r2.json()["user"]["id"] == uid
    assert client.get("/users/me", headers={"Authorization": "Bearer " + r2.json()["token"]}).status_code == 200


def test_google_login_rejects_invalid_token(client):
    assert client.post("/auth/google", json={"id_token": "garbage"}).status_code == 401


def test_phone_validation_and_prefix_strip(client, student):
    assert client.get("/users/me", headers=student).json()["phone"] == "9876543210"
    assert client.patch("/users/me", headers=student, json={"phone": "12345"}).status_code == 422
    assert client.patch("/users/me", headers=student, json={"phone": "98765abcde"}).status_code == 422


def test_profile_completion_and_role_fields(client, student, teacher):
    me = client.get("/users/me", headers=student).json()
    assert me["is_profile_completed"] is True and me["profile_completion"] == 100
    assert client.patch("/users/me", headers=student, json={"employee_id": "E1"}).status_code == 422
    assert client.patch("/users/me", headers=student, json={"degree": "BA"}).status_code == 422
    assert client.patch("/users/me", headers=student, json={"cgpa": 11}).status_code == 422
    assert client.patch("/users/me", headers=teacher, json={"institutional_email": "bad"}).status_code == 422


def test_role_change_migrates_collections(client, student):
    r = client.post("/users/me/role", headers=student, json={"role": "teacher"})
    assert r.status_code == 200 and r.json()["role"] == "teacher"
    assert "cgpa" not in r.json() and r.json()["is_profile_completed"] is False
    assert client.get("/tasks", headers=student).status_code == 403


def test_avatar_upload_and_serving(client, student):
    png = b"\x89PNG\r\n\x1a\n" + b"0" * 50
    r = client.post("/users/me/photo", headers=student, files={"file": ("a.png", png, "image/png")})
    assert r.status_code == 200
    url = r.json()["photo_url"]
    got = client.get(url)
    assert got.status_code == 200 and got.headers["content-type"] == "image/png"
    assert client.post("/users/me/photo", headers=student, files={"file": ("a.gif", b"x", "image/gif")}).status_code == 415
    big = b"0" * (5 * 1024 * 1024 + 1)
    assert client.post("/users/me/photo", headers=student, files={"file": ("a.png", big, "image/png")}).status_code == 413
    assert client.get("/users/photo/..%2Fstore.json").status_code == 404


# ---------- documents + RAG
def upload(client, teacher, audience="all", pages=None):
    pages = pages or [["The minimum CGPA for placements is 7.0 for most companies.", "Backlogs must be cleared before drives."],
                      ["Late fee of 500 rupees applies after the exam fee deadline."]]
    return client.post("/admin/docs", headers=teacher, data={"title": "Placement Policy 2026", "doc_type": "policy", "audience": audience},
                       files={"file": ("p.pdf", make_pdf(pages), "application/pdf")})


def test_only_teacher_uploads(client, student, teacher):
    assert client.post("/admin/docs", headers=student, data={}, files={"file": ("p.pdf", b"x", "application/pdf")}).status_code == 403
    r = upload(client, teacher)
    assert r.status_code == 200 and r.json()["pages"] == 2 and "chunks" not in r.json()


def test_rag_cites_exact_page(client, student, teacher):
    upload(client, teacher)
    r = client.post("/chat/ask", headers=student, json={"question": "What is the minimum CGPA for placements?"})
    body = r.json()
    assert body["grounded"] and body["sources"][0]["page"] == 1 and body["sources"][0]["title"] == "Placement Policy 2026"
    r2 = client.post("/chat/ask", headers=student, json={"question": "late fee after exam deadline", "session_id": body["session_id"]})
    assert r2.json()["sources"][0]["page"] == 2
    assert len(client.get(f"/chat/sessions/{body['session_id']}", headers=student).json()["messages"]) == 4


def test_rag_refuses_when_not_in_documents(client, student, teacher):
    upload(client, teacher)
    r = client.post("/chat/ask", headers=student, json={"question": "quantum chromodynamics lagrangian"}).json()
    assert r["grounded"] is False and r["sources"] == []


def test_document_role_visibility(client, student, teacher):
    upload(client, teacher, audience="teacher")
    assert client.get("/documents", headers=student).json() == []
    assert len(client.get("/documents", headers=teacher).json()) == 1
    r = client.post("/chat/ask", headers=student, json={"question": "minimum CGPA placements"}).json()
    assert r["grounded"] is False


def test_chat_isolation_and_delete(client, student):
    sid = client.post("/chat/ask", headers=student, json={"question": "hello there"}).json()["session_id"]
    other = signup(client, "o@x.com")
    assert client.get(f"/chat/sessions/{sid}", headers=other).status_code == 404
    assert client.post("/chat/ask", headers=other, json={"question": "x y", "session_id": sid}).status_code == 403
    assert client.delete(f"/chat/sessions/{sid}", headers=student).status_code == 200
    assert client.get("/chat/sessions", headers=student).json() == []


# ---------- placements
def drive(client, teacher, **kw):
    body = {"company": "Google", "title": "Dev", "package": "8 LPA", "deadline": (date.today() + timedelta(days=5)).isoformat(),
            "min_cgpa": 7.5, "max_backlogs": 0, "allowed_departments": ["CSE"], "passing_year": 2027, "syllabus": ["Arrays", "Trees", "Graphs", "DP"]}
    body.update(kw)
    r = client.post("/placement/drives", headers=teacher, json=body)
    assert r.status_code == 200, r.text
    return r.json()


def test_eligibility_rules(client, student, teacher):
    d_ok = drive(client, teacher)
    d_cgpa = drive(client, teacher, company="A", min_cgpa=9.0)
    d_dept = drive(client, teacher, company="B", allowed_departments=["ECE"])
    d_year = drive(client, teacher, company="C", passing_year=2026)
    rows = {d["company"]: d for d in client.get("/placement/drives", headers=student).json()}
    assert rows["Google"]["eligible"] is True
    assert not rows["A"]["eligible"] and "CGPA" in rows["A"]["reasons"][0]
    assert not rows["B"]["eligible"] and not rows["C"]["eligible"]
    client.patch("/users/me", headers=student, json={"backlogs": 1})
    assert client.get("/placement/drives", headers=student).json()[0]["eligible"] is False


def test_register_flow_and_plan_progress(client, student, teacher):
    d = drive(client, teacher)
    r = client.post(f"/placement/drives/{d['id']}/register", headers=student)
    assert r.status_code == 200
    assert client.post(f"/placement/drives/{d['id']}/register", headers=student).status_code == 409
    assert len(client.get("/placement/registrations", headers=student).json()) == 1
    plan = client.get(f"/placement/drives/{d['id']}/plan", headers=student).json()
    assert plan["readiness"] == 0 and len(plan["topics"]) == 4
    p = client.post(f"/placement/drives/{d['id']}/plan/t0/toggle", headers=student).json()
    assert p["readiness"] == 25
    client.post(f"/placement/drives/{d['id']}/plan/t1/toggle", headers=student)
    client.post(f"/placement/drives/{d['id']}/plan/t2/toggle", headers=student)
    assert client.get("/placement/drives", headers=student).json()[0]["readiness"] == 75


def test_register_blocked_when_ineligible_or_past_deadline(client, student, teacher):
    d = drive(client, teacher, min_cgpa=9.5)
    r = client.post(f"/placement/drives/{d['id']}/register", headers=student)
    assert r.status_code == 403 and r.json()["detail"]["reasons"]
    old = drive(client, teacher, company="Old", deadline=(date.today() - timedelta(days=1)).isoformat())
    assert client.post(f"/placement/drives/{old['id']}/register", headers=student).status_code == 400


def test_drive_permissions_and_filters(client, student, teacher):
    body = {"company": "X", "deadline": "2030-01-01"}
    assert client.post("/placement/drives", headers=student, json=body).status_code == 403
    assert client.post("/placement/drives", headers=teacher, json={"company": "X", "deadline": "bad"}).status_code == 422
    drive(client, teacher, company="Infosys", category="IT")
    drive(client, teacher, company="Tata", category="Core")
    assert [d["company"] for d in client.get("/placement/drives?category=Core", headers=student).json()] == ["Tata"]
    assert len(client.get("/placement/drives?q=info", headers=student).json()) == 1


# ---------- practice
def test_quiz_generation_grading_and_weak_topics(client, student, teacher):
    pages = [["Photosynthesis converts sunlight into chemical energy inside chloroplasts of plant cells.",
              "Mitochondria generate adenosine triphosphate through cellular respiration processes."],
             ["Ribosomes assemble proteins by translating messenger ribonucleic acid sequences."]]
    doc = upload(client, teacher, pages=pages).json()
    q = client.post("/practice/quizzes", headers=student, json={"document_id": doc["id"], "num_questions": 3}).json()
    assert 1 <= len(q["questions"]) <= 3 and all("answer" not in x for x in q["questions"])
    wrong = {x["id"]: (-1) for x in q["questions"]}
    a = client.post(f"/practice/quizzes/{q['id']}/attempts", headers=student, json={"answers": wrong}).json()
    assert a["percent"] == 0 and a["weak_topics"] and all("explanation" in r for r in a["results"])
    stored = __import__("app.db", fromlist=["x"]).get_store().get("quizzes", q["id"])
    right = {x["id"]: x["answer"] for x in stored["questions"]}
    assert client.post(f"/practice/quizzes/{q['id']}/attempts", headers=student, json={"answers": right}).json()["percent"] == 100
    summary = client.get("/practice/attempts", headers=student).json()
    assert summary["average"] == 50 and summary["weak_topics"]


def test_quiz_requires_document_and_visibility(client, student, teacher):
    assert client.post("/practice/quizzes", headers=student, json={}).status_code == 422
    doc = upload(client, teacher, audience="teacher").json()
    assert client.post("/practice/quizzes", headers=student, json={"document_id": doc["id"]}).status_code == 404


# ---------- discussions
def test_rooms_role_isolation(client, student, teacher):
    assert [r["id"] for r in client.get("/discussions/rooms", headers=student).json()] == ["room_students"]
    assert client.post("/discussions/rooms/room_faculty/messages", headers=student, json={"text": "hi"}).status_code == 403
    assert client.get("/discussions/rooms/room_faculty/messages", headers=student).status_code == 403
    assert client.get("/discussions/rooms/nope/messages", headers=student).status_code == 404
    m = client.post("/discussions/rooms/room_students/messages", headers=student, json={"text": " hello "}).json()
    assert m["text"] == "hello" and m["role"] == "student"
    assert client.post("/discussions/rooms/room_students/messages", headers=student, json={"text": "  "}).status_code == 422
    assert client.get("/discussions/rooms/room_students/messages", headers=teacher).status_code == 403
    assert len(client.get("/discussions/rooms/room_students/messages", headers=student).json()) == 1


# ---------- tasks, notices, notifications
def test_task_crud_and_ordering(client, student):
    a = client.post("/tasks", headers=student, json={"title": "low", "priority": "Low"}).json()
    b = client.post("/tasks", headers=student, json={"title": "high", "priority": "High", "due": "2030-01-01"}).json()
    assert client.post("/tasks", headers=student, json={"title": "x", "due": "bad"}).status_code == 422
    t = client.get("/tasks", headers=student).json()
    assert t["pending"] == 2 and t["items"][0]["title"] == "high"
    client.patch(f"/tasks/{b['id']}", headers=student, json={"status": "Completed"})
    t = client.get("/tasks", headers=student).json()
    assert t["completed"] == 1 and t["items"][-1]["id"] == b["id"]
    other = signup(client, "o@x.com")
    assert client.patch(f"/tasks/{a['id']}", headers=other, json={"title": "x"}).status_code in (403, 404)
    assert client.delete(f"/tasks/{a['id']}", headers=student).status_code == 200


def test_notice_extraction_and_proposal_review(client, student, teacher):
    due = (date.today() + timedelta(days=2)).isoformat()
    r = client.post("/notices", headers=teacher, json={"title": "Semester fee notice", "body": f"Submit the semester fee by {due}. Hall ticket collection opens later."})
    assert r.json()["proposed_tasks"] >= 1
    props = client.get("/tasks/proposals", headers=student).json()
    assert props and props[0]["due"] == due and props[0]["priority"] == "High"
    t = client.post(f"/tasks/proposals/{props[0]['id']}/accept", headers=student).json()
    assert t["status"] == "Pending"
    assert client.get("/tasks", headers=student).json()["pending"] == 1
    other = client.get("/tasks/proposals", headers=student).json()
    assert len(other) == len(props) - 1
    if other:
        client.post(f"/tasks/proposals/{other[0]['id']}/reject", headers=student)
        assert len(client.get("/tasks/proposals", headers=student).json()) == len(props) - 2
    assert client.post("/notices", headers=student, json={"title": "x"}).status_code == 403


def test_teacher_uploads_trigger_notifications(client, student, teacher):
    upload(client, teacher)
    drive(client, teacher)
    client.post("/notices", headers=teacher, json={"title": "Holiday", "body": "Campus closed Friday."})
    n = client.get("/notifications", headers=student).json()
    kinds = {i["kind"] for i in n["items"]}
    assert {"document", "drive", "notice"} <= kinds and n["unread"] == 3
    client.post(f"/notifications/{n['items'][0]['id']}/read", headers=student)
    assert client.get("/notifications", headers=student).json()["unread"] == 2
    assert client.get("/notifications", headers=teacher).json()["items"] == []


def test_deadline_one_day_reminders_and_home(client, student, teacher):
    tomorrow = (date.today() + timedelta(days=1)).isoformat()
    client.post("/tasks", headers=student, json={"title": "Pay fee", "due": tomorrow})
    d = drive(client, teacher, deadline=tomorrow)
    items = client.get("/notifications", headers=student).json()["items"]
    titles = {i["title"] for i in items}
    assert "Due tomorrow" in titles and "Registration closes tomorrow" in titles
    h = client.get("/home", headers=student).json()
    assert h["drives"] == 1 and h["tasks"] == 1 and h["deadlines"] == 2 and "closes tomorrow" in h["banner"]
    assert h["featured_drive"]["id"] == d["id"]
    client.post(f"/placement/drives/{d['id']}/register", headers=student)
    assert client.get("/home", headers=student).json()["banner"] is None


# ---------- personal uploads, session completion, notice deadline, health
def personal(client, h, text="Photosynthesis converts sunlight into chemical energy inside chloroplasts of plant cells. "
                             "Mitochondria generate adenosine triphosphate through cellular respiration processes.", name="notes.pdf"):
    return client.post("/documents/personal", headers=h, data={"title": "My Notes"},
                       files={"file": (name, make_pdf([[text[:90], text[90:]]]), "application/pdf")})


def test_personal_upload_is_private_and_quizzable(client, student, teacher):
    r = personal(client, student)
    assert r.status_code == 200 and r.json()["audience"] == "private" and "chunks" not in r.json()
    did = r.json()["id"]
    assert did in [d["id"] for d in client.get("/documents", headers=student).json()]
    other = signup(client, "o@x.com")
    assert client.get("/documents", headers=other).json() == []
    assert client.get("/documents", headers=teacher).json() == []
    assert client.get(f"/documents/{did}/file", headers=other).status_code == 404
    assert client.get(f"/documents/{did}/file", headers=student).status_code == 200
    # quiz on own file works, on someone else's does not
    q = client.post("/practice/quizzes", headers=student, json={"document_id": did, "num_questions": 2})
    assert q.status_code == 200 and q.json()["questions"]
    assert client.post("/practice/quizzes", headers=other, json={"document_id": did}).status_code == 404
    # never used as an official chat source
    a = client.post("/chat/ask", headers=student, json={"question": "photosynthesis chloroplasts"}).json()
    assert a["grounded"] is False


def test_personal_upload_validation_and_delete(client, student):
    assert client.post("/documents/personal", headers=student, files={"file": ("a.exe", b"x", "application/octet-stream")}).status_code == 415
    assert client.post("/documents/personal", headers=student, files={"file": ("a.pdf", b"not a pdf", "application/pdf")}).status_code == 422
    blank = client.post("/documents/personal", headers=student, files={"file": ("a.pdf", make_pdf([[""]]), "application/pdf")})
    assert blank.status_code == 422 and "readable" in blank.json()["detail"]
    txt = client.post("/documents/personal", headers=student,
                      files={"file": ("n.txt", b"Ribosomes assemble proteins by translating messenger ribonucleic acid sequences carefully.", "text/plain")})
    assert txt.status_code == 200
    other = signup(client, "o@x.com")
    assert client.delete(f"/documents/{txt.json()['id']}", headers=other).status_code == 404
    assert client.delete(f"/documents/{txt.json()['id']}", headers=student).status_code == 200
    assert client.get("/documents", headers=student).json() == []


def test_session_includes_profile_completion(client, student):
    r = client.post("/auth/login", json={"email": "stu@x.com", "password": "Passw0rd!"}).json()
    assert r["user"]["profile_completion"] == 100
    fresh = client.post("/auth/register", json={"email": "n@x.com", "password": "Passw0rd!", "name": "N"}).json()
    assert fresh["user"]["profile_completion"] == 10  # name only: 1 of 10 fields


def test_notice_deadline_becomes_task_due_date(client, student, teacher):
    due = (date.today() + timedelta(days=9)).isoformat()
    r = client.post("/notices", headers=teacher, json={"title": "Semester fee", "body": "Please submit the semester fee online.", "deadline": due})
    assert r.json()["proposed_tasks"] >= 1
    p = client.get("/tasks/proposals", headers=student).json()[0]
    assert p["due"] == due and p["priority"] == "Medium"
    assert client.post("/notices", headers=teacher, json={"title": "x", "deadline": "31/12/2026"}).status_code == 422


def test_health_reports_store(client):
    assert client.get("/health").json() == {"status": "ok", "store": "local"}


# ---------- pptx uploads, notices feed, reappears rule, reader
def make_pptx(slides):
    from pptx import Presentation

    prs = Presentation()
    for title, body in slides:
        s = prs.slides.add_slide(prs.slide_layouts[1])
        s.shapes.title.text = title
        s.placeholders[1].text = body
    buf = io.BytesIO()
    prs.save(buf)
    return buf.getvalue()


PPTX = "application/vnd.openxmlformats-officedocument.presentationml.presentation"


def test_pptx_upload_by_student_and_teacher_and_reader(client, student, teacher):
    deck = make_pptx([("Photosynthesis", "Chloroplasts convert sunlight into chemical energy"),
                      ("Respiration", "Mitochondria generate adenosine triphosphate")])
    r = client.post("/documents/personal", headers=student, data={"title": "Deck"}, files={"file": ("deck.pptx", deck, PPTX)})
    assert r.status_code == 200 and r.json()["pages"] == 2
    pages = client.get(f"/documents/{r.json()['id']}/pages", headers=student).json()["text_pages"]
    assert "Chloroplasts" in pages[0]["text"] and pages[1]["page"] == 2
    t = client.post("/admin/docs", headers=teacher, data={"title": "Slides", "audience": "all"}, files={"file": ("s.pptx", deck, PPTX)})
    assert t.status_code == 200
    assert client.post("/admin/docs", headers=teacher, data={"title": "Old"}, files={"file": ("s.ppt", b"x", "application/vnd.ms-powerpoint")}).status_code == 415
    assert client.post("/admin/docs", headers=teacher, data={"title": "Bad"}, files={"file": ("b.pptx", b"nope", PPTX)}).status_code == 422
    other = signup(client, "o@x.com")
    assert client.get(f"/documents/{r.json()['id']}/pages", headers=other).status_code == 404


def test_notices_feed_and_deadline_reminder(client, student, teacher):
    tomorrow = (date.today() + timedelta(days=1)).isoformat()
    client.post("/notices", headers=teacher, json={"title": "Fee window", "body": "Pay semester fee", "deadline": tomorrow})
    client.post("/notices", headers=teacher, json={"title": "Holiday", "body": "Campus closed"})
    items = client.get("/notices", headers=student).json()
    assert {i["title"] for i in items} == {"Fee window", "Holiday"}
    fee = next(i for i in items if i["title"] == "Fee window")
    assert fee["days_left"] == 1 and next(i for i in items if i["title"] == "Holiday")["deadline"] is None
    notes = client.get("/notifications", headers=student).json()["items"]
    assert any(n["title"] == "Notice deadline tomorrow" and n["body"] == "Fee window" for n in notes)
    assert client.delete(f"/notices/{fee['id']}", headers=student).status_code == 403
    assert client.delete(f"/notices/{fee['id']}", headers=teacher).status_code == 200


def test_drive_max_reappears_and_description(client, student, teacher):
    tomorrow = (date.today() + timedelta(days=5)).isoformat()
    r = client.post("/placement/drives", headers=teacher, json={
        "company": "Acme", "title": "SDE", "deadline": tomorrow, "min_cgpa": 6, "max_backlogs": 5,
        "max_reappears": 1, "description": "Two rounds"})
    assert r.json()["description"] == "Two rounds"
    client.patch("/users/me", headers=student, json={"reappears": 3})
    d = client.get("/placement/drives", headers=student).json()[0]
    assert not d["eligible"] and any("Reappears" in x for x in d["reasons"])
    client.patch("/users/me", headers=student, json={"reappears": 1})
    assert client.get("/placement/drives", headers=student).json()[0]["eligible"]


def test_teacher_experience_years(client, teacher):
    assert client.patch("/users/me", headers=teacher, json={"experience_years": 12}).json()["experience_years"] == 12
    assert client.patch("/users/me", headers=teacher, json={"experience_years": -1}).status_code == 422


# ---------- cabin, directory, meetings, deadlines, chat docs, weak topic names, sender names
def test_cabin_directory_search(client, student, teacher):
    client.patch("/users/me", headers=teacher, json={"cabin": "33-201 cabin 2", "department": "CSE", "subjects": ["DBMS"],
                                                     "designation": "Professor"})
    r = client.get("/teachers?q=dbms", headers=student).json()
    assert len(r) == 1 and r[0]["cabin"] == "33-201 cabin 2" and r[0]["full_name"] == "Prof T"
    assert client.get("/teachers?q=zzz", headers=student).json() == []
    assert len(client.get("/teachers?q=33-201", headers=student).json()) == 1


def _tid(client, student):
    return client.get("/teachers", headers=student).json()[0]["id"]


def test_meeting_flow_with_notifications(client, student, teacher):
    client.patch("/users/me", headers=teacher, json={"cabin": "33-201"})
    tid = _tid(client, student)
    day = (date.today() + timedelta(days=1)).isoformat()
    assert client.post("/meetings", headers=student, json={"teacher_id": tid, "date": "2000-01-01", "time": "10:00"}).status_code == 422
    assert client.post("/meetings", headers=student, json={"teacher_id": tid, "date": day, "time": "25:99"}).status_code == 422
    m = client.post("/meetings", headers=student, json={"teacher_id": tid, "date": day, "time": "10:30", "purpose": "Project review"}).json()
    assert m["status"] == "Pending"
    assert client.post("/meetings", headers=student, json={"teacher_id": tid, "date": day, "time": "10:30"}).status_code == 409
    t_notes = client.get("/notifications", headers=teacher).json()["items"]
    assert any(n["title"] == "New meeting request" and n["by"] == "Stu Dent" for n in t_notes)
    assert client.patch(f"/meetings/{m['id']}", headers=student, json={"status": "Accepted"}).status_code == 403
    ok = client.patch(f"/meetings/{m['id']}", headers=teacher, json={"status": "Accepted", "time": "11:00", "note": "Bring report"}).json()
    assert ok["status"] == "Accepted" and ok["time"] == "11:00"
    s_notes = client.get("/notifications", headers=student).json()["items"]
    conf = next(n for n in s_notes if n["title"] == "Meeting confirmed")
    assert "11:00" in conf["body"] and "33-201" in conf["body"] and conf["by"] == "Prof T"
    assert any(n["title"] == "Meeting tomorrow" for n in s_notes)  # reminder
    other = signup(client, "s2@x.com", "student", "Other")
    assert client.post("/meetings", headers=other, json={"teacher_id": tid, "date": day, "time": "11:00"}).status_code == 409
    assert client.get("/meetings", headers=other).json() == []
    assert client.patch(f"/meetings/{m['id']}", headers=student, json={"status": "Cancelled"}).json()["status"] == "Cancelled"
    assert any(n["title"] == "Meeting cancelled" for n in client.get("/notifications", headers=teacher).json()["items"])
    m2 = client.post("/meetings", headers=student, json={"teacher_id": tid, "date": day, "time": "12:00"}).json()
    client.patch(f"/meetings/{m2['id']}", headers=teacher, json={"status": "Declined", "note": "Away"})
    assert any(n["title"] == "Meeting declined" for n in client.get("/notifications", headers=student).json()["items"])


def test_deadlines_only_next_two_days(client, student, teacher):
    for days, title in ((0, "today"), (2, "in2"), (3, "in3"), (-1, "late")):
        client.post("/tasks", headers=student, json={"title": title, "due": (date.today() + timedelta(days=days)).isoformat()})
    client.post("/notices", headers=teacher, json={"title": "Form", "body": "x", "deadline": (date.today() + timedelta(days=1)).isoformat()})
    items = client.get("/deadlines", headers=student).json()
    assert [i["title"] for i in items if i["kind"] == "task"] == ["today", "in2"]
    assert any(i["kind"] == "notice" and i["days_left"] == 1 for i in items)
    assert client.get("/home", headers=student).json()["deadlines"] == len(items)


def test_sender_name_on_publish_notifications(client, student, teacher):
    drive(client, teacher)
    client.post("/notices", headers=teacher, json={"title": "Hi", "body": "b"})
    notes = client.get("/notifications", headers=student).json()["items"]
    assert notes and all(n["by"] == "Prof T" for n in notes if n["kind"] in ("drive", "notice"))
    assert client.get("/notices", headers=student).json()[0]["by"] == "Prof T"


def test_chat_with_attached_upload_and_history(client, student):
    doc = personal(client, student).json()
    r = client.post("/chat/ask", headers=student, json={"question": "What do mitochondria generate?", "document_id": doc["id"]}).json()
    assert r["grounded"] and r["document_title"] == "My Notes" and r["sources"][0]["doc_id"] == doc["id"]
    follow = client.post("/chat/ask", headers=student, json={"question": "chloroplasts energy", "session_id": r["session_id"]}).json()
    assert follow["document_id"] == doc["id"]
    hist = client.get("/chat/sessions", headers=student).json()
    assert hist[0]["document_title"] == "My Notes"
    other = signup(client, "o2@x.com")
    assert client.post("/chat/ask", headers=other, json={"question": "mitochondria", "document_id": doc["id"]}).status_code == 404


def test_weak_topics_use_names_not_page_numbers(client, student):
    text = "Normalization\nFirst normal form removes repeating groups from relational tables. Second normal form removes partial dependencies on keys."
    doc = client.post("/documents/personal", headers=student, data={"title": "DB"},
                      files={"file": ("db.txt", text.encode(), "text/plain")}).json()
    q = client.post("/practice/quizzes", headers=student, json={"document_id": doc["id"], "num_questions": 3}).json()
    att = client.post(f"/practice/quizzes/{q['id']}/attempts", headers=student, json={"answers": {}}).json()
    assert att["weak_topics"] and all(not w["topic"].lower().startswith("page") for w in att["weak_topics"])
    assert att["weak_topics"][0]["topic"] == "Normalization"


def test_chat_summary_of_attached_ppt_and_fallback(client, student):
    deck = make_pptx([("Intro to Compilers", "A compiler translates source code into machine code"),
                      ("Lexical Analysis", "The lexer splits text into tokens")])
    doc = client.post("/documents/personal", headers=student, data={"title": "CSE332 Lecture 22"},
                      files={"file": ("l.pptx", deck, PPTX)}).json()
    r = client.post("/chat/ask", headers=student, json={"question": "summarise this ppt", "document_id": doc["id"]}).json()
    assert r["grounded"] and "Intro to Compilers" in r["answer"] and "Lexical Analysis" in r["answer"] and "Slide 2" in r["answer"]
    assert r["followups"][0] == "Summarise this document"
    odd = client.post("/chat/ask", headers=student, json={"question": "zebra quantum", "session_id": r["session_id"]}).json()
    assert odd["grounded"] and "Here is what it covers" in odd["answer"]
