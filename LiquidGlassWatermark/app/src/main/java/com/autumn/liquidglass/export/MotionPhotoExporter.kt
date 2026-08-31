package com.autumn.liquidglass.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.provider.MediaStore
import android.util.Log
import androidx.exifinterface.media.ExifInterface
import com.autumn.liquidglass.ExifPreserver
import com.autumn.liquidglass.ExtractedMotionVideo
import com.autumn.liquidglass.LiquidGlassRenderer
import com.autumn.liquidglass.MotionPhotoComposition
import com.autumn.liquidglass.MotionPhotoComposer
import com.autumn.liquidglass.MotionPhotoInfo
import com.autumn.liquidglass.MotionPhotoReader
import com.autumn.liquidglass.MotionPhotoStatus
import com.autumn.liquidglass.MotionVideoExtractor
import com.autumn.liquidglass.MotionVideoWatermarker
import com.autumn.liquidglass.OpaqueMotionPayload
import com.autumn.liquidglass.WatermarkSettings
import com.autumn.liquidglass.photo.motion.spec.VideoInternalData
import com.autumn.liquidglass.photo.motion.spec.MotionLayoutRegistry
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class MotionExportMode {
    COVER_ONLY,
    FULL_WATERMARK
}

data class MotionExportRequest(
    val sourceFile: File,
    val settings: WatermarkSettings,
    val typeface: android.graphics.Typeface,
    val renderer: LiquidGlassRenderer,
    val motionInfo: MotionPhotoInfo?,
    val motionVideo: ExtractedMotionVideo?,
    val useNormalizedFormat: Boolean = false
)

data class MotionSaveResult(
    val success: Boolean,
    val exifPreserved: Boolean,
    val motion: MotionPhotoComposition? = null,
    val videoIsWatermarked: Boolean = false,
    val metadataWarnings: List<String> = emptyList()
)

/**
 * Owns the complete write path: cover rendering, live-video transformation,
 * composition, gallery persistence, and post-save verification.
 */
class MotionPhotoExporter(private val context: Context) {
    private val appContext = context.applicationContext
    private val temporaryFiles = mutableListOf<File>()

    suspend fun export(
        mode: MotionExportMode,
        request: MotionExportRequest
    ): MotionSaveResult {
        var watermarkedVideoFile: File? = null
        var vendorTailFile: File? = null

        val sourceMetadata = MotionPhotoReader.inspectSource(request.sourceFile)
        val isLiveExport = request.motionInfo != null && request.motionVideo != null
        if (isLiveExport && sourceMetadata.liveCriticalIssues.isNotEmpty()) {
            error(
                "原片关键元数据缺失，已停止导出以避免破坏实况："
                    + sourceMetadata.liveCriticalIssues.joinToString("；")
            )
        }

        try {
            val info = request.motionInfo
            val spec = if (info != null) MotionLayoutRegistry.specFor(info.format) else null

            var preVideoPayload: File? = null
            if (info != null && spec != null) {
                preVideoPayload = withContext(Dispatchers.IO) {
                    spec.extractPreVideoPayload(request.sourceFile, info, appContext.cacheDir)
                }
            }

            var fullBitmap = decodeFullImage(request.sourceFile)
            Log.i(TAG, "Original photo decoded (${fullBitmap.width}x${fullBitmap.height})")

            vendorTailFile = preVideoPayload

            val renderedCover = withContext(Dispatchers.Default) {
                request.renderer.renderToBitmap(fullBitmap, request.settings, request.typeface)
            }
            Log.i(TAG, "Full-resolution render completed (${renderedCover.width}x${renderedCover.height})")

            val transformedLiveVideo = transformLiveVideo(
                mode = mode,
                fullBitmap = fullBitmap,
                request = request
            )
            watermarkedVideoFile = transformedLiveVideo?.temporaryOutput

            val saved = withContext(Dispatchers.IO) {
                val live = request.motionInfo != null && request.motionVideo != null
                if (!live) {
                    saveJpegToGallery(renderedCover, request.sourceFile)
                } else {
                    val info = requireNotNull(request.motionInfo)
                    val video = requireNotNull(request.motionVideo)
                    saveMotionPhotoToGallery(
                        bitmap = renderedCover,
                        sourceFile = request.sourceFile,
                        motionInfo = info,
                        video = transformedLiveVideo?.file ?: video.file,
                        videoSha256 = transformedLiveVideo?.sha256 ?: video.sha256,
                        expectedVideoSha256 =
                            if (mode == MotionExportMode.COVER_ONLY) video.sha256 else null,
                            videoIsWatermarked = transformedLiveVideo != null,
                            vendorTail = vendorTailFile,
                            originalXmp = sourceMetadata.xmp.value,
                            sourceExifSegment = sourceMetadata.exifSegment.value,
                            metadataWarnings =
                                sourceMetadata.warnings,
                            normalized = request.useNormalizedFormat
                        )
                    }
            }
            Log.i(TAG, "Save result=$saved")
            return saved
        } finally {
            watermarkedVideoFile?.delete()
            vendorTailFile?.delete()
            temporaryFiles.forEach(File::delete)
            temporaryFiles.clear()
        }
    }

