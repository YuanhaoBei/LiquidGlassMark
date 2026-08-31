package com.autumn.liquidglass

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.json.JSONObject

object SettingsPersistence {
    private const val PREFS_NAME = "liquid_glass_settings"
    private const val KEY_JSON = "watermark_settings"

    fun load(context: Context): WatermarkSettings {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = prefs.getString(KEY_JSON, null) ?: return WatermarkSettings()
        return try {
            fromJson(json)
        } catch (_: Exception) {
            WatermarkSettings()
        }
    }

    fun save(context: Context, settings: WatermarkSettings) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_JSON, toJson(settings)).commit()
    }

    private fun toJson(s: WatermarkSettings): String {
        val root = JSONObject()
        val info = JSONObject()
        info.put("model", s.info.model)
        info.put("camera", s.info.camera)
        info.put("datetime", s.info.datetime)
        info.put("location", s.info.location)
        info.put("showModel", s.info.showModel)
        info.put("showCamera", s.info.showCamera)
        info.put("showDatetime", s.info.showDatetime)
        info.put("showLocation", s.info.showLocation)
        root.put("info", info)

        val layout = JSONObject()
        layout.put("x", s.layout.x.toDouble())
        layout.put("y", s.layout.y.toDouble())
        layout.put("width", s.layout.width.toDouble())
        layout.put("height", s.layout.height.toDouble())
        layout.put("radius", s.layout.radius.toDouble())
        layout.put("leftPadding", s.layout.leftPadding.toDouble())
        layout.put("rightPadding", s.layout.rightPadding.toDouble())
        root.put("layout", layout)

        val typo = JSONObject()
        typo.put("fontId", s.typography.fontId)
        typo.put("sizeScale", s.typography.sizeScale.toDouble())
        typo.put("primaryColor", s.typography.primaryColor.toArgb().toLong())
        typo.put("secondaryColor", s.typography.secondaryColor.toArgb().toLong())
        typo.put("opacity", s.typography.opacity.toDouble())
        typo.put("modelSize", s.typography.modelSize.toDouble())
        typo.put("modelWeight", s.typography.modelWeight)
        typo.put("cameraSize", s.typography.cameraSize.toDouble())
        typo.put("cameraWeight", s.typography.cameraWeight)
        typo.put("datetimeSize", s.typography.datetimeSize.toDouble())
        typo.put("datetimeWeight", s.typography.datetimeWeight)
        typo.put("locationSize", s.typography.locationSize.toDouble())
        typo.put("locationWeight", s.typography.locationWeight)
        root.put("typography", typo)

        val glass = JSONObject()
        glass.put("refraction", s.glass.refraction.toDouble())
        glass.put("thickness", s.glass.thickness.toDouble())
        glass.put("dispersion", s.glass.dispersion.toDouble())
        glass.put("blur", s.glass.blur.toDouble())
        glass.put("blurShape", s.glass.blurShape.toDouble())
        glass.put("tint", s.glass.tint.toDouble())
        glass.put("temperature", s.glass.temperature.toDouble())
        glass.put("brightness", s.glass.brightness.toDouble())
        glass.put("contrast", s.glass.contrast.toDouble())
        glass.put("saturation", s.glass.saturation.toDouble())
        glass.put("bevel", s.glass.bevel.toDouble())
        glass.put("rim", s.glass.rim.toDouble())
        glass.put("shadow", s.glass.shadow.toDouble())
        glass.put("outline", s.glass.outline.toDouble())
        root.put("glass", glass)

        val logo = JSONObject()
        logo.put("logoId", s.logo.logoId)
        logo.put("widthScale", s.logo.widthScale.toDouble())
        logo.put("opacity", s.logo.opacity.toDouble())
        logo.put("visible", s.logo.visible)
        logo.put("dividerVisible", s.logo.dividerVisible)
        logo.put("dividerLength", s.logo.dividerLength.toDouble())
        logo.put("dividerOpacity", s.logo.dividerOpacity.toDouble())
        logo.put("tintColor", s.logo.tintColor)
        root.put("logo", logo)

        return root.toString()
    }

    private fun fromJson(json: String): WatermarkSettings {
        val root = JSONObject(json)
        val infoObj = root.optJSONObject("info") ?: JSONObject()
        val layoutObj = root.optJSONObject("layout") ?: JSONObject()
        val typoObj = root.optJSONObject("typography") ?: JSONObject()
        val glassObj = root.optJSONObject("glass") ?: JSONObject()
        val logoObj = root.optJSONObject("logo") ?: JSONObject()

        val info = WatermarkInfo(
            model = infoObj.optString("model", ""),
            camera = infoObj.optString("camera", ""),
            datetime = infoObj.optString("datetime", ""),
            location = infoObj.optString("location", ""),
            showModel = infoObj.optBoolean("showModel", true),
            showCamera = infoObj.optBoolean("showCamera", true),
            showDatetime = infoObj.optBoolean("showDatetime", true),
            showLocation = infoObj.optBoolean("showLocation", true)
        )

        val layout = LayoutSettings(
            x = layoutObj.optDouble("x", 0.50).toFloat(),
            y = layoutObj.optDouble("y", 0.82).toFloat(),
            width = layoutObj.optDouble("width", 0.46).toFloat(),
            height = layoutObj.optDouble("height", 78.0).toFloat(),
            radius = layoutObj.optDouble("radius", 27.0).toFloat(),
            leftPadding = layoutObj.optDouble("leftPadding", 14.0).toFloat(),
            rightPadding = layoutObj.optDouble("rightPadding", 14.0).toFloat()
        )

        val typography = TypographySettings(
            fontId = typoObj.optString("fontId", FontCatalog.defaultId),
            sizeScale = typoObj.optDouble("sizeScale", 1.0).toFloat(),
            primaryColor = Color(typoObj.optLong("primaryColor", 0xFFFFFFFFL).toInt()),
            secondaryColor = Color(typoObj.optLong("secondaryColor", 0xFFC9D4E0L).toInt()),
            opacity = typoObj.optDouble("opacity", 1.0).toFloat(),
            modelSize = typoObj.optDouble("modelSize", 15.5).toFloat(),
            modelWeight = typoObj.optInt("modelWeight", 650),
            cameraSize = typoObj.optDouble("cameraSize", 12.5).toFloat(),
            cameraWeight = typoObj.optInt("cameraWeight", 600),
            datetimeSize = typoObj.optDouble("datetimeSize", 10.5).toFloat(),
            datetimeWeight = typoObj.optInt("datetimeWeight", 500),
            locationSize = typoObj.optDouble("locationSize", 10.5).toFloat(),
            locationWeight = typoObj.optInt("locationWeight", 500)
        )

        val glass = GlassSettings(
            refraction = glassObj.optDouble("refraction", 0.0).toFloat(),
            thickness = glassObj.optDouble("thickness", 1.22).toFloat(),
            dispersion = glassObj.optDouble("dispersion", 0.0).toFloat(),
            blur = glassObj.optDouble("blur", 0.0).toFloat(),
            blurShape = glassObj.optDouble("blurShape", 0.0).toFloat(),
            tint = glassObj.optDouble("tint", 0.03).toFloat(),
            temperature = glassObj.optDouble("temperature", 0.0).toFloat(),
            brightness = glassObj.optDouble("brightness", 0.012).toFloat(),
            contrast = glassObj.optDouble("contrast", 0.96).toFloat(),
            saturation = glassObj.optDouble("saturation", 1.06).toFloat(),
            bevel = glassObj.optDouble("bevel", 17.0).toFloat(),
            rim = glassObj.optDouble("rim", 1.0).toFloat(),
            shadow = glassObj.optDouble("shadow", 0.48).toFloat(),
            outline = glassObj.optDouble("outline", 0.055).toFloat()
        )

        val logo = LogoSettings(
            logoId = logoObj.optString("logoId", LogoCatalog.defaultId),
            widthScale = logoObj.optDouble("widthScale", 1.0).toFloat(),
            opacity = logoObj.optDouble("opacity", 0.92).toFloat(),
            visible = logoObj.optBoolean("visible", true),
            dividerVisible = logoObj.optBoolean("dividerVisible", true),
            dividerLength = logoObj.optDouble("dividerLength", 0.6).toFloat(),
            dividerOpacity = logoObj.optDouble("dividerOpacity", 0.34).toFloat(),
            tintColor = logoObj.optLong("tintColor", 0L)
        )

        return WatermarkSettings(info = info, layout = layout, typography = typography, glass = glass, logo = logo)
    }
}
