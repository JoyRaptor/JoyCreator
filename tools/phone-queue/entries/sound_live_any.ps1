param([string]$Out)
# DEVICE: note9
# (works on any phone with Android 10 and up; no taps: a debug probe plays the projects; sha256 install guard; never the owner's Note 20)
# AUD-live: does the PREVIEW play what the export writes? Each project is exported and played in the editor; what the phone's own
# mixer puts out is recorded (HearProofActivity) and compared with the file, piece by piece (sound_sync.py compare). A run is
# project:way:scene, way = mix (the new way), old (as before) or auto (the setting's Automatic), scene = switch (as before, the other way, back, in one project), play, cuts (sounds are cut at the
# playhead while it plays), scrub (played, paused, moved, played on) or undo (cut while playing, taken back with Undo, played). two:old:two plays no project but two test sounds: how far can the recording itself be trusted? Memory is read while it plays. With MINUTES over 0 the
# long run follows: that many minutes of playing round and round with cuts in between, with memory, heat and place every minute.
# SILENT: the phone's media volume is set to 0 before anything plays and is left at 0 (owner, 12-22: it was loud at bedtime).
# Its films (TEST-...) and exports are deleted afterwards, its projects (TEST sync ...) go to Trash, and Android's capture permission is put back.
$build = "BUILD"; $runs = "RUNS"; $minutes = MINUTES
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
$films = "film30.mp4","film60.mp4","filmvfr.mp4","wav.wav","mp3.mp3","m4a.m4a","music.mp3","pip.mp4"
foreach ($f in $films) { & $ph adb push "$src\short\$f" "$at$f" *>> (Join-Path $Out "push.txt") }
function Put-Project([string]$set, [string]$n) {
    & $ph adb push "$src\$set\$n.json" "/data/local/tmp/TEST-sync-$n.json" *>> (Join-Path $Out "push.txt")
    & $ph shell-write "chmod 644 /data/local/tmp/TEST-sync-$n.json; run-as $pkg mkdir -p files/faditor/projects/TEST-sync-$n; run-as $pkg cp /data/local/tmp/TEST-sync-$n.json files/faditor/projects/TEST-sync-$n/project.json; rm -f /data/local/tmp/TEST-sync-$n.json" *>> (Join-Path $Out "push.txt")
}
function Drop-Project([string]$n) { & $ph shell-write "am start -n $pkg/com.fadcam.ui.RoomDoorActivity -e room studio-cleanup-test --es project 'TEST sync $n'" *>> (Join-Path $Out "cleanup.txt"); Start-Sleep 3 }


function Heat { ((& $adb -s $ser shell "dumpsys battery") | Where-Object { $_ -match 'temperature' }) -replace '\D', '' }
function Memory { $m = (& $adb -s $ser shell "dumpsys meminfo `$(pidof $pkg)") -join "`n"; $m | Out-File (Join-Path $Out "meminfo.txt") -Append -Encoding utf8; $j = if ($m -match 'Java Heap:\s+(\d+)') { [int]($Matches[1] / 1024) }; $nat = if ($m -match 'Native Heap:\s+(\d+)') { [int]($Matches[1] / 1024) }; $t = if ($m -match 'TOTAL( PSS)?:?\s+(\d+)') { [int]($Matches[2] / 1024) }; "java $j MB, native $nat MB, all $t MB" }

$exported = @{}
function Export-Project([string]$n) {
    if ($exported[$n]) { return }
    & $adb -s $ser logcat -c
    & $ph shell-write "am start -n $pkg/com.fadcam.ui.faditor.export.ExportDebugActivity -e project_id TEST-sync-$n --ez keep_awake true" *>> (Join-Path $Out "export-start.txt")
    $sw = [Diagnostics.Stopwatch]::StartNew(); $end = $null
    while ($sw.Elapsed.TotalSeconds -lt 300) {
        Start-Sleep 3
        $end = (& $adb -s $ser logcat -d -s ExportService:*) | Where-Object { $_ -match "Export completed|Export failed|Export cancelled" } | Select-Object -First 1
        if ($end) { break }
    }
    Start-Sleep 5
    $file = $null
    foreach ($l in (& $adb -s $ser logcat -d)) { if ($l -match 'Exported into the Joy Creator folder: (.+)$') { $file = ($Matches[1].Trim() -split '/')[-1] } }
    if (-not $file) { Add-Result "FAIL export ${n}: $end"; return }
    $remote = @(& $adb -s $ser shell "find /storage/emulated/0/ -name '$file' -type f 2>/dev/null") | Where-Object { $_ -match '^/storage/' } | Select-Object -First 1
    & $ph adb pull "$("$remote".Trim())" (Join-Path $Out "$n.mp4") *>> (Join-Path $Out "pull.txt")
    & $ph shell-write "rm -f '$("$remote".Trim())'" | Out-Null   # the export this entry just made, by the name the app logged for it
    $exported[$n] = $true
}

