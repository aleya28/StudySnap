"""
StudySnap Persistent Vector Store & Retrieval Engine
Uses SQLite to store document metadata and chunk embeddings with strict user isolation.
Enforces embedding model consistency (text-embedding-004) and prevents dimension mismatch.
"""

import os
import sqlite3
import json
import re
import numpy as np
from typing import List, Dict, Any, Optional, Tuple
from backend.document_parser import DocumentChunk


# All runtime data lives in backend/storage (git-ignored): the database here, uploads next to it
_STORAGE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "storage")
DB_PATH = os.environ.get("DATABASE_PATH", os.path.join(_STORAGE, "studysnap_rag.db"))
_LEGACY_DB = os.path.join(os.path.dirname(_STORAGE), os.pardir, "studysnap_rag.db")  # old location: repo root
if "DATABASE_PATH" not in os.environ and not os.path.exists(DB_PATH) and os.path.exists(_LEGACY_DB):
    os.makedirs(_STORAGE, exist_ok=True)
    try:
        os.replace(_LEGACY_DB, DB_PATH)
    except OSError:  # file in use (another backend still running): keep using it where it is
        DB_PATH = os.path.normpath(_LEGACY_DB)
# Local embeddings via Ollama. Changing the model needs a re-index (see backend/reindex_embeddings.py).
OLLAMA_URL = os.environ.get("OLLAMA_URL", "http://127.0.0.1:11434")
SUPPORTED_EMBEDDING_MODEL = os.environ.get("OLLAMA_EMBED_MODEL", "nomic-embed-text")
EMBEDDING_DIM = 768


def get_db_connection(db_path: str = DB_PATH) -> sqlite3.Connection:
    """Initialize and return SQLite connection with user-isolated schema."""
    conn = sqlite3.connect(db_path)
    conn.row_factory = sqlite3.Row
    with conn:
        # Check if existing tables have user_id column; if not, recreate schema cleanly
        cursor = conn.cursor()
        cursor.execute("PRAGMA table_info(materials)")
        cols = [r[1] for r in cursor.fetchall()]
        if cols and "user_id" not in cols:
            conn.execute("DROP TABLE IF EXISTS document_chunks")
            conn.execute("DROP TABLE IF EXISTS materials")
        # Old schema keyed materials/chunks by id alone, so two accounts could not index the
        # same seed PDF. Move to per-user keys, keeping existing rows.
        pk = [r[1] for r in conn.execute("PRAGMA table_info(materials)").fetchall() if r[5]]
        if pk == ["material_id"]:
            conn.execute("ALTER TABLE materials RENAME TO materials_old")
            conn.execute("ALTER TABLE document_chunks RENAME TO document_chunks_old")
            conn.execute("DROP INDEX IF EXISTS idx_materials_user_chapter")
            conn.execute("DROP INDEX IF EXISTS idx_chunks_user_chapter")
            conn.execute("DROP INDEX IF EXISTS idx_chunks_material")
            migrate = True
        else:
            migrate = False

        conn.execute("""
            CREATE TABLE IF NOT EXISTS materials (
                material_id TEXT NOT NULL,
                user_id TEXT NOT NULL,
                chapter_id TEXT NOT NULL,
                filename TEXT NOT NULL,
                format TEXT NOT NULL,
                total_units INTEGER NOT NULL,
                total_characters INTEGER NOT NULL,
                chunk_count INTEGER NOT NULL,
                embedding_model TEXT NOT NULL,
                created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                PRIMARY KEY (user_id, material_id)
            );
        """)
        conn.execute("""
            CREATE INDEX IF NOT EXISTS idx_materials_user_chapter ON materials(user_id, chapter_id);
        """)
        conn.execute("""
            CREATE TABLE IF NOT EXISTS document_chunks (
                chunk_id TEXT NOT NULL,
                user_id TEXT NOT NULL,
                material_id TEXT NOT NULL,
                chapter_id TEXT NOT NULL,
                filename TEXT NOT NULL,
                page_number INTEGER,
                location_label TEXT NOT NULL,
                text TEXT NOT NULL,
                embedding_model TEXT NOT NULL,
                embedding TEXT NOT NULL,
                PRIMARY KEY (user_id, chunk_id)
            );
        """)
        conn.execute("""
            CREATE INDEX IF NOT EXISTS idx_chunks_user_chapter ON document_chunks(user_id, chapter_id);
        """)
        conn.execute("""
            CREATE INDEX IF NOT EXISTS idx_chunks_material ON document_chunks(user_id, material_id);
        """)
        if migrate:
            conn.execute("INSERT OR IGNORE INTO materials SELECT * FROM materials_old")
            conn.execute("INSERT OR IGNORE INTO document_chunks SELECT * FROM document_chunks_old")
            conn.execute("DROP TABLE materials_old")
            conn.execute("DROP TABLE document_chunks_old")
    return conn


