param([string]$Out)
# ANI-a (card tasks/jobs/ANI-1_puppets_and_sprites.md, "Live swing take, tape drags, bone tap, replay of a moved keyed
# pin"), scripted-finger worker 2026-12-10. Any device (pending-any\): every place on screen is read from the app at run
# time, nothing is a fixed coordinate.
#
# Setup (not under test): the debug-only PuppetFingerProbe makes a NEW project "TEST scripted finger puppet (agent)"
# (left in place, clearly named; no other project is opened or touched): one figure picture, 20 s, a rig of three pins
# (Hip pinned, Chest, Hand) and two bones Hip-Chest-Hand; the script opens it through the debug room door. It also reports where the picture, the
# badge, the pins, the bones, the helper strip, the play button and the puppet tape's marks are on screen (uiautomator
# cannot read Studio: Joybot always animates), puts the playhead where a step needs it, and flips the rig's "record when
# I touch a pin" (the drawer's Recording switch) between steps.
#
# Under test, all with adb input standing in for a finger (input motionevent DOWN/MOVE/UP, Android 10+):
#  1. LIVE SWING TAKE: Hand pin held and swung in a smooth arc round the Chest, 30 MOVE steps aimed at ~2 s, with record
#     on. PASS: Studio logs "Puppet take A..Bms" spanning >= 400 ms and the Hand pin has >= 3 keys.
#  2. TAPE DRAGS on the take's bar in the layer row: the middle slid right ~0.5 s (PASS: first and last key both moved
#     by 50-150% of the slide), then the right cap stretched right (PASS: last key later by >= 100 ms, first key held).
#     Since 12-11 thinning never splits a take past the tape's run gap, so the live take itself is the bar (1016
#     showed a default swing thinned to loose keys). If no bar with a free middle shows anyway, a second take of the
#     same arc is streamed through the app's own touch path at 60 ms a point from 3 s (probe 'stream'); the drags stay
#     adb input, and the keys measured are the bar's own, not the whole track's.
#  3. BONE TAP on the Hip-Chest bone's shaft, clear of both pins (a real finger's tap: down, two tiny moves under the
#     drag slop, up). PASS: the probe reads that bone as selected.
#  4. MOVED KEYED PIN, REPLAYED: record off, playhead 1.5 s after the take, Hand dragged up and in (it keys at the
#     playhead because a track exists); playhead to 0, play tapped; the Hand's place sampled every 150 ms and the
#     screen shot four times during the replay. PASS: at the moved key's time the Hand is where it was dropped
#     (within 35% of the drag or 45 px) and it travelled >= 30 px during the replay.
# The Puppet drawer opens over the picture once the pins are up (run 1003: the bone tap hit its Depth slider), so it is
# folded to its header first (a tap on its open tab; the probe folds it only when that pill is not reachable), positions
# are read again after that, and EVERY gesture point is hit-tested by the probe first: a picture point must reach the pin
# surface (PuppetOverlayView, below the drawer's edge) before any other view, a tape point the timeline. A point that
# would land on anything else is refused, and the step FAILs naming the view in the way rather than touching it.
# Every gesture line ends "(scripted finger: owner feel-check still owed)": adb input has no pressure, size or the
# jitter of a thumb, so how it FEELS stays the owner's call.
$ErrorActionPreference = "Continue"
$phone = "C:\+Projects\JoyCreator\tools\phone.ps1"
$apk   = "__APK__"
$adb   = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
$pkg   = "com.fadcam.beta"
$probe = "$pkg/com.fadcam.ui.faditor.puppet.PuppetFingerProbe"
$tail  = "(scripted finger: owner feel-check still owed)"
New-Item -ItemType Directory -Force $Out | Out-Null
$result = Join-Path $Out "result.txt"
Set-Content -Path $result -Value @() -Encoding utf8
function Add-Result([string]$s) { Add-Content -Path $result -Value $s -Encoding utf8 }
function Add-Gesture([string]$s) { Add-Result "$s $tail" }
function Write-Temp([string]$tag) {
    $b = (& $adb -s $ser shell "dumpsys battery | grep temperature") -join " "
    $c = (& $adb -s $ser shell "cat /sys/class/thermal/thermal_zone0/temp 2>/dev/null") -join " "
    Add-Content (Join-Path $Out "temperatures.txt") ("{0} {1} battery[{2}] chip0[{3}]" -f (Get-Date -Format "HH:mm:ss"), $tag, $b.Trim(), $c.Trim())
}
$script:logPart = 0
function Save-Log([string]$phase) {
    $script:logPart++
    & $adb -s $ser logcat -d | Set-Content (Join-Path $Out ("logcat-{0:D2}-{1}.txt" -f $script:logPart, $phase))
    & $adb -s $ser logcat -c
}
function Test-ForeignFocus {
    $f = (& $adb -s $ser shell "dumpsys window | grep mCurrentFocus") -join " "
    return ($f -match "com\.google|gms|permissioncontroller|systemui|packageinstaller")
}
function Save-Shot([string]$name) { & $phone shot (Join-Path $Out $name) | Out-Null; return $name }

