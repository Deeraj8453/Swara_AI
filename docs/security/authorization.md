# Authorization & Tool Security

While *Authentication* proves who you are, *Authorization* dictates what the AI is allowed to do on your behalf.

## 1. The Threat Model

If an AI assistant is granted unrestricted access to your device (emails, calendar, smart home), it becomes a massive security risk. A malicious actor could exploit the assistant by:
- Walking into your room and shouting a command.
- Playing an audio recording of your voice.
- Sending a malicious prompt to the AI to trick it into executing a dangerous tool.

## 2. Tool Authorization Layer

To mitigate this, Swara implements a strict `ToolAuthorizationLayer`. Every tool the AI can execute is classified by risk:

| Classification | Example Tools | Authorization Required |
| :--- | :--- | :--- |
| **PUBLIC** | Calculator, Weather, Wikipedia | None. Executable even if the speaker is unrecognized. |
| **PERSONAL** | Read Calendar, Read Memory | Requires the speaker to be the `VerifiedOwner`. |
| **SENSITIVE** | Send Email, Write Calendar | Requires `VerifiedOwner` **AND** triggers Biometric Step-Up Auth. |
| **CRITICAL** | Delete Memory, Payment, Delete Account | Triggers Biometric Step-Up Auth regardless of voice confidence. |

## 3. Biometric Step-Up Authentication

When the AI attempts to execute a **SENSITIVE** or **CRITICAL** tool, the backend halts execution and sends a `REQUIRE_STEP_UP` signal to the Android client.

1. The Android client displays a `BiometricPrompt` (requiring Fingerprint or Face ID).
2. Upon success, the client receives a temporary cryptographic token from the OS.
3. This token is sent back to the backend to unlock the specific tool execution for a brief 2-minute window.
