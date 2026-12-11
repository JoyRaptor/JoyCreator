# Offline test of tools/phone-delete-guard.ps1 (no phone needed): powershell -NoProfile -File tools\phone-delete-guard.test.ps1
. (Join-Path $PSScriptRoot "phone-delete-guard.ps1")
$fail = 0
function Check([string]$name, $expectRefused, [string[]]$argList, [bool]$strict = $false, $runSeconds = $null, $age = $null) {
    $ageOf = { param($p) $age }.GetNewClosure()
    $r = Get-DeleteRefusal -ArgList $argList -Strict $strict -AgeOf $ageOf -RunSeconds $runSeconds
    $refused = ($null -ne $r)
    if ($refused -eq $expectRefused) { Write-Host "ok   $name$(if ($r) { '  -> ' + $r })" }
    else { Write-Host "FAIL $name (expected refused=$expectRefused, got '$r')"; $script:fail++ }
}
$d = "/sdcard/Android/data/com.fadcam.beta/files"
# not deletes: untouched
Check "ls is not a delete" $false @("shell", "ls", "-l", "/sdcard/DCIM")
Check "touch is not a delete" $false @("shell", "touch", "$d/TEST_x.txt")
Check "dumpsys with 'rm' inside a word" $false @("shell", "dumpsys", "window", "|", "grep", "formatted")
Check "logcat" $false @("logcat", "-d")
# refused
Check "DCIM path" $true @("shell", "rm", "-f", "/sdcard/DCIM/Camera/20261210_101010.jpg")
Check "owner video" $true @("shell", "rm", "-f", "/sdcard/Joy Creator/Camera 2026-11-01 10.00.00.mp4")
Check "wildcard in a TEST dir" $true @("shell", "rm", "-f", "$d/TEST_*")
Check "wildcard one string" $true @("shell", "rm -f $d/*.png")
Check "recursive -r" $true @("shell", "rm", "-r", "$d/TEST_dir")
Check "recursive -rf" $true @("shell", "rm", "-rf", "$d/TEST_dir")
Check "rmdir" $true @("shell", "rmdir", "$d/TEST_dir")
Check "11 TEST paths" $true (@("shell", "rm", "-f") + (1..11 | ForEach-Object { "$d/TEST_$_.png" }))
Check "sh -c wrapped" $true @("shell", "sh", "-c", "rm -f /sdcard/DCIM/x.jpg")
Check "one string with a pipe" $true @("shell", "ls /sdcard; rm -f /sdcard/Movies/a.mp4")
Check "find -delete" $true @("shell", "find", "/sdcard/DCIM", "-name", "TEST_x", "-delete")
Check "find -exec rm" $true @("shell", "find", "/sdcard", "-exec", "rm", "{}", ";")
Check "dot-dot" $true @("shell", "rm", "-f", "$d/TEST_x/../../y.mp4")
Check "directory path" $true @("shell", "rm", "-f", "$d/TEST_dir/")
Check "take, no run window" $true @("shell", "rm", "-f", "/sdcard/Joy Creator/Camera 2026-12-10 10.00.00.mp4")
Check "take older than the run" $true @("shell", "rm", "-f", "/sdcard/Joy Creator/Camera 2026-12-10 10.00.00.mp4") $false 120 5000
Check "take, age unreadable" $true @("shell", "rm", "-f", "/sdcard/Joy Creator/Camera 2026-12-10 10.00.00.mp4") $false 120 $null
Check "take on the tablet/Fold" $true @("shell", "rm", "-f", "/sdcard/Joy Creator/Camera 2026-12-10 10.00.00.mp4") $true 120 5
Check "tablet: non-TEST" $true @("shell", "rm", "-f", "$d/zzSBone.png") $true 120 5
Check "non-TEST agent name (zzSBone)" $true @("shell", "rm", "-f", "$d/zzSBone.png")
# allowed
Check "TEST file" $false @("shell", "rm", "-f", "$d/TEST_probe.txt")
Check "TEST file with a space" $false @("shell", "rm", "-f", "/sdcard/Joy Creator/TEST doc 1210.md")
Check "10 TEST paths" $false (@("shell", "rm", "-f") + (1..10 | ForEach-Object { "$d/TEST_$_.png" }))
Check "TEST on the tablet" $false @("shell", "rm", "-f", "$d/TEST_probe.txt") $true
Check "TEST in one string" $false @("shell", "rm -f $d/TEST_probe.txt")
Check "take inside the run window (Note 9)" $false @("shell", "rm", "-f", "/sdcard/Joy Creator/Front camera 2026-12-10 10.00.00.mp4") $false 600 90
if ($fail -gt 0) { Write-Host "$fail check(s) FAILED"; exit 1 } else { Write-Host "all checks passed" }
