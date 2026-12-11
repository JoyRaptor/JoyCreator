param([string]$Out)
# W1-P057 SpriteLab: animated preview per clip (spritelab-bench worker, 2026-12-10). Any device (pending-any\).
# The debug-only SpriteLabBenchActivity makes a TEST project "TEST SpriteLab clip previews (agent)" with one made 4 x 2
# sheet and three clips that move differently (walk 3 frames, jump 5 frames ping-pong, blink 2 frames), opens SpriteLab
# on it, presses the Clips section and the first clip as a finger would, and logs where every clip preview is on screen
# (each clip's chip on the shelf and the picked clip's big preview) and where three still controls are.
# The script then takes pairs of screenshots about 0.3 s apart (on the device, one shell call) and compares those places:
# PASS when every clip preview changes between the shots of at least one pair (it moves) while the still controls never
# change (the comparison is not just noise). The TEST project is left in place for deleting by hand.
$ErrorActionPreference = "Continue"
$phone = "C:\+Projects\JoyCreator\tools\phone.ps1"
$apk   = "__APK__"
$adb   = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
$pkg   = "com.fadcam.beta"
$bench = "$pkg/com.fadcam.ui.faditor.sprite.SpriteLabBenchActivity"
New-Item -ItemType Directory -Force $Out | Out-Null
$result = Join-Path $Out "result.txt"
Set-Content -Path $result -Value @() -Encoding utf8
function Add-Result([string]$s) { Add-Content -Path $result -Value $s -Encoding utf8 }
function Write-Temp([string]$tag) {
    $b = (& $adb -s $ser shell "dumpsys battery | grep temperature") -join " "
    $c = (& $adb -s $ser shell "cat /sys/class/thermal/thermal_zone0/temp 2>/dev/null") -join " "
    Add-Content (Join-Path $Out "temperatures.txt") ("{0} {1} battery[{2}] chip0[{3}]" -f (Get-Date -Format "HH:mm:ss"), $tag, $b.Trim(), $c.Trim())
}
Add-Type -AssemblyName System.Drawing

# Share of a region's sampled pixels that differ clearly between two screenshots (0..1).
function Get-RegionChange([string]$pa, [string]$pb, [int[]]$box) {
    $a = New-Object System.Drawing.Bitmap $pa
    $b = New-Object System.Drawing.Bitmap $pb
    try {
        $x0 = [math]::Max(0, $box[0] + 2); $y0 = [math]::Max(0, $box[1] + 2)
        $x1 = [math]::Min($a.Width - 1, $box[2] - 3); $y1 = [math]::Min($a.Height - 1, $box[3] - 3)
        if ($x1 -le $x0 -or $y1 -le $y0) { return -1 }
        $n = 0; $d = 0
        for ($y = $y0; $y -le $y1; $y += 3) {
            for ($x = $x0; $x -le $x1; $x += 3) {
                $p = $a.GetPixel($x, $y); $q = $b.GetPixel($x, $y)
                $n++
                if (([math]::Abs($p.R - $q.R) + [math]::Abs($p.G - $q.G) + [math]::Abs($p.B - $q.B)) -gt 40) { $d++ }
            }
        }
        if ($n -eq 0) { return -1 }
        return $d / $n
    } finally { $a.Dispose(); $b.Dispose() }
}

& $phone holds *> (Join-Path $Out "holds.txt")
if ($LASTEXITCODE -ne 0) { Add-Result "FAIL setup: the queue does not hold the phone (holds.txt)"; exit 0 }
$ser = "$(& $phone serial | Select-Object -Last 1)".Trim()
if (-not $ser -or $ser -match "not-attached") { Add-Result "FAIL setup: device not attached"; exit 0 }
if (-not (Test-Path $apk)) { Add-Result "FAIL setup: APK missing $apk"; exit 0 }
$focus = (& $adb -s $ser shell "dumpsys window | grep mCurrentFocus") -join " "
if ($focus -match "com\.google|gms|permissioncontroller|systemui") { Add-Result "FAIL setup: a system or account window has focus; nothing touched"; exit 0 }
& $phone key 3 | Out-Null
Start-Sleep 2
& $phone install $apk *> (Join-Path $Out "install-app.txt")
if (-not ((Get-Content (Join-Path $Out "install-app.txt") -Raw) -match "Success")) { Add-Result "FAIL setup: install did not report Success"; exit 0 }
Add-Result "PASS install"
$since = "$(& $adb -s $ser shell "date +'%m-%d %H:%M:%S.000'")".Trim()
Write-Temp "start"

