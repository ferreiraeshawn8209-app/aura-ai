param(
    [switch]$CheckOnly,
    [switch]$ListModelsOnly,
    [ValidateRange(1024, 65535)]
    [int]$Port = 11434
)

$ErrorActionPreference = "Stop"

function Test-PrivateIPv4([string]$Address) {
    return $Address -match '^(10\.|192\.168\.|172\.(1[6-9]|2\d|3[01])\.)'
}

function Get-ConfiguredModelStore {
    # Prefer the persistent user setting so a helper launched from an older
    # shell does not inherit a stale OLLAMA_MODELS override.
    $configuredPath = [Environment]::GetEnvironmentVariable("OLLAMA_MODELS", "User")
    if ([string]::IsNullOrWhiteSpace($configuredPath)) {
        $configuredPath = $env:OLLAMA_MODELS
    }
    if ([string]::IsNullOrWhiteSpace($configuredPath)) {
        $configuredPath = Join-Path $env:USERPROFILE ".ollama\models"
    }

    return [System.IO.Path]::GetFullPath($configuredPath)
}

function Get-LocalModelManifestPaths([string]$ModelStorePath) {
    $manifestPath = Join-Path $ModelStorePath "manifests"
    if (!(Test-Path -LiteralPath $manifestPath -PathType Container)) { return @() }
    $manifestRoot = [System.IO.Path]::GetFullPath($manifestPath).TrimEnd(
        [System.IO.Path]::DirectorySeparatorChar,
        [System.IO.Path]::AltDirectorySeparatorChar
    )
    return @(
        Get-ChildItem -LiteralPath $manifestPath -File -Recurse -ErrorAction SilentlyContinue |
            ForEach-Object {
                $_.FullName.Substring($manifestRoot.Length).TrimStart(
                    [System.IO.Path]::DirectorySeparatorChar,
                    [System.IO.Path]::AltDirectorySeparatorChar
                )
            }
    )
}

function Get-PhoneIPv4 {
    # ipconfig is faster than querying every Windows route/interface and is
    # sufficient when the PC is already on Wi-Fi with a private address.
    $adapter = ""
    $foundAddresses = @()
    foreach ($line in (& ipconfig.exe)) {
        if ($line -match "^\s*(?:Wireless LAN|Ethernet) adapter (.+):\s*$") {
            $adapter = $Matches[1]
        } elseif ($line -match "IPv4 Address[^:]*:\s*([0-9]{1,3}(?:\.[0-9]{1,3}){3})") {
            $ip = $Matches[1]
            if (Test-PrivateIPv4 $ip) {
                $foundAddresses += [pscustomobject]@{ IPAddress = $ip; InterfaceAlias = $adapter }
            }
        }
    }
    $wifiAddress = $foundAddresses | Where-Object { $_.InterfaceAlias -match "Wi-?Fi|Wireless" } | Select-Object -First 1
    if ($wifiAddress) { return $wifiAddress.IPAddress }
    if ($foundAddresses.Count -gt 0) { return $foundAddresses[0].IPAddress }

    $addresses = @(
        Get-NetIPAddress -AddressFamily IPv4 -ErrorAction SilentlyContinue |
            Where-Object { $_.AddressState -eq "Preferred" -and (Test-PrivateIPv4 $_.IPAddress) }
    )
    $wifiAddress = $addresses | Where-Object { $_.InterfaceAlias -match "Wi-?Fi|Wireless" } | Select-Object -First 1
    if ($wifiAddress) { return $wifiAddress.IPAddress }

    $routes = @(
        Get-NetRoute -DestinationPrefix "0.0.0.0/0" -ErrorAction SilentlyContinue |
            Sort-Object RouteMetric
    )
    foreach ($route in $routes) {
        $address = $addresses |
            Where-Object { $_.InterfaceIndex -eq $route.InterfaceIndex } |
            Select-Object -First 1
        if ($address) { return $address.IPAddress }
    }

    if ($addresses.Count -gt 0) {
        return $addresses[0].IPAddress
    }

    throw "Could not find a private IPv4 address for this PC. Connect it to the same Wi-Fi as the phone and try again."
}

function Get-OllamaJson([string]$Uri, [int]$TimeoutSeconds = 3) {
    $response = $null
    $reader = $null
    try {
        $request = [System.Net.HttpWebRequest]::Create($Uri)
        $request.Method = "GET"
        $request.Proxy = $null
        $request.Timeout = $TimeoutSeconds * 1000
        $request.ReadWriteTimeout = $TimeoutSeconds * 1000
        $response = $request.GetResponse()
        $reader = New-Object System.IO.StreamReader($response.GetResponseStream())
        return $reader.ReadToEnd() | ConvertFrom-Json
    } catch {
        return $null
    } finally {
        if ($reader) { $reader.Dispose() }
        if ($response) { $response.Dispose() }
    }
}

