package dev.nx.businfo.ui.view;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.Scroller;

/**
 * 纯系统 API 的轻量横向分页容器（不引 support/AndroidX 的 ViewPager）：
 * 子 View 横排，每页宽度 = 容器宽度；手指拖动时页面跟手移动（到头夹紧），
 * 松手后根据速度/拖动距离决定目标页，再用 Scroller 平滑滑到该页。
 * Scroller / VelocityTracker / ViewConfiguration 都是 API 1~9 就有的，4.4.4 可用。
 */
public class SwipePager extends ViewGroup {

    public interface OnPageChangeListener {
        /** 页面停稳到某一页（滑动结束 / Tab 平滑滚动结束）。 */
        void onPageSelected(int position);

        /** 拖动或惯性滚动过程中，最近的页变化时回调（用于让标签栏"过半就切换"）。 */
        void onPageScrolled(int nearestPage);
    }

    private final Scroller scroller;
    private VelocityTracker velocityTracker;
    private final int touchSlop;
    private final int minimumVelocity;
    private final int maximumVelocity;

    private float downX;
    private float downY;
    private float lastX;
    private boolean dragging;
    /** 本次拖动开始时所处的页（松手判定翻页目标时以它为基准，避免拖过半页后多翻一页）。 */
    private int dragStartPage = 0;
    private int currentPage = 0;
    private int scrollTarget = -1;
    private int lastNotifiedNearest = -1;
    private boolean notifyScrolled = false;
    private OnPageChangeListener listener;

    public SwipePager(Context context) {
        this(context, null);
    }

    public SwipePager(Context context, AttributeSet attrs) {
        super(context, attrs);
        scroller = new Scroller(context);
        ViewConfiguration vc = ViewConfiguration.get(context);
        touchSlop = vc.getScaledTouchSlop();
        float density = context.getResources().getDisplayMetrics().density;
        minimumVelocity = (int) (400 * density); // 超过 400dp/s 认为是有意的甩动
        maximumVelocity = vc.getScaledMaximumFlingVelocity();
    }

    public void setOnPageChangeListener(OnPageChangeListener l) {
        listener = l;
    }

