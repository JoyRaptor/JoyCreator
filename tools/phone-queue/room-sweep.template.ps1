param([string]$Out)
# ROOM SWEEP (phone queue entry, any device). Made by tools\queue-room-sweep.ps1, which fills in the two paths below.
# Installs the newest joy-creator debug build, opens the lobby and every room with am start, takes a picture of each,
# and reads logcat for crashes, ANRs and shader errors. One line per check in $Out\result.txt. Leaves the device on Home.
# Rules kept: am start only (never monkey); no rotation change; no uninstall or clear data; never taps anything, so a
# system or account prompt can never be answered (if one comes up it is written as FAIL and the sweep stops).
# Tablet: TEST projects only. Studio opens there only on a project named TEST (the door's test_only), Avatar opens the
# built-in Topps; JoyBrush reopens its last drawing and autosaves it, so it is the one room skipped (a LOOK line).
$ErrorActionPreference = "Continue"
$Phone = "__PHONE__"
$Apk = "__APK__"
$Pkg = "com.fadcam.beta"
New-Item -ItemType Directory -Force $Out | Out-Null
$resultFile = Join-Path $Out "result.txt"
function Add-Result([string]$line) { Add-Content -LiteralPath $resultFile -Value $line; Write-Host $line }
function Invoke-Phone { & $Phone @args 2>&1 | Out-String }

$slot = if ($env:PHONE_SLOT) { $env:PHONE_SLOT } else { "note9" }
Add-Result "INFO device slot: $slot; build: $(Split-Path -Leaf (Split-Path -Parent $Apk))"
$size = Invoke-Phone size
Set-Content -LiteralPath (Join-Path $Out "size.txt") -Value $size
Add-Result "INFO screen: $((($size -split "`r?`n") | Where-Object { $_ -match 'size' }) -join '; ')"

# 1. Install (never uninstall; an update keeps the data).
# The Fold has a second profile that must never be touched: install for user 0 only.
$inst = if ($slot -eq "fold") { Invoke-Phone adb install -r --user 0 $Apk } else { Invoke-Phone install $Apk }
Set-Content -LiteralPath (Join-Path $Out "install.txt") -Value $inst
if ($inst -match 'Success') { Add-Result "PASS install" } else { Add-Result "FAIL install: $(($inst -split "`r?`n" | Where-Object { $_ -match 'Fail|Error|REFUSED' } | Select-Object -First 1))"; Invoke-Phone key KEYCODE_HOME | Out-Null; exit 0 }

Invoke-Phone adb logcat -c | Out-Null

$door = "$Pkg/com.fadcam.ui.RoomDoorActivity"   # debug-only exported door: the rooms themselves are not exported
$rooms = @(
    @{ name = "lobby";       cls = "MainActivity";          tablet = $true },
    @{ name = "library";     cls = "MainActivity";          tablet = $true },
    @{ name = "joybrush";    cls = "JoyBrushActivity";      tablet = $false },
    @{ name = "studio";      cls = "FaditorEditorActivity"; tablet = $true },
    @{ name = "vislab";      cls = "VisLabActivity";        tablet = $true },
    @{ name = "textlab";     cls = "TextLabActivity";       tablet = $true },
    @{ name = "avatar";      cls = "AvatarRoomActivity";    tablet = $true },
    @{ name = "joybot-chat"; cls = "ChatAssistantActivity"; tablet = $true }
)

$i = 0
$stopped = $false
foreach ($r in $rooms) {
    $i++
    $tag = "{0:D2}_{1}" -f $i, $r.name
    if ($stopped) { Add-Result "LOOK $($r.name): not run (the sweep stopped earlier)"; continue }
    try {
    if ($slot -eq "tablet" -and -not $r.tablet) { Add-Result "LOOK $($r.name): skipped on the tablet on purpose (it reopens its last drawing and autosaves it; tablet is TEST projects only)"; continue }
    if ($slot -eq "tablet") { $st = Invoke-Phone shell-write am start -W -n $door -e room $r.name --ez test_only true }
    else { $st = Invoke-Phone shell-write am start -W -n $door -e room $r.name }
    Set-Content -LiteralPath (Join-Path $Out "$tag-start.txt") -Value $st
    Start-Sleep -Seconds 6
    $shot = Join-Path $Out "$tag.png"
    Invoke-Phone shot $shot | Out-Null
    $top = Invoke-Phone adb shell dumpsys activity activities
    $resumed = (($top -split "`r?`n") | Where-Object { $_ -match 'mResumedActivity|topResumedActivity|ResumedActivity:' } | Select-Object -First 1)
    $resumed = if ($resumed) { $resumed.Trim() } else { "" }
    $alive = (Invoke-Phone adb shell pidof $Pkg).Trim()
    if ($st -match 'Error|Exception|Permission Denial|REFUSED') {
        Add-Result "FAIL $($r.name): am start refused: $((($st -split "`r?`n") | Where-Object { $_ -match 'Error|Exception|Denial|REFUSED' } | Select-Object -First 1))"
    } elseif (-not $resumed) {
        Add-Result "LOOK $($r.name): the front screen could not be read (dumpsys gave no resumed activity); judge $tag.png"
    } elseif ($resumed -notmatch [regex]::Escape($Pkg)) {
        Add-Result "FAIL $($r.name): another app is in front ($resumed); see $tag.png. Sweep stopped, nothing tapped."
        $stopped = $true
        continue
    } elseif ($resumed -and $resumed -notmatch [regex]::Escape($r.cls)) {
        Add-Result "FAIL $($r.name): expected $($r.cls) in front, found: $resumed; see $tag.png"
    } elseif (-not $alive) {
        Add-Result "FAIL $($r.name): the app is not running after the start (crashed?); see $tag.png"
    } else {
        Add-Result "PASS $($r.name) opened; LOOK $tag.png"
    }
    Invoke-Phone key KEYCODE_BACK | Out-Null
    Start-Sleep -Seconds 2
    } catch {
        Add-Result "FAIL $($r.name): the check itself failed: $($_.Exception.Message)"   # never silence
    }
}

# 2. Logcat: crashes, ANRs, shader errors (ours only where the line says so).
$log = Invoke-Phone adb logcat -d -v threadtime
Set-Content -LiteralPath (Join-Path $Out "logcat.txt") -Value $log
$lines = $log -split "`r?`n"
$fatal = @($lines | Where-Object { $_ -match 'FATAL EXCEPTION|AndroidRuntime.*(Process: com\.fadcam|FATAL)' })
$anr = @($lines | Where-Object { $_ -match "ANR in $([regex]::Escape($Pkg))" })
$shader = @($lines | Where-Object { $_ -match '(?i)(shader|glsl|program).{0,40}(error|fail|compile|link)' -and $_ -notmatch 'chromium' })
if ($fatal.Count) { Add-Result "FAIL crashes in logcat: $($fatal.Count) lines, first: $($fatal[0].Trim())" } else { Add-Result "PASS no crash in logcat" }
if ($anr.Count) { Add-Result "FAIL ANR: $($anr[0].Trim())" } else { Add-Result "PASS no ANR" }
if ($shader.Count) { Set-Content -LiteralPath (Join-Path $Out "shader-lines.txt") -Value $shader; Add-Result "LOOK shader errors: $($shader.Count) lines in shader-lines.txt, first: $($shader[0].Trim())" } else { Add-Result "PASS no shader errors" }

Invoke-Phone key KEYCODE_HOME | Out-Null
Add-Result "INFO done, device on Home"
exit 0
