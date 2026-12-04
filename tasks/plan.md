# Implementation Plan: Scan windows + daily auto-run

Source specs: `spec/capability-map.md`, `spec/SPEC-scan-window.md`, `spec/SPEC-daily-auto-run.md`
Task list: `tasks/todo.md`

## Overview

Replace the fixed 7-day window with rolling 15 / 30 / custom 1–90 days (Fold 6–only UI with cover/inner previews),
then add a WorkManager job that decrypts the nightly backup, builds a rolling 15-day inventory and overwrites
two files in a user-chosen folder.

## Execution model

- Lead: Claude (this session). Workers: Orca `antigravity` agents on Gemini 4 Hydrogen.
- Each worker gets its own child Git worktree + branch (`new-child`), commits there, does not push.
  The lead reviews each branch and merges into `feat/scan-window-auto-run`.
- Interface contracts below are fixed up front so parallel tasks don't need each other's code.

## Architecture Decisions

- Window = `Long` day count; reuses the existing `months: Long` plumbing (renamed `days`). No sealed classes.
- Picker UI is stateless composables (`ScanWindowPicker`, `CustomDaysDialog`) so they can be built and previewed in parallel with ViewModel work.
- Decryption core is pulled out of `DecryptionForegroundService` into `BackupDecryptor.decrypt(context, uri, hexKey, onProgress): File` so the worker reuses it without the service.
- Scan + export logic moves from `ChatViewModel` into `InventoryPipeline` (plain class); ViewModel and worker both call it.
- Folder output uses platform `DocumentsContract` — no `documentfile` dependency. Only new dependency: `androidx.work:work-runtime-ktx`.

## Interface contracts (fixed before dispatch)

```kotlin
// core-crypto: core/inventory/InventoryWindow.kt
object InventoryWindow {
    const val FIFTEEN_DAYS = 15L; const val ONE_MONTH = 30L; const val MIN_DAYS = 1L; const val MAX_DAYS = 90L
    fun cutoff(latestMessageDate: LocalDate, days: Long): LocalDate
    fun suffix(days: Long): String          // "15d"
    fun databaseName(days: Long): String    // "listings_15d.db"
}
// app: ui/components/ScanWindowPicker.kt
@Composable fun ScanWindowPicker(selectedDays: Long, onSelect: (Long) -> Unit, modifier: Modifier = Modifier)
@Composable fun CustomDaysDialog(initialDays: Long, onConfirm: (Long) -> Unit, onDismiss: () -> Unit)
// app: ui/fold/Fold6Previews.kt
@Preview(name = "Fold6 cover", widthDp = 369, heightDp = 905, densityDpi... ) annotation class Fold6CoverPreview
@Preview(name = "Fold6 inner", widthDp = 707, heightDp = 823) annotation class Fold6InnerPreview
// app: core/service/BackupDecryptor.kt
object BackupDecryptor { suspend fun decrypt(context: Context, source: Uri, hexKey: String, onProgress: (Long, Long) -> Unit): File }
// app: core/auto/AutoRunWorker.kt, AutoRunSettings.kt
class AutoRunWorker(ctx, params) : CoroutineWorker   // unique work name "daily_auto_run"
object AutoRunSettings { isEnabled / backupTreeUri / outputTreeUri / schedule(ctx) / cancel(ctx) }
// app: core/inventory/InventoryPipeline.kt
class InventoryPipeline(context: Context) {
    suspend fun buildStore(sourceDb: File, days: Long, forceRefresh: Boolean, onProgress: ((Int, String) -> Unit)?): Pair<File, File>
    suspend fun writeMasterCsv(listingsDb: File, parsedCacheDb: File, out: OutputStream, onRow: (Int) -> Unit = {}): Int
    suspend fun writeAllProjectsZip(listingsDb: File, parsedCacheDb: File, days: Long, out: OutputStream): Int
}
```

## Dependency graph and waves

```
Wave A (parallel): T1 window core   T2 picker+previews   T6 BackupDecryptor   T7 settings+scheduling skeleton
Wave B:            T3 wire window (needs T1,T2)          T4 docs (needs T1)
   ── Checkpoint 1 ──
Wave C:            T5 InventoryPipeline extraction (needs T3)
Wave D:            T8 worker logic (needs T5,T6,T7)
   ── Checkpoint 2 ──
```

## Risks and Mitigations

| Risk | Impact | Mitigation |
|---|---|---|
| No Android SDK locally → app module can't compile; workers edit Compose blind | High | Install SDK cmdline tools before dispatch (open question 1); otherwise compile only at checkpoints via CI |
| CI `workflow_dispatch` creates a public GitHub release every run | Med | Don't use CI for branch builds; or gate the release step on `main` |
| Parallel workers touch the same file | Med | Wave A tasks own disjoint files; ViewModel changes serialized (T3 → T5) |
| `InventoryPipeline` extraction changes export behaviour | High | Pure move, no logic edits; manual check of scan + 3 exports at Checkpoint 2 |
| WhatsApp backup file replaced nightly breaks a single-file URI | Med | Persist tree URI on `Databases`, resolve `msgstore.db.crypt15` each run |
| Gemini output quality on Kotlin/Compose | Med | Small tasks with fixed contracts; lead reviews every diff before merging |

## Open Questions

1. OK to install the Android SDK command-line tools (Homebrew cask + `platforms;android-35`, `build-tools`, ~1.5 GB) so `assembleDebug` runs locally? JDK 21 is already installed (Homebrew).
2. OK to register the clone `~/orca/workspaces/Desktop/whatsapp-listings-extractor` as an Orca project so workers get child worktrees of it?
