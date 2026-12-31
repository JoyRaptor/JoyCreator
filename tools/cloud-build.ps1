# cloud-build.ps1 - build the app on GitHub's free runners instead of this PC (.github/workflows/build.yml).
#
# Usage (from your own worktree):
#   .\tools\cloud-build.ps1 start <ref> [variant]   ref = a PUSHED branch or commit; variant defaultDebug (default), playRelease,
#                                                   or defaultDebugTest (the debug APK plus its instrumented-test APK, for a real phone)
#   .\tools\cloud-build.ps1 wait  [runId]           polls every 90 s until the run ends (run it in the background)
#   .\tools\cloud-build.ps1 fetch [runId]           downloads the APK/AAB into build\cloud\<artifact>\ of this worktree
#                                                   (debug builds: only the changed parts, shared by all worktrees)
#   .\tools\cloud-build.ps1 sign  [aab]             release only: signs the bundle with the Play upload key, on this PC
#   .\tools\cloud-build.ps1 run   <ref> [variant]   start + wait + fetch in one go
#   .\tools\cloud-build.ps1 test  <ref> [suites]    runs tests on GitHub and prints a short summary (run it in the background);
#                                                   suites: all (default) or any of jb-core,jb-gl,jb-androidkit,jb-android,studio,joyfolder,joybot
#   .\tools\cloud-build.ps1 emulator <ref> <script> [phone|tablet|both|phone33|tablet33|phone2g] [apkRunId] [defaultDebug|playRelease|playBundle]
#                                                   playBundle: the Play build installed from its bundle's own pieces, as Google Play does it.
#                                                   EMU_OLD_RUN=<run> set before: that run's APK lies in apk-old/, signed with the same key (update check)
#                                                   (apkRunId: reuse the APK of an earlier emulator run, skipping the 6 minute build)
#                                                   builds the debug APK, boots cloud Android emulators (.github/workflows/emulator.yml),
#                                                   runs tools/cloud/emulator/scripts/<script>.sh on them, waits (run it in the background)
#                                                   and downloads screenshots and logs to build\cloud\emulator-<run>\<name>\
#   .\tools\cloud-build.ps1 runs  <branch>          the latest runs of a branch, with their numbers
#   .\tools\cloud-build.ps1 cancel <runId>          stops one run you started
#   .\tools\cloud-build.ps1 avatar-emu <ref> [tests] [fault] [device] [gpu] [msaa]
#                                                   builds <ref> and its androidTest, boots an Android emulator on GitHub and runs the Avatar Studio
#                                                   instrumented tests (.github/workflows/avatar-emulator.yml); waits, then fetches
#                                                   the pictures and logs into build\cloud\avatar-emulator-*\ (run it in the background).
#                                                   tests: all (default), draw, room, studio or a test class (its full name unless it is one of
#                                                   the avatar's; refused at once when that commit has no such class); fault: none, shift or rest; device: pixel_4
#                                                   (default) or pixel_tablet, add :landscape or :portrait to turn it (pixel_4:landscape).
#                                                   Exit code 0 = the tests passed.
#   .\tools\cloud-build.ps1 gradle-cache [clear]    lists the Gradle caches all cloud builds start from; clear deletes them (the next
#                                                   build fills them again). For a build that fails in seconds with "Could not find ....jar".
# A debug build or emulator APK of a commit that is already built (or building) is reused; CLOUD_BUILD_FRESH=1 forces one.
# runId defaults to the last run started from this worktree (build\cloud\last-run.json); "latest" = the newest run anyone started.
#
# Then:  .\tools\phone.ps1 install build\cloud\<artifact>\app-default-arm64-v8a-debug.apk   (under the phone lock)
#
# The GitHub login is the one `git push` already uses, read with `git credential fill`. It stays in memory:
# never printed, never written. Nothing is ever signed on GitHub; no key or password goes there.
# Signing reads JOY_KEYSTORE_PASSWORD / JOY_KEY_PASSWORD (and optional JOY_KEYSTORE_FILE / JOY_KEY_ALIAS) from
# the environment, else your worktree's (then the main folder's) git-ignored local.properties; jarsigner reads them by name (:env),
# so they never appear on a command line or in output.

param(
    [Parameter(Position = 0)] [string] $Cmd = "help",
    [Parameter(Position = 1, ValueFromRemainingArguments = $true)] [string[]] $Rest = @()
)

$ErrorActionPreference = "Stop"
$Repo = if ($env:CLOUD_BUILD_REPO) { $env:CLOUD_BUILD_REPO } else { "JoyRaptor/JoyCreator" }
$Workflow = "build.yml"
# The branch the workflow file is taken from; the BUILT ref is an input. CLOUD_BUILD_WORKFLOW_REF=<pushed branch>
# tries a changed workflow before it lands.
$WorkflowRef = if ($env:CLOUD_BUILD_WORKFLOW_REF) { $env:CLOUD_BUILD_WORKFLOW_REF } else { "joy-creator" }

$root = (& git rev-parse --show-toplevel 2>$null)
if (-not $root) { Write-Host "run this from inside a Joy Creator worktree"; exit 1 }
$outDir = Join-Path $root "build\cloud"
$stateFile = Join-Path $outDir "last-run.json"

Add-Type -AssemblyName System.Net.Http
Add-Type -AssemblyName System.IO.Compression.FileSystem
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

function Get-GitHubToken {
    # Never prompt (a hidden dialog would hang a background lane); never print the result.
    # git rejects a byte-order mark in front of "protocol=". A PowerShell pipe adds one, and so does
    # Process.StandardInput when the console's input encoding is UTF-8 (as in Claude's PowerShell tool); .NET
    # Framework has no StandardInputEncoding, and Process.Start writes that BOM at once (its writer auto-flushes).
    # So switch the console input encoding to BOM-free UTF-8 just for the start, then write plain bytes to the raw
    # stream and close that stream itself.
    $env:GCM_INTERACTIVE = "Never"
    $env:GIT_TERMINAL_PROMPT = "0"
    $psi = New-Object System.Diagnostics.ProcessStartInfo("git", "credential fill")
    $psi.UseShellExecute = $false
    $psi.RedirectStandardInput = $true
    $psi.RedirectStandardOutput = $true
    $psi.RedirectStandardError = $true
    $oldIn = $null
    try { $oldIn = [Console]::InputEncoding; [Console]::InputEncoding = New-Object System.Text.UTF8Encoding($false) } catch { }
    try { $p = [System.Diagnostics.Process]::Start($psi) }
    finally { if ($oldIn) { try { [Console]::InputEncoding = $oldIn } catch { } } }
    $req = [Text.Encoding]::ASCII.GetBytes("protocol=https`nhost=github.com`n`n")
    $raw = $p.StandardInput.BaseStream
    $raw.Write($req, 0, $req.Length)
    $raw.Flush()
    $raw.Close()
    $text = $p.StandardOutput.ReadToEnd()
    $why = $p.StandardError.ReadToEnd().Trim()
    $p.WaitForExit()
    foreach ($l in ($text -split "`r?`n")) { if ($l -like "password=*") { return $l.Substring(9) } }
    throw "no GitHub login found through git credential fill ($why)"
}

