param([string]$Out)
# DEVICE: note9
# STALL-MIN: 10
# STU-8d, the engine switch ("pause does not pause", "it plays on after I pause") on the Note 9. A film with a ping-pong
# loop opens on the old single-clip player until its reversed copy is baked in the background; when the bake lands
# while the film plays, the editor switches to the gapless engine. Before the fix the old player was left playing under
# the engine, with its sound, and pause reached only the engine. (The cloud emulator cannot stage this: its x86 build
# has no FFmpeg, so the bake fails there, run 49692313969.)
# Here: a TEST film (960x540 at 60 fps, 28 s; 1680 frames to reverse, about 1.3 GB held; 12-16: the 1080p60 copy of runs 1074-1081 ran the PHONE out of memory,
# ffmpeg's reverse filter holds every frame of the clip at once, about 5 GB there, so the bake never landed or the system
# killed the app; 720p30 is about 1.2 GB. under the 30 s reverse limit, ReversedSegmentCache.MAX_REVERSE_SPAN_MS;
# heavy enough that its reversed copy is not ready before play (runs 1070/1071: the 25 s 720p copy was; run 1075: a
# 90 s film is never copied), looped nine times so it keeps playing while the copy is made; its own sound a steady tone) with a ping-pong loop, played at once; wait for the switch,
# let it play, pause. Judged from Android's list of the app's sound players (dumpsys audio, started against paused),
# the film's playhead (the editor's timing trace) and the editor's log.
# Method as stu8-pause-scrub-blend-note9.ps1 (helpers copied): a TEST project written into the app's own files through
# run-as, opened through the debug door; only TEST files are put on the phone and only those are removed. Nothing is
# uninstalled or cleared, no setting is changed, no monkey, no rotation.
# Result lines: "PASS <check>: ...", "FAIL <check>: ...", "INFO <check>: ...".

$ErrorActionPreference = 'Continue'
[System.Threading.Thread]::CurrentThread.CurrentCulture = [System.Globalization.CultureInfo]::InvariantCulture

$Apk   = 'C:\Temp\phone-queue\apk\PLACEHOLDER\app-default-arm64-v8a-debug.apk'
$Phone = 'C:\+Projects\JoyCreator\.claude\worktrees\studio-patterns-9bd7ed\tools\phone.ps1'

$Pkg      = 'com.fadcam.beta'
$Door     = "$Pkg/com.fadcam.ui.RoomDoorActivity"
$Helper   = Join-Path (Split-Path $Phone -Parent) 'phone-queue\entries\stu8_shotmath.py'
$Work     = Join-Path $env:TEMP 'TEST_stu8_switch_work'
$DevTmp   = '/data/local/tmp'
$ProjDir  = 'files/faditor/projects'
$RunTag   = Get-Date -Format 'HHmm'
$IdSwitch = "TEST-stu8-engineswitch-$RunTag"
# A new film name every run (12-16, run 1110): the app's reversed-copy cache knows a clip by its project:// name and
# trim, so an earlier run's copy of TEST_stu8_pingpong.mp4 was taken at once and the switch came before play.
# Three ping-pong clips, each its own copy of the film (run 1114, 12-16: one 540p60 copy was reversed before the editor
# was even in front). The app makes the reversed copies one at a time and switches to the engine only when all three
# are made, so the switch comes about three bakes in, while the first clip plays.
$Film = "TEST_stu8_pingpong_$RunTag.mp4"
$Clips = 3
$MediaFiles = @(1..$Clips | ForEach-Object { "TEST_stu8_pingpong_${RunTag}_$_.mp4" })
$Rebuild = 'rebuilding gapless playlist for TRUE ping-pong'
function Get-Bakes { return ([regex]::Matches((Get-Log), [regex]::Escape($Rebuild))).Count }

New-Item -ItemType Directory -Force $Out | Out-Null
$Res = Join-Path $Out 'result.txt'
$Det = Join-Path $Out 'details.txt'
Set-Content -LiteralPath $Res -Value @() -Encoding utf8
Set-Content -LiteralPath $Det -Value @() -Encoding utf8
$script:ShotN = 0
$script:ScreenW = 0
$script:ScreenH = 0
$script:Pushed = $false

function Add-Result([string]$s) { Add-Content -LiteralPath $Res -Value $s -Encoding utf8; Write-Host $s }
function Add-Detail([string]$s) { Add-Content -LiteralPath $Det -Value $s -Encoding utf8; Write-Host $s }
function Add-Verdict([string]$Check, [bool]$Ok, [string]$Text) {
    $tag = if ($Ok) { 'PASS' } else { 'FAIL' }
    Add-Result "${tag} ${Check}: $Text"
}

# ---------------------------------------------------------------------------------------------------------------------
# PC side
# ---------------------------------------------------------------------------------------------------------------------
function Invoke-Math { return (& $script:PyExe $Helper @args | Out-String).Trim() }

