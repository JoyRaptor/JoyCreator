param([string]$Out)
# BOT4-a (re-run of 300, button finder fixed): phone look at Joybot's new reach: Take-me-there routes (Smart Detection, Remote), recipes help + chip, naming drawer,
# Capture screen + Joybot status question. Note 9 only (1080x2220). LOOK lines are for a person's eyes; PASS only where focus can prove it.
# Safety: every tap/type is preceded by a check that Joy Creator has focus (no Google/account/system window); rooms are opened with the
# debug RoomDoor (am start), never Back from a main screen, never monkey, no rotation change, no uninstall/clear data.
# Nothing is created, renamed or deleted: Studio is only opened on an existing project whose name contains "Agent overlap", and only looked at (nothing typed, nothing saved).
# Recording is never started (no start/record words are typed; the Capture screen is only looked at).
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
function Tap-Double([int]$x, [int]$y, [string]$step) {
  # a double-tap (two taps 0.12 s apart in ONE device shell) opens a clip's drawer; never a drag or hold (a hold picks a bar up)
  Assert-InApp $step
  & $ph shell-write "input tap $x $y & sleep 0.12; input tap $x $y" | Out-Null
  Start-Sleep -Seconds 3
}
function Reset-App {
  # a door call made while the app is already open on another room only brings that room forward: go Home and stop the app first
  # (the Note 9 is the sandbox phone; nothing is created or deleted by this)
  & $ph key KEYCODE_HOME | Out-Null
  Start-Sleep -Seconds 2
  & $ph shell-write am force-stop $pkg | Out-Null
  Start-Sleep -Seconds 2
}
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

# ---- A. routes: the help answer carries Take me there, and it opens the right screen ----
$routes = @(
  @{ tag = 'a1-smart-detection'; ask = 'where is smart detection'; what = 'Smart Detection screen (the lobby Detect door)' },
  @{ tag = 'a2-remote';          ask = 'how do I watch my phone camera from my computer'; what = 'Remote Studio (lobby Remote tab)' }
)
foreach ($r in $routes) {
  Reset-App
  Open-Room 'joybot-chat' @() 9
  $null = Save-Shot "$($r.tag)-0-chat"
  if (-not (Ask-Joybot $r.ask $r.tag)) { continue }
  Start-Sleep -Seconds 7
  $pa = Save-Shot "$($r.tag)-1-answer"
  Add-Result "LOOK $($r.tag): $($r.tag)-1-answer.png (the answer to '$($r.ask)' with a Take me there button below it)"
  $pill = Find-Cluster $pa 'pill' 40 420 300 1110 'lowest'   # the LOWEST pill above the keyboard = the one under the latest answer
  if ($null -eq $pill) { Add-Result "FAIL $($r.tag): no Take me there button found by colour under the answer; not tapped"; continue }
  Tap-At $pill.X $pill.Y "tapping Take me there ($($r.tag))"
  Start-Sleep -Seconds 4
  $null = Save-Shot "$($r.tag)-2-after-take-me-there"
  $f = Get-Focus
  if ($f -match 'MainActivity') { Add-Result "PASS $($r.tag): Take me there left the chat and a main screen is in front ($f)" } else { Add-Result "FAIL $($r.tag): Take me there did not land on the main screen; focus: $f" }
  Add-Result "LOOK $($r.tag): $($r.tag)-2-after-take-me-there.png (must be the $($r.what))"
}

# ---- B. recipes: help answer, and whether the My recipes chip is on offer ----
Reset-App
Open-Room 'joybot-chat' @() 9
if (Ask-Joybot 'how do recipes work' 'b-recipes') {
  Start-Sleep -Seconds 7
  $null = Save-Shot 'b-recipes-answer'
  Add-Result 'LOOK b-recipes-answer: b-recipes-answer.png (the recipes help answer; the chip row above the text box shows My recipes only when a recipe is saved)'
  Add-Result 'LOOK recipes trigger: the For new recordings switch lives on each recipe row under My recipes; it was NOT tapped here (it would edit a saved recipe file), so only the row/chip existence can be read from the shots'
}

# ---- C. naming: an existing project's (Agent overlap) clip drawer (looked at only; no name typed, nothing saved) ----
Reset-App
Open-Room 'studio' @('--es', 'project', 'Agent overlap') 12
$f = Get-Focus
if ($f -notmatch 'FaditorEditorActivity') {
  Add-Result "LOOK naming: Studio did not open (no existing project named like "Agent overlap" on this phone, or the door refused); focus: $f. Nothing was created."
  $null = Save-Shot 'c-naming-no-test-project'
} else {
  $null = Save-Shot 'c-naming-1-studio'
  Tap-Double 800 1875 'double-tapping the main-strip clip to open its drawer'
  $null = Save-Shot 'c-naming-2-clip-drawer'
  Add-Result 'LOOK naming: c-naming-1-studio.png (strip: a name chip shows only on a named clip) and c-naming-2-clip-drawer.png (the drawer header should be a name box with a rename control; judge by eye whether the drawer opened on a clip)'
}

# ---- D. Capture: the screen, and a status question to Joybot (no recording is started) ----
Reset-App
Open-Room 'capture' @() 8
$null = Save-Shot 'd-capture-1-screen'
Add-Result 'LOOK capture: d-capture-1-screen.png (Capture tab with its Joybot button; NOT started, nothing filmed)'
Reset-App
Open-Room 'joybot-chat' @() 9
if (Ask-Joybot 'is Capture running' 'd-capture-status') {
  Start-Sleep -Seconds 30
  $null = Save-Shot 'd-capture-2-status-answer'
  Add-Result 'LOOK capture status: d-capture-2-status-answer.png (needs the connected AI: expect "not recording"; if the chat asks to connect an account nothing was tapped)'
}

& $ph adb shell "logcat -d -t 600" | Out-File (Join-Path $Out 'logcat.txt') -Encoding utf8
if (Select-String -Path (Join-Path $Out 'logcat.txt') -Pattern 'FATAL EXCEPTION' -Quiet) { Add-Result 'FAIL a crash is in logcat.txt' } else { Add-Result 'PASS no crash in the last 600 log lines' }
if ((Get-Focus) -match [regex]::Escape($pkg)) { & $ph key KEYCODE_HOME | Out-Null }
exit 0



