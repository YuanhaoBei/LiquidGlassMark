package com.autumn.liquidglass.ui

import android.graphics.Typeface
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import androidx.activity.ComponentActivity
import android.content.ContextWrapper
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.layout.ContentScale
import com.autumn.liquidglass.*
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
@Composable
internal fun AdjustablePanel(
    currentHeight: androidx.compose.ui.unit.Dp,
    minHeight: androidx.compose.ui.unit.Dp,
    maxHeight: androidx.compose.ui.unit.Dp,
    onHeightChange: (androidx.compose.ui.unit.Dp) -> Unit,
    sheetColor: Color,
    accent: Color,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val currentHeightState = rememberUpdatedState(currentHeight)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
            .background(sheetColor)
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(currentHeight)
                .pointerInput(Unit) {
                    detectVerticalDragGestures { change, dragAmount ->
                        change.consume()
                        val deltaDp = with(density) { (-dragAmount).toDp() }
                        onHeightChange(
                            (currentHeightState.value + deltaDp).coerceIn(minHeight, maxHeight)
                        )
                    }
                }
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, bottom = 8.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(width = 44.dp, height = 4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(accent.copy(alpha = 0.65f))
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "拖动调整面板",
                        color = Color(0xFF7C8794),
                        fontSize = 10.sp
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                content()
            }
        }
    }
}

@Composable
internal fun ControlPanelContent(
    selectedTab: ControlTab,
    onSelectTab: (ControlTab) -> Unit,
    settings: WatermarkSettings,
    onSettingsChange: (WatermarkSettings) -> Unit,
    importedFonts: List<ImportedFont>,
    onImportFont: () -> Unit,
    exifStatus: String,
    motionPhoto: MotionPhotoParseResult?,
    motionVideo: ExtractedMotionVideo?,
    motionVideoError: String?,
    metadataIssues: List<String>,
    textMuted: Color,
    accent: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF101318))
            .padding(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ControlTab.entries.forEach { tab ->
            val selected = selectedTab == tab
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { onSelectTab(tab) }
                    .background(if (selected) accent else Color.Transparent)
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = tab.label,
                    color = if (selected) Color(0xFF05222B) else textMuted,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(14.dp))
    when (selectedTab) {
        ControlTab.Info -> InfoPanel(
            settings = settings,
            onSettingsChange = onSettingsChange,
            status = exifStatus,
            motionPhoto = motionPhoto,
            motionVideo = motionVideo,
            motionVideoError = motionVideoError,
            metadataIssues = metadataIssues,
            textMuted = textMuted
        )

        ControlTab.Capsule -> CapsulePanel(
            settings = settings,
            onSettingsChange = onSettingsChange,
            textMuted = textMuted,
            accent = accent
        )

        ControlTab.Font -> FontPanel(
            settings = settings,
            onSettingsChange = onSettingsChange,
            importedFonts = importedFonts,
            onImportFont = onImportFont,
            textMuted = textMuted,
            accent = accent
        )

        ControlTab.Logo -> LogoPanel(
            settings = settings,
            onSettingsChange = onSettingsChange,
            textMuted = textMuted,
            accent = accent
        )
    }
}

internal tailrec fun android.content.Context.findComponentActivity(): ComponentActivity? =
    when (this) {
        is ComponentActivity -> this
        is ContextWrapper -> baseContext.findComponentActivity()
        else -> null
    }

internal suspend fun decodeBitmap(
    source: ImageDecoder.Source,
    targetWidth: Int,
    targetHeight: Int
): Bitmap {
    val decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val sample = ceil(
            max(
                info.size.width.toFloat() / targetWidth,
                info.size.height.toFloat() / targetHeight
            )
        ).toInt().coerceAtLeast(1)
        decoder.setTargetSampleSize(sample)
    }

    if (decoded.config == Bitmap.Config.HARDWARE) {
        throw IllegalStateException("照片解码器返回了硬件位图")
    }

    val scale = min(
        targetWidth.toFloat() / decoded.width,
        targetHeight.toFloat() / decoded.height
    )
    if (scale >= 1f || decoded.width <= 0 || decoded.height <= 0) return decoded
    return Bitmap.createScaledBitmap(
        decoded,
        (decoded.width * scale).roundToInt().coerceAtLeast(1),
        (decoded.height * scale).roundToInt().coerceAtLeast(1),
        true
    )
}

