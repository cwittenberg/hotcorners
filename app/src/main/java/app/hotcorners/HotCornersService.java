package app.hotcorners;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.hardware.display.DisplayManager;
import android.hardware.input.InputManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.service.quicksettings.TileService;
import android.view.Display;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** System-bound accessibility service; no screen content or global mouse capture. */
public final class HotCornersService extends AccessibilityService implements
        SharedPreferences.OnSharedPreferenceChangeListener,
        InputManager.InputDeviceListener, DisplayManager.DisplayListener {
    public static final String ACTION_STATUS_CHANGED = "app.hotcorners.STATUS_CHANGED";
    public static final String ACTION_TRIGGERED = "app.hotcorners.ACTION_TRIGGERED";
    private static volatile HotCornersService instance;
    private static volatile boolean practiceMode;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<CornerOverlay> overlays = new ArrayList<>();
    private SettingsStore settings;
    private WindowManager windowManager;
    private InputManager inputManager;
    private DisplayManager displayManager;
    private boolean connected;
    private boolean receiverRegistered;
    private boolean screenOff;
    private long lastTriggerAt = -1000L;
    private int lastErrorRes;
    private int displayWidth = -1;
    private int displayHeight = -1;
    private int displayRotation = -1;

    private final Runnable reconcileTask = this::reconcile;
    private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                screenOff = true;
                clearOverlays();
                sendStatus();
            } else {
                screenOff = false;
                scheduleReconcile();
            }
        }
    };

    public static boolean isRunning() {
        HotCornersService current = instance;
        return current != null && current.connected;
    }

    public static boolean isMonitoring() {
        HotCornersService current = instance;
        return current != null && !current.overlays.isEmpty();
    }

    /** Temporarily removes real corners while the user tries the in-app practice area. */
    public static void setPracticeMode(boolean practicing) {
        practiceMode = practicing;
        HotCornersService current = instance;
        if (current != null) current.handler.post(current::reconcile);
    }

    public static int getActiveCornerCount() {
        HotCornersService current = instance;
        return current == null ? 0 : current.overlays.size();
    }

    public static String getLastError() {
        HotCornersService current = instance;
        return current == null || current.lastErrorRes == 0 ? null
                : AppLocale.getString(current, current.lastErrorRes);
    }

    public static boolean isPointerConnected(Context context) {
        InputManager manager = context.getSystemService(InputManager.class);
        if (manager == null) return false;
        for (int id : manager.getInputDeviceIds()) {
            InputDevice device = manager.getInputDevice(id);
            if (device != null && (device.supportsSource(InputDevice.SOURCE_MOUSE)
                    || device.supportsSource(InputDevice.SOURCE_TOUCHPAD))) return true;
        }
        return false;
    }

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        if (connected) return;
        settings = new SettingsStore(this);
        windowManager = getSystemService(WindowManager.class);
        inputManager = getSystemService(InputManager.class);
        displayManager = getSystemService(DisplayManager.class);
        connected = true;
        instance = this;
        settings.getPrefs().registerOnSharedPreferenceChangeListener(this);
        if (inputManager != null) inputManager.registerInputDeviceListener(this, handler);
        if (displayManager != null) displayManager.registerDisplayListener(this, handler);
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_USER_PRESENT);
        // USER_PRESENT comes from SystemUI's UID; these three protected broadcasts
        // can only be sent by the system, so export this system-only receiver.
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenReceiver, filter, Context.RECEIVER_EXPORTED);
        else registerReceiver(screenReceiver, filter);
        receiverRegistered = true;
        reconcile();
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        // No event contents or window hierarchy are inspected.
    }

    @Override public void onInterrupt() {
        for (CornerOverlay overlay : overlays) overlay.cancelDwell();
    }

    @Override public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        scheduleReconcile();
    }

    @Override public void onSharedPreferenceChanged(SharedPreferences preferences, String key) {
        scheduleReconcile();
    }

    @Override public void onInputDeviceAdded(int id) { scheduleReconcile(); }
    @Override public void onInputDeviceRemoved(int id) { scheduleReconcile(); }
    @Override public void onInputDeviceChanged(int id) { scheduleReconcile(); }
    @Override public void onDisplayAdded(int id) { }
    @Override public void onDisplayRemoved(int id) { if (id == Display.DEFAULT_DISPLAY) scheduleReconcile(); }
    @Override public void onDisplayChanged(int id) {
        // Refresh-rate and brightness changes must not re-arm a stationary pointer.
        if (id == Display.DEFAULT_DISPLAY && readDisplayGeometry()) scheduleReconcile();
    }

    private boolean readDisplayGeometry() {
        Display display = displayManager == null ? null : displayManager.getDisplay(Display.DEFAULT_DISPLAY);
        if (display == null) return false;
        Point size = new Point();
        display.getRealSize(size);
        int rotation = display.getRotation();
        boolean changed = size.x != displayWidth || size.y != displayHeight || rotation != displayRotation;
        displayWidth = size.x;
        displayHeight = size.y;
        displayRotation = rotation;
        return changed;
    }

    private void scheduleReconcile() {
        handler.removeCallbacks(reconcileTask);
        handler.postDelayed(reconcileTask, 80L);
    }

    private boolean canMonitor() {
        if (!connected || settings == null || !settings.isEnabled()
                || !settings.hasDisclosureConsent() || screenOff || practiceMode) return false;
        PowerManager power = getSystemService(PowerManager.class);
        KeyguardManager keyguard = getSystemService(KeyguardManager.class);
        return (power == null || power.isInteractive())
                && (keyguard == null || !keyguard.isKeyguardLocked())
                && isPointerConnected(this);
    }

    private void reconcile() {
        readDisplayGeometry();
        clearOverlays();
        if (!canMonitor() || windowManager == null) {
            sendStatus();
            return;
        }
        lastErrorRes = 0;
        int size = Math.max(1, Math.round(settings.getCornerSizeDp() * getResources().getDisplayMetrics().density));
        try {
            for (Corner corner : Corner.values()) {
                if (settings.getAction(corner) == CornerAction.DISABLED) continue;
                CornerOverlay overlay = new CornerOverlay(this, corner, settings, this::onCornerDwell);
                WindowManager.LayoutParams params = new WindowManager.LayoutParams(size, size,
                        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                        PixelFormat.TRANSLUCENT);
                params.gravity = gravity(corner);
                params.setTitle("HotCorners " + corner.name());
                if (Build.VERSION.SDK_INT >= 30) {
                    params.setFitInsetsTypes(0);
                    params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
                } else if (Build.VERSION.SDK_INT >= 28) {
                    params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                }
                if (Build.VERSION.SDK_INT < 30) {
                    // Older Android restricts overlay gravity to a frame above the
                    // navigation bar. Absolute placement plus NO_LIMITS reaches the
                    // physical edge, including a navigation bar along the left side.
                    params.flags |= WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
                    params.gravity = Gravity.TOP | Gravity.LEFT;
                    boolean right = corner == Corner.TOP_RIGHT || corner == Corner.BOTTOM_RIGHT;
                    boolean bottom = corner == Corner.BOTTOM_LEFT || corner == Corner.BOTTOM_RIGHT;
                    params.x = right ? Math.max(0, displayWidth - size) : 0;
                    params.y = bottom ? Math.max(0, displayHeight - size) : 0;
                    correctLegacyOrigin(overlay, params, params.x, params.y);
                }
                windowManager.addView(overlay, params);
                overlays.add(overlay);
            }
        } catch (RuntimeException failure) {
            clearOverlays();
            lastErrorRes = R.string.error_show_corners;
            Toast.makeText(this, AppLocale.getString(this, lastErrorRes), Toast.LENGTH_LONG).show();
        }
        sendStatus();
    }

    private void correctLegacyOrigin(CornerOverlay overlay, WindowManager.LayoutParams params,
            int desiredX, int desiredY) {
        overlay.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View view, int left, int top, int right, int bottom,
                    int oldLeft, int oldTop, int oldRight, int oldBottom) {
                view.removeOnLayoutChangeListener(this);
                int[] position = new int[2];
                view.getLocationOnScreen(position);
                int dx = desiredX - position[0];
                int dy = desiredY - position[1];
                if (dx == 0 && dy == 0) return;
                params.x += dx;
                params.y += dy;
                try {
                    windowManager.updateViewLayout(view, params);
                } catch (RuntimeException failure) {
                    handler.post(() -> {
                        if (!connected) return;
                        clearOverlays();
                        lastErrorRes = R.string.error_position_corners;
                        Toast.makeText(HotCornersService.this, AppLocale.getString(HotCornersService.this, lastErrorRes), Toast.LENGTH_LONG).show();
                        sendStatus();
                    });
                }
            }
        });
    }

    private void onCornerDwell(Corner corner) {
        if (!canMonitor()) return;
        long now = SystemClock.uptimeMillis();
        if (now - lastTriggerAt < 500L) return;
        lastTriggerAt = now;
        CornerAction action = settings.getAction(corner);
        ActionExecutor.Result result = ActionExecutor.execute(this, settings, corner);
        sendBroadcast(new Intent(ACTION_TRIGGERED).setPackage(getPackageName())
                .putExtra("corner", corner.name()).putExtra("action", action.name())
                .putExtra("success", result.success).putExtra("message", result.message));
        if (!result.success) Toast.makeText(this, result.message, Toast.LENGTH_SHORT).show();
    }

    private static int gravity(Corner corner) {
        switch (corner) {
            case TOP_LEFT: return Gravity.TOP | Gravity.LEFT;
            case TOP_RIGHT: return Gravity.TOP | Gravity.RIGHT;
            case BOTTOM_LEFT: return Gravity.BOTTOM | Gravity.LEFT;
            default: return Gravity.BOTTOM | Gravity.RIGHT;
        }
    }

    private void clearOverlays() {
        for (CornerOverlay overlay : overlays) {
            overlay.cancelDwell();
            try { windowManager.removeViewImmediate(overlay); }
            catch (IllegalArgumentException ignored) { /* Already detached by the system. */ }
        }
        overlays.clear();
    }

    private void sendStatus() {
        sendBroadcast(new Intent(ACTION_STATUS_CHANGED).setPackage(getPackageName()));
        TileService.requestListeningState(this, new ComponentName(this, HotCornersTileService.class));
    }

    @Override public boolean onUnbind(Intent intent) {
        shutdown();
        return super.onUnbind(intent);
    }

    @Override public void onDestroy() {
        shutdown();
        super.onDestroy();
    }

    private void shutdown() {
        if (!connected) return;
        connected = false;
        handler.removeCallbacksAndMessages(null);
        clearOverlays();
        if (settings != null) settings.getPrefs().unregisterOnSharedPreferenceChangeListener(this);
        if (inputManager != null) inputManager.unregisterInputDeviceListener(this);
        if (displayManager != null) displayManager.unregisterDisplayListener(this);
        if (receiverRegistered) {
            unregisterReceiver(screenReceiver);
            receiverRegistered = false;
        }
        if (instance == this) instance = null;
        sendStatus();
    }
}
