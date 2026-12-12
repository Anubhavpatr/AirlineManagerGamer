# Stops what start-all.ps1 started: exactly the processes recorded in logs/local/pids.txt,
# each with its process tree (taskkill /T /F), then removes the file. Windows PowerShell 5.1.
#
#   .\scripts\local\stop-all.ps1
#
# A recorded pid is killed only if a process with that pid still runs AND started at the
# recorded time, so a pid reused by another program after a reboot is never touched. Nothing
# that is not in pids.txt is killed; if a service port still answers afterwards, the script
# only reports it.

[CmdletBinding()]
param()

$ErrorActionPreference = 'Continue'

$root = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$pidFile = Join-Path $root 'logs\local\pids.txt'

if (-not (Test-Path -LiteralPath $pidFile)) {
    Write-Host "Nothing to stop: $pidFile does not exist."
    return
}

function Get-StartTimeText($Process) {
    try {
        return $Process.StartTime.ToUniversalTime().ToString('o')
    } catch {
        return '-'
    }
}

# Columns: project, kind (launcher | app), pid, port, start time (UTC).
$records = @()
foreach ($line in Get-Content -LiteralPath $pidFile) {
    $cols = $line -split "`t"
    if ($cols.Count -lt 5) {
        continue
    }
    $records += [pscustomobject]@{
        Project = $cols[0]
        Kind    = $cols[1]
        Pid     = [int] $cols[2]
        Port    = [int] $cols[3]
        Start   = $cols[4]
    }
}

# The Spring JVMs first, then the launcher trees (cmd.exe -> gradlew -> Gradle).
$ordered = @($records | Where-Object { $_.Kind -eq 'app' }) + @($records | Where-Object { $_.Kind -ne 'app' })

foreach ($rec in $ordered) {
    $proc = Get-Process -Id $rec.Pid -ErrorAction SilentlyContinue
    if (-not $proc) {
        Write-Host ("{0} {1} pid {2}: already stopped" -f $rec.Project, $rec.Kind, $rec.Pid)
        continue
    }
    if ((Get-StartTimeText $proc) -ne $rec.Start) {
        Write-Warning ("{0} {1} pid {2}: now belongs to another process ({3}), not killed" -f $rec.Project, $rec.Kind, $rec.Pid, $proc.ProcessName)
        continue
    }
    & taskkill.exe /PID $rec.Pid /T /F | Out-Null
    if ($LASTEXITCODE -eq 0) {
        Write-Host ("{0} {1} pid {2}: stopped" -f $rec.Project, $rec.Kind, $rec.Pid)
    } else {
        Write-Warning ("{0} {1} pid {2}: taskkill exit code {3}" -f $rec.Project, $rec.Kind, $rec.Pid, $LASTEXITCODE)
    }
}

Remove-Item -LiteralPath $pidFile -Force

# Report (never kill) a service port that still listens.
Start-Sleep -Seconds 1
$ports = $records | Select-Object -Property Project, Port -Unique
foreach ($p in $ports) {
    $conn = Get-NetTCPConnection -LocalPort $p.Port -State Listen -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($conn) {
        Write-Warning ("Port {0} ({1}) is still in use by pid {2}. It was not recorded in pids.txt; stop it yourself if it is yours: taskkill /PID {2} /T /F" -f $p.Port, $p.Project, $conn.OwningProcess)
    }
}

Write-Host 'Done.'
