# Shared by deploy.ps1, stop-and-wipe.ps1 and teardown.ps1 (dot-sourced). Written for Railway CLI 5.88.

$ErrorActionPreference = 'Stop'

$InfraServices = @('postgres', 'kafka')
$FirstServices = @('world-service', 'auth-service')
$OtherServices = @('player-service', 'wallet-service', 'home-view-service', 'network-service', 'fleet-service',
    'operations-service', 'research-service', 'banking-service', 'progression-service', 'staff-service', 'cargo-service')
$EdgeServices = @('gateway-service', 'frontend')
$AllServices = $InfraServices + $FirstServices + $OtherServices + $EdgeServices

# Deployment states in which a service uses, or is about to use, memory and CPU.
$ActiveStates = @('SUCCESS', 'SLEEPING', 'CRASHED', 'BUILDING', 'DEPLOYING', 'INITIALIZING', 'QUEUED', 'WAITING')

function Write-Step([string]$Text) { Write-Host "[$(Get-Date -Format HH:mm:ss)] $Text" -ForegroundColor Cyan }
function Write-Done([string]$Text) { Write-Host "    $Text" -ForegroundColor Green }
function Write-Info([string]$Text) { Write-Host "    $Text" }
function Write-Bad([string]$Text) { Write-Host "    $Text" -ForegroundColor Red }

function Assert-RailwayCli {
    if (-not (Get-Command railway -ErrorAction SilentlyContinue)) {
        throw 'Railway CLI not found. Install it with: npm install -g @railway/cli   then: railway login'
    }
    # These would silently replace the project that the scripts select.
    foreach ($name in 'RAILWAY_TOKEN', 'RAILWAY_PROJECT_ID', 'RAILWAY_ENVIRONMENT_ID', 'RAILWAY_SERVICE_ID') {
        if ([Environment]::GetEnvironmentVariable($name)) { throw "Unset the environment variable $name first (Remove-Item Env:$name)." }
    }
    Invoke-RailwayCaptured @('whoami') | Out-Null
}

# Runs the CLI attached to the console, so its own questions (confirmation, 2FA) work.
# Call it as a statement and read $LASTEXITCODE; assigning its output would hide the questions.
function Invoke-Railway([string[]]$Arguments) { & railway @Arguments }

# Runs the CLI and returns stdout. stderr is kept apart, because `railway add` echoes every variable there;
# on a failure only lines without an echoed value are shown.
function Invoke-RailwayCaptured([string[]]$Arguments) {
    $previous = $ErrorActionPreference
    $output = @(); $errors = @()
    try {
        $ErrorActionPreference = 'Continue'   # Windows PowerShell turns redirected stderr into errors
        & railway @Arguments 2>&1 | ForEach-Object {
            if ($_ -is [Management.Automation.ErrorRecord]) { $errors += "$_" } else { $output += "$_" }
        }
        $code = $LASTEXITCODE
    }
    finally { $ErrorActionPreference = $previous }
    if ($code -ne 0) {
        $details = @($errors | Where-Object { $_.Trim() -and $_ -notmatch 'variable|=' }) -join ' '
        throw "railway $($Arguments[0]) $($Arguments[1]) failed (exit code $code): $details"
    }
    return ($output -join "`n")
}

function Get-RailwayJson([string[]]$Arguments) {
    $text = Invoke-RailwayCaptured $Arguments
    if (-not $text) { return }
    $value = $text | ConvertFrom-Json
    return $value    # an array is returned element by element; callers wrap the call in @()
}

# The project with this name, or nothing. Its environments come with it, so no link is needed.
function Find-DemoProject([string]$Name) {
    $found = @(Get-RailwayJson @('list', '--json') | Where-Object { $_.name -eq $Name -and -not $_.deletedAt })
    if ($found.Count -gt 1) { throw "There are $($found.Count) projects named '$Name'. Rename or delete the extra ones in the dashboard." }
    if ($found.Count -eq 1) { return $found[0] }
}

function Get-DemoEnvironments($Project) { return @($Project.environments.edges | ForEach-Object { $_.node }) }

function Get-DemoServices($Project, $Environment) {
    return @(Get-RailwayJson @('service', 'list', '--project', $Project.id, '--environment', $Environment.id, '--json'))
}

function Get-DemoVolumes($Project, $Environment) {
    $answer = Get-RailwayJson @('volume', '--project', $Project.id, '--environment', $Environment.id, 'list', '--json')
    return @($answer.volumes | Where-Object { $_ -and $_.status -ne 'Deleted' })
}

function Test-ServiceActive($Service) { return ($ActiveStates -contains $Service.status) -and -not $Service.deploymentStopped }

# Removes the active deployment of the services, databases last. `railway down` only removes a deployment that
# has started, so a service that is still starting is tried again. Returns the services that are still active.
function Stop-DemoServices($Project, $Environment, [string[]]$Keep = @(), [int]$Attempts = 4) {
    for ($attempt = 1; $attempt -le $Attempts; $attempt++) {
        $active = @(Get-DemoServices $Project $Environment | Where-Object { (Test-ServiceActive $_) -and $Keep -notcontains $_.name })
        if ($active.Count -eq 0) { return }
        if ($attempt -gt 1) { Start-Sleep -Seconds 10 }
        $ordered = @($active | Where-Object { $InfraServices -notcontains $_.name }) + @($active | Where-Object { $InfraServices -contains $_.name })
        foreach ($service in $ordered) {
            try {
                Invoke-RailwayCaptured @('down', '--service', $service.id, '--environment', $Environment.id, '--project', $Project.id, '--yes') | Out-Null
                Write-Done "stopped $($service.name)"
            }
            catch { Write-Info "$($service.name) is $($service.status), not stopped yet: $($_.Exception.Message)" }
        }
    }
    return @(Get-DemoServices $Project $Environment | Where-Object { (Test-ServiceActive $_) -and $Keep -notcontains $_.name })
}

# Deletes volumes, the one of Postgres first. Returns nothing; the caller lists the volumes again.
function Remove-DemoVolumes($Project, $Environment, $Volumes) {
    $ordered = @($Volumes | Where-Object { $_.serviceName -like 'postgres*' }) + @($Volumes | Where-Object { $_.serviceName -notlike 'postgres*' })
    foreach ($volume in $ordered) {
        $label = "volume $($volume.name) of $($volume.serviceName) ($([math]::Round($volume.currentSizeMB)) MB)"
        if ($volume.isPendingDeletion) { Write-Info "$label is already queued for deletion"; continue }
        Invoke-Railway @('volume', '--project', $Project.id, '--environment', $Environment.id, 'delete', '--volume', $volume.id, '--yes')
        if ($LASTEXITCODE -eq 0) { Write-Done "deleted $label" } else { Write-Bad "could not delete $label" }
    }
}
