package com.example.ctshandle;

import android.content.ContentResolver;
import android.content.Context;
import android.os.Bundle;
import android.os.IBinder;
import android.os.SystemClock;
import android.provider.Settings;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;

/**
 * SystemUI side: the gesture-handle long press becomes Circle to Search, and every other consumer
 * of that press is swallowed.
 *
 * <p>Consumers of the handle long press that this class neutralises:</p>
 * <ol>
 *   <li>{@code OplusOcrScreenServiceHandler}: onPreLongPress (service pre-bind) is skipped,
 *   onLongPressed keeps the OEM haptics and then triggers Circle to Search,
 *   handleLongPressAction (OEM screen recognition) is skipped.</li>
 *   <li>{@code SpeedChassistMainBusiness.onLongPressed} (Breeno start_type=91): replaced.</li>
 *   <li>{@code AssistManager.startAssist(Bundle)} with {@code invocation_type == 5}
 *   (HOME_BUTTON_LONG_PRESS, what the handle sends on AOSP): swallowed, so the default assistant
 *   (Gemini) is never started next to Circle to Search. Power key (6) and corner (1) are untouched.</li>
 * </ol>
 *
 * <p>All trigger points share one debounce window, so a single physical press can never start
 * Circle to Search twice, whichever of the paths above fire.</p>
 */
final class SystemUiHooks {
    private static final String ASSIST_MANAGER = "com.android.systemui.assist.AssistManager";
    private static final String COMMAND_QUEUE_CALLBACKS =
            "com.android.systemui.statusbar.phone.CentralSurfacesCommandQueueCallbacks";
    private static final String SPEED_CHASSIST =
            "com.oplus.systemui.navigationbar.gesture.otherbusiness.SpeedChassistMainBusiness";
    private static final String OCR_SCREEN_HANDLER =
            "com.oplus.systemui.navigationbar.ocrscreen.OplusOcrScreenServiceHandler";
    private static final String CTS_INTERFACE =
            "android.app.contextualsearch.IContextualSearchManager";

    private static final String EXTRA_INVOCATION_TYPE = "invocation_type";
    private static final int INVOCATION_TYPE_HANDLE = 5;

    /** The nav-bar "long press the handle" switch; 0 on both keys means the user turned it off. */
    private static final String KEY_HANDLE_WAKE_OCR = "oplus_home_handle_wake_up_ocr_enable";
    private static final String KEY_HANDLE_WAKE_CUI = "oplus_gesture_handle_cui_enable";

    private static final long DEBOUNCE_MS = 1200L;
    private static final Object LOCK = new Object();
    private static long lastTriggerAtMs = -DEBOUNCE_MS;

    private SystemUiHooks() {
    }

    static void install(CtsHandleModule module, ClassLoader classLoader) {
        Cts cts = resolveCts(module, classLoader);
        installOcrHandler(module, classLoader, cts);
        installSpeedChassist(module, classLoader, cts);
        installStartAssist(module, classLoader, cts);
    }

    // ---------------------------------------------------------------------------------------------
    // Circle to Search through the framework service
    // ---------------------------------------------------------------------------------------------

    private static final class Cts {
        private final Method getService;
        private final Method asInterface;
        private final Method start;
        private final int arity;

        private Cts(Method getService, Method asInterface, Method start, int arity) {
            this.getService = getService;
            this.asInterface = asInterface;
            this.start = start;
            this.arity = arity;
        }

        boolean trigger() throws Throwable {
            Object binder = getService.invoke(null, "contextual_search");
            if (binder == null) {
                return false;
            }
            Object service = asInterface.invoke(null, binder);
            if (service == null) {
                return false;
            }
            Object[] args = new Object[arity];
            args[0] = CtsHooks.CONTEXTUAL_SEARCH_ENTRYPOINT;
            // Anything after the entry point is the ContextualSearchConfig (Android 17); null means
            // "default config" on the service side.
            start.invoke(service, args);
            return true;
        }
    }

