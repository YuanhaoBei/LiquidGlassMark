package com.autumn.liquidglass

import android.content.Context
import android.graphics.SurfaceTexture
import android.graphics.Typeface
import android.media.MediaPlayer
import android.util.Log
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.File

@Composable
fun MotionVideoPreview(
    video: ExtractedMotionVideo,
    renderer: LiquidGlassRenderer,
    settings: WatermarkSettings,
    baseTypeface: Typeface,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current.applicationContext
    val lifecycleOwner = LocalLifecycleOwner.current
    val controller = remember { MotionVideoPlayerController() }

    DisposableEffect(controller) {
        onDispose { controller.release() }
    }

    DisposableEffect(lifecycleOwner, controller) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> controller.pauseForLifecycle()
                Lifecycle.Event.ON_RESUME -> controller.resumeForLifecycle()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(modifier = modifier) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { viewContext ->
                val textureView = TextureView(viewContext)
                controller.attach(context, textureView)
                textureView
            },
            update = { textureView ->
                controller.open(video.file)
                controller.updateRenderEffect(renderer, settings, baseTypeface)
            }
        )

        Text(
            text = "LIVE",
            color = Color(0xFFDFF8FF),
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 10.dp, end = 12.dp)
                .background(Color.Black.copy(alpha = 0.28f))
                .padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}

private class MotionVideoPlayerController : TextureView.SurfaceTextureListener {
    private var appContext: Context? = null
    private var textureView: TextureView? = null
    private var surface: Surface? = null
    private var player: MediaPlayer? = null
    private var pendingFile: File? = null
    private var currentFile: File? = null
    private var shouldPlay = true
    private var lifecyclePaused = false
    private var renderRenderer: LiquidGlassRenderer? = null
    private var renderSettings: WatermarkSettings? = null
    private var renderTypeface: Typeface = Typeface.DEFAULT

    fun attach(context: Context, view: TextureView) {
        appContext = context
        textureView = view
        view.surfaceTextureListener = this
        view.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            applyRenderEffect()
        }
        if (view.isAvailable) {
            view.surfaceTexture?.let { texture ->
                onSurfaceTextureAvailable(texture, view.width, view.height)
            }
        }
    }

    fun open(file: File) {
        if (file == currentFile && player != null) return
        pendingFile = file
        startPlayback(file)
    }

    fun pauseForLifecycle() {
        lifecyclePaused = true
        player?.takeIf { it.isPlaying }?.pause()
    }

    fun resumeForLifecycle() {
        lifecyclePaused = false
        if (shouldPlay) {
            player?.start()
        }
    }

    fun release() {
        shouldPlay = false
        runCatching { player?.release() }
        player = null
        runCatching { surface?.release() }
        surface = null
        currentFile = null
        pendingFile = null
        textureView?.surfaceTextureListener = null
        textureView = null
        renderRenderer = null
        renderSettings = null
    }

    fun updateRenderEffect(
        renderer: LiquidGlassRenderer,
        settings: WatermarkSettings,
        baseTypeface: Typeface
    ) {
        renderRenderer = renderer
        renderSettings = settings
        renderTypeface = baseTypeface
        applyRenderEffect()
    }

    override fun onSurfaceTextureAvailable(
        surfaceTexture: SurfaceTexture,
        width: Int,
        height: Int
    ) {
        if (surface?.isValid == true) return

        val newSurface = Surface(surfaceTexture)
        val existingPlayer = player
        surface = newSurface
        if (existingPlayer != null) {
            runCatching { existingPlayer.setSurface(newSurface) }
        } else {
            pendingFile?.let(::startPlayback)
        }
    }

    override fun onSurfaceTextureSizeChanged(
        surface: SurfaceTexture,
        width: Int,
        height: Int
    ) = Unit

    override fun onSurfaceTextureDestroyed(surfaceTexture: SurfaceTexture): Boolean {
        runCatching { player?.setSurface(null) }
        runCatching { surface?.release() }
        surface = null
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

    private fun startPlayback(file: File) {
        val context = appContext ?: return
        val targetSurface = surface
        if (targetSurface == null || !targetSurface.isValid) {
            pendingFile = file
            return
        }

        runCatching { player?.release() }
        val newPlayer = MediaPlayer()
        player = newPlayer
        currentFile = file
        pendingFile = file

        try {
            newPlayer.setDataSource(context, android.net.Uri.fromFile(file))
            newPlayer.setSurface(targetSurface)
            newPlayer.isLooping = true
            newPlayer.setVolume(0f, 0f)
            newPlayer.setOnPreparedListener { mediaPlayer ->
                if (shouldPlay && !lifecyclePaused) {
                    mediaPlayer.start()
                    Log.i(TAG, "Motion video playback started (${file.length()} bytes)")
                }
            }
            newPlayer.setOnErrorListener { _, what, extra ->
                Log.e(TAG, "Motion video playback error what=$what extra=$extra")
                true
            }
            newPlayer.prepareAsync()
        } catch (error: Exception) {
            Log.e(TAG, "Motion video player initialization failed", error)
            runCatching { newPlayer.release() }
            if (player === newPlayer) player = null
            currentFile = null
        }
    }

    private fun applyRenderEffect() {
        val view = textureView
        val renderer = renderRenderer
        val settings = renderSettings
        if (view == null || renderer == null || settings == null) return

        val effect = renderer.createVideoRenderEffect(
            outputWidth = view.width,
            outputHeight = view.height,
            settings = settings,
            baseTypeface = renderTypeface
        )
        view.setRenderEffect(effect)
    }

    private companion object {
        private const val TAG = "LiquidGlassMotion"
    }
}
