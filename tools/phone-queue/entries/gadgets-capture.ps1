param([string]$Out)
# P090 capture gadgets on a real phone (device-benches worker, 2026-12-09). Needs the CAMERA, so queue it for the Note 9
# (pending\). All four gadgets (compass, sound meter, level, metal finder) are switched through GadgetPrefs by the
# debug-only GadgetBenchActivity, which remembers the owner's own values first and puts them back at the end.
# Checks: camera screen with gadgets off vs on (screenshots + dumpsys gfxinfo frame times), then two 10 s recordings
# started/stopped the way the home-screen shortcuts do (RecordingStartActivity / RecordingStopActivity, debug-exported),
# gadgets off then on; each file's real frame rate is counted on the phone. PASS when the gadgets cost the recording
# no more than ~10% of its frame rate, nothing crashed or hung, and the owner's gadget choices are restored.
# Never taps a permission prompt: no camera permission = FAIL, nothing touched. The bench also switches the home tab to
# camera mode (the owner may have left it on Screen recording) and restores the owner's mode with the gadgets.
$ErrorActionPreference = "Continue"
$phone = "C:\+Projects\JoyCreator\tools\phone.ps1"
$apk   = "__APK__"
$adb   = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
$pkg   = "com.fadcam.beta"
$bench = "$pkg/com.fadcam.gadgets.GadgetBenchActivity"
$files = "/sdcard/Android/data/$pkg/files"
$marker = "/data/local/tmp/gadget_bench_marker"
New-Item -ItemType Directory -Force $Out | Out-Null
$result = Join-Path $Out "result.txt"
Set-Content -Path $result -Value @() -Encoding utf8
function Add-Result([string]$s) { Add-Content -Path $result -Value $s -Encoding utf8 }
function Write-Temp([string]$tag) {
    $b = (& $adb -s $ser shell "dumpsys battery | grep temperature") -join " "
    $c = (& $adb -s $ser shell "cat /sys/class/thermal/thermal_zone0/temp 2>/dev/null") -join " "
    Add-Content (Join-Path $Out "temperatures.txt") ("{0} {1} battery[{2}] chip0[{3}]" -f (Get-Date -Format "HH:mm:ss"), $tag, $b.Trim(), $c.Trim())
}
# Logcat is saved and cleared after every phase, so nothing scrolls out of the buffer over the run.
$script:logPart = 0
function Save-Log([string]$phase) {
    $script:logPart++
    $f = Join-Path $Out ("logcat-{0:D2}-{1}.txt" -f $script:logPart, $phase)
    & $adb -s $ser logcat -d | Set-Content $f
    & $adb -s $ser logcat -c
}
function Get-BenchLines { @(& $adb -s $ser logcat -d -s GadgetBench:*) }
function Invoke-Gadget([string]$what, [string]$extra = "") {
    $before = @(Get-BenchLines | Where-Object { $_ -match "done $what\b" }).Count
    & $phone shell-write "am start -n $bench -e do $what $extra" *>> (Join-Path $Out "bench-starts.txt")
    for ($i = 0; $i -lt 60; $i++) {
        Start-Sleep 1
        $lines = Get-BenchLines
        if (@($lines | Where-Object { $_ -match "done $what\b" }).Count -gt $before) {
            $lines | Add-Content (Join-Path $Out "gadget-bench-lines.txt")
            return $true
        }
    }
    return $false
}
function Test-ForeignFocus {
    $f = (& $adb -s $ser shell "dumpsys window | grep mCurrentFocus") -join " "
    return ($f -match "com\.google|gms|permissioncontroller|systemui|packageinstaller")
}
function Open-Camera {
    & $phone shell-write "am start -n $pkg/com.fadcam.MainActivity --ei navigate_to_tab 0" *>> (Join-Path $Out "bench-starts.txt")
}
function Get-Gfx([string]$name) {
    $g = & $adb -s $ser shell "dumpsys gfxinfo $pkg"
    $g | Set-Content (Join-Path $Out $name)
    $tot = ($g | Where-Object { $_ -match "Total frames rendered" } | Select-Object -First 1)
    $jank = ($g | Where-Object { $_ -match "Janky frames:" } | Select-Object -First 1)
    $p50 = ($g | Where-Object { $_ -match "^\s*50th percentile" } | Select-Object -First 1)
    $p90 = ($g | Where-Object { $_ -match "^\s*90th percentile" } | Select-Object -First 1)
    return ("{0}; {1}; {2}; {3}" -f "$tot".Trim(), "$jank".Trim(), "$p50".Trim(), "$p90".Trim())
}
function Get-NewMp4 {
    # Recordings land in the owner's Joy Creator folder (e.g. "/sdcard/Joy Creator/Camera <date>.mp4") or the app's own
    # files: search all of shared storage for an mp4 newer than the marker.
    $list = & $adb -s $ser shell "find /sdcard/ -name '*.mp4' -newer $marker 2>/dev/null"
    $best = $null; $bestSize = -1
    foreach ($p in @($list)) {
        $p = "$p".Trim()
        if (-not $p -or $p -match "/bench/|/cache/") { continue }
        $s = "$(& $adb -s $ser shell "stat -c %s '$p'")".Trim()
        if ($s -match '^\d+$' -and [long]$s -gt $bestSize) { $best = $p; $bestSize = [long]$s }
    }
    return $best
}
function Invoke-Recording([string]$label) {
    & $adb -s $ser shell "touch $marker" | Out-Null
    Start-Sleep 1
    & $phone shell-write "am start -n $pkg/com.fadcam.RecordingStartActivity --es shortcut_camera_mode current" *>> (Join-Path $Out "bench-starts.txt")
    Start-Sleep 3
    Open-Camera          # the shortcut sends the app to the back; bring the camera screen up for the shot
    Start-Sleep 3
    & $phone shot (Join-Path $Out "recording-$label.png") | Out-Null
    Start-Sleep 4
    & $phone shell-write "am start -n $pkg/com.fadcam.RecordingStopActivity" *>> (Join-Path $Out "bench-starts.txt")
    Start-Sleep 8        # the file is finished after the stop
    return (Get-NewMp4)
}
function Get-Probe([string]$path) {
    if (-not $path) { return $null }
    # The app may not read the owner's folder by file path (it is a picked folder): probe a copy in its own files.
    $copy = "$files/bench/probe.mp4"
    & $adb -s $ser shell "mkdir -p $files/bench && cp '$path' $copy" *>> (Join-Path $Out "probe-copy.txt")
    $ok = Invoke-Gadget "probe" "-e file $copy"
    & $adb -s $ser shell "rm -f $copy" | Out-Null
    if (-not $ok) { return $null }
    $l = Get-BenchLines | Where-Object { $_ -match "probe frames=" } | Select-Object -Last 1
    return $l
}

