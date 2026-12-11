param([string]$Out)
# REM-overlay phone look (idle only): the floating helper bar's shared record button and the webcam bubble's camera icons. Note 9 layout.
# NOT done here, on purpose: starting a take. The system screen-capture consent window is a system prompt this script never taps; the
# recording-state look (stop tile, pause tile) and a real take stay for the owner. Nothing is recorded.
# Needs the overlay permission to be already allowed for the app (read only here; never granted by this script). Without it: LOOK line, stop.
# Safety: no monkey, no rotation change, no uninstall/clear data, no appops/settings change.
$ErrorActionPreference = 'Continue'
$ph  = 'C:\+Projects\JoyCreator\tools\phone.ps1'
$apk = 'C:\Temp\phone-queue\apks\bot4a-prvb-53147623c-arm64.apk'
$pkg = 'com.fadcam.beta'
$door = "$pkg/com.fadcam.ui.RoomDoorActivity"
$res = Join-Path $Out 'result.txt'
New-Item -ItemType Directory -Force $Out | Out-Null
Set-Content -Path $res -Value @() -Encoding utf8
Add-Type -AssemblyName System.Drawing
function Add-Result([string]$l) { Add-Content -Path $res -Value $l -Encoding utf8 }
function Save-Shot([string]$name) { $p = Join-Path $Out "$name.png"; & $ph shot $p | Out-Null; return $p }
function Get-Focus {
  for ($i = 0; $i -lt 5; $i++) {
    $f = ((& $ph adb shell "dumpsys window | grep mCurrentFocus") -join ' ').Trim()
    if ($f -and $f -notmatch 'mCurrentFocus=null') { return $f }
    Start-Sleep -Seconds 1
  }
  return "$f"
}
function Stop-Run([string]$why) {
  $f = Get-Focus
  Add-Result "FAIL ${why} | focus: $f"
  try { Save-Shot 'stopped-here' | Out-Null } catch {}
  exit 0
}
function Assert-InApp([string]$step) {
  $f = Get-Focus
  if ($f -notmatch [regex]::Escape($pkg)) { Stop-Run "focus is not Joy Creator before $step" }
  if ($f -match 'google|gms|permissioncontroller|accounts|systemui') { Stop-Run "a system or account window has focus before $step" }
}
function Tap-At([int]$x, [int]$y, [string]$step) { Assert-InApp $step; & $ph tap $x $y | Out-Null; Start-Sleep -Seconds 3 }
function Open-Room([string]$room, [string[]]$extra = @(), [int]$wait = 8) {
  $a = @('am', 'start', '-W', '-n', $door, '-e', 'room', $room) + $extra
  & $ph shell-write @a | Out-Null
  Start-Sleep -Seconds $wait
  Assert-InApp "looking at room $room"
}
function Test-Mint([System.Drawing.Color]$c)  { return ($c.G -gt 225 -and $c.R -lt 90 -and $c.B -gt 150 -and $c.B -lt 215) }   # Joybot send button
function Test-Pill([System.Drawing.Color]$c)  { return ($c.R -ge 36 -and $c.R -le 40 -and $c.G -ge 36 -and $c.G -le 40 -and $c.B -ge 44 -and $c.B -le 48) }     # grey Take me there pill under an answer (38,38,46); the greeting's pink one and the user bubble (38,38,38) do not match
function Find-Cluster([string]$png, [string]$kind, [int]$x0, [int]$x1, [int]$y0, [int]$y1, [string]$pick) {
  # centre of the matching colour cluster: pick = 'lowest' or 'highest' (by y); needs >= 120 matching pixels
  $b = New-Object System.Drawing.Bitmap $png
  try {
    $pts = New-Object System.Collections.Generic.List[object]
    for ($y = $y0; $y -lt [Math]::Min($y1, $b.Height); $y += 2) {
      for ($x = $x0; $x -lt [Math]::Min($x1, $b.Width); $x += 2) {
        $c = $b.GetPixel($x, $y)
        $m = if ($kind -eq 'mint') { Test-Mint $c } else { Test-Pill $c }
        if ($m) { $pts.Add(@($x, $y)) }
      }
    }
    if ($pts.Count -lt 30) { return $null }   # 30 samples at step 2 = 120 pixels
    if ($kind -eq 'pill') {   # keep only rows that are mostly pill (a button is a solid block; blurred background text is speckle)
      $rowN = @{}; foreach ($p in $pts) { $rowN[$p[1]] = 1 + [int]$rowN[$p[1]] }
      $pts = New-Object System.Collections.Generic.List[object] (,@($pts | Where-Object { $rowN[$_[1]] -ge 25 }))
      if ($pts.Count -lt 30) { return $null }
    }
    $ys = $pts | ForEach-Object { $_[1] }
    $edge = if ($pick -eq 'lowest') { ($ys | Measure-Object -Maximum).Maximum } else { ($ys | Measure-Object -Minimum).Minimum }
    $near = @($pts | Where-Object { [Math]::Abs($_[1] - $edge) -le 50 })
    if ($near.Count -lt 8) { return $null }
    $cx = [int](($near | ForEach-Object { $_[0] } | Measure-Object -Average).Average)
    $cy = [int](($near | ForEach-Object { $_[1] } | Measure-Object -Average).Average)
    return [pscustomobject]@{ X = $cx; Y = $cy }
  } finally { $b.Dispose() }
}

