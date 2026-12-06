# One identical Note 9 run for a given APK: install (cold driver cache), Watercolour-line matrix, then media brushes.
# Usage: .\wcrun.ps1 <label> <apk> [mediaBrushes comma list]
param([string]$Label, [string]$Apk, [string]$Media = "")
$ErrorActionPreference = "Stop"
$repo = "C:\+Projects\JoyCreator\.claude\worktrees\wc-complete-48f2b6"
$out = "C:\Users\JOYRAP~1\AppData\Local\Temp\claude\s\277093596360\scratchpad\run_$Label"
New-Item -ItemType Directory -Force $out | Out-Null
$env:JB_PHONE_HOLDER = "wc-complete"
$phone = "$repo\tools\phone.ps1"
$adb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
$serial = & $phone serial
$act = "com.fadcam.beta/com.fadcam.joybrush.JoyBrushBenchActivity"

function Temp { (& $adb -s $serial shell dumpsys battery | Select-String "temperature").ToString().Trim() }
$tempJob = Start-Job -ScriptBlock { param($s, $f, $a) while ($true) { $t = (& $a -s $s shell dumpsys battery | Select-String "temperature").ToString().Trim(); "$(Get-Date -Format HH:mm:ss) $t" | Add-Content $f; Start-Sleep 30 } } -ArgumentList $serial, "$out\temps.txt", $adb

function Bench([string]$name, [string]$extras, [int]$timeout = 240) {
    & $phone shell-write "am force-stop com.fadcam.beta" | Out-Null
    & $adb -s $serial logcat -c
    & $phone shell-write "am start -n $act $extras" | Out-Null
    $t0 = Get-Date
    do {
        Start-Sleep 3
        $log = & $adb -s $serial logcat -d -s JoyBrushPerf:* JoyBrushWatercolour:* AndroidRuntime:E
        $done = $log | Select-String -SimpleMatch "] done" , " done"
    } until (($log | Select-String "JoyBrushPerf.*: done$") -or ((Get-Date) - $t0).TotalSeconds -gt $timeout)
    $log | Set-Content "$out\$name.log"
    "$name : $(($log | Select-String 'JoyBrushPerf.*: done$').Count) done, $((Get-Date) - $t0)" | Add-Content "$out\steps.txt"
}

try {
    & $phone key KEYCODE_HOME | Out-Null
    $inst = & $phone install $Apk 2>&1 | Out-String
    $inst | Add-Content "$out\steps.txt"
    if ($inst -notmatch "Success") { throw "install failed: $inst" }
    "installed $Apk $(Temp)" | Add-Content "$out\steps.txt"
    # Cold, the case the warm-up is for: the drawing opens with Ink in hand, Ink strokes, then the Watercolour line picked
    # and drawn 300 ms later (the bench's lead). Late: opened 6 s before; early: 1.5 s.
    $sw = "--es jb_bench band0,band1 --es jb_bench_brushes joybrush.ink,joybrush.watercolour --ei jb_bench_runs 1 --ez jb_full_tail true --ez jb_editable_lines true"
    Bench "0a_switch_late" "$sw --el jb_start_ms 6000"
    $wc = "--es jb_bench band0,band1,band2 --es jb_bench_brushes joybrush.watercolour --ei jb_bench_runs 1 --ez jb_full_tail true"
    Bench "1_cold_lines" "$wc --ez jb_editable_lines true"
    Bench "2_warm_lines" "$wc --ez jb_editable_lines true"
    Bench "3_warm_lines_b" "$wc --ez jb_editable_lines true"
    Bench "4_warm_plain" "$wc --ez jb_editable_lines false"
    Bench "5_warm_plain_b" "$wc --ez jb_editable_lines false"
    if ($Media) {
        $i = 0
        foreach ($b in (Get-Content $Media | Where-Object { $_.Trim() })) {
            $i++
            Bench "6_media_$i" "--es jb_bench scribble,fastC --es jb_bench_brushes '$b' --ei jb_bench_runs 1" 180
        }
    }
} finally {
    Stop-Job $tempJob; Remove-Job $tempJob
    & $phone shell-write "am force-stop com.fadcam.beta" | Out-Null
}