    private suspend fun transformLiveVideo(
        mode: MotionExportMode,
        fullBitmap: Bitmap,
        request: MotionExportRequest
    ): TransformedLiveVideo? {
        val info = request.motionInfo ?: return null
        val source = request.motionVideo ?: return null
        if (mode == MotionExportMode.COVER_ONLY) return null

        val spec = MotionLayoutRegistry.specFor(info.format)
        val internalData = withContext(Dispatchers.IO) {
            spec.extractVideoInternalData(source.file, info, appContext.cacheDir)
        }

        return if (internalData != null) {
            temporaryFiles.add(internalData.preservedData)
            transformWithSplit(internalData, source, fullBitmap, request)
        } else {
            val output = createTemporaryFile("watermarked-motion", ".mp4")
            val result = MotionVideoWatermarker.watermark(
                context = appContext,
                sourceVideo = source,
                photoBitmap = fullBitmap,
                settings = request.settings,
                baseTypeface = request.typeface,
                renderer = request.renderer,
                output = output
            )
            TransformedLiveVideo(result.file, result.sha256, output)
        }.also { transformed ->
            Log.i(TAG, "Watermarked video completed (${transformed.sha256})")
        }
    }

    private suspend fun transformWithSplit(
        internalData: VideoInternalData,
        source: ExtractedMotionVideo,
        fullBitmap: Bitmap,
        request: MotionExportRequest
    ): TransformedLiveVideo {
        val opaqueSplit = withContext(Dispatchers.IO) {
            OpaqueMotionPayload.split(
                opaquePayload = source.file,
                standardVideoLength = internalData.standardVideoLength,
                cacheDirectory = appContext.cacheDir
            )
        }
        temporaryFiles.addAll(listOf(opaqueSplit.standardVideo, opaqueSplit.vendorTail))

        val standardSource = source.copy(
            file = opaqueSplit.standardVideo,
            sha256 = opaqueSplit.standardVideoSha256,
            length = internalData.standardVideoLength
        )
        val reencodedStandard = createTemporaryFile("watermarked-split-standard", ".mp4")
        val standardResult = MotionVideoWatermarker.watermark(
            context = appContext,
            sourceVideo = standardSource,
            photoBitmap = fullBitmap,
            settings = request.settings,
            baseTypeface = request.typeface,
            renderer = request.renderer,
            output = reencodedStandard
        )

        val recombined = createTemporaryFile("watermarked-split-recombined", ".mp4")
        val combined = withContext(Dispatchers.IO) {
            OpaqueMotionPayload.combine(
                standardVideo = standardResult.file,
                vendorTail = internalData.preservedData,
                output = recombined
            )
        }
        runCatching { standardResult.file.delete() }
        temporaryFiles.remove(recombined)

        return TransformedLiveVideo(combined.file, combined.sha256, recombined)
    }

