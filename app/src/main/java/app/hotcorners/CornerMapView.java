package app.hotcorners;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.EnumMap;

/** Spatial editor using actual accessible Android controls. */
public final class CornerMapView extends FrameLayout {
    public interface Listener { void onCornerSelected(Corner corner); }

    private final SettingsStore settings;
    private final EnumMap<Corner, LinearLayout> controls = new EnumMap<>(Corner.class);
    private final int foreground, secondary, surface, outline;

    public CornerMapView(Context context, SettingsStore settings, boolean dark, Listener listener) {
        super(context);
        this.settings = settings;
        foreground = themeColor(android.R.attr.textColorPrimary, Color.WHITE);
        secondary = themeColor(android.R.attr.textColorSecondary, Color.LTGRAY);
        surface = themeColor(android.R.attr.colorBackgroundFloating,
                themeColor(android.R.attr.colorBackground, Color.BLACK));
        int nativeOutline = themeColor(android.R.attr.colorControlNormal, secondary);
        outline = Color.argb(100, Color.red(nativeOutline), Color.green(nativeOutline), Color.blue(nativeOutline));
        setPadding(dp(12), dp(12), dp(12), dp(12));
        for (Corner corner : Corner.values()) {
            LinearLayout control = new LinearLayout(context);
            control.setOrientation(LinearLayout.VERTICAL);
            control.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            control.setPaddingRelative(dp(16), dp(14), dp(12), dp(14));
            control.setFocusable(true);
            control.setClickable(true);
            control.setOnClickListener(v -> listener.onCornerSelected(corner));
            controls.put(corner, control);
            addView(control);
        }
        refresh();
    }

    public void refresh() {
        for (Corner corner : Corner.values()) {
            LinearLayout control = controls.get(corner);
            control.removeAllViews();
            CornerAction action = settings.getAction(corner);
            boolean enabled = action != CornerAction.DISABLED;
            GradientDrawable fill = new GradientDrawable();
            fill.setColor(enabled ? surface : Color.TRANSPARENT);
            fill.setCornerRadius(dp(4));
            fill.setStroke(dp(1), outline);
            android.content.res.TypedArray attributes = getContext().obtainStyledAttributes(
                    new int[] {android.R.attr.selectableItemBackground});
            Drawable feedback;
            try { feedback = attributes.getDrawable(0); }
            finally { attributes.recycle(); }
            control.setBackground(feedback == null ? fill
                    : new LayerDrawable(new Drawable[] {fill, feedback}));
            control.addView(text(corner.label(getContext()), 12, secondary, false));
            String actionLabel = action == CornerAction.DISABLED ? getContext().getString(R.string.common_off) : action.label(getContext());
            if (action == CornerAction.OPEN_APP && !settings.getAppLabel(corner).isEmpty()) {
                actionLabel = settings.getAppLabel(corner);
            }
            TextView actionView = text(actionLabel, 17, enabled ? foreground : secondary, true);
            actionView.setMaxLines(3);
            actionView.setEllipsize(android.text.TextUtils.TruncateAt.END);
            actionView.setPadding(0, dp(5), 0, 0);
            control.addView(actionView);
            TextView edit = text(enabled ? getContext().getString(R.string.map_tap_to_change)
                    : getContext().getString(R.string.map_choose_action), 12, secondary, false);
            edit.setPadding(0, dp(4), 0, 0);
            control.addView(edit);
            control.setContentDescription(getContext().getString(R.string.corner_selector_a11y,
                    corner.label(getContext()), actionLabel));
        }
        requestLayout();
        invalidate();
    }

    private TextView text(String value, int sp, int color, boolean bold) {
        TextView t = new TextView(getContext());
        t.setText(value);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setGravity(Gravity.START);
        t.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return t;
    }

    @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int controlWidth = (width - dp(48)) / 2;
        int controlHeight = dp(getResources().getConfiguration().fontScale > 1.15f ? 130 : 110);
        for (LinearLayout control : controls.values()) {
            control.measure(MeasureSpec.makeMeasureSpec(controlWidth, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            controlHeight = Math.max(controlHeight, control.getMeasuredHeight());
        }
        for (LinearLayout control : controls.values()) {
            control.measure(MeasureSpec.makeMeasureSpec(controlWidth, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(controlHeight, MeasureSpec.EXACTLY));
        }
        setMeasuredDimension(resolveSize(width, widthMeasureSpec),
                resolveSize(controlHeight * 2 + dp(48), heightMeasureSpec));
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int width = r - l;
        for (Corner corner : Corner.values()) {
            View control = controls.get(corner);
            boolean left = corner == Corner.TOP_LEFT || corner == Corner.BOTTOM_LEFT;
            boolean top = corner == Corner.TOP_LEFT || corner == Corner.TOP_RIGHT;
            int x = left ? dp(16) : width - dp(16) - control.getMeasuredWidth();
            int y = top ? dp(16) : getHeight() - dp(16) - control.getMeasuredHeight();
            control.layout(x, y, x + control.getMeasuredWidth(), y + control.getMeasuredHeight());
        }
    }

    private int themeColor(int attribute, int fallback) {
        android.content.res.TypedArray attributes = getContext().obtainStyledAttributes(new int[] {attribute});
        try {
            ColorStateList color = attributes.getColorStateList(0);
            return color == null ? fallback : color.getDefaultColor();
        } finally { attributes.recycle(); }
    }

    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
