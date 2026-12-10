param([string]$Out)
# W1-P063 SpriteLab: reload after Joybot finishes a sheet (spritelab-bench worker, 2026-12-10). Any device (pending-any\).
# The debug-only SpriteLabBenchActivity makes a TEST project per run ("TEST SpriteLab reload <edit> <fault> (agent)"),
# opens SpriteLab on its sheet and makes ONE edit through the screen's own controls: edit=pin presses "Pin this frame as
# the onion ghost", edit=name types a new name into the name field. Within 0.3 s (before the 1.5 s autosave) the bench's
# own black screen goes over SpriteLab, so it pauses and stops with the edit not yet saved. A Joybot job then changes
# the sheet on disk through DirectRunner, the path a finished idea uses (set_sprite_options: pivot 0.2, 0.3). The bench
# screen goes away, SpriteLab comes back, and the bench reads what SpriteLab now holds (its live-editor copy, what
# Joybot himself reads). PASS needs BOTH: the Joybot pivot on show AND the edit still there.
# Two planted-fault controls must FAIL that same check, or it proves nothing:
#   fault=noreload  SpriteLab's reload on return is skipped (the Joybot change must be missing);
#   fault=stalejob  the job writes a copy read before the edit (the edit must be missing).
# The TEST projects are left in place for deleting by hand.
$ErrorActionPreference = "Continue"
$phone = "C:\+Projects\JoyCreator\tools\phone.ps1"
$apk   = "__APK__"
$adb   = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
$pkg   = "com.fadcam.beta"
$bench = "$pkg/com.fadcam.ui.faditor.sprite.SpriteLabBenchActivity"
New-Item -ItemType Directory -Force $Out | Out-Null
$result = Join-Path $Out "result.txt"
Set-Content -Path $result -Value @() -Encoding utf8
function Add-Result([string]$s) { Add-Content -Path $result -Value $s -Encoding utf8 }
function Write-Temp([string]$tag) {
    $b = (& $adb -s $ser shell "dumpsys battery | grep temperature") -join " "
    $c = (& $adb -s $ser shell "cat /sys/class/thermal/thermal_zone0/temp 2>/dev/null") -join " "
    Add-Content (Join-Path $Out "temperatures.txt") ("{0} {1} battery[{2}] chip0[{3}]" -f (Get-Date -Format "HH:mm:ss"), $tag, $b.Trim(), $c.Trim())
}
function Get-Bench([string]$line) { ($line -replace '^.*SpriteLabBench\s*:\s*', '').Trim() }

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
$since = "$(& $adb -s $ser shell "date +'%m-%d %H:%M:%S.000'")".Trim()
Write-Temp "start"

