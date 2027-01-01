param([string]$Out)
# DEVICE: note9 (the question is whether a real phone keeps the sound in step; the cloud emulator keeps nothing in step)
# STALL-MIN: 30
# Row STU-transfade: under a transition the preview plays the second clip's sound beside the film. Is it in step with the playhead and with
# the second clip's own moving picture? A dissolve and a wipe of 4 s, films of 640x360, 320x180 and 1920x1080 made by the test, 10 pictures
# a second. TEST projects only; media volume 0.
#
# Before queueing, from a worktree with the branch checked out (the arm64 app and its test app):
#   .\tools\cloud-build.ps1 run surface/stu-transfade defaultDebugTest
#   set $tree and $apkDir below
#   .\tools\phone-queue-add.ps1 -Script tools\phone-queue\entries\stu-transfade-note9.ps1 -Name NN-stu-transfade -Device note9
# Read result.txt: the INFO lines give, at each look, ms from the playhead: first picture/second picture/second sound/lane's sound.
# The "blend-sound" lines: "made" is how long the picture's thread was held to make the second sound's player; over 16 ms (16000 us) is a
# hitch to mend. "blend-turn" plays a 1080p film of 5 minutes with the second
# sound and without it by turns: "holds" counts how often the picture's thread was held 16 ms or more.
# "blend-sound stops: jumps=" is how often the sound jumped to catch up, or waited for the film, in one blend: 0 is right, each is a short
# silence, and after one the sound may stay up to 500 ms off to the end of that blend. The ms on that line, and "where the blend ends", say how
# far off it was there: behind, that much is left out; ahead, it is silent for that long. Nothing is heard twice. Under about 300 ms is right.
# PASS = the second sound within 300 ms of both. Still for a person: one blend between two films of their own, by ear.
$ErrorActionPreference = "Continue"
$tree = "TREE_PATH"
$apkDir = "APK_DIR"
$ph = "$tree\tools\phone.ps1"
$apk = "$apkDir\app-default-arm64-v8a-debug.apk"
$tapk = "$apkDir\app-default-debug-androidTest.apk"
$pkg = "com.fadcam.beta"
$class = "cc.joycreator.avatar.emu.SoundWalkBlendStepTest,cc.joycreator.avatar.emu.SoundWalkBlendPreviewTest"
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
$o = & $ph adb shell "am instrument -w -r -e class $class $pkg.test/androidx.test.runner.AndroidJUnitRunner"
$o | Set-Content (Join-Path $Out "instrument.txt") -Encoding utf8
$log = & $ph adb logcat -d
$log | Set-Content (Join-Path $Out "logcat.txt") -Encoding utf8
foreach ($l in ($log | Where-Object { $_ -match "AvatarEmu *: (INFO|PASS|FAIL)|PreviewTiming *: blend-sound" })) { Add-Result ("  " + ($l -replace '^.*?(AvatarEmu|PreviewTiming) *: ', '')) }
if (($o -join "`n") -match "OK \(\d+ tests?\)") { Add-Result "PASS in step: the second clip's sound keeps to the playhead and to its picture" }
else { Add-Result "FAIL see the FAIL lines above, or instrument.txt" }
Invoke-Sh "am force-stop $pkg" | Out-Null
& $ph key 3 | Out-Null
exit 0
