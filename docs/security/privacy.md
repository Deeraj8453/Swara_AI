# Swara AI — Privacy Policy

**Last updated:** August 1, 2026

## 1. Information We Collect

### 1.1 Voice Data
- Voice recordings are processed **on-device** using Android's SpeechRecognizer API
- Audio frames are processed locally by the wake word detector — **no raw audio is sent to our servers**
- Transcribed text (your spoken queries) is sent to our servers to generate AI responses

### 1.2 Conversation Data
- Conversations are stored locally on your device in an encrypted Room database
- Conversation summaries may be synced to our backend for cross-device continuity (opt-in)
- You can delete all conversation history at any time from Settings → Privacy

### 1.3 Usage Analytics
- We collect anonymous usage events (feature usage, error rates) via Firebase Analytics
- Crash reports are automatically sent via Firebase Crashlytics
- Analytics collection can be disabled in Settings → Privacy

### 1.4 Account Information
- Email address and full name (for registered accounts)
- Authentication tokens stored in Android's EncryptedSharedPreferences

### 1.5 Camera Data
- Camera is used only when you explicitly open the Vision feature
- Images are processed on-device for OCR and barcode scanning
- Images are only sent to our servers when you tap "Ask AI about this image"
- Images are not stored on our servers after processing

## 2. How We Use Your Information

- **Voice queries**: Generate AI responses using large language models
- **Conversation history**: Provide context for better AI responses
- **Analytics**: Improve app performance and feature quality
- **Account data**: Authenticate your account and manage subscriptions

## 3. Data Sharing

We do **not** sell your personal data.

We share data with:
- **AI model providers** (Gemini / OpenAI): Your text queries only, processed to generate responses
- **Firebase (Google)**: Analytics and crash reporting
- **Google Play**: Subscription and billing information

## 4. Data Retention

- Conversation history: stored locally until you delete it; server-side summaries retained for 90 days
- Analytics: aggregated, anonymized data retained for 2 years
- Account data: retained until account deletion

## 5. Your Rights

- **Access**: Export all your data from Settings → Privacy → Export Data
- **Deletion**: Delete your account at Settings → Account → Delete Account
- **Opt-out**: Disable analytics at Settings → Privacy → Analytics

## 6. Security

- Tokens and credentials stored in Android Keystore via EncryptedSharedPreferences
- All backend communication uses HTTPS with certificate pinning
- Screenshot prevention via FLAG_SECURE

## 7. Children's Privacy

Swara AI is not directed at children under 13. We do not knowingly collect data from children.

## 8. Contact

Privacy inquiries: **privacy@swara.ai**

---

# Swara AI — Terms of Service

**Last updated:** August 1, 2026

## 1. Acceptance

By using Swara AI, you agree to these Terms.

## 2. Use of Service

- You must be at least 13 years old
- You may not use the service for illegal purposes or to harm others
- AI responses are generated automatically and may be inaccurate — do not rely on them for medical, legal, or financial decisions

## 3. Subscriptions

- Free plan: 50 AI queries/day
- Pro plan: Unlimited queries, priority response, advanced models
- Enterprise plan: Team management, API access, custom models
- Subscriptions auto-renew unless cancelled 24 hours before renewal date

## 4. Intellectual Property

- You retain ownership of your conversation content
- You grant Swara AI a license to process your content to provide the service

## 5. Limitation of Liability

Swara AI is provided "as is" without warranties. We are not liable for indirect, incidental, or consequential damages.

## 6. Termination

We may suspend accounts that violate these Terms.

## 7. Contact

Legal inquiries: **legal@swara.ai**
