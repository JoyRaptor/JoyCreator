param([string]$Out)
# DEVICE: note9 (the question is what a real decoder does; the cloud emulator's loses four pictures at the start of every piece)
# STALL-MIN: 30
# Row STU-framewrong: does a film exported on a phone have every picture round a cut? Two clips, 2.5 s of film A and 2 s of film B at 30 a
# second: 135 pictures due, 75 to 134 being B 0 to 59. The test makes its own two films, exports them with a bare Media3 and with Studio, and
# saves two single frames near B's start. The films are pulled and counted on this PC with ffprobe. A TEST project only; media volume 0.
#
# Before queueing, from a worktree with the branch checked out (the arm64 app and its test app):
#   .\tools\cloud-build.ps1 run surface/stu-framewrong defaultDebugTest
#   set $tree and $apkDir below; put ffprobe on the PATH or set $ffprobe
#   .\tools\phone-queue-add.ps1 -Script tools\phone-queue\entries\stu-framewrong-note9.ps1 -Name NN-stu-framewrong -Device note9
# Read result.txt: "PASS whole" = the loss is the emulator's. "FAIL" names the missing pictures of each film; what "bare" loses too is
# not Studio's own. What the single frames were taken from is in the INFO lines and in single-*-small.mp4.
# WAITS counts how often an export stood still for pictures its decoder never handed over ("Forcing EOS" in the log), and for how long.
# A count above 0 means that the phone's decoder loses pictures too, and that every person's export waits those seconds for nothing.
$ErrorActionPreference = "Continue"
$tree = "TREE_PATH"
$apkDir = "APK_DIR"
$ffprobe = "ffprobe"
$ph = "$tree\tools\phone.ps1"
$apk = "$apkDir\app-default-arm64-v8a-debug.apk"
$tapk = "$apkDir\app-default-debug-androidTest.apk"
$pkg = "com.fadcam.beta"
$class = "com.fadcam.looks.StateWalkFilmCutTest"
$pics = "files/avatar-emu/owed-looks/walk-film-cut"
New-Item -ItemType Directory -Force $Out | Out-Null
$result = Join-Path $Out "result.txt"
Set-Content -Path $result -Value @() -Encoding utf8
function Add-Result([string]$s) { Add-Content -Path $result -Value $s -Encoding utf8 }
function Invoke-Sh([string]$c) { & $ph adb shell $c }

& $ph holds | Out-Null
if ($LASTEXITCODE -ne 0) { Add-Result "FAIL setup: not holding the phone"; exit 0 }
if (-not (Get-Command $ffprobe -ErrorAction SilentlyContinue)) { Add-Result "FAIL setup: no ffprobe"; exit 0 }
$focus = (Invoke-Sh "dumpsys window | grep mCurrentFocus") -join " "
if ($focus -match "com\.google|gms|permissioncontroller|systemui|JoyBrush|joybrush") { Add-Result "FAIL setup: $focus is in front; nothing touched"; exit 0 }
& $ph key 3 | Out-Null
& $ph install $apk *> (Join-Path $Out "install-app.txt")
& $ph adb install -r -t $tapk *> (Join-Path $Out "install-test.txt")
foreach ($p in @(@($pkg, $apk), @("$pkg.test", $tapk))) {
    $want = (Get-FileHash -LiteralPath $p[1] -Algorithm SHA256).Hash.ToLower()
    $said = (Invoke-Sh "pm path $($p[0])" | Out-String)
    $path = if ($said -match 'package:(\S+base\.apk)') { $Matches[1] } else { "" }
    $have = if ($path) { ((Invoke-Sh "sha256sum $path" | Out-String).Trim() -split '\s+')[0].ToLower() } else { "" }
    if ($have -ne $want) { Add-Result "FAIL setup: $($p[0]) on the phone is not the queued build; not run"; exit 0 }
}
Invoke-Sh "cmd media_session volume --stream 3 --set 0" | Out-Null
& $ph adb logcat -c | Out-Null
$o = & $ph adb shell "am instrument -w -r -e class $class $pkg.test/androidx.test.runner.AndroidJUnitRunner"
$o | Set-Content (Join-Path $Out "instrument.txt") -Encoding utf8
$log = & $ph adb logcat -d
$log | Set-Content (Join-Path $Out "logcat.txt") -Encoding utf8
foreach ($l in ($log | Where-Object { $_ -match "OwedLook *: (INFO|PASS|FAIL)" })) { Add-Result ("  " + ($l -replace '^.*?OwedLook *: ', '')) }
$waits = @($log | ForEach-Object { if ("$_" -match "Forcing EOS after missing (\d+) frames for (\d+) ms") { [int]$Matches[2] } })
Add-Result ("WAITS {0}, together {1} s, for pictures the decoder never handed over (0 is right)" -f $waits.Count, (($waits | Measure-Object -Sum).Sum / 1000))

$bad = 0; $read = 0
foreach ($f in (Invoke-Sh "run-as $pkg ls $pics")) {
    $f = "$f".Trim(); if ($f -notmatch '^[\w.-]+\.mp4$') { continue }
    $to = Join-Path $Out $f
    try { [IO.File]::WriteAllBytes($to, [Convert]::FromBase64String(((Invoke-Sh "run-as $pkg base64 $pics/$f") -join ""))) }
    catch { Add-Result "INFO $f not read"; continue }
    if ($f -like "*-small.mp4") { continue }   # what a single frame was taken from: short, and black before the clip
    $all = if ($f -match '^own-|whole') { 120 } else { 135 }
    $n = @(& $ffprobe -v error -select_streams v:0 -show_entries frame=best_effort_timestamp_time -of csv=p=0 $to |
        ForEach-Object { [int][math]::Round([double]::Parse("$_".Trim().Trim(','), [Globalization.CultureInfo]::InvariantCulture) * 30) })
    $gone = @(0..($all - 1) | Where-Object { $n -notcontains $_ })
    $ok = $n.Count -eq $all -and $gone.Count -eq 0
    if (-not $ok) { $bad++ }
    if ($f -like "studio-*") { $read++ }
    Add-Result ("COUNT ${f}: $($n.Count) of $all pictures" + $(if ($gone.Count) { ", missing " + ($gone -join " ") } else { "" }))
}
if ($read -eq 0) { Add-Result "FAIL no film of Studio's was read (instrument.txt)" }
elseif ($bad) { Add-Result "FAIL $bad films lack pictures: see COUNT" }
elseif (($o -join "`n") -notmatch "OK \(\d+ tests?\)") { Add-Result "FAIL every film has its pictures, but the test found something else (instrument.txt)" }
else { Add-Result "PASS whole: every film has every picture, and the single frames are the right ones" }
Invoke-Sh "am force-stop $pkg" | Out-Null
& $ph key 3 | Out-Null
exit 0
