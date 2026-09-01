# Security Architecture

Swara AI handles deeply personal data, requiring a zero-trust, multi-tiered security model bridging the physical device layer to the cloud backend.

## 1. Authentication (JWT)

- **Access & Refresh Tokens**: Swara uses standard OAuth2/JWT flows. Access tokens are short-lived.
- **Secure Storage**: Android stores JWTs inside `EncryptedSharedPreferences`, utilizing the Android Keystore system so keys are bound to the physical hardware.
- **Immediate Revocation**: Upon logout or remote device revocation, the specific JWT's unique ID (`jti`) is inserted into a Redis blocklist. FastAPI middleware checks this blocklist on every request, ensuring instant cutoff.

## 2. Multi-User Isolation

The backend is built as a multi-tenant microservice. 
- Every database query in SQLAlchemy requires an explicit `.where(Model.user_id == current_user.id)`.
- It is architecturally impossible for User A to retrieve User B's memories or revoke User B's devices, enforced by the `get_current_user` FastAPI dependency.

## 3. Owner Voice Identity State Machine

Because Swara is voice-first, anyone walking into a room could trigger the wake word. Swara relies on an 11-state `OwnerIdentityState` machine.

When the Wake Word fires, Swara attempts to verify the speaker's acoustic fingerprint against the enrolled owner profile:
1. **VerifiedOwner**: High confidence. Full access to memories and tools.
2. **LowConfidence**: The voice is similar, but not definitive. Enters "Limited Mode".
3. **UnknownSpeaker**: Voice does not match. Enters "Public Mode" (Swara will only answer generic questions like "What is the capital of France?", and blocks all memory queries).

## 4. Biometric Step-Up Authorization

If the AI attempts to execute a high-risk tool (e.g., deleting a memory, sending an email), the `ToolAuthorizationLayer` intercepts the execution and runs it through a Risk Classifier.

If the action is classified as **SENSITIVE** or **CRITICAL**, and the user is not actively `VerifiedOwner`, Swara will halt the execution and trigger **Step-Up Authentication**.
- On Android, this triggers the `BiometricPrompt` (Fingerprint or Face ID).
- Only upon successful biometric validation will Swara allow the AI to complete the tool execution.
