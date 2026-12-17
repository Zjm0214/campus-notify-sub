# 校园信息智能订阅系统（Campus Notify Sub）

面向高校场景的「公告发布 → AI 解析 → 审核 → 精准订阅 → 智能推荐 → 定时推送 → 数据大屏」全链路课程设计项目。

- 后端：Spring Boot 3 + MySQL 8 + Redis + Kafka（可选）+ 定时任务 + RBAC（学生 / 发布员 / 管理员）
- 前端：Vue 3 + Element Plus + ECharts 可视化大屏
- AI 服务：Python 3.10 + FastAPI + TextCNN-ONNX（onnxruntime 推理）+ FAISS-IDMap + PCA / LDA
- 重要度：可解释规则打分（`heuristic-rule`，6 维特征加权，**无人工标注训练**）
- 客户端：PyQt5 + QWebEngineView 桌面审核端，可预览 AI 解析、审核公告、内嵌大屏

---

## 部署前提（务必先看）

1. **必须先执行 `sql/init.sql`**：主配置 `spring.jpa.hibernate.ddl-auto: none`，表结构的唯一真源是 `sql/init.sql`，Hibernate 不再自动建表/改表。MySQL 模式下启动后端前必须先：
   ```bash
   mysql -uroot -p < sql/init.sql
   ```
   没有 MySQL 时请用 dev profile（H2 文件库，由 Hibernate 自动建表）。
2. **演示账号默认不再自动创建**：需要演示数据时设置环境变量 `DEMO_INIT_DATA=true`（`dev` profile 默认开启）；否则启动后没有任何账号，需自行入库。
3. **数据库与 JWT 口令从环境变量读取**：`DB_HOST` / `DB_PORT` / `DB_NAME` / `DB_USERNAME` / `DB_PASSWORD` / `JWT_SECRET`，默认值仅用于本机联调，**生产必须覆盖**（`JWT_SECRET` 至少 32 字节）。
4. **CORS 走白名单**：`app.cors.allowed-origins`（可用环境变量 `APP_CORS_ALLOWED_ORIGINS` 覆盖），禁止 `*`；新增前端域名/IP 需显式加入。
5. **全文检索依赖 MySQL 5.7+ 的 ngram 索引**：`sql/init.sql` 已建 `FULLTEXT KEY ft_notice_text (title, content) WITH PARSER ngram`；老库需手动补该语句，否则后端探测失败后自动降级为 `LIKE` 模糊匹配（结果正确但性能下降）。
6. **AI 服务依赖 `onnxruntime` 与模型文件**：需要 `ai-service-python/models/textcnn.onnx` + `vocab.json`。模型缺失、文件损坏或未安装 `onnxruntime` 时，分类自动回落关键词规则引擎（`/health` 中 `classifier` 显示 `rule-fallback`），系统仍可用。

---

## 一键启动（Windows 推荐）

1. 双击根目录 `start-all.bat`；
2. 脚本先做**前置条件检测**（`sql/init.sql` 是否执行、`DB_*` / `JWT_SECRET` 环境变量、`onnxruntime`、AI 模型文件），只提示不自动导入；
3. 等待弹出的 4 个窗口全部就绪：`Campus-AI`(8000)、`Campus-Backend`(8080)、`Campus-Frontend`(5173)、`Campus-Admin`(审核端)；
4. 浏览器打开 <http://localhost:5173>，使用 `admin / 123456` 登录（需演示数据已开启）。

脚本会先检测端口：已在运行的服务自动跳过，不会重复启动；服务窗口需保持打开，关闭即停止服务。

---

## 一、项目结构

