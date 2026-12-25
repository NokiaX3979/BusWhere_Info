package dev.nx.businfo.ui;

import android.Manifest;
import android.app.ActionBar;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.RadioGroup;
import android.widget.SeekBar;
import android.widget.TextView;

import dev.nx.businfo.R;
import dev.nx.businfo.core.BusPedia;
import dev.nx.businfo.core.Perm;
import dev.nx.businfo.core.Ui;
import dev.nx.businfo.store.Prefs;

/**
 * 设置页：主题（深色全黑 / 浅色）、使用位置（默认关）、自动刷新车辆信息（默认开 + 15 秒，滑块 1~120 秒）、
 * 巴士派迪地区数据（内置一份，只能手动点按钮从 GitHub 更新，更新后整体覆盖当前表）。
 * 即改即存，没有保存按钮。
 */
public class SettingsActivity extends BaseActivity {

    private RadioGroup rgTheme;
    private CheckBox cbLocation;
    private CheckBox cbAuto;
    private TextView tvSeconds;
    private SeekBar seek;
    private TextView tvBpStatus;
    private Button btnBpUpdate;
    private boolean suppress = false;
    private boolean bpUpdating = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        boolean dark = Prefs.isDarkTheme(this);
        setContentView(R.layout.activity_settings);
        ActionBar bar = getActionBar();
        if (bar != null) {
            bar.setDisplayHomeAsUpEnabled(true);
            bar.setTitle(R.string.settings_title);
        }
        rgTheme = (RadioGroup) findViewById(R.id.rg_theme);
        cbLocation = (CheckBox) findViewById(R.id.cb_location);
        cbAuto = (CheckBox) findViewById(R.id.cb_auto);
        tvSeconds = (TextView) findViewById(R.id.tv_seconds);
        seek = (SeekBar) findViewById(R.id.seek);
        tvBpStatus = (TextView) findViewById(R.id.tv_bp_status);
        btnBpUpdate = (Button) findViewById(R.id.btn_bp_update);

        boolean useLocation = Prefs.isUseLocation(this);
        boolean autoRefresh = Prefs.isAutoRefresh(this);
        int seconds = Prefs.getRefreshSeconds(this);

        suppress = true;
        rgTheme.check(dark ? R.id.rb_dark : R.id.rb_light);
        cbLocation.setChecked(useLocation);
        cbAuto.setChecked(autoRefresh);
        suppress = false;

        rgTheme.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup group, int checkedId) {
                if (suppress) {
                    return;
                }
                boolean dark = checkedId == R.id.rb_dark;
                if (dark != Prefs.isDarkTheme(SettingsActivity.this)) {
                    Prefs.setDarkTheme(SettingsActivity.this, dark);
                    // 整个设置页按新主题重建；回到首页后 MainActivity 在 onResume 里发现主题变了也会重建
                    recreate();
                }
            }
        });

        seek.setMax(119);
        seek.setProgress(seconds - 1);
        tvSeconds.setText(getString(R.string.settings_second_value, seconds));
        applyAutoUi(autoRefresh);

        cbLocation.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                if (suppress) {
                    return;
                }
                if (isChecked) {
                    Prefs.setUseLocation(SettingsActivity.this, true);
                    if (Perm.needRuntimeRequest() && !Perm.hasLocation(SettingsActivity.this)) {
                        requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION}, Perm.REQ_LOCATION);
                    }
                } else {
                    Prefs.setUseLocation(SettingsActivity.this, false);
                }
            }
        });

        cbAuto.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                if (suppress) {
                    return;
                }
                Prefs.setAutoRefresh(SettingsActivity.this, isChecked);
                applyAutoUi(isChecked);
            }
        });

        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int sec = progress + 1;
                tvSeconds.setText(getString(R.string.settings_second_value, sec));
                if (fromUser) {
                    Prefs.setRefreshSeconds(SettingsActivity.this, sec);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });

        updateBpStatus();
        btnBpUpdate.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onBpUpdateClick();
            }
        });
    }

    // ------------------------------------------------------------------ 巴士派迪地区数据

    private void updateBpStatus() {
        BusPedia.Info info = BusPedia.getInfo(this);
        if (info.count <= 0) {
            tvBpStatus.setText("暂无地区数据");
            return;
        }
        // 内置表没有拉取时间，“更新于”就显示内置数据的日期；手动更新后显示拉取时间
        String updatedAt = info.fromRemote ? BusPedia.formatTime(info.fetchedAt) : info.updated;
        tvBpStatus.setText(getString(R.string.settings_buspedia_status, updatedAt, info.updated, info.count));
    }

    /** 手动更新：拉 GitHub 上的 regions.json，校验通过后整体覆盖当前表；失败保留旧表并提示。 */
    private void onBpUpdateClick() {
        if (bpUpdating) {
            return;
        }
        bpUpdating = true;
        btnBpUpdate.setEnabled(false);
        btnBpUpdate.setText(R.string.settings_buspedia_updating);
        final Context app = getApplicationContext();
        Ui.IO.execute(new Runnable() {
            @Override
            public void run() {
                BusPedia.Info info = null;
                String err = null;
                try {
                    info = BusPedia.update(app);
                } catch (Throwable t) {
                    err = Ui.errorText(t);
                }
                final BusPedia.Info fInfo = info;
                final String fErr = err;
                Ui.runOnUi(new Runnable() {
                    @Override
                    public void run() {
                        bpUpdating = false;
                        if (isFinishing()) {
                            return;
                        }
                        btnBpUpdate.setEnabled(true);
                        btnBpUpdate.setText(R.string.settings_buspedia_update);
                        if (fInfo != null) {
                            Ui.toast(SettingsActivity.this, getString(R.string.buspedia_updated, fInfo.count, fInfo.updated));
                        } else {
                            Ui.toast(SettingsActivity.this, fErr);
                        }
                        updateBpStatus();
                    }
                });
            }
        });
    }

    private void applyAutoUi(boolean enabled) {
        seek.setEnabled(enabled);
        tvSeconds.setTextColor(Ui.themeColor(this, enabled ? R.attr.appBlue : R.attr.appTextHint));
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        if (requestCode != Perm.REQ_LOCATION) {
            return;
        }
        boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        if (!granted) {
            suppress = true;
            cbLocation.setChecked(false);
            suppress = false;
            Prefs.setUseLocation(this, false);
            Ui.toast(this, getString(R.string.permission_denied_location));
        }
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }
}
