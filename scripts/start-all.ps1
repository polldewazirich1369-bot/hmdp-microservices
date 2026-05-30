# One-click startup: Docker infra + optional build + microservices + Nginx frontend.
# Usage: powershell -ExecutionPolicy Bypass -File scripts/start-all.ps1
param(
    [switch]$SkipDocker,
    [switch]$SkipBuild,
    [switch]$SkipNginx,
    [switch]$Restart,
    [int]$HealthTimeoutSec = 180,
    [int]$InfraWaitSec = 120
)

$ErrorActionPreference = "Stop"
if (Get-Variable -Name PSNativeCommandUseErrorActionPreference -ErrorAction SilentlyContinue) {
    $PSNativeCommandUseErrorActionPreference = $false
}
$ScriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$Root = Split-Path -Parent $ScriptDir
Set-Location $Root

. (Join-Path $ScriptDir "lib\gateway-http.ps1")

$serviceJars = @(
    "hmdp-user-service\target\hmdp-user-service-1.0.0-SNAPSHOT.jar",
    "hmdp-shop-service\target\hmdp-shop-service-1.0.0-SNAPSHOT.jar",
    "hmdp-voucher-service\target\hmdp-voucher-service-1.0.0-SNAPSHOT.jar",
    "hmdp-social-service\target\hmdp-social-service-1.0.0-SNAPSHOT.jar",
    "hmdp-search-service\target\hmdp-search-service-1.0.0-SNAPSHOT.jar",
    "hmdp-gateway\target\hmdp-gateway-1.0.0-SNAPSHOT.jar"
)

function Write-Step($msg) {
    Write-Host ""
    Write-Host "==> $msg" -ForegroundColor Cyan
}

function Test-PortOpen([int]$port, [int]$timeoutSec = 2) {
    $tcp = $null
    try {
        $tcp = New-Object System.Net.Sockets.TcpClient
        $iar = $tcp.BeginConnect("127.0.0.1", $port, $null, $null)
        if (-not $iar.AsyncWaitHandle.WaitOne($timeoutSec * 1000, $false)) { return $false }
        $tcp.EndConnect($iar)
        return $true
    } catch {
        return $false
    } finally {
        if ($null -ne $tcp) { $tcp.Close() }
    }
}

function Wait-Port([int]$port, [string]$label, [int]$maxSec) {
    $deadline = (Get-Date).AddSeconds($maxSec)
    while ((Get-Date) -lt $deadline) {
        if (Test-PortOpen $port) {
            Write-Host "  OK $label port $port" -ForegroundColor Green
            return
        }
        Start-Sleep -Seconds 3
    }
    throw "$label port $port not open within ${maxSec}s"
}

function Wait-MySql([int]$maxSec) {
    $deadline = (Get-Date).AddSeconds($maxSec)
    while ((Get-Date) -lt $deadline) {
        cmd /c "docker exec hmdp-mysql-micro mysqladmin ping -h127.0.0.1 -uroot -proot 2>nul" | Out-Null
        if ($LASTEXITCODE -eq 0) {
            Write-Host "  OK MySQL accepting connections" -ForegroundColor Green
            return
        }
        Start-Sleep -Seconds 3
    }
    throw "MySQL not ready within ${maxSec}s"
}

function Test-JarsPresent {
    foreach ($jar in $serviceJars) {
        if (-not (Test-Path (Join-Path $Root $jar))) { return $false }
    }
    return $true
}

function Invoke-MavenBuild([int]$timeoutSec = 900) {
    Write-Host "  building micro modules (timeout ${timeoutSec}s)..."
    $deadline = (Get-Date).AddSeconds($timeoutSec)
    $proc = Start-Process -FilePath "mvn" -ArgumentList @(
        "-q", "package", "-DskipTests",
        "-pl", "hmdp-common,hmdp-api,hmdp-user-service,hmdp-shop-service,hmdp-voucher-service,hmdp-social-service,hmdp-search-service,hmdp-gateway",
        "-am"
    ) -NoNewWindow -PassThru -WorkingDirectory $Root
    while (-not $proc.HasExited) {
        if ((Get-Date) -gt $deadline) {
            try { $proc.Kill() } catch {}
            throw "mvn package timeout (${timeoutSec}s)"
        }
        Start-Sleep -Seconds 5
    }
    if ($proc.ExitCode -ne 0) { throw "mvn package failed (exit $($proc.ExitCode))" }
    Write-Host "  BUILD SUCCESS" -ForegroundColor Green
}

