# Spec: daily-auto-run — V1

Depends on: [scan-window](SPEC-scan-window.md)

## Objective

Every day, after WhatsApp's nightly backup, the app — without being opened — decrypts the newest backup,
builds a **rolling 15-day** inventory, and writes two files into a folder the dealer chose once,
**overwriting** the previous day's:

- `Master Inventory 15d.csv`
- `All Projects 15d.zip`

Then it posts a notification ("Inventory ready: N listings, M projects"). The dealer opens the folder in
the morning and the files are there. The manual window choice in the app is not changed by the auto-run.

User: a property dealer who wants fresh CSVs each morning without touching the app.

## Tech Stack

As in scan-window, plus **`androidx.work:work-runtime-ktx`** (the only new dependency; approval required).
Folder access uses platform `DocumentsContract` / `ContentResolver` — no `documentfile` dependency.

## Commands

```
Unit tests:  ./gradlew :core-crypto:test
Build APK:   ./gradlew assembleDebug --stacktrace
Force a run on device (debug):
  adb shell cmd jobscheduler run -f com.privacy.whatsappdecryptor <job-id>
  # or a debug-only "Run now" button in Settings
```

## Project Structure

```
app/src/main/kotlin/.../core/inventory/InventoryPipeline.kt   → NEW: scan + export logic moved out of ChatViewModel,
                                                                 plain class taking (Context, sourceDb, days, onProgress)
app/src/main/kotlin/.../core/auto/AutoRunWorker.kt            → NEW: CoroutineWorker (decrypt → pipeline → write → notify)
app/src/main/kotlin/.../core/auto/AutoRunSettings.kt          → NEW: prefs for enabled flag + two persisted tree URIs; schedule/cancel
app/src/main/kotlin/.../core/service/DecryptionForegroundService.kt → decrypt step extracted to a function the worker reuses
app/src/main/kotlin/.../ui/viewmodel/ChatViewModel.kt         → delegates to InventoryPipeline
app/src/main/kotlin/.../ui/screens/SettingsScreen.kt          → "Daily auto-run" section
app/src/main/AndroidManifest.xml                              → WorkManager foreground info (dataSync), no INTERNET
app/build.gradle.kts                                          → work-runtime-ktx
```

## Design

**Setup (Settings → Daily auto-run):**
1. Toggle on. If no remembered key (`KeyStorageManager.hasRememberedKey`), explain the key must be remembered and stay off.
2. Pick the WhatsApp `Databases` folder (`OpenDocumentTree`, initial URI hint `Android/media/com.whatsapp/WhatsApp/Databases`).
3. Pick the output folder (`OpenDocumentTree`).
4. Both URIs persisted with `takePersistableUriPermission` (read for backup, read+write for output).
5. Schedule unique periodic work `daily_auto_run`, 24 h period, initial delay to the next 03:00 local,
   `ExistingPeriodicWorkPolicy.UPDATE`, constraints: battery not low, storage not low.

**Worker run:**
1. Find `msgstore.db.crypt15` in the backup tree (the newest file by that exact name; WhatsApp renames older ones).
2. Skip if its last-modified time equals the last processed one (no new backup) — no notification.
3. Run as a long-running worker (`setForeground`, dataSync type) with a progress notification.
4. Retrieve key → decrypt to staging → validate → atomic rename to `msgstore_decrypted.db` (existing behaviour).
5. `InventoryPipeline` scans 15 days into `listings_15d.db` (forced refresh).
6. Write master CSV and ZIP to the output tree: create-or-find the document by display name, open with mode `"wt"` (truncate), write.
7. Post a result notification; tapping opens the app.

**Failure handling:** key missing/invalidated, folder permission lost, backup missing, or not enough space
→ notification naming the problem and "Open app to fix"; return `Result.failure()` for config problems,
`Result.retry()` for transient I/O. A failed run never deletes or truncates the previous day's output
(write to a staging file in app storage first; copy into the output document only when complete).

**Concurrency:** if the app is mid-scan or mid-decryption when the worker starts, the worker returns `Result.retry()`.

## Code Style

As in scan-window. Coroutines on `Dispatchers.IO`; `ensureActive()` in loops (as existing scan code does).

## Testing Strategy

- `core-crypto` unit tests unchanged plus scan-window's.
- `InventoryPipeline` is exercised by the existing manual flows (scan, three exports) — verify they still work.
- Manual on-device checks: enable, force a run, confirm files appear and are overwritten on a second run;
  revoke folder permission → failure notification; clear key → failure notification; reboot → still scheduled.

## Boundaries

- Always: keep the app free of `INTERNET`; files leave app storage only into the folder the user picked.
- Ask first: any dependency beyond `work-runtime-ktx`; changing key storage (e.g. adding user-auth requirements).
- Never: store the backup key in plain text; send data off-device; delete user files other than the two outputs it overwrites.

## Success Criteria

1. With auto-run on, after a night's backup, both output files exist in the chosen folder with a timestamp after 03:00 and contain only listings from the last 15 days before the newest message.
2. A second run replaces the files (no dated copies accumulate).
3. A notification reports listing and project counts on success, or names the cause on failure.
4. No new backup → no work, no notification.
5. The schedule survives reboot and app update.
6. Turning the toggle off cancels the job.
7. The app's manual window choice and its views are unaffected by an auto-run.
8. Manifest still has no `INTERNET` permission; APK builds; all tests pass.

## Out of Scope (Deferred)

- User-chosen run time — fixed 03:00 default first; add if dealers back up at other times.
- Notification actions (share, run now) — extra surface for little gain in V1.
- Scheduling multiple windows — one 15-day run covers the stated need.
- Uploading/sending files anywhere — conflicts with the no-network guarantee.
- Dated history of outputs — user chose overwrite.

## Open Questions

None. `work-runtime-ktx` approved; output names approved. Settings UI follows the Fold 6–only rule from scan-window.
