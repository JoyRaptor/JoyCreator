param([string]$Out)
# DEVICE: note9
# STALL-MIN: 14
# STU-8l: a TextLab title shown for the first time never flashes its plain words.
# A title that wears a TextLab look is drawn from a look picture that takes a moment to make the first time it is needed.
# Until it is ready the editor must show nothing (or the look), never the title's plain words in the title's own colour.
# This is a LOOK check by numbers, from a screen recording of the phone, run on four projects one after the other.
# All four have the same content: a black 720x1280 film (10 s) on the main line and one title, "HELLO", big (size 0.25),
# in the middle, pure green (#FF00FF00, the "plain words" colour), shown from 2.0 s to 8.0 s. Only two things differ:
#   look (A):  the title wears the TextLab look "candy" (the asset copied into the project, as the editor saves it).
#   plain (B): no look at all, so the title is drawn as plain pure green words. This is the control: it proves the
#              counting really can see plain green words on the recording.
#   play:  the project is opened paused at 0 s, rests 5 s, the recording starts, play is pressed, 8 s of playing.
#   open:  "first open on the title": a FRESH copy of the project (a new TEST id, so no look picture is cached anywhere)
#          is launched while the recording is already running, and the timeline is tapped at 40 percent a little after
#          launch, so the editor lands inside the title at once. (The project file has no saved playhead key, so this
#          is the way to land on the title.) 10 s of recording from launch.
# Projects: A_play "TEST stu8l look play", B_play "TEST stu8l plain play", A_open "TEST stu8l look open",
#           B_open "TEST stu8l plain open".
# Analysis on the PC with ffmpeg: EVERY frame of each recording is read (no frame skipped or repeated), cropped to the
# preview picture (the player_container node from the screen dump when there was one, else the centre 60 x 40 percent of
# the screen), and per frame two numbers are counted:
#   plain green pixels: G above 200, R and B below 60. A frame with more than 200 of them is a FLASH frame.
#   look pixels: not plain green, but brighter than a black film (luminance above 60). A frame with more than 2000 of
#   them is a LOOK frame (the title's look is on screen).
# Verdicts: control-sees-green (both B recordings have flash frames: the counting works),
#           look-drew (both A recordings have look frames),
#           no-flash-play (A_play has 0 flash frames), no-flash-open (A_open has 0 flash frames),
#           no-crash, cleanup, plus INFO lines: frame counts, frame rate of each recording, the first look frame of each
#           A recording, and the kept pictures.
# Kept for a person to look at (full screen pictures, to save space only these): every flash frame (the first 12 of each
# recording) and the first 3 look frames of each A recording, named <key>_flash_f<frame>.png and <key>_look_f<frame>.png.
# The four recordings are kept too: rec_A_play.mp4, rec_B_play.mp4, rec_A_open.mp4, rec_B_open.mp4.
# Method as stu8n-viz-lane-note9.ps1 (whose helpers this copies): the TEST projects are written into the app's own files
# through run-as and opened through the debug door; only TEST files are put on the phone and only those are removed
# (the recordings live in /sdcard as TEST_stu8l_*.mp4 and are deleted after each pull). Nothing is uninstalled or
# cleared, no setting is changed, no monkey, no rotation, no folder is deleted.
# Result lines: "PASS <check>: ...", "FAIL <check>: ...", "INFO <check>: ...".

$ErrorActionPreference = 'Continue'
[System.Threading.Thread]::CurrentThread.CurrentCulture = [System.Globalization.CultureInfo]::InvariantCulture

$Apk   = 'C:\Temp\phone-queue\apk\PLACEHOLDER\app-default-arm64-v8a-debug.apk'
$Phone = 'C:\+Projects\JoyCreator\.claude\worktrees\vislab-repeatable-70d7fb\tools\phone.ps1'
$Repo  = Split-Path (Split-Path $Phone -Parent) -Parent
$LookFile = Join-Path $Repo 'app\src\main\assets\textlab\looks\candy.text.json'

$Pkg        = 'com.fadcam.beta'
$Door       = "$Pkg/com.fadcam.ui.RoomDoorActivity"
$Work       = Join-Path $env:TEMP 'TEST_stu8l_work'
$DevTmp     = '/data/local/tmp'
$ProjDir    = 'files/faditor/projects'
$RunTag     = Get-Date -Format 'HHmm'
$IdAplay    = "TEST-stu8l-lookplay-$RunTag"
$IdBplay    = "TEST-stu8l-plainplay-$RunTag"
$IdAopen    = "TEST-stu8l-lookopen-$RunTag"
$IdBopen    = "TEST-stu8l-plainopen-$RunTag"
$MediaFiles = @('TEST_stu8l_black.mp4')
$RecKeys    = @('A_play', 'B_play', 'A_open', 'B_open')
$TextId     = 'stu8l-text-0000-4000-8000-000000000001'

