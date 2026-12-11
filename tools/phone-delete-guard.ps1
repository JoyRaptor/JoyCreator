# Delete guard for tools/phone.ps1 (12-10, after queue entry 306 nearly deleted ~1300 of the owner's real videos: a short "before" list made
# every existing file look new). Dot-sourced by phone.ps1; every `adb shell ...` / `exec-out ...` that deletes goes through
# Get-DeleteRefusal BEFORE anything is sent. Returns $null when the command is not a delete or is allowed, else the reason it is refused.
#
# Rules (a guard in each script is not enough, so it lives in the shared tool):
#   1. rm / rmdir / unlink / shred / find -delete / -exec: no wildcards (* ? [), no directories, no -r/-R/--recursive, at most 10 paths.
#   2. Only a path whose file name contains TEST (case-sensitive), or the agent take "/sdcard/Joy Creator/(Camera|Front camera) <date> <time>.mp4"
#      that was written inside this entry's run window (JB_RUN_START = the runner's start time, epoch seconds; no window = refused).
#   3. The tablet and the Fold ($Strict): only names containing TEST, no take pattern.
# A segment that cannot be parsed is refused, never guessed at.

function Split-ShellWords([string]$text) {
    $words = New-Object System.Collections.Generic.List[string]
    $sb = New-Object System.Text.StringBuilder
    $quote = [char]0; $has = $false
    foreach ($ch in $text.ToCharArray()) {
        if ($quote -ne [char]0) {
            if ($ch -eq $quote) { $quote = [char]0 } else { [void]$sb.Append($ch) }
        } elseif ($ch -eq "'" -or $ch -eq '"') { $quote = $ch; $has = $true }
        elseif ([char]::IsWhiteSpace($ch)) { if ($has -or $sb.Length -gt 0) { $words.Add($sb.ToString()); [void]$sb.Clear(); $has = $false } }
        else { [void]$sb.Append($ch) }
    }
    if ($has -or $sb.Length -gt 0) { $words.Add($sb.ToString()) }
    return ,$words.ToArray()
}

# $ArgList = what phone.ps1 passes to adb (first element shell or exec-out). $AgeOf = scriptblock { param($path) -> age in seconds of that
# file on the device, or $null if it cannot be read }. $RunSeconds = seconds since the entry started ($null = no window).
function Get-DeleteRefusal {
    param([string[]]$ArgList, [bool]$Strict, [scriptblock]$AgeOf, $RunSeconds)
    $first = -1
    for ($i = 0; $i -lt $ArgList.Count; $i++) { if ($ArgList[$i] -eq "shell" -or $ArgList[$i] -eq "exec-out") { $first = $i; break } }
    if ($first -lt 0 -or $first -ge $ArgList.Count - 1) { return $null }
    # rebuild the command exactly as the device shell will see it (an argument with whitespace is single-quoted by phone.ps1)
    $parts = @()
    foreach ($a in @($ArgList | Select-Object -Skip ($first + 1))) {
        $t = "$a"
        if ($t -match '\s' -and $ArgList.Count - $first - 1 -ge 2) { $t = "'" + $t.Replace("'", "'\''") + "'" }
        $parts += $t
    }
    $cmd = $parts -join " "
    $verb = '(^|[\s;&|(`''"])(rm|rmdir|unlink|shred)(?=\s|$|[;&|)''"])'
    $isDelete = ($cmd -match $verb) -or ($cmd -match '(^|\s)-delete(\s|$)') -or ($cmd -match '(^|\s)-exec(dir)?\s+\S*(rm|rmdir|unlink|shred)(\s|$)')
    if (-not $isDelete) { return $null }
    if ($cmd -match '(^|\s)-delete(\s|$)' -or $cmd -match '(^|\s)-exec(dir)?\s') { return "find -delete / -exec is never allowed" }
    $paths = New-Object System.Collections.Generic.List[string]
    foreach ($seg in ($cmd -split '[;&|]+')) {
        $m = [regex]::Match($seg, $verb)
        if (-not $m.Success) { continue }
        $rest = $seg.Substring($m.Index + $m.Length).TrimEnd("'", '"', ')', ' ')
        if ($m.Groups[2].Value -eq "rmdir") { return "rmdir (a directory) is never allowed" }
        foreach ($w in (Split-ShellWords $rest)) {
            if ($w -eq "--") { continue }
            if ($w -match '^-') {
                if ($w -match '^--recursive$' -or $w -match '^-[a-zA-Z]*[rR][a-zA-Z]*$') { return "recursive delete (-r) is never allowed" }
                continue
            }
            $paths.Add($w)
        }
    }
    if ($paths.Count -eq 0) { return "a delete with no path I can read is refused" }
    if ($paths.Count -gt 10) { return "$($paths.Count) paths in one delete (the limit is 10)" }
    foreach ($p in $paths) {
        if ($p -match '[*?\[]') { return "wildcard in '$p'" }
        if ($p -match '(^|/)\.\.(/|$)') { return "'..' in '$p'" }
        if ($p -match '\$|`') { return "shell expansion in '$p'" }
        if ($p -match '/$' -or $p -eq "/" -or $p -eq ".") { return "'$p' looks like a directory" }
        $leaf = $p.Substring($p.LastIndexOf('/') + 1)
        if ($leaf -cmatch 'TEST') { continue }
        $take = ($p -match '^(/sdcard|/storage/emulated/0)/Joy Creator/(Camera|Front camera) [^/]+\.mp4$')
        if ($Strict) { return "'$leaf': on the tablet and the Fold only names containing TEST can be deleted" }
        if (-not $take) { return "'$leaf' is not an agent file (the name must contain TEST, or be an agent take under Joy Creator)" }
        if ($null -eq $RunSeconds) { return "'$leaf': no run window (JB_RUN_START not set), so a take cannot be deleted" }
        $age = if ($AgeOf) { & $AgeOf $p } else { $null }
        if ($null -eq $age) { return "'$leaf': cannot read its age on the phone" }
        if ([double]$age -gt ([double]$RunSeconds + 30)) { return "'$leaf' is older than this run ($([int]$age) s old, run is $([int]$RunSeconds) s): not made by this entry" }
    }
    return $null
}
