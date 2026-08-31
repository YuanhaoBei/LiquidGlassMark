package com.autumn.liquidglass.export

import com.autumn.liquidglass.MotionPhotoComposer
import com.autumn.liquidglass.MotionPhotoComposition
import com.autumn.liquidglass.MotionPhotoCompositionResult
import com.autumn.liquidglass.MotionPhotoFormat
import com.autumn.liquidglass.MotionPhotoReader
import com.autumn.liquidglass.MotionPhotoStatus
import com.autumn.liquidglass.photo.jpeg.JPEG_XMP_HEADER_BYTES
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets

/**
 * 归一化导出：将任何厂商的实况照片统一输出为标准 Google Container 格式。
 *
 * 输入不依赖 spec 系统——调用方已经提取了封面 JPEG 和视频 MP4。
 * GainMap 的亮度效果已提前合成为底图像素（由 Exporter 处理），
 * 因此输出的 XMP 不包含 hdrgm / GainMap 引用，也不携带厂商私有字段。
 *
 * 输出结构：[SOI][XMP APP1][cover JPEG body][MP4 video]
 * 所有平台的相册、微信、抖音均以 Google Container 标准解析。
 */
object StandardMotionComposer {

    fun compose(
        coverJpeg: File,
        video: File,
        output: File
    ): MotionPhotoCompositionResult {
        if (!coverJpeg.isFile || coverJpeg.length() <= 0L) {
            return failure("归一化封面 JPEG 不存在或为空")
        }
        if (!video.isFile || video.length() <= 0L) {
            return failure("归一化视频不存在或为空")
        }

        return try {
            output.delete()

            val xmpSegment = buildXmpSegmentIteratively(
                coverJpegLength = coverJpeg.length(),
                videoLength = video.length()
            )

            FileOutputStream(output).use { target ->
                writeJpegWithXmp(coverJpeg, xmpSegment, target)
                video.inputStream().use { source ->
                    source.copyTo(target)
                }
                target.flush()
            }

            validateOutput(output, video)
        } catch (error: Exception) {
            output.delete()
            failure("归一化合成失败：${error.message ?: error.javaClass.simpleName}")
        }
    }

    private fun buildXmpSegmentIteratively(
        coverJpegLength: Long,
        videoLength: Long
    ): ByteArray {
        var primaryLength = 0L
        var xmpSegment = ByteArray(0)

        repeat(4) {
            val xmpText = buildStandardXmp(primaryLength, videoLength)
            xmpSegment = buildXmpSegment(xmpText)
            // Primary Length = XMP segment size + cover JPEG total size
            primaryLength = xmpSegment.size + coverJpegLength
        }

        val xmpText = buildStandardXmp(primaryLength, videoLength)
        return buildXmpSegment(xmpText)
    }

    internal fun buildStandardXmp(primaryLength: Long, videoLength: Long): String {
        return """
            <x:xmpmeta xmlns:x="adobe:ns:meta/">
              <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
                <rdf:Description rdf:about=""
                    xmlns:GCamera="http://ns.google.com/photos/1.0/camera/"
                    xmlns:Container="http://ns.google.com/photos/1.0/container/"
                    xmlns:Item="http://ns.google.com/photos/1.0/container/item/"
                  GCamera:MotionPhoto="1"
                  GCamera:MotionPhotoVersion="1"
                  GCamera:MotionPhotoPresentationTimestampUs="0">
                  <Container:Directory>
                    <rdf:Seq>
                      <rdf:li rdf:parseType="Resource">
                        <Container:Item
                          Item:Mime="image/jpeg"
                          Item:Semantic="Primary"
                          Item:Length="$primaryLength"
                          Item:Padding="0"/>
                      </rdf:li>
                      <rdf:li rdf:parseType="Resource">
                        <Container:Item
                          Item:Mime="video/mp4"
                          Item:Semantic="MotionPhoto"
                          Item:Length="$videoLength"
                          Item:Padding="0"/>
                      </rdf:li>
                    </rdf:Seq>
                  </Container:Directory>
                </rdf:Description>
              </rdf:RDF>
            </x:xmpmeta>
        """.trimIndent()
    }

    private fun buildXmpSegment(xmpText: String): ByteArray {
        val packet = xmpText.toByteArray(StandardCharsets.UTF_8)
        val payloadLength = JPEG_XMP_HEADER_BYTES.size + packet.size
        require(payloadLength + 2 <= 0xffff) { "XMP 超过 APP1 段限制" }

        return ByteArray(payloadLength + 4).also { result ->
            result[0] = 0xff.toByte()
            result[1] = 0xe1.toByte()
            result[2] = ((payloadLength + 2) shr 8).toByte()
            result[3] = ((payloadLength + 2) and 0xff).toByte()
            JPEG_XMP_HEADER_BYTES.copyInto(result, 4)
            packet.copyInto(result, 4 + JPEG_XMP_HEADER_BYTES.size)
        }
    }

    /**
     * 写入 JPEG：SOI → XMP APP1 → 原始 JPEG 的剩余部分（DQT/SOF/DHT/SOS/数据/EOI）。
     * 原始 JPEG 从 Bitmap.compress 输出，没有已有 XMP 或 EXIF，只需在 SOI 后插入 XMP。
     */
    private fun writeJpegWithXmp(coverJpeg: File, xmpSegment: ByteArray, target: FileOutputStream) {
        coverJpeg.inputStream().use { input ->
            // Verify SOI
            val soi = ByteArray(2)
            if (input.read(soi) != 2 || soi[0] != 0xff.toByte() || soi[1] != 0xd8.toByte()) {
                throw IllegalStateException("封面不是有效 JPEG")
            }

            // Write SOI
            target.write(soi)

            // Write XMP APP1
            target.write(xmpSegment)

            // Copy rest of JPEG (from byte 2 to EOI)
            input.copyTo(target)
        }
    }

    private fun validateOutput(output: File, video: File): MotionPhotoCompositionResult {
        val parsed = MotionPhotoReader.parse(output)
        val info = parsed.info
        if (parsed.status != MotionPhotoStatus.RECOGNIZED || info == null) {
            output.delete()
            return failure("归一化导出文件自检失败：${parsed.reason ?: parsed.status.name}")
        }
        if (info.format != MotionPhotoFormat.GOOGLE_CONTAINER) {
            output.delete()
            return failure("归一化导出格式异常：${info.format}，期望 GOOGLE_CONTAINER")
        }
        if (info.videoOffset + info.videoLength != output.length()) {
            output.delete()
            return failure("归一化导出视频段未贴文件尾")
        }

        return MotionPhotoCompositionResult(
            composition = MotionPhotoComposition(
                file = output,
                format = info.format,
                fileLength = output.length(),
                videoOffset = info.videoOffset,
                videoLength = info.videoLength,
                videoSha256 = computeVideoSha256(video),
                mp4Brand = info.mp4Brand
            ),
            error = null
        )
    }

    private fun computeVideoSha256(video: File): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        video.inputStream().use { source ->
            val buffer = ByteArray(128 * 1024)
            while (true) {
                val count = source.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { byte ->
            (byte.toInt() and 0xff).toString(16).padStart(2, '0')
        }
    }

    private fun failure(reason: String) = MotionPhotoCompositionResult(
        composition = null,
        error = reason
    )
}
