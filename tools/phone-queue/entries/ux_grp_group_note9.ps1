param([string]$Out)
# DEVICE: note9
# STALL-MIN: 12
# UX-GRP e on a real phone: about forty titles boxed and kept Together, the saved group opened again, a tap picks them all,
# one drag moves every one by the same amount, one Undo puts every one back, on the timeline and on the picture; how smooth
# the drag is against a plain scrub; the picture never goes black.
# Touches only TEST projects; nothing uninstalled or cleared; no setting changed. Uses the queue's looks-lib.ps1.

. 'C:\Temp\phone-queue\lib\looks-lib.ps1'
$Apk = '@@APK@@'
$pyCmd = Get-Command python -ErrorAction SilentlyContinue
if (-not $pyCmd -or -not (Get-Command ffmpeg -ErrorAction SilentlyContinue)) { Add-Result 'FAIL setup: python or ffmpeg missing'; exit 0 }
$script:PyExe = $pyCmd.Source
if (-not (Test-Path -LiteralPath $Apk)) { Add-Result "FAIL setup: APK missing ($Apk)"; exit 0 }
& $Phone holds *> (Join-Path $Out 'holds.txt')
if ($LASTEXITCODE -ne 0) { Add-Result 'FAIL setup: the queue does not hold the phone (holds.txt)'; exit 0 }
$Media = @('TEST_ux_A.png', 'TEST_ux_B.png', 'TEST_ux_C.png', 'TEST_ux_D.png', 'TEST_ux_V.mp4')
$Film = "$DevTmp/TEST_ux.mp4"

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
# Films the screen while one touch runs, then counts how long the film's own picture (a flat colour) was black.
function Measure-Black([string]$What, [string]$Touch, $box) {
    & $Phone adb logcat -c | Out-Null
    & $Phone shell-write "screenrecord --time-limit 8 $Film & sleep 2; $Touch; wait" | Out-Null
    $mp4 = Join-Path $Out "$What.mp4"
    & $Phone adb pull $Film $mp4 | Out-Null
    $x = [int]($box.L + ($box.R - $box.L) * 0.5); $y = [int]($box.T + ($box.B - $box.T) * 0.8)
    $r = (& $script:PyExe -I (Join-Path $Work 'black.py') $mp4 $x $y $box.ScreenW | Out-String).Trim()
    $on = ([regex]::Matches((Get-Log), 'live FX preview engaged')).Count
    Add-Result "INFO black, ${What}: $r; the effects engine started $on time(s)"
    if ($What -ne 'flip') {
        $ms = if ($r -match '^(\d+) ms black') { [int]$Matches[1] } else { 99999 }
        Add-Verdict "no black as the drag begins, $What" ($ms -le 17) "$ms ms"
    }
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
pkg, pid, extra, out = sys.argv[1], sys.argv[2], int(sys.argv[3]), sys.argv[4]
base = "file:///data/data/%s/files/faditor/projects/%s/TEST_ux_" % (pkg, pid)
clips = [dict(id="TEST-" + n, sourceUri=base + n + ".png", imageClip=True, inPointMs=0, outPointMs=3000,
              sourceDurationMs=3600000, audioMuted=True, displayName=n) for n in "ABCD"]
if extra < 0:       # the first clip is a film, not a photo
    clips[0] = dict(id="TEST-A", sourceUri=base + "V.mp4", inPointMs=0, outPointMs=3000, sourceDurationMs=3000, audioMuted=True, displayName="V")
def title(i, text, cx, cy, start, end, lane, size):
    return dict(id="TEST-" + i, text=text, colorInt=-1, centerX=cx, centerY=cy, sizeFraction=size, startMs=start, endMs=end, layerId=lane)
t = [title("t1", "ONE", 0.5, 0.3, 0, 3000, "L1", 0.09)]
for i in range(extra):
    t.append(title("x%d" % i, "n%d" % i, 0.1 + 0.2 * (i % 5), 0.05 + 0.1 * (i % 9), 300 * i, 300 * i + 280, "X%d" % (i % 6), 0.04))
json.dump(dict(schemaVersion=7, id=pid, name=pid, createdAt=1795889329454, lastModified=1795889706543,
    timeline=dict(clips=clips, overlayClips=[], rippleMode="ripple", textOverlays=t, audioClips=[]), canvasPreset="original",
    exportSettings=dict(resolution="ORIGINAL", quality="HIGH", format="MP4", cleanAudio=False)), open(out, "w"))
'@)
    [IO.File]::WriteAllText((Join-Path $Work 'black.py'), @'
import json, subprocess, sys
f, x, y, sw = sys.argv[1], int(sys.argv[2]), int(sys.argv[3]), int(sys.argv[4])
w = int(subprocess.run(["ffprobe", "-v", "error", "-select_streams", "v", "-show_entries", "stream=width", "-of", "csv=p=0", f],
                       capture_output=True, text=True).stdout.strip().strip(",") or 0)
k = w / sw if w else 1
raw = subprocess.run(["ffmpeg", "-loglevel", "error", "-i", f, "-vf", "fps=60,crop=8:8:%d:%d,scale=1:1,format=gray" % (x * k, y * k),
                      "-f", "rawvideo", "-"], capture_output=True).stdout
dark = [i for i, v in enumerate(raw) if v < 24]
print("%d ms black of %d ms filmed" % (len(dark) * 1000 // 60, len(raw) * 1000 // 60), "(from %d ms to %d ms)" % (dark[0] * 1000 // 60, dark[-1] * 1000 // 60) if dark else "")
'@)
    $c = @{ A = '0xC82828'; B = '0x28963C'; C = '0x2846C8'; D = '0xD2AA1E' }
    foreach ($k in $c.Keys) {
        $png = Join-Path $Work "TEST_ux_$k.png"
        & ffmpeg -loglevel error -y -f lavfi -i "color=c=$($c[$k]):s=360x640" -frames:v 1 $png | Out-Null
        & $Phone adb push $png "$DevTmp/TEST_ux_$k.png" | Out-Null
    }
    $mov = Join-Path $Work 'TEST_ux_V.mp4'
    & ffmpeg -loglevel error -y -f lavfi -i "color=c=0xC82828:s=360x640:r=30:d=3" -c:v libx264 -pix_fmt yuv420p $mov | Out-Null
    & $Phone adb push $mov "$DevTmp/TEST_ux_V.mp4" | Out-Null
    & $Phone shell-write "chmod 644 $DevTmp/TEST_ux_V.mp4 $DevTmp/TEST_ux_A.png $DevTmp/TEST_ux_B.png $DevTmp/TEST_ux_C.png $DevTmp/TEST_ux_D.png" | Out-Null

    $id = "TEST-looks-uxgroup-$RunTag"
    $n = Open-Seeded $id 40
    $tl = Find-Node $n 'editor_timeline_view'
    $d = (Get-Density) / 160.0
    $ruler = [int]($tl.T + 31 * $d); $x0 = [int]($tl.R - 80 * $d); $mx = [int](($tl.L + $tl.R) / 2 + 12 * $d)
    [IO.File]::WriteAllText((Join-Path $Work 'rows.py'), @'
import sys
from PIL import Image
im = Image.open(sys.argv[1]).convert("RGB"); what = sys.argv[2]; x, t, b = map(int, sys.argv[3:6])
def film(p): return p[0] > 150 and p[1] < 110 and p[2] < 110
def title(p): return p[2] > 130 and p[2] > p[0] + 30 and p[2] > p[1] + 60
f = film if what == "film" else title
best = (0, 0); a = None
for y in range(t, b + 1):
    on = y < b and f(im.getpixel((x, y)))
    if on and a is None: a = y
    if not on and a is not None:
        if y - a > best[1] - best[0]: best = (a, y)
        a = None
print(best[0], best[1])
'@)
    function Find-Row([string]$Png, [string]$What, [int]$Bottom) {
        $r = @((& $script:PyExe (Join-Path $Work 'rows.py') $Png $What $mx $ruler $Bottom | Out-String).Trim() -split '\s+')
        return [pscustomobject]@{ T = [int]$r[0]; B = [int]$r[1] }
    }
    # every title as saved: id -> start and place; and who is in the group
    function Read-State {
        Start-Sleep 5
        $t = (& $Phone adb shell "run-as $Pkg cat $ProjDir/$id/project.json" | Out-String)
        try { $p = ($t | ConvertFrom-Json).timeline } catch { Add-Result 'FAIL the saved project could not be read'; throw 'STOP' }
        $o = @{}
        foreach ($x in $p.textOverlays) { $o[$x.id] = [pscustomobject]@{ S = [long]$x.startMs; X = [math]::Round([double]$x.centerX, 3); Y = [math]::Round([double]$x.centerY, 3) } }
        $g = @(); foreach ($k in @($p.linkGroups)) { if ($k) { $g += , @($k.members | ForEach-Object { $_.id }) } }
        return [pscustomobject]@{ T = $o; G = $g; Clips = ((@($p.clips) | ForEach-Object { $_.id }) -join ' ') }
    }
    function Test-Same($a, $b) {
        if ($a.Clips -ne $b.Clips) { return 'the film changed' }
        $bad = @($a.T.Keys | Where-Object { $a.T[$_].S -ne $b.T[$_].S -or $a.T[$_].X -ne $b.T[$_].X -or $a.T[$_].Y -ne $b.T[$_].Y })
        return $(if ($bad.Count) { "$($bad.Count) differ: $($bad[0..2] -join ', ')" } else { '' })
    }
    function Read-Count {
        $w = Find-Words (Get-Screen) '^\d+ picked$'
        if ($w -and $w.Text -match '(\d+)') { return [int]$Matches[1] }
        return 0
    }
    function Move-ToStart {
        for ($k = 0; $k -lt 6; $k++) {
            & $Phone shell-write "input swipe $([int]($tl.L + 60 * $d)) $ruler $([int]($tl.R - 20 * $d)) $ruler 250" | Out-Null
            Start-Sleep -Milliseconds 700
        }
    }
    function Undo-Once([string]$Tag) {
        $u = Find-Node (Get-Screen) 'btn_undo'
        if ($u) { Tap-At $u.X $u.Y } else { Add-Result 'FAIL no Undo button' }
        Start-Sleep 1; $null = Save-Shot $Tag
    }

    & $Phone adb shell dumpsys gfxinfo $Pkg reset | Out-Null
    & $Phone shell-write "input swipe $x0 $ruler $([int]($x0 - 150 * $d)) $ruler 4000" | Out-Null
    $scrub = Read-Frames 'a plain scrub'
    Move-ToStart
    $strip = Find-Row (Save-Shot 'open') 'film' $tl.B
    Add-Detail "film from y=$($strip.T) to $($strip.B), timeline $($tl.T) to $($tl.B)"
    if ($strip.B - $strip.T -lt 10) { Add-Result 'FAIL setup: the film was not found on the timeline'; throw 'STOP' }
    $a0 = Read-State

    # --- 1. a box over the title lanes, then Together
    $sel = Find-Node $n 'btn_select_mode'
    Tap-At $sel.X $sel.Y; Start-Sleep 2
    & $Phone shell-write "input swipe $([int]($tl.L + 45 * $d)) $([int]($strip.T - 12 * $d)) $([int]($tl.R - 4 * $d)) $([int]($tl.T + 56 * $d)) 5000" | Out-Null
    Start-Sleep 2
    $count = Read-Count
    $null = Save-Shot 'boxed'
    Add-Verdict 'a box takes about forty' ($count -ge 35) "$count picked of 41 titles"
    $tog = Find-Words (Get-Screen) '^Together$'
    if (-not $tog) { Add-Result 'FAIL no Together button'; throw 'STOP' }
    Tap-At $tog.X $tog.Y; Start-Sleep 1
    $null = Save-Shot 'together'
    $a1 = Read-State
    $in = if ($a1.G.Count) { @($a1.G[0]) } else { @() }
    Add-Verdict 'one group holds them all' ($a1.G.Count -eq 1 -and $in.Count -eq $count) "$($a1.G.Count) group(s), $($in.Count) in it"
    $w = Test-Same $a0 $a1; Add-Verdict 'joining moved nothing' ($w -eq '') "$w"

    # --- 2. opened again: a tap on one, one drag on the timeline, one Undo
    $n = Open-Project $id 5
    if (-not $n) { Add-Result 'FAIL setup: the project did not open again'; throw 'STOP' }
    Move-ToStart
    $pic = Find-Node $n 'player_container'
    $box = [pscustomobject]@{ L = $pic.L; T = $pic.T; R = $pic.R; B = $pic.B; ScreenW = $script:ScreenW }
    $cx = [int](($pic.L + $pic.R) / 2); $hy = [int]($pic.T + ($pic.B - $pic.T) * 0.3)
    $row = Find-Row (Save-Shot 'opened_again') 'title' ([int]($strip.T - 4 * $d))
    $ty = [int](($row.T + $row.B) / 2)
    Add-Detail "a title's bar from y=$($row.T) to $($row.B)"
    Tap-At $mx $ty; Start-Sleep 2
    $c2 = Read-Count; $null = Save-Shot 'tapped'
    Add-Verdict 'a tap on one picks the whole group' ($c2 -gt 1 -and $c2 -eq $in.Count) "$c2 picked, $($in.Count) in the group"
    & $Phone adb shell dumpsys gfxinfo $Pkg reset | Out-Null
    $job = Start-Gesture "input swipe $mx $ty $([int]($mx + 100 * $d)) $ty 4000"
    Start-Sleep -Milliseconds 2200
    $null = Save-Shot 'dragging'
    Finish-Gesture $job 20 'group'
    $drag = Read-Frames 'dragging the group (one screenshot taken meanwhile)'
    $null = Save-Shot 'moved'
    $a2 = Read-State
    $by = @($in | ForEach-Object { $a2.T[$_].S - $a1.T[$_].S } | Sort-Object -Unique)
    $rest = @($a1.T.Keys | Where-Object { $in -notcontains $_ -and $a1.T[$_].S -ne $a2.T[$_].S })
    Add-Verdict 'every one moved by the same amount' ($by.Count -eq 1 -and $by[0] -gt 200 -and $rest.Count -eq 0) "by $($by -join ', ') ms; $($rest.Count) others moved"
    Add-Verdict 'the drag keeps up with a plain scrub' ($drag -gt 0 -and $scrub -gt 0 -and $drag -le [math]::Max(33, $scrub * 1.5)) "middle frame $drag ms, scrub $scrub ms"
    Undo-Once 'undone'
    $a3 = Read-State
    $w = Test-Same $a1 $a3; Add-Verdict 'one Undo puts every one back' ($w -eq '' -and $a3.G.Count -eq 1) "$w; $($a3.G.Count) group(s)"

    # --- 3. on the picture, filmed: never black, one Undo
    $n = Open-Project $id 5
    if (-not $n) { Add-Result 'FAIL setup: the project did not open a third time'; throw 'STOP' }
    Move-ToStart
    Tap-At $cx $hy; Start-Sleep 2
    $c3 = Read-Count; $null = Save-Shot 'picture_tapped'
    Add-Verdict 'a tap on the picture picks the whole group' ($c3 -gt 1 -and $c3 -eq $in.Count) "$c3 picked"
    Measure-Black 'picture' "input swipe $cx $hy $($cx + 80) $($hy + 60) 3000" $box
    $null = Save-Shot 'picture_moved'
    $a4 = Read-State
    Add-Verdict 'the title moved on the picture' ($a4.T['TEST-t1'].X -gt $a3.T['TEST-t1'].X) "$($a3.T['TEST-t1'].X) to $($a4.T['TEST-t1'].X)"
    Undo-Once 'picture_undone'
    $a5 = Read-State
    $w = Test-Same $a3 $a5; Add-Verdict 'one Undo puts the picture back' ($w -eq '') "$w"

    # --- 4. freed
    $f = Find-Words (Get-Screen) '^Together$'
    if (-not $f) { Tap-At $cx $hy; Start-Sleep 2; $f = Find-Words (Get-Screen) '^Together$' }
    if ($f) {
        Tap-At $f.X $f.Y; Start-Sleep 1; $null = Save-Shot 'freed'
        $a6 = Read-State; $w = Test-Same $a5 $a6
        Add-Verdict 'freed, and nothing moved' ($a6.G.Count -eq 0 -and $w -eq '') "$($a6.G.Count) group(s); $w"
    } else { Add-Result 'FAIL no Together button to free them' }
    Test-NoCrash 'group-no-crash'
}
catch { if ("$_" -ne 'STOP') { Add-Result "FAIL the script stopped: $_" } }
finally {
    try {
        & $Phone key KEYCODE_HOME | Out-Null
        & $Phone shell-write am force-stop $Pkg | Out-Null
        & $Phone shell-write rm -f $Film | Out-Null
        foreach ($k in @('A', 'B', 'C', 'D')) { & $Phone shell-write rm -f "$DevTmp/TEST_ux_$k.png" | Out-Null }
        & $Phone shell-write rm -f "$DevTmp/TEST_ux_V.mp4" | Out-Null
        if (Test-Path -LiteralPath $Work) { Remove-Item -LiteralPath $Work -Recurse -Force -ErrorAction SilentlyContinue }
    } catch { Add-Result "INFO cleanup did not finish: $_" }
    try { Write-Temp 'end' } catch { }
}
exit 0