# ---- the probe ------------------------------------------------------------------------------------------------
function Get-PF {
    @(& $adb -s $ser logcat -d -s PuppetFinger:* | ForEach-Object { if ("$_" -match 'PuppetFinger\s*:\s*(PF .*)$') { $Matches[1] } })
}
function Invoke-PF([string]$what, [string]$extra = "", [string]$donePattern = '^PF state done', [int]$tries = 40) {
    $before = @(Get-PF).Count
    # Run 1004: the third send never reached the phone and nothing was logged; record each send's exit code and output,
    # and resend once halfway if no answer came (a broadcast the probe already answered is never resent).
    $send = { $o = (& $phone shell-write "am broadcast -n $probe -e do $what $extra" 2>&1 | Out-String).Trim()
              Add-Content (Join-Path $Out "probe-sends.txt") ("{0} {1} exit={2}: {3}" -f (Get-Date -Format "HH:mm:ss"), $what, $LASTEXITCODE, $o) }
    & $send
    for ($i = 0; $i -lt $tries; $i++) {
        if ($i -eq [int]($tries / 2) -and @(Get-PF).Count -le $before) { Add-Content (Join-Path $Out "probe-sends.txt") "resend $what (no answer yet)"; & $send }
        Start-Sleep -Milliseconds 700
        $all = @(Get-PF)
        if ($all.Count -gt $before) {
            $new = @($all | Select-Object -Skip $before)
            if (@($new | Where-Object { $_ -match $donePattern }).Count -gt 0) {
                Add-Content (Join-Path $Out "probe-lines.txt") ("---- {0} {1} {2}" -f (Get-Date -Format "HH:mm:ss"), $what, $extra)
                $new | Add-Content (Join-Path $Out "probe-lines.txt")
                return $new
            }
        }
    }
    Add-Content (Join-Path $Out "probe-lines.txt") "---- $what $extra : no answer"
    return @()
}
function ConvertTo-Rect([string]$s) {
    if ($s -match '\[(-?\d+),(-?\d+),(-?\d+),(-?\d+)\]') { return @([int]$Matches[1], [int]$Matches[2], [int]$Matches[3], [int]$Matches[4]) }
    return $null
}
function Get-State {
    $lines = Invoke-PF "state"
    $s = @{ front = "none"; pinsUp = $false; playing = $false; playhead = -1; selBone = -9; selPin = -9; pins = @(); bones = @();
            marks = @(); nkeys = 0; first = -1; last = -1; pinKeys = @{}; pinKeyTimes = @{}; picture = $null; badge = $null;
            badgeShown = $false; overlayBadge = $null; drawerBottom = 0; helper = $null; play = $null; density = 2.625;
            tapeRow = $null; markY = -1; lowY = -1; pxPerSecond = 0; drawer = $null; drawerShown = $false; drawerFolded = $false;
            drawerTab = $null; drawerTabHit = $false; raw = $lines }
    foreach ($l in $lines) {
        if ($l -match '^PF front=(\S+) window=\S+ pinsUp=(\w+) playing=(\w+) playhead=(-?\d+) record=(\w+) locked=(\w+) selPin=(-?\d+) selBone=(-?\d+) tool=(\S+) pins=(\d+) bones=(\d+)') {
            $s.front = $Matches[1]; $s.pinsUp = ($Matches[2] -eq "true"); $s.playing = ($Matches[3] -eq "true")
            $s.playhead = [long]$Matches[4]; $s.record = ($Matches[5] -eq "true"); $s.selPin = [int]$Matches[7]
            $s.selBone = [int]$Matches[8]; $s.tool = $Matches[9]
        } elseif ($l -match '^PF picture (\S+)') { $s.picture = ConvertTo-Rect $Matches[1] }
        elseif ($l -match '^PF badge (\S+) shown=(\w+)') { $s.badge = ConvertTo-Rect $Matches[1]; $s.badgeShown = ($Matches[2] -eq "true") }
        elseif ($l -match '^PF overlaybadge (\S+) drawerBottom=(-?\d+)') { $s.overlayBadge = ConvertTo-Rect $Matches[1]; $s.drawerBottom = [int]$Matches[2] }
        elseif ($l -match '^PF drawer (\S+) shown=(\w+) collapsed=(\w+) tab=(\S+) tabHit=(\w+)') {
            $s.drawer = ConvertTo-Rect $Matches[1]; $s.drawerShown = ($Matches[2] -eq "true"); $s.drawerFolded = ($Matches[3] -eq "true")
            $s.drawerTab = ConvertTo-Rect $Matches[4]; $s.drawerTabHit = ($Matches[5] -eq "true")
        }
        elseif ($l -match '^PF helper (\S+)') { $s.helper = ConvertTo-Rect $Matches[1] }
        elseif ($l -match '^PF play (\S+)') { $s.play = ConvertTo-Rect $Matches[1] }
        elseif ($l -match '^PF density ([\d.]+)') { $s.density = [double]$Matches[1] }
        elseif ($l -match '^PF pin (\d+) name=(\S+) type=(\S+) x=(-?\d+) y=(-?\d+)') {
            $s.pins += ,@{ i = [int]$Matches[1]; name = $Matches[2]; x = [double]$Matches[4]; y = [double]$Matches[5] }
        } elseif ($l -match '^PF bone (\d+) root=(\d+) tip=(\d+) mid=(-?\d+),(-?\d+)') {
            $s.bones += ,@{ i = [int]$Matches[1]; root = [int]$Matches[2]; tip = [int]$Matches[3]; x = [double]$Matches[4]; y = [double]$Matches[5] }
        } elseif ($l -match '^PF mesh=\w+ track keys=(\d+) first=(-?\d+) last=(-?\d+)') {
            $s.nkeys = [int]$Matches[1]; $s.first = [long]$Matches[2]; $s.last = [long]$Matches[3]
            foreach ($m in [regex]::Matches($l, 'pin(\d+)keys=(\d+)')) { $s.pinKeys[[int]$m.Groups[1].Value] = [int]$m.Groups[2].Value }
        } elseif ($l -match '^PF pinkeys (\d+): ?(.*)$') {
            $pkPin = [int]$Matches[1]; $pkList = $Matches[2]
            $s.pinKeyTimes[$pkPin] = @($pkList -split ',' | Where-Object { $_.Trim() -ne '' } | ForEach-Object { [long]$_ })
        } elseif ($l -match '^PF tape row (\S+) markY=(-?\d+) lowY=(-?\d+)') {
            $s.tapeRow = ConvertTo-Rect $Matches[1]; $s.markY = [int]$Matches[2]; $s.lowY = [int]$Matches[3]
        } elseif ($l -match '^PF tape pxPerSecond=([\d.\-]+)') { $s.pxPerSecond = [double]$Matches[1] }
        elseif ($l -match '^PF mark (\d+) bar=(\w+) from=(-?\d+) to=(-?\d+) count=(\d+) x0=(-?\d+) x1=(-?\d+) y=(-?\d+) bodyX=(-?\d+) bodyClear=(-?\d+)') {
            $s.marks += ,@{ i = [int]$Matches[1]; bar = ($Matches[2] -eq "true"); from = [long]$Matches[3]; to = [long]$Matches[4]
                            n = [int]$Matches[5]; x0 = [double]$Matches[6]; x1 = [double]$Matches[7]; y = [double]$Matches[8]
                            bodyX = [double]$Matches[9]; bodyClear = [double]$Matches[10] }
        }
    }
    return $s
}
function Get-Pin($s, [string]$name) { foreach ($p in $s.pins) { if ($p.name -eq $name) { return $p } }; return $null }
function Get-Mid($r) { if ($null -eq $r) { return $null }; return @((($r[0] + $r[2]) / 2.0), (($r[1] + $r[3]) / 2.0)) }
function Test-InRect($r, [double]$x, [double]$y, [double]$pad) {
    if ($null -eq $r) { return $false }
    return ($x -gt $r[0] - $pad -and $x -lt $r[2] + $pad -and $y -gt $r[1] - $pad -and $y -lt $r[3] + $pad)
}

