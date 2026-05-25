# Nginx proxy E2E: login -> blog detail -> post comment
# Prereq: Gateway :9000 + microservices; nginx.exe from nginx-1.18.0
param(
    [string]$Base = "http://127.0.0.1:8080/api",
    [string]$Phone = "13456789011",
    [string]$Password = "123456"
)

$ErrorActionPreference = "Stop"
. (Join-Path (Split-Path -Parent $MyInvocation.MyCommand.Path) "lib\gateway-http.ps1")

Write-Host "== 1. login (password) =="
$loginBody = "{`"phone`":`"$Phone`",`"password`":`"$Password`"}"
$login = Invoke-GatewayApi -BaseUrl $Base -Method Post -Path "/user/login" -Body $loginBody -TimeoutSec 15
if (-not $login.success) { throw "login failed: $($login.errorMsg)" }
$token = $login.data.accessToken
if (-not $token) { throw "login token missing" }
Write-Host "login ok, token length: $($token.Length)"

Write-Host "== 2. blog detail =="
$blog = Invoke-GatewayApi -BaseUrl $Base -Path "/blog/4" -TimeoutSec 15
if (-not $blog.success) { throw "blog detail failed" }
Write-Host "blog title: $($blog.data.title)"

Write-Host "== 3. post comment =="
$commentBody = "{`"blogId`":4,`"content`":`"nginx e2e comment $(Get-Date -Format 'HH:mm:ss')`"}"
$comment = Invoke-GatewayApi -BaseUrl $Base -Method Post -Path "/blog-comments" -Body $commentBody `
    -Headers @{ authorization = $token } -TimeoutSec 15
if (-not $comment.success) { throw "post comment failed: $($comment.errorMsg)" }
Write-Host "comment id: $($comment.data)"

Write-Host ""
Write-Host "PASS: nginx 8080/api -> Gateway 9000 chain works"
