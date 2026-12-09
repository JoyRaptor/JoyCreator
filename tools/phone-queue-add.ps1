<#
  phone-queue-add.ps1 - put a check into the overnight phone queue, and refuse loudly if it cannot run.

  The queue runner burns a slot (up to 30 minutes of the shared phone) on every entry. An entry whose APK was never
  downloaded (build\cloud\ empty, a wrong path) used to fail only after it had its turn. This checks first.

  Usage:
    .\tools\phone-queue-add.ps1 -Script <your entry .ps1> -Name <NN-worker-what> [-Queue note9|tablet|fold] [-Apk <file> ...]

  It fails (exit 1, a plain message, nothing queued) when:
    - the script does not start with  param([string]$Out)
    - an -Apk file is missing or under 1 MB (a half-finished download)
    - the script mentions an absolute .apk / .aab path (C:\... or D:\...) that does not exist right now
    - the script names a tools\phone.ps1 that does not exist
    - the queue folder has an entry of that name already
  Then it copies the script into the queue folder (pending, pending-tablet or pending-fold).
#>
param(
    [Parameter(Mandatory)][string] $Script,
    [Parameter(Mandatory)][string] $Name,
    [ValidateSet("note9", "tablet", "fold")][string] $Queue = "note9",
    [string[]] $Apk = @(),
    [string] $QueueRoot = "C:\Temp\phone-queue"
)
$ErrorActionPreference = "Stop"
$problems = New-Object System.Collections.Generic.List[string]

if (-not (Test-Path -LiteralPath $Script)) { throw "queue refused: script not found: $Script" }
$text = Get-Content -LiteralPath $Script -Raw
$first = ($text -split "`r?`n" | Where-Object { $_.Trim() -ne "" -and $_.Trim() -notlike "#*" } | Select-Object -First 1)
if ($first -notmatch '^\s*param\(\s*\[string\]\s*\$Out\s*\)') { $problems.Add("first statement must be  param([string]`$Out)") }

foreach ($a in $Apk) {
    if (-not (Test-Path -LiteralPath $a)) { $problems.Add("APK missing: $a (download it first: tools\cloud-build.ps1 fetch <run>)") }
    elseif ((Get-Item -LiteralPath $a).Length -lt 1MB) { $problems.Add("APK under 1 MB, a half download: $a") }
}
# Absolute paths the script itself uses.
foreach ($m in [regex]::Matches($text, '[A-Za-z]:\\[^"''\r\n<>|*?]+?\.(?:apk|aab)', 'IgnoreCase')) {
    if ($m.Value -notmatch '[\$%]' -and -not (Test-Path -LiteralPath $m.Value)) { $problems.Add("the script uses an APK that does not exist: $($m.Value)") }
}
foreach ($m in [regex]::Matches($text, '[A-Za-z]:\\[^"''\r\n<>|*?]+?\\tools\\phone\.ps1', 'IgnoreCase')) {
    if ($m.Value -notmatch '[\$%]' -and -not (Test-Path -LiteralPath $m.Value)) { $problems.Add("the script uses a phone.ps1 that does not exist: $($m.Value)") }
}

$dir = Join-Path $QueueRoot @{ note9 = "pending"; tablet = "pending-tablet"; fold = "pending-fold" }[$Queue]
if (-not (Test-Path -LiteralPath $dir)) { $problems.Add("queue folder not found: $dir") }
$target = Join-Path $dir ($Name -replace '\.ps1$', '')
$target += ".ps1"
if (Test-Path -LiteralPath $target) { $problems.Add("an entry with that name is already queued: $target") }

if ($problems.Count -gt 0) {
    Write-Host "QUEUE REFUSED, nothing was queued:" -ForegroundColor Red
    $problems | ForEach-Object { Write-Host "  - $_" -ForegroundColor Red }
    exit 1
}
Copy-Item -LiteralPath $Script -Destination $target
Write-Host "queued: $target"
