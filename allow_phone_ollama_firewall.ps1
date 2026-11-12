# Adds a narrow Windows Firewall rule so Aura on a phone can reach this PC's
# Ollama helper on trusted Private Wi-Fi. It does not change network profiles.
param(
    [switch]$NoPause
)

$ErrorActionPreference = 'Stop'
$port = 11435
$ruleName = 'Aura T1000 Ollama (Private LAN 11435)'

function Test-PrivateIPv4([string]$Address) {
    return $Address -match '^(10\.|192\.168\.|172\.(1[6-9]|2\d|3[01])\.)'
}

try {
    $identity = [Security.Principal.WindowsIdentity]::GetCurrent()
    $principal = [Security.Principal.WindowsPrincipal]::new($identity)
    if (-not $principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
        $argumentList = '-NoProfile -ExecutionPolicy Bypass'
        if (-not $NoPause) { $argumentList += ' -NoExit' }
        $argumentList += ' -File "' + $PSCommandPath + '"'
        if ($NoPause) { $argumentList += ' -NoPause' }
        Start-Process -FilePath (Join-Path $PSHOME 'powershell.exe') `
            -ArgumentList $argumentList -Verb RunAs -WindowStyle Normal | Out-Null
        Write-Output 'Approve the Windows administrator prompt to continue.'
        exit 0
    }

    $privateInterfaces = @(
        Get-NetConnectionProfile -ErrorAction Stop |
            Where-Object { $_.NetworkCategory -eq 'Private' } |
            ForEach-Object InterfaceIndex
    )
    if ($privateInterfaces.Count -eq 0) {
        throw 'No active Private network was found. Set the trusted home Wi-Fi network to Private in Windows Settings, then run this script again.'
    }

    $privateAddresses = @(
        Get-NetIPAddress -AddressFamily IPv4 -ErrorAction Stop |
            Where-Object {
                $_.InterfaceIndex -in $privateInterfaces -and
                $_.AddressState -eq 'Preferred' -and
                (Test-PrivateIPv4 $_.IPAddress)
            }
    )
    $listeners = @(
        Get-NetTCPConnection -State Listen -LocalPort $port -ErrorAction SilentlyContinue
    )
    if ($listeners.Count -eq 0) {
        throw "Nothing is listening on TCP $port. Start Aura's Ollama helper on the PC, then run this script again."
    }

    $listenerAddresses = @($listeners | ForEach-Object LocalAddress)
    $address = $privateAddresses |
        Where-Object { $_.IPAddress -in $listenerAddresses -or '0.0.0.0' -in $listenerAddresses } |
        Select-Object -First 1
    if (-not $address) {
        throw "The Ollama helper is not bound to an IPv4 address on an active Private network. No firewall rule was added."
    }

    Remove-NetFirewallRule -DisplayName $ruleName -ErrorAction SilentlyContinue
    New-NetFirewallRule -DisplayName $ruleName -Direction Inbound -Action Allow `
        -Protocol TCP -LocalPort $port -LocalAddress $address.IPAddress `
        -RemoteAddress LocalSubnet -Profile Private -ErrorAction Stop | Out-Null

    Write-Output "Aura phone access is allowed on Private Wi-Fi only: TCP $port, PC address $($address.IPAddress), remote scope LocalSubnet."
    Write-Output "Enter http://$($address.IPAddress):$port in Aura on the phone while both devices are on the same Wi-Fi."
} catch {
    Write-Output "Firewall setup stopped: $($_.Exception.Message)"
    exit 1
}

if (-not $NoPause) { Read-Host 'Press Enter to close this window' }
