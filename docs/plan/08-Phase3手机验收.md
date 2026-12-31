# Phase 3 · 手机端验证

构建通过。使用 [Chrome 回归脚本](../../frontend/tests/phase3.cjs) 和模拟 API 测试生产构建，课程列表取自 starter.json。以下截图不包含真实账户或录音。

| 宽度 | 首页 | 课程 | 第13课 | 语法 | 词卡 | 训练 | 复习 | 个人页 | 写作 | 输入 |
|---|---|---|---|---|---|---|---|---|---|---|
| 320 | [查看](../ui/phase3/320-home.png) | [查看](../ui/phase3/320-map.png) | [查看](../ui/phase3/320-lesson.png) | [查看](../ui/phase3/320-grammar.png) | [查看](../ui/phase3/320-word.png) | [查看](../ui/phase3/320-training.png) | [查看](../ui/phase3/320-review.png) | [查看](../ui/phase3/320-profile.png) | [查看](../ui/phase3/320-write.png) | [查看](../ui/phase3/320-input.png) |
| 375 | [查看](../ui/phase3/375-home.png) | [查看](../ui/phase3/375-map.png) | [查看](../ui/phase3/375-lesson.png) | [查看](../ui/phase3/375-grammar.png) | [查看](../ui/phase3/375-word.png) | [查看](../ui/phase3/375-training.png) | [查看](../ui/phase3/375-review.png) | [查看](../ui/phase3/375-profile.png) | [查看](../ui/phase3/375-write.png) | [查看](../ui/phase3/375-input.png) |
| 390 | [查看](../ui/phase3/390-home.png) | [查看](../ui/phase3/390-map.png) | [查看](../ui/phase3/390-lesson.png) | [查看](../ui/phase3/390-grammar.png) | [查看](../ui/phase3/390-word.png) | [查看](../ui/phase3/390-training.png) | [查看](../ui/phase3/390-review.png) | [查看](../ui/phase3/390-profile.png) | [查看](../ui/phase3/390-write.png) | [查看](../ui/phase3/390-input.png) |
| 430 | [查看](../ui/phase3/430-home.png) | [查看](../ui/phase3/430-map.png) | [查看](../ui/phase3/430-lesson.png) | [查看](../ui/phase3/430-grammar.png) | [查看](../ui/phase3/430-word.png) | [查看](../ui/phase3/430-training.png) | [查看](../ui/phase3/430-review.png) | [查看](../ui/phase3/430-profile.png) | [查看](../ui/phase3/430-write.png) | [查看](../ui/phase3/430-input.png) |
| 1280 | [查看](../ui/phase3/1280-home.png) | [查看](../ui/phase3/1280-map.png) | [查看](../ui/phase3/1280-lesson.png) | [查看](../ui/phase3/1280-grammar.png) | [查看](../ui/phase3/1280-word.png) | [查看](../ui/phase3/1280-training.png) | [查看](../ui/phase3/1280-review.png) | [查看](../ui/phase3/1280-profile.png) | [查看](../ui/phase3/1280-write.png) | [查看](../ui/phase3/1280-input.png) |

- 五种宽度未检测到横向溢出。手机输入时将视口缩短 280 像素并滚动到提交位置，输入区与提交键均可见且可点。模拟[底部 34 像素安全区](../ui/phase3/safe-area.png)时提交键位于导航栏上方。提交断网保留本页草稿。
- [空目录](../ui/phase3/empty.png)、[读取失败](../ui/phase3/error.png)、[账户检查断网](../ui/phase3/offline.png)均可重试。断网恢复返回原单元。首次访问仍需加载网页资源。
- 已验证第一课入口、第 13 课自测及刷新重练、收藏回看、中文显示和无朗读降级。示范内容采用 Phase 1 脚本，当前六道单元自测仅用于引导，综合测试沿用旧轮次。卡片、单元、偏好和收藏按账号保存在浏览器，课程进度与词卡位置区分版本。清空站点数据会清除本机记录。
- 本轮未验证真实 iPhone 输入法、Safari 语音权限及后端联调。后续需在真机试学后再扩展其余课程。

在仓库根目录运行 `npm --prefix frontend run build`。本机已装 Chrome，PowerShell 中将 `$env:NODE_PATH=(Resolve-Path .local/webtest/node_modules).Path` 指向现有 playwright-core 目录，再运行 `node frontend/tests/phase3.cjs`。
