# DEVICE: note9
# STALL-MIN: 30
param([string]$Out)
# DOC-1r + DOC-1h long page (jb-tools lane, 12-11), Note 9 ONLY (the sandbox; it adds a board and a TEST file there).
# DOC-1h leftovers (jb-checks, 12-22): after the 111 flow, a finger stroke over the unlocked page, then the saved drawing is exported with and without its page (bench docexport). Build f6e31b4e9. Puts a long TEST document into the Joy folder, opens JoyBrush (debug RoomDoorActivity), Tools >
# Document board, drags the board out, picks the long document, then:
#  - a finger drag up inside the LOCKED board scrolls the words and leaves the board where it is (D1);
#  - the board's lock button: tap = Unlocked (hover label changes), tap again = Locked;
#  - the board's lines button > Collapse to an icon: the board becomes the collapsed icon; a tap on it opens it again;
#  - Home, force-stop, start: the drawing opens again.
# Board buttons are found by their hover labels (content-desc) in a screen dump.
# Rules kept: am start only (never monkey); no rotation change; no uninstall or clear data; stops untouched if a system or
# account window has focus; never taps a Google/account prompt.
$ErrorActionPreference = "Continue"
$Phone = "C:\+Projects\JoyCreator\.claude\worktrees\jb-checks-203373\tools\phone.ps1"
$Apk = "C:\Temp\phone-queue\apk\jbchecks-doc1-f6e31b4e9.apk"
$Pkg = "com.fadcam.beta"
New-Item -ItemType Directory -Force $Out | Out-Null
$resultFile = Join-Path $Out "result.txt"
function Add-Result([string]$line) { Add-Content -LiteralPath $resultFile -Value $line -Encoding utf8; Write-Host $line }
function Invoke-Phone { & $Phone @args 2>&1 | Out-String }
function Centre($m) { @([int](([int]$m.Groups[1].Value + [int]$m.Groups[3].Value) / 2), [int](([int]$m.Groups[2].Value + [int]$m.Groups[4].Value) / 2)) }
function Find-Attr([string]$Xml, [string]$Attr, [string]$Start) {
    $m = [regex]::Match($Xml, $Attr + '="' + [regex]::Escape($Start) + '[^"]*"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"')
    if ($m.Success) { return Centre $m } else { return $null }
}
function Find-Has([string]$Xml, [string]$Attr, [string]$Part) {
    $m = [regex]::Match($Xml, $Attr + '="[^"]*' + [regex]::Escape($Part) + '[^"]*"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"')
    if ($m.Success) { return Centre $m } else { return $null }
}
function Find-All([string]$Xml, [string]$Attr) {
    $r = @()
    foreach ($m in [regex]::Matches($Xml, $Attr + '="([^"]+)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"')) {
        $r += ,@($m.Groups[1].Value, [int](([int]$m.Groups[2].Value + [int]$m.Groups[4].Value) / 2), [int](([int]$m.Groups[3].Value + [int]$m.Groups[5].Value) / 2))
    }
    return $r
}
function Get-Dump([string]$name) {
    for ($i = 0; $i -lt 5; $i++) {
        Invoke-Phone shell-write rm -f /data/local/tmp/TEST-jbdoc.xml | Out-Null      # never read an older dump back
        Invoke-Phone shell-write uiautomator dump /data/local/tmp/TEST-jbdoc.xml | Out-Null
        $x = Invoke-Phone adb shell "cat /data/local/tmp/TEST-jbdoc.xml"
        if ($x -match '<hierarchy') { Set-Content -LiteralPath (Join-Path $Out $name) -Value $x -Encoding utf8; return $x }
        Start-Sleep 2
    }
    return ""
}
function Get-Diff([string]$a, [string]$b, [int]$x0, [int]$y0, [int]$x1, [int]$y1) {
    # Mean colour difference (0-255) between two screenshots over a rectangle, sampled every 6 px.
    try {
        Add-Type -AssemblyName System.Drawing
        $p = [System.Drawing.Bitmap]::FromFile($a); $q = [System.Drawing.Bitmap]::FromFile($b)
        $sum = 0.0; $n = 0
        for ($y = $y0; $y -lt [math]::Min($y1, $p.Height); $y += 6) { for ($x = $x0; $x -lt [math]::Min($x1, $p.Width); $x += 6) {
            $c = $p.GetPixel($x, $y); $d = $q.GetPixel($x, $y)
            $sum += ([math]::Abs($c.R - $d.R) + [math]::Abs($c.G - $d.G) + [math]::Abs($c.B - $d.B)) / 3.0; $n++ } }
        $p.Dispose(); $q.Dispose(); return [math]::Round($sum / [math]::Max(1, $n), 2)
    } catch { return -1 }
}
function Get-Focus { (Invoke-Phone adb shell "dumpsys window | grep mCurrentFocus").Trim() }
$TabTip = "Tap to show its controls"

