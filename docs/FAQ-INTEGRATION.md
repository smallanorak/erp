# LiteERP 接入 FAQ Platform

LiteERP 通过 FAQ Platform 的 OpenAPI 接入智能问答，为系统使用者提供「悬浮栏 + 流式问答 + 使用手册」帮助能力。本文件说明接入方式与知识库运营方法。

## 1. 接入架构

```
LiteERP 前端（悬浮栏 / 使用手册）
        │  同源 /api/faq/**
        ▼
LiteERP 后端（FaqClient：HMAC-SHA256 签名 + 转发）
        │  /openapi/v1/qa/*
        ▼
FAQ Platform（检索 + 兜底 + 反馈）
```

- AppSecret 只放在 LiteERP 后端，前端不接触密钥。
- LiteERP 的 FAQ 接口挂在登录态下（需 Bearer Token），且不写审计日志。
- FAQ Platform 侧通过 appId 绑定租户，签名头见下文。

## 2. 后端配置

配置分两层，**运行时以数据库为准**：

1. **数据库（首选，热生效）**：`sys_faq_config` 表，按租户一行。管理员在「系统设置 → 智能助手」填写并保存，下一个请求即用新配置，**不需要重启**。AppSecret 落库前由 `FaqSecretCipher` 加密，接口只回掩码。
2. **yml / 环境变量（兜底）**：仅当库里没有该租户的配置行时生效（全新部署、老环境升级）。

| 配置 | 环境变量 | 默认值 | 说明 |
| --- | --- | --- | --- |
| `enabled` | `LITEERP_FAQ_ENABLED` | `true` | 兜底开关，仅在库中无配置行时生效 |
| `base-url` | `LITEERP_FAQ_BASE_URL` | `http://localhost:8080` | FAQ Platform 地址 |
| `app-id` | `LITEERP_FAQ_APP_ID` | `demo-app` | 接入应用标识 |
| `app-secret` | `LITEERP_FAQ_APP_SECRET` | `demo-secret-please-change` | 签名密钥（生产必须覆盖） |
| `secret-key` | `LITEERP_FAQ_SECRET_KEY` | 由 JWT secret 派生 | AppSecret 落库加密的根密钥，开始写密文后必须固定 |
| `title` | `LITEERP_FAQ_TITLE` | `智能助手` | 悬浮栏标题 |
| `greeting` | `LITEERP_FAQ_GREETING` | — | 欢迎语 |
| `timeout-ms` | `LITEERP_FAQ_TIMEOUT_MS` | `8000` | 单次请求超时 |
| `max-attempts` | `LITEERP_FAQ_MAX_ATTEMPTS` | `2` | 普通问答重试次数 |

### 2.1 线上接通四步（推荐）

1. 用管理员登录 LiteERP → **系统设置 → 智能助手**。
2. 服务地址填 FAQ Platform 的服务根：`http://www.nohub.site/faq`
   （**不带尾部斜杠，不要写到 `admin.html`**——那是管理端页面，不是 API 根）。
3. appId / appSecret 填 FAQ Platform 管理端（`http://www.nohub.site/faq/admin.html`）签发的值。
4. 点**测试连接**：返回「连接正常，耗时 x ms」即通；401 说明凭据对不上；`ConnectException` 说明地址填错或不可达。

保存后立即生效，无需重启。`GET /api/faq/status` 里 `source=DB`、`remoteReady=true` 表示走的是库里这套配置。

### 2.2 排障：问答不通时看什么

| 现象 | 首先查 |
| --- | --- |
| 点开只有本地话术，没有流式回答 | `source` 是否为 `NONE`（库中无配置且 yml 缺凭据） |
| 提示「智能助手服务暂时不可用」 | 启动日志里是否出现「兜底地址仍指向本机」的 WARN |
| 「测试连接」返回 401 | appId / appSecret 与 FAQ Platform 管理端不一致 |
| 请求超时 | `base-url` 是否可达（`curl <base-url>/actuator/health`） |

### 2.3 环境变量兜底示例

FAQ Platform 通常与 LiteERP 部署在同一域名下的子路径（例如 `http://www.nohub.site/faq/`），此时 `base-url` 写 FAQ Platform 的服务根（**不含尾部斜杠**，也不要写到 `admin.html`）：

