# 应用宝 Android 搜索与 APK 下载接口

## 净包 Android App

原生项目位于 [`app/`](app/)，使用 Kotlin 和 Jetpack Compose，最低支持 Android 11（API 30）。交互原型见 [`ui-design/index.html`](ui-design/index.html)，需求与字段见 [REQUIREMENTS.md](REQUIREMENTS.md) 和 [FIELDS.md](FIELDS.md)。

使用 JDK 17 或 21，安装 Android SDK Platform 35 和 Build-Tools 35.0.0，并设置 `ANDROID_HOME` 或在本地 `local.properties` 中配置 `sdk.dir`：

```bash
./gradlew :app:assembleDebug :app:lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Gradle Wrapper 默认使用华为云镜像，构建依赖优先使用阿里云镜像。App 内的 APK 使用应用宝提供的 CDN 地址。Android 11 及以上通过 `MediaStore.Downloads` 写入 `Download/净包/<应用名称>/`，无需申请广泛存储权限。安装使用 Android 系统确认；下载完成时若 App 在后台，会提示返回 App 发起安装。管理页按单个应用检查版本，已安装应用列表不会上传。

## 接口验证概览

验证日期：2026-12-18。样本来自通过 ADB 连接的 Android 17 手机：`com.tencent.android.qqdownloader`，`versionName=9.3.2`，`versionCode=9322130`。`base.apk` SHA-256：`3795240a2dc4b7caded3366cb5f84c8cb32b09a2672c44c084413e3d89d4a574`。

| 链路 | 结论 | 验证方式 |
| --- | --- | --- |
| Android 原生搜索 | 二进制 JCE，`Search` 命令 ID `4` | DEX 静态分析；手机搜索 `QQ` 返回 QQ、QQ音乐、QQ游戏等 |
| Android 原生下载 | 搜索结果可携带 APK 地址；另有 `GetAppSimpleDetail` 命令 ID `31` 补充应用详情 | DEX 静态分析；手机点击 QQ游戏「下载」后出现系统安装确认，已取消安装 |
| 官网搜索 | `POST https://yybadaccess.3g.qq.com/v2/dc_pcyyb_official`，JSON | 搜索 `微信` 返回 HTTP `200`、`ret=0` |
| 官网热门软件 | 同一 JSON 接口，场景 `game_list`、布局 `yybn_popapp_morelist` | 返回 20 个软件，与官网「流行榜」数据卡一致 |
| 官网下载 | 按包名打开分享详情页，从 `window.systemData.appDetail.apkUrl` 取地址，再向 CDN 发起 `GET` | 微信样本的 HTTPS CDN 返回 `206` 和 APK 文件头 |
| 升级判断 | 比较同包名的本机与候选 APK 的 `longVersionCode` | 真机微信与 CDN 样本均为 `3240`；快手极速版 `12170 → 12190` 有新版本 |

## Android 客户端：原生搜索

`classes4.dex` 的 `com.tencent.nucleus.search.AppSearchResultEngine` 构建 `SearchRequest`，通过 `BaseModuleEngine.send(request, (byte) 1, "209")` 提交。`"209"` 是这个调用传入的字符串；实际协议命令 ID 由 `ProtocolPackage.getCmdId()` 根据 JCE 类名查 `JceCmd`，`Search` 对应 `4`。

以下是从 `classes2.dex` 中两个 JCE 类的 `writeTo()` 提取的主要字段。Tag 是 JCE 字段编号。

| 结构 | 字段（Tag） |
| --- | --- |
| `SearchRequest` | `keyword` (0)、`contextData` (1)、`pageSize` (2，搜索引擎设置为 `10`)、`searchScene` (3)、`searchId` (4)、`searchSrc` (5)、`startIndex` (6)、`searchResultType` (22)、`searchTraceId` (24)、`extInfo` (25) |
| `SearchResponse` | `ret` (0)、`contextData` (1)、`cardList` (2)、`hasNext` (5)、`searchId` (6)、`searchList` (9)、`startIndex` (10)、`total` (11)、`desc` (12)、`searchTraceId` (24) |

