# StudySnap — Test Report

**Device:** HONOR X9c (Android), connected to a Windows 11 laptop with an RTX 5060 (8 GB).
**AI:** Ollama, running locally: `llama3` for chat, quiz and flashcards, `nomic-embed-text` for embeddings, `qwen2.5vl:3b` for images.
**Date:** 28 November 2026

## 1. Automated tests

| Suite | What it checks | Tests | Result |
|---|---|---|---|
| ChatHistoryTest | Saving, replying to, deleting and streaming chat messages | 6 | Pass |
| LatexStripTest | Cleaning AI maths/LaTeX into readable text | 6 | Pass |
| StudyApiClientTest | Parsing backend responses (answers, citations, errors) | 5 | Pass |
| StudyProgressTest | Chapter and subject progress calculation | 2 | Pass |
| SymbolCodesTest | Every icon used in the UI has a glyph (no blank icons) | 1 | Pass |
| **App total** | | **20** | **20 pass, 0 fail** |
| `backend/tests` (pytest) | Forged Firebase token rejected (401) and guest token off unless enabled; account deletion removes only that user's data; HTTP upload → chat → summary → quiz → delete flow; parsing, user isolation, citations, flashcards | 12 | 12 pass, 0 fail (the RAG/AI tests need Ollama running) |

Run with `./gradlew testDebugUnitTest` and `python -m pytest backend/tests`.

## 2. Functional tests on the phone

| # | Test | Steps | Expected | Result |
|---|---|---|---|---|
| F1 | AI chat answers from the PDF | Assistant → ask about the chapter | Answer streams in word by word, with the source PDF cited | Pass |
| F2 | Image question | Assistant → 📎 → photo of a maths question | Vision model reads the image and the answer is correct | Pass |
| F3 | AI quiz from the PDF | Home → Quiz (Discrete Mathematics, Chapter 1) | Questions labelled "FROM YOUR PDF" | Pass (9 questions) |
| F4 | AI flashcards | Home → Flashcards | Cards with question/answer and source page | Pass (6 cards, "Page 1", source file shown) |
| F5 | Quiz size handling | Quiz with fewer than 10 valid questions | Screens show "Question 1 of 9", progress and score use the real count | Pass |
| F6 | Second account, same PDF | Index a PDF already indexed by another account | Indexed separately per account | Pass (failed with HTTP 500 before the fix) |
| F7 | Chapter PDF auto-upload | Open a chapter whose PDF is not on the backend yet | App uploads its local copy, then AI features work | Pass |
| F8 | Wi-Fi mode (no USB) | Start the backend on the network, unplug USB, open the app | App finds the laptop on the network by itself; AI works over Wi-Fi | Pass (found on the laptop hotspot, no setup) |
| F9 | Security in Wi-Fi mode | Backend reachable on the network | Only real Firebase sign-ins are accepted; guest token refused | Pass |
| F10 | Pro screen | Profile → StudySnap Pro | Shows tier and limits ("Unlimited" for Pro) | Pass |

## 3. Performance (measured)

| Action | Time |
|---|---|
| Chat: first words appear | about 0.3–3 s (about 6 s while a quiz is generating at the same time) |
| First quiz for a chapter | 41–116 s (llama3 on the laptop GPU) |
| Next quiz for the same chapter | Ready straight away: it is prepared in the background after each quiz |
| Flashcards (6 cards) | under 1 minute |

## 4. Security tests

| Test | Result |
|---|---|
| Forged JWT with the correct project but a fake signature | Rejected, 401 |
| Guest token (`demo_local_token`) without `STUDYSNAP_ALLOW_DEMO_TOKEN=1` | Rejected, 401 |
| User A requesting User B's documents | Not possible: every query filters by the verified user id |
| Secrets in git | `backend/.env`, databases and uploads are git-ignored |

## 5. Not yet tested / known limitations

- **Login, Sign Up and Log out:** to be tested by the student with their own password.
- **"Try a sample subject" for a new account:** to be tested after creating a new account.
- **AI speed:** the first quiz takes 1–2 minutes because the model runs on a laptop GPU. A cloud GPU or a smaller model would be faster.
- **Pro payment:** simulated. Upgrading changes the tier in the database; no real payment provider is connected.
- **The laptop must be on** (with Ollama and the backend running) for any AI feature to work.
