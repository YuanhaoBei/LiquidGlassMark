package com.autumn.liquidglass

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

data class ExtractedMotionVideo(
    val file: File,
    val sha256: String,
    val length: Long,
    val durationMillis: Long,
    val width: Int,
    val height: Int,
    val rotationDegrees: Int
) {
    val displayWidth: Int
        get() = if (rotationDegrees == 90 || rotationDegrees == 270) height else width

    val displayHeight: Int
        get() = if (rotationDegrees == 90 || rotationDegrees == 270) width else height
}

data class MotionVideoExtractionResult(
    val video: ExtractedMotionVideo?,
    val error: String?
)

object MotionVideoExtractor {
    private const val BufferSize = 128 * 1024

    fun extract(
        context: Context,
        uri: Uri,
        info: MotionPhotoInfo
    ): MotionVideoExtractionResult {
        if (info.videoOffset < 0 || info.videoLength <= 0) {
            return failure("视频段偏移或长度无效")
        }

        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                extract(input, info, context.cacheDir)
            } ?: failure("无法打开原照片输入流")
        } catch (error: Exception) {
            failure("视频段读取失败：${error.message ?: error.javaClass.simpleName}")
        }
    }

    fun extract(context: Context, file: File, info: MotionPhotoInfo): MotionVideoExtractionResult {
        return try {
            file.inputStream().use { input ->
                extract(input, info, context.cacheDir)
            }
        } catch (error: Exception) {
            failure("视频段读取失败：${error.message ?: error.javaClass.simpleName}")
        }
    }

    fun extract(
        input: InputStream,
        info: MotionPhotoInfo,
        cacheDirectory: File? = null
    ): MotionVideoExtractionResult {
        try {
            skipFully(input, info.videoOffset)
        } catch (error: Exception) {
            return failure("无法定位视频段起点：${error.message ?: error.javaClass.simpleName}")
        }

        val digest = MessageDigest.getInstance("SHA-256")
        val temporaryFile = if (cacheDirectory == null) {
            File.createTempFile("motion-video", ".mp4.part")
        } else {
            File.createTempFile("motion-video", ".mp4.part", cacheDirectory)
        }
        var copied = 0L
        try {
            temporaryFile.outputStream().use { output ->
                val buffer = ByteArray(BufferSize)
                while (copied < info.videoLength) {
                    val requested = minOf(BufferSize.toLong(), info.videoLength - copied).toInt()
                    val count = input.read(buffer, 0, requested)
                    if (count < 0) {
                        return failure("原照片数据提前结束，已复制 $copied / ${info.videoLength} bytes")
                    }
                    output.write(buffer, 0, count)
                    digest.update(buffer, 0, count)
                    copied += count.toLong()
                }
            }

            if (copied != info.videoLength) {
                return failure("视频段长度不匹配，已复制 $copied / ${info.videoLength} bytes")
            }

            val sha256 = digest.digest().joinToString("") { byte ->
                (byte.toInt() and 0xff).toString(16).padStart(2, '0')
            }
            val target = File(temporaryFile.parentFile, "motion-video-$sha256.mp4")
            if (target.isFile && target.length() == info.videoLength) {
                temporaryFile.delete()
            } else {
                target.delete()
                if (!temporaryFile.renameTo(target)) {
                    return failure("无法保存提取的视频段")
                }
            }

            return validateVideo(target, sha256, copied)
        } catch (error: Exception) {
            return failure("视频段提取失败：${error.message ?: error.javaClass.simpleName}")
        } finally {
            temporaryFile.delete()
        }
    }

    private fun validateVideo(
        file: File,
        sha256: String,
        length: Long
    ): MotionVideoExtractionResult {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val duration = retriever.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_DURATION
            )?.toLongOrNull() ?: -1L
            val width = retriever.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH
            )?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT
            )?.toIntOrNull() ?: 0
            val rotation = retriever.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION
            )?.toIntOrNull() ?: 0

            if (width <= 0 || height <= 0 || duration < 0) {
                file.delete()
                return failure("视频段元数据无效：${width}x$height，${duration}ms")
            }

            MotionVideoExtractionResult(
                video = ExtractedMotionVideo(
                    file = file,
                    sha256 = sha256,
                    length = length,
                    durationMillis = duration,
                    width = width,
                    height = height,
                    rotationDegrees = rotation
                ),
                error = null
            )
        } catch (error: Exception) {
            file.delete()
            failure("视频段无法解码：${error.message ?: error.javaClass.simpleName}")
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun skipFully(input: InputStream, count: Long) {
        var remaining = count
        val buffer = ByteArray(BufferSize)
        while (remaining > 0) {
            val skipped = input.skip(remaining)
            if (skipped > 0) {
                remaining -= skipped
                continue
            }

            val requested = minOf(BufferSize.toLong(), remaining).toInt()
            val read = input.read(buffer, 0, requested)
            if (read < 0) {
                throw IllegalStateException("输入流提前结束")
            }
            remaining -= read.toLong()
        }
    }

    private fun failure(reason: String) = MotionVideoExtractionResult(
        video = null,
        error = reason
    )
}
