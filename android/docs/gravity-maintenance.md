# Gravity 0.8.15 maintenance

Verified 2026-11-30. The native Android fork now merges official OpenCode Android
v0.8.15, commit a99673e4, onto the previous Gravity 0.7.0 fork. The integration is
on branch gravity-v0.8.15; native controls continue on gravity-native-controls. Keep the original mgy branch and signed APK as rollback.

## Preserved fork behavior

- Package ai.opencode.mobilecode.benchmark and signing certificate are unchanged;
  version 0.8.15-gravity.2, code 8 upgrades the previous code 6 build.
- Approved grayscale Antigravity launcher artwork and Gravity branding.
- Bearer authentication, saved credential identity, gateway adapter DI getter,
  bounded home requests, history paging, WebSocket/queue handling and attachments.
- Username and Headers stay hidden because this adapter does not consume them.
- Connection probe uses /gateway/status, validates the healthy upstream, has a
  four-second timeout and displays green/amber/red connection states.
- Compose 1.13 and upstream resources/lifecycle/media/jobs changes are integrated.
  Both light and dark launch background resources are present.

## Native activity graph

Open a conversation, then More > Activity graph (Граф работы). The native screen
refreshes every two seconds while resumed and cancels polling when paused/closed.
It shows actual trajectory ancestry, reported swarm coordinator/workers and recent
recorded conversation events. Event edges mean recorded order, not inferred task
dependencies. Running/waiting/error/idle are based on upstream data. No swarm is
invented when the endpoint returns 404. Worker views keep the coordinator above
the worker. Requests share the credential-keyed adapter client and are cancellable.
The background jobs UI includes running descendants and cancels the selected
subagent tree through /gateway/subagent/stop.

## Gateway fork

Source: ../gravity-gateway, branch gravity, based on antigravity-mobile 12188a1.
Executable gravity.exe, version 1.3.0-gravity.1; data ~/.gravity; task GravityGateway.
Legacy internal module names and wire identifiers remain for compatibility.
Author-operated relay defaults, silent update checks/self-replacement and push
activation from migrated device stores are disabled. Optional push requires
explicit Gravity opt-in and owned credentials/endpoints. Useful backend APIs and
embedded web fallback remain. Other upstream platform sources are reference only
and are not packaged in these binaries. LICENSE is retained.

Windows fixes cover single-decoding file URIs, drive/UNC preservation, literal
percent/hash names, legacy alias normalization, artifact deduplication and path
containment. Tests isolate both HOME and USERPROFILE; Go uses USERPROFILE on Windows.

## Verification evidence

- test-gravity-upgrade-v3.log: app tests and connection-health suite successful.
- build-gravity-final.log: composer touch regression and benchmark build successful.
- build-gravity-release-verified-v2.log: final benchmark APK and 29 MgyApi tests pass.
- test-gravity-release-v3.log: internal/... + web + gateway CLI pass with only
  TestDualStackListenerAcceptsIPv4AndIPv6 excluded. Windows blocks IPv6 loopback;
  test-upstream-ipv6-baseline.log reproduces the same failure on pristine upstream.
- Independent static review: no remaining Required issues in HTTP cancellation,
  private push/update guards, jobs/graph topology or final path normalization.
- Dedicated API 36 emulator upgrades over the previous signed APK and retains its
  saved connection. A light-theme launch crash found by the smoke test was fixed.
- Local gateway verification uses copied original keys without printing them.
  Status connected, upstream healthy, Antigravity 2.35.2. Owned temporary session
  receives a real model response. Browser/terminal/artifact read APIs return 200;
  swarm on a non-swarm conversation correctly returns 404.

See ../GRAVITY-REMOTE-CONTROL.md for the capability assessment and limits.

## Native controls release

Native Terminal/Git/Browser panels and the WebSocket recovery correction ship in
0.8.15-gravity.2 with gateway 1.3.0-gravity.3. Fresh targeted suites: adapter 38,
native-tools 7, connection 31, app 164, all zero failures. Proof, exact scope and
unverified active-browser host are documented in gravity-native-controls.md.
Do not replace this limitation with a claim of complete Remote Control parity.
