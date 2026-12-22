param([string]$Out)
# DEVICE: note9
# STALL-MIN: 20
# 40 painted layers (jb-checks, 12-22): the airbrush through every tile of 40 layers, then the save made when leaving, then the whole-drawing
# save that Save a copy and Open use (bench only). The first 30-layer run used ink, which saves no pixels.
$ErrorActionPreference = "Continue"
$ph = "C:\+Projects\JoyCreator\.claude\worktrees\jb-checks-203373\tools\phone.ps1"
$Apk = "C:\Temp\phone-queue\apk\jbchecks-layers-86a6da237.apk"
$Pkg = "com.fadcam.beta"
New-Item -ItemType Directory -Force $Out | Out-Null
$res = Join-Path $Out "result.txt"
function Add-Result([string]$l) { Add-Content -LiteralPath $res -Value $l }
$inst = & $ph install $Apk 2>&1 | Out-String
if ($inst -notmatch "Success|skipped") { Add-Result "FAIL install: $inst"; exit 0 }
Add-Result "PASS install 86a6da237"
function Temp-Now { $b = & $ph adb shell "dumpsys battery | grep temperature" 2>&1 | Out-String; return ($b -replace '[^0-9]', '') }
function Read-Log { return (& $ph adb logcat -d -s JoyBrushPerf 2>&1 | Out-String) }
try {
    & $ph shell-write am start -W -n "$Pkg/com.fadcam.ui.RoomDoorActivity" -e room joybrush | Out-Null; Start-Sleep 5
    & $ph shell-write am force-stop $Pkg | Out-Null; Start-Sleep 2
    & $ph adb logcat -c | Out-Null
    $opts = @("--es","jb_bench","band0","--es","jb_bench_brushes","joybrush.ink","--ei","jb_bench_runs","1","--es","jb_bench_then","wait 3000;manylayers 40 joybrush.softair;saveleave;wait 90000;savefile;wait 120000")
    & $ph shell-write am start -n "$Pkg/com.fadcam.joybrush.JoyBrushBenchActivity" @opts | Out-Null
    $lg = ""
    $died = ""
    for ($i = 0; $i -lt 120; $i++) {
        Start-Sleep 5; $lg = Read-Log
        if ($lg -match 'paint store tiles differ, |savefile: the .* failed|the open was refused|manylayers: no brush |snapshot failed|there is not enough memory') { break }
        $alive = (& $ph adb shell "pidof $Pkg" 2>&1 | Out-String).Trim()
        if (-not $alive) { $died = "the app's process was gone after $($i * 5) s"; break }
    }
    if ($died) { Add-Result "INFO $died" } else { Add-Result "INFO process still running: $((& $ph adb shell "pidof $Pkg" 2>&1 | Out-String).Trim())" }
    # The first run stopped logging at the leave save with no crash: ask Android why (low memory, a hang, a kill).
    $why = "lowmemorykiller|lmkd|ANR in|am_anr|am_kill|am_proc_died|am_crash|has died|OutOfMemory|Fatal signal|JoyBrushSave"
    $all = (& $ph adb logcat -d -b main -b system -b events 2>&1 | Out-String) -split "`n" | Where-Object { $_ -match $why -and $_ -match "fadcam|JoyBrush|lowmemorykiller|lmkd" }
    Set-Content -LiteralPath (Join-Path $Out "why.txt") -Value $all
    foreach ($l in ($all | Select-Object -Last 15)) { Add-Result "INFO why $($l.Trim())" }
    Set-Content -LiteralPath (Join-Path $Out "perf.txt") -Value $lg
    foreach ($l in ($lg -split "`n" | Where-Object { $_ -match 'then: (manylayers|savefile|saveleave):|JoyBrushPerf: device:|refused|fill step' })) { Add-Result "INFO $($l.Trim())" }
    $fatal = [regex]::Matches((& $ph adb logcat -d -b crash 2>&1 | Out-String), 'FATAL EXCEPTION').Count
    if ($fatal -gt 0) { Add-Result "FAIL a crash" } elseif ($lg -notmatch 'manylayers: done: \d+ layers') { Add-Result "FAIL did not build the layers" }
    else {
        if ($lg -match 'saveleave: first[^\n]*opened again: [1-9]\d* picture tiles') { Add-Result "PASS leave save written and opened" } else { Add-Result "FAIL leave save" }
        if ($lg -match 'opened on the canvas[^\n]* 0 of [1-9]\d* picture tiles differ') { Add-Result "PASS whole save opened and the same" } else { Add-Result "FAIL whole save" }
    }
} finally {
    & $ph shell-write am force-stop $Pkg | Out-Null
    & $ph key KEYCODE_HOME | Out-Null
}
