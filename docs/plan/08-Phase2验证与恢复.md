# Phase 2 验证与恢复 · 2026-12-29

后端构建成功，36 项测试通过，失败、错误、跳过均为 0。演练环境为本机 MySQL 8.0.41，只使用合成数据与独立库。开发库、运行中的手机站及正式课程文件未切换。

## 兼容性与边界

- [PracticeTest](../../backend/src/test/java/com/linguamate/auth/PracticeTest.java) 实测三节旧样课详情、6 题和 10 题的中途恢复、完成、重练及历史回看。V6 没有技能证据的旧记录保持未知。旧课按课程编码保留，历史轮次按 version_id 读取。
- 25 个 starter 编码在测试内统一为 N5，按 01–25 检查排序。第 13 课叠加[最小测试数据](../../backend/src/test/resources/phase2-plan.json)，包含两个知识点、词卡、听说任务、一题多点与静音 WAV。该数据只验证传输和存储。实际六个单元与可试听内容待后续制作。旧 JSON 继续可用。
- 导入时把 plan 放入 lessons 中对应的课程对象，links 与 questions 逐题对齐，首项为主知识点。保留 code，内容变更递增 version。word 的 code 对应固定的 spelling、reading、sense。先预览，再发布。重复预览及提交均为 25 条 UNCHANGED。缺素材引用时整批拒绝。
- 两个独立 MockMvc 登录会话模拟换设备。发布新版后能恢复原版本的第二个任务。跨账户读素材、进度返回 404。过期修订或同键不同内容返回 409。相同提交重放不重复计分。识别失败保留当前位置，辅助文字代答记 WRITING，独立通过数为 0。技能记录保存结果和请求摘要，不保存原始录音。
- [接口契约](../api/05-API設計書.md) 的旧练习仍按版本开整轮。首页续学和单元界面在 Phase 3 接入，动态组卷按 N5-402 处理。未进行 iPhone 真机验收。

## 演练结果

[迁移](../../backend/src/main/resources/db/migration/V7__lesson_units.sql) 与[演练脚本](../../backend/tools/phase2-drill.ps1) 分开保存。第二次演练使用 lm_drill_718fecfe82，另建后缀 _empty 和 _restore 的独立库。空库直升 V7 并导入样课 22.216 秒，建立 V6 样课 19.718 秒，追加 starter 10.972 秒，升级 V7 并重复导入 starter 11.249 秒，恢复及核对 2.661 秒。迁移计时含 JVM 启动和导入。

| 核对项 | V6 | V7 | 从备份恢复 V6 |
|---|---|---|---|
| 用户 / 课程版本 | 1 / 28 | 1 / 28 | 1 / 28 |
| 轮次 / 作答行 | 2 / 16 | 2 / 16 | 2 / 16 |
| 对话 / 错题 | 1 / 1 | 1 / 1 | 1 / 1 |
| 首次完成时间（UTC，2026-01-01） | 00:01:02.123 | 00:01:02.123 | 00:01:02.123 |
| 当前答案 / 错题关联 attempt_id / 原答案 | B / 1 / A | B / 1 / A | B / 1 / A |

## 复跑与回退

在仓库根目录使用 PowerShell，预先通过环境提供 TEST_DB_USER、TEST_DB_PASSWORD，账号需具备本机演练库建库权限。脚本每次创建三个随机命名的库并保留日志、备份和库供核查。

```powershell
$env:TEST_DB_URL='jdbc:mysql://127.0.0.1:3306/linguamate_test?serverTimezone=UTC&createDatabaseIfNotExist=true'
Set-Location backend
.\mvnw.cmd -o package
if ($LASTEXITCODE) { throw 'Build failed' }
.\tools\phase2-drill.ps1
```

切换真实环境前先暂停写入并单独备份该环境，在新空库验证能恢复。若发现计数减少、历史错题失联、时间或答案漂移、越权、旧轮次不能继续，立即暂停切换，保留日志与现库快照。以下命令仅用于恢复本次演练的合成数据，禁止将其用于真实环境。

```powershell
$mysql='C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe'
$name='lm_restore_'+[guid]::NewGuid().ToString('N').Substring(0,10)
& $mysql -h 127.0.0.1 -u $env:TEST_DB_USER -p -e "CREATE DATABASE $name CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_as_cs"
if ($LASTEXITCODE) { throw 'Create failed' }
& $mysql -h 127.0.0.1 -u $env:TEST_DB_USER -p --default-character-set=utf8mb4 --database=$name -e "source C:/LinguaMate/.local/lm_drill_718fecfe82/v6.sql"
if ($LASTEXITCODE) { throw 'Restore failed' }
```

用脚本中 Get-DrillStats 的 SQL 核对上表，并检查 flyway_schema_history 最高版本为 6。真实回退还需核对备份后新增写入，补齐差异后再用匹配 V6 的旧应用连接恢复库并回归验证。保留原库，避免在原库直接删除表或改写 Flyway 历史。
