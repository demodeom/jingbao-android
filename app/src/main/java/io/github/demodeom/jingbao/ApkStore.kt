package io.github.demodeom.jingbao

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject

enum class Retention(val label: String, val days: Int? = null) {
    AFTER_INSTALL("安装成功后自动删除"), DAYS_7("保留 7 天", 7), DAYS_15("保留 15 天", 15),
    DAYS_30("保留 30 天", 30), NEVER("永不删除"),
}

enum class ApkStatus { QUEUED, DOWNLOADING, READY, INSTALLING, INSTALLED, FAILED, CANCELLED }

data class ApkRecord(
    val id: String, val packageName: String, val name: String,
    val status: ApkStatus = ApkStatus.QUEUED, val uri: String? = null,
    val version: String = "", val versionCode: Long = 0, val completedAt: Long = 0,
    val error: String? = null, val progress: Int? = null, val autoInstall: Boolean = false,
    val sessionId: Int? = null, val minimumVersion: Long? = null,
) {
    fun file() = uri?.let(Uri::parse)
}

class JingbaoApplication : Application() {
    val store by lazy { ApkStore(this) }
    val api by lazy { YingYongBao() }

    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(DOWNLOAD_CHANNEL, "APK 下载", NotificationManager.IMPORTANCE_LOW))
        manager.createNotificationChannel(NotificationChannel(INSTALL_CHANNEL, "APK 安装", NotificationManager.IMPORTANCE_DEFAULT))
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "apk-cleanup", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<CleanupWorker>(12, TimeUnit.HOURS).build(),
        )
    }
}

const val DOWNLOAD_DIRECTORY = "Download/净包"
private const val DOWNLOAD_CHANNEL = "apk-download"
private const val INSTALL_CHANNEL = "apk-install"
private const val APK_MIME = "application/vnd.android.package-archive"
private const val RECORD_ID = "record-id"

class ApkStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("apk-records", Context.MODE_PRIVATE)
    private val settings = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val resolver = context.contentResolver
    private val manager = context.getSystemService(NotificationManager::class.java)
    val records = MutableStateFlow(prefs.all.values.mapNotNull { (it as? String)?.let(::decode) })
    val retention = MutableStateFlow(Retention.entries.find { it.name == settings.getString("policy", null) } ?: Retention.DAYS_30)
    val confirmations = MutableStateFlow<Map<String, Intent>>(emptyMap())

    @Synchronized fun find(id: String) = records.value.firstOrNull { it.id == id }

    @Synchronized fun update(id: String, change: (ApkRecord) -> ApkRecord): ApkRecord? {
        val old = find(id) ?: return null
        val new = change(old)
        if (old != new) save(new, persist = old.progress == new.progress || old.copy(progress = new.progress) != new)
        return new
    }

    private fun save(record: ApkRecord, persist: Boolean = true) {
        if (persist) prefs.edit().putString(record.id, encode(record)).commit()
        records.value = records.value.filterNot { it.id == record.id } + record
    }

    @Synchronized fun enqueue(app: StoreApp, minimumVersion: Long?, retryId: String? = null): Boolean {
        if (records.value.any { it.packageName == app.packageName && it.status in ACTIVE_STATUSES }) return false
        val retryRecord = retryId?.let(::find)?.takeIf {
            it.packageName == app.packageName && it.status in setOf(ApkStatus.FAILED, ApkStatus.CANCELLED)
        }
        val id = retryRecord?.id ?: UUID.randomUUID().toString()
        records.value.filter { it.packageName == app.packageName && it.status in setOf(ApkStatus.FAILED, ApkStatus.CANCELLED) }
            .filterNot { it.id == id }
            .forEach { remove(it.id) }
        save(ApkRecord(id, app.packageName, app.name, minimumVersion = minimumVersion ?: retryRecord?.minimumVersion))
        val request = OneTimeWorkRequestBuilder<DownloadWorker>().setId(UUID.fromString(id))
            .setInputData(workDataOf(RECORD_ID to id)).build()
        WorkManager.getInstance(context).enqueue(request)
        return true
    }

    @Synchronized private fun remove(id: String) {
        prefs.edit().remove(id).apply()
        records.value = records.value.filterNot { it.id == id }
    }

    fun cancel(id: String) {
        update(id) { if (it.status in DOWNLOAD_STATUSES) it.copy(status = ApkStatus.CANCELLED, progress = null) else it }
        WorkManager.getInstance(context).cancelWorkById(UUID.fromString(id))
    }

    fun setPolicy(policy: Retention) {
        settings.edit().putString("policy", policy.name).apply()
        retention.value = policy
        WorkManager.getInstance(context).enqueue(OneTimeWorkRequestBuilder<CleanupWorker>().build())
    }

    @Synchronized fun delete(id: String) {
        val record = find(id) ?: return
        if (record.status in DOWNLOAD_STATUSES || record.status == ApkStatus.INSTALLING) return
        record.file()?.let { resolver.delete(it, null, null) }
        manager.cancel(id.hashCode())
        save(record.copy(uri = null, autoInstall = false, status = if (record.status == ApkStatus.READY) ApkStatus.CANCELLED else record.status))
    }

    @Synchronized fun cleanup(now: Long = System.currentTimeMillis()) {
        val policy = retention.value
        records.value.filter { record ->
            record.uri != null && record.status !in DOWNLOAD_STATUSES && record.status != ApkStatus.INSTALLING &&
                ((policy == Retention.AFTER_INSTALL && record.status == ApkStatus.INSTALLED) ||
                    (policy.days?.let { record.completedAt > 0 && now - record.completedAt >= TimeUnit.DAYS.toMillis(it.toLong()) } == true))
        }.forEach { delete(it.id) }
    }

    @Synchronized fun claimInstall(id: String): ApkRecord? {
        if (records.value.any { it.status == ApkStatus.INSTALLING }) return null
        val record = find(id)?.takeIf { it.status == ApkStatus.READY && it.uri != null } ?: return null
        return record.copy(status = ApkStatus.INSTALLING, autoInstall = false, error = null).also(::saveRecord)
    }

    private fun saveRecord(record: ApkRecord) = save(record)

    suspend fun install(id: String) = withContext(Dispatchers.IO) {
        if (!context.packageManager.canRequestPackageInstalls()) return@withContext
        val record = claimInstall(id) ?: return@withContext
        val installer = context.packageManager.packageInstaller
        var session: Int? = null
        try {
            manager.cancel(id.hashCode())
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            params.setAppPackageName(record.packageName)
            if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
            session = installer.createSession(params)
            update(id) { it.copy(sessionId = session) }
            installer.openSession(session).use { target ->
                val input = resolver.openInputStream(record.file()!!) ?: throw IOException("找不到下载的 APK")
                input.use { source ->
                    target.openWrite("base.apk", 0, -1).use { output ->
                        source.copyTo(output)
                        target.fsync(output)
                    }
                }
                val callback = Intent(context, InstallResultReceiver::class.java)
                    .setData(Uri.parse("jingbao://install/$id"))
                val pending = PendingIntent.getBroadcast(context, 0, callback, PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                target.commit(pending.intentSender)
            }
        } catch (error: Exception) {
            session?.let { runCatching { installer.abandonSession(it) } }
            update(id) { it.copy(status = ApkStatus.READY, sessionId = null, error = error.message ?: "无法发起安装") }
            if (error is CancellationException) throw error
        }
    }

    @Synchronized fun confirmation(id: String, intent: Intent) {
        if (find(id)?.status != ApkStatus.INSTALLING) return
        confirmations.value = confirmations.value + (id to intent)
        val action = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT)
        manager.notify(id.hashCode(), notification(context, INSTALL_CHANNEL, "确认安装", "点此打开 Android 安装确认", action))
    }

    @Synchronized fun consumeConfirmation(id: String): Intent? {
        val intent = confirmations.value[id] ?: return null
        confirmations.value = confirmations.value - id
        manager.cancel(id.hashCode())
        return intent
    }

    @Synchronized fun finishInstall(id: String, session: Int, success: Boolean, message: String?) {
        val record = find(id)?.takeIf { it.status == ApkStatus.INSTALLING && it.sessionId == session } ?: return
        confirmations.value = confirmations.value - id
        manager.cancel(id.hashCode())
        save(record.copy(status = if (success) ApkStatus.INSTALLED else ApkStatus.READY, sessionId = null, error = message))
        if (success && retention.value == Retention.AFTER_INSTALL) runCatching { delete(id) }
    }

    fun readyNotification(record: ApkRecord) {
        val intent = Intent(context, MainActivity::class.java).setData(Uri.parse("jingbao://downloads/${record.id}"))
        val action = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        manager.notify(record.id.hashCode(), notification(context, INSTALL_CHANNEL, "${record.name} 已下载", "返回净包发起安装", action))
    }

    private fun encode(r: ApkRecord) = JSONObject().put("id", r.id).put("package", r.packageName).put("name", r.name)
        .put("status", r.status.name).put("uri", r.uri).put("version", r.version).put("code", r.versionCode)
        .put("time", r.completedAt).put("error", r.error).put("auto", r.autoInstall).put("session", r.sessionId)
        .put("minimumVersion", r.minimumVersion).toString()

    private fun decode(raw: String) = runCatching {
        val j = JSONObject(raw)
        ApkRecord(j.getString("id"), j.getString("package"), j.getString("name"), ApkStatus.valueOf(j.getString("status")),
            j.optString("uri").ifBlank { null }, j.optString("version"), j.optLong("code"), j.optLong("time"),
            j.optString("error").ifBlank { null }, autoInstall = j.optBoolean("auto"),
            sessionId = if (j.has("session")) j.getInt("session") else null,
            minimumVersion = if (j.has("minimumVersion")) j.getLong("minimumVersion") else null)
    }.getOrNull()

    companion object {
        val DOWNLOAD_STATUSES = setOf(ApkStatus.QUEUED, ApkStatus.DOWNLOADING)
        private val ACTIVE_STATUSES = DOWNLOAD_STATUSES + ApkStatus.INSTALLING
    }
}

class DownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val app = context.applicationContext as JingbaoApplication

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val id = inputData.getString(RECORD_ID) ?: return@withContext Result.failure()
        val store = app.store
        val resolver = app.contentResolver
        val record = store.find(id)?.takeIf { it.status in ApkStore.DOWNLOAD_STATUSES } ?: return@withContext Result.success()
        val temp = File(app.cacheDir, "$id.apk")
        var uri: Uri? = null
        var completed = false
        try {
            setForeground(ForegroundInfo(id.hashCode() and 0x3fffffff or 0x40000000,
                notification(app, DOWNLOAD_CHANNEL, "正在下载 ${record.name}", "APK 来自应用宝"), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC))
            record.file()?.let { resolver.delete(it, null, null) }
            store.update(id) { if (it.status == ApkStatus.CANCELLED) throw CancellationException() else it.copy(status = ApkStatus.DOWNLOADING, uri = null, error = null) }
            val source = app.api.detail(record.packageName)
            app.api.download(source, temp) { written, total ->
                val percent = total?.takeIf { it > 0 }?.let { (written * 100 / it).toInt().coerceIn(0, 100) }
                store.update(id) { if (it.status == ApkStatus.DOWNLOADING) it.copy(progress = percent) else it }
            }
            val archive = app.packageManager.getPackageArchiveInfo(temp.path, PackageManager.GET_SIGNING_CERTIFICATES)
                ?: throw IOException("Android 无法解析 APK")
            if (archive.packageName != record.packageName || archive.signingInfo == null) throw IOException("APK 包名或签名无效")
            val local = runCatching { app.packageManager.getPackageInfo(record.packageName, 0).longVersionCode }.getOrNull()
            if (record.minimumVersion != null && archive.longVersionCode <= maxOf(record.minimumVersion, local ?: 0)) {
                throw IOException("下载的 APK 不是更高版本")
            }
            val name = safeName(record.name, record.packageName)
            val version = archive.versionName.orEmpty()
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, "${record.packageName}_${safeName(version, archive.longVersionCode.toString())}.apk")
                put(MediaStore.Downloads.MIME_TYPE, APK_MIME)
                put(MediaStore.Downloads.RELATIVE_PATH, "$DOWNLOAD_DIRECTORY/$name/")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            uri = resolver.insert(MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
                ?: throw IOException("无法写入公共下载目录")
            store.update(id) { it.copy(uri = uri.toString()) }
            resolver.openOutputStream(uri, "w")?.use { output -> temp.inputStream().use { it.copyTo(output) } }
                ?: throw IOException("公共下载目录不可写入")
            val published = resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
            if (published != 1) throw IOException("无法保存 APK")
            val ready = store.update(id) {
                if (it.status == ApkStatus.CANCELLED) throw CancellationException()
                it.copy(status = ApkStatus.READY, version = version, versionCode = archive.longVersionCode,
                    completedAt = System.currentTimeMillis(), progress = null, autoInstall = true)
            }
            completed = true
            ready?.let(store::readyNotification)
            Result.success()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            store.update(id) { if (it.status == ApkStatus.CANCELLED) it else it.copy(status = ApkStatus.FAILED, error = error.message ?: "下载失败") }
            Result.failure()
        } finally {
            withContext(NonCancellable) {
                if (!completed) {
                    uri?.let { runCatching { resolver.delete(it, null, null) } }
                    if (uri != null) store.update(id) { it.copy(uri = null) }
                }
                temp.delete()
            }
        }
    }

    private fun safeName(value: String, fallback: String) = value.replace(Regex("[\\p{Cntrl}<>:\"/\\\\|?*]"), "_")
        .take(48).trim(' ', '.').ifBlank { fallback }
}

class CleanupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try { (applicationContext as JingbaoApplication).store.cleanup(); Result.success() }
        catch (_: IOException) { Result.retry() }
        catch (_: SecurityException) { Result.retry() }
    }
}

class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.data?.lastPathSegment ?: return
        val store = (context.applicationContext as JingbaoApplication).store
        val session = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
        if (store.find(id)?.sessionId != session) return
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirmation = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                store.confirmation(id, confirmation.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PackageInstaller.STATUS_SUCCESS -> store.finishInstall(id, session, true, null)
            PackageInstaller.STATUS_FAILURE_ABORTED -> store.finishInstall(id, session, false, "已取消安装")
            else -> store.finishInstall(id, session, false, "安装失败：${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()}")
        }
    }
}

private fun notification(context: Context, channel: String, title: String, text: String, action: PendingIntent? = null) =
    Notification.Builder(context, channel).setSmallIcon(android.R.drawable.stat_sys_download)
        .setContentTitle(title).setContentText(text).setContentIntent(action).setAutoCancel(action != null).build()
