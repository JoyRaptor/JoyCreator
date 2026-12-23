param([string]$Out)
# DEVICE: note9 (it holds takes from before 12-11 in the app's old folder, files/FadCam)
# FR2-d step 1: are takes left in the app's old folder, files/FadCam, listed in the Library? Looks only: nothing is made,
# moved or deleted, and nothing is opened. The entry of 12-11 failed on a clip it had just pushed in; the Library reads a
# saved list, so that proved little. That clip (FR2d-old-take) and the older takes have been there since.
# For five old files at most: search the Library by name and read whether it lists it. Names go to result.txt, no pictures.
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
    # the loose film at the top of the old folder is asked for second and last: asked first, after a cold start, it was "shown 0" twice
    $loose = @($old | Where-Object { $_ -match "FR2d-old-take" })
    $rest = @($old | Where-Object { $_ -notmatch "FR2d-old-take" } | Select-Object -First 4)
    $pick = @($rest | Select-Object -First 1) + $loose + @($rest | Select-Object -Skip 1) + $loose
    foreach ($f in $loose) { Add-Result "INFO the loose film: $(Invoke-Sh "ls -l '$f'")" }
    foreach ($f in $pick) {
        $base = [IO.Path]::GetFileNameWithoutExtension(($f -split "/")[-1])
        # the whole name: "sharp" alone found 75 things on 12-23, and the log names only the first 20
        # the debug door opens the Library with every kind on and this word searched, and logs what it lists. Try 1 (12-23)
        # looked for the search box by its label, matched the lobby's own, and never got into the Library: void.
        & $ph adb logcat -c | Out-Null
        & $ph shell-write "am start -W -n $door -e room library --ez all true -e q '$base'" | Out-Null
        $shown = $null   # a full Library (2400 items on 12-23) takes a while to load: up to three minutes, "shown 0" is not final before that
        for ($t = 0; $t -lt 36 -and "$shown" -notmatch "shown [1-9]"; $t++) {
            Start-Sleep 5
            $shown = @(& $ph adb logcat -d -s LibraryDoor:I | Where-Object { "$_" -match "shown \d+:" }) | Select-Object -Last 1
        }
        if (-not $shown) { Add-Result "VOID the Library did not say what it lists for '$base'" }
        elseif ("$shown" -match [regex]::Escape($base)) { Add-Result "PASS listed: $base ($(@(Invoke-Sh "find /sdcard/ -name '$base.mp4' 2>/dev/null").Count) file(s) of that name on the phone)" }
        else { Add-Result "FAIL not listed: $base ($(("$shown" -replace '^.*?shown', 'shown') -replace '^(.{0,200}).*', '$1'))" }
    }
}
catch { Add-Result ("FAIL run: " + $_.Exception.Message) }
finally {
    Invoke-Sh "am force-stop $pkgName" | Out-Null
    & $ph key 3 | Out-Null
}
exit 0