New-Item -ItemType Directory -Force $Out | Out-Null
$Res = Join-Path $Out 'result.txt'
$Det = Join-Path $Out 'details.txt'
Set-Content -LiteralPath $Res -Value @() -Encoding utf8
Set-Content -LiteralPath $Det -Value @() -Encoding utf8
$script:ShotN = 0
$script:ScreenW = 0
$script:ScreenH = 0
$script:Pushed = $false
$script:Seeded = @()
$script:Analysis = @{}          # key (A_play ...) -> the numbers of that recording
$script:CrashLines = 0
$script:PlayXY = $null          # where the play button is (from the first good screen dump)
$script:TimelineRect = $null    # the timeline node (from the first good screen dump)
$script:PreviewFrac = $null     # the preview picture as fractions of the screen: L, T, W, H
$script:PhoneW = 0
$script:PhoneH = 0
$script:SyncFlag = '-vsync 0'

function Add-Result([string]$s) { Add-Content -LiteralPath $Res -Value $s -Encoding utf8; Write-Host $s }
function Add-Detail([string]$s) { Add-Content -LiteralPath $Det -Value $s -Encoding utf8; Write-Host $s }
function Add-Verdict([string]$Check, [bool]$Ok, [string]$Text) {
    $tag = if ($Ok) { 'PASS' } else { 'FAIL' }
    Add-Result "${tag} ${Check}: $Text"
}

# ---------------------------------------------------------------------------------------------------------------------
# PC side
# ---------------------------------------------------------------------------------------------------------------------
# Every delete on the phone names this entry's own TEST id (or its own TEST recording), checked here: an empty or foreign
# name would otherwise name something that is not ours.
function Assert-TestId([string]$Id) {
    if ($Id -notmatch '^TEST-stu8l-[a-z]+-\d{4}$') { throw "not one of this entry's TEST ids: '$Id'" }
}
function Assert-RecName([string]$Remote) {
    if ($Remote -notmatch '^/sdcard/TEST_stu8l_[A-Za-z_]+\.mp4$') { throw "not one of this entry's TEST recordings: '$Remote'" }
}

# Counting every frame of a recording needs speed, so the counting is a small piece of C#: it starts ffmpeg, reads the raw
# rgb24 frames from its output one by one, and returns two lists (plain green pixels per frame, look pixels per frame).
$csCode = @'
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
public static class Stu8lFrames {
    public static int[][] Count(string exe, string args, int w, int h) {
        List<int> flash = new List<int>();
        List<int> look = new List<int>();
        ProcessStartInfo psi = new ProcessStartInfo(exe, args);
        psi.UseShellExecute = false;
        psi.RedirectStandardOutput = true;
        psi.RedirectStandardError = true;
        psi.CreateNoWindow = true;
        using (Process p = Process.Start(psi)) {
            p.ErrorDataReceived += delegate(object sender, DataReceivedEventArgs e) { };
            p.BeginErrorReadLine();
            Stream s = p.StandardOutput.BaseStream;
            int size = w * h * 3;
            byte[] buf = new byte[size];
            while (true) {
                int got = 0;
                while (got < size) {
                    int n = s.Read(buf, got, size - got);
                    if (n <= 0) break;
                    got += n;
                }
                if (got < size) break;
                int f = 0, l = 0;
                for (int i = 0; i < size; i += 3) {
                    int r = buf[i], g = buf[i + 1], b = buf[i + 2];
                    if (g > 200 && r < 60 && b < 60) f++;
                    else if ((299 * r + 587 * g + 114 * b) / 1000 > 60) l++;
                }
                flash.Add(f);
                look.Add(l);
            }
            p.WaitForExit();
        }
        return new int[][] { flash.ToArray(), look.ToArray() };
    }
}
'@

