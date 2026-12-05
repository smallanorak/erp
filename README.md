# LiteERP

**面向中国中小企业的轻量开源 ERP：进销存 + 往来账 + 经营报表，一条命令跑起来。**

[English](README.en.md) | 简体中文

[![Java](https://img.shields.io/badge/Java-17-blue)](https://openjdk.org/projects/jdk/17/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.3-6db33f)](https://spring.io/projects/spring-boot)
[![Vue](https://img.shields.io/badge/Vue-3.5-42b883)](https://vuejs.org/)
[![License](https://img.shields.io/badge/License-MIT-green)](LICENSE)

![经营看板](docs/screenshots/02-dashboard.png)

---

## 它解决什么问题

中小企业上 ERP 的真实困境不是"没有系统"，而是三件事：

1. **大厂 ERP 太重**：实施周期以月计，顾问费比软件贵，5 个人的公司要养一套 SAP 逻辑。
2. **SaaS 版太贵且不放心**：按人年付费，数据在别人服务器，老板不敢把成本价放上去。
3. **开源版太难用**：Odoo 要装 Python 全家桶，ERPNext 要 8G 内存，二开成本比自研还高。

LiteERP 的取舍很明确：**只做中小企业 80% 的高频场景（采购—库存—销售—往来账—经营报表），把部署和二次开发成本压到最低。**

- 一个 Spring Boot 进程，不拆微服务
- H2 文件库零依赖启动，MySQL 一条 compose 上生产
- 多租户内建，既能私有化单租户，也能一套系统服务多个客户
- 全链路审计，账能倒查到单据，单据能倒查到人

---

## 30 秒跑起来

### 方式一：本地开发（零外部依赖）

```bash
# 后端（H2 文件库，数据落在 ./data/liteerp.mv.db，重启不丢）
mvn clean install -DskipTests
java -jar erp-server/target/lite-erp.jar --spring.profiles.active=dev

# 前端
cd erp-web && npm install && npm run dev
```

打开 http://localhost:5173 ，用 `admin / admin123` 登录。接口文档：http://localhost:8080/doc.html

需要一套可重复灌入的初始数据（主数据 + 一段完整业务流水）：

```bash
BASE_URL=http://localhost:8080 python3 scripts/seed_demo.py
```

脚本会建 6 个物料（3 个启用批次管理、1 个有保质期）、2 个仓库、2 家供应商、3 家客户，并走完采购入库、销售出库、采购退货、仓库调拨、发票登记，其中留了一个 **30 天后到期**的批次，用来检查临期预警。可重复执行。

### 方式二：Docker Compose（MySQL 生产形态）

```bash
# 一条命令：编译前端 → 打进 Nginx 镜像 → 起 MySQL + 后端 + Web
docker compose -f deploy/docker-compose.yml up -d --build
```

访问 http://localhost（Nginx 80 端口），后端首次启动自动建表。**上生产前必须做三件事**（详细清单见 [部署指南](docs/DEPLOY.md)）：

1. 设置 `JWT_SECRET`（≥32 字节随机串）——不设会**启动失败**，这是有意为之
2. 设置 `LITEERP_ADMIN_PASSWORD`，或让系统生成一次性随机口令后立刻改密
3. 改掉 MySQL 的默认 root 密码

### 方式三：只验一遍业务闭环

```bash
BASE_URL=http://localhost:8080 python3 scripts/smoke_test.py
```

只用标准库，Linux / macOS / Windows 行为一致。23 步覆盖：登录 → 主数据 → 采购订单与入库 → 销售订单与出库 → 采购退货 → 仓库调拨 → 发票登记与推荐勾稽 → 经营报表 → 对账单 → Excel 导出 → 系统参数 → 插件扩展点 → 临期预警 → 草稿单 PUT 修改 → **最低售价闸门** → **信用额度闸门** → **库龄 / 月度趋势 / 最近成交价**。

后端另有 40 个 JUnit 用例（移动加权平均成本、成本结转、超量出库拦截、保质期推算、**单位折算边界 6 个**、**跨租户隔离 2 个**、**主键精度回归 1 个**、**登录账套定位 3 个**、**账实一致 4 个**、**并发扣减 1 个**、**链路标识 3 个**、**备份包结构 1 个**、**信用额度与最低售价 8 个**、**库龄 FIFO 与趋势 4 个**、鉴权与健康检查），`mvn test` 直接跑。

销售的两道闸门是"能拒绝，也能放行"都验过的：冒烟测试里专门建一个只有 SALES 角色的账号去下单——低于最低价被拒、超额确认被拒；同一个请求换管理员就放行，证明拦的不是人而是权限码。

其中"账实一致"这一组是专门回答"数字对不对"的：入库后库存金额必须等于流水金额合计、出库红冲后金额要回到出库前、盘亏再冲回不能出现分位误差、多仓金额合计等于入库总额。**这组用例第一次跑就抓到一个真 bug**：红冲如果不带成本，会把库存均价冲成 0（货还在、钱没了），已修。

多单位全链路用 `scripts/verify_multi_unit.py` 单独验：买 2 吨 → 库存 2000 公斤、金额 6000；卖 0.5 吨 → 库存 1500 公斤。主键精度用 `node scripts/verify_id_precision.mjs`（与浏览器同一套 IEEE754 语义）。前端按需引入后要验"页面真能渲染"，先 `npm run build`，再 `python3 scripts/preview_server.py`（起 dist 静态服务，`/api` 反代到 8088），然后 `pwsh scripts/verify-ui.ps1 -BaseUrl http://127.0.0.1:4180`（Edge headless + CDP，断言 KPI 卡、菜单、表格行数与图标都渲染出来，且控制台无 error，顺带刷新截图）；首屏体积用 `python3 scripts/bundle_size.py` 量，当前 **101.3 KB gzip**。

---

## 备份与恢复

ERP 最怕的不是"功能少"，是数据丢了找不回来。所以备份不是文档里的一句话，而是两条能跑的命令：

```bash
# 备份：登录 → 调管理员接口 → 落盘 → 打印行数快照
python3 scripts/backup.py --out backups

# 恢复（先停服务！脚本会探测端口，占用中直接拒绝）
python3 scripts/restore.py --file backups/liteerp-backup-20261205-133656.zip --data-dir data
python3 scripts/smoke_test.py    # 恢复后必须全绿
```

备份包里是 `manifest.json`（结构版本 + 11 张关键表的行数）+ 库文件。H2 走数据库自己的 `BACKUP TO`，在线一致、不用停服；MySQL 调 `mysqldump`，没装就直接报错，**不会给你一个"看起来成功"的空包**。界面上「系统设置 → 数据备份」是同一个接口。

恢复演练是实测过的，不是推演：备份时物料 20 行 → 手工加一条 `SENTINEL-001` → 停服恢复 → 哨兵消失、行数回到 20、冒烟 20/20 全绿。旧库不会被直接删，而是改名成 `data.before-restore-<时间戳>` 留着。

---

## 可观测性

用户说"保存很慢"时的第一句话应该是"把页面右下角那串 traceId 发我"，而不是"你重启试试"。

- 每个请求都有 16 位 `traceId`：响应头 `X-Trace-Id`、响应体 `traceId`、日志行前三段统一带上；上游传了 `X-Trace-Id` 就原样复用
- 超过 1 秒的请求单独打一行 `慢请求`，直接 grep
- `/actuator/metrics`（`http.server.requests` 含各接口耗时分位）只对管理员开放，未登录返回 401

```bash
curl -H "Authorization: Bearer $TOKEN" http://localhost:8080/actuator/metrics/http.server.requests
```

---

## 与同类项目对比

| | **LiteERP** | Odoo | ERPNext | 金蝶精斗云 |
| --- | --- | --- | --- | --- |
| 部署方式 | 单个 jar / 一条 compose | Python 全家桶 + PostgreSQL | Docker + MariaDB + Redis | SaaS，数据在厂商 |
| 首次可用耗时 | 约 2 分钟（H2 零依赖） | 半天起 | 半天到一天 | 分钟级，但要开通与培训 |
| 内存占用 | 一个 JVM（默认 512 MB 级） | 2 GB+ | 建议 8 GB | 不适用 |
| 中文原生 | 是（中文界面、中文单据、中国税率） | 需装语言包，中国本地化靠社区 | 中文可用，本地化一般 | 是 |
| 多租户 | 内建（一套系统服务多个客户） | 企业版特性 | 站点级 | 是 |
| 信用额度 / 最低售价拦截 | 内建，且按权限码放行 | 需配置或二开 | 有额度，配置偏重 | 有，走审批流 |
| 库龄 / 月度趋势 | 内建（FIFO 摊销，四档金额与总账闭合） | 报表需配置 | 有，需建报表 | 有，标准报表 |
| 二次开发 | Java / Vue，模块边界清晰 | Python，学习曲线平缓但代码量大 | Python + Frappe 框架 | 不开放 |
| 协议 | MIT（可闭源分发） | LGPL / 企业版 | GPLv3 | 商业订阅 |
| 明确不做 | 生产制造、财务总账、HR | 什么都有，所以什么都重 | 同左 | 聚焦小微企业 |

一句话：**要一条命令跑起来、看得懂代码、账能对上，选 LiteERP；要全模块开箱即用，接受实施成本，选 Odoo / ERPNext。**

---

## 界面

| 经营报表（毛利/周转/价格趋势） | 发票台账与勾稽 |
| --- | --- |
| ![经营报表](docs/screenshots/03-reports.png) | ![发票台账](docs/screenshots/04-invoices.png) |

| 库龄分析（FIFO 四档，合计等于库存金额） | 月度趋势（销售额 / 毛利） |
| --- | --- |
| ![库龄分析](docs/screenshots/14-aging.png) | ![月度趋势](docs/screenshots/15-trend.png) |

| 批次余量与效期 | 库存余额 |
| --- | --- |
| ![批次余量](docs/screenshots/05-batches.png) | ![库存余额](docs/screenshots/06-stocks.png) |

| 采购入库 | 移动端查询（手机/扫码枪） |
| --- | --- |
| ![采购入库](docs/screenshots/07-purchase-receipts.png) | ![移动端](docs/screenshots/08-mobile.png) |

| 多单位物料（主单位 + 副单位） | 首启向导（空库三步上手） |
| --- | --- |
| ![多单位](docs/screenshots/10-materials-unit.png) | ![首启向导](docs/screenshots/09-setup-wizard.png) |

截图由脚本生成，不是手工贴图：`python scripts/preview_server.py` 起构建产物 + `pwsh scripts/verify-ui.ps1` 断言并出图（Edge headless 走 CDP，不引 Playwright）。

---

## 已实现能力

| 模块 | 能力 |
| --- | --- |
| 基础档案 | 物料（编码/规格/税率/保质期/批次开关/**主单位 + 副单位与换算率**）、客户、供应商、仓库、计量单位；全部支持 Excel 批量导入与模板下载（全量校验，出错整批拒绝并报行号） |
| 采购 | 采购订单（草稿/确认/关闭/作废，**可按副单位下单**）、采购入库（分批、防超收、可录生产日期）、**采购退货**（按入库行退、防超退、红字冲应付） |
| 销售 | 销售订单、销售出库（防超发、自动结转成本，**可按副单位开单**）、**销售退货**（按出库成本回补库存、红字冲应收）、已出库单据红冲 |
| 库存 | 仓库×物料余额、出入库流水、移动加权平均成本、低库存预警、期初建账导入、盘盈/盘亏、**仓库调拨**（成本守恒）、**库存/流水/批次/往来 Excel 导出** |
| 批次与效期 | 按物料启用批次管理，入出库带批次号，批次余量由流水实时聚合；**效期按生产日期 + 保质期推算，临期/过期预警**（页面 + 接口 + 移动端） |
| 价税 | 单据同时记金额、不含税额、税额；物料级税率（默认 13%）；往来台账与发票台账口径一致 |
| 往来账 | 应收应付台账（含期初导入）、账龄四档分析、按往来单位汇总、收付款单、逐笔核销、反核销 |
| 发票 | **进项/销项发票台账、票单勾稽（部分勾稽、取消勾稽、余额校验）、智能推荐可勾稽单据、差异清单** |
| 报表 | **老板看板**（赚多少/欠多少/压多少）、**毛利排行**（按客户/物料）、**库存周转天数**、**采购价格趋势**、**四张报表都能导出 Excel（文件内带口径说明）**、**客户/供应商对账单打印** |
| 打印 | 采购入库单、销售出库单、**对账单** A4 打印，含金额大写与签字栏 |
| 系统 | 多租户（**在线开通租户、启停、续期**）、JWT 登录（**多账套可选账套编码**）、**30 个权限码**的角色授权矩阵（菜单/路由/按钮三级）、用户管理、审计日志、**系统参数**（公司抬头、打印落款、默认仓、临期天数）、**插件扩展点（SPI）**、**一键备份（H2 在线 / MySQL mysqldump）**、**全链路 traceId + 管理员指标端点** |
| 移动端 | `/m` 单页：扫码/输入编码查库存、看临期预警，仓管不用开电脑 |

---

## 技术栈

- **后端**：JDK 17 / Spring Boot 3.3 / MyBatis-Plus 3.5 / Flyway / Spring Security + JWT / Apache POI
- **数据库**：MySQL 8（生产）/ H2 文件库（开发、单机，MySQL 兼容模式）
- **前端**：Vue 3.5 / Vite 5 / Element Plus（**按需引入，首屏 101 KB gzip**）/ Pinia
- **部署**：Docker Compose + Nginx（前端在镜像内构建，不再需要手工拷 dist）
- **CI**：GitHub Actions —— 后端 `mvn verify` + 前端 `npm run build` + **起 jar 跑真实接口冒烟与备份校验**，打 tag 时构建镜像并推 GHCR

---

## 项目结构

```
erp/
├── erp-common       # 统一响应、异常、基础实体、单据号、插件 SPI、SqlMaps
├── erp-framework    # 安全、多租户、ORM、审计、Excel、接口文档
├── erp-system       # 租户开通、用户、角色、参数、语言包
├── erp-masterdata   # 物料、客户、供应商、仓库、单位
├── erp-inventory    # 库存余额、流水、批次、效期、调拨（库存唯一写入口）
├── erp-finance      # 应收应付、收付款、核销、发票、报表、对账单
├── erp-purchase     # 采购订单、入库、退货
├── erp-sales        # 销售订单、出库、退货
├── erp-server       # 启动模块、Flyway 迁移、运行时配置、单测
├── erp-web          # Vue3 管理后台（含 /m 移动端与 /print 打印页）
├── deploy           # docker-compose、Dockerfile、Dockerfile.web、nginx
├── docs             # PRD、架构设计、部署、贡献指南、截图
└── scripts          # 冒烟测试、示例数据、截图脚本
```

依赖方向严格单向：`接入层 → 业务域 → 主数据 → common`，不允许反向依赖。

---

## 口径与边界（重要，别猜）

系统里每个数字都写得出算法，这比数字好看更重要：

- **库存成本**：移动加权平均。入库按 `(原金额 + 本次金额) / (原数量 + 本次数量)` 重算均价，出库按当前均价结转。
- **毛利**：销售额（已确认出库，扣已确认销售退货）- 出库成本。不含未发货订单。
- **库存周转天数**：期末库存金额 ÷ 日均出库成本，日均按查询区间天数算。没有出库即视为积压（页面标「零出库」）。
- **对账单**：期末 = 期初 + 本期发生 - 本期收付款，三个数必须能对上，对不上就是账有问题。
- **发票勾稽**：一张发票可勾多张单据，一张单据也可被多张发票勾；勾稽金额不得超过发票余额，也不得超过单据余额。
- **批次余量**：不设"批次余额表"，由出入库流水实时聚合——所以批次账和库存账不存在对不上的可能。
- **多单位**：库存、成本、报表永远只认**主单位**；副单位（吨/桶/箱）只在录入时折算。单据行同时保留"录入 2 吨"与"折合 2000 公斤"，退货、调拨、盘点一律按主单位。
- **信用额度**：订单**确认**时占用，占用额 = 该客户所有未结应收余额之和；额度为 0 或空表示不设限。超额拦在确认这一步，草稿可以随便存——先把单子谈好，再回来报批。
- **最低售价**：按**主单位口径**比较，避免"按吨录入、按公斤限价"对不上；0 表示不限价。低于限价需要 `sal:price-override`，超额确认需要 `sal:credit-override`，两个码默认只给管理员。
- **库龄**：按流水先进先出摊销——出库先吃最早批次，剩下的余量按各自入库日算账龄；入库日优先取采购入库单的业务日期（补录上月单子，库龄就从上月算）。金额按当前移动平均成本计价，所以四档金额之和恒等于库存金额，报表可以直接拿去对账。
- **最近成交价**：优先取该客户上一张已确认出库的单价，新客户没有历史才退回全局最近一次，并且把客户名一起显示出来——不然销售会把它当成本客户的历史价。
- **月度趋势**：没有单据的月份也要出现 0，否则折线会把 7 月和 9 月连成一条，看着像"一直没断过"。

**明确不做**（不是漏了，是不做）：生产制造（BOM/工单）、财务总账（凭证/报表）、HR、审批流引擎、移动原生 App。这些是"另一个产品"的范围，硬塞进来只会让核心流程变慢。

---

## 文档

- [产品需求文档（PRD）](docs/PRD.md) —— 产品、运营、用户三视角的完整设计推演
- [技术设计方案](docs/ARCHITECTURE.md) —— 模块划分、核心决策、并发与一致性、扩展点
- [部署指南](docs/DEPLOY.md) —— 本地、单机、Docker、生产注意事项
- [贡献指南](docs/CONTRIBUTING.md) —— 开发规范、提交约束、代码红线
- [更新日志](CHANGELOG.md) —— 每个版本做了什么、修了什么、升级要注意什么
- [v1.5.0 全景审查](docs/REVIEW-v1.5.0.md) —— 从代码、UI、定价、开源运营九个头逐条挑毛病，问题是真跑了接口才写的
- [旧库升级演练](docs/UPGRADE-DRILL.md) —— 拿 v1.3.0 的真实库直接升到 v1.5.0 的完整记录与复现命令
- [English README](README.en.md)

---

## 设计红线

这几条不是建议，是硬约束，所有 PR 都必须遵守：

1. **库存只有一个写入口**：任何模块不得直接 `update inv_stock`，必须走 `InventoryService.changeStock()`。
2. **租户隔离在 SQL 层**：所有查询由 `TenantLineInnerInterceptor` 自动注入 `tenant_id`；多表 join 报表用 JdbcTemplate 时显式带 `tenant_id`。
3. **单据过账不可逆改**：已确认单据不能直接改或删，只能作废/红冲，账要能复盘。
4. **金额与数量用 `BigDecimal`**：禁止 double/float，禁止在 Service 里做四舍五入之外的隐式精度丢失。
5. **审计优先于性能**：所有写操作落 `sys_audit_log`，宁可慢 1ms，不能说不清谁改的。
6. **SQL 别名写 snake_case**：出口统一经 `SqlMaps` 转 camelCase，否则 H2 与 MySQL 的列标签大小写差异会打到前端。

---

## 开源协议

[MIT](LICENSE)。商用、二次开发、闭源分发均允许，保留版权声明即可。