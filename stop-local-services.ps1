$projectRoot = $PSScriptRoot
$ports = 8761, 8080, 8081, 8083

foreach ($port in $ports) {
    $connections = Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue
    foreach ($connection in $connections) {
        try {
            Stop-Process -Id $connection.OwningProcess -Force -ErrorAction Stop
            Write-Host "Stopped process $($connection.OwningProcess) on port $port"
        } catch {
            Write-Warning "Failed to stop process $($connection.OwningProcess) on port ${port}: $($_.Exception.Message)"
        }
    }
}

Push-Location $projectRoot
try {
    docker compose stop recommendation-service
} finally {
    Pop-Location
}
