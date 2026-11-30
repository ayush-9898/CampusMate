import io
import os
import sys
import tempfile
from pathlib import Path

import pytest

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
_tmp = tempfile.mkdtemp()
os.environ["CAMPUSMATE_DATA"] = _tmp
os.environ["CAMPUSMATE_TEST_GOOGLE"] = "1"
os.environ.pop("FIREBASE_CREDENTIALS", None)
os.environ.pop("GOOGLE_APPLICATION_CREDENTIALS", None)
os.environ.pop("GEMINI_API_KEY", None)

from fastapi.testclient import TestClient  # noqa: E402

from app import db  # noqa: E402
from app.main import app  # noqa: E402


@pytest.fixture()
def client():
    import shutil

    for sub in ("documents", "uploads", "avatars"):  # isolate on-disk files between tests
        shutil.rmtree(db.DATA_DIR / sub, ignore_errors=True)
    db.set_store(db.LocalStore(Path(tempfile.mkdtemp()) / "s.json"))
    with TestClient(app) as c:
        yield c


def signup(client, email, role="student", name="Test User", pw="Passw0rd!"):
    r = client.post("/auth/register", json={"email": email, "password": pw, "name": name, "role": role})
    assert r.status_code == 200, r.text
    return {"Authorization": "Bearer " + r.json()["token"]}


@pytest.fixture()
def student(client):
    h = signup(client, "stu@x.com", "student", "Stu Dent")
    r = client.patch("/users/me", headers=h, json={
        "reg_no": "R1", "phone": "+91 98765-43210", "university": "U", "degree": "B.Tech", "department": "CSE",
        "graduation_year": 2027, "cgpa": 8.0, "backlogs": 0, "skills": ["Python"], "github": "g"})
    assert r.status_code == 200, r.text
    return h


@pytest.fixture()
def teacher(client):
    h = signup(client, "t@x.com", "teacher", "Prof T")
    return h


def make_pdf(pages):
    from reportlab.lib.pagesizes import A4
    from reportlab.pdfgen import canvas

    buf = io.BytesIO()
    c = canvas.Canvas(buf, pagesize=A4)
    for lines in pages:
        y = 800
        for ln in lines:
            c.drawString(50, y, ln)
            y -= 20
        c.showPage()
    c.save()
    return buf.getvalue()