function Get-Colour([string]$png) {
    if (-not $png -or -not (Test-Path -LiteralPath $png)) { return @(-1, -1, -1) }
    $p = @((Invoke-Math 'colour' $png) -split '\s+')
    if ($p.Count -ge 3 -and $p[0] -match '^-?\d+$') { return @([int]$p[0], [int]$p[1], [int]$p[2]) }
    return @(-1, -1, -1)
}
function Get-FrameNo([string]$png) {
    if (-not $png -or -not (Test-Path -LiteralPath $png)) { return -1 }
    $o = Invoke-Math 'frame' $png
    if ($o -match '^-?\d+$') { return [int]$o }
    return -1
}
# how far from the FIRST colour to the SECOND a picture is, 0 to 1 (the two channels' difference): as way() in the emulator script
function Get-Way([int]$a, [int]$b) {
    if ($a -lt 0 -or $b -lt 0) { return -1.0 }
    return [math]::Round([math]::Max(0.0, [math]::Min(1.0, (160.0 - ($a - $b)) / 320.0)), 2)
}
function Get-Secs([string]$t) {
    if ($t -match '^(\d+):(\d+(\.\d+)?)$') { return [double]$Matches[1] * 60 + [double]$Matches[2] }
    return -1.0
}
function Get-Now { return [DateTime]::UtcNow.Ticks / 1e7 }
# beside the picture: @(mean alpha, hatching per thousand), see around() in the helper
function Get-Around([string]$png) {
    if (-not $png -or -not (Test-Path -LiteralPath $png)) { return @(-1, -1) }
    $p = @((Invoke-Math 'around' $png) -split '\s+')
    if ($p.Count -ge 2 -and $p[0] -match '^-?\d+$' -and $p[1] -match '^-?\d+$') { return @([int]$p[0], [int]$p[1]) }
    return @(-1, -1)
}
# Every delete on the phone names one of this entry's own three ids, checked here: an empty or foreign id would otherwise
# name the app's whole projects folder.
function Assert-TestId([string]$Id) {
    if ($Id -notmatch '^TEST-stu8-[a-z]+-\d{4}$') { throw "not one of this entry's TEST ids: '$Id'" }
}

# ---------------------------------------------------------------------------------------------------------------------
# Phone side (everything goes through phone.ps1)
# ---------------------------------------------------------------------------------------------------------------------
function Write-Temp([string]$when) {
    try {
        $t = (& $Phone adb shell dumpsys battery | Out-String)
        $m = [regex]::Match($t, 'temperature:\s*(-?\d+)')
        $c = if ($m.Success) { [math]::Round([int]$m.Groups[1].Value / 10.0, 1) } else { 'unknown' }
        Add-Content -LiteralPath (Join-Path $Out 'temps.txt') -Value "$when : battery temperature $c C" -Encoding utf8
    } catch { Add-Content -LiteralPath (Join-Path $Out 'temps.txt') -Value "$when : battery temperature not read ($_)" -Encoding utf8 }
}

# The app's memory and the phone's free memory, one line a reading (12-16: run 1081's editor was killed when the whole
# phone ran out, and nothing said how much the app held).
function Write-Mem([string]$when) {
    try {
        $mi = (& $Phone adb shell dumpsys meminfo $Pkg | Out-String)
        $raw = Join-Path $Out 'mem-raw.txt'
        if (-not (Test-Path -LiteralPath $raw)) { Set-Content -LiteralPath $raw -Value "$when`n$mi" -Encoding utf8 }
        $pss = [regex]::Match($mi, '([\d,]+)K: com\.fadcam\.beta ')
        if (-not $pss.Success) { $pss = [regex]::Match($mi, 'TOTAL(?: PSS)?:?\s+(\d+)') }
        $app = if ($pss.Success) { "{0:N0} MB" -f ([int]($pss.Groups[1].Value -replace ',', '') / 1024) } else { 'not running' }
        $pm = (& $Phone adb shell cat /proc/meminfo | Out-String)
        $av = [regex]::Match($pm, 'MemAvailable:\s+(\d+)')
        $free = if ($av.Success) { "{0:N0} MB" -f ([int]$av.Groups[1].Value / 1024) } else { 'unknown' }
        $ff = (& $Phone adb shell "ps -A -o RSS,NAME | grep -i ffmpeg" | Out-String).Trim()
        Add-Content -LiteralPath (Join-Path $Out 'mem.txt') -Value "$when : app $app, phone free $free$(if ($ff) { "; ffmpeg $ff" })" -Encoding utf8
    } catch { Add-Content -LiteralPath (Join-Path $Out 'mem.txt') -Value "$when : not read ($_)" -Encoding utf8 }
}