```bash
LITEERP_FAQ_ENABLED=true
LITEERP_FAQ_BASE_URL=http://www.nohub.site/faq
LITEERP_FAQ_APP_ID=<FAQ Platform 管理端签发的 appId>
LITEERP_FAQ_APP_SECRET=<对应的 appSecret>
```

`app-id` / `app-secret` 必须在 FAQ Platform 管理端（`/faq/admin.html`）签发并保持一致。仓库里的默认值 `demo-app / demo-secret-please-change` 仅用于本地联调，线上不生效。

代理接口：

- `POST /api/faq/ask` 普通问答，返回 `Result<FaqAskResult>`
- `POST /api/faq/ask/stream` SSE 流式问答，透传 `start / delta / done / error`
- `POST /api/faq/feedback` 有用 / 无用反馈
- `GET /api/faq/status` 助手状态（前端据此决定是否展示入口、用哪套欢迎语）

## 3. 前端

- 右侧竖向悬浮栏（`FaqWidget.vue`）：耳机=智能问答、书本=帮助文档、云朵=下载手册、对话框=意见反馈。
- 右上角 header「使用手册」按钮，打开 `manual.html`。
- 使用手册为自包含 HTML，位于 `lite-erp-web/public/manual.html`，构建后随前端静态资源发布。

## 4. 知识库运营

FAQ Platform 的知识模型为「分类 → 标准问题 → 答案 → 同义问法」，通过租户管理端维护（`X-Admin-Token`，默认 `local-admin-token`）。

### 4.1 知识来源映射

| ERP 知识类型 | 录入方式 |
| --- | --- |
| 系统操作（如何创建采购订单等） | 从使用手册提炼为一条 FAQ，标题即「如何…」 |
| 业务规则（信用额度校验、最低售价等） | 写成概念类 FAQ，讲清规则与触发条件 |
| 字段含义 / 口径 | 写成概念类 FAQ |
| 用户常问的变体问法 | 填进同义词，提升召回命中 |

### 4.2 批量导入（推荐）

CSV 格式首行固定为：

```csv
question,answer,answerType,tags,synonyms,weight,status
```

- `tags`、`synonyms` 内部用竖线 `|` 分隔。
- `status` 写 `PUBLISHED` 直接发布，留空则落为草稿。
- 仓库内已提供样例 `docs/faq-knowledge-sample.csv`，可直接编辑。

先校验后导入：

```bash
# 校验（不写库）
curl -X POST "http://localhost:8080/api/v1/tenant/faq/import?dryRun=true" \
  -H "X-Admin-Token: local-admin-token" \
  -H "Content-Type: text/plain" \
  --data-binary @docs/faq-knowledge-sample.csv

# 正式导入
curl -X POST "http://localhost:8080/api/v1/tenant/faq/import?dryRun=false" \
  -H "X-Admin-Token: local-admin-token" \
  -H "Content-Type: text/plain" \
  --data-binary @docs/faq-knowledge-sample.csv
```

### 4.3 单条录入（带分类）

```bash
curl -X POST "http://localhost:8080/api/v1/tenant/faq" \
  -H "X-Admin-Token: local-admin-token" \
  -H "Content-Type: application/json" \
  -d '{
    "question": "如何创建采购订单",
    "answer": "进入「采购管理 → 采购订单」，点击新增……",
    "categoryId": 1,
    "tags": ["采购", "操作"],
    "synonyms": ["怎么下采购单"],
    "publish": true
  }'
```

### 4.4 分类维护

```bash
# 创建分类
curl -X POST "http://localhost:8080/api/v1/tenant/category" \
  -H "X-Admin-Token: local-admin-token" \
  -H "Content-Type: application/json" \
  -d '{"name": "采购管理", "sortNo": 10}'
```

> 注意：批量 CSV 导入不带分类，如需分类可在导入后逐条编辑，或用单条录入接口指定 `categoryId`。

## 5. 负反馈闭环

用户在悬浮栏点「无用」后，反馈进入 FAQ Platform 的待优化列表，运营可在管理端 `FeedbackController` 查看并补齐 FAQ 或同义词，形成「答不上 → 反馈 → 补知识 → 下次命中」的闭环。
