# MeshAid 0.4.3 build report

Build date: 2026-07-23
Upstream revision: `b7f0b33d3a267c770d3d5a65ee2d8c7e755450db`

## Completed checks

- `assembleDebug testDebugUnitTest`: **passed**
- Unit tests: **151 total, 0 failures, 0 errors, 12 skipped** across 25 suites
- BLE permission regression tests: **2 passed**; Android 12+ no longer incorrectly requires legacy location permission, while Android 11 and older still does
- BLE connection/receive-health regression tests: **6 passed**; exactly one identified peer initiates a link, self-connections are rejected, unidentified legacy advertisements remain compatible, healthy inbound traffic keeps a link alive, and receive-silent links are classified as stale
- Radio-namespace isolation tests: **2 passed**; MeshAid's BLE service and characteristic UUIDs differ from BitChat's legacy UUIDs, while the standard CCCD descriptor remains valid
- MeshAid protocol tests cover signed/tamper-rejected public messages, signed and recipient-bound direct messages, invalid DM recipient rejection, member-only circle decryption, X25519 agreement, offer expiry, the three-step admission ceremony, rejection of a welcome QR on the wrong device, stable repeated join requests, rejection of double approval, admission-time history policy, and epoch/key rotation on revocation
- Universal APK package: `app.meshaid.android`
- Version: `0.4.3` (`versionCode 10`)
- Minimum/target/compile API: 26 / 35 / 36
- Architectures: ARM64, ARMv7, x86, x86_64
- APK manifest inspected with Android `aapt`: no `INTERNET`, Wi-Fi, microphone, media, or external-storage permission
- APK signature inspected with `apksigner`: valid APK Signature Scheme v2 debug signature
- Release-security hardening: removed inherited Noise key-state/plaintext logging, confirmed the optimized DEX omits those strings, disabled all app-data backup/device transfer, enabled screenshot/overlay protection, pinned the Gradle wrapper and dependency checksums, and split unprivileged compilation from the protected no-source-checkout signing job
- Release smoke test: an isolated two-day throwaway certificate produced five APKs; all five passed Android signature verification with v2/v3 and contained no forbidden Internet, Wi-Fi, microphone, media-library, or external-storage permission. The throwaway key and APKs were deleted and are not release artifacts.
- Emulator smoke test: clean install and cold launch succeeded; the activity remained resumed; permission onboarding, Public Lobby, username change/persistence, Trusted Circle creation, organizer fingerprint, encrypted-message UI, and first invite QR rendered; no app-process fatal exception or ANR was observed
- Physical-device BLE verification on an Android 16 ARM64 phone: permissions were accepted, the BLE engine reported a successful start, GATT advertising started, MTU 517 was negotiated with a nearby peer, and inbound BLE packets were observed
- BLE stability hardening: identified peers deterministically elect one GATT client instead of opening mirrored links, and every client disconnect (including Android GATT status 133) clears stale tracker state before a bounded retry
- One-way-link diagnosis in 0.4.3: while BitChat and MeshAid were being tested simultaneously, Android continued reporting a live MeshAid connection and successful RSSI reads but delivered no inbound GATT notifications; restarting only the MeshAid process negotiated a fresh subscription and restored Public, Direct, and Circle reception
- Automatic receive recovery in 0.4.3: the BLE tracker now timestamps real inbound packets independently of RSSI; after four missed 30-second peer-announcement intervals, it replaces only the receive-silent client link so the scanner can reconnect without clearing profile, circle, or message data
- Direct messages: reachable peers appear in a dedicated tab; messages use an established peer-specific Noise session plus a signed inner envelope bound to the intended peer ID; first-send waits for the handshake; public posts expose a Message action; signed fingerprints and unverified-identity warnings are visible
- Direct-message reliability hardening in 0.4.0: the UI observes live encrypted-session state and performs two bounded forced Noise-handshake restarts before reporting that a session could not be established
- Direct-message root-cause diagnosis in 0.4.1: a live physical-device log captured `Failed to encode private message with TLV`; MeshAid's signed inner envelope exceeded the inherited one-byte/255-byte content field, so the transport silently sent nothing even though Noise was established
- Direct-message framing fix in 0.4.1: MeshAid signed envelopes use a dedicated Noise payload with versioned 16-bit message-ID and 32-bit content lengths on both local transport implementations; tests round-trip a 2,009-character signed-envelope-shaped payload and reject truncated/oversized frames
- Public Lobby flood controls in 0.4.1: 280-Unicode-character UI/protocol limit, visible five-second local send cooldown, two-second per-session-identity receive spacing, six accepted posts per 30 seconds, and same-content suppression for 60 seconds
- Post-validation feedback fix in 0.4.1: the active mesh delegate is now owned by the MeshAid UI rather than the inherited chat UI, preventing rejected revoked/old-epoch packets from triggering its pre-validation vibration/notification path
- QR completion fix in 0.4.1: offer/request/welcome verification and encrypted storage run on an I/O dispatcher with a visible processing overlay; request and welcome scans close the scanner, so the joining device no longer lands on an empty final page
- Revocation-state fix in 0.4.2: the admin broadcasts a signed epoch-reset notice when rotating a key and again when creating a rejoin invite; old members authenticate it with the saved admin key, delete the obsolete circle key/messages/pending state, and see a persistent `REJOIN REQUIRED` notice
- Missed-reset recovery in 0.4.2: `MESHAIDQR2` offers, requests, encrypted welcomes, and pending admissions are bound to the circle epoch; scanning a signed newer-epoch invite safely replaces ghost membership, while same/older epochs and changed organizer keys are rejected
- Multi-reset hardening in 0.4.2: the minimal revoked-circle tombstone can authenticate later higher-epoch reset notices even after the old group key has been deleted, preventing a delayed intermediate-epoch invite from silently restoring stale access
- Rejoin regression coverage exercises epoch-1 admission, epoch-2 reset notification, stale-membership replacement, full epoch-2 re-admission, and rejection of a delayed epoch-1 invite
- QR admission hardening in 0.4.0: re-scanning the same offer resumes the same pending signing/agreement keys, already-admitted signing keys cannot be approved twice, and an organizer sees a same-display-name fingerprint warning before approving a distinct identity
- Newcomer history policy in 0.4.0: the official client rejects public messages older than its current session and circle messages older than the local member's admission timestamp
- Organizer revocation in 0.4.0: revoking a member advances the epoch, rotates the 256-bit group key, invalidates old pending admissions, and resets current-epoch membership to the organizer so retained members can be re-invited
- Physical-device 0.3.0 UI verification on the Android 16 ARM64 phone: upgrade install succeeded without clearing app data, three reachable peers rendered in the Direct tab, encrypted-session state and fingerprints rendered, and no app-process fatal exception or ANR was observed
- Namespace-isolation fix in 0.3.1: BLE service UUID `77656E16-367C-4218-9707-B0E470A692D8`, characteristic UUID `11746BC1-29E2-4EF7-B4A1-D7B5CBAE08DE`, Wi-Fi Aware service `meshaid-v1`; none reuse the upstream BitChat discovery namespace
- Physical-device 0.3.1 isolation verification: upgrade install succeeded, the new GATT service advertised successfully, raw stale GATT links from the previous run never subscribed, and the UI reported **0 mesh peers** instead of treating three nearby BitChat/legacy peers as MeshAid peers
- First invite QR explicitly states that it expires in five minutes and contains no circle key
- Emulator 0.4.0 verification: clean install and cold launch succeeded; the Public Lobby, Circles tab, existing-circle view, and organizer Manage Members dialog rendered; no app-process fatal exception or ANR was observed
- Physical-device 0.4.1 verification on the Android 16 ARM64 phone: upgrade installation preserved app data, package manager reported versionCode 8/versionName 0.4.1, cold launch produced a live app process, no fatal exception/ANR was observed, and the legacy `ChatViewModel` delegate did not initialize on the normal MeshAid launch path
- Physical-device 0.4.2 migration smoke test: upgrade installation preserved the existing on-device circle/profile state, package manager reported versionCode 9/versionName 0.4.2, cold launch succeeded, and no storage migration failure, fatal exception, or ANR was observed
- Physical-device 0.4.3 verification: upgrade installation preserved nickname, circle membership, approved-device state, and stored Circle history; package manager reported versionCode 10/versionName 0.4.3; the app negotiated MTU 517, received packets immediately, and displayed a fresh signed Public `hi` from the second phone at 03:41. During the preceding clean-link reproduction, the same two phones also displayed a new Noise-encrypted Direct message and a new encrypted Trusted Circle message; the transport logged the Direct message as the dedicated `MESAID_MESSAGE` Noise payload

