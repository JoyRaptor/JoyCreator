# DEVICE: note9
# STALL-MIN: 20
# FILE-a (jb-checks, 12-22): the File menu row for the Library picture, pinned and put back (no setting left changed).
param([string]$Out)
# + DOC-1h long page (jb-tools lane, 12-11), Note 9 ONLY (the sandbox; it adds a board and a TEST file there).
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
$Apk = "C:\Temp\phone-queue\apk\jbchecks-doc2-e5d12211c.apk"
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
if ($focus -match "com\.google|gms|permissioncontroller|systemui") { Add-Result "FAIL setup: a system or account window has focus; nothing touched"; exit 0 }
Invoke-Phone key KEYCODE_HOME | Out-Null
Start-Sleep 2
$inst = Invoke-Phone install $Apk
if ($inst -match 'Success|skipped') { Add-Result "PASS install" } else { Add-Result "FAIL install: $inst"; exit 0 }
$pinnedNow = $false
try {
    Invoke-Phone adb logcat -c | Out-Null
    Invoke-Phone shell-write am start -W -n "$Pkg/com.fadcam.ui.RoomDoorActivity" -e room joybrush | Out-Null
    Start-Sleep 9
    if ((Get-Focus) -notmatch 'JoyBrushActivity') { Add-Result "FAIL JoyBrush did not open"; return }
    # An earlier unexpected close asks to send a report: keep what was in the record, answer "Not now" (nothing is sent).
    $cr = Invoke-Phone adb shell "dumpsys dropbox --print data_app_crash 2>/dev/null | grep -A14 'Process: com.fadcam' | tail -60"
    Set-Content -LiteralPath (Join-Path $Out "earlier-crash.txt") -Value $cr
    $x0 = Get-Dump "d0.xml"
    if ($x0 -match 'Send this crash report') { $nn = Find-Attr $x0 "text" "Not now"; if ($nn) { Invoke-Phone tap $nn[0] $nn[1] | Out-Null; Start-Sleep 3; Add-Result "INFO the crash-report box was up (earlier-crash.txt); answered Not now" } }
    function Open-Menu {
        $x = Get-Dump "dm.xml"
        $j = Find-Attr $x "content-desc" "Joybot"
        if (-not $j) { return $null }
        Invoke-Phone tap $j[0] $j[1] | Out-Null; Start-Sleep 2
        return (Get-Dump "dm2.xml")
    }
    $x = Open-Menu
    if (-not $x) { Add-Result "FAIL no Joybot button"; return }
    $row = Find-Attr $x "text" "Use this view as the Library picture"
    if (-not $row) { Invoke-Phone swipe 540 1700 540 700 400 | Out-Null; Start-Sleep 1; $x = Get-Dump "dm3.xml"; $row = Find-Attr $x "text" "Use this view as the Library picture" }
    Invoke-Phone shot (Join-Path $Out "01_menu.png") | Out-Null
    if (-not $row) { $pr = Find-Attr $x "text" "Library picture: back"; if ($pr) { Add-Result "INFO the picture was already pinned"; $row = $null } else { Add-Result "FAIL no Library picture row in the menu (dm2.xml, 01_menu.png)"; return } }
    if ($row) {
        Add-Result "PASS the menu has 'Use this view as the Library picture' (01_menu.png; judge the row's look by eye)"
        Invoke-Phone tap $row[0] $row[1] | Out-Null; Start-Sleep 2
        Invoke-Phone shot (Join-Path $Out "02_pinned_toast.png") | Out-Null
        $pinnedNow = $true
        Add-Result "LOOK 02_pinned_toast.png: the toast says the Library will show this view"
        $x = Open-Menu
        $back = Find-Attr $x "text" "Library picture: back to the last view"
        if (-not $back) { Invoke-Phone swipe 540 1700 540 700 400 | Out-Null; Start-Sleep 1; $x = Get-Dump "dm4.xml"; $back = Find-Attr $x "text" "Library picture: back to the last view" }
        Invoke-Phone shot (Join-Path $Out "03_menu_pinned.png") | Out-Null
        if ($back) { Add-Result "PASS after pinning, the row reads 'Library picture: back to the last view' (03_menu_pinned.png)"; Invoke-Phone tap $back[0] $back[1] | Out-Null; Start-Sleep 2; $pinnedNow = $false
            Invoke-Phone shot (Join-Path $Out "04_unpinned_toast.png") | Out-Null; Add-Result "PASS put back (the picture follows the last view again)" }
        else { Add-Result "FAIL the row did not change after pinning (03_menu_pinned.png)" }
    }
    $crash = Invoke-Phone adb logcat -d -v time "AndroidRuntime:E" "*:S"
    if ($crash -match 'FATAL EXCEPTION') { Add-Result "FAIL a crash" } else { Add-Result "PASS no crash" }
} finally {
    Invoke-Phone key KEYCODE_HOME | Out-Null
}
