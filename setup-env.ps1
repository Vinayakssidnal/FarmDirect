[CmdletBinding()]
param(
    [switch]$GenerateSecrets,
    [switch]$ConfigureKubernetes,
    [ValidateSet('minikube')]
    [string]$KubernetesContext = 'minikube'
)

$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$envPath = Join-Path $root '.env'
$examplePath = Join-Path $root '.env.example'

if (-not (Test-Path -LiteralPath $examplePath -PathType Leaf)) {
    throw "Environment template not found: $examplePath"
}
if (-not (Test-Path -LiteralPath $envPath -PathType Leaf)) {
    Copy-Item -LiteralPath $examplePath -Destination $envPath
    Write-Host 'Created .env from .env.example. Review it before continuing.'
}

$lines = [System.Collections.Generic.List[string]]::new()
foreach ($line in [System.IO.File]::ReadAllLines($envPath)) { $lines.Add($line) }
$values = @{}
$lineIndexes = @{}
for ($i = 0; $i -lt $lines.Count; $i++) {
    if ($lines[$i] -match '^\s*([A-Za-z_][A-Za-z0-9_]*)=(.*)$') {
        $name = $Matches[1]
        $value = $Matches[2].Trim()
        if ($value.Length -ge 2 -and (($value.StartsWith('"') -and $value.EndsWith('"')) -or ($value.StartsWith("'") -and $value.EndsWith("'")))) {
            $value = $value.Substring(1, $value.Length - 2)
        }
        $values[$name] = $value
        $lineIndexes[$name] = $i
    }
}

$environmentChanged = $false
if (-not $values.ContainsKey('ADMIN_EMAIL') -or [string]::IsNullOrWhiteSpace([string]$values.ADMIN_EMAIL)) {
    if ($lineIndexes.ContainsKey('ADMIN_EMAIL')) {
        $lines[$lineIndexes.ADMIN_EMAIL] = 'ADMIN_EMAIL=admin@example.invalid'
    } else {
        $lineIndexes.ADMIN_EMAIL = $lines.Count
        $lines.Add('ADMIN_EMAIL=admin@example.invalid')
    }
    $values.ADMIN_EMAIL = 'admin@example.invalid'
    $environmentChanged = $true
}

if ($GenerateSecrets) {
    $generatedNames = @(
        'JWT_SECRET', 'ADMIN_PASSWORD', 'INTERNAL_SERVICE_KEY', 'AUTH_DB_PASSWORD',
        'POSTGRES_PASSWORD', 'ORDER_DB_PASSWORD', 'RABBITMQ_PASSWORD'
    )
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try {
        foreach ($name in $generatedNames) {
            $current = [string]$values[$name]
            if ([string]::IsNullOrWhiteSpace($current) -or $current -match '^(REPLACE|CHANGE_ME|GENERATE_)') {
                $bytes = New-Object byte[] 32
                $rng.GetBytes($bytes)
                $generated = [Convert]::ToBase64String($bytes)
                [Array]::Clear($bytes, 0, $bytes.Length)
                if ($lineIndexes.ContainsKey($name)) {
                    $lines[$lineIndexes[$name]] = "$name=$generated"
                } else {
                    $lineIndexes[$name] = $lines.Count
                    $lines.Add("$name=$generated")
                }
                $values[$name] = $generated
            }
        }
    } finally {
        $rng.Dispose()
    }
    [System.IO.File]::WriteAllText(
        $envPath,
        (($lines -join "`r`n") + "`r`n"),
        [System.Text.UTF8Encoding]::new($false)
    )
    Write-Host 'Generated missing placeholder secrets and saved them to .env; existing values were preserved.'
} elseif ($environmentChanged) {
    [System.IO.File]::WriteAllText(
        $envPath,
        (($lines -join "`r`n") + "`r`n"),
        [System.Text.UTF8Encoding]::new($false)
    )
    Write-Host 'Added the missing non-secret ADMIN_EMAIL setting to .env.'
}

$requiredNames = @(
    'JWT_SECRET', 'ADMIN_EMAIL', 'ADMIN_PASSWORD', 'INTERNAL_SERVICE_KEY',
    'POSTGRES_PASSWORD', 'ORDER_DB_PASSWORD', 'RABBITMQ_USER', 'RABBITMQ_PASSWORD'
)
if (-not $ConfigureKubernetes) { $requiredNames += 'AUTH_DB_PASSWORD' }
$missing = @($requiredNames | Where-Object {
    -not $values.ContainsKey($_) -or [string]::IsNullOrWhiteSpace([string]$values[$_]) -or
    [string]$values[$_] -match '^(REPLACE|CHANGE_ME|GENERATE_)'
})
if ($missing.Count -gt 0) {
    Write-Host ("Still needs configuration (names only): " + ($missing -join ', '))
    Write-Host 'Edit .env in VS Code, or run .\setup-env.ps1 -GenerateSecrets to fill generated-secret placeholders.'
    throw 'Required environment values are incomplete; Kubernetes resources were not changed.'
}

