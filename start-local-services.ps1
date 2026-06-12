$ErrorActionPreference = "Stop"

$root = "D:\MSS_PROJECT\MSS301-MovieRecomendSystem"

$services = @(
    @{
        Name = "discovery-server"
        Port = 8761
        Workdir = Join-Path $root "discovery-server"
        Log = "discovery-server.log"
    },
    @{
        Name = "api-gateway"
        Port = 8080
        Workdir = Join-Path $root "api-gateway"
        Log = "gateway.log"
    },
    @{
        Name = "core-service"
        Port = 8081
        Workdir = Join-Path $root "core-service"
        Log = "core-service.log"
    },
    @{
        Name = "iam-service"
        Port = 8082
        Workdir = Join-Path $root "iam-service"
        Log = "iam-service.log"
    }
)

function Test-PortListening {
    param([int]$Port)

    $conn = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue | Select-Object -First 1
    return $null -ne $conn
}

foreach ($service in $services) {
    if (Test-PortListening -Port $service.Port) {
        Write-Host "$($service.Name) is already listening on port $($service.Port)"
        continue
    }

    $command = "mvn spring-boot:run *> $($service.Log)"
    Start-Process -FilePath "powershell" `
        -ArgumentList "-NoProfile", "-ExecutionPolicy", "Bypass", "-Command", $command `
        -WorkingDirectory $service.Workdir `
        -WindowStyle Hidden

    Write-Host "Starting $($service.Name) on port $($service.Port)..."
    Start-Sleep -Seconds 8
}

Write-Host "Done. Active listeners:"
Get-NetTCPConnection -LocalPort 8761,8080,8081,8082 -State Listen -ErrorAction SilentlyContinue |
    Select-Object LocalPort, OwningProcess |
    Sort-Object LocalPort
