# Installs or updates Joy Portal for the person signed in to Windows. No administrator rights, no services, no firewall rules, and it does not
# start with Windows. Run it with:
#   irm https://github.com/JoyRaptor/JoyCreator/releases/download/joy-portal/install.ps1 | iex
# Options, when saved to a file first: -Folder <where> -From <address or folder> -NoStart
param(
    [string] $Folder = '',
    [string] $From = 'https://github.com/JoyRaptor/JoyCreator/releases/download/joy-portal',
    [switch] $NoStart
)
& {
    $ErrorActionPreference = 'Stop'
    $ProgressPreference = 'SilentlyContinue'   # the bar makes Windows PowerShell download many times slower
    if ([Environment]::OSVersion.Version.Build -lt 17763 -or -not [Environment]::Is64BitOperatingSystem) {
        throw 'Joy Portal needs a 64-bit Windows 10 of 2018 (version 1809) or later.'
    }
    [Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12
    # A copy that is open already is brought up to date where it lies.
    if (-not $Folder) { $Folder = Get-Process joy-portal -ErrorAction SilentlyContinue | Where-Object { $_.Path } | Select-Object -First 1 | ForEach-Object { Split-Path $_.Path } }
    if (-not $Folder) { $Folder = Join-Path $env:LOCALAPPDATA 'Programs\Joy Portal' }
    $app = Join-Path $Folder 'joy-portal.exe'
    $new = Join-Path $Folder 'joy-portal new.exe'
    $before = Join-Path $Folder 'joy-portal previous.exe'
    New-Item -ItemType Directory -Force $Folder | Out-Null

    function Get-Part([string] $name, [string] $to) {
        if ($From -like 'https://*') { Invoke-WebRequest -UseBasicParsing "$From/$name" -OutFile $to }
        elseif (Test-Path (Join-Path $From $name)) { Copy-Item (Join-Path $From $name) $to -Force }
        else { throw "$name was not found in $From" }
    }

    $sum = Join-Path $Folder 'joy-portal.exe.sha256'
    try {
        Write-Host 'Fetching Joy Portal...'
        Get-Part 'joy-portal.exe.sha256' $sum
        $want = ((Get-Content $sum -Raw).Trim() -split '\s+')[0].ToLower()
        if ($want -notmatch '^[0-9a-f]{64}$') { throw 'The fingerprint could not be read. Nothing was changed.' }
        if ((Test-Path $app) -and (Get-FileHash $app).Hash.ToLower() -eq $want) {
            Write-Host 'The newest Joy Portal is already here.'
        }
        else {
            Get-Part 'joy-portal.exe' $new
            if ((Get-FileHash $new).Hash.ToLower() -ne $want) { throw 'The file did not arrive whole. Nothing was changed.' }
            $was = @(Get-Process joy-portal -ErrorAction SilentlyContinue | Where-Object { $_.Path -eq $app })
            foreach ($p in $was) {
                [void]$p.CloseMainWindow()
                if (-not $p.WaitForExit(3000)) { Stop-Process -Id $p.Id -Force; [void]$p.WaitForExit(5000) }
            }
            if (Test-Path $app) { Move-Item $app $before -Force }
            try { Move-Item $new $app -Force }
            catch { if (Test-Path $before) { Move-Item $before $app -Force }; throw }
            Write-Host "Joy Portal is in $Folder"
        }
    }
    finally { Remove-Item $new, $sum -Force -ErrorAction SilentlyContinue }

    # A test (-From a folder) leaves the Start menu alone.
    if ($From -like 'https://*') {
        $link = (New-Object -ComObject WScript.Shell).CreateShortcut((Join-Path ([Environment]::GetFolderPath('Programs')) 'Joy Portal.lnk'))
        $link.TargetPath = $app; $link.WorkingDirectory = $Folder; $link.Save()
    }

    $view = 'SOFTWARE\{0}Microsoft\EdgeUpdate\Clients\{{F3017226-FE2A-4295-8BDF-00C3A9A7E4C5}}'
    $has = @("HKLM:\$($view -f 'WOW6432Node\')", "HKLM:\$($view -f '')", "HKCU:\$($view -f '')") | Where-Object {
        (Get-ItemProperty $_ -Name pv -ErrorAction SilentlyContinue).pv -notin $null, '', '0.0.0.0' }
    if (-not $has) { Write-Host 'This Windows has no WebView2 yet. Get it from https://developer.microsoft.com/microsoft-edge/webview2 before you start Joy Portal.' }
    elseif (-not $NoStart) {
        # Through Explorer, so that it is started as by a double-click, whatever window this runs in.
        Start-Process explorer.exe -ArgumentList "`"$app`""
        Write-Host 'Joy Portal is open. Add this computer from a device you already use.'
    }
}
