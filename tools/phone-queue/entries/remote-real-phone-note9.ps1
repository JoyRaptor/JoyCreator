param([string]$Out)
# DEVICE: note9 (a real camera and microphone; the emulator has neither)
# Remote on a real phone with a real browser: this PC's Edge reaches the phone's own server through a forwarded USB port.
# The server's rules are not touched: it accepts an address made of numbers and still wants the pairing code from the card.
# Checks: the card's plain warning, the code, the live picture and sound, Record and Stop from the browser, and that the take
# on the phone plays, has a picture and has sound. Phone volume 0. No picture of the room is kept, only numbers.
# NOT proven here: a second device over Wi-Fi, Trust this Wi-Fi, two phones.
$ErrorActionPreference = "Continue"
$tree = "C:\+Projects\JoyCreator\.claude\worktrees\friendly-curie-e8c566"
$ph = "$tree\tools\phone.ps1"
$apk = "APK_PATH"
. "$tree\tools\phone-queue\lib\ui-lib.ps1"
$pkgName = "com.fadcam.beta"
$door = "$pkgName/com.fadcam.ui.RoomDoorActivity"
$port = 18080
New-Item -ItemType Directory -Force $Out | Out-Null
$result = Join-Path $Out "result.txt"
function Add-Result([string]$s) { Add-Content -Path $result -Value $s -Encoding utf8 }
function Invoke-Sh([string]$c) { & $ph adb shell $c }
function Get-Takes { @(Invoke-Sh "find '/sdcard/Joy Creator' '/sdcard/Android/data/$pkgName/files' -name '*.mp4' -mmin -30 2>/dev/null" | ForEach-Object { "$_".Trim() } | Where-Object { $_ -like "/*.mp4" }) }
function Find-Node([string]$pattern) { Get-UiNodes | Where-Object { $_.Label -match $pattern } | Select-Object -First 1 }

& $ph holds | Out-Null
if ($LASTEXITCODE -ne 0) { Add-Result "FAIL setup: not holding the phone"; exit 0 }
$focus = (Invoke-Sh "dumpsys window | grep mCurrentFocus") -join " "
if ($focus -match "JoyBrush|joybrush|com\.google|gms|permissioncontroller") { Add-Result "FAIL setup: something else is in front ($focus); nothing touched"; exit 0 }
& $ph key 3 | Out-Null
& $ph shell-write "media volume --stream 3 --set 0" *> $null
& $ph install $apk *> (Join-Path $Out "install-app.txt")
if ((Get-Content (Join-Path $Out "install-app.txt") -Raw) -notmatch "Success|same build") { Add-Result "FAIL setup: install (install-app.txt)"; exit 0 }
$perm = (Invoke-Sh "dumpsys package $pkgName | grep -E 'android.permission.(CAMERA|RECORD_AUDIO): granted'") -join " "
if (([regex]::Matches($perm, "granted=true")).Count -lt 2) { Add-Result "FAIL setup: camera or microphone not allowed on this phone; not asking"; exit 0 }
Invoke-Sh "am force-stop $pkgName" | Out-Null; Start-Sleep 2
& $ph adb logcat -c | Out-Null

