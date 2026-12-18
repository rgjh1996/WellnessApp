# WellnessCA first run for Windows x64. Author: Ryan.
param([switch]$CheckOnly, [switch]$SkipAI, [switch]$NoUsb, [switch]$Interactive)
$ErrorActionPreference = 'Stop'
$project = Split-Path -Parent $PSScriptRoot                                                  # Work from the extracted project.
Set-Location -LiteralPath $project                                                           # Support folders containing spaces.
$ProgressPreference = 'SilentlyContinue'
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
function Show-Step([int]$Step, [string]$Title) {                                             # Keep progress visible for large downloads.
    Write-Host ("{0}[{1}/5] {2}" -f [Environment]::NewLine, $Step, $Title) -ForegroundColor Cyan
}
function Show-Result([string]$Name, [bool]$Ready) {                                          # Label checks even on monochrome terminals.
    if ($Ready) { Write-Host "  OK      $Name" -ForegroundColor Green }
    else { Write-Host "  CHECK   $Name" -ForegroundColor Yellow }
}
function Test-WellnessApi {                                                                  # Identify an existing server by its health reply.
    try {
        $r = Invoke-RestMethod 'http://127.0.0.1:5211/api/health' -UseBasicParsing -TimeoutSec 3
        return $r.service -eq 'WellnessCA'
    } catch { return $false }
}
function Show-Login {                                                                        # Display only the chosen demo login.
    Write-Host 'Username: student1 or student2'
    $file = Join-Path $project '.env.local'
    if (!(Test-Path -LiteralPath $file)) { return }
    $line = Get-Content -LiteralPath $file | Where-Object { $_ -match '^DEMO_PASSWORD=' } | Select-Object -First 1
    if ($line) {
        Write-Host ('Initial demo password: ' + $line.Substring(14)) -ForegroundColor Cyan
        Write-Host 'Use the original password if these accounts already existed. Keep this screen private.'
    }
}
try {
    Write-Host 'WellnessCA   /   Windows setup' -ForegroundColor Cyan
    if (![Environment]::Is64BitProcess -or $env:PROCESSOR_ARCHITECTURE -ne 'AMD64') {
        throw 'Use 64-bit Windows on an Intel or AMD PC. Run Setup.cmd in File Explorer.'
    }
    foreach ($file in 'setup\Setup-Tools.ps1','setup\Setup-Database.ps1','Start-Backend.ps1',
                      'Build-Backend.ps1','backend\WellnessApi.csproj','global.json','Connect-Phone.ps1') {
        if (!(Test-Path -LiteralPath "$project\$file" -PathType Leaf)) {
            throw "Missing $file. Extract the entire ZIP, then open WellnessCA and run Setup.cmd."
        }
    }
    . "$PSScriptRoot\Setup-Tools.ps1"
    . "$PSScriptRoot\Setup-Database.ps1"
    if ($Interactive -and !$CheckOnly -and !$SkipAI -and !$NoUsb) {
        Write-Host 'Setup reuses installed tools and preserves your existing settings.'
        Write-Host 'Allow internet access and about 12 GB free for a new full installation.'
        Write-Host '  Enter   Full setup with AI and USB'
        Write-Host '  B       Basic setup without the AI downloads'
        Write-Host '  C       Check only, without installing or starting anything'
        $choice = Read-Host 'Choose Enter, B or C'
        if ($choice -notin '','B','C') { throw 'Run Setup.cmd again and choose Enter, B or C.' }
        $CheckOnly = $choice -eq 'C'
        $SkipAI = $choice -eq 'B'
    }
    if (!$CheckOnly) {
        $drive = [IO.DriveInfo]::new([IO.Path]::GetPathRoot($env:LOCALAPPDATA))
        if ($drive.IsReady -and $drive.AvailableFreeSpace -lt 12GB -and !$SkipAI) {
            Write-Host 'Disk space is low. For a new installation allow about 12 GB or choose B for basic use.' -ForegroundColor Yellow
        }
    }
    if ($CheckOnly) { Write-Host 'Inspecting this PC only. A stopped service is reported as unavailable.' }
    # Prepare only missing components. Check mode never starts services.
    Show-Step 1 'Microsoft .NET 10 SDK'
    $net = Initialize-WellnessDotnet -CheckOnly:$CheckOnly                                   # Reuse the SDK if present.
    Show-Step 2 'MySQL and local account settings'
    $db = Initialize-WellnessDatabase -ProjectRoot $project -CheckOnly:$CheckOnly            # Keep existing databases and credentials.
    Show-Step 3 'Android phone connection'
    $apk = Test-Path -LiteralPath "$project\WellnessCA.apk" -PathType Leaf                   # Look for the packaged Android build.
    if ($apk -and !$NoUsb) {
        Add-Type -AssemblyName System.IO.Compression.FileSystem
        $android = [IO.Compression.ZipFile]::OpenRead("$project\WellnessCA.apk")
        try { $apk = ($null -ne $android.GetEntry('AndroidManifest.xml') -and $null -ne $android.GetEntry('classes.dex')) }
        finally { $android.Dispose() }
    }
    $usb = $false
    if ($NoUsb) { Write-Host 'USB setup skipped.' }
    elseif (!$apk) { Write-Host 'Missing or invalid WellnessCA.apk. Extract the complete app package.' }
    else {
        $accepted = $true                                                                    # Ask about terms only for new downloads.
        if (!$CheckOnly -and !(Get-WellnessAdbPath)) {
            Write-Host 'Google Android SDK Platform-Tools are required to install the APK by USB.'
            Write-Host 'Read the Android SDK terms at https://developer.android.com/studio/terms'
            $accepted = $Interactive -and ((Read-Host 'Accept the terms and install Platform-Tools? [Y/N]') -eq 'Y')
        }
        if ($accepted) { $usb = Initialize-WellnessAdb -CheckOnly:$CheckOnly }
        else { Write-Host 'USB tools skipped. Install Platform-Tools separately or rerun Setup.cmd.' }
    }
    Show-Step 4 'Ollama, chat and food photos'
    $ai = $false
    if ($SkipAI) { Write-Host 'AI downloads skipped. Manual meals and wellness logs still work.' }
    else { $ai = Initialize-WellnessOllama -CheckOnly:$CheckOnly }
    Show-Step 5 'Application packages and API'
    # A normal setup verifies the database through a short-lived API process.
    $built = Test-Path -LiteralPath "$project\backend\bin\Debug\net10.0\WellnessApi.dll"
    $running = Test-WellnessApi                                                              # Do not start a duplicate backend.
    $verified = $running
    $listeners = [Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners()
    $free = $listeners.Port -notcontains 5211
    if ($CheckOnly) {
        if (!$built) { Write-Host 'No local API build yet. Run full or basic setup to restore NuGet packages.' }
        if (!$running -and $free) {
            Write-Host 'The API is stopped and port 5211 is available.'
            $verified = $true
        }
    } elseif (!$net -or !$db) {
        Write-Host 'Resolve .NET and MySQL first, then rerun Setup.cmd.'
    } elseif ($running) {
        throw 'A WellnessCA API is already running. Stop that API with Ctrl+C and rerun setup to check this copy.'
    } else {
        if (!$free) { throw 'Another program uses port 5211. Close it and run setup again.' }
        & "$project\Build-Backend.ps1"                                                       # Restore NuGet packages and compile.
        $built = $LASTEXITCODE -eq 0
        if (!$built) { throw 'Could not restore or compile the API. Check the build error and internet access, then retry.' }
        & "$project\Start-Backend.ps1" -Verify                                               # Check the API with the selected MySQL database.
        $verified = $LASTEXITCODE -eq 0
    }
    Write-Host ''
    Show-Result '.NET 10 SDK' $net
    Show-Result 'MySQL and settings' $db
    if (!$NoUsb) { Show-Result 'USB tools and packaged APK' $usb }
    if (!$SkipAI) { Show-Result 'Ollama and both AI models' $ai }
    Show-Result 'API build' $built
    if ($CheckOnly -and !$running) { Show-Result 'API port 5211 available' $free }
    else { Show-Result 'API health check' $verified }
    $complete = $net -and $db -and $built -and $verified -and ($NoUsb -or $usb) -and ($SkipAI -or $ai)
    if ($CheckOnly) {
        if (!$complete) { Write-Host 'Review CHECK items above. Run Setup.cmd to prepare missing components.'; exit 1 }
        Write-Host 'Checks passed. No installation was requested.'
        exit 0
    }
    if (!$db -or !$net -or !$built -or !$verified) { throw 'Fix the CHECK items above and rerun Setup.cmd.' }
    if (!$complete) { Write-Host 'Some features are unavailable. Rerun setup after correcting the items above.' }
    else { Write-Host 'Setup complete.' -ForegroundColor Green }
    Write-Host 'Use student1 or student2 with DEMO_PASSWORD from .env.local. Keep this file private.'
    if ($usb) {
        Write-Host 'To run by USB, unlock your phone, enable USB debugging, connect a data cable and approve the PC.'
        Write-Host 'On this phone choose Connection > Phone via USB > Test and save.'
        Write-Host 'For later runs, double-click Run-USB.cmd. Leave the API window open.'
    }
    if ($Interactive) {
        $private = ![Console]::IsInputRedirected -and ![Console]::IsOutputRedirected         # Keep the password out of redirected results.
        if ($private -and (Read-Host 'Show the initial demo password on this screen? [Y/N]') -eq 'Y') {
            Show-Login
        }
        if ($usb -and ((Read-Host 'Install and open the APK on your connected USB phone now? [Y/N]') -eq 'Y')) {
            & "$project\Connect-Phone.ps1" -StartBackend -Install
        }
    }
    if (!$complete) { exit 1 }
    exit 0
} catch {
    Write-Host ("Setup needs attention. " + $_.Exception.Message) -ForegroundColor Yellow
    exit 1
}
