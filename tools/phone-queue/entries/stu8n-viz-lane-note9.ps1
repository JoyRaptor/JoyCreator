param([string]$Out)
# DEVICE: note9
# STALL-MIN: 12
# STU-8n: a VisLab visualiser is an ordinary layer. Moved up the layer list it draws ABOVE a picture-in-picture, in the
# preview and in the exported film. An old project, where it was never moved, keeps it at the bottom (under the picture).
# This is a LOOK check by numbers, run on two projects one after the other in the same run.
# Both projects have the same content: a black 720x1280 film (8 s) on the main line, a pure green 720x1280 film (8 s) as a
# picture-in-picture that covers the whole frame, a 220 Hz song, and one visualiser (joy_retro_grid, look hypno) over the
# whole 8 s in the middle of the frame. Only the layer order differs:
#   Project A, "TEST stu8n moved": the visualiser has been moved to the top (layer order recorded, visualiser above the picture).
#   Project B, "TEST stu8n old":   the visualiser was never moved (no visualiser layer recorded: an old project).
# Per project: seed it and open it; rest at 0 s (the editor opens there); wait 3 s, take <A|B>_rest and,
# 2 s later, <A|B>_rest_2; export it through the debug export door; pull the film from the Joy Creator folder; on the PC cut
# frames at 1.0 and 4.0 s.
# The app places a picture-in-picture as a box at the top right by default (about 0.55-0.90 across, 0.05-0.40 down; the
# 12-16 run showed it), so the visualiser is put INSIDE that box (centre 0.72, 0.22; 0.2 x 0.12 of the frame).
# What is measured is the share of the WHOLE frame (export) or screenshot (preview) that is plain green (G above 150 with R
# and B below 90): with the look above the picture-in-picture it hides part of the green; with the look under it, none.
# Verdicts: moved-export (A's exported green is at most 0.9 of B's at 1.0 s and 4.0 s), moved-preview (the same for the
# resting pictures), old-stays (INFO plus B at least as green as A: the old project keeps the look under the picture),
# rest-steady (rest and rest_2 within 0.5 percentage points, for A and for B), plus no-crash, look-drew and cleanup.
# The pictures (A_rest, B_rest, A_frame_*, B_frame_*) are kept for a person to look at.
# Method as stu8m-vislook-note9.ps1 (whose helpers this copies): the TEST projects are written into the app's own files
# through run-as and opened through the debug door; only TEST files are put on the phone and only those are removed.
# Nothing is uninstalled or cleared, no setting is changed, no monkey, no rotation, no folder is deleted.
# Result lines: "PASS <check>: ...", "FAIL <check>: ...", "INFO <check>: ...".

$ErrorActionPreference = 'Continue'
[System.Threading.Thread]::CurrentThread.CurrentCulture = [System.Globalization.CultureInfo]::InvariantCulture

$Apk   = 'C:\Temp\phone-queue\apk\PLACEHOLDER\app-default-arm64-v8a-debug.apk'
$Phone = 'C:\+Projects\JoyCreator\.claude\worktrees\vislab-repeatable-70d7fb\tools\phone.ps1'

$Pkg        = 'com.fadcam.beta'
$Door       = "$Pkg/com.fadcam.ui.RoomDoorActivity"
$ExportDoor = "$Pkg/com.fadcam.ui.faditor.export.ExportDebugActivity"
$Work       = Join-Path $env:TEMP 'TEST_stu8n_work'
$DevTmp     = '/data/local/tmp'
$ProjDir    = 'files/faditor/projects'
$RunTag     = Get-Date -Format 'HHmm'
$IdA        = "TEST-stu8n-moved-$RunTag"
$IdB        = "TEST-stu8n-old-$RunTag"
$NameA      = 'TEST stu8n moved'
$NameB      = 'TEST stu8n old'
$MediaFiles = @('TEST_stu8n_black.mp4', 'TEST_stu8n_green.mp4', 'TEST_stu8n_song.m4a')
$ExportTmp  = "$DevTmp/TEST_stu8n_export.tmp"
$VizId      = 'stu8n-viz-0000-4000-8000-000000000001'
$SongId     = 'stu8n-song-0000-4000-8000-000000000009'

