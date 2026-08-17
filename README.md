# SWARA AI - Enterprise AI Agent

**"One Voice. Unlimited Intelligence."**

Swara AI is an advanced Android AI Voice Companion designed to combine the strengths of various leading AI conversational agents into a single, cohesive, privacy-first, and highly capable platform.

## Architecture Overview

Swara AI uses Clean Architecture, dividing the system into distinct layers:
- **Presentation:** Jetpack Compose (Android) / FastAPI Routers (Backend)
- **Domain:** Agent Orchestrator, AI Router, Security & Performance Managers
- **Data:** Local Storage (Room v4) & Cache, Remote Repositories
- **External Services:** Multiple LLM providers (Gemini, Claude, OpenAI, Ollama), Text-to-Speech

### Components
- **Backend:** Python, FastAPI, PostgreSQL
- **Android Client:** Kotlin, Jetpack Compose, MVVM, Hilt, Coroutines/Flow, Room Database

## Phases Completed (1 - 52)
The project has successfully reached **Production Readiness (Phase 52)**, implementing:

- ✅ **Core System:** Wake Word Detection (TFLite), Streaming WebSocket Chat, Semantic Memory.
- ✅ **Tools & Agents:** Device tools (Alarms, Timers), Internet tools (Wiki, Weather), Native tools (Clipboard, Share).
- ✅ **AI & Optimization:** Multi-provider Router, Prompt Optimizer, Response Ranker, LRU/Room Response Cache.
- ✅ **Assistants:** Learning Assistant (Interview/Quiz/Study), Health & Fitness, Travel Assistant, Smart Home integration.
- ✅ **Security:** Biometric Authentication, AES-256 Keystore, Certificate Pinning, Play Integrity.
- ✅ **Performance:** Battery Optimizer, Memory Monitor, Edge-to-Edge Material You UI, Floating Widget Service.
- ✅ **Release:** GitHub Actions CI/CD for Lint, Tests, and Play Store AAB publishing.

## Getting Started

1. Set up your API keys in `android/local.properties`:
```properties
GEMINI_API_KEY=your_key
OPENAI_API_KEY=your_key
ANTHROPIC_API_KEY=your_key
WEATHER_API_KEY=your_key
```
2. Open the `android/` directory in Android Studio.
3. Sync Gradle and run the `:app` module on a device running Android 8.0+.