$runs = @(
    @{ edit = "pin";  fault = "none" },
    @{ edit = "name"; fault = "none" },
    @{ edit = "pin";  fault = "noreload" },
    @{ edit = "pin";  fault = "stalejob" }
)
$stamp = Get-Date -Format "MMddHHmmss"
foreach ($r in $runs) {
    $e = $r.edit; $fl = $r.fault
    $tag = "$e-$fl"
    $token = "p063-$stamp-$tag"
    & $phone shell-write "am start --activity-multiple-task -n $bench --es mode reload --es edit $e --es fault $fl --es run $token" *>> (Join-Path $Out "start.txt")
    $lines = @()
    $done = $false
    for ($i = 0; $i -lt 90; $i++) {
        Start-Sleep 1
        $lines = @(& $adb -s $ser logcat -d -s SpriteLabBench:* | Where-Object { $_ -match "run=$token\b" })
        if ($lines | Where-Object { $_ -match "done " }) { $done = $true; break }
    }
    $lines | Set-Content (Join-Path $Out "bench-$tag.txt")
    $f = (& $adb -s $ser shell "dumpsys window | grep mCurrentFocus") -join " "
    Add-Content (Join-Path $Out "focus.txt") "${tag}: $f"
    & $phone shot (Join-Path $Out "spritelab-$tag.png") | Out-Null
    if (-not $done) { Add-Result "FAIL ${tag}: no 'done' from the bench within 90 s (bench-$tag.txt)" }
    foreach ($k in @("made project=", "edit (pin pressed|name typed)=", "leaving fileHasEdit=", "away labStopped=", "job (changed|stale)")) {
        $hit = $lines | Where-Object { $_ -match $k } | Select-Object -Last 1
        if ($hit) { Add-Content (Join-Path $Out "steps.txt") "${tag}: $(Get-Bench $hit)" }
    }
    $res = $lines | Where-Object { $_ -match "result edit=" } | Select-Object -Last 1
    if (-not $res) { Add-Result "FAIL ${tag}: no result line (bench-$tag.txt)"; & $phone key 3 | Out-Null; Start-Sleep 2; continue }
    $txt = Get-Bench $res
    $joy = $res -match "joybot=yes"
    $kept = $res -match " edit=yes"
    $pass = $res -match "verdict=PASS"
    $editDone = ($lines | Where-Object { $_ -match "edit (pin pressed|name typed)=true" }).Count -gt 0
    if (-not $editDone) { Add-Result "FAIL ${tag}: the bench could not make the edit through SpriteLab's own control (bench-$tag.txt)" }
    $jobRan = ($lines | Where-Object { $_ -match "job changed=true|job stale write saved=true" }).Count -gt 0
    if (-not $jobRan) { Add-Result "FAIL ${tag}: the Joybot job did not change the file (bench-$tag.txt)" }
    switch ($fl) {
        "none" {
            if ($pass -and $editDone -and $jobRan) {
                Add-Result "PASS reload ${e}: SpriteLab came back showing the Joybot change AND kept the $e edit ($txt)"
            } else {
                Add-Result "FAIL reload ${e}: joybot change on show=$joy, $e edit kept=$kept ($txt)"
            }
        }
        "noreload" {
            if (-not $pass -and -not $joy -and $jobRan) { Add-Result "PASS control noreload: with SpriteLab's reload skipped the same check FAILS (Joybot change missing), so it can see a missing reload ($txt)" }
            else { Add-Result "FAIL control noreload: the check did not fail with the reload skipped, so it proves nothing ($txt)" }
        }
        "stalejob" {
            if (-not $pass -and -not $kept -and $jobRan) { Add-Result "PASS control stalejob: a job writing a copy from before the edit makes the same check FAIL (edit missing), so it can see a lost edit ($txt)" }
            else { Add-Result "FAIL control stalejob: the check did not fail when the edit was overwritten, so it proves nothing ($txt)" }
        }
    }
    Add-Result "LOOK SpriteLab back after the job, $tag (a 'changes applied' toast on the runs that reloaded): spritelab-$tag.png"
    & $phone key 3 | Out-Null
    Start-Sleep 2
}
Add-Result "LOOK steps per run (edit made, unsaved when leaving, saved by SpriteLab on the way out, the job's write): steps.txt"
Add-Result "LOOK the four TEST projects 'TEST SpriteLab reload ... (agent)' stay on the phone for deleting by hand"

$log = @(& $adb -s $ser logcat -d -T "$since")
$log | Set-Content (Join-Path $Out "logcat.txt")
$log | Where-Object { $_ -match "SpriteLab\s*:.*(Joybot reload|back from Joybot)" } | Set-Content (Join-Path $Out "spritelab-reload-lines.txt")
Write-Temp "end"
if ($log | Where-Object { $_ -match "FATAL EXCEPTION" }) { Add-Result "FAIL a crash in the log" } else { Add-Result "PASS no crash" }
if ($log | Where-Object { $_ -match "ANR in com\.fadcam" }) { Add-Result "FAIL an ANR in the log" } else { Add-Result "PASS no ANR" }
& $phone key 3 | Out-Null
exit 0