def compute_embedding(text: str, api_key: str = "") -> Optional[List[float]]:
    """Dense embedding from the local Ollama embedding model. (Name kept for callers.)"""
    try:
        import requests
        r = requests.post(f"{OLLAMA_URL}/api/embed",
                          json={"model": SUPPORTED_EMBEDDING_MODEL, "input": text[:2000],
                                "keep_alive": os.environ.get("OLLAMA_KEEP_ALIVE", "4h")}, timeout=60)
        if r.status_code == 200:
            vec = (r.json().get("embeddings") or [[]])[0]
            if len(vec) == EMBEDDING_DIM:
                return vec
    except Exception:
        pass
    return None


def compute_lexical_vector(text: str, dim: int = 128) -> List[float]:
    """Deterministic hash-based bag-of-words vector for explicit offline mode."""
    vec = np.zeros(dim, dtype=np.float32)
    words = [w for w in re.split(r"[^\w]+", text.lower()) if len(w) > 2]
    if not words:
        return vec.tolist()
    for w in words:
        h = abs(hash(w)) % dim
        vec[h] += 1.0
    norm = np.linalg.norm(vec)
    if norm > 0:
        vec /= norm
    return vec.tolist()


class VectorStore:
    def __init__(self, db_path: str = DB_PATH):
        self.db_path = db_path
        self._init_db()

    def _init_db(self):
        get_db_connection(self.db_path).close()

    def add_material(
        self,
        user_id: str,
        material_id: str,
        chapter_id: str,
        filename: str,
        doc_format: str,
        total_units: int,
        total_chars: int,
        chunks: List[DocumentChunk],
        api_key: Optional[str] = None,
        force_offline: bool = False
    ) -> Tuple[int, str]:
        """
        Embed and store all document chunks for a material with strict user isolation.
        Returns (chunk_count, embedding_model_used).
        Raises error if embedding fails and offline is not explicitly requested.
        """
        if not user_id:
            raise ValueError("user_id is required for document isolation.")

        chosen_model = SUPPORTED_EMBEDDING_MODEL
        if force_offline or not api_key:
            chosen_model = "lexical-128"

        rows_to_insert = []
        for chunk in chunks:
            if chosen_model == SUPPORTED_EMBEDDING_MODEL:
                emb = compute_embedding(chunk.text, api_key=api_key)
                if emb is None:
                    raise RuntimeError(
                        f"Failed to generate {SUPPORTED_EMBEDDING_MODEL} embedding for document chunk. "
                        "Make sure Ollama is running on the laptop."
                    )
            else:
                emb = compute_lexical_vector(chunk.text)

            emb_json = json.dumps(emb)
            rows_to_insert.append((
                chunk.chunk_id,
                user_id,
                chunk.material_id,
                chunk.chapter_id,
                chunk.filename,
                chunk.page_number,
                chunk.location_label,
                chunk.text,
                chosen_model,
                emb_json
            ))

        conn = get_db_connection(self.db_path)
        with conn:
            # Delete any existing chunk records for this material owned by this user
            conn.execute("DELETE FROM document_chunks WHERE user_id = ? AND material_id = ?", (user_id, material_id))
            conn.execute("DELETE FROM materials WHERE user_id = ? AND material_id = ?", (user_id, material_id))

            conn.execute(
                """
                INSERT INTO materials (
                    material_id, user_id, chapter_id, filename, format,
                    total_units, total_characters, chunk_count, embedding_model
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                (material_id, user_id, chapter_id, filename, doc_format, total_units, total_chars, len(chunks), chosen_model)
            )

            conn.executemany(
                """
                INSERT INTO document_chunks (
                    chunk_id, user_id, material_id, chapter_id, filename,
                    page_number, location_label, text, embedding_model, embedding
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                rows_to_insert
            )

        conn.close()
        return len(rows_to_insert), chosen_model

    def delete_material(self, user_id: str, material_id: str) -> bool:
        """Remove a material and its chunks strictly owned by the specified user."""
        conn = get_db_connection(self.db_path)
        with conn:
            conn.execute("DELETE FROM document_chunks WHERE user_id = ? AND material_id = ?", (user_id, material_id))
            conn.execute("DELETE FROM materials WHERE user_id = ? AND material_id = ?", (user_id, material_id))
        conn.close()
        return True

    def get_chapter_materials(self, user_id: str, chapter_id: str) -> List[Dict[str, Any]]:
        """List materials for a chapter owned exclusively by user_id."""
        conn = get_db_connection(self.db_path)
        cursor = conn.cursor()
        cursor.execute(
            """
            SELECT material_id, chapter_id, filename, format, total_units, total_characters, chunk_count, embedding_model, created_at
            FROM materials
            WHERE user_id = ? AND chapter_id = ?
            ORDER BY created_at DESC
            """,
            (user_id, chapter_id)
        )
        rows = cursor.fetchall()
        conn.close()
        return [dict(r) for r in rows]

    def search_chapter(
        self,
        user_id: str,
        query: str,
        chapter_id: str,
        top_k: int = 5,
        api_key: Optional[str] = None
    ) -> Tuple[List[Dict[str, Any]], str]:
        """
        Semantic vector similarity search across documents in a chapter owned by user_id.
        Enforces embedding model consistency and prevents mixing incompatible dimensions.
        Returns (results, model_used).
        """
        conn = get_db_connection(self.db_path)
        cursor = conn.cursor()
        cursor.execute(
            """
            SELECT chunk_id, material_id, chapter_id, filename, page_number, location_label, text, embedding_model, embedding
            FROM document_chunks
            WHERE user_id = ? AND chapter_id = ?
            """,
            (user_id, chapter_id)
        )
        rows = cursor.fetchall()
        conn.close()

        if not rows:
            return [], "none"

        # Check existing chunk models
        models_in_db = {r["embedding_model"] for r in rows}
        if len(models_in_db) > 1:
            raise RuntimeError(
                f"Incompatible embedding models found in chapter documents: {models_in_db}. "
                "Re-upload documents to synchronize embedding dimensions."
            )

        active_model = list(models_in_db)[0]

        # Compute query vector with matching model
        if active_model == SUPPORTED_EMBEDDING_MODEL:
            if not api_key:
                api_key = api_key or "ollama"
            query_emb = compute_embedding(query, api_key=api_key)
            if query_emb is None:
                raise RuntimeError(f"Failed to generate {SUPPORTED_EMBEDDING_MODEL} query embedding.")
        else:
            query_emb = compute_lexical_vector(query)

        q_vec = np.array(query_emb, dtype=np.float32)
        q_norm = np.linalg.norm(q_vec)
        if q_norm == 0:
            q_norm = 1.0

        scores: List[Tuple[float, Dict[str, Any]]] = []

        for row in rows:
            chunk_dict = dict(row)
            emb_list = json.loads(chunk_dict.pop("embedding"))
            c_vec = np.array(emb_list, dtype=np.float32)

            if len(c_vec) != len(q_vec):
                raise RuntimeError(
                    f"Vector dimension mismatch: query is {len(q_vec)} but chunk is {len(c_vec)}."
                )

            c_norm = np.linalg.norm(c_vec)
            denom = q_norm * c_norm
            similarity = float(np.dot(q_vec, c_vec) / denom) if denom > 0 else 0.0

            # Lexical exact match boost
            query_words = [w for w in re.split(r"[^\w]+", query.lower()) if len(w) > 2]
            chunk_lower = chunk_dict["text"].lower()
            term_matches = sum(1 for term in query_words if term in chunk_lower)
            if query_words:
                kw_ratio = term_matches / len(query_words)
                final_score = (similarity * 0.75) + (kw_ratio * 0.25)
            else:
                final_score = similarity

            chunk_dict["similarity_score"] = round(final_score, 4)
            scores.append((final_score, chunk_dict))

        scores.sort(key=lambda x: x[0], reverse=True)
        return [item[1] for item in scores[:top_k]], active_model
