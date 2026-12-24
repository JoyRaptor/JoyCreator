# Tests of disk-care.ps1 on made-up folders and a throwaway git project; nothing real is looked at or touched.
#   powershell -NoProfile -ExecutionPolicy Bypass -File tools\disk-care.test.ps1
$ErrorActionPreference = 'Continue'
$tool = Join-Path $PSScriptRoot 'disk-care.ps1'
$base = Join-Path ([IO.Path]::GetTempPath()) ('TEST-disk-care-' + [guid]::NewGuid().ToString('N').Substring(0, 8))
$base = (New-Item -ItemType Directory -Path $base).FullName
$pass = 0; $fail = 0
function Check([string]$what, [bool]$ok, [string]$more = '') { if ($ok) { $script:pass++; Write-Output "PASS  $what" } else { $script:fail++; Write-Output "FAIL  $what   $more" } }
function Put([string]$path, [double]$hoursOld = 48, [int]$bytes = 2000, [string]$text = '') {
    New-Item -ItemType Directory -Force (Split-Path $path) | Out-Null
    if ($text) { [IO.File]::WriteAllText($path, $text) } else { $fs = [IO.File]::Create($path); $fs.SetLength($bytes); $fs.Dispose() }
    Age $path $hoursOld
    $path
}
function Age([string]$path, [double]$hoursOld) { $t = (Get-Date).AddHours(-$hoursOld); $i = Get-Item -LiteralPath $path -Force; $i.CreationTime = $t; $i.LastWriteTime = $t }
function Git { & git.exe @args 2>$null | Out-Null }

# ---- a project with a server ----
$repo = Join-Path $base 'project'; $srv = Join-Path $base 'server.git'; $temp = Join-Path $base 'Temp'; $queue = Join-Path $temp 'phone-queue'
$scratch = Join-Path $base 'claude'; $pad = Join-Path $scratch 's\111\scratchpad'
$appdir = Join-Path $base 'app\claude-code-sessions'; $talks = Join-Path $base 'talks'
New-Item -ItemType Directory -Force $appdir, "$talks\p" | Out-Null
foreach ($d in 'pending', 'pending-any', 'held', 'running', 'staging', 'results', 'apk') { New-Item -ItemType Directory -Force (Join-Path $queue $d) | Out-Null }
New-Item -ItemType Directory -Force $pad | Out-Null
[IO.File]::WriteAllText("$queue\disk-care-keep.txt", "# names to keep`r`nfilms-judged   # why`r`n")
Git init -q --bare $srv; Git init -q $repo
Git -C $repo config user.email t@example.com; Git -C $repo config user.name test; Git -C $repo config core.autocrlf false; Git -C $repo remote add origin $srv
Put (Join-Path $repo '.gitignore') 48 0 "build/`nsecret.txt`n.claude/worktrees/`n.claude/settings.local.json`n" | Out-Null
Put (Join-Path $repo 'a.txt') 48 0 'one' | Out-Null
Put (Join-Path $repo '.claude\settings.local.json') 48 0 '{"same":1}' | Out-Null
Git -C $repo add .; Git -C $repo update-index --add --cacheinfo '160000,adfa73b0904f0a1c5b7639c4e3f925381c2d6988,old/Other.wiki'; Git -C $repo commit -qm one; Git -C $repo push -q origin HEAD:joy-creator
$sha = (& git.exe -C $repo rev-parse HEAD).Trim(); $s9 = $sha.Substring(0, 9)
if ($s9 -notmatch '[a-f]' -or $s9 -notmatch '\d') { $s9 = $sha.Substring(0, 20) }

function Run([switch]$Apply, [switch]$Cloud, [double]$Free = 500, [string]$Q = $queue) {
    $a = @{ Temp = $temp; Scratch = $scratch; Repo = $repo; Queue = $Q; FreeGB = $Free; App = $appdir; Talks = $talks }
    if ($Apply) { $a.Apply = $true }; if ($Cloud) { $a.CloudLive = $true }
    @(& $tool @a | ForEach-Object { "$_" })
}
function Line($out, [string]$path) { @($out | Where-Object { $_ -like "*GB  $path  <- *" }) -join ' // ' }
function Goes($out, [string]$path) { (Line $out $path) -like 'WOULD REMOVE*' }
function Stays($out, [string]$path, [string]$why) { $l = Line $out $path; $l -like 'KEEP*' -and $l -like "*$why*" }

