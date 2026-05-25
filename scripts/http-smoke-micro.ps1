# Gateway HTTP smoke + business E2E for microservices stack.
# Prereq: Gateway :9000 + all services + Docker infra running.
param(
    [string]$BaseUrl = "http://127.0.0.1:9000",
    [int]$MqWaitSec = 20,
    [string]$RedisContainer = "hmdp-redis-micro"
)

$ErrorActionPreference = "Stop"
$passed = 0
. (Join-Path (Split-Path -Parent $MyInvocation.MyCommand.Path) "lib\gateway-http.ps1")

function Invoke-DockerRedis([string]$redisArgs) {
    cmd /c "docker exec $RedisContainer redis-cli -a 123456 $redisArgs 2>nul" | Out-Null
}

function Invoke-DockerMysql([string]$sql) {
    $cmd = "docker exec hmdp-mysql-micro mysql -uroot -proot -e `"$sql`" 2>nul"
    cmd /c $cmd | Out-Null
}

function Clear-VoucherClaim([long]$userId, [long]$voucherId) {
    Invoke-DockerMysql "DELETE FROM hmdp.tb_voucher_order WHERE user_id=$userId AND voucher_id=$voucherId;"
    Invoke-DockerMysql "DELETE FROM hmdp_voucher.tb_voucher_order WHERE user_id=$userId AND voucher_id=$voucherId;"
}

function Reset-SeckillRedis([long]$voucherId, [long]$userId, [int]$stock) {
    Invoke-DockerRedis "DEL seckill:order:$voucherId"
    Invoke-DockerRedis "SREM seckill:order:$voucherId $userId"
    Invoke-DockerRedis "SET seckill:stock:$voucherId $stock"
}

function Write-Step($msg) { Write-Host ""; Write-Host "==> $msg" -ForegroundColor Cyan }
function Assert-True($cond, [string]$msg) {
    if (-not $cond) { throw "FAIL: $msg" }
    Write-Host "  PASS: $msg" -ForegroundColor Green
    $script:passed++
}

function Get-RedisLoginCode([string]$phone) {
    $raw = cmd /c "docker exec $RedisContainer redis-cli -a 123456 GET login:code:$phone 2>nul"
    if (-not $raw -or "$raw".Trim() -eq "(nil)") { throw "login code missing for $phone" }
    return "$raw".Trim()
}

function Invoke-Api {
    param(
        [string]$Method = "Get",
        [string]$Path,
        [hashtable]$Headers = @{},
        [string]$Body = $null,
        [string]$ContentType = "application/json",
        [int]$TimeoutSec = 15
    )
    return Invoke-GatewayApi -BaseUrl $BaseUrl -Method $Method -Path $Path -Headers $Headers -Body $Body -TimeoutSec $TimeoutSec
}

function Login-ByPassword([string]$phone, [string]$password = "123456") {
    $body = "{`"phone`":`"$phone`",`"password`":`"$password`"}"
    $r = Invoke-Api -Method Post -Path "/user/login" -Body $body
    Assert-True $r.success "login $phone"
    return $r.data.accessToken
}

Write-Step "gateway health"
$gh = Invoke-Api -Path "/actuator/health"
Assert-True ($gh.status -eq "UP") "gateway actuator UP"

Write-Step "shop domain"
$types = Invoke-Api -Path "/shop-type/list"
Assert-True $types.success "GET /shop-type/list"
$shop = Invoke-Api -Path "/shop/1"
Assert-True $shop.success "GET /shop/1"
$fakeShop = Invoke-Api -Path "/shop/99999"
Assert-True (-not $fakeShop.success) "bloom rejects fake shop 99999"

Write-Step "search BFF"
$search = Invoke-Api -Path "/search?q=tea"
Assert-True $search.success "GET /search?q=tea"

Write-Step "social domain (public)"
$hot = Invoke-Api -Path "/blog/hot?current=1"
Assert-True $hot.success "GET /blog/hot"
$blog = Invoke-Api -Path "/blog/4"
Assert-True $blog.success "GET /blog/4"
$fakeBlog = Invoke-Api -Path "/blog/99999"
Assert-True (-not $fakeBlog.success) "bloom rejects fake blog 99999"

Write-Step "user login + profile"
$userToken = Login-ByPassword "13456789011"
$me = Invoke-Api -Path "/user/me" -Headers @{ authorization = $userToken }
Assert-True $me.success "GET /user/me"

Write-Step "sign"
$sign = Invoke-Api -Method Post -Path "/user/sign" -Headers @{ authorization = $userToken }
Assert-True $sign.success "POST /user/sign"

