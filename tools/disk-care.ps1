# disk-care.ps1: hourly, careful clean-up of what our own builds and helpers leave on C: (owner, 2026-12-22: the disk hit zero).
#
#   .\tools\disk-care.ps1            DRY RUN (the default): lists every file it would remove and why, and what it keeps and why.
#   .\tools\disk-care.ps1 -Apply     removes them, and logs what was freed.
#
# It removes five kinds of thing, each only when every condition holds. Anything else, and anything in doubt, stays:
#   BUILD     an app build (.apk with its .idsig/.sha256, a fetched joycreator-* folder, an emulator/build zip) under C:\Temp or a
#             session's scratchpad: over 24 h old, its commit is in git, and no waiting, held, staged or running queue entry names it.
#             A copy in phone-queue\apk whose check is over (its entry lies in done, failed, withdrawn or superseded) goes after 3 h: 0.4 GB for each check.
#   WORKTREE  .claude\worktrees\agent-*: quiet for over 3 days, nothing uncommitted, nothing ignored but build output, every commit
#             on a branch the server has right now, no queue entry names it. Only by "git worktree remove", never with force. Fetched runs
#             in it that are under 7 days old or that a file in tasks\ names are copied to C:\Temp\kept-cloud-proof first.
#   CLOUD     a fetched build (over 3 days old) or emulator run (over 7 days: it can be the only proof) directly in build\cloud of a
#             project copy, otherwise as BUILD. Stays when a file in tasks\ names it, by folder or by run number, in any copy or on
#             joy-creator. Without -CloudLive it only lists.
#   SCRATCH   what a finished session left in its scratch folder: app builds, downloads already unpacked beside themselves, and the pictures
#             and films of fetched emulator runs that no file in tasks\ names. Only when the session is archived in the app and has been silent for 7 days, it
#             worked in this project, and nothing in the folder changed for 7 days. Which folder is whose is read from the sessions' own records.
#   RESULT    big raw files (video, pcm, traces) in phone-queue\results over 7 days old. Text and pictures stay.
# It also STORES SMALLER, and removes nothing: long text logs (over 1 MB, over 3 h old) in phone-queue\results, C:\Temp\kept-cloud-proof and every
#   project copy's build\cloud are kept compressed by Windows. They open as before (12-24: such logs were 10 GB).
# Never: sound files, links, git checkouts inside C:\Temp, folders named owner/backup/rescue/note20/genesis, Downloads, other projects.
# It also SAYS (and removes nothing) when the same app build is stored more than once in phone-queue\apk and the project copies' build\cloud.
# KEEP LIST: disk-care-keep.txt in the queue folder. One name per line (# starts a remark); anything whose path holds that name stays.
#   Anyone may add to it. Without that file, or if it cannot be read, nothing at all is removed.
# If the queue or git cannot be read, it removes nothing of the kind that depends on it.
# Tests with made-up folders: tools\disk-care.test.ps1
param(
    [switch]$Apply,
    [switch]$CloudLive,
    [string]$Temp = 'C:\Temp',
    [string]$Scratch = (Join-Path $env:LOCALAPPDATA 'Temp\claude'),
    [string]$Repo = 'C:\+Projects\JoyCreator',
    [string]$Queue = 'C:\Temp\phone-queue',
    [string]$App = (Join-Path $env:APPDATA 'Claude\claude-code-sessions'),
    [string]$Talks = (Join-Path $env:USERPROFILE '.claude\projects'),
    [string]$Report = '',
    [double]$WarnGB = 100,
    [double]$FreeGB = -1          # tests only: pretend this much is free
)
$ErrorActionPreference = 'Stop'
$now = Get-Date
$SOUND = '.wav', '.mp3', '.m4a', '.flac', '.ogg', '.opus', '.aac', '.aif', '.aiff', '.wma', '.amr'
$RAW = '.mp4', '.mkv', '.webm', '.mov', '.pcm', '.yuv', '.rgba', '.h264', '.trace', '.pftrace', '.perfetto-trace'
$BIG = 5MB
# "door-e24ec6719" is the Note 20's build and "filler-current" the lobby filler's: the runner has always kept both.
$KEEPNAME = 'owner|backup|rescue|note20|genesis|door-e24ec6719|filler-current'
$QUEUEDIRS = '^(pending.*|staging.*|held|running|retry|parked-owed)$'
$GENERIC = 'apk', 'apks', 'build', 'cloud', 'scratchpad', 'artifacts', 'phone-queue', 'phone-queue-apk', 'app', 'tests', 'debug', 'release',
    'temp', 'app-default-arm64-v8a-debug', 'app-default-debug-androidtest', 'jc-cloud-cache', 'results'
$script:plan = New-Object System.Collections.ArrayList
$script:kept = New-Object System.Collections.ArrayList
$script:errors = New-Object System.Collections.ArrayList

