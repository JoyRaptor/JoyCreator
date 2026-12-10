param([string]$Out)
# STU-6a (queued 2026-12-10): playback frame times per effect card on the Note 9 GPU, Steamed Glass first, then the
# card's other heavy suspects Caustics and Stained Glass, against the same clip with no effect
# (tasks/jobs/STU-6_effect_swatches_and_textlab_generators.md). Each TEST project (the 1080p 60 s test clip with one
# effect card on it) is opened in the editor through the debug-only ExportDebugActivity (open_preview), Play is
# pressed (JoybotWriteProbe press; a real tap at the button as fallback), and after about 10 s of playing
# `dumpsys gfxinfo com.fadcam.beta framestats` (reset just before Play) gives p50, p90 and janky %. Beside it, the
# preview's own GL draw-and-swap time (the GLPilot log line every 60 frames). Battery temperature per effect.
# Flow proven on the cloud emulator (tools/cloud/emulator/scripts/stu6a_fx_timing.sh).
# RE-TIME after the STU-6a fix (claude/stu6a-fxspeed): the first run (queue 31, 12-10, stu5e-3d71ac912) drew the
# effect chain ~55 times a second for this 30 fps clip; with the fix it should draw ~30 (the "draws/s" figure), and
# p50 / janky % should fall toward the no-effect run (8 ms, 4%).
# Touches only what it makes: projects TEST-stu6a-*, media TEST_stu6a_*, /data/local/tmp/stu_*; all removed at the end
# (and any copy the app made of them in the Joy Creator folder, found by those names). No setting is changed.
$ErrorActionPreference = "Continue"
$wt     = "C:\Temp\jc-stu6a"
$phone  = "C:\Temp\jc-stu6a\tools\phone.ps1"
$apk    = "C:\Temp\phone-queue\apk\stu6a-APKSHA.apk"
$assets = "C:\Temp\phone-queue\assets-stu5e"
$adb    = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
$pkg    = "com.fadcam.beta"
$probe  = "$pkg/com.fadcam.ui.faditor.ai.joybot.JoybotWriteProbe"
$clipSecs = 60
$effects = @("none", "steamed_glass", "caustics", "stained_glass")
New-Item -ItemType Directory -Force $Out | Out-Null
$result = Join-Path $Out "result.txt"
Set-Content -Path $result -Value @() -Encoding utf8
function Add-Result([string]$s) { Add-Content -Path $result -Value $s -Encoding utf8; Write-Host $s }
function Take-Shot([string]$name) { & $phone shot (Join-Path $Out "$name.png") *> $null }
function Read-Temp { ((& $adb -s $ser shell "dumpsys battery | grep temperature") -join " ").Trim() -replace '\D', '' }
function Send-Probe([string]$extras) { & $phone shell-write "am broadcast -n $probe $extras" *> $null; Start-Sleep -Seconds 2 }

& $phone holds *> (Join-Path $Out "holds.txt")
if ($LASTEXITCODE -ne 0) { Add-Result "FAIL setup: the queue does not hold the phone (holds.txt)"; exit 0 }
$ser = "$(& $phone serial | Select-Object -Last 1)".Trim()
if (-not $ser -or $ser -match "not-attached") { Add-Result "FAIL setup: device not attached"; exit 0 }
foreach ($f in @($apk, "$assets\stu_clip_1080p_60s.mp4", "$assets\stu_pic.png")) {
    if (-not (Test-Path $f)) { Add-Result "FAIL setup: missing $f"; exit 0 }
}
$focus = (& $adb -s $ser shell "dumpsys window | grep mCurrentFocus") -join " "
Set-Content (Join-Path $Out "focus-before.txt") $focus
if ($focus -match "com\.google|gms|permissioncontroller|systemui") {
    Add-Result "FAIL setup: a system or account window has focus; nothing touched"; exit 0
}
& $phone key 3 | Out-Null
Start-Sleep -Seconds 2
& $phone install $apk *> (Join-Path $Out "install-app.txt")
if (-not ((Get-Content (Join-Path $Out "install-app.txt") -Raw) -match "Success")) { Add-Result "FAIL setup: install did not report Success"; exit 0 }
Add-Result "PASS install APKSHA"
(& $phone size) | Set-Content (Join-Path $Out "screen-size.txt")

# ── Seed one TEST project per effect ─────────────────────────────────────────────────────────
& $phone adb push "$assets\stu_clip_1080p_60s.mp4" /data/local/tmp/stu_clip.mp4 *> (Join-Path $Out "push.txt")
& $phone adb push "$assets\stu_pic.png" /data/local/tmp/stu_pic.png *>> (Join-Path $Out "push.txt")
& $phone shell-write "chmod 644 /data/local/tmp/stu_clip.mp4 /data/local/tmp/stu_pic.png" | Out-Null

