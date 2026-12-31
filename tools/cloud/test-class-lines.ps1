# Tests of class-lines.ps1 on made-up classes.txt files. Windows PowerShell or pwsh; no network.
. (Join-Path $PSScriptRoot "class-lines.ps1")
$script:bad = 0

function Check([string] $what, $got, [string[]] $want) {
    $got = @($got) -join "`n"
    if ($got -ceq ($want -join "`n")) { Write-Host "ok   $what" }
    else { $script:bad++; Write-Host "FAIL $what`n--- got`n$got`n--- want`n$($want -join "`n")" }
}

$partly = 'PARTLY RUN a.Two (2 methods run, 1 left out)', '     left out: b: needs Android 10 (its toasts) or newer'
$notRun = @('NOT RUN a.Three (0 methods run, 1 left out): emulators only')
$fail = 'FAIL a.Four (1 failed; 1 method run, 1 left out)', '     failed: a: no', '     left out: b: x'
Check "all passed: nothing to say" (Get-ClassLines 'PASS a.One (2 methods)', 'PASS a.Two (1 method)') @()
Check "each kind with its reasons, and no PASS" (Get-ClassLines (@('PASS a.One (2 methods)') + $partly + 'PASS a.Five (1 method)' + $notRun + $fail)) ($partly + $notRun + $fail)
Check "a line under a PASS is not another class's" (Get-ClassLines ($partly + 'PASS a.One (1 method)' + '     something')) $partly
Check "an old run's SKIP still shows" (Get-ClassLines 'SKIP a.One (SKIPPED: x)', 'PASS a.Two') 'SKIP a.One (SKIPPED: x)'
$known = 'KNOWN FAULT, still there: a.Six#b: drawn in software', '     left out: c: x'
Check "a known fault still shows" (Get-ClassLines (@('PASS a.One (2 methods)') + $known + 'PASS a.Five (1 method)')) $known
$new = 'NOTE the emulator died before a.Two: booted once more in 71 s, and the part went on', 'NEVER RAN a.Nine: the emulator died twice', 'FROZE a.One: TextLabActivity did not answer for 10 s or more, waited out'
Check "a second boot, what never ran and a freeze under a PASS" (Get-ClassLines (@('PASS a.One (2 methods)') + $new + 'PASS a.Two (1 method)')) $new
Check "an empty file" (Get-ClassLines @()) @()

$dir = Join-Path ([IO.Path]::GetTempPath()) "joy-class-lines-$PID"
foreach ($n in '1', '2', 'older', 'empty', 'slow', 'fast') { New-Item -ItemType Directory -Force (Join-Path $dir "avatar-emulator-$n") | Out-Null }
$utf8 = New-Object Text.UTF8Encoding $false
$pi = [string][char]0x201C + 'Moons' + [char]0x201D
[IO.File]::WriteAllText("$dir/avatar-emulator-1/classes.txt", "PASS a.One (1 method)`n$($partly -join "`n")`n", $utf8)
[IO.File]::WriteAllText("$dir/avatar-emulator-2/classes.txt", "NOT RUN a.Six (0 methods run, 1 left out): no $pi here`n", $utf8)
[IO.File]::WriteAllText("$dir/avatar-emulator-older/classes.txt", "FAIL a.Old (1 failed)`n", $utf8)     # another run, fetched a minute ago
Check "the folders just fetched, their letters whole; one without the file is passed over" (Get-FetchedClassLines $dir 'avatar-emulator-1', 'avatar-emulator-2', 'avatar-emulator-empty') ($partly + "NOT RUN a.Six (0 methods run, 1 left out): no $pi here")
Check "nothing was fetched: not a word of the older runs" (Get-FetchedClassLines $dir @()) @()

foreach ($n in 'part', 'count') { New-Item -ItemType Directory -Force "$dir/avatar-emulator-$n" | Out-Null }
[IO.File]::WriteAllText("$dir/avatar-emulator-part/COUNT.txt", "3 classes: 3 passed, 0 failed, 0 known, 0 never ran`n", $utf8)
[IO.File]::WriteAllText("$dir/avatar-emulator-count/COUNT.txt", "241 classes: 200 passed, 1 failed, 0 known, 40 never ran`n", $utf8)
$none = 'NO COUNT came with this run: nothing says that every class of its list ran'
Check "the count of one run" (Get-CountLine $dir 'avatar-emulator-part') '3 classes: 3 passed, 0 failed, 0 known, 0 never ran'
Check "the count of a full run is the whole's, not a part's" (Get-CountLine $dir 'avatar-emulator-part', 'avatar-emulator-count') '241 classes: 200 passed, 1 failed, 0 known, 40 never ran'
Check "a full run without its count says so" (Get-CountLine $dir 'avatar-emulator-part', 'avatar-emulator-1') $none
Check "nothing came: no count" (Get-CountLine $dir @()) $none

$pat = "W/x86/PAT (    0): map pfn RAM range req write-combining, got write-back`n"
$late = 'FAIL a.Late (out of time in b; 0 methods run, 0 left out)'
$slow = "slow machine: $SlowFrom map pfn warnings"
[IO.File]::WriteAllText("$dir/avatar-emulator-fast/logcat-live.txt", "I/Other: x`n$pat", $utf8)
[IO.File]::WriteAllText("$dir/avatar-emulator-slow/logcat-live.txt", $pat * $SlowFrom, $utf8)
Check "a fast machine" (Get-MachineLine "$dir/avatar-emulator-fast") 'fast machine: 1 map pfn warning'
Check "no log: nothing is known" (Get-MachineLine "$dir/avatar-emulator-1") @()
Check "a slow machine" (Get-MachineLine "$dir/avatar-emulator-slow") $slow
foreach ($l in $late, 'NOT RUN a.Six (0 methods run, 0 left out): x', '     failed: b: timed out after 20 s') {
    [IO.File]::WriteAllText("$dir/avatar-emulator-slow/classes.txt", "$l`n", $utf8)
    Check "a slow machine, to be repeated: $($l.Trim().Substring(0, 9))" (Get-MachineLine "$dir/avatar-emulator-slow") "$slow; repeat once before reading code"
}
[IO.File]::WriteAllText("$dir/avatar-emulator-slow/classes.txt", "$late`n", $utf8)
Check "a slow machine stands above its own classes, a fast one is not told again" (Get-FetchedClassLines $dir 'avatar-emulator-fast', 'avatar-emulator-slow') "$slow; repeat once before reading code", $late
Check "one machine only: its line was printed just above" (Get-FetchedClassLines $dir 'avatar-emulator-slow') $late
Remove-Item -LiteralPath $dir -Recurse -Force
Write-Host "class lines: $($script:bad) failed"
exit $(if ($script:bad) { 1 } else { 0 })
