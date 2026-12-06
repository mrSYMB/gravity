#Requires -Version 5.1
[CmdletBinding()]
param([switch]$Force)
$ErrorActionPreference = 'Stop'
Import-Module (Join-Path $PSScriptRoot 'Gravity.Install.psm1') -Force
$root = Split-Path -Parent $PSScriptRoot
$release = Get-Content -LiteralPath (Join-Path $root 'release.json') -Raw | ConvertFrom-Json
if ($release.tag -notmatch '^[A-Za-z0-9_.-]+$') { throw 'Invalid release tag.' }
$artifacts = Join-Path $root 'artifacts'
$output = Assert-GravityContainedPath (Join-Path $artifacts $release.tag) $artifacts
if (Test-Path -LiteralPath $output) {
    if (-not $Force) { throw 'This local release already exists. Use -Force to rebuild only this generated release directory.' }
    $previous = Get-Content -LiteralPath (Join-Path $output 'bundle\release-manifest.json') -Raw | ConvertFrom-Json
    if ($previous.product -ne 'Gravity' -or $previous.tag -ne $release.tag) { throw 'Refusing to replace an unrecognized directory.' }
    if (Get-ChildItem -LiteralPath $output -Force -Recurse | Where-Object { $_.Attributes -band [IO.FileAttributes]::ReparsePoint }) { throw 'Generated directory contains a reparse point.' }
    $null = Assert-GravityContainedPath $output $artifacts
    Remove-Item -LiteralPath $output -Recurse -Force
}
foreach ($asset in @('gravity.exe', 'Gravity.apk', 'gravity-tray.exe')) {
    $path = Join-Path (Join-Path $root 'assets') $asset
    $expected = switch ($asset) { 'gravity.exe' { $release.gateway.sha256 }; 'gravity-tray.exe' { $release.tray.sha256 }; default { $release.android.sha256 } }
    if ((Get-GravityFileHash $path) -ne $expected) { throw "Unverified input artifact: $asset" }
}
$bundle = Join-Path $output 'bundle'
$null = New-Item -ItemType Directory -Path (Join-Path $bundle 'scripts') -Force
$null = New-Item -ItemType Directory -Path (Join-Path $bundle 'licenses') -Force
foreach ($asset in @('gravity.exe', 'Gravity.apk', 'gravity-tray.exe')) { Copy-Item -LiteralPath (Join-Path (Join-Path $root 'assets') $asset) -Destination $bundle }
Copy-Item -LiteralPath (Join-Path $root 'install.ps1') -Destination $bundle
foreach ($script in @('Gravity.Install.psm1', 'Install-Local.ps1', 'Install-Tray.ps1', 'Remove-LegacyMgy.ps1', 'Complete-LegacyRemoval.ps1', 'Uninstall-Gravity.ps1')) {
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot $script) -Destination (Join-Path $bundle 'scripts')
}
foreach ($license in @('Gateway-MIT.txt', 'Android-MIT.txt', 'Inter-OFL.txt', 'OpenMono-OFL.txt')) {
    Copy-Item -LiteralPath (Join-Path (Join-Path $root 'licenses') $license) -Destination (Join-Path $bundle 'licenses')
}
Copy-Item -LiteralPath (Join-Path $root 'docs\OFFLINE-INSTALL.md') -Destination (Join-Path $bundle 'README.md')
Copy-Item -LiteralPath (Join-Path $root 'NOTICE.md') -Destination $bundle
$files = @(Get-ChildItem -LiteralPath $bundle -File -Recurse | Sort-Object FullName | ForEach-Object {
    [ordered]@{ path = $_.FullName.Substring($bundle.Length + 1).Replace('\', '/'); bytes = $_.Length; sha256 = (Get-GravityFileHash $_.FullName) }
})
$manifest = [ordered]@{
    schemaVersion = 2; product = 'Gravity'; tag = $release.tag; port = 58900
    trayVersion = $release.tray.version
    gatewayVersion = $release.gateway.version; androidVersion = $release.android.version
    androidPackage = $release.android.package; androidVersionCode = $release.android.versionCode
    androidCertificateSha256 = $release.android.certificateSha256
    publicationStatus = 'private personal build; Android code MIT; Antigravity artwork/trademark review pending'
    files = $files
}
$utf8 = New-Object Text.UTF8Encoding($false)
[IO.File]::WriteAllText((Join-Path $bundle 'release-manifest.json'), ($manifest | ConvertTo-Json -Depth 7) + "`n", $utf8)
$null = Test-GravityBundle $bundle
Add-Type -AssemblyName System.IO.Compression.FileSystem, System.IO.Compression
$zipName = 'Gravity-Setup-windows-x64.zip'
$archive = Join-Path $output $zipName
[IO.Compression.ZipFile]::CreateFromDirectory($bundle, $archive, [IO.Compression.CompressionLevel]::Optimal, $false)
# .NET Framework writes directory separators as '\' on Windows; the bundle contract and its
# installer require portable '/' entry names.
$normalized = $archive + '.normalized'
$source = [IO.Compression.ZipFile]::OpenRead($archive)
try {
    $target = [IO.Compression.ZipFile]::Open($normalized, [IO.Compression.ZipArchiveMode]::Create)
    try {
        foreach ($entry in $source.Entries) {
            $copy = $target.CreateEntry($entry.FullName.Replace('\', '/'), [IO.Compression.CompressionLevel]::Optimal)
            $copy.LastWriteTime = $entry.LastWriteTime
            $entryIn = $entry.Open()
            $entryOut = $copy.Open()
            try { $entryIn.CopyTo($entryOut) } finally { $entryOut.Dispose(); $entryIn.Dispose() }
        }
    } finally { $target.Dispose() }
} finally { $source.Dispose() }
Remove-Item -LiteralPath $archive -Force
Move-Item -LiteralPath $normalized -Destination $archive
Assert-GravityArchive $archive
$zipHash = (Get-GravityFileHash $archive)
[IO.File]::WriteAllText(($archive + '.sha256'), "$zipHash  $zipName`n", $utf8)
Copy-Item -LiteralPath (Join-Path $bundle 'Gravity.apk') -Destination $output
Copy-Item -LiteralPath (Join-Path $bundle 'release-manifest.json') -Destination $output
$checksums = @("$zipHash  $zipName", "$($release.android.sha256)  Gravity.apk") -join "`n"
[IO.File]::WriteAllText((Join-Path $output 'SHA256SUMS'), $checksums + "`n", $utf8)
[IO.File]::WriteAllText((Join-Path $artifacts 'latest.json'), (@{ tag = $release.tag; directory = $output; zipSha256 = $zipHash } | ConvertTo-Json) + "`n", $utf8)
Write-Output $output
