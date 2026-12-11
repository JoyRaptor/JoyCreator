# Tests the adb focus-guard shim with no phone: builds AdbShim.cs and FakeAdb.cs into a temp folder and runs the shim
# against canned `dumpsys` answers. Prints PASS/FAIL per case and exits 1 if any case fails.
# Run:  powershell -NoProfile -ExecutionPolicy Bypass -File tools\phone-queue\adbshim\test-shim.ps1
$ErrorActionPreference = "Stop"
$csc = Join-Path $env:WINDIR "Microsoft.NET\Framework64\v4.0.30319\csc.exe"
$work = Join-Path $env:TEMP ("adbshim-test-" + [guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Force $work | Out-Null
& $csc /nologo /target:exe "/out:$work\shim.exe" (Join-Path $PSScriptRoot "AdbShim.cs") | Out-Null
if ($LASTEXITCODE -ne 0) { throw "csc failed on AdbShim.cs" }
& $csc /nologo /target:exe "/out:$work\fakeadb.exe" (Join-Path $PSScriptRoot "FakeAdb.cs") | Out-Null
if ($LASTEXITCODE -ne 0) { throw "csc failed on FakeAdb.cs" }
$env:JB_REAL_ADB = "$work\fakeadb.exe"
$env:JB_FOCUS_GUARD = "com.fadcam.beta"
$env:JB_FOCUS_LOG = ""
$app = "  mResumedActivity: ActivityRecord{8bca0ae u0 com.fadcam.beta/com.fadcam.ui.faditor.FaditorEditorActivity t22544}"
$other = "  mResumedActivity: ActivityRecord{1 u0 com.sec.android.app.launcher/.activities.LauncherActivity t1}"
$cases = @(
    @{ Name = "app window in front: tap sent"; Win = "  mCurrentFocus=Window{1 u0 com.fadcam.beta/com.fadcam.ui.faditor.FaditorEditorActivity}"; Act = $app; Sent = $true },
    @{ Name = "launcher in front: tap refused"; Win = "  mCurrentFocus=Window{1 u0 com.sec.android.app.launcher/.activities.LauncherActivity}"; Act = $other; Sent = $false },
    @{ Name = "app's PopupWindow (focus names no package), app resumed: tap sent"; Win = "  mCurrentFocus=Window{2 u0 PopupWindow:5d1e2c}"; Act = $app; Sent = $true },
    @{ Name = "no focus at all, app resumed: tap sent"; Win = "  mCurrentFocus=null"; Act = $app; Sent = $true },
    @{ Name = "no focus, launcher resumed: tap refused"; Win = "  mCurrentFocus=null"; Act = $other; Sent = $false },
    @{ Name = "no focus, nothing resumed: tap refused"; Win = "  mCurrentFocus=null"; Act = ""; Sent = $false },
    @{ Name = "PopupWindow over another app: tap refused"; Win = "  mCurrentFocus=Window{2 u0 PopupWindow:77}"; Act = $other; Sent = $false }
)
$fail = 0
foreach ($c in $cases) {
    $env:FAKE_WINDOW = $c.Win; $env:FAKE_ACTIVITIES = $c.Act
    $out = (& "$work\shim.exe" -s TESTSERIAL shell input tap 10 20 | Out-String)
    $sent = $out -match 'SENT .*input tap 10 20'
    if ($sent -eq $c.Sent) { Write-Host "PASS $($c.Name)" } else { Write-Host "FAIL $($c.Name) (shim said: $($out.Trim()))"; $fail++ }
}
$env:FAKE_WINDOW = "  mCurrentFocus=null"; $env:FAKE_ACTIVITIES = $other
$out = (& "$work\shim.exe" -s TESTSERIAL shell dumpsys battery | Out-String)
if ($out -match 'SENT .*dumpsys battery') { Write-Host "PASS non-touch call passes straight through" } else { Write-Host "FAIL non-touch call blocked ($($out.Trim()))"; $fail++ }
Remove-Item -LiteralPath $work -Recurse -Force
Write-Host "$($cases.Count + 1 - $fail) passed, $fail failed"
if ($fail -gt 0) { exit 1 }
