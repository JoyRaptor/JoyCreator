param([string]$Out)
# DEVICE: note9
# Joybot's Undo says what it takes back, on the real phone (12-23): JoybotUndoNamesTest (his cards, his history, big text on a
# narrow screen, the Studio's history, linking by name), then by real taps the settings card and JoyBrush's finger modes.
# Fill in @TREE@, @DIR@ and @SHA@, then queue it with its APKs.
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

    # -- 1. the cards, his history, the Studio's history --
    $size = (Invoke-Phone adb shell settings get system font_scale).Trim()
    Invoke-Phone adb logcat -c | Out-Null
    $o = Invoke-Phone adb shell "am instrument -w -r -e class com.fadcam.ui.faditor.motion.emu.JoybotUndoNamesTest $runner"
    $o | Set-Content (Join-Path $Out "instrument-JoybotUndoNamesTest.txt")
    $log = Invoke-Phone adb logcat -d -s MotionEmu:I TestRunner:I
    $log | Set-Content (Join-Path $Out "logcat-JoybotUndoNamesTest.txt")
    $bad = (($log -split "`r?`n") | Where-Object { $_ -match 'MotionEmu.*FAIL' } | ForEach-Object { $_ -replace '^.*FAIL\s+', '' }) -join " / "
    Add-Check ($o -match 'OK \(\d+ tests?\)') "his Undo's words, his history, the Studio's history, linking by name" "$bad (instrument-JoybotUndoNamesTest.txt)"
    Add-Check ((Invoke-Phone adb shell settings get system font_scale).Trim() -eq $size) "the phone's text size is as it was" "was $size"
    $adb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
    $ser = (& $ph serial | Select-Object -Last 1).Trim()
    $tar = Join-Path $Out "joybot-undo.tar"
    cmd /c "`"$adb`" -s $ser exec-out run-as $pkg tar cf - files/motion-emu/joybot-undo > `"$tar`""
    cmd /c "tar -xf `"$tar`" -C `"$Out`"" 2>$null

    # -- 2. a setting --
    if (-not (Free-Touch)) { Add-Result "FAIL the status bar takes every tap"; exit 0 }
    Send-Words "make the drawers more see through" "STUDIO" $here
    $card = Wait-Screen 'Drawers are now \d+% see-through' 25
    Save-Shot "2-setting"
    Add-Check ($null -ne $card) "setting: done" "no card"
    Add-Check ((Tap-Button "Undo Joybot's drawer change") -and ($null -ne (Wait-Screen '^My drawer change is gone\.$'))) "setting: its own named Undo takes it back" "no"
    Save-Shot "2-setting-back"

    # -- 3. JoyBrush's finger modes --
    Close-App
    Open-Door "joybrush-new" @("--es", "ai_standin", "none")
    Start-Sleep 14
    $over = @("--ez", "over_studio", "true")
    function Send-Hands([string]$w) {
        if ((Invoke-Phone adb shell "dumpsys activity activities | grep -m1 ResumedActivity") -match 'faditor\.ai') { Invoke-Phone key KEYCODE_BACK | Out-Null; Start-Sleep 3 }
        Send-Words $w "JOYBRUSH" $over
    }
    Send-Hands "switch to kids"
    Add-Check (Wait-Heard 'Kids is on') "fingers: Kids" (Get-Last)
    Start-Sleep 3; Save-Shot "3-kids"
    Clear-Heard
    Add-Check ((Tap-Button "Undo Joybot's switch to Kids") -and (Wait-Heard 'My switch to Kids is gone')) "fingers: its own named Undo takes it back" (Get-Last)
    Save-Shot "3-kids-back"
    Send-Hands "switch to draw"
    Start-Sleep 3
    Close-App
    $crash = Invoke-Phone adb logcat -d -b crash
    $crash | Set-Content (Join-Path $Out "crash.txt")
    Add-Check ($crash -notmatch 'FATAL EXCEPTION|Fatal signal') "no crash" "crash.txt"
    Add-Result "LOOK 2-*, 3-* and files\motion-emu\joybot-undo"
} finally {
    if ($began) {
    Close-App
    Invoke-Phone shell-write media volume --stream 3 --set 0 | Out-Null
    Invoke-Phone key KEYCODE_HOME | Out-Null
    }
}
exit 0
