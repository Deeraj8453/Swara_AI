# Memory Architecture

Swara AI features a highly advanced local-first semantic memory system that allows the assistant to maintain long-term context across disparate sessions.

## 1. Types of Memory

Swara categorizes memory into three distinct types:
1. **Semantic**: Factual information (e.g., "User's mother's name is Sarah").
2. **Preference**: Subjective preferences (e.g., "User prefers dark mode", "User likes short answers").
3. **Task**: Ongoing objectives (e.g., "User is trying to finish learning Python").

## 2. FAISS Vector Database

To rapidly query memories, Swara uses **FAISS (Facebook AI Similarity Search)**. 

When a user speaks to Swara:
1. The backend asynchronously extracts "memory chunks" from the conversation using a specialized LLM extraction prompt.
2. These chunks are embedded into vectors using Google's or OpenAI's embedding models.
3. The vectors are stored in FAISS, while the metadata (confidence score, source, timestamps) is saved in PostgreSQL.

## 3. Contextual Retrieval (RAG)

During an active chat session, before Swara responds:
1. The user's query is embedded.
2. The `MemoryManager` searches FAISS for the top-K most similar memory chunks.
3. These memories are dynamically injected into Swara's system prompt (e.g., `[System Note: User previously mentioned they prefer concise answers]`).

## 4. Multi-Device Conflict Resolution

Because users can edit or delete memories across multiple devices concurrently, Swara implements **Optimistic Locking**:
- Every memory has a `version` integer.
- When an Android client attempts to update a memory (`PATCH /memories/{id}`), it sends the current `version`.
- If another device already updated that memory, the backend throws a `409 Conflict`, forcing the client to re-fetch the latest state before applying the change.

## 5. Usage Analytics

Memories have an `access_count` field. Every time a memory is injected into a conversation, this counter increments, allowing the system to prioritize frequently used context over stale, rarely accessed memories.
