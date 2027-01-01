param([string]$Out)
# DEVICE: note9 (the app's FFmpeg 6.0 is an ARM library; the cloud emulator cannot run it)
# STALL-MIN: 10
# Row STU-precut: what the FFmpeg inside the app makes of the command it cut clips out of large films with until 2027-01-01. Clips at 5,
# 11, 20 and 50 s from two small TEST films of the test's own: size, length, first and last sound. About a minute, no screen, no sound.
#
# THE APP STAYS AS IT IS: it is not installed, cleared or removed here, and the test calls nothing of it but its FFmpeg. Written for any
# app with the project's key and FFmpegKit in it; built against claude/portal-folders a1f1ce0795.
# Only the test part goes on, and off again at the end if it was not there before.
# WHAT IT WRITES: ten small films in the app's own cache, folder TEST_precut. Nothing in /sdcard. They go by their names, when the test
# ends and again here. Cut off in the middle (cable, power), they and the test part stay until this entry runs again: it then begins by
# removing them; the test part is then left on, because this entry can no longer know that it put it there.
# One thing it cannot help: Android closes the app when a test of it begins. So it does not start while the app is in front or at work.
#
# Before queueing, from a worktree with surface/stu-precut-phone checked out:
#   .\tools\cloud-build.ps1 fetch 53158159288      (built and waiting; signed with the project's key on the PC that fetches it)
#   set $tree and $apkDir below
#   .\tools\phone-queue-add.ps1 -Script tools\phone-queue\entries\stu-precut-note9.ps1 -Name NN-stu-precut -Device note9
# Read result.txt: eight lines "clip ... missing at the clip's end". The clips at 5 s miss nothing. On a PC those at 11 s miss a second.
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
    $names = foreach ($f in "often", "rare") { "$f.mp4"; foreach ($n in 5, 11, 20, 50) { "$f-$n.mp4" } }
    Invoke-Sh "run-as $pkg sh -c 'cd cache/TEST_precut 2>/dev/null && rm -f $($names -join ' ') && cd .. && rmdir TEST_precut'" | Out-Null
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
# Which build it is does not decide anything; it is only told. The key, the package and the classes the test needs decide.
$is = (Invoke-Sh "dumpsys package $pkg" | Out-String)
Add-Result ("found: $pkg, version " + $(if ($is -match 'versionName=(\S+)') { $Matches[1] }) + ", put on " + $(if ($is -match 'lastUpdateTime=([^\r\n]+)') { $Matches[1].Trim() }) + ", sha256 " + $before)
$focus = (Invoke-Sh "dumpsys window | grep mCurrentFocus") -join " "
if ($focus -match "com\.google|gms|permissioncontroller|systemui|$([regex]::Escape($pkg))") { Add-Result "FAIL setup: $focus is in front; nothing done"; exit 0 }
$work = (Invoke-Sh "dumpsys activity services $pkg" | Out-String)
if ($work -match "isForeground=true") { Add-Result "FAIL setup: the app is at work (a recording, an export or Portal); nothing done"; exit 0 }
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
} finally {
    if ($on) {
        Remove-OwnFilms
        if (-not $had) { & $ph adb uninstall "$pkg.test" | Out-Null }
    }
    $left = (Invoke-Sh "run-as $pkg ls cache/TEST_precut" 2>$null | Out-String).Trim()
    Add-Result ("afterwards: its films " + $(if ($left -and $left -notmatch "No such file") { "ARE STILL THERE: $left" } else { "are gone" }) +
        "; the test part " + $(if ((Get-AppPath "$pkg.test") -eq "") { "is off" } elseif ($had) { "was there before and stays" } else { "IS STILL ON" }) +
        "; the app " + $(if ((Get-AppSum) -eq $before) { "is the same file as before" } else { "IS ANOTHER FILE THAN BEFORE" }))
}
exit 0