param([string]$Out)
# VL-f R1 (VisLab roadmap owed row "R1 audit (needs a recording + his Start now)"; audit tasks/audits/2026-10-18/
# recorder.md R1), scripted-finger worker 2026-12-10. Any Android 10+ device with the precondition below.
#
# What R1 is: with a SCREEN recording running, tapping the floating visualiser's speaker ("hear the phone") used to ask
# Android for a second screen capture, and Android then ended the recording. The fix (VisOverlayService
# .togglePhoneAudio, OverlaySound.recordingRuns) keeps hearing the recording and asks for nothing. The recording that
# matters is the screen recorder's (MediaProjection): a camera recording is not heard by the visualiser and cannot
# show R1 (RecordingTap is fed only by ScreenRecordingPipeline), so this entry starts a screen recording.
#
# PRECONDITION, read only: Android lets this app capture the screen without asking (app-op PROJECT_MEDIA = allow).
# Otherwise Android shows its own "Start now" dialog, a system prompt this queue never taps: the entry then FAILs
# plainly at the start and touches nothing. Allowing it is the owner's call (a security setting); this script never
# changes it. The overlay permission ("Appear on top") and the microphone permission are read the same way.
#
# Steps: screen recording started through the recorder's own start (debug-exported TransparentPermissionActivity,
# startHere); floating visualiser on in its box (debug VisOverlayBenchActivity); a scripted finger taps the box (the
# controls come up) and then the speaker; 10 s later the recording is stopped the way the recorder's Stop does.
# PASS: no capture dialog came up after the speaker tap; the recording service was still running 10 s later with no
# "MediaProjection stopped externally"; the saved file is as long as the run. LOOK: what the controls say it hears.
# Leaves one short screen recording of the test in the recorder's folder.
$ErrorActionPreference = "Continue"
$phone = "C:\+Projects\JoyCreator\tools\phone.ps1"
$apk   = "__APK__"
$adb   = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
$pkg   = "com.fadcam.beta"
$bench = "$pkg/com.fadcam.vislab.overlay.VisOverlayBenchActivity"
$tail  = "(scripted finger: owner feel-check still owed)"
New-Item -ItemType Directory -Force $Out | Out-Null
$result = Join-Path $Out "result.txt"
Set-Content -Path $result -Value @() -Encoding utf8
function Add-Result([string]$s) { Add-Content -Path $result -Value $s -Encoding utf8 }
function Add-Gesture([string]$s) { Add-Result "$s $tail" }
function Write-Temp([string]$tag) {
    $b = (& $adb -s $ser shell "dumpsys battery | grep temperature") -join " "
    Add-Content (Join-Path $Out "temperatures.txt") ("{0} {1} battery[{2}]" -f (Get-Date -Format "HH:mm:ss"), $tag, $b.Trim())
}
function Get-Focus { return ((& $adb -s $ser shell "dumpsys window | grep mCurrentFocus") -join " ") }
function Test-ForeignFocus { return ((Get-Focus) -match "com\.google|gms|permissioncontroller|systemui|packageinstaller") }
function Test-ConsentShown {
    $a = (& $adb -s $ser shell "dumpsys activity activities | grep -E 'PhoneAudioConsent|MediaProjectionPermission|ScreenCapture'") -join " "
    return (($a -match 'PhoneAudioConsent|MediaProjectionPermission') -or (Test-ForeignFocus))
}
function Test-RecorderRunning {
    $s = (& $adb -s $ser shell "dumpsys activity services $pkg/com.fadcam.fadrec.services.ScreenRecordingService") -join " "
    return ($s -match 'ServiceRecord')
}
function Get-BenchWhere {
    $before = @(& $adb -s $ser logcat -d -s VisOverlayBench:* | Where-Object { $_ -match 'where ' }).Count
    & $phone shell-write "am start -n $bench -e do where" *>> (Join-Path $Out "bench-starts.txt")
    for ($i = 0; $i -lt 15; $i++) {
        Start-Sleep -Milliseconds 700
        $l = @(& $adb -s $ser logcat -d -s VisOverlayBench:* | Where-Object { $_ -match 'where ' })
        if ($l.Count -gt $before) { $last = $l[$l.Count - 1]; Add-Content (Join-Path $Out "bench-lines.txt") $last; return "$last" }
    }
    return ""
}
function ConvertTo-Rect([string]$s) {
    if ($s -match '\[(-?\d+),(-?\d+),(-?\d+),(-?\d+)\]') { return @([int]$Matches[1], [int]$Matches[2], [int]$Matches[3], [int]$Matches[4]) }
    return $null
}
function Send-Tap([double]$x, [double]$y, [string]$label) {
    # a finger's tap: down, one tiny move under the slop, up, all inside 250 ms where the device allows
    $xi = [int][math]::Round($x); $yi = [int][math]::Round($y)
    $cmd = "input motionevent DOWN $xi $yi; input motionevent MOVE $($xi + 1) $yi; input motionevent UP $($xi + 1) $yi"
    Add-Content (Join-Path $Out "gestures.txt") ("{0} {1}: {2}" -f (Get-Date -Format "HH:mm:ss.fff"), $label, $cmd)
    $o = (& $phone shell-write $cmd 2>&1 | Out-String).Trim()
    if ($o) { Add-Content (Join-Path $Out "gestures.txt") $o }
    return -not ($o -match 'Error|Usage|Unknown|REFUSED|Exception')
}
function Stop-All {
    & $phone shell-write "am start -n $bench -e do stoprec" *>> (Join-Path $Out "bench-starts.txt")
    Start-Sleep 3
    & $phone shell-write "am start -n $bench -e do stop" *>> (Join-Path $Out "bench-starts.txt")
    Start-Sleep 2
}

