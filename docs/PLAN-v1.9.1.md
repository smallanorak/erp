# v1.9.1 处理方案与代码调整清单

对应审查：`docs/REVIEW-v1.9.0.md`（`main @ 839d449`）
原则：**能一处兜底的不改十二处调用点；能配置解决的不改代码；能向后兼容的不改契约。**

分三批：

| 批次 | 目标 | 内容 | 预估 |
| --- | --- | --- | --- |
| A（v1.9.1） | 止血：页面能打开、问答能连通、错误不再装成系统故障 | A1–A6 | 1.5 天 |
| B（v1.10） | 结构收敛：模块边界、并发资源、数据量、发布一致性 | B1–B6 | 5 天 |
| C（v1.11） | 体验与运营：列表能力、时间格式、错误呈现、演示站 | C1–C5 | 4 天 |

---

## 批次 A：v1.9.1 止血

### A1 审计日志页 500（P0）

**根因**：`AuditController` L83 对可空列 `created_at` 直接 `rs.getTimestamp(...).toLocalDateTime()`，任一行 NULL 即 NPE，被全局处理器兜成「系统繁忙」。

**改动**：`lite-erp-system/.../controller/AuditController.java` L70-84

```java
List<AuditLogVO> records = jdbcTemplate.query(
        sql,
        (rs, i) -> {
            java.sql.Timestamp createdAt = rs.getTimestamp("created_at");
            return new AuditLogVO(
                    rs.getLong("id"),
                    rs.getString("username"),
                    rs.getString("module"),
                    rs.getString("action"),
                    rs.getString("target"),
                    rs.getString("request_uri"),
                    rs.getString("request_ip"),
                    rs.getInt("success"),
                    rs.getString("error_msg"),
                    rs.getLong("cost_ms"),
                    createdAt == null ? null : createdAt.toLocalDateTime());
        },
        appendLimitArgs(args, offset, query.getSize()));
```

**同时**（防止空时间排在首页造成困惑）：`order by created_at desc` → `order by created_at desc, id desc`，L69。

**验收**
- `insert into sys_audit_log(id, tenant_id, created_at) values(1, 1, null);` 后打开审计页，表格正常渲染、时间为空。
- `scripts/smoke_test.py` 增加一步：`GET /api/system/audit?page=1&size=5` 断言 `code == 0`。

**风险**：无。只影响读路径。

---

### A2 智能问答接通（P0，配置为主）

**先纠正一个认知**：配置是 **数据库优先、yml 兜底**（`FaqConfigService.load()` L164-185，`source` 字段会返回 `DB`/`ENV`）。所以线上正确做法是**在页面里配，热生效、不重启**，不是改环境变量再重启：

1. 用管理员登录 → 系统设置 → 智能助手
2. 服务地址填 `http://www.nohub.site/faq`（不带尾部斜杠、不带 `admin.html`）
3. appId / appSecret 从 `http://www.nohub.site/faq/admin.html` 签发后填入
4. 点「测试连接」，返回「连接正常，耗时 x ms」即通

**代码侧只补两件事**（避免下次再"静默不通"）：

1. 启动自检日志 —— `lite-erp-server/.../faq/FaqAutoConfiguration.java` 新增：

```java
private static final Logger log = LoggerFactory.getLogger(FaqAutoConfiguration.class);

@Bean
public ApplicationRunner faqStartupCheck(FaqProperties properties) {
    return args -> {
        if (!properties.isEnabled()) {
            return;
        }
        String baseUrl = properties.getBaseUrl();
        if (baseUrl == null || baseUrl.isBlank() || baseUrl.contains("localhost")) {
            log.warn("智能助手未指向 FAQ Platform（liteerp.faq.base-url={}）：未在系统设置页保存过配置时，"
                    + "问答会走本地话术或降级回复", baseUrl);
        }
    };
}
```

2. 部署示例补全 —— `deploy/.env.example`（新建）：

```
LITEERP_FAQ_ENABLED=true
LITEERP_FAQ_BASE_URL=http://www.nohub.site/faq
LITEERP_FAQ_APP_ID=
LITEERP_FAQ_APP_SECRET=
LITEERP_FAQ_SECRET_KEY=
```

