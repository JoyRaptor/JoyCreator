param([string]$Out)
# P010 bent PiP, preview vs export, on a real GPU (device-benches worker, 2026-12-09). Any device (pending-any\).
# The debug-only PipBendBenchActivity makes its own two test videos and a Studio project "TEST bent PiP (agent)"
# (left in place, clearly named), exports 0..2 s with the real ExportService, takes the exported frame at 1.0 s, and
# draws the same moment the way the preview stamps a bent PiP (decoded frame -> OesFrameCopy -> MeshStampGl, the
# preview's placement), over the main clip's frame. A control draws the preview with the bend pulled the other way.
#
# Threshold: pixels whose largest RGB difference is over 64 must be at most 1/20 of the PiP's drawn area, the same
# allowance PipBendGlTest uses for video vs picture stamps (resampling along the edges). The export has been through
# H.264 twice and a resize, which moves flat colours by a few levels but rarely by 64; an upside-down, mirrored,
# misplaced or unbent PiP moves whole coloured blocks (a quarter of the area or more). The mean difference must stay
# under 10 levels. The control must differ by MORE than the allowance, or the comparison could not see a wrong bend.
# The export also lands in the owner's export folder as an ordinary short file (the real exporter's output).
$ErrorActionPreference = "Continue"
$phone = "C:\+Projects\JoyCreator\tools\phone.ps1"
$apk   = "__APK__"
$adb   = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
$pkg   = "com.fadcam.beta"
$benchDir = "/sdcard/Android/data/$pkg/files/bench"
New-Item -ItemType Directory -Force $Out | Out-Null
$result = Join-Path $Out "result.txt"
Set-Content -Path $result -Value @() -Encoding utf8
function Add-Result([string]$s) { Add-Content -Path $result -Value $s -Encoding utf8 }
function Write-Temp([string]$tag) {
    $b = (& $adb -s $ser shell "dumpsys battery | grep temperature") -join " "
    $c = (& $adb -s $ser shell "cat /sys/class/thermal/thermal_zone0/temp 2>/dev/null") -join " "
    Add-Content (Join-Path $Out "temperatures.txt") ("{0} {1} battery[{2}] chip0[{3}]" -f (Get-Date -Format "HH:mm:ss"), $tag, $b.Trim(), $c.Trim())
}
& $phone holds *> (Join-Path $Out "holds.txt")
if ($LASTEXITCODE -ne 0) { Add-Result "FAIL setup: the queue does not hold the phone (holds.txt)"; exit 0 }
$ser = "$(& $phone serial | Select-Object -Last 1)".Trim()
if (-not $ser -or $ser -match "not-attached") { Add-Result "FAIL setup: device not attached"; exit 0 }
if (-not (Test-Path $apk)) { Add-Result "FAIL setup: APK missing $apk"; exit 0 }
$focus = (& $adb -s $ser shell "dumpsys window | grep mCurrentFocus") -join " "
if ($focus -match "com\.google|gms|permissioncontroller|systemui") { Add-Result "FAIL setup: a system or account window has focus; nothing touched"; exit 0 }
& $phone key 3 | Out-Null
Start-Sleep 2
& $phone install $apk *> (Join-Path $Out "install-app.txt")
if (-not ((Get-Content (Join-Path $Out "install-app.txt") -Raw) -match "Success")) { Add-Result "FAIL setup: install did not report Success"; exit 0 }
Add-Result "PASS install"
& $adb -s $ser logcat -c
Write-Temp "start"
& $phone shell-write "am start -n $pkg/com.fadcam.ui.faditor.export.PipBendBenchActivity" *> (Join-Path $Out "start.txt")
$sw = [Diagnostics.Stopwatch]::StartNew(); $done = $false; $lastTemp = 0
while ($sw.Elapsed.TotalSeconds -lt 900) {
    Start-Sleep 5
    if (& $adb -s $ser logcat -d -s PipBendBench:* | Where-Object { $_ -match "PipBendBench\s*:\s*done" }) { $done = $true; break }
    if ($sw.Elapsed.TotalSeconds - $lastTemp -ge 30) { Write-Temp "running"; $lastTemp = $sw.Elapsed.TotalSeconds }
}
Write-Temp "end"
$log = & $adb -s $ser logcat -d
$log | Set-Content (Join-Path $Out "logcat.txt")
$v = $log | Where-Object { $_ -match "PipBendBench" }
$v | Set-Content (Join-Path $Out "bench-lines.txt")
if (-not $done) { Add-Result ("FAIL bench: no 'done' within 900 s (ran {0:N0} s)" -f $sw.Elapsed.TotalSeconds) }
foreach ($l in ($v | Where-Object { $_ -match "result |project |failed" })) { Add-Result ("LOOK " + ($l -replace '^.*PipBendBench\s*:\s*', '').Trim()) }

$exp = $v | Where-Object { $_ -match "result export=" } | Select-Object -Last 1
if ($exp -match "export=ok") { Add-Result "PASS export finished with the real exporter" } else { Add-Result "FAIL export: $exp" }
if ($v | Where-Object { $_ -match "result save:" }) { Add-Result "FAIL save: the bend did not survive the project save (bench-lines.txt)" }

$cmp = $v | Where-Object { $_ -match "result compare" } | Select-Object -Last 1
if ($cmp) {
    foreach ($n in @("pip_preview_1s.png", "pip_export_1s.png", "pip_control_1s.png")) {
        & $adb -s $ser pull "$benchDir/$n" (Join-Path $Out $n) *>> (Join-Path $Out "pull.txt")
    }
    $area = 0; $mean = 999.0; $over = -1; $cOver = -1
    if ($cmp -match "area=(\d+)") { $area = [int]$Matches[1] }
    if ($cmp -match " mean=([\d.]+)") { $mean = [double]$Matches[1] }
    if ($cmp -match " over64=(\d+)") { $over = [int]$Matches[1] }
    if ($cmp -match "control_over64=(\d+)") { $cOver = [int]$Matches[1] }
    $allow = [int]($area / 20)
    if ($area -lt 1000) {
        Add-Result "FAIL compare: the preview stamp covered only $area px (the PiP was not drawn)"
    } elseif ($over -ge 0 -and $over -le $allow -and $mean -lt 10) {
        Add-Result ("PASS bent PiP preview matches export at 1.0 s: {0} px differ by >64 (allowed {1} = PiP area {2} / 20), mean {3:N2}" -f $over, $allow, $area, $mean)
    } else {
        Add-Result ("FAIL bent PiP preview vs export at 1.0 s: {0} px differ by >64 (allowed {1} = PiP area {2} / 20), mean {3:N2}" -f $over, $allow, $area, $mean)
    }
    if ($cOver -gt $allow) { Add-Result "PASS control: the opposite bend differs at $cOver px (over $allow), so the comparison sees a wrong bend" }
    else { Add-Result "FAIL control: the opposite bend differs at only $cOver px (allowed $allow); the comparison cannot see a wrong bend" }
    Add-Result "LOOK the pair: pip_preview_1s.png vs pip_export_1s.png (control: pip_control_1s.png)"
} else {
    Add-Result "FAIL compare: no 'result compare' line (bench-lines.txt)"
}
if ($log | Where-Object { $_ -match "FATAL EXCEPTION" }) { Add-Result "FAIL a crash in the log" } else { Add-Result "PASS no crash" }
if ($log | Where-Object { $_ -match "ANR in com\.fadcam" }) { Add-Result "FAIL an ANR in the log" } else { Add-Result "PASS no ANR" }
& $phone key 3 | Out-Null
exit 0
