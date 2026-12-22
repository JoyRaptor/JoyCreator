param([string]$Out)
# DEVICE: note9
# STALL-MIN: 20
# 30 layers (jb-checks, 12-22): a phone page with every tile of 30 layers painted, saved, opened on the canvas and saved again (bench only).
$ErrorActionPreference = "Continue"
$ph = "C:\+Projects\JoyCreator\.claude\worktrees\jb-checks-203373\tools\phone.ps1"
$Apk = "C:\Temp\phone-queue\apk\jbchecks-layers-b346f1234.apk"
$Pkg = "com.fadcam.beta"
New-Item -ItemType Directory -Force $Out | Out-Null
$res = Join-Path $Out "result.txt"
function Add-Result([string]$l) { Add-Content -LiteralPath $res -Value $l }
$inst = & $ph install $Apk 2>&1 | Out-String
if ($inst -notmatch "Success|skipped") { Add-Result "FAIL install: $inst"; exit 0 }
Add-Result "PASS install b346f1234"
function Temp-Now { $b = & $ph adb shell "dumpsys battery | grep temperature" 2>&1 | Out-String; return ($b -replace '[^0-9]', '') }
function Read-Log { return (& $ph adb logcat -d -s JoyBrushPerf 2>&1 | Out-String) }
try {
    & $ph shell-write am start -W -n "$Pkg/com.fadcam.ui.RoomDoorActivity" -e room joybrush | Out-Null; Start-Sleep 5
    & $ph shell-write am force-stop $Pkg | Out-Null; Start-Sleep 2
    & $ph adb logcat -c | Out-Null
    $opts = @("--es","jb_bench","band0","--es","jb_bench_brushes","joybrush.ink","--ei","jb_bench_runs","1","--es","jb_bench_then","wait 3000;manylayers 30;savefile;wait 120000")
    & $ph shell-write am start -n "$Pkg/com.fadcam.joybrush.JoyBrushBenchActivity" @opts | Out-Null
    $lg = ""
    for ($i = 0; $i -lt 120; $i++) { Start-Sleep 5; $lg = Read-Log; if ($lg -match 'paint store tiles differ, |savefile: the .* failed|the open was refused|manylayers: the ink brush is missing') { break } }
    Set-Content -LiteralPath (Join-Path $Out "perf.txt") -Value $lg
    foreach ($l in ($lg -split "`n" | Where-Object { $_ -match 'then: (manylayers|savefile):|JoyBrushPerf: device:|refused|fill step' })) { Add-Result "INFO $($l.Trim())" }
    $fatal = [regex]::Matches((& $ph adb logcat -d -b crash 2>&1 | Out-String), 'FATAL EXCEPTION').Count
    if ($fatal -gt 0) { Add-Result "FAIL a crash" } elseif ($lg -notmatch 'manylayers: done: 30 layers') { Add-Result "FAIL did not build 30 layers" } elseif ($lg -match 'opened on the canvas[^\n]* 0 of \d+ picture tiles differ') { Add-Result "PASS 30 layers saved, opened and the same" } else { Add-Result "FAIL did not finish" }
} finally {
    & $ph shell-write am force-stop $Pkg | Out-Null
    & $ph key KEYCODE_HOME | Out-Null
}