& $ph shell-write am broadcast -n "$pkgName/com.fadcam.services.TakeNameProbe" -e test on | Out-Null      # my takes are named TEST, so they can be removed
$before = Get-Takes
$mine = @()
$forwarded = $false
$reached = $false
try {
    & $ph shell-write am start -W -n $door -e room remote | Out-Null; Start-Sleep 8
    $on = Find-Node "Turn Remote on"
    if (-not $on) { [void](Tap-Label "^Got it"); Start-Sleep 2; $on = Find-Node "Turn Remote on" }
    if (-not $on) { Save-Labels "labels_no_ring" | Out-Null; & $ph shot (Join-Path $Out "00_no_ring.png") | Out-Null; throw "the Remote card did not open (labels_no_ring.txt)" }
    & $ph shot (Join-Path $Out "01_card_off.png") | Out-Null
    if (Find-Node "Others on the same Wi-Fi could see what Remote sends") { Add-Result "PASS the card says, before Remote is on, that others on the Wi-Fi could see it" } else { Add-Result "FAIL the card does not say that others on the Wi-Fi could see it" }

    & $ph tap $on.X $on.Y | Out-Null; Start-Sleep 5
    $nodes = Get-UiNodes
    if (-not ($nodes | Where-Object { $_.Label -match "Turn Remote off" })) { throw "the ring did not turn Remote on" }
    Add-Result "PASS the ring turns Remote on, also without Wi-Fi"
    $code = $null                                             # never written to a file
    foreach ($n in $nodes) { if ($n.Label -match '^(\d{3}) (\d{3})\|') { $code = $Matches[1] + $Matches[2]; break } }
    if (-not $code) { throw "no pairing code on the card" }

    # The server takes the first free port from 8080 up.
    $at = 0
    foreach ($p in 8080..8089) { if ((Invoke-Sh "cat /proc/net/tcp6 /proc/net/tcp") -match (":{0:X4} 0+:0000 0A" -f $p)) { $at = $p; break } }
    if (-not $at) { throw "nothing listens on 8080 to 8089" }
    $said = (& $ph adb forward "tcp:$port" "tcp:$at" 2>&1 | Out-String).Trim()
    $forwarded = $true
    $line = @(Invoke-Sh "cat /proc/net/tcp6 /proc/net/tcp") -match (":{0:X4} 0+:0000 0A" -f $at) | Select-Object -First 1
    $owner = if ("$line" -match ' 0A \S+ \S+ \S+\s+(\d+)') { $Matches[1] } else { "?" }
    $app = if ((Invoke-Sh "dumpsys package $pkgName | grep userId=") -join " " -match 'userId=(\d+)') { $Matches[1] } else { "?" }
    Add-Result "INFO the server is on port $at, opened by user $owner (our app is $app); forward said '$said'"

    # Can this PC reach it at all? If not, say where it stops before the browser is blamed.
    $reached = $false
    for ($i = 1; $i -le 6 -and -not $reached; $i++) {
        $try = (& cmd /c "curl.exe -s -S -m 8 -o NUL -w %{http_code} http://127.0.0.1:$port/ 2>&1") -join " "
        if ($try -match '^200') { $reached = $true } else { Add-Result "INFO try ${i}: this PC got '$try'"; Start-Sleep 2 }
    }
    if (-not $reached) {
        foreach ($to in "127.0.0.1", "::1") { Add-Result "INFO from inside the phone, ${to}: '$((Invoke-Sh "printf 'GET / HTTP/1.0\r\nHost: 127.0.0.1\r\n\r\n' | nc -w 5 $to $at | head -n 1") -join ' ')'" }
        throw "the PC cannot reach the phone's server over USB"
    }
    Add-Result "PASS this PC reaches the phone's page over USB"

    $env:REMOTE_CODE = $code
    & node "$tree\tools\phone-checks\remote_browser.js" "http://127.0.0.1:$port" $Out 25 front | ForEach-Object { Add-Result "$_" }
    Remove-Item Env:REMOTE_CODE -ErrorAction SilentlyContinue
    Start-Sleep 4

    # The take itself.
    $mine = @(Get-Takes | Where-Object { $before -notcontains $_ })
    if ($mine.Count -gt 3) { Add-Result "FAIL the take: $($mine.Count) new files, the list before was not complete; none treated as mine"; $mine = @() }
    elseif ($mine.Count -eq 0) { Add-Result "FAIL the take: no file on the phone" }
    foreach ($f in $mine) {
        $local = Join-Path $Out "take.mp4"
        & $ph adb pull $f $local 2>&1 | Out-Null
        $sec = 0.0; [void][double]::TryParse("$(& ffprobe -v error -show_entries format=duration -of csv=p=0 $local 2>$null)".Trim(), [ref]$sec)
        $video = "$(& ffprobe -v error -select_streams v -count_packets -show_entries stream=codec_name,width,height,nb_read_packets -of csv=p=0 $local 2>$null)".Trim()
        $audio = "$(& ffprobe -v error -select_streams a -count_packets -show_entries stream=codec_name,nb_read_packets -of csv=p=0 $local 2>$null)".Trim()
        $word = if ($sec -ge 18) { "PASS" } else { "FAIL" }
        Add-Result "$word the take: plays $([math]::Round($sec, 1)) s, picture $video, sound $audio"
        $said = (& cmd /c "ffmpeg -hide_banner -i `"$local`" -vn -af volumedetect -f null - 2>&1") -join "`n"
        $mean = if ($said -match 'mean_volume: (-?[\d.]+) dB') { [double]$Matches[1] } else { -999 }
        $max = if ($said -match 'max_volume: (-?[\d.]+) dB') { [double]$Matches[1] } else { -999 }
        $word = if ($max -gt -80) { "PASS" } else { "FAIL" }  # digital silence reads -91; a quiet room is far above it
        Add-Result "$word the take has its sound: average $mean dB, loudest $max dB"
        $light = (& cmd /c "ffmpeg -hide_banner -v info -i `"$local`" -an -vf fps=1,signalstats,metadata=print:key=lavfi.signalstats.YAVG -f null - 2>&1") -join "`n"
        $y = @([regex]::Matches($light, 'YAVG=([\d.]+)') | ForEach-Object { [double]$_.Groups[1].Value })
        if ($y.Count) { Add-Result "INFO the take's picture: brightness $([math]::Round(($y | Measure-Object -Average).Average, 0)) of 255" }
        Remove-Item -LiteralPath $local -ErrorAction SilentlyContinue      # (the camera saw a room: only the numbers are kept)
    }

    if (Tap-Label "Turn Remote off") {
        Start-Sleep 4
        $code401 = & curl.exe -s -m 5 -o NUL -w "%{http_code}" "http://127.0.0.1:$port/"
        if (-not $reached) { Add-Result "VOID turned off: it was never reached" } elseif ($code401 -eq "000") { Add-Result "PASS turned off on the phone, the browser reaches nothing" } else { Add-Result "FAIL turned off, but the server still answers ($code401)" }
    } else { Add-Result "FAIL no Turn Remote off on the card" }
}
catch { Add-Result ("FAIL run: " + $_.Exception.Message) }
finally {
    Remove-Item Env:REMOTE_CODE -ErrorAction SilentlyContinue
    if ($forwarded) { & $ph adb forward --remove "tcp:$port" | Out-Null }
    & $ph adb logcat -d -v time | Where-Object { $_ -match "RecordingService|GLRecordingPipeline|CameraTake|TakeFilm|RemoteStream|RemoteHttp|WholePicture|AndroidRuntime" } | Set-Content (Join-Path $Out "log.txt") -Encoding utf8
    if ((& $ph adb logcat -d -b crash | Out-String) -match [regex]::Escape($pkgName)) { Add-Result "FAIL a crash (log.txt)" } else { Add-Result "PASS no crash" }
    & $ph shell-write am start -n "$pkgName/com.fadcam.RecordingStopActivity" *> $null      # only matters if a take is still running
    Start-Sleep 4
    $mine = @(Get-Takes | Where-Object { $before -notcontains $_ })
    Invoke-Sh "am force-stop $pkgName" | Out-Null
    if ($mine.Count -le 3) { foreach ($f in $mine) { & $ph adb shell "rm -f '$f'" *>> (Join-Path $Out "cleanup.txt") } }
    & $ph shell-write am broadcast -n "$pkgName/com.fadcam.services.TakeNameProbe" -e test off | Out-Null
    Add-Result "INFO my takes: $($mine.Count) made, $(@(Get-Takes | Where-Object { $mine -contains $_ }).Count) still on the phone (the delete guard decides)"
    & $ph shell-write "media volume --stream 3 --set 0" *> $null
    & $ph key 3 | Out-Null
}
exit 0
