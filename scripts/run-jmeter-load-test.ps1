# Run Apache JMeter load tests in non-GUI mode.
param(
    [ValidateSet("mixed", "seckill", "search", "all")]
    [string]$Mode = "mixed",
    [string]$BaseUrl = "http://127.0.0.1:9000",
    [int]$Threads = 100,
    [int]$DurationSec = 120,
    [int]$RampUpSec = 20,
    [string]$JMeterHome = "",
    [long]$VoucherId = 0,
    [int]$VoucherStock = 500,
    [string]$SearchKeyword = "tea",
    [int]$SearchTargetQps = 240,
    [string[]]$Phones = @("13456789011", "13838411438", "13686869696"),
    [string]$Password = "123456"
)

$ErrorActionPreference = "Stop"
if (Get-Variable -Name PSNativeCommandUseErrorActionPreference -ErrorAction SilentlyContinue) {
    $PSNativeCommandUseErrorActionPreference = $false
}

$ScriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$Root = Split-Path -Parent $ScriptDir
$ReportRoot = Join-Path $Root "docs\load-test-results"
$JMeterVersion = "5.6.3"

. (Join-Path $ScriptDir "lib\gateway-http.ps1")

function Write-Step([string]$Message) {
    Write-Host ""
    Write-Host "==> $Message" -ForegroundColor Cyan
}

function Get-JMeterBat {
    param([string]$InstallHome)

    if ($InstallHome) {
        $bat = Join-Path $InstallHome "bin\jmeter.bat"
        if (-not (Test-Path $bat)) {
            throw "jmeter.bat not found under -JMeterHome: $InstallHome"
        }
        return $bat
    }

    $candidateHomes = @(
        (Join-Path $Root ".tools\jmeter\apache-jmeter-$JMeterVersion"),
        (Join-Path $Root "apache-jmeter-$JMeterVersion")
    )
    foreach ($candidateHome in $candidateHomes) {
        $bat = Join-Path $candidateHome "bin\jmeter.bat"
        if (Test-Path $bat) {
            return $bat
        }
    }

    $toolsDir = Join-Path $Root ".tools\jmeter"
    New-Item -ItemType Directory -Force -Path $toolsDir | Out-Null
    $localZip = Join-Path $Root "apache-jmeter-$JMeterVersion.zip"
    if (-not (Test-Path $localZip)) {
        throw "JMeter not found. Download apache-jmeter-$JMeterVersion.zip to $Root, extract it, or pass -JMeterHome."
    }
    if ((Get-Item $localZip).Length -le 1000000) {
        throw "JMeter zip looks invalid or incomplete: $localZip"
    }

    Write-Step "extract local Apache JMeter $JMeterVersion"
    Expand-Archive -Path $localZip -DestinationPath $toolsDir -Force
    $localBat = Join-Path $toolsDir "apache-jmeter-$JMeterVersion\bin\jmeter.bat"
    if (-not (Test-Path $localBat)) {
        throw "JMeter extracted but jmeter.bat not found: $localBat"
    }
    return $localBat
}

function Get-BaseParts {
    param([string]$Url)
    $uri = [Uri]$Url
    $port = $uri.Port
    if ($port -lt 0) {
        $port = if ($uri.Scheme -eq "https") { 443 } else { 80 }
    }
    return [pscustomobject]@{
        Protocol = $uri.Scheme
        Host = $uri.Host
        Port = $port
    }
}

