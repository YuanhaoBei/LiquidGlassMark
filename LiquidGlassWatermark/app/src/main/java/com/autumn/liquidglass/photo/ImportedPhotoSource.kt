package com.autumn.liquidglass.photo

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.autumn.liquidglass.ExifReader
import com.autumn.liquidglass.ExtractedMotionVideo
import com.autumn.liquidglass.MotionPhotoParseResult
import com.autumn.liquidglass.MotionPhotoReader
import com.autumn.liquidglass.MotionPhotoStatus
import com.autumn.liquidglass.MotionVideoExtractor
import com.autumn.liquidglass.PhotoMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ImportedPhoto(
    val file: File,
    val metadata: PhotoMetadata,
    val motion: MotionPhotoParseResult,
    val video: ExtractedMotionVideo?,
    val videoError: String?,
    val metadataIssues: List<String> = emptyList()
) {
    val hasLiveVideo: Boolean
        get() = motion.status == MotionPhotoStatus.RECOGNIZED && video != null
}

/**
 * Copies a provider-backed photo into app cache before parsing it. Every later
 * stage works on this immutable snapshot instead of reading the URI again.
 */
class ImportedPhotoSource(private val context: Context) {
    private val appContext = context.applicationContext

    suspend fun import(uri: Uri): ImportedPhoto = withContext(Dispatchers.IO) {
        val directory = File(appContext.cacheDir, "imported-photos")
        clearPreviousSnapshots(directory)
        directory.mkdirs()

        val snapshot = File.createTempFile(
            "photo-",
            ".${fileExtension(uri)}",
            directory
        )
        try {
            copyPhoto(uri, snapshot)
            val metadata = ExifReader.read(snapshot)
            val motion = MotionPhotoReader.parse(snapshot)
            val sourceMetadata = MotionPhotoReader.inspectSource(snapshot)
            var video: ExtractedMotionVideo? = null
            var videoError: String? = null

            if (motion.status == MotionPhotoStatus.RECOGNIZED && motion.info != null) {
                val extraction = MotionVideoExtractor.extract(appContext, snapshot, motion.info)
                video = extraction.video
                videoError = extraction.error
            }

            ImportedPhoto(
                file = snapshot,
                metadata = metadata,
                motion = motion,
                video = video,
                videoError = videoError,
                metadataIssues = sourceMetadata.liveCriticalIssues + sourceMetadata.warnings
            )
        } catch (error: Throwable) {
            snapshot.delete()
            throw error
        }
    }

    private fun clearPreviousSnapshots(directory: File) {
        directory.listFiles()?.forEach { file ->
            if (file.isFile) file.delete()
        }
    }

    private fun copyPhoto(source: Uri, destination: File) {
        appContext.contentResolver.openInputStream(source)?.use { input ->
            destination.outputStream().use(input::copyTo)
        } ?: error("无法打开照片输入流")

        require(destination.length() > 0L) { "照片内容为空" }
    }

    private fun fileExtension(uri: Uri): String {
        appContext.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val name = if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
            name?.substringAfterLast('.', "")?.takeIf { it.isNotBlank() }?.let { return it }
        }

        val type = appContext.contentResolver.getType(uri)
        MimeTypeMap.getSingleton().getExtensionFromMimeType(type)?.let { return it }
        return "jpg"
    }
}
