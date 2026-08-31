package com.autumn.liquidglass.photo.motion.spec

import com.autumn.liquidglass.MotionPhotoFormat
import com.autumn.liquidglass.MotionPhotoInfo
import com.autumn.liquidglass.photo.xmp.XmpAttributes
import java.io.File

internal fun hasXiaomiNamespace(xmp: String): Boolean =
    xmp.contains("xmlns:MiCamera=") || xmp.contains("MiCamera:XMPMeta=")

internal fun microVideoCandidate(
    format: MotionPhotoFormat,
    fileLength: Long,
    consumedLength: Long,
    declaredTailLength: Long
): VideoCandidate {
    if (declaredTailLength <= 0L) {
        return VideoCandidate(
            format = format,
            offset = 0L,
            length = 0L,
            segments = emptyList(),
            detectionError = "MicroVideoOffset 必须是正数"
        )
    }
    val videoOffset = fileLength - declaredTailLength
    if (videoOffset <= consumedLength) {
        return VideoCandidate(
            format = format,
            offset = videoOffset,
            length = declaredTailLength,
            segments = emptyList(),
            detectionError = "视频段起点落在 JPEG 元数据内"
        )
    }
    return VideoCandidate(
        format = format,
        offset = videoOffset,
        length = declaredTailLength,
        segments = segmentsOf(declaredTailLength)
    )
}

internal object XiaomiMicroVideoLayoutSpec : MotionLayoutSpec {
    override val id = "MICRO_VIDEO_WITH_XIAOMI_NAMESPACE"
    override val format = MotionPhotoFormat.XIAOMI_MICRO_VIDEO

    override fun match(xmp: String, fileLength: Long, consumedLength: Long): VideoCandidate? {
        val declaredTailLength = XmpAttributes.attribute(xmp, "GCamera:MicroVideoOffset")
            ?.toLongOrNull()
            ?: return null
        if (!hasXiaomiNamespace(xmp)) return null
        return microVideoCandidate(format, fileLength, consumedLength, declaredTailLength)
    }

    override fun rejectionDetail(xmp: String, fileLength: Long): String {
        val hasOffset = XmpAttributes.attribute(xmp, "GCamera:MicroVideoOffset") != null
        return when {
            !hasOffset -> "未找到 GCamera:MicroVideoOffset"
            else -> "找到 MicroVideoOffset，但缺少小米 MiCamera namespace"
        }
    }

    override fun buildUpdatedXmp(context: XmpUpdateContext): String =
        MicroVideoXmpSupport.buildUpdatedXmp(
            videoLength = context.newVideoLength,
            xiaomi = true,
            originalXmp = context.originalXmp,
            originalVideoLength = context.sourceInfo.videoLength
        )

    override fun extractPreVideoPayload(sourceFile: File, info: MotionPhotoInfo, cacheDir: File): File? {
        if (info.videoOffset <= 0L || info.videoOffset > sourceFile.length()) return null

        val bytes = ByteArray(info.videoOffset.toInt())
        sourceFile.inputStream().use { input ->
            var read = 0L
            while (read < bytes.size) {
                val count = input.read(bytes, read.toInt(), bytes.size - read.toInt())
                if (count < 0) return null
                read += count
            }
        }

        val boundary = indexOfBytes(bytes, byteArrayOf(0xff.toByte(), 0xd9.toByte(), 0xff.toByte(), 0xd8.toByte()))
            ?: return null
        val tailStart = boundary + 2
        val tailLength = bytes.size - tailStart
        if (tailLength <= 0) return null

        val tailFile = File.createTempFile("xiaomi-tail-spec", ".bin", cacheDir)
        tailFile.outputStream().use { output ->
            output.write(bytes, tailStart, tailLength)
        }
        return tailFile
    }

    private fun indexOfBytes(data: ByteArray, pattern: ByteArray): Int? {
        outer@ for (i in 0..data.size - pattern.size) {
            for (j in pattern.indices) {
                if (data[i + j] != pattern[j]) continue@outer
            }
            return i
        }
        return null
    }
}

internal object GoogleMicroVideoLayoutSpec : MotionLayoutSpec {
    override val id = "MICRO_VIDEO"
    override val format = MotionPhotoFormat.GOOGLE_MICRO_VIDEO

    override fun match(xmp: String, fileLength: Long, consumedLength: Long): VideoCandidate? {
        val declaredTailLength = XmpAttributes.attribute(xmp, "GCamera:MicroVideoOffset")
            ?.toLongOrNull()
            ?: return null
        return microVideoCandidate(format, fileLength, consumedLength, declaredTailLength)
    }

    override fun rejectionDetail(xmp: String, fileLength: Long): String =
        "未找到 GCamera:MicroVideoOffset"

    override fun buildUpdatedXmp(context: XmpUpdateContext): String =
        MicroVideoXmpSupport.buildUpdatedXmp(
            videoLength = context.newVideoLength,
            xiaomi = false,
            originalXmp = context.originalXmp,
            originalVideoLength = context.sourceInfo.videoLength
        )
}
