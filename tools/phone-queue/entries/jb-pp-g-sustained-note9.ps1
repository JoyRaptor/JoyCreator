param([string]$Out)
# DEVICE: note9
# STALL-MIN: 40
# PP-g (jb-checks, 12-22): the stroke replay over and over (ink, watercolour, oil; 10 runs) with the battery temperature every 30 s.
$ErrorActionPreference = "Continue"
$ph = "C:\+Projects\JoyCreator\.claude\worktrees\jb-checks-203373\tools\phone.ps1"
$Apk = "C:\Temp\phone-queue\apk\jbchecks-ppc-29cdc8ae5.apk"
$Pkg = "com.fadcam.beta"
New-Item -ItemType Directory -Force $Out | Out-Null
$res = Join-Path $Out "result.txt"
function Add-Result([string]$l) { Add-Content -LiteralPath $res -Value $l }
$inst = & $ph install $Apk 2>&1 | Out-String
if ($inst -notmatch "Success|skipped") { Add-Result "FAIL install: $inst"; exit 0 }
Add-Result "PASS install 29cdc8ae5"
function Temp-Now { $b = & $ph adb shell "dumpsys battery | grep temperature" 2>&1 | Out-String; return ($b -replace '[^0-9]', '') }
function Read-Log { return (& $ph adb logcat -d -s JoyBrushPerf 2>&1 | Out-String) }
try {
    & $ph shell-write am start -W -n "$Pkg/com.fadcam.ui.RoomDoorActivity" -e room joybrush | Out-Null; Start-Sleep 5
    & $ph shell-write am force-stop $Pkg | Out-Null; Start-Sleep 2
    & $ph adb logcat -c | Out-Null
    $opts = @("--es","jb_bench","fastC,slowC,scribble,spiral,topScribble,blue1,blue2,blue3","--es","jb_bench_brushes","joybrush.ink,media:wet:Round,media:paste:Oil round","--ei","jb_bench_runs","10")
    $t0 = Get-Date
    & $ph shell-write am start -n "$Pkg/com.fadcam.joybrush.JoyBrushBenchActivity" @opts | Out-Null
    $seen = @{}
    for ($i = 0; $i -lt 70; $i++) {
        Start-Sleep 30
        $temp = Temp-Now
        $lg = Read-Log
        foreach ($l in ($lg -split "`n" | Where-Object { $_ -match '"case"' })) { $seen[$l] = 1 }
        Add-Content -LiteralPath (Join-Path $Out "temps.txt") -Value "$([int]((Get-Date) - $t0).TotalSeconds) s: battery $temp; rows $($seen.Count)"
        if ($lg -match 'I JoyBrushPerf: done') { break }
    }
    Set-Content -LiteralPath (Join-Path $Out "perf.txt") -Value ($seen.Keys | Sort-Object)
    if ($lg -match 'I JoyBrushPerf: done') { Add-Result "PASS finished: $($seen.Count) case rows (temps.txt)" } else { Add-Result "FAIL not finished: $($seen.Count) case rows (temps.txt)" }
} finally {
    & $ph shell-write am force-stop $Pkg | Out-Null
    & $ph key KEYCODE_HOME | Out-Null
}
