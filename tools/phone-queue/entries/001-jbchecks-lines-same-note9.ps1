param([string]$Out)
# DEVICE: note9
# STALL-MIN: 20
# 40 painted layers with lines (jb-checks, 12-22): saved as on leaving, saved whole, reopened as the app opens a drawing; the canvas
# must hold the same layers, lines and every tile and look as the file. Once with one ink line, once with a line on every layer.
$ErrorActionPreference = "Continue"
$ph = "C:\+Projects\JoyCreator\.claude\worktrees\jb-checks-203373\tools\phone.ps1"
$Apk = "C:\Temp\phone-queue\apk\jbchecks-same-bbcbec6f5.apk"
$Pkg = "com.fadcam.beta"
New-Item -ItemType Directory -Force $Out | Out-Null
$res = Join-Path $Out "result.txt"
function Add-Result([string]$l) { Add-Content -LiteralPath $res -Value $l }
$inst = (& $ph install $Apk 2>&1 | ForEach-Object { "$_" }) -join " / "
if ($inst -notmatch "Success|skipped") { Add-Result "FAIL install: $inst"; exit 0 }
Add-Result "PASS install bbcbec6f5"
try {
    foreach ($kind in @("oneline", "lines")) {
        & $ph shell-write am start -W -n "$Pkg/com.fadcam.ui.RoomDoorActivity" -e room joybrush | Out-Null; Start-Sleep 5
        & $ph shell-write am force-stop $Pkg | Out-Null; Start-Sleep 2
        & $ph adb logcat -c | Out-Null
        $opts = @("--es","jb_bench","band0","--es","jb_bench_brushes","joybrush.ink","--ei","jb_bench_runs","1","--es","jb_bench_then","wait 3000;manylayers 40 joybrush.softair $kind;saveleave;wait 60000;linecheck big;lineopen big;saveleave;wait 60000;cover end")
        & $ph shell-write am start -n "$Pkg/com.fadcam.joybrush.JoyBrushBenchActivity" @opts | Out-Null
        $lg = ""
        for ($i = 0; $i -lt 90; $i++) {
            Start-Sleep 10
            $lg = (& $ph adb logcat -d -s JoyBrushPerf 2>&1 | Out-String)
            if ($lg -match 'then: cover needs|FATAL EXCEPTION') { break }
        }
        Set-Content -LiteralPath (Join-Path $Out "perf-$kind.txt") -Value $lg
        $lines = $lg -split "`n" | Where-Object { $_ -match 'then: (manylayers|saveleave|linecheck|lineopen)\b' -and $_ -notmatch 'trace' }
        foreach ($l in $lines) { Add-Result "INFO $kind $(($l -replace '^.*JoyBrushPerf: ', '').Trim())" }
        $fatal = [regex]::Matches((& $ph adb logcat -d -b crash 2>&1 | Out-String), 'FATAL EXCEPTION').Count
        $file = [regex]::Match($lg, 'lineopen big: file holds ([^\r\n]+)').Groups[1].Value.Trim()
        $canvas = [regex]::Match($lg, 'lineopen big: canvas holds ([^;\r\n]+)').Groups[1].Value.Trim()
        $written = [regex]::Matches($lg, 'saveleave: WRITTEN').Count
        if ($fatal -gt 0) { Add-Result "FAIL $kind a crash" }
        elseif ($written -lt 2) { Add-Result "FAIL $kind the leave save was written $written of 2 times" }
        elseif ($file -notmatch '^\d+ layers, [1-9]\d* lines' -or $canvas -ne $file) { Add-Result "FAIL $kind reopened: file [$file] canvas [$canvas]" }
        else { Add-Result "PASS $kind saved twice, reopened the same: $canvas" }
        & $ph shell-write am force-stop $Pkg | Out-Null
    }
} finally {
    & $ph shell-write am force-stop $Pkg | Out-Null
    & $ph key KEYCODE_HOME | Out-Null
}
