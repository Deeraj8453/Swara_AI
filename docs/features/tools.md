# AI Tools

Swara AI can execute actions on your behalf using a secure tool-calling architecture.

## How Tools Work

When the LLM determines it needs external information (e.g., "What is the weather in London?"), it outputs a tool call request. The backend or the Android client intercepts this request, executes the code, and returns the result to the AI so it can form a final answer.

## Supported Tools

Currently implemented tools include:
- **Calculator**: Secure mathematical evaluation.
- **Weather**: Real-time forecast lookup.
- **Device Actions**: System-level controls (e.g., setting alarms, turning on flashlight) executed securely by the Android client.
- **Vision Processing**: Analyzing images captured by the Android camera.

## Tool Authorization Layer

Tools are strictly categorized by risk:
1. **Public**: (Weather, Calculator). Can be executed without verifying who is speaking.
2. **Personal**: (Reading calendar, memories). Requires the speaker to be recognized as the `VerifiedOwner`.
3. **Sensitive / Critical**: (Sending email, deleting memory). Requires the `VerifiedOwner` AND triggers Android **Biometric Step-Up Authentication** (Fingerprint/Face ID) before execution.
