param([string]$Out)
# DEVICE: note9
# STALL-MIN: 12
# UX-GRP d, f, g on a real phone: hold to pick, sweep to add, After; one thing dropped on another is kept together and nothing
# moves; the stitch on a sound, closed and open. What each did is read from the saved project; one Undo each.
# Touches only TEST projects; nothing uninstalled or cleared; no setting changed. Uses the queue's looks-lib.ps1.

. 'C:\Temp\phone-queue\lib\looks-lib.ps1'
$Apk = '@@APK@@'
$pyCmd = Get-Command python -ErrorAction SilentlyContinue
if (-not $pyCmd -or -not (Get-Command ffmpeg -ErrorAction SilentlyContinue)) { Add-Result 'FAIL setup: python or ffmpeg missing'; exit 0 }
$script:PyExe = $pyCmd.Source
if (-not (Test-Path -LiteralPath $Apk)) { Add-Result "FAIL setup: APK missing ($Apk)"; exit 0 }
& $Phone holds *> (Join-Path $Out 'holds.txt')
if ($LASTEXITCODE -ne 0) { Add-Result 'FAIL setup: the queue does not hold the phone (holds.txt)'; exit 0 }
$Media = @('TEST_ux_A.png', 'TEST_ux_B.png', 'TEST_ux_C.png', 'TEST_ux_D.png', 'TEST_ux_S.wav')

function New-Json([string]$Id, [int]$Extra) {
    $j = Join-Path $Work "$Id.json"
    & $script:PyExe -I (Join-Path $Work 'make.py') $Pkg $Id $Extra $j | Out-Null
    return $j
}
function Open-Seeded([string]$Id, [int]$Extra) {
    if (-not (Seed-Project $Id (New-Json $Id $Extra) $Media)) { Add-Result "FAIL setup: $Id did not land"; throw 'STOP' }
    $n = Open-Project $Id 5
    if (-not $n) { Add-Result "FAIL setup: $Id did not open"; throw 'STOP' }
    return , $n
}
function Read-Frames([string]$What) {
    $t = (& $Phone adb shell dumpsys gfxinfo $Pkg | Out-String)
    $s = (($t -split "`n") | Where-Object { $_ -match 'Total frames|Janky frames:|50th|90th|95th|99th' } | ForEach-Object { $_.Trim() }) -join '; '
    Add-Result "INFO frames, ${What}: $s"
    if ($t -match '50th percentile: (\d+)ms') { return [int]$Matches[1] }
    return -1
}