& $ph shell-write "media volume --stream 3 --set 0" *>> (Join-Path $Out "hear.txt")
$may = "$(& $adb -s $ser shell "appops get $pkg PROJECT_MEDIA")".Trim()
& $ph shell-write "pm grant $pkg android.permission.RECORD_AUDIO; appops set $pkg PROJECT_MEDIA allow" *>> (Join-Path $Out "hear.txt")
function Hear-Project([string]$n, [string]$way, [string]$scene, [int]$ms) {
    if ("$((& $adb -s $ser shell "media volume --stream 3 --get") -join ' ')" -notmatch 'volume is 0 ') { Add-Result "FAIL setup: the media volume is not 0; nothing played"; return $null }
    $label = "$n-$way-$scene"
    & $adb -s $ser logcat -c
    & $ph shell-write "am start -n $pkg/com.fadcam.ui.faditor.HearProofActivity -e project_id TEST-sync-$n --el ms $ms $(if ($way -eq 'auto') { '--ez automatic true' } elseif ($way -eq 'old') { '--ez one_mix false' } else { '--ez one_mix true' }) -e do $scene" *>> (Join-Path $Out "hear.txt")
    $sw = [Diagnostics.Stopwatch]::StartNew(); $end = $null; $mem = $null
    while ($sw.Elapsed.TotalSeconds -lt ($ms / 1000 + 45)) {
        Start-Sleep 3
        if (-not $mem -and $sw.Elapsed.TotalSeconds -gt 15) { $mem = Memory }
        $end = (& $adb -s $ser logcat -d -s HEARPROOF:*) | Where-Object { $_ -match "HEARPROOF DONE|FAIL" } | Select-Object -First 1
        if ($end) { break }
    }
    Start-Sleep 3
    $log = & $adb -s $ser logcat -d
    $log | Set-Content (Join-Path $Out "logcat-$label.txt")
    $got = Join-Path $Out "$label.pcm"; $there = "/sdcard/Android/data/$pkg/files/hearproof/TEST-sync-$n.pcm"
    & $ph adb pull $there $got *>> (Join-Path $Out "pull.txt")
    & $ph shell-write "rm -f $there" | Out-Null
    & $ph key 3 | Out-Null
    foreach ($l in ($log | Where-Object { $_ -match "HEARPROOF *: (LANES|FAIL|CUT)" })) { Add-Result ("INFO " + ($l -replace '^.*?HEARPROOF *: ', '')) }
    Add-Result "INFO while it played: $mem; outputs refused $(@($log | Where-Object { $_ -match 'no more tracks available' }).Count) times"
    foreach ($l in ($log | Where-Object { $_ -match "FATAL EXCEPTION" } | Select-Object -First 1)) { Add-Result "FAIL ${label}: the app crashed ($(($log | Select-String 'FATAL EXCEPTION' -Context 0,2 | Select-Object -First 1).Context.PostContext[1] -replace '^.*AndroidRuntime: ', ''))" }
    if (Test-Path $got) { return $got }
    Add-Result "FAIL preview ${label}: nothing was recorded ($end)"; return $null
}

try {
    foreach ($run in $runs.Split(",") | Where-Object { $_ }) {
        $n, $way, $scene = $run.Split(":")
        if ($n -eq "two") {   # two test sounds instead of a project: how far can the recording itself be trusted?
            Add-Result "INFO --- two test sounds"
            $got = Hear-Project "two" "old" "two" 90000
            if ($got) { foreach ($l in (& python $py two $got (Join-Path $Out "logcat-two-old-two.txt") 2>&1)) { Add-Result "$l" } }
            continue
        }
        Put-Project "short" $n
        Export-Project $n
        $plan = "$src\short\$n.plan.json"; $ms = [int](Get-Content $plan -Raw | ConvertFrom-Json).ms + $(if ($scene -eq "scrub") { -3000 } else { 3000 })
        Add-Result "INFO --- $n, $(if ($way -eq 'old') { 'as before' } elseif ($way -eq 'auto') { 'Automatic' } else { 'the new way' }), $scene"
        $got = Hear-Project $n $way $scene $ms
        if ($got) {
            if (Test-Path (Join-Path $Out "$n.mp4")) { foreach ($l in (& python $py compare $got (Join-Path $Out "$n.mp4") $plan 2>&1)) { Add-Result "$l" } }
            else { foreach ($l in (& python $py hear $got $plan 2>&1)) { Add-Result "$l" } }
        }
        Drop-Project $n
    }
    if ($minutes -gt 0) {
        $n = "four25"
        Put-Project "short" $n
        Export-Project $n
        Add-Result "INFO --- the long run: $minutes minutes, heat $(Heat)"
        $until = (Get-Date).AddMinutes($minutes); $k = 0
        while ((Get-Date) -lt $until) {
            $k++
            $got = Hear-Project $n "mix" $(if ($k % 2) { "play" } else { "cuts" }) 15000
            if ($got) {
                $c = @(& python $py compare $got (Join-Path $Out "$n.mp4") "$src\short\$n.plan.json" 2>&1)
                Add-Result "INFO round ${k}: heat $(Heat), $(Memory)"
                foreach ($l in ($c | Where-Object { $_ -match "against export|NOT MEASURED|preview film" })) { Add-Result "$l" }
                if ($k -gt 1) { Remove-Item $got }
            }
            Put-Project "short" $n   # the cuts are taken back
        }
        Drop-Project $n
    }
} finally {
    $back = if ($may -match "allow") { "allow" } else { "default" }
    & $ph shell-write "appops set $pkg PROJECT_MEDIA $back" *>> (Join-Path $Out "hear.txt")
    & $ph shell-write "media volume --stream 3 --set 0" *>> (Join-Path $Out "hear.txt")
}
foreach ($f in $films) { & $ph shell-write "rm -f $at$f" *>> (Join-Path $Out "cleanup.txt") }
& $ph key 3 | Out-Null
Add-Result "END"
exit 0
