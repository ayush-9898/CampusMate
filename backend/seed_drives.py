"""Add sample placement drives to whichever store is configured (Firestore or local):  python seed_drives.py

Safe to re-run: a drive is only added when no drive with the same company + title exists yet.
Drives are attributed to the first teacher profile found, so students see "Posted by <name>".
"""
from datetime import date, timedelta

from app.db import get_store, new_id

SAMPLES = [
    dict(company="Google", title="Software Engineer Drive", package="8 - 12 LPA", category="IT", min_cgpa=7.5, max_backlogs=0,
         max_reappears=0, days=12, departments=["CSE", "IT"], syllabus=["Arrays", "Trees", "Graphs", "DP", "System Design"],
         description="Two coding rounds, one system design round and an HR interview. Bring your resume and college ID."),
    dict(company="Microsoft", title="Campus Hiring 2026", package="10 - 14 LPA", category="IT", min_cgpa=7.0, max_backlogs=1,
         max_reappears=1, days=20, departments=["CSE", "IT", "ECE"], syllabus=["Arrays", "Strings", "OOP", "DBMS", "OS"],
         description="Online assessment followed by three technical interviews. Location: Hyderabad / Bengaluru."),
    dict(company="L&T", title="Graduate Engineer Trainee", package="6 - 8 LPA", category="Core", min_cgpa=6.5, max_backlogs=2,
         max_reappears=2, days=9, departments=["CSE", "ECE", "Mechanical", "Civil"], syllabus=["Aptitude", "Core Subjects", "Interview"],
         description="Aptitude test and technical interview on core subjects. Includes a 12-month training bond."),
]


def main():
    s = get_store()
    teacher = next(iter(s.list("teachers")), None)
    by = (teacher.get("full_name") or teacher.get("email")) if teacher else None
    have = {(d["company"].lower(), d["title"].lower()) for d in s.list("placement_drives")}
    added = 0
    for x in SAMPLES:
        if (x["company"].lower(), x["title"].lower()) in have:
            continue
        d = {"id": new_id(), "company": x["company"], "title": x["title"], "package": x["package"], "category": x["category"],
             "min_cgpa": x["min_cgpa"], "max_backlogs": x["max_backlogs"], "max_reappears": x["max_reappears"],
             "allowed_departments": x["departments"], "passing_year": 2027,
             "deadline": (date.today() + timedelta(days=x["days"])).isoformat(), "syllabus": x["syllabus"],
             "description": x["description"], "created_by": teacher["id"] if teacher else "seed", "created_by_name": by,
             "created_at": date.today().isoformat()}
        s.set("placement_drives", d["id"], d)
        added += 1
    print(f"Store: {s.kind}. Added {added} sample drive(s); {len(have)} already existed.")


if __name__ == "__main__":
    main()
