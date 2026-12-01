Set-StrictMode -Version 2.0

function Get-GravityPaths {
    param(
        [string]$ProfileRoot = [Environment]::GetFolderPath('UserProfile'),
        [string]$DesktopRoot = [Environment]::GetFolderPath('Desktop')
    )
    $profilePath = [IO.Path]::GetFullPath($ProfileRoot).TrimEnd('\')
    [pscustomobject]@{
        Profile = $profilePath
        Bin = Join-Path $profilePath '.local\bin'
        Binary = Join-Path $profilePath '.local\bin\gravity.exe'
        TrayBinary = Join-Path $profilePath '.local\bin\gravity-tray.exe'
        Data = Join-Path $profilePath '.gravity'
        LegacyData = Join-Path $profilePath '.multigravity'
        LegacyBinary = Join-Path $profilePath '.local\bin\mgy.exe'
        Shortcut = Join-Path ([IO.Path]::GetFullPath($DesktopRoot).TrimEnd('\')) 'Gravity.lnk'
    }
}

function Get-GravityShortcutArguments {
    param([string]$Bin, [string]$Data)
    $powershell = Join-Path $env:WINDIR 'System32\WindowsPowerShell\v1.0\powershell.exe'
    $command = "& { `$ErrorActionPreference='Stop'; try { `$bin='$Bin'; `$env:GRAVITY_DATA_DIR='$Data'; & (Join-Path `$bin 'gravity.exe') service start; if (`$LASTEXITCODE -ne 0) { throw 'Gravity gateway did not start.' }; Start-Process -FilePath (Join-Path `$bin 'gravity-tray.exe') -WorkingDirectory `$env:GRAVITY_DATA_DIR -WindowStyle Hidden } catch { Add-Type -AssemblyName System.Windows.Forms; [void][System.Windows.Forms.MessageBox]::Show('Gravity could not start. Check the installation.','Gravity'); exit 1 } }"
    return '--headless "' + $powershell + '" -NoLogo -NoProfile -NonInteractive -Command "' + $command + '"'
}

function Test-GravityShortcut {
    param([string]$Path, [string]$Bin, [string]$Data, [string]$TrayBinary)
    if (-not (Test-Path -LiteralPath $Path)) { return $false }
    $shell = New-Object -ComObject WScript.Shell
    $shortcut = $shell.CreateShortcut($Path)
    $target = Join-Path $env:WINDIR 'System32\conhost.exe'
    return $shortcut.TargetPath -eq $target -and
        $shortcut.Arguments -eq (Get-GravityShortcutArguments $Bin $Data) -and
        $shortcut.WorkingDirectory -eq $Data -and
        $shortcut.IconLocation -eq ($TrayBinary + ',0') -and
        $shortcut.WindowStyle -eq 7
}

function Install-GravityShortcut {
    param([string]$Path, [string]$Bin, [string]$Data, [string]$TrayBinary)
    $desktop = Split-Path -Parent ([IO.Path]::GetFullPath($Path))
    if (-not (Test-Path -LiteralPath $desktop -PathType Container)) { throw 'The desktop folder is not available.' }
    if (Test-GravityShortcut $Path $Bin $Data $TrayBinary) { return $false }
    $shell = New-Object -ComObject WScript.Shell
    $shortcut = $shell.CreateShortcut($Path)
    $shortcut.TargetPath = Join-Path $env:WINDIR 'System32\conhost.exe'
    $shortcut.Arguments = Get-GravityShortcutArguments $Bin $Data
    $shortcut.WorkingDirectory = $Data
    $shortcut.IconLocation = $TrayBinary + ',0'
    $shortcut.Description = 'Gravity - start gateway and tray'
    $shortcut.WindowStyle = 7
    $shortcut.Save()
    return $true
}

function Remove-GravityShortcut {
    param([string]$Path, [string]$Bin, [string]$Data, [string]$TrayBinary)
    if (-not (Test-Path -LiteralPath $Path)) { return $false }
    if (-not (Test-GravityShortcut $Path $Bin $Data $TrayBinary)) { return $false }
    Remove-Item -LiteralPath $Path -Force
    return $true
}

function Assert-GravityContainedPath {
    param([string]$Path, [string]$Parent)
    $absolute = [IO.Path]::GetFullPath($Path)
    $boundary = [IO.Path]::GetFullPath($Parent).TrimEnd('\', '/') + [IO.Path]::DirectorySeparatorChar
    if (-not $absolute.StartsWith($boundary, [StringComparison]::OrdinalIgnoreCase)) {
        throw "Path escapes its expected directory: $Path"
    }
    $cursor = $absolute
    while ($cursor -and $cursor.Length -ge $boundary.TrimEnd('\', '/').Length) {
        if (Test-Path -LiteralPath $cursor) {
            $item = Get-Item -LiteralPath $cursor -Force
            if ($item.Attributes -band [IO.FileAttributes]::ReparsePoint) { throw "Refusing reparse point: $cursor" }
        }
        $next = Split-Path -Parent $cursor
        if ($next -eq $cursor) { break }
        $cursor = $next
    }
    $absolute
}

function Protect-GravityDirectory {
    param([string]$Path, [Parameter(Mandatory)][string]$Parent, [ValidatePattern('^S-1-5-21-(\d+-){3}\d+$')][string]$UserSid)
    $null = Assert-GravityContainedPath $Path $Parent
    $identity = [Security.Principal.WindowsIdentity]::GetCurrent().User
    $allowed = @($identity.Value, 'S-1-5-18', 'S-1-5-32-544')
    if ($UserSid -and $UserSid -notin $allowed) { $allowed += $UserSid }
    if (Test-Path -LiteralPath $Path) {
        $existing = Get-Acl -LiteralPath $Path
        $unexpected = @($existing.Access | Where-Object {
            $_.AccessControlType.ToString() -ne 'Allow' -or $_.IdentityReference.Translate([Security.Principal.SecurityIdentifier]).Value -notin $allowed
        })
        $ownFullControl = @($existing.Access | Where-Object {
            $_.IdentityReference.Translate([Security.Principal.SecurityIdentifier]).Value -eq $identity.Value -and
            ($_.FileSystemRights -band [Security.AccessControl.FileSystemRights]::FullControl) -eq [Security.AccessControl.FileSystemRights]::FullControl
        })
        if ($existing.AreAccessRulesProtected -and $unexpected.Count -eq 0 -and $ownFullControl.Count -gt 0) { return }
    }
    $null = New-Item -ItemType Directory -Path $Path -Force
    $security = New-Object Security.AccessControl.DirectorySecurity
    $security.SetAccessRuleProtection($true, $false)
    foreach ($sid in $allowed) {
        $principal = New-Object Security.Principal.SecurityIdentifier($sid)
        $rule = New-Object Security.AccessControl.FileSystemAccessRule($principal, 'FullControl', 'ContainerInherit,ObjectInherit', 'None', 'Allow')
        $security.AddAccessRule($rule)
    }
    Set-Acl -LiteralPath $Path -AclObject $security
    if (-not (Get-Acl -LiteralPath $Path).AreAccessRulesProtected) { throw 'The private directory ACL could not be verified.' }
}

function Test-GravityAdministrator {
    ([Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()).IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)
}

function ConvertTo-GravityConfiguration {
    param([string]$Text, [string]$LegacyData, [string]$Data)
    # The previous personal setup used this deliberately empty cockpit directory.
    # Unknown legacy path settings require review rather than a blanket replacement.
    $expected = Join-Path $LegacyData 'empty-cockpit'
    $replacement = Join-Path $Data 'empty-cockpit'
    $lines = $Text -split '\r?\n'
    for ($index = 0; $index -lt $lines.Count; $index++) {
        $line = $lines[$index]
        if ($line -match '^\s*#' -or $line -notmatch '\.multigravity[\\/]') { continue }
        if ($line -notmatch '^\s*COCKPIT_DATA_DIR\s*=(.*)$' -or $Matches[1].Trim().Trim('"', "'") -ne $expected) {
            throw 'An unrecognized legacy configuration path needs migration before uninstall.'
        }
        $lines[$index] = 'COCKPIT_DATA_DIR=' + $replacement
    }
    $lines -join "`n"
}

function Get-GravityTailscale {
    $command = Get-Command tailscale.exe -ErrorAction SilentlyContinue
    $executable = if ($command) { $command.Source } else { Join-Path $env:ProgramFiles 'Tailscale\tailscale.exe' }
    if (-not (Test-Path -LiteralPath $executable)) { throw 'Install Tailscale and sign in before installing the gateway.' }
    $addresses = @(& $executable ip -4 2>$null)
    if ($LASTEXITCODE -ne 0) { throw 'Tailscale is not connected.' }
    $ip = $addresses | Where-Object { $_ -match '^100\.(?:6[4-9]|[7-9]\d|1[01]\d|12[0-7])\.\d{1,3}\.\d{1,3}$' } | Select-Object -First 1
    if (-not $ip) { throw 'Tailscale did not return a mesh IPv4 address.' }
    $interface = Get-NetIPAddress -AddressFamily IPv4 -IPAddress $ip -ErrorAction Stop | Select-Object -First 1
    if ($interface.InterfaceAlias -notmatch '^Tailscale') { throw 'The mesh address is not assigned to a Tailscale interface.' }
    [pscustomobject]@{ Address = [string]$ip; Interface = $interface.InterfaceAlias }
}

function Test-GravityFirewall {
    param([string]$Binary, $Tailscale)
    $rule = Get-NetFirewallRule -Name GravityGatewayTailscale -ErrorAction SilentlyContinue
    if (-not $rule) { return $false }
    $application = $rule | Get-NetFirewallApplicationFilter
    $port = $rule | Get-NetFirewallPortFilter
    $address = $rule | Get-NetFirewallAddressFilter
    $network = $rule | Get-NetFirewallInterfaceFilter
    return ($rule.Enabled.ToString() -eq 'True' -and $rule.Direction.ToString() -eq 'Inbound' -and
        $rule.Action.ToString() -eq 'Allow' -and $application.Program -eq $Binary -and
        $port.Protocol.ToString() -in @('TCP', '6') -and (@($port.LocalPort) -join ',') -eq '58900' -and
        (@($address.LocalAddress) -join ',') -eq $Tailscale.Address -and
        (@($address.RemoteAddress) -join ',') -in @('100.64.0.0/10', '100.64.0.0/255.192.0.0') -and
        (@($network.InterfaceAlias) -join ',') -eq $Tailscale.Interface)
}

function Initialize-GravityFirewall {
    param([string]$Binary, $Tailscale)
    if (Test-GravityFirewall $Binary $Tailscale) { return $false }
    if (Get-NetFirewallRule -Name GravityGatewayTailscale -ErrorAction SilentlyContinue) {
        throw 'GravityGatewayTailscale exists with unexpected settings. Review it before installation; the installer will not broaden it.'
    }
    if (-not (Test-GravityAdministrator)) {
        throw 'First installation needs an Administrator PowerShell to create the Tailscale-only Firewall rule. No gateway has been started.'
    }
    $null = New-NetFirewallRule -Name GravityGatewayTailscale -DisplayName 'Gravity Gateway - Tailscale only' -Direction Inbound -Action Allow -Enabled True -Profile Any -Program $Binary -Protocol TCP -LocalPort 58900 -LocalAddress $Tailscale.Address -RemoteAddress '100.64.0.0/10' -InterfaceAlias $Tailscale.Interface
    if (-not (Test-GravityFirewall $Binary $Tailscale)) { throw 'The Tailscale Firewall rule could not be verified.' }
    return $true
}

function Test-GravityBundle {
    param([Parameter(Mandatory)][string]$Directory)
    $root = [IO.Path]::GetFullPath($Directory).TrimEnd('\', '/')
    $manifest = Get-Content -LiteralPath (Join-Path $root 'release-manifest.json') -Raw | ConvertFrom-Json
    if ($manifest.schemaVersion -notin @(1, 2) -or $manifest.product -ne 'Gravity' -or $manifest.port -ne 58900) { throw 'Unsupported Gravity package manifest.' }
    if ($manifest.schemaVersion -eq 2 -and $manifest.trayVersion -notmatch '^\d+\.\d+\.\d+$') { throw 'Invalid tray component version.' }
    if ($manifest.gatewayVersion -notmatch '^\d+\.\d+\.\d+-gravity\.\d+$' -or $manifest.androidVersion -notmatch '^\d+\.\d+\.\d+-gravity\.\d+$') { throw 'Invalid release version.' }
    $seen = @{}
    foreach ($file in $manifest.files) {
        if ($file.path -notmatch '^[A-Za-z0-9_./-]+$' -or $file.path -match '(^|/)\.\.?(/|$)|//' -or [IO.Path]::IsPathRooted($file.path)) { throw 'Invalid package file path.' }
        if ($seen.ContainsKey($file.path)) { throw 'Duplicate package file.' }
        $seen[$file.path] = $true
        $path = Assert-GravityContainedPath (Join-Path $root $file.path) $root
        if (-not (Test-Path -LiteralPath $path -PathType Leaf)) { throw "Package file missing: $($file.path)" }
        if ($file.sha256 -notmatch '^[a-fA-F0-9]{64}$' -or (Get-GravityFileHash $path) -ne $file.sha256 -or (Get-Item -LiteralPath $path).Length -ne $file.bytes) { throw "Package integrity check failed: $($file.path)" }
    }
    foreach ($required in @('gravity.exe', 'Gravity.apk', 'install.ps1', 'scripts/Install-Local.ps1', 'scripts/Gravity.Install.psm1', 'licenses/Gateway-MIT.txt')) {
        if (-not $seen.ContainsKey($required)) { throw "Required package file not covered by manifest: $required" }
    }
    if ($manifest.schemaVersion -eq 2) {
        foreach ($required in @('gravity-tray.exe', 'scripts/Install-Tray.ps1')) {
            if (-not $seen.ContainsKey($required)) { throw "Required tray package file missing: $required" }
        }
    }
    foreach ($entry in Get-ChildItem -LiteralPath $root -Force -Recurse) {
        if ($entry.Attributes -band [IO.FileAttributes]::ReparsePoint) { throw 'Package contains a reparse point.' }
        if (-not $entry.PSIsContainer) {
            $relative = $entry.FullName.Substring($root.Length + 1).Replace('\', '/')
            if ($relative -ne 'release-manifest.json' -and -not $seen.ContainsKey($relative)) { throw "Unlisted package file: $relative" }
        }
    }
    $manifest
}

function Get-GravityFileHash {
    param([Parameter(Mandatory)][string]$Path)
    # Get-FileHash in Windows PowerShell 5.1 can skip an internal property read
    # under a caller's WhatIf preference. Hashing must always remain a real read.
    $stream = [IO.File]::OpenRead($Path)
    $sha = [Security.Cryptography.SHA256]::Create()
    try { [BitConverter]::ToString($sha.ComputeHash($stream)).Replace('-', '') }
    finally { $sha.Dispose(); $stream.Dispose() }
}

function Assert-GravityArchive {
    param([string]$Archive)
    Add-Type -AssemblyName System.IO.Compression.FileSystem, System.IO.Compression
    $zip = [IO.Compression.ZipFile]::OpenRead($Archive)
    try {
        $expanded = [long]0
        $seen = @{}
        if ($zip.Entries.Count -gt 4096) { throw 'Too many archive entries.' }
        foreach ($entry in $zip.Entries) {
            if ($seen.ContainsKey($entry.FullName)) { throw 'Duplicate archive entry.' }
            $seen[$entry.FullName] = $true
            if ($entry.FullName -match '\\|(^|/)\.\.?(/|$)|//|^[\/]|:' -or (($entry.ExternalAttributes -shr 16) -band 0xF000) -eq 0xA000) { throw 'Unsafe archive entry.' }
            $expanded += $entry.Length
            if ($expanded -gt 512MB) { throw 'Gravity package exceeds its expanded size limit.' }
        }
    } finally { $zip.Dispose() }
}

function Invoke-GravityCommand {
    param([string]$Binary, [string[]]$Arguments)
    & $Binary @Arguments
    if ($LASTEXITCODE -ne 0) { throw "Gravity command failed: $($Arguments -join ' ')" }
}

function New-GravityTaskDefinition {
    param([string]$Binary, [string]$Data)
    $sid = [Security.Principal.WindowsIdentity]::GetCurrent().User.Value
    $log = Join-Path $Data 'logs\service.log'
    $arguments = '--headless "' + $Binary + '" run -qr=false -port 58900 -no-discovery -log-file "' + $log + '"'
    $action = New-ScheduledTaskAction -Execute (Join-Path $env:SystemRoot 'System32\conhost.exe') -Argument $arguments -WorkingDirectory $Data
    $trigger = New-ScheduledTaskTrigger -AtLogOn -User $sid
    $principal = New-ScheduledTaskPrincipal -UserId $sid -LogonType Interactive -RunLevel Limited
    $settings = New-ScheduledTaskSettingsSet -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries -StartWhenAvailable -MultipleInstances IgnoreNew -RestartCount 3 -RestartInterval (New-TimeSpan -Minutes 1) -ExecutionTimeLimit ([TimeSpan]::Zero)
    New-ScheduledTask -Action $action -Trigger $trigger -Principal $principal -Settings $settings -Description 'Gravity private Tailscale gateway; silent user logon startup'
}

function Resolve-GravityUserSid {
    param([string]$User)
    if ($User -match '^S-1-5-21-') { return $User }
    if (-not $User) { return '' }
    try { (New-Object Security.Principal.NTAccount($User)).Translate([Security.Principal.SecurityIdentifier]).Value } catch { '' }
}

function Test-GravityTaskDefinition {
    param($Task, [string]$Binary, [string]$Data, [string]$UserSid = [Security.Principal.WindowsIdentity]::GetCurrent().User.Value)
    if (-not $Task -or @($Task.Actions).Count -ne 1 -or @($Task.Triggers).Count -ne 1) { return $false }
    $action = @($Task.Actions)[0]
    $trigger = @($Task.Triggers)[0]
    $log = Join-Path $Data 'logs\service.log'
    $quoted = '--headless "' + $Binary + '" run -qr=false -port 58900 -no-discovery -log-file "' + $log + '"'
    $binaryArgument = if ($Binary -match '\s') { '"' + $Binary + '"' } else { $Binary }
    $logArgument = if ($log -match '\s') { '"' + $log + '"' } else { $log }
    $native = '--headless ' + $binaryArgument + ' run -qr=false -port 58900 -no-discovery -log-file ' + $logArgument
    return ($action.Execute -eq (Join-Path $env:SystemRoot 'System32\conhost.exe') -and
        $action.Arguments -in @($quoted, $native) -and $action.WorkingDirectory -eq $Data -and
        (Resolve-GravityUserSid $Task.Principal.UserId) -eq $UserSid -and
        $Task.Principal.RunLevel.ToString() -eq 'Limited' -and $Task.Principal.LogonType.ToString() -eq 'Interactive' -and
        $trigger.CimClass.CimClassName -eq 'MSFT_TaskLogonTrigger' -and $trigger.Enabled -and
        (Resolve-GravityUserSid $trigger.UserId) -eq $UserSid -and $Task.Settings.MultipleInstances.ToString() -eq 'IgnoreNew')
}

function New-GravityTrayTaskDefinition {
    param([string]$Binary, [string]$Data)
    $sid = [Security.Principal.WindowsIdentity]::GetCurrent().User.Value
    $action = New-ScheduledTaskAction -Execute $Binary -WorkingDirectory $Data
    $trigger = New-ScheduledTaskTrigger -AtLogOn -User $sid
    $principal = New-ScheduledTaskPrincipal -UserId $sid -LogonType Interactive -RunLevel Limited
    $settings = New-ScheduledTaskSettingsSet -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries -StartWhenAvailable -MultipleInstances IgnoreNew -RestartCount 3 -RestartInterval (New-TimeSpan -Minutes 1) -ExecutionTimeLimit ([TimeSpan]::Zero)
    New-ScheduledTask -Action $action -Trigger $trigger -Principal $principal -Settings $settings -Description 'Gravity notification-area controller; user logon, no console window'
}

function Test-GravityTrayTaskDefinition {
    param($Task, [string]$Binary, [string]$Data)
    if (-not $Task -or @($Task.Actions).Count -ne 1 -or @($Task.Triggers).Count -ne 1) { return $false }
    $sid = [Security.Principal.WindowsIdentity]::GetCurrent().User.Value
    $action = @($Task.Actions)[0]; $trigger = @($Task.Triggers)[0]
    return ($action.Execute -eq $Binary -and [string]::IsNullOrEmpty($action.Arguments) -and $action.WorkingDirectory -eq $Data -and
        (Resolve-GravityUserSid $Task.Principal.UserId) -eq $sid -and $Task.Principal.RunLevel.ToString() -eq 'Limited' -and
        $Task.Principal.LogonType.ToString() -eq 'Interactive' -and $trigger.CimClass.CimClassName -eq 'MSFT_TaskLogonTrigger' -and
        $trigger.Enabled -and (Resolve-GravityUserSid $trigger.UserId) -eq $sid -and $Task.Settings.MultipleInstances.ToString() -eq 'IgnoreNew')
}

function Invoke-GravityTrayCommand {
    param([string]$Binary, [ValidateSet('status', 'quit', 'start', 'stop', 'restart', 'exit')][string]$Command)
    $info = New-Object Diagnostics.ProcessStartInfo
    $info.FileName = $Binary
    $info.Arguments = '--' + $Command
    $info.UseShellExecute = $false
    $info.CreateNoWindow = $true
    $info.WindowStyle = [Diagnostics.ProcessWindowStyle]::Hidden
    $info.RedirectStandardOutput = $true
    $info.RedirectStandardError = $true
    $info.StandardOutputEncoding = New-Object Text.UTF8Encoding($false)
    $process = New-Object Diagnostics.Process
    $process.StartInfo = $info
    try {
        $null = $process.Start()
        $stdout = $process.StandardOutput.ReadToEndAsync()
        $stderr = $process.StandardError.ReadToEndAsync()
        $timeout = if ($Command -in @('status', 'quit')) { 8000 } else { 100000 }
        if (-not $process.WaitForExit($timeout)) { $process.Kill(); throw 'Tray command timed out.' }
        $reply = $stdout.GetAwaiter().GetResult() | ConvertFrom-Json
        if ($process.ExitCode -ne 0 -or -not $reply.ok) { throw 'Gravity tray could not complete the command. It may be busy or not running.' }
        $reply
    } finally { $process.Dispose() }
}

function Wait-GravityTrayStopped {
    param([string]$Binary)
    $limit = [DateTime]::UtcNow.AddSeconds(10)
    do {
        $owned = @(Get-CimInstance Win32_Process -Filter "Name='gravity-tray.exe'" | Where-Object { $_.ExecutablePath -eq $Binary })
        if ($owned.Count -eq 0) { return }
        Start-Sleep -Milliseconds 150
    } while ([DateTime]::UtcNow -lt $limit)
    throw 'The installed tray did not close. No tray executable was replaced.'
}

function Stop-GravityTray {
    param([string]$Binary)
    $owned = @(Get-CimInstance Win32_Process -Filter "Name='gravity-tray.exe'" | Where-Object { $_.ExecutablePath -eq $Binary })
    if ($owned.Count -eq 0) { return }
    $state = Invoke-GravityTrayCommand $Binary 'status'
    if ($state.executable -ne $Binary) { throw 'A different Gravity tray instance is running in this user session.' }
    $null = Invoke-GravityTrayCommand $Binary 'quit'
    Wait-GravityTrayStopped $Binary
}

function Wait-GravityTray {
    param([string]$Binary, [string]$Version)
    $limit = [DateTime]::UtcNow.AddSeconds(15)
    do {
        try {
            $state = Invoke-GravityTrayCommand $Binary 'status'
            if ($state.iconVisible -and $state.executable -eq $Binary -and $state.version -eq $Version) { return $state }
        } catch { }
        Start-Sleep -Milliseconds 250
    } while ([DateTime]::UtcNow -lt $limit)
    throw 'The tray did not confirm its icon and local control interface.'
}

function Wait-GravityStopped {
    param([string]$Binary)
    $limit = [DateTime]::UtcNow.AddSeconds(12)
    do {
        $processes = @(Get-CimInstance Win32_Process -Filter "Name='gravity.exe'" | Where-Object { $_.ExecutablePath -eq $Binary })
        if ($processes.Count -eq 0) { return }
        Start-Sleep -Milliseconds 200
    } while ([DateTime]::UtcNow -lt $limit)
    throw 'The installed Gravity process did not stop; no executable was replaced.'
}

function Wait-GravityHealth {
    param([string]$DataDirectory)
    $limit = [DateTime]::UtcNow.AddSeconds(25)
    do {
        try {
            $token = (Get-Content -LiteralPath (Join-Path $DataDirectory 'admin_token') -Raw -ErrorAction Stop).Trim()
            # Forwarding metadata disables implicit localhost trust: this probe
            # must validate the saved token, not just prove that HTTP is alive.
            $reply = Invoke-RestMethod -Uri 'http://127.0.0.1:58900/gateway/status' -Headers @{ Authorization = "Bearer $token"; 'X-Forwarded-For' = '127.0.0.1' } -TimeoutSec 3 -ErrorAction Stop
            if ($reply.status -in @('connected', 'disconnected', 'searching', 'waiting')) { return $reply }
        } catch { }
        Start-Sleep -Milliseconds 300
    } while ([DateTime]::UtcNow -lt $limit)
    throw 'The installed gateway did not answer its authenticated status endpoint.'
}

Export-ModuleMember -Function *-Gravity*