# ---------------------------------------------------------------------------------------------------------------------
# Phone side (everything goes through phone.ps1)
# ---------------------------------------------------------------------------------------------------------------------
function Write-Temp([string]$when) {
    try {
        $t = (& $Phone adb shell dumpsys battery | Out-String)
        $tm = [regex]::Match($t, 'temperature:\s*(-?\d+)')
        $c = if ($tm.Success) { [math]::Round([int]$tm.Groups[1].Value / 10.0, 1) } else { 'unknown' }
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
            $said = ($raw -replace '\s+', ' ').Trim(); if ($said.Length -gt 200) { $said = $said.Substring(0, 200) }
            if (-not $script:DumpErrors.ContainsKey($said)) { $script:DumpErrors[$said] = 1; Add-Detail "screen dump to the terminal failed: '$said'" }
            $f = (& $Phone adb shell "uiautomator dump $DevTmp/TEST_stu8l_ui.xml 2>&1" | Out-String)
            $raw = (& $Phone adb exec-out cat "$DevTmp/TEST_stu8l_ui.xml" 2>&1 | Out-String)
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
function Tap-At([int]$x, [int]$y) { & $Phone tap $x $y | Out-Null }

# The phone's screen size (a look, no lock needed), used only when no screen dump ever worked.
function Read-PhoneSize {
    if ($script:PhoneW -gt 0) { return }
    $t = (& $Phone adb shell wm size | Out-String)
    $sm = [regex]::Match($t, '(\d+)x(\d+)')
    if ($sm.Success) { $script:PhoneW = [int]$sm.Groups[1].Value; $script:PhoneH = [int]$sm.Groups[2].Value }
    else { $script:PhoneW = 1440; $script:PhoneH = 2960 }
    Add-Detail "phone screen size: $($script:PhoneW) x $($script:PhoneH)"
}

# Remember where the play button, the timeline and the preview picture are, from the first good screen dump.
function Save-Layout($nodes) {
    if (-not $nodes) { return }
    $play = Find-Node $nodes 'btn_play_pause'
    $tl = Find-Node $nodes 'editor_timeline_view'
    $pv = Find-Node $nodes 'player_container'
    if ($play -and -not $script:PlayXY) { $script:PlayXY = @($play.X, $play.Y); Add-Detail "layout: play button at $($play.X),$($play.Y)" }
    if ($tl -and -not $script:TimelineRect) { $script:TimelineRect = @($tl.L, $tl.T, $tl.R, $tl.B); Add-Detail "layout: timeline $($tl.L),$($tl.T) to $($tl.R),$($tl.B)" }
    if ($pv -and -not $script:PreviewFrac -and $script:ScreenW -gt 0 -and $script:ScreenH -gt 0 -and ($pv.R - $pv.L) -gt 100 -and ($pv.B - $pv.T) -gt 100) {
        $script:PreviewFrac = @(($pv.L / $script:ScreenW), ($pv.T / $script:ScreenH), (($pv.R - $pv.L) / $script:ScreenW), (($pv.B - $pv.T) / $script:ScreenH))
        Add-Detail "layout: preview picture (player_container) $($pv.L),$($pv.T) to $($pv.R),$($pv.B) of $($script:ScreenW) x $($script:ScreenH)"
    }
}

# Open one of our TEST projects through the debug door and wait for the editor. Returns the screen (nodes) or $null.
function Open-Project([string]$ProjId, [int]$Settle) {
    & $Phone key KEYCODE_HOME | Out-Null
    & $Phone shell-write am force-stop $Pkg | Out-Null
    Start-Sleep 3
    & $Phone adb logcat -c | Out-Null
    $o = (& $Phone start $Door -e room studio -e project_id $ProjId 2>&1 | Out-String)
    $code = $LASTEXITCODE
    Add-Content -LiteralPath (Join-Path $Out "open-$ProjId.txt") -Value $o -Encoding utf8
    if ($code -eq 7) {
        Add-Detail "open $ProjId : the first start did not come to the front; started once more"
        & $Phone key KEYCODE_HOME | Out-Null
        Start-Sleep 5
        $o = (& $Phone start $Door -e room studio -e project_id $ProjId 2>&1 | Out-String)
        $code = $LASTEXITCODE
        Add-Content -LiteralPath (Join-Path $Out "open-$ProjId.txt") -Value $o -Encoding utf8
    }
    if ($code -ne 0) { Add-Detail "open $ProjId : phone.ps1 start exited $code ($o)"; return $null }
    Assert-NoPrompt
    $nodes = $null
    $deadline = (Get-Date).AddSeconds(60)
    while ((Get-Date) -lt $deadline) {
        $nodes = Get-Screen
        if ($nodes -and (Find-Node $nodes 'btn_play_pause') -and (Find-Node $nodes 'editor_timeline_view')) { break }
        $nodes = $null
        Start-Sleep 3
    }
    if (-not $nodes) {
        $focus = (& $Phone adb shell "dumpsys window | grep mCurrentFocus" | Out-String)
        Add-Detail "open $ProjId : no screen dump of the editor in 60 s; in front: $(($focus -replace '\s+', ' ').Trim())"
        return $null
    }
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

function Get-Log { return (& $Phone adb logcat -d | Out-String) }
function Count-Crashes { return ([regex]::Matches((Get-Log), 'FATAL EXCEPTION')).Count }

# Put the TEST project on the phone: its json and its media into the app's own project folder (run-as). The id is new each
# run, so there is no leftover to remove (and the phone's delete guard refuses a folder delete).
function Seed-Project([string]$ProjId, [string]$Json, [string[]]$Media) {
    Assert-TestId $ProjId
    $d = "$ProjDir/$ProjId"
    & $Phone adb push $Json "$DevTmp/TEST_stu8l_$ProjId.json" | Out-Null
    $cmd = "run-as $Pkg mkdir -p $d && run-as $Pkg cp $DevTmp/TEST_stu8l_$ProjId.json $d/project.json"
    foreach ($mf in $Media) { $cmd += " && run-as $Pkg cp $DevTmp/$mf $d/$mf" }
    $said = (& $Phone shell-write $cmd 2>&1 | Out-String)
    $ls = (& $Phone adb shell "run-as $Pkg ls $d 2>&1" | Out-String)
    $ok = $ls -match 'project\.json'
    foreach ($mf in $Media) { if ($ls -notmatch [regex]::Escape($mf)) { $ok = $false } }
    Add-Detail "seed $ProjId : $(($ls -split '\s+' | Where-Object { $_ }) -join ' ')"
    if (-not $ok) { Add-Detail "seed $ProjId did not land; the copy said: '$((($said -replace '\s+', ' ').Trim()))'" }
    $script:Seeded += $ProjId
    return $ok
}

function Remove-TestFiles {
    # ONLY names with TEST in them: the TEST media inside our project folders, our files in /data/local/tmp, and our
    # recordings in /sdcard. No folder is removed.
    & $Phone key KEYCODE_HOME | Out-Null
    & $Phone shell-write am force-stop $Pkg | Out-Null
    Start-Sleep 2
    $leftNames = @()
    foreach ($pid2 in $script:Seeded) {
        Assert-TestId $pid2
        $inside = @($MediaFiles | ForEach-Object { "$ProjDir/$pid2/$_" }) -join ' '
        & $Phone shell-write "run-as $Pkg rm -f $inside" | Out-Null
        & $Phone shell-write rm -f "$DevTmp/TEST_stu8l_$pid2.json" | Out-Null
        $left = (& $Phone adb shell "run-as $Pkg ls $ProjDir/$pid2" 2>$null | Out-String)
        $leftNames += @($left -split '\s+' | Where-Object { $_ -match 'TEST_stu8l_' })
    }
    foreach ($mf in $MediaFiles) { & $Phone shell-write rm -f "$DevTmp/$mf" | Out-Null }
    & $Phone shell-write rm -f "$DevTmp/TEST_stu8l_ui.xml" | Out-Null
    $leftRec = @()
    foreach ($rk in $RecKeys) {
        $rp = "/sdcard/TEST_stu8l_$rk.mp4"
        Assert-RecName $rp
        & $Phone shell-write rm -f $rp | Out-Null
        $chk = (& $Phone adb shell "ls $rp 2>&1" | Out-String)
        if ($chk -notmatch 'No such file') { $leftRec += $rp }
    }
    if ($leftNames.Count -gt 0) { Add-Result "FAIL cleanup: TEST media are still in a project folder ($($leftNames -join ' '))" }
    elseif ($leftRec.Count -gt 0) { Add-Result "FAIL cleanup: TEST recordings are still on the phone ($($leftRec -join ' '))" }
    else { Add-Result 'PASS cleanup: the TEST media, the TEST files in /data/local/tmp and the TEST recordings are gone (the project folders stay: the delete guard refuses folders)' }
    if (Test-Path -LiteralPath $Work) { Remove-Item -LiteralPath $Work -Recurse -Force -ErrorAction SilentlyContinue }
}

# ---------------------------------------------------------------------------------------------------------------------
# The projects
# ---------------------------------------------------------------------------------------------------------------------
# One black film on the main line and one green title "HELLO" from 2.0 to 8.0 s. $Look = $true: the title wears the
# TextLab look "candy" (key "asset:candy", the look asset copied in whole, as TitleLook#toJson writes it); $false: no look.
# The look is pasted in as text (the placeholder below is replaced), so the asset's own numbers and lists stay exactly as
# they are in the file.
function Write-TitleProject([string]$ProjId, [string]$Name, [bool]$Look, [string]$Path) {
    $spine = [ordered]@{ id = 'stu8l-clip-0000-4000-8000-000000000001'; name = 'film black'; sourceUri = 'project://TEST_stu8l_black.mp4'
        inPointMs = 0; outPointMs = 10000; sourceDurationMs = 10000; speedMultiplier = 1.0; audioMuted = $true
        volumeLevel = 1.0; rotationDegrees = 0; flipHorizontal = $false; flipVertical = $false
        cropPreset = 'none'; cropLeft = 0.0; cropTop = 0.0; cropRight = 1.0; cropBottom = 1.0 }
    $title = [ordered]@{ id = $TextId; text = 'HELLO'; colorInt = -16711936
        centerX = 0.5; centerY = 0.5; sizeFraction = 0.25; rotationDeg = 0.0
        startMs = 2000; endMs = 8000 }
    if ($Look) { $title['textLook'] = '@@LOOK@@' }
    $p = [ordered]@{
        schemaVersion = 14; id = $ProjId; name = $Name; createdAt = 1795889329454; lastModified = 1795889706543
        timeline = [ordered]@{
            clips = @($spine)
            overlayClips = @(); rippleMode = 'ripple'; textOverlays = @($title)
        }
        canvasPreset = 'original'
        exportSettings = [ordered]@{ resolution = 'ORIGINAL'; quality = 'HIGH'; format = 'MP4'; cleanAudio = $false }
    }
    $text = ($p | ConvertTo-Json -Depth 10 -Compress)
    if ($Look) {
        $lookRaw = (Get-Content -LiteralPath $LookFile -Raw).Trim()
        $block = '{"key":"asset:candy","name":"candy","look":' + $lookRaw + ',"light":"sway"}'
        $text = $text.Replace('"@@LOOK@@"', $block)
    }
    [IO.File]::WriteAllText($Path, $text)
}

# ---------------------------------------------------------------------------------------------------------------------
# Screen recording on the phone
# ---------------------------------------------------------------------------------------------------------------------
# The recording runs in a background job (still through phone.ps1) so this script can press things while it runs.
function Start-Record([string]$Remote, [int]$Secs) {
    Assert-RecName $Remote
    & $Phone shell-write rm -f $Remote | Out-Null
    return (Start-Job -ScriptBlock { param($p, $c) (& $p adb shell $c 2>&1 | Out-String) } `
        -ArgumentList $Phone, "screenrecord --bit-rate 20000000 --time-limit $Secs $Remote")
}
# Wait for the recording to end by itself (its time limit), stop it if it did not, pull it to $Local and delete it from
# the phone. Returns $true when the film is on the PC.
function Stop-Record($Job, [int]$Secs, [string]$Remote, [string]$Local, [string]$Tag) {
    Assert-RecName $Remote
    $null = Wait-Job $Job -Timeout ($Secs + 15)
    if ($Job.State -eq 'Running') {
        Add-Detail "$Tag : the recording had to be stopped by hand"
        & $Phone shell-write 'pkill -2 screenrecord' | Out-Null
        $null = Wait-Job $Job -Timeout 10
        if ($Job.State -eq 'Running') { Stop-Job $Job }
    }
    $said = (Receive-Job $Job | Out-String)
    Remove-Job $Job -Force
    Add-Content -LiteralPath (Join-Path $Out "record-$Tag.txt") -Value $said -Encoding utf8
    Start-Sleep 2
    & $Phone adb pull $Remote $Local 2>&1 | Out-Null
    & $Phone shell-write rm -f $Remote | Out-Null
    $ok = (Test-Path -LiteralPath $Local) -and ((Get-Item -LiteralPath $Local).Length -gt 10000)
    if (-not $ok) { Add-Result "FAIL record-${Tag}: the screen recording could not be pulled (record-$Tag.txt)" }
    return $ok
}

# ---------------------------------------------------------------------------------------------------------------------
# Counting the frames of a recording, on the PC
# ---------------------------------------------------------------------------------------------------------------------
function Analyze-Recording([string]$Key, [string]$File, [bool]$KeepLook) {
    $info = (& ffprobe -v error -select_streams v:0 -show_entries stream=width,height,avg_frame_rate,nb_frames,duration -of default=nw=1 $File 2>&1 | Out-String)
    $w = 0; $h = 0
    if ($info -match 'width=(\d+)') { $w = [int]$Matches[1] }
    if ($info -match 'height=(\d+)') { $h = [int]$Matches[1] }
    $avg = ''; if ($info -match 'avg_frame_rate=(\S+)') { $avg = $Matches[1] }
    $dur = 0.0; if ($info -match 'duration=([0-9.]+)') { $dur = [double]$Matches[1] }
    if ($w -lt 100 -or $h -lt 100) {
        Add-Result "FAIL analyse-${Key}: ffprobe could not read the recording ($(($info -replace '\s+', ' ').Trim()))"
        return $null
    }
    # The crop: the preview picture as measured on the phone, else the centre 60 x 40 percent of the screen.
    $fr = if ($script:PreviewFrac) { $script:PreviewFrac } else { @(0.2, 0.3, 0.6, 0.4) }
    $cx = [int][math]::Floor($w * $fr[0]); $cy = [int][math]::Floor($h * $fr[1])
    $cw = [int][math]::Floor($w * $fr[2]); $ch = [int][math]::Floor($h * $fr[3])
    if ($cx + $cw -gt $w) { $cw = $w - $cx }
    if ($cy + $ch -gt $h) { $ch = $h - $cy }
    $cropTxt = "crop=${cw}:${ch}:${cx}:${cy}"
    $exe = (Get-Command ffmpeg).Source
    $args1 = "-loglevel error -i `"$File`" -vf $cropTxt,format=rgb24 $($script:SyncFlag) -f rawvideo -"
    $r = [Stu8lFrames]::Count($exe, $args1, $cw, $ch)
    $flash = [int[]]$r[0]; $look = [int[]]$r[1]
    $n = $flash.Length
    $realFps = if ($dur -gt 0) { [math]::Round($n / $dur, 1) } else { 0 }
    Add-Result "INFO frames ${Key}: $n frames read from the recording ($w x $h, container rate $avg, $realFps frames a second over $([math]::Round($dur, 1)) s), crop $cropTxt"
    $flashIdx = @(); $lookIdx = @()
    for ($i = 0; $i -lt $n; $i++) {
        if ($flash[$i] -gt 200) { $flashIdx += $i }
        if ($look[$i] -gt 2000) { $lookIdx += $i }
    }
    $firstLook = if ($lookIdx.Count -gt 0) { $lookIdx[0] } else { -1 }
    $maxFlash = if ($n -gt 0) { ($flash | Measure-Object -Maximum).Maximum } else { 0 }
    Add-Result "INFO flash ${Key}: $($flashIdx.Count) flash frames (more than 200 plain green pixels; the most in one frame: $maxFlash), $($lookIdx.Count) look frames (more than 2000 look pixels), first look frame index $firstLook"
    if ($flashIdx.Count -gt 0) { Add-Result "INFO flash ${Key}: flash frame numbers: $((($flashIdx | Select-Object -First 40) -join ' '))$(if ($flashIdx.Count -gt 40) { ' ...' })" }
    # Per-frame numbers for a person to read.
    $rows = @("frame,plain_green_px,look_px")
    for ($i = 0; $i -lt $n; $i++) { $rows += "$i,$($flash[$i]),$($look[$i])" }
    [IO.File]::WriteAllText((Join-Path $Out "frames_$Key.csv"), ($rows -join "`r`n"))

    # Keep only the flash frames (first 12) and, for the look recordings, the first 3 look frames.
    $keepNames = @()
    $want = New-Object System.Collections.ArrayList
    foreach ($ix in ($flashIdx | Select-Object -First 12)) { [void]$want.Add(@($ix, 'flash')) }
    if ($KeepLook) { foreach ($ix in ($lookIdx | Select-Object -First 3)) { [void]$want.Add(@($ix, 'look')) } }
    foreach ($wk in $want) {
        $png = "{0}_{1}_f{2:0000}.png" -f $Key, $wk[1], $wk[0]
        $dest = Join-Path $Out $png
        $syncParts = @($script:SyncFlag -split ' ')
        & ffmpeg -loglevel error -y -i $File -vf "select=eq(n\,$($wk[0]))" @syncParts -frames:v 1 $dest 2>&1 | Out-Null
        if (Test-Path -LiteralPath $dest) { $keepNames += $png }
    }
    if ($keepNames.Count -gt 0) { Add-Result "INFO kept ${Key}: for a person to look at: $($keepNames -join ', ')" }
    else { Add-Result "INFO kept ${Key}: no flash frames and no look frames to keep" }
    return [pscustomobject]@{ Key = $Key; Frames = $n; Flash = $flashIdx.Count; Look = $lookIdx.Count; FirstLook = $firstLook }
}

# ---------------------------------------------------------------------------------------------------------------------
# One recorded pass. $Mode 'play': open, rest 5 s, record, press play, 8 s of playing.
#                    $Mode 'open': record, launch the editor, tap the timeline at 40 percent, 10 s from launch.
# ---------------------------------------------------------------------------------------------------------------------
function Invoke-Pass([string]$Key, [string]$ProjId, [string]$Name, [bool]$Look, [string]$Mode) {
    $json = Join-Path $Work "title_$Key.json"
    Write-TitleProject $ProjId $Name $Look $json
    if (-not (Seed-Project $ProjId $json $MediaFiles)) {
        Add-Result "FAIL setup: the TEST project $Key did not land in the app (details.txt)"; return
    }
    $remote = "/sdcard/TEST_stu8l_$Key.mp4"
    $local = Join-Path $Out "rec_$Key.mp4"
    Write-Temp "before $Key"

    if ($Mode -eq 'play') {
        $nodes = Open-Project $ProjId 5
        # A failed screen dump of the open editor ('null root node') must not stop the run: say so, rest, go on.
        if (-not $nodes) { Add-Result "INFO open ${Key}: no screen dump of the editor (open-$ProjId.txt); going on"; Start-Sleep 8 }
        Save-Layout $nodes
        Save-Shot "${Key}_open" | Out-Null
        $secs = 12
        $job = Start-Record $remote $secs
        Start-Sleep 1
        if ($script:PlayXY) { $px = [int]$script:PlayXY[0]; $py = [int]$script:PlayXY[1]; $how = 'from the screen dump' }
        else {
            # No dump ever worked: the play button of the editor sits low and in the middle; a guess, logged.
            Read-PhoneSize
            $px = [int]($script:PhoneW * 0.5); $py = [int]($script:PhoneH * 0.60); $how = 'GUESSED (no screen dump ever worked)'
        }
        Add-Result "INFO play ${Key}: pressing play at $px,$py ($how)"
        Tap-At $px $py
        Start-Sleep 8
    }
    else {
        # First open on the title: a fresh project id, the recording already running, the editor launched, then a tap on
        # the timeline at 40 percent so the playhead lands inside the title (2.0 to 8.0 s of 10 s).
        & $Phone key KEYCODE_HOME | Out-Null
        & $Phone shell-write am force-stop $Pkg | Out-Null
        Start-Sleep 3
        & $Phone adb logcat -c | Out-Null
        $secs = 10
        $job = Start-Record $remote $secs
        Start-Sleep 1
        $o = (& $Phone start $Door -e room studio -e project_id $ProjId 2>&1 | Out-String)
        $code = $LASTEXITCODE
        Add-Content -LiteralPath (Join-Path $Out "open-$ProjId.txt") -Value $o -Encoding utf8
        if ($code -eq 7) {
            Add-Detail "open $ProjId : the first start did not come to the front; started once more"
            $o = (& $Phone start $Door -e room studio -e project_id $ProjId 2>&1 | Out-String)
            $code = $LASTEXITCODE
            Add-Content -LiteralPath (Join-Path $Out "open-$ProjId.txt") -Value $o -Encoding utf8
        }
        if ($code -ne 0) { Add-Detail "open $ProjId : phone.ps1 start exited $code ($o)" }
        $sw = [Diagnostics.Stopwatch]::StartNew()
        if ($script:TimelineRect) {
            $tx = [int]($script:TimelineRect[0] + 0.4 * ($script:TimelineRect[2] - $script:TimelineRect[0]))
            $ty = [int](($script:TimelineRect[1] + $script:TimelineRect[3]) / 2)
            $how = 'timeline measured in an earlier pass'
        }
        else {
            Read-PhoneSize
            $tx = [int]($script:PhoneW * 0.4); $ty = [int]($script:PhoneH * 0.85); $how = 'GUESSED (no screen dump ever worked)'
        }
        Add-Result "INFO open ${Key}: tapping the timeline at $tx,$ty ($how) 2.5 s, 4 s and 5.5 s after launch"
        foreach ($at in @(2.5, 4.0, 5.5)) {
            while ($sw.Elapsed.TotalSeconds -lt $at) { Start-Sleep -Milliseconds 100 }
            Tap-At $tx $ty
        }
        Start-Sleep 3
    }

    $got = Stop-Record $job $secs $remote $local $Key
    $script:CrashLines += (Count-Crashes)
    [IO.File]::WriteAllText((Join-Path $Out "logcat-$Key.txt"), (Get-Log))
    Write-Temp "after $Key"
    if ($got) { $script:Analysis[$Key] = Analyze-Recording $Key $local ($Key -like 'A_*') }
}

# ---------------------------------------------------------------------------------------------------------------------
# Setup
# ---------------------------------------------------------------------------------------------------------------------
if (-not (Get-Command ffmpeg -ErrorAction SilentlyContinue)) { Add-Result 'FAIL setup: ffmpeg missing'; exit 0 }
if (-not (Get-Command ffprobe -ErrorAction SilentlyContinue)) { Add-Result 'FAIL setup: ffprobe missing'; exit 0 }
if (-not (Test-Path -LiteralPath $Phone)) { Add-Result "FAIL setup: phone.ps1 missing at $Phone"; exit 0 }
if (-not (Test-Path -LiteralPath $Apk)) { Add-Result "FAIL setup: APK missing at $Apk"; exit 0 }
if (-not (Test-Path -LiteralPath $LookFile)) { Add-Result "FAIL setup: the look asset is missing at $LookFile"; exit 0 }

& $Phone holds *> (Join-Path $Out 'holds.txt')
if ($LASTEXITCODE -ne 0) { Add-Result 'FAIL setup: the queue does not hold the phone (holds.txt)'; exit 0 }

try {
    # The counting code and the frame-order flag of this ffmpeg (newer builds say -fps_mode, older ones -vsync).
    if (-not ('Stu8lFrames' -as [type])) { Add-Type -TypeDefinition $csCode -Language CSharp }
    $ffHelp = (& ffmpeg -hide_banner -h full 2>&1 | Out-String)
    if ($ffHelp -match 'fps_mode') { $script:SyncFlag = '-fps_mode passthrough' } else { $script:SyncFlag = '-vsync 0' }
    Add-Detail "ffmpeg frame-order flag: $($script:SyncFlag)"

    Write-Temp 'start'
    Assert-NoPrompt
    & $Phone key KEYCODE_HOME | Out-Null          # Home first: an install ends the app, and Home saves an open drawing
    Start-Sleep 2
    & $Phone install $Apk *> (Join-Path $Out 'install.txt')
    $inst = Get-Content -LiteralPath (Join-Path $Out 'install.txt') -Raw
    if ($inst -notmatch 'Success|install skipped') { Add-Result 'FAIL setup: install did not report Success (install.txt)'; throw 'STOP' }
    Add-Result 'PASS install: the APK is on the phone (an update over the installed app)'
    Write-Temp 'after install'

    # --- 1. the TEST film on the PC and on the phone -------------------------------------------------------------------
    New-Item -ItemType Directory -Force $Work | Out-Null
    & ffmpeg -loglevel error -y -f lavfi -i 'color=c=black:s=720x1280:r=30:d=10' -c:v libx264 -pix_fmt yuv420p `
        (Join-Path $Work 'TEST_stu8l_black.mp4') | Out-Null
    foreach ($mf in $MediaFiles) {
        if (-not (Test-Path -LiteralPath (Join-Path $Work $mf)) -or (Get-Item -LiteralPath (Join-Path $Work $mf)).Length -lt 1000) {
            Add-Result 'FAIL setup: ffmpeg could not make the TEST film'; throw 'STOP' }
    }
    foreach ($mf in $MediaFiles) { & $Phone adb push (Join-Path $Work $mf) "$DevTmp/$mf" | Out-Null }
    $script:Pushed = $true
    $chmodArgs = @('shell-write', 'chmod', '644') + @($MediaFiles | ForEach-Object { "$DevTmp/$_" })
    & $Phone @chmodArgs | Out-Null

    # --- 2. the four recorded passes (play first: it measures where the buttons are) ----------------------------------
    Invoke-Pass 'A_play' $IdAplay 'TEST stu8l look play'  $true  'play'
    Invoke-Pass 'B_play' $IdBplay 'TEST stu8l plain play' $false 'play'
    Invoke-Pass 'A_open' $IdAopen 'TEST stu8l look open'  $true  'open'
    Invoke-Pass 'B_open' $IdBopen 'TEST stu8l plain open' $false 'open'

    # --- 3. verdicts ---------------------------------------------------------------------------------------------------
    $ap = $script:Analysis['A_play']; $bp = $script:Analysis['B_play']
    $ao = $script:Analysis['A_open']; $bo = $script:Analysis['B_open']
    function Has-Frames($x) { return ($null -ne $x -and $x.Frames -gt 0) }

    # The play pass is the proof; the open pass counts only when its own control saw the plain words (queue 1168:
    # its timeline taps never landed inside the title, the control saw no green, so that pass proved nothing)
    $ctlOk = (Has-Frames $bp) -and $bp.Flash -gt 0
    $ctlTxt = "the plain (no look) title shows as green words in the play recording, so the counting can see them ($(if ($bp) { $bp.Flash } else { 'n/a' }) flash frames)"
    Add-Verdict 'control-sees-green' $ctlOk $ctlTxt
    $openValid = (Has-Frames $bo) -and $bo.Flash -gt 0

    $lookOk = (Has-Frames $ap) -and $ap.Look -gt 0
    $lookTxt = "the look title is drawn in the recordings (play: $(if ($ap) { $ap.Look } else { 'n/a' }) look frames, first at $(if ($ap) { $ap.FirstLook } else { 'n/a' }); open: $(if ($ao) { $ao.Look } else { 'n/a' }) look frames, first at $(if ($ao) { $ao.FirstLook } else { 'n/a' }))"
    Add-Verdict 'look-drew' $lookOk $lookTxt

    Add-Verdict 'no-flash-play' ((Has-Frames $ap) -and $ap.Flash -eq 0) "the look title shown for the first time by playing never flashes its plain words ($(if ($ap) { "$($ap.Flash) flash frames of $($ap.Frames)" } else { 'no recording read' }); if more than 0 see A_play_flash_*.png and frames_A_play.csv)"
    if (-not $openValid) {
        Add-Result "INFO no-flash-open: not judged: the plain control of the open pass showed no green ($(if ($bo) { $bo.Flash } else { 'n/a' }) flash frames), so the taps did not land inside the title"
    } else { Add-Verdict 'no-flash-open' ((Has-Frames $ao) -and $ao.Flash -eq 0) "the look title shown for the first time by opening on it never flashes its plain words ($(if ($ao) { "$($ao.Flash) flash frames of $($ao.Frames)" } else { 'no recording read' }); if more than 0 see A_open_flash_*.png and frames_A_open.csv)" }

    Add-Verdict 'no-crash' ($script:CrashLines -eq 0) 'no crash on the way'
    Add-Result 'INFO look: for a person: rec_A_play.mp4 and rec_A_open.mp4 (the look title coming in), the kept *_look_f*.png pictures, and the *_flash_f*.png pictures if any'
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
