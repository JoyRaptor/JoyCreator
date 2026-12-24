# Test of run-queue.ps1's wait while a phone is locked: the real runner, in a made-up queue, with a pretend phone and a pretend adb.
# No real phone, queue or adb is touched: every path is replaced first, and the test refuses to start if one is left.
#   powershell -NoProfile -ExecutionPolicy Bypass -File tools\phone-queue\run-queue.lock.test.ps1 [-Runner <a run-queue.ps1>]
param([string]$Runner = (Join-Path $PSScriptRoot 'run-queue.ps1'))
$ErrorActionPreference = 'Stop'
$pass = 0; $fail = 0
function Check([string]$what, [bool]$ok, [string]$seen = '') { if ($ok) { $script:pass++; Write-Output "PASS $what" } else { $script:fail++; Write-Output "FAIL $what  $seen" } }
$base = Join-Path $env:TEMP ('TEST-queue-lock-' + [guid]::NewGuid().ToString('N').Substring(0, 8))
$q = "$base\queue"; $trust = "$base\trust.txt"; $calls = "$base\adb-calls.txt"
New-Item -ItemType Directory -Force "$q\pending", "$q\pending-any" | Out-Null
(Get-Date).ToString('s') | Out-File "$q\diskcare.stamp" -Encoding ascii   # disk care has just run
[IO.File]::WriteAllText("$base\phone.ps1", 'if ($args[0] -eq "serial") { "PRETEND" } elseif ($args[0] -eq "who") { "free" }')
[IO.File]::WriteAllText("$base\adb.ps1", @"
`$a = `$args -join ' '
[IO.File]::AppendAllText('$calls', `$a + [Environment]::NewLine)
if (`$a -match 'get-state') { 'device' }
elseif (`$a -match 'dumpsys trust') { Get-Content '$trust' }
elseif (`$a -match 'dumpsys window') { '  mCurrentFocus=Window{1 u0 com.fadcam.beta/com.fadcam.MainActivity}' }
"@)
$t = [IO.File]::ReadAllText($Runner)
$t = $t.Replace("'C:\Temp\phone-queue'", "'$q'").Replace("'C:\+Projects\JoyCreator\tools\phone.ps1'", "'$base\phone.ps1'")
$t = $t.Replace("Join-Path `$env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'", "'$base\adb.ps1'").Replace("'C:\Users\JoyRaptor\PhoneTools\Reconnect-Note9.ps1'", "'$base\phone.ps1'")
$t = $t.Replace("'C:\Temp\phone-queue\apk'", "'$q\apk'")
# Its waits are shortened, so a minute of the runner's is a third of a second here.
$t = $t.Replace("param([string]`$Slot = 'note9')", "param([string]`$Slot = 'note9')`r`nfunction Start-Sleep { param([int]`$Seconds) Microsoft.PowerShell.Utility\Start-Sleep -Milliseconds 300 }")
$left = @($t -split "`n" | Where-Object { $_ -notmatch '^\s*#' -and $_ -match "C:\\Temp\\phone-queue|\+Projects|PhoneTools|env:LOCALAPPDATA 'Android" })
if ($left.Count) { Write-Output "FAIL a real path is left in the copy, not starting it: $($left[0])"; exit 1 }
if ($t -notmatch 'function Start-Sleep') { Write-Output 'FAIL the runner no longer begins as this test expects'; exit 1 }
[IO.File]::WriteAllText("$base\runner.ps1", $t, (New-Object Text.UTF8Encoding $true))

function Set-Phone([string]$state) {
    $l = switch ($state) {
        'open'   { ' User "" (id=0, flags=0x13) (current): trusted=0, trustManaged=0, deviceLocked=0, strongAuthRequired=0x0', ' User "" (id=150, flags=0x30): trusted=0, trustManaged=0, deviceLocked=1, strongAuthRequired=0x0' }
        'locked' { ' User "" (id=0, flags=0x13) (current): trusted=0, trustManaged=0, deviceLocked=1, strongAuthRequired=0x4' }
        'silent' { '' }
    }
    [IO.File]::WriteAllText($trust, "Trust manager state:`r`n" + ($l -join "`r`n") + "`r`n")
}
function Add-Entry([string]$folder, [string]$name) { [IO.File]::WriteAllText("$q\$folder\$name.ps1", "param([string]`$Out)`r`n'PASS ran' | Out-File (Join-Path `$Out 'result.txt')`r`nexit 0`r`n") }
function Wait-For([scriptblock]$what, [int]$sec = 150) { $end = (Get-Date).AddSeconds($sec); while ((Get-Date) -lt $end) { if (& $what) { return $true }; Start-Sleep -Milliseconds 250 }; return $false }
function Read-Calls { if (Test-Path $calls) { try { @(Get-Content $calls) } catch { @() } } else { @() } }
function Get-Looks { @(Read-Calls | Where-Object { $_ -match 'get-state' }).Count }
# The runner asks "is the phone there?" a few times each time round: $n more of those means it has been round again.
function Wait-Looks([int]$n) { $from = Get-Looks; $null = Wait-For { (Get-Looks) -ge ($from + $n) } }
function Start-Runner { Remove-Item "$q\STOP" -Force -ErrorAction SilentlyContinue; $p = Start-Process powershell -ArgumentList '-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', "$base\runner.ps1" -PassThru -WindowStyle Hidden -RedirectStandardError "$base\err.txt" -RedirectStandardOutput "$base\out.txt"; $null = $p.Handle; $p }
function Stop-Runner($p) { '' | Out-File "$q\STOP"; $ended = $p.WaitForExit(120000); if (-not $ended) { & taskkill /PID $p.Id /T /F | Out-Null }; $ended }
$blocked = "$q\BLOCKED-note9.txt"
$run = $null
try {
    Set-Phone 'silent'; Add-Entry 'pending' '10-silent'
    $run = Start-Runner
    Check 'a phone that gives no answer works as before' (Wait-For { Test-Path "$q\done\10-silent.ps1" })
    Set-Phone 'open'; Add-Entry 'pending' '20-open'
    Check 'an unlocked phone runs its entry, though its Secure Folder is locked' (Wait-For { Test-Path "$q\done\20-open.ps1" })
    Wait-Looks 6
    Set-Phone 'locked'; Wait-Looks 6
    $before = (Read-Calls).Count
    Add-Entry 'pending' '30-own'; Add-Entry 'pending-any' '40-shared'
    Wait-Looks 14
    Check 'locked: its own entry stays in pending' (Test-Path "$q\pending\30-own.ps1")
    Check 'locked: a shared entry stays in the shared bucket' (Test-Path "$q\pending-any\40-shared.ps1")
    Check 'locked: neither was started' (-not (Test-Path "$q\results\30-own") -and -not (Test-Path "$q\results\40-shared"))
    Check 'locked: BLOCKED-note9.txt says so' ((Test-Path $blocked) -and (Get-Content $blocked -Raw) -match '^LOCKED')
    $pressed = @(Read-Calls | Select-Object -Skip $before | Where-Object { $_ -match '\binput\b|dismiss-keyguard|\bam start\b' })
    Check 'locked: nothing is pressed, only asked' ($pressed.Count -eq 0) "$($pressed | Select-Object -First 1)"
    Set-Phone 'silent'; Wait-Looks 8
    Check 'locked, then no answer: still waits' (Test-Path "$q\pending\30-own.ps1")
    Set-Phone 'open'
    Check 'unlocked: both entries run by themselves' (Wait-For { (Test-Path "$q\done\30-own.ps1") -and (Test-Path "$q\done\40-shared.ps1") })
    Check 'unlocked: the BLOCKED file is gone' (-not (Test-Path $blocked))
    Wait-Looks 6
    'BLOCKED: written by someone else' | Out-File $blocked -Encoding utf8
    Set-Phone 'locked'; Wait-Looks 8; Add-Entry 'pending' '50-other'; Wait-Looks 8
    Check 'locked with another BLOCKED note there: waits, and leaves the note' ((Test-Path "$q\pending\50-other.ps1") -and (Get-Content $blocked -Raw) -match 'someone else')
    Check 'STOP ends the runner while it waits' (Stop-Runner $run)
    $run = $null
    Check 'and the entry is still there' (Test-Path "$q\pending\50-other.ps1")
} finally {
    if ($run) { $null = Stop-Runner $run }
    if ($fail) { Write-Output "kept for a look: $base"; Get-Content "$q\runner-note9.log" -ErrorAction SilentlyContinue | Select-Object -Last 15; Get-Content "$base\err.txt" -ErrorAction SilentlyContinue | Select-Object -First 8 }
    else { Remove-Item -LiteralPath $base -Recurse -Force -ErrorAction SilentlyContinue }
}
Write-Output "$pass passed, $fail failed"
exit $(if ($fail) { 1 } else { 0 })
