param([string]$Out)
# DEVICE: note9
# DLG-f: Joybot stands beside a toast's words, not over the first one. One picture of each toast kind on the real phone, from the
# debug dialog bench. Fill in @TREE@, @DIR@ and @SHA@, then queue it with its APKs.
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

    # -- each kind of toast: Joybot beside the words, never over them (DLG-f) --
    foreach ($k in @("done", "error", "warn", "select", "action")) {
        Close-App
        Invoke-Phone shell-write "am start -n $pkg/com.fadcam.ui.dialogkit.DialogBenchActivity --es kind toast_$k --es side 0" | Out-Null
        Start-Sleep -Milliseconds 4500
        Save-Shot "toast_$k"
        Add-Check (Test-Path (Join-Path $Out "toast_$k.png")) "toast $k pictured" "no picture"
    }
    $crash = Invoke-Phone adb logcat -d -b crash
    $crash | Set-Content (Join-Path $Out "crash.txt")
    Add-Check ($crash -notmatch 'FATAL EXCEPTION|Fatal signal') "no crash" "crash.txt"
    Add-Result "LOOK toast_*.png: he stands clear of the first word"
} finally {
    if ($began) {
    Close-App
    Invoke-Phone shell-write media volume --stream 3 --set 0 | Out-Null
    Invoke-Phone key KEYCODE_HOME | Out-Null
    }
}
exit 0
