param(
    [string]$DeviceSerial = "",
    [switch]$StopTunnel
)

$ErrorActionPreference = "Stop"
$adbPath = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
$proxyPath = Join-Path $PSScriptRoot "tools\ollama_adb_proxy.py"
$tunnelPort = 11436
$statePath = Join-Path $env:TEMP "aura-ollama-adb-tunnel-$tunnelPort.json"
$logPath = Join-Path $env:TEMP "aura-ollama-adb-tunnel-$tunnelPort.log"
$errorLogPath = Join-Path $env:TEMP "aura-ollama-adb-tunnel-$tunnelPort-error.log"

if (!(Test-Path -LiteralPath $adbPath)) { throw "Android platform-tools were not found at $adbPath." }

function Get-CanonicalDeviceSerial([string]$Serial) {
    return $Serial -replace '\s+\(\d+\)(?=\._adb-tls-connect\._tcp$)', ''
}

function Get-ConnectedDeviceSerial {
    $connected = @(& $adbPath devices | Select-Object -Skip 1 |
        Where-Object { $_ -match "^(.+)\tdevice\s*$" } |
        ForEach-Object { ($_ -split "\t", 2)[0] })

    if ($DeviceSerial) {
        if ($DeviceSerial -notin $connected) { throw "The selected phone is not connected and authorized for ADB." }
        return $DeviceSerial
    }
    if ($connected.Count -eq 0) { throw "No phone is connected to ADB. Connect the phone with USB or wireless debugging, then try again." }

    $groups = @($connected | ForEach-Object {
        [pscustomobject]@{ Serial = $_; Canonical = (Get-CanonicalDeviceSerial $_) }
    } | Group-Object Canonical)
    if ($groups.Count -ne 1) { throw "More than one phone is connected. Pass -DeviceSerial with the phone's exact ADB serial." }

    $group = $groups[0].Group
    $canonical = $groups[0].Name
    return $(if ($group.Serial -contains $canonical) { $canonical } else { $group[0].Serial })
}

function Get-OllamaJson([string]$Uri, [int]$TimeoutSeconds = 4) {
    $curl = Get-Command curl.exe -ErrorAction SilentlyContinue
    if (!$curl) { throw "Windows curl.exe is required to check Ollama without using the configured web proxy." }
    # These probes intentionally test unavailable hosts and ports while
    # discovering the active Ollama route. Suppress curl's expected connection
    # error text and use its exit code below instead of letting PowerShell's
    # native-stderr handling turn a normal miss into a terminating error.
    $raw = & $curl.Source --noproxy "*" --silent --max-time $TimeoutSeconds $Uri 2>$null
    if ($LASTEXITCODE -ne 0 -or !$raw) { return $null }
    try { return ($raw -join "`n") | ConvertFrom-Json -ErrorAction Stop } catch { return $null }
}

function Get-OllamaTargetWithModels {
    $addresses = @(
        [System.Net.Dns]::GetHostAddresses([System.Net.Dns]::GetHostName()) |
        Where-Object {
            $_.AddressFamily -eq [System.Net.Sockets.AddressFamily]::InterNetwork -and
            ![System.Net.IPAddress]::IsLoopback($_) -and
            $_.IPAddressToString -notlike "169.254.*"
        } |
        ForEach-Object { $_.IPAddressToString } |
        Select-Object -Unique
    )
    $hosts = @($addresses + "127.0.0.1" | Select-Object -Unique)
    foreach ($port in @(11435, 11434)) {
        foreach ($hostAddress in $hosts) {
            $baseUrl = "http://${hostAddress}:$port"
            if (!(Get-OllamaJson "$baseUrl/api/version" 2)) { continue }
            $tags = Get-OllamaJson "$baseUrl/api/tags" 5
            $models = @($tags.models)
            if ($tags -and $models.Count -gt 0) {
                return [pscustomobject]@{ Host = $hostAddress; Port = $port; Models = $models }
            }
        }
    }
    return $null
}

