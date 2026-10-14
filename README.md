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
| 选集播放 | 点集数 → 按这一集的默认方式播（浏览器播放页，或后端拉起 PotPlayer），支持续播定位 |
| 默认播放方式 | 番剧库页头一键切换：自动（按字幕判断）/ 始终浏览器 / 始终 PotPlayer。选择存在数据库里，重启后仍然生效 |
| 自动追番 | RSS 订阅番剧，定时拉取新集，按分辨率 / 语言偏好自动下载 |
| AI 助手 | 对话式操作：找番、下番、播放、查库存、把未归类合集归类入库（SSE 流式 + 函数调用）；删除不直接执行，要你在卡片上点确认 |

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
> - 已经有数据了 → 别跑。比如本次新增的 `app_setting` 表与 `subscription.subgroup_name` 列，应该这样单独补：
>
>   ```sql
>   CREATE TABLE IF NOT EXISTS `app_setting` (
>     `setting_key`   VARCHAR(64)  NOT NULL COMMENT '键名',
>     `setting_value` VARCHAR(255) DEFAULT NULL COMMENT '值',
>     `updated_at`    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后修改时间',
>     PRIMARY KEY (`setting_key`)
>   ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='单行键值配置表';
>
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
  mikan:
    proxy: ""                          # 用 Clash 访问 mikan 时必须填，如 http://127.0.0.1:7890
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

侧栏「下载管理」的角标和下载页的进度是同一份数据。它**不会**在后台一直轮询：应用启动时只查一次
（把角标填上），之后只有「你正开着下载页」或者「确实有任务在下载」时才每 3 秒刷新一次，
全部下完自动停。空闲时后端一条查询都收不到 —— 毕竟那个接口每次都要全表查一遍任务表、
再问一遍 qBittorrent，让它在你没看的时候每隔 3 秒跑一趟，纯属白烧。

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

**qBittorrent 删不掉也不报错。** 它对不认识的 hash 是**直接忽略并返回 200**，所以「删掉了」和
「它压根没动」在返回码上完全一样。下载页的删除因此不看那个返回码，而是删完回查一次、
确认任务真的从 qBittorrent 消失了才算成功；确认不了就如实报失败并保留这条记录，让你能重试。
qBittorrent 长期连不上时（卸载了、换机器了），删除会一直失败、记录会一直挂在页面上，
所以确认弹窗里还有一个弱化的「只从列表移除」：它只清掉这里的记录，**不碰 qBittorrent**，
磁盘上的文件也原样保留。它和「删除」是两个分开的端点，不会被当作删除失败时的自动降级。

**qBittorrent 的删除参数必须放在请求体里，不能拼在 URL 后面。** WebUI 文档说「GET、POST 都行」
是真的，但它只在 GET/HEAD 时读 URL 上的参数，**POST 只读请求体** —— 参数拼在 URL 上会被整个忽略，
回你一句 `HTTP 400 Missing required parameters: hashes, deleteFiles`。这条在 2026-10-04 真踩了一次：
页面报「删除失败，qBittorrent 返回 HTTP 400」，任务却好端端地还在。现在删除走
POST + `application/x-www-form-urlencoded` 请求体，`deleteFiles` 即使传 `false` 也显式发出去
（它是必填项，少发一样 400）。顺带把 qBittorrent 返回的响应体也带进了错误信息里 ——
那句 400 的原文其实早就把缺了什么说清楚了，是旧代码把它丢掉，才让排查绕了远路。

**mikan 主站被墙。** `mikanani.me` 在部分地区不通，代码会自动降级到 `mikanime.tv`（可在配置里改）。
两个域名的 RSS 命名空间 URI 不同，所以解析按元素名匹配、不按命名空间。

**mikan 的域名可能被 DNS 污染，而且表现为「证书错误」，不是「连不上」。** 有的网络会把
`mikanime.tv` 解析到一批与该站无关的 IP，其中一个出示的是自签名证书（SAN 只有
`localhost` / `127.0.0.1`），请求它会被 302 到别的站点去。这时后端报的是 TLS 握手失败
（`PKIX path building failed`），**这跟 mikan 没有关系**：同一个域名改用加密 DNS（DoH）
去问，拿到的才是 Cloudflare 的真实地址，直连过去是 200 和完整的 RSS。浏览器多半开着
「安全 DNS」，绕过了被污染的解析器，所以会出现「浏览器能打开、程序就是不行」这种反差。

自己确认一下：`nslookup mikanime.tv` 和 `nslookup mikanime.tv 223.5.5.5` 两次结果不一致，
就说明本机 DNS 被污染了。对策是给系统开启「安全 DNS / DoH」，或者让后端自己走代理（见下一条）。
**千万不要用关闭证书校验来绕** —— 那样确实不报错了，但中间人劫持会变成静默生效，
你根本不知道拿到手的还是不是 mikan 的数据。

**「浏览器能打开 mikan、后端却说连不上」——多半是 Clash 的系统代理没被 Java 用上。**
开着 Clash for Windows 的「系统代理」时，**浏览器会走它，Java 默认不走**。于是浏览器一路畅通，
后端却直连、走本机那台被污染的解析器，拿到一批与该站无关的 IP，表现成 TLS 握手失败或连接超时。
这跟代码没关系，也**没法用浏览器验证**：浏览器能打开完全推不出后端也能。

对策是在 `application-local.yml` 里给 mikan 填上代理地址：

```yaml
app:
  mikan:
    proxy: http://127.0.0.1:7890   # Clash 的 mixed 端口；留空则直连