function Assert-NoPrompt {
    $f = (& $Phone adb shell "dumpsys window | grep mCurrentFocus" | Out-String)
    if ($f -match 'com\.google|gms|permissioncontroller|com\.android\.systemui') {
        Add-Result 'FAIL setup: a system prompt is on screen'
        throw 'STOP'
    }
}

function Save-Shot([string]$label) {
    $script:ShotN++
    $p = Join-Path $Out ('{0:00}_{1}.png' -f $script:ShotN, $label)
    & $Phone shot $p | Out-Null
    if (-not (Test-Path -LiteralPath $p)) { Start-Sleep 2; & $Phone shot $p | Out-Null }
    return $p
}

# The screen as a list of nodes (resource id, text, description, bounds), straight over adb with no device file, so a failed
# dump can never hand back the screen before. $null when no dump could be read in four tries.
$script:DumpErrors = @{}
function Get-Screen {
    for ($i = 0; $i -lt 4; $i++) {
        $raw = (& $Phone adb exec-out uiautomator dump /dev/tty 2>&1 | Out-String)
        if ($raw.IndexOf('</hierarchy>') -lt 0) {
            # Run 1065: no dump for 60 s on the 2nd and 3rd projects while the editor was up. Keep what the phone said, and try
            # the emulator's way (a file, then read it back).
            $said = ($raw -replace '\s+', ' ').Trim(); if ($said.Length -gt 200) { $said = $said.Substring(0, 200) }
            if (-not $script:DumpErrors.ContainsKey($said)) { $script:DumpErrors[$said] = 1; Add-Detail "screen dump to the terminal failed: '$said'" }
            $f = (& $Phone adb shell "uiautomator dump $DevTmp/TEST_stu8_ui.xml 2>&1" | Out-String)
            $raw = (& $Phone adb exec-out cat "$DevTmp/TEST_stu8_ui.xml" 2>&1 | Out-String)
            if ($raw.IndexOf('</hierarchy>') -lt 0) {
                $said2 = ($f -replace '\s+', ' ').Trim(); if ($said2.Length -gt 200) { $said2 = $said2.Substring(0, 200) }
                if (-not $script:DumpErrors.ContainsKey("file: $said2")) { $script:DumpErrors["file: $said2"] = 1; Add-Detail "screen dump to a file failed too: '$said2'" }
            }
        }
        $a = $raw.IndexOf('<?xml'); $b = $raw.LastIndexOf('</hierarchy>')
        if ($a -ge 0 -and $b -gt $a) {
            try {
                $x = [xml]($raw.Substring($a, $b + 12 - $a))
                $list = New-Object System.Collections.ArrayList
                foreach ($n in $x.SelectNodes('//node')) {
                    if ($n.bounds -match '\[(\d+),(\d+)\]\[(\d+),(\d+)\]') {
                        $l = [int]$Matches[1]; $t = [int]$Matches[2]; $r = [int]$Matches[3]; $bt = [int]$Matches[4]
                        [void]$list.Add([pscustomobject]@{ Id = "$($n.'resource-id')"; Text = "$($n.text)"; Desc = "$($n.'content-desc')"
                            L = $l; T = $t; R = $r; B = $bt; X = [int](($l + $r) / 2); Y = [int](($t + $bt) / 2) })
                    }
                }
                if ($list.Count -gt 0) {
                    $script:ScreenW = ($list | Measure-Object -Property R -Maximum).Maximum
                    $script:ScreenH = ($list | Measure-Object -Property B -Maximum).Maximum
                    return , @($list.ToArray())
                }
            } catch { }
        }
        Start-Sleep -Seconds 2
    }
    return $null
}
function Find-Node($nodes, [string]$needle) {
    if (-not $nodes) { return $null }
    $hit = $nodes | Where-Object { $_.Id -like "*/$needle" } | Select-Object -First 1
    if (-not $hit) { $hit = $nodes | Where-Object { $_.Id -like "*$needle*" } | Select-Object -First 1 }
    return $hit
}
function Find-Words($nodes, [string]$pattern) {
    if (-not $nodes) { return $null }
    return ($nodes | Where-Object { $_.Text -match $pattern -or $_.Desc -match $pattern } | Select-Object -First 1)
}
function Save-Nodes($nodes, [string]$tag) {
    if (-not $nodes) { return }
    ($nodes | Where-Object { $_.Text -or $_.Desc -or $_.Id } | ForEach-Object { "$($_.X),$($_.Y)  [$($_.Id)]  $($_.Text)|$($_.Desc)  ($($_.L),$($_.T),$($_.R),$($_.B))" }) | Out-File -LiteralPath (Join-Path $Out "$tag.txt") -Encoding utf8
}
# the transport clock's text: the first mm:ss (or mm:ss.s) text or description on a fresh dump
function Read-Clock {
    $n = Get-Screen
    if (-not $n) { Start-Sleep 1; $n = Get-Screen }
    if (-not $n) { return '' }
    foreach ($x in $n) {
        foreach ($t in @($x.Text, $x.Desc)) {
            if ($t -match '\d{2}:\d{2}(\.\d+)?') { return $Matches[0] }
        }
    }
    return ''
}
function Get-Density {
    $o = (& $Phone adb shell wm density | Out-String)
    if ($o -match '(\d+)\s*$') { return [int]$Matches[1] }
    return 0
}
function Tap-At([int]$x, [int]$y) { & $Phone tap $x $y | Out-Null }

