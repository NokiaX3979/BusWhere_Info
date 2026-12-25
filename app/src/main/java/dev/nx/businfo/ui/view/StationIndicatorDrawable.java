package dev.nx.businfo.ui.view;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

/**
 * 线路站点行的背景：整行底色（"我的车站"整行高亮 / 按下高亮）+ 左侧"竖线 + 圆点"。
 * 圆点靠行顶固定位置（dotY = 14dp），站名与圆点对齐；圆点以下到行底是"本站→下一站"的路段区：
 * - 下半段 [dotY, 行高] 画 roads[i] 的前 (行高 - dotY)/行高 权重部分，按 TPC 比例切块着色（颜色取自网页 CSS）；
 * - 行顶 [0, dotY] 是"上一站→本站"路段的尾巴：两站间距按 56dp 估算，取 roads[i-1] 最后 dotY/56dp 的权重，
 *   按 7dp 分块、每块取中点位置查颜色（误差 ≤ 半块；行高不是 56dp 时另有几 dp 偏差）。
 * 首站不画行顶尾巴，末站不画下半段；圆点描边色由调用方给（跟随下一段第一块的颜色）。
 */
public class StationIndicatorDrawable extends Drawable {

    /** 估算的两站间距（圆点到圆点，dp），用于行顶尾巴的权重比例。 */
    private static final float ASSUMED_SEGMENT_DP = 56f;
    /** 行顶尾巴的分块高度（dp）。 */
    private static final float TAIL_CHUNK_DP = 7f;

    private final Paint bgPaint = new Paint();
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private final float dotY;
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

    public StationIndicatorDrawable(float density, float dotY, boolean first, boolean last, boolean current,
                                    int bgColor, int pressedColor, int defaultLineColor, int dotFillColor, int dotStrokeColor,
                                    int[] topColors, float[] topWeights, int[] bottomColors, float[] bottomWeights) {
        this.density = density;
        this.dotY = dotY;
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
        float cy = Math.min(dotY, h);
        if (!first) {
            drawTail(canvas, cx, 0f, cy, topColors, topWeights);
        }
        if (!last && h > cy) {
            float f1 = (h - cy) / (float) h;
            drawRange(canvas, cx, cy, h, bottomColors, bottomWeights, 0f, f1);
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

    private static float totalWeight(int[] colors, float[] weights) {
        if (colors == null || weights == null || colors.length == 0 || weights.length != colors.length) {
            return 0f;
        }
        float total = 0f;
        for (float wt : weights) {
            total += Math.max(0f, wt);
        }
        return total;
    }

    /** 在 [y0, y1] 画权重区间 [f0, f1] 的颜色（按累计权重比例定位每块的起止）。 */
    private void drawRange(Canvas canvas, float cx, float y0, float y1, int[] colors, float[] weights, float f0, float f1) {
        float total = totalWeight(colors, weights);
        if (total <= 0f || f1 <= f0) {
            linePaint.setColor(defaultLineColor);
            canvas.drawLine(cx, y0, cx, y1, linePaint);
            return;
        }
        float len = y1 - y0;
        float cum = 0f;
        for (int i = 0; i < colors.length && cum < f1; i++) {
            float wf = Math.max(0f, weights[i]) / total;
            float a = Math.max(cum, f0);
            float b = Math.min(cum + wf, f1);
            if (b > a + 1e-6f) {
                float ya = y0 + (a - f0) / (f1 - f0) * len;
                float yb = y0 + (b - f0) / (f1 - f0) * len;
                linePaint.setColor(colors[i]);
                // 多画 0.5px 避免相邻色块之间出现缝隙
                canvas.drawLine(cx, ya, cx, Math.min(y1, yb + 0.5f), linePaint);
            }
            cum += wf;
        }
    }

    /** 行顶尾巴 [y0, y1]：按估算段长 56dp 取上一段路最后 dotY/56dp 的权重，7dp 一块、中点采样。 */
    private void drawTail(Canvas canvas, float cx, float y0, float y1, int[] colors, float[] weights) {
        float total = totalWeight(colors, weights);
        float tailH = y1 - y0;
        if (total <= 0f || tailH <= 0f) {
            linePaint.setColor(defaultLineColor);
            canvas.drawLine(cx, y0, cx, y1, linePaint);
            return;
        }
        float assumed = ASSUMED_SEGMENT_DP * density;
        float tailFrac = Math.min(1f, tailH / assumed);
        float startFrac = 1f - tailFrac;
        float chunk = TAIL_CHUNK_DP * density;
        for (float ya = y0; ya < y1 - 0.01f; ya += chunk) {
            float yb = Math.min(ya + chunk, y1);
            float mid = (ya + yb) / 2f;
            float p = startFrac + (mid - y0) / assumed;
            linePaint.setColor(colorAt(colors, weights, total, p));
            canvas.drawLine(cx, ya, cx, Math.min(y1, yb + 0.5f), linePaint);
        }
    }

    private static int colorAt(int[] colors, float[] weights, float total, float p) {
        float cum = 0f;
        int last = colors[colors.length - 1];
        for (int i = 0; i < colors.length; i++) {
            float wf = Math.max(0f, weights[i]) / total;
            cum += wf;
            last = colors[i];
            if (p <= cum) {
                return colors[i];
            }
        }
        return last;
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
