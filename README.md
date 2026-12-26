# LinguaMate

[开发任务](docs/plan/07-開発タスク一覧.md) · [设计决议](docs/plan/A-基线与验证.md)

需要 JDK 21、Node 22.18+、npm 10、MySQL 8.0.16+。仓库包含 backend、frontend、content、deploy 和 docs。首次构建需要访问 Maven Central 和 npm。

## Windows 开发

默认 dev 使用 127.0.0.1:3306/linguamate，监听本机 8080。从项目根目录或 backend 启动时可读取本机 backend/.env.dev，使用 Java Properties 格式填写 DB_USER 与 DB_PASSWORD。该文件由 Git 忽略，不打包。系统环境变量优先。test 和 prod 不导入此文件。

本机开发库已核对 16 张业务表并登记 V1。正常启动无需基线参数。新环境请使用专用空库，由 Flyway 自动执行迁移。不要在未核对的已有数据库上自动登记基线。后续变更新增 V2 及以上迁移。

```powershell
Set-Location backend
.\mvnw.cmd spring-boot:run
```

另开终端，进入 frontend，执行 npm.cmd ci 和 npm.cmd run dev，访问 http://localhost:5173 。开发代理将 /api 转给 API_TARGET（默认 http://127.0.0.1:8080）。健康检查为 GET /api/v1/health。生产用 prod 配置并由同域反向代理接入。

## 测试

前端执行 npm run build。后端使用专用空测试库，设置 TEST_DB_URL、TEST_DB_USER、TEST_DB_PASSWORD，在 backend 执行 ./mvnw verify（Windows 使用 .\mvnw.cmd verify）。测试只允许库名 linguamate_test。测试账号只应有该库权限。

## 账号邮件

开发环境默认在启动后端的工作目录下写入 .local/mail，每封邮件是一个随机命名的 UTF-8 文本文件。该目录含一次性链接，请勿共享或提交。用前端实际地址设置 APP_MAIL_ORIGIN（默认 http://localhost:5173）。邮件链接将令牌放在 URL 片段，页面提交时才传给后端。

生产配置使用 Resend，需要 APP_ORIGIN（HTTPS 前端地址）、MAIL_FROM（已验证发件人）和 RESEND_API_KEY。开发环境可通过 APP_MAIL_MODE=resend 和 APP_MAIL_ORIGIN 切换。不要把密钥写进 Git。适配器测试仅使用本地 HTTP 模拟服务。

## B 阶段账号功能

注册入口 /register，登录入口 /login，找回密码 /forgot-password。使用 dev 本地收件箱时，在后端工作目录的 .local/mail 中按时间查找最新文本文件，复制完整链接到浏览器。注册验证有效期 24 小时，密码重置有效期 30 分钟。重发后旧链接失效。禁止把本地收件箱作为静态资源发布。

启动时 Flyway V2 新增 users.session_version。修改密码会递增版本，其他设备的旧会话在下次请求时失效。密码使用 Spring Security PBKDF2 编码，邮件令牌以 SHA-256 摘要入库。单实例限流和重置邮件队列保存在内存中，重启后可能需要重新申请邮件。会话使用 HttpOnly Cookie，写请求先获取 /api/v1/auth/csrf 并设置 X-CSRF-Token。

## 学习页面框架

开发模式访问 /preview 查看导航和连接状态。该页面不请求个人数据，不代表已登录。正式构建不注册预览路由。登录后的学习栏目暂为框架。资源 ID 在 Java DTO 中用 Long，分页统计用基本类型 long。

GitHub Actions 的 Verify 工作流使用临时 MySQL 服务、npm ci 和 Maven Wrapper。Linux 下在 backend 目录执行 `sh ./mvnw -B -ntp verify`，保留路径前缀以便 Wrapper 定位配置。main 已启用分支保护，管理员也须通过 GitHub Actions 的 verify 检查。请推送工作分支，保持与 main 同步，待检查通过后合并。禁止强推和删除 main。
