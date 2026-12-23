param([string]$Out)
# DEVICE: note9
# STALL-MIN: 12
# UX-GRP on a real phone: (1) dragging about forty picked things, against a plain scrub of the same project; (2) how long the
# film's picture is black the first time it changes: once moved with a title while picking, once with an ordinary Flip.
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

    # --- 1. forty things
    $id = "TEST-looks-uxforty-$RunTag"
    $n = Open-Seeded $id 40
    $tl = Find-Node $n 'editor_timeline_view'
    $d = (Get-Density) / 160.0
    $ruler = [int]($tl.T + 31 * $d); $x0 = [int]($tl.R - 80 * $d)
    $null = Save-Shot 'forty_open'
    & $Phone adb shell dumpsys gfxinfo $Pkg reset | Out-Null
    & $Phone shell-write "input swipe $x0 $ruler $([int]($x0 - 150 * $d)) $ruler 4000" | Out-Null
    $scrub = Read-Frames 'a plain scrub'
    Start-Sleep 2
    $sel = Find-Node $n 'btn_select_mode'
    Tap-At $sel.X $sel.Y; Start-Sleep 2
    # from the bottom left up to the right edge, where the timeline scrolls on by itself
    & $Phone shell-write "input swipe $([int]($tl.L + 45 * $d)) $([int]($tl.B - 6 * $d)) $([int]($tl.R - 4 * $d)) $([int]($tl.T + 56 * $d)) 5000" | Out-Null
    Start-Sleep 2
    $null = Save-Shot 'forty_boxed'
    $m = Get-Screen
    $said = Find-Words $m '^\d+ picked$'
    $count = if ($said -and $said.Text -match '(\d+)') { [int]$Matches[1] } else { 0 }
    Add-Verdict 'a box takes most of them' ($count -ge 25) "$count picked of 45"
    # the film lies 73 % of the way down the timeline in this project; the middle of the screen is always on it
    $png = Save-Shot 'forty_before_drag'
    $fy = [int](& $script:PyExe -c "import sys;from PIL import Image;im=Image.open(sys.argv[1]).convert('RGB');x,t,b=map(int,sys.argv[2:5]);s=lambda p:max(p)-min(p)>60;ys=[y for y in range(t,b) if s(im.getpixel((x,y)))];best=(0,0);a=None;p=None
for y in ys+[10**9]:
    if p is None or y!=p+1:
        if a is not None and p-a>best[1]-best[0]: best=(a,p)
        a=y
    p=y
print((best[0]+best[1])//2)" $png ([int](($tl.L + $tl.R) / 2 + 12 * $d)) $ruler $tl.B)
    Add-Detail "film row at y=$fy"
    $fx = [int](($tl.L + $tl.R) / 2 + 12 * $d)
    & $Phone adb shell dumpsys gfxinfo $Pkg reset | Out-Null
    $job = Start-Gesture "input swipe $fx $fy $([int]($fx + 100 * $d)) $fy 4000"
    Start-Sleep -Milliseconds 2200
    $null = Save-Shot 'forty_dragging'
    Finish-Gesture $job 20 'forty'
    $drag = Read-Frames 'dragging the picked set (one screenshot taken meanwhile)'
    Start-Sleep 2
    $null = Save-Shot 'forty_moved'
    Add-Verdict 'the drag keeps up with a plain scrub' ($drag -gt 0 -and $scrub -gt 0 -and $drag -le [math]::Max(33, $scrub * 1.5)) "middle frame $drag ms, scrub $scrub ms"
    Test-NoCrash 'forty-no-crash'

    # --- 2. the black moment, each time in a freshly started app
    $id = "TEST-looks-uxflip-$RunTag"
    $n = Open-Seeded $id 0
    $pic = Find-Node $n 'player_container'
    $box = [pscustomobject]@{ L = $pic.L; T = $pic.T; R = $pic.R; B = $pic.B; ScreenW = $script:ScreenW }
    $flip = Find-Words $n '^Flip$'
    $tool = $n | Where-Object { $_.Text -eq 'flip' } | Select-Object -First 1
    $at = if ($flip -and $flip.R -gt $flip.L) { $flip } else { $tool }
    # Flip opens a small menu first; the tap that is filmed is the one that turns the picture over
    $way = $null
    if ($at) { Tap-At $at.X $at.Y; Start-Sleep 2; $way = Find-Words (Get-Screen) '^Flip Horizontal$' }
    if ($way) { Measure-Black 'flip' "input tap $($way.X) $($way.Y)" $box } else { Add-Result 'INFO black, flip: no Flip Horizontal found' }
    $null = Save-Shot 'flip_after'

    foreach ($kind in @('move', 'movefilm')) {
        $id = "TEST-looks-ux$kind-$RunTag"
        $n = Open-Seeded $id $(if ($kind -eq 'movefilm') { -1 } else { 0 })
        $sel = Find-Node $n 'btn_select_mode'
        Tap-At $sel.X $sel.Y; Start-Sleep 2
        $cx = [int](($box.L + $box.R) / 2); $hy = [int]($box.T + ($box.B - $box.T) * 0.3); $ly = [int]($box.T + ($box.B - $box.T) * 0.85)
        Tap-At $cx $hy; Start-Sleep 1; Tap-At $cx $ly; Start-Sleep 1
        $null = Save-Shot "${kind}_two_picked"
        Measure-Black $kind "input swipe $cx $hy $($cx + 80) $($hy + 60) 3000" $box
        $null = Save-Shot "${kind}_after"
    }
    Test-NoCrash 'black-no-crash'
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
