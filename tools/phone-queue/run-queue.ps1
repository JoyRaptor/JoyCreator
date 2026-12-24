# run-queue.ps1 - works through queued Note 9 test scripts with no Claude session needed.
# Workers drop self-contained scripts into C:\Temp\phone-queue\pending\ (see README.txt).
# Runs them one at a time in name order, holding the phone lock as "phone-queue".
# Stops for good if a Google/account prompt is on screen (only the owner answers those).
# Create C:\Temp\phone-queue\STOP to end it.

param([string]$Slot = 'note9')
$ErrorActionPreference = 'Continue'
$root    = 'C:\Temp\phone-queue'
$pending = Join-Path $root $(if ($Slot -eq 'note9') { 'pending' } else { "pending-$Slot" })
if ($Slot -ne 'note9') { $env:PHONE_SLOT = $Slot }
$pendingAny = Join-Path $root 'pending-any'
New-Item -ItemType Directory -Force $pendingAny | Out-Null
$done    = Join-Path $root 'done'
$failed  = Join-Path $root 'failed'
$results = Join-Path $root 'results'
$summary = Join-Path $root 'SUMMARY.md'
$phone   = 'C:\+Projects\JoyCreator\tools\phone.ps1'
$adb     = Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
$name    = "phone-queue-$Slot"
$timeoutMin = 30
$stallDefaultMin = 8   # STALL RULE (owner chain 12-11): cut an entry whose output has not changed for this long; `# STALL-MIN: N` in its first 15 lines overrides
$idleLimitHours = 30
foreach ($d in $pending, $done, $failed, $results) { New-Item -ItemType Directory -Force $d | Out-Null }
if (-not (Test-Path $summary)) { "# Phone queue results`n`n| When | Entry | Result | Temp C | Notes | Took (min) |`n|---|---|---|---|---|---|" | Out-File $summary -Encoding utf8 }
# Older summaries have five columns: add the sixth to the header once (old rows stay as they are; markdown shows them with an empty Took).
elseif ((Get-Content $summary -TotalCount 3) -notmatch 'Took') { (Get-Content $summary -Raw) -replace '\| Notes \|\r?\n\|---\|---\|---\|---\|---\|', ('| Notes | Took (min) |' + [Environment]::NewLine + '|---|---|---|---|---|---|') | Out-File $summary -Encoding utf8 -NoNewline }
$env:JB_PHONE_HOLDER = $name

