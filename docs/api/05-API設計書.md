# LinguaMate API設計書

## Phase 4 增量 · v0.4.0

见[练习题型契约](06-练习题型契约.md)。详情的 poolSkills、examSize 分别提供可用专项和独立测验数量。练习返回 selection 供同条件重开，session.mode 表示本轮模式，questionCount 是实际题数。原始答案 originalAnswer 仅在重做后出现，answer 保留最新值。feedback.mode=REVIEW 时不返回 correct，不记为错误或独立通过。短任务只结束本轮，课程完成接口仅允许已完成的 FULL 或 TEST。

以下以 [OpenAPI](05-openapi.json) 为准，路径省略 /api/v1。旧版固定按版本开练，body 为 `{"versionId":"13"}`。新目录附带 code 和可选 series、lessonNo。GET /courses/{courseId} 的 plan 含有序 points、words、tasks 及按库存题序排列的 links（每组首个为主点）。可单查 /units/{pointCode} 和 /words。新任务的私有 accepted 与媒体载荷不会混入目录和轮次。旧 speaking 是为客户端 TTS 提供的朗读例句，不作保密听力题使用。

1. POST /courses/{courseId}/practice-sessions 按登录账户与版本创建或返回活跃轮次。POST /practice-sessions/{sessionId}/answers 传 `{"questionId":"47","answer":"B"}`。这两个操作和技能提交均需 CSRF 和 Idempotency-Key。新请求支持 mode、pointCode、skill、difficulty 和 size，缺省为 FULL。
2. GET /me/study-progress 取最近一轮未结束状态，无记录返回 204。GET /practice-sessions/{sessionId}/progress 读取本人历史版本。返回 revision 从 0 起，position 从 1 起。WRITTEN 是练习位置，REPEAT 是旧示范句序号，TASK 是新版任务序号。DONE 仅用于已结束的库存题轮次，不能借此完成课程。
3. PUT 同一 /progress 带 CSRF 与 `{"revision":0,"step":"TASK","position":1}`。GET 同一轮次下的 /assets/{assetCode} 播放素材。POST /skill-attempts 用新键提交 `{"revision":1,"step":"TASK","position":1,"mode":"VOICE","assisted":false,"event":"ANSWER","answer":"映画を見たいです"}`。SKIP、UNRECOGNIZED 使用 NONE 且不传 answer。成功返回新状态，重放同键同载荷返回当前状态。results 是每个已尝试位置的最新结果，缺失表示无证据。TEXT 代替 SPEAKING 时记文字表达，辅助作答不计独立通过。不接收客户端自评或原始录音。
4. 400 VALIDATION_ERROR 用于越界、无效模式或未知字段，401/403 用于会话或 CSRF 问题，跨账号按 404 RESOURCE_NOT_FOUND 处理。旧版本开练返回 409 VERSION_CHANGED，陈旧游标返回 409 INVALID_STATE（先刷新再决定是否重试），同键不同内容返回 409 IDEMPOTENCY_CONFLICT。错误示例 `{"code":"VERSION_CHANGED","message":"课程已更新","requestId":"example-13"}`。

**LM-API-05 · v0.2 · 2026-12-27**

[OpenAPI 3.0.3 定义](05-openapi.json) · [基本设计](../architecture/01-系统基本设计书.md) · [画面设计](../ui/03-画面設計書.md) · [数据库设计](../database/04-DB設計書.md) · [需求基线](../../要件定義.docx)

本稿约定 Vue 客户端与 Spring Boot 服务端的 HTTP 接口。共 34 个操作、33 个路径、47 个数据模型。机器可读文件定义字段与必填项，本文补充跨字段规则、权限、状态转换和异常恢复。实现进度以任务清单为准。个人资料编辑和邮箱变更为 P1，多轮对话及复盘为 P2。

## 1. 接入约定

