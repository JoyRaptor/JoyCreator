param([string]$Out)
# DEVICE: note9 (a real camera: the cloud emulator films about 2 pictures a second, too slow to judge this)
# Capture with a real camera: a plain take, a one-second take, the app killed 12 s into a take, and another camera app opened during a take.
# For each: is there a file, does it open, how long is it. Taps only Capture's own record button. Removes only the takes it made itself.
$ErrorActionPreference = "Continue"
$ph = "C:\+Projects\JoyCreator\.claude\worktrees\musing-neumann-459036\tools\phone.ps1"
$apk = "APK_PATH"
. "C:\Temp\phone-queue\lib\ui-lib.ps1"
$pkgName = "com.fadcam.beta"
$door = "$pkgName/com.fadcam.ui.RoomDoorActivity"
New-Item -ItemType Directory -Force $Out | Out-Null
$result = Join-Path $Out "result.txt"
function Add-Result([string]$s) { Add-Content -Path $result -Value $s -Encoding utf8 }
function Invoke-Sh([string]$c) { & $ph adb shell $c }
function Get-Takes { @(Invoke-Sh "find '/sdcard/Joy Creator' '/sdcard/Android/data/$pkgName/files' -name '*.mp4' -mmin -30 2>/dev/null" | ForEach-Object { "$_".Trim() } | Where-Object { $_ -like "/*.mp4" }) }
function Test-Recording { [bool](Get-Button "Stop recording") }      # (the preview runs in the same service: only the button tells)
function Open-Capture { & $ph shell-write am start -W -n $door -e room capture | Out-Null; Start-Sleep 8 }
function Get-Button([string]$pattern) { Get-UiNodes | Where-Object { $_.Label -match $pattern } | Select-Object -First 1 }
$mine = New-Object System.Collections.Generic.List[string]
function Measure-Take([string]$name, $before, [double]$atLeast) {
    Start-Sleep 4
    $new = @(Get-Takes | Where-Object { $before -notcontains $_ })
    if ($new.Count -eq 0) { Add-Result "FAIL ${name}: no file at all"; return }
    foreach ($f in $new) {
        $mine.Add($f)
        $local = Join-Path $Out "$name.mp4"
        & $ph adb pull $f $local 2>&1 | Out-Null
        $size = if (Test-Path -LiteralPath $local) { (Get-Item -LiteralPath $local).Length } else { -1 }
        $d = "$(& ffprobe -v error -show_entries format=duration -of csv=p=0 $local 2>$null)".Trim()
        $frames = "$(& ffprobe -v error -select_streams v -count_packets -show_entries stream=nb_read_packets -of csv=p=0 $local 2>$null)".Trim()
        $sec = 0.0; [void][double]::TryParse($d, [ref]$sec)
        $word = if ($sec -ge $atLeast) { "PASS" } else { "FAIL" }
        Add-Result "$word ${name}: $size bytes, plays $d s (wanted at least $atLeast), $frames pictures"
        Remove-Item -LiteralPath $local -ErrorAction SilentlyContinue      # (the camera saw a room: only the numbers are kept)
    }
}

& $ph holds | Out-Null
if ($LASTEXITCODE -ne 0) { Add-Result "FAIL setup: not holding the phone"; exit 0 }
$focus = (Invoke-Sh "dumpsys window | grep mCurrentFocus") -join " "
if ($focus -match "JoyBrush|joybrush|com\.google|gms|permissioncontroller") { Add-Result "FAIL setup: something else is in front ($focus); nothing touched"; exit 0 }
& $ph key 3 | Out-Null
& $ph install $apk *> (Join-Path $Out "install-app.txt")
if ((Get-Content (Join-Path $Out "install-app.txt") -Raw) -notmatch "Success|same build") { Add-Result "FAIL setup: install (install-app.txt)"; exit 0 }
$perm = (Invoke-Sh "dumpsys package $pkgName | grep -E 'android.permission.(CAMERA|RECORD_AUDIO): granted'") -join " "
if (([regex]::Matches($perm, "granted=true")).Count -lt 2) { Add-Result "FAIL setup: camera or microphone not allowed on this phone; not asking"; exit 0 }
Invoke-Sh "am force-stop $pkgName" | Out-Null; Start-Sleep 2
& $ph adb logcat -c | Out-Null
Open-Capture
$rec = Get-Button "Start recording"
if (-not $rec) { Save-Labels "labels" | Out-Null; & $ph shot (Join-Path $Out "00_no_button.png") | Out-Null; Add-Result "FAIL setup: no Start recording button (labels.txt)"; & $ph key 3 | Out-Null; exit 0 }

$b = Get-Takes; & $ph tap $rec.X $rec.Y | Out-Null; Start-Sleep 10; & $ph tap $rec.X $rec.Y | Out-Null
Measure-Take "plain" $b 6

$b = Get-Takes; & $ph tap $rec.X $rec.Y | Out-Null; Start-Sleep 1; & $ph tap $rec.X $rec.Y | Out-Null
Measure-Take "one_second" $b 0.3
if (Test-Recording) { Add-Result "INFO one_second: still recording afterwards (the second tap came before it had started); stopping it"; & $ph tap $rec.X $rec.Y | Out-Null; Start-Sleep 4 }

$b = Get-Takes; & $ph tap $rec.X $rec.Y | Out-Null; Start-Sleep 12
if (Test-Recording) { Add-Result "PASS killed: it was recording when killed" } else { Add-Result "VOID killed: it was not recording" }
Invoke-Sh "am force-stop $pkgName" | Out-Null
Measure-Take "killed" $b 7
Open-Capture; & $ph shot (Join-Path $Out "01_after_kill.png") | Out-Null
$rec2 = Get-Button "Start recording"
if ($rec2) { Add-Result "PASS killed: Capture opens ready to record" } else { Add-Result "FAIL killed: no Start recording button" }

if ($rec2) {
    $b = Get-Takes; & $ph tap $rec2.X $rec2.Y | Out-Null; Start-Sleep 8
    & $ph shell-write am start -a android.media.action.STILL_IMAGE_CAMERA | Out-Null; Start-Sleep 6
    & $ph key 3 | Out-Null; Start-Sleep 2; Open-Capture
    & $ph shot (Join-Path $Out "02_after_other_camera.png") | Out-Null
    $still = Test-Recording; Add-Result "INFO other_camera: recording afterwards: $still"
    if ($still) { & $ph tap $rec2.X $rec2.Y | Out-Null; Start-Sleep 3 }
    Measure-Take "other_camera" $b 5
}
& $ph adb logcat -d -v time | Where-Object { $_ -match "RecordingService|GLRecordingPipeline|CameraTake|TakeFilm|CaptureFragment|AndroidRuntime" } | Set-Content (Join-Path $Out "recorder_log.txt") -Encoding utf8
if ((& $ph adb logcat -d -b crash | Out-String) -match [regex]::Escape($pkgName)) { Add-Result "FAIL a crash" } else { Add-Result "PASS no crash" }
Invoke-Sh "am force-stop $pkgName" | Out-Null
foreach ($f in $mine) { & $ph adb shell "rm -f '$f'" *>> (Join-Path $Out "cleanup.txt") }
$left = @(Get-Takes | Where-Object { $mine -contains $_ })
Add-Result "INFO my takes: $($mine.Count) made, $($left.Count) still on the phone (the delete guard decides)"
& $ph key 3 | Out-Null
exit 0
