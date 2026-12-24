<#
  phone-queue-add.ps1 - put a check into the overnight phone queue, and refuse loudly if it cannot run.

  The queue runner burns a slot (up to 30 minutes of the shared phone) on every entry. An entry whose APK was never
  downloaded (build\cloud\ empty, a wrong path) used to fail only after it had its turn. This checks first.

  Usage:
    .\tools\phone-queue-add.ps1 -Script <your entry .ps1> -Name <NN-worker-what> [-Device any|note9|tablet|fold] [-Apk <file> ...]

  Default is the shared bucket pending-any\ (12-09): any free device takes the oldest entry. Use -Device note9, tablet
  or fold only when the check needs that exact device (-Queue is the old name for -Device).

  It fails (exit 1, a plain message, nothing queued) when:
    - the script does not start with  param([string]$Out)
    - its first 15 lines carry neither  # PORTABLE  nor  # DEVICE: note9|fold|tablet  (owner rule 12-11: every device works round the clock;
      PORTABLE = label-driven taps, sha256 install guard, no fixed coordinates, runs on whatever device is free; DEVICE: = needs that one)
    - it says  # DEVICE: x  but is queued for a different device
    - an -Apk file is missing or under 1 MB (a half-finished download)
    - the script mentions an absolute .apk / .aab path (C:\... or D:\...) that does not exist right now
    - the script names a tools\phone.ps1 that does not exist
    - the queue folder has an entry of that name already
  Then it copies each -Apk to C:\Temp\phone-queue\apk\<entry name>\ (never D:, which is exFAT and hangs), points the
  script at that copy, and puts the script into the queue folder (pending-any by default; pending, pending-tablet or pending-fold with -Device).
#>
param(
    [Parameter(Mandatory)][string] $Script,
    [Parameter(Mandatory)][string] $Name,
    [Alias("Queue")][ValidateSet("any", "note9", "tablet", "fold")][string] $Device = "any",
    [string[]] $Apk = @(),
    [string] $QueueRoot = "C:\Temp\phone-queue"
)
$ErrorActionPreference = "Stop"
$problems = New-Object System.Collections.Generic.List[string]

if (-not (Test-Path -LiteralPath $Script)) { throw "queue refused: script not found: $Script" }
$text = Get-Content -LiteralPath $Script -Raw
$first = ($text -split "`r?`n" | Where-Object { $_.Trim() -ne "" -and $_.Trim() -notlike "#*" } | Select-Object -First 1)
if ($first -notmatch '^\s*param\(\s*\[string\]\s*\$Out\s*\)') { $problems.Add("first statement must be  param([string]`$Out)") }

# Owner rule 12-11: say where it may run. PORTABLE entries are taken by any free device; DEVICE: entries only by that one.
$head = @($text -split "`r?`n" | Select-Object -First 15)
$isPortable = [bool]($head | Where-Object { $_ -match '^\s*#\s*PORTABLE\b' })
$devTag = $head | ForEach-Object { if ($_ -match '^\s*#\s*DEVICE:\s*(note9|fold|tablet)\b') { $Matches[1] } } | Select-Object -First 1
if (-not $isPortable -and -not $devTag) { $problems.Add("add `# PORTABLE` (label-driven taps, sha256 install guard, no fixed coordinates: any free device may run it) or `# DEVICE: note9|fold|tablet` (performance floor, S Pen, thermal, hinge...) in the first 15 lines") }
if ($devTag -and $Device -ne 'any' -and $Device -ne $devTag) { $problems.Add("the script says # DEVICE: $devTag but is queued for $Device") }
foreach ($a in $Apk) {
    if ($a -match '^[Dd]:') { $problems.Add("APK is on D: (exFAT, hangs): copy it to C: first: $a") }
    if (-not (Test-Path -LiteralPath $a)) { $problems.Add("APK missing: $a (download it first: tools\cloud-build.ps1 fetch <run>)") }
    elseif ((Get-Item -LiteralPath $a).Length -lt 1MB) { $problems.Add("APK under 1 MB, a half download: $a") }
}
# Absolute paths the script itself uses.
foreach ($m in [regex]::Matches($text, '[A-Za-z]:\\[^"''\r\n<>|*?]+?\.(?:apk|aab)', 'IgnoreCase')) {
    if ($m.Value -notmatch '[\$%]' -and -not (Test-Path -LiteralPath $m.Value)) { $problems.Add("the script uses an APK that does not exist: $($m.Value)") }
}
foreach ($m in [regex]::Matches($text, '[A-Za-z]:\\[^"''\r\n<>|*?]+?\\tools\\phone\.ps1', 'IgnoreCase')) {
    if ($m.Value -notmatch '[\$%]' -and -not (Test-Path -LiteralPath $m.Value)) { $problems.Add("the script uses a phone.ps1 that does not exist: $($m.Value)") }
}

# A UI dump into a device file is stale-prone: when the dump fails, `cat` re-reads the previous screen (353d, 12-11), and the Fold/tablet delete
# guard refuses to clear it unless the name has TEST in it. Use `exec-out uiautomator dump /dev/tty`, or tools\phone-queue\lib\ui-lib.ps1.
foreach ($m in [regex]::Matches($text, 'uiautomator\s+dump\s+(?!/dev/tty)["'']?([^\s"'']+)')) {
    $dumpTo = $m.Groups[1].Value
    if ($dumpTo -notmatch '[\$`]' -and $dumpTo -cnotmatch 'TEST') { $problems.Add("a UI dump into the device file $dumpTo can re-read an old screen when a dump fails; dump over adb (exec-out uiautomator dump /dev/tty), use a TEST_ name, or dot-source tools\phone-queue\lib\ui-lib.ps1") }
}

