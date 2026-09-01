# Troubleshooting & Known Limitations

## Android Build Failures

### `JAVA_HOME is not set`
**Symptom**: Running `./gradlew assembleDebug` fails with an error stating `JAVA_HOME` is not set or no `java` command found.
**Solution**: Swara requires JDK 17 to compile. 
1. Install JDK 17.
2. Set the `JAVA_HOME` environment variable to the path of your JDK installation.
3. Ensure it is accessible in your system `PATH`.

### Compose Multiplatform Compilation Errors
**Symptom**: Unresolved references in the `shared` module related to `androidx.compose`.
**Solution**: Ensure you are using Android Studio Jellyfish or newer. Sometimes KMP targets fail to resolve on the first sync. Click `File > Sync Project with Gradle Files` or run `./gradlew clean` followed by a rebuild.

## Backend Failures

### Redis / FastAPI Limiter Import Error
**Symptom**: Backend tests or server crash with `ImportError: cannot import name 'FastAPILimiter' from 'fastapi_limiter'`.
**Context**: We recently upgraded `redis>=5.0.0` in `requirements.txt` for security purposes, which necessitated bumping `fastapi-limiter` to `>=0.2.0`. Version 0.2.0 introduces breaking import changes.
**Solution**: Update `backend/src/main.py` and `backend/tests/conftest.py` to use the new import path as specified by the `fastapi-limiter` v0.2.0 documentation.

### Database Connection Refused
**Symptom**: `asyncpg.exceptions.CannotConnectNowError: Connection refused`
**Solution**: Ensure your PostgreSQL instance is running. If using Docker, run `docker-compose ps` to verify the database container is healthy.

## Known Limitations

- **Voice Anti-Spoofing**: The `AndroidVoiceAntiSpoofingEngine` is currently stubbed and returns `Unavailable`. This forces all sensitive actions to trigger the Biometric Step-Up prompt. Full TFLite AASIST integration is planned for a future release.
- **iOS Implementation**: While 95% of the logic is in the KMP `shared` module, the iOS-specific implementations (e.g., `IosVoiceEngine`, `IosStepUpAuthManager`) are not yet complete. The project currently only builds for Android.