| 项目 | 约定 |
|---|---|
| 地址 | 前后端同域，统一前缀 `/api/v1`，生产环境使用 HTTPS。路径区分大小写 |
| 编码 | 请求体与响应体为 UTF-8 JSON。成功直接返回资源对象，错误统一返回 Error。无请求体的操作不发送 JSON |
| 数据 | BIGINT 主键以正十进制字符串传输，后端校验 Long 范围。时间采用带时区的 ISO 8601，服务端返回 UTC 毫秒。缺省可选字段省略，空集合返回 [] |
| 分页 | page 从 1 开始，size 默认 20，最大 50。越界返回空 items。total 为条件过滤后的总数。筛选取交集，全部选项省略该参数 |
| 排序 | 课程按 N5、N4、N3 后按课程 ID 升序。历史按最近时间倒序，同时间按 ID 倒序。混合活动再按 type 排序。消息按 sequence 升序 |
| 身份 | 使用 JSESSIONID 会话 Cookie。浏览器自动携带，客户端不读取 Cookie 值。GET /auth/csrf 支持匿名会话，所有 POST、PATCH 都带 X-CSRF-Token |
| 幂等 | 标 ★ 的操作额外携带 Idempotency-Key，长度 1～64，建议每次用户意图生成一个 UUID。相同操作重发复用原值。该键与服务端错误追踪号 requestId 分离 |
| 输入 | 未声明字段拒收。非密码文本按去首尾空白后的值校验非空，原始日文答案保留。正文长度按 Unicode 码点。密码原样处理 |
| 缓存和日志 | 个人响应及令牌返回 Cache-Control: no-store。只记录追踪号、操作名、耗时和结果码，禁止记录密码、令牌、Cookie、答案或完整对话 |

### 1.1 浏览器启动与授权

1. 首次写入前 GET /auth/csrf，响应示例为 `{"token":"demo-csrf"}`。由 Axios 拦截器附加请求头。登录后刷新令牌，退出后清空个人缓存。匿名状态也可获取令牌。
2. 操作 01～05、07、08 允许匿名访问。06 要求有效会话。其余接口要求账号已验证且正常。管理员没有读取任意学员对话的接口。
3. 服务端从会话获取 userId，所有子资源连同父资源和所有者一起校验。记录不存在、跨用户访问、题目不属于当前轮次均返回 404。未登录返回 401，未验证返回 403。
4. 登录过期时跳转 P02。恢复页面先查询状态，禁止自动重发旧账号的写操作。防伪令牌失效时重新获取，确认原请求未执行后再试。

## 2. 接口一览

画面列使用 P 编号的数字部分。请求列的大写名称对应第 6 节请求体，带问号的是可选查询参数。每个路径参数均为必填 ID。成功列列明 HTTP 状态和响应模型。

