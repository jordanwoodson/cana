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
- Check before pushing:
  `./gradlew :composeApp:testAndroidHostTest :packages:testAndroidHostTest :androidApp:lintRelease :androidApp:assembleDebug :androidApp:assembleDebugAndroidTest`
- Device tests are in `androidApp/src/androidTest`. Pull requests run `EmulatorRegressionSuite`
  (no Shizuku needed); releases first run `scripts/check-work-profile.sh`
  (`profile-regressions.yml`), which sets up Shizuku and work profile 10 on an emulator. Most other
  device tests need that same setup and run as the work user, as the script does. Gradle passes only
  the first class of a comma-separated `class` argument: run one class or a suite, or use
  `adb shell am instrument -e class a,b ...`.
- Emulators: `serial=$(android-emu start)` boots a fresh Android 16 Pixel 11 Pro Fold emulator of your
  own in a few seconds and prints its adb serial. Pass that serial to everything (`adb -s "$serial"`,
  `ANDROID_SERIAL` for Gradle and scripts): other agents run their own emulators at the same time. It
  boots unfolded; `android-emu fold "$serial"` switches to the phone-sized cover display. It starts
  clean every time, so install the APK after starting, and run `android-emu stop "$serial"` when done
  (it also stops itself after an hour without adb traffic). `android-emu help` covers the rest,
  including how to read the screen, tap and take screenshots. Don't create AVDs or start emulators
  any other way (`emulator`, `android emulator`, avdmanager): that damages the image every instance
  starts from.
