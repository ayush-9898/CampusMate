"""Document ingestion (PDF page-grounded chunks), retrieval, Gemini grounding with offline fallback."""
import json
import math
import os
import re
from collections import Counter
from pathlib import Path
from typing import Optional

from .db import DATA_DIR, get_store, new_id

DOC_DIR = DATA_DIR / "documents"
DOC_TYPES = ["handbook", "policy", "placement_notice", "job_description", "syllabus", "circular", "study_material"]
STOP = set("a an the is are of to in for on and or what how when where which who does do be by with from at as it this that can i my me your".split())


def tokens(text: str) -> list[str]:
    return [t for t in re.findall(r"[a-z0-9\.]+", text.lower()) if t not in STOP and len(t) > 1]


def extract_pages(path: Path) -> list[str]:
    if path.suffix.lower() == ".pdf":
        from pypdf import PdfReader

        return [(p.extract_text() or "") for p in PdfReader(str(path)).pages]
    if path.suffix.lower() == ".pptx":
        return extract_pptx(path)
    return [path.read_text(errors="ignore")]


def extract_pptx(path: Path) -> list[str]:
    """One 'page' per slide: shape text, tables and speaker notes."""
    from pptx import Presentation

    pages = []
    for slide in Presentation(str(path)).slides:
        parts = []
        title = slide.shapes.title.text_frame.text.strip() if slide.shapes.title is not None and slide.shapes.title.has_text_frame else ""
        if title:
            parts.append(title)
        for shape in slide.shapes:
            if shape.has_text_frame and not (slide.shapes.title is not None and shape.shape_id == slide.shapes.title.shape_id):
                for para in shape.text_frame.paragraphs:
                    txt = "".join(r.text for r in para.runs).strip()
                    if txt:
                        parts.append(("    " * para.level) + "\u2022 " + txt if len(txt) < 200 else txt)
            if getattr(shape, "has_table", False) and shape.has_table:
                for row in shape.table.rows:
                    parts.append(" | ".join(c.text for c in row.cells))
        if slide.has_notes_slide:
            parts.append(slide.notes_slide.notes_text_frame.text)
        pages.append("\n".join(p for p in parts if p and p.strip()))
    return pages


def clean_page(text: str) -> str:
    """Tidy whitespace but keep line breaks, so headings, bullets and paragraphs survive for the reader."""
    lines = [re.sub(r"[ \t\u00a0]+", " ", ln).strip() for ln in text.replace("\r", "").split("\n")]
    out, blank = [], 0
    for ln in lines:
        if not ln:
            blank += 1
            if blank == 1 and out:
                out.append("")
            continue
        blank = 0
        out.append(ln)
    return "\n".join(out).strip()


def chunk_pages(pages: list[str], size: int = 700) -> list[dict]:
    chunks = []
    for pno, text in enumerate(pages, start=1):
        text = clean_page(text)
        for i in range(0, len(text), size):
            piece = text[i : i + size]
            if piece:
                chunks.append({"page": pno, "text": piece})
    return chunks


MAX_CHARS = 700_000  # keeps a document under Firestore's 1 MiB limit


def ingest_file(path: Path, title: Optional[str] = None, doc_type: str = "study_material",
                uploader: str = "system", audience: str = "all", doc_id: Optional[str] = None,
                owner_id: Optional[str] = None, require_text: bool = False) -> dict:
    store = get_store()
    pages = extract_pages(path)
    chunks = chunk_pages(pages)
    if require_text and not chunks:
        raise ValueError("no readable text")
    kept, total, truncated = [], 0, False
    for c in chunks:
        total += len(c["text"])
        if total > MAX_CHARS:
            truncated = True
            break
        kept.append(c)
    doc = {
        "id": doc_id or new_id(),
        "title": title or path.stem.replace("_", " "),
        "doc_type": doc_type if doc_type in DOC_TYPES else "study_material",
        "filename": path.name,
        "uploader": uploader,
        "audience": audience,  # all | student | teacher | private (owner only)
        "owner_id": owner_id,
        "pages": len(pages),
        "truncated": truncated,
        "chunks": kept,
    }
    store.set("documents", doc["id"], doc)
    return doc


