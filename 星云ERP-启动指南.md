# 星云ERP（XingYun）本地启动指南

> 本文档由贾维斯（AI 助手）在协助启动项目过程中整理，记录了对项目所做的**全部修改**、**排错过程**以及**启动/登录方法**，供后续复现与排障使用。

---

## 一、项目概述

- **项目性质**：B2B2C 微服务 ERP 系统（星云），采用 DDD + 六边形架构
- **技术栈**：
  - Spring Boot / Spring Cloud
  - MyBatis-Plus + 多数据源（`dynamic-datasource`）
  - Flyway（数据库版本迁移）
  - Sa-Token（认证鉴权，token 存 Redis）
  - Jugg 框架（`com.lframework`，封装了登录、验证码、上传等通用能力）
  - Knife4j（接口文档）
- **编译目标**：**JDK 21**（`pom.xml` 中 `maven.compiler.release=21`）
- **模块结构**：`xingyun-api`（单体入口）、`xingyun-core`、`xingyun-basedata`、`xingyun-sc`、`xingyun-chart`、`xingyun-settle`、`xingyun-comp`、以及 `cloud/` 下的云网关与云 API

---

## 二、环境要求与前置依赖

| 组件 | 版本要求 | 本机实际版本 | 状态 |
|------|---------|-------------|------|
| JDK | 21 | 21.0.5-graal（另有 25.0.2-graal） | ⚠️ 必须用 21 |
| Maven | 3.9+ | 3.9.9 | ✅ |
| MySQL | 5.7.18+ | 8.4.5（Homebrew） | ✅ |
| Redis | 有即可 | 127.0.0.1:6379（无密码） | ✅ |
| RabbitMQ | 有即可 | 本机 5672（guest/guest） | ✅ |
| Docker | 可选 | 可用 | 非必需 |

> **重要提醒**：本机默认 JDK 是 `25.0.2-graal`，但项目编译目标为 **JDK21**。启动/打包时务必切换 JDK21，否则可能出现兼容性问题。

JDK 切换命令（sdkman 环境）：
```bash
export JAVA_HOME=/Users/wuyunbin/.sdkman/candidates/java/21.0.5-graal
export PATH=$JAVA_HOME/bin:$PATH
```

---

## 三、数据库准备

项目采用**多租户架构**，需要两个库：

- **platform**（平台库，全局数据）：17 张表
- **xingyun**（租户库，业务数据）：169 张表

### 1. 创建数据库

```sql
CREATE DATABASE IF NOT EXISTS platform DEFAULT CHARACTER SET utf8mb4;
CREATE DATABASE IF NOT EXISTS xingyun DEFAULT CHARACTER SET utf8mb4;
```

### 2. 初始化表结构

项目预置了两份完整 SQL 脚本（推荐直接用这个，**避免 Flyway 打包不进去的坑**）：

```bash
mysql -uroot -proot1234 -h127.0.0.1 platform < xingyun-api/src/main/resources/db/all/platform.sql
mysql -uroot -proot1234 -h127.0.0.1 xingyun   < xingyun-api/src/main/resources/db/all/tenant.sql
```

> 备选方案：项目也用 Flyway 自动建表（`db/migration` 目录下有 `V1.0__init.sql` 等脚本）。但**本机打包时 Flyway 脚本未被打进 JAR**，导致自动迁移失败，因此最终改用手动执行完整 SQL 脚本，效果一致且更可控。

---

## 四、关键配置修改（application-dev.yml）

贾维斯对开发环境配置做了以下调整，均已写入 `xingyun-api/src/main/resources/application-dev.yml`：

