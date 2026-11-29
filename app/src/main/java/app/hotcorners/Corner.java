package app.hotcorners;

import android.content.Context;

/** Physical screen corners: their meaning stays the same in RTL languages. */
public enum Corner {
    TOP_LEFT(R.string.corner_top_left), TOP_RIGHT(R.string.corner_top_right),
    BOTTOM_LEFT(R.string.corner_bottom_left), BOTTOM_RIGHT(R.string.corner_bottom_right);

    public final int labelRes;
    Corner(int labelRes) { this.labelRes = labelRes; }
    public String label(Context context) { return AppLocale.getString(context, labelRes); }
}
