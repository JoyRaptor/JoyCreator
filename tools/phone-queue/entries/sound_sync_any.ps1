param([string]$Out)
# DEVICE: note9
# (works on any phone with Android 10 and up; no taps: the projects are put in place and exported or played by debug probes; sha256 install guard; never the owner's Note 20)
# AUD-late: after any amount of cutting, is every sound in step with its picture, in the export and in the preview? The
# projects of tools/cloud/emulator/sound_sync.py: 25 touching pieces on every lane, 120 shuffled pieces of three kinds of film
# with music under them, mixed speeds, dissolves, a trimmed film, a sound group, and a twenty-minute film in 200 pieces.
# Exports are pulled and measured on this PC; the preview is recorded from the phone's own mixer (HearProofActivity).
# SILENT: the phone's media volume is set to 0 before anything plays and is left at 0 (owner, 12-22: it was loud at bedtime).
# Its films (TEST-...) and exports are deleted afterwards, its projects (TEST sync ...) go to Trash, and Android's capture permission is put back.
$build = "BUILD"; $what = "WHAT"; $listen = $HEAR
$ErrorActionPreference = "Continue"
$wt = "C:\+Projects\JoyCreator\.claude\worktrees\distracted-hofstadter-51a44a"
$ph = "$wt\tools\phone.ps1"; $py = "$wt\tools\cloud\emulator\sound_sync.py"
$apk = "C:\Temp\phone-queue\apk\NAME\app-default-arm64-v8a-debug.apk"
$src = "C:\Temp\phone-queue\assets-soundsync"
$adb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
$pkg = "com.fadcam.beta"; $dev = "/sdcard/Movies/sync"; $at = "$dev/TEST-"
New-Item -ItemType Directory -Force $Out | Out-Null
$result = Join-Path $Out "result.txt"
Set-Content -Path $result -Value @() -Encoding utf8
function Add-Result([string]$s) { Add-Content -Path $result -Value $s -Encoding utf8 }
$wrong = @(Get-ChildItem "$src\short\*.json", "$src\long\*.json" -Exclude *.plan.json | Where-Object { (Get-Content $_ -Raw) -notmatch '"file:///sdcard/Movies/sync/TEST-' })
if ($wrong) { Add-Result "FAIL setup: these projects do not point at the phone's films: $($wrong.Name -join ', ')"; exit 0 }
$ser = "$(& $ph serial | Select-Object -Last 1)".Trim()
if (-not $ser -or $ser -match "not-attached") { Add-Result "FAIL setup: no device"; exit 0 }
$focus = (& $adb -s $ser shell "dumpsys window | grep mCurrentFocus") -join " "
if ($focus -match "com\.google|gms|permissioncontroller|systemui") { Add-Result "FAIL setup: a system window has focus ($focus); nothing touched"; exit 0 }
if ($focus -match "JoyBrush|joybrush") { Add-Result "FAIL setup: JoyBrush is in front; nothing installed"; exit 0 }
& $ph key 3 | Out-Null
Start-Sleep 2
Add-Result "INFO device $((& $adb -s $ser shell getprop ro.product.model) -join '')"
& $ph install $apk *> (Join-Path $Out "install-app.txt")
$want = (Get-FileHash -LiteralPath $apk -Algorithm SHA256).Hash.ToLower()
# Asked with a time limit, three times: now and then this one call never comes back (1356 and 1359, 12-23), and the queue then ends the entry.
$have = ""
for ($t = 0; $t -lt 3 -and -not $have; $t++) {
    $job = Start-Job { param($adb, $ser, $pkg) $p = ((& $adb -s $ser shell "pm path $pkg") | Where-Object { $_ -match 'base\.apk' } | Select-Object -First 1) -replace '^package:', ''; "$(& $adb -s $ser shell "sha256sum $("$p".Trim())")" } -ArgumentList $adb, $ser, $pkg
    if (Wait-Job $job -Timeout 60) { $have = ("$(Receive-Job $job)" -split '\s+')[0].ToLower() }
    Remove-Job $job -Force
}
if ($have -ne $want) { Add-Result "FAIL GUARD: the installed app is not this APK; nothing run (install-app.txt)"; exit 0 }
Add-Result "PASS installed $build"
& $ph shell-write "mkdir -p $dev" | Out-Null
$films = "film30.mp4","film60.mp4","filmvfr.mp4","wav.wav","mp3.mp3","m4a.m4a","music.mp3"
foreach ($f in $films) { & $ph adb push "$src\short\$f" "$at$f" *>> (Join-Path $Out "push.txt") }
function Put-Project([string]$set, [string]$n) {
    & $ph adb push "$src\$set\$n.json" "/data/local/tmp/TEST-sync-$n.json" *>> (Join-Path $Out "push.txt")
    & $ph shell-write "chmod 644 /data/local/tmp/TEST-sync-$n.json; run-as $pkg mkdir -p files/faditor/projects/TEST-sync-$n; run-as $pkg cp /data/local/tmp/TEST-sync-$n.json files/faditor/projects/TEST-sync-$n/project.json; rm -f /data/local/tmp/TEST-sync-$n.json" *>> (Join-Path $Out "push.txt")
}
function Drop-Project([string]$n) { & $ph shell-write "am start -n $pkg/com.fadcam.ui.RoomDoorActivity -e room studio-cleanup-test --es project 'TEST sync $n'" *>> (Join-Path $Out "cleanup.txt"); Start-Sleep 3 }

