# Author: ryan. Loaded by setup and by the normal backend launcher.
# Keep the database outside the downloaded project so replacing source files leaves records intact.
function Get-WellnessServer([string]$HomeFolder, [string]$Minor) {                         # Find compatible local MySQL binaries.
    $folders = @("$HomeFolder\mysql-8.4.13.1-winx64", "$env:ProgramFiles\MySQL\MySQL Server 8.4",
                 "$env:ProgramFiles\MySQL\MySQL Server 8.0")
    $cmd = Get-Command mysqld.exe -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($cmd) { $folders += Split-Path -Parent (Split-Path -Parent $cmd.Source) }
    foreach ($folder in $folders) {
        $file = Get-Item -LiteralPath "$folder\bin\mysqld.exe" -ErrorAction SilentlyContinue
        if (!$file) { continue }
        $version = $file.VersionInfo.ProductVersion
        if ($version -match '^(8\.[04])\.' -and (!$Minor -or $Minor -eq $Matches[1])) {
            return $folder                                                                 # Keep the installed release series.
        }
    }
}

function Install-WellnessServer([string]$HomeFolder) {                                     # Only used when the local server is absent.
    $filename = 'mysql-8.4.13.1-winx64.zip'                                                # Oracle MySQL Community Server, Windows x64.
    $expected = 'b96b13299bd0e74deaf543ae77d7aea5dac57bfae24ae30902d8899912a43382'
    $archive = Join-Path $HomeFolder $filename
    $web = New-Object Net.WebClient
    Write-Host 'Downloading MySQL 8.4 for this Windows account (268 MB)...'
    try {
        try { $web.DownloadFile("https://cdn.mysql.com/Downloads/MySQL-8.4/$filename", $archive) }
        catch { $web.DownloadFile("https://cdn.mysql.com/archives/mysql-8.4/$filename", $archive) }
        if ((Get-FileHash -LiteralPath $archive -Algorithm SHA256).Hash -ne $expected) {
            throw 'MySQL archive verification failed. Check your network and run setup again.'
        }
        Add-Type -AssemblyName System.IO.Compression.FileSystem
        [IO.Compression.ZipFile]::ExtractToDirectory($archive, $HomeFolder)                # Unpack only after the checksum matches.
    } finally {
        $web.Dispose()
        Remove-Item -LiteralPath $archive -Force -ErrorAction SilentlyContinue             # Keep only the installed program.
    }
}

