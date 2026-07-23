# MeshAid 0.4.3 public beta

MeshAid is an experimental offline-first Android messenger for nearby BLE mesh communication. This release separates a public lobby, encrypted direct messages, and QR-approved encrypted Trusted Circles.

## Important safety status

This build has **not** received an independent security audit or adversarial multi-device field exercise. It is a public beta for controlled testing, not a claim of safety for protests or other high-risk deployment. Read `SECURITY.md` before use.

## Highlights

- Separate MeshAid BLE namespace; Bitchat cannot read or relay MeshAid application messages.
- Signed Public Lobby with visible unverified identities and local flood controls.
- Recipient-bound encrypted Direct messages using Noise plus a signed inner envelope.
- Three-step, device-bound QR admission for encrypted Trusted Circles.
- Organizer revocation with epoch/key rotation and signed rejoin-required notices.
- Automatic recovery from receive-silent one-way GATT links.
- No Android Internet, Wi-Fi, microphone, media-library, or external-storage permission.

## Downloads

- `MeshAid-0.4.3-arm64-v8a.apk`: recommended for most modern phones.
- `MeshAid-0.4.3-armeabi-v7a.apk`: older 32-bit ARM devices.
- `MeshAid-0.4.3-x86_64.apk` and `MeshAid-0.4.3-x86.apk`: compatible emulators/Chromebooks.
- `MeshAid-0.4.3-universal.apk`: fallback containing every supported architecture.
- `MeshAid-0.4.3-SHA256.txt`: checksums for every APK.

Verify the checksum, GitHub provenance attestation, and signing-certificate fingerprint before installation. The certificate fingerprint must be added here from the first protected release build before announcing the download publicly.

## Compatibility

- Android 8.0 or newer is required.
- Every Circle member should use MeshAid 0.4.2 or newer for epoch-aware rejoin.
- Direct messages require MeshAid 0.4.1 or newer at both endpoints.
- MeshAid 0.3.0 and older use a different discovery namespace and will not connect.
- Debug-signed builds cannot be upgraded to this production-signed release. Uninstalling a debug build deletes its private app data and Circle keys.

## Verification performed

- 151 unit tests passed with no failures or errors; 12 inherited tests are skipped.
- ARM64 and universal debug packages were signature/manifest inspected.
- Physical phones exchanged fresh Public, Direct, and Trusted Circle messages.
- Upgrade testing preserved the username, Circle membership, approved devices, and stored Circle history within the debug-signing lineage.

See `BUILD_REPORT.md` for exact evidence and unresolved release blockers.
