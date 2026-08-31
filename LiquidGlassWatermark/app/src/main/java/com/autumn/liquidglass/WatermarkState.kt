package com.autumn.liquidglass

import androidx.compose.ui.graphics.Color

data class WatermarkInfo(
    val model: String = "",
    val camera: String = "",
    val datetime: String = "",
    val location: String = "",
    val showModel: Boolean = true,
    val showCamera: Boolean = true,
    val showDatetime: Boolean = true,
    val showLocation: Boolean = true
)

data class LayoutSettings(
    val x: Float = 0.50f,
    val y: Float = 0.82f,
    val width: Float = 0.46f,
    val height: Float = 78f,
    val radius: Float = 27f,
    val leftPadding: Float = 14f,
    val rightPadding: Float = 14f
)

data class TypographySettings(
    val fontId: String = FontCatalog.defaultId,
    val sizeScale: Float = 1f,
    val primaryColor: Color = Color.White,
    val secondaryColor: Color = Color(0xFFC9D4E0),
    val opacity: Float = 1f,
    val modelSize: Float = 15.5f,
    val modelWeight: Int = 650,
    val cameraSize: Float = 12.5f,
    val cameraWeight: Int = 600,
    val datetimeSize: Float = 10.5f,
    val datetimeWeight: Int = 500,
    val locationSize: Float = 10.5f,
    val locationWeight: Int = 500
)

data class GlassSettings(
    val refraction: Float = 0f,
    val thickness: Float = 1.22f,
    val dispersion: Float = 0f,
    val blur: Float = 0f,
    val blurShape: Float = 0f,
    val tint: Float = 0.03f,
    val temperature: Float = 0f,
    val brightness: Float = 0.012f,
    val contrast: Float = 0.96f,
    val saturation: Float = 1.06f,
    val bevel: Float = 17f,
    val rim: Float = 1f,
    val shadow: Float = 0.48f,
    val outline: Float = 0.055f
)

data class LogoSettings(
    val logoId: String = LogoCatalog.defaultId,
    val widthScale: Float = 1f,
    val opacity: Float = 0.92f,
    val visible: Boolean = true,
    val dividerVisible: Boolean = true,
    val dividerLength: Float = 0.6f,
    val dividerOpacity: Float = 0.34f,
    val tintColor: Long = 0L
)

data class WatermarkSettings(
    val info: WatermarkInfo = WatermarkInfo(),
    val layout: LayoutSettings = LayoutSettings(),
    val typography: TypographySettings = TypographySettings(),
    val glass: GlassSettings = GlassSettings(),
    val logo: LogoSettings = LogoSettings()
)
