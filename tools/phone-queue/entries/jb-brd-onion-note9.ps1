param([string]$Out)
# DEVICE: note9
# STALL-MIN: 14
# BRD (K/K10/G7a visuals): a multi-frame Animation board on the Note 9 with real paint. Three frames, one distinct stroke each (f1 vertical
# bar left, f2 horizontal bar middle, f3 diagonal right; frames 2 and 3 added blank through the add button's hold menu), then the onion skin
# on each frame, off again, and the Layers column. A shot at every state; judge from the pictures (LOOK lines). Sandbox Note 9's open drawing
# only; no uninstall, no data cleared, no setting changed except the onion toggle, which the finally block turns back off.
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
function Hold-Label([string]$pattern) {
    $n = Get-UiNodes
    if ($script:UiDumpFailed) { return $false }
    $hit = $n | Where-Object { $_.Label -match $pattern } | Select-Object -First 1
    if (-not $hit) { return $false }
    & $ph swipe $hit.X $hit.Y $hit.X $hit.Y 1400 | Out-Null
    return $true
}
$script:onion = $false
function Toggle-Onion { if (Tap-Label 'Onion skin') { $script:onion = -not $script:onion; return $true } else { return $false } }
function Add-Blank([string]$tag) {
    if (-not (Hold-Label 'Add a frame')) { Add-Result "FAIL ${tag}: no add-frame button"; Save-Labels "labels_$tag" | Out-Null; return $false }
    Start-Sleep 2; Step "${tag}_menu"
    if (-not (Tap-Label '^Blank')) { Add-Result "FAIL ${tag}: no Blank row in the frame menu"; Save-Labels "labels_${tag}_menu" | Out-Null; return $false }
    Start-Sleep 2
    return $true
}
$script:layersOpen = $false
try {
    & $ph shot (Join-Path $Out "00_canvas.png") | Out-Null
    # The drawing keeps the Layers column open between runs: close it so the screen is the same every time.
    $n0 = Get-UiNodes
    if ($n0 | Where-Object { $_.Label -match 'Add a layer above' }) { Tap-Label '\|Layers$' | Out-Null; Start-Sleep 2 }
    # Reuse the top-most Animation board already in the sandbox drawing (made by an earlier run): select it by its film icon.
    $icons = @(Get-UiNodes | Where-Object { $_.Label -match 'animation board\. Tap to show' } | Sort-Object Y)
    if ($icons.Count -eq 0) { Add-Result "FAIL no animation board in the drawing"; Save-Labels "labels_noboard" | Out-Null; exit 0 }
    $ic = $icons[0]
    & $ph tap $ic.X $ic.Y | Out-Null; Start-Sleep 3
    Step "board_selected"
    Save-Labels "labels_selected" | Out-Null
    # Board interior centre from the frame strip (cell 1 sits 55 px right of the board's left edge and 237 px under its centre).
    function Get-Centre { $c = @(Get-UiNodes | Where-Object { $_.Label -match 'Frame 1\. Tap' })[0]; if (-not $c) { return $null }; return @(($c.X + 147), ($c.Y - 237), $c.X, $c.Y) }
    $ctr = Get-Centre
    if (-not $ctr) { Add-Result "FAIL no Frame 1 cell after selecting the board"; exit 0 }
    Add-Result "PASS board selected, interior centre $($ctr[0]),$($ctr[1])"
    # The "When it ends" prompt may be up (Loop chip is 115 px left of and 118 px under cell 1): answer Loop so strokes paint.
    if (Tap-Label 'Unlocked: drag the clip edge') { Add-Result "PASS board locked so finger strokes paint" } else { Add-Result "NOTE board already locked" }; Start-Sleep 2
    Step "after_loop_tap"
    $ctr = Get-Centre; $cx = $ctr[0]; $cy = $ctr[1]
    Tap-Label 'Frame 1\. Tap' | Out-Null; Start-Sleep 2
    $ctr = Get-Centre; $cx = $ctr[0]; $cy = $ctr[1]
    & $ph swipe ($cx-120) ($cy-60) ($cx-120) ($cy+80) 700 | Out-Null; Step "f1_drawn"
    Add-Result "LOOK f1: one vertical bar at the left of the board: f1_drawn.png"
    if (Tap-Label 'Frame 2\. Tap') {
        Start-Sleep 2; $ctr = Get-Centre; $cx = $ctr[0]; $cy = $ctr[1]
        & $ph swipe ($cx-60) ($cy+10) ($cx+130) ($cy+10) 700 | Out-Null; Step "f2_drawn"
        Add-Result "LOOK f2: one horizontal bar, no vertical bar: f2_drawn.png"
    } else { Add-Result "FAIL no Frame 2 cell" }
    if (Tap-Label 'Frame 3\. Tap') {
        Start-Sleep 2; $ctr = Get-Centre; $cx = $ctr[0]; $cy = $ctr[1]
        & $ph swipe $cx ($cy-70) ($cx+150) ($cy+90) 700 | Out-Null; Step "f3_drawn"
        Add-Result "LOOK f3: one diagonal bar, nothing else: f3_drawn.png"
    } else { Add-Result "FAIL no Frame 3 cell" }
    Save-Labels "labels_three_frames" | Out-Null
    if (Toggle-Onion) {
        Step "onion_on_f3"
        Add-Result "LOOK onion on frame 3: ghosts of the earlier frames and the onion chrome in cyan: onion_on_f3.png"
        if (Tap-Label 'Frame 2\. Tap') { Step "onion_on_f2"; Add-Result "LOOK onion on frame 2: ghosts of f1 and f3, told apart: onion_on_f2.png" } else { Add-Result "FAIL no Frame 2 cell" }
        if (Tap-Label 'Frame 1\. Tap') { Step "onion_on_f1"; Add-Result "LOOK onion on frame 1: only the next frame ghosted: onion_on_f1.png" } else { Add-Result "FAIL no Frame 1 cell" }
        if (Toggle-Onion) { Step "onion_off_f1"; Add-Result "LOOK onion off: no ghosts, chrome back to rest: onion_off_f1.png" }
    } else { Add-Result "FAIL no Onion skin control"; Save-Labels "labels_noonion" | Out-Null }
    if (Tap-Label '\|Layers$') { $script:layersOpen = $true; Step "layers_panel"; Add-Result "LOOK Layers column with the animated/held markers: layers_panel.png" } else { Add-Result "FAIL no Layers button" }
}
finally {
    if ($script:layersOpen) { Tap-Label '\|Layers$' | Out-Null }
    if ($script:onion) { Toggle-Onion | Out-Null }
    $log = & $ph adb logcat -d 2>&1 | Out-String
    $log | Out-File (Join-Path $Out "logcat.txt")
    if ($log -match "FATAL EXCEPTION") { Add-Result "FAIL crash in logcat" } else { Add-Result "PASS no crash" }
    & $ph key KEYCODE_HOME | Out-Null
}
exit 0
