<p align="center">
  <img src="docs/gravity-orb.png" width="144" alt="Gravity">
</p>

<h1 align="center">Gravity</h1>

<p align="center">
  <b>English</b> · <a href="README.ru.md">Русский</a>
</p>

<p align="center">
  Unofficial Android client &amp; Windows Tailscale gateway for working with local Antigravity Desktop.
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-13%2B%20(API%2033%2B)-18181b?style=flat-square&logo=android&logoColor=white" alt="Android 13+">
  <img src="https://img.shields.io/badge/Windows-x64%20Gateway%20%2B%20Tray-18181b?style=flat-square&logo=windows&logoColor=white" alt="Windows x64">
  <img src="https://img.shields.io/badge/Network-Tailscale--only-18181b?style=flat-square" alt="Tailscale-only">
  <img src="https://img.shields.io/badge/Android-0.9.1--gravity.66-27272a?style=flat-square" alt="Android 0.9.1-gravity.66">
  <img src="https://img.shields.io/badge/Gateway-1.3.3--gravity.11-27272a?style=flat-square" alt="Gateway 1.3.3-gravity.11">
  <img src="https://img.shields.io/badge/Tray-1.1.0-27272a?style=flat-square" alt="Tray 1.1.0">
</p>

<p align="center">
  <a href="#quick-start">Quick Start</a> ·
  <a href="#features">Features</a> ·
  <a href="#architecture">Architecture</a> ·
  <a href="#security">Security</a> ·
  <a href="#documentation">Documentation</a> ·
  <a href="#origin-and-licensing">Origin &amp; Licensing</a>
</p>

<p align="center">
  <a href="https://github.com/mrSYMB/gravity/releases"><b>All Releases</b></a> ·
  <a href="https://github.com/mrSYMB/gravity/releases/latest/download/Gravity.apk"><b>Download Gravity.apk</b></a> ·
  <a href="https://github.com/mrSYMB/gravity/releases/latest/download/Gravity-Setup-windows-x64.zip"><b>Download Gravity-Setup-windows-x64.zip</b></a>
</p>

<p align="center">
  <img src="docs/screenshots/01-drawer-hero.jpg" width="23%" alt="Connection Hero &amp; Drawer">
  <img src="docs/screenshots/02-model-picker.jpg" width="23%" alt="Model Picker &amp; Permission Modes">
  <img src="docs/screenshots/03-orchestrator.jpg" width="23%" alt="Orchestrator &amp; Executor">
  <img src="docs/screenshots/04-studio-vibes.jpg" width="23%" alt="Gravity Studio &amp; Live Preview">
</p>

---

## Architecture

Gravity connects your Android phone directly to your Windows workstation inside your private Tailscale tailnet — with no cloud relays and no public internet ports exposed:

```mermaid
flowchart LR
    A["Android (Gravity)<br/>app.gravity.mobile"] <-->|"Tailscale (100.64.0.0/10)<br/>Per-device token"| B["Windows Gateway<br/>gravity.exe :58900"]
    C["Windows Tray<br/>gravity-tray.exe"] -->|"Local IPC + QR pairing"| B
    B <-->|"Local RPC / Filesystem"| D["Antigravity Desktop"]
```

---

## Features

### Gravity Studio & LED-Dot-Matrix UI
- **Pure OLED palette:** clean `#09090b` dark surface with hairline borders and 6 LED Spectrum palettes (`Gravity`, `Nothing Red`, `Pure Mono`, `Phosphor Amber`, `Matrix Green`, `Cyber Cyan`), **1-tap Vibes + Shuffle**, and adjustable glow speed.
- **Live dot-matrix glyphs:** volumetric Working animations (`Feathered Wave`, `Gravity Dot Orb`, `Horizon Comet`, `Organic Drift`), Shell Capsule glyphs, Drawer icon styles, animated Connection Hero card, and dot-matrix Gemini quota rings (`5h` / `7d`).
- **Composer Model Chip & Level Tint:** 11 chip styles (`S1–S8` single-line and `C1–C3` two-line, including delicate `3×5 Micro Dot`) plus dedicated **Level Tint** modes (`Bright`, `Model`, `LED`, `Accent`, `Effort`).

<p align="center">
  <img src="docs/screenshots/05-studio-spectrum.jpg" width="23%" alt="LED Spectrum &amp; Working Animations">
  <img src="docs/screenshots/06-studio-glyphs.jpg" width="23%" alt="Shell Glyphs &amp; Drawer Icons">
  <img src="docs/screenshots/07-studio-controls.jpg" width="23%" alt="Level Tint, Send Button &amp; Chat Bubbles">
  <img src="docs/screenshots/08-reasoning-effort.jpg" width="23%" alt="Reasoning Effort Picker">
</p>

<details>
  <summary>More screenshots (Settings &amp; Quota details)</summary>
  <p align="center">
    <img src="docs/screenshots/09-settings.jpg" width="24%" alt="Settings">
    <img src="docs/screenshots/10-quota-tooltip.jpg" width="24%" alt="Quota Details Tooltip">
  </p>
</details>

### Agent Control, Bricks & Quotes
- **Unified Bricks & Quotes:** structured prompt blocks with images, files, voice dictation, and quoted snippets rendered inside one shared bubble with continuous `BRICK 01`, `BRICK 02`, ... numbering.
- **Queue Strip v2 & Steer:** cancellable pending queue while the agent is busy (`01`–`03` + collapsible spoiler for 4+), instant `Steer` promotion without duplicate/ghost rows, and cancelled draft restoration back into the composer.
- **Reliable `Revert to Here`:** rolls back session history and restores text + available attachments into the composer without hanging `isUndoingLastMessage`, including long-press menus on Brick/Quote cards.
- **Model Picker & Permission Modes:** effort-grouped models, Orchestrator/Executor configuration, and an inline 4-mode permission bar (`Strict | Default | Auto | Turbo`) inside the model picker.

