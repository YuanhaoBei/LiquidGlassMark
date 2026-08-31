package com.autumn.liquidglass.diagnostics

import com.autumn.liquidglass.MotionPhotoInfo
import com.autumn.liquidglass.MotionPhotoReader
import com.autumn.liquidglass.MotionPhotoStatus
import com.autumn.liquidglass.photo.jpeg.JpegSegmentReader
import com.autumn.liquidglass.photo.motion.spec.MotionLayoutRegistry
import com.autumn.liquidglass.photo.xmp.XmpAttributes
import java.io.File
import java.io.PrintStream
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/**
 * 实况样张诊断工具（纯 JVM，不依赖设备，不读取画面内容）。
 *
 * 用法：
 *   gradle :app:diagnoseSample --args="样张A.jpg 样张B.jpg [--out 报告.md]"
 *
 * 传两个文件时自动输出结构对比；--out 可同时生成 Markdown 报告。
 */
fun main(args: Array<String>) {
    val output = PrintStream(System.out, true, Charsets.UTF_8)
    val outIndex = args.indexOf("--out")
    val markdownPath = if (outIndex >= 0 && outIndex + 1 < args.size) args[outIndex + 1] else null
    val xmpIndex = args.indexOf("--xmp")
    val dumpXmp = xmpIndex >= 0
    val excludedIndices = buildSet {
        if (outIndex >= 0) {
            add(outIndex)
            add(outIndex + 1)
        }
        if (xmpIndex >= 0) add(xmpIndex)
    }
    val pathArgs = args.filterIndexed { index, _ -> index !in excludedIndices }
    val files = pathArgs.map(::File).filter { it.isFile }

    if (files.isEmpty()) {
        output.println("用法：diagnoseSample <样张1.jpg> [样张2.jpg] [--out 报告.md]")
        return
    }

    val reports = files.map { analyze(it) }
    reports.forEach { report ->
        output.println(render(report))
        if (dumpXmp) {
            output.println("XMP 全文:")
            output.println(report.xmp ?: "-")
            output.println()
        }
        output.println()
    }
    if (reports.size >= 2) {
        output.println(renderDiff(reports[0], reports[1]))
        output.println()
    }

    markdownPath?.let { path ->
        File(path).writeText(
            reports.joinToString("\n\n") { renderMarkdown(it) } +
                if (reports.size >= 2) "\n\n" + renderMarkdownDiff(reports[0], reports[1]) else "",
            StandardCharsets.UTF_8
        )
        output.println("Markdown 报告已写入：$path")
    }
}

private data class SampleReport(
    val file: File,
    val sha256: String,
    val segments: List<JpegSegmentMarker>,
    val xmp: String?,
    val exifPresent: Boolean,
    val namespaces: List<String>,
    val keyFields: Map<String, String>,
    val parseStatus: MotionPhotoStatus,
    val parseReason: String?,
    val info: MotionPhotoInfo?,
    val mp4Boxes: List<Mp4Box>,
    val mp4TrailingLength: Long,
    val specExplanations: List<Pair<String, String>>,
    val originalityHint: String
)

private data class JpegSegmentMarker(val marker: String, val payloadLength: Int)

private data class Mp4Box(val type: String, val size: Long, val offset: Long)

