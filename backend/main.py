"""
StudySnap AI Backend — FastAPI Application
Provides authenticated RAG endpoints for PDF/DOCX processing, semantic search,
source-cited AI study assistant, chapter summary, and quiz generation.
Enforces Firebase ID token authentication and user data isolation.
"""

import os
import shutil
from typing import List, Dict, Any, Optional
from fastapi import FastAPI, UploadFile, File, Form, Header, HTTPException, Depends
from fastapi.responses import FileResponse, StreamingResponse
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel
import json
import time
import requests
from dotenv import load_dotenv

from backend.document_parser import extract_document, chunk_document
from backend.vector_store import VectorStore, DB_PATH
from backend.rag_engine import (
    RagEngine, RagAnswer, QuizQuestionItem, FlashcardItem, verify_ai_ready, AI_TOKEN, warm_up_models
)
from backend.subscription import SubscriptionManager


load_dotenv(os.path.join(os.path.dirname(__file__), ".env"))
load_dotenv()

FIREBASE_PROJECT_ID = os.environ.get("FIREBASE_PROJECT_ID", "studysnap-7e17c")

app = FastAPI(
    title="StudySnap RAG Backend",
    description="NotebookLM-inspired AI learning engine with verified document citations and Firebase authentication",
    version="2.0.0"
)

# Enable CORS for local Android emulator (10.0.2.2), LAN tablets, and desktop dev
app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)

UPLOAD_DIR = os.environ.get("UPLOAD_DIR", os.path.join(os.path.dirname(__file__), "storage", "uploads"))
os.makedirs(UPLOAD_DIR, exist_ok=True)

db_path = DB_PATH
vector_store = VectorStore(db_path)
rag_engine = RagEngine(vector_store)
subscription_mgr = SubscriptionManager(db_path)


# -------------------------------------------------------------
# Authentication & User Isolation
# -------------------------------------------------------------

VALID_PROJECT_IDS = {"studysnap-7e17c", "studysnap-5bf76"}
FIREBASE_PROJECT_ID = "studysnap-7e17c"

from google.oauth2 import id_token as google_id_token
from google.auth.transport import requests as google_auth_requests
_google_request = google_auth_requests.Request()
_verified_tokens: Dict[str, tuple] = {}

def get_current_user_id(authorization: Optional[str] = Header(None)) -> str:
    """
    Verify Firebase ID Token from Authorization header.
    Extracts and returns the authenticated user's UID for data isolation.
    """
    if not authorization or not authorization.startswith("Bearer "):
        raise HTTPException(
            status_code=401,
            detail="Authentication required: Missing or malformed Bearer token."
        )

    token = authorization[7:].strip()
    if not token:
        raise HTTPException(
            status_code=401,
            detail="Authentication required: Empty Bearer token."
        )

    # Guest/preview token: only when explicitly allowed (start-demo.bat sets it and binds to 127.0.0.1)
    if token in ("demo_local_token", "preview_token", "test_user_token"):
        if os.environ.get("STUDYSNAP_ALLOW_DEMO_TOKEN") == "1":
            return "local_student_user"
        raise HTTPException(status_code=401, detail="Demo token disabled on this server.")

    cached = _verified_tokens.get(token)
    if cached and cached[1] > time.time():
        return cached[0]
    # Checks Google's signature and expiry; a token that is only well-formed is not enough.
    try:
        claims = google_id_token.verify_firebase_token(token, _google_request)
    except Exception:
        raise HTTPException(status_code=401, detail="Invalid or expired Firebase ID token.")
    uid = claims.get("user_id") or claims.get("sub")
    if claims.get("aud") not in VALID_PROJECT_IDS or not uid:
        raise HTTPException(status_code=401, detail="Token is not for the StudySnap Firebase project.")
    _verified_tokens[token] = (uid, float(claims.get("exp", 0)))  # NOTE: unbounded dict, fine for a demo server
    return uid


# -------------------------------------------------------------
# Request & Response Models
# -------------------------------------------------------------

class ChatQueryRequest(BaseModel):
    query: str
    chapter_id: str
    chat_history: Optional[List[Dict[str, Any]]] = None
    mode: str = "ask_ai"  # "ask_ai" or "tutor"
    teaching_action: Optional[str] = None  # "explain_simply", "explain_detailed", "give_example", "step_by_step", "quiz_me", "dont_understand", "evaluate_answer"
    api_key: Optional[str] = None



