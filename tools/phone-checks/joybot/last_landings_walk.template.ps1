param([string]$Out)
# DEVICE: note9
# Joybot's last landings on the real phone, silently (12-23): hurried questions, Editor settings and JoyBrush's finger modes
# by asking, the app closed in the middle of a job, a web card of the person's own, and the long day in short form.
# The person's AI key is neither read nor sent: the door's ai_standin gives Joybot no AI, or a pretend one on this PC.
# Screens are read with the app's own debug dump (he never stands still). TEST projects only. Queue it with its two APKs:
# tools\phone-queue-add.ps1 -Script <a copy with @TREE@, @DIR@ (where the APKs are) and @SHA@ filled in> -Name NN-joybot-landings-note9 -Device note9 -Apk <app>, <test>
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

    # -- 1. hurried questions: answered, with nothing done --
    $before = Get-Page
    $n = 0
    foreach ($q in @("hwo do i cut the silences", "wheres the silence button", "waht are captions", "cut the silences how")) {
        $n++
        Send-Words $q "STUDIO" $here
        $got = Wait-Heard 'topic [a-z_0-9]+ \|' 25
        Start-Sleep 3
        Save-Shot "1-hurried-$n"
        Add-Check ($got -and (Get-Heard) -notmatch 'topic none') "hurried: '$q' is answered from the book" (Get-Last)
    }
    Add-Check ((Get-Page) -eq $before) "hurried: the film is as it was" "project.json changed"

    # -- 2. Editor settings by asking, and one Undo --
    Send-Words "make the drawers more see through" "STUDIO" $here
    $card = Wait-Screen 'Drawers are now \d+% see-through' 25
    Save-Shot "2-settings"
    Add-Check ($null -ne $card) "settings: done at once, and he says to what" "no card"
    if ($card) {
        Add-Result "INFO settings: $($card.Text)"
        Add-Check (Tap-Button "Undo Joybot's drawer change") "settings: Undo is on the card" "no button"
        Add-Check ($null -ne (Wait-Screen '^My drawer change is gone')) "settings: one Undo" "he did not say it is gone"
        # Asked again it lands on the same number, so the Undo had put it back.
        Send-Words "make the drawers more see through" "STUDIO" $here
        Start-Sleep 5
        $again = Wait-Screen 'Drawers are now \d+% see-through' 20
        Add-Check ($again -and $again.Text -eq $card.Text) "settings: the Undo had put it back" "$($again.Text)"
        Tap-Button "Undo Joybot's drawer change" | Out-Null
        if (-not (Wait-Screen '^My drawer change is gone')) {
            # never left changed: "more" is ten more, so what the phone had is ten less than the first card said
            $had = [int]([regex]::Match($card.Text, '(\d+)%').Groups[1].Value) - 10
            Send-Words "make the drawers $had% see through" "STUDIO" $here
            Add-Result "INFO settings: put back by asking: $((Wait-Screen 'Drawers are now \d+% see-through' 25).Text)"
        }
    }

    # -- 3. the app closed in the middle of a job --
    $work = Join-Path $Out "pretend-ai"
    New-Item -ItemType Directory -Force $work | Out-Null
    [IO.File]::WriteAllText((Join-Path $work "turns.json"),
        '[{"calls": [{"name": "add_text_overlay", "args": {"text": "HELLO"}}]}, {"holdFor": "go", "text": "Late."}]')
    $port = 18190
    $ai = Start-Process $python -PassThru -WindowStyle Hidden -ArgumentList @("`"$tree\tools\cloud\emulator\pretend_ai.py`"", $port, "`"$work\turns.json`"", "`"$work`"")
    Start-Sleep 3
    Invoke-Phone adb reverse tcp:$port tcp:$port | Out-Null
    $plain = Get-Titles
    Send-Words "put the word HELLO on my film please my friend" "STUDIO" @("--es", "chat_project", $id, "--es", "ai_standin", "http://127.0.0.1:$port/v1")
    for ($i = 0; $i -lt 60 -and -not (Test-Path (Join-Path $work "go.waiting")); $i++) { Start-Sleep 1 }
    Start-Sleep 3
    Save-Shot "3-halfway"
    Add-Check ((Get-Titles) -eq $plain + 1) "closed mid-job: the change was made ($plain, then $(Get-Titles))" (Get-Last)
    Close-App
    Set-Content (Join-Path $work "go") ""
    Open-Door "joybot-chat" @("--es", "chat_room", "STUDIO", "--es", "chat_project", $id, "--es", "ai_standin", "http://127.0.0.1:$port/v1")
    $carry = Wait-Screen 'Carry on' 25
    Save-Shot "3-reopened"
    Add-Check ($null -ne $carry) "closed mid-job: reopened, he offers to carry on" "no Carry on"
    $undo = Tap-Button ("Undo Joybot's title " + [char]0x201C + "HELLO" + [char]0x201D)
    Start-Sleep 5
    Save-Shot "3-undone"
    Add-Check ($undo -and (Get-Titles) -eq $plain) "closed mid-job: one Undo takes the half job back" "Undo pressed: $undo, titles $(Get-Titles)"
    $keys = @(Get-ChildItem $work -Filter "req_*.json").Count
    Add-Result "INFO closed mid-job: the pretend AI was asked $keys times"

    # -- 4. JoyBrush's finger modes by asking --
    Close-App
    Open-Door "joybrush-new" @("--es", "ai_standin", "none")
    Start-Sleep 14
    $over = @("--ez", "over_studio", "true")
    function Send-Hands([string]$w) {
        if ((Invoke-Phone adb shell "dumpsys activity activities | grep -m1 ResumedActivity") -match 'faditor\.ai') { Invoke-Phone key KEYCODE_BACK | Out-Null; Start-Sleep 3 }
        Send-Words $w "JOYBRUSH" $over
    }
    Send-Hands "switch to present"
    Add-Check (Wait-Heard 'Present is on') "fingers: Present by asking" (Get-Last)
    Start-Sleep 2; Save-Shot "4-present"
    Send-Hands "how do i lock turning"
    Add-Check (Wait-Heard 'topic joybrush_fingers') "fingers: a question is answered" (Get-Last)
    Send-Hands "swithc to kids mode"
    Add-Check (Wait-Heard 'Kids is on') "fingers: Kids, with a slip" (Get-Last)
    Start-Sleep 3; Save-Shot "4-kids"
    Clear-Heard
    Add-Check ((Tap-Button "Undo Joybot's switch to Kids") -and (Wait-Heard 'My switch to Kids is gone')) "fingers: one Undo" (Get-Last)
    Send-Hands "present"
    Add-Check (Wait-Heard 'already on') "fingers: the Undo put Present back, and the question changed nothing" (Get-Last)
    Send-Hands "switch to draw"
    Add-Check (Wait-Heard 'Draw is on') "fingers: back to Draw, as the phone had it" (Get-Last)
    Start-Sleep 2; Save-Shot "4-draw"
    Close-App

    # -- 5 and 6. a web card of the person's own, and the long day in short form --
    foreach ($t in @("StudioWebCardsTest#theirOwnCardNeverAsksAndACopyIsOffered", "JoybotLongDayTest")) {
        $short = ($t -split '#')[0]
        Clear-Heard
        $o = Invoke-Phone adb shell "am instrument -w -r -e class com.fadcam.ui.faditor.motion.emu.$t $runner"
        $o | Set-Content (Join-Path $Out "instrument-$short.txt")
        Invoke-Phone adb logcat -d | Set-Content (Join-Path $Out "logcat-$short.txt")
        $why = ([regex]::Matches($o, 'INSTRUMENTATION_STATUS: stack=([^\r\n]+)') | ForEach-Object { $_.Groups[1].Value }) -join " / "
        Add-Check ($o -match 'OK \(\d+ tests?\)') "$short" "$why (instrument-$short.txt)"
        Invoke-Phone key KEYCODE_HOME | Out-Null
        Start-Sleep 2
    }
    $adb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
    $ser = (& $ph serial | Select-Object -Last 1).Trim()
    $tar = Join-Path $Out "web-cards.tar"
    cmd /c "`"$adb`" -s $ser exec-out run-as $pkg tar cf - files/motion-emu/web-cards > `"$tar`""
    cmd /c "tar -xf `"$tar`" -C `"$Out`"" 2>$null
    $crash = Invoke-Phone adb logcat -d -b crash
    $crash | Set-Content (Join-Path $Out "crash.txt")
    Add-Check ($crash -notmatch 'FATAL EXCEPTION|Fatal signal') "no crash" "crash.txt"
    Add-Result "LOOK the pictures 1-* to 4-*, and files\motion-emu\web-cards"
} finally {
    if ($began) {
    if ($ai -and -not $ai.HasExited) { Stop-Process -Id $ai.Id -Confirm:$false }
    Invoke-Phone adb reverse --remove tcp:18190 | Out-Null
    Close-App
    # What the two tests put in the Joy Creator folder: their own TEST names only, one by one.
    # (JoyBrush's New leaves one empty "Drawing NN" a walk; a drawing is not named TEST, so it is left and said.)
    $left = (Invoke-Phone adb shell ls "/sdcard/Joy Creator") -split "`r?`n" | ForEach-Object { $_.Trim() } |
        Where-Object { $_ -cmatch '^TEST (Zoo|Farm) Trip( \d+)?\.joyproject$|^TEST web card own file( \d+)?\.html$|^TEST_webcard( \d+)?\.mp4$' }
    foreach ($f in $left) { Invoke-Phone shell-write "rm '/sdcard/Joy Creator/$f'" | Out-Null }
    Add-Result "INFO tidied from the folder: $($left -join ', ')"
    foreach ($name in @($project, "TEST web card own")) { Open-Door "studio-cleanup-test" @("--es", "project", $name); Start-Sleep 4 }
    Close-App
    Invoke-Phone shell-write media volume --stream 3 --set 0 | Out-Null
    Invoke-Phone key KEYCODE_HOME | Out-Null
    }
}
exit 0
