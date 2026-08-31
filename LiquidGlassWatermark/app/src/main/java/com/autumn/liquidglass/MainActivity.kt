package com.autumn.liquidglass

import android.graphics.Bitmap
import android.content.Intent
import android.content.ContextWrapper
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import androidx.exifinterface.media.ExifInterface
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.window.Dialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.autumn.liquidglass.export.MotionExportMode
import com.autumn.liquidglass.export.MotionExportRequest
import com.autumn.liquidglass.export.MotionPhotoExporter
import com.autumn.liquidglass.photo.ImportedPhotoSource
import com.autumn.liquidglass.ui.AdjustablePanel
import com.autumn.liquidglass.ui.ControlPanelContent
import com.autumn.liquidglass.ui.ControlTab
import com.autumn.liquidglass.ui.EmptyPreview
import com.autumn.liquidglass.ui.UnsupportedVersionScreen
import com.autumn.liquidglass.ui.decodeBitmap
import com.autumn.liquidglass.ui.findComponentActivity
import com.autumn.liquidglass.ui.MotionExportModeDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            setContent {
                UnsupportedVersionScreen()
            }
            return
        }
        setContent {
            MaterialTheme(colorScheme = WorkspaceColorScheme) {
                LiquidGlassApp()
            }
        }
    }
}

private val WorkspaceColorScheme = darkColorScheme(
    primary = Color(0xFF8AD8EF),
    onPrimary = Color(0xFF05222B),
    primaryContainer = Color(0xFF17414B),
    onPrimaryContainer = Color(0xFFB8EBF8),
    secondary = Color(0xFFD3B686),
    onSecondary = Color(0xFF2B2113),
    secondaryContainer = Color(0xFF4A3B25),
    onSecondaryContainer = Color(0xFFF0DFC2),
    tertiary = Color(0xFFA9C7A3),
    background = Color(0xFF0D0F12),
    onBackground = Color(0xFFE9EDF2),
    surface = Color(0xFF15181D),
    onSurface = Color(0xFFE9EDF2),
    surfaceVariant = Color(0xFF1D2127),
    onSurfaceVariant = Color(0xFFA9B3BE),
    outline = Color(0xFF39404A),
    error = Color(0xFFFFB4AB)
)

