package co.radar.ia;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.view.View;
import android.view.animation.LinearInterpolator;

/** Decorative plan-position indicator. Geometry is in units of the dial radius. */
final class RadarScope extends View {
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix rotation = new Matrix();
    private final SweepGradient trail = new SweepGradient(0, 0,
        new int[]{0x0052db9e, 0x0052db9e, 0x3452db9e, 0x9352db9e, 0x0052db9e},
        new float[]{0, .81f, .94f, .999f, 1});
    private final ValueAnimator sweep = ValueAnimator.ofFloat(0f, 360f);
    private final float[] bearings = {19, 73, 141, 215, 302};
    private final float[] ranges = {.48f, .7f, .37f, .82f, .62f};
    private float angle = 302;

    RadarScope(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        pen.setTypeface(Typeface.MONOSPACE);
        sweep.setDuration(6200);
        sweep.setRepeatCount(ValueAnimator.INFINITE);
        sweep.setInterpolator(new LinearInterpolator());
        sweep.addUpdateListener(animation -> {
            angle = (float) animation.getAnimatedValue();
            invalidate();
        });
    }

    @Override public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        if (visible && ValueAnimator.areAnimatorsEnabled()) {
            if (!sweep.isStarted()) sweep.start();
        } else {
            sweep.cancel();
        }
    }

    @Override protected void onDetachedFromWindow() {
        sweep.cancel();
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float r = Math.min(w * .40f, h * .405f);
        if (r <= 0) return;
        float cx = w / 2, cy = h / 2;
        c.drawColor(0xff111f22);
        pen.setStyle(Paint.Style.STROKE);
        pen.setStrokeWidth(getResources().getDisplayMetrics().density * .6f);
        pen.setColor(0xff233b3e);
        float grid = r / 4;
        for (float x = cx % grid; x < w; x += grid) c.drawLine(x, 0, x, h, pen);
        for (float y = cy % grid; y < h; y += grid) c.drawLine(0, y, w, y, pen);
        c.save();
        c.translate(cx, cy);
        c.scale(r, r);
        pen.setStrokeWidth(.008f);
        pen.setColor(0xff557674);
        for (int i = 1; i <= 4; i++) c.drawCircle(0, 0, i / 4f, pen);
        c.save();
        for (int tick = 0; tick < 72; tick++) {
            c.drawLine(0, -1.025f, 0, tick % 6 == 0 ? -1.095f : -1.052f, pen);
            c.rotate(5);
        }
        c.restore();
        rotation.setRotate(angle);
        trail.setLocalMatrix(rotation);
        pen.setStyle(Paint.Style.FILL);
        pen.setColor(0xffffffff);
        pen.setShader(trail);
        c.drawCircle(0, 0, 1, pen);
        pen.setShader(null);
        c.save();
        c.rotate(angle);
        pen.setColor(0xff98eac2);
        c.drawLine(0, 0, 1, 0, pen);
        c.restore();
        for (int i = 0; i < bearings.length; i++) {
            float lag = (angle - bearings[i] + 360) % 360;
            int alpha = (int)(95 + 160 * Math.max(0f, 1f - lag / 95f));
            c.save();
            c.rotate(bearings[i]);
            pen.setColor((alpha << 24) | 0x00ffbb78);
            c.drawCircle(ranges[i], 0, .023f, pen);
            if (lag < 80) {
                pen.setStyle(Paint.Style.STROKE);
                pen.setAlpha((int)(150 * (1 - lag / 80)));
                c.drawCircle(ranges[i], 0, .035f + lag / 1200f, pen);
                pen.setStyle(Paint.Style.FILL);
            }
            c.restore();
        }
        pen.setTextAlign(Paint.Align.CENTER);
        pen.setTextSize(.084f);
        pen.setColor(0xffb5cac0);
        c.drawText("N", 0, -1.13f, pen);
        c.drawText("S", 0, 1.20f, pen);
        c.drawText("O", -1.16f, .03f, pen);
        c.drawText("E", 1.16f, .03f, pen);
        c.restore();
    }
}
