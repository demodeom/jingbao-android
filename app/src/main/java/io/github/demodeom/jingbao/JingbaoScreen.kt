package io.github.demodeom.jingbao

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import java.text.DateFormat
import java.util.Date
import java.util.Locale

private val Paper = Color(0xFFF8FAF8)
private val Ink = Color(0xFF17251E)
private val Muted = Color(0xFF506258)
private val Green = Color(0xFF12583E)
private val Mint = Color(0xFFE2F3E9)
private val Lime = Color(0xFFCEF68C)
private val Line = Color(0xFFE1E9E3)
private val DownloadsIcon = ImageVector.Builder(
    name = "Downloads",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
).apply {
    path(
        fill = SolidColor(Color.Transparent),
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.8f,
        strokeLineCap = androidx.compose.ui.graphics.StrokeCap.Round,
        strokeLineJoin = androidx.compose.ui.graphics.StrokeJoin.Round,
    ) {
        moveTo(12f, 3f)
        lineTo(12f, 14f)
        moveTo(8f, 10f)
        lineTo(12f, 14f)
        lineTo(16f, 10f)
        moveTo(4f, 15f)
        lineTo(4f, 20f)
        lineTo(20f, 20f)
        lineTo(20f, 15f)
    }
}.build()
private val CardShape = RoundedCornerShape(20.dp)
private val Theme = lightColorScheme(primary = Green, secondaryContainer = Mint, onSecondaryContainer = Green,
    background = Paper, onBackground = Ink, surface = Color.White, onSurface = Ink,
    onSurfaceVariant = Muted, outlineVariant = Line, surfaceVariant = Mint)

