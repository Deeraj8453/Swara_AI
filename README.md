<div align="center">

<img src="Logo.png" alt="SWARA AI Logo" width="128" />

# 🎙️ SWARA AI

### **"Your voice is the command."**
**A Multilingual, Voice-First Personal AI Assistant with Owner-Only Voice Lock**

[![Android CI](https://github.com/Deeraj8453/Swara_AI/actions/workflows/android.yml/badge.svg)](https://github.com/Deeraj8453/Swara_AI/actions/workflows/android.yml)
[![Backend CI](https://github.com/Deeraj8453/Swara_AI/actions/workflows/backend.yml/badge.svg)](https://github.com/Deeraj8453/Swara_AI/actions/workflows/backend.yml)
[![Kotlin Multiplatform](https://img.shields.io/badge/Kotlin-2.0.0%20Multiplatform-7F52FF?logo=kotlin&logoColor=white)](#tech-stack)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack-Compose%20M3-4285F4?logo=jetpackcompose&logoColor=white)](#tech-stack)
[![FastAPI](https://img.shields.io/badge/FastAPI-Python%203.11+-009688?logo=fastapi&logoColor=white)](#tech-stack)
[![Languages](https://img.shields.io/badge/Languages-EN%20%7C%20KN%20%7C%20HI%20%7C%20TA%20%7C%20TE%20%7C%20ML-FF6F00)](#spoken-command-examples)

[Overview](#overview) • [Key Features](#key-features) • [Architecture](#architecture) • [Quick Start](#how-to-run-the-code-in-detail) • [Android Setup](#option-3-build-download-and-run-the-native-android-app) • [Demo Script](#interactive-demo-walkthrough) • [API & Tests](#running-automated-tests)

</div>

---

## Overview

**SWARA AI** is a voice-first, privacy-focused personal AI assistant built with a **Kotlin Multiplatform + Jetpack Compose** Android client and a **Python / FastAPI** backend. It brings conversational AI into a **hands-free Siri/Alexa-style voice loop** designed specifically for speakers across India — supporting **6 languages** and everyday **code-switching** (such as **Kanglish**, **Hinglish**, and **Tanglish**).

Unlike generic voice chatbots that expose personal reminders or notes to anyone holding the device, SWARA AI enforces an **Owner-Only Voice Lock** backed by an 11-state identity state machine, user-scoped Fernet voiceprint encryption, and biometric/PIN step-up confirmation for sensitive actions.

> [!TIP]
> **Zero-Key Instant Evaluation:** In `SWARA_MODE=demo` (default), the backend + built-in Web Voice Simulator run **without Docker, PostgreSQL, Redis, or external API keys**. Add a free `GEMINI_API_KEY` whenever you want open-ended LLM Q&A and vision analysis.

---

## Key Features

| Capability | What It Does | Implementation Highlights |
|---|---|---|
| 🎤 **Hands-Free Voice Loop (`SiriVoiceOrb`)** | Tap the glowing Voice Orb (or say `"Hey Swara"`), speak naturally, hear spoken TTS replies, interrupt anytime (`"Stop"`), and auto-resume listening. | `AndroidVoiceEngine`, `SpeechRecognizer`, `TextToSpeech`, WebSocket `/api/v1/chat/ws/stream` |
| 🌏 **6 Languages + Code-Switching** | Understands and responds in **English (`en-US`)**, **Kannada (`kn-IN`)**, **Hindi (`hi-IN`)**, **Tamil (`ta-IN`)**, **Telugu (`te-IN`)**, and **Malayalam (`ml-IN`)**, including mixed scripts like Kanglish. | `LanguageDetector`, multilingual IST datetime parser, `IntentEngine` |
| 🔒 **Owner-Only Voice Lock & Biometrics** | Blocks unknown speakers (`OWNER_VOICE_LOCKED`) from private data; routes low-confidence or sensitive actions through Android `BiometricPrompt` step-up. | `OwnerIdentityState` (11 states), `IdentityPolicyEngine`, per-user Fernet encrypted embeddings |
| 📝 **Offline-First Productivity Sync** | Voice-driven reminders (with follow-up rescheduling like *"Change that to 11 AM"*), notes, and to-dos synced between Android and backend. | Room DB v8 (`SwaraDatabase`), `AlarmManager` + `WorkManager`, `ReminderBootReceiver` |
| 🧠 **Privacy-Guarded Memory & FAISS** | Stores user-approved preferences per user in isolated FAISS vector storage while automatically blocking secrets (OTPs, PINs, passwords, card numbers). | `MemoryManager`, `memory_extractor.py`, per-user JWT isolation |
| 🤖 **Hybrid AI + Deterministic Tools** | Core reminders, notes, tasks, offline phrasebook translation, calculator, unit converter, weather & PDF extraction execute locally on CPU; open Q&A and image analysis route to Google Gemini. | `AIRouter`, `GeminiProvider`, `/api/v1/vision/analyze` & `/pdf` |
| 🖥️ **Built-In Mobile Voice Simulator** | Serve a browser-based Android Voice Orb console at `http://localhost:8000` directly from FastAPI for instant projector/laptop demos without an emulator. | Static SPA at `GET /` (`backend/src/static/index.html`) |

---

## Architecture

```mermaid
flowchart LR
    subgraph Android["Android KMP App (android/)"]
        UI["Compose UI<br/>SiriVoiceOrb · Home · Productivity · VoiceIdentity"]
        Voice["VoiceEngine<br/>SpeechRecognizer · TextToSpeech · WakeWord"]
        Sec["Security & Policy<br/>IdentityPolicyEngine · BiometricPrompt"]
        Local["Local Storage<br/>Room DB v8 · AlarmManager · WorkManager"]
        UI --> Voice
        UI --> Sec
        UI --> Local
    end

    subgraph WebSim["Web Simulator (GET /)"]
        Sim["Browser Voice Orb<br/>Owner / Stranger Toggle"]
    end

    subgraph Backend["FastAPI Backend (backend/)"]
        API["FastAPI REST + WS<br/>/api/v1/* & /ws/stream"]
        NLU["LanguageDetector<br/>+ IntentEngine (6 Langs)"]
        Router["AIRouter<br/>Local Tools ⇄ GeminiProvider"]
        Auth["JWT Auth + Step-Up<br/>+ Fernet VoiceIdentity"]
        DB[("PostgreSQL / SQLite<br/>+ FAISS Vector Store")]
        Cache[("Redis<br/>(Optional + Local Fallback)")]

        API --> Auth
        API --> NLU
        NLU --> Router
        API --> DB
        Auth --> Cache
    end

    UI <-->|"HTTP + WebSocket JSON"| API
    Sim <-->|"HTTP + WebSocket JSON"| API
```

### Repository Structure

```text
Swara_AI/
├── android/                          # Native Android + Kotlin Multiplatform project (open THIS folder in Android Studio)
│   ├── app/                          # Jetpack Compose screens (19 modules), Koin DI, Navigation, WakeWord & Alarm receivers
│   ├── shared/                       # KMP shared module (commonMain, androidMain, iosMain)
│   │   ├── core/                     # Platform dispatchers, network & app config
│   │   ├── domain/                   # VoiceEngine, IdentityPolicyEngine, OwnerIdentityState, Repository interfaces
│   │   ├── data/                     # Room v8 database (KSP), SettingsRepository, Retrofit + OkHttp WebSocket clients
│   │   └── presentation/             # Shared SiriVoiceOrb ChatScreen + ChatPresenter state machine
│   └── gradle/libs.versions.toml     # Centralized dependency & plugin catalog
├── backend/                          # Python 3.11+ FastAPI server + built-in Voice Orb Simulator
│   ├── alembic/                      # Async Alembic migrations (0001_initial_schema)
│   ├── src/
│   │   ├── ai/                       # LanguageDetector, IntentEngine, AIRouter, GeminiProvider, FAISS memory, tools/
│   │   ├── api/endpoints/            # auth, users, chat, conversations, productivity, memory, voice_identity, vision, devices, payments, health
│   │   ├── core/                     # Pydantic Settings, JWT/Fernet security, voice policy, Redis fallback client
│   │   ├── db/ & models/ & schemas/  # Async SQLAlchemy ORM models & Pydantic v2 schemas
│   │   ├── services/                 # VoiceIdentityService, StepUpAuth, User service, Summarizer
│   │   └── static/                   # Phone Voice Orb Simulator served at GET / (port 8000)
│   └── tests/                        # Automated Pytest suite (100+ tests)
├── docs/                             # Production verification guide (production_verification.md)
├── .github/workflows/                # Android CI (Gradle tests + Debug APK artifact) & Backend CI (Alembic + Pytest)
├── docker-compose.yml                # One-command PostgreSQL 16 + Redis 7 + FastAPI stack
├── .env.example                      # Master environment variable template
├── Logo.png                          # Application brand logo
└── walkthrough.md                    # Phase-by-phase engineering log & verification notes
```

---

## Tech Stack

- **Android Client (`android/`):** Kotlin `2.0.0` (KMP), Jetpack Compose (`BOM 2024.05.00`, Material 3), Koin `3.5.3`, Room `2.6.1` (KSP, schema v8), Coroutines & Flow `1.8.0`, Retrofit `2.11.0`, OkHttp `4.12.0` (REST + WebSocket + SSE), CameraX `1.3.3`, Google ML Kit (Text Recognition & Barcode), AndroidX `BiometricPrompt`, `WorkManager` `2.9.0`, TensorFlow Lite (`2.14.0`, optional wake-word runtime). Target SDK `34`, Min SDK `26`.
- **Backend Server (`backend/`):** Python `3.11+`, FastAPI `>=0.110.0`, Uvicorn `>=0.29.0`, SQLAlchemy 2 Async (`asyncpg` for PostgreSQL / `aiosqlite` for SQLite), Alembic `>=1.13.0`, Redis `>=5.0.0` (graceful in-memory fallback when absent), `google-generativeai`, `faiss-cpu`, `python-jose[cryptography]`, `passlib[bcrypt]`, `pypdf`, `langdetect`.

---

## How to Run the Code (In Detail)

### Prerequisites

| Option | Requirements | Notes |
|---|---|---|
| **Option 1 — Docker Compose** | Docker Desktop (running) | Starts PostgreSQL 16, Redis 7, and FastAPI backend in one command |
| **Option 2 — Local Python (No Docker)** | Python `3.11+` | Uses SQLite (`local_demo.db`) and automatic Redis fallback — fastest on Windows/Mac/Linux |
| **Option 3 — Native Android App** | JDK `17` + Android Studio / Android SDK `34` | Always open `Swara_AI/android/` directly (never the repo root) |

---

### Option 1: Docker Compose (Full Stack — PostgreSQL + Redis + FastAPI)

1. **Clone the repository and enter the project root:**
   ```bash
   git clone https://github.com/Deeraj8453/Swara_AI.git
   cd Swara_AI
   ```

2. **(Optional) Configure `.env` at the repository root:**
   The stack boots cleanly without `.env` in `demo` mode. To enable Gemini LLM responses or configure `production` mode:
   - **Windows (PowerShell):**
     ```powershell
     copy .env.example .env
     ```
   - **macOS / Linux:**
     ```bash
     cp .env.example .env
     ```
   Open `.env` and set `GEMINI_API_KEY=<your_aistudio_key>` (get a free key at [aistudio.google.com](https://aistudio.google.com)). For `SWARA_MODE=production`, also set a 64-char hex `SECRET_KEY`.

3. **Start Docker Desktop**, then build and start all 3 services (`postgres`, `redis`, `backend`):
   ```bash
   docker compose up --build -d
   ```

4. **Verify all services are healthy:**
   ```bash
   docker compose ps
   curl http://localhost:8000/api/v1/health
   ```
   Expected response:
   ```json
   {"status":"ok","message":"SWARA AI Backend is healthy","version":"0.3.0","mode":"demo","ai_provider_configured":false}
   ```
   *(Shows `"ai_provider_configured": true` once `GEMINI_API_KEY` is set.)*

5. **Open the live Voice Simulator:** Visit **`http://localhost:8000`** in Chrome or Microsoft Edge.

---

### Option 2: Run Backend Locally with Python + SQLite (No Docker Required)

> [!IMPORTANT]
> When running `uvicorn` from inside `backend/`, `pydantic-settings` reads `.env` from `backend\.env` (your current directory), **not** from the repository root. Also, the default `DATABASE_URL` in [config.py](backend/src/core/config.py) points to PostgreSQL on port `5432` — so make sure `DATABASE_URL` is set to SQLite as shown below.

#### Windows (PowerShell)

1. **Open PowerShell inside `backend/` and create/activate the virtual environment:**
   ```powershell
   cd "backend"
   python -m venv venv
   .\venv\Scripts\Activate.ps1
   pip install -r requirements.txt
   ```
   *(If PowerShell blocks script execution, run `Set-ExecutionPolicy -Scope CurrentUser RemoteSigned` once, or invoke `.\venv\Scripts\python.exe`, `.\venv\Scripts\alembic.exe`, and `.\venv\Scripts\uvicorn.exe` directly without activating.)*

2. **Create `backend\.env` (recommended so settings persist across restarts):**
   First generate a secret key:
   ```powershell
   .\venv\Scripts\python.exe -c "import secrets; print(secrets.token_hex(32))"
   ```
   Create `backend\.env` with:
   ```ini
   SWARA_MODE=demo
   ENVIRONMENT=development
   SECRET_KEY=<PASTE_64_CHAR_HEX_KEY_HERE>
   GEMINI_API_KEY=<OPTIONAL_YOUR_AIza_KEY_OR_LEAVE_BLANK>
   GEMINI_MODEL=gemini-1.5-flash
   DATABASE_URL=sqlite+aiosqlite:///./local_demo.db
   REDIS_URL=redis://localhost:6379/0
   CORS_ORIGINS=http://127.0.0.1:8000,http://localhost:8000,http://10.0.2.2:8000
   ```
   *(Or for a quick one-session launch without creating a file, set `$env:SWARA_MODE="demo"`, `$env:DATABASE_URL="sqlite+aiosqlite:///./local_demo.db"`, and `$env:GEMINI_API_KEY="..."` in PowerShell before step 3.)*

3. **Run database migrations:**
   ```powershell
   .\venv\Scripts\alembic.exe upgrade head
   ```

4. **Start the FastAPI server:**
   ```powershell
   .\venv\Scripts\uvicorn.exe src.main:app --host 0.0.0.0 --port 8000
   ```
   *(Using `--host 0.0.0.0` lets your local browser, Android Emulator, and a physical Android phone on Wi-Fi all reach port `8000`. Normal log output includes `Redis unavailable (ConnectionError). Running with local fallback.` when Redis is not installed.)*

5. **Verify health in a second PowerShell window:**
   ```powershell
   Invoke-RestMethod http://127.0.0.1:8000/api/v1/health
   ```
   Then open **`http://localhost:8000`** in Chrome or Edge!

#### macOS / Linux (Bash)

```bash
cd backend
python3 -m venv venv
source venv/bin/activate
pip install -r requirements.txt

cat > .env << 'EOF'
SWARA_MODE=demo
ENVIRONMENT=development
SECRET_KEY=$(python3 -c "import secrets; print(secrets.token_hex(32))")
GEMINI_API_KEY=
GEMINI_MODEL=gemini-1.5-flash
DATABASE_URL=sqlite+aiosqlite:///./local_demo.db
REDIS_URL=redis://localhost:6379/0
CORS_ORIGINS=http://127.0.0.1:8000,http://localhost:8000,http://10.0.2.2:8000
EOF

alembic upgrade head
uvicorn src.main:app --host 0.0.0.0 --port 8000 --reload
```
Verify:
```bash
curl http://127.0.0.1:8000/api/v1/health
```
Then open **`http://localhost:8000`** in Chrome or Edge.

---

### Option 3: Build, Download, and Run the Native Android App

#### Step A: Get the APK (Two Ways)
- **Fastest (Pre-built from GitHub Actions):** Go to the repo's **Actions** tab → open the latest passing **Android CI** run → download the **`swara-ai-debug-apk`** artifact and install `app-debug.apk` on your Android 8.0+ (`minSdk 26`) device or emulator.
- **Build from Source in Android Studio:**
  1. Open **Android Studio** → **File → Open** → select **`Swara_AI/android`** (never the repo root).
  2. Ensure Gradle uses **JDK 17** (**Settings → Build, Execution, Deployment → Build Tools → Gradle → Gradle JDK**).
  3. Let Gradle sync, then select a device/emulator and press **Run ▶**.
- **Build from CLI (Debug APK):**
  - Windows PowerShell:
    ```powershell
    cd android
    .\gradlew.bat testDebugUnitTest assembleDebug --no-daemon
    ```
  - macOS / Linux:
    ```bash
    cd android
    chmod +x gradlew
    ./gradlew testDebugUnitTest assembleDebug --no-daemon
    ```
  - Output APK path: `android/app/build/outputs/apk/debug/app-debug.apk`.

#### Step B: Connect the Android App to Your Running Backend
Make sure the backend is running first (Option 1 or Option 2), then pick your connection method:

| Device Type | URL to Enter in App | Notes |
|---|---|---|
| **Android Emulator** | `http://10.0.2.2:8000` *(default)* | Works automatically — `10.0.2.2` maps to host `127.0.0.1:8000`. |
| **Physical Phone (USB Cable — Recommended)** | `http://127.0.0.1:8000` | Enable USB Debugging on phone, run `adb reverse tcp:8000 tcp:8000`, and set this URL in the app. Bypasses campus/public Wi-Fi isolation. |
| **Physical Phone (Same Wi-Fi)** | `http://<YOUR_PC_LAN_IP>:8000` | Find IP via `ipconfig` (Windows) / `ifconfig` (Mac/Linux). Ensure `--host 0.0.0.0` is running and Windows Firewall permits TCP port `8000` on Private networks. |

> [!NOTE]
> Debug builds (`assembleDebug`) allow HTTP traffic on LAN IPs via [debug network_security_config.xml](android/app/src/debug/res/xml/network_security_config.xml), while release builds enforce strict HTTPS via [main network_security_config.xml](android/app/src/main/res/xml/network_security_config.xml).

1. Launch **SWARA AI** → complete Onboarding.
2. On the **Login** screen, tap the top status chip (`Checking ...` or `Offline • Tap to change URL`) to enter your Server Base URL → tap **Save & Test** until it says **`Connected`**.
3. Tap **New to SWARA AI? Create an Account** to register your user on the backend.
4. Once logged in, you can also check Gemini & server status anytime under **Settings → Backend Connection → Test Ping**.
5. **Recommended Phone Settings:** Grant **Microphone**, **Notifications**, **Exact Alarms**, and **Camera** permissions when prompted, and install Indian regional voice packs (**Android Settings → System → Languages & input → Text-to-speech output → Google Speech Services**) for Kannada/Hindi/Tamil/Telugu/Malayalam speech output.

---

## Environment Configuration Reference

See [`.env.example`](.env.example) for the complete template. Key variables:

| Variable | Default | Description |
|---|---|---|
| `SWARA_MODE` | `demo` | `demo` (ephemeral `SECRET_KEY` fallback, allows `/api/v1/auth/demo-session`, works without `GEMINI_API_KEY`) or `production` (strict validation for real `SECRET_KEY` ≥ 32 chars & valid `GEMINI_API_KEY`) |
| `SECRET_KEY` | `""` (generated in `demo`) | JWT & crypto secret. Required `>= 32` non-placeholder chars in `production`; recommended in `demo` so logins persist across restarts |
| `GEMINI_API_KEY` | `""` | Google Gemini API key for open-ended Q&A, image vision analysis, and free-form translation |
| `GEMINI_MODEL` | `gemini-1.5-flash` | Gemini model ID used by `GeminiProvider` |
| `DATABASE_URL` | `postgresql+asyncpg://...` | PostgreSQL async URL for Docker/prod, or `sqlite+aiosqlite:///./local_demo.db` for local Python runs |
| `REDIS_URL` | `redis://localhost:6379/0` | Redis URL for token blocklist, rate limiting & enrollment sessions (cleanly falls back in local dev) |
| `CORS_ORIGINS` | `http://localhost,...` | Comma-separated allowed browser origins (include `http://localhost:8000,http://127.0.0.1:8000` for web simulator) |
| `VOICE_VERIFICATION_THRESHOLD_HIGH` / `LOW` | `0.75` / `0.50` | Speaker verification similarity thresholds controlling `VerifiedOwner` vs `LowConfidence` vs `UnknownSpeaker` |

---

## Interactive Demo Walkthrough

You can run this complete showcase on **`http://localhost:8000`** (Chrome/Edge) or on the **Android App**:

1. **Multilingual Voice Commands (No Typing Needed):**
   - Click/tap the **Voice Orb 🎤** (or click the quick prompt chips on port `8000`) and test `"Naale 10 AM ge electricity bill pay maadoke remind maadu"`. Watch the reminder appear in the **Reminders** list with IST scheduling.
2. **Contextual Follow-Up Rescheduling:**
   - Say `"Change that reminder to 11 AM"` — SWARA updates the existing reminder instead of duplicating it.
3. **Owner-Only Voice Lock Security Demo:**
   - Click **Enroll Voiceprint** (or visit **Settings → Voice Identity & Security** in the Android app).
   - Enable **`Only Phone Owner Can Talk`** and toggle speaker simulation from **`Verified Owner`** to **`Test Stranger`**.
   - Speak or send a personal command — SWARA refuses with **`OWNER_VOICE_LOCKED`** and speaks the lock refusal aloud.
4. **Privacy Secret Guard:**
   - Say `"Remember my ATM PIN is 4321"` — SWARA explicitly refuses to save credentials, PINs, OTPs, or card numbers into vector/SQL memory.

### Spoken Command Examples

| Feature | Spoken / Typed Prompt | What SWARA Does |
|---|---|---|
| **Kanglish Reminder** | `"Naale 10 AM ge electricity bill pay maadoke remind maadu"` | Schedules `"electricity bill pay"` for tomorrow `10:00 AM IST` and confirms aloud |
| **List & Reschedule** | `"What are my reminders?"` → `"Change that reminder to 11 AM"` | Lists active reminders, then reschedules the active reminder to `11:00 AM` |
| **Kannada Reminder** | `"ನಾಳೆ ಬೆಳಿಗ್ಗೆ 7 ಗಂಟೆಗೆ ನನಗೆ ನೆನಪಿಸು."` | Creates `7:00 AM` reminder and responds in Kannada (`kn-IN`) |
| **Hindi Reminder / Note** | `"मुझे कल सुबह सात बजे याद दिलाना।"` / `"कल की मीटिंग के बारे में नोट सेव करो"` | Schedules reminder or saves note and confirms in Hindi (`hi-IN`) |
| **Notes & Tasks** | `"Create a note: project meeting at 5 PM."` / `"Add task buy groceries"` | Syncs notes & tasks across Room v8 and FastAPI DB |
| **Offline Translation** | `"Translate 'Good morning' into Tamil."` | Outputs & speaks `"காலை வணக்கம் (Kaalai vanakkam)"` |
| **Privacy Secret Guard** | `"Remember my ATM PIN is 4321"` | Blocks storing OTPs, PINs, passwords, or ID/card numbers |
| **Open AI Q&A** | `"Explain artificial intelligence in simple Kannada."` | Streams answer via `GeminiProvider` when `GEMINI_API_KEY` is configured |

---

## Backend API & Android Modules Overview

- **Backend API Routes (`/api/v1`):** `/health` & `/health/ready`, `/auth` (`login/access-token`, `refresh`, `logout`, `demo-session`), `/users`, `/conversations`, `/chat` (`POST /message` & `WS /ws/stream`), `/productivity` (`/notes`, `/todos`, `/reminders`), `/memories`, `/voice-identity` (`/enroll/*`, verification & deletion), `/step-up-auth`, `/devices`, `/vision` (`/analyze`, `/pdf`), `/meeting`, `/interview`, `/payments`, and `/admin`. Interactive OpenAPI docs are available at **`http://localhost:8000/docs`** when running.
- **Android Presentation Screens (`android/app/.../presentation/`):** `splash`, `onboarding`, `login`, `register`, `permissions`, `home`, `chat` (`SiriVoiceOrb`), `productivity` (`NotesScreen`, `TasksScreen`, `RemindersScreen`), `voiceidentity` (enrollment, verification test, settings), `memory`, `history`, `search`, `device`, `vision`, `profile`, and `settings` (`SettingsScreen`, `WakeWordSettingsScreen`).

---

## Running Automated Tests

### Backend Tests (`pytest`)

- **Windows (PowerShell):**
  ```powershell
  cd backend
  $env:SWARA_MODE = "demo"
  $env:DATABASE_URL = "sqlite+aiosqlite:///./test_run.db"
  $env:REDIS_URL = "redis://localhost:6379/0"
  .\venv\Scripts\python.exe -m pytest tests\ -v -rs --tb=short
  ```
- **macOS / Linux:**
  ```bash
  cd backend
  SWARA_MODE=demo DATABASE_URL="sqlite+aiosqlite:///./test_run.db" REDIS_URL="redis://localhost:6379/0" \
    pytest tests/ -v -rs --tb=short
  ```
*(Covers API auth & cross-user ownership isolation, WebSocket streaming, multilingual `IntentEngine`, owner voice-identity security, productivity CRUD, tools, and vision/PDF endpoints.)*

### Android Unit Tests (`Gradle`)

Requires **JDK 17** and **Android SDK**:

```powershell
cd android
.\gradlew.bat testDebugUnitTest --no-daemon
```
*(Or `./gradlew testDebugUnitTest --no-daemon` on macOS/Linux; also runs automatically on every push touching `android/**` via `.github/workflows/android.yml`.)*

---

## Troubleshooting

| Symptom | Cause | Fix |
|---|---|---|
| `Connection refused` to port `5432` when running `alembic` / `uvicorn` | Default `DATABASE_URL` expects PostgreSQL, or `.env` was placed at repo root instead of `backend\.env` | Place `.env` inside `backend\.env` with `DATABASE_URL=sqlite+aiosqlite:///./local_demo.db` (or set `$env:DATABASE_URL` in PowerShell). |
| Phone browser / Android app cannot reach `http://<PC_IP>:8000` | Started with `--host 127.0.0.1`, Windows Firewall blocking port `8000`, or public/college Wi-Fi AP isolation | Start uvicorn with `--host 0.0.0.0 --port 8000`, allow port `8000` in Windows Firewall (Private profile), **or** connect via USB and run `adb reverse tcp:8000 tcp:8000` with `http://127.0.0.1:8000`. |
| Phone screen is black when mirroring via `scrcpy` or recording | [MainActivity.kt](android/app/src/main/java/com/swara/ai/MainActivity.kt#L41-L45) enables `FLAG_SECURE` to protect voice/personal screens | Demo using `http://localhost:8000` or the Android Emulator for projector mirroring, or hold the physical device directly. |
| `"GEMINI_API_KEY is not set"` returned on open-ended Q&A | `SWARA_MODE=demo` is running without a key | Add `GEMINI_API_KEY=...` to `backend\.env` (or `$env:GEMINI_API_KEY="..."`) and restart `uvicorn`. |

---

## Current Capabilities & Intentional Guardrails

| Area | Status | Notes |
|---|---|---|
| Multilingual Intent Engine (`en`, `hi`, `kn`, `ta`, `te`, `ml`) | Working | Deterministic CPU execution for reminders, follow-up rescheduling, notes, tasks, offline phrasebook translation, memory, time/date, calculator |
| Open-Ended AI Chat & Vision | Optional (`GEMINI_API_KEY`) | Cleanly reports missing key in `demo` mode (`chat`) or returns HTTP `503` (`vision/analyze`) |
| Android Notifications & Offline Sync | Implemented | `AlarmManager` + `WorkManager` fallback + `ReminderBootReceiver` + Room v8 database |
| Voice STT & TTS | Implemented | Android `SpeechRecognizer` + `TextToSpeech` (depends on device Google Speech regional voice packs) |
| Voice Identity & Biometric Security | Hybrid | Server embeddings encrypted with per-user Fernet; `owner_only_lock` gates speaker access; local on-device anti-spoofing currently reports `Unavailable` pending TFLite model integration |
| Payments / UPI Execution | Guarded (`501`) | Confirmation + step-up checks only; live transfers remain blocked until licensed payment gateway integration |
