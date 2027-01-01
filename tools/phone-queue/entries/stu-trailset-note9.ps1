param([string]$Out)
# DEVICE: note9 (a real phone draws the trail at full speed; the cloud emulator is slowed for it and still drops frames)
# STALL-MIN: 25
# Row STU-trailset: a long motion trail on filmed video looks the same in the playing preview and in the exported film: a plain clip, a
# cropped one, one in its loop and one playing backwards. The test films its own block, opens its own projects in the editor and
# deletes them after. Here every picture is judged, however few earlier frames its trail reached. Media volume 0.
#
# Before queueing, from a worktree with the branch checked out (the arm64 app and its test app):
#   .\tools\cloud-build.ps1 run surface/stu-trailwarm defaultDebugTest
#   set $tree and $apkDir below
#   .\tools\phone-queue-add.ps1 -Script tools\phone-queue\entries\stu-trailset-note9.ps1 -Name NN-stu-trailset -Device note9
# Read result.txt: one line for each picture, with the frames reached and the difference (under 3 % passes). The pictures are in pictures.tar.
$ErrorActionPreference = "Continue"
$tree = "TREE_PATH"
$apkDir = "APK_DIR"
$ph = "$tree\tools\phone.ps1"
$apk = "$apkDir\app-default-arm64-v8a-debug.apk"
$tapk = "$apkDir\app-default-debug-androidTest.apk"
$pkg = "com.fadcam.beta"
New-Item -ItemType Directory -Force $Out | Out-Null
$result = Join-Path $Out "result.txt"
Set-Content -Path $result -Value @() -Encoding utf8
function Add-Result([string]$s) { Add-Content -Path $result -Value $s -Encoding utf8 }
function Invoke-Sh([string]$c) { & $ph adb shell $c }

& $ph holds | Out-Null
if ($LASTEXITCODE -ne 0) { Add-Result "FAIL setup: not holding the phone"; exit 0 }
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
$emu = "com.fadcam.ui.faditor.motion.emu"
$o = & $ph adb shell "am instrument -w -r -e class $emu.MotionFootageTrailTest,$emu.MotionFootageTrailKindsTest $pkg.test/androidx.test.runner.AndroidJUnitRunner"
$o | Set-Content (Join-Path $Out "instrument.txt") -Encoding utf8
$log = & $ph adb logcat -d
$log | Set-Content (Join-Path $Out "logcat.txt") -Encoding utf8
foreach ($l in ($log | Where-Object { $_ -match "footage-trail" })) { Add-Result ("  " + ($l -replace '^.*?footage-trail', 'footage-trail')) }
# The pictures are in the app's own folder: packed through the app, fetched, and the packed copy taken off the phone again.
Invoke-Sh "run-as $pkg tar -C files/motion-emu -cf - footage-trail footage-trail-crop footage-trail-loop footage-trail-pingpong > /data/local/tmp/stu-trailset.tar" | Out-Null
& $ph adb pull /data/local/tmp/stu-trailset.tar (Join-Path $Out "pictures.tar") *> (Join-Path $Out "pull.txt")
Invoke-Sh "rm -f /data/local/tmp/stu-trailset.tar" | Out-Null
$said = $o -join "`n"
if ($said -match "SKIPPED") { Add-Result "FAIL a case was left out, see instrument.txt" }
elseif ($said -match "OK \(6 tests\)") { Add-Result "PASS the preview draws the exported trail" }
else { Add-Result "FAIL see instrument.txt" }
Invoke-Sh "am force-stop $pkg" | Out-Null
& $ph key 3 | Out-Null
exit 0
