param([string]$Out)
# DEVICE: note9
# STALL-MIN: 10
# STU-longtitle: from a letter to the picture that shows it, in the whole app, on the app before the mend and after it: a title of 500
# small capitals with the cursor in its MIDDLE and at its end, and a short title. Before, after, after, before, so that a phone that gets
# warm favours neither. JUDGED BY: the middle value of the long title typed in the middle; after must be at most nine tenths of before in
# both pairs. The end and the short title are told beside it: on the emulator they were not quicker. The keyboard's own time and the
# screen's are not in it. TEST projects only; media volume 0. The app must be in front: the walk opens Studio itself.
#
# Before queueing, from a worktree, the arm64 app and its test app of both branches, each in a folder of its own:
#   .\tools\cloud-build.ps1 run surface/stu-letterpicture defaultDebugTest
#   .\tools\cloud-build.ps1 run surface/stu-letterpicture-before defaultDebugTest
#   set $tree, $after and $before below
#   .\tools\phone-queue-add.ps1 -Script tools\phone-queue\entries\stu-longtitle-letter-note9.ps1 -Name NN-stu-longtitle-letter -Device note9
$ErrorActionPreference = "Continue"
$tree = "TREE_PATH"
$after = "AFTER_APK_DIR"
$before = "BEFORE_APK_DIR"
$ph = "$tree\tools\phone.ps1"
$pkg = "com.fadcam.beta"
$test = "com.fadcam.looks.StateWalkLetterPictureTest"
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
Invoke-Sh "cmd media_session volume --stream 3 --set 0" | Out-Null
$middle = @{}
$round = 0
foreach ($which in "before", "after", "after", "before") {
    $round++
    $dir = if ($which -eq "after") { $after } else { $before }
    $apk = "$dir\app-default-arm64-v8a-debug.apk"
    $tapk = "$dir\app-default-debug-androidTest.apk"
    & $ph install $apk *> (Join-Path $Out "install-app-$round.txt")
    & $ph adb install -r -t $tapk *> (Join-Path $Out "install-test-$round.txt")
    foreach ($p in @(@($pkg, $apk), @("$pkg.test", $tapk))) {
        $want = (Get-FileHash -LiteralPath $p[1] -Algorithm SHA256).Hash.ToLower()
        $said = (Invoke-Sh "pm path $($p[0])" | Out-String)
        $path = if ($said -match 'package:(\S+base\.apk)') { $Matches[1] } else { "" }
        $have = if ($path) { ((Invoke-Sh "sha256sum $path" | Out-String).Trim() -split '\s+')[0].ToLower() } else { "" }
        if ($have -ne $want) { Add-Result "FAIL setup: $($p[0]) on the phone is not the queued build ($which); not run"; exit 0 }
    }
    & $ph adb logcat -c | Out-Null
    $o = & $ph adb shell "am instrument -w -r -e class $test $pkg.test/androidx.test.runner.AndroidJUnitRunner"
    $o | Set-Content (Join-Path $Out "instrument-$round-$which.txt") -Encoding utf8
    $log = & $ph adb logcat -d
    $log | Set-Content (Join-Path $Out "logcat-$round-$which.txt") -Encoding utf8
    foreach ($l in $log) {
        if ("$l" -notmatch "letter to picture, ([a-z-]+): middle ([\d.]+) ms") { continue }
        $middle["$round $($Matches[1])"] = [double]::Parse($Matches[2], [Globalization.CultureInfo]::InvariantCulture)
        Add-Result ("  $round, ${which}: " + ("$l" -replace '^.*?letter to picture, ', ''))
    }
    Invoke-Sh "am force-stop $pkg" | Out-Null
}
$b1 = $middle["1 long-in-the-middle"]; $a1 = $middle["2 long-in-the-middle"]; $a2 = $middle["3 long-in-the-middle"]; $b2 = $middle["4 long-in-the-middle"]
if (-not ($b1 -and $a1 -and $a2 -and $b2)) { Add-Result "FAIL not all four rounds were measured (instrument-*.txt)" }
else {
    $say = "ms from a letter in the middle of a long title to its picture: before {0} and {1}, after {2} and {3}" -f $b1, $b2, $a1, $a2
    if ($a1 -le 0.9 * $b1 -and $a2 -le 0.9 * $b2) { Add-Result "PASS $say" } else { Add-Result "FAIL not quicker by a tenth in both pairs; $say" }
}
& $ph install "$after\app-default-arm64-v8a-debug.apk" *> (Join-Path $Out "install-app-last.txt")
& $ph key 3 | Out-Null
exit 0
