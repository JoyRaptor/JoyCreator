param([string]$Out)
# DEVICE: note9 (the row asks for this phone's times; an emulator's say little)
# STALL-MIN: 10
# Row STU-savecost: how long one edit holds the screen for its Undo copy and for the save, in a 54-minute film with words and in a
# short one, and which part costs it. The test makes its films in memory: no project is saved or opened, nothing is played.
#
# Before queueing, from a worktree with the branch checked out (the arm64 app and its test app):
#   .\tools\cloud-build.ps1 run surface/stu-savecost defaultDebugTest
#   set $tree and $apkDir below
#   .\tools\phone-queue-add.ps1 -Script tools\phone-queue\entries\stu-savecost-note9.ps1 -Name NN-stu-savecost -Device note9
# Read result.txt: one line for each film. Over 16 ms a picture is missed; over 100 ms a person feels the hitch. PASS only says that
# the times were taken. The debug app is slower than a release.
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
$o = & $ph adb shell "am instrument -w -r -e class com.fadcam.ui.faditor.project.SaveCostPhoneTest $pkg.test/androidx.test.runner.AndroidJUnitRunner"
$o | Set-Content (Join-Path $Out "instrument.txt") -Encoding utf8
$lines = @($o | Where-Object { $_ -match "INSTRUMENTATION_STATUS: savecost=" } | ForEach-Object { $_ -replace '^.*?savecost=', '' })
foreach ($l in $lines) { Add-Result ("  " + $l) }
if (($o -join "`n") -match "OK \(1 test\)" -and $lines -contains "done") { Add-Result "PASS the times were taken" }
else { Add-Result "FAIL see instrument.txt" }
Invoke-Sh "am force-stop $pkg" | Out-Null
& $ph key 3 | Out-Null
exit 0