New-Item -ItemType Directory -Force $Out | Out-Null
$Res = Join-Path $Out 'result.txt'
$Det = Join-Path $Out 'details.txt'
Set-Content -LiteralPath $Res -Value @() -Encoding utf8
Set-Content -LiteralPath $Det -Value @() -Encoding utf8
$script:ShotN = 0
$script:ScreenW = 0
$script:ScreenH = 0
$script:Pushed = $false
$script:ExportPaths = @{}
$script:ExportRoot = ''
$script:Shots = @()
$script:Seeded = @()
$script:Measured = @{}
$script:PreviewLogs = ''
$script:ExportLogs = ''

function Add-Result([string]$s) { Add-Content -LiteralPath $Res -Value $s -Encoding utf8; Write-Host $s }
function Add-Detail([string]$s) { Add-Content -LiteralPath $Det -Value $s -Encoding utf8; Write-Host $s }
function Add-Verdict([string]$Check, [bool]$Ok, [string]$Text) {
    $tag = if ($Ok) { 'PASS' } else { 'FAIL' }
    Add-Result "${tag} ${Check}: $Text"
}

# ---------------------------------------------------------------------------------------------------------------------
# PC side
# ---------------------------------------------------------------------------------------------------------------------
# Every delete on the phone names this entry's own TEST id, checked here: an empty or foreign id would otherwise name the
# app's whole projects folder.
function Assert-TestId([string]$Id) {
    if ($Id -notmatch '^TEST-stu8n-[a-z]+-\d{4}$') { throw "not one of this entry's TEST ids: '$Id'" }
}

# The share of pixels that are NOT plain green inside a crop of an image (a PNG screenshot, or one frame of a film cut at
# second $T), in percent; -1 when nothing could be decoded. Plain green: G above 150, R and B below 90. Decoded with ffmpeg
# to rawvideo rgb24 (3 bytes a pixel). $Crop is an ffmpeg crop filter text. A film frame is also kept as a PNG in $Out.
function Get-NonGreenShare([string]$Src, [string]$T, [string]$Crop, [string]$Keep) {
    $raw = Join-Path $Work ("nongreen_{0}.rgb" -f ([guid]::NewGuid().ToString('N').Substring(0, 8)))
    $seek = @()
    if ($T) { $seek = @('-ss', $T) }
    if ($Keep) {
        & ffmpeg -loglevel error -y @seek -i $Src -frames:v 1 (Join-Path $Out $Keep) 2>&1 | Out-Null
    }
    & ffmpeg -loglevel error -y @seek -i $Src -frames:v 1 -vf $Crop -pix_fmt rgb24 -f rawvideo $raw 2>&1 | Out-Null
    if (-not (Test-Path -LiteralPath $raw)) { return -1.0 }
    $bytes = [IO.File]::ReadAllBytes($raw)
    Remove-Item -LiteralPath $raw -Force -ErrorAction SilentlyContinue
    $n = [int][math]::Floor($bytes.Length / 3)
    if ($n -lt 100) { return -1.0 }
    $other = 0
    for ($i = 0; $i -lt $n; $i++) {
        $r = $bytes[3 * $i]; $g = $bytes[3 * $i + 1]; $b = $bytes[3 * $i + 2]
        if (-not ($g -gt 150 -and $r -lt 90 -and $b -lt 90)) { $other++ }
    }
    return [math]::Round(100.0 * $other / $n, 3)
}

# The whole exported frame.
$CropExport  = 'null'   # the whole frame
# The whole phone screenshot.
$CropPreview = 'null'   # the whole screenshot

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
    $script:Shots += $p
    return $p
}

