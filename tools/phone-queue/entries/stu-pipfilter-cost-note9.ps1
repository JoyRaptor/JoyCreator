param([string]$Out)
# DEVICE: note9
# STALL-MIN: 10
# STU-pipfilter: what a small video's look costs while the film plays. A small masked video is played with no look, with Warm on it, and
# with Warm on the main clip in its place, each twice. JUDGED BY: the better round's frames a second; the small one must reach at least
# nine tenths of the main one. The one without a look is told beside them. On the emulator (drawn by software, 3 to 9 frames) both looks
# cost about the same. TEST projects only; media volume 0. The app must be in front: the walk opens Studio itself.
#
# Before queueing, from a worktree with the branch checked out (the arm64 app and its test app):
#   .\tools\cloud-build.ps1 run <branch> defaultDebugTest
#   set $tree and $apkDir below
#   .\tools\phone-queue-add.ps1 -Script tools\phone-queue\entries\stu-pipfilter-cost-note9.ps1 -Name NN-stu-pipfilter-cost -Device note9
$ErrorActionPreference = "Continue"
$tree = "TREE_PATH"
$apkDir = "APK_DIR"
$ph = "$tree\tools\phone.ps1"
$apk = "$apkDir\app-default-arm64-v8a-debug.apk"
$tapk = "$apkDir\app-default-debug-androidTest.apk"
$pkg = "com.fadcam.beta"
$test = "com.fadcam.looks.StateWalkPipLookMovedTest#whatALookCostsWhilePlaying"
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
$o = & $ph adb shell "am instrument -w -r -e class $test $pkg.test/androidx.test.runner.AndroidJUnitRunner"
$o | Set-Content (Join-Path $Out "instrument.txt") -Encoding utf8
$log = & $ph adb logcat -d
$log | Set-Content (Join-Path $Out "logcat.txt") -Encoding utf8
$best = @{}; $rounds = @{}
foreach ($l in $log) {
    if ("$l" -notmatch "cost, round (\d+), Warm on (\w+): ([\d.]+) frames a second, ([\d.]+) ms") { continue }
    $on = $Matches[2]; $fps = [double]::Parse($Matches[3], [Globalization.CultureInfo]::InvariantCulture)
    Add-Result ("  " + ("$l" -replace '^.*?OwedLook[^:]*: ', ''))
    $rounds[$on] = 1 + [int]$rounds[$on]
    if (-not $best.ContainsKey($on) -or $fps -gt $best[$on]) { $best[$on] = $fps }
}
if ($rounds["none"] -ne 2 -or $rounds["small"] -ne 2 -or $rounds["main"] -ne 2) { Add-Result "FAIL not all six were measured (instrument.txt)" }
else {
    $say = "frames a second: no look {0}, on the small video {1}, on the main clip {2}" -f $best["none"], $best["small"], $best["main"]
    if ($best["small"] -ge 0.9 * $best["main"]) { Add-Result "PASS $say" } else { Add-Result "FAIL the small video is slower than nine tenths of the main clip; $say" }
}
Invoke-Sh "am force-stop $pkg" | Out-Null
& $ph key 3 | Out-Null
exit 0
