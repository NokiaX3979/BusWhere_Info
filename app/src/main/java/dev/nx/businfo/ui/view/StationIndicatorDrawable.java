package dev.nx.businfo.ui.view;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

/**
 * 线路站点行的背景：整行底色（"我的车站"整行高亮）+ 左侧"竖线 + 圆点"。
 * 竖线按路段路况着色：上半段（上一站→本站）用 top 的颜色分段，下半段（本站→下一站）用 bottom 的颜色分段，
 * 每段可再按 TPC 权重拆成多段不同颜色（对应网页版 line-container 的 .traffic-level-*）。
 */
public class StationIndicatorDrawable extends Drawable {

    private final Paint bgPaint = new Paint();
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private final boolean first;
    private final boolean last;
    private final boolean current;
    private final int bgColor;
    private final int pressedColor;
    private final int defaultLineColor;
    private final int dotFillColor;
    private final int dotStrokeColor;
    private final int[] topColors;
    private final float[] topWeights;
    private final int[] bottomColors;
    private final float[] bottomWeights;
    private int alpha = 255;
    private boolean pressed;

    public StationIndicatorDrawable(float density, boolean first, boolean last, boolean current,
                                    int bgColor, int pressedColor, int defaultLineColor, int dotFillColor, int dotStrokeColor,
                                    int[] topColors, float[] topWeights, int[] bottomColors, float[] bottomWeights) {
        this.density = density;
        this.first = first;
        this.last = last;
        this.current = current;
        this.bgColor = bgColor;
        this.pressedColor = pressedColor;
        this.defaultLineColor = defaultLineColor;
        this.dotFillColor = dotFillColor;
        this.dotStrokeColor = dotStrokeColor;
        this.topColors = topColors;
        this.topWeights = topWeights;
        this.bottomColors = bottomColors;
        this.bottomWeights = bottomWeights;
        bgPaint.setStyle(Paint.Style.FILL);
        linePaint.setColor(defaultLineColor);
        linePaint.setStrokeWidth(2.5f * density);
        linePaint.setStyle(Paint.Style.STROKE);
        fillPaint.setStyle(Paint.Style.FILL);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(1.8f * density);
        strokePaint.setColor(dotStrokeColor);
    }

    @Override
    public void draw(Canvas canvas) {
        int w = getBounds().width();
        int h = getBounds().height();
        bgPaint.setColor(pressed ? pressedColor : bgColor);
        canvas.drawRect(0, 0, w, h, bgPaint);
        float cx = 13f * density;
        float cy = h / 2f;
        if (!first) {
            drawSegment(canvas, cx, 0f, cy, topColors, topWeights);
        }
        if (!last) {
            drawSegment(canvas, cx, cy, h, bottomColors, bottomWeights);
        }
        if (current) {
            fillPaint.setColor(defaultLineColor);
            canvas.drawCircle(cx, cy, 8.5f * density, fillPaint);
            fillPaint.setColor(dotFillColor);
            canvas.drawCircle(cx, cy, 5.4f * density, fillPaint);
            fillPaint.setColor(defaultLineColor);
            canvas.drawCircle(cx, cy, 3.2f * density, fillPaint);
        } else {
            fillPaint.setColor(dotFillColor);
            canvas.drawCircle(cx, cy, 4.6f * density, fillPaint);
            canvas.drawCircle(cx, cy, 4.6f * density, strokePaint);
        }
    }

    private void drawSegment(Canvas canvas, float cx, float y0, float y1, int[] colors, float[] weights) {
        if (colors == null || colors.length == 0 || weights == null || weights.length != colors.length) {
            linePaint.setColor(defaultLineColor);
            canvas.drawLine(cx, y0, cx, y1, linePaint);
            return;
        }
        float total = 0f;
        for (float wt : weights) {
            total += Math.max(0f, wt);
        }
        if (total <= 0f) {
            linePaint.setColor(defaultLineColor);
            canvas.drawLine(cx, y0, cx, y1, linePaint);
            return;
        }
        float y = y0;
        float len = y1 - y0;
        for (int i = 0; i < colors.length; i++) {
            float part = len * Math.max(0f, weights[i]) / total;
            float end = (i == colors.length - 1) ? y1 : y + part;
            linePaint.setColor(colors[i]);
            // 多画 0.5px 避免相邻色段之间出现缝隙
            canvas.drawLine(cx, y, cx, end + (i == colors.length - 1 ? 0f : 0.5f), linePaint);
            y = end;
        }
    }

    @Override
    public boolean isStateful() {
        return true;
    }

    @Override
    protected boolean onStateChange(int[] stateSet) {
        boolean p = false;
        for (int st : stateSet) {
            if (st == android.R.attr.state_pressed) {
                p = true;
                break;
            }
        }
        if (p != pressed) {
            pressed = p;
            invalidateSelf();
            return true;
        }
        return false;
    }

    @Override
    public void setAlpha(int a) {
        alpha = a;
    }

    @Override
    public void setColorFilter(ColorFilter cf) {
    }

    @Override
    public int getOpacity() {
        return alpha == 255 ? PixelFormat.OPAQUE : PixelFormat.TRANSLUCENT;
    }
}
