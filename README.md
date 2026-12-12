# JUNIVERSALCOPY — Universal Copy Mode (v2)

A native Android app (Kotlin, Room, Material 3) for copying text from
anywhere on the screen, **without leaving the app you are in** — modelled
on the original Universal Copy flow. Languages: **Bangla + English only**.

## How it works

### Copy Mode (in-place selection)
1. While looking at any app, pull down the Quick Settings panel and tap
   the **Copy Mode** tile (or tap the big button on the app's Home).
2. Highlight boxes appear over the text already on that same screen.
3. Tap the boxes you want, tap **কপি করো (Copy)** — done. You never
   leave the app, and no screenshot is taken.

This uses an Android **AccessibilityService**: when (and only when) you
activate Copy Mode, it reads the visible window's text nodes and draws
the boxes in an accessibility overlay window. It does not watch the
screen in the background, perform gestures, or send anything anywhere.

One-time setup: switch on **JUNIVERSALCOPY Copy Mode** in Android
Settings → Accessibility (the app's Home screen guides you), and add
the Copy Mode Quick Settings tile.

### Scanner (text inside images/video)
For text that has no selectable nodes — photos, videos, scanned PDFs —
tap **Scanner** in the overlay bar (or on Home). After the standard
Android screen-capture consent, one frame is captured and shown
full-screen with tappable OCR line boxes and the same bottom bar.
Copying or closing returns to the previous app. Gallery images can be
scanned too.

- English: Google ML Kit (bundled model, offline, line bounding boxes).
- Bangla: Tesseract (ML Kit has no Bengali model); the `ben` language
  data downloads once on first use, then works offline. Line boxes come
  from Tesseract's hOCR output.

### Saved Copies (Room)
Every copy is saved automatically and permanently in the on-device Room
database (`juniversalcopy.db`, unchanged from v1 so existing saves
survive the update), newest first, with date/time and source. Search,
favorites + filter, edit, delete, share, copy again, Clear All with
confirmation. Data survives restarts and updates and is never uploaded.

### More ways in
Share text into the app, use the JUNIVERSALCOPY entry in other apps'
text-selection menu, and optionally auto-save clipboard text when the
app comes to the front (off by default; Android does not let background
apps read the clipboard).

## Privacy

Everything is on-device. The accessibility service reads screen text
only at the moment you activate Copy Mode, solely to draw the boxes.
Scanner screenshots live in memory only and are never saved or
uploaded. The only network use is the one-time Bangla language-data
download. See PRIVACY.md.

## Build

Requirements: JDK 17+, Android SDK 36 (compile), Gradle 8.14+.

```bash
gradle assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
gradle assembleRelease        # app/build/outputs/apk/release/app-release.apk
gradle testDebugUnitTest      # JVM unit tests
```

The release build is signed with the local debug keystore so the APK is
installable for personal testing. That is **not** a Play Store key:
before publishing, create a private release keystore, keep it outside
git, and point `signingConfigs` in `app/build.gradle.kts` at it (in CI,
supply it through encrypted secrets).

## GitHub Actions

`.github/workflows/build-apk.yml` builds debug + release APKs on every
push to `main`, runs unit tests, uploads artifacts and publishes a
GitHub Release (`apk-<run_number>`) with both APKs attached.

## Install

Download `juniversalcopy.apk` from the latest GitHub Release, open it on
the phone and allow installation ("Install anyway" if Android warns —
this is a personally built test APK; it installs as an update over v1).
Open the app, follow the setup card to enable the Accessibility
service, add the Copy Mode tile, then use it from any app.

## Known Android limits (by design, not bugs)

- Some apps (games, some video players, DRM content) expose no text
  nodes; Copy Mode then offers Scanner instead. DRM-protected video may
  capture as a black frame in Scanner.
- Scanner capture always needs Android's consent dialog; silent capture
  is not possible and is not attempted.
- Background apps cannot read the clipboard (Android 10+), so the
  optional clipboard auto-save collects text when this app comes to the
  front.
- Bangla OCR needs a one-time language-data download.

## Project layout

```
app/src/main/java/com/md/juniversalcopy/
  access/    AccessibilityService + in-place selection overlay
  capture/   Quick Settings tile, activation trampoline, Scanner capture
  data/      Room entity, DAO, database, repository, settings
  ocr/       ML Kit (English) + Tesseract (Bangla) engine, hOCR parsing
  ui/        Home / Saved Copies / Settings, selection view, scanner screen
```