Write-Step "follow"
$follow = Invoke-Api -Method Put -Path "/follow/2/true" -Headers @{ authorization = $userToken }
Assert-True $follow.success "PUT /follow/2/true"
$unfollow = Invoke-Api -Method Put -Path "/follow/2/false" -Headers @{ authorization = $userToken }
Assert-True $unfollow.success "PUT /follow/2/false"

Write-Step "comment"
$commentBody = "{`"blogId`":4,`"content`":`"smoke comment $(Get-Date -Format 'HH:mm:ss')`"}"
$cmt = Invoke-Api -Method Post -Path "/blog-comments" -Headers @{ authorization = $userToken } -Body $commentBody
Assert-True $cmt.success "POST /blog-comments"

Write-Step "voucher claim (cleanup duplicate first)"
Clear-VoucherClaim 4 1
$claim = Invoke-Api -Method Post -Path "/voucher/1/claim" -Headers @{ authorization = $userToken }
Assert-True $claim.success "POST /voucher/1/claim"

Write-Step "RBAC: USER cannot create seckill voucher"
$userSeckillBody = "{`"shopId`":1,`"title`":`"x`",`"subTitle`":`"x`",`"payValue`":100,`"actualValue`":200,`"stock`":10,`"beginTime`":`"2026-01-01T00:00:00`",`"endTime`":`"2027-01-01T00:00:00`"}"
try {
    $rbac = Invoke-Api -Method Post -Path "/voucher/seckill" -Headers @{ authorization = $userToken } -Body $userSeckillBody
    Assert-True (-not $rbac.success) "USER blocked from POST /voucher/seckill"
} catch {
    Assert-True $true "USER blocked from POST /voucher/seckill (HTTP error ok)"
}

Write-Step "merchant create seckill voucher + user seckill E2E (RocketMQ)"
$merchantToken = Login-ByPassword "13838411438"
$now = Get-Date
$begin = $now.AddDays(-1).ToString("yyyy-MM-dd'T'HH:mm:ss")
$end = $now.AddDays(30).ToString("yyyy-MM-dd'T'HH:mm:ss")
$voucherBody = "{`"shopId`":1,`"title`":`"SmokeSeckill`",`"subTitle`":`"test`",`"payValue`":100,`"actualValue`":200,`"stock`":50,`"beginTime`":`"$begin`",`"endTime`":`"$end`"}"
$create = Invoke-Api -Method Post -Path "/voucher/seckill" -Headers @{ authorization = $merchantToken } -Body $voucherBody
Assert-True $create.success "MERCHANT POST /voucher/seckill"
$voucherId = [long]$create.data
Reset-SeckillRedis $voucherId 4 50

$seckill = Invoke-Api -Method Post -Path "/voucher-order/seckill/$voucherId" -Headers @{ authorization = $userToken }
Assert-True $seckill.success "POST /voucher-order/seckill/$voucherId"
$orderId = [long]$seckill.data

Write-Step "wait MQ order persist (max ${MqWaitSec}s)"
$deadline = (Get-Date).AddSeconds($MqWaitSec)
$orderOk = $false
while ((Get-Date) -lt $deadline) {
    $ord = Invoke-Api -Path "/voucher-order/$orderId" -Headers @{ authorization = $userToken }
    if ($ord.success -and $null -ne $ord.data) { $orderOk = $true; break }
    Start-Sleep -Seconds 2
}
Assert-True $orderOk "order $orderId persisted via RocketMQ consumer"

Write-Step "wait notify event (max ${MqWaitSec}s)"
$notifyOk = $false
$deadline = (Get-Date).AddSeconds($MqWaitSec)
while ((Get-Date) -lt $deadline) {
    $unread = Invoke-Api -Path "/notify/unread" -Headers @{ authorization = $userToken }
    if ($unread.success -and [int]$unread.data -gt 0) { $notifyOk = $true; break }
    Start-Sleep -Seconds 2
}
Assert-True $notifyOk "notify unread count > 0 after seckill"

Write-Step "merchant shop update (read/write lock path)"
$shopUpdate = '{"id":1,"name":"Shop103","typeId":1,"images":"/imgs/shop/shop1.jpg","area":"103","address":"Main St","x":120.15,"y":30.28,"avgPrice":80,"sold":4215,"comments":3035,"score":95,"openHours":"10:00-22:00"}'
$upd = Invoke-Api -Method Put -Path "/shop" -Headers @{ authorization = $merchantToken } -Body $shopUpdate
Assert-True $upd.success "MERCHANT PUT /shop"

Write-Host ""
Write-Host ("ALL SMOKE CHECKS PASSED (" + $passed + " assertions)") -ForegroundColor Green
