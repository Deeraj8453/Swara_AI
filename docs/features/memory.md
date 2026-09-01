# Memory System

Swara AI is designed to learn about you over time, remembering facts, preferences, and ongoing tasks across conversations.

## How It Works

Instead of feeding entire conversation histories into an LLM (which is slow and expensive), Swara uses **Retrieval-Augmented Generation (RAG)**:

1. **Extraction**: During a conversation, a background process extracts meaningful facts (e.g., "The user is allergic to peanuts").
2. **Storage**: These facts are converted into embeddings (dense numerical vectors) and stored in a FAISS vector database.
3. **Retrieval**: When you ask a question like "What should I have for lunch?", Swara queries FAISS, retrieves the "allergic to peanuts" memory, and injects it into the AI's system prompt before answering.

## Managing Memories

Users have full transparency and control over their memory vault:
- **View**: See all extracted memories in the Android app.
- **Edit**: Correct misunderstandings. Changes sync across devices using optimistic locking to prevent conflicts.
- **Delete**: Soft-delete or permanently hard-delete memories you no longer want the AI to reference.

## Usage Analytics

Memories track how often they are used (`access_count`). High-use memories are prioritized by the AI, ensuring Swara adapts to your most critical context.
