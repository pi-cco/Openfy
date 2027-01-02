<div align="center">

# Openfy

**A personal, offline-first Android music player.**
No ads. No subscriptions. No social clutter. Just your music.

![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84?style=flat-square&logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=flat-square&logo=kotlin&logoColor=white)
![Media3](https://img.shields.io/badge/Media3-ExoPlayer-4285F4?style=flat-square)
![Room](https://img.shields.io/badge/Database-Room%20v5-555555?style=flat-square)
![Version](https://img.shields.io/badge/Version-1.1.0-111111?style=flat-square)

</div>

> **Important:** Openfy is intended only for content you own or are legally permitted to access, play, and store. You alone are responsible for your use of the app. Read the [Legal & responsible use](#legal--responsible-use) section before using it, and acknowledge it on first launch.

---

## Features

### Design & Experience
- **Modern dark UI** with bundled **Plus Jakarta Sans** typography, edge-to-edge transparent headers, and smooth animations.
- **Dynamic artwork theming** — accents on the mini player, full player, lyrics card, and album/genre sheets adapt to the current cover art.
- **Floating mini player** with animated equalizer indicator, favorite, quick download, play/pause, and **horizontal swipe** to skip tracks. Stale playback errors clear automatically once playback resumes.
- **Full-screen player** with **swipe left/right on the artwork** to change tracks, swipe down to dismiss, interactive synced lyrics (tap any line to seek, full-screen view, copy, saved locally after first fetch for offline use), and **Delete from device** inside the 3-dots menu.
- **Modern `ModalBottomSheet`s** for track options, settings, download queue, playback speed, and sleep timer.
- **Keyboard-aware bottom navigation** — the mini player and tab bar stay above the on-screen keyboard so Home and other tabs remain tappable while typing.

### Playback & Queue
- **Smart playback modes** — local collection **Shuffle**, **Repeat**, and **Global shuffle** (cross-collection mode that plays through its pool without repeats).
- **Hardened queue & history** — drag-to-reorder upcoming tracks, **Play next**, **Add to queue**, clear upcoming, remove from queue, and consistent history cursor handling across rapid skips.
- **Configurable crossfade** (`Off` to `12s`) fading out the ending track and fading in the next.
- **Playback speed presets** (`0.5x` – `2.0x`).
- **Enhanced sleep timer** — presets, **End of track**, custom minutes, and `+5 min` extension.
- **Background playback** via Media3 `MediaLibrarySession` with lock-screen/notification artwork, headset/output-switcher controls, and **saved resume position** across restarts.

### Library & Albums
- Grouped by **All / Artists / Albums / Genres / Playlists / Recent** with sorting (**Recently added**, **Title A–Z**, **Artist**, **Most played**, **Duration**), inline search, and batch multi-select.
- **Full song actions everywhere** — 3-dots menu and long-press multi-select work inside **Albums** and **Genres** sheets just like in **All** view.
- **Complete album tracklists** — downloaded albums also show missing tracks (dimmed, with **Download** and **3-dots**). Automatic album playback only queues **downloaded** songs; tapping a missing track directly streams just that song. Album sheet counts, ordering, and numbering reflect the full merged tracklist.
- **Safe deletions** — deleting tracks or playlists and removing items from playlists or favourites always ask for confirmation first.
- **Polish** — accurate singular/plural labels (`1 play`, `2 plays`), non-clipped headers and filter chips, and clean card text wrapping.
- **Artist pages** — preview up to 5 online albums not yet downloaded, expand with **Load all**, and refresh on demand (7-day local metadata cache).
- **Playlists & Favourites** — create, rename, reorder, filter in-playlist, and **Download missing** tracks.
- **Playlist importing** — import public playlists from supported external services via URL while preserving track order, artwork, and metadata, avoiding duplicates, and linking tracks already downloaded locally.
- **Library export migration** — automatically detects legitimately accessible library export files (`Playlist*.json`, `YourLibrary.json`, GDPR `.zip`, `.csv`, `.m3u/.m3u8`) on first launch without touching private app data of other services, remembers declined prompts, supports manual file picking via Android's document picker, and resumes interrupted migrations safely.
- **Song details** — use **Edit details** to change a download’s title, artist, album and genre. Title, artist and album edits follow the song into playlists and favourites.
- **Library repair** — the update removes repeated credits and fills missing playlist and favourite albums from downloads on the device. For swapped names or incorrect albums, open **Settings → Library → Repair song details → Scan**. This optional check sends song IDs to the online catalog. Review title and artist changes separately from album changes, since the catalog may list a different release. Select the changes you want and tap **Apply**. Repairs keep audio files, playlist order and play history intact.
- **Bottom tabs** — Tap any tab to return to its main screen. Artist and playlist screens keep the tab you opened them from highlighted.
- **Song radio** — Start a radio from a song’s menu or from **Song radios for you** on Home. The starting song plays first, followed by up to 24 tracks ranked by shared artist, album, genre and playlists. Radios can use downloaded songs offline and supplement sparse queues from the catalog when online. The radio ends when its queue runs out.
- **Album grouping** — albums with the same name are separated by lead artist. Songs keep their guest credits.
- **Duplicate downloads** — matching source IDs identify the same recording. For different IDs, the title and artist have to match, and two known albums must agree before a song can be skipped or replaced.

### In-App Updates
- **GitHub Releases auto-updater** — checks stable releases asynchronously on startup (respecting Offline only and configurable in **Settings → APP UPDATES**), shows changelog and download progress, verifies APK size, SHA-256 digest, package ID, and signing key compatibility, and hands off to Android's package installer via `FileProvider`.

### Search & Low-Data Discovery
- **Online catalog search** without an official API key, upload-age filtering, long-press multi-select, and direct artist navigation.
- **Clear connection feedback** — search, artist refresh, and downloads pre-check connectivity and show a readable error instead of silently returning empty results.
- **Complete song metadata** — search results and downloads fill in missing duration, album, genre, and artwork from open metadata APIs; collection cards avoid duplicated labels like `Album · Album`.
- **Instant clear** — clearing the search bar cancels in-flight requests and jumps right back to **Recent searches**, **Discover for you**, and **Browse all**.
- **Discover for you** — personalized discovery cards computed locally from your play counts, favorites, and recency (zero extra network calls).
- **Live-cached genres** — real genres fetched from a public metadata service and cached for 7 days (skipped automatically in **Offline only** or **Low data** mode).
- **Fast album preview** - non-downloaded online albums can show their tracklist quickly, resolving exact artist+title matches on the video catalog lazily right before playback or download.

### Downloads & Storage
- **Choose your storage location** in **Settings → DATA & DOWNLOADS → Download location** (**Internal storage** or **SD card** with live free space, zero extra storage permissions).
- **Automatic migration** — switching storage safely moves existing downloaded files (copy → verify size → update DB → remove old).
- **Smart SD card fallback** — if the SD card is removed, new downloads fall back to Internal storage with a warning; when the card returns, Openfy prompts you to move those songs back.
- **Wi-Fi only / Cellular** download network controls, duplicate handling (**Ask / Replace / Keep both / Skip**), automatic retry, and stream cache management.
- **Friendly download feedback** — connectivity is checked before queuing and when resuming, long failure messages scroll smoothly with retry/dismiss actions, and the status pill clears itself once the queue finishes instead of lingering on Search.

---

## Audio Pipeline

1. **Search:** public music/video catalog endpoints with parallel category queries and open-source extractor fallback.
2. **Metadata & Discography:** public metadata APIs (exact-artist discography, album tracklists, genres) cached locally for 7 days.
3. **Resolve:** direct audio stream extraction with fast reachability probe and audio-only HLS VOD fallback, followed by alternative extractor/converter fallbacks with automatic one-shot playback error recovery.
4. **Stream & Cache:** streamed via Media3 ExoPlayer (with HLS support) and cached in `cacheDir` (local downloaded files bypass the stream cache).
5. **Download:** saved in its native audio container (`.m4a`, `.webm`, `.ogg`, or `.mp3`) inside the app-owned Music directory (`Android/data/com.openfy.app/files/Music/Openfy`) on Internal storage or your SD card.

---

## Legal & Responsible Use

**Read this carefully before installing or opening Openfy. The app requires you to acknowledge this notice on first launch.**

1. **No affiliation or endorsement.** Openfy is an independent, personal, sideloaded project. It is **not** affiliated with, approved by, sponsored by, or endorsed by any music platform, streaming service, or rights holder. All third-party names and trademarks belong to their respective owners.
2. **Authorized content only.** Openfy is designed for **copyright-free, public-domain, owned, or otherwise explicitly authorized content** (for example, your own recordings, licensed material, or music you have permission from the rights holder to access, copy, and store). You must determine whether you have the right to stream or download each item before using it.
3. **No authorization for copyrighted material.** Openfy grants **no license, permission, or authorization** to access, stream, extract, convert, or download copyrighted, paywalled, or restricted works. Circumventing access controls, DRM, or platform restrictions, or reproducing/distributing copyrighted music without permission, may violate copyright law, anti-circumvention laws, and the terms of service of third-party platforms.
4. **Full responsibility rests with you; all responsibility is declined.** **Any** use of Openfy is **solely and entirely your responsibility**, including everything you search for, stream, import, convert, download, store, share, or play, and all legal, financial, and other consequences of that use. Any claims, fines, account actions, or penalties arising from inappropriate or infringing use are yours alone. The developer **declines all responsibility and liability** for any use of the app and provides it strictly "as is", without warranties of any kind.
5. **Import scope.** Playlist imports use only links or export files you explicitly provide, and never read private app data of other installed apps.
6. **Third-party endpoints.** Search, metadata, and audio resolution use third-party, community, or undocumented endpoints. They can change, rate-limit, return incomplete data, or stop working without notice; availability and accuracy are not guaranteed. Review the terms of service of any service you choose to access.
7. **Your choice.** If you do not agree with this notice, do not accept it, exit the app, and uninstall it. The notice is also available anytime in **Settings -> LEGAL -> Legal & responsible use**.

---

## Build & Install

### Requirements
- **JDK 17+**
- **Android SDK** platform `34` & build-tools `34+`
- Android **8.0+ (API 26)** device for sideloading

### Build & Run Tests
```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
```

### Install via ADB
```powershell
adb devices
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

### Optional Endpoint & Key Configuration
No private credentials are bundled in this repository. Public/community fallback endpoints have defaults; you can override them with environment variables or in the untracked `local.properties` file:

| Environment variable | `local.properties` key | Purpose |
|---|---|---|
| `OPENFY_FALLBACK_AUDIO_ENDPOINT` | `openfy.fallbackAudioEndpoint` | Audio mirror base URL |
| `OPENFY_CONVERTER_ENDPOINT` | `openfy.converterEndpoint` | Keyed converter endpoint |
| `OPENFY_CONVERTER_API_KEY` | `openfy.converterApiKey` | API key for the keyed converter (provider disabled when empty) |
| `OPENFY_SECONDARY_CONVERTER_ENDPOINT` | `openfy.secondaryConverterEndpoint` | Secondary converter base URL |
| `OPENFY_CATALOG_CLIENT_KEY` | `openfy.catalogClientKey` | Optional override for the public catalog API client key (read from the public web client when blank) |

The release workflow uses the repository's signing secrets (`OPENFY_KEYSTORE_*`) and never commits a keystore or key file.

### Automated Releases (GitHub Actions)
Pushing a version tag matching `v*` triggers `.github/workflows/release.yml`, which runs all JVM unit tests, builds the APK, uploads it as a workflow artifact, and publishes a GitHub Release with auto-generated release notes:

```bash
git tag v1.0.0
git push origin v1.0.0
```

You can also trigger it manually from **Actions → Release → Run workflow**.

---

## Credits & Tech Stack

- **[Kotlin](https://kotlinlang.org/)** & **[Jetpack Compose](https://developer.android.com/compose)** (Material 3)
- **[AndroidX Media3 / ExoPlayer](https://developer.android.com/media/media3)** — playback, caching, and `MediaLibrarySession`
- **[Room](https://developer.android.com/training/data-storage/room)** — local persistence (schema v5 with migrations)
- **[NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor)** - online video/audio extraction fallback
- **[Coil](https://coil-kt.github.io/coil/)** — image loading and caching
- **[OkHttp](https://square.github.io/okhttp/)** — networking
- Public metadata APIs — exact-artist discography, album tracklists, and genres
- Community audio resolution fallback services
- **Plus Jakarta Sans** — bundled UI typeface

---

## Privacy & Licensing

- See [PRIVACY.md](PRIVACY.md) for data handling and third-party endpoint details.
- Openfy's own code is licensed under the **GNU General Public License v3.0 or later** (full text in [LICENSE](LICENSE)); bundled fonts and third-party dependencies are attributed in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## Notes

- This is a personal sideloaded project — no Play Store listing, no telemetry, no accounts. It targets Android API 34 and uses direct APK installation for in-app updates.
- Provider endpoints and keys are configured at build time as described above.
- See `AGENTS.md` for architecture conventions and validation commands.