function New-Client([string] $token) {
    $h = New-Object System.Net.Http.HttpClientHandler
    $h.AllowAutoRedirect = $false   # artifact downloads redirect to storage that must NOT get our login
    $c = New-Object System.Net.Http.HttpClient($h)
    $c.Timeout = [TimeSpan]::FromMinutes(30)
    $c.DefaultRequestHeaders.UserAgent.ParseAdd("joycreator-cloud-build")
    if ($token) {
        $c.DefaultRequestHeaders.Accept.ParseAdd("application/vnd.github+json")
        $c.DefaultRequestHeaders.Add("X-GitHub-Api-Version", "2022-11-28")
        $c.DefaultRequestHeaders.Authorization = New-Object System.Net.Http.Headers.AuthenticationHeaderValue("Bearer", $token)
    }
    return $c
}

$script:api = $null
function Api([string] $method, [string] $path, $body = $null) {
    # 12-23: a line that drops for a minute ended the wait while the run went on: a read is asked again for up to ten minutes.
    # (A dispatch is not: it may have arrived, and would start a second run.)
    for ($n = 1; ; $n++) {
        try { return (Api-Once $method $path $body) }
        catch {
            # 12-25: all sessions share one allowance an hour. When it is used up nothing was done, a dispatch neither: go on when it is back.
            if ("$_" -match "rate limit exceeded") {
                $s = [Math]::Max(60, [Math]::Min(3700, $script:rateReset - [DateTimeOffset]::UtcNow.ToUnixTimeSeconds())) + (Get-Random -Maximum 120)
                Write-Host "$(Get-Date -Format 'HH:mm:ss') this hour's questions to GitHub are used up, asking again in $([Math]::Ceiling($s / 60)) minutes"
                Start-Sleep -Seconds $s
                $n = 0
                continue
            }
            if ($method -ne "GET") { throw }
            if ("$_" -match "GitHub answered 4" -or $n -ge 20) { throw }
            if ($n -eq 1) { Write-Host "no answer from GitHub, asking again" }
            Start-Sleep -Seconds 30
        }
    }
}
function Api-Once([string] $method, [string] $path, $body = $null) {
    if ($null -eq $script:api) { $script:api = New-Client (Get-GitHubToken) }
    $req = New-Object System.Net.Http.HttpRequestMessage((New-Object System.Net.Http.HttpMethod($method)), "https://api.github.com/repos/$Repo$path")
    if ($null -ne $body) {
        $json = $body | ConvertTo-Json -Depth 6 -Compress
        $req.Content = New-Object System.Net.Http.StringContent($json, [Text.Encoding]::UTF8, "application/json")
    }
    $res = $script:api.SendAsync($req).GetAwaiter().GetResult()
    if ([int]$res.StatusCode -ge 300 -and [int]$res.StatusCode -lt 400) { return $res }   # caller follows it
    $text = $res.Content.ReadAsStringAsync().GetAwaiter().GetResult()
    if (-not $res.IsSuccessStatusCode) {
        $back = $null
        if ($res.Headers.TryGetValues("X-RateLimit-Reset", [ref] $back)) { $script:rateReset = [long](@($back)[0]) } else { $script:rateReset = 0 }
        $short = if ($text.Length -gt 300) { $text.Substring(0, 300) } else { $text }
        throw "GitHub answered $([int]$res.StatusCode) to $method $path : $short"
    }
    if ($text) { return ($text | ConvertFrom-Json) }
}

function Save-State($o) {
    New-Item -ItemType Directory -Force $outDir | Out-Null
    ($o | ConvertTo-Json) | Set-Content -Encoding utf8 $stateFile
}
function Get-RunId {
    if ($Rest.Count -ge 1 -and $Rest[0] -match '^\d+$') { return $Rest[0] }
    if ($Rest.Count -ge 1 -and $Rest[0] -eq "latest") {   # the newest cloud build anyone started
        $r = (Api GET "/actions/workflows/$Workflow/runs?per_page=1").workflow_runs | Select-Object -First 1
        if (-not $r) { throw "no cloud builds yet" }
        Write-Host "latest run $($r.id): $($r.display_title)"
        return $r.id
    }
    if (Test-Path $stateFile) { return (Get-Content $stateFile -Raw | ConvertFrom-Json).run_id }
    throw "no run id given and no build\cloud\last-run.json here: start one first"
}

function Resolve-Pushed([string] $ref) {
    # The commit GitHub would build for this branch or full commit id, or "" if it is neither.
    if ($ref -match '^[0-9a-fA-F]{40}$') { return $ref.ToLower() }
    $lines = @(& git ls-remote origin "refs/heads/$ref")   # not piped to -First 1: that kills git and leaves exit code 255
    if ($lines) { return ($lines[0] -split "\s+")[0] }
    return ""
}

function Find-Artifact([string] $name) {
    # A copy GitHub still holds, with at least an hour left to fetch it.
    (Api GET "/actions/artifacts?name=$name&per_page=10").artifacts |
        Where-Object { -not $_.expired -and ([DateTime]$_.expires_at) -gt (Get-Date).AddHours(1) } | Select-Object -First 1
}

function Find-Build([string] $sha, [string] $variant) {
    # This commit's build if somebody already has it or is making it.
    $name = "joycreator-$variant-$($sha.Substring(0, 9))"
    $mark = Join-Path $cacheDir "$name\.complete"
    if (Test-Path $mark) { return @{ id = (Get-Content $mark -Raw | ConvertFrom-Json).run_id; how = "already built and on this PC" } }
    $a = Find-Artifact $name
    if ($a) { return @{ id = $a.workflow_run.id; how = "already built on GitHub" } }
    $run = (Api GET "/actions/workflows/$Workflow/runs?event=workflow_dispatch&per_page=40").workflow_runs |
        Where-Object { $_.status -ne "completed" -and "$($_.display_title)".StartsWith("build $variant @ $sha ") } |
        Select-Object -First 1
    if ($run) { return @{ id = $run.id; how = "already building for another session" } }
}