try {
    $jwtBytes = [Convert]::FromBase64String([string]$values.JWT_SECRET)
} catch {
    throw 'JWT_SECRET must be Base64 that decodes to at least 32 random bytes.'
}
if ($jwtBytes.Length -lt 32) { throw 'JWT_SECRET must decode to at least 32 bytes.' }
[Array]::Clear($jwtBytes, 0, $jwtBytes.Length)
if ([System.Text.Encoding]::UTF8.GetByteCount([string]$values.INTERNAL_SERVICE_KEY) -lt 32) {
    throw 'INTERNAL_SERVICE_KEY must contain at least 32 UTF-8 bytes.'
}
Write-Host 'Required .env variables are present and secret formats are valid. Secret values were not displayed.'

if (-not $ConfigureKubernetes) {
    Write-Host "To configure the Minikube context without deploying workloads, run: .\setup-env.ps1 -ConfigureKubernetes -KubernetesContext minikube"
    return
}

if (-not (Get-Command kubectl -ErrorAction SilentlyContinue)) { throw 'kubectl was not found on PATH.' }
$null = & kubectl --context $KubernetesContext get --raw=/version 2>$null
if ($LASTEXITCODE -ne 0) { throw "Kubernetes context '$KubernetesContext' is unavailable; no resources were changed." }
Write-Host "Using Kubernetes context '$KubernetesContext'."

$secretNamespace = 'farmdirect'
$secretName = 'farmdirect-secrets'
$expectedSecretValues = @{
    ADMIN_EMAIL = [string]$values.ADMIN_EMAIL
    ADMIN_PASSWORD = [string]$values.ADMIN_PASSWORD
    POSTGRES_PASSWORD = [string]$values.POSTGRES_PASSWORD
    ORDER_DB_PASSWORD = [string]$values.ORDER_DB_PASSWORD
    RABBITMQ_USER = [string]$values.RABBITMQ_USER
    RABBITMQ_PASSWORD = [string]$values.RABBITMQ_PASSWORD
    JWT_SECRET = [string]$values.JWT_SECRET
    INTERNAL_SERVICE_KEY = [string]$values.INTERNAL_SERVICE_KEY
}
$namespaceJson = & kubectl --context $KubernetesContext get namespace $secretNamespace -o name --ignore-not-found 2>$null
if ($LASTEXITCODE -ne 0) { throw 'Could not inspect the FarmDirect namespace.' }
$existingJson = ''
if (-not [string]::IsNullOrWhiteSpace(($namespaceJson -join ''))) {
    $existingJson = & kubectl --context $KubernetesContext get secret $secretName -n $secretNamespace -o json --ignore-not-found 2>$null
    if ($LASTEXITCODE -ne 0) { throw 'Could not inspect the existing Kubernetes Secret.' }
}
$createSecret = [string]::IsNullOrWhiteSpace(($existingJson -join ''))

if (-not $createSecret) {
    try {
        $existingSecret = ($existingJson -join "`n") | ConvertFrom-Json -ErrorAction Stop
    } catch {
        throw 'Could not safely parse the existing Kubernetes Secret; it was not changed.'
    }
    $mismatched = [System.Collections.Generic.List[string]]::new()
    foreach ($name in $expectedSecretValues.Keys) {
        $encoded = $existingSecret.data.$name
        if (-not $encoded) {
            $mismatched.Add($name)
            continue
        }
        try {
            $decoded = [Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($encoded))
        } catch {
            $mismatched.Add($name)
            continue
        }
        if ($decoded -cne $expectedSecretValues[$name]) { $mismatched.Add($name) }
    }
    if ($mismatched.Count -gt 0) {
        throw ("Existing Kubernetes Secret differs from .env for keys: " + ($mismatched -join ', ') +
            '. It was not changed. Resolve credential rotation deliberately before deploying.')
    }
}

& kubectl --context $KubernetesContext apply -f (Join-Path $root 'k8s/namespace.yaml')
if ($LASTEXITCODE -ne 0) { throw 'Could not ensure the farmdirect namespace exists.' }
& kubectl --context $KubernetesContext apply -f (Join-Path $root 'k8s/configmaps/services.yaml')
if ($LASTEXITCODE -ne 0) { throw 'Could not apply the non-secret FarmDirect ConfigMap.' }

if ($createSecret) {
    $secretData = @{}
    foreach ($name in $expectedSecretValues.Keys) {
        $secretData[$name] = [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($expectedSecretValues[$name]))
    }
    $manifest = @{
        apiVersion = 'v1'
        kind = 'Secret'
        metadata = @{ name = $secretName; namespace = $secretNamespace }
        type = 'Opaque'
        data = $secretData
    } | ConvertTo-Json -Depth 6 -Compress
    $manifest | & kubectl --context $KubernetesContext apply -f - 2>$null
    if ($LASTEXITCODE -ne 0) { throw 'Could not create the Kubernetes Secret; kubectl details were suppressed to avoid exposing secret data.' }
    Write-Host 'Created Kubernetes Secret farmdirect-secrets; secret values were not displayed.'
} else {
    Write-Host 'Existing Kubernetes Secret matches .env; it was left unchanged.'
}

Write-Host 'Environment resources are configured. Application workloads were not deployed.'
