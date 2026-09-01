# Chat & Conversations

Swara AI provides a rich, contextual chat interface powered by Compose Multiplatform on the client and FastAPI WebSockets on the backend.

## Real-Time Streaming

Unlike traditional REST APIs that force users to wait for a full AI response, Swara uses Server-Sent Events over WebSockets. As the AI model (Gemini, Claude, or OpenAI) generates text token-by-token, those tokens are streamed instantly to the UI, creating a fluid, typing-like experience.

## AI Routing

Swara doesn't rely on a single model. The `AIRouter` inspects the user's prompt:
- Standard conversations are routed to faster, cheaper models (e.g., Claude 3.5 Haiku or GPT-4o-mini).
- Complex reasoning or multimodal requests are routed to heavy models (e.g., Gemini 1.5 Pro).

## Conversation History

Chat history is persisted in a local Room database for offline viewing and synced asynchronously to the PostgreSQL backend. The user can seamlessly resume a conversation across different devices.
