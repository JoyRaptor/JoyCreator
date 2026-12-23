param([string]$Out)
# DEVICE: note9
# VOX-3f (queued 2026-12-22): does the Rendering animation slow an export down? The owner's limit is about 2 percent.
# One TEST film (the 1080p 60 s test clip, no layers; project TEST-vox3f-0) is exported through the debug-only
# ExportDebugActivity (the editor's own export path): once to warm up, then four rounds of three: the plain dim
# screen, the Rendering animation at 20 frames a second and at 10 (extra "film": RenderingFilmView at 200 dp, forced
# to move because this phone's animations are switched off). The order turns each round, so the phone warming up
# favours none. Seconds come from the export's own "Export started" and "Export completed" log lines.
# r2 (12-22): run 1344 timed 2 plain against 3 film: +3% by the means with 5% between like runs, so no answer; and
# its cleanup was refused by the phone's delete guard (no folder deletes, only names containing TEST). This run uses
# the project 1344 left, removes each export as it goes and at the end every big file of both runs, one file at a
# time, as the guard allows. What stays (the guard will not delete them): six empty TEST-vox3f-N project folders
# with their small project.json, and /data/local/tmp/vox3f_clip.mp4 (91 MB, pushed by 1344 under a name without TEST).
# No setting is changed, nothing is uninstalled or cleared, no monkey, no rotation.
$ErrorActionPreference = "Continue"
[System.Threading.Thread]::CurrentThread.CurrentCulture = [System.Globalization.CultureInfo]::InvariantCulture
$phone  = "C:\+Projects\JoyCreator\tools\phone.ps1"
$apk    = "C:\Temp\phone-queue\apk\PLACEHOLDER\app-default-arm64-v8a-debug.apk"
$assets = "C:\Temp\phone-queue\assets-stu5e"
$adb    = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
$pkg    = "com.fadcam.beta"
$clipSecs = 60
$rounds = @(@("plain", "film20", "film10"), @("film20", "film10", "plain"), @("film10", "plain", "film20"), @("plain", "film10", "film20"))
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
if (-not ((Get-Content (Join-Path $Out "install-app.txt") -Raw) -match "Success|install skipped \(same build\)")) { Add-Result "FAIL setup: install did not report Success (install-app.txt)"; exit 0 }
Add-Result "PASS install"

$id = "TEST-vox3f-0"
$d = "files/faditor/projects/$id"
$ls = (& $adb -s $ser shell "run-as $pkg ls $d") -join " "
if ($ls -notmatch "TEST_vox3f_clip.mp4") {
    # the project of run 1344 is not there: make it (its clip under a TEST name, so it can be removed again)
    & $phone adb push "$assets\stu_clip_1080p_60s.mp4" /data/local/tmp/TEST_vox3f_push.mp4 *> (Join-Path $Out "push.txt")
    $dur = $clipSecs * 1000
    $clip = [ordered]@{ id = "$id-clip"; sourceUri = "project://TEST_vox3f_clip.mp4"; imageClip = $false; inPointMs = 0
        outPointMs = $dur; sourceDurationMs = $dur; speedMultiplier = 1.0; audioMuted = $false; volumeLevel = 1.0
        rotationDegrees = 0; flipHorizontal = $false; flipVertical = $false; cropPreset = "none"; cropLeft = 0.0
        cropTop = 0.0; cropRight = 1.0; cropBottom = 1.0; captionsEnabled = $false; captionStyleId = "pop"
        captionCenterX = 0.5; captionCenterY = 0.82; captionSizeFraction = 0.06; loopMode = 0
        loopBeforeMs = 0; loopAfterMs = 0 }
    $p = [ordered]@{ schemaVersion = 7; id = $id; name = "TEST vox3f 0 plain"; createdAt = 1796689329454; lastModified = 1796689706543
        timeline = [ordered]@{ clips = @($clip); rippleMode = "ripple"; textOverlays = @() }
        canvasPreset = "original"
        exportSettings = [ordered]@{ resolution = "ORIGINAL"; quality = "HIGH"; format = "MP4"; cleanAudio = $false } }
    $local = Join-Path $Out "$id.json"
    [IO.File]::WriteAllText($local, ($p | ConvertTo-Json -Depth 12), (New-Object System.Text.UTF8Encoding($false)))
    & $phone adb push $local "/data/local/tmp/$id.json" *>> (Join-Path $Out "push.txt")
    & $phone shell-write "run-as $pkg mkdir -p $d && run-as $pkg cp /data/local/tmp/$id.json $d/project.json && run-as $pkg cp /data/local/tmp/TEST_vox3f_push.mp4 $d/TEST_vox3f_clip.mp4" *>> (Join-Path $Out "seed.txt")
    & $phone shell-write "rm -f /data/local/tmp/TEST_vox3f_push.mp4" *>> (Join-Path $Out "seed.txt")
    $ls = (& $adb -s $ser shell "run-as $pkg ls $d") -join " "
    if ($ls -notmatch "TEST_vox3f_clip.mp4") { Add-Result "FAIL seed: the project files did not land (seed.txt)"; exit 0 }
    Add-Result "INFO seed: made $id"
} else { Add-Result "INFO seed: using the $id that run 1344 left" }

