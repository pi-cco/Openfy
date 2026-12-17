# Openfy

A personal, sideloaded Android 8+ (API 26+) music app inspired by Spotify's core flow. No premium plans or social features.

**Use copyright-free content only.** Search and conversion use third-party/undocumented endpoints and can break or change without notice.

## What works in this build

- Spotify-style dark UI: bottom navigation, persistent mini player, full player screen.
- Mini player shows artwork, title and artist, with favorite, previous, play/pause and next controls. Tap it to open the full player.
- In-app YouTube search (NewPipeExtractor, no official API key).
- Recent searches are remembered and can be reused or cleared.
- Streaming uses a public Invidious JSON API to resolve a direct audio stream, then caches it temporarily. Nothing is saved permanently for streaming.
- Download selected tracks as real audio files via automatic provider fallback.
- Offline library grouped by **All / Artists / Genres / Favorites / Recent**.
- Favorite toggle works for streamed and downloaded tracks and is persisted.
- Editable genre per downloaded track.
- Queue, play from queue, shuffle, seek, sleep timer.
- Background playback with MediaSession notification controls.

## Audio pipeline

1. **Search:** NewPipeExtractor searches YouTube.
2. **Resolve:** the app asks a public Invidious instance for the video's audio formats. The returned Google URL is IP-bound, so it is rewritten through the instance with `local=true` and fetched by the app.
3. **Stream:** audio is downloaded into `cacheDir` and played by Media3 ExoPlayer. If Invidious fails, Cobalt/Vevioz converters and NewPipe direct streams are tried as fallbacks.
4. **Download:** the same resolved audio is saved permanently using its native extension (`.m4a`, `.webm`, `.ogg`, or `.mp3` when a converter supplied it). This avoids a lossy on-device re-encode and keeps downloads fast.

### Provider fallback

Configured in `app/src/main/java/com/openspotify/app/data/convert/ProviderConfig.kt`:

1. **Invidious** — public undocumented JSON API; returns direct audio formats.
2. **Cobalt** — community aggregator; replace with your own instance for reliability.
3. **Vevioz** — job-based converter fallback.

Some hosted instances use bot protection or verification challenges. The app reports those failures and tries the next provider; it does not attempt to bypass protection.

## Build

Requirements: JDK 17+, Android SDK platform 34 and build-tools 34+.

```powershell
.\gradlew.bat assembleDebug
```

APK: `app\build\outputs\apk\debug\app-debug.apk`

`local.properties` currently points at `C:\Users\giosu\AppData\Local\Android\Sdk`; adjust it on another machine.

## Install and test

Connect a device with USB debugging enabled, then:

```powershell
adb devices
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

Test checklist:

1. Search for a copyright-free song; confirm results and recent-search chip.
2. Tap play on one result; confirm mini player and notification controls.
3. Use favorite, previous, play/pause and next directly in the mini player.
4. Tap the mini player to open the full player; test seek, shuffle, queue tap and sleep timer.
5. Select 2 results and Download; confirm files appear in Library.
6. In Library, check Artists/Genres/Favorites/Recent tabs; set a genre and favorite a track.
7. Force-stop the app and reopen; confirm downloads and search history remain.

Downloads are stored in the app-owned directory:
`Android\data\com.openspotify.app\files\Music\OpenSpotify`. No storage permission is required.

## Notes

- YouTube titles/artists are best-effort because YouTube metadata is messy.
- Provider endpoints can break; swap them in `data/convert/ProviderConfig.kt`.
- Search history, downloads and favorites use Room DB v3 with migrations from v1/v2.
- No Android device was connected during the initial build environment; install/runtime testing is done on your connected device.
