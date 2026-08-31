package com.autumn.liquidglass

import java.io.File
import java.io.FileInputStream

/**
 * 扫描 MP4 文件末尾的非标准 box（当前为厂商 uuid box）。
 * 这些 box 位于 moov 之后，包含厂商私有的播放元数据。
 * Media3 Transformer 重编码会丢弃它们，因此需要在重编码前提取并保留。
 */
object Mp4TrailingBoxScanner {

    private val StandardBoxTypes = setOf("ftyp", "free", "mdat", "moov", "moof", "mfra", "skip")

    data class ScanResult(
        /** 标准部分（ftyp 到最后一个标准 box）的字节数。 */
        val standardLength: Long,
        /** 厂商 box 的总字节数。为 0 表示没有尾部厂商 box。 */
        val trailingLength: Long
    ) {
        val hasTrailingBoxes: Boolean get() = trailingLength > 0L
    }

    fun scan(mp4File: File): ScanResult {
        require(mp4File.isFile && mp4File.length() > 0L) { "MP4 文件不存在或为空" }

        FileInputStream(mp4File).use { input ->
            var offset = 0L
            val fileLength = mp4File.length()
            var lastStandardBoxEnd = 0L

            while (offset < fileLength) {
                val remaining = fileLength - offset
                if (remaining < 8L) break

                val header = ByteArray(8)
                if (input.read(header) != 8) break

                val size32 = readUInt32(header, 0)
                val boxType = String(header, 4, 4, Charsets.ISO_8859_1)

                val (boxSize, headerSize) = if (size32 == 1L) {
                    // 64-bit extended size
                    val extSize = ByteArray(8)
                    if (input.read(extSize) != 8) break
                    val size = readUInt64(extSize, 0)
                    Pair(size, 16L)
                } else {
                    Pair(size32, 8L)
                }

                if (boxSize < headerSize || offset + boxSize > fileLength) break

                if (boxType in StandardBoxTypes) {
                    lastStandardBoxEnd = offset + boxSize
                }

                // Skip to the next box
                val skipAmount = boxSize - headerSize
                var skipped = 0L
                val buffer = ByteArray(64 * 1024)
                while (skipped < skipAmount) {
                    val toSkip = minOf(buffer.size.toLong(), skipAmount - skipped).toInt()
                    val read = input.read(buffer, 0, toSkip)
                    if (read < 0) break
                    skipped += read
                }
                offset += boxSize
            }

            val trailingLength = fileLength - lastStandardBoxEnd
            return ScanResult(
                standardLength = lastStandardBoxEnd,
                trailingLength = trailingLength
            )
        }
    }

    private fun readUInt32(bytes: ByteArray, offset: Int): Long {
        return ((bytes[offset].toLong() and 0xff) shl 24) or
            ((bytes[offset + 1].toLong() and 0xff) shl 16) or
            ((bytes[offset + 2].toLong() and 0xff) shl 8) or
            (bytes[offset + 3].toLong() and 0xff)
    }

    private fun readUInt64(bytes: ByteArray, offset: Int): Long {
        var result = 0L
        for (i in 0 until 8) {
            result = (result shl 8) or (bytes[offset + i].toLong() and 0xff)
        }
        return result
    }
}
