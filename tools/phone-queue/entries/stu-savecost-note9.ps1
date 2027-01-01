param([string]$Out)
# DEVICE: note9 (the row asks for this phone's times; an emulator's say little)
# STALL-MIN: 10
# Row STU-savecost: how long one edit holds the screen for its Undo copy and for the save, in a 54-minute film with words and in a
# short one, and which part costs it. The films are made in memory. The times are of the save code in the app that is there.
# The app on the phone stays as it is: only the test part is installed, and taken off again at the end. It fits any app
# there with our key and the classes it needs; which build that is does not matter, and is printed. Nothing is written into the Joy Creator folder: no project is saved or opened.
# Starting a test stops the app on the phone for a moment. So this does not run while an export, a recording or Portal is at work there.
#
# Before queueing, from a worktree with the branch checked out (only the test part of the build is used):
#   .\tools\cloud-build.ps1 run surface/stu-filmparts-note9 defaultDebugTest
#   set $tree and $apkDir below
#   .\tools\phone-queue-add.ps1 -Script tools\phone-queue\entries\stu-savecost-note9.ps1 -Name NN-stu-savecost -Device note9
# Read result.txt: one line for each film. Over 16 ms a picture is missed; over 100 ms a person feels the hitch. PASS only says that
# the times were taken. The debug app is slower than a release.
$ErrorActionPreference = "Continue"
$tree = "TREE_PATH"
$apkDir = "APK_DIR"
$ph = "$tree\tools\phone.ps1"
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
if ($focus -match "com\.google|gms|permissioncontroller|systemui|JoyBrush|joybrush|portal") { Add-Result "FAIL setup: $focus is in front; nothing touched"; exit 0 }
$app = (Invoke-Sh "pm path $pkg" | Out-String).Trim()
if ($app -notmatch "package:") { Add-Result "FAIL setup: $pkg is not on the phone; nothing touched"; exit 0 }
# One service a block; a service at work is in the foreground.
$work = @((Invoke-Sh "dumpsys activity services $pkg" | Out-String) -split "\* ServiceRecord" | Where-Object { $_ -match "isForeground=true" } | ForEach-Object { if ($_ -match "$([regex]::Escape($pkg))/(\S+?)[\s}]") { $Matches[1] } else { "a service" } })
if ($work.Count) { Add-Result "FAIL setup: at work on the phone: $($work -join ', '); nothing touched"; exit 0 }
$was = (Invoke-Sh "dumpsys package $pkg | grep -m1 lastUpdateTime" | Out-String).Trim()
Add-Result "the app there: $((Invoke-Sh "dumpsys package $pkg | grep -m1 versionName" | Out-String).Trim()), $was"
function Get-Key([string]$p) { if ((Invoke-Sh "dumpsys package $p | grep -m1 signatures=" | Out-String) -match 'signatures:?\s*=?\[([^\]]+)\]') { $Matches[1] } else { "not readable" } }

& $ph adb install -r -t $tapk *> (Join-Path $Out "install-test.txt")
$want = (Get-FileHash -LiteralPath $tapk -Algorithm SHA256).Hash.ToLower()
$said = (Invoke-Sh "pm path $pkg.test" | Out-String)
$path = if ($said -match 'package:(\S+base\.apk)') { $Matches[1] } else { "" }
$have = if ($path) { ((Invoke-Sh "sha256sum $path" | Out-String).Trim() -split '\s+')[0].ToLower() } else { "" }
if ($have -ne $want) { Add-Result "FAIL setup: the test part on the phone is not the queued one; not run"; exit 0 }
try {
    # Two keys that differ: Android itself refuses the run, and nothing of the app is started.
    Add-Result "keys: the app $(Get-Key $pkg), the test part $(Get-Key "$pkg.test")"
    $o = & $ph adb shell "am instrument -w -r -e class com.fadcam.ui.faditor.project.SaveCostPhoneTest $pkg.test/androidx.test.runner.AndroidJUnitRunner"
    $o | Set-Content (Join-Path $Out "instrument.txt") -Encoding utf8
    $lines = @($o | Where-Object { $_ -match "INSTRUMENTATION_STATUS: savecost=" } | ForEach-Object { $_ -replace "^.*?savecost=", "" })
    foreach ($l in $lines) { Add-Result ("  " + $l) }
    $lack = @($o | Where-Object { $_ -match "NoClassDefFoundError|ClassNotFoundException|NoSuchMethod|NoSuchField" } | Select-Object -First 1)
    if ($lack.Count) { Add-Result "FAIL setup: the app there lacks what the test needs: $($lack[0])" }
    elseif (($o -join "`n") -match "OK \(1 test\)" -and $lines -contains "done") { Add-Result "PASS the times were taken" }
    else { Add-Result "FAIL see instrument.txt" }
} finally {
    # Only the test part; the app and its data are never touched.
    Invoke-Sh "pm uninstall com.fadcam.beta.test" *> (Join-Path $Out "test-part-off.txt")
    $left = (Invoke-Sh "pm path com.fadcam.beta.test" | Out-String).Trim()
    Add-Result $(if ($left) { "FAIL the test part is still on the phone" } else { "the test part is off the phone again" })
    $now = (Invoke-Sh "dumpsys package $pkg | grep -m1 lastUpdateTime" | Out-String).Trim()
    Add-Result $(if ($now -eq $was) { "the app there is the same" } else { "FAIL the app there changed: $now" })
}
exit 0