$DeviceSerial = Get-ConnectedDeviceSerial

if ($StopTunnel) {
    if (Test-Path -LiteralPath $statePath) {
        $state = Get-Content -LiteralPath $statePath -Raw | ConvertFrom-Json
        $processId = [int]$state.pid
        $process = Get-Process -Id $processId -ErrorAction SilentlyContinue
        if ($process) {
            $commandLine = (Get-CimInstance Win32_Process -Filter "ProcessId = $processId" -ErrorAction SilentlyContinue).CommandLine
            $listenerPattern = "^\s*TCP\s+127\.0\.0\.1:$tunnelPort\s+0\.0\.0\.0:0\s+LISTENING\s+$processId\s*$"
            $ownsTunnelListener = @(
                & netstat.exe -ano -p tcp | Where-Object { $_ -match $listenerPattern }
            ).Count -gt 0
            $matchesRecordedStart = $true
            if ($state.startedAtUtc) {
                $recordedStart = [DateTime]::Parse($state.startedAtUtc).ToUniversalTime()
                $matchesRecordedStart = [Math]::Abs(($process.StartTime.ToUniversalTime() - $recordedStart).TotalSeconds) -lt 2
            }
            $isExpectedPython = $process.ProcessName -match '^pythonw?$'
            $isManagedBridge = $commandLine -like "*ollama_adb_proxy.py*" -or
                ($isExpectedPython -and $ownsTunnelListener -and $matchesRecordedStart)
            if (!$isManagedBridge) {
                throw "Aura could not verify that process $processId is its Ollama bridge. The process and ADB mapping were left unchanged."
            }

            Stop-Process -Id $processId -Force -ErrorAction Stop
            for ($attempt = 0; $attempt -lt 20; $attempt++) {
                if (!(Get-Process -Id $processId -ErrorAction SilentlyContinue)) { break }
                Start-Sleep -Milliseconds 100
            }
            if (Get-Process -Id $processId -ErrorAction SilentlyContinue) {
                throw "Aura's Ollama bridge process $processId did not stop. Its state file and ADB mapping were kept."
            }
        }
    }
    $reverseList = @(& $adbPath -s $DeviceSerial reverse --list)
    if ($reverseList | Where-Object { $_ -match "tcp:$tunnelPort\s+tcp:$tunnelPort\s*$" }) {
        & $adbPath -s $DeviceSerial reverse --remove "tcp:$tunnelPort"
        if ($LASTEXITCODE -ne 0) { throw "Could not remove the phone's ADB mapping." }
    }
    if (Test-Path -LiteralPath $statePath) { Remove-Item -LiteralPath $statePath -Force }
    Write-Output "Stopped Aura's phone-to-Ollama ADB tunnel. The Ollama server itself was left running."
    exit 0
}

$proxyTags = Get-OllamaJson "http://127.0.0.1:$tunnelPort/api/tags" 3
$proxyModels = @($proxyTags.models)
$proxyIsReady = $proxyTags -and $proxyModels.Count -gt 0
$proxyCreatedByThisRun = $false

