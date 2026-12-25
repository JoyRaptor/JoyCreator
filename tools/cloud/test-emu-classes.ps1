# Tests of emu-classes.ps1 on a small made-up repository with a "GitHub" beside it. Windows PowerShell or pwsh; no network.
. (Join-Path $PSScriptRoot "emu-classes.ps1")
$ErrorActionPreference = "Continue"
$script:bad = 0
$start = (Get-Location).Path
$tmp = Join-Path ([IO.Path]::GetTempPath()) ("emu-classes-" + [Guid]::NewGuid().ToString("N").Substring(0, 8))

function Check([string] $what, $got, [string] $want) {
    $said = @($got) -join " | "
    $ok = if ($want) { $said -like $want } else { $said -eq "" }
    if ($ok) { Write-Host "ok   $what" } else { $script:bad++; Write-Host "FAIL $what`n       got:  $said`n       want: $want" }
}

function Put([string] $path, [string] $text) {
    New-Item -ItemType Directory -Force (Split-Path $path) | Out-Null
    [IO.File]::WriteAllText((Join-Path (Get-Location).Path $path), $text)
}

function Save { & git add -A; & git -c user.name=t -c user.email=t@t commit -q -m t; & git rev-parse HEAD }

try {
    New-Item -ItemType Directory $tmp | Out-Null
    & git init -q --bare "$tmp/hub"; & git -C "$tmp/hub" config uploadpack.allowAnySHA1InWant true
    & git init -q "$tmp/other"; Set-Location "$tmp/other"; & git remote add origin "$tmp/hub"
    $t = "app/src/androidTest/java"
    Put "$t/cc/joycreator/avatar/emu/AvatarRoomSmokeTest.java" "public class AvatarRoomSmokeTest {`n  @Test public void opens() { }`n}"
    Put "$t/cc/joycreator/avatar/emu/Many.java" "class Many { }`nclass SecondInFile extends Many { }"
    Put "$t/com/fadcam/fadrec/ui/PictureViewerTest.java" "/** Not a class OnlyNamedHere. */`npublic class PictureViewerTest { }"
    Put "$t/com/fadcam/fadrec/ui/OverPictureTest.java" "public class OverPictureTest { }"
    Put "app/src/main/java/com/fadcam/ui/NotATest.java" "public class NotATest { }"
    $old = Save
    & git push -q origin "HEAD:refs/heads/work"
    & git init -q "$tmp/mine"; Set-Location "$tmp/mine"; & git remote add origin "$tmp/hub"
    & git fetch -q origin

    $full = "com.fadcam.fadrec.ui.PictureViewerTest"; $over = "com.fadcam.fadrec.ui.OverPictureTest"
    Check "this morning's first name" (Test-EmuClasses $old "PictureViewerTest") "*not in cc.joycreator.avatar.emu*full name: $full"
    Check "this morning's second name" (Test-EmuClasses $old "OverPictureTest") "*not in cc.joycreator.avatar.emu*full name: $over"
    Check "the full names" (Test-EmuClasses $old "$full,$over") ""
    foreach ($w in $EmuWords) { Check "the workflow's word $w" (Test-EmuClasses $old $w) "" }
    Check "an avatar test by its short name" (Test-EmuClasses $old "AvatarRoomSmokeTest") ""
    Check "a second class in a file" (Test-EmuClasses $old "SecondInFile") ""
    Check "the same by its full name" (Test-EmuClasses $old "cc.joycreator.avatar.emu.SecondInFile") ""
    Check "a wrong package" (Test-EmuClasses $old "com.fadcam.ui.PictureViewerTest") "*not in com.fadcam.ui.*full name: $full"
    Check "a slip of the pen" (Test-EmuClasses $old "com.fadcam.fadrec.ui.PictureViewrTest") "*nor anywhere else*"
    Check "small letters for capitals" (Test-EmuClasses $old "avatarroomsmoketest") "*nor anywhere else*"
    Check "a class of the app is no test" (Test-EmuClasses $old "com.fadcam.ui.NotATest") "*nor anywhere else*"
    Check "a short name in a list" (Test-EmuClasses $old "AvatarRoomSmokeTest,$over") "*needs its package in a list*cc.joycreator.avatar.emu.AvatarRoomSmokeTest"
    Check "a word in a list" (Test-EmuClasses $old "room,$over") "room cannot stand in a list"
    Check "two wrong ones are both named" (Test-EmuClasses $old "a.b.Nope,a.b.Neither") "*Nope*|*Neither*"
    Check "one method of an avatar test" (Test-EmuClasses $old "AvatarRoomSmokeTest#opens") ""
    Check "a method that is not there" (Test-EmuClasses $old "AvatarRoomSmokeTest#closes") "*no test in it is called closes"
    Check "one method, with its package" (Test-EmuClasses $old "cc.joycreator.avatar.emu.AvatarRoomSmokeTest#opens,$over") ""
    Check "a space" (Test-EmuClasses $old "$over $full") "*no spaces*"

    # native code the emulator's ARM translator cannot run: a mark refuses, a direct use warns, a mention does neither
    Set-Location "$tmp/other"
    $a = "$t/com/fadcam/arm"; $p = "com.fadcam.arm"
    Put "$a/MarkedTest.java" "/**`n * Reads a sound's Details.`n * EMU-ARM-ONLY: Details asks FFprobe`n */`npublic class MarkedTest { @Test public void one() { } }"
    Put "$a/LineMarkTest.kt" "// EMU-ARM-ONLY: the face engine`nclass LineMarkTest"
    Put "$a/TalksOfMarkTest.java" "// no EMU-ARM-ONLY: mark needed here`npublic class TalksOfMarkTest { String s = `"EMU-ARM-ONLY: no`"; }"
    Put "$a/DirectTest.java" "import com.arthenica.ffmpegkit.FFmpegKit;`npublic class DirectTest { }"
    Put "$a/FaceTest.java" "public class FaceTest { MediaPipeTrackingSource s; }"
    Put "$a/HeldBackTest.java" "import com.arthenica.ffmpegkit.FFprobeKit;`npublic class HeldBackTest { boolean b = Build.SUPPORTED_ABIS[0].startsWith(`"x86`"); }"
    Put "$a/MentionsTest.java" "/** FFmpegKit cannot run here. */`npublic class MentionsTest {`n  int a; // not FFprobeKit`n  /* nor`n   * MediaPipeTrackingSource */`n}"
    $arm = Save
    & git push -q origin "HEAD:refs/heads/arm"
    Set-Location "$tmp/mine"; & git fetch -q origin
    function Start-Try([string] $tests) { try { Assert-EmuClasses "arm" $tests 6>&1 } catch { "THROWN $_" } }
    Check "a marked class refuses, with its name and why" (Start-Try "$p.MarkedTest") "THROWN nothing started*$p.MarkedTest*Details asks FFprobe*"
    Check "a mark on a line of its own" (Start-Try "$p.LineMarkTest") "THROWN nothing started*$p.LineMarkTest*the face engine*"
    Check "one marked class in a list" (Start-Try "$over,$p.MarkedTest") "THROWN nothing started*$p.MarkedTest*"
    Check "one method of a marked class only warns" (Start-Try "$p.MarkedTest#one") "WARNING*$p.MarkedTest*Details asks FFprobe*test names found*"
    Check "talk of the mark is no mark" (Start-Try "$p.TalksOfMarkTest") "test names found*"
    Check "FFmpeg used directly warns and goes on" (Start-Try "$p.DirectTest") "WARNING*$p.DirectTest*FFmpegKit*test names found*"
    Check "the face engine used directly warns and goes on" (Start-Try "$p.FaceTest") "WARNING*$p.FaceTest*MediaPipeTrackingSource*test names found*"
    Check "a test that asks for the processor is left alone" (Start-Try "$p.HeldBackTest") "test names found*"
    Check "a mention in a comment is left alone" (Start-Try "$p.MentionsTest") "test names found*"
    Check "a plain test is left alone" (Start-Try "$full,$over") "test names found*"

    # the ref: here, moved on GitHub since the last fetch, only there, and nowhere
    Check "a branch" (Get-EmuCommit "work") $old
    Check "a short commit number" (Get-EmuCommit $old.Substring(0, 9)) $old
    Set-Location "$tmp/other"
    Put "$t/com/fadcam/NewTest.java" "class NewTest { }"; $new = Save
    & git push -q origin "HEAD:refs/heads/work"
    Put "$t/com/fadcam/NewerTest.java" "class NewerTest { }"; $newer = Save
    & git push -q origin "HEAD:refs/heads/later"
    Set-Location "$tmp/mine"
    Check "a branch that moved" (Get-EmuCommit "work") $new
    Check "a whole commit number that is only on GitHub" (Get-EmuCommit $newer) $newer
    Check "a branch that is nowhere" (Get-EmuCommit "nowhere") ""
    Assert-EmuClasses "nowhere" "com.fadcam.Whatever" 6>$null
    Check "an unreadable ref does not refuse" "went on" "went on"
    $said = ""; try { Assert-EmuClasses "work" "PictureViewerTest" } catch { $said = "$_" }
    Check "a wrong name refuses before anything starts" $said "nothing started*$full"
} catch {
    $script:bad++; Write-Host "FAIL the tests stopped: $_"
} finally {
    Set-Location $start
    Remove-Item -Recurse -Force $tmp -Confirm:$false -ErrorAction SilentlyContinue
}
Write-Host "emulator test names: $($script:bad) failed"
exit $(if ($script:bad) { 1 } else { 0 })