# 12-16: the editor's screen dump fails on the Note 9 ("null root node", runs 1075/1077/1081; another session is fixing
# it), so this entry no longer waits for a dump. The play button's place on the Note 9 is read off run 1075's picture
# of this editor on this project (the pause bars centred at 540,1473; runs 1066-1068's dumps of the older layout had
# 540,1534), and the editor is judged in front by the window list. Each tap is checked by the playhead trace.
$PlayX = 540
$PlayY = 1473
function Open-EditorFast([string]$Id) {
    & $Phone key KEYCODE_HOME | Out-Null
    & $Phone shell-write am force-stop $Pkg | Out-Null
    Start-Sleep 3
    & $Phone adb logcat -c | Out-Null
    $o = (& $Phone start $Door -e room studio -e project_id $Id --ez stu5a_timing_trace true 2>&1 | Out-String)
    Add-Content -LiteralPath (Join-Path $Out "open-$Id.txt") -Value $o -Encoding utf8
    Assert-NoPrompt
    $deadline = (Get-Date).AddSeconds(40)
    while ((Get-Date) -lt $deadline) {
        $focus = (& $Phone adb shell "dumpsys window | grep mCurrentFocus" | Out-String)
        if ($focus -match 'FaditorEditorActivity') {
            Start-Sleep 2      # its first layout and the player's preparing
            Assert-NoPrompt
            Save-Shot 'switch_open' | Out-Null
            return $true
        }
        Start-Sleep 1
    }
    Add-Detail "open $Id : the editor was not in front after 40 s; in front: $(($focus -replace '\s+', ' ').Trim())"
    return $false
}

# Open one of our TEST projects through the debug door and wait for the editor. Returns the screen (nodes) or $null.
function Open-Project([string]$Id, [int]$Settle) {
    & $Phone key KEYCODE_HOME | Out-Null
    & $Phone shell-write am force-stop $Pkg | Out-Null
    Start-Sleep 3
    & $Phone adb logcat -c | Out-Null
    $o = (& $Phone start $Door -e room studio -e project_id $Id --ez stu5a_timing_trace true 2>&1 | Out-String)
    $code = $LASTEXITCODE
    Add-Content -LiteralPath (Join-Path $Out "open-$Id.txt") -Value $o -Encoding utf8
    if ($code -eq 7) {
        # Once the door was not in front after 10 s and the home screen was (run 1067): one more start, said so.
        Add-Detail "open $Id : the first start did not come to the front; started once more"
        & $Phone key KEYCODE_HOME | Out-Null
        Start-Sleep 5
        $o = (& $Phone start $Door -e room studio -e project_id $Id --ez stu5a_timing_trace true 2>&1 | Out-String)
        $code = $LASTEXITCODE
        Add-Content -LiteralPath (Join-Path $Out "open-$Id.txt") -Value $o -Encoding utf8
    }
    if ($code -ne 0) { Add-Detail "open $Id : phone.ps1 start exited $code ($o)"; return $null }
    Assert-NoPrompt
    $nodes = $null
    $deadline = (Get-Date).AddSeconds(60)
    while ((Get-Date) -lt $deadline) {
        $nodes = Get-Screen
        if ($nodes -and (Find-Node $nodes 'btn_play_pause') -and (Find-Node $nodes 'editor_timeline_view')) { break }
        $nodes = $null
        Start-Sleep 3
    }
    if ($nodes) { $script:EditorNodes = $nodes }
    if (-not $nodes) {
        # The same editor on the same phone puts its controls in the same places: when no dump comes but the window list says the
        # editor is in front, the places an earlier dump of this run found are used (and said so).
        $focus = (& $Phone adb shell "dumpsys window | grep mCurrentFocus" | Out-String)
        if ($focus -match 'FaditorEditorActivity' -and $script:EditorNodes) {
            Add-Detail "open $Id : no screen dump in 60 s; the window list has the editor in front, so the play button and the timeline are taken from the first project's dump"
            Start-Sleep $Settle
            return $script:EditorNodes
        }
        Add-Detail "open $Id : no screen dump in 60 s; in front: $(($focus -replace '\s+', ' ').Trim())"
        return $null
    }
    $script:EditorNodes = $nodes
    Start-Sleep $Settle
    Assert-NoPrompt
    for ($k = 0; $k -lt 2; $k++) {
        $nodes = Get-Screen
        $g = $null
        if ($nodes) { $g = $nodes | Where-Object { $_.Text -ieq 'Got it' -or $_.Desc -ieq 'Got it' } | Select-Object -First 1 }
        if (-not $g) { break }
        Tap-At $g.X $g.Y
        Start-Sleep 2
    }
    $after = Get-Screen
    if ($after -and (Find-Node $after 'btn_play_pause')) { return $after }
    return $nodes
}

