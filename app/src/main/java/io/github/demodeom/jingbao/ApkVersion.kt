package io.github.demodeom.jingbao

import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder.LITTLE_ENDIAN
import java.util.zip.CRC32
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream

data class ApkRange(val start: Long, val end: Long, val total: Long, val etag: String?, val bytes: ByteArray)

object ApkVersion {
    const val MAX_RANGE = 4 * 1024 * 1024
    private const val TAIL = 65_557
    private val manifestName = "AndroidManifest.xml".encodeToByteArray()

    suspend fun read(packageName: String, fetch: suspend (String, String?) -> ApkRange): Long {
        val tail = fetch("-$TAIL", null)
        check(tail.end == tail.total - 1 && tail.start == maxOf(0, tail.total - TAIL))
        val etag = tail.etag?.takeIf { it.startsWith('"') && it.endsWith('"') }
            ?: throw IOException("APK CDN 未提供可验证的文件版本")

        suspend fun bytes(start: Long, size: Int): ByteArray {
            val end = start + size - 1
            check(start >= 0 && size in 1..MAX_RANGE && end < tail.total)
            if (start >= tail.start) {
                val offset = (start - tail.start).toInt()
                return tail.bytes.copyOfRange(offset, offset + size)
            }
            val part = fetch("$start-$end", etag)
            check(part.start == start && part.end == end && part.total == tail.total && part.etag == etag)
            return part.bytes
        }

        val end = tail.bytes.buffer()
        val eocd = (end.limit() - 22 downTo 0).firstOrNull {
            end.getInt(it) == 0x06054b50 && it + 22 + end.u16(it + 20) == end.limit()
        } ?: throw IOException("找不到 APK ZIP 目录")
        val entries = end.u16(eocd + 10)
        check(end.u16(eocd + 4) == 0 && end.u16(eocd + 6) == 0 && entries != 0xffff)
        val directory = bytes(end.u32(eocd + 16), end.getInt(eocd + 12)).buffer()
        var offset = 0
        repeat(entries) {
            check(directory.getInt(offset) == 0x02014b50)
            val nameSize = directory.u16(offset + 28)
            val name = ByteArray(nameSize)
            directory.duplicate().apply { position(offset + 46) }.get(name)
            if (name.contentEquals(manifestName)) {
                val local = directory.u32(offset + 42)
                val header = bytes(local, 30 + manifestName.size).buffer()
                check(header.getInt(0) == 0x04034b50 && header.u16(26) == manifestName.size)
                check(header.array().copyOfRange(30, header.limit()).contentEquals(manifestName))
                val compression = directory.u16(offset + 10)
                val expanded = directory.getInt(offset + 24)
                check(expanded in 1..MAX_RANGE && header.u16(8) == compression)
                val raw = bytes(local + 30 + manifestName.size + header.u16(28), directory.getInt(offset + 20))
                val xml = when (compression) {
                    0 -> raw
                    8 -> {
                        val inflater = Inflater(true)
                        try { InflaterInputStream(raw.inputStream(), inflater).use { it.readUpTo(expanded + 1) } }
                        finally { inflater.end() }
                    }
                    else -> throw IOException("APK Manifest 压缩格式不受支持")
                }
                check(xml.size == expanded && CRC32().apply { update(xml) }.value == directory.u32(offset + 16))
                return manifest(xml.buffer(), packageName)
            }
            offset += 46 + nameSize + directory.u16(offset + 30) + directory.u16(offset + 32)
        }
        throw IOException("APK 缺少 Manifest")
    }

    private fun manifest(xml: ByteBuffer, expectedPackage: String): Long {
        check(xml.u16(0) == 3 && xml.getInt(4) == xml.limit())
        var chunk = xml.u16(2)
        var pool = -1
        fun string(index: Int): String {
            check(pool >= 0 && index in 0 until xml.getInt(pool + 8))
            val end = pool + xml.getInt(pool + 4)
            val table = pool + xml.u16(pool + 2)
            var at = pool + xml.getInt(pool + 20) + xml.getInt(table + 4 * index)
            check(at in table until end)
            val utf8 = xml.getInt(pool + 16) and 0x100 != 0
            fun length8(): Int {
                val first = xml.get(at++).toInt() and 255
                return if (first < 128) first else ((first and 127) shl 8) or (xml.get(at++).toInt() and 255)
            }
            val size = if (utf8) {
                length8()
                length8()
            } else {
                val first = xml.u16(at)
                at += 2
                check(first < 0x8000)
                first * 2
            }
            check(at + size <= end)
            return String(xml.array(), at, size, if (utf8) Charsets.UTF_8 else Charsets.UTF_16LE)
        }

        while (chunk + 8 <= xml.limit()) {
            val size = xml.getInt(chunk + 4)
            check(size in 8..(xml.limit() - chunk))
            when (xml.u16(chunk)) {
                1 -> pool = chunk
                0x102 -> {
                    check(string(xml.getInt(chunk + 20)) == "manifest")
                    val first = chunk + 16 + xml.u16(chunk + 24)
                    val stride = xml.u16(chunk + 26)
                    val count = xml.u16(chunk + 28)
                    check(stride >= 20 && first + stride.toLong() * count <= chunk + size)
                    var pkg = ""
                    var version = -1L
                    var major = 0L
                    repeat(count) { index ->
                        val at = first + index * stride
                        val namespace = xml.getInt(at)
                        val name = string(xml.getInt(at + 4))
                        val type = xml.get(at + 15).toInt() and 255
                        if (namespace == -1 && name == "package" && type == 3) pkg = string(xml.getInt(at + 16))
                        if (namespace >= 0 && type in 0x10..0x11 && string(namespace) == "http://schemas.android.com/apk/res/android") {
                            when (name) {
                                "versionCode" -> version = xml.u32(at + 16)
                                "versionCodeMajor" -> major = xml.u32(at + 16)
                            }
                        }
                    }
                    check(pkg == expectedPackage && version >= 0 && major <= Int.MAX_VALUE)
                    return (major shl 32) or version
                }
            }
            chunk += size
        }
        throw IOException("无法读取 APK 版本号")
    }

    private fun ByteArray.buffer() = ByteBuffer.wrap(this).order(LITTLE_ENDIAN)
    private fun ByteBuffer.u16(offset: Int) = getShort(offset).toInt() and 0xffff
    private fun ByteBuffer.u32(offset: Int) = getInt(offset).toLong() and 0xffffffffL
}

internal fun InputStream.readUpTo(limit: Int): ByteArray {
    val output = ByteArray(limit)
    var offset = 0
    while (offset < limit) {
        val count = read(output, offset, limit - offset)
        if (count < 0) break
        offset += count
    }
    return if (offset == limit) output else output.copyOf(offset)
}