```
campus-notify-sub/
├── backend-springboot/               # Spring Boot 3 后端(8080)
│   ├── pom.xml
│   ├── start-backend.bat             # dev(H2) 快速启动
│   └── src/main/java/com/campus/notify/
│       ├── config/                   # 初始化数据、Jackson、线程池、RestTemplate
│       ├── controller/               # Auth / Notice / Recommend / Push / Stats / AI / Admin
│       ├── dto/                      # 请求对象
│       ├── entity/                   # JPA 实体(11 张表)
│       ├── kafka/                    # 审核通过事件 发布者 / 消费者
│       ├── repository/               # Spring Data JPA(含全文检索查询)
│       ├── scheduler/                # 推送派发 / 截止提醒定时任务
│       ├── security/                 # JWT + RBAC + 登录失败锁定
│       └── service/                  # 公告、订阅、推荐、推送、统计、AI 客户端
│   └── src/main/resources/application.yml     # 所有后端配置集中在此(dev 见 application-dev.yml)
├── frontend-vue/                     # Vue3 前端(5173)
│   ├── src/api/index.js              # 接口封装(仅 Authorization 请求头)
│   ├── src/auth/token.js             # token 存取 + `?token=` 一次性消费
│   ├── src/config/notice.js          # 公告分类统一配置(唯一来源)
│   ├── src/router/index.js           # 路由 + 角色守卫 + embed 模式
│   ├── src/views/                    # 登录、公告、推荐、订阅、审核、大屏等
│   └── vite.config.js                # 代理与端口
├── ai-service-python/                # AI 推理服务(8000)
│   ├── app.py                        # FastAPI 接口
│   ├── config.py                     # 端口/路径集中配置
│   ├── services/                     # 预处理、TextCNN 分类、规则重要度、实体抽取、摘要、FAISS、PCA/LDA、指标
│   ├── train/train.py                # 训练 + ONNX 导出 + 留出集评估 + 5 折 CV
│   ├── train/dataset.csv             # 90 条校园通知小样本数据集
│   └── models/                       # 训练产物(textcnn.onnx / vocab.json / metrics.json)
├── pyqt-admin-client/                # PyQt5 审核客户端
│   ├── main.py                       # 主窗口(列表 / AI 预览 / 内嵌大屏)
│   ├── api_client.py
│   └── config.py                     # 后端/前端地址
├── sql/init.sql                      # 建库建表 + ngram 全文索引 + 标签初始化
├── docs/                             # 部署、接口、测试、报告素材
└── README.md
```

---

## 二、功能范围

### 主线必做（本仓库全部已实现）

| 模块 | 功能 |
|---|---|
| 权限 | JWT 登录，学生 / 发布员 / 管理员三角色 RBAC，登录失败次数限制 |
| 公告 | 创建、编辑、提交审核、通过 / 驳回 / **撤回**、版本留存、收藏 |
| AI 解析 | 文本预处理、TextCNN 分类、规则重要度、截止时间与面向人群抽取、自动摘要 |
| 语义检索 | TF-IDF + SVD 向量 + FAISS 检索，自然语言搜索公告 |
| 重复检测 | 向量相似度识别重复通知（AI 接口 + 前端提示） |
| 订阅 | 标签勾选、**兴趣标签权重（0–5）**、年级 / 专业、自定义筛选表达式 |
| 隐式画像 | 点击、阅读时长、收藏、负反馈埋点 |
| 推荐 | 内容向量相似度 + 协同过滤加权（内容相似度按标签权重放大），输出可解释理由与匹配标签 |
| 推送 | Kafka 异步解耦；截止时间识别后生成 24h / 3h 提醒；免打扰顺延；紧急特权；多条合并；站内 + 邮件 |
| 统计 | 公告趋势、分类分布、推送成功率、操作日志 |
| 可视化 | ECharts 大屏：业务图表 + 混淆矩阵、PR 曲线、PCA/LDA 消融、降维聚类散点 |
| 客户端 | PyQt5 审核端，AI 预览 + 审核 + 内嵌 Vue 大屏（请求头注入 token） |

**兴趣标签权重（订阅个性化）**：订阅记录新增 `tag_weights` 字段，格式 `讲座:5,竞赛:2`，取值 0–5；未出现的标签按 1 计，0 表示该类不生成推送任务。推送侧在原有订阅匹配通过后再由 `pushAllowed` 判断是否生成任务；推荐侧按标签权重放大内容相似度。订阅设置页可逐标签调整权重，推荐卡片会展示权重标签与中文理由。

### 扩展功能（已预留/可加分）
- 推荐理由可视化、标签热度榜
- 邮件真实发送（配置 SMTP 后打开 `app.mail.enabled`）
- 大屏 5 分钟轮询 + 页面可见时才请求 + 2 分钟客户端缓存
- Redis 缓存模型指标与统计结果（不可用时本地缓存兜底）

### 未来展望（不进入主流程）
- YOLO 海报/图片通知识别：拍照上传海报自动抽取公告要素
- CQT 语音播报：截止提醒转为语音播报与无障碍阅读
- 移动端小程序、联邦学习保护隐私画像

---

## 三、账号与端口

| 服务 | 端口 | 说明 |
|---|---|---|
| MySQL | 3306 | 数据库 campus_notify（需先执行 `sql/init.sql`） |
| Redis | 6379 | 可选，不可用时自动降级 |
| Kafka | 9092 | 可选，默认关闭，本地异步降级 |
| 后端 Spring Boot | 8080 | `/api/**` |
| 前端 Vite | 5173 | `http://localhost:5173` |
| AI 服务 FastAPI | 8000 | `/predict` `/search` `/metrics` 等 |

