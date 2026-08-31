package com.autumn.liquidglass

import java.io.File

enum class MetadataReadStatus {
    PRESENT,
    ABSENT,
    READ_FAILED
}

data class MetadataValue<out T>(
    val status: MetadataReadStatus,
    val value: T? = null,
    val reason: String? = null
) {
    val issue: String?
        get() = when (status) {
            MetadataReadStatus.PRESENT -> null
            MetadataReadStatus.ABSENT -> reason ?: "字段缺失"
            MetadataReadStatus.READ_FAILED -> reason ?: "读取失败"
        }
}

data class SourceMetadataRead(
    val file: File,
    val xmp: MetadataValue<String>,
    val exifSegment: MetadataValue<ByteArray>
) {
    val liveCriticalIssues: List<String>
        get() = listOfNotNull(xmp.issue?.let { "XMP：$it" })

    val warnings: List<String>
        get() = listOfNotNull(exifSegment.issue?.let { "EXIF APP1：$it" })
}