try {
    Write-Temp 'start'
    Assert-NoPrompt
    & $Phone key KEYCODE_HOME | Out-Null; Start-Sleep 2
    & $Phone install $Apk *> (Join-Path $Out 'install.txt')
    if ((Get-Content -LiteralPath (Join-Path $Out 'install.txt') -Raw) -notmatch 'Success|install skipped') { Add-Result 'FAIL setup: install did not report Success (install.txt)'; throw 'STOP' }
    New-Item -ItemType Directory -Force $Work | Out-Null
    [IO.File]::WriteAllText((Join-Path $Work 'make.py'), @'
import json, sys
pkg, pid, out = sys.argv[1], sys.argv[2], sys.argv[4]
base = "file:///data/data/%s/files/faditor/projects/%s/TEST_ux_" % (pkg, pid)
clips = [dict(id="TEST-" + n, sourceUri=base + n + ".png", imageClip=True, inPointMs=0, outPointMs=2000,
              sourceDurationMs=3600000, audioMuted=True, displayName=n) for n in "ABCD"]
def title(i, text, cy, start, end):
    return dict(id="TEST-" + i, text=text, colorInt=-1, centerX=0.5, centerY=cy, sizeFraction=0.09, startMs=start, endMs=end, layerId="L1")
t = [title("t2", "TWO", 0.3, 2100, 3300), title("t3", "THREE", 0.6, 4200, 5200)]
snd = dict(id="TEST-s", sourceUri=base + "S.wav", sourceDurationMs=1500, inPointMs=0, outPointMs=1500, offsetMs=2500)
json.dump(dict(schemaVersion=7, id=pid, name=pid, createdAt=1795889329454, lastModified=1795889706543,
    timeline=dict(clips=clips, overlayClips=[], rippleMode="ripple", textOverlays=t, audioClips=[snd]), canvasPreset="original",
    exportSettings=dict(resolution="ORIGINAL", quality="HIGH", format="MP4", cleanAudio=False)), open(out, "w"))
'@)
    $c = @{ A = '0xC82828'; B = '0x28963C'; C = '0x2846C8'; D = '0xD2AA1E' }
    foreach ($k in $c.Keys) {
        $png = Join-Path $Work "TEST_ux_$k.png"
        & ffmpeg -loglevel error -y -f lavfi -i "color=c=$($c[$k]):s=360x640" -frames:v 1 $png | Out-Null
        & $Phone adb push $png "$DevTmp/TEST_ux_$k.png" | Out-Null
    }
    $mov = Join-Path $Work 'TEST_ux_S.wav'
    & ffmpeg -loglevel error -y -f lavfi -i "sine=frequency=440:duration=1.5:sample_rate=16000" $mov | Out-Null
    & $Phone adb push $mov "$DevTmp/TEST_ux_S.wav" | Out-Null
    & $Phone shell-write "chmod 644 $DevTmp/TEST_ux_S.wav $DevTmp/TEST_ux_A.png $DevTmp/TEST_ux_B.png $DevTmp/TEST_ux_C.png $DevTmp/TEST_ux_D.png" | Out-Null

    $id = "TEST-looks-uxdrop-$RunTag"
    $n = Open-Seeded $id 0
    $tl = Find-Node $n 'editor_timeline_view'
    $d = (Get-Density) / 160.0
    $ruler = [int]($tl.T + 31 * $d); $mx = [int](($tl.L + $tl.R) / 2 + 12 * $d)
    [IO.File]::WriteAllText((Join-Path $Work 'film.py'), @'
# where the red clip (0 to 2 s) lies on the timeline: left right top bottom
import sys
from PIL import Image
im = Image.open(sys.argv[1]).convert("RGB"); x, t, b = map(int, sys.argv[2:5])
red = lambda p: p[0] > 120 and p[1] < 130 and p[2] < 130 and p[0] > p[1] + 40
best = (0, 0); a = None
for y in range(t, b + 1):
    on = y < b and red(im.getpixel((x, y)))
    if on and a is None: a = y
    if not on and a is not None:
        if y - a > best[1] - best[0]: best = (a, y)
        a = None
top, bot = best; y = top + (bot - top) // 4      # clear of the clip's own words
l = r = x
while l > 0 and red(im.getpixel((l - 1, y))): l -= 1
while r < im.width - 1 and red(im.getpixel((r + 1, y))): r += 1
print(l, r, top, bot)
'@)
    function Read-State {
        Start-Sleep 5
        $t = (& $Phone adb shell "run-as $Pkg cat $ProjDir/$id/project.json" | Out-String)
        try { $p = ($t | ConvertFrom-Json).timeline } catch { Add-Result 'FAIL the saved project could not be read'; throw 'STOP' }
        $o = @($p.textOverlays); $s = @($p.audioClips)[0]
        $t2 = $o | Where-Object { $_.id -eq 'TEST-t2' }; $t3 = $o | Where-Object { $_.id -eq 'TEST-t3' }
        $g = @(); foreach ($k in @($p.linkGroups)) { if ($k) { $g += ((@($k.members | ForEach-Object { $_.id.Substring(5) }) | Sort-Object) -join '+') } }
        return [pscustomobject]@{ S = "$((@($p.clips) | ForEach-Object { $_.id.Substring(5) }) -join '') s=$($s.offsetMs) t2=$($t2.startMs) t3=$($t3.startMs)"
            T2 = [long]$t2.startMs; Snd = [long]$s.offsetMs; T3 = [long]$t3.startMs; G = ($g -join ' | '); Free = [bool]$s.freeOfFilm }
    }
    function Read-Count {
        $w = Find-Words (Get-Screen) '^\d+ picked$'
        if ($w -and $w.Text -match '(\d+)') { return [int]$Matches[1] }
        return 0
    }
    function Undo-Once {
        $u = Find-Node (Get-Screen) 'btn_undo'
        if ($u) { Tap-At $u.X $u.Y } else { Add-Result 'FAIL no Undo button' }
        Start-Sleep 1
    }
    function Hold-At([int]$X, [int]$Y) { & $Phone shell-write "input swipe $X $Y $X $Y 800" | Out-Null; Start-Sleep 1 }
    function Stop-Picking { $b = Find-Words (Get-Screen) '^Done$'; if ($b) { Tap-At $b.X $b.Y; Start-Sleep 1 } }
    # hold the first clip, delete it, read where everything went, take it back
    function Read-WithoutFirst([string]$Tag) {
        Hold-At $ax $fy
        $b = Find-Words (Get-Screen) '^Delete what is picked'
        if (-not $b) { Add-Result "FAIL $Tag : no Delete button after holding the first clip"; return $null }
        Tap-At $b.X $b.Y; Start-Sleep 2          # the middle of the button: its icon
        $q = Get-Screen
        if (-not (Find-Words $q '^Delete 1 picked')) { $null = Save-Shot "${Tag}_no_question"; Add-Result "FAIL $Tag : a tap on the bin asked nothing"; Stop-Picking; return $null }
        $ask = $q | Where-Object { $_.Text -eq 'Delete' } | Select-Object -First 1
        Tap-At $ask.X $ask.Y; Start-Sleep 2
        $null = Save-Shot $Tag
        $r = Read-State
        Undo-Once
        $back = Read-State
        Add-Verdict "$Tag, one Undo" ($back.S -eq $start.S) $back.S
        Stop-Picking
        return $r
    }

    $r = @((& $script:PyExe (Join-Path $Work 'film.py') (Save-Shot 'open') $mx $ruler $tl.B | Out-String).Trim() -split '\s+')
    $x0 = [int](($tl.L + $tl.R) / 2); $fy = [int](([int]$r[2] + [int]$r[3]) / 2)
    $pps = ([int]$r[1] + 5 * $d - $x0) / 2.0          # the clip is 2 s, less half the trim handle at its end
    Add-Detail "red clip $($r -join ' '), $([math]::Round($pps)) px a second, density $d"
    if ($pps -lt 20) { Add-Result 'FAIL setup: the film was not found on the timeline'; throw 'STOP' }
    $ax = [int]($x0 + 1.0 * $pps); $tx = [int]($x0 + 2.7 * $pps); $sx = [int]($x0 + 3.4 * $pps)
    $ty = [int]($fy - 60 * $d); $sy = [int]($fy + 86 * $d)
    $start = Read-State
    Add-Detail "start: $($start.S)"

    # --- 1. hold to pick, sweep to add, one drag, one Undo, After
    Hold-At $tx $ty
    $c = Read-Count; $null = Save-Shot 'held'
    Add-Verdict 'a hold picks the title' ($c -eq 1) "$c picked"
    & $Phone shell-write "input swipe $sx $($sy - 6) $($sx + 24) $sy 500" | Out-Null; Start-Sleep 1
    $c = Read-Count; $null = Save-Shot 'swept'
    Add-Verdict 'a sweep adds the sound' ($c -eq 2) "$c picked"
    $s1 = Read-State; Add-Verdict 'and nothing moved' ($s1.S -eq $start.S) $s1.S
    & $Phone shell-write "input swipe $tx $ty $([int]($tx + 60 * $d)) $ty 1500" | Out-Null; Start-Sleep 1
    $null = Save-Shot 'moved_two'
    $s1 = Read-State; $by = $s1.T2 - $start.T2
    Add-Verdict 'one drag moves both alike' ($by -gt 300 -and ($s1.Snd - $start.Snd) -eq $by -and $s1.T3 -eq $start.T3) $s1.S
    Undo-Once; $s1 = Read-State; Add-Verdict 'one Undo puts both back' ($s1.S -eq $start.S) $s1.S
    $a = Find-Words (Get-Screen) '^After$'
    if ($a) { Tap-At $a.X $a.Y; Start-Sleep 1 }
    $c = Read-Count; $null = Save-Shot 'after'
    Add-Verdict 'After picks what comes after the playhead' ($c -ge 6) "$c picked of 7"
    Stop-Picking

    # --- 2. drop the title on the sound: hold, go there, rest, let go
    $s = "input motionevent DOWN $tx $ty; sleep 0.8"
    foreach ($i in 1..6) { $s += "; input motionevent MOVE $([int]($tx + ($sx - $tx) * $i / 6)) $([int]($ty + ($sy - $ty) * $i / 6))" }
    & $Phone shell-write "$s; sleep 1.2" | Out-Null
    $null = Save-Shot 'drop_lit'
    & $Phone shell-write "input motionevent UP $sx $sy" | Out-Null; Start-Sleep 1
    $null = Save-Shot 'drop_joined'
    $s1 = Read-State
    Add-Verdict 'dropped on the sound: kept together' ($s1.G -eq 's+t2') "[$($s1.G)]"
    Add-Verdict 'the drop moved nothing' ($s1.S -eq $start.S) $s1.S
    Undo-Once; $s1 = Read-State
    Add-Verdict 'one Undo frees them' ($s1.G -eq '' -and $s1.S -eq $start.S) "[$($s1.G)] $($s1.S)"
    Stop-Picking

    # --- 3. the stitch: closed the sound goes with the film, open it keeps its time
    $g1 = Read-WithoutFirst 'closed_first_deleted'
    if ($g1) { Add-Verdict 'closed: the sound goes with the clip above it' ($g1.S -eq 'BCD s=500 t2=100 t3=2200') $g1.S }
    $kx = [int]($x0 + 2.5 * $pps + 17 * $d); $ky = [int]($fy + 49 * $d)
    Tap-At $kx $ky; Start-Sleep 1; $null = Save-Shot 'stitch_open'
    $s1 = Read-State
    Add-Verdict 'a tap on the mark opens it' ($s1.Free -and $s1.S -eq $start.S) "free: $($s1.Free); $($s1.S)"
    $g2 = Read-WithoutFirst 'open_first_deleted'
    if ($g2) { Add-Verdict 'open: the sound keeps its own time' ($g2.S -eq 'BCD s=2500 t2=100 t3=2200') $g2.S }
    Undo-Once; $s1 = Read-State
    Add-Verdict 'one more Undo closes it' (-not $s1.Free) "free: $($s1.Free)"
    Test-NoCrash 'drop-no-crash'
}
catch { if ("$_" -ne 'STOP') { Add-Result "FAIL the script stopped: $_" } }
finally {
    try {
        & $Phone key KEYCODE_HOME | Out-Null
        & $Phone shell-write am force-stop $Pkg | Out-Null
        foreach ($k in @('A', 'B', 'C', 'D')) { & $Phone shell-write rm -f "$DevTmp/TEST_ux_$k.png" | Out-Null }
        & $Phone shell-write rm -f "$DevTmp/TEST_ux_S.wav" | Out-Null
        if (Test-Path -LiteralPath $Work) { Remove-Item -LiteralPath $Work -Recurse -Force -ErrorAction SilentlyContinue }
    } catch { Add-Result "INFO cleanup did not finish: $_" }
    try { Write-Temp 'end' } catch { }
}
exit 0