| 编号 | 画面 | 操作 | 方法与相对路径 | 请求 | 成功 |
|---|---|---|---|---|---|
| 01 | 02-06 | 获取防伪令牌 | `GET /auth/csrf` | — | 200 Csrf |
| 02 | 03 | 注册并申请验证邮件 | `POST /auth/register` | Register | 201 Receipt |
| 03 | 04 | 验证注册或新邮箱 | `POST /auth/verify` | Token | 200 Receipt |
| 04 | 04 | 重新申请验证邮件 | `POST /auth/resend` | Email | 200 Receipt |
| 05 | 02 | 创建登录会话 | `POST /auth/login` | Login | 200 User |
| 06 | 07-17 | 撤销当前会话 | `POST /auth/logout` | — | 200 Receipt |
| 07 | 05 | 申请密码重置邮件 | `POST /auth/forgot-password` | Email | 200 Receipt |
| 08 | 06 | 重置密码并注销旧会话 | `POST /auth/reset-password` | Reset | 200 Receipt |
| 09 | 07,17 | 读取个人资料 | `GET /me` | — | 200 User |
| 10 | 17 | 修改显示名或学习程度 | `PATCH /me` | Profile | 200 User |
| 11 | 17 | 向新邮箱发送验证链接 | `POST /me/email-change` | Email | 200 Receipt |
| 12 | 08,15 | 筛选课程和进度 | `GET /courses` | ?page ?size ?level ?category ?status | 200 CoursePage |
| 13 | 08 | 已发布课程分类 | `GET /courses/categories` | — | 200 Categories |
| 14 | 09 | 查询当前课程版本 | `GET /courses/{courseId}` | — | 200 Detail |
| 15 | 09 | 登记开始学习 | `POST /courses/{courseId}/start` | — | 200 Progress |
| 16 | 09 | 根据课程答疑 | `POST /courses/{courseId}/questions` | Ask | 200 Explanation |
| 17 | 11 | 标记课程完成 | `POST /courses/{courseId}/complete` | Complete | 200 Progress |
| 18 | 09,11 | 创建或恢复轮次 | `POST /courses/{courseId}/practice-sessions` | Version ★ | 200/201 Practice |
| 19 | 07,10,11,16 | 读取轮次与已批改反馈 | `GET /practice-sessions/{sessionId}` | — | 200 Practice |
| 20 | 10 | 提交单题答案 | `POST /practice-sessions/{sessionId}/answers` | Answer ★ | 200/202 Attempt |
| 21 | 10 | 重试失败的批改 | `POST /practice-sessions/{sessionId}/questions/{questionId}/retry` | — | 200/202 Attempt |
| 22 | 09,11,12 | 列出本课已启用场景 | `GET /scenarios` | versionId 必填 | 200 ScenarioList |
| 23 | 12 | 创建会话并排队生成开场 | `POST /conversations` | StartChat ★ | 200/201 Chat |
| 24 | 13,14,16 | 查看对话及复盘状态 | `GET /conversations/{conversationId}` | — | 200 Chat |
| 25 | 13 | 发送消息并排队回复 | `POST /conversations/{conversationId}/messages` | Send ★ | 200/202 Chat |
| 26 | 13 | 重试失败的助手回复 | `POST /conversations/{conversationId}/messages/{messageId}/retry` | — | 200/202 Chat |
| 27 | 13 | 锁定消息并排队总结 | `POST /conversations/{conversationId}/finish` | ★ | 200/202 Chat |
| 28 | 14 | 重试失败的总结 | `POST /conversations/{conversationId}/review-retry` | — | 200/202 Chat |
| 29 | 07,15 | 统计学习进度与续学入口 | `GET /me/progress` | — | 200 Overview |
| 30 | 07,15 | 按时间查询最近活动 | `GET /me/activities` | ?page ?size ?type ?status | 200 ActivityPage |
| 31 | 15 | 历次练习 | `GET /me/practice-sessions` | ?page ?size ?status ?courseId | 200 PracticeBriefPage |
| 32 | 15 | 历次对话 | `GET /me/conversations` | ?page ?size ?status | 200 ChatBriefPage |
| 34 | 07,18 | 查询本人复习计划 | `GET /me/reviews` | — | 200 ReviewQueue |
| 33 | 07,16 | 筛选错题并定位来源 | `GET /me/errors` | ?page ?size ?source ?kind ?courseId | 200 MistakePage |

## 3. 模块规则

### 3.1 账号与个人资料 · FR-001～004

- 注册、登录、重发与重置按数据库设计统一规范化邮箱。新密码 6～64 字符，必须同时包含英文字母和数字，登录仅要求非空。确认密码只在页面比较。注册成功创建 PENDING 账号，201 返回受理提示。账号已建但发送失败时引导 P04 重发，不重复注册。
- 验证链接与重置链接由前端接收，令牌作为 JSON 请求体提交。按令牌用途校验，过期、已撤销或已使用统一返回 TOKEN_INVALID。密码重置成功撤销旧会话。重发和忘记密码不区分邮箱是否存在。
- PATCH /me 最少一个字段，未传字段保持原值。新邮箱单独申请，验证前用旧邮箱登录。重发时传待验证的新邮箱，消费时重新校验唯一性。注册时间和账号标识不可修改。

### 3.2 教材与进度 · FR-005～007

- P08 从分类接口读取可选项，课程列表仅展示已发布版本。无进度行返回 NOT_STARTED。读取详情无副作用，进入 P09 后单独 POST start。已完成课程再次开始只更新最近时间。
- courseId 为稳定主档，versionId 为教材版本。开始练习时传入显示版本，优先恢复本人同课未完成轮次。没有旧轮次且教材已更新时返回 VERSION_CHANGED，刷新后重新开始。课程追问由后端读取当前已审核内容，同步返回解释和双语例句。
- 完成课程必须提交本人同课且已全部批改的 sessionId。重复标记保持首次完成时间。完成课程不要求满分或参加会话。

### 3.3 练习 · FR-008～011

- 创建返回 201，恢复或重放返回 200。一次固定 3～5 题，Question.id 对应 grammar_exercises.id。查询以 sessionId 与 questionId 联合定位。公开模型不包含答案快照、判分依据和提示词。
- 单选提交选项编号，填空 1～100 字，造句 1～300 字。判定方式以题库为准。规则题可以直接返回 200 GRADED，异步题返回 202 PENDING。未完成批改时不返回 feedback。
- P10 查询 GET /practice-sessions/{sessionId}，按 question.id 找到原题。FAILED 仅重试该题，保留原答。全部 GRADED 后轮次 COMPLETED，P11 再按用户操作标记课程。轮次完成后新一轮使用新的幂等键。
- correct 代表答案或语法是否正确，natural 表示自然度，targetUsed 表示是否使用目标语法。参考表达 reference 不等于唯一正确答案。仅未命中目标或提供优化不计错。

