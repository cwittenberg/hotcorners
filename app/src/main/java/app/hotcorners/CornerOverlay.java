package app.hotcorners;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.PointerIcon;
import android.view.View;

/** A deliberately small input window: mouse hover starts a timer; touch never does. */
public final class CornerOverlay extends View {
    public interface Listener { void onDwell(Corner corner); }

    private final Corner corner;
    private final SettingsStore settings;
    private final Listener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final DwellTrigger dwell = new DwellTrigger(SystemClock::uptimeMillis);
    private boolean fired;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!dwell.isInside()) return;
            if (dwell.shouldFire(settings.getDwellMs())) {
                fired = true;
                listener.onDwell(corner);
            } else if (!fired) {
                handler.postDelayed(this, settings.getDwellMs());
            }
        }
    };

    public CornerOverlay(Context context, Corner corner, SettingsStore settings, Listener listener) {
        super(context);
        this.corner = corner;
        this.settings = settings;
        this.listener = listener;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setFocusable(false);
        setClickable(false);
        setSoundEffectsEnabled(false);
        setPointerIcon(PointerIcon.getSystemIcon(context, PointerIcon.TYPE_DEFAULT));
        setContentDescription(AppLocale.getString(context, R.string.corner_overlay_a11y, corner.label(context)));
    }

    @Override public boolean onHoverEvent(MotionEvent event) {
        if (!isPointer(event) || event.getButtonState() != 0) {
            cancelDwell();
            return true;
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_HOVER_ENTER:
            case MotionEvent.ACTION_HOVER_MOVE:
                if (!dwell.isInside()) {
                    fired = false;
                    dwell.enter();
                    handler.postDelayed(tick, settings.getDwellMs());
                }
                return true;
            case MotionEvent.ACTION_HOVER_EXIT:
                cancelDwell();
                return true;
            default:
                return super.onHoverEvent(event);
        }
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        // A click cancels hover activation. Android owns input targeting; a small
        // touchable overlay cannot forward this tap to the underlying window.
        cancelDwell();
        return true;
    }

    @Override public boolean onGenericMotionEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_SCROLL
                || event.getActionMasked() == MotionEvent.ACTION_BUTTON_PRESS) {
            cancelDwell();
        }
        return super.onGenericMotionEvent(event);
    }

    public void cancelDwell() {
        handler.removeCallbacks(tick);
        dwell.exit();
        fired = false;
    }

    @Override protected void onDetachedFromWindow() {
        cancelDwell();
        super.onDetachedFromWindow();
    }

    private static boolean isPointer(MotionEvent event) {
        int tool = event.getToolType(0);
        return tool != MotionEvent.TOOL_TYPE_STYLUS && tool != MotionEvent.TOOL_TYPE_ERASER
                && (event.isFromSource(InputDevice.SOURCE_MOUSE)
                || event.isFromSource(InputDevice.SOURCE_TOUCHPAD));
    }
}
