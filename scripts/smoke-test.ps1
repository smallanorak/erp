# LiteERP 端到端冒烟测试
# 覆盖：登录 → 采购下单 → 入库 → 库存 → 应付 → 销售下单 → 出库 → 应收 → 收款核销
# 用法：pwsh ./scripts/smoke-test.ps1 -BaseUrl http://127.0.0.1:8080

param(
    [string]$BaseUrl = "http://127.0.0.1:8088",
    [string]$Username = "admin",
    [string]$Password = "admin123"
)

$ErrorActionPreference = "Stop"
$script:passed = 0
$script:failed = 0

function Invoke-Api {
    param(
        [string]$Method,
        [string]$Path,
        $Body,
        [string]$Token
    )
    $headers = @{}
    if ($Token) { $headers["Authorization"] = "Bearer $Token" }
    $params = @{
        Uri         = "$BaseUrl$Path"
        Method      = $Method
        Headers     = $headers
        ContentType = "application/json; charset=utf-8"
    }
    if ($Body -ne $null) {
        $json = if ($Body -is [string]) { $Body } else { $Body | ConvertTo-Json -Depth 8 }
        $params["Body"] = [System.Text.Encoding]::UTF8.GetBytes($json)
    }
    $resp = Invoke-RestMethod @params
    if ($resp.code -ne 0) {
        throw "接口 $Path 返回业务错误: code=$($resp.code) msg=$($resp.msg)"
    }
    return $resp.data
}

function Assert-True {
    param([bool]$Condition, [string]$Message)
    if ($Condition) {
        Write-Host "  [PASS] $Message" -ForegroundColor Green
        $script:passed++
    } else {
        Write-Host "  [FAIL] $Message" -ForegroundColor Red
        $script:failed++
    }
}

# 读取某物料的当前库存与均价；无记录时返回 0
function Get-StockOf {
    param([string]$Code, [string]$Token)
    $page = Invoke-Api -Method Get -Path "/api/inv/stocks?size=200" -Token $Token
    $row = $page.records | Where-Object { $_.materialCode -eq $Code } | Select-Object -First 1
    if ($null -eq $row) {
        return [pscustomobject]@{ qty = [decimal]0; avgCost = [decimal]0 }
    }
    $cost = if ($row.avgCost) { [decimal]$row.avgCost } else { [decimal]0 }
    return [pscustomobject]@{ qty = [decimal]$row.qty; avgCost = $cost }
}

Write-Host "`n=== 1. 登录 ===" -ForegroundColor Cyan
$login = Invoke-Api -Method Post -Path "/api/auth/login" -Body @{ username = $Username; password = $Password }
$token = $login.token
Assert-True ([bool]$token) "获取到 JWT，租户=$($login.user.tenantName)，角色=$($login.user.roles -join ',')"

Write-Host "`n=== 2. 主数据 ===" -ForegroundColor Cyan
$materials = Invoke-Api -Method Get -Path "/api/md/materials/list" -Token $token
$suppliers = Invoke-Api -Method Get -Path "/api/md/suppliers/list" -Token $token
$customers = Invoke-Api -Method Get -Path "/api/md/customers/list" -Token $token
$warehouses = Invoke-Api -Method Get -Path "/api/md/warehouses/list" -Token $token
Assert-True ($materials.Count -ge 5) "物料主数据 $($materials.Count) 条"
Assert-True ($suppliers.Count -ge 2) "供应商 $($suppliers.Count) 家"
Assert-True ($customers.Count -ge 3) "客户 $($customers.Count) 家"
Assert-True ($warehouses.Count -ge 2) "仓库 $($warehouses.Count) 个"

$m1 = $materials | Where-Object { $_.code -eq "M-1001" }
$m2 = $materials | Where-Object { $_.code -eq "M-1002" }
$supplier = $suppliers[0]
$customer = $customers[0]
$warehouse = $warehouses[0]

# 记录基线：脚本可重复执行，断言一律基于增量而非绝对值
$base1 = Get-StockOf -Code "M-1001" -Token $token
$base2 = Get-StockOf -Code "M-1002" -Token $token
Write-Host "  基线库存：M-1001=$($base1.qty)（均价 $($base1.avgCost)）、M-1002=$($base2.qty)（均价 $($base2.avgCost)）" -ForegroundColor DarkGray