# A gesture that must run WHILE this script takes pictures: a device shell command in a background job (still through
# phone.ps1). The command writes the TEST stage file when its held part begins; Wait-Stage polls for it.
function Start-Gesture([string]$cmd) {
    & $Phone shell-write rm -f $Stage | Out-Null
    return (Start-Job -ScriptBlock { param($p, $c) (& $p adb shell $c 2>&1 | Out-String) } -ArgumentList $Phone, $cmd)
}
function Wait-Stage($job, [int]$maxSec) {
    $t0 = Get-Date
    while (((Get-Date) - $t0).TotalSeconds -lt $maxSec) {
        $o = (& $Phone adb shell ls $Stage | Out-String)
        if ($o -match 'TEST_stu8_stage' -and $o -notmatch 'No such file') { return $true }
        if ($job.State -ne 'Running') { return $false }
        Start-Sleep -Milliseconds 700
    }
    return $false
}
function Finish-Gesture($job, [int]$maxSec, [string]$tag) {
    $null = Wait-Job $job -Timeout $maxSec
    if ($job.State -eq 'Running') { Stop-Job $job; Add-Detail "$tag : the gesture job had to be stopped after $maxSec s" }
    $o = (Receive-Job $job | Out-String)
    Remove-Job $job -Force
    Add-Content -LiteralPath (Join-Path $Out "gesture-$tag.txt") -Value $o -Encoding utf8
}

function Get-Log { return (& $Phone adb logcat -d | Out-String) }
# The film's own playhead in ms, from the editor's trace (one "tick head=<ms>" line a tick while it plays); -1: no tick yet.
function Get-Head {
    $t = (& $Phone adb logcat -d -s PreviewTiming:I | Out-String)
    $m = [regex]::Matches($t, 'tick head=(\d+)')
    if ($m.Count -eq 0) { return -1 }
    return [long]$m[$m.Count - 1].Groups[1].Value
}
# Wait until the playhead has reached $ms. The wall clock will not do: how long a film takes to start is the phone's own
# business (the emulator ran at 0.8 of the wall clock over its first stretch). Returns the playhead read, or -1 when the
# trace is silent (no tick at all in 8 s: an app whose door does not pass the trace on) or $maxSec is over.
function Wait-Head([long]$ms, [int]$maxSec) {
    $t0 = Get-Date; $seen = $false
    while (((Get-Date) - $t0).TotalSeconds -lt $maxSec) {
        $h = Get-Head
        if ($h -ge 0) { $seen = $true }
        if ($h -ge $ms) { return $h }
        if (-not $seen -and ((Get-Date) - $t0).TotalSeconds -gt 8) { return -1 }
        Start-Sleep -Milliseconds 150
    }
    return -1
}
function Test-NoCrash([string]$Check) {
    $log = Get-Log
    $n = ([regex]::Matches($log, 'FATAL EXCEPTION')).Count
    Add-Verdict $Check ($n -eq 0) 'no crash on the way'
}

# Put a TEST project on the phone: its json and its media into the app's own project folder (run-as). The ids are new
# each run, so there is no leftover to remove (and the phone's delete guard refuses a folder delete: run 1064's seeding
# began with one, the whole command was refused and no project landed).
function Seed-Project([string]$Id, [string]$Json, [string[]]$Media) {
    Assert-TestId $Id
    $d = "$ProjDir/$Id"
    & $Phone adb push $Json "$DevTmp/TEST_stu8_$Id.json" | Out-Null
    $cmd = "run-as $Pkg mkdir -p $d && run-as $Pkg cp $DevTmp/TEST_stu8_$Id.json $d/project.json"
    foreach ($m in $Media) { $cmd += " && run-as $Pkg cp $DevTmp/$m $d/$m" }
    $said = (& $Phone shell-write $cmd 2>&1 | Out-String)
    $ls = (& $Phone adb shell "run-as $Pkg ls $d 2>&1" | Out-String)
    $ok = $ls -match 'project\.json'
    foreach ($m in $Media) { if ($ls -notmatch [regex]::Escape($m)) { $ok = $false } }
    Add-Detail "seed $Id : $(($ls -split '\s+' | Where-Object { $_ }) -join ' ')"
    # Run 1066: the third project did not land and nothing said why. What the phone said is kept when it fails.
    if (-not $ok) { Add-Detail "seed $Id did not land; the copy said: '$((($said -replace '\s+', ' ').Trim()))'" }
    return $ok
}


