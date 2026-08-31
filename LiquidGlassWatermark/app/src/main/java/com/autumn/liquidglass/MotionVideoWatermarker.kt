package com.autumn.liquidglass

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

data class WatermarkedMotionVideo(
    val file: File,
    val sha256: String,
    val length: Long,
    val durationMillis: Long,
    val width: Int,
    val height: Int
)

object MotionVideoWatermarker {
    suspend fun watermark(
        context: Context,
        sourceVideo: ExtractedMotionVideo,
        photoBitmap: Bitmap,
        settings: WatermarkSettings,
        baseTypeface: Typeface,
        renderer: LiquidGlassRenderer,
        output: File
    ): WatermarkedMotionVideo {
        output.delete()
        val assets = renderer.createVideoWatermarkAssets(
            source = photoBitmap,
            outputWidth = sourceVideo.displayWidth,
            outputHeight = sourceVideo.displayHeight,
            settings = settings,
            baseTypeface = baseTypeface
        )
        val liquidGlassEffect = LiquidGlassVideoEffect(assets)
        val editedMediaItem = EditedMediaItem.Builder(
            MediaItem.fromUri(Uri.fromFile(sourceVideo.file))
        )
            .setEffects(Effects(emptyList(), listOf(liquidGlassEffect)))
            .build()

        try {
            suspendCancellableCoroutine<Unit> { continuation ->
                val mainHandler = Handler(Looper.getMainLooper())
                val transformerReference = AtomicReference<Transformer?>()
                mainHandler.post {
                    try {
                        val transformer = Transformer.Builder(context.applicationContext)
                            .setLooper(Looper.getMainLooper())
                            .addListener(object : Transformer.Listener {
                                override fun onCompleted(
                                    composition: androidx.media3.transformer.Composition,
                                    exportResult: ExportResult
                                ) {
                                    continuation.resume(Unit)
                                }

                                override fun onError(
                                    composition: androidx.media3.transformer.Composition,
                                    exportResult: ExportResult,
                                    exportException: ExportException
                                ) {
                                    continuation.resumeWithException(exportException)
                                }
                            })
                            .build()

                        transformerReference.set(transformer)
                        transformer.start(editedMediaItem, output.absolutePath)
                    } catch (error: Exception) {
                        continuation.resumeWithException(error)
                    }
                }
                continuation.invokeOnCancellation {
                    mainHandler.post { transformerReference.get()?.cancel() }
                }
            }
        } catch (error: Exception) {
            output.delete()
            Log.e("LiquidGlassExport", "Motion video frame processing failed", error)
            val detail = generateSequence<Throwable>(error) { it.cause }
                .mapNotNull { it.message }
                .distinct()
                .joinToString(" -> ")
            throw IllegalStateException(
                "实况视频水印重编码失败：$detail",
                error
            )
        }

        return validate(output)
    }

    private fun validate(file: File): WatermarkedMotionVideo {
        if (!file.isFile || file.length() <= 0L) {
            file.delete()
            throw IllegalStateException("水印视频输出为空")
        }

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
            if (duration <= 0L || width <= 0 || height <= 0) {
                file.delete()
                throw IllegalStateException("水印视频元数据无效")
            }

            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(128 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
            }
            WatermarkedMotionVideo(
                file = file,
                sha256 = digest.digest().joinToString("") { byte ->
                    (byte.toInt() and 0xff).toString(16).padStart(2, '0')
                },
                length = file.length(),
                durationMillis = duration,
                width = width,
                height = height
            )
        } catch (error: IllegalStateException) {
            throw error
        } catch (error: Exception) {
            file.delete()
            throw IllegalStateException("水印视频无法解码：${error.message}")
        } finally {
            runCatching { retriever.release() }
        }
    }
}