function Convert-ToJMeterPath([string]$Path) {
    return ([System.IO.Path]::GetFullPath($Path)).Replace("\", "/")
}

function Invoke-ApiJson {
    param(
        [string]$Method = "GET",
        [string]$Path,
        [hashtable]$Headers = @{},
        [string]$Body = $null,
        [int]$TimeoutSec = 20
    )
    return Invoke-GatewayApi -BaseUrl $BaseUrl -Method $Method -Path $Path -Headers $Headers -Body $Body -TimeoutSec $TimeoutSec
}

function Get-Token {
    param([string]$Phone)
    $body = "{`"phone`":`"$Phone`",`"password`":`"$Password`"}"
    $login = Invoke-ApiJson -Method "POST" -Path "/user/login" -Body $body -TimeoutSec 30
    if (-not $login.success -or -not $login.data.accessToken) {
        throw "login failed for ${Phone}: $($login.errorMsg)"
    }
    return $login.data.accessToken
}

function New-SeckillVoucher {
    $merchantToken = Get-Token "13838411438"
    $now = Get-Date
    $body = @{
        shopId = 1
        title = "JMeterSeckill-$(Get-Date -Format 'HHmmss')"
        subTitle = "jmeter"
        payValue = 100
        actualValue = 200
        stock = $VoucherStock
        beginTime = $now.AddMinutes(-5).ToString("yyyy-MM-dd'T'HH:mm:ss")
        endTime = $now.AddDays(7).ToString("yyyy-MM-dd'T'HH:mm:ss")
    } | ConvertTo-Json -Compress

    $created = Invoke-ApiJson -Method "POST" -Path "/voucher/seckill" -Headers @{ authorization = $merchantToken } -Body $body -TimeoutSec 30
    if (-not $created.success -or -not $created.data) {
        throw "create seckill voucher failed: $($created.errorMsg)"
    }
    return [long]$created.data
}

function Reset-SeckillRedis {
    param([long]$Id)
    $redisContainer = "hmdp-redis-micro"
    cmd /c "docker exec $redisContainer redis-cli -a 123456 SET seckill:stock:$Id $VoucherStock 1>nul 2>nul"
    cmd /c "docker exec $redisContainer redis-cli -a 123456 DEL seckill:order:$Id 1>nul 2>nul"
}

function New-UsersCsv {
    param([string]$Path)
    $lines = New-Object System.Collections.Generic.List[string]
    foreach ($phone in $Phones) {
        $token = Get-Token $phone
        $lines.Add("$phone,$Password,$token")
        Start-Sleep -Milliseconds 200
    }
    $lines | Set-Content -Path $Path -Encoding ASCII
}

function Get-Percentile {
    param([double[]]$Values, [double]$Percentile)
    if ($null -eq $Values -or $Values.Count -eq 0) { return 0 }
    $sorted = @($Values | Sort-Object)
    $index = [Math]::Ceiling(($Percentile / 100.0) * $sorted.Count) - 1
    if ($index -lt 0) { $index = 0 }
    if ($index -ge $sorted.Count) { $index = $sorted.Count - 1 }
    return [Math]::Round([double]$sorted[$index], 2)
}

function Write-JMeterSummary {
    param(
        [string]$RunName,
        [string]$ModeName,
        [string]$JtlFile,
        [string]$HtmlDir,
        [string]$SummaryFile,
        [long]$PlanVoucherId
    )

    $rows = @(Import-Csv -Path $JtlFile)
    $elapsed = @($rows | ForEach-Object { [double]$_.elapsed })
    $okRows = @($rows | Where-Object { $_.success -eq "true" })
    $start = @($rows | ForEach-Object { [double]$_.timeStamp } | Measure-Object -Minimum).Minimum
    $end = @($rows | ForEach-Object { [double]$_.timeStamp + [double]$_.elapsed } | Measure-Object -Maximum).Maximum
    $duration = if ($rows.Count -gt 0) { [Math]::Max(0.001, ($end - $start) / 1000.0) } else { 0 }
    $qps = if ($duration -gt 0) { [Math]::Round($rows.Count / $duration, 2) } else { 0 }
    $successRate = if ($rows.Count -gt 0) { [Math]::Round(100.0 * $okRows.Count / $rows.Count, 2) } else { 0 }

    $md = New-Object System.Collections.Generic.List[string]
    $md.Add("# JMeter Load Test Report")
    $md.Add("")
    $md.Add("- Run: $RunName")
    $md.Add("- Mode: $ModeName")
    $md.Add("- Generated: $(Get-Date -Format s)")
    $md.Add("- BaseUrl: $BaseUrl")
    $md.Add("- Threads: $Threads")
    $md.Add("- DurationSec: $DurationSec")
    $md.Add("- RampUpSec: $RampUpSec")
    if ($ModeName -eq "search") {
        $md.Add("- SearchTargetQps: $SearchTargetQps")
    }
    $md.Add("- Samples: $($rows.Count)")
    $md.Add("- QPS: $qps")
    $md.Add("- SuccessRate: $successRate%")
    $md.Add("- Avg/P50/P95/P99 ms: $(if ($elapsed.Count) { [Math]::Round(($elapsed | Measure-Object -Average).Average, 2) } else { 0 }) / $(Get-Percentile $elapsed 50) / $(Get-Percentile $elapsed 95) / $(Get-Percentile $elapsed 99)")
    $md.Add("- JTL: $JtlFile")
    $md.Add("- HTML: $HtmlDir")
    if ($PlanVoucherId -gt 0) {
        $md.Add("- VoucherId: $PlanVoucherId")
    }
    $md.Add("")
    $md.Add("## By Label")
    $md.Add("")
    $md.Add("| Label | Samples | SuccessRate | Avg ms | P50 | P95 | P99 |")
    $md.Add("|---|---:|---:|---:|---:|---:|---:|")
    foreach ($group in ($rows | Group-Object label | Sort-Object Name)) {
        $values = @($group.Group | ForEach-Object { [double]$_.elapsed })
        $ok = @($group.Group | Where-Object { $_.success -eq "true" }).Count
        $rate = if ($group.Count -gt 0) { [Math]::Round(100.0 * $ok / $group.Count, 2) } else { 0 }
        $avg = if ($values.Count) { [Math]::Round(($values | Measure-Object -Average).Average, 2) } else { 0 }
        $md.Add("| $($group.Name) | $($group.Count) | $rate% | $avg | $(Get-Percentile $values 50) | $(Get-Percentile $values 95) | $(Get-Percentile $values 99) |")
    }
    $md.Add("")
    $md.Add("## Response Messages")
    $md.Add("")
    $md.Add("| Message | Count |")
    $md.Add("|---|---:|")
    foreach ($group in ($rows | Group-Object responseMessage | Sort-Object Count -Descending | Select-Object -First 12)) {
        $name = if ([string]::IsNullOrWhiteSpace($group.Name)) { "(empty)" } else { $group.Name.Replace("|", "\|") }
        $md.Add("| $name | $($group.Count) |")
    }
    if ($PlanVoucherId -gt 0) {
        try {
            $sql = "SELECT (SELECT COUNT(*) FROM hmdp_voucher.tb_voucher_order WHERE voucher_id=$PlanVoucherId) AS order_count, (SELECT stock FROM hmdp_voucher.tb_seckill_voucher WHERE voucher_id=$PlanVoucherId) AS stock_left;"
            $raw = cmd /c "docker exec hmdp-mysql-micro mysql -uroot -proot -N -e `"$sql`" 2>nul"
            $parts = "$raw".Trim() -split "\s+"
            if ($parts.Count -ge 2) {
                $md.Add("")
                $md.Add("## Voucher DB Check")
                $md.Add("")
                $md.Add("| VoucherId | OrderCount | StockLeft |")
                $md.Add("|---:|---:|---:|")
                $md.Add("| $PlanVoucherId | $($parts[0]) | $($parts[1]) |")
            }
        } catch {
            $md.Add("")
            $md.Add("> Voucher DB check skipped: $($_.Exception.Message)")
        }
    }
    $md | Set-Content -Path $SummaryFile -Encoding UTF8

    Write-Host ""
    Write-Host "=== JMeter $ModeName Result ===" -ForegroundColor Green
    Write-Host "Samples: $($rows.Count)"
    Write-Host "QPS: $qps"
    Write-Host "SuccessRate: $successRate%"
    Write-Host "Summary: $SummaryFile"
    Write-Host "HTML   : $HtmlDir"
}

