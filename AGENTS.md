# Working on Cana

Cana is a fork of [Canta](https://github.com/samolego/Canta) 4.1 (remote `upstream`), built as an
Android app only: upstream's desktop and web apps and their adb helper are not part of the build.

- Work on `master` and push it. There are no other branches.
- Every push to `master` that changes the app (`androidApp/`, `composeApp/`, `packages/`, Gradle
  files) builds a signed APK and publishes it as a GitHub release, which Obtainium on the phone
  installs as an update (`.github/workflows/release.yml`).
- Don't bump `version_name`/`version_code` in `gradle.properties`, create tags or run `gh release`
  by hand. CI assigns the next `<Canta base>-cana.N`.
- Release notes are the commit subjects since the last release, so write subjects a user can read.
- Never change the release signing key or the application id (`io.github.jordanwoodson.cana`):
  Android only installs updates signed with the same certificate.
- Kotlin packages stay `io.github.samolego.canta`, and upstream's files keep their paths, so
  upstream changes merge with fewer conflicts.
- Cana's UI and engine live in `composeApp/src/androidMain`: they are built on Android services
  (PackageManager, Shizuku, the package installer, SAF, biometrics). `composeApp/src/commonMain`
  holds the stores, data models, pure policies, logging and the Compose resources. Upstream's
  commonMain UI and `core/` files were removed; when an upstream merge changes one, git reports a
  modify/delete conflict: keep it deleted and port the change into androidMain if Cana needs it.
- Stored data must stay readable across updates. Never renumber or retype a field in
  `data/proto/ProtoModels.kt` or `CanaProtoModels.kt` (Cana uses `AppSettingsProto` fields 10–17,
  so upstream additions there need new numbers); `CanaProtoCompatibilityTest` pins the bytes.
- UI strings are Compose resources in `composeApp/src/commonMain/composeResources/values/`:
  upstream's in `strings.xml` (leave it as upstream has it, so translation syncs merge), Cana's in
  `cana_*.xml`. Translations come from upstream's Crowdin, so add new strings in English only.
  Use positional arguments (`%1$s`, `%1$d`) and no `\'` or `\"`; `StringResourcesTest` checks both.
- Check before pushing: `scripts/verify`. It runs
  `./gradlew :composeApp:testAndroidHostTest :composeApp:verifyRoborazziAndroidHostTest :packages:testAndroidHostTest :androidApp:lintRelease :androidApp:assembleDebug :androidApp:assembleDebugAndroidTest`
  (the screenshot comparison included, see Screenshots) and prints only the result; the full log is
  in the file it names. `scripts/verify <gradle args>` runs other tasks the same way.
- Device tests are in `androidApp/src/androidTest`. Pull requests run the eight classes in
  `EmulatorRegressionSuite` on API 35 without Shizuku. Releases run `scripts/check-work-profile.sh`
  through `profile-regressions.yml`. It sets up Shizuku and a managed profile and runs
  `WorkProfileAuthorizationTest` and `FoundationDeviceTest#userAppRemovalIsScopedToPersonalAndWorkProfiles`
  as the work user on APIs 28, 29, 30 and 36. API 36 also runs
  `FoundationDeviceTest#changedKeyboardRequiresNewApprovalBeforeMutation`, `SafetyDeviceTest` and
  `ActionCapabilityDeviceTest`. The remaining methods in `FoundationDeviceTest` are outside the gate.
- A release run's `profile (29)` job used to end with "Process crashed" on the first attempt of 4 of
  the 6 release runs from 2026-11-25 to 2026-12-05. Two causes on the Android 10 image, both in the
  check and not in the app, fixed in `scripts/check-work-profile.sh` on 2026-12-05 (five passes in a
  row, run 47566449771): starting a second instrumentation replaced the process that Android had
  just started for Shizuku's provider, which Android 10 then killed ten seconds later, so both tests
  now run in one instrumentation there; and zygote could start with a 16 MiB heap before the
  emulator supplied its own, so the runtime is restarted first. If it fails again, rerun with
  `gh run rerun <run id> --failed -R jordanwoodson/cana` (without `-R`, `gh` answers for upstream)
  and read the job's log before calling it the same fault.
- The release job runs the plain `./gradlew :composeApp:testAndroidHostTest ...` in
  `.github/workflows/release.yml`, which `scripts/verify` does not: after a change to the Gradle
  files, run that line through `scripts/verify <those tasks>` too.
- Devices: read `~/projects/android/AGENTS.md` before using an emulator or the phone. It has the rules
  for `android-emu` (a disposable Pixel 11 Pro Fold emulator of your own) and `android-phone` (the one
  real Motorola, Jordan's dedicated development phone) that every Android repo here shares.
- Debug builds are `io.github.jordanwoodson.cana.debug` ("Cana debug") and install beside the release
  app, on the phone too. Code that needs Cana's own id reads `CanaPackage.name`, never a literal.

## Screenshots

Cana's main screens are drawn on this machine by Roborazzi on Robolectric, no device, and compared
with reference images in `screenshots/reference/`. After changing anything a user sees, run the
check before starting an emulator: it shows what moved.

- `scripts/screenshots check` compares every screen with its reference. It prints nothing when they
  match; otherwise one line per changed image, with the diff image (reference | diff | new) in
  `composeApp/build/screenshots/diff/`. Look at it. `scripts/verify` runs the same comparison.
- `scripts/screenshots render` draws every screen into `composeApp/build/screenshots/render/`, with
  each screen's UI tree as `<name>.uitree.json` beside it. Read the JSON first, then open the images
  you need.
- `scripts/screenshots record --reason "<why>"` makes the current rendering the reference, only for
  a change you meant. It logs who, when, why and which images in `screenshots/records.log`; list the
  changed images in your report. A changed image that you did not mean is a bug to fix.
- Never edit, copy over or delete a reference by hand, and don't run Roborazzi's record tasks
  directly. `scripts/screenshot-guard` blocks both: it is a hook for Claude Code
  (`.claude/settings.json`) and, through `~/.local/share/agent-hooks`, for Codex and Antigravity.
  Never make the check pass by raising a tolerance or deleting a case.
- The tests are in `composeApp/src/androidHostTest/kotlin/io/github/samolego/canta/screenshots/`:
  `ScreenshotTest` draws welcome, apps (the Installed and the Removed tab), app details and history
  on the Motorola edge 2025 (`phone`), the Pixel 11 Pro Fold's cover display (`cover`) and
  its inner display unfolded with the hinge (`unfolded`); `ScreenshotStatesTest` draws, on the phone
  only, the Shizuku step of the welcome for each Shizuku state, the apps screen (both tabs) when the debloat
  list can't be loaded, and the empty history page. Cana is always dark, so there is no
  separate light or night image.
- `ScreenshotFixtures` is the fixed device every image starts from: the apps and their APK sizes,
  the cached debloat list, history and a fake Shizuku server, written before
  `CanaServices` starts. `FixturePackageManager` (a Robolectric shadow) keeps removed apps as
  Android does, known but not installed, so the Removed tab shows their names. No
  network, UTC, US English. Keep dates, versions, timings and Cana's own package name
  (`CanaPackage.name`, which differs in debug builds) out of the images.
- The plain `testAndroidHostTest` (CI and releases) skips the screenshot tests; they run only through
  `scripts/screenshots` and `scripts/verify`.
