# v1.6 前端回归：按需引入之后，页面必须真的能渲染（"构建成功"不算数）
#
# 断言四件事：
#   1. 登录页有账号/密码/账套编码三个输入，且不预填任何口令
#   2. 登录后看板渲染出 KPI 卡与菜单
#   3. 物料档案表格有行、图标没丢
#   4. 系统设置页有"下载备份包"入口
# 任一步控制台有 error 或断言不成立，以非 0 退出。
#
# 建议对着构建产物跑（比 dev 更接近用户实际拿到的包）：
#   python scripts/preview_server.py --port 4180
#   pwsh scripts/verify-ui.ps1 -BaseUrl http://127.0.0.1:4180

param(
    [string]$BaseUrl = 'http://127.0.0.1:4180',
    [string]$OutDir = (Join-Path $PSScriptRoot '..\docs\screenshots'),
    [int]$Port = 9340,
    # 对着空库跑时打开：断言首启向导出现，并真的把样例数据导进去
    [switch]$WizardCheck
)

$ErrorActionPreference = 'Stop'
$OutDir = (Resolve-Path -LiteralPath (New-Item -ItemType Directory -Force -Path $OutDir)).Path

$edge = @(
    "$env:ProgramFiles\Microsoft\Edge\Application\msedge.exe",
    "${env:ProgramFiles(x86)}\Microsoft\Edge\Application\msedge.exe"
) | Where-Object { Test-Path -LiteralPath $_ } | Select-Object -First 1
if (-not $edge) { throw '找不到 msedge.exe' }

# 每次从干净 profile 起：上次跑完 localStorage 还留着 token，
# /#/login 会被路由守卫重定向到看板，登录页就永远拍不到
$profile = Join-Path $env:TEMP "liteerp-ui-check-$Port"
if (Test-Path -LiteralPath $profile) { Remove-Item -LiteralPath $profile -Recurse -Force }

$proc = Start-Process -FilePath $edge -PassThru -WindowStyle Hidden -ArgumentList @(
    '--headless=new', '--disable-gpu', '--hide-scrollbars', '--no-first-run',
    '--remote-allow-origins=*', "--remote-debugging-port=$Port",
    "--user-data-dir=$profile", '--window-size=1440,900', 'about:blank'
)
Start-Sleep -Seconds 5

$errors = New-Object System.Collections.Generic.List[string]
$ws = $null

