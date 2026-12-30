package dev.glass.soundbar

import android.app.BroadcastOptions
import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.view.WindowManager
import kotlin.math.abs
import kotlin.math.max

private const val TAG = "LauncherWallpaper"

/**
 * Reads the wallpaper that is really on screen. Without permission Android hands out its built-in picture
 * instead of failing, so nothing is used unless it matches what the system says about the current wallpaper.
 */
internal object WallpaperReader {
    private const val SMALL_SIDE = 24

    fun read(context: Context, width: Int, height: Int): Bitmap? {
        val shown = capture()?.let { fitted(it, width, height) }
        val stored = stored(context)?.let { fitted(it, width, height) }
        val gap = if (shown != null && stored != null) difference(shown, stored) else null
        val sameColors = stored != null && matchesSystemColors(context, stored)
        val granted = listOf("android.permission.READ_WALLPAPER_INTERNAL", "android.permission.READ_FRAME_BUFFER")
            .joinToString { it.substringAfterLast('.') + "=" + (context.checkSelfPermission(it) == 0) }
        // The stored picture is exact. The one on screen may be zoomed by a transition.
        val result = when {
            stored != null && (if (gap != null) gap < 0.06f else sameColors) -> stored
            else -> shown
        }
        ModuleDebugLog.i(
            TAG,
            "Wallpaper read: use=${if (result == null) "none" else if (result === stored) "stored" else "shown"} " +
                "shown=${shown != null} stored=${stored != null} gap=$gap colors=$sameColors $granted",
        )
        return result
    }

    private fun capture(): Bitmap? = runCatching {
        val global = Class.forName("android.view.WindowManagerGlobal")
        val service = global.getMethod("getWindowManagerService").invoke(null)
        Class.forName("android.view.IWindowManager").getMethod("screenshotWallpaper").invoke(service) as? Bitmap
    }.onFailure {
        ModuleDebugLog.i(TAG, "Wallpaper cannot be captured here: ${(it.cause ?: it).javaClass.simpleName} ${(it.cause ?: it).message}")
    }.getOrNull()

    private fun stored(context: Context): Bitmap? = runCatching {
        val manager = WallpaperManager.getInstance(context)
        val live = manager.wallpaperInfo
        if (live != null) {
            ModuleDebugLog.i(TAG, "Wallpaper is drawn by ${live.packageName}")
            return@runCatching null
        }
        val bitmap = (manager.drawable as? BitmapDrawable)?.bitmap
        manager.forgetLoadedWallpaper()
        bitmap
    }.onFailure { ModuleDebugLog.i(TAG, "Stored wallpaper unavailable here: ${it.javaClass.simpleName} ${it.message}") }.getOrNull()

    /** Fills the window and stays centred, as the system shows it. */
    private fun fitted(source: Bitmap, width: Int, height: Int): Bitmap? {
        if (source.isRecycled || source.width <= 0 || source.height <= 0) return null
        // A software canvas cannot draw hardware bitmaps.
        val readable = if (source.config == Bitmap.Config.HARDWARE) source.copy(Bitmap.Config.ARGB_8888, false) else source
        if (readable == null) return null
        val scale = max(width / readable.width.toFloat(), height / readable.height.toFloat())
        val w = readable.width * scale
        val h = readable.height * scale
        val left = (width - w) / 2f
        val top = (height - h) / 2f
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
            Canvas(it).drawBitmap(readable, null, RectF(left, top, left + w, top + h), Paint(Paint.FILTER_BITMAP_FLAG))
        }
    }

    /** Halving step by step averages every pixel. One big step would skip most of them. */
    fun shrunk(full: Bitmap, steps: Int): Bitmap {
        var small = full
        repeat(steps) {
            small = Bitmap.createScaledBitmap(small, max(small.width / 2, 1), max(small.height / 2, 1), true)
        }
        return small
    }

    private fun difference(a: Bitmap, b: Bitmap): Float {
        val x = Bitmap.createScaledBitmap(shrunk(a, 5), SMALL_SIDE, SMALL_SIDE, true)
        val y = Bitmap.createScaledBitmap(shrunk(b, 5), SMALL_SIDE, SMALL_SIDE, true)
        var sum = 0L
        for (row in 0 until SMALL_SIDE) for (column in 0 until SMALL_SIDE) {
            val p = x.getPixel(column, row)
            val q = y.getPixel(column, row)
            sum += abs(Color.red(p) - Color.red(q)) + abs(Color.green(p) - Color.green(q)) + abs(Color.blue(p) - Color.blue(q))
        }
        return sum / (SMALL_SIDE * SMALL_SIDE * 3 * 255f)
    }

    private fun matchesSystemColors(context: Context, bitmap: Bitmap): Boolean = runCatching {
        val expected = WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM) ?: return false
        val found = WallpaperColors.fromBitmap(shrunk(bitmap, 3))
        fun near(a: Color, b: Color) = abs(a.red() - b.red()) + abs(a.green() - b.green()) + abs(a.blue() - b.blue()) < 0.25f
        listOfNotNull(found.primaryColor, found.secondaryColor, found.tertiaryColor).any { near(it, expected.primaryColor) }
    }.getOrDefault(false)
}