`docs/FAQ-INTEGRATION.md` 增一节「线上接通四步（推荐走页面配置）」，并把「必须改环境变量重启」的旧表述删掉。

**验收**：系统设置页「测试连接」返回 ok；右侧悬浮栏提问返回流式答案；`GET /api/faq/status` 的 `remoteReady` 为 `true`、`source` 为 `DB`。

---

### A3 日期格式错误返回 400（P1）

**根因**：`LocalDate.parse` 在 12 处直接吃用户输入（`ReportService` L48/49/169/170/222/223/262/264、`StatementService` L38/39、`OpeningArApService` L210、`SalesOrderService` L156），抛 `DateTimeParseException` 后落到 `Exception` 分支。

**改动**：只改一个文件 —— `lite-erp-framework/.../exception/GlobalExceptionHandler.java`，在 `handleUnreadable` 之后插入：

```java
@ExceptionHandler({DateTimeParseException.class, MethodArgumentTypeMismatchException.class})
public Result<Void> handleBadParam(Exception e) {
    return Result.fail(ErrorCode.PARAM_ERROR.getCode(), "参数格式不正确，日期请用 yyyy-MM-dd");
}
```

import：`java.time.format.DateTimeParseException`、`org.springframework.web.method.annotation.MethodArgumentTypeMismatchException`。

**为什么这么改**：一处覆盖 12 个调用点，且 `MethodArgumentTypeMismatchException` 同时把 `?warehouseId=abc` 这类参数错误从 500 拉回 400。

**验收**：`GET /api/report/overview?startDate=2026-13-01` → `code=400`、`msg=参数格式不正确，日期请用 yyyy-MM-dd`。

---

### A4 删除手写 JSON 解析（P1）

**改动**：`lite-erp-server/.../faq/FaqClient.java` L267-302，删除 `readStringField`，`readCode`/`readMessage` 改为实例方法：

```java
private String readCode(String json) {
    return readField(json, "code");
}

private String readMessage(String json) {
    return readField(json, "message");
}

private String readField(String json, String field) {
    if (json == null || json.isBlank()) {
        return null;
    }
    try {
        JsonNode node = objectMapper.readTree(json).get(field);
        return node == null || node.isNull() ? null : node.asText();
    } catch (JsonProcessingException ex) {
        return null;
    }
}
```

调用点（L139、L143、L197、L201）都在实例方法内，把 `static` 去掉即可编译。

**验收**：`FaqClient` 已有测试补一例——响应体 `{"code":"RATE429","message":"限流 \"稍后\" 重试"}` 能取出带转义引号的 message。

---

### A5 `FaqWidget` 走统一请求层（P1）

**改动 1**：`lite-erp-web/src/api/request.js`

```js
export const apiBase = import.meta.env.VITE_API_BASE || '/api'

const request = axios.create({ baseURL: apiBase, timeout: 20000 })

export function authHeaders(extra = {}) {
  const token = localStorage.getItem('liteerp_token')
  return token ? { ...extra, Authorization: `Bearer ${token}` } : extra
}

export function onUnauthorized() {
  localStorage.removeItem('liteerp_token')
  if (!location.hash.includes('/login')) {
    location.hash = '#/login'
  }
  ElMessage.error('登录已过期，请重新登录')
}
```

并把两个拦截器里的 `localStorage.removeItem` + 跳转逻辑替换为 `onUnauthorized()`。

**改动 2**：`lite-erp-web/src/components/FaqWidget.vue` 四处 fetch

| 行 | 现在 | 改成 |
| --- | --- | --- |
| L171 | `fetch('/api/faq/status', {headers:{Authorization}})` | `fetch(`${apiBase}/faq/status`, { headers: authHeaders() })` |
| L279 | `fetch('/api/system/feedback', ...)` | `fetch(`${apiBase}/system/feedback`, { headers: authHeaders({'Content-Type':'application/json'}) })` |
| L320 | `fetch('/api/faq/ask/stream', ...)` | `fetch(`${apiBase}/faq/ask/stream`, { headers: authHeaders({'Content-Type':'application/json'}) })` |
| L366 | `fetch('/api/faq/feedback', ...)` | `fetch(`${apiBase}/faq/feedback`, { headers: authHeaders({'Content-Type':'application/json'}) })` |

