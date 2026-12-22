param([string]$Out)
# DEVICE: note9
# STALL-MIN: 20
# 40 painted layers with editable lines (jb-checks, 12-22): the airbrush through every tile of 40 layers with one ink line, then
# with an ink line on every layer; each saved as on leaving, saved whole (Save a copy, Open) and opened, and read for export.
$ErrorActionPreference = "Continue"
$ph = "C:\+Projects\JoyCreator\.claude\worktrees\jb-checks-203373\tools\phone.ps1"
$Apk = "C:\Temp\phone-queue\apk\jbchecks-lines-d4b61b835.apk"
$Pkg = "com.fadcam.beta"
New-Item -ItemType Directory -Force $Out | Out-Null
$res = Join-Path $Out "result.txt"
function Add-Result([string]$l) { Add-Content -LiteralPath $res -Value $l }
# Every line of adb's answer: the first run lost the reason, the Note 9 dropped off adb right after.
$inst = (& $ph install $Apk 2>&1 | ForEach-Object { "$_" }) -join " / "
if ($inst -notmatch "Success|skipped") { Add-Result "FAIL install: $inst"; exit 0 }
Add-Result "PASS install d4b61b835"
function Read-Log { return (& $ph adb logcat -d -s JoyBrushPerf 2>&1 | Out-String) }
try {
    foreach ($kind in @("oneline", "lines")) {
        & $ph shell-write am start -W -n "$Pkg/com.fadcam.ui.RoomDoorActivity" -e room joybrush | Out-Null; Start-Sleep 5
        & $ph shell-write am force-stop $Pkg | Out-Null; Start-Sleep 2
        & $ph adb logcat -c | Out-Null
        $opts = @("--es","jb_bench","band0","--es","jb_bench_brushes","joybrush.ink","--ei","jb_bench_runs","1","--es","jb_bench_then","wait 3000;manylayers 40 joybrush.softair $kind;saveleave;wait 90000;savefile;wait 120000;exportcheck;wait 30000")
        & $ph shell-write am start -n "$Pkg/com.fadcam.joybrush.JoyBrushBenchActivity" @opts | Out-Null
        $lg = ""; $died = ""
        for ($i = 0; $i -lt 150; $i++) {
            Start-Sleep 5; $lg = Read-Log
            if ($lg -match 'then: exportcheck:|the open was refused|manylayers: no brush |snapshot failed|there is not enough memory') { break }
            $alive = (& $ph adb shell "pidof $Pkg" 2>&1 | Out-String).Trim()
            if (-not $alive) { $died = "the app's process was gone after $($i * 5) s"; break }
        }
        if ($died) { Add-Result "INFO $kind $died" }
        Set-Content -LiteralPath (Join-Path $Out "perf-$kind.txt") -Value $lg
        $why = "lowmemorykiller|ANR in|am_anr|am_kill|am_proc_died|am_crash|has died|OutOfMemory|Fatal signal"
        $all = (& $ph adb logcat -d -b main -b system -b events 2>&1 | Out-String) -split "`n" | Where-Object { $_ -match $why -and $_ -match "fadcam|JoyBrush|lowmemorykiller" }
        Set-Content -LiteralPath (Join-Path $Out "why-$kind.txt") -Value $all
        foreach ($l in ($lg -split "`n" | Where-Object { $_ -match 'then: (manylayers|savefile|saveleave|exportcheck):|refused' })) { Add-Result "INFO $kind $($l.Trim())" }
        $fatal = [regex]::Matches((& $ph adb logcat -d -b crash 2>&1 | Out-String), 'FATAL EXCEPTION').Count
        if ($fatal -gt 0) { Add-Result "FAIL $kind a crash" }
        elseif ($lg -notmatch 'manylayers: done: 40 layers') { Add-Result "FAIL $kind did not build the layers" }
        else {
            if ($lg -match 'saveleave: first[^\n]*opened again: [1-9]\d* picture tiles') { Add-Result "PASS $kind leave save written and opened" } else { Add-Result "FAIL $kind leave save" }
            if ($lg -match 'opened on the canvas[^\n]* 0 of [1-9]\d* picture tiles differ') { Add-Result "PASS $kind whole save opened and the same" } else { Add-Result "FAIL $kind whole save" }
            if ($lg -match 'exportcheck: [1-9]\d* tiles, nothing drawn: false') { Add-Result "PASS $kind picture read for export" } else { Add-Result "FAIL $kind export read" }
        }
        & $ph shell-write am force-stop $Pkg | Out-Null
    }
} finally {
    & $ph shell-write am force-stop $Pkg | Out-Null
    & $ph key KEYCODE_HOME | Out-Null
}
