package io.github.demodeom.jingbao

import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import kotlin.coroutines.resumeWithException

data class StoreApp(
    val packageName: String,
    val name: String,
    val icon: String? = null,
    val version: String = "",
    val bytes: Long? = null,
    val category: String = "",
    val score: String = "",
    val developer: String = "",
    val description: String = "",
    val screenshots: List<String> = emptyList(),
    val record: String = "",
)

data class ApkSource(val app: StoreApp, val url: String?, val md5: String?)

private const val HOT_SOFTWARE_GROUPS_PER_PAGE = 4

class YingYongBao {
    private val client = OkHttpClient.Builder().followSslRedirects(false).build()
    private val requestId = UUID.randomUUID().toString()

    suspend fun popular() = cards("game_list", "yybn_popapp_morelist")

    suspend fun hotSoftware(page: Int, displayedPackages: Set<String>): List<StoreApp> {
        // The library offset counts category groups, not the individual apps returned.
        val numbers = mapOf(
            "limit" to 20, "game_type" to 1, "parent_cate_id" to -1, "tag_id" to 0,
            "sub_tag_id" to 0, "cate_id" to 0, "client_type" to 0, "library_type" to 0,
            "page_index" to page, "size" to HOT_SOFTWARE_GROUPS_PER_PAGE,
            "offset" to (page - 1) * HOT_SOFTWARE_GROUPS_PER_PAGE,
        )
        val integers = JSONObject()
        numbers.forEach { (key, value) -> integers.put(key, JSONObject().put("repInt", JSONArray().put(value))) }
        val strings = JSONObject().put("sort_by", JSONObject().put("repStr", JSONArray().put("hot")))
        if (page > 1) strings.put("exclude_pkgs", JSONObject().put("repStr", JSONArray(displayedPackages)))
        val body = JSONObject().put("size", 7).put("listI", integers).put("listS", strings)
        return cards("app_center_v2", "YYB_HOME_APP_LIBRARY_LIST", body, requireCard = true)
            .filterNot { it.packageName in displayedPackages }
    }

    suspend fun search(keyword: String): List<StoreApp> {
        val strings = JSONObject()
            .put("region", JSONObject().put("repStr", JSONArray().put("CN")))
            .put("keyword", JSONObject().put("repStr", JSONArray().put(keyword)))
        return cards("search_result", "yybn_search_result_list", JSONObject().put("listS", strings), desktop = true)
    }

    private suspend fun cards(
        scene: String,
        layout: String,
        body: JSONObject = JSONObject(),
        desktop: Boolean = false,
        requireCard: Boolean = false,
    ): List<StoreApp> {
        val head = JSONObject()
            .put("cmd", "dc_pcyyb_official")
            .put("authInfo", JSONObject().put("businessId", "AuthName"))
            .put("deviceInfo", JSONObject().put("platformType", if (desktop) 2 else 1)
                .put("platform", if (desktop) 1 else 3))
            .put("userInfo", JSONObject().put("guid", requestId))
            .put("expSceneIds", "")
            .put("hostAppInfo", JSONObject().put("scene", scene))
        body.put("bid", "yybhome").put("offset", 0).put("size", body.optInt("size", 10))
            .put("preview", false).put("layout", layout)
        val request = Request.Builder().url("https://yybadaccess.3g.qq.com/v2/dc_pcyyb_official")
            .post(JSONObject().put("head", head).put("body", body).toString().toRequestBody(JSON_TYPE))
            .build()
        return fetch(request) { response ->
            val result = JSONObject(response.body!!.string())
            if (result.optInt("ret", -1) != 0) throw IOException("应用宝暂未返回应用列表")
            val card = result.optJSONObject("data")?.optJSONArray("components").objects()
                .firstOrNull { it.optString("cardId") == layout }
                ?.optJSONObject("data")
            if (requireCard && card == null) throw IOException("应用宝暂未返回热门软件列表")
            card?.optJSONArray("itemData").objects().mapNotNull(::storeApp).distinctBy { it.packageName }
        }
    }

    suspend fun detail(packageName: String): ApkSource {
        val url = "https://a.app.qq.com/o/simple.jsp".toHttpUrl().newBuilder()
            .addQueryParameter("pkgname", packageName).build()
        return fetch(Request.Builder().url(url).build()) { response ->
            val html = response.body!!.string()
            val jsonStart = SYSTEM_DATA.find(html)?.range?.last?.plus(1)
                ?: throw IOException("应用宝暂无此应用的详情")
            val detail = (JSONTokener(html.substring(jsonStart)).nextValue() as? JSONObject)
                ?.optJSONObject("appDetail") ?: throw IOException("应用宝暂无此应用的详情")
            if (detail.text("packageName") != packageName) throw IOException("详情包名与请求不一致")
            val screenshotArray = detail.optJSONArray("snapshots")
            ApkSource(
                StoreApp(packageName, detail.text("appName").ifBlank { packageName },
                    https(detail.text("iconUrl")), detail.text("versionName"),
                    detail.optJSONObject("fileSize")?.text("bytes")?.toLongOrNull()?.takeIf { it > 0 },
                    score = detail.optJSONObject("rating")?.text("averageRating").orEmpty(),
                    developer = detail.text("developer"), description = detail.text("editorIntro"),
                    screenshots = List(screenshotArray?.length() ?: 0) { screenshotArray!!.optString(it) }.mapNotNull(::https),
                    record = detail.text("icpNumber")),
                https(detail.text("apkUrl")), detail.text("apkMd5").takeIf { MD5.matches(it) },
            )
        }
    }