try {
    # ---- builds ----
    $b = @{}
    $b.old = Put "$temp\one-$s9.apk"; $b.side = Put "$temp\one-$s9.apk.idsig"
    $b.young = Put "$temp\young-$s9.apk" 20
    $b.fetched = Put "$temp\fetched-$s9.apk" 20; (Get-Item $b.fetched).LastWriteTime = (Get-Date).AddDays(-30)   # old date, fetched today
    $b.nocommit = Put "$temp\mystery.apk"
    $b.unknown = Put "$temp\other-abc1234de.apk"                     # looks like a commit, is none of ours
    $b.date = Put "$temp\look-20261211.apk"
    $b.named = Put "$temp\x\named-build-$s9.apk"
    $b.path = Put "$temp\bypath-$s9\app.apk"
    $b.held = Put "$queue\held\held-$s9.apk"
    $b.door = Put "$temp\phone-queue-apk\door-e24ec6719\$s9\app.apk"
    $b.owner = Put "$temp\owner-things\$s9\app.apk"
    $b.genesis = Put "$pad\genesis\$s9\app.apk"
    $b.pad = Put "$pad\apk-$s9\app.apk"
    $b.notpad = Put "$scratch\s\111\elsewhere\apk-$s9\app.apk"
    $b.take = Put "$pad\takes\verse-$s9.wav"
    $b.text = Put "$temp\notes-$s9.txt"
    $b.checkout = Put "$temp\jc-work\build\app-$s9.apk"; Put "$temp\jc-work\.git" 48 0 'gitdir: x' | Out-Null
    $b.zip = Put "$pad\emulator-$s9.zip"; $b.otherzip = Put "$pad\photos-$s9.zip"
    $folder = "$temp\jc-cloud-cache\joycreator-defaultDebug-$s9"
    Put "$folder\app-default-arm64-v8a-debug.apk" | Out-Null; Put "$folder\COMMIT.txt" 48 0 $sha | Out-Null; Put "$folder\.complete" | Out-Null
    $fsound = "$pad\joycreator-snd-$s9"; Put "$fsound\a.apk" | Out-Null; Put "$fsound\take.wav" | Out-Null
    $fodd = "$pad\joycreator-odd-$s9"; Put "$fodd\a.apk" | Out-Null; Put "$fodd\drawing.png" | Out-Null
    $flie = "$pad\joycreator-lie-$s9"; Put "$flie\a.apk" | Out-Null; Put "$flie\COMMIT.txt" 48 0 ('b' * 40) | Out-Null
    Put "$queue\pending\1-a.ps1" 1 0 "install 'named-build-$s9.apk'" | Out-Null          # names it by file, and by commit
    # the commit rule would hide every other one, so the queue names builds by words from here on
    $o = Run
    Check 'a commit named by a waiting entry keeps every build of it' (Stays $o $b.old 'a queue entry names it')
    Check 'a build among held entries stays' (Stays $o $b.held 'waiting, held or running')
    [IO.File]::Delete($b.held)   # its name holds the commit all the others share
    Put "$queue\pending\1-a.ps1" 1 0 "install `"x\named-build-`$c.apk`"; # bypath-folder" | Out-Null
    $o = Run
    Check 'an old build with its commit in git goes' (Goes $o $b.old) (Line $o $b.old)
    Check 'its small companion file goes with it' (@($o | Where-Object { $_ -like "*file  $($b.side)" }).Count -eq 1)
    Check 'under 24 hours stays' (Stays $o $b.young 'under 24 hours')
    Check 'fetched today with an old date stays' (Stays $o $b.fetched 'under 24 hours')
    Check 'no commit in its name stays' (Stays $o $b.nocommit 'no commit')
    Check 'a commit git does not know stays' (Stays $o $b.unknown 'no commit')
    Check 'a date is not taken for a commit' (Stays $o $b.date 'no commit')
    Check 'the Note 20 build stays' (Stays $o $b.door 'its name says')
    Check 'an owner folder stays' (Stays $o $b.owner 'its name says')
    Check 'a Genesis folder stays' (Stays $o $b.genesis 'its name says')
    Check 'a build in a session scratchpad goes' (Goes $o $b.pad) (Line $o $b.pad)
    Check 'outside the scratchpad is not looked at' ((Line $o $b.notpad) -eq '')
    Check 'a sound recording is never listed' (-not @($o | Where-Object { $_ -like 'WOULD*' -and $_ -like '*.wav*' }).Count)
    Check 'a text file is never listed' (-not @($o | Where-Object { $_ -like "*$($b.text)*" }).Count)
    Check 'a git checkout in Temp is skipped whole' ((Line $o $b.checkout) -eq '' -and (Stays $o "$temp\jc-work" 'a git checkout'))
    Check 'a fetched emulator zip goes' (Goes $o $b.zip) (Line $o $b.zip)
    Check 'any other zip is never listed' ((Line $o $b.otherzip) -eq '')
    Check 'a fetched build folder goes whole' (Goes $o $folder) (Line $o $folder)
    Check 'a folder with a sound file in it stays' (Stays $o $fsound 'sound file')
    Check 'a folder with a drawing in it stays' (Stays $o $fodd 'no build')
    Check 'a folder whose note names an unknown commit stays' (Stays $o $flie 'no commit')
    foreach ($where in 'pending', 'pending-any', 'held', 'running', 'staging') {
        Put "$queue\$where\2-n.ps1" 1 0 "cp $($b.path.Replace('\', '/')) x" | Out-Null
        Check "an entry in $where naming its path keeps it" (Stays (Run) $b.path 'a queue entry names it')
        [IO.File]::Delete("$queue\$where\2-n.ps1")
    }
    Check 'once no entry names it, it goes' (Goes (Run) $b.path)
    $h = [IO.File]::Open((Put "$queue\pending\3-busy.ps1" 1 0 'x'), 'Open', 'ReadWrite', 'None')
    $o = Run; $h.Dispose(); [IO.File]::Delete("$queue\pending\3-busy.ps1")
    Check 'an entry that cannot be read: no build goes' ((Stays $o $b.old 'could not be read') -and -not @($o | Where-Object { $_ -like 'WOULD REMOVE  BUILD*' }).Count)
    Check 'no queue folder: no build goes' (-not @((Run -Q "$temp\nowhere") | Where-Object { $_ -like 'WOULD REMOVE  BUILD*' }).Count)

    # ---- helpers' project copies ----
    $wt = Join-Path $repo '.claude\worktrees'
    function Copy-Project([string]$name, [double]$days = 5) {
        $p = Join-Path $wt $name
        Git -C $repo worktree add -q -b "wt-$name" $p HEAD
        Quiet $p $days
        $p
    }
    function Quiet([string]$p, [double]$days) {
        Get-ChildItem -LiteralPath $p -Recurse -File -Force | ForEach-Object { Age $_.FullName ($days * 24) }
        $l = Join-Path $repo ".git\worktrees\$(Split-Path $p -Leaf)\logs\HEAD"
        if (Test-Path $l) {   # what git wrote there happened that long ago, and then git tidied up: a line that says nothing, a file dated now
            $t = [DateTimeOffset]::Now.AddDays(-$days).ToUnixTimeSeconds()
            $x = @([IO.File]::ReadAllLines($l) | ForEach-Object { $_ -replace '> \d+ ', "> $t " }); $h = $x[-1].Split(' ')[1]
            [IO.File]::WriteAllText($l, (($x + "$h $h test <t@example.com> $([DateTimeOffset]::Now.ToUnixTimeSeconds()) -0500") -join "`n") + "`n")
        }
    }
    $w = @{}
    $w.ok = Copy-Project 'agent-ok'; Put "$($w.ok)\build\out.bin" 200 | Out-Null
    $w.recent = Copy-Project 'agent-recent' 2
    $w.loose = Copy-Project 'agent-loose'; Put "$($w.loose)\new.txt" 200 0 'mine' | Out-Null
    $w.edited = Copy-Project 'agent-edited'; Put "$($w.edited)\a.txt" 200 0 'changed' | Out-Null
    $w.ignored = Copy-Project 'agent-ignored'; Put "$($w.ignored)\secret.txt" 200 0 'keep me' | Out-Null
    $w.sound = Copy-Project 'agent-sound'; Put "$($w.sound)\build\take.wav" 200 | Out-Null
    $w.ahead = Copy-Project 'agent-ahead'; Put "$($w.ahead)\b.txt" 200 0 'b' | Out-Null; Git -C $w.ahead add .; Git -C $w.ahead commit -qm ahead; Quiet $w.ahead 5
    $w.gone = Copy-Project 'agent-gone'; Put "$($w.gone)\c.txt" 200 0 'c' | Out-Null; Git -C $w.gone add .; Git -C $w.gone commit -qm gone
    Git -C $w.gone push -q origin HEAD:short; Git -C $repo fetch -q origin; Git -C $srv update-ref -d refs/heads/short; Quiet $w.gone 5
    $w.pushed = Copy-Project 'agent-pushed'; Put "$($w.pushed)\d.txt" 200 0 'd' | Out-Null; Git -C $w.pushed add .; Git -C $w.pushed commit -qm d; Git -C $w.pushed push -q origin HEAD:kept; Quiet $w.pushed 5
    $w.locked = Copy-Project 'agent-locked'; Git -C $repo worktree lock $w.locked
    $w.link = Copy-Project 'agent-link'; New-Item -ItemType Directory -Force "$base\outside", "$($w.link)\build" | Out-Null; Put "$base\outside\precious.txt" 200 | Out-Null
    New-Item -ItemType Junction -Path "$($w.link)\build\j" -Target "$base\outside" | Out-Null
    $w.busy = Copy-Project 'agent-busy'
    $w.same = Copy-Project 'agent-same'; Put "$($w.same)\.claude\settings.local.json" 200 0 '{"same":1}' | Out-Null
    $w.differs = Copy-Project 'agent-differs'; Put "$($w.differs)\.claude\settings.local.json" 200 0 '{"mine":1}' | Out-Null
    $w.nolink = Copy-Project 'agent-nolink'; if (Test-Path "$($w.nolink)\old\Other.wiki") { [IO.Directory]::Delete("$($w.nolink)\old\Other.wiki") }
    $w.moved = Copy-Project 'agent-moved'; Git -C $w.moved checkout -q --detach HEAD
    $w.queued = Copy-Project 'agent-queued'; Put "$queue\held\12-copy.ps1" 1 0 'run tools in agent-queued' | Out-Null
    $w.proof = Copy-Project 'agent-proof'; Put "$($w.proof)\build\cloud\emulator-47374873712\a.png" 200 | Out-Null; Put "$($w.proof)\build\cloud\emulator-47374873713\a.png" 200 | Out-Null
    foreach ($x in '47374873712', '47374873713') { Age "$($w.proof)\build\cloud\emulator-$x" 200 }
    Put "$repo\tasks\proof.md" 200 0 'seen in run 47374873712' | Out-Null
    $w.session = Copy-Project 'happy-session'
    $w.stray = Join-Path $wt 'agent-stray'; Put "$($w.stray)\x.txt" 200 | Out-Null
    $proc = Start-Process powershell -ArgumentList '-NoProfile', '-Command', "Start-Sleep 600 # $($w.busy)" -WindowStyle Hidden -PassThru
    $o = Run
    Check 'a quiet copy with everything on the server goes' (Goes $o $w.ok) (Line $o $w.ok)
    Check 'its own commit pushed: goes' (Goes $o $w.pushed) (Line $o $w.pushed)
    Check 'the project''s own settings copied into it: goes' (Goes $o $w.same) (Line $o $w.same)
    Check 'settings of its own stay' (Stays $o $w.differs 'not build output') (Line $o $w.differs)
    Check 'a missing link to an old project is no work: goes' (Goes $o $w.nolink) (Line $o $w.nolink)
    Check 'moved to a commit just now stays' (Stays $o $w.moved 'under 3 days') (Line $o $w.moved)
    Check 'a copy a queue entry names stays' (Stays $o $w.queued 'a queue entry names it') (Line $o $w.queued)
    Check 'activity 2 days ago stays' (Stays $o $w.recent 'under 3 days')
    Check 'a new file stays' (Stays $o $w.loose 'uncommitted')
    Check 'an edited file stays' (Stays $o $w.edited 'uncommitted')
    Check 'an ignored file that is no build output stays' (Stays $o $w.ignored 'not build output')
    Check 'a sound among build output stays' (Stays $o $w.sound 'sound file')
    Check 'a commit not on the server stays' (Stays $o $w.ahead 'no branch of the server')
    Check 'a commit whose branch was deleted on the server stays' (Stays $o $w.gone 'no branch of the server')
    Check 'a locked copy stays' (Stays $o $w.locked 'locked')
    Check 'a copy with a link inside stays' (Stays $o $w.link 'a link')
    Check 'a copy a program is using stays' (Stays $o $w.busy 'running program')
    Check 'a folder git does not know stays' (Stays $o $w.stray 'does not know')
    Check 'a session''s own copy is never looked at' ((Line $o $w.session) -eq '')
    Git -C $repo remote set-url origin "$base\no-such-server"
    Check 'the server out of reach: no copy goes' (Stays (Run) $w.ok 'could not be listed')
    Git -C $repo remote set-url origin $srv

    # ---- app copies for phone checks ----
    $a = @{}
    $a.ran = Put "$queue\apk\1290-ran-note9\app.apk" 4; Put "$queue\done\1290-ran-note9.ps1" 4 0 'x' | Out-Null
    $a.path = Put "$queue\apk\quick-look.apk" 4; Put "$queue\failed\55-other.ps1" 4 0 "install $queue\apk\quick-look.apk" | Out-Null
    $a.fresh = Put "$queue\apk\1291-ran-note9\app.apk" 2; Put "$queue\done\1291-ran-note9.ps1" 2 0 'x' | Out-Null
    $a.never = Put "$queue\apk\1292-ran-note9\app.apk" 4
    $a.again = Put "$queue\apk\1293-ran-note9\app.apk" 4; Put "$queue\done\1293-ran-note9.ps1" 4 0 'x' | Out-Null
    Put "$queue\pending\1294-again.ps1" 1 0 "install $queue\apk\1293-ran-note9\app.apk" | Out-Null
    $a.owner = Put "$queue\apk\1295-for-note20\app.apk" 4; Put "$queue\done\1295-for-note20.ps1" 4 0 'x' | Out-Null
    $o = Run
    Check 'the app of a finished check goes after 3 hours' (Goes $o $a.ran) (Line $o $a.ran)
    Check 'also when the finished entry spells its path' (Goes $o $a.path) (Line $o $a.path)
    Check 'finished under 3 hours ago stays' (Stays $o $a.fresh 'under 3 hours') (Line $o $a.fresh)
    Check 'a check that never ran keeps its app' (Stays $o $a.never 'under 24 hours') (Line $o $a.never)
    Check 'a second check that waits for it keeps it' (Stays $o $a.again 'a queue entry names it') (Line $o $a.again)
    Check 'one for the Note 20 stays' (Stays $o $a.owner 'its name says') (Line $o $a.owner)

    # ---- old results ----
    $r = @{}
    $r.old = Put "$queue\results\900-old\clip.mp4" 200 6MB; $r.pcm = Put "$queue\results\900-old\s.pcm" 200 6MB
    $r.png = Put "$queue\results\900-old\shot.png" 200 6MB; $r.txt = Put "$queue\results\900-old\result.txt" 200 6MB; $r.wav = Put "$queue\results\900-old\s.wav" 200 6MB
    $r.small = Put "$queue\results\900-old\tiny.mp4" 200 1000
    $r.new = Put "$queue\results\901-new\clip.mp4" 100 6MB
    $r.named = Put "$queue\results\902-used\clip.mp4" 200 6MB; Put "$queue\held\9.ps1" 1 0 'compare with results\902-used' | Out-Null
    $r.owner = Put "$queue\results\903-owner-take\clip.mp4" 200 6MB
    $o = Run
    Check 'an old video result goes' (Goes $o $r.old) (Line $o $r.old)
    Check 'an old pcm result goes' (Goes $o $r.pcm)
    Check 'pictures, text, sound and small files are never listed' (-not @($o | Where-Object { $_ -like 'WOULD*' -and $_ -match 'shot\.png|result\.txt|s\.wav|tiny\.mp4' }).Count)
    Check 'under 7 days stays' (Stays $o $r.new 'under 7 days')
    Check 'a result an entry names stays' (Stays $o $r.named 'names')
    Check 'an owner''s take stays' (Stays $o $r.owner 'its name says')

    # ---- build\cloud in the sessions' copies ----
    $c = "$($w.session)\build\cloud"; $k = @{}
    $k.old = "$c\avatar-emulator-$s9-none"; Put "$($k.old)\pictures\a.png" 200 | Out-Null; Put "$($k.old)\result.txt" 200 | Out-Null
    $k.build = "$c\joycreator-defaultDebug-$s9"; Put "$($k.build)\app.apk" 100 | Out-Null; Put "$($k.build)\.complete" 100 | Out-Null
    $k.week = "$c\emulator-week-$s9"; Put "$($k.week)\a.png" 100 | Out-Null
    $k.zip = Put "$c\emulator-zipped-$s9.zip" 100
    # named by a file in tasks\: committed on the server, or only typed into some copy; by folder, by run number, by a short commit, by a star
    $k.doc = "$c\emulator-47374873710-$s9"; $k.typed = "$c\emulator-48111153847-$s9"; $k.short = "$c\joycreator-play-$s9"; $k.star = "$c\joycreator-release-$s9-x"; $k.other = "$c\emulator-47374873711-$s9"
    foreach ($x in 'doc', 'typed', 'short', 'star', 'other') { Put "$($k[$x])\a.txt" 200 | Out-Null }
    $srvdoc = Copy-Project 'happy-docs'; Put "$srvdoc\tasks\jobs\card.md" 1 0 'pictures in `build/cloud/emulator-47374873710-X/`, see run 47374873710.' | Out-Null
    Git -C $srvdoc add .; Git -C $srvdoc commit -qm doc; Git -C $srvdoc push -q origin HEAD:joy-creator; Git -C $repo worktree remove $srvdoc
    Put "$($w.session)\tasks\note.md" 1 0 "run 48111153847 passes; build\\cloud\\joycreator-play-$($sha.Substring(0, 7))\\app.apk and build\cloud\joycreator-release-*\app.aab, build\cloud\<name>\" | Out-Null
    $k.young = "$c\joycreator-tests-$s9"; Put "$($k.young)\a.txt" 60 | Out-Null
    $k.nocommit = "$c\emulator-51162966343"; Put "$($k.nocommit)\a.png" 200 | Out-Null
    $k.sound = "$c\snd-$s9"; Put "$($k.sound)\x\take.wav" 200 | Out-Null
    $k.named = "$c\wanted-$s9"; Put "$($k.named)\a.png" 200 | Out-Null
    $k.list = "$c\films-judged-$s9"; Put "$($k.list)\a.png" 200 | Out-Null
    $k.link = "$c\lnk-$s9"; Put "$($k.link)\a.png" 200 | Out-Null; New-Item -ItemType Junction -Path "$($k.link)\j" -Target "$base\outside" | Out-Null
    $k.beside = Put "$($w.session)\build\apk-$s9\app.apk" 100; $k.work = Put "$($w.session)\art-$s9.png" 100
    $o = Run
    Check 'an old fetched run in build\cloud is listed' (Goes $o $k.old) (Line $o $k.old)
    Check 'an old build is listed after 3 days' (Goes $o $k.build) (Line $o $k.build)
    Check 'under 3 days stays' (Stays $o $k.young 'under')
    Check 'a run with pictures stays for 7 days' (Stays $o $k.week 'under 7 days') (Line $o $k.week)
    Check 'a zip of a run stays for 7 days' (Stays $o $k.zip 'under 7 days') (Line $o $k.zip)
    Check 'a run a doc on the server names stays' (Stays $o $k.doc 'a file in tasks') (Line $o $k.doc)
    Check 'a run a doc not yet committed cites by number stays' (Stays $o $k.typed 'a file in tasks') (Line $o $k.typed)
    Check 'a build a doc names by a shorter commit stays' (Stays $o $k.short 'a file in tasks') (Line $o $k.short)
    Check 'a folder a doc names with a star stays' (Stays $o $k.star 'a file in tasks') (Line $o $k.star)
    Check 'the run with the next number is not named' (Goes $o $k.other) (Line $o $k.other)
    Check 'a run with no commit in its name stays' (Stays $o $k.nocommit 'no commit')
    Check 'a run with a sound in it stays' (Stays $o $k.sound 'sound file')
    Check 'a run with a link in it stays' (Stays $o $k.link 'a link')
    Check 'a run on the keep list stays' (Stays $o $k.list 'keep list names')
    Check 'nothing beside build\cloud is looked at' (-not @($o | Where-Object { $_ -like "*$($k.beside)*" -or $_ -like "*$($k.work)*" }).Count)
    Put "$wt\broken\.git" 1 0 'gitdir: nowhere' | Out-Null
    $o = Run
    Check 'a copy whose docs cannot be read: nothing in build\cloud goes' ((Stays $o $k.old 'could not be read') -and -not @($o | Where-Object { $_ -like 'WOULD REMOVE  CLOUD*' }).Count) (Line $o $k.old)
    [IO.File]::Delete("$wt\broken\.git"); [IO.Directory]::Delete("$wt\broken")
    Put "$queue\pending\8.ps1" 1 0 "look at $($k.named)" | Out-Null
    Check 'a run an entry names stays' (Stays (Run) $k.named 'a queue entry names it')
    [IO.File]::Delete("$queue\pending\8.ps1")   # its path holds the commit all the others share
    # ---- the keep list ----
    $kl = Put "$temp\films-judged\b-$s9.apk"; $kr = Put "$queue\results\904-films-judged\clip.mp4" 200 6MB
    $o = Run
    Check 'a build on the keep list stays' (Stays $o $kl 'keep list names')
    Check 'a result on the keep list stays' (Stays $o $kr 'keep list names')
    [IO.File]::Move("$queue\disk-care-keep.txt", "$queue\away.txt")
    $o = Run -Apply -Cloud
    Check 'no keep list: nothing at all goes' (-not @($o | Where-Object { $_ -like 'REMOVED*' -or $_ -like 'LEFT*' }).Count -and (Test-Path $b.old) -and (Test-Path $w.ok) -and (Test-Path $r.old))
    [IO.File]::Move("$queue\away.txt", "$queue\disk-care-keep.txt")

    # ---- the dry run is the default, and the refusals before anything starts ----
    $all = @(Get-ChildItem $base -Recurse -File -Force | Where-Object { $_.FullName -notmatch '\\\.git\\|server\.git' }).Count
    $null = Run
    Check 'a dry run removes nothing' (@(Get-ChildItem $base -Recurse -File -Force | Where-Object { $_.FullName -notmatch '\\\.git\\|server\.git' }).Count -eq $all)
    foreach ($bad in '', ' ', 'C:\', 'Temp', '\\') {
        $threw = $false; try { & $tool -Temp $bad -Scratch $scratch -Repo $repo -Queue $queue | Out-Null } catch { $threw = $true }
        Check "an empty or wrong root is refused: '$bad'" $threw
    }

    # ---- for real, on the made-up folders ----
    $inuse = Put "$temp\inuse-$s9.apk"; $h = [IO.File]::Open($inuse, 'Open', 'Read', 'Read')
    $o = Run -Apply -Free 42
    $h.Dispose()
    Check 'removed: the build and its companion' (-not (Test-Path $b.old) -and -not (Test-Path $b.side))
    Check 'removed: the fetched folder' (-not (Test-Path $folder))
    Check 'removed: the quiet copy, and git knows' (-not (Test-Path $w.ok) -and -not ((& git.exe -C $repo worktree list) -match 'agent-ok'))
    Check 'removed: the copy with the missing old link, and the one with the project''s settings' (-not (Test-Path $w.nolink) -and -not (Test-Path $w.same)) (@($o | Where-Object { $_ -like 'LEFT*' }) -join '; ')
    Check 'a run cited in tasks outlives its copy; one nobody names does not' (-not (Test-Path $w.proof) -and (Test-Path "$temp\kept-cloud-proof\emulator-47374873712\a.png") -and -not (Test-Path "$temp\kept-cloud-proof\emulator-47374873713"))
    Check 'removed: the finished check''s app' (-not (Test-Path $a.ran) -and -not (Test-Path $a.path))
    Check 'its branch is still there' ((& git.exe -C $repo branch --list wt-agent-ok) -match 'wt-agent-ok')
    Check 'removed: the old raw results' (-not (Test-Path $r.old) -and -not (Test-Path $r.pcm))
    Check 'a build in use is left' (Test-Path $inuse)
    Check 'build\cloud is only listed until its rule is live' ((Test-Path $k.old) -and @($o | Where-Object { $_ -like 'NOT LIVE YET*' }).Count -gt 0)
    $null = Run -Apply -Cloud -Free 42
    Check 'removed once live: the old run and the old build' (-not (Test-Path $k.old) -and -not (Test-Path $k.build) -and -not (Test-Path $k.other))
    $must = @($b.young, $b.fetched, $b.nocommit, $b.unknown, $b.date, $b.door, $b.owner, $b.genesis, $b.notpad, $b.take, $b.text, $b.checkout, $b.otherzip,
        $fsound, $fodd, $flie, $w.recent, "$($w.loose)\new.txt", "$($w.edited)\a.txt", "$($w.ignored)\secret.txt", $w.sound, $w.ahead, $w.gone, $w.locked, "$base\outside\precious.txt",
        $w.busy, $w.stray, $w.session, $w.differs, $w.moved, $w.queued, $a.fresh, $a.never, $a.again, $a.owner, $r.png, $r.txt, $r.wav, $r.small, $r.new, $r.named, $r.owner,
        $k.young, $k.week, $k.zip, $k.doc, $k.typed, $k.short, $k.star, $k.nocommit, $k.sound, $k.list, $k.link, $k.beside, $k.work, $kl, $kr)
    $lost = @($must | Where-Object { -not (Test-Path -LiteralPath $_) })
    Check "everything else is still there ($($must.Count) looked at)" ($lost.Count -eq 0) ($lost -join '; ')
    $log = [IO.File]::ReadAllText("$queue\disk-care.log")
    Check 'the log says what was freed and what is left' ($log -match 'freed [\d.]+ GB in \d+ items' -and $log -match 'C: free 42 GB')
    Check 'under 100 GB: a warning file' ((Test-Path "$queue\DISK-UNDER-100GB.txt") -and [IO.File]::ReadAllText("$queue\DISK-UNDER-100GB.txt") -match 'only 42 GB')
    $null = Run -Free 240
    Check 'room again: the warning goes away' (-not (Test-Path "$queue\DISK-UNDER-100GB.txt"))
    $h = [IO.File]::Open("$queue\disk-care.lock", 'OpenOrCreate', 'ReadWrite', 'None')
    Check 'two at once: the second does nothing' ((Run -Apply) -match 'another run')
    $h.Dispose()

    # ---- what finished sessions left ----
    function Session([string]$id, [bool]$ended = $true, [double]$days = 9, [string]$cwd = "$repo\.claude\worktrees\x", [double]$quiet = 200, [string]$more = '') {
        $p = "$scratch\s\$id\scratchpad"
        [IO.File]::WriteAllText("$talks\p\c$id$more.jsonl", "{`"a`":1}`n{`"scratchpadDirectory`":`"C:\\X~1\\claude\\s\\$id\\scratchpad`"}`n")
        [IO.File]::WriteAllText("$appdir\local_$id$more.json", (@{ cliSessionId = "c$id$more"; cwd = $cwd; isArchived = $ended; lastActivityAt = [DateTimeOffset]::Now.AddDays(-$days).ToUnixTimeMilliseconds() } | ConvertTo-Json))
        Put "$p\apk\after.apk" $quiet | Out-Null
        $p
    }
    $e = Session '100000000001'
    $run = "$e\art-55500011122"
    foreach ($n in 'logcat.txt', 'instrument.txt', 'pictures\one.png', 'pictures\film.mp4', 'pictures\voice.wav', 'apk\app.apk') { Put "$run\$n" 200 | Out-Null }
    $cited = "$e\art-55500033344"; foreach ($n in 'logcat.txt', 'RESULT.txt', 'one.png', 'app.apk') { Put "$cited\$n" 200 | Out-Null }
    Put "$repo\tasks\s.md" 48 0 'proof: run 55500033344' | Out-Null
    foreach ($n in 'drawing.png', 'clip.mp4', 'notes.txt', 'voice.m4a', 'genesis\old.apk', 'co\.git', 'co\b.apk') { Put "$e\$n" 200 | Out-Null }
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    foreach ($z in 'same', 'other', 'song') {
        Put "$base\z\$z\a.txt" 200 0 'text' | Out-Null; if ($z -eq 'song') { Put "$base\z\$z\t.wav" 200 | Out-Null }
        New-Item -ItemType Directory -Force "$e\$z" | Out-Null
        [IO.Compression.ZipFile]::CreateFromDirectory("$base\z\$z", "$e\$z\a.zip"); Age "$e\$z\a.zip" 200
        Put "$e\$z\a.txt" 200 0 $(if ($z -eq 'other') { 'changed since' } else { 'text' }) | Out-Null; if ($z -eq 'song') { Put "$e\$z\t.wav" 200 | Out-Null }
    }
    $s = [ordered]@{
        'its session is still open'                 = (Session '100000000002' $false)
        'its session worked under 7 days ago'       = (Session '100000000003' $true 5)
        "another project's"                         = (Session '100000000004' $true 9 'C:\Other\Genesis')
        'no session says it is its own'             = (Session '100000000006')
        'the app does not know its session'         = (Session '100000000007')
        'a queue entry names it'                    = (Session '100000000008')
    }
    $young = Session '100000000005' $true 9 "$repo\.claude\worktrees\x" 50
    [IO.File]::Delete("$talks\p\c100000000006.jsonl"); [IO.File]::Delete("$appdir\local_100000000007.json")
    Put "$queue\pending\8-s.ps1" 1 0 'uses claude\s\100000000008\scratchpad\apk\after.apk' | Out-Null
    $two = Session '100000000009'; $null = Session '100000000009' $false 9 "$repo\x" 200 'fork'
    $busy = Session '100000000010'
    $o = Run
    $f = @($o | Where-Object { $_ -like "*file  $e\*" } | ForEach-Object { $_.Substring($_.IndexOf($e) + $e.Length + 1) } | Sort-Object)
    $want = @('apk\after.apk', 'art-55500011122\apk\app.apk', 'art-55500011122\pictures\film.mp4', 'art-55500011122\pictures\one.png', 'art-55500033344\app.apk', 'same\a.zip' | Sort-Object)
    Check 'a finished session: builds, unpacked downloads and emulator pictures go, nothing else' ((Goes $o $e) -and ($f -join '|') -eq ($want -join '|')) ($f -join '|')
    foreach ($w in $s.Keys) { Check "scratch stays: $w" (Stays $o $s[$w] $w) (Line $o $s[$w]) }
    Check 'scratch shared with a session still open stays' (Stays $o $two 'still open') (Line $o $two)
    Check 'scratch touched under 7 days ago stays' (-not (Goes $o $young))
    $hold = [IO.File]::Open("$busy\apk\after.apk", 'Open', 'Read', 'Read')
    $all = @(Get-ChildItem -LiteralPath "$scratch\s" -Recurse -File -Force | ForEach-Object { $_.FullName })
    $o = Run -Apply
    $hold.Dispose()
    $gone = @($all | Where-Object { -not (Test-Path -LiteralPath $_) })
    Check 'removed: just those; what is in use stays' (($gone.Count -eq $want.Count) -and -not @($gone | Where-Object { -not $_.StartsWith("$e\") -or $want -notcontains $_.Substring($e.Length + 1) }).Count) ($gone -join '|')
    $o = @(& $tool -Temp $temp -Scratch $scratch -Repo $repo -Queue $queue -FreeGB 500 -App "$base\nowhere" -Talks $talks)
    Check 'the app''s records out of reach: every scratch folder stays' (Stays $o $busy 'could not be read') (Line $o $busy)

    # ---- the same build stored twice ----
    New-Item -ItemType Directory -Force "$queue\apk\tw1", "$queue\apk\tw2", "$queue\apk\tw3" | Out-Null
    $bytes = New-Object byte[] 6000000; $bytes[7] = 1
    [IO.File]::WriteAllBytes("$queue\apk\tw1\a.apk", $bytes); New-Item -ItemType HardLink -Path "$queue\apk\tw2\a.apk" -Target "$queue\apk\tw1\a.apk" | Out-Null
    $other = New-Object byte[] 6000000; $other[7] = 2; [IO.File]::WriteAllBytes("$queue\apk\tw3\a.apk", $other)
    $o = Run
    Check 'two names for one file, and another build of the same size: nothing said' (-not @($o | Where-Object { $_ -like 'TWICE*' }).Count) (@($o | Where-Object { $_ -like 'TWICE*' }) -join '|')
    [IO.File]::WriteAllBytes("$queue\apk\tw3\b.apk", $bytes)
    $o = Run -Apply
    $tw = @($o | Where-Object { $_ -like 'TWICE*' })
    Check 'the same build stored twice is said once, and both stay' ($tw.Count -eq 1 -and $tw[0] -like '*2 times*tw3\b.apk*' -and (Test-Path "$queue\apk\tw1\a.apk") -and (Test-Path "$queue\apk\tw3\b.apk")) ($tw -join '|')

    # ---- a withdrawn entry's app, and long logs ----
    New-Item -ItemType Directory -Force "$queue\withdrawn", "$queue\superseded" | Out-Null
    $wd = Put "$queue\apk\took-back.apk" 4; Put "$queue\withdrawn\61-back.ps1" 4 0 "install $queue\apk\took-back.apk" | Out-Null
    $sp = Put "$queue\apk\62-replaced\app.apk" 4; Put "$queue\superseded\62-replaced.ps1" 4 0 'x' | Out-Null
    $wq = Put "$queue\apk\back-again.apk" 4; Put "$queue\withdrawn\63-back.ps1" 4 0 "install $queue\apk\back-again.apk" | Out-Null; Put "$queue\pending\64-again.ps1" 4 0 "install $queue\apk\back-again.apk" | Out-Null
    $words = ("a line of the phone's log, much like the last one`r`n" * 40000)
    $lg = Put "$queue\results\70-logs\logcat.txt" 5 0 $words
    $lc = Put "$repo\.claude\worktrees\agent-logs\build\cloud\emulator-1\logcat.txt" 5 0 $words
    $ln = Put "$queue\results\70-logs\new.txt" 1 0 $words
    $lk = Put "$queue\results\films-judged-2\logcat.txt" 5 0 $words
    $ls = Put "$queue\results\70-logs\short.txt" 5 0 'short'
    $lp = Put "$queue\results\70-logs\big.png" 5 2000000
    $was = (Get-FileHash $lg).Hash; $when = (Get-Item $lg).LastWriteTime
    function Small([string]$p) { [bool]((Get-Item -LiteralPath $p -Force).Attributes -band [IO.FileAttributes]::Compressed) }
    $o = Run
    Check 'the app of a withdrawn entry goes after 3 hours' (Goes $o $wd) (Line $o $wd)
    Check 'the app of a superseded entry goes after 3 hours' (Goes $o $sp) (Line $o $sp)
    Check 'withdrawn but named by a waiting entry stays' (Stays $o $wq 'a queue entry names it') (Line $o $wq)
    Check 'a dry run stores nothing smaller, and says it would' (-not (Small $lg) -and @($o | Where-Object { $_ -like 'WOULD STORE SMALLER  2 logs*' }).Count -eq 1) (@($o | Where-Object { $_ -like '*SMALLER*' }) -join '|')
    $o = Run -Apply
    Check 'long logs are stored smaller, in the results and in a project copy' ((Small $lg) -and (Small $lc)) (@($o | Where-Object { $_ -like '*SMALLER*' }) -join '|')
    Check 'their words and date are the same' ((Get-FileHash $lg).Hash -eq $was -and (Get-Item $lg).LastWriteTime -eq $when)
    Check 'new, short, kept and picture files are left alone' (-not (Small $ln) -and -not (Small $lk) -and -not (Small $ls) -and -not (Small $lp))
    Check 'a second run has nothing to do' (-not @((Run -Apply) | Where-Object { $_ -like '*SMALLER*' }).Count)

    # ---- things that change between the plan and the removal ----
    $src = [IO.File]::ReadAllText($tool)
    $hook = "    foreach (`$p in (`$script:plan | Sort-Object"
    Check 'the place for the in-between test is found' ($src.Contains($hook))
    $late = Join-Path $base 'late.ps1'
    $l3 = Session '100000000011'
    $l1 = Put "$temp\late-$s9.apk"; $l2 = Copy-Project 'agent-late'
    [IO.File]::WriteAllText($late, $src.Replace($hook, "    [IO.File]::WriteAllText('$queue\pending\7-late.ps1', 'late-$s9.apk'); [IO.File]::WriteAllText('$l2\typed.txt', 'just now'); [IO.File]::Delete('$appdir\local_100000000011.json')`r`n$hook"))
    $o = @(& $late -Temp $temp -Scratch $scratch -Repo $repo -Queue $queue -FreeGB 500 -App $appdir -Talks $talks -Apply)
    Check 'queued after the plan: the build stays' (Test-Path $l1)
    Check 'its session changed after the plan: the scratch folder stays' (Test-Path "$l3\apk\after.apk")
    Check 'worked on after the plan: the copy stays' (Test-Path "$l2\typed.txt")
} finally {
    if ($proc) { Stop-Process -Id $proc.Id -Force -ErrorAction SilentlyContinue }
    if ($base -match '\\TEST-disk-care-[0-9a-f]{8}$') {
        foreach ($j in "$base\project\.claude\worktrees\agent-link\build\j", "$($k.link)\j") { if ($j.StartsWith($base) -and (Test-Path -LiteralPath $j)) { [IO.Directory]::Delete($j) } }   # the links themselves, first
        Remove-Item -LiteralPath $base -Recurse -Force -ErrorAction SilentlyContinue
    }
}
Write-Output "disk-care tests: $pass passed, $fail failed"
if ($fail) { exit 1 }
