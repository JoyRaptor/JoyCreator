param([string]$Out)
# DEVICE: note9 (the question is how fast a real decoder is; the cloud emulator's takes 6 to 7 seconds)
# STALL-MIN: 20
# Row STU-pauseshift: played to its end, how soon does the film's last picture stand? Until then the picture that played last is on the
# screen. The walk makes its own TEST films; media volume 0. What it asks at the film's end is judged too.
#
# Before queueing, from a worktree with the branch checked out (the arm64 app and its test app):
#   .\tools\cloud-build.ps1 run surface/stu-pauseshift defaultDebugTest
#   set $tree and $apkDir below
#   .\tools\phone-queue-add.ps1 -Script tools\phone-queue\entries\stu-filmend-note9.ps1 -Name NN-stu-filmend -Device note9
# Read result.txt: the ENDED lines say how many ms after the film had run out the last picture stood (under 300 is not noticed), the
# MEASURED lines the same for a jump to the end. PASS / FAIL is the walk's own.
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
$o = & $ph adb shell "am instrument -w -r -e class com.fadcam.looks.StateWalkFilmEndTest $pkg.test/androidx.test.runner.AndroidJUnitRunner"
$o | Set-Content (Join-Path $Out "instrument.txt") -Encoding utf8
$log = & $ph adb logcat -d
$log | Set-Content (Join-Path $Out "logcat.txt") -Encoding utf8
foreach ($l in ($log | Where-Object { $_ -match "OwedLook *: (INFO|PASS|FAIL)" })) { Add-Result ("  " + ($l -replace '^.*?OwedLook *: ', '')) }
if (($o -join "`n") -match "OK \(\d+ tests?\)") { Add-Result "PASS the film's end: read the ENDED and MEASURED lines for how soon" }
else { Add-Result "FAIL see the FAIL lines above, or instrument.txt" }
Invoke-Sh "am force-stop $pkg" | Out-Null
& $ph key 3 | Out-Null
exit 0
