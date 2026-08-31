package com.autumn.liquidglass

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest

data class OpaquePayloadSplit(
    val standardVideo: File,
    val vendorTail: File,
    val standardVideoSha256: String,
    val vendorTailSha256: String
)

data class OpaquePayloadCombined(
    val file: File,
    val sha256: String
)

object OpaqueMotionPayload {
    private const val BufferSize = 128 * 1024

    fun split(
        opaquePayload: File,
        standardVideoLength: Long,
        cacheDirectory: File
    ): OpaquePayloadSplit {
        require(opaquePayload.isFile) { "原始 Motion 数据不存在" }
        require(
            standardVideoLength > 0L &&
                standardVideoLength < opaquePayload.length()
        ) { "OPLUS 标准 MP4 与私有尾部长度无效" }

        val standardVideo = File.createTempFile("oplus-video-", ".mp4", cacheDirectory)
        val vendorTail = File.createTempFile("oplus-tail-", ".bin", cacheDirectory)
        try {
            opaquePayload.inputStream().use { source ->
                copyExactly(source, standardVideo.outputStream(), standardVideoLength)
                copyRemaining(source, vendorTail.outputStream())
            }

            if (standardVideo.length() != standardVideoLength) {
                error("OPLUS 标准 MP4 提取长度不匹配")
            }
            return OpaquePayloadSplit(
                standardVideo = standardVideo,
                vendorTail = vendorTail,
                standardVideoSha256 = sha256(standardVideo),
                vendorTailSha256 = sha256(vendorTail)
            )
        } catch (error: Exception) {
            standardVideo.delete()
            vendorTail.delete()
            throw IllegalStateException("OPLUS Motion 载荷拆分失败：${error.message}", error)
        }
    }

    fun combine(
        standardVideo: File,
        vendorTail: File,
        output: File
    ): OpaquePayloadCombined {
        require(standardVideo.isFile && standardVideo.length() > 0L) { "重编码视频不存在或为空" }
        require(vendorTail.isFile && vendorTail.length() > 0L) { "OPPO/一加私有尾部为空" }

        output.delete()
        try {
            FileOutputStream(output).use { target ->
                standardVideo.inputStream().use { it.copyTo(target) }
                vendorTail.inputStream().use { it.copyTo(target) }
                target.flush()
            }
            return OpaquePayloadCombined(output, sha256(output))
        } catch (error: Exception) {
            output.delete()
            throw IllegalStateException("OPLUS Motion 载荷合并失败：${error.message}", error)
        }
    }

    private fun copyExactly(source: java.io.InputStream, target: java.io.OutputStream, count: Long) {
        var remaining = count
        val buffer = ByteArray(BufferSize)
        while (remaining > 0L) {
            val requested = minOf(buffer.size.toLong(), remaining).toInt()
            val copied = source.read(buffer, 0, requested)
            if (copied < 0) error("输入数据提前结束")
            target.write(buffer, 0, copied)
            remaining -= copied
        }
    }

    private fun copyRemaining(source: java.io.InputStream, target: java.io.OutputStream) {
        val buffer = ByteArray(BufferSize)
        while (true) {
            val copied = source.read(buffer)
            if (copied < 0) return
            target.write(buffer, 0, copied)
        }
    }

    private fun sha256(file: File): String {
        FileInputStream(file).use { source ->
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(BufferSize)
            while (true) {
                val copied = source.read(buffer)
                if (copied < 0) break
                digest.update(buffer, 0, copied)
            }
            return digest.digest().joinToString("") { byte ->
                (byte.toInt() and 0xff).toString(16).padStart(2, '0')
            }
        }
    }
}
