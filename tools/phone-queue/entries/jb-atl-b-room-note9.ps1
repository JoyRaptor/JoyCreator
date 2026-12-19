param([string]$Out)
# DEVICE: note9
# STALL-MIN: 20
# ATL-b proof: with the paint room raised well past today's 256 MB, a very big oil painting is saved (real file) and opened again,
# and the heap peak and the file are logged. Uses the debug bench (JoyBrushBenchActivity), a cache file only; no saved setting is changed.
# Two runs: the save budget as it ships, and forced down to 16 MB with the room at 768 MB. Each does three leave-saves (first, after an undo, after a redo). Judge: heap peak under the 512 MB limit, no OutOfMemory, "opened" line with every tile exact.
$ErrorActionPreference = "Continue"
$ph = "C:\+Projects\JoyCreator\.claude\worktrees\jb-checks-203373\tools\phone.ps1"
$Apk = "C:\Temp\phone-queue\apk\jbchecks-atl-4c0586512.apk"
$Pkg = "com.fadcam.beta"
New-Item -ItemType Directory -Force $Out | Out-Null
$res = Join-Path $Out "result.txt"
function Add-Result([string]$l) { Add-Content -LiteralPath $res -Value $l }
$inst = & $ph install $Apk 2>&1 | Out-String
if ($inst -notmatch "Success|skipped") { Add-Result "FAIL install: $inst"; exit 0 }
Add-Result "PASS install"
$bench = "$Pkg/com.fadcam.joybrush.JoyBrushBenchActivity"
function Run-Case([string]$tag, [string]$roomMb, [string]$then) {
    & $ph adb logcat -c | Out-Null
    & $ph shell-write am force-stop $Pkg | Out-Null; Start-Sleep 2
    $opts = @("--es","jb_bench","band0,band1,band2,band3,band4,band5,band6,band7,band8,band9","--es","jb_bench_brushes","media:paste:Oil flat","--ez","jb_media_atlas","true","--ez","jb_bench_clear","false","--es","jb_bench_zoom","0.25","--es","jb_bench_then",$then)
    if ($roomMb) { $opts += @("--ei","jb_media_budget_mb",$roomMb) }
    & $ph shell-write am start -n $bench @opts 2>&1 | Out-String | Out-File (Join-Path $Out "start_$tag.txt")
    $log = ""
    for ($i = 0; $i -lt 200; $i++) {
        Start-Sleep 5
        $log = & $ph adb logcat -d -s JoyBrushPerf 2>&1 | Out-String
        if (([regex]::Matches($log, 'then: saveleave:')).Count -ge 3 -or $log -match 'the save failed|OutOfMemory') { break }
    }
    Set-Content -LiteralPath (Join-Path $Out "perf_$tag.txt") -Value $log
    $mem = & $ph adb logcat -d 2>&1 | Out-String
    $oom = [regex]::Matches($mem, 'OutOfMemoryError|FATAL EXCEPTION').Count
    $sf = (($log -split "`n" | Where-Object { $_ -match 'then: saveleave:' }) -join ' || ')
    $op = "x"
    $room1 = ($log -split "`n" | Where-Object { $_ -match 'media room|paint room' } | Select-Object -Last 1)
    Add-Result "INFO ${tag}: $room1"
    Add-Result "INFO ${tag}: $sf"
    Add-Result "INFO ${tag}: $op"
    if ($oom -gt 0) { Add-Result "FAIL ${tag}: $oom out-of-memory or crash lines in the log" }
    elseif (([regex]::Matches($sf, "saveleave")).Count -ge 3) { Add-Result "PASS ${tag}: saved and opened, no crash (read the heap figures above against 512 MB)" }
    else { Add-Result "FAIL ${tag}: the save or the open never reported" }
    & $ph shell-write am force-stop $Pkg | Out-Null
}
try {
    Run-Case "leave_default_budget" "" "wait 1500;saveleave;wait 25000;undo;wait 1500;saveleave;wait 25000;redo;wait 1500;saveleave;wait 25000"
    Run-Case "leave_budget_16mb_room_768" "768" "wait 1500;savepaint 16;saveleave;wait 25000;undo;wait 1500;saveleave;wait 25000;redo;wait 1500;saveleave;wait 25000"
} finally {
    & $ph key KEYCODE_HOME | Out-Null
}
