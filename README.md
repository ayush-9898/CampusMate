# CampusMate AI

Android (Jetpack Compose, Material3) + FastAPI backend, built from the feature spec and UI mockups.

```
backend/   FastAPI API, RAG, placement engine, 25 pytest tests
android/   Compose app (open this folder in Android Studio)
```

## Backend

```bash
cd backend
pip install -r requirements.txt
python seed.py                      # demo users, drives, sample policy PDF
uvicorn app.main:app --reload       # http://localhost:8000/docs
pytest -q                           # 25 tests
```

Demo logins: student `ayush@campus.edu` / `Student@123`, faculty `faculty@campus.edu` / `Faculty@123`.

| Env var | Purpose |
|---|---|
| `GEMINI_API_KEY` | Gemini answers/quizzes. Without it, answers are extracted from the retrieved text and quizzes use cloze generation |
| `FIREBASE_CREDENTIALS` | Path to a Firebase service-account JSON. Enables Google token verification and Firestore storage |
| `CAMPUSMATE_SECRET` | Signs local session tokens (change it) |
| `CAMPUSMATE_DATA` | Data dir (default `backend/data`). PDFs placed in `data/documents/` are auto-indexed on startup |

Without `FIREBASE_CREDENTIALS` the backend uses a local JSON store and email/password dev tokens, so everything runs offline.

**Seeing data in the Firebase console**
- *Authentication > Users* is filled by the Android app itself when someone signs in with Google (needs the right `google-services.json`, then a Gradle re-sync and reinstall).
- *Firestore Database* (collections `students`, `teachers`, `chats`, `tasks`, ...) is written only by the backend, and only when it is started with `FIREBASE_CREDENTIALS=/path/to/serviceAccount.json` for the same project (create the Firestore database in Native mode first). The server logs `[db] Using Firestore` on startup, and `GET /health` returns `"store": "firestore"` (or `"local"`). If you see `"local"`, nothing is going to Firestore.

## Android

1. In Firebase console: create a project, add an Android app (`com.campusmate.ai`, add your debug SHA-1), enable **Authentication > Google**, download `google-services.json` into `android/app/`.
2. In `android/gradle.properties` set `GOOGLE_WEB_CLIENT_ID` (the *Web* client ID listed under Authentication > Google) and `CAMPUSMATE_API_URL` (`http://10.0.2.2:8000/` for the emulator, your LAN IP on a device).
3. Run the backend with `FIREBASE_CREDENTIALS` pointing at the service account for the same project.
4. Open `android/` in Android Studio, sync, run.

Email/password login works without Firebase; the Google button shows a setup hint until steps 1-2 are done.

## Where the spec items live

- Two roles, separate collections (`students/`, `teachers/`), role migration: `app/main.py` `/users/me/role`
- Validation (10-digit phone with +91 strip, email regex, password policy): `app/models.py`, mirrored in `Validate` (Android)
- Onboarding gate on `is_profile_completed`: `Gate.Onboarding` in `AppViewModel` / `ProfileCreationScreen`
- Avatar upload/serve with type, 5MB and path-traversal checks: `/users/me/photo`, `/users/photo/{file}`
- Document repository + page-cited RAG chat with sessions and follow-ups: `app/rag.py`, `/chat/*`
- Deterministic eligibility, one-click registration, deadline enforcement, prep plans, readiness %: `app/placement.py`, `/placement/*`
- Document-grounded practice quizzes, grading, weak topics: `/practice/*`
- Role-isolated rooms: `/discussions/*`
- Notice extraction, proposal approve/reject, tasks, 1-day-before reminders: `/notices`, `/tasks/*`, `/notifications`
- Faculty uploads of notices, drives and documents notify students: `notify()` in `app/main.py`; Android `FacultyPublishScreen`
- Google login: `GoogleSignIn.kt` (Credential Manager -> Firebase) + `POST /auth/google`
- Animations: `ui/components/Components.kt` (press-bounce haptics, staggered entrances, animated progress rings, count-up numbers, shimmer, floating/pulsing icons, typing dots, animated screen transitions)
