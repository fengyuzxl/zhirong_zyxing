# AI 能力中心与智能财务助手

## 启用真实模型

1. 在 DeepSeek 平台创建 API 密钥。
2. 打开仓库根目录的 `.env`，在文件末尾加入：

```properties
DEEPSEEK_ENABLED=true
DEEPSEEK_API_KEY=你的项目密钥
DEEPSEEK_MODEL=deepseek-chat
DEEPSEEK_TIMEOUT_SECONDS=45
DEEPSEEK_TEMPERATURE=0.2
```

3. 保存后重启后端。该文件被 `.gitignore` 排除，密钥不会进入代码库；不要把密钥填入前端 `.env` 或发送到聊天中。

## 使用入口

登录后打开“AI 能力中心”。所有用户可使用财务问答、报表解读和融资助手；管理员还可录入知识文本、查看模型调用审计并复核高风险输出。

## 安全边界

助手只接收后端提供的本企业汇总数据和检索到的知识库片段。回答附带引用；支付、融资审批、授信、放款等高风险问题会进入人工复核，助手不会更改业务数据、规则评分或审批状态。
