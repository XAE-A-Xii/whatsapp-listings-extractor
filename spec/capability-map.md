# Capability Map: Scan windows and daily auto-run

| Module id | Responsibility | Depends on |
|---|---|---|
| scan-window | Rolling N-day scan window (15 / 30 / custom 1–90), picker UI, persisted choice, exports follow it | — |
| daily-auto-run | Persisted backup-folder access, daily WorkManager job, rolling 15-day CSV + ZIP written to a user-chosen folder, notification | scan-window |

Build order: scan-window → daily-auto-run

Specs: [SPEC-scan-window.md](SPEC-scan-window.md), [SPEC-daily-auto-run.md](SPEC-daily-auto-run.md)
