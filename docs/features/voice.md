# Voice Interaction

Voice is the primary way users interact with Swara.

## Hands-Free Wake Word

Swara utilizes a local TFLite model running in an Android Foreground Service. It listens for a specific trigger phrase completely offline, ensuring absolute privacy until the assistant is actively invoked.

## Speech-To-Text (STT)

When activated, Swara uses Android's native `SpeechRecognizer` to transcribe audio into text in real-time. Once a pause in speech is detected, the transcription is finalized and sent to the backend.

## Streaming Text-To-Speech (TTS)

Swara achieves near-human conversational latency by synthesizing speech while the AI is still "thinking":
1. Tokens are streamed from the backend.
2. The client buffers tokens until a sentence boundary (punctuation mark) is detected.
3. The chunk is sent to the Android `TextToSpeech` engine.

## Interruption (Barge-In)

If you speak while Swara is speaking, the app instantly flushes the TTS audio buffer and stops the backend LLM generation, saving compute resources and immediately transitioning back to listening mode.
