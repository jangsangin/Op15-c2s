// The hook points follow ColorGlass (GPL-3.0). See NOTICE.

package dev.leseraphim.mochiglass

import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface

class MochiModule : XposedModule() {
    override fun onPackageReady(param: XposedModuleInterface.PackageReadyParam) {
        if (param.packageName != "com.android.systemui") return
        val loader = param.classLoader
        ModuleLog.framework = { priority, message, error -> log(priority, "MochiGlass", message, error) }
        ModuleLog.i("Loaded into SystemUI")
        attachLog(0)
        step("settings") { LiveSettings.connect(getRemotePreferences(Settings.GROUP)) }

        step("tiles") {
            val type = Class.forName("com.oplusos.systemui.common.blurability.drawable.AutoBlurDrawable", false, loader)
            hookDraw(type) { drawable, canvas -> Tiles.draw(drawable, canvas) }
        }
        step("scrim drawing") {
            val type = Class.forName("com.android.systemui.scrim.ScrimView", false, loader)
            val method = type.getDeclaredMethod("onDraw", Canvas::class.java)
            hook(method).intercept { chain ->
                val canvas = chain.getArg(0) as Canvas
                guard("scrim") {
                    Backdrop.onScrimDraw(chain.thisObject as View, canvas) { chain.proceed(arrayOf(it)) }
                }
                chain.proceed()
            }
        }
        step("blur amount") {
            val type = Class.forName("com.oplus.systemui.scrim.ScrimViewExImp", false, loader)
            val methods = type.declaredMethods.filter {
                it.name == "setBlurAmount" && it.parameterCount == 2 && it.parameterTypes[0] == Float::class.javaPrimitiveType
            }
            check(methods.isNotEmpty()) { "setBlurAmount missing" }
            methods.forEach { method ->
                hook(method).intercept { chain ->
                    val result = chain.proceed()
                    guard("blur amount") { Backdrop.onBlurAmount(chain.thisObject!!, chain.getArg(0) as Float) }
                    result
                }
            }
        }
        step("scrim controller") {
            val type = Class.forName("com.oplus.systemui.statusbar.phone.ScrimControllerExImp", false, loader)
            type.declaredMethods.filter { it.name == "updateBehindMixConfig" && it.parameterCount == 0 }.forEach { method ->
                hook(method).intercept { chain ->
                    val result = chain.proceed()
                    guard("scrim controller") { Backdrop.onControllerUpdated(chain.thisObject!!) }
                    result
                }
            }
        }
        step("blur position") {
            val type = Class.forName("com.oplus.posteffect.drawable.BaseDrawable", false, loader)
            val methods = type.declaredMethods.filter {
                it.name == "access\$updatePosition" && it.parameterCount == 3 && it.parameterTypes[1] == Rect::class.java
            }
            check(methods.isNotEmpty()) { "updatePosition missing" }
            methods.forEach { method ->
                hook(method).intercept { chain ->
                    guard("blur position") {
                        val rect = chain.getArg(1) as? Rect
                        val base = chain.getArg(0)
                        if (base != null && rect != null) Backdrop.guardPosition(base, rect)
                    }
                    chain.proceed()
                }
            }
        }
        step("blur drawing") {
            val type = Class.forName("com.oplus.posteffect.drawable.BaseDrawable", false, loader)
            hook(type.getDeclaredMethod("draw", Canvas::class.java)).intercept { chain ->
                guard("blur drawing") { Backdrop.onBlurDraw(chain.thisObject!!) }
                chain.proceed()
            }
        }
        step("blur creation") {
            val type = Class.forName("com.oplusos.systemui.common.blurability.ViewBlurProxy", false, loader)
            val methods = type.declaredMethods.filter {
                it.name == "getBlurDrawable" && it.parameterCount == 1 || it.name == "getStackBlurDrawable" && it.parameterCount == 2
            }
            check(methods.isNotEmpty()) { "getBlurDrawable missing" }
            methods.forEach { method ->
                hook(method).intercept { chain ->
                    val result = chain.proceed()
                    if (result != null) guard("blur creation") { Backdrop.onBlurCreated(chain.thisObject!!, result) }
                    result
                }
            }
        }
        step("touch") {
            val method = ViewGroup::class.java.getDeclaredMethod("dispatchTouchEvent", MotionEvent::class.java)
            hook(method).intercept { chain ->
                guard("touch") { TouchEffects.onDispatch(chain.thisObject as ViewGroup, chain.getArg(0) as MotionEvent) }
                chain.proceed()
            }
        }
        step("stock tile light") {
            // Without the proxy this drawable paints something other than the edge light.
            hookDraw(Class.forName("com.oplus.systemui.qs.base.widget.LightStyleStrokeDrawable", false, loader)) { drawable, _ ->
                Tiles.hidesStockLight() && Reflect.fieldOrNull(drawable, "strokeShaderProxy") != null
            }
        }
        for (name in listOf(
            "com.coui.appcompat.shadowedge.COUIShadowEdgeDrawable",
            "com.coui.appcompat.spotlight.COUISpotLightEffectDrawable",
        )) step(name.substringAfterLast('.')) {
            hookDraw(Class.forName(name, false, loader)) { drawable, _ -> Tiles.hidesStockLight(drawable.callback as? View) }
        }
        step("media light") {
            hookDraw(Class.forName("com.oplus.systemui.qs.media.multilight.MultiLightDrawable", false, loader)) { _, _ ->
                Tiles.hidesStockLight()
            }
        }
        Thread({ GlassEngine.prewarm() }, "MochiGlassWarmup").apply {
            isDaemon = true
            start()
        }
    }

    /** The application object only exists after this callback, so look for it from the message queue. */
    private fun attachLog(attempt: Int) {
        Handler(Looper.getMainLooper()).postDelayed({
            val application = runCatching {
                Class.forName("android.app.ActivityThread").getDeclaredMethod("currentApplication").invoke(null) as? Context
            }.getOrNull()
            if (application != null) ModuleLog.attach(application) else if (attempt < 20) attachLog(attempt + 1)
        }, if (attempt == 0) 0L else 500L)
    }

    /** Skips the stock drawing when [handled] returns true. */
    private fun hookDraw(type: Class<*>, handled: (Drawable, Canvas) -> Boolean) {
        hook(type.getDeclaredMethod("draw", Canvas::class.java)).intercept { chain ->
            var done = false
            guard(type.simpleName) { done = handled(chain.thisObject as Drawable, chain.getArg(0) as Canvas) }
            if (done) null else chain.proceed()
        }
    }

    private fun step(name: String, install: () -> Unit) {
        runCatching(install)
            .onSuccess { ModuleLog.i("Hook ready: $name") }
            .onFailure { ModuleLog.w("Hook unavailable: $name", it) }
    }

    private var failures = 0

    private inline fun guard(name: String, block: () -> Unit) {
        try {
            block()
        } catch (error: Throwable) {
            // These run on every frame, so a persistent problem must not flood the log.
            if (failures++ < 20) ModuleLog.e("$name failed", error)
        }
    }
}