function Start-Build([string] $ref, [string] $variant, [string] $suites = "", [hashtable] $extra = $null) {
    if (-not $ref) { throw "usage: start <ref> [variant]" }
    if (-not $variant) { $variant = "defaultDebug" }
    # A commit: the runner's checkout can only fetch a FULL 40-character commit id, and only one that is on GitHub.
    if ($ref -match '^[0-9a-fA-F]{7,40}$' -and -not (& git rev-parse --verify --quiet "refs/remotes/origin/$ref" 2>$null)) {
        $full = (& git rev-parse --verify --quiet "$ref^{commit}" 2>$null)
        if (-not $full) { throw "commit $ref is not known in this worktree (typo, or fetch first)" }
        try { Api GET "/commits/$full" | Out-Null }
        catch { throw "commit $ref is not on GitHub yet: push the branch that has it, then start again" }
        if ($full -ne $ref) { Write-Host "commit $ref = $full" }
        $ref = $full
    }
    # The runner can only see what is on GitHub: warn if this branch has unpushed commits.
    $localSha = (& git rev-parse --verify --quiet "$ref^{commit}" 2>$null)
    $remoteSha = (& git rev-parse --verify --quiet "origin/$ref^{commit}" 2>$null)
    if ($localSha -and $remoteSha -and $localSha -ne $remoteSha) { & git merge-base --is-ancestor $localSha $remoteSha 2>$null }
    if ($localSha -and $remoteSha -and $localSha -ne $remoteSha -and $LASTEXITCODE -ne 0) {
        Write-Host "WARNING: your $ref is not the same as origin/$ref; the cloud builds origin's. Push first if you meant yours."
    }
    $rid = "cb-" + [Guid]::NewGuid().ToString("N").Substring(0, 8)
    $asked = $ref
    $debugApp = $null -eq $extra -and $variant -in @("defaultDebug", "defaultDebugTest")
    if ($debugApp) {
        $sha = Resolve-Pushed $ref
        if ($sha) {
            $ref = $sha   # build exactly this commit, and let the next session find this run by it
            if (-not $env:CLOUD_BUILD_FRESH) {
                $old = Find-Build $sha $variant
                if ($old) {
                    Save-State ([ordered]@{ run_id = $old.id; ref = $asked; variant = $variant; sha = $sha; started = (Get-Date).ToString("s") })
                    Write-Host "$($old.how) (run $($old.id), $variant @ $asked = $($sha.Substring(0, 9))). CLOUD_BUILD_FRESH=1 forces a new build."
                    return $old.id
                }
            }
        }
    }
    $inputs = @{ ref = $ref; variant = $variant; request_id = $rid }
    if ($debugApp) { $inputs.pack = "delta" }
    if ($variant -eq "tests") { $inputs.suites = $(if ($suites) { $suites } else { "all" }) }
    if ($null -ne $extra) { $inputs = @{ ref = $ref; request_id = $rid }; foreach ($k in $extra.Keys) { $inputs[$k] = $extra[$k] } }
    try { Api POST "/actions/workflows/$Workflow/dispatches" @{ ref = $WorkflowRef; inputs = $inputs } | Out-Null }
    catch {
        if (-not $inputs.ContainsKey("pack") -or "$_" -notmatch "422") { throw }
        $inputs.Remove("pack")   # a workflow older than the part-by-part download
        Api POST "/actions/workflows/$Workflow/dispatches" @{ ref = $WorkflowRef; inputs = $inputs } | Out-Null
    }
    # Find our run by the tag in its name (it takes a few seconds to appear).
    for ($i = 0; $i -lt 24; $i++) {
        Start-Sleep -Seconds 5
        $runs = Api GET "/actions/workflows/$Workflow/runs?event=workflow_dispatch&per_page=30"
        $run = $runs.workflow_runs | Where-Object { "$($_.display_title)".Contains("[$rid]") } | Select-Object -First 1
        if ($run) {
            Save-State ([ordered]@{ run_id = $run.id; ref = $ref; variant = $variant; request_id = $rid; url = $run.html_url; started = (Get-Date).ToString("s") })
            Write-Host "started run $($run.id): $(if ($null -ne $extra) { "$Workflow $(($extra.GetEnumerator() | Sort-Object Name | ForEach-Object { "$($_.Name)=$($_.Value)" }) -join ' ')" } else { $variant }) @ $ref"
            Write-Host "  $($run.html_url)"
            return $run.id
        }
    }
    throw "the build was requested but its run did not show up within 2 minutes; look at the Actions tab"
}

function Wait-Build([string] $id) {
    $last = ""
    while ($true) {
        # GitHub allows 5000 questions an hour for all sessions together (12-25: six waits asked every 30 s, the rest of the
        # sessions too, and every wait ended with "403 rate limit" while the runs went on). Ask less, and sit a refusal out.
        try { $r = Api GET "/actions/runs/$id" }
        catch {
            if ("$_" -notmatch "rate limit") { throw }
            Write-Host ("{0:HH:mm:ss} GitHub's hourly allowance is used up; the run goes on, asking again in 5 minutes" -f (Get-Date))
            Start-Sleep -Seconds 900
            continue
        }
        $now = "$($r.status)"
        if ($now -ne $last) { Write-Host ("{0:HH:mm:ss} run {1}: {2}" -f (Get-Date), $id, $now); $last = $now }
        if ($r.status -eq "completed") {
            $mins = [Math]::Round(([DateTime]$r.updated_at - [DateTime]$r.run_started_at).TotalMinutes, 1)
            Write-Host "finished: $($r.conclusion) after $mins min ($($r.html_url))"
            if ($r.conclusion -ne "success") {
                $jobs = Api GET "/actions/runs/$id/jobs"
                foreach ($j in $jobs.jobs) {
                    foreach ($s in $j.steps) { if ($s.conclusion -eq "failure") { Write-Host "  failed step: $($s.name)" } }
                }
                return $false
            }
            return $true
        }
        Start-Sleep -Seconds $(if ($r.status -eq "queued") { 90 } else { 45 })
    }
}

