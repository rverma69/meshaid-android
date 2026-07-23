# Modification notice

MeshAid 0.4.3 is derived from the Android project at:

- Repository: https://github.com/permissionlesstech/bitchat-android
- Upstream revision: `b7f0b33d3a267c770d3d5a65ee2d8c7e755450db`
- Retrieved: 2026-07-22
- Upstream license file: GNU GPL v3 (`LICENSE.md`)

Material MeshAid changes include a distinct app/package identity and artwork; MeshAid-specific BLE and Wi-Fi Aware discovery namespaces; an offline BLE-only manifest policy; process-rotating transport identity; a signed Public Lobby protocol with local flood controls; signed, recipient-bound direct messages with bounded Noise-handshake retries and length-safe MeshAid framing; QR-approved encrypted Trusted Circles; device-bound, idempotent, epoch-bound QR2 admission with background verification; organizer revocation through epoch/key rotation, signed reset announcements, obsolete-key deletion, persistent rejoin markers, and newer-invite recovery; admission-time history filtering; post-validation UI feedback routing; Android Keystore-backed encrypted circle storage; reduced permissions; explicit username controls; private-data wipe; updated cryptography dependencies; focused adversarial tests; and expanded threat-model documentation.

Internal Kotlin package names retain `com.bitchat.android` to minimize security-sensitive protocol churn. They do not imply endorsement by the upstream project.
