# 小哈向量存储与检索（xiaoha-vector-store-search）

基于 Spring AI 的向量存储与检索示例：文档解析（txt / json / markdown / html / pdf / word / ppt）→ 写入 Redis 向量库 → 语义检索 → RAG 问答，另带 SearXNG 联网搜索增强。

## 本地配置与密钥管理

**仓库里不存放任何 API Key。**

- `application.yaml`（入库）只写 `${ENV_VAR}` 占位符，不含任何真实凭证。
- `src/main/resources/application-local.yaml`（**不入库**，已被 `.gitignore` 忽略）存放真实 Key。
- `src/main/resources/application-local.yaml.example`（入库）是本地配置的模板。

### 方式一：本地文件（推荐）

```bash
cp src/main/resources/application-local.yaml.example src/main/resources/application-local.yaml
# 把占位符换成自己的 Key
```

### 方式二：环境变量（不落盘）

```bash
export DASHSCOPE_API_KEY=...   # 阿里云百炼，向量模型 embedding
export MINIMAX_API_KEY=...     # MiniMax，对话模型
export MINIMAX_BASE_URL=...    # 可选，默认 https://api.minimaxi.com/anthropic
export MINIMAX_MODEL=...       # 可选，默认 MiniMax-M3
```

### 优先级

环境变量 > 本地文件。完整优先级链（从高到低）：

| 配置项 | 优先级 |
| --- | --- |
| 百炼 API Key | `SPRING_AI_OPENAI_API_KEY` → `DASHSCOPE_API_KEY` → `application-local.yaml` 里的默认 Key → 空（启动即报错） |
| MiniMax API Key | `SPRING_AI_ANTHROPIC_API_KEY` → `MINIMAX_API_KEY` → `application-local.yaml` 里的默认 Key → 空（启动即报错） |

本地文件里的 Key 故意写成 `${DASHSCOPE_API_KEY:默认Key}` 而不是裸值：
Spring Boot 里 profile 专属文件（`application-local.yaml`）的优先级**高于**默认文件（`application.yaml`），
裸值会把 `application.yaml` 里的环境变量占位符盖掉；写成 `${环境变量:默认Key}` 才能让环境变量真正生效。

> 配置刻意不读 `ANTHROPIC_AUTH_TOKEN` / `ANTHROPIC_BASE_URL` —— 那是 Claude Code 自己用的环境变量，
> 复用它会把「Anthropic 的 Key + MiniMax 的地址」这种错配带进来，报错还很难查。

### 防呆：提交前自动拦截

仓库带了 pre-commit 钩子，扫描暂存区里**新增的行**，发现疑似 Key 就拒绝提交。
每个开发者本地启用一次即可：

```bash
git config core.hooksPath .githooks
```

> Key 一旦提交过，即使后来删掉也还留在 git 历史里 —— 只能作废该 Key 并重写历史。
> 所以正确做法是：**先配好 `.gitignore`，再填 Key**。

## 启动

```bash
mvn spring-boot:run
```

启动后：

- Swagger UI：http://localhost:8090/swagger-ui.html
- OpenAPI JSON：http://localhost:8090/v3/api-docs

依赖的外部服务（地址见 `application.yaml`）：Redis（向量库）、SearXNG（联网搜索）。

## 接口一览

| 分组 | 说明 |
| --- | --- |
| 文档读取 `/read` | 把 txt / json / markdown / html / pdf / word / ppt 解析成 Document |
| 向量检索 `/vector` | 语义检索 Redis 向量库，支持按来源格式过滤 |
| RAG 问答 `/rag` | 先检索向量库再让大模型基于资料作答，流式 / 非流式 |
| 联网搜索 `/network` | 调用 SearXNG 聚合引擎，获取各大搜索引擎去重后的结果 |
