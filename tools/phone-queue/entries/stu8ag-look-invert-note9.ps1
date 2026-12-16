param([string]$Out)
# DEVICE: note9
# STALL-MIN: 12
# STU-8ag: a title wearing a TextLab look, beneath an Invert adjustment layer, exports the film inverted like everything
# else under the layer. The bug: the look title sent the export down the older route, which drew the film WHITE under the layer.
# This is a LOOK check by numbers, run on two projects one after the other in the same run.
# Both projects have the same content: a flat dark blue 720x1280 film (R20 G40 B120, 4 s, no sound) on the main line, an
# adjustment layer with the Invert effect over the whole 4 s (lane "adjustment", layer order z 5), and a title "Hi" in the
# middle (0.5, 0.5, size 0.12 of the frame, 0-4 s) on the lane "below" (z 1) with the true layer order on. Only the title's
# look differs:
#   Project A, "TEST stu8ag look":  the title wears the TextLab look "candy" (the asset copied into the project, as the editor saves it).
#   Project B, "TEST stu8ag plain": the title has no look (the control).
# Per project: seed it and open it (one picture of the editor is kept); export it through the debug export door, with the extra
# --ez motion_lane_project_order true (the editor always sends it; without it the door takes the legacy route); pull the film
# from the Joy Creator folder; on the PC cut frames at 1.0 and 2.5 s and measure the mean R,G,B of
#   band: the top 15 percent of the frame, full width (the title never covers it), and
#   box:  the middle box (0.2 to 0.8 across, 0.4 to 0.6 down) where the title is.
# Inverted film colour: 255-20, 255-40, 255-120 = 235,215,135.
# Verdicts: control-inverts (B's band is within 25 per channel of 235,215,135 at both times),
#           look-keeps-film (A's band is within 25 per channel of B's band at both times; the bug gave about 255,255,255),
#           look-drew (A's title box differs from B's title box by a mean difference over 10 in some channel, at one time at least),
#           no-crash, cleanup, plus INFO lines: every measurement, the export times and paths.
# The pictures (A_open, B_open, A_frame_*, B_frame_*) are kept for a person to look at.
# Method as stu8n-viz-lane-note9.ps1 and stu8l-first-title-note9.ps1 (whose helpers this copies): the TEST projects are written
# into the app's own files through run-as and opened through the debug door; only TEST files are put on the phone and only
# those are removed. Nothing is uninstalled or cleared, no setting is changed, no monkey, no rotation, no folder is deleted.
# Result lines: "PASS <check>: ...", "FAIL <check>: ...", "INFO <check>: ...".

$ErrorActionPreference = 'Continue'
[System.Threading.Thread]::CurrentThread.CurrentCulture = [System.Globalization.CultureInfo]::InvariantCulture

$Apk   = 'C:\Temp\phone-queue\apk\PLACEHOLDER\app-default-arm64-v8a-debug.apk'
$Phone = 'C:\+Projects\JoyCreator\.claude\worktrees\vislab-repeatable-70d7fb\tools\phone.ps1'
$Repo  = Split-Path (Split-Path $Phone -Parent) -Parent
$LookFile = Join-Path $Repo 'app\src\main\assets\textlab\looks\candy.text.json'

$Pkg        = 'com.fadcam.beta'
$Door       = "$Pkg/com.fadcam.ui.RoomDoorActivity"
$ExportDoor = "$Pkg/com.fadcam.ui.faditor.export.ExportDebugActivity"
$Work       = Join-Path $env:TEMP 'TEST_stu8ag_work'
$DevTmp     = '/data/local/tmp'
$ProjDir    = 'files/faditor/projects'
$RunTag     = Get-Date -Format 'HHmm'
$IdA        = "TEST-stu8ag-look-$RunTag"
$IdB        = "TEST-stu8ag-plain-$RunTag"
$NameA      = 'TEST stu8ag look'
$NameB      = 'TEST stu8ag plain'
$MediaFiles = @('TEST_stu8ag_film.mp4')
$ExportTmp  = "$DevTmp/TEST_stu8ag_export.tmp"
$TextId     = 'stu8ag-text-0000-4000-8000-000000000001'
$AdjId      = 'stu8ag-adj0-0000-4000-8000-000000000001'
$FilmMs     = 4000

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
$script:Seeded = @()
$script:Measured = @{}
$script:CrashLines = 0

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
    if ($Id -notmatch '^TEST-stu8ag-[a-z]+-\d{4}$') { throw "not one of this entry's TEST ids: '$Id'" }
}

