# The end of what cloud-build.ps1 prints for a "tests" run: the failing tests once more, and apart from them what was left out.
# Its own file, so that test-tests-summary.ps1 can try it on made-up summaries (written by tools/cloud/run-tests.sh).

function Get-TestsEnd([string[]] $lines) {
    $failing = @(); $left = @(); $red = @(); $part = ""
    foreach ($l in $lines) {
        if ($l.StartsWith("### Failures")) { break }          # from here on it is the tests' own words
        if ($l.StartsWith("### ")) { $part = $l; continue }
        if ($l -match '^\| (\S+) \| FAIL \|') { $red += $Matches[1] }
        if (-not $l.StartsWith('- `')) { continue }            # (not -like: a backtick escapes there)
        if ($part.StartsWith("### Not run")) { $left += $l.Substring(2) } else { $failing += $l.Substring(2) }
    }
    if ($failing.Count -gt 0) {
        "FAILING TESTS ($($failing.Count)); full messages and stacks are above:"
        $failing | ForEach-Object { "  $_" }
    } elseif ($red.Count -gt 0) {
        "FAILED, with no test named: $($red -join ', '); see above"
    } elseif ($lines -match '^\| \S+ \| (PASS|PARTLY|NOT RUN) \|') {
        "NO FAILING TESTS"
    } else {
        "NO RESULTS in this summary"
    }
    if ($left.Count -gt 0) {
        "NOT RUN, so not passed ($($left.Count)):"
        $left | ForEach-Object { "  $_" }
    }
}
