param([string]$Out)
# DEVICE: note9
# STALL-MIN: 20
# VOX-1: the voice clean-up bench (VoiceCleanBenchActivity, debug only, no saved setting changed): DeepFilterNet3 on 60 s
# of made-up noisy speech at 4 and 1 threads, the four new bakes (noise, hum & ring, good mic, do it all) end to end on
# 30 s, and UVR DeNoise-Lite's network for 60 s when its ONNX file is pushed. Phone temperature every 30 s.
# Results: result.txt (PASS/FAIL/TIME lines), bench.txt, temps.txt, logcat.txt.
$ErrorActionPreference = "Continue"
$ph = "C:\+Projects\JoyCreator\.claude\worktrees\nostalgic-bhabha-b226ee\tools\phone.ps1"
$Apk = "C:\+Projects\JoyCreator\.claude\worktrees\nostalgic-bhabha-b226ee\build\cloud\joycreator-defaultDebug-135d9a95c\app-default-arm64-v8a-debug.apk"
$Lite = "C:\Temp\voice-bakeoff\downloads\denoise-lite-onnx\denoise_lite.onnx"
$LiteShape = "C:\Temp\voice-bakeoff\downloads\denoise-lite-onnx\denoise_lite_shape.txt"
$Pkg = "com.fadcam.beta"
$Vox = "/sdcard/Android/data/$Pkg/files/vox"
New-Item -ItemType Directory -Force $Out | Out-Null
$res = Join-Path $Out "result.txt"
function Add-Result([string]$l) { Add-Content -LiteralPath $res -Value $l }
$temps = Join-Path $Out "temps.txt"
$tempJob = Start-Job -ScriptBlock {
    param($ph, $f)
    while ($true) {
        $t = & $ph adb shell dumpsys battery 2>$null | Select-String 'temperature:\s*(\d+)'
        if ($t) { Add-Content -LiteralPath $f -Value ("{0:HH:mm:ss} {1:N1} C" -f (Get-Date), ([double]$t.Matches[0].Groups[1].Value / 10)) }
        Start-Sleep 30
    }
} -ArgumentList $ph, $temps
try {
    $inst = & $ph install $Apk 2>&1 | Out-String
    if ($inst -notmatch "Success|skipped") { Add-Result "FAIL install: $inst"; exit 0 }
    Add-Result "PASS install"
    & $ph shell-write am force-stop $Pkg | Out-Null; Start-Sleep 2
    & $ph shell-write mkdir -p $Vox | Out-Null
    if ((Test-Path -LiteralPath $Lite) -and (Test-Path -LiteralPath $LiteShape)) {
        & $ph adb push $Lite "$Vox/denoise_lite.onnx" | Out-Null
        & $ph adb push $LiteShape "$Vox/denoise_lite_shape.txt" | Out-Null
        Add-Result "NOTE pushed UVR DeNoise-Lite for timing"
    } else { Add-Result "NOTE no DeNoise-Lite ONNX on the PC; its timing is skipped" }
    & $ph adb logcat -c | Out-Null
    & $ph shell-write am start -n "$Pkg/com.fadcam.ui.faditor.audio.VoiceCleanBenchActivity" 2>&1 | Out-String | Out-File (Join-Path $Out "start.txt")
    $done = $false
    for ($i = 0; $i -lt 300; $i++) {
        Start-Sleep 4
        $l = & $ph adb logcat -d -s VOXBENCH 2>&1 | Out-String
        if ($l -match 'VOXBENCH DONE') { $done = $true; break }
    }
    $l | Out-File (Join-Path $Out "bench.txt")
    & $ph shot (Join-Path $Out "bench_screen.png") | Out-Null
    if (-not $done) { Add-Result "FAIL the bench did not finish in 20 min" }
    foreach ($line in ($l -split "`n")) {
        $m = $line -replace '^.*VOXBENCH:\s*', ''
        if ($m -match '^(dfn3|echo|denoise-lite)') { Add-Result "TIME $m" }
        elseif ($m -match '^bake \S+: OK') { Add-Result "PASS $m" }
        elseif ($m -match '^bake \S+: FAIL|^ERROR') { Add-Result "FAIL $m" }
        elseif ($m -match '^cores') { Add-Result "NOTE $m" }
    }
}
finally {
    Stop-Job $tempJob -ErrorAction SilentlyContinue; Remove-Job $tempJob -Force -ErrorAction SilentlyContinue
    $log = & $ph adb logcat -d 2>&1 | Out-String
    $log | Out-File (Join-Path $Out "logcat.txt")
    if ($log -match "FATAL EXCEPTION") { Add-Result "FAIL crash in logcat" } else { Add-Result "PASS no crash" }
    & $ph shell-write rm -f "$Vox/denoise_lite.onnx" "$Vox/denoise_lite_shape.txt" | Out-Null
    & $ph shell-write am force-stop $Pkg | Out-Null
    & $ph key KEYCODE_HOME | Out-Null
}
exit 0