$token = "p057-" + (Get-Date -Format "MMddHHmmss")
& $phone shell-write "am start --activity-multiple-task -n $bench --es mode clips --es run $token" *>> (Join-Path $Out "start.txt")
$lines = @()
$done = $false
for ($i = 0; $i -lt 60; $i++) {
    Start-Sleep 1
    $lines = @(& $adb -s $ser logcat -d -s SpriteLabBench:* | Where-Object { $_ -match "run=$token\b" })
    if ($lines | Where-Object { $_ -match "done mode=clips" }) { $done = $true; break }
}
$lines | Set-Content (Join-Path $Out "bench-log.txt")
if (-not $done) { Add-Result "FAIL bench: no 'done mode=clips' within 60 s (bench-log.txt)" }
$made = $lines | Where-Object { $_ -match "made project=" } | Select-Object -Last 1
if ($made) { Add-Result ("LOOK " + ($made -replace '^.*SpriteLabBench\s*:\s*', '').Trim()) }

# Screen size and window offset, then the regions.
$scr = $lines | Where-Object { $_ -match "screen=(\d+)x(\d+) window=(-?\d+),(-?\d+)" } | Select-Object -Last 1
$sw = 0; $sh = 0; $wx = 0; $wy = 0
if ($scr -and $scr -match "screen=(\d+)x(\d+) window=(-?\d+),(-?\d+)") { $sw = [int]$Matches[1]; $sh = [int]$Matches[2]; $wx = [int]$Matches[3]; $wy = [int]$Matches[4] }
$regions = @()
foreach ($l in $lines) {
    if ($l -match "region kind=(moving|still) name=(\S+) rect=(\S+)") {
        $regions += [pscustomobject]@{ kind = $Matches[1]; name = $Matches[2]; rect = $Matches[3] }
    }
}
$moving = @($regions | Where-Object { $_.kind -eq "moving" })
$still = @($regions | Where-Object { $_.kind -eq "still" })
$chips = @($moving | Where-Object { $_.name -like "chip*" })
$bigs = @($moving | Where-Object { $_.name -like "big*" })
if ($chips.Count -ge 2) { Add-Result "PASS SpriteLab shows $($chips.Count) clip chips on the Clips shelf" }
else { Add-Result "FAIL SpriteLab shows $($chips.Count) clip chips on the Clips shelf (the TEST sheet has 3 clips)" }
if ($bigs.Count -ge 1) { Add-Result "PASS the picked clip has its big preview" } else { Add-Result "FAIL no big preview for the picked clip" }
if ($still.Count -lt 1) { Add-Result "FAIL no still control found to check the comparison against" }

# Pairs of screenshots about 0.3 s apart, taken on the device in one call (two pulls from the PC would be seconds apart).
$pairs = @()
for ($k = 1; $k -le 3; $k++) {
    & $phone shell-write "screencap -p /sdcard/TEST_sl57a.png; sleep 0.3; screencap -p /sdcard/TEST_sl57b.png" | Out-Null
    $pa = Join-Path $Out "pair$k-a.png"; $pb = Join-Path $Out "pair$k-b.png"
    & $adb -s $ser pull /sdcard/TEST_sl57a.png $pa | Out-Null
    & $adb -s $ser pull /sdcard/TEST_sl57b.png $pb | Out-Null
    & $phone shell-write "rm -f /sdcard/TEST_sl57a.png /sdcard/TEST_sl57b.png" | Out-Null
    if ((Test-Path $pa) -and (Test-Path $pb)) { $pairs += ,@($pa, $pb) }
    Start-Sleep -Milliseconds 700
}
if ($pairs.Count -lt 1) { Add-Result "FAIL no screenshot pairs came back" }
$f = (& $adb -s $ser shell "dumpsys window | grep mCurrentFocus") -join " "
Add-Content (Join-Path $Out "focus.txt") $f
if ($f -notmatch "SpriteSheetEditorActivity") { Add-Result "FAIL SpriteLab was not in front for the screenshots (focus.txt)" }

