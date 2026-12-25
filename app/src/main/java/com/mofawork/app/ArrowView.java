package com.mofawork.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** The lines joining one stage of the flow chart to the next, splitting and joining as needed. */
class ArrowView extends View {
    private final int from, to;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    ArrowView(Context context, int from, int to) {
        super(context);
        this.from = from;
        this.to = to;
        paint.setColor(context.getColor(R.color.muted));
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(2 * getResources().getDisplayMetrics().density);
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), bottom = getHeight() - paint.getStrokeWidth();
        float middle = getHeight() * 0.4f, head = getHeight() * 0.2f;
        for (int i = 0; i < from; i++) c.drawLine(centre(i, from, w), 0, centre(i, from, w), middle, paint);
        int widest = Math.max(from, to);
        c.drawLine(centre(0, widest, w), middle, centre(widest - 1, widest, w), middle, paint);
        for (int i = 0; i < to; i++) {
            float x = centre(i, to, w);
            c.drawLine(x, middle, x, bottom, paint);
            c.drawLine(x - head, bottom - head, x, bottom, paint);
            c.drawLine(x + head, bottom - head, x, bottom, paint);
        }
    }

    private static float centre(int i, int count, float width) { return (i + 0.5f) * width / count; }
}
