package com.autumn.liquidglass

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.autumn.liquidglass.photo.jpeg.JpegHeader
import com.autumn.liquidglass.photo.jpeg.JpegSegmentReader
import com.autumn.liquidglass.photo.motion.spec.MotionLayoutRegistry
import com.autumn.liquidglass.photo.motion.spec.VideoCandidate
import com.autumn.liquidglass.PayloadSegmentKind
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.nio.charset.StandardCharsets

/**
 * Motion Photo 识别门面：读 JPEG 头部 → 交给结构注册表匹配 → 统一验证视频段字节。
 * 识别规则全部在 photo/motion/spec 包的 MotionLayoutSpec 实现里。
 */
object MotionPhotoReader {

    fun parse(context: Context, uri: Uri): MotionPhotoParseResult = try {
        val fileLength = queryFileLength(context, uri)
            ?: return MotionPhotoParseResult(
                MotionPhotoStatus.INVALID,
                reason = "系统未返回文件长度"
            )

        context.contentResolver.openInputStream(uri)?.use { input ->
            parse(input, fileLength)
        } ?: MotionPhotoParseResult(
            MotionPhotoStatus.INVALID,
            reason = "无法打开照片输入流"
        )
    } catch (error: Exception) {
        MotionPhotoParseResult(
            MotionPhotoStatus.INVALID,
            reason = "读取 Motion Photo 失败：${error.message ?: error.javaClass.simpleName}"
        )
    }

    fun parse(file: File): MotionPhotoParseResult {
        if (!file.isFile) {
            return MotionPhotoParseResult(
                MotionPhotoStatus.INVALID,
                reason = "照片文件不存在"
            )
        }
        val result = file.inputStream().use { parse(it, file.length()) }
        if (result.status != MotionPhotoStatus.STATIC_PHOTO) return result
        return fallbackBinaryScan(file.inputStream().use { it.readBytes() }, file.length())
    }

    fun parse(bytes: ByteArray): MotionPhotoParseResult {
        val result = parse(ByteArrayInputStream(bytes), bytes.size.toLong())
        if (result.status != MotionPhotoStatus.STATIC_PHOTO) return result
        return fallbackBinaryScan(bytes, bytes.size.toLong())
    }

    fun parse(input: InputStream, fileLength: Long): MotionPhotoParseResult {
        if (fileLength <= 0) {
            return invalid("照片文件长度无效")
        }

        return try {
            val source = JpegSegmentReader(input, fileLength)
            val header = source.readHeader()
            parseHeader(header, source, fileLength)
        } catch (error: IllegalArgumentException) {
            MotionPhotoParseResult(MotionPhotoStatus.INVALID, reason = error.message)
        } catch (error: Exception) {
            MotionPhotoParseResult(
                MotionPhotoStatus.INVALID,
                reason = "读取 Motion Photo 元数据失败：${error.message ?: error.javaClass.simpleName}"
            )
        }
    }

    fun inspectSource(file: File): SourceMetadataRead {
        if (!file.isFile) {
            val issue = "快照文件不存在"
            return SourceMetadataRead(
                file = file,
                xmp = MetadataValue(MetadataReadStatus.READ_FAILED, reason = issue),
                exifSegment = MetadataValue(MetadataReadStatus.READ_FAILED, reason = issue)
            )
        }

        return try {
            file.inputStream().use { input ->
                val length = file.length()
                val source = JpegSegmentReader(input, length)
                val header = source.readHeader()
                SourceMetadataRead(
                    file = file,
                    xmp = MetadataValue(
                        status = MetadataReadStatus.PRESENT,
                        value = header.xmpPacket
                    ).let { value ->
                        if (value.value == null) {
                            MetadataValue(MetadataReadStatus.ABSENT, reason = "未找到 XMP APP1")
                        } else {
                            value
                        }
                    },
                    exifSegment = MetadataValue(
                        status = MetadataReadStatus.PRESENT,
                        value = header.exifSegment
                    ).let { value ->
                        if (value.value == null) {
                            MetadataValue(MetadataReadStatus.ABSENT, reason = "未找到 EXIF APP1")
                        } else {
                            value
                        }
                    }
                )
            }
        } catch (error: Exception) {
            val issue = error.message ?: error.javaClass.simpleName
            SourceMetadataRead(
                file = file,
                xmp = MetadataValue(MetadataReadStatus.READ_FAILED, reason = issue),
                exifSegment = MetadataValue(MetadataReadStatus.READ_FAILED, reason = issue)
            )
        }
    }

    fun xmp(file: File): String? =
        inspectSource(file).xmp.value

