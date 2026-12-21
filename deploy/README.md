# 云端演示版

本地开发按根目录 README 运行，默认不启用云端登录过滤器。云端前端使用 VITE_CLOUD=true 构建，关闭账号预填及演示注册入口。后端通过 APP_CLOUD_ENABLED=true 启用单站路由、会话校验和访问限制。

## 复现现有演示部署

1. 在独立的临时工作副本中构建。进入 frontend，设置环境变量 VITE_CLOUD=true，执行 npm ci 和 npm run build。
2. 将 frontend/dist 中的内容复制到 backend/src/main/resources/static/。从部署方的私有备份恢复当前环境的 V30 和 V31 两个 Flyway 脚本到 backend/src/main/resources/db/migration/。这两个文件包含演示账号的密码摘要，未纳入版本控制。对现有数据库应使用对应的原始文件以保持校验值一致。
3. 在 backend 中使用 JDK 17 和 Maven 执行 mvn -DskipTests package。将生成的 Spring Boot 可执行 JAR 复制为 deploy/app.jar。
4. 在 deploy 目录构建镜像。运行时传入 PORT、DB_URL、DB_USERNAME、MYSQL_PASSWORD 和 CORS_ALLOWED_ORIGINS。数据库使用独立的 MySQL 服务，允许来源填本站的完整 HTTPS 源地址。

新建环境需自行设置演示账号凭据并替换种子密码后再开放公网。不要将本地 .env、账号清单、数据库导出或带有环境凭据的构建包提交到仓库。推送 GitHub 不会自动更新现有 Railway 服务。