@Composable
internal fun EmptyPreview(muted: Color, primary: Color) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(16.dp))
                .border(1.dp, muted.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
        )
        Text(
            text = "选择一张照片开始",
            color = primary,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium
        )
        Text(
            text = "预览固定在上方，调节面板不会推动照片",
            color = muted,
            fontSize = 12.sp
        )
    }
}

@Composable
internal fun InfoPanel(
    settings: WatermarkSettings,
    onSettingsChange: (WatermarkSettings) -> Unit,
    status: String,
    motionPhoto: MotionPhotoParseResult?,
    motionVideo: ExtractedMotionVideo?,
    motionVideoError: String?,
    metadataIssues: List<String>,
    textMuted: Color
) {
    SectionTitle("照片信息", textMuted)
    Text(
        text = status,
        color = Color(0xFF67E8F9),
        fontSize = 12.sp
    )
    metadataIssues.forEach { issue ->
        Spacer(modifier = Modifier.size(6.dp))
        Text(
            text = issue,
            color = Color(0xFFFFB86B),
            fontSize = 12.sp
        )
    }
    motionPhoto?.let { result ->
        Spacer(modifier = Modifier.size(6.dp))
        Text(
            text = result.description(),
            color = when (result.status) {
                MotionPhotoStatus.RECOGNIZED -> Color(0xFFA7E3C6)
                MotionPhotoStatus.STATIC_PHOTO -> textMuted
                MotionPhotoStatus.INVALID -> Color(0xFFFFB4B4)
            },
            fontSize = 12.sp
        )
    }
    if (motionPhoto?.status == MotionPhotoStatus.RECOGNIZED) {
        val video = motionVideo
        val extractionText = when {
            video != null -> "实况视频已校验：${formatSeconds(video.durationMillis)}，" +
                "${video.displayWidth}x${video.displayHeight}，SHA-256 ${video.sha256.take(12)}"
            motionVideoError != null -> "实况视频不可用：$motionVideoError，已按静态照片预览"
            else -> "实况视频等待提取"
        }
        Spacer(modifier = Modifier.size(4.dp))
        Text(
            text = extractionText,
            color = if (video != null) {
                Color(0xFFA7E3C6)
            } else {
                Color(0xFFFFB4B4)
            },
            fontSize = 12.sp
        )
    }
    Spacer(modifier = Modifier.size(10.dp))
    InfoField("机型", settings.info.model) { value ->
        onSettingsChange(settings.copy(info = settings.info.copy(model = value)))
    }
    InfoField("拍摄参数", settings.info.camera) { value ->
        onSettingsChange(settings.copy(info = settings.info.copy(camera = value)))
    }
    InfoField("日期时间", settings.info.datetime) { value ->
        onSettingsChange(settings.copy(info = settings.info.copy(datetime = value)))
    }
    InfoField("经纬度", settings.info.location) { value ->
        onSettingsChange(settings.copy(info = settings.info.copy(location = value)))
    }
}

internal fun formatSeconds(millis: Long): String {
    val seconds = millis / 1000.0
    return if (seconds >= 10.0) {
        String.format(Locale.US, "%.1fs", seconds)
    } else {
        String.format(Locale.US, "%.2fs", seconds)
    }
}

@Composable
internal fun InfoField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
    )
}

