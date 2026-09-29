# 智能番剧库 (Smart Anime Library)

把「在 mikan 上找番 → 用 qBittorrent 下载 → 用 PotPlayer 看」这条手动流程收进一个本地 Web 工具，
并让 AI 参与其中的判断与操作。

```
mikanani.me 找资源  →  qBittorrent 下载  →  PotPlayer 播放
       ↑___________ AI 参与 ___________↑
```

## 它能做什么

| 能力 | 说明 |
|---|---|
| 资源发现 | 关键词搜 mikan，返回结构化候选列表（字幕组 / 集数 / 语言 / 分辨率 / 体积 / 发布时间） |
| AI 智能筛选 | 说一句「要简体 1080p，优先喵萌字幕组」，自动转成筛选器上的条件 |
| 一键下载 | 选中的资源提交给 qBittorrent，跟踪进度，完成后自动登记到剧集 |
| 番剧库管理 | 按番剧组织剧集，记录观看状态与播放进度 |
| 选集播放 | 点集数 → 后端拉起 PotPlayer 播放对应文件，支持续播定位 |
| 自动追番 | RSS 订阅番剧，定时拉取新集，按分辨率 / 语言偏好自动下载 |
| AI 助手 | 对话式操作：找番、下番、播放、查库存（SSE 流式 + 函数调用） |

## 技术栈

| 层 | 选型 |
|---|---|
| 前端 | Vue 3 + TypeScript + Vite 6 + Pinia + Vue Router 4 + Axios（**不依赖任何 UI 组件库**，样式全部手写） |
| 后端 | Spring Boot 3.4.5 + Java 17 + MyBatis-Plus 3.5.7 + Jsoup |
| AI | Spring AI 1.0.0（OpenAI 兼容协议）→ DeepSeek `deepseek-flash` |
| 数据库 | MySQL 8.0 |
| 缓存 | Redis（会话记忆 / 搜索结果缓存 / 资源字典） |
| 构建 | Maven、npm |

> **Spring Boot 不能降到 3.2.x。** `spring-ai-starter-model-openai:1.0.0` 是按 Spring Boot 3.4.5 编译的，
> 降级能在编译期通过，但启动期会在自动配置层抛 `NoSuchMethodError`。

## 目录结构

```
Anime Library Manager/
├── backend/                    Spring Boot 后端
│   └── src/main/java/com/smartanime/
│       ├── client/             mikan / qBittorrent / Bangumi / PotPlayer 对接
│       ├── ai/                 Spring AI 助手、工具、筛选解析
│       ├── service/            业务逻辑
│       ├── controller/         REST 接口
│       └── config/             配置绑定
├── frontend/                   Vue 3 前端
│   └── src/
│       ├── views/              7 个页面
│       ├── components/         按页面分组的组件
│       ├── api/                接口封装（含离线演示数据）
│       └── styles/             设计令牌
├── sql/schema.sql              建表脚本
├── docs/01-技术规格.md         接口契约与外部系统对接要点
└── README.md
```

## 环境要求

| 依赖 | 版本 | 说明 |
|---|---|---|
| JDK | 17+ | 后端 |
| Maven | 3.8+ | 后端构建 |
| Node.js | 18+ | 前端 |
| MySQL | 8.0+ | 业务数据 |
| Redis | 5+ | 会话与缓存。没起不会导致后端启动失败（连接是懒建立的），但 AI 对话记忆与缓存会报错 |
| qBittorrent | 4.4+ | 需要开启 WebUI |
| PotPlayer | — | Windows；非 Windows 平台播放功能不可用 |

## 快速开始

### 1. 建库建表

Windows 上双击 `sql/init-db.bat` 即可（会自动找 MySQL 客户端、提示输入密码、最后列出建好的表）。
或者命令行：

```bash
mysql -u root -p < sql/schema.sql
```

脚本已包含 `CREATE DATABASE smart_anime`，账号有权限的话直接执行就行。

> **注意：schema.sql 是「初始化」脚本，不是「升级」脚本。**
> 每张表前都有 `DROP TABLE IF EXISTS`，执行它会先删表再重建 —— **已有的番剧、观看记录、下载任务会全部清空**。
>
> - 第一次装，库是空的 → 直接跑。
> - 已经有数据了 → 别跑。比如本次新增的 `subscription.subgroup_name` 列，应该这样单独补：
>
>   ```sql
>   ALTER TABLE subscription ADD COLUMN subgroup_name VARCHAR(191) DEFAULT NULL
>         COMMENT '字幕组名称' AFTER subgroup_id;
>   ```

