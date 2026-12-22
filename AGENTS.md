# Agent guide

## Project shape

Openfy is an Android music player built with Kotlin, Jetpack Compose, Media3, Room, and NewPipeExtractor.

- `app/src/main/java/com/openfy/app/data/` contains persistence, search/catalog, download, conversion, and domain data code.
- `app/src/main/java/com/openfy/app/player/` contains playback policies and service/controller integration.
- `app/src/main/java/com/openfy/app/ui/` contains Compose screens and shared UI components.
- `app/src/test/java/com/openfy/app/` contains JVM unit tests for policies, parsers, and other platform-independent behavior.

## Working in this repository

- Keep UI state and rendering in Compose screens; put reusable playback and catalog decisions in their policy/data modules.
- Keep network and extractor work off the main thread. Preserve coroutine cancellation when catching provider failures.
- Treat provider responses as incomplete or unstable: parse optional fields defensively, bound pagination, and avoid returning loosely credited artist results. Keep matched video album collections when available; resolve metadata-only album tracks by exact title and artist before playback or download.
- Keep artist catalog refresh policy in `ArtistAlbumCatalogPolicy`; refresh successful catalogs on demand and honor the seven-day cache unless explicitly forced.
- Artist pages preview five not-downloaded albums; the `Load all` action expands the already-cached catalog without triggering another provider request.
- Cache online collection track metadata through `CollectionTrackMetadataStore`; persist fields needed to identify and resolve tracks, never local paths or audio bytes, and reuse cached metadata for seven days.
- Playback requests are asynchronous. Preserve request ordering/cancellation so stale online resolutions cannot replace a newer user selection.
- Add unit tests at public policy/parser seams for behavior changes. Prefer representative response fixtures and observable outputs over tests coupled to private helpers.
- Update README user-facing behavior when adding or changing app capabilities.

## Public-facing naming

- Do not mention third-party service/platform brand names in README text, release notes, commit messages, PR titles/descriptions, or other public-facing docs.
- Use generic wording instead (for example "supported external services", "public metadata APIs", "community fallback services", "library export files").
- Only keep a brand name in code or internal technical identifiers when required for compatibility, protocol correctness, or parsing real external data/formats; do not add new brand-name mentions.

## Validation

Run the app's JVM unit tests and debug build after changing production Kotlin code:

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
```

For Android runtime changes, install the resulting `app\build\outputs\apk\debug\app-debug.apk` on a connected device and verify the affected flow.
