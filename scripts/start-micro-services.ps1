# Start microservices + gateway if ports are down. Each wait step has a timeout.
param(
    [int]$HealthTimeoutSec = 120,
    [string]$Root = (Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path))
)

$ErrorActionPreference = "Stop"
$LogDir = Join-Path $Root "logs\micro"
New-Item -ItemType Directory -Force -Path $LogDir | Out-Null
. (Join-Path (Split-Path -Parent $MyInvocation.MyCommand.Path) "lib\gateway-http.ps1")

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

function Wait-Nacos([int]$maxSec = 90) {
    $deadline = (Get-Date).AddSeconds($maxSec)
    while ((Get-Date) -lt $deadline) {
        try {
            $r = Invoke-WebRequest -Uri "http://127.0.0.1:8848/nacos/" -UseBasicParsing -TimeoutSec 3
            if ($r.StatusCode -eq 200) { Write-Host "  OK Nacos 8848" -ForegroundColor Green; return }
        } catch {}
        Start-Sleep -Seconds 3
    }
    throw "Nacos 8848 not ready within ${maxSec}s"
}

function Test-ServletHealthReady([int]$port, [int]$timeoutSec = 5) {
    $outFile = $null
    try {
        $outFile = [System.IO.Path]::GetTempFileName()
        $code = curl.exe -s -S --max-time $timeoutSec -o $outFile -w "%{http_code}" "http://127.0.0.1:$port/actuator/health" 2>$null
        if ($LASTEXITCODE -ne 0 -or $code -ne "200") { return $null }
        $raw = [System.IO.File]::ReadAllText($outFile, [System.Text.UTF8Encoding]::new($false))
        return ($raw | ConvertFrom-Json)
    } catch {
        return $null
    } finally {
        if ($outFile -and (Test-Path $outFile)) {
            Remove-Item $outFile -Force -ErrorAction SilentlyContinue
        }
    }
}

function Test-HealthReady($health) {
    if ($null -eq $health) { return $false, $false }
    if ($health.status -eq "UP") { return $true, $false }
    $pingUp = $health.components.ping.status -eq "UP"
    $db = $health.components.db
    $dbOk = ($null -eq $db) -or ($db.status -eq "UP")
    if ($pingUp -and $dbOk) { return $true, $true }
    return $false, $false
}

function Wait-Health([int]$port, [string]$label, [int]$maxSec) {
    $deadline = (Get-Date).AddSeconds($maxSec)
    while ((Get-Date) -lt $deadline) {
        if (Test-PortOpen $port 1) {
            try {
                if ($port -eq 9000) {
                    if (Test-GatewayHealthUp -Port $port -TimeoutSec 5) {
                        Write-Host "  OK $label health UP (port $port)" -ForegroundColor Green
                        return
                    }
                } else {
                    $health = Test-ServletHealthReady $port 5
                    $ready, $relaxed = Test-HealthReady $health
                    if ($ready) {
                        if ($relaxed) {
                            Write-Host "  OK $label ready (port $port, bloom not warmed - actuator DOWN)" -ForegroundColor Yellow
                        } else {
                            Write-Host "  OK $label health UP (port $port)" -ForegroundColor Green
                        }
                        return
                    }
                }
            } catch {}
        }
        Start-Sleep -Seconds 3
    }
    throw "$label health not UP on port $port within ${maxSec}s. Check logs in $LogDir"
}

function Start-IfDown([string]$name, [int]$port, [string]$jarRel) {
    if (Test-PortOpen $port) {
        Write-Host "  skip start $name (port $port already listening)" -ForegroundColor DarkGray
        return
    }
    $jar = Join-Path $Root $jarRel
    if (-not (Test-Path $jar)) { throw "jar not found: $jar" }
    $log = Join-Path $LogDir "$name.log"
    Write-Host "  starting $name on port $port ..."
    $errLog = Join-Path $LogDir "$name.err.log"
    Start-Process -FilePath "java" -ArgumentList @("-jar", $jar) `
        -RedirectStandardOutput $log -RedirectStandardError $errLog -WindowStyle Hidden | Out-Null
}

Write-Host "==> wait Nacos" -ForegroundColor Cyan
Wait-Nacos 90

$services = @(
    @{ Name = "user-service";    Port = 8081; Jar = "hmdp-user-service\target\hmdp-user-service-1.0.0-SNAPSHOT.jar" },
    @{ Name = "shop-service";    Port = 8082; Jar = "hmdp-shop-service\target\hmdp-shop-service-1.0.0-SNAPSHOT.jar" },
    @{ Name = "voucher-service"; Port = 8083; Jar = "hmdp-voucher-service\target\hmdp-voucher-service-1.0.0-SNAPSHOT.jar" },
    @{ Name = "social-service";  Port = 8084; Jar = "hmdp-social-service\target\hmdp-social-service-1.0.0-SNAPSHOT.jar" },
    @{ Name = "search-service";  Port = 8085; Jar = "hmdp-search-service\target\hmdp-search-service-1.0.0-SNAPSHOT.jar" },
    @{ Name = "gateway";         Port = 9000; Jar = "hmdp-gateway\target\hmdp-gateway-1.0.0-SNAPSHOT.jar" }
)

Write-Host "==> start services" -ForegroundColor Cyan
foreach ($s in $services) {
    Start-IfDown $s.Name $s.Port $s.Jar
}

Write-Host "==> wait health (timeout ${HealthTimeoutSec}s each)" -ForegroundColor Cyan
foreach ($s in $services) {
    Wait-Health $s.Port $s.Name $HealthTimeoutSec
}

Write-Host "All microservices + gateway are UP" -ForegroundColor Green