if (-not (Test-Path $Apk)) { Add-Result "FAIL setup: missing $Apk"; exit 0 }
$focus = Get-Focus
Set-Content -LiteralPath (Join-Path $Out "focus-before.txt") -Value $focus
if ($focus -match "com\.google|gms|permissioncontroller|systemui") { Add-Result "FAIL setup: a system or account window has focus; nothing touched"; exit 0 }
Invoke-Phone key KEYCODE_HOME | Out-Null
Start-Sleep 2
$inst = Invoke-Phone install $Apk
Set-Content -LiteralPath (Join-Path $Out "install.txt") -Value $inst
if ($inst -match 'Success') { Add-Result "PASS install f6e31b4e9" } else { Add-Result "FAIL install (install.txt)"; exit 0 }

# A long TEST document in the Joy folder (120 numbered lines under headings), so the page is far taller than the board.
$doc = Join-Path $Out "TEST long doc 1211.md"
$lines = @("# TEST long doc 1211", "")
for ($i = 1; $i -le 120; $i++) { if ($i % 20 -eq 1) { $lines += "## Part $([int](($i + 19) / 20))"; $lines += "" }; $lines += "Line $i of the long test page, to scroll under a finger." ; $lines += "" }
[System.IO.File]::WriteAllText($doc, ($lines -join "`n"), (New-Object System.Text.UTF8Encoding($false)))
$push = Invoke-Phone adb push $doc "/sdcard/Joy Creator/TEST long doc 1211.md"
Set-Content -LiteralPath (Join-Path $Out "push.txt") -Value $push
if ($push -match 'pushed|1 file') { Add-Result "PASS a 120-line TEST document is in the Joy folder" } else { Add-Result "FAIL push (push.txt)"; exit 0 }

