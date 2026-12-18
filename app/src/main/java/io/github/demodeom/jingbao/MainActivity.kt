package io.github.demodeom.jingbao

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val model by viewModels<JingbaoModel>()
    private var permissionRequested = false
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleDestination(intent)
        setContent {
            val state by model.state.collectAsStateWithLifecycle()
            val records by model.store.records.collectAsStateWithLifecycle()
            val retention by model.store.retention.collectAsStateWithLifecycle()
            JingbaoScreen(state, records, retention, model, ::installationSettings, ::uninstall, ::requestNotifications)
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                launch {
                    combine(model.store.records, model.state) { records, state ->
                        if (state.agreement || !state.canInstall || records.any { it.status == ApkStatus.INSTALLING }) null
                        else records.filter { it.status == ApkStatus.READY && it.autoInstall }.minByOrNull { it.completedAt }?.id
                    }.collect { id -> if (id != null) model.install(id) }
                }
                launch {
                    combine(model.store.confirmations, model.state) { pending, state ->
                        if (state.agreement) null else pending.keys.firstOrNull()
                    }.collect { id ->
                        id?.let(model.store::consumeConfirmation)?.let { confirmation ->
                            runCatching { startActivity(confirmation) }.onFailure { model.message("无法打开系统安装确认，请在通知中重试") }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleDestination(intent)
    }

    private fun handleDestination(intent: Intent) {
        if (intent.data?.host == "downloads") model.page(Page.DOWNLOADS)
    }

    override fun onResume() {
        super.onResume()
        model.refreshDevice()
    }

    private fun installationSettings() {
        runCatching { startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))) }
            .onFailure { model.message("无法打开系统安装授权") }
    }

    private fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && !permissionRequested && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            permissionRequested = true
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun uninstall(packageName: String) {
        runCatching { startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$packageName"))) }
            .onFailure { model.message("无法打开系统卸载界面") }
    }
}

enum class Page { HOME, SEARCH, MANAGE, SETTINGS, DETAIL, DOWNLOADS }

data class InstalledApp(val app: StoreApp, val code: Long, val icon: Bitmap?, val system: Boolean)
data class UpdateCheck(val code: Long?, val version: String = "")

data class Results<T>(val data: T? = null, val loading: Boolean = false, val error: String? = null)

data class ScreenState(
    val page: Page = Page.HOME,
    val tab: Page = Page.HOME,
    val agreement: Boolean = true,
    val promptInstall: Boolean = false,
    val canInstall: Boolean = false,
    val canWriteDownloads: Boolean = true,
    val popular: Results<List<StoreApp>> = Results(),
    val hotSoftware: List<StoreApp> = emptyList(),
    val hotSoftwareLoading: Boolean = false,
    val hotSoftwareError: String? = null,
    val hotSoftwareHasMore: Boolean = true,
    val keyword: String = "",
    val search: Results<List<StoreApp>> = Results(),
    val detail: Results<StoreApp> = Results(),
    val installed: List<InstalledApp> = emptyList(),
    val updates: Map<String, UpdateCheck> = emptyMap(),
    val checking: String? = null,
    val updatesOnly: Boolean = false,
    val message: String? = null,
)

class JingbaoModel(application: Application) : AndroidViewModel(application) {
    private val app = application as JingbaoApplication
    val store = app.store
    val state = MutableStateFlow(ScreenState())
    private var searchJob: Job? = null
    private var detailJob: Job? = null
    private var inventoryJob: Job? = null
    private var returnPage = Page.HOME
    private var hotSoftwarePage = 1

    fun accept() {
        val current = state.value
        state.value = current.copy(agreement = false, promptInstall = !current.canInstall)
        refreshDevice()
        if (current.popular.data == null) popular()
    }

    fun dismissPermission() { state.value = state.value.copy(promptInstall = false) }

    fun page(page: Page) {
        val current = state.value
        state.value = current.copy(page = page, tab = if (page in TABS) page else current.tab)
        if (page == Page.MANAGE) refreshDevice()
        if (page == Page.HOME && !current.agreement && current.popular.data == null && !current.popular.loading) popular()
    }

    fun back() { page(if (state.value.page == Page.DETAIL) returnPage else state.value.tab) }

    fun popular() {
        if (state.value.popular.loading) return
        state.value = state.value.copy(popular = Results(loading = true))
        viewModelScope.launch {
            val response = result { app.api.popular() }
            state.value = state.value.copy(popular = response)
        }
    }