function Get-ArtifactZip($a, [string] $zip, [string] $dest) {
    # The whole artifact: used for everything but the debug app, and when the part-by-part fetch cannot be used.
    $plain = New-Client $null   # the storage link is pre-signed: no login goes with it
    # Big downloads get cut off ("connection was forcibly closed"), most of all when this PC's line is busy: keep
    # resuming where it stopped for as long as each try gets further; give up after 5 tries in a row that get nowhere.
    $done = $false
    $stuck = 0
    $try = 0
    $total = "{0:N0} MB" -f ($a.size_in_bytes / 1MB)
    while (-not $done -and $stuck -lt 5) {
        $try++
        $before = if (Test-Path $zip) { (Get-Item $zip).Length } else { 0 }
        try {
            $res = Api GET "/actions/artifacts/$($a.id)/zip"   # a fresh link each time: they expire after a minute
            if ($res -isnot [System.Net.Http.HttpResponseMessage]) { throw "GitHub did not hand out a download link" }
            $have = if (Test-Path $zip) { (Get-Item $zip).Length } else { 0 }
            $req = New-Object System.Net.Http.HttpRequestMessage([System.Net.Http.HttpMethod]::Get, $res.Headers.Location)
            if ($have -gt 0) { $req.Headers.Range = New-Object System.Net.Http.Headers.RangeHeaderValue([long]$have, $null) }
            $dl = $plain.SendAsync($req, [System.Net.Http.HttpCompletionOption]::ResponseHeadersRead).GetAwaiter().GetResult()
            if ([int]$dl.StatusCode -eq 416) { $done = $true; break }   # nothing left to send
            if (-not $dl.IsSuccessStatusCode) { throw "download answered $([int]$dl.StatusCode)" }
            $mode = if ([int]$dl.StatusCode -eq 206) { [IO.FileMode]::Append } else { [IO.FileMode]::Create }
            $in = $dl.Content.ReadAsStreamAsync().GetAwaiter().GetResult()
            $fs = New-Object IO.FileStream($zip, $mode)
            # Copy by hand so a silent stall (no bytes for 60 s) counts as a cut-off and resumes.
            $buf = New-Object byte[] (1MB)
            $next = $have + 25MB
            try {
                while ($true) {
                    $t = $in.ReadAsync($buf, 0, $buf.Length)
                    if (-not $t.Wait(60000)) { throw "no data for 60 s" }
                    if ($t.Result -le 0) { break }
                    $fs.Write($buf, 0, $t.Result)
                    if ($fs.Length -ge $next) { Write-Host ("  {0:N0} MB of {1}" -f ($fs.Length / 1MB), $total); $next += 25MB }
                }
            } finally { $fs.Dispose(); $in.Dispose() }
            $done = $true
        } catch {
            $after = if (Test-Path $zip) { (Get-Item $zip).Length } else { 0 }
            if ($after -gt $before) { $stuck = 0 } else { $stuck++ }
            Write-Host ("download cut off at {0:N0} of {1} (try {2}), resuming: {3}" -f ($after / 1MB), $total, $try, $_.Exception.GetBaseException().Message)
            Start-Sleep -Seconds (5 + 5 * $stuck)
        }
    }
    if (-not $done) { throw "download got nowhere 5 times in a row; run fetch again later to resume" }
    if (Test-Path $dest) { Remove-Item -Recurse -Force $dest }
    try { [IO.Compression.ZipFile]::ExtractToDirectory($zip, $dest) }
    catch { Remove-Item $zip -ErrorAction SilentlyContinue; throw "the download was damaged and is deleted; run fetch again" }
    Remove-Item $zip
}

# One copy of each debug build for the whole PC: no commit is downloaded twice, and the parts a new build shares with
# an old one (papers, native libraries, assets: most of it) are copied from disk instead of downloaded.
# Lives on D: when there is one (12-09: C: filled up and everything stopped); JOY_CLOUD_CACHE overrides.
$cacheDir = if ($env:JOY_CLOUD_CACHE) { $env:JOY_CLOUD_CACHE } else { "C:\Temp\jc-cloud-cache" }   # not D: (exFAT on removable media: fetches and apksigner hang there)

# Builds that a queued phone check still points at must never be evicted (12-09: "APK missing" after an eviction).
function Get-QueuedApkText {
    $root = if ($env:JOY_PHONE_QUEUE) { $env:JOY_PHONE_QUEUE } else { "C:\Temp\phone-queue" }
    $text = ""
    foreach ($f in @(Get-ChildItem (Join-Path $root "pending*\*.ps1") -ErrorAction SilentlyContinue)) {
        $text += (Get-Content -LiteralPath $f.FullName -Raw -ErrorAction SilentlyContinue) + "`n"
    }
    return $text
}

function Find-CachedByRun([string] $id) {
    foreach ($m in Get-ChildItem (Join-Path $cacheDir "*\.complete") -Force -ErrorAction SilentlyContinue) {
        $o = Get-Content $m.FullName -Raw | ConvertFrom-Json
        if ("$($o.run_id)" -eq "$id") { return $m.Directory.Name }
    }
}

function Get-BaseApks {
    # Any debug APK already on this PC will do as a source of unchanged parts; the newest few share the most.
    $found = @(Get-ChildItem (Join-Path $cacheDir "*\app-default-arm64-v8a-debug.apk") -ErrorAction SilentlyContinue)
    if (-not $found) {   # first use on this PC: look through the worktrees (takes a few seconds)
        $places = @()
        foreach ($l in (& git worktree list --porcelain)) {
            if ($l -like "worktree *") {
                $w = $l.Substring(9)
                $places += "$w\build\cloud\*\app-default-arm64-v8a-debug.apk"
                $places += "$w\app\build\outputs\apk\default\debug\app-default-arm64-v8a-debug.apk"
            }
        }
        $found = @(Get-ChildItem $places -ErrorAction SilentlyContinue)
    }
    @($found | Sort-Object LastWriteTime -Descending | Select-Object -First 4 | ForEach-Object { $_.FullName })
}

