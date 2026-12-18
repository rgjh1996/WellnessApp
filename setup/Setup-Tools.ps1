# WellnessCA | Ryan | Windows x64. This file defines functions. Dot-sourcing it changes no settings.

function Get-WellnessProjectFolder {
    if ((Split-Path -Leaf $PSScriptRoot) -eq 'setup') { return Split-Path -Parent $PSScriptRoot }
    return $PSScriptRoot
}

function Get-WellnessToolFolder {
    return Join-Path $env:LOCALAPPDATA 'WellnessCA\tools'                                  # Keep these tools private to this user.
}

function Install-WellnessToolZip($Name, $Url, $Checksum) {
    $root = Get-WellnessToolFolder
    if ($Name -notmatch '^[a-z0-9][a-z0-9.-]+$' -or $Url -notlike 'https://*') { throw 'Invalid tool source.' }
    $target = Join-Path $root $Name
    if (Test-Path -LiteralPath $target) {
        throw "An unusable copy exists in $target. Rename it and run setup again."
    }

    $work = Join-Path $root ([Guid]::NewGuid().ToString('N').Substring(0, 12))
    $zip = Join-Path $work 'package.zip'
    $ready = Join-Path $work 'ready'
    try {
        [IO.Directory]::CreateDirectory($ready) | Out-Null                                 # Extract away from working installations.
        Write-Host "  Downloading $Name. Keep this window open."
        $curl = Join-Path $env:SystemRoot 'System32\curl.exe'
        if (Test-Path -LiteralPath $curl) {
            $options = @('--disable', '--fail', '--location', '--proto', '=https', '--retry', '2')
            & $curl @options --progress-bar --output $zip $Url                             # Show progress for large files.
            if ($LASTEXITCODE) { throw "Download failed. Check your internet connection and retry." }
        } else {
            $ProgressPreference = 'SilentlyContinue'                                       # Avoid slow progress updates in Windows PowerShell.
            $tls = [Net.ServicePointManager]::SecurityProtocol
            try {
                [Net.ServicePointManager]::SecurityProtocol = $tls -bor [Net.SecurityProtocolType]::Tls12
                Invoke-WebRequest -Uri $Url -OutFile $zip -UseBasicParsing -ErrorAction Stop
            } finally { [Net.ServicePointManager]::SecurityProtocol = $tls }
        }
        $algorithm = if ($Checksum.Length -eq 128) { 'SHA512' } else { 'SHA256' }
        $actual = (Get-FileHash -LiteralPath $zip -Algorithm $algorithm -ErrorAction Stop).Hash
        if ($actual -ne $Checksum) { throw "Checksum mismatch. The $Name download was rejected." }

        Write-Host "  Verified $Name. Unpacking..."
        $tar = Join-Path $env:SystemRoot 'System32\tar.exe'
        if (Test-Path -LiteralPath $tar) {
            & $tar -xf $zip -C $ready                                                      # Windows tar handles long paths in the SDK.
            if ($LASTEXITCODE) { throw 'Could not unpack the ZIP. Check free disk space.' }
        } else {
            Expand-Archive -LiteralPath $zip -DestinationPath $ready -ErrorAction Stop
        }
        $source = (Resolve-Path -LiteralPath $ready -ErrorAction Stop).ProviderPath
        if ($source -ne $ready -or [IO.Path]::GetDirectoryName($target) -ne $root) {
            throw 'Unexpected install path.'
        }
        [IO.Directory]::Move($source, $target)                                             # Only publish after extraction succeeds.
    } finally {
        $temp = Get-Item -LiteralPath $work -Force -ErrorAction SilentlyContinue
        if ($temp -and !$temp.LinkType -and $temp.FullName -eq $work -and
            $temp.Parent.FullName -eq $root -and $temp.Name -match '^[0-9a-f]{12}$') {
            Remove-Item -LiteralPath $work -Recurse -Force -ErrorAction SilentlyContinue   # Drop our own download only.
        }
    }
}