# SUPERSEDED (12-11): an entry is old news when the same lane has queued a newer revision of it. "NN-lane-what" and
# "NN-lane-what-r3" are one family (number prefix and -rN suffix stripped); in one folder the highest -rN wins and the older
# ones move to superseded\ (kept, never deleted) with a SUMMARY line. The Note 9 queue is the bottleneck, so a re-run that has
# already been replaced by its fix must not burn a 30 minute slot. Only exact family matches count; "-FAULT" or differently
# named proofs are different entries.
# WHERE AN ENTRY MAY RUN (owner rule 12-11: all three devices work round the clock, no backlog). Read from its first 15 lines:
#   "# DEVICE: note9|fold|tablet"  only that device takes it (performance floor, S Pen, thermal, hinge).
#   "# PORTABLE"                   label-driven taps, sha256 install guard, no fixed coordinates: any free device may take it.
#   neither                        legacy entry: only the device whose folder it is in (a Note 9 script run elsewhere would run hollow).
# Is an `am instrument` (an off-screen instrumentation run: the launcher may stay in front by design) running anywhere below this
# entry's process? Walks the entry's descendants (adb and its shell wrappers), so another slot's instrument never counts.
function Test-InstrumentBelow([int]$rootPid) {
  $all = @(Get-CimInstance Win32_Process -ErrorAction SilentlyContinue)
  $kids = @($rootPid); $seen = @{}
  for ($d = 0; $d -lt 6 -and $kids.Count -gt 0; $d++) {
    $next = @()
    foreach ($pr in $all) { if ($kids -contains $pr.ParentProcessId -and -not $seen.ContainsKey($pr.ProcessId)) { $seen[$pr.ProcessId] = 1; $next += $pr.ProcessId; if ("$($pr.CommandLine)" -match '\binstrument\b') { return $true } } }
    $kids = $next
  }
  return $false
}
# Disk care (owner/orchestrator 12-11: C: fell to 3 GB). Every loop: LOW-DISK.txt in the queue folder while C: has under 15 GB free.
# Once an hour (shared stamp, so the three runners do not all start it): disk-care.ps1 -Apply, in the background, because a full look
# takes about five minutes and a check must not wait for it. It replaced the 6-hour APK sweep here on 12-22. What it may remove, and
# every refusal, is in that script (a copy of tools\disk-care.ps1); names to leave alone go in disk-care-keep.txt; it logs to
# disk-care.log, and its last full list is disk-care-last.txt.
function Invoke-DiskCare {
  $free = [math]::Round((Get-PSDrive C).Free / 1GB, 1)
  $low = Join-Path $root 'LOW-DISK.txt'
  if ($free -lt 15) { "C: has $free GB free (warning under 15 GB). Written $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss') by runner '$Slot'; removed once C: has 15 GB or more." | Out-File $low -Encoding utf8 }
  elseif (Test-Path $low) { Remove-Item $low -Force -ErrorAction SilentlyContinue }
  $stamp = Join-Path $root 'diskcare.stamp'
  if ((Test-Path $stamp) -and ((Get-Date) - (Get-Item $stamp).LastWriteTime).TotalMinutes -lt 60) { return }
  (Get-Date).ToString('s') | Out-File $stamp -Encoding ascii
  $care = Join-Path $root 'disk-care.ps1'
  if (-not (Test-Path $care)) { return }
  try {
    Start-Process powershell -WindowStyle Hidden -ArgumentList '-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', "`"$care`"", '-Apply', '-CloudLive', '-Report', "`"$(Join-Path $root 'disk-care-last.txt')`"" -RedirectStandardError (Join-Path $root 'disk-care-errors.txt')
  } catch { "$(Get-Date -Format 'yyyy-MM-dd HH:mm') [$Slot] disk-care did not start: $($_.Exception.Message)" | Add-Content (Join-Path $root 'disk-care.log') -Encoding utf8 }
}
function Get-EntryTags([string]$file) {
    $head = @(Get-Content -LiteralPath $file -TotalCount 15 -ErrorAction SilentlyContinue)
    $dev = $null; $port = $false
    foreach ($l in $head) {
        if ($l -match '^\s*#\s*DEVICE:\s*(note9|fold|tablet)\b') { $dev = $Matches[1] }
        if ($l -match '^\s*#\s*PORTABLE\b') { $port = $true }
    }
    [pscustomobject]@{ Device = $dev; Portable = $port }
}
function Move-Superseded([string]$dir) {
  $files = @(Get-ChildItem $dir -Filter *.ps1 -ErrorAction SilentlyContinue | Where-Object { $_.Name -notlike '999-filler-*' })
  if ($files.Count -lt 2) { return }
  $info = foreach ($f in $files) {
    $b = [IO.Path]::GetFileNameWithoutExtension($f.Name); $rev = 0
    if ($b -match '-r(\d+)$') { $rev = [int]$Matches[1]; $b = $b -replace '-r\d+$', '' }
    [pscustomobject]@{ File = $f; Key = ($b -replace '^\d+[a-z]?-', ''); Rev = $rev }
  }
  foreach ($g in ($info | Group-Object Key | Where-Object { $_.Count -gt 1 })) {
    $top = ($g.Group | Measure-Object Rev -Maximum).Maximum
    foreach ($o in ($g.Group | Where-Object { $_.Rev -lt $top })) {
      $dest = Join-Path $root 'superseded'; New-Item -ItemType Directory -Force $dest | Out-Null
      Move-Item -LiteralPath $o.File.FullName -Destination (Join-Path $dest $o.File.Name) -Force
      "| $(Get-Date -Format 'MM-dd HH:mm') | $Slot $($o.File.BaseName) | SUPERSEDED by a newer -r$top of the same check; moved to superseded\ unrun |  |  |  |" | Out-File $summary -Append -Encoding utf8
      Log "superseded $($o.File.Name): a newer -r$top is queued"
    }
  }
}
function Log($m) { "$(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')  $m" | Tee-Object -FilePath (Join-Path $root "runner-$Slot.log") -Append }
function Serial { (& $phone serial 2>$null | Select-Object -Last 1).Trim() }
function DeviceUp { $s = Serial; if (-not $s) { return $false }; (& $adb -s $s get-state 2>$null) -eq 'device' }
function TempC {
  $s = Serial; if (-not $s) { return '' }
  $t = & $adb -s $s shell dumpsys battery 2>$null | Select-String 'temperature:\s*(\d+)'
  if ($t) { [math]::Round([int]$t.Matches[0].Groups[1].Value / 10, 1) } else { '' }
}
function AccountPromptUp {
  $s = Serial; if (-not $s) { return $false }
  $f = (& $adb -s $s shell dumpsys window 2>$null | Select-String 'mCurrentFocus|mFocusedApp') -join ' '
  return ($f -match 'com\.google\.android\.gms|com\.google\.android\.gsf|accounts|SignIn|signin')
}
# Android's "Complete action using" chooser (ResolverActivity): a save/open file picker on a phone with two file apps and no default
# raises it, and it stays on top of our task (12-16: entry 20-l12-exp-refused-export-note9-r3 pressed HOME and left it, blocking the
# Note 9). We never tap or press a key on it: the entry is ended as FAIL, the slot is BLOCKED until a human clears it.
function ChooserUp {
  $s = Serial; if (-not $s) { return $false }
  $f = (& $adb -s $s shell dumpsys window 2>$null | Select-String 'mCurrentFocus|mFocusedApp') -join ' '
  return ($f -match 'ResolverActivity|ChooserActivity|resolver_list')
}
# LOCKED PHONE (12-24: an entry turned the Note 9's screen off, its fingerprint lock closed, and the entries behind it ran against a
# locked phone). Only the owner can open that lock, so nothing is pressed here: the phone is only asked. True = locked. A phone that
# gives no answer is taken to be as it was last time (at the start: open), so an Android without the answer works as before.
$script:phoneLocked = $false
function Test-PhoneLocked {
  if (-not (DeviceUp)) { return $false }   # off adb: the loop's own offline handling waits and reconnects
  $s = Serial
  # One line per user; the locked state of a work profile or Secure Folder does not matter, only that of the user in front.
  $l = & $adb -s $s shell dumpsys trust 2>$null | Select-String '\(current\).*deviceLocked=([01])' | Select-Object -First 1
  if ($l) { $script:phoneLocked = $l.Matches[0].Groups[1].Value -eq '1' }
  return $script:phoneLocked
}
function Wait-WhileLocked {
  $mine = (Test-Path $blockedFile) -and ((Get-Content $blockedFile -Raw) -match '^LOCKED')
  if (-not (Test-PhoneLocked)) {
    if ($mine -and (DeviceUp)) { Remove-Item $blockedFile -Force -ErrorAction SilentlyContinue; Log "$Slot is unlocked again; carrying on" | Out-Null }
    return $false
  }
  if (-not (Test-Path $blockedFile)) {
    "LOCKED: $Slot shows its lock screen since $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss'). Only the owner can unlock it. No entry is taken or spent meanwhile; the runner goes on by itself, and this file is removed." | Out-File $blockedFile -Encoding utf8
    Log "$Slot is locked: taking no entry until the owner unlocks it (nothing pressed)" | Out-Null
  }
  Start-Sleep -Seconds 60
  return $true
}
# UNSTEADY LINK (12-24: the Note 9's USB link kept dropping and eleven entries were used up on installs that never finished).
# Before an entry the phone must have been on adb for 30 seconds in a row: ten looks, 3 s apart. adb gives a phone a new transport id
# each time it comes back, so a drop between two looks counts too. The phone is only asked; nothing is pressed.
function Get-LinkId {
  if (-not (DeviceUp)) { return $null }
  $s = Serial
  foreach ($l in @(& $adb devices -l 2>$null)) { $w = "$l" -split '\s+'; if ($w[0] -eq $s -and "$l" -match 'transport_id:(\d+)') { return "up $($Matches[1])" } }
  return 'up'
}
$script:linkNoted = $false
function Test-SteadyLink {
  $first = Get-LinkId
  for ($i = 0; $first -and $i -lt 10; $i++) { Start-Sleep -Seconds 3; if ((Get-LinkId) -ne $first) { $first = $null } }
  if ($first) { if ($script:linkNoted) { Log "$Slot has stayed connected for 30 s; carrying on" | Out-Null }; $script:linkNoted = $false; return $true }
  if (-not $script:linkNoted) { Log "$Slot did not stay connected for 30 s; starting nothing until it does" | Out-Null; $script:linkNoted = $true }
  return $false
}
# Did this entry end because its app never got onto the phone? $text is its result; a PASS after the failure means it did get on.
# When the phone itself said no (INSTALL_FAILED_..., a wrong key or a build for another chip) a second try cannot help and the link is
# not to blame: that entry fails as before.
function Test-InstallLost([string]$text, [string]$dir, [datetime]$since) {
  if ($text -notmatch '\bFAIL (install\b|[^;]*(install did not report Success|installed app is not th(is|e queued) APK|is NOT the queued APK))(?!.*\bPASS\b)') { return $false }
  foreach ($f in @(Get-ChildItem $dir -File -ErrorAction SilentlyContinue | Where-Object { $_.Name -match '^(install|run\.).*\.(txt|log)$' -and $_.LastWriteTime -ge $since })) {
    if (((Get-Content -LiteralPath $f.FullName -Raw -ErrorAction SilentlyContinue) -replace '[\s\x00]', '') -match 'INSTALL_(PARSE_)?FAILED') { return $false }
  }
  return $true
}
# A stray picture-in-picture window (a stray tap once left a video app floating) spoils every screenshot as a green box.
# Report only: the SUMMARY line gets "WARN stray pinned window: <package>"; nothing is closed.
function Get-PinnedPkg {
  $s = Serial; if (-not $s) { return $null }
  $lines = @(& $adb -s $s shell dumpsys activity activities 2>$null)
  for ($i = 0; $i -lt $lines.Count; $i++) {
    if ($lines[$i] -match '(?i)\bmode=pinned\b|windowingMode=pinned|WINDOWING_MODE_PINNED') {
      $blk = ($lines[$i..([Math]::Min($i + 6, $lines.Count - 1))] -join ' ')
      if ($blk -match 'A=\d+:([A-Za-z0-9_.]+)') { return $Matches[1] }
      if ($blk -match 'realActivity=([A-Za-z0-9_.]+)/') { return $Matches[1] }
      if ($blk -match 'affinity=([A-Za-z0-9_.]+)') { return $Matches[1] }
      return 'unknown app'
    }
  }
  return $null
}
function Get-FocusPkg {
  $s = Serial; if (-not $s) { return 'none' }
  $f = (& $adb -s $s shell dumpsys window 2>$null | Select-String 'mCurrentFocus' | Select-Object -First 1)
  if ($f -and $f.Line -match '([A-Za-z0-9_.]+)/[A-Za-z0-9_.$]+') { return $Matches[1] }
  return 'none'
}
function Claim { & $phone claim $name 'overnight phone queue' | Out-Null }