搜索引擎保存响应的 `contextData`、`searchId`，构建后续请求时会带上这两项；`extInfo` 中还可见 `page_index`。搜索结果包含不同类型的卡片。至少一种卡片通过 `PhotonCardInfo.mapStructInfo["app_model"]` 携带序列化的 `AppSimpleDetail`。

### 传输层

`BaseModuleEngine` 把 JCE 请求交给 `ProtocolFlexManager`。客户端代码包含长连接，以及使用 `ProtocolPackage.encodePkgReqBySo()` 封装数据的 HTTP POST 传输分支（`Content-Type: application/octet-stream`）。`YybServerAddressManager` 配置了 `mayybnew.3g.qq.com` 和 `mayybquic.3g.qq.com` 等域名，`KeepAliveManager` 还配置了 `mayybkconnnew.3g.qq.com`。TQUIC 分支的请求构造器设置为 `POST /`、HTTPS、端口 `443`。这些是静态可见的传输选项；未采集原生会话数据，因此没有确认本次手机搜索选用的主机、传输分支或完整报文。APK 中的 `m.yyb.qq.com/access/v3/` 也出现在其他 JSON 调用中，尚无证据表明它承载上述 `Search` 命令。

## Android 客户端：原生下载

1. `AppRelatedDataProcesser.transferAppSimpleDetail2Model()` 将 `AppSimpleDetail` 的 `appId`、`apkId`、`packageName`、`versionCode`、`versionName`、`fileSize`、`apkMd5`、`signatureMd5` 映射到 `SimpleAppModel`。`apkDownUrl` 由 `getApkUrlList()` 提取候选 URL，写入 `mApkUrlList`。
2. `apkDownUrl` 是 `ApkDownUrl` 列表；每项可包含 `urlList`、`type`、`newType`、`hostMap`。增量包另有 `diffApkUrl`、`diffApkMd5`、`diffFileSize`，不能直接作为完整 APK 使用。
3. `GetSimpleAppInfoEngine` 和 `GetBatchAppInfoEngine` 还使用 `GetAppSimpleDetailRequest`（JCE 命令 `31`）。请求是 `appReqList`（`AppDetailParam` 列表，Tag 0）、`extra`（Tag 1）、`clientPatchCaps`（Tag 2）；`GetAppSimpleDetailResponse` 返回 `ret`（Tag 0）和 `appSimpleDetailList`（Tag 1）。静态分析确认这条详情链路存在，未确认点击下载按钮时是否另发该请求，也未取得此次 QQ游戏下载实际使用的 CDN URL。

## 官网搜索：可复现的 JSON 请求

