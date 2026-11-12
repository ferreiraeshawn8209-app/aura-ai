$ErrorActionPreference = 'Stop'

$root = $PSScriptRoot
$python = Join-Path $root '.venv310\Scripts\python.exe'
$pidFile = Join-Path $root '.rvc-server-process.json'
$stdoutLog = Join-Path $root 'rvc-server.log'
$stderrLog = Join-Path $root 'rvc-server-error.log'
$url = 'http://127.0.0.1:7865/models'

if (!(Test-Path -LiteralPath $python)) {
    throw 'RVC is not installed yet. Complete the setup in README.md first.'
}

$listener = [System.Net.Sockets.TcpClient]::new()
try {
    $listener.Connect('127.0.0.1', 7865)
    try {
        $status = Invoke-RestMethod -Uri $url -TimeoutSec 3
        if ($null -ne $status.models) {
            Write-Host "RVC is already running at http://127.0.0.1:7865 ($($status.models.Count) voice models)."
            exit 0
        }
    } catch {
        throw 'Port 7865 is already in use by another program. Close that program, then start RVC again.'
    }
} catch [System.Net.Sockets.SocketException] {
    # No local listener on the RVC port; start the server below.
} finally {
    $listener.Dispose()
}

$env:OMP_NUM_THREADS = '2'
$env:MKL_NUM_THREADS = '2'
$env:OPENBLAS_NUM_THREADS = '2'
$process = Start-Process -FilePath $python -ArgumentList @('server.py') -WorkingDirectory $root -WindowStyle Hidden -RedirectStandardOutput $stdoutLog -RedirectStandardError $stderrLog -PassThru
$record = [ordered]@{
    pid = $process.Id
    python = [System.IO.Path]::GetFullPath($python)
    startedUtc = $process.StartTime.ToUniversalTime().ToString('o')
}
$record | ConvertTo-Json | Set-Content -LiteralPath $pidFile -Encoding UTF8

for ($attempt = 0; $attempt -lt 40; $attempt++) {
    Start-Sleep -Milliseconds 500
    if ($process.HasExited) { break }
    try {
        $status = Invoke-RestMethod -Uri $url -TimeoutSec 2
        if ($null -ne $status.models) {
            if ($status.models.Count -eq 0) {
                Write-Host 'RVC is running locally. Add a trusted .pth voice model to the models folder before converting.'
            } else {
                Write-Host "RVC is running locally with $($status.models.Count) voice model(s)."
            }
            $listenerLine = netstat -ano -p tcp | Where-Object { $_ -match '^\s*TCP\s+127\.0\.0\.1:7865\s+\S+\s+LISTENING\s+\d+\s*$' } | Select-Object -First 1
            if ($listenerLine -match '\s+(\d+)\s*$') {
                $listenerProcess = Get-Process -Id ([int]$Matches[1]) -ErrorAction Stop
                $record = [ordered]@{
                    pid = $listenerProcess.Id
                    python = [System.IO.Path]::GetFullPath($listenerProcess.Path)
                    startedUtc = $listenerProcess.StartTime.ToUniversalTime().ToString('o')
                    launcherPid = $process.Id
                    launcherPython = [System.IO.Path]::GetFullPath($python)
                    launcherStartedUtc = $process.StartTime.ToUniversalTime().ToString('o')
                }
                $record | ConvertTo-Json | Set-Content -LiteralPath $pidFile -Encoding UTF8
            }
            Write-Host 'Open Aura > Music & DJ > Singing Studio, then select Test connection.'
            exit 0
        }
    } catch { }
}

if (!$process.HasExited) { Stop-Process -Id $process.Id -Force -ErrorAction SilentlyContinue }
Remove-Item -LiteralPath $pidFile -Force -ErrorAction SilentlyContinue
$details = if (Test-Path -LiteralPath $stderrLog) { (Get-Content -LiteralPath $stderrLog -Tail 12) -join [Environment]::NewLine } else { '' }
throw "RVC did not start. Check rvc-server-error.log. $details"