    // ------------------------------------------------------------------ 测量与布局

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int height = MeasureSpec.getSize(heightMeasureSpec);
        setMeasuredDimension(width, height);
        int count = getChildCount();
        for (int i = 0; i < count; i++) {
            getChildAt(i).measure(
                    MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
        }
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int width = r - l;
        int height = b - t;
        int count = getChildCount();
        for (int i = 0; i < count; i++) {
            getChildAt(i).layout(i * width, 0, (i + 1) * width, height);
        }
        if (changed && width > 0) {
            scrollTo(currentPage * width, 0);
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (oldw != w && w > 0) {
            scroller.abortAnimation();
            scrollTarget = -1;
            scrollTo(currentPage * w, 0);
        }
    }

    // ------------------------------------------------------------------ 翻页

    /** 点 Tab 或外部调用：smooth=true 时平滑滚过去，false 直接定位。 */
    public void setCurrentPage(int page, boolean smooth) {
        int count = getChildCount();
        if (count == 0) {
            return;
        }
        page = Math.max(0, Math.min(count - 1, page));
        // 点 Tab 触发的滚动不回调 onPageScrolled（避免跨多页时中间页标签闪一下）
        notifyScrolled = false;
        lastNotifiedNearest = page;
        if (smooth) {
            smoothScrollToPage(page);
        } else {
            scroller.abortAnimation();
            scrollTarget = -1;
            currentPage = page;
            scrollTo(page * getWidth(), 0);
        }
    }

    private void smoothScrollToPage(int page) {
        int width = getWidth();
        if (width <= 0) {
            currentPage = page;
            return;
        }
        int destX = page * width;
        int dx = destX - getScrollX();
        if (dx == 0) {
            finishScroll(page);
            return;
        }
        scrollTarget = page;
        int duration = (int) (200 + 220f * Math.abs(dx) / width); // 约 200~420ms，距离越远越久
        scroller.startScroll(getScrollX(), 0, dx, 0, duration);
        invalidate();
    }

    @Override
    public void computeScroll() {
        if (scroller.computeScrollOffset()) {
            scrollTo(scroller.getCurrX(), 0);
            if (notifyScrolled) {
                dispatchScrolled();
            }
            postInvalidate();
        } else if (scrollTarget >= 0) {
            finishScroll(scrollTarget);
        }
    }

    private void finishScroll(int page) {
        scrollTarget = -1;
        notifyScrolled = false;
        lastNotifiedNearest = page;
        int width = getWidth();
        if (width > 0) {
            scrollTo(page * width, 0);
        }
        if (page != currentPage) {
            currentPage = page;
            if (listener != null) {
                listener.onPageSelected(page);
            }
        }
    }

    /** 动画途中再次按下：直接落到目标页并回调，避免停在一半。 */
    private void abortScroll() {
        if (!scroller.isFinished()) {
            scroller.abortAnimation();
        }
        if (scrollTarget >= 0) {
            int target = scrollTarget;
            scrollTarget = -1;
            notifyScrolled = false;
            lastNotifiedNearest = target;
            int width = getWidth();
            if (width > 0) {
                scrollTo(target * width, 0);
            }
            if (target != currentPage) {
                currentPage = target;
                if (listener != null) {
                    listener.onPageSelected(target);
                }
            }
        }
    }

    /** 滚动过程中若"最近的一页"变了，回调 onPageScrolled（拖动过半就切换标签用）。 */
    private void dispatchScrolled() {
        int width = getWidth();
        if (width <= 0 || listener == null) {
            return;
        }
        int count = getChildCount();
        if (count <= 0) {
            return;
        }
        int nearest = Math.round(getScrollX() / (float) width);
        nearest = Math.max(0, Math.min(count - 1, nearest));
        if (nearest != lastNotifiedNearest) {
            lastNotifiedNearest = nearest;
            listener.onPageScrolled(nearest);
        }
    }

    // ------------------------------------------------------------------ 触摸

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            abortScroll();
            dragStartPage = currentPage;
            // 这一次手势是用户滑动：拖动和松手后的惯性滚动途中都要回调 onPageScrolled（过半切换标签）
            notifyScrolled = true;
            downX = ev.getX();
            downY = ev.getY();
            lastX = downX;
            dragging = false;
            if (velocityTracker == null) {
                velocityTracker = VelocityTracker.obtain();
            } else {
                velocityTracker.clear();
            }
            velocityTracker.addMovement(ev);
            return false;
        }
        if (action == MotionEvent.ACTION_MOVE) {
            if (velocityTracker != null) {
                velocityTracker.addMovement(ev);
            }
            if (!dragging) {
                float dx = ev.getX() - downX;
                float dy = ev.getY() - downY;
                // 横向为主且超过 touchSlop 才拦截；竖向滑动仍交给列表
                if (Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                    dragging = true;
                    lastX = ev.getX();
                    ViewParent p = getParent();
                    if (p != null) {
                        p.requestDisallowInterceptTouchEvent(true);
                    }
                }
            }
            return dragging;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            dragging = false;
            recycleTracker();
        }
        return false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (getChildCount() == 0) {
            return false;
        }
        int action = ev.getActionMasked();
        if (velocityTracker == null) {
            velocityTracker = VelocityTracker.obtain();
        }
        if (action == MotionEvent.ACTION_DOWN) {
            abortScroll();
            dragStartPage = currentPage;
            notifyScrolled = true;
            downX = ev.getX();
            downY = ev.getY();
            lastX = downX;
            velocityTracker.clear();
            velocityTracker.addMovement(ev);
            return true;
        }
        if (action == MotionEvent.ACTION_MOVE) {
            velocityTracker.addMovement(ev);
            if (!dragging) {
                float dx = ev.getX() - downX;
                float dy = ev.getY() - downY;
                if (Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                    dragging = true;
                    notifyScrolled = true;
                    lastX = ev.getX();
                }
            }
            if (dragging) {
                int dx = (int) (lastX - ev.getX());
                lastX = ev.getX();
                int max = (getChildCount() - 1) * getWidth();
                int next = getScrollX() + dx;
                if (next < 0) {
                    next = 0;
                }
                if (next > max) {
                    next = max;
                }
                scrollTo(next, 0);
                dispatchScrolled();
            }
            return true;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            if (dragging) {
                dragging = false;
                velocityTracker.computeCurrentVelocity(1000, maximumVelocity);
                float xvel = velocityTracker.getXVelocity();
                int width = Math.max(1, getWidth());
                int basePage = dragStartPage;
                int target = basePage;
                float totalDx = downX - ev.getX(); // >0 表示手指往左滑（去下一页）
                if (action == MotionEvent.ACTION_UP) {
                    if (Math.abs(xvel) > minimumVelocity) {
                        // 按速度惯性：甩的方向决定下一页/上一页
                        target = xvel > 0 ? basePage - 1 : basePage + 1;
                    } else if (totalDx > width / 3f) {
                        target = basePage + 1;
                    } else if (totalDx < -width / 3f) {
                        target = basePage - 1;
                    }
                }
                target = Math.max(0, Math.min(getChildCount() - 1, target));
                // 甩动后的惯性滚动也算用户滑动：滚动途中过半同样回调 onPageScrolled，
                // 否则快速甩动时标签要等动画结束（finishScroll → onPageSelected）才切换，看起来慢一拍
                notifyScrolled = true;
                smoothScrollToPage(target);
            }
            recycleTracker();
            return true;
        }
        return true;
    }

    private void recycleTracker() {
        if (velocityTracker != null) {
            velocityTracker.recycle();
            velocityTracker = null;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        recycleTracker();
        scroller.abortAnimation();
    }
}
