# Tests of tests-summary.ps1 on made-up summaries. Windows PowerShell or pwsh; no network.
. (Join-Path $PSScriptRoot "tests-summary.ps1")
$script:bad = 0

function Check([string] $what, [string[]] $summary, [string[]] $want) {
    $got = @(Get-TestsEnd $summary) -join "`n"
    if ($got -ceq ($want -join "`n")) { Write-Host "ok   $what" }
    else { $script:bad++; Write-Host "FAIL $what`n--- got`n$got`n--- want`n$($want -join "`n")" }
}

$top = '### Tests @ x (x)', '', '| Suite | Result | Time | Count |', '|---|---|---|---|'
$leftOut = '### Not run, so not passed (2)', '', '- `jb-core` a.RealFilesTest.one skipped itself', '- `studio / roomecho` our sound: not set', ''
$leftSaid = 'NOT RUN, so not passed (2):', '  `jb-core` a.RealFilesTest.one skipped itself', '  `studio / roomecho` our sound: not set'

Check "a green run with work left out" ($top + '| studio | PASS | 1m 0s | 5 passed, 0 failed |' + '' + $leftOut + 'No failures.') (@('NO FAILING TESTS') + $leftSaid)
Check "a green run, nothing left out" ($top + '| studio | PASS | 1m 0s | 5 passed, 0 failed |' + '' + 'No failures.') 'NO FAILING TESTS'
$red = $top + '| jb-gl | FAIL | 1m 0s | 5 passed, 6 failed |' + '' + $leftOut + '### Failing tests (1)' + '' + '- `jb-gl` failed: 6 failed' + '' +
    '### Failures' + '' + '#### jb-gl' + '```' + '- `a line` of the test itself' + '### Not run' + '- `another` such line' + '```'
Check "a red run counts each kind by itself, and not the tests' own words" $red (@('FAILING TESTS (1); full messages and stacks are above:', '  `jb-gl` failed: 6 failed') + $leftSaid)
Check "a summary from before the left-out part" ($top + '| a | FAIL | 0m 1s | 1 failed |' + '' + '### Failing tests (1)' + '' + '- `a` one') @('FAILING TESTS (1); full messages and stacks are above:', '  `a` one')
Check "a red suite that names no test is not called green" ($top + '| a | FAIL | 0m 1s | 1 failed |' + '| b | PASS | 0m 1s | 1 passed |') 'FAILED, with no test named: a; see above'
Check "a summary without a table is not called green" @('') 'NO RESULTS in this summary'
Write-Host "summary of a tests run: $($script:bad) failed"
exit $(if ($script:bad) { 1 } else { 0 })
