[CmdletBinding()]
param(
    [string]$Model = "qwen3.5:9b",
    [ValidateRange(1024, 65535)]
    [int]$Port = 11436
)

$ErrorActionPreference = "Stop"

function New-LocalRequest([string]$Uri, [string]$Method = "GET") {
    $request = [System.Net.HttpWebRequest]::Create($Uri)
    $request.Method = $Method
    $request.Proxy = $null
    $request.Timeout = 300000
    $request.ReadWriteTimeout = 300000
    return $request
}

$modelStore = [Environment]::GetEnvironmentVariable("OLLAMA_MODELS", "User")
if ([string]::IsNullOrWhiteSpace($modelStore)) { $modelStore = $env:OLLAMA_MODELS }
if ([string]::IsNullOrWhiteSpace($modelStore)) { $modelStore = Join-Path $env:USERPROFILE ".ollama\models" }
$modelStore = [System.IO.Path]::GetFullPath($modelStore)

$listeners = @(Get-NetTCPConnection -State Listen -LocalPort $Port -ErrorAction SilentlyContinue)
if ($listeners.Count -gt 0) {
    throw "Port $Port is already in use. No existing listener was stopped."
}

$ollama = Get-Command ollama.exe -ErrorAction Stop
$savedEnvironment = @{}
$environmentKeys = @(
    "OLLAMA_HOST", "OLLAMA_MODELS", "HTTP_PROXY", "HTTPS_PROXY", "ALL_PROXY",
    "http_proxy", "https_proxy", "all_proxy", "NO_PROXY", "no_proxy"
)
foreach ($key in $environmentKeys) {
    $savedEnvironment[$key] = [Environment]::GetEnvironmentVariable($key, "Process")
}

$server = $null
$pullResponse = $null
$pullReader = $null
try {
    $env:OLLAMA_HOST = "127.0.0.1:$Port"
    $env:OLLAMA_MODELS = $modelStore
    foreach ($key in @(
        "HTTP_PROXY", "HTTPS_PROXY", "ALL_PROXY", "http_proxy", "https_proxy",
        "all_proxy", "NO_PROXY", "no_proxy"
    )) {
        Remove-Item "Env:$key" -ErrorAction SilentlyContinue
    }

    $server = Start-Process -FilePath $ollama.Source -ArgumentList "serve" -PassThru -WindowStyle Hidden
} finally {
    foreach ($key in $environmentKeys) {
        if ($null -eq $savedEnvironment[$key]) {
            Remove-Item "Env:$key" -ErrorAction SilentlyContinue
        } else {
            Set-Item "Env:$key" $savedEnvironment[$key]
        }
    }
}

try {
    $baseUrl = "http://127.0.0.1:$Port"
    $ready = $false
    for ($attempt = 0; $attempt -lt 30; $attempt++) {
        try {
            $versionResponse = (New-LocalRequest "$baseUrl/api/version").GetResponse()
            $versionReader = [System.IO.StreamReader]::new($versionResponse.GetResponseStream())
            $version = $versionReader.ReadToEnd() | ConvertFrom-Json
            $versionReader.Dispose()
            $versionResponse.Dispose()
            $ready = $true
            break
        } catch {
            if ($server.HasExited) { throw "Temporary Ollama exited before becoming ready." }
            Start-Sleep -Seconds 1
        }
    }
    if (-not $ready) { throw "Temporary Ollama did not become ready on port $Port." }

    Write-Output "Ollama $($version.version) ready on loopback; pulling $Model into $modelStore."
    $request = New-LocalRequest "$baseUrl/api/pull" "POST"
    $request.ContentType = "application/json"
    $body = [System.Text.Encoding]::UTF8.GetBytes((@{ name = $Model; stream = $true } | ConvertTo-Json -Compress))
    $request.ContentLength = $body.Length
    $requestStream = $request.GetRequestStream()
    $requestStream.Write($body, 0, $body.Length)
    $requestStream.Dispose()

    $pullResponse = $request.GetResponse()
    $pullReader = [System.IO.StreamReader]::new($pullResponse.GetResponseStream())
    $lastStatus = ""
    $lastPercentage = -1
    $succeeded = $false
    while (($line = $pullReader.ReadLine()) -ne $null) {
        if ([string]::IsNullOrWhiteSpace($line)) { continue }
        $item = $line | ConvertFrom-Json
        if ($item.error) { throw "Ollama pull failed: $($item.error)" }

        $status = [string]$item.status
        $total = [long]$item.total
        $completed = [long]$item.completed
        $percentage = if ($total -gt 0) { [int][math]::Floor(100 * $completed / $total) } else { -1 }
        if (
            $status -ne $lastStatus -or
            ($percentage -ge 0 -and ($percentage -ge $lastPercentage + 5 -or $percentage -eq 100))
        ) {
            if ($percentage -ge 0) {
                Write-Output "$status $percentage% ($([math]::Round($completed / 1GB, 2))/$([math]::Round($total / 1GB, 2)) GB)"
            } else {
                Write-Output $status
            }
            $lastStatus = $status
            if ($percentage -ge 0) { $lastPercentage = $percentage }
        }

        if ($status -eq "success") {
            $succeeded = $true
            break
        }
    }
    if (-not $succeeded) { throw "Ollama ended the pull stream before confirming success." }

    $tagsResponse = (New-LocalRequest "$baseUrl/api/tags").GetResponse()
    $tagsReader = [System.IO.StreamReader]::new($tagsResponse.GetResponseStream())
    $tags = $tagsReader.ReadToEnd() | ConvertFrom-Json
    $tagsReader.Dispose()
    $tagsResponse.Dispose()
    $installed = @($tags.models | Where-Object { $_.name -eq $Model -or $_.name -like "$Model*" })
    if ($installed.Count -eq 0) { throw "Pull said success, but $Model is missing from Ollama's model list." }
    Write-Output "VERIFIED: $($installed[0].name) is listed in Ollama."
} finally {
    if ($pullReader) { $pullReader.Dispose() }
    if ($pullResponse) { $pullResponse.Dispose() }
    if ($server) { Stop-Process -Id $server.Id -Force -ErrorAction SilentlyContinue }
    Write-Output "Temporary loopback Ollama stopped; other Ollama processes were not changed."
}
