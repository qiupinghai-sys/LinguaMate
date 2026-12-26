# A 阶段设计基线 · 2026-12-26

对照 01、04、05（含 OpenAPI 0.1.0）及 06。以下为开发默认值，业务负责人可在截止点前调整。

| 分歧或待定项 | 执行约定 | 决策责任 / 截止 |
|---|---|---|
| 05 暂定会话轮数，06 具体化 | 30 次用户发言，开场不占轮次，达到上限可结束及复盘 | 产品 / F02 |
| 01 未定时区，06 新增追问限额 | Asia/Tokyo 零点重置，造句 20、会话 3、追问 10。数据库及 HTTP 一律 UTC | 产品与后端 / D04 |
| 06 内部错误和 05 对外错误不同 | 供应商错误留内部，未受理返回 503 SERVICE_UNAVAILABLE，已受理以资源 FAILED 或 REVIEW_FAILED 呈现。额度 429 QUOTA_EXCEEDED，限流 RATE_LIMITED，带 retryAt | 后端 / D03 |
| 05 路径 v1、文档 0.1 与模板 v1 | 分别独立版本化。04 稳定 courseId，练习绑定 versionId，变更返回 409 VERSION_CHANGED。OpenAPI 字段优先，业务语义见 05 | 前后端 / E01 |
| 01 版本未钉死，04 为草稿 SQL | Java 21、Maven 3.9.9、Node 22、MySQL 8.0.16+。Flyway V1 为执行基线，后续用增量迁移 | 后端 / A05 |

## 验证记录

2026-12-26 开发库复核。3306/linguamate 与 33491/linguamate_test 的 16 张业务表 SHOW CREATE TABLE 定义一致（忽略自增计数）。开发库已一次性登记 V1 BASELINE，默认关闭自动基线。普通 dev 启动未重复迁移，8080 和开发代理 5179 的健康接口均返回 HTTP 200。Maven verify 通过 5 项测试。

| 任务 | 2026-12-26 本机结果 | 复核入口 |
|---|---|---|
| A02 | main 空仓库可由本机用户访问，未提交、未配置远端。忽略本地密钥、数据库、依赖和构建产物 | git status、git check-ignore |
| A03、A04 | Java 21.0.5、Maven Wrapper 3.9.9、Spring Boot 3.5.7、Node 22.18.0、Vue 3。随机端口 HTTP 健康检查和 Vue 类型检查、构建通过 | [启动与验证](../../README.md) |
| A05 | 独立 MySQL 8.0.41 上 V1 首迁成功，重启显示 No migration necessary。DB01 核对 16 张业务表、22 条外键、34 条 CHECK 和唯一 V1 记录。DB02 验证已发布版本唯一性、归档与旧轮次。DB03 确认跨用户、跨版本写入被 1452 拒绝。DB05 测试来源全空及双来源被 3819 拒绝，两种单来源可写。用例事务回滚 | [DatabaseTest](../../backend/src/test/java/com/linguamate/DatabaseTest.java) |
| A06 | cd10b5d 的前端构建、MySQL 空库迁移与后端测试全部通过。main 强制 GitHub Actions 的 verify 检查，管理员同样适用。测试 PR #1 在 verify 失败后为 blocked，未合并 | [成功构建](https://github.com/qiupinghai-sys/LinguaMate/actions/runs/51900691636) · [拦截样例](https://github.com/qiupinghai-sys/LinguaMate/pull/1) |
| A07 | MockMvc 检查未知字段、超大 ID、UTC、数值分页、400/404/429/500、追踪号、禁止缓存和日志敏感标记 | [ApiTest](../../backend/src/test/java/com/linguamate/ApiTest.java) |
| A08 | Chrome 本地访问开发代理 5179 → 8080，360、768、1440 宽度无横向溢出。检查五项导航、未登录重定向、模拟 403 EMAIL_UNVERIFIED、拦截健康请求后恢复。真实认证由 B01 提供 | [前端入口](../../frontend/src/main.ts) |
