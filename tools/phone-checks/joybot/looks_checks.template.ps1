param([string]$Out)
# DEVICE: note9 (the S Pen, the real GPU, the phone layout; the tablet and Fold are offline)
# Joybot closeout 12-17, Note 9. Looks that need a real phone (no AI model, no key):
#  BOT2-c  JoyBrush's and the lobby's Joybot chats offer ideas that fit (pictures + JoybotSay log).
#  BOT5-c  idle: a chat left alone for 100 s keeps moving (JoybotLife acts / drifts at rising seconds) - the 12-04 freeze fix.
#  BOT5-d  a new first (the door's milestone) -> he shows off as he lands in the chat, the moves three quick taps play;
#          closing a chat in the lobby -> he swoops home (screen recordings).
#  BOT4-a  "is Capture running" / "is it recording" answered from the recorder (no model).
# Touches nothing of the owner's: a new JoyBrush drawing, the door's "TEST door" Studio project (to the Trash at the end).
$ph = "__PH__"; $apk = "__APK__"; $sha = "__SHA__"
. "__LIB__"
if (-not (Install-Build)) { exit 0 }
function Say-Log { return (Invoke-Phone adb logcat -d -s JoybotSay:I) }

$size = Invoke-Phone adb shell wm size
$m = [regex]::Matches($size, '(\d+)x(\d+)') | Select-Object -Last 1
$sw = [int]$m.Groups[1].Value; $sh = [int]$m.Groups[2].Value
Add-Result "INFO screen ${sw}x${sh}"

# ---------- BOT2-c: JoyBrush's Joybot chat ----------
Invoke-Phone adb logcat -c | Out-Null
Invoke-Phone adb shell am force-stop $pkg | Out-Null; Start-Sleep 2
Door "joybrush-new"; Start-Sleep 14
foreach ($w in @('^Got it', '^Not now', '^Skip')) { if (Tap-Words $w 3) { Start-Sleep 2 } }
if (Tap-Words '^Joybot' 10) {
    Start-Sleep 3; Shot "c_00_joybrush_corner"   # his corner: the menu, with Ask Joybot... under it
    if (Tap-Words '^Send$' 6) { Start-Sleep 6; Shot "c_01_joybrush_chat"; Add-Result "LOOK BOT2-c c_01_joybrush_chat: JoyBrush ideas (layers, frames, brush, shapes)" }
    else { Add-Result "FAIL BOT2-c no Send beside Ask Joybot in JoyBrush's corner (c_00_joybrush_corner.png)" }
}
else { Shot "c_01_joybrush_no_button"; Add-Result "FAIL BOT2-c no Joybot button found in JoyBrush (c_01_joybrush_no_button.png)" }
Save-Text "c_01_say.txt" (Say-Log)
Invoke-Phone key KEYCODE_BACK | Out-Null; Start-Sleep 2; Invoke-Phone key KEYCODE_HOME | Out-Null; Start-Sleep 2

# ---------- BOT2-c lobby chat + BOT5-d swoop home ----------
Invoke-Phone adb logcat -c | Out-Null
Door "lobby"; Start-Sleep 8
Shot "c_02_lobby"
$orb = Get-Nodes | Where-Object { $_.Desc -match '(?i)joybot' -or $_.Text -match '(?i)^joybot' } | Select-Object -First 1
$ox = if ($orb) { $orb.X } else { [int]($sw * 0.944) }; $oy = if ($orb) { $orb.Y } else { [int]($sh * 0.047) }
Add-Result "INFO lobby Joybot at $ox,$oy ($(if ($orb) { 'by label' } else { 'by position' }))"
Invoke-Phone tap $ox $oy | Out-Null; Start-Sleep 5
Shot "c_03_lobby_chat"
Save-Text "c_03_say.txt" (Say-Log)
Add-Result "LOOK BOT2-c c_03_lobby_chat: the lobby's guide ideas (make something, find work, show around)"
Start-Process -FilePath "powershell.exe" -ArgumentList @("-NoProfile", "-Command", "& '$ph' shell-write screenrecord --time-limit 6 /sdcard/TEST_home.mp4") -WindowStyle Hidden | Out-Null
Start-Sleep 1
Invoke-Phone key KEYCODE_BACK | Out-Null; Start-Sleep 7
Invoke-Phone adb pull /sdcard/TEST_home.mp4 (Join-Path $Out "d_home.mp4") | Out-Null
Invoke-Phone shell-write rm -f /sdcard/TEST_home.mp4 | Out-Null
$life = Life-Log; Save-Text "d_home_life.txt" $life
if ($life -match 'home') { Add-Result "PASS BOT5-d chat closed: a 'home' line in JoybotLife (d_home.mp4 for the look)" } else { Add-Result "LOOK BOT5-d no 'home' line; judge d_home.mp4" }
Invoke-Phone key KEYCODE_HOME | Out-Null; Start-Sleep 2

