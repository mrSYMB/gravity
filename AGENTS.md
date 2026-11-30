# Gravity personal release workspace

User will create the private personal GitHub repository and upload source/releases
manually. Prepare README, documentation, source and release assets locally; do not
create remote repositories, push or upload on their behalf without a new request.
Do not contact other people or use computer-use / CUA. CLI build, checks and scoped
installation are permitted.

This root is the personal distribution boundary. Retained upstream instructions
about Dax, anomalyco CI, Play or GHSaiMo are historical upstream workflow rules;
Gravity never deploys to their repositories or infrastructure. Preserve source
notices, dependency licenses, upstreams.json, saved APK package and signing identity.
Do not apply MIT to Android: no project-wide license was found at v0.8.15.

Never put live .env, admin tokens, auth stores, device identities, APK signing keys,
logs or user conversations in Git or release archives. assets/ and artifacts/ are
local ignored build inputs/outputs; APK and installer ZIP belong in future Releases.

Gateway Windows tests must isolate HOME and USERPROFILE, use explicit loopback
listeners, and retain Windows LAN/wildcard test guards. Never create test Firewall
permissions or disable Firewall notifications. Production rule is exact gravity.exe,
TCP58900, Tailscale local address/interface, remote 100.64.0.0/10 only.

For recursive file deletion, verify absolute containment and reject reparse points.
Legacy removal covers installed mgy.exe, its own task and .multigravity directory;
it never recursively deletes upstream working repositories. Keep rollback data
privately under .gravity, outside this repository. Do not spawn agents unless an
applicable skill or the user explicitly asks for delegation.