try {
    # 显式开一个目标标签页：Edge 的 /json/list 里排在前面的可能是内置页
    $target = Invoke-RestMethod -Method Put "http://127.0.0.1:$Port/json/new?$([uri]::EscapeDataString($BaseUrl))"
    Start-Sleep -Seconds 2

    $ws = [System.Net.WebSockets.ClientWebSocket]::new()
    $ws.ConnectAsync([Uri]@($target.webSocketDebuggerUrl)[0], [Threading.CancellationToken]::None).GetAwaiter().GetResult()

    $script:seq = 0
    function Send-Cdp([string]$method, $params = @{}) {
        $script:seq++
        $mine = $script:seq
        $json = @{ id = $mine; method = $method; params = $params } | ConvertTo-Json -Depth 20 -Compress
        $bytes = [Text.Encoding]::UTF8.GetBytes($json)
        $ws.SendAsync([ArraySegment[byte]]::new($bytes), 'Text', $true, [Threading.CancellationToken]::None).GetAwaiter().GetResult()
        $buf = New-Object byte[] 131072
        while ($true) {
            $sb = [Text.StringBuilder]::new()
            while ($true) {
                $cts = [Threading.CancellationTokenSource]::new(60000)
                $res = $ws.ReceiveAsync([ArraySegment[byte]]::new($buf), $cts.Token).GetAwaiter().GetResult()
                [void]$sb.Append([Text.Encoding]::UTF8.GetString($buf, 0, $res.Count))
                if ($res.EndOfMessage) { break }
            }
            $msg = $sb.ToString() | ConvertFrom-Json
            if ($msg.method -eq 'Runtime.consoleAPICalled' -and $msg.params.type -eq 'error') {
                $text = ($msg.params.args | ForEach-Object { $_.value }) -join ' '
                if ($text) { $errors.Add($text) }
            }
            if ($msg.method -eq 'Runtime.exceptionThrown') {
                $errors.Add('EXCEPTION: ' + $msg.params.exceptionDetails.text)
            }
            if ($msg.id -eq $mine) { return $msg }
        }
    }

    function Eval([string]$expr, [bool]$await = $false) {
        $r = Send-Cdp 'Runtime.evaluate' @{ expression = $expr; returnByValue = $true; awaitPromise = $await }
        return $r.result.result.value
    }

    function Shot([string]$name) {
        $r = Send-Cdp 'Page.captureScreenshot' @{ format = 'png'; captureBeyondViewport = $false }
        [IO.File]::WriteAllBytes((Join-Path $OutDir "$name.png"), [Convert]::FromBase64String($r.result.data))
        Write-Host "  截图 $name.png"
    }

    Send-Cdp 'Page.enable' | Out-Null
    Send-Cdp 'Runtime.enable' | Out-Null
    Start-Sleep -Seconds 4

    # 1) 登录页
    $loginCheck = ''
    for ($i = 0; $i -lt 10; $i++) {
        $loginCheck = Eval @'
(() => {
  const inputs = [...document.querySelectorAll('input')].map(i => i.value)
  return JSON.stringify({
    inputs: inputs.length,
    prefilled: inputs.filter(v => v && v.length > 0),
    hasTenant: document.body.innerText.includes('账套编码')
  })
})()
'@
        if ($loginCheck -match '"inputs":[1-9]') { break }
        Start-Sleep -Seconds 2
    }
    Write-Host "  登录页: $loginCheck"
    if ($loginCheck -notmatch '"inputs":3' -or $loginCheck -notmatch '"hasTenant":true') {
        $errors.Add("登录页断言失败: $loginCheck")
    }
    if ($loginCheck -notmatch '"prefilled":\[\]') {
        $errors.Add("登录页仍在预填口令: $loginCheck")
    }
    Shot '01-login'

    # 2) 登录 → 看板
    $login = $null
    try {
        $login = Invoke-RestMethod -Method Post -Uri "$BaseUrl/api/auth/login" -ContentType 'application/json' `
            -Body (@{ username = 'admin'; password = 'admin123' } | ConvertTo-Json)
    }
    catch {
        $errors.Add("登录接口失败: $($_.Exception.Message)")
    }
    if ($login -and $login.data.token) {
        $tokenJson = $login.data.token | ConvertTo-Json -Compress
        $userJson = $login.data.user | ConvertTo-Json -Compress -Depth 10
        Eval "localStorage.setItem('liteerp_token', $tokenJson); localStorage.setItem('liteerp_user', '$($userJson -replace "'", "\'")')" | Out-Null
        Write-Host "  登录: OK"
    }
    else {
        $errors.Add("登录返回异常: $($login | ConvertTo-Json -Depth 5 -Compress)")
    }
    # 刷新放到单独的 evaluate：reload 会把当前执行上下文连同返回值一起销毁
    Eval "location.hash = '#/dashboard'; location.reload()" | Out-Null
    Start-Sleep -Seconds 6

    $dash = Eval 'JSON.stringify({ cards: document.querySelectorAll(".stat-card").length, menu: document.querySelectorAll(".el-menu-item, .el-sub-menu").length })'
    Write-Host "  看板: $dash"
    if ($dash -notmatch '"cards":8') { $errors.Add("看板 KPI 卡不是 8 张: $dash") }
    if ($dash -notmatch '"menu":([2-9]\d|\d{3})') { $errors.Add("左侧菜单项偏少: $dash") }
    Shot '02-dashboard'

    # 2b) 空库专用：首启向导必须自己弹出来，且"导入一套样例数据"点下去真的能落地
    #     非空库跑这套断言会误报，所以做成开关，默认只跑常规回归
    if ($WizardCheck) {
        Start-Sleep -Seconds 2
        $wiz = Eval 'JSON.stringify({ dialog: !!document.querySelector(".el-dialog"), sample: document.body.innerText.includes("导入一套样例数据") })'
        Write-Host "  首启向导: $wiz"
        if ($wiz -notmatch '"dialog":true') { $errors.Add("空库没有弹出首启向导: $wiz") }
        if ($wiz -notmatch '"sample":true') { $errors.Add("首启向导缺少导入样例入口: $wiz") }
        Shot '09-setup-wizard'

        $clicked = Eval '(() => { const b = [...document.querySelectorAll(".el-dialog button")].find(x => x.innerText.includes("导入样例")); if (!b) return "no-button"; b.click(); return "clicked" })()'
        Start-Sleep -Seconds 2
        $confirmed = Eval '(() => { const b = [...document.querySelectorAll(".el-message-box button")].find(x => x.innerText.includes("导入")); if (!b) return "no-confirm"; b.click(); return "clicked" })()'
        Start-Sleep -Seconds 10
        Write-Host "  导入样例: $clicked / $confirmed"
        if ($clicked -ne 'clicked') { $errors.Add("点不到导入样例按钮: $clicked") }
        if ($confirmed -ne 'clicked') { $errors.Add("确认弹窗点不到导入: $confirmed") }

        if ($login -and $login.data.token) {
            $auth = @{ Authorization = "Bearer $($login.data.token)" }
            $overview = (Invoke-RestMethod -Uri "$BaseUrl/api/fin/reports/overview" -Headers $auth).data
            $stock = (Invoke-RestMethod -Uri "$BaseUrl/api/inv/stocks?page=1&size=1" -Headers $auth).data.total
            Write-Host "  样例落地: 销售额=$($overview.salesAmount) 库存行=$stock"
            if ([double]$overview.salesAmount -le 0) { $errors.Add("导入样例后销售额仍为 0: $($overview.salesAmount)") }
            if ([int]$stock -le 0) { $errors.Add("导入样例后库存仍为空: $stock") }
        }
    }

    # 3) 物料档案
    Eval "location.hash = '#/md/materials'" | Out-Null
    Start-Sleep -Seconds 4
    $table = Eval 'JSON.stringify({ rows: document.querySelectorAll(".el-table__body-wrapper tr").length, icons: document.querySelectorAll(".el-icon svg").length, hasMinPrice: document.body.innerText.includes("最低售价") })'
    Write-Host "  物料: $table"
    if ($table -notmatch '"rows":[1-9]') { $errors.Add("物料表格没有行: $table") }
    if ($table -notmatch '"icons":[1-9]') { $errors.Add("图标没有渲染: $table") }
    if ($table -notmatch '"hasMinPrice":true') { $errors.Add("物料档案缺少最低售价列: $table") }
    Shot '10-materials-unit'

    # 3b) 销售订单：选了客户就得带出授信，否则闸门等于隐形的
    # 授信行只在「已选客户且额度 > 0」时渲染，所以先给首个客户设一个额度，再在弹窗里真选一次客户。
    $token = (Invoke-RestMethod -Uri "$BaseUrl/api/auth/login" -Method Post -ContentType 'application/json' `
            -Body (@{ username = 'admin'; password = 'admin123' } | ConvertTo-Json)).data.token
    $auth = @{ Authorization = "Bearer $token" }
    $customer = (Invoke-RestMethod -Uri "$BaseUrl/api/md/customers?page=1&size=1" -Headers $auth).data.records[0]
    if ($customer) {
        $customer.creditLimit = 200000
        Invoke-RestMethod -Uri "$BaseUrl/api/md/customers" -Method Post -Headers $auth -ContentType 'application/json' `
            -Body ($customer | ConvertTo-Json -Depth 8) | Out-Null
    } else {
        $errors.Add("销售订单授信校验缺少客户数据")
    }
    Eval "location.hash = '#/sal/orders'" | Out-Null
    Start-Sleep -Seconds 4
    $opened = Eval '(() => { const b = [...document.querySelectorAll("button")].find(x => x.innerText.includes("新建")); if (!b) return "no-button"; b.click(); return "clicked" })()'
    Start-Sleep -Seconds 3
    # 点开「客户」下拉并选第一项：授信是选客户之后的联动结果，空表单里本来就不该有这行
    $picked = Eval '(() => { const d = document.querySelector(".el-dialog"); if (!d) return "no-dialog"; const sel = d.querySelector(".el-select input"); if (!sel) return "no-select"; sel.click(); return "opened" })()'
    Start-Sleep -Seconds 2
    $chosen = Eval '(() => { const it = document.querySelector(".el-select-dropdown__item"); if (!it) return "no-option"; it.click(); return "picked" })()'
    Start-Sleep -Seconds 3
    # 最低售价提示只在「选了物料且报价低于限价」时才出现，空表单里查不到；
    # 最低售价字段本身由 3) 物料档案的 hasMinPrice 断言覆盖，这里只验授信与表单可保存。
    $gate = Eval 'JSON.stringify({ opened: !!document.querySelector(".el-dialog"), credit: document.body.innerText.includes("授信"), saveBtn: [...document.querySelectorAll(".el-dialog button")].some(b => b.innerText.includes("保存草稿")) })'
    Write-Host "  销售订单: $opened / $picked / $chosen / $gate"
    if ($opened -ne 'clicked') { $errors.Add("销售订单页找不到新建按钮: $opened") }
    if ($chosen -ne 'picked') { $errors.Add("销售订单弹窗选不到客户: $picked / $chosen") }
    if ($gate -notmatch '"credit":true') { $errors.Add("销售订单选了客户仍没显示授信: $gate") }
    if ($gate -notmatch '"saveBtn":true') { $errors.Add("销售订单表单缺少保存草稿按钮: $gate") }
    Shot '13-credit-floor'

    # 3b-2) 采购订单：编辑弹窗拆成子组件后，供应商和明细表仍在
    Eval "location.hash = '#/pur/orders'" | Out-Null
    Start-Sleep -Seconds 4
    $purOpened = Eval '(() => { const b = [...document.querySelectorAll("button")].find(x => x.innerText.includes("新建")); if (!b) return "no-button"; b.click(); return "clicked" })()'
    Start-Sleep -Seconds 3
    $purForm = Eval 'JSON.stringify({ opened: !!document.querySelector(".el-dialog"), supplier: document.body.innerText.includes("供应商"), addRow: [...document.querySelectorAll(".el-dialog button")].some(b => b.innerText.includes("添加明细行")), saveBtn: [...document.querySelectorAll(".el-dialog button")].some(b => b.innerText.includes("保存草稿")) })'
    Write-Host "  采购订单: $purOpened / $purForm"
    if ($purOpened -ne 'clicked') { $errors.Add("采购订单页找不到新建按钮: $purOpened") }
    if ($purForm -notmatch '"supplier":true') { $errors.Add("采购订单表单没有供应商字段: $purForm") }
    if ($purForm -notmatch '"addRow":true') { $errors.Add("采购订单表单缺少添加明细行: $purForm") }
    if ($purForm -notmatch '"saveBtn":true') { $errors.Add("采购订单表单缺少保存草稿按钮: $purForm") }

    # 3c) 经营报表：库龄与趋势图必须在页面上（接口做了、页面没入口，等于没做）
    Eval "location.hash = '#/fin/reports'" | Out-Null
    Start-Sleep -Seconds 6
    $tabs = Eval 'JSON.stringify([...document.querySelectorAll(".el-tabs__item")].map(t => t.innerText.trim()))'
    Write-Host "  报表页签: $tabs"
    if ($tabs -notmatch '今日') { $errors.Add("报表页缺少今日页签: $tabs") }
    $today = Eval 'JSON.stringify({ active: (document.querySelector(".el-tabs__item.is-active") || {}).innerText, sales: document.body.innerText.includes("今日销售额"), overdue: document.body.innerText.includes("逾期应收金额最大的三笔"), expiring: document.body.innerText.includes("30 天内到期批次") })'
    Write-Host "  今日视角: $today"
    if ($today -notmatch '"sales":true') { $errors.Add("今日页签没有今日销售额: $today") }
    if ($today -notmatch '"overdue":true') { $errors.Add("今日页签缺少逾期应收 Top3: $today") }
    if ($today -notmatch '"expiring":true') { $errors.Add("今日页签缺少临期批次: $today") }
    Shot '16-reports-today'
    if ($tabs -notmatch '库龄分析') { $errors.Add("报表页缺少库龄分析页签: $tabs") }
    if ($tabs -notmatch '月度趋势') { $errors.Add("报表页缺少月度趋势页签: $tabs") }

    $clicked = Eval '(() => { const t = [...document.querySelectorAll(".el-tabs__item")].find(x => x.innerText.includes("库龄分析")); if (!t) return "no-tab"; t.click(); return "clicked" })()'
    Start-Sleep -Seconds 3
    $aging = Eval 'JSON.stringify({ buckets: ["0-30天","31-60天","61-90天","90天以上"].filter(t => document.body.innerText.includes(t)), rows: document.querySelectorAll(".el-table__body-wrapper tr").length, total: document.body.innerText.includes("占比") })'
    Write-Host "  库龄: $clicked / $aging"
    if ($clicked -ne 'clicked') { $errors.Add("点不到库龄分析页签: $clicked") }
    if ($aging -notmatch '"buckets":\["0-30天","31-60天","61-90天","90天以上"\]') { $errors.Add("库龄四档没凑齐: $aging") }
    if ($aging -notmatch '"total":true') { $errors.Add("库龄卡片缺少占比: $aging") }
    Shot '14-aging'

    $clicked = Eval '(() => { const t = [...document.querySelectorAll(".el-tabs__item")].find(x => x.innerText.includes("月度趋势")); if (!t) return "no-tab"; t.click(); return "clicked" })()'
    Start-Sleep -Seconds 3
    $trend = Eval 'JSON.stringify({ canvas: document.querySelectorAll(".echart canvas").length, rows: document.querySelectorAll(".el-table__body-wrapper tr").length, head: document.body.innerText.includes("近 6 个月") })'
    Write-Host "  趋势: $clicked / $trend"
    if ($clicked -ne 'clicked') { $errors.Add("点不到月度趋势页签: $clicked") }
    # 图表用 ECharts canvas 渲染（不是 SVG），所以查 canvas 而不是 rect；表格行数兜住"数据没进来"
    if ($trend -notmatch '"canvas":[1-9]') { $errors.Add("趋势图没有渲染 canvas: $trend") }
    if ($trend -notmatch '"rows":([6-9]|\d{2,})') { $errors.Add("趋势表不足 6 个月: $trend") }
    Shot '15-trend'

    # 4) 系统设置：备份入口必须在（接口做了但界面没入口，等于没做）
    Eval "location.hash = '#/system/settings'" | Out-Null
    Start-Sleep -Seconds 4
    $settings = Eval 'JSON.stringify({ backup: document.body.innerText.includes("数据备份"), digest: document.body.innerText.includes("经营日报推送"), buttons: [...document.querySelectorAll("button")].map(b => b.innerText.trim()).filter(Boolean) })'
    Write-Host "  设置: $settings"
    if ($settings -notmatch '"backup":true') { $errors.Add("系统设置页缺少备份入口: $settings") }
    if ($settings -notmatch '"digest":true') { $errors.Add("系统设置页缺少经营日报推送入口: $settings") }
    $latest = Eval 'document.body.innerText.includes("最近一次")'
    Write-Host "  最近备份提示: $latest"
    # 空库从没备份过，没有"最近一次"是正确表现，只在常规回归里断言
    if (-not $WizardCheck -and $latest -ne 'true') { $errors.Add("设置页没有显示最近一次备份时间") }
    Shot '12-backup'

    # 4b) 移动端：库存 / 收货 / 发货三个页签，收货发货要能查到草稿单
    Eval "location.hash = '#/m'" | Out-Null
    Start-Sleep -Seconds 5
    $mobile = Eval 'JSON.stringify({ tabs: [...document.querySelectorAll(".m-tab, .mobile-tab, [class*=tab]")].map(t => t.innerText.trim()).filter(t => ["库存","收货","发货"].includes(t)), body: document.body.innerText.slice(0, 200) })'
    Write-Host "  移动端: $mobile"
    if ($mobile -notmatch '库存') { $errors.Add("移动端没有渲染出来: $mobile") }
    Shot '17-mobile'

    # 切到收货页签：要出现搜索框与查询按钮，说明是可操作页而不是只读列表
    $recv = Eval '(() => { const t = [...document.querySelectorAll("button, .m-tab, [class*=tab]")].find(x => x.innerText.trim() === "收货"); if (!t) return "no-tab"; t.click(); return "clicked" })()'
    Start-Sleep -Seconds 2
    $recvState = Eval 'JSON.stringify({ clicked: true, input: document.querySelectorAll("input").length, hasBtn: document.body.innerText.includes("查询"), hint: document.body.innerText.includes("单号") || document.body.innerText.includes("往来单位") })'
    Write-Host "  移动收货: $recv / $recvState"
    if ($recv -ne 'clicked') { $errors.Add("移动端点不到收货页签: $recv") }
    if ($recvState -notmatch '"hasBtn":true') { $errors.Add("收货页签没有查询按钮: $recvState") }

    if ($errors.Count -gt 0) {
        Write-Host "失败 $($errors.Count) 项："
        $errors | Select-Object -First 10 | ForEach-Object { Write-Host "   - $_" }
        exit 1
    }
    Write-Host "前端回归全部通过（控制台无 error）"
}
finally {
    if ($ws) { $ws.Dispose() }
    if ($proc -and -not $proc.HasExited) { $proc.Kill() }
}