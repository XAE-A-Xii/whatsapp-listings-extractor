# WA Decryptor

**An Android app that turns months of property messages in WhatsApp groups into one clean spreadsheet, without anything leaving the phone.**

I built it for my father. Property dealers post flats in WhatsApp groups as free text, and the same flat gets reposted again and again by different people. Finding what's really available meant going through hundreds of groups by hand.

This app opens your own encrypted WhatsApp backup on your phone, finds the listings in your group chats, marks the repeats and gives you a CSV.

[**Download the latest APK**](https://github.com/XAE-A-Xii/whatsapp-listings-extractor/releases/latest) (debug build, Android 11 or newer)

## What it does

A message like this (made-up name and number):

> Available for sale in M3m Capital 3 bhk 1665 outer facing middle floor @ 15600 paid 90% call Rahul 98XXXXXX10

becomes a row in the spreadsheet:

| Society | On my list | Floor | Phone | Price |
|---|---|---|---|---|
| M3M CAPITAL | IN | MIDDLE | 98XXXXXX10 | @ 15600 |

Each row also has columns for the sector, area, flat type, flat number and dealer name, plus the full message and whether it's a repeat.

- **Every morning, on its own.** Turn on the daily run and, from about 3 am, the app reads the newest backup, builds a fresh 15-day list and saves it to a folder you picked. It then sends a notification.
- **Any period you want.** 15 days, a month, or anything from 1 to 90 days.
- **Your own project list.** Societies you follow are marked "IN" and the rest "OUT". You can add your own, with other spellings.
- **One file or many.** One master CSV, one CSV per project, or a ZIP of them all.

## How it works

```mermaid
flowchart LR
    A["Your WhatsApp backup<br/>msgstore.db.crypt15"] --> B["Decrypt<br/>with your own 64-digit key"]
    B --> C["Read group messages<br/>read-only"]
    C --> D["Find listings<br/>with rules, not AI"]
    D --> E["Mark repeats"]
    E --> F["CSV or ZIP"]
```

- **Decryption.** WhatsApp's end-to-end encrypted backups use AES-256-GCM. The app works out the file key from your 64-digit key (HKDF with HMAC-SHA256), then decrypts and unpacks the backup as a stream, so a large backup never has to fit in memory. It checks the result before using it.
- **Finding listings.** Plain rules (regular expressions) instead of an AI model. They give the same answer every time, run on the phone, and cost nothing.
- **Repeats.** If a dealer posts the same message again, the earliest copy is kept. A different ad from the same dealer for the same society stays in the list, marked as a duplicate.

I did the whole job by hand before writing any code. The rules in this repo come from that.

```
app/          the Android app: Kotlin, Jetpack Compose, WorkManager
core-crypto/  decryption, reading, finding listings, export: plain Kotlin, no Android
```

Keeping the logic out of the Android part means it can be tested and run on a computer, without a phone.

## Privacy

- **No internet permission.** The app doesn't declare `INTERNET` and has no networking code, so it can't upload your chats.
- **Your backup, your key.** It only opens a backup you have the 64-digit key for.
- **Stays in private storage.** The decrypted database is kept in the app's own folder and left out of Android's backups. "Purge Decrypted Data" deletes it.
- **Saved key is optional.** If you choose "Remember Key", it's encrypted with a key held in the Android Keystore. The daily run needs this.
- **You decide what leaves.** Files go only where you share them, or to the folder you choose for the daily run.

Please use it only on backups and chats you're allowed to read, and be careful with the files it makes: they contain other people's phone numbers.

## Use it

1. In WhatsApp, open **Settings > Chats > Chat backup > End-to-end encrypted backup**, choose the 64-digit key and keep it safe.
2. Install the APK, pick `msgstore.db.crypt15` (usually in `WhatsApp/Databases`) and enter the key.
3. Open the inventory screen and export.

## Build it

You need JDK 21 and the Android SDK (API 35).

```bash
./gradlew :app:assembleDebug     # the app
./gradlew :core-crypto:test      # 43 tests
```

To run it on a computer, put `msgstore.db.crypt15` and `backup_key.txt` in the folder **above** this one:

```bash
./gradlew :core-crypto:runDecrypt     # writes msgstore_decrypted.db
./gradlew :core-crypto:runInventory   # writes the last 30 days as a CSV
```

More on the export format is in [INVENTORY_EXPORT.md](INVENTORY_EXPORT.md).

## Limits

- Text messages in group chats only. Photos, voice notes and documents are skipped.
- The rules are tuned to Gurugram and Delhi property messages (BHK, crore, local project names). Another market would need its own rules.
- It reads WhatsApp's current database layout, not the older one.
- The screens are designed for one phone, the Galaxy Z Fold 6. Other sizes aren't a target yet.

## Made with

Kotlin, and AI coding tools: Cursor (now Grok Build), Claude and Gemini. I set the design: doing it by hand first, keeping everything on the phone, using rules instead of a model, and splitting out a part that can be tested without a phone.

The [wa-crypt-tools](https://github.com/ElDavoo/wa-crypt-tools) project documented WhatsApp's backup format. This app reads the same format with its own code, and one test checks its key step against that project's result.

## Licence

[MIT](LICENSE). The Android guide for AI tools in `.claude/skills/android-development` is by David Perez, under its own MIT licence.

Not connected to WhatsApp or Meta.
