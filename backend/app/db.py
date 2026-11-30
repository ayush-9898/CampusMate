"""Storage layer: Firestore when configured, otherwise a local JSON-file store.

Collections mirror the spec: students, teachers, documents, chats, placement_drives,
registrations, prep_plans, quizzes, attempts, discussion_messages, tasks, notifications.
"""
import json
import os
import threading
import uuid
from pathlib import Path
from dotenv import load_dotenv

load_dotenv(Path(__file__).resolve().parent.parent / '.env')
from typing import Any, Callable, Optional

DATA_DIR = Path(os.getenv("CAMPUSMATE_DATA", Path(__file__).resolve().parent.parent / "data"))


def new_id() -> str:
    return uuid.uuid4().hex[:16]


class LocalStore:
    kind = "local"

    def __init__(self, path: Optional[Path] = None):
        self.path = Path(path) if path else DATA_DIR / "store.json"
        self.path.parent.mkdir(parents=True, exist_ok=True)
        self._lock = threading.RLock()
        self._data: dict[str, dict[str, dict]] = {}
        if self.path.exists():
            try:
                self._data = json.loads(self.path.read_text())
            except Exception:
                self._data = {}

    def _flush(self):
        tmp = self.path.with_suffix(".tmp")
        tmp.write_text(json.dumps(self._data, default=str))
        tmp.replace(self.path)

    def get(self, col: str, doc_id: str) -> Optional[dict]:
        with self._lock:
            d = self._data.get(col, {}).get(doc_id)
            return json.loads(json.dumps(d)) if d is not None else None

    def set(self, col: str, doc_id: str, doc: dict) -> dict:
        with self._lock:
            self._data.setdefault(col, {})[doc_id] = json.loads(json.dumps(doc, default=str))
            self._flush()
            return doc

    def update(self, col: str, doc_id: str, fields: dict) -> Optional[dict]:
        with self._lock:
            cur = self.get(col, doc_id)
            if cur is None:
                return None
            cur.update(fields)
            return self.set(col, doc_id, cur)

    def delete(self, col: str, doc_id: str) -> None:
        with self._lock:
            self._data.get(col, {}).pop(doc_id, None)
            self._flush()

    def list(self, col: str, where: Optional[Callable[[dict], bool]] = None) -> list[dict]:
        with self._lock:
            rows = [json.loads(json.dumps(v)) for v in self._data.get(col, {}).values()]
        return [r for r in rows if where is None or where(r)]


class FirestoreStore:
    kind = "firestore"

    def __init__(self, client):
        self.c = client

    def get(self, col, doc_id):
        s = self.c.collection(col).document(doc_id).get()
        return s.to_dict() if s.exists else None

    def set(self, col, doc_id, doc):
        self.c.collection(col).document(doc_id).set(doc)
        return doc

    def update(self, col, doc_id, fields):
        ref = self.c.collection(col).document(doc_id)
        if not ref.get().exists:
            return None
        ref.update(fields)
        return ref.get().to_dict()

    def delete(self, col, doc_id):
        self.c.collection(col).document(doc_id).delete()

    def list(self, col, where=None):
        rows = [d.to_dict() for d in self.c.collection(col).stream()]
        return [r for r in rows if where is None or where(r)]


_store = None


def get_store():
    global _store
    if _store is None:
        _store = _build_store()
    return _store


def set_store(s):
    global _store
    _store = s


def firebase_credentials_path():
    return os.getenv("FIREBASE_CREDENTIALS") or os.getenv("GOOGLE_APPLICATION_CREDENTIALS")


def get_firebase_cert():
    cred = firebase_credentials_path()
    if not cred:
        return None
    from firebase_admin import credentials
    cred_str = cred.strip()
    if cred_str.startswith("{"):
        import json
        return credentials.Certificate(json.loads(cred_str))
    return credentials.Certificate(cred)


def _build_store():
    cert = get_firebase_cert()
    if cert and os.getenv("USE_FIRESTORE", "1") == "1":
        # No silent fallback: if Firestore is configured but broken, fail loudly so data isn't written elsewhere.
        import firebase_admin
        from firebase_admin import firestore

        if not firebase_admin._apps:
            firebase_admin.initialize_app(cert)
        print("[db] Using Firestore")
        return FirestoreStore(firestore.client())
    print("[db] Using LOCAL JSON store (data/store.json). Set FIREBASE_CREDENTIALS to write to Firestore.")
    return LocalStore()