# The mean colour of a crop of one frame of a film (cut at second $T), as @(R, G, B) rounded to whole numbers; $null when
# nothing could be decoded. ffmpeg crops it and scales it down to one pixel (area average), rawvideo rgb24 = 3 bytes. A film
# frame is also kept as a PNG in $Out when $Keep names it.
function Get-MeanRgb([string]$Src, [string]$T, [string]$Crop, [string]$Keep) {
    $raw = Join-Path $Work ("mean_{0}.rgb" -f ([guid]::NewGuid().ToString('N').Substring(0, 8)))
    if ($Keep) {
        & ffmpeg -loglevel error -y -ss $T -i $Src -frames:v 1 (Join-Path $Out $Keep) 2>&1 | Out-Null
    }
    & ffmpeg -loglevel error -y -ss $T -i $Src -frames:v 1 -vf "$Crop,scale=1:1:flags=area" -pix_fmt rgb24 -f rawvideo $raw 2>&1 | Out-Null
    if (-not (Test-Path -LiteralPath $raw)) { return $null }
    $bytes = [IO.File]::ReadAllBytes($raw)
    Remove-Item -LiteralPath $raw -Force -ErrorAction SilentlyContinue
    if ($bytes.Length -lt 3) { return $null }
    return , @([int]$bytes[0], [int]$bytes[1], [int]$bytes[2])
}

# The two regions of an exported frame (ffmpeg crop filter texts).
$CropBand = 'crop=iw:ih*0.15:0:0'                   # the top 15 percent, full width: the title never covers it
$CropBox  = 'crop=iw*0.6:ih*0.2:iw*0.2:ih*0.4'      # the middle box where the title is

function Fmt-Rgb($v) { if ($null -eq $v) { return 'n/a' } else { return ('{0},{1},{2}' -f $v[0], $v[1], $v[2]) } }
# Largest per-channel difference of two colours; $null when either is missing.
function Max-Diff($x, $y) {
    if ($null -eq $x -or $null -eq $y) { return $null }
    $m = 0
    for ($i = 0; $i -lt 3; $i++) { $d = [math]::Abs($x[$i] - $y[$i]); if ($d -gt $m) { $m = $d } }
    return $m
}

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
            $f = (& $Phone adb shell "uiautomator dump $DevTmp/TEST_stu8ag_ui.xml 2>&1" | Out-String)
            $raw = (& $Phone adb exec-out cat "$DevTmp/TEST_stu8ag_ui.xml" 2>&1 | Out-String)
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
function Count-Crashes { return ([regex]::Matches((Get-Log), 'FATAL EXCEPTION')).Count }

# Put the TEST project on the phone: its json and its media into the app's own project folder (run-as). The id is new each
# run, so there is no leftover to remove (and the phone's delete guard refuses a folder delete).
function Seed-Project([string]$ProjId, [string]$Json, [string[]]$Media) {
    Assert-TestId $ProjId
    $d = "$ProjDir/$ProjId"
    & $Phone adb push $Json "$DevTmp/TEST_stu8ag_$ProjId.json" | Out-Null
    $cmd = "run-as $Pkg mkdir -p $d && run-as $Pkg cp $DevTmp/TEST_stu8ag_$ProjId.json $d/project.json"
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
        & $Phone shell-write rm -f "$DevTmp/TEST_stu8ag_$pid2.json" | Out-Null
        $left = (& $Phone adb shell "run-as $Pkg ls $ProjDir/$pid2" 2>$null | Out-String)
        $leftNames += @($left -split '\s+' | Where-Object { $_ -match 'TEST_stu8ag_' })
    }
    foreach ($m in $MediaFiles) { & $Phone shell-write rm -f "$DevTmp/$m" | Out-Null }
    & $Phone shell-write "run-as $Pkg rm -f $ExportTmp" | Out-Null
    & $Phone shell-write rm -f $ExportTmp | Out-Null
    & $Phone shell-write rm -f "$DevTmp/TEST_stu8ag_ui.xml" | Out-Null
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

