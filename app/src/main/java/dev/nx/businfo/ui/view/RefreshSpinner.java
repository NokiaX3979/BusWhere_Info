package dev.nx.businfo.ui.view;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.MenuItem;

/**
 * 刷新按钮的"转圈"动画：不换图标，而是把刷新图标本身（系统 ic_popup_sync）包进自写的 RotatingDrawable 连续旋转。
 * 好处：尺寸与静态图标完全一致，不会像 ProgressBar 小转圈那样因 ROM 尺寸不同把左边的搜索图标挤动位置。
 * 不用系统 RotateDrawable：它的 setDrawable() 是 API 21+，Android 4.4 上会 NoSuchMethodError（0.84 引入的坑，0.11.6 修复）。
 */
public class RefreshSpinner {

    private static final int FRAMES = 30; // 一圈 30 帧，约 0.9 秒

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Context context;
    private MenuItem item;
    private RotatingDrawable rotate;
    private boolean spinning = false;
    private int level = 0;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!spinning || rotate == null) {
                return;
            }
            level += 10000 / FRAMES;
            if (level >= 10000) {
                level -= 10000;
            }
            rotate.setLevel(level);
            handler.postDelayed(this, 30);
        }
    };

    public RefreshSpinner(Context context) {
        this.context = context.getApplicationContext();
    }

    /** 菜单创建/重建后调用，绑定新的 MenuItem；如果正在转圈会接着转。 */
    public void attach(MenuItem menuItem) {
        this.item = menuItem;
        if (menuItem == null) {
            return;
        }
        if (spinning) {
            applySpinning();
        } else {
            menuItem.setIcon(android.R.drawable.ic_popup_sync);
        }
    }

    public void start() {
        if (spinning) {
            return;
        }
        spinning = true;
        applySpinning();
    }

    public void stop() {
        if (!spinning) {
            return;
        }
        spinning = false;
        handler.removeCallbacks(tick);
        rotate = null;
        if (item != null) {
            item.setIcon(android.R.drawable.ic_popup_sync);
        }
    }

    public void destroy() {
        spinning = false;
        handler.removeCallbacks(tick);
        rotate = null;
        item = null;
    }

    private void applySpinning() {
        if (item == null) {
            return;
        }
        rotate = new RotatingDrawable(context.getResources().getDrawable(android.R.drawable.ic_popup_sync));
        rotate.setLevel(level);
        item.setIcon(rotate);
        handler.removeCallbacks(tick);
        handler.post(tick);
    }
}
