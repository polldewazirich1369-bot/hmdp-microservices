# Full microservices verification orchestrator (all steps have timeouts).
# Usage: powershell -ExecutionPolicy Bypass -File scripts/verify-micro-full.ps1
param(
    [switch]$SkipDocker,
    [switch]$SkipBuild,
    [switch]$SkipNginx,
    [switch]$IncludeLegacy,
    [int]$HealthTimeoutSec = 120,
    [int]$DockerPullTimeoutSec = 600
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
        return ($ok -and $tcp.Connected)
    } catch {
        return $false
    } finally {
        $tcp.Close()
    }
}

function Invoke-DockerPull($image, $timeoutSec) {
    if (docker images -q $image 2>$null) {
        Write-Host "  skip pull (local): $image" -ForegroundColor DarkGray
        return
    }
    Write-Host "  pulling $image (timeout ${timeoutSec}s)..."
    $job = Start-Job -ScriptBlock { param($img) & docker pull $img 2>&1 } -ArgumentList $image
    $deadline = (Get-Date).AddSeconds($timeoutSec)
    while ((Get-Date) -lt $deadline) {
        Receive-Job $job -ErrorAction SilentlyContinue | ForEach-Object { Write-Host "    $_" }
        if ($job.State -eq "Completed") { break }
        Start-Sleep -Seconds 2
    }
    if ($job.State -ne "Completed") {
        Stop-Job $job -ErrorAction SilentlyContinue
        Remove-Job $job -Force -ErrorAction SilentlyContinue
        throw "docker pull timeout: $image"
    }
    Remove-Job $job -Force -ErrorAction SilentlyContinue
}

# ---------- L1 Docker ----------
if (-not $SkipDocker) {
    Write-Step "L1 Docker infrastructure (full stack)"
    docker info *> $null
    if ($LASTEXITCODE -ne 0) { throw "Docker Desktop is not running" }

    foreach ($img in @("redis:7-alpine", "mysql:8.0", "nacos/nacos-server:v2.2.3", "bladex/sentinel-dashboard:1.8.6", "apache/rocketmq:4.9.4")) {
        $t = if ($img -like "mysql*" -or $img -like "nacos*" -or $img -like "apache*") { $DockerPullTimeoutSec } else { 120 }
        Invoke-DockerPull $img $t
    }

    docker compose -f docker-compose.micro.yml up -d 2>&1 | Write-Output

    foreach ($p in @(8848, 8858, 9876, 3307, 16379, 16380, 16381)) {
        $deadline = (Get-Date).AddSeconds(120)
        while ((Get-Date) -lt $deadline) {
            if (Test-PortOpen $p) { Write-Host "  OK port $p" -ForegroundColor Green; break }
            Start-Sleep -Seconds 3
        }
        if (-not (Test-PortOpen $p)) { throw "port $p not open after 120s" }
    }
} else {
    Write-Step "L1 Docker (skipped)"
    foreach ($p in @(8848, 9876, 3307, 16379)) {
        if (-not (Test-PortOpen $p)) { throw "port $p closed; start Docker or remove -SkipDocker" }
    }
}

# ---------- L2 Build ----------
if (-not $SkipBuild) {
    Write-Step "L2 Maven package (micro modules)"
    $deadline = (Get-Date).AddMinutes(15)
    $proc = Start-Process -FilePath "mvn" -ArgumentList @(
        "-q", "clean", "package", "-DskipTests",
        "-pl", "hmdp-common,hmdp-api,hmdp-user-service,hmdp-shop-service,hmdp-voucher-service,hmdp-social-service,hmdp-search-service,hmdp-gateway",
        "-am"
    ) -NoNewWindow -PassThru -WorkingDirectory $Root
    while (-not $proc.HasExited) {
        if ((Get-Date) -gt $deadline) {
            try { $proc.Kill() } catch {}
            throw "mvn package timeout (15 min)"
        }
        Start-Sleep -Seconds 5
    }
    if ($proc.ExitCode -ne 0) { throw "mvn package failed (exit $($proc.ExitCode))" }
    Write-Host "  BUILD SUCCESS" -ForegroundColor Green
} else {
    Write-Step "L2 Build (skipped)"
}

# ---------- L3 Start + health ----------
Write-Step "L3 Start microservices + health"
& (Join-Path $Root "scripts\start-micro-services.ps1") -HealthTimeoutSec $HealthTimeoutSec -Root $Root

# ---------- L4+L5 HTTP smoke + E2E ----------
Write-Step "L4/L5 Gateway HTTP smoke + MQ E2E"
& (Join-Path $Root "scripts\http-smoke-micro.ps1") -BaseUrl "http://127.0.0.1:9000" -MqWaitSec 25

# ---------- L6 Nginx ----------
if (-not $SkipNginx) {
    Write-Step "L6 Nginx proxy E2E"
    $nginx = Join-Path $Root "nginx-1.18.0\nginx.exe"
    if (Test-Path $nginx) {
        if (-not (Test-PortOpen 8080)) {
            Push-Location (Join-Path $Root "nginx-1.18.0")
            Start-Process -FilePath ".\nginx.exe" -WindowStyle Hidden
            Pop-Location
            $deadline = (Get-Date).AddSeconds(30)
            while ((Get-Date) -lt $deadline) {
                if (Test-PortOpen 8080) { break }
                Start-Sleep -Seconds 2
            }
        }
        if (Test-PortOpen 8080) {
            & (Join-Path $Root "scripts\nginx-e2e.ps1")
        } else {
            Write-Host "  WARN: nginx 8080 not up, skip nginx-e2e" -ForegroundColor Yellow
        }
    } else {
        Write-Host "  WARN: nginx.exe not found, skip" -ForegroundColor Yellow
    }
} else {
    Write-Step "L6 Nginx (skipped)"
}

# ---------- L7 Lock unit test ----------
Write-Step "L7 RedLock unit test (hmdp-common)"
$proc = Start-Process -FilePath "mvn" -ArgumentList @("-q", "test", "-pl", "hmdp-common", "-Dtest=DistributedLockTemplateTest") `
    -NoNewWindow -PassThru -WorkingDirectory $Root
$deadline = (Get-Date).AddMinutes(5)
while (-not $proc.HasExited) {
    if ((Get-Date) -gt $deadline) { try { $proc.Kill() } catch {}; throw "unit test timeout" }
    Start-Sleep -Seconds 2
}
if ($proc.ExitCode -ne 0) { throw "DistributedLockTemplateTest failed" }
Write-Host "  DistributedLockTemplateTest PASS" -ForegroundColor Green

# ---------- Optional legacy ----------
if ($IncludeLegacy) {
    Write-Step "Legacy hm-dianping MockMvc tests"
    $proc = Start-Process -FilePath "mvn" -ArgumentList @("-q", "test", "-pl", "hm-dianping", "-am", "-DfailIfNoTests=false") `
        -NoNewWindow -PassThru -WorkingDirectory $Root
    $deadline = (Get-Date).AddMinutes(10)
    while (-not $proc.HasExited) {
        if ((Get-Date) -gt $deadline) { try { $proc.Kill() } catch {}; throw "legacy tests timeout" }
        Start-Sleep -Seconds 5
    }
    if ($proc.ExitCode -ne 0) { throw "hm-dianping tests failed" }
    Write-Host "  hm-dianping tests PASS" -ForegroundColor Green
}

Write-Step "MICROSERVICES FULL VERIFICATION PASSED"
Write-Host "  Docker + build + services + gateway smoke + MQ E2E + RedLock OK" -ForegroundColor Green