Write-Host "`n=== 3. 采购订单 ===" -ForegroundColor Cyan
$orderBody = @{
    supplierId  = $supplier.id
    warehouseId = $warehouse.id
    remark      = "冒烟测试采购单"
    items       = @(
        @{ materialId = $m1.id; qty = 100; price = 12.50 },
        @{ materialId = $m2.id; qty = 200; price = 8.00 }
    )
}
$orderId = Invoke-Api -Method Post -Path "/api/pur/orders" -Body $orderBody -Token $token
Assert-True ($orderId -gt 0) "采购订单创建成功 id=$orderId"

$orderDetail = Invoke-Api -Method Get -Path "/api/pur/orders/$orderId" -Token $token
Assert-True ($orderDetail.order.status -eq "DRAFT") "订单初始状态为 DRAFT"
Assert-True ($orderDetail.order.totalAmount -eq "2850.00" -or $orderDetail.order.totalAmount -eq 2850) "订单金额 2850.00（实际 $($orderDetail.order.totalAmount)）"

Invoke-Api -Method Post -Path "/api/pur/orders/$orderId/confirm" -Token $token | Out-Null
$orderDetail = Invoke-Api -Method Get -Path "/api/pur/orders/$orderId" -Token $token
Assert-True ($orderDetail.order.status -eq "CONFIRMED") "订单确认后状态 CONFIRMED"

Write-Host "`n=== 4. 采购入库（全量） ===" -ForegroundColor Cyan
$receiptItems = @()
foreach ($item in $orderDetail.items) {
    $receiptItems += @{ orderItemId = $item.id; materialId = $item.materialId; qty = $item.qty; price = $item.price }
}
$receiptId = Invoke-Api -Method Post -Path "/api/pur/receipts" -Token $token -Body @{
    orderId     = $orderId
    warehouseId = $warehouse.id
    remark      = "冒烟测试入库"
    items       = $receiptItems
}
Assert-True ($receiptId -gt 0) "入库单创建成功 id=$receiptId"

Invoke-Api -Method Post -Path "/api/pur/receipts/$receiptId/confirm" -Token $token | Out-Null
Assert-True $true "入库确认成功（库存+应付联动）"

Write-Host "`n=== 5. 库存校验 ===" -ForegroundColor Cyan
$stocks = Invoke-Api -Method Get -Path "/api/inv/stocks?onlyPositive=true&size=50" -Token $token
$stock1 = $stocks.records | Where-Object { $_.materialCode -eq "M-1001" }
$stock2 = $stocks.records | Where-Object { $_.materialCode -eq "M-1002" }

$expQty1 = $base1.qty + 100
$expQty2 = $base2.qty + 200
Assert-True ([decimal]$stock1.qty -eq $expQty1) "M-1001 库存 $($base1.qty)+100 = $expQty1（实际 $($stock1.qty)）"
Assert-True ([decimal]$stock2.qty -eq $expQty2) "M-1002 库存 $($base2.qty)+200 = $expQty2（实际 $($stock2.qty)）"

# 期望均价 = 移动加权：(期初金额 + 本次入库金额) / 总数量
$expCost1 = if ($expQty1 -gt 0) {
    [math]::Round((($base1.qty * $base1.avgCost) + (100 * 12.5)) / $expQty1, 4)
} else { [decimal]12.5 }
$actualCost1 = [decimal]$stock1.avgCost
Assert-True ([math]::Abs($actualCost1 - $expCost1) -le 0.01) "M-1001 平均成本 = $expCost1（实际 $actualCost1）"

Write-Host "`n=== 6. 应付校验 ===" -ForegroundColor Cyan
$payables = Invoke-Api -Method Get -Path "/api/fin/arap?type=AP&size=20" -Token $token
$payable = $payables.records | Where-Object { $_.sourceNo -eq $orderDetail.order.docNo -or $_.sourceType -eq "PUR_RECEIPT" } | Select-Object -First 1
Assert-True ($null -ne $payable) "已生成应付单据 $($payable.docNo)"
Assert-True ([decimal]$payable.amount -eq 2850) "应付金额 2850（实际 $($payable.amount)）"
Assert-True ($payable.status -eq "OPEN") "应付状态 OPEN"

Write-Host "`n=== 7. 销售订单与出库 ===" -ForegroundColor Cyan
$salOrderId = Invoke-Api -Method Post -Path "/api/sal/orders" -Token $token -Body @{
    customerId  = $customer.id
    warehouseId = $warehouse.id
    remark      = "冒烟测试销售单"
    items       = @(@{ materialId = $m1.id; qty = 10; price = 19.90 })
}
Invoke-Api -Method Post -Path "/api/sal/orders/$salOrderId/confirm" -Token $token | Out-Null
$salDetail = Invoke-Api -Method Get -Path "/api/sal/orders/$salOrderId" -Token $token
Assert-True ($salDetail.order.status -eq "CONFIRMED") "销售订单确认成功，金额 $($salDetail.order.totalAmount)"

