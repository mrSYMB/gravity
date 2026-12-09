# Security Policy

## Security Architecture

Gravity is designed for **private self-hosted remote access** to your local Antigravity desktop instance over a Tailscale tailnet:

- **Tailscale-only network boundary:** The Windows gateway (`gravity.exe`) listens on TCP port `58900` and is restricted by Windows Firewall rules to Tailscale addresses (`100.64.0.0/10` CGNAT range) and loopback. Public internet or open LAN exposure is not part of the supported deployment model.
- **Local secret storage:** Administrative credentials (`~/.gravity/admin_token`, `auth_salt`, `auth_store.json`, `e2ee_identity.json`) and Android release signing keystores live strictly outside the repository and outside release archives, protected by per-user file ACLs.
- **Single-use QR pairing:** Phone pairing uses short-lived single-use codes and issues per-device revocable bearer tokens rather than sharing the host `admin_token`.
- **No telemetry & no bundled secrets:** Neither the Android client nor the Windows gateway/tray sends telemetry. `.gitignore` excludes all `.env*`, keystores, tokens, and build artifacts.

## Supported Versions

Security fixes are applied only to the latest release line:

| Component | Supported Version |
| --- | --- |
| Android (`app.gravity.mobile`) | `0.9.1-gravity.x` |
| Windows Gateway (`gravity.exe`) | `1.3.3-gravity.x` |
| Windows Tray (`gravity-tray.exe`) | `1.1.0` |

## Reporting a Vulnerability

**Please do not open a public GitHub issue for security vulnerabilities.**

Report security issues privately via GitHub Security Advisories:

- https://github.com/mrSYMB/gravity/security/advisories/new

Include as much detail as possible:
1. Affected component (`android/`, `gateway/`, `desktop/Gravity.Tray/`, or `scripts/`).
2. Steps to reproduce or proof of concept.
3. Potential impact (e.g., auth bypass, token leakage, path traversal, arbitrary command execution).

You will receive an acknowledgment as soon as possible, and we will coordinate a fix before public disclosure.

## Out of Scope

- Vulnerabilities inside upstream Google Antigravity desktop or its language server.
- Vulnerabilities in Tailscale itself.
- Deployments where the user manually exposes gateway port `58900` to the public internet or untrusted LANs, or disables authentication/TLS.