function Get-CachedDebug([string] $id, $a) {
    # Returns the cache folder holding this build, fetching it first if no session on this PC has it yet.
    New-Item -ItemType Directory -Force $cacheDir | Out-Null
    $final = Join-Path $cacheDir $a.name
    $mark = Join-Path $final ".complete"
    $lock = $null
    $said = $false
    while (-not $lock) {   # one download per build; the lock goes away by itself if that process dies
        try { $lock = [IO.File]::Open("$final.lock", "OpenOrCreate", "ReadWrite", "None") }
        catch {
            if (-not $said) { Write-Host "another session is fetching this same build: waiting for it"; $said = $true }
            Start-Sleep -Seconds 5
        }
    }
    try {
        if ((Test-Path $mark) -and (-not $env:CLOUD_BUILD_FRESH -or (Get-Content $mark -Raw | ConvertFrom-Json).artifact -eq $a.id)) {
            Write-Host "already on this PC: nothing to download"
            return $final
        }
        $tmp = "$final.tmp"
        $whole = $true
        $helper = Join-Path $PSScriptRoot "cloud\apk_delta.py"
        if ((Test-Path $helper) -and (Get-Command python -ErrorAction SilentlyContinue)) {
            $bases = @(Get-BaseApks)   # @(): a single path must not become a string, or @bases splats its letters
            $env:JC_GH_TOKEN = Get-GitHubToken
            try { & python -I -B $helper $Repo $a.id $tmp @bases | Out-Host; $code = $LASTEXITCODE }
            finally { Remove-Item Env:JC_GH_TOKEN }
            if ($code -eq 0) { $whole = $false }
            elseif ($code -ne 3) { throw "the download stopped; run fetch again and it carries on where it was" }
        }
        if ($whole) {
            Get-ArtifactZip $a "$final.zip" $tmp
            Remove-Item (Join-Path $tmp "*.map") -ErrorAction SilentlyContinue
        }
        # Listed first, then signed: apksigner rewrites each file, and a live listing would meet it again (12-09: it looped)
        @(Get-ChildItem $tmp -Filter *debug*.apk) | ForEach-Object { Resign-Debug $_.FullName }
        (@{ run_id = $id; artifact = $a.id } | ConvertTo-Json) | Set-Content -Encoding utf8 (Join-Path $tmp ".complete")
        if (Test-Path $final) { Remove-Item -Recurse -Force $final }
        Move-Item $tmp $final
        # Keep the newest three builds (about 1 GB), plus any a queued phone check names.
        $queued = Get-QueuedApkText
        Get-ChildItem $cacheDir -Directory -Filter "joycreator-*" | Where-Object { $_.Name -notlike "*.tmp" } |
            Sort-Object LastWriteTime -Descending | Select-Object -Skip 3 |
            Where-Object { -not $queued.Contains($_.Name) } |
            ForEach-Object { Remove-Item -Recurse -Force $_.FullName -ErrorAction SilentlyContinue }
        Get-ChildItem $cacheDir -Filter "*.tmp" | Where-Object { $_.LastWriteTime -lt (Get-Date).AddDays(-1) } |
            ForEach-Object { Remove-Item -Recurse -Force $_.FullName -ErrorAction SilentlyContinue }
        return $final
    } finally { $lock.Dispose() }
}

function Get-Build([string] $id, $art = $null, [string] $root = "") {
    if ($art) { $a = $art }
    else {
        $arts = Api GET "/actions/runs/$id/artifacts"
        $a = $arts.artifacts | Select-Object -First 1
        if (-not $a) { $name = Find-CachedByRun $id; if ($name) { $a = @{ name = $name; id = 0 } } }
    }
    if (-not $a) { throw "run $id has no artifact (did it succeed? artifacts are kept 3 days)" }
    if (-not $root) { $root = $outDir }
    New-Item -ItemType Directory -Force $root | Out-Null
    $dest = Join-Path $root $a.name
    $started = Get-Date
    $isDebugApp = $a.name -match '^joycreator-defaultDebug(Test)?-'
    if ($isDebugApp) {
        $from = Get-CachedDebug $id $a
        if (Test-Path $dest) { Remove-Item -Recurse -Force $dest }
        New-Item -ItemType Directory -Force $dest | Out-Null
        Get-ChildItem $from -File | Where-Object { $_.Name -ne ".complete" -and $_.Extension -ne ".idsig" } |
            Copy-Item -Destination $dest
    } else {
        Get-ArtifactZip $a (Join-Path $root "$($a.name).zip") $dest
    }
    Write-Host ("fetch took {0:N0} s" -f ((Get-Date) - $started).TotalSeconds)
    # Each app download is ~180 MB and they piled up to 50 GB across worktrees (12-05: disk full). Keep only the
    # newest download's app files; older ones are rebuildable from their commit. Screenshots and logs stay.
    Get-ChildItem $root -Directory | Where-Object { $_.FullName -ne $dest } | ForEach-Object {
        Get-ChildItem $_.FullName -Recurse -File -Include *.apk, *.aab, *.idsig -ErrorAction SilentlyContinue |
            Remove-Item -Force -ErrorAction SilentlyContinue
    }
    Write-Host "fetched $($a.name) into build\cloud\$($a.name):"
    Get-ChildItem $dest | ForEach-Object { Write-Host ("  {0}  {1:N1} MB" -f $_.Name, ($_.Length / 1MB)) }
    $apk = Get-ChildItem $dest -Filter *.apk | Select-Object -First 1
    # The debug app was re-signed in the cache; anything else with a debug APK is re-signed here.
    if (-not $isDebugApp) { @(Get-ChildItem $dest -Filter *debug*.apk) | ForEach-Object { Resign-Debug $_.FullName } }
    if ($apk) { Write-Host "install: .\tools\phone.ps1 install build\cloud\$($a.name)\$($apk.Name)" }
    $aab = Get-ChildItem $dest -Filter *.aab | Select-Object -First 1
    if ($aab) { Write-Host "unsigned bundle; sign it here: .\tools\cloud-build.ps1 sign build\cloud\$($a.name)\$($aab.Name)" }
    $res = Join-Path $dest "RESULT.txt"
    if (Test-Path $res) {   # an emulator run: its verdict, the drawing table, where the pictures are
        Write-Host ""
        Get-Content $res | ForEach-Object { Write-Host "  $_" }
        foreach ($t in "pictures\draw\parity.txt", "pictures\studio\studio.txt") {
            $par = Join-Path $dest $t
            if (Test-Path $par) { Get-Content $par | ForEach-Object { Write-Host "  $_" } }
        }
        Get-Content (Join-Path $dest "instrument.txt") -ErrorAction SilentlyContinue | Where-Object { $_ -match '^(OK|FAILURES|Tests run)' } | ForEach-Object { Write-Host "  $_" }
        Write-Host "  pictures: build\cloud\$($a.name)\pictures\ ; logs: instrument.txt, avatar-log.txt, logcat.txt"
    }
    . (Join-Path $PSScriptRoot "cloud\class-lines.ps1")
    Get-MachineLine $dest | ForEach-Object { Write-Host "  $_" }   # an emulator run: which kind of machine it got
    $sum = Join-Path $dest "tests-summary.md"
    if (Test-Path $sum) {
        $lines = @(Get-Content $sum -Encoding UTF8)
        Write-Host ""
        $lines | ForEach-Object { Write-Host $_ }
        # The failing tests once more, last, so a lane reading only the end of a long output still sees each one.
        # What was left out has its own heading and count: it is not a failure.
        . (Join-Path $PSScriptRoot "cloud\tests-summary.ps1")
        Write-Host ""
        Get-TestsEnd $lines | ForEach-Object { Write-Host $_ }
        $junit = Join-Path $dest "junit"
        if (Test-Path $junit) { Write-Host "the failing tests' JUnit XML: build\cloud\$($a.name)\junit\" }
    }
}

function Resign-Debug([string] $apk) {
    # Each GitHub runner makes its own throwaway debug key, and Android refuses to update an app signed with a
    # different key (the only way round is an uninstall, which wipes the owner's projects: never). So a debug APK
    # is re-signed here with this PC's debug key, the one every local build uses. Nothing goes to GitHub.
    $ks = if ($env:ANDROID_USER_HOME) { Join-Path $env:ANDROID_USER_HOME "debug.keystore" } else { Join-Path $env:USERPROFILE ".android\debug.keystore" }
    if (-not (Test-Path $ks)) { Write-Host "no debug key on this PC: this APK keeps GitHub's key and will not update an installed copy"; return }
    $bt = Get-ChildItem (Join-Path $env:LOCALAPPDATA "Android\Sdk\build-tools") -Directory |
        Sort-Object { [version](($_.Name -replace '[^0-9.].*$', '') + ".0.0" -replace '^(\d+\.\d+\.\d+).*$', '$1') } | Select-Object -Last 1
    $signer = Join-Path $bt.FullName "apksigner.bat"
    # The standard Android debug key and its well-known password "android": not a secret.
    & $signer sign --ks $ks --ks-pass pass:android --ks-key-alias androiddebugkey --key-pass pass:android $apk | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "re-signing the debug APK failed" }
    Write-Host "re-signed with this PC's debug key, so it installs over the existing app (no uninstall)"
}

