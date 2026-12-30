# JMComicL（Legacy）

面向老旧 Android 设备的原生漫画阅读客户端，使用 **Kotlin + Java 混合**从零独立重写。  
不含 WebView、React Native、Capacitor 或任何混合框架。

- 项目地址：<https://github.com/WanliuStudio/JMComic-Legacy>
- 开源协议：**CC BY-NC-SA 4.0**（署名-非商业性使用-相同方式共享 4.0 国际，详见 [LICENSE](LICENSE)）
- 软件名称：`JMComicL`
- 包名：`com.jmcomic3.legacy`

## 构建目标与实测环境

| 项目 | 值 |
| --- | --- |
| `minSdkVersion` | **19**（Android 4.4 KitKat） |
| `targetSdkVersion` | **35** |
| `compileSdk` | 36.1 |
| ABI 过滤 | **armeabi-v7a、arm64-v8a**（纯 JVM/Kotlin 实现，不打包 `.so`） |
| 语言 | Kotlin（业务逻辑/UI/数据层） + Java（API 19 兼容底层） |
| 依赖 | AppCompat 1.6.1、Material 1.10.0、RecyclerView 1.3.2、SwipeRefreshLayout 1.1.0、OkHttp 3.12.13（全部支持 minSdk ≤ 19） |

**真机实测**：联发科 **MT6592**，Android 5.1（API 22），1 GB RAM / 16 GB 存储，800×1280 240dpi，**真实测试机（非模拟器）**。  
已在该真机完成安装、启动、线路探测、首页/分类/周必看/搜索/详情/阅读（切图还原、纵向滚动、横向翻页、音量键翻页、章节切换）/设置/关于/下载提示等流程验证，无崩溃、无 OOM。

> 针对 1 GB RAM：自研图片加载器采用两级 LRU（封面 8 MB + 阅读页 16 MB，按堆上限动态收缩）、磁盘缓存上限 80 MB、按 `inSampleSize` 采样解码与 RGB_565 阅读页解码；图片 CDN 不可用时自动在同组图床之间切换。

## 代码组织

```
app/src/main/java/com/jmcomic3/legacy/
├── App.kt                     Application 入口
├── compat/                    Java 兼容层（API 19 底层能力）
│   ├── CryptoBox.java         MD5 / AES-256-ECB 解密
│   ├── HttpTransport.java     OkHttp 3.12 同步传输
│   ├── ScrambleDecoder.java   阅读页切图还原
│   ├── ImageLoader.java       自研图片加载/缓存/图床切换
│   └── HtmlCompat.java        HTML 文本兼容处理
├── core/                      Kotlin 协议与状态层
│   ├── ApiClient.kt           接口签名、解密、线路故障转移
│   ├── HostResolver.kt        域名引导与 setting 探测
│   ├── Session.kt / Prefs.kt  会话、线路、阅读进度持久化
│   └── Async.kt               轻量线程池/主线程调度
├── model/                     数据模型与 JSON 解析
└── ui/                        Kotlin 界面层（Activity / Fragment / Adapter / Widget）
```

## 功能范围

