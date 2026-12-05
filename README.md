# LiteERP

**面向中国中小企业的轻量开源 ERP：进销存 + 往来账，一条命令跑起来。**

[![Java](https://img.shields.io/badge/Java-17-blue)](https://openjdk.org/projects/jdk/17/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.3-6db33f)](https://spring.io/projects/spring-boot)
[![Vue](https://img.shields.io/badge/Vue-3.5-42b883)](https://vuejs.org/)
[![License](https://img.shields.io/badge/License-MIT-green)](LICENSE)

---

## 它解决什么问题

中小企业上 ERP 的真实困境不是"没有系统"，而是三件事：

1. **大厂 ERP 太重**：实施周期以月计，顾问费比软件贵，5 个人的公司要养一套 SAP 逻辑。
2. **SaaS 版太贵且不放心**：按人年付费，数据在别人服务器，老板不敢把成本价放上去。
3. **开源版太难用**：Odoo 要装 Python 全家桶，ERPNext 要 8G 内存，二开成本比自研还高。

LiteERP 的取舍很明确：**只做中小企业 80% 的高频场景（采购—库存—销售—往来账），把部署和二次开发成本压到最低。**

- 一个 Spring Boot 进程，不拆微服务
- H2 内存库零依赖启动，MySQL 一条 compose 上生产
- 多租户内建，既能私有化单租户，也能一套系统服务多个客户
- 全链路审计，账能倒查到单据，单据能倒查到人

---

## 30 秒跑起来

### 方式一：本地开发（零外部依赖）

```bash
# 后端（H2 内存库，启动即用）
mvn clean install -DskipTests
java -jar erp-server/target/lite-erp.jar --spring.profiles.active=dev

# 前端
cd erp-web && npm install && npm run dev
```

打开 http://localhost:5173 ，用 `admin / admin123` 登录。

后台接口文档：http://localhost:8080/doc.html

### 方式二：Docker Compose（MySQL 生产形态）

```bash
# 1. 先构建前端产物并放到 nginx 的挂载目录
cd erp-web && npm install && npm run build && cd ..
mkdir -p deploy/web && cp -r erp-web/dist/* deploy/web/

# 2. 起一套完整环境（MySQL + 后端 + Nginx）
cd deploy
docker compose up -d
```

访问 http://localhost（Nginx 80 端口），后端首次启动自动建表并初始化演示数据。生产前务必按 [部署指南](docs/DEPLOY.md) 的检查清单替换默认密码与 JWT 密钥。

### 方式三：只验一遍业务闭环

```bash
pwsh ./scripts/smoke-test.ps1 -BaseUrl http://localhost:8080
```

脚本会跑完整链路：登录 → 采购下单 → 入库 → 库存增加 → 生成应付 → 销售下单 → 出库 → 结转成本 → 生成应收 → 收款核销 → 超卖拦截 → Excel 批量导入 → 单据红冲 → 反核销 → 库存调整（盘盈/盘亏）→ 权限拦截 → 批次追踪，共 72 项断言。断言基于库存增量而非绝对值，可在同一个库上反复执行，也能在全新空库上首跑全绿。

---

## 已实现能力

| 模块 | 能力 |
| --- | --- |
| 基础档案 | 物料、客户、供应商、仓库、计量单位；全部支持 Excel 批量导入与模板下载（全量校验，出错整批拒绝并报行号） |
| 采购 | 采购订单（草稿/确认/关闭/作废）、采购入库（支持分批、防超收）、已入库单据红冲 |
| 销售 | 销售订单、销售出库（防超发、自动结转成本）、已出库单据红冲（按原成本回补库存） |
| 库存 | 仓库×物料 库存余额、出入库流水、移动加权平均成本、低库存预警、期初建账导入、盘盈/盘亏调整（盘亏成本按均价自动结转，可红冲） |
| 批次 | 按物料启用批次管理，入出库带批次号，批次余量由流水实时聚合；出库单独校验批次余量（总库存够不代表这一批够） |
| 打印 | 采购入库单、销售出库单 A4 打印，含金额大写与签字栏 |
| 往来账 | 应收应付台账（含期初导入）、账龄四档分析、按往来单位汇总、收付款单、逐笔核销、反核销（撤销核销并还原余额） |
| 系统 | 多租户、JWT 登录、23 个权限码的角色授权矩阵（菜单/路由/按钮三级控制）、用户管理、审计日志查询 |
| 看板 | 本月采购/销售额、库存金额、应收应付、低库存 Top 榜 |

---

## 技术栈

- **后端**：JDK 17 / Spring Boot 3.3 / MyBatis-Plus 3.5 / Flyway / Spring Security + JWT / Apache POI（Excel 导入导出）
- **数据库**：MySQL 8（生产）/ H2 MySQL 模式（开发、演示）
- **前端**：Vue 3.5 / Vite 5 / Element Plus / Pinia
- **部署**：Docker Compose + Nginx

---

## 项目结构

```
erp/
├── erp-common       # 统一响应、异常、基础实体、单据号生成
├── erp-framework    # 安全、多租户、ORM、审计、接口文档
├── erp-system       # 租户、用户、角色、登录
├── erp-masterdata   # 物料、客户、供应商、仓库、单位
├── erp-inventory    # 库存余额、流水、库存变动唯一入口
├── erp-finance      # 应收应付、收付款、核销
├── erp-purchase     # 采购订单、采购入库
├── erp-sales        # 销售订单、销售出库
├── erp-server       # 启动模块、迁移脚本、运行时配置
├── erp-web          # Vue3 管理后台
├── deploy           # docker-compose、Dockerfile、nginx
├── docs             # PRD、架构设计、部署、贡献指南
└── scripts          # 冒烟测试、运维脚本
```

依赖方向严格单向：`接入层 → 业务域 → 主数据 → common`，不允许反向依赖。

---

## 文档

- [产品需求文档（PRD）](docs/PRD.md) —— 产品、运营、用户三视角的完整设计推演
- [技术设计方案](docs/ARCHITECTURE.md) —— 模块划分、核心决策、并发与一致性、扩展点
- [部署指南](docs/DEPLOY.md) —— 本地、单机、Docker、生产注意事项
- [贡献指南](docs/CONTRIBUTING.md) —— 开发规范、提交约束、代码红线
- [更新日志](CHANGELOG.md) —— 每个版本做了什么、修了什么、升级要注意什么

---

## 设计红线

这几条不是建议，是硬约束，所有 PR 都必须遵守：

1. **库存只有一个写入口**：任何模块不得直接 `update inv_stock`，必须走 `InventoryService.changeStock()`。
2. **租户隔离在 SQL 层**：所有查询由 `TenantLineInnerInterceptor` 自动注入 `tenant_id`，业务代码不许手写租户条件，也不许绕过。
3. **单据过账不可逆改**：已确认单据不能直接改或删，只能作废/红冲，账要能复盘。
4. **金额与数量用 `BigDecimal`**：禁止 double/float，禁止在 Service 里做四舍五入之外的隐式精度丢失。
5. **审计优先于性能**：所有写操作落 `sys_audit_log`，宁可慢 1ms，不能说不清谁改的。

---

## 开源协议

[MIT](LICENSE)。商用、二次开发、闭源分发均允许，保留版权声明即可。