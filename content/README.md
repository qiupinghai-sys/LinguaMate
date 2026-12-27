# 教材

## 造句批改

造句题保留教材格式中的 `gradingMode: "AI"` 以兼容已发布版本。提交时由后端本地判分，忽略空白、全半角差异和常见句末标点。新增题目时把可接受的表达列入 `answers`，第一条用作参考答案。现有三题还会匹配 `SentenceRules` 中的句型变体。未匹配的答案会计入错题，学习者可以重做。

后端配置 `AI_API_KEY` 并重启后，造句反馈区提供“获取 AI 建议”。仅点击后才会向服务商发送题目、评分要求、参考答案和本次作答。建议不修改本地成绩，每人每天最多请求 20 次，按东京日期计算。

## 导入教材

在 backend 下打包后运行，先核对数据库配置。工具使用应用数据源，默认启动的 Flyway 仍会执行迁移。仅在受信任的本机使用，历史输出含答案。

```powershell
$jar = (Get-ChildItem target/*.jar | Select-Object -First 1).FullName
java -jar $jar --spring.main.web-application-type=none --spring.profiles.active=dev --catalog.file=../content/n5.json
```

默认只预览教材差异。复核后追加 `--catalog.publish=true` 整包事务发布。查看历史时将 file 参数替换为 `--catalog.history=n5-tai:1`。

scenes 定义场景，lessons 按稳定 code 和递增 version 管理。例句、题目、关联场景按数组顺序从 1 编号。单选 answers 填一个选项 ID，填空填允许答案，造句填参考句。修改教材须提升版本，旧版归档。回退时将历史内容以更高版本重新发布。已有场景不得原地改写。
