param([string]$Out)
# DEVICE: note9 (the S Pen, the real GPU, the phone layout; the tablet and Fold are offline)
# Joybot closeout 12-17, Note 9. Looks that need a real phone (no AI model, no key):
#  BOT2-c  JoyBrush's and the lobby's Joybot chats offer ideas that fit (pictures + JoybotSay log).
#  BOT5-c  idle: a chat left alone for 100 s keeps moving (JoybotLife acts / drifts at rising seconds) - the 12-04 freeze fix.
#  BOT5-d  three quick taps on him in the chat (real touch events, sendevent, 120 ms apart) -> a show-off move; closing a
#          chat in the lobby -> he swoops home (screen recordings).
#  BOT2-f  an S Pen hover (real pen input device, sendevent: pen tool in range, no touch) over Studio's Joybot button shows
#          its hover label (a Tooltip window, read from dumpsys) - the stylus path a person's S Pen takes.
# Touches nothing of the owner's: a new JoyBrush drawing, the door's "TEST door" Studio project (to the Trash at the end).
$ph = "__PH__"; $apk = "__APK__"; $sha = "__SHA__"
. "__LIB__"
if (-not (Install-Build)) { exit 0 }
function Say-Log { return (Invoke-Phone adb logcat -d -s JoybotSay:I) }

# ---- input devices (read-only) ----
$gev = Invoke-Phone adb shell getevent -pl
Save-Text "getevent.txt" $gev
$devs = @(); $cur = $null
foreach ($l in ($gev -split "`r?`n")) {
    if ($l -match 'add device \d+: (\S+)') { $cur = [pscustomobject]@{ Dev = $matches[1]; Name = ""; MtX = 0; MtY = 0; X = 0; Y = 0; Pen = $false }; $devs += $cur; continue }
    if (-not $cur) { continue }
    if ($l -match 'name:\s+"([^"]*)"') { $cur.Name = $matches[1] }
    if ($l -match 'ABS_MT_POSITION_X\s*:.*max (\d+)') { $cur.MtX = [int]$matches[1] }
    if ($l -match 'ABS_MT_POSITION_Y\s*:.*max (\d+)') { $cur.MtY = [int]$matches[1] }
    if ($l -match '^\s+(ABS \(0003\):\s+)?ABS_X\s*:.*max (\d+)') { $cur.X = [int]$matches[2] }
    if ($l -match '^\s+ABS_Y\s*:.*max (\d+)') { $cur.Y = [int]$matches[1] }
    if ($l -match 'BTN_TOOL_PEN|BTN_DIGI') { $cur.Pen = $true }   # 0x140: getevent -p names it BTN_DIGI on Samsung's sec_e-pen
}
$touch = $devs | Where-Object { $_.MtX -gt 0 -and $_.Name -match 'touch' } | Select-Object -First 1
$pen = $devs | Where-Object { $_.Pen -and $_.X -gt 0 } | Sort-Object { $_.Name -match 'virtual' } | Select-Object -First 1   # the real pen before a virtual one
$size = Invoke-Phone adb shell wm size
$m = [regex]::Matches($size, '(\d+)x(\d+)') | Select-Object -Last 1
$sw = [int]$m.Groups[1].Value; $sh = [int]$m.Groups[2].Value
Add-Result "INFO screen ${sw}x${sh}; touch $($touch.Dev) '$($touch.Name)' max $($touch.MtX)x$($touch.MtY); pen $($pen.Dev) '$($pen.Name)' max $($pen.X)x$($pen.Y)"
function Push-Run([string]$name, [string[]]$lines) {
    $f = Join-Path $Out $name
    [IO.File]::WriteAllText($f, (($lines -join "`n") + "`n"), (New-Object System.Text.UTF8Encoding($false)))
    Invoke-Phone adb push $f "/data/local/tmp/$name" | Out-Null
    return (Invoke-Phone shell-write "sh /data/local/tmp/$name")
}
function Tap3-Lines([int]$x, [int]$y) {
    $tx = [int]($x * ($touch.MtX + 1) / $sw); $ty = [int]($y * ($touch.MtY + 1) / $sh); $d = $touch.Dev; $o = @()
    foreach ($k in 1..3) {
        $o += "sendevent $d 3 57 $(900 + $k)"; $o += "sendevent $d 3 53 $tx"; $o += "sendevent $d 3 54 $ty"; $o += "sendevent $d 3 48 6"
        $o += "sendevent $d 1 330 1"; $o += "sendevent $d 0 0 0"; $o += "sleep 0.05"
        $o += "sendevent $d 3 57 4294967295"; $o += "sendevent $d 1 330 0"; $o += "sendevent $d 0 0 0"; $o += "sleep 0.12"
    }
    return $o
}

# ---------- BOT2-c: JoyBrush's Joybot chat ----------
Invoke-Phone adb logcat -c | Out-Null
Invoke-Phone adb shell am force-stop $pkg | Out-Null; Start-Sleep 2
Door "joybrush-new"; Start-Sleep 14
foreach ($w in @('^Got it', '^Not now', '^Skip')) { if (Tap-Words $w 3) { Start-Sleep 2 } }
if (Tap-Words '^Joybot' 10) { Start-Sleep 5; Shot "c_01_joybrush_chat"; Add-Result "LOOK BOT2-c c_01_joybrush_chat: JoyBrush ideas (layers, frames, brush, shapes)" }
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

