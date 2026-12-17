param([string]$Out)
# DEVICE: note9 (the S Pen, the real GPU, the phone layout; the tablet and Fold are offline)
# Joybot closeout 12-17, Note 9 (real GPU). Joybot's own tools called through his computer bridge (no AI model, no key):
#  BOT4-i  JoyBrush hands on a real GPU: radial guide, paint traced to editable lines, the lines recoloured (pictures).
#  BOT4-e  bake_sprite_sheet + sprite_to_gif on a TEST project; the saved project, baked PNG and GIF pulled and checked.
#  BOT4-g  rename_item names the main clip; Studio shows its name chip; the clip's drawer renames it by typing.
# Touches only a new JoyBrush drawing and the TEST project "TEST Joybot closeout" (sent to the Trash at the end).
$ph = "__PH__"; $apk = "__APK__"; $sha = "__SHA__"; $assets = "__ASSETS__"
. "__LIB__"
if (-not (Install-Build)) { exit 0 }

# ---------- BOT4-i: JoyBrush hands --------------------------------------------------------------------------------------
Invoke-Phone adb logcat -c | Out-Null
Invoke-Phone adb shell am force-stop $pkg | Out-Null; Start-Sleep 2
Door "joybrush-new"; Start-Sleep 14
foreach ($w in @('^Got it', '^Not now', '^Skip')) { if (Tap-Words $w 3) { Start-Sleep 2 } }
Shot "jb_01_new_drawing"
if ((Front) -ne $pkg) { Add-Result "FAIL JoyBrush did not open a new drawing (jb_01_new_drawing.png)" }
elseif (Open-Bridge "JOYBRUSH") {
    Invoke-Phone key KEYCODE_BACK | Out-Null; Start-Sleep 4
    Shot "jb_02_back_on_canvas"
    Tool "joybrush_describe" @{} @("Guides") "describe_start" | Out-Null
    Tool "joybrush_guides" @{ lines = @("radial 8") } @("radial symmetry") "radial8" | Out-Null
    Start-Sleep 2; Shot "jb_03_radial8"
    Tool "joybrush_guides" @{ lines = @("clear") } @("No guides on") "guides_clear" | Out-Null
    Start-Sleep 32   # the bridge merges a 30 s burst into one Undo step; keep the paint its own step
    Tool "joybrush_brush" @{ brush = "Flat Paint" } @("Flat Paint") "paint_brush" | Out-Null   # paint (not lines), so trace has paint to read
    Tool "joybrush_draw" @{ shapes = @("line 20,30 80,30", "rect 30,45 40,20") } @("Drew 2") "drawn" | Out-Null
    Start-Sleep 2; Shot "jb_04_painted"
    $listing = Tool "joybrush_brush" @{ brush = "no-such-brush-xyz" } @() "brush_list"
    $liner = ([regex]::Matches($listing, "([A-Z][\w' -]*?) \(lines\)") | Select-Object -First 1)
    if ($liner) { Tool "joybrush_brush" @{ brush = $liner.Groups[1].Value.Trim() } @() "line_brush" | Out-Null } else { Add-Result "FAIL no brush in the list is marked (lines)" }
    Tool "joybrush_trace" @{ region = "10,20 80,60" } @("editable line") "traced" | Out-Null
    Start-Sleep 2; Shot "jb_05_traced"
    Tool "joybrush_select" @{ lines = @("all") } @() "select_all" | Out-Null
    Tool "joybrush_select" @{ lines = @("recolour #E0115F") } @("#E0115F") "recolour" | Out-Null
    Tool "joybrush_select" @{ lines = @("none") } @() "select_none" | Out-Null
    Start-Sleep 2; Shot "jb_06_recoloured"
    Tool "joybrush_describe" @{} @() "describe_end" | Out-Null
    Add-Result "LOOK BOT4-i: jb_03_radial8 (8 spokes on the canvas), jb_05_traced (paint turned into lines), jb_06_recoloured (lines now crimson #E0115F)"
    Close-Bridge
}
Invoke-Phone key KEYCODE_HOME | Out-Null; Start-Sleep 2