function Invoke-JMeterPlan {
    param(
        [string]$ModeName,
        [string]$JmxFile,
        [string]$RunDir,
        [string]$JMeterBat,
        [string]$UsersFile,
        [long]$PlanVoucherId
    )

    $parts = Get-BaseParts $BaseUrl
    $jtl = Join-Path $RunDir "$ModeName.jtl"
    $html = Join-Path $RunDir "html-$ModeName"
    $summary = Join-Path $RunDir "$ModeName-summary.md"
    $effectiveJmx = $JmxFile
    if (Test-Path $html) { Remove-Item $html -Recurse -Force }
    if ($ModeName -eq "search") {
        $effectiveJmx = Join-Path $RunDir "$ModeName.effective.jmx"
        $targetPerMin = [double]($SearchTargetQps * 60)
        (Get-Content -Path $JmxFile -Raw).Replace("<value>14400.0</value>", "<value>$targetPerMin</value>") |
            Set-Content -Path $effectiveJmx -Encoding UTF8
    }

    $args = @(
        "-n",
        "-t", $effectiveJmx,
        "-l", $jtl,
        "-e",
        "-o", $html,
        "-Jprotocol=$($parts.Protocol)",
        "-Jhost=$($parts.Host)",
        "-Jport=$($parts.Port)",
        "-Jthreads=$Threads",
        "-JdurationSec=$DurationSec",
        "-JrampUpSec=$RampUpSec",
        "-JusersFile=$(Convert-ToJMeterPath $UsersFile)",
        "-JsearchKeyword=$SearchKeyword",
        "-JsearchTargetPerMin=$($SearchTargetQps * 60)",
        "-JvoucherId=$PlanVoucherId",
        "-Jjmeter.save.saveservice.output_format=csv",
        "-Jjmeter.save.saveservice.print_field_names=true",
        "-Jjmeter.save.saveservice.label=true",
        "-Jjmeter.save.saveservice.response_code=true",
        "-Jjmeter.save.saveservice.response_message=true",
        "-Jjmeter.save.saveservice.successful=true",
        "-Jjmeter.save.saveservice.thread_name=true",
        "-Jjmeter.save.saveservice.time=true",
        "-Jjmeter.save.saveservice.time_stamp=true",
        "-Jjmeter.save.saveservice.latency=true",
        "-Jjmeter.save.saveservice.connect_time=true",
        "-Jjmeter.save.saveservice.assertion_results_failure_message=true"
    )

    Write-Step "run JMeter $ModeName"
    & $JMeterBat @args
    if ($LASTEXITCODE -ne 0 -or -not (Test-Path $jtl)) {
        throw "JMeter $ModeName failed (exit $LASTEXITCODE)"
    }
    Write-JMeterSummary -RunName (Split-Path $RunDir -Leaf) -ModeName $ModeName -JtlFile $jtl -HtmlDir $html -SummaryFile $summary -PlanVoucherId $PlanVoucherId
}

