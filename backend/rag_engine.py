"""
StudySnap RAG Engine (Retrieval-Augmented Generation)
NotebookLM-inspired academic tutor with verified document citations,
multi-document synthesis, and grounded quiz/flashcard generation.
Enforces user isolation and genuine citation extraction.
"""

import os
import time
import json
import re
from typing import Any, Callable, Dict, List, Optional
from pydantic import BaseModel
from backend.vector_store import VectorStore


class Citation(BaseModel):
    filename: str
    page_number: Optional[int] = None
    location_label: str
    excerpt: str
    similarity_score: float


class RagAnswer(BaseModel):
    answer: str
    citations: List[Citation]
    source_chunks_found: int
    language: str
    engine_mode: str  # "ai_rag" or "offline_local"
    model_used: str


class QuizQuestionItem(BaseModel):
    prompt: str
    answers: List[str]
    correct: int
    explanation: str
    source_document: str
    location_label: str
    page_number: Optional[int] = None


class FlashcardItem(BaseModel):
    front: str
    back: str
    source_document: str
    location_label: str
    page_number: Optional[int] = None


def detect_language(text: str) -> str:
    """Default to English. Only switch to Bahasa Melayu if explicitly prompted."""
    lower = text.lower()
    if "dalam bahasa melayu" in lower or "in malay" in lower or "terjemah" in lower:
        return "ms"
    malay_phrases = [
        "apakah maksud", "terangkan konsep", "jelaskan bagaimana", "senaraikan ciri"
    ]
    if any(p in lower for p in malay_phrases):
        return "ms"
    return "en"


# Local, free AI via Ollama (https://ollama.com). Change the model with OLLAMA_CHAT_MODEL.
OLLAMA_URL = os.environ.get("OLLAMA_URL", "http://127.0.0.1:11434")
SUPPORTED_CHAT_MODEL = os.environ.get("OLLAMA_CHAT_MODEL", "llama3:latest")
# Not a secret: every caller only checks that "an AI is configured", so this keeps that gate open.
AI_TOKEN = "ollama"
VISION_MODEL = os.environ.get("OLLAMA_VISION_MODEL", "qwen2.5vl:3b")


# Keep models in GPU memory instead of Ollama's default 5-minute unload (a reload costs ~7s).
KEEP_ALIVE = os.environ.get("OLLAMA_KEEP_ALIVE", "4h")
# 4096 keeps llama3's cache on an 8GB GPU (~58 tok/s vs ~33 at 8192). Use one value
# everywhere: a different num_ctx makes Ollama reload the model.
NUM_CTX = int(os.environ.get("OLLAMA_NUM_CTX", "4096"))


def _ollama_post(path: str, body: Dict[str, Any], timeout: float) -> Dict[str, Any]:
    import requests
    r = requests.post(f"{OLLAMA_URL}{path}", json={"keep_alive": KEEP_ALIVE, **body}, timeout=timeout)
    r.raise_for_status()
    return r.json()


def warm_up_models() -> None:
    """Load the chat and embedding models into memory so the first question is fast."""
    from backend.vector_store import SUPPORTED_EMBEDDING_MODEL
    for path, body in (("/api/generate", {"model": SUPPORTED_CHAT_MODEL, "prompt": ""}),
                       ("/api/embed", {"model": SUPPORTED_EMBEDDING_MODEL, "input": "warm up"})):
        try:
            _ollama_post(path, body, timeout=120)
        except Exception:
            pass  # Ollama not running yet; requests will report it


def verify_ai_ready(api_key: str = "") -> bool:
    """True when the local Ollama server is running and has the chat model."""
    try:
        import requests
        tags = requests.get(f"{OLLAMA_URL}/api/tags", timeout=3).json().get("models", [])
        return any(m.get("name") == SUPPORTED_CHAT_MODEL for m in tags)
    except Exception:
        return False


def call_llm(prompt: str, api_key: str = "", model_name: str = SUPPORTED_CHAT_MODEL,
             on_token: Optional[Callable[[str], None]] = None, schema: Optional[Dict[str, Any]] = None) -> str:
    """Generate text with the local Ollama model. With on_token, text is streamed piece by piece."""
    import requests
    body = {"model": model_name, "prompt": prompt, "keep_alive": KEEP_ALIVE,
            "stream": on_token is not None, "options": {"temperature": 0.3, "num_ctx": NUM_CTX}}
    if schema is not None:
        # Plain JSON mode: always valid JSON, without the slow full-schema grammar
        body["format"] = "json"
    try:
        with requests.post(f"{OLLAMA_URL}/api/generate", json=body, timeout=110, stream=on_token is not None) as r:
            r.raise_for_status()
            if on_token is None:
                text = (r.json().get("response") or "").strip()
            else:
                parts = []
                for line in r.iter_lines():
                    if not line:
                        continue
                    piece = json.loads(line).get("response", "")
                    if piece:
                        parts.append(piece)
                        on_token(piece)
                text = "".join(parts).strip()
    except Exception as e:
        raise RuntimeError("StudySnap AI (Ollama) isn't running. Start Ollama on the laptop and try again.") from e
    if not text:
        raise RuntimeError("StudySnap AI returned an empty answer. Please try again.")
    return text


QUIZ_SCHEMA: Dict[str, Any] = {
    "type": "object",
    "properties": {"questions": {"type": "array", "items": {
        "type": "object",
        "properties": {
            "prompt": {"type": "string"},
            "answers": {"type": "array", "items": {"type": "string"}, "minItems": 4, "maxItems": 4},
            "correct": {"type": "integer", "minimum": 0, "maximum": 3},
            "explanation": {"type": "string"},
            "source_document": {"type": "string"},
            "location_label": {"type": "string"},
        },
        "required": ["prompt", "answers", "correct", "explanation"],
    }}},
    "required": ["questions"],
}