    fun xmp(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val length = queryFileLength(context, uri)
                    ?: return null
                readXmp(input, length)
            }
        } catch (_: Exception) {
            null
        }
    }

    fun exifSegment(file: File): ByteArray? {
        return inspectSource(file).exifSegment.value
    }

    fun exifSegment(context: Context, uri: Uri): ByteArray? {
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val length = queryFileLength(context, uri)
                    ?: return null
                readExifSegment(input, length)
            }
        } catch (_: Exception) {
            null
        }
    }

    fun miCameraXmpMeta(file: File): String? {
        return miCameraMetadata(xmp(file))
    }

    fun miCameraXmpMeta(context: Context, uri: Uri): String? {
        return miCameraMetadata(xmp(context, uri))
    }

    private fun parseHeader(
        header: JpegHeader,
        source: JpegSegmentReader,
        fileLength: Long
    ): MotionPhotoParseResult {
        val xmp = header.xmpPacket
            ?: return MotionPhotoParseResult(MotionPhotoStatus.STATIC_PHOTO)

        for (spec in MotionLayoutRegistry.specs) {
            val candidate = spec.match(xmp, fileLength, header.consumedLength)
                ?: continue
            try {
                val result = validateVideo(candidate, source, fileLength, header.consumedLength)
                if (result.status == MotionPhotoStatus.RECOGNIZED) {
                    return result
                }
            } catch (_: IllegalArgumentException) {
                continue
            }
        }

        return MotionPhotoParseResult(MotionPhotoStatus.STATIC_PHOTO)
    }

    private fun validateVideo(
        candidate: VideoCandidate,
        source: JpegSegmentReader,
        fileLength: Long,
        consumedLength: Long
    ): MotionPhotoParseResult {
        candidate.detectionError?.let { error -> return invalid(error) }
        if (candidate.offset < 0 || candidate.length <= 0) {
            return invalid("视频段偏移或长度无效")
        }
        if (candidate.offset + candidate.length > fileLength) {
            return invalid("XMP 声明的视频段超出文件长度")
        }
        if (candidate.offset <= consumedLength) {
            return invalid("视频段起点落在 JPEG 主图内")
        }
        val declaredVideoPayload = candidate.segments
            .filter { it.kind != PayloadSegmentKind.GAIN_MAP }
            .sumOf { it.length }
        if (declaredVideoPayload != candidate.length) {
            return invalid("视频段分段长度与声明不一致")
        }
        if (candidate.offset + 12L > fileLength) {
            return invalid("视频段长度不足，无法读取 MP4 box")
        }

        val mp4Header = source.readAt(candidate.offset, 12)
        val boxSize = ((mp4Header[0].toLong() and 0xff) shl 24) or
            ((mp4Header[1].toLong() and 0xff) shl 16) or
            ((mp4Header[2].toLong() and 0xff) shl 8) or
            (mp4Header[3].toLong() and 0xff)
        val boxType = String(mp4Header, 4, 4, StandardCharsets.ISO_8859_1)
        if (boxType != "ftyp" || boxSize < 8 || boxSize > candidate.length) {
            return invalid("视频段起点不是有效 MP4 ftyp box")
        }

        val brand = String(mp4Header, 8, 4, StandardCharsets.ISO_8859_1)
        return MotionPhotoParseResult(
            MotionPhotoStatus.RECOGNIZED,
            info = MotionPhotoInfo(
                format = candidate.format,
                fileLength = fileLength,
                videoOffset = candidate.offset,
                videoLength = candidate.length,
                mp4Brand = brand,
                segments = candidate.segments
            )
        )
    }

    private fun invalid(reason: String) = MotionPhotoParseResult(
        MotionPhotoStatus.INVALID,
        reason = reason
    )

    private fun staticPhoto() = MotionPhotoParseResult(MotionPhotoStatus.STATIC_PHOTO)

    /**
     * 兜底扫描：当所有 spec 都无法匹配时，直接在二进制里搜索 MP4 ftyp box。
     * 视频段总是位于文件末尾，因此从文件 1/3 处开始扫描即可找到。
     * 该方法不依赖 XMP，对任何"JPEG 封面 + MP4 视频"结构的实况均有效。
     */
    private fun fallbackBinaryScan(bytes: ByteArray, fileLength: Long): MotionPhotoParseResult {
        if (fileLength < 48) return staticPhoto()

        val scanStart = (fileLength / 3).toInt().coerceAtLeast(48)
        var i = scanStart
        while (i < bytes.size - 12) {
            if (bytes[i + 4] == 0x66.toByte() && bytes[i + 5] == 0x74.toByte() &&
                bytes[i + 6] == 0x79.toByte() && bytes[i + 7] == 0x70.toByte()
            ) {
                val brand = String(bytes, i + 8, 4, StandardCharsets.ISO_8859_1)
                val videoOffset = i.toLong()
                val videoLength = fileLength - videoOffset
                if (videoLength <= 0) break

                return MotionPhotoParseResult(
                    MotionPhotoStatus.RECOGNIZED,
                    info = MotionPhotoInfo(
                        format = MotionPhotoFormat.GOOGLE_CONTAINER,
                        fileLength = fileLength,
                        videoOffset = videoOffset,
                        videoLength = videoLength,
                        mp4Brand = brand
                    ),
                    detectedByFallback = true
                )
            }
            i++
        }
        return staticPhoto()
    }

    private fun queryFileLength(context: Context, uri: Uri): Long? {
        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { descriptor ->
            if (descriptor.length > 0) return descriptor.length
        }

        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.SIZE),
            null,
            null,
            null
        )?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (index >= 0 && cursor.moveToFirst() && !cursor.isNull(index)) {
                return cursor.getLong(index)
            }
        }
        return null
    }

    private fun readXmp(input: InputStream, fileLength: Long): String? {
        val source = JpegSegmentReader(input, fileLength)
        return source.readHeader().xmpPacket
    }

    private fun readExifSegment(input: InputStream, fileLength: Long): ByteArray? {
        val source = JpegSegmentReader(input, fileLength)
        return source.readHeader().exifSegment
    }

    private fun miCameraMetadata(source: String?): String? {
        val xmp = source ?: return null
        val match = Regex("""MiCamera:XMPMeta\s*=\s*"([^"]*)"""").find(xmp)
            ?: return null
        return match.groupValues[1].takeIf { it.isNotEmpty() }
    }
}
