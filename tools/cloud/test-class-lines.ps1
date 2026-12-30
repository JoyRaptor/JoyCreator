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
Check "an empty file" (Get-ClassLines @()) @()

$dir = Join-Path ([IO.Path]::GetTempPath()) "joy-class-lines-$PID"
foreach ($n in 'avatar-emulator-1-none', 'avatar-emulator-2-none', 'avatar-emulator-old', 'avatar-emulator-empty', 'stu7-motion-emulator-1-none') { New-Item -ItemType Directory -Force (Join-Path $dir $n) | Out-Null }
$utf8 = New-Object Text.UTF8Encoding $false
$pi = [string][char]0x201C + 'Moons' + [char]0x201D
[IO.File]::WriteAllText("$dir/avatar-emulator-1-none/classes.txt", "PASS a.One (1 method)`n$($partly -join "`n")`n", $utf8)
[IO.File]::WriteAllText("$dir/avatar-emulator-2-none/classes.txt", "NOT RUN a.Six (0 methods run, 1 left out): no $pi here`n", $utf8)
[IO.File]::WriteAllText("$dir/avatar-emulator-old/classes.txt", "FAIL a.Old (1 failed)`n", $utf8)
(Get-Item "$dir/avatar-emulator-old/classes.txt").LastWriteTime = (Get-Date).AddHours(-4)
[IO.File]::WriteAllText("$dir/stu7-motion-emulator-1-none/classes.txt", ($fail -join "`n"), $utf8)
Check "the folders just fetched, their letters whole; an old one and one without the file are left" (Get-FetchedClassLines $dir "avatar-emulator-*") ($partly + "NOT RUN a.Six (0 methods run, 1 left out): no $pi here")
Check "the motion run's folder by its own name" (Get-FetchedClassLines $dir "stu7-motion-emulator-*") $fail
Remove-Item -LiteralPath $dir -Recurse -Force
Write-Host "class lines: $($script:bad) failed"
exit $(if ($script:bad) { 1 } else { 0 })