@Composable
internal fun CapsulePanel(
    settings: WatermarkSettings,
    onSettingsChange: (WatermarkSettings) -> Unit,
    textMuted: Color,
    accent: Color
) {
    val layout = settings.layout
    val glass = settings.glass

    SectionTitle("排版", textMuted)
    SliderRow("水平位置", layout.x, 0.05f, 0.95f, accent) { value ->
        onSettingsChange(settings.copy(layout = layout.copy(x = value)))
    }
    SliderRow("垂直位置", layout.y, 0.05f, 0.95f, accent) { value ->
        onSettingsChange(settings.copy(layout = layout.copy(y = value)))
    }
    SliderRow("宽度", layout.width, 0.24f, 0.90f, accent) { value ->
        onSettingsChange(settings.copy(layout = layout.copy(width = value)))
    }
    SliderRow("高度", layout.height, 52f, 130f, accent) { value ->
        onSettingsChange(settings.copy(layout = layout.copy(height = value)))
    }
    SliderRow("圆角", layout.radius, 0f, 64f, accent) { value ->
        onSettingsChange(settings.copy(layout = layout.copy(radius = value)))
    }
    SliderRow("左侧距离", layout.leftPadding, 0f, 40f, accent) { value ->
        onSettingsChange(settings.copy(layout = layout.copy(leftPadding = value)))
    }
    SliderRow("右侧距离", layout.rightPadding, 0f, 40f, accent) { value ->
        onSettingsChange(settings.copy(layout = layout.copy(rightPadding = value)))
    }

    SectionTitle("折射", textMuted)
    SliderRow("强度", glass.refraction, -45f, 45f, accent) { value ->
        onSettingsChange(settings.copy(glass = glass.copy(refraction = value)))
    }
    SliderRow("厚度", glass.thickness, 0.2f, 2.5f, accent) { value ->
        onSettingsChange(settings.copy(glass = glass.copy(thickness = value)))
    }
    SliderRow("色散", glass.dispersion, 0f, 10f, accent) { value ->
        onSettingsChange(settings.copy(glass = glass.copy(dispersion = value)))
    }
    SliderRow("模糊", glass.blur, 0f, 30f, accent) { value ->
        onSettingsChange(settings.copy(glass = glass.copy(blur = value)))
    }
    SliderRow("形状模糊", glass.blurShape, 0f, 1f, accent) { value ->
        onSettingsChange(settings.copy(glass = glass.copy(blurShape = value)))
    }

    SectionTitle("色彩", textMuted)
    SliderRow("白色罩", glass.tint, 0f, 0.40f, accent) { value ->
        onSettingsChange(settings.copy(glass = glass.copy(tint = value)))
    }
    SliderRow("色温", glass.temperature, -0.5f, 0.5f, accent) { value ->
        onSettingsChange(settings.copy(glass = glass.copy(temperature = value)))
    }
    SliderRow("亮度", glass.brightness, -0.10f, 0.10f, accent) { value ->
        onSettingsChange(settings.copy(glass = glass.copy(brightness = value)))
    }
    SliderRow("对比", glass.contrast, 0.70f, 1.20f, accent) { value ->
        onSettingsChange(settings.copy(glass = glass.copy(contrast = value)))
    }
    SliderRow("饱和", glass.saturation, 0.80f, 1.60f, accent) { value ->
        onSettingsChange(settings.copy(glass = glass.copy(saturation = value)))
    }

    SectionTitle("边缘", textMuted)
    SliderRow("宽度", glass.bevel, 2f, 40f, accent) { value ->
        onSettingsChange(settings.copy(glass = glass.copy(bevel = value)))
    }
    SliderRow("亮度", glass.rim, 0f, 2f, accent) { value ->
        onSettingsChange(settings.copy(glass = glass.copy(rim = value)))
    }
    SliderRow("阴影", glass.shadow, 0f, 0.80f, accent) { value ->
        onSettingsChange(settings.copy(glass = glass.copy(shadow = value)))
    }
    SliderRow("描边", glass.outline, 0f, 0.20f, accent) { value ->
        onSettingsChange(settings.copy(glass = glass.copy(outline = value)))
    }
}

