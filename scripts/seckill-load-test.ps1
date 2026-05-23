# Seckill load test (PowerShell, no JMeter required)
# Prereq: backend :8081, Redis, MySQL; a seckill voucher id
param(
    [int]$VoucherId = 0,
    [int]$Threads = 50,
    [int]$Requests = 200
)

$ErrorActionPreference = "Stop"
$base = "http://127.0.0.1:8081"
$redisCli = "J:\CBLFreeProject\12306\.tools\redis-5.0\redis-cli.exe"
$phone = "13456789011"

function Get-Token {
    Invoke-RestMethod -Method Post -Uri "$base/user/code?phone=$phone" | Out-Null
    $code = & $redisCli -p 16379 -a 123456 GET "login:code:$phone" 2>$null
    $loginBody = @{ phone = $phone; code = $code } | ConvertTo-Json
    $login = Invoke-RestMethod -Method Post -Uri "$base/user/login" -ContentType "application/json" -Body $loginBody
    return $login.data.accessToken
}

if ($VoucherId -le 0) {
    Write-Host "Resolve latest seckill voucher from DB..."
    $mysql = "J:\CBLFreeProject\12306\.tools\mysql-8.0\bin\mysql.exe"
    $VoucherId = & $mysql -uroot -proot -P3307 -N -e "SELECT MAX(voucher_id) FROM hmdp.tb_seckill_voucher" 2>$null
    if (-not $VoucherId) { throw "No seckill voucher found. Create one first." }
}

Write-Host "VoucherId=$VoucherId Threads=$Threads TotalRequests=$Requests"
$token = Get-Token
$headers = @{ authorization = $token }

$scriptBlock = {
    param($base, $headers, $vid)
    try {
        $r = Invoke-WebRequest -Method Post -Uri "$base/voucher-order/seckill/$vid" -Headers $headers -UseBasicParsing
        $body = $r.Content | ConvertFrom-Json
        if ($body.success) { return "ok" } else { return "fail:$($body.errorMsg)" }
    } catch {
        return "err:$($_.Exception.Message)"
    }
}

$jobs = @()
$batch = [Math]::Ceiling($Requests / $Threads)
$sw = [System.Diagnostics.Stopwatch]::StartNew()
for ($i = 0; $i -lt $Requests; $i++) {
    while ((Get-Job -State Running).Count -ge $Threads) {
        Receive-Job -Job (Wait-Job -Any) | Out-Null
    }
    $jobs += Start-Job -ScriptBlock $scriptBlock -ArgumentList $base, $headers, $VoucherId
}
$jobs | Wait-Job | Out-Null
$results = $jobs | Receive-Job
$sw.Stop()
$jobs | Remove-Job

$ok = ($results | Where-Object { $_ -eq "ok" }).Count
$fail = $Requests - $ok
$qps = [Math]::Round($Requests / $sw.Elapsed.TotalSeconds, 2)

Write-Host ""
Write-Host "=== Load Test Result ==="
Write-Host "Duration: $([Math]::Round($sw.Elapsed.TotalSeconds,2))s"
Write-Host "QPS: $qps"
Write-Host "Success: $ok / $Requests ($([Math]::Round(100*$ok/$Requests,1))%)"
Write-Host "Fail: $fail"
Write-Host "Sample errors:"
$results | Where-Object { $_ -ne "ok" } | Select-Object -First 5 | ForEach-Object { Write-Host "  $_" }

$reportDir = "J:\CBLFreeProject\hmdp\docs\load-test-results"
New-Item -ItemType Directory -Force -Path $reportDir | Out-Null
$reportFile = Join-Path $reportDir ("seckill-{0}.txt" -f (Get-Date -Format "yyyyMMdd-HHmmss"))
@"
Seckill Load Test
VoucherId: $VoucherId
Threads: $Threads
Requests: $Requests
DurationSec: $([Math]::Round($sw.Elapsed.TotalSeconds,2))
QPS: $qps
Success: $ok
Fail: $fail
"@ | Set-Content $reportFile -Encoding UTF8
Write-Host "Report saved: $reportFile"
