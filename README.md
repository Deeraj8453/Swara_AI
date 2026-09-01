<div align="center">
  
# 🎙️ Swara AI
**The Private, Voice-First, Context-Aware Personal Assistant**

[![Kotlin Multiplatform](https://img.shields.io/badge/Kotlin-Multiplatform-7F52FF?logo=kotlin&logoColor=white)](#)
[![Compose Multiplatform](https://img.shields.io/badge/Compose-Multiplatform-4285F4?logo=jetpackcompose&logoColor=white)](#)
[![FastAPI](https://img.shields.io/badge/FastAPI-Backend-009688?logo=fastapi&logoColor=white)](#)
[![Security](https://img.shields.io/badge/Security-Biometric_Auth-e74c3c?logo=security&logoColor=white)](#)

> *"One Voice. Unlimited Intelligence. Absolute Privacy."*

</div>

---

## 🌟 What is Swara AI?

Most AI assistants either compromise your privacy by sending all your data to the cloud, or they suffer from "amnesia" and forget who you are between conversations. 

**Swara AI** is engineered to solve both problems. It is an enterprise-grade personal AI assistant that features **local-first semantic memory**, **biometric voice identity**, and an **11-state zero-trust security model**. 

Whether you're asking it to remember a preference, check your calendar, or send a secure email, Swara guarantees that it knows *exactly* who is speaking before executing high-risk actions.

---

## ✨ Core Pillars

### 🎙️ 1. Ultra-Low Latency Voice
Swara is completely hands-free. It uses an offline **TFLite Wake Word engine** that listens securely on your device. Once triggered, Swara uses **WebSocket streaming (`wss://`)** to stream responses back to you *token-by-token*. The Android Text-to-Speech engine begins speaking the first half of a sentence while the AI is still thinking of the second half, creating near-human conversational latency.

### 🧠 2. Persistent, Contextual Memory
Swara remembers. It uses a **FAISS Vector Database** to implement Retrieval-Augmented Generation (RAG). As you chat, Swara extracts facts, preferences, and tasks, embedding them into a local vault. When you ask a question weeks later, Swara instantly retrieves that specific context and injects it into its prompt, allowing for hyper-personalized assistance.

### 🔐 3. Zero-Trust Security & Step-Up Auth
Anyone can trigger an AI assistant in a room, but Swara verifies *who* triggered it. 
As you speak, a background model captures your acoustic footprint. If it recognizes your voice, it enters **Owner Mode**. If it doesn't, it enters **Public Mode** (locking down your personal data). For highly sensitive tools (like sending an email), Swara halts execution and triggers **Biometric Step-Up Authentication** (Face ID / Fingerprint) on your phone.

### 📱 4. Multi-Device Synchronization
Swara safely spans across your phone and tablet. It features **Optimistic Locking** to ensure that if you edit a memory on two devices simultaneously, your data is never corrupted. If you lose a device, you can instantly revoke its access remotely, triggering a self-destruct of the local encrypted storage.

---

## ⚙️ How It Works (The Lifecycle)

```mermaid
flowchart TD
    %% Styling
    classDef client fill:#7F52FF,stroke:#333,stroke-width:2px,color:#fff
    classDef backend fill:#009688,stroke:#333,stroke-width:2px,color:#fff
    classDef ai fill:#FF5722,stroke:#333,stroke-width:2px,color:#fff
    classDef security fill:#e74c3c,stroke:#333,stroke-width:2px,color:#fff

    User((🗣️ User Voice))
    
    subgraph Android Client [📱 Android KMP/CMP App]
        WakeWord[TFLite Wake Word]:::client
        Mic[Speech Recognizer]:::client
        Biometrics[Biometric Step-Up]:::security
        TTS[Streaming TTS]:::client
    end

    subgraph FastAPI Backend [☁️ Python Microservices]
        Router[WebSocket Router]:::backend
        Auth[JWT / Redis Auth]:::security
        MemorySys[(FAISS Vector Memory)]:::backend
        AIRouter[Dynamic AI Router]:::backend
    end

    subgraph LLM Providers [🧠 Cloud AI]
        Gemini[Google Gemini 1.5]:::ai
        Claude[Anthropic Claude]:::ai
    end

    %% Flow
    User -->|Triggers| WakeWord
    WakeWord -->|Verified| Mic
    Mic -->|Streams Text| Router
    Router -.->|Token Check| Auth
    Router -->|Extracts Needs| MemorySys
    Router -->|Sends Context| AIRouter
    AIRouter -->|Routes Query| Gemini
    AIRouter -->|Routes Query| Claude
    Gemini -->|Streams Tokens| Router
    Claude -->|Streams Tokens| Router
    Router -->|Streams to Phone| TTS
    TTS -->|Speaks| User
    
    %% Security Flow
    AIRouter -.->|Requests Sensitive Tool| Biometrics
    Biometrics -.->|Unlocks Execution| AIRouter
```

---

## 📚 Deep Dive Documentation

Swara's architecture is fully documented. Whether you want to spin up the backend or understand the vector memory structure, you can find it below:

### 🚀 Getting Started
* [Project Overview](file:///docs/getting_started/overview.md)
* [Installation Guide](file:///docs/getting_started/installation.md)
* [Configuration & Secrets](file:///docs/getting_started/configuration.md)

### 🏗️ Architecture Specs
* [System Overview](file:///docs/architecture/system_overview.md)
* [Android (KMP/CMP) Architecture](file:///docs/architecture/android_architecture.md)
* [FastAPI Backend Architecture](file:///docs/architecture/backend_architecture.md)
* [Memory Architecture (FAISS)](file:///docs/architecture/memory_architecture.md)
* [Voice & Latency Architecture](file:///docs/architecture/voice_architecture.md)
* [Zero-Trust Security Architecture](file:///docs/architecture/security_architecture.md)
* [Multi-Device Sync Architecture](file:///docs/architecture/multi_device_architecture.md)

### 🛡️ Security & Privacy
* [Authentication (JWT & Redis)](file:///docs/security/authentication.md)
* [Authorization & Tool Security](file:///docs/security/authorization.md)
* [Voice Identity State Machine](file:///docs/security/voice_identity.md)
* [Threat Model](file:///docs/security/threat_model.md)
* [Privacy Policy](file:///docs/security/privacy.md)

### 📘 Developer Guides
* [Android Real-Device Testing](file:///docs/guides/android_real_device_testing.md)
* [Backend Database Migrations](file:///docs/guides/backend_setup.md)
* [Troubleshooting & Known Limitations](file:///docs/guides/troubleshooting.md)

---

## ⚠️ Known Limitations
- **Android Compilation**: Requires JDK 17 and the `JAVA_HOME` environment variable to be set.
- **Voice Anti-Spoofing**: Currently stubbed (`Returns: Unavailable`) forcing biometric step-up for all sensitive actions until the TFLite anti-spoofing model is finalized.

---
<div align="center">
  <i>Proprietary & Confidential. Copyright © Swara AI. All rights reserved.</i>
</div>
