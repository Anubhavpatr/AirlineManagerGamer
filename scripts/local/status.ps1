# Shows, per service, whether its port answers (UP/DOWN) and the last line of its log in
# logs/local. Also checks Postgres and Kafka. Windows PowerShell 5.1.
#
#   .\scripts\local\status.ps1

[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'

$root = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$logDir = Join-Path $root 'logs\local'

$targets = @(
    [pscustomobject]@{ Name = 'postgres (docker)'; Port = 5433; Log = $null },
    [pscustomobject]@{ Name = 'kafka (docker)';    Port = 9092; Log = $null },
    [pscustomobject]@{ Name = 'gateway-service';   Port = 8080; Log = 'gateway-service.log' },
    [pscustomobject]@{ Name = 'auth-service';      Port = 8081; Log = 'auth-service.log' },
    [pscustomobject]@{ Name = 'player-service';    Port = 8082; Log = 'player-service.log' },
    [pscustomobject]@{ Name = 'wallet-service';    Port = 8083; Log = 'wallet-service.log' },
    [pscustomobject]@{ Name = 'home-view-service'; Port = 8084; Log = 'home-view-service.log' },
    [pscustomobject]@{ Name = 'world-service';     Port = 8085; Log = 'world-service.log' },
    [pscustomobject]@{ Name = 'network-service';   Port = 8086; Log = 'network-service.log' },
    [pscustomobject]@{ Name = 'fleet-service';     Port = 8087; Log = 'fleet-service.log' },
    [pscustomobject]@{ Name = 'operations-service'; Port = 8088; Log = 'operations-service.log' },
    [pscustomobject]@{ Name = 'research-service';  Port = 8090; Log = 'research-service.log' },
    [pscustomobject]@{ Name = 'banking-service';   Port = 8091; Log = 'banking-service.log' },
    [pscustomobject]@{ Name = 'progression-service'; Port = 8089; Log = 'progression-service.log' },
    [pscustomobject]@{ Name = 'staff-service';     Port = 8092; Log = 'staff-service.log' },
    [pscustomobject]@{ Name = 'cargo-service';     Port = 8093; Log = 'cargo-service.log' }
)

function Test-TcpPort([int] $Port, [int] $TimeoutMs = 1000) {
    $client = New-Object System.Net.Sockets.TcpClient
    try {
        $async = $client.BeginConnect('127.0.0.1', $Port, $null, $null)
        if (-not $async.AsyncWaitHandle.WaitOne($TimeoutMs, $false)) {
            return $false
        }
        $client.EndConnect($async)
        return $true
    } catch {
        return $false
    } finally {
        $client.Close()
    }
}

function Get-LastLogLine([string] $FileName) {
    if (-not $FileName) {
        return ''
    }
    $path = Join-Path $logDir $FileName
    if (-not (Test-Path -LiteralPath $path)) {
        return '(no log)'
    }
    try {
        $last = Get-Content -LiteralPath $path -Tail 1 -ErrorAction Stop
    } catch {
        return '(log not readable)'
    }
    if ($null -eq $last) {
        return ''
    }
    $last = ([string] $last).Trim()
    if ($last.Length -gt 120) {
        $last = $last.Substring(0, 117) + '...'
    }
    return $last
}

$targets | ForEach-Object {
    [pscustomobject]@{
        Service  = $_.Name
        Port     = $_.Port
        State    = $(if (Test-TcpPort $_.Port) { 'UP' } else { 'DOWN' })
        LastLine = Get-LastLogLine $_.Log
    }
} | Format-Table -AutoSize -Wrap
