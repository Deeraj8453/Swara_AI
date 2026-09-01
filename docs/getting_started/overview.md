# Overview

**Swara AI** is an advanced, voice-first personal AI assistant built for privacy, security, and context-aware interactions.

## The Problem Swara AI Solves

Modern AI assistants suffer from three major issues:
1. **Lack of True Personalization:** Standard LLMs forget who you are after a few interactions. They lack persistent, long-term memory.
2. **Security & Privacy Risks:** Granting an AI access to personal tools (like your email or calendar) is dangerous if the AI cannot verify *who* is speaking to it.
3. **Latency & Platform Fragmentation:** Voice interactions feel robotic if latency is high, and experiences differ wildly between Android and iOS.

## How Swara Solves This

Swara AI introduces a unified architecture to solve these problems:

1. **Local-First Semantic Memory**: Swara uses a hybrid memory system. It extracts facts, preferences, and tasks from your conversations and stores them using FAISS vector embeddings. When you ask a question, Swara retrieves only the relevant memory chunks, ensuring highly personalized responses without exceeding token limits.
2. **Identity & Security Matrix**: Swara separates "Wake Word Detection" from "Speaker Verification". It features an 11-state Owner Identity State Machine. If Swara recognizes your voice with high confidence, you enter **Owner Mode** (full access). If confidence is low or it doesn't recognize you, it enters **Public Mode** (general questions only). For high-risk actions (e.g., deleting a memory or sending an email), Swara enforces **Biometric Step-Up Authentication** (requiring a fingerprint or Face ID).
3. **Kotlin Multiplatform (KMP)**: By utilizing KMP and Compose Multiplatform, Swara shares core business logic, domain models, and UI components across platforms, ensuring a consistent and rapid experience. 

## High-Level System Flow

1. **Activation**: The user triggers Swara via a wake word (processed locally on the device via TFLite).
2. **Capture & STT**: The Android `SpeechRecognizer` streams audio, converting it to text. Concurrently, a 3-second audio sample is captured to verify the speaker's identity.
3. **Backend Transport**: The transcribed text and identity state are sent securely over a WebSocket (`wss://`) to the FastAPI backend.
4. **Context Injection**: The backend queries the FAISS vector database to inject relevant semantic memories into the system prompt.
5. **AI Processing**: The `AIRouter` selects the best LLM provider (Gemini, Claude, or OpenAI) based on the task's complexity and streams the response back via the WebSocket.
6. **TTS**: The Android client receives the streaming tokens and immediately synthesizes them into speech using Android's `TextToSpeech` engine for ultra-low latency playback.

---
*Proceed to [Installation](installation.md) to set up the project.*
