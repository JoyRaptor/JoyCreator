param([string]$Out)
# P095 template without the picker (device-benches worker, 2026-12-09). Any device (pending-any\).
# The debug-only TemplateBenchActivity makes a NEW project from a built-in template with its bundled stand-ins
# (the gallery's own TemplatePlan / TemplateMaker path, no picks), names it "TEST <template> (agent)" and opens
# Studio on it. Run for "slideshow" (4 pictures + a song) and "vertical-short" (one stand-in). PASS when each project
# exists with exactly the stand-ins its plan copies in its OWN assets folder (checked with run-as ls), the two
# projects are different, and nothing crashed. The TEST projects are left in place.
$ErrorActionPreference = "Continue"
$phone = "C:\+Projects\JoyCreator\tools\phone.ps1"
$apk   = "__APK__"
$adb   = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
$pkg   = "com.fadcam.beta"
$bench = "$pkg/com.fadcam.ui.studio.templates.TemplateBenchActivity"
New-Item -ItemType Directory -Force $Out | Out-Null
$result = Join-Path $Out "result.txt"
Set-Content -Path $result -Value @() -Encoding utf8
function Add-Result([string]$s) { Add-Content -Path $result -Value $s -Encoding utf8 }
function Write-Temp([string]$tag) {
    $b = (& $adb -s $ser shell "dumpsys battery | grep temperature") -join " "
    $c = (& $adb -s $ser shell "cat /sys/class/thermal/thermal_zone0/temp 2>/dev/null") -join " "
    Add-Content (Join-Path $Out "temperatures.txt") ("{0} {1} battery[{2}] chip0[{3}]" -f (Get-Date -Format "HH:mm:ss"), $tag, $b.Trim(), $c.Trim())
}
& $phone holds *> (Join-Path $Out "holds.txt")
if ($LASTEXITCODE -ne 0) { Add-Result "FAIL setup: the queue does not hold the phone (holds.txt)"; exit 0 }
$ser = "$(& $phone serial | Select-Object -Last 1)".Trim()
if (-not $ser -or $ser -match "not-attached") { Add-Result "FAIL setup: device not attached"; exit 0 }
if (-not (Test-Path $apk)) { Add-Result "FAIL setup: APK missing $apk"; exit 0 }
$focus = (& $adb -s $ser shell "dumpsys window | grep mCurrentFocus") -join " "
if ($focus -match "com\.google|gms|permissioncontroller|systemui") { Add-Result "FAIL setup: a system or account window has focus; nothing touched"; exit 0 }
& $phone key 3 | Out-Null
Start-Sleep 2
& $phone install $apk *> (Join-Path $Out "install-app.txt")
if (-not ((Get-Content (Join-Path $Out "install-app.txt") -Raw) -match "Success")) { Add-Result "FAIL setup: install did not report Success"; exit 0 }
Add-Result "PASS install"
& $adb -s $ser logcat -c
Write-Temp "start"
$log = @()
$projects = @()
foreach ($t in @("slideshow", "vertical-short")) {
    # A fresh task every call: the first call's task must never swallow the second ("brought to the front").
    & $phone shell-write "am start --activity-multiple-task -n $bench --es template $t" *>> (Join-Path $Out "start.txt")
    $done = $false
    for ($i = 0; $i -lt 90; $i++) {
        Start-Sleep 1
        if (& $adb -s $ser logcat -d -s TemplateBench:* | Where-Object { $_ -match "done template=$t\b" }) { $done = $true; break }
    }
    Start-Sleep 8   # Studio opening on the new project
    $f = (& $adb -s $ser shell "dumpsys window | grep mCurrentFocus") -join " "
    Add-Content (Join-Path $Out "focus.txt") "${t}: $f"
    & $phone shot (Join-Path $Out "studio-$t.png") | Out-Null
    $part = & $adb -s $ser logcat -d
    $part | Set-Content (Join-Path $Out "logcat-$t.txt")
    $log += $part
    & $adb -s $ser logcat -c
    $made = $part | Where-Object { $_ -match "TemplateBench.*made template=$t\b" } | Select-Object -Last 1
    if (-not $done) { Add-Result "FAIL ${t}: no 'done' within 90 s" }
    if (-not $made) {
        Add-Result "FAIL ${t}: no project made (logcat-$t.txt)"
    } else {
        Add-Result ("LOOK " + ($made -replace '^.*TemplateBench\s*:\s*', '').Trim())
        $pid2 = ""; $copies = -1
        if ($made -match "project=([0-9A-Za-z-]+)") { $pid2 = $Matches[1] }
        if ($made -match "copies=(\d+)") { $copies = [int]$Matches[1] }
        $ls = @(& $adb -s $ser shell "run-as $pkg ls files/faditor/projects/$pid2/assets" 2>$null | Where-Object { "$_".Trim() -ne "" })
        $ls | Set-Content (Join-Path $Out "assets-$t.txt")
        $hasJson = "$(& $adb -s $ser shell "run-as $pkg ls files/faditor/projects/$pid2/project.json" 2>$null)".Trim()
        if ($pid2 -and $hasJson -match "project\.json$" -and $copies -ge 1 -and $ls.Count -eq $copies -and -not ($ls -match "No such file")) {
            Add-Result "PASS ${t}: project $pid2 saved with its own $($ls.Count) copied stand-ins ($($ls -join ', '))"
            $projects += $pid2
        } else {
            Add-Result "FAIL ${t}: project '$pid2' project.json='$hasJson' assets=$($ls.Count) (plan copies $copies): $($ls -join ', ')"
        }
    }
    Add-Result "LOOK Studio on the ${t} TEST project: studio-$t.png"
    & $phone key 3 | Out-Null
    Start-Sleep 2
}
if ($projects.Count -eq 2 -and $projects[0] -ne $projects[1]) { Add-Result "PASS two separate projects, each with its own assets folder" }
elseif ($projects.Count -eq 2) { Add-Result "FAIL both templates landed in one project ($($projects[0]))" }
Write-Temp "end"
if ($log | Where-Object { $_ -match "FATAL EXCEPTION" }) { Add-Result "FAIL a crash in the log" } else { Add-Result "PASS no crash" }
if ($log | Where-Object { $_ -match "ANR in com\.fadcam" }) { Add-Result "FAIL an ANR in the log" } else { Add-Result "PASS no ANR" }
& $phone key 3 | Out-Null
exit 0
