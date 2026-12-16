[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$scriptPaths = @(
    (Join-Path $root 'start.ps1'),
    (Join-Path $root 'setup-env.ps1')
) + @(Get-ChildItem -LiteralPath $PSScriptRoot -Filter '*.ps1' -File |
    Where-Object { $_.Name -ne 'Test-KubernetesContext.ps1' } |
    ForEach-Object { $_.FullName })
$scriptPaths = @($scriptPaths | Sort-Object -Unique)

foreach ($path in $scriptPaths) {
    $tokens = $null
    $parseErrors = $null
    [System.Management.Automation.Language.Parser]::ParseFile(
        $path,
        [ref]$tokens,
        [ref]$parseErrors
    ) | Out-Null
    if ($parseErrors.Count -gt 0) {
        $details = $parseErrors | ForEach-Object {
            "line $($_.Extent.StartLineNumber): $($_.Message)"
        }
        throw "PowerShell parse failure in '$([IO.Path]::GetFileName($path))': $($details -join '; ')"
    }

    $source = [IO.File]::ReadAllText($path)
    if ($source -match '(?i)docker-desktop') {
        throw "Kubernetes context isolation failure: '$([IO.Path]::GetFileName($path))' references docker-desktop."
    }

    $lines = [IO.File]::ReadAllLines($path)
    for ($index = 0; $index -lt $lines.Length; $index++) {
        if ($lines[$index] -match '(?:&\s*)kubectl\b') {
            if ($lines[$index] -notmatch '--context\s+(?:minikube|\$KubernetesContext)\b') {
                throw "Unpinned kubectl invocation in '$([IO.Path]::GetFileName($path))' at line $($index + 1)."
            }
        }
    }
}

$setupSource = [IO.File]::ReadAllText((Join-Path $root 'setup-env.ps1'))
if ($setupSource -notmatch "\[ValidateSet\('minikube'\)\]" -or
    $setupSource -notmatch '\[string\]\$KubernetesContext\s*=\s*''minikube''') {
    throw 'setup-env.ps1 must allow only and default to the minikube Kubernetes context.'
}

$deploymentPath = Join-Path $PSScriptRoot 'deploy-minikube.ps1'
$deploymentSource = [IO.File]::ReadAllText($deploymentPath)
foreach ($required in @(
    "--profile `$MinikubeProfile --driver docker --cpus=4 --memory=6144 --disk-size=30g",
    '--keep-context=true',
    'farmdirect-${module}:local',
    'farmdirect-frontend:local',
    'minikube image load'
)) {
    if (-not $deploymentSource.Contains($required)) {
        throw "Minikube deployment configuration is missing required setting: $required"
    }
}
if ($deploymentSource -notmatch '(?s)eureka-server.*auth-service.*farmer-service.*consumer-service.*product-service.*order-service.*api-gateway.*frontend') {
    throw 'Application deployment order must proceed from Eureka through Frontend.'
}

$appsManifest = [IO.File]::ReadAllText((Join-Path $root 'k8s/apps.yaml'))
if ($appsManifest -notmatch '(?m)^\s*imagePullPolicy:\s*Never\s*$') {
    throw 'Application manifests must use imagePullPolicy: Never for local Minikube images.'
}

$expectedImages = @(
    'farmdirect-eureka-server:local', 'farmdirect-auth-service:local',
    'farmdirect-farmer-service:local', 'farmdirect-consumer-service:local',
    'farmdirect-product-service:local', 'farmdirect-order-service:local',
    'farmdirect-api-gateway:local', 'farmdirect-frontend:local'
) | Sort-Object
$actualImages = [regex]::Matches($appsManifest, '(?m)^\s*image:\s*(\S+)\s*$') |
    ForEach-Object { $_.Groups[1].Value } | Sort-Object
if (Compare-Object $expectedImages $actualImages) {
    throw "Application image names differ from the eight expected local image tags."
}

$startSource = [IO.File]::ReadAllText((Join-Path $root 'start.ps1'))
if ($startSource -match '(?im)(?:&\s*)?kubectl\s+--context\s+minikube\s+(?:apply|create|delete|patch|replace|scale)\b') {
    throw 'start.ps1 must not mutate Kubernetes resources; deployment belongs to deploy-minikube.ps1.'
}

Write-Output "PASS: parsed $($scriptPaths.Count) PowerShell scripts."
Write-Output 'PASS: kubectl invocations are explicitly bound to Minikube (or the Minikube-only setup parameter).'
Write-Output 'PASS: setup-env rejects non-Minikube contexts; start.ps1 cannot deploy.'
Write-Output 'PASS: Minikube resource settings, deployment order, and all eight local image references match.'
