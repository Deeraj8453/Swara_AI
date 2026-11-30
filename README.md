<div align="center">

# 🎙️ SWARA AI
**"Your multilingual personal AI voice assistant. Your voice is the command."**

[![Kotlin Multiplatform](https://img.shields.io/badge/Kotlin-Multiplatform-7F52FF?logo=kotlin&logoColor=white)](#)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack-Compose-4285F4?logo=jetpackcompose&logoColor=white)](#)
[![FastAPI](https://img.shields.io/badge/FastAPI-Python%203.11+-009688?logo=fastapi&logoColor=white)](#)

</div>

---

## Overview

**SWARA AI** is a voice-first, privacy-focused Android personal AI assistant backed by FastAPI. It brings ChatGPT-style conversational help into a **hands-free Siri/Alexa voice loop** built for speakers in India across **6 languages** and everyday **code-switching**:

- **Supported Languages**: Kannada (`kn-IN`), Hindi (`hi-IN`), Tamil (`ta-IN`), Telugu (`te-IN`), Malayalam (`ml-IN`), and English (`en-US`) — plus mixed speech such as **Kanglish**, **Hinglish**, and **Tanglish**.
- **Voice-Only Continuous Loop (`SiriVoiceOrb`)**: Tap the glowing Voice Orb (or trigger `"Hey Swara"`), speak naturally, hear spoken replies aloud, and continue with spoken follow-ups without typing. Tap **Stop** or say `"Stop"` anytime to interrupt.
- **Owner-Only Voice Lock (`VoiceIdentity`)**: Once the phone owner's voiceprint is enrolled, SWARA blocks unknown speakers (`OWNER_VOICE_LOCKED`) from talking with your personal assistant or accessing private reminders, notes, and memories. Sensitive/destructive operations require device biometric/PIN step-up confirmation.
- **Zero-Key Offline/Demo Fallback**: Runs core productivity intents (`CREATE_REMINDER`, `UPDATE_REMINDER`, `GET_REMINDERS`, `CREATE_NOTE`, `SEARCH_NOTES`, `CREATE_TASK`, `COMPLETE_TASK`, offline phrase translation, personal memory, date/time, calculator) on CPU without requiring an external LLM key. Open-ended reasoning uses Google Gemini when `GEMINI_API_KEY` is provided and cleanly reports when no key is set.

---

## Project Structure

```text
Swara_AI/
├── android/                        # Primary Android & KMP Mobile Client (open this folder in Android Studio)
│   ├── app/                        # Android Jetpack Compose screens, Koin DI, Navigation, Alarm/Boot receivers
│   └── shared/                     # Kotlin Multiplatform (commonMain + androidMain + iosMain)
│       ├── domain/                 # VoiceEngine, Intent action contracts, OwnerIdentityState, repositories
│       ├── data/                   # Room DB v7, SettingsRepository, OkHttp REST + WebSocket clients
│       └── presentation/           # Shared SiriVoiceOrb ChatScreen + ChatPresenter
├── backend/                        # Python 3.11+ / FastAPI Backend + Docker Companion Voice Simulator
│   ├── alembic/                    # Database migrations (0001_initial_schema)
│   ├── src/
│   │   ├── ai/                     # LanguageDetector, IntentEngine, AIRouter, GeminiProvider, FAISS memory
│   │   ├── api/endpoints/          # Auth, Users, Conversations, Chat (/ws/stream & /message), Productivity, Memory, Voice Identity, Payments, Health
│   │   ├── models/ & schemas/      # Async SQLAlchemy ORM models & Pydantic v2 schemas
│   │   ├── services/               # VoiceIdentityService (user-bound Fernet encryption), StepUpAuth
│   │   └── static/                 # Phone Voice Orb Simulator served at GET / (port 8000)
│   └── tests/                      # Automated Pytest suite
├── docs/                           # Architecture, security, getting-started & verification guides
├── docker-compose.yml              # One-command Postgres + Redis + FastAPI startup
└── .env.example                    # Environment configuration template
```

---

## Prerequisites

| Component | Needed For | Notes |
|-----------|-----------|-------|
| **Docker Desktop** | One-command full stack | Starts PostgreSQL 16, Redis 7, and FastAPI backend together |
| **Python 3.11+** | Running backend without Docker | Tested on Python 3.11.9 |
| **Android Studio / JDK 17 + Android SDK 34+** | Building & running Android APK | Always open `android/` directly, never the repo root |

---

## Environment Configuration (Optional in Demo Mode)

The application starts cleanly **without a `.env` file** and **without API keys** in `SWARA_MODE=demo`.

If you want to customize settings or run in `production` mode with Google Gemini enabled, copy `.env.example` to `.env`:

```powershell
copy .env.example .env
```

Key variables inside `.env.example`:
- `SWARA_MODE`: `demo` (default — works without `GEMINI_API_KEY` or explicit `SECRET_KEY`) or `production` (requires real non-placeholder `SECRET_KEY` and `GEMINI_API_KEY`).
- `GEMINI_API_KEY`: Optional Google Gemini API key for open-ended chat Q&A, vision analysis, and open-ended translation.
- `DATABASE_URL`: PostgreSQL async URL (`postgresql+asyncpg://...`) or SQLite (`sqlite+aiosqlite:///./swara_dev.db`).
- `REDIS_URL`: Redis connection URL (falls back cleanly to in-process stores in local dev if Redis is absent).

---

## How to Run the Application

### Option 1: Docker Compose (Fastest End-to-End Backend + Live Voice Simulator)

1. Start **Docker Desktop**, then run from the repository root:
   ```powershell
   docker compose up --build
   ```
   *(Run `docker compose up --build -d` to run in the background.)*

2. Wait for all 3 services (`postgres`, `redis`, `backend`) to become healthy:
   ```powershell
   docker compose ps
   curl http://localhost:8000/api/v1/health
   ```
   Expected response:
   ```json
   {"status":"ok","message":"SWARA AI Backend is healthy","version":"0.3.0","mode":"demo","ai_provider_configured":false}
   ```

3. Open **`http://localhost:8000`** in **Chrome** or **Microsoft Edge**:
   - Launches the **Android Voice Simulator & Backend Console** powered directly by the FastAPI server (`WS /api/v1/chat/ws/stream`, `POST /api/v1/chat/message`, `/api/v1/voice-identity/*`, `/api/v1/productivity/*`).
   - Automatically initializes a sandboxed `demo` session (`POST /api/v1/auth/demo-session`) with no secrets required.

---

### Option 2: Run Backend Locally with Python + SQLite (No Docker Required)

#### Windows (PowerShell)
```powershell
cd backend
python -m venv venv
.\venv\Scripts\Activate.ps1
pip install -r requirements.txt

$env:SWARA_MODE = "demo"
$env:DATABASE_URL = "sqlite+aiosqlite:///./local_demo.db"
$env:REDIS_URL = "redis://localhost:6379/0"
$env:CORS_ORIGINS = "http://127.0.0.1:8000,http://localhost:8000"

alembic upgrade head
uvicorn src.main:app --host 127.0.0.1 --port 8000 --reload
```
*(Use `--host 0.0.0.0 --port 8000` instead of `127.0.0.1` if a physical Android phone on your Wi-Fi needs to connect to your PC.)*

#### macOS / Linux (Bash)
```bash
cd backend
python3 -m venv venv
source venv/bin/activate
pip install -r requirements.txt

export SWARA_MODE=demo
export DATABASE_URL="sqlite+aiosqlite:///./local_demo.db"
export REDIS_URL="redis://localhost:6379/0"
export CORS_ORIGINS="http://127.0.0.1:8000,http://localhost:8000"

alembic upgrade head
uvicorn src.main:app --host 127.0.0.1 --port 8000 --reload
```

Verify health:
```bash
curl http://127.0.0.1:8000/api/v1/health
```
Then open **`http://127.0.0.1:8000`** in Chrome or Edge.

---

### Option 3: Build & Run the Native Android App

1. Open **Android Studio** -> **Open** -> select the **`android/`** directory (`Swara_AI/android`, **not** the repository root).
2. Let Gradle sync (requires **JDK 17** and Android SDK).
3. Start the backend using **Option 1** or **Option 2**.
4. Configure the backend address:
   - **Android Emulator**: No change needed — the app defaults to `http://10.0.2.2:8000`, which maps directly to host `localhost:8000`.
   - **Physical Android Phone**: Ensure the backend runs with `--host 0.0.0.0 --port 8000` and your phone is on the same Wi-Fi. In the app, go to **Settings -> Backend Connection -> Server Base URL** and enter `http://<YOUR_PC_LAN_IP>:8000`, then tap **Save URL** and **Test Ping**.
5. Build from CLI if preferred:
   ```powershell
   cd android
   .\gradlew.bat testDebugUnitTest assembleDebug
   ```
   Debug APK output is generated under `android/app/build/outputs/apk/debug/`.
6. **Recommended Android Device Setup**:
   - Grant **Microphone**, **Notifications**, and **Exact Alarms** permissions when prompted.
   - To speak/hear regional Indian languages offline on Android, install **Kannada / Hindi / Tamil / Telugu / Malayalam** voice data under Android **Settings -> System -> Languages & input -> Text-to-speech output -> Google Speech Services**.

---

## How to Use SWARA AI

### 1. Voice-Only Conversation Loop
- **Android App**: Tap **"Talk to SWARA (Voice Mode)"** on Home, then tap the animated **Voice Orb**. Speak naturally; SWARA displays live status (`Listening...`, `Thinking...`, `Speaking aloud...`), speaks the reply in your language, and automatically resumes listening when **Voice Loop: ON** is enabled. Tap the orb while speaking (or say `"Stop"`) to interrupt, or tap the top-right **Keyboard** icon if you ever prefer typing.
- **Browser Simulator (`http://localhost:8000`)**: Open in Chrome/Edge, allow microphone permission, tap the glowing **Voice Orb**, or click any voice prompt chip below the orb.

### 2. Owner-Only Voice Lock
- **In the Android App**: Open **Settings -> Voice Identity & Security -> Manage Voice Identity** to enroll your voice samples (encrypted with user-bound Fernet keys on the server). With **Owner Lock** active in the chat screen top bar, only the `VerifiedOwner` can trigger personal actions or full assistant conversations; unknown speakers receive a spoken lock refusal.
- **In the Port `8000` Simulator**:
  1. Click **Enroll Voiceprint** to test end-to-end encrypted enrollment against `/api/v1/voice-identity/enroll/*`.
  2. Switch between **Verified Owner** and **Test Stranger** while **`Only Phone Owner Can Talk`** is checked — in Stranger mode, all commands return `OWNER_VOICE_LOCKED` and SWARA speaks aloud: *"Voice locked. Only the verified phone owner can talk with SWARA AI."*

### 3. Spoken Command Examples (All 6 Languages & Code-Switching)

| Feature | Example Command | What SWARA Does |
|---------|----------------|-----------------|
| **Kanglish Reminder** | `"Naale 10 AM ge electricity bill pay maadoke remind maadu"` | Schedules `"electricity bill pay"` for tomorrow at `10:00 AM IST` and confirms aloud |
| **List Reminders** | `"What are my reminders?"` | Reads back upcoming uncompleted reminders |
| **Follow-Up Reschedule** | `"Change that reminder to 11 AM"` | Updates the active reminder to `11:00 AM` and reschedules local alarm |
| **Kannada Reminder** | `"ನಾಳೆ ಬೆಳಿಗ್ಗೆ 7 ಗಂಟೆಗೆ ನನಗೆ ನೆನಪಿಸು."` | Creates `7:00 AM` reminder and responds in Kannada (`kn-IN`) |
| **Hindi Reminder / Note** | `"मुझे कल सुबह सात बजे याद दिलाना।"` / `"कल की मीटिंग के बारे में नोट सेव करो"` | Schedules reminder or saves note and confirms in Hindi (`hi-IN`) |
| **Notes** | `"Create a note: project meeting at 5 PM."` / `"Search notes for meeting"` | Saves & searches synced notes (Room + PostgreSQL/SQLite) |
| **Tasks** | `"Add task buy groceries"` / `"आज के मेरे काम बताओ।"` / `"Complete groceries task"` | Creates, lists, and marks daily tasks complete |
| **Translation** | `"Translate 'Good morning' into Tamil."` | Outputs & speaks `"காலை வணக்கம் (Kaalai vanakkam)"` via offline phrasebook (or Gemini for arbitrary sentences when configured) |
| **Privacy Secret Guard** | `"Remember my ATM PIN is 4321"` | Refuses to store sensitive secrets (OTP, PIN, password, CVV) in memory |
| **Open Q&A** | `"Explain artificial intelligence in simple Kannada."` | Answered via `GeminiProvider` when `GEMINI_API_KEY` is set; reports `"GEMINI_API_KEY is not set"` cleanly in demo mode |

---

## Running Automated Tests

### Backend Tests (`pytest`)
```powershell
cd backend
$env:SWARA_MODE = "demo"
$env:DATABASE_URL = "sqlite+aiosqlite:///./test_run.db"
$env:REDIS_URL = "redis://localhost:6379/0"
.\venv\Scripts\python.exe -m pytest tests\ -v -rs --tb=short
Remove-Item -Force test_run.db -ErrorAction SilentlyContinue
```

### Android Unit Tests (`Gradle`)
Requires JDK 17 + Android SDK:
```powershell
cd android
.\gradlew.bat testDebugUnitTest --no-daemon
```

---

## Capabilities & Intentional Guardrails

| Area | Status | Notes |
|------|--------|-------|
| Multilingual Intent Engine (`en`, `hi`, `kn`, `ta`, `te`, `ml`) | Working | Deterministic CPU execution for reminders, follow-up rescheduling, notes, tasks, offline phrasebook translation, memory, time/date, calculator |
| Open-Ended AI Chat & Vision | Optional (`GEMINI_API_KEY`) | Cleanly reports missing key in `demo` mode (`chat`) or returns HTTP `503` (`vision/analyze`) |
| Android Notifications & Offline Sync | Implemented | `AlarmManager` + `WorkManager` fallback + `ReminderBootReceiver` + Room v7 database |
| Voice STT & TTS | Implemented | Android `SpeechRecognizer` + `TextToSpeech` (depends on device Google Speech regional voice packs) |
| Voice Identity & Biometric Security | Hybrid | Server embeddings encrypted with per-user Fernet; `owner_only_lock` gates speaker access; local on-device anti-spoofing reports `UNAVAILABLE` pending TFLite model integration |
| Payments / UPI Execution | Guarded (`501`) | Confirmation + step-up checks only; live transfers remain blocked until licensed payment gateway integration |