function Remove-TestFiles {
    # ONLY names with TEST in them: the TEST film inside our project folder and our files in /data/local/tmp.
    & $Phone key KEYCODE_HOME | Out-Null
    & $Phone shell-write am force-stop $Pkg | Out-Null
    Start-Sleep 2
    Assert-TestId $IdSwitch
    $inside = @($MediaFiles | ForEach-Object { "$ProjDir/$IdSwitch/$_" }) -join ' '
    & $Phone shell-write "run-as $Pkg rm -f $inside" | Out-Null
    & $Phone shell-write rm -f "$DevTmp/TEST_stu8_$IdSwitch.json" | Out-Null
    foreach ($m in $MediaFiles) { & $Phone shell-write rm -f "$DevTmp/$m" | Out-Null }
    $left = (& $Phone adb shell "run-as $Pkg ls $ProjDir/$IdSwitch" 2>$null | Out-String)
    if ($left -match 'TEST_stu8_') { Add-Result "FAIL cleanup: the TEST film is still in the project folder" }
    else { Add-Result "PASS cleanup: the TEST film and the TEST files in /data/local/tmp are gone (the project folder $IdSwitch stays: the delete guard refuses folders)" }
    if (Test-Path -LiteralPath $Work) { Remove-Item -LiteralPath $Work -Recurse -Force -ErrorAction SilentlyContinue }
}

function Write-SwitchProject([string]$Id, [string]$Path) {
    $p = [ordered]@{
        schemaVersion = 7; id = $Id; name = $Id; createdAt = 1795889329454; lastModified = 1795889706543
        timeline = [ordered]@{
            clips = @(1..$Clips | ForEach-Object { [ordered]@{ id = "es-clip-0000-4000-8000-00000000000$_"; name = "film $_"
                sourceUri = "project://$($MediaFiles[$_ - 1])"
                inPointMs = 0; outPointMs = 28000; sourceDurationMs = 28000; speedMultiplier = 1.0; audioMuted = $false
                volumeLevel = 1.0; rotationDegrees = 0; flipHorizontal = $false; flipVertical = $false
                cropPreset = 'none'; cropLeft = 0.0; cropTop = 0.0; cropRight = 1.0; cropBottom = 1.0
                loopMode = 2; loopBeforeMs = 0; loopAfterMs = 28000 } })
            overlayClips = @(); rippleMode = 'ripple'; textOverlays = @(); audioClips = @()
        }
        canvasPreset = 'original'
        exportSettings = [ordered]@{ resolution = 'ORIGINAL'; quality = 'HIGH'; format = 'MP4'; cleanAudio = $false }
    }
    [IO.File]::WriteAllText($Path, ($p | ConvertTo-Json -Depth 8 -Compress))
}

# The app's sound players in Android's own list, and how many are playing.
function Get-Players {
    $all = (& $Phone adb shell dumpsys audio | Out-String) -split "`n"
    return @($all | Where-Object { $_ -match "u/pid:$($script:AppUid)/" } |
        ForEach-Object { ($_ -replace 'attr:.*', '').Trim() })
}
# Why the app is not in front: its start, death or refusal in the system log (runs 1076/1077 ended on Home).
function Save-WhyLog([string]$Name) {
    $lines = (& $Phone adb logcat -d -v time 2>&1 | Out-String) -split "`n" |
        Where-Object { $_ -match 'fadcam|AndroidRuntime|ActivityManager|ActivityTaskManager|lowmemorykiller|DEBUG' } |
        Select-Object -Last 400
    Set-Content -LiteralPath (Join-Path $Out "$Name-log.txt") -Value $lines -Encoding utf8
    $crash = (& $Phone adb logcat -b crash -d 2>&1 | Out-String)
    Add-Content -LiteralPath (Join-Path $Out "$Name-log.txt") -Value "--- crash buffer ---`n$crash" -Encoding utf8
}
function Get-Started { return @(Get-Players | Where-Object { $_ -match 'state:started' }).Count }

