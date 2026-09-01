# Multi-Device Architecture

Swara AI is designed to synchronize personal AI context across a user's phone, tablet, and eventually web dashboard.

## 1. Device Registration

When a user logs into a new device, the Android client calls the `POST /devices/register` API. 
The backend creates a `Device` record linked to the user, tracking:
- Platform (Android, iOS)
- Device Name (e.g., "Pixel 8")
- App Version
- OS Version
- `last_seen_at`

## 2. Sync Architecture

Unlike typical simple CRUD REST APIs, Swara implements an offline-first synchronization strategy for user preferences and memories.

### Optimistic Locking

If a user opens Swara on two devices simultaneously, edits a memory on Device A, and then attempts to edit the same memory on Device B, a standard REST API would overwrite the first edit (data loss).

To prevent this, Swara uses **Optimistic Locking**:
1. Every entity (like Memory) has a `version` integer.
2. Device A fetches the memory (Version 1). Device B fetches the memory (Version 1).
3. Device A edits the memory. Backend increments the database to Version 2.
4. Device B attempts to edit the memory, sending `version: 1` in the PATCH payload.
5. The backend detects the conflict (`1 != 2`) and rejects Device B's request with a `409 Conflict`.
6. Device B must quietly fetch the latest Version 2, merge any UI changes, and retry the update.

## 3. Remote Revocation

If a user loses their phone, they can log into Swara on another device and trigger the "Revoke All Other Devices" API. 
- The backend flips `is_revoked` to `true` for all targeted devices.
- Their specific JWT tokens are immediately injected into the Redis blocklist.
- When the lost device next attempts to connect to the WebSocket or REST API, the token will be rejected (401 Unauthorized), and the Android client will automatically wipe its local Room database and encrypted tokens, protecting the user's data.
