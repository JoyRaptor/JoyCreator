# Joybot phone-check helpers (Joybot closeout 12-17). Dot-source after setting $Out, $ph (phone.ps1), $apk, $sha.
# Phone-queue rules: never sets JB_PHONE_HOLDER / PHONE_SLOT; every change goes through phone.ps1; never taps a system,
# account, consent or chooser prompt; no AI key anywhere (the bridge needs none).
$ErrorActionPreference = "Continue"
$pkg = "com.fadcam.beta"
New-Item -ItemType Directory -Force $Out | Out-Null
$res = Join-Path $Out "result.txt"; Set-Content -Path $res -Value @() -Encoding utf8
function Add-Result([string]$l) { Add-Content -Path $res -Value $l -Encoding utf8; Write-Host $l }
function Invoke-Phone { & $ph @args 2>&1 | Out-String }
function Save-Text([string]$name, [string]$text) { Set-Content -LiteralPath (Join-Path $Out $name) -Value $text -Encoding utf8 }
function Front { $o = Invoke-Phone adb shell dumpsys activity activities; if ($o -match 'ResumedActivity[^\r\n]*? ([\w\.]+)/') { return $matches[1] } else { return "" } }
function Shot([string]$n) { Invoke-Phone shot (Join-Path $Out "$n.png") | Out-Null }
function Life-Log { return (Invoke-Phone adb logcat -d -s JoybotLife:I) }

function Install-Build {
    if (-not (Test-Path $apk)) { Add-Result "FAIL setup: missing $apk"; return $false }
    & $ph holds | Out-Null; if ($LASTEXITCODE -ne 0) { Add-Result "FAIL setup: the queue does not hold the phone"; return $false }
    $f = Invoke-Phone adb shell "dumpsys window | grep mCurrentFocus"
    if ($f -match "com\.google|gms|permissioncontroller|ResolverActivity|ChooserActivity") { Add-Result "FAIL setup: a system window has focus; nothing touched"; return $false }
    Invoke-Phone key KEYCODE_HOME | Out-Null; Start-Sleep 2
    Save-Text "install.txt" (Invoke-Phone install $apk)
    $pp = ((Invoke-Phone adb shell pm path $pkg).Trim() -split "`n" | Where-Object { $_ -match 'base\.apk' } | Select-Object -First 1) -replace '^package:',''
    $remote = ((Invoke-Phone adb shell sha256sum ($pp.Trim())).Trim() -split '\s+')[0]
    if ($remote -ne (Get-FileHash $apk -Algorithm SHA256).Hash.ToLower()) { Add-Result "FAIL GUARD: base.apk on the phone is not $sha"; return $false }
    Add-Result "PASS install $sha (sha256 checked)"; return $true
}

function Get-Nodes {
    for ($i = 0; $i -lt 4; $i++) {
        Invoke-Phone shell-write rm -f /sdcard/TEST_jbcheck.xml | Out-Null
        $d = Invoke-Phone adb shell "uiautomator dump /sdcard/TEST_jbcheck.xml"
        $x = Invoke-Phone adb shell "cat /sdcard/TEST_jbcheck.xml"
        if ($d -match 'dumped' -and $x -match '<node') {
            return @([regex]::Matches($x, '<node [^>]*?/?>') | ForEach-Object {
                $n = $_.Value; $b = [regex]::Match($n, 'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"')
                [pscustomobject]@{ Text = [System.Net.WebUtility]::HtmlDecode([regex]::Match($n, ' text="([^"]*)"').Groups[1].Value)
                    Desc = [System.Net.WebUtility]::HtmlDecode([regex]::Match($n, 'content-desc="([^"]*)"').Groups[1].Value)
                    X = [int](([int]$b.Groups[1].Value + [int]$b.Groups[3].Value) / 2); Y = [int](([int]$b.Groups[2].Value + [int]$b.Groups[4].Value) / 2)
                    L = [int]$b.Groups[1].Value; T = [int]$b.Groups[2].Value; R = [int]$b.Groups[3].Value; B = [int]$b.Groups[4].Value } })
        }
        Start-Sleep 2
    }
    return @()
}
function Tap-Words([string]$rx, [int]$secs = 15) {
    $until = (Get-Date).AddSeconds($secs)
    while ((Get-Date) -lt $until) {
        $hit = Get-Nodes | Where-Object { $_.Text -match $rx -or $_.Desc -match $rx } | Select-Object -First 1
        if ($hit) { Invoke-Phone tap $hit.X $hit.Y | Out-Null; return $hit }
        Start-Sleep 2
    }
    return $null
}
function Door([string]$room, [string[]]$extra = @()) {
    Invoke-Phone start "$pkg/com.fadcam.ui.RoomDoorActivity" -e room $room @extra | Out-Null
}