演示账号（密码均为 `123456`，仅在 `DEMO_INIT_DATA=true` / dev profile 时由 `DataInitializer` 创建，共 5 个）：

| 用户名 | 角色 | 姓名 | 年级 / 专业 |
|---|---|---|---|
| student | 学生 | 王小明 | 2023 / 计算机科学与技术 |
| student2 | 学生 | 陈静 | 2022 / 软件工程 |
| student3 | 学生 | 赵磊 | 2024 / 人工智能 |
| publisher | 发布员 | 李老师 | — |
| admin | 管理员 | 系统管理员 | — |

---

## 四、快速启动（详细步骤见 docs/01）

```bash
# 0. 环境变量(Windows PowerShell 示例; 生产必须覆盖默认口令)
$env:DB_HOST="localhost"; $env:DB_NAME="campus_notify"
$env:DB_USERNAME="root";  $env:DB_PASSWORD="******"
$env:JWT_SECRET="<至少32字节的随机串>"
$env:DEMO_INIT_DATA="true"      # 需要演示账号/公告时开启

# 1. 数据库(MySQL 模式必做, ddl-auto=none 不会自动建表)
mysql -uroot -p < sql/init.sql

# 2. AI 服务(新终端)
cd ai-service-python
pip install -r requirements.txt       # 含 onnxruntime, 缺失则分类回落规则引擎
python train/train.py                 # 可选: 重新训练并导出 ONNX + 指标
uvicorn app:app --host 0.0.0.0 --port 8000

# 3. 后端(新终端)
cd backend-springboot
mvnw.cmd spring-boot:run              # MySQL 模式(需已完成第 1 步)
# 没有 MySQL 时改用: start-backend.bat  (dev profile, H2 文件库自动建表)

# 4. 前端(新终端)
cd frontend-vue
npm install
npm run dev

# 5. PyQt 审核端(新终端)
cd pyqt-admin-client
pip install -r requirements.txt
python main.py          # Windows 也可双击 start.bat 自动安装依赖并启动
```

启动后访问：

- 学生端 / 发布员 / 管理员：<http://localhost:5173>
- 可视化大屏：<http://localhost:5173/#/dashboard>
- AI 健康检查：<http://localhost:8000/health>
- 后端健康检查：<http://localhost:8080/api/health>

> 说明：Kafka 默认关闭（`app.kafka.enabled=false`），审核通过后使用本地线程池异步处理，功能与 Kafka 模式一致；安装 Kafka 后改为 `true` 即切换为真实消息队列。Redis 未启动时缓存自动降级，不影响主流程。

---

## 五、接口与运行时行为要点

### 后端

| 变化 | 说明 |
|---|---|
| 撤回 | 新增 `POST /api/notices/{id}/withdraw`：待审核 / 已发布公告退回草稿后即可再次编辑 |
| 推送任务 | `GET /api/push/tasks?limit=200`，`limit` 默认 200、最大 1000 |
| 标签权重 | `GET /api/subscriptions/me/tag-weights` 查询、`PUT /api/subscriptions/me/tag-weights` 更新（请求体 `{"weights":{"讲座":5}}`，只保留用户已勾选标签，数值截断到 0–5）；原有 `PUT /api/subscriptions/me` 也接受 `tagWeights`。均需 `Authorization: Bearer <token>` |
| 异常码 | `BusinessException.code` 映射为 HTTP 状态码：账号密码错误 **400**、登录锁定 **429**、未登录 401、越权 403；前端不再把登录失败统一当 401 处理 |
| 鉴权 | 仅接受 `Authorization: Bearer <token>` 请求头，**不再支持** URL query 中的 token |
| 大屏聚合 | `GET /api/stats/dashboard` 服务端缓存 90 秒；4 个 AI 请求并行发出、单次等待上限 3 秒（`app.stats.ai-timeout-ms`）；AI 不可用时返回 `model.online=false` 与空图 |
| 健康检查 | `GET /api/health` 返回 `status` 与 `aiOnline` |

### AI 服务

- `/health` 返回 `status`、`classifier`、`classifierInfo`（`onnxLoaded` / `modelExists` / `vocabSize` / `labels`）、`importance`、`importanceNature`、`vector`（`engine` / `dim` / 规模）、`dataset`；向量引擎名为 `FAISS-IDMap`（未装 faiss 时为 `numpy-cosine`）。
- `/metrics` 语义：`sampleCount` 是**留出集样本数**（18 条，非全量 90 条），并新增 `split`（`strategy`/`seed`/`trainSize`/`evalSize`/`trainEvalOverlap`）、`evalProtocol`、`metricsSource`、`crossValidation`（5 折均值/标准差/每折分数）、`model`（模型族、集成规模、`maxLen`、训练与增强样本数）。
- `/predict` 返回 `importanceEngine` 与 `importanceNature`，重要度当前为规则打分。

