# Openfy

A personal, sideloaded Android 8+ (API 26+) music app inspired by Spotify's core flow. No premium plans or social features.

**Use copyright-free content only.** Search and conversion use third-party/undocumented endpoints and can break or change without notice.

## What works in this build

- Modern Spotify-inspired dark UI: bundled **Plus Jakarta Sans** typography, dynamic accent colors extracted from track artwork, edge-to-edge transparent headers, floating mini player with animated playing indicator, and a full-screen modal player (swipe down to dismiss).
- Floating mini player shows artwork, title and artist, quick download (for un-downloaded streamed tracks), favorite, and play/pause, plus horizontal swipe left/right to skip previous/next. It hides automatically inside the full player.
- Home screen surfaces category filter pills (**All / Music / Playlists / Albums / Artists**), quick-access cards, **Pick up where you left off**, **Jump back in** (most played), **Made for you**, **Recently played**, **Your top artists**, **Genre radios**, and **Discover & listen** mood tiles when the library is sparse.
- Playback controls include shuffle, repeat, global shuffle, configurable crossfade, playback speed control (`0.5x`–`2.0x` presets), queue management (drag-handle reorder, clear upcoming, **Play next**, **Add to queue**), enhanced sleep timer (presets, **End of track**, custom minutes, and `+5 min` extension), and resume position after restart.
- Interactive synced lyrics inside a dynamically tinted card: tap any timed lyric line to seek immediately, or expand to full screen with copy and live playback controls.
- Background playback with MediaSession notification controls persists when navigating back from the root screen.
- The audio-output control opens Android's output switcher where supported, with Bluetooth settings as a fallback.
- In-app YouTube search (NewPipeExtractor, no official API key) with **Browse all** genre/mood tiles, upload-age filtering, long-press multi-select, and direct navigation to artist pages from artist results.
- Recent searches are remembered and can be reused or cleared.
- Streaming uses a public Invidious JSON API to resolve a direct audio stream, then caches it temporarily. Settings displays the stream cache size and lets you **Clear audio cache** or **Clear search history**.
- Download selected tracks as real audio files via automatic provider fallback.
- Offline library grouped by **All / Artists / Albums / Genres / Playlists / Recent**, with sorting (**Recently added**, **Title A–Z**, **Artist**, **Most played**, **Duration**), search, listening stats, and batch selection (**Select all**, **Add to playlist**, **Delete**).
- Playlists & Favourites support creating, renaming, reordering tracks, in-playlist search filtering, and **Download missing** tracks.
- Artist pages show up to five online albums that are not already downloaded, with a **Load all** action for the rest. The full catalog and album track metadata are cached locally for seven days; only audio files are downloaded when requested.
- Favorite toggle works for streamed and downloaded tracks and is persisted.
- Editable album and genre per downloaded track.
- Settings, downloads queue, track options, sleep timer, and playlist pickers use modern `ModalBottomSheet`s with inline pill selectors.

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
3. Use favorite, play/pause, and horizontal swipe left/right to skip in the floating mini player.
4. Tap the mini player to open the full player (confirm bottom nav and mini player hide); test seek, shuffle/repeat, playback speed, queue reorder/clear, interactive lyrics tap-to-seek, crossfade, and sleep timer (`End of track`, custom minutes, `+5 min`), then swipe down to dismiss.
5. Long-press a search result to select multiple songs (e.g. 2 results) and tap Download; confirm files appear in Library.
6. In Library, check All/Artists/Albums/Genres/Playlists/Recent filter pills, sort options, listening stats, inline search toggle, and batch selection (**Select all**, **Add to playlist**, **Delete**).
7. In Favourites, test renaming a playlist, reordering tracks, in-playlist filtering, and **Download missing**.
8. Open an artist page (from Home, Library, or a Search artist result); confirm downloaded albums are excluded, refresh the online album catalog, and try downloading one.
9. Select an audio output and confirm Android routes playback to it.
10. Press Back to exit the UI during playback and confirm background playback continues; check **Settings** for audio cache size, **Clear audio cache**, and **Clear search history**; force-stop and reopen to confirm the track resumes near its saved position.

Downloads are stored in the app-owned directory:
`Android\data\com.openspotify.app\files\Music\OpenSpotify`. No storage permission is required.

## Notes

- YouTube titles/artists are best-effort because YouTube metadata is messy.
- Artist album discovery combines exact-matching YouTube channels, YouTube Music artist album shelves, artist-credited search results, and Deezer's exact-artist discography. Deezer supplies authoritative album track metadata; each track is matched to an exact artist/title YouTube result for playback and downloads. Cached track metadata contains no audio files. The service endpoints are undocumented and may change; catalog refresh is available from the artist page.
- Provider endpoints can break; swap them in `data/convert/ProviderConfig.kt`.
- Search history, downloads, playlists, and favorites use Room DB v5 with migrations from v1–v4.
- Run `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug` to execute unit tests and build the debug APK.
