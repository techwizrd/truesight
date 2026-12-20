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
   The local helper can upload the four environment secrets without placing
   passwords in chat, command arguments, or local files:

   ```bash
   python3 scripts/upload_signing_secrets.py
   ```

   Run it yourself in a terminal after `gh auth login`. It defaults to the
   existing `~/Dropbox/PGP/release-keystore.jks` and `truesight-release` alias,
   checks the public certificate and private-key password before any upload,
   then asks you to type the destination repository/environment. Secrets go to
   GitHub through `gh` stdin; the helper never starts or publishes a release.
   Rerunning replaces only the four named signing secrets and the public
   fingerprint variable. If an upload fails midway, rerun to complete setup.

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

The `Prepare draft release` workflow builds two independent unsigned APKs,
requires a byte-for-byte match, signs and verifies the APK/AAB, and creates or
refreshes a **draft** GitHub Release. It never publishes, uploads to Play, or
creates/moves tags. It refuses to modify a published release. The stable APK
asset name is `app-release.apk`, matching `Binaries` in the F-Droid recipe.

## Draft and reproducibility workflow

1. Commit the complete release source, including these workflows, and finish the
   contact and asset-license gates. Merge the workflow changes into the default
   branch before tagging (GitHub restricts release creation when tag workflow
   files differ from the default branch). Configure the protected `release` environment
   and signing secrets described above. `python3 scripts/check_release.py --publish`
   must pass before signing; this does not publish anything.
2. Create the immutable matching version tag only after final validation. Run
   **Prepare draft release** from Actions, supplying that existing tag. Two jobs
   build fresh source snapshots with Gradle build caches disabled. Build tools
   are pinned in both Gradle modules and `config/release/reproducibility.json`.
   Release jobs use Java 21, matching the pinned F-Droid image's Java major.
   JDK details, source commit, dependency-verification hash, APK hashes, and dirty
   source status are recorded in `build-a.json` and `build-b.json`.
3. Review the draft's APK, AAB, `SHA256SUMS`, `reproducibility.json`, and
   `signed-reproducibility.json`. The latter verifies the signed APK against the
   reproduced unsigned APK using hash-pinned `apksigcopier` and the expected
   certificate. ZIP content similarity alone is never accepted as a pass.
4. Run **Verify F-Droid reproducibility** for the same tag. It can download the
   APK from an authenticated draft, then builds the recipe using digest-pinned
   official F-Droid infrastructure and pinned `fdroidserver`/`fdroiddata` commits.
   The container receives no signing keys, GitHub token, or Docker socket.
   Because draft downloads are private, the local recipe copy omits only the
   `Binaries` transport field; the build instructions and allowed signing keys
   are unchanged. The signed APK is verified against the result separately.
5. Download that workflow's `fdroid-reproducibility-<tag>` artifact. A successful
   `fdroid-reproducibility.json` binds the source commit, APK hashes, recipe
   hashes, and F-Droid environment revisions. Failure logs are retained; a failed
   check must not be treated as F-Droid compatibility. Inspect differences with
   `diffoscope` rather than normalizing away build differences.
6. After both checks pass and the final signed APK is tested, manually publish
   the GitHub draft. Its public APK URL then becomes available to F-Droid's
   normal `Binaries` verification. Submit the **unmodified** recipe and the
   reproducibility logs to `fdroiddata`. A GitHub check is not F-Droid acceptance.

Local unsigned reproducibility checks (no signing credentials required):

```bash
python3 scripts/rebuild_release.py --output dist/repro-a
python3 scripts/rebuild_release.py --output dist/repro-b
python3 scripts/check_reproducibility.py dist/repro-a/app-release-unsigned.apk dist/repro-b/app-release-unsigned.apk --report dist/reproducibility.json
```

Use new output directories for each run; scripts do not overwrite previous
build evidence. Local snapshots include uncommitted source changes and mark
that fact in their manifests. Release drafts require clean tagged-source
manifests. Install the comparison tools in a virtual environment with
`pip install --require-hashes -r config/release/reproducibility-requirements.txt`.
Given a signed release and an independent F-Droid unsigned APK, verify with:

```bash
python3 scripts/check_reproducibility.py app-release.apk fdroid-unsigned.apk --signed --report fdroid-reproducibility.json
```

The fully automated F-Droid check can also run locally with Docker:

```bash
python3 scripts/fdroid_rebuild.py --tag v0.1.1 --signed-apk dist/releases/v0.1.1/app-release.apk --output dist/fdroid-v0.1.1
```

Update the official image digest and F-Droid source commits in
`config/release/reproducibility.json` deliberately and rerun validation when
updating the build environment. Do not substitute a mutable image tag.

## Policy and store checklist

- GitHub Issues is the public support contact for GitHub and F-Droid. Keep the
  bundled privacy policy synchronized with `python3 scripts/render_privacy.py`.
  Play-specific contact requirements remain outside this release.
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
