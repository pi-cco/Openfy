# Agent guide

## Project shape

Openfy is an Android music player built with Kotlin, Jetpack Compose, Media3, Room, and NewPipeExtractor.

- `app/src/main/java/com/openspotify/app/data/` contains persistence, search/catalog, download, conversion, and domain data code.
- `app/src/main/java/com/openspotify/app/player/` contains playback policies and service/controller integration.
- `app/src/main/java/com/openspotify/app/ui/` contains Compose screens and shared UI components.
- `app/src/test/java/com/openspotify/app/` contains JVM unit tests for policies, parsers, and other platform-independent behavior.

## Working in this repository

- Keep UI state and rendering in Compose screens; put reusable playback and catalog decisions in their policy/data modules.
- Keep network and extractor work off the main thread. Preserve coroutine cancellation when catching provider failures.
- Treat provider responses as incomplete or unstable: parse optional fields defensively, bound pagination, and avoid returning loosely credited artist results.
- Keep artist catalog refresh policy in `ArtistAlbumCatalogPolicy`; refresh successful catalogs on demand and honor the seven-day cache unless explicitly forced.
- Playback requests are asynchronous. Preserve request ordering/cancellation so stale online resolutions cannot replace a newer user selection.
- Add unit tests at public policy/parser seams for behavior changes. Prefer representative response fixtures and observable outputs over tests coupled to private helpers.
- Update README user-facing behavior when adding or changing app capabilities.

## Validation

Run the app's JVM unit tests and debug build after changing production Kotlin code:

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
```

For Android runtime changes, install the resulting `app\build\outputs\apk\debug\app-debug.apk` on a connected device and verify the affected flow.
