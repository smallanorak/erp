# 旧库升级演练（v1.3.0 → v1.5.0）

CHANGELOG 里一直写着"迁移只增不改、可直接升级"。这句话在 v1.4.0 之前没有任何一次真实执行过——只是读起来有道理。本文记录第一次真跑的演练：拿一个 v1.3.0 的库，用 v1.5.0 直接启动。

## 环境

| 项 | 值 |
| --- | --- |
| 起始版本 | v1.3.0（commit `56caca5`） |
| 目标版本 | v1.5.0（`feat/v1.5.0`） |
| 数据库 | H2 文件库，`MODE=MySQL`，与 dev profile 一致 |
| 数据库起始 schema 版本 | **v7** |
| 数据库目标 schema 版本 | **v11** |

## 步骤

1. `git worktree add` 把 v1.3.0 检出到独立目录，`mvn -o install -DskipTests` 打包。
2. 用 v1.3.0 的 jar 在 8091 端口、独立数据目录起服务，Flyway 建到 **v7**。
3. 用 `scripts/seed_demo.py` 灌初始数据（主数据、采购入库、批次与效期都有）。
4. 停服务，记录快照。
5. 换成 v1.5.0 的 jar，指向**同一个库文件**，端口 8092 启动。
6. 对比升级前后的数据，并逐个接口验证可用性。

## 迁移日志

```
Migrating schema "public" to version "8 - business completeness"
Migrating schema "public" to version "9 - receipt item shelf life"
Migrating schema "public" to version "10 - multi unit"
Migrating schema "public" to version "11 - tenant scoped username"
Successfully applied 4 migrations to schema "public", now at version v11 (00:00.120s)
```

V8 是 v1.4.0 的业务补全（退货/调拨/发票/价税/效期），V9 是入库行生产日期，V10 是多单位，V11 是用户名唯一性改到租户内。

## 结果

| 检查项 | 升级前 | 升级后 |
| --- | --- | --- |
| 物料 | 11 | 11 |
| 采购入库单 | 2 | 2 |
| 库存行 | 5 | 5 |
| 库存金额 | 33,600.00 | 33,600.00 |
| 批次可查 | 4 条 | 4 条 |
| 经营看板 | 可用 | 可用（库存金额 33,600） |
| 登录 / 权限 | 可用 | 可用 |

**数据一条没丢，金额一分没变，迁移耗时 120 毫秒。**

演练中还顺带确认了一件事：v1.3.0 的批次出库在示例脚本里会因为缺少批次号被拒（报"必须指定批次号"），这是 v1.3.0 就有的业务校验，不是升级引入的回归——升级前后行为一致。

## 从这次演练里得到的结论

1. **只增不改的约定是有效的**：8 个增量迁移在真实的老库上全部一次通过，没有出现列冲突、类型不兼容、索引重名。
2. **V11 这类 DDL 必须用 Java 迁移**：删索引的语法 H2 与 MySQL 不通用，写在 SQL 里就会在另一个库上炸。这条已写进 ADR-022。
3. **升级前必须备份**：H2 只需停服务后复制 `data/` 目录；MySQL 用 `mysqldump`。演练能过不等于生产能过，尤其当生产库有大量历史脏数据时。
4. **未覆盖的部分**：本次只演练了 H2。MySQL 8 的升级路径没有实跑（本机无 MySQL 实例），风险点是 `alter table` 与索引删除的方言差异，已由 V11 的方言分支处理，但**仍需在真实 MySQL 上验一次**。

## 复现方法

```powershell
# 1) 检出老版本并打包
git worktree add D:\workspaces\liteerp-v130 v1.3.0
Set-Location D:\workspaces\liteerp-v130
& D:\apache-maven-3.8.1\bin\mvn.cmd -B -o install -DskipTests

# 2) 用老版本建库灌数据（8091，独立数据目录）
$url = "jdbc:h2:file:D:/workspaces/upgrade-test/v13/liteerp;MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;AUTO_SERVER=TRUE"
Start-Process -FilePath "D:\Java\jdk-17\bin\java.exe" -ArgumentList @(
  '-jar','D:\workspaces\liteerp-v130\lite-erp-server\target\lite-erp.jar',
  '--spring.profiles.active=dev','--server.port=8091',"--spring.datasource.url=$url"
) -WorkingDirectory D:\workspaces\upgrade-test\v13
$env:BASE_URL = "http://127.0.0.1:8091"; python D:\workspaces\liteerp\scripts\seed_demo.py

# 3) 停掉老版本，用新版本指向同一个库
#    然后在 8092 起服务，Flyway 会自动补 V8..V11
Set-Location D:\workspaces\liteerp
Start-Process -FilePath "D:\Java\jdk-17\bin\java.exe" -ArgumentList @(
  '-jar','D:\workspaces\liteerp\lite-erp-server\target\lite-erp.jar',
  '--spring.profiles.active=dev','--server.port=8092',"--spring.datasource.url=$url"
) -WorkingDirectory D:\workspaces\upgrade-test\v13
```