    suspend fun download(source: ApkSource, destination: File, progress: (Long, Long?) -> Unit) {
        val request = Request.Builder().url(source.url ?: throw IOException("应用宝暂无 APK 下载地址"))
            .header("Accept-Encoding", "identity").build()
        fetch(request) { response ->
            if (response.code != 200 || response.header("Content-Type").orEmpty().contains("text/html", true)) {
                throw IOException("下载地址未返回完整 APK")
            }
            val body = response.body!!
            val length = body.contentLength().takeIf { it >= 0 }
            val expected = source.app.bytes ?: length
            if (length != null && expected != length) throw IOException("APK 大小与应用宝详情不一致")
            val digest = MessageDigest.getInstance("MD5")
            body.byteStream().buffered().use { input ->
                val prefix = input.readUpTo(ZIP_HEADER.size)
                if (!prefix.contentEquals(ZIP_HEADER)) {
                    throw IOException("下载内容不是 APK")
                }
                destination.outputStream().buffered().use { output: OutputStream ->
                    output.write(prefix)
                    digest.update(prefix)
                    val buffer = ByteArray(128 * 1024)
                    var written = prefix.size.toLong()
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        written += count
                        if (expected != null && written > expected) throw IOException("APK 大小超出预期")
                        output.write(buffer, 0, count)
                        digest.update(buffer, 0, count)
                        progress(written, expected)
                    }
                    if (expected != null && written != expected) throw IOException("APK 下载不完整")
                }
            }
            if (source.md5 != null && !digest.digest().joinToString("") { "%02x".format(it) }.equals(source.md5, true)) {
                throw IOException("APK 文件摘要校验失败")
            }
        }
    }

    suspend fun version(source: ApkSource): Long? {
        val url = source.url ?: return null
        return ApkVersion.read(source.app.packageName) { range, etag ->
            val request = Request.Builder().url(url).header("Range", "bytes=$range")
                .header("Accept-Encoding", "identity").apply { if (etag != null) header("If-Range", etag) }.build()
            fetch(request) { response ->
                if (response.code != 206) throw IOException("APK CDN 不支持分段读取")
                val match = CONTENT_RANGE.matchEntire(response.header("Content-Range").orEmpty())
                    ?: throw IOException("APK CDN 分段响应无效")
                val (start, end, total) = match.destructured.toList().map(String::toLong)
                val count = end - start + 1
                if (start < 0 || end >= total || count !in 1..ApkVersion.MAX_RANGE.toLong()) {
                    throw IOException("APK CDN 分段长度无效")
                }
                val bytes = response.body!!.byteStream().readUpTo(count.toInt() + 1)
                if (bytes.size.toLong() != count) throw IOException("APK CDN 分段不完整")
                ApkRange(start, end, total, response.header("ETag"), bytes)
            }
        }
    }

    private fun storeApp(item: JSONObject): StoreApp? {
        val name = item.text("name")
        val packageName = item.text("pkg_name")
        val source = item.optJSONObject("report_info")
        val gameType = item.text("game_type")
        val fileAddress = item.text("apk_url").ifBlank { item.text("download_url") }.toHttpUrlOrNull()
        val windowsApp = gameType == "7" || item.text("exe_download_url").isNotBlank() ||
            fileAddress?.encodedPath?.endsWith(".exe", true) == true ||
            source?.text("yyb_app_type") == "exe"
        if (!PACKAGE_NAME.matches(packageName) || name.isBlank() || windowsApp) return null
        return StoreApp(packageName, name, https(item.text("icon")), item.text("version_name"),
            item.text("apk_size").toLongOrNull()?.takeIf { it > 0 }, item.text("cate_name_new"),
            item.text("average_rating"), item.text("developer"), item.text("editor_intro"))
    }

    private suspend fun <T> fetch(request: Request, read: (Response) -> T): T = withContext(Dispatchers.IO) {
        suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) continuation.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = runCatching {
                        response.use {
                            if (!it.isSuccessful) throw IOException("应用宝请求失败（HTTP ${it.code}）")
                            read(it)
                        }
                    }
                    if (continuation.isActive) continuation.resumeWith(result)
                }
            })
        }
    }

    private companion object {
        val JSON_TYPE = "application/json".toMediaType()
        val PACKAGE_NAME = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")
        val SYSTEM_DATA = Regex("window\\.systemData\\s*=\\s*")
        val CONTENT_RANGE = Regex("bytes (\\d+)-(\\d+)/(\\d+)")
        val MD5 = Regex("[0-9a-fA-F]{32}")
        val ZIP_HEADER = byteArrayOf(0x50, 0x4b, 0x03, 0x04)

        fun https(value: String): String? = value.toHttpUrlOrNull()?.newBuilder()?.scheme("https")?.build()?.toString()
        fun JSONObject.text(key: String): String = if (isNull(key)) "" else optString(key)
        fun JSONArray?.objects() = (0 until (this?.length() ?: 0)).mapNotNull { this?.optJSONObject(it) }
    }
}