# ---------------------------------------------------------------------------------------------------------------------
# The projects
# ---------------------------------------------------------------------------------------------------------------------
# A flat dark blue film on the main line, an Invert adjustment layer over all of it, and a title "Hi" in the middle on the
# lane "below". $Look = $true: the title wears the TextLab look "candy" (key "asset:candy", the look asset copied in whole, as
# TitleLook#toJson writes it); $false: no look. The look is pasted in as text (the placeholder below is replaced), so the
# asset's own numbers and lists stay exactly as they are in the file.
# The lane order is the one MotionOrderParityTest#project writes: "below" z 1, "adjustment" z 5, layerOrder "true"
# (schema 15 = FaditorProject.TRUE_LAYER_ORDER_SCHEMA_VERSION). The lane z values are the timeline.layers.layers entries.
function Write-TitleProject([string]$ProjId, [string]$Name, [bool]$Look, [string]$Path) {
    $spine = [ordered]@{ id = 'stu8ag-clip-0000-4000-8000-000000000001'; name = 'film blue'; sourceUri = 'project://TEST_stu8ag_film.mp4'
        inPointMs = 0; outPointMs = $FilmMs; sourceDurationMs = $FilmMs; speedMultiplier = 1.0; audioMuted = $true
        volumeLevel = 1.0; rotationDegrees = 0; flipHorizontal = $false; flipVertical = $false
        cropPreset = 'none'; cropLeft = 0.0; cropTop = 0.0; cropRight = 1.0; cropBottom = 1.0 }
    # AdjustmentLayer#toJson: id, layerId, startMs, durationMs, name, fx (FxStack#toJson: cards [{id, slot}], nextSlot)
    $adj = [ordered]@{ id = $AdjId; layerId = 'adjustment'; startMs = 0; durationMs = $FilmMs; name = 'Adjustment'
        fx = [ordered]@{ cards = @([ordered]@{ id = 'invert'; slot = 0 }); nextSlot = 1 } }
    $title = [ordered]@{ id = $TextId; text = 'Hi'; colorInt = -1
        centerX = 0.5; centerY = 0.5; sizeFraction = 0.12; rotationDeg = 0.0
        layerId = 'below'; startMs = 0; endMs = $FilmMs }
    if ($Look) { $title['textLook'] = '@@LOOK@@' }
    $layers = [ordered]@{ layers = @([ordered]@{ id = 'below'; zIndex = 1 }, [ordered]@{ id = 'adjustment'; zIndex = 5 }) }
    $p = [ordered]@{
        schemaVersion = 15; id = $ProjId; name = $Name; createdAt = 1795889329454; lastModified = 1795889706543
        layerOrder = 'true'
        timeline = [ordered]@{
            clips = @($spine)
            overlayClips = @(); rippleMode = 'ripple'; textOverlays = @($title)
            adjustmentLayers = @($adj)
            layers = $layers
        }
        canvasPreset = 'original'
        exportSettings = [ordered]@{ resolution = 'ORIGINAL'; quality = 'HIGH'; format = 'MP4'; cleanAudio = $false }
    }
    $text = ($p | ConvertTo-Json -Depth 10 -Compress)
    if ($Look) {
        $lookRaw = (Get-Content -LiteralPath $LookFile -Raw).Trim()
        $block = '{"key":"asset:candy","name":"candy","look":' + $lookRaw + ',"light":"sway"}'
        $text = $text.Replace('"@@LOOK@@"', $block)
    }
    [IO.File]::WriteAllText($Path, $text)
}

