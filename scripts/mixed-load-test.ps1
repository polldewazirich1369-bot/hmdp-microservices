# Mixed load test for the microservice deployment.
# Measures public reads, search aggregation, authenticated reads, and optional seckill traffic.
param(
    [string]$BaseUrl = "http://127.0.0.1:9000",
    [int]$Threads = 50,
    [int]$Requests = 1000,
    [int]$WarmupRequests = 100,
    [int]$UserCount = 3,
    [long]$ShopId = 0,
    [long]$BlogId = 0,
    [long]$VoucherId = 0,
    [string]$SearchKeyword = "coffee",
    [string[]]$Phones = @("13456789011", "13838411438", "13686869696"),
    [string]$Password = "123456",
    [switch]$SkipWarmup
)

$ErrorActionPreference = "Stop"
$Root = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$ReportDir = Join-Path $Root "docs\load-test-results"

function Write-Step($msg) {
    Write-Host ""
    Write-Host "==> $msg" -ForegroundColor Cyan
}

function Invoke-JsonApi {
    param(
        [string]$Method,
        [string]$Path,
        [string]$Token = "",
        [object]$Body = $null,
        [int]$TimeoutSec = 10
    )
    $uri = "$BaseUrl$Path"
    $curlArgs = @("-s", "-S", "--max-time", "$TimeoutSec", "-X", $Method.ToUpperInvariant(), $uri)
    if ($Token) {
        $curlArgs += @("-H", "authorization: $Token")
    }
    $bodyFile = $null
    $outFile = $null
    try {
        if ($null -ne $Body) {
            $bodyFile = [System.IO.Path]::GetTempFileName()
            [System.IO.File]::WriteAllText($bodyFile, ($Body | ConvertTo-Json -Depth 8 -Compress), [System.Text.UTF8Encoding]::new($false))
            $curlArgs += @("-H", "Content-Type: application/json; charset=utf-8", "--data-binary", "@$bodyFile")
        }
        $outFile = [System.IO.Path]::GetTempFileName()
        $curlArgs += @("-o", $outFile, "-w", "%{http_code}")
        $code = & curl.exe @curlArgs 2>$null
        if ($LASTEXITCODE -ne 0 -or [int]$code -ge 400) {
            throw "curl $Method $Path failed (HTTP $code, exit $LASTEXITCODE)"
        }
        $raw = [System.IO.File]::ReadAllText($outFile, [System.Text.UTF8Encoding]::new($false))
        if ([string]::IsNullOrWhiteSpace($raw)) { return $null }
        return $raw | ConvertFrom-Json
    } finally {
        if ($bodyFile -and (Test-Path $bodyFile)) { Remove-Item $bodyFile -Force -ErrorAction SilentlyContinue }
        if ($outFile -and (Test-Path $outFile)) { Remove-Item $outFile -Force -ErrorAction SilentlyContinue }
    }
}

function Get-TokenByPassword {
    param([string]$Phone)
    try {
        $login = Invoke-JsonApi -Method "POST" -Path "/user/login" -Body @{ phone = $Phone; password = $Password } -TimeoutSec 30
        if ($login -and $login.success -and $login.data.accessToken) {
            return $login.data.accessToken
        }
    } catch {
        Write-Host "  WARN login failed for ${Phone}: $($_.Exception.Message)" -ForegroundColor Yellow
    }
    return $null
}

function Resolve-FirstId {
    param(
        [string]$Label,
        [string]$Path
    )
    try {
        $result = Invoke-JsonApi -Method "GET" -Path $Path
        if ($result -and $result.success -and $result.data -and $result.data.Count -gt 0) {
            return [long]$result.data[0].id
        }
    } catch {
        Write-Host "  WARN resolve $Label failed: $($_.Exception.Message)" -ForegroundColor Yellow
    }
    return 0
}

function Get-Percentile {
    param(
        [double[]]$Values,
        [double]$Percentile
    )
    if ($null -eq $Values -or $Values.Count -eq 0) { return 0 }
    $sorted = @($Values | Sort-Object)
    $index = [Math]::Ceiling(($Percentile / 100.0) * $sorted.Count) - 1
    if ($index -lt 0) { $index = 0 }
    if ($index -ge $sorted.Count) { $index = $sorted.Count - 1 }
    return [Math]::Round([double]$sorted[$index], 2)
}

function Get-Category {
    param(
        [int]$Status,
        [bool]$BizSuccess,
        [string]$Message
    )
    if ($Status -eq 401 -or $Status -eq 403) { return "auth" }
    if ($Status -ge 500) { return "server_error" }
    if ($Status -ge 400) { return "http_error" }
    if ($BizSuccess) { return "ok" }
    if ($Message -match "\u9891\u7e41|\u706b\u7206|\u9650\u6d41|\u5e76\u53d1|too many|rate") { return "limited" }
    if ($Message -match "\u91cd\u590d|\u4e00\u5355|\u5df2\u7ecf") { return "duplicate" }
    if ($Message -match "\u5e93\u5b58|stock") { return "stock" }
    return "business_fail"
}

