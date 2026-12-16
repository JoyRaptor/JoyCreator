param([string]$Out)
# DEVICE: note9
# STALL-MIN: 12
# STU-8ab on the Note 9: a clip that holds its last frame (still loop) holds it in the clip's own shade in the export.
# The emulator measured the hold 17 levels darker on joy-creator (StillHoldShadeTest, run 49817275797) and 0 with the fix
# (run 49818812155); this checks the phone's own export, whose frame grabber and GPU are not the emulator's.
# Film: three flat grey bands (luma 56, 107, 165), still. Project: one 2 s clip holding its last frame for 4 s, no sound.
# Exported through the debug door (ExportDebugActivity), pulled, and the bands measured at 1.5 s (the clip) and 4.0 s (the
# hold). Touches only TEST files; nothing uninstalled or cleared; no setting changed. Uses the queue's looks-lib.ps1.

. 'C:\Temp\phone-queue\lib\looks-lib.ps1'
$Apk = 'C:\Temp\phone-queue\apk\PLACEHOLDER\app-default-arm64-v8a-debug.apk'
$IdA = "TEST-looks-stu8abshade-$RunTag"   # the shape looks-lib's guard accepts
$Media = @('TEST_stu8ab_bands.mp4')

function Remove-TestFilesA {
    & $Phone key KEYCODE_HOME | Out-Null
    & $Phone shell-write am force-stop $Pkg | Out-Null
    Start-Sleep 2
    Assert-TestId $IdA
    $inside = @($Media | ForEach-Object { "$ProjDir/$IdA/$_" }) -join ' '
    & $Phone shell-write "run-as $Pkg rm -f $inside" | Out-Null
    & $Phone shell-write rm -f "$DevTmp/TEST_looks_$IdA.json" | Out-Null
    foreach ($m in $Media) { & $Phone shell-write rm -f "$DevTmp/$m" | Out-Null }
    Add-Result "INFO cleanup: the TEST media were removed from $IdA and /data/local/tmp (the project folder stays: the delete guard refuses folders)"
    if (Test-Path -LiteralPath $Work) { Remove-Item -LiteralPath $Work -Recurse -Force -ErrorAction SilentlyContinue }
}

function Write-ProjectA([string]$Id, [string]$Path) {
    $c = [ordered]@{ id = 'ab-bands-0000-4000-8000-000000000001'; name = 'Bands'; sourceUri = 'project://TEST_stu8ab_bands.mp4'
        inPointMs = 0; outPointMs = 2000; sourceDurationMs = 10000; speedMultiplier = 1.0; audioMuted = $true; volumeLevel = 1.0
        rotationDegrees = 0; flipHorizontal = $false; flipVertical = $false; cropPreset = 'none'; cropLeft = 0.0; cropTop = 0.0
        cropRight = 1.0; cropBottom = 1.0; loopMode = 3; loopAfterMs = 4000; loopBeforeMs = 0 }
    $p = [ordered]@{
        schemaVersion = 7; id = $Id; name = $Id; createdAt = 1795889329454; lastModified = 1795889706543
        timeline = [ordered]@{ clips = @($c); overlayClips = @(); rippleMode = 'ripple'; textOverlays = @(); audioClips = @() }
        canvasPreset = 'original'
        exportSettings = [ordered]@{ resolution = 'ORIGINAL'; quality = 'HIGH'; format = 'MP4'; cleanAudio = $false }
    }
    [IO.File]::WriteAllText($Path, ($p | ConvertTo-Json -Depth 8 -Compress))
}

$ffmpegCmd = Get-Command ffmpeg -ErrorAction SilentlyContinue
if (-not $ffmpegCmd) { Add-Result 'FAIL setup: ffmpeg missing'; exit 0 }
$pyCmd = Get-Command python -ErrorAction SilentlyContinue
if (-not $pyCmd) { Add-Result 'FAIL setup: python missing'; exit 0 }
$script:PyExe = $pyCmd.Source
if (-not (Test-Path -LiteralPath $Apk)) { Add-Result "FAIL setup: APK missing ($Apk)"; exit 0 }
& $Phone holds *> (Join-Path $Out 'holds.txt')
if ($LASTEXITCODE -ne 0) { Add-Result 'FAIL setup: the queue does not hold the phone (holds.txt)'; exit 0 }

