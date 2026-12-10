param([string]$Out)
# FILE-e: Library > Paste a picture must file a copied picture, not close the app (test Fold, 12-09).
# Fold cover screen 904x2316, adb only. Copies TEST_clip_door.png in Samsung Gallery (Copy to clipboard),
# then Joy Creator > Library > options > Paste a picture. Coordinates were read from screenshots on 12-09.
$ErrorActionPreference = "Continue"
$wt  = "C:\+Projects\JoyCreator\.claude\worktrees\happy-pike-f2b933"
$ph  = "$wt\tools\phone.ps1"
$apk = "$wt\build\cloud\joycreator-defaultDebug-1b6b48932\app-default-arm64-v8a-debug.apk"
New-Item -ItemType Directory -Force $Out | Out-Null
$res = "$Out\result.txt"
function Add-Result([string]$line) { Add-Content -Path $res -Value $line; Write-Host $line }
function Take-Shot([string]$name) { & $ph shot "$Out\$name.png" 2>$null | Out-Null }

if ($apk -and (Test-Path $apk)) { & $ph install $apk 2>&1 | Select-Object -Last 2 | Out-File "$Out\install.txt" }
& $ph adb logcat -c | Out-Null
& $ph adb push "$wt\tools\cloud\phone-queue\TEST_clip_door.png" /sdcard/Download/TEST_clip_door.png | Out-Null
& $ph shell-write "am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/TEST_clip_door.png" | Out-Null
Start-Sleep 3
$row = (& $ph adb shell "content query --uri content://media/external/images/media --projection _id:_display_name" | Select-String "TEST_clip_door.png" | Select-Object -First 1)
if (-not $row) { Add-Result "FAIL setup: test picture not in the media store"; exit 0 }
$id = ([regex]::Match("$row", "_id=(\d+)")).Groups[1].Value

# Copy it to the clipboard from Gallery's ... menu
& $ph shell-write "am start -a android.intent.action.VIEW -d content://media/external/images/media/$id -t image/png -p com.sec.android.gallery3d --grant-read-uri-permission" | Out-Null
Start-Sleep 4
& $ph tap 452 600 | Out-Null; Start-Sleep 2
& $ph tap 809 213 | Out-Null; Start-Sleep 2
Take-Shot "01_gallery_menu"
& $ph tap 550 366 | Out-Null; Start-Sleep 2
& $ph key HOME | Out-Null; Start-Sleep 1

# Joy Creator > Library > options > Paste a picture
& $ph launch | Out-Null; Start-Sleep 9
& $ph tap 835 1487 | Out-Null; Start-Sleep 6
Take-Shot "02_library"
& $ph tap 816 2195 | Out-Null; Start-Sleep 3
Take-Shot "03_options"
& $ph tap 450 1445 | Out-Null; Start-Sleep 4
Take-Shot "04_after_paste"
Start-Sleep 4
Take-Shot "05_after_paste_later"

$top = & $ph adb shell "dumpsys activity activities | grep -m1 topResumedActivity"
"$top" | Out-File "$Out\top.txt"
$crash = & $ph adb shell "logcat -d -b crash" | Select-String "com.fadcam.beta"
$crash | Out-File "$Out\crash.txt"
if ($crash) { Add-Result "FAIL Library paste: the app crashed (crash.txt)" }
elseif ("$top" -match "com.fadcam.beta") { Add-Result "PASS Library paste: no crash, Joy Creator still in front ($top)" }
else { Add-Result "FAIL Library paste: Joy Creator not in front ($top)" }
Add-Result "LOOK Library paste: 04_after_paste.png and 05_after_paste_later.png (the save card, then the picture in the Library)"
& $ph key HOME | Out-Null
exit 0
