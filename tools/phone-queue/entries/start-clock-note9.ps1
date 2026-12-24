param([string]$Out)
# DEVICE: note9
# The first ten seconds on the real phone, silently: from the tap on the icon to a lobby that answers, and into each room and back.
# One or two builds of the debug app, in turn (old, new, old, new), so both meet the same phone. The app writes the marks itself
# (com.fadcam.perf.StartClock, only while its file startclock is there); tools/cloud/emulator/start_clock.py reads them.
# What stands in for what, because nothing here restarts the phone or clears anything:
#   just installed   the compiled code Android made for the app is thrown away first, as on the day of an install
#   after a restart  the app's files are pushed out of the phone's memory by reading 9 GB of other things, and its program is closed
#   put away         the phone has closed the program behind the person's back (am kill), as after a day in the background
#   short of memory  another program holds most of the phone's free memory while the app opens
# Touches no work: rooms are opened on TEST things and left with Back; nothing is uninstalled or cleared, no setting is changed.
# Queue it with its APKs: tools\phone-queue-add.ps1 -Script <a copy with @TREE@ and @BUILDS@ filled in> -Device note9 -Apk <old>[, <new>]
$tree = "@TREE@"
$builds = @(@BUILDS@)     # @("old", "<apk>", "<commit>"), @("new", "<apk>", "<commit>")
$turns = @TURNS@          # how many times round
$stacks = $@STACKS@       # one extra opening per build that also says what the main thread was doing
$ErrorActionPreference = "Continue"
$ph = Join-Path $tree "tools\phone.ps1"
$python = (Get-Command python).Source
$clock = Join-Path $tree "tools\cloud\emulator\start_clock.py"
$pkg = "com.fadcam.beta"
$icon = "am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10200000 -n $pkg/com.fadcam.SplashActivity"
New-Item -ItemType Directory -Force $Out | Out-Null
$result = Join-Path $Out "result.txt"
Set-Content -Path $result -Value @() -Encoding utf8
function Add-Result([string]$s) { Add-Content -Path $result -Value $s -Encoding utf8 }
function Invoke-Phone { & $ph @args 2>&1 | Out-String }
function Save-Log([string]$name) {
    $f = Join-Path $Out ($name -replace ' ', '_' -replace '$', '.log')
    $t = Invoke-Phone adb logcat -d -v epoch -s StartClock:I ActivityManager:I ActivityTaskManager:I
    [IO.File]::WriteAllText($f, $t)
    return $f
}
function Clear-Log { Invoke-Phone adb logcat -b main -b system -c | Out-Null; Start-Sleep -Milliseconds 700 }
function Close-App { Invoke-Phone shell-write am force-stop $pkg | Out-Null; Start-Sleep 2 }
function Go-Home { Invoke-Phone key KEYCODE_HOME | Out-Null; Start-Sleep 2 }
# One opening from the icon, its log saved and read.
function Open-App([string]$name, [int]$secs = 9) {
    Clear-Log
    Invoke-Phone shell-write $icon | Out-Null
    Start-Sleep $secs
    $f = Save-Log $name
    Add-Result ("INFO $name | " + ((& $python $clock read $f 2>&1 | Out-String).Trim() -replace '^.*?\| ', ''))
}
function Set-Clock([string]$words) {
    Invoke-Phone shell-write "run-as $pkg sh -c 'echo -n $words > files/startclock'" | Out-Null
}

