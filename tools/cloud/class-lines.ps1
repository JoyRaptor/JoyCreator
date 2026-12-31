# What cloud-build.ps1 prints of an emulator run's classes.txt (written by tools/cloud/class_result.py): every class that is not a
# plain PASS, with the reasons under it. Its own file, so that test-class-lines.ps1 can try it.

function Get-ClassLines([string[]] $lines) {
    $told = $false
    foreach ($l in $lines) {
        if ($l -cmatch '^(FAIL|KNOWN FAULT,|PARTLY RUN|NOT RUN|NEVER RAN|FROZE|NOTE|SKIP) ') { $told = $true; $l }      # NOTE: a second boot; SKIP: a run from before 12-30
        elseif ($l -match '^\s+\S') { if ($told) { $l } }                              # "     left out: ...", "     failed: ..."
        else { $told = $false }
    }
}

# The kind of machine a fetched run had, counted in its log: the words and the number of machine() in class_result.py (its test compares
# the number). Nothing when there is no log. Here too, so that it works for every run and without python.
$SlowFrom = 50000
function Get-MachineLine([string] $folder) {
    $log = Join-Path $folder "logcat-live.txt"
    if (-not (Test-Path -LiteralPath $log) -or (Get-Item -LiteralPath $log).Length -eq 0) { return }
    $n = 0
    foreach ($l in [IO.File]::ReadLines($log)) { if ($l.Contains("map pfn")) { $n++ } }
    $count = "$n map pfn warning$(if ($n -ne 1) { 's' })"
    if ($n -lt $SlowFrom) { return "fast machine: $count" }
    $classes = Join-Path $folder "classes.txt"
    $late = (Test-Path -LiteralPath $classes) -and
        @((Get-Content -LiteralPath $classes -Encoding UTF8) -cmatch '^NOT RUN |^FAIL .*\bout of time in |^ +failed: .*\btimed out\b').Count
    "slow machine: $count$(if ($late) { '; repeat once before reading code' })"
}

# The class lines of the artifact folders named, and of no other: older runs lie beside them in build\cloud. Where a run
# brought several (a full one has eight machines), a slow one is told of again above its own classes.
function Get-FetchedClassLines([string] $dir, [string[]] $names) {
    foreach ($n in $names) {
        $folder = Join-Path $dir $n
        if ($names.Count -gt 1) { Get-MachineLine $folder | Where-Object { $_ -like "slow machine*" } }
        $classes = Join-Path $folder "classes.txt"
        if (Test-Path -LiteralPath $classes) { Get-ClassLines (Get-Content -LiteralPath $classes -Encoding UTF8) }
    }
}

# The last line of all: "N classes: P passed, F failed, K known, R never ran". A full run's is made by its job "count", from all parts.
function Get-CountLine([string] $dir, [string[]] $names) {
    $own = @($names | Where-Object { $_ -like "*-count" })
    if ($own.Count -eq 0 -and @($names).Count -eq 1) { $own = @($names) }
    foreach ($n in $own) {
        $file = Join-Path (Join-Path $dir $n) "COUNT.txt"
        if (Test-Path -LiteralPath $file) { Get-Content -LiteralPath $file -Encoding UTF8; return }
    }
    "NO COUNT came with this run: nothing says that every class of its list ran"
}
