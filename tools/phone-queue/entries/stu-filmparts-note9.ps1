param([string]$Out)
# DEVICE: note9 (our FFmpeg joins the parts; it is an ARM library and does not run on the cloud emulator)
# STALL-MIN: 30
# Is a film made in parts finished, and whole? A made-up film of 6.5 minutes is exported in two parts. Every one of its 11,700 pictures
# has to be there once and in order, and every second's click in its place. All of it lies in the app's cache and is taken away after.
# An export with little room throws out kept parts of other films, so with under 4.5 GB free, or over 5.5 GB of them, nothing is made.
# The app on the phone stays as it is: only the test part is installed, and taken off again at the end. It fits any app
# there with our key and the classes it needs; which build that is does not matter, and is printed. Nothing is written into the Joy Creator folder: no project is saved or opened.
# Starting a test stops the app on the phone for a moment. So this does not run while an export, a recording or Portal is at work there.
#
# Before queueing, from a worktree with the branch checked out (only the test part of the build is used):
#   .\tools\cloud-build.ps1 run surface/stu-filmparts-note9 defaultDebugTest
#   set $tree and $apkDir below
#   .\tools\phone-queue-add.ps1 -Script tools\phone-queue\entries\stu-filmparts-note9.ps1 -Name NN-stu-filmparts -Device note9
# Read result.txt: "whole", "the person's own parts are as before" and PASS. SKIPPED = too little room: nothing was made.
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
    & $ph adb logcat -c | Out-Null
    $o = & $ph adb shell "am instrument -w -r -e class com.fadcam.ui.faditor.export.FilmInPartsPhoneTest $pkg.test/androidx.test.runner.AndroidJUnitRunner"
    $o | Set-Content (Join-Path $Out "instrument.txt") -Encoding utf8
    $log = & $ph adb logcat -d
    $log | Set-Content (Join-Path $Out "logcat.txt") -Encoding utf8
    foreach ($l in ($log | Where-Object { $_ -match "film-in-parts " })) { Add-Result ("  " + ($l -replace "^.*?film-in-parts ", "")) }
    $said = $o -join "`n"
    $lack = @($o | Where-Object { $_ -match "NoClassDefFoundError|ClassNotFoundException|NoSuchMethod|NoSuchField" } | Select-Object -First 1)
    if ($lack.Count) { Add-Result "FAIL setup: the app there lacks what the test needs: $($lack[0])" }
    elseif ($said -match "FAILURES|shortMsg|Process crashed") { Add-Result "FAIL see instrument.txt" }
    elseif ($said -match "SKIPPED") { Add-Result "SKIPPED too little room on the phone" }
    elseif ($said -match "OK \(2 tests\)") { Add-Result "PASS a film in parts is finished and whole" }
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
