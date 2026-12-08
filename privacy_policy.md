# Privacy Policy for Cana

Updated December 7, 2026.

Cana manages Android apps locally using Shizuku. Cana has no analytics SDK, advertising SDK, developer account system, or developer-operated collection endpoint.

## Information on your device

Cana reads package names, app versions, installation state, profile identifiers, and whether USB debugging is on. If you enable usage access, it can read app usage timestamps for sorting and filtering. It stores preferences, presets, and operation/recovery history in its private app storage. Diagnostic logs can contain package names, profile IDs, command results, and errors; the in-app log is bounded and kept in memory.

Android protects this storage using its app sandbox. Operational history and pending batches are excluded from Android backup and device transfer. Portable preferences and presets may be included if Android backup is enabled. Installation identity checks keep older restored operational records from being silently reapplied.

## Network requests

Recommendation descriptions and badges can be downloaded from the Universal Debloater Alliance dataset. Cana downloads the list on first start and keeps the downloaded copy for offline use; until a download succeeds, Cana lists only removed apps, which can be restored without it. Automatic recommendation updates and unmetered-only behavior are configurable; a manual refresh may also make a request.

These downloads contact GitHub or the source URL you configure. The destination and network providers receive normal request information, such as your IP address, requested URL, and cache validation headers. Cana does not attach your installed-app inventory, operation history, or usage timestamps to these downloads. A custom URL can itself contain information you entered. Links opened in an external browser follow that browser and destination's policies.

## Permissions and elevated access

- Package visibility lists apps that Cana can inspect.
- Shizuku grants elevated access for supported package and profile operations. Android and administrator restrictions still apply.
- Internet and network-state access support data downloads and update preferences.
- Optional usage access supports last-used sorting/filtering.
- Optional device authentication is handled by Android. Cana does not receive biometric templates or device credentials.

## Export and sharing

Presets, logs, and recovery scripts leave the app only when you copy, export, or share them. Those exports can reveal package names, profile identifiers, settings, or operation results. The destination you choose controls the exported copy. Cana cannot delete copies you share with other apps or people.

## Deletion and contact

You can delete presets in Cana. Uninstalling Cana or clearing its storage removes its local records and recovery information. Changes Cana made to apps stay in effect; restore them, or export a recovery script, before deleting the records you need for recovery.

Questions or corrections can be raised in the [Cana repository](https://github.com/jordanwoodson/cana). If you post a diagnostic report there, it is shared with GitHub and anyone who can access the report.
