param([string]$Out)
# DEVICE: note9
# The crash card on the real phone (12-23): CrashCardTest (real touches on every button, everywhere, Back, beside, once), then
# true cold starts of the app with a made-up report waiting. "Send" is only pressed inside the test, which catches the share
# sheet. The person's own report, if one waits, is kept with the results. Fill in @TREE@, @DIR@ and @SHA@, then queue it with its APKs.
$tree = "@TREE@"
$build = "@SHA@"
$ErrorActionPreference = "Continue"
$ph = Join-Path $tree "tools\phone.ps1"
$apk = "@DIR@\app-default-arm64-v8a-debug.apk"
$tapk = "@DIR@\app-default-debug-androidTest.apk"
$python = (Get-Command python).Source
$pkg = "com.fadcam.beta"
$runner = "com.fadcam.beta.test/androidx.test.runner.AndroidJUnitRunner"
$project = "TEST joybot landings"
New-Item -ItemType Directory -Force $Out | Out-Null
$result = Join-Path $Out "result.txt"
Set-Content -Path $result -Value @() -Encoding utf8
function Add-Result([string]$s) { Add-Content -Path $result -Value $s -Encoding utf8 }
function Add-Check([bool]$good, [string]$what, [string]$why = "") {
    if ($good) { Add-Result "PASS $what" } else { Add-Result "FAIL ${what}: $why" }
}
function Invoke-Phone { & $ph @args 2>&1 | Out-String }
function Save-Shot([string]$n) { Invoke-Phone shot (Join-Path $Out "$n.png") | Out-Null }

# The phone's own status bar sometimes stays spread over the whole screen, unseen, and swallows every tap (12-23).
function Test-BarStuck {
    $bar = ((Invoke-Phone adb shell dumpsys input) -split "`r?`n") | Where-Object { $_ -match "name='Window\{\w+ u0 StatusBar\}'" } | Select-Object -First 1
    if ("$bar" -match 'touchableRegion=\[0,0\]\[\d+,(\d+)\]') { return ([int]$Matches[1] -gt 800) }
    return $false
}
function Free-Touch {
    for ($r = 0; $r -lt 4; $r++) {
        if (-not (Test-BarStuck)) { return $true }
        Add-Result "INFO the phone's status bar lies over the whole screen and takes every tap: drawn down and up again"
        Invoke-Phone shell-write cmd statusbar expand-notifications | Out-Null; Start-Sleep 2
        Invoke-Phone shell-write cmd statusbar collapse | Out-Null; Start-Sleep 3
    }
    return (-not (Test-BarStuck))
}

# -- his words, from the log and from the screen --
function Clear-Heard { Invoke-Phone adb logcat -b main -c | Out-Null; Start-Sleep -Milliseconds 700 }
function Get-Heard { return (Invoke-Phone adb logcat -d -s JoybotSay:I JoybotHelp:I JoybotDone:I) }
function Wait-Heard([string]$rx, [int]$secs = 20) {
    $until = (Get-Date).AddSeconds($secs)
    while ((Get-Date) -lt $until) { if ((Get-Heard) -match $rx) { return $true }; Start-Sleep 1 }
    return $false
}
function Get-Last { return ((((Get-Heard) -split "`r?`n") | Where-Object { $_ -match 'Joybot(Say|Help|Done)' } | Select-Object -Last 2) -join " / ") }
function Get-Screen {
    for ($i = 0; $i -lt 4; $i++) {
        $n = "q$([DateTime]::Now.Ticks).xml"
        Invoke-Phone shell-write "am broadcast -n $pkg/com.fadcam.debug.ViewTreeDumpReceiver --es out $n --ez all true" | Out-Null
        $raw = Invoke-Phone adb shell run-as $pkg cat "files/viewtree/$n"
        if ($raw -match '<node') {
            return @([regex]::Matches($raw, '<node [^>]*>') | ForEach-Object {
                $b = [regex]::Match($_.Value, 'bounds="\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]"')
                if ($b.Success) {
                    $w = @(1..4 | ForEach-Object { [int]$b.Groups[$_].Value })
                    [pscustomobject]@{
                        Text = [System.Net.WebUtility]::HtmlDecode([regex]::Match($_.Value, ' text="([^"]*)"').Groups[1].Value)
                        Desc = [System.Net.WebUtility]::HtmlDecode([regex]::Match($_.Value, 'content-desc="([^"]*)"').Groups[1].Value)
                        X = [int](($w[0] + $w[2]) / 2); Y = [int](($w[1] + $w[3]) / 2); Shown = ($w[2] -gt $w[0] -and $w[3] -gt $w[1])
                    }
                }
            })
        }
        Start-Sleep 1
    }
    return @()
}
function Wait-Screen([string]$rx, [int]$secs = 20) {
    $until = (Get-Date).AddSeconds($secs)
    while ((Get-Date) -lt $until) {
        $hit = Get-Screen | Where-Object { $_.Shown -and ($_.Text -match $rx -or $_.Desc -match $rx) } | Select-Object -Last 1
        if ($hit) { return $hit }
        Start-Sleep 1
    }
    return $null
}
# The newest button of exactly that name.
function Tap-Button([string]$name, [int]$secs = 12) {
    $hit = Wait-Screen ("^" + [regex]::Escape($name) + "$") $secs
    if (-not $hit) { return $false }
    Start-Sleep 1   # what is still sliding or scrolling has come to rest
    $hit = Wait-Screen ("^" + [regex]::Escape($name) + "$") $secs
    if (-not $hit) { return $false }
    Invoke-Phone tap $hit.X $hit.Y | Out-Null
    return $true
}

