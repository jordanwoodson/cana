<div align="center">

<img src="assets/branding/cana-icon.svg" alt="Cana Open C icon in Dracula purple and pink" width="128" />

# (can)a

**Do more. Because you can.**

More control over your Android apps. Debloat without root in **the profile Cana is
installed in**, a work profile included.\*
Powered by [Shizuku](https://shizuku.rikka.app/).

---

</div>

> [!Warning]
> **DISCLAIMER:** ⛔ Use at your own risk. Nobody is responsible for any data loss or damage caused by this app ⛔.

## 📖 About

Cana is a fork of [Canta](https://github.com/samolego/Canta) by [samolego](https://github.com/samolego).
The name turns **(cant)a** into **(can)a**: a fork built to do more. Cana manages the
Android profile it is installed in; install it inside a work profile to debloat that
profile's system apps. It uses Shizuku and, like Canta, recommendations from the
[Universal Android Debloater](https://github.com/Universal-Debloater-Alliance/universal-android-debloater-next-generation)
list, which it downloads on first start and keeps for offline use. Removed apps can be restored
without the list.

- ✅ No root required
- ✅ Works in the personal profile, a work profile or a secondary user, wherever Cana is installed
- ✅ Detects previously uninstalled apps
- ✅ Works on Android **9.0+ (SDK 28+)**
- 🦇 [Dracula](https://draculatheme.com/contribute) throughout: dark surfaces, purple and pink branding, terminal-style headings, and readable status colors
- ⚠️ No *permanent* bricking (If you uninstall **critical apps**, you can experience bootloop and have to **factory reset**!)

\* Some apps (e.g. some oplus apps) don't allow uninstallation, and a work profile's admin can
block it entirely, see [below](#limits-set-by-the-work-profile-admin).

### What's different from Canta

Like Canta 4.1, Cana manages apps in the Android profile where it is installed. It targets that
profile's Android user ID for uninstall and reinstall, and checks whether Android would also
change a linked profile.

* Uninstall / reinstall wait for Android's result and verify the resulting state. Failures
  and unknown installer outcomes remain visible in History; an outstanding request blocks
  conflicting package changes until it can be reconciled.
* Every uninstall targets only Cana's own profile.
  Android can cascade a parent's uninstall into a linked clone/profile; Cana refuses that
  removal and offers disabling the app instead. Unknown propagation policy also blocks removal.
* Shared system updates are kept during uninstall. Leftover-update cleanup is available only
  after the package is removed from every profile, and preserves their removed states.
* Before making changes, Cana checks the profile's active roles, administrators and installed
  dependencies.
* Removed apps keep their icons while Android still retains the APK. Icons load in the
  background. Apps with unreadable metadata stay
  listed under their package name and show an incomplete-details notice.
* Application id is `io.github.jordanwoodson.cana`, so Cana installs next to Canta.

### Roadmap features

* Disable, keep-data removal, leftover update cleanup, and safety checks for essential apps.
  Apps that are already suspended show as suspended and can be unsuspended.
* Durable history, Undo for each batch, and a PC recovery script exported from History or Settings.
* Recommendations from Canta's default Universal Android Debloater list (downloaded on first start, then kept for offline use), removal warnings, replacement apps from custom lists that provide them, all list categories, presets,
  APK-size sorting, and last-used sorting.
* Exact preflight plans, persistent batch progress and stop controls, hidden-selection review,
  grouped History, and dedicated app details.
* Reviewed preset import diffs.

Older versions of Cana could act in another profile; History still lists those changes, labelled
with their profile, and Undo and the restore script still act in that profile. Undo
cannot recover deleted app data or an APK Android has completely removed. See the [roadmap report](docs/roadmap/release-report.md)
for verification and device-specific limitations.
Exported recovery scripts leave removal steps for Cana's live profile checks; other recovery
commands remain available in the script. If you exported a recovery script with an older version of Cana, export it again: older scripts call a helper that Cana no longer contains.

## Install

* [Obtainium](https://github.com/ImranR98/Obtainium): add `https://github.com/jordanwoodson/cana`
* or grab the APK from [Releases](https://github.com/jordanwoodson/cana/releases/latest)

To add all six apps at once (Background Check, Cana, RuLens, Splitstream, Tinyscreen and Zuku),
import [`obtainium-pixel-11-pro-fold.json`](obtainium-pixel-11-pro-fold.json) with
**Import/Export → Obtainium import**. It holds no token: RuLens, Splitstream and Zuku are private, so
the token needs those repositories. Zuku replaces Shizuku, so uninstall Shizuku first.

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
5. To debloat a work profile, install Cana inside it (for example from the work profile's copy
   of Obtainium or a file manager) and open the work copy of Cana. Grant the Shizuku permission
   when Cana asks.
6. Select apps, choose **Review actions**, and confirm the exact apps in the plan.

The adb equivalents, handy for checking what Cana did:

```sh
adb shell pm list users                                     # find the work profile id (usually 10)
adb shell pm list packages --user 10 -s                     # system apps in the work profile
adb shell pm uninstall --user 10 <package>                  # what Cana does on uninstall
adb shell cmd package install-existing --user 10 <package>  # what Cana does on reinstall
```

### Limits set by the work profile admin

These are enforced by Android itself, and no app can bypass them without root:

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
* The [Universal Android Debloater Next Generation](https://github.com/Universal-Debloater-Alliance/universal-android-debloater-next-generation)
  contributors for the debloat list
* @RikkaApps for Shizuku

## License

[LGPL-3.0](LICENSE), same as Canta.
