# Privacy

Openfy is a personal, sideloaded Android music player with **no accounts, no telemetry, no analytics, and no ad or tracking SDKs**. Nothing is sent to the developer.

## Data stored on your device

- **Music library & playlists** — Room database on your device (`app` data directory).
- **Downloaded audio** — app-owned Music directory on internal storage or your SD card.
- **Settings & acknowledgements** — Android `SharedPreferences` (including the legal notice acceptance version and optional saved onboarding flags).
- **Stream cache** — temporary audio in `cacheDir`.

`allowBackup` is disabled and backups/data extraction rules restrict what can be exported. Data never leaves your device except as described below.

## Network activity

Openfy makes network requests for features you use or enable:

- **Search, metadata, genres, artist catalogs, lyrics, and audio resolution** contact public or community third-party endpoints (including public metadata APIs, open extractors, audio mirrors, and optional converter services configured at build time). Those services may see your IP address, query text, and requested URLs, and are governed by their own privacy terms.
- **Automatic song details** is off by default. When enabled, it sends saved source IDs or public source links and may search a public recording catalog by song title and artist while Openfy is open. Duration is compared on-device. Checks send metadata only. Verified corrections are saved on your device.
- **Playlist / library export imports** use only links or export files you explicitly provide. Openfy never reads private data of other installed apps.
- **In-app updates** contact GitHub Releases to check for updates and download the APK when you choose to update.
- **Legal notice** is stored locally; no acceptance is reported anywhere.

Community endpoints can change or stop working without notice. See `README.md` for how endpoints and optional keys are configured.

## Permissions

- `INTERNET`, `ACCESS_NETWORK_STATE` — online catalog, metadata, and update checks.
- `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_MEDIA_PLAYBACK` / `FOREGROUND_SERVICE_DATA_SYNC`, `POST_NOTIFICATIONS`, `WAKE_LOCK` — background playback and downloads.
- `REQUEST_INSTALL_PACKAGES` — installing APKs downloaded from GitHub Releases for the optional in-app updater.

## Contact

Openfy is distributed as-is through this repository; there is no support or privacy contact address. For questions, use GitHub issues.
