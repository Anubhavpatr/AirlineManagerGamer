<#
.SYNOPSIS
  Stops the demo and removes its data, but keeps the Railway project, its services and their variables.
  deploy.ps1 starts it again with an empty database. To remove everything use teardown.ps1.
.PARAMETER DatabaseOnly
  Keeps a Postgres volume and empties the database with psql instead. The kept volume is still billed.
.PARAMETER PublicUrl
  With -DatabaseOnly: public connection URL of Postgres. Default: built from the variables of the service.
#>
param(
    [string]$ProjectName = 'airline-manager-demo',
    [switch]$DatabaseOnly,
    [string]$PublicUrl
)
. "$PSScriptRoot\common.ps1"

# Auth lives in schema public, which also holds its Flyway history; schema public itself stays.
$schemas = @('player', 'wallet', 'home_view', 'world', 'network', 'fleet', 'operations', 'research', 'banking', 'progression', 'staff', 'cargo')
$authTables = @('users', 'outbox_event', 'processed_event', 'flyway_schema_history')

Assert-RailwayCli
$project = Find-DemoProject $ProjectName
if (-not $project) { Write-Done "There is no project named '$ProjectName': nothing to stop."; exit 0 }
$environment = @(Get-DemoEnvironments $project)[0]
$services = @(Get-DemoServices $project $environment)
$volumes = @(Get-DemoVolumes $project $environment)
$postgresVolumes = @($volumes | Where-Object { $_.serviceName -like 'postgres*' })

if ($DatabaseOnly) {
    $postgres = @($services | Where-Object { $_.name -eq 'postgres' })[0]
    if (-not $postgres -or -not (Test-ServiceActive $postgres)) { throw 'Postgres is not running, so psql cannot empty it. Run without -DatabaseOnly.' }
    if (-not (Get-Command psql -ErrorAction SilentlyContinue)) { throw 'psql not found. Install the PostgreSQL client tools, or run without -DatabaseOnly.' }
    if (-not $PublicUrl) {
        $values = Get-RailwayJson @('variable', 'list', '--service', $postgres.id, '--project', $project.id, '--environment', $environment.id, '--json')
        if ($values.DATABASE_PUBLIC_URL) { $PublicUrl = $values.DATABASE_PUBLIC_URL }
        elseif ($values.RAILWAY_TCP_PROXY_DOMAIN) {
            $PublicUrl = "postgresql://$($values.POSTGRES_USER):$($values.POSTGRES_PASSWORD)@$($values.RAILWAY_TCP_PROXY_DOMAIN):$($values.RAILWAY_TCP_PROXY_PORT)/$($values.POSTGRES_DB)"
        }
        else { throw 'Postgres has no public address. Create one with: railway tcp-proxy create --port 5432 --service postgres   or run without -DatabaseOnly.' }
    }
}

Write-Host "Project '$ProjectName', environment $($environment.name). This will:" -ForegroundColor Yellow
Write-Info "stop:   $(($services | Where-Object { Test-ServiceActive $_ } | ForEach-Object { $_.name }) -join ', ')"
if ($DatabaseOnly) {
    Write-Info "drop schemas (CASCADE): $($schemas -join ', ')"
    Write-Info "drop tables of auth in public: $($authTables -join ', ')"
}
foreach ($volume in $volumes) {
    if ($DatabaseOnly -and $volume.serviceName -like 'postgres*') { Write-Info "keep:   volume $($volume.name) (billed until it is deleted)" }
    else { Write-Info "delete: volume $($volume.name) of $($volume.serviceName)" }
}
if ($postgresVolumes.Count -eq 0) { Write-Info 'Postgres has no volume: its data disappears when it stops.' }
if ((Read-Host 'Type WIPE to continue') -cne 'WIPE') { Write-Host 'Nothing was changed.'; exit 1 }

if ($DatabaseOnly) {
    Write-Step 'Stopping everything except Postgres'
    $active = @(Stop-DemoServices $project $environment -Keep @('postgres'))
    if ($active.Count -gt 0) { Write-Bad "Still active: $(($active | ForEach-Object { $_.name }) -join ', '). The database was not touched; run the script again."; exit 1 }

    Write-Step 'Emptying the database'
    $sql = (@($schemas | ForEach-Object { "DROP SCHEMA IF EXISTS $_ CASCADE;" }) + @($authTables | ForEach-Object { "DROP TABLE IF EXISTS public.$_ CASCADE;" })) -join ' '
    # Through the environment, so that the password is not on a command line.
    $uri = [Uri]$PublicUrl
    $login = $uri.UserInfo.Split(':', 2)
    $connection = @{ PGHOST = $uri.Host; PGPORT = "$($uri.Port)"; PGDATABASE = $uri.AbsolutePath.Trim('/'); PGUSER = [Uri]::UnescapeDataString($login[0]); PGPASSWORD = [Uri]::UnescapeDataString($login[1]) }
    try {
        foreach ($name in $connection.Keys) { [Environment]::SetEnvironmentVariable($name, $connection[$name]) }
        & psql --no-psqlrc --set ON_ERROR_STOP=1 --single-transaction --command $sql
        $code = $LASTEXITCODE
    }
    finally { foreach ($name in $connection.Keys) { [Environment]::SetEnvironmentVariable($name, $null) } }
    if ($code -ne 0) { Write-Bad "psql failed (exit code $code): the database is unchanged and Postgres still runs."; exit 1 }
    Write-Done 'all schemas and the auth tables are dropped'
}

Write-Step 'Stopping the deployments'
$active = @(Stop-DemoServices $project $environment)

Write-Step 'Deleting the volumes'
$doomed = @($volumes | Where-Object { -not ($DatabaseOnly -and $_.serviceName -like 'postgres*') })
if ($doomed.Count -eq 0) { Write-Done 'there is no volume to delete' } else { Remove-DemoVolumes $project $environment $doomed }

Write-Step 'Checking'
$failed = $false
foreach ($service in $active) { $failed = $true; Write-Bad "$($service.name) is still $($service.status). Dashboard: service > Deployments > the active one > ... > Remove" }
foreach ($volume in @(Get-DemoVolumes $project $environment)) {
    if ($DatabaseOnly -and $volume.serviceName -like 'postgres*') { Write-Info "volume $($volume.name) was kept and is billed at `$0.15 per GB per month" }
    elseif ($volume.isPendingDeletion -or $volume.status -eq 'Deleting') { Write-Info "volume $($volume.name) is queued for deletion by Railway (within 48 hours)" }
    else { $failed = $true; Write-Bad "volume $($volume.name) still exists. Dashboard: volume on the canvas > Settings > Delete Volume" }
}
if ($failed) { exit 1 }
Write-Host 'STOPPED AND WIPED. The project and its services still exist; deploy.ps1 starts them again.' -ForegroundColor Green
