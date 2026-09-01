# Configuration

Swara AI relies on several environment variables and configuration files to function correctly, particularly for connecting the Android client to the backend and the backend to various AI providers.

## 1. Backend Configuration

The backend looks for a `.env` file in the root of the `backend/` directory.

> [!TIP]
> A sample `.env.example` file is provided in the repository root. You can copy it to `backend/.env` to get started quickly.

```bash
cp .env.example backend/.env
```

### Essential Backend Variables

| Variable | Description | Requirement |
|----------|-------------|-------------|
| `GEMINI_API_KEY` | Google Gemini API key for default multimodal routing. | **Required** |
| `OPENAI_API_KEY` | OpenAI API key for complex reasoning routing. | Optional |
| `ANTHROPIC_API_KEY` | Anthropic Claude API key for high-context tasks. | Optional |
| `SECRET_KEY` | A long, random string used for signing JWT authentication tokens. | **Required** |
| `DATABASE_URL` | PostgreSQL connection string. (e.g., `postgresql+asyncpg://user:pass@localhost:5432/swara`) | **Required** |
| `REDIS_URL` | Redis connection string for rate limiting and token blocklisting. | **Required** |

> [!CAUTION]
> Never commit your `.env` file or hardcode your API keys in the source code.

## 2. Android Client Configuration

The Android client reads environment variables from the `android/local.properties` file during the build process to inject safe values into `BuildConfig`.

### Setting up `local.properties`

Open the `android/local.properties` file (Android Studio will create this automatically if it doesn't exist) and add the following lines:

```properties
# Replace with your actual backend URL.
# Use http://10.0.2.2:8000 if running the backend locally and testing on an Android Emulator.
# Use your computer's local IP (e.g., http://192.168.1.100:8000) if testing on a physical Android phone.
SWARA_BACKEND_URL=http://10.0.2.2:8000
```

### Physical Device Testing Note
If you are testing on a real Android device, `10.0.2.2` (the Android Emulator loopback) will not work. You must connect your phone to the same Wi-Fi network as your development machine, find your machine's local IP address, and set `SWARA_BACKEND_URL` to that IP. Ensure your backend is running with `--host 0.0.0.0` to accept external connections:

```bash
uvicorn src.main:app --host 0.0.0.0 --port 8000 --reload
```
