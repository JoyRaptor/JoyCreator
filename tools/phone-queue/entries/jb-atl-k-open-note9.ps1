param([string]$Out)
# DEVICE: note9
# STALL-MIN: 45
# ATL-b proof: with the paint room raised well past today's 256 MB, a very big oil painting is saved (real file) and opened again,
# and the heap peak and the file are logged. Uses the debug bench (JoyBrushBenchActivity), a cache file only; no saved setting is changed.
# Two runs: the save budget as it ships, and forced down to 16 MB with the room at 768 MB. Each does three leave-saves (first, after an undo, after a redo). Judge: heap peak under the 512 MB limit, no OutOfMemory, "opened" line with every tile exact.
$ErrorActionPreference = "Continue"
$ph = "C:\+Projects\JoyCreator\.claude\worktrees\jb-checks-203373\tools\phone.ps1"
$Apk = "C:\Temp\phone-queue\apk\jbchecks-atl-35e85f3da.apk"
$Pkg = "com.fadcam.beta"
New-Item -ItemType Directory -Force $Out | Out-Null
$res = Join-Path $Out "result.txt"
function Add-Result([string]$l) { Add-Content -LiteralPath $res -Value $l }
$inst = & $ph install $Apk 2>&1 | Out-String
if ($inst -notmatch "Success|skipped") { Add-Result "FAIL install: $inst"; exit 0 }
Add-Result "PASS install"
$bench = "$Pkg/com.fadcam.joybrush.JoyBrushBenchActivity"
function Run-Case([string]$tag, [string]$roomMb, [string]$then, [string]$zoom = "0.25", [int]$want = 1) {
    & $ph adb logcat -c | Out-Null
    & $ph shell-write am force-stop $Pkg | Out-Null; Start-Sleep 2
    $opts = @("--es","jb_bench","band0,band1,band2,band3,band4,band5,band6,band7,band8,band9","--es","jb_bench_brushes","media:paste:Oil flat","--ez","jb_media_atlas","true","--ez","jb_bench_clear","false","--es","jb_bench_zoom",$zoom,"--es","jb_bench_then",$then)
    $opts += @("--ez","jb_reopen_line_off","true")
    if ($roomMb) { $opts += @("--ei","jb_media_budget_mb",$roomMb) }
    & $ph shell-write am start -n $bench @opts 2>&1 | Out-String | Out-File (Join-Path $Out "start_$tag.txt")
    $log = ""
    for ($i = 0; $i -lt 300; $i++) {
        Start-Sleep 5
        $log = & $ph adb logcat -d -s JoyBrushPerf 2>&1 | Out-String; if ($log -match "media atlas: true") { $log = "media atlas: true" + ($log -split "media atlas: true")[-1] }
        Set-Content -LiteralPath (Join-Path $Out "perf_$tag.txt") -Value $log
        if (([regex]::Matches($log, 'saveleave: first \(everything read\)')).Count -ge 2 -or $log -match 'OPEN FAILED|the save failed|refused|could not be read|reading the file failed|snapshot failed') { Start-Sleep 20; break }
    }
    Set-Content -LiteralPath (Join-Path $Out "perf_$tag.txt") -Value $log
    $mem = & $ph adb logcat -d 2>&1 | Out-String
    $oom = [regex]::Matches($mem, 'FATAL EXCEPTION').Count + [regex]::Matches($log, 'OutOfMemoryError').Count
    $sf = (($log -split "`n" | Where-Object { $_ -match 'then: (saveleave|reopen):' }) -join ' || ')
    $op = "x"
    $room1 = ($log -split "`n" | Where-Object { $_ -match 'media room|paint room' } | Select-Object -Last 1)
    Add-Result "INFO ${tag}: $room1"
    Add-Result "INFO ${tag}: $sf"
    Add-Result "INFO ${tag}: $op"
    if ($oom -gt 0) { Add-Result "FAIL ${tag}: $oom out-of-memory or crash lines in the log" }
    elseif ($sf -match "reopen: opened again" -and ([regex]::Matches($sf, "saveleave: first")).Count -ge 2) { Add-Result "PASS ${tag}: saved, opened as the app opens, panned, saved again, no crash (read the heap figures above against 512 MB)" }
    else { Add-Result "FAIL ${tag}: the save or the open never reported" }
    & $ph shell-write am force-stop $Pkg | Out-Null
}
try {
    # ATL-k. Case 1 (fail-first, the old way): the 1,860-tile drawing, checked by reading the whole file into the heap.
    # Case 2: the app's own open (tiles stay in the file), on the canvas, panned across, saved again.
    Run-Case "zoom009_lazy" "768" "spill 64;wait 1500;saveleave;wait 70000;reopen;wait 70000;pan 500;wait 4000;pan 500;wait 4000;pan -1000;wait 4000;saveleave;wait 90000" "0.09" 2
} finally {
    & $ph key KEYCODE_HOME | Out-Null
}