private fun analyze(file: File): SampleReport {
    val length = file.length()
    var xmp: String? = null
    var exifPresent = false
    var consumedLength = 0L
    val markers = mutableListOf<JpegSegmentMarker>()

    file.inputStream().use { input ->
        val reader = JpegSegmentReader(input, length)
        val header = reader.readHeader()
        xmp = header.xmpPacket
        exifPresent = header.exifSegment != null
        consumedLength = header.consumedLength
        markers += header.segments.map { segment ->
            JpegSegmentMarker(markerName(segment.marker), segment.payload.size)
        }
    }

    val parse = MotionPhotoReader.parse(file)
    val info = parse.info
    val xmpText = xmp

    val keyFields = linkedMapOf(
        "GCamera:MotionPhoto" to "",
        "GCamera:MotionPhotoVersion" to "",
        "GCamera:MicroVideoOffset" to "",
        "GCamera:MicroVideoVersion" to "",
        "MiCamera:XMPMeta" to "",
        "OpCamera:MotionPhotoOwner" to "",
        "OpCamera:OLivePhotoVersion" to "",
        "OpCamera:VideoLength" to "",
        "VCamera:VMotionPhotoVersion" to "",
        "VCamera:VMotionPhotoSource" to "",
        "VCamera:VMediaKitVersion" to ""
    )
    if (xmpText != null) {
        keyFields.keys.forEach { name ->
            keyFields[name] = XmpAttributes.attribute(xmpText, name) ?: "-"
        }
    }

    val boxWalk = if (info != null) walkMp4Boxes(file, info) else listOf<Mp4Box>()
    val mp4TrailingLength = if (info != null && boxWalk.isNotEmpty()) {
        val lastEnd = boxWalk.last().offset + boxWalk.last().size
        (info.videoOffset + info.mp4PayloadLength - lastEnd).coerceAtLeast(0L)
    } else {
        0L
    }

    val specExplanations = if (xmpText != null) {
        MotionLayoutRegistry.explain(xmpText, length, consumedLength)
            .map { it.specId to if (it.matched) "命中：${it.detail}" else "未命中：${it.detail}" }
    } else {
        emptyList()
    }

    return SampleReport(
        file = file,
        sha256 = sha256(file),
        segments = markers,
        xmp = xmpText,
        exifPresent = exifPresent,
        namespaces = xmpText?.let(::extractNamespaces) ?: emptyList(),
        keyFields = keyFields,
        parseStatus = parse.status,
        parseReason = parse.reason,
        info = info,
        mp4Boxes = boxWalk,
        mp4TrailingLength = mp4TrailingLength,
        specExplanations = specExplanations,
        originalityHint = originalityHint(parse.status, xmpText)
    )
}

private fun walkMp4Boxes(file: File, info: MotionPhotoInfo): List<Mp4Box> {
    val boxes = mutableListOf<Mp4Box>()
    val payloadStart = info.videoOffset
    val payloadEnd = payloadStart + info.mp4PayloadLength
    try {
        RandomAccessFile(file, "r").use { random ->
            var position = payloadStart
            while (position + 8L <= payloadEnd && boxes.size < 64) {
                random.seek(position)
                var size = readUnsignedInt(random)
                val type = readFourCc(random)
                var headerLength = 8L
                if (size == 1L) {
                    size = random.readLong()
                    headerLength = 16L
                } else if (size == 0L) {
                    size = payloadEnd - position
                }
                if (size < headerLength || position + size > payloadEnd) {
                    break
                }
                boxes += Mp4Box(type, size, position)
                position += size
            }
        }
    } catch (_: Exception) {
        // 解剖属于尽力而为，失败时返回已读到的 box 列表
    }
    return boxes
}

private fun readUnsignedInt(random: RandomAccessFile): Long {
    var value = 0L
    repeat(4) {
        value = (value shl 8) or (random.read().toLong() and 0xff)
    }
    return value
}

private fun readFourCc(random: RandomAccessFile): String {
    val bytes = ByteArray(4)
    random.readFully(bytes)
    return String(bytes, StandardCharsets.ISO_8859_1)
}

