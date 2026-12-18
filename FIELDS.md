# Android 软件管理 App 字段清单

依据 [需求](REQUIREMENTS.md) 和 [应用宝接口分析](README.md) 整理。下文使用统一字段名，表中保留应用宝原字段名，便于接入时核对。官网字段已用搜索、详情和流行榜样本核对；原生 JCE 字段来自 APK 静态分析。首页热门读取 `yybn_popapp_morelist` 卡片的 `data.itemData[]`，使用表中官网搜索列的同名字段，按接口顺序展示；榜单没有可用下载地址时按包名查询分享详情。

## 应用列表与详情

首页和搜索结果共用列表模型：`packageName` 用于打开详情和关联本地应用；列表展示应用名称、图标、版本名和包大小（有值时），并提供下载入口。详情复用这些字段，再按可用数据展示简介、开发者、截图等，不读取评论。

| 统一字段 | 类型 | 官网搜索 `itemData[]` | 官网分享详情 `appDetail` | 用途 |
| --- | --- | --- | --- | --- |
| `packageName` | 字符串，必需 | `pkg_name` | `packageName` | Android 包名，用于关联列表、详情、APK 和本机应用 |
| `appId` | 字符串，可空 | `app_id` | `appId` | 应用宝应用 ID，保留其字符串形式 |
| `appName` | 字符串，必需 | `name` | `appName` | 界面展示、下载子目录命名 |
| `iconUrl` | 字符串，可空 | `icon` | `iconUrl` | 应用图标 |
| `versionName` | 字符串，可空 | `version_name` | `versionName` | 展示版本；不用于比较版本先后 |
| `apkSizeBytes` | 64 位整数，可空 | `apk_size` | `fileSize.bytes` | 文件大小，单位字节；从响应的数字字符串转换 |
| `developer` | 字符串，可空 | `developer` | `developer` | 开发者 |
| `operator` | 字符串，可空 | `operator` | — | 运营者 |
| `description` | 字符串，可空 | `editor_intro` | `editorIntro` | 应用简介 |
| `screenshotUrls` | 字符串列表，可空 | `audited_snapshots`（样本为空，非空格式待确认） | `snapshots` | 应用截图 |
| `categoryName` | 字符串，可空 | `cate_name_new` | — | 分类名称 |
| `score` | 数值，可空 | `average_rating` | `rating.averageRating` | 应用评分 |
| `downloadCount` | 64 位整数，可空 | — | `downCount.bytes` | 下载次数；该字段名中的 `bytes` 在这里表示计数 |
| `updatedAt` | 时间，可空 | `update_time`（Unix 秒） | — | 应用更新时间 |
| `privacyPolicyUrl` | 字符串，可空 | `privacy_agreement` | — | 应用自身的隐私政策链接 |
| `icpNumber` | 字符串，可空 | — | `icpNumber` | 应用备案号 |

`—` 表示尚无可用映射。搜索按 `keyword` 请求，已知分页参数为 `offset` / `size`，仅验证首屏；`ret` 用于判断业务请求是否成功。搜索结果可能混有 Windows 条目（样本中 `apk_url` 指向 `.exe`），不能仅凭字段名或详情链接认定为 Android APK。

## APK 信息与版本核对

| 统一字段 | 类型 | 应用宝来源 / 用途 |
| --- | --- | --- |
| `downloadUrls` | 字符串列表 | 分享详情 `apkUrl`、`apkUrl64`；搜索 `download_url` 可作候选，须核对返回内容；JCE `AppSimpleDetail.apkDownUrl[].urlList` 为原生候选 |
| `apkMd5` | 字符串，可空 | 搜索 `md_5`、分享详情 `apkMd5`、JCE `AppSimpleDetail.apkMd5`；核对对应 APK 的文件摘要 |
| `signatureMd5` | 字符串，可空 | 分享详情 `signatureMd5`、JCE `AppSimpleDetail.signatureMd5`；用于核对签名信息，与 APK 文件摘要分别记录 |
| `versionCode` | 64 位整数，可空 | 从 APK Manifest（整包或 CDN Range）读取 `longVersionCode`；原生 JCE 另提供 `AppSimpleDetail.versionCode` 或 `AppUpdateInfo.versionCode`；升级时与本机 `installedVersionCode` 比较 |
| `apkId` | 字符串，可空 | JCE `AppSimpleDetail.apkId`，用于区分应用宝内部 APK 记录；可选用 |

`packageName`、`versionName`、`apkSizeBytes` 沿用上表。下载 URL、大小与摘要须来自同一个包版本，避免把搜索返回的摘要和另一版本详情页的 URL 混用。分享详情样本的 `versionCode` 和 `apkId` 均为 `"0"`，按未知处理；可通过 CDN Range 读取 Manifest 并与 `installedVersionCode` 比较，无需下载整包。只在包名一致且候选版本号更高时提示有更新；无法读取时保留未知。下载完的 APK 可从 Android 包解析接口读取包名、版本号和签名。原生接口中的增量包字段与完整 APK 字段分别处理。验证结果见 [升级判断](README.md#判断是否有可升级版本)。

## 本机已安装应用

从 Android 系统包管理接口按需读取，`packageName` 与应用宝条目关联。升级和卸载结果以系统状态为准。

| 字段 | 类型 | 用途 |
| --- | --- | --- |
| `packageName` | 字符串 | 关联应用与发起卸载 |
| `installedAppName`、`installedIcon` | 字符串、图标资源 | 管理页展示本机应用名称和图标 |
| `installedVersionName` | 字符串，可空 | 展示已安装版本 |
| `installedVersionCode` | 64 位整数 | 与可信的远端或 APK `versionCode` 比较，判断是否有更高版本 |

## 本地 APK 记录与设置

下列是持久化需求对应的逻辑字段，可用本地文件或数据库存储。应用宝列表和本机已安装应用可按需读取，不要求持久化副本。

| 字段 | 类型 | 用途 |
| --- | --- | --- |
| `downloadId` | 字符串 | 标识一次本地下载，区分同一应用的多个版本或文件 |
| `packageName`、`appName` | 字符串 | 识别应用，生成按应用命名的目录，关联安装结果 |
| `versionName`、`versionCode` | 字符串、64 位整数，可空 | 记录已下载 APK 的版本；实际解析后可补全 |
| `fileUri` | 字符串，可空 | 公共目录中 APK 的 URI 或文件路径，用于安装和清理；文件尚未创建时可空 |
| `apkSizeBytes`、`apkMd5` | 64 位整数、字符串，可空 | 预期文件大小及摘要，用于下载校验 |
| `downloadStatus` | 枚举 | 待下载、下载中、已完成、失败或已取消 |
| `downloadedBytes` | 64 位整数 | 已下载字节数，用于展示进度 |
| `downloadCompletedAt` | 时间，可空 | 下载完成时写入；按天保留从该时刻计算 |
| `installStatus` | 枚举 | 未发起、等待系统结果、已成功、失败或已取消 |
| `retentionPolicy` | 枚举设置 | `afterInstall`、`days7`、`days15`、`days30`（默认）、`never` |

按天清理可由 `downloadCompletedAt` 和保留设置计算，无需额外保存到期时间。`afterInstall` 只处理系统确认安装成功的文件；`never` 不触发自动清理。启动时检查目录访问和安装授权，权限状态以 Android 当前状态为准。软件名称、描述和启动免责协议正文作为静态文案，启动展示协议不要求存储用户记录。