private const val DESCRIPTION = "净包是一款 Android APK 管理工具，用于发现、下载、安装及升级应用。无广告，不收集用户隐私信息，不发送遥测。APK 来自应用宝数据接口。"
private const val AGREEMENT = "净包是独立的学习项目，仅供学习使用，与腾讯应用宝没有官方隶属关系。\n\n应用列表、搜索结果、应用详情和 APK 下载地址来自应用宝数据接口；APK 通过该接口提供的地址获取。应用内容及相关权利归各自权利人所有。\n\n请自行评估所下载应用的适用性。净包不含广告，不收集用户隐私信息，不发送遥测。"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JingbaoScreen(state: ScreenState, records: List<ApkRecord>, retention: Retention, model: JingbaoModel,
    openPermission: () -> Unit, uninstall: (String) -> Unit, requestNotifications: () -> Unit) {
    val snackbar = remember { SnackbarHostState() }
    var about by remember { mutableStateOf(false) }
    var policy by remember { mutableStateOf<Retention?>(null) }
    val nested = state.page == Page.DETAIL || state.page == Page.DOWNLOADS
    BackHandler(nested, model::back)
    LaunchedEffect(state.message) { state.message?.let { snackbar.showSnackbar(it); model.message(null) } }

    MaterialTheme(colorScheme = Theme) {
        Scaffold(containerColor = Paper, snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                TopAppBar(colors = TopAppBarDefaults.topAppBarColors(containerColor = Paper),
                    title = {
                        if (state.page == Page.HOME) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Image(painterResource(R.drawable.ic_jingbao), null, Modifier.size(42.dp))
                            Column { Text("净包", fontWeight = FontWeight.Bold); Text("Android APK 管理", color = Muted, fontSize = 11.sp) }
                        } else Text(when (state.page) {
                            Page.SEARCH -> "搜索"
                            Page.MANAGE -> "应用管理"
                            Page.SETTINGS -> "设置"
                            Page.DETAIL -> "应用详情"
                            Page.DOWNLOADS -> "下载管理"
                            Page.HOME -> "净包"
                        }, fontWeight = FontWeight.Bold)
                    },
                    navigationIcon = { if (nested) IconButton(onClick = model::back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") } },
                    actions = { if (state.page != Page.DOWNLOADS) IconButton(onClick = { model.page(Page.DOWNLOADS) }) {
                        BadgedBox(badge = { if (records.any { it.status in ApkStore.DOWNLOAD_STATUSES || it.status == ApkStatus.READY }) Badge() }) {
                            Icon(DownloadsIcon, "下载管理", tint = Green)
                        }
                    } },
                )
            }, bottomBar = {
                NavigationBar(containerColor = Color(0xFFFCFDFC)) {
                    listOf(Page.HOME to ("首页" to Icons.Default.Home), Page.SEARCH to ("搜索" to Icons.Default.Search),
                        Page.MANAGE to ("管理" to Icons.AutoMirrored.Filled.List), Page.SETTINGS to ("设置" to Icons.Default.Settings)).forEach { (page, item) ->
                        NavigationBarItem(selected = state.tab == page, onClick = { model.page(page) },
                            icon = { Icon(item.second, null) }, label = { Text(item.first) })
                    }
                }
            },
        ) { padding ->
            val download: (StoreApp) -> Unit = { item -> model.download(item); requestNotifications() }
            val homeListState = rememberLazyListState()
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
                key(state.page) {
                    LazyColumn(Modifier.widthIn(max = 680.dp).fillMaxSize(), contentPadding = PaddingValues(16.dp),
                        state = if (state.page == Page.HOME) homeListState else rememberLazyListState(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        when (state.page) {
                            Page.HOME -> {
                                item { SettingRow("搜索应用名称或包名", "", Icons.Default.Search) { model.page(Page.SEARCH) } }
                                item { Hero() }
                                item { Heading("流行榜", "TRENDING", "应用宝") }
                                storeRows(state.popular, records, true, "暂时没有热门应用", model::popular, model::detail, download)
                                if (state.popular.data != null) {
                                    if (state.hotSoftware.isNotEmpty() || state.hotSoftwareHasMore) {
                                        item { Heading("更多热门软件", badge = "应用宝") }
                                    }
                                    if (state.hotSoftware.isNotEmpty()) {
                                        storeRows(Results(data = state.hotSoftware), records, false, "",
                                            model::loadMoreHotSoftware, model::detail, download)
                                    }
                                    item(key = "hot-software-footer") {
                                        when {
                                            state.hotSoftwareError != null -> Feedback(state.hotSoftwareError, model::loadMoreHotSoftware)
                                            !state.hotSoftwareHasMore -> Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                                                Meta("没有更多热门软件了")
                                            }
                                            else -> {
                                                LaunchedEffect(state.hotSoftware.size) { model.loadMoreHotSoftware() }
                                                LinearProgressIndicator(Modifier.fillMaxWidth())
                                            }
                                        }
                                    }
                                }
                            }
                            Page.SEARCH -> {
                                item { SearchBar(state.keyword, model::keyword, model::search) }
                                item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf("微信", "DeepSeek", "快手").forEach { word ->
                                        SuggestionChip(onClick = { model.keyword(word); model.search() }, label = { Text(word) })
                                    }
                                } }
                                if (state.search.data != null) item { Heading("搜索结果", badge = "${state.search.data.size} 项") }
                                storeRows(state.search, records, false,
                                    if (state.search.data == null) "输入应用名称或 Android 包名" else "未找到应用", model::search, model::detail, download)
                            }
                            Page.DETAIL -> item {
                                state.detail.data?.let { item ->
                                    Detail(item, state.detail, records, { model.detail(item) }, { download(item) })
                                }
                            }
                            Page.MANAGE -> {
                                val upgrades = state.installed.count { (state.updates[it.app.packageName]?.code ?: 0) > it.code }
                                item { Panel(Mint) { Text("$upgrades 个可升级", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                    Meta("已安装 ${state.installed.size} 个应用 · 按应用检查版本，不上传应用列表") } }
                                item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(!state.updatesOnly, { model.filterUpdates(false) }, { Text("全部") })
                                    FilterChip(state.updatesOnly, { model.filterUpdates(true) }, { Text("可升级") })
                                } }
                                val visible = state.installed.filter { !state.updatesOnly || (state.updates[it.app.packageName]?.code ?: 0) > it.code }
                                if (visible.isEmpty()) item { Feedback(if (state.updatesOnly) "暂无已确认可升级的应用" else "暂无已安装应用") }
                                items(visible, key = { it.app.packageName }) { local ->
                                    InstalledRow(local, state.updates[local.app.packageName], state.checking, busy(records, local.app),
                                        { model.checkVersion(local) }, { model.download(local.app, local.code); requestNotifications() },
                                        { uninstall(local.app.packageName) })
                                }
                            }
                            Page.SETTINGS -> {
                                item { Heading("下载与安装") }
                                item { SettingRow("APK 保留时间", retention.label, Icons.Default.DateRange) { policy = retention } }
                                item { SettingRow("公共下载目录", "$DOWNLOAD_DIRECTORY/<应用名称>/", Icons.AutoMirrored.Filled.List) {
                                    model.message(if (state.canWriteDownloads) "Android 公共下载目录可用，无需额外存储权限" else "公共下载目录不可写，请检查设备存储")
                                } }
                                item { SettingRow("安装应用授权", if (state.canInstall) "已授权" else "未授权", Icons.Default.Settings, openPermission) }
                                item { Heading("关于净包") }
                                item { SettingRow("免责协议与数据来源", "仅供学习 · APK 来自应用宝", Icons.Default.Info) { about = true } }
                                item { Panel { Meta(DESCRIPTION) } }
                            }
                            Page.DOWNLOADS -> {
                                item { Heading("APK 下载", badge = "${records.size} 项") }
                                if (records.isEmpty()) item { Feedback("还没有下载记录") }
                                items(records.sortedByDescending { it.completedAt }.sortedBy { it.status !in ApkStore.DOWNLOAD_STATUSES }, key = { it.id }) { record ->
                                    DownloadRow(record, retention, state.canInstall, model)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (state.agreement || about) AlertDialog(onDismissRequest = { if (!state.agreement) about = false },
            icon = { Icon(Icons.Default.Info, null) }, title = { Text("学习项目免责协议") },
            text = { LazyColumn { item { Text(AGREEMENT) } } },
            confirmButton = { TextButton(onClick = { if (state.agreement) model.accept() else about = false }) {
                Text(if (state.agreement) "我已阅读，继续" else "关闭")
            } },
        )
        if (state.promptInstall) AlertDialog(onDismissRequest = model::dismissPermission,
            title = { Text("允许安装应用") }, text = { Text("请在 Android 设置中为净包开启「允许安装未知应用」。APK 下载后会自动打开系统安装确认。") },
            confirmButton = { TextButton(onClick = { model.dismissPermission(); openPermission() }) { Text("打开设置") } },
            dismissButton = { TextButton(onClick = model::dismissPermission) { Text("暂不授权") } },
        )
        if (policy != null) AlertDialog(onDismissRequest = { policy = null }, title = { Text("APK 保留时间") },
            text = { LazyColumn {
                item { Meta("按天保留从下载完成时开始计时。"); Spacer(Modifier.height(8.dp)) }
                items(Retention.entries) { choice ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { policy = choice }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = policy == choice, onClick = null, modifier = Modifier.padding(horizontal = 12.dp))
                        Text(choice.label)
                    }
                }
            } },
            confirmButton = { TextButton(onClick = { policy?.let(model.store::setPolicy); policy = null }) { Text("保存") } },
            dismissButton = { TextButton(onClick = { policy = null }) { Text("取消") } },
        )
    }
}

@Composable private fun Hero() {
    Surface(shape = CardShape, color = Color(0xFF103C2E), contentColor = Color.White) {
        Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("APP DISCOVERY", color = Lime, fontSize = 11.sp, letterSpacing = 1.8.sp)
                Text("热门应用，一站下载", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("按应用宝流行榜顺序浏览软件", color = Color(0xFFC2DCCD), fontSize = 12.sp)
                Text("应用宝 · APK 数据来源", Modifier.clip(RoundedCornerShape(40.dp)).background(Color(0xFF2A5342)).padding(8.dp), fontSize = 11.sp)
            }
            Image(painterResource(R.drawable.ic_jingbao), null, Modifier.size(68.dp).background(Lime, RoundedCornerShape(18.dp)).padding(8.dp))
        }
    }
}

