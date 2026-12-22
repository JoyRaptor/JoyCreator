param([string]$Out)
# DEVICE: note9
# STALL-MIN: 45
# PP-a (jb-checks, 12-22): one current-build re-baseline of the JoyBrush workloads on the Note 9: the stroke replay (4 brushes x 8 cases
# x 2 runs), Play all, the fill bench and a save/reopen of a painted drawing. Unsaved bench documents only; no setting is changed.
# Battery temperature before and after each part; the log's own "device:" line names the phone (PP-b).
$ErrorActionPreference = "Continue"
$ph = "C:\+Projects\JoyCreator\.claude\worktrees\jb-checks-203373\tools\phone.ps1"
$Apk = "C:\Temp\phone-queue\apk\jbchecks-pp-3d87a5f52.apk"
$Pkg = "com.fadcam.beta"
New-Item -ItemType Directory -Force $Out | Out-Null
$res = Join-Path $Out "result.txt"
function Add-Result([string]$l) { Add-Content -LiteralPath $res -Value $l }
$inst = & $ph install $Apk 2>&1 | Out-String
if ($inst -notmatch "Success|skipped") { Add-Result "FAIL install: $inst"; exit 0 }
Add-Result "PASS install 3d87a5f52"
$bench = "$Pkg/com.fadcam.joybrush.JoyBrushBenchActivity"
function Temp-Now { $b = & $ph adb shell "dumpsys battery | grep temperature" 2>&1 | Out-String; return (($b -replace '[^0-9]', '') ) }
function Run-Part([string]$tag, [string[]]$extras, [int]$minutes) {
    & $ph shell-write am force-stop $Pkg | Out-Null; Start-Sleep 3
    & $ph adb logcat -c | Out-Null
    $t0 = Temp-Now
    & $ph shell-write am start -n $bench @extras 2>&1 | Out-String | Out-File (Join-Path $Out "start_$tag.txt")
    $log = ""; $done = $false
    for ($i = 0; $i -lt ($minutes * 12); $i++) {
        Start-Sleep 5
        $log = & $ph adb logcat -d -s JoyBrushPerf 2>&1 | Out-String
        if ($log -match 'I JoyBrushPerf: done|FILLBENCH done|"case":"done"') { $done = $true; break }
    }
    Set-Content -LiteralPath (Join-Path $Out "perf_$tag.txt") -Value $log
    $dev = ($log -split "`n" | Where-Object { $_ -match 'JoyBrushPerf: device:' } | Select-Object -Last 1)
    $fatal = [regex]::Matches((& $ph adb logcat -d -b crash 2>&1 | Out-String), 'FATAL EXCEPTION').Count
    Add-Result "INFO ${tag}: battery $t0 -> $(Temp-Now) (tenths C); $dev"
    if ($fatal -gt 0) { Add-Result "FAIL ${tag}: a crash" } elseif ($done) { Add-Result "PASS ${tag}: finished ($(([regex]::Matches($log,'\"case\"')).Count) case rows)" } else { Add-Result "FAIL ${tag}: no done line in $minutes min ($(([regex]::Matches($log,'\"case\"')).Count) case rows)" }
    & $ph shell-write am force-stop $Pkg | Out-Null
}
try {
    Run-Part "replay" @("--es","jb_bench","fastC,slowC,scribble,spiral,topScribble,blue1,blue2,blue3","--es","jb_bench_brushes","joybrush.ink,media:dry:Proto,media:wet:Round,media:paste:Oil round","--ei","jb_bench_runs","2") 20
    Run-Part "playall" @("--es","jb_bench","playAll") 8
    Run-Part "fill" @("--es","jb_bench","fillBench") 10
    Run-Part "save" @("--es","jb_bench","band0,band1,band2","--es","jb_bench_brushes","joybrush.ink","--ei","jb_bench_runs","1","--es","jb_bench_then","savefile;wait 30000") 8
} finally {
    & $ph key KEYCODE_HOME | Out-Null
}
