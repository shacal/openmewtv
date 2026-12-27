# Maintenance and release policy

@shacal reviews changes and approves releases.

## Device evidence

Use one guide per model in `devices/<manufacturer>-<model>.md`. Include
prerequisites, installation, verification and recovery. Link it from
[DEVICES.md](DEVICES.md). Keep target checks model-specific. Test installers
with simulated ADB and document physical results separately.

## Release checklist

- [ ] Review permissions, dependencies, licenses, notices and privacy risks.
- [ ] Run regression tests and check Finnish and English on the emulator.
- [ ] Verify package IDs, increasing version codes and signer continuity.
- [ ] Check the extracted bundle, hashes and installer failure paths.
- [ ] Record real-device results for install, update, rollback, channel
      retention, playback, remote keys and wake. Mark open checks explicitly.
- [ ] Review the exact release files for private material and obtain approval.

## Rehearse on Linux or macOS

Use Node 26, JDK 21, Android SDK platform 34 and Build Tools 36.1.0,
zip, unzip and shasum. Set ANDROID_HOME. Run from a clean checkout.
The build replaces the two generated out directories.

~~~sh
npm ci --ignore-scripts --prefix tools/iptv-config
npm ci --ignore-scripts --prefix tools/xmltv
node ci/check.mjs
node ci/package.mjs rehearsal
~~~

The checks download the pinned SnakeYAML dependency when absent, verify
its hash, build without local channels and logos, and inspect both APKs.
A temporary signer produces .local/rehearsal/NON-RELEASE.zip. Never
install these packages over a real installation. Never publish them.

## First release and subsequent tags

1. Confirm rights for the project name, banner, dependencies and data
   sources. Keep proprietary analysis material and private assets outside
   the public tree. Verify the license and third-party notices. Credit
   authors and testers in CONTRIBUTORS.md with permission.
2. Before the first public push, preserve a private Git bundle and verify
   restoration. Review the intended tree from a clean export. Create one
   root commit with that exact tree, re-run the checks and review the diff.
   After approval, replace main using an explicit lease on its reviewed
   remote SHA. Check all remaining refs, artifacts, runs, issues and caches
   before changing visibility. History rewriting cannot revoke access to
   old commits. Keep backups private. Use normal PRs for later releases.
3. Enable private security reports when available. Protect main and version
   tags. Restrict the release environment to reviewed releases. Configure
   RELEASE_KEYSTORE_BASE64 and RELEASE_PASSWORD as environment secrets and
   RELEASE_CERT_SHA256 as the expected 64-character hex certificate digest.
   Use one dedicated key with matching key and store passwords. Keep a
   separate offline backup. Confirm signer continuity before upgrading.
4. Set both manifests to the same stable X.Y.Z and increment version codes.
   Tag the approved main tip vX.Y.Z. GitHub Actions only signs a new
   protected version tag at the main tip. Review the generated draft,
   contributor credits, checksums, release notes, device results and known
   issues before manually publishing. No automatic publication.

## Source availability

Distribute openmewtv-source.zip alongside both APKs at the same download
location, with equivalent access at no extra charge. The archive contains
the exact Git tree used for the build, excluding local analysis tools and
unused branding, plus the pinned SnakeYAML source JAR. Keep it available
for as long as you distribute the binaries. Verify that a clean extraction
can rebuild both packages. Signing keys remain private. Device manufacturers
distributing modified versions must assess GPLv3 installation information
requirements separately.

## Offline signing on macOS for 1.0.0

Use a clean local main checkout with the reviewed tag v1.0.0 at HEAD.
Before disconnecting, verify the artifact digest against the successful
main push run for that full commit SHA. Extract its ZIP into a directory
named unsigned-tv-<full SHA>, preserving app/out/unsigned.apk and
iptv-input/out/unsigned.apk. The directory name and APK metadata alone
cannot authenticate a download.

Use Node 26, a JDK and Android SDK Build Tools 36.1.0. Cache the pinned
SnakeYAML source JAR at .local/deps/snakeyaml-2.6-sources.jar beforehand.
Keep the single-key keystore and its matching password file outside the
checkout with owner-only access. Supply the trusted certificate SHA-256
as 64 hex digits from an independent record.

~~~sh
node ci/package.mjs offline \
  --input-dir "$HOME/Downloads/unsigned-tv-$(git rev-parse HEAD)" \
  --keystore "$KEYSTORE_PATH" --password-file "$PASSWORD_FILE" \
  --cert-sha256 "$EXPECTED_CERT_SHA256"
(cd .local/offline && shasum -a 256 -c SHA256SUMS)
~~~

The command checks both package identities, versions and signing certificates.
It requires a new .local/offline directory and leaves the signed pair, bundle,
source archive and checksums there for review. It does not publish anything.
