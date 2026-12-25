package dev.nx.businfo.ui;

import android.app.Activity;
import android.os.Bundle;

import dev.nx.businfo.R;
import dev.nx.businfo.store.Prefs;

/**
 * 所有页面的基类：统一按设置应用主题（深色全黑 / 浅色），
 * 并在 onResume 发现主题被改过时重建页面（子类用 isRecreatingForTheme() 判断后直接 return）。
 */
public abstract class BaseActivity extends Activity {

    private boolean appliedDark;
    private boolean recreatingForTheme = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        appliedDark = Prefs.isDarkTheme(this);
        recreatingForTheme = false;
        setTheme(appliedDark ? R.style.AppTheme : R.style.AppThemeLight);
        super.onCreate(savedInstanceState);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (appliedDark != Prefs.isDarkTheme(this)) {
            recreatingForTheme = true;
            recreate();
        }
    }

    /** 主题变化触发 recreate 时为 true，子类 onResume 里据此跳过本次刷新。 */
    protected boolean isRecreatingForTheme() {
        return recreatingForTheme;
    }
}