function Measure-Switch {
    if (-not (Seed-Project $IdSwitch (Join-Path $Work 'switch.json') $MediaFiles)) { Add-Result 'FAIL setup: the TEST project did not land in the app (details.txt)'; return }
    & $Phone adb logcat -c | Out-Null
    if (-not (Open-EditorFast $IdSwitch)) { Save-Shot 'switch_no_editor' | Out-Null; Save-WhyLog 'switch_no_editor'; Write-Mem 'no editor'; Add-Result "FAIL setup: the editor did not come to the front on the TEST project (open-$IdSwitch.txt)"; return }
    Write-Mem 'editor in front'
    $play = [pscustomobject]@{ X = $PlayX; Y = $PlayY }
    $before = Get-Bakes
    Add-Detail "reversed copies made before play: $before of $Clips"
    if ($before -ge $Clips) {
        ((Get-Log) -split "`n" | Where-Object { $_ -match 'Reverse bake OK|Baking reversed' } | Select-Object -Last 6) | ForEach-Object { Add-Detail "log: $($_.Trim())" }
        Add-Result 'FAIL switch-staged: every reversed copy was made before play (the switch must come while the film plays); try again'; return }
    Tap-At $play.X $play.Y
    $t0 = Get-Now
    Start-Sleep 3
    $headOld = Get-Head
    # The editor may still be loading when the first tap lands: tap again only while no playhead tick has come (a second
    # tap on a playing film would pause it).
    for ($k = 0; $k -lt 3 -and $headOld -lt 0; $k++) {
        Add-Detail "no playhead tick 3 s after the tap at $($play.X),$($play.Y); tapping again"
        Tap-At $play.X $play.Y; $t0 = Get-Now; Start-Sleep 3; $headOld = Get-Head
    }
    Write-Mem '3 s after play'
    Add-Detail "3 s after play: playhead $headOld ms; app sound players: $((Get-Players) -join ' | ')"
    # Run 1072 listed no player while the film played: keep Android's raw lines (uid $($script:AppUid)) to see why.
    $rawAudio = @((& $Phone adb shell dumpsys audio | Out-String) -split "`n" | Where-Object { $_ -match 'AudioPlaybackConfiguration|u/pid' } | Select-Object -First 12)
    foreach ($l in $rawAudio) { Add-Detail "audio raw: $(($l -replace 'attr:.*', '').Trim())" }
    Save-Shot 'switch_playing' | Out-Null
    # Wait by the wall clock (run 1072: 300 full log reads took over 10 min and the runner cut the entry), with a line
    # every 30 s so the runner sees it is alive.
    $switched = $false
    $tWait = Get-Now
    $nextBeat = 30
    while (((Get-Now) - $tWait) -lt 170) {   # three clips of 28 s, each with a 28 s backward leg: 2:48
        if ((Get-Bakes) -ge $Clips) { $switched = $true; break }
        $since = (Get-Now) - $tWait
        if ($since -ge $nextBeat) {
            Add-Detail "waiting for the switch: $([math]::Round($since)) s, playhead $(Get-Head) ms"; Write-Mem "waiting $([math]::Round($since)) s"; $nextBeat += 30
            if (-not ((& $Phone adb shell pidof $Pkg | Out-String).Trim())) {
                Save-Shot 'switch_app_gone' | Out-Null; Save-WhyLog 'switch_app_gone'
                Add-Result "FAIL setup: the app is no longer running $([math]::Round($since)) s into the wait (switch_app_gone-log.txt, mem.txt)"; return }
        }
        Start-Sleep 2
    }
    $log = Get-Log
    ($log -split "`n" | Where-Object { $_ -match 'Reverse bake|rebuilding gapless|Engine switch|no longer gapless|ReversedSegCache.*(Baked|failed)' } | Select-Object -Last 8) |
        ForEach-Object { Add-Detail "log: $($_.Trim())" }
    if (-not $switched) { Save-Shot 'switch_never' | Out-Null; Add-Verdict 'switch-came' $false 'the reverse bake landed and the editor switched to the engine (waited 170 s, the whole film)'; return }
    $tSwitch = [math]::Round((Get-Now) - $t0, 1)
    $headAtSwitch = Get-Head
    Add-Verdict 'switch-while-playing' ($headAtSwitch -gt $headOld -and $headOld -gt 0) "the switch came while the film played ($tSwitch s after play; the playhead went $headOld -> $headAtSwitch ms)"
    Start-Sleep 3
    $headAfter = Get-Head
    $n = Get-Started
    Write-Mem '3 s after the switch'
    Add-Detail "3 s after the switch: playhead $headAfter ms; app sound players: $((Get-Players) -join ' | ')"
    Save-Shot 'switch_after' | Out-Null
    Add-Verdict 'switch-plays-on' ($headAfter -gt $headAtSwitch) "after the switch the film plays on from where it was (the playhead $headAtSwitch -> $headAfter ms)"
    Add-Verdict 'switch-one-player' ($n -eq 1) "after the switch ONE sound player plays the film ($n started; two = the old player left playing under the engine)"
    Tap-At $play.X $play.Y
    Start-Sleep 3
    $nP = Get-Started
    $h1 = Get-Head; Start-Sleep 3; $h2 = Get-Head
    Add-Detail "after pause: app sound players: $((Get-Players) -join ' | '); playhead $h1 then $h2 ms"
    Save-Shot 'switch_paused' | Out-Null
    Write-Mem 'after pause'
    Add-Verdict 'switch-pause-silences' ($nP -eq 0) "pause stops every sound player of the app ($nP still started)"
    Add-Verdict 'switch-pause-holds' ($h1 -eq $h2) "pause holds the playhead ($h1 then $h2 ms)"
    ((Get-Log) -split "`n" | Where-Object { $_ -match 'Engine switch:' } | Select-Object -Last 2) | ForEach-Object { Add-Detail "log: $($_.Trim())" }
    [IO.File]::WriteAllText((Join-Path $Out 'switch_logcat.txt'), (Get-Log))
    Test-NoCrash 'switch-no-crash'
}

