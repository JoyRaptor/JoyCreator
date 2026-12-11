param([string]$Out)
# REB-CAM recording-safety BASELINE (free1-ui1 worker, 12-09), run BEFORE any Capture/recorder rebuild and again after.
# Starts and stops recordings exactly as the home-screen shortcuts do (RecordingStartActivity / RecordingStopActivity,
# reachable over adb in debug builds only), then measures what landed:
#   A  back camera, 10 minutes   -> one new video, ffprobe length 600 s (+-6 s), size grows the whole time
#   B  front camera, 90 seconds  -> one new video, ffprobe length 90 s (+-4 s)
#   names are the readable Joy Creator ones (no FadCam_ / FadRec_ prefix)
# Not covered here (need a system consent prompt or a settings change): screen recording, pause/resume, segment
# rollover, folder unreachable -> listed as owed on the REB-CAM card.
# Cleanup: only the videos THIS run created are deleted from the phone (agent test files); the PC copies are
# pulled into the result folder and deleted after measuring. App closed, phone left on Home.
$ErrorActionPreference = 'Continue'
New-Item -ItemType Directory -Force $Out | Out-Null
$phone   = 'C:\+Projects\JoyCreator\tools\phone.ps1'
$apk     = 'C:\Temp\phone-queue\apks\free1-debugman.apk'
$adb     = Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
$ffprobe = 'C:\Users\JoyRaptor\AppData\Local\Microsoft\WinGet\Packages\Gyan.FFmpeg_Microsoft.Winget.Source_8wekyb3d8bbwe\ffmpeg-7.0.2-full_build\bin\ffprobe.exe'
$ser     = (& $phone serial 2>$null | Select-Object -Last 1).Trim()
$res     = Join-Path $Out 'result.txt'
$pc      = Join-Path $Out 'pulled'   # on C: (D: is exFAT); emptied after measuring
$created = New-Object System.Collections.Generic.List[string]
function Add-Result([string]$line) { $line | Out-File $res -Append -Encoding utf8 }
function Read-Adb { & $adb -s $ser @args }   # looking only
function Test-Holds { & $phone holds *> $null; $LASTEXITCODE -eq 0 }
function Get-Focus { ((Read-Adb shell dumpsys window) | Select-String 'mCurrentFocus') -join ' ' }
function Test-AccountPrompt { (Get-Focus) -match 'com\.google\.android\.gms|gsf|accounts|signin|permissioncontroller' }
function Assert-Safe { if (-not (Test-Holds)) { throw 'lost the Note 9 lock' }; if (Test-AccountPrompt) { throw 'an account/system prompt is on screen' } }
function Get-Videos {
  # every video file on shared storage with its size; Android/data skipped (other apps' private files)
  $l = Read-Adb shell "find /sdcard/ -type f \( -name '*.mp4' -o -name '*.MP4' \) -not -path '*/Android/data/*' -exec stat -c '%s|%n' {} + 2>/dev/null"
  $m = @{}
  foreach ($row in $l) { $p = ([string]$row).Split('|', 2); if ($p.Count -eq 2) { $m[$p[1].Trim()] = [long]$p[0] } }
  $m
}
function Get-NewVideos($before) { $now = Get-Videos; @($now.Keys | Where-Object { -not $before.ContainsKey($_) }) }
function Get-Length([string]$file) {
  $s = & $ffprobe -v error -show_entries format=duration -of default=nw=1:nk=1 $file 2>$null | Select-Object -First 1
  try { [double]$s } catch { -1 }
}
function Invoke-Take([string]$tag, [string]$mode, [int]$seconds, [double]$tol) {
  Assert-Safe
  $before = Get-Videos
  & $phone start com.fadcam.beta/com.fadcam.RecordingStartActivity --es shortcut_camera_mode $mode | Out-Null
  Start-Sleep 6
  $new = Get-NewVideos $before
  $sizes = @()
  $t = 0
  while ($t -lt $seconds) {
    $step = [Math]::Min(60, $seconds - $t)
    Start-Sleep $step; $t += $step
    if (-not (Test-Holds)) { throw 'lost the Note 9 lock during a take' }
    $now = Get-Videos
    $grow = ($now.Keys | Where-Object { -not $before.ContainsKey($_) } | ForEach-Object { $now[$_] } | Measure-Object -Sum).Sum
    $sizes += [long]$grow
  }
  & $phone start com.fadcam.beta/com.fadcam.RecordingStopActivity | Out-Null
  Start-Sleep 8
  $new = Get-NewVideos $before
  # Guard (12-10, queue 306): a short 'before' list made all of a phone's videos look new, and cleanup deletes what is
  # in $created. More than 3 new files = the list is not trusted: nothing counts as this take's, nothing is deleted.
  if ($new.Count -gt 3) { Add-Result "FAIL $tag ($mode, $seconds s): $($new.Count) 'new' videos appeared, the file list before the take was not complete; none treated as this take's, none deleted"; return }
  $new = @($new | Where-Object { $_ -match '^/sdcard/Joy Creator/(Camera|Front camera) \d{4}-\d{2}-\d{2} \d{2}\.\d{2}( \d+)?\.mp4$' })
  foreach ($n in $new) { $created.Add($n) }
  ($sizes -join ', ') | Out-File (Join-Path $Out "$tag-sizes.txt") -Encoding utf8
  if ($new.Count -eq 0) { Add-Result "FAIL $tag ($mode, $seconds s): no new video appeared"; return }
  $growing = $true
  for ($i = 1; $i -lt $sizes.Count; $i++) { if ($sizes[$i] -le $sizes[$i - 1]) { $growing = $false } }
  if ($sizes.Count -gt 1) {
    if ($growing) { Add-Result "PASS $tag size grew at every minute while recording ($($sizes.Count) readings)" }
    else { Add-Result "FAIL $tag size stopped growing during the take: $($sizes -join ', ')" }
  }
  $names = ($new | ForEach-Object { Split-Path $_ -Leaf }) -join '; '
  if ($names -match '(?i)^(FadCam|FadRec|FadShot|DualCam)_|; (FadCam|FadRec|FadShot|DualCam)_') { Add-Result "FAIL $tag old FadCam name: $names" }
  else { Add-Result "PASS $tag readable name: $names" }
  if ($new.Count -gt 1) { Add-Result "LOOK $tag made $($new.Count) files (rollover, or a second camera file?): $names" }
  $total = 0.0
  foreach ($n in $new) {
    $local = Join-Path $pc (Split-Path $n -Leaf)
    Read-Adb pull $n $local *> $null
    $len = Get-Length $local
    Add-Result ("LOOK {0} {1}: {2:N1} s, {3:N1} MB" -f $tag, (Split-Path $n -Leaf), $len, ((Get-Item $local -ErrorAction SilentlyContinue).Length / 1MB))
    if ($len -gt 0) { $total += $len }
    Remove-Item -LiteralPath $local -Force -ErrorAction SilentlyContinue
  }
  if ([Math]::Abs($total - $seconds) -le $tol) { Add-Result ("PASS {0} length {1:N1} s for a {2} s take (within {3} s)" -f $tag, $total, $seconds, $tol) }
  else { Add-Result ("FAIL {0} length {1:N1} s for a {2} s take (more than {3} s off)" -f $tag, $total, $seconds, $tol) }
}