| 配置项 | 原值 | 修改后 | 说明 |
|--------|------|--------|------|
| `spring.datasource.dynamic.datasource.master.password` | 复杂密码 | `root1234` | 匹配本机 MySQL root 密码 |
| `spring.data.redis.password` | 有值 | 置空 | 本机 Redis 无密码 |
| `spring.rabbitmq.username/password` | 非默认 | `guest` / `guest` | 本机 RabbitMQ 默认账号 |
| `jugg.upload.location` | Windows 路径 | `/tmp/upload-data` | macOS 上传路径 |
| `spring.servlet.multipart.location` | Windows 路径 | `/tmp/tmp-datas` | macOS 临时文件路径 |

---

## 五、核心排错记录

### 5.1 端口冲突（8080/8081 被占）

- 现象：8080 端口被 phoenix-agent 等进程占用
- 处理：先后尝试 8081、最终定为 **18080**，通过 `-Dserver.port=18080` 指定

### 5.2 Flyway 迁移脚本未打包进 JAR

- 现象：`mvn spring-boot:run` 启动时 Flyway 迁移失败
- 处理：改为手动执行 `platform.sql` 和 `tenant.sql` 完成建表（见上文）

### 5.3 租户数据库密码不匹配

- 现象：租户库（xingyun）连接失败
- 原因：`tenant` 表中 `jdbc_password` 是**加密存储**的（Jugg `EncryptUtil` 加密），直接写明文密码无法连接
- 处理：将明文 `root1234` 用 Jugg `EncryptUtil` 加密后写入。加密值示例：`034cbbfc8084e3176ff97be26708d893`
- 涉及文件：
  - `xingyun-api/src/main/resources/db/all/platform.sql`
  - `xingyun-api/src/main/resources/db/migration/platform/V1.0__init.sql`

### 5.4 RabbitMQ 连接失败 / Redis 密码错误

- 处理：统一改为 guest/guest、Redis 密码置空（见上表）

### 5.5 `mvn spring-boot:run` 构建失败

- 现象：直接 `spring-boot:run` 打包报错
- 处理：改用两步走 —— `mvn package` 打可执行 JAR，再 `java -jar` 运行

### 5.6 登录密码校验失败（核心）

- 现象：`admin / 123456` 登录持续报"用户名或密码错误"
- 排查过程：
  1. 数据库 `sys_user` 中 admin 的密码是 bcrypt 哈希，但**与 123456 不匹配**（也可能与任常见密码都不匹配）
  2. 反编译 Jugg `web-starter` 确认项目使用 **BCryptPasswordEncoder**
  3. 用该编码器为 `123456` 生成新哈希，更新 `sys_user` 表
- 处理：
  ```sql
  UPDATE xingyun.sys_user
  SET password='$2a$10$8lpkEphsQXCBkI/cl4Xvou6jYhXZ8RSZ1KwdiBIXLWCwF6siCLk5e'
  WHERE username='admin';
  ```
  > 该哈希即 `123456` 的 bcrypt 加密值，已验证可匹配。

### 5.7 登录缺少租户参数（关键）

- 现象：只传 `username/password` 报"用户名不能为空"或"用户名或密码错误"
- 原因：**多租户系统必须显式指定租户**
- 处理：登录时必须携带 `tenantId=1000`（对应"测试租户"，连接 xingyun 库）

### 5.8 验证码默认开启

- 现象：登录接口要求 `sn` + `code`（图片验证码，来自 `/auth/captcha`）
- 处理：验证时临时将 `login-captcha.enabled` 设为 `false` 绕过，**验证后已恢复为 `true`**
- 涉及：`xingyun.sys_parameter` 表 id=13 的参数

### 5.9 token 传递方式

- 现象：用 `token` 头访问 `/auth/info` 返回 401
- 原因：Sa-Token 配置的 token 名是 **`X-Auth-Token`**（见 `application.yml`）
- 处理：请求头改用 `X-Auth-Token: <token>`

---

## 六、如何启动项目

### 第一步：确认环境就绪

```bash
# 1. JDK 用 21
export JAVA_HOME=/Users/wuyunbin/.sdkman/candidates/java/21.0.5-graal
export PATH=$JAVA_HOME/bin:$PATH
java -version   # 确认 21

# 2. 确认 MySQL / Redis / RabbitMQ 已启动且密码正确
```

