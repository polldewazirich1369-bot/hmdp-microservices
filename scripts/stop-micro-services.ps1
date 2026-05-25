# Stop Nginx, microservice JARs (8081-8085, 9000), and Docker middleware.
param(
    [string]$Root = (Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)),
    [switch]$SkipDocker
)

$ErrorActionPreference = "Continue"
$servicePorts = @(8081, 8082, 8083, 8084, 8085, 9000)

function Stop-PortListener([int]$port) {
    $lines = netstat -ano | Select-String ":$port\s" | Select-String "LISTENING"
    foreach ($line in $lines) {
        $parts = ($line -split '\s+') | Where-Object { $_ -ne '' }
        if ($parts.Count -lt 5) { continue }
        $processId = [int]$parts[-1]
        if ($processId -le 4) { continue }
        try {
            $proc = Get-Process -Id $processId -ErrorAction Stop
            Write-Host "  stop port $port -> PID $processId ($($proc.ProcessName))" -ForegroundColor Yellow
            Stop-Process -Id $processId -Force -ErrorAction Stop
        } catch {
            Write-Host "  skip port $port (PID $processId): $_" -ForegroundColor DarkGray
        }
    }
}

Write-Host "==> stop Nginx" -ForegroundColor Cyan
$nginxExe = Join-Path $Root "nginx-1.18.0\nginx.exe"
if (Test-Path $nginxExe) {
    Push-Location (Split-Path $nginxExe)
    & .\nginx.exe -s quit 2>$null
    Start-Sleep -Seconds 1
    Get-Process -Name nginx -ErrorAction SilentlyContinue | Stop-Process -Force -ErrorAction SilentlyContinue
    Pop-Location
    Write-Host "  OK Nginx stopped" -ForegroundColor Green
} else {
    Write-Host "  skip (nginx.exe not found)" -ForegroundColor DarkGray
}

Write-Host "==> stop microservices (ports $($servicePorts -join ', '))" -ForegroundColor Cyan
foreach ($p in $servicePorts) {
    Stop-PortListener $p
}

if (-not $SkipDocker) {
    Write-Host "==> docker compose down" -ForegroundColor Cyan
    Push-Location $Root
    docker compose -f docker-compose.micro.yml down
    Pop-Location
    Write-Host "  OK Docker middleware stopped" -ForegroundColor Green
} else {
    Write-Host "==> skip Docker (-SkipDocker)" -ForegroundColor DarkGray
}

Write-Host "All microservice processes stopped" -ForegroundColor Green
