param([string]$Out)
# PORTABLE (any queue device). LIB-m1 / LIB-m2 on a real phone (FFmpeg is arm64 only; the x86 emulator cannot load it):
# a 6 s 640x360 test clip with AAC sound goes into the device's Joy Creator folder (TESTKEEP folder), then the debug door
# calls the same VideoKeepRun the Library sheet, the player and Joybot use:
#   M4A: "TESTKEEP clip - sound.m4a", the AAC copied as it is (log), AAC only, ~6 s
#   MP3: "TESTKEEP clip - sound.mp3", libmp3lame, MP3 only, ~6 s
#   PNG: "TESTKEEP clip @ 00m02.500s.png", 640x360 (the video's own size)
# Results are read from the app's log and from the files pulled to the PC (ffprobe). The TESTKEEP files are removed at
# the end. No taps, no screen reading.
$wt = "C:\+Projects\JoyCreator\.claude\worktrees\studio-patterns-9bd7ed"
$ph = "$wt\tools\phone.ps1"; $pkg = "com.fadcam.beta"
$apk = "C:\+Projects\JoyCreator\.claude\worktrees\studio-patterns-9bd7ed\build\cloud\joycreator-defaultDebug-c28c6a1cc\app-default-arm64-v8a-debug.apk"
$clip = "C:\Temp\phone-queue\media\TESTKEEP.mp4"
$ffprobe = (Get-Command ffprobe -ErrorAction SilentlyContinue).Source
New-Item -ItemType Directory -Force $Out | Out-Null
$res = Join-Path $Out "result.txt"; Set-Content -Path $res -Value @() -Encoding utf8
function Add-Result([string]$line) { Add-Content -Path $res -Value $line -Encoding utf8; Write-Output $line }
function Door-Log { (& $ph adb logcat -d -s RoomDoor:* VideoKeep:* | Out-String) }

& $ph install $apk | Out-Null
& $ph adb shell am force-stop $pkg | Out-Null
$prefs = (& $ph adb exec-out run-as $pkg cat shared_prefs/joy_folder.xml | Out-String)
$m = [regex]::Match($prefs, 'content://[^<]*/tree/([^<"/]+)')
if (-not $m.Success) { Add-Result "FAIL the device has a Joy Creator folder chosen (none in the app's settings)"; exit 0 }
$treeId = [uri]::UnescapeDataString($m.Groups[1].Value)            # "primary:Joy Creator"
$vol, $path = $treeId.Split(':', 2)
$root = if ($vol -eq 'primary') { "/sdcard/$path" } else { "/storage/$vol/$path" }
Add-Content (Join-Path $Out "log.txt") "folder: $treeId -> $root"
$dir = "$root/TESTKEEP"
& $ph adb shell mkdir -p "`"$dir`"" | Out-Null
& $ph adb push $clip "$dir/TESTKEEP clip.mp4" | Out-Null

$rel = "TESTKEEP/TESTKEEP clip.mp4"
$cases = @(
    @{ room = "keep-sound"; as = "m4a"; file = "TESTKEEP clip - sound.m4a"; codec = "aac" },
    @{ room = "keep-sound"; as = "mp3"; file = "TESTKEEP clip - sound.mp3"; codec = "mp3" },
    @{ room = "keep-frame"; as = "png"; file = "TESTKEEP clip @ 00m02.500s.png"; codec = "" }
)
foreach ($c in $cases) {
    & $ph adb logcat -c | Out-Null
    & $ph adb shell am start -n "$pkg/com.fadcam.ui.RoomDoorActivity" -e room $c.room -e rel "`"$rel`"" -e as $c.as --el ms 2500 | Out-Null
    $told = $null
    for ($i = 0; $i -lt 90; $i += 3) { Start-Sleep 3; $l = Door-Log; $mm = [regex]::Match($l, 'keep: (.+?) \| (.+)'); if ($mm.Success) { $told = $mm; break } }
    $l = Door-Log; Add-Content (Join-Path $Out "log.txt") "== $($c.room) $($c.as)`n$l"
    if (-not $told) { Add-Result "FAIL $($c.as): no answer from VideoKeepRun in 90 s"; continue }
    $made = $told.Groups[1].Value.Trim(); $said = $told.Groups[2].Value.Trim()
    if ($made -ne "TESTKEEP/$($c.file)") { Add-Result "FAIL $($c.as): made '$made', told '$said' (wanted TESTKEEP/$($c.file))"; continue }
    Add-Result "PASS $($c.as): '$($c.file)' saved beside the video; the user is told '$said'"
    $local = Join-Path $Out ($c.file -replace '[^A-Za-z0-9._ -]', '_')
    & $ph adb pull "$dir/$($c.file)" $local | Out-Null
    if ($c.as -eq "m4a") {
        if ($l -match "sound: M4A from audio/mp4a-latm \(copied as it is\)") { Add-Result "PASS m4a: the video's AAC sound copied as it is (no second encode)" }
        else { Add-Result "FAIL m4a: not copied as it is (see log.txt)" }
    }
    if ($c.codec -and $ffprobe) {
        $info = (& $ffprobe -v error -show_entries stream=codec_type,codec_name:format=duration -of default=nw=1 $local | Out-String)
        Add-Content (Join-Path $Out "log.txt") "ffprobe $($c.file):`n$info"
        $dur = [double]([regex]::Match($info, 'duration=([0-9.]+)').Groups[1].Value)
        $ok = ($info -match "codec_name=$($c.codec)") -and ($info -notmatch 'codec_type=video') -and ([math]::Abs($dur - 6) -lt 0.4)
        Add-Result ("{0} {1}: {2} sound only, {3:N2} s (the video is 6 s)" -f ($(if ($ok) { "PASS" } else { "FAIL" })), $c.as, $c.codec, $dur)
    }
    if ($c.as -eq "png" -and (Test-Path $local)) {
        $b = [System.IO.File]::ReadAllBytes($local)
        # [int] first: PowerShell shifts a [byte] as a byte and cuts it off (run 10-libkeep-sound read 640x360 as 128x104)
        $w = ([int]$b[16] -shl 24) -bor ([int]$b[17] -shl 16) -bor ([int]$b[18] -shl 8) -bor [int]$b[19]
        $h = ([int]$b[20] -shl 24) -bor ([int]$b[21] -shl 16) -bor ([int]$b[22] -shl 8) -bor [int]$b[23]
        Add-Result ("{0} png: the frame is the video's own size, 640x360 (got {1}x{2})" -f ($(if ($w -eq 640 -and $h -eq 360) { "PASS" } else { "FAIL" })), $w, $h)
    }
}
if (-not $ffprobe) { Add-Result "LOOK ffprobe missing on this PC: the pulled files in this folder were not checked" }
$dead = (& $ph adb logcat -d -b crash | Out-String)
if ($dead -match "com\.fadcam\.beta") { Add-Result "FAIL the app crashed (logcat crash buffer)" } else { Add-Result "PASS no crash" }

# leave nothing behind: the test folder goes (our own test files only), the app is stopped, the phone on Home
# one TEST file at a time (the delete guard never allows rm -r), then the empty folder
foreach ($f in @("TESTKEEP clip.mp4") + ($cases | ForEach-Object { $_.file })) { & $ph adb shell rm "`"$dir/$f`"" | Out-Null }
& $ph adb shell rmdir "`"$dir`"" | Out-Null
& $ph adb shell am force-stop $pkg | Out-Null
& $ph adb shell input keyevent 3 | Out-Null
exit 0