function Install-WellnessRuntime {                                                         # Installer must be signed by Microsoft.
    $url = 'https://aka.ms/vc14/vc_redist.x64.exe'                                         # MySQL requires the Microsoft Visual C++ runtime.
    $installer = Join-Path $env:TEMP ("wellness-vc-" + [guid]::NewGuid() + '.exe')
    $web = New-Object Net.WebClient
    Write-Host 'Windows may ask you to approve Microsoft Visual C++ x64.'
    try {
        $web.DownloadFile($url, $installer)
        $signature = Get-AuthenticodeSignature -LiteralPath $installer
        if ($signature.Status -ne 'Valid' -or $signature.SignerCertificate.Subject -notmatch '^CN=Microsoft Corporation,') {
            throw 'Could not verify the Microsoft installer. Check your internet connection and Windows date.'
        }
        $process = Start-Process -FilePath $installer -ArgumentList '/install /passive /norestart' `
            -WindowStyle Hidden -Wait -PassThru
        if ($process.ExitCode -eq 3010) { throw 'Restart Windows and run setup again to finish Visual C++.' }
        if ($process.ExitCode -ne 0) { throw "Install Visual C++ x64 from $url and run setup again." }
    } finally {
        $web.Dispose()
        Remove-Item -LiteralPath $installer -Force -ErrorAction SilentlyContinue
    }
}

function Get-WellnessPortStatus([string]$Address, [int]$Port) {                            # No password is sent during this check.
    $client = New-Object Net.Sockets.TcpClient
    try {
        $request = $client.BeginConnect($Address, $Port, $null, $null)
        if (!$request.AsyncWaitHandle.WaitOne(1500)) { return 'offline' }
        $client.EndConnect($request)
        $client.ReceiveTimeout = 1500
        $buffer = New-Object byte[] 72
        $length = $client.GetStream().Read($buffer, 0, $buffer.Length)                     # The server sends a greeting before authentication.
        if ($length -gt 6 -and $buffer[4] -eq 10) {
            $version = [Text.Encoding]::ASCII.GetString($buffer, 5, $length-5).Split([char]0)[0]
            if ($version -match '^[89]\.\d+\.\d+') { return 'mysql' }
        }
        return 'busy'
    } catch {
        if ($client.Connected) { return 'busy' }
        return 'offline'
    } finally { $client.Dispose() }
}

function New-WellnessSecret([switch]$Demo) {
    $random = [Security.Cryptography.RandomNumberGenerator]::Create()
    $bytes = New-Object byte[] 16
    try { $random.GetBytes($bytes) } finally { $random.Dispose() }
    $text = 'Aa9!' + [BitConverter]::ToString($bytes).Replace('-', '')
    if ($Demo) {
        $alphabet = '23456789abcdefghijkmnpqrstuvwxyz'                                     # 32 symbols, no 0, 1, l or o.
        $text = -join ($bytes[0..13] | ForEach-Object { $alphabet[$_ -band 31] })
    }
    return ConvertTo-SecureString $text -AsPlainText -Force
}

function Initialize-WellnessDatabase([string]$ProjectRoot, [switch]$CheckOnly, [switch]$StartOnly) {
    $ErrorActionPreference = 'Stop'
    $homeFolder = Join-Path $env:LOCALAPPDATA 'WellnessCA\mysql'
    $config = Join-Path $ProjectRoot '.env.local'                                          # Never replace existing local settings.
    $access = Join-Path $homeFolder 'access.xml'                                           # Protected with Windows user encryption.
    $data = Join-Path $homeFolder 'data'                                                   # Private storage outside the ZIP.
    $course = Join-Path $ProjectRoot '..\..\Backend\YK\.local'
    $settings = @{MYSQL_HOST='127.0.0.1'; MYSQL_PORT='3306'}
    $configured = Test-Path -LiteralPath $config
    $courseDB = $false
    $state = $null
    $sql = $null
    $pending = Join-Path $homeFolder 'needs-account'                                       # Resume if interrupted before creating the DB user.
    $fresh = $false
    $minor = ''
    try {
        if ($configured) {                                                                 # Read this project's own settings.
            foreach ($line in Get-Content -LiteralPath $config) {
                if ($line -match '^([A-Z_]+)=(.*)$') { $settings[$Matches[1]] = $Matches[2] }
            }
        } elseif ($env:MYSQL_USERNAME -or $env:MYSQL_PASSWORD) {
            Write-Host 'Ignoring system MySQL credentials. Only the project .env.local can select an existing account.'
        }
        if ($configured) {                                                                 # Read this project's own settings.
            if (!$settings.MYSQL_USERNAME -or !$settings.MYSQL_PASSWORD -or
                $settings.MYSQL_PASSWORD -eq 'CHANGE_THIS_PASSWORD' -or
                ([string]$settings.DEMO_PASSWORD).Length -lt 8 -or
                $settings.DEMO_PASSWORD -eq 'CHOOSE_AT_LEAST_8_CHARACTERS') {
                throw 'Complete the MySQL credentials and demo password in .env.local. Existing values are preserved.'
            }
            $port = [int]$settings.MYSQL_PORT                                              # Use the configured port when present.
            if ($port -lt 1 -or $port -gt 65535) { throw 'Check MYSQL_PORT in .env.local.' }
            $status = Get-WellnessPortStatus $settings.MYSQL_HOST $port
            if ($status -eq 'mysql') {
                Write-Host "MySQL is responding on port $port. API startup checks the account."
                return $true
            }
            if ($status -eq 'busy') { throw "Port $port is in use by another program. Check MYSQL_PORT in .env.local." }
            $local = $settings.MYSQL_HOST -in '127.0.0.1','localhost'
            $courseDB = $local -and $port -eq 3307 -and (Test-Path -LiteralPath "$course\mysql-data\mysql.ibd")
            if ($courseDB) {
                $minor = '8.0'                                                             # The YK course database uses 8.0.
                $data = Join-Path $course 'mysql-data'
                if ($CheckOnly) { throw 'Course MySQL is stopped. Run setup or Start course MySQL in Backend\YK.' }
            } elseif (!$local -or $settings.WELLNESS_MANAGED_DB -ne '1') {
                throw "Start your configured MySQL on port $port and run setup again. Your settings were kept."
            } elseif (!(Test-Path -LiteralPath $access)) {
                throw 'This .env.local belongs to a different PC. Extract the original package to a fresh folder.'
            }
        } elseif ($StartOnly) {
            throw 'Run first-time setup to prepare the database and login details.'
        }
        if (!$courseDB -and (Test-Path -LiteralPath $access)) {
            $state = Import-Clixml -LiteralPath $access                                    # Reopen this user's managed database.
            $minor = $state.Minor
            if ($configured -and $state.Port -ne $port) { throw 'Check MYSQL_PORT in .env.local.' }
            $port = $state.Port
        }
        $base = Get-WellnessServer $homeFolder $minor
        $key = 'HKLM:\SOFTWARE\Microsoft\VisualStudio\14.0\VC\Runtimes\x64'
        $runtime = Get-ItemProperty -LiteralPath $key -ErrorAction SilentlyContinue
        $needVC = !$runtime -or $runtime.Installed -ne 1 -or $runtime.Minor -lt 29
        if ($CheckOnly) {                                                                  # Inspection ends before any changes.
            if (!$base) { Write-Host 'MySQL 8.x is missing. Setup can download it.' }
            else { Write-Host 'MySQL 8.x is installed.' }
            if ($needVC) { Write-Host 'The Microsoft Visual C++ x64 runtime needs installation.' }
            if (!$configured) { Write-Host 'Run setup to create .env.local for this PC.' }
            else { Write-Host 'The private MySQL server is stopped. Launch the app to start it.' }
            return $false
        }
        if ($StartOnly -and ($needVC -or !$base)) { throw 'Run first-time setup to repair MySQL prerequisites.' }
        if ($needVC) { Install-WellnessRuntime }                                           # Only install the missing runtime.
        if (!$base) {
            if ($minor -eq '8.0') { throw 'Restore MySQL Server 8.0 to reopen this existing database.' }
            [void][IO.Directory]::CreateDirectory($homeFolder)
            Install-WellnessServer $homeFolder
            $base = Get-WellnessServer $homeFolder '8.4'
            if (!$base) { throw 'MySQL setup is incomplete. Install MySQL Community Server 8.4 and retry.' }
        }
        $server = Join-Path $base 'bin\mysqld.exe'
        $opts = "--no-defaults --basedir=`"$base`" --datadir=`"$data`""
        $fresh = !$courseDB -and !(Test-Path -LiteralPath "$data\mysql.ibd")
        if ($fresh) {
            if ($StartOnly -or $configured) { throw 'Data missing. Restore your managed database before continuing.' }
            if (!$state) {
                $port = 3308                                                               # Avoid the default and the course ports.
                while ((Get-WellnessPortStatus '127.0.0.1' $port) -ne 'offline') {
                    if (++$port -gt 3320) { throw 'No free local MySQL port from 3308 through 3320.' }
                }
                $minor = (Get-Item -LiteralPath $server).VersionInfo.ProductVersion.Substring(0,3)
                $state = [pscustomobject]@{
                    Minor=$minor; Port=$port
                    Admin=New-WellnessSecret
                    App=New-WellnessSecret
                    Demo=New-WellnessSecret -Demo
                }
                [void][IO.Directory]::CreateDirectory($homeFolder)
                $state | Export-Clixml -LiteralPath $access -NoClobber                     # Windows encrypts the secure strings.
            }
            [IO.File]::WriteAllText($pending, '1')
            Write-Host 'Preparing an empty MySQL database for this Windows account...'
            $init = Start-Process -FilePath $server -ArgumentList "$opts --initialize --console" `
                -WindowStyle Hidden -Wait -PassThru -RedirectStandardError "$homeFolder\initialize.log"
            if ($init.ExitCode -ne 0) { throw 'MySQL initialization failed. Check disk space and the MySQL installation.' }
            Remove-Item -LiteralPath "$homeFolder\initialize.log" -Force
        }
        if (!$courseDB -and !$state) { throw 'The local data folder already exists. Locate its original .env.local.' }
        if (!$configured) {
            $app = [Net.NetworkCredential]::new('', $state.App).Password
            $demo = [Net.NetworkCredential]::new('', $state.Demo).Password
        }
        $log = Join-Path $homeFolder 'server.log'
        if ($courseDB) { $log = Join-Path $course 'mysql-error.log' }
        $opts += " --bind-address=127.0.0.1 --port=$port --mysqlx=OFF --skip-log-bin --log-error=`"$log`""
        $opts += ' --innodb-buffer-pool-size=64M --max-connections=20'                     # Limit memory on student PCs.
        $createUser = !$configured -and (Test-Path -LiteralPath $pending)
        if ($createUser) {                                                                 # First launch only. Existing accounts stay intact.
            $sql = Join-Path $homeFolder 'first-run.sql'
            $admin = [Net.NetworkCredential]::new('', $state.Admin).Password
            @("ALTER USER 'root'@'localhost' IDENTIFIED BY '$admin';",
              "CREATE DATABASE IF NOT EXISTS wellness_ca CHARACTER SET utf8mb4;",
              "CREATE USER IF NOT EXISTS 'wellness_app'@'127.0.0.1' IDENTIFIED BY '$app';",
              "GRANT ALL ON ``wellness\_ca``.* TO 'wellness_app'@'127.0.0.1';") | Set-Content -LiteralPath $sql -Encoding ascii
            $opts += " --init-file=`"$sql`""
        }
        if ($configured -or (Get-WellnessPortStatus '127.0.0.1' $port) -ne 'mysql') {
            Write-Host "Starting local MySQL on port $port..."
            $db = Start-Process -FilePath $server -ArgumentList $opts -WindowStyle Hidden -PassThru
            if ($courseDB) { $db.Id | Set-Content -LiteralPath "$course\mysql.pid" -Encoding ascii }
            for ($i=0; $i -lt 90; $i++) {                                                  # Wait for the actual server greeting.
                if ($db.HasExited) { throw "MySQL stopped during startup. Check $log." }
                if ((Get-WellnessPortStatus '127.0.0.1' $port) -eq 'mysql') { break }
                Start-Sleep -Milliseconds 500
            }
            if ($i -ge 90) { throw "MySQL took too long to start. Check $log." }
        }
        if ($createUser) { Remove-Item -LiteralPath $pending -Force }                      # First launch only. Existing accounts stay intact.
        if (!$configured) {
            @("WELLNESS_MANAGED_DB=1","MYSQL_HOST=127.0.0.1","MYSQL_PORT=$port","MYSQL_DATABASE=wellness_ca",
              "MYSQL_USERNAME=wellness_app","MYSQL_PASSWORD=$app","DEMO_PASSWORD=$demo","OLLAMA_URL=http://127.0.0.1:11434",
              "OLLAMA_MODEL=llama3.2:3b-instruct-q4_K_M","OLLAMA_VISION_MODEL=qwen3-vl:2b-instruct") |
                Out-File -LiteralPath $config -Encoding ascii -NoClobber                   # Only write a new configuration.
            Write-Host 'For student1 or student2, use DEMO_PASSWORD in .env.local. Keep that file private.'
        }
        Write-Host "MySQL is ready on local port $port."
        return $true
    } catch {
        Write-Host ("Database: " + $_.Exception.Message) -ForegroundColor Yellow
        return $false
    } finally {
        if ($sql) { Remove-Item -LiteralPath $sql -Force -ErrorAction SilentlyContinue }   # Discard transient SQL even after a failed start.
    }
}
