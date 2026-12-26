package dev.nx.businfo.ui;

import android.app.ActionBar;
import android.app.AlertDialog;
import android.app.Fragment;
import android.app.FragmentTransaction;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.TextView;

import dev.nx.businfo.R;
import dev.nx.businfo.model.Models.City;
import dev.nx.businfo.store.Prefs;
import dev.nx.businfo.ui.fragment.FavoriteFragment;
import dev.nx.businfo.ui.fragment.NearbyFragment;
import dev.nx.businfo.ui.fragment.RecentFragment;
import dev.nx.businfo.ui.view.RefreshSpinner;
import dev.nx.businfo.ui.view.SwipePager;

/**
 * 首页：收藏线路（默认）/ 最近使用 / 附近线路，支持左右滑动跟手切页（SwipePager，纯系统 API）。
 * 读不到上次城市（首次安装、重装、清除数据）时不进首页，直接弹 CityActivity。
 */
public class MainActivity extends BaseActivity implements ActionBar.TabListener {

    private static final int MENU_SEARCH = 1;
    private static final int MENU_REFRESH = 2;
    private static final int MENU_MORE = 3;

    private static final String[] TAB_TAGS = {"fav", "recent", "nearby"};
    private static final int[] TAB_TITLES = {R.string.tab_favorite, R.string.tab_recent, R.string.tab_nearby};
    private static final int[] PAGE_IDS = {R.id.page_0, R.id.page_1, R.id.page_2};