try {
    Invoke-Phone adb logcat -c | Out-Null
    Invoke-Phone shell-write am start -W -n "$Pkg/com.fadcam.ui.RoomDoorActivity" -e room joybrush | Out-File (Join-Path $Out "start.txt")
    Start-Sleep 9
    if ((Get-Focus) -notmatch 'JoyBrushActivity') { Add-Result "FAIL JoyBrush did not open"; return }
    # An earlier unexpected close asks to send a report: keep what was in the record, answer "Not now" (nothing is sent).
    $cr = Invoke-Phone adb shell "dumpsys dropbox --print data_app_crash 2>/dev/null | grep -A14 'Process: com.fadcam' | tail -60"
    Set-Content -LiteralPath (Join-Path $Out "earlier-crash.txt") -Value $cr
    $x0 = Get-Dump "d0.xml"
    if ($x0 -match 'Send this crash report') { $nn = Find-Attr $x0 "text" "Not now"; if ($nn) { Invoke-Phone tap $nn[0] $nn[1] | Out-Null; Start-Sleep 3; Add-Result "INFO the crash-report box was up (earlier-crash.txt); answered Not now" } }
    $open1 = Invoke-Phone adb logcat -d -v time "JoyBrush:W" "*:S"
    if ($open1 -match 'not opened') { Add-Result "FAIL the drawing did not open: $((($open1 -split "`n") | Where-Object { $_ -match 'not opened' } | Select-Object -First 1))"; Invoke-Phone shot (Join-Path $Out "01_unopened.png") | Out-Null; return }
    Add-Result "PASS the sandbox sketch (with document boards) opened"
    $x = Get-Dump "d1.xml"
    $tools = Find-Attr $x "content-desc" "Tools"
    if (-not $tools) { Add-Result "FAIL no Tools button (d1.xml)"; Invoke-Phone shot (Join-Path $Out "01_room.png") | Out-Null; return }
    Invoke-Phone tap $tools[0] $tools[1] | Out-Null
    Start-Sleep 2
    $x = Get-Dump "d2.xml"
    $row = Find-Attr $x "text" "Document board"
    if (-not $row) { Add-Result "FAIL no Document board row in Tools (d2.xml)"; Invoke-Phone shot (Join-Path $Out "02_tools.png") | Out-Null; return }
    Invoke-Phone tap $row[0] $row[1] | Out-Null
    Start-Sleep 2
    Invoke-Phone swipe 240 520 840 1720 700 | Out-Null
    for ($k = 0; $k -lt 6; $k++) { Start-Sleep 2; $x = Get-Dump "d3.xml"; if ($x -match 'text="New document"') { break } }
    Invoke-Phone shot (Join-Path $Out "03_picker.png") | Out-Null
    $pick = Find-Attr $x "text" "TEST long doc 1211"
    if (-not $pick) { Add-Result "FAIL the picker does not list TEST long doc 1211 (d3.xml, 03_picker.png)"; Invoke-Phone key KEYCODE_BACK | Out-Null; return }
    Invoke-Phone tap $pick[0] $pick[1] | Out-Null
    Start-Sleep 5
    Invoke-Phone shot (Join-Path $Out "04_board.png") | Out-Null
    $x = Get-Dump "d4.xml"
    # The new board is selected or not; find its tab by name-independent words, the last such tab is the newest board.
    $tabs = @(Find-All $x "content-desc" | Where-Object { $_[0] -match [regex]::Escape($TabTip) -and $_[0] -match 'document' })
    Add-Result "INFO document board tabs on screen: $($tabs.Count) ($(($tabs | ForEach-Object { $_[0].Split(',')[0] }) -join ' | '))"
    Add-Result "LOOK 04_board.png: the board shows '# TEST long doc 1211' and the first lines"

    # D1: a finger drag up inside the locked board scrolls the words; the board's tab stays where it was (no pan).
    $tabBefore = if ($tabs.Count -gt 0) { $tabs[-1] } else { $null }
    Invoke-Phone swipe 540 1500 540 800 600 | Out-Null
    Start-Sleep 2
    Invoke-Phone shot (Join-Path $Out "05_scrolled.png") | Out-Null
    $x = Get-Dump "d5.xml"
    $tabs2 = @(Find-All $x "content-desc" | Where-Object { $_[0] -match [regex]::Escape($TabTip) -and $_[0] -match 'document' })
    $tabAfter = if ($tabs2.Count -gt 0) { $tabs2[-1] } else { $null }
    $inside = Get-Diff (Join-Path $Out "04_board.png") (Join-Path $Out "05_scrolled.png") 300 620 780 1620
    $still = $tabBefore -and $tabAfter -and [math]::Abs($tabBefore[1] - $tabAfter[1]) -le 4 -and [math]::Abs($tabBefore[2] - $tabAfter[2]) -le 4
    if ($still -and $inside -gt 2) { Add-Result "PASS a finger drag scrolled the long page inside the board (page changed by $inside) and the board stayed put (tab at $($tabAfter[1]),$($tabAfter[2]))" }
    else { Add-Result "FAIL long-page scroll: board moved=$(-not $still) (tab $($tabBefore -join ',') -> $($tabAfter -join ',')), page change $inside (04/05 png)" }

    # Select the board so its lock and lines buttons show (tap its tab).
    if ($tabAfter) { Invoke-Phone tap $tabAfter[1] $tabAfter[2] | Out-Null; Start-Sleep 2 }
    $x = Get-Dump "d6.xml"
    $lock = Find-Attr $x "content-desc" "Locked: a finger scrolls the document"
    if (-not $lock) {
        # The tap may have unselected a board that was already selected: tap once more.
        if ($tabAfter) { Invoke-Phone tap $tabAfter[1] $tabAfter[2] | Out-Null; Start-Sleep 2 }
        $x = Get-Dump "d6b.xml"; $lock = Find-Attr $x "content-desc" "Locked: a finger scrolls the document"
    }
    Invoke-Phone shot (Join-Path $Out "06_selected.png") | Out-Null
    if (-not $lock) { Add-Result "FAIL no 'Locked: a finger scrolls the document' button on the selected board (d6b.xml, 06_selected.png)" }
    else {
        Add-Result "PASS a new document board starts Locked (its lock button says so)"
        Invoke-Phone tap $lock[0] $lock[1] | Out-Null; Start-Sleep 2
        $x = Get-Dump "d7.xml"
        Invoke-Phone shot (Join-Path $Out "07_unlocked.png") | Out-Null
        $un = Find-Attr $x "content-desc" "Unlocked: drag an edge to resize"
        if ($un) {
            Add-Result "PASS Lock tap: the board is Unlocked (07_unlocked.png: amber ring, resize handles)"
            # DOC-1h: paint over the page. Unlocked, a finger draws (a locked board scrolls under it).
            Invoke-Phone swipe 330 1000 760 1300 500 | Out-Null
            Start-Sleep 2
            Invoke-Phone shot (Join-Path $Out "07b_painted.png") | Out-Null
            $paint = Get-Diff (Join-Path $Out "07_unlocked.png") (Join-Path $Out "07b_painted.png") 300 900 780 1400
            if ($paint -gt 0.3) { Add-Result "PASS paint over the page: a finger stroke across the unlocked board changed it by $paint (07b_painted.png)" } else { Add-Result "FAIL paint over the page: the stroke changed the board by only $paint (07b_painted.png)" }
            Invoke-Phone tap $un[0] $un[1] | Out-Null; Start-Sleep 2
            $x = Get-Dump "d8.xml"
            if (Find-Attr $x "content-desc" "Locked: a finger scrolls the document") { Add-Result "PASS a second tap locks it again" } else { Add-Result "FAIL a second tap did not lock it (d8.xml)" }
        } else { Add-Result "FAIL the lock tap did not unlock (d7.xml)" }
    }

    # Collapse: lines button > Collapse to an icon; the collapsed icon; a tap opens it again.
    $x = Get-Dump "d9.xml"
    $opts = Find-Attr $x "content-desc" "The document: its look"
    if (-not $opts) { Add-Result "FAIL no document options (lines) button (d9.xml)" }
    else {
        Invoke-Phone tap $opts[0] $opts[1] | Out-Null; Start-Sleep 2
        $x = Get-Dump "d10.xml"
        Invoke-Phone shot (Join-Path $Out "08_options.png") | Out-Null
        $col = Find-Attr $x "text" "Collapse to an icon"
        if (-not $col) { Add-Result "FAIL the options list has no 'Collapse to an icon' (d10.xml, 08_options.png)"; Invoke-Phone key KEYCODE_BACK | Out-Null }
        else {
            Add-Result "PASS the document options list: $(((Find-All $x 'text') | ForEach-Object { $_[0] } | Where-Object { $_ -match 'Look|Another|Read the|Shape|Collapse' }) -join ' / ')"
            Invoke-Phone tap $col[0] $col[1] | Out-Null; Start-Sleep 3
            $x = Get-Dump "d11.xml"
            Invoke-Phone shot (Join-Path $Out "09_collapsed.png") | Out-Null
            $icon = Find-Has $x "content-desc" "a collapsed document. Tap to open it."
            if (-not $icon) { Add-Result "FAIL no collapsed icon after Collapse (d11.xml, 09_collapsed.png)" }
            else {
                $diffC = Get-Diff (Join-Path $Out "06_selected.png") (Join-Path $Out "09_collapsed.png") 300 620 780 1620
                Add-Result "PASS collapsed: the board is a small icon (09_collapsed.png; the page area changed by $diffC)"
                Invoke-Phone tap $icon[0] $icon[1] | Out-Null; Start-Sleep 3
                $x = Get-Dump "d12.xml"
                Invoke-Phone shot (Join-Path $Out "10_reopened_board.png") | Out-Null
                $still = Find-Has $x "content-desc" "a collapsed document. Tap to open it."
                $diffO = Get-Diff (Join-Path $Out "09_collapsed.png") (Join-Path $Out "10_reopened_board.png") 300 620 780 1620
                if ($still -and [math]::Abs($still[0] - $icon[0]) -le 4 -and [math]::Abs($still[1] - $icon[1]) -le 4) { Add-Result "FAIL a tap on the icon left it collapsed (d12.xml, 10_reopened_board.png)" }
                else { Add-Result "PASS a tap on the icon opened the board again (10_reopened_board.png; the page area changed by $diffO)" }
            }
        }
    }

    $crash = Invoke-Phone adb logcat -d -v time "AndroidRuntime:E" "*:S"
    Set-Content -LiteralPath (Join-Path $Out "crash.txt") -Value $crash
    if ($crash -match 'FATAL EXCEPTION') { Add-Result "FAIL a crash (crash.txt)" } else { Add-Result "PASS no crash" }
    Invoke-Phone adb logcat -d -v time "JoyBrush*:*" "*:S" | Out-File (Join-Path $Out "jb-log.txt")
    # Reopen: Home saves, stop, start: it must open.
    Invoke-Phone key KEYCODE_HOME | Out-Null
    Start-Sleep 6
    Invoke-Phone shell-write am force-stop $Pkg | Out-Null
    Start-Sleep 2
    Invoke-Phone adb logcat -c | Out-Null
    Invoke-Phone shell-write am start -W -n "$Pkg/com.fadcam.ui.RoomDoorActivity" -e room joybrush | Out-Null
    Start-Sleep 10
    $open2 = Invoke-Phone adb logcat -d -v time "JoyBrush:W" "*:S"
    Invoke-Phone shot (Join-Path $Out "11_reopened.png") | Out-Null
    if ($open2 -match 'not opened') { Add-Result "FAIL reopen after saving: $((($open2 -split "`n") | Where-Object { $_ -match 'not opened' } | Select-Object -First 1))" }
    else { Add-Result "PASS reopened after saving (11_reopened.png)" }
    # DOC-1h export: the saved drawing (it holds the board and the stroke) is exported with and without the page by the bench.
    Invoke-Phone adb shell "rm -f /sdcard/Download/TEST-docexport.joybrush" | Out-Null
    $wf = (Invoke-Phone adb shell "ls -t /sdcard/Android/data/$Pkg/files/*/*.joybrush 2>/dev/null | head -1").Trim()
    if (-not $wf) { $wf = (Invoke-Phone adb shell "find /sdcard/Android/data/$Pkg/files -name '*.joybrush' | head -1").Trim() }
    Add-Result "INFO working file: $wf"
    if ($wf) {
        Invoke-Phone shell-write cp "$wf" /sdcard/Download/TEST-docexport.joybrush | Out-Null
        Invoke-Phone shell-write am force-stop $Pkg | Out-Null; Start-Sleep 2
        Invoke-Phone adb logcat -c | Out-Null
        $bench = "$Pkg/com.fadcam.joybrush.JoyBrushBenchActivity"
        $opts = @("--es","jb_bench","band0","--es","jb_bench_brushes","media:paste:Oil flat","--ez","jb_media_atlas","true","--ez","jb_bench_clear","true","--es","jb_bench_then","wait 3000;docexport /sdcard/Download/TEST-docexport.joybrush;wait 20000")
        Invoke-Phone shell-write am start -n $bench @opts | Out-Null
        $line = ""
        for ($i = 0; $i -lt 40; $i++) { Start-Sleep 4; $lg = Invoke-Phone adb logcat -d -s JoyBrushPerf; $line = (($lg -split "`n") | Where-Object { $_ -match 'docexport:' } | Select-Object -Last 1); if ($line) { break } }
        if ($line -and $line -notmatch 'failed') { Add-Result "PASS exported: $($line.Trim())" } else { Add-Result "FAIL export: $line" }
        Invoke-Phone shell-write rm -f /sdcard/Download/TEST-docexport.joybrush | Out-Null
        Invoke-Phone shell-write am force-stop $Pkg | Out-Null
    }
} finally {
    Invoke-Phone key KEYCODE_HOME | Out-Null
}