# ---- setup ----------------------------------------------------------------------------------------------------
& $phone holds *> (Join-Path $Out "holds.txt")
if ($LASTEXITCODE -ne 0) { Add-Result "FAIL setup: the queue does not hold the phone (holds.txt)"; exit 0 }
$ser = "$(& $phone serial | Select-Object -Last 1)".Trim()
if (-not $ser -or $ser -match "not-attached") { Add-Result "FAIL setup: device not attached"; exit 0 }
if (-not (Test-Path $apk)) { Add-Result "FAIL setup: APK missing $apk"; exit 0 }
if (Test-ForeignFocus) { Add-Result "FAIL setup: a system or account window has focus; nothing touched"; exit 0 }
$sdk = [int]("$(& $adb -s $ser shell getprop ro.build.version.sdk)".Trim())
if ($sdk -lt 29) { Add-Result "FAIL setup: Android SDK $sdk (R1's path and 'input motionevent' need Android 10+)"; exit 0 }
Add-Content (Join-Path $Out "device.txt") ("sdk=$sdk " + ((& $adb -s $ser shell wm size) -join " "))
& $phone key 3 | Out-Null
Start-Sleep 2
& $phone install $apk *> (Join-Path $Out "install-app.txt")
if (-not ((Get-Content (Join-Path $Out "install-app.txt") -Raw) -match "Success")) { Add-Result "FAIL setup: install did not report Success"; exit 0 }
Add-Result "PASS install"

