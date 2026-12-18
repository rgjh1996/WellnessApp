param(                                                                                             # Author: ryan. Connect one phone to the Wellness API.
    [string]$Serial,                                                                               # Set the adb serial if several devices are connected.
    [switch]$StartBackend,                                                                         # Start the local API when needed.
    [switch]$Install                                                                               # Update the debug APK without clearing app data.
)                                                                                                  # Windows PowerShell or PowerShell 7.

$ErrorActionPreference = 'Stop'                                                                    # Stop when a required step fails.
. "$PSScriptRoot\setup\Setup-Tools.ps1"                                                            # Find existing or setup-installed tools.
$adb = Get-WellnessAdbPath                                                                         # Use Android Debug Bridge for this phone.
if (!$adb) { throw 'Run Setup.cmd to install Android Platform-Tools.' }

$listing = & $adb devices                                                                          # Check the current USB debugging connections.
if ($LASTEXITCODE -ne 0) {                                                                         # Stop on a tool error.
    throw 'adb could not list devices. Check Android SDK Platform-Tools.'                          # Explain the failed device lookup.
}                                                                                                  # Keep only usable adb output.
$devices = @(foreach ($line in $listing) {                                                         # Keep the serial and connection state.
    if ($line -notmatch '^(\S+)\s+(device|offline|unauthorized)\s*$') { continue }                 # Ignore headings and empty lines.
    $id = $Matches[1]                                                                              # Device identifier as reported by adb.
    $state = $Matches[2]                                                                           # Save before any later pattern match.
    if ($Serial -and $id -cne $Serial) { continue }                                                # Honour the explicitly selected device.
    if (!$Serial -and $id -match '^emulator-') { continue }                                        # Skip Android Studio emulators by default.
    [pscustomobject]@{ Id = $id; State = $state }                                                  # Keep one entry per matching device.
})                                                                                                 # Use an array even for a single phone.
if ($devices.Count -eq 0) {                                                                        # No matching phone was found.
    if ($Serial) { throw "Device '$Serial' was not found. Check the serial with adb devices." }    # Avoid selecting a different device.
    throw ('Connect an unlocked phone with a USB data cable. ' +                                   # Explain the cable requirement.
        'Enable USB debugging under Developer options and check adb devices.')                     # Guide USB setup.
}                                                                                                  # Continue with an unambiguous target.
if ($devices.Count -gt 1) {                                                                        # Never guess which phone should receive the app.
    $ids = $devices.Id -join ', '                                                                  # List the available serials.
    throw "Several phones are connected ($ids). Run again with -Serial followed by one serial."    # Request an explicit selection.
}                                                                                                  # All remaining commands address only this device.
$Serial = $devices[0].Id                                                                           # Pass the selected serial to every adb command.
switch ($devices[0].State) {                                                                       # Explain common connection problems.
    'unauthorized' {                                                                               # Wait for consent on the phone.
        throw ('Unlock the phone, accept the Allow USB debugging prompt ' +                        # Authorise this PC.
            'for this computer, then try again.')                                                  # Ask the user to reconnect.
    }                                                                                              # Skip installation without consent.
    'offline' {                                                                                    # Retry after reconnection.
        throw ('The phone is offline. Reconnect the USB cable, ' +                                 # Explain the connection failure.
            'unlock the phone and run this script again.')                                         # Show how to retry.
    }                                                                                              # No forwarding while offline.
}                                                                                                  # Only an authorized device reaches the next step.

