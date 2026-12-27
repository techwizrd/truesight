# Truesight Roadmap

Android 0.1.3 is being prepared for F-Droid and Google Play. The product priorities
are privacy by default, fast local cleaning, understandable controls, and useful
links that retain their access and application semantics. iOS distribution is a
separate milestone.

## Verification baseline (2026-10-17)

- Strict Gradle dependency verification, lint, 17 Android unit tests, 45 shared
  unit tests, release APK assembly, and release AAB assembly pass locally.
- Four instrumentation tests pass on Android 16 / API 36, both at normal sizing
  and with 200% text in landscape. These cover settings toggle semantics,
  cross-instance settings persistence/versioning, and long-link overlay actions.
- A minified release was installed with a temporary test signature and its UI
  inspected. Store screenshots were captured with example.com links.
- Artifact checks pass package/version identity, non-debuggable release state,
  APK ZIP alignment, and 16 KB ELF load-segment alignment in APK and AAB.
  The local emulator uses 4 KB pages; 16 KB runtime testing remains open.
- F-Droid `readmeta` and `lint org.sarkhel.truesight` pass using fdroidserver
  2.4.5 and the official fdroiddata category definitions. A reproducible build
  from the final immutable tag has not been performed.
- CI workflows are prepared but have not been run remotely for these changes.
- Nothing has been published, uploaded to a store, or tagged by this work.

## 0. Confirmed release decisions

- [x] Use permanent application ID `org.sarkhel.truesight`. Neither this ID nor
  the earlier `com.truesight.truesight` ID has been published.
- [x] Set Android `versionName` to `0.1.1` and `versionCode` to 2.
- [x] Require compatible signatures for updates across Play, F-Droid, and GitHub.
- [x] Identify the existing release keystore and alias locally. The owner
  verified certificate SHA-256:
  `7055b13c83fa696ed73f420a69b7654824ed29ee582641feedccfbfeabc57e0c`.
  Only the public fingerprint is committed; passwords and private keys are not.
- [x] Use GitHub Pages for the public privacy policy.
- [x] Remove the fixed Twitter/X-to-Nitter rewrite; preserve original hosts.
- [x] Keep iOS packaging and distribution outside the Android release scope.
- [x] Use GitHub Issues as the public support contact for GitHub and F-Droid, as confirmed by the owner.
- [x] Confirm icon export, Google Material Symbols `undereye`, and original colors/Contour background; retain Google attribution/license. See `config/release/asset-provenance.txt`.

## 1. Privacy and link correctness — implemented

- [x] Clean locally by default, with no resolution requests or DNS lookups.
- [x] Provide an explained, persisted setting for online short-link resolution, enabled for new installations.
- [x] Restrict remote requests to HTTPS on port 443, without URL credentials.
- [x] Validate DNS answers inside the HTTP client's connection path; reject
  mixed public/private answers and unsafe IPv4/IPv6 ranges and literal addresses.
- [x] Disable implicit redirect following and validate each redirect destination.
  Stop before fetching arbitrary external landing pages. Reddit body requests
  do not silently follow redirects.
- [x] Bound an online operation to four seconds, cancel active HTTP calls,
  limit workers/queued work, and remove recursive in-flight retries.
- [x] Cancel active resolution, suppress queued requests from older preferences,
  and clear memory caches when preferences change.
- [x] Avoid bypassing a configured HTTP proxy; fall back to local cleaning.
- [x] Remove Android resolver URL/exception logging and disable cleartext traffic.
- [x] Disable Android cloud backup and document device-transfer limitations.
- [x] Preserve balanced URL punctuation, Medium Friend Link tokens, Amazon seller
  IDs, recognized signed URLs, duplicate query keys, and meaningful query bytes.
- [x] Remove overly broad generic route unwrapping and ambiguous global stripping
  rules; use bounded Google/Amazon domain matching instead of lookalike matches.
- [x] Recognize percent-encoded tracking keys while preserving retained values.
- [x] Count actual stripping operations rather than comparing different URLs.
- [x] Share persisted policy versions across store instances; invalidate stale
  main-screen requests and recheck policy changes in the overlay.
