param([string]$Out)
# DEVICE: note9
# STALL-MIN: 45
# An hour of film, 300 clips, 20 lanes (StudioFullFilmTest): how long the screen stands still, before and after. Media volume 0. A TEST project only.
$tests = "com.fadcam.ui.faditor.motion.emu."
$ErrorActionPreference = "Continue"
$ph = "C:\+Projects\JoyCreator\.claude\worktrees\stu8h-edit-bracket-ac6239\tools\phone.ps1"
$adb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
$runner = "com.fadcam.beta.test/androidx.test.runner.AndroidJUnitRunner"
New-Item -ItemType Directory -Force $Out | Out-Null
$result = Join-Path $Out "result.txt"
Set-Content -Path $result -Value @() -Encoding utf8
function Add-Result([string]$s) { Add-Content -Path $result -Value $s -Encoding utf8 }
$ser = (& $ph serial | Select-Object -Last 1).Trim()
if (-not $ser) { Add-Result "FAIL setup: no device serial"; exit 0 }
function Invoke-Sh([string]$c) { & $adb -s $ser shell $c }
$focus = (Invoke-Sh "dumpsys window | grep mCurrentFocus") -join " "
if ($focus -match "com\.google|gms|permissioncontroller|systemui|JoyBrush|joybrush") { Add-Result "FAIL setup: $focus is in front; nothing touched"; exit 0 }

function Invoke-Build([string]$name, [string]$apk, [string]$tapk) {
    & $ph key 3 | Out-Null
    Start-Sleep -Seconds 2
    & $ph install $apk *> (Join-Path $Out "install-$name.txt")
    for ($t = 0; $t -lt 3; $t++) {
        $said = (& $ph adb install -r -t $tapk 2>&1 | Out-String); "try $t exit $LASTEXITCODE`n$said" | Add-Content (Join-Path $Out "install-$name-test.txt") -Encoding utf8
        if ($said -match "Success") { break }; Start-Sleep 5
    }
    foreach ($p in @(@("com.fadcam.beta", $apk), @("com.fadcam.beta.test", $tapk))) {
        $want = (Get-FileHash -LiteralPath $p[1] -Algorithm SHA256).Hash.ToLower()
        $have = ""
        for ($t = 0; $t -lt 5 -and $have -ne $want; $t++) {
            if ($t) { Start-Sleep 5 }
            $said = (Invoke-Sh "pm path $($p[0])" | Out-String); $path = if ($said -match 'package:(\S+base\.apk)') { $Matches[1] } else { "" }
            $sum = if ($path) { (Invoke-Sh "sha256sum $path" | Out-String) } else { "" }
            $have = ("$sum".Trim() -split '\s+')[0].ToLower()
            "guard try $t $($p[0]): path [$path] sum [$($sum.Trim())] want $want" | Add-Content (Join-Path $Out "guard.txt") -Encoding utf8
        }
        if ($have -ne $want) { Add-Result "FAIL ${name}: $($p[0]) on the phone is not the queued build; not run"; return }
    }
    Invoke-Sh "cmd media_session volume --stream 3 --set 0" | Out-Null
    foreach ($r in @("StudioFullFilmTest")) {
        & $adb -s $ser logcat -c
        $o = & $ph adb shell "am instrument -w -r -e class $tests$r $runner"
        $o | Set-Content (Join-Path $Out "instrument-$name-$r.txt")
        $log = & $adb -s $ser logcat -d
        $log | Set-Content (Join-Path $Out "logcat-$name-$r.txt")
        foreach ($l in ($log | Where-Object { $_ -match "MotionEmu *:" })) { Add-Result ("INFO $name $r " + ($l -replace '^.*?MotionEmu *: ', '')) }
        if (($o -join "`n") -match "OK \(\d+ tests?\)") { Add-Result "RESULT $name ${r}: right" } else {
            Add-Result ("RESULT $name ${r}: " + (($o | Where-Object { $_ -match "AssertionError|Exception|crashed" } | Select-Object -First 1)))
        }
        & $ph key 3 | Out-Null
        Start-Sleep -Seconds 3
    }
}

$apk = "C:\Temp\phone-queue\apk\stu-full"
$bat = (Invoke-Sh "dumpsys battery | grep -m1 '^  temperature'") -join " "
foreach ($side in @("old", "new")) { Invoke-Build $side "$apk-$side\app-default-arm64-v8a-debug.apk" "$apk-$side\app-default-debug-androidTest.apk" }
Add-Result "INFO temperature before $bat after $((Invoke-Sh "dumpsys battery | grep -m1 '^  temperature'") -join ' ')"
New-Item -ItemType Directory -Force (Join-Path $Out "pictures") | Out-Null
foreach ($f in (Invoke-Sh "run-as com.fadcam.beta find files/motion-emu/TEST-full -name '*.png' -mmin -60")) {
    $f = "$f".Trim(); if (-not $f) { continue }
    $b = (Invoke-Sh "run-as com.fadcam.beta base64 $f") -join ""
    try { [IO.File]::WriteAllBytes((Join-Path $Out ("pictures\" + ($f -replace "^files/motion-emu/", "" -replace "/", "__"))), [Convert]::FromBase64String($b)) } catch { Add-Result "INFO picture $f not read" }
}
if (Get-Content $result | Where-Object { $_ -match "^RESULT new.*right$" }) { Add-Result "PASS all right" } else { Add-Result "FAIL see RESULT" }
& $ph key 3 | Out-Null
exit 0