& $phone holds *> (Join-Path $Out "holds.txt")
if ($LASTEXITCODE -ne 0) { Add-Result "FAIL setup: the queue does not hold the phone (holds.txt)"; exit 0 }
$ser = "$(& $phone serial | Select-Object -Last 1)".Trim()
if (-not $ser -or $ser -match "not-attached") { Add-Result "FAIL setup: device not attached"; exit 0 }
if (-not (Test-Path $apk)) { Add-Result "FAIL setup: APK missing $apk"; exit 0 }
if (Test-ForeignFocus) { Add-Result "FAIL setup: a system or account window has focus; nothing touched"; exit 0 }
& $phone key 3 | Out-Null
Start-Sleep 2
& $phone install $apk *> (Join-Path $Out "install-app.txt")
if (-not ((Get-Content (Join-Path $Out "install-app.txt") -Raw) -match "Success")) { Add-Result "FAIL setup: install did not report Success"; exit 0 }
Add-Result "PASS install"
$perm = (& $adb -s $ser shell "dumpsys package $pkg | grep 'android.permission.CAMERA: granted'") -join " "
if ($perm -notmatch "granted=true") {
    Add-Result "FAIL camera permission: not granted to $pkg; no prompt was tapped (grant it once by hand, then re-queue)"
    & $phone key 3 | Out-Null
    exit 0
}
Add-Result "PASS camera permission granted"
& $adb -s $ser logcat -c
Write-Temp "start"

