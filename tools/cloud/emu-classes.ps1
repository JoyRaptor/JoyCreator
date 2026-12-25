# For cloud-build.ps1 avatar-emu: are the named test classes really in that commit? A wrong name used to show only after the
# whole build, an hour or more later (12-25: PictureViewerTest without its package). Follows how
# .github/workflows/avatar-emulator.yml reads the names. Tests: tools/cloud/test-emu-classes.ps1.

$EmuWords = @("all", "draw", "room", "studio", "send", "hand", "face", "shoulders", "cameras")   # the workflow's own
$EmuHome = "cc.joycreator.avatar.emu"      # where it looks for one name without a package
$EmuRoots = ":(glob)app/src/androidTest*/*"

# The commit GitHub will build for this ref, brought here if it is only there; "" when it cannot be read.
function Get-EmuCommit([string] $ref) {
    $ErrorActionPreference = "Continue"    # git's words on stderr are not an error of ours
    if ($ref -match '^[0-9a-fA-F]{7,40}$' -and -not (& git rev-parse --verify --quiet "refs/remotes/origin/$ref" 2>$null)) {
        $here = "$(& git rev-parse --verify --quiet "$ref^{commit}" 2>$null)"
        if ($here) { return $here }
    }
    & git fetch --quiet --no-tags origin $ref 2>$null | Out-Null    # a branch may have moved since the last fetch
    if ($LASTEXITCODE -ne 0) { return "" }
    return "$(& git rev-parse --verify --quiet "FETCH_HEAD^{commit}" 2>$null)"
}

# The full names of the classes called $name, whatever file they are in; in one package, or anywhere in the emulator tests.
function Find-EmuClass([string] $sha, [string] $name, [string] $package = "") {
    $ErrorActionPreference = "Continue"
    $in = if ($package) { "$EmuRoots/$($package -replace '\.', '/')/*" } else { "$EmuRoots/**" }
    $files = @(& git grep -l -E "(^|[^A-Za-z0-9_.])(class|object)[[:space:]]+$name([^A-Za-z0-9_]|`$)" $sha -- $in 2>$null)
    foreach ($f in $files) {
        if ($f -match '^[^:]+:app/src/androidTest[^/]*/[^/]+/(.+)/[^/]+\.(java|kt)$') { ($Matches[1] -replace '/', '.') + ".$name" }
    }
}

# What is wrong with these names at that commit, in words; nothing when all is well.
function Test-EmuClasses([string] $sha, [string] $tests) {
    $ErrorActionPreference = "Continue"
    if (-not $tests -or $tests -cin $EmuWords) { return }
    $whole = $tests -match '[.,]'          # then the workflow takes every name as it stands
    if ($whole -and $tests -notmatch '^[A-Za-z][A-Za-z0-9_.,#]+$') {
        "'$tests': with a package or a comma the workflow takes only letters, digits, dots, commas and # for one method (no spaces; more than one name: in quotes)"
        return
    }
    foreach ($one in ($tests -split ',' | Where-Object { $_ })) {
        $class, $method = $one -split '#', 2
        if ($class -notmatch '^[A-Za-z_][A-Za-z0-9_.]*$') { "'$one' is not the name of a class"; continue }
        $dot = $class.LastIndexOf('.')
        $name = $class.Substring($dot + 1)
        $package = if ($dot -gt 0) { $class.Substring(0, $dot) } elseif ($whole) { "" } else { $EmuHome }
        if ($package -and @(Find-EmuClass $sha $name $package).Count) {
            if ($method) {
                & git grep -q -E "[^A-Za-z0-9_]$([regex]::Escape($method))[[:space:]]*\(" $sha -- "$EmuRoots/**" 2>$null
                if ($LASTEXITCODE -ne 0) { "${class}: no test in it is called $method" }
            }
            continue
        }
        $else = @(Find-EmuClass $sha $name | Sort-Object -Unique)
        $where = if ($package) { "is not in $package" } elseif ($name -cin $EmuWords) { "cannot stand in a list" } else { "needs its package in a list" }
        if ($else.Count) { "$name $where. Use its full name: $($else -join ' or ')" }
        else { "$name $where$(if ($name -cnotin $EmuWords) { ", nor anywhere else under app/src/androidTest" })" }
    }
}

# Called before anything is started: refuses a wrong name; a ref it cannot read is said, and is no reason to refuse.
function Assert-EmuClasses([string] $ref, [string] $tests) {
    if (-not $tests -or $tests -cin $EmuWords) { return }
    $sha = Get-EmuCommit $ref
    if (-not $sha) { Write-Host "WARNING: could not read '$ref' here, so the test names are NOT checked: $tests"; return }
    $wrong = @(Test-EmuClasses $sha $tests)
    if ($wrong.Count) { throw "nothing started, wrong test name at $($sha.Substring(0, 9)):`n  $($wrong -join "`n  ")" }
    Write-Host "test names found at $($sha.Substring(0, 9)): $tests"
}
