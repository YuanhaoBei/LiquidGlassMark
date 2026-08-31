package com.autumn.liquidglass

enum class MotionPhotoFormat(val displayName: String) {
    XIAOMI_MICRO_VIDEO("小米/红米"),
    GOOGLE_MICRO_VIDEO("Google Micro Video"),
    GOOGLE_CONTAINER("Google Container"),
    OPLUS_CONTAINER_WITHOUT_PRIMARY_LENGTH("OPPO/一加"),
    CONTAINER_WITH_GAINMAP_MISSING_PRIMARY_LENGTH("vivo")
}

enum class MotionPhotoStatus {
    RECOGNIZED,
    STATIC_PHOTO,
    INVALID
}

enum class PayloadSegmentKind {
    STANDARD_MP4,
    GAIN_MAP,
    VENDOR_TAIL
}

data class PayloadSegment(
    val kind: PayloadSegmentKind,
    val length: Long
) {
    val isVendorTail: Boolean get() = kind == PayloadSegmentKind.VENDOR_TAIL
}

data class MotionPhotoInfo(
    val format: MotionPhotoFormat,
    val fileLength: Long,
    val videoOffset: Long,
    val videoLength: Long,
    val mp4Brand: String,
    // segments 描述封面之后的完整载荷布局（GAIN_MAP 在视频段之外），见 VideoCandidate 注释
    val segments: List<PayloadSegment> = listOf(
        PayloadSegment(PayloadSegmentKind.STANDARD_MP4, videoLength)
    )
) {
    val videoEnd: Long get() = videoOffset + videoLength

    val mp4PayloadLength: Long
        get() = segments.first { it.kind == PayloadSegmentKind.STANDARD_MP4 }.length

    val trailingVendorDataLength: Long
        get() = segments.filter { it.isVendorTail }.sumOf { it.length }

    val gainMapLength: Long
        get() = segments
            .filter { it.kind == PayloadSegmentKind.GAIN_MAP }
            .sumOf { it.length }

    @Deprecated("保留给既有 JVM 测试的兼容构造；新代码请使用 segments 主构造")
    constructor(
        format: MotionPhotoFormat,
        fileLength: Long,
        videoOffset: Long,
        videoLength: Long,
        mp4Brand: String,
        mp4PayloadLength: Long = videoLength,
        trailingVendorDataLength: Long = 0L
    ) : this(
        format = format,
        fileLength = fileLength,
        videoOffset = videoOffset,
        videoLength = videoLength,
        mp4Brand = mp4Brand,
        segments = buildLegacySegments(mp4PayloadLength, trailingVendorDataLength)
    )

    private companion object {
        fun buildLegacySegments(
            mp4PayloadLength: Long,
            trailingVendorDataLength: Long
        ): List<PayloadSegment> {
            val segments = mutableListOf(
                PayloadSegment(PayloadSegmentKind.STANDARD_MP4, mp4PayloadLength)
            )
            if (trailingVendorDataLength > 0L) {
                segments += PayloadSegment(
                    PayloadSegmentKind.VENDOR_TAIL,
                    trailingVendorDataLength
                )
            }
            return segments
        }
    }
}

data class MotionPhotoParseResult(
    val status: MotionPhotoStatus,
    val info: MotionPhotoInfo? = null,
    val reason: String? = null,
    val detectedByFallback: Boolean = false
) {
    fun description(): String = when (status) {
        MotionPhotoStatus.RECOGNIZED -> {
            val detail = info ?: error("Recognized motion photo has no info")
            val method = if (detectedByFallback) "通用扫描" else detail.format.displayName
            "实况已识别：$method，视频 ${detail.videoLength} B，" +
                "起点 ${detail.videoOffset}"
        }
        MotionPhotoStatus.STATIC_PHOTO -> "静态照片：未发现 Motion Photo 元数据"
        MotionPhotoStatus.INVALID -> "实况识别失败：${reason ?: "文件结构无效"}"
    }
}