# One project, start to finish: seed, open, export, pull, cut frames, measure. $Key is 'A' or 'B'.
# Results go into $script:Measured ("<Key>_band_<t>", "<Key>_box_<t>"). Returns $true when it got through.
function Invoke-Case([string]$Key, [string]$ProjId, [string]$Name, [bool]$Look) {
    $json = Join-Path $Work "title_$Key.json"
    Write-TitleProject $ProjId $Name $Look $json
    if (-not (Seed-Project $ProjId $json $MediaFiles)) {
        Add-Result "FAIL setup: the TEST project $Key did not land in the app (details.txt)"; return $false }

    # --- open ----------------------------------------------------------------------------------------------------------
    Write-Temp "before open $Key"
    $nodes = Open-Project $ProjId 6
    if (-not $nodes) { Add-Result "INFO open ${Key}: no screen dump of the editor (open-$ProjId.txt); going on"; Start-Sleep 8 }
    Save-Shot "${Key}_open" | Out-Null
    $script:CrashLines += (Count-Crashes)

    # --- export --------------------------------------------------------------------------------------------------------
    Write-Temp "before export $Key"
    & $Phone key KEYCODE_HOME | Out-Null
    & $Phone shell-write am force-stop $Pkg | Out-Null
    Start-Sleep 3
    & $Phone adb logcat -c | Out-Null
    $exportSw = [Diagnostics.Stopwatch]::StartNew()
    # motion_lane_project_order: the door then asks the export to honour the project's layer order, as the editor's export
    # always does (FaditorEditorActivity puts EXTRA_DEBUG_PROJECT_LANE_ORDER on every export). Without it the door takes the
    # legacy route.
    $so = (& $Phone start $ExportDoor -e project_id $ProjId --ez keep_awake true --ez motion_lane_project_order true 2>&1 | Out-String)
    $scode = $LASTEXITCODE
    Add-Content -LiteralPath (Join-Path $Out "export-start-$Key.txt") -Value $so -Encoding utf8
    if ($scode -ne 0) { Add-Result "FAIL export-${Key}: the export door did not start (export-start-$Key.txt, exit $scode)"; return $false }

    $state = ''
    $elog = ''
    $limit = 240
    while ($exportSw.Elapsed.TotalSeconds -lt $limit) {
        Start-Sleep 5
        $elog = Get-Log
        if ($elog -match 'Export completed') { $state = 'completed'; break }
        if ($elog -match 'Export failed') { $state = 'failed'; break }
        if ($elog -match 'Export cancelled') { $state = 'cancelled'; break }
    }
    $exportSecs = [math]::Round($exportSw.Elapsed.TotalSeconds, 0)
    $elog = Get-Log
    $script:CrashLines += ([regex]::Matches($elog, 'FATAL EXCEPTION')).Count
    $keep = @($elog -split "`n" | Where-Object { $_ -match 'ExportService|ExportManager|StudioVis|TextLab|VisLab look failed' } | ForEach-Object { $_.TrimEnd() })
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
        foreach ($t in @('1.0', '2.5')) {
            $script:Measured["${Key}_band_$t"] = Get-MeanRgb $video $t $CropBand "${Key}_frame_${t}s.png"
            $script:Measured["${Key}_box_$t"]  = Get-MeanRgb $video $t $CropBox ''
            Add-Result "INFO export ${Key}: frame ${t}s mean R,G,B: band $(Fmt-Rgb $script:Measured["${Key}_band_$t"]), title box $(Fmt-Rgb $script:Measured["${Key}_box_$t"]) (${Key}_frame_${t}s.png)"
        }
    }
    else {
        Add-Result "FAIL export-frames-${Key}: there is no exported film to look at"
    }
    return $true
}