# Every file on shared storage with vox3f in its name (the exports of this run and of 1344). Read only.
function Find-Exports { @(& $adb -s $ser shell "find /storage/emulated/0 -iname '*vox3f*' -type f 2>/dev/null") | ForEach-Object { "$_".Trim() } | Where-Object { $_ -match 'TEST[ _-]vox3f' } | Sort-Object -Unique }
function Remove-Exports([string]$log) {
    $n = 0
    foreach ($f in @(Find-Exports)) {
        Add-Content $log "removing $f"
        & $phone shell-write "rm -f '$f'" *>> $log
        $n++
    }
    return $n
}
$cleanup = Join-Path $Out "cleanup.txt"
Set-Content $cleanup "exports found before the run:" -Encoding utf8
$before = Remove-Exports $cleanup
Add-Result "INFO exports left by run 1344 removed first: $before"

function Invoke-Export([string]$kind, [string]$name) {
    & $phone shell-write "am force-stop $pkg" | Out-Null
    Start-Sleep -Seconds 3
    $temp0 = Read-Temp
    & $phone adb logcat -c | Out-Null
    $extra = ""
    if ($kind -eq "film20") { $extra = " --ez film true --ei film_fps 20" }
    if ($kind -eq "film10") { $extra = " --ez film true --ei film_fps 10" }
    & $phone shell-write "am start -n $pkg/com.fadcam.ui.faditor.export.ExportDebugActivity -e project_id $id --ez keep_awake true$extra" *> (Join-Path $Out "$name-start.txt")
    Start-Sleep -Seconds 8
    Take-Shot "$name-running"
    $end = $null
    for ($k = 0; $k -lt 60; $k++) {
        $lines = & $adb -s $ser logcat -d -v epoch -s "ExportService:*" "ExportManager:*"
        $end = $lines | Where-Object { $_ -match "Export completed|Export failed|Export cancelled" } | Select-Object -First 1
        if ($end) { break }
        Start-Sleep -Seconds 3
    }
    $log = & $adb -s $ser logcat -d -v epoch
    $log | Where-Object { $_ -match "ExportService|ExportManager|ExportDebug" } | Set-Content (Join-Path $Out "$name-export-lines.txt")
    $t0 = $null; $t1 = $null
    foreach ($l in $log) {
        if (-not $t0 -and $l -match '^\s*([\d.]+)\s.*Export started') { $t0 = [double]$Matches[1] }
        if (-not $t1 -and $l -match '^\s*([\d.]+)\s.*TRACE_COMMIT') { $t1 = [double]$Matches[1] }   # the film is whole; the copy to the folder after it is not the encoder
    }
    # the debug screen stays up about 15 s after the export, then logs what the film drew
    for ($k = 0; $k -lt 15; $k++) {
        $front = (& $adb -s $ser shell "dumpsys activity activities | grep -m1 -E 'mResumedActivity|topResumedActivity'") -join " "
        if ($front -notmatch "ExportDebugActivity") { break }
        Start-Sleep -Seconds 2
    }
    $film = ""
    if ($kind -ne "plain") {
        $fl = (& $adb -s $ser logcat -d | Where-Object { $_ -match "film frames=" } | Select-Object -Last 1)
        if ("$fl" -match "film (frames=\d+)") { $film = "; " + $Matches[1] }
    }
    Remove-Exports $cleanup | Out-Null
    if (-not $end -or "$end" -notmatch "completed" -or -not $t0 -or -not $t1) { Add-Result "FAIL $name : no timed end ($end)"; return $null }
    $s = $t1 - $t0
    Add-Result ("PASS {0} {1:0.00}s; battery {2} -> {3}{4}" -f $name, $s, $temp0, (Read-Temp), $film)
    return $s
}

