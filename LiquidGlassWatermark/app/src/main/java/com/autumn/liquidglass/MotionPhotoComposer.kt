package com.autumn.liquidglass

import com.autumn.liquidglass.photo.jpeg.JPEG_XMP_HEADER_BYTES
import com.autumn.liquidglass.photo.jpeg.isExifSegmentPayload
import com.autumn.liquidglass.photo.jpeg.isXmpSegmentPayload
import com.autumn.liquidglass.photo.motion.spec.MotionLayoutRegistry
import com.autumn.liquidglass.photo.motion.spec.XmpUpdateContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

data class MotionPhotoComposition(
    val file: File,
    val format: MotionPhotoFormat,
    val fileLength: Long,
    val videoOffset: Long,
    val videoLength: Long,
    val videoSha256: String,
    val mp4Brand: String
)

data class MotionPhotoCompositionResult(
    val composition: MotionPhotoComposition?,
    val error: String?
) {
    fun requireComposition(): MotionPhotoComposition =
        composition ?: error(error ?: "Motion Photo 合成失败")
}

object MotionPhotoComposer {
    private const val BufferSize = 128 * 1024

    @JvmOverloads
    fun compose(
        staticJpeg: File,
        video: File,
        sourceInfo: MotionPhotoInfo,
        output: File,
        expectedSha256: String? = null,
        vendorTail: File? = null,
        originalXmp: String? = null,
        sourceExifSegment: ByteArray? = null
    ): MotionPhotoCompositionResult {
        if (!staticJpeg.isFile || staticJpeg.length() <= 0L) {
            return failure("静态 JPEG 不存在或为空")
        }
        if (!video.isFile || video.length() <= 0L) {
            return failure("实况视频不存在或为空")
        }
        if (vendorTail != null && (!vendorTail.isFile || vendorTail.length() <= 0L)) {
            return failure("厂商私有 Motion Photo 数据无效")
        }

        return try {
            output.delete()
            val xmpSegment = buildXmpSegment(
                staticJpeg,
                video.length(),
                sourceInfo,
                originalXmp,
                sourceExifSegment
            )
            var hashMismatch = false
            var computedSha256 = ""
            FileOutputStream(output).use { target ->
                writeJpegWithXmp(
                    sourceJpeg = staticJpeg,
                    xmpSegment = xmpSegment,
                    output = target,
                    sourceExifSegment = sourceExifSegment?.let {
                        normalizeExifDimensions(it, staticJpeg)
                    }
                )
                vendorTail?.inputStream()?.use { tail ->
                    tail.copyTo(target)
                }
                val digest = MessageDigest.getInstance("SHA-256")
                FileInputStream(video).use { source ->
                    val buffer = ByteArray(BufferSize)
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        target.write(buffer, 0, count)
                        digest.update(buffer, 0, count)
                    }
                }
                target.flush()
                val sha256 = digest.digest().joinToString("") { byte ->
                    (byte.toInt() and 0xff).toString(16).padStart(2, '0')
                }
                computedSha256 = sha256
                if (expectedSha256 != null && sha256 != expectedSha256) {
                    hashMismatch = true
                }
            }
            if (hashMismatch) {
                output.delete()
                failure("实况视频校验失败：SHA-256 不一致")
            } else {
                validateComposition(output, sourceInfo, computedSha256)
            }
        } catch (error: Exception) {
            output.delete()
            failure("Motion Photo 合成失败：${error.message ?: error.javaClass.simpleName}")
        }
    }

    private fun buildXmpSegment(
        staticJpeg: File,
        videoLength: Long,
        sourceInfo: MotionPhotoInfo,
        originalXmp: String?,
        sourceExifSegment: ByteArray?
    ): ByteArray {
        val spec = MotionLayoutRegistry.specFor(sourceInfo.format)
        val exifSizeDelta =
            (sourceExifSegment?.size?.toLong() ?: 0L) - exifSegmentLength(staticJpeg)
        val xmp = spec.buildUpdatedXmp(
            XmpUpdateContext(
                sourceInfo = sourceInfo,
                newVideoLength = videoLength,
                originalXmp = originalXmp,
                staticJpegLength = staticJpeg.length(),
                removedXmpLength = removedXmpLength(staticJpeg),
                exifSizeDelta = exifSizeDelta
            )
        )
        val packet = xmp.toByteArray(StandardCharsets.UTF_8)
        val payloadLength = JPEG_XMP_HEADER_BYTES.size + packet.size
        require(payloadLength + 2 <= 0xffff) { "XMP 元数据超过 JPEG APP1 段长度限制" }

        return ByteArray(payloadLength + 4).also { result ->
            result[0] = 0xff.toByte()
            result[1] = 0xe1.toByte()
            result[2] = ((payloadLength + 2) shr 8).toByte()
            result[3] = ((payloadLength + 2) and 0xff).toByte()
            JPEG_XMP_HEADER_BYTES.copyInto(result, 4)
            packet.copyInto(result, 4 + JPEG_XMP_HEADER_BYTES.size)
        }
    }

    /** 统计封面 JPEG 头部所有 EXIF APP1 段的总字节数。 */
    private fun exifSegmentLength(jpeg: File): Long {
        FileInputStream(jpeg).use { input ->
            val source = DataInputStream(input)
            if (source.readUnsignedShort() != 0xffd8) {
                throw IllegalArgumentException("静态照片不是有效 JPEG")
            }

            var total = 0L
            while (true) {
                if (source.readUnsignedByte() != 0xff) {
                    throw IllegalArgumentException("JPEG marker 前缺少 0xFF")
                }
                var marker = source.readUnsignedByte()
                while (marker == 0xff) marker = source.readUnsignedByte()

                if (marker == 0xd8 || marker == 0xd9 || marker == 0x01 || marker in 0xd0..0xd7) {
                    continue
                }
                val segmentLength = source.readUnsignedShort()
                require(segmentLength >= 2) { "JPEG segment 长度无效" }
                val payload = ByteArray(segmentLength - 2)
                source.readFully(payload)

                if (marker == 0xe1 && isExifSegmentPayload(payload)) {
                    total += segmentLength + 2L
                }
                if (marker == 0xda) return total
            }
        }
    }

    private fun removedXmpLength(jpeg: File): Long {
        FileInputStream(jpeg).use { input ->
            val source = DataInputStream(input)
            if (source.readUnsignedShort() != 0xffd8) {
                throw IllegalArgumentException("静态照片不是有效 JPEG")
            }

            var removed = 0L
            while (true) {
                if (source.readUnsignedByte() != 0xff) {
                    throw IllegalArgumentException("JPEG marker 前缺少 0xFF")
                }
                var marker = source.readUnsignedByte()
                while (marker == 0xff) marker = source.readUnsignedByte()

                if (marker == 0xd8 || marker == 0xd9 || marker == 0x01 || marker in 0xd0..0xd7) {
                    continue
                }
                val segmentLength = source.readUnsignedShort()
                require(segmentLength >= 2) { "JPEG segment 长度无效" }
                val payload = ByteArray(segmentLength - 2)
                source.readFully(payload)

                if (marker == 0xe1 && isXmpSegmentPayload(payload)) {
                    removed += segmentLength + 2L
                }
                if (marker == 0xda) break
            }
            return removed
        }
    }

    private fun writeJpegWithXmp(
        sourceJpeg: File,
        xmpSegment: ByteArray,
        output: FileOutputStream,
        sourceExifSegment: ByteArray? = null
    ) {
        require(sourceExifSegment == null || isValidExifSegment(sourceExifSegment)) {
            "源照片 EXIF 段无效"
        }
        FileInputStream(sourceJpeg).use { input ->
            val source = DataInputStream(input)
            val target = DataOutputStream(output)
            if (source.readUnsignedShort() != 0xffd8) {
                throw IllegalArgumentException("静态照片不是有效 JPEG")
            }
            target.writeShort(0xffd8)
            var xmpWritten = false

            while (true) {
                if (source.readUnsignedByte() != 0xff) {
                    throw IllegalArgumentException("JPEG marker 前缺少 0xFF")
                }
                var marker = source.readUnsignedByte()
                while (marker == 0xff) marker = source.readUnsignedByte()

                if (marker == 0xd8 || marker == 0xd9) {
                    throw IllegalArgumentException("JPEG marker 位置无效")
                }
                if (marker == 0x01 || marker in 0xd0..0xd7) {
                    target.write(0xff)
                    target.write(marker)
                    continue
                }

                val segmentLength = source.readUnsignedShort()
                require(segmentLength >= 2) { "JPEG segment 长度无效" }
                val payload = ByteArray(segmentLength - 2)
                source.readFully(payload)

                val isXmp = marker == 0xe1 && isXmpSegmentPayload(payload)
                val replaceExif = marker == 0xe1 && isExifSegmentPayload(payload) &&
                    sourceExifSegment != null
                if (isXmp) {
                    // The replaced XMP segment is written close to its original position.
                } else if (replaceExif) {
                    target.write(sourceExifSegment)
                } else {
                    if (!xmpWritten && marker != 0xe1) {
                        target.write(xmpSegment)
                        xmpWritten = true
                    }
                    target.write(0xff)
                    target.write(marker)
                    target.writeShort(segmentLength)
                    target.write(payload)

                    if (!xmpWritten && marker == 0xe1 && isExifSegmentPayload(payload)) {
                        target.write(xmpSegment)
                        xmpWritten = true
                    }
                }

                if (marker == 0xda) {
                    if (!xmpWritten) {
                        target.write(xmpSegment)
                        xmpWritten = true
                    }
                    target.flush()
                    copyRemaining(source, output)
                    return
                }
            }
        }
    }

    private fun copyRemaining(source: DataInputStream, output: FileOutputStream) {
        val buffer = ByteArray(BufferSize)
        while (true) {
            val count = source.read(buffer)
            if (count < 0) return
            output.write(buffer, 0, count)
        }
    }

    private fun isValidExifSegment(segment: ByteArray): Boolean {
        if (segment.size < 10) return false
        if (segment[0] != 0xff.toByte() || segment[1] != 0xe1.toByte()) return false
        val declaredLength = ((segment[2].toInt() and 0xff) shl 8) or
            (segment[3].toInt() and 0xff)
        return declaredLength >= 8 && segment.size == declaredLength + 2 &&
            isExifSegmentPayload(segment.copyOfRange(4, segment.size))
    }

    private fun normalizeExifDimensions(segment: ByteArray, jpeg: File): ByteArray {
        val result = segment.copyOf()
        val tiffStart = 10
        if (tiffStart + 8 > result.size) return result

        val littleEndian = when {
            result[tiffStart] == 'I'.code.toByte() &&
                result[tiffStart + 1] == 'I'.code.toByte() -> true
            result[tiffStart] == 'M'.code.toByte() &&
                result[tiffStart + 1] == 'M'.code.toByte() -> false
            else -> return result
        }

        fun readUnsignedShort(offset: Int): Int {
            require(offset >= 0 && offset + 2 <= result.size) { "EXIF IFD 位置无效" }
            return if (littleEndian) {
                (result[offset].toInt() and 0xff) or
                    ((result[offset + 1].toInt() and 0xff) shl 8)
            } else {
                ((result[offset].toInt() and 0xff) shl 8) or
                    (result[offset + 1].toInt() and 0xff)
            }
        }

        fun readUnsignedInt(offset: Int): Long {
            require(offset >= 0 && offset + 4 <= result.size) { "EXIF IFD 位置无效" }
            var value = 0L
            for (index in 0 until 4) {
                val byte = result[offset + (if (littleEndian) index else 3 - index)]
                    .toInt() and 0xff
                value = (value shl 8) or byte.toLong()
            }
            return value
        }

        fun writeShort(offset: Int, value: Int) {
            if (littleEndian) {
                result[offset] = (value and 0xff).toByte()
                result[offset + 1] = ((value shr 8) and 0xff).toByte()
            } else {
                result[offset] = ((value shr 8) and 0xff).toByte()
                result[offset + 1] = (value and 0xff).toByte()
            }
        }

        fun writeInt(offset: Int, value: Long) {
            for (index in 0 until 4) {
                val shift = if (littleEndian) index * 8 else (3 - index) * 8
                result[offset + index] = ((value shr shift) and 0xff).toByte()
            }
        }

        val outputWidth = jpeg.inputStream().use { input -> readJpegSize(input).first }
        val outputHeight = readJpegSize(jpeg.inputStream()).second
        if (outputWidth <= 0 || outputHeight <= 0) return result

        fun writeNumericValue(offset: Int, type: Int, value: Int) {
            when (type) {
                3 -> writeShort(offset, value)
                4 -> writeInt(offset, value.toLong())
            }
        }

        fun patchIfd(offset: Long, isPrimary: Boolean): Long {
            val ifdStart = tiffStart + offset.toInt()
            val count = readUnsignedShort(ifdStart)
            if (count <= 0 || count > 512) return 0L

            var thumbnailOffset = 0L
            for (index in 0 until count) {
                val entry = ifdStart + 2 + index * 12
                if (entry + 12 > result.size) return 0L
                val tag = readUnsignedShort(entry)
                val type = readUnsignedShort(entry + 2)
                val valueCount = readUnsignedInt(entry + 4).toInt()
                if (valueCount != 1) continue

                when {
                    tag == 0x0112 && type == 3 -> writeShort(entry + 8, 1)
                    isPrimary && tag == 0x0100 -> writeNumericValue(entry + 8, type, outputWidth)
                    isPrimary && tag == 0x0101 -> writeNumericValue(entry + 8, type, outputHeight)
                    !isPrimary && tag == 0xa002 -> writeNumericValue(entry + 8, type, outputWidth)
                    !isPrimary && tag == 0xa003 -> writeNumericValue(entry + 8, type, outputHeight)
                    isPrimary && tag == 0x8769 && type == 4 -> thumbnailOffset = readUnsignedInt(entry + 8)
                }
            }
            return thumbnailOffset
        }

        runCatching {
            val ifdOffset = readUnsignedInt(tiffStart + 4)
            val subIfdOffset = patchIfd(ifdOffset, isPrimary = true)
            if (subIfdOffset > 0) {
                patchIfd(subIfdOffset, isPrimary = false)
            }
        }.onFailure { return segment }
        return result
    }

    private fun readJpegSize(input: java.io.InputStream): Pair<Int, Int> {
        while (true) {
            if (input.read() != 0xff) return 0 to 0
            var marker = input.read()
            if (marker < 0) return 0 to 0
            while (marker == 0xff) marker = input.read()
            if (marker == 0xd8 || marker == 0x01 || marker in 0xd0..0xd7) continue
            if (marker == 0xd9 || marker == 0xda) return 0 to 0

            val high = input.read()
            val low = input.read()
            if (high < 0 || low < 0) return 0 to 0
            val length = (high shl 8) or low
            if (length < 2) return 0 to 0
            if (marker == 0xc0 || marker == 0xc1 || marker == 0xc2 ||
                marker == 0xc3 || marker == 0xc5 || marker == 0xc6 || marker == 0xc7 ||
                marker == 0xc9 || marker == 0xca || marker == 0xcb || marker == 0xcd ||
                marker == 0xce || marker == 0xcf
            ) {
                if (length < 7) return 0 to 0
                input.skip(1)
                val heightHigh = input.read()
                val heightLow = input.read()
                val widthHigh = input.read()
                val widthLow = input.read()
                if (heightHigh < 0 || heightLow < 0 || widthHigh < 0 || widthLow < 0) {
                    return 0 to 0
                }
                return ((widthHigh shl 8) or widthLow) to ((heightHigh shl 8) or heightLow)
            }

            var remaining = length - 2
            while (remaining > 0) {
                val skipped = input.skip(remaining.toLong()).toInt()
                if (skipped <= 0) {
                    if (input.read() < 0) return 0 to 0
                    remaining -= 1
                } else {
                    remaining -= skipped
                }
            }
        }
    }

    private fun validateComposition(
        output: File,
        sourceInfo: MotionPhotoInfo,
        sha256: String
    ): MotionPhotoCompositionResult {
        val parsed = MotionPhotoReader.parse(output)
        val info = parsed.info
        if (parsed.status != MotionPhotoStatus.RECOGNIZED || info == null) {
            output.delete()
            return failure("导出文件自检失败：${parsed.reason ?: parsed.status.name}")
        }
        if (info.format != sourceInfo.format) {
            output.delete()
            return failure("导出文件格式不匹配：${info.format} / ${sourceInfo.format}")
        }
        if (info.videoOffset != output.length() - info.videoLength) {
            output.delete()
            return failure("导出文件视频段位置校验失败")
        }
        if (info.mp4Brand != sourceInfo.mp4Brand) {
            output.delete()
            return failure("导出文件 MP4 品牌校验失败")
        }
        if (sourceInfo.trailingVendorDataLength > 0L) {
            val expectedStandardVideoLength =
                sourceInfo.mp4PayloadLength + (info.videoLength - sourceInfo.videoLength)
            if (
                expectedStandardVideoLength <= 0L ||
                info.mp4PayloadLength != expectedStandardVideoLength ||
                info.trailingVendorDataLength != sourceInfo.trailingVendorDataLength
            ) {
                output.delete()
                return failure("导出文件 OPLUS 标准 MP4 或私有尾部长度不一致")
            }
        }
        if (sourceInfo.gainMapLength != info.gainMapLength) {
            output.delete()
            return failure("导出文件 GainMap 长度不一致")
        }

        return MotionPhotoCompositionResult(
            composition = MotionPhotoComposition(
                file = output,
                format = info.format,
                fileLength = output.length(),
                videoOffset = info.videoOffset,
                videoLength = info.videoLength,
                videoSha256 = sha256,
                mp4Brand = info.mp4Brand
            ),
            error = null
        )
    }

    private fun failure(reason: String) = MotionPhotoCompositionResult(
        composition = null,
        error = reason
    )
}