class SummaryRequest(BaseModel):
    chapter_id: str
    api_key: Optional[str] = None


class KeyPointsRequest(BaseModel):
    chapter_id: str
    api_key: Optional[str] = None


class QuizRequest(BaseModel):
    chapter_id: str
    question_count: int = 10
    api_key: Optional[str] = None


class FlashcardRequest(BaseModel):
    chapter_id: str
    count: int = 6
    api_key: Optional[str] = None


class SetTierRequest(BaseModel):
    tier: str


class GenerateNotesRequest(BaseModel):
    chapter_id: str
    material_id: Optional[str] = None
    topic: Optional[str] = None
    api_key: Optional[str] = None


class ImproveNoteRequest(BaseModel):
    text: str
    action: str = "clarity"
    api_key: Optional[str] = None


class PdfExplainRequest(BaseModel):
    selected_text: str
    chapter_id: Optional[str] = None
    material_id: Optional[str] = None
    page_number: Optional[int] = None
    style: str = "simple"
    api_key: Optional[str] = None



# -------------------------------------------------------------
# Endpoints
# -------------------------------------------------------------

@app.get("/health")
async def health():
    from backend.rag_engine import SUPPORTED_CHAT_MODEL
    from backend.vector_store import SUPPORTED_EMBEDDING_MODEL
    return {
        "status": "healthy",
        "app": "StudySnap AI Engine",
        "version": "2.0.0",
        "firebase_project": FIREBASE_PROJECT_ID,
        "ai_engine": "ollama",
        "ai_ready": verify_ai_ready(),
        "chat_model": SUPPORTED_CHAT_MODEL,
        "embedding_model": SUPPORTED_EMBEDDING_MODEL
    }


# -------------------------------------------------------------
# Subscription & Quota Endpoints
# -------------------------------------------------------------

@app.get("/api/subscription/status")
def get_subscription_status(user_id: str = Depends(get_current_user_id)):
    """
    Returns server-authoritative subscription plan, limits,
    current usage, and remaining allowances for the authenticated user.
    """
    return subscription_mgr.get_user_status(user_id)


# In production, or if dev entitlements are disabled, the route is NOT registered at all (returns 404).
ENVIRONMENT = os.environ.get("ENVIRONMENT", "development").strip().lower()
ALLOW_DEV_ENTITLEMENTS = os.environ.get("ALLOW_DEV_ENTITLEMENTS", "false").strip().lower() in ("true", "1", "yes")

if ENVIRONMENT != "production" and ALLOW_DEV_ENTITLEMENTS:
    @app.post("/api/subscription/dev/set-tier")
    def dev_set_tier(
        req: SetTierRequest,
        user_id: str = Depends(get_current_user_id),
        x_dev_secret: Optional[str] = Header(None)
    ):
        """
        Secure development-only endpoint to modify subscription entitlements.
        Requires:
        1. Verified Firebase user authentication (user_id).
        2. Explicit server-side admin allowlist membership (ADMIN_USER_IDS).
        3. Valid cryptographic developer admin secret (X-Dev-Secret).
        Never registered or exposed in production.
        """
        raw_allowlist = os.environ.get("ADMIN_USER_IDS", "")
        admin_allowlist = {uid.strip() for uid in raw_allowlist.split(",") if uid.strip()}
        if not admin_allowlist or user_id not in admin_allowlist:
            raise HTTPException(
                status_code=403,
                detail="Forbidden: User is not an authorized administrator."
            )

        if not x_dev_secret:
            raise HTTPException(
                status_code=403,
                detail="Forbidden: Developer admin secret header (X-Dev-Secret) is required."
            )
        try:
            return subscription_mgr.set_tier(user_id, req.tier, x_dev_secret)
        except PermissionError as e:
            raise HTTPException(status_code=403, detail=str(e))
        except ValueError as e:
            raise HTTPException(status_code=400, detail=str(e))