@Composable
internal fun FontPanel(
    settings: WatermarkSettings,
    onSettingsChange: (WatermarkSettings) -> Unit,
    importedFonts: List<ImportedFont>,
    onImportFont: () -> Unit,
    textMuted: Color,
    accent: Color
) {
    val typography = settings.typography
    var isFontDrawerOpen by remember { mutableStateOf(false) }
    val selectedFamily = fontFamilyFor(typography.fontId, importedFonts)
    val selectedFontName = FontCatalog.displayName(typography.fontId, importedFonts)

    SectionTitle("字体抽屉", textMuted)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF101318))
            .border(1.dp, Color(0xFF272D36), RoundedCornerShape(10.dp))
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { isFontDrawerOpen = !isFontDrawerOpen }
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "当前字体",
                    color = textMuted,
                    fontSize = 10.sp
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = selectedFontName,
                    color = accent,
                    fontSize = 16.sp,
                    fontFamily = selectedFamily
                )
            }
            ChevronIcon(expanded = isFontDrawerOpen, accent = accent)
        }

        if (isFontDrawerOpen) {
            FontDrawerSectionLabel("内置", textMuted)
            AppFont.entries.forEach { font ->
                FontOptionRow(
                    title = font.label,
                    selected = font.id == typography.fontId,
                    fontFamily = if (font.resId == 0) {
                        FontFamily.Default
                    } else {
                        remember(font.resId) { FontFamily(Font(font.resId)) }
                    },
                    accent = accent,
                    muted = textMuted
                ) {
                    onSettingsChange(
                        settings.copy(typography = typography.copy(fontId = font.id))
                    )
                }
            }

            if (importedFonts.isNotEmpty()) {
                FontDrawerSectionLabel("已导入", textMuted)
                importedFonts.forEach { font ->
                    FontOptionRow(
                        title = font.displayName,
                        selected = font.id == typography.fontId,
                        fontFamily = remember(font.file.absolutePath) {
                            FontFamily(Font(font.file))
                        },
                        accent = accent,
                        muted = textMuted
                    ) {
                        onSettingsChange(
                            settings.copy(typography = typography.copy(fontId = font.id))
                        )
                    }
                }
            }

            ImportFontButton(accent = accent, onClick = onImportFont)
        }
    }

    Spacer(modifier = Modifier.height(16.dp))
    SectionTitle("全局", textMuted)
    SliderRow(
        label = "全局字号",
        value = typography.sizeScale,
        minValue = 0.75f,
        maxValue = 1.35f,
        accent = accent
    ) { value ->
        onSettingsChange(settings.copy(typography = typography.copy(sizeScale = value)))
    }
    SliderRow(
        label = "透明度",
        value = typography.opacity,
        minValue = 0.20f,
        maxValue = 1f,
        accent = accent
    ) { value ->
        onSettingsChange(settings.copy(typography = typography.copy(opacity = value)))
    }

    SectionTitle("颜色", textMuted)
    ColorPresetRow(
        label = "上行",
        selectedColor = typography.primaryColor,
        accent = accent
    ) { color ->
        onSettingsChange(settings.copy(typography = typography.copy(primaryColor = color)))
    }
    ColorPresetRow(
        label = "下行",
        selectedColor = typography.secondaryColor,
        accent = accent
    ) { color ->
        onSettingsChange(settings.copy(typography = typography.copy(secondaryColor = color)))
    }

    SectionTitle("单字段", textMuted)
    FieldVisibilityRow("机型", settings.info.showModel) { value ->
        onSettingsChange(settings.copy(info = settings.info.copy(showModel = value)))
    }
    TypographyFieldCard(
        title = "机型",
        size = typography.modelSize,
        weight = typography.modelWeight,
        accent = accent
    ) { size, weight ->
        onSettingsChange(
            settings.copy(
                typography = typography.copy(modelSize = size, modelWeight = weight)
            )
        )
    }
    FieldVisibilityRow("拍摄参数", settings.info.showCamera) { value ->
        onSettingsChange(settings.copy(info = settings.info.copy(showCamera = value)))
    }
    TypographyFieldCard(
        title = "拍摄参数",
        size = typography.cameraSize,
        weight = typography.cameraWeight,
        accent = accent
    ) { size, weight ->
        onSettingsChange(
            settings.copy(
                typography = typography.copy(cameraSize = size, cameraWeight = weight)
            )
        )
    }
    FieldVisibilityRow("日期时间", settings.info.showDatetime) { value ->
        onSettingsChange(settings.copy(info = settings.info.copy(showDatetime = value)))
    }
    TypographyFieldCard(
        title = "日期时间",
        size = typography.datetimeSize,
        weight = typography.datetimeWeight,
        accent = accent
    ) { size, weight ->
        onSettingsChange(
            settings.copy(
                typography = typography.copy(datetimeSize = size, datetimeWeight = weight)
            )
        )
    }
    FieldVisibilityRow("经纬度", settings.info.showLocation) { value ->
        onSettingsChange(settings.copy(info = settings.info.copy(showLocation = value)))
    }
    TypographyFieldCard(
        title = "经纬度",
        size = typography.locationSize,
        weight = typography.locationWeight,
        accent = accent
    ) { size, weight ->
        onSettingsChange(
            settings.copy(
                typography = typography.copy(locationSize = size, locationWeight = weight)
            )
        )
    }
}

