# Swara AI — Intelligent Voice & AI Agent Platform

> **"One Voice. Unlimited Intelligence."**

Swara AI is an enterprise-grade, privacy-first AI Voice and Chat Companion built with **Kotlin Multiplatform (KMP)**, **Compose Multiplatform (CMP)**, and a **FastAPI** AI backend. It seamlessly integrates real-time voice interaction, multi-provider LLM orchestration, secure tool execution, and local-first semantic memory.

---

## 🌟 Key Capabilities

- **🎙️ Real-Time Voice & Wake Word:** Offline wake word detection with TFLite, low-latency streaming speech synthesis, and edge-to-edge voice UI.
- **🧠 Multi-Provider AI Routing:** Dynamic model routing across Google Gemini, Anthropic Claude, OpenAI GPT, and local Ollama instances based on latency, complexity, and token budget.
- **⚡ Compose Multiplatform UI:** Unified, reactive chat and assistant experience powered by Compose Multiplatform across supported clients.
- **🛠️ Extensible Tool Calling:** Safe execution of device tools (alarms, calendar, contacts, clipboard) and cloud integrations (Google Workspace, Spotify, Knowledge Vault).
- **🔒 Enterprise Security & Safety:** Multi-layered prompt injection detection, biometric authorization for high-risk actions, hardware Keystore encryption, and audit logging.
- **💾 Local-First Semantic Memory:** Context-aware episodic and long-term memory retrieval using vector embeddings and structured storage.
- **📈 Observability & Reliability:** Comprehensive metrics logging, latency monitoring, and resilient offline-first caching.

---

## 🏗️ Architecture

```
Swara_AI/
├── android/                   # Multiplatform Client Root
│   ├── app/                   # Android Application Shell & Background Services
│   │   └── src/main/java/com/swara/ai/
│   │       ├── di/            # Koin Dependency Injection Modules
│   │       └── service/       # Accessibility, Wake Word, and Floating Widget Services
│   └── shared/                # Kotlin Multiplatform Shared Core & UI
│       └── src/
│           ├── commonMain/    # Multiplatform Domain, CMP UI, Presentation & Tool Interfaces
│           └── androidMain/   # Android-specific Implementations & Platform Bridges
├── backend/                   # Python FastAPI Service
│   ├── app/                   # API Routers, AI Orchestrator, FAISS Vector Memory
│   └── tests/                 # Backend Test Suite
└── docs/                      # Technical Documentation & Architecture Specs
```

### Tech Stack

- **Client:** Kotlin Multiplatform, Compose Multiplatform, Koin DI, KotlinX Coroutines & Flow, Ktor Client, Room Database.
- **Backend:** Python 3.11+, FastAPI, PostgreSQL, Redis, FAISS, LangChain / LiteLLM abstractions.
- **AI Models:** Gemini 1.5 Pro/Flash, Claude 3.5 Sonnet / Haiku, GPT-4o / GPT-4o-mini, Local Ollama.

---

## 🚀 Getting Started

### 1. Backend Setup

```bash
cd backend
python -m venv venv
source venv/bin/activate  # On Windows: venv\Scripts\activate
pip install -r requirements.txt
uvicorn app.main:app --reload --port 8000
```

### 2. Client Setup

1. Configure your API keys and endpoints in `android/local.properties`:
   ```properties
   GEMINI_API_KEY=your_gemini_key
   OPENAI_API_KEY=your_openai_key
   ANTHROPIC_API_KEY=your_anthropic_key
   SWARA_BACKEND_URL=http://10.0.2.2:8000
   ```
2. Open the `android/` directory in Android Studio (Jellyfish / Koala or newer).
3. Build and run the `:app` module on an Android device or emulator (API 26+).

```bash
cd android
./gradlew :app:assembleDebug
```

---

## 📚 Documentation

Detailed specifications and architecture references are available in the [`docs/`](file:///docs/) directory:
- [AI Architecture](file:///docs/AI_ARCHITECTURE.md) — Multi-model routing and memory retrieval design
- [System Architecture](file:///docs/ARCHITECTURE.md) — High-level platform architecture and data flow
- [Tech Decisions](file:///docs/TECH_DECISIONS.md) — Rationale behind architectural and framework choices
- [Risk Analysis](file:///docs/RISK_ANALYSIS.md) — Threat model and security mitigations

---

## 📄 License

Proprietary & Confidential. Copyright © Swara AI. All rights reserved.
