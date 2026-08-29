# Swara AI — Phase 9 Walkthrough: Owner Voice Identity & Personal Assistant Security

## Overview

Phase 9 implements the complete integration between wake-word detection and speaker verification, establishing a formal owner identity state machine that protects the owner's private information. The system now distinguishes between "Was the activation phrase detected?" (Wake Word) and "Is this the authorized owner?" (Voice Identity).

---

## Core Implementation

### 1. Owner Identity State Machine (`OwnerIdentityState.kt`)

**New sealed interface** with 11 states:
- `Unenrolled` — Voice identity not set up
- `EnrollmentRequired` — Must enroll before hands-free
- `Enrolling` — Enrollment in progress
- `Verifying` — Capturing verification sample
- `VerifiedOwner` — High confidence, full access granted
- `LowConfidence` — Voice matches but below threshold, limited access
- `UnknownSpeaker` — Voice doesn't match, public mode only
- `StepUpRequired` — Sensitive action needs biometric auth
- `Authenticating` — Biometric prompt active
- `Denied` — Access explicitly denied
- `Error` — Verification error

**Session Management:**
- Verified sessions expire after 30 minutes of inactivity
- Low confidence sessions expire after 5 minutes
- Unknown speaker sessions expire after 2 minutes
- Sessions invalidated on device lock, logout, or identity change

### 2. Identity Policy Engine (`IdentityPolicyEngine`)

Central security decision point with policy matrix:

| Action Sensitivity | Unenrolled | VerifiedOwner | LowConfidence | UnknownSpeaker |
|-------------------|------------|---------------|---------------|----------------|
| **PUBLIC**        | ALLOW      | ALLOW         | ALLOW         | ALLOW_LIMITED  |
| **PERSONAL**      | DENY       | ALLOW         | REQUIRE_STEP_UP | DENY        |
| **SENSITIVE**     | DENY       | ALLOW*        | REQUIRE_STEP_UP | DENY        |
| **CRITICAL**      | DENY       | REQUIRE_STEP_UP | REQUIRE_STEP_UP | DENY       |

*SENSITIVE with VerifiedOwner: ALLOW if confidence ≥ 0.75, else REQUIRE_STEP_UP

### 3. Hands-Free Verification Flow

**WakeWordService → VoiceIdentityRepository → ChatPresenter**

1. Wake word detected in `WakeWordService.onWakeWordDetected()`
2. `VoiceIdentityRepository.captureAndVerifySpeaker()` called:
   - Requests microphone via `AudioSessionCoordinator`
   - Captures 3-second verification sample (16kHz PCM mono)
   - Runs local verification using cached embedding
   - Falls back to backend if no local embedding
   - Updates `OwnerIdentityState` machine
3. `ChatPresenter.onWakeWordTriggered()` receives identity state:
   - `VerifiedOwner` → Start normal conversation
   - `LowConfidence` → Start limited conversation
   - `UnknownSpeaker` → Start public mode only
   - `EnrollmentRequired` → Prompt to enroll

### 4. Privacy Mode vs Owner Mode

**Three interaction modes:**

- **PUBLIC MODE** (`UnknownSpeaker`, `Unenrolled`): Generic responses only (weather, calculations, public knowledge)
- **LIMITED MODE** (`LowConfidence`): Basic personal access, step-up required for sensitive actions
- **OWNER MODE** (`VerifiedOwner`): Full access to memories, conversations, tools, preferences

**Enforced at multiple layers:**
- `ChatPresenter.dispatchMessage()` classifies request sensitivity and checks `IdentityPolicyEngine`
- `StreamingChatRepository.streamMessage()` receives `includePersonalContext` flag
- Backend `/ws/stream` endpoint skips memory retrieval when `include_personal_context=false`
- Tool authorization layer validates every tool invocation

### 5. Step-Up Authentication (Android)

**BiometricPrompt integration:**
- `StepUpAuthManager` interface (commonMain) + `AndroidStepUpAuthManager` (androidMain)
- Uses `androidx.biometric.BiometricPrompt` for API 23+ compatibility
- Supports BIOMETRIC_STRONG + DEVICE_CREDENTIAL (PIN/pattern fallback)
- Backend session management via `/step-up-auth/challenge` and `/step-up-auth/verify`

**Flow:**
1. Sensitive action requested → `IdentityPolicyEngine` returns `RequireStepUp`
2. Android UI shows `StepUpAuthState.Authenticating`
3. `AndroidStepUpAuthManager.authenticate()` triggers BiometricPrompt
4. On success → Backend `/step-up-auth/verify` marks session verified
5. Tool/Action execution proceeds

