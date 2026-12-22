param([string]$Out)
# DEVICE: note9
# STALL-MIN: 5
# Reads the phone's own crash record of 12-22 01:47 (looking only), to name the screen behind the APP-theme row.
$ErrorActionPreference = "Continue"
$ph = "C:\+Projects\JoyCreator\.claude\worktrees\jb-checks-203373\tools\phone.ps1"
New-Item -ItemType Directory -Force $Out | Out-Null
$t = & $ph adb shell "dumpsys dropbox --print data_app_crash" 2>&1 | Out-String
Set-Content -LiteralPath (Join-Path $Out "crashes.txt") -Value $t
if ($t -match 'MaterialComponents') { Add-Content (Join-Path $Out "result.txt") "PASS record found" } else { Add-Content (Join-Path $Out "result.txt") "FAIL no record" }
