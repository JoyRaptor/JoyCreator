<#
  queue-room-sweep.ps1 - queue the room sweep on every device: the newest joy-creator debug build, the lobby and every
  room opened, a picture of each, logcat read for crashes, ANRs and shader errors.

  Run it after every landing wave (from any worktree):
    .\tools\queue-room-sweep.ps1 [-Ref joy-creator] [-Copies 3]

  It fetches (or reuses) the cloud debug build of -Ref with tools\cloud-build.ps1 run, so the queue runner itself never
  touches the network, then writes -Copies entries from tools\phone-queue\room-sweep.template.ps1 into the shared
  bucket (pending-any) with tools\phone-queue-add.ps1, which keeps its own copy of the APK. Each free device takes one.
  Results: C:\Temp\phone-queue\results\<NN>-roomsweep-<sha>-<k>\result.txt (PASS / FAIL / LOOK lines + pictures).
#>
param(
    [string] $Ref = "joy-creator",
    [int] $Copies = 3,
    [ValidateSet("any", "note9", "tablet", "fold")] [string] $Device = "any",
    [string] $QueueRoot = "C:\Temp\phone-queue"
)
$ErrorActionPreference = "Stop"
$tools = $PSScriptRoot
$repo = Split-Path -Parent $tools

# 1. The build. cloud-build reuses a build of this commit when one exists.
Push-Location $repo
try {
    & (Join-Path $tools "cloud-build.ps1") run $Ref | Tee-Object -Variable runOut | Out-Host
} finally { Pop-Location }
$apk = Get-ChildItem (Join-Path $repo "build\cloud") -Recurse -Filter "app-default-arm64-v8a-debug.apk" -ErrorAction SilentlyContinue |
    Sort-Object LastWriteTime -Descending | Select-Object -First 1
if (-not $apk -or $apk.Length -lt 1MB) { throw "room sweep: no debug APK was fetched for $Ref (see the cloud-build output above)" }
$sha = (Split-Path -Leaf $apk.DirectoryName) -replace '[^A-Za-z0-9]', ''
if ($sha.Length -gt 9) { $sha = $sha.Substring($sha.Length - 9) }
# One stable copy for all the entries (phone-queue-add leaves a file already in its APK home alone), not one each.
$apkHome = if ($env:JOY_PHONE_QUEUE_APK) { $env:JOY_PHONE_QUEUE_APK } else { "C:\Temp\phone-queue\apk" }
$stable = Join-Path $apkHome "roomsweep-$sha"
New-Item -ItemType Directory -Force $stable | Out-Null
$copy = Join-Path $stable $apk.Name
if (-not (Test-Path -LiteralPath $copy) -or (Get-Item -LiteralPath $copy).Length -ne $apk.Length) { Copy-Item -LiteralPath $apk.FullName -Destination $copy -Force }
$apkHash = (Get-FileHash -LiteralPath $apk.FullName -Algorithm SHA256).Hash.ToLower(); if ((Get-FileHash -LiteralPath $copy -Algorithm SHA256).Hash.ToLower() -ne $apkHash) { Remove-Item -LiteralPath $copy -Force; throw "the stable copy does not match the original (bad disk?)" }; $apkHash | Out-File -LiteralPath "$copy.sha256" -Encoding ascii
$apk = Get-Item -LiteralPath $copy
Write-Host "APK: $($apk.FullName)"

# 2. The entries: next free number across the whole queue (pending*, done, failed, results), one per device.
$used = Get-ChildItem $QueueRoot -Recurse -Depth 1 -ErrorAction SilentlyContinue |
    ForEach-Object { if ($_.Name -match '^(\d+)-') { [int]$Matches[1] } }
$next = 1 + ($used | Measure-Object -Maximum).Maximum
$template = Get-Content -LiteralPath (Join-Path $tools "phone-queue\room-sweep.template.ps1") -Raw
$body = $template.Replace("__PHONE__", (Join-Path $tools "phone.ps1")).Replace("__APK__", $apk.FullName)
$tmp = Join-Path ([IO.Path]::GetTempPath()) "room-sweep-$sha.ps1"
Set-Content -LiteralPath $tmp -Value $body -Encoding UTF8
for ($k = 1; $k -le $Copies; $k++) {
    $name = "{0}-roomsweep-{1}-{2}" -f ($next + $k - 1), $sha, $k
    & (Join-Path $tools "phone-queue-add.ps1") -Script $tmp -Name $name -Apk $apk.FullName -QueueRoot $QueueRoot -Device $Device
    if ($LASTEXITCODE -ne 0) { throw "room sweep: phone-queue-add refused $name" }
}
Remove-Item -LiteralPath $tmp -ErrorAction SilentlyContinue
Write-Host "queued $Copies room sweeps of $Ref ($sha) for device: $Device"
