# Technical Decisions & ADRs - Swara AI

| Decision | Technology Chosen | Rationale |
|----------|-------------------|-----------|
| **Backend Framework** | FastAPI (Python) | High performance via ASGI, native support for WebSockets (crucial for streaming STT/TTS), and the Python ecosystem is unmatched for AI/LLM integrations (Langchain, OpenAI SDK, FAISS). |
| **Android UI** | Jetpack Compose | Modern declarative UI, significantly reduces boilerplate, excellent for building reactive streaming chat interfaces and state-driven animations (e.g., voice waveforms). |
| **Dependency Injection (Android)** | Dagger Hilt | Standard, robust, compile-time validation of dependency graphs. Crucial for scaling Clean Architecture. |
| **Local Database (Android)** | Room | First-party Android ORM, provides compile-time query verification and native Kotlin Coroutines/Flow support for reactive UI updates. |
| **Primary Database (Backend)** | PostgreSQL + async SQLAlchemy | Proven, reliable relational database for user accounts and conversation history. Async support ensures it doesn't block the FastAPI event loop during high concurrency. |
| **Vector Database (Memory)** | FAISS | Lightweight, runs in-process with Python, and doesn't require a separate expensive cloud service for the initial MVP. We can migrate to Pinecone/Milvus later. |
| **Caching & PubSub** | Redis | Extremely fast for session management, rate limiting, and pub/sub routing if we need to scale WebSocket workers horizontally across multiple FastAPI instances. |
| **Client-Server Transport** | WebSockets | HTTP REST is too slow for voice. WebSockets allow persistent, bidirectional streaming of partial text and audio chunks, enabling "barge-in" and sub-second latency. |
| **Device Integrations** | Native Android APIs (CameraX, AlarmManager) | We want a real assistant that acts on the device, not just an API wrapper. Native APIs allow Swara to set actual system alarms and use the camera efficiently without bridging through web views. |