foreach ($n in $what.Split(",") | Where-Object { $_ }) {
    $set = if ($n -eq "cuts200") { "long" } else { "short" }
    if ($set -eq "long") {   # its music is a longer file of the same name: swapped in, last of all
        foreach ($f in "long.mp4","music.mp3") { & $ph adb push "$src\long\$f" "$at$f" *>> (Join-Path $Out "push.txt") }
    }
    Put-Project $set $n
    & $adb -s $ser logcat -c
    & $ph shell-write "am start -n $pkg/com.fadcam.ui.faditor.export.ExportDebugActivity -e project_id TEST-sync-$n --ez keep_awake true" *>> (Join-Path $Out "export-start.txt")
    $sw = [Diagnostics.Stopwatch]::StartNew(); $end = $null
    while ($sw.Elapsed.TotalSeconds -lt $(if ($set -eq "long") { 900 } else { 300 })) {
        Start-Sleep 3
        $end = (& $adb -s $ser logcat -d -s ExportService:*) | Where-Object { $_ -match "Export completed|Export failed|Export cancelled" } | Select-Object -First 1
        if ($end) { break }
    }
    $took = [int]$sw.Elapsed.TotalSeconds
    Start-Sleep 5
    $log = $null; for ($t = 0; $t -lt 4 -and -not $log; $t++) { $log = & $adb -s $ser logcat -d; if (-not $log) { Start-Sleep 3 } }
    $log | Set-Content (Join-Path $Out "logcat-$n.txt")
    foreach ($l in ($log | Where-Object { $_ -match "EncoderDelay|OnTimeEncoders" } | Select-Object -First 2)) { Add-Result ("INFO " + ($l -replace '^.*?((EncoderDelay|OnTimeEncoders) *: )', '$1')) }
    $file = $null
    foreach ($l in $log) { if ($l -match 'Exported into the Joy Creator folder: (.+)$') { $file = ($Matches[1].Trim() -split '/')[-1] } }
    Drop-Project $n
    if (-not $end -or $end -match "failed|cancelled" -or -not $file) { Add-Result "FAIL export ${n}: $end $file"; continue }
    $remote = @(& $adb -s $ser shell "find /storage/emulated/0/ -name '$file' -type f 2>/dev/null") | Where-Object { $_ -match '^/storage/' } | Select-Object -First 1
    $got = Join-Path $Out "$n.mp4"
    & $ph adb pull "$("$remote".Trim())" $got *>> (Join-Path $Out "pull.txt")
    if (-not (Test-Path $got)) { Add-Result "FAIL could not pull $file"; continue }
    Add-Result "INFO --- $n, exported in $took s"
    foreach ($l in (& python $py measure $got "$src\$set\$n.plan.json" 2>&1)) { Add-Result "$l" }
    & $ph shell-write "rm -f '$("$remote".Trim())'" | Out-Null   # the export this entry just made, by the name the app logged for it
}

if ($listen) {
    & $ph shell-write "media volume --stream 3 --set 0" *>> (Join-Path $Out "hear.txt")
    Add-Result "INFO media volume: $(((& $adb -s $ser shell "media volume --stream 3 --get") | Where-Object { $_ -match 'volume is' }) -join ' ')"
    $may = "$(& $adb -s $ser shell "appops get $pkg PROJECT_MEDIA")".Trim()
    & $ph shell-write "pm grant $pkg android.permission.RECORD_AUDIO; appops set $pkg PROJECT_MEDIA allow" *>> (Join-Path $Out "hear.txt")
    try {
        foreach ($n in "group","cuts25","shuffled") {
            Put-Project "short" $n
            $ms = [int](Get-Content "$src\short\$n.plan.json" -Raw | ConvertFrom-Json).ms + 4000
            if ("$((& $adb -s $ser shell "media volume --stream 3 --get") -join ' ')" -notmatch 'volume is 0 ') { Add-Result "FAIL setup: the media volume is not 0; nothing played"; break }
            & $adb -s $ser logcat -c
            & $ph shell-write "am start -n $pkg/com.fadcam.ui.faditor.HearProofActivity -e project_id TEST-sync-$n --el ms $ms" *>> (Join-Path $Out "hear.txt")
            $sw = [Diagnostics.Stopwatch]::StartNew(); $end = $null
            while ($sw.Elapsed.TotalSeconds -lt ($ms / 1000 + 45)) {
                Start-Sleep 3
                $end = (& $adb -s $ser logcat -d -s HEARPROOF:*) | Where-Object { $_ -match "HEARPROOF DONE|FAIL" } | Select-Object -First 1
                if ($end) { break }
            }
            Start-Sleep 3
            & $adb -s $ser logcat -d | Set-Content (Join-Path $Out "logcat-hear-$n.txt")
            $got = Join-Path $Out "hear-$n.pcm"; $there = "/sdcard/Android/data/$pkg/files/hearproof/TEST-sync-$n.pcm"
            & $ph adb pull $there $got *>> (Join-Path $Out "pull.txt")
            & $ph shell-write "rm -f $there" | Out-Null
            & $ph key 3 | Out-Null
            Drop-Project $n
            if (-not (Test-Path $got)) { Add-Result "FAIL preview ${n}: nothing was recorded ($end)"; continue }
            Add-Result "INFO --- $n, the preview"
            foreach ($l in (& python $py hear $got "$src\short\$n.plan.json" 2>&1)) { Add-Result "$l" }
        }
    } finally {
        $back = if ($may -match "allow") { "allow" } else { "default" }
        & $ph shell-write "appops set $pkg PROJECT_MEDIA $back" *>> (Join-Path $Out "hear.txt")
        & $ph shell-write "media volume --stream 3 --set 0" *>> (Join-Path $Out "hear.txt")
    }
}
foreach ($f in $films + "long.mp4") { & $ph shell-write "rm -f $at$f" *>> (Join-Path $Out "cleanup.txt") }
& $ph key 3 | Out-Null
Add-Result "END"
exit 0
