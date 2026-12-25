package dev.nx.businfo.ui;

/** 首页各 Tab 页与设置页回来后的刷新约定（由 MainActivity 在页面切换/回到前台时调用）。 */
public interface Refreshable {
    /** 页面变为当前页 / 回到前台。 */
    void onShown();

    /** 页面切走 / 被隐藏。 */
    void onHidden();

    /** 用户点了 ActionBar 的刷新按钮；刷新真正完成后调用 done（本地数据也调用，由首页保证最小转圈时长）。 */
    void onRefreshRequested(Runnable done);
}