不需要示例数据（那部「葬送的芙莉莲」）的话，把 `schema.sql` 末尾的 `INSERT` 段删掉即可。

### 2. 配置后端

```bash
cd backend/src/main/resources
cp application-local.yml.example application-local.yml
```

然后编辑 `application-local.yml`，把这几项换成你自己的：

```yaml
spring:
  datasource:
    password: 你的MySQL密码
  ai:
    openai:
      api-key: sk-你的DeepSeek密钥      # https://platform.deepseek.com 申请
app:
  qbittorrent:
    url: http://127.0.0.1:8081         # 不能用 8080，那是后端自己的端口，见下方「会踩的坑」
    username: admin
    password: 你的qBittorrent密码
    save-path: D:/Anime                # 下载保存目录
  player:
    potplayer-path: ""                 # 留空自动探测
```

`application-local.yml` 已在 `.gitignore` 中，不会被提交。**不要把密钥写进 `application.yml`。**

### 3. 启动后端

```bash
cd backend
mvn spring-boot:run
```

服务在 `http://localhost:8080`。启动后可以访问 `http://localhost:8080/api/system/health`
确认各依赖的连接状态（MySQL / Redis / qBittorrent / PotPlayer / DeepSeek / mikan / Bangumi）。

### 4. 启动前端

```bash
cd frontend
npm install
npm run dev
```

打开 `http://localhost:5173`。开发服务器会把 `/api` 代理到 `localhost:8080`。

### 5. （可选）先看看界面长什么样

前端内置了离线演示模式：**当后端完全连不上（网络错误）时，会自动切到内置演示数据并给出提示**，
不需要 MySQL / Redis / 后端就能浏览全部页面与交互。

如果后端是通的、只是某个接口报错，演示模式不会被触发 —— 假数据只在「后端根本没起」时兜底，
避免把真实的失败伪装成正常结果。

## 页面

| 页面 | 路由 | 内容 |
|---|---|---|
| 番剧库 | `/` | 统计卡片 + 海报墙，支持关键词搜索、状态筛选、排序 |
| 发现资源 | `/discover` | 搜索框 + 筛选器（分辨率 / 语言 / 字幕组 / 排序）+ AI 筛选面板 |
| 番剧详情 | `/anime/:id` | 封面与元数据 + 集数网格（未下载 / 下载中 / 可播放 / 已看） |
| 下载管理 | `/downloads` | 实时进度、速度、ETA；下完但没归到番剧的会单独列在「未归类」并可直接归类 |
| 订阅追番 | `/subscriptions` | 订阅规则列表与新建表单 |
| AI 助手 | `/chat` | 流式对话，工具调用可视化 |
| 设置 | `/settings` | 各依赖连接状态与配置回显（密钥打码） |

## 外部系统对接：几个会踩的坑

完整版见 [`docs/01-技术规格.md`](docs/01-技术规格.md) 第 5 节，这里只挑最容易卡住的：

**qBittorrent 的 WebUI 端口不能填 8080。** 后端自己就占了 8080，而 qBittorrent 的 WebUI
默认端口**恰好也是 8080**——两边填一样，请求会打到后端自己身上，你会看到
`No static resource api/v2/auth/login.`，看起来特别像账号密码错，其实完全不是那回事。
所以约定：**WebUI 用 8081，后端保持 8080**。

先在 qBittorrent 里开启 WebUI 并改端口（**qBittorrent 5.x 默认没有开**）：

1. 菜单 `工具 → 选项 → Web UI`（部分版本叫「Web 用户界面」）
2. 勾选「Web 用户界面(远程控制)」
3. 把**端口**从 8080 改成 `8081`
4. 设置**用户名和密码**，记下来填进 `application-local.yml`
5. 确定后，浏览器打开 `http://127.0.0.1:8081` 能出现登录页，就说明起好了

新版 qBittorrent 首次启动会生成一个临时随机密码，只在它自己的日志/控制台里显示一次；
按上面第 4 步自己设一个更省事。若你勾了「对本地主机上的客户端跳过身份验证」，
则从本机连接时密码随便填都能通。