function Test-WellnessApi {                                                                        # Check the identity of the service on port 5211.
    try {                                                                                          # A stopped server is normal on the first launch.
        $url = 'http://127.0.0.1:5211/api/health'                                                  # Use the local health route.
        $result = Invoke-RestMethod $url -TimeoutSec 2 -UseBasicParsing                            # Send no credentials.
        return $result.service -eq 'WellnessCA'                                                    # Reject other apps.
    } catch { return $false }                                                                      # Allow a cold start.
}                                                                                                  # End health check.
if ($StartBackend -and !(Test-WellnessApi)) {                                                      # Start the API once.
    if (!(Test-Path "$PSScriptRoot/.env.local")) {                                                 # Require local configuration.
        throw 'Run Setup.cmd first to prepare this PC.'                                            # Direct the user to the setup notes.
    }                                                                                              # Keep credentials out of shell arguments.
    Write-Host 'Starting Wellness API. Keep its window open while using the phone.'                # Explain the second console.
    $server = Start-Process powershell.exe -WorkingDirectory $PSScriptRoot -ArgumentList @(        # Show the API console so the user can stop it.
        '-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', '.\Start-Backend.ps1'                 # Use the project launcher.
    ) -PassThru                                                                                    # Keep the process handle for the startup check.
    for ($i = 0; $i -lt 100; $i++) {                                                               # Wait for the build and database checks.
        if ($server.HasExited -or (Test-WellnessApi)) { break }                                    # Proceed once Kestrel starts.
        Start-Sleep -Seconds 1                                                                     # Avoid constant polling.
    }                                                                                              # End startup wait.
}                                                                                                  # Existing VS Code sessions can remain running.
if (!(Test-WellnessApi)) {                                                                         # Stop before changing the phone.
    throw ('Wellness API unavailable. Check MySQL and run ' +                                      # Check the database first.
        'Start-Backend.ps1 in a terminal for details.')                                            # Show how to inspect the startup error.
}                                                                                                  # The API is responding.
if ($Install) {                                                                                    # Locate the package before opening the USB tunnel.
    $apk = Join-Path $PSScriptRoot 'WellnessCA.apk'                                                # Prefer the supplied APK beside this script.
    if (!(Test-Path -LiteralPath $apk -PathType Leaf)) {                                           # Android Studio builds into the app module.
        $apk = Join-Path $PSScriptRoot 'android/app/build/outputs/apk/debug/app-debug.apk'         # Fall back to the local debug build.
    }                                                                                              # Check that a real APK exists.
    if (!(Test-Path -LiteralPath $apk -PathType Leaf)) {                                           # Avoid a partial setup.
        throw 'Build the debug APK in Android Studio or place WellnessCA.apk beside this script.'  # Show both APK options.
    }                                                                                              # A local APK is ready to install.
}                                                                                                  # Skip installation when the app is already present.

& $adb -s $Serial reverse tcp:5211 tcp:5211                                                        # Connect the phone's loopback port to the PC's API.
if ($LASTEXITCODE -ne 0) {                                                                         # Stop if the tunnel failed.
    throw 'USB port forwarding failed. Reconnect the phone and check USB debugging.'               # Explain how to reconnect.
}                                                                                                  # Forwarding succeeded.
if ($Install) {                                                                                    # Update the app only when requested.
    & $adb -s $Serial install -r $apk                                                              # Preserve the current app data.
    if ($LASTEXITCODE -ne 0) {                                                                     # Never uninstall automatically.
        throw ('Installation failed. Check the phone prompt and make sure ' +                      # Look for a device confirmation.
            'the APK uses the same signing key.')                                                  # Keep existing app data intact.
    }                                                                                              # The package was installed.
}                                                                                                  # Launch the existing or newly installed app.
$launch = & $adb -s $Serial shell am start -W -n sg.edu.nus.iss.wellness/.MainActivity 2>&1        # Wait for the login activity.
if ($LASTEXITCODE -ne 0 -or ($launch -match '^Error')) {                                           # Check Android errors even after a normal shell exit.
    throw "Could not open Wellness CA. Run again with -Install. $launch"                           # Include the device error.
}                                                                                                  # The app is available.
Write-Host "Wellness CA opened on $Serial. Keep the USB cable connected and the backend running."  # Remind the user how the connection works.
