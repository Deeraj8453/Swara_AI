# AI Architecture - Swara AI

## 1. Overview
The AI Engine is the "brain" of Swara, residing in the FastAPI backend. It orchestrates context management, LLM model routing, tool usage, and response safety.

## 2. Core Components

### 2.1 AIRouter (Model Routing)
Swara will support multiple provider interfaces via a base `LLMProvider` class.
- **Fast / Simple Queries** (e.g., "What time is it?"): Routed to low-latency models (e.g., Gemini 1.5 Flash, Claude 3 Haiku, GPT-4o-mini).
- **Complex / Tool-Heavy Queries** (e.g., "Summarize this PDF and draft an email"): Routed to high-reasoning models (e.g., Gemini 1.5 Pro, Claude 3.5 Sonnet, GPT-4o).

### 2.2 MemoryManager & FAISS
- **Short-Term Memory**: The last `N` turns of conversation kept in PostgreSQL and fed directly into the prompt context window.
- **Long-Term Memory**: Key facts extracted periodically by a background LLM summarization task are embedded using an embedding model (e.g., text-embedding-3-small) and stored in FAISS.
- **Retrieval**: At inference time, the user's query is embedded, and the Top-K closest memory vectors are retrieved from FAISS and injected into the system prompt.

### 2.3 PromptManager
Manages versioned, templated system prompts.
- **Base Prompt**: Defines the persona (helpful, concise, voice-optimized).
- **Tool Templates**: Dynamically appends JSON schemas of available tools (Calculator, Alarms, Weather) depending on the active context.

### 2.4 Safety Layer
- **Input Guardrails**: Fast classification of inputs for hate speech or prohibited content before inference.
- **Output Guardrails**: Streaming regex/keyword filters to ensure the model does not hallucinate dangerous commands or output inappropriate content.

### 2.5 Tool Calling Contract
Tools inherit from a base `Tool` class requiring:
- `name`: Unique identifier.
- `schema()`: Returns the OpenAI/Anthropic/Gemini compatible JSON schema.
- `execute(kwargs)`: The Python implementation (e.g., hitting the OpenWeather API).