### 3.4 AI 对话 · FR-012～015

- 从课程或练习结果取得 versionId。缺少版本返回 400，未发布或未关联时列表为空。创建对话须再次验证版本已发布、场景已关联且启用。后端从版本解析课程主档，不接受客户端指定角色指令。
- 新建返回 201 和 ACTIVE 会话，首条 ASSISTANT 消息可为 PENDING。每轮用户消息与助手占位共用幂等键。收到 202 后查询 GET /conversations/{conversationId}。回复失败时仅对该助手消息调用 retry。等待期间不可并发发言或结束。
- 结束后立即锁定消息，返回 REVIEW_PENDING。此后仅可读取原文和总结。REVIEW_FAILED 允许 review-retry，COMPLETED 才返回 review。时长为 endedAt 与 startedAt 的差。Review.errors 仅引用本会话用户消息。
- MVP 暂按短会话一次返回全部消息，建议限制每次 30 轮用户发言，达到上限后保留结束和复盘入口。具体轮数与每日额度待 AI 设计定稿。助手提示由 hint 返回，展开提示无需再次调用模型。

### 3.5 学习记录 · FR-016～018

- startedCount 包含学习中与已完成的不同课程。P07 优先使用 resumeSessionId，否则用 resumeCourseId。无历史时计数为 0，省略时间和续学 ID。
- P15 课程明细使用 GET /me/activities 的 type=COURSE 和可选 status（IN_PROGRESS、COMPLETED）按最近学习时间过滤。Activity.resourceId 根据 type 对应课程、轮次或会话 ID，status 沿用对应资源枚举。活动从业务记录汇总，每个资源展示最近状态。
- P16 的 source 取 PRACTICE 或 CONVERSATION。Mistake 必须且只能提供一组定位字段，即 sessionId + questionId 或 conversationId + messageId。courseId 独立可选。先查对应资源，按轮次状态打开 P10 或 P11，已结束会话打开 P13 只读原文。

## 4. 异步恢复与错误契约

### 4.1 重复请求的处理

| 条件 | 服务端 | 客户端 |
|---|---|---|
| 相同键、相同资源与请求内容 | 在当前用户和操作范围查原记录，处理中返回 202，已有结果返回 200 | 恢复原记录，创建请求丢失时复用原键 |
| 相同键但资源或输入冲突 | 409 IDEMPOTENCY_CONFLICT | 停止自动重发，刷新当前状态 |
| 新键重复提交已答题目 | 409 ALREADY_SUBMITTED | 查询轮次，不覆盖原答案 |
| retry 接口重复点击 | 只允许 FAILED 或 REVIEW_FAILED 原子转入待处理，已处理中返回 202，已成功返回 200 | 不新建消息、作答或重复消耗用户额度 |
| 模型失败 | 已接受的任务通过资源状态暴露失败。查询成功仍为 200 | 保留输入和原文，提供对应重试按钮 |
| 网络超时 | 已持久化任务独立执行 | 建议按 1、2、4 秒再每 5 秒查询，60 秒后切换手动刷新。离页停止轮询 |

幂等键对应 04 设计中轮次、作答、会话、消息的 request_id 及结束操作的 finish_request_id。AI 调用流水的 request_id 是后端独立任务编号。数据库唯一键冲突后需重新读取并比较原始业务字段。请求追踪号不用于额度计算。

### 4.2 错误码

| HTTP | code | 客户端处理 |
|---|---|---|
| 400 | VALIDATION_ERROR、TOKEN_INVALID | 标注错误字段或重新申请链接 |
| 401 | INVALID_CREDENTIALS、SESSION_EXPIRED | 提示邮箱或密码错误，或转登录 |
| 403 | EMAIL_UNVERIFIED、ACCOUNT_DISABLED、CSRF_INVALID | 转 P04、提示账号状态或刷新令牌 |
| 404 | RESOURCE_NOT_FOUND | 隐藏无权限资源信息，返回所属栏目 |
| 409 | EMAIL_IN_USE、VERSION_CHANGED、INVALID_STATE、ALREADY_SUBMITTED、IDEMPOTENCY_CONFLICT | 根据冲突类型刷新或更换输入 |
| 429 | RATE_LIMITED、QUOTA_EXCEEDED | 显示 retryAt，保留查阅权限 |
| 500 | INTERNAL_ERROR | 展示追踪号，保留输入 |
| 503 | SERVICE_UNAVAILABLE | 依赖暂不可用，先确认任务是否已受理 |

