param([string]$Out)
# DEVICE: note9
# VOX-3f (queued 2026-12-22): where the Rendering animation sits in the two places nobody has seen on a phone yet:
#   player:  the video player while a quick edit is being made (the picture under "Making it: ...").
#   textlab: TextLab's export box while it makes a video.
# This is a LOOK check: it makes screen recordings and pictures for a person to judge; the only verdicts are whether
# each place was reached. This phone's animations are switched off, so the picture is expected to hold still here
# (it moves on a phone with animations on); the place, size and what is beside it are what to look at.
#   player:  a TEST copy of the 1080p 60 s test clip is put in the app's own shared files folder and opened in the
#            player (the debug build lets adb open it). The quick-edit strip is opened and "Turn right" is tapped,
#            then "Clean my voice"; the screen is recorded for 25 s from just before each tap.
#   textlab: the TextLab debug room is opened with the words TEST_vox3f, Export is tapped, Video is chosen, Export
#            is tapped; the screen is recorded for 25 s from just before that tap.
# From each recording two pictures a second are kept (half size), plus the recording itself.
# Only files with TEST in their name are put on the phone, and only those are removed, one file at a time:
# the recordings (/sdcard/TEST_vox3f_rec_*.mp4), the TEST clip and anything the edits wrote beside it, and the
# TextLab export. What stays: the player's small note of the edits made to the TEST clip (inside the app's own
# data, where the delete guard does not reach). No setting is changed, nothing is uninstalled or cleared, no monkey,
# no rotation.
$ErrorActionPreference = "Continue"
[System.Threading.Thread]::CurrentThread.CurrentCulture = [System.Globalization.CultureInfo]::InvariantCulture
$phone  = "C:\+Projects\JoyCreator\tools\phone.ps1"
$apk    = "C:\Temp\phone-queue\apk\PLACEHOLDER\app-default-arm64-v8a-debug.apk"
$assets = "C:\Temp\phone-queue\assets-stu5e"
$adb    = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
$pkg    = "com.fadcam.beta"
$shared = "/sdcard/Android/data/$pkg/files"
$clip   = "$shared/TEST_vox3f_player.mp4"
New-Item -ItemType Directory -Force $Out | Out-Null
$result = Join-Path $Out "result.txt"
Set-Content -Path $result -Value @() -Encoding utf8
function Add-Result([string]$s) { Add-Content -Path $result -Value $s -Encoding utf8; Write-Host $s }
function Take-Shot([string]$name) { & $phone shot (Join-Path $Out "$name.png") *> $null }
function Tap-At([int]$x, [int]$y) { & $phone tap $x $y | Out-Null }

# The screen as a list of nodes (text, description, middle), read straight over adb. $null when it cannot be read.
function Get-Screen {
    for ($i = 0; $i -lt 3; $i++) {
        $raw = (& $phone adb exec-out uiautomator dump /dev/tty 2>&1 | Out-String)
        $a = $raw.IndexOf('<?xml'); $b = $raw.LastIndexOf('</hierarchy>')
        if ($a -ge 0 -and $b -gt $a) {
            try {
                $x = [xml]($raw.Substring($a, $b + 12 - $a))
                $list = New-Object System.Collections.ArrayList
                foreach ($n in $x.SelectNodes('//node')) {
                    if ($n.bounds -match '\[(\d+),(\d+)\]\[(\d+),(\d+)\]') {
                        $l = [int]$Matches[1]; $t = [int]$Matches[2]; $r = [int]$Matches[3]; $bt = [int]$Matches[4]
                        [void]$list.Add([pscustomobject]@{ Text = "$($n.text)"; Desc = "$($n.'content-desc')"
                            X = [int](($l + $r) / 2); Y = [int](($t + $bt) / 2); T = $t; B = $bt })
                    }
                }
                if ($list.Count -gt 0) { return , @($list.ToArray()) }
            } catch { }
        }
        Start-Sleep -Seconds 2
    }
    return $null
}
# Nodes whose text or description is, or starts with, the words.
function Find-Label($nodes, [string]$words) {
    if (-not $nodes) { return @() }
    return @($nodes | Where-Object { $_.Text -eq $words -or $_.Desc -eq $words -or $_.Text.StartsWith($words) -or $_.Desc.StartsWith($words) })
}
function Save-Labels($nodes, [string]$name) {
    $lines = @($nodes | Where-Object { $_.Text -or $_.Desc } | ForEach-Object { "{0} | {1} | {2},{3}" -f $_.Text, $_.Desc, $_.X, $_.Y })
    Set-Content (Join-Path $Out "$name-labels.txt") $lines -Encoding utf8
}

