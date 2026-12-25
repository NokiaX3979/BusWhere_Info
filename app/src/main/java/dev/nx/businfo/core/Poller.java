package dev.nx.businfo.core;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import dev.nx.businfo.store.Prefs;

/**
 * 页面自动刷新的定时器：统一"间隔取设置值、失败按间隔翻倍退避（封顶 120s）"的逻辑。
 * 用法：页面在 onResume/可见时调用 {@link #schedule(Context, boolean, int)}，onPause/隐藏时调用 {@link #stop()}。
 */
public final class Poller {

    private static final long MAX_DELAY_MS = 120000L;

    public interface Task {
        void run();
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Task task;
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            task.run();
        }
    };

    private Poller(Task task) {
        this.task = task;
    }

    public static Poller create(Task task) {
        return new Poller(task);
    }

    /**
     * @param ctx       取设置用（是否开启自动刷新、间隔秒数）
     * @param active    页面当前是否可见/可刷新
     * @param failCount 连续失败次数，用于退避
     */
    public void schedule(Context ctx, boolean active, int failCount) {
        handler.removeCallbacks(tick);
        if (!active || ctx == null || !Prefs.isAutoRefresh(ctx)) {
            return;
        }
        long delay = Prefs.getRefreshSeconds(ctx) * 1000L;
        for (int i = 0; i < failCount && delay < MAX_DELAY_MS; i++) {
            delay = Math.min(delay * 2, MAX_DELAY_MS);
        }
        handler.postDelayed(tick, delay);
    }

    public void stop() {
        handler.removeCallbacks(tick);
    }

    /** 回到页面时是否该立刻刷新一次：没数据、或距上次加载已超过间隔（关闭自动刷新时总是刷新）。 */
    public static boolean shouldLoadNow(Context ctx, long lastLoadTime, boolean hasData) {
        if (!hasData) {
            return true;
        }
        long interval = Prefs.isAutoRefresh(ctx) ? Prefs.getRefreshSeconds(ctx) * 1000L : 0L;
        return System.currentTimeMillis() - lastLoadTime >= interval;
    }
}
