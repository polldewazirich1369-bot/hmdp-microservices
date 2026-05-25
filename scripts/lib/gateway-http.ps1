# curl-based HTTP helper for Spring Cloud Gateway (avoids Invoke-RestMethod hangs on Netty).
function Invoke-GatewayApi {
    param(
        [Parameter(Mandatory = $true)][string]$BaseUrl,
        [string]$Method = "GET",
        [Parameter(Mandatory = $true)][string]$Path,
        [hashtable]$Headers = @{},
        [string]$Body = $null,
        [int]$TimeoutSec = 15
    )

    $uri = if ($Path.StartsWith("http")) { $Path } else { "$BaseUrl$Path" }
    $curlMethod = $Method.ToUpperInvariant()
    $args = @("-s", "-S", "--max-time", "$TimeoutSec", "-X", $curlMethod, $uri)

    foreach ($key in $Headers.Keys) {
        if ($null -ne $Headers[$key] -and "$($Headers[$key])".Length -gt 0) {
            $args += @("-H", "${key}: $($Headers[$key])")
        }
    }

    $bodyFile = $null
    $outFile = $null
    try {
        if ($Body) {
            $bodyFile = [System.IO.Path]::GetTempFileName()
            [System.IO.File]::WriteAllText($bodyFile, $Body, [System.Text.UTF8Encoding]::new($false))
            $args += @("-H", "Content-Type: application/json; charset=utf-8", "--data-binary", "@$bodyFile")
        }

        $outFile = [System.IO.Path]::GetTempFileName()
        $args += @("-o", $outFile, "-w", "%{http_code}")

        $meta = & curl.exe @args 2>$null
        if ($LASTEXITCODE -ne 0) {
            throw "curl $curlMethod $Path failed (exit $LASTEXITCODE)"
        }
        $raw = [System.IO.File]::ReadAllText($outFile, [System.Text.UTF8Encoding]::new($false))
        if ([string]::IsNullOrWhiteSpace($raw)) {
            throw "curl $curlMethod $Path returned empty body (HTTP $meta)"
        }
        return ($raw | ConvertFrom-Json)
    } finally {
        if ($bodyFile -and (Test-Path $bodyFile)) {
            Remove-Item $bodyFile -Force -ErrorAction SilentlyContinue
        }
        if ($outFile -and (Test-Path $outFile)) {
            Remove-Item $outFile -Force -ErrorAction SilentlyContinue
        }
    }
}

function Test-GatewayHealthUp {
    param(
        [int]$Port = 9000,
        [int]$TimeoutSec = 5
    )
    $outFile = $null
    try {
        $outFile = [System.IO.Path]::GetTempFileName()
        $code = curl.exe -s -S --max-time $TimeoutSec -o $outFile -w "%{http_code}" "http://127.0.0.1:$Port/actuator/health" 2>$null
        if ($LASTEXITCODE -ne 0 -or $code -ne "200") {
            return $false
        }
        $raw = [System.IO.File]::ReadAllText($outFile, [System.Text.UTF8Encoding]::new($false))
        return ((($raw | ConvertFrom-Json).status) -eq "UP")
    } catch {
        return $false
    } finally {
        if ($outFile -and (Test-Path $outFile)) {
            Remove-Item $outFile -Force -ErrorAction SilentlyContinue
        }
    }
}