Write-Step "prepare tokens"
$tokens = New-Object System.Collections.Generic.List[string]
$phonesToUse = @($Phones | Select-Object -First ([Math]::Min($UserCount, $Phones.Count)))
foreach ($phone in $phonesToUse) {
    $token = Get-TokenByPassword $phone
    if ($token) {
        $tokens.Add($token)
        Write-Host "  OK token for $phone" -ForegroundColor Green
    }
}
if ($tokens.Count -eq 0) {
    Write-Host "  WARN no login token available; authenticated scenarios will be skipped" -ForegroundColor Yellow
}

Write-Step "resolve target ids"
if ($ShopId -le 0) {
    $ShopId = Resolve-FirstId -Label "shop" -Path "/shop/of/type?typeId=1&current=1"
}
if ($BlogId -le 0) {
    $BlogId = Resolve-FirstId -Label "blog" -Path "/blog/hot?current=1"
}
if ($VoucherId -le 0 -and $ShopId -gt 0) {
    $VoucherId = Resolve-FirstId -Label "voucher" -Path "/voucher/list/$ShopId"
}

Write-Host "  BaseUrl=$BaseUrl"
Write-Host "  ShopId=$ShopId BlogId=$BlogId VoucherId=$VoucherId Tokens=$($tokens.Count)"

$scenarios = New-Object System.Collections.Generic.List[object]
if ($ShopId -gt 0) {
    $scenarios.Add([pscustomobject]@{ Name = "shop-detail"; Method = "GET"; Path = "/shop/$ShopId"; Weight = 30; Auth = $false; Body = $null })
}
$scenarios.Add([pscustomobject]@{ Name = "shop-list"; Method = "GET"; Path = "/shop/of/type?typeId=1&current=1"; Weight = 10; Auth = $false; Body = $null })
$scenarios.Add([pscustomobject]@{ Name = "blog-hot"; Method = "GET"; Path = "/blog/hot?current=1"; Weight = 15; Auth = $false; Body = $null })
if ($BlogId -gt 0) {
    $scenarios.Add([pscustomobject]@{ Name = "blog-detail"; Method = "GET"; Path = "/blog/$BlogId"; Weight = 10; Auth = $false; Body = $null })
}
$scenarios.Add([pscustomobject]@{ Name = "search"; Method = "GET"; Path = "/search?q=$([uri]::EscapeDataString($SearchKeyword))"; Weight = 20; Auth = $false; Body = $null })
if ($tokens.Count -gt 0) {
    $scenarios.Add([pscustomobject]@{ Name = "order-my"; Method = "GET"; Path = "/voucher-order/my"; Weight = 5; Auth = $true; Body = $null })
    if ($BlogId -gt 0) {
        $scenarios.Add([pscustomobject]@{ Name = "blog-collect"; Method = "PUT"; Path = "/blog/collect/$BlogId"; Weight = 5; Auth = $true; Body = $null })
    }
    if ($VoucherId -gt 0) {
        $scenarios.Add([pscustomobject]@{ Name = "seckill"; Method = "POST"; Path = "/voucher-order/seckill/$VoucherId"; Weight = 15; Auth = $true; Body = $null })
    } else {
        Write-Host "  WARN no VoucherId; seckill scenario skipped" -ForegroundColor Yellow
    }
}

if ($scenarios.Count -eq 0) {
    throw "No scenarios available. Start the project or pass -ShopId/-BlogId/-VoucherId."
}

$weighted = New-Object System.Collections.Generic.List[object]
foreach ($scenario in $scenarios) {
    for ($i = 0; $i -lt $scenario.Weight; $i++) {
        $weighted.Add($scenario)
    }
}
$weightedArray = @($weighted.ToArray())
$tokenArray = @($tokens.ToArray())
$weightedJson = $weightedArray | ConvertTo-Json -Depth 6 -Compress
$tokenJson = $tokenArray | ConvertTo-Json -Compress

