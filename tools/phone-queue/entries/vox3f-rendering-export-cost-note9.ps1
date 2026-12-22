param([string]$Out)
# DEVICE: note9
# VOX-3f (queued 2026-12-22): does the Rendering animation slow an export down? The owner's limit is about 2 percent.
# One TEST film (the 1080p 60 s test clip, no layers) is exported six times through the debug-only ExportDebugActivity
# (the editor's own export path), three times with the plain dim screen and three times with the Rendering animation
# moving in front of it (extra "film": RenderingFilmView at 200 dp, 20 frames a second, forced to move because this
# phone's animations are switched off). Order plain, film, film, plain, plain, film, so the phone warming up does
# not favour either. Seconds come from ExportService's own "Export started" and "Export completed" log lines.
# Method and helpers as tools/cloud/phone-queue/stu6a_fx_timing.ps1.
# Touches only what it makes: projects TEST-vox3f-*, media TEST_vox3f_*, /data/local/tmp/vox3f_*; all removed at the
# end (and any copy the app made of them in the Joy Creator folder, found by those names). No setting is changed,
# nothing is uninstalled or cleared, no monkey, no rotation.
$ErrorActionPreference = "Continue"
[System.Threading.Thread]::CurrentThread.CurrentCulture = [System.Globalization.CultureInfo]::InvariantCulture
$phone  = "C:\+Projects\JoyCreator\.claude\worktrees\agent-a1a539fb6782b13bd\tools\phone.ps1"
$apk    = "C:\Temp\phone-queue\apk\PLACEHOLDER\app-default-arm64-v8a-debug.apk"
$assets = "C:\Temp\phone-queue\assets-stu5e"
$adb    = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
$pkg    = "com.fadcam.beta"
$clipSecs = 60
$runs = @("plain", "film", "film", "plain", "plain", "film")
New-Item -ItemType Directory -Force $Out | Out-Null
$result = Join-Path $Out "result.txt"
Set-Content -Path $result -Value @() -Encoding utf8
function Add-Result([string]$s) { Add-Content -Path $result -Value $s -Encoding utf8; Write-Host $s }
function Take-Shot([string]$name) { & $phone shot (Join-Path $Out "$name.png") *> $null }
function Read-Temp { ((& $adb -s $ser shell "dumpsys battery | grep temperature") -join " ").Trim() -replace '\D', '' }