## 5. 联调样例

以下标识及令牌为虚构示例。练习中提交自由造句，服务端先受理，再通过轮次查询返回该题的最终状态。

```http
POST /api/v1/practice-sessions/301/answers HTTP/1.1
Content-Type: application/json
Cookie: JSESSIONID=demo-session
X-CSRF-Token: demo-csrf
Idempotency-Key: answer-301-805-a

{"questionId":"805","answer":"ラーメンをお願いします。"}
```

**202 · Attempt**

```json
{"question":{"id":"805","position":5,"kind":"SENTENCE","prompt":"请用「～たいです」点餐。"},"status":"PENDING","answer":"ラーメンをお願いします。"}
```

**200 · GET /practice-sessions/301 的 attempts 数组中对应元素**

```json
{
  "question":{"id":"805","position":5,"kind":"SENTENCE","prompt":"请用「～たいです」点餐。"},
  "status":"GRADED",
  "answer":"ラーメンをお願いします。",
  "feedback":{
    "correct":true,"natural":true,"targetUsed":false,
    "explanation":"点餐表达自然。若要练习表达愿望，可以使用食べたいです。",
    "reference":"ラーメンが食べたいです。"
  }
}
```

**400 · 字段错误**

```json
{"code":"VALIDATION_ERROR","message":"请检查输入。","requestId":"req-381","fields":[{"field":"answer","message":"请输入造句内容。"}]}
```

## 6. 数据模型字典

字段名后 ? 表示可省略，[] 表示数组，括号为字符范围。枚举区分大小写。可选字段仍受第 3 节的状态条件约束。