**qBittorrent 返回 403。** WebUI 要求每个请求带 `Referer`，且值必须与请求地址**同域同端口**。
所以 `app.qbittorrent.url` 必须和你浏览器里访问 WebUI 的地址完全一致，包括端口。
另外登录失败也返回 HTTP 200，只能看响应体是 `Ok.` 还是 `Fails.`。

**mikan 主站被墙。** `mikanani.me` 在部分地区不通，代码会自动降级到 `mikanime.tv`（可在配置里改）。
两个域名的 RSS 命名空间 URI 不同，所以解析按元素名匹配、不按命名空间。

**Bangumi 连不上。** `api.bgm.tv` 和封面 CDN 都是海外服务，国内直连会超时。
它被设计成**可选且允许失败**：调用失败只记日志，自动降级用 mikan 自带元数据，不影响下载与播放。
有代理的话在 `app.bangumi.proxy` 填上。

**mikan 拿不到日文名、简介、总集数。** 这三项页面本身就没有，只能靠 Bangumi 补 —— 也就是说
Bangumi 不通时它们是空的，属于预期行为。

**PotPlayer 的命令行开关，不被识别的会被拼进文件名。** PotPlayer 解析命令行不是标准 argv，
而是「把认得的开关摘掉，剩下的整体当作要打开的文件」。所以只要有一个它不认识的开关，
这个开关就会和文件路径拼在一起，播放器于是去打开一个并不存在的文件，报「无法找到该文件 /
该文件不存在或被锁定」（还会连带「渲染 Pin 失败」），让人误以为是路径写错或文件被占用。
`/title=` 已经这样被实证过一次，已从实现里去掉；`/sub=` 尚未实测。**要往这条命令行上加开关，
先手工验一次** —— 这个故障在后端完全看不出来：文件确实存在、进程正常拉起、日志干净、接口 200。

**PotPlayer 路径探测。** 依次尝试：配置项 → 注册表 `HKCU\Software\DAUM\PotPlayer64` → 默认安装路径。
非默认安装位置就在 `app.player.potplayer-path` 里显式写上。

## 接口契约

以 [`docs/01-技术规格.md`](docs/01-技术规格.md) 第 4 节为准。响应用统一封装：

```json
{ "code": 0, "message": "ok", "data": {} }
```

**HTTP 状态码恒为 200**，业务成败看 `code` 是否为 0（参数校验失败也是 200 + 非 0 业务码）。
这一点前后端都依赖，改动需要同步。

AI 相关共 4 个端点：`POST /api/ai/chat`（SSE 流式对话）、`POST /api/ai/filter`（一句话转筛选条件）、
`GET|DELETE /api/ai/history/{conversationId}`。

## 测试

```bash
cd backend
mvn test        # 73 个用例，不需要 MySQL / Redis / DeepSeek，离线可跑
```

这些测试不碰数据库，因此拿到任何一台机器上都能验证：

| 测试 | 守着什么 |
|---|---|
| `SpringAiWiringTest` | Spring AI 能否真的装配出 `ChatModel` Bean（防止版本错配在启动期才炸） |
| `AiControllerFilterTest` | `POST /api/ai/filter` 的路径与响应字段名（前端按 key 取值） |
| `FilterTextParserTest` | AI 不可用时的规则兜底与结果归一化（包括不丢掉用户说出口的字幕组） |
| `SystemConfigDTOTest` | `/api/system/config` 的分组结构与 kebab-case 键名 |
| `HealthDTOTest` | `/api/system/health` 的 `items` 形状与 `state` 语义 |
| `SubscriptionDTOTest` | `/api/subscriptions` 的 `animeTitle` / `subgroupName` 等显示字段 |
| `PlayStatusDTOTest` | `/api/play/status` 用 `available` 而不是 `success` |
| `ImportResultDTOTest` | sync / classify 的返回字段名与类型（尤其不能把集数叫成 `imported`） |
| `ScheduledAnnotationTest` | 全部 `@Scheduled` 的合法性（cron 不能配 `initialDelay`，否则应用直接起不来） |
| `QBittorrentLoginMessageTest` | 登录失败时提示的方向（地址填错时绝不能报成「账号密码不对」） |
| `DownloadImportMessageTest` | 入库提示的方向（一集没登记时，文案不能让人以为入库成功了） |
| `SubgroupMatchTest` | 字幕组匹配的方向（「喵萌」要能筛到「喵萌奶茶屋」，但单个字不能命中一切） |
| `ResourceSearchSubgroupTest` | 字幕组匹配真的接在搜索链路上（把 `filter()` 改回精确相等，这个用例就会红） |

