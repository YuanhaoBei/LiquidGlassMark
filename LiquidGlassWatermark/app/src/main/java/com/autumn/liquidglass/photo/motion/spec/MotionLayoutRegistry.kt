package com.autumn.liquidglass.photo.motion.spec

import com.autumn.liquidglass.MotionPhotoFormat

/**
 * 实况结构注册表。顺序即匹配优先级：先匹配更具体的结构，再落到通用结构。
 */
object MotionLayoutRegistry {

    val specs: List<MotionLayoutSpec> = listOf(
        VivoContainerWithGainMapSpec,
        OplusContainerLayoutSpec,
        GoogleContainerLayoutSpec,
        XiaomiMicroVideoLayoutSpec,
        GoogleMicroVideoLayoutSpec
    )

    fun match(xmp: String, fileLength: Long, consumedLength: Long): VideoCandidate? =
        specs.firstNotNullOfOrNull { it.match(xmp, fileLength, consumedLength) }

    fun specFor(format: MotionPhotoFormat): MotionLayoutSpec =
        specs.first { it.format == format }

    fun explain(xmp: String, fileLength: Long, consumedLength: Long = 0L): List<SpecExplanation> =
        specs.map { it.explain(xmp, fileLength, consumedLength) }
}