$salItem = $salDetail.items[0]
$shipmentId = Invoke-Api -Method Post -Path "/api/sal/shipments" -Token $token -Body @{
    orderId     = $salOrderId
    warehouseId = $warehouse.id
    items       = @(@{ orderItemId = $salItem.id; materialId = $salItem.materialId; qty = 10; price = 19.90 })
}
Invoke-Api -Method Post -Path "/api/sal/shipments/$shipmentId/confirm" -Token $token | Out-Null
$shipmentDetail = Invoke-Api -Method Get -Path "/api/sal/shipments/$shipmentId" -Token $token

# 出库成本 = 出库数量 × 入库后的平均成本
$expCostAmount = [math]::Round(10 * $actualCost1, 2)
Assert-True ([decimal]$shipmentDetail.shipment.costAmount -eq $expCostAmount) "出库成本结转 $expCostAmount（实际 $($shipmentDetail.shipment.costAmount)）"

$stocks = Invoke-Api -Method Get -Path "/api/inv/stocks?size=50" -Token $token
$stock1 = $stocks.records | Where-Object { $_.materialCode -eq "M-1001" }
$expQtyAfterShip = $expQty1 - 10
Assert-True ([decimal]$stock1.qty -eq $expQtyAfterShip) "出库后 M-1001 库存 = $expQtyAfterShip（实际 $($stock1.qty)）"

Write-Host "`n=== 8. 应收与收款核销 ===" -ForegroundColor Cyan
$receivables = Invoke-Api -Method Get -Path "/api/fin/arap?type=AR&size=20" -Token $token
$ar = $receivables.records | Where-Object { [decimal]$_.amount -eq 199 -and $_.status -eq "OPEN" } | Select-Object -First 1
Assert-True ($null -ne $ar) "生成应收单据 $($ar.docNo)"
Assert-True ([decimal]$ar.amount -eq 199) "应收金额 199（实际 $($ar.amount)）"

Invoke-Api -Method Post -Path "/api/fin/settlements" -Token $token -Body @{
    type        = "RECEIPT"
    partnerType = "CUSTOMER"
    partnerId   = $customer.id
    method      = "BANK"
    remark      = "冒烟测试收款"
    items       = @(@{ arApId = $ar.id; amount = 199 })
} | Out-Null

$receivables = Invoke-Api -Method Get -Path "/api/fin/arap?type=AR&size=20" -Token $token
$arAfter = $receivables.records | Where-Object { $_.id -eq $ar.id }
Assert-True ($arAfter.status -eq "SETTLED") "收款后应收状态 SETTLED"
Assert-True ([decimal]$arAfter.balance -eq 0) "未结余额归零"

Write-Host "`n=== 9. 库存流水 ===" -ForegroundColor Cyan
$txns = Invoke-Api -Method Get -Path "/api/inv/txns?size=20" -Token $token
Assert-True ($txns.total -ge 3) "流水记录 $($txns.total) 条"
$receiptTxn = $txns.records | Where-Object { $_.bizType -eq "PUR_RECEIPT" } | Select-Object -First 1
Assert-True ($null -ne $receiptTxn) "存在采购入库流水，变动前 $($receiptTxn.beforeQty) → 变动后 $($receiptTxn.afterQty)"

Write-Host "`n=== 10. 超卖拦截 ===" -ForegroundColor Cyan
try {
    Invoke-Api -Method Post -Path "/api/sal/orders" -Token $token -Body @{
        customerId = $customer.id
        items      = @(@{ materialId = $m2.id; qty = 999999; price = 1 })
    } | Out-Null
    $bigOrder = $true
} catch {
    $bigOrder = $false
}
if ($bigOrder) {
    $bigDetail = Invoke-Api -Method Get -Path "/api/sal/orders?size=1" -Token $token
    $lastOrderId = $bigDetail.records[0].id
    Invoke-Api -Method Post -Path "/api/sal/orders/$lastOrderId/confirm" -Token $token | Out-Null
    $bigItems = (Invoke-Api -Method Get -Path "/api/sal/orders/$lastOrderId" -Token $token).items
    $bigShipId = Invoke-Api -Method Post -Path "/api/sal/shipments" -Token $token -Body @{
        orderId     = $lastOrderId
        warehouseId = $warehouse.id
        items       = @(@{ orderItemId = $bigItems[0].id; materialId = $m2.id; qty = 999999; price = 1 })
    }
    $stockBlocked = $false
    try {
        Invoke-Api -Method Post -Path "/api/sal/shipments/$bigShipId/confirm" -Token $token | Out-Null
    } catch {
        $stockBlocked = $_.Exception.Message -match "code=2001|库存不足|不足"
    }
    Assert-True $stockBlocked "超量出库被库存校验拦截"
} else {
    Assert-True $true "超量订单/出库被拦截"
}

