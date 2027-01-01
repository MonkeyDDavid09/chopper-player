# Chopper Player

A native Android local video player with a poster-wall library — VidHub-style
browsing, VLC/mpv-level playback. Works with files in **one folder or several**.

> **Status: alpha (v0.2.9-alpha).** Real installable APK, native Kotlin +
> Jetpack Compose + libmpv. Not a PWA, not a WebView wrapper. Expect rough
> edges; please report what breaks on your device.

## What it does

- **Local files only.** No cloud, NAS, SMB, Emby/Jellyfin/Plex, no accounts.
  Internet is used only for metadata scraping, subtitle download and the
  optional AI filename matching.
- **Filename-only recognition.** Point it at one folder or more (subfolders are
  scanned too); the folder name is never used for matching. The parser handles
  `S01E02`, `1x02`, `EP1100` (absolute anime numbering), multi-episode files,
  years, and quality/language tags (`2160p`, `WEB-DL`, `x265`, `Hindi`,
  `Dual Audio`, …).
- **Metadata scraping without baked keys:** TVMaze (shows + episode stills +
  cast and crew with faces), AniList with Kitsu fallback (anime + characters
  and voice actors with faces), Wikipedia/iTunes fallback (movies). Optional
  user-entered **TMDB token** in Settings for the best posters/backdrops/
  ratings/cast and crew, and for wide backdrops on TVMaze shows. Doubtful or
  missing matches go to *Others* instead of Movies/Shows, so no wrong poster
  is shown. Posters/metadata are cached for offline use.
- **Fix one episode, fix them all.** Manual fix-match searches all sources;
  applying a fix offers to fix the remaining episodes with the same naming
  pattern (with season/episode offset correction), remembers the pattern for
  future files, and never overwrites locked/manual matches.
- **Glass-style design:** frosted translucent cards, rounded posters and
  controls, soft colour glow behind the home screen, a full backdrop detail
  page, glass settings sheets and a compact player: small icon toolbar row
  (seek step, audio, subtitles, speed, aspect, lock, rotate, loop, next)
  above the seek bar, with play/pause in the centre. In-app updates check
  quietly on open and open the download page in the browser; a release tag
  with the same numbers no longer counts as a new version.
- **Rich detail screen:** large backdrop hero with rating, year, type,
  runtime and size; big Play/Resume pill with last position; genre chips;
  overview; crew and cast rows with round face photos, names and roles;
  season chips and horizontal episode cards
  with "View all" list; fix match and watched actions.
- **Categories + editable home screen:** Movies / Shows / Anime / Continue
  Watching / Recently Added / Others. Reorder, rename, show/hide home
  sections and change poster size; accent colour themes. Toggle the featured
  banner, poster ratings and bottom bar labels.
- **Several folders:** add more than one videos folder; remove any folder at
  any time.
- **Detailed settings:** Audio (preferred language, default volume, delay),
  Video (hardware decoding, default aspect ratio, deband), Subtitles (size,
  delay, visibility), Appearance (accent, poster size, nav labels), Player
  (default speed, seek step, double-tap play/pause, auto skip intro, auto
  skip outro, autoplay next, keep screen on).
- **In-app updates:** when the app opens it checks GitHub Releases quietly in
  the background. When a new version exists, Home shows a small banner and
  Settings → Updates has *Check for updates*. The update button opens the
  download page in your browser; open the downloaded APK to install it. The
  app does not request the "install unknown apps" permission.
