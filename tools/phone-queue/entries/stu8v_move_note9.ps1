param([string]$Out)
# DEVICE: note9
# STALL-MIN: 12
# STU-8v on a real phone: the Move tab's TIME and LINE UP buttons, on a title and on a sound, judged from the saved project (the
# emulator's twin is tools/cloud/emulator/scripts/stu8v_time_lineup.sh). Film 20 s, title 2 to 5 s, a 4 s sound at 12 s.
# Touches only TEST projects; nothing uninstalled or cleared; no setting changed. Uses the queue's looks-lib.ps1.

. 'C:\Temp\phone-queue\lib\looks-lib.ps1'
$Apk = '@@APK@@'
$pyCmd = Get-Command python -ErrorAction SilentlyContinue
if (-not $pyCmd -or -not (Get-Command ffmpeg -ErrorAction SilentlyContinue)) { Add-Result 'FAIL setup: python or ffmpeg missing'; exit 0 }
$script:PyExe = $pyCmd.Source
if (-not (Test-Path -LiteralPath $Apk)) { Add-Result "FAIL setup: APK missing ($Apk)"; exit 0 }
& $Phone holds *> (Join-Path $Out 'holds.txt')
if ($LASTEXITCODE -ne 0) { Add-Result 'FAIL setup: the queue does not hold the phone (holds.txt)'; exit 0 }
$Media = @('TEST_mv_A.png', 'TEST_mv_S.m4a')
$Id = "TEST-looks-move-$RunTag"

# the title's and the sound's times, from the project the app saved (it saves 3 s after an edit)
function Read-Times {
    Start-Sleep 5
    $t = (& $Phone adb shell "run-as $Pkg cat $ProjDir/$Id/project.json" | Out-String)
    try { $tl = ($t | ConvertFrom-Json).timeline } catch { Add-Result 'FAIL the saved project could not be read'; throw 'STOP' }
    $x = @($tl.textOverlays)[0]; $a = @($tl.audioClips)[0]
    return [pscustomobject]@{ S = [long]$x.startMs; E = [long]$x.endMs; O = [long]$a.offsetMs; L = [long]($a.outPointMs - $a.inPointMs) }
}
function Test-Near([long]$a, [long]$b, [long]$by) { return [math]::Abs($a - $b) -le $by }
# a control on the screen now, by the start of its description or its words
function Find-Now([string]$pattern) { $screen = Get-Screen; return (Find-Words $screen $pattern) }
function Press([string]$pattern, [string]$tag) {
    $b = Find-Now $pattern
    if (-not $b) { Add-Result "FAIL no button '$pattern'"; return $false }
    Tap-At $b.X $b.Y; Start-Sleep 1
    $null = Save-Shot $tag
    return $true
}
# the playhead to a share of the film, on the overview strip; returns the clock's time in ms (whole seconds)
function Set-Head([double]$share) {
    Tap-At ([int]($tl.L + ($tl.R - $tl.L) * $share)) ([int]($tl.T + ($tl.B - $tl.T) * 0.04)); Start-Sleep 2
    $c = Read-Clock
    if ($c -match '(\d+):(\d+)') { return ([int]$Matches[1] * 60 + [int]$Matches[2]) * 1000 }
    return -1
}
function Open-MoveTab([string]$tag) {
    for ($i = 0; $i -lt 4; $i++) {
        $screen = Get-Screen
        $m = $screen | Where-Object { $_.Desc -eq 'Move' -or $_.Text -eq 'Move' } | Sort-Object { $_.Y } | Select-Object -First 1
        if ($m) { Tap-At $m.X $m.Y; Start-Sleep 2; if (Find-Now '^Line its start up') { $null = Save-Shot $tag; return $true } }
        Start-Sleep 1
    }
    Save-Nodes $screen "nodes_$tag"; $null = Save-Shot "${tag}_missing"
    return $false
}

