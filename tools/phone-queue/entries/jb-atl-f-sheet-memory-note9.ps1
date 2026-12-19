param([string]$Out)
# DEVICE: note9
# STALL-MIN: 15
# ATL-f: how much graphics memory the wet sheet takes beside the atlas. The debug bench paints wet watercolour on the sheet (Detailed,
# then Fast water) and with the sheet off (control); while each run holds, `dumpsys meminfo` is read for Graphics / GL / total PSS.
# The difference between the runs is the sheet's cost (spec says 218 MB Detailed, 118 MB Fast). No saved setting is changed.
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
function Mem([string]$tag) {
    $m = & $ph adb shell dumpsys meminfo $Pkg 2>&1 | Out-String
    Set-Content -LiteralPath (Join-Path $Out "meminfo_$tag.txt") -Value $m
    $g = ($m -split "`n" | Where-Object { $_ -match '^\s*(Graphics|GL mtrack|EGL mtrack|TOTAL PSS|TOTAL)\b|Graphics:|GL mtrack' } | ForEach-Object { ($_ -replace '\s+', ' ').Trim() }) -join ' | '
    Add-Result "INFO ${tag}: $g"
}
function Run-Case([string]$tag, [string]$sheet, [string]$detail) {
    & $ph adb logcat -c | Out-Null
    & $ph shell-write am force-stop $Pkg | Out-Null; Start-Sleep 2
    $opts = @("--es","jb_bench","band0,band1,band2,band3,band4,band5,band6,band7,band8,band9","--es","jb_bench_zoom","0.36","--es","jb_bench_then","wait 15000;dry;wait 3000;savefile;wait 8000","--es","jb_bench_brushes","media:wet:Round","--ez","jb_media_atlas","true","--ez","jb_wet_sheet",$sheet,"--ez","jb_bench_clear","false","--el","jb_hold_ms","160000")
    $opts += @("--ei","jb_sheet_long",$(if ($detail -eq "fast") { "896" } else { "1280" }))
    & $ph shell-write am start -n $bench @opts 2>&1 | Out-String | Out-File (Join-Path $Out "start_$tag.txt")
    Start-Sleep 45
    Mem "${tag}_during"
    Start-Sleep 20
    Mem "${tag}_later"
    Start-Sleep 70
    $log = & $ph adb logcat -d -s JoyBrushSheet JoyBrushPerf 2>&1 | Out-String
    Set-Content -LiteralPath (Join-Path $Out "log_$tag.txt") -Value $log
    $made = ($log -split "`n" | Where-Object { $_ -match 'sheet made' } | Select-Object -Last 1)
    Add-Result "INFO ${tag}: $made"
    if ($log -match 'FATAL|OutOfMemory') { Add-Result "FAIL ${tag}: crash or out of memory" } else { Add-Result "PASS ${tag}: ran without a crash" }
    & $ph shell-write am force-stop $Pkg | Out-Null
}
try {
    Run-Case "sheet_off_control" "false" "detailed"
    Run-Case "sheet_detailed" "true" "detailed"
    Run-Case "sheet_fast" "true" "fast"
    Add-Result "LOOK compare Graphics/GL lines: the sheet's cost is detailed minus control; the spec expects about 218 MB Detailed, 118 MB Fast"
} finally {
    & $ph key KEYCODE_HOME | Out-Null
}
