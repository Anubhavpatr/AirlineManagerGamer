<#
.SYNOPSIS
  Deploys the Airline Manager demo to Railway from the images on ghcr.io. Safe to run again.
.EXAMPLE
  .\deploy.ps1 -DryRun          # checks the variable files and the images, creates nothing
  .\deploy.ps1
  .\deploy.ps1 -Redeploy        # also restarts running services (new image or changed variables; empties the database)
#>
param(
    [string]$ProjectName = 'airline-manager-demo',
    [string]$Workspace,                          # needed only when the account has more than one workspace
    [string]$Tag = 'latest',                     # or sha-<40 character commit>
    [string]$ImagePrefix = 'ghcr.io/anubhavpatr/airline-manager-',
    [switch]$Redeploy,
    [switch]$SkipImageCheck,
    [switch]$DryRun
)
. "$PSScriptRoot\common.ps1"
[Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12

$secretsFile = Join-Path $PSScriptRoot '.secrets.local.json'

function Get-ImageName([string]$Service) {
    switch ($Service) {
        'postgres' { return 'postgres:16-alpine' }
        'kafka' { return 'apache/kafka:4.4.0' }
        default { return "$ImagePrefix${Service}:$Tag" }
    }
}

function New-Secret {
    $bytes = New-Object byte[] 32
    $random = [Security.Cryptography.RandomNumberGenerator]::Create()
    $random.GetBytes($bytes); $random.Dispose()
    return -join ($bytes | ForEach-Object { $_.ToString('x2') })
}

# One generated pair per project, kept in .secrets.local.json (git-ignored) so that a second run uses the same.
function Get-DemoSecrets($Project, $Environment, $Existing) {
    if ($Project -and @($Existing | Where-Object { $_.name -eq 'postgres' }).Count -gt 0) {
        # The running database decides, also when the file is gone or belongs to another project.
        $postgres = Get-RailwayJson @('variable', 'list', '--service', 'postgres', '--project', $Project.id, '--environment', $Environment.id, '--json')
        $jwt = $null
        if (@($Existing | Where-Object { $_.name -eq 'auth-service' }).Count -gt 0) {
            $jwt = (Get-RailwayJson @('variable', 'list', '--service', 'auth-service', '--project', $Project.id, '--environment', $Environment.id, '--json')).JWT_SECRET
        }
        elseif (Test-Path $secretsFile) { $jwt = (Get-Content $secretsFile -Raw | ConvertFrom-Json).JwtSecret }
        if (-not $jwt) { $jwt = New-Secret }
        $secrets = [pscustomobject]@{ JwtSecret = $jwt; PostgresPassword = $postgres.POSTGRES_PASSWORD }
    }
    elseif (Test-Path $secretsFile) { $secrets = Get-Content $secretsFile -Raw | ConvertFrom-Json }
    else { $secrets = [pscustomobject]@{ JwtSecret = New-Secret; PostgresPassword = New-Secret } }
    if (-not $secrets.JwtSecret -or -not $secrets.PostgresPassword) { throw "Incomplete secrets; delete $secretsFile and run teardown.ps1 first." }
    $secrets | ConvertTo-Json | Out-File $secretsFile -Encoding utf8
    return $secrets
}

function Get-ServiceVariables([string]$Service, $Secrets) {
    $file = Join-Path $PSScriptRoot "vars\$Service.env"
    foreach ($line in Get-Content $file -Encoding UTF8) {
        $line = $line.Trim()
        if (-not $line -or $line.StartsWith('#')) { continue }
        if ($line -notmatch '^[A-Z][A-Z0-9_]*=.+$') { throw "$file has a line that is not NAME=value: $line" }
        $line.Replace('CHANGE_ME_JWT_SECRET', $Secrets.JwtSecret).Replace('CHANGE_ME_POSTGRES_PASSWORD', $Secrets.PostgresPassword)
    }
}

# Reads commit label and variables of a public ghcr.io image without Docker and without a login.
function Get-ImageInfo([string]$Service) {
    $repository = ($ImagePrefix -replace '^ghcr\.io/', '') + $Service
    $read = {
        param($Url, $Headers)
        $content = (Invoke-WebRequest -Uri $Url -Headers $Headers -UseBasicParsing).Content
        if ($content -is [byte[]]) { $content = [Text.Encoding]::UTF8.GetString($content) }
        $content | ConvertFrom-Json
    }
    $token = (& $read "https://ghcr.io/token?scope=repository:${repository}:pull" @{}).token
    $headers = @{ Authorization = "Bearer $token"; Accept = 'application/vnd.oci.image.index.v1+json, application/vnd.docker.distribution.manifest.list.v2+json, application/vnd.oci.image.manifest.v1+json, application/vnd.docker.distribution.manifest.v2+json' }
    $manifest = & $read "https://ghcr.io/v2/$repository/manifests/$Tag" $headers
    if ($manifest.manifests) {
        $digest = @($manifest.manifests | Where-Object { $_.platform.architecture -eq 'amd64' })[0].digest
        $manifest = & $read "https://ghcr.io/v2/$repository/manifests/$digest" $headers
    }
    $config = (& $read "https://ghcr.io/v2/$repository/blobs/$($manifest.config.digest)" @{ Authorization = "Bearer $token" }).config
    return [pscustomobject]@{ Service = $Service; Revision = $config.Labels.'org.opencontainers.image.revision'; Env = $config.Env }
}

function Test-Images {
    Write-Step "Checking the images ($ImagePrefix*:$Tag)"
    $problems = 0
    $images = @()
    foreach ($service in $AllServices | Where-Object { $InfraServices -notcontains $_ }) {
        try { $images += Get-ImageInfo $service }
        catch { $problems++; Write-Bad "$service cannot be pulled without a login (package private, or never pushed): $($_.Exception.Message)" }
    }
    $groups = @($images | Group-Object Revision | Sort-Object Count -Descending)
    if ($groups.Count -gt 1) {
        $problems++
        Write-Bad 'The images come from different commits:'
        foreach ($group in $groups) { Write-Bad "  $($group.Name): $(($group.Group | ForEach-Object { $_.Service }) -join ', ')" }
    }
    $frontend = $images | Where-Object { $_.Service -eq 'frontend' }
    if ($frontend -and -not @($frontend.Env | Where-Object { $_ -like 'GATEWAY_URL=*' }).Count) {
        $problems++
        Write-Bad 'The frontend image is older than the GATEWAY_URL template and cannot start on Railway.'
    }
    if ($problems -eq 0) { Write-Done "all $($images.Count) images are public and from commit $($groups[0].Name)" }
    return $problems
}

# Waits until every service runs and has logged that it is ready.
function Wait-Services($Project, $Environment, [string[]]$Names, $Existing, [int]$TimeoutSeconds) {
    $ready = @{ postgres = 'ready to accept connections'; kafka = 'Kafka Server started'; frontend = 'start worker process' }
    $waiting = [System.Collections.ArrayList]@($Names)
    $end = (Get-Date).AddSeconds($TimeoutSeconds)
    while ($waiting.Count -gt 0) {
        $states = @(Get-DemoServices $Project $Environment)
        foreach ($name in @($waiting)) {
            $state = $states | Where-Object { $_.name -eq $name }
            $latest = $state.latestDeployment.status
            # A restarted service shows its previous deployment until the new one is registered.
            $old = ($Existing | Where-Object { $_.name -eq $name }).latestDeployment.id
            if ($old -and $state.latestDeployment.id -eq $old) { continue }
            if ($latest -eq 'FAILED') { throw "$name failed to deploy. Read: railway logs --service $name --lines 200" }
            if ($latest -ne 'SUCCESS') { continue }
            $pattern = $ready[$name]; if (-not $pattern) { $pattern = 'Started \w+ in [\d.]+ seconds' }
            $log = ''
            try { $log = Invoke-RailwayCaptured @('logs', $state.latestDeployment.id, '--deployment', '--lines', '1000', '--service', $state.id, '--environment', $Environment.id, '--project', $Project.id) } catch { }
            if ($log -match $pattern) { Write-Done "$name is ready"; $waiting.Remove($name) }
        }
        if ($waiting.Count -eq 0) { return }
        if ((Get-Date) -gt $end) { throw "Not ready after $TimeoutSeconds s: $($waiting -join ', '). Read: railway logs --service $($waiting[0]) --lines 200   Then run deploy.ps1 again." }
        Start-Sleep -Seconds 5
    }
}

# Creates a missing service, or updates the variables of an existing one and starts it when it is not running.
# Returns the names that were started.
function Start-DemoService($Project, $Environment, $Secrets, [string]$Name, $Existing, [bool]$Restart) {
    $variables = @(Get-ServiceVariables $Name $Secrets)
    $service = $Existing | Where-Object { $_.name -eq $Name }
    if (-not $service) {
        $arguments = @('add', '--image', (Get-ImageName $Name), '--service', $Name)
        foreach ($variable in $variables) { $arguments += @('--variables', $variable) }
        Invoke-RailwayCaptured ($arguments + '--json') | Out-Null
        Write-Done "created $Name ($(Get-ImageName $Name))"
        return $Name
    }
    $target = @('--service', $service.id, '--environment', $Environment.id, '--project', $Project.id, '--json')
    Invoke-RailwayCaptured (@('variable', 'set') + $variables + '--skip-deploys' + $target) | Out-Null
    if ((Test-ServiceActive $service) -and $service.status -ne 'CRASHED' -and -not $Restart) { Write-Info "$Name is already running"; return }
    Invoke-RailwayCaptured (@('redeploy', '--from-source', '--yes') + $target) | Out-Null
    Write-Done "started $Name again"
    return $Name
}

# --- checks that need no Railway account -------------------------------------------------------------------
foreach ($service in $AllServices) {
    if (@(Get-ServiceVariables $service ([pscustomobject]@{ JwtSecret = 'x'; PostgresPassword = 'x' })).Count -eq 0) { throw "vars\$service.env is empty" }
}
if (-not $SkipImageCheck) {
    if ((Test-Images) -gt 0 -and -not $DryRun) { throw 'Fix the images first (README.md, "Before the demo"), or pass -SkipImageCheck.' }
}
if ($DryRun) {
    Write-Step 'Dry run, nothing is created. Order:'
    foreach ($service in $AllServices) {
        $names = @(Get-ServiceVariables $service ([pscustomobject]@{ JwtSecret = 'x'; PostgresPassword = 'x' }) | ForEach-Object { $_.Split('=')[0] })
        Write-Info "$service  $(Get-ImageName $service)  [$($names -join ', ')]"
    }
    exit 0
}

# --- project -----------------------------------------------------------------------------------------------
Assert-RailwayCli
Push-Location $PSScriptRoot      # the CLI stores the linked project per folder; `railway add` needs the link
try {
    $project = Find-DemoProject $ProjectName
    if (-not $project) {
        Write-Step "Creating project $ProjectName"
        $arguments = @('init', '--name', $ProjectName)
        if ($Workspace) { $arguments += @('--workspace', $Workspace) }
        Invoke-RailwayCaptured ($arguments + '--json') | Out-Null
        $project = Find-DemoProject $ProjectName
        if (-not $project) { throw "Railway does not list the new project $ProjectName yet. Run deploy.ps1 again." }
    }
    $environment = @(Get-DemoEnvironments $project)[0]
    Write-Step "Project $ProjectName, environment $($environment.name)"

    $existing = @(Get-DemoServices $project $environment)
    # Without a terminal the CLI only links a project with several services when one of them is named.
    $arguments = @('link', '--project', $project.id, '--environment', $environment.id, '--json')
    if ($existing.Count -gt 0) { $arguments += @('--service', $existing[0].id) }
    Invoke-RailwayCaptured $arguments | Out-Null
    $secrets = Get-DemoSecrets $project $environment $existing

    # Postgres and Kafka keep nothing on a volume: starting one of them again empties it. Then both start
    # again, and so does every service, because each one creates its schema and topics when it starts.
    $running = @($existing | Where-Object { $InfraServices -contains $_.name -and $_.status -eq 'SUCCESS' -and -not $_.deploymentStopped })
    $fresh = $Redeploy -or $running.Count -lt $InfraServices.Count

    $groups = @(
        @{ Names = $InfraServices; Timeout = 300 },
        @{ Names = $FirstServices; Timeout = 420 },
        @{ Names = $OtherServices; Timeout = 600 },
        @{ Names = @('gateway-service'); Timeout = 300 },
        @{ Names = @('frontend'); Timeout = 300 }
    )
    foreach ($group in $groups) {
        Write-Step "Starting $($group.Names -join ', ')"
        $started = @()
        foreach ($name in $group.Names) { $started += @(Start-DemoService $project $environment $secrets $name $existing $fresh) }
        if ($started.Count -gt 0) { Wait-Services $project $environment $started $existing $group.Timeout }
    }

    Write-Step 'Public address (frontend only)'
    $answer = Get-RailwayJson @('domain', '--service', 'frontend', '--environment', $environment.id, '--project', $project.id, '--port', '80', '--json')
    $url = @(@($answer.domain) + @($answer.domains) | Where-Object { $_ })[0]
    if (-not $url) { throw 'No domain was created. Dashboard: frontend > Settings > Networking > Generate Domain, port 80.' }

    # 401 comes from the gateway: the page, nginx and the gateway work together.
    $code = 0
    for ($i = 0; $i -lt 24 -and $code -ne 401; $i++) {
        try { $code = [int](Invoke-WebRequest -Uri "$url/api/world/" -UseBasicParsing -TimeoutSec 10).StatusCode }
        catch { if ($_.Exception.Response) { $code = [int]$_.Exception.Response.StatusCode } }
        if ($code -ne 401) { Start-Sleep -Seconds 5 }
    }
    if ($code -ne 401) { throw "$url answers, but /api/ returned $code instead of 401. Read: railway logs --service frontend --lines 200" }
    Write-Done "$url is ready"
    Write-Host ''
    Write-Host 'After the demo:  .\teardown.ps1   (services cost money while they run)' -ForegroundColor Yellow
}
finally { Pop-Location }
