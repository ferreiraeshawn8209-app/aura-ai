$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$pidFile = Join-Path $root '.rvc-server-process.json'

if (!(Test-Path -LiteralPath $pidFile)) {
    Write-Host 'No RVC process started by Aura was found.'
    exit 0
}

$recordJson = Get-Content -LiteralPath $pidFile -Raw
$record = $recordJson | ConvertFrom-Json
function Get-RecordedUtc([string]$name) {
    $property = [regex]::Escape($name)
    $match = [regex]::Match($recordJson, '"' + $property + '"\s*:\s*"([^"]+)"')
    if (!$match.Success) { throw "The saved RVC process record has no $name timestamp." }
    return [DateTimeOffset]::Parse($match.Groups[1].Value, [Globalization.CultureInfo]::InvariantCulture).UtcDateTime
}
$entries = @(
    [pscustomobject]@{ Id = [int]$record.pid; Path = [string]$record.python; StartedUtc = (Get-RecordedUtc 'startedUtc') }
)
$hasLauncher = $null -ne $record.PSObject.Properties['launcherPid']
if ($hasLauncher) {
    $entries += [pscustomobject]@{
        Id = [int]$record.launcherPid
        Path = [string]$record.launcherPython
        StartedUtc = (Get-RecordedUtc 'launcherStartedUtc')
    }
}

$targets = [System.Collections.Generic.List[System.Diagnostics.Process]]::new()
foreach ($entry in $entries) {
    $process = Get-Process -Id $entry.Id -ErrorAction SilentlyContinue
    if (!$process) { continue }
    $expectedPython = [System.IO.Path]::GetFullPath($entry.Path)
    $actualPython = [System.IO.Path]::GetFullPath($process.Path)
    $expectedStart = $entry.StartedUtc
    if (![string]::Equals($actualPython, $expectedPython, [StringComparison]::OrdinalIgnoreCase) -or [Math]::Abs(($process.StartTime.ToUniversalTime() - $expectedStart).TotalSeconds) -gt 5) {
        throw 'A saved RVC process ID no longer matches its executable and start time. Aura did not stop any process.'
    }
    if ($targets.Id -notcontains $process.Id) { $targets.Add($process) }
}

$listenerPid = $null
if (!$hasLauncher) {
    $listenerLine = netstat -ano -p tcp | Where-Object { $_ -match '^\s*TCP\s+127\.0\.0\.1:7865\s+\S+\s+LISTENING\s+(\d+)\s*$' } | Select-Object -First 1
    if ($listenerLine -match '\s+(\d+)\s*$') {
        $listenerPid = [int]$Matches[1]
        if ($targets.Id -notcontains $listenerPid) {
            $listener = Get-Process -Id $listenerPid -ErrorAction Stop
            $allowedListenerPaths = @(
                [System.IO.Path]::GetFullPath((Join-Path $root '.venv310\Scripts\python.exe')),
                [System.IO.Path]::GetFullPath((Join-Path $env:LOCALAPPDATA 'AuraRVC\Python310\python.exe'))
            )
            $expectedStart = Get-RecordedUtc 'startedUtc'
            if ($listener.Path -notin $allowedListenerPaths -or [Math]::Abs(($listener.StartTime.ToUniversalTime() - $expectedStart).TotalSeconds) -gt 60) {
                throw "The port 7865 listener could not be tied safely to Aura's recorded start. Aura did not stop it."
            }
            $targets.Add($listener)
        }
    }
}

if ($targets.Count -eq 0) {
    Remove-Item -LiteralPath $pidFile -Force
    Write-Host 'RVC is already stopped.'
    exit 0
}

# Stop the port listener before its launcher so the local API closes first.
$orderedTargets = if ($null -ne $listenerPid) {
    $targets | Sort-Object { if ($_.Id -eq $listenerPid) { 0 } else { 1 } }
} else {
    $targets
}
foreach ($target in $orderedTargets) {
    Stop-Process -Id $target.Id
}
foreach ($target in $orderedTargets) {
    Wait-Process -Id $target.Id -Timeout 10 -ErrorAction SilentlyContinue
}
Remove-Item -LiteralPath $pidFile -Force
Write-Host 'RVC has stopped.'
