#Requires -Version 5.1
[CmdletBinding(SupportsShouldProcess)]
param([Parameter(Mandatory)][string]$PackageDirectory)
$ErrorActionPreference = 'Stop'
Import-Module (Join-Path $PSScriptRoot 'Gravity.Install.psm1') -Force
$manifest = Test-GravityBundle $PackageDirectory
if ($manifest.schemaVersion -ne 2) { throw 'Use the installer bundled with this release; this version requires the tray component.' }
$paths = Get-GravityPaths
$null = Assert-GravityContainedPath $paths.Data $paths.Profile
$null = Assert-GravityContainedPath $paths.Binary $paths.Profile
if (-not $PSCmdlet.ShouldProcess($paths.Binary, "Install Gravity $($manifest.gatewayVersion), verify Tailscale Firewall and configure silent logon startup")) { return }
$mesh = Get-GravityTailscale
# Check this before executing any binary that could create a listener.
if (-not (Test-GravityFirewall $paths.Binary $mesh) -and -not (Test-GravityAdministrator)) {
    throw 'Run the first installation in Administrator PowerShell to configure the Tailscale-only Firewall rule. No gateway was started.'
}
$task = Get-ScheduledTask -TaskName GravityGateway -ErrorAction SilentlyContinue
if ($task -and -not (Test-GravityTaskDefinition $task $paths.Binary $paths.Data)) { throw 'GravityGateway has unexpected actions, identity, privileges or startup settings. Review it before installation.' }
if ((Get-Process -Name mgy -ErrorAction SilentlyContinue)) { throw 'Stop the legacy mgy service before installing Gravity. Use scripts/Remove-LegacyMgy.ps1 after preserving its token.' }
Protect-GravityDirectory $paths.Data -Parent $paths.Profile
$backup = Join-Path $paths.Data ('install-backups\' + [DateTime]::UtcNow.ToString('yyyyMMdd-HHmmss-fff'))
$oldExists = Test-Path -LiteralPath $paths.Binary
$oldTask = if ($task) { Export-ScheduledTask -TaskName GravityGateway } else { $null }
$oldEnvironment = $env:GRAVITY_DATA_DIR
$env:GRAVITY_DATA_DIR = $paths.Data
$changed = $false
$configuredTask = $false
$oldWasRunning = $task -and $task.State.ToString() -eq 'Running'
$stoppedOldTask = $false
$staged = $null
$createdFirewall = $false
try {
    $null = New-Item -ItemType Directory -Path $paths.Bin -Force
    $source = Join-Path $PackageDirectory 'gravity.exe'
    $sameBinary = $oldExists -and ((Get-GravityFileHash $paths.Binary) -eq (Get-GravityFileHash $source))
    if (-not $sameBinary -or -not $task) {
        Protect-GravityDirectory $backup -Parent $paths.Data
        if ($oldTask) { [IO.File]::WriteAllText((Join-Path $backup 'GravityGateway.xml'), $oldTask) }
        if ($oldExists -and -not $sameBinary) { Copy-Item -LiteralPath $paths.Binary -Destination (Join-Path $backup 'gravity.exe') }
    }
    if (-not $sameBinary) {
        if ($oldExists -and $task) { $stoppedOldTask = $oldWasRunning; Invoke-GravityCommand $paths.Binary @('service', 'stop'); Wait-GravityStopped $paths.Binary }
        $staged = Join-Path $paths.Bin ('gravity-' + [guid]::NewGuid().ToString('N') + '.pending')
        Copy-Item -LiteralPath $source -Destination $staged
        $changed = $true
        Move-Item -LiteralPath $staged -Destination $paths.Binary -Force
    }
    if (-not (Test-Path -LiteralPath (Join-Path $paths.Data '.env'))) {
        [IO.File]::WriteAllText((Join-Path $paths.Data '.env'), "GRAVITY_DATA_DIR=$($paths.Data)`nGRAVITY_PORT=58900`nGRAVITY_NO_UPDATE_CHECK=1`nGRAVITY_DISABLE_DISCOVERY=1`nGRAVITY_TRUST_LAN=0`nGRAVITY_DISABLE_QUERY_TOKEN=1`n", (New-Object Text.UTF8Encoding($false)))
    }
    $createdFirewall = Initialize-GravityFirewall $paths.Binary $mesh
    # Existing correct tasks are preserved on same-version reinstall.
    if ($changed -or -not $task) {
        $configuredTask = $true
        # Firewall configuration may require elevation; the gateway itself never does.
        $definition = New-GravityTaskDefinition $paths.Binary $paths.Data
        $null = Register-ScheduledTask -TaskName GravityGateway -InputObject $definition -Force
    }
    Invoke-GravityCommand $paths.Binary @('service', 'start')
    $health = Wait-GravityHealth $paths.Data
    $downloadDirectory = Assert-GravityContainedPath (Join-Path $paths.Data 'downloads') $paths.Data
    $downloadApk = Assert-GravityContainedPath (Join-Path $downloadDirectory 'Gravity.apk') $paths.Data
    $null = New-Item -ItemType Directory -Path $downloadDirectory -Force
    Copy-Item -LiteralPath (Join-Path $PackageDirectory 'Gravity.apk') -Destination $downloadApk -Force
    $currentPath = [string][Environment]::GetEnvironmentVariable('Path', 'User')
    if (@($currentPath -split ';') -notcontains $paths.Bin) { [Environment]::SetEnvironmentVariable('Path', ($currentPath.TrimEnd(';') + ';' + $paths.Bin).TrimStart(';'), 'User') }
    if (@($env:PATH -split ';') -notcontains $paths.Bin) { $env:PATH += ';' + $paths.Bin }
    & (Join-Path $PSScriptRoot 'Install-Tray.ps1') -PackageDirectory $PackageDirectory
    Write-Host "Gravity $($manifest.gatewayVersion) installed. Auto-start: GravityGateway. Status: $($health.status)."
    Write-Host "Android APK: $(Join-Path $paths.Data 'downloads\Gravity.apk')"
    Write-Host 'Existing tokens and settings were preserved. Run gravity service status to inspect the gateway.'
} catch {
    $failure = $_
    if ($changed -or $configuredTask -or $stoppedOldTask) {
        try {
            if (Test-Path -LiteralPath $paths.Binary) { & $paths.Binary service stop 2>$null | Out-Null }
            Wait-GravityStopped $paths.Binary
            if ($changed -and $oldExists) { Copy-Item -LiteralPath (Join-Path $backup 'gravity.exe') -Destination $paths.Binary -Force }
            if ($changed -and -not $oldExists) { Remove-Item -LiteralPath $paths.Binary -Force }
            if ($oldTask) {
                if ($configuredTask) { $null = Register-ScheduledTask -TaskName GravityGateway -Xml $oldTask -Force }
                if ($oldWasRunning) { Start-ScheduledTask -TaskName GravityGateway }
            }
            elseif (Get-ScheduledTask -TaskName GravityGateway -ErrorAction SilentlyContinue) { Unregister-ScheduledTask -TaskName GravityGateway -Confirm:$false }
        } catch { Write-Warning 'Automatic rollback was incomplete. The protected installation backup contains the previous binary/task.' }
    }
    if ($createdFirewall) { Remove-NetFirewallRule -Name GravityGatewayTailscale }
    throw $failure
} finally {
    if ($staged -and (Test-Path -LiteralPath $staged)) { $null = Assert-GravityContainedPath $staged $paths.Bin; Remove-Item -LiteralPath $staged -Force }
    $env:GRAVITY_DATA_DIR = $oldEnvironment
}
