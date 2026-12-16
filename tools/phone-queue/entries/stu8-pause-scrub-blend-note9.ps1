param([string]$Out)
# DEVICE: note9
# STALL-MIN: 12
# STU-8 phone check on the Note 9: the three emulator checks of tools\cloud\emulator\scripts, ported to one queue entry.
#   scrub : stu8_scrub_frame.sh    a scrubbing finger is shown the exact frame (paused finger, slow drag)
#   blend : stu8_blend_pause.sh    a pause inside a shader blend and inside a dissolve holds (animations are ON on a phone
#                                  already: stu8_blend_pause_anim.sh only turned them on, so no setting is changed here)
#   export: stu8_export_return.sh  the paused frame: picture at the pause, picture after a one-frame export, exported image
#   tap   : stu8_pause_holds.sh    a pause tap inside play's starting wait pauses (STU-8d; the emulator cannot stage it:
#                                  its shell taps land a second apart; here raw touches 0.15 s apart, by sendevent)
# Method: three TEST projects (ids TEST-stu8-*) are written into the app's own files\faditor\projects through run-as and
# opened through the debug door (RoomDoorActivity, -e project_id, --ez stu5a_timing_trace true: the editor then logs its
# playhead a tick at a time, which the pauses are timed on; the door passes that on from 12-15, an older app says nothing
# and the pauses fall back to the wall clock); only files with TEST in the name are put on the phone and only those are
# removed. Nothing is uninstalled or cleared, no setting is changed, no monkey, no rotation.
# Result lines: "PASS <check>: <wording of the emulator verdict>", "FAIL <check>: ...", "INFO <check>: ..." (not run / note).
# The PC side needs ffmpeg and python on PATH, and stu8_shotmath.py (next to this file in the worktree's
# tools\phone-queue\entries; the helper is NOT copied by the queue, so it is read from the worktree path below).

$ErrorActionPreference = 'Continue'
[System.Threading.Thread]::CurrentThread.CurrentCulture = [System.Globalization.CultureInfo]::InvariantCulture

$Apk   = 'C:\Temp\phone-queue\apk\PLACEHOLDER\app-default-arm64-v8a-debug.apk'
$Phone = 'C:\+Projects\JoyCreator\.claude\worktrees\studio-patterns-9bd7ed\tools\phone.ps1'

$Pkg      = 'com.fadcam.beta'
$Door     = "$Pkg/com.fadcam.ui.RoomDoorActivity"
$Helper   = Join-Path (Split-Path $Phone -Parent) 'phone-queue\entries\stu8_shotmath.py'
$Work     = Join-Path $env:TEMP 'TEST_stu8_note9_work'
$DevTmp   = '/data/local/tmp'
$ProjDir  = 'files/faditor/projects'
# A new set of ids each run (hour and minute): the phone's delete guard refuses folders, so each run's project folders
# stay on the phone (with only their project.json once the TEST media are gone) and a run never meets an older one's.
$RunTag   = Get-Date -Format 'HHmm'
$IdScrub  = "TEST-stu8-scrub-$RunTag"
$IdBlend  = "TEST-stu8-blend-$RunTag"
$IdExport = "TEST-stu8-export-$RunTag"
$IdTap    = "TEST-stu8-tap-$RunTag"
$Stage    = "$DevTmp/TEST_stu8_stage"
$MediaFiles = @('TEST_stu8_frames.mp4', 'TEST_stu8_red.mp4', 'TEST_stu8_blue.mp4', 'TEST_stu8_green.mp4')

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

