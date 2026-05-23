# Nginx proxy E2E: login -> blog detail -> post comment
# Prereq: backend :8081, MySQL, Redis; run nginx.exe from nginx-1.18.0
$ErrorActionPreference = "Stop"
$base = "http://127.0.0.1:8080/api"
$phone = "13456789011"

Write-Host "== 1. send code =="
Invoke-RestMethod -Method Post -Uri "$base/user/code?phone=$phone" | Out-Null

$redisCli = "J:\CBLFreeProject\12306\.tools\redis-5.0\redis-cli.exe"
$code = & $redisCli -p 16379 -a 123456 GET "login:code:$phone"
if (-not $code) { throw "login code not found in Redis" }
Write-Host "code: $code"

Write-Host "== 2. login =="
$loginBody = @{ phone = $phone; code = $code } | ConvertTo-Json
$login = Invoke-RestMethod -Method Post -Uri "$base/user/login" -ContentType "application/json" -Body $loginBody
if (-not $login.success) { throw "login failed: $($login.errorMsg)" }
$token = $login.data.accessToken
if (-not $token) { $token = $login.data }
Write-Host "login ok, token length: $($token.Length)"

Write-Host "== 3. blog detail =="
$blog = Invoke-RestMethod -Method Get -Uri "$base/blog/4"
if (-not $blog.success) { throw "blog detail failed" }
Write-Host "blog title: $($blog.data.title)"

Write-Host "== 4. post comment =="
$commentBody = @{ blogId = 4; content = "nginx e2e comment $(Get-Date -Format 'HH:mm:ss')" } | ConvertTo-Json
$headers = @{ authorization = $token }
$comment = Invoke-RestMethod -Method Post -Uri "$base/blog-comments" -ContentType "application/json" -Body $commentBody -Headers $headers
if (-not $comment.success) { throw "post comment failed: $($comment.errorMsg)" }
Write-Host "comment id: $($comment.data)"

Write-Host ""
Write-Host "PASS: nginx 8080/api proxy chain works"
