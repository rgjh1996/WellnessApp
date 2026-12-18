param([switch]$Verify)                                                                     # Setup briefly runs this API to check the database.
$ErrorActionPreference = 'Stop'                                                            # Stop on the first failure.
Set-Location -LiteralPath $PSScriptRoot                                                    # Author Ryan. Run from the project root.
. "$PSScriptRoot\setup\Setup-Tools.ps1"                                                    # Reuse the SDK and model checks.
. "$PSScriptRoot\setup\Setup-Database.ps1"                                                 # Use the same MySQL installation as setup.
$sdk = Get-WellnessDotnetPath                                                              # Find an SDK with ASP.NET Core 10.
if (!$sdk) { throw 'Run Setup.cmd to install the .NET 10 SDK.' }                           # A runtime alone cannot build.
$env:DOTNET_ROOT = Split-Path -Parent $sdk                                                 # Use this SDK for the current terminal.
$configPath = Join-Path $PSScriptRoot '.env.local'                                         # Never include private settings in the ZIP.
if (Test-Path -LiteralPath $configPath) {                                                  # Use saved settings when available.
    foreach ($line in Get-Content -LiteralPath $configPath) {                              # Read one value at a time.
        if ($line -match '^([A-Z_]+)=(.*)$') {                                             # Split at the first equals sign.
            [Environment]::SetEnvironmentVariable($matches[1], $matches[2], 'Process')     # Keep settings local.
        }                                                                                  # Ignore blank lines and comments.
    }                                                                                      # Finish reading settings.
    if (!$Verify) {                                                                        # Setup already prepared these services.
        $ready = Initialize-WellnessDatabase -ProjectRoot $PSScriptRoot -StartOnly         # Restart managed MySQL.
        if (!$ready) { throw 'Check MySQL and run Setup.cmd again.' }                      # Records need the database.
        [void](Initialize-WellnessOllama -StartOnly)                                       # Missing AI does not block manual records.
    }                                                                                      # Never download anything on an ordinary launch.
}                                                                                          # Manual launches can still use terminal prompts.
Set-WellnessDefaults                                                                       # Ask only for missing credentials.
$env:ASPNETCORE_URLS = 'http://127.0.0.1:5211'                                             # USB and emulator address on the PC.
if ($Verify) { Test-WellnessBackend $sdk $PSScriptRoot; exit 0 }                           # Test, then close only the probe.
& $sdk run --project backend/WellnessApi.csproj --no-launch-profile                        # Serve the app until Ctrl+C.
exit $LASTEXITCODE                                                                         # Pass the result back to VS Code.