$runner = {
    param($BaseUrl, $WeightedScenariosJson, $TokensJson, $Count, $WorkerId)
    $WeightedScenarios = ConvertFrom-Json -InputObject $WeightedScenariosJson
    $Tokens = @()
    if (-not [string]::IsNullOrWhiteSpace($TokensJson) -and $TokensJson -ne "null") {
        $Tokens = ConvertFrom-Json -InputObject $TokensJson
    }
    $results = New-Object System.Collections.Generic.List[object]
    $random = New-Object System.Random (17 + $WorkerId)

    for ($i = 0; $i -lt $Count; $i++) {
        $scenario = $WeightedScenarios[$random.Next(0, $WeightedScenarios.Count)]
        $token = ""
        if ($scenario.Auth -and $Tokens.Count -gt 0) {
            $token = $Tokens[$random.Next(0, $Tokens.Count)]
        }
        $uri = "$BaseUrl$($scenario.Path)"
        $status = 0
        $bizSuccess = $false
        $message = ""
        $sw = [System.Diagnostics.Stopwatch]::StartNew()
        $bodyFile = $null
        $outFile = $null
        try {
            $args = @("-s", "-S", "--max-time", "15", "-X", $scenario.Method.ToUpperInvariant(), $uri)
            if ($token) {
                $args += @("-H", "authorization: $token")
            }
            if ($scenario.Body) {
                $bodyFile = [System.IO.Path]::GetTempFileName()
                [System.IO.File]::WriteAllText($bodyFile, ($scenario.Body | ConvertTo-Json -Depth 8 -Compress), [System.Text.UTF8Encoding]::new($false))
                $args += @("-H", "Content-Type: application/json; charset=utf-8", "--data-binary", "@$bodyFile")
            }
            $outFile = [System.IO.Path]::GetTempFileName()
            $args += @("-o", $outFile, "-w", "%{http_code}")
            $code = & curl.exe @args 2>$null
            if ($LASTEXITCODE -eq 0 -and $code -match "^\d+$") {
                $status = [int]$code
            }
            $raw = if (Test-Path $outFile) { [System.IO.File]::ReadAllText($outFile, [System.Text.UTF8Encoding]::new($false)) } else { "" }
            if (-not [string]::IsNullOrWhiteSpace($raw)) {
                $json = $raw | ConvertFrom-Json
                $bizSuccess = [bool]$json.success
                $message = [string]$json.errorMsg
            } else {
                $bizSuccess = ($status -ge 200 -and $status -lt 400)
            }
        } catch {
            $message = $_.Exception.Message
        } finally {
            $sw.Stop()
            if ($bodyFile -and (Test-Path $bodyFile)) { Remove-Item $bodyFile -Force -ErrorAction SilentlyContinue }
            if ($outFile -and (Test-Path $outFile)) { Remove-Item $outFile -Force -ErrorAction SilentlyContinue }
        }

        $category = "business_fail"
        if ($status -eq 401 -or $status -eq 403) { $category = "auth" }
        elseif ($status -ge 500) { $category = "server_error" }
        elseif ($status -ge 400 -or $status -eq 0) { $category = "http_error" }
        elseif ($bizSuccess) { $category = "ok" }
        elseif ($message -match "\u9891\u7e41|\u706b\u7206|\u9650\u6d41|\u5e76\u53d1|too many|rate") { $category = "limited" }
        elseif ($message -match "\u91cd\u590d|\u4e00\u5355|\u5df2\u7ecf") { $category = "duplicate" }
        elseif ($message -match "\u5e93\u5b58|stock") { $category = "stock" }

        $results.Add([pscustomobject]@{
            Scenario = $scenario.Name
            Status = $status
            Success = ($status -ge 200 -and $status -lt 400 -and $bizSuccess)
            BizSuccess = $bizSuccess
            Category = $category
            LatencyMs = [Math]::Round($sw.Elapsed.TotalMilliseconds, 2)
            Message = $message
        })
    }
    return $results
}

function Invoke-Load {
    param([int]$Total, [string]$Label)
    if ($Total -le 0) { return @() }
    Write-Step "$Label load: requests=$Total threads=$Threads"
    $perWorker = [Math]::Floor($Total / $Threads)
    $remainder = $Total % $Threads
    $jobs = @()
    $sw = [System.Diagnostics.Stopwatch]::StartNew()
    for ($i = 0; $i -lt $Threads; $i++) {
        $count = $perWorker
        if ($i -lt $remainder) { $count++ }
        if ($count -le 0) { continue }
        $jobs += Start-Job -ScriptBlock $runner -ArgumentList $BaseUrl, $weightedJson, $tokenJson, $count, $i
    }
    $jobs | Wait-Job | Out-Null
    $results = @($jobs | Receive-Job)
    $jobs | Remove-Job
    $sw.Stop()
    Write-Host "  $Label finished in $([Math]::Round($sw.Elapsed.TotalSeconds, 2))s"
    return @($results)
}

if (-not $SkipWarmup -and $WarmupRequests -gt 0) {
    Invoke-Load -Total $WarmupRequests -Label "warmup" | Out-Null
}

$duration = [System.Diagnostics.Stopwatch]::StartNew()
$results = Invoke-Load -Total $Requests -Label "measured"
$duration.Stop()

