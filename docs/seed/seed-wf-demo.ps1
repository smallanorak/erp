# ============================================================
# 审批流演示数据（按业务动作造，不是直接写表）
#
#   1. 销售订单审批补第二级：部门经理 → 财务复核（fin01）
#   2. 采购员 pur01 建 2 张采购单并提交 → 采购部经理待办
#   3. 销售员 sales01 建 2 张销售单并提交 → 销售部经理待办
#   4. 两张单各往前推一级，让第二条链路上也有人待办
#
# 所有动作都走 API，走的是页面同一条链路，权限、单号、审批实例都是真实的。
# 重复执行会多造单据，脚本对已存在的同备注单据跳过。
#
# 用法：.\seed-wf-demo.ps1
# ============================================================
param(
    [string]$Base = 'http://localhost:8081/api',
    [string]$Pwd = '123456'
)

$ErrorActionPreference = 'Stop'

function Login($u) {
    (Invoke-RestMethod -Method Post -Uri "$Base/auth/login" -ContentType 'application/json' `
            -Body (@{ username = $u; password = $Pwd } | ConvertTo-Json)).data.token
}
function AuthH($t) { @{ Authorization = "Bearer $t" } }
function ApiPost($uri, $body, $t) {
    Invoke-RestMethod -Method Post -Uri "$Base$uri" -Headers (AuthH $t) `
        -ContentType 'application/json' -Body ($body | ConvertTo-Json -Depth 6)
}
function ApiGet($uri, $t) { Invoke-RestMethod -Uri "$Base$uri" -Headers (AuthH $t) }

$adminToken = (Invoke-RestMethod -Method Post -Uri "$Base/auth/login" -ContentType 'application/json' `
        -Body (@{ username = 'admin'; password = 'admin123' } | ConvertTo-Json)).data.token

# ---- 账号 id ----
$users = @{}
foreach ($u in (ApiGet '/system/users?page=1&size=200' $adminToken).data.records) { $users[$u.username] = $u.id }

# ---- 1. 销售流程补第二级 ----
$sal = (ApiGet '/workflow/definitions/18202' $adminToken).data
if ($sal.nodes.Count -ge 2) {
    Write-Host '销售流程已是两级，跳过'
} else {
    $body = @{
        id = 18202; code = $sal.code; name = $sal.name; bizType = $sal.bizType
        minAmount = 0; enabled = 1
        remark = '两级：部门经理 → 财务复核（确认信用额度与回款条件）'
        nodes = @(
            @{ name = '部门经理审批'; operatorType = 'DEPT_MANAGER'; approveMode = 'ANY' }
            @{ name = '财务复核'; operatorType = 'USER'; operatorValue = "$($users['fin01'])"; approveMode = 'ANY' }
        )
    }
    ApiPost '/workflow/definitions' $body $adminToken | Out-Null
    Write-Host '销售流程已补财务复核节点'
}

# ---- 2. 基础数据 ----
$suppliers = (ApiGet '/md/suppliers?page=1&size=2' $adminToken).data.records
$customers = (ApiGet '/md/customers?page=1&size=2' $adminToken).data.records
$materials = (ApiGet '/md/materials?page=1&size=2' $adminToken).data.records
$wh = (ApiGet '/md/warehouses?page=1&size=5' $adminToken).data.records | Where-Object { $_.code -like 'W1*' } | Select-Object -First 1
if (-not $wh) { $wh = (ApiGet '/md/warehouses?page=1&size=1' $adminToken).data.records[0] }

$today = Get-Date
$orderDate = $today.ToString('yyyy-MM-dd')
$expectDate = $today.AddDays(7).ToString('yyyy-MM-dd')
$deliveryDate = $today.AddDays(5).ToString('yyyy-MM-dd')

# 已造过的单据按备注跳过
$purMarks = @{}
foreach ($o in (ApiGet '/pur/orders?page=1&size=100' $adminToken).data.records) { if ($o.remark) { $purMarks[$o.remark] = $o } }
$salMarks = @{}
foreach ($o in (ApiGet '/sal/orders?page=1&size=100' $adminToken).data.records) { if ($o.remark) { $salMarks[$o.remark] = $o } }

# ---- 3. 采购单（pur01）----
$purToken = Login 'pur01'
$purOrders = @(
    @{ mark = '组织演示-常规补货'; supplier = 0; qty1 = 60; qty2 = 40; extra = '第四季度常规补货，按月度计划走' }
    @{ mark = '组织演示-安全库存回补'; supplier = 1; qty1 = 120; qty2 = 0; extra = '安全库存告警后回补，优先入库主仓' }
)

foreach ($p in $purOrders) {
    if ($purMarks.ContainsKey($p.mark)) {
        Write-Host ("采购单已存在，跳过：" + $p.mark)
        continue
    }
    $items = @(@{ materialId = $materials[0].id; qty = $p.qty1; price = $materials[0].purchasePrice })
    if ($p.qty2 -gt 0) { $items += @{ materialId = $materials[1].id; qty = $p.qty2; price = $materials[1].purchasePrice } }
    $body = @{
        supplierId = $suppliers[$p.supplier].id; orderDate = $orderDate; expectDate = $expectDate
        warehouseId = $wh.id; remark = $p.mark; items = $items
    }
    $id = (ApiPost '/pur/orders' $body $purToken).data
    $r = (ApiPost "/pur/orders/$id/confirm" @{} $purToken).data
    Write-Host ("采购单 #$id 已提交，instant=" + $r.instant + " " + $r.message)
}

# ---- 4. 销售单（sales01）----
$salToken = Login 'sales01'
$salOrders = @(
    @{ mark = '组织演示-老客户追单'; customer = 0; qty = 30; extra = '老客户追加，按原价执行' }
    @{ mark = '组织演示-框架订单首批'; customer = 1; qty = 100; extra = '季度框架协议首批交付' }
)

foreach ($s in $salOrders) {
    if ($salMarks.ContainsKey($s.mark)) {
        Write-Host ("销售单已存在，跳过：" + $s.mark)
        continue
    }
    $items = @(@{ materialId = $materials[0].id; qty = $s.qty; price = $materials[0].salePrice })
    $body = @{
        customerId = $customers[$s.customer].id; orderDate = $orderDate; deliveryDate = $deliveryDate
        warehouseId = $wh.id; remark = $s.mark; items = $items
    }
    $id = (ApiPost '/sal/orders' $body $salToken).data
    $r = (ApiPost "/sal/orders/$id/confirm" @{} $salToken).data
    Write-Host ("销售单 #$id 已提交，instant=" + $r.instant + " " + $r.message)
}

# ---- 5. 各往前推一级，让二级节点也有人待办 ----
$mgrToken = (Invoke-RestMethod -Method Post -Uri "$Base/auth/login" -ContentType 'application/json' `
        -Body (@{ username = 'mgr132707'; password = $Pwd } | ConvertTo-Json)).data.token
$salesMgrToken = Login 'salesmgr'

function ApproveFirst($token, $label) {
    $pending = (ApiGet '/workflow/tasks/pending?page=1&size=50' $token).data.records
    $first = $pending | Where-Object { $_.bizType -eq $label } | Select-Object -First 1
    if (-not $first) { Write-Host ("$label 没有可审批的待办"); return }
    ApiPost "/workflow/tasks/$($first.id)/approve" @{ comment = '演示：一级审批通过' } $token | Out-Null
    Write-Host ("$label 已推进一级：任务 " + $first.id + ' 单号 ' + $first.bizNo)
}

ApproveFirst $mgrToken 'PUR_ORDER'
ApproveFirst $salesMgrToken 'SAL_ORDER'

# ---- 6. 各账号待办统计 ----
Write-Host '---- 待办分布 ----'
foreach ($u in @('mgr132707', 'salesmgr', 'fin01', 'admin', 'wh01')) {
    # admin 口令单独给，别用业务账号的统一口令
    $tk = if ($u -eq 'admin') { $adminToken } else { Login $u }
    $n = (ApiGet '/workflow/tasks/pending-count' $tk).data
    Write-Host ("$u : $n")
}
