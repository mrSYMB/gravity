#Requires -Version 5.1
[CmdletBinding()]
param()
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$source = Join-Path $root 'desktop\Gravity.Tray'
$compiler = Join-Path $env:SystemRoot 'Microsoft.NET\Framework64\v4.0.30319\csc.exe'
if (-not (Test-Path -LiteralPath $compiler)) { throw '.NET Framework 4.8 C# compiler is required on the build machine.' }
& python (Join-Path $source 'build_icon.py')
if ($LASTEXITCODE -ne 0) { throw 'Icon packaging failed.' }
$icon = Join-Path $source 'Assets\Gravity.ico'
$files = @('TrayController.cs', 'GatewayControl.cs', 'PairingForm.cs', 'Program.cs') | ForEach-Object { Join-Path $source $_ }
$common = @('/nologo', '/langversion:5', '/platform:x64', '/optimize+', '/codepage:65001', '/warn:4',
    '/r:System.Windows.Forms.dll', '/r:System.Drawing.dll', '/r:System.Net.Http.dll', '/r:System.Runtime.Serialization.dll', '/r:System.Core.dll',
    ('/resource:' + $icon + ',Gravity.ico'))
$output = Join-Path $root 'assets\gravity-tray.exe'
& $compiler @common '/target:winexe' ('/win32icon:' + $icon) ('/win32manifest:' + (Join-Path $source 'app.manifest')) ('/out:' + $output) @files
if ($LASTEXITCODE -ne 0) { throw 'Tray build failed.' }
$testOutput = Join-Path $root 'artifacts\Gravity.Tray.Tests.exe'
& $compiler @common '/target:exe' '/main:Gravity.Tray.TrayTests' ('/out:' + $testOutput) @files (Join-Path $source 'TrayTests.cs')
if ($LASTEXITCODE -ne 0) { throw 'Tray test build failed.' }
& $testOutput
if ($LASTEXITCODE -ne 0) { throw 'Tray tests failed.' }
Write-Output $output