function New-TestProject([string]$id, [string]$name, [string]$fx) {
    $dur = $clipSecs * 1000
    $clip = [ordered]@{ id = "$id-clip"; sourceUri = "project://TEST_stu6a_clip.mp4"; imageClip = $false; inPointMs = 0
        outPointMs = $dur; sourceDurationMs = $dur; speedMultiplier = 1.0; audioMuted = $false; volumeLevel = 1.0
        rotationDegrees = 0; flipHorizontal = $false; flipVertical = $false; cropPreset = "none"; cropLeft = 0.0
        cropTop = 0.0; cropRight = 1.0; cropBottom = 1.0; captionsEnabled = $false; captionStyleId = "pop"
        captionCenterX = 0.5; captionCenterY = 0.82; captionSizeFraction = 0.06; loopMode = 0
        loopBeforeMs = 0; loopAfterMs = 0 }
    if ($fx -ne "none") { $clip.fx = [ordered]@{ cards = @([ordered]@{ id = $fx; slot = 0 }); nextSlot = 1 } }
    $p = [ordered]@{ schemaVersion = 7; id = $id; name = $name; createdAt = 1796689329454; lastModified = 1796689706543
        timeline = [ordered]@{ clips = @($clip); rippleMode = "ripple"; textOverlays = @() }
        canvasPreset = "original"
        exportSettings = [ordered]@{ resolution = "ORIGINAL"; quality = "HIGH"; format = "MP4"; cleanAudio = $false
            outputFileName = "TEST_stu6a_$fx" } }
    $json = $p | ConvertTo-Json -Depth 12
    $local = Join-Path $Out "$id.json"
    [IO.File]::WriteAllText($local, $json, (New-Object System.Text.UTF8Encoding($false)))
    & $phone adb push $local "/data/local/tmp/$id.json" *>> (Join-Path $Out "push.txt")
    $d = "files/faditor/projects/$id"
    & $phone shell-write "run-as $pkg mkdir -p $d && run-as $pkg cp /data/local/tmp/$id.json $d/project.json && run-as $pkg cp /data/local/tmp/stu_clip.mp4 $d/TEST_stu6a_clip.mp4 && run-as $pkg cp /data/local/tmp/stu_pic.png $d/TEST_stu6a_pic.png" *>> (Join-Path $Out "seed.txt")
    $ls = (& $adb -s $ser shell "run-as $pkg ls $d") -join " "
    return ($ls -match "project.json" -and $ls -match "TEST_stu6a_clip.mp4")
}

# Play or pause: the centre of the button from a screen dump (3 tries; our screens often refuse a dump), else from
# where the probe found it.
function Get-PlayPoint {
    for ($i = 0; $i -lt 3; $i++) {
        & $phone shell-write "uiautomator dump /sdcard/stu6a_ui.xml" *> $null
        $raw = (& $adb -s $ser shell "cat /sdcard/stu6a_ui.xml") -join ""
        if ($raw -match 'content-desc="Play or pause"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"') {
            return @([int](([int]$Matches[1] + [int]$Matches[3]) / 2), [int](([int]$Matches[2] + [int]$Matches[4]) / 2))
        }
        Start-Sleep -Seconds 1
    }
    $line = & $adb -s $ser logcat -d -s JoybotProbe:I | Where-Object { $_ -match "press 'Play or pause'" } | Select-Object -Last 1
    if ($line -match 'at \[(\d+),(\d+),(\d+),(\d+)\]' -and [int]$Matches[3] -gt 0) {
        return @([int](([int]$Matches[1] + [int]$Matches[3]) / 2), [int](([int]$Matches[2] + [int]$Matches[4]) / 2))
    }
    return $null
}

function Get-Num([string]$text, [string]$pattern) { if ($text -match $pattern) { return $Matches[1] } else { return "?" } }

$seeded = @()
foreach ($fx in $effects) {
    if (New-TestProject "TEST-stu6a-$fx" "TEST stu6a $fx" $fx) { $seeded += $fx }
    else { Add-Result "FAIL seed TEST-stu6a-$fx : the project files did not land (seed.txt)" }
}

