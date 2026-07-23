# MeshAid

MeshAid is an experimental, offline-first Android messenger for nearby communication when mobile data or internet access is unavailable. Version 0.4.3 separates communication into a clearly public lobby, encrypted direct messages, and QR-approved Trusted Circles.

## Safety status

**Do not describe this build as proven safe for protests or other high-risk use.** It has not received an independent security audit or a real multi-device adversarial field test. Treat it as an engineering MVP until both are complete.

- No account, phone number, central server, analytics SDK, or Android internet socket permission.
- Bluetooth LE is the only enabled transport in the MeshAid interface in version 0.4.
- Android 12+ uses Nearby Devices and does not request location.
- Android 8–11 requires foreground location permission because Android gates BLE scanning behind it. MeshAid does not read or transmit GPS coordinates.
- The Public Lobby is readable and recordable by anyone reachable through the mesh. Signed aliases prevent message tampering but do not verify a real-world identity.
- Trusted Circles encrypt messages to a QR-approved group. The first invite QR contains no group key; admission requires a join request, explicit organizer approval, and a device-bound encrypted welcome QR.
- Trusted Circle keys and saved circle messages are stored in an authenticated encrypted file whose non-exportable AES key lives in Android Keystore.
- The APK contains no shared master key. Circle, member, and session secrets are generated on-device; the release-signing key is never embedded in the app or repository.
- Backups and device-transfer of app data are disabled. The official UI blocks screenshots, insecure displays, and third-party overlays where Android supports those controls.
- BLE/Noise transport identities and public-lobby signing keys rotate on each fresh app process. Each Trusted Circle uses separate member keys.
- The profile screen includes a private-data wipe for circle keys, saved circle messages, invites, and username.

Read [SECURITY.md](SECURITY.md) before testing.

## Download and install

Signed public-beta builds are published on the repository's [GitHub Releases page](../../releases/latest). For most Android phones, download the `arm64-v8a` APK; use the universal APK only when the device architecture is unknown.

Before installing, compare the APK's SHA-256 digest with the release checksum file and confirm that the release was produced by the tagged source and GitHub provenance attestation. Android may ask the user to allow installs from the browser or file manager used to open the APK.

The development APK is signed with Android's standard debug certificate. Android will not upgrade it to a production-signed APK with a different certificate. Existing testers must export anything they need, uninstall the debug build, and then install the first production-signed public beta; uninstalling deletes local app data and Circle keys.

## Current features

- Multi-hop Bluetooth LE discovery, relaying, and store-and-forward
- Editable 1–24 character display names
- Public nearby lobby with signed, explicitly unverified aliases
- Public Lobby flood controls: 280-character posts, five-second local send cooldown, receiver-side per-identity throttling, and repeated-content suppression
- Length-safe signed direct messages inside recipient-addressed Noise sessions
- Trusted Circles with AES-256-GCM message encryption and Ed25519 member signatures
- Three-step offline QR admission using Ed25519, X25519, HKDF-SHA-256, and a device-bound AES-GCM welcome
- Organizer approval with device fingerprint display
- Idempotent invite re-scanning and duplicate-member protection
- Organizer member revocation through circle epoch/key rotation (retained members must be re-invited)
- Admin-signed reset notifications, persistent “rejoin required” state, and epoch-bound QR2 re-admission
- Session/admission-time filtering so the official app does not display pre-join history
- Background QR verification with visible progress and automatic completion after the welcome scan
- Five-minute, single-use organizer invitations
- Per-sender public-lobby rate limiting and bounded message history
- Android Keystore-backed encrypted local storage and atomic writes
- Android 8.0+ (API 26)

## Trusted Circle admission

1. The organizer creates a five-minute **Invite offer** QR. It identifies the circle and organizer key but contains no circle key.
2. The joining device scans it and displays a signed **Join request** QR containing fresh keys created for that circle.
3. The organizer scans the request, checks the name/fingerprint, explicitly approves it, and displays a **Welcome** QR encrypted specifically to the joining device.

Copying only the first QR cannot decrypt the circle. A copied welcome QR cannot be opened by a different device. Invitations are currently organizer-only.

## Build for development

Prerequisites: Android Studio, its bundled JDK, Android SDK Platform 36, and Android Build Tools.

```powershell
$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'
$env:ANDROID_HOME="$env:LOCALAPPDATA\Android\Sdk"
.\gradlew.bat testDebugUnitTest assembleDebug
```

Universal debug APK:

`app/build/outputs/apk/debug/app-universal-debug.apk`

Debug APKs are signed with the standard Android debug key and are only suitable for controlled testing. A public release needs protected release signing, reproducible builds, a published source commit, and an external security review.

## Public beta releases

Public releases are built only from a version tag. An unprivileged job tests and builds unsigned APKs; a separate protected job does not check out or execute repository source and only signs the handoff artifacts. The workflow verifies every APK signature and permission set, publishes SHA-256 checksums, and creates a GitHub provenance attestation. Actions, the Gradle wrapper, and resolved dependencies are checksum-pinned.

Maintainers should follow [RELEASE.md](RELEASE.md). Never commit a keystore, signing password, private key, or `.env` file.

## Contributing

Bug reports, interoperability results, documentation fixes, and focused tests are welcome. Security issues must be reported privately as described in [SECURITY.md](SECURITY.md); do not include sensitive details in public issues. See [CONTRIBUTING.md](CONTRIBUTING.md) before opening a pull request.

## Origin and license

MeshAid is a modified fork of `permissionlesstech/bitchat-android`. The exact upstream revision and material changes are recorded in [NOTICE.md](NOTICE.md). This derivative remains licensed under GNU GPL v3; see [LICENSE.md](LICENSE.md).