if (!$proxyIsReady) {
    $listener = @(Get-NetTCPConnection -State Listen -LocalPort $tunnelPort -ErrorAction SilentlyContinue)
    if ($listener.Count -gt 0) {
        throw "Local port $tunnelPort is already occupied and is not serving the expected Ollama models. Nothing was stopped."
    }

    $target = Get-OllamaTargetWithModels
    if (!$target) {
        $checkScript = Join-Path $PSScriptRoot "start_phone_ollama.ps1"
        if (Test-Path -LiteralPath $checkScript) {
            Write-Output "No running Ollama server reported a model. Checking the saved Ollama model folder without starting the server."
            & $checkScript -CheckOnly
        }
        throw "Ollama is not serving any models right now. The phone tunnel was not started. Start Aura's Ollama helper on the PC, then run this script again."
    }

    if (!(Test-Path -LiteralPath $proxyPath)) { throw "Aura's local Ollama tunnel helper was not found at $proxyPath." }
    $python = Get-Command python.exe -ErrorAction SilentlyContinue
    if (!$python) { throw "Python is required to start Aura's local-only phone tunnel, but python.exe was not found." }

    $process = Start-Process -FilePath $python.Source `
        -ArgumentList @("-u", $proxyPath, "--listen-host", "127.0.0.1", "--listen-port", "$tunnelPort", "--target-host", $target.Host, "--target-port", "$($target.Port)") `
        -WorkingDirectory $PSScriptRoot -WindowStyle Hidden -PassThru `
        -RedirectStandardOutput $logPath -RedirectStandardError $errorLogPath
    $proxyCreatedByThisRun = $true

    for ($attempt = 0; $attempt -lt 40; $attempt++) {
        Start-Sleep -Milliseconds 250
        if ($process.HasExited) { break }
        $proxyTags = Get-OllamaJson "http://127.0.0.1:$tunnelPort/api/tags" 2
        $proxyModels = @($proxyTags.models)
        if ($proxyTags -and $proxyModels.Count -gt 0) { $proxyIsReady = $true; break }
    }
    if (!$proxyIsReady) {
        if (!$process.HasExited) { Stop-Process -Id $process.Id -ErrorAction SilentlyContinue }
        $details = if (Test-Path -LiteralPath $errorLogPath) { (Get-Content -LiteralPath $errorLogPath -Raw).Trim() } else { "" }
        throw "Aura could not start its loopback-only tunnel to Ollama at $($target.Host):$($target.Port). $details"
    }
    @{ pid = $process.Id; startedAtUtc = $process.StartTime.ToUniversalTime().ToString("o"); listenPort = $tunnelPort; targetHost = $target.Host; targetPort = $target.Port } |
        ConvertTo-Json | Set-Content -LiteralPath $statePath -Encoding UTF8
    Write-Output "Created a private PC loopback bridge to Ollama at $($target.Host):$($target.Port)."
} else {
    Write-Output "Reusing Aura's existing private PC loopback bridge on port $tunnelPort."
}

$reverseList = @(& $adbPath -s $DeviceSerial reverse --list)
$matchingMapping = $reverseList | Where-Object { $_ -match "tcp:$tunnelPort\s+tcp:$tunnelPort\s*$" }
$conflictingMapping = $reverseList | Where-Object { $_ -match "tcp:$tunnelPort" -and $_ -notmatch "tcp:$tunnelPort\s+tcp:$tunnelPort\s*$" }
if ($conflictingMapping) { throw "The phone already has a different ADB mapping on port $tunnelPort. Nothing was changed." }
if (!$matchingMapping) {
    & $adbPath -s $DeviceSerial reverse "tcp:$tunnelPort" "tcp:$tunnelPort"
    if ($LASTEXITCODE -ne 0) {
        if ($proxyCreatedByThisRun -and (Test-Path -LiteralPath $statePath)) {
            Remove-Item -LiteralPath $statePath -Force
        }
        throw "Could not map the phone to Aura's Ollama bridge. Check that wireless debugging is still connected."
    }
}

$verifiedReverseList = @(& $adbPath -s $DeviceSerial reverse --list)
if (!($verifiedReverseList | Where-Object { $_ -match "tcp:$tunnelPort\s+tcp:$tunnelPort\s*$" })) {
    throw "ADB did not confirm the Ollama tunnel mapping. Reconnect wireless debugging and try again."
}

Write-Output "Ollama is reachable through the phone tunnel. Models available:"
$proxyModels | ForEach-Object { Write-Output "  $($_.name)" }
Write-Output "In Aura on the phone, switch on Use ADB tunnel, then tap Connect & test and refresh the model list."
Write-Output "The app uses http://127.0.0.1:$tunnelPort through ADB. Run this script again after ADB disconnects or a reboot."
Write-Output "To close only Aura's tunnel later, run: .\connect_phone_ollama.ps1 -StopTunnel"