# -- the rooms --
function Open-Door([string]$room, [string[]]$more = @()) { Invoke-Phone start "$pkg/com.fadcam.ui.RoomDoorActivity" -e room $room @more | Out-Null }
function Send-Words([string]$words, [string]$room, [string[]]$more = @()) {
    Clear-Heard
    Open-Door "joybot-chat" (@("--es", "chat_room", $room, "--es", "ask", $words) + $more)
}
function Close-App { Invoke-Phone shell-write am force-stop $pkg | Out-Null; Start-Sleep 2 }
function Get-Page { return (Invoke-Phone adb shell run-as $pkg cat "files/faditor/projects/$id/project.json") }
# How many texts lie on the film: what "add a title" changes.
function Get-Titles { try { return @((Get-Page | ConvertFrom-Json).timeline.textOverlays).Count } catch { return -1 } }

$id = ""
$ai = $null
$began = $false
try {
    # -- setup: these builds, and nobody else's work in front --
    foreach ($f in @($apk, $tapk)) { if (-not (Test-Path $f)) { Add-Result "FAIL setup: APK missing: $f"; exit 0 } }
    & $ph holds | Out-Null
    if ($LASTEXITCODE -ne 0) { Add-Result "FAIL setup: the queue does not hold the phone"; exit 0 }
    $focus = Invoke-Phone adb shell "dumpsys window | grep mCurrentFocus"
    if ($focus -match "com\.google|gms|permissioncontroller|systemui|joybrush") { Add-Result "FAIL setup: something else is in front ($($focus.Trim())); nothing touched"; exit 0 }
    $began = $true
    Invoke-Phone key KEYCODE_HOME | Out-Null
    Start-Sleep 2
    Invoke-Phone install $apk | Set-Content (Join-Path $Out "install-app.txt")
    Invoke-Phone adb install -r -t $tapk | Set-Content (Join-Path $Out "install-test.txt")
    foreach ($p in @(@($pkg, $apk), @("$pkg.test", $tapk))) {
        $path = ((Invoke-Phone adb shell pm path $p[0]) -split "`r?`n" | Where-Object { $_ -match 'base\.apk' } | Select-Object -First 1) -replace '^package:', ''
        $have = ((Invoke-Phone adb shell sha256sum ($path.Trim())).Trim() -split '\s+')[0]
        if ($have -ne (Get-FileHash -LiteralPath $p[1] -Algorithm SHA256).Hash.ToLower()) { Add-Result "FAIL GUARD: $($p[0]) on the phone is not the queued build; nothing run"; exit 0 }
    }
    Add-Result "PASS guard: the installed app and tests are $build"
    Invoke-Phone shell-write media volume --stream 3 --set 0 | Out-Null
    $vol = Invoke-Phone adb shell "dumpsys audio | grep -A4 STREAM_MUSIC:"
    if ($vol -notmatch 'streamVolume:0') { Add-Result "FAIL setup: the phone is not silent; nothing run"; exit 0 }
    Invoke-Phone adb logcat -b crash -c | Out-Null

    Invoke-Phone key KEYCODE_HOME | Out-Null; Start-Sleep 2
    if (-not (Free-Touch)) { Add-Result "FAIL setup: the phone's status bar takes every tap; nothing run"; exit 0 }

    # A crash report still waiting from another check stands in front of everything: kept with the results, then put away.
    $old = Invoke-Phone adb shell run-as $pkg cat files/crash/pending.txt
    if ($old -match 'crash report') {
        Set-Content (Join-Path $Out "crash-before-this-walk.txt") $old
        Open-Door "joybot-chat" @("--es", "chat_room", "LOBBY", "--es", "ai_standin", "none")
        $gone = $false
        for ($r = 0; $r -lt 4 -and -not $gone; $r++) {
            Start-Sleep 4   # it slides in: a tap on the way misses
            Tap-Button "Not now" | Out-Null
            Start-Sleep 2
            $gone = (Invoke-Phone adb shell run-as $pkg ls files/crash) -notmatch 'pending'
        }
        Add-Result "INFO an older crash report was waiting (crash-before-this-walk.txt); put away: $gone"
        Close-App
    }

    Clear-Heard
    Open-Door "studio" @("--es", "seed_test", $project)
    Start-Sleep 12
    $id = [regex]::Match((Invoke-Phone adb logcat -d -s StudioTestSeed:I), 'seeded project=([0-9a-f-]+)').Groups[1].Value
    if (-not $id) { Add-Result "FAIL setup: no TEST project"; exit 0 }
    Close-App
    $here = @("--es", "chat_project", $id, "--es", "ai_standin", "none")

    # -- 1. every button, everywhere, by real touches --
    $cases = "com.fadcam.ui.faditor.motion.emu.CrashCardTest"
    if ((Invoke-Phone adb shell "dumpsys package $pkg | grep 'RECORD_AUDIO: granted'") -notmatch 'granted=true') {
        Add-Result "INFO the app may not use the microphone here: that one test is left out, so nothing is granted"
        $cases = (@("everyButtonAnswersInTheLobby", "everyButtonAnswersOverTheStudio", "everyButtonAnswersOverAFullScreenRoom", "backAndATapBesideItMeanNotNow", "oneCrashIsAskedAboutOnce", "aTurnedPhoneKeepsTheQuestion", "itGoesToTheScreenInFront", "notWhileAnExportRuns") | ForEach-Object { "$cases#$_" }) -join ","
    }
    Invoke-Phone adb logcat -c | Out-Null
    $o = Invoke-Phone adb shell "am instrument -w -r -e class $cases $runner"
    $o | Set-Content (Join-Path $Out "instrument-CrashCardTest.txt")
    $log = Invoke-Phone adb logcat -d -s MotionEmu:I TestRunner:I
    $log | Set-Content (Join-Path $Out "logcat-CrashCardTest.txt")
    $bad = (($log -split "`r?`n") | Where-Object { $_ -match 'MotionEmu.*FAIL' } | ForEach-Object { $_ -replace '^.*FAIL\s+', '' }) -join " / "
    Add-Check ($o -match 'OK \(\d+ tests?\)') "every button, Back, beside, once, turned, in front, recording, export" "$bad (instrument-CrashCardTest.txt)"
    $adb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
    $ser = (& $ph serial | Select-Object -Last 1).Trim()
    $tar = Join-Path $Out "crash-card.tar"
    cmd /c "`"$adb`" -s $ser exec-out run-as $pkg tar cf - files/motion-emu/crash-card > `"$tar`""
    cmd /c "tar -xf `"$tar`" -C `"$Out`"" 2>$null

    # -- 2. true cold starts --
    $main = ((Invoke-Phone adb shell cmd package resolve-activity --brief -c android.intent.category.LAUNCHER $pkg) -split "`r?`n" | Where-Object { $_ -match '/' } | Select-Object -Last 1).Trim()
    function Start-Cold([bool]$crashed) {
        Close-App
        if ($crashed) {
            Invoke-Phone shell-write "run-as $pkg mkdir -p files/crash" | Out-Null
            Invoke-Phone shell-write "echo 'Joy Creator crash report (TEST, made up by the crash card walk)' | run-as $pkg tee files/crash/pending.txt" | Out-Null
        }
        Invoke-Phone start $main | Out-Null
    }
    function Test-Asking { return ($null -ne (Get-Screen | Where-Object { $_.Shown -and $_.Text -eq "Send this crash report?" })) }
    function Test-Waiting { return ((Invoke-Phone adb shell run-as $pkg ls files/crash) -match 'pending') }
    foreach ($way in @("Not now", "Back", "See what's in it")) {
        if (-not (Free-Touch)) { Add-Result "FAIL cold start: the status bar takes every tap"; break }
        Start-Cold $true
        $there = $null -ne (Wait-Screen '^Send this crash report\?$' 40)
        Add-Check $there "cold start, ${way}: it asks" "no card"
        if (-not $there) { Save-Shot "cold-nothing"; continue }
        Start-Sleep 2
        Save-Shot ("cold-" + ($way -replace '\W+', '-'))
        if ($way -eq "Back") { Invoke-Phone key KEYCODE_BACK | Out-Null }
        else { Tap-Button $way | Out-Null }
        if ($way -like "See*") { Start-Sleep 2; Save-Shot "cold-report"; Tap-Button "Not now" | Out-Null }
        Start-Sleep 2
        $still = (Test-Asking) -or ($null -ne (Get-Screen | Where-Object { $_.Shown -and $_.Text -eq "Not now" }))
        Add-Check (-not $still -and -not (Test-Waiting)) "cold start, ${way}: closed and over" "card still there: $still, report waiting: $(Test-Waiting)"
        Start-Cold $false
        Start-Sleep 9
        Add-Check (-not (Test-Asking)) "cold start, ${way}: the next start asks nothing" "asked again"
    }
    $crash = Invoke-Phone adb logcat -d -b crash
    $crash | Set-Content (Join-Path $Out "crash.txt")
    Add-Check ($crash -notmatch 'FATAL EXCEPTION|Fatal signal') "no crash" "crash.txt"
    Add-Result "LOOK cold-*.png and files\motion-emu\crash-card"
} finally {
    if ($began) {
    Close-App
    Invoke-Phone shell-write media volume --stream 3 --set 0 | Out-Null
    Invoke-Phone key KEYCODE_HOME | Out-Null
    }
}
exit 0