# ---- the finger -----------------------------------------------------------------------------------------------
function Format-N([double]$v) { return $v.ToString("0.000", [Globalization.CultureInfo]::InvariantCulture) }
# points: @(x,y) pairs; the first is DOWN, the last is UP, the rest MOVE. stepSec: pause between events.
function Send-Gesture([object[]]$pts, [double]$stepSec, [string]$label) {
    $sb = New-Object System.Text.StringBuilder
    for ($i = 0; $i -lt $pts.Count; $i++) {
        $kind = if ($i -eq 0) { "DOWN" } elseif ($i -eq $pts.Count - 1) { "UP" } else { "MOVE" }
        $x = [int][math]::Round([double]$pts[$i][0]); $y = [int][math]::Round([double]$pts[$i][1])
        if ($i -gt 0 -and $stepSec -gt 0.0005) { [void]$sb.Append("sleep " + (Format-N $stepSec) + "; ") }
        [void]$sb.Append("input motionevent $kind $x $y; ")
    }
    $cmd = $sb.ToString().Trim().TrimEnd(';')
    Add-Content (Join-Path $Out "gestures.txt") ("---- {0} {1}`n{2}" -f (Get-Date -Format "HH:mm:ss.fff"), $label, $cmd)
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $o = (& $phone shell-write $cmd 2>&1 | Out-String).Trim()
    $sw.Stop()
    Add-Content (Join-Path $Out "gestures.txt") ("took {0:N2} s; output: {1}" -f $sw.Elapsed.TotalSeconds, $o)
    return @{ seconds = $sw.Elapsed.TotalSeconds; bad = ($o -match 'Error|Usage|Unknown|REFUSED|Exception|not found|focus lost'); out = $o }
}
function Get-Line([double]$x0, [double]$y0, [double]$x1, [double]$y1, [int]$steps) {
    $pts = @(,@($x0, $y0))
    for ($k = 1; $k -le $steps; $k++) { $f = $k / [double]$steps; $pts += ,@(($x0 + ($x1 - $x0) * $f), ($y0 + ($y1 - $y0) * $f)) }
    $pts += ,@($x1, $y1)
    return $pts
}
# Which view a finger at each point would reach first (the probe's static hit test; nothing is touched).
# want "overlay": the pin surface, below the drawer; any other want: the top view's class name starts with it.
# Returns @{ ok; refused = "x,y under <view>" for the first point that fails; hits = per-point list }.
function Test-Hits([object[]]$pts, [string]$want) {
    $spec = (@($pts | ForEach-Object { "{0},{1}" -f [int][math]::Round([double]$_[0]), [int][math]::Round([double]$_[1]) }) -join "_")
    $lines = Invoke-PF "hit" "-e pts $spec" '^PF hit done'
    $hits = @()
    foreach ($l in $lines) {
        if ($l -match '^PF hit (\d+) x=(-?\d+) y=(-?\d+) top=(\S+) overlay=(\w+)') {
            $hits += ,@{ i = [int]$Matches[1]; x = [int]$Matches[2]; y = [int]$Matches[3]; top = $Matches[4]; overlay = ($Matches[5] -eq "true") }
        }
    }
    if ($hits.Count -ne $pts.Count) { return @{ ok = $false; refused = "the probe answered $($hits.Count) of $($pts.Count) hit tests"; hits = $hits } }
    foreach ($h in $hits) {
        $good = if ($want -eq "overlay") { $h.overlay } else { $h.top.StartsWith($want) }
        if (-not $good) {
            $why = if ($want -eq "overlay" -and $h.top.StartsWith("PuppetOverlayView")) { "the pin surface but above the drawer's edge" } else { $h.top }
            return @{ ok = $false; refused = ("{0},{1} under {2}" -f $h.x, $h.y, $why); hits = $hits }
        }
    }
    return @{ ok = $true; refused = ""; hits = $hits }
}
# The Puppet drawer opens over the picture (run 1003: its Depth slider sat on the Hip-Chest bone). Fold it to its header
# the way a finger does, a tap on its open tab; the probe folds it only if that pill is off screen or covered.
$script:foldHow = ""
function Clear-Drawer($s) {
    if (-not $s.drawerShown -or $s.drawerFolded) { return $s }
    if ($s.drawerTabHit -and $null -ne $s.drawerTab) {
        $m = Get-Mid $s.drawerTab
        & $phone tap ([int]$m[0]) ([int]$m[1]) | Out-Null
        Start-Sleep 2
        $s = Get-State
        if ($s.drawerFolded) { $script:foldHow = "a tap on its open tab"; return $s }
    }
    Invoke-PF "fold" "" '^PF fold' | Out-Null
    Start-Sleep 2
    $s = Get-State
    if ($s.drawerFolded) { $script:foldHow = "the probe (its open tab pill was not reachable on screen)" }
    return $s
}
function Enter-Pins {
    $s = Enter-PinsOnly
    if ($s.pinsUp) { $s = Clear-Drawer $s }
    return $s
}
function Enter-PinsOnly {
    # select the picture (tap), then the grey marionette badge: the pins come up with Grab armed
    $s = Get-State
    if ($s.pinsUp) { return $s }
    $c = Get-Mid $s.picture
    if ($null -eq $c) { return $s }
    & $phone tap ([int]$c[0]) ([int]($s.picture[1] + ($s.picture[3] - $s.picture[1]) * 0.45)) | Out-Null
    Start-Sleep 2
    $s = Get-State
    if (-not $s.badgeShown) {
        & $phone tap ([int]$c[0]) ([int]$c[1]) | Out-Null
        Start-Sleep 2
        $s = Get-State
    }
    if ($s.badgeShown) {
        $b = Get-Mid $s.badge
        & $phone tap ([int]$b[0]) ([int]$b[1]) | Out-Null
        Start-Sleep 2
        $s = Get-State
    }
    return $s
}