前八个守的是同一类问题：**字段名对不上不会抛错**。前端按 key 取值，
取不到就是空白、兜底文案或错误结论（比如播放器明明装好了却显示「未检测到」），
接口 200、日志干净、页面看起来也正常 —— 只有测试能把它们拦下来。

`ImportResultDTOTest` 是这个坑最新的一例，也最典型：`api/download.ts` 曾声明 sync 返回
`{ imported: number; message: string }`，而后端返回的是整个任务对象 —— 因为这份类型是照着
前端演示数据写的，真后端从没这么答过。更要命的是 `DownloadTaskDTO` 里已经有一个 boolean 的
`imported`（是否已入库），集数若也叫 `imported` 就成了同名不同义，所以新契约叫 `importedEpisodes`，
测试里专门断言了 `imported` 这个键不存在。

后五个守的是另一类：**结论本身就是错的**。`@Scheduled` 写错不是悄悄失效，而是启动即崩
（普通单元测试不加载完整上下文，测不到）；登录报错指错方向则会让人去改根本没问题的地方；
入库提示说谎更隐蔽 —— 任务没关联番剧时后端一集都没写，页面却报「已同步到剧集表」；
字幕组按精确相等去筛同样会给出一个错误的结论：「这个字幕组没做这部番」，而真相只是
用户说的是简称。它们的共同点是「构建绿、测试绿、但东西不能用」，所以各留了一个守卫。

其中最后一个还多守一层。匹配规则算得对，不等于它被用上了 —— `SubgroupMatchTest` 测的是
`subgroupMatches` 这个静态方法，而规则是埋在 `search()` 内部的一串流式调用里的，光测静态方法
验不出它有没有被调用。`ResourceSearchSubgroupTest` 用假的 mikan 客户端把整个 `search()` 跑一遍，
把「接没接上」也钉住。**写完可以自己验一次它守不守得住**：把 `filter()` 里那一行换回
`subgroup.equalsIgnoreCase(item.getSubgroup())`，这个用例会红；换回去再绿，才说明它真的在看着那行代码。

前端类型检查：

```bash
cd frontend
npm run typecheck
```

## AI 出错时会怎样

这一层刻意做了降级，不是「AI 挂了功能就没了」：

- **筛选解析**（`/api/ai/filter`）出错时，后端改用规则解析，并在返回的 `explain` 里注明
  「已用规则解析」。接口本身不会因为模型出错而失败。
- **用户说出口的字幕组条件不会被丢掉。** 模型报的名字对不上候选字幕组时，只要这个名字确实
  出现在用户原话里，就照样带下去，由资源搜索做包含匹配——说「喵萌」能筛到「喵萌奶茶屋」，
  联合出品的「喵萌奶茶屋&LoliHouse」也算。只有模型凭空编的名字（候选里没有、原话里也没有）
  才被丢弃。真一条都筛不到时，页面显示 0 条并列出这个关键词下实际存在的字幕组，
  而不是让人对着空白猜自己是不是写错了。
- **模型返回的等价写法会被归一**，例如 `1080P` → `1080p`、`简中` → `简体`、`按体积最大` → `size`。
- **后端整体连不上时**，前端再用本地规则兜底一次，保证筛选面板仍然可用。

## 已知限制

- PotPlayer 播放依赖 Windows 与本机进程拉起，其他平台只能浏览与管理。
- Bangumi 元数据在没有代理的网络下不可用（会静默降级）。
- 订阅追番按 6 小时轮询，不是实时推送。
- 未做登录鉴权：**这是给本机单人使用的工具，不要直接暴露到公网。**

## 安全提醒

如果你曾经在聊天、Issue 或任何可能被记录的地方贴过 DeepSeek API Key，
建议去 [platform.deepseek.com](https://platform.deepseek.com) 把它吊销并重新生成一个。
本仓库里没有写入真实密钥，配置文件只从环境变量或 `application-local.yml` 读。
