# StudySnap

![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF)
![Python](https://img.shields.io/badge/Python-FastAPI-009688)
![AI](https://img.shields.io/badge/AI-Ollama%20(local)-black)

An Android study companion. Students organise subjects and chapters, upload lecture PDFs, and get AI help built from **their own notes**: a chat tutor, quizzes, flashcards, summaries and key points. Each answer cites the PDF page it came from.

All AI runs **locally and for free** through [Ollama](https://ollama.com). No paid API key is needed.

| Home | AI Assistant | Quiz | Flashcards |
|---|---|---|---|
| <img src="docs/screenshots/home.jpg" width="200"> | <img src="docs/screenshots/assistant.jpg" width="200"> | <img src="docs/screenshots/quiz.jpg" width="200"> | <img src="docs/screenshots/flashcards.jpg" width="200"> |

## Tech stack
- **Android:** Kotlin, Jetpack Compose, Room, OkHttp, Firebase Authentication
- **Backend:** Python, FastAPI, SQLite (vector store), pypdf / python-docx
- **AI (local, free):** Ollama with `llama3` (chat, quiz, flashcards), `nomic-embed-text` (embeddings), `qwen2.5vl:3b` (reading images)
- **Method:** Retrieval-Augmented Generation (RAG): answers are grounded in the student's own PDFs, with page citations

## Architecture

```mermaid
flowchart LR
    subgraph Phone["Android app (Kotlin, Jetpack Compose)"]
        UI[Screens: Home, Subjects, Chapter,<br/>Quiz, Flashcards, Assistant, Profile]
        DS[DemoState ViewModel<br/>+ Room / SharedPreferences cache]
        API[StudyApiClient<br/>OkHttp]
        UI --> DS --> API
    end
    FB[(Firebase Auth)]
    subgraph Laptop["Backend (Python, FastAPI)"]
        AUTH[Token check<br/>Firebase signature]
        RAG[RagEngine<br/>retrieve + prompt]
        VS[(SQLite vector store<br/>backend/storage/studysnap_rag.db)]
        PARSE[document_parser<br/>PDF / DOCX / TXT]
    end
    subgraph Ollama["Ollama (local AI)"]
        LLM[llama3: chat, quiz, flashcards]
        EMB[nomic-embed-text: embeddings]
        VIS[qwen2.5vl:3b: images]
    end
    DS -- sign in --> FB
    API -- "HTTPS/HTTP + Bearer token<br/>(USB: adb reverse :8001)" --> AUTH --> RAG
    PARSE -- chunks --> VS
    RAG -- top-k chunks --> VS
    RAG --> LLM
    VS --> EMB
    RAG --> VIS
```

**How an answer is made (RAG):**
1. **Upload.** The PDF is split into page-labelled chunks. Each chunk is embedded with `nomic-embed-text` and stored in SQLite.
2. **Ask.** The question is embedded too. The closest chunks from *that chapter only* are retrieved.
3. **Answer.** `llama3` answers using only those chunks, cites the source pages, and streams the reply word by word to the app.
4. **Quiz.** When a chapter opens, the backend starts preparing its quiz in the background. Pressing *Quiz* usually finds it ready.

## Features
- Subjects → chapters → materials (PDF, DOCX, TXT), with a built-in PDF viewer
- AI Assistant with streaming answers and citations. It can also read attached photos (handwritten maths, screenshots) or documents.
- AI quiz (6–10 MCQs with explanations), flashcards, summary, key points and notes
- Progress, study streak, quiz history, PDF export and sharing of notes
- Free / Pro tiers with daily limits

> **Note on Pro:** payment is **simulated** for this project. Upgrading flips the tier in the backend database (`user_subscriptions`). No real payment provider is connected.

## Getting started

### Requirements
- Android Studio (JDK 17+, Android SDK)
- Python 3.11+
- [Ollama](https://ollama.com)

### 1. Firebase
Create a Firebase project with Email/Password sign-in, add an Android app with package `com.studysnap.app`, and put its `google-services.json` in `app/`. This file is private to each developer, so it is not included in the repository. Without it the app still builds, but sign-in is unavailable.

### 2. AI models
```bash
ollama pull llama3
ollama pull nomic-embed-text
ollama pull qwen2.5vl:3b
```

### 3. Backend
```bash
pip install -r backend/requirements.txt
python -m uvicorn backend.main:app --host 0.0.0.0 --port 8001
```
Optional settings live in `backend/.env` (see `backend/.env.example`): `OLLAMA_CHAT_MODEL`, `OLLAMA_NUM_CTX`, `OLLAMA_KEEP_ALIVE`, and others.

### 4. Android app
```bash
./gradlew installDebug
```

### Connecting the phone
The app finds the backend by itself, with nothing to configure:
- **USB:** run `adb reverse tcp:8001 tcp:8001`, and the app uses `127.0.0.1:8001`.
- **Wi-Fi / hotspot:** with the phone and the computer on the same network, the app scans the local network for the StudySnap backend.

If the connection changes while the app is open (for example, the USB cable is unplugged), the next request switches over automatically.

### New accounts
A new account starts empty. **Try a sample subject** on Home adds two chapters with sample PDFs. Chapter PDFs are sent to the backend automatically, so Quiz, Flashcards and Ask AI work for any account.

## Security
- Every backend call needs a Firebase ID token. The backend checks Google's **signature and expiry**, not just the token's format. Each user can only see their own documents.
- The offline guest token works only when `STUDYSNAP_ALLOW_DEMO_TOKEN=1` is set; leave it unset whenever the backend is reachable from a network.
- Secrets (`backend/.env`), databases and uploaded files are git-ignored.

## Tests
App unit tests (chat history, progress, API parsing, LaTeX clean-up, icon mapping):
```powershell
./gradlew testDebugUnitTest
```
Backend tests (auth, account deletion, API flow, RAG). Each run uses a temporary database, so the real data is never touched:
```powershell
pip install pytest
```
```powershell
python -m pytest backend/tests
```
Results are written up in [docs/TEST_REPORT.md](docs/TEST_REPORT.md).

## Project layout
```
StudySnap/
├── app/                         Android app (Kotlin, Jetpack Compose)
│   └── src/
│       ├── main/java/com/studysnap/app/
│       │   ├── data/            DemoState (state + logic), StudyApiClient, ChatHistory, Room database
│       │   └── ui/
│       │       ├── screens/     home, library, study, assistant, profile, auth
│       │       ├── components/  shared widgets, PDF export
│       │       └── theme/       design system (colours, type, icons)
│       ├── main/assets/samples/ sample PDFs for "Try a sample subject"
│       ├── test/                unit tests
│       └── androidTest/         on-device UI tests
├── backend/                     Python FastAPI server
│   ├── main.py                  endpoints, auth, quiz prefetch, account deletion
│   ├── rag_engine.py            prompts, Ollama calls, quiz/flashcard generation
│   ├── vector_store.py          SQLite chunks + embeddings, similarity search
│   ├── document_parser.py       PDF / DOCX / TXT text extraction
│   ├── subscription.py          Free / Pro plans and daily limits
│   ├── tests/                   pytest suite (temporary database)
│   ├── scripts/                 re-index embeddings, manual end-to-end checks against a running server
│   └── storage/                 runtime data, git-ignored: studysnap_rag.db and uploads/
└── docs/                        test report, Firestore rules, optional Supabase storage setup
```
