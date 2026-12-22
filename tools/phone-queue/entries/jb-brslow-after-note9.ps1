param([string]$Out)
# DEVICE: note9
# STALL-MIN: 25
# BR-slow AFTER the fix (jb-checks, 12-22): a 31 MB synthetic .abr of 500 brushes through the app's own import and into Supplies (then deleted again),
# with the heap's peak. The file is made by tools/make_test_abr.py and removed from the phone afterwards.
$ErrorActionPreference = "Continue"
$ph = "C:\+Projects\JoyCreator\.claude\worktrees\jb-checks-203373\tools\phone.ps1"
$Apk = "C:\Temp\phone-queue\apk\jbchecks-brslow-66fe11693.apk"
$Abr = "C:\Temp\phone-queue\apk\bench500.abr"
$Pkg = "com.fadcam.beta"
New-Item -ItemType Directory -Force $Out | Out-Null
$res = Join-Path $Out "result.txt"
function Add-Result([string]$l) { Add-Content -LiteralPath $res -Value $l }
$inst = & $ph install $Apk 2>&1 | Out-String
if ($inst -notmatch "Success|skipped") { Add-Result "FAIL install: $inst"; exit 0 }
$push = & $ph adb push $Abr /sdcard/Download/TEST-bench500.abr 2>&1 | Out-String
if ($push -notmatch "pushed") { Add-Result "FAIL push: $push"; exit 0 }
try {
    & $ph shell-write am force-stop $Pkg | Out-Null; Start-Sleep 2
    & $ph adb logcat -c | Out-Null
    $opts = @("--es","jb_bench","band0","--es","jb_bench_brushes","joybrush.ink","--ei","jb_bench_runs","1","--es","jb_bench_then","wait 3000;brushimport /sdcard/Download/TEST-bench500.abr;wait 900000")
    & $ph shell-write am start -n "$Pkg/com.fadcam.joybrush.JoyBrushBenchActivity" @opts | Out-Null
    $line = ""
    for ($i = 0; $i -lt 200; $i++) { Start-Sleep 5; $lg = & $ph adb logcat -d -s JoyBrushPerf 2>&1 | Out-String; $line = ($lg -split "`n" | Where-Object { $_ -match 'brushimport:' -and $_ -notmatch 'then: brushimport /' } | Select-Object -Last 1); if ($line) { break } }
    Set-Content -LiteralPath (Join-Path $Out "perf.txt") -Value $lg
    if ($line -and $line -match '500 brushes' -and $line -notmatch 'failed') { Add-Result "PASS $($line.Trim())" } else { Add-Result "FAIL $line" }
} finally {
    & $ph shell-write rm -f /sdcard/Download/TEST-bench500.abr | Out-Null
    & $ph shell-write am force-stop $Pkg | Out-Null
    & $ph key KEYCODE_HOME | Out-Null
}