```

7890 是 Clash for Windows 的 mixed 端口（同端口同时支持 HTTP 和 SOCKS）。本项目一律按
**HTTP 代理**使用，所以若你只开了 SOCKS 端口，请改填 mixed 端口。**只写 `127.0.0.1`
不写端口时按 7890 补全**；代理值写坏了不会让应用起不来，只会记一条 WARN 并退回直连 ——
配置错误不该表现为「连门都打不开」。

走代理还有一层好处：DNS 不再由本机解析。发给代理的是域名本身（`CONNECT mikanime.tv:443`），
解析发生在代理那一端，被污染的解析器根本不参与。`app.bangumi.proxy` 用同一份规则和同一段代码，
两边行为一致。

改完重启后端，启动日志里会出现 `HttpClients : mikan 走代理：127.0.0.1:7890` ——
看到这一行才说明配置真的生效了。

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
mvn test        # 110 个用例，不需要 MySQL / Redis / DeepSeek，离线可跑
```

这些测试不碰数据库，因此拿到任何一台机器上都能验证：

| 测试 | 守着什么 |
|---|---|
| `SpringAiWiringTest` | Spring AI 能否真的装配出 `ChatModel` Bean（防止版本错配在启动期才炸） |
| `AiControllerFilterTest` | `POST /api/ai/filter` 的路径与响应字段名（前端按 key 取值） |
| `FilterTextParserTest` | AI 不可用时的规则兜底与结果归一化（包括不丢掉用户说出口的字幕组） |
| `SystemConfigDTOTest` | `/api/system/config` 的分组结构与 kebab-case 键名 |
| `SystemConfigEchoTest` | 回显的值真的从配置里读出来了（少写一行 `setProxy`，那一格就永远空白） |
| `HealthDTOTest` | `/api/system/health` 的 `items` 形状与 `state` 语义 |
| `SubscriptionDTOTest` | `/api/subscriptions` 的 `animeTitle` / `subgroupName` 等显示字段 |
| `PlayStatusDTOTest` | `/api/play/status` 用 `available` 而不是 `success` |
| `ImportResultDTOTest` | sync / classify 的返回字段名与类型（尤其不能把集数叫成 `imported`） |
| `ScheduledAnnotationTest` | 全部 `@Scheduled` 的合法性（cron 不能配 `initialDelay`，否则应用直接起不来） |
| `BeanConstructorWiringTest` | 每个 bean 都有 Spring 挑得出来的构造函数（多个构造函数又没标 `@Autowired`，应用同样起不来） |
| `QBittorrentLoginMessageTest` | 登录失败时提示的方向（地址填错时绝不能报成「账号密码不对」） |
| `QBittorrentDeleteRequestTest` | 删除的参数真的发在了请求体里（拼在 URL 上 qBittorrent 会看不见，只回一个 HTTP 400） |
| `DownloadImportMessageTest` | 入库提示的方向（一集没登记时，文案不能让人以为入库成功了） |
| `SubgroupMatchTest` | 字幕组匹配的方向（「喵萌」要能筛到「喵萌奶茶屋」，但单个字不能命中一切） |
| `ResourceSearchSubgroupTest` | 字幕组匹配真的接在搜索链路上（把 `filter()` 改回精确相等，这个用例就会红） |
| `DownloadDeleteTest` | 删除的结论方向（qBittorrent 没删成功时，绝不能报成「已删除」） |
| `MikanCertFailureMessageTest` | 证书失败时的提示方向（是 DNS 被污染/中间人，不是「mikan 请求异常」） |
| `HttpClientsTest` | 代理真的接进 Mikan / Bangumi 了，以及缺端口按 7890、写错退回直连（不是只写了个没人调的解析函数） |