下面的请求参数参考 [ObtainX 的应用宝搜索实现](https://github.com/bikram-agarwal/ObtainX/commit/681566889d5f6c79ff0c26deef57326aa59e1e92)。示例使用本地新生成的 `guid`；实测未发送 Cookie 或账号凭据。该 URL 是官网前端使用的接口，未找到面向第三方的稳定性承诺。

```bash
python3 - <<'PY' | curl -fsS --max-time 20 \
  -H 'Content-Type: application/json' --data-binary @- \
  'https://yybadaccess.3g.qq.com/v2/dc_pcyyb_official'
import json
import uuid

print(json.dumps({
    'head': {
        'cmd': 'dc_pcyyb_official',
        'authInfo': {'businessId': 'AuthName'},
        'deviceInfo': {'platformType': 2, 'platform': 1},
        'userInfo': {'guid': str(uuid.uuid4())},
        'expSceneIds': '',
        'hostAppInfo': {'scene': 'search_result'},
    },
    'body': {
        'bid': 'yybhome', 'offset': 0, 'size': 10, 'preview': False,
        'listS': {'region': {'repStr': ['CN']}, 'keyword': {'repStr': ['微信']}},
        'layout': 'yybn_search_result_list',
    },
}, ensure_ascii=False))
PY
```

检查 `ret == 0`，在 `data.components[]` 找到 `cardId == "yybn_search_result_list"`，读取 `data.itemData[]`。请求包含 `offset` 和 `size`；本次验证了 `offset=0`，未验证后续页行为。

| 字段 | 用途 |
| --- | --- |
| `pkg_name`、`app_id`、`name`、`developer` | 包名、应用宝 ID、名称、开发者 |
| `version_name`、`apk_size`、`md_5` | 版本名、文件字节数、文件摘要；样本中 `apk_size` 为字符串 |
| `download_url`、`apk_url` | 文件候选地址；本次微信 Android 条目用 `download_url`，Windows 条目的 `apk_url` 则是 `.exe`，不能只凭字段名识别 APK |

本次 `微信` 返回 3 项，其中 Android 微信是 `com.tencent.mm`，`app_id="10910"`、`version_name="8.0.81"`、`apk_size="296719379"`、`md_5="8B4EA33030A2DC7B51AAAFB98D7EE343"`。旧入口 `https://sj.qq.com/myapp/searchAjax.htm?kw=微信` 本次返回 HTTP `567` 和 HTML，没有取得 JSON。

## 官网热门软件：流行榜

已从 [应用宝官网「流行榜」](https://sj.qq.com/popular-app-list) 的 `__NEXT_DATA__` 取得卡片配置，并独立重放 JSON 请求。使用上面的搜索示例，保留 `head` 中的 `cmd`、`authInfo`、本地生成的 `guid` 和 `expSceneIds`，把 `head.deviceInfo` 改为 `{"platformType":1,"platform":3}`、`head.hostAppInfo` 改为 `{"scene":"game_list"}`，整个 `body` 替换为：

```json
{
  "bid": "yybhome",
  "offset": 0,
  "size": 10,
  "preview": false,
  "layout": "yybn_popapp_morelist"
}
```

请求 `POST https://yybadaccess.3g.qq.com/v2/dc_pcyyb_official`，`Content-Type: application/json`。实测 HTTP `200`、`ret=0`。在 `data.components[]` 找到 `cardId == "yybn_popapp_morelist"`，取 `data.itemData[]`，保留接口返回的顺序。首项为元宝、红果免费短剧、DeepSeek 等，共 20 项；外层 `data.size=10`、`data.total=1` 不代表应用项数，`offset=10` 返回空卡片列表。无需按这两个值推算应用分页。

榜单项与搜索共用 `pkg_name`、`app_id`、`name`、`icon`、`developer`、`version_name`、`apk_size` 等字段；本次 20 项的 `download_url` 和 `apk_url` 均为空。点击下载时，按包名请求分享详情页；已验证榜单前三项的分享详情都提供 APK 地址。实测为流行榜增加 `listI.offset`，并按官网请求尝试 `exposed_appids`，仍返回相同的 20 项。

首页滚过流行榜后，自动加载官网 `/mobileapp` 的「更多热门软件」（`scene=app_center_v2`、`sort_by=hot`、`layout=YYB_HOME_APP_LIBRARY_LIST`）。这里 `listI.size=4` 表示每页 4 个分类组，`listI.offset` 按 `0、4、8…` 递增，并同步增加 `listI.page_index`。续页时用 `listS.exclude_pkgs` 传入首页已经展示的应用包名，客户端再按包名去重。续页失败可重试，返回无新增应用时停止加载。

## 官网下载：分享详情与 CDN

```text
GET https://a.app.qq.com/o/simple.jsp?pkgname=com.tencent.mm
```

响应是 HTML。定位 `window.systemData=`，用 JSON 解码器从赋值处读取第一个完整对象，无需执行页面脚本。只读取其中的 `appDetail`，所需字段为 `packageName`、`versionName`、`apkUrl`、`apkUrl64`、`fileSize.bytes`、`apkMd5`。样本的 `apkUrl` 和 `apkUrl64` 指向相同文件；`versionCode` 和 `apkId` 都返回字符串 `"0"`，不能用作 APK 实际版本号或文件 ID。

微信样本的详情页提供 `imtt.dd.qq.com` URL；该 URL 原样经 HTTP 测试成功，同一地址改用 HTTPS 也成功。下面只下载文件前 16 字节：

```bash
curl -fsSL --max-time 15 --max-filesize 8192 --range 0-15 \
  -D apk-range.headers -o apk-range.bin \
  'https://imtt.dd.qq.com/sjy.00022/sjy.00004/16891/apk/8B4EA33030A2DC7B51AAAFB98D7EE343.apk?fsname=com.tencent.mm_8.0.81.apk'
```

实测 `206 Partial Content`，`Content-Type: application/vnd.android.package-archive`，`Content-Range: bytes 0-15/296719379`，文件头为 `50 4b 03 04`。同一应用在官网搜索中返回的 `imtt2.dd.qq.com` URL（分别尝试 HTTP 和 HTTPS）则返回 `200 text/html`，不能作为 APK 保存。下载时应以实际响应为准；续传应核对 `206` 和 `Content-Range` 的起点，整包下载后应核对大小、摘要、包名及 APK 签名。上面的 Range 验证未下载或校验微信整包。

## 判断是否有可升级版本

**判断条件：候选 APK 的包名相同，且 `remoteLongVersionCode > installedLongVersionCode`。** 相同或更小都不提示升级；远端版本号未知则显示「无法确认」。`versionName` 仅用于展示，文件 MD5 不同或更新时间更晚也不能证明版本更高。Android 侧可用 `PackageManager.getPackageInfo()` 读取已安装包，用 `getPackageArchiveInfo()` 读取已下载的 APK，再通过 `PackageInfo.getLongVersionCode()`（或 AndroidX `PackageInfoCompat.getLongVersionCode()`）取得用于比较的值。版本更高只是升级候选条件，安装还要由系统验证签名兼容性及设备兼容性。参见 [Android 版本号说明](https://developer.android.com/studio/publish/versioning)。

### 从应用宝取得候选版本号

1. **官网响应实测**：搜索、流行榜以及详情卡 `yybn_game_basic_info`（`scene=game_detail`）的样本只有 `version_name`，未返回 `version_code`；分享详情样本的 `versionCode` 为 `"0"`。这些响应不能直接用于数值比较。
2. **CDN Range，已验证**：按包名获取分享详情的 APK URL，取 ZIP 尾部定位中央目录，再读取 `AndroidManifest.xml` 对应 ZIP 条目和条目数据，解析二进制 Manifest 中的 `package`、`android:versionCode`、`android:versionCodeMajor`（缺省为 0）和 `android:versionName`。`longVersionCode` 由高 32 位 `versionCodeMajor` 和低 32 位 `versionCode` 组成。要求 CDN 返回 `206`，校验每段的 `Content-Range`、总长度和条目 CRC；分次读取应确保各段属于同一文件版本（如使用同一个强 `ETag` 作 `If-Range`，且响应仍为 `206`）。部分读取可判断版本，不能验证整个 APK 或签名。遇到不支持 Range、ZIP 格式无法解析或文件版本不一致，可在用户下载后解析整包确认；此前保留「无法确认」。
3. **Android 原生更新协议，静态确认**：JCE `GetAppUpdate`（命令 `8`）和 `GetAppUpdateLight`（命令 `2110`）使用 `appInfoForUpdateList`，其 `AppInfoForUpdate` 含 `packageName`、`versionCode` 等本机应用字段，响应 `appUpdateInfoList` 的 `AppUpdateInfo` 含候选 `packageName`、`versionCode`、`versionName` 和 APK 信息。未重放原生请求；这条路径会发送待检查的本机应用信息，与官网按包名取远端 APK、在本机比较的方案有区别。

### 真机对照

用 `adb shell dumpsys package <包名>` 读取本机版本号，用分享详情页给出的同包名 APK 执行 Range 解析，全程未安装升级包。

| 应用 | 本机 `versionCode` | CDN Manifest `versionCode` | 结论 |
| --- | ---: | ---: | --- |
| 微信 `com.tencent.mm` | 3240 | 3240（`8.0.81`） | 无更新 |
| 快手极速版 `com.kuaishou.nebula` | 12170 | 12190（`14.11.30.12190`） | 有较新版本 |

微信实际读取约 2.30 MB（整包 296.72 MB），快手极速版约 2.03 MB（整包 114.31 MB）。中央目录大小随 APK 而变；可按包名和文件摘要在本地缓存已解析出的版本号，避免每次扫描都重复读取同一 APK。
