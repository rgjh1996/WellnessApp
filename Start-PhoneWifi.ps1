param([string]$Address, [switch]$PrepareOnly)                                                  # Author: ryan. Choose an adapter if several are active.
$ErrorActionPreference = 'Stop'                                                                # Report configuration problems before starting the server.
$folder = Join-Path $env:LOCALAPPDATA 'WellnessCA'                                             # The private key belongs to this Windows account.
$privateFile = Join-Path $folder 'wellness.pfx'                                                # Keep private material outside the project and ZIP.
$resources = Join-Path $PSScriptRoot 'android/app/src/main/res/raw'                            # Android needs only the public certificate.
$publicFile = Join-Path $resources 'wellness_pc.cer'                                           # Trust this PC specifically for the Wi-Fi connection.
if (!(Test-Path -LiteralPath $privateFile)) {                                                  # Create the identity once per PC.
    New-Item -ItemType Directory -Force -Path $folder | Out-Null                               # Store it under LocalAppData.
    $key = [Security.Cryptography.RSACng]::new(3072)                                           # Generate a unique key pair.
    $request = [Security.Cryptography.X509Certificates.CertificateRequest]::new(               # Build a server certificate.
        'CN=wellness.home.arpa', $key, [Security.Cryptography.HashAlgorithmName]::SHA256,      # Use the app's fixed host name.
        [Security.Cryptography.RSASignaturePadding]::Pkcs1)                                    # Sign with the local RSA key.
    $names = [Security.Cryptography.X509Certificates.SubjectAlternativeNameBuilder]::new()     # Android verifies the DNS name.
    $names.AddDnsName('wellness.home.arpa')                                                    # The app resolves this name to the entered LAN address.
    $request.CertificateExtensions.Add($names.Build())                                         # Include the name in the certificate.
    $now = [DateTimeOffset]::UtcNow                                                            # Use a consistent validity window.
    $cert = $request.CreateSelfSigned($now.AddMinutes(-10), $now.AddYears(3))                  # No system trust store changes are needed.
    [IO.File]::WriteAllBytes($privateFile,                                                     # Only Kestrel reads this file.
        $cert.Export([Security.Cryptography.X509Certificates.X509ContentType]::Pfx))           # Keep the private key on this PC.
    $cert.Dispose()                                                                            # Release the generated certificate.
    $key.Dispose()                                                                             # Release the private key handle.
}                                                                                              # Reuse the same identity across restarts and IP changes.
$certificate = [Security.Cryptography.X509Certificates.X509Certificate2]::new($privateFile)    # Load the local identity.
$publicBytes = $certificate.RawData                                                            # This contains no private key.
$certificate.Dispose()                                                                         # Finish reading the certificate.
New-Item -ItemType Directory -Force -Path $resources | Out-Null                                # Also support a fresh checkout.
if (!(Test-Path $publicFile) -or                                                               # Publish on the first run.
    [Convert]::ToBase64String([IO.File]::ReadAllBytes($publicFile)) -ne                        # Compare the existing certificate.
    [Convert]::ToBase64String($publicBytes)) {                                                 # Rebuild only if this PC's certificate changed.
    [IO.File]::WriteAllBytes($publicFile, $publicBytes)                                        # Publish the public certificate to Android resources.
    Write-Host 'New PC certificate. Build and install the Android app once from this folder.'  # The old APK trusts a different key.
}                                                                                              # End certificate setup.
if ($PrepareOnly) { return }                                                                   # Allow the APK to be built before starting Wi-Fi.
$addresses = Get-NetIPConfiguration |                                                          # Inspect the PC's adapters.
    Where-Object IPv4DefaultGateway |                                                          # Prefer active network adapters.
    ForEach-Object { $_.IPv4Address.IPAddress }                                                # Read their IPv4 addresses.
if (!$Address) {                                                                               # Choose a private IPv4 address.
    $Address = $addresses |                                                                    # Check local interfaces only.
        Where-Object { $_ -match '^(10\.|192\.168\.|172\.(1[6-9]|2[0-9]|3[01])\.)' } |         # Allow private address ranges.
        Select-Object -First 1                                                                 # Use one interface.
}                                                                                              # An explicit address takes priority.
if ($Address -notin $addresses -or                                                             # Reject addresses outside this PC.
    $Address -notmatch '^(10\.|192\.168\.|172\.(1[6-9]|2[0-9]|3[01])\.)') {                    # Avoid binding to public IPs.
    throw ('Connect to a trusted local network and specify -Address ' +                        # Show which option to supply.
        'with this PC''s private IPv4 address.')                                               # Use this PC's private address.
}                                                                                              # Use only a verified local address.
$env:ASPNETCORE_Kestrel__Endpoints__Phone__Url = "https://$Address" + ':5212'                  # Bind TLS to this single interface.
$env:ASPNETCORE_Kestrel__Endpoints__Phone__Certificate__Path = $privateFile                    # Keep the private key on the PC.
$env:ASPNETCORE_Kestrel__Endpoints__Local__Url = 'http://127.0.0.1:5211'                       # Preserve emulator and USB support.
Write-Host "Wellness CA > Connection > Wi-Fi. Enter $Address on the phone."                    # Show the current address without credentials.
& "$PSScriptRoot/Start-Backend.ps1"                                                            # Reuse the normal database and AI settings.
