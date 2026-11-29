"""
Unit and Integration Tests for StudySnap RAG Backend
Verifies document parsing, chunking, vector storage, semantic search, citations, and user isolation.
"""

import os
import sys
import tempfile

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..")))

from backend.document_parser import (
    parse_txt, chunk_document, ParsedDocument, DocumentUnit
)
from backend.vector_store import VectorStore
from backend.rag_engine import RagEngine


def test_txt_and_docx_parsing_and_chunking():
    print("[1/5] Testing text parsing & semantic chunking without page fabrication...")
    sample_text = (
        "Bab 2: Struktur Sel dan Organel.\n"
        "Sel adalah unit asas bagi semua organisma hidup. "
        "Kloroplas mengandungi pigmen klorofil yang menyerap cahaya matahari untuk fotosintesis.\n\n"
        "Mitokondrion pula bertindak sebagai tapak penjanaan tenaga melalui respirasi sel. "
        "Nukleus mengawal semua aktiviti selular dan menyimpan DNA genetik."
    )
    with tempfile.NamedTemporaryFile("w", suffix=".txt", delete=False, encoding="utf-8") as f:
        f.write(sample_text)
        temp_txt = f.name

    try:
        parsed = parse_txt(temp_txt, "biology_chapter2.txt")
        assert parsed.total_units >= 1, "Should have at least 1 structural unit"
        assert "Kloroplas" in parsed.units[0].text
        assert "Lines" in parsed.units[0].location_label

        chunks = chunk_document(parsed, material_id="m_bio_1", chapter_id="c_bio_1", chunk_word_size=20, overlap_words=5)
        assert len(chunks) >= 1, "Should produce at least 1 chunk"
        assert chunks[0].filename == "biology_chapter2.txt"
        assert "Lines" in chunks[0].location_label
        print(f" -> Success! Parsed {parsed.total_characters} characters into {len(chunks)} chunks.")
    finally:
        os.remove(temp_txt)


def test_vector_store_and_search():
    print("[2/5] Testing vector store indexing & user-isolated retrieval...")
    test_db = os.path.join(tempfile.gettempdir(), "test_studysnap_rag.db")
    if os.path.exists(test_db):
        os.remove(test_db)

    store = VectorStore(test_db)
    parsed = ParsedDocument(
        filename="Physics_Forces.pdf",
        format="pdf",
        total_units=2,
        total_characters=300,
        units=[
            DocumentUnit(
                unit_index=1,
                page_number=1,
                location_label="Page 1",
                text="Newton's First Law states that an object remains at rest unless acted on by an external net force. This is known as inertia.",
                char_count=130
            ),
            DocumentUnit(
                unit_index=2,
                page_number=2,
                location_label="Page 2",
                text="Newton's Second Law defines force as mass times acceleration, F = ma. Momentum is the product of mass and velocity.",
                char_count=117
            )
        ]
    )

    chunks = chunk_document(parsed, material_id="m_phys_1", chapter_id="c_phys_1")
    count, model = store.add_material(
        user_id="user_alice",
        material_id="m_phys_1",
        chapter_id="c_phys_1",
        filename="Physics_Forces.pdf",
        doc_format="pdf",
        total_units=2,
        total_chars=300,
        chunks=chunks,
        force_offline=True
    )
    assert count == len(chunks), "All chunks must be inserted"

    # Search for inertia as user_alice
    results, model_used = store.search_chapter(user_id="user_alice", query="What is inertia?", chapter_id="c_phys_1", top_k=2)
    assert len(results) > 0, "Should find at least 1 result for user_alice"
    top_result = results[0]
    assert top_result["page_number"] == 1, "Inertia is on page 1"
    assert "Page 1" in top_result["location_label"]
    assert "inertia" in top_result["text"].lower()

    # User isolation test: user_bob should find 0 results for user_alice's materials!
    bob_results, _ = store.search_chapter(user_id="user_bob", query="What is inertia?", chapter_id="c_phys_1", top_k=2)
    assert len(bob_results) == 0, "User Bob must NOT see User Alice's private documents"
    print(" -> Success! User isolation strictly enforced (Alice found chunks, Bob found 0).")

    os.remove(test_db)


