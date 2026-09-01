# Voice Identity & Anti-Spoofing

Because Swara is a hands-free, voice-first assistant, it must be able to securely differentiate the device owner from a guest or malicious actor.

## 1. Owner Identity State Machine

Swara tracks the current acoustic identity using an 11-state machine. The most critical states are:

- `VerifiedOwner`: High confidence acoustic match. The AI enters **Owner Mode** and has access to personal context and memory.
- `LowConfidence`: Acoustic match is borderline. The AI enters **Limited Mode**. It will answer questions but requires Biometric Step-Up for *any* personal tool.
- `UnknownSpeaker`: Voice does not match the enrolled owner. The AI enters **Public Mode**. It refuses to access memory or personal tools, acting as a generic voice search engine.

## 2. Voice Enrollment

During onboarding, the user is prompted to read three specific phrases. Swara captures 16kHz PCM mono audio and generates a mathematical embedding (acoustic fingerprint) of the user's voice. This embedding is stored securely on the device.

## 3. Continuous Verification

1. When the Wake Word triggers, the next 3 seconds of audio are captured.
2. The audio is embedded using a local TFLite model.
3. The embedding is compared against the enrolled owner profile using Cosine Similarity.
4. The resulting confidence score dictates the `OwnerIdentityState`.

## 4. Anti-Spoofing (Liveness Detection)

> [!WARNING]
> **Implementation Note**: The `VoiceAntiSpoofingEngine` interface is designed, but the actual TFLite AASIST (Anti-Spoofing) model is currently stubbed out (it returns `Unavailable`). 
> 
> Because of this, the `IdentityPolicyEngine` is currently configured to *fail-secure*: until anti-spoofing is fully implemented, Swara will force Biometric Step-Up authentication for all `SENSITIVE` and `CRITICAL` actions, even if it is 100% confident it is the owner's voice.