@Composable
internal fun fontFamilyFor(fontId: String, importedFonts: List<ImportedFont>): FontFamily {
    if (!FontCatalog.isCustomId(fontId)) {
        val font = FontCatalog.byId(fontId)
        return if (font.resId == 0) {
            FontFamily.Default
        } else {
            remember(font.resId) { FontFamily(Font(font.resId)) }
        }
    }

    val file = importedFonts.firstOrNull { it.id == fontId }?.file ?: return FontFamily.Default
    return remember(file.absolutePath) { FontFamily(Font(file)) }
}

@Composable
internal fun LogoPanel(
    settings: WatermarkSettings,
    onSettingsChange: (WatermarkSettings) -> Unit,
    textMuted: Color,
    accent: Color
) {
    val logo = settings.logo

    SectionTitle("品牌 Logo", textMuted)
    AppLogo.entries.chunked(5).forEach { rowLogos ->
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 7.dp)
        ) {
            rowLogos.forEach { item ->
                val selected = item.id == logo.logoId
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) accent.copy(alpha = 0.14f) else Color(0xFF101318))
                        .border(
                            1.dp,
                            if (selected) accent else Color(0xFF272D36),
                            RoundedCornerShape(8.dp)
                        )
                        .clickable {
                            onSettingsChange(
                                settings.copy(
                                    logo = logo.copy(logoId = item.id, visible = true)
                                )
                            )
                        }
                        .padding(horizontal = 6.dp, vertical = 10.dp)
                ) {
                    Image(
                        painter = painterResource(item.resId),
                        contentDescription = item.label,
                        contentScale = ContentScale.Fit,
                        colorFilter = ColorFilter.tint(
                            if (selected) accent else Color(0xFFD8DEE6)
                        ),
                        modifier = Modifier
                            .size(34.dp)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = item.label,
                        color = if (selected) accent else textMuted,
                        fontSize = 10.sp,
                        maxLines = 1
                    )
                }
            }

            if (rowLogos.size < 5) {
                repeat(5 - rowLogos.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }

    SectionTitle("显示", textMuted)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
    ) {
        Text(
            text = "显示 Logo",
            color = Color(0xFFD8DEE6),
            fontSize = 13.sp,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = logo.visible,
            onCheckedChange = { value ->
                onSettingsChange(settings.copy(logo = logo.copy(visible = value)))
            }
        )
    }
    SliderRow("大小", logo.widthScale, 0.6f, 1.5f, accent) { value ->
        onSettingsChange(settings.copy(logo = logo.copy(widthScale = value)))
    }
    SliderRow("透明度", logo.opacity, 0.15f, 1f, accent) { value ->
        onSettingsChange(settings.copy(logo = logo.copy(opacity = value)))
    }

    SectionTitle("Logo 颜色", textMuted)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        ColorPresetRow(
            label = "着色",
            selectedColor = Color(logo.tintColor.toInt()),
            accent = accent
        ) { color ->
            onSettingsChange(settings.copy(logo = logo.copy(tintColor = color.toArgb().toLong())))
        }
        TextButton(onClick = {
            onSettingsChange(settings.copy(logo = logo.copy(tintColor = 0L)))
        }) { Text("恢复原色") }
    }

    SectionTitle("分隔线", textMuted)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("显示分隔线", color = Color(0xFFD8DEE6), fontSize = 13.sp, modifier = Modifier.weight(1f))
        Switch(
            checked = logo.dividerVisible,
            onCheckedChange = { value ->
                onSettingsChange(settings.copy(logo = logo.copy(dividerVisible = value)))
            }
        )
    }
    SliderRow("长度", logo.dividerLength, 0.1f, 1f, accent) { value ->
        onSettingsChange(settings.copy(logo = logo.copy(dividerLength = value)))
    }
    SliderRow("明显程度", logo.dividerOpacity, 0.05f, 1f, accent) { value ->
        onSettingsChange(settings.copy(logo = logo.copy(dividerOpacity = value)))
    }
}

