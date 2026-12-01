"""Deterministic placement eligibility, readiness, prep plans, practice quiz generation."""
import random
import re
from datetime import date, datetime
from typing import Optional

from .rag import gemini_json, tokens


def parse_date(s: str) -> Optional[date]:
    try:
        return datetime.strptime(s[:10], "%Y-%m-%d").date()
    except Exception:
        return None


def evaluate(student: dict, drive: dict) -> dict:
    """Hardcoded rules - never AI. Returns eligibility with explicit reasons."""
    reasons = []
    cgpa = student.get("cgpa")
    if cgpa is None:
        reasons.append("CGPA missing in profile")
    elif cgpa < drive.get("min_cgpa", 0):
        reasons.append(f"CGPA {cgpa} below required {drive['min_cgpa']}")
    backlogs = student.get("backlogs") or 0
    if backlogs > drive.get("max_backlogs", 0):
        reasons.append(f"Backlogs {backlogs} exceed allowed {drive['max_backlogs']}")
    if "max_reappears" in drive:
        reappears = student.get("reappears") or 0
        if reappears > drive["max_reappears"]:
            reasons.append(f"Reappears {reappears} exceed allowed {drive['max_reappears']}")
    allowed = [d.lower() for d in drive.get("allowed_departments", [])]
    dept = (student.get("department") or "").lower()
    if allowed and dept not in allowed:
        reasons.append(f"Department '{student.get('department') or 'unknown'}' not eligible")
    py = drive.get("passing_year")
    if py and student.get("graduation_year") != py:
        reasons.append(f"Only {py} graduating batch is eligible")
    return {"eligible": not reasons, "reasons": reasons}


def deadline_open(drive: dict, today: Optional[date] = None) -> bool:
    d = parse_date(drive["deadline"])
    return bool(d) and (today or date.today()) <= d


def readiness(plan: Optional[dict]) -> int:
    if not plan or not plan.get("topics"):
        return 0
    done = sum(1 for t in plan["topics"] if t["done"])
    return round(100 * done / len(plan["topics"]))


def build_plan(drive: dict, student_id: str) -> dict:
    topics = drive.get("syllabus") or ["Aptitude", "Data Structures", "Algorithms", "DBMS", "OS", "Mock Interview"]
    weeks = max(1, min(8, len(topics)))
    per = max(1, -(-len(topics) // weeks))
    items = []
    for i, t in enumerate(topics):
        items.append({"id": f"t{i}", "week": i // per + 1, "topic": t, "done": False})
    return {"drive_id": drive["id"], "student_id": student_id, "topics": items}


def make_quiz(doc: Optional[dict], topic: str, n: int, difficulty: str) -> dict:
    """Document-grounded MCQs. Gemini when available, else deterministic cloze generation from the chunks."""
    n = max(1, min(n, 20))
    chunks = (doc or {}).get("chunks", [])
    if topic:
        tk = set(tokens(topic))
        chunks = sorted(chunks, key=lambda c: -len(tk & set(tokens(c["text"])))) or chunks
    ctx = "\n".join(f"[Page {c['page']}] {c['text']}" for c in chunks[:6])
    if ctx:
        data = gemini_json(
            f"Create {n} {difficulty} multiple-choice questions strictly from this text. Return JSON list of "
            '{"q":str,"options":[4 strs],"answer":int index,"explanation":str,"page":int,"topic":str}.\n' + ctx)
        if isinstance(data, list) and data:
            return {"questions": _clean(data[:n])}
    return {"questions": _cloze(chunks, n)}


def _clean(rows):
    out = []
    for i, r in enumerate(rows):
        try:
            out.append({"id": f"q{i}", "q": r["q"], "options": list(r["options"])[:4], "answer": int(r["answer"]),
                        "explanation": r.get("explanation", ""), "page": int(r.get("page", 1)),
                        "topic": r.get("topic") if r.get("topic") and not re.fullmatch(r"(?i)pages?\s*\d*", str(r.get("topic"))) else "General"})
        except Exception:
            continue
    return out


def page_topic(chunks: list[dict], page: int) -> str:
    """A human topic name for a page: its heading line when there is one, else its most telling keywords."""
    text = "".join(c["text"] for c in chunks if c["page"] == page)
    first = next((ln.strip(" \u2022-*#") for ln in text.split("\n") if ln.strip()), "")
    if 3 <= len(first) <= 70 and not first.endswith((".", ",", ";")) and len(first.split()) <= 9:
        return first[:60]
    freq: dict[str, int] = {}
    for w in tokens(text):
        if len(w) > 4 and not w.isdigit():
            freq[w] = freq.get(w, 0) + 1
    top = [w.capitalize() for w, _ in sorted(freq.items(), key=lambda kv: (-kv[1], kv[0]))[:2]]
    return " & ".join(top) if top else "General"


def _cloze(chunks: list[dict], n: int) -> list[dict]:
    rng = random.Random(7)
    cands = []
    for c in chunks:
        for s in re.split(r"(?<=[.!?])\s+", c["text"].replace("\n", " ")):
            words = [w for w in re.findall(r"[A-Za-z][A-Za-z\-]{5,}", s)]
            if len(s) > 40 and words:
                cands.append((s.strip(), words, c["page"]))
    pool = sorted({w.lower() for _, ws, _ in cands for w in ws})
    qs = []
    for s, words, page in cands:
        if len(qs) >= n:
            break
        ans = max(words, key=len)
        distract = [w for w in pool if w != ans.lower()]
        if len(distract) < 3:
            continue
        opts = rng.sample(distract, 3) + [ans.lower()]
        rng.shuffle(opts)
        qs.append({"id": f"q{len(qs)}", "q": s.replace(ans, "_____", 1), "options": opts, "answer": opts.index(ans.lower()),
                   "explanation": f"The source text says: \"{s}\"", "page": page, "topic": page_topic(chunks, page)})
    return qs


def grade(quiz: dict, answers: dict) -> dict:
    results, correct = [], 0
    weak: dict[str, dict] = {}
    for q in quiz["questions"]:
        given = answers.get(q["id"])
        ok = given == q["answer"]
        correct += ok
        results.append({"id": q["id"], "correct": ok, "given": given, "answer": q["answer"],
                        "explanation": q["explanation"], "page": q["page"]})
        if not ok:
            w = weak.setdefault(q["topic"], {"topic": q["topic"], "page": q["page"], "missed": 0})
            w["missed"] += 1
    total = len(quiz["questions"]) or 1
    return {"score": correct, "total": len(quiz["questions"]), "percent": round(100 * correct / total),
            "results": results, "weak_topics": sorted(weak.values(), key=lambda w: -w["missed"])}