@app.post("/api/subscription/track/pdf-export")
def track_pdf_export(user_id: str = Depends(get_current_user_id)):
    """Enforces server-authoritative quota and increments usage for PDF exports."""
    allowed, err = subscription_mgr.check_quota(user_id, "pdf_exports")
    if not allowed:
        raise HTTPException(status_code=429, detail=err)
    subscription_mgr.increment_usage(user_id, "pdf_exports")
    return {"status": "ok", "remaining": subscription_mgr.get_user_status(user_id)["remaining"]["pdf_exports"]}



@app.post("/api/documents/upload")
async def upload_document(
    file: UploadFile = File(...),
    chapter_id: str = Form(...),
    material_id: str = Form(...),
    user_id: str = Depends(get_current_user_id),
):
    """
    Authenticated upload and parse for PDF, DOCX, or TXT documents.
    Extracts text, preserves true page/section numbers, chunks, and creates vector embeddings.
    Enforces user isolation.
    """
    if not file.filename:
        raise HTTPException(status_code=400, detail="Missing filename.")

    allowed, err = subscription_mgr.check_quota(user_id, "document_uploads")
    if not allowed:
        raise HTTPException(status_code=429, detail=err)

    user_upload_dir = os.path.join(UPLOAD_DIR, user_id)
    os.makedirs(user_upload_dir, exist_ok=True)
    save_path = os.path.join(user_upload_dir, f"{material_id}_{file.filename}")

    with open(save_path, "wb") as buffer:
        shutil.copyfileobj(file.file, buffer)

    try:
        parsed = extract_document(save_path, file.filename)
        chunks = chunk_document(parsed, material_id=material_id, chapter_id=chapter_id)

        api_key = AI_TOKEN
        indexed_count, model_used = vector_store.add_material(
            user_id=user_id,
            material_id=material_id,
            chapter_id=chapter_id,
            filename=file.filename,
            doc_format=parsed.format,
            total_units=parsed.total_units,
            total_chars=parsed.total_characters,
            chunks=chunks,
            api_key=api_key,
            force_offline=(not api_key)
        )

        return {
            "status": "success",
            "material_id": material_id,
            "chapter_id": chapter_id,
            "filename": file.filename,
            "format": parsed.format,
            "total_units": parsed.total_units,
            "total_characters": parsed.total_characters,
            "chunks_indexed": indexed_count,
            "embedding_model": model_used,
            "message": f"Successfully indexed {parsed.total_units} units into {indexed_count} searchable chunks."
        }
    except Exception as e:
        raise HTTPException(status_code=500, detail=f"Failed to process document: {str(e)}")


@app.delete("/api/account")
def delete_account_data(user_id: str = Depends(get_current_user_id)):
    """Account deletion: remove every document, chunk, usage and tier row for the caller."""
    import sqlite3
    conn = sqlite3.connect(vector_store.db_path)
    with conn:
        for table in ("document_chunks", "materials", "user_usage", "user_subscriptions"):
            conn.execute(f"DELETE FROM {table} WHERE user_id = ?", (user_id,))
    conn.close()
    shutil.rmtree(os.path.join(UPLOAD_DIR, user_id), ignore_errors=True)
    for key in [k for k in _ready_quizzes if k[0] == user_id]:
        _ready_quizzes.pop(key, None)
    return {"status": "deleted"}


@app.get("/api/documents/chapter/{chapter_id}")
def get_chapter_documents(chapter_id: str, user_id: str = Depends(get_current_user_id)):
    """List indexed documents for a specific chapter strictly owned by the caller."""
    items = vector_store.get_chapter_materials(user_id=user_id, chapter_id=chapter_id)
    return {
        "chapter_id": chapter_id,
        "count": len(items),
        "materials": items
    }


@app.get("/api/documents/download/{material_id}")
def download_document(material_id: str, user_id: str = Depends(get_current_user_id)):
    """Serve physical document file for viewing or caching, strictly scoped to owner."""
    user_upload_dir = os.path.join(UPLOAD_DIR, user_id)
    if os.path.exists(user_upload_dir):
        for f in os.listdir(user_upload_dir):
            if f.startswith(f"{material_id}_"):
                file_path = os.path.join(user_upload_dir, f)
                return FileResponse(file_path, filename=f[len(material_id)+1:], media_type="application/pdf")
    raise HTTPException(status_code=404, detail="Document file not found.")


