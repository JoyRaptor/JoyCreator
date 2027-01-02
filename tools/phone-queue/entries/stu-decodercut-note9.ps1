param([string]$Out)
# DEVICE: note9 (the question is about this phone's own film decoder)
# STALL-MIN: 10
# Row STU-framewrong: does the phone's decoder lose pictures 1 to 4 after a cut, and by which road? Each H.264 decoder is asked bare,
# through Media3's player and through Media3's export, with two small TEST films of the test's own. A few minutes, no screen, no sound.
#
# THE APP STAYS AS IT IS: it is not installed, cleared or removed here, and the test calls nothing of Studio: no project, no editor. Only
# the test part goes on, and off again at the end if it was not there before. Cut from a1f1ce0795; it does not ask for that build: key,
# package and the Media3 classes the test needs decide (without one of them the test says so and measures nothing), and it prints which
# app it found.
# WHAT IT WRITES: films in the app's own cache, folder TEST_decodercut. Nothing in /sdcard. They go by their names, when the test ends and
# again here. Cut off in the middle (cable, power), they and the test part stay until this entry runs again: it then begins by removing
# the films; the test part is then left on, because this entry can no longer know that it put it there.
# One thing it cannot help: Android closes the app when a test of it begins. So it does not start while the app is in front or at work.
#
# Before queueing, from a worktree with surface/stu-decodercut-note9 checked out:
#   .\tools\cloud-build.ps1 run surface/stu-decodercut-note9 defaultDebugTest
#   set $tree and $apkDir below
#   .\tools\phone-queue-add.ps1 -Script tools\phone-queue\entries\stu-decodercut-note9.ps1 -Name NN-stu-decodercut -Device note9
# Read result.txt: for each decoder "none lost" or "LOST [1, 2, 3, 4]"; "75=B0" means picture 75 shows the first picture of film B.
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
function Get-AppPath([string]$p) { $s = (Invoke-Sh "pm path $p" | Out-String); if ($s -match 'package:(\S+base\.apk)') { $Matches[1] } else { "" } }
function Get-Signer([string]$p) { $s = (Invoke-Sh "dumpsys package $p" | Out-String); if ($s -match 'signatures:\[([0-9a-f, ]+)\]') { $Matches[1] } else { "" } }
function Get-AppSum { $p = Get-AppPath $pkg; if ($p) { ((Invoke-Sh "sha256sum $p" | Out-String).Trim() -split '\s+')[0] } else { "" } }
function Remove-OwnFilms {
    $names = @("A.mp4", "B.mp4") + (0..7 | ForEach-Object { "whole-$_.mp4"; "cut-$_.mp4" })
    Invoke-Sh "run-as $pkg sh -c 'cd cache/TEST_decodercut 2>/dev/null && rm -f $($names -join ' ') && cd .. && rmdir TEST_decodercut'" | Out-Null
}

& $ph holds | Out-Null
if ($LASTEXITCODE -ne 0) { Add-Result "FAIL setup: not holding the phone"; exit 0 }
if (-not (Test-Path -LiteralPath $tapk)) { Add-Result "FAIL setup: no test part at $tapk"; exit 0 }
# The package's name as it stands in the file, read before anything goes on the phone.
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [IO.Compression.ZipFile]::OpenRead($tapk)
try {
    $in = $zip.GetEntry("AndroidManifest.xml").Open(); $mem = New-Object IO.MemoryStream; $in.CopyTo($mem); $in.Dispose()
    $names = [Text.Encoding]::Unicode.GetString($mem.ToArray()) + [Text.Encoding]::UTF8.GetString($mem.ToArray())
    if ($mem.Length % 2 -eq 0) { $names += [Text.Encoding]::Unicode.GetString($mem.ToArray(), 1, $mem.Length - 2) }
} finally { $zip.Dispose() }
if ($names -cnotmatch "(?<![\w.])$([regex]::Escape($pkg))\.test(?![\w.])") { Add-Result "FAIL setup: the test part does not name $pkg.test; nothing done"; exit 0 }
$before = Get-AppSum
if (-not $before) { Add-Result "FAIL setup: the app is not on this phone; nothing done"; exit 0 }
$focus = (Invoke-Sh "dumpsys window | grep mCurrentFocus") -join " "
if ($focus -match "com\.google|gms|permissioncontroller|systemui|$([regex]::Escape($pkg))") { Add-Result "FAIL setup: $focus is in front; nothing done"; exit 0 }
$work = (Invoke-Sh "dumpsys activity services $pkg" | Out-String)
if ($work -match "isForeground=true") { Add-Result "FAIL setup: the app is at work (a recording, an export or Portal); nothing done"; exit 0 }
$is = (Invoke-Sh "dumpsys package $pkg" | Out-String)
Add-Result ("the app found: " + $(if ($is -match "versionName=(\S+)") { $Matches[1] }) + ", put on " + $(if ($is -match "lastUpdateTime=([^\r\n]+)") { $Matches[1].Trim() }) + ", sha256 " + $before.Substring(0, 12))
$had = (Get-AppPath "$pkg.test") -ne ""
$on = $false
try {
    $said = & $ph adb install -r -t $tapk | Out-String
    $said | Set-Content (Join-Path $Out "install-test.txt") -Encoding utf8
    $on = $said -match "Success"
    if (-not $on) { Add-Result "FAIL setup: the test part was refused, see install-test.txt"; return }
    $a = Get-Signer $pkg; $b = Get-Signer "$pkg.test"
    if (-not $a -or $a -ne $b) { Add-Result "FAIL setup: the test part is signed with another key than the app; not started"; return }
    $for = (Invoke-Sh "pm list instrumentation" | Out-String)
    if ($for -notmatch "$([regex]::Escape($pkg))\.test/\S+ \(target=$([regex]::Escape($pkg))\)") { Add-Result "FAIL setup: the test part is for another app; not started"; return }
    & $ph adb logcat -c | Out-Null
    $o = & $ph adb shell "am instrument -w -r -e class com.fadcam.looks.DecoderCutPhoneTest#whoLosesPictures $pkg.test/androidx.test.runner.AndroidJUnitRunner"
    $o | Set-Content (Join-Path $Out "instrument.txt") -Encoding utf8
    $log = & $ph adb logcat -d -s decodercut
    $log | Set-Content (Join-Path $Out "logcat.txt") -Encoding utf8
    $lines = @($log | Where-Object { $_ -match "decodercut" })
    foreach ($l in $lines) { Add-Result ("  " + ($l -replace '^.*?decodercut\s*:\s*', '')) }
    $said = $o -join "`n"
    if ($said -match "OK \(1 test\)" -and ($lines -match "DONE")) { Add-Result "PASS it was measured; the lines above are the answer" }
    else { Add-Result "FAIL see instrument.txt" }
} finally {
    if ($on) {
        Remove-OwnFilms
        if (-not $had) { & $ph adb uninstall "$pkg.test" | Out-Null }
    }
    $left = (Invoke-Sh "run-as $pkg ls cache/TEST_decodercut" 2>$null | Out-String).Trim()
    Add-Result ("afterwards: its films " + $(if ($left -and $left -notmatch "No such file") { "ARE STILL THERE: $left" } else { "are gone" }) +
        "; the test part " + $(if ((Get-AppPath "$pkg.test") -eq "") { "is off" } elseif ($had) { "was there before and stays" } else { "IS STILL ON" }) +
        "; the app " + $(if ((Get-AppSum) -eq $before) { "is the same file as before" } else { "IS ANOTHER FILE THAN BEFORE" }))
}
exit 0
