#Requires -Version 5.1
[CmdletBinding(SupportsShouldProcess)]
param(
    [string]$PackageDirectory,
    [ValidatePattern('^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$')][string]$Repository,
    [ValidatePattern('^[A-Za-z0-9_.-]+$')][string]$Tag
)
$ErrorActionPreference = 'Stop'
if (-not $PackageDirectory -and (Test-Path -LiteralPath (Join-Path $PSScriptRoot 'release-manifest.json'))) { $PackageDirectory = $PSScriptRoot }
if ($PackageDirectory) {
    $localInstaller = Join-Path $PSScriptRoot 'scripts\Install-Local.ps1'
    & $localInstaller -PackageDirectory $PackageDirectory -WhatIf:$WhatIfPreference
    return
}
if (-not $Repository) { throw 'Use -PackageDirectory for the offline bundle, or -Repository OWNER/gravity after the private GitHub release is created.' }
if (-not (Get-Command gh -ErrorAction SilentlyContinue)) { throw 'Install the official GitHub CLI, then run gh auth login for access to the private repository.' }
if ($WhatIfPreference) { Write-Host "Would download the authenticated Gravity release from $Repository and install its verified bundle."; return }
& gh auth status --hostname github.com *> $null
if ($LASTEXITCODE -ne 0) { throw 'Run gh auth login first. Never put a GitHub token into the install command.' }
if (-not $Tag) {
    $Tag = (& gh release view --repo $Repository --json tagName --jq .tagName) -join ''
    if ($LASTEXITCODE -ne 0 -or $Tag -notmatch '^[A-Za-z0-9_.-]+$') { throw 'Could not resolve the private Gravity release.' }
}
$stage = Join-Path ([IO.Path]::GetTempPath()) ('Gravity-install-' + [guid]::NewGuid().ToString('N'))
$null = New-Item -ItemType Directory -Path $stage
Import-Module (Join-Path $PSScriptRoot 'scripts\Gravity.Install.psm1') -Force
try {
    $name = 'Gravity-Setup-windows-x64.zip'
    & gh release download $Tag --repo $Repository --pattern $name --pattern "$name.sha256" --dir $stage
    if ($LASTEXITCODE -ne 0) { throw 'Private release download failed.' }
    $expected = (Get-Content -LiteralPath (Join-Path $stage "$name.sha256") -Raw).Trim()
    if ($expected -notmatch '^([A-Fa-f0-9]{64})\s+\*?Gravity-Setup-windows-x64\.zip$') { throw 'Invalid archive checksum file.' }
    $expectedHash = $Matches[1]
    $archive = Join-Path $stage $name
    if ((Get-GravityFileHash $archive) -ne $expectedHash) { throw 'Downloaded archive checksum mismatch.' }
    Assert-GravityArchive $archive
    $extracted = Join-Path $stage 'bundle'
    Expand-Archive -LiteralPath $archive -DestinationPath $extracted
    $null = Test-GravityBundle $extracted
    & (Join-Path $extracted 'scripts\Install-Local.ps1') -PackageDirectory $extracted
} finally {
    # Fixed, created-by-this-invocation directory only; verify containment before deletion.
    $null = Assert-GravityContainedPath $stage ([IO.Path]::GetTempPath())
    Remove-Item -LiteralPath $stage -Recurse -Force
}
