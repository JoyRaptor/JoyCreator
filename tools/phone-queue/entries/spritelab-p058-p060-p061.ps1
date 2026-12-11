param([string]$Out)
# P058 onion anchor, P060 pane swipe, P061 undo kept after closing: SpriteLab device checks (spritelab-bench worker,
# 2026-12-10). Default device (the Note 9, upright). The debug-only SpriteLabBenchActivity makes a TEST project per run
# ("TEST SpriteLab <mode> <fault> (agent)") with a made 4 x 2 sheet, opens SpriteLab on it and presses SpriteLab's own
# controls as a finger would (app/src/debug LabFeatureSteps); verdicts come from FeatureBenchJudge (host-tested by
# tools/jvm-harness/run-spritelab-features.sh). Each feature has a control that must come out the other way:
#   P058 onion  Play pane, roll of all frames, paused on frame 1. The preview's pixels as shown (PixelCopy) on frame 2:
#               with nothing pinned, with frame 1 pinned, and after pressing pin on frame 1 again. PASS when the violet
#               ghost tints the pinned read and neither plain read. Control fault=nopin: the pin presses are skipped and
#               the same verdict must be FAIL.
#   P060 swipe  The bench logs the pane and a swipe path along a strip of the bench with no control in it. This script
#               swipes for real (`input swipe`, 250 ms) left, then right, and asks SpriteLabBenchProbe (a broadcast,
#               nothing put over SpriteLab) which pane shows: Slice -> Play -> Slice. Control: the same left swipe made
#               slowly (1500 ms, over PaneSwipe's 700 ms limit) must leave the pane alone, so the same verdict is FAIL.
#   P061 undo   Two edits through the pin control (pin frame 1, then frame 2 replaces it), autosave, then the app is
#               force-stopped (am force-stop, no data cleared) and SpriteLab reopened on that sheet in a new process.
#               One Undo press: PASS when the pin goes back to frame 1 (second edit undone, first kept). Control
#               fault=noundofile on a second TEST project: the bench deletes only that TEST sheet's undo file before
#               reopening, so Undo has nothing and the same verdict must be FAIL.
# Screenshots go to /sdcard/TEST_slb_*.png only and are removed after pulling. The TEST projects stay for deleting by hand.
$ErrorActionPreference = "Continue"
$phone = "C:\+Projects\JoyCreator\tools\phone.ps1"
$apk   = "__APK__"
$adb   = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
$pkg   = "com.fadcam.beta"
$bench = "$pkg/com.fadcam.ui.faditor.sprite.SpriteLabBenchActivity"
$probe = "$pkg/com.fadcam.ui.faditor.sprite.SpriteLabBenchProbe"
New-Item -ItemType Directory -Force $Out | Out-Null
$result = Join-Path $Out "result.txt"
Set-Content -Path $result -Value @() -Encoding utf8
function Add-Result([string]$s) { Add-Content -Path $result -Value $s -Encoding utf8 }
function Write-Temp([string]$tag) {
    $b = (& $adb -s $ser shell "dumpsys battery | grep temperature") -join " "
    $c = (& $adb -s $ser shell "cat /sys/class/thermal/thermal_zone0/temp 2>/dev/null") -join " "
    Add-Content (Join-Path $Out "temperatures.txt") ("{0} {1} battery[{2}] chip0[{3}]" -f (Get-Date -Format "HH:mm:ss"), $tag, $b.Trim(), $c.Trim())
}
function Get-Bench([string]$line) { ($line -replace '^.*SpriteLabBench\s*:\s*', '').Trim() }
# The bench's lines for one run, waiting until one matches $until (or $secs pass); saved to bench-<name>.txt.
function Wait-Bench([string]$token, [string]$until, [int]$secs, [string]$name) {
    $lines = @()
    for ($i = 0; $i -lt $secs; $i++) {
        Start-Sleep 1
        $lines = @(& $adb -s $ser logcat -d -s SpriteLabBench:* | Where-Object { $_ -match "run=$token\b" })
        if ($lines | Where-Object { $_ -match $until }) { break }
    }
    $lines | Set-Content (Join-Path $Out "bench-$name.txt")
    return ,$lines
}
function Get-Last([object[]]$lines, [string]$pattern) { $lines | Where-Object { $_ -match $pattern } | Select-Object -Last 1 }
function Save-Shot([string]$name) {
    $dev = "/sdcard/TEST_slb_$name.png"
    & $phone shell-write "screencap -p $dev" | Out-Null
    & $adb -s $ser pull $dev (Join-Path $Out "$name.png") | Out-Null
    & $phone shell-write "rm -f $dev" | Out-Null
}
function Start-Bench([string]$extras) {
    & $phone shell-write "am start --activity-multiple-task -n $bench $extras" *>> (Join-Path $Out "start.txt")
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
$since = "$(& $adb -s $ser shell "date +'%m-%d %H:%M:%S.000'")".Trim()
Write-Temp "start"
$stamp = Get-Date -Format "MMddHHmmss"

# --- P058 onion anchor ---
foreach ($fl in @("none", "nopin")) {
    $token = "p058-$stamp-$fl"
    Start-Bench "--es mode onion --es fault $fl --es run $token"
    $lines = Wait-Bench $token "done mode=onion" 60 "onion-$fl"
    Save-Shot "onion-$fl"
    $res = Get-Last $lines "result mode=onion"
    $reads = @($lines | Where-Object { $_ -match "read (nopin|pinned|unpinned) .* pixels=\d+" })
    if (-not $res) { Add-Result "FAIL onion ${fl}: no result line (bench-onion-$fl.txt)"; & $phone key 3 | Out-Null; Start-Sleep 2; continue }
    $txt = Get-Bench $res
    $roll = (Get-Last $lines "roll playAll=true pause=true") -ne $null
    $pinned = (Get-Last $lines "edit pin pressed=true anchor=0") -ne $null
    $unpinned = (Get-Last $lines "edit unpin pressed=true anchor=-1") -ne $null
    if (-not $roll) { Add-Result "FAIL onion ${fl}: could not set up the roll through Play all and pause (bench-onion-$fl.txt)" }
    if ($reads.Count -lt 3) { Add-Result "FAIL onion ${fl}: the preview's pixels were not read three times (bench-onion-$fl.txt)" }
    if ($fl -eq "none") {
        if ($txt -match "verdict=PASS" -and $pinned -and $unpinned -and $roll -and $reads.Count -ge 3) {
            Add-Result "PASS P058 onion: frame 1 pinned draws its violet ghost on frame 2, gone after letting go ($txt)"
        } else {
            Add-Result "FAIL P058 onion: pin pressed=$pinned, let go=$unpinned ($txt)"
        }
        if ($txt -match "nopin=(\d+\.\d+)" -and [double]$Matches[1] -lt 0.001) {
            Add-Result "PASS onion control: frame 2 with nothing pinned shows no violet ghost ($txt)"
        } else { Add-Result "FAIL onion control: frame 2 with nothing pinned already reads violet, so the check proves nothing ($txt)" }
    } else {
        if ($txt -match "verdict=FAIL" -and $reads.Count -ge 3) {
            Add-Result "PASS onion control nopin: with the pin presses skipped the same check FAILS, so it can see a missing ghost ($txt)"
        } else { Add-Result "FAIL onion control nopin: the check did not fail with no pin, so it proves nothing ($txt)" }
    }
    Add-Result "LOOK onion $fl, SpriteLab Play pane on frame 2 at the end: onion-$fl.png"
    & $phone key 3 | Out-Null
    Start-Sleep 2
}

# --- P060 pane swipe ---
$token = "p060-$stamp"
Start-Bench "--es mode swipe --es run $token"
$lines = Wait-Bench $token "done mode=swipe" 45 "swipe"
$ready = Get-Last $lines "pane name=\S+ bench=\S+ band=\S+ swipe=\d+,\d+,\d+"
# One swipe and the probe's answer. $dir left = finger right-to-left (next pane), right = previous pane.
function Invoke-Swipe([string]$paneLine, [string]$dir, [int]$ms, [string]$before, [string]$expect, [string]$label) {
    if (-not ($paneLine -match "swipe=(\d+),(\d+),(\d+)")) { return $null }
    $xl = $Matches[1]; $xr = $Matches[2]; $y = $Matches[3]
    if ($dir -eq "left") { & $phone swipe $xr $y $xl $y $ms *>> (Join-Path $Out "swipes.txt") }
    else { & $phone swipe $xl $y $xr $y $ms *>> (Join-Path $Out "swipes.txt") }
    Start-Sleep -Milliseconds 1500
    & $phone shell-write "am broadcast -n $probe --es step pane --es before $before --es expect $expect --es label $label --es run $token" *>> (Join-Path $Out "start.txt")
    $got = $null
    for ($i = 0; $i -lt 10 -and -not $got; $i++) {
        Start-Sleep 1
        $got = @(& $adb -s $ser logcat -d -s SpriteLabBench:* | Where-Object { $_ -match "probe label=$label .*run=$token\b" }) | Select-Object -Last 1
    }
    if ($got) { Add-Content (Join-Path $Out "bench-swipe.txt") $got }
    return $got
}
if (-not $ready -or (Get-Bench $ready) -notmatch "pane name=slice") {
    Add-Result "FAIL P060 swipe: the bench did not report SpriteLab on Slice with a swipe path (bench-swipe.txt)"
} else {
    Add-Content (Join-Path $Out "swipe-steps.txt") (Get-Bench $ready)
    if ((Get-Bench $ready) -match "band=none") { Add-Result "LOOK swipe: no control-free strip found on the bench; swiped across its middle" }
    $left = Invoke-Swipe $ready "left" 250 "slice" "play" "left"
    Save-Shot "swipe-left"
    if ($left -and $left -match "verdict=PASS") { Add-Result "PASS P060 swipe left: Slice turned to Play ($(Get-Bench $left))" }
    else { Add-Result "FAIL P060 swipe left: Slice did not turn to Play ($(if ($left) { Get-Bench $left } else { 'no probe answer' }))" }
    $right = $null
    if ($left -and $left -match "pane name=play") {
        $right = Invoke-Swipe $left "right" 250 "play" "slice" "right"
        if ($right -and $right -match "verdict=PASS") { Add-Result "PASS P060 swipe right: Play turned back to Slice ($(Get-Bench $right))" }
        else { Add-Result "FAIL P060 swipe right: Play did not turn back to Slice ($(if ($right) { Get-Bench $right } else { 'no probe answer' }))" }
    } else { Add-Result "FAIL P060 swipe right: not tried, the left swipe did not reach Play" }
    if ($right -and $right -match "pane name=slice") {
        $slow = Invoke-Swipe $right "left" 1500 "slice" "play" "slow"
        if ($slow -and $slow -match "verdict=FAIL" -and $slow -match "pane name=slice") {
            Add-Result "PASS swipe control: the same left swipe made slowly (1.5 s) left Slice alone, so the same check FAILS ($(Get-Bench $slow))"
        } else { Add-Result "FAIL swipe control: a slow drag also turned the page or no answer, so the check proves nothing ($(if ($slow) { Get-Bench $slow } else { 'no probe answer' }))" }
    } else { Add-Result "FAIL swipe control: not tried, SpriteLab was not back on Slice" }
}
Add-Result "LOOK SpriteLab after the left swipe (Play pane expected): swipe-left.png"
& $phone key 3 | Out-Null
Start-Sleep 2

# --- P061 undo kept after the app is killed ---
foreach ($fl in @("none", "noundofile")) {
    $tag = "undo-$fl"
    $token = "p061-$stamp-$fl-a"
    Start-Bench "--es mode undo --es fault $fl --es run $token"
    $lines = Wait-Bench $token "done mode=undo" 60 "$tag-edits"
    $done = Get-Last $lines "done mode=undo project=(\S+) sheet=(\S+)"
    $saved = Get-Last $lines "saved anchor="
    $savedTxt = if ($saved) { Get-Bench $saved } else { "none" }
    $first = (Get-Last $lines "edit first pin pressed=true anchor=0") -ne $null
    $second = (Get-Last $lines "edit second pin pressed=true anchor=1") -ne $null
    $pidA = if ($savedTxt -match "pid=(\d+)") { $Matches[1] } else { "?" }
    if (-not $done -or -not ($done -match "project=(\S+) sheet=(\S+)")) { Add-Result "FAIL ${tag}: the edits run did not finish (bench-$tag-edits.txt)"; & $phone key 3 | Out-Null; Start-Sleep 2; continue }
    $proj = $Matches[1]; $sheet = $Matches[2]
    if (-not ($first -and $second -and $savedTxt -match "anchor=1 " -and $savedTxt -match "undoFile=true")) {
        Add-Result "FAIL ${tag}: two pin edits and a saved undo file were not all made (first=$first second=$second; $savedTxt)"
        & $phone key 3 | Out-Null; Start-Sleep 2; continue
    }
    Add-Content (Join-Path $Out "undo-steps.txt") "${tag}: $savedTxt"
    & $phone key 3 | Out-Null
    Start-Sleep 2
    & $phone shell-write "am force-stop $pkg" *>> (Join-Path $Out "start.txt")
    Start-Sleep 2
    $alive = "$(& $adb -s $ser shell "pidof $pkg")".Trim()
    if ($alive) { Add-Result "FAIL ${tag}: the app still runs after force-stop (pid $alive)"; continue }
    $token = "p061-$stamp-$fl-b"
    Start-Bench "--es mode reopen --es project $proj --es sheet $sheet --es fault $fl --es run $token"
    $lines = Wait-Bench $token "done mode=reopen" 60 "$tag-reopen"
    Save-Shot $tag
    $res = Get-Last $lines "result mode=reopen"
    $made = Get-Last $lines "made project=.* reopen"
    $pidB = if ($made -and (Get-Bench $made) -match "pid=(\d+)") { $Matches[1] } else { "?" }
    $undoPressed = (Get-Last $lines "press undo=true") -ne $null
    if (-not $res) { Add-Result "FAIL ${tag}: no result after reopening (bench-$tag-reopen.txt)"; & $phone key 3 | Out-Null; Start-Sleep 2; continue }
    $txt = Get-Bench $res
    $newProcess = $pidA -ne "?" -and $pidB -ne "?" -and $pidA -ne $pidB
    if (-not $newProcess) { Add-Result "FAIL ${tag}: could not show SpriteLab reopened in a new process (pid $pidA then $pidB)" }
    if (-not $undoPressed) { Add-Result "FAIL ${tag}: the Undo control was not pressed (bench-$tag-reopen.txt)" }
    if ($fl -eq "none") {
        if ($txt -match "verdict=PASS" -and $newProcess -and $undoPressed) {
            Add-Result "PASS P061 undo after the app was killed (pid $pidA -> $pidB): one Undo took the second pin back to frame 1 ($txt)"
        } else { Add-Result "FAIL P061 undo after reopening: $txt" }
    } else {
        $deleted = (Get-Last $lines "fault noundofile deleted=true") -ne $null
        if ($txt -match "verdict=FAIL" -and $deleted -and $undoPressed) {
            Add-Result "PASS undo control noundofile: with this TEST sheet's undo file deleted the same check FAILS, so it needs the saved history ($txt)"
        } else { Add-Result "FAIL undo control noundofile: undo file deleted=$deleted, but the check did not fail, so it proves nothing ($txt)" }
    }
    Add-Result "LOOK SpriteLab reopened after Undo, ${tag}: $tag.png"
    & $phone key 3 | Out-Null
    Start-Sleep 2
}
Add-Result "LOOK the TEST projects 'TEST SpriteLab onion|swipe|undo ... (agent)' stay on the phone for deleting by hand"

$log = @(& $adb -s $ser logcat -d -T "$since")
$log | Set-Content (Join-Path $Out "logcat.txt")
Write-Temp "end"
if ($log | Where-Object { $_ -match "FATAL EXCEPTION" }) { Add-Result "FAIL a crash in the log" } else { Add-Result "PASS no crash" }
if ($log | Where-Object { $_ -match "ANR in com\.fadcam" }) { Add-Result "FAIL an ANR in the log" } else { Add-Result "PASS no ANR" }
& $phone key 3 | Out-Null
exit 0
