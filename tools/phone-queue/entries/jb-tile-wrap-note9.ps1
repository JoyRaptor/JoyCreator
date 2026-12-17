param([string]$Out)
# DEVICE: note9
# STALL-MIN: 10
# L10a tile seam: strokes that really cross an armed Tile board's bottom and right edge must show on the far side too (spec JB-3.00a 21-23). Sandbox Note 9 only.
$ErrorActionPreference = "Continue"
$ph = "C:\+Projects\JoyCreator\.claude\worktrees\jb-checks-203373\tools\phone.ps1"
$Apk = "C:\Temp\phone-queue\apk\studiopat-stu8ab-orig-f4f3dd7d5\app-default-arm64-v8a-debug.apk"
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
& $ph shot (Join-Path $Out "00_canvas.png") | Out-Null
function Step([string]$n) { Start-Sleep 3; & $ph shot (Join-Path $Out "$n.png") | Out-Null }
function Scribble([int]$x0,[int]$y0,[int]$x1,[int]$y1) {
    & $ph swipe $x0 $y0 $x1 $y1 700 | Out-Null; Start-Sleep 1
    & $ph swipe $x0 $y1 $x1 $y0 700 | Out-Null; Start-Sleep 1
}
function Make-Board([string]$row,[string]$tag,[int]$x0,[int]$y0,[int]$x1,[int]$y1,[string]$cells) {
    if (-not (Tap-Label 'Tools.*boards')) { Add-Result "FAIL ${tag}: no Tools button"; return }
    Start-Sleep 2
    if (-not (Tap-Label $row)) { Add-Result "FAIL ${tag}: no '$row' row"; Save-Labels "labels_$tag" | Out-Null; return }
    Start-Sleep 2
    & $ph swipe $x0 $y0 $x1 $y1 600 | Out-Null; Start-Sleep 3
    Step "${tag}_form"
    if ($cells) {
        foreach ($f in @('Columns','Rows')) {
            if (Tap-Label $f) { Start-Sleep 1; & $ph key KEYCODE_MOVE_END | Out-Null; & $ph key KEYCODE_DEL KEYCODE_DEL KEYCODE_DEL | Out-Null; & $ph text $cells | Out-Null }
        }
        & $ph key KEYCODE_ENTER | Out-Null; Start-Sleep 1
    }
    if (Tap-Label 'Apply') { Add-Result "PASS $tag board made (Apply tapped)" } else { Add-Result "FAIL $tag no Apply button"; Save-Labels "labels_${tag}_form" | Out-Null; return }
    Step "${tag}_made"
}
Make-Board "Tile board" tile 560 1000 900 1360 ""
& $ph swipe 700 1250 700 1480 700 | Out-Null; Step "tile_cross_bottom"
& $ph swipe 820 1150 980 1150 700 | Out-Null; Step "tile_cross_right"
Add-Result "LOOK tile: bottom crossing x700 y1250-1480 must reappear near the tile top; right crossing y1150 x820-980 near the left edge: tile_cross_bottom.png tile_cross_right.png"
$log = & $ph adb logcat -d 2>&1 | Out-String
$log | Out-File (Join-Path $Out "logcat.txt")
if ($log -match "FATAL EXCEPTION") { Add-Result "FAIL crash in logcat" } else { Add-Result "PASS no crash" }
& $ph key KEYCODE_HOME | Out-Null
exit 0
