package fi.rembo.openmewtv;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.PowerManager;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

import java.lang.ref.WeakReference;

public final class RemoteService extends AccessibilityService {
    public interface Listener {
        boolean ready();
        void onRemoteKey(int keyCode);
    }

    // Activity lifecycle and AccessibilityService callbacks run on the main thread.
    private static WeakReference<Listener> listener = new WeakReference<>(null);
    private final RemoteKeys keys = new RemoteKeys();
    private final BroadcastReceiver screenOff = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            keys.reset();
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        registerReceiver(screenOff, new IntentFilter(Intent.ACTION_SCREEN_OFF));
    }

    @Override public void onDestroy() {
        unregisterReceiver(screenOff);
        super.onDestroy();
    }

    static boolean canHandleKeys(Context context) {
        PowerManager power = context.getSystemService(PowerManager.class);
        KeyguardManager keyguard = context.getSystemService(KeyguardManager.class);
        return power != null && power.isInteractive() && keyguard != null
                && !keyguard.isKeyguardLocked() && !keyguard.isDeviceLocked();
    }

    public static void attach(Listener target) {
        listener = new WeakReference<>(target);
    }

    public static void detach(Listener target) {
        if (listener.get() == target) listener.clear();
    }

    @Override protected boolean onKeyEvent(KeyEvent event) {
        int key = event.getKeyCode();
        if (key == KeyEvent.KEYCODE_STEM_1 || key == KeyEvent.KEYCODE_STEM_2
                || key == KeyEvent.KEYCODE_F4 || key == KeyEvent.KEYCODE_F8) {
            InputDevice device = event.getDevice();
            return device != null && RemoteShortcuts.isBlocked(key, device.getVendorId(),
                    device.getProductId(), device.isVirtual());
        }
        if (key != KeyEvent.KEYCODE_GUIDE && key != KeyEvent.KEYCODE_TV) return false;
        boolean allowed = canHandleKeys(this);
        int action = event.getAction();
        if (allowed && key == KeyEvent.KEYCODE_TV && event.getScanCode() == 362) {
            InputDevice device = event.getDevice();
            if (device != null && !device.isVirtual()) {
                key = RemoteKeys.mapKey(key, event.getScanCode(), device.getVendorId(),
                        device.getProductId());
            }
        }
        RemoteKeys.Result result = keys.handle(key, action, event.getRepeatCount(),
                event.getDeviceId(), event.getDownTime(), event.isCanceled(), allowed);
        if (result == RemoteKeys.Result.DELIVER) {
            Listener target = listener.get();
            if (target != null && target.ready()) {
                target.onRemoteKey(key);
            } else {
                startActivity(new Intent(this, MainActivity.class)
                        .setAction(key == KeyEvent.KEYCODE_GUIDE
                                ? MainActivity.OPEN_GUIDE : MainActivity.LIVE_TV)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP));
            }
        }
        return result != RemoteKeys.Result.PASS;
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {}

    @Override public void onInterrupt() {
        keys.reset();
    }

    @Override public boolean onUnbind(Intent intent) {
        keys.reset();
        return super.onUnbind(intent);
    }
}
