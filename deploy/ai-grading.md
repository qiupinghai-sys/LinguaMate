# 造句批改

在本机 backend/.env.dev 中设置以下两项，修改后重启后端。生产环境使用服务端环境变量。请勿将密钥写入前端、聊天、日志或版本库。

```dotenv
AI_PROVIDER=openai
AI_API_KEY=
```

| AI_PROVIDER | 模型 | 密钥来源 |
| --- | --- | --- |
| openai（默认） | gpt-5.4-nano | https://platform.openai.com/api-keys |
| deepseek | deepseek-flash | https://platform.deepseek.com/api_keys |
| gemini | gemini-3.5-flash-lite | https://aistudio.google.com/apikey |

请使用与提供商对应的密钥。应用不会自动切换供应商。仅发题干、参考句、评价要求和原答，不发账号资料。原答由用户填写，勿输入个人信息。单选和规则填空本地批改，造句与参考句完全一致时也在本地确认。其他造句缺少密钥、接口异常或无法可靠判断时保留原答并允许重新批改。用户可在课程详情继续该轮。

配置密钥后每人每天按东京时间统计已提交的开放题（包括直接命中参考句的题目），达到 20 题后仅接受直接命中或重试。重试可能产生服务商费用。调用日志保留服务名、模型、耗时及可用的 token 统计，未计算的成本留空。上线前应另外配置供应商费用限制并用脱敏日语样句实测。
