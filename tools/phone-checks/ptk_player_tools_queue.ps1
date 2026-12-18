param([string]$Out)
# PORTABLE (any queue device). PTK-1 player toolkit on a real phone: the encoder the phone actually has (h264_mediacodec,
# then mpeg4), and the Clean-up bake on a phone's CPU. Opens a 20 s 720p test clip in our player through "Open with", then:
# the strip's Turn right, the strip's flag Delete after here, Joybot's Remove the silences (slider card, Do it) and
# Clean my voice. Every result is read from the app's log (a playing video keeps the screen reader from reading the
# player); times and the encoder are written to result.txt. Taps go by label; the only coordinate taps are relative to the
# screen size (the middle of the picture, to show the controls and pause). Leaves TESTPTK copies in the device's Joy
# Creator folder (test sandbox) and removes the pushed clip.
$wt = "C:\+Projects\JoyCreator\.claude\worktrees\blissful-leavitt-fb144b"
$ph = "$wt\tools\phone.ps1"; $pkg = "com.fadcam.beta"
$apk = "$wt\build\cloud\joycreator-defaultDebug-42a139121\app-default-arm64-v8a-debug.apk"
$clip = "C:\Temp\phone-queue\media\TESTPTK.mp4"
New-Item -ItemType Directory -Force $Out | Out-Null; $res = Join-Path $Out "result.txt"; Set-Content -Path $res -Value @() -Encoding utf8
. "C:\Temp\phone-queue\lib\mine-lib.ps1"
function Temp-Line([string]$at) { $t = ((& $ph adb shell dumpsys battery | Out-String) -split "`n" | Where-Object { $_ -match 'temperature' } | Select-Object -First 1); Add-Content (Join-Path $Out "temps.txt") "$at $($t.Trim())" }
function Log-Lines { (& $ph adb logcat -d -s QuickEditRunner:* PlayerEdits:* PlayerChatTools:* SoloView:* ChatSlider:* LibraryEditCopies:* | Out-String) }
function Wait-Log([string]$words, [int]$secs) {
    for ($i = 0; $i -lt $secs; $i += 5) {
        $l = Log-Lines
        if ($l -match [regex]::Escape($words)) { return $true }
        if ($l -match "$([regex]::Escape(($words -split ' ')[0])) failed") { return $false }
        if ($i % 30 -eq 0) { Temp-Line "$words +${i}s" }
        Start-Sleep 5
    }
    return $false
}
function Made-Ms([string]$id) { $m = [regex]::Matches((Log-Lines), "$id made (.+?) in (\d+) ms"); if ($m.Count) { return $m[$m.Count - 1] } else { return $null } }
$size = (& $ph size | Out-String); if ($size -match '(\d+)x(\d+)') { $W = [int]$matches[1]; $H = [int]$matches[2] } else { $W = 1080; $H = 2220 }
function Pause-Player {
    for ($k = 0; $k -lt 3; $k++) {
        $n = Get-Nodes; if ($n | Where-Object { (Lab $_) -match '(^|\|)Play$' }) { return $true }
        & $ph tap ([int]($W / 2)) ([int]($H * 2 / 3)) | Out-Null; Start-Sleep 1
        & $ph tap ([int]($W / 2)) ([int]($H / 2)) | Out-Null; Start-Sleep 2
    }
    return $false
}

# â”€â”€ install, with the sha256 guard â”€â”€
& $ph holds | Out-Null; if ($LASTEXITCODE -ne 0) { Add-Result "FAIL holds"; exit 0 }
& $ph install $apk | Out-File (Join-Path $Out "install.txt")
if (-not (Select-String -Path (Join-Path $Out "install.txt") -Pattern 'Success|skipped \(same build\)' -Quiet)) { Add-Result "FAIL install (install.txt)"; exit 0 }
$pp = ((& $ph adb shell pm path $pkg | Out-String).Trim() -split "`n" | Where-Object { $_ -match 'base\.apk' } | Select-Object -First 1) -replace '^package:',''
$remote = ((& $ph adb shell sha256sum ($pp.Trim()) | Out-String).Trim() -split '\s+')[0]
if ($remote -ne (Get-FileHash $apk -Algorithm SHA256).Hash.ToLower()) { Add-Result "FAIL GUARD: base.apk is not the APK just installed"; exit 0 }
Add-Result "PASS install, base.apk sha256 matches"
Temp-Line "start"

