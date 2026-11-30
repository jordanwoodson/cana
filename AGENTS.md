# Working on Cana

- Work on `master` and push it. There are no other branches.
- Every push to `master` that changes the app (`app/`, Gradle files) builds a signed APK and publishes
  it as a GitHub release, which Obtainium on the phone installs as an update
  (`.github/workflows/release.yml`).
- Don't bump `version_name`/`version_code`, create tags or run `gh release` by hand. CI assigns the
  next `3.2.2-cana.N`.
- Release notes are the commit subjects since the last release, so write subjects a user can read.
- Never change the release signing key: Android only installs updates signed with the same certificate.
- Check before pushing: `./gradlew :app:testDebugUnitTest :app:lintRelease :app:assembleDebug`
- Emulators: `serial=$(android-emu start)` boots a fresh Android 16 Pixel 11 Pro Fold emulator of your
  own in a few seconds and prints its adb serial. Pass that serial to everything (`adb -s "$serial"`,
  `ANDROID_SERIAL` for Gradle and scripts): other agents run their own emulators at the same time. It
  boots unfolded; `android-emu fold "$serial"` switches to the phone-sized cover display. It starts
  clean every time, so install the APK after starting, and run `android-emu stop "$serial"` when done
  (it also stops itself after an hour without adb traffic). `android-emu help` covers the rest,
  including how to read the screen, tap and take screenshots. Don't create AVDs or start emulators
  any other way (`emulator`, `android emulator`, avdmanager): that damages the image every instance
  starts from.
