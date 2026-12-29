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

# The files ("commit:path") with a class called $name; in one package, or anywhere in the emulator tests.
function Find-EmuFile([string] $sha, [string] $name, [string] $package = "") {
    $ErrorActionPreference = "Continue"
    $in = if ($package) { "$EmuRoots/$($package -replace '\.', '/')/*" } else { "$EmuRoots/**" }
    & git grep -l -E "(^|[^A-Za-z0-9_.])(class|object)[[:space:]]+$name([^A-Za-z0-9_]|`$)" $sha -- $in 2>$null
}

# The full names of the classes called $name, whatever file they are in.
function Find-EmuClass([string] $sha, [string] $name, [string] $package = "") {
    foreach ($f in @(Find-EmuFile $sha $name $package)) {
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

# Native code the emulator's ARM translator dies on (SIGILL in libndk_translation): FFmpeg/FFprobe, the face engine, the
# voice cleaner. Whether a test meets it cannot be read from the code: most get there through the app (the Library measuring
# a film, a sound's Details), and of the seven classes that died on 12-25 only two name such a library. So only a mark in the
# test's own file refuses, in a comment line that starts with it:    EMU-ARM-ONLY: why
# Naming the library in the code only warns, and not even that when the test asks for the processor (SUPPORTED_ABIS).
$EmuMark = '^\s*(//|/?\*+)\s*EMU-ARM-ONLY:\s*(?<why>.*?)\s*(\*/)?\s*$'
$EmuArm = '\b(com\.arthenica|FF(mpeg|probe)Kit\w*|com\.google\.mediapipe|MediaPipe[A-Z]\w*|FaceTracker|ai\.onnxruntime)\b'

# For names already found right: one entry per class that is marked (Marked, Why) or uses such a library itself (Why).
function Get-EmuArmUses([string] $sha, [string] $tests) {
    $ErrorActionPreference = "Continue"
    foreach ($one in ($tests -split ',' | Where-Object { $_ })) {
        $class, $method = $one -split '#', 2
        $dot = $class.LastIndexOf('.')
        $package = if ($dot -gt 0) { $class.Substring(0, $dot) } else { $EmuHome }
        $lines = @(foreach ($f in @(Find-EmuFile $sha $class.Substring($dot + 1) $package)) { & git show $f 2>$null })
        $mark = @($lines | Where-Object { $_ -cmatch $EmuMark })
        if ($mark.Count) {
            $null = $mark[0] -cmatch $EmuMark
            # one method of a marked class may well be a harmless one: that is only said
            [pscustomobject]@{ Class = $class; Marked = -not $method; Why = "marked EMU-ARM-ONLY: $($Matches['why'])" }
            continue
        }
        $code = @($lines | Where-Object { $_ -notmatch '^\s*(//|/?\*)' } | ForEach-Object { $_ -replace '\s//.*$', '' })
        if ($code -cmatch '\bSUPPORTED_ABIS\b') { continue }
        $use = @($code | Where-Object { $_ -cmatch $EmuArm })
        if ($use.Count) { $null = $use[0] -cmatch "$EmuArm[\w.]*"; [pscustomobject]@{ Class = $class; Marked = $false; Why = "uses $($Matches[0])" } }
    }
}

# Called before anything is started: refuses a wrong name and a marked class; a ref it cannot read is said, and is no
# reason to refuse.
function Assert-EmuClasses([string] $ref, [string] $tests) {
    if (-not $tests -or $tests -cin $EmuWords) { return }
    $sha = Get-EmuCommit $ref
    if (-not $sha) { Write-Host "WARNING: could not read '$ref' here, so the test names are NOT checked: $tests"; return }
    $wrong = @(Test-EmuClasses $sha $tests)
    if ($wrong.Count) { throw "nothing started, wrong test name at $($sha.Substring(0, 9)):`n  $($wrong -join "`n  ")" }
    $arm = @(Get-EmuArmUses $sha $tests)
    $no = @($arm | Where-Object { $_.Marked } | ForEach-Object { "$($_.Class): $($_.Why)" })
    if ($no.Count) {
        throw ("nothing started: the emulator dies on ARM-only native code (SIGILL in libndk_translation):`n  $($no -join "`n  ")`n" +
            "Run it on a real phone; or hold that code back in the test, then take the mark out (tasks/AGENT_START.md).")
    }
    foreach ($a in $arm) {
        Write-Host "WARNING: $($a.Class) $($a.Why). The emulator dies on ARM-only native code (SIGILL in libndk_translation); started all the same."
    }
    Write-Host "test names found at $($sha.Substring(0, 9)): $tests"
}