try {
    Write-Temp 'start'
    Assert-NoPrompt
    & $Phone key KEYCODE_HOME | Out-Null; Start-Sleep 2
    & $Phone install $Apk *> (Join-Path $Out 'install.txt')
    if ((Get-Content -LiteralPath (Join-Path $Out 'install.txt') -Raw) -notmatch 'Success|install skipped') { Add-Result 'FAIL setup: install did not report Success (install.txt)'; throw 'STOP' }
    New-Item -ItemType Directory -Force $Work | Out-Null
    $json = Join-Path $Work "$Id.json"
    [IO.File]::WriteAllText((Join-Path $Work 'make.py'), @'
import json, sys
pkg, pid, out = sys.argv[1:4]
base = "file:///data/data/%s/files/faditor/projects/%s/TEST_mv_" % (pkg, pid)
clips = [dict(id="TEST-" + n, sourceUri=base + "A.png", imageClip=True, inPointMs=0, outPointMs=10000,
              sourceDurationMs=3600000, audioMuted=True, displayName=n) for n in "AB"]
text = [dict(id="TEST-t1", text="ONE", colorInt=-1, centerX=0.5, centerY=0.3, sizeFraction=0.12, startMs=2000, endMs=5000, layerId="L1")]
sound = [dict(id="TEST-s", sourceUri=base + "S.m4a", sourceDurationMs=4000, inPointMs=0, outPointMs=4000, offsetMs=12000)]
json.dump(dict(schemaVersion=7, id=pid, name=pid, createdAt=1795889329454, lastModified=1795889706543,
    timeline=dict(clips=clips, overlayClips=[], rippleMode="ripple", textOverlays=text, audioClips=sound), canvasPreset="original",
    exportSettings=dict(resolution="ORIGINAL", quality="HIGH", format="MP4", cleanAudio=False)), open(out, "w"))
'@)
    & $script:PyExe -I (Join-Path $Work 'make.py') $Pkg $Id $json | Out-Null
    & ffmpeg -loglevel error -y -f lavfi -i 'color=c=0x2846C8:s=360x640' -frames:v 1 (Join-Path $Work 'TEST_mv_A.png') | Out-Null
    & ffmpeg -loglevel error -y -f lavfi -i 'sine=f=440:d=4' -c:a aac (Join-Path $Work 'TEST_mv_S.m4a') | Out-Null
    foreach ($m in $Media) { & $Phone adb push (Join-Path $Work $m) "$DevTmp/$m" | Out-Null }
    & $Phone shell-write "chmod 644 $DevTmp/TEST_mv_A.png $DevTmp/TEST_mv_S.m4a" | Out-Null
    if (-not (Seed-Project $Id $json $Media)) { Add-Result "FAIL setup: $Id did not land"; throw 'STOP' }
    $n = Open-Project $Id 5
    if (-not $n) { Add-Result "FAIL setup: $Id did not open"; throw 'STOP' }
    $tl = Find-Node $n 'editor_timeline_view'; $pic = Find-Node $n 'player_container'

    # --- the title
    $null = Set-Head 0.17
    Tap-At ([int](($pic.L + $pic.R) / 2)) ([int]($pic.T + ($pic.B - $pic.T) * 0.3)); Start-Sleep 3
    if (-not (Open-MoveTab 'title_move_tab')) { Add-Result "FAIL the title's Move tab was not reached"; throw 'STOP' }
    $a = Read-Times
    $c = Set-Head 0.40
    if (Press '^End here: stretch' 'title_end_here') {
        $b = Read-Times
        Add-Verdict 'title, End here' ((Test-Near $b.E $c 1000) -and $b.E -ne $a.E -and $b.S -eq $a.S) "clock $c ms, end $($a.E) to $($b.E), start $($a.S) to $($b.S)"; $a = $b
    }
    $c = Set-Head 0.05
    if (Press '^Start here: stretch' 'title_start_here') {
        $b = Read-Times
        Add-Verdict 'title, Start here' ((Test-Near $b.S $c 1000) -and $b.S -ne $a.S -and $b.E -eq $a.E) "clock $c ms, start $($a.S) to $($b.S), end $($a.E) to $($b.E)"; $a = $b
    }
    # line up with the sound: the chip is tapped until it names it
    $chip = $null
    for ($i = 0; $i -lt 6; $i++) {
        $chip = Find-Now '^To .+'
        if (-not $chip -or $chip.Text -match 'TEST_mv_S|[Ss]ound') { break }
        Tap-At $chip.X $chip.Y; Start-Sleep 2
    }
    Add-Verdict 'the chip can name the sound' ([bool]($chip -and $chip.Text -match 'TEST_mv_S|[Ss]ound')) "it reads '$($chip.Text)'"
    $len = $a.E - $a.S
    if ($chip -and $chip.Text -match 'TEST_mv_S|[Ss]ound') {
        foreach ($w in @(@('start', '^Line its start up'), @('end', '^Line its end up'), @('centre', '^Centre it on'))) {
            if (-not (Press $w[1] "title_line_$($w[0])")) { continue }
            $b = Read-Times
            $got = switch ($w[0]) { 'start' { $b.S } 'end' { $b.E } default { ($b.S + $b.E) / 2 } }
            $want = switch ($w[0]) { 'start' { $a.O } 'end' { $a.O + $a.L } default { $a.O + $a.L / 2 } }
            Add-Verdict "title, line up $($w[0])" ((Test-Near $got $want 60) -and ($b.E - $b.S) -eq $len) "$got ms, the sound's is $want; length $($b.E - $b.S) of $len"
        }
    }
    if (Press '^Full length' 'title_full') {
        $b = Read-Times
        Add-Verdict 'title, Full length' ($b.S -le 50 -and $b.E -ge 19950) "$($b.S) to $($b.E) of 20000"
    }
    & $Phone key KEYCODE_BACK | Out-Null; Start-Sleep 2

    # --- the sound: its drawer opens by holding its tape, which lies under the film
    $null = Set-Head 0.70
    $got = $false
    foreach ($f in 0.85, 0.78, 0.92, 0.70) {
        $x = [int](($tl.L + $tl.R) / 2); $y = [int]($tl.T + ($tl.B - $tl.T) * $f)
        & $Phone shell-write "input swipe $x $y $x $y 900" | Out-Null; Start-Sleep 3
        $screen = Get-Screen
        if (Find-Words $screen 'TEST_mv_S\.m4a|Sound') { if (Open-MoveTab 'sound_move_tab') { $got = [bool](Find-Now '^Start here: slide'); if ($got) { break } } }
        & $Phone key KEYCODE_BACK | Out-Null; Start-Sleep 2
    }
    if (-not $got) { Add-Result "FAIL the sound's Move tab was not reached" }
    else {
        $a = Read-Times
        $c = Set-Head 0.25
        if (Press '^Start here: slide' 'sound_start_here') {
            $b = Read-Times
            Add-Verdict 'sound, Start here' ((Test-Near $b.O $c 1000) -and $b.O -ne $a.O -and $b.L -eq $a.L) "clock $c ms, start $($a.O) to $($b.O), length $($b.L)"; $a = $b
        }
        $c = Set-Head 0.60
        if (Press '^End here: slide' 'sound_end_here') {
            $b = Read-Times
            Add-Verdict 'sound, End here' ((Test-Near ($b.O + $b.L) $c 1000) -and $b.O -ne $a.O -and $b.L -eq $a.L) "clock $c ms, end $($b.O + $b.L), length $($b.L)"
        }
    }
    Test-NoCrash 'move-no-crash'
}
catch { if ("$_" -ne 'STOP') { Add-Result "FAIL the script stopped: $_" } }
finally {
    try {
        & $Phone key KEYCODE_HOME | Out-Null
        & $Phone shell-write am force-stop $Pkg | Out-Null
        foreach ($m in $Media) { & $Phone shell-write rm -f "$DevTmp/$m" | Out-Null }
        if (Test-Path -LiteralPath $Work) { Remove-Item -LiteralPath $Work -Recurse -Force -ErrorAction SilentlyContinue }
    } catch { Add-Result "INFO cleanup did not finish: $_" }
    try { Write-Temp 'end' } catch { }
}
exit 0