$began = $false
try {
    foreach ($b in $builds) { if (-not (Test-Path $b[1])) { Add-Result "FAIL setup: APK missing: $($b[1])"; exit 0 } }
    & $ph holds | Out-Null
    if ($LASTEXITCODE -ne 0) { Add-Result "FAIL setup: the queue does not hold the phone"; exit 0 }
    $focus = Invoke-Phone adb shell "dumpsys window | grep mCurrentFocus"
    if ($focus -match "com\.google|gms|permissioncontroller|joybrush") { Add-Result "FAIL setup: something else is in front ($($focus.Trim())); nothing touched"; exit 0 }
    $began = $true
    Invoke-Phone shell-write cmd media_session volume --stream 3 --set 0 | Out-Null
    if ((Invoke-Phone adb shell "dumpsys audio | grep -A4 STREAM_MUSIC:") -notmatch 'streamVolume:0') { Add-Result "FAIL setup: the phone is not silent; nothing run"; exit 0 }
    Add-Result ("INFO the phone: " + ((Invoke-Phone adb shell "cat /proc/meminfo | head -3") -replace '\s+', ' '))
    Add-Result ("INFO projects on it: " + (Invoke-Phone adb shell "run-as $pkg ls files/faditor/projects | wc -l").Trim())

    for ($turn = 1; $turn -le $turns; $turn++) {
        foreach ($b in $builds) {
            $who = "$($b[0]) $turn"
            Go-Home
            Invoke-Phone install $b[1] | Set-Content (Join-Path $Out "install-$($b[0]).txt")
            $path = ((Invoke-Phone adb shell pm path $pkg) -split "`r?`n" | Where-Object { $_ -match 'base\.apk' } | Select-Object -First 1) -replace '^package:', ''
            $have = ((Invoke-Phone adb shell sha256sum ($path.Trim())).Trim() -split '\s+')[0]
            if ($have -ne (Get-FileHash -LiteralPath $b[1] -Algorithm SHA256).Hash.ToLower()) { Add-Result "FAIL GUARD: the app on the phone is not $($b[2])"; exit 0 }
            Set-Clock ""
            Invoke-Phone shell-write "cmd package compile --reset $pkg" | Out-Null

            Close-App; Open-App "$who just installed" 14
            if ($turn -eq 1) { Invoke-Phone shot (Join-Path $Out "$($b[0]).png") | Out-Null }
            if ((Invoke-Phone adb shell "dumpsys window | grep mCurrentFocus") -notmatch 'MainActivity') { Add-Result "FAIL $who did not come up in the lobby (picture $($b[0]).png)" }
            foreach ($n in 1..3) { Go-Home; Close-App; Open-App "$who closed $n" }
            if ($stacks -and $turn -eq 1) { Go-Home; Set-Clock "stacks"; Close-App; Open-App "$who stacks" 12; Set-Clock "" }

            Go-Home; Clear-Log; Open-App "$who still there" 5
            foreach ($n in 1..2) {
                Go-Home; Start-Sleep 2
                Invoke-Phone shell-write am kill $pkg | Out-Null
                Start-Sleep 2; Open-App "$who put away $n"
            }
            Go-Home; Close-App
            Invoke-Phone adb shell "cat /sdcard/DCIM/Camera/*.mp4 /sdcard/Movies/*.mp4 /system/app/*/*.apk /system/priv-app/*/*.apk /system/framework/* 2>/dev/null | head -c 9000000000 | wc -c" | Set-Content (Join-Path $Out "read-out-of-memory.txt")
            Open-App "$who after a restart" 14

            # Short of memory: a shell program holds most of what is free, and lets go by itself after 45 s.
            Go-Home; Close-App
            $free = [int64]([regex]::Match((Invoke-Phone adb shell "cat /proc/meminfo"), 'MemAvailable:\s+(\d+)').Groups[1].Value)
            $hold = [int64][Math]::Max(0, ($free - 700000)) * 1024
            $job = Start-Job { param($ph, $holder, $slot, $n) $env:JB_PHONE_HOLDER = $holder; $env:PHONE_SLOT = $slot
                & $ph shell-write "(head -c $n /dev/urandom; sleep 25) | timeout 60 tail -c $n > /dev/null" } -ArgumentList $ph, $env:JB_PHONE_HOLDER, $env:PHONE_SLOT, $hold
            Start-Sleep 22
            Add-Result ("INFO $who short of memory: " + ((Invoke-Phone adb shell "cat /proc/meminfo | grep MemAvailable") -replace '\s+', ' '))
            Open-App "$who short of memory" 12
            Wait-Job $job -Timeout 60 | Out-Null; Remove-Job $job -Force

            # The rooms, on TEST things, and back.
            Close-App; Open-App "$who before the rooms" 8
            $rooms = @("studio", "FaditorEditorActivity", "--es seed_test 'TEST start clock'"), @("joybrush-new", "JoyBrushActivity", ""), @("vislab", "VisLabActivity", ""),
                @("textlab", "TextLabActivity", ""), @("avatar", "AvatarRoomActivity", "")
            foreach ($r in $rooms) {
                foreach ($n in 1..2) {
                    Clear-Log
                    Invoke-Phone shell-write "am start -n $pkg/com.fadcam.ui.RoomDoorActivity -e room $($r[0]) $($r[2])" | Out-Null
                    Start-Sleep 8
                    $f = Save-Log "$who into $($r[0]) $n"
                    Add-Result ("INFO $who into $($r[0]) $n | " + ((& $python $clock read --to $r[1] $f 2>&1 | Out-String).Trim() -replace '^.*?\| ', ''))
                    Clear-Log
                    Invoke-Phone key KEYCODE_BACK | Out-Null
                    Start-Sleep 4
                    $f = Save-Log "$who back from $($r[0]) $n"
                    Add-Result ("INFO $who back from $($r[0]) $n | " + ((& $python $clock read --back $f 2>&1 | Out-String).Trim() -replace '^.*?\| ', ''))
                    if ((Invoke-Phone adb shell "dumpsys window | grep mCurrentFocus") -notmatch 'MainActivity') { Invoke-Phone shell-write $icon | Out-Null; Start-Sleep 4 }
                }
            }
            $crash = Invoke-Phone adb logcat -d -b crash
            if ($crash -match 'FATAL EXCEPTION|Fatal signal') { $crash | Set-Content (Join-Path $Out "crash-$($b[0]).txt"); Add-Result "LOOK a crash is in the phone's log (crash-$($b[0]).txt); it may be older than this check" }
        }
    }
    Add-Result "PASS ran to the end"
} finally {
    if ($began) {
        Invoke-Phone shell-write am force-stop $pkg | Out-Null
        Invoke-Phone start "$pkg/com.fadcam.ui.RoomDoorActivity" -e room studio-cleanup-test --es project "TEST start clock" | Out-Null
        Start-Sleep 5
        Invoke-Phone shell-write am force-stop $pkg | Out-Null
        Invoke-Phone shell-write "run-as $pkg mv files/startclock files/TEST_startclock" | Out-Null
        Invoke-Phone shell-write "run-as $pkg rm files/TEST_startclock" | Out-Null
        Invoke-Phone shell-write cmd media_session volume --stream 3 --set 0 | Out-Null
        Invoke-Phone key KEYCODE_HOME | Out-Null
    }
}
exit 0