# ---------------------------------------------------------------------------------------------------------------------
# Setup
# ---------------------------------------------------------------------------------------------------------------------
$ffmpegCmd = Get-Command ffmpeg -ErrorAction SilentlyContinue
if (-not $ffmpegCmd) { Add-Result 'FAIL setup: ffmpeg missing'; exit 0 }
$pyCmd = Get-Command python -ErrorAction SilentlyContinue
if (-not $pyCmd) { Add-Result 'FAIL setup: python missing'; exit 0 }
$script:PyExe = $pyCmd.Source
if ((& $script:PyExe -c 'import sys; print(sys.version_info[0])' | Out-String).Trim() -ne '3') { Add-Result 'FAIL setup: python missing (python on PATH is not Python 3)'; exit 0 }
if (-not (Test-Path -LiteralPath $Helper)) { Add-Result "FAIL setup: stu8_shotmath.py missing at $Helper"; exit 0 }
if (-not (Test-Path -LiteralPath $Phone)) { Add-Result "FAIL setup: phone.ps1 missing at $Phone"; exit 0 }
if (-not (Test-Path -LiteralPath $Apk)) { Add-Result "FAIL setup: APK missing at $Apk"; exit 0 }

& $Phone holds *> (Join-Path $Out 'holds.txt')
if ($LASTEXITCODE -ne 0) { Add-Result 'FAIL setup: the queue does not hold the phone (holds.txt)'; exit 0 }

try {
    Write-Temp 'start'
    Assert-NoPrompt
    & $Phone key KEYCODE_HOME | Out-Null          # Home first: an install ends the app, and Home saves an open drawing
    Start-Sleep 2
    & $Phone install $Apk *> (Join-Path $Out 'install.txt')
    $inst = Get-Content -LiteralPath (Join-Path $Out 'install.txt') -Raw
    if ($inst -notmatch 'Success|install skipped') { Add-Result 'FAIL setup: install did not report Success (install.txt)'; throw 'STOP' }
    Add-Result 'PASS install: the APK is on the phone (an update over the installed app)'
    $script:AppUid = ((& $Phone adb shell dumpsys package $Pkg | Out-String) | Select-String -Pattern 'userId=(\d+)').Matches[0].Groups[1].Value
    if (-not $script:AppUid) { Add-Result "FAIL setup: the app's user id was not found (for its sound players)"; throw 'STOP' }

    New-Item -ItemType Directory -Force $Work | Out-Null
    & ffmpeg -loglevel error -y -f lavfi -i 'testsrc2=size=960x540:rate=60:duration=28' -f lavfi -i 'sine=frequency=440:sample_rate=44100:duration=28' `
        -c:v libx264 -preset veryfast -g 60 -pix_fmt yuv420p -c:a aac -b:a 96k -shortest (Join-Path $Work $Film) | Out-Null
    if (-not (Test-Path -LiteralPath (Join-Path $Work $Film))) { Add-Result 'FAIL setup: ffmpeg could not make the TEST film'; throw 'STOP' }
    foreach ($m in $MediaFiles) { Copy-Item -LiteralPath (Join-Path $Work $Film) -Destination (Join-Path $Work $m) -Force }
    Write-SwitchProject $IdSwitch (Join-Path $Work 'switch.json')
    foreach ($m in $MediaFiles) { & $Phone adb push (Join-Path $Work $m) "$DevTmp/$m" | Out-Null }
    $script:Pushed = $true
    $chmodArgs = @('shell-write', 'chmod', '644') + @($MediaFiles | ForEach-Object { "$DevTmp/$_" })
    & $Phone @chmodArgs | Out-Null

    Measure-Switch
}
catch {
    if ("$_" -ne 'STOP') { Add-Result "FAIL the script stopped: $_" }
}
finally {
    try { if ($script:Pushed) { Remove-TestFiles } } catch { Add-Result "INFO cleanup did not finish: $_" }
    try { Write-Temp 'end' } catch { }
    try { & $Phone key KEYCODE_HOME | Out-Null } catch { }
}
exit 0
