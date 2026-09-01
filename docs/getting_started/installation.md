# Installation

This guide covers setting up both the Python FastAPI backend and the Kotlin Multiplatform Android client.

## 1. Prerequisites

Before you begin, ensure your development environment has the following installed:

- **Python 3.11+** (for the backend)
- **Java Development Kit (JDK) 17** (Required for Android builds)
- **Android Studio** (Jellyfish / Koala or newer)
- **Git**

> [!WARNING]
> **Android Build Requirement**: You MUST have your `JAVA_HOME` environment variable set and pointing to JDK 17. The Gradle build (`./gradlew assembleDebug`) will fail explicitly if this is missing.

## 2. Backend Setup

The backend is built with FastAPI and requires a Python virtual environment.

1. Navigate to the `backend` directory:
   ```bash
   cd backend
   ```
2. Create and activate a virtual environment:
   ```bash
   # On macOS/Linux
   python -m venv venv
   source venv/bin/activate
   
   # On Windows
   python -m venv venv
   venv\Scripts\activate
   ```
3. Install dependencies:
   ```bash
   pip install -r requirements.txt
   ```
4. Start the backend server:
   ```bash
   uvicorn src.main:app --reload --port 8000
   ```
   *The API will be available at `http://localhost:8000` or `http://127.0.0.1:8000`.*

> [!NOTE]
> If you encounter dependency conflicts regarding `fastapi-limiter` and `redis`, ensure you are on the latest `main` branch, as the `requirements.txt` has been updated to resolve `redis>=5.0.0` compatibility.

## 3. Android Client Setup

The Android client is built with Kotlin Multiplatform and Compose Multiplatform.

1. Open Android Studio.
2. Select **Open an existing project**.
3. Select the `android/` directory (NOT the root repository folder).
4. Wait for Android Studio to index and download the Gradle dependencies. 
   *(Note: This might take a few minutes on the first run as it resolves KMP/CMP targets).*

### CLI Build

If you prefer building from the command line, ensure `JAVA_HOME` is set, then run:

```bash
cd android
./gradlew :app:assembleDebug
```

---
*Next, proceed to [Configuration](configuration.md) to set up your API keys and environment variables.*
