param([string]$Out)
# PORTABLE (any queue device). FR2-d step 1 (12-11): a take left in the app's OLD folder, files/FadCam/, is still listed in the Library
# and still opens after the build that moves new takes to files/Joy Creator/. A TEST clip (the app's own demo asset card1.mp4) is put
# in files/FadCam/Camera/Back/ as "FR2d-old-take.mp4"; the Library is searched for "FR2d"; a tap on it must open the player. The clip
# is removed at the end (only that one file). Nothing else in the folder is touched. (New takes landing in files/Joy Creator need
# no folder chosen, which a test device does not have: that half is proven on the emulator, capture_two_folders.)
$wt = "C:\+Projects\JoyCreator\.claude\worktrees\friendly-curie-e8c566"
$ph = "$wt\tools\phone.ps1"; $pkg = "com.fadcam.beta"
$apk = "C:\Temp\phone-queue\apk\fr2d-5af041acc\app-default-arm64-v8a-debug.apk"
$clip = "$wt\app\src\main\assets\demo\card1.mp4"
New-Item -ItemType Directory -Force $Out | Out-Null; $res = Join-Path $Out "result.txt"; Set-Content -Path $res -Value @() -Encoding utf8
. "C:\Temp\phone-queue\lib\mine-lib.ps1"
$dir = "/sdcard/Android/data/$pkg/files/FadCam/Camera/Back"
$name = "FR2d-old-take.mp4"
function Resumed { $o = (& $ph adb shell dumpsys activity activities | Out-String); if ($o -match 'ResumedActivity[^\r\n]*? ([\w\.]+/[\w\.]+)') { return $matches[1] } else { return "" } }

& $ph holds | Out-Null; if ($LASTEXITCODE -ne 0) { Add-Result "FAIL holds"; exit 0 }
if (-not (Test-Path $apk)) { Add-Result "FAIL no APK at $apk"; exit 0 }
& $ph install $apk | Out-File (Join-Path $Out "install.txt")
if (-not (Select-String -Path (Join-Path $Out "install.txt") -Pattern 'Success|skipped \(same build\)' -Quiet)) { Add-Result "FAIL install"; exit 0 }
$pp = ((& $ph adb shell pm path $pkg | Out-String).Trim() -split "`n" | Where-Object { $_ -match 'base\.apk' } | Select-Object -First 1) -replace '^package:',''
$remote = ((& $ph adb shell sha256sum ($pp.Trim()) | Out-String).Trim() -split '\s+')[0]
if ($remote -ne (Get-FileHash $apk -Algorithm SHA256).Hash.ToLower()) { Add-Result "FAIL GUARD: base.apk on the device is not the APK just installed"; exit 0 }
Add-Result "PASS install fr2d-5af041acc, base.apk sha256 matches"

try {
    & $ph shell-write "mkdir -p $dir" | Out-Null
    & $ph adb push $clip "$dir/$name" | Out-File (Join-Path $Out "push.txt")
    & $ph shell-write "touch -t 202611011000 $dir/$name" | Out-Null
    $ls = (& $ph adb shell ls -l $dir | Out-String); $ls | Out-File (Join-Path $Out "old-folder.txt")
    if ($ls -notmatch [regex]::Escape($name)) { Add-Result "FAIL setup: the test clip is not in files/FadCam/Camera/Back (old-folder.txt)"; exit 0 }

    & $ph key KEYCODE_HOME | Out-Null; & $ph adb shell am force-stop $pkg | Out-Null; Start-Sleep 3
    & $ph start $pkg | Out-Null
    if ($LASTEXITCODE -ne 0) { Add-Result "FAIL the app did not open (start exit $LASTEXITCODE)"; exit 0 }
    Start-Sleep 10
    for ($k = 0; $k -lt 2; $k++) { if (Tap-Re '^Got it') { Start-Sleep 2 } }
    if (-not (Tap-Re 'Open the library')) { Save-Lab "lobby" (Get-Nodes); Shot "lobby"; Add-Result "FAIL no 'Open the library' on the lobby (lobby.txt)"; exit 0 }
    Start-Sleep 6
    if (-not (Tap-Re 'Search by name|^Search$')) { Save-Lab "library" (Get-Nodes); Shot "library"; Add-Result "FAIL no search box in the Library (library.txt)"; exit 0 }
    Start-Sleep 1; & $ph text "FR2d" | Out-Null; Start-Sleep 3
    & $ph key KEYCODE_BACK | Out-Null; Start-Sleep 2          # the keyboard down, the filter kept
    $nodes = Get-Nodes; Save-Lab "library-search" $nodes; Shot "library-search"
    $card = $nodes | Where-Object { (Lab $_) -match 'FR2d-old-take' -and ($_.R - $_.L) -gt 0 } | Select-Object -Last 1
    if (-not $card) { Add-Result "FAIL listed: the Library does not list the take left in files/FadCam (library-search.txt, library-search.png)"; exit 0 }
    Add-Result "PASS listed: the Library lists the take left in files/FadCam ($(Lab $card))"
    & $ph tap $card.X $card.Y | Out-Null; Start-Sleep 6
    $now = Resumed; Shot "opened"
    if ($now -match 'PlayerActivity') { Add-Result "PASS opens: a tap on it opens the player ($now)" }
    else { Add-Result "FAIL opens: after the tap the front is $now (opened.png)" }
    & $ph key KEYCODE_BACK | Out-Null; Start-Sleep 2
} finally {
    & $ph shell-write "rm -f $dir/$name" | Out-Null                      # only the test clip
    $left = (& $ph adb shell ls $dir 2>&1 | Out-String)
    if ($left -match [regex]::Escape($name)) { Add-Result "FAIL cleanup: the test clip is still in files/FadCam" } else { Add-Result "INFO the test clip was removed" }
    & $ph key KEYCODE_HOME | Out-Null
}