# The cyan things in the middle of a screenshot, as rows from the top: each with the middle of its cyan pixels.
function Get-CyanBands([string]$png) {
    Add-Type -AssemblyName System.Drawing
    $out = @()
    if (-not (Test-Path -LiteralPath $png)) { return $out }
    $bmp = New-Object System.Drawing.Bitmap $png
    try {
        $rows = @{}
        for ($y = [int]($bmp.Height * 0.08); $y -lt [int]($bmp.Height * 0.86); $y += 4) {
            for ($x = [int]($bmp.Width * 0.1); $x -lt [int]($bmp.Width * 0.9); $x += 4) {
                $c = $bmp.GetPixel($x, $y)
                if ($c.R -lt 110 -and $c.G -gt 160 -and $c.B -gt 180) {
                    if (-not $rows.ContainsKey($y)) { $rows[$y] = New-Object System.Collections.ArrayList }
                    [void]$rows[$y].Add($x)
                }
            }
        }
        $ys = @($rows.Keys | Sort-Object)
        $start = 0
        for ($i = 0; $i -le $ys.Count; $i++) {
            if ($i -eq $ys.Count -or ($i -gt 0 -and $ys[$i] - $ys[$i - 1] -gt 16)) {
                if ($i -gt $start) {
                    $band = $ys[$start..($i - 1)]
                    $xs = @(); foreach ($yy in $band) { $xs += $rows[$yy] }
                    if ($xs.Count -ge 12) {
                        $out += [pscustomobject]@{ Y = [int](($band | Measure-Object -Average).Average); X = [int](($xs | Measure-Object -Average).Average) }
                    }
                }
                $start = $i
            }
        }
    } finally { $bmp.Dispose() }
    return $out
}

