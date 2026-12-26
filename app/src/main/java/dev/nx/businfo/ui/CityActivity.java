package dev.nx.businfo.ui;

import android.Manifest;
import android.app.ActionBar;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import dev.nx.businfo.R;
import dev.nx.businfo.api.ChelaileApi;
import dev.nx.businfo.core.Locator;
import dev.nx.businfo.core.Perm;
import dev.nx.businfo.core.Ui;
import dev.nx.businfo.model.Models.City;
import dev.nx.businfo.store.Prefs;

/**
 * 城市选择：首次安装/清数据时作为启动页必弹；平时是"切换城市"。
 * 顶部"使用位置"默认关，点开后走权限分支，定位成功显示"定位到：北京 [使用]"，点一下才切换。
 */
public class CityActivity extends BaseActivity {

    public static final String EXTRA_FIRST_RUN = "first_run";

    private boolean firstRun;
    private CheckBox cbLocation;
    private TextView locResult;
    private Button btnUse;
    private EditText filter;
    private ListView list;
    private boolean suppressSwitch = false;

    private final List<City> all = new ArrayList<City>();
    private final List<Object> shown = new ArrayList<Object>();
    private BaseAdapter adapter;

    private LinearLayout letterIndex;
    private final List<Character> letters = new ArrayList<Character>();
    private final Map<Character, Integer> letterPos = new LinkedHashMap<Character, Integer>();
    private char selectedLetter = 0;

