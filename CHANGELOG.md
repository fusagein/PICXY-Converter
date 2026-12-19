# Changelog — PICXY Converter

## 1.3.0 — 2026-12-17 (Liquid Glass design system)

- Shared PICXY Liquid Glass component system (surface, buttons, toggle, chips, toolbar, floating tab bar, dialog, sheet) on real Backdrop with solid fallback
- Theme tokens: PicxyShapes, PicxyDimensions, PicxyMotion (spring animation language)
- Screens migrated to glass controls (chips, dialogs, tab bars, toggles, primary actions)

## 1.2.0 — 2026-12-17 (Per-app feature deepening)

- Quality presets: Small 480p · Medium 720p · Large 1080p with per-preset bitrate
- Live output-size estimate before you compress
- Security: `android:allowBackup="false"` — converted-file history stays local

## 1.1.0 — 2026-12-17 (Phase 2 — Engineering Excellence)

- Live progress reporting for cut / compress / extract
- Cancellation support with safe codec teardown
- Unit tests for trim-window & progress math

## 1.0.0 — 2026-12-17

- Initial public release (PICXY Liquid Glass UI)
