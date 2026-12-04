# Tasks: Scan windows + daily auto-run

Plan: `tasks/plan.md`. Specs: `spec/`. Common commands:
- Tests: `JAVA_HOME=/opt/homebrew/opt/openjdk@21 ./gradlew :core-crypto:test`
- Build: `JAVA_HOME=/opt/homebrew/opt/openjdk@21 ./gradlew assembleDebug` (needs Android SDK)

## Wave A — parallel

### ✅ Task 1: Rolling day-count window in core-crypto  [S]
**Description:** Rewrite `InventoryWindow` to the day-count contract; update CSV file naming and the JVM runner (30 days).
**Acceptance:**
- [x] `cutoff(D, N) == D.minusDays(N)`; N outside 1–90 throws `IllegalArgumentException`
- [x] `suffix`/`databaseName`/`subExcelFileName` use `Nd`; `LAST_WEEK`/`THREE_MONTHS` removed from core-crypto
- [x] `InventoryWindowTest` replaced with the cases listed in SPEC-scan-window "Testing Strategy"
**Verify:** `./gradlew :core-crypto:test` all green
**Depends:** none
**Files:** `core-crypto/.../inventory/InventoryWindow.kt`, `InventoryCsvWriter.kt`, `InventoryRunner.kt`, `core-crypto/src/test/.../InventoryWindowTest.kt`

### ✅ Task 2: Window picker composables + Fold 6 previews  [S]
**Description:** Stateless `ScanWindowPicker` (segmented `15 days | 1 month | Custom`) and `CustomDaysDialog` (digits only, 1–90, Save disabled otherwise), plus `Fold6CoverPreview`/`Fold6InnerPreview` annotations and previews of both components.
**Acceptance:**
- [x] Signatures match the contract in plan.md; no ViewModel references
- [x] Custom segment shows the current custom value ("Custom · 45d") when selected
- [x] Previews exist for cover and inner sizes
**Verify:** compiles (`assembleDebug`); previews render without clipping
**Depends:** none (uses literal 15/30/1/90 or `InventoryWindow` constants per contract)
**Files:** `app/.../ui/components/ScanWindowPicker.kt` (new), `app/.../ui/fold/Fold6Previews.kt` (new)

### ✅ Task 6: Extract BackupDecryptor from the foreground service  [S]
**Description:** Move the decrypt → validate → atomic rename body of `DecryptionForegroundService.startDecryption` into `BackupDecryptor.decrypt(...)`; the service calls it and keeps notifications/progress state. No behaviour change.
**Acceptance:**
- [x] Service behaviour unchanged (same progress states, same output file `msgstore_decrypted.db`)
- [x] `BackupDecryptor` has no reference to service, notifications or `_progressState`
- [x] Storage preflight stays in the shared path
**Verify:** compiles; manual decrypt on device at Checkpoint 2
**Depends:** none
**Files:** `app/.../core/service/BackupDecryptor.kt` (new), `DecryptionForegroundService.kt`

### ✅ Task 7: Auto-run settings, folder pickers and scheduling skeleton  [M]
**Description:** Add `work-runtime-ktx`; `AutoRunSettings` (prefs, persisted tree URIs, `schedule` = unique periodic 24 h work with initial delay to next 03:00, battery/storage-not-low constraints, `UPDATE` policy; `cancel`); `AutoRunWorker` skeleton returning `Result.success()`; Settings screen "Daily auto-run" section (toggle blocked with explanation if no remembered key; pick backup folder; pick output folder). Fold 6 cover/inner previews for the section.
**Acceptance:**
- [x] Toggle on + both folders picked → work enqueued; toggle off → cancelled
- [x] Tree URIs persisted with `takePersistableUriPermission` (read; read+write for output)
- [x] Manifest still has no `INTERNET`
**Verify:** compiles; `adb shell dumpsys jobscheduler | grep whatsappdecryptor` shows the job after enabling
**Depends:** none
**Files:** `app/build.gradle.kts`, `app/.../core/auto/AutoRunSettings.kt` (new), `app/.../core/auto/AutoRunWorker.kt` (new), `app/.../ui/screens/SettingsScreen.kt`, `AndroidManifest.xml` (only if needed)