# A held finger without "input motionevent": the touchscreen from getevent (the device with direct input and multi-touch
# positions), written with sendevent in the slot protocol. Screen pixels (the current resolution, which the screen dumps use)
# are scaled to the panel's own range. $null, with the reason in touch-panel.txt, when there is no such device, the shell may
# not write it, or the screen is turned (the scaling assumes upright).
function Get-TouchPanel {
    $log = Join-Path $Out 'touch-panel.txt'
    $ge = (& $Phone adb shell "getevent -pl 2>/dev/null" | Out-String)
    $ge | Out-File -LiteralPath $log -Encoding utf8
    $panel = $null
    foreach ($blk in ($ge -split 'add device')) {
        if ($blk -notmatch 'ABS_MT_POSITION_X' -or $blk -notmatch '(/dev/input/event\d+)') { continue }
        $dev = $Matches[1]
        if ($blk -notmatch 'INPUT_PROP_DIRECT' -and $blk -notmatch '(?i)touch') { continue }
        $mx = [regex]::Match($blk, 'ABS_MT_POSITION_X\s*:.*?max (\d+)'); $my = [regex]::Match($blk, 'ABS_MT_POSITION_Y\s*:.*?max (\d+)')
        if (-not $mx.Success -or -not $my.Success) { continue }
        $panel = @{ Kind = 'sendevent'; Dev = $dev; MaxX = [int]$mx.Groups[1].Value; MaxY = [int]$my.Groups[1].Value
                    Pressure = ($blk -match 'ABS_MT_PRESSURE'); Major = ($blk -match 'ABS_MT_TOUCH_MAJOR'); Tool = ($blk -match 'BTN_TOOL_FINGER') }
        break
    }
    if (-not $panel) { Add-Content -LiteralPath $log -Value 'NO touchscreen with multi-touch positions found' -Encoding utf8; return $null }
    $w = (& $Phone adb shell "[ -w $($panel.Dev) ] && echo WRITABLE || echo READONLY" | Out-String)
    if ($w -notmatch 'WRITABLE') { Add-Content -LiteralPath $log -Value "NO: the shell may not write $($panel.Dev)" -Encoding utf8; return $null }
    $sizes = [regex]::Matches((& $Phone adb shell wm size | Out-String), '(\d+)x(\d+)')
    if ($sizes.Count -eq 0) { Add-Content -LiteralPath $log -Value 'NO: the screen size could not be read' -Encoding utf8; return $null }
    $last = $sizes[$sizes.Count - 1]                      # "Override size" when there is one: the resolution the dumps use
    $panel.W = [int]$last.Groups[1].Value; $panel.H = [int]$last.Groups[2].Value
    $rot = [regex]::Match((& $Phone adb shell "dumpsys input | grep -m1 SurfaceOrientation" | Out-String), 'SurfaceOrientation:\s*(\d)')
    if ($rot.Success -and $rot.Groups[1].Value -ne '0') { Add-Content -LiteralPath $log -Value "NO: the screen is turned ($($rot.Groups[1].Value))" -Encoding utf8; return $null }
    Add-Content -LiteralPath $log -Value "USED $($panel.Dev): panel $($panel.MaxX)x$($panel.MaxY), screen $($panel.W)x$($panel.H)" -Encoding utf8
    return $panel
}
# One step of the held finger as phone shell text: DOWN, MOVE or UP at screen pixels.
function Get-TouchCmd([string]$kind, [int]$x, [int]$y) {
    $t = $script:Touch
    if ($t.Kind -eq 'motionevent') { return "input motionevent $kind $x $y" }
    $d = $t.Dev
    $tx = [int][math]::Min($t.MaxX, [math]::Round($x * ($t.MaxX + 1.0) / $t.W))
    $ty = [int][math]::Min($t.MaxY, [math]::Round($y * ($t.MaxY + 1.0) / $t.H))
    switch ($kind) {
        'DOWN' {
            $c = "sendevent $d 3 47 0; sendevent $d 3 57 7; sendevent $d 3 53 $tx; sendevent $d 3 54 $ty; "
            if ($t.Pressure) { $c += "sendevent $d 3 58 40; " }
            if ($t.Major) { $c += "sendevent $d 3 48 6; " }
            $c += "sendevent $d 1 330 1; "
            if ($t.Tool) { $c += "sendevent $d 1 325 1; " }
            return $c + "sendevent $d 0 0 0"
        }
        'MOVE' { return "sendevent $d 3 53 $tx; sendevent $d 3 54 $ty; sendevent $d 0 0 0" }
        default {
            $c = "sendevent $d 3 57 -1; sendevent $d 1 330 0; "
            if ($t.Tool) { $c += "sendevent $d 1 325 0; " }
            return $c + "sendevent $d 0 0 0"
        }
    }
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
    # ONLY names with TEST in them: our three project folders, our files in /data/local/tmp, the stage file, the exported image
    # when its name carries TEST.
    & $Phone key KEYCODE_HOME | Out-Null
    & $Phone shell-write am force-stop $Pkg | Out-Null
    Start-Sleep 2
    # The TEST media inside each project folder, by name (the guard allows only names with TEST in them, and no folders).
    foreach ($id in @($IdScrub, $IdBlend, $IdExport, $IdTap)) {
        Assert-TestId $id
        $inside = @($MediaFiles | ForEach-Object { "$ProjDir/$id/$_" }) -join ' '
        & $Phone shell-write "run-as $Pkg rm -f $inside" | Out-Null
    }
    foreach ($id in @($IdScrub, $IdBlend, $IdExport, $IdTap)) { & $Phone shell-write rm -f "$DevTmp/TEST_stu8_$id.json" | Out-Null }
    foreach ($m in $MediaFiles) { & $Phone shell-write rm -f "$DevTmp/$m" | Out-Null }
    & $Phone shell-write rm -f $Stage "$DevTmp/TEST_stu8_exported.png" "$DevTmp/TEST_stu8_ui.xml" | Out-Null
    if ($script:ExportedOnSdcard -and ($script:ExportedOnSdcard -match 'TEST')) { & $Phone shell-write rm -f $script:ExportedOnSdcard | Out-Null }
    $left = ''
    foreach ($id in @($IdScrub, $IdBlend, $IdExport, $IdTap)) { $left += ' ' + (& $Phone adb shell "run-as $Pkg ls $ProjDir/$id" 2>$null | Out-String) }
    if ($left -match 'TEST_stu8_') { Add-Result "FAIL cleanup: TEST media are still in the project folders ($(($left -split '\s+' | Where-Object { $_ -match 'TEST_stu8_' }) -join ' '))" }
    else { Add-Result "PASS cleanup: the TEST media and the TEST files in /data/local/tmp are gone (the project folders $IdScrub, $IdBlend, $IdExport, $IdTap stay: the delete guard refuses folders)" }
    if ($script:ExportedNote) { Add-Result "INFO cleanup: $($script:ExportedNote)" }
    if (Test-Path -LiteralPath $Work) { Remove-Item -LiteralPath $Work -Recurse -Force -ErrorAction SilentlyContinue }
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

$haveAnimScale = ''
try {
    Write-Temp 'start'
    try { $haveAnimScale = (& $Phone adb shell settings get global animator_duration_scale | Out-String).Trim() } catch { }
    Add-Detail "animator_duration_scale on the phone (read only, never changed): $haveAnimScale"

    Assert-NoPrompt
    & $Phone key KEYCODE_HOME | Out-Null          # Home first: an install ends the app, and Home saves an open drawing
    Start-Sleep 2
    & $Phone install $Apk *> (Join-Path $Out 'install.txt')
    $inst = Get-Content -LiteralPath (Join-Path $Out 'install.txt') -Raw
    if ($inst -notmatch 'Success|install skipped') { Add-Result 'FAIL setup: install did not report Success (install.txt)'; throw 'STOP' }
    Add-Result 'PASS install: the APK is on the phone (an update over the installed app)'

    # the TEST films, made on the PC (the same colours, lengths, frame counter and keyframes as the emulator scripts)
    New-Item -ItemType Directory -Force $Work | Out-Null
    $bits = ''
    for ($k = 0; $k -lt 11; $k++) {
        $bx = 40 + $k * 58; $bm = 2 -shl $k; $bh = 1 -shl $k
        $bits += ",drawbox=x=${bx}:y=240:w=46:h=300:color=white:t=fill:enable='gte(mod(n\,${bm})\,${bh})'"
    }
    $vf = "drawbox=x=0:y=200:w=720:h=380:color=black:t=fill,drawbox=x=20:y=220:w=680:h=340:color=0x00FF00:t=8$bits"
    & ffmpeg -loglevel error -y -f lavfi -i 'color=c=0x808080:size=720x1280:rate=30:duration=40' -vf $vf `
        -c:v libx264 -pix_fmt yuv420p -g 30 -keyint_min 30 -sc_threshold 0 (Join-Path $Work 'TEST_stu8_frames.mp4') | Out-Null
    $okFilm = ($LASTEXITCODE -eq 0)
    $clips = @(@('red', '0xC82828', 14), @('blue', '0x2828C8', 24), @('green', '0x28C828', 14))
    foreach ($c in $clips) {
        & ffmpeg -loglevel error -y -f lavfi -i "color=c=$($c[1]):size=720x1280:rate=30:duration=$($c[2])" `
            -c:v libx264 -pix_fmt yuv420p -g 30 (Join-Path $Work "TEST_stu8_$($c[0]).mp4") | Out-Null
        if ($LASTEXITCODE -ne 0) { $okFilm = $false }
    }
    foreach ($m in $MediaFiles) { if (-not (Test-Path -LiteralPath (Join-Path $Work $m)) -or (Get-Item -LiteralPath (Join-Path $Work $m)).Length -lt 1000) { $okFilm = $false } }
    if (-not $okFilm) { Add-Result 'FAIL setup: ffmpeg could not make the test films (make the video / make the three clips)'; throw 'STOP' }
    & $script:PyExe $Helper project scrub $IdScrub (Join-Path $Work 'scrub.json')
    & $script:PyExe $Helper project blend $IdBlend (Join-Path $Work 'blend.json')
    & $script:PyExe $Helper project export $IdExport (Join-Path $Work 'export.json')
    & $script:PyExe $Helper project export $IdTap (Join-Path $Work 'tap.json')

    foreach ($m in $MediaFiles) { & $Phone adb push (Join-Path $Work $m) "$DevTmp/$m" | Out-Null }
    $script:Pushed = $true
    $chmodArgs = @('shell-write', 'chmod', '644') + @($MediaFiles | ForEach-Object { "$DevTmp/$_" })
    & $Phone @chmodArgs | Out-Null
    $den = Get-Density
    Add-Detail "screen density $den"

    # =================================================================================================================
    # 1. SCRUB: a scrubbing finger is shown the exact frame  (stu8_scrub_frame.sh)
    # =================================================================================================================
    try {
        if (-not (Seed-Project $IdScrub (Join-Path $Work 'scrub.json') @('TEST_stu8_frames.mp4'))) { Add-Result 'FAIL scrub-setup: the TEST project did not land in the app (details.txt)'; throw 'SKIP' }
        $nodes = Open-Project $IdScrub 8
        if (-not $nodes) { Save-Shot 'sf_no_editor' | Out-Null; Add-Result "FAIL scrub-setup: the editor did not open on the TEST project (open-$IdScrub.txt)"; throw 'SKIP' }
        $pOpen = Save-Shot 'sf_open'
        $F_OPEN = Get-FrameNo $pOpen
        $tl = Find-Node $nodes 'editor_timeline_view'
        if (-not $tl) { Save-Shot 'sf_no_timeline' | Out-Null; Add-Verdict 'scrub-timeline' $false 'the timeline is found'; throw 'SKIP' }
        $TW = $tl.R - $tl.L
        # The film's own track is the band of pictures under the ruler: the emulator dragged 105 px under the view's top at density
        # 315 = 53.3 dp, so the offset is taken in dp (scaled by this phone's density), not as a fixed pixel number. Kept inside the view.
        if ($den -le 0) { Add-Verdict 'scrub-density' $false 'the screen density could not be read, so the track row cannot be placed'; throw 'SKIP' }
        $BY = [int]($tl.T + 53.3 * $den / 160.0)
        if ($BY -gt $tl.B - 6) { $BY = $tl.B - 6 }
        Add-Detail "scrub: the timeline is at $($tl.L),$($tl.T),$($tl.R),$($tl.B); the finger drags along y=$BY; the film opens on frame $F_OPEN"
        Add-Verdict 'scrub-open' ($F_OPEN -ge 0 -and $F_OPEN -le 2) "the frame number can be read off the opening picture (frame $F_OPEN)"

        # The usage text goes to the phone's error stream: merged there (run 1065 read nothing it could match through the wrapper).
        $usage = (& $Phone adb shell "input 2>&1" | Out-String)
        $usage | Out-File -LiteralPath (Join-Path $Out 'input-usage.txt') -Encoding utf8
        # The finger's own command. The Note 9's usage text lists "event <DOWN|UP|MOVE> <x> <y>", and "input event" asked
        # with no arguments gives no "Unknown command", but "input event DOWN x y" does (runs 1068 and 1142, gesture-scrub-hold.txt):
        # the held finger never touched the film and the three held-finger checks read frame 0, which was taken for an app bug.
        # So "input motionevent" is used only where the phone knows it; otherwise the touch is written straight to the
        # touchscreen with sendevent (Get-TouchPanel), which the shell may do on this phone.
        $script:Touch = $null
        $probe = (& $Phone adb shell "input motionevent 2>&1" | Out-String)
        $probe | Out-File -LiteralPath (Join-Path $Out 'input-probe-motionevent.txt') -Encoding utf8
        if ($probe -notmatch 'Unknown command') { $script:Touch = @{ Kind = 'motionevent' } }
        else { $script:Touch = Get-TouchPanel }
        if (-not $script:Touch) { Add-Verdict 'scrub-motionevent' $false 'a finger can be held on this phone (input motionevent, or sendevent to the touchscreen; touch-panel.txt)'; throw 'SKIP' }
        Add-Detail "scrub: the finger is $(if ($script:Touch.Kind -eq 'motionevent') { "'input motionevent'" } else { "sendevent to $($script:Touch.Dev) (panel $($script:Touch.MaxX)x$($script:Touch.MaxY), screen $($script:Touch.W)x$($script:Touch.H))" })"

        # -- 1. the finger pauses, drags, then rests where it is ------------------------------------------------------------
        # The same places as the emulator, as fractions of the timeline's width: 800 / 700 / 560 / 437 of 1080. A second is waited
        # after the finger comes down (the emulator's separate commands left about that long; a quick phone would not, and the
        # check is about a finger that PAUSES before it moves).
        $xa = [int]($tl.L + 0.7407 * $TW); $xb = [int]($tl.L + 0.6481 * $TW); $xc = [int]($tl.L + 0.5185 * $TW); $xd = [int]($tl.L + 0.4046 * $TW)
        $cmd = "$(Get-TouchCmd DOWN $xa $BY); sleep 1; $(Get-TouchCmd MOVE $xb $BY); $(Get-TouchCmd MOVE $xc $BY); $(Get-TouchCmd MOVE $xd $BY); echo 1 > $Stage; sleep 12; $(Get-TouchCmd UP $xd $BY)"
        $job = Start-Gesture $cmd
        $got = Wait-Stage $job 45
        if (-not $got) { Add-Detail 'scrub: the stage file of the held finger never appeared; pictures are taken anyway' }
        Start-Sleep 4                                       # the finger is down, and has been still for some seconds
        $pRest = Save-Shot 'sf_rest'
        Finish-Gesture $job 40 'scrub-hold'
        Start-Sleep 3
        $pLift = Save-Shot 'sf_rest_lifted'
        $F_REST = Get-FrameNo $pRest
        $F_LIFT = Get-FrameNo $pLift
        Add-Detail "scrub: pause, drag, rest: frame $F_REST with the finger resting, frame $F_LIFT after it lifted"
        Add-Verdict 'scrub-pause-then-drag' ($F_REST -ge 45 -and $F_LIFT -ge 45) "a finger that paused on the film before it moved still scrubs (frame $F_REST; before the fix the film stayed on frame 0)"
        Add-Verdict 'scrub-rest-between-keyframes' ($F_REST -ge 45 -and ($F_REST % 30) -ne 0) "with the finger resting on the timeline the picture is a frame between keyframes (frame $F_REST; every 30th is a keyframe)"
        Add-Verdict 'scrub-rest-equals-lifted' ($F_REST -ge 45 -and $F_REST -eq $F_LIFT) "the frame shown while the finger rests is the frame shown after it lifts (frame $F_REST, then $F_LIFT)"

        # -- 2. a slow drag: pictures taken while the finger moves -------------------------------------------------------
        # The emulator dragged 900 of 1080 px (0.8333 of the width) in 16 s: about 0.57 s of film each second, 274 frames in all.
        # Here the same FRACTION of the timeline's width is dragged. How many frames that is depends on this phone's pixels per
        # frame, which the first gesture measured: it moved the film (F_REST - F_OPEN) frames over the px between its first and last
        # event. With that the expected frames are known and the range check keeps the emulator's RELATIVE window (200..340 of 274).
        # If the first gesture could not be read, the range check is loosened to "at least 60 frames on" and the result line says so.
        $dFirst = [math]::Abs($xa - $xd)
        $calib = ($F_REST -ge 45 -and ($F_REST - $F_OPEN) -ge 15)
        $d2 = [int](0.8333 * $TW)
        $xs0 = [int]($tl.L + 0.9259 * $TW)
        $xs1 = $xs0 - $d2
        $dur = 16000
        $lo = 60; $hi = 100000; $rangeNote = 'range LOOSENED to 60 frames or more: pixels per frame could not be measured on this phone'
        $expFr = 0
        if ($calib) {
            $pxPerFrame = $dFirst / [double]($F_REST - $F_OPEN)
            $expFr = [int]($d2 / $pxPerFrame)
            $dur = [int][math]::Min(60000, [math]::Max(16000, ($expFr / 30.0) / 0.57 * 1000))
            $lo = [int](0.73 * $expFr); $hi = [int](1.24 * $expFr)
            $rangeNote = "the drag is 0.8333 of the timeline's width = about $expFr frames on this phone ($([math]::Round($pxPerFrame, 2)) px a frame, measured by the first gesture); window 0.73 to 1.24 of that, as the emulator's 200 to 340 of 274"
        }
        Add-Detail "scrub: slow drag from x=$xs0 to x=$xs1 at y=$BY over $dur ms; $rangeNote"
        $job = Start-Gesture "echo 1 > $Stage; input swipe $xs0 $BY $xs1 $BY $dur"
        $got = Wait-Stage $job 45
        if (-not $got) { Add-Detail 'scrub: the stage file of the slow drag never appeared; pictures are taken anyway' }
        # The three pictures first, their frame numbers after the drag (reading a number off a picture takes seconds)
        Start-Sleep 3; $pS1 = Save-Shot 'sf_slow_1'
        Start-Sleep 2; $pS2 = Save-Shot 'sf_slow_2'
        Start-Sleep 2; $pS3 = Save-Shot 'sf_slow_3'
        $tShot3 = Get-Now
        Finish-Gesture $job ([int]($dur / 1000) + 40) 'scrub-slow'
        Add-Detail "scrub: the drag went on for $([math]::Round((Get-Now) - $tShot3, 1)) s after the third picture"
        $F1 = Get-FrameNo $pS1; $F2 = Get-FrameNo $pS2; $F3 = Get-FrameNo $pS3
        Start-Sleep 3
        $pS4 = Save-Shot 'sf_slow_lifted'
        $F4 = Get-FrameNo $pS4
        Add-Detail "scrub: slow drag: frames $F1, $F2, $F3 while the finger moved; frame $F4 after it lifted"
        $between = @($F1, $F2, $F3 | Where-Object { $_ -gt 0 -and ($_ % 30) -ne 0 }).Count
        Add-Verdict 'scrub-slow-readable' ($F1 -gt 0 -and $F2 -gt 0 -and $F3 -gt 0) "the frame number can be read off the three pictures taken during the slow drag ($F1, $F2, $F3)"
        Add-Verdict 'scrub-slow-between-keyframes' ($between -ge 2) "while the finger moves slowly the picture is frames between keyframes ($between of the three; before, a drag showed keyframes only)"
        Add-Verdict 'scrub-slow-follows' ($F_LIFT -le $F1 -and $F1 -lt $F2 -and $F2 -lt $F3) "and the picture follows the finger: each is later than the one before ($F1, $F2, $F3)"
        Add-Verdict 'scrub-slow-lands' ($F3 -le $F4 -and ($F_LIFT + $lo) -le $F4 -and $F4 -le ($F_LIFT + $hi)) "after the finger lifts the picture is where the drag ended (frame ${F4}: after frame $F3, and $lo to $hi frames on from frame $F_LIFT; $rangeNote)"

        (& $Phone adb logcat -d -s PreviewTiming:I | Out-String) | Out-File -LiteralPath (Join-Path $Out 'sf_timing_log.txt') -Encoding utf8
        Test-NoCrash 'scrub-no-crash'
    } catch {
        if ("$_" -ne 'SKIP') { throw }
    }

    # =================================================================================================================
    # 2. BLEND: a pause inside a blend holds  (stu8_blend_pause.sh)
    # =================================================================================================================
    try {
        # Red 0-14 s with the shader blend 6-14 s; blue to 30 s with the dissolve 22-30 s; green to 36 s.
        if (-not (Seed-Project $IdBlend (Join-Path $Work 'blend.json') @('TEST_stu8_red.mp4', 'TEST_stu8_blue.mp4', 'TEST_stu8_green.mp4'))) { Add-Result 'FAIL blend-setup: the TEST project did not land in the app (details.txt)'; throw 'SKIP' }
        $nodes = Open-Project $IdBlend 10
        if (-not $nodes) { Save-Shot 'bp_no_editor' | Out-Null; Add-Result "FAIL blend-setup: the editor did not open on the TEST project (open-$IdBlend.txt)"; throw 'SKIP' }
        $pOpen = Save-Shot 'bp_open'
        $K_OPEN = Get-Colour $pOpen
        Save-Nodes $nodes 'bp_open_ui'
        (& $Phone adb shell dumpsys SurfaceFlinger --list | Out-String) | Out-File -LiteralPath (Join-Path $Out 'bp_open_layers.txt') -Encoding utf8
        Add-Detail "blend: opened: the film's colour $($K_OPEN -join ' ') (red is about 200 40 40)"
        $play = Find-Node $nodes 'btn_play_pause'
        if (-not $play) { Save-Shot 'bp_no_play_button' | Out-Null; Add-Verdict 'blend-play-button' $false 'the play button is found'; throw 'SKIP' }
        $PX = $play.X; $PY = $play.Y
        Add-Verdict 'blend-open-red' ($K_OPEN[0] -gt 140 -and $K_OPEN[2] -lt 100) "the film opens on the red clip (colour $($K_OPEN -join ' '))"

        # -- the first blend (a shader blend): pause inside it ---------------------------------------------------------------
        $A_OPEN = Get-Around $pOpen
        $T_PLAY = Get-Now
        Tap-At $PX $PY
        $H1 = Wait-Head 8500 30                             # the blend runs from 6 to 14 s
        if ($H1 -lt 0) { $rest = 8.0 - ((Get-Now) - $T_PLAY); if ($rest -gt 0) { Start-Sleep -Milliseconds ([int]($rest * 1000)) } }
        Add-Detail "blend: the playhead read $H1 ms when the picture of the blend playing was taken (-1: no trace, the wall clock was used)"
        $pPlay = Save-Shot 'bp1_playing'                    # the shader blend as it PLAYS, judged below
        Tap-At $PX $PY; $T_PAUSE = Get-Now                  # the pause lands about 11 s in
        $p = Save-Shot 'bp1_atonce'                         # the moment of the pause itself
        $K0 = Get-Colour $p; $W0 = Get-Way $K0[0] $K0[2]; $A0 = Get-Around $p
        Start-Sleep 2                                       # the paused picture is drawn from the exact frames: give it its time
        $p = Save-Shot 'bp1_paused'
        $K1 = Get-Colour $p; $A1 = Get-Around $p
        $C1 = Read-Clock
        $n1 = Get-Screen
        Save-Nodes $n1 'bp1_paused_ui'
        (& $Phone adb shell dumpsys SurfaceFlinger --list | Out-String) | Out-File -LiteralPath (Join-Path $Out 'bp1_paused_layers.txt') -Encoding utf8
        Start-Sleep 10                                      # longer than what was left of the blend
        $p = Save-Shot 'bp1_later'
        $K2 = Get-Colour $p
        $C2 = Read-Clock
        $S1 = Get-Secs $C1; $S2 = Get-Secs $C2
        $W1 = Get-Way $K1[0] $K1[2]; $W2 = Get-Way $K2[0] $K2[2]
        $PACE = [math]::Max(0.5, [math]::Min(1.5, $S1 / [math]::Max(0.1, $T_PAUSE - $T_PLAY)))
        Add-Detail "blend: first pause: clock $C1 then $C2; colour $($K1 -join ' ') then $($K2 -join ' '); from red to blue $W1 then $W2; the film ran at $([math]::Round($PACE, 2)) of the wall clock"
        Add-Detail "blend: at the pause itself: colour $($K0 -join ' '), from red to blue $W0"
        $KP = Get-Colour $pPlay; $WP = Get-Way $KP[0] $KP[2]; $AP = Get-Around $pPlay
        Add-Detail "blend: while it played: colour $($KP -join ' '), from red to blue $WP"
        Add-Detail "blend: beside the picture (alpha of 255, hatching per thousand): opened $($A_OPEN -join ' '), playing $($AP -join ' '), at the pause $($A0 -join ' '), paused $($A1 -join ' ')"
        $log = Get-Log
        $pib = [regex]::Matches($log, 'Pause inside a blend: .*')
        if ($pib.Count -gt 0) { Add-Detail "blend: $($pib[$pib.Count - 1].Value)" }
        Add-Verdict 'blend1-paused-inside' ($S1 -ge 6.0 -and $S1 -lt 14.0) "the film was paused inside the first blend (the clock read $C1; the blend is 00:06 to 00:14)"
        Add-Verdict 'blend1-part-way' ($W1 -gt 0.04 -and $W1 -lt 0.96) "the picture is part-way through the blend, not one clip alone ($W1 of the way from red to blue)"
        Add-Verdict 'blend1-holds' ($W1 -ge 0 -and [math]::Abs($W2 - $W1) -le 0.04) "ten seconds later the picture has not moved on ($W1 then $W2; before the fix it ran on to the blue clip)"
        Add-Verdict 'blend1-clock-still' (($C1 -ne '') -and $C1 -eq $C2) "the clock stands still ($C1 then $C2; before the fix it hopped to the next clip)"
        $wantW = [math]::Round(($S1 - 6.0) / 8.0, 2)
        # The clock text is in whole seconds, rounded down: the picture may be up to a second (0.125 of this blend) on from it.
        $gapW = $W1 - ($S1 - 6.0) / 8.0
        Add-Verdict 'blend1-clock-on-picture' ($W1 -ge 0 -and $gapW -ge -0.06 -and $gapW -le 0.185) "the clock is on the blend moment the picture shows (clock $wantW of the way and up to a second more, picture $W1)"
        Add-Verdict 'blend1-playing-on-screen' ($WP -gt 0.04 -and $WP -lt 0.96) "while the shader blend plays it is on screen: the picture is part-way from red to blue ($WP of the way)"
        Add-Verdict 'blend1-atonce-part-way' ($W0 -gt 0.04 -and $W0 -lt 0.96) "at the moment of the pause the picture is still part-way through the blend ($W0 of the way; one clip alone is a blank moment)"
        # STU-8z: before Android 12 the shader blend's window hole was the whole preview: beside the picture the screen was a
        # hole (see-through in a picture of the screen, and plain black: no hatching).
        $solid = ($A_OPEN[0] -ge 250 -and $AP[0] -ge 250 -and $A0[0] -ge 250 -and $A1[0] -ge 250)
        $hatch = ($A_OPEN[1] -gt 0 -and $AP[1] * 2 -ge $A_OPEN[1] -and $A0[1] * 2 -ge $A_OPEN[1] -and $A1[1] * 2 -ge $A_OPEN[1])
        if ($A_OPEN[1] -le 0) { Add-Result "INFO blend1-window-solid: not judged, no hatching beside the picture when the film opened ($($A_OPEN -join ' '))" }
        else { Add-Verdict 'blend1-window-solid' ($solid -and $hatch) "beside the picture the window is solid, not a hole, while the blend plays, at the pause itself and paused (alpha / hatching: opened $($A_OPEN -join ' '), playing $($AP -join ' '), at the pause $($A0 -join ' '), paused $($A1 -join ' '))" }
        # STU-8z: the paused blend is drawn on the surface the running blend drew on.
        $nSurf = ([regex]::Matches($log, 'transition surface up')).Count
        Add-Verdict 'blend1-surface-stays-up' ($nSurf -eq 1) "the shader blend's drawing surface went up once and stayed up through the pause (it went up $nSurf times; an app from before 12-15 does not say)"

        # -- play goes on from there ------------------------------------------------------------------------------------
        $T_PLAY2 = Get-Now
        Tap-At $PX $PY
        $p = Save-Shot 'bp1_resumed'                        # as soon as a picture can be taken
        $K3 = Get-Colour $p; $W3 = Get-Way $K3[0] $K3[2]
        Add-Detail "blend: resumed: colour $($K3 -join ' '), from red to blue $W3 (it rested at $W2)"
        Add-Verdict 'blend1-resumes' ($W3 -ge $W2 - 0.04) "after play the blend goes on from where it rested, it does not start over ($W2 then $W3)"

        # -- the second blend (an ordinary dissolve), 22 to 30 s: pause inside it ------------------------------------------------
        # The emulator waited for clock 26.0 s. Here 25.0 s: the picture of the dissolve PLAYING is taken after the resume tap,
        # which costs a phone about 3 s (tap + screenshot), and from 26 s it could be taken after the dissolve's 30 s end.
        # STU-8y: the dissolve as it PLAYS, taken before any pause in it. Taken just after play went on from a pause, the
        # picture was still the paused one, right on any app (emulator run 49665710708, the app from before: 243 of 240).
        $HM = Wait-Head 23000 60
        $pMid = Save-Shot 'bp2_midplay'
        Add-Detail "blend: the playhead read $HM ms when the playing dissolve was taken (-1: no trace)"
        $H2 = Wait-Head 24800 30
        if ($H2 -lt 0) {
            $WAIT2 = [math]::Max(1.0, (25.0 - $S2) / $PACE - ((Get-Now) - $T_PLAY2))
            Add-Detail "blend: no trace: waiting $([math]::Round($WAIT2, 1)) s of wall clock for the middle of the second blend"
            Start-Sleep -Milliseconds ([int]($WAIT2 * 1000))
        } else { Add-Detail "blend: the playhead read $H2 ms when the second pause was sent" }
        Tap-At $PX $PY
        $p = Save-Shot 'bp2_atonce'                         # for the record, not judged: the dissolve as it PLAYED
        $K40 = Get-Colour $p; $W40 = Get-Way $K40[2] $K40[1]
        Start-Sleep 2
        $p = Save-Shot 'bp2_paused'
        $K4 = Get-Colour $p
        $C3 = Read-Clock
        Start-Sleep 8
        $p = Save-Shot 'bp2_later'
        $K5 = Get-Colour $p
        $C4 = Read-Clock
        $S3 = Get-Secs $C3
        $W4 = Get-Way $K4[2] $K4[1]; $W5 = Get-Way $K5[2] $K5[1]
        Add-Detail "blend: second pause: clock $C3 then $C4; colour $($K4 -join ' ') then $($K5 -join ' '); from blue to green $W4 then $W5"
        Add-Detail "blend: at the pause itself (the dissolve as it played): colour $($K40 -join ' '), from blue to green $W40"
        $log = Get-Log
        $pib = [regex]::Matches($log, 'Pause inside a blend: .*')
        if ($pib.Count -gt 0) { Add-Detail "blend: $($pib[$pib.Count - 1].Value)" }
        Add-Verdict 'blend2-paused-inside' ($S3 -ge 22.0 -and $S3 -lt 30.0) "the film was paused inside the second blend (the clock read $C3; the blend is 00:22 to 00:30)"
        Add-Verdict 'blend2-part-way' ($W4 -gt 0.04 -and $W4 -lt 0.96) "the picture is part-way through the dissolve ($W4 of the way from blue to green)"
        Add-Verdict 'blend2-holds' ($W4 -ge 0 -and [math]::Abs($W5 - $W4) -le 0.04) "eight seconds later the picture has not moved ($W4 then $W5)"
        Add-Verdict 'blend2-clock-still' (($C3 -ne '') -and $C3 -eq $C4) "the clock stands still ($C3 then $C4)"

        # The editor's own trace (tag PreviewTiming): one line per tick of the playhead. It is switched on by the editor's
        # stu5a_timing_trace extra, which the debug door does NOT pass when it opens a project by id: with no tick in the log
        # the two verdicts below are reported as INFO (not run), not as a failure of the app.
        $tlog = (& $Phone adb logcat -d -s PreviewTiming:I | Out-String)
        $tlog | Out-File -LiteralPath (Join-Path $Out 'bp_timing_log.txt') -Encoding utf8
        $ticks = @()
        foreach ($line in ($tlog -split "`r?`n")) {
            if ($line -match 'tick head=(-?\d+) sel=(\d+) blend=(\w+)(?: pos=(-?\d+))?(?: abs=(-?\d+))?') {
                $ticks += [pscustomobject]@{ Head = [long]$Matches[1]; Sel = [int]$Matches[2]; Blend = ($Matches[3] -eq 'true'); Abs = $(if ($Matches[5]) { [long]$Matches[5] } else { $null }) }
            }
        }
        $second = @($ticks | Where-Object { $_.Blend -and $_.Sel -eq 1 })
        Add-Detail "blend: ticks logged: $($ticks.Count), of them inside the second blend: $($second.Count)"
        if ($ticks.Count -eq 0) {
            Add-Result 'INFO blend2-clock-text-vs-playhead: not run, no PreviewTiming tick in the log (the debug door does not pass stu5a_timing_trace for a project opened by id)'
            Add-Result 'INFO blend2-clock-stays-with-playhead: not run, no PreviewTiming tick in the log (same reason)'
        } else {
            $HEAD = -1.0
            if ($second.Count -gt 0) { $HEAD = $second[$second.Count - 1].Head / 1000.0 }
            Add-Verdict 'blend2-clock-text-vs-playhead' ($HEAD -ge 0 -and [math]::Abs($S3 - $HEAD) -le 1.0) "paused inside the second blend, the clock text is the playhead's time, to within a second (text $S3 s, playhead $HEAD s; 6 s ahead before the fix)"
            $withAbs = @($second | Where-Object { $null -ne $_.Abs })
            $WORST = -1; if ($withAbs.Count -gt 0) { $WORST = ($withAbs | ForEach-Object { [math]::Abs($_.Abs - $_.Head) } | Measure-Object -Maximum).Maximum }
            Add-Verdict 'blend2-clock-stays-with-playhead' ($withAbs.Count -ge 5 -and $WORST -ge 0 -and $WORST -le 60) "while the second blend plays, the clock's time stays with the playhead (worst $WORST ms apart over $($withAbs.Count) ticks; an app from before the fix does not say)"
        }

        # -- STU-8y: the dissolve as it PLAYS -----------------------------------------------------------------------------------
        # Blue is 42 39 201 and green 41 200 40: green + blue is 240 for both, and for every true mix of the two.
        Tap-At $PX $PY
        $p = Save-Shot 'bp2_playing'                        # after the pause, for the record
        $K7 = Get-Colour $p; $SUM7 = $K7[1] + $K7[2]
        $K6 = Get-Colour $pMid
        $SUM6 = $K6[1] + $K6[2]; $W6 = Get-Way $K6[2] $K6[1]
        $SUM4 = $K4[1] + $K4[2]
        Add-Detail "blend: the dissolve playing, before the pause: colour $($K6 -join ' '), $W6 of the way; green + blue $SUM6 (paused it was $SUM4, playing on after the pause $SUM7; a true mix is 240)"
        Add-Verdict 'blend2-playing-part-way' ($W6 -gt 0.10 -and $W6 -lt 0.90) "the dissolve is part-way when the picture of it playing is taken ($W6 of the way from blue to green)"
        Add-Verdict 'blend2-playing-bright' ($SUM6 -ge 222) "a dissolve that plays is as bright as the export's mix (green + blue $SUM6 of 240, before any pause in it; about 190 at a third of the way before the fix)"

        $more = [regex]::Matches((Get-Log), 'GL live blend.*|Pause rests on the picture.*|Next clip without playing on.*')
        foreach ($mm in ($more | Select-Object -Last 6)) { Add-Detail "blend: log: $($mm.Value)" }
        Test-NoCrash 'blend-no-crash'
    } catch {
        if ("$_" -ne 'SKIP') { throw }
    }

    # =================================================================================================================
    # 3. EXPORT: the paused frame is one frame  (stu8_export_return.sh, STU-8c 12-15)
    # =================================================================================================================
    try {
        if (-not (Seed-Project $IdExport (Join-Path $Work 'export.json') @('TEST_stu8_frames.mp4'))) { Add-Result 'FAIL export-setup: the TEST project did not land in the app (details.txt)'; throw 'SKIP' }
        $nodes = Open-Project $IdExport 8
        if (-not $nodes) { Save-Shot 'er_no_editor' | Out-Null; Add-Result "FAIL export-setup: the editor did not open on the TEST project (open-$IdExport.txt)"; throw 'SKIP' }
        $pOpen = Save-Shot 'er_open'
        Add-Detail "export: CLOCK open: $(Read-Clock)"
        # A fresh dump if one comes; when the phone's dump fails, the places Open-Project gave are kept (run 1067: they were
        # thrown away for an empty dump and the play button was "not found").
        $fresh = Get-Screen
        if ($fresh -and (Find-Node $fresh 'btn_play_pause')) { $nodes = $fresh }
        $play = Find-Node $nodes 'btn_play_pause'
        $exp = Find-Node $nodes 'btn_export'
        if (-not $play) { Save-Shot 'er_no_play_button' | Out-Null; Add-Verdict 'export-play-button' $false 'the play button is found'; throw 'SKIP' }
        if (-not $exp) { Save-Shot 'er_no_export_button' | Out-Null; Add-Verdict 'export-button' $false 'the Export button is found'; throw 'SKIP' }
        $PX = $play.X; $PY = $play.Y

        # -- play some seconds, pause ---------------------------------------------------------------------------------------
        Tap-At $PX $PY
        Start-Sleep 4
        Tap-At $PX $PY                                      # by its place: a dump while the film plays takes long, and the film runs on
        Start-Sleep 5
        $pPaused = Save-Shot 'er_paused'
        $C1 = Read-Clock
        Add-Detail "export: CLOCK paused: $C1"

        # -- export one frame from the editor's own Export button -----------------------------------------------------------
        # The dialog may not be dumpable (animated Joybot): the "Export single frame" row is looked for by its words first, else it is
        # tapped where the emulator tapped it (250,1591 of 1080 x 2220) as FRACTIONS of this screen (this screen has the same
        # 1 : 2.056 shape); either way the check that follows (one more ticked box in the picture) says whether it worked.
        Assert-NoPrompt
        Tap-At $exp.X $exp.Y
        Start-Sleep 4
        $pDlg = Save-Shot 'er_export_dialog'
        $dn = Get-Screen
        $row = Find-Words $dn 'Export single frame'
        if ($row) { $tx = $row.X; $ty = $row.Y; Add-Detail "export: the single-frame row found by its words at $tx,$ty" }
        else {
            $tx = [int](0.2315 * $script:ScreenW); $ty = [int](0.7167 * $script:ScreenH)
            Add-Detail "export: the dialog could not be read; the single-frame row tapped at $tx,$ty ($($script:ScreenW) x $($script:ScreenH) screen, the emulator's 250,1591 of 1080 x 2220 as fractions)"
        }
        Tap-At $tx $ty
        Start-Sleep 3
        $pTick = Save-Shot 'er_export_ticked'
        # Ticking makes the dialog taller and it re-centres: count ticked (cyan) boxes in the boxes' column before and after.
        $T0 = Invoke-Math 'cyan' $pDlg; $T1 = Invoke-Math 'cyan' $pTick
        Add-Detail "export: cyan pixels in the tick-box column (1080-wide equivalent): $T0 before the tap, $T1 after"
        $ticked = ($T0 -match '^\d+$' -and $T1 -match '^\d+$' -and [int]$T1 -ge [int]$T0 + 300)
        Add-Verdict 'export-tick' $ticked "the 'Export single frame' box is ticked (one more ticked box in the picture)"
        if (-not $ticked) { throw 'SKIP' }
        $go = Invoke-Math 'exportnow' $pTick
        Add-Detail "export: 'Export Now' by its colour: $(if ($go) { $go } else { 'not found' })"
        if (-not $go) { Add-Verdict 'export-now-button' $false "'Export Now' is found (by its colour)"; throw 'SKIP' }
        $gx = [int](($go -split '\s+')[0]); $gy = [int](($go -split '\s+')[1])
        Tap-At $gx $gy
        $done = $false
        # A one-frame export still renders the film up to that frame; wait for its end (closing early only minimises a running export).
        for ($i = 0; $i -lt 100; $i++) {
            Start-Sleep 3
            if ((Get-Log) -match 'ExportService.*Export (completed|failed|cancelled)') { $done = $true; break }
        }
        Start-Sleep 3
        $null = Save-Shot 'er_export_done'
        $log = Get-Log
        $log | Out-File -LiteralPath (Join-Path $Out 'er_logcat.txt') -Encoding utf8
        foreach ($mm in ([regex]::Matches($log, 'single-frame.*|Export (started|completed|failed).*|ExportService.*') | Select-Object -Last 8)) { Add-Detail "export: log: $($mm.Value)" }
        Add-Verdict 'export-finished' $done 'the one-frame export finished (log)'
        $pr = [regex]::Matches($log, 'Pause rests on the picture: .*')
        foreach ($mm in ($pr | Select-Object -Last 2)) { Add-Detail "export: $($mm.Value)" }
        $sf = [regex]::Matches($log, 'single-frame: T=\d+ms')
        if ($sf.Count -gt 0) { Add-Detail "export: $($sf[$sf.Count - 1].Value)" }

        # The exported image, by the file name the export logged (its folder is blanked in the log).
        $imgName = ''
        $cm = [regex]::Matches($log, 'Single-frame export completed: .*')
        # The whole name after the last folder: it has spaces ("TEST stu8 export return 3.png"); the name's last word alone
        # ("3.png") found another app's sticker of that name (run studiopat-stu8c-touch-joycreator, 12-16).
        if ($cm.Count -gt 0) { $nm = [regex]::Match($cm[$cm.Count - 1].Value, '([^/\\:]+\.png)\s*$'); if ($nm.Success) { $imgName = $nm.Groups[1].Value.Trim() } }
        $imgLocal = Join-Path $Out 'zz_er_exported.png'
        if (Test-Path -LiteralPath $imgLocal) { Remove-Item -LiteralPath $imgLocal -Force }
        $imgDev = ''
        if ($imgName) {
            $imgDev = ((& $Phone adb shell "find /sdcard/ -name '$imgName' 2>/dev/null | head -1" | Out-String).Trim() -split "`r?`n" | Select-Object -First 1)
            if ($imgDev) {
                & $Phone adb pull $imgDev $imgLocal | Out-Null
                $script:ExportedOnSdcard = $imgDev
                if ($imgName -notmatch 'TEST') { $script:ExportedNote = "the exported image $imgName (name without TEST) was left on the phone at ${imgDev}: not removed by this entry" }
            } else {
                $imgDev = ((& $Phone adb shell "run-as $Pkg find . -name '$imgName' 2>/dev/null | head -1" | Out-String).Trim() -split "`r?`n" | Select-Object -First 1)
                if ($imgDev) {
                    & $Phone shell-write "run-as $Pkg cp $imgDev $DevTmp/TEST_stu8_exported.png" | Out-Null
                    & $Phone adb pull "$DevTmp/TEST_stu8_exported.png" $imgLocal | Out-Null
                    if ($imgName -notmatch 'TEST') { $script:ExportedNote = "the exported image $imgName (name without TEST) stays in the app's private folder at ${imgDev}: not removed by this entry" }
                }
            }
        }
        $imgBytes = 0; if (Test-Path -LiteralPath $imgLocal) { $imgBytes = (Get-Item -LiteralPath $imgLocal).Length }
        Add-Detail "export: the exported image: $(if ($imgName) { $imgName } else { 'no name in the log' }) at $(if ($imgDev) { $imgDev } else { 'nowhere found' }), $imgBytes bytes fetched"

        # back to the editor: the export screen's ARROW when the screen can be read, else the phone's Back. NOT the tick ("Done"),
        # which saves and LEAVES the editor. A system prompt (storage, an account) is never tapped or backed out of: stop.
        Assert-NoPrompt
        $bn = Get-Screen
        if ($bn) {
            $arrow = Find-Node $bn 'export_btn_back'
            if ($arrow) { Tap-At $arrow.X $arrow.Y; Add-Detail "export: closed with the export screen's arrow" }
            elseif (Find-Node $bn 'btn_play_pause') { Add-Detail 'export: the editor is already in front' }
            else { & $Phone key KEYCODE_BACK | Out-Null; Add-Detail 'export: closed with Back (unknown screen)' }
        } else { & $Phone key KEYCODE_BACK | Out-Null; Add-Detail 'export: closed with Back (the screen could not be read)' }
        Start-Sleep 8
        $pBack = Save-Shot 'er_back'
        $bn = Get-Screen
        $front = ($bn -and (Find-Node $bn 'btn_play_pause') -and -not (Find-Node $bn 'export_btn_done'))
        Add-Verdict 'export-editor-back' ([bool]$front) 'the editor is in front again'
        $C2 = Read-Clock
        Add-Detail "export: CLOCK back in the editor: $C2"
        Add-Verdict 'export-clock-same' (($C1 -ne '') -and $C1 -eq $C2) "the clock reads the same before and after the export ($C1 / $C2)"

        # -- the same frame? read the frame number each picture shows ------------------------------------------------------------
        $F_OPEN = Get-FrameNo $pOpen; $F_PAUSED = Get-FrameNo $pPaused; $F_BACK = Get-FrameNo $pBack; $F_IMG = Get-FrameNo $imgLocal
        Add-Detail "export: frame number: at opening $F_OPEN, paused $F_PAUSED, after the export $F_BACK, in the exported image $F_IMG"
        Add-Verdict 'export-frames-readable' ($F_OPEN -ge 0 -and $F_PAUSED -ge 0 -and $F_BACK -ge 0) "the frame number can be read off all three pictures ($F_OPEN, $F_PAUSED, $F_BACK)"
        Add-Verdict 'export-paused-away-from-first' ($F_PAUSED -ge $F_OPEN + 30) "the film was paused well away from its first frame (frame $F_PAUSED; it opened on frame $F_OPEN)"
        # The playhead when the export took the player away: "Playback state: READY, pendingSeek=<ms>" is the reload asking for that moment.
        $seek = -1
        $sm = [regex]::Matches($log, 'Playback state: READY, pendingSeek=(\d+)')
        if ($sm.Count -gt 0) { $seek = [long]$sm[$sm.Count - 1].Groups[1].Value }
        # Builds from 12-16 reload with pendingSeek -1 or 0 (the gapless engine keeps its place; runs studiopat-stu8c-touch and
        # -touch2): the playhead is then where the pause put it, the "rest=<ms>" of the pause line.
        if ($seek -le 0) { $rm = [regex]::Matches($log, 'Pause rests on the picture: clock=\d+ms drawn=\d+ms rest=(\d+)ms'); if ($rm.Count -gt 0) { $seek = [long]$rm[$rm.Count - 1].Groups[1].Value } }
        $F_HEAD = -1; if ($seek -ge 0) { $F_HEAD = [int][math]::Floor(($seek * 30 + 999) / 1000) }   # the first frame at or after it
        Add-Detail "export: the playhead when the export took the player: $seek ms = frame $F_HEAD; the paused picture showed frame $F_PAUSED ($($F_HEAD - $F_PAUSED) behind)"
        $D_FR = [math]::Abs($F_BACK - $F_HEAD)
        Add-Verdict 'export-back-on-playhead' ($F_BACK -ge 0 -and $F_HEAD -ge 30 -and $D_FR -le 1) "after the export the preview is on the playhead's frame, to within one frame (frame $F_BACK against $F_HEAD; it was the first frame before the fix)"
        Add-Verdict 'export-back-is-paused-frame' ($F_PAUSED -ge 30 -and $F_BACK -eq $F_PAUSED) "after the export the preview shows the very frame the film was paused on (frame $F_BACK against $F_PAUSED; 17 frames on, before the fix)"
        Add-Verdict 'export-image-readable' ($F_IMG -ge 0) "the exported image can be read (frame $F_IMG)"
        Add-Verdict 'export-image-is-paused-frame' ($F_PAUSED -ge 30 -and $F_IMG -eq $F_PAUSED) "the exported image is the frame that was on screen (frame $F_IMG against $F_PAUSED; 14 frames on, before the fix)"
        Test-NoCrash 'export-no-crash'
    } catch {
        if ("$_" -ne 'SKIP') { throw }
    }

    # =================================================================================================================
    # 4. TAP: a pause tap that lands while play is still starting pauses  (stu8_pause_holds.sh, STU-8d step 1)
    # =================================================================================================================
    # Play waits for the sound lanes before the film moves (2 to 310 ms on the emulator); a second tap inside that wait was
    # read as another "play" and the film ran on. The editor logs "Pause tap while play was still starting" when a tap
    # lands there, so the case is known to be reached. "input" taps are too slow for it (each starts a program, about half
    # a second); the touches go straight to the touchscreen (Get-TouchPanel), 0.15 s apart.
    try {
        $tp = Get-TouchPanel
        if (-not $tp) { Add-Result 'INFO tap-starting-wait: not run: no touchscreen this shell may write (touch-panel.txt)'; throw 'SKIP' }
        if (-not (Seed-Project $IdTap (Join-Path $Work 'tap.json') @('TEST_stu8_frames.mp4'))) { Add-Result 'FAIL tap-setup: the TEST project did not land in the app (details.txt)'; throw 'SKIP' }
        $nodes = Open-Project $IdTap 8
        if (-not $nodes) { Save-Shot 'tp_no_editor' | Out-Null; Add-Result "FAIL tap-setup: the editor did not open on the TEST project (open-$IdTap.txt)"; throw 'SKIP' }
        $play = Find-Node $nodes 'btn_play_pause'
        if (-not $play) { Save-Shot 'tp_no_play_button' | Out-Null; Add-Verdict 'tap-play-button' $false 'the play button is found'; throw 'SKIP' }
        $PX = $play.X; $PY = $play.Y
        $saved = $script:Touch; $script:Touch = $tp
        $one = "$(Get-TouchCmd DOWN $PX $PY); sleep 0.05; $(Get-TouchCmd UP $PX $PY)"
        $script:Touch = $saved
        $hits0 = ([regex]::Matches((Get-Log), 'Pause tap while play was still starting')).Count
        $ranOn = 0; $moved = 0
        for ($r = 1; $r -le 3; $r++) {
            $c0 = Read-Clock
            & $Phone adb shell "$one; sleep 0.15; $one" | Out-Null
            Start-Sleep 3
            $ca = Read-Clock
            Start-Sleep 3
            $cb = Read-Clock
            Save-Shot "tp_round$r" | Out-Null
            Add-Detail "tap: round ${r}: clock $c0 before, $ca and $cb after the two touches"
            if ($ca -and $cb -and $ca -ne $cb) { $ranOn++; Tap-At $PX $PY; Start-Sleep 3 }   # it ran on: stop it for the next round
            if ($ca -and $c0 -and $ca -ne $c0) { $moved++ }
        }
        $hits = ([regex]::Matches((Get-Log), 'Pause tap while play was still starting')).Count - $hits0
        Add-Detail "tap: second touches that landed while play was still starting, by the editor's log: $hits of 3; the clock moved in $moved rounds"
        Add-Verdict 'tap-inside-starting-wait' ($hits -ge 1) "a pause tap landed while play was still starting, by the editor's own log ($hits of 3 rounds; without one this case was not reached)"
        Add-Verdict 'tap-pause-holds' ($ranOn -eq 0) "play and pause 0.15 s apart, three times: the film stands still after every pair (it ran on $ranOn times; before 12-15 a pause in the starting wait was read as play)"
        Test-NoCrash 'tap-no-crash'
    } catch {
        if ("$_" -ne 'SKIP') { throw }
    }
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