Write-Step "environment check"
java -version
$jmeterBat = Get-JMeterBat -InstallHome $JMeterHome
Write-Host "  JMeter: $jmeterBat"

$health = Invoke-ApiJson -Path "/actuator/health" -TimeoutSec 10
if ($health.status -ne "UP") {
    throw "Gateway health is not UP: $($health | ConvertTo-Json -Compress)"
}
Write-Host "  Gateway health UP" -ForegroundColor Green

$stamp = Get-Date -Format "yyyyMMdd-HHmmss"
$runDir = Join-Path $ReportRoot "jmeter-$stamp"
New-Item -ItemType Directory -Force -Path $runDir | Out-Null
$usersFile = Join-Path $runDir "users.csv"
if ($Mode -in @("mixed", "seckill", "all")) {
    New-UsersCsv -Path $usersFile
} else {
    "" | Set-Content -Path $usersFile -Encoding ASCII
}

$needsVoucher = $Mode -in @("mixed", "seckill", "all")
if ($needsVoucher -and $VoucherId -le 0) {
    Write-Step "create seckill voucher"
    $VoucherId = New-SeckillVoucher
    Write-Host "  VoucherId=$VoucherId"
}
if ($needsVoucher -and $VoucherId -gt 0) {
    Reset-SeckillRedis -Id $VoucherId
}

$jmeterDir = Join-Path $ScriptDir "jmeter"
if ($Mode -in @("mixed", "all")) {
    Invoke-JMeterPlan -ModeName "mixed" -JmxFile (Join-Path $jmeterDir "mixed-load-test.jmx") -RunDir $runDir -JMeterBat $jmeterBat -UsersFile $usersFile -PlanVoucherId $VoucherId
}
if ($Mode -in @("seckill", "all")) {
    Invoke-JMeterPlan -ModeName "seckill" -JmxFile (Join-Path $jmeterDir "seckill-load-test.jmx") -RunDir $runDir -JMeterBat $jmeterBat -UsersFile $usersFile -PlanVoucherId $VoucherId
}
if ($Mode -eq "search") {
    Invoke-JMeterPlan -ModeName "search" -JmxFile (Join-Path $jmeterDir "search-load-test.jmx") -RunDir $runDir -JMeterBat $jmeterBat -UsersFile $usersFile -PlanVoucherId $VoucherId
}

Write-Host ""
Write-Host "JMeter reports saved in: $runDir" -ForegroundColor Green
