# Android Architecture (KMP & CMP)

The Swara AI Android client is engineered using **Kotlin Multiplatform (KMP)** and **Compose Multiplatform (CMP)** to maximize code sharing while maintaining native performance.

## 1. Module Structure

The client codebase is split into two primary modules:

1. **`android/shared/`**: The KMP module containing 95% of the application's business logic, state management, and UI.
2. **`android/app/`**: The native Android application shell that hosts platform-specific services (like Wake Word detection, which relies on Android's `AudioRecord` and background Services).

## 2. KMP Shared Module Architecture

The `shared` module follows strict Clean Architecture principles:

- **Data Layer (`data/`)**: 
  - `remote/`: Ktor API clients, WebSocket clients for real-time chat streaming.
  - `local/`: Room Database DAOs and entities for offline memory and conversation caching.
- **Domain Layer (`domain/`)**: 
  - `model/`: Plain data classes representing Users, Devices, Memories.
  - `repository/`: Interfaces defining data access patterns.
  - `voice/`: Centralized interfaces for `OwnerIdentityState` and `VoiceAntiSpoofingEngine`.
- **Presentation Layer (`presentation/`)**:
  - Contains all the Compose Multiplatform UI screens (`ChatScreen`, `MemoryScreen`, etc.).
  - Uses specialized ViewModels to bridge Domain data to the UI.

## 3. Platform Interoperability (`expect` / `actual`)

Swara leverages KMP's `expect` / `actual` mechanism for features that require direct access to the OS:

- **Security**: `InputSanitizer` and `StepUpAuthManager` are expected in common, and actually implemented in `androidMain` utilizing Android's `BiometricPrompt`.
- **Local Storage**: The `SwaraDatabase` instantiation expects a builder that differs between Android (SQLite) and iOS (CoreData/SQLite).

## 4. UI Layer (Compose Multiplatform)

By using Compose Multiplatform, Swara guarantees identical visual consistency across clients. The UI heavily leverages Kotlin Coroutines and `Flow` to react to state changes in real-time. For instance, when a WebSocket receives a new text chunk from the AI, the `ChatViewModel` updates a `StateFlow`, instantly re-rendering the chat bubble in the UI.
