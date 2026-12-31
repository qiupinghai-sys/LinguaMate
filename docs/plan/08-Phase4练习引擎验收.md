# Phase 4 · 练习引擎验收

2026-12-30 续跑。后端 40 项测试通过，0 失败、0 跳过。前端 vue-tsc 和 Vite 生产构建通过。OpenAPI 的 41 个操作编号唯一，内部引用有效。

## 如何复核

- [题型契约](../api/06-练习题型契约.md) 定义 12 种训练。已实现的七类书面交互分别为[单选](../ui/phase4/SINGLE.png)、[填空](../ui/phase4/BLANK.png)、[助词](../ui/phase4/PARTICLE.png)、[动词变形](../ui/phase4/CONJUGATE.png)、[句型转换](../ui/phase4/TRANSFORM.png)、[排序](../ui/phase4/ORDER.png)、[看图造句](../ui/phase4/PICTURE.png)。
- [界面回归](../../frontend/tests/phase4.cjs) 用模拟接口逐一检查空答案禁用、输入值、顺序、撤回、重排、替代说明、提交时断网后的本页草稿。
- [后端集成测试](../../backend/src/test/java/com/linguamate/auth/PracticeTest.java) 使用独立 MySQL 测试库，涵盖两题短池、17 题混合池、独立十题测验、缺题拒绝、不同筛选、稳定顺序、重放、换版、旧轮次继续和完成。按用户与课程版本隔离。重发只记一次，重做保留原答与最新答。旧 6 题、10 题可继续回看。
- [判分边界](../../backend/src/test/java/com/linguamate/course/PoolGraderTest.java) 验证半角、假名、标点、促音、长音、助词组合与重复词块。看图表达未命中列举答案时给出参考，不推断独立通过或写入错题。
- [浏览器联调脚本](../../frontend/tests/phase4-live.cjs) 通过真实 Spring Boot 和 MySQL 运行。注册临时账户后，专项首答未判定，重做命中参考，显示[首次与重做结果](../ui/phase4/skill-result.png)。重复点开短练回到原轮次。综合测试答完首题，退出并重新登录，从首页回到第 2 题，完成十题后刷新[结果页](../ui/phase4/exam-result.png)。按知识点展示本轮最近正答数，长期独立通过数由后端按首次判分累计。

## 范围与复跑

本轮只用[测试题库](../../backend/src/test/resources/phase4-pool.json)，其中综合题刻意重复使用相同的目标变形来验证流程。未把测试题发布到手机站，也未给旧题库补造独立测验。第 13 课正式 90 题、媒体、场景和审校留给 Phase 5。本轮未做 iPhone 真机验收。

在仓库根目录准备 Chrome、playwright-core、Java 和本机 MySQL。设置 TEST_DB_USER 与 TEST_DB_PASSWORD，TEST_DB_URL 指向独立 linguamate_test。构建后运行以下命令。联调脚本为每次运行创建 lm_p4_ 随机库，使用临时回环端口；退出时关闭测试服务，保留隔离库和 .local 下的日志。

```powershell
Push-Location backend
.\mvnw.cmd -o package
Pop-Location
npm.cmd --prefix frontend run build
$env:NODE_PATH=(Resolve-Path .local/webtest/node_modules).Path
node frontend/tests/phase4.cjs
node frontend/tests/phase4-live.cjs
```
