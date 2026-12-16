[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot

$MinikubeProfile = 'minikube'
$MinikubeContext = 'minikube'

foreach ($command in @('minikube', 'kubectl', 'docker')) {
    if (-not (Get-Command $command -ErrorAction SilentlyContinue)) {
        throw "Required command not found: $command"
    }
}

& docker info *> $null
if ($LASTEXITCODE -ne 0) { throw 'Docker Engine is unavailable; start Docker Desktop before deploying.' }

if ([System.Runtime.InteropServices.RuntimeInformation]::IsOSPlatform([System.Runtime.InteropServices.OSPlatform]::Windows)) {
    $physicalMemoryBytes = [uint64](Get-CimInstance -ClassName Win32_ComputerSystem).TotalPhysicalMemory
} elseif (Test-Path -LiteralPath '/proc/meminfo') {
    $memoryLine = Get-Content -LiteralPath '/proc/meminfo' | Where-Object { $_ -match '^MemTotal:' } | Select-Object -First 1
    if ($memoryLine -notmatch '^MemTotal:\s+(\d+)\s+kB$') { throw 'Could not determine host memory from /proc/meminfo.' }
    $physicalMemoryBytes = [uint64]$Matches[1] * 1KB
} elseif (Get-Command sysctl -ErrorAction SilentlyContinue) {
    $memoryOutput = (& sysctl -n hw.memsize 2>$null | Select-Object -First 1)
    if ($LASTEXITCODE -ne 0 -or $memoryOutput -notmatch '^\d+$') { throw 'Could not determine host memory with sysctl.' }
    $physicalMemoryBytes = [uint64]$memoryOutput
} else {
    throw 'Could not determine host memory on this platform.'
}
if ([uint64]$physicalMemoryBytes -lt 8GB) {
    throw 'Host memory is below the 8 GiB minimum required for the Minikube lab profile.'
}
$dockerMemoryBytes = [uint64]0
$dockerMemoryOutput = (& docker info --format '{{.MemTotal}}' 2>$null | Select-Object -First 1)
if (-not [string]::IsNullOrWhiteSpace($dockerMemoryOutput)) {
    [void][uint64]::TryParse($dockerMemoryOutput.Trim(), [ref]$dockerMemoryBytes)
}
if ($dockerMemoryBytes -gt 0 -and $dockerMemoryBytes -lt 6GB) {
    throw 'Docker reports less than 6 GiB memory available; configure Docker Desktop before deploying.'
}

$prevErrorAction = $ErrorActionPreference
$ErrorActionPreference = 'Continue'
$minikubeStatus = (& minikube status --profile $MinikubeProfile 2>&1 | Out-String)
$minikubeExitCode = $LASTEXITCODE
$ErrorActionPreference = $prevErrorAction
$minikubeRunning = $minikubeExitCode -eq 0 -and
    $minikubeStatus -match '(?im)^kubelet:\s+Running\s*$' -and
    $minikubeStatus -match '(?im)^apiserver:\s+Running\s*$'
if (-not $minikubeRunning) {
    Write-Host "Starting the existing Minikube profile '$MinikubeProfile' with the required resource settings."
    & minikube start --profile $MinikubeProfile --driver docker --cpus=4 --memory=6144 --disk-size=30g --keep-context=true
    if ($LASTEXITCODE -ne 0) { throw 'Minikube could not be started with the required profile settings.' }
} else {
    Write-Host "Minikube profile '$MinikubeProfile' is already running."
}

function Invoke-Kubectl {
    param([Parameter(ValueFromRemainingArguments = $true)][string[]]$KubectlArgs)
    & kubectl --context minikube @KubectlArgs
    if ($LASTEXITCODE -ne 0) {
        throw "kubectl --context minikube $($KubectlArgs -join ' ') failed with exit code $LASTEXITCODE."
    }
}

function Apply-ApplicationDeployments {
    $manifestPath = Join-Path $root 'k8s/apps.yaml'
    $documents = [System.Text.RegularExpressions.Regex]::Split(
        [System.IO.File]::ReadAllText($manifestPath),
        '(?m)^---\s*$'
    )
    $resources = @{}
    foreach ($document in $documents) {
        $metadata = [System.Text.RegularExpressions.Regex]::Match(
            $document,
            '(?m)^metadata:\s*\{\s*name:\s*([A-Za-z0-9-]+),\s*namespace:\s*farmdirect\s*\}'
        )
        if (-not $metadata.Success) { continue }
        $name = $metadata.Groups[1].Value
        $kindMatch = [System.Text.RegularExpressions.Regex]::Match($document, '(?m)^kind:\s*(\S+)')
        if (-not $kindMatch.Success -or $kindMatch.Groups[1].Value -notin @('Deployment', 'Service')) { continue }
        $kind = $kindMatch.Groups[1].Value
        if (-not $resources.ContainsKey($name)) { $resources[$name] = @{} }
        $resources[$name][$kind] = $document.Trim()
    }

    foreach ($deployment in @(
        'eureka-server', 'auth-service', 'farmer-service', 'consumer-service',
        'product-service', 'order-service', 'api-gateway', 'frontend'
    )) {
        if (-not $resources.ContainsKey($deployment) -or
            -not $resources[$deployment].ContainsKey('Deployment') -or
            -not $resources[$deployment].ContainsKey('Service')) {
            throw "Could not find both Deployment and Service for '$deployment' in k8s/apps.yaml."
        }
        foreach ($kind in @('Deployment', 'Service')) {
            Write-Host "Applying $kind/$deployment"
            $resources[$deployment][$kind] | & kubectl --context minikube apply -f -
            if ($LASTEXITCODE -ne 0) { throw "Could not apply $kind/$deployment." }
        }
        Invoke-Kubectl rollout status "deployment/$deployment" -n farmdirect --timeout=360s
    }
}

& kubectl --context minikube wait --for=condition=Ready node --all --timeout=180s
if ($LASTEXITCODE -ne 0) { throw 'The Minikube node did not become Ready.' }

$selectedConfigJson = & kubectl --context minikube config view --minify -o json 2>$null
if ($LASTEXITCODE -ne 0) { throw "Could not verify the '$MinikubeContext' Kubernetes context." }
$selectedConfig = ($selectedConfigJson -join "`n") | ConvertFrom-Json
if ($selectedConfig.contexts.Count -ne 1 -or
    $selectedConfig.contexts[0].name -ne $MinikubeContext -or
    $selectedConfig.contexts[0].context.cluster -ne $MinikubeProfile) {
    throw "Context isolation check failed; expected the Minikube context and '$MinikubeProfile' cluster."
}
$nodesJson = & kubectl --context minikube get nodes -o json 2>$null
if ($LASTEXITCODE -ne 0) { throw 'Could not inspect Minikube nodes.' }
$nodes = (($nodesJson -join "`n") | ConvertFrom-Json).items
$minikubeNode = $nodes | Where-Object { $_.metadata.name -eq $MinikubeProfile } | Select-Object -First 1
$nodeReady = $minikubeNode.status.conditions | Where-Object { $_.type -eq 'Ready' -and $_.status -eq 'True' }
if (-not $minikubeNode -or -not $nodeReady) {
    throw "The '$MinikubeProfile' node is not Ready; no FarmDirect workloads were applied."
}
Write-Host "Verified Kubernetes context '$MinikubeContext' and Ready node '$($minikubeNode.metadata.name)'."

& (Join-Path $root 'setup-env.ps1') -GenerateSecrets
& (Join-Path $root 'setup-env.ps1') -ConfigureKubernetes -KubernetesContext minikube

$modules = @(
    'eureka-server', 'auth-service', 'farmer-service', 'consumer-service',
    'product-service', 'order-service', 'api-gateway'
)
$images = [System.Collections.Generic.List[string]]::new()
foreach ($module in $modules) {
    $image = "farmdirect-${module}:local"
    Write-Host "Building $image"
    & docker build --build-arg "MODULE=$module" --tag $image $root
    if ($LASTEXITCODE -ne 0) { throw "Docker image build failed for $module." }
    $images.Add($image)
}

$frontendContext = Join-Path $root 'frontend'
if ([string]::IsNullOrWhiteSpace($env:VITE_API_URL)) {
    & docker build --tag 'farmdirect-frontend:local' $frontendContext
} else {
    & docker build --build-arg "VITE_API_URL=$($env:VITE_API_URL)" --tag 'farmdirect-frontend:local' $frontendContext
}
if ($LASTEXITCODE -ne 0) { throw 'Docker image build failed for frontend.' }
$images.Add('farmdirect-frontend:local')

# Preload infrastructure images as well as application images. This avoids
# long Kubernetes registry pulls on fresh Minikube profiles and makes the
# deployment independent of the node's registry connectivity once images are
# available in the local Docker engine.
$infrastructureImages = @(
    'postgres:16', 'mongo:7', 'mysql:8.4', 'rabbitmq:3.13-management-alpine'
)
foreach ($image in $infrastructureImages) {
    & docker image inspect $image *> $null
    if ($LASTEXITCODE -ne 0) {
        Write-Host "Pulling infrastructure image $image"
        & docker pull $image
        if ($LASTEXITCODE -ne 0) { throw "Could not pull infrastructure image $image." }
    }
    $images.Add($image)
}

foreach ($image in $images) {
    Write-Host "Loading $image into Minikube"
    $archivePath = Join-Path ([System.IO.Path]::GetTempPath()) ("farmdirect-" + [guid]::NewGuid().ToString('N') + '.tar')
    try {
        & docker save --output $archivePath $image
        if ($LASTEXITCODE -ne 0) { throw "Could not export $image for Minikube." }
        & minikube --profile minikube image load --overwrite=true $archivePath
        if ($LASTEXITCODE -ne 0) { throw "Could not load $image into Minikube." }
    } finally {
        if (Test-Path -LiteralPath $archivePath) {
            Remove-Item -LiteralPath $archivePath -Force
        }
    }
}

Invoke-Kubectl apply -f (Join-Path $root 'k8s/databases/storage.yaml')
Invoke-Kubectl apply -f (Join-Path $root 'k8s/databases/postgres.yaml')
foreach ($claim in @('postgres-data', 'mongo-data', 'mysql-data')) {
    Invoke-Kubectl wait "--for=jsonpath={.status.phase}=Bound" "pvc/$claim" -n farmdirect --timeout=180s
}
foreach ($deployment in @('postgres', 'mongodb', 'mysql')) {
    Invoke-Kubectl rollout status "deployment/$deployment" -n farmdirect --timeout=360s
}
foreach ($database in @('consumer_db', 'auth_db')) {
    $databaseExists = & kubectl --context minikube exec deployment/postgres -n farmdirect -- psql -U postgres -d postgres -tAc "SELECT 1 FROM pg_database WHERE datname = '$database'"
    if ($LASTEXITCODE -ne 0) { throw "Could not check PostgreSQL database '$database'." }
    if (($databaseExists -join '').Trim() -ne '1') {
        Write-Host "Creating missing PostgreSQL database $database without changing existing databases."
        Invoke-Kubectl exec deployment/postgres -n farmdirect -- createdb -U postgres $database
    }
}

Invoke-Kubectl apply -f (Join-Path $root 'k8s/messaging/rabbitmq.yaml')
Invoke-Kubectl rollout status deployment/rabbitmq -n farmdirect --timeout=360s

Apply-ApplicationDeployments
Invoke-Kubectl get nodes
Invoke-Kubectl get 'deployments,pods,services,pvc,endpoints' -n farmdirect

Write-Host ''
Write-Host 'Minikube deployment is ready for manual verification.'
Write-Host 'In separate terminals, run:'
Write-Host '  kubectl --context minikube -n farmdirect port-forward service/frontend 30081:80'
Write-Host '  kubectl --context minikube -n farmdirect port-forward service/api-gateway 30080:8080'
Write-Host 'Frontend: http://localhost:30081'
Write-Host 'API Gateway: http://localhost:30080'
