param([string]$Out)
# DEVICE: note9
# STALL-MIN: 6
# Exploration: what the Home button of JoyBrush offers (a way to a fresh drawing). Taps Home only; read-only.
$ErrorActionPreference = "Continue"
$ph = "C:\+Projects\JoyCreator\.claude\worktrees\jb-checks-203373\tools\phone.ps1"
$Apk = "C:\Temp\phone-queue\apk\wetfix-27617a5e2.apk"
$Pkg = "com.fadcam.beta"
New-Item -ItemType Directory -Force $Out | Out-Null
$res = Join-Path $Out "result.txt"
function Add-Result([string]$l) { Add-Content -LiteralPath $res -Value $l }
. "C:\+Projects\JoyCreator\.claude\worktrees\jb-checks-203373\tools\phone-queue\lib\ui-lib.ps1"
$inst = & $ph install $Apk 2>&1 | Out-String
if ($inst -notmatch "Success|skipped") { Add-Result "FAIL install: $inst"; exit 0 }
Add-Result "PASS install"
& $ph adb logcat -c | Out-Null
& $ph shell-write am force-stop $Pkg | Out-Null; Start-Sleep 2
$st = & $ph shell-write am start -W -n "$Pkg/com.fadcam.ui.RoomDoorActivity" -e room joybrush 2>&1 | Out-String
Start-Sleep 14
function Step([string]$n) { Start-Sleep 3; & $ph shot (Join-Path $Out "$n.png") | Out-Null }
& $ph shot (Join-Path $Out "00_canvas.png") | Out-Null
if (Tap-Label 'Home') { Start-Sleep 4; Step "home_tapped"; Save-Labels "labels_home" | Out-Null; Add-Result "LOOK home_tapped.png labels_home.txt" } else { Add-Result "FAIL no Home" }
& $ph key KEYCODE_HOME | Out-Null
exit 0
