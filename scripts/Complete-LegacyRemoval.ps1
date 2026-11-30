#Requires -Version 5.1
[CmdletBinding()]
param([Parameter(Mandatory)][string]$ProfileRoot)
$ErrorActionPreference = 'Stop'
Import-Module (Join-Path $PSScriptRoot 'Gravity.Install.psm1') -Force
if (-not (Test-GravityAdministrator)) { throw 'This final cleanup step requires Administrator PowerShell.' }
$paths = Get-GravityPaths -ProfileRoot $ProfileRoot
$directory = Join-Path $paths.Data 'migration-backup'
$null = Assert-GravityContainedPath $directory $paths.Profile
$resultPath = Join-Path $directory 'legacy-removal-result.json'
try {
    & (Join-Path $PSScriptRoot 'Remove-LegacyMgy.ps1') -ProfileRoot $paths.Profile
    $result = @{ completed = $true; checkedAt = [DateTime]::UtcNow.ToString('o') }
    $exitCode = 0
} catch {
    $result = @{ completed = $false; checkedAt = [DateTime]::UtcNow.ToString('o'); error = $_.Exception.Message }
    $exitCode = 1
}
[IO.File]::WriteAllText($resultPath, ($result | ConvertTo-Json), (New-Object Text.UTF8Encoding($false)))
exit $exitCode
