# Aviz Buds

Standalone Android battery monitor, audio check utility, and customizable connection popup for **Aviz 180** earbuds and a modded **OnePlus Bullets Wireless Z2** neckband (separate package `com.avizbuds`, designed to coexist with [Earphones_1.0 / Neckband EQ](https://github.com/rajputvishal77/Earphones_1.0)).

Left, right, and case battery values are never fabricated: standard Android Bluetooth does not provide them, so Aviz 180 displays `Not reported`.

## Features
- **Material 3 Expressive (`1.6.0-alpha03`) + Jetpack Compose:** Uses `MaterialExpressiveTheme`, `MotionScheme.expressive()`, `CircularWavyProgressIndicator`, `LinearWavyProgressIndicator`, connected morphing `ToggleButton` groups, expressive `Slider`, and optional Android 12+ dynamic colour.
- **Devices tab:** Automatic **Light & Dark mode** (single cobalt-blue accent on `unslop` Ink neutral ramps), large vector hero drawings (**earbuds with open case** for Aviz 180, **neckband** for OnePlus Z2), big centered wavy **battery ring**, honest `Left / Right / Case: Not reported` strip, dual-path Bluetooth detection (`AudioManager` A2DP / LE Audio + paired `BluetoothDevice` fallback), inline media volume slider, offline paired list, and recent connection activity log.
- **EQ tab (ported from [Earphones_1.0](https://github.com/rajputvishal77/Earphones_1.0)):** Full built-in **10-band ISO-octave EQ** (`31 Hz – 16 kHz`), hybrid Global Session 0 + per-app `DynamicsProcessing` foreground DSP service, **Dolby Atmos Mode** (`−2.5 dB` Pre-Amp + 1.5s watchdog vs `−1.0 dB` fuller bass), live **frequency response curve** with `Limiter −1.0 dB`, **Z2 + boAt 122** / **Flat** presets, **Pre-Amp** slider, and **Bass Boost** (`+4.0 dB` sub-bass shelf).
- **Popup tab:** Live inline preview, **Test live popup** trigger, rounded **Bottom Sheet** Compose overlay (default) sliding up with M3E spring physics, hero drawing, name, big wavy battery ring, and `Not reported` strip (plus **Banner** and **Minimal** options), duration picker (`3s` / `4.5s` / `6s`), auto-popup toggle, and swipe- or tap-to-dismiss.
- **Audio tab:** Pure-Kotlin **Stereo L/R (440 Hz) & Phase Check (80 Hz)** adapted from [Earphones_1.0](https://github.com/rajputvishal77/Earphones_1.0), optional **Show all Bluetooth audio** discovery toggle, **Wallpaper dynamic colour** toggle, and a 1-tap **Open Neckband EQ** shortcut when `Earphones_1.0` (`com.aistudio.neckbandeq.vxkqzm`) is installed.

## Release
Push this folder to the `main` branch of a GitHub repo. Actions builds the APK and adds it under Releases.

## Credits
- UI guidance: unslop by Damir Sokolovsky (https://github.com/heydamir/unslop), CC BY 4.0.
- Open UI motion & interaction references: [21ar/open-ui](https://github.com/21ar/open-ui) entries `1412971450` (bottom toast slide and fade), `1948942812` (top toast dwell and dismiss), `1785809512` (Nothing X sliding selection indicator), `1464571919` (battery fill progress cue), and `1714813952` (compact floating toast).
- Dual-path Bluetooth audio monitoring, Obsidian cyan accent, and stereo L/R phase check adapted from [rajputvishal77/Earphones_1.0](https://github.com/rajputvishal77/Earphones_1.0).