# --- Joybot's computer bridge (MCP over adb forward), no AI model: this PC calls Joybot's own tools -----------------------
$script:mcpCode = ""; $script:mcpN = 0; $port = 7314
function Open-Bridge([string]$room, [string]$projectId = "") {
    $ex = @("--es", "bridge_room", $room); if ($projectId) { $ex += @("--es", "project_id", $projectId) }
    Door "bridge" $ex; Start-Sleep 6
    Shot "bridge_closed"
    if (-not (Tap-Words '^Open the door' 15)) { Add-Result "FAIL bridge: no 'Open the door' (bridge_closed.png)"; return $false }
    Start-Sleep 5
    $x = Invoke-Phone adb shell "run-as $pkg cat shared_prefs/joy_bridge.xml"
    $script:mcpCode = [regex]::Match($x, 'name="code">(\d{6})<').Groups[1].Value
    if (-not $script:mcpCode) { Add-Result "FAIL bridge: no code in the app's bridge settings"; return $false }
    Save-Text "forward.txt" (Invoke-Phone adb forward tcp:$port tcp:$port)
    $i = Mcp-Raw "initialize" '{"protocolVersion":"2025-06-18","capabilities":{},"clientInfo":{"name":"joy-queue-check","version":"1"}}'
    if ($i -notmatch 'serverInfo') { Add-Result "FAIL bridge: initialize answered $i"; return $false }
    Add-Result "PASS bridge open in $room$(if ($projectId) { " on $projectId" })"
    return $true
}
function Mcp-Raw([string]$method, [string]$paramsJson) {
    $script:mcpN++
    $body = '{"jsonrpc":"2.0","id":' + $script:mcpN + ',"method":"' + $method + '","params":' + $paramsJson + '}'
    try {
        $h = @{ "Content-Type" = "application/json"; "Accept" = "application/json, text/event-stream"; "Authorization" = "Bearer $($script:mcpCode)" }
        $r = Invoke-WebRequest -UseBasicParsing -Method Post -Uri "http://127.0.0.1:$port/mcp" -Headers $h -Body ([Text.Encoding]::UTF8.GetBytes($body)) -TimeoutSec 180
        return [Text.Encoding]::UTF8.GetString($r.RawContentStream.ToArray())
    } catch { return "ERROR $($_.Exception.Message)" }
}
# Calls one tool; PASS when every expected piece is in the answer (case ignored). Returns the answer's text.
function Tool([string]$name, $arguments = @{}, [string[]]$expect = @(), [string]$tag = "") {
    $argJson = ($arguments | ConvertTo-Json -Depth 8 -Compress); if (-not $argJson -or $argJson -eq '""') { $argJson = "{}" }
    $raw = Mcp-Raw "tools/call" ('{"name":"' + $name + '","arguments":' + $argJson + '}')
    $text = $raw
    try { $j = $raw | ConvertFrom-Json; $text = (@($j.result.content | Where-Object { $_.type -eq "text" } | ForEach-Object { $_.text }) -join " ") } catch { }
    $n = "{0:d2}_{1}" -f $script:mcpN, $(if ($tag) { $tag } else { $name })
    Save-Text "mcp_$n.txt" ("args: $argJson`r`n`r`n$text")
    $miss = @($expect | Where-Object { $text.ToLower().IndexOf($_.ToLower()) -lt 0 })
    if ($expect.Count -gt 0) {
        if ($miss.Count -eq 0) { Add-Result "PASS $name $argJson (mcp_$n.txt)" } else { Add-Result "FAIL $name $argJson wanted '$($miss -join "', '")' (mcp_$n.txt)" }
    } else { Add-Result "INFO $name $argJson (mcp_$n.txt)" }
    Start-Sleep -Milliseconds 1500
    return $text
}
function Close-Bridge {
    Invoke-Phone adb forward --remove tcp:$port | Out-Null
    Door "bridge" @("--es", "bridge_room", "STUDIO"); Start-Sleep 5
    Invoke-Phone swipe 540 1800 540 700 400 | Out-Null; Start-Sleep 2
    if (Tap-Words '^Stop' 10) { Add-Result "PASS bridge closed (Stop)" } else { Add-Result "FAIL bridge: Stop not found; its notification has Stop" }
    Start-Sleep 2; Invoke-Phone key KEYCODE_HOME | Out-Null
}
function Crash-Check { if ((Invoke-Phone adb logcat -d -b crash) -match 'FATAL EXCEPTION') { Add-Result "FAIL a FATAL EXCEPTION in the crash log" } else { Add-Result "PASS no crash" } }