@Composable
internal fun ChevronIcon(expanded: Boolean, accent: Color) {
    Canvas(modifier = Modifier.size(16.dp)) {
        val stroke = 2.dp.toPx()
        val topY = if (expanded) size.height * 0.34f else size.height * 0.38f
        val bottomY = if (expanded) size.height * 0.66f else size.height * 0.70f
        val x1 = size.width * 0.26f
        val x2 = size.width * 0.74f
        val centerY = if (expanded) topY else bottomY
        drawLine(accent, Offset(x1, topY), Offset(size.width * 0.5f, centerY), stroke, StrokeCap.Round)
        drawLine(accent, Offset(size.width * 0.5f, centerY), Offset(x2, topY), stroke, StrokeCap.Round)
    }
}

@Composable
internal fun FontDrawerSectionLabel(title: String, muted: Color) {
    Text(
        text = title,
        color = muted,
        fontSize = 10.sp,
        modifier = Modifier.padding(start = 14.dp, top = 8.dp, bottom = 4.dp)
    )
}

@Composable
internal fun FontOptionRow(
    title: String,
    selected: Boolean,
    fontFamily: FontFamily,
    accent: Color,
    muted: Color,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 3.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) accent.copy(alpha = 0.14f) else Color(0xFF151A20))
            .border(
                1.dp,
                if (selected) accent else Color(0xFF272D36),
                RoundedCornerShape(8.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 9.dp)
    ) {
        Text(
            text = title,
            color = if (selected) accent else Color(0xFFD8DEE6),
            fontSize = 13.sp,
            fontFamily = fontFamily,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "Aa 123",
            color = if (selected) accent else muted,
            fontSize = 14.sp,
            fontFamily = fontFamily
        )
    }
}

