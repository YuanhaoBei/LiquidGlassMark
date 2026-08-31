package com.autumn.liquidglass.photo.motion.spec

import com.autumn.liquidglass.MotionPhotoFormat
import com.autumn.liquidglass.MotionPhotoInfo
import com.autumn.liquidglass.Mp4TrailingBoxScanner
import java.io.File

internal object GoogleContainerLayoutSpec : MotionLayoutSpec {
    override val id = "GOOGLE_CONTAINER_DIRECTORY"
    override val format = MotionPhotoFormat.GOOGLE_CONTAINER

    override fun match(xmp: String, fileLength: Long, consumedLength: Long): VideoCandidate? {
        val items = parseContainerItems(xmp)
        val declaredVideoLength = items.declaredVideoLength ?: return null
        if (isOplusWithoutPrimaryLength(xmp, items)) return null

        if (declaredVideoLength <= 0L) {
            val candidateLength = declaredVideoLength.coerceAtLeast(1L)
            return VideoCandidate(
                format = format,
                offset = 0L,
                length = candidateLength,
                segments = segmentsOf(candidateLength),
                detectionError = "MotionPhoto Item 长度无效"
            )
        }

        // Primary 长度可用时按声明定位；缺失或为 0（vivo X300p 占位写法）
        // 时视频贴文件尾，交给 Reader 的 ftyp 校验兜底。
        val offset = if (items.hasPrimaryLength && items.primaryLength > 0L) {
            items.primaryLength + items.primaryPadding
        } else {
            fileLength - declaredVideoLength - items.motionPhotoPadding
        }
        return VideoCandidate(
            format = format,
            offset = offset,
            length = declaredVideoLength,
            segments = segmentsOf(declaredVideoLength)
        )
    }

    override fun rejectionDetail(xmp: String, fileLength: Long): String {
        val items = parseContainerItems(xmp)
        return when {
            items.declaredVideoLength == null -> "未找到 video/mp4 的 MotionPhoto Item"
            isOplusWithoutPrimaryLength(xmp, items) ->
                "Primary 缺失长度且带 OpCamera 签名，归属于 OPLUS 结构"
            items.declaredVideoLength != null && items.declaredVideoLength <= 0L ->
                "MotionPhoto Item 长度无效"
            else -> "视频段未能通过校验"
        }
    }

    override fun buildUpdatedXmp(context: XmpUpdateContext): String =
        ContainerXmpSupport.buildUpdatedXmp(
            staticJpegLength = context.staticJpegLength,
            removedXmpLength = context.removedXmpLength,
            exifSizeDelta = context.exifSizeDelta,
            videoLength = context.newVideoLength,
            originalXmp = context.originalXmp,
            standardVideoLength = null,
            insertMissingPrimaryLength = true
        )

    override fun extractVideoInternalData(videoFile: File, info: MotionPhotoInfo, cacheDir: File): VideoInternalData? {
        val scan = Mp4TrailingBoxScanner.scan(videoFile)
        if (!scan.hasTrailingBoxes) return null

        val trailingFile = File.createTempFile("vivo-uuid-boxes", ".bin", cacheDir)
        videoFile.inputStream().use { input ->
            var remaining = scan.standardLength
            val skipBuffer = ByteArray(128 * 1024)
            while (remaining > 0L) {
                val skipped = input.skip(minOf(remaining, skipBuffer.size.toLong()))
                if (skipped <= 0L) return null
                remaining -= skipped
            }
            trailingFile.outputStream().use { target ->
                input.copyTo(target)
            }
        }
        if (trailingFile.length() != scan.trailingLength) return null

        return VideoInternalData(
            standardVideoLength = scan.standardLength,
            preservedData = trailingFile
        )
    }
}