function Start-NginxIfDown {
    if (Test-PortOpen 8080) {
        Write-Host "  skip start Nginx (port 8080 already listening)" -ForegroundColor DarkGray
        return
    }
    $nginxExe = Join-Path $Root "nginx-1.18.0\nginx.exe"
    if (-not (Test-Path $nginxExe)) { throw "nginx.exe not found: $nginxExe" }
    $nginxDir = Split-Path $nginxExe
    Start-Process -FilePath $nginxExe -WorkingDirectory $nginxDir -WindowStyle Hidden | Out-Null
    $deadline = (Get-Date).AddSeconds(30)
    while ((Get-Date) -lt $deadline) {
        if (Test-PortOpen 8080) {
            Write-Host "  OK Nginx listening on 8080" -ForegroundColor Green
            return
        }
        Start-Sleep -Seconds 2
    }
    throw "Nginx failed to start on port 8080 within 30s"
}

if ($Restart) {
    Write-Step "restart: stop Java + Nginx (keep Docker)"
    & (Join-Path $ScriptDir "stop-micro-services.ps1") -SkipDocker -Root $Root
}

if (-not $SkipDocker) {
    Write-Step "Docker infrastructure"
    docker info *> $null
    if ($LASTEXITCODE -ne 0) { throw "Docker Desktop is not running" }
    & docker compose -f docker-compose.micro.yml up -d
    if ($LASTEXITCODE -ne 0) { throw "docker compose up failed (exit $LASTEXITCODE)" }
    foreach ($p in @(8848, 3307, 16379, 9876)) {
        Wait-Port $p "infra" $InfraWaitSec
    }
    Wait-MySql $InfraWaitSec
} else {
    Write-Step "Docker infrastructure (skipped)"
    foreach ($p in @(8848, 3307, 16379, 9876)) {
        if (-not (Test-PortOpen $p)) { throw "port $p closed; remove -SkipDocker or start Docker" }
    }
}

$needBuild = -not (Test-JarsPresent)
if ($needBuild -and -not $SkipBuild) {
    Write-Step "Maven package (JARs missing)"
    Invoke-MavenBuild 900
} elseif ($needBuild -and $SkipBuild) {
    throw "JARs missing but -SkipBuild set; run mvn package first"
} else {
    Write-Step "Maven package (skipped, JARs present)"
}

Write-Step "Microservices + Gateway"
& (Join-Path $ScriptDir "start-micro-services.ps1") -HealthTimeoutSec $HealthTimeoutSec -Root $Root

if (-not $SkipNginx) {
    Write-Step "Nginx frontend"
    Start-NginxIfDown
} else {
    Write-Step "Nginx frontend (skipped)"
}

Write-Step "Quick smoke check"
$r = Invoke-GatewayApi -BaseUrl "http://127.0.0.1:9000" -Path "/shop-type/list" -TimeoutSec 15
if (-not $r.success) { throw "Gateway smoke failed: /shop-type/list" }
Write-Host "  OK GET /shop-type/list" -ForegroundColor Green

Write-Host ""
Write-Host "========================================" -ForegroundColor Green
Write-Host "  life-platform started successfully" -ForegroundColor Green
Write-Host "========================================" -ForegroundColor Green
Write-Host "  Frontend : http://localhost:8080"
Write-Host "  API      : http://localhost:8080/api"
Write-Host "  Gateway  : http://localhost:9000"
Write-Host ""
Write-Host "  Test user     : 13456789011 / 123456"
Write-Host "  Test merchant : 13838411438 / 123456"
Write-Host ""
Write-Host "  Stop: powershell -ExecutionPolicy Bypass -File scripts/stop-micro-services.ps1"
