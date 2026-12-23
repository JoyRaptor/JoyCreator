param([string]$Out)
# DEVICE: note9 (FFmpeg is only in the phone builds; the emulator walk library_details.sh covers the rest)
# FR1-f: the Library's Details sheet on a TEST film, the old build and then the new one: its words and a picture of each.
# Looks only: nothing is made, moved or deleted. The Library is searched down to that one TEST film first.
$ErrorActionPreference = "Continue"
$tree = "C:\+Projects\JoyCreator\.claude\worktrees\friendly-curie-e8c566"
$ph = "$tree\tools\phone.ps1"
$apks = [ordered]@{ old = "OLD_APK"; new = "NEW_APK" }
. "$tree\tools\phone-queue\lib\ui-lib.ps1"
$pkgName = "com.fadcam.beta"
$door = "$pkgName/com.fadcam.ui.RoomDoorActivity"
$film = "TEST STU-7 C2 pip sharp"
New-Item -ItemType Directory -Force $Out | Out-Null
$result = Join-Path $Out "result.txt"
function Add-Result([string]$s) { Add-Content -Path $result -Value $s -Encoding utf8 }
function Invoke-Sh([string]$c) { & $ph adb shell $c }

& $ph holds | Out-Null
if ($LASTEXITCODE -ne 0) { Add-Result "FAIL setup: not holding the phone"; exit 0 }
$focus = (Invoke-Sh "dumpsys window | grep mCurrentFocus") -join " "
if ($focus -match "JoyBrush|joybrush|com\.google|gms|permissioncontroller") { Add-Result "FAIL setup: something else is in front ($focus); nothing touched"; exit 0 }
& $ph key 3 | Out-Null
& $ph shell-write "media volume --stream 3 --set 0" *> $null

# what is really in the film, asked of this PC's own ffprobe
$path = (Invoke-Sh "find /sdcard/ -name '$film.mp4' 2>/dev/null") | Select-Object -First 1
Add-Result "INFO the film: $("$path" -replace '^.*/(files|JoyCreator|Joy Creator)/', '$1/')"
try {
    if (-not $path) { throw "VOID the TEST film is not on the phone" }
    $local = Join-Path $Out "film.mp4"
    & $ph adb pull "$path".Trim() $local 2>&1 | Out-Null
    Add-Result "INFO ffprobe on the PC: $((& ffprobe -v error -show_entries 'stream=codec_name,width,height,avg_frame_rate,channels,sample_rate:format=duration,bit_rate' -of csv=p=0 $local 2>$null) -join ' / ')"
    Remove-Item -LiteralPath $local -ErrorAction SilentlyContinue
    foreach ($which in $apks.Keys) {
        & $ph install $apks[$which] *> (Join-Path $Out "install-app-$which.txt")
        if ((Get-Content (Join-Path $Out "install-app-$which.txt") -Raw) -notmatch "Success|same build") { throw "FAIL setup: install $which" }
        Invoke-Sh "am force-stop $pkgName" | Out-Null; Start-Sleep 2
        & $ph adb logcat -c | Out-Null
        & $ph shell-write "am start -W -n $door -e room library --ez all true -e q '$film' --ez sheet true" | Out-Null
        $row = $null
        for ($t = 0; $t -lt 36 -and -not $row; $t++) {      # the first read after a start is slow with 2400 items
            Start-Sleep 5
            $row = @(& $ph adb logcat -d -s LibraryDoor:I | Where-Object { "$_" -match "row Details at \d+,\d+" }) | Select-Object -Last 1
        }
        if (-not ("$row" -match "row Details at (\d+),(\d+)")) { Add-Result "FAIL ${which}: no Details row on the film's sheet"; continue }
        & $ph tap $Matches[1] $Matches[2] | Out-Null; Start-Sleep 8
        & $ph shot (Join-Path $Out "details_$which.png") | Out-Null
        $words = @(Get-UiNodes | ForEach-Object { $_.Label })
        $words | Set-Content (Join-Path $Out "words_$which.txt") -Encoding utf8
        if ($which -eq "new") {
            $all = $words -join "`n"
            foreach ($want in "$film.mp4", " fps", "H.264|HEVC", "bps", "$([char]0x00D7)", "Kept in") {
                if ($all -match $want) { Add-Result "PASS new: '$want' is on the sheet" } else { Add-Result "FAIL new: '$want' is not on the sheet (words_new.txt)" }
            }
        }
    }
    if ((& $ph adb logcat -d -b crash | Out-String) -match [regex]::Escape($pkgName)) { Add-Result "FAIL a crash" } else { Add-Result "PASS no crash" }
}
catch { Add-Result ("$($_.Exception.Message)" -replace '^(?!VOID|FAIL)', 'FAIL run: ') }
finally {
    Invoke-Sh "am force-stop $pkgName" | Out-Null
    & $ph key 3 | Out-Null
}
exit 0
