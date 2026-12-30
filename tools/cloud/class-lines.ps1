# What cloud-build.ps1 prints of an emulator run's classes.txt (written by tools/cloud/class_result.py): every class that is not a
# plain PASS, with the reasons under it. Its own file, so that test-class-lines.ps1 can try it.

function Get-ClassLines([string[]] $lines) {
    $told = $false
    foreach ($l in $lines) {
        if ($l -cmatch '^(FAIL|KNOWN FAULT,|PARTLY RUN|NOT RUN|SKIP) ') { $told = $true; $l }      # SKIP: a run from before 12-30
        elseif ($l -match '^\s+\S') { if ($told) { $l } }                              # "     left out: ...", "     failed: ..."
        else { $told = $false }
    }
}

# The same for every artifact folder of this name that was fetched within the last three hours.
function Get-FetchedClassLines([string] $dir, [string] $name) {
    Get-ChildItem $dir -Directory -Filter $name | ForEach-Object { Join-Path $_.FullName "classes.txt" } |
        Where-Object { (Test-Path $_) -and (Get-Item $_).LastWriteTime -gt (Get-Date).AddHours(-3) } |
        ForEach-Object { Get-ClassLines (Get-Content $_ -Encoding UTF8) }
}