/**
 * The launcher may lack the permission to see the wallpaper, and SystemUI has it. The launcher sends a binder,
 * SystemUI checks who asked and answers through it. No other app is served.
 */
internal object WallpaperBridge {
    private const val ACTION = "io.github.sultlus.colorglass.WALLPAPER"
    private const val SYSTEM_UI = "com.android.systemui"
    private const val LAUNCHER = "com.android.launcher"
    private const val REPLY = IBinder.FIRST_CALL_TRANSACTION
    private var serving = false

    private fun isPackage(context: Context, uid: Int, name: String): Boolean =
        uid > 0 && context.packageManager.getPackagesForUid(uid)?.contains(name) == true

    /** In SystemUI. Waits for the application to exist. */
    fun serveWhenReady(attempt: Int = 0) {
        if (serving || attempt > 60 || Build.VERSION.SDK_INT < 34) return
        Handler(Looper.getMainLooper()).postDelayed({
            val app = runCatching {
                Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null) as? Context
            }.getOrNull()
            if (app == null) serveWhenReady(attempt + 1) else runCatching { serve(app) }
                .onFailure { ModuleDebugLog.w(TAG, "Wallpaper requests cannot be answered", it) }
        }, 1000L)
    }

    private fun serve(app: Context) {
        if (serving) return
        serving = true
        app.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (Build.VERSION.SDK_INT < 34 || !isPackage(app, sentFromUid, LAUNCHER)) return
                val extras = intent.extras ?: return
                val answer = extras.getBinder("answer") ?: return
                val width = extras.getInt("width").coerceIn(1, 4096)
                val height = extras.getInt("height").coerceIn(1, 4096)
                Thread({
                    runCatching {
                        ModuleDebugLog.initialize(app)
                        val bitmap = WallpaperReader.read(app, width, height)
                        val data = Parcel.obtain()
                        try {
                            data.writeInt(if (bitmap == null) 0 else 1)
                            bitmap?.writeToParcel(data, 0)
                            answer.transact(REPLY, data, null, IBinder.FLAG_ONEWAY)
                        } finally {
                            data.recycle()
                        }
                    }.onFailure { ModuleDebugLog.w(TAG, "Wallpaper could not be handed over", it) }
                }, "GlassWallpaper").start()
            }
        }, IntentFilter(ACTION), Context.RECEIVER_EXPORTED)
    }

    /** In the launcher. [onAnswer] runs on a binder thread, or never when SystemUI does not serve. */
    fun request(context: Context, width: Int, height: Int, onAnswer: (Bitmap?) -> Unit) {
        if (Build.VERSION.SDK_INT < 34) return
        val answer = object : Binder() {
            override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
                if (code != REPLY || !isPackage(context, getCallingUid(), SYSTEM_UI)) return false
                onAnswer(if (data.readInt() == 1) Bitmap.CREATOR.createFromParcel(data) else null)
                return true
            }
        }
        context.sendBroadcast(
            Intent(ACTION).setPackage(SYSTEM_UI).putExtras(Bundle().apply {
                putBinder("answer", answer)
                putInt("width", width)
                putInt("height", height)
            }),
            null,
            BroadcastOptions.makeBasic().setShareIdentityEnabled(true).toBundle(),
        )
    }
}

