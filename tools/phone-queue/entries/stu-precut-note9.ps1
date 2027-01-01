param([string]$Out)
# DEVICE: note9 (the app's FFmpeg 6.0 is an ARM library; the cloud emulator cannot run it)
# STALL-MIN: 10
# Row STU-precut, NUMBER 1 of its sitting: what the app's own FFmpeg makes of the command it cut clips out of large films with until
# 2027-01-01. Clips at 5, 11, 20 and 50 s from two small TEST films of the test's own: size, length, first and last sound. About a minute,
# no screen, no sound; its files lie in the app's own cache and are deleted at the end. Nothing of the person's is opened.
#
# Before queueing, from a worktree with the branch checked out (the arm64 app and its test app):
#   .\tools\cloud-build.ps1 run surface/stu-precut-note9 defaultDebugTest
#   set $tree and $apkDir below
#   .\tools\phone-queue-add.ps1 -Script tools\phone-queue\entries\stu-precut-note9.ps1 -Name NN-stu-precut -Device note9
# Read result.txt: eight lines "clip ... missing at the clip's end". The clips at 5 s miss nothing. On a PC those at 11 s miss a second.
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
& $ph adb logcat -c | Out-Null
$o = & $ph adb shell "am instrument -w -r -e class cc.joycreator.avatar.emu.PreCutPhoneTest#oldCommand $pkg.test/androidx.test.runner.AndroidJUnitRunner"
$o | Set-Content (Join-Path $Out "instrument.txt") -Encoding utf8
$log = & $ph adb logcat -d -s precut-phone
$log | Set-Content (Join-Path $Out "logcat.txt") -Encoding utf8
$lines = @($log | Where-Object { $_ -match "precut-phone" })
foreach ($l in $lines) { Add-Result ("  " + ($l -replace '^.*?precut-phone\s*:\s*', '')) }
$said = $o -join "`n"
if ($said -match "SKIPPED") { Add-Result "SKIPPED this is no ARM phone" }
elseif ($said -match "OK \(1 test\)" -and ($lines -match "DONE")) { Add-Result "PASS it was measured; the lines above are the answer" }
else { Add-Result "FAIL see instrument.txt" }
Invoke-Sh "am force-stop $pkg" | Out-Null
& $ph key 3 | Out-Null
exit 0
