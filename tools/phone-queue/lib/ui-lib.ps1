# UI helpers for device queue entries (dot-source; needs $ph = phone.ps1 path, $Out). Dumps the screen, taps by label.
#
# DUMP WITHOUT A DEVICE FILE (12-11, lobby-library 353d): `uiautomator dump /sdcard/x.xml` then `cat` re-reads the PREVIOUS
# screen's file whenever a dump fails (Joybot always animates), and on the Fold and tablet the delete guard refuses to remove any
# name without TEST in it, so the "delete first" fix never ran there. The screen now comes straight over adb
# (`exec-out uiautomator dump /dev/tty`): no file, nothing to go stale. If that cannot be read, the fallback is a TEST_-named file
# that is deleted first (the guard allows TEST names). A dump that fails every try is an ERROR: it writes
# "FAIL ui dump failed" to result.txt and returns an EMPTY list; it never returns an earlier screen.
$script:UiDumpFailed = $false
function Read-UiXml {
    # 1. straight over adb
    $raw = (& $ph adb exec-out uiautomator dump /dev/tty 2>&1 | Out-String)
    if ($raw -match '<hierarchy') { return $raw }
    # 2. TEST_ file, deleted first so a failed dump leaves nothing to read
    & $ph adb shell rm -f /sdcard/TEST_uiq.xml 2>&1 | Out-Null
    & $ph adb shell uiautomator dump /sdcard/TEST_uiq.xml 2>&1 | Out-Null
    $raw = (& $ph adb shell cat /sdcard/TEST_uiq.xml 2>&1 | Out-String)
    if ($raw -match '<hierarchy') { return $raw }
    # 3. (DUMP-1a) the app's own debug hook: writes the view tree without waiting for the screen to go idle, so a screen that
    #    animates forever (Joybot's chat, a playing preview) still reads. Debug builds only. Each call uses a fresh file name and
    #    the app deletes older ones, so nothing stale can be read. Views of the front activity only (no system dialogs).
    $name = "q$([DateTime]::Now.Ticks).xml"
    & $ph shell-write "am broadcast -n com.fadcam.beta/com.fadcam.debug.ViewTreeDumpReceiver --es out $name" 2>&1 | Out-Null
    $raw = (& $ph adb shell run-as com.fadcam.beta cat "files/viewtree/$name" 2>&1 | Out-String)
    if ($raw -match '<hierarchy') { return $raw }
    return $null
}
function Get-UiNodes {
    for ($i = 0; $i -lt 4; $i++) {
        $raw = Read-UiXml
        if ($raw) {
            try {
                $x = [xml]($raw.Substring($raw.IndexOf('<?xml'), $raw.LastIndexOf('</hierarchy>') + 12 - $raw.IndexOf('<?xml')))
                $nodes = @()
                foreach ($n in $x.SelectNodes('//node')) {
                    $t = "$($n.text)|$($n.'content-desc')"
                    if ($n.bounds -match '\[(\d+),(\d+)\]\[(\d+),(\d+)\]') {
                        $nodes += [pscustomobject]@{ Label = $t; X = [int](([int]$matches[1] + [int]$matches[3]) / 2); Y = [int](([int]$matches[2] + [int]$matches[4]) / 2) }
                    }
                }
                $script:UiDumpFailed = $false
                return $nodes
            } catch { }
        }
        Start-Sleep -Seconds 2
    }
    $script:UiDumpFailed = $true
    if ($Out) { try { Add-Content -LiteralPath (Join-Path $Out 'result.txt') -Value 'FAIL ui dump failed: 4 tries gave no screen (an empty list below is an error, not an empty screen)' } catch {} }
    return @()
}
function Save-Labels([string]$name) {
    $n = Get-UiNodes
    ($n | Where-Object { $_.Label -ne '|' } | ForEach-Object { "$($_.X),$($_.Y)  $($_.Label)" }) | Out-File (Join-Path $Out "$name.txt")
    return $n
}
function Tap-Label([string]$pattern, [string]$name = "") {
    $n = Get-UiNodes
    if ($script:UiDumpFailed) { return $false }
    $hit = $n | Where-Object { $_.Label -match $pattern } | Select-Object -First 1
    if (-not $hit) { return $false }
    & $ph tap $hit.X $hit.Y | Out-Null
    return $true
}
