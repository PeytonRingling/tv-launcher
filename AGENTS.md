# AGENTS.md: TV Launcher ("Glass Dock", com.peyton.tvlauncher)

Kotlin + Jetpack Compose home-screen app for Peyton's Hisense Google TV (D-pad only). Development version **5.6, versionCode 33**. See app/build.gradle.kts for current defaults.

## Build / test
```bash
./gradlew test                       # Robolectric unit + screenshot tests (renders to screens/, git-ignored)
./gradlew testDebugUnitTest          # same, debug variant only
node tools/check-seal.js             # phone page encryption (Seal.kt), run after changing it
./gradlew assembleRelease -Pvc=33 -Pvn=5.6   # release APK -> app/build/outputs/apk/release/app-release.apk
tools/make-testapks.sh               # regenerate git-ignored testapks/ fixtures for UpdaterE2ETest (skipped if absent)
```
Needs JDK 17+ and an Android SDK with platform 34 and build-tools 34.0.0 (`local.properties` `sdk.dir=…` or `ANDROID_HOME`).

## Hard rules
* **Never run the Android emulator.** It crashes the build box. Verify UI with Robolectric/Roborazzi renders in `screens/`.
* **Signing:** releases must be signed with `~/.android/debug.keystore`, cert SHA-256
  `65f0d4cb5041d1d60f2fbbb44d0bc73174de9ea1668be0038129630a6a4d113f`, or the TV refuses the update. Never create or commit a key.
  Overrides: `tvlauncher.*` Gradle props / `TVL_*` env vars. See RELEASING.md (including how to supply the key on a new machine).
* **Versioning:** always bump with `-Pvc/-Pvn` (versionCode must increase) and update the defaults in `app/build.gradle.kts`.
* Never commit APKs, keystores, `local.properties`, or `testapks/`.
* The repo is public: never commit personal data (home location, LAN IPs, device serials, family names, Drive links, personal
  photos). The weather location is entered on the TV as a ZIP code (Location.kt); never compile a location into the APK.
* Animations must stay smooth. Peyton is picky: the drawer slides as one solid layer over a pre-blurred background, nothing
  pops in. Don't add per-frame allocations or offscreen alpha layers on large surfaces.
* **API.Bible key** (verse of the day): never in the repo, logs, reports or a public APK. Public builds go through
  `tools/release.sh` (empty seed + key scan); the key-seeded build is `tools/build-private.sh` → `release/private/` (Drive only).
  Never commit NIV text: tests use public-domain WEB fixtures (`app/src/test/resources/apibible/`); only references ship.
* **Calendar links** are secrets too: only in `calendar_secret` prefs (excluded from both backups), never logged, never sent back to the phone page.
* The phone page encrypts both secrets with `Seal.kt`. Its code goes only in the QR code after `#`: never in the page, the printed address or logs.
* **Nothing leaves the TV unless a feature can't work without it** (Peyton's rule). A new server, field or upload needs his OK, a row in README › What leaves the TV
  and the host list in `CalendarTest.nothingElseLeavesTheTv`. All requests go through `Net.open` (Net.kt), which enforces Settings › System › Privacy. No analytics or crash reporting; `allowBackup` stays false.
* New background work goes in `MainActivity.startExtras`, which `PlainHome` (after repeated crashes, `LauncherHealth.kt`) skips. Keep `PlainHome` free of cards, artwork and wallpaper.
* Settings rows live in a section of `Settings.kt`. README, docs and on-screen hints name the path (Settings › Section › Row), so update them when a row moves.
  A new feature gets a line in `News.all` (WhatsNew.kt).
* Never rename or retype a saved setting without a migration: `UpgradeTest` starts the app with 4.7's settings.
* The launcher never scans the TV's shared storage. Phone photo upload / updates run only on a LAN-only, PIN-protected server
  while that screen is open.

## Delivery
* Preferred: GitHub Releases. `tools/release.sh <vc> <vn>` builds + verifies; add `--publish` to create the release. Tag `v<vn>`,
  asset `tv-launcher-v<vn>-vc<vc>.apk` (the app parses this name). The TV installs it from Settings → System → Update launcher.
  The script also fails if any location value ended up in the APK.
* Without a local key: the user runs **Actions → Publish TV Launcher** themself (`signed-build.yml`). `test` posts a pre-release of any
  branch, `release` publishes `main`. Version comes from `app/build.gradle.kts`, notes from the matching README section.
* Fallback: upload `TV Launcher v<x.y>.apk` to Peyton's Google Drive; he installs it with the QR updater on the same screen.
* Publishing a release, uploading or sending anything needs his approval.
* Updater code: `GitHubReleases.kt` (API client, pure parsing/error mapping), `Updater.kt` (verification + PackageInstaller,
  shared with the QR path), `MainActivity` (flow + daily quiet check). Tests: `GitHubReleasesTest`, `GitHubUpdateTest`.

## Layout
`app/` source and tests · `scripts/` adb helpers for the TV (inventory, debloat SAFE/OPTIONAL/RISKY, restore, set/restore
launcher, screensaver) · `mockups/` design references · `tools/` artwork generator + test-fixture script · README.md (full
history and user-facing setup).