# ── Play each for about 10 s and read the frame times ─────────────────────────────────────────
foreach ($fx in $seeded) {
    $name = "play-$fx"
    & $phone shell-write "am force-stop $pkg" | Out-Null
    Start-Sleep -Seconds 2
    Send-Probe "-e do watch"
    & $phone shell-write "am start -n $pkg/com.fadcam.ui.faditor.export.ExportDebugActivity -e project_id TEST-stu6a-$fx --ez open_preview true" *> (Join-Path $Out "$name-start.txt")
    Start-Sleep -Seconds 14
    $front = (& $adb -s $ser shell "dumpsys activity activities | grep -m1 -E 'mResumedActivity|topResumedActivity'") -join " "
    Set-Content (Join-Path $Out "$name-front.txt") $front
    Take-Shot "$name-1-opened"
    if ($front -notmatch "FaditorEditorActivity") { Add-Result "FAIL $name : the editor did not open ($name-front.txt)"; continue }
    $temp = Read-Temp
    & $phone adb logcat -c | Out-Null
    & $adb -s $ser shell "dumpsys gfxinfo $pkg reset" | Out-Null
    Send-Probe "-e do press -e label 'Play or pause'"
    $pressed = & $adb -s $ser logcat -d -s JoybotProbe:I | Where-Object { $_ -match "press 'Play or pause'" } | Select-Object -Last 1
    Set-Content (Join-Path $Out "$name-press.txt") "probe: $pressed"
    if ("$pressed" -notmatch "pressed=true") {
        $xy = Get-PlayPoint
        Add-Content (Join-Path $Out "$name-press.txt") "fallback tap at $xy"
        if ($xy) { & $phone tap $xy[0] $xy[1] | Out-Null }
    }
    Start-Sleep -Seconds 5
    Take-Shot "$name-2-playing"
    Start-Sleep -Seconds 5
    $g = (& $adb -s $ser shell "dumpsys gfxinfo $pkg framestats") -join "`n"
    Set-Content (Join-Path $Out "$name-gfxinfo.txt") $g
    $log = & $adb -s $ser logcat -d -v epoch
    $log | Set-Content (Join-Path $Out "$name-logcat.txt")
    $gl = @($log | Where-Object { $_ -match "GLPilot" })
    $gl | Set-Content (Join-Path $Out "$name-glpilot.txt")
    Send-Probe "-e do press -e label 'Play or pause'"   # pause again
    $frames = Get-Num $g 'Total frames rendered:\s*(\d+)'
    $jank = Get-Num $g 'Janky frames:\s*\d+\s*\(([\d.]+)%\)'
    $p50 = Get-Num $g '50th percentile:\s*(\d+)ms'
    $p90 = Get-Num $g '90th percentile:\s*(\d+)ms'
    $glText = "gl: no GLPilot lines"
    $pts = @()
    foreach ($l in $gl) { if ($l -match '^\s*([\d.]+)\s.*frame (\d+) last=\d+ms avg=(\d+)ms max=(\d+)ms') { $pts += ,@([int]$Matches[2], [int]$Matches[3], [int]$Matches[4], [double]$Matches[1]) } }
    if ($pts.Count -ge 2) {
        $a = $pts[0]; $b = $pts[$pts.Count - 1]
        $glText = "gl draw+swap avg {0:0.0}ms over {1} frames (running max {2}ms), {3:0.0} draws/s" -f (($b[1] * $b[0] - $a[1] * $a[0]) / [Math]::Max(1, $b[0] - $a[0])), ($b[0] - $a[0]), $b[2], (($b[0] - $a[0]) / [Math]::Max(0.001, $b[3] - $a[3]))
    } elseif ($pts.Count -eq 1) { $glText = "gl avg $($pts[0][1])ms running (one line)" }
    $ok = ($frames -ne "?" -and [int]$frames -ge 60)
    $tag = if ($ok) { "PASS" } else { "FAIL" }
    $why = if ($ok) { "" } else { " (under 60 frames in 10 s: did playback start? $name-2-playing.png)" }
    Add-Result "$tag $name p50 ${p50}ms p90 ${p90}ms janky ${jank}% frames $frames; $glText; battery $temp$why"
    Add-Result "LOOK $name : $name-2-playing.png"
}

# ── Clean up only what this run made ───────────────────────────────────────────────────────
& $phone shell-write "am force-stop $pkg" | Out-Null
& $phone key 3 | Out-Null
Start-Sleep -Seconds 2
$cleanup = Join-Path $Out "cleanup.txt"
foreach ($fx in $effects) {
    & $phone shell-write "run-as $pkg rm -rf files/faditor/projects/TEST-stu6a-$fx files/hero/exports/TEST-stu6a-$fx.txt" *>> $cleanup
    & $phone shell-write "rm -f /data/local/tmp/TEST-stu6a-$fx.json" *>> $cleanup
}
& $phone shell-write "rm -f /data/local/tmp/stu_clip.mp4 /data/local/tmp/stu_pic.png /sdcard/stu6a_ui.xml" *>> $cleanup
# Any copy the app's Joy Creator folder backup made of these projects (named after them) goes too.
function Find-Ours {
    $a = @(& $adb -s $ser shell "find /storage/ -name 'TEST_stu6a_*' -type f 2>/dev/null")
    $b = @(& $adb -s $ser shell "find /storage/ -name 'TEST stu6a *' -type f 2>/dev/null")
    @($a + $b) | Where-Object { $_ -match 'TEST.stu6a' } | Sort-Object -Unique
}
$found = Find-Ours
foreach ($f in $found) {
    $f = $f.Trim()
    Add-Content $cleanup "removing $f"
    & $phone shell-write "rm -f '$f'" *>> $cleanup
}
$left = (& $adb -s $ser shell "run-as $pkg ls files/faditor/projects") -join " "
$leftFiles = Find-Ours
if ($left -match "TEST-stu6a" -or @($leftFiles).Count -gt 0) { Add-Result "FAIL cleanup: something of this run is still on the phone (cleanup.txt)" }
else { Add-Result "PASS cleanup: 4 TEST projects removed, $(@($found).Count) folder copies removed" }
& $phone key 3 | Out-Null
exit 0