### 6. Anti-Spoofing Abstraction

**`VoiceAntiSpoofingEngine` interface** (commonMain):
- States: `Passed`, `Suspicious`, `Unavailable`, `Analyzing`, `Error`
- `AndroidVoiceAntiSpoofingEngine` placeholder returns `Unavailable`
- When `Unavailable`, `STEP_UP_REQUIRED_FOR_SENSITIVE=true` forces step-up for sensitive actions
- Ready for production ECAPA-TDNN/AASIST integration

### 7. Audio Pipeline Integration

**Microphone ownership via `AudioSessionCoordinator`:**
```
WAKE_WORD (WakeWordService)
    ↓ release
VOICE_IDENTITY_CAPTURE (VoiceIdentityRepository.captureAndVerifySpeaker)
    ↓ release  
SPEECH_RECOGNITION (AndroidVoiceEngine → STT)
    ↓ release
TTS (AndroidVoiceEngine → TTS)
    ↓ release
WAKE_WORD (resumes)
```

**Cancellation handling at every stage:**
- Wake word pauses when VoiceEngine active
- Verification capture cancels if app backgrounded
- STT cancels if wake word re-detected during processing

### 8. Tool Authorization Layer

**`ToolAuthorizationLayer`** wraps every tool execution:
1. `RiskClassifier` classifies tool sensitivity (PUBLIC/PERSONAL/SENSITIVE/CRITICAL)
2. `IdentityPolicyEngine` checks current `OwnerIdentityState`
3. Returns `ToolAuthorizationDecision`: ALLOW, ALLOW_LIMITED, REQUIRE_STEP_UP, DENY
3. `ToolDispatcherImpl` enforces decision before execution

**Default tool classifications:**
- PUBLIC: web_search, calculator, weather, wikipedia
- PERSONAL: calendar_read, contacts_read, memory_read
- SENSITIVE: email_send, sms_send, call_make, calendar_write
- CRITICAL: memory_delete, delete_account, payment, voice_identity_manage

### 9. Conversation Memory Integration

**Backend `/ws/stream`:**
```python
include_personal_context = payload.get("include_personal_context", True)
if include_personal_context:
    top_memories = await mem_manager.search_memories(user_text, top_k=3)
    # Include in system prompt
else:
    memory_context = "Personal context disabled for this request."
```

**Android `ChatPresenter`:**
- Classifies request sensitivity from user text
- Calls `voiceIdentityRepository.checkActionAccess()`
- Passes `includePersonalContext` to `streamMessage()`

### 10. Voice Identity UI

**Enhanced `VoiceIdentitySettingsScreen`:**
- `OwnerIdentityStatusBadge` with confidence percentage
- `IdentityModeIndicator` showing PUBLIC/LIMITED/OWNER/STEP_UP_REQUIRED
- `VerificationConfidenceBar` with color-coded progress
- `StepUpAuthStatusCard` for active biometric sessions
- Privacy info card with anti-spoofing roadmap

**New `VoiceVerificationTestScreen`:**
- Record 3-second test sample
- Real-time audio visualizer
- Shows verification result with confidence bar
- Tests against enrolled profile locally first

**Updated `VoiceEnrollmentScreen`:**
- Uses `AudioRecord` (16kHz PCM mono) instead of MediaRecorder
- Matches backend audio format requirements
- Real-time RMS visualizer

### 11. Multi-User Isolation

**Backend enforcement:**
- All voice identity endpoints scoped to `current_user.id`
- `VoiceIdentityService` methods take authenticated `User` object
- Step-up sessions bound to user ID in Redis (`step_up:{session_id} = "{user_id}:{action}"`)
- Tests verify cross-user access blocked

**Android:**
- `VoiceIdentityRepositoryImpl` uses `AuthRepository.getAccessToken()` for all calls
- TokenStore securely stores per-user tokens

---

## Files Created

### Android (KMP Common)
- `android/shared/src/commonMain/kotlin/com/swara/ai/domain/voice/OwnerIdentityState.kt`
- `android/shared/src/commonMain/kotlin/com/swara/ai/domain/voice/VoiceAntiSpoofingEngine.kt`
- `android/shared/src/commonMain/kotlin/com/swara/ai/domain/auth/StepUpAuthManager.kt`
- `android/shared/src/commonMain/kotlin/com/swara/ai/domain/tools/ToolAuthorizationLayer.kt`

