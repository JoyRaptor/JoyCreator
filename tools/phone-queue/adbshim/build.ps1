# Builds the adb focus-guard shim into <QueueRoot>\shim-local\Android\Sdk\platform-tools\adb.exe (and <QueueRoot>\shim-path\adb.exe).
# The queue runner points LOCALAPPDATA and PATH at these for every entry it starts. Needs only the .NET Framework csc.exe.
param([string] $QueueRoot = "C:\Temp\phone-queue")
$ErrorActionPreference = "Stop"
$csc = Join-Path $env:WINDIR "Microsoft.NET\Framework64\v4.0.30319\csc.exe"
if (-not (Test-Path $csc)) { throw "csc.exe not found: $csc" }
$src = Join-Path $PSScriptRoot "AdbShim.cs"
$dirs = @((Join-Path $QueueRoot "shim-local\Android\Sdk\platform-tools"), (Join-Path $QueueRoot "shim-path"))
foreach ($d in $dirs) { New-Item -ItemType Directory -Force $d | Out-Null }
$outExe = Join-Path $dirs[0] "adb.exe"; & $csc /nologo /target:exe "/out:$outExe" $src
if ($LASTEXITCODE -ne 0) { throw "csc failed" }
Copy-Item (Join-Path $dirs[0] "adb.exe") (Join-Path $dirs[1] "adb.exe") -Force
Write-Host "built $($dirs[0])\adb.exe"