    fun loadMoreHotSoftware() {
        val current = state.value
        val ranking = current.popular.data ?: return
        if (current.hotSoftwareLoading || !current.hotSoftwareHasMore) return
        val displayedPackages = (ranking + current.hotSoftware).mapTo(mutableSetOf()) { it.packageName }
        state.value = current.copy(hotSoftwareLoading = true, hotSoftwareError = null)
        viewModelScope.launch {
            val response = result { app.api.hotSoftware(hotSoftwarePage, displayedPackages) }
            val next = response.data.orEmpty()
            if (next.isNotEmpty()) hotSoftwarePage++
            val latest = state.value
            state.value = latest.copy(
                hotSoftware = latest.hotSoftware + next,
                hotSoftwareLoading = false,
                hotSoftwareError = response.error,
                hotSoftwareHasMore = response.error != null || next.isNotEmpty(),
            )
        }
    }

    fun keyword(value: String) {
        searchJob?.cancel()
        state.value = state.value.copy(keyword = value, search = Results())
    }

    fun search() {
        val keyword = state.value.keyword.trim()
        if (keyword.isEmpty()) return
        searchJob?.cancel()
        state.value = state.value.copy(search = Results(loading = true))
        searchJob = viewModelScope.launch {
            val response = result { app.api.search(keyword) }
            state.value = state.value.copy(search = response)
        }
    }

    fun detail(item: StoreApp) {
        detailJob?.cancel()
        val current = state.value
        if (current.page != Page.DETAIL) returnPage = current.page
        state.value = current.copy(page = Page.DETAIL, detail = Results(data = item, loading = true))
        detailJob = viewModelScope.launch {
            val response = result {
                val detail = app.api.detail(item.packageName).app
                detail.copy(category = item.category, icon = detail.icon ?: item.icon)
            }
            state.value = state.value.copy(detail = response.copy(data = response.data ?: item))
        }
    }

    fun refreshDevice() {
        state.value = state.value.copy(canInstall = app.packageManager.canRequestPackageInstalls(),
            canWriteDownloads = Environment.getExternalStorageState() == Environment.MEDIA_MOUNTED)
        if (state.value.agreement) return
        inventoryJob?.cancel()
        inventoryJob = viewModelScope.launch {
            val installed = withContext(Dispatchers.IO) {
                val manager = app.packageManager
                manager.getInstalledPackages(0).mapNotNull { info ->
                    val ai = info.applicationInfo ?: return@mapNotNull null
                    if (info.packageName == app.packageName) return@mapNotNull null
                    val system = ai.flags and ApplicationInfo.FLAG_SYSTEM != 0 && ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP == 0
                    if (system && manager.getLaunchIntentForPackage(info.packageName) == null) return@mapNotNull null
                    val label = ai.loadLabel(manager).toString()
                    val icon = runCatching { ai.loadIcon(manager).toBitmap(96, 96) }.getOrNull()
                    InstalledApp(StoreApp(info.packageName, label, version = info.versionName.orEmpty()), info.longVersionCode, icon, system)
                }.sortedWith(compareBy({ it.system }, { it.app.name.lowercase() }))
            }
            state.value = state.value.copy(installed = installed)
        }
    }

    fun filterUpdates(enabled: Boolean) { state.value = state.value.copy(updatesOnly = enabled) }

    fun checkVersion(installed: InstalledApp) {
        if (state.value.checking != null) return
        val pkg = installed.app.packageName
        state.value = state.value.copy(checking = pkg)
        viewModelScope.launch {
            val update = result {
                val source = app.api.detail(pkg)
                UpdateCheck(app.api.version(source), source.app.version)
            }.data ?: UpdateCheck(null)
            val current = state.value
            state.value = current.copy(checking = null, updates = current.updates + (pkg to update),
                message = if (update.code == null) "无法确认 ${installed.app.name} 的远端版本" else null)
        }
    }

    fun download(item: StoreApp, minimumVersion: Long? = null, retryId: String? = null) {
        if (!state.value.canWriteDownloads) { message("公共存储当前不可写，请检查设备存储"); return }
        viewModelScope.launch {
            val queued = withContext(Dispatchers.IO) { store.enqueue(item, minimumVersion, retryId) }
            message(if (queued) "已加入下载队列，完成后将自动发起安装" else "该应用已有下载或安装任务")
        }
    }

    fun install(id: String, manual: Boolean = false) {
        if (!state.value.canInstall) {
            if (manual) state.value = state.value.copy(promptInstall = true)
            return
        }
        viewModelScope.launch { store.install(id) }
    }

    fun cancel(id: String) { viewModelScope.launch(Dispatchers.IO) { store.cancel(id) } }
    fun delete(id: String) {
        viewModelScope.launch {
            val result = result { withContext(Dispatchers.IO) { store.delete(id) } }
            message(result.error ?: "已删除本地 APK")
        }
    }

    fun message(text: String?) { state.value = state.value.copy(message = text) }

    private suspend fun <T> result(block: suspend () -> T): Results<T> = try { Results(data = block()) }
    catch (cancel: CancellationException) { throw cancel }
    catch (error: Exception) { Results(error = error.message ?: "操作失败，请重试") }

    companion object { val TABS = listOf(Page.HOME, Page.SEARCH, Page.MANAGE, Page.SETTINGS) }
}
