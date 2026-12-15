# Starts the Spring services on the host with Gradle bootRun, against Postgres and Kafka from
# docker-compose-small.yml. Windows PowerShell 5.1.
#
#   docker compose -f docker-compose-small.yml up -d
#   .\scripts\local\start-all.ps1                       # every service
#   .\scripts\local\start-all.ps1 -Only world,network   # a subset (short or full names)
#   .\scripts\local\start-all.ps1 -NoGateway
#   .\scripts\local\stop-all.ps1                        # stops what this script started
#
# Steps:
#   1. Load .env (load-env.ps1) and check Postgres (localhost:5433) and Kafka (localhost:9092).
#   2. Build once (bootJar of the selected services, one Gradle run, log logs/local/build.log), so
#      the parallel bootRun processes do not compile the shared libs at the same time.
#      -SkipBuild skips this step.
#   3. Start world-service first and wait for /actuator/health, then the other services, the
#      gateway last. Each one is its own hidden process:
#        cmd.exe /c gradlew.bat --no-daemon --console=plain :services:<name>:bootRun > logs\local\<name>.log 2>&1
#   4. Wait until every started service answers /actuator/health (up to -TimeoutSeconds) and
#      print a table of service, port, status and log file.
#
# logs/local/pids.txt records, per service, the launcher process (cmd.exe; stop-all.ps1 kills its
# tree) and, once the service answers, the process listening on its port (the Spring JVM, which
# may not be inside the launcher's tree). Columns: project, kind, pid, port, start time (UTC).

[CmdletBinding()]
param(
    # Services to start, e.g. -Only auth,player or -Only world-service. Default: all.
    [string[]] $Only,
    # Do not start the gateway.
    [switch] $NoGateway,
    # Skip the upfront Gradle build (use when nothing changed since the last start).
    [switch] $SkipBuild,
    # How long to wait for each service to answer /actuator/health.
    [int] $TimeoutSeconds = 300
)

$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'  # Invoke-WebRequest is slow with the progress bar in 5.1

. (Join-Path $PSScriptRoot 'load-env.ps1')
$root = $script:RepoRoot

# Start order: world first, gateway last. Names are the Gradle projects in settings.gradle.kts.
$allServices = @(
    [pscustomobject]@{ Name = 'world';     Project = 'world-service';     Port = 8085 },
    [pscustomobject]@{ Name = 'auth';      Project = 'auth-service';      Port = 8081 },
    [pscustomobject]@{ Name = 'player';    Project = 'player-service';    Port = 8082 },
    [pscustomobject]@{ Name = 'wallet';    Project = 'wallet-service';    Port = 8083 },
    [pscustomobject]@{ Name = 'home-view'; Project = 'home-view-service'; Port = 8084 },
    [pscustomobject]@{ Name = 'network';   Project = 'network-service';   Port = 8086 },
    [pscustomobject]@{ Name = 'fleet';     Project = 'fleet-service';     Port = 8087 },
    [pscustomobject]@{ Name = 'operations'; Project = 'operations-service'; Port = 8088 },
    [pscustomobject]@{ Name = 'research';  Project = 'research-service';  Port = 8090 },
    [pscustomobject]@{ Name = 'banking';   Project = 'banking-service';   Port = 8091 },
    [pscustomobject]@{ Name = 'progression'; Project = 'progression-service'; Port = 8089 },
    [pscustomobject]@{ Name = 'staff';     Project = 'staff-service';     Port = 8092 },
    [pscustomobject]@{ Name = 'cargo';     Project = 'cargo-service';     Port = 8093 },
    [pscustomobject]@{ Name = 'gateway';   Project = 'gateway-service';   Port = 8080 }
)

$logDir = Join-Path $root 'logs\local'
$pidFile = Join-Path $logDir 'pids.txt'

# ------------------------------------------------------------------------------------ helpers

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

