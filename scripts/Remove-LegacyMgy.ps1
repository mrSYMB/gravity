#Requires -Version 5.1
[CmdletBinding(SupportsShouldProcess, ConfirmImpact = 'Medium')]
param([string]$ProfileRoot = [Environment]::GetFolderPath('UserProfile'))
$ErrorActionPreference = 'Stop'
Import-Module (Join-Path $PSScriptRoot 'Gravity.Install.psm1') -Force
$paths = Get-GravityPaths -ProfileRoot $ProfileRoot
foreach ($path in @($paths.Data, $paths.LegacyData, $paths.LegacyBinary)) { $null = Assert-GravityContainedPath $path $paths.Profile }
if (-not (Test-Path -LiteralPath $paths.Binary)) { throw 'Install and verify Gravity before removing the legacy program.' }
$gravityTask = Get-ScheduledTask -TaskName GravityGateway -ErrorAction Stop
if ((@($gravityTask.Actions.Arguments) -join ' ') -notlike "*$($paths.Binary)*") { throw 'GravityGateway is not installed for the requested profile.' }
$profiles = @(Get-CimInstance Win32_UserProfile | Where-Object { $_.LocalPath -eq $paths.Profile })
if ($profiles.Count -ne 1) { throw 'Could not resolve the original profile SID.' }
$userSid = $profiles[0].SID
if (-not (Test-GravityTaskDefinition $gravityTask $paths.Binary $paths.Data $userSid)) { throw 'Gravity auto-start identity or configuration does not match the requested profile.' }
$runKey = "Registry::HKEY_USERS\$userSid\Software\Microsoft\Windows\CurrentVersion\Run"
if (-not (Test-Path -LiteralPath "Registry::HKEY_USERS\$userSid")) { throw 'The original user registry hive is not loaded; no legacy data was removed.' }
$health = Wait-GravityHealth $paths.Data
if ($health.status -ne 'connected' -or $health.upstream.is_healthy -ne $true) { throw 'Gravity must have a healthy Antigravity connection before legacy removal.' }
$task = Get-ScheduledTask -TaskName MultigravityGateway -ErrorAction SilentlyContinue
if ($task -and (@($task.Actions.Arguments) -join ' ') -notlike "*$($paths.LegacyBinary)*") { throw 'MultigravityGateway points to an unexpected program. It will not be removed.' }
$legacyToken = Join-Path $paths.LegacyData 'admin_token'
$activeToken = Join-Path $paths.Data 'admin_token'
if (Test-Path -LiteralPath $legacyToken) {
    if ((Get-GravityFileHash $legacyToken) -ne (Get-GravityFileHash $activeToken)) { throw 'The legacy admin token differs from Gravity. Resolve migration before removing data.' }
}
$config = Assert-GravityContainedPath (Join-Path $paths.Data '.env') $paths.Data
$oldConfig = if (Test-Path -LiteralPath $config) { [IO.File]::ReadAllText($config) } else { $null }
$newConfig = if ($null -ne $oldConfig) { ConvertTo-GravityConfiguration $oldConfig $paths.LegacyData $paths.Data } else { $null }
$legacyRules = @(Get-NetFirewallApplicationFilter | Where-Object { $_.Program -eq $paths.LegacyBinary } | Get-NetFirewallRule)
if ($legacyRules.Count -gt 0 -and -not (Test-GravityAdministrator)) { throw 'Removing legacy Firewall rules requires Administrator PowerShell.' }
if (-not $PSCmdlet.ShouldProcess('Legacy mgy task, executable and .multigravity data', 'Back up privately, then uninstall the old mgy installation')) { return }
$backup = Join-Path $paths.Data ('migration-backup\legacy-uninstall-' + [DateTime]::UtcNow.ToString('yyyyMMdd-HHmmss-fff'))
Protect-GravityDirectory $backup -Parent $paths.Data -UserSid $userSid
if ($null -ne $oldConfig) { [IO.File]::WriteAllText((Join-Path $backup 'Gravity-env-before-migration.txt'), $oldConfig) }
if ($task) { [IO.File]::WriteAllText((Join-Path $backup 'MultigravityGateway.xml'), (Export-ScheduledTask -TaskName MultigravityGateway)) }
if (Test-Path -LiteralPath $paths.LegacyBinary) { Copy-Item -LiteralPath $paths.LegacyBinary -Destination (Join-Path $backup 'mgy.exe') }
if (Test-Path -LiteralPath $paths.LegacyData) {
    # Refuse junctions before recursive copy/delete; the target is the exact former app directory.
    if (Get-ChildItem -LiteralPath $paths.LegacyData -Force -Recurse | Where-Object { $_.Attributes -band [IO.FileAttributes]::ReparsePoint }) { throw 'A legacy data reparse point requires manual review.' }
    Copy-Item -LiteralPath $paths.LegacyData -Destination (Join-Path $backup 'legacy-data') -Recurse
    foreach ($file in Get-ChildItem -LiteralPath $paths.LegacyData -Force -Recurse -File) {
        $relative = $file.FullName.Substring($paths.LegacyData.Length).TrimStart('\')
        $copy = Join-Path (Join-Path $backup 'legacy-data') $relative
        if ((Get-GravityFileHash $file.FullName) -ne (Get-GravityFileHash $copy)) { throw 'Legacy data backup verification failed.' }
    }
}
# If a protected old task cannot be deleted, stop here; leave executable/data intact.
if ($task) {
    if ($task.State.ToString() -eq 'Running') { Stop-ScheduledTask -TaskName MultigravityGateway }
    Unregister-ScheduledTask -TaskName MultigravityGateway -Confirm:$false -ErrorAction Stop
}
$processes = @(Get-CimInstance Win32_Process -Filter "Name='mgy.exe'" | Where-Object { $_.ExecutablePath -eq $paths.LegacyBinary })
foreach ($process in $processes) { Stop-Process -Id $process.ProcessId -ErrorAction Stop }
if (Test-Path -LiteralPath $runKey) {
    $runValues = Get-ItemProperty -LiteralPath $runKey
    foreach ($name in @('MultigravityGateway', 'mgy', 'Multigravity')) {
        # A missing Run value is normal on task-only or partially removed installs.
        # Get-ItemPropertyValue can throw even with SilentlyContinue under Stop.
        $entry = $runValues.PSObject.Properties[$name]
        if ($entry -and $entry.Value -is [string] -and $entry.Value -like "*$($paths.LegacyBinary)*") {
            Remove-ItemProperty -LiteralPath $runKey -Name $name
        }
    }
}
if ($legacyRules.Count -gt 0) {
    $legacyRules | Remove-NetFirewallRule
}
if ($null -ne $oldConfig -and $newConfig -ne $oldConfig) {
    [IO.File]::WriteAllText($config, $newConfig, (New-Object Text.UTF8Encoding($false)))
    $previousData = $env:GRAVITY_DATA_DIR
    $env:GRAVITY_DATA_DIR = $paths.Data
    try {
        Invoke-GravityCommand $paths.Binary @('service', 'restart')
        $null = Wait-GravityHealth $paths.Data
    } catch {
        [IO.File]::WriteAllText($config, $oldConfig, (New-Object Text.UTF8Encoding($false)))
        & $paths.Binary service restart 2>$null | Out-Null
        throw
    } finally { $env:GRAVITY_DATA_DIR = $previousData }
}
if (Test-Path -LiteralPath $paths.LegacyBinary) { Remove-Item -LiteralPath $paths.LegacyBinary -Force }
if (Test-Path -LiteralPath $paths.LegacyData) {
    $null = Assert-GravityContainedPath $paths.LegacyData $paths.Profile
    Remove-Item -LiteralPath $paths.LegacyData -Recurse -Force
}
$null = Wait-GravityHealth $paths.Data
Write-Host 'Legacy mgy was uninstalled. Gravity, its token and settings remain active.'
Write-Host "Private rollback archive: $backup"