Universal APK SHA-256:

`D857FA522CC28CF52EEBF1168502B7536AFF50130B285E0B6734229611BC4932`

ARM64 APK SHA-256:

`B70990839699290AF936CBC9C4E9AB36802C1255717CB93C7533E455FBC6DC16`

Debug certificate SHA-256:

`7717fdcae8ec33afe147a29ce799e991bac1737b83b79162d069aa52a0949d0c`

## Release blockers and verification gaps

- `lintDebug` was not rerun for 0.4.3. The prior inherited report contained **441 errors, 287 warnings, and 20 hints**, so the project remains **not lint-clean** and this is a release blocker.
- Radio isolation makes 0.4.3 incompatible with MeshAid 0.3.0 and older. Direct messages require both endpoints to run 0.4.1 or newer, and the epoch-aware rejoin workflow requires 0.4.2 or newer on every participating device. A sustained exchange with both owned test phones upgraded to 0.4.3, followed by a three-phone multi-hop relay test, is still required.
- No independent security audit, fuzzing campaign, RF metadata analysis, reproducible-release check, or adversarial field exercise has been performed.
- Trusted Circles still lack forward secrecy and post-compromise security. Revocation is deliberately disruptive: it resets the new epoch to the organizer, requires re-inviting every retained member, and cannot stop revoked devices communicating within their abandoned old epoch.
- The official-client newcomer history gate is not cryptographic backward secrecy: a modified client holding the current epoch key and retained ciphertext might decrypt earlier messages from that epoch.
- Direct-message confidentiality depends on the inherited Noise session implementation, signed aliases remain unverified real-world identities, history is process-memory-only, and the MeshAid UI does not yet show authenticated delivery/read state. The exact 255-byte framing failure is fixed, regression-tested, and now verified in a two-phone send/receive check.
- Public Lobby flood controls are per local process/session identity and are not Sybil resistance; multiple devices, identity rotation, or modified clients can bypass them and can still consume receiver radio/battery resources.
- QR idempotency, same-name warnings, revocation/key rotation, and post-revocation re-invitation still require an adversarial multi-phone field exercise.
- Signed reset delivery is best effort. An offline device can temporarily retain a ghost view and communicate only inside its abandoned old epoch until it receives a reset or scans a newer signed invite; the 0.4.2 fallback logic is unit-tested but still needs the user's two-phone field reproduction.
- The upstream Nostr/Tor/geohash implementation remains in the source and debug binary but is not initialized or exposed by MeshAid; manifest merging removes its network permissions. A production hardening pass should delete that unused code and its dependencies.
- The APK uses the standard Android debug key. It must not be distributed as a production release.

## Conclusion

This artifact is suitable for controlled development and multi-phone field testing. It is **not approved for high-risk or protest deployment** until the checks in `SECURITY.md` are completed.