每处 `resp.status === 401` 分支改为 `onUnauthorized()`。

**验收**：手动把 `localStorage.liteerp_token` 改成过期值 → 点击提问，应跳登录页并提示「登录已过期」，而不是弹「FAQ 流式连接失败」。

---

### A6 前端时间格式（P1，提前做，因为只影响展示）

**新增**：`lite-erp-web/src/utils/format.js`

```js
export function formatTime(v) {
  if (!v) return '—'
  const d = new Date(String(v).replace(' ', 'T'))
  if (Number.isNaN(d.getTime())) return String(v)
  const p = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}`
}

export function formatDate(v) {
  return formatTime(v).slice(0, 10)
}
```

**替换点**（首轮只改表格显示，不动表单）：`Audit.vue` L16 `prop="createdAt"` 改 `<template #default="{row}">{{ formatTime(row.createdAt) }}</template>`；`warehouse/Stocks.vue`、`finance/Invoices.vue`、`workflow/Approvals.vue` 里的时间列同法处理。

**验收**：审计页时间列显示 `2026-12-06 10:00`，不再出现 `T`。

---

## 批次 B：v1.10 结构收敛

### B1 主数据下拉从「全量」改「按需检索」

**问题**：`AbstractMasterDataController.list()` L46-50 返回全部启用记录，前端每进一个单据页就全量拉物料/客户/仓库。

**后端改动**：`lite-erp-masterdata/.../support/AbstractMasterDataController.java` L46-50

```java
@Operation(summary = "启用列表，供单据下拉选择；不传参数返回前 200 条，兼容旧调用")
@GetMapping("/list")
public Result<List<T>> list(@RequestParam(required = false) String keyword,
                            @RequestParam(defaultValue = "200") int limit) {
    QueryWrapper<T> wrapper = new QueryWrapper<T>().eq("status", 1).orderByAsc("code");
    if (StringUtils.hasText(keyword)) {
        String kw = "%" + keyword.trim() + "%";
        wrapper.and(w -> w.like("code", kw).or().like("name", kw));
    }
    wrapper.last("limit " + Math.min(Math.max(limit, 1), 500));
    return Result.ok(service().list(wrapper));
}
```

> `limit` 用白名单钳位到 1–500 后拼进 `last()`，不接收用户原串，避免注入。

**前端改动**：`lite-erp-web/src/api/index.js` 的 `masterData()` 增加 `search: (kw, limit = 50) => request.get(`/${path}/list`, { params: { keyword: kw, limit } })`；单据页的 `el-select` 改 `filterable remote :remote-method="searchMaterials"`，进页面只预载 50 条。

**验收**：物料 1 万条时，销售订单页首屏请求由「全量 10 000 条」降为 50 条；输入编码能远程命中。

---

### B2 明细行 N+1

**改动 1**：`lite-erp-sales/.../service/SalesOrderService.java` L234-241

```java
// 循环前一次性取回，避免 N 行 N 次查库
Map<Long, MdMaterial> materialMap = materialMapper.selectBatchIds(
        request.getItems().stream().map(SalesOrderRequest.Item::getMaterialId).distinct().toList())
        .stream().collect(Collectors.toMap(MdMaterial::getId, Function.identity()));
...
MdMaterial material = materialMap.get(row.getMaterialId());
```

**改动 2**：`lite-erp-purchase/.../service/PurchaseOrderService.java` L112 同法处理，方法名与变量保持一致。

**验收**：一张 20 行订单的 SQL 数从 21 次降到 2 次（可在 dev profile 开 `logging.level.com.liteerp=debug` 数）；`smoke_test.py` 全绿。

---

### B3 智能客服独立模块

**改动**

1. 新建 `lite-erp-assistant/pom.xml`（依赖 `lite-erp-common`、`lite-erp-framework`、`spring-boot-starter-web`、`spring-boot-starter-jdbc`、`spring-boot-starter-validation`、`jackson-databind`），父 pom `<modules>` 增加一项。
2. `git mv lite-erp-server/src/main/java/com/liteerp/faq lite-erp-assistant/src/main/java/com/liteerp/faq`
3. `git mv lite-erp-server/src/test/java/.../Faq*Test.java` → `lite-erp-assistant/src/test/java/...`（5 个类：AnswerCache / Guard / LocalPhrase / Resilience / SecretCipher）
4. `lite-erp-server/pom.xml` 增加 `<dependency>lite-erp-assistant</dependency>`
5. 启动类不用改：`@SpringBootApplication(scanBasePackages = "com.liteerp")` 已覆盖。
6. Flyway 迁移（`V*__faq*.sql`）**留在 server**——迁移属于装配层，不随业务模块搬。