$dir = Join-Path $QueueRoot @{ any = "pending-any"; note9 = "pending"; tablet = "pending-tablet"; fold = "pending-fold" }[$Device]
if (-not (Test-Path -LiteralPath $dir)) { $problems.Add("queue folder not found: $dir") }
$target = Join-Path $dir ($Name -replace '\.ps1$', '')
$target += ".ps1"
if (Test-Path -LiteralPath $target) { $problems.Add("an entry with that name is already queued: $target") }

if ($problems.Count -gt 0) {
    Write-Host "QUEUE REFUSED, nothing was queued:" -ForegroundColor Red
    $problems | ForEach-Object { Write-Host "  - $_" -ForegroundColor Red }
    exit 1
}
# Give every named APK a stable copy that no cache clean-up or worktree removal can take away before the entry runs
# (12-09: "APK missing" after the cloud cache evicted a build; C: was also full). It lives on D: when there is one.
$apkHome = if ($env:JOY_PHONE_QUEUE_APK) { $env:JOY_PHONE_QUEUE_APK } else { "C:\Temp\phone-queue\apk" }
$entryName = ($Name -replace '\.ps1$', '')
$out = $text
# A build the queue already holds is not stored again (12-24: 22 entries, 0.4 GB each): the new name is a second name (a hard link) for
# the same file. Each entry keeps its own path, and the space comes free when the last name goes.
function Find-SameBuild([string]$full, [string]$hash) {
    $size = (Get-Item -LiteralPath $full).Length
    if ([IO.Path]::GetPathRoot($full) -ne [IO.Path]::GetPathRoot($apkHome) -or -not (Test-Path -LiteralPath $apkHome)) { return $null }
    foreach ($f in (Get-ChildItem -LiteralPath $apkHome -Recurse -File -Force -Filter '*.apk')) {
        if ($f.Length -ne $size -or $f.FullName -eq $full) { continue }
        try { if ((Get-FileHash -LiteralPath $f.FullName -Algorithm SHA256).Hash.ToLower() -eq $hash) { return $f.FullName } } catch { }   # not readable just now: then it is copied
    }
    $null
}
foreach ($a in $Apk) {
    $full = (Resolve-Path -LiteralPath $a).Path
    if ($full.StartsWith($apkHome, [StringComparison]::OrdinalIgnoreCase)) { continue }   # already a stable copy
    $dir = Join-Path $apkHome $entryName
    New-Item -ItemType Directory -Force $dir | Out-Null
    $copy = Join-Path $dir (Split-Path $full -Leaf)
    $same = Find-SameBuild $full ((Get-FileHash -LiteralPath $full -Algorithm SHA256).Hash.ToLower())
    if (Test-Path -LiteralPath $copy) { Remove-Item -LiteralPath $copy -Force }   # never written over in place: that would change every name it has
    if ($same) { try { New-Item -ItemType HardLink -Path $copy -Target $same -ErrorAction Stop | Out-Null } catch { $same = $null } }
    if (-not $same) { Copy-Item -LiteralPath $full -Destination $copy -Force }
    # D: corrupted files (12-10): the copy must hash the same as the source, and a .apk must open as a zip with its manifest.
    $h1 = (Get-FileHash -LiteralPath $full -Algorithm SHA256).Hash.ToLower(); $h2 = (Get-FileHash -LiteralPath $copy -Algorithm SHA256).Hash.ToLower()
    if ($h1 -ne $h2) { Remove-Item -LiteralPath $copy -Force; Write-Host "QUEUE REFUSED, nothing was queued: the copy of $full does not match the original (bad disk?)" -ForegroundColor Red; exit 1 }
    if ($copy -match '\.apk$') {
        Add-Type -AssemblyName System.IO.Compression.FileSystem
        try { $zz = [System.IO.Compression.ZipFile]::OpenRead($copy); $okMan = [bool]($zz.Entries | Where-Object { $_.FullName -eq 'AndroidManifest.xml' }); $zz.Dispose() } catch { $okMan = $false }
        if (-not $okMan) { Remove-Item -LiteralPath $copy -Force; Write-Host "QUEUE REFUSED, nothing was queued: $full is not a valid APK (corrupt download?)" -ForegroundColor Red; exit 1 }
    }
    $h1 | Out-File -LiteralPath "$copy.sha256" -Encoding ascii   # the runner checks this again right before the entry installs it
    $out = $out.Replace($full, $copy)
    Write-Host "$(if ($same) { "already stored as $same, linked without using space:" } else { 'copied' }) $([math]::Round((Get-Item $copy).Length / 1MB, 1)) MB to $copy"
}
Set-Content -LiteralPath $target -Value $out -Encoding UTF8
# Tidy: stable APK copies of entries that are no longer queued and older than two days.
if (Test-Path $apkHome) {
    $queuedNow = @(Get-ChildItem (Join-Path $QueueRoot "pending*\*.ps1") -ErrorAction SilentlyContinue | ForEach-Object { $_.BaseName })
    Get-ChildItem $apkHome -Directory -ErrorAction SilentlyContinue |
        Where-Object { $queuedNow -notcontains $_.Name -and $_.LastWriteTime -lt (Get-Date).AddDays(-2) } |
        ForEach-Object { Remove-Item -Recurse -Force $_.FullName -ErrorAction SilentlyContinue }
}
Write-Host "queued: $target"
