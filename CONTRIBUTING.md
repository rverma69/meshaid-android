# Contributing to MeshAid

MeshAid welcomes narrowly scoped fixes, tests, documentation, and Android/BLE interoperability reports. The project is security-sensitive, so changes should be easy to review and should not broaden permissions or networking behavior without an explicit threat-model update.

## Before opening an issue

- Use the latest tagged public beta and search existing issues.
- Include the MeshAid version, Android version, device model, whether battery optimization is disabled, and exact reproduction steps.
- Remove usernames, fingerprints, Circle names, QR contents, peer IDs, Bluetooth addresses, and message text from logs or screenshots.
- Report suspected vulnerabilities privately through GitHub's **Security > Report a vulnerability** flow, following `SECURITY.md`.

## Development checks

Use Android Studio's bundled JDK and Android SDK Platform 36.

```powershell
$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'
$env:ANDROID_HOME="$env:LOCALAPPDATA\Android\Sdk"
.\gradlew.bat testDebugUnitTest assembleDebug
```

The inherited lint baseline is not clean. Run `lintDebug`, inspect all new findings caused by the change, and do not present the current baseline as a clean security result.

For transport or protocol changes, add focused unit tests and describe physical-device testing. Do not attach private signing keys, production keystores, real Circle invitations, or unredacted radio logs.

## Pull requests

- Keep one logical change per pull request.
- Explain security and compatibility effects.
- Update `SECURITY.md`, `PRIVACY_POLICY.md`, and protocol tests when behavior changes.
- Preserve MeshAid's distinct BLE/Wi-Fi discovery namespace and no-Internet manifest policy.
- Do not restore inherited Nostr, Tor, geohash, media, microphone, storage, or Internet-facing UI without prior design and threat-model review.

Contributions are accepted under GNU GPL v3, matching the repository license and upstream derivative obligations.
