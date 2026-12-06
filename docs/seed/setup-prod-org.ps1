# ============================================================
# 存量环境的组织收口脚本（本地演示环境之外用这一个）
#
# 和 seed-org-demo.ps1 的区别：
#   seed-org-demo 是"从零造一套演示账号 + 档案 + 负责人"，账号名、姓名、部门都是写死的，
#   线上已经有 sales01 / purchase01 / warehouse01 / finance01 / manager01，不能跑。
#   这个脚本只做两件事，且都不改账号、不改姓名、不建员工档案：
#     1. 把平铺在根级的部门挂到「总部」下面（没有总部就先建一个）
#     2. 按 --LeaderMap 把部门负责人指到已有账号上（部门主管节点要靠它解析审批人）
#
# 默认 dry-run，只打印将要做的变更；确认无误后加 -Apply 才真正写。
#
# 用法：
#   .\setup-prod-org.ps1 -Base https://erp.example.com/api
#   .\setup-prod-org.ps1 -Base https://erp.example.com/api -Apply
#   .\setup-prod-org.ps1 -LeaderMap @{ SAL='sales01'; WH='warehouse01'; FIN='finance01'; CG='purchase01' } -Apply
# ============================================================
param(
    [Parameter(Mandatory = $true)][string]$Base,
    [string]$AdminUser = 'admin',
    [string]$AdminPwd = 'admin123',
    # 部门编码 -> 账号名。默认按线上现有五个账号对应；不存在的账号会跳过并提示
    [hashtable]$LeaderMap = @{
        'SAL'       = 'sales01'
        'WH'        = 'warehouse01'
        'FIN'       = 'finance01'
        'CG'        = 'purchase01'
        'PUR'       = 'purchase01'
        'CG132707'  = 'purchase01'
    },
    [switch]$Apply
)

$ErrorActionPreference = 'Stop'

function Post($uri, $body, $token) {
    Invoke-RestMethod -Method Post -Uri "$Base$uri" -Headers @{ Authorization = "Bearer $token" } `
        -ContentType 'application/json' -Body ($body | ConvertTo-Json -Depth 6)
}
function Get2($uri, $token) {
    Invoke-RestMethod -Uri "$Base$uri" -Headers @{ Authorization = "Bearer $token" }
}

Write-Host ("模式：" + $(if ($Apply) { 'APPLY（会写库）' } else { 'DRY-RUN（只看计划，加 -Apply 才执行）' }))
Write-Host ''

$token = (Invoke-RestMethod -Method Post -Uri "$Base/auth/login" -ContentType 'application/json' `
        -Body (@{ username = $AdminUser; password = $AdminPwd } | ConvertTo-Json)).data.token

# ---- 现状 ----
$depts = @(Get2 '/system/depts' $token).data
if (-not $depts -or $depts.Count -eq 0) { throw '没有部门数据，请先确认环境与账号' }

$users = @{}
foreach ($u in (Get2 '/system/users?page=1&size=200' $token).data.records) { $users[$u.username] = $u }

Write-Host '---- 当前部门 ----'
foreach ($d in ($depts | Sort-Object sortNo, id)) {
    $parent = if (-not $d.parentId -or $d.parentId -eq 0) { '根' } else { ($depts | Where-Object { $_.id -eq $d.parentId }).name }
    $leader = if ($d.leaderUserId) { ($users.Values | Where-Object { $_.id -eq $d.leaderUserId } | Select-Object -First 1).username } else { '未指派' }
    Write-Host ("  [{0}] {1}  上级={2}  负责人={3}" -f $d.code, $d.name, $parent, $leader)
}
Write-Host ''

# ---- 1. 找/建总部 ----
$root = $depts | Where-Object { (-not $_.parentId -or $_.parentId -eq 0) -and ($_.code -eq 'HQ' -or $_.name -match '总部|总经办') } | Select-Object -First 1
if (-not $root) {
    Write-Host '总部：不存在，需要新建（code=HQ，根级）'
    if ($Apply) {
        $rootId = (Post '/system/depts' @{ code = 'HQ'; name = '总部'; parentId = 0; sortNo = 10; status = 1 } $token).data
        Write-Host ("总部已建，id=" + $rootId)
        $depts = @(Get2 '/system/depts' $token).data
        $root = $depts | Where-Object { $_.id -eq $rootId }
    }
} else {
    Write-Host ("总部：复用现有部门 {0}（id={1}）" -f $root.name, $root.id)
}

# ---- 2. 平铺部门挂到总部下 ----
if ($root) {
    $flat = $depts | Where-Object {
        (-not $_.parentId -or $_.parentId -eq 0) -and $_.id -ne $root.id -and $_.code -ne 'HQ'
    }
    if (-not $flat) {
        Write-Host '层级：没有需要上挂的根级部门'
    }
    foreach ($d in $flat) {
        Write-Host ("层级：{0}（{1}）根 → 总部" -f $d.name, $d.code)
        if ($Apply) {
            Post '/system/depts' @{
                id = $d.id; parentId = $root.id; code = $d.code; name = $d.name
                leaderUserId = $d.leaderUserId; sortNo = $d.sortNo; status = $d.status
            } $token | Out-Null
        }
    }
}

# ---- 3. 负责人 ----
Write-Host ''
foreach ($d in $depts) {
    if (-not $LeaderMap.ContainsKey($d.code)) { continue }
    $username = $LeaderMap[$d.code]
    if (-not $users.ContainsKey($username)) {
        Write-Warning ("{0}：账号 {1} 不存在，跳过" -f $d.name, $username)
        continue
    }
    $leaderId = $users[$username].id
    if ($d.leaderUserId -eq $leaderId) {
        Write-Host ("负责人：{0} 已是 {1}，跳过" -f $d.name, $username)
        continue
    }
    Write-Host ("负责人：{0} -> {1}（{2}）" -f $d.name, $username, $users[$username].realName)
    if ($Apply) {
        Post '/system/depts' @{
            id = $d.id; parentId = $d.parentId; code = $d.code; name = $d.name
            leaderUserId = $leaderId; sortNo = $d.sortNo; status = $d.status
        } $token | Out-Null
    }
}

Write-Host ''
if (-not $Apply) {
    Write-Host '以上为计划，未写库。确认后加 -Apply 执行。'
} else {
    Write-Host '已完成。建议到「组织架构」页复核层级与负责人，再提交一张销售单验证两级审批。'
}