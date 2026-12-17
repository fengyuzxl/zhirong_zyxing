# 智融财脑后端

使用 JDK 17、Spring Boot、MySQL 和 Flyway。数据库及 IDEA 配置见[项目启动指南](../README.md#4-用-intellij-idea-启动后端)。

在 `backend` 目录中，也可以用 Maven 3.6.3 或更高版本运行：

```powershell
mvn spring-boot:run
mvn test
```

测试需连接本地演示数据库。后端默认端口为 8090，健康检查为 `/actuator/health`。