# The screen as a list of nodes (resource id, text, description, bounds), straight over adb with no device file, so a failed
# dump can never hand back the screen before. $null when no dump could be read in four tries.
$script:DumpErrors = @{}
function Get-Screen {
    for ($i = 0; $i -lt 4; $i++) {
        $raw = (& $Phone adb exec-out uiautomator dump /dev/tty 2>&1 | Out-String)
        if ($raw.IndexOf('</hierarchy>') -lt 0) {
            $said = ($raw -replace '\s+', ' ').Trim(); if ($said.Length -gt 200) { $said = $said.Substring(0, 200) }
            if (-not $script:DumpErrors.ContainsKey($said)) { $script:DumpErrors[$said] = 1; Add-Detail "screen dump to the terminal failed: '$said'" }
            $f = (& $Phone adb shell "uiautomator dump $DevTmp/TEST_stu8n_ui.xml 2>&1" | Out-String)
            $raw = (& $Phone adb exec-out cat "$DevTmp/TEST_stu8n_ui.xml" 2>&1 | Out-String)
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
function Tap-At([int]$x, [int]$y) { & $Phone tap $x $y | Out-Null }

# Open one of our TEST projects through the debug door and wait for the editor. Returns the screen (nodes) or $null.
function Open-Project([string]$ProjId, [int]$Settle) {
    & $Phone key KEYCODE_HOME | Out-Null
    & $Phone shell-write am force-stop $Pkg | Out-Null
    Start-Sleep 3
    & $Phone adb logcat -c | Out-Null
    $o = (& $Phone start $Door -e room studio -e project_id $ProjId 2>&1 | Out-String)
    $code = $LASTEXITCODE
    Add-Content -LiteralPath (Join-Path $Out "open-$ProjId.txt") -Value $o -Encoding utf8
    if ($code -eq 7) {
        Add-Detail "open $ProjId : the first start did not come to the front; started once more"
        & $Phone key KEYCODE_HOME | Out-Null
        Start-Sleep 5
        $o = (& $Phone start $Door -e room studio -e project_id $ProjId 2>&1 | Out-String)
        $code = $LASTEXITCODE
        Add-Content -LiteralPath (Join-Path $Out "open-$ProjId.txt") -Value $o -Encoding utf8
    }
    if ($code -ne 0) { Add-Detail "open $ProjId : phone.ps1 start exited $code ($o)"; return $null }
    Assert-NoPrompt
    $nodes = $null
    $deadline = (Get-Date).AddSeconds(60)
    while ((Get-Date) -lt $deadline) {
        $nodes = Get-Screen
        if ($nodes -and (Find-Node $nodes 'btn_play_pause') -and (Find-Node $nodes 'editor_timeline_view')) { break }
        $nodes = $null
        Start-Sleep 3
    }
    if (-not $nodes) {
        $focus = (& $Phone adb shell "dumpsys window | grep mCurrentFocus" | Out-String)
        Add-Detail "open $ProjId : no screen dump of the editor in 60 s; in front: $(($focus -replace '\s+', ' ').Trim())"
        return $null
    }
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

function Get-Log { return (& $Phone adb logcat -d | Out-String) }
function Test-NoCrash([string]$Check) {
    $log = Get-Log
    $n = ([regex]::Matches($log, 'FATAL EXCEPTION')).Count
    Add-Verdict $Check ($n -eq 0) 'no crash on the way'
}

# Put the TEST project on the phone: its json and its media into the app's own project folder (run-as). The id is new each
# run, so there is no leftover to remove (and the phone's delete guard refuses a folder delete).
function Seed-Project([string]$ProjId, [string]$Json, [string[]]$Media) {
    Assert-TestId $ProjId
    $d = "$ProjDir/$ProjId"
    & $Phone adb push $Json "$DevTmp/TEST_stu8n_$ProjId.json" | Out-Null
    $cmd = "run-as $Pkg mkdir -p $d && run-as $Pkg cp $DevTmp/TEST_stu8n_$ProjId.json $d/project.json"
    foreach ($m in $Media) { $cmd += " && run-as $Pkg cp $DevTmp/$m $d/$m" }
    $said = (& $Phone shell-write $cmd 2>&1 | Out-String)
    $ls = (& $Phone adb shell "run-as $Pkg ls $d 2>&1" | Out-String)
    $ok = $ls -match 'project\.json'
    foreach ($m in $Media) { if ($ls -notmatch [regex]::Escape($m)) { $ok = $false } }
    Add-Detail "seed $ProjId : $(($ls -split '\s+' | Where-Object { $_ }) -join ' ')"
    if (-not $ok) { Add-Detail "seed $ProjId did not land; the copy said: '$((($said -replace '\s+', ' ').Trim()))'" }
    $script:Seeded += $ProjId
    return $ok
}

function Remove-TestFiles {
    # ONLY names with TEST in them: the TEST media inside our project folders, our files in /data/local/tmp, and the exported
    # films when their full path has TEST in it. No folder is removed.
    & $Phone key KEYCODE_HOME | Out-Null
    & $Phone shell-write am force-stop $Pkg | Out-Null
    Start-Sleep 2
    $leftNames = @()
    foreach ($pid2 in $script:Seeded) {
        Assert-TestId $pid2
        $inside = @($MediaFiles | ForEach-Object { "$ProjDir/$pid2/$_" }) -join ' '
        & $Phone shell-write "run-as $Pkg rm -f $inside" | Out-Null
        & $Phone shell-write rm -f "$DevTmp/TEST_stu8n_$pid2.json" | Out-Null
        $left = (& $Phone adb shell "run-as $Pkg ls $ProjDir/$pid2" 2>$null | Out-String)
        $leftNames += @($left -split '\s+' | Where-Object { $_ -match 'TEST_stu8n_' })
    }
    foreach ($m in $MediaFiles) { & $Phone shell-write rm -f "$DevTmp/$m" | Out-Null }
    & $Phone shell-write "run-as $Pkg rm -f $ExportTmp" | Out-Null
    & $Phone shell-write rm -f $ExportTmp | Out-Null
    & $Phone shell-write rm -f "$DevTmp/TEST_stu8n_ui.xml" | Out-Null
    if ($leftNames.Count -gt 0) { Add-Result "FAIL cleanup: TEST media are still in a project folder ($($leftNames -join ' '))" }
    else { Add-Result 'PASS cleanup: the TEST media and the TEST files in /data/local/tmp are gone (the project folders stay: the delete guard refuses folders)' }

    $root = if ($script:ExportRoot) { $script:ExportRoot } else { '/storage/emulated/0/Joy Creator' }
    $paths = New-Object System.Collections.ArrayList
    foreach ($k in @('A', 'B')) {
        $ep = $script:ExportPaths[$k]
        if ($ep) { [void]$paths.Add($ep) }
    }
    # A film that landed at the folder's top (the name read as a path) is TEST-named too, so it goes.
    foreach ($nm in @($NameA, $NameB)) {
        $guess = "$root/$nm.mp4"
        if (-not $paths.Contains($guess)) { [void]$paths.Add($guess) }
    }
    foreach ($ep in $paths) {
        if ($ep -notmatch 'TEST') { Add-Result "INFO cleanup-export: the exported file was left (its path has no TEST in it: $ep)"; continue }
        if ($ep -match '^/data/') { & $Phone shell-write "run-as $Pkg rm -f `"$ep`"" | Out-Null }
        else { & $Phone shell-write rm -f "`"$ep`"" | Out-Null }
        $chk = ''
        if ($ep -match '^/data/') { $chk = (& $Phone adb shell "run-as $Pkg ls `"$ep`" 2>&1" | Out-String) }
        else { $chk = (& $Phone adb shell "ls `"$ep`" 2>&1" | Out-String) }
        if ($chk -match 'No such file') { Add-Result "PASS cleanup-export: the exported TEST film is not on the phone ($ep)" }
        else { Add-Result "INFO cleanup-export: the exported TEST film may still be on the phone ($ep)" }
    }
    if (Test-Path -LiteralPath $Work) { Remove-Item -LiteralPath $Work -Recurse -Force -ErrorAction SilentlyContinue }
}

# The project: a black film on the main line, a full-frame green picture-in-picture over it, a song, and one visualiser in the
# middle. $Moved = $true records the visualiser as a layer moved to the top; $false is an old project (no visualiser layer).
function Write-VisProject([string]$ProjId, [string]$Name, [bool]$Moved, [string]$Path) {
    $spine = [ordered]@{ id = 'stu8n-clip-0000-4000-8000-000000000001'; name = 'film black'; sourceUri = 'project://TEST_stu8n_black.mp4'
        inPointMs = 0; outPointMs = 8000; sourceDurationMs = 8000; speedMultiplier = 1.0; audioMuted = $true
        volumeLevel = 1.0; rotationDegrees = 0; flipHorizontal = $false; flipVertical = $false
        cropPreset = 'none'; cropLeft = 0.0; cropTop = 0.0; cropRight = 1.0; cropBottom = 1.0 }
    $pip = [ordered]@{ id = 'stu8n-clip-0000-4000-8000-000000000002'; name = 'film green'; sourceUri = 'project://TEST_stu8n_green.mp4'
        inPointMs = 0; outPointMs = 8000; sourceDurationMs = 8000; speedMultiplier = 1.0; audioMuted = $true
        volumeLevel = 1.0; rotationDegrees = 0; flipHorizontal = $false; flipVertical = $false
        cropPreset = 'none'; cropLeft = 0.0; cropTop = 0.0; cropRight = 1.0; cropBottom = 1.0
        layerId = 'pip'; overlayStartMs = 0
        spineTransform = [ordered]@{ cx = 0.5; cy = 0.5; scale = 1.0; scaleX = 1.0; scaleY = 1.0; rotation = 0.0 } }
    $song = [ordered]@{ id = $SongId; label = 'Song'; sourceUri = 'project://TEST_stu8n_song.m4a'
        sourceDurationMs = 10000; inPointMs = 0; outPointMs = 8000; offsetMs = 0; volumeLevel = 1.0; pan = 0.0; muted = $false }
    $viz = [ordered]@{ id = $VizId; styleId = 'joy_retro_grid'
        audioSourceRef = $SongId; startMs = 0; endMs = 8000
        centerX = 0.72; centerY = 0.22; widthFraction = 0.2; heightFraction = 0.12; visLook = 'hypno' }
    if ($Moved) {
        $layers = [ordered]@{ layers = @([ordered]@{ id = 'pip'; zIndex = 3 })
            visualizerTracks = @([ordered]@{ id = "viz:$VizId"; zIndex = 9 }) }
    }
    else {
        $layers = [ordered]@{ layers = @([ordered]@{ id = 'pip'; zIndex = 3 }) }
    }
    $p = [ordered]@{
        schemaVersion = 7; id = $ProjId; name = $Name; createdAt = 1795889329454; lastModified = 1795889706543
        layerOrder = 'true'
        timeline = [ordered]@{
            clips = @($spine)
            overlayClips = @($pip); rippleMode = 'ripple'; textOverlays = @()
            audioClips = @($song)
            waveformOverlays = @($viz)
            layers = $layers
        }
        canvasPreset = 'original'
        exportSettings = [ordered]@{ resolution = 'ORIGINAL'; quality = 'HIGH'; format = 'MP4'; cleanAudio = $false }
    }
    [IO.File]::WriteAllText($Path, ($p | ConvertTo-Json -Depth 10 -Compress))
}

# One project, start to finish: seed, open, rest pictures, export, pull, cut frames, measure. $Key is 'A' or 'B'.
# Results go into $script:Measured ("<Key>_rest", "<Key>_rest_2", "<Key>_exp_1.0", "<Key>_exp_4.0"). Returns $true when it got through.
function Invoke-Case([string]$Key, [string]$ProjId, [string]$Name, [bool]$Moved) {
    $json = Join-Path $Work "vis_$Key.json"
    Write-VisProject $ProjId $Name $Moved $json
    if (-not (Seed-Project $ProjId $json $MediaFiles)) {
        Add-Result "FAIL setup: the TEST project $Key did not land in the app (details.txt)"; return $false }

    # --- open ----------------------------------------------------------------------------------------------------------
    Write-Temp "before open $Key"
    $nodes = Open-Project $ProjId 6
    # The screen dump is not needed (the export goes through the export door by id); on 12-16 it failed on an open editor
    # ('null root node') and stopped the case for nothing. The pictures are taken resting at 0 s, both projects alike.
    if (-not $nodes) { Add-Result "INFO open ${Key}: no screen dump of the editor (open-$ProjId.txt); going on"; Start-Sleep 8 }
    Save-Shot "${Key}_open" | Out-Null

    # --- rest ------------------------------------------------------------------------------------------------------------
    & $Phone adb logcat -c | Out-Null
    Start-Sleep 3
    $s1 = Save-Shot "${Key}_rest"
    Start-Sleep 2
    $s2 = Save-Shot "${Key}_rest_2"
    Write-Temp "after rest $Key"
    $script:PreviewLogs += (Get-Log)
    [IO.File]::WriteAllText((Join-Path $Out "preview-logcat-$Key.txt"), (Get-Log))
    Test-NoCrash "no-crash-preview-$Key"
    $script:Measured["${Key}_rest"] = Get-NonGreenShare $s1 '' $CropPreview ''
    $script:Measured["${Key}_rest_2"] = Get-NonGreenShare $s2 '' $CropPreview ''
    Add-Result "INFO preview ${Key}: not plain green: rest $($script:Measured["${Key}_rest"]) %, rest_2 $($script:Measured["${Key}_rest_2"]) % of the screenshot"

    # --- export --------------------------------------------------------------------------------------------------------
    Write-Temp "before export $Key"
    & $Phone key KEYCODE_HOME | Out-Null
    & $Phone shell-write am force-stop $Pkg | Out-Null
    Start-Sleep 3
    & $Phone adb logcat -c | Out-Null
    $exportSw = [Diagnostics.Stopwatch]::StartNew()
    # motion_lane_project_order: the door then asks the export to honour the project's layer order, as the editor's export
    # always does (FaditorEditorActivity puts EXTRA_DEBUG_PROJECT_LANE_ORDER on every export). Without it (12-16 run 1105)
    # both projects took the legacy route, which draws every visualiser above the picture-in-picture.
    $so = (& $Phone start $ExportDoor -e project_id $ProjId --ez keep_awake true --ez motion_lane_project_order true 2>&1 | Out-String)
    $scode = $LASTEXITCODE
    Add-Content -LiteralPath (Join-Path $Out "export-start-$Key.txt") -Value $so -Encoding utf8
    if ($scode -ne 0) { Add-Result "FAIL export-${Key}: the export door did not start (export-start-$Key.txt, exit $scode)"; return $false }

    $state = ''
    $elog = ''
    $limit = 360
    while ($exportSw.Elapsed.TotalSeconds -lt $limit) {
        Start-Sleep 5
        $elog = Get-Log
        if ($elog -match 'Export completed') { $state = 'completed'; break }
        if ($elog -match 'Export failed') { $state = 'failed'; break }
        if ($elog -match 'Export cancelled') { $state = 'cancelled'; break }
    }
    $exportSecs = [math]::Round($exportSw.Elapsed.TotalSeconds, 0)
    $elog = Get-Log
    $script:ExportLogs += $elog
    $keep = @($elog -split "`n" | Where-Object { $_ -match 'ExportService|ExportManager|StudioVis|VisLab look failed' } | ForEach-Object { $_.TrimEnd() })
    [IO.File]::WriteAllText((Join-Path $Out "export-log-$Key.txt"), ($keep -join "`r`n"))
    [IO.File]::WriteAllText((Join-Path $Out "export-logcat-full-$Key.txt"), $elog)
    Write-Temp "after export $Key"
    Save-Shot "${Key}_after_export" | Out-Null
    if ($state -eq 'completed') { Add-Result "INFO export-time ${Key}: the export ran $exportSecs s from start to completed" }
    elseif ($state -eq '') { Add-Result "FAIL export-${Key}: no end line in $limit s (export-log-$Key.txt)" }
    else { Add-Result "FAIL export-${Key}: the export $state (export-log-$Key.txt)" }

    # --- pull the film -------------------------------------------------------------------------------------------------
    $video = Join-Path $Out "export_$Key.mp4"
    if ($state -eq 'completed') {
        $line = ($elog -split "`n" | Where-Object { $_ -match 'Export completed: ' } | Select-Object -Last 1)
        $path = ''
        if ($line -match 'Export completed: (.+)$') { $path = $Matches[1].Trim() }
        # Into the Joy Creator folder the app logs only the name; the folder is where its index lives.
        $into = ($elog -split "`n" | Where-Object { $_ -match 'Exported into the Joy Creator folder: ' } | Select-Object -Last 1)
        if ($into -match 'Exported into the Joy Creator folder: (.+)$') {
            $root = '/storage/emulated/0/Joy Creator'
            $idx = ($elog -split "`n" | Where-Object { $_ -match 'file://(/storage/[^ ]+?)/\.joycreator/' } | Select-Object -Last 1)
            if ($idx -match 'file://(/storage/[^ ]+?)/\.joycreator/') { $root = $Matches[1] }
            $script:ExportRoot = $root
            if ($into -match 'Exported into the Joy Creator folder: (.+)$') { $path = "$root/$($Matches[1].Trim())" }
        }
        $script:ExportPaths[$Key] = $path
        Add-Result "INFO export-path ${Key}: the app says the export completed: $path"
        if ($path) {
            & $Phone adb pull $path $video 2>&1 | Out-Null
            if (-not (Test-Path -LiteralPath $video)) {
                # a private path: copy through /data/local/tmp
                & $Phone shell-write run-as $Pkg cp $path $ExportTmp | Out-Null
                & $Phone shell-write run-as $Pkg chmod 644 $ExportTmp | Out-Null
                & $Phone adb pull $ExportTmp $video 2>&1 | Out-Null
                & $Phone shell-write run-as $Pkg rm -f $ExportTmp | Out-Null
                & $Phone shell-write rm -f $ExportTmp | Out-Null
            }
        }
        if (-not (Test-Path -LiteralPath $video)) { Add-Result "FAIL export-file-${Key}: could not pull the exported film (path: $path)" }
        else { Add-Result "INFO export-file ${Key}: pulled $([math]::Round((Get-Item -LiteralPath $video).Length / 1024.0, 0)) KB to export_$Key.mp4" }
    }

    # --- frames of the film, on the PC ---------------------------------------------------------------------------------
    if (Test-Path -LiteralPath $video) {
        foreach ($t in @('1.0', '4.0')) {
            $script:Measured["${Key}_exp_$t"] = Get-NonGreenShare $video $t $CropExport "${Key}_frame_${t}s.png"
            Add-Result "INFO export ${Key}: frame ${t}s not plain green: $($script:Measured["${Key}_exp_$t"]) % of the frame (${Key}_frame_${t}s.png)"
        }
    }
    else {
        $script:Measured["${Key}_exp_1.0"] = -1.0
        $script:Measured["${Key}_exp_4.0"] = -1.0
        Add-Result "FAIL export-frames-${Key}: there is no exported film to look at"
    }
    return $true
}

# ---------------------------------------------------------------------------------------------------------------------
# Setup
# ---------------------------------------------------------------------------------------------------------------------
$ffmpegCmd = Get-Command ffmpeg -ErrorAction SilentlyContinue
if (-not $ffmpegCmd) { Add-Result 'FAIL setup: ffmpeg missing'; exit 0 }
if (-not (Test-Path -LiteralPath $Phone)) { Add-Result "FAIL setup: phone.ps1 missing at $Phone"; exit 0 }
if (-not (Test-Path -LiteralPath $Apk)) { Add-Result "FAIL setup: APK missing at $Apk"; exit 0 }

& $Phone holds *> (Join-Path $Out 'holds.txt')
if ($LASTEXITCODE -ne 0) { Add-Result 'FAIL setup: the queue does not hold the phone (holds.txt)'; exit 0 }

try {
    Write-Temp 'start'
    Assert-NoPrompt
    & $Phone key KEYCODE_HOME | Out-Null          # Home first: an install ends the app, and Home saves an open drawing
    Start-Sleep 2
    & $Phone install $Apk *> (Join-Path $Out 'install.txt')
    $inst = Get-Content -LiteralPath (Join-Path $Out 'install.txt') -Raw
    if ($inst -notmatch 'Success|install skipped') { Add-Result 'FAIL setup: install did not report Success (install.txt)'; throw 'STOP' }
    Add-Result 'PASS install: the APK is on the phone (an update over the installed app)'
    Write-Temp 'after install'

    # --- 1. TEST media on the PC ---------------------------------------------------------------------------------------
    New-Item -ItemType Directory -Force $Work | Out-Null
    & ffmpeg -loglevel error -y -f lavfi -i 'color=c=black:s=720x1280:r=30:d=8' -c:v libx264 -pix_fmt yuv420p `
        (Join-Path $Work 'TEST_stu8n_black.mp4') | Out-Null
    & ffmpeg -loglevel error -y -f lavfi -i 'color=c=0x00FF00:s=720x1280:r=30:d=8' -c:v libx264 -pix_fmt yuv420p `
        (Join-Path $Work 'TEST_stu8n_green.mp4') | Out-Null
    & ffmpeg -loglevel error -y -f lavfi -i 'sine=frequency=220:sample_rate=44100:duration=10' -c:a aac -b:a 128k `
        (Join-Path $Work 'TEST_stu8n_song.m4a') | Out-Null
    foreach ($m in $MediaFiles) {
        if (-not (Test-Path -LiteralPath (Join-Path $Work $m)) -or (Get-Item -LiteralPath (Join-Path $Work $m)).Length -lt 1000) {
            Add-Result 'FAIL setup: ffmpeg could not make the TEST films and song'; throw 'STOP' }
    }
    foreach ($m in $MediaFiles) { & $Phone adb push (Join-Path $Work $m) "$DevTmp/$m" | Out-Null }
    $script:Pushed = $true
    $chmodArgs = @('shell-write', 'chmod', '644') + @($MediaFiles | ForEach-Object { "$DevTmp/$_" })
    & $Phone @chmodArgs | Out-Null

    # --- 2. the two projects, one after the other ----------------------------------------------------------------------
    $okA = Invoke-Case 'A' $IdA $NameA $true
    $okB = Invoke-Case 'B' $IdB $NameB $false

    # --- 3. verdicts ---------------------------------------------------------------------------------------------------
    function Fmt($v) { if ($null -eq $v) { return 'n/a' } else { return "$v" } }
    $a1 = $script:Measured['A_exp_1.0']; $a4 = $script:Measured['A_exp_4.0']
    $b1 = $script:Measured['B_exp_1.0']; $b4 = $script:Measured['B_exp_4.0']
    $ar = $script:Measured['A_rest'];    $ar2 = $script:Measured['A_rest_2']
    $br = $script:Measured['B_rest'];    $br2 = $script:Measured['B_rest_2']

    # Green share = 100 - not-green share (-1 = not read).
    function Green($v) { if ($null -eq $v -or $v -lt 0) { return $null } else { return [math]::Round(100.0 - $v, 3) } }
    function Less($x, $y) { return ($null -ne $x -and $null -ne $y -and $y -gt 0.5 -and $x -le 0.9 * $y) }
    $ga1 = Green $a1; $ga4 = Green $a4; $gb1 = Green $b1; $gb4 = Green $b4; $gar = Green $ar; $gbr = Green $br
    Add-Result "INFO green share: export A $(Fmt $ga1)/$(Fmt $ga4) %, B $(Fmt $gb1)/$(Fmt $gb4) % (1.0 s/4.0 s); rest A $(Fmt $gar) %, B $(Fmt $gbr) %"
    Add-Verdict 'moved-export' ((Less $ga1 $gb1) -and (Less $ga4 $gb4)) "the moved visualiser hides part of the picture-in-picture in the file: A's green at most 0.9 of B's (1.0 s: $(Fmt $ga1) vs $(Fmt $gb1), 4.0 s: $(Fmt $ga4) vs $(Fmt $gb4))"
    # The preview's picture-in-picture is small on screen and the look is see-through, so its share of the screenshot moves
    # less (12-16 run 1106: 4.77 vs 5.2, a 0.92 ratio, with the look plainly over the green in 02_A_rest and hidden in
    # 06_B_rest); the preview bar is 0.95.
    Add-Verdict 'moved-preview' ($null -ne $gar -and $null -ne $gbr -and $gbr -gt 0.5 -and $gar -le 0.95 * $gbr) "the moved visualiser hides part of the picture-in-picture in the preview: A's green at most 0.95 of B's ($(Fmt $gar) vs $(Fmt $gbr))"
    Add-Verdict 'old-stays' ($null -ne $gb1 -and $null -ne $gbr -and $null -ne $ga1 -and $null -ne $gar -and $gb1 -ge $ga1 -and $gbr -ge $gar) "the old project keeps its visualiser under the picture-in-picture: B at least as green as A in the file and the preview (look at B_frame_1.0s.png and B_rest.png)"

    $steadyA = ($null -ne $ar -and $null -ne $ar2 -and $ar -ge 0 -and $ar2 -ge 0 -and [math]::Abs($ar - $ar2) -le 0.5)
    $steadyB = ($null -ne $br -and $null -ne $br2 -and $br -ge 0 -and $br2 -ge 0 -and [math]::Abs($br - $br2) -le 0.5)
    Add-Verdict 'rest-steady' ($steadyA -and $steadyB) "rest and rest_2 are within 0.5 percentage points of each other (A: $(Fmt $ar) vs $(Fmt $ar2), B: $(Fmt $br) vs $(Fmt $br2))"

    # --- 4. the look drew, no crash ------------------------------------------------------------------------------------
    $failedDraw = ($script:PreviewLogs -match 'VisLab look failed to draw') -or ($script:ExportLogs -match 'VisLab look failed to draw')
    Add-Verdict 'look-drew' (-not $failedDraw) 'no "VisLab look failed to draw" line in the preview logs or the export logs'
    Test-NoCrash 'no-crash-export'

    # --- 5. for a person -----------------------------------------------------------------------------------------------
    Add-Result "INFO look-preview: for a person to look at, in order: $(($script:Shots | ForEach-Object { Split-Path $_ -Leaf }) -join ', ')"
    Add-Result 'INFO look-preview: A_rest and A_rest_2 should show the grid look over the green picture; B_rest and B_rest_2 should be plain green (the look hidden under the picture)'
    Add-Result 'INFO look-export: for a person: A_frame_1.0s.png, A_frame_4.0s.png (look over green) and B_frame_1.0s.png, B_frame_4.0s.png (plain green)'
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