前九个守的是同一类问题：**接口 200，前端拿到的却是空白**。前端按 key 取值，
取不到就是空白、兜底文案或错误结论（比如播放器明明装好了却显示「未检测到」），
日志干净、页面看起来也正常 —— 只有测试能把它们拦下来。

两条路都会走到这个结果。多数是**键名对不上**；`SystemConfigEchoTest` 是另一种：
键名全对，后端却压根没把值填进去（`SystemService` 里漏写一行 `mikan.setProxy`），
于是设置页上那一格永远是空的 —— 而那一格恰好就是「代理配上了没有」唯一的可视化确认。

`ImportResultDTOTest` 是这个坑最新的一例，也最典型：`api/download.ts` 曾声明 sync 返回
`{ imported: number; message: string }`，而后端返回的是整个任务对象 —— 因为这份类型是照着
前端演示数据写的，真后端从没这么答过。更要命的是 `DownloadTaskDTO` 里已经有一个 boolean 的
`imported`（是否已入库），集数若也叫 `imported` 就成了同名不同义，所以新契约叫 `importedEpisodes`，
测试里专门断言了 `imported` 这个键不存在。

后十个守的是另一类：**结论本身就是错的**。`@Scheduled` 写错不是悄悄失效，而是启动即崩
（普通单元测试不加载完整上下文，测不到）；`BeanConstructorWiringTest` 守的是同一件事的另一面 ——
给一个 bean 多加一个构造函数、却没标 `@Autowired`，Spring 就会转去找无参构造函数、
报 `No default constructor found` 并中止启动，而编译、测试、类型检查全是绿的
（`MikanClient` 加「给测试注入假 HttpClient」的构造函数时真踩了一次）；
登录报错指错方向则会让人去改根本没问题的地方；
入库提示说谎更隐蔽 —— 任务没关联番剧时后端一集都没写，页面却报「已同步到剧集表」；
字幕组按精确相等去筛同样会给出一个错误的结论：「这个字幕组没做这部番」，而真相只是
用户说的是简称。删除这一条最典型：qBittorrent 遇到不认识的 hash 会**直接忽略并返回 200**，
于是「接口说删了」和「它压根没动」在返回码上长得一模一样，后端把异常一吞就报成了成功，
用户看到的是任务从页面上消失、qBittorrent 里却好端端地还在。
`QBittorrentDeleteRequestTest` 守的是同一个接口的另一半：删除请求把参数发错了地方 ——
拼在 URL 上，而 qBittorrent 对 POST 只读请求体，于是它一个参数都没收到、回一句 HTTP 400。
请求本身构造得完全正确、编译测试全绿，只是东西没送到。
mikan 那条则是把本机的网络问题说成了「mikan 请求异常」，让人去查一个根本没坏的东西。
代理那一项最安静：配置写了、解析函数也真读了它，可只要接线漏一步（客户端构造时压根没把代理
传进去），后端照常启动、照常直连，日志干净得像什么都没发生。
它们的共同点是「构建绿、测试绿、但东西不能用」，所以各留了一个守卫。