# ---- setup ----------------------------------------------------------------------------------------------------
& $phone holds *> (Join-Path $Out "holds.txt")
if ($LASTEXITCODE -ne 0) { Add-Result "FAIL setup: the queue does not hold the phone (holds.txt)"; exit 0 }
$ser = "$(& $phone serial | Select-Object -Last 1)".Trim()
if (-not $ser -or $ser -match "not-attached") { Add-Result "FAIL setup: device not attached"; exit 0 }
if (-not (Test-Path $apk)) { Add-Result "FAIL setup: APK missing $apk"; exit 0 }
if (Test-ForeignFocus) { Add-Result "FAIL setup: a system or account window has focus; nothing touched"; exit 0 }
$sdk = [int]("$(& $adb -s $ser shell getprop ro.build.version.sdk)".Trim())
if ($sdk -lt 29) { Add-Result "FAIL setup: Android SDK $sdk has no 'input motionevent' (needs Android 10+)"; exit 0 }
$size = (& $adb -s $ser shell wm size) -join " "
$W = 1080; $H = 2220
if ($size -match 'Override size:\s*(\d+)x(\d+)') { $W = [int]$Matches[1]; $H = [int]$Matches[2] }
elseif ($size -match 'Physical size:\s*(\d+)x(\d+)') { $W = [int]$Matches[1]; $H = [int]$Matches[2] }
$scale = [math]::Min($W, $H) / 1080.0          # finger distances are drawn for a 1080-wide phone and scaled from it
Add-Content (Join-Path $Out "device.txt") "sdk=$sdk wm size: $size -> ${W}x${H} scale=$scale"
& $phone key 3 | Out-Null
Start-Sleep 2
& $phone install $apk *> (Join-Path $Out "install-app.txt")
if (-not ((Get-Content (Join-Path $Out "install-app.txt") -Raw) -match "Success")) { Add-Result "FAIL setup: install did not report Success"; exit 0 }
Add-Result "PASS install"
& $adb -s $ser logcat -c
Write-Temp "start"

# What one `input` call costs here (app_process on Android 10/11, `cmd input` later), so 30 MOVE steps aim at ~2 s.
$sw = [Diagnostics.Stopwatch]::StartNew(); & $phone shell-write "input keyevent 0; input keyevent 0; input keyevent 0" | Out-Null; $t3 = $sw.Elapsed.TotalSeconds
$sw = [Diagnostics.Stopwatch]::StartNew(); & $phone shell-write "true" | Out-Null; $t0 = $sw.Elapsed.TotalSeconds
$perInput = [math]::Max(0.0, ($t3 - $t0) / 3.0)
$swingStep = [math]::Max(0.0, 2.0 / 31.0 - $perInput)
Add-Content (Join-Path $Out "device.txt") ("one input call ~{0:N3} s; swing pause per step {1:N3} s" -f $perInput, $swingStep)

# 1009 found a system "Complete action using" chooser left on screen by another run; Back closes it (no choice made).
$focus = (& $phone adb shell dumpsys window windows 2>$null | Select-String "mCurrentFocus" | Select-Object -First 1)
if ("$focus" -match 'Resolver|Chooser') { & $phone key 4 | Out-Null; Start-Sleep -Milliseconds 800; Add-Content (Join-Path $Out "device.txt") "closed a system chooser with Back: $focus" }
$seed = Invoke-PF "seed" "" '^PF seeded'
if (-not ($seed -match 'ok=true')) { Add-Result "FAIL setup: the probe did not seed the TEST project (probe-lines.txt)"; Save-Log "seed"; & $phone key 3 | Out-Null; exit 0 }
$seedLine = ($seed | Where-Object { $_ -match '^PF seeded' } | Select-Object -First 1)
Add-Result ("PASS seed: " + ($seedLine -replace '^PF seeded ok=true ', ''))
# Studio is opened from the shell through the debug room door: a receiver may not start an activity while the app has
# nothing on screen (Android 10+ background-activity-start block, seen on the Tab S8 run 1000).
$projectId = if ($seedLine -match 'project=(\S+)') { $Matches[1] } else { "" }
& $phone shell-write "am start -n $pkg/com.fadcam.ui.RoomDoorActivity -e room studio -e project_id $projectId" *>> (Join-Path $Out "probe-sends.txt")
$inStudio = $false
for ($i = 0; $i -lt 10; $i++) {
    Start-Sleep 3
    $probeState = Get-State
    if ($probeState.front -eq "FaditorEditorActivity") { $inStudio = $true; break }
}
if (-not $inStudio) {
    Save-Shot "00-studio-not-open.png" | Out-Null
    foreach ($g in @("live swing take", "tape drags", "bone tap", "moved keyed pin replay")) { Add-Gesture "FAIL $g`: setup: Studio did not open on the TEST project within 30 s (00-studio-not-open.png, probe-lines.txt)" }
    Save-Log "no-studio"; & $phone key 3 | Out-Null; exit 0
}
Add-Result "PASS setup: Studio open on the TEST project"
Start-Sleep 3
if (Test-ForeignFocus) { Add-Result "FAIL setup: a system window has focus after opening Studio; nothing tapped"; Save-Log "foreign"; & $phone key 3 | Out-Null; exit 0 }
$st = Enter-Pins
Save-Shot "01-pins-up.png" | Out-Null
if (-not $st.pinsUp -or $st.pins.Count -lt 3) {
    $why = "pins did not come up (front=$($st.front) badgeShown=$($st.badgeShown) pins=$($st.pins.Count)); see 01-pins-up.png, probe-lines.txt"
    foreach ($g in @("live swing take", "tape drags", "bone tap", "moved keyed pin replay")) { Add-Gesture "FAIL $g`: setup: $why" }
    Save-Log "no-pins"; & $phone key 3 | Out-Null; exit 0
}
Add-Result "PASS setup: picture selected and pins up through its badge (01-pins-up.png)"
if ($st.drawerShown -and -not $st.drawerFolded) {
    Add-Result "FAIL setup: the Puppet drawer would not fold off the picture (01-pins-up.png); every gesture point below is hit-tested and refused if it lands on the drawer"
} elseif ($st.drawerShown) {
    $how = if ($script:foldHow) { $script:foldHow } else { "nothing (it opened folded)" }
    Add-Result "PASS setup: the Puppet drawer is folded to its header (by $how); drawer edge now y=$($st.drawerBottom)"
}
$pad = 20.0 * $st.density + 8      # PuppetOverlayView deletes a pin let go within 20 dp of the helper strip

