---
title: Cana - Features
description: App management with reviewed changes and recovery history.
---
# Features

Cana is a native Android 9+ app manager powered by Shizuku. It manages the Android profile it is installed in: install it inside a work profile or a secondary user to manage that profile. Profile administrator restrictions still apply.

## Find and inspect apps

Installed and Removed tabs identify the current view. Filters are grouped by app state, removal risk, and category, with removable active-filter chips.

Selected apps stay selected when you change the view. The selection bar reports both the total and how many are hidden, and lets you review or clear the whole selection.

Each app has a details page. It names the list that supplied a recommendation when the list declares a `source`. It also opens the app's page in Android Settings.

## Folded and unfolded

On a book-style foldable such as the Pixel 11 Pro Fold, Cana has a layout for each mode. Folded, it is the single-pane phone layout. Unfolded, the app list stays on the left of the fold and whatever it opens (an app's details, filters, History, Presets, Settings) shows on the right, so the list never leaves the screen. With nothing open, the right side shows how many listed apps sit at each removal risk; tap one to filter the list.

Folding or unfolding keeps the open page, the list's tab and its scroll position. A wide window with no fold, such as a tablet, uses the same two panes split down the middle.

## Review and apply changes

Cana supports uninstall, reinstall, disable/enable, retained-data removal, and supported update cleanup. An app that is already suspended can be unsuspended. A preflight review lists the exact packages, exclusions, warnings, and recovery limits. Removing updates can affect the shared app version across profiles.

Batches keep their progress outside the initiating screen. Stop lets the current operation finish and leaves later items unstarted. If Cana's process ends, unfinished items are shown in History for review and are not automatically replayed.

History groups operations by batch and retains recovery information. Changes that older versions of Cana made in another profile stay listed with that profile's user ID, and Undo and the restore script act in that profile. Uncertain outcomes remain eligible for investigation; they are not presented as verified success. Reinstalling an app cannot recreate deleted data or an old APK payload.

## Presets

Presets hold package removals. Import review shows new or updated preset identity, action differences, and missing packages before saving. Cancel leaves the saved preset unchanged. Apply review checks the installed apps before any actions run. Presets saved for one profile by older versions of Cana load and apply like any other preset. Missing entries remain visible rather than being silently removed from the preset.

## Recommendations and accessibility

Removal recommendations are guidance, not guarantees. Readable badges identify Recommended, Advanced, Expert, Unsafe, and System apps. The UI pairs Material 3 with the Dracula palette and native Android sans-serif typography throughout headings, body text, descriptions, and controls. Rounded tonal cards, localized resources, visible labels, and layouts that adapt to Android font scaling keep the interface readable. The Cana wordmark uses bundled [JetBrains Mono 2.304](https://github.com/JetBrains/JetBrainsMono/releases/tag/v2.304); its license and provenance ship in the APK assets.

Recommendation data is downloaded on first start and cached for offline use. Until it has been downloaded, Cana lists only removed apps, unrated, and lets you reinstall, enable, unsuspend and undo; removing or disabling apps waits for the list. Downloads contact the configured sources and expose normal network request metadata. Cana has no analytics SDK. See the [privacy policy](https://github.com/jordanwoodson/cana/blob/master/privacy_policy.md) for local storage, backup, download, and export details.

Cana is an LGPL-3.0 fork of [Canta](https://github.com/samolego/Canta).
