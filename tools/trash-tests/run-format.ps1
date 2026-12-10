# REB-TRASH: the Trash list's on-disk format, pinned before TrashManager is rewritten.
# Plain javac + the Gson jar from the Gradle cache; android.jar only to compile Constants (its
# trash names are compile-time constants, so nothing Android loads at run time).
# Usage: powershell -NoProfile -File tools\trash-tests\run-format.ps1
$ErrorActionPreference = 'Stop'
Set-Location (Join-Path $PSScriptRoot '..\..')
$gson = Get-ChildItem "$env:USERPROFILE\.gradle\caches\modules-2" -Recurse -Filter 'gson-2*.jar' -ErrorAction SilentlyContinue |
    Where-Object Name -notmatch 'sources|javadoc' | Select-Object -First 1
if (-not $gson) { Write-Output 'no gson jar in the gradle cache'; exit 1 }
$android = Get-ChildItem "$env:LOCALAPPDATA\Android\Sdk\platforms\*\android.jar" | Sort-Object FullName | Select-Object -Last 1
if (-not $android) { Write-Output 'no android.jar'; exit 1 }
$out = Join-Path ([IO.Path]::GetTempPath()) ('trash-format-' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory $out | Out-Null
try {
    & javac -nowarn -encoding UTF-8 -d $out -cp "$($gson.FullName);$($android.FullName)" -sourcepath "app/src/main/java;tools/jvm-harness/stubs" -implicit:class `
        app/src/main/java/com/fadcam/Constants.java app/src/main/java/com/fadcam/model/TrashItem.java `
        tools/trash-tests/TrashFormatTest.java
    if ($LASTEXITCODE -ne 0) { exit 1 }
    if (-not (Test-Path (Join-Path $out 'TrashFormatTest.class'))) { Write-Output 'compile did not run'; exit 1 }
    & java -cp "$out;$($gson.FullName)" TrashFormatTest
    exit $LASTEXITCODE
} finally {
    Remove-Item -LiteralPath $out -Recurse -Force -ErrorAction SilentlyContinue
}