其中 `ResourceSearchSubgroupTest` 还多守一层。匹配规则算得对，不等于它被用上了 —— `SubgroupMatchTest`
测的是 `subgroupMatches` 这个静态方法，而规则是埋在 `search()` 内部的一串流式调用里的，光测静态方法
验不出它有没有被调用。`ResourceSearchSubgroupTest` 用假的 mikan 客户端把整个 `search()` 跑一遍，
把「接没接上」也钉住。**写完可以自己验一次它守不守得住**：把 `filter()` 里那一行换回
`subgroup.equalsIgnoreCase(item.getSubgroup())`，这个用例会红；换回去再绿，才说明它真的在看着那行代码。
`MikanCertFailureMessageTest` 也用同样的办法，给 `MikanClient` 塞一个假的 `HttpClient` 让它抛证书错误，
把「提示有没有真的经过搜索链路传出去」钉住。
`BeanConstructorWiringTest` 同样验过一次：把 `MikanClient` 构造函数上的 `@Autowired` 去掉，
它会立刻红，并指名道姓说出是哪个类、有几个构造函数。
`HttpClientsTest` 也逐条验过：让 `MikanClient` 假装读了代理却传空串，
`mikanClientActuallyUsesTheProxy` 单独变红；把默认端口 7890 改成 8080，
`portLessProxyFallsBackToTheClashDefault` 单独变红；两次都只杀掉对应的那一条，改回来即恢复。
`SystemConfigEchoTest` 同样验过：删掉 `SystemService` 里那行 `mikan.setProxy`，它立刻红。
`QBittorrentDeleteRequestTest` 是先跑红再修的：旧代码（参数拼在 URL 上）下先写的 7 条里红了 5 条，
改完才全绿。三处改动又各单独验了一次 —— 把 `ensureSuccess` 里接响应体的那截去掉，
只有 `failureMessageCarriesTheResponseBody` 红；把「带 body 却没声明 Content-Type 就早失败」
那段判断拿掉，只有 `bodyWithoutContentTypeFailsFast` 红；两次都只杀掉对应的那一条。

这个假 qBittorrent 是照**真实规则**造的，不是照我以为的样子：`GET`/`HEAD` 只认 URL 上的参数，
其余方法只认请求体，而请求体还得声明 `form-urlencoded`。正因为它会像真货那样把 URL 上的参数
视而不见，旧代码打上去才会复现出那个 400 —— 桩子若偷懒把两处合并着读，这个 bug 就永远测不出来。

守着同一批代码的测试自己也可能在说谎。写 `DownloadDeleteTest` 时踩到两个坑，都记在那个类的注释里：
`BaseMapper` 有两个 `deleteById` 重载，而 `any()` 是泛型的，`verify(mapper, never()).deleteById(any())`
会静默选中实体那个重载 —— 检查的是一个根本不会被调用的方法，**永远不会失败**；
另外把「剧集标 MISSING」的桩数据打成空列表时，`verify(episodes, never()).updateRaw(...)` 遍历空集合
自然也什么都不会调，同样永远不响。
**这两个都是靠变异验证才发现的**：把被守的代码改回错误写法，看测试到底有没有变红。不会红的测试等于没有。

还有一类更隐蔽的：**断言写得太宽，连错误答案一起放过**。`MikanCertFailureMessageTest` 里除了
「证书失败要说成 DNS 污染」，还专门有一条反向用例，守「普通超时**不能**也说成 DNS 污染」——
主域名被墙导致的超时是这个项目里早已处理的常态，把它的提示也改成「DNS 被污染」，
只是换个方向说假话而已。写这条的时候验证过：把所有失败都套上证书那套说辞，它确实会红。

前端类型检查：

```bash
cd frontend
npm run typecheck
```

