# Changelog

This changelog covers MeshAid changes after the fork point recorded in `NOTICE.md`. The upstream Bitchat history remains available in the upstream repository.

## [0.4.3] - 2026-07-23

### Fixed

- Detect receive-silent BLE links independently of successful RSSI reads and replace the stale connection after four missed peer-announcement intervals.
- Verified fresh inbound Public, Direct, and Trusted Circle messages on physical Android devices after recovering a one-way GATT subscription.

### Release engineering

- Added a protected release-signing configuration driven only by environment secrets.
- Replaced inherited Bitchat GitHub workflows and templates with MeshAid-specific CI, signed prerelease publishing, checksums, permission verification, and build provenance attestations.
- Removed the inherited scheduled internet-relay update workflow and unrelated Play Store authorization note.
- Updated privacy, security-reporting, contribution, and public-beta release documentation.
- Removed sensitive inherited Noise/key-state and plaintext-message logging, stripped all remaining logs from release DEX, disabled app-data backup/transfer, and protected the UI from screenshots and overlays.
- Pinned the Gradle distribution, dependency artifacts, and GitHub Actions; separated unprivileged APK compilation from the protected signing job so repository build scripts never receive the release keystore.

### Security status

- This remains an experimental public beta candidate, not an audited high-risk release. Review `SECURITY.md` and `BUILD_REPORT.md` before testing.

## Earlier MeshAid development

Versions 0.1.0 through 0.4.2 established the separate app/radio namespace, signed Public Lobby, length-safe encrypted Direct messages, QR-approved Trusted Circles, duplicate-safe QR admission, organizer revocation with epoch rotation, rejoin recovery, newcomer history policy, encrypted local Circle storage, local flood controls, and physical-device regression testing. Detailed evidence is retained in `BUILD_REPORT.md` and the tagged release history.
