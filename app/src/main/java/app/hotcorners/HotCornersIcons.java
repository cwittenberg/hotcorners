package app.hotcorners;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** A consistent 24-unit stroke icon family, drawn without font glyphs. */
public final class HotCornersIcons extends Drawable {
    private final String name;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public HotCornersIcons(String name, int color) {
        this.name = name;
        paint.setColor(color);
        paint.setStrokeWidth(1.8f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStyle(Paint.Style.STROKE);
    }

    @Override public void draw(Canvas canvas) {
        canvas.save();
        canvas.translate(getBounds().left, getBounds().top);
        canvas.scale(getBounds().width() / 24f, getBounds().height() / 24f);
        switch (name) {
            case "language":
                canvas.drawCircle(12, 12, 9, paint);
                canvas.drawOval(new RectF(8, 3, 16, 21), paint);
                canvas.drawLine(3, 12, 21, 12, paint);
                canvas.drawArc(new RectF(3, 6, 21, 18), 0, 180, false, paint);
                break;
            case "practice":
                path(canvas, 5, 3, 5, 19, 9.5f, 14.5f, 13, 21, 16, 19.5f, 12.5f, 13, 19, 13, 5, 3);
                break;
            case "enable":
                canvas.drawCircle(12, 12, 9, paint);
                path(canvas, 7.5f, 12, 10.5f, 15, 16.5f, 9);
                break;
            case "device":
                canvas.drawRoundRect(new RectF(4, 2.5f, 20, 21.5f), 2, 2, paint);
                canvas.drawLine(10, 18.5f, 14, 18.5f, paint);
                break;
            case "privacy":
                path(canvas, 12, 2.5f, 20, 6, 19, 13.5f, 16, 18.5f, 12, 21.5f, 8, 18.5f, 5, 13.5f, 4, 6, 12, 2.5f);
                path(canvas, 8, 11.5f, 11, 14.5f, 16, 9.5f);
                break;
            case "reset":
                canvas.drawArc(new RectF(4, 4, 20, 20), -130, 290, false, paint);
                path(canvas, 4, 3, 4, 9, 10, 9);
                break;
            case "RECENTS":
                canvas.drawRoundRect(new RectF(3, 6, 17, 20), 2, 2, paint);
                path(canvas, 7, 3, 19, 3, 21, 5, 21, 16);
                break;
            case "HOME":
                path(canvas, 3, 11, 12, 3, 21, 11);
                path(canvas, 5, 10, 5, 21, 10, 21, 10, 14, 14, 14, 14, 21, 19, 21, 19, 10);
                break;
            case "BACK":
                path(canvas, 11, 5, 4, 12, 11, 19);
                canvas.drawLine(4, 12, 21, 12, paint);
                break;
            case "NOTIFICATIONS":
                path(canvas, 5, 17, 7, 14, 7, 9, 8, 6, 12, 4, 16, 6, 17, 9, 17, 14, 19, 17, 5, 17);
                canvas.drawArc(new RectF(9, 17, 15, 22), 0, 180, false, paint);
                break;
            case "QUICK_SETTINGS":
                canvas.drawLine(3, 7, 21, 7, paint);
                canvas.drawLine(3, 17, 21, 17, paint);
                canvas.drawCircle(8, 7, 2.5f, paint);
                canvas.drawCircle(16, 17, 2.5f, paint);
                break;
            case "SCREENSHOT":
                path(canvas, 3, 8, 3, 3, 8, 3);
                path(canvas, 16, 3, 21, 3, 21, 8);
                path(canvas, 21, 16, 21, 21, 16, 21);
                path(canvas, 8, 21, 3, 21, 3, 16);
                canvas.drawRoundRect(new RectF(7, 7, 17, 17), 1, 1, paint);
                break;
            case "LOCK_SCREEN":
                canvas.drawRoundRect(new RectF(5, 10, 19, 21), 2, 2, paint);
                canvas.drawArc(new RectF(8, 2, 16, 15), 180, 180, false, paint);
                canvas.drawLine(12, 14, 12, 17, paint);
                break;
            case "POWER_DIALOG":
                canvas.drawArc(new RectF(4, 4, 20, 21), -50, 280, false, paint);
                canvas.drawLine(12, 2, 12, 12, paint);
                break;
            case "OPEN_APP":
                path(canvas, 10, 4, 4, 4, 4, 20, 20, 20, 20, 14);
                path(canvas, 14, 3, 21, 3, 21, 10);
                canvas.drawLine(11, 13, 21, 3, paint);
                break;
            default:
                canvas.drawCircle(12, 12, 9, paint);
                canvas.drawLine(6, 18, 18, 6, paint);
                break;
        }
        canvas.restore();
    }

    private void path(Canvas canvas, float... points) {
        Path path = new Path();
        path.moveTo(points[0], points[1]);
        for (int i = 2; i < points.length; i += 2) path.lineTo(points[i], points[i + 1]);
        canvas.drawPath(path, paint);
    }

    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    @Override public int getIntrinsicWidth() { return 24; }
    @Override public int getIntrinsicHeight() { return 24; }
}
