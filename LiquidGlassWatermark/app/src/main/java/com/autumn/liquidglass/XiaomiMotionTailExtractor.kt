package com.autumn.liquidglass

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.InputStream

data class XiaomiMotionTail(
    val file: File,
    val length: Long
)

data class XiaomiMotionTailResult(
    val tail: XiaomiMotionTail?,
    val reason: String?
) {
    val diagnostic: String?
        get() = reason ?: "小米厂商尾部未找到，导出可能无法保留部分厂商相册识别信息"
}

object XiaomiMotionTailExtractor {
    private const val MaxPrimaryLength = 64L * 1024 * 1024

    fun extract(
        context: Context,
        sourceUri: Uri?,
        sourceFile: File?,
        motionInfo: MotionPhotoInfo,
        cacheDirectory: File
    ): XiaomiMotionTail? = extractDetailed(
        context = context,
        sourceUri = sourceUri,
        sourceFile = sourceFile,
        motionInfo = motionInfo,
        cacheDirectory = cacheDirectory
    ).tail

    fun extractDetailed(
        context: Context,
        sourceUri: Uri?,
        sourceFile: File?,
        motionInfo: MotionPhotoInfo,
        cacheDirectory: File
    ): XiaomiMotionTailResult {
        if (motionInfo.format != MotionPhotoFormat.XIAOMI_MICRO_VIDEO) {
            return XiaomiMotionTailResult(null, null)
        }
        if (motionInfo.videoOffset !in 3L..MaxPrimaryLength) {
            return XiaomiMotionTailResult(
                null,
                "小米主图偏移超出可检查范围：${motionInfo.videoOffset}"
            )
        }

        return try {
            val bytes = ByteArray(motionInfo.videoOffset.toInt())
            when {
                sourceFile != null -> sourceFile.inputStream().use { input ->
                    input.readFully(bytes)
                }
                sourceUri != null -> context.contentResolver.openInputStream(sourceUri).use { input ->
                    if (input == null) error("无法打开原照片输入流")
                    input.readFully(bytes)
                }
                else -> error("缺少原照片快照")
            }

            val boundary = indexOf(bytes, byteArrayOf(0xff.toByte(), 0xd9.toByte(), 0xff.toByte(), 0xd8.toByte()))
                ?: return XiaomiMotionTailResult(
                    null,
                    "未找到 FFD9FFD8 边界；可能没有小米私有尾部或边界不符合预期"
                )
            val tailStart = boundary + 2
            val tailLength = bytes.size - tailStart
            if (tailLength <= 0 || tailLength > motionInfo.videoOffset) {
                return XiaomiMotionTailResult(null, "小米私有尾部长度无效：$tailLength")
            }

            val output = File.createTempFile("xiaomi-motion-tail", ".bin", cacheDirectory)
            output.outputStream().use { stream ->
                stream.write(bytes, tailStart, tailLength)
            }
            XiaomiMotionTailResult(XiaomiMotionTail(output, tailLength.toLong()), null)
        } catch (_: Exception) {
            XiaomiMotionTailResult(
                null,
                "读取小米私有尾部失败；不能确认是否可以完整保留厂商相册识别数据"
            )
        }
    }

    private fun InputStream.readFully(target: ByteArray) {
        var position = 0
        while (position < target.size) {
            val count = read(target, position, target.size - position)
            if (count < 0) error("照片数据提前结束")
            position += count
        }
    }

    private fun indexOf(source: ByteArray, pattern: ByteArray): Int? {
        if (pattern.isEmpty() || source.size < pattern.size) return null
        for (index in 0..source.size - pattern.size) {
            var matched = true
            for (offset in pattern.indices) {
                if (source[index + offset] != pattern[offset]) {
                    matched = false
                    break
                }
            }
            if (matched) return index
        }
        return null
    }
}