@Composable private fun SearchBar(value: String, change: (String) -> Unit, submit: () -> Unit) {
    val focus = LocalFocusManager.current
    val search = { focus.clearFocus(); submit() }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(value, change, Modifier.weight(1f), singleLine = true, shape = RoundedCornerShape(17.dp),
            placeholder = { Text("应用名称或包名") }, leadingIcon = { Icon(Icons.Default.Search, null) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { search() }),
            trailingIcon = { if (value.isNotEmpty()) IconButton(onClick = { change("") }) { Icon(Icons.Default.Close, "清除搜索") } })
        Button(onClick = search, enabled = value.isNotBlank()) { Text("搜索") }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.storeRows(result: Results<List<StoreApp>>, records: List<ApkRecord>, ranked: Boolean,
    empty: String, retry: () -> Unit, open: (StoreApp) -> Unit, download: (StoreApp) -> Unit) {
    when {
        result.loading -> item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        result.error != null -> item { Feedback(result.error, retry) }
        result.data.isNullOrEmpty() -> item { Feedback(empty) }
        else -> itemsIndexed(result.data, key = { _, app -> app.packageName }) { index, app ->
            Surface(shape = CardShape, color = Color.White, border = androidx.compose.foundation.BorderStroke(1.dp, Line)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).clip(CardShape).clickable { open(app) }.padding(vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (ranked) Text((index + 1).toString().padStart(2, '0'), color = Muted, fontSize = 11.sp)
                        AppIcon(app)
                        Column { AppName(app.name); Meta(listOf(app.category, formatSize(app.bytes), app.score.takeIf(String::isNotBlank)?.let { "★ $it" }.orEmpty())
                            .filter(String::isNotBlank).joinToString(" · ")) }
                    }
                    FilledTonalButton(onClick = { download(app) }, enabled = !busy(records, app), contentPadding = PaddingValues(horizontal = 12.dp)) {
                        Text(if (busy(records, app)) "处理中" else "下载", maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable private fun Detail(app: StoreApp, result: Results<StoreApp>, records: List<ApkRecord>, retry: () -> Unit, download: () -> Unit) {
    var preview by remember(app.packageName) { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                AppIcon(app, size = 68); Column { Text(app.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold); Meta(app.developer) }
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth().background(Paper, CardShape).padding(12.dp), horizontalArrangement = Arrangement.SpaceAround) {
                listOf((app.score.ifBlank { "—" }) to "评分", formatSize(app.bytes).ifBlank { "—" } to "安装包", app.version.ifBlank { "—" } to "版本").forEach { (value, label) ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { Text(value, fontSize = 13.sp, fontWeight = FontWeight.Bold); Meta(label) }
                }
            }
            Spacer(Modifier.height(10.dp))
            Button(download, Modifier.fillMaxWidth(), enabled = !busy(records, app)) { Text(if (busy(records, app)) "处理中" else "下载 APK") }
        }
        if (result.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        result.error?.let { Feedback(it, retry) }
        if (app.screenshots.isNotEmpty()) Panel {
            AppName("应用预览")
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(app.screenshots) { index, url ->
                    AsyncImage(url, "应用截图 ${index + 1}", Modifier.width(115.dp).height(192.dp).clip(RoundedCornerShape(12.dp)).clickable { preview = url }, contentScale = ContentScale.Fit)
                }
            }
        }
        Panel { AppName("应用简介"); Spacer(Modifier.height(6.dp)); Meta(app.description.ifBlank { "暂无简介" }) }
        Panel { AppName("应用信息"); Spacer(Modifier.height(6.dp)); Meta(buildString {
            if (app.category.isNotBlank()) appendLine("分类：${app.category}")
            appendLine("包名：${app.packageName}")
            if (app.record.isNotBlank()) appendLine("备案号：${app.record}")
            append("APK 来源：应用宝数据接口")
        }) }
    }
    preview?.let { url -> Dialog(onDismissRequest = { preview = null }) {
        Surface(shape = CardShape) { Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            AsyncImage(url, "应用截图", Modifier.fillMaxWidth().heightIn(max = 520.dp), contentScale = ContentScale.Fit)
            TextButton(onClick = { preview = null }) { Text("关闭") }
        } }
    } }
}

@Composable private fun InstalledRow(local: InstalledApp, update: UpdateCheck?, checking: String?, busy: Boolean,
    check: () -> Unit, upgrade: () -> Unit, uninstall: () -> Unit) {
    val newer = (update?.code ?: 0) > local.code
    val status = when {
        checking == local.app.packageName -> "正在检查版本…"
        newer -> "${local.app.version} → ${update?.version}"
        update == null -> "${local.app.version} · 未检查"
        update.code == null -> "${local.app.version} · 版本待确认"
        else -> "${local.app.version} · 无更新"
    }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            AppIcon(local.app, local)
            Column(Modifier.weight(1f)) { AppName(local.app.name); Meta(status) }
            if (newer) FilledTonalButton(upgrade, enabled = !busy, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("升级", maxLines = 1) }
            else TextButton(check, enabled = checking == null, contentPadding = PaddingValues(horizontal = 6.dp)) { Text("检查", maxLines = 1) }
            if (!local.system) IconButton(uninstall) { Icon(Icons.Default.Delete, "卸载 ${local.app.name}") }
        }
    }
}

@Composable private fun DownloadRow(record: ApkRecord, retention: Retention, canInstall: Boolean, model: JingbaoModel) {
    val label = when (record.status) {
        ApkStatus.QUEUED -> "等待下载"
        ApkStatus.DOWNLOADING -> record.progress?.let { "下载中 · $it%" } ?: "下载中"
        ApkStatus.READY -> "已下载 · 等待安装"
        ApkStatus.INSTALLING -> "等待系统安装结果"
        ApkStatus.INSTALLED -> if (record.uri == null) "已安装 · APK 已清理" else "已安装"
        ApkStatus.FAILED -> "下载失败"
        ApkStatus.CANCELLED -> "已取消或已删除"
    }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { AppName(record.name); Meta(label); record.error?.let { Meta(it) } }
            when (record.status) {
                ApkStatus.QUEUED, ApkStatus.DOWNLOADING -> IconButton(onClick = { model.cancel(record.id) }) { Icon(Icons.Default.Close, "取消下载 ${record.name}") }
                ApkStatus.READY -> TextButton(onClick = { model.install(record.id, manual = true) }) { Text(if (canInstall) "安装" else "授权安装") }
                ApkStatus.FAILED, ApkStatus.CANCELLED -> TextButton(onClick = {
                    model.download(StoreApp(record.packageName, record.name), record.minimumVersion, record.id)
                }) { Text("重试") }
                else -> Unit
            }
            if (record.uri != null && record.status in listOf(ApkStatus.READY, ApkStatus.INSTALLED)) {
                IconButton(onClick = { model.delete(record.id) }) { Icon(Icons.Default.Delete, "删除 APK ${record.name}") }
            }
        }
        if (record.status == ApkStatus.DOWNLOADING) {
            Spacer(Modifier.height(8.dp))
            val progress = record.progress
            if (progress == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            else LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
        }
        if (record.uri != null && record.completedAt > 0) {
            Spacer(Modifier.height(6.dp))
            Meta("${record.version} · ${retention.label} · ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(record.completedAt))}")
        }
    }
}