private fun extractNamespaces(xmp: String): List<String> {
    return Regex("""xmlns:([A-Za-z0-9_-]+)\s*=\s*"([^"]+)"""").findAll(xmp)
        .map { it.groupValues[1] }
        .distinct()
        .toList()
}

private fun originalityHint(status: MotionPhotoStatus, xmp: String?): String {
    return when {
        status == MotionPhotoStatus.RECOGNIZED ->
            "疑似原始导出：识别到完整实况结构"
        status == MotionPhotoStatus.INVALID ->
            "疑似原始导出：发现实况元数据但结构未识别，适配价值最高"
        xmp != null ->
            "存疑：有 XMP 但无实况声明，可能被压缩或本就是静态照片"
        else ->
            "不可用：未发现 XMP；很可能被微信/网盘等二次压缩转存，不能作为适配依据"
    }
}

private fun sha256(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(128 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
    }
    return digest.digest().joinToString("") { byte ->
        (byte.toInt() and 0xff).toString(16).padStart(2, '0')
    }
}

private fun markerName(marker: Int): String = when (marker) {
    0xc0, 0xc1, 0xc2, 0xc3 -> "SOF$marker"
    0xc4 -> "DHT"
    0xc8 -> "JPG"
    0xcc -> "DAC"
    0xd0 -> "RST0"
    0xd8 -> "SOI"
    0xd9 -> "EOI"
    0xda -> "SOS"
    0xdb -> "DQT"
    0xdc -> "DNL"
    0xdd -> "DRI"
    0xde -> "DHP"
    0xdf -> "EXP"
    0xe0 -> "APP0"
    0xe1 -> "APP1"
    0xe2 -> "APP2"
    0xed -> "APP13"
    0xee -> "APP14"
    0xef -> "APP15"
    else -> "0x%02x".format(marker)
}

private fun render(report: SampleReport): String = buildString {
    appendLine("=== ${report.file.name} ===")
    appendLine("路径: ${report.file.absolutePath}")
    appendLine("大小: ${report.file.length()} B   SHA-256: ${report.sha256}")
    appendLine("原始性: ${report.originalityHint}")
    appendLine("JPEG 头部段: " + report.segments.joinToString(" ") { it.marker })
    val xmpBytes = report.xmp?.toByteArray(StandardCharsets.UTF_8)?.size ?: 0
    appendLine(
        "XMP: ${if (report.xmp != null) "存在" else "缺失"}" +
            (if (report.xmp != null) " (${xmpBytes} B)" else "") +
            "   EXIF APP1: ${if (report.exifPresent) "存在" else "缺失"}"
    )
    appendLine("XMP namespace: ${report.namespaces.joinToString(", ").ifEmpty { "-" }}")
    appendLine("关键字段:")
    report.keyFields.forEach { (name, value) ->
        appendLine("  $name = $value")
    }
    appendLine("Reader 结论: ${report.parseStatus}" + (report.parseReason?.let { "（$it）" } ?: ""))
    report.info?.let { info ->
        appendLine(
            "视频段: 起点 ${info.videoOffset}，总长 ${info.videoLength}，" +
                "标准 MP4 ${info.mp4PayloadLength}，私有尾部 ${info.trailingVendorDataLength}，" +
                "brand=${info.mp4Brand}"
        )
        appendLine(
            "MP4 顶层 box: " + report.mp4Boxes.joinToString(" ") { "${it.type}(${it.size})" }
        )
        appendLine("标准 MP4 结束后的尾部长度: ${report.mp4TrailingLength} B")
    }
    if (report.specExplanations.isNotEmpty()) {
        appendLine("Spec 匹配:")
        report.specExplanations.forEach { (id, detail) ->
            appendLine("  [$id] $detail")
        }
    }
}

private fun renderDiff(left: SampleReport, right: SampleReport): String = buildString {
    appendLine("=== 结构对比: ${left.file.name} vs ${right.file.name} ===")
    fun diffLine(label: String, a: String, b: String) {
        val mark = if (a == b) "=" else "≠"
        appendLine("[$mark] $label")
        if (a != b) {
            appendLine("      ${left.file.name}: $a")
            appendLine("      ${right.file.name}: $b")
        }
    }
    diffLine("Reader 结论", left.parseStatus.name, right.parseStatus.name)
    left.parseReason?.let { reason ->
        diffLine("失败原因", reason, right.parseReason ?: "-")
    }
    diffLine("XMP", if (left.xmp != null) "存在" else "缺失", if (right.xmp != null) "存在" else "缺失")
    diffLine("namespace 集合", left.namespaces.sorted().joinToString(","), right.namespaces.sorted().joinToString(","))
    left.keyFields.keys.forEach { name ->
        diffLine(name, left.keyFields[name] ?: "-", right.keyFields[name] ?: "-")
    }
    diffLine("MP4 brand", left.info?.mp4Brand ?: "-", right.info?.mp4Brand ?: "-")
    diffLine("标准 MP4 长度", left.info?.mp4PayloadLength?.toString() ?: "-", right.info?.mp4PayloadLength?.toString() ?: "-")
    diffLine("私有尾部长度", left.info?.trailingVendorDataLength?.toString() ?: "-", right.info?.trailingVendorDataLength?.toString() ?: "-")
    diffLine("标准 MP4 后尾部", left.mp4TrailingLength.toString(), right.mp4TrailingLength.toString())
}

private fun renderMarkdown(report: SampleReport): String = buildString {
    appendLine("## ${report.file.name}")
    appendLine()
    appendLine("| 项目 | 值 |")
    appendLine("|---|---|")
    appendLine("| 大小 | ${report.file.length()} B |")
    appendLine("| SHA-256 | `${report.sha256}` |")
    appendLine("| 原始性 | ${report.originalityHint} |")
    appendLine("| JPEG 头部段 | ${report.segments.joinToString(" ") { it.marker }} |")
    appendLine("| XMP | ${if (report.xmp != null) "存在" else "缺失"} |")
    appendLine("| EXIF APP1 | ${if (report.exifPresent) "存在" else "缺失"} |")
    appendLine("| namespace | ${report.namespaces.joinToString(", ").ifEmpty { "-" }} |")
    report.keyFields.forEach { (name, value) ->
        appendLine("| $name | $value |")
    }
    appendLine("| Reader 结论 | ${report.parseStatus}${report.parseReason?.let { "（$it）" } ?: ""} |")
    report.info?.let { info ->
        appendLine("| 视频段 | 起点 ${info.videoOffset}，总长 ${info.videoLength} |")
        appendLine("| 标准 MP4 / 尾部 | ${info.mp4PayloadLength} / ${info.trailingVendorDataLength} |")
        appendLine("| MP4 brand | ${info.mp4Brand} |")
        appendLine("| 顶层 box | ${report.mp4Boxes.joinToString(" ") { "${it.type}(${it.size})" }} |")
        appendLine("| 标准 MP4 后尾部 | ${report.mp4TrailingLength} B |")
    }
    report.specExplanations.forEach { (id, detail) ->
        appendLine("| spec:$id | $detail |")
    }
}

private fun renderMarkdownDiff(left: SampleReport, right: SampleReport): String = buildString {
    appendLine("## 对比: ${left.file.name} vs ${right.file.name}")
    appendLine()
    appendLine("| 项目 | ${left.file.name} | ${right.file.name} | 一致 |")
    appendLine("|---|---|---|---|")
    fun row(label: String, a: String, b: String) {
        appendLine("| $label | $a | $b | ${if (a == b) "Y" else "N"} |")
    }
    row("Reader 结论", left.parseStatus.name, right.parseStatus.name)
    row("XMP", if (left.xmp != null) "存在" else "缺失", if (right.xmp != null) "存在" else "缺失")
    row("namespace", left.namespaces.sorted().joinToString(","), right.namespaces.sorted().joinToString(","))
    left.keyFields.keys.forEach { name ->
        row(name, left.keyFields[name] ?: "-", right.keyFields[name] ?: "-")
    }
    row("MP4 brand", left.info?.mp4Brand ?: "-", right.info?.mp4Brand ?: "-")
    row("标准 MP4 长度", left.info?.mp4PayloadLength?.toString() ?: "-", right.info?.mp4PayloadLength?.toString() ?: "-")
    row("私有尾部", left.info?.trailingVendorDataLength?.toString() ?: "-", right.info?.trailingVendorDataLength?.toString() ?: "-")
}
