# 更新日志

本文件记录 LiteERP 的所有对外变更。

格式遵循 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)，版本号遵循 [语义化版本](https://semver.org/lang/zh-CN/)。
日期格式为 `YYYY-MM-DD`，时区为北京时间。

**维护约定**：每次发版必须更新本文件。合并 PR 时若涉及用户可见的行为变化，请同步在 `Unreleased` 段落登记，发版时整段迁入对应版本标题下。

---

## [Unreleased]

暂无。

---

## [v1.3.0] - 2026-12-05

这一版补的是**日常使用**里最缺的三块，而不是账务严格性：谁能做什么（权限码）、单子怎么给外部看（打印）、这批货从哪来（批次追溯）。前三个版本都在"纠错链路"上加固，用户真正的日活却是"录单—打印—发货—对账"，这次把这三件事拉齐。

### 新增

**期初应收应付导入（上线阻断项）**

- 新建账套时最挡路的一件事：`fin_ar_ap` 只能由出入库单据产生，历史未收未付的账进不来，等于让用户从零开始记账
- 接口 `POST /api/fin/arap/opening-import?type=AR|AP`、`GET /api/fin/arap/opening-template?type=AR|AP`（权限码 `fin:opening`）
- Excel 全量校验，任一行有问题整批拒绝并报行号；导入的台账来源标记为 `OPENING`，与业务单据产生的账在台账里可区分、也可追溯

**账龄分析**

- 台账启用到期日（`fin_ar_ap.due_date` 在 V1 就建了列，此前一直没用起来），业务单据按账期自动生成；接口 `GET /api/fin/arap/aging?type=AR|AP` 输出 30/60/90/90 天以上四档
- 前端「应收应付」页新增账龄视图

**审计日志查询页**

- 此前审计只落库、没有任何查询入口，"账能倒查到人"这句承诺停在数据库里
- 接口 `GET /api/system/audit`（权限码 `sys:audit`），前端新增「系统设置 → 审计日志」页面，可按人、模块、时间筛

**权限码模型**

- 23 个权限码：`menu:*` 7 个（工作台、基础档案、采购、销售、库存、往来账、系统设置）+ `*:action` 16 个（`md:edit`、`pur:order`、`pur:receipt`、`pur:reverse`、`sal:order`、`sal:shipment`、`sal:reverse`、`inv:view`、`inv:adjust`、`fin:view`、`fin:settle`、`fin:reverse`、`fin:opening`、`sys:user`、`sys:role`、`sys:audit`）
- 新表 `sys_permission`（权限字典）、`sys_role_permission`（角色授权），Flyway `V6__add_permission.sql`
- 接口 `GET /api/system/roles`、`GET /api/system/roles/permissions`、`GET /api/system/roles/{id}/permissions`、`PUT /api/system/roles/{id}/permissions`（覆盖式保存）
- 五个内置角色 ADMIN / PURCHASER / SALES / WAREHOUSE / FINANCE 的默认授权矩阵由 `AdminInitializer` 在启动时补齐，**只在角色当前无任何授权时灌入**，绝不覆盖管理员后来手工调整的结果
- 前端新增「系统设置 → 角色权限」：左侧角色列表，右侧按模块分组的权限勾选矩阵，带组内全选 / 半选
- 前端权限三层：路由 `meta.perm` 守卫（进不去就跳工作台并提示原因）、菜单项 `v-if`（看不见）、按钮级 `can()`（点不动，基础档案降级为只读）

**单据打印模板**

- 独立打印路由 `/print/:type/:id`，不进主布局——打印时不带侧边栏比事后用 CSS 藏更干净
- 支持采购入库单、销售出库单：A4 版面、公司抬头、单据标题、三列 meta 区、明细表带合计行、**金额大写**、签字栏（制单/审核/仓管签字或客户签收/日期）、页脚
- 没有引入 JasperReports 之类的模板引擎：中小企业打印需求稳定，一个 `@media print` 的 Vue 页面够用，省掉一套模板设计器与字体授权
- 明细表新增批次号列，与批次追踪配套

**批次 / 序列号追踪**

- 物料档案新增「批次管理」开关（`md_material.batch_managed`），按物料粒度启用
- `inv_txn`、`pur_receipt_item`、`sal_shipment_item`、`inv_adjustment_item` 四张表新增 `batch_no`，Flyway `V7__add_batch_tracking.sql`
- 接口 `GET /api/inv/batches`：按仓库 / 物料 / 批次聚合的余量清单，只返回余量不为 0 的批次
- 入库不填批次号（物料已启用批次管理）→ `PARAM_ERROR`；出库该批次余量不足 → `2001`，提示语明确写"批次【X】在【Y】余量 Z，不足 N"
- 出入库流水支持按批次号搜索；流水页与打印单均展示批次号
- 前端新增「库存管理 → 批次余量」页面；采购入库、销售出库弹窗均带批次号输入，启用批次管理的物料在前端先标红提示，不让人填完才被后端打回

### 设计决策

**权限码随 JWT 下发，改权限需重登。** 登录时把权限码算好塞进 `perms` claim，而不是每个请求查一次库。一次请求零额外查询，代价是管理员调整授权后当事人要退出重登才生效——这个代价换来的简单性在小团队账套里划算，但必须写在界面和文档里，否则会出现"我明明给了权限他还是 403"的工单。角色权限页已就此加了提示文案。

**超级管理员不走角色关联。** `sys_user.is_admin = 1` 的用户登录时直接注入全量权限码。这样即使有人把 ADMIN 角色的授权改坏，也总还有账号能进系统把它修回来。

**批次不建余额表。** 批次余量由 `inv_txn` 按 (仓库, 物料, 批次号) 聚合得出，不另设批次余额表。双写必然会出现"批次账与库存账对不上"，而库存只有一个真相（`inv_stock`），批次是流水的维度，不是第二份余额。代价是余量查询走聚合，靠 `idx_txn_batch`、`idx_txn_batch_wh` 两个索引支撑；中小企业单账套流水几十万行完全够用，真到千万级再上物化表，那时也知道该按什么维度物化。

**批次只做追溯，不做批次级个别计价。** 成本口径仍是物料的移动加权平均。批次个别计价是另一量级的功能，且有明确会计前提（先进先出还是指定批次），不该混在追溯能力里悄悄生效。

**红冲按原批次回补。** 入库红冲扣回原批次、出库红冲冲回原批次。若不做这一步，批次管理的物料红冲会直接失败（出库无批次号），或者账回到一个凭空冒出的空批次上。

### 变更

- 所有写接口按权限码加 `@PreAuthorize`；**查询接口一律不设权限码**（登录即可看），只有写操作受控
- `SysUserController` 的 `hasRole('ADMIN')` 全部改为 `hasAuthority('sys:user')`，管理员身份不再硬编码在注解里
- 库存流水关键字搜索扩展到批次号

### 修复

- `V7__add_batch_reserved.sql` 与 `V7__add_batch_tracking.sql` 版本号撞车，Flyway 启动直接报 `Found more than one migration with version 7`。删除前者（列结构已被后者完全覆盖）
- 旧迁移脚本的编译产物残留在 `erp-server/target/classes` 里被打进 jar，源码删了仍然报冲突。对 `erp-server` 执行 `clean install` 才真正清掉
- `MdMaterial.batchManaged` 被重复声明一次，一个字段重复让整个 masterdata 模块的 Lombok 注解处理崩溃，报出的却是"MdWarehouse 未实现 CodedEntity 的 getName()"这类误导性错误
- 一次批量替换误删了销售出库 `changeStock` 的 `.refId(...).build())` 与成本回写两行，已补回

### 验证

- 冒烟脚本新增第 15 节（权限码）、第 16 节（批次）、第 17 节（期初往来导入 / 账龄 / 审计日志），断言 50 → **72 项**
  - 权限：管理员全量权限码、角色授权幂等保存、受限账号拿到角色授权但不含未授权码、缺 `md:edit` 的账号删除物料被 403 拦截
  - 批次：启用开关、无批次入库被拦、带批次入库、余量清单、总库存够但批次不够被拦、清零后从清单消失、红冲出库回补
  - 往来与审计：账龄四档、审计有记录、期初应收/应付导入成功、导入的台账可追溯来源
- 全新空库首跑 72/72 PASS
- 批次链路另用独立探针逐项核对（物料启批次 → 采购入库 → 余量 → 超量出库拦截 → 正常出库 → 红冲回补），全部符合预期后才并入冒烟
- 前端 `npm run build` 通过

### 升级说明

- Flyway `V6__add_permission.sql` 只新建两张表并插入 23 条权限字典，`V7__add_batch_tracking.sql` 只给既有表加列与索引，均不修改既有列，可直接滚动升级
- 升级后**所有人都需要重新登录一次**才能拿到新的 JWT（含 `perms` claim）；升级前签发的旧 token 中没有权限码，调用写接口会被 403
- 角色与权限的关联刻意不在 SQL 里预置（角色由 `AdminInitializer` 启动时创建，Flyway 跑在它之前），首次启动会按默认矩阵补齐

---

## [v1.2.0] - 2026-12-04

补上**在库修正的合法入口**。在此之前，除期初建账外，系统没有办法说明"盘点少了 3 件""样品领用 2 件"这类事——用户只能拿红冲去凑，单据链路因此失真：一张销售出库单被红冲，账面上等于"这单没发生过"，但货确实出去了。

### 新增

- **库存调整单（盘盈 / 盘亏）**：盘点差异、报损、样品领用、部门领用的统一入口
  - 接口 `GET /api/inv/adjustments`、`GET /{id}`、`POST /`、`POST /{id}/confirm`、`POST /{id}/cancel`、`POST /{id}/reverse`
  - 单据号前缀 `PY`（盘盈）/ `PK`（盘亏），由数据库序列生成，与业务单据同一套规则
  - 状态机 `DRAFT → CONFIRMED → REVERSED`，草稿可 `CANCELLED`；确认与红冲都用 CAS 抢占，双击不会让同一张单过两次账
  - 明细带物料编码/名称/单位冗余，与采购、销售明细表保持同一范式
  - 前端新增「库存管理 → 库存调整」页面：列表（按类型/状态/关键字筛选）、新建弹窗、明细弹窗
- 错误码 `2003` 调整单状态不允许该操作
- 库存流水业务类型新增四种：`STOCK_ADJUST_IN`（盘盈）、`STOCK_ADJUST_OUT`（盘亏）及其红冲类型

### 设计决策

这版有两处刻意的"不自由"，都是为了避免账做错：

- **一张单只走一个方向**：`PROFIT` 只增、`LOSS` 只减。库存唯一写入口 `changeStock` 要求业务类型有明确方向（方向为 0 会被拒），让单据迁就写入口，比改这个核心方法安全得多。一次盘点有盈有亏就开两张单——数字上完全等价
- **盘亏单价禁止手工填写**：盘盈的入账单价由操作人指定（缺省取物料参考进价），因为盘盈本质是"发现了不知来路的货"，只能由人判断值多少钱；而盘亏过账时一律按当前移动加权平均成本结转。允许手填盘亏单价，等于允许操作人随手调节本期损益

红冲的成本处理同样不对称：盘盈红冲按**当前均价**出库（这批货早已混进库存统一计价，按原入账价抽走会凭空制造成本差异），盘亏红冲按**原结转成本**入账。

### 变更

- 删除未使用的 `BizType.STOCK_ADJUST`（方向 0，会被 `changeStock` 拒绝，是个埋着的坑），拆成上面四个有方向的枚举
- 库存流水页的业务类型文案补齐红冲类型

### 修复

- 调整单确认过账后，汇总回写误用 `updateById` 把 CAS 之前读到的 `DRAFT` 状态一起写了回去——单据明明已过账却仍显示草稿，重复确认也拦不住（冒烟第 14 节首次运行即暴露，`[FAIL] 盘盈单过账成功`）。改为只更新 `total_qty` / `total_amount` 两个字段

### 验证

- 冒烟脚本新增第 14 节，断言 40 → **50 项**：盘盈过账、库存增量、单价回填、重复确认拦截、盘亏按均价结转、盘亏超量抛 `2001`、盘盈红冲回落、重复红冲拦截
- 全新空库首跑 50/50 PASS，同库重复执行 50/50 PASS
- 前端 `npm run build` 通过

### 升级说明

- Flyway `V5__add_inventory_adjustment.sql` 只新建 `inv_adjustment`、`inv_adjustment_item` 两张表与三个索引，不改动既有表，可直接滚动升级
- 若你曾在二次开发中引用 `BizType.STOCK_ADJUST`，需改为按方向选择 `STOCK_ADJUST_IN` 或 `STOCK_ADJUST_OUT`
- 无需数据迁移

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

[v1.3.0]: https://github.com/smallanorak/erp/releases/tag/v1.3.0
[v1.2.0]: https://github.com/smallanorak/erp/releases/tag/v1.2.0
[v1.1.0]: https://github.com/smallanorak/erp/releases/tag/v1.1.0
[v1.0.0]: https://github.com/smallanorak/erp/releases/tag/v1.0.0
[Unreleased]: https://github.com/smallanorak/erp/compare/v1.3.0...HEAD