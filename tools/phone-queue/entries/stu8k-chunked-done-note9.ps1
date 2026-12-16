param([string]$Out)
# DEVICE: note9
# STALL-MIN: 25
# STU-8k: an export of 12 minutes or longer takes the chunked route. Before this change the app cleaned up its render
# cache BEFORE telling the person the export was done (ExportManager logged "RENDER_CACHE kept ... MB for this project"
# ahead of "ExportService: Export completed: <name>"). Now the clean-up runs AFTER done, so its line must come later.
# One TEST project: a black 360x640 film of 750 s (12.5 min, 10 fps, made on the PC small with -tune stillimage) as a
# single clip, no sound lane, no visualizer. 750 s is above the 720 s chunked threshold. Steps: open it; clear the log;
# export it through the debug export door (waits up to 20 minutes); pull the film from the Joy Creator folder and
# measure its length on the PC. Verdicts: chunked-route (the log shows the chunked route), done-before-prune (the "Export
# completed" line is not later than the "RENDER_CACHE kept" line; FAIL when there is no prune line), export-file (the film
# is 740-760 s long), no crash, cleanup. done-gap is information only: the seconds from the last finishing/progress line
# to "Export completed", and from "Export completed" to the prune line.
# Method as the earlier VisLab look entry (whose helpers this copies): the TEST project is written into the app's own files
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
$Work       = Join-Path $env:TEMP 'TEST_stu8k_work'
$DevTmp     = '/data/local/tmp'
$ProjDir    = 'files/faditor/projects'
$RunTag     = Get-Date -Format 'HHmm'
$Id         = "TEST-stu8k-chunked-$RunTag"
$MediaFiles = @('TEST_stu8k_black.mp4')
$ExportTmp  = "$DevTmp/TEST_stu8k_export.tmp"

New-Item -ItemType Directory -Force $Out | Out-Null
$Res = Join-Path $Out 'result.txt'
$Det = Join-Path $Out 'details.txt'
Set-Content -LiteralPath $Res -Value @() -Encoding utf8
Set-Content -LiteralPath $Det -Value @() -Encoding utf8
$script:ShotN = 0
$script:ScreenW = 0
$script:ScreenH = 0
$script:Pushed = $false
$script:ExportPath = ''
$script:ExportRoot = ''
function Add-Result([string]$s) { Add-Content -LiteralPath $Res -Value $s -Encoding utf8; Write-Host $s }
function Add-Detail([string]$s) { Add-Content -LiteralPath $Det -Value $s -Encoding utf8; Write-Host $s }
function Add-Verdict([string]$Check, [bool]$Ok, [string]$Text) {
    $tag = if ($Ok) { 'PASS' } else { 'FAIL' }
    Add-Result "${tag} ${Check}: $Text"
}

# ---------------------------------------------------------------------------------------------------------------------
# PC side
# ---------------------------------------------------------------------------------------------------------------------
# Every delete on the phone names this entry's own TEST id, checked here.
function Assert-TestId([string]$Id) {
    if ($Id -notmatch '^TEST-stu8k-[a-z]+-\d{4}$') { throw "not one of this entry's TEST ids: '$Id'" }
}