$modelsPath = Get-ConfiguredModelStore
$localModelManifests = @(Get-LocalModelManifestPaths $modelsPath)
$localModelManifestCount = $localModelManifests.Count
if ($ListModelsOnly) {
    $modelNames = @(
        foreach ($manifest in $localModelManifests) {
            $segments = @($manifest -split '[\\/]')
            if ($segments.Count -lt 3) { continue }
            $repositorySegments = @($segments[1..($segments.Count - 2)])
            if ($repositorySegments.Count -gt 0 -and $repositorySegments[0] -eq "library") {
                $repositorySegments = @($repositorySegments | Select-Object -Skip 1)
            }
            $repository = $repositorySegments -join "/"
            if ($repository) { "$repository`:$($segments[-1])" }
        }
    ) | Sort-Object -Unique
    Write-Output (@{ models = @($modelNames) } | ConvertTo-Json -Compress)
    exit 0
}
$phoneIp = Get-PhoneIPv4
$phoneUrl = "http://${phoneIp}:$Port"
Write-Output "Use Ollama phone access only on a trusted private network; the Ollama API does not require sign-in."
Write-Output "PC Wi-Fi address: $phoneIp"
Write-Output "Configured Ollama model store: $modelsPath ($localModelManifestCount model manifests)."
if ($localModelManifestCount -gt 0) {
    Write-Output "Model manifests on disk:"
    $localModelManifests | ForEach-Object { Write-Output "  $_" }
}
$lanVersion = Get-OllamaJson "$phoneUrl/api/version" 2
if ($lanVersion) {
    Write-Output "Ollama $($lanVersion.version) is already reachable from the phone network at $phoneUrl."
    $tags = Get-OllamaJson "$phoneUrl/api/tags" 5
    if ($tags -and @($tags.models).Count -gt 0) {
        Write-Output "Installed models:"
        $tags.models | ForEach-Object { Write-Output "  $($_.name)" }
    } elseif ($tags) {
        if ($localModelManifestCount -gt 0) {
            $storeMismatchMessage = "The saved model store contains $localModelManifestCount model manifests at $modelsPath, but this running Ollama server exposes none. It was likely started with a different OLLAMA_MODELS path."
            if ($CheckOnly) {
                Write-Output "$storeMismatchMessage Check-only mode did not change anything."
                Write-Output "When you want to use these models, close Ollama from its tray menu and run this script again; it will start Ollama using the saved model store."
                Write-Output "To leave the current Ollama open instead, run this script with an unused port such as -Port 11435, then enter the printed PC address in Aura."
                exit 0
            }
            throw "$storeMismatchMessage Close Ollama from its tray menu, then run this script again. It will start Ollama bound only to this PC's Wi-Fi address and use the saved model store. To leave it open, choose an unused port such as -Port 11435 and enter the printed PC address in Aura."
        } else {
            Write-Output "Ollama is reachable, but it reports no installed models."
        }
    } else {
        Write-Output "Ollama is reachable, but its model list could not be read."
    }
    Write-Output "In Aura Settings, enter $phoneUrl, tap Connect & test, then refresh the model list."
    exit 0
}

$localVersion = Get-OllamaJson "http://127.0.0.1:$Port/api/version" 2
if ($localVersion) {
    $message = "Ollama $($localVersion.version) is running on the PC but is not reachable at $phoneUrl."
    if ($CheckOnly) {
        Write-Output "$message The check-only mode did not change anything."
        exit 0
    }
    throw "$message Nothing was stopped. Stop the server already using port $Port, then try again."
}

$listeners = @(
    Get-NetTCPConnection -State Listen -LocalPort $Port -ErrorAction SilentlyContinue
)
if ($listeners.Count -gt 0) {
    $message = "Port $Port is occupied, but Ollama did not answer its API. Nothing was stopped."
    if ($CheckOnly) {
        Write-Output "$message Close the program using this port before starting Aura's helper."
        exit 0
    }
    throw "$message Close the program using this port before trying again."
}

if ($CheckOnly) {
    Write-Output "Ollama is not accepting connections on port $Port. Check-only mode did not start it."
    exit 0
}

$ollamaCommand = Get-Command ollama.exe -ErrorAction SilentlyContinue
$ollamaPath = if ($ollamaCommand) { $ollamaCommand.Source } else { Join-Path $env:LOCALAPPDATA "Programs\Ollama\ollama.exe" }
if (!(Test-Path -LiteralPath $ollamaPath)) {
    $ollamaPath = Join-Path $env:ProgramFiles "Ollama\ollama.exe"
}
if (!(Test-Path -LiteralPath $ollamaPath)) {
    throw "Could not find ollama.exe. Install or open Ollama on the PC, then try again."
}

$previousHost = $env:OLLAMA_HOST
$previousModels = $env:OLLAMA_MODELS
Write-Output "Starting Ollama for this session at $phoneUrl."
Write-Output "Using model store: $modelsPath"
Write-Output "Keep this window open while using the local model. Press Ctrl+C to stop the on-demand server when finished."
try {
    # Bind only to the PC's active private address; do not set a permanent user or system variable.
    $env:OLLAMA_HOST = "${phoneIp}:$Port"
    $env:OLLAMA_MODELS = $modelsPath
    & $ollamaPath serve
    if ($LASTEXITCODE -ne 0) {
        throw "Ollama exited with code $LASTEXITCODE. If it reports that port $Port is already in use, choose another free port and run this script again."
    }
} finally {
    if ($null -eq $previousHost) {
        Remove-Item Env:OLLAMA_HOST -ErrorAction SilentlyContinue
    } else {
        $env:OLLAMA_HOST = $previousHost
    }
    if ($null -eq $previousModels) {
        Remove-Item Env:OLLAMA_MODELS -ErrorAction SilentlyContinue
    } else {
        $env:OLLAMA_MODELS = $previousModels
    }
}