# ---------- BOT5-c idle 100 s, then BOT5-d show-off ----------
Invoke-Phone adb logcat -c | Out-Null
Invoke-Phone adb shell am force-stop $pkg | Out-Null; Start-Sleep 2
Door "joybot-chat" @("--es", "chat_room", "STUDIO"); Start-Sleep 6
$t0 = Get-Date
foreach ($s in @(5, 35, 65, 98)) { while (((Get-Date) - $t0).TotalSeconds -lt $s) { Start-Sleep 1 }; Shot ("idle_{0:d3}s" -f $s) }
$life = Life-Log; Save-Text "idle_life.txt" $life
$acts = @([regex]::Matches($life, '(act|drift) (\S+) at (\d+) s') | ForEach-Object { [pscustomobject]@{ Kind = $_.Groups[1].Value; Name = $_.Groups[2].Value; At = [int]$_.Groups[3].Value } })
$late = @($acts | Where-Object { $_.At -ge 40 })
Add-Result "INFO idle: $($acts.Count) acts/drifts in 100 s: $(($acts | ForEach-Object { "$($_.Name)@$($_.At)s" }) -join ', ')"
if ($acts.Count -ge 2 -and $late.Count -ge 1) { Add-Result "PASS BOT5-c he kept moving while left alone (acts still coming after 40 s; idle_*.png)" } else { Add-Result "FAIL BOT5-c too few idle acts ($($acts.Count), $($late.Count) after 40 s): idle_life.txt" }
# Three quick taps cannot be sent from a phone shell (input tap is too slow; sendevent is refused on the Note 9), so the
# door marks a new first ("milestone"), which he shows off for as he lands in the chat: the same moves as for three taps.
$moves = @()
foreach ($k in 1..2) {
    Invoke-Phone adb logcat -c | Out-Null
    Invoke-Phone adb shell am force-stop $pkg | Out-Null; Start-Sleep 2
    Start-Process -FilePath "powershell.exe" -ArgumentList @("-NoProfile", "-Command", "& '$ph' shell-write screenrecord --time-limit 8 /sdcard/TEST_show.mp4") -WindowStyle Hidden | Out-Null
    Start-Sleep 1
    Door "joybot-chat" @("--es", "chat_room", "STUDIO", "--es", "milestone", ("TEST show-off {0} {1}" -f (Get-Date -Format 'MMddHHmmss'), $k)); Start-Sleep 9
    Invoke-Phone adb pull /sdcard/TEST_show.mp4 (Join-Path $Out "d_show_$k.mp4") | Out-Null
    Invoke-Phone shell-write rm -f /sdcard/TEST_show.mp4 | Out-Null
    $life = Life-Log; Save-Text "d_show_life_$k.txt" $life
    $mm = [regex]::Match($life, 'show-off (\w+) for')
    if ($mm.Success) { $moves += $mm.Groups[1].Value } else { Add-Result "FAIL BOT5-d no show-off line after a milestone (d_show_life_$k.txt)" }
}
if ($moves.Count -ge 1) { Add-Result "PASS BOT5-d he showed off on landing: $($moves -join ', ') (d_show_*.mp4 for the look)" }
Invoke-Phone key KEYCODE_HOME | Out-Null; Start-Sleep 2

# ---------- BOT4-a: "is Capture running" answered from the real recorder, no model ----------
foreach ($qq in @("is Capture running", "is it recording")) {
    Invoke-Phone adb logcat -c | Out-Null
    Door "joybot-chat" @("--es", "chat_room", "LOBBY", "--es", "ask", $qq); Start-Sleep 6
    $say = Invoke-Phone adb logcat -d -s JoybotSay:I JoybotDone:I
    $tag = ($qq -replace '\W', '_')
    Save-Text "a_$tag.txt" $say; Shot "a_$tag"
    if ($say -match '(?i)not recording|is recording|recording now') { Add-Result "PASS BOT4-a '$qq' answered from the recorder: $((([regex]::Match($say, '(?i)[^\r\n]*recording[^\r\n]*')).Value -replace '^.*JoybotSay:\s*','').Trim()) (a_$tag.png)" }
    else { Add-Result "FAIL BOT4-a '$qq' got no recorder answer (a_$tag.txt)" }
}
Invoke-Phone key KEYCODE_HOME | Out-Null; Start-Sleep 2

# BOT2-f (pen / mouse hover) is not here: a phone shell cannot hover (sendevent is refused on the Note 9; input has no hover).
# It is an owner look with an S Pen.
Invoke-Phone key KEYCODE_HOME | Out-Null; Start-Sleep 2
Door "studio-cleanup-test" @("-e", "project", "TEST door"); Start-Sleep 3
Crash-Check
Invoke-Phone key KEYCODE_HOME | Out-Null
exit 0
