param([string]$Out)
# STU-5e (queued 2026-12-10): does a Studio export get slower with more text and picture layers? The one-pass GPU stage
# is worth building only if it does (tasks/jobs/STU-5_studio_structure_and_primitives.md, "Export speed").
# One TEST clip (1080p, 60 s, made on the PC with ffmpeg) exported three times with 0, 3 and 6 layers (titles and
# pictures over the whole clip), through the debug-only ExportDebugActivity (the editor's own export path: a project
# snapshot handed to ExportService). Seconds come from ExportService's own "Export started" / "Export completed" log
# lines; ratio = film seconds per export second. Battery temperature before and after each export.
# Flow proven on the cloud emulator (tools/cloud/emulator/scripts/stu5e_export_timing.sh).
# Touches only what it makes: projects TEST-stu5e-0/3/6, media TEST_stu5e_*, /data/local/tmp/stu_*, and the three exported
# videos (found by the names the export logs: "TEST stu5e export N layers.mp4" in the Joy Creator folder, or
# JoyCreator_<time>.mp4 in the app's own exports folder); all removed at the end. Nothing is uninstalled, no setting is changed.
$ErrorActionPreference = "Continue"
$wt     = "C:\Temp\jc-stu5e"
$phone  = "C:\Temp\jc-stu5e\tools\phone.ps1"
$apk    = "C:\Temp\phone-queue\apk\stu5e-3d71ac912.apk"
$assets = "C:\Temp\phone-queue\assets-stu5e"
$adb    = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
$pkg    = "com.fadcam.beta"
$clipSecs = 60
New-Item -ItemType Directory -Force $Out | Out-Null
$result = Join-Path $Out "result.txt"
Set-Content -Path $result -Value @() -Encoding utf8
function Add-Result([string]$s) { Add-Content -Path $result -Value $s -Encoding utf8; Write-Host $s }
function Take-Shot([string]$name) { & $phone shot (Join-Path $Out "$name.png") *> $null }
function Read-Temp { ((& $adb -s $ser shell "dumpsys battery | grep temperature") -join " ").Trim() }

& $phone holds *> (Join-Path $Out "holds.txt")
if ($LASTEXITCODE -ne 0) { Add-Result "FAIL setup: the queue does not hold the phone (holds.txt)"; exit 0 }
$ser = "$(& $phone serial | Select-Object -Last 1)".Trim()
if (-not $ser -or $ser -match "not-attached") { Add-Result "FAIL setup: device not attached"; exit 0 }
foreach ($f in @($apk, "$assets\stu_clip_1080p_60s.mp4", "$assets\stu_pic.png")) {
    if (-not (Test-Path $f)) { Add-Result "FAIL setup: missing $f"; exit 0 }
}
$focus = (& $adb -s $ser shell "dumpsys window | grep mCurrentFocus") -join " "
Set-Content (Join-Path $Out "focus-before.txt") $focus
if ($focus -match "com\.google|gms|permissioncontroller|systemui") {
    Add-Result "FAIL setup: a system or account window has focus; nothing touched"; exit 0
}
& $phone key 3 | Out-Null
Start-Sleep -Seconds 2
& $phone install $apk *> (Join-Path $Out "install-app.txt")
if (-not ((Get-Content (Join-Path $Out "install-app.txt") -Raw) -match "Success")) { Add-Result "FAIL setup: install did not report Success"; exit 0 }
Add-Result "PASS install 3d71ac912"
(& $phone size) | Set-Content (Join-Path $Out "screen-size.txt")

# ── Seed the three TEST projects ─────────────────────────────────────────────────────────────
& $phone adb push "$assets\stu_clip_1080p_60s.mp4" /data/local/tmp/stu_clip.mp4 *> (Join-Path $Out "push.txt")
& $phone adb push "$assets\stu_pic.png" /data/local/tmp/stu_pic.png *>> (Join-Path $Out "push.txt")
& $phone shell-write "chmod 644 /data/local/tmp/stu_clip.mp4 /data/local/tmp/stu_pic.png" | Out-Null