function Get-WellnessDotnetPath {
    $tools = Get-WellnessToolFolder
    $vsCode = 'Code\User\globalStorage\ms-dotnettools.vscode-dotnet-runtime\.dotnet'
    $paths = @(
        "$env:APPDATA\$vsCode\dotnet.exe"                                                  # SDK installed by the VS Code extension.
        Get-Command dotnet.exe -CommandType Application -ErrorAction SilentlyContinue |
            Select-Object -ExpandProperty Source
        "$env:ProgramFiles\dotnet\dotnet.exe"
        "$env:USERPROFILE\.dotnet\dotnet.exe"
        "$tools\dotnet-10.0.405\dotnet.exe"
    )
    foreach ($exe in ($paths | Select-Object -Unique)) {
        if (!(Test-Path -LiteralPath $exe -PathType Leaf -ErrorAction SilentlyContinue)) { continue }
        try {
            $sdks = & $exe --list-sdks 2>$null                                             # A .NET runtime alone cannot build this API.
            if (!($sdks -match '^10\.0\.[1-9]\d{2} ')) { continue }
            $runtimes = & $exe --list-runtimes 2>$null
            if (($runtimes -match '^Microsoft\.AspNetCore\.App 10\.0\.\d+ ') -and
                ($runtimes -match '^Microsoft\.NETCore\.App 10\.0\.\d+ ')) { return $exe }
        } catch { continue }                                                               # Check remaining installations if one is broken.
    }
}

function Initialize-WellnessDotnet([switch]$CheckOnly) {
    try {
        $sdk = Get-WellnessDotnetPath
        if (!$sdk -and !$CheckOnly) {
            $url = 'https://builds.dotnet.microsoft.com/dotnet/Sdk/10.0.405/dotnet-sdk-10.0.405-win-x64.zip'
            $hash = '0f6f74b00a3a610520f722ae54ef00fdd5039df797eae23f42ed705a0d7d1567' +
                    '59ca4aedbf888f5039d60d75e9a547e330e03e3f73a567a06c519fb09237c282'
            Install-WellnessToolZip 'dotnet-10.0.405' $url $hash                           # Microsoft .NET 10 release metadata.
            $sdk = Get-WellnessDotnetPath
        }
        if (!$sdk) { throw 'Install the .NET 10 SDK for Windows x64, including ASP.NET Core.' }
        Write-Host "  .NET 10 SDK and ASP.NET Core found at $sdk"
        return $true
    } catch {
        Write-Host "  .NET 10 is unavailable. $($_.Exception.Message)"
        return $false
    }
}