# ---------- BOT5-c idle 100 s, then BOT5-d three quick taps, in one chat ----------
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
$bot = Get-Nodes | Where-Object { ($_.Desc -match '(?i)^joybot') -and $_.Y -gt ($sh * 0.6) } | Select-Object -First 1
$bx = if ($bot) { $bot.X } else { [int]($sw * 0.085) }; $by = if ($bot) { $bot.Y } else { [int]($sh * 0.89) }
Add-Result "INFO chat Joybot at $bx,$by ($(if ($bot) { 'by label' } else { 'by position' }))"
if ($touch) {
    Invoke-Phone adb logcat -c | Out-Null
    Start-Process -FilePath "powershell.exe" -ArgumentList @("-NoProfile", "-Command", "& '$ph' shell-write screenrecord --time-limit 6 /sdcard/TEST_show.mp4") -WindowStyle Hidden | Out-Null
    Start-Sleep 1
    Save-Text "d_tap3_out.txt" (Push-Run "TEST_tap3.sh" (Tap3-Lines $bx $by))
    Start-Sleep 6
    Invoke-Phone adb pull /sdcard/TEST_show.mp4 (Join-Path $Out "d_show.mp4") | Out-Null
    Invoke-Phone shell-write rm -f /sdcard/TEST_show.mp4 /data/local/tmp/TEST_tap3.sh | Out-Null
    $life = Life-Log; Save-Text "d_show_life.txt" $life
    $mm = [regex]::Match($life, 'show-off (\w+) for three taps')
    if ($mm.Success) { Add-Result "PASS BOT5-d three quick taps: he showed off ($($mm.Groups[1].Value)); d_show.mp4 for the look" }
    elseif ($life -match 'tapped') { Add-Result "FAIL BOT5-d taps reached him (tapped) but no show-off line (d_show_life.txt)" }
    else { Add-Result "FAIL BOT5-d the taps did not reach him (d_tap3_out.txt, d_show_life.txt)" }
} else { Add-Result "FAIL BOT5-d no touchscreen device in getevent.txt" }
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

# ---------- BOT2-f: S Pen hover over Studio's Joybot button ----------
Invoke-Phone adb shell am force-stop $pkg | Out-Null; Start-Sleep 2
Door "studio-new"; Start-Sleep 14
foreach ($w in @('^Got it')) { if (Tap-Words $w 3) { Start-Sleep 2 } }
$jb = Get-Nodes | Where-Object { $_.Desc -match '^AI Assistant|(?i)joybot' } | Select-Object -First 1
if (-not $pen) { Add-Result "FAIL BOT2-f no pen input device (getevent.txt)" }
elseif (-not $jb) { Shot "f_00_studio"; Add-Result "FAIL BOT2-f Studio's Joybot button not found (f_00_studio.png)" }
else {
    $hit = $false
    foreach ($ori in @("same", "swapped", "flipped")) {
        if ($ori -eq "same") { $px = [int]($jb.X * $pen.X / $sw); $py = [int]($jb.Y * $pen.Y / $sh) }
        elseif ($ori -eq "swapped") { $px = [int]($jb.Y * $pen.X / $sh); $py = [int](($sw - $jb.X) * $pen.Y / $sw) }
        else { $px = [int](($sh - $jb.Y) * $pen.X / $sh); $py = [int]($jb.X * $pen.Y / $sw) }
        $d = $pen.Dev; $o = @("sendevent $d 1 320 1")
        foreach ($k in 0..14) { $o += "sendevent $d 3 0 $($px + ($k % 3))"; $o += "sendevent $d 3 1 $py"; $o += "sendevent $d 0 0 0"; $o += "sleep 0.1" }
        $o += "sleep 0.8"; $o += "screencap -p /sdcard/TEST_hover.png"; $o += "dumpsys window windows | grep -i -E 'tooltip|Window #' > /sdcard/TEST_hover.txt"
        $o += "sendevent $d 1 320 0"; $o += "sendevent $d 0 0 0"
        Save-Text "f_$ori.out.txt" (Push-Run "TEST_hover.sh" $o)
        Invoke-Phone adb pull /sdcard/TEST_hover.png (Join-Path $Out "f_hover_$ori.png") | Out-Null
        $w = Invoke-Phone adb shell cat /sdcard/TEST_hover.txt; Save-Text "f_windows_$ori.txt" $w
        Invoke-Phone shell-write rm -f /sdcard/TEST_hover.png /sdcard/TEST_hover.txt /data/local/tmp/TEST_hover.sh | Out-Null
        if ($w -match '(?i)tooltip') { Add-Result "PASS BOT2-f an S Pen hover ($ori axes) over '$($jb.Desc)' showed its hover label (Tooltip window; f_hover_$ori.png)"; $hit = $true; break }
        Start-Sleep 2
    }
    if (-not $hit) { Add-Result "FAIL BOT2-f no Tooltip window under a pen hover in three axis guesses (f_hover_*.png, f_windows_*.txt)" }
}
Invoke-Phone key KEYCODE_HOME | Out-Null; Start-Sleep 2
Door "studio-cleanup-test" @("-e", "project", "TEST door"); Start-Sleep 3
Crash-Check
Invoke-Phone key KEYCODE_HOME | Out-Null
exit 0
