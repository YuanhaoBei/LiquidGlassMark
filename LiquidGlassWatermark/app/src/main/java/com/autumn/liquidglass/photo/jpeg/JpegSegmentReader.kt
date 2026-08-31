package com.autumn.liquidglass.photo.jpeg

import java.io.DataInputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets

const val JPEG_XMP_HEADER = "http://ns.adobe.com/xap/1.0/\u0000"

val JPEG_XMP_HEADER_BYTES: ByteArray =
    JPEG_XMP_HEADER.toByteArray(StandardCharsets.ISO_8859_1)

fun isXmpSegmentPayload(payload: ByteArray): Boolean {
    return payload.size > JPEG_XMP_HEADER_BYTES.size &&
        payload.copyOfRange(0, JPEG_XMP_HEADER_BYTES.size)
            .contentEquals(JPEG_XMP_HEADER_BYTES)
}

fun isExifSegmentPayload(payload: ByteArray): Boolean {
    val header = "Exif\u0000\u0000".toByteArray(StandardCharsets.ISO_8859_1)
    return payload.size > header.size &&
        payload.copyOfRange(0, header.size).contentEquals(header)
}

data class JpegSegment(
    val marker: Int,
    val payload: ByteArray,
    val payloadOffset: Long
)

data class JpegHeader(
    val xmpPacket: String?,
    val exifSegment: ByteArray?,
    val consumedLength: Long,
    val segments: List<JpegSegment> = emptyList()
)

/**
 * 只扫描 JPEG 头部（到 SOS 为止）的顺序读取器。
 * [readAt] 必须读取位于头部之后的字节，例如 Motion Photo 的视频段。
 */
class JpegSegmentReader(input: InputStream, private val fileLength: Long) {
    private val input = DataInputStream(input)
    private var position = 0L

    fun readHeader(): JpegHeader {
        if (readUnsignedShort() != 0xffd8) {
            throw IllegalArgumentException("照片不是有效 JPEG")
        }

        var xmpPacket: String? = null
        var exifSegment: ByteArray? = null
        val segments = mutableListOf<JpegSegment>()
        while (position < fileLength) {
            if (readUnsignedByte() != 0xff) {
                throw IllegalArgumentException("JPEG marker 前缺少 0xFF")
            }

            var marker = readUnsignedByte()
            while (marker == 0xff) {
                marker = readUnsignedByte()
            }

            if (marker == 0xd9 || marker == 0xda) break
            if (marker == 0x01 || marker in 0xd0..0xd7) continue

            val segmentLength = readUnsignedShort()
            if (segmentLength < 2) {
                throw IllegalArgumentException("JPEG segment 长度无效")
            }
            val payloadLength = segmentLength - 2
            if (position + payloadLength > fileLength) {
                throw IllegalArgumentException("JPEG segment 超出文件长度")
            }
            if (payloadLength > MAX_METADATA_LENGTH) {
                throw IllegalArgumentException("JPEG metadata segment 过大")
            }

            val payloadOffset = position
            val payload = ByteArray(payloadLength)
            input.readFully(payload)
            position += payloadLength
            segments += JpegSegment(marker, payload, payloadOffset)

            if (marker == 0xe1 && xmpPacket == null && isXmpSegmentPayload(payload)) {
                xmpPacket = String(
                    payload,
                    JPEG_XMP_HEADER_BYTES.size,
                    payload.size - JPEG_XMP_HEADER_BYTES.size,
                    StandardCharsets.UTF_8
                )
            }

            if (marker == 0xe1 && exifSegment == null && isExifSegmentPayload(payload)) {
                exifSegment = ByteArray(payloadLength + 4).also { segment ->
                    segment[0] = 0xff.toByte()
                    segment[1] = 0xe1.toByte()
                    segment[2] = (segmentLength shr 8).toByte()
                    segment[3] = (segmentLength and 0xff).toByte()
                    payload.copyInto(segment, 4)
                }
            }
        }

        return JpegHeader(xmpPacket, exifSegment, position, segments)
    }

    fun readAt(offset: Long, length: Int): ByteArray {
        if (offset < position) {
            throw IllegalArgumentException("无法回读视频段")
        }
        skipExact(offset - position)
        val result = ByteArray(length)
        input.readFully(result)
        position += length.toLong()
        return result
    }

    private fun skipExact(count: Long) {
        var remaining = count
        while (remaining > 0) {
            val skipped = input.skip(remaining)
            if (skipped <= 0) {
                val byte = input.read()
                if (byte < 0) throw IllegalArgumentException("照片数据提前结束")
                remaining -= 1
            } else {
                remaining -= skipped
            }
        }
        position += count
    }

    private fun readUnsignedByte(): Int {
        val value = input.readUnsignedByte()
        position += 1
        return value
    }

    private fun readUnsignedShort(): Int {
        val value = input.readUnsignedShort()
        position += 2
        return value
    }

    private companion object {
        const val MAX_METADATA_LENGTH = 2 * 1024 * 1024
    }
}
