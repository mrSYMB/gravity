# Gravity gateway: local development rules

This is the personal Gravity fork. Keep the executable and user-facing commands
named gravity. Preserve upstream LICENSE and compatible wire identifiers.

## Windows network tests

The user explicitly requires no more Windows Firewall consent windows from test
programs. Prior Go test runs opened wildcard TCP and LAN UDP discovery sockets,
causing prompts for temporary hub.test.exe and gateway.test.exe binaries.

- Never run tests that bind wildcard/all host interfaces or broadcast LAN discovery
  on the user's Windows machine. Keep the Windows guards on the two LAN/dual-stack
  integration tests. Run those tests only in an isolated Linux container/VM network.
- Tests that need a local HTTP/TLS server must bind an explicit loopback address.
  Do not change loopback listeners back to :0, 0.0.0.0 or [::].
- Never fix a test prompt by adding Allow rules for test executables or disabling
  Firewall notifications/profiles. Do not run the unmodified upstream network tests
  on Windows as a baseline. Inspect listener behavior before running new tests.
- Use disposable HOME and USERPROFILE together. Point Go caches explicitly outside
  that disposable home. Never read real ~/.gravity or ~/.multigravity test fixtures.
- Repeated full tests need a new failure/change to justify them; do not rerun the
  same suites merely for reassurance.

Production network access is limited to the named gravity.exe Tailscale rule:
TCP 58900, the Tailscale interface/address, remote 100.64.0.0/10. Do not broaden it
or add public/LAN exposure without an explicit user request.