try {
  if (-not $ser) { Add-Result 'FAIL setup: no Note 9 on adb'; exit 0 }
  if (-not (Test-Holds)) { Add-Result 'FAIL setup: not holding the Note 9 lock; nothing sent'; exit 0 }
  if (Test-AccountPrompt) { Add-Result 'FAIL setup: an account/system prompt was on screen; touched nothing'; exit 0 }
  if (-not (Test-Path $apk)) { Add-Result "FAIL setup: APK missing $apk"; exit 0 }
  if (-not (Test-Path $ffprobe)) { Add-Result "FAIL setup: ffprobe missing $ffprobe"; exit 0 }
  New-Item -ItemType Directory -Force $pc | Out-Null
  $free = (Read-Adb shell df -k /sdcard | Select-Object -Last 1) -split '\s+'
  if ($free.Count -ge 4 -and [long]$free[3] -lt 3000000) { Add-Result "FAIL setup: under 3 GB free on the phone ($($free[3]) KB); nothing recorded"; exit 0 }
  & $phone key KEYCODE_WAKEUP | Out-Null
  & $phone key KEYCODE_HOME | Out-Null
  & $phone install $apk *> (Join-Path $Out 'install.txt')
  & $phone launch | Out-Null          # the app's own start, so the recorder is set up as a user would have it
  Start-Sleep 8
  & $phone key KEYCODE_HOME | Out-Null
  Start-Sleep 2

  Invoke-Take 'A-back-10min' 'back' 600 6
  Invoke-Take 'B-front-90s' 'front' 90 4
}
catch {
  Add-Result ("FAIL run: " + $_.Exception.Message)
  if (Test-Holds) { & $phone start com.fadcam.beta/com.fadcam.RecordingStopActivity | Out-Null; Start-Sleep 6 }
}
finally {
  if (Test-Holds) {
    foreach ($f in $created) {
      if ($f -match '^/sdcard/Joy Creator/(Camera|Front camera) \d{4}-\d{2}-\d{2} \d{2}\.\d{2}( \d+)?\.mp4$' -and $f -notmatch '[;&|`$]') { & $phone shell-write rm $f | Out-Null }   # 12-10: the old "'$f'" quoted twice and deleted nothing
    }
    if ($created.Count -gt 0) { Add-Result "PASS cleanup: deleted the $($created.Count) test video(s) this run made" }
    & $phone shell-write am force-stop com.fadcam.beta | Out-Null
    & $phone key KEYCODE_HOME | Out-Null
  }
  Remove-Item -LiteralPath $pc -Recurse -Force -ErrorAction SilentlyContinue
  Add-Result 'PASS cleanup: app closed, Home'
}
exit 0
