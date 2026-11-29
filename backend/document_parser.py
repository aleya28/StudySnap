"""
StudySnap Document Parser
Extracts text from PDF, DOCX, and TXT documents with true structural metadata,
and chunks text into semantic segments for RAG retrieval.
NEVER fabricates physical page numbers for formats without pagination (like DOCX/TXT).
"""

import os
import re
from typing import List, Optional
from pydantic import BaseModel
import pypdf
import docx


class DocumentUnit(BaseModel):
    unit_index: int
    page_number: Optional[int] = None
    location_label: str
    text: str
    char_count: int


class ParsedDocument(BaseModel):
    filename: str
    format: str
    total_units: int
    total_characters: int
    units: List[DocumentUnit]


class DocumentChunk(BaseModel):
    chunk_id: str
    material_id: str
    chapter_id: str
    filename: str
    page_number: Optional[int] = None
    location_label: str
    text: str
    char_count: int


def clean_text(raw: str) -> str:
    """Normalize whitespace and strip non-printable characters."""
    if not raw:
        return ""
    text = raw.replace("\u00a0", " ").replace("\r\n", "\n").replace("\r", "\n")
    text = re.sub(r"\n{3,}", "\n\n", text)
    text = re.sub(r"[ \t]+", " ", text)
    return text.strip()


def parse_pdf(file_path: str, filename: str) -> ParsedDocument:
    """Extract true page-indexed text from PDF using pypdf."""
    reader = pypdf.PdfReader(file_path)
    total_pages = len(reader.pages)
    units: List[DocumentUnit] = []
    total_chars = 0

    for idx, page in enumerate(reader.pages):
        page_num = idx + 1
        page_raw = page.extract_text() or ""
        cleaned = clean_text(page_raw)
        char_count = len(cleaned)
        total_chars += char_count
        units.append(DocumentUnit(
            unit_index=page_num,
            page_number=page_num,
            location_label=f"Page {page_num}",
            text=cleaned,
            char_count=char_count
        ))

    return ParsedDocument(
        filename=filename,
        format="pdf",
        total_units=total_pages,
        total_characters=total_chars,
        units=units
    )


def parse_docx(file_path: str, filename: str) -> ParsedDocument:
    """
    Extract structured text from DOCX by document sections and headings.
    Does NOT fabricate page numbers; uses true Section/Heading labels.
    """
    doc = docx.Document(file_path)
    units: List[DocumentUnit] = []
    current_section_texts: List[str] = []
    section_index = 1
    current_heading = "Introduction / Opening"
    total_chars = 0

    for paragraph in doc.paragraphs:
        txt = clean_text(paragraph.text)
        if not txt:
            continue

        # Detect heading styles
        if paragraph.style and paragraph.style.name and "Heading" in paragraph.style.name:
            if current_section_texts:
                sec_text = "\n\n".join(current_section_texts)
                c_count = len(sec_text)
                total_chars += c_count
                units.append(DocumentUnit(
                    unit_index=section_index,
                    page_number=None,
                    location_label=f"Section {section_index} ({current_heading[:30]})",
                    text=sec_text,
                    char_count=c_count
                ))
                section_index += 1
                current_section_texts = []
            current_heading = txt

        current_section_texts.append(txt)

    if current_section_texts:
        sec_text = "\n\n".join(current_section_texts)
        c_count = len(sec_text)
        total_chars += c_count
        units.append(DocumentUnit(
            unit_index=section_index,
            page_number=None,
            location_label=f"Section {section_index} ({current_heading[:30]})",
            text=sec_text,
            char_count=c_count
        ))

    if not units:
        units.append(DocumentUnit(unit_index=1, page_number=None, location_label="Section 1", text="", char_count=0))

    return ParsedDocument(
        filename=filename,
        format="docx",
        total_units=len(units),
        total_characters=total_chars,
        units=units
    )


def parse_txt(file_path: str, filename: str) -> ParsedDocument:
    """Extract text from plain text or markdown files with line range labels."""
    with open(file_path, "r", encoding="utf-8", errors="replace") as f:
        lines = f.readlines()

    units: List[DocumentUnit] = []
    line_batch_size = 50
    total_chars = 0
    unit_counter = 1

    for start_idx in range(0, len(lines), line_batch_size):
        batch = lines[start_idx:start_idx + line_batch_size]
        text_block = clean_text("".join(batch))
        if not text_block:
            continue
        c_count = len(text_block)
        total_chars += c_count
        end_idx = min(start_idx + line_batch_size, len(lines))
        units.append(DocumentUnit(
            unit_index=unit_counter,
            page_number=None,
            location_label=f"Lines {start_idx + 1}-{end_idx}",
            text=text_block,
            char_count=c_count
        ))
        unit_counter += 1

    if not units:
        units.append(DocumentUnit(unit_index=1, page_number=None, location_label="Document", text="", char_count=0))

    return ParsedDocument(
        filename=filename,
        format="txt",
        total_units=len(units),
        total_characters=total_chars,
        units=units
    )


def extract_document(file_path: str, filename: str) -> ParsedDocument:
    """Auto-detect format and extract text with genuine metadata."""
    ext = os.path.splitext(filename)[1].lower()
    if ext == ".pdf":
        return parse_pdf(file_path, filename)
    elif ext in [".docx", ".doc"]:
        return parse_docx(file_path, filename)
    else:
        return parse_txt(file_path, filename)


def chunk_document(
    parsed: ParsedDocument,
    material_id: str,
    chapter_id: str,
    chunk_word_size: int = 350,
    overlap_words: int = 70
) -> List[DocumentChunk]:
    """
    Split document into semantic overlapping chunks while preserving
    exact page numbers (for PDFs) and section/line locations (for DOCX/TXT).
    """
    chunks: List[DocumentChunk] = []
    chunk_counter = 0

    for unit in parsed.units:
        unit_text = unit.text.strip()
        if not unit_text:
            continue

        words = unit_text.split()
        if len(words) <= chunk_word_size:
            chunk_counter += 1
            chunks.append(DocumentChunk(
                chunk_id=f"{material_id}_u{unit.unit_index}_c{chunk_counter}",
                material_id=material_id,
                chapter_id=chapter_id,
                filename=parsed.filename,
                page_number=unit.page_number,
                location_label=unit.location_label,
                text=unit_text,
                char_count=len(unit_text)
            ))
        else:
            step = chunk_word_size - overlap_words
            for start in range(0, len(words), step):
                chunk_words = words[start:start + chunk_word_size]
                if not chunk_words:
                    break
                chunk_text = " ".join(chunk_words)
                chunk_counter += 1
                chunks.append(DocumentChunk(
                    chunk_id=f"{material_id}_u{unit.unit_index}_c{chunk_counter}",
                    material_id=material_id,
                    chapter_id=chapter_id,
                    filename=parsed.filename,
                    page_number=unit.page_number,
                    location_label=unit.location_label,
                    text=chunk_text,
                    char_count=len(chunk_text)
                ))
                if start + chunk_word_size >= len(words):
                    break

    return chunks