# ---------------------------------------------------------------------------------------------------------------------
# Setup
# ---------------------------------------------------------------------------------------------------------------------
if (-not (Get-Command ffmpeg -ErrorAction SilentlyContinue)) { Add-Result 'FAIL setup: ffmpeg missing'; exit 0 }
if (-not (Test-Path -LiteralPath $Phone)) { Add-Result "FAIL setup: phone.ps1 missing at $Phone"; exit 0 }
if (-not (Test-Path -LiteralPath $Apk)) { Add-Result "FAIL setup: APK missing at $Apk"; exit 0 }
if (-not (Test-Path -LiteralPath $LookFile)) { Add-Result "FAIL setup: the look asset is missing at $LookFile"; exit 0 }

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

    # --- 1. the TEST film on the PC and on the phone: flat dark blue, no sound ----------------------------------------------
    New-Item -ItemType Directory -Force $Work | Out-Null
    & ffmpeg -loglevel error -y -f lavfi -i 'color=c=0x142878:s=720x1280:r=30:d=4' -c:v libx264 -pix_fmt yuv420p `
        (Join-Path $Work 'TEST_stu8ag_film.mp4') | Out-Null
    foreach ($m in $MediaFiles) {
        if (-not (Test-Path -LiteralPath (Join-Path $Work $m)) -or (Get-Item -LiteralPath (Join-Path $Work $m)).Length -lt 1000) {
            Add-Result 'FAIL setup: ffmpeg could not make the TEST film'; throw 'STOP' }
    }
    foreach ($m in $MediaFiles) { & $Phone adb push (Join-Path $Work $m) "$DevTmp/$m" | Out-Null }
    $script:Pushed = $true
    $chmodArgs = @('shell-write', 'chmod', '644') + @($MediaFiles | ForEach-Object { "$DevTmp/$_" })
    & $Phone @chmodArgs | Out-Null

    # --- 2. the two projects, one after the other ----------------------------------------------------------------------
    $okA = Invoke-Case 'A' $IdA $NameA $true
    $okB = Invoke-Case 'B' $IdB $NameB $false

    # --- 3. verdicts ---------------------------------------------------------------------------------------------------
    $inv = @(235, 215, 135)      # the film (20,40,120) inverted
    $ctlOk = $true; $keepOk = $true; $drewOk = $false
    $ctlTxt = @(); $keepTxt = @(); $drewTxt = @()
    foreach ($t in @('1.0', '2.5')) {
        $bb = $script:Measured["B_band_$t"]; $ab = $script:Measured["A_band_$t"]
        $bx = $script:Measured["B_box_$t"];  $ax = $script:Measured["A_box_$t"]
        $dInv = Max-Diff $bb $inv
        if ($null -eq $dInv -or $dInv -gt 25) { $ctlOk = $false }
        $ctlTxt += "$t s: B band $(Fmt-Rgb $bb) (largest difference from 235,215,135: $(if ($null -eq $dInv) { 'n/a' } else { $dInv }))"
        $dKeep = Max-Diff $ab $bb
        if ($null -eq $dKeep -or $dKeep -gt 25) { $keepOk = $false }
        $keepTxt += "$t s: A band $(Fmt-Rgb $ab) vs B band $(Fmt-Rgb $bb) (largest difference: $(if ($null -eq $dKeep) { 'n/a' } else { $dKeep }))"
        $dBox = Max-Diff $ax $bx
        if ($null -ne $dBox -and $dBox -gt 10) { $drewOk = $true }
        $drewTxt += "$t s: A box $(Fmt-Rgb $ax) vs B box $(Fmt-Rgb $bx) (largest difference: $(if ($null -eq $dBox) { 'n/a' } else { $dBox }))"
    }
    Add-Verdict 'control-inverts' $ctlOk "the plain title project exports the film inverted under the layer: B's band within 25 per channel of 235,215,135 ($($ctlTxt -join '; '))"
    Add-Verdict 'look-keeps-film' $keepOk "the look title project exports the same inverted film: A's band within 25 per channel of B's band; the bug gave about 255,255,255 ($($keepTxt -join '; '))"
    Add-Verdict 'look-drew' $drewOk "the look was drawn: A's title box differs from B's by more than 10 in some channel at one time at least ($($drewTxt -join '; '))"
    Add-Verdict 'no-crash' ($script:CrashLines -eq 0) 'no crash on the way'

    # --- 4. for a person -----------------------------------------------------------------------------------------------
    Add-Result 'INFO look-export: for a person: A_frame_1.0s.png, A_frame_2.5s.png (candy title over the inverted film: pale yellow ground, no white) and B_frame_1.0s.png, B_frame_2.5s.png (plain title); also A_open and B_open, the editor preview'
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
