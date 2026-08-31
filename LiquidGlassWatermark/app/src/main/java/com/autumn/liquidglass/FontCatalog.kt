package com.autumn.liquidglass

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.graphics.Typeface
import androidx.annotation.FontRes
import androidx.core.content.res.ResourcesCompat
import java.io.File

enum class AppFont(
    val id: String,
    val label: String,
    @FontRes val resId: Int
) {
    System("system", "系统默认", 0),
    PorscheBold("porsche-bold", "保时捷加粗", R.font.font_porsche_bold),
    HandsomeA("handsome-a", "帅气的A", R.font.font_handsome_a),
    StarryWing("starry-wing", "星空之翼", R.font.font_starry_wing),
    Custom1704("custom-1704", "自定义 1704", R.font.font_custom_1704),
    Font414("font-414", "字体 414", R.font.font_414)
}

data class ImportedFont(
    val id: String,
    val displayName: String,
    val file: File
)

object FontCatalog {
    val defaultId: String = AppFont.System.id
    private const val CustomPrefix = "custom:"

    fun byId(id: String): AppFont = AppFont.entries.firstOrNull { it.id == id } ?: AppFont.System

    fun isCustomId(id: String): Boolean = id.startsWith(CustomPrefix)

    fun typeface(context: Context, id: String, importedFonts: List<ImportedFont>): Typeface {
        if (!isCustomId(id)) {
            val font = byId(id)
            if (font.resId == 0) return Typeface.DEFAULT
            return ResourcesCompat.getFont(context, font.resId) ?: Typeface.DEFAULT
        }

        val font = importedFonts.firstOrNull { it.id == id } ?: return Typeface.DEFAULT
        return runCatching { Typeface.createFromFile(font.file) }.getOrDefault(Typeface.DEFAULT)
    }

    fun displayName(id: String, importedFonts: List<ImportedFont>): String {
        if (!isCustomId(id)) return byId(id).label
        return importedFonts.firstOrNull { it.id == id }?.displayName ?: "已导入字体"
    }

    fun imported(context: Context): List<ImportedFont> {
        val directory = File(context.cacheDir, "fonts")
        return directory.listFiles { file -> file.isFile && file.extension.lowercase() in setOf("ttf", "otf") }
            ?.map { file ->
                ImportedFont(
                    id = CustomPrefix + file.name,
                    displayName = file.nameWithoutExtension.replace(Regex("""^\d+-"""), ""),
                    file = file
                )
            }
            ?.sortedBy { it.displayName.lowercase() }
            ?: emptyList()
    }

    fun import(context: Context, uri: Uri): ImportedFont {
        val sourceName = queryDisplayName(context, uri)
        val displayName = sourceName
            ?.substringBeforeLast('.')
            ?.takeIf { it.isNotBlank() }
            ?.replace(Regex("""[\\/:*?"<>|]"""), "_")
            ?.take(60)
            ?.takeIf { it.isNotBlank() }
            ?: "导入字体"
        val extension = sourceName?.substringAfterLast('.', "")?.lowercase()
            ?.takeIf { it in setOf("ttf", "otf") }
            ?: uri.toString().substringAfterLast('.', "").lowercase().takeIf { it in setOf("ttf", "otf") }
            ?: error("仅支持 TTF / OTF 字体")

        val directory = File(context.cacheDir, "fonts").apply { mkdirs() }
        val safeTime = System.currentTimeMillis()
        val file = File(directory, "$safeTime-$displayName.$extension")
        context.contentResolver.openInputStream(uri)?.use { input ->
            file.outputStream().use { output -> input.copyTo(output) }
        } ?: error("无法读取字体文件")

        val typeface = runCatching { Typeface.createFromFile(file) }.getOrNull()
        if (typeface == null) {
            file.delete()
            error("字体文件无法加载")
        }
        return ImportedFont(
            id = CustomPrefix + file.name,
            displayName = displayName,
            file = file
        )
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) {
                return cursor.getString(index)
            }
        }
        return null
    }
}