# Type a question into Joybot's chat and send it. Returns $true when a send button was found and tapped.
function Ask-Joybot([string]$words, [string]$tag) {
  Tap-At 230 2127 "tapping Joybot's text box ($tag)"
  Assert-InApp "typing ($tag)"
  & $ph text $words | Out-Null
  Start-Sleep -Seconds 2
  $p = Save-Shot "$tag-typed"
  $send = Find-Cluster $p 'mint' 900 1080 1000 2220 'lowest'
  if ($null -eq $send) { Add-Result "FAIL ${tag}: the send button was not found by colour (see $tag-typed.png); nothing sent"; return $false }
  Tap-At $send.X $send.Y "sending ($tag)"
  return $true
}

& $ph holds; if ($LASTEXITCODE -ne 0) { Add-Result 'FAIL the queue does not hold the phone'; exit 0 }
if (-not (Test-Path $apk)) { Add-Result "FAIL APK missing: $apk"; exit 0 }
& $ph install $apk *> (Join-Path $Out 'install.log')
if (-not (Select-String -Path (Join-Path $Out 'install.log') -Pattern 'Success' -Quiet)) { Add-Result 'FAIL install did not report Success'; exit 0 }
$sz = ((& $ph adb shell "wm size") -join "`n")
$m = [regex]::Match($sz, 'Override size:\s*(\d+)x(\d+)'); if (-not $m.Success) { $m = [regex]::Match($sz, 'Physical size:\s*(\d+)x(\d+)') }
$W = if ($m.Success) { [int]$m.Groups[1].Value } else { 0 }; $H = if ($m.Success) { [int]$m.Groups[2].Value } else { 0 }
if ($W -ne 1080 -or $H -ne 2220) { Add-Result "FAIL this is not the Note 9 layout (screen ${W}x${H}); the coordinates here are for 1080x2220"; exit 0 }
Add-Result "LOOK device screen ${W}x${H}, build joy-creator 53147623c"
& $ph adb shell "logcat -c" | Out-Null

$ops = ((& $ph adb shell "appops get $pkg SYSTEM_ALERT_WINDOW") -join ' ')
Add-Result "LOOK overlay permission state (read only): $ops"
if ($ops -notmatch 'allow') { Add-Result 'LOOK the overlay permission is not allowed for Joy Creator on this device; the helper bar cannot show. Nothing changed. Needs the owner to allow it once, or an emulator run.'; exit 0 }
& $ph shell-write am start-foreground-service -n "$pkg/com.fadcam.fadrec.ui.AnnotationService" | Out-Null
Start-Sleep -Seconds 8
$null = Save-Shot '01-helper-arrow'
Add-Result 'LOOK helper arrow on the right edge: 01-helper-arrow.png'
# the arrow sits on the right edge, 60% down; a tap opens the bar (overlay window: the app focus check does not apply, but a system window in front stops us)
$f = Get-Focus
if ($f -match 'google|gms|permissioncontroller|accounts') { Stop-Run 'a system or account window has focus before opening the helper bar' }
& $ph tap 1064 1332 | Out-Null
Start-Sleep -Seconds 3
$null = Save-Shot '02-helper-bar-idle'
Add-Result 'LOOK the bar''s record control: the shared round record button (Joybot punched out of a circle), not a green Ready to capture screen tile: 02-helper-bar-idle.png (the arrow y is 60% of 2220 = 1332 here; if the bar did not open, 01-helper-arrow.png shows where the arrow is)'
& $ph tap 1064 1332 | Out-Null
Start-Sleep -Seconds 2
& $ph shell-write am start-foreground-service -n "$pkg/com.fadcam.fadrec.ui.FloatingWebcamService" | Out-Null
Start-Sleep -Seconds 8
$null = Save-Shot '03-webcam-bubble'
Add-Result 'LOOK webcam bubble: 03-webcam-bubble.png (the bubble''s camera icons are shown after tapping it; not tapped here, so only the bubble itself)'
# stop both helpers again (our own services), leave the phone on Home
& $ph shell-write am stopservice -n "$pkg/com.fadcam.fadrec.ui.FloatingWebcamService" | Out-Null
& $ph shell-write am stopservice -n "$pkg/com.fadcam.fadrec.ui.AnnotationService" | Out-Null
& $ph adb shell "logcat -d -t 600" | Out-File (Join-Path $Out 'logcat.txt') -Encoding utf8
if (Select-String -Path (Join-Path $Out 'logcat.txt') -Pattern 'FATAL EXCEPTION' -Quiet) { Add-Result 'FAIL a crash is in logcat.txt' } else { Add-Result 'PASS no crash in the last 600 log lines' }
& $ph key KEYCODE_HOME | Out-Null
exit 0