param([string]$Out)
# DEVICE: note9
# STALL-MIN: 12
# L10a / BRD on the Note 9 (the emulator run 49942150885 made all four boards and showed the chrome, but its software GPU draws no
# paint). This draws a few finger strokes in each board kind with the real GPU: Image, Animation, Sprite (2 x 2) and Tile (armed),
# a shot after each step. Judge from the pictures (LOOK lines). Touches the open drawing of the sandbox Note 9 only; no uninstall,
# no data cleared, no setting changed. Never taps a system prompt: a chooser/permission window ends the run as FAIL.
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
    if (-not (Tap-Label '^Tools$')) { Add-Result "FAIL ${tag}: no Tools button"; return }
    Start-Sleep 2
    if (-not (Tap-Label "^$row")) { Add-Result "FAIL ${tag}: no '$row' row"; Save-Labels "labels_$tag" | Out-Null; return }
    Start-Sleep 2
    & $ph swipe $x0 $y0 $x1 $y1 600 | Out-Null; Start-Sleep 3
    Step "${tag}_form"
    if ($cells) {
        foreach ($f in @('^Columns','^Rows')) {
            if (Tap-Label $f) { Start-Sleep 1; & $ph key KEYCODE_MOVE_END | Out-Null; & $ph key KEYCODE_DEL KEYCODE_DEL KEYCODE_DEL | Out-Null; & $ph text $cells | Out-Null }
        }
        & $ph key KEYCODE_ENTER | Out-Null; Start-Sleep 1
    }
    if (Tap-Label '^Apply$') { Add-Result "PASS $tag board made (Apply tapped)" } else { Add-Result "FAIL $tag no Apply button"; Save-Labels "labels_${tag}_form" | Out-Null; return }
    Step "${tag}_made"
    Scribble ($x0+30) ($y0+30) ($x1-30) ($y1-30)
    Step "${tag}_painted"
    Add-Result "LOOK $tag board with strokes: ${tag}_painted.png"
}
Make-Board "Image board" image 150 500 500 900 ""
Make-Board "Animation board" anim 560 500 900 900 ""
Make-Board "Sprite board" sprite 150 1000 510 1360 "2"
Make-Board "Tile board" tile 560 1000 900 1360 ""
Scribble 600 1100 840 1300
Step "tile_painted_across_edge"
Add-Result "LOOK tile: a stroke over the tile's edge lands on the far edge too: tile_painted_across_edge.png"
$log = & $ph adb logcat -d 2>&1 | Out-String
$log | Out-File (Join-Path $Out "logcat.txt")
if ($log -match "FATAL EXCEPTION") { Add-Result "FAIL crash in logcat" } else { Add-Result "PASS no crash" }
& $ph key KEYCODE_HOME | Out-Null
exit 0