function New-TestProject([string]$id, [string]$name, [int]$layers, [string]$fx) {
    $dur = $clipSecs * 1000
    $clip = [ordered]@{ id = "$id-clip"; sourceUri = "project://TEST_stu5e_clip.mp4"; imageClip = $false; inPointMs = 0; outPointMs = $dur
        sourceDurationMs = $dur; speedMultiplier = 1.0; audioMuted = $false; volumeLevel = 1.0; rotationDegrees = 0
        flipHorizontal = $false; flipVertical = $false; cropPreset = "none"; cropLeft = 0.0; cropTop = 0.0
        cropRight = 1.0; cropBottom = 1.0; captionsEnabled = $false; captionStyleId = "pop"
        captionCenterX = 0.5; captionCenterY = 0.82; captionSizeFraction = 0.06; loopMode = 0
        loopBeforeMs = 0; loopAfterMs = 0 }
    if ($fx -ne "none") { $clip.fx = [ordered]@{ cards = @([ordered]@{ id = $fx; slot = 0 }); nextSlot = 1 } }
    $overlays = @()
    for ($i = 0; $i -lt $layers; $i++) {
        $cy = 0.12 + 0.76 * $i / [Math]::Max(1, $layers - 1)
        $cx = if ($i % 2 -eq 0) { 0.3 } else { 0.7 }
        if ($i % 2 -eq 0) {
            $overlays += [ordered]@{ id = "$id-title-$i"; text = "TEST LAYER $($i + 1)"; colorInt = -1; centerX = $cx
                centerY = $cy; sizeFraction = 0.07; startMs = 0; endMs = $dur; layerId = $null }
        } else {
            $overlays += [ordered]@{ id = "$id-pic-$i"; text = "pic"; colorInt = -1; centerX = $cx; centerY = $cy
                sizeFraction = 0.25; imageUri = "project://TEST_stu5e_pic.png"; imageAspect = 1.0; startMs = 0; endMs = $dur }
        }
    }
    $p = [ordered]@{ schemaVersion = 7; id = $id; name = $name; createdAt = 1796689329454; lastModified = 1796689706543
        timeline = [ordered]@{ clips = @($clip); rippleMode = "ripple"; textOverlays = $overlays }
        canvasPreset = "original"
        exportSettings = [ordered]@{ resolution = "ORIGINAL"; quality = "HIGH"; format = "MP4"; cleanAudio = $false } }
    $json = $p | ConvertTo-Json -Depth 12
    $local = Join-Path $Out "$id.json"
    [IO.File]::WriteAllText($local, $json, (New-Object System.Text.UTF8Encoding($false)))
    & $phone adb push $local "/data/local/tmp/$id.json" *>> (Join-Path $Out "push.txt")
    $d = "files/faditor/projects/$id"
    & $phone shell-write "run-as $pkg mkdir -p $d && run-as $pkg cp /data/local/tmp/$id.json $d/project.json && run-as $pkg cp /data/local/tmp/stu_clip.mp4 $d/TEST_stu5e_clip.mp4 && run-as $pkg cp /data/local/tmp/stu_pic.png $d/TEST_stu5e_pic.png" *>> (Join-Path $Out "seed.txt")
    $ls = (& $adb -s $ser shell "run-as $pkg ls $d") -join " "
    return ($ls -match "project.json" -and $ls -match "TEST_stu5e_clip.mp4")
}

$ids = @()
$exportNames = @()
foreach ($n in 0, 3, 6) {
    $id = "TEST-stu5e-$n"
    if (New-TestProject $id "TEST stu5e export $n layers" $n "none") { $ids += $n }
    else { Add-Result "FAIL seed $id : the project files did not land (seed.txt)" }
}

$traceDir = "/sdcard/Android/data/$pkg/files/faditor_export_errors"
$tracesBefore = @(& $adb -s $ser shell "ls $traceDir 2>/dev/null")

