# Swara AI

Swara AI is a secure, voice-first personal AI assistant built to support natural conversation, multi-modal assistance, and proactive tool execution. It is engineered with a strict focus on privacy, multi-device synchronization, and contextual long-term memory. 

The platform utilizes a Kotlin Multiplatform (KMP) shared core with a Compose Multiplatform (CMP) UI for Android, backed by an asynchronous Python FastAPI microservice architecture.

---

## ✨ Key Capabilities

> **Note**: The features listed below reflect the *currently implemented and verified* functionality in the source code.

- 💬 **AI Conversations**: Dynamic model routing across Gemini, Anthropic, and OpenAI based on task complexity.
- 🎙️ **Voice Interaction**: Real-time speech-to-text (STT) and streaming text-to-speech (TTS) utilizing on-device engines.
- 🧠 **Memory System**: Local-first semantic memory backed by FAISS vector embeddings, allowing Swara to remember user preferences and past context.
- 🔐 **Secure Authentication**: Robust JWT-based authentication with Redis blocklisting, combined with biometric "Step-Up" authorization for sensitive tool execution.
- 📱 **Multi-Device Management**: Seamlessly use Swara across multiple devices with optimistic locking (version control) to prevent sync conflicts, and remote device revocation.
- ⚡ **Streaming Responses**: Ultra-low latency responses powered by WebSockets (`wss://`).
- 🛠️ **AI Tools**: Safe execution of device tools (e.g., calendar, calculator, vision processing) managed by a strict multi-tiered Tool Authorization Layer (Public, Personal, Sensitive, Critical).

---

## 🏗️ System Overview

```mermaid
flowchart TD
    User[User / Voice Input]
    Android[Swara Android Client<br>KMP/CMP]
    AuthLayer[Step-Up Auth<br>Biometrics]
    Backend[FastAPI Backend]
    Memory[FAISS Memory System]
    Database[(PostgreSQL)]
    Cache[(Redis)]
    AI[AI Provider Router<br>Gemini / Claude / OpenAI]

    User <-->|Speech / Touch| Android
    Android -.->|Requires| AuthLayer
    Android <-->|WebSocket / REST| Backend
    Backend <-->|Semantic Search| Memory
    Backend <-->|CRUD & Sync| Database
    Backend <-->|Session / Rate Limits| Cache
    Backend <-->|Streaming Tokens| AI
```

---

## 📚 Documentation

The documentation is organized by topic to help you navigate the system architecture, features, and deployment setup:

### Getting Started
- [Overview](file:///docs/getting_started/overview.md)
- [Installation](file:///docs/getting_started/installation.md)
- [Configuration](file:///docs/getting_started/configuration.md)

### Architecture
- [System Overview](file:///docs/architecture/system_overview.md)
- [Android Architecture](file:///docs/architecture/android_architecture.md)
- [Backend Architecture](file:///docs/architecture/backend_architecture.md)
- [AI Architecture](file:///docs/architecture/ai_architecture.md)
- [Memory Architecture](file:///docs/architecture/memory_architecture.md)
- [Voice Architecture](file:///docs/architecture/voice_architecture.md)
- [Security Architecture](file:///docs/architecture/security_architecture.md)
- [Multi-Device Architecture](file:///docs/architecture/multi_device_architecture.md)

### Features
- [Chat & Conversations](file:///docs/features/chat.md)
- [Voice Interaction](file:///docs/features/voice.md)
- [Memory System](file:///docs/features/memory.md)
- [Device Management](file:///docs/features/device_management.md)
- [AI Tools](file:///docs/features/tools.md)

### Guides
- [Backend Setup](file:///docs/guides/backend_setup.md)
- [Android Real-Device Testing](file:///docs/guides/android_real_device_testing.md)
- [Troubleshooting](file:///docs/guides/troubleshooting.md)

### Security
- [Authentication](file:///docs/security/authentication.md)
- [Authorization](file:///docs/security/authorization.md)
- [Voice Identity](file:///docs/security/voice_identity.md)
- [Threat Model](file:///docs/security/threat_model.md)
- [Privacy Policy](file:///docs/security/privacy.md)

---

## ⚠️ Known Limitations & Requirements

- **Android Compilation**: Requires JDK 17 and the `JAVA_HOME` environment variable to be set to successfully run `./gradlew assembleDebug`.
- **Backend Tests**: The `fastapi-limiter` package requires `redis>=5.0.0`, and there is currently a known import breaking change in v0.2.0 that may affect the test suite runner (`conftest.py`).
- **Voice Anti-Spoofing**: Currently stubbed (`Returns: Unavailable`) forcing biometric step-up for all sensitive actions until the TFLite anti-spoofing model is finalized.

---

## 📄 License
Proprietary & Confidential. Copyright © Swara AI. All rights reserved.
