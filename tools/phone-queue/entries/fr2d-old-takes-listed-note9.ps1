param([string]$Out)
# DEVICE: note9 (it holds takes from before 12-11 in the app's old folder, files/FadCam)
# FR2-d step 1: are takes left in the app's old folder, files/FadCam, listed in the Library? Looks only: nothing is made,
# moved or deleted, and nothing is opened. The entry of 12-11 failed on a clip it had just pushed in; the Library reads a
# saved list, so that proved little. That clip (FR2d-old-take) and the older takes have been there since.
# For five old files at most: search the Library by name and see whether it lists it. Names go to result.txt, no pictures.
$ErrorActionPreference = "Continue"
$tree = "C:\+Projects\JoyCreator\.claude\worktrees\friendly-curie-e8c566"
$ph = "$tree\tools\phone.ps1"
$apk = "APK_PATH"
. "$tree\tools\phone-queue\lib\ui-lib.ps1"
$pkgName = "com.fadcam.beta"
$door = "$pkgName/com.fadcam.ui.RoomDoorActivity"
New-Item -ItemType Directory -Force $Out | Out-Null
$result = Join-Path $Out "result.txt"
function Add-Result([string]$s) { Add-Content -Path $result -Value $s -Encoding utf8 }
function Invoke-Sh([string]$c) { & $ph adb shell $c }
function Find-Node([string]$pattern) { Get-UiNodes | Where-Object { $_.Label -match $pattern } | Select-Object -First 1 }

& $ph holds | Out-Null
if ($LASTEXITCODE -ne 0) { Add-Result "FAIL setup: not holding the phone"; exit 0 }
$focus = (Invoke-Sh "dumpsys window | grep mCurrentFocus") -join " "
if ($focus -match "JoyBrush|joybrush|com\.google|gms|permissioncontroller") { Add-Result "FAIL setup: something else is in front ($focus); nothing touched"; exit 0 }
& $ph key 3 | Out-Null
& $ph shell-write "media volume --stream 3 --set 0" *> $null
& $ph install $apk *> (Join-Path $Out "install-app.txt")
if ((Get-Content (Join-Path $Out "install-app.txt") -Raw) -notmatch "Success|same build") { Add-Result "FAIL setup: install (install-app.txt)"; exit 0 }
Invoke-Sh "am force-stop $pkgName" | Out-Null; Start-Sleep 2
try {
    $old = @(Invoke-Sh "find /sdcard/Android/data/$pkgName/files/FadCam -name '*.mp4' -size +0 2>/dev/null" | ForEach-Object { "$_".Trim() } | Where-Object { $_ -like "/*.mp4" })
    Add-Result "INFO $($old.Count) films in files/FadCam"
    if ($old.Count -eq 0) { throw "VOID nothing in the old folder to look for" }
    & $ph start $pkgName | Out-Null; Start-Sleep 10
    [void](Tap-Label "^Got it"); Start-Sleep 1
    $lib = Find-Node "Open the library"
    if (-not $lib) { Save-Labels "labels_lobby" | Out-Null; throw "no door to the Library" }
    & $ph tap $lib.X $lib.Y | Out-Null; Start-Sleep 8
    $pick = @($old | Where-Object { $_ -match "FR2d-old-take" }) + @($old | Where-Object { $_ -notmatch "FR2d-old-take" } | Select-Object -First 4)
    foreach ($f in $pick) {
        $base = [IO.Path]::GetFileNameWithoutExtension(($f -split "/")[-1])
        $word = if ($base -match "(\d{8}_\d{6})") { $Matches[1] } else { ($base -split " ")[-1] }
        $box = Find-Node "\|Search$|^Search\|"
        if (-not $box) { Save-Labels "labels_library" | Out-Null; throw "no search box in the Library" }
        & $ph tap $box.X $box.Y | Out-Null; Start-Sleep 1
        & $ph key 123 | Out-Null
        for ($k = 0; $k -lt 26; $k++) { & $ph key 67 | Out-Null }
        & $ph text $word | Out-Null; Start-Sleep 4
        $hit = Get-UiNodes | Where-Object { $_.Label -match [regex]::Escape($word) -and $_.Y -lt 1850 -and $_.Label -notmatch "Nothing called" } | Select-Object -First 1
        if ($hit) { Add-Result "PASS listed: $base" } else { Save-Labels "labels_$word" | Out-Null; Add-Result "FAIL not listed: $base (searched '$word')" }
    }
}
catch { Add-Result ("FAIL run: " + $_.Exception.Message) }
finally {
    Invoke-Sh "am force-stop $pkgName" | Out-Null
    & $ph key 3 | Out-Null
}
exit 0
