# Aviz Buds

Shows earbud battery and a popup when Aviz 180 buds or a OnePlus Bullets Wireless Z2 connect.
Case battery is not implemented: standard Android Bluetooth does not provide it.

## Release
Push this folder to the `main` branch of a GitHub repo. Actions builds the APK and adds it under Releases.

## Continue in Antigravity
    git clone https://github.com/heydamir/unslop
    mkdir -p .agents/skills && cp -r unslop/skills/unslop .agents/skills/
    rm -rf unslop

Prompts:
- "Use unslop to improve the screen and popup in Main.kt."
- "Use 21ar/open-ui: read AI.md and suggest a connection popup animation."
- "Use REA (npx rea-agents setup) to find how the official Aviz app, which I own, reads case battery."

## Credits
UI guidance: unslop by Damir Sokolovsky (https://github.com/heydamir/unslop), CC BY 4.0.
Popup motion references: [21ar/open-ui](https://github.com/21ar/open-ui) entries `1412971450` (bottom toast slide and fade) and `1948942812` (progress-backed toast dwell and dismiss).
