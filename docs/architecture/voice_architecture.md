# Voice Architecture

Swara AI is built as a **voice-first** application, meaning voice is the primary modality for interaction, designed for ultra-low latency and hands-free usage.

## 1. Wake Word Detection

To ensure privacy, Swara listens for its wake phrase completely offline. 
- The Android application runs a persistent `WakeWordService` (a Foreground Service) utilizing a specialized `.tflite` (TensorFlow Lite) model.
- Continuous audio is streamed through the TFLite model. Audio data is discarded immediately unless the trigger phrase is detected.

## 2. Audio Pipeline & Microphone Exclusivity

Microphone access on Android is strictly managed via the `AudioSessionCoordinator` to prevent collisions:
1. **Wake Word Mode**: Mic owned by TFLite WakeWordService.
2. *Trigger Detected* -> WakeWordService pauses and releases the mic.
3. **Verification Mode**: Mic captures a 3-second PCM array to verify the speaker's identity. Released.
4. **Recognition Mode**: Mic owned by `SpeechRecognizer` to capture the actual user query. Released.
5. **Synthesis Mode**: Android `TextToSpeech` begins speaking the AI's response.
6. *Response Finished* -> Mic returned to WakeWordService.

## 3. Streaming Response Pipeline

To achieve near-human conversational latency, Swara utilizes an end-to-end streaming architecture:

1. As the backend LLM generates text tokens (e.g., "Hello,", " how", " can", " I", " help?"), they are immediately fired over the WebSocket to Android.
2. The Android `ChatViewModel` buffers these tokens.
3. Once a natural pause boundary (like a period, question mark, or comma) is detected in the stream buffer, that specific phrase chunk is flushed directly into the Android `TextToSpeech` (TTS) queue.
4. This means Swara begins speaking the first half of a sentence while the backend AI is still generating the second half.

## 4. Barge-In Support

If a user interrupts Swara while it is speaking, the `AudioSessionCoordinator` immediately:
1. Flushes the TTS audio queue, abruptly stopping speech.
2. Sends a Cancellation frame over the WebSocket to the backend, terminating the LLM generation to save compute costs.
3. Rapidly transitions the mic back to the `SpeechRecognizer` to capture the user's interruption.