# A logcat threadtime line ("MM-DD HH:MM:SS.mmm ...") as seconds that can be compared; $null when the line has no time.
function Get-LogTime([string]$Line) {
    $m = [regex]::Match($Line, '^\s*(\d\d)-(\d\d)\s+(\d\d):(\d\d):(\d\d)\.(\d{3})')
    if (-not $m.Success) { return $null }
    $g = $m.Groups
    return ([int]$g[1].Value * 31 + [int]$g[2].Value) * 86400.0 + [int]$g[3].Value * 3600.0 + [int]$g[4].Value * 60.0 + [int]$g[5].Value + [int]$g[6].Value / 1000.0
}
function Get-LogStamp([string]$Line) {
    $m = [regex]::Match($Line, '^\s*(\d\d-\d\d\s+\d\d:\d\d:\d\d\.\d{3})')
    if ($m.Success) { return $m.Groups[1].Value } else { return 'no time' }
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
            $f = (& $Phone adb shell "uiautomator dump $DevTmp/TEST_stu8k_ui.xml 2>&1" | Out-String)
            $raw = (& $Phone adb exec-out cat "$DevTmp/TEST_stu8k_ui.xml" 2>&1 | Out-String)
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
    & $Phone adb push $Json "$DevTmp/TEST_stu8k_$ProjId.json" | Out-Null
    $cmd = "run-as $Pkg mkdir -p $d && run-as $Pkg cp $DevTmp/TEST_stu8k_$ProjId.json $d/project.json"
    foreach ($m in $Media) { $cmd += " && run-as $Pkg cp $DevTmp/$m $d/$m" }
    $said = (& $Phone shell-write $cmd 2>&1 | Out-String)
    $ls = (& $Phone adb shell "run-as $Pkg ls $d 2>&1" | Out-String)
    $ok = $ls -match 'project\.json'
    foreach ($m in $Media) { if ($ls -notmatch [regex]::Escape($m)) { $ok = $false } }
    Add-Detail "seed $ProjId : $(($ls -split '\s+' | Where-Object { $_ }) -join ' ')"
    if (-not $ok) { Add-Detail "seed $ProjId did not land; the copy said: '$((($said -replace '\s+', ' ').Trim()))'" }
    return $ok
}

