param([string]$Out)
# PORTABLE (any queue device). PTK-p / PTK-r: every player quick edit run on this phone through the real
# QuickEditRunner by the debug bench (com.fadcam.ui.player.edit.QuickEditBenchActivity): it makes its own test video
# and sound, files them in the Joy Creator folder, runs every tool as a step of the file's recipe (one cached render,
# cheap steps live), checks each version, undo/redo/revert, Save as new and the tidy offer, the low-space refusal, and
# that the source never changes; all bench files then go to Recently deleted. No taps at all: the bench writes
# PASS/FAIL lines itself, and asks for screenshots ("PTKBENCH SHOT <name>": the player showing a live look).
$wt = "C:\+Projects\JoyCreator\.claude\worktrees\blissful-leavitt-fb144b"
$ph = "$wt\tools\phone.ps1"; $pkg = "com.fadcam.beta"
$apk = "APK_PATH"
$only = ""     # "talk" = only captions, music, title and looks (about 2 minutes instead of 14)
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
$extra = @(); if ($only) { $extra = @("--es", "only", $only) }
& $ph shell-write am start -n "$pkg/com.fadcam.ui.player.edit.QuickEditBenchActivity" @extra | Out-Null
$done = $false
$shots = @{}
$gone = 0
for ($i = 0; $i -lt 50 * 60; $i += 5) {
    Start-Sleep 5
    $txt = (& $ph adb shell cat $bench 2>$null | Out-String)
    foreach ($m in [regex]::Matches($txt, 'PTKBENCH SHOT (\S+)')) {
        $n = $m.Groups[1].Value
        if ($shots.ContainsKey($n)) { continue }
        $shots[$n] = $true
        & $ph shot (Join-Path $Out "shot-$n.png") | Out-Null
        & $ph shell-write touch "/sdcard/Android/data/$pkg/files/ptk/shot-$n.done" | Out-Null
        Add-Result "INFO screenshot shot-$n.png"
    }
    if ($txt -match 'PTKBENCH DONE') { $done = $true; break }
    # the app died: say so now instead of holding the phone for the full wait (three misses in a row, not one slow read)
    if ("$(& $ph adb shell pidof $pkg 2>$null)".Trim()) { $gone = 0 } else { $gone++ }
    if ($gone -ge 3) { Add-Result "FAIL the app died after $i s"; break }
    if ($i % 60 -eq 0) { Temp-Line "+${i}s $((($txt -split "`n") | Where-Object { $_ -match '^(PASS|FAIL)' }).Count) lines" }
}
$txt = (& $ph adb shell cat $bench 2>$null | Out-String)
$txt | Out-File (Join-Path $Out "bench.txt") -Encoding utf8
foreach ($l in ($txt -split "`r?`n")) { if ($l -match '^(PASS|FAIL|INFO)') { Add-Result $l } }
foreach ($n in "captions", "title", "styled-title") { & $ph adb pull "/sdcard/Android/data/$pkg/files/ptk/frame-$n.png" (Join-Path $Out "frame-$n.png") | Out-Null }
if (-not $done) { Add-Result "FAIL the bench did not finish" }
(& $ph adb logcat -d -s PTKBENCH:* QuickEditRunner:* PlayerEdits:* PlayerActivity:* PlayerHolder:I EditStackStore:* LibraryEditCopies:* MediaProbe:* VoiceCleanBake:* VoiceCleanFile:* DeepFilterNet:* RoomEcho:* ffmpeg-kit:* | Out-String) | Out-File (Join-Path $Out "log.txt") -Encoding utf8
$crash = (& $ph adb logcat -d -b crash | Out-String)
if ($crash -match 'FATAL EXCEPTION[\s\S]*com\.fadcam') { Add-Result "FAIL a crash was logged"; $crash | Out-File (Join-Path $Out "crash.txt") } else { Add-Result "PASS no crash" }
Temp-Line "end"
& $ph adb shell am force-stop $pkg | Out-Null
& $ph key KEYCODE_HOME | Out-Null
exit 0