function Get-WellnessAdbPath {
    $settings = Join-Path (Get-WellnessProjectFolder) 'android\local.properties'
    $sdk = $null
    if (Test-Path -LiteralPath $settings) {
        $line = Get-Content -LiteralPath $settings | Where-Object { $_ -match '^sdk\.dir=' } |
            Select-Object -First 1
        if ($line) { $sdk = $line.Substring(8).Trim().Replace('\:', ':').Replace('\\', '\') }
    }
    $folders = @($sdk, $env:ANDROID_HOME, $env:ANDROID_SDK_ROOT,
        "$env:LOCALAPPDATA\Android\Sdk", "$(Get-WellnessToolFolder)\android-37.0.3")
    $paths = @(
        Get-Command adb.exe -CommandType Application -ErrorAction SilentlyContinue |
            Select-Object -ExpandProperty Source
        foreach ($folder in $folders) {
            if ($folder -match '^[A-Za-z]:[\\/]') { "$folder\platform-tools\adb.exe" }
        }
    )
    foreach ($exe in ($paths | Select-Object -Unique)) {
        if (!(Test-Path -LiteralPath $exe -PathType Leaf -ErrorAction SilentlyContinue)) { continue }
        try {
            $version = & $exe version 2>$null                                              # Read the version without starting the ADB server.
            if (!$LASTEXITCODE -and ($version -match 'Android Debug Bridge version')) { return $exe }
        } catch { continue }
    }
}

function Initialize-WellnessAdb([switch]$CheckOnly) {
    try {
        $adb = Get-WellnessAdbPath
        if (!$adb -and !$CheckOnly) {
            $url = 'https://dl.google.com/android/repository/platform-tools_r37.0.3-win.zip'
            $hash = '89D108360A3BF2924D3BEA837239EDACCC22FD6FF5BEFD3787C4348A9FE4F09D'
            Install-WellnessToolZip 'android-37.0.3' $url $hash                            # Microsoft WinGet manifest for Google.PlatformTools.
            $adb = Get-WellnessAdbPath
        }
        if (!$adb) { throw 'USB requires Android SDK Platform-Tools for Windows.' }
        Write-Host "  Android Debug Bridge found at $adb"
        return $true
    } catch {
        Write-Host "  Android tools are unavailable. $($_.Exception.Message)"
        return $false
    }
}

function Get-WellnessOllamaPath {
    $paths = @(
        Get-Command ollama.exe -CommandType Application -ErrorAction SilentlyContinue |
            Select-Object -ExpandProperty Source
        "$env:LOCALAPPDATA\Programs\Ollama\ollama.exe"
        "$env:ProgramFiles\Ollama\ollama.exe"
        "$(Get-WellnessToolFolder)\ollama-0.40.23\ollama.exe"
    )
    foreach ($exe in $paths) {
        if (Test-Path -LiteralPath $exe -PathType Leaf) { return $exe }
    }
}

function Get-WellnessAiSettings {
    $config = @{
        OLLAMA_URL          = 'http://127.0.0.1:11434'
        OLLAMA_MODEL        = 'llama3.2:3b-instruct-q4_K_M'
        OLLAMA_VISION_MODEL = 'qwen3-vl:2b-instruct'
    }
    foreach ($key in @($config.Keys)) {
        $value = [Environment]::GetEnvironmentVariable($key)
        if ($value) { $config[$key] = $value }
    }
    $settings = Join-Path (Get-WellnessProjectFolder) '.env.local'
    if (Test-Path -LiteralPath $settings) {
        foreach ($line in (Get-Content -LiteralPath $settings)) {
            if ($line -match '^(OLLAMA_URL|OLLAMA_MODEL|OLLAMA_VISION_MODEL)=(.+)$') {
                $config[$Matches[1]] = $Matches[2].Trim()                                  # Follow the backend's project settings.
            }
        }
    }
    return $config
}

function Get-WellnessOllamaTags($Url) {
    try {
        $reply = Invoke-RestMethod "$Url/api/tags" -TimeoutSec 3 -MaximumRedirection 0 -UseBasicParsing -ErrorAction Stop
        if ($null -ne $reply.models) { return $reply }                                     # A new installation may have zero models.
    } catch { return $null }                                                               # The local server might still be starting.
}

function Initialize-WellnessOllama([switch]$CheckOnly, [switch]$StartOnly) {
    $previousHost = $env:OLLAMA_HOST
    try {
        $config = Get-WellnessAiSettings
        $url = $config.OLLAMA_URL.TrimEnd('/')
        if ($url -notmatch '^http://(localhost|127\.0\.0\.1|\[::1\]):\d{1,5}$' -or ([uri]$url).Port -le 0) {
            throw 'Custom OLLAMA_URL left unchanged. Check that server and its models manually.'
        }

        $exe = Get-WellnessOllamaPath
        $tags = Get-WellnessOllamaTags $url
        if (!$tags -and !$exe -and !$CheckOnly -and !$StartOnly) {
            $urlZip = 'https://github.com/ollama/ollama/releases/download/v0.40.23/ollama-windows-amd64.zip'
            $hash = 'c43626a8ce01eb4c7b87cc2feca472871ce4acf040c8a3ddccde176e02af8358'
            Install-WellnessToolZip 'ollama-0.40.23' $urlZip $hash                         # SHA256 from Ollama's GitHub release.
            $exe = Get-WellnessOllamaPath
        }
        if (!$tags -and !$exe) { throw 'Ollama is missing. Run setup with AI enabled.' }
        if (!$tags -and $CheckOnly) {
            throw "Installed at $exe but not running at $url. Start Ollama to check the models."
        }

        if (!$CheckOnly) { $env:OLLAMA_HOST = $url }                                       # Keep starts and pulls on this local endpoint.
        if (!$tags) {
            Write-Host "  Starting Ollama on $url..."
            $server = Start-Process -FilePath $exe -ArgumentList 'serve' -WindowStyle Hidden -PassThru -ErrorAction Stop
            for ($i = 0; $i -lt 20; $i++) {
                Start-Sleep -Milliseconds 500
                $tags = Get-WellnessOllamaTags $url
                if ($tags -or $server.HasExited) { break }
            }
            if (!$tags) { throw "Cannot start Ollama at $url. Check the port or start Ollama manually." }
        }

        $ready = $true
        $models = @($config.OLLAMA_MODEL, $config.OLLAMA_VISION_MODEL) | Select-Object -Unique
        foreach ($model in $models) {
            $tag = if ($model.Contains(':')) { $model } else { $model + ':latest' }
            $available = @($tags.models | ForEach-Object { $_.name })
            if ($tag -notin $available -and !$CheckOnly -and !$StartOnly) {
                if ($model -notmatch '^[a-z0-9][a-z0-9_./:-]*$') { throw 'Check model names in .env.local.' }
                Write-Host "  Downloading $model. The first run can take several minutes."
                if ($exe) {
                    & $exe pull $model | Out-Host                                          # Use Ollama's own progress and resumable download.
                    if ($LASTEXITCODE) { throw "Could not download $model. Check disk space and retry." }
                } else {
                    $body = @{ model = $model; stream = $false } | ConvertTo-Json
                    $options = @{ Method = 'Post'; ContentType = 'application/json'; Body = $body }
                    Invoke-RestMethod "$url/api/pull" @options -TimeoutSec 7200 -MaximumRedirection 0 -UseBasicParsing | Out-Null
                }
                $tags = Get-WellnessOllamaTags $url                                        # Confirm the model appears after pulling it.
                if (!$tags) { throw 'Ollama stopped responding. Restart it and retry.' }
                $available = @($tags.models | ForEach-Object { $_.name })
            }
            if ($tag -in $available) {
                Write-Host "  AI model ready: $tag"
            } else {
                $ready = $false
                Write-Host "  AI model missing: $tag. Run setup with AI enabled."
            }
        }
        return $ready
    } catch {
        Write-Host "  AI unavailable. $($_.Exception.Message)"
        return $false
    } finally {
        if (!$CheckOnly) { $env:OLLAMA_HOST = $previousHost }                              # Restore the caller's environment.
    }
}

function Read-WellnessPassword([string]$Prompt) {                                          # Author: ryan. Support Windows PowerShell 5.1 and 7.
    $secret = Read-Host -Prompt $Prompt -AsSecureString                                    # Hide typed characters in the terminal.
    return [Net.NetworkCredential]::new('', $secret).Password                              # The API reads its settings as strings.
}                                                                                          # End the fallback prompt.

function Test-WellnessBackend([string]$sdk, [string]$project) {                            # Check the API and its MySQL login.
    $dll = 'backend\bin\Debug\net10.0\WellnessApi.dll'
    $server = Start-Process $sdk -ArgumentList $dll -WorkingDirectory $project -WindowStyle Hidden -PassThru
    try {
        $ready = $false
        for ($i = 0; $i -lt 35; $i++) {
            Start-Sleep -Milliseconds 600
            if ($server.HasExited) { break }
            try {
                $health = Invoke-RestMethod "$env:ASPNETCORE_URLS/api/health" -UseBasicParsing -TimeoutSec 2
                $ready = $health.service -eq 'WellnessCA' -and !$server.HasExited
                if ($ready) { break }
            } catch { continue }
        }
        if (!$ready) {
            throw 'The API could not start. Check the MySQL account and database in .env.local and port 5211.'
        }
        Write-Host 'The API opened the database and passed its health check.'
    } finally {
        if (!$server.HasExited) {
            $server.Kill()
            $server.WaitForExit()
        }                                                                                  # Stop only the setup probe.
        $server.Dispose()
    }
}

function Set-WellnessDefaults {
    if (!$env:MYSQL_USERNAME) { $env:MYSQL_USERNAME = Read-Host 'MySQL username' }
    if (!$env:MYSQL_PASSWORD) { $env:MYSQL_PASSWORD = Read-WellnessPassword 'MySQL password' }
    if (!$env:DEMO_PASSWORD) {
        $env:DEMO_PASSWORD = Read-WellnessPassword 'Initial demo password (8+ characters)'
    }
    if (!$env:OLLAMA_MODEL) { $env:OLLAMA_MODEL = 'llama3.2:3b-instruct-q4_K_M' }
}
