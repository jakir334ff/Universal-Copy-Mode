# JUNIVERSALCOPY — Universal Copy Mode

A native Android app (Kotlin, Room, Material 3) that extracts text from
anywhere on the screen — images, videos, Facebook, Instagram, TikTok,
WhatsApp, websites, scanned PDFs and apps that disable text selection —
and permanently saves every copied text inside the app.

## Features

- **Quick Settings "Copy Mode" tile** (TileService): pull down the panel,
  tap the tile, grant screen-capture consent, and the app OCRs the screen
  you were looking at. Also startable from the Home screen, with a
  one-tap "add tile" button on Android 13+.
- **Screen capture** with the official MediaProjection API + a foreground
  service (Android 14+ requirements handled). Consent is asked every time;
  nothing is captured secretly and screenshots are never saved or uploaded.
- **OCR on the phone**
  - English/Latin and Hindi (Devanagari): Google ML Kit, bundled models.
  - Bengali and Arabic: ML Kit has no model for these scripts, so
    Tesseract is used; its language data downloads once on first use,
    then works offline.
  - Multiple languages can be enabled together in Settings.
- **Smart selection**: drag on the screenshot to OCR only a chosen area;
  switch between blocks / lines / words; tick pieces; copy selected or all;
  edit the full text before copying.
- **Saved Copies (Room Database)**: every copy is saved automatically and
  permanently, newest first, with date/time and source. Search, Favorites
  + filter, edit, delete, share, copy again, Clear All with confirmation.
  Data survives app restarts and updates and is never auto-deleted.
- **More ways in**: OCR an image from the gallery, share text into the app,
  use the JUNIVERSALCOPY entry in other apps' text-selection menu, and
  optionally auto-save clipboard text when the app comes to the front
  (off by default; Android does not let background apps read the clipboard).
- **Privacy**: OCR and storage are fully on-device. The only network use is
  the one-time Bengali/Arabic language-data download. See PRIVACY.md.

## Build

Requirements: JDK 17+, Android SDK 36 (compile), Gradle 8.14+.

```bash
gradle assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
gradle assembleRelease        # app/build/outputs/apk/release/app-release.apk
gradle testDebugUnitTest      # JVM unit tests
```

The release build is signed with the local debug keystore so the APK is
installable for personal testing. That is **not** a Play Store key: before
publishing, create a private release keystore, keep it outside git, and
point `signingConfigs` in `app/build.gradle.kts` at it (in CI, supply it
through encrypted secrets).

## GitHub Actions

`.github/workflows/build-apk.yml` builds debug + release APKs on every push
to `main`, uploads them as artifacts and publishes a GitHub Release with
both APKs attached.

## Install

Download `juniversalcopy.apk` from the latest GitHub Release (log in if the
repository is private), open it on the phone and allow installation. If
Android warns about an unknown app, choose "Install anyway" — this is a
personally built test APK. Then open the app, tap
"Quick Settings-এ Copy Mode টাইল যোগ করো", and add the tile.

## Known Android limits (by design, not bugs)

- Screen capture always needs the user's consent dialog; Android does not
  allow silent background capture, and this app does not try to bypass it.
- Background apps cannot read the clipboard (Android 10+), so copies made
  in other apps are collected when this app comes to the front, if that
  option is enabled in Settings.
- DRM-protected video (some streaming apps) captures as a black frame;
  Android blocks those pixels for every app.
- Bengali/Arabic OCR needs a one-time language-data download.

## Project layout

```
app/src/main/java/com/md/juniversalcopy/
  data/      Room entity, DAO, database, repository, settings
  ocr/       ML Kit + Tesseract engine, text cleaning
  capture/   Quick Settings tile, consent activity, capture service
  ui/        Main (Home / Saved Copies / Settings), result selection screen
```
