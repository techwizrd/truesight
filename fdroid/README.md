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
   checks the public certificate and private-key password, then creates an
   encrypted backup in `~/Dropbox/Truesight Signing Backups`. It prompts twice
   for a separate backup passphrase and decrypt-checks the saved file before
   asking you to confirm a GitHub upload. Secrets go to GitHub through `gh`
   stdin; the helper never starts or publishes a release.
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
   After GitHub publication, enable the workflow's `public_reference` input to
   download without authentication and retain `Binaries` for F-Droid's own
   upstream download and verification, in addition to the independent comparison.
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


## Local signing backup and recovery

Install GnuPG (`gpg` and `gpgconf`) and a JDK providing `keytool`. The helper uses
an isolated temporary GnuPG home, leaves your original keystore in place, and
never writes a plaintext copy of it or passwords to disk. Backup filenames are
unique; existing backups are not overwritten. The backup directory is private
(mode 700), and each encrypted archive is mode 600. Backups inside the source
repository or through a symlinked destination directory are rejected.

To verify the key and create a backup without contacting GitHub:

```bash
python3 scripts/upload_signing_secrets.py --backup-only
```

The default location is `~/Dropbox/Truesight Signing Backups`. Choose a different
private location with `--backup-dir /absolute/path/to/private-backups`. An existing
destination must be owned by you with permissions 700; the helper does not change
permissions on existing folders. When run without `--backup-only`, a verified
backup is required before any signing-secret upload. Cancelling the upload keeps
the completed backup.

Each `.tar.gpg` archive contains the original keystore as `release-keystore.jks`,
the alias/public certificate fingerprint/original location in `metadata.json`,
and recovery notes. Keep the **backup passphrase, keystore password, and private-key
password** in your password manager; passwords are deliberately excluded from
the archive. The helper verifies the local encrypted file, not Dropbox's sync
status. Confirm Dropbox has finished syncing and retain a separate offline copy
of the encrypted archive for recovery if the Dropbox account becomes unavailable.

To restore, substitute the exact backup filename printed by the helper:

```bash
umask 077
restore_dir="$HOME/Truesight Signing Recovery"
mkdir -m 700 "$restore_dir"
gpg --output "$restore_dir/backup.tar" --decrypt "$HOME/Dropbox/Truesight Signing Backups/REPLACE-WITH-BACKUP-FILENAME.tar.gpg" &&
  tar --no-same-owner --no-same-permissions -xf "$restore_dir/backup.tar" -C "$restore_dir"
keytool -list -v -keystore "$restore_dir/release-keystore.jks" -alias truesight-release
```

Only extract after GnuPG exits successfully. The recovery directory must be new;
use another name if it already exists. It contains the decrypted archive and recovered keystore,
protected by local permissions, so keep it private and remove it when recovery
is finished. Compare the displayed SHA-256 certificate fingerprint with
`config/release/signing-certificate.sha256`. If you used a custom alias, use the
alias in `metadata.json` for both `keytool` and `TRUESIGHT_KEY_ALIAS` when signing.

## Cutting a manual release

These commands prepare a draft with the same reproducibility checks as CI. They
do not create or move tags and do not publish anything. Use a clean checkout of
an existing, approved release tag; `v0.1.1` is the example below. The tagged source
must include the release scripts. Install Java 21, Android platform 36/build tools
35.0.0, and the Android SDK environment used by the project. Authenticate `gh`
only when ready to create the GitHub draft.

1. Validate and warm dependencies before the offline signing step:

   ```bash
   RELEASE_TAG=v0.1.1 python3 scripts/check_release.py --publish
   ./gradlew lintAll testDebugUnitTest :shared:test :app:assembleRelease :app:bundleRelease
   python3 -m venv /tmp/truesight-manual-release-tools
   /tmp/truesight-manual-release-tools/bin/pip install --require-hashes -r config/release/reproducibility-requirements.txt
   export PATH="/tmp/truesight-manual-release-tools/bin:$PATH"
   ```

2. Build two independent unsigned APKs and compare them. Use new build output
   directories on reruns; do not reuse previous evidence:

   ```bash
   python3 scripts/rebuild_release.py --output dist/manual-v0.1.1/unsigned-a
   python3 scripts/rebuild_release.py --output dist/manual-v0.1.1/unsigned-b
   python3 scripts/check_reproducibility.py dist/manual-v0.1.1/unsigned-a/app-release-unsigned.apk dist/manual-v0.1.1/unsigned-b/app-release-unsigned.apk --build-manifests dist/manual-v0.1.1/unsigned-a/environment.json dist/manual-v0.1.1/unsigned-b/environment.json --report dist/releases/v0.1.1/reproducibility.json
   cp dist/manual-v0.1.1/unsigned-a/environment.json dist/releases/v0.1.1/build-a.json
   cp dist/manual-v0.1.1/unsigned-b/environment.json dist/releases/v0.1.1/build-b.json
   ```

3. Sign with your original verified keystore (or the restored copy). The script
   prompts privately for keystore/key passwords and verifies the APK and AAB:

   ```bash
   TRUESIGHT_KEYSTORE="$HOME/Dropbox/PGP/release-keystore.jks" bash scripts/sign_release.sh
   python3 scripts/check_reproducibility.py dist/releases/v0.1.1/app-release.apk dist/manual-v0.1.1/unsigned-a/app-release-unsigned.apk --signed --report dist/releases/v0.1.1/signed-reproducibility.json
   (cd dist/releases/v0.1.1 && sha256sum -c SHA256SUMS)
   ```

   Use the copies under `dist/releases/v0.1.1/` for distribution; later unsigned
   Gradle builds can replace files under `app/build/`. The backup encryption
   passphrase is only needed when restoring; signing uses the keystore/key passwords.

4. After all checks pass, create or update a **draft**. This command rejects
   dirty source, moved tags, mismatched certificates, and published releases:

   ```bash
   python3 scripts/draft_release.py --tag v0.1.1 --artifacts dist/releases/v0.1.1
   ```

5. Run the F-Droid rebuild/signature-copy check described above, review the final
   signed app and asset provenance, and leave the release as a draft until the
   separate publication decision. A local signed build alone does not establish
   reproducibility in F-Droid's environment.

## Tooling fixes after an immutable app tag

The F-Droid workflow checks out the app at the requested tag and orchestration
at the workflow commit in a separate ignored directory. Source identity,
certificate checks, and APK comparison remain bound to the app tag; the report
also records the orchestration commit and configuration hash. This lets us fix
build infrastructure without moving a release tag or changing the signed APK.
The official `gradlew-fdroid` launcher is pinned independently from fdroidserver,
so its maintained Gradle transparency-log checks can support the source's pinned
Gradle version. No checksum checks are disabled.

The temporary F-Droid checkout records the imported recipe in Git using the
tagged app commit's timestamp. This gives F-Droid valid recipe history when it
sets `SOURCE_DATE_EPOCH` before cloning the app. The report records that timestamp;
the upstream app tag and source are unchanged.

The recipe comes from the orchestration checkout, with both the original tagged
recipe hash and the effective recipe hash recorded. For v0.1.1, its prebuild and
postbuild commands temporarily move Git metadata outside the app checkout and
restore it after compilation. This matches upstream's clean source snapshot and
AGP's generated VCS metadata. No source files or APK contents are rewritten, and
the restored checkout must still match the immutable app commit before signature
copying can pass. Submit the current recipe with these commands to F-Droid.
