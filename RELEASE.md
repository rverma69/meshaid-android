# MeshAid public-beta release process

This process deliberately separates source publication, release signing, and GitHub release creation. The standard Android debug key must never be used for a public release.

## 1. Create and protect the project

1. Create a new GitHub repository for MeshAid; do not push to the upstream Bitchat remote.
2. Keep the upstream repository as a read-only remote named `upstream` and use your new repository as `origin`.
3. Make the default branch `main`, require pull-request/status checks, enable Dependabot alerts, and enable private vulnerability reporting.
4. Create a GitHub environment named `release`, restrict it to version tags, and require a maintainer's approval before its secrets are exposed.

## 2. Generate the permanent signing key offline

Generate this once, outside the repository and outside cloud-synced folders. Use strong unique passwords and validity of at least 25 years.

```powershell
keytool -genkeypair -v `
  -keystore D:\secure\meshaid-release.jks `
  -alias meshaid `
  -keyalg RSA `
  -keysize 4096 `
  -validity 10000
```

Store two encrypted offline backups in separate physical locations. Losing this key prevents existing sideloaded installations from accepting future updates; leaking it lets an attacker sign a malicious update. Never commit or upload the raw keystore as a release asset.

## 3. Configure GitHub release secrets

In **Settings > Environments > release**, add:

- `MESHAID_KEYSTORE_BASE64`
- `MESHAID_KEYSTORE_PASSWORD`
- `MESHAID_KEY_ALIAS`
- `MESHAID_KEY_PASSWORD`

Create the base64 value locally without printing it into build logs:

```powershell
[Convert]::ToBase64String(
  [IO.File]::ReadAllBytes('D:\secure\meshaid-release.jks')
) | Set-Clipboard
```

Base64 is transport encoding, not encryption; GitHub's protected environment and secrets access controls provide the protection. Limit environment access and required reviewers.

## 4. Prepare the version

1. Update `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Update `CHANGELOG.md`, `RELEASE_NOTES.md`, `SECURITY.md`, and the build report.
3. Run unit tests, debug assembly, a release/minification build with a non-production test key, and physical-device tests.
4. Confirm the universal APK manifest contains no Internet, Wi-Fi, microphone, media-library, or external-storage permission.
5. Commit the exact source that will be tagged.

## 5. Tag and publish

Create an annotated version tag that exactly matches `versionName`:

```powershell
git tag -a v0.4.3 -m "MeshAid 0.4.3 public beta"
git push origin main
git push origin v0.4.3
```

The tag triggers `.github/workflows/release.yml`. The first job has read-only permissions and no signing secrets; it runs tests and builds five unsigned APKs. The protected `release` job does not check out or execute repository source. It downloads that handoff, signs it with the environment keystore, removes the restored key, verifies signatures and permissions, creates SHA-256 checksums and provenance attestations, and publishes a prerelease.

All GitHub Actions are pinned to immutable commits. The Gradle distribution and resolved dependency artifacts are checksum-verified. When updating an action or dependency, review the upstream change and update the corresponding pin deliberately.

## 6. Verify independently

After the workflow completes:

1. Download an APK and checksum file from GitHub Releases on a different machine.
2. Verify the SHA-256 digest and GitHub attestation.
3. Verify the APK signing-certificate SHA-256 fingerprint with Android `apksigner` and publish that fingerprint in the release notes.
4. Install on clean devices and test Public, Direct, Circle admission/revocation/rejoin, background behavior, and upgrade from the prior production-signed release.
5. Keep the release marked **prerelease** while MeshAid remains unaudited.

Debug-signed 0.4.3 installations cannot upgrade in place to the first production-signed build. Testers must uninstall the debug app first, which deletes its local data and Circle keys.
