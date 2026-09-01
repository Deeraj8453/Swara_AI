# Android Real-Device Testing

Testing Swara AI on a physical Android device is highly recommended over an emulator to properly test the microphone, biometric authentication, and TFLite Wake Word processing.

## 1. Network Configuration

When running Swara on a physical device, it cannot connect to `localhost` or `10.0.2.2` to reach your backend server.

1. Connect your Android device and your development computer to the **same Wi-Fi network**.
2. Find your computer's local IP address (e.g., `192.168.1.105`).
3. Update `android/local.properties`:
   ```properties
   SWARA_BACKEND_URL=http://192.168.1.105:8000
   ```
4. Start your FastAPI backend bound to `0.0.0.0` so it accepts external connections:
   ```bash
   uvicorn src.main:app --host 0.0.0.0 --port 8000
   ```

## 2. Device Preparation

1. Enable **Developer Options** and **USB Debugging** on your Android device.
2. Connect your device to your computer via USB (or Wireless Debugging).
3. If you intend to test Step-Up Authentication, ensure your device has a PIN/Password set and at least one Fingerprint or Face enrolled.

## 3. Permissions

Swara requires multiple sensitive permissions. Upon first launch, ensure you grant:
- **Microphone (Record Audio)**: Required for Wake Word and Speech Recognition.
- **Biometrics**: Required for sensitive tool execution.
- **Notifications**: Required to run the persistent Foreground Service for offline listening.

## 4. Build and Run

In Android Studio, select your physical device from the deployment target dropdown and click **Run**, or use the CLI:

```bash
cd android
./gradlew :app:assembleDebug
./gradlew :app:installDebug
```