# ---- preconditions (read only; nothing is granted or changed) -------------------------------------------------
$proj = ((& $adb -s $ser shell appops get $pkg PROJECT_MEDIA) -join " ").Trim()
$overlay = ((& $adb -s $ser shell appops get $pkg SYSTEM_ALERT_WINDOW) -join " ").Trim()
$mic = (& $adb -s $ser shell "dumpsys package $pkg | grep 'android.permission.RECORD_AUDIO: granted'") -join " "
Add-Content (Join-Path $Out "preconditions.txt") "PROJECT_MEDIA: $proj`nSYSTEM_ALERT_WINDOW: $overlay`nRECORD_AUDIO: $mic"
$blocked = $false
if ($proj -notmatch 'allow') {
    Add-Gesture ("FAIL R1 precondition: Android would ask 'Start now' before a screen recording (PROJECT_MEDIA: '" + $proj + "'). That is a system dialog this queue never taps, so no recording was started. Owed: the owner either taps Start now himself, or decides to let the app capture the screen without asking, then re-queue")
    $blocked = $true
}
if ($overlay -notmatch 'allow') { Add-Gesture "FAIL R1 precondition: the app may not draw over other apps ('Appear on top' off: '$overlay'); the floating visualiser cannot show"; $blocked = $true }
if ($mic -notmatch 'granted=true') { Add-Gesture "FAIL R1 precondition: microphone permission not granted to $pkg; no prompt was tapped"; $blocked = $true }
if ($blocked) { & $phone key 3 | Out-Null; exit 0 }
Add-Result "PASS preconditions: screen capture allowed without asking, overlay and microphone granted (preconditions.txt)"
& $adb -s $ser logcat -c
Write-Temp "start"

# ---- a screen recording, the recorder's own way -------------------------------------------------------------------
$t0 = Get-Date
& $phone shell-write "am start -n $pkg/com.fadcam.fadrec.ui.TransparentPermissionActivity --ez startHere true" *>> (Join-Path $Out "bench-starts.txt")
Start-Sleep 5
if (Test-ForeignFocus) {
    & $phone shot (Join-Path $Out "r1-0-system-dialog.png") | Out-Null
    & $phone key 4 | Out-Null        # Back = decline; the dialog is never accepted
    Add-Gesture "FAIL R1: Android showed a capture dialog although PROJECT_MEDIA reads allow; declined with Back, nothing accepted (r1-0-system-dialog.png)"
    & $phone key 3 | Out-Null; exit 0
}
if (-not (Test-RecorderRunning)) {
    & $adb -s $ser logcat -d | Set-Content (Join-Path $Out "logcat-no-recording.txt")
    Add-Gesture "FAIL R1: the screen recording did not start (no ScreenRecordingService; logcat-no-recording.txt)"
    & $phone key 3 | Out-Null; exit 0
}
Add-Result "PASS screen recording started (ScreenRecordingService running)"

# ---- the floating visualiser, then the speaker --------------------------------------------------------------------
& $phone shell-write "am start -n $bench -e do start --ez full false" *>> (Join-Path $Out "bench-starts.txt")
Start-Sleep 5
$w = Get-BenchWhere
$box = if ($w -match 'box=\[') { ConvertTo-Rect (($w -split 'box=')[1]) } else { $null }
if ($null -eq $box) {
    Add-Gesture "FAIL R1: the floating visualiser did not report its box ('$w')"
    Stop-All; & $phone key 3 | Out-Null; exit 0
}
# a tap on the box shows the controls (they tuck away after 6 s, so the speaker is tapped straight after)
Send-Tap (($box[0] + $box[2]) / 2.0) ($box[1] + ($box[3] - $box[1]) * 0.35) "box tap" | Out-Null
Start-Sleep -Milliseconds 800
$w = Get-BenchWhere
$speaker = if ($w -match 'speaker=\[') { ConvertTo-Rect (($w -split 'speaker=')[1]) } else { $null }
$hears = if ($w -match "hears='([^']*)'") { $Matches[1] } else { "?" }
& $phone shot (Join-Path $Out "r1-1-controls.png") | Out-Null
if ($null -eq $speaker -or $w -notmatch 'speakerShown=true') {
    Add-Gesture "FAIL R1: the speaker button was not on screen after tapping the box ('$w'; r1-1-controls.png)"
    Stop-All; & $phone key 3 | Out-Null; exit 0
}
$tapAt = Get-Date
$ok = Send-Tap (($speaker[0] + $speaker[2]) / 2.0) (($speaker[1] + $speaker[3]) / 2.0) "speaker tap"
Start-Sleep -Milliseconds 1500
& $phone shot (Join-Path $Out "r1-2-after-speaker.png") | Out-Null
$asked = Test-ConsentShown
Add-Content (Join-Path $Out "focus.txt") ("after speaker: " + (Get-Focus))
if (-not $ok) {
    Add-Gesture "FAIL R1 speaker tap: adb input refused the motion events (gestures.txt)"
} elseif ($asked) {
    & $phone key 4 | Out-Null        # decline it, so the recording is not ended by our test
    Add-Gesture "FAIL R1 speaker during a screen recording: a capture dialog came up (the old fault: accepting it ends the recording); declined with Back (r1-2-after-speaker.png, focus.txt)"
} else {
    Add-Gesture "PASS R1 speaker during a screen recording: no second capture dialog came up (r1-2-after-speaker.png, focus.txt)"
}
Add-Gesture "LOOK R1 what the visualiser hears, as its controls say: '$hears' (should read as the recording; r1-1-controls.png)"