# ---- 1. live swing take ---------------------------------------------------------------------------------------
# A 30-step arc of the Hand round the Chest (up and back) whose every point is on screen, clear of the drawer, the
# helper strip and the badge, and reaches the pin surface first; tries four arcs. Returns r, plan (or $null), refused.
function Get-SwingPlan($st, $hand, $chest) {
    $r = [math]::Sqrt([math]::Pow($hand.x - $chest.x, 2) + [math]::Pow($hand.y - $chest.y, 2))
    $a0 = [math]::Atan2($hand.y - $chest.y, $hand.x - $chest.x)
    $refused = "every arc crossed the screen edge, the drawer's edge, the helper strip or the badge"
    foreach ($try in @(@(-1, 50), @(1, 50), @(-1, 30), @(1, 30))) {
        $pts = @(,@($hand.x, $hand.y)); $ok = $true
        for ($k = 1; $k -le 30; $k++) {
            # up and back: a smooth arc round the Chest, slow at both ends like a swung arm
            $a = $a0 + $try[0] * ($try[1] * [math]::PI / 180.0) * [math]::Sin([math]::PI * $k / 30.0)
            $x = $chest.x + $r * [math]::Cos($a); $y = $chest.y + $r * [math]::Sin($a)
            if ($x -lt 30 -or $x -gt $W - 30 -or $y -lt [math]::Max(30, $st.drawerBottom + 10) -or $y -gt $H - 30) { $ok = $false }
            if ((Test-InRect $st.helper $x $y $pad) -or (Test-InRect $st.overlayBadge $x $y 12)) { $ok = $false }
            $pts += ,@($x, $y)
        }
        $pts += ,@($pts[$pts.Count - 1][0], $pts[$pts.Count - 1][1])
        if (-not $ok) { continue }
        # every point must reach the pin surface first: nothing else on top of it there
        $ht = Test-Hits $pts "overlay"
        if ($ht.ok) { return @{ r = $r; plan = $pts; refused = $null } }
        $refused = "arc ($($try[0]), $($try[1]) deg) refused at $($ht.refused)"
    }
    return @{ r = $r; plan = $null; refused = $refused }
}
Invoke-PF "record" "-e on true" '^PF record=' | Out-Null
$st = Get-State
$hand = Get-Pin $st "Hand"; $chest = Get-Pin $st "Chest"
$takeFrom = -1; $takeTo = -1
if ($null -eq $hand -or $null -eq $chest) {
    Add-Gesture "FAIL live swing take: Hand or Chest pin not reported (probe-lines.txt)"
} else {
    $sw = Get-SwingPlan $st $hand $chest
    $r = $sw.r; $plan = $sw.plan; $refused = $sw.refused
    if ($null -eq $plan) {
        Add-Gesture "FAIL live swing take: no arc round the Chest lands only on the pin surface; last: $refused (probe-lines.txt, 01-pins-up.png)"
    } else {
        $keysBefore = $st.nkeys
        $g = Send-Gesture $plan $swingStep "live swing take"
        Start-Sleep 3
        $st2 = Get-State
        Save-Shot "02-after-take.png" | Out-Null
        $take = & $adb -s $ser logcat -d | Where-Object { $_ -match 'Puppet take (\d+)\.\.(\d+)ms' } | Select-Object -Last 1
        if ($take -match 'Puppet take (\d+)\.\.(\d+)ms') { $takeFrom = [long]$Matches[1]; $takeTo = [long]$Matches[2] }
        $kept = & $adb -s $ser logcat -d | Where-Object { $_ -match 'thinned \d+ poses' } | Select-Object -Last 1
        $handKeys = if ($st2.pinKeys.ContainsKey(2)) { $st2.pinKeys[2] } else { 0 }
        $line = ("30-step arc (radius {0:N0} px) took {1:N1} s; take {2}..{3} ms; track keys {4} -> {5}; Hand keys {6}" -f $r, $g.seconds, $takeFrom, $takeTo, $keysBefore, $st2.nkeys, $handKeys)
        if ($g.bad) { Add-Gesture "FAIL live swing take: adb input refused the motion events ($($g.out)); $line" }
        elseif ($takeTo - $takeFrom -ge 400 -and $handKeys -ge 3) { Add-Gesture "PASS live swing take: $line" }
        else { Add-Gesture "FAIL live swing take: $line (02-after-take.png, logcat-*)" }
        Add-Gesture "LOOK live swing take: 01-pins-up.png before, 02-after-take.png after (the arm should end posed by the take's last pose or back at rest, per the 11-14 question on the card); arc timing target ~2 s, got $([math]::Round($g.seconds,1)) s"
        if ($kept) { Add-Content (Join-Path $Out "take.txt") $kept }
    }
}
Save-Log "take"

# The bar on the tape whose start is nearest $nearFrom ms (the same performance after a drag moved or stretched it).
function Find-Bar($st, [double]$nearFrom) {
    $st.marks | Where-Object { $_.bar } | Sort-Object { [math]::Abs($_.from - $nearFrom) } | Select-Object -First 1
}

