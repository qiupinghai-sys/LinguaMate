# LinguaMate

[开发任务](docs/plan/07-開発タスク一覧.md) · [设计决议](docs/plan/A-基线与验证.md)

需要 JDK 21、Node 22.18+、npm 10、MySQL 8.0.16+。仓库包含 backend、frontend、content、deploy 和 docs。首次构建需要访问 Maven Central 和 npm。

## Windows 开发

默认 dev 使用 127.0.0.1:3306/linguamate，监听本机 8080。从项目根目录或 backend 启动时可读取本机 backend/.env.dev，使用 Java Properties 格式填写 DB_USER 与 DB_PASSWORD。该文件由 Git 忽略，不打包。系统环境变量优先。test 和 prod 不导入此文件。

本机开发库已迁移至 V3。正常启动无需基线参数。新环境请使用专用空库，由 Flyway 自动执行迁移。不要在未核对的已有数据库上自动登记基线。V3 按 UTC 将业务时间字段统一为 TIMESTAMP(3)。后续变更使用新迁移，保留已有迁移文件。

```powershell
Set-Location backend
.\mvnw.cmd spring-boot:run
```

另开终端，进入 frontend，执行 npm.cmd ci 和 npm.cmd run dev，访问 http://localhost:5173 。开发代理将 /api 转给 API_TARGET（默认 http://127.0.0.1:8080）。健康检查为 GET /api/v1/health。生产用 prod 配置并由同域反向代理接入。

## 测试

前端执行 npm run build。后端使用专用空测试库，设置 TEST_DB_URL、TEST_DB_USER、TEST_DB_PASSWORD，在 backend 执行 ./mvnw verify（Windows 使用 .\mvnw.cmd verify）。测试只允许库名 linguamate_test。测试账号只应有该库权限。

## 账号邮件

dev 默认使用自动模式。无 RESEND_API_KEY 时写入后端工作目录下的 .local/mail，不会发到真实邮箱。配置密钥后重启后端，注册验证和重置会使用 Resend，不再写入本地文件。强制本地测试可设置 APP_MAIL_MODE=local。不要共享或提交邮件文件和密钥。

在 backend/.env.dev 中保留数据库配置，追加 RESEND_API_KEY 和 APP_MAIL_ORIGIN 两项。前者使用 Sending access 密钥，后者填实际前端地址（默认 http://localhost:5173，当前开发预览为 http://127.0.0.1:5179）。默认测试发件人 onboarding@resend.dev 仅限发送到 Resend 账号邮箱。测试链接需在启动前端的电脑上打开。切换到真实域名后配置 MAIL_FROM，关闭账号邮件的点击跟踪，避免一次性链接被改写。

生产配置使用 Resend，需要 APP_ORIGIN（HTTPS 前端地址）、MAIL_FROM（已验证域名的发件地址）和 RESEND_API_KEY。适配器测试仅使用本地 HTTP 模拟服务。收到服务商邮件 ID 表示请求已受理，实际投递结果请查看 Resend 控制台。

## B 阶段账号功能

需要在本机暂时跳过注册邮件时，在 backend/.env.dev 中设置 DEV_SKIP_EMAIL_VERIFICATION=true 并重启。仅 dev 且未启用 prod、服务绑定 127.0.0.1 时生效。注册及重发不发信，已有和新建的 PENDING 账号可凭密码登录。账号仍未验证，不能使用邮箱找回密码。删除开关或设为 false 并重启后，待验证账号需重发验证邮件并完成验证。请勿将启用此开关的开发服务通过代理开放给外部用户。

注册和重置要求 6～64 个字符，至少包含一个英文字母和一个半角数字，可额外使用符号。登录沿用已有密码。

注册入口 /register，登录入口 /login，找回密码 /forgot-password。使用 dev 本地收件箱时，在后端工作目录的 .local/mail 中按时间查找最新文本文件，复制完整链接到浏览器。注册验证有效期 24 小时，密码重置有效期 30 分钟。重发后旧链接失效。禁止把本地收件箱作为静态资源发布。

启动时 Flyway V2 新增 users.session_version。修改密码会递增版本，其他设备的旧会话在下次请求时失效。密码使用 Spring Security PBKDF2 编码，邮件令牌以 SHA-256 摘要入库。单实例限流和重置邮件队列保存在内存中，重启后可能需要重新申请邮件。会话使用 HttpOnly Cookie，写请求先获取 /api/v1/auth/csrf 并设置 X-CSRF-Token。

## 学习页面框架

开发模式访问 /preview 查看导航和连接状态。该页面不请求个人数据，不代表已登录。正式构建不注册预览路由。登录后的学习栏目暂为框架。资源 ID 在 Java DTO 中用 Long，分页统计用基本类型 long。

GitHub Actions 的 Verify 工作流使用临时 MySQL 服务、npm ci 和 Maven Wrapper。Linux 下在 backend 目录执行 `sh ./mvnw -B -ntp verify`，保留路径前缀以便 Wrapper 定位配置。main 已启用分支保护，管理员也须通过 GitHub Actions 的 verify 检查。请推送工作分支，保持与 main 同步，待检查通过后合并。禁止强推和删除 main。
