# Gravity tray 1.1.0

Windows x64, .NET Framework 4.8+, standalone GUI subsystem EXE, no PowerShell host.
Native WinForms NotifyIcon and ContextMenuStrip; no browser/web shell.

## Icon and behavior

The ICO embeds the existing approved Android ic_launcher.png frames, byte-for-byte,
48/72/96/144/192 px. No filter or repaint is applied. Assets/provenance.json records
source hashes; the same ICO is the executable icon and managed NotifyIcon resource.
Windows scales the selected frame for the notification-area DPI.

Menu: disabled status row, Connect phone, Start, Restart, Stop, data folder, service log, Exit.
Stop keeps the tray. Exit stops the gateway and only then closes the icon; an
already stopped gateway can also exit. Failure leaves the icon/menu available.
Windows login auto-start remains enabled after Exit; it is not a permanent disable.

The native shell may place the icon into overflow. The application does not change
notification-area visibility preferences. WinForms handles native shell icon life
cycle; Explorer restart and full Windows reboot were not manually exercised.

## Processes, transport and safety

GravityGateway remains the existing headless user task. GravityTray is an independent
Limited/Interactive user-logon task with IgnoreNew, recovery on failure and no
execution time limit. Per-user/session mutex prevents duplicate tray instances.

Tray has no TCP/UDP listener. It polls fixed 127.0.0.1:58900 health/status with proxy
and redirects disabled. Bearer token comes from the private local admin_token file,
not command arguments. Response buffering is bounded; no API content is logged.

Native UI and diagnostic CLI share one TrayController. Commands are an allowlist:
service start/stop/restart on the sibling installed gravity.exe, no shell command
interpolation. CLI is hidden. Process, output drain and IPC have bounded budgets;
background probes do not block commands and stale probes cannot undo Stop.
Only confirmed absence of the sibling gateway process means Stopped. A network
failure while that process exists remains Unknown. Pipe replies use explicit
UTF-8 and an acknowledgement before the server closes the connection.

Named pipe and mutex names include user SID and Windows session, with explicit
user ACLs. CLI --status supports installer diagnostics; --quit closes only UI for
component replacement. User-facing Exit uses --exit semantics and stops the gateway.
Commands --start/--stop/--restart/--exit drive the same controller as menu clicks.
No new Firewall rule is needed for the tray.

## Build and packaging

scripts/Build-Tray.ps1 packages unchanged PNGs as ICO, invokes the Windows .NET
Framework C# compiler with GUI subsystem and asInvoker manifest, and runs controller
assertions. Test executable uses fakes: it creates no NotifyIcon, tasks or network
listeners. Installer scripts have separate PowerShell 5.1/7 checks.

Bundle manifest schema2 requires trayVersion, gravity-tray.exe and Install-Tray.ps1
covered by SHA-256/size. Existing schema1 manifests remain readable for their old
bundled installers; new installs use the complete schema2 release. Installer closes
only its own tray instance before replacement, validates the task and supports a
protected rollback. Uninstall removes both tasks/components, keeping data by default.

No computer-use, UI clicking, screenshots, admin cleanup or external publication is
part of the tray verification. The subsequent approved old mgy cleanup is recorded
in VALIDATION.md; it does not change tray behavior.

## Phone pairing

Connect phone (Подключить телефон…) opens a native WinForms window with our icon,
QR, Copy link, New QR and a five-minute countdown. It requests the invitation from
loopback using the private admin file; the admin key never enters the QR/link.
The form cancels outstanding I/O and disposes its image/timer on close or tray exit.
No browser, additional listener, Firewall rule or background helper is started.
See [PAIRING.md](PAIRING.md) for user steps and the authentication contract.
