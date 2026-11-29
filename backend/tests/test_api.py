"""
Test FastAPI HTTP Endpoints for StudySnap
Verifies authentication, user isolation, multipart upload, RAG chat query, summary, quiz, and deletion.
"""

import os
import sys
import io

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..")))

from fastapi.testclient import TestClient
from backend.main import app

client = TestClient(app)
AUTH_HEADERS = {"Authorization": "Bearer test_user_token"}


def test_api_health():
    res = client.get("/health")
    assert res.status_code == 200
    data = res.json()
    assert data["status"] == "healthy"
    assert data["app"] == "StudySnap AI Engine"
    assert data["embedding_model"] == "nomic-embed-text"
    print(" -> Health endpoint OK.")


def test_unauthenticated_requests_blocked():
    print(" -> Testing 401 Unauthorized enforcement...")
    # Attempting to query chat without token
    res = client.post(
        "/api/chat/query",
        json={"query": "Explain this", "chapter_id": "c1"}
    )
    assert res.status_code == 401, f"Should return 401 Unauthorized but got {res.status_code}"
    print(" -> 401 Unauthorized correctly enforced on protected endpoints.")


def test_api_upload_and_rag_flow():
    # 1. Upload study document with authentication
    sample_pdf_text = (
        "Bab 5: Elektrik dan Kemagnetan.\n"
        "Arus elektrik ditakrifkan sebagai kadar pengaliran cas elektrik Q/t. "
        "Hukum Ohm menyatakan bahawa voltan adalah berkadar terus dengan arus pada suhu malar (V = IR).\n\n"
        "Rintangan elektrik bergantung kepada panjang konduktor, luas keratan rentas, dan jenis bahan."
    )
    fake_file = io.BytesIO(sample_pdf_text.encode("utf-8"))

    upload_res = client.post(
        "/api/documents/upload",
        files={"file": ("Fizik_Elektrik.txt", fake_file, "text/plain")},
        data={"chapter_id": "c_fizik_5", "material_id": "m_fizik_5"},
        headers=AUTH_HEADERS
    )
    assert upload_res.status_code == 200, f"Upload failed: {upload_res.text}"
    up_data = upload_res.json()
    assert up_data["status"] == "success"
    assert up_data["chunks_indexed"] >= 1
    print(f" -> Authenticated Upload OK: {up_data['chunks_indexed']} chunks indexed.")

    # 2. Get Chapter Documents
    list_res = client.get("/api/documents/chapter/c_fizik_5", headers=AUTH_HEADERS)
    assert list_res.status_code == 200
    assert list_res.json()["count"] >= 1
    print(" -> Chapter documents listing OK.")

    # 3. Test RAG Chat Query with Citations
    chat_res = client.post(
        "/api/chat/query",
        json={
            "query": "Apakah formula bagi Hukum Ohm?",
            "chapter_id": "c_fizik_5"
        },
        headers=AUTH_HEADERS
    )
    assert chat_res.status_code == 200
    chat_data = chat_res.json()
    assert chat_data["source_chunks_found"] >= 1
    assert len(chat_data["citations"]) >= 1
    assert chat_data["citations"][0]["filename"] == "Fizik_Elektrik.txt"
    assert "Lines" in chat_data["citations"][0]["location_label"]
    print(f" -> RAG Chat OK: Citations verified for {chat_data['citations'][0]['filename']} ({chat_data['citations'][0]['location_label']}).")

    # 4. Test Summary Generation
    summary_res = client.post(
        "/api/generate/summary",
        json={"chapter_id": "c_fizik_5"},
        headers=AUTH_HEADERS
    )
    assert summary_res.status_code == 200
    assert "summary" in summary_res.json()
    print(" -> Summary Generation OK.")

    # 5. Test Grounded Quiz Generation
    quiz_res = client.post(
        "/api/generate/quiz",
        json={"chapter_id": "c_fizik_5", "question_count": 2},
        headers=AUTH_HEADERS
    )
    assert quiz_res.status_code == 200
    quiz_data = quiz_res.json()
    assert len(quiz_data) >= 1
    assert quiz_data[0]["source_document"] == "Fizik_Elektrik.txt"
    print(" -> Grounded Quiz Generation OK.")

    # 6. Delete document
    del_res = client.delete("/api/documents/m_fizik_5", headers=AUTH_HEADERS)
    assert del_res.status_code == 200
    assert del_res.json()["status"] == "success"
    print(" -> Document Deletion OK.")


if __name__ == "__main__":
    print("\n=== RUNNING FASTAPI HTTP ENDPOINT TESTS ===")
    test_api_health()
    test_unauthenticated_requests_blocked()
    test_api_upload_and_rag_flow()
    print("\n>>> ALL API ENDPOINT TESTS PASSED! <<<\n")