- [x] Validate schemes/credentials before Open, handle missing/restricted handlers,
  and hide sensitive clipboard previews on Android 13+.

## 2. Fast, understandable UX — implemented and follow-up

- [x] Make local cleaning the immediate default path; network work is optional.
- [x] Explain which services receive links and IP addresses when online mode is on.
- [x] Show a clear local-result fallback when online resolution is unavailable.
- [x] Use one accessible, labeled toggle per setting, with checked state,
  a minimum touch height, and wrapping labels.
- [x] Remove zero-count clutter from result summaries.
- [x] Keep Android 13 clipboard feedback from being duplicated by an app toast.
- [x] Include offline-readable privacy information and dependency notices in Settings.
- [x] Preserve visible comparison of original and cleaned links.
- [ ] Complete a human TalkBack session, keyboard navigation, RTL, display scaling,
  dark-theme, tablet/foldable, and process-recreation review on the final release.
- [ ] Test real supported online services, airplane mode, slow networks, redirects,
  and cancellation on physical devices; report unavailable services honestly.
- [ ] Profile cold start and cleaning latency, allocation, and battery use with
  realistic links before adding additional animations or online integrations.

## 3. Build, dependencies, and release tooling — implemented

- [x] Update to compatible Kotlin 2.3.21, Ktor 3.4.3, and Gradle 8.14.6.
- [x] Add cancellable OkHttp 5.3.2 transport with connection-time DNS validation.
- [x] Add the official Gradle wrapper distribution checksum.
- [x] Generate dependency checksum metadata and verify the build in strict mode.
  This bootstraps trust from configured repositories; independently review new
  upstream checksums when accepting future dependency updates.
- [x] Pin CI actions to upstream commit IDs and configure Dependabot proposals.
- [x] Build release APK and AAB in ordinary CI, check release identity/metadata,
  maintain dependency notices, and check native/ZIP alignment.
- [x] Configure emulator CI for APIs 23, 29, 33, and 36.
- [x] Replace automatic publication of debug/unsigned APKs with a manual,
  protected signing workflow that prepares artifacts for review.
- [x] Read signing credentials from environment variables; ignore keystores and
  local secret files in Git. Keep F-Droid source builds unsigned by default.
- [x] Provide `scripts/sign_release.sh` for private terminal prompts and offline
  local builds. Support `~/` and absolute paths and check paths before passwords.
- [x] Verify APK/AAB signatures against the confirmed certificate and emit checksums.
- [x] Finish the owner's real-key signing check: APK and AAB certificate checks,
  identity checks, and alignment checks passed using the existing key.
  The helper's literal-tilde issue was fixed and the successful retry confirmed.
- [x] Preserve future verified signed copies in `dist/releases/v0.1.1/`, separate
  from Gradle outputs. A subsequent unsigned packaging check replaced the first
  signed build outputs; regenerate distribution copies with the helper when
  preparing an upload. The completed real-key verification remains recorded.
- [x] Create the protected `release` environment with owner review, no administrator
  bypass, and main/version-tag deployment restrictions; set the public certificate.
- [x] Add a local helper that privately prompts, verifies the existing key, and
  uploads environment secrets using GitHub CLI stdin.
- [x] Owner uploaded all four signing secrets; names and public fingerprint verified.
- [ ] Obtain green remote CI results and test the final signed artifacts.
- [ ] Create immutable `v0.1.1` only after final review and all release gates pass.

### Coordinated tooling migration (later)

The latest AndroidX/Compose candidates require SDK 37 and AGP 9.1+. Kotlin 2.4
also produced R8 metadata incompatibility warnings with AGP 8.13.2. Keep the
compatible SDK 36 / AGP 8.13.2 / Kotlin 2.3 patch line for this release. Migrate
AGP, Gradle, KMP's Android plugin, Kotlin, AndroidX, and the SDK together in a
separate change with device and minified-release validation.

## 4. Policy, documentation, and listing assets