def ingest_local_dir() -> int:
    """Auto-index PDFs placed in data/documents/ that are not yet indexed."""
    DOC_DIR.mkdir(parents=True, exist_ok=True)
    store = get_store()
    known = {d["filename"] for d in store.list("documents")}
    n = 0
    for p in sorted(DOC_DIR.glob("*.pdf")):
        if p.name not in known:
            ingest_file(p, doc_type="handbook")
            n += 1
    return n


def visible(doc: dict, role: str, user_id: Optional[str] = None) -> bool:
    """Private (personal) uploads are visible only to their owner and never feed the official chat."""
    aud = doc.get("audience", "all")
    if aud == "private":
        return user_id is not None and doc.get("owner_id") == user_id
    return aud in ("all", role)


def public_doc(d: dict) -> dict:
    return {k: v for k, v in d.items() if k != "chunks"}


def doc_pages(d: dict) -> list[str]:
    """Rebuild readable per-page text from stored chunks (works for PDF, TXT and PPTX alike)."""
    by_page: dict[int, list[str]] = {}
    for c in d.get("chunks", []):
        by_page.setdefault(c["page"], []).append(c["text"])
    n = d.get("pages") or (max(by_page) if by_page else 0)
    return ["".join(by_page.get(i, [])) for i in range(1, n + 1)]


def retrieve(question: str, role: str, k: int = 4, only: Optional[dict] = None) -> list[dict]:
    docs = [only] if only else [d for d in get_store().list("documents") if visible(d, role)]
    q = tokens(question)
    if not q:
        return []
    corpus = [(d, c) for d in docs for c in d["chunks"]]
    if not corpus:
        return []
    df = Counter()
    toks = []
    for _, c in corpus:
        t = tokens(c["text"])
        toks.append(t)
        df.update(set(t))
    N = len(corpus)
    avg = sum(len(t) for t in toks) / N or 1
    scored = []
    for (d, c), t in zip(corpus, toks):
        tf = Counter(t)
        s = 0.0
        for w in q:
            if w in tf:
                idf = math.log(1 + (N - df[w] + 0.5) / (df[w] + 0.5))
                s += idf * tf[w] * 2.2 / (tf[w] + 1.2 * (0.25 + 0.75 * len(t) / avg))
        if s > 0:
            scored.append((s, d, c))
    scored.sort(key=lambda x: -x[0])
    return [{"score": s, "doc_id": d["id"], "title": d["title"], "page": c["page"], "text": c["text"]}
            for s, d, c in scored[:k]]


def _gemini(prompt: str) -> Optional[str]:
    key = os.getenv("GEMINI_API_KEY")
    if not key:
        return None
    try:
        import google.generativeai as genai

        genai.configure(api_key=key)
        model = genai.GenerativeModel(os.getenv("GEMINI_MODEL", "gemini-1.5-flash"))
        return model.generate_content(prompt).text
    except Exception:
        return None


def gemini_json(prompt: str):
    out = _gemini(prompt)
    if not out:
        return None
    m = re.search(r"(\{.*\}|\[.*\])", out, re.S)
    try:
        return json.loads(m.group(1)) if m else None
    except Exception:
        return None


SUMMARY_RE = re.compile(r"summar|overview|outline|key points?|main points?|gist|tl;?dr|explain (this|the|it)|"
                        r"what('?s| is) (this|it|the (file|document|ppt|pdf|slides?))|about (this|the) (file|document|ppt|pdf|slides?)|"
                        r"topics?|covers?|contents?|notes", re.I)
DOC_FOLLOWUPS = ["Summarise this document", "List the key points", "What topics does it cover?"]


