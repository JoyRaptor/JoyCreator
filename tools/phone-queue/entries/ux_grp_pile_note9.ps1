param([string]$Out)
# DEVICE: note9
# STALL-MIN: 10
# UX-GRP on a real phone: how long the pile's list stays up after a title is chosen from it (the emulator stops drawing there).
# Touches only TEST projects; nothing uninstalled or cleared; no setting changed. Uses the queue's looks-lib.ps1.

. 'C:\Temp\phone-queue\lib\looks-lib.ps1'
$Apk = '@@APK@@'
$pyCmd = Get-Command python -ErrorAction SilentlyContinue
if (-not $pyCmd -or -not (Get-Command ffmpeg -ErrorAction SilentlyContinue)) { Add-Result 'FAIL setup: python or ffmpeg missing'; exit 0 }
$script:PyExe = $pyCmd.Source
if (-not (Test-Path -LiteralPath $Apk)) { Add-Result "FAIL setup: APK missing ($Apk)"; exit 0 }
& $Phone holds *> (Join-Path $Out 'holds.txt')
if ($LASTEXITCODE -ne 0) { Add-Result 'FAIL setup: the queue does not hold the phone (holds.txt)'; exit 0 }
$Media = @('TEST_ux_A.png', 'TEST_ux_B.png', 'TEST_ux_C.png', 'TEST_ux_D.png')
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
def title(i, text, cx, cy, start, end, lane, size):
    return dict(id="TEST-" + i, text=text, colorInt=-1, centerX=cx, centerY=cy, sizeFraction=size, startMs=start, endMs=end, layerId=lane)
t = [title("t1", "ONE", 0.5, 0.3, 0, 3000, "L1", 0.09), title("u1", "UNDER", 0.5, 0.3, 0, 3000, "L2", 0.09)]
for i in range(extra):
    t.append(title("x%d" % i, "n%d" % i, 0.1 + 0.2 * (i % 5), 0.05 + 0.1 * (i % 9), 300 * i, 300 * i + 280, "X%d" % (i % 6), 0.04))
json.dump(dict(schemaVersion=7, id=pid, name=pid, createdAt=1795889329454, lastModified=1795889706543,
    timeline=dict(clips=clips, overlayClips=[], rippleMode="ripple", textOverlays=t, audioClips=[]), canvasPreset="original",
    exportSettings=dict(resolution="ORIGINAL", quality="HIGH", format="MP4", cleanAudio=False)), open(out, "w"))
'@)
    [IO.File]::WriteAllText((Join-Path $Work 'gone.py'), @'
import subprocess, sys
f, x, y, sw = sys.argv[1], int(sys.argv[2]), int(sys.argv[3]), int(sys.argv[4])
w = int(subprocess.run(["ffprobe", "-v", "error", "-select_streams", "v", "-show_entries", "stream=width", "-of", "csv=p=0", f],
                       capture_output=True, text=True).stdout.strip().strip(",") or 0)
k = w / sw if w else 1
raw = subprocess.run(["ffmpeg", "-loglevel", "error", "-i", f, "-vf", "fps=60,crop=8:8:%d:%d,scale=1:1,format=rgb24" % (x * k, y * k),
                      "-f", "rawvideo", "-"], capture_output=True).stdout
px = [tuple(raw[i:i + 3]) for i in range(0, len(raw) - 2, 3)]
far = lambda p, q, n: max(abs(a - b) for a, b in zip(p, q)) > n
if not px: print("nothing filmed")
else:
    lit = next((i for i, p in enumerate(px) if far(p, px[0], 3)), None)
    gone = next((i for i, p in enumerate(px) if far(p, px[0], 60)), None)
    print("GONE %d ms after the row lit up (lit at %d ms, %d ms filmed)" % ((gone - lit) * 1000 // 60, lit * 1000 // 60, len(px) * 1000 // 60)
          if gone is not None else "STILL UP; %d ms filmed" % (len(px) * 1000 // 60))
'@)
    $c = @{ A = '0xC82828'; B = '0x28963C'; C = '0x2846C8'; D = '0xD2AA1E' }
    foreach ($k in $c.Keys) {
        $png = Join-Path $Work "TEST_ux_$k.png"
        & ffmpeg -loglevel error -y -f lavfi -i "color=c=$($c[$k]):s=360x640" -frames:v 1 $png | Out-Null
        & $Phone adb push $png "$DevTmp/TEST_ux_$k.png" | Out-Null
    }
    & $Phone shell-write "chmod 644 $DevTmp/TEST_ux_A.png $DevTmp/TEST_ux_B.png $DevTmp/TEST_ux_C.png $DevTmp/TEST_ux_D.png" | Out-Null

    foreach ($round in 1, 2) {
        $id = "TEST-looks-uxpile$round-$RunTag"
        $n = Open-Seeded $id 0
        $d = (Get-Density) / 160.0
        $pic = Find-Node $n 'player_container'
        $cx = [int](($pic.L + $pic.R) / 2); $ty = [int]($pic.T + ($pic.B - $pic.T) * 0.3)
        # the tap chooses the front title; the chip stands 28 dp right of the finger, for four seconds
        & $Phone shell-write "input tap $cx $ty; sleep 1; input tap $([int]($cx + 58 * $d)) $ty" | Out-Null
        Start-Sleep 5
        $null = Save-Shot "pile_open_$round"
        # the title on the picture says UNDER too: the list's row starts right of the finger, and is the widest there
        $screen = Get-Screen    # kept first: it comes back as one list, which a pipe would pass on whole
        $row = $screen | Where-Object { ($_.Text -eq 'UNDER' -or $_.Desc -eq 'UNDER') -and $_.L -gt $cx } | Sort-Object { $_.L - $_.R } | Select-Object -First 1
        if (-not $row) { Add-Result "FAIL the pile's list did not open (pile_open_$round)"; continue }
        # a place in that row with no words, over the film's red (its right end lies past the film, dark either way: run 1349)
        $px = [int]($cx + 0.24 * $script:ScreenW); $py = [int]$row.Y
        & $Phone shell-write "screenrecord --time-limit 8 $Film & sleep 2; input tap $($row.X) $($row.Y); wait" | Out-Null
        $mp4 = Join-Path $Out "pile_$round.mp4"
        & $Phone adb pull $Film $mp4 | Out-Null
        $r = (& $script:PyExe -I (Join-Path $Work 'gone.py') $mp4 $px $py $script:ScreenW | Out-String).Trim()
        $ms = if ($r -match 'GONE (\d+) ms') { [int]$Matches[1] } else { 99999 }
        Add-Verdict "the list goes when a title is chosen, round $round" ($ms -le 300) $r
        $null = Save-Shot "pile_chosen_$round"
    }
    Test-NoCrash 'pile-no-crash'
}
catch { if ("$_" -ne 'STOP') { Add-Result "FAIL the script stopped: $_" } }
finally {
    try {
        & $Phone key KEYCODE_HOME | Out-Null
        & $Phone shell-write am force-stop $Pkg | Out-Null
        & $Phone shell-write rm -f $Film | Out-Null
        foreach ($k in @('A', 'B', 'C', 'D')) { & $Phone shell-write rm -f "$DevTmp/TEST_ux_$k.png" | Out-Null }
        if (Test-Path -LiteralPath $Work) { Remove-Item -LiteralPath $Work -Recurse -Force -ErrorAction SilentlyContinue }
    } catch { Add-Result "INFO cleanup did not finish: $_" }
    try { Write-Temp 'end' } catch { }
}
exit 0