function Find-Tool([string] $exe) {
    $c = @()
    if ($env:JAVA_HOME) { $c += (Join-Path $env:JAVA_HOME "bin\$exe") }
    $c += "C:\Program Files\Android\Android Studio\jbr\bin\$exe"
    foreach ($p in $c) { if (Test-Path $p) { return $p } }
    $g = Get-Command $exe -ErrorAction SilentlyContinue
    if ($g) { return $g.Source }
    throw "$exe not found (set JAVA_HOME to a JDK 17)"
}

function Sign-Bundle([string] $aab) {
    if (-not $aab) {
        $aab = Get-ChildItem $outDir -Recurse -Filter *.aab -ErrorAction SilentlyContinue |
            Where-Object { $_.Name -notlike "*-signed.aab" } | Sort-Object LastWriteTime | Select-Object -Last 1 -ExpandProperty FullName
    }
    if (-not $aab -or -not (Test-Path $aab)) { throw "no .aab to sign: fetch a playRelease build first" }
    # Settings: environment first, else this worktree's git-ignored local.properties, else the main folder's (the
    # same order the Gradle build uses). Kept in this process's environment only, where jarsigner reads them by name.
    $mainLp = Join-Path (Split-Path (& git rev-parse --path-format=absolute --git-common-dir)) "local.properties"
    $lp = @{}
    foreach ($file in @($mainLp, (Join-Path $root "local.properties"))) {   # later file wins: this worktree's
        if (Test-Path $file) {
            foreach ($l in Get-Content $file) { if ($l -match '^\s*([A-Z_]+)\s*=\s*(.*)$') { $lp[$Matches[1]] = $Matches[2].Trim() } }
        }
    }
    foreach ($k in "KEYSTORE_FILE", "KEYSTORE_PASSWORD", "KEY_ALIAS", "KEY_PASSWORD") {
        $e = "JOY_$k"
        if (-not [Environment]::GetEnvironmentVariable($e) -and $lp.ContainsKey($k)) { [Environment]::SetEnvironmentVariable($e, $lp[$k], "Process") }
    }
    if (-not $env:JOY_KEYSTORE_FILE) { $env:JOY_KEYSTORE_FILE = "D:\JoyCreator-keys\joycreator-upload.jks" }
    if (-not $env:JOY_KEY_ALIAS) { $env:JOY_KEY_ALIAS = "upload" }
    if (-not $env:JOY_KEY_PASSWORD) { $env:JOY_KEY_PASSWORD = $env:JOY_KEYSTORE_PASSWORD }
    if (-not (Test-Path $env:JOY_KEYSTORE_FILE)) { throw "upload key not found (see tasks/launch/PLAY_UPLOAD_KEY.md)" }
    if (-not $env:JOY_KEYSTORE_PASSWORD) { throw "set JOY_KEYSTORE_PASSWORD (or KEYSTORE_PASSWORD in this worktree's local.properties)" }
    $signed = $aab -replace '\.aab$', '-signed.aab'
    $js = Find-Tool "jarsigner.exe"
    & $js -keystore $env:JOY_KEYSTORE_FILE -storepass:env JOY_KEYSTORE_PASSWORD -keypass:env JOY_KEY_PASSWORD `
        -sigalg SHA256withRSA -digestalg SHA-256 -signedjar $signed $aab $env:JOY_KEY_ALIAS | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "jarsigner failed (wrong password or alias?)" }
    & $js -verify $signed | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "the signed bundle did not verify" }
    Write-Host ("signed: {0} ({1:N1} MB); upload this one to Play" -f $signed, ((Get-Item $signed).Length / 1MB))
}

function Start-Emulator([string] $ref, [string] $script, [string] $profiles, [string] $apkRun = "", [string] $variant = "") {
    if (-not $ref -or -not $script) { throw "usage: emulator <ref> <script> [phone|tablet|both|phone33]" }
    if (-not $profiles) { $profiles = "phone" }
    if ($profiles -notin @("phone", "tablet", "both", "phone33", "tablet33", "phonelow", "phone2g")) { throw "profiles: phone, tablet, both, phonelow or phone2g (small memory) or phone33 (Android 13)" }
    $rid = "em-" + [Guid]::NewGuid().ToString("N").Substring(0, 8)
    $wf = "emulator.yml"
    if (-not $variant) { $variant = "defaultDebug" }
    if ($variant -notin @("defaultDebug", "playRelease", "playBundle")) { throw "variant: defaultDebug, playRelease or playBundle" }
    $tag = if ($variant -eq "playRelease") { "-play" } elseif ($variant -eq "playBundle") { "-bundle" } else { "" }
    if (-not $apkRun -and -not $env:CLOUD_BUILD_FRESH) {
        $sha = Resolve-Pushed $ref
        if ($sha) {
            $a = Find-Artifact "emu-apk-$($sha.Substring(0, 9))$tag"
            if ($a) {
                $apkRun = "$($a.workflow_run.id)"
                Write-Host "this commit's emulator APK exists (run $apkRun): no build needed"
                $ref = $sha
            }
        }
    }
    Api POST "/actions/workflows/$wf/dispatches" @{ ref = $WorkflowRef; inputs = @{ ref = $ref; script = $script; profiles = $profiles; apk_run = $apkRun; request_id = $rid; variant = $variant; old_run = "$env:EMU_OLD_RUN" } } | Out-Null
    for ($i = 0; $i -lt 24; $i++) {
        Start-Sleep -Seconds 5
        $runs = Api GET "/actions/workflows/$wf/runs?event=workflow_dispatch&per_page=30"
        $run = $runs.workflow_runs | Where-Object { "$($_.display_title)".Contains("[$rid]") } | Select-Object -First 1
        if ($run) {
            Save-State ([ordered]@{ run_id = $run.id; ref = $ref; variant = "emulator $script $profiles"; request_id = $rid; url = $run.html_url; started = (Get-Date).ToString("s") })
            Write-Host "started emulator run $($run.id): $script ($profiles) @ $ref"
            Write-Host "  $($run.html_url)"
            return $run.id
        }
    }
    throw "the emulator run was requested but did not show up within 2 minutes; look at the Actions tab"
}

function Get-EmulatorResults([string] $id) {
    # Per-job times, then every "emulator-*" artifact into build\cloud\emulator-<run>\<name>\ (resumes if cut off).
    $jobs = Api GET "/actions/runs/$id/jobs"
    foreach ($j in $jobs.jobs) {
        if ($j.started_at -and $j.completed_at) {
            $m = [Math]::Round(([DateTime]$j.completed_at - [DateTime]$j.started_at).TotalMinutes, 1)
            Write-Host ("  job {0}: {1}, {2} min" -f $j.name, $j.conclusion, $m)
        }
    }
    $arts = (Api GET "/actions/runs/$id/artifacts").artifacts | Where-Object { $_.name -like "emulator-*" }
    if (-not $arts) { Write-Host "no emulator artifacts (did a job reach the upload step?)"; return }
    $root = Join-Path $outDir "emulator-$id"
    foreach ($a in $arts) { Get-Build $id $a $root }
    Write-Host "screenshots and logs: build\cloud\emulator-$id\"
}

# Exit code (12-10): 0 = the command succeeded, non-zero = it failed. Never a stale $LASTEXITCODE: the git calls in Start-Build
# (merge-base --is-ancestor, rev-parse --verify) leave 1 behind, and a caller that read it after a green run saw 'exit 1'.
try {
switch ($Cmd) {
    "start" { Start-Build $Rest[0] $(if ($Rest.Count -ge 2) { $Rest[1] } else { "" }) | Out-Null }
    "wait"  {
        $id = Get-RunId
        $ok = Wait-Build $id
        # A tests run has nothing to install, only its summary: fetch and print it here too, pass or fail.
        if ("$((Api GET "/actions/runs/$id").display_title)" -like "build tests @*") {
            try { Get-Build $id } catch { Write-Host "no summary to fetch: $($_.Exception.Message)" }
        }
        if (-not $ok) { exit 1 }
    }
    "fetch" { Get-Build (Get-RunId) }
    "sign"  { Sign-Bundle $(if ($Rest.Count -ge 1) { $Rest[0] } else { "" }) }
    "run" {
        $id = Start-Build $Rest[0] $(if ($Rest.Count -ge 2) { $Rest[1] } else { "" })
        if (-not (Wait-Build $id)) { exit 1 }
        Get-Build $id
    }
    "test" {
        # A failed suite still uploads its summary, so fetch it either way; the exit code says whether all passed.
        $id = Start-Build $Rest[0] "tests" $(if ($Rest.Count -ge 2) { ($Rest[1..($Rest.Count - 1)] -join ",") } else { "all" })
        $ok = Wait-Build $id
        try { Get-Build $id } catch { Write-Host "no summary to fetch: $($_.Exception.Message)" }
        if (-not $ok) { exit 1 }
    }
    "emulator" {
        $id = Start-Emulator $Rest[0] $Rest[1] $(if ($Rest.Count -ge 3) { $Rest[2] } else { "" }) $(if ($Rest.Count -ge 4) { $Rest[3] } else { "" }) $(if ($Rest.Count -ge 5) { $Rest[4] } else { "" })
        $ok = Wait-Build $id
        try { Get-EmulatorResults $id } catch { Write-Host "no results to fetch: $($_.Exception.Message)" }
        if (-not $ok) { exit 1 }
    }
    "emu-fetch" {
        # The screenshots and logs of an emulator run that was started earlier (or whose wait was cut off).
        Get-EmulatorResults (Get-RunId)
    }
    "avatar-emu" {
        $script:Workflow = "avatar-emulator.yml"
        $x = @{ tests = $(if ($Rest.Count -ge 2) { $Rest[1] } else { "all" }); fault = $(if ($Rest.Count -ge 3) { $Rest[2] } else { "none" }) }
        if ($Rest.Count -ge 4) {
            $dev = $Rest[3] -split ':'
            if ($dev[0]) { $x.device = $dev[0] }
            if ($dev.Count -ge 2) { $x.orientation = $dev[1] }
        }
        if ($Rest.Count -ge 5) { $x.gpu = $Rest[4] }
        if ($Rest.Count -ge 6) { $x.msaa = $Rest[5] }
        if ($env:CLOUD_EMU_API) { $x.api = $env:CLOUD_EMU_API }   # another Android than 11, e.g. 34 (with gpu swiftshader)
        # a run number instead of a branch: takes up the wait for a run that was started before
        $id = if ("$($Rest[0])" -match '^\d{9,}$') { $Rest[0] } else {
            . (Join-Path $PSScriptRoot "cloud\emu-classes.ps1")
            Assert-EmuClasses $Rest[0] $x.tests      # a wrong name costs seconds here, an hour there
            Start-Build $Rest[0] "" "" $x
        }
        $ok = Wait-Build $id
        # "all" runs as eight shards, one artifact each (avatar-emulator-<sha>-none-shardN): fetch every one
        $got = @()   # what this run brought: older runs lie beside it
        try {
            $arts = @((Api GET "/actions/runs/$id/artifacts").artifacts)
            if ($arts.Count -eq 0) { Get-Build $id } else { foreach ($a in $arts) { Get-Build $id $a; $got += $a.name } }
        } catch { Write-Host "no pictures to fetch: $($_.Exception.Message)" }
        . (Join-Path $PSScriptRoot "cloud\class-lines.ps1")
        Get-FetchedClassLines $outDir $got | ForEach-Object { Write-Host "  $_" }
        Get-CountLine $outDir $got | ForEach-Object { Write-Host "  $_" }
        if (-not $ok) { exit 1 }
    }
    "logs" {
        # The log of every failed job of a run (default: the last run started here), saved to build\cloud\logs-<run>-<job>.txt,
        # with its last lines and every error line printed. The storage link the API redirects to gets no login.
        $id = if ($Rest.Count -ge 1) { $Rest[0] } else { Get-RunId }
        $jobs = Api GET "/actions/runs/$id/jobs"
        foreach ($j in @($jobs.jobs | Where-Object { $_.conclusion -eq "failure" })) {
            $res = Api GET "/actions/jobs/$($j.id)/logs"
            $url = if ($res -is [System.Net.Http.HttpResponseMessage]) { $res.Headers.Location } else { $null }
            if (-not $url) { Write-Host "job $($j.name): no log link"; continue }
            $plain = New-Client $null
            $text = $plain.GetStringAsync($url).GetAwaiter().GetResult()
            $file = Join-Path $outDir ("logs-$id-" + ($j.name -replace '[^A-Za-z0-9]+', '-') + ".txt")
            [IO.File]::WriteAllText($file, $text)
            $lines = $text -split "`n"
            Write-Host "== job $($j.name): $($lines.Count) lines in $file"
            $lines | Where-Object { $_ -match '(?i)\berror\b|FAILED|What went wrong|Exception' } | Select-Object -First 40 | ForEach-Object { Write-Host "  ! $_" }
            $lines | Select-Object -Last 40 | ForEach-Object { Write-Host "  $_" }
        }
    }
    "runs" {
        # The latest runs of one branch, with their numbers: a start whose answer got lost may have started all the same.
        if ($Rest.Count -lt 1) { throw "runs needs a branch" }
        foreach ($r in (Api GET "/actions/runs?branch=$([Uri]::EscapeDataString($Rest[0]))&per_page=12").workflow_runs) {
            Write-Host ("{0}  {1,-11} {2,-9} {3}  {4}" -f $r.id, $r.status, $r.conclusion, $r.created_at, $r.display_title)
        }
    }
    "cancel" {
        # Stops one run YOU started; its number must be given (never "the last one", which may be somebody else's).
        if ($Rest.Count -lt 1 -or $Rest[0] -notmatch '^\d+$') { throw "cancel needs the run's number" }
        Api "POST" "/actions/runs/$($Rest[0])/cancel" | Out-Null
        Write-Host "asked to stop run $($Rest[0])"
    }
    "gradle-cache" {
        # Only the home entries: they hold what Gradle remembers of the servers. The libraries themselves are kept apart and stay.
        # CLOUD_BUILD_CACHE_REF=refs/heads/<branch> looks at one branch only.
        $all = @(); $page = 1
        do {
            $got = @((Api GET "/actions/caches?per_page=100&page=$page$(if ($env:CLOUD_BUILD_CACHE_REF) { "&ref=$($env:CLOUD_BUILD_CACHE_REF)" })").actions_caches)
            $all += $got; $page++
        } while ($got.Count -eq 100)
        $homes = @($all | Where-Object { $_.key -like "*gradle-home-v1*" })
        foreach ($k in $homes) { Write-Host ("{0}  {1,5:N0} MB  {2}  {3}" -f $k.created_at, ($k.size_in_bytes / 1MB), $k.ref, $k.key) }
        Write-Host "$($homes.Count) Gradle home entries, of $($all.Count) caches ($([math]::Round((($all | Measure-Object size_in_bytes -Sum).Sum) / 1GB, 1)) GB)"
        if ($Rest.Count -ge 1 -and $Rest[0] -eq "clear") {
            foreach ($k in $homes) { Api DELETE "/actions/caches/$($k.id)" | Out-Null }
            Write-Host "deleted $($homes.Count)"
        }
    }
    "motion-emu" {
        # The Studio motion/order instrumented tests (.github/workflows/stu7-motion-emulator.yml): tests all, order, layer,
        # footage, ...; fault none or one the workflow lists; device pixel_4 or pixel_tablet.
        $script:Workflow = "stu7-motion-emulator.yml"
        $x = @{ tests = $(if ($Rest.Count -ge 2) { $Rest[1] } else { "all" }); fault = $(if ($Rest.Count -ge 3) { $Rest[2] } else { "none" }) }
        if ($Rest.Count -ge 4) { $x.device = $Rest[3] }
        if ($x.tests -match ",") { throw "one name at a time: a list would run every test" }
        $id = Start-Build $Rest[0] "" "" $x
        $ok = Wait-Build $id
        $got = @()   # what this run brought: older runs lie beside it
        try {
            $arts = @((Api GET "/actions/runs/$id/artifacts").artifacts)
            if ($arts.Count -eq 0) { Get-Build $id } else { foreach ($a in $arts) { Get-Build $id $a; $got += $a.name } }
        } catch { Write-Host "no pictures to fetch: $($_.Exception.Message)" }
        . (Join-Path $PSScriptRoot "cloud\class-lines.ps1")
        Get-FetchedClassLines $outDir $got | ForEach-Object { Write-Host "  $_" }
        if (-not $ok) { exit 1 }
    }
    default { Get-Content $PSCommandPath -TotalCount 29 | ForEach-Object { $_ -replace '^# ?', '' } }
}
} catch {
    Write-Host "ERROR: $($_.Exception.Message)"
    exit 1
}
exit 0