# ---- 2. tape drags --------------------------------------------------------------------------------------------
$st = Get-State
$bar = $st.marks | Where-Object { $_.bar -and $_.bodyX -ge 0 } | Sort-Object { $_.n } -Descending | Select-Object -First 1
$barHow = "the live take's bar"
if ($null -eq $bar -and $null -ne $st.tapeRow) {
    # adb input sends one command per point (about half a second each on the Note 9, 1010/1013), so the live take's
    # keys land further apart than the tape's 134 ms run gap and no bar wide enough to grab forms. Make a second take
    # of the same arc through the app's own touch path at a steady 60 ms a point (the probe's stream), starting at 3 s,
    # so the drags below have a bar to work on. The drags themselves stay adb input.
    # The playhead goes to 3 s FIRST and the arc is planned from where the pins stand there: the live take posed the
    # Hand elsewhere at 3 s than at its end (1015: an arc planned at 12 s began on bone 1, not the Hand, at 3 s).
    Invoke-PF "seek" "-e ms 3000" '^PF seek ' | Out-Null
    Start-Sleep 1
    $st = Get-State
    $hand = Get-Pin $st "Hand"; $chest = Get-Pin $st "Chest"
    $sw = if ($null -ne $hand -and $null -ne $chest) { Get-SwingPlan $st $hand $chest } else { @{ plan = $null; refused = "Hand or Chest pin not reported" } }
    if ($null -ne $sw.plan) {
        $ptsArg = ($sw.plan | ForEach-Object { "{0},{1}" -f [int]$_[0], [int]$_[1] }) -join "_"
        $sent = Invoke-PF "stream" "-e pts $ptsArg -e every 60" '^PF stream '
        Add-Content (Join-Path $Out "gestures.txt") "streamed take for the tape: $sent"
        Start-Sleep 3
        $st = Get-State
        $bar = $st.marks | Where-Object { $_.bar -and $_.bodyX -ge 0 } | Sort-Object { $_.n } -Descending | Select-Object -First 1
        $barHow = "a bar from a second take streamed through the app at 60 ms a point (adb input is too slow here to make one)"
    } else {
        Add-Content (Join-Path $Out "gestures.txt") "no streamed take for the tape: $($sw.refused)"
    }
}
Save-Shot "03-tape-before.png" | Out-Null
if ($null -eq $bar) { $bar = $st.marks | Where-Object { $_.bar } | Sort-Object { $_.n } -Descending | Select-Object -First 1 }
if ($null -eq $st.tapeRow) {
    Add-Gesture "FAIL tape drags: the picture's layer row is not on screen (03-tape-before.png, probe-lines.txt)"
} elseif ($null -eq $bar) {
    Add-Gesture "FAIL tape drags: no performance bar on the tape (marks: $($st.marks.Count); needs the live take above)"
} elseif ($st.pxPerSecond -lt 20) {
    Add-Gesture "FAIL tape drags: the timeline is zoomed too far out to drag ($([math]::Round($st.pxPerSecond,1)) px per second)"
} elseif (-not ($tapeHit = Test-Hits @(@($bar.bodyX, $bar.y), @(($bar.x1 - 4.0 * $st.density), $bar.y)) "EditorTimelineView").ok) {
    Add-Gesture "FAIL tape drags: the bar's grab points are not on the timeline: $($tapeHit.refused) (03-tape-before.png, probe-lines.txt)"
} else {
    $grab = 9.0 * $st.density
    $slidePx = [math]::Min(0.5 * $st.pxPerSecond, $W * 0.3)
    $slideMs = 1000.0 * $slidePx / $st.pxPerSecond
    $slideNote = ""
    if ($bar.bodyClear -lt $grab) { $slideNote = " (the bar's middle sits within $([math]::Round($bar.bodyClear)) px of a kept key, so the grab may read as a key retime)" }
    # measured on the bar's own ends (its first and last key), not the track's: the live take's lone keys stay put
    $f0 = $bar.from; $l0 = $bar.to
    $g = Send-Gesture (Get-Line $bar.bodyX $bar.y ($bar.bodyX + $slidePx) $bar.y 12) 0.03 "tape slide"
    Start-Sleep 2
    $st2 = Get-State
    $moved = Find-Bar $st2 ($f0 + $slideMs)
    if ($null -ne $moved -and $moved.from -eq $f0 -and $moved.to -eq $l0) {
        # Studio arms a tape drag only on the already-selected item: select it on its row (lower half), then again
        Add-Content (Join-Path $Out "gestures.txt") "tape slide changed nothing: selecting the row, one retry"
        & $phone tap ([int]$bar.bodyX) ([int]$st.lowY) | Out-Null
        Start-Sleep 2
        $st = Get-State
        $bar = Find-Bar $st $f0
        if ($null -ne $bar) {
            $f0 = $bar.from; $l0 = $bar.to
            $g = Send-Gesture (Get-Line $bar.bodyX $bar.y ($bar.bodyX + $slidePx) $bar.y 12) 0.03 "tape slide (retry)"
            Start-Sleep 2
            $st2 = Get-State
            $moved = Find-Bar $st2 ($f0 + $slideMs)
        }
    }
    Save-Shot "04-tape-after-slide.png" | Out-Null
    $f1 = if ($null -ne $moved) { $moved.from } else { -1 }; $l1 = if ($null -ne $moved) { $moved.to } else { -1 }
    $df = $f1 - $f0; $dl = $l1 - $l0
    $line = ("{8}: middle dragged {0:N0} px (~{1:N0} ms): first key {2} -> {3} ({4:+0;-0}), last {5} -> {6} ({7:+0;-0})" -f $slidePx, $slideMs, $f0, $f1, $df, $l0, $l1, $dl, $barHow)
    if ($null -eq $moved) { Add-Gesture "FAIL tape slide: no bar on the tape after the drag (04-tape-after-slide.png)" }
    elseif ($g.bad) { Add-Gesture "FAIL tape slide: adb input refused ($($g.out))" }
    elseif ($df -ge 0.5 * $slideMs -and $df -le 1.5 * $slideMs -and $dl -ge 0.5 * $slideMs -and $dl -le 1.5 * $slideMs) { Add-Gesture "PASS tape slide: $line" }
    else { Add-Gesture "FAIL tape slide: $line$slideNote (03-tape-before.png, 04-tape-after-slide.png)" }

    # the right cap: stretch the performance from its far end
    $bar = $moved
    if ($null -eq $bar) {
        Add-Gesture "FAIL tape stretch: no bar after the slide (04-tape-after-slide.png)"
    } else {
        $f0 = $bar.from; $l0 = $bar.to
        $capX = $bar.x1 - 4.0 * $st2.density
        $g = Send-Gesture (Get-Line $capX $bar.y ($capX + $slidePx) $bar.y 12) 0.03 "tape stretch (right cap)"
        Start-Sleep 2
        $st3 = Get-State
        Save-Shot "05-tape-after-stretch.png" | Out-Null
        $grown = Find-Bar $st3 $f0
        $f1 = if ($null -ne $grown) { $grown.from } else { -1 }; $l1 = if ($null -ne $grown) { $grown.to } else { -1 }
        $df = $f1 - $f0; $dl = $l1 - $l0
        $line = ("right cap dragged {0:N0} px: first key {1} -> {2} ({3:+0;-0}), last {4} -> {5} ({6:+0;-0})" -f $slidePx, $f0, $f1, $df, $l0, $l1, $dl)
        if ($null -eq $grown) { Add-Gesture "FAIL tape stretch: no bar on the tape after the drag (05-tape-after-stretch.png)" }
        elseif ($g.bad) { Add-Gesture "FAIL tape stretch: adb input refused ($($g.out))" }
        elseif ($dl -ge 100 -and [math]::Abs($df) -le 40) { Add-Gesture "PASS tape stretch: $line" }
        else { Add-Gesture "FAIL tape stretch: $line (05-tape-after-stretch.png)" }
    }
    Add-Gesture "LOOK tape drags: 03-tape-before.png, 04-tape-after-slide.png, 05-tape-after-stretch.png (the violet bar should move, then lengthen)"
}
Save-Log "tape"