FLASHCARD_SCHEMA: Dict[str, Any] = {
    "type": "object",
    "properties": {"cards": {"type": "array", "items": {
        "type": "object",
        "properties": {
            "front": {"type": "string"}, "back": {"type": "string"},
            "source_document": {"type": "string"}, "location_label": {"type": "string"},
        },
        "required": ["front", "back"],
    }}},
    "required": ["cards"],
}


class RagEngine:
    def __init__(self, vector_store: VectorStore):
        self.vector_store = vector_store

    def query_assistant(
        self,
        user_id: str,
        query: str,
        chapter_id: str,
        chat_history: Optional[List[Dict[str, Any]]] = None,
        mode: str = "ask_ai",
        teaching_action: Optional[str] = None,
        api_key: Optional[str] = None,
        on_token: Optional[Callable[[str], None]] = None
    ) -> RagAnswer:
        """
        NotebookLM-style RAG pipeline with user isolation, genuine citations,
        and AI Tutor 2.0 interactive Socratic teaching.
        """
        key = api_key or AI_TOKEN
        lang = detect_language(query)

        # Retrieve top 5 most relevant chunks from chapter's materials for this user
        chunks, model_used = self.vector_store.search_chapter(
            user_id=user_id,
            query=query,
            chapter_id=chapter_id,
            top_k=5,
            api_key=key
        )

        citations: List[Citation] = []
        query_words = [w.lower() for w in re.findall(r"\w+", query) if len(w) > 3]
        for c in chunks:
            chunk_text = c["text"].replace("\n", " ").strip()
            # Find best excerpt window around query match if possible
            best_pos = -1
            text_lower = chunk_text.lower()
            for qw in query_words:
                pos = text_lower.find(qw)
                if pos != -1:
                    best_pos = pos
                    break

            if best_pos != -1:
                start = max(0, best_pos - 60)
                end = min(len(chunk_text), best_pos + 180)
                excerpt = ("..." if start > 0 else "") + chunk_text[start:end].strip() + ("..." if end < len(chunk_text) else "")
            else:
                excerpt = chunk_text[:240].strip() + ("..." if len(chunk_text) > 240 else "")

            citations.append(Citation(
                filename=c["filename"],
                page_number=c.get("page_number"),
                location_label=c.get("location_label", "Document"),
                excerpt=excerpt,
                similarity_score=c.get("similarity_score", 0.0)
            ))

        # Check for natural greetings first (only if no specific teaching action requested)
        clean_q = re.sub(r"[^\w\s]", "", query.strip().lower())
        greetings = {
            "hi", "hello", "hey", "hai", "salam", "assalamualaikum",
            "good morning", "good afternoon", "selamat pagi", "selamat petang", "apa khabar", "halo"
        }
        if not teaching_action and (clean_q in greetings or (len(clean_q.split()) <= 2 and any(clean_q.startswith(g) for g in ["hi", "hello", "hai", "hey"]))):
            if mode == "tutor":
                if lang == "ms":
                    msg = (
                        "Salam dan hai! Saya Tutor AI StudySnap anda. "
                        "Saya di sini untuk membimbing anda memahami konsep bab ini secara langkah demi langkah. "
                        "Topik atau soalan manakah yang anda ingin kita pelajari bersama hari ini?"
                    )
                else:
                    msg = (
                        "Hello! I am your StudySnap AI Tutor. "
                        "I am here to guide you step-by-step through the concepts in this chapter. "
                        "What concept or topic would you like us to explore together today?"
                    )
            else:
                if lang == "ms":
                    msg = (
                        "Hai! Saya StudySnap AI, pembantu pembelajaran anda. "
                        "Bagaimana saya boleh bantu ulang kaji anda hari ini? "
                        "Anda boleh tanya apa-apa soalan mengenai konsep, formula, atau bahan pembelajaran dalam bab ini!"
                    )
                else:
                    msg = (
                        "Hello! I am StudySnap AI, your personal academic assistant. "
                        "How can I help you study today? "
                        "Feel free to ask any questions about concepts, definitions, or uploaded materials for this chapter!"
                    )
            return RagAnswer(
                answer=msg,
                citations=[],
                source_chunks_found=len(chunks),
                language=lang,
                engine_mode="conversational_greeting",
                model_used="system-tutor"
            )

        # Build Action Guidance if a personalized control is selected
        action_guidance = ""
        if teaching_action == "explain_simply":
            action_guidance = (
                "ACTION REQUEST: The student requests a SIMPLER explanation.\n"
                "- Explain the concept using intuitive real-world analogies and everyday language.\n"
                "- Avoid dense jargon without sacrificing academic correctness.\n"
                "- Conclude with a quick question to verify if the student understands."
            )
        elif teaching_action == "explain_detailed":
            action_guidance = (
                "ACTION REQUEST: The student requests an IN-DEPTH, DETAILED explanation.\n"
                "- Provide university-level rigor, underlying mathematical/theoretical mechanisms, and nuances.\n"
                "- Structure the explanation with precise definitions and academic terminology."
            )
        elif teaching_action == "give_example":
            action_guidance = (
                "ACTION REQUEST: The student requests a CONCRETE EXAMPLE.\n"
                "- Provide a vivid, practical, step-by-step example or case scenario illustrating the principle in action."
            )
        elif teaching_action == "step_by_step":
            action_guidance = (
                "ACTION REQUEST: The student requests a STEP-BY-STEP breakdown.\n"
                "- Break the topic into clear, numbered, sequential stages.\n"
                "- Explain what occurs at each step and how it connects to the next."
            )
        elif teaching_action == "quiz_me":
            action_guidance = (
                "ACTION REQUEST: The student requests to be TESTED / QUIZZED.\n"
                "- Pose a sharp, thought-provoking comprehension question on the current topic.\n"
                "- Ask the student to explain the answer in their own words."
            )
        elif teaching_action == "dont_understand":
            action_guidance = (
                "ACTION REQUEST: The student did NOT understand the previous explanation.\n"
                "- Warmly acknowledge the difficulty. Do not simply repeat previous words.\n"
                "- Use a completely different perspective, intuitive mental model, or fresh metaphor."
            )
        elif teaching_action == "evaluate_answer":
            action_guidance = (
                "ACTION REQUEST: Evaluate the student's answer to the comprehension check.\n"
                "1. State clearly if the answer is Correct, Partially Correct, or Needs Revision.\n"
                "2. Explain WHY constructively based on the course materials.\n"
                "3. Offer positive reinforcement, correct any misunderstandings, and suggest the next learning step."
            )

        # Format conversation memory (last 6 turns for rich multi-turn context)
        history_text = ""
        if chat_history:
            recent = chat_history[-6:]
            formatted_turns = []
            for turn in recent:
                role = "Student" if turn.get("user", True) else "Tutor"
                # Trim long past answers so the prompt fits the 4096-token context
                formatted_turns.append(f"{role}: {str(turn.get('text', ''))[:600]}")
            history_text = "\nRecent Conversation Turns:\n" + "\n".join(formatted_turns) + "\n"

        # If no chunks exist in this chapter
        if not chunks:
            if key:
                if mode == "tutor":
                    fallback_prompt = (
                        "You are the StudySnap AI Academic Tutor, an expert university lecturer dedicated to patient, interactive teaching.\n"
                        f"The student asks: \"{query}\".\n"
                        f"{action_guidance}\n"
                        "Note: No chapter-specific notes or PDFs are uploaded for this chapter yet. "
                        "Provide a structured, step-by-step academic explanation from foundational principles, "
                        "and conclude with an engaging comprehension question to check the student's understanding. "
                        f"Respond strictly in {'Bahasa Melayu' if lang == 'ms' else 'English'}."
                    )
                else:
                    fallback_prompt = (
                        "You are StudySnap AI, an expert academic assistant. "
                        f"The student asks: \"{query}\".\n"
                        "Note: No chapter-specific notes are uploaded for this specific chapter yet. "
                        "Provide a clear, articulate, and academically rigorous explanation to help the student understand this topic. "
                        "Write math in plain text (e.g. O(log n), 2i + 1), never LaTeX. "
                        f"Respond strictly in {'Bahasa Melayu' if lang == 'ms' else 'English'}.\n"
                        f"{action_guidance}"
                    )
                answer_text = call_llm(fallback_prompt, key, on_token=on_token)
                return RagAnswer(
                    answer=answer_text,
                    citations=[],
                    source_chunks_found=0,
                    language=lang,
                    engine_mode="ai_general",
                    model_used=SUPPORTED_CHAT_MODEL
                )
            else:
                if lang == "ms":
                    msg = (
                        "Tiada dokumen atau bahan rujukan dimuat naik dalam bab ini bagi akaun anda. "
                        "Sila muat naik fail PDF, DOCX, atau nota pembelajaran ke dalam bab ini untuk membolehkan "
                        "saya mengajar dengan petikan sumber yang tepat."
                    )
                else:
                    msg = (
                        "No study materials or documents have been uploaded to this chapter for your account yet. "
                        "Please upload a PDF, DOCX, or study document to this chapter so I can provide explanations "
                        "with verified source citations."
                    )
                return RagAnswer(
                    answer=msg,
                    citations=[],
                    source_chunks_found=0,
                    language=lang,
                    engine_mode="empty_context",
                    model_used="none"
                )

        # Build Context Block with explicit citation tags
        context_parts = []
        for idx, c in enumerate(chunks, 1):
            context_parts.append(
                f"--- [SOURCE {idx}: {c['filename']}, {c['location_label']}] ---\n"
                f"{c['text']}\n"
            )
        context_text = "\n".join(context_parts)

        if mode == "tutor":
            system_instructions = (
                "You are the StudySnap AI Academic Tutor, an expert university lecturer dedicated to guided, interactive, "
                "and document-grounded teaching modeled after Google NotebookLM.\n\n"
                "TEACHING GUIDELINES:\n"
                "1. Socratic & Step-by-Step Teaching:\n"
                "   - Explain concepts logically in manageable steps.\n"
                "   - Use appropriate university-level depth and precise academic terminology.\n"
                "   - Give concrete examples to solidify abstract theories.\n"
                "   - If the student is answering a previous question, evaluate their answer (Correct, Partially Correct, or Incorrect) "
                "     with constructive feedback.\n"
                "   - If not answering a question, conclude your explanation with a focused Comprehension Check question to check their understanding.\n"
                "2. Grounding & Citations:\n"
                "   - Rely on the facts stated in the provided Document Sources below.\n"
                "   - Cite sources in brackets, e.g.: [Doc: <filename>, <location_label>] or [Dokumen: <filename>, <location_label>].\n"
                "   - NEVER fabricate document names or citations that do not appear in the sources.\n"
                "3. Language Rule:\n"
                f"   - Respond strictly in {'Bahasa Melayu' if lang == 'ms' else 'English'}.\n"
                "4. Tone:\n"
                "   - Patient, intellectually encouraging, clear, and structured.\n"
                f"{action_guidance}"
            )
        else:
            system_instructions = (
                "You are StudySnap AI, an expert academic assistant inspired by Google NotebookLM. "
                "Your objective is to provide a comprehensive, clear, and academically rigorous answer "
                "grounded STRICTLY in the provided Document Sources below.\n\n"
                "MANDATORY RULES:\n"
                "1. Language Rule: Respond in the EXACT language of the user query. "
                f"The user wrote in {'Bahasa Melayu' if lang == 'ms' else 'English'}. "
                f"Respond STRICTLY in {'Bahasa Melayu' if lang == 'ms' else 'English'}. Never use random languages.\n"
                "2. Grounding Rule: Rely ONLY on the facts stated in the provided Document Sources. "
                "If the question cannot be answered from the provided sources, explicitly state:\n"
                "   - In Malay: 'Berdasarkan dokumen yang dimuat naik dalam bab ini, maklumat mengenai perkara tersebut tidak dinyatakan.'\n"
                "   - In English: 'Based on the uploaded documents in this chapter, information regarding that topic is not mentioned.'\n"
                "3. Citation Rule: Whenever citing a fact, mention the source tag in brackets, for example: "
                "[Dokumen: <filename>, <location_label>] or [Doc: <filename>, <location_label>]. "
                "NEVER fabricate document names or page numbers that do not appear in the sources.\n"
                "4. Tone: Academic, patient, articulate, and structured with headings or bullet points where beneficial.\n"
                "5. Clarity: Lead with the direct answer, then explain step by step with a concrete example where it helps. "
                "Keep it skimmable: short paragraphs and bullets. Do not end with a quiz question unless the student asks to be tested.\n"
                "6. Formatting: Write math in plain text (e.g. O(log n), 2i + 1, n × m). Never use LaTeX or $ delimiters.\n"
                f"{action_guidance}"
            )

        prompt = (
            f"{system_instructions}\n\n"
            f"DOCUMENT SOURCES:\n{context_text}\n"
            f"{history_text}\n"
            f"STUDENT QUESTION / RESPONSE: {query}\n\n"
            f"{'AI TUTOR' if mode == 'tutor' else 'ASSISTANT'} ANSWER:"
        )

        if key:
            answer_text = call_llm(prompt, key, on_token=on_token)
            engine_mode = "ai_rag"
            model_used = SUPPORTED_CHAT_MODEL
        else:
            # Explicitly mark local mode, never fake AI results
            top = chunks[0]
            engine_mode = "offline_local"
            model_used = "lexical-local"
            if lang == "ms":
                answer_text = (
                    f"Rujukan terdekat daripada dokumen **{top['filename']}** ({top['location_label']}):\n\n"
                    f"{top['text'][:450]}...\n\n"
                    f"*(Mod Luar Talian: AI tempatan (Ollama) tidak berjalan pada laptop.)*"
                )
            else:
                answer_text = (
                    f"Direct source match from **{top['filename']}** ({top['location_label']}):\n\n"
                    f"{top['text'][:450]}...\n\n"
                    f"*(Offline Mode: The local AI (Ollama) is not running on the laptop.)*"
                )

        return RagAnswer(
            answer=answer_text,
            citations=citations,
            source_chunks_found=len(chunks),
            language=lang,
            engine_mode=engine_mode,
            model_used=model_used
        )

    def generate_summary(self, user_id: str, chapter_id: str, api_key: Optional[str] = None) -> Dict[str, Any]:
        """Generate a multi-document executive summary with true page/section references."""
        key = api_key or AI_TOKEN
        chunks, model_used = self.vector_store.search_chapter(
            user_id=user_id,
            query="summary overview key concepts main points introduction principles",
            chapter_id=chapter_id,
            top_k=8,
            api_key=key
        )
        if not chunks:
            return {
                "summary": "No documents uploaded for this chapter yet. Upload a PDF or study document to generate an academic summary.",
                "sources_used": [],
                "engine_mode": "empty_context"
            }

        context = "\n\n".join([f"[{c['filename']}, {c['location_label']}]: {c['text']}" for c in chunks])
        prompt = (
            "You are StudySnap AI, an academic tutor modeled after Google NotebookLM. "
            "Based on the following excerpts from uploaded study materials, generate a structured, "
            "comprehensive academic summary of the chapter.\n\n"
            "Format the output into:\n"
            "1. # Executive Summary\n"
            "2. ## Core Concepts & Principles\n"
            "3. ## Key Takeaways & Exam Insights\n\n"
            "RULES:\n"
            "- Cite document sources with [Doc: <filename>, <location_label>] throughout.\n"
            "- Write in English by default. Only use other languages if explicitly requested.\n"
            "- Clear, intellectual, and mathematically rigorous tone without decorative emoji fluff.\n\n"
            f"EXCERPTS:\n{context}\n\nSUMMARY:"
        )

        if key:
            summary_text = call_llm(prompt, key)
            engine_mode = "ai_rag"
        else:
            summary_text = (
                "Document Synthesis (Local Mode):\n\n" +
                "\n\n".join([f"• [{c['filename']}, {c['location_label']}]: {c['text'][:180]}..." for c in chunks[:4]])
            )
            engine_mode = "offline_local"

        sources = list({f"{c['filename']} ({c['location_label']})" for c in chunks})
        return {
            "summary": summary_text,
            "sources_used": sources,
            "engine_mode": engine_mode
        }

    def generate_key_points(self, user_id: str, chapter_id: str, api_key: Optional[str] = None) -> Dict[str, Any]:
        """Extract structured academic key points from uploaded materials with source citations."""
        key = api_key or AI_TOKEN
        chunks, _ = self.vector_store.search_chapter(
            user_id=user_id,
            query="key points core concepts main principles definitions mechanisms",
            chapter_id=chapter_id,
            top_k=8,
            api_key=key
        )
        if not chunks:
            return {
                "key_points": [],
                "sources_used": [],
                "engine_mode": "empty_context"
            }

        context = "\n\n".join([f"[{c['filename']}, {c['location_label']}]: {c['text']}" for c in chunks])
        prompt = (
            "You are StudySnap AI, an expert academic tutor. "
            "Extract the 5 to 8 most important academic concepts, definitions, and principles from the excerpts below.\n\n"
            "RULES:\n"
            "1. Exactly 5 to 8 points.\n"
            "2. Each point MUST start with a bullet '- ' and end with a bracketed citation tag: [Doc: <filename>, <location_label>].\n"
            "3. High-yield, exam-relevant, articulate, and accurate.\n"
            "4. Respond in English by default unless explicitly asked otherwise.\n"
            "5. NO filler intro or outro.\n\n"
            f"EXCERPTS:\n{context}\n\nKEY POINTS:"
        )

        if key:
            raw_text = call_llm(prompt, key)
            lines = [ln.strip().lstrip("-*• \t") for ln in raw_text.splitlines() if ln.strip().lstrip("-*• \t")]
            points = [p for p in lines if len(p) > 10][:8]
            engine_mode = "ai_rag"
        else:
            points = [f"{c['text'][:140]}... [{c['filename']}, {c['location_label']}]" for c in chunks[:5]]
            engine_mode = "offline_local"

        sources = list({f"{c['filename']} ({c['location_label']})" for c in chunks})
        return {
            "key_points": points,
            "sources_used": sources,
            "engine_mode": engine_mode
        }

    def answer_about_attachment(self, question: str, filename: str, data: bytes, is_image: bool) -> str:
        """Answer a chat question about one attached file using the local models."""
        rules = (
            "You are StudySnap AI, a helpful study assistant. Answer the student's question clearly: "
            "lead with the direct answer, then explain step by step. Write math in plain text, never LaTeX. "
            "Reply in the same language as the question.\n\n"
        )
        if is_image:
            import base64
            try:
                # Step 1: the vision model only transcribes (it is weak at reasoning and math)
                res = _ollama_post("/api/generate", {
                    "model": VISION_MODEL,
                    "prompt": "Transcribe ALL text, numbers and math in this image exactly, character by character. "
                              "Then briefly describe any diagram or figure. Do not solve anything.",
                    "images": [base64.b64encode(data).decode()],
                    "stream": False,
                    "options": {"temperature": 0, "num_ctx": NUM_CTX},
                }, timeout=110)
            except Exception as e:
                raise RuntimeError("StudySnap AI (Ollama) couldn't read the image. Make sure Ollama is running.") from e
            seen = (res.get("response") or "").strip()
            if not seen:
                raise RuntimeError("StudySnap AI couldn't read that image. Try a clearer photo.")
            # Step 2: the chat model answers from the transcription
            return call_llm(
                f"{rules}The student attached an image. Its contents, as read by an image reader:\n{seen}\n\n"
                f"STUDENT QUESTION: {question}\n\nCheck your arithmetic carefully.\n\nANSWER:"
            )

        import os as _os, tempfile
        from backend.document_parser import extract_document
        suffix = _os.path.splitext(filename)[1] or ".txt"
        with tempfile.NamedTemporaryFile(delete=False, suffix=suffix) as tmp:
            tmp.write(data)
            path = tmp.name
        try:
            parsed = extract_document(path, filename)
        finally:
            _os.unlink(path)
        content = "\n".join(getattr(u, "text", str(u)) for u in getattr(parsed, "units", []))[:12000]
        if not content.strip():
            raise RuntimeError("Couldn't read any text from that file. Try a PDF, DOCX or TXT with selectable text.")
        prompt = f"{rules}ATTACHED FILE ({filename}):\n{content}\n\nSTUDENT QUESTION: {question}\n\nANSWER:"
        return call_llm(prompt)

    def generate_quiz(
        self,
        user_id: str,
        chapter_id: str,
        question_count: int = 10,
        tries: int = 3,
        api_key: Optional[str] = None
    ) -> List[QuizQuestionItem]:
        """Generate exam-style MCQ questions directly grounded in user's documents."""
        key = api_key or AI_TOKEN
        chunks, _ = self.vector_store.search_chapter(
            user_id=user_id,
            query="definitions mechanisms principles calculation theory facts",
            chapter_id=chapter_id,
            top_k=10,
            api_key=key
        )

        if not chunks:
            return []

        context = "\n\n".join([f"Source ID {i+1} [{c['filename']}, {c['location_label']}]: {c['text']}" for i, c in enumerate(chunks[:8])])

        prompt = (
            f"You are StudySnap AI Quiz Master. Using the following document excerpts, create exactly {question_count} "
            "multiple-choice questions (MCQs) for university-level practice.\n\n"
            "RULES:\n"
            "1. Each question must have 4 distinct choices [A, B, C, D].\n"
            "2. 'correct' must be the 0-based index of the correct answer (0 for A, 1 for B, 2 for C, 3 for D).\n"
            "3. 'explanation': ONE short sentence on why the answer is correct.\n"
            "4. Every question must be answerable from the excerpts and the marked answer must be factually right.\n"
            "5. Return ONLY a JSON object: {\"questions\": [{\"prompt\": str, \"answers\": [4 strings], \"correct\": int, "
            "\"explanation\": str, \"source_document\": str, \"location_label\": str}]}\n\n"
            f"DOCUMENT EXCERPTS:\n{context}\n\nJSON OUTPUT:"
        )

        if key:
            # A small local model sometimes returns fewer or malformed questions,
            # so collect across up to 3 tries until at least 6 are valid.
            items: List[QuizQuestionItem] = []
            seen = set()
            for _ in range(tries):
                try:
                    raw_json = call_llm(prompt, key, schema=QUIZ_SCHEMA)
                    for q in json.loads(raw_json).get("questions", []):
                        answers = [str(a) for a in q.get("answers", [])][:4]
                        text = str(q.get("prompt", "")).strip()
                        correct = int(q.get("correct", -1))
                        if len(answers) != 4 or not text or not 0 <= correct <= 3 or text in seen:
                            continue
                        seen.add(text)
                        items.append(QuizQuestionItem(
                            prompt=text,
                            answers=answers,
                            correct=correct,
                            explanation=str(q.get("explanation", "")).strip() or "See the cited source.",
                            source_document=q.get("source_document", chunks[0]["filename"]),
                            location_label=q.get("location_label", chunks[0]["location_label"]),
                            page_number=chunks[0].get("page_number")
                        ))
                except Exception:
                    pass
                # A 6+ question quiz is good enough: retrying for a full 10 doubled the wait.
                if len(items) >= min(6, question_count):
                    return items[:question_count]

        # No template questions: an empty list makes the app show an honest "AI is busy" message.
        return []

    def generate_flashcards(
        self,
        user_id: str,
        chapter_id: str,
        count: int = 6,
        api_key: Optional[str] = None
    ) -> List[FlashcardItem]:
        """Generate study flashcards citing source documents."""
        key = api_key or AI_TOKEN
        chunks, _ = self.vector_store.search_chapter(
            user_id=user_id,
            query="concepts terms definitions key principles mechanisms formulas",
            chapter_id=chapter_id,
            top_k=max(count * 2, 8),
            api_key=key
        )

        if not chunks:
            return []

        context = "\n\n".join([f"Source ID {i+1} [{c['filename']}, {c['location_label']}]: {c['text']}" for i, c in enumerate(chunks[:8])])

        prompt = (
            f"You are StudySnap AI Flashcard Master. Using the following document excerpts, create exactly {count} "
            "high-yield study flashcards for university-level revision.\n\n"
            "RULES:\n"
            "1. 'front': A concise, clear question, term, or concept prompt (e.g., 'What is X?', 'Define Y', 'How does Z work?').\n"
            "2. 'back': A precise, high-yield explanation, definition, or formula directly grounded in the excerpt.\n"
            "3. 'source_document': The filename from the source excerpt.\n"
            "4. 'location_label': The location label (e.g. 'Page 1') from the source excerpt.\n"
            "5. Write in English by default unless explicitly asked otherwise.\n"
            "6. Return ONLY a JSON object: {\"cards\": [{\"front\": str, \"back\": str, \"source_document\": str, \"location_label\": str}]}\n\n"
            f"DOCUMENT EXCERPTS:\n{context}\n\nJSON OUTPUT:"
        )

        if key:
            try:
                raw_json = call_llm(prompt, key, schema=FLASHCARD_SCHEMA)
                parsed = json.loads(raw_json).get("cards", [])
                if parsed:
                    items = []
                    for fc in parsed:
                        front = fc.get("front", "").strip()
                        back = fc.get("back", "").strip()
                        if front and back:
                            items.append(FlashcardItem(
                                front=front,
                                back=back,
                                source_document=fc.get("source_document", chunks[0]["filename"]),
                                location_label=fc.get("location_label", chunks[0]["location_label"]),
                                page_number=chunks[0].get("page_number")
                            ))
                    if items:
                        return items[:count]
            except Exception:
                pass

        return []

    def generate_smart_notes(
        self,
        user_id: str,
        chapter_id: str,
        material_id: Optional[str] = None,
        topic: Optional[str] = None,
        api_key: Optional[str] = None
    ) -> Dict[str, Any]:
        """
        Generate structured academic study notes grounded in chapter documents or topic.
        Includes topic title, clear explanations, definitions, key concepts, examples,
        important points, and a revision summary.
        """
        key = api_key or AI_TOKEN

        # 1. Retrieve relevant chunks
        chunks = []
        if material_id:
            all_chunks, _ = self.vector_store.search_chapter(
                user_id=user_id,
                query=topic or "core concepts principles definitions examples explanation summary",
                chapter_id=chapter_id,
                top_k=20,
                api_key=key
            )
            chunks = [c for c in all_chunks if c.get("material_id") == material_id]
            if not chunks:
                conn = sqlite3.connect(self.vector_store.db_path)
                conn.row_factory = sqlite3.Row
                c_rows = conn.execute(
                    "SELECT chunk_id, material_id, chapter_id, filename, page_number, location_label, text FROM document_chunks WHERE user_id = ? AND material_id = ? LIMIT 10",
                    (user_id, material_id)
                ).fetchall()
                conn.close()
                chunks = [dict(r) for r in c_rows]
        else:
            search_query = topic or "core concepts principles definitions examples explanation summary"
            chunks, _ = self.vector_store.search_chapter(
                user_id=user_id,
                query=search_query,
                chapter_id=chapter_id,
                top_k=8,
                api_key=key
            )

        is_doc_grounded = bool(chunks)
        sources_used = list(dict.fromkeys([c["filename"] for c in chunks])) if chunks else []

        # 2. Build prompt based on whether document sources are present
        if is_doc_grounded:
            context = "\n\n".join([f"[{c['filename']}, {c['location_label']}]: {c['text']}" for c in chunks])
            prompt = (
                "You are StudySnap AI, an expert academic note-taking assistant. "
                "Based on the following excerpts from uploaded study materials, generate structured, "
                "rigorous, and clean study notes in GitHub Flavored Markdown.\n\n"
                f"{('SPECIFIC TOPIC: ' + topic + chr(10)) if topic else ''}"
                "MANDATORY NOTE STRUCTURE:\n"
                "# [Topic / Chapter Title]\n\n"
                "## Clear Explanations\n"
                "[Provide comprehensive, crystal-clear conceptual explanations grounded in the source.]\n\n"
                "## Important Definitions\n"
                "[List key terms with precise academic definitions using bolding e.g. - **Term**: Definition]\n\n"
                "## Key Concepts\n"
                "[Structured conceptual breakdown with bullet points]\n\n"
                "## Concrete Examples\n"
                "[Clear, illustrative examples demonstrating the concepts]\n\n"
                "## Important Points\n"
                "[High-yield exam points, caveats, and essential formulas/rules]\n\n"
                "## Revision Summary\n"
                "[A concise final takeaway for rapid study revision]\n\n"
                "GROUNDING & CITATION RULES:\n"
                "- Ground all factual statements strictly in the provided excerpts.\n"
                "- Cite document sources using [Doc: <filename>, <location_label>] throughout.\n"
                "- Do NOT invent facts or cite non-existent sources.\n\n"
                f"DOCUMENT EXCERPTS:\n{context}\n\nSTRUCTURED STUDY NOTES (Markdown):"
            )
        else:
            topic_name = topic or f"Chapter {chapter_id}"
            prompt = (
                "You are StudySnap AI, an expert academic note-taking assistant. "
                f"Generate structured, high-yield study notes for the academic topic: '{topic_name}'.\n\n"
                "MANDATORY NOTE STRUCTURE:\n"
                f"# {topic_name}\n\n"
                "*(Note: Generated from general AI knowledge — no chapter documents were attached).*\n\n"
                "## Clear Explanations\n"
                "[Provide comprehensive, crystal-clear conceptual explanations.]\n\n"
                "## Important Definitions\n"
                "[List key terms with precise academic definitions using bolding e.g. - **Term**: Definition]\n\n"
                "## Key Concepts\n"
                "[Structured conceptual breakdown with bullet points]\n\n"
                "## Concrete Examples\n"
                "[Clear, illustrative examples demonstrating the concepts]\n\n"
                "## Important Points\n"
                "[High-yield exam points, caveats, and essential formulas/rules]\n\n"
                "## Revision Summary\n"
                "[A concise final takeaway for rapid study revision]\n\n"
                "RULES:\n"
                "- Write in clear, structured GitHub-flavored Markdown.\n"
                "- Do NOT fabricate document citations since no source documents were provided.\n\n"
                "STRUCTURED STUDY NOTES (Markdown):"
            )

        if key:
            note_content = call_llm(prompt, key)
            model_used = SUPPORTED_CHAT_MODEL
            engine_mode = "ai_rag" if is_doc_grounded else "ai_general_knowledge"
        else:
            # Deterministic offline fallback
            engine_mode = "offline_local"
            model_used = "lexical-local"
            if is_doc_grounded:
                top = chunks[0]
                note_content = (
                    f"# Study Notes: {top['filename']}\n\n"
                    f"## Clear Explanations\n{top['text'][:300]}...\n\n"
                    f"## Important Definitions\n- **Core Concept**: Derived from {top['filename']} ({top['location_label']}).\n\n"
                    f"## Key Concepts\n- Concept 1 based on verified document excerpt.\n\n"
                    f"## Revision Summary\nReview {top['filename']} for complete understanding.\n"
                )
            else:
                note_content = (
                    f"# Study Notes: {topic_name}\n\n"
                    f"*(Note: Offline mode — local AI (Ollama) not running).*\n\n"
                    f"## Clear Explanations\nKey principles for {topic_name}.\n\n"
                    f"## Revision Summary\nReview chapter lecture materials.\n"
                )

        # Derive title from first H1 line if present
        title_match = re.search(r"^#\s+(.+)$", note_content, re.MULTILINE)
        extracted_title = title_match.group(1).strip() if title_match else (topic or "AI Generated Study Notes")

        return {
            "title": extracted_title,
            "content": note_content,
            "is_document_grounded": is_doc_grounded,
            "sources_used": sources_used,
            "engine_mode": engine_mode,
            "model_used": model_used
        }

    def improve_note(
        self,
        text: str,
        action: str,
        api_key: Optional[str] = None
    ) -> Dict[str, Any]:
        """
        Enhance an existing note using the local AI.
        Supported actions: clarity, grammar, simplify, expand, summarize, bullet_points, examples.
        Never fabricates local simulated AI output.
        """
        key = api_key or AI_TOKEN
        if not key:
            raise RuntimeError("The local AI (Ollama) is not running on the laptop.")

        action_instructions = {
            "clarity": "Improve the clarity, sentence flow, and academic readability of this study text while keeping its core factual meaning intact.",
            "grammar": "Fix all grammatical issues, spelling errors, awkward phrasing, and punctuation while preserving the original structure.",
            "simplify": "Simplify the explanation in this text so it is very easy to understand, clear, and accessible, without losing key concepts.",
            "expand": "Expand this study text with more comprehensive academic depth, background reasoning, and clear conceptual details.",
            "summarize": "Condense this text into a concise, high-yield summary highlighting the most essential takeaways.",
            "bullet_points": "Reformat this text into structured, easy-to-review bullet points with bold key terms.",
            "examples": "Add clear, relevant, and concrete examples to illustrate the concepts discussed in this text."
        }

        instr = action_instructions.get(action.lower(), action_instructions["clarity"])
        prompt = (
            f"You are StudySnap AI, an expert academic editor. {instr}\n\n"
            "MANDATORY RULES:\n"
            "1. Output ONLY the improved text in clean Markdown. Do NOT include conversational filler like 'Here is the improved text'.\n"
            "2. Preserve any existing formatting tags (bold, italic, lists, code) where appropriate.\n"
            "3. Maintain academic accuracy.\n\n"
            f"ORIGINAL TEXT:\n{text}\n\nIMPROVED TEXT:"
        )

        improved = call_llm(prompt, key)
        model_used = SUPPORTED_CHAT_MODEL

        return {
            "improved_text": improved,
            "action": action,
            "model_used": model_used
        }

    def explain_pdf_passage(
        self,
        user_id: str,
        selected_text: str,
        chapter_id: Optional[str] = None,
        material_id: Optional[str] = None,
        page_number: Optional[int] = None,
        style: str = "simple",
        api_key: Optional[str] = None
    ) -> Dict[str, Any]:
        """
        Explain selected PDF text with the local AI, authentic citations, and 4 dimensions:
        simple, detailed, example, and important terms.
        Never fabricates local simulated AI output or invented citations.
        """
        key = api_key or AI_TOKEN
        if not key:
            raise RuntimeError("The local AI (Ollama) is not running on the laptop.")

        # 1. Search chapter materials for genuine citations and context
        chunks = []
        model_used = SUPPORTED_CHAT_MODEL
        if chapter_id:
            chunks, model_used = self.vector_store.search_chapter(
                user_id=user_id,
                query=selected_text[:200],
                chapter_id=chapter_id,
                top_k=3,
                api_key=key
            )

        citations = []
        context_parts = []
        is_grounded = False
        for c in chunks:
            is_grounded = True
            c_text = c.get("text", "").replace("\n", " ").strip()
            excerpt = c_text[:180] + ("..." if len(c_text) > 180 else "")
            citations.append({
                "filename": c.get("filename", "Document"),
                "page_number": c.get("page_number") or page_number,
                "location_label": c.get("location_label", f"Page {page_number or 1}"),
                "excerpt": excerpt,
                "similarity_score": c.get("similarity_score", 0.0)
            })
            context_parts.append(f"[{c.get('filename')} Page {c.get('page_number')}]: {c_text}")

        context_str = "\n".join(context_parts)
        context_prompt = f"\nDOCUMENT CONTEXT FROM CHAPTER:\n{context_str}\n" if context_str else ""

        prompt = (
            "You are StudySnap AI, a top-tier university academic tutor helping a student understand a selected passage from their study material.\n\n"
            f"SELECTED PASSAGE:\n\"{selected_text}\"\n"
            f"{context_prompt}\n"
            "MANDATORY INSTRUCTIONS:\n"
            "Generate an academic explanation covering all four dimensions in strictly valid JSON format:\n"
            "{\n"
            "  \"simple\": \"A clear, accessible 2-3 sentence explanation explaining the core concept in plain words.\",\n"
            "  \"detailed\": \"A comprehensive, academically rigorous breakdown explaining theoretical principles, mechanisms, and importance.\",\n"
            "  \"example\": \"A concrete real-world example, practical scenario, or analogy that makes this concept unforgettable.\",\n"
            "  \"terms\": \"A structured bullet list of 2-4 key definitions or important terms explicitly defined.\"\n"
            "}\n"
            "Return ONLY raw JSON. No markdown code blocks, no backticks, no preamble."
        )

        raw_response = call_llm(prompt, key)
        clean_json = raw_response.strip()
        if clean_json.startswith("```"):
            clean_json = re.sub(r"^```(?:json)?\s*", "", clean_json)
            clean_json = re.sub(r"\s*```$", "", clean_json)

        data = {}
        try:
            data = json.loads(clean_json.strip())
        except Exception:
            json_match = re.search(r"\{.*\}", clean_json, re.DOTALL)
            if json_match:
                data = json.loads(json_match.group(0))
            else:
                # If strict JSON parsing failed, try direct prompt for clean breakdown
                fallback_text = call_llm(
                    f"Explain this study passage simply, in detail, with an example and key terms: \"{selected_text}\"",
                    key
                )
                data = {
                    "simple": fallback_text,
                    "detailed": fallback_text,
                    "example": f"Real-world application for: {selected_text[:80]}",
                    "terms": f"• Key term from passage: {selected_text[:40]}"
                }

        simple_text = str(data.get("simple", "")).strip()
        detailed_text = str(data.get("detailed", "")).strip()
        example_text = str(data.get("example", "")).strip()
        raw_terms = data.get("terms", "")
        if isinstance(raw_terms, list):
            terms_text = "\n".join(f"• {t}" for t in raw_terms)
        else:
            terms_text = str(raw_terms).strip()

        if not simple_text and not detailed_text:
            raise RuntimeError("StudySnap AI did not return a valid explanation.")

        selected_style_text = {
            "simple": simple_text,
            "detailed": detailed_text,
            "example": example_text,
            "terms": terms_text
        }.get(style.lower(), simple_text)

        return {
            "explanation": selected_style_text,
            "style": style,
            "simple": simple_text,
            "detailed": detailed_text,
            "example": example_text,
            "terms": terms_text,
            "citations": citations,
            "grounded": is_grounded,
            "model_used": SUPPORTED_CHAT_MODEL
        }