function Test-Health([int] $Port) {
    try {
        $response = Invoke-WebRequest -Uri "http://localhost:$Port/actuator/health" -UseBasicParsing -TimeoutSec 3
        return ($response.StatusCode -eq 200)
    } catch {
        return $false
    }
}

function Get-StartTimeText($Process) {
    try {
        return $Process.StartTime.ToUniversalTime().ToString('o')
    } catch {
        return '-'
    }
}

function Add-PidRecord($Service, [string] $Kind, $Process) {
    $line = "{0}`t{1}`t{2}`t{3}`t{4}" -f $Service.Project, $Kind, $Process.Id, $Service.Port, (Get-StartTimeText $Process)
    Add-Content -LiteralPath $pidFile -Value $line -Encoding Ascii
}

function Get-ListenerProcess([int] $Port) {
    try {
        $conn = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction Stop | Select-Object -First 1
        return Get-Process -Id $conn.OwningProcess -ErrorAction Stop
    } catch {
        return $null
    }
}

# True when a process recorded in pids.txt is still running (same pid and same start time).
function Test-RecordedProcessAlive {
    if (-not (Test-Path -LiteralPath $pidFile)) {
        return $false
    }
    foreach ($line in Get-Content -LiteralPath $pidFile) {
        $cols = $line -split "`t"
        if ($cols.Count -lt 5) {
            continue
        }
        $proc = Get-Process -Id ([int] $cols[2]) -ErrorAction SilentlyContinue
        if ($proc -and (Get-StartTimeText $proc) -eq $cols[4]) {
            return $true
        }
    }
    return $false
}

function Start-SpringService($Service) {
    $logRel = "logs\local\$($Service.Project).log"
    # Relative paths and no quotes: cmd.exe runs in the repo root, so spaces in the repo path
    # do not matter.
    $cmdArgs = "/c gradlew.bat --no-daemon --console=plain :services:$($Service.Project):bootRun > $logRel 2>&1"
    $proc = Start-Process -FilePath 'cmd.exe' -ArgumentList $cmdArgs -WorkingDirectory $root -WindowStyle Hidden -PassThru
    Add-PidRecord $Service 'launcher' $proc
    Write-Host ("Started {0} (launcher pid {1}), log {2}" -f $Service.Project, $proc.Id, $logRel)
    return $proc
}

# Waits until the service answers /actuator/health with 200, records the listening process and
# returns 'UP'. Returns 'EXITED' if the launcher ended first, 'TIMEOUT' after the deadline.
function Wait-SpringService($Service, $Launcher, [datetime] $Deadline) {
    while ((Get-Date) -lt $Deadline) {
        if (Test-Health $Service.Port) {
            $listener = Get-ListenerProcess $Service.Port
            if ($listener) {
                Add-PidRecord $Service 'app' $listener
            }
            return 'UP'
        }
        if ($Launcher.HasExited) {
            return 'EXITED'
        }
        Start-Sleep -Seconds 2
    }
    return 'TIMEOUT'
}

# ------------------------------------------------------------------------------- selection

$selected = $allServices
if ($Only) {
    $wanted = @($Only | ForEach-Object { $_ -split ',' } | ForEach-Object { $_.Trim().ToLowerInvariant() -replace '-service$', '' } | Where-Object { $_ })
    $known = @($allServices | ForEach-Object { $_.Name })
    foreach ($name in $wanted) {
        if ($known -notcontains $name) {
            throw "Unknown service '$name'. Known: $($known -join ', ')"
        }
    }
    $selected = @($allServices | Where-Object { $wanted -contains $_.Name })
}
if ($NoGateway) {
    $selected = @($selected | Where-Object { $_.Name -ne 'gateway' })
}
if ($selected.Count -eq 0) {
    throw 'No service selected.'
}

# ------------------------------------------------------------------------- pre-flight checks

New-Item -ItemType Directory -Force -Path $logDir | Out-Null