# ---- 3. bone tap ----------------------------------------------------------------------------------------------
$st = Enter-Pins
$bone = $st.bones | Where-Object { $_.i -eq 0 } | Select-Object -First 1
if (-not $st.pinsUp -or $null -eq $bone) {
    Add-Gesture "FAIL bone tap: pins not up or bone 0 not reported (pinsUp=$($st.pinsUp), bones=$($st.bones.Count))"
} else {
    $ra = $st.pins | Where-Object { $_.i -eq $bone.root } | Select-Object -First 1
    $ta = $st.pins | Where-Object { $_.i -eq $bone.tip } | Select-Object -First 1
    # the spot on the shaft farthest from every pin (a pin within 22 dp would win the tap), among the spots where a
    # finger reaches the pin surface first (run 1003's tap landed on the drawer's Depth slider)
    $cands = @()
    foreach ($f in @(0.35, 0.4, 0.45, 0.5, 0.55, 0.6, 0.65)) { $cands += ,@(($ra.x + ($ta.x - $ra.x) * $f), ($ra.y + ($ta.y - $ra.y) * $f)) }
    $ht = Test-Hits $cands "overlay"
    $best = $null; $bestD = -1; $under = @()
    for ($c = 0; $c -lt $cands.Count; $c++) {
        $x = $cands[$c][0]; $y = $cands[$c][1]
        $hc = $ht.hits | Where-Object { $_.i -eq $c } | Select-Object -First 1
        if ($null -eq $hc -or -not $hc.overlay) { $under += $(if ($null -eq $hc) { "no answer" } else { "{0},{1} under {2}" -f $hc.x, $hc.y, $hc.top }); continue }
        $near = 1e9
        foreach ($p in $st.pins) { $near = [math]::Min($near, [math]::Sqrt([math]::Pow($p.x - $x, 2) + [math]::Pow($p.y - $y, 2))) }
        if ($near -gt $bestD) { $bestD = $near; $best = @($x, $y) }
    }
    if ($null -ne $best -and $under.Count -gt 0) { Add-Content (Join-Path $Out "gestures.txt") ("bone tap: shaft points refused: " + ($under -join "; ")) }
}
if ($null -ne $bone -and $st.pinsUp -and $null -eq $best) {
    Add-Gesture ("FAIL bone tap: no point on the Hip-Chest shaft reaches the pin surface first: " + ($under -join "; ") + " (probe-lines.txt)")
} elseif ($null -ne $bone -and $st.pinsUp) {
    $selBefore = $st.selBone
    $tap = @(,@($best[0], $best[1])); $tap += ,@(($best[0] + 1), $best[1]); $tap += ,@(($best[0] + 1), ($best[1] + 1)); $tap += ,@(($best[0] + 1), ($best[1] + 1))
    $g = Send-Gesture $tap 0.04 "bone tap"
    Start-Sleep 1
    $st2 = Get-State
    Save-Shot "06-bone-tap.png" | Out-Null
    $line = ("tap on the Hip-Chest shaft at {0:N0},{1:N0} ({2:N0} px from the nearest pin, hit radius {3:N0} px): selected bone {4} -> {5}; pins still up: {6}" -f $best[0], $best[1], $bestD, (22 * $st.density), $selBefore, $st2.selBone, $st2.pinsUp)
    if ($g.bad) { Add-Gesture "FAIL bone tap: adb input refused ($($g.out))" }
    elseif ($st2.selBone -eq 0) { Add-Gesture "PASS bone tap: $line" }
    else { Add-Gesture "FAIL bone tap: $line (06-bone-tap.png)" }
    Add-Gesture "LOOK bone tap: 06-bone-tap.png (a selected bone wears a halo; the strip names it 'Hip -> Chest')"
}
Save-Log "bone"