    private ActionBar bar;
    private TextView titleView;
    private SwipePager pager;
    private String cityId;
    private String cityName;
    private int currentTab = 0;
    /** 由分页器/初始化触发 Tab 选中时，不再反过来让分页器滚动 */
    private boolean suppressTabCallback = false;
    private RefreshSpinner refreshSpinner;
    private int refreshToken = 0;
    private long refreshStartTime = 0;
    private final Handler refreshHandler = new Handler(Looper.getMainLooper());
    private final Runnable stopRefresh = new Runnable() {
        @Override
        public void run() {
            if (refreshSpinner != null) {
                refreshSpinner.stop();
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        refreshSpinner = new RefreshSpinner(this);
        City city = Prefs.getCity(this);
        if (city == null) {
            startActivity(new Intent(this, CityActivity.class).putExtra(CityActivity.EXTRA_FIRST_RUN, true));
            finish();
            return;
        }
        cityId = city.id;
        cityName = city.name;

        setContentView(R.layout.activity_main);
        bar = getActionBar();
        bar.setDisplayShowTitleEnabled(false);
        bar.setDisplayShowHomeEnabled(false);
        bar.setDisplayShowCustomEnabled(true);
        bar.setCustomView(R.layout.actionbar_title);
        titleView = (TextView) bar.getCustomView().findViewById(R.id.title);
        updateTitle();
        titleView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, CityActivity.class));
            }
        });

        pager = (SwipePager) findViewById(R.id.pager);
        pager.setOnPageChangeListener(new SwipePager.OnPageChangeListener() {
            @Override
            public void onPageSelected(int position) {
                onPageChanged(position);
            }

            @Override
            public void onPageScrolled(int nearestPage) {
                // 拖动/松手后的惯性滚动过半就切换 ActionBar 标签（页面停稳后再通知页面刷新）
                if (bar != null && bar.getSelectedNavigationIndex() != nearestPage) {
                    suppressTabCallback = true;
                    bar.setSelectedNavigationItem(nearestPage);
                    suppressTabCallback = false;
                }
            }
        });

        // 3 个 Tab 页一次性加到各自的页面容器里（横向分页要跟手拖动，页面必须都在）
        FragmentTransaction ft = getFragmentManager().beginTransaction();
        for (int i = 0; i < TAB_TAGS.length; i++) {
            if (getFragmentManager().findFragmentByTag(TAB_TAGS[i]) == null) {
                ft.add(PAGE_IDS[i], newFragment(i), TAB_TAGS[i]);
            }
        }
        ft.commit();

        bar.setNavigationMode(ActionBar.NAVIGATION_MODE_TABS);
        for (int i = 0; i < TAB_TITLES.length; i++) {
            ActionBar.Tab tab = bar.newTab().setText(TAB_TITLES[i]).setTabListener(this);
            bar.addTab(tab, false);
        }
        suppressTabCallback = true;
        bar.setSelectedNavigationItem(0);
        suppressTabCallback = false;
        pager.setCurrentPage(0, false);
    }

    private void updateTitle() {
        if (titleView != null) {
            titleView.setText(cityName + " ▾");
        }
    }

    private Fragment newFragment(int position) {
        switch (position) {
            case 0:
                return new FavoriteFragment();
            case 1:
                return new RecentFragment();
            case 2:
            default:
                return new NearbyFragment();
        }
    }

    /** 分页器停稳到某一页（滑动结束或 Tab 平滑滚动结束）后：切换 ActionBar 选中态并通知两个页面。 */
    private void onPageChanged(int pos) {
        if (pos == currentTab) {
            return;
        }
        int old = currentTab;
        currentTab = pos;
        Fragment oldF = getFragmentManager().findFragmentByTag(TAB_TAGS[old]);
        if (oldF instanceof Refreshable) {
            ((Refreshable) oldF).onHidden();
        }
        Fragment newF = getFragmentManager().findFragmentByTag(TAB_TAGS[pos]);
        if (newF instanceof Refreshable) {
            ((Refreshable) newF).onShown();
        }
        if (bar != null && bar.getSelectedNavigationIndex() != pos) {
            suppressTabCallback = true;
            bar.setSelectedNavigationItem(pos);
            suppressTabCallback = false;
        }
    }

    // ------------------------------------------------------------------ ActionBar Tabs

    @Override
    public void onTabSelected(ActionBar.Tab tab, FragmentTransaction ft) {
        if (suppressTabCallback) {
            return;
        }
        // 点 Tab：让分页器平滑滚到对应页，停稳后走 onPageChanged
        pager.setCurrentPage(tab.getPosition(), true);
    }

    @Override
    public void onTabUnselected(ActionBar.Tab tab, FragmentTransaction ft) {
    }

    @Override
    public void onTabReselected(ActionBar.Tab tab, FragmentTransaction ft) {
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (isRecreatingForTheme()) {
            return;
        }
        City city = Prefs.getCity(this);
        if (city == null) {
            // 城市数据被清掉的情况，重新走城市选择
            startActivity(new Intent(this, CityActivity.class).putExtra(CityActivity.EXTRA_FIRST_RUN, true));
            finish();
            return;
        }
        if (!city.id.equals(cityId)) {
            cityId = city.id;
            cityName = city.name;
            updateTitle();
        }
        Fragment f = getFragmentManager().findFragmentByTag(TAB_TAGS[currentTab]);
        if (f instanceof Refreshable) {
            ((Refreshable) f).onShown();
        }
    }

    // ------------------------------------------------------------------ 菜单

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(0, MENU_SEARCH, 0, R.string.menu_search)
                .setIcon(android.R.drawable.ic_menu_search)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        MenuItem refreshItem = menu.add(0, MENU_REFRESH, 1, R.string.menu_refresh);
        refreshItem.setIcon(android.R.drawable.ic_popup_sync).setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        refreshSpinner.attach(refreshItem);
        // 自己弹"更多"菜单，不用系统溢出弹窗（浅色主题下部分机型溢出菜单文字会变白看不清）
        menu.add(0, MENU_MORE, 2, "更多")
                .setIcon(android.R.drawable.ic_menu_more)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        switch (item.getItemId()) {
            case MENU_SEARCH:
                startActivity(new Intent(this, SearchActivity.class));
                return true;
            case MENU_REFRESH: {
                // 按实际刷新完成来停转圈（本地数据也走 done，由最小转圈时长保证看得见）
                refreshSpinner.start();
                refreshStartTime = SystemClock.uptimeMillis();
                final int myToken = ++refreshToken;
                final Runnable done = new Runnable() {
                    @Override
                    public void run() {
                        stopRefreshWithMinDelay(myToken);
                    }
                };
                Fragment f = getFragmentManager().findFragmentByTag(TAB_TAGS[currentTab]);
                if (f instanceof Refreshable) {
                    ((Refreshable) f).onRefreshRequested(done);
                } else {
                    done.run();
                }
                return true;
            }
            case MENU_MORE:
                showMoreMenu();
                return true;
            default:
                return super.onOptionsItemSelected(item);
        }
    }

    @Override
    protected void onDestroy() {
        refreshHandler.removeCallbacks(stopRefresh);
        if (refreshSpinner != null) {
            refreshSpinner.destroy();
        }
        super.onDestroy();
    }

    /** 刷新完成：至少转 400ms 再停，避免本地数据瞬间刷完看不到反馈。 */
    private void stopRefreshWithMinDelay(int token) {
        if (token != refreshToken) {
            return;
        }
        long elapsed = SystemClock.uptimeMillis() - refreshStartTime;
        long min = 400;
        refreshHandler.removeCallbacks(stopRefresh);
        if (elapsed >= min) {
            refreshSpinner.stop();
        } else {
            refreshHandler.postDelayed(stopRefresh, min - elapsed);
        }
    }

    private void showMoreMenu() {
        final String[] items = new String[]{getString(R.string.menu_settings), getString(R.string.menu_about)};
        new AlertDialog.Builder(this)
                .setTitle("更多")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) {
                            startActivity(new Intent(MainActivity.this, SettingsActivity.class));
                        } else {
                            showAboutDialog();
                        }
                    }
                })
                .show();
    }

    private void showAboutDialog() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.menu_about)
                .setMessage("车辆信息 v0.12.1 by NokiaX\n数据来源：车来了网页接口\n城市与实时数据以接口实际返回为准\n仅供个人学习使用\n构建日期：2026-12-26 23:48")
                .setPositiveButton(R.string.confirm, null)
                .show();
    }
}