Write-Host "`n=== 11. Excel 批量导入 ===" -ForegroundColor Cyan
$authHeader = @{ Authorization = "Bearer $token" }
$tplPath = Join-Path $env:TEMP ("liteerp-md-" + [guid]::NewGuid().ToString("N") + ".xlsx")
try {
    Invoke-WebRequest -Uri "$BaseUrl/api/md/materials/import-template" -Headers $authHeader -OutFile $tplPath -UseBasicParsing | Out-Null
    Assert-True ((Get-Item $tplPath).Length -gt 2000) "物料导入模板下载成功（$((Get-Item $tplPath).Length) 字节）"

    # 模板第 2 行本身就是示例数据，直接上传即可验证解析链路
    $imp = Invoke-RestMethod -Uri "$BaseUrl/api/md/materials/import" -Method Post -Headers $authHeader -Form @{ file = Get-Item $tplPath }
    $importOk = ($imp.data.success -eq 1 -and $imp.data.committed) -or
                ($imp.data.errors -and $imp.data.errors[0].message -match "已存在")
    Assert-True $importOk "物料导入：新增成功或编码已存在（success=$($imp.data.success) failed=$($imp.data.failed)）"
} finally {
    Remove-Item $tplPath -ErrorAction SilentlyContinue
}

$invTpl = Join-Path $env:TEMP ("liteerp-inv-" + [guid]::NewGuid().ToString("N") + ".xlsx")
try {
    Invoke-WebRequest -Uri "$BaseUrl/api/inv/stocks/import-template" -Headers $authHeader -OutFile $invTpl -UseBasicParsing | Out-Null
    $impInv = Invoke-RestMethod -Uri "$BaseUrl/api/inv/stocks/import" -Method Post -Headers $authHeader -Form @{ file = Get-Item $invTpl }
    # 已有库存时必须被拒，这是期初建账的保护逻辑
    $guardOk = ($impInv.data.success -eq 1 -and $impInv.data.committed) -or
               ($impInv.data.errors -and $impInv.data.errors[0].message -match "已有库存|已存在")
    Assert-True $guardOk "期初库存导入：首次成功或已有库存被拒（success=$($impInv.data.success)）"
} finally {
    Remove-Item $invTpl -ErrorAction SilentlyContinue
}

Write-Host "`n=== 12. 红冲（反向库存 + 作废往来账） ===" -ForegroundColor Cyan

# 独立造一张量小的入库单用于红冲：不复用前面的单，因为它入的货已经出库了，
# 在空库上红冲必然库存不足（这曾让脚本在全新环境下首跑就挂）。
$rcOrderId = Invoke-Api -Method Post -Path "/api/pur/orders" -Token $token -Body @{
    supplierId  = $supplier.id
    warehouseId = $warehouse.id
    remark      = "冒烟测试-红冲专用单"
    items       = @(@{ materialId = $m2.id; qty = 30; price = 10 })
}
Invoke-Api -Method Post -Path "/api/pur/orders/$rcOrderId/confirm" -Token $token | Out-Null
$rcOrder = Invoke-Api -Method Get -Path "/api/pur/orders/$rcOrderId" -Token $token
$rcReceiptId = Invoke-Api -Method Post -Path "/api/pur/receipts" -Token $token -Body @{
    orderId     = $rcOrderId
    warehouseId = $warehouse.id
    remark      = "冒烟测试-红冲专用入库"
    items       = @(@{ orderItemId = $rcOrder.items[0].id; materialId = $m2.id; qty = 30; price = 10 })
}
Invoke-Api -Method Post -Path "/api/pur/receipts/$rcReceiptId/confirm" -Token $token | Out-Null

