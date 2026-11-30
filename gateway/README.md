# Gravity Gateway

Personal MIT fork of GHSaiMo/antigravity-mobile. Original LICENSE is retained.
Executable: gravity.exe. Data: ~/.gravity. Commands: gravity version, gravity run,
gravity service status/start/stop/restart. Private relay/update defaults remain off.

Build: go build -trimpath -o gravity.exe ./cmd/gateway
Install: the root Gravity offline bundle and its install.ps1.

The retained Go module and wire identifiers preserve upstream compatibility;
this does not require an installed mgy executable, old task or ~/.multigravity.
See AGENTS.md for Windows test isolation and ../upstreams.json for source commits.
