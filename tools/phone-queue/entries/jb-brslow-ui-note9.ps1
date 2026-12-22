param([string]$Out)
# DEVICE: note9
# STALL-MIN: 20
# BR-slow (jb-checks, 12-22): the real import on screen (no system picker): the progress line shows, Stop is tapped, nothing of it
# stays. The brushes are named "TEST bench brush N".
$ErrorActionPreference = "Continue"
$ph = "C:\+Projects\JoyCreator\.claude\worktrees\jb-checks-203373\tools\phone.ps1"
$Apk = "C:\Temp\phone-queue\apk\jbchecks-brslow-66fe11693.apk"
$Abr = "C:\Temp\phone-queue\apk\bench500.abr"
$Pkg = "com.fadcam.beta"
$Dev = "/sdcard/Android/data/$Pkg/files/TEST-bench500.abr"
New-Item -ItemType Directory -Force $Out | Out-Null
$res = Join-Path $Out "result.txt"
function Add-Result([string]$l) { Add-Content -LiteralPath $res -Value $l }
function Read-Log { return (& $ph adb logcat -d -s JoyBrushImport 2>&1 | Out-String) }
function Count-Test { return ((& $ph adb shell "ls '/sdcard/Joy Creator/Supplies/Brushes' 2>/dev/null | grep -c '^TEST bench brush '" 2>&1 | Out-String).Trim()) }
function Shot([string]$name) {
    & $ph shell-write screencap -p "/sdcard/Download/TEST-shot.png" | Out-Null
    & $ph adb pull "/sdcard/Download/TEST-shot.png" (Join-Path $Out $name) 2>&1 | Out-Null
    & $ph shell-write rm -f "/sdcard/Download/TEST-shot.png" | Out-Null
}
function Find-Stop {
    & $ph shell-write uiautomator dump "/sdcard/Download/TEST-ui.xml" | Out-Null
    $xml = & $ph adb shell "cat /sdcard/Download/TEST-ui.xml" 2>&1 | Out-String
    & $ph shell-write rm -f "/sdcard/Download/TEST-ui.xml" | Out-Null
    $m = [regex]::Match($xml, 'text="Stop"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"')
    if (-not $m.Success) { return $null }
    return @([int](([int]$m.Groups[1].Value + [int]$m.Groups[3].Value) / 2), [int](([int]$m.Groups[2].Value + [int]$m.Groups[4].Value) / 2))
}
$inst = & $ph install $Apk 2>&1 | Out-String
if ($inst -notmatch "Success|skipped") { Add-Result "FAIL install: $inst"; exit 0 }
try {
    & $ph shell-write am start -W -n "$Pkg/com.fadcam.ui.RoomDoorActivity" -e room joybrush | Out-Null; Start-Sleep 5
    & $ph shell-write am force-stop $Pkg | Out-Null; Start-Sleep 2
    $push = & $ph adb push $Abr $Dev 2>&1 | Out-String
    if ($push -notmatch "pushed") { Add-Result "FAIL push: $push"; exit 0 }
    Add-Result "INFO TEST brush files before: $(Count-Test)"
    & $ph adb logcat -c | Out-Null
    & $ph shell-write am start -n "$Pkg/com.fadcam.ui.RoomDoorActivity" -e room joybrush --es jb_test_brush_import TEST-bench500.abr | Out-Null
    $at = $null
    for ($i = 0; $i -lt 30 -and -not $at; $i++) { Start-Sleep 2; $at = Find-Stop }
    Shot "01_progress.png"
    if (-not $at) { Add-Result "FAIL no Stop button seen" }
    else {
        Start-Sleep 4
        $again = Find-Stop; if ($again) { $at = $again }
        Shot "02_before_stop.png"
        & $ph tap $at[0] $at[1] | Out-Null
        Add-Result "INFO tapped Stop at $($at[0]),$($at[1])"
    }
    for ($i = 0; $i -lt 120; $i++) { Start-Sleep 3; $lg = Read-Log; if ($lg -match 'import said:') { break } }
    Start-Sleep 1
    Shot "03_after.png"
    Set-Content -LiteralPath (Join-Path $Out "log.txt") -Value (Read-Log)
    foreach ($l in ($lg -split "`n" | Where-Object { $_ -match 'import said:|import stopped' })) { Add-Result "INFO $($l.Trim())" }
    $after = Count-Test
    Add-Result "INFO TEST brush files after: $after"
    if ($lg -match 'import stopped' -and $lg -match 'No brushes were added' -and $after -eq "0") { Add-Result "PASS Stop took back what it wrote" } else { Add-Result "FAIL see log.txt" }
} finally {
    & $ph shell-write rm -f $Dev | Out-Null
    & $ph shell-write am force-stop $Pkg | Out-Null
    & $ph key KEYCODE_HOME | Out-Null
}
