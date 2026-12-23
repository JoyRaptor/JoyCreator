param([string]$Out)
# DEVICE: note9 (how heavy the screen is on a real graphics chip; the emulator draws in software)
# "Join as a camera" (cc.joycreator.fleet.JoinCameraActivity) opened on one real phone: does its picture draw smoothly?
# Two emulators on one machine froze on this screen (runs 51300166052, 51308717553). Needs no Wi-Fi and joins nobody.
# Films nothing and keeps no picture of the room: only frame times. NOT proven here: the join between two phones.
$ErrorActionPreference = "Continue"
$tree = "C:\+Projects\JoyCreator\.claude\worktrees\friendly-curie-e8c566"
$ph = "$tree\tools\phone.ps1"
$apk = "APK_PATH"
. "$tree\tools\phone-queue\lib\ui-lib.ps1"
$pkgName = "com.fadcam.beta"
$door = "$pkgName/com.fadcam.ui.RoomDoorActivity"
New-Item -ItemType Directory -Force $Out | Out-Null
$result = Join-Path $Out "result.txt"
function Add-Result([string]$s) { Add-Content -Path $result -Value $s -Encoding utf8 }
function Invoke-Sh([string]$c) { & $ph adb shell $c }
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

try {
    & $ph shell-write am start -W -n $door -e room remote | Out-Null; Start-Sleep 8
    [void](Tap-Label "^Got it"); Start-Sleep 1
    $w = (Invoke-Sh "wm size") -join " "
    $join = $null
    for ($i = 0; $i -lt 4 -and -not $join; $i++) {
        $join = Find-Node "^Join as a camera"
        if (-not $join) { & $ph swipe 700 2000 700 900 300 | Out-Null; Start-Sleep 2 }
    }
    if (-not $join) { Save-Labels "labels_no_join" | Out-Null; throw "no Join as a camera on the card (labels_no_join.txt)" }
    & $ph tap $join.X $join.Y | Out-Null; Start-Sleep 7
    $front = (Invoke-Sh "dumpsys window | grep mCurrentFocus") -join " "
    if ($front -notmatch "JoinCameraActivity") { throw "the join screen is not in front ($front)" }
    Invoke-Sh "dumpsys gfxinfo $pkgName reset" | Out-Null; Start-Sleep 20
    $g = Invoke-Sh "dumpsys gfxinfo $pkgName"
    $g | Set-Content (Join-Path $Out "gfxinfo.txt") -Encoding utf8
    $all = "$g"
    $n = if ($all -match "Total frames rendered: (\d+)") { [int]$Matches[1] } else { 0 }
    $p = @{}; foreach ($k in 50, 90, 95, 99) { $p[$k] = if ($all -match "${k}th percentile: (\d+)ms") { [int]$Matches[1] } else { -1 } }
    Add-Result "INFO ${w}: $n frames in 20 s; half under $($p[50]) ms, 90% under $($p[90]), 99% under $($p[99])"
    if ($n -lt 100) { Add-Result "VOID too few frames to judge ($n): the camera picture may not have been running" }
    elseif ($p[95] -ge 0 -and $p[95] -le 50) { Add-Result "PASS the join screen draws smoothly with the camera on" }
    else { Add-Result "FAIL the join screen draws slowly (95% under $($p[95]) ms)" }
    & $ph key 4 | Out-Null; Start-Sleep 3
}
catch { Add-Result ("FAIL run: " + $_.Exception.Message) }
finally {
    if ((& $ph adb logcat -d | Out-String) -match "ANR in $([regex]::Escape($pkgName))") { Add-Result "FAIL the app stopped answering" } else { Add-Result "PASS the app kept answering" }
    if ((& $ph adb logcat -d -b crash | Out-String) -match [regex]::Escape($pkgName)) { Add-Result "FAIL a crash" } else { Add-Result "PASS no crash" }
    Invoke-Sh "am force-stop $pkgName" | Out-Null
    & $ph key 3 | Out-Null
}
exit 0
