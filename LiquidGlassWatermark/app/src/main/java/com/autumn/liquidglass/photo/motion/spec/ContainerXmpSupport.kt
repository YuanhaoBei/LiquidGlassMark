package com.autumn.liquidglass.photo.motion.spec

import com.autumn.liquidglass.photo.jpeg.JPEG_XMP_HEADER_BYTES
import com.autumn.liquidglass.photo.xmp.XmpAttributes
import java.nio.charset.StandardCharsets

internal data class ContainerItemAttributes(
    val primaryLength: Long,
    val primaryPadding: Long,
    val hasPrimaryLength: Boolean,
    val declaredVideoLength: Long?,
    val motionPhotoPadding: Long,
    val gainMapLength: Long?
)

internal fun parseContainerItems(xmp: String): ContainerItemAttributes {
    val itemRegex = Regex("""<Container:Item\b[^>]*>""")
    var primaryLength = 0L
    var primaryPadding = 0L
    var hasPrimaryLength = false
    var videoLength: Long? = null
    var videoPadding = 0L
    var gainMapLength: Long? = null

    itemRegex.findAll(xmp).forEach { match ->
        val item = match.value
        val semantic = XmpAttributes.attribute(item, "Item:Semantic") ?: return@forEach
        when (semantic) {
            "Primary" -> {
                primaryLength = XmpAttributes.attribute(item, "Item:Length")?.toLongOrNull() ?: 0L
                primaryPadding = XmpAttributes.attribute(item, "Item:Padding")?.toLongOrNull() ?: 0L
                hasPrimaryLength = XmpAttributes.attribute(item, "Item:Length") != null
            }
            "MotionPhoto" -> {
                if (XmpAttributes.attribute(item, "Item:Mime") == "video/mp4") {
                    videoLength = XmpAttributes.attribute(item, "Item:Length")?.toLongOrNull()
                    videoPadding =
                        XmpAttributes.attribute(item, "Item:Padding")?.toLongOrNull() ?: 0L
                }
            }
            "GainMap" -> {
                if (XmpAttributes.attribute(item, "Item:Mime") == "image/jpeg") {
                    gainMapLength = XmpAttributes.attribute(item, "Item:Length")?.toLongOrNull()
                }
            }
        }
    }

    return ContainerItemAttributes(
        primaryLength = primaryLength,
        primaryPadding = primaryPadding,
        hasPrimaryLength = hasPrimaryLength,
        declaredVideoLength = videoLength,
        motionPhotoPadding = videoPadding,
        gainMapLength = gainMapLength
    )
}

internal fun isOplusWithoutPrimaryLength(xmp: String, items: ContainerItemAttributes): Boolean {
    return !items.hasPrimaryLength &&
        (xmp.contains("OpCamera:MotionPhotoOwner") || xmp.contains("xmlns:OpCamera="))
}

/**
 * Google Container 系结构的 XMP 重建。
 * Primary Item Length 依赖自身字节数，因此迭代收敛到稳定值。
 */
internal object ContainerXmpSupport {

    fun buildUpdatedXmp(
        staticJpegLength: Long,
        removedXmpLength: Long,
        exifSizeDelta: Long,
        videoLength: Long,
        originalXmp: String?,
        standardVideoLength: Long?,
        insertMissingPrimaryLength: Boolean,
        stripPrimaryLength: Boolean = false
    ): String {
        var primaryLength = 0L
        var lengthText = ""

        repeat(4) {
            val template = if (originalXmp == null) {
                containerXmpTemplate(primaryLength, videoLength)
            } else {
                val preparedXmp = if (insertMissingPrimaryLength) {
                    ensurePrimaryItemHasLength(originalXmp)
                } else {
                    originalXmp
                }
                updateContainerXmp(
                    preparedXmp,
                    primaryLength,
                    videoLength,
                    standardVideoLength,
                    stripPrimaryLength
                )
            }
            val packetLength = template.toByteArray(StandardCharsets.UTF_8).size +
                JPEG_XMP_HEADER_BYTES.size + 4
            primaryLength =
                staticJpegLength - removedXmpLength + exifSizeDelta + packetLength
            val nextLengthText = primaryLength.toString()
            if (nextLengthText == lengthText) return@repeat
            lengthText = nextLengthText
        }

        return if (originalXmp == null) {
            containerXmpTemplate(primaryLength, videoLength)
        } else {
            val preparedXmp = if (insertMissingPrimaryLength) {
                ensurePrimaryItemHasLength(originalXmp)
            } else {
                originalXmp
            }
            updateContainerXmp(
                preparedXmp,
                primaryLength,
                videoLength,
                standardVideoLength,
                stripPrimaryLength
            )
        }
    }

    private fun ensurePrimaryItemHasLength(source: String): String {
        val itemRegex = Regex("""<Container:Item\b[^>]*>""")
        return itemRegex.replace(source) { match ->
            val item = match.value
            if (
                XmpAttributes.attribute(item, "Item:Semantic") != "Primary" ||
                XmpAttributes.attribute(item, "Item:Length") != null
            ) {
                item
            } else {
                item.replace(Regex("""(Item:Semantic\s*=\s*"Primary")""")) {
                    it.groupValues[1] + """ Item:Length="0""""
                }
            }
        }
    }

    private fun updateContainerXmp(
        source: String,
        primaryLength: Long,
        videoLength: Long,
        standardVideoLength: Long? = null,
        stripPrimaryLength: Boolean = false
    ): String {
        val itemRegex = Regex("""<Container:Item\b[^>]*>""")
        val result = itemRegex.replace(source) { match ->
            val item = match.value
            when (XmpAttributes.attribute(item, "Item:Semantic")) {
                "Primary" -> when {
                    stripPrimaryLength ->
                        item.replace(Regex("""\s*Item:Length="[^"]*""""), "")
                    XmpAttributes.attribute(item, "Item:Length") != null ->
                        XmpAttributes.replaceAttribute(
                            source = item,
                            name = "Item:Length",
                            value = primaryLength
                        )
                    else -> item
                }
                "MotionPhoto" -> XmpAttributes.replaceAttribute(
                    source = item,
                    name = "Item:Length",
                    value = videoLength
                )
                else -> item
            }
        }
        return if (standardVideoLength == null) {
            result
        } else {
            XmpAttributes.replaceAttribute(
                source = result,
                name = "OpCamera:VideoLength",
                value = standardVideoLength
            )
        }
    }

    private fun containerXmpTemplate(primaryLength: Long, videoLength: Long): String {
        return """
            <x:xmpmeta xmlns:x="adobe:ns:meta/">
              <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
                <rdf:Description rdf:about=""
                    xmlns:Container="http://ns.google.com/photos/1.0/container/"
                    xmlns:Item="http://ns.google.com/photos/1.0/container/item/">
                  <Container:Directory>
                    <rdf:Seq>
                      <rdf:li rdf:parseType="Resource">
                        <Container:Item Item:Mime="image/jpeg" Item:Semantic="Primary"
                            Item:Length="$primaryLength" Item:Padding="0"/>
                      </rdf:li>
                      <rdf:li rdf:parseType="Resource">
                        <Container:Item Item:Mime="video/mp4" Item:Semantic="MotionPhoto"
                            Item:Length="$videoLength" Item:Padding="0"/>
                      </rdf:li>
                    </rdf:Seq>
                  </Container:Directory>
                </rdf:Description>
              </rdf:RDF>
            </x:xmpmeta>
        """.trimIndent()
    }
}