$latencies = @($results | ForEach-Object { [double]$_.LatencyMs })
$ok = @($results | Where-Object { $_.Success }).Count
$qps = if ($duration.Elapsed.TotalSeconds -gt 0) { [Math]::Round($results.Count / $duration.Elapsed.TotalSeconds, 2) } else { 0 }

$byScenario = @()
foreach ($group in ($results | Group-Object Scenario)) {
    $values = @($group.Group | ForEach-Object { [double]$_.LatencyMs })
    $successCount = @($group.Group | Where-Object { $_.Success }).Count
    $byScenario += [pscustomobject]@{
        scenario = $group.Name
        samples = $group.Count
        success = $successCount
        successRate = if ($group.Count -gt 0) { [Math]::Round(100.0 * $successCount / $group.Count, 2) } else { 0 }
        avgMs = if ($values.Count -gt 0) { [Math]::Round(($values | Measure-Object -Average).Average, 2) } else { 0 }
        p50Ms = Get-Percentile $values 50
        p95Ms = Get-Percentile $values 95
        p99Ms = Get-Percentile $values 99
    }
}

$byCategory = @()
foreach ($group in ($results | Group-Object Category)) {
    $byCategory += [pscustomobject]@{ category = $group.Name; count = $group.Count }
}

$summary = [pscustomobject]@{
    generatedAt = (Get-Date).ToString("s")
    baseUrl = $BaseUrl
    threads = $Threads
    requests = $Requests
    warmupRequests = if ($SkipWarmup) { 0 } else { $WarmupRequests }
    durationSec = [Math]::Round($duration.Elapsed.TotalSeconds, 2)
    qps = $qps
    success = $ok
    fail = $results.Count - $ok
    successRate = if ($results.Count -gt 0) { [Math]::Round(100.0 * $ok / $results.Count, 2) } else { 0 }
    avgMs = if ($latencies.Count -gt 0) { [Math]::Round(($latencies | Measure-Object -Average).Average, 2) } else { 0 }
    p50Ms = Get-Percentile $latencies 50
    p95Ms = Get-Percentile $latencies 95
    p99Ms = Get-Percentile $latencies 99
    targets = [pscustomobject]@{ shopId = $ShopId; blogId = $BlogId; voucherId = $VoucherId; searchKeyword = $SearchKeyword }
    scenarios = $byScenario
    categories = $byCategory
}

New-Item -ItemType Directory -Force -Path $ReportDir | Out-Null
$stamp = Get-Date -Format "yyyyMMdd-HHmmss"
$jsonFile = Join-Path $ReportDir "mixed-$stamp.json"
$mdFile = Join-Path $ReportDir "mixed-$stamp.md"
$summary | ConvertTo-Json -Depth 8 | Set-Content $jsonFile -Encoding UTF8

$md = New-Object System.Collections.Generic.List[string]
$md.Add("# Mixed Load Test Report")
$md.Add("")
$md.Add("- Generated: $($summary.generatedAt)")
$md.Add("- BaseUrl: $BaseUrl")
$md.Add("- Threads: $Threads")
$md.Add("- Requests: $Requests")
$md.Add("- DurationSec: $($summary.durationSec)")
$md.Add("- QPS: $($summary.qps)")
$md.Add("- SuccessRate: $($summary.successRate)%")
$md.Add("- Avg/P50/P95/P99 ms: $($summary.avgMs) / $($summary.p50Ms) / $($summary.p95Ms) / $($summary.p99Ms)")
$md.Add("")
$md.Add("## By Scenario")
$md.Add("")
$md.Add("| Scenario | Samples | SuccessRate | Avg ms | P50 | P95 | P99 |")
$md.Add("|---|---:|---:|---:|---:|---:|---:|")
foreach ($item in $byScenario) {
    $md.Add("| $($item.scenario) | $($item.samples) | $($item.successRate)% | $($item.avgMs) | $($item.p50Ms) | $($item.p95Ms) | $($item.p99Ms) |")
}
$md.Add("")
$md.Add("## Failure Categories")
$md.Add("")
$md.Add("| Category | Count |")
$md.Add("|---|---:|")
foreach ($item in $byCategory) {
    $md.Add("| $($item.category) | $($item.count) |")
}
$md | Set-Content $mdFile -Encoding UTF8

Write-Host ""
Write-Host "=== Mixed Load Test Result ===" -ForegroundColor Green
Write-Host "Duration: $($summary.durationSec)s"
Write-Host "QPS: $($summary.qps)"
Write-Host "Success: $($summary.success) / $($summary.requests) ($($summary.successRate)%)"
Write-Host "Latency avg/p50/p95/p99: $($summary.avgMs) / $($summary.p50Ms) / $($summary.p95Ms) / $($summary.p99Ms) ms"
Write-Host "Report JSON: $jsonFile"
Write-Host "Report MD  : $mdFile"