Invoke-Export "plain" "warmup" | Out-Null
$secs = @{ plain = @(); film20 = @(); film10 = @() }
$r = 0
foreach ($round in $rounds) {
    $r++
    foreach ($kind in $round) {
        $s = Invoke-Export $kind "round$r-$kind"
        if ($null -ne $s) { $secs[$kind] += $s }
    }
}
Add-Result "LOOK film : round1-film20-running.png (the Rendering animation, dimmed, while the export runs)"

function Get-Mean($a) { if (@($a).Count -eq 0) { return 0 }; return (@($a) | Measure-Object -Average).Average }
function Get-Spread($a) { $m = @($a) | Measure-Object -Maximum -Minimum; return $m.Maximum - $m.Minimum }
if ($secs.plain.Count -ge 3 -and $secs.film20.Count -ge 3 -and $secs.film10.Count -ge 3) {
    $mp = Get-Mean $secs.plain
    foreach ($kind in @("film20", "film10")) {
        $mf = Get-Mean $secs[$kind]
        $pct = 100.0 * ($mf - $mp) / $mp
        $tag = if ($pct -le 2.0) { "PASS" } else { "FAIL" }
        Add-Result ("{0} cost {1}: mean {2:0.00}s against {3:0.00}s plain: {4:+0.0;-0.0}% (limit +2%); like runs differ by {5:0.0}% ({1}) and {6:0.0}% (plain)" -f $tag, $kind, $mf, $mp, $pct, (100.0 * (Get-Spread $secs[$kind]) / $mp), (100.0 * (Get-Spread $secs.plain) / $mp))
    }
} else { Add-Result "FAIL cost: fewer than three timed exports of a kind" }

# Clean up, one file at a time (the delete guard's rule): the big clip of every project 1344 made, its json files, exports.
& $phone shell-write "am force-stop $pkg" | Out-Null
& $phone key 3 | Out-Null
Start-Sleep -Seconds 2
for ($i = 0; $i -lt 6; $i++) {
    & $phone shell-write "run-as $pkg rm -f files/faditor/projects/TEST-vox3f-$i/TEST_vox3f_clip.mp4" *>> $cleanup
    & $phone shell-write "rm -f /data/local/tmp/TEST-vox3f-$i.json" *>> $cleanup
}
Remove-Exports $cleanup | Out-Null
$clips = (& $adb -s $ser shell "run-as $pkg ls files/faditor/projects/TEST-vox3f-0 files/faditor/projects/TEST-vox3f-1 files/faditor/projects/TEST-vox3f-2 files/faditor/projects/TEST-vox3f-3 files/faditor/projects/TEST-vox3f-4 files/faditor/projects/TEST-vox3f-5 2>/dev/null") -join " "
$exports = @(Find-Exports)
$tmp = (& $adb -s $ser shell "ls -l /data/local/tmp/vox3f_clip.mp4 2>/dev/null") -join " "
if ($clips -match "TEST_vox3f_clip" -or $exports.Count -gt 0) { Add-Result "FAIL cleanup: a big TEST file is still on the phone (cleanup.txt): clips '$clips' exports $($exports.Count)" }
else { Add-Result "PASS cleanup: the TEST clips and exports of this run and of 1344 are gone" }
Add-Result "INFO left on the phone (the delete guard refuses them): the empty project folders TEST-vox3f-0..5 with project.json; /data/local/tmp/vox3f_clip.mp4: $tmp"
& $phone key 3 | Out-Null
exit 0
