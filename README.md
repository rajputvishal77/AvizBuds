# Aviz Buds

Standalone Android battery monitor, audio check utility, and customizable connection popup for **Aviz 180** earbuds and a modded **OnePlus Bullets Wireless Z2** neckband (separate package `com.avizbuds`, designed to coexist with [Earphones_1.0 / Neckband EQ](https://github.com/rajputvishal77/Earphones_1.0)).

Case battery is not fabricated: standard Android Bluetooth does not provide it, so it always displays `Not reported`.

## Features
- **Devices tab:** Dual-path Bluetooth detection (`AudioManager` A2DP / LE Audio + paired `BluetoothDevice` battery fallback), animated circular battery gauge, inline media volume control, offline paired list with last-known battery and timestamp, and recent connection activity log.
- **Popup tab:** Live inline preview, **Test live popup** trigger, 3 popup designs (**Bottom**, **Banner**, **Minimal**), auto-dismiss delay picker (`3s` / `4.5s` / `6s`), auto-popup toggle, and swipe- or tap-to-dismiss with reduced-motion support.
- **Audio tab:** Pure-Kotlin **Stereo L/R (440 Hz) & Phase Check (80 Hz)** adapted from [Earphones_1.0](https://github.com/rajputvishal77/Earphones_1.0), optional **Show all Bluetooth audio** discovery toggle, and a 1-tap **Open Neckband EQ** shortcut when `Earphones_1.0` (`com.aistudio.neckbandeq.vxkqzm`) is installed.

## Release
Push this folder to the `main` branch of a GitHub repo. Actions builds the APK and adds it under Releases.

## Credits
- UI guidance: unslop by Damir Sokolovsky (https://github.com/heydamir/unslop), CC BY 4.0.
- Open UI motion & interaction references: [21ar/open-ui](https://github.com/21ar/open-ui) entries `1412971450` (bottom toast slide and fade), `1948942812` (top toast dwell and dismiss), `1785809512` (Nothing X sliding selection indicator), `1464571919` (battery fill progress cue), and `1714813952` (compact floating toast).
- Dual-path Bluetooth audio monitoring, Obsidian cyan accent, and stereo L/R phase check adapted from [rajputvishal77/Earphones_1.0](https://github.com/rajputvishal77/Earphones_1.0).
