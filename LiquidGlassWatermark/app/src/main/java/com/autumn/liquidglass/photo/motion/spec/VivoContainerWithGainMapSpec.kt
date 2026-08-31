package com.autumn.liquidglass.photo.motion.spec

import com.autumn.liquidglass.MotionPhotoFormat
import com.autumn.liquidglass.MotionPhotoInfo
import com.autumn.liquidglass.Mp4TrailingBoxScanner
import com.autumn.liquidglass.PayloadSegment
import com.autumn.liquidglass.PayloadSegmentKind
import com.autumn.liquidglass.photo.xmp.XmpAttributes
import java.io.File

/**
 * Google Container 三段式结构：Primary + GainMap + MotionPhoto。
 * 文件布局为 [主 JPEG][GainMap JPEG][MP4]，视频贴文件尾。
 * 首次发现于 vivo X300s（XMP 带 VCamera 私有字段），但匹配只看结构特征：
 * 只要存在 GainMap Item 就由本 spec 认领（Primary 长度可用时按顺序布局
 * 定位视频），保证导出往返后分类不漂移；OPPO Reno14（Primary 写占位 0
 * 且带 OpCamera:VideoLength 尾段）同样适用，私有字段经 originalXmp 原样保留。
 */
object VivoContainerWithGainMapSpec : MotionLayoutSpec {
    override val id = "CONTAINER_WITH_GAINMAP_MISSING_PRIMARY_LENGTH"
    override val format = MotionPhotoFormat.CONTAINER_WITH_GAINMAP_MISSING_PRIMARY_LENGTH

    override fun match(xmp: String, fileLength: Long, consumedLength: Long): VideoCandidate? {
        val items = parseContainerItems(xmp)
        val declaredVideoLength = items.declaredVideoLength ?: return null
        val gainMapLength = items.gainMapLength ?: return null

        val opCameraVideoLength =
            XmpAttributes.attribute(xmp, "OpCamera:VideoLength")?.toLongOrNull()
        val detectionError = when {
            declaredVideoLength <= 0L -> "MotionPhoto Item 长度无效"
            gainMapLength <= 0L -> "GainMap Item 长度无效"
            opCameraVideoLength != null &&
                (opCameraVideoLength <= 0L || opCameraVideoLength > declaredVideoLength) ->
                "OpCamera 标准 MP4 长度越界"
            else -> null
        }

        val primaryUsable = items.hasPrimaryLength && items.primaryLength > 0L
        val offset = if (primaryUsable) {
            items.primaryLength + items.primaryPadding + gainMapLength
        } else {
            fileLength - declaredVideoLength - items.motionPhotoPadding
        }
        val standardMp4Length =
            if (opCameraVideoLength != null && opCameraVideoLength > 0L &&
                opCameraVideoLength <= declaredVideoLength
            ) opCameraVideoLength else declaredVideoLength
        val trailingLength = declaredVideoLength - standardMp4Length
        val segments = buildList {
            add(PayloadSegment(PayloadSegmentKind.GAIN_MAP, gainMapLength))
            add(PayloadSegment(PayloadSegmentKind.STANDARD_MP4, standardMp4Length))
            if (trailingLength > 0L) {
                add(PayloadSegment(PayloadSegmentKind.VENDOR_TAIL, trailingLength))
            }
        }

        return VideoCandidate(
            format = format,
            offset = offset,
            length = declaredVideoLength,
            segments = segments,
            detectionError = detectionError
        )
    }

    override fun extractPreVideoPayload(sourceFile: File, info: MotionPhotoInfo, cacheDir: File): File? {
        val length = info.gainMapLength
        if (length <= 0L) return null
        val start = info.videoOffset - length
        if (start < 0L || start + length > sourceFile.length()) return null

        val output = File.createTempFile("gainmap-spec", ".jpg", cacheDir)
        sourceFile.inputStream().use { input ->
            var remaining = start
            val skipBuffer = ByteArray(128 * 1024)
            while (remaining > 0L) {
                val skipped = input.skip(minOf(remaining, skipBuffer.size.toLong()))
                if (skipped <= 0L) return null
                remaining -= skipped
            }
            output.outputStream().use { target ->
                var left = length
                val buffer = ByteArray(128 * 1024)
                while (left > 0L) {
                    val read = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
                    if (read < 0) return null
                    target.write(buffer, 0, read)
                    left -= read
                }
            }
        }
        if (output.length() != length) return null
        return output
    }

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

    override fun rejectionDetail(xmp: String, fileLength: Long): String {
        val items = parseContainerItems(xmp)
        return when {
            items.declaredVideoLength == null -> "未找到 video/mp4 的 MotionPhoto Item"
            items.gainMapLength == null -> "未找到 image/jpeg 的 GainMap Item"
            else -> "视频段未能通过校验"
        }
    }

    override fun buildUpdatedXmp(context: XmpUpdateContext): String {
        val originalXmp = requireNotNull(context.originalXmp) {
            "GainMap Container 缺少原始 XMP，无法保留 GainMap 与私有字段"
        }
        val standardVideoLength = if (context.sourceInfo.trailingVendorDataLength > 0L) {
            val mediaDelta = context.newVideoLength - context.sourceInfo.videoLength
            val updated = context.sourceInfo.mp4PayloadLength + mediaDelta
            require(updated > 0L) { "OpCamera 标准 MP4 长度计算无效" }
            require(updated <= context.newVideoLength) { "OpCamera 标准 MP4 长度超过 Motion 数据" }
            updated
        } else {
            null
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
}