# ---------- BOT4-e + BOT4-g: a TEST project with a sprite sheet ----------------------------------------------------------
$tpid = "TEST-joybot-closeout"
$pj = Get-Content (Join-Path $assets "project.json") -Raw | ConvertFrom-Json
$pj.id = $tpid; $pj.name = "TEST Joybot closeout"
$pj.spriteSheets[0] | Add-Member -NotePropertyName presets -NotePropertyValue @(@{ id = "walk"; name = "Walk"; type = "loop"; fps = 8.0; frames = @(0, 1, 2, 3) }) -Force
$clipId = $pj.timeline.clips[0].id
$local = Join-Path $Out "TEST_project_seed.json"
[IO.File]::WriteAllText($local, ($pj | ConvertTo-Json -Depth 20), (New-Object System.Text.UTF8Encoding($false)))
Invoke-Phone adb push $local /data/local/tmp/TEST_jbclose_project.json | Out-Null
Invoke-Phone adb push (Join-Path $assets "sheet.png") /data/local/tmp/TEST_jbclose_sheet.png | Out-Null
$d = "files/faditor/projects/$tpid"
Invoke-Phone shell-write "run-as $pkg mkdir -p $d && run-as $pkg cp /data/local/tmp/TEST_jbclose_project.json $d/project.json && run-as $pkg cp /data/local/tmp/TEST_jbclose_sheet.png $d/sheet.png" | Out-Null
if ((Invoke-Phone adb shell "run-as $pkg ls $d") -notmatch 'project\.json') { Add-Result "FAIL seed: the TEST project is not in the app's storage"; Crash-Check; exit 0 }
Add-Result "PASS seed: TEST project $tpid (one picture clip, sheet Stars with a Walk animation)"
Invoke-Phone shell-write "rm -f '/sdcard/Joy Creator/TEST Joybot bake.gif'" | Out-Null   # an earlier run's GIF must not pass this one
Invoke-Phone adb shell am force-stop $pkg | Out-Null; Start-Sleep 2
if (Open-Bridge "STUDIO" $tpid) {
    Tool "bake_sprite_sheet" @{ sheet = "Stars"; columns = 2 } @("Baked", "Stars baked", "1 animation", "original is unchanged") "bake" | Out-Null
    Tool "sprite_to_gif" @{ sheet = "Stars baked"; animation = "Walk"; name = "TEST Joybot bake" } @("Made a GIF", "4 frames") "gif" | Out-Null
    Tool "rename_item" @{ item = $clipId; name = "Bobs clip" } @("Bobs clip") "rename_clip" | Out-Null
    Tool "rename_item" @{ item = "Star"; name = "Twinkle" } @("Twinkle") "rename_sprite" | Out-Null
    Close-Bridge
}
$after = Invoke-Phone adb shell "run-as $pkg cat $d/project.json"
Save-Text "project_after.json" $after
try {
    $pa = $after | ConvertFrom-Json
    $names = @($pa.spriteSheets | ForEach-Object { $_.name })
    if ($names -contains "Stars baked" -and $names -contains "Stars") { Add-Result "PASS BOT4-e the project holds Stars and Stars baked" } else { Add-Result "FAIL BOT4-e sheets: $($names -join ', ')" }
    $bk = $pa.spriteSheets | Where-Object { $_.name -eq "Stars baked" } | Select-Object -First 1
    if ($bk -and @($bk.presets | ForEach-Object { $_.name }) -contains "Walk") { Add-Result "PASS BOT4-e the baked sheet carries Walk" } else { Add-Result "FAIL BOT4-e the baked sheet has no Walk" }
    if ($pa.timeline.clips[0].name -eq "Bobs clip") { Add-Result "PASS BOT4-g the main clip is saved as 'Bobs clip'" } else { Add-Result "FAIL BOT4-g the main clip's name is '$($pa.timeline.clips[0].name)'" }
    if (@($pa.timeline.spriteOverlays | ForEach-Object { $_.name }) -contains "Twinkle") { Add-Result "PASS BOT4-g the sprite is saved as 'Twinkle'" } else { Add-Result "FAIL BOT4-g the sprite was not renamed" }
} catch { Add-Result "FAIL the saved project could not be read (project_after.json)" }
$bakedName = ((Invoke-Phone adb shell "run-as $pkg ls $d/assets") -split "\s+" | Where-Object { $_ -match 'baked.*\.png' } | Select-Object -First 1)
if ($bakedName) {
    Invoke-Phone shell-write "run-as $pkg cp $d/assets/$bakedName /sdcard/TEST_jbclose_baked.png" | Out-Null
    Invoke-Phone adb pull /sdcard/TEST_jbclose_baked.png (Join-Path $Out "baked.png") | Out-Null
    Invoke-Phone shell-write rm -f /sdcard/TEST_jbclose_baked.png | Out-Null
}
$bb = if (Test-Path (Join-Path $Out "baked.png")) { [IO.File]::ReadAllBytes((Join-Path $Out "baked.png")) } else { @() }
if ($bb.Length -gt 8 -and $bb[1] -eq 0x50 -and $bb[2] -eq 0x4E -and $bb[3] -eq 0x47) { Add-Result "PASS BOT4-e baked picture is a PNG ($($bb.Length) bytes): baked.png" } else { Add-Result "FAIL BOT4-e no baked PNG in the project's assets" }
$gif = ((Invoke-Phone adb shell "find /sdcard/ -name 'TEST Joybot bake*.gif' 2>/dev/null") -split "`r?`n" | Where-Object { $_ -match '\.gif$' } | Select-Object -First 1)
if ($gif) { Invoke-Phone adb pull $gif.Trim() (Join-Path $Out "bake.gif") | Out-Null }
$gb = if (Test-Path (Join-Path $Out "bake.gif")) { [IO.File]::ReadAllBytes((Join-Path $Out "bake.gif")) } else { @() }
if ($gb.Length -gt 6 -and [Text.Encoding]::ASCII.GetString($gb, 0, 6) -eq "GIF89a") { Add-Result "PASS BOT4-e the GIF is a GIF ($($gb.Length) bytes) at $($gif.Trim()): bake.gif" } else { Add-Result "FAIL BOT4-e no GIF found on the phone" }