/**
 * The home screen wallpaper at window size, for launcher glass. The launcher itself only gives its folders a
 * strongly blurred image. Live wallpapers have no picture to read; the glass notices that nothing matches.
 */
internal object LauncherWallpaper {
    /**
     * Off. On ColorOS 17 the system hands out pictures that are not the one on the home screen: first its
     * built-in one, then an unrelated photo that even matched the reported wallpaper colours.
     */
    const val ENABLED = false

    /** Both shaders are addressed in window pixels. */
    class Frame(val id: Int, val width: Int, val height: Int, val sharp: BitmapShader, val soft: BitmapShader)

    private val main = Handler(Looper.getMainLooper())
    private var current: Frame? = null
    private var loading = false
    private var stale = true
    private var listening = false
    private var ids = 0
    private var tickets = 0
    private var attempts = 0
    private var wantedWidth = 0
    private var wantedHeight = 0

    /** Main thread only. Returns null until the picture has been read. */
    fun frame(context: Context): Frame? {
        if (!ENABLED) return null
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
                    current = null
                    attempts = 0
                    retryLater(1500L)
                    NativeLauncherGlass.onWallpaperReady()
                }
            }, main)
        }.onFailure { ModuleDebugLog.w(TAG, "Wallpaper changes cannot be followed", it) }
    }

    private fun load(context: Context, width: Int, height: Int) {
        loading = true
        stale = false
        ModuleDebugLog.initialize(context)
        val ticket = ++tickets
        // Neither way may answer: SystemUI can be restarting, or the wallpaper covered by an app.
        main.postDelayed({ if (tickets == ticket && loading) finish(ticket, null) }, 6000L)
        Thread({
            val own = runCatching { WallpaperReader.read(context, width, height) }
                .onFailure { ModuleDebugLog.w(TAG, "Wallpaper read failed", it) }.getOrNull()
            if (own != null) deliver(ticket, own) else runCatching {
                WallpaperBridge.request(context, width, height) { deliver(ticket, it) }
            }.onFailure { ModuleDebugLog.w(TAG, "SystemUI cannot be asked for the wallpaper", it) }
        }, "GlassWallpaper").start()
    }

    private fun deliver(ticket: Int, bitmap: Bitmap?) {
        val frame = runCatching { bitmap?.let(::frameOf) }
            .onFailure { ModuleDebugLog.w(TAG, "Wallpaper cannot be prepared", it) }.getOrNull()
        main.post { finish(ticket, frame) }
    }

    private fun finish(ticket: Int, frame: Frame?) {
        if (ticket != tickets || !loading) return
        loading = false
        if (frame == null) {
            if (attempts++ < 5) retryLater(3000L * attempts)
            ModuleDebugLog.i(TAG, "No wallpaper for launcher glass yet; attempt $attempts. The blurred image stays.")
            return
        }
        current = frame
        attempts = 0
        ModuleDebugLog.i(TAG, "Wallpaper ready for launcher glass: ${frame.width}x${frame.height}")
        NativeLauncherGlass.onWallpaperReady()
    }

    private fun retryLater(delay: Long) {
        main.postDelayed({
            stale = true
            NativeLauncherGlass.onWallpaperReady()
        }, delay)
    }

    private fun frameOf(bitmap: Bitmap): Frame {
        val full = if (bitmap.config == Bitmap.Config.HARDWARE) bitmap.copy(Bitmap.Config.ARGB_8888, false) else bitmap
        val sharp = full.copy(Bitmap.Config.HARDWARE, false) ?: full
        val small = WallpaperReader.shrunk(full, 5)
        return Frame(++ids, full.width, full.height, shader(sharp, full.width, full.height), shader(small, full.width, full.height))
    }

    private fun shader(bitmap: Bitmap, width: Int, height: Int) =
        BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            filterMode = BitmapShader.FILTER_MODE_LINEAR
            setLocalMatrix(Matrix().apply { setScale(width / bitmap.width.toFloat(), height / bitmap.height.toFloat()) })
        }
}