if (Test-RecordedProcessAlive) {
    throw "Services started earlier are still running (see $pidFile). Run .\scripts\local\stop-all.ps1 first."
}
if (Test-Path -LiteralPath $pidFile) {
    Remove-Item -LiteralPath $pidFile -Force
}

$missing = @()
if (-not (Test-TcpPort 5433 2000)) { $missing += 'Postgres (localhost:5433)' }
if (-not (Test-TcpPort 9092 2000)) { $missing += 'Kafka (localhost:9092)' }
if ($missing.Count -gt 0) {
    throw ("Not reachable: {0}. Start them with: docker compose -f docker-compose-small.yml up -d" -f ($missing -join ', '))
}

# A port already in use means something else (another copy, the full Docker stack) runs there.
$toStart = @()
$results = @{}
foreach ($svc in $selected) {
    if (Test-TcpPort $svc.Port) {
        Write-Warning ("Port {0} is already in use: {1} not started. Stop whatever listens there (docker compose down for the full stack)." -f $svc.Port, $svc.Project)
        $results[$svc.Project] = 'SKIPPED (port in use)'
    } else {
        $toStart += $svc
    }
}
if ($toStart.Count -eq 0) {
    throw 'Nothing to start: every selected port is in use.'
}

# ------------------------------------------------------------------------------------ build

if (-not $SkipBuild) {
    $tasks = ($toStart | ForEach-Object { ":services:$($_.Project):bootJar" }) -join ' '
    Write-Host "Building (logs\local\build.log): $tasks"
    $build = Start-Process -FilePath 'cmd.exe' -ArgumentList "/c gradlew.bat --no-daemon --console=plain $tasks > logs\local\build.log 2>&1" -WorkingDirectory $root -WindowStyle Hidden -PassThru
    $null = $build.Handle  # keeps ExitCode readable in Windows PowerShell 5.1
    $build.WaitForExit()
    if ($build.ExitCode -ne 0) {
        throw "Gradle build failed (exit $($build.ExitCode)). See $(Join-Path $logDir 'build.log')"
    }
}

# ------------------------------------------------------------------------------------ start

$launchers = @{}
$world = $toStart | Where-Object { $_.Name -eq 'world' }
$rest = @($toStart | Where-Object { $_.Name -ne 'world' -and $_.Name -ne 'gateway' })
$gateway = $toStart | Where-Object { $_.Name -eq 'gateway' }

if ($world) {
    $launchers[$world.Project] = Start-SpringService $world
    Write-Host "Waiting for world-service on :$($world.Port)/actuator/health ..."
    $results[$world.Project] = Wait-SpringService $world $launchers[$world.Project] ((Get-Date).AddSeconds($TimeoutSeconds))
    if ($results[$world.Project] -ne 'UP') {
        Write-Warning "world-service is $($results[$world.Project]); starting the others anyway. See logs\local\world-service.log"
    }
}

foreach ($svc in $rest) {
    $launchers[$svc.Project] = Start-SpringService $svc
}
if ($gateway) {
    $launchers[$gateway.Project] = Start-SpringService $gateway
}

$waiting = @($toStart | Where-Object { -not $results.ContainsKey($_.Project) })
if ($waiting.Count -gt 0) {
    Write-Host "Waiting for $($waiting.Count) service(s) to answer /actuator/health (up to $TimeoutSeconds s) ..."
    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    foreach ($svc in $waiting) {
        $results[$svc.Project] = Wait-SpringService $svc $launchers[$svc.Project] $deadline
    }
}

# ---------------------------------------------------------------------------------- summary

$selected | ForEach-Object {
    [pscustomobject]@{
        Service = $_.Project
        Port    = $_.Port
        Status  = $results[$_.Project]
        Log     = "logs\local\$($_.Project).log"
    }
} | Format-Table -AutoSize

Write-Host "Process ids: $pidFile"
Write-Host 'Frontend: cd frontend\web; npm run dev   then open http://localhost:3000'
Write-Host 'Stop: .\scripts\local\stop-all.ps1    Status: .\scripts\local\status.ps1'