# Studio: the name chip on the main strip, then the clip's drawer rename by typing
Door "studio" @("-e", "project_id", $tpid); Start-Sleep 16
foreach ($w in @('^Got it')) { if (Tap-Words $w 3) { Start-Sleep 2 } }
Shot "st_01_name_chip"
Add-Result "LOOK BOT4-g st_01_name_chip: a small 'Bobs clip' pill at the main strip's top-left"
$nodes = Get-Nodes
$play = $nodes | Where-Object { $_.Desc -match '^Play or pause' } | Select-Object -First 1
$y = if ($play) { $play.Y + 180 } else { 1715 }
Invoke-Phone tap 820 $y | Out-Null; Start-Sleep 3
Shot "st_02_clip_tapped"
$box = Tap-Words '(?i)name this item|tap to name|Bobs clip' 6
if (-not $box) {   # the main clip's drawer opens through the strip's Adjust (FX) tool once the clip is selected (12-11 entry 24)
    if (Tap-Words '^(Adjust|FX)$' 6) { Start-Sleep 3; Shot "st_02b_adjust_drawer"; $box = Tap-Words '(?i)name this item|tap to name|rename|Bobs clip' 6 }
}
if ($box) {
    Start-Sleep 2
    Invoke-Phone key KEYCODE_MOVE_END | Out-Null
    for ($k = 0; $k -lt 12; $k++) { Invoke-Phone key KEYCODE_DEL | Out-Null }
    Invoke-Phone text "Drawer name" | Out-Null; Start-Sleep 1
    Shot "st_03_drawer_typed"
    if (-not (Tap-Words '^Rename$' 6)) { Add-Result "FAIL BOT4-g no Rename button in the name box (st_03_drawer_typed.png)" }
    Start-Sleep 2
    Shot "st_03_drawer_renamed"
    Invoke-Phone key KEYCODE_BACK | Out-Null; Start-Sleep 2
    Shot "st_04_strip_after"
    Add-Result "LOOK BOT4-g st_03_drawer_renamed / st_04_strip_after: the name typed in the drawer and the chip"
    if (((Invoke-Phone adb shell "run-as $pkg cat $d/project.json") -match '"Drawer name"')) { Add-Result "PASS BOT4-g the name typed in the drawer is saved ('Drawer name')" } else { Add-Result "FAIL BOT4-g the drawer's name is not in the saved project" }
} else { Add-Result "FAIL BOT4-g the clip's drawer name box was not found after tapping the strip (st_02_clip_tapped.png)" }
Invoke-Phone key KEYCODE_HOME | Out-Null; Start-Sleep 2
Shot "st_05_home"
Invoke-Phone adb shell "run-as $pkg cat $d/project.json" | Out-File (Join-Path $Out "project_final.json") -Encoding utf8
if ($gif) { Invoke-Phone shell-write "rm -f '$($gif.Trim())'" | Out-Null }   # the TEST GIF was pulled; the Joy Creator folder is left as it was
Door "studio-cleanup-test" @("-e", "project", "TEST Joybot closeout"); Start-Sleep 3
Crash-Check
Invoke-Phone key KEYCODE_HOME | Out-Null
exit 0