@Composable
internal fun ImportFontButton(accent: Color, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(accent.copy(alpha = 0.13f))
            .border(1.dp, accent.copy(alpha = 0.42f), RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 11.dp)
    ) {
        Canvas(modifier = Modifier.size(13.dp)) {
            val stroke = 2.dp.toPx()
            drawLine(
                accent,
                Offset(size.width / 2f, 0f),
                Offset(size.width / 2f, size.height),
                stroke,
                StrokeCap.Round
            )
            drawLine(
                accent,
                Offset(0f, size.height / 2f),
                Offset(size.width, size.height / 2f),
                stroke,
                StrokeCap.Round
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "导入字体",
            color = accent,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

internal val TextColorPresets = listOf(
    Color.White,
    Color(0xFFDCF3FF),
    Color(0xFF0D1117),
    Color(0xFF39424D),
    Color(0xFFE5C079),
    Color(0xFFA7E3C6),
    Color(0xFFF2B8C6)
)

@Composable
internal fun ColorPresetRow(
    label: String,
    selectedColor: Color,
    accent: Color,
    onColorChange: (Color) -> Unit
) {
    var isPickerOpen by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.padding(bottom = 14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = label,
                color = Color(0xFFD8DEE6),
                fontSize = 13.sp,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .size(width = 68.dp, height = 28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(selectedColor)
                    .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                    .clickable { isPickerOpen = true }
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            TextColorPresets.forEach { color ->
                val selected = color == selectedColor
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(color)
                        .border(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) accent else Color(0xFF39404A),
                            shape = CircleShape
                        )
                        .clickable { onColorChange(color) }
                )
            }
        }

        if (isPickerOpen) {
            ColorPickerDialog(
                initialColor = selectedColor,
                accent = accent,
                onDismiss = { isPickerOpen = false },
                onColorChange = onColorChange
            )
        }
    }
}

@Composable
internal fun MotionExportModeDialog(
    title: String = "导出实况",
    onDismiss: () -> Unit,
    onCoverOnly: () -> Unit,
    onFullWatermark: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text("仅封面保留水印：封面带水印，视频保持原始无损。")
                Spacer(modifier = Modifier.height(10.dp))
                Text("全部保留水印：封面和视频都带水印，视频需要重编码。")
            }
        },
        confirmButton = {
            TextButton(onClick = onFullWatermark) { Text("全部保留水印") }
        },
        dismissButton = {
            TextButton(onClick = onCoverOnly) { Text("仅封面保留水印") }
        }
    )
}

@Composable
internal fun ColorPickerDialog(
    initialColor: Color,
    accent: Color,
    onDismiss: () -> Unit,
    onColorChange: (Color) -> Unit
) {
    val hsv = remember {
        FloatArray(3).also { android.graphics.Color.colorToHSV(initialColor.toArgb(), it) }
    }
    val currentColor = hsvColor(hsv)
    val fieldWidth = 280.dp
    val fieldHeight = 156.dp

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("完成") }
        },
        dismissButton = {
            TextButton(onClick = {
                onColorChange(initialColor)
                onDismiss()
            }) { Text("取消") }
        },
        title = { Text("选择颜色") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .width(fieldWidth)
                        .height(fieldHeight)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color.White, hsvColor(hsv[0], 1f, 1f))
                            )
                        )
                        .pointerInput(Unit) {
                            detectTapGestures { offset ->
                                updateHsvFromTap(hsv, offset.x, offset.y, size.width, size.height)
                                onColorChange(hsvColor(hsv))
                            }
                        }
                        .pointerInput(Unit) {
                            detectDragGestures { change, _ ->
                                change.consume()
                                updateHsvFromTap(
                                    hsv,
                                    change.position.x,
                                    change.position.y,
                                    size.width,
                                    size.height
                                )
                                onColorChange(hsvColor(hsv))
                            }
                        }
                ) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color.Black)
                                )
                            )
                    )
                    val markerX = (hsv[1] * fieldWidth.value).dp
                    val markerY = ((1f - hsv[2]) * fieldHeight.value).dp
                    Box(
                        modifier = Modifier
                            .offset(x = markerX - 7.dp, y = markerY - 7.dp)
                            .size(14.dp)
                            .clip(CircleShape)
                            .border(2.dp, Color.White, CircleShape)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .width(fieldWidth)
                        .height(26.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Brush.horizontalGradient(hueStops()))
                        .pointerInput(Unit) {
                            detectTapGestures { offset ->
                                hsv[0] = (offset.x / size.width * 360f).coerceIn(0f, 360f)
                                onColorChange(hsvColor(hsv))
                            }
                        }
                        .pointerInput(Unit) {
                            detectDragGestures { change, _ ->
                                change.consume()
                                hsv[0] = (change.position.x / size.width * 360f)
                                    .coerceIn(0f, 360f)
                                onColorChange(hsvColor(hsv))
                            }
                        }
                ) {
                    val markerX = (hsv[0] / 360f * fieldWidth.value).dp
                    Box(
                        modifier = Modifier
                            .offset(x = markerX - 3.dp, y = 2.dp)
                            .size(width = 6.dp, height = 22.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(Color.White)
                            .border(
                                1.dp,
                                Color.Black.copy(alpha = 0.35f),
                                RoundedCornerShape(3.dp)
                            )
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.width(fieldWidth)
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(currentColor)
                            .border(1.dp, accent.copy(alpha = 0.5f), CircleShape)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = colorToHex(currentColor),
                        color = Color(0xFFD8DEE6),
                        fontSize = 13.sp
                    )
                }
            }
        }
    )
}