# â”€â”€ the clip, opened the way another app opens it â”€â”€
& $ph adb push $clip /sdcard/Movies/TESTPTK.mp4 | Out-Null
& $ph shell-write am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Movies/TESTPTK.mp4 | Out-Null
Start-Sleep 5
$q = (& $ph adb shell content query --uri content://media/external/video/media --projection _id --where "_display_name='TESTPTK.mp4'" | Out-String)
$mid = if ($q -match '_id=(\d+)') { $matches[1] } else { "" }
if (-not $mid) { Add-Result "FAIL the test clip was not scanned ($q)"; exit 0 }
& $ph key KEYCODE_HOME | Out-Null; & $ph adb shell am force-stop $pkg | Out-Null; Start-Sleep 2
& $ph adb logcat -c | Out-Null
& $ph shell-write am start -a android.intent.action.VIEW -t video/mp4 -d "content://media/external/video/media/$mid" -n "$pkg/com.fadcam.ui.player.OpenWithActivity" | Out-Null
Start-Sleep 6
for ($k = 0; $k -lt 2; $k++) { if (Tap-Re '^Got it') { Start-Sleep 2 } }
if ((Front) -ne $pkg) { Add-Result "FAIL our player did not open the clip"; exit 0 }
Start-Sleep 3
if (-not (Pause-Player)) { Add-Result "FAIL could not pause the player"; Shot "nopause"; exit 0 }
Shot "player"

# â”€â”€ 1. the strip: Turn right (one tap) â”€â”€
if (-not (Tap-Re '(?i)Quick edits')) { Add-Result "FAIL no scissors button by label"; Save-Lab "noscissors" (Get-Nodes); exit 0 }
Start-Sleep 2; Shot "strip"
if (Tap-Re '^Turn right') {
    if (Wait-Log "turn_right made" 300) { $m = Made-Ms "turn_right"; Add-Result "PASS Turn right made $($m.Groups[1].Value) in $($m.Groups[2].Value) ms (720p 20 s)" }
    else { Add-Result "FAIL Turn right made no copy (log.txt)" }
} else { Add-Result "FAIL no Turn right in the strip"; Save-Lab "strip" (Get-Nodes) }

# â”€â”€ 2. the strip's flag: Delete after here, at the playhead â”€â”€
Start-Sleep 5
Pause-Player | Out-Null
$n = Get-Nodes; if (-not ($n | Where-Object { (Lab $_) -match 'Delete after here' })) { Tap-Re '(?i)Quick edits' $n | Out-Null; Start-Sleep 2 }
if (Tap-Re 'Delete after here') {
    if (Wait-Log "cut_after made" 180) { $m = Made-Ms "cut_after"; Add-Result "PASS Delete after here made $($m.Groups[1].Value) in $($m.Groups[2].Value) ms" }
    else { Add-Result "FAIL Delete after here made no copy" }
} else { Add-Result "FAIL no Delete after here flag" }

# â”€â”€ 3. Joybot: Remove the silences (slider card, Do it) â”€â”€
Start-Sleep 4
Pause-Player | Out-Null
if (Tap-Re '(?i)Joybot: share') {
    Start-Sleep 6; Shot "chat"; $c = Get-Nodes; Save-Lab "chat-labels" $c
    # the offer to tidy comes after three edits: answer "Don't touch anything" if it shows (this is the third)
    if (Tap-Re "Don't touch anything" $c) { Add-Result "PASS Joybot offered to tidy after the edits (left untouched)"; Start-Sleep 3; $c = Get-Nodes }
    $found = $false
    for ($s = 0; $s -lt 8 -and -not $found; $s++) {
        if (Tap-Re '^Remove the silences' $c) { $found = $true; break }
        $row = $c | Where-Object { (Lab $_) -match '^Clean my voice|^Delete before here' } | Select-Object -First 1
        $y = if ($row) { $row.Y } else { [int]($H * 0.88) }
        & $ph swipe ([int]($W * 0.85)) $y ([int]($W * 0.15)) $y 400 | Out-Null; Start-Sleep 1; $c = Get-Nodes
    }
    if ($found) {
        Start-Sleep 3; Shot "silences-card"
        if (Tap-Re '^Do it$') {
            if (Wait-Log "silences made" 300) { $m = Made-Ms "silences"; Add-Result "PASS Remove the silences made $($m.Groups[1].Value) in $($m.Groups[2].Value) ms" }
            else { Add-Result "FAIL Remove the silences made no copy" }
        } else { Add-Result "FAIL no Do it on the slider card (silences-card.png)" }
    } else { Add-Result "FAIL no Remove the silences in Joybot's row (chat-labels.txt)" }
} else { Add-Result "FAIL no Joybot on the player" }

# â”€â”€ 4. Joybot: Clean my voice (the Clean-up bake on the phone) â”€â”€
Start-Sleep 4
if ((Front) -eq $pkg) {
    $c = Get-Nodes
    if (-not ($c | Where-Object { (Lab $_) -match '^Clean my voice' })) { Pause-Player | Out-Null; Tap-Re '(?i)Joybot: share' | Out-Null; Start-Sleep 6; $c = Get-Nodes }
    if (Tap-Re '^Clean my voice' $c) {
        if (Wait-Log "clean_voice made" 900) { $m = Made-Ms "clean_voice"; Add-Result "PASS Clean my voice made $($m.Groups[1].Value) in $($m.Groups[2].Value) ms (20 s of sound)" }
        else { Add-Result "FAIL Clean my voice made no copy in 15 min" }
    } else { Add-Result "FAIL no Clean my voice in Joybot's row"; Save-Lab "noclean" $c }
}
Shot "end"

# â”€â”€ the encoder the phone used â”€â”€
$all = Log-Lines; $all | Out-File (Join-Path $Out "log.txt")
$hw = ([regex]::Matches($all, "ffmpeg ok in \d+ ms: [^\r\n]*h264_mediacodec")).Count
$sw = ([regex]::Matches($all, "ffmpeg ok in \d+ ms: [^\r\n]*mpeg4")).Count
$fails = ([regex]::Matches($all, "ffmpeg try failed")).Count
Add-Result "INFO encodes: $hw by h264_mediacodec, $sw by mpeg4, $fails tries failed first"
if ($hw -gt 0) { Add-Result "PASS the phone's own H.264 encoder made the copies" } else { Add-Result "FAIL no copy was made with h264_mediacodec" }
$crash = (& $ph adb logcat -d -b crash | Out-String)
if ($crash -match 'FATAL EXCEPTION[\s\S]*com\.fadcam') { Add-Result "FAIL a crash was logged"; $crash | Out-File (Join-Path $Out "crash.txt") } else { Add-Result "PASS no crash" }
Temp-Line "end"
& $ph shell-write rm -f /sdcard/Movies/TESTPTK.mp4 | Out-Null
& $ph shell-write am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Movies/TESTPTK.mp4 | Out-Null
Add-Result "LOOK TESTPTK copies stay in the device's Joy Creator folder (test sandbox)"
& $ph key KEYCODE_HOME | Out-Null
exit 0
