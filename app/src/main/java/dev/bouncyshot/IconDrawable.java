package dev.bouncyshot;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** Tiny hand-drawn icons for the round buttons (24 x 24 unit canvas, white). */
public final class IconDrawable extends Drawable {
    public static final int SEND = 0;
    public static final int SCROLL = 1;

    private final int type;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    public IconDrawable(int type) {
        this.type = type;
        paint.setColor(0xFFF2F2F3);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    @Override
    public void draw(Canvas c) {
        int w = getBounds().width(), h = getBounds().height();
        if (w <= 0 || h <= 0) return;
        c.save();
        c.translate(getBounds().left, getBounds().top);
        c.scale(w / 24f, h / 24f);
        if (type == SEND) {
            // paper plane
            path.reset();
            path.moveTo(2f, 21f);
            path.lineTo(23f, 12f);
            path.lineTo(2f, 3f);
            path.lineTo(2f, 10f);
            path.lineTo(17f, 12f);
            path.lineTo(2f, 14f);
            path.close();
            paint.setStyle(Paint.Style.FILL);
            c.drawPath(path, paint);
        } else {
            // a tall screenshot frame with a downward arrow: "scrolling screenshot"
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.9f);
            c.drawRoundRect(new RectF(5.5f, 2.5f, 18.5f, 21.5f), 3f, 3f, paint);
            path.reset();
            path.moveTo(12f, 7f);
            path.lineTo(12f, 16f);
            path.moveTo(8.6f, 12.8f);
            path.lineTo(12f, 16.2f);
            path.lineTo(15.4f, 12.8f);
            c.drawPath(path, paint);
        }
        c.restore();
    }

    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