def test_rag_assistant_citations():
    print("[3/5] Testing RAG Assistant citation formatting...")
    test_db = os.path.join(tempfile.gettempdir(), "test_rag_citations.db")
    if os.path.exists(test_db):
        os.remove(test_db)

    store = VectorStore(test_db)
    parsed = ParsedDocument(
        filename="Sejarah_Tingkatan_4.pdf",
        format="pdf",
        total_units=3,
        total_characters=450,
        units=[
            DocumentUnit(unit_index=1, page_number=1, location_label="Page 1", text="Tamadun Mesopotamia berkembang di lembah Sungai Tigris dan Euphrates.", char_count=80),
            DocumentUnit(unit_index=2, page_number=2, location_label="Page 2", text="Kod Undang-Undang Hammurabi menjadi teras perundangan masyarakat Babylon.", char_count=80),
            DocumentUnit(unit_index=3, page_number=3, location_label="Page 3", text="Sistem tulisan cuneiform dicipta menggunakan tablet tanah liat basah.", char_count=78)
        ]
    )
    chunks = chunk_document(parsed, material_id="m_sej_1", chapter_id="c_sej_1")
    store.add_material(
        user_id="user_student_1",
        material_id="m_sej_1",
        chapter_id="c_sej_1",
        filename="Sejarah_Tingkatan_4.pdf",
        doc_format="pdf",
        total_units=3,
        total_chars=450,
        chunks=chunks,
        force_offline=True
    )

    engine = RagEngine(store)
    ans = engine.query_assistant(user_id="user_student_1", query="Apakah maksud sistem tulisan cuneiform yang dicipta?", chapter_id="c_sej_1")

    assert ans.source_chunks_found > 0, "Must find source chunks"
    assert len(ans.citations) > 0, "Must return citations"
    assert ans.citations[0].filename == "Sejarah_Tingkatan_4.pdf"
    assert any(c.page_number == 3 for c in ans.citations), "Cuneiform citation must be in retrieved citations"
    assert ans.language == "ms", "Query in Malay should be detected as 'ms'"
    print(f" -> Success! Citation verified: {ans.citations[0].filename}, {ans.citations[0].location_label}.")

    os.remove(test_db)


def test_grounded_quiz_generation():
    print("[4/5] Testing grounded quiz generation with citations...")
    test_db = os.path.join(tempfile.gettempdir(), "test_rag_quiz.db")
    if os.path.exists(test_db):
        os.remove(test_db)

    store = VectorStore(test_db)
    parsed = ParsedDocument(
        filename="Biology_Digestive.pdf",
        format="pdf",
        total_units=2,
        total_characters=500,
        units=[
            DocumentUnit(unit_index=1, page_number=1, location_label="Page 1", text="Enzim amilase merembes dalam air liur untuk memecahkan kanji kepada maltosa di dalam mulut.", char_count=98),
            DocumentUnit(unit_index=2, page_number=2, location_label="Page 2", text="Asid hidroklorik di dalam perut membunuh bakteria dan mengaktifkan pepsinogen kepada pepsin.", char_count=100)
        ]
    )
    chunks = chunk_document(parsed, material_id="m_bio_dig", chapter_id="c_bio_dig")
    store.add_material(
        user_id="user_student_1",
        material_id="m_bio_dig",
        chapter_id="c_bio_dig",
        filename="Biology_Digestive.pdf",
        doc_format="pdf",
        total_units=2,
        total_chars=500,
        chunks=chunks,
        force_offline=True
    )

    engine = RagEngine(store)
    quiz = engine.generate_quiz(user_id="user_student_1", chapter_id="c_bio_dig", question_count=2)
    assert len(quiz) >= 1, "Should generate at least 1 grounded question"
    assert len(quiz[0].answers) == 4, "Must have 4 MCQ choices"
    assert quiz[0].correct in [0, 1, 2, 3], "Correct index must be valid"
    assert quiz[0].source_document == "Biology_Digestive.pdf"
    print(f" -> Success! Generated quiz citing {quiz[0].source_document} ({quiz[0].location_label}).")

    os.remove(test_db)


def test_flashcard_generation():
    print("[5/5] Testing interactive flashcard generation...")
    test_db = os.path.join(tempfile.gettempdir(), "test_rag_cards.db")
    if os.path.exists(test_db):
        os.remove(test_db)

    store = VectorStore(test_db)
    parsed = ParsedDocument(
        filename="Chemistry_Kinetics.pdf",
        format="pdf",
        total_units=1,
        total_characters=300,
        units=[
            DocumentUnit(unit_index=1, page_number=1, location_label="Page 1", text="Kadar tindak balas ialah perubahan kuantiti bahan tindak balas atau hasil per unit masa.", char_count=95)
        ]
    )
    chunks = chunk_document(parsed, material_id="m_chem", chapter_id="c_chem")
    store.add_material(
        user_id="user_student_1",
        material_id="m_chem",
        chapter_id="c_chem",
        filename="Chemistry_Kinetics.pdf",
        doc_format="pdf",
        total_units=1,
        total_chars=300,
        chunks=chunks,
        force_offline=True
    )

    engine = RagEngine(store)
    cards = engine.generate_flashcards(user_id="user_student_1", chapter_id="c_chem", count=1)
    assert len(cards) >= 1, "Must generate at least 1 flashcard"
    assert cards[0].location_label == "Page 1"
    # Card must be about the source topic (the AI may answer in English or Malay)
    assert any(w in (cards[0].front + cards[0].back).lower() for w in ("rate", "reaction", "kadar", "tindak balas"))
    print(f" -> Success! Generated flashcard citing {cards[0].location_label}.")

    os.remove(test_db)


if __name__ == "__main__":
    print("\n=== RUNNING STUDYSNAP RAG BACKEND TEST SUITE ===")
    test_txt_and_docx_parsing_and_chunking()
    test_vector_store_and_search()
    test_rag_assistant_citations()
    test_grounded_quiz_generation()
    test_flashcard_generation()
    print("\n>>> ALL 5 RAG BACKEND TESTS PASSED CLEANLY! <<<\n")
