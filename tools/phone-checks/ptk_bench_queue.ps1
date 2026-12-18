param([string]$Out)
# PORTABLE (any queue device). PTK-p: every player quick edit (PTK-1 batch 1) made on this phone through the real
# QuickEditRunner by the debug bench (com.fadcam.ui.player.edit.QuickEditBenchActivity): it makes its own test video
# and sound, files them in the Joy Creator folder, runs all 25 tools and the sound tools, checks every copy (place,
# name, length, size, picture, sound, colour, encoder), the tidy offer after a chain of three, and that the source never
# changes; all bench files then go to Recently deleted. No taps at all: the bench writes PASS/FAIL lines itself.
$wt = "C:\+Projects\JoyCreator\.claude\worktrees\blissful-leavitt-fb144b"
$ph = "$wt\tools\phone.ps1"; $pkg = "com.fadcam.beta"
$apk = "APK_PATH"
New-Item -ItemType Directory -Force $Out | Out-Null; $res = Join-Path $Out "result.txt"; Set-Content -Path $res -Value @() -Encoding utf8
function Add-Result([string]$l) { Add-Content -Path $res -Value $l -Encoding utf8 }
function Temp-Line([string]$at) { $t = ((& $ph adb shell dumpsys battery | Out-String) -split "`n" | Where-Object { $_ -match 'temperature' } | Select-Object -First 1); Add-Content (Join-Path $Out "temps.txt") "$at $($t.Trim())" }

& $ph holds | Out-Null; if ($LASTEXITCODE -ne 0) { Add-Result "FAIL holds"; exit 0 }
& $ph install $apk | Out-File (Join-Path $Out "install.txt")
if (-not (Select-String -Path (Join-Path $Out "install.txt") -Pattern 'Success|skipped \(same build\)' -Quiet)) { Add-Result "FAIL install (install.txt)"; exit 0 }
$pp = ((& $ph adb shell pm path $pkg | Out-String).Trim() -split "`n" | Where-Object { $_ -match 'base\.apk' } | Select-Object -First 1) -replace '^package:',''
$remote = ((& $ph adb shell sha256sum ($pp.Trim()) | Out-String).Trim() -split '\s+')[0]
if ($remote -ne (Get-FileHash $apk -Algorithm SHA256).Hash.ToLower()) { Add-Result "FAIL GUARD: base.apk is not the APK just installed"; exit 0 }
Add-Result "PASS install, base.apk sha256 matches"
Temp-Line "start"

$bench = "/sdcard/Android/data/$pkg/files/ptk/bench.txt"
& $ph key KEYCODE_HOME | Out-Null; & $ph adb shell am force-stop $pkg | Out-Null; Start-Sleep 2
& $ph adb logcat -c | Out-Null
& $ph shell-write am start -n "$pkg/com.fadcam.ui.player.edit.QuickEditBenchActivity" | Out-Null
$done = $false
for ($i = 0; $i -lt 50 * 60; $i += 15) {
    Start-Sleep 15
    $txt = (& $ph adb shell cat $bench 2>$null | Out-String)
    if ($txt -match 'PTKBENCH DONE') { $done = $true; break }
    if ($i % 60 -eq 0) { Temp-Line "+${i}s $((($txt -split "`n") | Where-Object { $_ -match '^(PASS|FAIL)' }).Count) lines" }
}
$txt = (& $ph adb shell cat $bench 2>$null | Out-String)
$txt | Out-File (Join-Path $Out "bench.txt") -Encoding utf8
foreach ($l in ($txt -split "`r?`n")) { if ($l -match '^(PASS|FAIL|INFO)') { Add-Result $l } }
if (-not $done) { Add-Result "FAIL the bench did not finish in 50 min" }
(& $ph adb logcat -d -s PTKBENCH:* QuickEditRunner:* LibraryEditCopies:* MediaProbe:* VoiceCleanBake:* VoiceCleanFile:* DeepFilterNet:* RoomEcho:* ffmpeg-kit:* | Out-String) | Out-File (Join-Path $Out "log.txt") -Encoding utf8
$crash = (& $ph adb logcat -d -b crash | Out-String)
if ($crash -match 'FATAL EXCEPTION[\s\S]*com\.fadcam') { Add-Result "FAIL a crash was logged"; $crash | Out-File (Join-Path $Out "crash.txt") } else { Add-Result "PASS no crash" }
Temp-Line "end"
& $ph adb shell am force-stop $pkg | Out-Null
& $ph key KEYCODE_HOME | Out-Null
exit 0
