#Requires -Version 5.1
[CmdletBinding(SupportsShouldProcess, ConfirmImpact = 'Medium')]
param([switch]$PurgeData)
$ErrorActionPreference = 'Stop'
Import-Module (Join-Path $PSScriptRoot 'Gravity.Install.psm1') -Force
$paths = Get-GravityPaths
$null = Assert-GravityContainedPath $paths.Data $paths.Profile
$null = Assert-GravityContainedPath $paths.Binary $paths.Profile
$rule = Get-NetFirewallRule -Name GravityGatewayTailscale -ErrorAction SilentlyContinue
if ($rule -and -not (Test-GravityAdministrator)) { throw 'Use Administrator PowerShell to uninstall Gravity and its Firewall rule.' }
if ($rule -and ($rule | Get-NetFirewallApplicationFilter).Program -ne $paths.Binary) { throw 'Unexpected program in the Gravity Firewall rule.' }
if (-not $PSCmdlet.ShouldProcess($paths.Binary, 'Remove Gravity auto-start, executable and its Firewall rule')) { return }
$trayTask = Get-ScheduledTask -TaskName GravityTray -ErrorAction SilentlyContinue
if ($trayTask -and -not (Test-GravityTrayTaskDefinition $trayTask $paths.TrayBinary $paths.Data)) { throw 'Unexpected GravityTray task.' }
$null = Assert-GravityContainedPath $paths.TrayBinary $paths.Profile
if (Test-Path -LiteralPath $paths.TrayBinary) { Stop-GravityTray $paths.TrayBinary }
if ($trayTask) { Unregister-ScheduledTask -TaskName GravityTray -Confirm:$false }
if (Test-Path -LiteralPath $paths.TrayBinary) { Remove-Item -LiteralPath $paths.TrayBinary -Force }
Remove-GravityShortcut $paths.Shortcut $paths.Bin $paths.Data $paths.TrayBinary | Out-Null
if (Test-Path -LiteralPath $paths.Binary) {
    Invoke-GravityCommand $paths.Binary @('service', 'stop')
    Wait-GravityStopped $paths.Binary
    Invoke-GravityCommand $paths.Binary @('service', 'uninstall')
    Remove-Item -LiteralPath $paths.Binary -Force
}
if ($rule) { Remove-NetFirewallRule -Name GravityGatewayTailscale }
if ($PurgeData -and (Test-Path -LiteralPath $paths.Data)) {
    if (Get-ChildItem -LiteralPath $paths.Data -Force -Recurse | Where-Object { $_.Attributes -band [IO.FileAttributes]::ReparsePoint }) { throw 'Data contains a reparse point; no recursive deletion performed.' }
    $null = Assert-GravityContainedPath $paths.Data $paths.Profile
    Remove-Item -LiteralPath $paths.Data -Recurse -Force
}
Write-Host 'Gravity uninstalled. Data is retained unless -PurgeData was explicitly supplied.'