    private static Cts resolveCts(CtsHandleModule module, ClassLoader classLoader) {
        try {
            Method getService = Class.forName("android.os.ServiceManager", false, classLoader)
                    .getMethod("getService", String.class);
            Class<?> iface = Class.forName(CTS_INTERFACE, false, classLoader);
            Class<?> stub = Class.forName(CTS_INTERFACE + "$Stub", false, classLoader);
            Method asInterface = stub.getMethod("asInterface", IBinder.class);
            // Android 17 changed startContextualSearch(int) to (int, ContextualSearchConfig), so it
            // is matched by name and first parameter instead of an exact signature.
            for (Method candidate : iface.getMethods()) {
                if (!"startContextualSearch".equals(candidate.getName())) {
                    continue;
                }
                Class<?>[] types = candidate.getParameterTypes();
                if (types.length >= 1 && types[0] == int.class) {
                    module.logInfo("cts_pipeline_resolved args=" + types.length);
                    return new Cts(getService, asInterface, candidate, types.length);
                }
            }
            throw new NoSuchMethodException(CTS_INTERFACE + ".startContextualSearch(int, ...)");
        } catch (Throwable t) {
            module.logError("cts_pipeline_failed", t);
            return null;
        }
    }

    /**
     * Runs Circle to Search once per press. Every caller swallows the original action regardless of
     * the outcome: the whole point of this module is that nothing else starts.
     */
    private static void fire(CtsHandleModule module, Cts cts, Context context, String source) {
        try {
            Context ctx = context != null ? context : appContext();
            if (ctx != null && isHandleSwitchOff(module, ctx)) {
                return;
            }
            long now = SystemClock.uptimeMillis();
            synchronized (LOCK) {
                if (now - lastTriggerAtMs < DEBOUNCE_MS) {
                    module.logInfo("cts_skipped reason=debounce source=" + source);
                    return;
                }
                lastTriggerAtMs = now;
            }
            if (cts == null) {
                module.logWarn("cts_unavailable reason=pipeline_missing source=" + source);
                return;
            }
            if (cts.trigger()) {
                module.logInfo("circle_to_search_triggered source=" + source);
            } else {
                module.logWarn("circle_to_search_unavailable reason=no_service source=" + source);
            }
        } catch (Throwable t) {
            module.logWarn("circle_to_search_failed source=" + source + " " + t);
        }
    }

    private static boolean isHandleSwitchOff(CtsHandleModule module, Context context) {
        ContentResolver resolver = context.getContentResolver();
        int ocr = Settings.Secure.getInt(resolver, KEY_HANDLE_WAKE_OCR, -1);
        int cui = Settings.Secure.getInt(resolver, KEY_HANDLE_WAKE_CUI, -1);
        boolean off = ocr != 1 && cui != 1 && (ocr == 0 || cui == 0);
        if (off) {
            module.logInfo("cts_skipped reason=nav_bar_switch_off ocr=" + ocr + " cui=" + cui);
        }
        return off;
    }

    private static Context appContext() {
        try {
            Object app = Class.forName("android.app.ActivityThread")
                    .getMethod("currentApplication").invoke(null);
            return (Context) app;
        } catch (Throwable t) {
            return null;
        }
    }

    // ---------------------------------------------------------------------------------------------
    // OplusOcrScreenServiceHandler: the handle long press on ColorOS
    // ---------------------------------------------------------------------------------------------