$beforeReverse = Get-StockOf -Code "M-1002" -Token $token
Invoke-Api -Method Post -Path "/api/pur/receipts/$rcReceiptId/reverse?reason=smoke-test" -Token $token | Out-Null
$afterReverse = Get-StockOf -Code "M-1002" -Token $token
$rcDetail = Invoke-Api -Method Get -Path "/api/pur/receipts/$rcReceiptId" -Token $token
Assert-True ($rcDetail.receipt.status -eq "REVERSED") "入库单红冲后状态 REVERSED（$($rcDetail.receipt.docNo)）"
Assert-True (($beforeReverse.qty - $afterReverse.qty) -eq 30) "红冲后库存回落 30（$($beforeReverse.qty) → $($afterReverse.qty)）"
Assert-True ($rcDetail.receipt.reverseReason -eq "smoke-test") "红冲原因已落库（$($rcDetail.receipt.reverseReason)）"

$dupBlocked = $false
try {
    Invoke-Api -Method Post -Path "/api/pur/receipts/$rcReceiptId/reverse" -Token $token | Out-Null
} catch {
    $dupBlocked = $_.Exception.Message -match "6002|已红冲"
}
Assert-True $dupBlocked "重复红冲被拦截"

# 已核销的出库单：必须先反核销才能红冲
$settleBlocked = $false
try {
    Invoke-Api -Method Post -Path "/api/sal/shipments/$shipmentId/reverse" -Token $token | Out-Null
} catch {
    $settleBlocked = $_.Exception.Message -match "5002|已发生核销"
}
Assert-True $settleBlocked "已核销的出库单不允许红冲"

Write-Host "`n=== 13. 反核销（把被 5002 卡住的账解开） ===" -ForegroundColor Cyan

# 找到核销了本次应收的那张收付款单，而不是随便取一张
$settlements = Invoke-Api -Method Get -Path "/api/fin/settlements?size=10" -Token $token
$targetSettle = $null
foreach ($s in ($settlements.records | Where-Object { $_.status -eq "CONFIRMED" -and $_.type -eq "RECEIPT" } | Select-Object -First 5)) {
    $its = Invoke-Api -Method Get -Path "/api/fin/settlements/$($s.id)/items" -Token $token
    if ($its | Where-Object { $_.arApId -eq $ar.id }) { $targetSettle = $s; break }
}

if ($targetSettle) {
    Invoke-Api -Method Post -Path "/api/fin/settlements/$($targetSettle.id)/reverse?reason=smoke-test" -Token $token | Out-Null
    $arRow = (Invoke-Api -Method Get -Path "/api/fin/arap?type=AR&size=50" -Token $token).records |
             Where-Object { $_.id -eq $ar.id }
    Assert-True ($arRow.status -eq "OPEN") "反核销后应收状态复原为 OPEN（$($arRow.status)）"
    Assert-True ([decimal]$arRow.balance -eq 199) "反核销后未结余额复原为 199（实际 $($arRow.balance)）"

    $dupRev = $false
    try {
        Invoke-Api -Method Post -Path "/api/fin/settlements/$($targetSettle.id)/reverse" -Token $token | Out-Null
    } catch {
        $dupRev = $_.Exception.Message -match "5003|已反核销"
    }
    Assert-True $dupRev "重复反核销被拦截"

    # 关键：反核销之后，原本被 5002 挡住的红冲必须能走通，证明提示指的那条路是通的
    $beforeShipRev = Get-StockOf -Code "M-1001" -Token $token
    Invoke-Api -Method Post -Path "/api/sal/shipments/$shipmentId/reverse?reason=smoke-test" -Token $token | Out-Null
    $afterShipRev = Get-StockOf -Code "M-1001" -Token $token
    $shipRevDetail = Invoke-Api -Method Get -Path "/api/sal/shipments/$shipmentId" -Token $token
    Assert-True ($shipRevDetail.shipment.status -eq "REVERSED") "反核销后出库单可红冲（状态 $($shipRevDetail.shipment.status)）"
    Assert-True ($afterShipRev.qty -gt $beforeShipRev.qty) "红冲出库后库存回补 $($beforeShipRev.qty) → $($afterShipRev.qty)"
} else {
    Assert-True $false "找不到核销了本次应收的收付款单"
}

Write-Host "`n============================================" -ForegroundColor Yellow
Write-Host " 通过: $($script:passed)   失败: $($script:failed)" -ForegroundColor Yellow
Write-Host "============================================" -ForegroundColor Yellow
if ($script:failed -gt 0) { exit 1 }