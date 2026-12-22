param([string]$Out)
# DEVICE: note9
# STALL-MIN: 10
# Removes the "Bench brush N" files my cut-off brush-import run left in the Joy folder's Supplies/Brushes (test files only, by that name).
$ErrorActionPreference = "Continue"
$ph = "C:\+Projects\JoyCreator\.claude\worktrees\jb-checks-203373\tools\phone.ps1"
New-Item -ItemType Directory -Force $Out | Out-Null
$res = Join-Path $Out "result.txt"
function Add-Result([string]$l) { Add-Content -LiteralPath $res -Value $l }
$dir = "/sdcard/Joy Creator/Supplies/Brushes"
$count = "ls '$dir' 2>/dev/null | grep -c '^Bench brush '"
$before = (& $ph adb shell $count 2>&1 | Out-String).Trim()
& $ph shell-write am start -W -n "com.fadcam.beta/com.fadcam.ui.RoomDoorActivity" -e room joybrush | Out-Null; Start-Sleep 6
& $ph shell-write find "'$dir'" -name "'Bench brush *'" -delete 2>&1 | Out-String | Out-File (Join-Path $Out "rm.txt") -Encoding utf8
& $ph key KEYCODE_HOME | Out-Null
$after = (& $ph adb shell $count 2>&1 | Out-String).Trim()
Add-Result "INFO Bench brush files: before $before, after $after"
& $ph adb shell "ls '$dir' | head -20" 2>&1 | Out-String | Out-File (Join-Path $Out "left.txt")
if ($after -eq "0") { Add-Result "PASS cleaned" } else { Add-Result "FAIL leftovers remain" }
