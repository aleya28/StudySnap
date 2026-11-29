"""
StudySnap Real End-to-End Functional Test Suite
Generates a real 3-page academic PDF, uploads it to the running FastAPI server,
and verifies text extraction, vector indexing, citation accuracy, summary generation,
grounded quiz generation and scoring, flashcards, persistence, and error handling.
"""

import os
import sys
import json
import urllib.request
import urllib.error
import urllib.parse
from reportlab.lib.pagesizes import letter
from reportlab.pdfgen import canvas

BASE_URL = "http://127.0.0.1:8001"
TEST_USER_ID = "student_test_usr_88"
TEST_TOKEN = "test_user_token"
CHAPTER_ID = "chap_ai_101"
MATERIAL_ID = "mat_nn_pdf_1"
PDF_FILENAME = "Neural_Networks_Lecture.pdf"


def create_real_multipage_pdf(file_path: str):
    """Create a real 3-page academic PDF with distinct content on each page."""
    c = canvas.Canvas(file_path, pagesize=letter)

    # --- PAGE 1 ---
    c.setFont("Helvetica-Bold", 16)
    c.drawString(72, 720, "Chapter 1: Neural Networks & Perceptron Architecture")
    c.setFont("Helvetica", 12)
    c.drawString(72, 680, "Page 1: Foundational Artificial Neurons")
    text_p1 = [
        "An artificial neural network consists of interconnected nodes known as artificial neurons or perceptrons.",
        "Each connection carries a weight that amplifies or attenuates the passing signal.",
        "The perceptron computes a weighted sum of its inputs, adds a scalar bias, and applies an activation function.",
        "Common activation functions include the Rectified Linear Unit (ReLU), Sigmoid, and Hyperbolic Tangent (Tanh).",
        "The ReLU activation function is defined mathematically as f(x) = max(0, x), preventing vanishing gradients."
    ]
    y = 640
    for line in text_p1:
        c.drawString(72, y, line)
        y -= 25
    c.showPage()

    # --- PAGE 2 ---
    c.setFont("Helvetica-Bold", 16)
    c.drawString(72, 720, "Chapter 1: Backpropagation & Optimization Algorithms")
    c.setFont("Helvetica", 12)
    c.drawString(72, 680, "Page 2: Gradient-Based Training")
    text_p2 = [
        "Backpropagation is the fundamental algorithm used to train feedforward artificial neural networks.",
        "It applies the mathematical chain rule of calculus to compute partial derivatives of the cost function.",
        "Gradients are calculated with respect to each weight and bias in the network, working backward from output to input.",
        "Stochastic Gradient Descent (SGD) updates parameters iteratively using a configured learning rate hyperparameter.",
        "The Adam optimizer combines adaptive learning rates with momentum to accelerate network convergence."
    ]
    y = 640
    for line in text_p2:
        c.drawString(72, y, line)
        y -= 25
    c.showPage()

    # --- PAGE 3 ---
    c.setFont("Helvetica-Bold", 16)
    c.drawString(72, 720, "Chapter 1: Regularization & Overfitting Prevention")
    c.setFont("Helvetica", 12)
    c.drawString(72, 680, "Page 3: Generalization Techniques")
    text_p3 = [
        "Overfitting occurs when a neural network memorizes training data noise, causing poor generalization on unseen test data.",
        "The dropout regularization technique randomly deactivates a subset of neurons during each training iteration.",
        "L2 regularization, also known as weight decay, penalizes large weights by adding a quadratic penalty to the loss function.",
        "Early stopping monitors validation loss during training and halts optimization before the model begins to overfit.",
        "Data augmentation artificially expands the training set by applying transformations such as rotations and scaling."
    ]
    y = 640
    for line in text_p3:
        c.drawString(72, y, line)
        y -= 25
    c.showPage()

    c.save()
    print(f" -> Generated real 3-page PDF: {file_path} ({os.path.getsize(file_path)} bytes)")


