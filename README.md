# Truesight

[![CI](https://img.shields.io/github/actions/workflow/status/techwizrd/truesight/ci.yml?branch=main&label=CI)](https://github.com/techwizrd/truesight/actions/workflows/ci.yml)
[![License](https://img.shields.io/github/license/techwizrd/truesight?branch=main&v=1)](LICENSE)
[![Kotlin](https://img.shields.io/badge/Kotlin-Multiplatform-7F52FF?logo=kotlin)](https://kotlinlang.org/docs/multiplatform.html)
[![Android](https://img.shields.io/badge/Android-Jetpack%20Compose-3DDC84?logo=android)](https://developer.android.com/jetpack/compose)

Privacy-focused Android link cleaner, powered by a Kotlin Multiplatform shared core.
The iOS directory contains integration adapters; an installable iOS app is not yet available.

Truesight takes messy shared links, unwraps redirect layers, strips tracking parameters, and gives fast actions to copy/share/open the clean URL.

## Why Truesight

- Reduce link tracking clutter before sharing links with others.
- Keep links readable and easier to trust.
- Use one cleaner engine across Android and iOS.
- Customize behavior by domain and tracking source.

## Example

Input:

```text
https://www.google.com/url?q=https%3A%2F%2Fexample.com%2Farticle%3Futm_source%3Dnewsletter%26id%3D42&sa=D
```

Output:

```text
https://example.com/article?id=42
```

## Features

- Extracts the first URL from pasted/shared text.
- Unwraps common redirect wrappers (Google, Reddit, Facebook, Amazon, AMP cache variants).
- Online resolution is enabled for new installations and can be disabled in Settings. It resolves supported short links (`share.google.com`, `share.google`, Reddit, `amzn.to`, `a.co`) through intermediate domains, including advertising domains, before sanitization. Android can also identify site software from destination homepages when a known cleanup rule needs it.
- Removes tracking query params (`utm_*`, click IDs, ad campaign params, host-specific trackers).
- Reddit-aware behavior:
  - resolves short/share links to canonical comment permalinks
  - preserves Reddit permalinks for self/internal media posts
  - keeps the post selected and checks its external destination only when you choose “Linked page”
- Offers the same choice for Hacker News and Lobsters stories and Bluesky external link cards. With online checks enabled, only public post metadata is needed to discover these links. Comments, quoted posts, and links in arbitrary text are ignored.
- Domain-aware stripping for Amazon, Instagram, Medium, Reddit, Zillow, Redfin, and more.
- Turn off **Online checks** for local cleaning. Embedded redirects and tracking parameters can still be removed. Turning checks back on restores your choices, even after a restart.
- Control **Follow redirects**, **Check site homepages** and **Find linked pages** separately. Service pages let you customize individual rules, including Reddit redirects and post lookups independently.
- Android share-overlay for one-step cleaning from other apps.
- Per-domain and per-vendor policy controls in Settings.

Under **Settings → Ad tracking vendors**, you can independently turn off
cleaning for Triple Whale, Klaviyo, Wicked Reports, HubSpot Ads, Northbeam,
HYROS and Rockerbox. All seven switches are on by default. These rules work
offline and also apply to redirect destinations without extra network requests.

## Share a link to Truesight

From another app, share the link and choose **Truesight** in Android's app picker.
Truesight shows the cleaned URL with **Share**, **Copy**, and **Open** actions.
Use **More actions** to share the original link or report a cleaning problem.
Reports can be reviewed and edited before opening a GitHub issue draft; you submit
the issue yourself. For long reports, copy the reviewed text and paste it into GitHub.

Some apps first show their own sharing menu. In X, choose **Share Post via…**
to open Android's picker. On Samsung devices, open **More** if the initial row
only shows suggested apps. Truesight does not need access to your X account.

See [X's sharing instructions](https://help.x.com/en/using-x/share-a-post).

## New Here? Start in 2 Minutes

### Prerequisites

- [Android Studio (latest stable)](https://developer.android.com/studio)
- [JDK 17](https://adoptium.net/temurin/releases/?version=17)
- Android SDK Platform 36 + Build-Tools

### First-time setup

```bash
java -version
./gradlew -v
adb version
```

Open this project in Android Studio and let Gradle sync.

If needed, set SDK path in `local.properties`:

```properties
sdk.dir=/absolute/path/to/Android/Sdk
```

### Build and run

```bash
./gradlew :app:assembleDebug
./gradlew :app:installDebug
```

### Verify locally before PR

```bash
./gradlew lintAll testDebugUnitTest :shared:test
```

## Project Structure

- `app/` - Android app (Jetpack Compose UI and platform adapters)
- `shared/` - Kotlin Multiplatform cleaner core + tests
- `iosApp/` - iOS bridge/adapters and setup notes
- `config/detekt/` - detekt rules
- `.github/workflows/ci.yml` - CI pipeline

## Architecture at a Glance

- `UrlCleanerCore` in `shared/` owns clean-link business logic.
- Android and iOS call the same shared core and supply platform-specific redirect/policy adapters.
- UI screens (`MainActivity`, `ShareOverlayActivity`) are thin layers over ViewModels + shared cleaner behavior.

## Contributing

Contributions are welcome and appreciated.

### Roadmap

See the [project roadmap](ROADMAP.md) for release priorities and ongoing
contribution areas.

### How to contribute

1. Fork and create a branch (`feat/...` or `fix/...`).
2. Make focused changes with tests when practical.
3. Run:

```bash
./gradlew lintAll testDebugUnitTest :shared:test
```

4. Open a PR with problem, solution, and verification notes.

## Helpful Links

- [iOS integration guide](iosApp/README.md)
- [Project roadmap](ROADMAP.md)
- [CI workflow](.github/workflows/ci.yml)
- [F-Droid metadata](fdroid/org.sarkhel.truesight.yml)
- [F-Droid submission notes](fdroid/README.md)
- [Kotlin Multiplatform docs](https://kotlinlang.org/docs/multiplatform.html)
- [Android Emulator setup](https://developer.android.com/studio/run/emulator)

## Release checks

```bash
python3 scripts/check_release.py
./gradlew lintAll testDebugUnitTest :shared:test :app:assembleRelease :app:bundleRelease :app:writeRuntimeDependencyInventory
python3 scripts/refresh_notices.py --check
python3 scripts/verify_artifacts.py --unsigned
./gradlew :app:connectedDebugAndroidTest
```

When dependencies change, regenerate the runtime inventory and notices, review
upstream license changes, and update Gradle verification metadata deliberately.
The checksum bootstrap records artifacts from configured repositories; review new
checksums against upstream releases before accepting updates.

For local signing and cross-store compatibility, follow [F-Droid release notes](fdroid/README.md).
Passwords and keys must stay outside Git. `bash scripts/sign_release.sh` prompts
privately in your terminal and does not publish anything.

## Privacy and release status

Tracking cleanup runs locally. Online resolution is enabled for new installations;
existing preferences are preserved. It sends the requested URL and your IP address
to supported short-link services, intermediate domains (including advertising domains),
and final destinations, without browser cookies or accounts. You can disable it in Settings. On Android,
known parameter patterns can also trigger a destination-homepage request to identify
site software. These requests omit the shared path and query. Compiled profiles
combine global/ad-network rules with Shopify discovery cleanup and Substack
article referral cleanup; identifying WordPress does not authorize deleting its
routing or plugin parameters. Homepage classifications are cached only in memory
and are not used offline. iOS uses shared local rules without homepage fetching.
Read the [privacy policy](https://techwizrd.github.io/truesight/privacy.html).

GitHub releases are prepared as drafts by the manual **Prepare draft release**
workflow. It requires two independent unsigned APKs to match and verifies the
signed APK against that rebuild before attaching installable artifacts. Run
**Verify F-Droid reproducibility** against the draft before publishing and
submitting the recipe to F-Droid. See [release instructions](fdroid/README.md)
for signing setup, checks, and remaining publication gates.

Android 0.1.5 is in release preparation. See [ROADMAP.md](ROADMAP.md) for
verified changes and remaining store, signing, and device-testing gates.

## License

Licensed under Apache License 2.0. See [`LICENSE`](LICENSE).