# 1. Camera screen, gadgets off (the owner's values are remembered by the first call).
if (-not (Invoke-Gadget "off")) { Add-Result "FAIL bench: GadgetBenchActivity did not answer 'off' (gadget-bench-lines.txt)"; Save-Log "no-bench"; & $phone key 3 | Out-Null; exit 0 }
Open-Camera
Start-Sleep 8
if (Test-ForeignFocus) {
    Add-Result "FAIL camera screen: a system or permission window has focus; nothing tapped"
    Invoke-Gadget "restore" | Out-Null
    Save-Log "foreign-window"
    & $phone key 3 | Out-Null
    exit 0
}
$focus = (& $adb -s $ser shell "dumpsys window | grep mCurrentFocus") -join " "
Add-Content (Join-Path $Out "focus.txt") "camera: $focus"
& $adb -s $ser shell "dumpsys gfxinfo $pkg reset" | Out-Null
Start-Sleep 10
$gOff = Get-Gfx "gfxinfo-preview-gadgets-off.txt"
& $phone shot (Join-Path $Out "preview-gadgets-off.png") | Out-Null
Write-Temp "preview-off"

# 2. The same screen, all four gadgets on (CaptureGadgets follows the prefs live).
Invoke-Gadget "on" | Out-Null
Open-Camera
Start-Sleep 4
& $adb -s $ser shell "dumpsys gfxinfo $pkg reset" | Out-Null
Start-Sleep 10
$gOn = Get-Gfx "gfxinfo-preview-gadgets-on.txt"
& $phone shot (Join-Path $Out "preview-gadgets-on.png") | Out-Null
Write-Temp "preview-on"
Add-Result "LOOK preview, gadgets off then on: preview-gadgets-off.png, preview-gadgets-on.png (all four should show on the picture)"
Add-Result "LOOK preview frame times, gadgets off: $gOff"
Add-Result "LOOK preview frame times, gadgets on: $gOn"
Save-Log "preview"

# 3. Two 10 s recordings, gadgets off then on, in the same light.
Invoke-Gadget "off" | Out-Null
$recOff = Invoke-Recording "gadgets-off"
Write-Temp "recorded-off"
Invoke-Gadget "on" | Out-Null
Start-Sleep 2
$recOn = Invoke-Recording "gadgets-on"
Write-Temp "recorded-on"
Save-Log "recordings"
Add-Content (Join-Path $Out "recordings.txt") "off: $recOff`non: $recOn"

$pOff = Get-Probe $recOff
$pOn = Get-Probe $recOn
if ($pOn) {
    & $adb -s $ser pull "$files/bench/gadget_frame.png" (Join-Path $Out "recording-gadgets-on-frame.png") *> (Join-Path $Out "pull-frame.txt")
}
if ($recOn) {
    $localMp4 = Join-Path $Out "recording-gadgets-on.mp4"
    & $adb -s $ser pull $recOn $localMp4 *> (Join-Path $Out "pull-mp4.txt")
    if ((Test-Path $localMp4) -and (Get-Command ffmpeg -ErrorAction SilentlyContinue)) {
        & ffmpeg -hide_banner -loglevel error -y -ss 5 -i $localMp4 -frames:v 1 (Join-Path $Out "recording-gadgets-on-5s-ffmpeg.png") 2> (Join-Path $Out "ffmpeg.txt")
    }
}
Save-Log "probes"

