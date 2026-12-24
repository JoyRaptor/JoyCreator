# Tests of phone-queue-add.ps1's store of app builds, in a made-up queue; the real queue is not touched.
#   powershell -NoProfile -ExecutionPolicy Bypass -File tools\phone-queue-add.test.ps1
$ErrorActionPreference = 'Stop'
$pass = 0; $fail = 0
function Check([string]$what, [bool]$ok, [string]$seen = '') { if ($ok) { $script:pass++; Write-Output "PASS $what" } else { $script:fail++; Write-Output "FAIL $what  $seen" } }
Add-Type -TypeDefinition @"
using System; using System.IO; using System.Runtime.InteropServices; using Microsoft.Win32.SafeHandles;
public static class FileId {
  [StructLayout(LayoutKind.Sequential, Pack = 4)] struct Info { public uint a; public long c, r, w; public uint vol, sh, sl, links, ih, il; }
  [DllImport("kernel32.dll", SetLastError = true)] static extern bool GetFileInformationByHandle(SafeFileHandle h, out Info i);
  static Info Get(string p) { using (var f = new FileStream(p, FileMode.Open, FileAccess.Read, FileShare.ReadWrite | FileShare.Delete)) { Info i; if (!GetFileInformationByHandle(f.SafeFileHandle, out i)) throw new IOException("no identity: " + p); return i; } }
  public static string Of(string p) { var i = Get(p); return i.vol + ":" + i.ih + ":" + i.il; }
  public static uint Names(string p) { return Get(p).links; }
}
"@
$base = Join-Path $env:TEMP ('TEST-queue-add-' + [guid]::NewGuid().ToString('N').Substring(0, 8))
$was = $env:JOY_PHONE_QUEUE_APK
try {
    $q = "$base\queue"; $store = "$q\apk"; $env:JOY_PHONE_QUEUE_APK = $store
    New-Item -ItemType Directory -Force "$q\pending-any", "$base\src", "$base\src2" | Out-Null
    Add-Type -AssemblyName System.IO.Compression, System.IO.Compression.FileSystem
    function New-Apk([string]$path, [int]$seed) {
        $z = [IO.Compression.ZipFile]::Open($path, 'Create'); $e = $z.CreateEntry('AndroidManifest.xml'); $s = $e.Open(); $s.WriteByte(1); $s.Dispose()
        $b = New-Object byte[] 1500000; (New-Object Random $seed).NextBytes($b)
        $s = $z.CreateEntry('a', 'NoCompression').Open(); $s.Write($b, 0, $b.Length); $s.Dispose(); $z.Dispose()
    }
    New-Apk "$base\src\app.apk" 1; New-Apk "$base\src2\app.apk" 2
    function Add-One([string]$name, [string]$apk) {
        $e = "$base\$name-src.ps1"; [IO.File]::WriteAllText($e, "param([string]`$Out)`r`n# PORTABLE`r`n`$a = '$apk'`r`n")
        (& powershell -NoProfile -ExecutionPolicy Bypass -File (Join-Path $PSScriptRoot 'phone-queue-add.ps1') -Script $e -Name $name -QueueRoot $q -Apk $apk) -join '|'
    }
    function Names([string]$p) { [FileId]::Names($p) }
    $o1 = Add-One 'one' "$base\src\app.apk"; $o2 = Add-One 'two' "$base\src\app.apk"; $o3 = Add-One 'three' "$base\src2\app.apk"
    Check 'the first build is copied' ((Test-Path "$store\one\app.apk") -and $o1 -like '*copied*') $o1
    Check 'the same build again is the same file' ((Names "$store\two\app.apk") -eq 2 -and $o2 -like '*already stored*') $o2
    Check 'another build of the same size is its own file' ((Names "$store\three\app.apk") -eq 1) $o3
    Check 'the source is never one of the names' ((Names "$base\src\app.apk") -eq 1)
    Check 'each entry points at its own path, with its hash' (([IO.File]::ReadAllText("$q\pending-any\two.ps1")).Contains("$store\two\app.apk") -and (Test-Path "$store\two\app.apk.sha256"))
    # queued once more under a name that is already in the store, with another build: the other names keep theirs
    [IO.File]::Delete("$q\pending-any\two.ps1"); $h = (Get-FileHash "$store\one\app.apk").Hash
    $o4 = Add-One 'two' "$base\src2\app.apk"
    Check 'a new build under an old name leaves the other entry its own' ((Get-FileHash "$store\one\app.apk").Hash -eq $h -and (Get-FileHash "$store\two\app.apk").Hash -eq (Get-FileHash "$base\src2\app.apk").Hash) $o4
    [IO.File]::Delete("$store\three\app.apk")
    Check 'one name gone: the other still works' ((Get-FileHash "$store\two\app.apk").Hash -eq (Get-FileHash "$base\src2\app.apk").Hash)
} finally {
    $env:JOY_PHONE_QUEUE_APK = $was
    if ($base -match '\\TEST-queue-add-[0-9a-f]{8}$') { Remove-Item -LiteralPath $base -Recurse -Force -ErrorAction SilentlyContinue }
}
Write-Output "phone-queue-add tests: $pass passed, $fail failed"
if ($fail) { exit 1 }