@app.delete("/api/documents/{material_id}")
def delete_document(material_id: str, user_id: str = Depends(get_current_user_id)):
    """Delete document chunks, vector index, and physical file strictly owned by the caller."""
    vector_store.delete_material(user_id=user_id, material_id=material_id)
    user_upload_dir = os.path.join(UPLOAD_DIR, user_id)
    if os.path.exists(user_upload_dir):
        for f in os.listdir(user_upload_dir):
            if f.startswith(f"{material_id}_"):
                try:
                    os.remove(os.path.join(user_upload_dir, f))
                except OSError:
                    pass
    return {"status": "success", "deleted_material_id": material_id}


@app.on_event("startup")
def _warm_up_ai() -> None:
    """Load the AI models in the background so the first question doesn't wait ~10s."""
    import threading
    threading.Thread(target=warm_up_models, daemon=True).start()


@app.post("/api/chat/stream")
def chat_stream(req: ChatQueryRequest, user_id: str = Depends(get_current_user_id)):
    """
    Same as /api/chat/query, but streams the answer as NDJSON while it is written:
    {"t": "<text piece>"} lines, then one {"done": true, ...full answer, citations...} line.
    """
    allowed, err = subscription_mgr.check_quota(user_id, "chat_queries")
    if not allowed:
        raise HTTPException(status_code=429, detail=err)
    if not req.query.strip():
        raise HTTPException(status_code=400, detail="Query text cannot be empty.")

    import queue, threading
    q: "queue.Queue" = queue.Queue()

    def run() -> None:
        try:
            result = rag_engine.query_assistant(
                user_id=user_id, query=req.query, chapter_id=req.chapter_id,
                chat_history=req.chat_history, mode=req.mode,
                teaching_action=req.teaching_action, api_key=AI_TOKEN,
                on_token=lambda piece: q.put({"t": piece}),
            )
            subscription_mgr.increment_usage(user_id, "chat_queries")
            q.put({"done": True, **result.model_dump()})
        except Exception as e:
            q.put({"error": str(e)})
        q.put(None)

    threading.Thread(target=run, daemon=True).start()

    def lines():
        while (item := q.get()) is not None:
            yield json.dumps(item) + "\n"

    return StreamingResponse(lines(), media_type="application/x-ndjson")


@app.post("/api/chat/attachment")
async def chat_with_attachment(
    file: UploadFile = File(...),
    question: str = Form(...),
    user_id: str = Depends(get_current_user_id),
):
    """
    Answer a question about a file attached in chat (not stored in the library).
    Images go to the local vision model; PDF/DOCX/TXT are read as text for the chat model.
    """
    allowed, err = subscription_mgr.check_quota(user_id, "chat_queries")
    if not allowed:
        raise HTTPException(status_code=429, detail=err)
    if not question.strip():
        raise HTTPException(status_code=400, detail="Question cannot be empty.")

    data = await file.read()
    if not data or len(data) > 8 * 1024 * 1024:
        raise HTTPException(status_code=400, detail="Attach a file up to 8 MB.")
    name = file.filename or "attachment"
    is_image = (file.content_type or "").startswith("image/") or name.lower().endswith((".jpg", ".jpeg", ".png", ".webp"))

    try:
        answer = rag_engine.answer_about_attachment(question, name, data, is_image)
    except RuntimeError as e:
        raise HTTPException(status_code=503, detail=str(e))
    subscription_mgr.increment_usage(user_id, "chat_queries")
    return {"answer": answer, "filename": name}


@app.post("/api/chat/query", response_model=RagAnswer)
def chat_query(
    req: ChatQueryRequest,
    user_id: str = Depends(get_current_user_id),
):
    """
    Authenticated RAG Assistant Query with real document citations.
    Returns answer, citations (filename + page/section + excerpt), and match stats.
    Enforces subscription quotas and tracks usage.
    """
    allowed, err = subscription_mgr.check_quota(user_id, "chat_queries")
    if not allowed:
        raise HTTPException(status_code=429, detail=err)

    if not req.query.strip():
        raise HTTPException(status_code=400, detail="Query text cannot be empty.")

    api_key = req.api_key or AI_TOKEN
    result = rag_engine.query_assistant(
        user_id=user_id,
        query=req.query,
        chapter_id=req.chapter_id,
        chat_history=req.chat_history,
        mode=req.mode,
        teaching_action=req.teaching_action,
        api_key=api_key
    )
    # Increment usage count only upon successful completion
    subscription_mgr.increment_usage(user_id, "chat_queries")
    return result


