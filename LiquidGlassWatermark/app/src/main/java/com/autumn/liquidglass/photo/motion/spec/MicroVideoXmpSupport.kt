package com.autumn.liquidglass.photo.motion.spec

import com.autumn.liquidglass.photo.xmp.XmpAttributes

internal object MicroVideoXmpSupport {

    fun buildUpdatedXmp(
        videoLength: Long,
        xiaomi: Boolean,
        originalXmp: String?,
        originalVideoLength: Long
    ): String {
        if (originalXmp != null) {
            val updated = XmpAttributes.replaceAttribute(
                source = originalXmp,
                name = "GCamera:MicroVideoOffset",
                value = videoLength
            )
            return if (xiaomi) {
                updateXiaomiPrivateReverseOffsets(
                    source = updated,
                    delta = videoLength - originalVideoLength
                )
            } else {
                updated
            }
        }

        val miNamespace = if (xiaomi) {
            """
                xmlns:MiCamera="http://ns.xiaomi.com/photos/1.0/camera/"
                MiCamera:XMPMeta=""
            """.trimIndent()
        } else {
            ""
        }

        return """
            <x:xmpmeta xmlns:x="adobe:ns:meta/">
              <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
                <rdf:Description rdf:about=""
                    xmlns:GCamera="http://ns.google.com/photos/1.0/camera/"
                    $miNamespace
                  GCamera:MicroVideoVersion="1"
                  GCamera:MicroVideo="1"
                  GCamera:MicroVideoOffset="$videoLength"
                  GCamera:MicroVideoPresentationTimestampUs="0"/>
              </rdf:RDF>
            </x:xmpmeta>
        """.trimIndent()
    }

    private fun updateXiaomiPrivateReverseOffsets(source: String, delta: Long): String {
        if (delta == 0L) return source

        val metaAttributeRegex = Regex("""(MiCamera:XMPMeta\s*=\s*")([^"]*)(")""")
        if (!metaAttributeRegex.containsMatchIn(source)) return source

        return metaAttributeRegex.replace(source) { attribute ->
            val offsetRegex = Regex("""(offset\s*=\s*&quot;)(\d+)(&quot;)""")
            val metadata = attribute.groupValues[2]
            if (!offsetRegex.containsMatchIn(metadata)) {
                attribute.value
            } else {
                val updatedMetadata = offsetRegex.replace(metadata) { offset ->
                    val originalOffset = offset.groupValues[2].toLongOrNull()
                        ?: error("MiCamera 私有 offset 无效")
                    val updatedOffset = originalOffset + delta
                    if (updatedOffset <= 0L) {
                        error("MiCamera 私有 offset 越界")
                    }
                    offset.groupValues[1] + updatedOffset + offset.groupValues[3]
                }
                attribute.groupValues[1] + updatedMetadata + attribute.groupValues[3]
            }
        }
    }
}