| 模型 | 字段及类型 |
|---|---|
| Csrf | `token` string |
| Register | `email` email(1–254)，`password` string(6–64，英文字母和数字均必需) |
| Login | `email` email(1–254)，`password` string |
| Email | `email` email(1–254) |
| Token | `token` string |
| Reset | `token` string，`password` string(6–64，英文字母和数字均必需) |
| User | `id` ID，`email` email(1–254)，`displayName?` string(1–30)，`level?` N5 / N4 / N3，`createdAt` date-time，`pendingEmail?` email(1–254) |
| Profile | `displayName?` string(1–30)，`level?` N5 / N4 / N3 |
| Receipt | `message` string |
| Error | `code` string，`message` string，`requestId` string，`fields?` FieldError[]，`retryAt?` date-time |
| FieldError | `field` string，`message` string |
| Course | `id` ID，`versionId` ID，`title` string，`level` N5 / N4 / N3，`category` string，`summary` string，`status` NOT_STARTED / IN_PROGRESS / COMPLETED |
| Example | `japanese` string，`chinese` string |
| Detail | `course` Course，`connection` string，`explanation` string，`examples` Example[]，`usage` string，`commonErrors` string，`comparison?` string，`activeSessionId?` ID，`recommendedScenarioIds` ID[] |
| Progress | `courseId` ID，`status` NOT_STARTED / IN_PROGRESS / COMPLETED，`lastStudiedAt` date-time，`completedAt?` date-time |
| Ask | `question` string(1–300) |
| Explanation | `explanation` string，`examples` Example[] |
| Version | `versionId` ID |
| Complete | `sessionId` ID |
| Option | `id` string，`text` string |
| Question | `id` ID，`position` integer，`kind` SINGLE / BLANK / SENTENCE，`prompt` string，`options?` Option[] |
| Answer | `questionId` ID，`answer` string(1–300) |
| Feedback | `correct` boolean，`natural?` boolean，`targetUsed?` boolean，`explanation` string，`reference` string，`correction?` string，`alternative?` string |
| Attempt | `question` Question，`status` UNANSWERED / PENDING / GRADED / FAILED，`answer?` string(1–300)，`feedback?` Feedback，`submittedAt?` date-time |
| PracticeBrief | `id` ID，`courseId` ID，`versionId` ID，`title` string，`status` IN_PROGRESS / COMPLETED，`gradedCount` integer，`questionCount` integer，`updatedAt` date-time |
| Practice | `session` PracticeBrief，`attempts` Attempt[]，`courseStatus` NOT_STARTED / IN_PROGRESS / COMPLETED |
| Scenario | `id` ID，`code` string，`title` string，`enabled` boolean，`recommended` boolean |
| ReviewQueue | `today` 东京日期，`items` ReviewItem[]。错题数降序、到期日及课程 ID 升序，仅限本人 |
| ReviewItem | `courseId` ID，`sessionId` 上轮 ID，`title` string，`level` string，`errors` 非负整数，`dueDate` 日期。到期日不晚于 today 时推荐复习 |
| ScenarioList | `items` Scenario[] |
| StartChat | `scenarioId` ID，`level` N5 / N4 / N3，`versionId` ID |
| Send | `body` string(1–500) |
| ChatBrief | `id` ID，`scenarioId` ID，`title` string，`level` N5 / N4 / N3，`versionId?` ID，`courseId?` ID，`status` ACTIVE / REVIEW_PENDING / REVIEW_FAILED / COMPLETED，`startedAt` date-time，`updatedAt` date-time，`endedAt?` date-time |
| Message | `id` ID，`sequence` integer，`speaker` USER / ASSISTANT，`status` PENDING / SENT / FAILED，`body?` string，`hint?` string |
| Word | `japanese` string，`chinese` string |
| Review | `summary` string，`advice` string，`targetUsed?` boolean，`words` Word[]，`errors` Mistake[]，`suggestions` Suggestion[] |
| Suggestion | `messageId` ID，`alternative` string，`explanation` string |
| Chat | `conversation` ChatBrief，`messages` Message[]，`review?` Review |
| Mistake | `id` ID，`kind` GRAMMAR / UNNATURAL，`original` string，`corrected` string，`explanation` string，`occurredAt` date-time，`courseId?` ID，`courseTitle?` 版本标题，`sessionId?` ID，`questionId?` ID，`conversationId?` ID，`messageId?` ID |
| Overview | `startedCount` integer，`completedCount` integer，`lastStudiedAt?` date-time，`resumeCourseId?` ID，`resumeSessionId?` ID |
| Activity | `type` COURSE / PRACTICE / CONVERSATION，`resourceId` ID，`title` string，`status` string，`occurredAt` date-time，`courseId?` ID |
| Categories | `items` string[] |
| CoursePage | `items` Course[]，`page` integer，`size` integer，`total` integer |
| ActivityPage | `items` Activity[]，`page` integer，`size` integer，`total` integer |
| PracticeBriefPage | `items` PracticeBrief[]，`page` integer，`size` integer，`total` integer |
| ChatBriefPage | `items` ChatBrief[]，`page` integer，`size` integer，`total` integer |
| MistakePage | `items` Mistake[]，`page` integer，`size` integer，`total` integer |

## 7. 联调验收

| 用例 | 操作 | 预期 |
|---|---|---|
| API-01 | 匿名写请求缺少防伪令牌，再带有效令牌注册 | 首次 403，第二次 201，账号只建一次 |
| API-02 | 注册验证、登录、重置密码，再用旧会话访问 /me | 旧会话失效，重新登录可用 |
| API-03 | 用账号 B 查询 A 的轮次、消息及错误来源 | 直接资源返回 404，列表不含 A 的数据 |
| API-04 | 同一幂等键重复创建轮次，双击提交最后一题 | 仅一个轮次、一次有效批改，无重复错题 |
| API-05 | 模拟批改和回复失败，刷新后重试 | 保留原答与消息编号，仅恢复缺失结果 |
| API-06 | 会话结束后继续发送消息，再模拟总结失败与恢复 | 发送返回 409，总结可重试，消息数量保持不变 |
| API-07 | 未完成轮次标记课程完成，再完成所有题并重复标记 | 首次 409，后续完成时间不变 |
| API-08 | 达到调用额度后访问历史与错误列表 | 新增受限调用返回 429，历史仍可读 |

本期不开放模型直连、课程发布、题库生成或管理员读写 API。课程通过离线导入维护。下一份 AI 功能设计需明确模型响应结构、教学评估样例、超时与额度配置。