- **mpv player engine** (mpv 0.42 / FFmpeg 9.1 via
  [libmpv-android](https://github.com/midasvo/libmpv-android)): MKV, MP4, AVI,
  MOV, WebM, TS, WMV, ISO and more; HEVC 10-bit, HDR tone-mapping, DTS/TrueHD
  downmix, styled ASS subtitles with embedded fonts, chapters, multiple
  audio/subtitle tracks. Subtitles use the Roboto font so words do not run
  together on phones with unusual system fonts.
- **Player features:** double-tap play/pause (option to use double-tap seek
  instead), swipe seek, swipe volume/brightness, hold for 2× speed and keep
  holding while swiping right for 3× or 4× (release returns to the chosen
  speed), speed control with 11 steps from 0.25× to 4×, audio/subtitle track picker, audio delay, subtitle delay and size
  adjustment, aspect ratio, rotate video, loop file, screen lock, resume,
  next-episode autoplay, picture-in-picture. A video is marked watched at 95%
  progress. Intro and end credits are skipped automatically using community
  times from [TheIntroDB](https://theintrodb.org) (no key needed; toggle in
  Settings → Player). Back gesture/button steps back
  inside the app (player → detail → home → previous tab) before it closes the
  app. The screen sleeps normally unless you turn on *Keep screen on while
  playing* in Settings.
- **Online subtitles:** TV episodes via Gestdown (no key needed);
  OpenSubtitles download with your own API key entered in Settings.
  External `.srt`/`.ass` next to a video are loaded automatically.
- **Optional Gemini AI key** (Settings, stored encrypted on-device): used only
  for hard/unmatched filenames. AI suggests a title, the metadata database
  verifies it. The app works fully without it; only filenames are sent,
  never video files.
- Phone + tablet layouts, arm64-v8a APK.

### Known alpha limits

- Certified Dolby Vision / Dolby Atmos and Blu-ray disc menus are licensed
  tech; such files play with HDR tone-mapping / audio downmix instead.
- Movie scraping without a TMDB token is best-effort (Wikipedia/iTunes).
- OpenSubtitles movie-subtitle download needs your own API key.
- Very heavy files (e.g. 4K AV1) are limited by device hardware, as in VLC.

## Install

Download `ChopperPlayer.apk` from the
[Releases](https://github.com/MonkeyDDavid09/chopper-player/releases) page or
from a workflow run's artifacts (Actions tab), then install it (allow
"install unknown apps" for your browser/file manager if Android asks).

First run: **Pick videos folder** → choose the folder with your files →
wait for scan + scraping → tap a poster → Play.

## Build

Requirements: JDK 21, Android SDK platform 37.2 + build-tools 36.1.0,
Gradle 9.9.4. minSdk 26, targetSdk 35, compileSdk 37.2, arm64-v8a only.

```bash
gradle :app:testDebugUnitTest   # filename parser unit tests
gradle :app:assembleDebug       # debug-signed APK
gradle :app:assembleRelease     # release APK (signed if keystore.properties exists)
```

Release signing (optional): create `keystore.properties` in the project root
(it is git-ignored — never commit it or the keystore):

```properties
storeFile=chopper-release.keystore
storePassword=...
keyAlias=...
keyPassword=...
```

GitHub Actions (`.github/workflows/build.yml`) builds and uploads the APK on
every push, and attaches it to a Release on `v*` tags. CI uses release signing
only if `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`
secrets are set; otherwise it produces a debug-signed APK. Note: debug-signed
and release-signed builds cannot update over each other.

> `build.sh` and `tools/fetch_deps.py` are helpers for the original build VM
> (no direct network/TCP for Java there); normal machines don't need them.

## Privacy

- Video files never leave the device. Playback and library work offline.
- Online calls: metadata search (title/year), subtitle search/download, and —
  only if you add a Gemini key — unmatched filenames for identification.
- API keys you enter are stored encrypted with the Android Keystore on your
  device. No keys are baked into the APK or this repo.

## Licences

This project is licensed under **GPL-3.0-or-later** (see `LICENSE`), because
the bundled playback engine is GPL:

- [libmpv-android](https://github.com/midasvo/libmpv-android) — mpv, FFmpeg,
  libplacebo, libass, dav1d (GPL-3.0-or-later / LGPL components).
  Corresponding source: https://github.com/midasvo/libmpv-android/releases
- Metadata: [TVMaze](https://www.tvmaze.com) (CC BY-SA),
  [AniList](https://anilist.co), [Kitsu](https://kitsu.io),
  Wikipedia/Wikimedia (CC BY-SA), [TheIntroDB](https://theintrodb.org)
  (intro/outro skip times). TMDB only with your own token; this product uses
  the TMDB API but is not endorsed or certified by TMDB.
- Subtitles: Gestdown (Addic7ed-sourced), OpenSubtitles (your own key).

No VidHub code, assets, logo or branding are used; the layout is an original
design inspired by poster-wall media libraries. All artwork and trademarks
belong to their respective owners.
