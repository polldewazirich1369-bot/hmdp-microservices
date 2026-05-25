# Full verification: step-by-step, timeouts, visible pull progress.
# Usage: powershell -ExecutionPolicy Bypass -File scripts/verify-full.ps1
#   -SkipDocker         skip Docker when infra is already up
#   -SkipIntegration    compile + unit tests only

param(
    [switch]$SkipDocker,
    [switch]$SkipIntegration
)

$ErrorActionPreference = "Stop"
$Root = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
Set-Location $Root

function Write-Step($msg) {
    Write-Host ""
    Write-Host "==> $msg" -ForegroundColor Cyan
}

function Test-PortOpen($port, $timeoutSec = 2) {
    $tcp = New-Object System.Net.Sockets.TcpClient
    try {
        $async = $tcp.BeginConnect("127.0.0.1", $port, $null, $null)
        $ok = $async.AsyncWaitHandle.WaitOne([TimeSpan]::FromSeconds($timeoutSec))
        if ($ok -and $tcp.Connected) { return $true }
    } finally {
        $tcp.Close()
    }
    return $false
}

function Wait-Port($port, $label, $maxSec = 120) {
    $deadline = (Get-Date).AddSeconds($maxSec)
    while ((Get-Date) -lt $deadline) {
        if (Test-PortOpen $port) {
            Write-Host "  OK $label (port $port)" -ForegroundColor Green
            return
        }
        Write-Host "  waiting $label on port $port ..."
        Start-Sleep -Seconds 3
    }
    throw "Timeout waiting for $label on port $port (${maxSec}s)"
}

function Invoke-DockerPull($image, $timeoutSec) {
    if (docker images -q $image 2>$null) {
        Write-Host "  skip pull (local image exists): $image" -ForegroundColor DarkGray
        return
    }
    Write-Host "  pulling $image (timeout ${timeoutSec}s, progress below)..."
    $job = Start-Job -ScriptBlock {
        param($img)
        & docker pull $img 2>&1
    } -ArgumentList $image
    $deadline = (Get-Date).AddSeconds($timeoutSec)
    $lastLine = ""
    while ((Get-Date) -lt $deadline) {
        $chunk = Receive-Job $job -ErrorAction SilentlyContinue
        if ($chunk) {
            foreach ($line in $chunk) {
                $text = "$line".Trim()
                if ($text -and $text -ne $lastLine) {
                    Write-Host "    $text"
                    $lastLine = $text
                }
            }
        }
        if ($job.State -eq "Completed") { break }
        if ($job.State -eq "Failed") {
            Remove-Job $job -Force -ErrorAction SilentlyContinue
            throw "docker pull failed: $image"
        }
        Start-Sleep -Seconds 2
    }
    if ($job.State -ne "Completed") {
        Stop-Job $job -ErrorAction SilentlyContinue
        Remove-Job $job -Force -ErrorAction SilentlyContinue
        throw "docker pull timeout: $image (${timeoutSec}s). Run manually: docker pull $image"
    }
    Wait-Job $job | Out-Null
    Remove-Job $job -Force -ErrorAction SilentlyContinue
    if (-not (docker images -q $image 2>$null)) {
        throw "docker pull failed: $image"
    }
    Write-Host "  pulled $image" -ForegroundColor Green
}

# ---------- 1. Docker ----------
if (-not $SkipDocker) {
    Write-Step "1/5 Docker infrastructure"

    if (-not (Get-Command docker -ErrorAction SilentlyContinue)) {
        throw "docker not found in PATH"
    }

    docker info *> $null
    if ($LASTEXITCODE -ne 0) { throw "Docker Desktop is not running" }

    $images = @("redis:7-alpine", "mysql:8.0")
    foreach ($img in $images) {
        $timeout = if ($img -like "mysql*") { 600 } else { 120 }
        Invoke-DockerPull $img $timeout
    }

    Write-Host "  starting mysql + redis x3 ..."
    docker compose -f docker-compose.micro.yml up -d mysql redis redis-2 redis-3 2>&1 | Write-Output

    Wait-Port 16379 "Redis-1" 60
    Wait-Port 16380 "Redis-2" 60
    Wait-Port 16381 "Redis-3" 60
    Wait-Port 3307 "MySQL TCP" 60
    Write-Host "  waiting MySQL accept connections ..."
    $deadline = (Get-Date).AddSeconds(180)
    while ((Get-Date) -lt $deadline) {
        docker exec hmdp-mysql-micro mysqladmin ping -h localhost -uroot -proot 2>$null | Out-Null
        if ($LASTEXITCODE -eq 0) {
            Write-Host "  OK MySQL mysqladmin ping" -ForegroundColor Green
            break
        }
        if ((docker inspect hmdp-mysql-micro --format "{{.State.Status}}" 2>$null) -eq "exited") {
            Write-Host "  MySQL container exited, last logs:" -ForegroundColor Red
            docker logs hmdp-mysql-micro --tail 20
            throw "MySQL container failed. Check: docker logs hmdp-mysql-micro"
        }
        Start-Sleep -Seconds 3
    }

    Write-Host "  Redis ping ..."
    docker exec hmdp-redis-micro redis-cli -a 123456 ping 2>$null | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "Redis-1 ping failed" }
    Write-Host "  hint: FLUSHDB on redis if seckill/ratelimit tests fail" -ForegroundColor DarkGray
} else {
    Write-Step "1/5 Docker (skipped)"
    if (-not (Test-PortOpen 16379)) { throw "port 16379 closed; start Redis or remove -SkipDocker" }
    if (-not (Test-PortOpen 3307)) { throw "port 3307 closed; start MySQL or remove -SkipDocker" }
}

# ---------- 2. Compile ----------
Write-Step "2/5 Maven compile (all modules)"
$mvnCompile = "mvn -q compile -pl hmdp-common,hmdp-user-service,hmdp-shop-service,hmdp-voucher-service,hmdp-social-service,hmdp-search-service,hmdp-gateway,hm-dianping -am"
Invoke-Expression $mvnCompile
if ($LASTEXITCODE -ne 0) { throw "compile failed" }
Write-Host "  BUILD SUCCESS" -ForegroundColor Green

# ---------- 3. Unit tests ----------
Write-Step "3/5 hmdp-common lock unit test"
mvn -q test -pl hmdp-common -Dtest=DistributedLockTemplateTest
if ($LASTEXITCODE -ne 0) { throw "DistributedLockTemplateTest failed" }
Write-Host "  DistributedLockTemplateTest PASS" -ForegroundColor Green

if ($SkipIntegration) {
    Write-Step "4/5 integration tests (skipped)"
    Write-Step "5/5 done (partial)"
    exit 0
}

# ---------- 4. Integration tests ----------
Write-Step "4/5 hm-dianping integration tests (MySQL + Redis x3)"
Write-Host "  expected 2-5 minutes ..."

mvn -q test -pl hm-dianping -am -DfailIfNoTests=false
if ($LASTEXITCODE -ne 0) { throw "hm-dianping tests failed" }
Write-Host "  hm-dianping tests PASS" -ForegroundColor Green

# ---------- 5. RedLock smoke ----------
Write-Step "5/5 RedLock 3-node connectivity"
foreach ($p in @(16379, 16380, 16381)) {
    if (-not (Test-PortOpen $p)) { throw "RedLock node port $p not open" }
}
Write-Host "  RedLock 3 nodes reachable" -ForegroundColor Green

Write-Step "ALL CHECKS PASSED"
Write-Host "  compile + unit + integration + RedLock OK" -ForegroundColor Green
