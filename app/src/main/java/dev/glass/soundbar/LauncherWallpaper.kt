package dev.glass.soundbar

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The home screen wallpaper at window size, for launcher glass. The launcher itself only gives its folders a
 * strongly blurred image. Live wallpapers have no picture to read; the glass notices that nothing matches.
 */
internal object LauncherWallpaper {
    /** Both shaders are addressed in window pixels. */
    class Frame(val id: Int, val width: Int, val height: Int, val sharp: BitmapShader, val soft: BitmapShader)

    private val main = Handler(Looper.getMainLooper())
    private var current: Frame? = null
    private var loading = false
    private var stale = true
    private var listening = false
    private var ids = 0
    private var wantedWidth = 0
    private var wantedHeight = 0

    /** Main thread only. Returns null until the picture has been read. */
    fun frame(context: Context): Frame? {
        val app = context.applicationContext ?: context
        val size = context.getSystemService(WindowManager::class.java)?.maximumWindowMetrics?.bounds ?: return null
        if (size.width() != wantedWidth || size.height() != wantedHeight) {
            wantedWidth = size.width()
            wantedHeight = size.height()
            stale = true
        }
        listen(app)
        if (stale && !loading) load(app, wantedWidth, wantedHeight)
        return current?.takeIf { it.width == wantedWidth && it.height == wantedHeight }
    }

    private fun listen(context: Context) {
        if (listening) return
        listening = true
        runCatching {
            WallpaperManager.getInstance(context).addOnColorsChangedListener({ _, which ->
                if (which and WallpaperManager.FLAG_SYSTEM != 0) {
                    stale = true
                    NativeLauncherGlass.onWallpaperReady()
                }
            }, main)
        }.onFailure { ModuleDebugLog.w("LauncherWallpaper", "Wallpaper changes cannot be followed", it) }
    }

    private fun load(context: Context, width: Int, height: Int) {
        loading = true
        stale = false
        Thread({
            val frame = runCatching { read(context, width, height) }
                .onFailure { ModuleDebugLog.w("LauncherWallpaper", "Wallpaper unavailable; folders keep the blurred image", it) }
                .getOrNull()
            main.post {
                loading = false
                current = frame
                if (frame != null) {
                    ModuleDebugLog.i("LauncherWallpaper", "Wallpaper read for launcher glass: ${width}x$height")
                    NativeLauncherGlass.onWallpaperReady()
                }
            }
        }, "GlassWallpaper").start()
    }

    private fun read(context: Context, width: Int, height: Int): Frame? {
        val manager = WallpaperManager.getInstance(context)
        val drawable = manager.drawable ?: return null
        val sourceWidth = (drawable as? BitmapDrawable)?.bitmap?.width ?: drawable.intrinsicWidth
        val sourceHeight = (drawable as? BitmapDrawable)?.bitmap?.height ?: drawable.intrinsicHeight
        if (sourceWidth <= 0 || sourceHeight <= 0 || width <= 0 || height <= 0) return null
        // Fills the window and stays centred, as the system shows it.
        val scale = max(width / sourceWidth.toFloat(), height / sourceHeight.toFloat())
        val w = (sourceWidth * scale).roundToInt()
        val h = (sourceHeight * scale).roundToInt()
        val full = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        drawable.mutate().apply {
            setBounds((width - w) / 2, (height - h) / 2, (width - w) / 2 + w, (height - h) / 2 + h)
            isFilterBitmap = true
        }.let { picture ->
            val bitmap = (picture as? BitmapDrawable)?.bitmap
            // A software canvas cannot draw hardware bitmaps.
            if (bitmap?.config == Bitmap.Config.HARDWARE) {
                val copy = bitmap.copy(Bitmap.Config.ARGB_8888, false)
                BitmapDrawable(context.resources, copy).apply {
                    bounds = picture.bounds
                    isFilterBitmap = true
                }.draw(Canvas(full))
            } else picture.draw(Canvas(full))
        }
        manager.forgetLoadedWallpaper()
        // Halving step by step averages every pixel. One big step would skip most of them.
        var small = full
        repeat(5) {
            small = Bitmap.createScaledBitmap(small, max(small.width / 2, 1), max(small.height / 2, 1), true)
        }
        val sharp = full.copy(Bitmap.Config.HARDWARE, false) ?: full
        return Frame(++ids, width, height, shader(sharp, width, height), shader(small, width, height))
    }

    private fun shader(bitmap: Bitmap, width: Int, height: Int) =
        BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            filterMode = BitmapShader.FILTER_MODE_LINEAR
            setLocalMatrix(Matrix().apply { setScale(width / bitmap.width.toFloat(), height / bitmap.height.toFloat()) })
        }
}
