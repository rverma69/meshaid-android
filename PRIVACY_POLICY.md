# MeshAid privacy notes

MeshAid 0.4.3 is an experimental offline-first Android messenger. This document describes the official build, not modified forks.

## No internet service or account

The released Android manifest does not grant internet, Wi-Fi, microphone, media-library, or external-storage permission. MeshAid has no account system, contact upload, analytics SDK, advertising SDK, telemetry endpoint, or crash-reporting service. The repository still contains inherited unreachable networking code that must be removed before a high-risk release; see `SECURITY.md`.

## Data shared over the nearby mesh

When mesh mode is active, nearby MeshAid devices can receive and relay discovery and routing packets. Public Lobby messages and their process-scoped aliases are readable and recordable by anyone reachable through the mesh. Direct and Trusted Circle message content is encrypted, but Bluetooth presence, timing, packet size, radio identifiers during a session, and physical proximity remain observable.

Usernames are pseudonyms, not verified identities. Users should not put legal names or other identifying information in a username or Public Lobby post.

## Data stored on the device

MeshAid stores the chosen username and encrypted Trusted Circle state in app-private storage. Circle keys and stored Circle messages are protected by an Android Keystore-backed key. Public and Direct histories are process-memory-only in version 0.4.3. Android backup is disabled.

The profile's private-data wipe deletes app-accessible Circle state, messages, pending admissions, and the Keystore key. Flash remnants, screenshots, keyboard history, notification logs, or data captured by a compromised device might remain and cannot be remotely erased.

## Permissions

- Nearby Devices/Bluetooth: mesh discovery, advertising, connections, and relay.
- Location on Android 8-11 only: Android requires it for BLE scanning; MeshAid does not request GPS coordinates.
- Notifications: optional foreground-service status.
- Camera: scanning Trusted Circle admission QR codes.
- Battery-optimization exemption: optional background BLE reliability.

## Contact and changes

Privacy or security defects should be reported privately through the repository's GitHub security-advisory form. Material changes to data handling must update this file and `SECURITY.md` in the same release.

MeshAid has not received an independent security or privacy audit. Do not rely on it for high-risk activity until that review and realistic adversarial field testing are complete.
