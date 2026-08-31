package com.autumn.liquidglass.photo.motion.spec

import com.autumn.liquidglass.MotionPhotoFormat
import com.autumn.liquidglass.MotionPhotoInfo
import com.autumn.liquidglass.photo.xmp.XmpAttributes
import java.io.File

internal object OplusContainerLayoutSpec : MotionLayoutSpec {
    override val id = "CONTAINER_MISSING_PRIMARY_LENGTH_WITH_OPCAMERA_LENGTH"
    override val format = MotionPhotoFormat.OPLUS_CONTAINER_WITHOUT_PRIMARY_LENGTH

    override fun match(xmp: String, fileLength: Long, consumedLength: Long): VideoCandidate? {
        val items = parseContainerItems(xmp)
        val declaredVideoLength = items.declaredVideoLength ?: return null
        if (!isOplusWithoutPrimaryLength(xmp, items)) return null

        val opCameraVideoLength = XmpAttributes.attribute(xmp, "OpCamera:VideoLength")
            ?.toLongOrNull()
        val detectionError = when {
            declaredVideoLength <= 0L -> "OPLUS Motion 数据长度无效"
            opCameraVideoLength == null ->
                "缺少 OPLUS 标准 MP4 长度字段：OpCamera:VideoLength"
            opCameraVideoLength <= 0L || opCameraVideoLength > declaredVideoLength ->
                "OPLUS 标准 MP4 长度越界"
            else -> null
        }

        val offset = if (items.hasPrimaryLength && items.primaryLength > 0L) {
            items.primaryLength + items.primaryPadding
        } else {
            fileLength - declaredVideoLength
        }
        val standardMp4Length = opCameraVideoLength ?: 0L
        val trailingLength = (declaredVideoLength - standardMp4Length).coerceAtLeast(0L)

        return VideoCandidate(
            format = format,
            offset = offset,
            length = declaredVideoLength,
            segments = segmentsOf(standardMp4Length, trailingLength),
            detectionError = detectionError
        )
    }

    override fun rejectionDetail(xmp: String, fileLength: Long): String {
        val items = parseContainerItems(xmp)
        return when {
            items.declaredVideoLength == null -> "未找到 video/mp4 的 MotionPhoto Item"
            items.hasPrimaryLength -> "Primary 已带 Length，归属于通用 Google Container 结构"
            else -> "缺少 OpCamera MotionPhotoOwner 签名"
        }
    }

    override fun buildUpdatedXmp(context: XmpUpdateContext): String {
        val originalXmp = requireNotNull(context.originalXmp) {
            "OPLUS Container 缺少原始 XMP，无法保留私有字段"
        }
        val mediaDelta = context.newVideoLength - context.sourceInfo.videoLength
        val standardVideoLength = context.sourceInfo.mp4PayloadLength + mediaDelta
        require(standardVideoLength > 0L) { "OPLUS 标准 MP4 长度计算无效" }
        require(standardVideoLength <= context.newVideoLength) {
            "OPLUS 标准 MP4 长度超过 Motion 数据"
        }

        return ContainerXmpSupport.buildUpdatedXmp(
            staticJpegLength = context.staticJpegLength,
            removedXmpLength = context.removedXmpLength,
            exifSizeDelta = context.exifSizeDelta,
            videoLength = context.newVideoLength,
            originalXmp = originalXmp,
            standardVideoLength = standardVideoLength,
            insertMissingPrimaryLength = false
        )
    }

    override fun extractVideoInternalData(videoFile: File, info: MotionPhotoInfo, cacheDir: File): VideoInternalData? {
        val tailLength = info.trailingVendorDataLength
        if (tailLength <= 0L) return null

        val tailStart = info.mp4PayloadLength
        if (tailStart + tailLength > videoFile.length()) return null

        val tailFile = File.createTempFile("oplus-tail-spec", ".bin", cacheDir)
        videoFile.inputStream().use { input ->
            var remaining = tailStart
            val skipBuffer = ByteArray(128 * 1024)
            while (remaining > 0L) {
                val skipped = input.skip(minOf(remaining, skipBuffer.size.toLong()))
                if (skipped <= 0L) return null
                remaining -= skipped
            }
            tailFile.outputStream().use { target ->
                var left = tailLength
                val buffer = ByteArray(128 * 1024)
                while (left > 0L) {
                    val read = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
                    if (read < 0) return null
                    target.write(buffer, 0, read)
                    left -= read
                }
            }
        }
        if (tailFile.length() != tailLength) return null
        return VideoInternalData(
            standardVideoLength = info.mp4PayloadLength,
            preservedData = tailFile
        )
    }
}
