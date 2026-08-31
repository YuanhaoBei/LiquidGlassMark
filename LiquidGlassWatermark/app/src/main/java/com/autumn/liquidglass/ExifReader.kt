package com.autumn.liquidglass

import android.content.Context
import android.net.Uri
import java.io.File
import androidx.exifinterface.media.ExifInterface
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class PhotoMetadata(
    val model: String?,
    val datetime: String?,
    val exposure: Double?,
    val aperture: Double?,
    val focalLength: Double?,
    val iso: Int?,
    val location: String?
) {
    val hasUsefulValue: Boolean
        get() = model != null || datetime != null || exposure != null ||
            aperture != null || focalLength != null || iso != null || location != null
}

object ExifReader {
    fun read(context: Context, uri: Uri): PhotoMetadata {
        val exif = context.contentResolver.openInputStream(uri)?.use { ExifInterface(it) }
            ?: return empty()

        return read(exif)
    }

    fun read(file: File): PhotoMetadata {
        val exif = ExifInterface(file)
        return read(exif)
    }

    private fun read(exif: ExifInterface): PhotoMetadata {
        val model = exif.getAttribute(ExifInterface.TAG_MODEL)?.trim()?.takeIf { it.isNotEmpty() }
        val datetime = normalizeDate(
            exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)?.trim()
                ?: exif.getAttribute(ExifInterface.TAG_DATETIME)?.trim()
        )?.takeIf { it.isNotEmpty() }
        val exposure = exif.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, Double.NaN)
            .takeIf { !it.isNaN() && it > 0.0 }
        val aperture = exif.getAttributeDouble(ExifInterface.TAG_F_NUMBER, Double.NaN)
            .takeIf { !it.isNaN() && it > 0.0 }
        val focalLength = (
            exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, Double.NaN)
                .takeIf { !it.isNaN() && it > 0.0 }
                ?: exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, Double.NaN)
                    .takeIf { !it.isNaN() && it > 0.0 }
            )
        val iso = exif.getAttributeInt(ExifInterface.TAG_ISO_SPEED_RATINGS, 0).takeIf { it > 0 }

        return PhotoMetadata(
            model = model,
            datetime = datetime,
            exposure = exposure,
            aperture = aperture,
            focalLength = focalLength,
            iso = iso,
            location = formatLocation(exif)
        )
    }

    fun formatCamera(metadata: PhotoMetadata): String {
        val parts = buildList {
            metadata.focalLength?.let { add("${it.roundToInt()}mm") }
            metadata.aperture?.let { add("f/${trimNumber(it)}") }
            metadata.exposure?.let { exposure ->
                if (exposure >= 0.5) {
                    add("${trimNumber(exposure)}s")
                } else {
                    add("1/${(1 / exposure).roundToInt()}s")
                }
            }
            metadata.iso?.let { iso -> add("ISO$iso") }
        }
        return parts.joinToString(" ")
    }

    private fun empty() = PhotoMetadata(null, null, null, null, null, null, null)

    private fun normalizeDate(value: String?): String? {
        if (value.isNullOrEmpty()) return null
        val match = Regex("""^(\d{4}):(\d{2}):(\d{2})[ T](\d{2}):(\d{2})(?::(\d{2}))?""").find(value)
            ?: return value
        val groups = match.groupValues
        return "${groups[1]}.${groups[2]}.${groups[3]} ${groups[4]}:${groups[5]}:${groups[6].ifEmpty { "00" }}"
    }

    private fun formatLocation(exif: ExifInterface): String? {
        val coordinates = exif.latLong ?: return null
        val lat = coordinates[0]
        val lon = coordinates[1]
        val latRef = if (lat >= 0) "N" else "S"
        val lonRef = if (lon >= 0) "E" else "W"
        return "${formatDms(lat)}$latRef ${formatDms(lon)}$lonRef"
    }

    private fun formatDms(value: Double): String {
        val absolute = abs(value)
        val degrees = absolute.toInt()
        val minutes = ((absolute - degrees) * 60).toInt()
        val seconds = (((absolute - degrees) * 60 - minutes) * 60).roundToInt()
        return String.format(Locale.US, "%d°%02d'%02d\"", degrees, minutes, seconds)
    }

    private fun trimNumber(value: Double): String {
        if (value.roundToInt().toDouble() == value) return value.roundToInt().toString()
        return String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')
    }
}
