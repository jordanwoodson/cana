<div align="center">

<img src="assets/branding/cana-icon.svg" alt="Cana Open C icon in Dracula purple and pink" width="128" />

# (can)a

**Do more. Because you can.**

More control over your Android apps. Debloat without root across **personal, work,
and other user profiles**.\*
Powered by [Shizuku](https://shizuku.rikka.app/).

---

</div>

> [!Warning]
> **DISCLAIMER:** ⛔ Use at your own risk. Nobody is responsible for any data loss or damage caused by this app ⛔.

## 📖 About

Cana is a fork of [Canta](https://github.com/samolego/Canta) by [samolego](https://github.com/samolego).
The name turns **(cant)a** into **(can)a**: a fork built to do more. Cana lets you
**pick which user profile to work on**, so system apps inside a work profile can
be debloated too. It uses Shizuku and, like Canta, recommendations from the
[Universal Android Debloater](https://github.com/Universal-Debloater-Alliance/universal-android-debloater-next-generation)
list, with the [Android Debloat List](https://github.com/MuntashirAkon/android-debloat-list) bundled for offline use.

- ✅ No root required
- ✅ Personal, work, clone and private space profiles, and secondary users
- ✅ Detects previously uninstalled apps, per profile
- ✅ Works on Android **9.0+ (SDK 28+)**
- 🦇 [Dracula](https://draculatheme.com/contribute) throughout: dark surfaces, purple and pink branding, terminal-style headings, and readable status colors
- ⚠️ No *permanent* bricking (If you uninstall **critical apps**, you can experience bootloop and have to **factory reset**!)

\* Some apps (e.g. some oplus apps) don't allow uninstallation, and a work profile's admin can
block it entirely, see [below](#limits-set-by-the-work-profile-admin).

### What's different from Canta

Canta 4.1 can manage apps in the Android profile where it is installed. One installation of Cana
can switch between personal, work and other profiles from the top bar. Cana loads the selected
profile’s inventory, targets its Android user ID for uninstall and reinstall, and checks whether
Android would also change a linked profile.

* Uninstall / reinstall wait for Android's result and verify the resulting state. Failures
  and unknown installer outcomes remain visible in History; an outstanding request blocks
  conflicting package changes until it can be reconciled.
* Every uninstall targets only the selected profile, including Cana's own profile.
  Android can cascade a parent's uninstall into a linked clone/profile; Cana refuses that
  removal and offers disabling the app instead. Unknown propagation policy also blocks removal.
* Shared system updates are kept during uninstall. Leftover-update cleanup is available only
  after the package is removed from every profile, and preserves their removed states.
* Every profile uses the same debloat-list ratings and descriptions. Before making changes,
  Cana checks the selected profile's active roles, administrators and installed dependencies.
* Removed apps keep their icons while Android still retains the APK. Icons load in the
  background, with separate caches for each profile. Apps with unreadable metadata stay
  listed under their package name and show an incomplete-details notice.
* Application id is `io.github.jordanwoodson.cana`, so Cana installs next to Canta.

### Roadmap features

* Disable, suspend, keep-data removal, leftover update cleanup, and safety checks for essential apps.
* Durable history, Undo last batch, and a PC restore script exported from History or Logs.
* Per-profile runtime permissions, background restrictions, metered data restrictions and
  Android 14+ network blocks, with current state and revert controls.
* Recommendations from Canta's default Universal Android Debloater list (the Android Debloat List is bundled as the offline fallback), removal warnings, replacement apps, all list categories, tracker component inspection, privacy presets,
  OTA change review, APK-size sorting, and last-used sorting in Cana's own profile.
* A separate System screen for Private DNS, captive checks, scanning, mobile data and Data Saver.
* Exact preflight plans, persistent batch progress and stop controls, hidden-selection review,
  grouped History, and dedicated app details.
* A privacy dashboard, selected-permission controls, read-only profile comparison, reviewed
  preset import diffs, and named saved filters and package collections.

Android 15 shell-backed Shizuku cannot modify ordinary apps' components; those controls explain
why they are unavailable. Metered and network blocks are saved and reapplied when Shizuku returns
after reboot; they are not guaranteed to remain active during startup. Usage statistics for other
profiles are hidden when Android provides no supported query. Undo cannot recover deleted app data
or an APK Android has completely removed. See the [roadmap report](docs/roadmap/release-report.md)
for verification and device-specific limitations.
Exported recovery scripts leave removal steps for Cana's live profile checks; other recovery
commands remain available in the script.

## Install

* [Obtainium](https://github.com/ImranR98/Obtainium): add `https://github.com/jordanwoodson/cana`
* or grab the APK from [Releases](https://github.com/jordanwoodson/cana/releases/latest)

### Verification

You can verify the authenticity of downloaded APKs using this SHA-256 certificate fingerprint:
```
74:8E:75:1A:9D:D9:24:0F:9E:8C:C7:CD:7F:72:18:DD:15:41:E6:AB:AA:09:60:3D:28:22:84:06:26:39:E3:45
```

## How-to

Cana needs [Shizuku](https://shizuku.rikka.app/) running. Shizuku gets its shell (adb)
privileges from an adb connection, either from the phone itself
([wireless debugging](https://shizuku.rikka.app/guide/setup/)) or from a computer. For example
with adb over Tailscale, with Tailscale on both the phone and your computer:

1. Enable *Developer options → USB debugging* on the phone and connect once over USB, or pair
   with *Wireless debugging*.
2. Make adbd listen on TCP (resets on reboot): `adb tcpip 5555`
3. Connect over Tailscale: `adb connect <phone-tailscale-ip>:5555`
4. Start Shizuku. The exact command is shown in the Shizuku app under *Start via connected
   computer*, usually:
   `adb shell sh /storage/emulated/0/Android/data/moe.shizuku.privileged.api/start.sh`
5. Open Cana, tap the profile icon, grant the Shizuku permission and pick *Work profile*.
6. Select apps, choose **Review actions**, and confirm the exact apps and profile in the plan.

The adb equivalents, handy for checking what Cana did:

```sh
adb shell pm list users                                     # find the work profile id (usually 10)
adb shell pm list packages --user 10 -s                     # system apps in the work profile
adb shell pm uninstall --user 10 <package>                  # what Cana does on uninstall
adb shell cmd package install-existing --user 10 <package>  # what Cana does on reinstall
```

### Limits set by the work profile admin

These are enforced by Android itself, and no app can bypass them without root. The profile
switcher warns about both:

* **DISALLOW_DEBUGGING_FEATURES**: Android refuses every shell / adb request that modifies the
  profile (`Shell does not have permission to access user 10`). Shizuku over adb can't help
  here. Shizuku started with root isn't affected.
* **DISALLOW_UNINSTALL_APPS**: uninstalling in that profile fails with
  `DELETE_FAILED_USER_RESTRICTED`.

## Building

Cana is built on Canta 4.1's Kotlin Multiplatform layout, as an Android app only:
`androidApp` is the app, `composeApp` holds the Compose UI (shared code in `commonMain`,
Shizuku and system services in `androidMain`), and `packages` reads and changes packages.

```sh
./gradlew :androidApp:assembleDebug    # androidApp/build/outputs/apk/debug/androidApp-debug.apk
./gradlew :androidApp:assembleRelease  # needs key.properties (storeFile, storePassword, keyAlias, keyPassword)
./gradlew :composeApp:testAndroidHostTest :packages:testAndroidHostTest
```

The Open C artwork and export instructions live in [assets/branding](assets/branding/README.md).

## Thanks

* [samolego](https://github.com/samolego) and the contributors of
  [Canta](https://github.com/samolego/Canta), which Cana is built on. If you like Cana,
  consider [supporting Canta](https://www.paypal.com/donate/?hosted_button_id=FD4R46ZZ5EWME).
* [Muntashir Al-Islam and contributors](https://github.com/MuntashirAkon/android-debloat-list)
  for Android Debloat List and its replacement suggestions
* @RikkaApps for Shizuku

## License

[LGPL-3.0](LICENSE), same as Canta.

The bundled Android Debloat List data is licensed under
[AGPL-3.0-or-later](androidApp/src/main/assets/ADL-LICENSE.txt); its source revision and
attribution are in [ADL-NOTICE.txt](androidApp/src/main/assets/ADL-NOTICE.txt).