function Test-ApkIntegrity([string]$p) {
  if ($p -notmatch '\.apk$') { return $null }
  try {
    Add-Type -AssemblyName System.IO.Compression.FileSystem -ErrorAction SilentlyContinue
    $z = [System.IO.Compression.ZipFile]::OpenRead($p)
    try { if (-not ($z.Entries | Where-Object { $_.FullName -eq 'AndroidManifest.xml' })) { return 'CORRUPT: no AndroidManifest.xml' } } finally { $z.Dispose() }
  } catch { return 'CORRUPT: not a readable zip' }
  $side = "$p.sha256"
  if (Test-Path -LiteralPath $side) {
    $want = ((Get-Content -LiteralPath $side -Raw) -split '\s+')[0].Trim().ToLower()
    $got = (Get-FileHash -LiteralPath $p -Algorithm SHA256).Hash.ToLower()
    if ($want -and $got -ne $want) { return 'CORRUPT: sha256 differs from the one recorded at queue time' }
  }
  return $null
}
function Repair-ApkPaths([string]$file) {
  $text = Get-Content -LiteralPath $file -Raw
  $miss = New-Object System.Collections.Generic.List[string]
  foreach ($m in [regex]::Matches($text, '[A-Za-z]:\\[^"''\r\n<>|*?]+?\.(?:apk|aab)', 'IgnoreCase')) {
    $p = $m.Value
    if ($p -match '[\$%]') { continue }
    if (Test-Path -LiteralPath $p) {
      # D: corrupted files (12-10), so verify before installing: a .apk must open as a zip with its manifest, and match
      # the .sha256 that phone-queue-add wrote beside its stable copy.
      $bad = Test-ApkIntegrity $p
      if ($bad) { if (-not $miss.Contains("$p ($bad)")) { $miss.Add("$p ($bad)") } }
      continue
    }
    $leaf = Split-Path $p -Leaf
    $hit = $null
    foreach ($r in 'C:\Temp\phone-queue\apk', 'C:\Temp\jc-cloud-cache') {
      if (-not $hit -and (Test-Path $r)) { $hit = Get-ChildItem $r -Recurse -File -Filter $leaf -ErrorAction SilentlyContinue | Where-Object { $_.Length -gt 1MB } | Sort-Object LastWriteTime -Descending | Select-Object -First 1 }
    }
    if ($hit) { $text = $text.Replace($p, $hit.FullName); Log "APK $leaf was missing at $p; using $($hit.FullName)" }
    elseif (-not $miss.Contains($p)) { $miss.Add($p) }
  }
  if ($miss.Count -eq 0 -and $text -ne (Get-Content -LiteralPath $file -Raw)) { Set-Content -LiteralPath $file -Value $text -Encoding UTF8 }
  return ,$miss
}
Log "runner started"
$lastWork = Get-Date
# IDLE-<slot>.txt: written when this device has had entries it could take (its own queue or pending-any) waiting for more
# than 10 minutes without starting one (device off adb, phone lock held, cooling...). Removed when work starts or nothing waits.
$idleFile = Join-Path $root "IDLE-$Slot.txt"
$idleSince = $null
$fillerSrc = Join-Path $root 'sweep\lobby-sweep.ps1'
$lastFiller = (Get-Date).AddMinutes(-30)
$offlineSince = $null
$blockedFile = Join-Path $root "BLOCKED-$Slot.txt"
# Owner rule (12-10): the runner connects ONLY this slot's own device. A device it has never seen before (the owner's own
# phone showed up over mdns once) is never connected. known-<slot>.txt (outside the repo) holds the hardware serial of
# this slot's device, learned while it was on adb; an mdns service is dialled only when its name contains that serial.
function Save-Known {
  if (-not (DeviceUp)) { return }
  $s = Serial; if (-not $s) { return }
  $hw = ((& $adb -s $s shell getprop ro.serialno 2>$null) -join '').Trim()
  if ($hw -and $hw -match '^[A-Za-z0-9]+$') { $hw | Out-File (Join-Path $root "known-$Slot.txt") -Encoding ascii }
}
function Connect-Known {
  $kf = Join-Path $root "known-$Slot.txt"
  if (-not (Test-Path $kf)) { Log "no known device serial for $Slot yet; not connecting anything"; return }
  $hw = (Get-Content $kf -Raw).Trim()
  foreach ($l in (& $adb mdns services 2>$null | Select-String '_adb-tls-connect')) {
    if ($l.Line -like "*$hw*") { & $adb connect (($l.Line -split '\s+')[-1]) *> $null }
  }
}
# The adb server auto-connects wireless devices it has seen before, including the owner's own phone (model SM_N986U).
# Every pass: drop its transport. Only `adb disconnect` is sent to it; nothing else ever touches it.
function Drop-Forbidden {
  foreach ($l in (& $adb devices -l 2>$null | Select-String 'model:SM_N986U')) {
    $fs = ($l.ToString() -split '\s+')[0]
    & $adb disconnect $fs *> $null
    Log "owner's own phone showed up on adb: disconnected it (never used)"
  }
}
function Update-Offline {
  Drop-Forbidden
  # Device gone from adb (wireless debugging off, cable out...): note it after 5 minutes. The loop already leaves the
  # shared bucket alone while DeviceUp is false, so the other devices take those entries; own-queue entries just wait.
  if (DeviceUp) {
    if (-not (Test-Path (Join-Path $root "known-$Slot.txt"))) { Save-Known }
    $script:offlineSince = $null
    if ((Test-Path $blockedFile) -and ((Get-Content $blockedFile -Raw) -match '^OFFLINE')) { Remove-Item $blockedFile -Force -ErrorAction SilentlyContinue }
    return
  }
  if (-not $script:offlineSince) { $script:offlineSince = Get-Date }
  $mins = [math]::Round(((Get-Date) - $script:offlineSince).TotalMinutes)
  if ($mins -ge 5 -and -not (Test-Path $blockedFile)) {
    "OFFLINE: $Slot has not been on adb for $mins minutes (wireless debugging off? cable?). Runner is waiting, taking nothing from the shared bucket; own-queue entries stay put. Removed when the device is back.`nWritten $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')" | Out-File $blockedFile -Encoding utf8
    Log "$Slot offline for $mins min: wrote BLOCKED-$Slot.txt"
  }
}
function Update-Idle {
  Update-Offline
  $n = @(Get-ChildItem -Path (Join-Path $pending '*.ps1'), (Join-Path $pendingAny '*.ps1') -ErrorAction SilentlyContinue | Where-Object { $_.Name -notlike '999-filler-*' }).Count
  if ($n -eq 0) { $script:idleSince = $null; Remove-Item $idleFile -Force -ErrorAction SilentlyContinue; return }
  if (-not $script:idleSince) { $script:idleSince = Get-Date }
  $mins = [math]::Round(((Get-Date) - $script:idleSince).TotalMinutes)
  if ($mins -gt 10) {
    $up = if (DeviceUp) { 'yes' } else { 'NO (not on adb)' }
    $held = (& $phone who 2>$null) -join ' '
    "Device '$Slot' has not started anything for $mins minutes while $n entries wait for it (own queue + pending-any).`nDevice on adb: $up`nPhone lock: $held`nWritten $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss'); removed when the device starts work or nothing waits." | Out-File $idleFile -Encoding utf8
  }
}
$retryDir = Join-Path $root 'retry'
New-Item -ItemType Directory -Force $retryDir | Out-Null
# Running markers (12-11: three phones ran one entry because a runner's running entry stays in its own pending folder and other
# runners' cross-device steal took it mid-run). running\<entry>.txt is created atomically (CreateNew) when an entry starts and
# removed when its runner's loop comes round again; a marker whose runner is gone, or older than 3 h, is stale and ignored.
$runDir = Join-Path $root 'running'
New-Item -ItemType Directory -Force $runDir | Out-Null
function Test-Running([string]$entryName) {
  $f = Join-Path $runDir ($entryName + '.txt')
  if (-not (Test-Path -LiteralPath $f)) { return $false }
  $age = ((Get-Date) - (Get-Item -LiteralPath $f).LastWriteTime).TotalHours
  $pidTxt = ((Get-Content -LiteralPath $f -ErrorAction SilentlyContinue) | Where-Object { $_ -like 'pid=*' } | Select-Object -First 1)
  $alive = $pidTxt -and (Get-Process -Id ([int]($pidTxt -replace 'pid=','')) -ErrorAction SilentlyContinue)
  return ($alive -and $age -lt 3)
}
function Set-Running([string]$entryName) {
  $f = Join-Path $runDir ($entryName + '.txt')
  if ((Test-Path -LiteralPath $f) -and -not (Test-Running $entryName)) { Remove-Item -LiteralPath $f -Force -ErrorAction SilentlyContinue }   # stale
  try {
    $fs = [IO.File]::Open($f, [IO.FileMode]::CreateNew, [IO.FileAccess]::Write, [IO.FileShare]::Read)
    $b = [Text.Encoding]::UTF8.GetBytes("slot=$Slot`r`npid=$PID`r`nwhen=$(Get-Date -Format s)`r`n"); $fs.Write($b, 0, $b.Length); $fs.Close()
    return $true
  } catch { return $false }
}
function Clear-MyRunning {
  Get-ChildItem $runDir -Filter *.txt -ErrorAction SilentlyContinue | Where-Object { (Get-Content -LiteralPath $_.FullName -ErrorAction SilentlyContinue) -contains "pid=$PID" } | Remove-Item -Force -ErrorAction SilentlyContinue
}
# An UNSTEADY note from the last run is answered by this start.
if ((Test-Path $blockedFile) -and ((Get-Content $blockedFile -Raw) -match '^UNSTEADY')) { Remove-Item $blockedFile -Force -ErrorAction SilentlyContinue }
while (-not (Test-Path (Join-Path $root 'STOP')) -and -not (Test-Path (Join-Path $root "STOP-$Slot"))) {   # STOP = every runner, STOP-<slot> = this one (restart-runners.ps1)
  Clear-MyRunning
  Update-Idle
  Invoke-DiskCare
  if (Wait-WhileLocked) { continue }   # before an entry is chosen: one from the shared bucket stays there for the other phones
  $fromAny = $false
  $steady = $false
  Move-Superseded $pending; Move-Superseded $pendingAny
  $next = Get-ChildItem $pending -Filter *.ps1 | Sort-Object Name | Select-Object -First 1
  if (-not $next -and (DeviceUp)) {
    # Shared bucket: any free device takes the oldest entry. The move is the claim;
    # if another runner moved it first, Move-Item fails and we just look again.
    # An entry that failed at setup on THIS device is left for another device for 60 minutes (retry\<name>.txt, see below).
    $any = Get-ChildItem $pendingAny -Filter *.ps1 -ErrorAction SilentlyContinue | Where-Object { -not (Test-Running $_.Name) } | Where-Object {
      $mk = Join-Path $retryDir ($_.BaseName + '.txt')
      -not ((Test-Path $mk) -and ((Get-Content $mk -Raw) -match "slot=$Slot\b") -and ((Get-Item $mk).LastWriteTime -gt (Get-Date).AddMinutes(-60)))
    } | Where-Object { $t = Get-EntryTags $_.FullName; (-not $t.Device) -or ($t.Device -eq $Slot) } | Sort-Object LastWriteTime | Select-Object -First 1
    if (-not $any) {
      # Then the OTHER devices' own folders: only entries marked PORTABLE (or tagged for this device), only ones that have waited
      # 2+ minutes (their own runner gets first go), never one tagged for another device.
      $dirs = @{ note9 = 'pending'; tablet = 'pending-tablet'; fold = 'pending-fold' }
      $any = foreach ($k in $dirs.Keys) {
        if ($k -eq $Slot) { continue }
        Get-ChildItem (Join-Path $root $dirs[$k]) -Filter *.ps1 -ErrorAction SilentlyContinue | Where-Object {
          $_.Name -notlike '999-filler-*' -and -not (Test-Running $_.Name) -and $_.LastWriteTime -lt (Get-Date).AddMinutes(-2) -and
          $(Test-Path ($mk = Join-Path $retryDir ($_.BaseName + '.txt'))) -eq $false -and
          $(($t = Get-EntryTags $_.FullName).Portable -and ((-not $t.Device) -or $t.Device -eq $Slot))
        }
      }
      $any = @($any) | Where-Object { $_ } | Sort-Object LastWriteTime | Select-Object -First 1
      if ($any) { Log "taking $($any.Name) from another device's queue ($(Split-Path $any.DirectoryName -Leaf)): marked PORTABLE" }
    }
    if ($any) { $steady = Test-SteadyLink; if (-not $steady) { Start-Sleep -Seconds 20; continue } }   # not taken yet: another phone may
    if ($any) {
      try {
        Move-Item -LiteralPath $any.FullName -Destination (Join-Path $pending $any.Name) -ErrorAction Stop
        Log "took $($any.Name) from the shared bucket"
        $next = Get-Item -LiteralPath (Join-Path $pending $any.Name)
        $fromAny = $true
      } catch { Start-Sleep -Seconds 2; continue }
    }
  }
  if (-not $next -and (Test-Path $fillerSrc) -and (((Get-Date) - $lastFiller).TotalMinutes -gt 15) -and (DeviceUp)) {
    # Filler: every queue is empty, so a device never sits idle: queue the lobby sweep (name 999-, so real entries always go first).
    $lastFiller = Get-Date
    $fname = "999-filler-lobby-$Slot-$(Get-Date -Format 'MMdd-HHmm').ps1"
    Copy-Item -LiteralPath $fillerSrc -Destination (Join-Path $pending $fname) -Force
    Log "queues empty: queued filler $fname"
    continue
  }
  if (-not $next) {
    if (((Get-Date) - $lastWork).TotalHours -gt $idleLimitHours) { Log "idle $idleLimitHours h, stopping"; break }
    Start-Sleep -Seconds 60; continue
  }
  if (-not (DeviceUp)) {
    Log "$Slot not on adb; trying reconnect, waiting"
    if ($Slot -eq 'note9') { & 'C:\Users\JoyRaptor\PhoneTools\Reconnect-Note9.ps1' -Quiet *> $null }
    else { Connect-Known }
    Start-Sleep -Seconds 120; continue
  }
  if (-not $steady -and -not (Test-SteadyLink)) { Start-Sleep -Seconds 20; continue }
  if (-not (Test-Path -LiteralPath $next.FullName)) { continue }   # taken by another device meanwhile
  $who = (& $phone who 2>$null) -join ' '
  if ($who -notmatch 'free' -and $who -notmatch $name) { Log "phone held by someone else ($who); waiting"; Start-Sleep -Seconds 120; continue }
  Claim
  if (AccountPromptUp) {
    Log "ACCOUNT PROMPT ON SCREEN - stopping the queue, touching nothing"
    "Stopped: a Google/account prompt was on $Slot at $(Get-Date). Nothing was tapped." | Out-File (Join-Path $root "BLOCKED-$Slot.txt") -Encoding utf8
    break
  }
  if (ChooserUp) {
    Log "SYSTEM CHOOSER ON SCREEN on $Slot - starting nothing until a human clears it (no taps, no keys)"
    "BLOCKED: Android's 'Complete action using' chooser is on $Slot since $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss'). Nothing was tapped. A person must pick or dismiss it (and set the default file app); the runner resumes by itself, and this file is removed." | Out-File (Join-Path $root "BLOCKED-$Slot.txt") -Encoding utf8
    while (ChooserUp) { Start-Sleep -Seconds 60 }
    Remove-Item (Join-Path $root "BLOCKED-$Slot.txt") -Force -ErrorAction SilentlyContinue
    Log "system chooser gone on $Slot; carrying on"
    continue
  }
  $temp = TempC
  if ($temp -and [double]$temp -ge 44) { Log "phone at $temp C, cooling 10 min"; Start-Sleep -Seconds 600; continue }

  $base = [IO.Path]::GetFileNameWithoutExtension($next.Name)
  $out = Join-Path $results $base
  New-Item -ItemType Directory -Force $out | Out-Null
  # APK missing? Look once in the stable copies and the C: cloud cache (same file name) and repoint the entry; if still
  # missing, fail it now with a plain result instead of burning a device slot.
  $missing = Repair-ApkPaths $next.FullName
  if ($missing.Count -gt 0) {
    "FAIL APK missing, not found in the queue's apk folder or the cloud cache: $($missing -join '; ')" | Out-File (Join-Path $out 'result.txt') -Encoding utf8
    Move-Item $next.FullName (Join-Path $failed $next.Name) -Force
    "| $(Get-Date -Format 'MM-dd HH:mm') | $Slot $base | FAILED (apk missing): $($missing -join '; ') |  | results\$base |" | Out-File $summary -Append -Encoding utf8
    Log "failed $base before running: APK missing"
    continue
  }
  # wake the screen: devices doze while the queue is empty
  $s = Serial; if ($s) { & $adb -s $s shell input keyevent KEYCODE_WAKEUP 2>$null | Out-Null; & $adb -s $s shell wm dismiss-keyguard 2>$null | Out-Null; Start-Sleep -Seconds 2 }
  if (-not (Set-Running $next.Name) -or -not (Test-Path -LiteralPath $next.FullName)) {
    Log "$($next.Name) is already running on another device (or was taken); not starting it again"
    Clear-MyRunning; Start-Sleep -Seconds 20; continue
  }
  $entryStart = Get-Date
  Log "running $($next.Name) (phone $temp C)"
  $pinned = Get-PinnedPkg; if ($pinned -and $pinned -ne 'com.fadcam.beta') { Log "$base WARN stray pinned window: $pinned" } else { $pinned = $null }
  $s0 = Serial; $bootBefore = if ($s0) { ((& $adb -s $s0 shell cat /proc/sys/kernel/random/boot_id 2>$null) -join '').Trim() } else { '' }
  $env:JB_RUN_START = [string][DateTimeOffset]::Now.ToUnixTimeSeconds(); $env:JB_FOCUS_GUARD = 'com.fadcam.beta'; $focusLog = Join-Path $out 'focus-lost.txt'; Remove-Item $focusLog -Force -ErrorAction SilentlyContinue; $env:JB_FOCUS_LOG = $focusLog
  # adb shim: the entry's LOCALAPPDATA and PATH point at our adb.exe stand-in (tools\phone-queue\adbshim), which refuses a
  # tap/swipe/text unless the app is in front and passes everything else straight to the real adb. Restored right after.
  $shimAdb = Join-Path $root 'shim-local\Android\Sdk\platform-tools\adb.exe'
  $saveLocal = $env:LOCALAPPDATA; $savePath = $env:Path
  if (Test-Path $shimAdb) { $env:JB_REAL_ADB = $adb; $env:LOCALAPPDATA = Join-Path $root 'shim-local'; $env:Path = (Join-Path $root 'shim-path') + ';' + $env:Path }
  $proc = Start-Process powershell -ArgumentList @('-NoProfile','-ExecutionPolicy','Bypass','-File', $next.FullName, '-Out', $out) `
          -RedirectStandardOutput (Join-Path $out 'run.log') -RedirectStandardError (Join-Path $out 'run.err.log') -PassThru -WindowStyle Hidden
  $env:LOCALAPPDATA = $saveLocal; $env:Path = $savePath
  $null = $proc.Handle   # cache the handle, or ExitCode comes back empty after WaitForExit(ms)
  # Focus watchdog (12-10): raw adb taps in an entry cannot be checked one by one, so watch the foreground while the entry
  # runs. Armed once the app has been in front (or after 90 s). Four checks in a row on some other app (home screen,
  # YouTube...) kill the entry's whole process tree and fail it as "FAIL focus lost: <package>". Pickers, permission
  # dialogs, the share sheet, the installer and system UI count as the app's own.
  $watchOk = @('com.fadcam.beta','com.android.documentsui','com.google.android.documentsui','com.google.android.permissioncontroller','com.android.permissioncontroller','com.android.systemui','com.android.intentresolver','com.google.android.packageinstaller','com.android.packageinstaller','android','none')
  $t0 = Get-Date; $armed = $false; $miss = 0; $focusLost = $null; $finished = $false; $noted = $false
  # Stall watch: "output" = the entry's stdout/stderr logs plus everything in its results folder (sizes and write times).
  # No change for $stallMin minutes = the entry is silent (hung, waiting on a screen that never comes): cut it as "stalled".
  $stallMin = $stallDefaultMin
  $hdr = Select-String -Path $next.FullName -Pattern '^\s*#\s*STALL-MIN:\s*(\d+)' -List -ErrorAction SilentlyContinue | Where-Object { $_.LineNumber -le 15 } | Select-Object -First 1
  if ($hdr) { $stallMin = [int]$hdr.Matches[0].Groups[1].Value }
  $stalled = $false; $lastSig = ''; $lastChange = Get-Date; $tick = 0; $devLost = $false; $downChecks = 0; $notFront = $null; $chooser = $false
  $offscreen = [bool](Get-Content -LiteralPath $next.FullName -TotalCount 15 -ErrorAction SilentlyContinue | Where-Object { $_ -match '^\s*#\s*OFFSCREEN\b' })
  $instrChecked = [datetime]::MinValue; $instrNow = $false
  while ($true) {
    if ($proc.WaitForExit(1500)) { $finished = $true; break }
    if (((Get-Date) - $t0).TotalMinutes -ge $timeoutMin) { break }
    if ((++$tick % 10) -eq 0) {   # about every 15 s
      # Device drop (12-11: the Fold fell off wireless adb and a 30 min entry ran blind). Two checks in a row = gone: cut it now.
      if (ChooserUp) { $chooser = $true; break }
      if (DeviceUp) { $downChecks = 0 } else { $downChecks++; if ($downChecks -ge 2) { $devLost = $true; break } }
      $sig = (@(Get-ChildItem $out -Recurse -File -ErrorAction SilentlyContinue | ForEach-Object { "$($_.FullName)|$($_.Length)|$($_.LastWriteTimeUtc.Ticks)" }) -join ';')
      if ($sig -ne $lastSig) { $lastSig = $sig; $lastChange = Get-Date }
      elseif (((Get-Date) - $lastChange).TotalMinutes -ge $stallMin) { $stalled = $true; break }
    }
    $pkg = Get-FocusPkg
    if ($pkg -eq 'com.fadcam.beta') { $armed = $true; $miss = 0 }
    elseif ($watchOk -contains $pkg) { $miss = 0 }
    elseif ($armed -or (((Get-Date) - $t0).TotalSeconds -gt 90)) {
      $miss++
      if ($miss -ge 4) {
        # The adb shim and phone.ps1 now refuse every tap while another app is in front, so the watchdog only NOTES this
        # (12-10: it failed 115-jbengine-connect after all its checks passed, because the entry went Home to finish).
        # 12-11: the first minutes of an entry are its APK install (60-100 s on the Note 9), with the launcher in front, so 4 misses
        # alone prove nothing (97 false "noted" lines). The app NEVER having been in front for 5 minutes does: that entry is hollow,
        # so it ends now as "FAIL not in front" (and an entry from the shared bucket gets one retry on another device).
        if (-not $armed -and ((Get-Date) - $t0).TotalMinutes -ge 5) {
          # Opt-out: "# OFFSCREEN" in the entry's first 15 lines, or an `am instrument` running below it (off-screen captures keep the
          # launcher in front by design: stu7 trails entry 270, 12-11).
          if ($offscreen) { }
          elseif (((Get-Date) - $instrChecked).TotalSeconds -ge 15) { $instrChecked = Get-Date; $instrNow = Test-InstrumentBelow $proc.Id }
          if (-not $offscreen -and -not $instrNow) { $notFront = $pkg; break }
        }
        if (-not $noted) { $noted = $true; Log "$base : $pkg in front for ${miss} checks (noted; taps are refused by the shim, entry keeps running)" }
      }
    }
  }
  if ($chooser) {
    try { & taskkill /PID $proc.Id /T /F 2>&1 | Out-Null } catch { try { $proc.Kill() } catch {} }
    try { & $phone shot (Join-Path $out 'system-chooser.png') 2>&1 | Out-Null } catch {}
    "FAIL system chooser on screen: Android's 'Complete action using' picker came up (a file picker with two handlers and no default). The entry was ended and nothing was tapped or pressed; $Slot stays BLOCKED until a human clears it. Not an app result." | Out-File (Join-Path $out 'result.txt') -Append -Encoding utf8
    "BLOCKED: system chooser on $Slot, raised while $base ran, $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss'). Nothing was tapped." | Out-File (Join-Path $root "BLOCKED-$Slot.txt") -Encoding utf8
    Log "$base FAIL system chooser on screen"
    $code = 'chooser'
  }
  elseif ($notFront) {
    try { & taskkill /PID $proc.Id /T /F 2>&1 | Out-Null } catch { try { $proc.Kill() } catch {} }
    $s3 = Serial; try { & $phone shot (Join-Path $out 'not-in-front.png') 2>&1 | Out-Null } catch {}
    "FAIL not in front: $notFront was on screen for 5 min and the app never came up, so the entry was ended instead of running blind (not an app result; check the launch step or an app crash at launch)." | Out-File (Join-Path $out 'result.txt') -Append -Encoding utf8
    Log "$base FAIL not in front ($notFront, app never up in 5 min)"
    $code = 'not-in-front'
  }
  elseif ($devLost) {
    try { & taskkill /PID $proc.Id /T /F 2>&1 | Out-Null } catch { try { $proc.Kill() } catch {} }
    "FAIL device lost: $Slot dropped off adb while this entry ran (cut after $([math]::Round(((Get-Date) - $entryStart).TotalMinutes, 1)) min); nothing it did after that counts. This is not an app result." | Out-File (Join-Path $out 'result.txt') -Append -Encoding utf8
    Log "$base FAIL device lost (off adb mid-entry)"
    $code = 'device-lost'
  }
  elseif ($stalled) {
    # Evidence first (the phone is still showing what the entry was stuck on), then kill the entry's whole process tree.
    $s2 = Serial
    try { & $phone shot (Join-Path $out 'stall-last-screen.png') 2>&1 | Out-Null } catch {}
    if ($s2) { try { (& $adb -s $s2 logcat -d -t 300 2>&1) | Out-File (Join-Path $out 'stall-logcat-tail.txt') -Encoding utf8 } catch {} }
    try { & taskkill /PID $proc.Id /T /F 2>&1 | Out-Null } catch { try { $proc.Kill() } catch {} }
    "FAIL stalled (no output $stallMin min): the entry wrote nothing for $stallMin min and was cut; see stall-last-screen.png and stall-logcat-tail.txt. This is a hang, not a test result." | Out-File (Join-Path $out 'result.txt') -Append -Encoding utf8
    Log "$base FAIL stalled (no output $stallMin min)"
    $code = 'stalled'
  }
  elseif ($focusLost) { $code = 'focus-lost' }
  elseif (-not $finished) { try { $proc.Kill() } catch {}; $code = 'timeout' } else { $code = $proc.ExitCode }
  if (-not $focusLost -and -not $stalled -and (Test-Path $focusLog)) { $focusLost = ((Get-Content $focusLog | Select-Object -First 1) -replace '^FAIL focus lost:\s*', ''); $code = 'focus-lost' }   # phone.ps1's guard refused a tap
  if ($focusLost) {
    "FAIL focus lost: $focusLost (the app was not in front; nothing more was pressed)" | Out-File (Join-Path $out 'result.txt') -Append -Encoding utf8
    Log "$base FAIL focus lost: $focusLost"
    "FOCUS LOST ($focusLost) on $Slot while $base ran at $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')." | Out-File (Join-Path $root "FOCUS-LOST-$Slot.txt") -Append -Encoding utf8
  }
  if ($code -eq 'device-lost') {
    # Requeue ONCE: the entry stays in its folder (the loop reconnects the device first); the void result is kept as result-lost-1.txt.
    $lostMk = Join-Path $retryDir ($base + '.lost1')
    if (-not (Test-Path $lostMk)) {
      "slot=$Slot`nwhen=$(Get-Date -Format s)" | Out-File $lostMk -Encoding utf8
      if (Test-Path (Join-Path $out 'result.txt')) { Move-Item (Join-Path $out 'result.txt') (Join-Path $out 'result-lost-1.txt') -Force }
      "| $(Get-Date -Format 'MM-dd HH:mm') | $Slot $base | DEVICE LOST mid-entry (off adb); result void, entry requeued once |  | results\$base | $([math]::Round(((Get-Date) - $entryStart).TotalMinutes, 1)) |" | Out-File $summary -Append -Encoding utf8
      Log "$base requeued once after the device dropped off adb"
      $lastWork = Get-Date; $idleSince = $null; Start-Sleep -Seconds 20
      continue
    }
  }
  $s = Serial; if ($s -and -not (ChooserUp)) { & $adb -s $s shell input keyevent KEYCODE_HOME 2>$null | Out-Null }
  $res = if (Test-Path (Join-Path $out 'result.txt')) { ((Get-Content (Join-Path $out 'result.txt')) -join '; ') } else { 'no result.txt' }
  $resFull = $res
  if ($res.Length -gt 160) { $res = $res.Substring(0, 160) + '...' }
  $ok = ($code -eq 0)
  # Device lost mid-run (rebooted, dropped off adb)? Say so, so nobody chases an app bug.
  $deviceLost = $false
  if (-not $ok) {
    $s1 = Serial
    $bootAfter = if ($s1) { ((& $adb -s $s1 shell cat /proc/sys/kernel/random/boot_id 2>$null) -join '').Trim() } else { '' }
    if (-not (DeviceUp) -or ($bootBefore -and $bootAfter -and $bootBefore -ne $bootAfter)) { $deviceLost = $true }
    if ($deviceLost) {
      $why = if (-not $bootAfter) { 'off adb after the run' } else { 'rebooted during the run' }
      $res = "DEVICE LOST MID-RUN ($why; not an app failure, rerun it): $res"
      "DEVICE LOST MID-RUN ($why). Not an app failure." | Out-File (Join-Path $out 'device-lost.txt') -Encoding utf8
      Log "${base}: device lost mid-run ($why)"
    }
  }
  # Setup failure (install failed, app not in front, device not ready, no APK) on an entry that came from the shared bucket:
  # give it back to pending-any ONCE so another free device tries it before the FAIL is recorded.
  if ($pinned) { $res = "$res | WARN stray pinned window: $pinned (Look shots may show a floating box)" }
  $marker = Join-Path $retryDir ($base + '.txt')
  $setupFail = ($resFull -match 'FAIL (install|launch)|APK missing|not in front|not ready|device not|no launcher|not on adb') -or $deviceLost
  if (-not $ok -and $fromAny -and $setupFail -and -not (Test-Path $marker)) {
    "slot=$Slot`nwhen=$(Get-Date -Format s)`nreason=$res" | Out-File $marker -Encoding utf8
    Move-Item $next.FullName (Join-Path $pendingAny $next.Name) -Force
    if (Test-Path (Join-Path $out 'result.txt')) { Move-Item (Join-Path $out 'result.txt') (Join-Path $out "result-first-try-$Slot.txt") -Force }   # the retry starts a clean result.txt
    "| $(Get-Date -Format 'MM-dd HH:mm') | $Slot $base | setup failed here, retrying once on another device: $res |  | results\$base |" | Out-File $summary -Append -Encoding utf8
    Log "$base failed at setup on $Slot; returned to pending-any for one retry elsewhere"
    $lastWork = Get-Date; $idleSince = $null; Start-Sleep -Seconds 20
    continue
  }
  # An install lost to the link is not a result: the entry goes back, at most twice. Its text decides, not its exit code:
  # all eleven ended with 0. A third time in a row the runner stops, the entry still queued, so an unsteady link cannot use up the
  # queue. A restart gives the entry its tries again.
  $installMk = Join-Path $retryDir ($base + ".install-$Slot")
  if (Test-InstallLost $resFull $out $entryStart) {
    $lost = 1 + @(Get-Content -LiteralPath $installMk -ErrorAction SilentlyContinue).Count
    if (Test-Path (Join-Path $out 'result.txt')) { Move-Item (Join-Path $out 'result.txt') (Join-Path $out "result-install-$lost.txt") -Force }
    if ($fromAny) { Move-Item $next.FullName (Join-Path $pendingAny $next.Name) -Force }
    "| $(Get-Date -Format 'MM-dd HH:mm') | $Slot $base | INSTALL NOT FINISHED ($lost of 3 tries); result void, entry $(if ($lost -le 2) {'requeued'} else {'still queued, runner stopped'}): $res |  | results\$base | $([math]::Round(((Get-Date) - $entryStart).TotalMinutes, 1)) |" | Out-File $summary -Append -Encoding utf8
    if ($lost -le 2) {
      "$(Get-Date -Format s) $Slot" | Out-File $installMk -Append -Encoding utf8
      Log "$base requeued: its install did not finish ($lost of 2 requeues)"
      $lastWork = Get-Date; $idleSince = $null; Start-Sleep -Seconds 20
      continue
    }
    Remove-Item $installMk -Force -ErrorAction SilentlyContinue
    "UNSTEADY: BLOCKED, the connection to $Slot is unsteady. The install for $base did not finish 3 times in a row, and the phone gave no reason. The runner stopped at $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss'); no entry was used up, they are all still queued. Check the cable, the USB port or the Wi-Fi link, then start the runner again (restart-runners.ps1 -Slots $Slot); this file is removed then." | Out-File $blockedFile -Encoding utf8
    Log "INSTALL OF $base DID NOT FINISH 3 TIMES - connection unsteady, stopping"
    break
  }
  Remove-Item $installMk -Force -ErrorAction SilentlyContinue
  if (-not $ok -and (Test-Path $marker) -and ((Get-Content $marker -Raw) -notmatch "slot=$Slot\b")) { $res = "$res (also failed on the first device: see retry\$base.txt)" }
  Move-Item $next.FullName (Join-Path ($(if ($ok) { $done } else { $failed })) $next.Name) -Force
  "| $(Get-Date -Format 'MM-dd HH:mm') | $Slot $base | $(if ($ok) {'ran'} else {"FAILED ($code)"}): $res | $(TempC) | results\$base | $([math]::Round(((Get-Date) - $entryStart).TotalMinutes, 1)) |" | Out-File $summary -Append -Encoding utf8
  Log "finished $base exit=$code"
  $lastWork = Get-Date
  $idleSince = $null; Remove-Item $idleFile -Force -ErrorAction SilentlyContinue
  Start-Sleep -Seconds 20
}
& $phone release $name | Out-Null
Log "runner stopped, lock released"
