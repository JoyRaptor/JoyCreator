<#
  new-worktree.ps1 - make a git worktree safely (12-09: worktree adds on D: hung; D: is exFAT on removable media).

  Usage:
    .\tools\new-worktree.ps1 -Name <short-name> [-Branch <new-branch>] [-Base origin/joy-creator] [-TimeoutSec 180]
    .\tools\new-worktree.ps1 -Remove <short-name>      # after your work has landed

  Puts the worktree at C:\Temp\jc-<name> and refuses any other drive (D: is exFAT: git checkouts on it hang).
  Runs `git worktree add` with a timeout; on a timeout it kills the git processes it started, prunes and removes the
  half-made folder, and exits 1 with a plain message. Prints the folder when done. Run it from any worktree of the repo.
#>
param(
    [string] $Name,
    [string] $Branch = "",
    [string] $Base = "origin/joy-creator",
    [int] $TimeoutSec = 180,
    [string] $Remove = "",
    [string] $Root = "C:\Temp"
)
$ErrorActionPreference = "Stop"
if (-not $Root.StartsWith("C:", [StringComparison]::OrdinalIgnoreCase)) {
    Write-Host "REFUSED: worktrees go on C: (C:\Temp\jc-<name>). D: is exFAT and hangs git checkouts." -ForegroundColor Red; exit 1
}
if ($Remove) {
    $dir = Join-Path $Root ("jc-" + $Remove)
    if (-not (Test-Path -LiteralPath $dir)) { Write-Host "no such worktree: $dir"; exit 0 }
    git worktree remove --force --force $dir 2>&1 | Out-Null   # twice: also removes a worktree locked "initializing"
    if (Test-Path -LiteralPath $dir) { Remove-Item -LiteralPath $dir -Recurse -Force -ErrorAction SilentlyContinue }
    git worktree prune
    Write-Host "removed $dir"; exit 0
}
if (-not $Name -or $Name -notmatch '^[A-Za-z0-9._-]+$') { Write-Host "give -Name <letters, digits, - . _>" -ForegroundColor Red; exit 1 }
$dir = Join-Path $Root ("jc-" + $Name)
if (Test-Path -LiteralPath $dir) { Write-Host "already exists: $dir" -ForegroundColor Red; exit 1 }
git fetch -q origin 2>&1 | Out-Null
$gitArgs = @("worktree", "add", "-q")
if ($Branch) { $gitArgs += @("-b", $Branch, $dir, $Base) } else { $gitArgs += @("--detach", $dir, $Base) }
$p = Start-Process git -ArgumentList $gitArgs -NoNewWindow -PassThru
if (-not $p.WaitForExit($TimeoutSec * 1000)) {
    # kill the tree we started (git worktree add spawns checkout children)
    Get-CimInstance Win32_Process -Filter "ParentProcessId=$($p.Id)" -ErrorAction SilentlyContinue | ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }
    Stop-Process -Id $p.Id -Force -ErrorAction SilentlyContinue
    Start-Sleep 2
    git worktree remove --force --force $dir 2>&1 | Out-Null
    if (Test-Path -LiteralPath $dir) { Remove-Item -LiteralPath $dir -Recurse -Force -ErrorAction SilentlyContinue }
    git worktree prune
    Write-Host "TIMED OUT after $TimeoutSec s, cleaned up. Check for a stuck git process or index.lock and retry." -ForegroundColor Red; exit 1
}
if ($p.ExitCode -ne 0) { Write-Host "git worktree add failed (exit $($p.ExitCode))" -ForegroundColor Red; exit 1 }
Write-Host $dir