## Wave B

### ✅ Task 3: Wire the window through the app  [M]
**Description:** `ChatViewModel` holds `scanWindowDays` (persisted in `app_prefs` as `scan_window_days`, default 30), rescans on change, deletes stale `listings_*.db` except selected + 15d; `ProjectInventoryScreen` shows `ScanWindowPicker` and "Last N days" labels; `MainActivity` passes the selected window everywhere it passed `LAST_WEEK`.
**Acceptance:**
- [x] No `LAST_WEEK`/`THREE_MONTHS`/"Last 7 days" left anywhere (`grep -rn` clean)
- [x] Choice survives restart; fresh install = 30
- [x] Screen previews (cover + inner) with fake state
**Verify:** `assembleDebug`; on-device scan with 15 and custom 45
**Depends:** T1, T2
**Files:** `ChatViewModel.kt`, `ProjectInventoryScreen.kt`, `MainActivity.kt`

### ✅ Task 4: Docs for the new windows  [XS]
**Description:** Update README "CSV export" bullet and `runInventory` comment, and `INVENTORY_EXPORT.md` to rolling 15/30/custom days.
**Acceptance:** [ ] No mention of 7 days, 1 month calendar or 3 months remains
**Verify:** `grep -n "7 days\|3 months" README.md INVENTORY_EXPORT.md` empty
**Depends:** T1
**Files:** `README.md`, `INVENTORY_EXPORT.md`

## Checkpoint 1: scan-window done
- [x] `:core-crypto:test` green (43), `assembleDebug` green, no INTERNET in merged manifest
- [ ] On the Fold 6: picker on cover and inner, 15 / 30 / custom scans, exports named `_Nd`
- [ ] Human review before Wave C

## Wave C

### ✅ Task 5: Extract InventoryPipeline from ChatViewModel  [M]
**Description:** Move `getOrCreateActiveStore` and the master-CSV / ZIP writing bodies into `InventoryPipeline` per contract; ViewModel keeps state flows and calls the pipeline. Pure move.
**Acceptance:**
- [x] ViewModel no longer opens `StreamingInventoryStore` directly for scan/master/ZIP
- [x] Export outputs byte-identical for the same backup and window (compare before/after files)
**Verify:** `assembleDebug`; on-device scan + master CSV + ZIP + single-project export
**Depends:** T3
**Files:** `app/.../core/inventory/InventoryPipeline.kt` (new), `ChatViewModel.kt`

## Wave D

### ✅ Task 8: Auto-run worker logic  [M]
**Description:** Implement `AutoRunWorker`: resolve `msgstore.db.crypt15` in backup tree; skip if lastModified unchanged; `setForeground` (dataSync) with progress; key via `KeyStorageManager`; `BackupDecryptor`; `InventoryPipeline` 15 d forced; write to staging then copy into output docs `Master Inventory 15d.csv` and `All Projects 15d.zip` (create-or-find, mode `"wt"`); success/failure notifications; `retry` if app scan/decrypt active.
**Acceptance:**
- [x] Second run overwrites, no dated copies
- [x] Each failure cause (no key, lost permission, no backup, low space) gives a named notification and leaves yesterday's files intact
- [x] Manual window choice untouched by a run
**Verify:** `assembleDebug`; force run on device twice; revoke permission → failure notification
**Depends:** T5, T6, T7
**Files:** `app/.../core/auto/AutoRunWorker.kt`, `app/.../core/auto/OutputFolderWriter.kt` (new)

## Checkpoint 2: complete
- [ ] All SPEC-daily-auto-run success criteria checked on the Fold 6
- [x] `INTERNET` absent from merged manifest
- [ ] Human review, then PR
