param([string]$Out)
# PORTABLE (12-11 owner rule): controls found by id and words from the app's own screen dump, no fixed coordinates;
# sha256 guard on the APK (the copy phone-queue-add.ps1 made); runs on any queue device.
# STU-8h, the one edit bracket, on a phone (any device: it reads the screen and finds controls by id and words).
# A TEST project: two 6 s TEST films, a text over the second clip at 8-10 s (ripple, the default). Through the real
# editor: Add, "Black clip", OK (a black clip goes in before the second clip), then Undo. The verdict is read from the
# saved project, not the screen: after the insert the text must start later by the black clip's length (it stays
# over its footage); after Undo it must be back at 8 s exactly. The editor's own check (EDITBRACKET lines in the log)
# must report no problem. Pictures of the timeline are kept for the owner's look.
# Method as stu8-sound-lane-note9.ps1 (whose helpers this copies): the TEST project is written into the app's own
# files through run-as and opened through the debug door; only TEST files are put on the phone and only those are
# removed. Nothing is uninstalled or cleared, no setting is changed, no monkey, no rotation.
# Result lines: "PASS <check>: ...", "FAIL <check>: ...", "LOOK <check>: <picture>", "INFO <check>: ...".

$ErrorActionPreference = 'Continue'
[System.Threading.Thread]::CurrentThread.CurrentCulture = [System.Globalization.CultureInfo]::InvariantCulture

$Apk   = 'C:\+Projects\JoyCreator\.claude\worktrees\stu8h-edit-bracket-ac6239\build\cloud\joycreator-defaultDebug-d839ce78f\app-default-arm64-v8a-debug.apk'
$Phone = 'C:\+Projects\JoyCreator\.claude\worktrees\stu8h-edit-bracket-ac6239\tools\phone.ps1'

$Pkg      = 'com.fadcam.beta'
$Door     = "$Pkg/com.fadcam.ui.RoomDoorActivity"
$Work     = Join-Path $env:TEMP 'TEST_stu8_bracket_work'
$DevTmp   = '/data/local/tmp'
$ProjDir  = 'files/faditor/projects'
$RunTag   = Get-Date -Format 'HHmm'
$Id       = "TEST-stu8-bracket-$RunTag"
$MediaFiles = @('TEST_stu8_bracket.mp4')
$TextId   = 'stu8h-text-0000-4000-8000-000000000003'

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

function Assert-TestId([string]$Id) {
    if ($Id -notmatch '^TEST-stu8-[a-z]+-\d{4}$') { throw "not one of this entry's TEST ids: '$Id'" }
}

