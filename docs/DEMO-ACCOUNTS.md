# 演示账号

线上演示环境（<http://www.nohub.site/erp/>）预置了 1 个管理员账号与 5 个角色账号，用于展示不同岗位看到的菜单与操作权限差异。

所有账号均已关闭「首次登录强制改密」（`sys_user.must_change_pwd = 0`），登录后可直接使用，不会弹出改密框。

## 账号一览

| 用户名 | 密码 | 姓名 | 角色 | 角色编码 | 可见权限项 | 适用场景 |
|---|---|---|---|---|---|---|
| `admin` | `Erp@2026` | 系统管理员 | 系统管理员 | `ADMIN` | 32 | 全功能演示、系统配置 |
| `manager01` | `Demo@2026` | 运营主管 | 系统管理员 | `ADMIN` | 32 | 管理层视角，演示跨模块报表 |
| `sales01` | `Demo@2026` | 销售专员 | 销售员 | `SALES` | 11 | 销售订单、发货、退货、客户 |
| `purchase01` | `Demo@2026` | 采购专员 | 采购员 | `PURCHASER` | 10 | 采购订单、收货、退货、供应商 |
| `warehouse01` | `Demo@2026` | 仓管员 | 仓管员 | `WAREHOUSE` | 9 | 库存查询、调拨、盘点、出入库 |
| `finance01` | `Demo@2026` | 财务专员 | 财务 | `FINANCE` | 12 | 应收应付、发票、结算 |

默认账套编码：`demo`（登录页「账套」可留空，用户名全局唯一时会自动定位）。

## 每日自动重置

演示站是公开可点的，访客改密码、留半截单据是常态。服务器每天 04:00 跑一次 `scripts/demo_reset.py`，把账套拉回开箱状态：

```bash
# 演示服务器 crontab
0 4 * * * cd /opt/liteerp && python3 scripts/demo_reset.py --seed >> /var/log/liteerp-reset.log 2>&1
```

脚本做四件事，顺序固定：

1. 用管理员登录（`LITEERP_ADMIN_PASSWORD` 可覆盖默认口令）；
2. 给了 `--baseline` 就先调 `scripts/restore.py` 回到基准备份，没给则跳过；
3. `--seed` 时调 `scripts/seed_demo_business.py` 重建演示业务数据（按 `remark` 幂等，不会重复堆单）；
4. 把 5 个演示账号口令复位为 `Demo@2026`（走 `/api/system/users/{id}/reset-password`，不直连数据库），再造一次登录验证并打印结果。

手工执行：

```bash
python3 scripts/demo_reset.py --dry-run                          # 先看会做什么
python3 scripts/demo_reset.py --base-url http://www.nohub.site/erp --seed
python3 scripts/demo_reset.py --baseline backups/demo-golden.zip --seed
```

两点限制要清楚：

- MySQL 部署下 `restore.py` 只能把 `restore.sql` 导出来，需要 DBA 侧导入，脚本会明确提示，不会假装恢复成功；
- 登录失败锁定是进程内计数（`LoginAttemptService`），脚本不动它，怀疑被锁就重启服务。

## 账号被改密后的应急手段

## 权限差异说明

同一份菜单，不同角色进入后可见项不同，适合演示 RBAC：

- `SALES`：客户、销售订单、销售发货、销售退货、库存只读
- `PURCHASER`：供应商、物料、采购订单、采购收货、采购退货
- `WAREHOUSE`：仓库、库存、调拨、盘点、出入库流水
- `FINANCE`：应收应付、发票、结算、财务单据关联
- `ADMIN`：以上全部 + 用户/角色/租户/系统设置

## 账号被改密后的恢复办法（自动重置失效时）

正常情况交给 `scripts/demo_reset.py`；下面是它跑不动时的兜底，需要数据库权限：

```sql
-- 重置为初始口令并清除强制改密标记（Demo@2026 的 bcrypt 值）
UPDATE sys_user
   SET password = '$2a$10$uLb0BpcBK8p8/OmCsrh6ke5Vuxh/2YqJRR1sXY08TM5N25pCvIXJ6',
       must_change_pwd = 0,
       status = 1,
       deleted = 0
 WHERE username IN ('sales01','purchase01','warehouse01','finance01','manager01');

-- admin 单独恢复
UPDATE sys_user SET must_change_pwd = 0 WHERE username = 'admin';
```

若 admin 口令已丢失，删除账号后重启服务，`AdminInitializer` 会按环境变量 `LITEERP_ADMIN_PASSWORD` 重建：

```sql
DELETE FROM sys_user_role WHERE user_id = 7001;
DELETE FROM sys_user WHERE id = 7001;
```

```bash
sudo systemctl restart lite-erp
```

## 注意

- 以上口令仅适用于演示环境，生产部署请务必改成强口令并移除演示账号。
- 登录连续失败 5 次会锁定 10 分钟（`LoginAttemptService`），演示时避免反复试错。
- 账号数据写在云 MySQL 的 `liteerp` 库，变更会同步到本机从库。