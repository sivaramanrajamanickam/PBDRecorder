# PBD Recorder

An Android app for recording **PBD (Pentaksiran Bilik Darjah)** scores for your students and keeping them in **Google Sheets**.

## What it does

- **Years → Classes → Students.** Add, rename or delete each. Add students by typing/pasting names (one per line) or by importing a **CSV** or **Excel (.xlsx)** file. The importer uses the column headed *Name* / *Nama* if there is one.
- **Record.** Pick a session date (today by default) and one or two **learning standards** (e.g. `1.1.2`). Tap **TP 1–6** for each student. Tap the same TP again to clear it.
- **Notes, two kinds.**
  - *Student note*: for one student on one learning standard.
  - *Class note*: for the whole class, for one learning standard on one session date.
  Notes and dates stay hidden in the app until you switch on **Show notes** / **Show dates**.
- **Table.** A spreadsheet-style overview of every student and standard. Tap a cell to change it; tap a standard heading to record, rename or delete it.
- **Sessions.** Every time a class filled a learning standard, grouped by date, with how many scored, average TP, TP spread and the class note.
- **Works offline.** Everything is saved on the phone first and uploaded to Google Sheets a few seconds after each change (or with **Sync now**).
- **Crash reports.** If the app crashes, the report is shown on the next launch with Share / Copy. Settings → Crash reports keeps the last 20 (sync errors too).

## The Google Sheet

The app creates one spreadsheet named **PBD Recorder** in your Drive (it can only see files it created):

| Tab | Contents |
| --- | --- |
| `Sessions` | Date · Year · Class · Learning standard · Students scored · Average TP · TP1–TP6 counts · Class note |
| `History` | Every score: Date · Year · Class · Learning standard · No · Name · TP · Student note |
| `<Year> - <Class>` | One tab per class. Row 1: No, Name, then for each standard a TP column and a *Note* column. Row 2 *Date filled* and row 3 *Class note* (hidden). Students from row 4. |

Date/class-note rows and student-note columns are **hidden in the sheet** unless you turn off *Settings → Hide dates & notes in the sheet* (or unhide them in Sheets; the next sync hides them again while that setting is on).

The sheet is a **mirror** of the app: the app rewrites it on each sync, so make changes in the app, not in the sheet. Add your own tabs freely; the app leaves other tabs alone.

## One-time Google Cloud setup (needed for sign-in)

Google only allows an app to use Google sign-in after it is registered. This is free and takes about 10 minutes.

1. Open <https://console.cloud.google.com/> signed in with the Google account you will use, and **create a project** (e.g. "PBD Recorder").
2. **APIs & Services → Library**: search **Google Sheets API** → **Enable**.
3. **APIs & Services → OAuth consent screen** (now called *Google Auth Platform*):
   - App name: PBD Recorder, support email: your Gmail, User type: **External**.
   - **Audience → Test users → Add users**: add your Gmail address.
   - (Scopes do not need to be added here.)
4. **APIs & Services → Credentials → Create credentials → OAuth client ID**:
   - Application type: **Android**
   - Package name: `app.pbdrecorder`
   - SHA-1 certificate fingerprint: `E5:E3:18:C6:54:C5:4C:74:C6:00:C3:E0:F3:1D:A2:17:1A:42:3A:85`
   - Create. (No need to download anything.)
5. Install the APK, open **Settings → Sign in with Google**, pick your account and allow access. You will see a "Google hasn't verified this app" screen: tap **Continue** (it's your own app).

The package name and SHA-1 are also shown in the app under *Settings → Google Cloud setup* with Copy buttons.

Every build is signed with the same key (`app/pbd-keystore.jks`), so the SHA-1 never changes between updates.

## Building

GitHub Actions builds a debug APK on every push (`.github/workflows/build.yml`). Download it from the run's **Artifacts** (`pbdrecorder-debug-apk`).

Stack: Kotlin, Jetpack Compose (Material 3), SQLite, Google Play services Authorization API, plain HTTPS calls to the Sheets API (no heavy Google client libraries, to keep it light on low-RAM phones).
