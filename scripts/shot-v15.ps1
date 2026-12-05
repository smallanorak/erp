# v1.5.0 专项截图：首启向导 / 多单位物料 / 报表导出按钮
# 依赖：后端 8088、前端 5173（dev），Edge headless + CDP

param(
    [string]$BaseUrl = 'http://localhost:5173',
    [string]$OutDir = (Join-Path $PSScriptRoot '..\docs\screenshots')
)

$ErrorActionPreference = 'Stop'
$OutDir = (Resolve-Path -LiteralPath (New-Item -ItemType Directory -Force -Path $OutDir)).Path

$edge = @(
    "$env:ProgramFiles\Microsoft\Edge\Application\msedge.exe",
    "${env:ProgramFiles(x86)}\Microsoft\Edge\Application\msedge.exe"
) | Where-Object { Test-Path -LiteralPath $_ } | Select-Object -First 1
if (-not $edge) { throw '找不到 msedge.exe' }

$profile = Join-Path $env:TEMP 'liteerp-shot-v15-profile'
$proc = Start-Process -FilePath $edge -PassThru -WindowStyle Hidden -ArgumentList @(
    '--headless=new', '--disable-gpu', '--hide-scrollbars', '--no-first-run',
    '--remote-allow-origins=*', '--remote-debugging-port=9334',
    "--user-data-dir=$profile", '--window-size=1600,1000', "$BaseUrl/#/login"
)
Start-Sleep -Seconds 5

try {
    $pages = @(Invoke-RestMethod 'http://127.0.0.1:9334/json/list' | Where-Object { $_.type -eq 'page' })
    $target = @($pages | Where-Object { $_.url -like '*5173*' })[0]
    if (-not $target) { $target = @($pages)[0] }
    $wsUrl = @($target.webSocketDebuggerUrl)[0]
    $ws = [System.Net.WebSockets.ClientWebSocket]::new()
    $ws.ConnectAsync([Uri]$wsUrl, [Threading.CancellationToken]::None).GetAwaiter().GetResult()

    $script:seq = 0
    function Send-Cdp([string]$method, $params = @{}) {
        $script:seq++
        $mine = $script:seq
        $json = @{ id = $mine; method = $method; params = $params } | ConvertTo-Json -Depth 20 -Compress
        $bytes = [Text.Encoding]::UTF8.GetBytes($json)
        $ws.SendAsync([ArraySegment[byte]]::new($bytes), 'Text', $true, [Threading.CancellationToken]::None).GetAwaiter().GetResult()
        $buf = New-Object byte[] 65536
        while ($true) {
            $sb = [Text.StringBuilder]::new()
            while ($true) {
                $cts = [Threading.CancellationTokenSource]::new(60000)
                $res = $ws.ReceiveAsync([ArraySegment[byte]]::new($buf), $cts.Token).GetAwaiter().GetResult()
                [void]$sb.Append([Text.Encoding]::UTF8.GetString($buf, 0, $res.Count))
                if ($res.EndOfMessage) { break }
            }
            $msg = $sb.ToString() | ConvertFrom-Json
            if ($msg.id -eq $mine) { return $msg }
        }
    }

    function Shot([string]$name) {
        $r = Send-Cdp 'Page.captureScreenshot' @{ format = 'png'; captureBeyondViewport = $false }
        $path = Join-Path $OutDir "$name.png"
        [IO.File]::WriteAllBytes($path, [Convert]::FromBase64String($r.result.data))
        Write-Host "  + $name.png"
    }

    function Login([string]$user, [string]$pass) {
        $js = @"
(async () => {
  localStorage.clear();
  const r = await fetch('/api/auth/login', {
    method: 'POST', headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username: '$user', password: '$pass' })
  });
  const j = await r.json();
  if (!j.data || !j.data.token) return 'FAIL ' + JSON.stringify(j).slice(0, 200);
  localStorage.setItem('liteerp_token', j.data.token);
  localStorage.setItem('liteerp_user', JSON.stringify(j.data.user));
  return 'OK';
})()
"@
        $res = Send-Cdp 'Runtime.evaluate' @{ expression = $js; awaitPromise = $true; returnByValue = $true }
        Start-Sleep -Seconds 2
        Send-Cdp 'Runtime.evaluate' @{ expression = "location.hash = '#/dashboard'; location.reload()" } | Out-Null
        Start-Sleep -Seconds 8
        Write-Host "  login($user): $($res.result.result.value)"
    }

    function Goto([string]$hash, [int]$waitSec = 5) {
        Send-Cdp 'Runtime.evaluate' @{ expression = "location.hash = '#$hash'" } | Out-Null
        Start-Sleep -Seconds $waitSec
    }

    Send-Cdp 'Page.enable' | Out-Null

    # 1) 空租户：看板应自动弹首启向导
    Login 'fresh_admin' 'fresh123456'
    Shot '09-setup-wizard'

    # 2) 默认账套：物料档案（副单位列）与报表页（导出按钮）
    Login 'admin' 'admin123'
    Goto '/md/materials' 5
    Shot '10-materials-unit'
    Goto '/fin/reports' 7
    Shot '11-reports-export'
}
finally {
    if ($ws) { $ws.Dispose() }
    if ($proc -and -not $proc.HasExited) { $proc.Kill() }
}

Write-Host "截图完成 -> $OutDir"