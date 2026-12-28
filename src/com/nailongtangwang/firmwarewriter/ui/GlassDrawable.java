package com.nailongtangwang.firmwarewriter.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;


public final class GlassDrawable extends Drawable {
    private final float radius;
    private final float strokeWidth;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path path = new Path();

    public GlassDrawable(Context context, float radiusDp, int topAlpha, int bottomAlpha, int strokeAlpha) {
        float density = context.getResources().getDisplayMetrics().density;
        radius = radiusDp * density;
        strokeWidth = Math.max(1f, 1.0f * density);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(strokeWidth);
    }

    public static GlassDrawable card(Context context) {
        return new GlassDrawable(context, 22f, 0, 0, 0);
    }

    public static GlassDrawable tile(Context context) {
        return new GlassDrawable(context, 16f, 0, 0, 0);
    }

    public static GlassDrawable soft(Context context) {
        return new GlassDrawable(context, 18f, 0, 0, 0);
    }

    @Override
    public void draw(Canvas canvas) {
        float l = getBounds().left, t = getBounds().top, r = getBounds().right, b = getBounds().bottom;
        if (r <= l || b <= t) return;
        rect.set(l, t, r, b);
        path.reset();
        path.addRoundRect(rect, radius, radius, Path.Direction.CW);
        fill.setColor(Color.WHITE);
        canvas.drawPath(path, fill);
        stroke.setColor(0xFFE3EAF4);
        canvas.drawPath(path, stroke);
    }

    @Override
    public void getOutline(Outline outline) {
        if (getBounds().isEmpty()) return;
        outline.setRoundRect(getBounds(), radius);
        outline.setAlpha(0.55f);
    }

    @Override public void setAlpha(int alpha) {
        fill.setAlpha(alpha);
        stroke.setAlpha(alpha);
    }

    @Override public void setColorFilter(ColorFilter colorFilter) {
        fill.setColorFilter(colorFilter);
        stroke.setColorFilter(colorFilter);
    }

    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
