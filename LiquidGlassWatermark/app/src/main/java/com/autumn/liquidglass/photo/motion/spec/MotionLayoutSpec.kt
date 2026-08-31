package com.autumn.liquidglass.photo.motion.spec

import com.autumn.liquidglass.MotionPhotoFormat
import com.autumn.liquidglass.MotionPhotoInfo
import com.autumn.liquidglass.PayloadSegment
import com.autumn.liquidglass.PayloadSegmentKind
import java.io.File

/**
 * 识别出的“视频段在文件中的布局”。
 * [segments] 按文件顺序描述封面之后的完整载荷布局。
 * GAIN_MAP 段位于视频段之外（封面与视频之间）；
 * 其余段（标准 MP4 + 厂商尾巴）长度之和必须等于 [length]。
 */
data class VideoCandidate(
    val format: MotionPhotoFormat,
    val offset: Long,
    val length: Long,
    val segments: List<PayloadSegment>,
    val detectionError: String? = null
)

/**
 * 导出合成时，spec 重建 XMP 所需的全部输入。
 * [removedXmpLength] 是原 JPEG 内旧 XMP APP1 的总字节数，用于推导 Primary Item 长度。
 */
data class XmpUpdateContext(
    val sourceInfo: MotionPhotoInfo,
    val newVideoLength: Long,
    val originalXmp: String?,
    val staticJpegLength: Long,
    val removedXmpLength: Long,

    /**
     * 封面 EXIF 段被替换为源照片 EXIF 时的字节数差
     * （源 EXIF 大小 - 封面 EXIF 大小）。Primary Length 公式必须计入，
     * 否则重解析时视频定位会漂移。
     */
    val exifSizeDelta: Long = 0L
)

data class SpecExplanation(
    val specId: String,
    val matched: Boolean,
    val detail: String
)

/**
 * 视频段内部需要保留的厂商数据（在 MotionPhoto 声明长度之内，
 * 但位于标准 MP4 可解码范围之后）。
 * [standardVideoLength] 是标准 MP4 部分的字节数；Exporter 据此拆分视频，
 * 只对前 [standardVideoLength] 字节做 Media3 重编码，
 * 编码完成后将 [preservedData] 拼回。
 */
data class VideoInternalData(
    val standardVideoLength: Long,
    val preservedData: File
)

/**
 * 一个 Motion Photo 结构的完整描述：如何识别、视频段如何切分、导出时如何更新 XMP。
 * 新增厂商结构 = 新增一个实现 + 在 [MotionLayoutRegistry] 注册，不改动 Reader / Composer。
 */
interface MotionLayoutSpec {
    val id: String
    val format: MotionPhotoFormat

    /** 命中返回候选（可能带 [VideoCandidate.detectionError]），不命中返回 null。 */
    fun match(xmp: String, fileLength: Long, consumedLength: Long): VideoCandidate?

    /** 导出时基于原始 XMP 构建新的 XMP 文本。 */
    fun buildUpdatedXmp(context: XmpUpdateContext): String

    /**
     * 位于封面 JPEG 与视频之间的载荷，需要原样写回导出文件。
     * 典型示例：vivo/OPPO 的 HDR GainMap、小米的厂商私有尾部。
     * 返回 null 表示该格式没有需要保留的视频前载荷（默认行为）。
     */
    fun extractPreVideoPayload(sourceFile: File, info: MotionPhotoInfo, cacheDir: File): File? = null

    /**
     * 视频段内部（MotionPhoto 声明长度之内）需要保留的厂商数据。
     * 存在时，Exporter 将视频拆分为标准 MP4 和厂商数据两部分，
     * 仅对标准 MP4 部分做 Media3 重编码，编码完成后拼回厂商数据。
     * 返回 null 表示视频段可以整段交给 Media3 重编码（默认行为）。
     */
    fun extractVideoInternalData(videoFile: File, info: MotionPhotoInfo, cacheDir: File): VideoInternalData? = null

    fun explain(xmp: String, fileLength: Long, consumedLength: Long = 0L): SpecExplanation {
        val matched = match(xmp, fileLength, consumedLength) != null
        val detail = if (matched) {
            "命中，识别为 ${format.displayName}"
        } else {
            rejectionDetail(xmp, fileLength)
        }
        return SpecExplanation(id, matched, detail)
    }

    fun rejectionDetail(xmp: String, fileLength: Long): String = "特征不满足"
}

internal fun segmentsOf(
    mp4PayloadLength: Long,
    trailingLength: Long = 0L
): List<PayloadSegment> {
    val segments = mutableListOf(
        PayloadSegment(PayloadSegmentKind.STANDARD_MP4, mp4PayloadLength)
    )
    if (trailingLength > 0L) {
        segments += PayloadSegment(PayloadSegmentKind.VENDOR_TAIL, trailingLength)
    }
    return segments
}
