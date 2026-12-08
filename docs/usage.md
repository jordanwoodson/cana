# Usage

Cana manages the Android profile it is installed in. To manage a work profile,
install Cana inside the work profile and open that copy.

1. Start Shizuku and grant Cana access when prompted.
2. Open **Installed** or **Removed**, then search or filter. Tap an app for its
   details, which also open Android App info.
3. Select apps individually or use **Select visible**. The selection bar shows
   all selected targets and how many are hidden. **Review selection** lists them;
   **Clear selection** removes them all.
4. Choose **Review actions**, select an action, and inspect the plan. Check the
   exact apps, exclusions, data-loss limits, and effects on other profiles.
   Confirm with **Apply reviewed changes** and authenticate if requested.

The Shizuku setup dialog updates when you return from Shizuku. Authorization waits
for one permission prompt at a time. If permission is denied, the dialog stays
open so you can retry; if Shizuku blocks further prompts, open Shizuku and allow
Cana under **Authorized applications**. USB debugging is optional recovery
preparation, not a prerequisite for authorization.

App rows and app details show **APK files**, including the active base APK and its
splits. Updated system apps also show **System update**, which is already included
in the APK total. These files are shared across profiles. Sizes exclude app data,
cache, extracted libraries and the factory image; they do not predict space freed
by removing an app from one profile. An unreadable APK size appears as
**Unavailable** instead of a partial total.

The batch banner remains visible across pages. **Stop** finishes the current item
and leaves subsequent items unstarted. After process interruption, History marks
unfinished work for review; Cana does not automatically execute it again.

An Android installer timeout means the result is still unknown. Cana retains the
pending record, waits for verification, and prevents conflicting package actions.
Review History before retrying. A pending result is never reported as success.

## Recovery

History groups changes by batch and offers **Undo** on each batch that can
still be undone, with individual results and expandable before/after diagnostics. Undo acts in the profile
each change was recorded in and asks for any required current safety consent.
Changes that older versions of Cana made in another profile are labelled with
that profile's user ID; Undo and the restore script still act in that profile. Recovery cannot recreate deleted
app data or an APK that Android has completely removed.

**Export recovery script** includes archived recovery records. Review the exported
commands before running them from a computer. If you exported a recovery script with an older version of Cana, export it again: older scripts call a helper that Cana no longer contains. Operational history is excluded
from Android backup; presets and settings
remain portable. Old or restored operational data requires review.

## Filters

The filter sheet separates sort order, app state, risk, and category.

## Older privacy records

Earlier versions of Cana could revoke permissions and restrict background
activity, metered data and network access. History still lists those changes
and **Export recovery script** still includes the commands to reverse them, but
they cannot be undone in the app: Undo skips them and undoes the rest of their batch. Restrictions they made stay in force until you
change them in Android settings; a network block ends when the device restarts.

## Profile restrictions

Android administrator policies can prohibit debugging or app removal. Cana
preserves Android's failure details in diagnostics. Package removal targets the
profile Cana is installed in; removing a system app update changes a shared APK
and can affect other profiles.