# ── Three timed exports ─────────────────────────────────────────────────────────────────────
foreach ($n in $ids) {
    $name = "export-${n}layers"
    & $phone adb logcat -c | Out-Null
    $tBefore = Read-Temp
    $sw = [Diagnostics.Stopwatch]::StartNew()
    & $phone shell-write "am start -n $pkg/com.fadcam.ui.faditor.export.ExportDebugActivity -e project_id TEST-stu5e-$n --ez keep_awake true" *> (Join-Path $Out "$name-start.txt")
    # The debug activity stays on top until about 15 s after an export; a new start must not land on the old one
    for ($w = 0; $w -lt 30; $w++) {
        $top = (& $adb -s $ser shell "dumpsys activity activities | grep -c ExportDebugActivity") -join ""
        if ("$top".Trim() -eq "0") { break }
        Start-Sleep -Seconds 2
    }
    if ($w -ge 30) { Add-Content (Join-Path $Out "$name-start.txt") "debug activity still up after 60 s" }
    $end = $null; $shot = $false
    while ($sw.Elapsed.TotalSeconds -lt 600) {
        Start-Sleep -Seconds 4
        if (-not $shot -and $sw.Elapsed.TotalSeconds -gt 10) { Take-Shot "$name-running"; $shot = $true }
        $log = & $adb -s $ser logcat -d -v epoch -s ExportService:*
        $end = $log | Where-Object { $_ -match "Export completed|Export failed|Export cancelled" } | Select-Object -First 1
        if ($end) { break }
    }
    $wall = [Math]::Round($sw.Elapsed.TotalSeconds, 1)
    $tAfter = Read-Temp
    Add-Content (Join-Path $Out "temperatures.txt") "$name before: $tBefore | after: $tAfter (tenths of a degree C)"
    $log = & $adb -s $ser logcat -d -v epoch
    $log | Set-Content (Join-Path $Out "$name-logcat.txt")
    $log | Where-Object { $_ -match "ExportService|ExportManager|ExportDebug" } | Select-Object -Last 200 | Set-Content (Join-Path $Out "$name-export-lines.txt")
    if (-not $end) { Add-Result "FAIL $name : no end of export within 10 min (wall $wall s)"; continue }
    if ($end -match "failed|cancelled") { Add-Result "FAIL $name : $end"; continue }
    $s = $log | Where-Object { $_ -match "ExportService.*Export started" } | Select-Object -First 1
    $sec = $null
    if ($s -match '^\s*(\d+\.\d+)') { $t0 = [double]$Matches[1]; if ($end -match '^\s*(\d+\.\d+)') { $sec = [double]$Matches[1] - $t0 } }
    if ($null -eq $sec -or $sec -le 0) { Add-Result "FAIL $name : no start line in the log (wall $wall s)"; continue }
    $ratio = $clipSecs / $sec
    Add-Result ("PASS {0} {1:0.0}s {2:0.00}x (film {3} s per {1:0.0} s of export; wall {4} s incl. start-up; battery {5} -> {6})" -f $name, $sec, $ratio, $clipSecs, $wall, ($tBefore -replace '\D', ''), ($tAfter -replace '\D', ''))
    # The file this export wrote, by the name its own log gives (the app names it, not the project file)
    foreach ($l in $log) {
        $nm = $null
        if ($l -match 'TRACE_COMMIT (.+) \(\d+ bytes\)') { $nm = $Matches[1] }
        elseif ($l -match 'Exported into the Joy Creator folder: (.+)$') { $nm = ($Matches[1].Trim() -split '/')[-1] }
        if ($nm -and $nm -match '^(TEST|JoyCreator_\d{8}_\d{6})') { $exportNames += $nm.Trim() }
    }
    Start-Sleep -Seconds 20   # let the encoder and the chip settle between exports
}

# The export traces (per-part timing) this run made
$tracesAfter = @(& $adb -s $ser shell "ls $traceDir 2>/dev/null")
$newTraces = $tracesAfter | Where-Object { $_ -and ($tracesBefore -notcontains $_) }
$tdir = Join-Path $Out "traces"; New-Item -ItemType Directory -Force $tdir | Out-Null
foreach ($t in $newTraces) { & $phone adb pull "$traceDir/$($t.Trim())" $tdir *> $null }
Add-Result "LOOK export traces (per-part timing): traces\ ($(@($newTraces).Count) files)"
Take-Shot "after-exports"

# ── Clean up only what this run made ───────────────────────────────────────────────────────
& $phone key 3 | Out-Null
Start-Sleep -Seconds 2
$cleanup = Join-Path $Out "cleanup.txt"
foreach ($n in 0, 3, 6) {
    & $phone shell-write "run-as $pkg rm -rf files/faditor/projects/TEST-stu5e-$n files/hero/exports/TEST-stu5e-$n.txt" *>> $cleanup
    & $phone shell-write "rm -f /data/local/tmp/TEST-stu5e-$n.json" *>> $cleanup
}
& $phone shell-write "rm -f /data/local/tmp/stu_clip.mp4 /data/local/tmp/stu_pic.png" *>> $cleanup
function Find-Ours {
    $all = @()
    foreach ($nm in (@("TEST_stu5e_*") + ($exportNames | Sort-Object -Unique))) {
        $all += @(& $adb -s $ser shell "find /storage/ -name '$nm' -type f 2>/dev/null") | Where-Object { $_ -match '^/storage/' }
    }
    $all | ForEach-Object { $_.Trim() } | Sort-Object -Unique
}
Set-Content (Join-Path $Out "export-names.txt") ($exportNames | Sort-Object -Unique)
$found = @(Find-Ours)
foreach ($f in $found) {
    $f = $f.Trim()
    Add-Content $cleanup "removing export $f"
    & $phone shell-write "rm -f '$f'" *>> $cleanup
}
$left = (& $adb -s $ser shell "run-as $pkg ls files/faditor/projects") -join " "
$leftFiles = @(Find-Ours)
if ($left -match "TEST-stu5e" -or $leftFiles.Count -gt 0) { Add-Result "FAIL cleanup: something of this run is still on the phone (cleanup.txt)" }
else { Add-Result "PASS cleanup: 3 TEST projects and $($found.Count) exported files removed" }
& $phone key 3 | Out-Null
exit 0
