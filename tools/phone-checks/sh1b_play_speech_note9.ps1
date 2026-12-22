param([string]$Out)
# DEVICE: note9 (the free arm64 phone; speech needs ffmpeg-kit, which has no x86_64 build, so no emulator can run it)
# OFFSCREEN (an instrumentation inside the app; no window, no taps, no text, no keys)
# STALL-MIN: 20 (the speech model, about 40 MB, downloads silently on first use)
# SH1-b: speech-to-text in the Play build (R8, Play manifest), signed with the project's debug key. tools/play/speech-check runs in the
# app's own process, gives its TranscriptionEngine a computer-voice clip and then a silent one, and reports the words.
# Both packages are new to the phone and are removed at the end, whatever happened. The Play test copy has its own app ID
# (joycreator.playApplicationId = cc.joycreator.app.sh1b on a throwaway branch), so a Play copy already installed is never touched.
$ErrorActionPreference = "Continue"
$ph = "C:\+Projects\JoyCreator\.claude\worktrees\relaxed-benz-cf2bcd\tools\phone.ps1"
$app = "C:\+Projects\JoyCreator\.claude\worktrees\relaxed-benz-cf2bcd\build\sh1b\out2\play-test-debugkey.apk"
$check = "C:\Temp\phone-queue\assets-sh1b\speech-check-r2.apk"
$pkgs = @("cc.joycreator.speechcheck", "cc.joycreator.app.sh1b")
New-Item -ItemType Directory -Force $Out | Out-Null
$result = Join-Path $Out "result.txt"
Set-Content -Path $result -Value @() -Encoding utf8
function Add-Result([string]$s) { Add-Content -Path $result -Value $s -Encoding utf8 }
function Test-Installed([string]$p) { $l = (& $ph adb shell "pm list packages $p") -join "`n"; return ($l -match ("package:" + [regex]::Escape($p) + "(\s|$)")) }

foreach ($f in @($app, $check)) { if (-not (Test-Path -LiteralPath $f)) { Add-Result "FAIL setup: APK missing: $f"; exit 0 } }
$model = (& $ph adb shell "getprop ro.product.model") -join " "
if (-not $model.Trim()) { Add-Result "FAIL setup: device not ready"; exit 0 }
Add-Result "INFO device $model"
if ((& $ph adb shell "pm list packages com.fadcam.beta") -join "" -notmatch "com.fadcam.beta") { Add-Result "FAIL setup: the package list cannot be read; nothing touched"; exit 0 }
foreach ($p in $pkgs) { if (Test-Installed $p) { Add-Result "FAIL setup: $p is already on this phone and is not ours to replace or remove; nothing touched"; exit 0 } }

try {
    & $ph adb install $app *> (Join-Path $Out "install-app.txt")
    & $ph adb install $check *> (Join-Path $Out "install-check.txt")
    $okApp = (Get-Content (Join-Path $Out "install-app.txt") -Raw) -match "Success"
    $okCheck = (Get-Content (Join-Path $Out "install-check.txt") -Raw) -match "Success"
    if (-not ($okApp -and $okCheck)) { Add-Result "FAIL install: app $okApp, check $okCheck (install-app.txt, install-check.txt)" }
    else {
        $path = ((& $ph adb shell "pm path cc.joycreator.app.sh1b") | Where-Object { $_ -match "base\.apk" } | Select-Object -First 1) -replace "^package:", ""
        $have = ("$(& $ph adb shell "sha256sum $("$path".Trim())")" -split "\s+")[0]
        $want = (Get-FileHash -LiteralPath $app -Algorithm SHA256).Hash
        if ($have -ne $want) { Add-Result "FAIL GUARD: the installed app is not the queued APK; nothing run" }
        else {
            Add-Result "PASS guard: the installed app is the queued Play build"
            & $ph adb logcat -c | Out-Null
            $o = & $ph adb shell "am instrument -w -r cc.joycreator.speechcheck/.SpeechCheck"
            $o | Set-Content (Join-Path $Out "instrument.txt") -Encoding utf8
            & $ph adb logcat -d | Set-Content (Join-Path $Out "logcat.txt") -Encoding utf8
            $lines = @($o | ForEach-Object { "$_".Trim() } | Where-Object { $_ -match "^(PASS|FAIL) " })
            foreach ($l in $lines) { Add-Result $l }
            if ($lines.Count -eq 0) { Add-Result "FAIL speech: the check gave no answer (instrument.txt, logcat.txt)" }
        }
    }
} finally {
    foreach ($p in $pkgs) { & $ph adb uninstall $p *>> (Join-Path $Out "uninstall.txt") }
    $left = @($pkgs | Where-Object { Test-Installed $_ })
    if ($left.Count) { Add-Result "FAIL clean-up: still on the phone: $($left -join ', ')" } else { Add-Result "PASS clean-up: both test packages are off the phone" }
}
if (Select-String -Path $result -Pattern "^FAIL" -Quiet) { Add-Result "RESULT FAIL" } else { Add-Result "RESULT PASS" }
exit 0