前端还有一条行为守卫，守的是「**AI 的回复会边流边显示在界面上**」：

```bash
cd frontend
npm run test:frontend
```

它需要这件事被守住，是因为出问题的样子太有欺骗性：接口 200、后端日志干净、store 里回复和
工具步骤一条不差，**界面上却一直空白**，手动刷新整页才看得到。`vue-tsc` 对此完全无感 ——
类型全对，界面全空。原因是 `stores/chat.ts` 把回复对象以**裸对象**的形式 push 进
`ref([])` 数组后，又一直直接改这个裸对象：模板读到的是响应式代理，改的是原始对象，
绕过了 `set` 拦截器，Vue 一次更新通知都收不到。（刷新之所以「有效」，是因为加载历史走的是
`messages.value = [...]` 整个数组替换，会重新挂载。）

`scripts/check-chat-streaming.mjs` 用 esbuild 打包**仓库里那份真的 store**、只把网络那层
换成按剧本喂事件的假实现，再用 Vue 的 `createRenderer` 渲染一遍，断言：中途出现过
「只有第一段增量」的样子（证明是逐段渲染而不是最后一次性补上）、一轮结束后界面上的文字
就是完整回复、工具步骤从「进行中」翻到「完成」且**文案跟着翻**（不能做完了还一直写着
「正在搜索 mikan 资源」）、结束后光标落下、出错时错误文案会显示出来。
**这个守卫是变异验过的**：把它改回裸对象，7 条断言全红，失败详情打出来的正是用户看到的
那个现象（助手那条永远停在「等待」占位上）。

> 它只用到 `node_modules` 里的 esbuild（vite 的依赖，装过就有）。如果你的 `node_modules`
> 是在另一个平台上装的（比如在 Linux 上跑 Windows 装的包），原生二进制换平台跑不了，
> 用 `ESBUILD_MODULE=/path/to/该平台的/esbuild/lib/main.js` 指一份本平台的即可。
> 在 Windows 上直接跑不用管这个变量。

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

助手可以直接走完「未归类 → 归类」：找出下完但没归属的合集 → 从种子名认出是哪部番 →
库里没有就新建（会查重，同名不会建第二部）→ 归类并入库。

删除是唯一的例外：助手**不会**直接删。它只登记一个待确认动作，对话里会出现一张卡片，
你点「确认删除」之后后端才真正执行，而且执行用的是它自己记下来的那份参数 ——
请求里带什么都不作数。同一条确认只能点一次，10 分钟不点就失效。

## 已知限制

- PotPlayer 播放依赖 Windows 与本机进程拉起，其他平台只能浏览与管理。
- Bangumi 元数据在没有代理的网络下不可用（会静默降级）。
- 订阅追番按 6 小时轮询，不是实时推送。
- 未做登录鉴权：**这是给本机单人使用的工具，不要直接暴露到公网。**
- 浏览器播放只认它自己认得的封装与编码：MKV、HEVC 这类多半放不出来，界面会如实说「浏览器打不开这个文件（格式或编码不被支持）」并附上错误码，再问你要不要改用 PotPlayer。浏览器不会告诉我们更具体的原因，所以不要指望这里能指出是封装还是编码的问题。
- 浏览器不渲染外接字幕（ASS 一律不渲染，也不打算转换或烧录）。所以带外接字幕的集默认走 PotPlayer —— 这是默认值，不是限制：番剧库页头可以把它改成「始终浏览器播放」（那时界面会明说这一集的字幕不会显示），详情页也可以按单集手动选另一边。
- 浏览器播放要求后端所在的那台机器能读到文件路径。路径是后端在磁盘上取的，「文件不在磁盘上了」这类报错说明文件被移走或改名了。

## 安全提醒

如果你曾经在聊天、Issue 或任何可能被记录的地方贴过 DeepSeek API Key，
建议去 [platform.deepseek.com](https://platform.deepseek.com) 把它吊销并重新生成一个。
本仓库里没有写入真实密钥，配置文件只从环境变量或 `application-local.yml` 读。
