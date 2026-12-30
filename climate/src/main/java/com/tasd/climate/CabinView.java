package com.tasd.climate;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.widget.ImageView;

public class CabinView extends ImageView {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path route = new Path();
    private final PathMeasure measure = new PathMeasure();
    private final float[] point = new float[2];
    private long started;

    public CabinView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    void start(boolean inside) {
        started = SystemClock.uptimeMillis();
        route.reset();
        if (inside) {
            route.addRoundRect(112, 36, 288, 158, 55, 55, Path.Direction.CW);
        } else {
            route.moveTo(0, 97);
            route.cubicTo(135, -26, 270, -26, 400, 97);
            route.moveTo(0, 97);
            route.cubicTo(135, 220, 270, 220, 400, 97);
        }
        paint.setColor(inside ? getContext().getColor(R.color.accent) : getContext().getColor(R.color.symbol));
        setVisibility(VISIBLE);
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float scale = Math.min(getWidth() / 400f, getHeight() / 194f);
        canvas.translate((getWidth() - 400 * scale) / 2, (getHeight() - 194 * scale) / 2);
        canvas.scale(scale, scale);
        int color = paint.getColor();
        for (int x = 130; x <= 220; x += 90) {
            for (int y = 47; y <= 105; y += 58) {
                paint.setColor(0xFF16384B);
                canvas.drawRoundRect(x, y, x + 46, y + 42, 10, 10, paint);
                paint.setColor(0xFF91B5CA);
                canvas.drawRoundRect(x + 4, y + 6, x + 33, y + 36, 7, 7, paint);
                canvas.drawRoundRect(x + 35, y + 2, x + 46, y + 40, 5, 5, paint);
                paint.setColor(0xFFDEF2FF);
                canvas.drawRoundRect(x + 41, y + 10, x + 51, y + 32, 4, 4, paint);
            }
        }
        paint.setColor(color);
        paint.setStrokeWidth(3);
        paint.setStyle(Paint.Style.STROKE);
        paint.setAlpha(70);
        canvas.drawPath(route, paint);
        paint.setStyle(Paint.Style.FILL);
        measure.setPath(route, false);
        float distance = (SystemClock.uptimeMillis() - started) * 0.22f;
        do {
            for (float d = distance % 60; d < measure.getLength(); d += 60) {
                for (int i = 0; i < 8 && d >= i * 3; i++) {
                    measure.getPosTan(d - i * 3, point, null);
                    paint.setAlpha(255 - 30 * i);
                    canvas.drawCircle(point[0], point[1], 3.6f - i * 0.32f, paint);
                }
            }
        } while (measure.nextContour());
        postInvalidateOnAnimation();
    }
}
