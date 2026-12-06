# ============================================================
# 组织与审批演示数据（可重复执行）
#
# !!! 只用于本地/演示环境 !!!
#   账号名、姓名、部门编码都是写死的，线上已经有 sales01 / purchase01 / warehouse01 /
#   finance01 / manager01，直接跑会因"同名不同人"中止（这是故意的保护）。
#   存量环境要收口组织，用 setup-prod-org.ps1：它不建账号、不改姓名，只挂层级与负责人。
#
# 做的事：
#   1. 建 5 个业务演示账号（口令统一 123456），按部门分工
#   2. 每个账号建一条员工档案，挂到对应部门
#   3. 指派部门负责人——负责人是审批链"部门主管"节点的解析依据
#   4. 给已有的 demo 账号补一条档案，挂总经办
#
# 前置：V22 已执行（销售部 / 仓储部 / 财务部 存在）
# 用法：.\seed-org-demo.ps1 -Base http://localhost:8081/api -AdminPwd admin123
# ============================================================
param(
    [string]$Base = 'http://localhost:8081/api',
    [string]$AdminUser = 'admin',
    [string]$AdminPwd = 'admin123',
    [string]$DefaultPwd = '123456',
    # 非本机地址必须显式确认：演示脚本会建账号、指派负责人，不该意外跑到线上
    [switch]$AllowRemote
)

$ErrorActionPreference = 'Stop'

if ($Base -notmatch 'localhost|127\.0\.0\.1') {
    if (-not $AllowRemote) {
        throw ("目标 $Base 不是本机环境。演示脚本会新建账号并把部门负责人指到这些账号上，" +
            '线上请改用 setup-prod-org.ps1；确实要在这个环境造演示数据，加 -AllowRemote 再跑。')
    }
}

function Post($uri, $body, $token) {
    Invoke-RestMethod -Method Post -Uri "$Base$uri" -Headers @{ Authorization = "Bearer $token" } `
        -ContentType 'application/json' -Body ($body | ConvertTo-Json -Depth 6)
}

function Get2($uri, $token) {
    Invoke-RestMethod -Uri "$Base$uri" -Headers @{ Authorization = "Bearer $token" }
}

$token = (Invoke-RestMethod -Method Post -Uri "$Base/auth/login" -ContentType 'application/json' `
        -Body (@{ username = $AdminUser; password = $AdminPwd } | ConvertTo-Json)).data.token

# ---- 1. 部门：拿 id 与当前负责人 ----
$depts = @{}
foreach ($d in (Get2 '/system/depts' $token).data) { $depts[$d.code] = $d }

# ---- 2. 角色：按编码取 id ----
$roles = @{}
foreach ($r in (Get2 '/system/roles' $token).data) { $roles[$r.code] = $r.id }

# ---- 3. 账号 ----
$accounts = @(
    @{ username = 'sales01';  realName = '王销售'; roles = @('SALES');                    dept = 'SAL';        position = '销售专员'; gender = '男'; hireDate = '2025-03-03' }
    @{ username = 'salesmgr'; realName = '赵敏';   roles = @('SALES', 'DEPT_MANAGER');     dept = 'SAL';        position = '销售经理'; gender = '女'; hireDate = '2024-11-11' }
    @{ username = 'pur01';    realName = '陈采购'; roles = @('PURCHASER');                 dept = 'CG132707';   position = '采购专员'; gender = '男'; hireDate = '2025-05-06' }
    @{ username = 'wh01';     realName = '孙仓储'; roles = @('WAREHOUSE', 'DEPT_MANAGER'); dept = 'WH';         position = '仓储主管'; gender = '男'; hireDate = '2025-02-17' }
    @{ username = 'fin01';    realName = '周会计'; roles = @('FINANCE', 'DEPT_MANAGER');   dept = 'FIN';        position = '财务主管'; gender = '女'; hireDate = '2024-09-02' }
)

$existingUsers = @{}
foreach ($u in (Get2 '/system/users?page=1&size=200' $token).data.records) { $existingUsers[$u.username] = $u }

foreach ($a in $accounts) {
    $roleIds = @($a.roles | ForEach-Object { $roles[$_] })
    if ($existingUsers.ContainsKey($a.username)) {
        $userId = $existingUsers[$a.username].id
        # 同名不同人：别的环境（比如线上）已经有 sales01 但姓名不一样，
        # 直接复用会把部门负责人指到错的账号上，这里宁可停下来
        if ($existingUsers[$a.username].realName -ne $a.realName) {
            throw ("账号 " + $a.username + " 已存在但姓名不同（现有「" + $existingUsers[$a.username].realName +
                "」，本脚本要求「" + $a.realName + "」），请改用别的账号名或先核对环境")
        }
        Write-Host ("账号已存在，跳过：" + $a.username)
    } else {
        $body = @{
            username = $a.username; password = $DefaultPwd; realName = $a.realName
            roleIds  = $roleIds; status = 1
        }
        $userId = (Post '/system/users' $body $token).data
        Write-Host ("建账号：" + $a.username + " id=" + $userId)
    }
    $a.userId = $userId
}

# ---- 4. 员工档案：已绑定的跳过 ----
$emps = @{}
foreach ($e in (Get2 '/system/employees?page=1&size=200' $token).data.records) {
    if ($e.userId) { $emps[$e.userId.ToString()] = $e }
}

foreach ($a in $accounts) {
    if ($emps.ContainsKey($a.userId.ToString())) {
        Write-Host ("员工档案已存在，跳过：" + $a.realName)
        continue
    }
    $body = @{
        name     = $a.realName; deptId = $depts[$a.dept].id; position = $a.position
        userId   = $a.userId; gender = $a.gender; hireDate = $a.hireDate; status = 1
    }
    $id = (Post '/system/employees' $body $token).data
    Write-Host ("建档案：" + $a.realName + " 部门=" + $depts[$a.dept].name + " id=" + $id)
}

# ---- 5. demo 账号补档案（原来只建了账号没建档案，登录后"我的资料"是空的）----
$demoUser = $existingUsers['demo']
if ($demoUser) {
    if ($emps.ContainsKey($demoUser.id.ToString())) {
        Write-Host 'demo 已有档案，跳过'
    } else {
        $body = @{
            name = '演示账号'; deptId = $depts['GM'].id; position = '演示访客'
            userId = $demoUser.id; gender = '男'; hireDate = '2025-01-02'; status = 1
        }
        $id = (Post '/system/employees' $body $token).data
        Write-Host ("demo 补档案 id=" + $id)
    }
}

# ---- 6. 部门负责人 ----
$leaders = @{
    'SAL' = $accounts[1].userId   # 销售部 -> 赵敏（销售经理）
    'WH'  = $accounts[3].userId   # 仓储部 -> 孙仓储
    'FIN' = $accounts[4].userId   # 财务部 -> 周会计
}

foreach ($code in $leaders.Keys) {
    $d = $depts[$code]
    if ($d.leaderUserId -eq $leaders[$code]) {
        Write-Host ("负责人已就位：" + $d.name)
        continue
    }
    $body = @{
        id = $d.id; parentId = $d.parentId; code = $d.code; name = $d.name
        leaderUserId = $leaders[$code]; sortNo = $d.sortNo; status = 1
    }
    Post '/system/depts' $body $token | Out-Null
    Write-Host ("指派负责人：" + $d.name)
}

Write-Host '组织数据就绪。'