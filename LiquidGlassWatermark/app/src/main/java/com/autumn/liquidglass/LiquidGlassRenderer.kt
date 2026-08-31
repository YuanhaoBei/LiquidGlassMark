package com.autumn.liquidglass

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RenderEffect
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.media.Image
import android.media.ImageReader
import android.view.Surface
import androidx.annotation.RequiresApi
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class RenderMetrics(
    val width: Int,
    val height: Int,
    val capsuleWidth: Float,
    val capsuleHeight: Float
)

data class VideoWatermarkAssets(
    val overlay: Bitmap,
    val center: Pair<Float, Float>,
    val halfSize: Pair<Float, Float>,
    val radius: Float,
    val layoutScale: Float,
    val settings: WatermarkSettings
)

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
class LiquidGlassRenderer {
    private val appContext: Context
    private val runtimeShader = RuntimeShader(SHADER_SOURCE)
    private val outputPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = runtimeShader
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isAntiAlias = true
        isSubpixelText = true
        textAlign = Paint.Align.LEFT
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(87, 255, 255, 255)
        strokeCap = Paint.Cap.BUTT
    }
    private var scaledSource: Bitmap? = null
    private var scaledSourceWidth = -1
    private var scaledSourceHeight = -1
    private var scaledSourceBitmap: Bitmap? = null
    private var loggedSuccessfulDraw = false
    private var baseTypeface: Typeface = Typeface.DEFAULT

    constructor(context: Context) {
        appContext = context.applicationContext
    }

    fun render(
        canvas: Canvas,
        source: Bitmap,
        outputWidth: Int,
        outputHeight: Int,
        settings: WatermarkSettings,
        baseTypeface: Typeface
    ) {
        if (outputWidth <= 0 || outputHeight <= 0) return
        this.baseTypeface = baseTypeface

        val width = outputWidth
        val height = outputHeight
        val layoutScale = width / DESIGN_WIDTH
        val capsuleWidth = calculateCapsuleWidth(width, layoutScale, settings.layout)
        val capsuleHeight = calculateCapsuleHeight(height, layoutScale, settings.layout)
        val center = calculateCenter(width, height, capsuleWidth, capsuleHeight, settings.layout)
        val image = prepareSource(source, width, height)

        val overlay = createOverlay(
            width,
            height,
            center,
            capsuleWidth,
            capsuleHeight,
            layoutScale,
            settings
        )

        runtimeShader.setInputBuffer(
            "image",
            BitmapShader(image, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        )
        runtimeShader.setInputBuffer(
            "overlay",
            BitmapShader(overlay, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        )
        runtimeShader.setFloatUniform("resolution", width.toFloat(), height.toFloat())
        runtimeShader.setFloatUniform("center", center.first, center.second)
        runtimeShader.setFloatUniform("halfSize", capsuleWidth / 2f, capsuleHeight / 2f)
        runtimeShader.setFloatUniform("radius", settings.layout.radius * layoutScale)
        runtimeShader.setFloatUniform("press", 0f)
        runtimeShader.setFloatUniform("dpr", 1f)
        runtimeShader.setFloatUniform("refraction", settings.glass.refraction * layoutScale)
        runtimeShader.setFloatUniform("thickness", settings.glass.thickness)
        runtimeShader.setFloatUniform("dispersion", settings.glass.dispersion * layoutScale)
        runtimeShader.setFloatUniform("blurRadius", settings.glass.blur * layoutScale)
        runtimeShader.setFloatUniform("blurShape", settings.glass.blurShape)
        runtimeShader.setFloatUniform("tint", settings.glass.tint)
        runtimeShader.setFloatUniform("temperature", settings.glass.temperature)
        runtimeShader.setFloatUniform("brightness", settings.glass.brightness)
        runtimeShader.setFloatUniform("contrast", settings.glass.contrast)
        runtimeShader.setFloatUniform("saturation", settings.glass.saturation)
        runtimeShader.setFloatUniform("bevelWidth", settings.glass.bevel * layoutScale)
        runtimeShader.setFloatUniform("rimStrength", settings.glass.rim)
        runtimeShader.setFloatUniform("shadowOpacity", settings.glass.shadow)
        runtimeShader.setFloatUniform("outlineStrength", settings.glass.outline)
        runtimeShader.setFloatUniform("layoutScale", layoutScale)

        canvas.drawPaint(outputPaint)
        if (!loggedSuccessfulDraw) {
            loggedSuccessfulDraw = true
            Log.i(TAG, "Hardware RuntimeShader draw succeeded (${width}x$height)")
        }
    }

    fun renderToBitmap(
        source: Bitmap,
        settings: WatermarkSettings,
        baseTypeface: Typeface = Typeface.DEFAULT
    ): Bitmap {
        require(source.width > 0 && source.height > 0) { "照片尺寸无效" }
        this.baseTypeface = baseTypeface

        val width = source.width
        val height = source.height
        val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 1)
        val renderThread = HandlerThread("LiquidGlassExport").apply { start() }
        val handler = Handler(renderThread.looper)
        val frameLatch = CountDownLatch(1)
        var frame: Image? = null
        try {
            reader.setOnImageAvailableListener({ frameLatch.countDown() }, handler)
            val target = reader.surface
            val canvas = target.lockHardwareCanvas()
            try {
                render(canvas, source, width, height, settings, baseTypeface)
            } finally {
                target.unlockCanvasAndPost(canvas)
            }

            if (!frameLatch.await(10, TimeUnit.SECONDS)) {
                throw IllegalStateException("导出渲染超时")
            }

            frame = reader.acquireLatestImage() ?: throw IllegalStateException("导出帧不可用")
            copyFrameToBitmap(frame, output, width, height)
            return output
        } finally {
            frame?.close()
            reader.close()
            renderThread.quitSafely()
        }
    }

    fun createVideoWatermarkAssets(
        source: Bitmap,
        outputWidth: Int,
        outputHeight: Int,
        settings: WatermarkSettings,
        baseTypeface: Typeface = Typeface.DEFAULT
    ): VideoWatermarkAssets {
        require(outputWidth > 0 && outputHeight > 0) { "视频尺寸无效" }
        this.baseTypeface = baseTypeface
        val layoutScale = outputWidth / DESIGN_WIDTH
        val capsuleWidth = calculateCapsuleWidth(outputWidth, layoutScale, settings.layout)
        val capsuleHeight = calculateCapsuleHeight(outputHeight, layoutScale, settings.layout)
        val center = calculateCenter(
            outputWidth,
            outputHeight,
            capsuleWidth,
            capsuleHeight,
            settings.layout
        )
        val overlay = createOverlay(
            outputWidth,
            outputHeight,
            center,
            capsuleWidth,
            capsuleHeight,
            layoutScale,
            settings
        )
        return VideoWatermarkAssets(
            overlay = overlay,
            center = center,
            halfSize = capsuleWidth / 2f to capsuleHeight / 2f,
            radius = settings.layout.radius * layoutScale,
            layoutScale = layoutScale,
            settings = settings
        )
    }

    fun createVideoRenderEffect(
        outputWidth: Int,
        outputHeight: Int,
        settings: WatermarkSettings,
        baseTypeface: Typeface = Typeface.DEFAULT
    ): RenderEffect? {
        if (outputWidth <= 0 || outputHeight <= 0) return null
        this.baseTypeface = baseTypeface

        val width = outputWidth
        val height = outputHeight
        val layoutScale = width / DESIGN_WIDTH
        val capsuleWidth = calculateCapsuleWidth(width, layoutScale, settings.layout)
        val capsuleHeight = calculateCapsuleHeight(height, layoutScale, settings.layout)
        val center = calculateCenter(width, height, capsuleWidth, capsuleHeight, settings.layout)
        val overlay = createOverlay(
            width,
            height,
            center,
            capsuleWidth,
            capsuleHeight,
            layoutScale,
            settings
        )

        runtimeShader.setInputBuffer(
            "overlay",
            BitmapShader(overlay, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        )
        runtimeShader.setFloatUniform("resolution", width.toFloat(), height.toFloat())
        runtimeShader.setFloatUniform("center", center.first, center.second)
        runtimeShader.setFloatUniform("halfSize", capsuleWidth / 2f, capsuleHeight / 2f)
        runtimeShader.setFloatUniform("radius", settings.layout.radius * layoutScale)
        runtimeShader.setFloatUniform("press", 0f)
        runtimeShader.setFloatUniform("dpr", 1f)
        runtimeShader.setFloatUniform("refraction", settings.glass.refraction * layoutScale)
        runtimeShader.setFloatUniform("thickness", settings.glass.thickness)
        runtimeShader.setFloatUniform("dispersion", settings.glass.dispersion * layoutScale)
        runtimeShader.setFloatUniform("blurRadius", settings.glass.blur * layoutScale)
        runtimeShader.setFloatUniform("blurShape", settings.glass.blurShape)
        runtimeShader.setFloatUniform("tint", settings.glass.tint)
        runtimeShader.setFloatUniform("temperature", settings.glass.temperature)
        runtimeShader.setFloatUniform("brightness", settings.glass.brightness)
        runtimeShader.setFloatUniform("contrast", settings.glass.contrast)
        runtimeShader.setFloatUniform("saturation", settings.glass.saturation)
        runtimeShader.setFloatUniform("bevelWidth", settings.glass.bevel * layoutScale)
        runtimeShader.setFloatUniform("rimStrength", settings.glass.rim)
        runtimeShader.setFloatUniform("shadowOpacity", settings.glass.shadow)
        runtimeShader.setFloatUniform("outlineStrength", settings.glass.outline)
        runtimeShader.setFloatUniform("layoutScale", layoutScale)

        return RenderEffect.createRuntimeShaderEffect(runtimeShader, "image")
    }

    private fun copyFrameToBitmap(frame: Image, output: Bitmap, width: Int, height: Int) {
        val plane = frame.planes.singleOrNull() ?: throw IllegalStateException("导出帧格式无效")
        val buffer = plane.buffer.duplicate()
        val rowBytes = width * 4
        if (plane.rowStride == rowBytes) {
            output.copyPixelsFromBuffer(buffer)
            return
        }

        val row = IntArray(width)
        for (y in 0 until height) {
            buffer.position(y * plane.rowStride)
            for (x in 0 until width) {
                val red = buffer.get().toInt() and 0xff
                val green = buffer.get().toInt() and 0xff
                val blue = buffer.get().toInt() and 0xff
                val alpha = buffer.get().toInt() and 0xff
                row[x] = Color.argb(alpha, red, green, blue)
            }
            output.setPixels(row, 0, width, 0, y, width, 1)
        }
    }

    /**
     * 缩小→放大产生自然高斯模糊（无重影）。
     * blur 值越大，缩小倍率越高，模糊效果越强。
     */
    private fun createBlurredBitmap(source: Bitmap, blur: Float): Bitmap {
        val scaleFactor = (blur / 8f).coerceIn(1.5f, 12f)
        val smallW = (source.width / scaleFactor).toInt().coerceAtLeast(2)
        val smallH = (source.height / scaleFactor).toInt().coerceAtLeast(2)
        val small = Bitmap.createScaledBitmap(source, smallW, smallH, true)
        val blurred = Bitmap.createScaledBitmap(small, source.width, source.height, true)
        small.recycle()
        return blurred
    }

    private fun prepareSource(
        source: Bitmap,
        outputWidth: Int,
        outputHeight: Int
    ): Bitmap {
        val cached = scaledSource
        if (
            cached != null &&
            !cached.isRecycled &&
            scaledSourceBitmap === source &&
            scaledSourceWidth == outputWidth &&
            scaledSourceHeight == outputHeight
        ) {
            return cached
        }

        val result = if (source.width == outputWidth && source.height == outputHeight) {
            source
        } else {
            Bitmap.createScaledBitmap(source, outputWidth, outputHeight, true)
        }
        scaledSource = result
        scaledSourceBitmap = source
        scaledSourceWidth = outputWidth
        scaledSourceHeight = outputHeight
        return result
    }

    private fun calculateCapsuleWidth(
        outputWidth: Int,
        layoutScale: Float,
        layout: LayoutSettings
    ): Float {
        val width = outputWidth * layout.width
        return min(
            max(width, 230f * layoutScale),
            max(outputWidth - 20f * layoutScale, 100f * layoutScale)
        )
    }

    private fun calculateCapsuleHeight(
        outputHeight: Int,
        layoutScale: Float,
        layout: LayoutSettings
    ): Float {
        val height = layout.height * layoutScale
        return min(
            max(height, 46f * layoutScale),
            max(outputHeight * 0.32f, 46f * layoutScale)
        )
    }

    private fun calculateCenter(
        width: Int,
        height: Int,
        capsuleWidth: Float,
        capsuleHeight: Float,
        layout: LayoutSettings
    ): Pair<Float, Float> {
        val x = (layout.x * width).coerceIn(capsuleWidth / 2f, width - capsuleWidth / 2f)
        val y = (layout.y * height).coerceIn(capsuleHeight / 2f, height - capsuleHeight / 2f)
        return x to y
    }


    private fun createOverlay(
        width: Int,
        height: Int,
        center: Pair<Float, Float>,
        capsuleWidth: Float,
        capsuleHeight: Float,
        layoutScale: Float,
        settings: WatermarkSettings
    ): Bitmap {
        val overlay = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(overlay)
        val left = center.first - capsuleWidth / 2f
        val top = center.second - capsuleHeight / 2f
        val centerY = top + capsuleHeight / 2f
        val leftPadding = settings.layout.leftPadding.coerceIn(0f, 40f) * layoutScale
        val rightPadding = settings.layout.rightPadding.coerceIn(0f, 40f) * layoutScale
        val logoGap = max(8f * layoutScale, capsuleHeight * 0.11f)
        val logoWidth = capsuleHeight * 0.42f * settings.logo.widthScale.coerceIn(0.6f, 1.5f)

        val topRow = centerY - capsuleHeight * 0.185f
        val bottomRow = centerY + capsuleHeight * 0.185f
        val typography = settings.typography
        val sizeScale = typography.sizeScale
        val maxRightWidth = max(
            90f * layoutScale,
            min(
                capsuleWidth * 0.48f,
                capsuleWidth - leftPadding - rightPadding - logoWidth - logoGap * 3f - 110f * layoutScale
            )
        )

        prepareText(
            settings.info.camera,
            maxRightWidth,
            typography.cameraSize * sizeScale * layoutScale,
            typography.cameraWeight
        )
        val cameraWidth = textPaint.measureText(settings.info.camera)
        prepareText(
            settings.info.location,
            maxRightWidth,
            typography.locationSize * sizeScale * layoutScale,
            typography.locationWeight
        )
        val locationWidth = textPaint.measureText(settings.info.location)
        val rightColumnWidth = max(cameraWidth, locationWidth)
        val rightTextX = left + capsuleWidth - rightPadding - rightColumnWidth
        val dividerX = rightTextX - logoGap
        val logoCenterX = dividerX - logoGap - logoWidth / 2f
        val leftMaxWidth = max(
            logoCenterX - logoWidth / 2f - logoGap * 0.55f - left - leftPadding,
            24f
        )

        if (settings.logo.dividerVisible) {
            linePaint.strokeWidth = max(0.65f, layoutScale)
            linePaint.color = Color.argb(
                (settings.logo.dividerOpacity * 255).toInt().coerceIn(0, 255),
                255, 255, 255
            )
            val halfLine = capsuleHeight * settings.logo.dividerLength / 2f
            canvas.drawLine(
                dividerX,
                centerY - halfLine,
                dividerX,
                centerY + halfLine,
                linePaint
            )
        }

        val info = settings.info
        val modelVisible = info.showModel
        val datetimeVisible = info.showDatetime
        val cameraVisible = info.showCamera
        val locationVisible = info.showLocation

        if (modelVisible) {
            val row = if (datetimeVisible) topRow else centerY
            drawFittedText(
                canvas,
                info.model,
                left + leftPadding,
                row,
                leftMaxWidth,
                typography.modelSize * sizeScale * layoutScale,
                typography.modelWeight,
                typography.primaryColor,
                typography.opacity
            )
        }
        if (cameraVisible) {
            val row = if (locationVisible) topRow else centerY
            drawFittedText(
                canvas,
                info.camera,
                rightTextX,
                row,
                maxRightWidth,
                typography.cameraSize * sizeScale * layoutScale,
                typography.cameraWeight,
                typography.primaryColor,
                typography.opacity
            )
        }
        if (datetimeVisible) {
            val row = if (modelVisible) bottomRow else centerY
            drawFittedText(
                canvas,
                info.datetime,
                left + leftPadding,
                row,
                leftMaxWidth,
                typography.datetimeSize * sizeScale * layoutScale,
                typography.datetimeWeight,
                typography.secondaryColor,
                typography.opacity
            )
        }
        if (locationVisible) {
            val row = if (cameraVisible) bottomRow else centerY
            drawFittedText(
                canvas,
                info.location,
                rightTextX,
                row,
                maxRightWidth,
                typography.locationSize * sizeScale * layoutScale,
                typography.locationWeight,
                typography.secondaryColor,
                typography.opacity
            )
        }

        if (settings.logo.visible) {
            val logo = LogoCatalog.drawable(appContext, settings.logo.logoId)
            if (logo != null) {
                val left = logoCenterX - logoWidth / 2f
                val top = centerY - logoWidth / 2f
                logo.setBounds(
                    left.roundToInt(),
                    top.roundToInt(),
                    (left + logoWidth).roundToInt(),
                    (top + logoWidth).roundToInt()
                )
                logo.alpha = (settings.logo.opacity.coerceIn(0f, 1f) * 255f).roundToInt()
                if (settings.logo.tintColor != 0L) {
                    logo.colorFilter = PorterDuffColorFilter(
                        settings.logo.tintColor.toInt(),
                        PorterDuff.Mode.SRC_ATOP
                    )
                } else {
                    logo.colorFilter = null
                }
                logo.draw(canvas)
            }
        }
        return overlay
    }

    private fun prepareText(
        text: String,
        maxWidth: Float,
        textSize: Float,
        weight: Int
    ): Float {
        textPaint.textSize = textSize
        textPaint.typeface = Typeface.create(baseTypeface, weight.coerceIn(100, 1000), false)
        val measured = textPaint.measureText(text)
        val fittedSize = if (measured > maxWidth && measured > 0f) {
            textSize * maxWidth / measured
        } else {
            textSize
        }
        textPaint.textSize = fittedSize
        return fittedSize
    }

    private fun drawFittedText(
        canvas: Canvas,
        text: String,
        x: Float,
        centerY: Float,
        maxWidth: Float,
        textSize: Float,
        weight: Int,
        color: androidx.compose.ui.graphics.Color,
        opacity: Float
    ) {
        prepareText(text, maxWidth, textSize, weight)
        val alpha = (opacity.coerceIn(0f, 1f) * 255f).roundToInt()
        textPaint.color = Color.argb(
            alpha,
            (color.red * 255f).roundToInt(),
            (color.green * 255f).roundToInt(),
            (color.blue * 255f).roundToInt()
        )
        val metrics = textPaint.fontMetrics
        val baseline = centerY - (metrics.ascent + metrics.descent) / 2f
        canvas.drawText(text, x, baseline, textPaint)
    }

    companion object {
        private const val TAG = "LiquidGlassRenderer"
        const val DESIGN_WIDTH = 1000f
    }
}

private const val SHADER_SOURCE = """
uniform shader image;
uniform shader overlay;
uniform float2 resolution;
uniform float2 center;
uniform float2 halfSize;
uniform float radius;
uniform float press;
uniform float dpr;
uniform float refraction;
uniform float thickness;
uniform float dispersion;
uniform float blurRadius;
uniform float blurShape;
uniform float tint;
uniform float temperature;
uniform float brightness;
uniform float contrast;
uniform float saturation;
uniform float bevelWidth;
uniform float rimStrength;
uniform float shadowOpacity;
uniform float outlineStrength;
uniform float layoutScale;

float roundedRectSdf(float2 point, float2 shapeCenter, float2 shapeHalfSize, float shapeRadius) {
    float2 q = abs(point - shapeCenter) - shapeHalfSize + shapeRadius;
    return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - shapeRadius;
}

float shapeSdf(float2 point) {
    float limitedRadius = min(radius, halfSize.y);
    return roundedRectSdf(point, center, halfSize, limitedRadius);
}

float circleMap(float x) {
    float t = clamp(x, 0.0, 1.0);
    return 1.0 - sqrt(1.0 - t * t);
}

float4 sampleGlass(float2 pixel, float blur) {
    if (blur < 0.5) {
        return image.eval(pixel);
    }
    // 三层同心环采样：8 内环 + 8 中环 + 8 外环，比单层螺旋覆盖更均匀
    float4 sum = image.eval(pixel) * 2.0;
    float total = 2.0;
    for (int ring = 1; ring <= 3; ring++) {
        float ringRadius = blur * float(ring) / 3.0;
        float gaussianW = exp(-0.3 * float(ring * ring));
        float ringWeight = mix(gaussianW, 1.0, blurShape);
        float angleOffset = float(ring) * 0.3927;
        for (int i = 0; i < 8; i++) {
            float angle = float(i) * 0.7854 + angleOffset;
            float2 offset = float2(cos(angle), sin(angle)) * ringRadius;
            sum += image.eval(pixel + offset) * ringWeight;
            total += ringWeight;
        }
    }
    return sum / total;
}

float3 colorControls(float3 color) {
    color = (color - 0.5) * contrast + 0.5 + brightness;
    float luminance = dot(color, float3(0.2126, 0.7152, 0.0722));
    return mix(float3(luminance), color, saturation);
}

half4 main(float2 pixel) {
    float4 rawImage = image.eval(pixel);
    float2 effectiveHalfSize = halfSize * (1.0 - press * 0.016);
    float sd = roundedRectSdf(pixel, center, effectiveHalfSize, min(radius, halfSize.y));
    float pixelScale = dpr * layoutScale;
    float aa = max(0.65, 0.75 * dpr);

    if (sd > 46.0 * pixelScale) {
        return half4(rawImage.rgb, 1.0);
    }

    float shadowOffsetY = mix(7.5, 3.5, press) * pixelScale;
    float casterSd = roundedRectSdf(
        pixel - float2(0.0, shadowOffsetY),
        center,
        effectiveHalfSize,
        min(radius, halfSize.y)
    );
    float shadow = 1.0 - smoothstep(-9.0 * pixelScale, 21.0 * pixelScale, casterSd);
    float outsideMask = smoothstep(0.0, 3.0 * pixelScale, sd);
    float3 background = mix(
        rawImage.rgb,
        rawImage.rgb * 0.5,
        shadow * shadowOpacity * outsideMask
    );

    float epsilon = max(1.0, pixelScale);
    float2 gradient = float2(
        shapeSdf(pixel + float2(epsilon, 0.0)) - shapeSdf(pixel - float2(epsilon, 0.0)),
        shapeSdf(pixel + float2(0.0, epsilon)) - shapeSdf(pixel - float2(0.0, epsilon))
    );
    float gradientLength = length(gradient);
    if (gradientLength > 0.0001) {
        gradient /= gradientLength;
    }

    float depth = max(-sd, 0.0);
    // 折射带宽度 = thickness × halfHeight，可覆盖到中心
    float refractionHeight = halfSize.y * thickness;
    float edge = 1.0 - clamp(depth / refractionHeight, 0.0, 1.0);
    // Early exit: 超出折射带范围的像素不做任何折射偏移，保持原始内容
    float lens = 0.0;
    if (depth < refractionHeight) {
        lens = circleMap(edge) * refraction;
    }
    float2 samplePixel = pixel + gradient * lens;

    float3 color = sampleGlass(samplePixel, blurRadius * dpr).rgb;
    if (dispersion > 0.05) {
        // 色散量与折射偏移成正比，空间上用双线性因子过渡到中心线（无硬边）
        float spatial = ((pixel.x - center.x) * (pixel.y - center.y)) / (halfSize.x * halfSize.y);
        float amount = abs(lens) * dispersion * abs(spatial);
        float3 redSample = sampleGlass(
            samplePixel + gradient * amount,
            blurRadius * dpr * 0.72
        ).rgb;
        float3 blueSample = sampleGlass(
            samplePixel - gradient * amount,
            blurRadius * dpr * 0.72
        ).rgb;
        color = float3(redSample.r, color.g, blueSample.b);
    }

    color = colorControls(color);
    float3 tintColor = float3(0.99, 1.0, 1.0);
    tintColor = mix(tintColor, float3(1.0, 0.9, 0.78), max(-temperature, 0.0));
    tintColor = mix(tintColor, float3(0.78, 0.91, 1.0), max(temperature, 0.0));
    color = mix(color, tintColor, tint);

    float effectiveBevelWidth = max(bevelWidth * dpr, pixelScale);
    float rim = pow(1.0 - clamp(depth / effectiveBevelWidth, 0.0, 1.0), 2.1);
    float2 lightDirection = normalize(float2(-0.48, -0.88));
    float directional = clamp(dot(gradient, lightDirection) * 0.5 + 0.5, 0.0, 1.0);
    color += rim * rimStrength * (0.025 + 0.19 * directional);
    color += rim * rim * rimStrength * float3(0.01, 0.025, 0.035);
    color *= 1.0 - rim * rimStrength * 0.1 * (1.0 - directional);

    float coverage = 1.0 - smoothstep(-aa, aa, sd);
    float3 finalColor = mix(background, color, coverage);
    float outline = 1.0 - smoothstep(0.0, 1.5 * pixelScale, abs(sd));
    finalColor += outline * outlineStrength;

    float4 overlaySample = overlay.eval(pixel);
    finalColor = mix(finalColor, overlaySample.rgb, overlaySample.a);
    return half4(finalColor, 1.0);
}
"""
