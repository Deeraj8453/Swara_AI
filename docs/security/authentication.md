# Authentication

Swara AI uses **JSON Web Tokens (JWT)** to securely authenticate communication between the Android client and the FastAPI backend.

## 1. Token Generation

When a user successfully logs in, the backend `/auth/login` endpoint returns two tokens:
- **Access Token**: Short-lived (e.g., 15 minutes). Used in the `Authorization: Bearer <token>` header for all REST and WebSocket connections.
- **Refresh Token**: Long-lived (e.g., 7 days). Used to silently obtain a new Access Token without prompting the user.

## 2. Secure Storage

On the Android client, tokens are never stored in plain text. They are saved in `EncryptedSharedPreferences`, which utilizes the Android Hardware Keystore to encrypt the tokens using keys bound to the physical device's secure enclave.

## 3. Instant Revocation (Redis Blocklisting)

JWTs are stateless, meaning they cannot normally be invalidated before they expire. Swara solves this using a **Redis Blocklist**.

Every JWT contains a unique `jti` (JWT ID) claim. 
If a user logs out, or remotely revokes a device:
1. The backend extracts the `jti` from the token.
2. The `jti` is inserted into Redis with a Time-To-Live (TTL) equal to the remaining expiration time of the token.
3. A FastAPI middleware intercepts every incoming request. It decodes the JWT and checks if its `jti` exists in Redis. 
4. If found, the request is immediately rejected with a `401 Unauthorized`.
