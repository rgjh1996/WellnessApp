$ErrorActionPreference = 'Stop'                                   # Stop on script errors.
Set-Location -LiteralPath $PSScriptRoot                           # Use the solution directory.
. "$PSScriptRoot\setup\Setup-Tools.ps1"                           # Share SDK discovery with setup.
$sdk = Get-WellnessDotnetPath                                     # Use an SDK with ASP.NET Core 10.
if (!$sdk) { throw 'Run Setup.cmd to install the .NET 10 SDK.' }  # A runtime alone cannot build.
$env:DOTNET_ROOT = Split-Path -Parent $sdk                        # Use the same runtime for this process.
& $sdk build backend/WellnessApi.csproj --nologo                  # Compile the backend; author: ryan.
exit $LASTEXITCODE                                                # Report build result to VS Code.