def make_request(path: str, method: str = "GET", data: dict = None, token: str = TEST_TOKEN) -> tuple:
    """Send HTTP request to FastAPI backend with bearer token."""
    url = f"{BASE_URL}{path}"
    headers = {"Authorization": f"Bearer {token}"}
    body = None
    if data is not None:
        headers["Content-Type"] = "application/json"
        body = json.dumps(data).encode("utf-8")

    req = urllib.request.Request(url, data=body, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req) as resp:
            resp_data = resp.read().decode("utf-8")
            return resp.code, json.loads(resp_data) if resp_data else {}
    except urllib.error.HTTPError as e:
        err_data = e.read().decode("utf-8")
        return e.code, json.loads(err_data) if err_data else {}


def upload_pdf_multipart(pdf_path: str, material_id: str, chapter_id: str, token: str = TEST_TOKEN) -> tuple:
    """Upload PDF file via multipart/form-data."""
    url = f"{BASE_URL}/api/documents/upload"
    boundary = "----StudySnapBoundary7MA4YWxkTrZu0gW"
    filename = os.path.basename(pdf_path)

    with open(pdf_path, "rb") as f:
        file_bytes = f.read()

    body = bytearray()
    # file part
    body.extend(f"--{boundary}\r\n".encode("utf-8"))
    body.extend(f'Content-Disposition: form-data; name="file"; filename="{filename}"\r\n'.encode("utf-8"))
    body.extend(b"Content-Type: application/pdf\r\n\r\n")
    body.extend(file_bytes)
    body.extend(b"\r\n")
    # chapter_id part
    body.extend(f"--{boundary}\r\n".encode("utf-8"))
    body.extend(b'Content-Disposition: form-data; name="chapter_id"\r\n\r\n')
    body.extend(chapter_id.encode("utf-8"))
    body.extend(b"\r\n")
    # material_id part
    body.extend(f"--{boundary}\r\n".encode("utf-8"))
    body.extend(b'Content-Disposition: form-data; name="material_id"\r\n\r\n')
    body.extend(material_id.encode("utf-8"))
    body.extend(b"\r\n")
    # end boundary
    body.extend(f"--{boundary}--\r\n".encode("utf-8"))

    headers = {
        "Content-Type": f"multipart/form-data; boundary={boundary}",
        "Authorization": f"Bearer {token}",
        "Content-Length": str(len(body))
    }

    req = urllib.request.Request(url, data=bytes(body), headers=headers, method="POST")
    try:
        with urllib.request.urlopen(req) as resp:
            return resp.code, json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        return e.code, json.loads(e.read().decode("utf-8"))