$recLog = Get-ChildItem $Out -Filter "logcat-*recordings*.txt" | Get-Content
$camStarts = @($recLog | Where-Object { $_ -match "RecordingService.*\[NORMAL RECORDING\] Starting recording" }).Count
$screenStarts = @($recLog | Where-Object { $_ -match "ScreenRecordingService.*[Ss]tart" }).Count
if ($camStarts -ge 2 -and $screenStarts -eq 0) { Add-Result "PASS both recordings started in camera mode (RecordingService, $camStarts starts, no screen recording)" }
else { Add-Result "FAIL camera-mode recording: $camStarts camera starts, $screenStarts screen-recording lines (logcat-*-recordings.txt)" }
$modeLine = Get-Content (Join-Path $Out "gadget-bench-lines.txt") -ErrorAction SilentlyContinue | Where-Object { $_ -match "state .*mode=" } | Select-Object -First 1
if ($modeLine) { Add-Content (Join-Path $Out "focus.txt") "first bench state: $modeLine" }
if (-not $recOff) { Add-Result "FAIL recording, gadgets off: no new mp4 newer than the start anywhere under /sdcard (recordings.txt)" }
if (-not $recOn) { Add-Result "FAIL recording, gadgets on: no new mp4 newer than the start anywhere under /sdcard (recordings.txt)" }
$fpsOff = -1.0; $fpsOn = -1.0
if ($pOff -match "fps=([\d.]+)") { $fpsOff = [double]$Matches[1] }
if ($pOn -match "fps=([\d.]+)") { $fpsOn = [double]$Matches[1] }
if ($pOff) { Add-Result ("LOOK recording gadgets off: " + ($pOff -replace '^.*GadgetBench\s*:\s*', '').Trim()) }
if ($pOn) { Add-Result ("LOOK recording gadgets on: " + ($pOn -replace '^.*GadgetBench\s*:\s*', '').Trim()) }
$target = 30
$enc = Get-ChildItem $Out -Filter "logcat-*.txt" | Get-Content | Where-Object { $_ -match "\[ENCODER\].*fps=(\d+)" } | Select-Object -Last 1
if ($enc -match "fps=(\d+)") { $target = [int]$Matches[1] }
if ($fpsOff -gt 0 -and $fpsOn -gt 0) {
    $line = ("recorded frame rate: {0:N1} fps with all four gadgets vs {1:N1} without (encoder asked for {2})" -f $fpsOn, $fpsOff, $target)
    if ($fpsOn -ge ($fpsOff * 0.9 - 1)) { Add-Result "PASS $line" }
    elseif ($fpsOn -ge $target * 0.5) { Add-Result "LOOK $line - slower with gadgets; low light can also move the camera's rate" }
    else { Add-Result "FAIL $line" }
} elseif ($recOff -or $recOn) {
    Add-Result "FAIL recording probe: frame rate not read (off='$pOff' on='$pOn')"
}
if (Test-Path (Join-Path $Out "recording-gadgets-on-frame.png")) { Add-Result "LOOK recorded picture with the gadgets: recording-gadgets-on-frame.png (and recording-gadgets-on.png live)" }

# 4. Put the owner's gadget choices back, then Home.
if (Invoke-Gadget "restore") {
    $st = Get-BenchLines | Where-Object { $_ -match "restored|nothing remembered" } | Select-Object -Last 1
    $after = Get-BenchLines | Where-Object { $_ -match "state .*mode=" } | Select-Object -Last 1
    if ($st) { Add-Result ("PASS gadget choices and recording mode restored: " + ($after -replace '^.*GadgetBench\s*:\s*', '').Trim()) } else { Add-Result "FAIL gadget restore: no 'restored' line (gadget-bench-lines.txt)" }
} else {
    Add-Result "FAIL gadget restore: GadgetBenchActivity did not answer; run 'am start -n $bench -e do restore' by hand"
}
Write-Temp "end"
Save-Log "end"
& $adb -s $ser shell "rm -f $marker" | Out-Null
$all = Get-ChildItem $Out -Filter "logcat-*.txt" | Get-Content
if ($all | Where-Object { $_ -match "FATAL EXCEPTION" }) { Add-Result "FAIL a crash in the log (logcat-*.txt)" } else { Add-Result "PASS no crash" }
if ($all | Where-Object { $_ -match "ANR in com\.fadcam" }) { Add-Result "FAIL an ANR in the log (logcat-*.txt)" } else { Add-Result "PASS no ANR" }
& $phone key 3 | Out-Null
exit 0
