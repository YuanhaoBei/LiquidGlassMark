package com.autumn.liquidglass

import android.content.Context
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.lang.reflect.Modifier

object ExifPreserver {
    private val structuralTags = setOf(
        ExifInterface.TAG_STRIP_OFFSETS,
        ExifInterface.TAG_JPEG_INTERCHANGE_FORMAT,
        ExifInterface.TAG_JPEG_INTERCHANGE_FORMAT_LENGTH,
        ExifInterface.TAG_MAKER_NOTE,
        ExifInterface.TAG_DEVICE_SETTING_DESCRIPTION,
        ExifInterface.TAG_THUMBNAIL_IMAGE_WIDTH,
        ExifInterface.TAG_THUMBNAIL_IMAGE_LENGTH,
        ExifInterface.TAG_THUMBNAIL_ORIENTATION,
        ExifInterface.TAG_ORF_THUMBNAIL_IMAGE,
        ExifInterface.TAG_ORF_PREVIEW_IMAGE_START,
        ExifInterface.TAG_ORF_PREVIEW_IMAGE_LENGTH,
        ExifInterface.TAG_RW2_JPG_FROM_RAW
    )

    private val copyableTags: List<String> by lazy {
        ExifInterface::class.java.fields
            .filter { field ->
                field.type == String::class.java &&
                    Modifier.isStatic(field.modifiers) &&
                    field.name.startsWith("TAG_")
            }
            .mapNotNull { field -> field.get(null) as? String }
            .filterNot { it in structuralTags }
            .distinct()
    }

    fun copy(
        context: Context,
        sourceUri: Uri?,
        sourceFile: File?,
        destinationFile: File,
        outputWidth: Int,
        outputHeight: Int
    ): Int {
        val source = when {
            sourceUri != null -> context.contentResolver.openInputStream(sourceUri)?.use {
                ExifInterface(it)
            }
            sourceFile != null -> ExifInterface(sourceFile)
            else -> null
        } ?: return 0

        val destination = ExifInterface(destinationFile)
        var copiedCount = 0
        copyableTags.forEach { tag ->
            val value = source.getAttribute(tag) ?: return@forEach
            destination.setAttribute(tag, value)
            copiedCount++
        }

        // ImageDecoder returns an upright bitmap. Keeping the original orientation
        // would make the gallery rotate the exported image a second time.
        destination.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
        destination.setAttribute(ExifInterface.TAG_IMAGE_WIDTH, outputWidth.toString())
        destination.setAttribute(ExifInterface.TAG_IMAGE_LENGTH, outputHeight.toString())
        destination.setAttribute(ExifInterface.TAG_PIXEL_X_DIMENSION, outputWidth.toString())
        destination.setAttribute(ExifInterface.TAG_PIXEL_Y_DIMENSION, outputHeight.toString())
        destination.saveAttributes()
        return copiedCount
    }
}
