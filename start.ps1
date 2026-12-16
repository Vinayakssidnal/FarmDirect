[CmdletBinding()]
param(
    [switch]$Build,
    [switch]$Status,
    [switch]$Logs
)

$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$selectedModes = @()
if ($Build) { $selectedModes += 'Build' }
if ($Status) { $selectedModes += 'Status' }
if ($Logs) { $selectedModes += 'Logs' }
if ($selectedModes.Count -gt 1) {
    throw 'Choose only one of -Build, -Status or -Logs.'
}

foreach ($command in @('docker', 'kubectl')) {
    if (-not (Get-Command $command -ErrorAction SilentlyContinue)) {
        throw "Required command not found: $command"
    }
}

if ($Status -or $Logs) {
    if (-not (Get-Command minikube -ErrorAction SilentlyContinue)) {
        throw 'Required command not found: minikube'
    }
    & kubectl --context minikube get namespace farmdirect -o name 2>$null
    if ($LASTEXITCODE -ne 0) {
        throw "The Minikube context or farmdirect namespace is unavailable. Run .\scripts\deploy-minikube.ps1."
    }
    if ($Status) {
        & kubectl --context minikube get nodes
        & kubectl --context minikube get deployments,pods,services,pvc -n farmdirect
        if ($LASTEXITCODE -ne 0) { throw 'Could not read Minikube FarmDirect status.' }
        exit 0
    }

    foreach ($deployment in @(
        'api-gateway', 'auth-service', 'farmer-service', 'consumer-service',
        'product-service', 'order-service', 'eureka-server', 'frontend'
    )) {
        Write-Host "`n--- $deployment (last 100 lines) ---"
        & kubectl --context minikube logs "deployment/$deployment" -n farmdirect --tail=100
        if ($LASTEXITCODE -ne 0) { throw "Could not read logs for $deployment." }
    }
    exit 0
}

if (-not $Build) {
    throw 'This script no longer deploys Kubernetes workloads. Use .\scripts\deploy-minikube.ps1 for deployment. Use -Build only to build local Docker images.'
}

& docker info *> $null
if ($LASTEXITCODE -ne 0) {
    throw 'Docker Engine is unavailable; start Docker Desktop, keep Docker Desktop running, and retry.'
}

$modules = @(
    'eureka-server', 'auth-service', 'farmer-service', 'consumer-service',
    'product-service', 'order-service', 'api-gateway'
)
foreach ($module in $modules) {
    Write-Host "Building farmdirect-${module}:local"
    & docker build --build-arg "MODULE=$module" --tag "farmdirect-${module}:local" $root
    if ($LASTEXITCODE -ne 0) { throw "Docker image build failed for $module." }
}

$frontendContext = Join-Path $root 'frontend'
if ([string]::IsNullOrWhiteSpace($env:VITE_API_URL)) {
    & docker build --tag 'farmdirect-frontend:local' $frontendContext
} else {
    & docker build --build-arg "VITE_API_URL=$($env:VITE_API_URL)" --tag 'farmdirect-frontend:local' $frontendContext
}
if ($LASTEXITCODE -ne 0) { throw 'Docker image build failed for frontend.' }

Write-Host 'Built all eight application images locally. No Kubernetes workloads were changed.'
Write-Host 'Deploy or load them with .\scripts\deploy-minikube.ps1.'