try {
    Write-Temp 'start'
    Assert-NoPrompt
    & $Phone key KEYCODE_HOME | Out-Null
    Start-Sleep 2
    & $Phone install $Apk *> (Join-Path $Out 'install.txt')
    $inst = Get-Content -LiteralPath (Join-Path $Out 'install.txt') -Raw
    if ($inst -notmatch 'Success|install skipped') { Add-Result 'FAIL setup: install did not report Success (install.txt)'; throw 'STOP' }
    Add-Result "PASS install: $(Split-Path $Apk -Parent | Split-Path -Leaf)"

    New-Item -ItemType Directory -Force $Work | Out-Null
    # Three flat bands, written straight as luma (chroma neutral), 720x1280, 10 s, still.
    $bands = Join-Path $Work 'TEST_stu8ab_bands.mp4'
    & ffmpeg -loglevel error -y -f lavfi -i 'nullsrc=s=720x1280:r=30:d=10' -vf "format=yuv420p,geq=lum='if(lt(Y,426),56,if(lt(Y,853),107,165))':cb=128:cr=128" -c:v libx264 -preset veryfast -crf 4 -g 30 $bands | Out-Null
    if (-not (Test-Path -LiteralPath $bands) -or (Get-Item -LiteralPath $bands).Length -lt 1000) { Add-Result 'FAIL setup: ffmpeg could not make the film'; throw 'STOP' }
    Write-ProjectA $IdA (Join-Path $Work 'a.json')
    foreach ($m in $Media) { & $Phone adb push (Join-Path $Work $m) "$DevTmp/$m" | Out-Null }
    $script:Pushed = $true
    & $Phone @(@('shell-write', 'chmod', '644') + @($Media | ForEach-Object { "$DevTmp/$_" })) | Out-Null
    if (-not (Seed-Project $IdA (Join-Path $Work 'a.json') $Media)) { Add-Result 'FAIL setup: the TEST project did not land'; throw 'STOP' }

    & $Phone adb logcat -c | Out-Null
    & $Phone shell-write "am start -n $Pkg/com.fadcam.ui.faditor.export.ExportDebugActivity -e project_id $IdA --ez keep_awake true" *> (Join-Path $Out 'export-start.txt')
    $end = $null; $sw = [Diagnostics.Stopwatch]::StartNew()
    while ($sw.Elapsed.TotalSeconds -lt 240 -and -not $end) {
        Start-Sleep 4
        $end = (& $Phone adb logcat -d -s ExportService:* | Out-String) -split "`n" | Where-Object { $_ -match 'Export completed|Export failed|Export cancelled' } | Select-Object -First 1
    }
    $log = (& $Phone adb logcat -d | Out-String)
    $log | Out-File -LiteralPath (Join-Path $Out 'logcat.txt') -Encoding utf8
    $vname = $null
    foreach ($l in ($log -split "`n")) { if ($l -match 'Exported into the Joy Creator folder: (.+\.mp4)\s*$') { $vname = ($Matches[1].Trim() -split '/')[-1] } }
    Add-Detail "export end: $end ; file: $vname"
    $still = ($log -split "`n") | Where-Object { $_ -match 'STILL loop extension' } | Select-Object -First 3
    if ($still) { Add-Detail "still: $($still -join ' | ')" }
    if (-not $vname) { Add-Result 'FAIL ab-export: no exported file name in the log'; throw 'STOP' }
    $remote = @((& $Phone adb shell "find /sdcard/ -name '$vname' -type f 2>/dev/null" | Out-String) -split "`r?`n" | Where-Object { $_ -match '^/sdcard' }) | Select-Object -First 1
    if (-not $remote) { Add-Result "FAIL ab-export: $vname not found on the phone"; throw 'STOP' }
    $mp4 = Join-Path $Out 'shade.mp4'
    & $Phone adb pull $remote.Trim() $mp4 | Out-Null
    # The film's own luma and each band's luma in the export, at 1.5 s and 4.0 s (rows inside each band, away from edges).
    $py = @'
import subprocess, sys
mp4, t = sys.argv[1], sys.argv[2]
w, h = 720, 1280
raw = subprocess.run(["ffmpeg", "-loglevel", "error", "-ss", t, "-i", mp4, "-frames:v", "1", "-vf", "scale=720:1280,format=gray", "-f", "rawvideo", "-"], capture_output=True).stdout
if len(raw) < w * h: print("-1 -1 -1"); sys.exit()
def band(y0, y1):
    s = n = 0
    for y in range(y0, y1, 7):
        row = raw[y * w + 100: y * w + 620]
        s += sum(row); n += len(row)
    return round(s / n, 1)
print(band(120, 300), band(560, 720), band(990, 1160))
'@
    $pyFile = Join-Path $Work 'bands.py'
    [IO.File]::WriteAllText($pyFile, $py)
    $A = ((& $script:PyExe -I $pyFile $mp4 '1.5' | Out-String).Trim() -split '\s+') | ForEach-Object { [double]$_ }
    $B = ((& $script:PyExe -I $pyFile $mp4 '4.0' | Out-String).Trim() -split '\s+') | ForEach-Object { [double]$_ }
    foreach ($t in @('1.5', '4.0')) { & ffmpeg -loglevel error -y -ss $t -i $mp4 -frames:v 1 (Join-Path $Out "f_$t.png") | Out-Null }
    Add-Detail "bands (film luma 56 / 107 / 165) in the export: clip at 1.5 s $($A -join ' / '); hold at 4.0 s $($B -join ' / ')"
    $worst = 0.0
    for ($i = 0; $i -lt 3; $i++) { $worst = [math]::Max($worst, [math]::Abs($A[$i] - $B[$i])) }
    $read = ($A[0] -ge 0 -and $B[0] -ge 0)
    Add-Verdict 'ab-bands-readable' $read "the three bands can be read in the exported clip and hold ($($A -join '/'), $($B -join '/'))"
    Add-Verdict 'ab-hold-own-shade' ($read -and $worst -le 4) "the held frame is the clip's own shade, to 4 levels: worst band $([math]::Round($worst, 1)) levels apart (clip $($A -join '/'), hold $($B -join '/'); the emulator measured 17 darker before the fix)"
    Test-NoCrash 'ab-no-crash'
}
catch { if ("$_" -ne 'STOP') { Add-Result "FAIL the script stopped: $_" } }
finally {
    try { if ($script:Pushed) { Remove-TestFilesA } } catch { Add-Result "INFO cleanup did not finish: $_" }
    try { Write-Temp 'end' } catch { }
    try { & $Phone key KEYCODE_HOME | Out-Null } catch { }
}
exit 0
