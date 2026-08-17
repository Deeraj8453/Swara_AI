# Swara AI — Production Verification Guide

## Phase 29: End-to-End Test Flows

### Prerequisites
- Android device or emulator (API 26+)
- Backend running: `docker-compose up -d`
- Backend healthy: `curl http://localhost:8000/health` → `{"status":"healthy"}`

---

## User Flow 1: First-Run Registration

| Step | Action | Expected Result |
|------|--------|-----------------|
| 1 | Launch app | Splash screen → Onboarding |
| 2 | Complete onboarding | Redirects to Register |
| 3 | Enter name/email/password | Register button enabled |
| 4 | Tap Register | Navigates to Home screen |
| 5 | Kill and relaunch | Goes directly to Home (token preserved) |

**Verification command:**
```bash
curl -X POST http://localhost:8000/api/v1/users/register \
  -H "Content-Type: application/json" \
  -d '{"email":"test@swara.ai","password":"Test1234!","full_name":"Test User"}'
# Expected: {"id":1,"email":"test@swara.ai","full_name":"Test User"}
```

---

## User Flow 2: Voice Chat

| Step | Action | Expected Result |
|------|--------|-----------------|
| 1 | Tap mic button on Home | Permission dialog (first time) |
| 2 | Grant RECORD_AUDIO | Mic opens, "Listening…" indicator |
| 3 | Speak: "What's 2 plus 2?" | Partial transcript shown |
| 4 | Stop speaking | State transitions to "Thinking…" |
| 5 | Wait ~1–2 seconds | AI response tokens stream in |
| 6 | Response completes | TTS speaks the answer |
| 7 | Tap mic while TTS plays | Barge-in: TTS stops, mic opens |

---

## User Flow 3: Wake Word

| Step | Action | Expected Result |
|------|--------|-----------------|
| 1 | Settings → Wake Word → Enable | WakeWordService notification appears |
| 2 | Lock screen / turn screen off | Notification persists |
| 3 | Say "Hey Swara" | App opens, mic activates |
| 4 | Reboot device | WakeWordService restarts automatically |
| 5 | Settings → Wake Word → Disable | Notification disappears, mic stops |

**Requires trained wake_word.tflite asset** (see `WAKE_WORD_MODEL.md`)

---

## User Flow 4: Vision / OCR

| Step | Action | Expected Result |
|------|--------|-----------------|
| 1 | Open Vision screen | Camera permission dialog |
| 2 | Grant CAMERA | Camera preview appears |
| 3 | Point at printed text | Capture → OCR runs (offline) |
| 4 | View result | Extracted text displayed |
| 5 | Point at QR code | Barcode scan result shown |
| 6 | Tap "Ask AI about this" | Sends image to backend, response streams |

---

## User Flow 5: Subscription

| Step | Action | Expected Result |
|------|--------|-----------------|
| 1 | Settings → Subscription | Three plan cards (Free/Pro/Enterprise) |
| 2 | Tap "Pro Monthly" | Google Play billing sheet opens |
| 3 | Complete purchase | `PurchaseState.ProMonthly` emitted |
| 4 | Kill and reopen | Subscription state restored via `restorePurchases()` |

---

## User Flow 6: Offline Mode

| Step | Action | Expected Result |
|------|--------|-----------------|
| 1 | Disable network | Status bar shows "Offline" |
| 2 | Try voice query | Error: "Connection failure" in chat |
| 3 | Use Calculator tool | Works (offline tool) |
| 4 | Re-enable network | WS reconnects automatically |

---

## Automated Test Commands

### Backend
```powershell
# From backend/ directory
.venv\Scripts\pytest.exe tests/ -v
# Expected: 25 passed, 0 failed
```

### Android Unit Tests
```powershell
# From android/ directory
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
.\gradlew.bat test
# Expected: All test suites pass
```

### Android Lint
```powershell
.\gradlew.bat lint
# Expected: 0 errors
```

---

## Performance Benchmarks (Target)

| Metric | Target | Measurement |
|--------|--------|-------------|
| App cold start | < 2s | Measured via Android Studio Profiler |
| First AI token | < 500ms | `ChatViewModel.THINKING` → first `Token` |
| TTS sentence start | < 200ms | From `StreamChunk.Token` with "." to audio |
| Wake word CPU | < 5% | AudioRecord loop measured in Profiler |
| Memory (idle) | < 150MB | Android Studio Memory Profiler |

---

## Security Checklist

- [ ] `FLAG_SECURE` prevents screenshots (verify with screenshot attempt)
- [ ] `EncryptedSharedPreferences` stores tokens (verify with adb shell inspection)
- [ ] Certificate pinning rejects wrong certificates (verify with proxy + mitmproxy)
- [ ] Root detection warns on rooted device (test on rooted emulator)
- [ ] Crashlytics reports are visible in Firebase Console

---

## Play Store Submission Checklist (Phase 27)

- [ ] `release` build signed with production keystore
- [ ] `minSdk = 26` (Android 8.0, 97.4% device coverage)
- [ ] `targetSdk = 34` (required for new apps in 2024+)
- [ ] Privacy Policy URL configured in Play Console
- [ ] Data Safety form completed
- [ ] Age rating questionnaire submitted
- [ ] App bundle (AAB) uploaded (not APK)
- [ ] Content rating: everyone (no violence/adult content)
- [ ] SMS/CALL_PHONE permissions NOT included (policy compliance)