internal fun updateHsvFromTap(
    hsv: FloatArray,
    x: Float,
    y: Float,
    width: Int,
    height: Int
) {
    if (width <= 0 || height <= 0) return
    hsv[1] = (x / width).coerceIn(0f, 1f)
    hsv[2] = (1f - y / height).coerceIn(0f, 1f)
}

internal fun hsvColor(hsv: FloatArray): Color =
    Color(android.graphics.Color.HSVToColor(hsv))

internal fun hsvColor(hue: Float, saturation: Float, value: Float): Color =
    Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, value)))

internal fun hueStops(): List<Color> = listOf(
    Color(0xFFFF0000),
    Color(0xFFFFFF00),
    Color(0xFF00FF00),
    Color(0xFF00FFFF),
    Color(0xFF0000FF),
    Color(0xFFFF00FF),
    Color(0xFFFF0000)
)

internal fun colorToHex(color: Color): String =
    "#%06X".format(color.toArgb() and 0xffffff)

@Composable
internal fun TypographyFieldCard(
    title: String,
    size: Float,
    weight: Int,
    accent: Color,
    onValueChange: (Float, Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF101318))
            .border(1.dp, Color(0xFF272D36), RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(
            text = title,
            color = Color(0xFFD8DEE6),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )
        SliderRow("字号", size, 8f, 24f, accent) { value ->
            onValueChange(value, weight)
        }
        SliderRow("字重", weight.toFloat(), 100f, 900f, accent) { value ->
            onValueChange(size, value.roundToInt())
        }
    }
}

@Composable
internal fun FieldVisibilityRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, color = Color(0xFFD8DEE6), fontSize = 13.sp)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
internal fun SectionTitle(title: String, muted: Color) {
    Text(
        text = title,
        color = muted,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold
    )
    Spacer(modifier = Modifier.size(10.dp))
}

@Composable
internal fun SliderRow(
    label: String,
    value: Float,
    minValue: Float,
    maxValue: Float,
    accent: Color,
    onValueChange: (Float) -> Unit
) {
    Column(
        modifier = Modifier.padding(bottom = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                color = Color(0xFFD8DEE6),
                fontSize = 13.sp,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = formatValue(value),
                color = accent,
                fontSize = 12.sp
            )
        }
        Slider(
            value = value.coerceIn(minValue, maxValue),
            onValueChange = onValueChange,
            valueRange = minValue..maxValue,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

internal fun formatValue(value: Float): String {
    return if (value >= 10f) value.roundToInt().toString() else String.format("%.2f", value)
}

@Composable
internal fun UnsupportedVersionScreen() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF101216)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "当前版本面向 Android 13 及以上设备",
            color = Color.White,
            fontSize = 16.sp
        )
    }
}

internal enum class ControlTab(val label: String) {
    Info("信息"),
    Capsule("胶囊"),
    Font("字体"),
    Logo("Logo")
}