### 前端 / 桌面端

- 大屏轮询 5 分钟，且仅在页面可见时发起请求；切回页面时复用 2 分钟客户端缓存。
- token 只在请求头中携带；兼容旧的 `?token=` 链接时一次性消费并立即从地址栏清除。
- 公告分类统一在 `frontend-vue/src/config/notice.js`。
- 订阅设置页「兴趣标签」下方新增「标签权重」滑杆区块（0–5），随订阅一起保存；推荐卡片对权重大于 1 的标签显示权重标签和中文推荐理由。
- 演示账号快速填写按钮只在开发构建（`import.meta.env.DEV`）出现。
- PyQt 客户端通过 `QWebEngineUrlRequestInterceptor` 注入 `Authorization` 请求头，仅对本系统两个 origin（前端 5173 / 后端 8080）生效；旧版 QtWebEngine 无拦截能力时退回一次性 `?token=` 注入。

---

## 六、算法与实测指标

1. **AI 分类（TextCNN-ONNX）**：字符级 TextCNN（卷积核 2/3/4，各 16 通道），5 个随机种子集成导出为单个 `models/textcnn.onnx`，服务端用 onnxruntime 推理。模型缺失 / 未装 onnxruntime 时自动回落关键词规则（`rule-fallback`），保证系统始终可用。
2. **实测指标（如实披露）**：90 条样本分层留出 72/18（seed 42，训练/评估无重叠），留出集 **accuracy 0.667 / F1 0.646**；5 折交叉验证 **0.622 ± 0.108**。同一留出集上**关键词规则基线为 0.778**——**CNN 在该数据规模下未超过关键词规则**，指标波动主要来自每类仅 3 条验证样本。因此系统保留规则兜底路径，并优先参考交叉验证均值±标准差而非单次留出集分数。
3. **重要度（规则打分，非 MLP）**：6 维可解释特征（长度、是否含截止语义、紧急词、感叹号、数字密度、受众词）加权，接口中 `importanceEngine=heuristic-rule`、`importanceNature` 说明「规则打分、无人工标注训练」。若外部用人工标注数据训练出 `models/importance.onnx` 放入模型目录，服务自动切换为 ONNX 回归（`MLP-ONNX`）。
4. **向量检索**：TF-IDF 字符 n-gram + TruncatedSVD 64 维 + L2 归一化，FAISS `IndexIDMap(IndexFlatIP)` 检索；未安装 FAISS 时自动用 numpy 余弦。
5. **降维与消融**：PCA / LDA 将向量降到二维仅供可视化；消融实验把降维器放进 Pipeline，每折只用训练折拟合（**去掉了原先全量 `fit_transform` 的降维泄漏**），因此数值比旧文档更低：原始向量 **0.43** / PCA **0.32** / LDA **0.30**（分层 3 折 KNN 准确率）。旧版更高的数字源于泄漏，不再使用。
6. **混合推荐**：`score = 0.6 × 加权内容余弦相似度 + 0.4 × User-CF 归一化得分`；内容相似度按「该标签权重 ÷ 用户已选标签平均权重」放大，系数截断在 `[0.5, 1.5]`，权重 0 时归零；未设置权重时系数恒为 1，排序与改动前一致。无行为时用订阅标签 + 热度冷启动；负反馈直接剔除。推荐响应新增 `matchedTag`、`tagWeight`、`baseContentScore`（加权前的内容相似度）。
7. **推送时序**：审核通过事件 → 原有订阅匹配 + `pushAllowed` 标签权重校验（命中标签权重全为 0 则跳过，未设权重或靠筛选表达式命中的行为不变）→ 生成任务 → 定时派发；免打扰时段（支持跨午夜）顺延，紧急公告跳过限制；同一用户到期任务合并为一条站内通知。
8. **标签权重测试**：后端共 **38** 个用例通过，其中新增 `SubscriptionServiceTagWeightTest`（10 例）与 `RecommendServiceTagWeightTest`（3 例），覆盖权重解析与截断、默认值、推送跳过、推荐放大系数及响应字段。

---

## 七、文档索引

- [环境安装与启动](docs/01-环境安装与启动.md)
- [接口文档](docs/02-接口文档.md)
- [测试用例与演示流程](docs/03-测试用例与演示流程.md)
- [课程设计报告素材](docs/04-课程设计报告素材.md)
