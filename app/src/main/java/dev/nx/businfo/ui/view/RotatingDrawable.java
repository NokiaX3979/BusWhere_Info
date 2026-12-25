package dev.nx.businfo.ui.view;

import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/**
 * 可旋转的图标 Drawable：把内层图标绕自身中心按 level（0~10000 对应 0°~360°）旋转。
 * 自己写而不用系统 RotateDrawable：RotateDrawable.setDrawable() 是 API 21 才有的方法，
 * 在 Android 4.4（API 19）上调用会抛 NoSuchMethodError；本类只用 API 1 的 Canvas/Drawable 接口。
 */
public class RotatingDrawable extends Drawable implements Drawable.Callback {

    private final Drawable inner;

    public RotatingDrawable(Drawable inner) {
        this.inner = inner;
        if (inner != null) {
            inner.setCallback(this);
        }
    }

    @Override
    public void draw(Canvas canvas) {
        if (inner == null) {
            return;
        }
        Rect b = getBounds();
        int save = canvas.save();
        canvas.rotate(getLevel() * 360f / 10000f, b.exactCenterX(), b.exactCenterY());
        inner.setBounds(b);
        inner.draw(canvas);
        canvas.restoreToCount(save);
    }

    @Override
    protected boolean onLevelChange(int level) {
        invalidateSelf();
        return true;
    }

    @Override
    public int getIntrinsicWidth() {
        return inner == null ? -1 : inner.getIntrinsicWidth();
    }

    @Override
    public int getIntrinsicHeight() {
        return inner == null ? -1 : inner.getIntrinsicHeight();
    }

    @Override
    public void setAlpha(int alpha) {
        if (inner != null) {
            inner.setAlpha(alpha);
        }
    }

    @Override
    public void setColorFilter(ColorFilter cf) {
        if (inner != null) {
            inner.setColorFilter(cf);
        }
    }

    @Override
    public int getOpacity() {
        return inner == null ? PixelFormat.UNKNOWN : inner.getOpacity();
    }

    @Override
    public boolean isStateful() {
        return inner != null && inner.isStateful();
    }

    @Override
    protected boolean onStateChange(int[] state) {
        return inner != null && inner.setState(state);
    }

    /** API 21+ 的着色（旧系统不会调到，转发给内层图标保持颜色一致）。 */
    @Override
    public void setTintList(ColorStateList tint) {
        if (inner != null) {
            inner.setTintList(tint);
        }
    }

    @Override
    public void setTint(int tintColor) {
        if (inner != null) {
            inner.setTint(tintColor);
        }
    }

    // ------------------------------------------------------------------ Drawable.Callback

    @Override
    public void invalidateDrawable(Drawable who) {
        invalidateSelf();
    }

    @Override
    public void scheduleDrawable(Drawable who, Runnable what, long when) {
        scheduleSelf(what, when);
    }

    @Override
    public void unscheduleDrawable(Drawable who, Runnable what) {
        unscheduleSelf(what);
    }
}