@Composable
private fun LiquidGlassApp() {
    val backgroundColor = Color(0xFF0D0F12)
    val previewWellColor = Color(0xFF101318)
    val sheetColor = Color(0xFF15181D)
    val accent = Color(0xFF8AD8EF)
    val textPrimary = Color(0xFFE9EDF2)
    val textMuted = Color(0xFFA9B3BE)
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val targetWidthPx = with(density) {
        (configuration.screenWidthDp.dp.toPx() - 32.dp.toPx()).roundToInt()
    }
    val targetHeightPx = with(density) {
        (configuration.screenHeightDp.dp.toPx() * 0.54f).roundToInt()
    }
    val maxPanelHeight = (configuration.screenHeightDp.dp * 0.48f).coerceAtMost(420.dp)
    val minPanelHeight = 168.dp
    var panelHeight by remember { mutableStateOf(286.dp.coerceAtMost(maxPanelHeight)) }

    var source by remember { mutableStateOf<Bitmap?>(null) }
    var sourceFile by remember { mutableStateOf<File?>(null) }
    var settings by remember { mutableStateOf(SettingsPersistence.load(context)) }

    LaunchedEffect(settings) {
        SettingsPersistence.save(context, settings)
    }
    var exifStatus by remember { mutableStateOf("等待照片") }
    var motionPhoto by remember { mutableStateOf<MotionPhotoParseResult?>(null) }
    var motionVideo by remember { mutableStateOf<ExtractedMotionVideo?>(null) }
    var motionVideoError by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var metadataIssues by remember { mutableStateOf(emptyList<String>()) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isExporting by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableStateOf(ControlTab.Info) }
    var isActionMenuOpen by remember { mutableStateOf(false) }
    var isMotionExportDialogOpen by remember { mutableStateOf(false) }
    var isNormalizedExportDialogOpen by remember { mutableStateOf(false) }
    var showEasterEgg by remember { mutableStateOf(false) }
    var logoTapCount by remember { mutableIntStateOf(0) }
    var logoLastTapTime by remember { mutableStateOf(0L) }
    var importedFonts by remember { mutableStateOf(emptyList<ImportedFont>()) }
    val renderer = remember { LiquidGlassRenderer(context) }
    val exportRenderer = remember { LiquidGlassRenderer(context) }
    val importedPhotoSource = remember { ImportedPhotoSource(context) }
    val photoExporter = remember { MotionPhotoExporter(context) }
    val selectedTypeface = remember(settings.typography.fontId, importedFonts) {
        FontCatalog.typeface(context, settings.typography.fontId, importedFonts)
    }

    LaunchedEffect(Unit) {
        importedFonts = withContext(Dispatchers.IO) { FontCatalog.imported(context) }

        val activity = context.findComponentActivity() ?: return@LaunchedEffect
        if (!BuildConfig.DEBUG || !activity.intent.getBooleanExtra("useTestPhoto", false)) {
            return@LaunchedEffect
        }
        val file = File(context.cacheDir, "test-photo.jpg")
        if (!file.exists()) return@LaunchedEffect
        runCatching {
            val metadata = withContext(Dispatchers.IO) { ExifReader.read(file) }
            val decoded = withContext(Dispatchers.IO) {
                decodeBitmap(
                    ImageDecoder.createSource(file),
                    targetWidthPx,
                    targetHeightPx
                )
            }
            source = decoded
            sourceFile = file
            motionVideo = null
            motionVideoError = null
                settings = settings.copy(
                    info = WatermarkInfo(
                        model = metadata.model.orEmpty(),
                        camera = ExifReader.formatCamera(metadata)
                            .ifEmpty { "" },
                        datetime = metadata.datetime.orEmpty(),
                        location = metadata.location.orEmpty()
                )
            )
            val motion = withContext(Dispatchers.IO) { MotionPhotoReader.parse(file) }
            motionPhoto = motion
            if (motion.status == MotionPhotoStatus.RECOGNIZED && motion.info != null) {
                val extraction = withContext(Dispatchers.IO) {
                    MotionVideoExtractor.extract(context, file, motion.info)
                }
                motionVideo = extraction.video
                motionVideoError = extraction.error
            }
            exifStatus = if (metadata.hasUsefulValue) "EXIF 已读取" else "无 EXIF，手填"
            metadataIssues = MotionPhotoReader.inspectSource(file).warnings
        }.onFailure { error ->
            errorMessage = "测试照片加载失败：${error.message}"
        }
    }

    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        isLoading = true
        errorMessage = null
        motionPhoto = null
        motionVideo = null
        motionVideoError = null
        metadataIssues = emptyList()
            scope.launch {
                try {
                    val imported = importedPhotoSource.import(uri)
                    val metadata = imported.metadata
                    val motion = imported.motion
                    motionPhoto = motion
                Log.i(
                    "LiquidGlassMotion",
                    "Import parse status=${motion.status}, info=${motion.info}, reason=${motion.reason}"
                )
                if (motion.status == MotionPhotoStatus.RECOGNIZED && motion.info != null) {
                    motionVideo = imported.video
                    motionVideoError = imported.videoError
                    Log.i(
                        "LiquidGlassMotion",
                        "Video extraction result=${imported.video}, error=${imported.videoError}"
                    )
                }
                val decoded = withContext(Dispatchers.IO) {
                    decodeBitmap(
                        ImageDecoder.createSource(imported.file),
                        targetWidthPx,
                        targetHeightPx
                    )
                }
                source = decoded
                sourceFile = imported.file
                settings = settings.copy(
                    info = WatermarkInfo(
                        model = metadata.model.orEmpty(),
                        camera = ExifReader.formatCamera(metadata)
                            .ifEmpty { "" },
                        datetime = metadata.datetime.orEmpty(),
                        location = metadata.location.orEmpty()
                    )
                )
                exifStatus = if (metadata.hasUsefulValue) "EXIF 已读取" else "无 EXIF，手填"
                metadataIssues = imported.metadataIssues
                statusMessage = null
            } catch (error: Exception) {
                errorMessage = error.message ?: "照片导入失败"
                exifStatus = "导入失败"
            } finally {
                isLoading = false
            }
        }
    }

    val fontPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val imported = withContext(Dispatchers.IO) { FontCatalog.import(context, uri) }
                importedFonts = (importedFonts + imported)
                    .distinctBy { it.id }
                    .sortedBy { it.displayName.lowercase() }
                settings = settings.copy(
                    typography = settings.typography.copy(fontId = imported.id)
                )
                statusMessage = "字体已导入：${imported.displayName}"
                errorMessage = null
            } catch (error: Exception) {
                errorMessage = "字体导入失败：${error.message}"
                statusMessage = null
            }
        }
    }

    fun exportPhoto(mode: MotionExportMode, normalized: Boolean = false) {
        val currentSource = source
        val currentMotionInfo = motionPhoto?.takeIf { it.status == MotionPhotoStatus.RECOGNIZED }?.info
        val currentMotionVideo = motionVideo
        val currentSourceFile = sourceFile
        if (currentSource == null || isExporting) return
        isExporting = true
        errorMessage = null
        statusMessage = if (
            currentMotionInfo != null && currentMotionVideo != null &&
            mode == MotionExportMode.FULL_WATERMARK
        ) {
            "正在重编码视频…"
        } else {
            "正在导出…"
        }
        scope.launch {
            try {
                val saved = photoExporter.export(
                    mode = mode,
                    request = MotionExportRequest(
                        sourceFile = requireNotNull(currentSourceFile) {
                            "原始照片快照不存在，请重新导入"
                        },
                        settings = settings,
                        typeface = selectedTypeface,
                        renderer = exportRenderer,
                        motionInfo = currentMotionInfo,
                        motionVideo = currentMotionVideo,
                        useNormalizedFormat = normalized
                    )
                )
                Log.i("LiquidGlassExport", "Save result=$saved")
                statusMessage = when {
                    saved.success -> when {
                        saved.motion != null -> {
                            val info = saved.motion
                            if (saved.videoIsWatermarked) {
                                "已保存实况：封面和视频均有水印，视频已重编码并自检"
                            } else {
                                "已保存实况：视频 ${info.videoLength} B 无损保留，起点 ${info.videoOffset} 已自检"
                            }
                        }
                        saved.exifPreserved -> "已保存到相册，主要 EXIF 已保留"
                        else -> "已保存到相册，原照片无可用 EXIF"
                    }
                    else -> "导出失败"
                }
            } catch (error: Exception) {
                Log.w("LiquidGlassExport", "Export failed", error)
                statusMessage = null
                errorMessage = "导出失败：${error.message}"
            } finally {
                isExporting = false
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .background(Color(0xFF101318))
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val logoTransition = rememberInfiniteTransition(label = "logoRotation")
            val logoRotation by logoTransition.animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec = infiniteRepeatable(
                    animation = tween(3000, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "logoSpin"
            )
            Image(
                painter = painterResource(com.autumn.liquidglass.R.drawable.app_icon),
                contentDescription = "App logo",
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .rotate(logoRotation)
                    .pointerInput(Unit) {
                        detectTapGestures {
                            val now = System.currentTimeMillis()
                            if (now - logoLastTapTime < 500) logoTapCount++ else logoTapCount = 1
                            logoLastTapTime = now
                            if (logoTapCount >= 2) {
                                showEasterEgg = true
                                logoTapCount = 0
                            }
                        }
                    }
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = "LiquidGlassMark",
                color = textPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Box {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF1B222A))
                        .border(
                            1.dp,
                            if (isActionMenuOpen) accent else accent.copy(alpha = 0.35f),
                            CircleShape
                        )
                        .clickable { isActionMenuOpen = !isActionMenuOpen },
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.size(16.dp)) {
                        val stroke = 2.dp.toPx()
                        drawLine(
                            color = accent,
                            start = Offset(size.width / 2f, 0f),
                            end = Offset(size.width / 2f, size.height),
                            strokeWidth = stroke,
                            cap = StrokeCap.Round
                        )
                        drawLine(
                            color = accent,
                            start = Offset(0f, size.height / 2f),
                            end = Offset(size.width, size.height / 2f),
                            strokeWidth = stroke,
                            cap = StrokeCap.Round
                        )
                    }
                }

                DropdownMenu(
                    expanded = isActionMenuOpen,
                    onDismissRequest = { isActionMenuOpen = false },
                    modifier = Modifier.width(164.dp)
                ) {
                    DropdownMenuItem(
                        text = { Text("导入照片") },
                        onClick = {
                            isActionMenuOpen = false
                            imagePicker.launch(
                                arrayOf(
                                    "image/jpeg",
                                    "image/png",
                                    "image/heic",
                                    "image/heif"
                                )
                            )
                        },
                        enabled = !isLoading
                    )
                    DropdownMenuItem(
                        text = { Text("重置参数") },
                        onClick = {
                            isActionMenuOpen = false
                            settings = WatermarkSettings(info = settings.info)
                        },
                        enabled = source != null
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                when {
                                    isExporting -> "导出中…"
                                    motionPhoto?.status == MotionPhotoStatus.RECOGNIZED &&
                                        motionVideo != null -> "导出实况"
                                    else -> "导出 JPEG"
                                }
                            )
                        },
                        onClick = {
                            isActionMenuOpen = false
                            if (
                                motionPhoto?.status == MotionPhotoStatus.RECOGNIZED &&
                                motionVideo != null
                            ) {
                                isMotionExportDialogOpen = true
                            } else {
                                exportPhoto(MotionExportMode.COVER_ONLY)
                            }
                        },
                        enabled = source != null && !isExporting
                    )
                    if (motionPhoto?.status == MotionPhotoStatus.RECOGNIZED &&
                        motionVideo != null
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(if (isExporting) "导出中…" else "导出通用实况")
                            },
                            onClick = {
                                isActionMenuOpen = false
                                isNormalizedExportDialogOpen = true
                            },
                            enabled = source != null && !isExporting
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp))
                .background(previewWellColor)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            when {
                source != null -> {
                    val photo = source!!
                    val video = motionVideo
                    val aspectRatio = if (video != null) {
                        video.displayWidth.toFloat() / video.displayHeight.toFloat()
                    } else {
                        photo.width.toFloat() / photo.height.toFloat()
                    }
                    Box(
                        modifier = Modifier
                            .aspectRatio(aspectRatio, matchHeightConstraintsFirst = true)
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(8.dp))
                            .pointerInput(photo, video) {
                                detectDragGestures { change, amount ->
                                    change.consume()
                                    val newX = settings.layout.x + amount.x / size.width
                                    val newY = settings.layout.y + amount.y / size.height
                                    settings = settings.copy(
                                        layout = settings.layout.copy(
                                            x = newX.coerceIn(0f, 1f),
                                            y = newY.coerceIn(0f, 1f)
                                        )
                                    )
                                }
                            }
                    ) {
                        if (video != null) {
                            MotionVideoPreview(
                                video = video,
                                renderer = renderer,
                                settings = settings,
                                baseTypeface = selectedTypeface,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                runCatching {
                                    renderer.render(
                                        canvas = drawContext.canvas.nativeCanvas,
                                        source = photo,
                                        outputWidth = size.width.roundToInt(),
                                        outputHeight = size.height.roundToInt(),
                                        settings = settings,
                                        baseTypeface = selectedTypeface
                                    )
                                }.onFailure { error ->
                                    val message = "渲染失败：${error.message}"
                                    Log.w("LiquidGlassPreview", "Render failed", error)
                                    if (errorMessage != message) errorMessage = message
                                }
                            }
                        }
                    }
                }

                isLoading -> CircularProgressIndicator(color = accent)
                else -> EmptyPreview(textMuted, textPrimary)
            }
        }

        errorMessage?.let { message ->
            Text(
                text = message,
                color = Color(0xFFFFB4B4),
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp)
            )
        }

        statusMessage?.let { message ->
            Text(
                text = message,
                color = accent,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp)
            )
        }

        AdjustablePanel(
            currentHeight = panelHeight,
            minHeight = minPanelHeight,
            maxHeight = maxPanelHeight,
            onHeightChange = { panelHeight = it },
            sheetColor = sheetColor,
            accent = accent
        ) {
            ControlPanelContent(
                selectedTab = selectedTab,
                onSelectTab = { selectedTab = it },
                settings = settings,
                onSettingsChange = { newSettings ->
                    settings = newSettings
                    SettingsPersistence.save(context, newSettings)
                },
                importedFonts = importedFonts,
                onImportFont = {
                    fontPicker.launch(
                        arrayOf(
                            "font/ttf",
                            "font/otf",
                            "application/x-font-ttf",
                            "application/x-font-otf",
                            "application/octet-stream"
                        )
                    )
                },
                exifStatus = exifStatus,
                motionPhoto = motionPhoto,
                motionVideo = motionVideo,
                motionVideoError = motionVideoError,
                metadataIssues = metadataIssues,
                textMuted = textMuted,
                accent = accent
            )
        }
    }

    if (isMotionExportDialogOpen) {
        MotionExportModeDialog(
            onDismiss = { isMotionExportDialogOpen = false },
            onCoverOnly = {
                isMotionExportDialogOpen = false
                exportPhoto(MotionExportMode.COVER_ONLY)
            },
            onFullWatermark = {
                isMotionExportDialogOpen = false
                exportPhoto(MotionExportMode.FULL_WATERMARK)
            }
        )
    }

    if (isNormalizedExportDialogOpen) {
        MotionExportModeDialog(
            title = "导出通用实况",
            onDismiss = { isNormalizedExportDialogOpen = false },
            onCoverOnly = {
                isNormalizedExportDialogOpen = false
                exportPhoto(MotionExportMode.COVER_ONLY, normalized = true)
            },
            onFullWatermark = {
                isNormalizedExportDialogOpen = false
                exportPhoto(MotionExportMode.FULL_WATERMARK, normalized = true)
            }
        )
    }

    if (showEasterEgg) {
        Dialog(onDismissRequest = { showEasterEgg = false }) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xE6161A20))
                    .border(1.dp, accent.copy(alpha = 0.3f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 28.dp, vertical = 32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "我想赚好多好多钱",
                        color = Color(0xFFE8ECF0),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "我想要一个志同道合的女朋友",
                        color = Color(0xFFC9D4E0),
                        fontSize = 15.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "祝你们天天开心",
                        color = Color(0xFFA7C4E3),
                        fontSize = 15.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "感谢 Kyant 大佬的 AndroidLiquidGlass",
                        color = Color(0xFF7A8A9A),
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}
