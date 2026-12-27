# 教材

在 backend 下打包后运行，先核对数据库配置。工具使用应用数据源，默认启动的 Flyway 仍会执行迁移。仅在受信任的本机使用，历史输出含答案。

```powershell
$jar = (Get-ChildItem target/*.jar | Select-Object -First 1).FullName
java -jar $jar --spring.main.web-application-type=none --spring.profiles.active=dev --catalog.file=../content/n5.json
```

默认只预览教材差异。复核后追加 `--catalog.publish=true` 整包事务发布。查看历史时将 file 参数替换为 `--catalog.history=n5-tai:1`。

scenes 定义场景，lessons 按稳定 code 和递增 version 管理。例句、题目、关联场景按数组顺序从 1 编号。单选 answers 填一个选项 ID，填空填允许答案，造句填参考句。修改教材须提升版本，旧版归档。回退时将历史内容以更高版本重新发布。已有场景不得原地改写。