    private suspend fun decodeFullImage(sourceFile: File): Bitmap = withContext(Dispatchers.IO) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(sourceFile)) { decoder, _, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    }

    private fun saveMotionPhotoToGallery(
        bitmap: Bitmap,
        sourceFile: File,
        motionInfo: MotionPhotoInfo,
        video: File,
        videoSha256: String,
        expectedVideoSha256: String?,
        videoIsWatermarked: Boolean,
        vendorTail: File?,
        originalXmp: String?,
        sourceExifSegment: ByteArray?,
        metadataWarnings: List<String>,
        normalized: Boolean = false
    ): MotionSaveResult {
        val resolver = appContext.contentResolver
        val timestamp = timestamp()
        val staticFile = File.createTempFile("liquid-glass-motion-static", ".jpg", appContext.cacheDir)
        val motionFile = File.createTempFile("liquid-glass-motion", ".jpg", appContext.cacheDir)
        val values = android.content.ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "liquid-glass-live-$timestamp.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/LiquidGlassWatermark")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }

        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return MotionSaveResult(false, false, metadataWarnings = metadataWarnings)

        return try {
            staticFile.outputStream().use { stream ->
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 100, stream)) {
                    "JPEG 编码失败"
                }
            }

            val copiedExifTags = if (normalized) {
                Log.i(TAG, "Normalized mode: skipping EXIF copy (metadata stripped)")
                0
            } else {
                runCatching {
                    ExifPreserver.copy(
                        context = appContext,
                        sourceUri = null,
                        sourceFile = sourceFile,
                        destinationFile = staticFile,
                        outputWidth = bitmap.width,
                        outputHeight = bitmap.height
                    )
                }.onFailure { error -> Log.w(TAG, "EXIF copy failed", error) }.getOrDefault(0)
            }

            val compositionResult = if (normalized) {
                StandardMotionComposer.compose(
                    coverJpeg = staticFile,
                    video = video,
                    output = motionFile
                )
            } else {
                MotionPhotoComposer.compose(
                    staticJpeg = staticFile,
                    video = video,
                    sourceInfo = motionInfo,
                    output = motionFile,
                    expectedSha256 = expectedVideoSha256,
                    vendorTail = vendorTail,
                    originalXmp = originalXmp,
                    sourceExifSegment = sourceExifSegment
                )
            }
            val composition = compositionResult.composition
                ?: error(compositionResult.error ?: "Motion Photo 合成失败")

            resolver.openOutputStream(uri)?.use { stream ->
                motionFile.inputStream().use { input -> input.copyTo(stream) }
            } ?: error("无法打开相册输出流")

            verifyPersistedLivePhoto(uri, composition)

            values.clear()
            runCatching { ExifInterface(motionFile) }.getOrNull()?.let { exif ->
                exif.latLong?.let { coordinates ->
                    values.put(MediaStore.Images.Media.LATITUDE, coordinates[0])
                    values.put(MediaStore.Images.Media.LONGITUDE, coordinates[1])
                }
                exif.dateTimeOriginal?.let { dateTime ->
                    values.put(MediaStore.Images.Media.DATE_TAKEN, dateTime)
                }
            }
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)

            MotionSaveResult(
                success = true,
                exifPreserved = copiedExifTags > 0,
                motion = composition,
                videoIsWatermarked = videoIsWatermarked,
                metadataWarnings = metadataWarnings
            )
        } catch (error: Exception) {
            resolver.delete(uri, null, null)
            throw error
        } finally {
            staticFile.delete()
            motionFile.delete()
        }
    }

    private fun verifyPersistedLivePhoto(uri: android.net.Uri, composition: MotionPhotoComposition) {
        val persisted = MotionPhotoReader.parse(appContext, uri)
        val persistedInfo = persisted.info
        if (persisted.status != MotionPhotoStatus.RECOGNIZED || persistedInfo == null) {
            error("相册文件自检失败：${persisted.reason ?: persisted.status.name}")
        }
        if (
            persistedInfo.format != composition.format ||
            persistedInfo.videoOffset != composition.videoOffset ||
            persistedInfo.videoLength != composition.videoLength
        ) {
            error("相册文件视频段元数据不一致")
        }
        val extracted = MotionVideoExtractor.extract(appContext, uri, persistedInfo)
        if (extracted.video?.sha256 != composition.videoSha256 || extracted.error != null) {
            error(extracted.error ?: "相册文件视频段 SHA-256 不一致")
        }
    }

    private fun saveJpegToGallery(bitmap: Bitmap, sourceFile: File): MotionSaveResult {
        val resolver = appContext.contentResolver
        val temporaryFile = File.createTempFile("liquid-glass-export", ".jpg", appContext.cacheDir)
        val values = android.content.ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "liquid-glass-${timestamp()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/LiquidGlassWatermark")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }

        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: run {
            temporaryFile.delete()
            return MotionSaveResult(false, false)
        }

        return try {
            temporaryFile.outputStream().use { stream ->
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 100, stream)) {
                    "JPEG 编码失败"
                }
            }

            val copiedExifTags = runCatching {
                ExifPreserver.copy(
                    context = appContext,
                    sourceUri = null,
                    sourceFile = sourceFile,
                    destinationFile = temporaryFile,
                    outputWidth = bitmap.width,
                    outputHeight = bitmap.height
                )
            }.onFailure { error -> Log.w(TAG, "EXIF copy failed", error) }.getOrDefault(0)

            resolver.openOutputStream(uri)?.use { stream ->
                temporaryFile.inputStream().use { input -> input.copyTo(stream) }
            } ?: error("无法打开相册输出流")

            values.clear()
            runCatching { ExifInterface(temporaryFile) }.getOrNull()?.let { exif ->
                exif.latLong?.let { coordinates ->
                    values.put(MediaStore.Images.Media.LATITUDE, coordinates[0])
                    values.put(MediaStore.Images.Media.LONGITUDE, coordinates[1])
                }
                exif.dateTimeOriginal?.let { dateTime ->
                    values.put(MediaStore.Images.Media.DATE_TAKEN, dateTime)
                }
            }
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            MotionSaveResult(true, copiedExifTags > 0)
        } catch (error: Exception) {
            resolver.delete(uri, null, null)
            throw error
        } finally {
            temporaryFile.delete()
        }
    }

    private fun createTemporaryFile(prefix: String, extension: String): File {
        val file = File.createTempFile(prefix, extension, appContext.cacheDir)
        temporaryFiles.add(file)
        return file
    }

    private fun timestamp(): String =
        SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())

    private data class TransformedLiveVideo(
        val file: File,
        val sha256: String,
        val temporaryOutput: File?
    )

    private companion object {
        private const val TAG = "LiquidGlassExport"
    }
}
