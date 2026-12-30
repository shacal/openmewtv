package fi.rembo.openmewtv;

import android.accessibilityservice.AccessibilityService;
import android.app.LocaleManager;
import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.accessibility.AccessibilityNodeInfo;

// Opens Android's power menu and presses Restart. Reads the screen only while this
// runs, and only the power menu. Closes the menu when it has no Restart item.
final class DeviceRestart {
    private static final String TAG = "OpenMewTV";
    private static final String SYSTEM_UI = "com.android.systemui";
    private static final int STEP_MS = 100;
    private static final int LIMIT_MS = 5000;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final AccessibilityService service;
    private final String restart;
    private final Runnable step = this::step;
    private long started;

    private DeviceRestart(AccessibilityService service, String restart) {
        this.service = service;
        this.restart = restart;
    }

    // Returns null when this Android version has no known Restart label.
    static DeviceRestart create(AccessibilityService service) {
        Context context = service;
        if (Build.VERSION.SDK_INT >= 33) {
            // The menu follows the system language, not a language chosen for this app.
            Configuration system = new Configuration(service.getResources().getConfiguration());
            system.setLocales(service.getSystemService(LocaleManager.class).getSystemLocales());
            context = service.createConfigurationContext(system);
        }
        Resources labels = context.getResources();
        int id = labels.getIdentifier("global_action_restart", "string", "android");
        return id == 0 ? null : new DeviceRestart(service, labels.getString(id));
    }

    void start() {
        started = SystemClock.elapsedRealtime();
        boolean opened = service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_POWER_DIALOG);
        Log.w(TAG, "restarting device menu=" + opened);
        if (opened) handler.postDelayed(step, STEP_MS);
    }

    void cancel() {
        handler.removeCallbacks(step);
    }

    private void step() {
        AccessibilityNodeInfo root = service.getRootInActiveWindow();
        boolean menu = root != null && SYSTEM_UI.contentEquals(
                root.getPackageName() == null ? "" : root.getPackageName());
        if (menu && press(root)) {
            Log.w(TAG, "restart pressed");
            return;
        }
        if (SystemClock.elapsedRealtime() - started < LIMIT_MS) {
            handler.postDelayed(step, STEP_MS);
            return;
        }
        Log.w(TAG, "restart not found menu=" + menu);
        if (menu) service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
    }

    private boolean press(AccessibilityNodeInfo root) {
        for (AccessibilityNodeInfo node : root.findAccessibilityNodeInfosByText(restart)) {
            // The search also returns partial matches. Only the exact label is safe to press.
            if (!matches(node.getText()) && !matches(node.getContentDescription())) continue;
            for (AccessibilityNodeInfo item = node; item != null; item = item.getParent()) {
                if (item.isClickable()) return item.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            }
        }
        return false;
    }

    private boolean matches(CharSequence text) {
        return text != null && restart.contentEquals(text);
    }
}
