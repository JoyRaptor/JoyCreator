<#
Cloud "train": test several ready branches together with ONE build and ONE test run instead of one pair each.

  .\tools\cloud-train.ps1 claude/lane-a claude/lane-b claude/lane-c [-Suites studio] [-NoBuild] [-Fallback]

  1. Merges the branches, in the order given, onto origin/joy-creator in a throwaway worktree on C:.
     A branch that does not merge cleanly is left out and named (the train goes on without it).
  2. Pushes the result as train/<time> (its merge commits say [skip ci], so the push-triggered gates stay quiet:
     the runs below are the whole bill) and starts `tests` (-Suites, default studio) and, unless -NoBuild, one
     `defaultDebug` build for that commit.
  3. Green: prints the train commit. It lands nothing by itself; whoever lands (the orchestrator or each lane) can
     fast-forward joy-creator to it, or land the branches one by one knowing the batch passed together.
     Red: with -Fallback it starts the per-branch test runs (the old way) so each lane sees its own result;
     without it, it just says the train failed.
  Exit code: 0 = the train passed, 1 = it failed, 2 = it could not be made.

Only branches that are already pushed. Nothing here signs anything or touches a phone.
#>
param(
    [Parameter(Position = 0, ValueFromRemainingArguments = $true)] [string[]] $Branches = @(),
    [string] $Suites = "studio",
    [switch] $NoBuild,
    [switch] $Fallback
)
$ErrorActionPreference = "Stop"
if ($Branches.Count -eq 0) { Get-Content $PSCommandPath -TotalCount 22 | ForEach-Object { $_ -replace '^(<#|#>)$', '' }; exit 2 }
$here = Split-Path -Parent $PSCommandPath
$cloud = Join-Path $here "cloud-build.ps1"
$root = (& git rev-parse --show-toplevel)
& git fetch -q origin
$tip = (& git rev-parse origin/joy-creator)
$name = "train/" + (Get-Date -Format "MMdd-HHmmss")
$wt = Join-Path "C:\Temp" ("jc-" + $name.Replace("/", "-"))
if (-not (Test-Path "C:\Temp")) { Write-Host "C:\Temp is missing"; exit 2 }
Write-Host "train $name on origin/joy-creator $($tip.Substring(0, 9)): $($Branches -join ', ')"
& git worktree add -q --detach $wt $tip
if ($LASTEXITCODE -ne 0) { Write-Host "could not make the worktree on C:"; exit 2 }
$in = @(); $out = @()
try {
    Push-Location $wt
    foreach ($b in $Branches) {
        & git rev-parse --verify --quiet "origin/$b^{commit}" 2>$null | Out-Null
        if ($LASTEXITCODE -ne 0) { Write-Host "  left out $b : not pushed to origin"; $out += $b; continue }
        & git merge --no-ff -q -m "train: $b [skip ci]" "origin/$b" 2>&1 | Out-Null
        if ($LASTEXITCODE -ne 0) {
            & git merge --abort 2>$null
            Write-Host "  left out $b : does not merge cleanly with the others"; $out += $b
        } else { Write-Host "  in $b"; $in += $b }
    }
    if ($in.Count -eq 0) { Write-Host "nothing to put on the train"; exit 2 }
    $trainSha = (& git rev-parse HEAD)
    & git push -q origin "HEAD:refs/heads/$name"
    if ($LASTEXITCODE -ne 0) { Write-Host "could not push $name"; exit 2 }
} finally {
    Pop-Location
    & git worktree remove --force --force $wt 2>$null
}
Write-Host "train commit $($trainSha.Substring(0, 9)) pushed as $name ($($in.Count) branches, $($out.Count) left out)"
# The tests and the build run side by side; this waits for both through cloud-build.ps1.
$jobs = @()
$jobs += Start-Job -ArgumentList $cloud, $name, $Suites -ScriptBlock { param($c, $n, $s) & $c test $n $s *>&1 | Out-String; $global:LASTEXITCODE }
if (-not $NoBuild) { $jobs += Start-Job -ArgumentList $cloud, $name -ScriptBlock { param($c, $n) & $c run $n defaultDebug *>&1 | Out-String; $global:LASTEXITCODE } }
$null = Wait-Job $jobs
$bad = 0
foreach ($j in $jobs) {
    $r = @(Receive-Job $j)
    $text = ($r | Select-Object -SkipLast 1) -join "`n"
    $code = $r | Select-Object -Last 1
    Write-Host ($text -split "`n" | Select-Object -Last 14 | Out-String)
    if ("$code" -ne "0") { $bad++ }
}
if ($bad -eq 0) {
    Write-Host "TRAIN PASSED: $name @ $trainSha. Branches: $($in -join ', ')."
    if ($out.Count) { Write-Host "Not on it: $($out -join ', ')" }
    exit 0
}
Write-Host "TRAIN FAILED ($bad of $($jobs.Count) runs red): $name @ $trainSha"
if ($Fallback) {
    Write-Host "falling back to one test run per branch"
    foreach ($b in $in) { Write-Host "--- $b"; & $cloud test $b $Suites 2>&1 | Select-Object -Last 8 | ForEach-Object { Write-Host $_ } }
}
exit 1