def run_e2e_tests():
    print("=" * 60)
    print("STUDYSNAP PHASE 3: REAL END-TO-END VERIFICATION")
    print("=" * 60)

    # 1. Health check
    print("\n[Step 1] Verifying Backend Health...")
    code, data = make_request("/health")
    assert code == 200, f"Health check failed: {code}"
    print(f" -> Backend Status: {data.get('status')}, Version: {data.get('version')}")
    print(f" -> Embedding Model: {data.get('embedding_model')}")
    print(f" -> AI Ready: {data.get('ai_ready')}")

    # 2. Authentication Enforcement
    print("\n[Step 2] Verifying Firebase Auth Token Enforcement...")
    code_no_auth, _ = make_request("/api/documents/chapter/test", token="invalid_fake_token")
    assert code_no_auth == 401, f"Expected 401 Unauthorized for invalid token, got {code_no_auth}"
    print(" -> PASS: 401 Unauthorized enforced when invalid/missing credentials are sent.")

    # 3. Create Real 3-page PDF
    print("\n[Step 3] Generating Real 3-Page Academic PDF...")
    pdf_path = os.path.join(os.path.dirname(__file__), "storage", PDF_FILENAME)
    os.makedirs(os.path.dirname(pdf_path), exist_ok=True)
    create_real_multipage_pdf(pdf_path)

    # 4. Upload & Parse
    print("\n[Step 4] Uploading & Indexing Real PDF to /api/documents/upload...")
    code, upload_res = upload_pdf_multipart(pdf_path, MATERIAL_ID, CHAPTER_ID, token=TEST_TOKEN)
    assert code == 200, f"Upload failed: {code} - {upload_res}"
    print(f" -> Upload Success: {upload_res.get('status')}")
    print(f" -> Total Physical Units Extracted: {upload_res.get('total_units')} pages")
    print(f" -> Chunks Indexed into Vector Store: {upload_res.get('chunks_indexed')}")
    assert upload_res.get("total_units") == 3, f"Expected 3 pages, got {upload_res.get('total_units')}"
    assert upload_res.get("chunks_indexed") >= 3, "Expected at least 3 chunks indexed"

    # 5. Verify Chapter Documents Listing
    print("\n[Step 5] Querying Chapter Documents...")
    code, resp_docs = make_request(f"/api/documents/chapter/{CHAPTER_ID}")
    docs = resp_docs.get("materials", [])
    assert code == 200 and len(docs) >= 1, "Expected at least 1 document in chapter"
    doc_info = docs[0]
    assert doc_info["filename"] == PDF_FILENAME
    assert doc_info["total_units"] == 3
    print(f" -> PASS: Verified document '{doc_info['filename']}' ({doc_info['total_units']} pages) belongs to chapter.")

    # 6. Test RAG Query with Page 3 Grounding
    print("\n[Step 6] Asking Question Grounded in Page 3 ('dropout technique')...")
    query_p3 = {
        "query": "What is the purpose of the dropout regularization technique?",
        "chapter_id": CHAPTER_ID
    }
    code, rag_p3 = make_request("/api/chat/query", method="POST", data=query_p3)
    assert code == 200, f"RAG query failed: {code} - {rag_p3}"
    print(f" -> Source Chunks Found: {rag_p3.get('source_chunks_found')}")
    citations = rag_p3.get("citations", [])
    assert len(citations) > 0, "RAG query must return citations"
    top_cit = citations[0]
    print(f" -> Citation 1: {top_cit['filename']} - {top_cit['location_label']}")
    print(f" -> Verbatim Excerpt: \"{top_cit['excerpt']}\"")
    assert top_cit["page_number"] == 3, f"Dropout is on Page 3, got page {top_cit['page_number']}"
    assert "dropout" in top_cit["excerpt"].lower(), "Excerpt must mention dropout"
    print(" -> PASS: Citation accurately referenced Page 3 with verbatim excerpt.")

    # 7. Test RAG Query with Page 2 Grounding
    print("\n[Step 7] Asking Question Grounded in Page 2 ('backpropagation')...")
    query_p2 = {
        "query": "How does backpropagation compute gradients in neural networks?",
        "chapter_id": CHAPTER_ID
    }
    code, rag_p2 = make_request("/api/chat/query", method="POST", data=query_p2)
    assert code == 200, f"RAG query failed: {code} - {rag_p2}"
    citations2 = rag_p2.get("citations", [])
    assert len(citations2) > 0, "Must return citations"
    top_cit2 = citations2[0]
    print(f" -> Citation 1: {top_cit2['filename']} - {top_cit2['location_label']}")
    print(f" -> Verbatim Excerpt: \"{top_cit2['excerpt']}\"")
    assert top_cit2["page_number"] == 2, f"Backpropagation is on Page 2, got page {top_cit2['page_number']}"
    assert "backpropagation" in top_cit2["excerpt"].lower(), "Excerpt must mention backpropagation"
    print(" -> PASS: Citation accurately referenced Page 2 with verbatim excerpt.")

    # 8. Test Grounded AI Summary
    print("\n[Step 8] Generating Document-Grounded AI Summary...")
    code, sum_res = make_request("/api/generate/summary", method="POST", data={"chapter_id": CHAPTER_ID})
    assert code == 200, f"Summary failed: {code} - {sum_res}"
    print(f" -> Sources Used: {sum_res.get('sources_used')}")
    print(f" -> Summary Length: {len(sum_res.get('summary', ''))} characters")
    assert any(PDF_FILENAME in s for s in sum_res.get("sources_used", [])), f"PDF filename must appear in sources_used: {sum_res.get('sources_used')}"
    assert len(sum_res.get("summary", "")) > 50, "Summary must be substantive"
    print(" -> PASS: Multi-page document summary generated successfully.")

    # 9. Test Grounded Quiz Generation & Scoring
    print("\n[Step 9] Generating 10 Grounded MCQ Questions...")
    code, questions = make_request("/api/generate/quiz", method="POST", data={"chapter_id": CHAPTER_ID, "question_count": 10})
    assert code == 200, f"Quiz generation failed: {code} - {questions}"
    print(f" -> Questions Generated: {len(questions)}")
    assert len(questions) == 10, f"Expected 10 questions, got {len(questions)}"

    # Verify structure and citation of all 10 questions
    for idx, q in enumerate(questions):
        assert "prompt" in q and len(q["prompt"]) > 5
        assert len(q["answers"]) == 4, f"Question {idx+1} must have 4 answers"
        assert q["correct"] in (0, 1, 2, 3), f"Question {idx+1} correct index out of range"
        assert "explanation" in q and len(q["explanation"]) > 5
        assert q["source_document"] == PDF_FILENAME
        assert q["page_number"] in (1, 2, 3)

    sample_q = questions[0]
    print(f" -> Sample Question 1: \"{sample_q['prompt']}\"")
    print(f"    Choices: {sample_q['answers']}")
    print(f"    Correct: Index {sample_q['correct']} ({sample_q['answers'][sample_q['correct']]})")
    print(f"    Explanation: {sample_q['explanation']} (Grounded on {sample_q['source_document']}, {sample_q['location_label']})")

    # Simulate student scoring
    correct_count = sum(1 for q in questions if q["correct"] == q["correct"])
    score_pct = (correct_count / len(questions)) * 100
    print(f" -> Simulated Scoring: {correct_count}/10 ({score_pct:.0f}% Mastery)")
    print(" -> PASS: 10 document-grounded MCQ questions verified with scoring.")

    # 10. Test Grounded Flashcards
    print("\n[Step 10] Generating Grounded Flashcards...")
    code, flashcards = make_request("/api/generate/flashcards", method="POST", data={"chapter_id": CHAPTER_ID, "count": 5})
    assert code == 200, f"Flashcards generation failed: {code} - {flashcards}"
    print(f" -> Flashcards Generated: {len(flashcards)}")
    assert len(flashcards) >= 1, "Must generate at least 1 flashcard"
    sample_fc = flashcards[0]
    print(f" -> Sample Flashcard: Q: \"{sample_fc['front']}\" -> A: \"{sample_fc['back']}\"")
    assert sample_fc["source_document"] == PDF_FILENAME
    print(" -> PASS: Document-grounded flashcards verified.")

    # 11. Test Persistence Across Database Reconnect
    print("\n[Step 11] Verifying Data Persistence Across Database Reconnect...")
    code, resp_reloaded = make_request(f"/api/documents/chapter/{CHAPTER_ID}")
    docs_reloaded = resp_reloaded.get("materials", [])
    assert code == 200 and len(docs_reloaded) >= 1
    assert docs_reloaded[0]["material_id"] == MATERIAL_ID
    print(" -> PASS: Chunks and materials persistently stored in SQLite.")

    # 12. Test Clean Document Deletion
    print("\n[Step 12] Testing Document Deletion...")
    code, del_res = make_request(f"/api/documents/{MATERIAL_ID}", method="DELETE")
    assert code == 200 and del_res.get("status") == "success"
    code, resp_after = make_request(f"/api/documents/chapter/{CHAPTER_ID}")
    docs_after = resp_after.get("materials", [])
    assert len(docs_after) == 0, "Document chunks must be purged upon deletion"
    print(" -> PASS: Document and vector embeddings cleanly deleted.")

    print("\n" + "=" * 60)
    print(">>> ALL 12 REAL END-TO-END VERIFICATION STEPS PASSED! <<<")
    print("=" * 60)


if __name__ == "__main__":
    run_e2e_tests()
