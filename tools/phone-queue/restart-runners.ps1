# Restart the phone-queue runners ONE SLOT AT A TIME, each as soon as THAT slot is between entries (12-11), so a long entry on one
# device never keeps the other two idle. Usage: powershell -File restart-runners.ps1 [-Slots note9,tablet,fold] [-WaitMin 40]
# For each slot: create STOP-<slot> (the runner finishes its entry, sees it and exits), wait for that runner process to end, remove the
# file, start a fresh runner from run-queue.ps1. Only run-queue processes for that slot are touched. A slot whose runner is still alive
# after -WaitMin keeps its STOP-<slot> file and is reported (nothing is killed).
param([string[]]$Slots = @('note9', 'tablet', 'fold'), [int]$WaitMin = 40, [string]$Root = 'C:\Temp\phone-queue')
$jobs = foreach ($slot in $Slots) {
    Start-Job -ArgumentList $slot, $WaitMin, $Root -ScriptBlock {
        param($slot, $waitMin, $root)
        $ids = @(Get-CimInstance Win32_Process -Filter "Name like 'powershell%'" | Where-Object { $_.CommandLine -match 'run-queue\.ps1' -and $_.CommandLine -match "-Slot\s+$slot\b" } | ForEach-Object ProcessId)
        $stop = Join-Path $root "STOP-$slot"
        if ($ids.Count -gt 0) {
            '' | Out-File $stop
            $deadline = (Get-Date).AddMinutes($waitMin)
            while ((Get-Date) -lt $deadline -and (Get-Process -Id $ids -ErrorAction SilentlyContinue)) { Start-Sleep -Seconds 10 }
            if (Get-Process -Id $ids -ErrorAction SilentlyContinue) { return "${slot}: runner still alive after $waitMin min; STOP-$slot left in place" }
        }
        Remove-Item $stop -Force -ErrorAction SilentlyContinue
        Start-Process powershell -ArgumentList '-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', (Join-Path $root 'run-queue.ps1'), '-Slot', $slot -WindowStyle Minimized
        "${slot}: restarted at $(Get-Date -Format 'HH:mm:ss')"
    }
}
$jobs | Wait-Job | Receive-Job
$jobs | Remove-Job
