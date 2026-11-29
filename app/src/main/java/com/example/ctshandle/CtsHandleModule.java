package com.example.ctshandle;

import android.util.Log;

import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;

/**
 * Gesture-handle long press -> Circle to Search, and nothing else.
 *
 * <ul>
 *   <li>{@code system}: fills in the framework Contextual Search service (CtsHooks) and keeps the
 *   Google app from being frozen (HansProcessFreezeHooks).</li>
 *   <li>{@code com.android.systemui}: turns the handle long press into a Circle to Search request
 *   and swallows every other consumer of that press (OEM screen recognition, default assistant).</li>
 *   <li>{@code com.google.android.googlequicksearchbox}: device identity spoof.</li>
 * </ul>
 */
public final class CtsHandleModule extends XposedModule {
    static final String TAG = "CtsHandle";

    private static final String SYSTEM_UI_PACKAGE = "com.android.systemui";

    private volatile String processName = "unknown";
    private volatile boolean systemUiInstalled;
    private volatile boolean googleAppInstalled;
    private volatile boolean systemServerInstalled;

    @Override
    public void onModuleLoaded(XposedModuleInterface.ModuleLoadedParam param) {
        processName = param.getProcessName();
        logInfo("module_loaded process=" + processName
                + " systemServer=" + param.isSystemServer()
                + " api=" + getApiVersion()
                + " framework=" + getFrameworkName() + "/" + getFrameworkVersion());
    }

    @Override
    public void onPackageReady(XposedModuleInterface.PackageReadyParam param) {
        String packageName = param.getPackageName();
        if (CtsHooks.PKG_GOOGLE.equals(packageName) && CtsHooks.PKG_GOOGLE.equals(processName)) {
            if (googleAppInstalled) {
                return;
            }
            try {
                GoogleAppHooks.install(this, param.getClassLoader());
                googleAppInstalled = true;
            } catch (Throwable t) {
                logError("google_app_install_failed", t);
            }
            return;
        }
        if (!SYSTEM_UI_PACKAGE.equals(packageName) || !SYSTEM_UI_PACKAGE.equals(processName)) {
            return;
        }
        if (systemUiInstalled) {
            return;
        }
        try {
            SystemUiHooks.install(this, param.getClassLoader());
            systemUiInstalled = true;
        } catch (Throwable t) {
            logError("systemui_install_failed", t);
        }
    }

    @Override
    public void onSystemServerStarting(XposedModuleInterface.SystemServerStartingParam param) {
        if (systemServerInstalled) {
            return;
        }
        try {
            CtsHooks.install(this, param.getClassLoader());
            HansProcessFreezeHooks.install(this, param.getClassLoader());
            systemServerInstalled = true;
        } catch (Throwable t) {
            logError("system_server_install_failed", t);
        }
    }

    void logInfo(String message) {
        log(Log.INFO, TAG, message);
    }

    void logWarn(String message) {
        log(Log.WARN, TAG, message);
    }

    void logError(String message) {
        log(Log.ERROR, TAG, message);
    }

    void logError(String message, Throwable t) {
        log(Log.ERROR, TAG, message, t);
    }
}
