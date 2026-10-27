# F-Droid Submission Notes

This directory stores metadata and submission notes for publishing Truesight to F-Droid.

## Files

- `org.sarkhel.truesight.yml`: metadata file to submit in `fdroiddata/metadata/`.

## Local pre-submission checklist

1. Confirm release tag and app version values match:
   - `app/build.gradle.kts` (`versionName`, `versionCode`)
   - `fdroid/org.sarkhel.truesight.yml` (`CurrentVersion`, `CurrentVersionCode`, latest `Builds` entry)
2. Verify Android build from source:
   - `./gradlew :app:assembleRelease`
3. Verify tests and lint:
   - `./gradlew lintAll testDebugUnitTest :shared:test`
4. Ensure release tag exists and points to the exact build commit:
   - `git tag --list 'v*'`

## F-Droid merge request checklist

1. Fork `https://gitlab.com/fdroid/fdroiddata`.
2. Create `metadata/org.sarkhel.truesight.yml` using this repository copy.
3. Run in your `fdroiddata` clone:
   - `fdroid readmeta`
   - `fdroid lint org.sarkhel.truesight`
   - `fdroid build -v -l org.sarkhel.truesight`
4. Open merge request to `fdroiddata` with build logs.

## Shared signing identity (required for this release)

The owner requires updates to work across Google Play, F-Droid, and GitHub.
Do not submit the current recipe for ordinary independent F-Droid signing.

1. Inspect the existing keystore locally (never send passwords or private keys):

   ```bash
   keytool -list -v -keystore ~/Dropbox/PGP/release-keystore.jks -alias truesight-release
   ```

2. Record and independently verify the signing certificate SHA-256 fingerprint.
   Keep encrypted backups of the keystore and recovery information separately.
3. Enroll Play App Signing using this existing app-signing key rather than a new
   Google-generated app-signing key. Follow Play Console's key-import procedure.
   Keep the upload key distinct if desired; it does not determine APK identity.
4. After the unsigned checks pass, run `bash scripts/sign_release.sh` in your own
   trusted terminal. It prompts privately, uses the existing key, builds offline,
   verifies both artifacts against the confirmed certificate, saves copies under
   `dist/releases/v0.1.1/`, and publishes nothing. Ordinary unsigned builds can
   replace Gradle outputs; use the verified distribution copies for uploads.
   Configure local builds through `TRUESIGHT_KEYSTORE` (absolute path),
   `TRUESIGHT_KEY_ALIAS`, `TRUESIGHT_STORE_PASSWORD`, and `TRUESIGHT_KEY_PASSWORD`.
   Read passwords privately into environment variables; do not put them in command
   history, Git, Gradle properties, logs, or this document.
5. For CI, configure a protected `release` environment with required reviewers.
   Add the corresponding secrets and `TRUESIGHT_KEYSTORE_BASE64`; base64 is an
   encoding, not encryption. Set the public environment variable
   `TRUESIGHT_SIGNING_SHA256` to the expected certificate fingerprint.
6. Build an upstream signed APK from the exact immutable tag. Verify with
   `python3 scripts/verify_artifacts.py` (the expected fingerprint must be in the
   environment). Compare the APK certificate with Play's app-signing certificate.
7. Add `Binaries` pointing at the stable upstream APK URL and
   `AllowedAPKSigningKeys` containing the normalized certificate fingerprint to
   the F-Droid recipe. Use `scripts/configure_fdroid_signing.py` to do this only
   after the certificate is confirmed. Test byte-for-byte reproducibility and
   signature copying with F-Droid; ordinary successful Gradle assembly is not
   proof of reproducibility. Fix discrepancies before publishing anywhere.
8. Test actual cross-store updates on a device. Do not rotate signing keys or
   enable a Play key upgrade without evaluating compatibility with F-Droid and
   older supported Android versions.

The `Prepare signed release` workflow builds artifacts for review; it does not
publish a release, upload to Play, or create/move tags. The old automatic debug
and unsigned-APK publication jobs have been removed.

## Policy and store checklist

- Choose a public support email, update the bundled privacy policy, and run
  `python3 scripts/render_privacy.py`.
- Enable GitHub Pages with GitHub Actions as the source, then run the manual
  `Publish privacy policy` workflow after reviewing the policy.
- Review the actual network flows against Play Data Safety guidance. Local mode
  sends nothing. Opt-in resolution sends URL paths/queries, the source IP, and a
  basic user agent to the named services. Assess user-initiated transfers and
  ephemeral-processing rules rather than copying a blanket “no data” answer.
- Declare no ads, no account/login requirement, and no account deletion flow
  (the app has no accounts). Complete content rating and target audience honestly.
- Verify developer enrollment status; Google-account age is not Play developer
  account age. A new personal enrollment generally requires the closed-test gate.
- Confirm icon-creator licensing and capture screenshots from the final release.
- Run all checks, including device and accessibility checks, before tagging.

Sources: [F-Droid reproducible builds](https://f-droid.org/docs/Reproducible_Builds/),
[Play app signing](https://support.google.com/googleplay/android-developer/answer/9842756),
[Data Safety](https://support.google.com/googleplay/android-developer/answer/10787469).
