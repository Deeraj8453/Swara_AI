# Backend Architecture (FastAPI)

Swara AI's backend is a high-performance Python microservice built on **FastAPI**, designed to orchestrate complex AI interactions, manage persistent vector memory, and handle real-time audio/text streams via WebSockets.

## 1. Core Stack

- **Framework**: FastAPI (Async ASGI)
- **Language**: Python 3.11+
- **Database**: PostgreSQL with async SQLAlchemy
- **Caching & Pub/Sub**: Redis
- **Vector Search**: FAISS (Facebook AI Similarity Search)

## 2. Directory Structure

The backend source code (`backend/src/`) is logically partitioned:

- `api/`: Contains all FastAPI REST and WebSocket endpoint routers (`routes.py`, `endpoints/`).
- `ai/`: The core intelligence layer. Contains the `AIRouter`, `MemoryManager`, `PromptManager`, and integration with LLM providers (Gemini, Claude, OpenAI).
- `models/`: SQLAlchemy declarative base models (`User`, `Conversation`, `Device`, `Memory`).
- `schemas/`: Pydantic models used for strict request/response validation and serialization.
- `core/`: Application configuration, JWT security utilities, middleware, and Redis clients.
- `services/`: Complex business logic that spans multiple domains (e.g., summarizing past conversations).

## 3. The AI Router System

Swara does not rely on a single LLM. The `AIRouter` dynamically inspects incoming prompts and selects the most appropriate model:
- **Google Gemini Pro**: Used for highly complex or multimodal reasoning.
- **Anthropic Claude 3.5 Haiku**: Prioritized for low-latency, conversational queries.
- **OpenAI GPT-4o-mini**: Used as a fallback or for specific coding/tool-heavy queries.

## 4. WebSocket Streaming Layer

To provide a natural voice experience, Swara relies on ultra-low latency streaming:
1. The client opens a `wss://` connection to `/api/v1/chat/stream`.
2. The backend authenticates the WebSocket using JWTs.
3. When the `AIRouter` queries an LLM, it requests a streaming generator.
4. As tokens are yielded by the LLM, the backend immediately pushes them down the WebSocket, allowing the Android client to start Text-to-Speech synthesis before the AI has finished its thought.

## 5. Security & Isolation

- **Tenant Isolation**: Every API endpoint injects the authenticated `User` object. All SQLAlchemy queries are strictly scoped using `.where(Model.user_id == current_user.id)`.
- **JWT Blocklisting**: When a user logs out or revokes a device, their JWT `jti` is cached in Redis with a TTL matching the token's expiration, immediately blocking subsequent access.