**验收**：`mvn -o install` 87 个用例仍全过；`FaqSettingsController` 路径 `/api/system/faq/**` 不变。

**风险**：`FaqAutoConfiguration` 依赖 `@Value("${liteerp.jwt.secret}")`，新模块需能读到同一份配置——配置文件在 server 的 `application.yml`，运行时无影响。

---

### B4 发布一致性

**改动 1**：`deploy/docker-compose.yml`

```yaml
image: liteerp/server:${LITEERP_VERSION:-latest}
image: liteerp/web:${LITEERP_VERSION:-latest}
```

**改动 2**：`deploy/.env.example` 增加 `LITEERP_VERSION=1.9.1`。

**改动 3**：`README.md` 快速开始补一条最快的路（GHCR 镜像已由 CI 推送）：

```bash
docker pull ghcr.io/smallanorak/liteerp-server:latest
docker pull ghcr.io/smallanorak/liteerp-web:latest
```

**改动 4**：`docs/RELEASE.md`（或发版清单）增加一条勾选：「compose 镜像 tag 与 `pom.xml` 版本一致」。

---

### B5 看板加环比

**后端**：`lite-erp-inventory/.../service/InventoryService.summary()` 增加两个字段 `purchasePrevMonth`、`salesPrevMonth`（口径与当月完全一致，只改时间区间，写在 `METRICS.md` 同一节）。

**前端**：`Dashboard.vue` L10-46 四张核心卡加角标：

```vue
<div class="delta" :class="deltaClass(summary.salesPrevMonth, summary.salesMonth)">
  {{ deltaText(summary.salesPrevMonth, summary.salesMonth) }}
</div>
```

`deltaText` 返回「较上月 +12.3%」/「较上月 -4.1%」/「上月无数据」，`deltaClass` 只给变化着色，不给正负赋"好/坏"含义（采购额涨不一定是好事）。

**同时修文档**：`README.md` L143 的「毛利 / 逾期应收」改成实际卡片名称；若要保留这两个卖点，就在看板真加两张卡（`ReportService` 已有毛利率与逾期应收 SQL，取数不新增逻辑）。

**验收**：`GET /api/inv/summary` 返回新增字段；页面四张卡有「较上月」角标；`METRICS.md` 有对应口径。

---

### B6 演示站自动重置

**新增** `scripts/demo_reset.py`：

```
1. python scripts/restore.py --backup backups/demo-golden --yes   # 回到干净快照
2. python scripts/seed_demo_business.py                            # 重建演示业务数据
3. UPDATE sys_user SET password=<Demo@2026 的 bcrypt>, login_fail_count=0, locked_until=NULL
4. 打印各账号登录验证结果
```

`--dry-run` 只打印将执行的步骤。

**部署**：服务器 crontab `0 4 * * * cd /opt/liteerp && python3 scripts/demo_reset.py >> /var/log/liteerp-reset.log 2>&1`；`docs/DEMO-ACCOUNTS.md` 增「每日 04:00 自动重置」说明，并把手工 SQL 保留为应急手段。

**验收**：手动改一个演示账号密码 → 跑一次脚本 → 原密码可登录，且业务数据回到基准。

---

## 批次 C：v1.11 体验与运营

