# Device Management

Swara AI supports multi-device usage securely, allowing you to seamlessly transition from a phone to a tablet without losing context.

## Device Registration

When you log into Swara on a new device, it is officially registered with the backend. Swara tracks the device's platform, OS version, and `last_seen_at` timestamp.

## Revocation & Security

If a device is lost or stolen, Swara provides advanced security controls:
- **Revoke Specific Device**: Force a logout on an old tablet.
- **Revoke All Others**: A panic switch that instantly terminates all active sessions except the device you are currently holding.

Revoked devices are immediately added to a Redis blocklist. The moment a revoked device attempts to connect to the backend, the server returns an HTTP `401 Unauthorized` response, triggering the Android client to wipe its local database and encrypted storage.

## Seamless Syncing

Preferences, chat history, and memories sync asynchronously. Because users might edit data on two devices simultaneously, Swara uses **Optimistic Locking** (version tracking) to ensure data is never accidentally overwritten by a stale client.
