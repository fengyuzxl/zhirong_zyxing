# 智融财脑

## 1. 这套数据库解决什么问题

这是一套面向课程项目 MVP 的 MySQL 8.4 数据库，覆盖五位成员负责的五条主线：

1. 企业、用户、角色、权限、字典、文件和统一审计。
2. 科目、期间、凭证、收支、应收应付、报表、指标和财务异常。
3. 融资需求、产品库、匹配规则、成本方案、风险画像和申请进度。
4. 渠道、路由、支付订单、交易回调、自动对账和支付风险。
5. 知识库元数据、提示词、AI会话、模型调用日志和人工复核。

业务数据统一使用 `enterprise_id` 做企业隔离。金额统一使用 `DECIMAL`，状态统一使用英文代码，所有重要变化写入审计或进度表。

## 2. 项目目录

- `backend/` 包含 Spring Boot 后端。Flyway 执行 `backend/src/main/resources/db/migration/` 中的迁移。
- `frontend/` 包含 Vue 3 和 Vite 前端。
- `flyway/` 保留第一周数据库设计参考脚本。
- `docs/` 包含业务流程、示例数据及来源说明。

## 3. 准备 MySQL

需要 MySQL 8.4（本机也已验证 MySQL 9.6）、JDK 17 和 Node.js 20。用命令行运行后端时，需要 Maven 3.6.3 或更高版本。

复制仓库根目录的 `.env.example` 为 `.env`，填写 `MYSQL_PASSWORD`，并核对端口、库名及用户名。使用已安装的 MySQL 时，可在 MySQL 客户端以管理员账号执行下面的 SQL。把示例密码改成自己的本地密码，并在 `.env` 中填同一个值。

```sql
CREATE DATABASE zhirong_finance CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE USER 'zhirong'@'localhost' IDENTIFIED BY 'replace_with_your_local_password';
GRANT ALL PRIVILEGES ON zhirong_finance.* TO 'zhirong'@'localhost';
```

也可使用根目录的 `docker-compose.yml`。在 `.env` 中额外填写 `MYSQL_ROOT_PASSWORD`，然后运行 `docker compose up -d`。若本机 3306 已被占用，先在 `.env` 中选一个空闲端口，例如 3307。

首次运行请使用空数据库。公开版的 V6 使用角色名作为演示账号姓名，并更新了 AI 演示账号的初始密码。如果之前已运行过旧版 V6，保留旧库，创建空库并在 `.env` 中配置新的库名，避免 Flyway 校验冲突。

## 4. 用 IntelliJ IDEA 启动后端

1. 在 IDEA 中打开 `backend`，按 Maven 项目导入，并将项目 SDK 设为 JDK 17。
2. 选择「智融财脑后端」运行配置并点击运行。也可直接运行 `ZhirongBackendApplication`，工作目录设为 `backend`。
3. 应用自动读取上一级目录的 `.env` 并执行 Flyway 迁移。访问 [数据库健康检查](http://localhost:8090/actuator/health) 验证连接。

## 5. 用 VS Code 启动前端

1. 在 VS Code 中打开 `frontend`，在集成终端运行 `npm ci`。
2. 在「运行和调试」中选择「智融财脑前端」并按 F5。也可在终端运行 `npm run dev`。
3. 访问 [智融财脑](http://localhost:5199)。Vite 会将 `/api` 请求代理到后端 8090 端口。

## 6. 演示账号

本地演示管理员使用 `admin / Admin@123`，其余演示账号拥有普通用户权限。演示密码和种子数据仅供本地课程联调使用。

后端首次启动或更新后，Flyway 会为「待跟进」的支付风险、对账差异和融资申请各加入 14 条演示记录。用演示管理员进入「工作台 → 待跟进」，可搜索 `DEMO`、翻页并打开单条详情。每页容量随窗口高度调整。

## 7. 后端编码时必须遵守的规则

1. 前端传来的 `enterprise_id` 不可信。后端必须从 JWT 当前用户中取得企业编号。
2. Repository 查询方法必须包含企业条件，例如 `findByIdAndEnterpriseId`。
3. 金额使用 Java `BigDecimal`，数据库使用 `DECIMAL(18,2)`；禁止使用 `double`。
4. 状态变化放在 Service 的事务中，先校验旧状态，再更新新状态并写审计。
5. 财务凭证提交前，在 Service 中重新汇总分录借贷金额；数据库 `CHECK` 只是最后一道保护。
6. 不物理删除凭证、支付交易、申请进度和审计日志，使用作废、关闭或禁用状态。
7. AI只读取授权数据。模型输出不能直接更新凭证、融资评分、支付结果或审批状态。

## 8. 现在先实现哪些表

第一周开发优先级：

1. 必须首先实现：`enterprise`、`sys_user`、`sys_role`、`sys_permission`、`audit_log`。
2. 各成员主表：`voucher`、`financing_need`、`payment_order`、`knowledge_document`。
3. 第二批实现：凭证分录、融资产品和匹配、支付交易与对账、知识片段和AI调用日志。
4. 报表快照、指标、风险画像和人工复核可先建表，第二周再完成完整业务逻辑。

## 9. 常见错误

- `Access denied`：核对 `.env` 与 `application.yml` 使用的用户名和密码。
- `Connection refused`：确认 Docker 容器已启动且 3306 没被其他 MySQL 占用。
- Flyway 校验失败：已经执行过的 V 文件不能修改；新增 V7、V8 做变更。
- 中文乱码：数据库、表和 JDBC 连接必须使用 utf8mb4。
- 外键失败：先插入企业、用户或主单，再插入依赖它的明细记录。
- 跨企业数据：检查所有列表、详情、导出和 AI 工具查询是否包含 `enterprise_id`。
