param([string]$Out)
# PORTABLE (any queue device). PERF-a / AUD-RAIN on a real phone (the x86 emulator's ARM translation kills the app before
# an instrumented test starts): the debug door runs the live Voice chain ("Enhance voice") on speech in rain and, as the
# control, the same chain without the noise suppressor (the chain before PERF-a). One log line: the scores and the cost.
#   PASS when the chain's output is not worse than its input and it costs under 25% of real time.
# No taps, no screen reading; the app is stopped and the phone left on Home.
$wt = "C:\+Projects\JoyCreator\.claude\worktrees\studio-patterns-9bd7ed"
$ph = "$wt\tools\phone.ps1"; $pkg = "com.fadcam.beta"
$apk = "C:\+Projects\JoyCreator\.claude\worktrees\studio-patterns-9bd7ed\build\cloud\joycreator-defaultDebug-174a38b57\app-default-arm64-v8a-debug.apk"
New-Item -ItemType Directory -Force $Out | Out-Null
$res = Join-Path $Out "result.txt"; Set-Content -Path $res -Value @() -Encoding utf8
function Add-Result([string]$line) { Add-Content -Path $res -Value $line -Encoding utf8; Write-Output $line }

& $ph install $apk | Out-Null
& $ph adb shell am force-stop $pkg | Out-Null
& $ph adb logcat -c | Out-Null
& $ph adb shell am start -n "$pkg/com.fadcam.ui.RoomDoorActivity" -e room rain-voice | Out-Null
$line = $null
for ($i = 0; $i -lt 180; $i += 5) {
    Start-Sleep 5
    $l = (& $ph adb logcat -d -s RainVoiceEmu:* | Out-String)
    $m = [regex]::Match($l, 'rain-voice: .+')
    if ($m.Success) { $line = $m.Value.Trim(); break }
}
Set-Content -Path (Join-Path $Out "log.txt") -Value (& $ph adb logcat -d -s RainVoiceEmu:* | Out-String) -Encoding utf8
$model = (& $ph adb shell getprop ro.product.model | Out-String).Trim()
Add-Result "INFO device model: $model"
if (-not $line) { Add-Result "FAIL the rain check gave no answer in 180 s (see log.txt)" }
elseif ($line -match 'did not finish') { Add-Result "FAIL $line" }
else {
    $in = [double]([regex]::Match($line, 'in ([+-][0-9.]+) dB').Groups[1].Value)
    $out = [double]([regex]::Match($line, 'Voice chain out ([+-][0-9.]+) dB').Groups[1].Value)
    $old = [double]([regex]::Match($line, 'before PERF-a: ([+-][0-9.]+) dB').Groups[1].Value)
    $rt = [double]([regex]::Match($line, '([0-9.]+)% of real time').Groups[1].Value)
    Add-Result ("{0} the Voice chain does not make speech in rain worse: in {1:+0.00;-0.00} dB, out {2:+0.00;-0.00} dB" -f $(if ($out -ge $in) { "PASS" } else { "FAIL" }), $in, $out)
    Add-Result ("{0} control: the chain before PERF-a made it worse ({1:+0.00;-0.00} dB from {2:+0.00;-0.00})" -f $(if ($old -lt $in) { "PASS" } else { "FAIL" }), $old, $in)
    Add-Result ("{0} cheap enough to run live: {1:N1}% of real time (limit 25%)" -f $(if ($rt -lt 25) { "PASS" } else { "FAIL" }), $rt)
}
& $ph adb shell am force-stop $pkg | Out-Null
& $ph adb shell input keyevent 3 | Out-Null
exit 0
