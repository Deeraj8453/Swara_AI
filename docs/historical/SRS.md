# Software Requirements Specification (SRS) - Swara AI

## 1. Introduction
This document defines the functional and non-functional requirements for the Swara AI Android application and its supporting FastAPI backend.

## 2. Functional Requirements

### 2.1 Core AI Interaction
- **FR1.1**: The system shall support a real-time, full-duplex conversational interface via WebSockets.
- **FR1.2**: The Android client shall support "barge-in", interrupting TTS playback immediately when STT detects the user speaking.
- **FR1.3**: The system shall maintain contextual conversation history (short-term) and long-term memory (via FAISS).

### 2.2 Productivity & Tools
- **FR2.1**: The system shall support tool invocation for Web Search, Weather, and Calculator.
- **FR2.2**: The system shall integrate with local Android APIs to set Alarms and Timers.
- **FR2.3**: The system shall allow creation, retrieval, and updates of Notes and To-Dos synchronized with the backend DB.

### 2.3 Vision Capabilities
- **FR3.1**: The Android client shall capture images via CameraX and perform on-device OCR using ML Kit.
- **FR3.2**: The system shall support multi-modal LLM queries by passing base64 encoded images to the backend.

### 2.4 Authentication & Security
- **FR4.1**: The backend shall provide JWT-based authentication (Register, Login, Refresh, Logout).
- **FR4.2**: The Android client shall securely store the refresh token using `EncryptedSharedPreferences`.

## 3. Non-Functional Requirements

### 3.1 Performance & Latency
- **NFR1.1**: The backend shall process and begin streaming LLM responses within 800ms (Time-To-First-Token).
- **NFR1.2**: The Android client shall initialize STT and TTS engines within 500ms of app startup.
- **NFR1.3**: The backend shall support at least 1,000 concurrent WebSocket connections on standard infrastructure.

### 3.2 Reliability & Availability
- **NFR2.1**: The backend shall achieve 99.9% uptime.
- **NFR2.2**: The Android application shall cache necessary offline state and degrade gracefully (e.g., local alarms still function if offline).

### 3.3 Security & Privacy
- **NFR3.1**: All API communication shall be encrypted via TLS 1.3.
- **NFR3.2**: PII and long-term memory records shall be isolated per user via row-level security or strict tenant-ID filtering in PostgreSQL and FAISS.