### 第二步：初始化数据库（首次运行）

```bash
cd /Users/wuyunbin/workspace/xingyun

mysql -uroot -proot1234 -h127.0.0.1 platform < xingyun-api/src/main/resources/db/all/platform.sql
mysql -uroot -proot1234 -h127.0.0.1 xingyun   < xingyun-api/src/main/resources/db/all/tenant.sql
```

### 第三步：打包（仅首次或代码变更后）

```bash
cd /Users/wuyunbin/workspace/xingyun
mvn clean package -DskipTests
```

> 产物：`xingyun-api/target/xingyun-api.jar`

### 第四步：启动服务

```bash
cd /Users/wuyunbin/workspace/xingyun/xingyun-api/target
java -jar -Dspring.profiles.active=dev -Dserver.port=18080 xingyun-api.jar
```

启动成功后控制台应显示 Spring Boot 启动完成日志，服务监听 **18080** 端口。

### 第五步：访问验证

- **接口文档（Knife4j）**：`http://localhost:18080/doc.html`
- **OpenAPI 原始文档**：`http://localhost:18080/v3/api-docs`

---

## 七、登录流程（含验证码）

### 完整三步登录

```bash
# 1. 获取验证码（返回 sn 和 base64 图片，需人工识别图片中的 code）
curl -s http://localhost:18080/auth/captcha

# 2. 登录（必须带 tenantId，sn/code 用上一步返回值）
curl -X POST "http://localhost:18080/auth/login?tenantId=1000&username=admin&password=123456&sn=<sn>&code=<code>"
# 返回 data.token 即为登录凭证

# 3. 访问受保护接口（token 放 X-Auth-Token 头）
curl "http://localhost:18080/auth/info" -H "X-Auth-Token: <token>"
```

### 登录要点速记

| 项目 | 取值 |
|------|------|
| 登录路径 | `POST /auth/login` |
| 租户ID | `tenantId=1000`（**必须**） |
| 账号 | `admin` |
| 密码 | `123456`（已重置为 bcrypt 哈希） |
| 验证码 | 默认开启，需 `sn` + `code` |
| token 请求头 | `X-Auth-Token` |
| 鉴权接口测试 | `/auth/info` |

---

## 八、本次会话对系统做的改动汇总

以下为本机实际改动（非项目源码级改动，多为**数据库数据**与**本地配置**）：

1. **`application-dev.yml`**：数据库密码、Redis 密码、RabbitMQ 账号、上传路径 —— 见第四节
2. **数据库 `sys_user`**：admin 密码重置为 `123456` 的 bcrypt 哈希
3. **数据库 `sys_parameter`**：`login-captcha.enabled` 临时置 false，**已恢复 true**
4. **SQL 脚本**（`platform.sql`、`V1.0__init.sql`）：租户密码改为加密值以匹配 `root1234`
5. **端口**：使用 `18080` 避开被占用的 8080/8081

---

## 九、常见问题速查（FAQ）

**Q1：登录一直报"用户名或密码错误"？**
A：① 确认带上了 `tenantId=1000`；② 确认密码是 `123456`；③ 验证码开启时需带 `sn`+`code`。

**Q2：Redis 连接失败？**
A：本机 Redis 无密码，`application-dev.yml` 中 `password` 必须为空。

**Q3：RabbitMQ 连接失败？**
A：账号需为本机默认 `guest` / `guest`。

**Q4：启动报 Flyway 迁移错误？**
A：优先用手动执行 `db/all/*.sql` 的方式建表。

**Q5：端口被占用？**
A：换端口，如 `-Dserver.port=18080`。

**Q6：验证码图片识别不出来？**
A：可在 `xingyun.sys_parameter` 将 `login-captcha.enabled` 临时设为 `false` 关闭验证码（生产环境不建议）。