@app.post("/api/generate/summary")
def generate_summary(
    req: SummaryRequest,
    user_id: str = Depends(get_current_user_id),
):
    """Generate multi-document academic summary of a chapter with citations."""
    allowed, err = subscription_mgr.check_quota(user_id, "summary_generations")
    if not allowed:
        raise HTTPException(status_code=429, detail=err)

    api_key = req.api_key or AI_TOKEN
    res = rag_engine.generate_summary(user_id=user_id, chapter_id=req.chapter_id, api_key=api_key)
    subscription_mgr.increment_usage(user_id, "summary_generations")
    return res


@app.post("/api/generate/key_points")
def generate_key_points(
    req: KeyPointsRequest,
    user_id: str = Depends(get_current_user_id),
):
    """Extract structured key concepts grounded in chapter documents with citations."""
    allowed, err = subscription_mgr.check_quota(user_id, "summary_generations")
    if not allowed:
        raise HTTPException(status_code=429, detail=err)

    api_key = req.api_key or AI_TOKEN
    res = rag_engine.generate_key_points(user_id=user_id, chapter_id=req.chapter_id, api_key=api_key)
    subscription_mgr.increment_usage(user_id, "summary_generations")
    return res


# ---- Quiz prefetch --------------------------------------------------------
# A 10-question quiz takes the local model ~30s, so quizzes are prepared ahead
# (when a chapter is opened, and right after one is served) and handed out instantly.
# NOTE: in-memory, per backend process; a restart just means one slow quiz.
import threading as _threading
_ready_quizzes: Dict[tuple, List[Any]] = {}
_preparing: Dict[tuple, Any] = {}  # key -> threading.Event set when that preparation finishes
_prep_lock = _threading.Lock()


def _prepare_quiz_in_background(user_id: str, chapter_id: str) -> None:
    key = (user_id, chapter_id)
    with _prep_lock:
        if key in _preparing or key in _ready_quizzes:
            return
        done = _threading.Event()
        _preparing[key] = done

    def work() -> None:
        import time as _t
        start = _t.time()
        try:
            quiz = rag_engine.generate_quiz(user_id=user_id, chapter_id=chapter_id, question_count=10, api_key=AI_TOKEN)
            if len(quiz) >= 10:
                _ready_quizzes[key] = quiz
            print(f"[QUIZ] prepared {len(quiz)} questions for {chapter_id} in {_t.time() - start:.1f}s")
        except Exception as e:
            print(f"[QUIZ] preparing {chapter_id} failed: {e}")
        finally:
            with _prep_lock:
                _preparing.pop(key, None)
            done.set()

    _threading.Thread(target=work, daemon=True).start()


class PrefetchRequest(BaseModel):
    chapter_id: str


@app.post("/api/prefetch")
def prefetch(req: PrefetchRequest, user_id: str = Depends(get_current_user_id)):
    """Called when a chapter opens: start preparing its quiz so 'Quiz' is instant."""
    indexed = bool(vector_store.get_chapter_materials(user_id, req.chapter_id))
    if indexed:
        _prepare_quiz_in_background(user_id, req.chapter_id)
    return {"status": "ok", "indexed": indexed}  # not indexed -> the app uploads its local copies


@app.post("/api/generate/quiz", response_model=List[QuizQuestionItem])
def generate_quiz(
    req: QuizRequest,
    user_id: str = Depends(get_current_user_id),
):
    """Generate exam-style MCQ questions directly grounded in user's documents."""
    allowed, err = subscription_mgr.check_quota(user_id, "quiz_generations")
    if not allowed:
        raise HTTPException(status_code=429, detail=err)

    # A quiz for this chapter may already be in the works: wait for it instead of doubling the work
    in_progress = _preparing.get((user_id, req.chapter_id))
    if in_progress is not None:
        in_progress.wait(timeout=110)
    res = _ready_quizzes.pop((user_id, req.chapter_id), None)
    if res is None or len(res) < min(6, req.question_count):
        # After waiting on a failed prefetch only one more try fits the app's time limit
        res = rag_engine.generate_quiz(
            user_id=user_id, chapter_id=req.chapter_id,
            question_count=req.question_count, api_key=AI_TOKEN,
            tries=1 if in_progress is not None else 3,
        )
    if res:
        subscription_mgr.increment_usage(user_id, "quiz_generations")
        _prepare_quiz_in_background(user_id, req.chapter_id)  # the next quiz is ready instantly
    return res[:req.question_count]


