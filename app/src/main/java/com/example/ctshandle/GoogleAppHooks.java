package com.example.ctshandle;

import java.lang.reflect.Field;

/**
 * Makes the Google app believe it runs on a device Google ships Circle to Search for. Applied only
 * inside the Google app process.
 */
final class GoogleAppHooks {
    private static final String MANUFACTURER = "Google";
    private static final String BRAND = "google";
    private static final String MODEL = "Pixel 11 Pro XL";
    private static final String PRODUCT = "kodiak";
    private static final String DEVICE = "PKK4";

    private GoogleAppHooks() {
    }

    static void install(CtsHandleModule module, ClassLoader classLoader) {
        try {
            Class<?> build = Class.forName("android.os.Build", true, classLoader);
            setStaticField(build, "MANUFACTURER", MANUFACTURER);
            setStaticField(build, "BRAND", BRAND);
            setStaticField(build, "MODEL", MODEL);
            setStaticField(build, "PRODUCT", PRODUCT);
            setStaticField(build, "DEVICE", DEVICE);
            module.logInfo("google_app_identity_spoofed model=" + MODEL);
        } catch (Throwable t) {
            module.logError("google_app_identity_spoof_failed", t);
        }
    }

    private static void setStaticField(Class<?> owner, String name, String value)
            throws Throwable {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        field.set(null, value);
    }
}
