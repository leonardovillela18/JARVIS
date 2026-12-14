#Requires -RunAsAdministrator
[CmdletBinding(DefaultParameterSetName='Enable')]
param(
    [Parameter(Mandatory,ParameterSetName='Enable')][string[]]$Phones,
    [Parameter(Mandatory,ParameterSetName='Disable')][switch]$Disable
)
$ErrorActionPreference = 'Stop'
$path = 'HKLM:\SOFTWARE\JarvisDesktop'
$rule = 'JarvisDesktop-Tailscale-v1'
function Test-JarvisTailAddress([string]$Value) {
    $ip = $null
    if (![ipaddress]::TryParse($Value,[ref]$ip) -or $ip.ToString() -ne $Value) { return $false }
    $bytes = $ip.GetAddressBytes()
    return ($bytes.Length -eq 4 -and $bytes[0] -eq 100 -and $bytes[1] -ge 64 -and $bytes[1] -le 127)
}
if (!$Disable) {
    $program = Join-Path $env:ProgramFiles 'JARVIS Desktop\Jarvis.Desktop.Service.exe'
    if (!(Test-Path -LiteralPath $program)) { throw 'Instale JARVIS Desktop primeiro.' }
    $tailscale = Join-Path $env:ProgramFiles 'Tailscale\tailscale.exe'
    $status = & $tailscale status --json | ConvertFrom-Json
    if ($status.BackendState -ne 'Running' -or !$status.Self.Online) { throw 'Conecte o Tailscale.' }
    $local = (Get-NetIPAddress -AddressFamily IPv4 -InterfaceAlias Tailscale |
        Where-Object { Test-JarvisTailAddress $_.IPAddress }).IPAddress
    if (!$local -or $local -is [array] -or $local -notin $status.Self.TailscaleIPs) { throw 'Interface privada inválida.' }
    $known = $status.Peer.PSObject.Properties.Value | ForEach-Object { $_.TailscaleIPs }
    if ($Phones.Count -lt 1 -or $Phones.Count -gt 16) { throw 'Informe de 1 a 16 celulares.' }
    foreach ($phone in $Phones) {
        if (!(Test-JarvisTailAddress $phone) -or $phone -notin $known) { throw "Endereço fora da tailnet: $phone" }
    }
}
if (Test-Path $path) { Remove-ItemProperty -Path $path -Name Local -ErrorAction SilentlyContinue }
Get-NetFirewallRule -Name $rule -ErrorAction SilentlyContinue | Remove-NetFirewallRule
if ($Disable) { return }
New-NetFirewallRule -Name $rule -DisplayName 'JARVIS Desktop - Tailscale' -Action Allow -Direction Inbound `
    -Protocol TCP -LocalPort 48321 -LocalAddress $local -RemoteAddress $Phones -InterfaceAlias Tailscale `
    -Program $program -Service JarvisDesktop -EdgeTraversalPolicy Block -Profile Any | Out-Null
if (!(Test-Path $path)) { New-Item $path | Out-Null }
New-ItemProperty $path -Name Peers -PropertyType MultiString -Value $Phones -Force | Out-Null
New-ItemProperty $path -Name Local -PropertyType String -Value $local -Force | Out-Null
Write-Output "Rede privada configurada em $local."