@app.post("/api/generate/flashcards", response_model=List[FlashcardItem])
def generate_flashcards(
    req: FlashcardRequest,
    user_id: str = Depends(get_current_user_id),
):
    """Generate interactive revision flashcards citing source documents."""
    allowed, err = subscription_mgr.check_quota(user_id, "flashcard_generations")
    if not allowed:
        raise HTTPException(status_code=429, detail=err)

    api_key = req.api_key or AI_TOKEN
    res = rag_engine.generate_flashcards(
        user_id=user_id,
        chapter_id=req.chapter_id,
        count=req.count,
        api_key=api_key
    )
    subscription_mgr.increment_usage(user_id, "flashcard_generations")
    return res


@app.post("/api/notes/generate")
def generate_notes(
    req: GenerateNotesRequest,
    user_id: str = Depends(get_current_user_id),
):
    """Generate structured study notes grounded in chapter documents or general knowledge."""
    allowed, err = subscription_mgr.check_quota(user_id, "summary_generations")
    if not allowed:
        raise HTTPException(status_code=429, detail=err)

    api_key = req.api_key or AI_TOKEN
    res = rag_engine.generate_smart_notes(
        user_id=user_id,
        chapter_id=req.chapter_id,
        material_id=req.material_id,
        topic=req.topic,
        api_key=api_key
    )
    subscription_mgr.increment_usage(user_id, "summary_generations")
    return res


@app.post("/api/notes/improve")
def improve_note(
    req: ImproveNoteRequest,
    user_id: str = Depends(get_current_user_id),
):
    """Enhance and refine note text using the local AI with specific academic focus."""
    if not req.text.strip():
        raise HTTPException(status_code=400, detail="Note text cannot be empty.")

    allowed, err = subscription_mgr.check_quota(user_id, "chat_queries")
    if not allowed:
        raise HTTPException(status_code=429, detail=err)

    api_key = req.api_key or AI_TOKEN
    try:
        res = rag_engine.improve_note(
            text=req.text,
            action=req.action,
            api_key=api_key
        )
        subscription_mgr.increment_usage(user_id, "chat_queries")
        return res
    except HTTPException:
        raise
    except Exception as e:
        raise HTTPException(status_code=503, detail=f"StudySnap AI is temporarily unavailable: {str(e)}")


@app.post("/api/pdf/explain")
def explain_pdf_passage(
    req: PdfExplainRequest,
    user_id: str = Depends(get_current_user_id),
):
    """
    Explain selected PDF text with academic grounding, citations, and 4 dimensions:
    simple, detailed, example, and important terms.
    Enforces user isolation and chat_queries quota.
    """
    if not req.selected_text.strip():
        raise HTTPException(status_code=400, detail="Selected text cannot be empty.")

    allowed, err = subscription_mgr.check_quota(user_id, "chat_queries")
    if not allowed:
        raise HTTPException(status_code=429, detail=err)

    api_key = req.api_key or AI_TOKEN
    try:
        res = rag_engine.explain_pdf_passage(
            user_id=user_id,
            selected_text=req.selected_text,
            chapter_id=req.chapter_id,
            material_id=req.material_id,
            page_number=req.page_number,
            style=req.style,
            api_key=api_key
        )
        subscription_mgr.increment_usage(user_id, "chat_queries")
        return res
    except HTTPException:
        raise
    except Exception as e:
        raise HTTPException(status_code=503, detail=f"StudySnap AI explanation is temporarily unavailable: {str(e)}")


if __name__ == "__main__":
    import uvicorn
    host = os.environ.get("HOST", "0.0.0.0")
    port = int(os.environ.get("PORT", "8000"))
    uvicorn.run("backend.main:app", host=host, port=port, reload=True)

