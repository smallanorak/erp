# 更新日志

本文件记录 LiteERP 的所有对外变更。

格式遵循 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)，版本号遵循 [语义化版本](https://semver.org/lang/zh-CN/)。
日期格式为 `YYYY-MM-DD`，时区为北京时间。

**维护约定**：每次发版必须更新本文件。合并 PR 时若涉及用户可见的行为变化，请同步在 `Unreleased` 段落登记，发版时整段迁入对应版本标题下。

---

## [Unreleased]

暂无。

---

## [v1.1.0] - 2026-12-04

打通「先反核销、再红冲」的纠错闭环。此前红冲被拦时会提示"请先反核销"，但系统里没有反核销入口——提示指出了路，路却是断的。这一版把路修通。

### 新增

- **反核销**：撤销一张收付款单的全部核销，往来账余额与状态自动还原
  - 接口 `POST /api/fin/settlements/{id}/reverse?reason=`
  - 单据置 `REVERSED`，保留原金额与核销明细，不做物理删除（否则审计时无法解释这笔钱去哪了）
  - 往来账重算 `settled_amount` / `balance`，状态回落到 `OPEN`（完全未核销）、`PARTIAL`（部分）或 `SETTLED`（恰好结清）
  - 并发安全：用 CAS `WHERE id=? AND status='CONFIRMED'` 抢占，双击只会成功一次，不会退两次钱
  - 新增错误码：`5003` 已反核销、`5004` 状态不允许反核销、`5005` 往来账已红冲
  - 前端收付款列表新增状态列（已核销 / 已反核销）与「反核销」入口，须填写原因

### 变更

- 核销时增加「往来账是否已红冲」校验（`5005`），堵住给一笔已作废的账收钱的漏洞
- `fin_settlement` 新增 `reversed_at`、`reverse_reason`（Flyway `V4`，只增字段不改结构）

### 修复

- 冒烟脚本第 12 节红冲测试改为**自建专用入库单**：原实现复用前面那张已部分出库的入库单，在全新空库上必然报「库存不足」，所谓可重入只在老库上成立。这是脚本可信度问题，不是业务问题
- 冒烟断言数 34 → 40，新增反核销 5 项与红冲原因落库 1 项

### 升级说明

执行 `V4` 迁移即可，无需人工干预。存量收付款单的 `status` 均为 `CONFIRMED`，`reversed_at` 为空，行为与升级前一致。

---

## [v1.0.0] - 2026-12-04

首个可用版本。进销存 + 往来账完整闭环，可作为中小贸易、批发、轻工组装类企业的第一套 ERP。

### 新增

**基础底座**

- 多租户：`TenantLineInnerInterceptor` 在 SQL 层自动注入 `tenant_id`，业务代码不写租户条件，也无法绕过
- 统一响应 `Result`、业务异常 `BizException` + `ErrorCode`、`BigDecimal` 金额（金额 2 位 / 成本 4 位）
- 单据号基于 `sys_seq` 表行锁递增，格式 `前缀 + yyyyMMdd + 5 位流水`
- 操作审计：`@AuditLog` 切面同步写 `sys_audit_log`（操作人、IP、URI、耗时、结果）
- 接口文档：Knife4j，启动后 `/doc.html`

**主数据**

- 物料、客户、供应商、仓库、计量单位五个档案的完整 CRUD，前端共用一套配置驱动的通用表格组件
- 计量单位被物料引用，删除前有引用校验

**采购**

- 采购订单：草稿 → 确认 → 关闭，支持作废
- 采购入库：支持同一订单分批入库，`received_qty + qty <= qty` 防超收，重复点确认被状态机拦截
- 入库确认在同一本地事务内完成「库存增加 + 订单进度回写 + 应付挂账」

**销售**

- 销售订单：草稿 → 确认 → 关闭，支持作废
- 销售出库：防超发，确认时按移动加权平均结转成本，自动生成应收
- 出库成本按原出库时的均价入账，成本额与库存流水一一对应

**库存**

- 仓库×物料库存余额，含数量、平均成本、库存金额、最近变动时间
- 出入库流水记录「变动前 → 变动后」，可完整回放每一次变动
- 低库存预警（现存量低于安全库存）
- 经营看板汇总：本月采购 / 销售额、库存金额、应收应付、低库存 Top 榜

**往来账**

- 应收应付台账，按往来单位汇总
- 收付款单 + 逐笔核销：支持部分核销（`PARTIAL`）与结清（`SETTLED`），超额核销被行锁 + 余额校验拦截

**数据导入**

- 物料 / 客户 / 供应商 / 仓库 / 计量单位 的 Excel 批量导入与模板下载
- 期初建账导入：按「仓库 × 物料 × 数量 × 成本单价」建立初始库存与库存金额
- 基于 Apache POI 自写 `ExcelUtils`，不依赖 EasyExcel，以便精确回报「第几行第几列错在哪」
- **全量校验、全成功才写库**：任一行有错则整批拒绝，返回行号 + 原因（最多 200 条）
- 模板的列提示写在单元格批注内，模板 = 表头 + 1 行示例，示例可直接上传跑通闭环
- 期初导入三条保护：仅允许对当前无库存的仓库×物料建账；同一文件内不得重复出现同一组合；成本单价不得为负

**单据红冲**

- 采购入库、销售出库支持红冲，须填写原因
- 原单标记 `status = REVERSED` + `reversed_at` + `reverse_reason`，不新建红字单据
- 生成反向库存流水（`PUR_RECEIPT_REVERSE` / `SAL_SHIPMENT_REVERSE`），并回退订单执行数量
- 往来账置 `REVERSED`、余额清零，原金额保留供审计
- **硬约束**：往来账存在任何核销即拒绝红冲（`5002`），提示先反核销，避免「账冲了钱还在」
- 退回库存的价格策略：销售红冲按**原出库成本**回补（否则会抹平毛利）；采购红冲按当前均价出库

**系统与部署**

- JWT（HS384）登录、角色权限、用户管理
- Dockerfile、`docker-compose.yml`（MySQL 8 + 后端 + Nginx）、`nginx.conf`
- 生产配置全部走环境变量：`SERVER_PORT`、`SPRING_PROFILES_ACTIVE`、`DB_HOST` / `DB_PORT` / `DB_NAME` / `DB_USER` / `DB_PASSWORD` / `DB_POOL_SIZE`、`LITEERP_JWT_SECRET`、`LITEERP_CORS_ORIGINS`、`LITEERP_ADMIN_PASSWORD`
- Vue 3 管理后台：13 个页面，Element Plus + Pinia + Vite

**文档**

- `docs/PRD.md`：产品、运营、用户三视角的完整推演，含不做清单与里程碑
- `docs/ARCHITECTURE.md`：模块划分、10 条关键决策（ADR）、并发与一致性、扩展点
- `docs/DEPLOY.md`：本地 / 单机 / Docker / 生产注意事项
- `docs/CONTRIBUTING.md`：开发规范、提交约束、五条设计红线
- `scripts/smoke-test.ps1`：端到端冒烟脚本，34 项断言

### 变更

- 应收应付汇总口径排除 `REVERSED` 状态的记录，避免红冲后虚增往来金额
- 冒烟脚本改为**增量断言**：先读基线快照再断言增量，换库或重复执行不会假失败（原实现断言库存绝对值，第二次跑必挂）

### 修复

首版内发现并修复，无历史版本受影响：

- **审计日志从未落库**：`AuditLogAspect` 用原生 `JdbcTemplate` 插入 `sys_audit_log` 时未提供主键，报 `NULL not allowed for column "id"`，异常被切面 `catch` 吞掉只打日志——审计功能形同虚设。修复方式为补 `id` 列并用 `IdWorker.getId()` 生成，零 DDL 变更
- **导入模板下载返回 500**：POI 的 `ClientAnchor` 被所有列复用，被判定为同一单元格重复批注（`Multiple cell comments in one cell are not allowed`）。改为每列新建 anchor
- **Flyway V3 启动失败**：`create index idx_arap_source` 与 V1 已建的同名索引冲突（`already exists`）。删除该语句，索引在 V1 已存在
- **期初库存模板示例错误**：示例仓库编码写作 `W-1001`，实际演示数据为 `WH01`，照抄示例会导入失败

### 安全

- 密码 BCrypt 存储，初始化密码可通过 `LITEERP_ADMIN_PASSWORD` 覆盖
- JWT 密钥从配置或环境变量读取，长度不足自动补足 32 字节
- 跨租户 id 一律先 `selectById`（自动带租户条件），查不到即 404，不泄露存在性
- SQL 全参数化，`QueryWrapper` 列名均为代码常量

### 已知限制

不含总账 / 凭证体系（定位是往来账）；无批次与序列号；Excel 导入仅支持 `.xlsx` 且单文件 ≤ 5000 行；期初建账不可对已有库存的物料二次导入；JWT 无服务端黑名单；审计表无归档。完整清单见 `docs/ARCHITECTURE.md` 第十二节。

### 升级说明

首个版本，不存在历史数据兼容问题。

**后续版本承诺**：Flyway 迁移脚本只增不改。升级步骤为「备份数据库 → 替换 jar → 重启（迁移自动执行）」，不破坏既有数据。

---

## 版本号规则

| 变化 | 版本位 | 例子 |
| --- | --- | --- |
| 不兼容的接口或数据结构变更，需人工干预 | MAJOR | 租户模型调整、单据状态机重构 |
| 向下兼容的新功能 | MINOR | 新增库存调整单、新增反核销 |
| 向下兼容的问题修复 | PATCH | 修复红冲金额精度、修正报表口径 |

预发布版本用 `v1.1.0-rc.1` 形式，不带 `rc` 的标签才视为稳定版。

---

[v1.1.0]: https://github.com/smallanorak/erp/releases/tag/v1.1.0
[v1.0.0]: https://github.com/smallanorak/erp/releases/tag/v1.0.0
[Unreleased]: https://github.com/smallanorak/erp/compare/v1.1.0...HEAD