# Screen recording, as stu8l-first-title-note9.ps1 does it: a background job through phone.ps1, a TEST name, pulled
# and deleted afterwards.
function Start-Record([string]$tag, [int]$secs) {
    $remote = "/sdcard/TEST_vox3f_rec_$tag.mp4"
    & $phone shell-write rm -f $remote | Out-Null
    return (Start-Job -ScriptBlock { param($p, $c) (& $p adb shell $c 2>&1 | Out-String) } `
        -ArgumentList $phone, "screenrecord --bit-rate 12000000 --time-limit $secs $remote")
}
function Stop-Record($job, [string]$tag, [int]$secs) {
    $remote = "/sdcard/TEST_vox3f_rec_$tag.mp4"
    $local = Join-Path $Out "rec_$tag.mp4"
    $null = Wait-Job $job -Timeout ($secs + 15)
    if ($job.State -eq 'Running') {
        & $phone shell-write 'pkill -2 screenrecord' | Out-Null
        $null = Wait-Job $job -Timeout 10
        if ($job.State -eq 'Running') { Stop-Job $job }
    }
    Receive-Job $job | Out-String | Set-Content (Join-Path $Out "record-$tag.txt") -Encoding utf8
    Remove-Job $job -Force
    Start-Sleep -Seconds 2
    & $phone adb pull $remote $local 2>&1 | Out-Null
    & $phone shell-write rm -f $remote | Out-Null
    if (-not (Test-Path -LiteralPath $local) -or (Get-Item -LiteralPath $local).Length -lt 10000) {
        Add-Result "FAIL record-$tag : the screen recording could not be pulled (record-$tag.txt)"; return
    }
    if (Get-Command ffmpeg -ErrorAction SilentlyContinue) {
        & ffmpeg -loglevel error -y -i $local -vf "fps=2,scale=iw/2:-2" (Join-Path $Out "${tag}_%02d.png") 2>&1 | Out-Null
        $n = @(Get-ChildItem (Join-Path $Out "${tag}_*.png")).Count
        Add-Result "LOOK $tag : rec_$tag.mp4 and $n pictures ${tag}_NN.png (two a second)"
    } else { Add-Result "LOOK $tag : rec_$tag.mp4 (no ffmpeg on this PC for the pictures)" }
}
# Every file on shared storage with vox3f in its name; only TEST ones are ever removed. Read only.
function Find-Ours { @(& $adb -s $ser shell "find /storage/emulated/0 -iname '*vox3f*' -type f 2>/dev/null") | ForEach-Object { "$_".Trim() } | Where-Object { $_ -match 'TEST[ _-]vox3f' } | Sort-Object -Unique }
function Remove-Ours([string]$log) {
    foreach ($f in @(Find-Ours)) {
        Add-Content $log "removing $f"
        & $phone shell-write "rm -f '$f'" *>> $log
    }
}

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
$size = (& $adb -s $ser shell "wm size") -join " "
$W = 1440; $H = 2960
if ($size -match 'Override size: (\d+)x(\d+)') { $W = [int]$Matches[1]; $H = [int]$Matches[2] }
elseif ($size -match 'Physical size: (\d+)x(\d+)') { $W = [int]$Matches[1]; $H = [int]$Matches[2] }
$scale = (& $adb -s $ser shell "settings get global animator_duration_scale") -join " "
Add-Result "INFO screen ${W}x${H}; the phone's animation scale is '$($scale.Trim())' (0 = the picture holds still here)"
$cleanup = Join-Path $Out "cleanup.txt"
Set-Content $cleanup "start" -Encoding utf8

try {
    # ---- the player --------------------------------------------------------------------------------------------
    & $phone adb push "$assets\stu_clip_1080p_60s.mp4" $clip *> (Join-Path $Out "push.txt")
    $there = (& $adb -s $ser shell "ls -l $clip 2>&1") -join " "
    if ($there -notmatch "TEST_vox3f_player") { Add-Result "FAIL player: the TEST clip did not land ($there)" }
    else {
        & $phone adb logcat -c | Out-Null
        & $phone shell-write "am start -n $pkg/com.fadcam.ui.player.PlayerActivity -d file://$clip --es item_display_name TEST_vox3f_player.mp4" *> (Join-Path $Out "player-start.txt")
        Start-Sleep -Seconds 7
        Take-Shot "player_01_open"
        # pause: a tap shows the controls, the big button in the middle pauses (a playing video cannot be read)
        $nodes = $null
        for ($i = 0; $i -lt 3; $i++) {
            $nodes = Get-Screen
            if (@(Find-Label $nodes "Play").Count -gt 0) { break }
            Tap-At ([int]($W / 2)) ([int]($H * 2 / 3)); Start-Sleep -Seconds 1
            Tap-At ([int]($W / 2)) ([int]($H / 2)); Start-Sleep -Seconds 2
        }
        $nodes = Get-Screen
        Save-Labels $nodes "player_paused"
        Take-Shot "player_02_paused"
        $quick = @(Find-Label $nodes "Quick edits")
        if ($quick.Count -eq 0) {
            Tap-At ([int]($W / 2)) ([int]($H * 2 / 3)); Start-Sleep -Seconds 2
            $nodes = Get-Screen; $quick = @(Find-Label $nodes "Quick edits")
        }
        if ($quick.Count -eq 0) { Add-Result "FAIL player: the quick-edits button was not found (player_paused-labels.txt, player_02_paused.png)" }
        else {
            Tap-At $quick[0].X $quick[0].Y; Start-Sleep -Seconds 3
            Take-Shot "player_03_strip"
            foreach ($edit in @("Clean my voice", "Turn right")) {
                $tag = "player_" + ($edit -replace '\s+', '_').ToLower()
                $hit = @()
                for ($i = 0; $i -lt 14; $i++) {
                    $nodes = Get-Screen
                    if (@(Find-Label $nodes "Hide the quick edits").Count -eq 0) {
                        $q = @(Find-Label $nodes "Quick edits")
                        if ($q.Count -gt 0) { Tap-At $q[0].X $q[0].Y; Start-Sleep -Seconds 2; $nodes = Get-Screen }
                    }
                    $hit = @(Find-Label $nodes $edit)
                    if ($hit.Count -gt 0) { break }
                    $row = @(Find-Label $nodes "Delete after here") + @(Find-Label $nodes "Clean my voice") + @(Find-Label $nodes "Hide the quick edits")
                    $y = if ($row.Count -gt 0) { $row[0].Y } else { [int]($H * 0.9) }
                    # a slow, short slide: a quick one flings the row past the button (run 1350)
                    if ($edit -eq "Clean my voice") { & $phone swipe ([int]($W * 0.3)) $y ([int]($W * 0.7)) $y 1500 | Out-Null }
                    else { & $phone swipe ([int]($W * 0.7)) $y ([int]($W * 0.3)) $y 1500 | Out-Null }
                    Start-Sleep -Seconds 2
                }
                if ($hit.Count -eq 0) { Save-Labels $nodes $tag; Add-Result "FAIL $tag : '$edit' was not found on the strip (${tag}-labels.txt)"; continue }
                $job = Start-Record $tag 25
                Start-Sleep -Seconds 3
                Tap-At $hit[0].X $hit[0].Y
                Start-Sleep -Seconds 2
                Take-Shot "${tag}_after_2s"
                Stop-Record $job $tag 25
                $made = (& $adb -s $ser logcat -d -s "PlayerEdits:*" "QuickEditRunner:*") | Select-Object -Last 12
                Set-Content (Join-Path $Out "$tag-log.txt") $made -Encoding utf8
                Add-Result "PASS $tag : tapped '$edit'; the app's own lines are in $tag-log.txt"
                Start-Sleep -Seconds 3
            }
        }
    }
    & $phone shell-write "am force-stop $pkg" | Out-Null
    Start-Sleep -Seconds 2

    # ---- TextLab's export box ----------------------------------------------------------------------------------
    # The room draws all the time, so the screen reader often cannot read it (run 1350). Then the box is worked by
    # what it looks like: the Export button is the lower right corner of the room; in the box the chosen options and
    # its own Export button are the only cyan things, the Type row is the top one and Video is its middle button.
    & $phone shell-write "am start -n $pkg/cc.joycreator.textlab.TextLabDebugActivity --es text TEST_vox3f --ez live false" *> (Join-Path $Out "textlab-start.txt")
    Start-Sleep -Seconds 8
    $nodes = Get-Screen
    Save-Labels $nodes "textlab_open"
    Take-Shot "textlab_01_open"
    $ex = @(Find-Label $nodes "Export this look")
    if ($ex.Count -gt 0) { Tap-At $ex[0].X $ex[0].Y } else { Tap-At ([int]($W * 0.95)) ([int]($H * 0.962)) }
    Start-Sleep -Seconds 3
    Take-Shot "textlab_02_box"
    $nodes = Get-Screen
    Save-Labels $nodes "textlab_box"
    $video = @(Find-Label $nodes "Video")
    $bands = @()
    if ($video.Count -gt 0) { Tap-At $video[0].X $video[0].Y }
    else {
        $bands = @(Get-CyanBands (Join-Path $Out "textlab_02_box.png"))
        Add-Result "INFO textlab: the screen could not be read; cyan rows in the box at y = $(($bands | ForEach-Object { $_.Y }) -join ', ')"
        if ($bands.Count -ge 2) { Tap-At ([int]($W / 2)) $bands[0].Y }
    }
    Start-Sleep -Seconds 2
    Take-Shot "textlab_03_video"
    $nodes = Get-Screen
    $go = @($nodes | Where-Object { $_.Text -eq "Export" } | Sort-Object Y)
    $gx = 0; $gy = 0
    if ($go.Count -gt 0) { $gx = $go[-1].X; $gy = $go[-1].Y }
    else {
        $bands = @(Get-CyanBands (Join-Path $Out "textlab_03_video.png"))
        if ($bands.Count -ge 2) { $gx = $bands[-1].X; $gy = $bands[-1].Y }
    }
    if ($gx -eq 0) { Add-Result "FAIL textlab: the box's Export button was not found (textlab_02_box.png, textlab_03_video.png)" }
    else {
        $job = Start-Record "textlab" 25
        Start-Sleep -Seconds 3
        Tap-At $gx $gy
        Start-Sleep -Seconds 2
        Take-Shot "textlab_04_after_2s"
        Stop-Record $job "textlab" 25
        Add-Result "PASS textlab : tapped the Type row's middle (Video) and the box's Export at $gx,$gy; judge by the pictures"
    }
} catch {
    Add-Result "FAIL run: $($_.Exception.Message)"
} finally {
    & $phone shell-write "am force-stop $pkg" | Out-Null
    & $phone key 3 | Out-Null
    Start-Sleep -Seconds 2
    foreach ($t in @("player_turn_right", "player_clean_my_voice", "textlab")) { & $phone shell-write rm -f "/sdcard/TEST_vox3f_rec_$t.mp4" *>> $cleanup }
    Remove-Ours $cleanup
    $left = @(Find-Ours)
    if ($left.Count -gt 0) { Add-Result "FAIL cleanup: still on the phone: $($left -join '; ') (cleanup.txt)" }
    else { Add-Result "PASS cleanup: the TEST clip, what the edits wrote beside it, the TextLab export and the recordings are gone" }
    Add-Result "INFO left on the phone: the player's small note of the edits made to the TEST clip, inside the app's own data"
}
exit 0
