## 这个 PR 做了什么

<!-- 一句话说明。关联 Issue 请写 Closes #12 -->

## 类型

- [ ] 新功能
- [ ] Bug 修复
- [ ] 文档
- [ ] 重构（不改变行为）

## 设计红线自查

这五条是硬约束，违反任一条都会被要求返工：

- [ ] **库存只有一个写入口**：没有直接 `update inv_stock`，都走了 `InventoryService.changeStock()`
- [ ] **租户隔离在 SQL 层**：没有手写 `tenant_id` 条件，也没有绕过拦截器
- [ ] **单据过账不可逆改**：已确认单据只走作废/红冲，没有新增"直接改已确认单"的路径
- [ ] **金额数量用 BigDecimal**：没有 double/float，精度（金额 2 位、成本 4 位）显式声明
- [ ] **审计优先于性能**：新增写操作都标了 `@AuditLog`

## 验证

- [ ] `mvn clean install -DskipTests` 通过
- [ ] `pwsh ./scripts/smoke-test.ps1` 34 项全 PASS（改了业务逻辑必须跑）
- [ ] 改了前端：`npm run build` 通过
- [ ] 改了表结构：走 Flyway `V{n}__xxx.sql`，且是只增不改
- [ ] 有使用者可感知的变化：已登记到 `CHANGELOG.md` 的 `Unreleased` 段落

## 数据库/接口变更

<!-- 有 DDL 或接口签名变更请写清楚，涉及升级的务必说明兼容性 -->