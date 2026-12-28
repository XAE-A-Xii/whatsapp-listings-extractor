# Spec: scan-window — V1

## Objective

Replace the fixed 7-day scan window with a choice the dealer picks on the Project Sub-Excels screen:
**15 days**, **1 month (30 days)**, or **Custom N days (1–90)**. Every window is rolling: it starts at
00:00 on the date N days before the newest message in the backup. Every view and export (master CSV,
per-project CSV, all-projects ZIP, IN/OUT listings) uses the selected window.

User: a property dealer who opens the app to build an inventory from their WhatsApp groups.
The first scan after install defaults to 30 days; the daily auto-run (separate spec) uses 15.

## Tech Stack

Kotlin, Jetpack Compose + Material 3 (`app/`), Kotlin/JVM library (`core-crypto/`), JUnit 5. minSdk 30, targetSdk 35.
No new dependencies.

## Commands

```
Unit tests:  ./gradlew :core-crypto:test
Build APK:   ./gradlew assembleDebug --stacktrace
JVM runner:  ./gradlew :core-crypto:runInventory
```

## Project Structure (files this touches)

```
core-crypto/src/main/kotlin/.../core/inventory/InventoryWindow.kt       → window model + cutoff (rewrite)
core-crypto/src/main/kotlin/.../core/inventory/InventoryCsvWriter.kt    → file names use new suffix
core-crypto/src/main/kotlin/.../core/inventory/InventoryRunner.kt       → JVM runner uses 30 days
core-crypto/src/test/kotlin/.../core/inventory/InventoryWindowTest.kt   → replaced tests
app/src/main/kotlin/.../ui/viewmodel/ChatViewModel.kt                   → window state, persistence, stale DB cleanup
app/src/main/kotlin/.../ui/screens/ProjectInventoryScreen.kt            → picker UI, labels
app/src/main/kotlin/.../ui/MainActivity.kt                              → pass selected window, not LAST_WEEK
app/src/main/kotlin/.../ui/fold/Fold6Previews.kt                        → NEW: cover/inner preview annotations
README.md, INVENTORY_EXPORT.md                                          → describe the new windows
```

## Design

The window is a plain day count (`Long`), so the existing `months: Long` plumbing carries it unchanged
(parameters get renamed to `days`).

```kotlin
object InventoryWindow {
    const val FIFTEEN_DAYS = 15L
    const val ONE_MONTH = 30L          // default for manual scans
    const val MIN_DAYS = 1L
    const val MAX_DAYS = 90L

    fun cutoff(latestMessageDate: LocalDate, days: Long): LocalDate {
        require(days in MIN_DAYS..MAX_DAYS)
        return latestMessageDate.minusDays(days)
    }

    fun suffix(days: Long): String = "${days}d"
    fun databaseName(days: Long): String = "listings_${suffix(days)}.db"
}
```

- Selection is persisted in `app_prefs` as `scan_window_days` (default 30) and restored on launch.
- Picker: a segmented button row `15 days | 1 month | Custom`. Custom opens a dialog with a number field
  (digits only, 1–90; Save disabled outside that range). Works on the Z Fold 6 cover screen layout.
- Changing the window triggers the same rescan path `onProjectMonthsChanged` uses today.
- Header and empty-state labels show the window: "Last 15 days", "Last 30 days", "Last N days".
- **Fold 6 only.** UI is designed for the Galaxy Z Fold 6 cover (369×905 dp) and inner (707×823 dp) screens at 420 dpi,
  as defined in `ui/fold/Fold6.kt`. No other phone or tablet sizes are targeted.
- **Previews.** Add `@Preview` pairs (cover + inner, exact dp sizes above) for `ProjectInventoryScreen` and the custom-days dialog,
  driven by fake state so they render without a backup.
- Stale per-window DBs: after a successful scan, delete `active_inventory/listings_*.db` (and `-wal/-shm/-journal`)
  except the selected window and `listings_15d.db` (kept for the auto-run). This also removes old `_7d` / `_1m` / `_3m` files.

## Code Style

Match the existing code: Kotlin, `object` helpers in `core-crypto`, `StateFlow` in `ChatViewModel`,
Compose with the `Spacing` tokens and `MaterialTheme` colors used in `ProjectInventoryScreen.kt`.

## Testing Strategy

JUnit 5 in `core-crypto/src/test`. Replace `InventoryWindowTest` with:
- 15 days from 2026-10-05 → cutoff 2026-09-20; 30 days → 2026-09-05; 1 and 90 days at the bounds
- cutoff crosses month and year boundaries correctly (e.g. 2026-01-10, 30 days → 2025-12-11)
- 0 and 91 throw `IllegalArgumentException`
- `suffix(15) == "15d"`, `databaseName(30) == "listings_30d.db"`
- `subExcelFileName("Godrej Air", 15) == "Inventory_Godrej_Air_15d.csv"`

UI checked in the Fold 6 cover/inner previews, then on the real Fold 6 (cover and inner).

## Boundaries

- Always: run `./gradlew :core-crypto:test` and `assembleDebug` before committing; keep DB access read-only.
- Ask first: adding any dependency; changing the CSV columns or dedup rules.
- Never: add the `INTERNET` permission; change decryption code in this module.

## Success Criteria

1. The picker shows exactly 15 days / 1 month / Custom; no 7-day or 3-month option remains in code or UI.
2. A fresh install scans 30 days by default.
3. With newest message on date D and window N, no listing older than 00:00 on D − N appears in any view or export.
4. Custom accepts only 1–90.
5. The chosen window survives an app restart.
6. Export file names carry the window (`..._15d.csv`, `..._30d.zip`).
7. After switching windows, at most two `listings_*.db` files remain in `active_inventory/`.
8. Cover and inner previews render the picker with no clipping or overflow.
9. All `core-crypto` tests pass and the debug APK builds.

## Out of Scope (Deferred)

- Windows longer than 90 days — no stated need; scans get slow and storage-heavy.
- Calendar-month windows — replaced by rolling days by decision.
- Date-range picker (from/to) — rolling N days covers the use case.
- Agent UI testing via `mobile-agent-testers` (two Fold 6 personas, sample backup preloaded) — final check after both modules ship.
- Any non-Fold-6 device sizes — single target device by decision.

## Open Questions

None.