    private static void installOcrHandler(
            CtsHandleModule module, ClassLoader classLoader, Cts cts) {
        try {
            Class<?> handler = Class.forName(OCR_SCREEN_HANDLER, true, classLoader);
            Field contextField = null;
            try {
                contextField = handler.getDeclaredField("context");
                contextField.setAccessible(true);
            } catch (Throwable ignored) {
                // Resolved lazily through the application context instead.
            }
            final Field ctxField = contextField;

            // Skip the OEM screen-recognition service pre-bind.
            module.hook(handler.getMethod("onPreLongPress"))
                    .setId("ocr_pre_long_press")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> null);

            // Keep the OEM haptics / flags, then run Circle to Search.
            module.hook(handler.getMethod("onLongPressed"))
                    .setId("ocr_long_pressed")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object result = chain.proceed();
                        Context context = null;
                        if (ctxField != null) {
                            context = (Context) ctxField.get(chain.getThisObject());
                        }
                        fire(module, cts, context, "ocr_long_pressed");
                        return result;
                    });

            // The OEM screen-recognition action itself never runs.
            Method action = null;
            try {
                action = handler.getMethod("handleLongPressAction");
            } catch (NoSuchMethodException notPublic) {
                try {
                    action = handler.getDeclaredMethod("handleLongPressAction");
                    action.setAccessible(true);
                } catch (Throwable ignored) {
                    module.logWarn("hook_skipped target=" + OCR_SCREEN_HANDLER
                            + ".handleLongPressAction reason=not_found");
                }
            }
            if (action != null) {
                module.hook(action)
                        .setId("ocr_long_press_action")
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> null);
            }
            module.logInfo("hook_installed target=" + OCR_SCREEN_HANDLER);
        } catch (Throwable t) {
            module.logError("hook_failed target=" + OCR_SCREEN_HANDLER, t);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // SpeedChassistMainBusiness: Breeno start_type=91
    // ---------------------------------------------------------------------------------------------

    private static void installSpeedChassist(
            CtsHandleModule module, ClassLoader classLoader, Cts cts) {
        try {
            Class<?> business = Class.forName(SPEED_CHASSIST, true, classLoader);
            Field contextField = null;
            try {
                contextField = business.getDeclaredField("mContext");
                contextField.setAccessible(true);
            } catch (Throwable ignored) {
                // Resolved lazily through the application context instead.
            }
            final Field ctxField = contextField;
            module.hook(business.getMethod("onLongPressed"))
                    .setId("speed_chassist_long_pressed")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Context context = null;
                        if (ctxField != null) {
                            context = (Context) ctxField.get(chain.getThisObject());
                        }
                        fire(module, cts, context, "speed_chassist");
                        return null;
                    });
            module.logInfo("hook_installed target=" + SPEED_CHASSIST + ".onLongPressed");
        } catch (Throwable t) {
            module.logWarn("hook_skipped target=" + SPEED_CHASSIST + " reason=" + t);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // AssistManager.startAssist(Bundle): the default assistant (Gemini) path
    // ---------------------------------------------------------------------------------------------

    private static void installStartAssist(
            CtsHandleModule module, ClassLoader classLoader, Cts cts) {
        int hooked = 0;
        // AssistManager: matched by shape (one Bundle parameter); Android 17 renamed it startAssist$1.
        try {
            Class<?> assistManager = Class.forName(ASSIST_MANAGER, true, classLoader);
            Method entry = findBundleEntry(assistManager);
            if (entry != null) {
                hookStartAssist(module, cts, entry, ASSIST_MANAGER + "." + entry.getName());
                hooked++;
            }
        } catch (Throwable t) {
            module.logWarn("hook_candidate_missing target=" + ASSIST_MANAGER + " reason=" + t);
        }
        // CommandQueue callbacks: the interface name is a cross-process contract, so it is stable.
        try {
            Class<?> callbacks = Class.forName(COMMAND_QUEUE_CALLBACKS, true, classLoader);
            Method entry = callbacks.getMethod("startAssist", Bundle.class);
            hookStartAssist(module, cts, entry, COMMAND_QUEUE_CALLBACKS + ".startAssist");
            hooked++;
        } catch (Throwable t) {
            module.logWarn("hook_candidate_missing target=" + COMMAND_QUEUE_CALLBACKS
                    + " reason=" + t);
        }
        if (hooked == 0) {
            module.logError("hook_failed target=startAssist reason=no_candidate");
        }
    }

    private static void hookStartAssist(
            CtsHandleModule module, Cts cts, Method method, String name) {
        method.setAccessible(true);
        module.hook(method)
                .setId("start_assist_" + method.getDeclaringClass().getSimpleName())
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(chain -> {
                    Object arg = chain.getArg(0);
                    if (arg instanceof Bundle) {
                        Bundle bundle = (Bundle) arg;
                        if (bundle.getInt(EXTRA_INVOCATION_TYPE, 0) == INVOCATION_TYPE_HANDLE) {
                            module.logInfo("assist_swallowed invocationType=5 via=" + name);
                            fire(module, cts, null, "start_assist");
                            return null;
                        }
                    }
                    return chain.proceed();
                });
        module.logInfo("hook_installed target=" + name);
    }

    private static Method findBundleEntry(Class<?> owner) {
        Method fallback = null;
        for (Method candidate : owner.getDeclaredMethods()) {
            Class<?>[] types = candidate.getParameterTypes();
            if (types.length != 1 || types[0] != Bundle.class) {
                continue;
            }
            if (candidate.getName().startsWith("startAssist")) {
                return candidate;
            }
            if (fallback == null) {
                fallback = candidate;
            }
        }
        return fallback;
    }
}