- [x] Correct README claims: Android is distributable; iOS adapters are preparatory.
- [x] Draft the privacy policy, bundle it for offline reading, and prepare matching
  GitHub Pages HTML with a synchronization check.
- [x] Document optional network requests, cache capacity/TTL, clipboard actions,
  no persistent history, preferences, backup, proxy behavior, and known limits.
- [x] Bundle dependency inventory and Apache/MIT/BSD notices; fail CI on stale notices.
- [x] Add English store title, short/full descriptions, version-2 release notes,
  privacy URL, 512 px icon, 1024×500 feature graphic, and phone screenshots under
  `fastlane/metadata/android/en-US/`.
- [x] Prepare a manual GitHub Pages deployment workflow, gated on removing the
  pending-contact statement from the bundled policy.
- [x] Remove the pending email placeholder, use GitHub Issues, and regenerate the hosted policy.
- [ ] Enable Pages in repository settings, publish the policy, and verify its URL.
- [x] Complete the owner-confirmed icon provenance review and retain Google attribution/license.
- [ ] Review whether tablet screenshots are appropriate and capture any needed.
- [ ] Finish Play Data Safety responses from the actual data flows and applicable
  user-initiated-transfer/ephemeral-processing rules. Do not infer “no data” from
  the absence of analytics. Supporting guidance is in `fdroid/README.md`.

## 5. F-Droid release gates

- [x] Replace the invalid old-ID `v0.1.0` recipe with Android 0.1.1 / code 2,
  select the app module, and configure the upstream binary URL and allowed key.
- [x] Validate metadata with `fdroid readmeta` and `fdroid lint` locally.
- [ ] Build the exact tagged source in F-Droid's clean environment and prove
  byte-for-byte reproducibility/signature copying from the upstream signed APK.
- [ ] Discuss whether optional Google/Reddit/Amazon integrations warrant
  `NonFreeNet`; explain that local cleaning is independently useful.
- [ ] Publish the verified upstream APK at the stable metadata URL, then submit
  the recipe to `fdroiddata` with reproducibility/build logs.
- [ ] Verify an actual cross-store update retains data and installs successfully.

## 6. Google Play release gates

- [ ] Determine whether a developer account already exists. Google-account age
  is not developer enrollment age. The owner is unsure and prefers separating
  the developer login from personal Google accounts.
- [ ] Complete developer enrollment, identity/device verification, and account
  requirements. If newly enrolled as a personal developer, plan for the applicable
  12-tester / 14-day closed-testing requirement and production-access review.
- [ ] Import the existing app-signing key into Play App Signing; do not choose an
  unrelated Google-generated app-signing key if cross-store updates are required.
  Configure the upload key separately if desired and back up recovery material.
- [ ] Upload the signed AAB to internal testing and verify installed certificate,
  functionality, crash/ANR results, and pre-launch reports.
- [ ] Complete listing, support contact, privacy URL, Data Safety, content rating,
  target audience, app-access, and advertising declarations.
- [ ] Run on a 16 KB device/emulator. Current ELF/ZIP checks pass; the local
  emulator is a 4 KB environment.
- [ ] Complete the required testing and use a staged production rollout. Monitor
  Play vitals and user reports without adding undisclosed app telemetry.

## Later milestones

- iOS: reconcile adapters with shared policy changes; add a real Xcode app and
  share extension, signing, entitlements, assets, privacy manifests, and macOS CI.
  The iOS adapter remains outside the Android security/readiness claim.
- Optional alternative front ends: reconsider only with an explicitly chosen,
  validated endpoint, understandable privacy implications, availability handling,
  and the ability to retain/open the original link.
- Expand real-world preservation/cleaning cases from user reports and maintain
  dependency and service compatibility without weakening conservative defaults.

## Release gate

Release only when the remaining contact, asset licensing, real-key signing,
physical/device/accessibility checks, published policy, store-console requirements,
and F-Droid reproducibility gates above are complete. Passing Gradle assembly or
metadata lint alone does not establish store readiness.