function Get-Root([string]$p, [string]$what) {
    # Every deletion is measured against one of these, so none may be empty, relative or a whole drive.
    if ([string]::IsNullOrWhiteSpace($p) -or $p -notmatch '^[A-Za-z]:\\[^\\]') { throw "disk-care: the $what folder is not a full path: '$p'" }
    [IO.Path]::GetFullPath($p).TrimEnd('\')
}
$Temp = Get-Root $Temp 'temp'; $Scratch = Get-Root $Scratch 'scratch'; $Repo = Get-Root $Repo 'project'; $Queue = Get-Root $Queue 'queue'

function Test-Inside([string]$path, [string]$root) { $path.StartsWith($root + '\', [StringComparison]::OrdinalIgnoreCase) }
function Get-Age($i) { $t = $i.LastWriteTime; if ($i.CreationTime -gt $t) { $t = $i.CreationTime }; $now - $t }   # a fetched file can carry an old date
function Test-Link($i) { [bool]($i.Attributes -band [IO.FileAttributes]::ReparsePoint) }
function Add-Keep([string]$kind, [string]$path, [string]$why, [long]$bytes = 0) { [void]$script:kept.Add([pscustomobject]@{ Kind = $kind; Path = $path; Why = $why; Bytes = $bytes }) }
function Add-Plan([string]$kind, [string]$path, $files, [string]$why, [string]$root, [string]$commit) {
    $b = [long](($files | Measure-Object Length -Sum).Sum)
    [void]$script:plan.Add([pscustomobject]@{ Kind = $kind; Path = $path; Files = @($files | ForEach-Object { $_.FullName }); Why = $why; Bytes = $b; Root = $root; Commit = $commit })
}
function Invoke-Git([string]$dir, [string[]]$a, [string]$stdin = $null) {
    # git's words on stderr are not an error in themselves; the exit code decides.
    $ErrorActionPreference = 'Continue'
    if ($stdin) { $o = $stdin -split "`n" | & git.exe -C $dir @a 2>$null } else { $o = & git.exe -C $dir @a 2>$null }
    [pscustomobject]@{ Ok = ($LASTEXITCODE -eq 0); Out = @($o | ForEach-Object { "$_" }) }
}

# ---- names anyone asked to keep ----
function Read-Keep {
    try { @([IO.File]::ReadAllLines((Join-Path $Queue 'disk-care-keep.txt')) | ForEach-Object { ($_ -replace '#.*$', '').Trim().ToLowerInvariant().Replace('/', '\') } | Where-Object { $_ }) + '|read|' }
    catch { @() }   # not even the "read" mark: Get-KeepHit then keeps everything
}
function Get-KeepHit([string]$path) {
    $names = @(Read-Keep)
    if ($names -notcontains '|read|') { return 'the keep list could not be read' }
    $low = $path.ToLowerInvariant()
    foreach ($n in $names) { if ($n -ne '|read|' -and $low.Contains($n)) { return "the keep list names '$n'" } }
    ''
}

# ---- what the queue still needs ----
function Read-Queue {
    # Everything the queue still needs, as one text. $null when any of it could not be read: then no build is removed.
    if (-not (Test-Path -LiteralPath $Queue)) { return $null }
    $sb = New-Object Text.StringBuilder
    try {
        for ($round = 0; $round -lt 2; $round++) {   # twice: an entry can move from waiting to running between two looks
            foreach ($d in (Get-ChildItem -LiteralPath $Queue -Force | Where-Object { $_.Name -match $QUEUEDIRS -or $_.Name -like 'staging*' -or $_.Name -eq 'sweep' })) {
                $fs = if ($d.PSIsContainer) { Get-ChildItem -LiteralPath $d.FullName -Recurse -File -Force } else { $d }
                foreach ($f in $fs) {
                    [void]$sb.AppendLine($f.Name)
                    if ($f.Extension -notin '.ps1', '.txt', '.cmd', '.bat', '.sh', '.py', '.json' -or $f.Length -gt 5MB) { continue }
                    try { [void]$sb.AppendLine([IO.File]::ReadAllText($f.FullName)) }
                    catch [IO.FileNotFoundException] { }   # moved on since the listing; the second round reads it where it went
                }
            }
        }
    } catch { [void]$script:errors.Add("the queue could not be read: $($_.Exception.Message)"); return $null }
    $sb.ToString().ToLowerInvariant().Replace('/', '\')
}
# $queueText is never typed [string]: PowerShell would turn "could not be read" ($null) into an empty, harmless-looking text.
function Get-Naming([string]$path, [string]$root, [string]$commit, $queueText) {
    # The word by which the queue names this build, or '' when it does not.
    $full = $path.ToLowerInvariant()
    if ($queueText.Contains($full)) { return 'its path' }
    if ($commit -and $queueText.Contains($commit.Substring(0, 7).ToLowerInvariant())) { return "its commit $($commit.Substring(0, 7))" }
    $from = if (Test-Inside $path $Queue) { $Queue } else { $root }
    foreach ($w in $full.Substring($from.Length + 1).Split('\')) {
        foreach ($n in @($w, [IO.Path]::GetFileNameWithoutExtension($w))) {
            if ($n.Length -ge 5 -and $n -notin $GENERIC -and ($n -replace '\.apk$', '') -notin $GENERIC -and $queueText.Contains($n)) { return "'$n'" }
        }
    }
    ''
}

# ---- checks that have finished ----
$script:finished = $null
function Test-Finished([string]$path) {
    # An app copy directly in, or one folder down in, phone-queue\apk whose entry has run: an entry in done, failed, withdrawn or superseded carries its folder's name or spells its path.
    $base = Join-Path $Queue 'apk'
    if (-not (Test-Inside $path $base)) { return $false }
    if ($null -eq $script:finished) {
        $script:finished = @{ Names = @{}; Text = '' }; $sb = New-Object Text.StringBuilder
        foreach ($d in 'done', 'failed', 'withdrawn', 'superseded') {
            $p = Join-Path $Queue $d; if (-not [IO.Directory]::Exists($p)) { continue }
            foreach ($f in (Get-ChildItem -LiteralPath $p -File -Force -Filter '*.ps1')) {
                $script:finished.Names[$f.BaseName.ToLowerInvariant()] = 1
                try { [void]$sb.AppendLine([IO.File]::ReadAllText($f.FullName)) } catch { }   # not read: then it proves nothing
            }
        }
        $script:finished.Text = $sb.ToString().ToLowerInvariant().Replace('/', '\')
    }
    $rel = $path.Substring($base.Length + 1).ToLowerInvariant(); $w = $rel.Split('\')
    if ($w.Count -gt 2) { return $false }
    if ($w.Count -eq 2 -and $script:finished.Names.ContainsKey($w[0])) { return $true }
    $script:finished.Text.Contains("\apk\$rel")
}

# ---- which commit a build is of ----
$script:known = @{}
$script:byStart = $null
function Test-Commit([string]$c) {
    if ($null -eq $script:byStart) {   # every commit on any branch, read once: one git start instead of one for each build
        $script:byStart = @{}
        foreach ($h in (Invoke-Git $Repo @('rev-list', '--all')).Out) { $script:byStart[$h.Substring(0, 7)] = @($script:byStart[$h.Substring(0, 7)]) + $h }
    }
    foreach ($h in $script:byStart[$c.Substring(0, 7)]) { if ($h -and $h.StartsWith($c)) { return $true } }
    if (-not $script:known.ContainsKey($c)) { $script:known[$c] = (Invoke-Git $Repo @('cat-file', '-e', "$c^{commit}")).Ok }
    $script:known[$c]
}
function Get-Commit([string]$path, [string]$root) {
    $dir = if ([IO.Directory]::Exists($path)) { $path } else { [IO.Path]::GetDirectoryName($path) }
    $note = Join-Path $dir 'COMMIT.txt'
    if ([IO.File]::Exists($note)) {
        $c = [IO.File]::ReadAllText($note).Trim()
        if ($c -match '^[0-9a-f]{40}$' -and (Test-Commit $c)) { return $c }
        return ''   # the note says something git does not know: the name is not believed either
    }
    $parts = $path.Substring($root.Length + 1).Split('\'); [array]::Reverse($parts)
    foreach ($p in $parts) {
        foreach ($m in [regex]::Matches($p, '(?<![0-9A-Za-z])[0-9a-f]{7,40}(?![0-9A-Za-z])')) {
            if ($m.Value -notmatch '[a-f]' -or $m.Value -notmatch '\d') { continue }   # a date or a run number is not a commit
            if (Test-Commit $m.Value) { return $m.Value }
        }
    }
    ''
}

# ---- 1: app builds ----
function Test-Build([string]$path, $files, [string]$root, $queueText, [double]$hours = 24) {
    # Decides one build; '' and a commit when it may go, else the reason it stays.
    $r = [pscustomobject]@{ Keep = ''; Commit = '' }
    $rel = $path.Substring($root.Length + 1)
    if ($rel -match "(?i)$KEEPNAME") { $r.Keep = "its name says it is kept ('$($Matches[0])')"; return $r }
    $k = Get-KeepHit $path; if ($k) { $r.Keep = $k; return $r }
    if ((Test-Inside $path $Queue) -and ($path.Substring($Queue.Length + 1).Split('\')[0] -match $QUEUEDIRS)) { $r.Keep = 'it lies among waiting, held or running entries'; return $r }
    $ran = Test-Finished $path
    if ($ran) { $hours = 3 }
    $limit = $now.AddHours(-$hours); $new = $false
    foreach ($f in $files) {
        if ($f.Attributes -band [IO.FileAttributes]::ReparsePoint) { $r.Keep = 'a link, not a real file'; return $r }
        if ($SOUND -contains $f.Extension) { $r.Keep = 'there is a sound file in it'; return $r }
        if ($f.LastWriteTime -ge $limit -or $f.CreationTime -ge $limit) { $new = $true }
    }
    if ($new) { $r.Keep = "under $(if ($hours -gt 48) { "$($hours / 24) days" } else { "$hours hours" }) old"; return $r }
    $r.Commit = Get-Commit $path $root
    if (-not $r.Commit -and -not $ran) { $r.Keep = 'no commit in git can be tied to it, so it may not be rebuildable'; return $r }
    if ($null -eq $queueText) { $r.Keep = 'the phone queue could not be read'; return $r }
    $n = Get-Naming $path $root $r.Commit $queueText
    if ($n) { $r.Keep = "a queue entry names it ($n)"; return $r }
    $r
}
function Get-Unit([IO.DirectoryInfo]$d, [IO.FileInfo]$apk) {   # a build and the two small files that belong to it
    @($apk) + @(foreach ($e in '.idsig', '.sha256') { $p = $apk.FullName + $e; if ([IO.File]::Exists($p)) { Get-Item -LiteralPath $p -Force } })
}
function Find-Builds([string]$root, [bool]$scratchOnly, $queueText) {
    if (-not [IO.Directory]::Exists($root)) { return }
    $stack = New-Object System.Collections.Stack
    $stack.Push((New-Object IO.DirectoryInfo $root))
    while ($stack.Count) {
        $d = $stack.Pop()
        try { $subs = $d.GetDirectories(); $fs = $d.GetFiles() } catch { continue }   # not ours to read, so not ours to clean
        if ($d.FullName -ne $root -and ($fs.Name -contains '.git' -or $subs.Name -contains '.git')) { Add-Keep 'BUILD' $d.FullName 'a git checkout: a session may be working in it'; continue }
        $inScope = (-not $scratchOnly) -or ($d.FullName.Substring($root.Length) -match '(?i)\\scratchpad(\\|$)')
        foreach ($s in $subs) {
            if (Test-Link $s) { continue }
            if ($inScope -and $s.Name -like 'joycreator-*') {
                $all = @(Get-ChildItem -LiteralPath $s.FullName -Recurse -File -Force)
                if (@(Get-ChildItem -LiteralPath $s.FullName -Recurse -Force | Where-Object { Test-Link $_ }).Count) { Add-Keep 'BUILD' $s.FullName 'there is a link in it'; continue }
                if ($all.Count -and @($all | Where-Object { $_.Name -match '\.apk(\.part)?$' }).Count) {
                    $t = Test-Build $s.FullName $all $root $queueText
                    $odd = @($all | Where-Object { $_.Name -notmatch '\.(apk|part|idsig|sha256|aab)$' -and $_.Name -notin '.complete', 'COMMIT.txt', 'output-metadata.json' })
                    if (-not $t.Keep -and $odd.Count) { $t.Keep = "it also holds something that is no build ($($odd[0].Name))" }
                    if ($t.Keep) { Add-Keep 'BUILD' $s.FullName $t.Keep ([long]($all | Measure-Object Length -Sum).Sum) }
                    else { Add-Plan 'BUILD' $s.FullName $all "fetched build of $($t.Commit.Substring(0, 7)), over 24 h old, no queue entry names it" $root $t.Commit }
                    continue
                }
            }
            $stack.Push($s)
        }
        if (-not $inScope) { continue }
        foreach ($f in $fs) {
            $isApk = $f.Extension -eq '.apk'
            if (-not $isApk -and -not ($f.Extension -eq '.zip' -and $f.Name -match '^(emulator-|joycreator-|stu7-motion-emulator-)')) { continue }
            $unit = if ($isApk) { Get-Unit $d $f } else { @($f) }
            $t = Test-Build $f.FullName $unit $root $queueText
            if ($t.Keep) { Add-Keep 'BUILD' $f.FullName $t.Keep $f.Length }
            elseif (Test-Finished $f.FullName) { Add-Plan 'BUILD' $f.FullName $unit 'copy for a check that has finished, over 3 h old, no queue entry names it' $root $t.Commit }
            else { Add-Plan 'BUILD' $f.FullName $unit "build of $($t.Commit.Substring(0, 7)), over 24 h old, no queue entry names it" $root $t.Commit }
        }
    }
}

# ---- 1b: fetched builds and runs in build\cloud of the project copies ----
$script:docs = $null; $script:docsAt = [datetime]::MinValue
function Read-Docs {
    # Every run number and every fetched folder's name in tasks\: on joy-creator, in the project folder and in each copy, committed or not.
    # $null when any of them could not be read: then nothing in build\cloud goes. Takes a minute, so it is kept for ten.
    if ($null -ne $script:docs -and ((Get-Date) - $script:docsAt).TotalMinutes -lt 10) { return $script:docs }
    $script:docs = $null; $at = Get-Date
    $look = '[0-9]{10,12}|(emulator|joycreator|avatar|stu7)[-a-z0-9_]*-[-a-z0-9_*]{6,}|cloud[\\/]+[-a-z0-9_.*]+'
    $dirs = @($Repo) + @(Get-ChildItem -LiteralPath (Join-Path $Repo '.claude\worktrees') -Directory -Force | Where-Object { Test-Path -LiteralPath (Join-Path $_.FullName '.git') } | ForEach-Object { $_.FullName })
    $d = @{ Names = @{}; Runs = @{}; Stars = @{} }
    $asks = @(, @($Repo, @('grep', '-hIioE', $look, 'refs/remotes/origin/joy-creator', '--', 'tasks'))) + @($dirs | ForEach-Object { , @($_, @('grep', '--untracked', '-hIioE', $look, '--', 'tasks')) })
    foreach ($a in $asks) {
        $r = Invoke-Git $a[0] $a[1]
        if ($LASTEXITCODE -gt 1) { [void]$script:errors.Add("the files in tasks\ could not be read in $($a[0])"); return $null }   # 1 is "nothing found"
        foreach ($l in $r.Out) {
            $n = ($l.ToLowerInvariant() -split '[\\/]')[-1].TrimEnd('.')
            foreach ($m in [regex]::Matches($n, '\d{10,12}')) { $d.Runs[$m.Value] = 1 }
            if ($n.Contains('*')) { if ($n.Replace('*', '').Length -ge 8) { $d.Stars[$n] = 1 } } elseif ($n) { $d.Names[$n] = 1 }
        }
    }
    $script:docsAt = $at; $script:docs = $d
    $d
}
function Get-DocHit([string]$path) {
    # Why the files in tasks\ keep this one, or ''.
    $d = Read-Docs
    if ($null -eq $d) { return 'the files in tasks could not be read' }
    $n = [IO.Path]::GetFileName($path).ToLowerInvariant()
    foreach ($x in $n, [IO.Path]::GetFileNameWithoutExtension($n)) { if ($d.Names.ContainsKey($x)) { return "a file in tasks names it ('$x')" } }
    foreach ($m in [regex]::Matches($n, '\d{10,12}')) { if ($d.Runs.ContainsKey($m.Value)) { return "a file in tasks cites run $($m.Value)" } }
    foreach ($x in $d.Names.Keys) { if ($x -match '-[0-9a-f]{7,}$' -and $n.StartsWith($x)) { return "a file in tasks names it ('$x')" } }
    foreach ($x in $d.Stars.Keys) { if ($n -like $x) { return "a file in tasks names it ('$x')" } }
    ''
}
function Get-CloudHours($files) {   # 3 days when there is nothing but a build in it, else 7
    if (@($files | Where-Object { $_.Name -notmatch '\.(apk|part|idsig|sha256|aab)$' -and $_.Name -notin '.complete', 'COMMIT.txt', 'output-metadata.json' }).Count) { 168 } else { 72 }
}
function Find-Cloud($queueText) {
    $base = Join-Path $Repo '.claude\worktrees'
    if (-not [IO.Directory]::Exists($base)) { return }
    foreach ($w in (Get-ChildItem -LiteralPath $base -Directory -Force)) {
        $c = Join-Path $w.FullName 'build\cloud'
        if (-not [IO.Directory]::Exists($c)) { continue }
        if (@($w, (Get-Item -LiteralPath (Join-Path $w.FullName 'build') -Force), (Get-Item -LiteralPath $c -Force) | Where-Object { Test-Link $_ }).Count) { Add-Keep 'CLOUD' $c 'a link, not a real folder'; continue }
        foreach ($i in (Get-ChildItem -LiteralPath $c -Force)) {
            if (-not $i.PSIsContainer -and $i.Extension -notin '.zip', '.apk') { continue }
            if (Test-Link $i) { Add-Keep 'CLOUD' $i.FullName 'a link, not a real file'; continue }
            $in = if ($i.PSIsContainer) { @(Get-ChildItem -LiteralPath $i.FullName -Recurse -Force) } else { @($i) }
            $files = New-Object System.Collections.ArrayList; $size = [long]0; $odd = ''
            foreach ($x in $in) {
                if ($x.Attributes -band [IO.FileAttributes]::ReparsePoint) { $odd = 'there is a link in it' }
                if ($x.Name -eq '.git') { $odd = 'a git checkout' }
                if (-not $x.PSIsContainer) { [void]$files.Add($x); $size += $x.Length }
            }
            if (-not $files.Count) { continue }
            if ($odd) { Add-Keep 'CLOUD' $i.FullName $odd $size; continue }
            $hours = Get-CloudHours $files
            $t = Test-Build $i.FullName $files $c $queueText $hours
            if (-not $t.Keep) { $t.Keep = Get-DocHit $i.FullName }
            if ($t.Keep) { Add-Keep 'CLOUD' $i.FullName $t.Keep $size }
            else { Add-Plan 'CLOUD' $i.FullName $files "fetched for $($t.Commit.Substring(0, 7)), over $($hours / 24) days old, no queue entry and no file in tasks names it" $c $t.Commit }
        }
    }
}

# ---- 2: helpers' project copies ----
function Get-LiveTips {
    # The commits at the tip of every branch the server has NOW (a branch deleted there can linger here). $null when it cannot be asked.
    $r = Invoke-Git $Repo @('ls-remote', '--heads', 'origin')
    if (-not $r.Ok -or -not $r.Out.Count) { [void]$script:errors.Add('the server''s branches could not be listed'); return $null }
    @($r.Out | ForEach-Object { ($_ -split '\s+')[0] } | Where-Object { $_ -match '^[0-9a-f]{40}$' -and (Test-Commit $_) })
}
function Get-HeadTime([string]$log) {
    # When this copy last moved to another commit or was told to. The file's own date says nothing: git touches every copy's log at once
    # when it tidies up (12-23: all 48 looked an hour old). A line without a word of what was done is such a touch.
    if (-not (Test-Path -LiteralPath $log)) { return $null }
    $t = $null
    foreach ($l in [IO.File]::ReadAllLines($log)) {
        if ($l -match '^([0-9a-f]{40}) ([0-9a-f]{40}) .*> (\d+) [-+]\d{4}(\t(.*))?$' -and ($Matches[1] -ne $Matches[2] -or $Matches[5])) { $t = [DateTimeOffset]::FromUnixTimeSeconds([long]$Matches[3]).LocalDateTime }
    }
    if ($null -eq $t) { (Get-Item -LiteralPath $log -Force).LastWriteTime } else { $t }
}
function Get-OldLink([string]$w, [string]$line) {
    # The path of a missing link to another project (an empty folder in every copy), or ''. Nobody's work, but git counts it as changed.
    if ($line -notmatch '^ D "?(.+?)"?$') { return '' }
    $p = $Matches[1]; $r = Invoke-Git $w @('ls-files', '-s', '--', $p)
    if ($r.Ok -and $r.Out.Count -eq 1 -and $r.Out[0] -like '160000 *') { $p } else { '' }
}
function Get-Proof([string]$w) {   # fetched runs that must outlive the copy; $null when the files in tasks\ could not be read
    $c = Join-Path $w 'build\cloud'
    if (-not [IO.Directory]::Exists($c)) { return @() }
    if ($null -eq (Read-Docs)) { return $null }
    @(foreach ($d in (Get-ChildItem -LiteralPath $c -Directory -Force)) {
        $f = @(Get-ChildItem -LiteralPath $d.FullName -Recurse -File -Force)
        if (-not $f.Count -or (Get-CloudHours $f) -ne 168) { continue }
        if ((Get-DocHit $d.FullName) -or (Get-Age $d).TotalDays -le 7) { $d.FullName }
    })
}
function Test-Worktree([string]$w, $tips, [string]$running, $queueText) {
    # '' when the copy may go, else why it stays.
    if (-not [IO.Directory]::Exists($w)) { return 'its folder is not there' }
    if (Test-Link (Get-Item -LiteralPath $w -Force)) { return 'a link, not a real folder' }
    $k = Get-KeepHit $w; if ($k) { return $k }
    if ($running.Contains($w.ToLowerInvariant())) { return 'a running program is using it' }
    if ($null -eq $queueText) { return 'the phone queue could not be read' }
    if ($queueText.Contains((Split-Path $w -Leaf).ToLowerInvariant())) { return 'a queue entry names it' }
    $g = Invoke-Git $w @('rev-parse', '--absolute-git-dir')
    if (-not $g.Ok -or $g.Out[0] -notmatch '[\\/]worktrees[\\/][^\\/]+$') { return 'git does not see it as a helper''s copy' }
    $gd = $g.Out[0].Replace('/', '\')
    if (Test-Path -LiteralPath (Join-Path $gd 'locked')) { return 'locked' }
    foreach ($m in 'MERGE_HEAD', 'rebase-merge', 'rebase-apply', 'CHERRY_PICK_HEAD', 'REVERT_HEAD', 'BISECT_LOG') { if (Test-Path -LiteralPath (Join-Path $gd $m)) { return "in the middle of a git step ($m)" } }
    $items = @(Get-ChildItem -LiteralPath $w -Recurse -Force)
    if (@($items | Where-Object { Test-Link $_ }).Count) { return 'there is a link in it' }
    # Git's own index is touched by a mere look at the status, so only what a person or helper does counts.
    $last = @($items | Where-Object { -not $_.PSIsContainer } | ForEach-Object { $_.LastWriteTime })
    $head = Get-HeadTime (Join-Path $gd 'logs\HEAD'); if ($head) { $last += $head }
    $newest = ($last | Measure-Object -Maximum).Maximum
    if ($null -eq $newest -or ($now - $newest).TotalDays -le 3) { return "last activity under 3 days ago" }
    $s = Invoke-Git $w @('--no-optional-locks', 'status', '--porcelain', '--untracked-files=all', '--ignored=matching')
    if (-not $s.Ok) { return 'git could not say whether anything is uncommitted' }
    foreach ($l in ($s.Out | Where-Object { $_ })) {
        if ($l -notlike '!! *' -and (Get-OldLink $w $l)) { continue }
        if ($l -notlike '!! *') { return "something uncommitted ($($l.Trim()))" }
        # "git worktree remove" deletes ignored files without a word, so only build output may be there.
        $p = $l.Substring(3).Trim('"')
        if ($p -eq '.claude/settings.local.json') {   # the app puts a copy of the project's own in every one
            $a = Join-Path $Repo $p; $b = Join-Path $w $p
            if ((Test-Path -LiteralPath $a) -and (Get-FileHash -LiteralPath $a).Hash -eq (Get-FileHash -LiteralPath $b).Hash) { continue }
        }
        if ($p -notmatch '(^|/)(build|\.gradle|\.cxx|\.kotlin|__pycache__|\.externalNativeBuild|out-[^/]+)/' -and $p -notmatch '(^|/)local\.properties$|\.(class|pyc)$') { return "an ignored file that is not build output ($p)" }
    }
    $snd = @($items | Where-Object { -not $_.PSIsContainer -and $_.Extension.ToLowerInvariant() -in $SOUND -and $_.FullName -match '\\(build|out-[^\\]+)\\' })
    if ($snd.Count) { return "a sound file among its build output ($($snd[0].Name))" }
    if ($null -eq $tips) { return 'the server''s branches could not be listed' }
    $r = Invoke-Git $w @('rev-list', '--max-count=1', 'HEAD', '--stdin') ((@($tips | ForEach-Object { "^$_" }) -join "`n"))
    if (-not $r.Ok) { return 'git could not compare it with the server' }
    if (@($r.Out | Where-Object { $_ }).Count) { return "a commit that is on no branch of the server ($($r.Out[0].Substring(0, 9)))" }
    ''
}
function Get-Running { try { (@(Get-CimInstance Win32_Process | ForEach-Object { $_.CommandLine }) -join "`n").ToLowerInvariant().Replace('/', '\') } catch { $null } }
function Find-Worktrees($queueText) {
    $base = Join-Path $Repo '.claude\worktrees'
    if (-not [IO.Directory]::Exists($base)) { return }
    $l = Invoke-Git $Repo @('worktree', 'list', '--porcelain')
    if (-not $l.Ok) { [void]$script:errors.Add('git could not list the project copies'); return }
    $reg = @($l.Out | Where-Object { $_ -like 'worktree *' } | ForEach-Object { $_.Substring(9).Replace('/', '\') })
    $running = Get-Running
    if ($null -eq $running) { [void]$script:errors.Add('the running programs could not be listed'); return }
    $tips = $null; $asked = $false
    foreach ($d in (Get-ChildItem -LiteralPath $base -Directory -Force | Where-Object { $_.Name -like 'agent-*' })) {
        if ($reg -notcontains $d.FullName) { Add-Keep 'WORKTREE' $d.FullName 'git does not know this folder as a project copy'; continue }
        if (-not $asked) { $tips = Get-LiveTips; $asked = $true }
        $why = Test-Worktree $d.FullName $tips $running $queueText
        if ($why) { Add-Keep 'WORKTREE' $d.FullName $why; continue }
        Add-Plan 'WORKTREE' $d.FullName @(Get-ChildItem -LiteralPath $d.FullName -Recurse -File -Force) 'quiet for over 3 days, nothing uncommitted, every commit on the server' $base ''
    }
}

# ---- 2b: what finished sessions left in their scratch folders ----
$PICS = '.png', '.jpg', '.jpeg', '.webp', '.mp4', '.rgba'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$script:owners = $null; $script:sessions = $null
function Read-Owners {
    # Scratch folder -> the records of every session that was given it, as each session's record says itself near its start.
    $o = @{}
    foreach ($f in (Get-ChildItem -LiteralPath $Talks -Directory -Force | ForEach-Object { Get-ChildItem -LiteralPath $_.FullName -File -Force -Filter '*.jsonl' })) {
        $s = [IO.File]::Open($f.FullName, 'Open', 'Read', 'ReadWrite,Delete')
        try { $b = New-Object byte[] ([math]::Min(4MB, $s.Length)); $n = 0; while ($n -lt $b.Length -and ($k = $s.Read($b, $n, $b.Length - $n)) -gt 0) { $n += $k } } finally { $s.Dispose() }
        foreach ($m in [regex]::Matches([Text.Encoding]::UTF8.GetString($b, 0, $n), '"scratchpadDirectory":"[^"]*?claude\\\\s\\\\(\d{12})\\\\scratchpad"')) {
            $id = $m.Groups[1].Value; if (-not $o.ContainsKey($id)) { $o[$id] = @{} }; $o[$id][$f.BaseName] = 1
        }
    }
    $o
}
function Read-Sessions {
    $o = @{}
    foreach ($f in (Get-ChildItem -LiteralPath $App -Recurse -File -Force -Filter 'local_*.json')) {
        $j = [IO.File]::ReadAllText($f.FullName) | ConvertFrom-Json
        if ($j.cliSessionId) { $o[$j.cliSessionId] = $j }
    }
    $o
}
function Test-Ended([string]$id) {
    # '' when every session that was given this scratch folder is over, else why the folder stays.
    try {
        if ($null -eq $script:owners) { $script:owners = Read-Owners }
        if ($null -eq $script:sessions) { $script:sessions = Read-Sessions }
    } catch { [void]$script:errors.Add("the sessions' records could not be read: $($_.Exception.Message)"); $script:owners = $null; return 'the sessions'' records could not be read' }
    if (-not $script:owners.ContainsKey($id)) { return 'no session says it is its own' }
    foreach ($c in $script:owners[$id].Keys) {
        $j = $script:sessions[$c]
        if ($null -eq $j) { return 'the app does not know its session' }
        if (-not $j.cwd -or -not ($j.cwd -eq $Repo -or (Test-Inside $j.cwd $Repo))) { return 'another project''s' }
        if ($j.isArchived -ne $true) { return 'its session is still open' }
        if (-not $j.lastActivityAt -or $now.AddDays(-7) -lt [DateTimeOffset]::FromUnixTimeMilliseconds([long]$j.lastActivityAt).LocalDateTime) { return 'its session worked under 7 days ago' }
    }
    ''
}
function Test-Unpacked([IO.FileInfo]$zip) {   # everything in it lies beside it, as long as it says; an app build may be gone already
    try { $z = [IO.Compression.ZipFile]::OpenRead($zip.FullName) } catch { return $false }
    try {
        $n = 0
        foreach ($e in $z.Entries) {
            if ($e.FullName -match '[\\/]$') { continue }
            $x = [IO.Path]::GetExtension($e.FullName).ToLowerInvariant()
            if ($x -in $SOUND) { return $false }
            $n++
            if ($x -eq '.apk') { continue }
            $i = New-Object IO.FileInfo (Join-Path $zip.DirectoryName $e.FullName.Replace('/', '\'))
            if (-not $i.Exists -or $i.Length -ne $e.Length) { return $false }
        }
        $n -gt 0
    } catch { $false } finally { $z.Dispose() }
}
function Get-Leftovers([string]$pad) {
    # What may go from one scratch folder, and whether anything in it is under 7 days old.
    $r = [pscustomobject]@{ Files = (New-Object System.Collections.ArrayList); New = $false; Unread = $false }
    $limit = $now.AddDays(-7)
    $stack = New-Object System.Collections.Stack; $stack.Push(@((New-Object IO.DirectoryInfo $pad), $false))
    while ($stack.Count) {
        $d, $run = $stack.Pop()
        try { $subs = $d.GetDirectories(); $fs = $d.GetFiles() } catch { $r.Unread = $true; continue }
        foreach ($f in $fs) { if ($f.LastWriteTime -ge $limit -or $f.CreationTime -ge $limit) { $r.New = $true; return $r } }
        if ($fs.Name -contains '.git' -or $subs.Name -contains '.git') { continue }   # a project copy: git's business
        if (-not $run -and $fs.Name -contains 'logcat.txt' -and ($fs.Name -contains 'instrument.txt' -or $fs.Name -contains 'RESULT.txt')) { $run = -not (Get-DocHit $d.FullName) }
        foreach ($f in $fs) {
            $x = $f.Extension.ToLowerInvariant()
            if ($x -ne '.apk' -and $x -ne '.zip' -and -not ($run -and $x -in $PICS)) { continue }
            if ((Test-Link $f) -or $f.FullName.Substring($pad.Length) -match "(?i)$KEEPNAME" -or (Get-KeepHit $f.FullName)) { continue }
            if ($x -eq '.apk') { foreach ($u in (Get-Unit $d $f)) { [void]$r.Files.Add($u) } }
            elseif ($x -ne '.zip' -or (Test-Unpacked $f)) { [void]$r.Files.Add($f) }
        }
        foreach ($s in $subs) { if (-not (Test-Link $s)) { $stack.Push(@($s, $run)) } }
    }
    $r
}
function Test-Scratch([string]$pad, $left, $queueText, $running) {
    # '' when the leftovers of this folder may go, else why they stay.
    $id = Split-Path (Split-Path $pad) -Leaf
    if ($left.New) { return 'something in it changed under 7 days ago' }
    if ($left.Unread) { return 'part of it could not be read' }
    if ($null -eq $queueText) { return 'the phone queue could not be read' }
    if ($queueText.Contains($id)) { return 'a queue entry names it' }
    if ($null -eq $running) { return 'the running programs could not be listed' }
    if ($running.Contains("\$id")) { return 'a running program is using it' }
    Test-Ended $id
}
function Find-Scratch($queueText) {
    $base = Join-Path $Scratch 's'
    if (-not [IO.Directory]::Exists($base)) { return }
    $running = Get-Running
    foreach ($d in (Get-ChildItem -LiteralPath $base -Directory -Force | Where-Object { $_.Name -match '^\d{12}$' -and -not (Test-Link $_) })) {
        $pad = Join-Path $d.FullName 'scratchpad'
        if (-not [IO.Directory]::Exists($pad) -or (Test-Link (Get-Item -LiteralPath $pad -Force))) { continue }
        $left = Get-Leftovers $pad
        if (-not $left.Files.Count -and -not $left.New) { continue }
        $why = Test-Scratch $pad $left $queueText $running
        if ($why) { if (-not $left.New) { Add-Keep 'SCRATCH' $pad $why ([long]($left.Files | Measure-Object Length -Sum).Sum) }; continue }
        # planned as a build already? then it goes as that; and what goes here is not also listed as kept
        $had = @{}; foreach ($p in $script:plan) { foreach ($f in $p.Files) { $had[$f] = 1 } }
        $files = @($left.Files | Where-Object { -not $had.ContainsKey($_.FullName) })
        if (-not $files.Count) { continue }
        foreach ($k in @($script:kept | Where-Object { $_.Kind -eq 'BUILD' -and $files.FullName -contains $_.Path })) { $script:kept.Remove($k) }
        Add-Plan 'SCRATCH' $pad $files 'builds, unpacked downloads and emulator pictures of an archived session, silent for over 7 days' $Scratch ''
    }
}

# ---- 3: old raw results ----
function Find-Results($queueText) {
    $base = Join-Path $Queue 'results'
    if (-not [IO.Directory]::Exists($base)) { return }
    foreach ($r in (Get-ChildItem -LiteralPath $base -Directory -Force)) {
        if (Test-Link $r) { continue }
        foreach ($f in (Get-ChildItem -LiteralPath $r.FullName -Recurse -File -Force)) {
            if ($f.Extension.ToLowerInvariant() -notin $RAW -or $f.Length -lt $BIG) { continue }
            $why = ''
            if (Test-Link $f) { $why = 'a link, not a real file' }
            elseif ($f.FullName.Substring($base.Length) -match "(?i)$KEEPNAME") { $why = "its name says it is kept ('$($Matches[0])')" }
            elseif ($k = Get-KeepHit $f.FullName) { $why = $k }
            elseif ((Get-Age $f).TotalDays -le 7) { $why = 'under 7 days old' }
            elseif ($null -eq $queueText) { $why = 'the phone queue could not be read' }
            elseif ($queueText.Contains($r.Name.ToLowerInvariant())) { $why = "a queue entry names '$($r.Name)'" }
            if ($why) { Add-Keep 'RESULT' $f.FullName $why $f.Length } else { Add-Plan 'RESULT' $f.FullName @($f) 'raw recording of a finished check, over 7 days old; its text and pictures stay' $base '' }
        }
    }
}

# ---- long logs: stored smaller, never removed ----
Add-Type -TypeDefinition @"
using System; using System.IO; using System.Runtime.InteropServices;
public static class OnDisk {
  [DllImport("kernel32.dll", CharSet = CharSet.Unicode, SetLastError = true)] static extern uint GetCompressedFileSizeW(string name, out uint high);
  public static long Of(string p) { uint h; uint l = GetCompressedFileSizeW(p, out h); if (l == 0xFFFFFFFF && Marshal.GetLastWin32Error() != 0) return -1; return ((long)h << 32) + l; }
}
"@
function Find-Logs {
    $base = Join-Path $Repo '.claude\worktrees'
    $where = @((Join-Path $Queue 'results'), (Join-Path $Temp 'kept-cloud-proof'))
    if ([IO.Directory]::Exists($base)) { $where += @(Get-ChildItem -LiteralPath $base -Directory -Force | Where-Object { -not (Test-Link $_) } | ForEach-Object { Join-Path $_.FullName 'build\cloud' }) }
    foreach ($w in $where) {
        if (-not [IO.Directory]::Exists($w)) { continue }
        foreach ($f in (Get-ChildItem -LiteralPath $w -Recurse -File -Force -ErrorAction SilentlyContinue)) {
            if ($f.Extension -notin '.txt', '.log' -or $f.Length -lt 1MB -or (Test-Link $f)) { continue }
            if ($f.Attributes -band [IO.FileAttributes]::Compressed) { continue }
            if ((Get-Age $f).TotalHours -le 3 -or (Get-KeepHit $f.FullName)) { continue }
            $f
        }
    }
}
function Compress-Logs($files) {
    # Returns the bytes saved. Windows keeps the words, the name and the date; a file in use is simply left for the next hour.
    $saved = [long]0
    foreach ($f in $files) {
        $a = [OnDisk]::Of($f.FullName); if ($a -lt 0) { continue }
        & "$env:SystemRoot\System32\compact.exe" /C /Q $f.FullName 2>$null | Out-Null
        $b = [OnDisk]::Of($f.FullName); if ($b -ge 0) { $saved += $a - $b }
    }
    $saved
}

# ---- builds stored twice: only said ----
Add-Type -TypeDefinition @"
using System; using System.IO; using System.Runtime.InteropServices; using Microsoft.Win32.SafeHandles;
public static class FileId {
  [StructLayout(LayoutKind.Sequential, Pack = 4)] struct Info { public uint a; public long c, r, w; public uint vol, sh, sl, links, ih, il; }
  [DllImport("kernel32.dll", SetLastError = true)] static extern bool GetFileInformationByHandle(SafeFileHandle h, out Info i);
  static Info Get(string p) { using (var f = new FileStream(p, FileMode.Open, FileAccess.Read, FileShare.ReadWrite | FileShare.Delete)) { Info i; if (!GetFileInformationByHandle(f.SafeFileHandle, out i)) throw new IOException("no identity: " + p); return i; } }
  public static string Of(string p) { var i = Get(p); return i.vol + ":" + i.ih + ":" + i.il; }
  public static uint Names(string p) { return Get(p).links; }
}
"@
function Find-Twice {
    $where = @(Join-Path $Queue 'apk') + @(@($Repo) + @(Get-ChildItem -LiteralPath (Join-Path $Repo '.claude\worktrees') -Directory -Force -ErrorAction SilentlyContinue | Where-Object { -not (Test-Link $_) } | ForEach-Object { $_.FullName }) | ForEach-Object { Join-Path $_ 'build\cloud' })
    $all = foreach ($w in $where) { if ([IO.Directory]::Exists($w)) { Get-ChildItem -LiteralPath $w -Recurse -File -Force -Filter '*.apk' -ErrorAction SilentlyContinue | Where-Object { $_.Length -ge $BIG -and -not (Test-Link $_) } } }
    foreach ($g in ($all | Group-Object Length | Where-Object { $_.Count -gt 1 })) {
        $seen = @{}   # one row for each file on the disk; a second name for the same file costs nothing
        foreach ($f in $g.Group) {
            try { $id = [FileId]::Of($f.FullName) } catch { continue }   # being written just now: next hour
            if (-not $seen.ContainsKey($id)) { $seen[$id] = $f }
        }
        if ($seen.Count -lt 2) { continue }
        foreach ($h in ($seen.Values | ForEach-Object { try { [pscustomobject]@{ Hash = (Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash; Path = $_.FullName; Length = $_.Length } } catch { } } | Group-Object Hash | Where-Object { $_.Count -gt 1 })) {
            [pscustomobject]@{ Bytes = [long]($h.Group[0].Length * ($h.Count - 1)); Paths = @($h.Group | ForEach-Object { $_.Path } | Sort-Object) }
        }
    }
}

# ---- removing ----
function Remove-OneFile([string]$path, [string]$root) {
    if ([string]::IsNullOrWhiteSpace($path) -or [string]::IsNullOrWhiteSpace($root)) { throw 'an empty path' }
    if ([IO.Path]::GetFullPath($path) -ne $path -or -not (Test-Inside $path $root)) { throw "not a full path inside $root" }
    $i = Get-Item -LiteralPath $path -Force
    if ($i.PSIsContainer -or (Test-Link $i)) { throw 'not a plain file' }
    if ($i.Extension.ToLowerInvariant() -in $SOUND) { throw 'a sound file' }
    [IO.File]::Delete($path)
}
function Remove-Planned($p) {
    # Looked at again right before it goes: the plan can be minutes old. Returns the bytes freed.
    if ($p.Kind -eq 'WORKTREE') {
        $run = Get-Running; if ($null -eq $run) { throw 'the running programs could not be listed' }
        $script:now = Get-Date
        $why = Test-Worktree $p.Path (Get-LiveTips) $run (Read-Queue)
        if ($why) { throw "changed since the plan: $why" }
        $proof = Get-Proof $p.Path; if ($null -eq $proof -and [IO.Directory]::Exists((Join-Path $p.Path 'build\cloud')) -and $null -eq (Read-Docs)) { throw 'the files in tasks could not be read' }
        foreach ($d in $proof) {
            $to = Join-Path (Join-Path $Temp 'kept-cloud-proof') (Split-Path $d -Leaf)
            if (Test-Path -LiteralPath $to) { continue }
            New-Item -ItemType Directory -Force (Split-Path $to) | Out-Null
            Copy-Item -LiteralPath $d -Destination $to -Recurse
            $n1 = (Get-ChildItem -LiteralPath $d -Recurse -File -Force | Measure-Object Length -Sum); $n2 = (Get-ChildItem -LiteralPath $to -Recurse -File -Force | Measure-Object Length -Sum)
            if ($n1.Count -ne $n2.Count -or $n1.Sum -ne $n2.Sum) { throw "a fetched run could not be copied out ($d)" }
        }
        foreach ($l in (Invoke-Git $p.Path @('--no-optional-locks', 'status', '--porcelain')).Out) {
            $m = Get-OldLink $p.Path $l; if ($m) { New-Item -ItemType Directory -Force (Join-Path $p.Path $m) | Out-Null }   # the empty folder git expects
        }
        $r = Invoke-Git $Repo @('-c', 'core.longpaths=true', 'worktree', 'remove', $p.Path)   # no --force, ever
        if (-not $r.Ok) { throw 'git would not remove it' }
        return $p.Bytes
    }
    $q = Read-Queue
    if ($null -eq $q) { throw 'the phone queue could not be read' }
    $k = Get-KeepHit $p.Path; if ($k) { throw "changed since the plan: $k" }
    if ($p.Kind -eq 'SCRATCH') {
        $script:now = Get-Date; $script:sessions = $null   # opened again meanwhile? the app's records are read anew
        $left = Get-Leftovers $p.Path
        $why = Test-Scratch $p.Path $left $q (Get-Running)
        if ($why) { throw "changed since the plan: $why" }
        $still = @($left.Files | ForEach-Object { $_.FullName })
        foreach ($f in $p.Files) { if ($still -notcontains $f) { throw "changed since the plan: $f" }; $h = [IO.File]::Open($f, 'Open', 'Read', 'None'); $h.Dispose() }
        foreach ($f in $p.Files) { Remove-OneFile $f $p.Root }
        return $p.Bytes   # the folders and all else stay
    }
    if ($p.Kind -in 'BUILD', 'CLOUD') {
        $files = if ([IO.Directory]::Exists($p.Path)) { @(Get-ChildItem -LiteralPath $p.Path -Recurse -File -Force) } else { @($p.Files | ForEach-Object { Get-Item -LiteralPath $_ -Force }) }
        if (@($files | Where-Object { $p.Files -notcontains $_.FullName }).Count) { throw 'changed since the plan: a new file in it' }
        $t = Test-Build $p.Path $files $p.Root $q $(if ($p.Kind -eq 'CLOUD') { Get-CloudHours $files } else { 24 })
        if (-not $t.Keep -and $p.Kind -eq 'CLOUD') { $t.Keep = Get-DocHit $p.Path }
        if ($t.Keep) { throw "changed since the plan: $($t.Keep)" }
    } elseif ($q.Contains($p.Path.Substring($p.Root.Length + 1).Split('\')[0].ToLowerInvariant())) { throw 'changed since the plan: a queue entry names it' }
    foreach ($f in $p.Files) {   # in use by anything? then none of it goes
        $h = [IO.File]::Open($f, 'Open', 'Read', 'None'); $h.Dispose()
    }
    foreach ($f in $p.Files) { Remove-OneFile $f $p.Root }
    if ([IO.Directory]::Exists($p.Path)) {   # only folders that are empty now; nothing is swept away with them
        foreach ($d in (@(Get-ChildItem -LiteralPath $p.Path -Recurse -Directory -Force | Sort-Object { $_.FullName.Length } -Descending | ForEach-Object { $_.FullName }) + $p.Path)) { [IO.Directory]::Delete($d, $false) }
    }
    $p.Bytes
}
function GB([double]$b) { '{0:N2} GB' -f ($b / 1GB) }
function Get-Free { if ($FreeGB -ge 0) { return $FreeGB }; [math]::Round((New-Object IO.DriveInfo ($Temp.Substring(0, 1))).AvailableFreeSpace / 1GB, 1) }

# ---- the run ----
if (-not (Test-Path -LiteralPath $Queue)) { [void]$script:errors.Add("no queue folder at $Queue") }
$lock = $null
try { if (Test-Path -LiteralPath $Queue) { $lock = [IO.File]::Open((Join-Path $Queue 'disk-care.lock'), 'OpenOrCreate', 'ReadWrite', 'None') } }
catch { Write-Output 'disk-care: another run is still going; nothing done.'; exit 0 }
try {
    $before = Get-Free
    $q = Read-Queue
    Find-Builds $Temp $false $q
    if (-not (Test-Inside $Scratch $Temp)) { Find-Builds $Scratch $true $q }
    Find-Cloud $q
    Find-Worktrees $q
    Find-Scratch $q
    Find-Results $q

    $out = New-Object System.Collections.ArrayList
    $mode = if ($Apply) { 'REMOVING' } else { 'DRY RUN, nothing removed' }
    [void]$out.Add("disk-care $($now.ToString('yyyy-MM-dd HH:mm:ss'))  $mode  C: free $before GB")
    if (@(Read-Keep) -notcontains '|read|') { [void]$script:errors.Add('the keep list (disk-care-keep.txt in the queue folder) could not be read: nothing is removed') }
    foreach ($e in $script:errors) { [void]$out.Add("CAREFUL  $e") }
    $freed = [double]0; $n = 0; $failed = 0
    foreach ($p in ($script:plan | Sort-Object Kind, @{ Expression = 'Bytes'; Descending = $true })) {
        $word = 'WOULD REMOVE'
        if ($Apply -and $p.Kind -eq 'CLOUD' -and -not $CloudLive) { $word = 'NOT LIVE YET' }
        elseif ($Apply) {
            try { $freed += Remove-Planned $p; $word = 'REMOVED'; $n++ } catch { $word = "LEFT ($($_.Exception.Message))"; $failed++ }
        }
        [void]$out.Add(('{0}  {1,-8}  {2,9}  {3}  <- {4}' -f $word, $p.Kind, (GB $p.Bytes), $p.Path, $p.Why))
        if ($p.Files.Count -gt 1 -and $p.Kind -ne 'WORKTREE') { foreach ($f in $p.Files) { [void]$out.Add("                 file  $f") } }
        elseif ($p.Kind -eq 'WORKTREE') { [void]$out.Add("                 $($p.Files.Count) files, by git worktree remove") }
    }
    foreach ($k in ($script:kept | Sort-Object Kind, @{ Expression = 'Bytes'; Descending = $true })) { [void]$out.Add(('KEEP          {0,-8}  {1,9}  {2}  <- {3}' -f $k.Kind, (GB $k.Bytes), $k.Path, $k.Why)) }
    foreach ($t in @(Find-Twice)) { [void]$out.Add(('TWICE         BUILD     {0,9}  the same app is stored {1} times: {2}' -f (GB $t.Bytes), $t.Paths.Count, ($t.Paths -join '  =  '))) }
    $logs = @(Find-Logs)
    if ($logs.Count) {
        $size = GB ([double]($logs | Measure-Object Length -Sum).Sum)
        if ($Apply -and @(Read-Keep) -contains '|read|') { [void]$out.Add("STORED SMALLER  $($logs.Count) logs of $size, nothing removed: $(GB (Compress-Logs $logs)) saved") }
        else { [void]$out.Add("WOULD STORE SMALLER  $($logs.Count) logs of $size, nothing removed") }
    }
    $after = Get-Free
    foreach ($g in ($script:plan | Group-Object Kind)) { [void]$out.Add(('TOTAL  {0,-8}  {1} items, {2}' -f $g.Name, $g.Count, (GB ($g.Group | Measure-Object Bytes -Sum).Sum))) }
    $sum = if ($Apply) { "freed $(GB $freed) in $n items" + $(if ($failed) { ", $failed left" } else { '' }) } else { "would free $(GB ([double]($script:plan | Measure-Object Bytes -Sum).Sum)) in $($script:plan.Count) items" }
    [void]$out.Add("$sum; C: free $after GB")
    if ($Report) { [IO.File]::WriteAllLines($Report, [string[]]$out) }
    $out
    if (Test-Path -LiteralPath $Queue) {
        if ($Apply) { [IO.File]::AppendAllText((Join-Path $Queue 'disk-care.log'), ((@($out | Where-Object { $_ -notlike 'KEEP*' -and $_ -notlike 'NOT LIVE*' }) -join "`r`n") + "`r`n")) }
        $warn = Join-Path $Queue 'DISK-UNDER-100GB.txt'
        if ($after -lt $WarnGB) {
            [IO.File]::WriteAllText($warn, "WARNING: C: has only $after GB free (the line is $WarnGB GB; normal is about 240 GB).`r`nChecked $((Get-Date).ToString('yyyy-MM-dd HH:mm:ss')) by tools\disk-care.ps1. This file goes away by itself once there is room.`r`nIt only removes what it can rebuild; the rest needs a person or the session it belongs to.`r`n")
        } elseif (Test-Path -LiteralPath $warn) { [IO.File]::Delete($warn) }
    }
} finally { if ($lock) { $lock.Dispose() } }
