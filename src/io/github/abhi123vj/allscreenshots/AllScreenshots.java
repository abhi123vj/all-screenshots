package io.github.abhi123vj.allscreenshots;

import android.content.Context;
import android.hardware.display.DisplayManager;
import android.os.Binder;
import android.util.ArraySet;
import android.util.Log;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;
import java.util.Set;

import io.github.libxposed.api.XposedModule;

/**
 * Runs only in system_server, so no app has module code loaded into it.
 *
 * Each hook is installed on its own: if a system update changes one method, that
 * hook is skipped and logged, and the others still work.
 */
public final class AllScreenshots extends XposedModule {
    private static final String TAG = "AllScreenshots";
    private static final String SYSTEMUI = "com.android.systemui";

    /** The phone's own recorders. Casting and screen sharing stay protected. */
    private static final Set<String> RECORDERS = Set.of(SYSTEMUI, "org.lineageos.recorder");

    private interface Installer {
        void install() throws Throwable;
    }

    @Override
    public void onSystemServerStarting(SystemServerStartingParam param) {
        ClassLoader cl = param.getClassLoader();
        install("allow screenshots", () -> allowScreenshots(cl));
        install("allow recordings", () -> allowRecordings(cl));
        install("hide screenshots", () -> hideScreenshots(cl));
        install("hide recordings", () -> hideRecordings(cl));
    }

    private void install(String name, Installer installer) {
        try {
            installer.install();
            log(Log.INFO, TAG, "installed: " + name);
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "skipped: " + name, t);
        }
    }

    /**
     * SystemUI's screenshots go through WindowManagerService.captureDisplay, which
     * builds its arguments in getCaptureArgs. Asking for secure layers there covers
     * both FLAG_SECURE windows and secure SurfaceViews. DRM ("protected") content is
     * a separate setting and is left alone.
     *
     * Accessibility services reach the same method, so the caller is checked.
     */
    private void allowScreenshots(ClassLoader cl) throws Throwable {
        Class<?> wms = cl.loadClass("com.android.server.wm.WindowManagerService");
        Class<?> captureArgs = cl.loadClass("android.window.ScreenCaptureInternal$CaptureArgs");
        Method getCaptureArgs = wms.getDeclaredMethod("getCaptureArgs", int.class, captureArgs);

        Field policy = captureArgs.getDeclaredField("mSecureContentPolicy");
        policy.setAccessible(true);
        Field captureValue = cl.loadClass("android.window.ScreenCapture$ScreenCaptureParams")
                .getDeclaredField("SECURE_CONTENT_POLICY_CAPTURE");
        captureValue.setAccessible(true);
        int capture = captureValue.getInt(null);
        Field contextField = wms.getDeclaredField("mContext");
        contextField.setAccessible(true);

        // Otherwise the compiled caller may contain an inlined copy that skips the hook.
        for (Method m : wms.getDeclaredMethods()) {
            if (m.getName().equals("captureDisplay")) deoptimize(m);
        }

        hook(getCaptureArgs).intercept(chain -> {
            int uid = Binder.getCallingUid();
            Object args = chain.proceed();
            if (isSystemUi((Context) contextField.get(chain.getThisObject()), uid)) {
                policy.setInt(args, capture);
                log(Log.INFO, TAG, "screenshot allowed");
            }
            return args;
        });
    }

    private static boolean isSystemUi(Context context, int uid) {
        long token = Binder.clearCallingIdentity();
        try {
            String[] packages = context.getPackageManager().getPackagesForUid(uid);
            return packages != null && Arrays.asList(packages).contains(SYSTEMUI);
        } finally {
            Binder.restoreCallingIdentity(token);
        }
    }

    /** Marks the built-in recorders' virtual display as allowed to show secure layers. */
    private void allowRecordings(ClassLoader cl) throws Throwable {
        Method create = cl.loadClass("com.android.server.display.VirtualDisplayAdapter")
                .getDeclaredMethod("createVirtualDisplayLocked",
                        cl.loadClass("android.hardware.display.IVirtualDisplayCallback"),
                        cl.loadClass("android.media.projection.IMediaProjection"),
                        int.class, String.class, String.class,
                        cl.loadClass("android.view.Surface"), int.class,
                        cl.loadClass("android.hardware.display.VirtualDisplayConfig"));
        hook(create).intercept(chain -> {
            boolean projection = chain.getArg(1) != null;
            if (!projection || !RECORDERS.contains((String) chain.getArg(3))) {
                return chain.proceed();
            }
            Object[] args = chain.getArgs().toArray();
            args[6] = (int) args[6] | DisplayManager.VIRTUAL_DISPLAY_FLAG_SECURE;
            log(Log.INFO, TAG, "recording allowed");
            return chain.proceed(args);
        });
    }

    /** Android tells apps about a screenshot here; the result lists the apps told. */
    private void hideScreenshots(ClassLoader cl) throws Throwable {
        Method notify = cl.loadClass("com.android.server.wm.WindowManagerService")
                .getDeclaredMethod("notifyScreenshotListeners", int.class);
        hook(notify).intercept(chain -> {
            log(Log.INFO, TAG, "screenshot hidden from apps");
            return Collections.emptyList();
        });
    }

    /** Apps can still register for recording updates, but always hear "not recording". */
    private void hideRecordings(ClassLoader cl) throws Throwable {
        Method register = cl.loadClass("com.android.server.wm.WindowManagerService")
                .getDeclaredMethod("registerScreenRecordingCallback",
                        cl.loadClass("android.window.IScreenRecordingCallback"));
        Method dispatch = cl.loadClass("com.android.server.wm.ScreenRecordingCallbackController")
                .getDeclaredMethod("dispatchCallbacks", ArraySet.class, boolean.class);
        hook(register).intercept(chain -> {
            chain.proceed();
            return false;
        });
        hook(dispatch).intercept(chain ->
                chain.proceed(new Object[]{chain.getArg(0), false}));
    }
}