- **启动选线**：启动页以胶囊按钮列出全部已知线路并并行探测 `setting` 接口，实时显示「等待检测 / 检测中 / 顺畅 / 不通」；**不会自动选择或自动进入**，由用户点击线路后重新校验并进入主界面，不通则提示并留在当前页，可点击其他线路重试。**不展示任何广告**
- **年龄确认页**：选线成功后强制进入（返回键无效），数据取自 `advertise_all`：顶部欢迎图 `img.splash_top`、`link.exchange_link` 的 3×3 链接宫格（`first_links` + 随机 `second_links` 补足 `show_max`）；必须点击「我保证我已满18岁，确定进入！」后才进入主界面。**不展示轮播广告或 `AD` 广告位**
- **界面风格**：深色主题 + 橙色强调色，封面角标（更新/分类）、点赞与收藏悬浮按钮，贴近 Legacy 客户端的视觉语言；应用图标随项目附带。
- **首页**：推荐轮播分组、最新更新分页、下拉刷新、图源快捷入口
- **分类**：主/子分类、排序、热门标签、分页列表
- **周必看**：期数与类型筛选、连载更新（按星期与类型筛选）
- **搜索**：橙色头部（关键字输入框、类型单选「成人A漫」、模式单选「站内搜索 / 作品 / 作者 / 标签 / 登场人物」对应 `main_tag=0..4`、搜索帮助弹窗）；下方为「热门成人主题」标签、可单条删除的「搜索记录」与「随便看看」；结果页含结果数、排序切换（最新 / 最多观看 / 最多图片 / 最多爱心）与分页网格，支持车号直达
- **详情**：封面与简介、标签/作者/演员/作品、点赞与收藏、相关推荐、分组章节列表、评论与发表评论、下载入口
- **阅读**：切图还原、纵向滚动/横向翻页、页码与进度滑块、音量键翻页、左下橙色闪电按钮打开「切换图源」弹窗（按 `setting.app_shunts` 列出图源 1~4，切换后刷新 `setting` 与章节图片）、底部导航（阅读方向 / 章节 / 评论 / 收藏 / 喜欢）、分享与本地阅读进度记忆；阅读页与图源弹窗均**不展示广告**
- **评论区**：全部/漫画评论/闲聊大厅，深色卡片、点击跳转作品
- **我的**：登录/注册、个人资料、收藏夹与观看历史（需登录）、本地最近阅读、设置、关于与免责声明
- **设置**：手动输入线路切换、图源（shunt）选择、阅读默认方向与音量键翻页、图片缓存清理、站点配置重载

本 Legacy 版本**不包含**视频、小说、游戏、博客等重资源模块，以保证在老旧机型上的体积与流畅度；**全应用不展示任何广告**，不调用 `app_splash`、`app_chapter_top`、`app_thewayhome`、`app_chapter_last`、`app_speed` 等广告位，不接入任何自有广告 SDK，不参与广告分成，不以此获利。原站广告素材、商标及收益均归原权利人所有；本项目按 CC BY-NC-SA 4.0 发布，禁止任何人将本代码用于商业变现或替换接入自有广告。鼓励用户前往官方客户端支持原站。

## ⚠️ 适用设备与注意事项

**如果你的设备在 Android 6.0 及以上并且是 arm-v8a 版本，我们不推荐使用这个项目的软件，因为这个软件本身就是逆向了 JM 的官方接口验证并上架的，而且我们和 OldJM（苹果平台 iOS 6.0 或者以前使用的 JM）一样的性质，也只为老手机或者老平板优化。**

**注意事项：**

**不要去官方频道和公开渠道跳脸！！！！！！**

**不要去官方频道和公开渠道跳脸！！！！！！**

**不要去官方频道和公开渠道跳脸！！！！！！**

**软件有问题不要去找官方！！！**

**软件有问题不要去找官方！！！**

**软件有问题不要去找官方！！！**

**如果软件有问题直接给我提issue！！！**

**如果软件有问题直接给我提issue！！！**

**如果软件有问题直接给我提issue！！！**

## 协议流程（简述）

1. 从远端加密配置拉取可用 API 域名列表，失败时回退内置线路；启动页并行以 `setting` 探测全部线路并展示状态，用户点击线路后以该线路的 `setting` 响应获取图床地址与图源列表。
2. 启动流程：`SplashActivity`（并行探测 `setting`、手动选线，无广告）→ `AgeGateActivity`（`advertise_all` 年龄确认页，仅取欢迎图与九宫格链接，无广告）→ `MainActivity`。
3. 每次请求携带 `Token = md5(timestamp + 内置密钥)`、`Tokenparam = timestamp,version`，登录态附加 `Authorization` 与 `AVS` Cookie；响应 `data` 为 AES-256/ECB 密文，按同一时间戳派生的密钥解密。
4. 阅读页图片按章节号与页文件名计算纵向分块数并还原被轮换的图块。