# ---- 4. a keyed pin moved, then replayed ----------------------------------------------------------------------
$st = Enter-Pins
Invoke-PF "record" "-e on false" '^PF record=' | Out-Null
$tm = if ($st.last -gt 0) { [math]::Min($st.last + 1500, 10500) } else { 4000 }
Invoke-PF "seek" "-e ms $tm" '^PF seek' | Out-Null
Start-Sleep 2
$st = Get-State
$hand = Get-Pin $st "Hand"
if (-not $st.pinsUp -or $null -eq $hand -or $st.nkeys -lt 1) {
    Add-Gesture "FAIL moved keyed pin replay: setup (pinsUp=$($st.pinsUp), Hand=$($null -ne $hand), track keys=$($st.nkeys); needs the take above)"
} else {
    $plan = $null; $refused = "every direction crossed the screen edge, the drawer's edge, the helper strip or the badge"
    foreach ($dir in @(@(-1, -1), @(1, -1), @(-1, 1), @(1, 1))) {
        $tx = $hand.x + $dir[0] * 140 * $scale; $ty = $hand.y + $dir[1] * 120 * $scale
        $ok = ($tx -gt 30 -and $tx -lt $W - 30 -and $ty -gt [math]::Max(30, $st.drawerBottom + 10) -and $ty -lt $H - 30)
        foreach ($f in @(0.25, 0.5, 0.75, 1.0)) {
            $x = $hand.x + ($tx - $hand.x) * $f; $y = $hand.y + ($ty - $hand.y) * $f
            if ((Test-InRect $st.helper $x $y $pad) -or (Test-InRect $st.overlayBadge $x $y 12)) { $ok = $false }
        }
        if (-not $ok) { continue }
        $ht = Test-Hits (Get-Line $hand.x $hand.y $tx $ty 15) "overlay"
        if ($ht.ok) { $plan = @($tx, $ty); break }
        $refused = "direction ($($dir[0]),$($dir[1])) refused at $($ht.refused)"
    }
    if ($null -eq $plan) {
        Add-Gesture "FAIL moved keyed pin replay: no drag of the Hand lands only on the pin surface; last: $refused (probe-lines.txt)"
    } else {
        $keysBefore = $st.nkeys
        $g = Send-Gesture (Get-Line $hand.x $hand.y $plan[0] $plan[1] 15) 0.03 "move the keyed Hand at $tm ms"
        Start-Sleep 2
        $st2 = Get-State
        Save-Shot "07-moved-at-key.png" | Out-Null
        $hand2 = Get-Pin $st2 "Hand"
        $handTimes = if ($st2.pinKeyTimes.ContainsKey(2)) { $st2.pinKeyTimes[2] } else { @() }
        $keyNear = @($handTimes | Where-Object { [math]::Abs($_ - $tm) -le 70 }).Count -gt 0
        $moveDist = [math]::Sqrt([math]::Pow($plan[0] - $hand.x, 2) + [math]::Pow($plan[1] - $hand.y, 2))
        Add-Content (Join-Path $Out "replay.txt") ("moved at {0} ms: Hand {1:N0},{2:N0} -> dropped at {3:N0},{4:N0}; Hand now {5:N0},{6:N0}; key near {0}: {7}; keys {8} -> {9}" -f $tm, $hand.x, $hand.y, $plan[0], $plan[1], $hand2.x, $hand2.y, $keyNear, $keysBefore, $st2.nkeys)

        # replay from the start with the real play button, sampling the Hand while it plays
        Invoke-PF "seek" "-e ms 0" '^PF seek' | Out-Null
        Start-Sleep 2
        $st3 = Get-State
        $playMid = Get-Mid $st3.play
        if ($null -eq $playMid) {
            Add-Gesture "FAIL moved keyed pin replay: the play button was not found (probe-lines.txt)"
        } else {
            $sampleSends = @(Get-PF).Count
            & $phone tap ([int]$playMid[0]) ([int]$playMid[1]) | Out-Null
            & $phone shell-write "am broadcast -n $probe -e do sample -e pin 2 -e n 60 -e every 150" *>> (Join-Path $Out "probe-sends.txt")
            $shots = @()
            for ($k = 1; $k -le 4; $k++) { Start-Sleep -Milliseconds 900; $shots += (Save-Shot ("08-replay-{0}.png" -f $k)) }
            for ($i = 0; $i -lt 30; $i++) { if (@(Get-PF | Select-Object -Skip $sampleSends | Where-Object { $_ -match '^PF sample done' }).Count -gt 0) { break }; Start-Sleep 1 }
            $samples = @()
            foreach ($l in @(Get-PF | Select-Object -Skip $sampleSends)) {
                Add-Content (Join-Path $Out "replay.txt") $l
                if ($l -match '^PF sample \d+ t=(-?\d+) playing=(\w+) x=(-?\d+) y=(-?\d+)') {
                    $samples += ,@{ t = [long]$Matches[1]; playing = ($Matches[2] -eq "true"); x = [double]$Matches[3]; y = [double]$Matches[4] }
                }
            }
            $st4 = Get-State
            if ($st4.playing) { & $phone tap ([int]$playMid[0]) ([int]$playMid[1]) | Out-Null }   # pause again
            $playingN = @($samples | Where-Object { $_.playing }).Count
            $spread = 0.0
            foreach ($a in $samples) { foreach ($b in $samples) { $spread = [math]::Max($spread, [math]::Sqrt([math]::Pow($a.x - $b.x, 2) + [math]::Pow($a.y - $b.y, 2))) } }
            $atKey = $samples | Sort-Object { [math]::Abs($_.t - $tm) } | Select-Object -First 1
            $off = if ($null -ne $atKey) { [math]::Sqrt([math]::Pow($atKey.x - $plan[0], 2) + [math]::Pow($atKey.y - $plan[1], 2)) } else { 1e9 }
            $allow = [math]::Max(45 * $scale, 0.35 * $moveDist)
            $tAt = if ($null -ne $atKey) { $atKey.t } else { -1 }
            $line = ("Hand dragged {0:N0} px at {1} ms (key there: {2}); replay: {3} of {4} samples playing, Hand travelled {5:N0} px, at {6} ms it was {7:N0} px from where it was dropped (allowed {8:N0})" -f $moveDist, $tm, $keyNear, $playingN, $samples.Count, $spread, $tAt, $off, $allow)
            if ($g.bad) { Add-Gesture "FAIL moved keyed pin replay: adb input refused ($($g.out))" }
            elseif ($playingN -lt 5) { Add-Gesture "FAIL moved keyed pin replay: the play tap did not start playback; $line" }
            elseif ([math]::Abs($tAt - $tm) -le 400 -and $off -le $allow -and $spread -ge 30 * $scale) { Add-Gesture "PASS moved keyed pin replay: $line" }
            else { Add-Gesture "FAIL moved keyed pin replay: $line (replay.txt)" }
            Add-Gesture ("LOOK moved keyed pin replay: 07-moved-at-key.png (dropped pose), replay frames " + ($shots -join ", ") + " (the arm should swing through the take, then reach the dropped pose near $tm ms)")
        }
    }
}
Save-Log "replay"
Write-Temp "end"

# ---- wrap up --------------------------------------------------------------------------------------------------
$all = Get-ChildItem $Out -Filter "logcat-*.txt" | Get-Content
if ($all | Where-Object { $_ -match "FATAL EXCEPTION" }) { Add-Result "FAIL a crash in the log (logcat-*.txt)" } else { Add-Result "PASS no crash" }
if ($all | Where-Object { $_ -match "ANR in com\.fadcam" }) { Add-Result "FAIL an ANR in the log (logcat-*.txt)" } else { Add-Result "PASS no ANR" }
Add-Result "LOOK the TEST project 'TEST scripted finger puppet (agent)' is left in Studio's project list (delete it by hand when done)"
& $phone key 3 | Out-Null
exit 0
