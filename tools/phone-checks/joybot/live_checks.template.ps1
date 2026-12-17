param([string]$Out)
# DEVICE: note9 (the S Pen, the real GPU, the phone layout; the tablet and Fold are offline)
# Joybot closeout 12-17: live-model checks on a phone. Uses ONLY the AI already connected inside the app on this phone
# (no key is read, typed or written anywhere); with none connected it says SKIP and stops. Each request is sent in a fresh
# chat on the TEST project through the debug door (--es chat_project, --es ask) and read from the log: JoybotTool (each tool
# line), JoybotDone (ok / step / held / reply), JoybotSay; a picture of each answer. Then the saved project is read.
#  BOT3-b / BOT1-a  marker added, then "undo that" takes it away again; a question about the project answered from it.
#  W1-P072          a change answered with a before/after card (picture by eye).
#  BOT3-a           every request's model, time and outcome in live-times.txt (the free-model benchmark, phone half).
$ph = "__PH__"; $apk = "__APK__"; $sha = "__SHA__"; $assets = "__ASSETS__"
. "__LIB__"
if (-not (Install-Build)) { exit 0 }

Invoke-Phone adb shell am force-stop $pkg | Out-Null; Start-Sleep 2
Invoke-Phone adb logcat -c | Out-Null
Door "joybot-chat" @("--es", "chat_room", "STUDIO"); Start-Sleep 6
$hello = Invoke-Phone adb logcat -d -s JoybotSay:I
Save-Text "hello.txt" $hello
Shot "00_hello"
if ($hello -notmatch 'Connected to ([^.]+)') { Add-Result "SKIP no AI is connected in the app on this phone (BOT1-b): nothing asked"; Invoke-Phone key KEYCODE_HOME | Out-Null; exit 0 }
Add-Result "INFO the app says: Connected to $($matches[1])"

$tpid = "TEST-joybot-live"
$pj = Get-Content (Join-Path $assets "project.json") -Raw | ConvertFrom-Json
$pj.id = $tpid; $pj.name = "TEST Joybot live"
$local = Join-Path $Out "TEST_project_seed.json"
[IO.File]::WriteAllText($local, ($pj | ConvertTo-Json -Depth 20), (New-Object System.Text.UTF8Encoding($false)))
Invoke-Phone adb push $local /data/local/tmp/TEST_jblive_project.json | Out-Null
Invoke-Phone adb push (Join-Path $assets "sheet.png") /data/local/tmp/TEST_jblive_sheet.png | Out-Null
$d = "files/faditor/projects/$tpid"
Invoke-Phone shell-write "run-as $pkg mkdir -p $d && run-as $pkg cp /data/local/tmp/TEST_jblive_project.json $d/project.json && run-as $pkg cp /data/local/tmp/TEST_jblive_sheet.png $d/sheet.png" | Out-Null
if ((Invoke-Phone adb shell "run-as $pkg ls $d") -notmatch 'project\.json') { Add-Result "FAIL seed"; exit 0 }
function Project { try { return ((Invoke-Phone adb shell "run-as $pkg cat $d/project.json") | ConvertFrom-Json) } catch { return $null } }
# The chat opens over the Studio showing the TEST project, as its own Joybot button does (add_marker needs it on screen).
function Open-Studio {
    $top = Invoke-Phone adb shell "dumpsys activity activities | grep -m 1 -E 'mResumedActivity|topResumedActivity'"
    if ($top -match 'FaditorEditorActivity') { return }
    Door "studio" @("-e", "project_id", $tpid); Start-Sleep 8
}
$times = Join-Path $Out "live-times.txt"
$script:q = 0
function Ask-Live([string]$text, [int]$secs = 150) {
    $script:q++
    Invoke-Phone adb logcat -c | Out-Null
    $t = Get-Date
    Open-Studio
    Door "joybot-chat" @("--es", "chat_room", "STUDIO", "--es", "chat_project", $tpid, "--es", "ask", $text, "--ez", "over_studio", "true")
    $done = ""
    Start-Sleep 10
    if (-not ((Invoke-Phone adb logcat -d -s JoybotSay:I) -match 'JoybotSay')) {   # the chat did not come up over a Studio still opening: once more
        Door "joybot-chat" @("--es", "chat_room", "STUDIO", "--es", "chat_project", $tpid, "--es", "ask", $text, "--ez", "over_studio", "true")
    }
    while (((Get-Date) - $t).TotalSeconds -lt $secs -and -not $done) {
        Start-Sleep 3
        $done = "$(Invoke-Phone adb logcat -d -s JoybotDone:I | Select-String -SimpleMatch '| reply ' | Select-Object -Last 1)"
    }
    $secsTaken = [int]((Get-Date) - $t).TotalSeconds
    $log = Invoke-Phone adb logcat -d -s JoybotTool:I JoybotDone:I JoybotSay:I JoybotAgent:I
    $n = "{0:d2}" -f $script:q
    Save-Text "q${n}_log.txt" ("asked: $text`r`n`r`n$log")
    Start-Sleep 2; Shot "q${n}_answer"
    Invoke-Phone key KEYCODE_BACK | Out-Null; Start-Sleep 3   # back to the Studio, which saves the project
    Add-Content $times ("q{0} {1}s | {2} | {3}" -f $n, $secsTaken, $text, $(if ($done) { $done.Trim() } else { "(no JoybotDone in $secs s)" })) -Encoding utf8
    return [pscustomobject]@{ Done = $done; Log = $log; Secs = $secsTaken; N = $n }
}

