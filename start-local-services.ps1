$ErrorActionPreference = "Stop"

# Resolve from this script instead of relying on a developer-specific absolute path.
$projectRoot = $PSScriptRoot

function Test-PortListening {
    param([int]$Port)

    $connection = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue |
        Select-Object -First 1
    return $null -ne $connection
}

function Wait-PortListening {
    param(
        [int]$Port,
        [int]$TimeoutSeconds = 60
    )

    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    while ((Get-Date) -lt $deadline) {
        if (Test-PortListening -Port $Port) {
            return $true
        }
        Start-Sleep -Seconds 1
    }
    return $false
}

function Import-DotEnv {
    param([string]$Path)

    if (-not (Test-Path -LiteralPath $Path)) {
        return
    }
    foreach ($line in Get-Content -LiteralPath $Path) {
        $trimmed = $line.Trim()
        if (-not $trimmed -or $trimmed.StartsWith("#") -or -not $trimmed.Contains("=")) {
            continue
        }
        $parts = $trimmed.Split("=", 2)
        [Environment]::SetEnvironmentVariable($parts[0].Trim(), $parts[1], "Process")
    }
}

Import-DotEnv -Path (Join-Path $projectRoot ".env")

# Docker-host names from production compose are not valid for Java apps run on Windows.
[Environment]::SetEnvironmentVariable("EUREKA_SERVER_URL", "http://localhost:8761/eureka", "Process")
[Environment]::SetEnvironmentVariable("EUREKA_CLIENT_SERVICE_URL_DEFAULTZONE", "http://localhost:8761/eureka/", "Process")
[Environment]::SetEnvironmentVariable("SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_JWK_SET_URI", "http://localhost:8082/realms/lauphim-realm/protocol/openid-connect/certs", "Process")

Push-Location $projectRoot
try {
    # Infrastructure used by locally-run Java services.
    docker compose -f docker-compose.infra.yml up -d
    docker compose up -d meilisearch recommendation-service
} finally {
    Pop-Location
}

if (-not (Wait-PortListening -Port 8000 -TimeoutSeconds 60)) {
    throw "recommendation-service did not become ready on port 8000. Run: docker logs recommendation-service"
}

$services = @(
    @{
        Name = "discovery-server"
        Port = 8761
        Workdir = Join-Path $projectRoot "discovery-server"
        Log = "discovery-server.log"
    },
    @{
        Name = "api-gateway"
        Port = 8080
        Workdir = Join-Path $projectRoot "api-gateway"
        Log = "gateway.log"
    },
    @{
        Name = "core-service"
        Port = 8081
        Workdir = Join-Path $projectRoot "core-service"
        Log = "core-service.log"
    },
    @{
        Name = "identity-service"
        Port = 8083
        Workdir = Join-Path $projectRoot "identity-service"
        Log = "identity-service.log"
    }
)

foreach ($service in $services) {
    if (Test-PortListening -Port $service.Port) {
        Write-Host "$($service.Name) is already listening on port $($service.Port)"
        continue
    }

    $logPath = Join-Path $service.Workdir $service.Log
    $command = "mvn spring-boot:run *> '$logPath'"
    Start-Process -FilePath "powershell" `
        -ArgumentList "-NoProfile", "-ExecutionPolicy", "Bypass", "-Command", $command `
        -WorkingDirectory $service.Workdir `
        -WindowStyle Hidden

    Write-Host "Starting $($service.Name) on port $($service.Port)..."
    if (-not (Wait-PortListening -Port $service.Port -TimeoutSeconds 60)) {
        throw "$($service.Name) did not become ready on port $($service.Port). Check $logPath"
    }
}

Write-Host "Done. Active listeners:"
Get-NetTCPConnection -LocalPort 8000, 8761, 8080, 8081, 8082, 8083 -State Listen -ErrorAction SilentlyContinue |
    Select-Object LocalPort, OwningProcess |
    Sort-Object LocalPort
