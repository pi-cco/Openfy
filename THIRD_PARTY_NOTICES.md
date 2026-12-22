# Third-party notices

Openfy bundles or depends on the following third-party software. Each remains under its own license.

## Bundled assets

- **Plus Jakarta Sans** (Regular, Medium, SemiBold, Bold, ExtraBold) — Copyright 2020 The Plus Jakarta Sans Project Authors. Licensed under the **SIL Open Font License 1.1**; full text in [`LICENSES/PlusJakartaSans-OFL.txt`](LICENSES/PlusJakartaSans-OFL.txt). Sources: <https://github.com/tokotype/PlusJakartaSans>.

## Runtime dependencies

- **Kotlin** & **Jetpack Compose** — Apache License 2.0 (<https://kotlinlang.org/>, <https://developer.android.com/compose>)
- **AndroidX Core, Activity, Lifecycle, Navigation, Media3, Room** — Apache License 2.0 (<https://developer.android.com/jetpack/androidx>)
- **OkHttp** — Apache License 2.0 (<https://square.github.io/okhttp/>)
- **Coil** — Apache License 2.0 (<https://coil-kt.github.io/coil/>)
- **NewPipeExtractor** — **GNU General Public License v3.0 or later** (<https://github.com/TeamNewPipe/NewPipeExtractor>). Distributed under GPLv3 terms; see <https://www.gnu.org/licenses/gpl-3.0.html>.
- **FFmpegKit (audio)** — **GNU Lesser General Public License v2.1 or later** (<https://github.com/tanersener/ffmpeg-kit>); see <https://www.gnu.org/licenses/lgpl-2.1.html>.

## Test-only dependencies

- **JUnit 4** — Eclipse Public License 1.0
- **org.json** — CDDL 1.0 / MPL 2.0 dual license

## Note on copyleft dependencies

NewPipeExtractor is GPLv3 and FFmpegKit is LGPL. If you redistribute a compiled APK, make sure you comply with their license terms (including providing corresponding source for GPLv3-covered code and allowing relinking for LGPL components). Because of the GPLv3 dependency, the MIT license in `LICENSE` covers Openfy's own code but does not override the license terms of bundled third-party libraries.
