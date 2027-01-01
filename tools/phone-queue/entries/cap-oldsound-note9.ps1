param([string]$Out)
# DEVICE: note9 (a real camera, a real microphone and the phone's own encoders; the cloud emulator has none of them)
# STALL-MIN: 10
# Row CAP-oldsound: does the old camera recorder, with its mend, keep the sound on a real phone? It films the room twice with the camera at
# the back: 3 seconds, and a minute with a rest of 5 seconds in it. From the films: first picture, length of the sound, its holes, both ends.
# About two minutes. Nothing to do for a person; the sound of the room is enough.
#
# THE MICROPHONE AND THE CAMERA ARE OPEN while it runs. SO IT RUNS ONLY WHEN THE OWNER SAYS WHEN. Until then it is not queued; the line
# $ownerSaid below is filled in by whoever has the owner's word, and the entry does nothing without it.
#
# IT NEEDS AN APP WITH THE MEND AND PORTAL IN ONE (joy-creator with CAP-oldsound, and Portal's branch). The app on the phone on
# 2027-01-01, claude/portal-folders 9609253648, does not have the mend: the test then says so and films nothing. Which app goes on, and
# when, is the Samsung's to settle. This entry installs no app. With the mend in it the app may be on that phone for this test first; it
# goes on no phone of the owner's for use before this has passed.
#
# ANDROID CLOSES THE APP WHEN A TEST OF IT BEGINS, and Portal with it, as Portal runs inside the app. So the entry looks first whether the
# app is in front or has a foreground service at work (a running Portal has one) and then does nothing. It never stops the app itself. It
# cannot see everything: Portal without a foreground service is not noticed.
#
# WHAT IT WRITES: two films in the app's own cache, folder TEST_oldsound, one after the other. Nothing in /sdcard, nothing in the Joy
# Creator folder, nothing in the Library: it films with the recorder itself, without the app's recording service. They are deleted on the
# phone when they are measured, are NOT copied to this PC, and nobody listens to them: only numbers come out. Cut off in the middle
# (cable, power), they and the test part stay until this entry runs again: it then begins by removing them; the test part is then left on,
# because this entry can no longer know that it put it there.
# It asks for no permission and changes no setting. If the app may not use the camera or the microphone, or its sound is switched off, it
# says so and films nothing. The app's own notice (the microphone gives nothing, the sound has gaps) may appear if that happens.
# NOT SHOWN HERE: the recording service's own start and Stop, sound and picture against each other by eye (the clap of row CAP-micstop).
#
# Before queueing, from a worktree with the branch checked out that this entry came with:
#   .\tools\cloud-build.ps1 run <that branch's head> defaultDebugTest      (signed with the project's key on the PC that fetches it)
#   set $tree, $apkDir and $ownerSaid below
#   .\tools\phone-queue-add.ps1 -Script tools\phone-queue\entries\cap-oldsound-note9.ps1 -Name NN-cap-oldsound -Device note9
# Read result.txt: for each take one line of numbers and "nothing wrong" or "WRONG: ...".
$ErrorActionPreference = "Continue"
$tree = "TREE_PATH"
$apkDir = "APK_DIR"
$ownerSaid = ""      # the day and time the owner named, in words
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
function Remove-OwnFilms { Invoke-Sh "run-as $pkg sh -c 'cd cache/TEST_oldsound 2>/dev/null && rm -f short.mp4 minute.mp4 && cd .. && rmdir TEST_oldsound'" | Out-Null }

if (-not $ownerSaid) { Add-Result "FAIL setup: the owner has not said when; the microphone stays closed, nothing done"; exit 0 }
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
# Which build it is does not decide anything; it is only told. The key, the package and the mend in the app decide.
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
    Remove-OwnFilms
    & $ph adb logcat -c | Out-Null
    $o = & $ph adb shell "am instrument -w -r -e film yes -e class com.fadcam.services.OldSoundPhoneTest $pkg.test/androidx.test.runner.AndroidJUnitRunner"
    $o | Set-Content (Join-Path $Out "instrument.txt") -Encoding utf8
    $log = & $ph adb logcat -d -s oldsound-phone
    $log | Set-Content (Join-Path $Out "logcat.txt") -Encoding utf8
    $lines = @($log | Where-Object { $_ -match "oldsound-phone" })
    foreach ($l in $lines) { Add-Result ("  " + ($l -replace '^.*?oldsound-phone\s*:\s*', '')) }
    $said = $o -join "`n"
    if ($lines -match "NOT FILMED") { Add-Result "SKIPPED nothing was filmed, the reason is above" }
    elseif ($said -match "OK \(1 test\)" -and ($lines -match "DONE")) { Add-Result "PASS both films keep their sound; the lines above are the numbers" }
    else { Add-Result "FAIL see the lines above and instrument.txt" }
} finally {
    if ($on) {
        Remove-OwnFilms
        if (-not $had) { & $ph adb uninstall "$pkg.test" | Out-Null }
    }
    $left = (Invoke-Sh "run-as $pkg ls cache/TEST_oldsound" 2>$null | Out-String).Trim()
    Add-Result ("afterwards: its films " + $(if ($left -and $left -notmatch "No such file") { "ARE STILL THERE: $left" } else { "are gone" }) +
        "; the test part " + $(if ((Get-AppPath "$pkg.test") -eq "") { "is off" } elseif ($had) { "was there before and stays" } else { "IS STILL ON" }) +
        "; the app " + $(if ((Get-AppSum) -eq $before) { "is the same file as before" } else { "IS ANOTHER FILE THAN BEFORE" }))
}
exit 0