# ---- the recording must live on ----------------------------------------------------------------------------------
Start-Sleep 10
$running = Test-RecorderRunning
$log = & $adb -s $ser logcat -d
$stoppedEarly = @($log | Where-Object { $_ -match 'MediaProjection stopped externally|handleStopRecording' })
if ($running -and $stoppedEarly.Count -eq 0) {
    Add-Gesture "PASS R1 recording survived the speaker tap: still running 10 s later, no 'MediaProjection stopped externally'"
} else {
    Add-Gesture ("FAIL R1 recording after the speaker tap: running=$running; " + (($stoppedEarly | Select-Object -First 2) -join ' | '))
}
$stopAt = Get-Date
Stop-All
Start-Sleep 5
$log = & $adb -s $ser logcat -d
$log | Set-Content (Join-Path $Out "logcat.txt")
Write-Temp "end"

# ---- the saved file ---------------------------------------------------------------------------------------------
$runS = ($stopAt - $t0).TotalSeconds
$afterTapS = ($stopAt - $tapAt).TotalSeconds
$internal = $log | Where-Object { $_ -match 'Output file \(internal\): (\S+)' } | Select-Object -Last 1
$saf = $log | Where-Object { $_ -match 'SAF output file created: (\S+)' } | Select-Object -Last 1
if ($internal -match 'Output file \(internal\): (\S+)') {
    $path = $Matches[1]
    $local = Join-Path $Out "r1-recording.mp4"
    & $adb -s $ser pull $path $local *> (Join-Path $Out "pull.txt")
    $dur = -1.0
    if ((Test-Path $local) -and (Get-Command ffprobe -ErrorAction SilentlyContinue)) {
        $d = (& ffprobe -v error -show_entries format=duration -of default=nw=1:nk=1 $local 2>$null | Select-Object -First 1)
        if ("$d".Trim() -match '^[\d.]+$') { $dur = [double]"$d".Trim() }
    }
    if ($dur -gt 0) {
        $line = ("saved recording {0:N1} s long; the run from start to stop was {1:N1} s, {2:N1} s of it after the speaker tap" -f $dur, $runS, $afterTapS)
        if ($dur -ge $runS - 4) { Add-Gesture "PASS R1 $line" } else { Add-Gesture "FAIL R1 $line (cut short)" }
    } else {
        $sz = if (Test-Path $local) { (Get-Item $local).Length } else { -1 }
        Add-Gesture ("LOOK R1 saved recording: r1-recording.mp4 ({0} bytes; no ffprobe on this PC to read its length; it should run ~{1:N0} s)" -f $sz, $runS)
    }
} elseif ($saf -match 'SAF output file created: (\S+)') {
    Add-Gesture ("LOOK R1 saved recording went to the chosen folder (" + $Matches[1] + "); it should run ~" + [math]::Round($runS) + " s")
} else {
    Add-Gesture "LOOK R1 saved recording: its path was not in the log (logcat.txt)"
}
if ($log | Where-Object { $_ -match "FATAL EXCEPTION" }) { Add-Result "FAIL a crash in the log (logcat.txt)" } else { Add-Result "PASS no crash" }
Add-Result "LOOK one short screen recording of this test is left in the recorder's folder"
& $phone key 3 | Out-Null
exit 0