def _gist(page: str) -> tuple[str, str]:
    """(title, one-line gist) of a page/slide from its first lines."""
    lines = [ln.strip(" \u2022-*\t") for ln in page.split("\n") if ln.strip()]
    if not lines:
        return "", ""
    title = lines[0] if len(lines[0]) <= 80 else lines[0][:77] + "..."
    rest = " ".join(lines[1:])
    cut = re.split(r"(?<=[.!?])\s", rest, maxsplit=1)[0] if rest else ""
    return title, (cut[:150] + ("..." if len(cut) > 150 else ""))


def doc_summary(d: dict) -> str:
    """Whole-document overview: Gemini when configured, otherwise a page-by-page outline built from the text."""
    pages = doc_pages(d)
    unit = "Slide" if str(d.get("filename", "")).lower().endswith(".pptx") else "Page"
    full = "\n\n".join(f"[{unit} {i}] {t}" for i, t in enumerate(pages, 1) if t.strip())
    ai = _gemini("Summarise the document below for a student: 1 short paragraph, then 5-8 key bullet points. "
                 "Use only the text provided.\n\n" + full[:14000]) if full else None
    if ai:
        return ai.strip()
    rows = []
    for i, t in enumerate(pages, 1):
        title, gist = _gist(t)
        if title:
            rows.append(f"\u2022 {unit} {i}: {title}" + (f" \u2014 {gist}" if gist else ""))
    if not rows:
        return "This file has no readable text, so I can't summarise it."
    shown = rows[:25]
    more = f"\n\u2026and {len(rows) - 25} more {unit.lower()}s." if len(rows) > 25 else ""
    return f'Here is an overview of "{d["title"]}" ({len(pages)} {unit.lower()}s):\n' + "\n".join(shown) + more


def answer(question: str, role: str, only: Optional[dict] = None) -> dict:
    hits = retrieve(question, role, only=only)
    if only and (not hits or SUMMARY_RE.search(question)):
        intro = "" if SUMMARY_RE.search(question) else "I couldn't find that exact point in the file. Here is what it covers instead:\n"
        return {"answer": intro + doc_summary(only), "grounded": True,
                "sources": [{"doc_id": only["id"], "title": only["title"], "page": 1}], "followups": DOC_FOLLOWUPS}
    if not hits:
        where = f'the attached document "{only["title"]}"' if only else "the official university documents"
        return {"answer": f"I couldn't find this in {where}, so I can't answer reliably. "
                          + ("Try rephrasing, or ask about something covered in the file." if only else "Please check with the administration office."),
                "grounded": False, "sources": [], "followups": ["Show available documents", "Placement eligibility rules"]}
    ctx = "\n\n".join(f"[{h['title']} - Page {h['page']}] {h['text']}" for h in hits)
    prompt = ("Answer ONLY from the context below. If the context lacks the answer, say you don't know. "
              "Be concise.\n\nCONTEXT:\n" + ctx + f"\n\nQUESTION: {question}")
    text = _gemini(prompt)
    if not text:  # offline extractive fallback
        best = hits[0]
        sents = re.split(r"(?<=[.!?])\s+", best["text"])
        qs = set(tokens(question))
        ranked = sorted(sents, key=lambda s: -len(qs & set(tokens(s))))
        text = " ".join(ranked[:2]).strip()
    seen, sources = set(), []
    for h in hits[:3]:
        key = (h["doc_id"], h["page"])
        if key not in seen:
            seen.add(key)
            sources.append({"doc_id": h["doc_id"], "title": h["title"], "page": h["page"]})
    return {"answer": text, "grounded": True, "sources": sources, "followups": DOC_FOLLOWUPS if only else followups(question)}


def followups(question: str) -> list[str]:
    q = question.lower()
    if "cgpa" in q or "placement" in q:
        return ["Backlog rules", "Eligible branches"]
    if "fee" in q or "exam" in q:
        return ["Important deadlines", "Late fee policy"]
    return ["Related policies", "Important deadlines"]
