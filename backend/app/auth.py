"""Authentication: Firebase ID tokens (incl. Google Sign-In) with local dev session tokens as fallback."""
import hashlib
import hmac
import os
import secrets
import time
from typing import Optional

from fastapi import Depends, Header, HTTPException

from .db import get_store

SECRET = os.getenv("CAMPUSMATE_SECRET", "dev-secret-change-me")
TOKEN_TTL = 60 * 60 * 24 * 7


def hash_password(pw: str, salt: Optional[str] = None) -> str:
    salt = salt or secrets.token_hex(8)
    h = hashlib.pbkdf2_hmac("sha256", pw.encode(), salt.encode(), 60_000).hex()
    return f"{salt}${h}"


def verify_password(pw: str, stored: str) -> bool:
    try:
        salt, _ = stored.split("$", 1)
    except ValueError:
        return False
    return hmac.compare_digest(hash_password(pw, salt), stored)


def make_token(uid: str) -> str:
    exp = int(time.time()) + TOKEN_TTL
    msg = f"{uid}.{exp}"
    sig = hmac.new(SECRET.encode(), msg.encode(), hashlib.sha256).hexdigest()
    return f"dev.{msg}.{sig}"


def parse_dev_token(token: str) -> Optional[str]:
    try:
        _, uid, exp, sig = token.split(".")
    except ValueError:
        return None
    msg = f"{uid}.{exp}"
    good = hmac.new(SECRET.encode(), msg.encode(), hashlib.sha256).hexdigest()
    if not hmac.compare_digest(sig, good) or int(exp) < time.time():
        return None
    return uid


def verify_firebase_token(token: str) -> Optional[dict]:
    """Returns claims {uid,email,name,picture} or None. Needs FIREBASE_CREDENTIALS (service account)."""
    if os.getenv("CAMPUSMATE_TEST_GOOGLE") == "1" and token.startswith("test-google:"):
        _, email, name = token.split(":", 2)
        return {"uid": "g_" + hashlib.md5(email.encode()).hexdigest()[:12], "email": email, "name": name}
    from .db import firebase_credentials_path

    cred = firebase_credentials_path()
    if not cred:
        return None
    try:
        import firebase_admin
        from firebase_admin import auth as fb_auth
        from firebase_admin import credentials

        if not firebase_admin._apps:
            firebase_admin.initialize_app(credentials.Certificate(cred))
        c = fb_auth.verify_id_token(token)
        return {"uid": c["uid"], "email": c.get("email", ""), "name": c.get("name", ""), "picture": c.get("picture")}
    except Exception as e:
        print(f"[auth] Firebase token verification failed: {e}")
        return None


def find_user(uid: str) -> Optional[dict]:
    s = get_store()
    return s.get("students", uid) or s.get("teachers", uid)


def find_user_by_email(email: str) -> Optional[dict]:
    s = get_store()
    for col in ("students", "teachers"):
        for u in s.list(col, lambda r: r.get("email") == email):
            return u
    return None


def current_user(authorization: Optional[str] = Header(None)) -> dict:
    if not authorization or not authorization.lower().startswith("bearer "):
        raise HTTPException(401, "Missing bearer token")
    token = authorization.split(" ", 1)[1].strip()
    uid = parse_dev_token(token) if token.startswith("dev.") else None
    if uid is None:
        claims = verify_firebase_token(token)
        uid = claims["uid"] if claims else None
    if uid is None:
        raise HTTPException(401, "Invalid or expired token")
    user = find_user(uid)
    if not user:
        raise HTTPException(401, "User not found")
    return user


def require_teacher(user: dict = Depends(current_user)) -> dict:
    if user["role"] != "teacher":
        raise HTTPException(403, "Faculty only")
    return user


def require_student(user: dict = Depends(current_user)) -> dict:
    if user["role"] != "student":
        raise HTTPException(403, "Students only")
    return user


def col_for(role: str) -> str:
    return "students" if role == "student" else "teachers"


def public_user(u: dict) -> dict:
    return {k: v for k, v in u.items() if k != "password_hash"}