function Remove-TestFiles {
    # ONLY names with TEST in them: the TEST media inside our project folder, our files in /data/local/tmp, and the exported
    # film when its full path has TEST in it. No folder is removed.
    & $Phone key KEYCODE_HOME | Out-Null
    & $Phone shell-write am force-stop $Pkg | Out-Null
    Start-Sleep 2
    Assert-TestId $Id
    $inside = @($MediaFiles | ForEach-Object { "$ProjDir/$Id/$_" }) -join ' '
    & $Phone shell-write "run-as $Pkg rm -f $inside" | Out-Null
    & $Phone shell-write rm -f "$DevTmp/TEST_stu8k_$Id.json" | Out-Null
    foreach ($m in $MediaFiles) { & $Phone shell-write rm -f "$DevTmp/$m" | Out-Null }
    & $Phone shell-write "run-as $Pkg rm -f $ExportTmp" | Out-Null
    & $Phone shell-write rm -f $ExportTmp | Out-Null
    $left = (& $Phone adb shell "run-as $Pkg ls $ProjDir/$Id" 2>$null | Out-String)
    $leftNames = @($left -split '\s+' | Where-Object { $_ -match 'TEST_stu8k_' })
    if ($leftNames.Count -gt 0) { Add-Result "FAIL cleanup: TEST media are still in the project folder ($($leftNames -join ' '))" }
    else { Add-Result "PASS cleanup: the TEST media and the TEST files in /data/local/tmp are gone (the project folder $Id stays: the delete guard refuses folders)" }

    $ep = $script:ExportPath
    if ($ep -and $ep -match 'TEST') {
        if ($ep -match '^/data/') { & $Phone shell-write run-as $Pkg rm -f "`"$ep`"" | Out-Null }
        else { & $Phone shell-write rm -f "`"$ep`"" | Out-Null }
        $chk = ''
        if ($ep -match '^/data/') { $chk = (& $Phone adb shell "run-as $Pkg ls `"$ep`" 2>&1" | Out-String) }
        else { $chk = (& $Phone adb shell "ls `"$ep`" 2>&1" | Out-String) }
        if ($chk -match 'No such file') { Add-Result "PASS cleanup-export: the exported TEST film is removed from the phone ($ep)" }
        else { Add-Result "INFO cleanup-export: the exported TEST film may still be on the phone ($ep)" }
    }
    elseif ($ep) { Add-Result "INFO cleanup-export: the exported file was left (its path has no TEST in it: $ep)" }
    else { Add-Result 'INFO cleanup-export: no exported file to remove' }
    if (Test-Path -LiteralPath $Work) { Remove-Item -LiteralPath $Work -Recurse -Force -ErrorAction SilentlyContinue }
}

# The project: one black clip of 750 s, no sound lane, no visualizer.
function Write-ChunkProject([string]$ProjId, [string]$Path) {
    $clip = [ordered]@{ id = 'stu8k-clip-0000-4000-8000-000000000001'; name = 'film'; sourceUri = 'project://TEST_stu8k_black.mp4'
        inPointMs = 0; outPointMs = 750000; sourceDurationMs = 750000; speedMultiplier = 1.0; audioMuted = $true
        volumeLevel = 1.0; rotationDegrees = 0; flipHorizontal = $false; flipVertical = $false
        cropPreset = 'none'; cropLeft = 0.0; cropTop = 0.0; cropRight = 1.0; cropBottom = 1.0 }
    $p = [ordered]@{
        schemaVersion = 7; id = $ProjId; name = 'TEST stu8k Chunked'; createdAt = 1795889329454; lastModified = 1795889706543
        timeline = [ordered]@{
            clips = @($clip)
            overlayClips = @(); rippleMode = 'ripple'; textOverlays = @()
            audioClips = @()
            waveformOverlays = @()
        }
        canvasPreset = 'original'
        exportSettings = [ordered]@{ resolution = 'ORIGINAL'; quality = 'HIGH'; format = 'MP4'; cleanAudio = $false }
    }
    [IO.File]::WriteAllText($Path, ($p | ConvertTo-Json -Depth 8 -Compress))
}

# ---------------------------------------------------------------------------------------------------------------------
# Setup
# ---------------------------------------------------------------------------------------------------------------------
$ffmpegCmd = Get-Command ffmpeg -ErrorAction SilentlyContinue
if (-not $ffmpegCmd) { Add-Result 'FAIL setup: ffmpeg missing'; exit 0 }
if (-not (Get-Command ffprobe -ErrorAction SilentlyContinue)) { Add-Result 'FAIL setup: ffprobe missing'; exit 0 }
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

    # --- 1. TEST media on the PC and the project on the phone ----------------------------------------------------------
    New-Item -ItemType Directory -Force $Work | Out-Null
    & ffmpeg -loglevel error -y -f lavfi -i 'color=c=black:s=360x640:r=10:d=750' -c:v libx264 -pix_fmt yuv420p -tune stillimage `
        (Join-Path $Work 'TEST_stu8k_black.mp4') | Out-Null
    foreach ($m in $MediaFiles) {
        if (-not (Test-Path -LiteralPath (Join-Path $Work $m)) -or (Get-Item -LiteralPath (Join-Path $Work $m)).Length -lt 1000) {
            Add-Result 'FAIL setup: ffmpeg could not make the TEST film'; throw 'STOP' }
    }
    Add-Detail "TEST film made: $([math]::Round((Get-Item -LiteralPath (Join-Path $Work 'TEST_stu8k_black.mp4')).Length / 1024.0, 0)) KB"
    Write-ChunkProject $Id (Join-Path $Work 'chunked.json')
    foreach ($m in $MediaFiles) { & $Phone adb push (Join-Path $Work $m) "$DevTmp/$m" | Out-Null }
    $script:Pushed = $true
    $chmodArgs = @('shell-write', 'chmod', '644') + @($MediaFiles | ForEach-Object { "$DevTmp/$_" })
    & $Phone @chmodArgs | Out-Null
    if (-not (Seed-Project $Id (Join-Path $Work 'chunked.json') $MediaFiles)) {
        Add-Result 'FAIL setup: the TEST project did not land in the app (details.txt)'; throw 'STOP' }

    # --- 2. open ---------------------------------------------------------------------------------------------------------
    Write-Temp 'before open'
    $nodes = Open-Project $Id 6
    # The export starts through the export door by project id, so the editor's screen dump is not needed; on 12-16 it opened
    # (01_no_editor.png showed it) while the dump kept failing ('null root node'), which stopped the run for nothing.
    if (-not $nodes) { Save-Shot 'no_editor_dump' | Out-Null; Add-Result "INFO open: no screen dump of the editor (open-$Id.txt); the export goes on through the export door" }
    Save-Shot 'open' | Out-Null
    Write-Temp 'after open'

    # --- 3. export (the log is cleared first) --------------------------------------------------------------------------------
    Write-Temp 'before export'
    & $Phone key KEYCODE_HOME | Out-Null
    & $Phone shell-write am force-stop $Pkg | Out-Null
    Start-Sleep 3
    & $Phone adb logcat -c | Out-Null
    $exportSw = [Diagnostics.Stopwatch]::StartNew()
    $so = (& $Phone start $ExportDoor -e project_id $Id --ez keep_awake true 2>&1 | Out-String)
    $scode = $LASTEXITCODE
    Add-Content -LiteralPath (Join-Path $Out 'export-start.txt') -Value $so -Encoding utf8
    if ($scode -ne 0) { Add-Result "FAIL export: the export door did not start (export-start.txt, exit $scode)"; throw 'STOP' }

    $state = ''
    $elog = ''
    $limit = 1200
    while ($exportSw.Elapsed.TotalSeconds -lt $limit) {
        Start-Sleep 10
        $elog = Get-Log
        Write-Host "export running, $([math]::Round($exportSw.Elapsed.TotalSeconds, 0)) s"
        if ($elog -match 'Export completed') { $state = 'completed'; break }
        if ($elog -match 'Export failed') { $state = 'failed'; break }
        if ($elog -match 'Export cancelled') { $state = 'cancelled'; break }
    }
    $exportSecs = [math]::Round($exportSw.Elapsed.TotalSeconds, 0)
    if ($state -eq 'completed') {
        # The prune now runs after done: give its line up to 60 s to appear before the log is read for good.
        $pw = [Diagnostics.Stopwatch]::StartNew()
        while ($pw.Elapsed.TotalSeconds -lt 60) {
            $elog = Get-Log
            if ($elog -match 'RENDER_CACHE kept') { break }
            Start-Sleep 5
        }
    }
    $elog = Get-Log
    $keep = @($elog -split "`n" | Where-Object { $_ -match 'ExportService|ExportManager' } | ForEach-Object { $_.TrimEnd() })
    [IO.File]::WriteAllText((Join-Path $Out 'export-log.txt'), ($keep -join "`r`n"))
    [IO.File]::WriteAllText((Join-Path $Out 'export-logcat-full.txt'), $elog)
    Write-Temp 'after export'
    Save-Shot 'after_export' | Out-Null
    if ($state -eq 'completed') { Add-Result "INFO export-time: the export ran $exportSecs s from start to completed" }
    elseif ($state -eq '') { Add-Result "FAIL export: no end line in $limit s (export-log.txt)" }
    else { Add-Result "FAIL export: the export $state (export-log.txt)" }

    # --- 4. pull the film --------------------------------------------------------------------------------------------------
    $video = Join-Path $Out 'export.mp4'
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
        $script:ExportPath = $path
        Add-Result "INFO export-path: the app says the export completed: $path"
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
    }

    # --- 5. verdicts from the log ----------------------------------------------------------------------------------------------
    $lines = @($elog -split "`n" | ForEach-Object { $_.TrimEnd() })

    $routeLine = $lines | Where-Object { $_ -match 'ExportManager' -and $_ -match 'CHUNK|Chunked|chunk 1|RENDER_CACHE' } | Select-Object -First 1
    if ($routeLine) { Add-Verdict 'chunked-route' $true "the log shows the chunked route: $routeLine" }
    else { Add-Verdict 'chunked-route' $false 'no CHUNK / Chunked / chunk 1 / RENDER_CACHE line from ExportManager in the log (export-logcat-full.txt)' }

    $doneLine = $lines | Where-Object { $_ -match 'ExportService' -and $_ -match 'Export completed:' } | Select-Object -First 1
    $pruneLine = $lines | Where-Object { $_ -match 'RENDER_CACHE kept' } | Select-Object -First 1
    $tDone = $null; $tPrune = $null
    if ($doneLine) { $tDone = Get-LogTime $doneLine }
    if ($pruneLine) { $tPrune = Get-LogTime $pruneLine }
    if ($doneLine) { Add-Result "INFO done-line [$(Get-LogStamp $doneLine)]: $doneLine" }
    if ($pruneLine) { Add-Result "INFO prune-line [$(Get-LogStamp $pruneLine)]: $pruneLine" }
    if (-not $doneLine) { Add-Verdict 'done-before-prune' $false 'no "Export completed:" line from ExportService in the log' }
    elseif (-not $pruneLine) { Add-Verdict 'done-before-prune' $false 'no prune line (no "RENDER_CACHE kept" in the log)' }
    elseif ($null -eq $tDone -or $null -eq $tPrune) { Add-Verdict 'done-before-prune' $false 'a time stamp could not be read from the done or prune line' }
    else {
        $ok = ($tDone -le $tPrune)
        $gap = [math]::Round($tPrune - $tDone, 3)
        Add-Verdict 'done-before-prune' $ok "Export completed [$(Get-LogStamp $doneLine)] is $(if ($ok) { 'not later than' } else { 'LATER than' }) RENDER_CACHE kept [$(Get-LogStamp $pruneLine)] (prune - done = $gap s)"
    }

    # INFO only: how long the person waited after the last finishing/progress line, and how long the prune took after done.
    if ($tDone -ne $null) {
        $last = $null; $tLast = $null
        foreach ($l in $lines) {
            if ($l -notmatch 'ExportService|ExportManager') { continue }
            if ($l -match 'Export completed|RENDER_CACHE kept') { continue }
            if ($l -notmatch 'finish|finaliz|progress|mux|%') { continue }
            $t = Get-LogTime $l
            if ($null -ne $t -and $t -le $tDone) { $last = $l; $tLast = $t }
        }
        if ($last) { Add-Result "INFO done-gap: last finishing/progress line to Export completed: $([math]::Round($tDone - $tLast, 3)) s (last line [$(Get-LogStamp $last)]: $last)" }
        else { Add-Result 'INFO done-gap: no finishing/progress line before Export completed to measure from' }
        if ($tPrune -ne $null) { Add-Result "INFO done-gap: Export completed to RENDER_CACHE kept: $([math]::Round($tPrune - $tDone, 3)) s" }
        else { Add-Result 'INFO done-gap: no prune line to measure to' }
    }
    else { Add-Result 'INFO done-gap: no Export completed line, nothing to measure' }

    # --- 6. the film, on the PC ------------------------------------------------------------------------------------------------
    if (Test-Path -LiteralPath $video) {
        $dur = (& ffprobe -v error -show_entries format=duration -of csv=p=0 $video 2>&1 | Out-String).Trim()
        $secs = 0.0
        if ([double]::TryParse($dur, [System.Globalization.NumberStyles]::Float, [System.Globalization.CultureInfo]::InvariantCulture, [ref]$secs)) {
            $okLen = ($secs -ge 740 -and $secs -le 760)
            Add-Verdict 'export-file' $okLen "the pulled film is $([math]::Round($secs, 1)) s long ($([math]::Round((Get-Item -LiteralPath $video).Length / 1024.0, 0)) KB), expected 740-760 s"
        }
        else { Add-Verdict 'export-file' $false "ffprobe could not read the length of export.mp4 (said: '$dur')" }
    }
    else { Add-Verdict 'export-file' $false 'the exported film could not be pulled (no export.mp4)' }

    # --- 7. no crash -------------------------------------------------------------------------------------------------------------
    $n = ([regex]::Matches($elog, 'FATAL EXCEPTION')).Count
    Add-Verdict 'no-crash-export' ($n -eq 0) 'no crash on the way'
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
