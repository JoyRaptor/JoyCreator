param([string]$Out)
# NOT TO BE QUEUED: it saves projects and installs an app. It waits for the mark that keeps a test's project out of the Joy Creator folder.
# DEVICE: note9 (a Joy Creator folder the person chose; the cloud emulator has none)
# STALL-MIN: 15
# Row STU-exportretry: an export whose encoder stops is made once more. Is the first try's half film out of the chosen folder before the
# second begins, and is the folder as it was after both stopped? The test makes its own TEST project and a 5 s film; its encoder stops
# on purpose in both tries, so no film is ever put into the folder. Media volume 0.
# Then a film with holes in its sound whose encoder stops once, in one piece and in parts: every click in its place. The emulator cannot
# join parts (our FFmpeg is an ARM library), so a film in parts after a second try is seen finished only here. Its four TEST films go
# into the chosen folder and are taken out again at once.
#
# Before queueing, from a worktree with the branch checked out (the arm64 app and its test app):
#   .\tools\cloud-build.ps1 run surface/stu-exportretry defaultDebugTest
#   set $tree and $apkDir below
#   .\tools\phone-queue-add.ps1 -Script tools\phone-queue\entries\stu-exportretry-note9.ps1 -Name NN-stu-exportretry -Device note9
# Read result.txt: "at most 1 half film(s) at once" and PASS. "SKIPPED" means no folder is chosen on the phone: nothing was shown.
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
$o = & $ph adb shell "am instrument -w -r -e class com.fadcam.ui.faditor.motion.emu.ExportOnceMoreTest#noHalfFilmStaysInTheChosenFolder $pkg.test/androidx.test.runner.AndroidJUnitRunner"
$o | Set-Content (Join-Path $Out "instrument.txt") -Encoding utf8
$log = & $ph adb logcat -d
$log | Set-Content (Join-Path $Out "logcat.txt") -Encoding utf8
foreach ($l in ($log | Where-Object { $_ -match "once-more" })) { Add-Result ("  " + ($l -replace '^.*?once-more', 'once-more')) }
$said = $o -join "`n"
if ($said -match "SKIPPED") { Add-Result "SKIPPED no Joy Creator folder is chosen on this phone" }
elseif ($said -match "OK \(1 test\)") { Add-Result "PASS no half film stays in the chosen folder" }
else { Add-Result "FAIL see instrument.txt" }

& $ph adb logcat -c | Out-Null
$o = & $ph adb shell "am instrument -w -r -e class com.fadcam.ui.faditor.motion.emu.ExportOnceMoreHolesTest $pkg.test/androidx.test.runner.AndroidJUnitRunner"
$o | Set-Content (Join-Path $Out "instrument-holes.txt") -Encoding utf8
$log = & $ph adb logcat -d
$log | Set-Content (Join-Path $Out "logcat-holes.txt") -Encoding utf8
foreach ($l in ($log | Where-Object { $_ -match "once-more holes" })) { Add-Result ("  " + ($l -replace '^.*?once-more', 'once-more')) }
$said = $o -join "`n"
if ($said -match "SKIPPED") { Add-Result "SKIPPED the film in parts: not an ARM phone" }
elseif ($said -match "OK \(2 tests\)") { Add-Result "PASS a film with sound holes after a second try, in one piece and in parts" }
else { Add-Result "FAIL see instrument-holes.txt" }
Invoke-Sh "am force-stop $pkg" | Out-Null
& $ph key 3 | Out-Null
exit 0