### Android (AndroidMain)
- `android/shared/src/androidMain/kotlin/com/swara/ai/domain/voice/AndroidVoiceAntiSpoofingEngine.kt`
- `android/shared/src/androidMain/kotlin/com/swara/ai/domain/auth/AndroidStepUpAuthManager.kt`
- `android/shared/src/androidMain/kotlin/com/swara/ai/data/remote/VoiceIdentityRepositoryImpl.kt` (updated)

### Android (App)
- `android/app/src/main/java/com/swara/ai/presentation/voiceidentity/VoiceIdentityViewModel.kt` (updated)
- `android/app/src/main/java/com/swara/ai/presentation/voiceidentity/VoiceIdentitySettingsScreen.kt` (updated)
- `android/app/src/main/java/com/swara/ai/presentation/voiceidentity/VoiceEnrollmentScreen.kt` (updated)
- `android/app/src/main/java/com/swara/ai/presentation/voiceidentity/VoiceVerificationTestScreen.kt` (new)
- `android/app/src/main/java/com/swara/ai/presentation/chat/ChatPresenter.kt` (updated)
- `android/app/src/main/java/com/swara/ai/di/KoinModules.kt` (updated)

### Backend
- `backend/src/api/endpoints/chat.py` (updated with `include_personal_context`)

### Tests
- `backend/tests/api/test_owner_identity.py` (new integration tests)
- `android/app/src/test/java/com/swara/ai/domain/voice/OwnerIdentityStateTest.kt` (new)
- `android/app/src/test/java/com/swara/ai/domain/tools/ToolAuthorizationLayerTest.kt` (new)

---

## Verification Commands

### Backend Tests
```bash
cd backend
python -m pytest tests/api/test_voice_identity.py -v
python -m pytest tests/api/test_voice_identity_security.py -v
python -m pytest tests/api/test_owner_identity.py -v
python -m pytest tests/api/test_authorization.py -v
```

### Android Tests
```bash
cd android
./gradlew test --tests "com.swara.ai.domain.voice.OwnerIdentityStateTest"
./gradlew test --tests "com.swara.ai.domain.tools.ToolAuthorizationLayerTest"
./gradlew test --tests "com.swara.ai.domain.voice.WakeWordDetectorTest"
```

### Android Build
```bash
cd android
./gradlew assembleDebug
```

---

## Security Model Summary

| Layer | Mechanism | Enforcement Point |
|-------|-----------|-------------------|
| **Wake Word** | TFLite model (offline) | `WakeWordDetector` |
| **Speaker Verification** | Embedding comparison (local + backend) | `AndroidSpeakerVerificationEngine` |
| **Anti-Spoofing** | Placeholder (returns UNAVAILABLE) | `AndroidVoiceAntiSpoofingEngine` |
| **Identity State** | State machine with TTL | `OwnerIdentityState` |
| **Policy Decision** | Matrix-based engine | `DefaultIdentityPolicyEngine` |
| **Step-Up Auth** | BiometricPrompt + backend session | `AndroidStepUpAuthManager` |
| **Tool Authorization** | Risk classifier + identity policy | `DefaultToolAuthorizationLayer` |
| **Memory Access** | Context flag + backend check | `StreamingChatRepository` + `/ws/stream` |
| **User Isolation** | JWT + user-scoped queries | All backend endpoints |

---

## Limitations & Future Work

1. **Anti-Spoofing**: Currently returns `Unavailable`, forcing step-up for sensitive actions. Need to integrate AASIST/RawNet2 TFLite model.
2. **Local Verification**: Uses deterministic hash placeholder. Need ECAPA-TDNN TFLite model for production.
3. **Session Persistence**: Verified sessions stored in memory only. Should persist to DataStore/Room.
4. **iOS Implementation**: `IosVoiceEngine` and iOS `StepUpAuthManager` need implementation.
5. **Continuous Verification**: Currently single verification per wake word. Could add periodic re-verification during long sessions.
6. **Federated Learning**: Voice embeddings never leave device in V1. Future: secure aggregation for model improvement.

---

## Next Phase Recommendations

**Phase 10 — Production Voice Biometrics:**
1. Integrate ECAPA-TDNN TFLite model for on-device embedding extraction
2. Integrate AASIST TFLite model for anti-spoofing/liveness detection
3. Add continuous verification during active conversation
4. Implement iOS LocalAuthentication for step-up
5. Add voice activity detection (VAD) for better capture
6. Persist verified sessions across app restarts

---

*Phase 9 completed: Owner Voice Identity & Personal Assistant Security*
*All core security architecture implemented and tested.*