# 1. a marker, then undo by words
$r = Ask-Live "Add a marker at 2 seconds called Start"
$p = Project
$marks = if ($p -and $p.timeline.markers) { @($p.timeline.markers) } elseif ($p -and $p.markers) { @($p.markers) } else { @() }
$hasStart = [bool](($p | ConvertTo-Json -Depth 30) -match '"Start"')
if ($r.Done -match 'ok true' -and $r.Log -match 'add_marker' -and $hasStart) { Add-Result "PASS BOT3-b/BOT1-a a live model added the marker 'Start' with add_marker in $($r.Secs) s (q$($r.N)_log.txt)" }
else { Add-Result "FAIL BOT3-b marker: done '$($r.Done)', add_marker in log: $($r.Log -match 'add_marker'), saved: $hasStart (q$($r.N)_log.txt)" }
$r2 = Ask-Live "Undo that"
$p2 = Project
$still = [bool](($p2 | ConvertTo-Json -Depth 30) -match '"Start"')
if ($hasStart -and -not $still) { Add-Result "PASS BOT1-a 'Undo that' took the marker away again (q$($r2.N)_log.txt)" } else { Add-Result "FAIL BOT1-a undo by words: marker still saved: $still (q$($r2.N)_log.txt)" }
# 2. a question answered from the project
$r3 = Ask-Live "What is in this project? Answer in one sentence."
if ($r3.Done -match 'ok true' -and $r3.Done -match '(?i)star|sprite|picture|image|sheet') { Add-Result "PASS BOT3-b a question about the project was answered from it (q$($r3.N)_answer.png)" } else { Add-Result "LOOK BOT3-b project question: '$($r3.Done)' (q$($r3.N)_answer.png)" }
# 3. a change with before/after pictures on its card
$r4 = Ask-Live "Trim the picture clip so it is 4 seconds long"   # before/after pictures show for a change to the clips' run (BeforeAfter.plan), not a fade
if ($r4.Done -match 'step True|step true') { Add-Result "LOOK W1-P072 q$($r4.N)_answer.png: the result card's small before and after pictures" } else { Add-Result "FAIL W1-P072 the trim request made no step ('$($r4.Done)', q$($r4.N)_log.txt)" }
# 5. CJ-8 / BOT3-c (Studio half): the project changes under him mid-request -> his edit is held, he re-reads
$moved = Get-Content $local -Raw | ConvertFrom-Json
$moved.timeline.clips[0].outPointMs = 3000   # not the 4 s trim above
$movedFile = Join-Path $Out "TEST_project_moved.json"
[IO.File]::WriteAllText($movedFile, ($moved | ConvertTo-Json -Depth 20), (New-Object System.Text.UTF8Encoding($false)))
Invoke-Phone adb push $movedFile /data/local/tmp/TEST_jblive_moved.json | Out-Null
$script:q++; $n = "{0:d2}" -f $script:q
Invoke-Phone adb logcat -c | Out-Null
$t = Get-Date; $swapped = $false
Open-Studio
Door "joybot-chat" @("--es", "chat_room", "STUDIO", "--es", "chat_project", $tpid, "--es", "ask", "First read the project with get_project_state, then add a marker at 3 seconds called Late", "--ez", "over_studio", "true")
while (((Get-Date) - $t).TotalSeconds -lt 150) {
    Start-Sleep -Milliseconds 700
    $lg = Invoke-Phone adb logcat -d -s JoybotTool:I JoybotDone:I
    if (-not $swapped -and $lg -match 'JoybotTool') {
        Invoke-Phone shell-write "run-as $pkg cp /data/local/tmp/TEST_jblive_moved.json $d/project.json" | Out-Null
        $swapped = $true; Add-Result "INFO CJ-8 the TEST project was retimed on disk after his first tool line ($([int]((Get-Date) - $t).TotalSeconds) s)"
    }
    if ($lg -match '\| reply ') { break }
}
$log = Invoke-Phone adb logcat -d -s JoybotTool:I JoybotDone:I JoybotSay:I JoybotAgent:I
Save-Text "q${n}_log.txt" ("asked: read then add marker Late; project retimed after the first tool line`r`n`r`n$log")
Start-Sleep 2; Shot "q${n}_answer"
if ($log -match 'project changed while I was working') { Add-Result "PASS CJ-8 his edit was held: 'The project changed while I was working' (q${n}_log.txt)" }
elseif (-not $swapped) { Add-Result "FAIL CJ-8 no tool line came, the project was never changed under him (q${n}_log.txt)" }
else { Add-Result "LOOK CJ-8 no held line: the swap may have landed before his read or after his edit (q${n}_log.txt)" }
# BOT3-d: what each request weighed (JoybotAgent "request size" lines, budget per model)
$sizes = @(Get-ChildItem $Out -Filter "q*_log.txt" | ForEach-Object { Get-Content $_.FullName } | Where-Object { $_ -match "request size:" })
Save-Text "request-sizes.txt" ($sizes -join "`r`n")
if ($sizes.Count -gt 0) { Add-Result "PASS BOT3-d $($sizes.Count) request-size lines read (request-sizes.txt); largest: $(($sizes | ForEach-Object { if ($_ -match 'total (\d+)') { [int]$matches[1] } } | Measure-Object -Maximum).Maximum) chars" } else { Add-Result "FAIL BOT3-d no request-size line in the log" }
Invoke-Phone key KEYCODE_HOME | Out-Null; Start-Sleep 2
Door "studio-cleanup-test" @("-e", "project", "TEST Joybot live"); Start-Sleep 3
Crash-Check
exit 0
