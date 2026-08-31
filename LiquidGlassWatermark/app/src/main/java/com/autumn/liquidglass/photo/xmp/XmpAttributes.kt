package com.autumn.liquidglass.photo.xmp

/**
 * XMP 文本里“属性名 = "值"”的统一读写入口。
 * 识别和合成都必须经过这里，避免正则散落在各处后行为漂移。
 */
object XmpAttributes {

    fun attribute(source: String, name: String): String? {
        val match = Regex("""$name\s*=\s*"([^"]*)"""").find(source) ?: return null
        return match.groupValues[1]
    }

    fun replaceAttribute(source: String, name: String, value: Long): String {
        val regex = Regex("""$name\s*=\s*"[^"]*"""")
        require(regex.containsMatchIn(source)) { "XMP 缺少 $name 属性" }
        return regex.replace(source) { "$name=\"$value\"" }
    }
}