@Composable private fun SettingRow(title: String, subtitle: String, glyph: androidx.compose.ui.graphics.vector.ImageVector, action: () -> Unit) {
    Surface(onClick = action, shape = CardShape, color = Color.White, border = androidx.compose.foundation.BorderStroke(1.dp, Line)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 55.dp).padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
            Icon(glyph, null, tint = Green)
            Column(Modifier.weight(1f)) { AppName(title); if (subtitle.isNotBlank()) Meta(subtitle) }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Muted)
        }
    }
}

@Composable private fun AppIcon(app: StoreApp, local: InstalledApp? = null, size: Int = 45) {
    val modifier = Modifier.size(size.dp).clip(RoundedCornerShape(12.dp)).background(Mint)
    when {
        local?.icon != null -> Image(local.icon.asImageBitmap(), null, modifier)
        app.icon != null -> AsyncImage(app.icon, null, modifier, placeholder = painterResource(R.drawable.ic_jingbao), error = painterResource(R.drawable.ic_jingbao))
        else -> Image(painterResource(R.drawable.ic_jingbao), null, modifier)
    }
}

@Composable private fun Heading(title: String, overline: String = "", badge: String = "") {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            if (overline.isNotBlank()) Text(overline, color = Green, fontSize = 11.sp, letterSpacing = 1.6.sp)
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        if (badge.isNotBlank()) Text(badge, Modifier.clip(RoundedCornerShape(40.dp)).background(Mint).padding(horizontal = 10.dp, vertical = 5.dp), color = Green, fontSize = 11.sp)
    }
}

@Composable private fun Panel(color: Color = Color.White, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(CardShape).background(color).border(1.dp, Line, CardShape).padding(14.dp), content = content)
}

@Composable private fun Feedback(text: String, retry: (() -> Unit)? = null) {
    Panel { Meta(text); if (retry != null) TextButton(onClick = retry) { Text("重试") } }
}

@Composable private fun AppName(text: String) = Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp, fontWeight = FontWeight.Bold)
@Composable private fun Meta(text: String) = Text(text, color = Muted, style = MaterialTheme.typography.bodySmall)

private fun busy(records: List<ApkRecord>, app: StoreApp) =
    records.any { it.packageName == app.packageName && (it.status in ApkStore.DOWNLOAD_STATUSES || it.status == ApkStatus.INSTALLING) }

private fun formatSize(bytes: Long?) = bytes?.let { String.format(Locale.ROOT, "%.1f MB", it / 1_048_576.0) }.orEmpty()