    private City gpsCity;
    private boolean locating = false;
    private boolean citiesLoading = false;
    private String citiesError = null;
    private int seq = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        firstRun = getIntent().getBooleanExtra(EXTRA_FIRST_RUN, false);
        setContentView(R.layout.activity_city);
        ActionBar bar = getActionBar();
        if (bar != null) {
            bar.setDisplayHomeAsUpEnabled(!firstRun);
            bar.setTitle(firstRun ? R.string.city_select_title : R.string.city_switch_title);
        }
        cbLocation = (CheckBox) findViewById(R.id.cb_location);
        locResult = (TextView) findViewById(R.id.loc_result);
        btnUse = (Button) findViewById(R.id.btn_use);
        filter = (EditText) findViewById(R.id.filter);
        list = (ListView) findViewById(R.id.list);
        letterIndex = (LinearLayout) findViewById(R.id.letter_index);
        letterIndex.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (letters.isEmpty()) {
                    return false;
                }
                int action = event.getAction();
                if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
                    int h = letterIndex.getHeight();
                    if (h <= 0) {
                        return true;
                    }
                    int idx = (int) (event.getY() * letters.size() / h);
                    if (idx < 0) {
                        idx = 0;
                    }
                    if (idx >= letters.size()) {
                        idx = letters.size() - 1;
                    }
                    char ch = letters.get(idx);
                    if (ch != selectedLetter || action == MotionEvent.ACTION_DOWN) {
                        selectedLetter = ch;
                        Integer pos = letterPos.get(ch);
                        if (pos != null) {
                            list.setSelection(pos);
                        }
                        updateLetterColors();
                    }
                    return true;
                }
                return true;
            }
        });

        adapter = new BaseAdapter() {
            @Override
            public int getCount() {
                return shown.size();
            }

            @Override
            public Object getItem(int position) {
                return shown.get(position);
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public int getViewTypeCount() {
                return 2;
            }

            @Override
            public int getItemViewType(int position) {
                return shown.get(position) instanceof City ? 1 : 0;
            }

            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                Object item = shown.get(position);
                if (item instanceof City) {
                    View v = convertView;
                    if (v == null) {
                        v = LayoutInflater.from(CityActivity.this).inflate(R.layout.item_city, parent, false);
                    }
                    ((TextView) v.findViewById(R.id.name)).setText(((City) item).name);
                    return v;
                }
                View v = convertView;
                if (v == null) {
                    v = LayoutInflater.from(CityActivity.this).inflate(R.layout.item_city_header, parent, false);
                }
                ((TextView) v.findViewById(R.id.header)).setText(String.valueOf(item));
                return v;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                Object item = shown.get(position);
                if (item instanceof City) {
                    selectCity((City) item);
                } else if (citiesError != null && all.isEmpty()) {
                    loadCities(null, null);
                }
            }
        });

        filter.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                rebuild();
            }
        });

        cbLocation.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                if (suppressSwitch) {
                    return;
                }
                Prefs.setUseLocation(CityActivity.this, isChecked);
                if (isChecked) {
                    startLocateFlow();
                } else {
                    locating = false;
                    gpsCity = null;
                    updateLocateUi();
                }
            }
        });
        btnUse.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (gpsCity != null && gpsCity.support) {
                    selectCity(gpsCity);
                }
            }
        });

        boolean useLocation = Prefs.isUseLocation(this);
        suppressSwitch = true;
        cbLocation.setChecked(useLocation);
        suppressSwitch = false;
        updateLocateUi();

        loadCities(null, null);
        if (useLocation) {
            startLocateFlow();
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

    @Override
    protected void onDestroy() {
        seq++;
        super.onDestroy();
    }

    // ------------------------------------------------------------------ 城市列表

    /** 拉城市列表；lat/lng 非空表示"定位后重载"（用返回里的 isGpsCity 标出定位城市）。 */
    private void loadCities(final Double lat, final Double lng) {
        final boolean forLocate = lat != null && lng != null;
        final int mySeq = ++seq;
        if (!forLocate && all.isEmpty()) {
            citiesLoading = true;
            citiesError = null;
            rebuild();
        }
        Ui.IO.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final List<City> res = ChelaileApi.get().fetchCities(lat, lng);
                    Ui.runOnUi(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing() || mySeq != seq) {
                                return;
                            }
                            applyCities(res, forLocate);
                        }
                    });
                } catch (Throwable t) {
                    final String msg = Ui.errorText(t);
                    Ui.runOnUi(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing() || mySeq != seq) {
                                return;
                            }
                            citiesLoading = false;
                            if (forLocate) {
                                locating = false;
                                gpsCity = null;
                                updateLocateUi();
                            }
                            if (all.isEmpty()) {
                                citiesError = msg;
                            }
                            rebuild();
                        }
                    });
                }
            }
        });
    }

    private void applyCities(List<City> res, boolean forLocate) {
        citiesLoading = false;
        citiesError = null;
        all.clear();
        City located = null;
        for (City c : res) {
            if (c.gps) {
                located = c;
            }
            if (c.support) {
                all.add(c);
            }
        }
        Collections.sort(all, new Comparator<City>() {
            @Override
            public int compare(City a, City b) {
                String pa = a.pinyin == null ? "" : a.pinyin;
                String pb = b.pinyin == null ? "" : b.pinyin;
                return pa.compareToIgnoreCase(pb);
            }
        });
        if (forLocate) {
            locating = false;
            gpsCity = located;
            updateLocateUi();
        }
        rebuild();
    }

    private void rebuild() {
        if (adapter == null) {
            return;
        }
        shown.clear();
        letters.clear();
        letterPos.clear();
        selectedLetter = 0;
        String q = filter.getText().toString().trim().toLowerCase();
        if (all.isEmpty()) {
            if (citiesLoading) {
                shown.add(getString(R.string.city_loading));
            } else if (citiesError != null) {
                shown.add(getString(R.string.city_load_failed));
            } else {
                shown.add(getString(R.string.city_none));
            }
        } else if (q.length() == 0) {
            // 历史城市（最近使用的 5 条，最新在前；只显示当前城市列表里还存在的）
            List<City> history = new ArrayList<City>();
            for (City h : Prefs.getCityHistory(this)) {
                for (City c : all) {
                    if (c.id.equals(h.id)) {
                        history.add(c);
                        break;
                    }
                }
                if (history.size() >= Prefs.MAX_CITY_HISTORY) {
                    break;
                }
            }
            if (!history.isEmpty()) {
                shown.add(getString(R.string.city_history));
                shown.addAll(history);
            }
            List<City> hot = new ArrayList<City>();
            for (City c : all) {
                if (c.hot) {
                    hot.add(c);
                }
            }
            if (!hot.isEmpty()) {
                shown.add(getString(R.string.city_hot));
                shown.addAll(hot);
            }
            shown.add(getString(R.string.city_all));
            // 全部城市按拼音首字母分组：每个字母前加一条分组头（和"热门城市/全部城市"同样的样式），右侧索引跳到分组头
            char lastLetter = 0;
            for (City c : all) {
                char ch = letterOf(c.pinyin);
                if (ch != lastLetter) {
                    letterPos.put(ch, shown.size());
                    letters.add(ch);
                    shown.add(String.valueOf(ch));
                    lastLetter = ch;
                }
                shown.add(c);
            }
        } else {
            for (City c : all) {
                String name = c.name == null ? "" : c.name;
                String py = c.pinyin == null ? "" : c.pinyin.toLowerCase();
                if (name.contains(q) || py.contains(q)) {
                    shown.add(c);
                }
            }
            if (shown.isEmpty()) {
                shown.add(getString(R.string.city_none));
            }
        }
        adapter.notifyDataSetChanged();
        bindLetterIndex();
    }

    private static char letterOf(String pinyin) {
        if (pinyin == null || pinyin.isEmpty()) {
            return '#';
        }
        char ch = Character.toUpperCase(pinyin.charAt(0));
        return (ch >= 'A' && ch <= 'Z') ? ch : '#';
    }

    /** 右侧字母索引：只在未过滤（历史/热门/全部）时显示，高度按可用空间均分；点击跳到对应字母分组头。 */
    private void bindLetterIndex() {
        letterIndex.removeAllViews();
        if (letters.isEmpty()) {
            letterIndex.setVisibility(View.GONE);
            return;
        }
        letterIndex.setVisibility(View.VISIBLE);
        int blue = Ui.themeColor(this, R.attr.appBlue);
        int secondary = Ui.themeColor(this, R.attr.appTextSecondary);
        for (int i = 0; i < letters.size(); i++) {
            char ch = letters.get(i);
            TextView tv = new TextView(this);
            tv.setText(String.valueOf(ch));
            tv.setTextSize(10);
            tv.setGravity(Gravity.CENTER);
            tv.setTextColor(ch == selectedLetter ? blue : secondary);
            tv.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
            letterIndex.addView(tv);
        }
    }

    private void updateLetterColors() {
        int blue = Ui.themeColor(this, R.attr.appBlue);
        int secondary = Ui.themeColor(this, R.attr.appTextSecondary);
        for (int i = 0; i < letterIndex.getChildCount() && i < letters.size(); i++) {
            View child = letterIndex.getChildAt(i);
            if (child instanceof TextView) {
                ((TextView) child).setTextColor(letters.get(i) == selectedLetter ? blue : secondary);
            }
        }
    }

    private void selectCity(City c) {
        if (!c.support) {
            return;
        }
        Prefs.setCity(this, c.id, c.name);
        Prefs.addCityHistory(this, c.id, c.name);
        if (firstRun) {
            startActivity(new Intent(this, MainActivity.class));
        }
        finish();
    }

    // ------------------------------------------------------------------ 定位

    private void startLocateFlow() {
        if (!Prefs.isUseLocation(this)) {
            locating = false;
            updateLocateUi();
            return;
        }
        locating = true;
        gpsCity = null;
        updateLocateUi();
        if (Perm.needRuntimeRequest() && !Perm.hasLocation(this)) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION}, Perm.REQ_LOCATION);
            return;
        }
        doLocate();
    }

    private void doLocate() {
        locating = true;
        gpsCity = null;
        updateLocateUi();
        Locator.locate(this, new Locator.Callback() {
            @Override
            public void onLocation(double lat, double lng) {
                if (isFinishing()) {
                    return;
                }
                // 带经纬度重新拉一次城市列表，返回里 isGpsCity=1 的那条就是定位城市
                loadCities(lat, lng);
            }

            @Override
            public void onFail(String message) {
                if (isFinishing()) {
                    return;
                }
                locating = false;
                gpsCity = null;
                updateLocateUi();
            }
        });
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        if (requestCode != Perm.REQ_LOCATION) {
            return;
        }
        boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        if (granted) {
            doLocate();
        } else {
            suppressSwitch = true;
            cbLocation.setChecked(false);
            suppressSwitch = false;
            Prefs.setUseLocation(this, false);
            locating = false;
            gpsCity = null;
            updateLocateUi();
            Ui.toast(this, getString(R.string.permission_denied_city));
        }
    }

    private void updateLocateUi() {
        if (locResult == null) {
            return;
        }
        if (!Prefs.isUseLocation(this)) {
            locResult.setText(R.string.city_location_off);
            btnUse.setVisibility(View.GONE);
            return;
        }
        if (locating) {
            locResult.setText(R.string.city_locating);
            btnUse.setVisibility(View.GONE);
            return;
        }
        if (gpsCity != null && gpsCity.support) {
            locResult.setText(getString(R.string.city_located, gpsCity.name));
            btnUse.setVisibility(View.VISIBLE);
        } else if (gpsCity != null) {
            locResult.setText(getString(R.string.city_located_unsupported, gpsCity.name));
            btnUse.setVisibility(View.GONE);
        } else {
            locResult.setText(R.string.city_locate_failed);
            btnUse.setVisibility(View.GONE);
        }
    }
}