| 编号 | 文件 | 改动 | 验收 |
| --- | --- | --- | --- |
| C1 | 各 `views/**/*.vue` 列表页 | 表格加 `sortable`（默认按单据日期倒序）；分页加 `page-sizes="[20,50,100]"`；工具栏加「批量确认/批量导出」 | 50 条/页可切换；按金额排序生效 |
| C2 | `api/request.js` | 业务错误 toast 改为可关闭且 5 秒；新增 `silent: true` 选项供表单自行内联报错 | 限价拦截文案能读完再关 |
| C3 | 单据表单 | 金额/数量错误内联到字段下方（`el-form-item` 的 `error` 属性），不再只依赖 toast | 填错数量时字段下红字提示 |
| C4 | 单据明细表 | 支持 Tab/回车换行、`Ctrl+D` 复制上一行、常用物料置顶 | 连续录入 5 行不离开键盘 |
| C5 | `README.md` L128/L143/L275、`ARCHITECTURE.md` 十二节 | 数字与实现对齐：权限码 39、用例 87、删掉「无审批流引擎」、前端包体积按当前构建更新 | 文档里每个数字都能在仓库里复核 |

---

## 总清单（按文件）

| # | 文件 | 变更 | 批次 |
| --- | --- | --- | --- |
| 1 | `lite-erp-system/.../controller/AuditController.java` | created_at 空值兜底；排序补 id | A1 |
| 2 | `lite-erp-server/.../faq/FaqAutoConfiguration.java` | 启动自检 WARN 日志 | A2 |
| 3 | `deploy/.env.example`（新建） | FAQ 四项 + 版本号 | A2/B4 |
| 4 | `docs/FAQ-INTEGRATION.md` | 改为「页面配置优先」四步 | A2 |
| 5 | `lite-erp-framework/.../exception/GlobalExceptionHandler.java` | 新增日期/参数类型处理器 | A3 |
| 6 | `lite-erp-server/.../faq/FaqClient.java` | 删手写 JSON 解析 | A4 |
| 7 | `lite-erp-web/src/api/request.js` | 导出 apiBase / authHeaders / onUnauthorized | A5 |
| 8 | `lite-erp-web/src/components/FaqWidget.vue` | 4 处 fetch 走统一基址与鉴权 | A5 |
| 9 | `lite-erp-web/src/utils/format.js`（新建） | formatTime / formatDate | A6 |
| 10 | `lite-erp-web/src/views/system/Audit.vue` 等 | 时间列用 formatTime | A6 |
| 11 | `lite-erp-masterdata/.../support/AbstractMasterDataController.java` | /list 支持 keyword + limit | B1 |
| 12 | `lite-erp-web/src/api/index.js` + 单据页 | 远程检索下拉 | B1 |
| 13 | `lite-erp-sales/.../service/SalesOrderService.java` | 批量取物料 | B2 |
| 14 | `lite-erp-purchase/.../service/PurchaseOrderService.java` | 批量取物料 | B2 |
| 15 | `lite-erp-assistant/`（新模块）+ 根 `pom.xml` | FAQ 整包迁出 | B3 |
| 16 | `deploy/docker-compose.yml` / `README.md` | 镜像 tag 变量化 + pull 说明 | B4 |
| 17 | `lite-erp-inventory/.../InventoryService.java` + `Dashboard.vue` + `METRICS.md` | 环比字段与卡片 | B5 |
| 18 | `scripts/demo_reset.py`（新建）+ `DEMO-ACCOUNTS.md` | 每日重置 | B6 |
| 19 | 列表页 / request.js / 表单 / 明细表 | 排序页大小、错误呈现、键盘流 | C1–C4 |
| 20 | `README.md` / `ARCHITECTURE.md` | 数字对齐 | C5 |

---

## 统一验收（每批结束都要跑）

```bash
# 后端
export MAVEN_OPTS=-Dfile.encoding=UTF-8
mvn -o install                      # 期望 87 个用例全过

# 前端
cd lite-erp-web && npm run build    # 期望无警告

# 端到端
python scripts/smoke_test.py --base-url http://localhost:8080

# 页面
pwsh scripts/verify-ui.ps1
```

线上发布顺序：**备份 → 换 jar（Flyway 自动迁移）→ 换前端 → 系统设置页配 FAQ 并测试连接 → 冒烟脚本跑一遍**。回滚=恢复备份，不做反向迁移。

---

## 明确不做（本轮）

- 不加总账/凭证模块（边界不变，只补「导出给会计」的接口预留）。
- 不做审批条件 DSL（金额分级够用，先在文档写清限制）。
- 不做前端 TS 全量迁移（先补 ESLint + 关键组件 JSDoc，避免一次性返工）。
- 不引入 Redis（JWT 黑名单、限流仍走进程内，单实例部署前提下够用）。