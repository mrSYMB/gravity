#Requires -Version 5.1
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Import-Module (Join-Path $root 'scripts\Gravity.Install.psm1') -Force
$count = 0
function Assert-Test([bool]$Condition, [string]$Message) { if (-not $Condition) { throw $Message }; $script:count++ }
function Assert-Rejected([scriptblock]$Operation, [string]$Message) {
    $rejected = $false
    try { & $Operation } catch { $rejected = $true }
    Assert-Test $rejected $Message
}
$scriptFiles = @(Get-ChildItem -LiteralPath $root -Filter '*.ps1' -File) + @(Get-ChildItem -LiteralPath (Join-Path $root 'scripts') -File | Where-Object Extension -in @('.ps1', '.psm1'))
foreach ($file in $scriptFiles) {
    $tokens = $null; $parseErrors = $null
    $null = [Management.Automation.Language.Parser]::ParseFile($file.FullName, [ref]$tokens, [ref]$parseErrors)
    Assert-Test ($parseErrors.Count -eq 0) "PowerShell parse failure: $($file.Name) $parseErrors"
}
$testRoot = Join-Path ([IO.Path]::GetTempPath()) ('Gravity-package-test-' + [guid]::NewGuid().ToString('N'))
$null = New-Item -ItemType Directory -Path $testRoot
try {
    $private = Join-Path $testRoot 'private'
    Protect-GravityDirectory $private -Parent $testRoot
    Assert-Test ((Get-Acl -LiteralPath $private).AreAccessRulesProtected) 'Private backup directory must disable inherited permissions'
    Protect-GravityDirectory $private -Parent $testRoot
    Assert-Test ((Get-Acl -LiteralPath $private).AreAccessRulesProtected) 'A secure existing directory must be accepted without changing audit permissions'
    $legacy = Join-Path $testRoot '.multigravity'
    $data = Join-Path $testRoot '.gravity'
    $config = "COCKPIT_DATA_DIR=$(Join-Path $legacy 'empty-cockpit')`nGRAVITY_ADMIN_TOKEN=fixture-token`n"
    $migrated = ConvertTo-GravityConfiguration $config $legacy $data
    Assert-Test ($migrated.Contains((Join-Path $data 'empty-cockpit')) -and $migrated.Contains('GRAVITY_ADMIN_TOKEN=fixture-token')) 'Migration must change the known path and preserve credentials'
    Assert-Rejected { ConvertTo-GravityConfiguration "UNKNOWN_STORE=$(Join-Path $legacy 'other')" $legacy $data } 'Unknown legacy paths must require review'
    $definition = New-GravityTaskDefinition (Join-Path $testRoot 'with spaces\gravity.exe') $data
    Assert-Test ($definition.Principal.RunLevel.ToString() -eq 'Limited') 'Gateway auto-start must remain least privilege even when the installer is elevated'
    Assert-Test ($definition.Actions[0].Arguments.Contains('-no-discovery') -and $definition.Actions[0].Arguments.Contains('--headless "')) 'Auto-start must be hidden with LAN discovery disabled'
    $trayDefinition = New-GravityTrayTaskDefinition (Join-Path $testRoot 'gravity-tray.exe') $data
    Assert-Test (Test-GravityTrayTaskDefinition $trayDefinition (Join-Path $testRoot 'gravity-tray.exe') $data) 'Tray must use its own limited interactive auto-start task'
    $trayDefinition.Actions[0].Arguments = '--exit'
    Assert-Test (-not (Test-GravityTrayTaskDefinition $trayDefinition (Join-Path $testRoot 'gravity-tray.exe') $data)) 'A tray startup command must not silently execute a control action'
    Assert-Test (Test-GravityTaskDefinition $definition (Join-Path $testRoot 'with spaces\gravity.exe') $data) 'Known safe task definition must pass'
    $definition.Principal = New-ScheduledTaskPrincipal -UserId ([Security.Principal.WindowsIdentity]::GetCurrent().User.Value) -LogonType Interactive -RunLevel Highest
    Assert-Test (-not (Test-GravityTaskDefinition $definition (Join-Path $testRoot 'with spaces\gravity.exe') $data)) 'An elevated task must not be silently retained'
    Assert-Rejected { Assert-GravityContainedPath (Join-Path $testRoot '..\escape') $testRoot } 'Parent path escape must be rejected'
    Assert-Rejected { Assert-GravityContainedPath $testRoot $testRoot } 'Deleting the boundary directory itself must be rejected'
    Assert-Test ((Assert-GravityContainedPath (Join-Path $testRoot 'child') $testRoot) -eq (Join-Path $testRoot 'child')) 'A contained child path should be accepted'
    $inside = Join-Path $testRoot 'inside'; $outside = Join-Path $testRoot 'outside'
    $null = New-Item -ItemType Directory -Path $inside, $outside
    $junction = Join-Path $inside 'redirect'
    $null = New-Item -ItemType Junction -Path $junction -Target $outside
    try {
        Assert-Rejected { Protect-GravityDirectory (Join-Path $junction 'backup') -Parent $inside } 'Nested junctions must be rejected before ACL or backup writes'
        Assert-Test (-not (Test-Path -LiteralPath (Join-Path $outside 'backup'))) 'Rejected junction must not modify its destination'
    } finally { [IO.Directory]::Delete($junction) }
    $desktop = Join-Path $testRoot 'desktop'
    $null = New-Item -ItemType Directory -Path $desktop
    $shortcutPaths = Get-GravityPaths -ProfileRoot $testRoot -DesktopRoot $desktop
    Assert-Test ($shortcutPaths.Shortcut -eq (Join-Path $desktop 'Gravity.lnk')) 'Desktop shortcut path must follow the selected desktop'
    $shortcutCreated = Install-GravityShortcut $shortcutPaths.Shortcut $shortcutPaths.Bin $shortcutPaths.Data $shortcutPaths.TrayBinary
    Assert-Test $shortcutCreated 'Installer must create the Gravity desktop shortcut'
    Assert-Test (Test-GravityShortcut $shortcutPaths.Shortcut $shortcutPaths.Bin $shortcutPaths.Data $shortcutPaths.TrayBinary) 'Created shortcut must target the gateway starter and tray icon'
    Assert-Test (Remove-GravityShortcut $shortcutPaths.Shortcut $shortcutPaths.Bin $shortcutPaths.Data $shortcutPaths.TrayBinary) 'Uninstall must remove the Gravity shortcut'
    Assert-Test (-not (Test-Path -LiteralPath $shortcutPaths.Shortcut)) 'Removed shortcut must no longer exist'
    $files = @()
    foreach ($relative in @('gravity.exe', 'gravity-tray.exe', 'Gravity.apk', 'install.ps1', 'scripts/Install-Local.ps1', 'scripts/Install-Tray.ps1', 'scripts/Gravity.Install.psm1', 'licenses/Gateway-MIT.txt')) {
        $path = Join-Path $testRoot $relative
        $null = New-Item -ItemType Directory -Path (Split-Path -Parent $path) -Force
        [IO.File]::WriteAllText($path, 'inert fixture; never execute')
        $files += @{ path = $relative; bytes = (Get-Item -LiteralPath $path).Length; sha256 = (Get-FileHash -LiteralPath $path).Hash }
    }
    $manifest = @{ schemaVersion = 2; product = 'Gravity'; tag = 'v0.8.15-gravity.2-tray.1'; port = 58900; gatewayVersion = '1.3.0-gravity.3'; androidVersion = '0.8.15-gravity.2'; trayVersion = '1.0.0'; files = $files }
    $manifestPath = Join-Path $testRoot 'release-manifest.json'
    $manifest | ConvertTo-Json -Depth 6 | Set-Content -LiteralPath $manifestPath -Encoding UTF8
    Assert-Test ((Test-GravityBundle $testRoot).product -eq 'Gravity') 'Intact fixture package must pass'
    $extra = Join-Path $testRoot 'unexpected.env'
    [IO.File]::WriteAllText($extra, 'inert fixture')
    Assert-Rejected { Test-GravityBundle $testRoot } 'Unlisted files must not be accepted into a release'
    Remove-Item -LiteralPath $extra
    [IO.File]::AppendAllText((Join-Path $testRoot 'gravity.exe'), 'tamper')
    Assert-Rejected { Test-GravityBundle $testRoot } 'Modified executable must be rejected before execution'
    [IO.File]::WriteAllText((Join-Path $testRoot 'gravity.exe'), 'inert fixture; never execute')
    $manifest.files += $manifest.files[0]
    $manifest | ConvertTo-Json -Depth 6 | Set-Content -LiteralPath $manifestPath -Encoding UTF8
    Assert-Rejected { Test-GravityBundle $testRoot } 'Duplicate manifest path must be rejected'
    $manifest.files = @(@{ path = '../escape'; bytes = 1; sha256 = ('A' * 64) })
    $manifest | ConvertTo-Json -Depth 6 | Set-Content -LiteralPath $manifestPath -Encoding UTF8
    Assert-Rejected { Test-GravityBundle $testRoot } 'Manifest traversal must be rejected'
    Add-Type -AssemblyName System.IO.Compression.FileSystem, System.IO.Compression
    $archive = Join-Path $testRoot 'unsafe.zip'
    $zip = [IO.Compression.ZipFile]::Open($archive, [IO.Compression.ZipArchiveMode]::Create)
    $null = $zip.CreateEntry('../escape.exe'); $zip.Dispose()
    Assert-Rejected { Assert-GravityArchive $archive } 'Archive traversal must be rejected before extraction'
    $duplicateArchive = Join-Path $testRoot 'duplicate.zip'
    $zip = [IO.Compression.ZipFile]::Open($duplicateArchive, [IO.Compression.ZipArchiveMode]::Create)
    $null = $zip.CreateEntry('gravity.exe'); $null = $zip.CreateEntry('GRAVITY.EXE'); $zip.Dispose()
    Assert-Rejected { Assert-GravityArchive $duplicateArchive } 'Case-insensitive archive duplicates must be rejected'
    $latestPath = Join-Path $root 'artifacts\latest.json'
    if (Test-Path -LiteralPath $latestPath) {
        $latest = Get-Content -LiteralPath $latestPath -Raw | ConvertFrom-Json
        $bundle = Join-Path $latest.directory 'bundle'
        $releaseManifest = Test-GravityBundle $bundle
        Assert-Test ($releaseManifest.androidPackage -eq 'ai.opencode.mobilecode.benchmark') 'Upgrade package identity must match'
        Assert-Test ($releaseManifest.androidCertificateSha256 -eq '22eda7129b7d0533bfb793b7cdef16aabd9c34e9e011065fe4f183adc68a3bad') 'Original APK signing identity must be retained'
        # A real verified package can be planned without executing it or modifying the OS.
        & (Join-Path $root 'scripts\Install-Local.ps1') -PackageDirectory $bundle -WhatIf
        Assert-Test $true 'Installer dry run must succeed'
    }
} finally {
    $null = Assert-GravityContainedPath $testRoot ([IO.Path]::GetTempPath())
    Remove-Item -LiteralPath $testRoot -Force -Recurse
}
Write-Output "Installer verification: $count assertions passed; no listeners, tasks or Firewall rules created."
