# Test of run-queue.ps1 on an unsteady link (30 s connected before an entry; a lost install goes back, at most twice): the real runner, in a made-up queue, with a pretend phone and a pretend adb.
# No real phone, queue or adb is touched: every path is replaced first, and the test refuses to start if one is left.
#   powershell -NoProfile -ExecutionPolicy Bypass -File tools\phone-queue\run-queue.steady.test.ps1 [-Runner <a run-queue.ps1>]
param([string]$Runner = (Join-Path $PSScriptRoot 'run-queue.ps1'))
$ErrorActionPreference = 'Stop'
$pass = 0; $fail = 0
function Check([string]$what, [bool]$ok, [string]$seen = '') { if ($ok) { $script:pass++; Write-Output "PASS $what" } else { $script:fail++; Write-Output "FAIL $what  $seen" } }
$base = Join-Path $env:TEMP ('TEST-queue-steady-' + [guid]::NewGuid().ToString('N').Substring(0, 8))
$q = "$base\queue"; $link = "$base\link.txt"; $starts = "$base\starts.txt"; $calls = "$base\adb-calls.txt"
New-Item -ItemType Directory -Force "$q\pending", "$q\pending-any" | Out-Null
(Get-Date).ToString('s') | Out-File "$q\diskcare.stamp" -Encoding ascii   # disk care has just run
[IO.File]::WriteAllText("$base\phone.ps1", 'if ($args[0] -eq "serial") { "PRETEND" } elseif ($args[0] -eq "who") { "free" }')
# The pretend link: up, down, flap (away every fifth look) or blink (there at every look, but as a new connection each time).
[IO.File]::WriteAllText("$base\adb.ps1", @"
`$a = `$args -join ' '
[IO.File]::AppendAllText('$calls', `$a + [Environment]::NewLine)
`$l = ([IO.File]::ReadAllText('$link')).Trim()
`$n = @([IO.File]::ReadAllLines('$calls') -match 'get-state').Count
if (`$a -match 'get-state') { if (`$l -ne 'down' -and -not (`$l -eq 'flap' -and `$n % 5 -eq 0)) { 'device' } }
elseif (`$a -match '^devices') { 'List of devices attached'; `$id = if (`$l -eq 'blink') { `$n } else { 7 }; "PRETEND   device product:x model:Y transport_id:`$id" }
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

function Set-Link([string]$state) { [IO.File]::WriteAllText($link, $state) }
# An entry notes that it started, writes $install as its install's own words and $result as its result, and exits with $code.
# With $okAfter it passes from that try on.
function Add-Entry([string]$folder, [string]$name, [string]$result = 'PASS ran', [int]$code = 0, [string]$install = 'Performing Streamed Install', [int]$okAfter = 99) {
    $body = "param([string]`$Out)", "[IO.File]::AppendAllText('$starts', '$name' + [Environment]::NewLine)", "'$install' | Out-File (Join-Path `$Out 'install-app.txt')",
        "if (@([IO.File]::ReadAllLines('$starts') -eq '$name').Count -ge $okAfter) { 'PASS ran' | Out-File (Join-Path `$Out 'result.txt'); exit 0 }",
        "'$result' | Out-File (Join-Path `$Out 'result.txt') -Encoding utf8", "exit $code"
    [IO.File]::WriteAllText("$q\$folder\$name.ps1", ($body -join "`r`n"))
}
function Get-Starts([string]$name) { if (Test-Path $starts) { @(@(Get-Content $starts) -eq $name).Count } else { 0 } }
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
    $twice = 'FAIL setup: install did not report Success twice'; $guard = 'FAIL GUARD: the installed app is not this APK; nothing run'
    Set-Link 'flap'; Add-Entry 'pending' '10-own'
    $run = Start-Runner
    Wait-Looks 40
    Check 'a link that keeps dropping: nothing is started' ((Get-Starts '10-own') -eq 0 -and (Test-Path "$q\pending\10-own.ps1"))
    Set-Link 'blink'; Wait-Looks 40
    Check 'a drop between two looks counts too' ((Get-Starts '10-own') -eq 0)
    Check 'and nothing was pressed' (@(Read-Calls | Where-Object { $_ -match '\binput\b|dismiss-keyguard|\bam start\b' }).Count -eq 0)
    $from = Get-Looks; Set-Link 'up'
    Check 'a steady link: the entry runs by itself' (Wait-For { Test-Path "$q\done\10-own.ps1" })
    Check 'after ten looks in a row or more' (((Get-Looks) - $from) -ge 10)
    Set-Link 'flap'; Add-Entry 'pending-any' '15-shared'; Wait-Looks 60
    Check 'a shared entry stays in the shared bucket' ((Get-Starts '15-shared') -eq 0 -and (Wait-For { Test-Path "$q\pending-any\15-shared.ps1" } 20))
    Set-Link 'up'
    Check 'and runs once the link is steady' (Wait-For { Test-Path "$q\done\15-shared.ps1" })

    # The lost entries of 12-24 ended with exit code 0, so these do too.
    Add-Entry 'pending' '20-second' 'FAIL install (install.txt)' 0 -okAfter 3
    Check 'two lost installs, then a good one: done, on the third try' ((Wait-For { (Get-Starts '20-second') -eq 3 -and (Test-Path "$q\done\20-second.ps1") } 90))
    Check 'the void results are kept beside it' ((Test-Path "$q\results\20-second\result-install-1.txt") -and (Test-Path "$q\results\20-second\result-install-2.txt"))
    Add-Entry 'pending' '30-refused' $twice 1 'Failure [INSTALL_FAILED_NO_MATCHING_ABIS: Failed to extract]'
    Check 'the phone itself refused the app: failed at once, as before' ((Wait-For { Test-Path "$q\failed\30-refused.ps1" }) -and (Get-Starts '30-refused') -eq 1)
    Add-Entry 'pending' '40-app' 'FAIL the button is missing' 1
    Check 'an ordinary failure: failed at once, as before' ((Wait-For { Test-Path "$q\failed\40-app.ps1" }) -and (Get-Starts '40-app') -eq 1)

    Wait-Looks 4
    # The one behind goes in first, so the runner can never find the queue empty between the two.
    Set-Link 'down'; Wait-Looks 4; Add-Entry 'pending' '60-behind'; Add-Entry 'pending' '50-lost' $guard 0; Set-Link 'up'
    Check 'three lost installs: the runner stops by itself' ($run.WaitForExit(120000))
    Check 'after exactly three tries' ((Get-Starts '50-lost') -eq 3) "$(Get-Starts '50-lost')"
    Check 'no entry is used up' ((Test-Path "$q\pending\50-lost.ps1") -and (Test-Path "$q\pending\60-behind.ps1") -and (Get-Starts '60-behind') -eq 0)
    Check 'BLOCKED-note9.txt says the connection is unsteady' ((Test-Path $blocked) -and (Get-Content $blocked -Raw) -match 'BLOCKED.*unsteady')
    if (-not $run.HasExited) { $null = Stop-Runner $run }
    Add-Entry 'pending' '50-lost'
    $run = Start-Runner
    Check 'started again: the entries run and the note is gone' ((Wait-For { (Test-Path "$q\done\50-lost.ps1") -and (Test-Path "$q\done\60-behind.ps1") }) -and -not (Test-Path $blocked))
    Check 'STOP ends the runner' (Stop-Runner $run)
    $run = $null
} finally {
    if ($run) { $null = Stop-Runner $run }
    if ($fail) { Write-Output "kept for a look: $base"; Get-Content "$q\runner-note9.log" -ErrorAction SilentlyContinue | Select-Object -Last 15; Get-Content "$base\err.txt" -ErrorAction SilentlyContinue | Select-Object -First 8 }
    else { Remove-Item -LiteralPath $base -Recurse -Force -ErrorAction SilentlyContinue }
}
Write-Output "$pass passed, $fail failed"
exit $(if ($fail) { 1 } else { 0 })