function Write-Temp([string]$when) {
    try {
        $t = (& $Phone adb shell dumpsys battery | Out-String)
        $m = [regex]::Match($t, 'temperature:\s*(-?\d+)')
        $c = if ($m.Success) { [math]::Round([int]$m.Groups[1].Value / 10.0, 1) } else { 'unknown' }
        Add-Content -LiteralPath (Join-Path $Out 'temps.txt') -Value "$when : battery temperature $c C" -Encoding utf8
    } catch { Add-Content -LiteralPath (Join-Path $Out 'temps.txt') -Value "$when : battery temperature not read ($_)" -Encoding utf8 }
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
function Get-Log { return (& $Phone adb logcat -d | Out-String) }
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


# The saved project, read back: @(clip count, the text's start, the clips' track length); -1s when unreadable.
function Read-Saved([string]$tag) {
    $raw = (& $Phone adb shell "run-as $Pkg cat $ProjDir/$Id/project.json" 2>&1 | Out-String)
    [IO.File]::WriteAllText((Join-Path $Out "project-$tag.json"), $raw)
    try { $p = $raw | ConvertFrom-Json } catch { return @(-1, -1, -1) }
    $clips = @($p.timeline.clips)
    $text = @($p.timeline.textOverlays | Where-Object { $_.id -eq $TextId }) | Select-Object -First 1
    $len = 0
    foreach ($c in $clips) {
        $sp = 1.0
        if ($c.speedMultiplier) { $sp = [double]$c.speedMultiplier }
        $len += [long](([double]$c.outPointMs - [double]$c.inPointMs) / $sp)
    }
    $start = -1
    if ($text) { $start = [long]$text.startMs }
    return @($clips.Count, $start, $len)
}

function Write-Project([string]$Path) {
    $clips = @()
    foreach ($n in 1, 2) {
        $clips += [ordered]@{ id = "stu8h-clip-0000-4000-8000-00000000000$n"; sourceUri = 'project://TEST_stu8_bracket.mp4'
            inPointMs = 0; outPointMs = 6000; sourceDurationMs = 6000; speedMultiplier = 1.0; audioMuted = $true; volumeLevel = 1.0
            rotationDegrees = 0; flipHorizontal = $false; flipVertical = $false; cropPreset = 'none'
            cropLeft = 0.0; cropTop = 0.0; cropRight = 1.0; cropBottom = 1.0 }
    }
    $p = [ordered]@{
        schemaVersion = 7; id = $Id; name = $Id; createdAt = 1795889329454; lastModified = 1795889706543
        timeline = [ordered]@{
            clips = $clips; overlayClips = @(); audioClips = @(); rippleMode = 'ripple'
            textOverlays = @([ordered]@{ id = $TextId; text = 'TEST over clip 2'; colorInt = -1; centerX = 0.5; centerY = 0.3; sizeFraction = 0.08
                startMs = 8000; endMs = 10000 })
        }
        canvasPreset = 'original'
        exportSettings = [ordered]@{ resolution = 'ORIGINAL'; quality = 'HIGH'; format = 'MP4'; cleanAudio = $false }
    }
    [IO.File]::WriteAllText($Path, ($p | ConvertTo-Json -Depth 8 -Compress))
}

function Remove-TestFiles {
    & $Phone key KEYCODE_HOME | Out-Null
    & $Phone shell-write am force-stop $Pkg | Out-Null
    Start-Sleep 2
    Assert-TestId $Id
    $inside = @($MediaFiles | ForEach-Object { "$ProjDir/$Id/$_" }) -join ' '
    & $Phone shell-write "run-as $Pkg rm -f $inside" | Out-Null
    & $Phone shell-write rm -f "$DevTmp/TEST_stu8_$Id.json" | Out-Null
    foreach ($m in $MediaFiles) { & $Phone shell-write rm -f "$DevTmp/$m" | Out-Null }
    Add-Result "INFO cleanup: the TEST film and the TEST files in /data/local/tmp removed (the project folder $Id stays: the delete guard refuses folders)"
    if (Test-Path -LiteralPath $Work) { Remove-Item -LiteralPath $Work -Recurse -Force -ErrorAction SilentlyContinue }
}

function Get-W { if ($script:ScreenW -gt 0) { return $script:ScreenW } else { return 1080 } }
function Get-H { if ($script:ScreenH -gt 0) { return $script:ScreenH } else { return 2220 } }

# A control by id, sliding the tool strip along (right to left, then back) when it is not in sight.
function Find-Tool([string]$id) {
    for ($k = 0; $k -lt 6; $k++) {
        $n = Get-Screen
        $hit = Find-Node $n $id
        if ($hit) { return $hit }
        $any = $null
        if ($n) { $any = $n | Where-Object { $_.Id -like '*/tool_*' } | Select-Object -First 1 }
        if (-not $any) { Start-Sleep 2; continue }
        $w = Get-W
        if ($k -lt 3) { & $Phone swipe ([int]($w * 0.85)) $any.Y ([int]($w * 0.15)) $any.Y 400 | Out-Null }
        else { & $Phone swipe ([int]($w * 0.15)) $any.Y ([int]($w * 0.85)) $any.Y 400 | Out-Null }
        Start-Sleep 1
    }
    return $null
}
# Words on a sheet, sliding the sheet up when they are not in sight.
function Find-OnSheet([string]$pattern) {
    for ($k = 0; $k -lt 5; $k++) {
        $n = Get-Screen
        $hit = Find-Words $n $pattern
        if ($hit) { return $hit }
        $w = Get-W; $h = Get-H
        & $Phone swipe ([int]($w / 2)) ([int]($h * 0.85)) ([int]($w / 2)) ([int]($h * 0.45)) 500 | Out-Null
        Start-Sleep 2
    }
    return $null
}

# ---------------------------------------------------------------------------------------------------------------------
# Setup
# ---------------------------------------------------------------------------------------------------------------------
$ffmpegCmd = Get-Command ffmpeg -ErrorAction SilentlyContinue
if (-not $ffmpegCmd) { Add-Result 'FAIL setup: ffmpeg missing'; exit 0 }
if (-not (Test-Path -LiteralPath $Phone)) { Add-Result "FAIL setup: phone.ps1 missing at $Phone"; exit 0 }
if (-not (Test-Path -LiteralPath $Apk)) { Add-Result "FAIL setup: APK missing at $Apk"; exit 0 }
if (Test-Path -LiteralPath "$Apk.sha256") {
    $want = (Get-Content -LiteralPath "$Apk.sha256" -Raw).Trim().ToLower()
    if ((Get-FileHash -LiteralPath $Apk -Algorithm SHA256).Hash.ToLower() -ne $want) { Add-Result 'FAIL setup: APK sha256 differs from the one queued'; exit 0 }
}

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

    New-Item -ItemType Directory -Force $Work | Out-Null
    $film = Join-Path $Work 'TEST_stu8_bracket.mp4'
    & ffmpeg -loglevel error -y -f lavfi -i 'testsrc2=size=1280x720:rate=30:duration=6' -c:v libx264 -preset veryfast `
        -pix_fmt yuv420p -g 30 $film | Out-Null
    if (-not (Test-Path -LiteralPath $film)) { Add-Result 'FAIL setup: ffmpeg could not make the TEST film'; throw 'STOP' }
    Write-Project (Join-Path $Work 'bracket.json')
    foreach ($m in $MediaFiles) { & $Phone adb push (Join-Path $Work $m) "$DevTmp/$m" | Out-Null }
    $script:Pushed = $true
    & $Phone shell-write chmod 644 "$DevTmp/TEST_stu8_bracket.mp4" | Out-Null
    if (-not (Seed-Project $Id (Join-Path $Work 'bracket.json') $MediaFiles)) { Add-Result 'FAIL setup: the TEST project did not land in the app (details.txt)'; throw 'STOP' }

    $nodes = Open-Project $Id 6
    if (-not $nodes) { Save-Shot 'no_editor' | Out-Null; Add-Result "FAIL setup: the editor did not open on the TEST project (open-$Id.txt)"; throw 'STOP' }
    $shotOpen = Save-Shot 'opened'
    $s0 = Read-Saved 'opened'
    Add-Detail "as opened: clips $($s0[0]), text at $($s0[1]) ms, clips $($s0[2]) ms long"
    Add-Verdict 'opened' ($s0[0] -eq 2 -and $s0[1] -eq 8000) "the project opens with two clips and the text at 8 s (got $($s0[0]) clips, text at $($s0[1]))"
    & $Phone adb logcat -c | Out-Null

    # insert: Add, "Black clip", OK
    $add = Find-Tool 'tool_add_asset'
    if (-not $add) { Save-Shot 'no_add' | Out-Null; Add-Result 'FAIL insert: the Add tool is not found'; throw 'STOP' }
    Tap-At $add.X $add.Y; Start-Sleep 2
    $black = Find-OnSheet 'Black clip'
    if (-not $black) { Save-Shot 'no_black_row' | Out-Null; Add-Result 'FAIL insert: the "Black clip" row is not found on the Add sheet'; throw 'STOP' }
    Tap-At $black.X $black.Y; Start-Sleep 2
    $ok = Find-Words (Get-Screen) '^(OK|Ok)$'
    if (-not $ok) { Save-Shot 'no_ok' | Out-Null; Add-Result 'FAIL insert: the length prompt has no OK'; throw 'STOP' }
    Tap-At $ok.X $ok.Y; Start-Sleep 5
    $shotIns = Save-Shot 'inserted'
    $s1 = Read-Saved 'inserted'
    $added = $s1[2] - $s0[2]
    Add-Detail "after the insert: clips $($s1[0]), text at $($s1[1]) ms, clips $($s1[2]) ms long (+$added)"
    Add-Verdict 'insert' ($s1[0] -eq 3 -and $added -gt 0) "a black clip went in ($($s1[0]) clips, $added ms longer)"
    Add-Verdict 'insert-layer' ($added -gt 0 -and $s1[1] -eq (8000 + $added)) "the text moved with its clip: at $($s1[1]) ms, its footage at $(8000 + $added) ms"
    Add-Result "LOOK insert: $(Split-Path $shotIns -Leaf) (the text bar sits over the second film clip, after the black clip)"

    # Undo
    $undo = Find-Tool 'btn_undo'
    if (-not $undo) { Save-Shot 'no_undo' | Out-Null; Add-Result 'FAIL undo: the Undo button is not found'; throw 'STOP' }
    Tap-At $undo.X $undo.Y; Start-Sleep 5
    $shotUndo = Save-Shot 'undone'
    $s2 = Read-Saved 'undone'
    Add-Detail "after Undo: clips $($s2[0]), text at $($s2[1]) ms, clips $($s2[2]) ms long"
    Add-Verdict 'undo' ($s2[0] -eq 2 -and $s2[1] -eq 8000) "one Undo: two clips and the text back at 8 s exactly (got $($s2[0]) clips, text at $($s2[1]))"
    Add-Result "LOOK undo: $(Split-Path $shotUndo -Leaf) (as $(Split-Path $shotOpen -Leaf))"

    $log = Get-Log
    [IO.File]::WriteAllText((Join-Path $Out 'logcat.txt'), $log)
    $lines = @($log -split "`n" | Where-Object { $_ -match 'EDITBRACKET\[' })
    $lines | ForEach-Object { Add-Detail "log: $($_.Trim())" }
    $insertLine = @($lines | Where-Object { $_ -match 'EDITBRACKET\[insert' })
    $bad = @($lines | Where-Object { $_ -notmatch 'problems=0' })
    Add-Verdict 'bracket-check' ($insertLine.Count -ge 1 -and $bad.Count -eq 0) "the editor's own check ran on the insert and found nothing wrong ($($lines.Count) EDITBRACKET lines, $($bad.Count) with a problem)"
    Test-NoCrash 'no-crash'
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
