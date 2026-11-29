"""Re-embed every stored chunk with the current Ollama embedding model.

Run from the repo root after changing the embedding model:
    python -m backend.reindex_embeddings
Chunk text, citations and page labels are kept; only the vectors change.
"""
import json

from backend.vector_store import (
    DB_PATH, SUPPORTED_EMBEDDING_MODEL, compute_embedding, get_db_connection,
)


def main() -> None:
    conn = get_db_connection(DB_PATH)
    rows = conn.execute(
        "SELECT chunk_id, text FROM document_chunks WHERE embedding_model != ?",
        (SUPPORTED_EMBEDDING_MODEL,),
    ).fetchall()
    print(f"{len(rows)} chunks to re-embed with {SUPPORTED_EMBEDDING_MODEL}")
    for i, row in enumerate(rows, 1):
        vec = compute_embedding(row["text"])
        if vec is None:
            raise SystemExit("Embedding failed - is Ollama running with that model pulled?")
        conn.execute(
            "UPDATE document_chunks SET embedding = ?, embedding_model = ? WHERE chunk_id = ?",
            (json.dumps(vec), SUPPORTED_EMBEDDING_MODEL, row["chunk_id"]),
        )
        if i % 10 == 0:
            print(f"  {i}/{len(rows)}")
    conn.execute("UPDATE materials SET embedding_model = ?", (SUPPORTED_EMBEDDING_MODEL,))
    conn.commit()
    conn.close()
    print("done")


if __name__ == "__main__":
    main()
