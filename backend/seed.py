"""Seed demo data: python seed.py   (creates demo faculty + student, drives, and a sample policy PDF)."""
from datetime import date, timedelta
from pathlib import Path

from app import auth, rag
from app.db import DATA_DIR, get_store, new_id


def main():
    s = get_store()
    DOC_DIR = DATA_DIR / "documents"
    DOC_DIR.mkdir(parents=True, exist_ok=True)

    if not auth.find_user_by_email("faculty@campus.edu"):
        uid = new_id()
        s.set("teachers", uid, {"id": uid, "email": "faculty@campus.edu", "full_name": "Dr. Meera Iyer", "role": "teacher",
                                "password_hash": auth.hash_password("Faculty@123"), "is_profile_completed": True,
                                "employee_id": "E1001", "phone": "9876500001", "designation": "Professor",
                                "department": "CSE", "institutional_email": "faculty@campus.edu"})
    if not auth.find_user_by_email("ayush@campus.edu"):
        uid = new_id()
        s.set("students", uid, {"id": uid, "email": "ayush@campus.edu", "full_name": "Ayush Sharma", "role": "student",
                                "password_hash": auth.hash_password("Student@123"), "is_profile_completed": True,
                                "reg_no": "21BCS001", "phone": "9876500002", "university": "Demo University",
                                "degree": "B.Tech", "department": "CSE", "graduation_year": 2027, "cgpa": 8.4,
                                "backlogs": 0, "reappears": 0, "skills": ["Python", "Kotlin"], "github": "ayush-9898"})

    pdf = DOC_DIR / "Placement_Policy_2026.pdf"
    if not pdf.exists():
        from reportlab.lib.pagesizes import A4
        from reportlab.pdfgen import canvas

        c = canvas.Canvas(str(pdf), pagesize=A4)
        pages = [
            ["Placement Policy 2026", "The minimum CGPA for placements depends on each company's eligibility criteria.",
             "Most companies require a CGPA of 7.0 or above. Students must have no active backlogs at the time of the drive.",
             "Students must register for a drive before the registration deadline published in the drive notice."],
            ["Backlog Rules", "Students with active backlogs are not eligible for any placement drive.",
             "Cleared backlogs must be reported to the training and placement cell with the mark sheet.",
             "Eligible branches are specified in every drive notice. Core companies usually allow only core branches."],
        ]
        for p in pages:
            y = 800
            for line in p:
                c.drawString(50, y, line[:110])
                y -= 22
            c.showPage()
        c.save()
    rag.ingest_local_dir()

    if not s.list("placement_drives"):
        for company, title, pkg, cat, cg, days, syl in [
            ("Google", "Developer Drive", "8 - 12 LPA", "IT", 7.5, 12, ["Arrays", "Trees", "Graphs", "DP", "System Design"]),
            ("Microsoft", "Campus Drive", "10 - 14 LPA", "IT", 7.0, 20, ["Arrays", "Strings", "OOP", "DBMS"]),
            ("L&T", "Graduate Engineer Trainee", "6 - 8 LPA", "Core", 6.5, 9, ["Aptitude", "Core Subjects"]),
        ]:
            d = {"id": new_id(), "company": company, "title": title, "package": pkg, "category": cat, "min_cgpa": cg,
                 "max_backlogs": 0, "allowed_departments": ["CSE", "IT"] if cat == "IT" else ["CSE", "ECE", "Mechanical"],
                 "passing_year": 2027, "deadline": (date.today() + timedelta(days=days)).isoformat(),
                 "syllabus": syl, "description": f"{company} {title}"}
            s.set("placement_drives", d["id"], d)
    print("Seeded. Faculty: faculty@campus.edu / Faculty@123   Student: ayush@campus.edu / Student@123")


if __name__ == "__main__":
    main()