& $phone holds *> (Join-Path $Out "holds.txt")
if ($LASTEXITCODE -ne 0) { Add-Result "FAIL setup: the queue does not hold the phone (holds.txt)"; exit 0 }
$ser = "$(& $phone serial | Select-Object -Last 1)".Trim()
if (-not $ser -or $ser -match "not-attached") { Add-Result "FAIL setup: device not attached"; exit 0 }
foreach ($f in @($apk, "$assets\stu_clip_1080p_60s.mp4")) {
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
if (-not ((Get-Content (Join-Path $Out "install-app.txt") -Raw) -match "Success")) { Add-Result "FAIL setup: install did not report Success (install-app.txt)"; exit 0 }
Add-Result "PASS install"

& $phone adb push "$assets\stu_clip_1080p_60s.mp4" /data/local/tmp/vox3f_clip.mp4 *> (Join-Path $Out "push.txt")
& $phone shell-write "chmod 644 /data/local/tmp/vox3f_clip.mp4" | Out-Null

function New-TestProject([string]$id, [string]$name, [string]$outName) {
    $dur = $clipSecs * 1000
    $clip = [ordered]@{ id = "$id-clip"; sourceUri = "project://TEST_vox3f_clip.mp4"; imageClip = $false; inPointMs = 0
        outPointMs = $dur; sourceDurationMs = $dur; speedMultiplier = 1.0; audioMuted = $false; volumeLevel = 1.0
        rotationDegrees = 0; flipHorizontal = $false; flipVertical = $false; cropPreset = "none"; cropLeft = 0.0
        cropTop = 0.0; cropRight = 1.0; cropBottom = 1.0; captionsEnabled = $false; captionStyleId = "pop"
        captionCenterX = 0.5; captionCenterY = 0.82; captionSizeFraction = 0.06; loopMode = 0
        loopBeforeMs = 0; loopAfterMs = 0 }
    $p = [ordered]@{ schemaVersion = 7; id = $id; name = $name; createdAt = 1796689329454; lastModified = 1796689706543
        timeline = [ordered]@{ clips = @($clip); rippleMode = "ripple"; textOverlays = @() }
        canvasPreset = "original"
        exportSettings = [ordered]@{ resolution = "ORIGINAL"; quality = "HIGH"; format = "MP4"; cleanAudio = $false
            outputFileName = $outName } }
    $json = $p | ConvertTo-Json -Depth 12
    $local = Join-Path $Out "$id.json"
    [IO.File]::WriteAllText($local, $json, (New-Object System.Text.UTF8Encoding($false)))
    & $phone adb push $local "/data/local/tmp/$id.json" *>> (Join-Path $Out "push.txt")
    $d = "files/faditor/projects/$id"
    & $phone shell-write "run-as $pkg mkdir -p $d && run-as $pkg cp /data/local/tmp/$id.json $d/project.json && run-as $pkg cp /data/local/tmp/vox3f_clip.mp4 $d/TEST_vox3f_clip.mp4" *>> (Join-Path $Out "seed.txt")
    $ls = (& $adb -s $ser shell "run-as $pkg ls $d") -join " "
    return ($ls -match "project.json" -and $ls -match "TEST_vox3f_clip.mp4")
}

$ids = @()
for ($i = 0; $i -lt $runs.Count; $i++) {
    $id = "TEST-vox3f-$i"
    if (New-TestProject $id "TEST vox3f $i $($runs[$i])" "TEST_vox3f_$i") { $ids += $id }
    else { Add-Result "FAIL seed $id : the project files did not land (seed.txt)" }
}

$secs = @{ plain = @(); film = @() }
for ($i = 0; $i -lt $runs.Count; $i++) {
    $kind = $runs[$i]
    $id = "TEST-vox3f-$i"
    if ($ids -notcontains $id) { continue }
    $name = "export-$i-$kind"
    & $phone shell-write "am force-stop $pkg" | Out-Null
    Start-Sleep -Seconds 3
    $temp0 = Read-Temp
    & $phone adb logcat -c | Out-Null
    $extra = if ($kind -eq "film") { " --ez film true" } else { "" }
    & $phone shell-write "am start -n $pkg/com.fadcam.ui.faditor.export.ExportDebugActivity -e project_id $id --ez keep_awake true$extra" *> (Join-Path $Out "$name-start.txt")
    Start-Sleep -Seconds 8
    Take-Shot "$name-running"
    $end = $null
    for ($k = 0; $k -lt 60; $k++) {
        $lines = & $adb -s $ser logcat -d -v epoch -s "ExportService:*"
        $end = $lines | Where-Object { $_ -match "Export completed|Export failed|Export cancelled" } | Select-Object -First 1
        if ($end) { break }
        Start-Sleep -Seconds 3
    }
    $log = & $adb -s $ser logcat -d -v epoch
    $log | Where-Object { $_ -match "ExportService|ExportManager|ExportDebug" } | Set-Content (Join-Path $Out "$name-export-lines.txt")
    $t0 = $null; $t1 = $null
    foreach ($l in $log) {
        if (-not $t0 -and $l -match '^\s*([\d.]+)\s.*Export started') { $t0 = [double]$Matches[1] }
        if (-not $t1 -and $l -match '^\s*([\d.]+)\s.*Export completed') { $t1 = [double]$Matches[1] }
    }
    $filmLine = ($log | Where-Object { $_ -match "film frames=" } | Select-Object -Last 1)
    if (-not $end) { Add-Result "FAIL $name : no end of export within 3 minutes"; continue }
    if ("$end" -notmatch "completed" -or -not $t0 -or -not $t1) { Add-Result "FAIL $name : $end"; continue }
    $s = $t1 - $t0
    $secs[$kind] += $s
    Add-Result ("PASS {0} {1:0.00}s for a {2} s film; battery {3} -> {4}" -f $name, $s, $clipSecs, $temp0, (Read-Temp))
    # The debug screen stays up about 15 s after the export and then logs what the film drew.
    for ($k = 0; $k -lt 15; $k++) {
        $front = (& $adb -s $ser shell "dumpsys activity activities | grep -m1 -E 'mResumedActivity|topResumedActivity'") -join " "
        if ($front -notmatch "ExportDebugActivity") { break }
        Start-Sleep -Seconds 2
    }
    if ($kind -eq "film") {
        $filmLine = (& $adb -s $ser logcat -d | Where-Object { $_ -match "film frames=" } | Select-Object -Last 1)
        if ($filmLine -match "(film frames=.*)$") { Add-Result "INFO $name : $($Matches[1])" } else { Add-Result "INFO $name : no film line in the log" }
        Add-Result "LOOK $name : $name-running.png (the Rendering animation, dimmed, while the export runs)"
    }
}

function Get-Median($a) { $s = @($a | Sort-Object); if ($s.Count -eq 0) { return 0 }; return $s[[int][Math]::Floor(($s.Count - 1) / 2)] }
if ($secs.plain.Count -ge 2 -and $secs.film.Count -ge 2) {
    $mp = Get-Median $secs.plain; $mf = Get-Median $secs.film
    $pct = 100.0 * ($mf - $mp) / $mp
    $spread = 100.0 * ((($secs.plain | Measure-Object -Maximum).Maximum) - (($secs.plain | Measure-Object -Minimum).Minimum)) / $mp
    $tag = if ($pct -le 2.0) { "PASS" } else { "FAIL" }
    Add-Result ("{0} cost: median with the film {1:0.00}s, without {2:0.00}s: {3:+0.0;-0.0}% (limit +2%); the plain runs alone differ by {4:0.0}%" -f $tag, $mf, $mp, $pct, $spread)
} else { Add-Result "FAIL cost: fewer than two timed exports of each kind" }

# Clean up only what this run made.
& $phone shell-write "am force-stop $pkg" | Out-Null
& $phone key 3 | Out-Null
Start-Sleep -Seconds 2
$cleanup = Join-Path $Out "cleanup.txt"
for ($i = 0; $i -lt $runs.Count; $i++) {
    & $phone shell-write "run-as $pkg rm -rf files/faditor/projects/TEST-vox3f-$i files/hero/exports/TEST-vox3f-$i.txt" *>> $cleanup
    & $phone shell-write "rm -f /data/local/tmp/TEST-vox3f-$i.json" *>> $cleanup
}
& $phone shell-write "rm -f /data/local/tmp/vox3f_clip.mp4" *>> $cleanup
function Find-Ours {
    $a = @(& $adb -s $ser shell "find /storage/ -name 'TEST_vox3f_*' -type f 2>/dev/null")
    $b = @(& $adb -s $ser shell "find /storage/ -name 'TEST vox3f *' -type f 2>/dev/null")
    @($a + $b) | Where-Object { $_ -match 'TEST.vox3f' } | Sort-Object -Unique
}
$found = Find-Ours
foreach ($f in $found) {
    $f = $f.Trim()
    Add-Content $cleanup "removing $f"
    & $phone shell-write "rm -f '$f'" *>> $cleanup
}
$left = (& $adb -s $ser shell "run-as $pkg ls files/faditor/projects") -join " "
$leftFiles = Find-Ours
if ($left -match "TEST-vox3f" -or @($leftFiles).Count -gt 0) { Add-Result "FAIL cleanup: something of this run is still on the phone (cleanup.txt)" }
else { Add-Result "PASS cleanup: $($runs.Count) TEST projects removed, $(@($found).Count) exported files removed" }
& $phone key 3 | Out-Null
exit 0
