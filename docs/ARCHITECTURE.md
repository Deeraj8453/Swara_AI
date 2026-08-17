# System Architecture - Swara AI

## 1. High-Level System Overview
Swara AI operates on a client-server model utilizing a reactive Android application and an asynchronous Python backend.

### 1.1 Android Client (Kotlin + Jetpack Compose)
- **Architecture Pattern**: Clean Architecture (Presentation, Domain, Data layers) + MVVM.
- **Dependency Injection**: Dagger Hilt.
- **Networking**: Retrofit (REST APIs) and OkHttp (WebSockets).
- **Local Storage**: Room Database (Conversations, Notes, offline cache) + EncryptedSharedPreferences (Tokens).
- **Media/Hardware**: Android `SpeechRecognizer` (STT), `TextToSpeech` (TTS), and `CameraX` (Vision).

### 1.2 Backend Server (Python 3.11 + FastAPI)
- **Web Framework**: FastAPI (Uvicorn + ASGI).
- **Database**: PostgreSQL with async SQLAlchemy for relational data (Users, Conversations, Notes).
- **Caching/PubSub**: Redis (Session management, JWT revocation, rate limiting).
- **Vector Database**: FAISS (User memory and RAG embeddings).
- **AI Integration**: Pluggable `LLMProvider` interface calling external APIs (OpenAI, Anthropic, Gemini).

## 2. Request Lifecycle (Voice Turn)
1. **Wake/Trigger**: User taps the microphone or triggers a continuous listening mode.
2. **STT (Client)**: Android `SpeechRecognizer` transcribes audio. Once a pause is detected, the final string is emitted.
3. **Transport**: Client sends the text payload over an established `wss://` WebSocket connection.
4. **Backend Ingestion**: FastAPI receives the message, appending it to the active conversation history.
5. **Memory Retrieval**: `MemoryManager` queries FAISS to inject relevant past context into the system prompt.
6. **LLM Routing**: `AIRouter` selects the optimal model based on the query complexity.
7. **Streaming Response**: The LLM provider streams tokens back to FastAPI, which immediately forwards them over the WebSocket.
8. **TTS (Client)**: Android `TextToSpeech` queues and synthesizes the incoming stream chunks into audio.
9. **Barge-in**: If the user speaks during step 8, the client flushes the TTS queue and immediately sends a cancellation signal over the WebSocket.
