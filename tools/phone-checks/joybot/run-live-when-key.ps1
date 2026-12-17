# Joybot live-model checks, the moment an OpenRouter key exists (POINTS BOT1-b). The key is NEVER written to a file:
# set it in this PowerShell window only, then run this script from the repo root:
#     $env:OPENROUTER_API_KEY = "<paste>"      # this window only; closing it forgets the key
#     .\tools\phone-checks\joybot\run-live-when-key.ps1 [-Models "openrouter/free"] [-Repeat 1] [-Phone]
# 1. BOT3-a: the PC benchmark (the real JoybotAgent and tools against the task corpus) on free models only, results in
#    build\joybot-live\bench-<time>.md. The bench refuses paid models unless -AllowPaid (owner's OK needed).
# 2. -Phone: queues the Note 9 live entry (live_checks.template.ps1: marker + undo by words, a project question,
#    before/after card, request sizes). That one uses the AI connected INSIDE the app on the phone, not this window's
#    key: connect it in Joybot's settings on the phone first (the owner's step), or it reports SKIP.
param([string]$Models = "openrouter/free", [int]$Repeat = 1, [switch]$Phone, [switch]$AllowPaid, [string]$Apk = "")
$ErrorActionPreference = "Stop"
$root = Resolve-Path (Join-Path $PSScriptRoot "..\..\..")
if (-not $env:OPENROUTER_API_KEY) {
    Write-Output "No key in this window. Set it here only (never in a file):  `$env:OPENROUTER_API_KEY = '<paste>'  then run this again."
    exit 2
}
$out = Join-Path $root "build\joybot-live"; New-Item -ItemType Directory -Force $out | Out-Null
$stamp = Get-Date -Format "yyyyMMdd-HHmm"
$md = Join-Path $out "bench-$stamp.md"
$args2 = @("tools/jvm-harness/run-joybot-bench.sh", "--live", "--models", $Models, "--repeat", "$Repeat", "--out", ($md -replace '\\', '/'))
if ($AllowPaid) { $args2 += "--allow-paid" }
Push-Location $root
try {
    Write-Output "BOT3-a: live bench on $Models (key from this window's environment, never printed)"
    & bash @args2 2>&1 | Tee-Object -FilePath (Join-Path $out "bench-$stamp.log")
    Write-Output "results: $md"
    if ($Phone) {
        if (-not $Apk) { $Apk = (Get-ChildItem C:\Temp\phone-queue\apk -Recurse -Filter app-default-arm64-v8a-debug.apk | Sort-Object LastWriteTime -Descending | Select-Object -First 1).FullName }
        $sha = (git rev-parse --short HEAD).Trim()
        $tmp = Join-Path $env:TEMP "joybot-live-$stamp"
        python -B tools\phone-checks\joybot\make_entries.py $Apk $sha $tmp 3 | Out-Null
        & .\tools\phone-queue-add.ps1 -Script (Join-Path $tmp "live-checks.ps1") -Name "1190-joybot-live-$stamp-note9" -Device note9
    }
} finally { Pop-Location }