if ($pairs.Count -ge 1 -and $sw -gt 0) {
    $img = New-Object System.Drawing.Bitmap $pairs[0][0]
    $iw = $img.Width; $ih = $img.Height; $img.Dispose()
    $sx = $iw / $sw; $sy = $ih / $sh
    Add-Content (Join-Path $Out "regions.txt") "screen ${sw}x${sh} window +$wx,+$wy png ${iw}x${ih} scale $sx,$sy"
    foreach ($rg in $regions) {
        if ($rg.rect -eq "hidden") { Add-Result "FAIL $($rg.name): off screen (bench-log.txt)"; continue }
        $p = $rg.rect -split ","
        $box = @([int](([int]$p[0] + $wx) * $sx), [int](([int]$p[1] + $wy) * $sy), [int](([int]$p[2] + $wx) * $sx), [int](([int]$p[3] + $wy) * $sy))
        $changes = @()
        foreach ($pr in $pairs) { $changes += (Get-RegionChange $pr[0] $pr[1] $box) }
        $txt = ($changes | ForEach-Object { "{0:P1}" -f $_ }) -join " / "
        Add-Content (Join-Path $Out "regions.txt") "$($rg.kind) $($rg.name) box=$($box -join ',') changed=$txt"
        $max = ($changes | Measure-Object -Maximum).Maximum
        if ($rg.kind -eq "moving") {
            if ($max -ge 0.02) { Add-Result "PASS clip preview $($rg.name) moves: up to $("{0:P1}" -f $max) of it changed between shots ~0.3 s apart ($txt)" }
            else { Add-Result "FAIL clip preview $($rg.name) did not move: $txt of it changed between shots ~0.3 s apart (regions.txt, pair*.png)" }
        } else {
            if ($max -ge 0 -and $max -le 0.005) { Add-Result "PASS still control $($rg.name) stayed still ($txt): the comparison is not noise" }
            else { Add-Result "FAIL still control $($rg.name) changed ($txt): the comparison cannot be trusted (regions.txt)" }
        }
    }
} elseif ($sw -eq 0) { Add-Result "FAIL bench did not log the screen size" }

$ticks = $lines | Where-Object { $_ -match "ticks " } | Select-Object -Last 1
if ($ticks) { Add-Result ("LOOK previews' own clocks 0.3 s apart (supporting, not the PASS): " + ($ticks -replace '^.*SpriteLabBench\s*:\s*', '').Trim()) }
Add-Result "LOOK SpriteLab Clips shelf with the first clip picked: pair1-a.png (chips and big preview should show different frames in pair1-b.png)"
Add-Result "LOOK the TEST project 'TEST SpriteLab clip previews (agent)' stays on the phone for deleting by hand"

$log = @(& $adb -s $ser logcat -d -T "$since")
$log | Set-Content (Join-Path $Out "logcat.txt")
Write-Temp "end"
if ($log | Where-Object { $_ -match "FATAL EXCEPTION" }) { Add-Result "FAIL a crash in the log" } else { Add-Result "PASS no crash" }
if ($log | Where-Object { $_ -match "ANR in com\.fadcam" }) { Add-Result "FAIL an ANR in the log" } else { Add-Result "PASS no ANR" }
& $phone key 3 | Out-Null
exit 0
