param([string]$Out)
# DEVICE: note9
# STALL-MIN: 14
# BRD (K/K10/G7a visuals): the debug bench "brdOnion" (JoyBrushBenchActivity, no saved setting changed) opens a FRESH drawing, makes one Animation board with three frames and paints a circle, a square and a triangle with the pen replay, one per frame. This entry then walks the onion and the chrome and shoots every state; judge from the pictures (LOOK lines). Nothing saved.
$ErrorActionPreference = "Continue"
$ph = "C:\+Projects\JoyCreator\.claude\worktrees\jb-checks-203373\tools\phone.ps1"
$Apk = "C:\Temp\phone-queue\apk\brdonion-0981d6258.apk"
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
$bench = "$Pkg/com.fadcam.joybrush.JoyBrushBenchActivity"
function Step([string]$n) { Start-Sleep 3; & $ph shot (Join-Path $Out "$n.png") | Out-Null }
$script:onion = $false
$script:layersOpen = $false
# The Layers column stays open or shut between runs, so a blind tap can close it (queue 386): look for its "Add a layer above"
# control, tap the Layers button only when it is missing, and say what was seen.
function Layers-Open { return [bool](@(Get-UiNodes | Where-Object { $_.Label -match 'Add a layer above' }).Count) }
function Ensure-Layers([string]$tag) {
    if (Layers-Open) { Add-Result "NOTE ${tag}: Layers column already open"; $script:layersOpen = $true; return $true }
    Tap-Label '\|Layers$' | Out-Null; Start-Sleep 2
    if (Layers-Open) { Add-Result "NOTE ${tag}: opened the Layers column"; $script:layersOpen = $true; return $true }
    Add-Result "FAIL ${tag}: Layers column did not open"; Save-Labels "labels_nolayers_$tag" | Out-Null; return $false
}
function Toggle-Onion { if (Tap-Label 'Onion skin') { $script:onion = -not $script:onion; return $true } else { return $false } }
try {
    & $ph shell-write am start -n $bench --es jb_bench brdOnion --el jb_hold_ms 300000 2>&1 | Out-String | Out-File (Join-Path $Out "start.txt")
    $ok = $false
    for ($i = 0; $i -lt 40; $i++) {
        Start-Sleep 3
        $l = & $ph adb logcat -d -s JoyBrushPerf 2>&1 | Out-String
        if ($l -match '"brdOnion"') { $ok = $true; break }
    }
    if (-not $ok) { Add-Result "FAIL the bench never reported"; exit 0 }
    $line = ($l -split "`n" | Where-Object { $_ -match '"brdOnion"' } | Select-Object -Last 1).Trim()
    if ($line -match '"pass":true') { Add-Result "PASS bench painted 3 frames: $line" } else { Add-Result "FAIL bench: $line" }
    Step "f3_board"
    Add-Result "LOOK frame 3 with the board selected: a triangle in the board, frame strip 1-3: f3_board.png"
    Save-Labels "labels_f3" | Out-Null
    if (Tap-Label 'Frame 2\. Tap') { Step "f2_board"; Add-Result "LOOK frame 2: a square only: f2_board.png" } else { Add-Result "FAIL no Frame 2 cell" }
    if (Tap-Label 'Frame 1\. Tap') { Step "f1_board"; Add-Result "LOOK frame 1: a circle only: f1_board.png" } else { Add-Result "FAIL no Frame 1 cell" }
    if (Tap-Label 'Frame 3\. Tap') { Start-Sleep 1 }
    if (Toggle-Onion) {
        Step "onion_on_f3"; Add-Result "LOOK onion on frame 3: triangle plus ghosts of the square and circle, told apart: onion_on_f3.png"
        if (Tap-Label 'Frame 2\. Tap') { Step "onion_on_f2"; Add-Result "LOOK onion on frame 2: square plus ghosts of circle and triangle: onion_on_f2.png" } else { Add-Result "FAIL no Frame 2 cell" }
        if (Tap-Label 'Frame 1\. Tap') { Step "onion_on_f1"; Add-Result "LOOK onion on frame 1: circle plus ghost of the square only: onion_on_f1.png" } else { Add-Result "FAIL no Frame 1 cell" }
        if (Toggle-Onion) { Step "onion_off_f1"; Add-Result "LOOK onion off: circle only, no ghosts: onion_off_f1.png" }
    } else { Add-Result "FAIL no Onion skin control"; Save-Labels "labels_noonion" | Out-Null }
    # G7a / held: the layer column's thumbnails with the board selected (inside the board only), following the frame, then passive.
    if ($line -match '"held":true') { Add-Result "PASS scene layer set held" } else { Add-Result "NOTE held step: $line" }
    if (Ensure-Layers 'board') {
        Start-Sleep 1
        Step "layers_board_f1"; Save-Labels "labels_layers" | Out-Null
        Add-Result "LOOK Layers column, board selected, frame 1: the scene layer's thumbnail shows only the slice of the bar inside the board, held marker on it, the board's layer shows the circle: layers_board_f1.png"
        if (Tap-Label 'Frame 3\. Tap') { Start-Sleep 2; if (-not (Layers-Open)) { Add-Result "FAIL the Layers column closed when the frame changed" }; Step "layers_board_f3"; Add-Result "LOOK same column on frame 3: the board layer's thumbnail follows to the triangle, the held layer's slice is unchanged: layers_board_f3.png" }
        $passive = $false
        if (Tap-Label 'Tools.*boards') { Start-Sleep 2; if (Tap-Label 'Every board in this drawing') { Start-Sleep 2; Save-Labels "labels_boards_menu" | Out-Null; if (Tap-Label 'Page \(clear selection\)') { $passive = $true } } }
        if (-not $passive) { Add-Result "FAIL could not reach Page (clear selection)"; Save-Labels "labels_nopage" | Out-Null }
        Start-Sleep 2
        $script:layersOpen = $false; Ensure-Layers 'passive' | Out-Null
        Step "layers_passive"
        Add-Result "LOOK board passive (tapped off it): thumbnails back to the whole page, the bar full width: layers_passive.png"
    } else { Add-Result "FAIL no Layers button" }
}
finally {
    if (Layers-Open) { Tap-Label '\|Layers$' | Out-Null }
    if ($script:onion) { Toggle-Onion | Out-Null }
    $log = & $ph adb logcat -d 2>&1 | Out-String
    $log | Out-File (Join-Path $Out "logcat.txt")
    if ($log -match "FATAL EXCEPTION") { Add-Result "FAIL crash in logcat" } else { Add-Result "PASS no crash" }
    & $ph shell-write am force-stop $Pkg | Out-Null
    & $ph key KEYCODE_HOME | Out-Null
}
exit 0