## 构建

```bash
./gradlew assembleDebug
./gradlew assembleRelease
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

首次启动会探测全部线路并等待你手动选择；若网络环境特殊，可在「设置 → 线路」中手动输入 API 主机地址。

## 分支说明与公告通道

- **`master` 分支**：客户端源代码。**要修改代码、编译或提交 PR，请 clone `master` 分支**：
  ```bash
  git clone -b master https://github.com/WanliuStudio/JMComic-Legacy.git
  ```
- **`announcement` 分支**：独立的公告分支（orphan 分支，不含源代码），只保存一份 `announcements.json`。发布公告只往该分支提交，因此**公告提交不会混进 `master` 的源代码历史**，也不需要任何自建服务器。

### 如何发布公告

在 `announcement` 分支编辑 `announcements.json`，在 `announcements` 数组头部按时间倒序追加一条，然后提交并 push 到 `origin announcement`。客户端启动后从 GitHub Raw 拉取：

```
https://raw.githubusercontent.com/WanliuStudio/JMComic-Legacy/announcement/announcements.json
```

客户端按 `id` 去重，仅展示未读且版本匹配的公告；断网时使用本地缓存，不阻塞启动。若所在网络直连 GitHub HTTPS 不通，客户端会依次回退到公开 jsDelivr CDN 读取同一仓库分支的同一文件（不依赖任何自建服务器；CDN 缓存可能导致新公告有短暂延迟）。

| 字段 | 说明 |
| --- | --- |
| `id` | 唯一标识，客户端靠它避免重复弹窗，必填 |
| `title` | 公告标题 |
| `content` | 公告正文（纯文本，支持换行） |
| `url` / `urlLabel` | 可选跳转链接及按钮文字 |
| `minVersionCode` / `maxVersionCode` | 生效版本号范围，`maxVersionCode = 0` 表示无上限 |
| `mandatory` | `true` 时以不可关闭弹窗强制展示；日常公告建议 `false`，只显示首页顶部横幅 |
| `publishedAt` | 发布日期，仅作记录 |

历史公告会保留在 `announcements.json` 与 Git 历史中，客户端只读取最近 20 条，不会重复打扰用户；如需给文件瘦身，可将旧条目移入同分支的 `archive.json`，客户端不读取归档文件。

## 致谢

接口行为与协议流程参考自 GitHub 项目：

- **<https://github.com/wenxig/jmcomic-source-code>**

本工程为**独立重写**，未复制该仓库的源码文件、资源、包名或类名；其分析对象与相关平台的商标、版权、数据等权利均归原权利人所有。  
应用启动图标与部分界面矢量图标由项目所有者提供（取自工作区 `icons` 目录），仅用于本项目。

## 免责声明

1. 本应用为**第三方开源客户端**，与任何漫画平台、版权方均无隶属、授权或合作关系。
2. 本应用**不存储、不制作、不分发**任何漫画内容，所有内容均由第三方网络接口提供；相关作品的版权归原作者及合法权利人所有。
3. 参考原软件为一个**闭源网络漫画软件**，内容可能包含成人向信息；使用者须自行确认已年满 **18 周岁**，并遵守所在国家或地区的法律法规，年龄分级与内容合规性由使用者自行判断与承担。
4. 本项目仅供**个人学习、技术研究与交流**使用，严禁用于任何商业用途或违法用途。采用 **CC BY-NC-SA 4.0**（署名-非商业性使用-相同方式共享）的目的即在于明确禁止商业使用；未经许可用于商业目的可能产生严重的法律风险。
5. 使用者通过直接或间接方式使用本代码或本应用所产生的一切法律风险、账户风险、设备风险及任何直接或间接损失，均由使用者自行承担，开发者不承担任何明示或暗示的保证与责任。
6. 若权利人认为本项目侵犯其合法权益，请通过 GitHub Issue 联系，核实后将及时处理下架。