### Tools & Multi-PC
- **Background Shells & HTML Preview:** live background command capsule with streaming output and `Stop`, plus a built-in Android WebView previewer for HTML/SVG artifacts.
- **Multiple Workstations:** per-PC saved connections on Android with fast switching.
- **Windows Tray (`1.1.0`):** silent startup on Windows sign-in, gateway lifecycle controls (`Start / Stop / Restart / Exit`), and one-click QR phone pairing.

---

## Quick Start

1. **Prepare PC & Phone:** install and run Antigravity Desktop on Windows, and connect both devices to your **Tailscale** tailnet.
2. **Download Release:** open [Releases](https://github.com/mrSYMB/gravity/releases/latest) and download `Gravity-Setup-windows-x64.zip` and `Gravity.apk`.
3. **Install Windows Kit:** extract the ZIP, open **PowerShell as Administrator** inside the extracted folder, and run:
   ```powershell
   powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\install.ps1
   ```
   *(No Git, Go, JDK, or Android SDK required for the prebuilt kit.)*
4. **Pair Your Phone:** install `Gravity.apk` (updates install cleanly in-place over older versions), right-click the Gravity tray icon → **Connect Phone…**, and scan the QR code from the app.

See [docs/QUICKSTART.md](docs/QUICKSTART.md) for detailed setup, [docs/CAPABILITIES.md](docs/CAPABILITIES.md) for current scope/limits, and [docs/VALIDATION.md](docs/VALIDATION.md) for test logs.

---

## Release Assets

Each release (**Releases → Assets**) includes 5 verified files:

| File | Purpose |
| --- | --- |
| `Gravity.apk` | Android 13+ application (`app.gravity.mobile`) |
| `Gravity-Setup-windows-x64.zip` | Standalone Windows x64 installer kit (gateway + tray + scripts) |
| `Gravity-Setup-windows-x64.zip.sha256` | SHA-256 checksum for the setup ZIP |
| `SHA256SUMS` | SHA-256 checksums for `Gravity.apk` and `Gravity-Setup-windows-x64.zip` |
| `release-manifest.json` | Component versions, file inventory, and SHA-256 hashes |

---

## Security

- **Tailscale-only boundary:** gateway port `58900` is restricted by Windows Firewall rules to Tailscale (`100.64.0.0/10`) and loopback addresses.
- **Scoped device tokens:** QR pairing uses single-use short-TTL codes and issues a revocable per-device token instead of sharing `admin_token`.
- **No secrets in Git:** signing keystores, tokens, `auth_salt`, and local logs are strictly excluded from the repository and release bundles.

See [SECURITY.md](SECURITY.md) for architecture details and private vulnerability reporting.

---

## Documentation

| Document | Contents |
| --- | --- |
| [docs/QUICKSTART.md](docs/QUICKSTART.md) | Installing and pairing your first or second PC |
| [docs/OFFLINE-INSTALL.md](docs/OFFLINE-INSTALL.md) | Offline bundle, updates, autostart, and uninstall |
| [docs/PAIRING.md](docs/PAIRING.md) | QR codes, pairing links, per-device tokens, and revocation |
| [docs/TRAY.md](docs/TRAY.md) | Windows Tray architecture and gateway controls |
| [docs/CAPABILITIES.md](docs/CAPABILITIES.md) | Supported features and known limitations |
| [docs/BUILD.md](docs/BUILD.md) | Building Android, gateway, and tray from source |
| [docs/VALIDATION.md](docs/VALIDATION.md) | Verification and test run log |
| [docs/PUBLISH.md](docs/PUBLISH.md) | Release publishing guide |
| [docs/LICENSE-REVIEW.md](docs/LICENSE-REVIEW.md) | License, artwork, and trademark review status |
| [SECURITY.md](SECURITY.md) | Security architecture and vulnerability disclosure policy |

---

## Origin and Licensing

Gravity is an **unofficial derivative project** built on top of two open-source upstreams with retained copyright notices and original Gravity components:

| Component | Upstream | License |
| --- | --- | --- |
| `android/` | Fork of [`anomalyco/opencode-android`](https://github.com/anomalyco/opencode-android) (`v0.8.15`, `a99673e4`) | MIT (added upstream 2026-12-02 in [`895c6dd`](https://github.com/anomalyco/opencode-android/commit/895c6ddd77afbf5b189229dc5b8e4ec9e16fdd77); see [NOTICE.md](NOTICE.md)) |
| `gateway/` | Fork of [`GHSaiMo/antigravity-mobile`](https://github.com/GHSaiMo/antigravity-mobile) (`12188a1`) | MIT ([`gateway/LICENSE`](gateway/LICENSE), [`licenses/Gateway-MIT.txt`](licenses/Gateway-MIT.txt)) |
| `desktop/Gravity.Tray/`, `scripts/`, Gravity artwork | Original Gravity components | Original code & artwork; see [NOTICE.md](NOTICE.md) |
| Inter / OpenMono fonts | Bundled fonts | OFL (`licenses/Inter-OFL.txt`, `licenses/OpenMono-OFL.txt`) |

> **Disclaimer:** Gravity is not an official Google, Anomaly, or Multigravity product and is not affiliated with them. Connecting to a locally installed Antigravity Desktop instance is subject to Google's Antigravity Terms of Service. See [NOTICE.md](NOTICE.md), [upstreams.json](upstreams.json), and [docs/LICENSE-REVIEW.md](docs/LICENSE-REVIEW.md).

---

<p align="center"><sub>Built with Google Antigravity</sub></p>
