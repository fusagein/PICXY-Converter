# PICXY Converter

Part of the **PICXY Suite** (`Media`) — a 100% native minimalist Android app crafted with **Kotlin** & **Jetpack Compose**.

## Features
- **Liquid Glass UI** powered by [Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass) + new PICXY color palette (`#080808` → `#F4F4F0`)
- Bundled **Inter** typography + 100% official **Tabler Icons**
- **MP4 / MP3 / M4A support**: pick any video or audio file with the native document picker
- **Live progress + cancel** on every operation (cut / compress / extract)
- **Cut (trim)**: frame-accurate start/end cutting with `MediaExtractor` + `MediaMuxer` (stream copy, lossless)
- **Compress**: re-encode video to `H.264` at reduced resolution & bitrate with `MediaCodec`
- **Extract audio**: pull the audio track out of any video into a standalone `.m4a`
- Live **metadata panel**: duration, resolution, bitrate, codec & file size
- Built, tested, linted, and signed 100% on GitHub Actions
- **Quality presets + size estimate** — 480p / 720p / 1080p targets with a live output-size preview

---

## 🎨 Color Palette

| Role | Hex |
| :--- | :--- |
| Main Background | `#080808` |
| Secondary Background | `#151515` |
| Cards & Panels | `#1B1B1B` |
| Inner Surface | `#202020` |
| Primary White | `#F4F4F0` |
| Secondary White | `#EDEDE8` |
| Soft White | `#E3E3DC` |

## 🏗 Architecture
MediaCodec/MediaExtractor pipeline (`convertVideo`/`compressVideo`) driven from Compose; all sizing, probing and estimation math is isolated in `ConverterLogic` (unit-tested).

> **Manifest note:** `allowBackup="false"` — app data is excluded from Android cloud/device backups.

## 🔐 Permissions
- `android.permission.READ_MEDIA_VIDEO`
- `android.permission.READ_MEDIA_AUDIO`
- `android.permission.READ_MEDIA_IMAGES`
- `android.permission.READ_EXTERNAL_STORAGE`
- `android.permission.WRITE_EXTERNAL_STORAGE`

All permissions are requested at runtime with an explanation; nothing is uploaded — every operation is local to the device.

## ✅ Testing
- `./gradlew testDebugUnitTest` — probe parsing, preset sizing, estimate math — pure JVM, no device needed.
- CI on every push: debug + release assemble, `bundleRelease`, non-blocking osv-scanner dependency report, and SHA-256 checksums published with the GitHub release.

## License

Licensed under the [GNU General Public License v3.0](LICENSE) — see [LICENSE](LICENSE) for the full text.
