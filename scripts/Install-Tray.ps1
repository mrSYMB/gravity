#Requires -Version 5.1
[CmdletBinding(SupportsShouldProcess)]
param([Parameter(Mandatory)][string]$PackageDirectory)
$ErrorActionPreference = 'Stop'
Import-Module (Join-Path $PSScriptRoot 'Gravity.Install.psm1') -Force
$manifest = Test-GravityBundle $PackageDirectory
if ($manifest.schemaVersion -ne 2) { throw 'This installer requires a Gravity package with the tray component.' }
$paths = Get-GravityPaths
$null = Assert-GravityContainedPath $paths.TrayBinary $paths.Profile
$null = Assert-GravityContainedPath $paths.Data $paths.Profile
if (-not (Test-Path -LiteralPath $paths.Binary) -or (Get-GravityFileHash $paths.Binary) -ne ($manifest.files | Where-Object path -eq 'gravity.exe').sha256) { throw 'Install the matching Gravity gateway before its tray component.' }
if (-not (Test-GravityTaskDefinition (Get-ScheduledTask -TaskName GravityGateway -ErrorAction Stop) $paths.Binary $paths.Data)) { throw 'The gateway auto-start must match this profile before tray installation.' }
if (-not $PSCmdlet.ShouldProcess($paths.TrayBinary, 'Install the Gravity tray and limited user-logon auto-start')) { return }
$task = Get-ScheduledTask -TaskName GravityTray -ErrorAction SilentlyContinue
if ($task -and -not (Test-GravityTrayTaskDefinition $task $paths.TrayBinary $paths.Data)) { throw 'GravityTray has unexpected actions, privileges or identity.' }
$oldExists = Test-Path -LiteralPath $paths.TrayBinary
$wasRunning = @(Get-CimInstance Win32_Process -Filter "Name='gravity-tray.exe'" | Where-Object { $_.ExecutablePath -eq $paths.TrayBinary }).Count -gt 0
$oldXml = if ($task) { Export-ScheduledTask -TaskName GravityTray } else { $null }
$source = Join-Path $PackageDirectory 'gravity-tray.exe'
$different = -not $oldExists -or (Get-GravityFileHash $paths.TrayBinary) -ne (Get-GravityFileHash $source)
$backup = Join-Path $paths.Data ('install-backups\tray-' + [DateTime]::UtcNow.ToString('yyyyMMdd-HHmmss-fff'))
$changed = $false; $configured = $false; $closed = $false; $staged = $null; $shortcutCreated = $false
try {
    if ($different -or -not $task) {
        Protect-GravityDirectory $backup -Parent $paths.Data
        if ($oldExists) { Copy-Item -LiteralPath $paths.TrayBinary -Destination (Join-Path $backup 'gravity-tray.exe') }
        if ($oldXml) { [IO.File]::WriteAllText((Join-Path $backup 'GravityTray.xml'), $oldXml) }
    }
    if ($different) {
        if ($wasRunning) { $closed = $true; Stop-GravityTray $paths.TrayBinary }
        $staged = Join-Path $paths.Bin ('gravity-tray-' + [guid]::NewGuid().ToString('N') + '.pending')
        $null = Assert-GravityContainedPath $staged $paths.Bin
        Copy-Item -LiteralPath $source -Destination $staged
        $changed = $true
        Move-Item -LiteralPath $staged -Destination $paths.TrayBinary -Force
    }
    if ($different -or -not $task) {
        $configured = $true
        $definition = New-GravityTrayTaskDefinition $paths.TrayBinary $paths.Data
        $null = Register-ScheduledTask -TaskName GravityTray -InputObject $definition -Force
    }
    Start-ScheduledTask -TaskName GravityTray
    $null = Wait-GravityTray $paths.TrayBinary $manifest.trayVersion
    $shortcutCreated = Install-GravityShortcut $paths.Shortcut $paths.Bin $paths.Data $paths.TrayBinary
    Write-Host "Gravity tray $($manifest.trayVersion) is running. Its menu can start, stop, restart or exit Gravity."
    Write-Host "Desktop shortcut: $($paths.Shortcut)"
} catch {
    $failure = $_
    if ($shortcutCreated) { Remove-GravityShortcut $paths.Shortcut $paths.Bin $paths.Data $paths.TrayBinary | Out-Null }
    if ($changed -or $configured -or $closed) {
        try {
            if (Test-Path -LiteralPath $paths.TrayBinary) { Stop-GravityTray $paths.TrayBinary }
            if ($changed -and $oldExists) { Copy-Item -LiteralPath (Join-Path $backup 'gravity-tray.exe') -Destination $paths.TrayBinary -Force }
            if ($changed -and -not $oldExists -and (Test-Path -LiteralPath $paths.TrayBinary)) { Remove-Item -LiteralPath $paths.TrayBinary -Force }
            if ($configured) {
                if ($oldXml) { $null = Register-ScheduledTask -TaskName GravityTray -Xml $oldXml -Force }
                elseif (Get-ScheduledTask -TaskName GravityTray -ErrorAction SilentlyContinue) { Unregister-ScheduledTask -TaskName GravityTray -Confirm:$false }
            }
            if ($wasRunning) {
                if ($oldXml) { Start-ScheduledTask -TaskName GravityTray }
                else { Start-Process -FilePath $paths.TrayBinary -WorkingDirectory $paths.Data -WindowStyle Hidden }
            }
        } catch { Write-Warning 'Tray rollback was incomplete. The protected installation backup contains the prior component.' }
    }
    throw $failure
} finally {
    if ($staged -and (Test-Path -LiteralPath $staged)) { $null = Assert-GravityContainedPath $staged $paths.Bin; Remove-Item -LiteralPath $staged -Force }
}
