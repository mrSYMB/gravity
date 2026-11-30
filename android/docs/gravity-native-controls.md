# Gravity native remote tools

Release: Android 0.8.15-gravity.2 (8), gateway 1.3.0-gravity.3. Base stays official
OpenCode Android v0.8.15. Open a saved session → More → Terminal / Git / Browser.
These are Compose screens, not embedded PWA pages.

## Behavior and architecture

GravityRemoteClient is an injected server-module interface; MgyRemoteClient reuses
the existing credential-scoped MgyApi. Immutable SessionFeature state owns all
requests, pending confirmations and cancellable effects. Composables dispatch
actions. Pause stops terminal streaming/frame polling and relinquishes browser
control. Dismissal or session replacement disposes outstanding browser resources;
late acquisitions are released, and release/close have separate bounded budgets.

- Terminal: list, create, select, stream output, send a line or raw text, control
  keys, explicitly end the process. Attach uses 80×24. Input uses a UUID stream,
  UTF-8 byte offsets and ackedOffset; uncertain delivery retains the identical
  payload for retry. Control-key ACK never erases an unsent draft. Gateway encodes
  protobuf bytes correctly. Split UTF-8 and CSI/OSC sequences are buffered; history
  is bounded. Closing the panel does not kill the terminal.
- Git: status, literal-file diff, explicit file selection, commit, push to an
  existing upstream, branch creation/switch, and selected-file discard. Mutations
  require confirmation and are never automatically retried. Repository comes from
  the conversation, not an arbitrary client path. All pathspec operations are
  literal, including bracket-containing names and direct discard.
- Browser: tabs, read-only image frames, explicit control lease, URL navigation,
  back/forward/reload, taps mapped inside the actual frame, scroll, text paste and
  Enter/Tab/Esc. No takeover on opening. Leases and views are released on pause or
  dismissal; stale results cannot revive them. Frames are uncached and bounded.
  This controls an existing Antigravity browser host, not the phone browser.

## Connection correction

The adapter previously emitted Connected before the WebSocket authenticated and
lost HTTP 401 on its failure callback. A rejected socket could repeatedly reset
recovery. Connected now follows the first actual gateway frame; rejection retains
its status code; every valid idle heartbeat updates ServerLink activity, and
completion/cancellation records stream end. Health checks alone do not falsely
mark the conversation event stream connected.

## Verification on 2026-11-30

- 38 MgyApi tests, 7 GravityToolsTests, 31 ConnectionHealthTests and 164 app tests:
  zero failures. Rejected-token regression fails before the fix and passes after.
- Full gateway internal/... + web + cmd/gateway tests passed with isolated HOME and
  USERPROFILE. Two pre-existing Windows LAN/wildcard integrations remain skipped;
  all HTTP test listeners use loopback. No test firewall permissions were added.
- Owned API 36 emulator: native terminal selected a real PowerShell process;
  Write-Output GRAVITY_ANDROID_TERMINAL_OK executed and returned its marker.
- Native Git on a disposable repo and local bare remote: literal a[1].txt diff,
  commit only that selected file, local-only push, discard a1.txt, create/switch
  branch and switch back all verified. User worktrees and external remotes were
  not used as test mutation targets.
- Native phone screenshots received a bounded read-only finish review. Empty
  browser recovery and disabled actions verified; active browser visuals were not.
- Live browser tabs returned [], and open returned no sessionId. An owned browser
  tool call waited for a host; it was cancelled. Thus active frames, real clicks
  and takeover against this computer are not claimed verified. Contract and
  lifecycle tests cover the implemented path.

## Remaining limits

Terminal is a native interactive console, not a complete xterm/VT emulator: no
full color-attribute or alternate-screen TUI fidelity. In the Windows PowerShell
probe Ctrl+C was echoed as Cyrillic c by the host; the app sends the correct byte
and preserves its draft, but interrupt behavior is not claimed fixed. Explicit
End terminal remains available. Other control keys depend on the host shell.

Git has no fetch/pull, upstream publishing, conflict editor, rebase or PR workflow.
Browser needs an active Antigravity browser host. It currently polls snapshots
about once per second, not WebRTC video; zoom, rich gestures and all modifiers are
not implemented. A lease may require explicit retake after expiry.

Push provisioning, full rich-artifact parity, Google dashboard routing, every CLI
remote-control daemon, complete OAuth/MCP setup, session moving and staged revert
remain separate work. See the root GRAVITY-REMOTE-CONTROL.md assessment.
