# Loads the repo-root .env into the current PowerShell process as environment variables.
#
# Dot-source it so the variables stay in your shell (child processes such as gradlew.bat
# inherit them):
#
#   . .\scripts\local\load-env.ps1
#
# Format: one KEY=VALUE per line. Blank lines and lines starting with # are skipped. The line is
# split on the first '=', key and value are trimmed, and one pair of surrounding single or double
# quotes is removed from the value. Everything after the first '=' is the value, so '#' inside a
# value is kept (no inline comments).
# Works in Windows PowerShell 5.1.

$script:RepoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$envFile = Join-Path $script:RepoRoot '.env'

if (-not (Test-Path -LiteralPath $envFile -PathType Leaf)) {
    throw ".env not found at $envFile. Copy .env.example to .env (Copy-Item .env.example .env) and run again."
}

$loaded = @()
$lineNumber = 0
foreach ($rawLine in [System.IO.File]::ReadAllLines($envFile)) {
    $lineNumber++
    $line = $rawLine.Trim()
    if ($line.Length -eq 0 -or $line.StartsWith('#')) {
        continue
    }
    $eq = $line.IndexOf('=')
    if ($eq -lt 1) {
        Write-Warning ".env line ${lineNumber}: no KEY=VALUE, skipped"
        continue
    }
    $key = $line.Substring(0, $eq).Trim()
    $value = $line.Substring($eq + 1).Trim()
    if ($value.Length -ge 2) {
        $first = $value[0]
        $last = $value[$value.Length - 1]
        if (($first -eq '"' -and $last -eq '"') -or ($first -eq "'" -and $last -eq "'")) {
            $value = $value.Substring(1, $value.Length - 2)
        }
    }
    [System.Environment]::SetEnvironmentVariable($key, $value, 'Process')
    $loaded += $key
}

# Names only: values may be secrets.
Write-Host ("Loaded {0} variables from {1}" -f $loaded.Count, $envFile)
