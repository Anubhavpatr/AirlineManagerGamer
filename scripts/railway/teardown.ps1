<#
.SYNOPSIS
  Removes the demo from Railway completely: deployments, volumes, services, project. Safe to run again.
  Prints NOTHING LEFT and exits 0 only when no service and no volume is left; otherwise lists them and exits 1.
#>
param([string]$ProjectName = 'airline-manager-demo')
. "$PSScriptRoot\common.ps1"

Assert-RailwayCli
$project = Find-DemoProject $ProjectName
if (-not $project) {
    Write-Host "NOTHING LEFT: this account has no project named '$ProjectName'." -ForegroundColor Green
    exit 0
}
$environments = @(Get-DemoEnvironments $project)

Write-Host "This deletes project '$ProjectName' ($($project.id)) with all its data:" -ForegroundColor Yellow
foreach ($environment in $environments) {
    foreach ($service in @(Get-DemoServices $project $environment)) { Write-Info "service $($service.name) [$($environment.name)] $($service.status)" }
    foreach ($volume in @(Get-DemoVolumes $project $environment)) { Write-Info "volume  $($volume.name) [$($environment.name)] of $($volume.serviceName)" }
}
if ((Read-Host "Type the project name to continue") -cne $ProjectName) { Write-Host 'Nothing was changed.'; exit 1 }

foreach ($environment in $environments) {
    Write-Step "1. Stopping the deployments [$($environment.name)]"
    foreach ($service in @(Stop-DemoServices $project $environment -Attempts 2)) { Write-Info "$($service.name) is still $($service.status); step 3 deletes it" }

    Write-Step "2. Deleting the volumes [$($environment.name)]"
    $volumes = @(Get-DemoVolumes $project $environment)
    if ($volumes.Count -eq 0) { Write-Done 'there are no volumes' } else { Remove-DemoVolumes $project $environment $volumes }

    Write-Step "3. Deleting the services [$($environment.name)]"
    $services = @(Get-DemoServices $project $environment)
    if ($services.Count -eq 0) { Write-Done 'there are no services' }
    foreach ($service in $services) {
        Invoke-Railway @('service', 'delete', '--service', $service.id, '--environment', $environment.id, '--project', $project.id, '--yes')
        if ($LASTEXITCODE -eq 0) { Write-Done "deleted $($service.name)" } else { Write-Bad "could not delete $($service.name)" }
    }
}

# What is left, read while the project still exists: afterwards Railway may refuse to list it.
function Get-Leftovers {
    foreach ($environment in $environments) {
        foreach ($service in @(Get-DemoServices $project $environment)) { [pscustomobject]@{ Text = "service $($service.name) [$($environment.name)]"; Queued = $false } }
        foreach ($volume in @(Get-DemoVolumes $project $environment)) {
            $queued = [bool]$volume.isPendingDeletion -or $volume.status -eq 'Deleting'
            $text = "volume $($volume.name) [$($environment.name)]"
            if ($queued) { $text += " - Railway has queued it for deletion (within 48 hours)" }
            [pscustomobject]@{ Text = $text; Queued = $queued }
        }
    }
}
$left = @(Get-Leftovers)
if (@($left | Where-Object { -not $_.Queued }).Count -gt 0) {
    # Keep the project: without it the leftovers could no longer be found.
    Write-Host 'STILL THERE, the project was kept:' -ForegroundColor Red
    foreach ($item in $left) { Write-Bad $item.Text }
    Write-Bad 'Run teardown.ps1 again, or use the dashboard: Project > service or volume on the canvas > Settings > Delete.'
    exit 1
}

Write-Step '4. Deleting the project (the CLI asks for confirmation)'
Invoke-Railway @('delete', '--project', $project.id)
$deleteCode = $LASTEXITCODE

Write-Step '5. Checking'
if ($deleteCode -ne 0 -or (Find-DemoProject $ProjectName)) {
    Write-Bad "Project '$ProjectName' still exists. Run teardown.ps1 again, or use the dashboard: Project > Settings > Danger > Delete Project."
    foreach ($item in $left) { Write-Bad $item.Text }
    exit 1
}
Remove-Item (Join-Path $PSScriptRoot '.secrets.local.json') -ErrorAction SilentlyContinue
Write-Done "project '$ProjectName' is deleted"
if ($left.Count -gt 0) {
    Write-Host 'LEFT:' -ForegroundColor Red
    foreach ($item in $left) { Write-Bad $item.Text }
    Write-Bad 'There is nothing more to delete by hand. Check Workspace > Usage after 48 hours.'
    exit 1
}
Write-Host 'NOTHING LEFT' -ForegroundColor Green
