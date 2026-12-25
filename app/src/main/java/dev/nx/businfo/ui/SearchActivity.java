package dev.nx.businfo.ui;

import android.app.ActionBar;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import dev.nx.businfo.R;
import dev.nx.businfo.api.ChelaileApi;
import dev.nx.businfo.core.Ui;
import dev.nx.businfo.model.Models.City;
import dev.nx.businfo.model.Models.Line;
import dev.nx.businfo.model.Models.SearchHistoryItem;
import dev.nx.businfo.model.Models.SearchResult;
import dev.nx.businfo.model.Models.Station;
import dev.nx.businfo.store.Prefs;

/**
 * 搜索线路/站点。输入框为空时显示当前城市的搜索历史。
 * 历史规则与网页端一致：只有用户点了搜索结果（线路 / 站点）才记一条（不是每输入一次就记），
 * 点历史条目直接打开该线路/站点详情（并把该条移到最前）；每条右侧"✕"删单条，底部居中"清除搜索记录"清空当前城市。
 */
public class SearchActivity extends BaseActivity {

    private static final int TYPE_HEADER = 0;
    private static final int TYPE_HISTORY = 1;
    private static final int TYPE_LINE = 2;
    private static final int TYPE_STATION = 3;
    private static final int TYPE_CLEAR = 4;
    private static final int TYPE_TIP = 5;

    private static final Object CLEAR_ALL = new Object();

    private static final class Header {
        final String text;

        Header(String text) {
            this.text = text;
        }
    }

    private static final class Tip {
        final String text;

        Tip(String text) {
            this.text = text;
        }
    }

    private EditText input;
    private ListView list;
    private final List<Object> items = new ArrayList<Object>();
    private BaseAdapter adapter;

    private String cityId;
    private String cityName;
    private int seq = 0;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final Runnable debounce = new Runnable() {
        @Override
        public void run() {
            doSearch(input.getText().toString().trim());
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        City city = Prefs.getCity(this);
        if (city == null) {
            finish();
            return;
        }
        cityId = city.id;
        cityName = city.name;
        setContentView(R.layout.activity_search);
        ActionBar bar = getActionBar();
        if (bar != null) {
            bar.setDisplayHomeAsUpEnabled(true);
            bar.setTitle(R.string.menu_search);
        }
        input = (EditText) findViewById(R.id.input);
        list = (ListView) findViewById(R.id.list);
        findViewById(R.id.clear).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                input.setText("");
            }
        });

        adapter = new BaseAdapter() {
            @Override
            public int getCount() {
                return items.size();
            }

            @Override
            public Object getItem(int position) {
                return items.get(position);
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public int getViewTypeCount() {
                return 6;
            }

            @Override
            public int getItemViewType(int position) {
                Object o = items.get(position);
                if (o instanceof Header) {
                    return TYPE_HEADER;
                }
                if (o instanceof SearchHistoryItem) {
                    return TYPE_HISTORY;
                }
                if (o instanceof Line) {
                    return TYPE_LINE;
                }
                if (o instanceof Station) {
                    return TYPE_STATION;
                }
                if (o == CLEAR_ALL) {
                    return TYPE_CLEAR;
                }
                return TYPE_TIP;
            }

            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                Object o = items.get(position);
                int type = getItemViewType(position);
                if (type == TYPE_HEADER) {
                    View v = convertView;
                    if (v == null) {
                        v = LayoutInflater.from(SearchActivity.this).inflate(R.layout.item_search_header, parent, false);
                    }
                    ((TextView) v.findViewById(R.id.header)).setText(((Header) o).text);
                    return v;
                }
                if (type == TYPE_HISTORY) {
                    View v = convertView;
                    if (v == null) {
                        v = LayoutInflater.from(SearchActivity.this).inflate(R.layout.item_search_history, parent, false);
                    }
                    final SearchHistoryItem h = (SearchHistoryItem) o;
                    boolean isLine = Prefs.KIND_LINE.equals(h.kind);
                    ((TextView) v.findViewById(R.id.name)).setText(h.name);
                    TextView sub = (TextView) v.findViewById(R.id.sub);
                    if (isLine && (h.startSn != null && !h.startSn.isEmpty() || h.endSn != null && !h.endSn.isEmpty())) {
                        sub.setText(h.startSn + " → " + h.endSn);
                        sub.setVisibility(View.VISIBLE);
                    } else {
                        sub.setText("站点");
                        sub.setVisibility(View.VISIBLE);
                    }
                    // 整行点击直接打开该线路/站点（在适配器里直接绑点击，避免 ListView 项点击被可点击子 View 干扰）
                    v.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View view) {
                            openHistory(h);
                        }
                    });
                    v.findViewById(R.id.del).setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View view) {
                            Prefs.removeHistory(SearchActivity.this, cityId, h.kind, h.id);
                            showHistory();
                        }
                    });
                    return v;
                }
                if (type == TYPE_LINE) {
                    View v = convertView;
                    if (v == null) {
                        v = LayoutInflater.from(SearchActivity.this).inflate(R.layout.item_search_line, parent, false);
                    }
                    final Line l = (Line) o;
                    ((TextView) v.findViewById(R.id.name)).setText(l.name);
                    ((TextView) v.findViewById(R.id.sub)).setText(l.startSn + " → " + l.endSn);
                    v.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View view) {
                            openLine(l);
                        }
                    });
                    return v;
                }
                if (type == TYPE_STATION) {
                    View v = convertView;
                    if (v == null) {
                        v = LayoutInflater.from(SearchActivity.this).inflate(R.layout.item_search_station, parent, false);
                    }
                    final Station s = (Station) o;
                    ((TextView) v.findViewById(R.id.sn)).setText(s.sn);
                    v.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View view) {
                            openStation(s);
                        }
                    });
                    return v;
                }
                if (type == TYPE_CLEAR) {
                    View v = convertView;
                    if (v == null) {
                        v = LayoutInflater.from(SearchActivity.this).inflate(R.layout.item_search_clear, parent, false);
                    }
                    v.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View view) {
                            clearAllHistory();
                        }
                    });
                    return v;
                }
                View v = convertView;
                if (v == null) {
                    v = LayoutInflater.from(SearchActivity.this).inflate(R.layout.item_search_tip, parent, false);
                }
                ((TextView) v.findViewById(R.id.tip)).setText(((Tip) o).text);
                return v;
            }
        };
        list.setAdapter(adapter);

        input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                boolean enter = event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN;
                if (actionId == EditorInfo.IME_ACTION_SEARCH || enter) {
                    handler.removeCallbacks(debounce);
                    doSearch(input.getText().toString().trim());
                    return true;
                }
                return false;
            }
        });
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                handler.removeCallbacks(debounce);
                String kw = s.toString().trim();
                if (kw.isEmpty()) {
                    seq++;
                    showHistory();
                } else {
                    handler.postDelayed(debounce, 300);
                }
            }
        });

        input.requestFocus();
        showHistory();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (isRecreatingForTheme()) {
            return;
        }
        City city = Prefs.getCity(this);
        if (city != null && (!city.id.equals(cityId) || !city.name.equals(cityName))) {
            cityId = city.id;
            cityName = city.name;
            if (input.getText().toString().trim().isEmpty()) {
                showHistory();
            }
        }
    }

    @Override
    protected void onDestroy() {
        seq++;
        handler.removeCallbacks(debounce);
        super.onDestroy();
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    /** 点搜索结果（线路）：记一条历史再打开（只有点了结果才记历史）。 */
    private void openLine(Line l) {
        Prefs.addHistory(this, cityId, Prefs.KIND_LINE, l.lineId, l.name, l.startSn, l.endSn);
        startActivity(LineActivity.intent(this, l.lineId, l.name, l.startSn, l.endSn, null, null, -1));
    }

    /** 点搜索结果（站点）：记一条历史再打开。 */
    private void openStation(Station s) {
        Prefs.addHistory(this, cityId, Prefs.KIND_STATION, s.sId, s.sn, "", "");
        startActivity(StopActivity.intent(this, s.sId, s.sn));
    }

    private void clearAllHistory() {
        Prefs.clearHistory(this, cityId);
        showHistory();
        Ui.toast(this, getString(R.string.history_cleared));
    }

    /** 打开一条搜索历史（线路 / 站点），并把它移到最前。 */
    private void openHistory(SearchHistoryItem h) {
        Prefs.addHistory(this, cityId, h.kind, h.id, h.name, h.startSn, h.endSn);
        if (Prefs.KIND_LINE.equals(h.kind)) {
            startActivity(LineActivity.intent(this, h.id, h.name, h.startSn, h.endSn, null, null, -1));
        } else {
            startActivity(StopActivity.intent(this, h.id, h.name));
        }
    }

    private void showHistory() {
        items.clear();
        List<SearchHistoryItem> history = Prefs.getHistory(this, cityId);
        if (history.isEmpty()) {
            items.add(new Tip(getString(R.string.no_history)));
        } else {
            items.add(new Header(getString(R.string.search_history_title) + "（" + cityName + "）"));
            items.addAll(history);
            items.add(CLEAR_ALL);
        }
        adapter.notifyDataSetChanged();
    }

    private void doSearch(final String kw) {
        if (kw.isEmpty()) {
            showHistory();
            return;
        }
        final int mySeq = ++seq;
        items.clear();
        items.add(new Tip(getString(R.string.searching)));
        adapter.notifyDataSetChanged();
        final String cid = cityId;
        Ui.IO.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final SearchResult lines = ChelaileApi.get().search(cid, kw, 1);
                    final SearchResult stations = ChelaileApi.get().search(cid, kw, 2);
                    Ui.runOnUi(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing() || mySeq != seq) {
                                return;
                            }
                            items.clear();
                            if (lines.lines.isEmpty() && stations.stations.isEmpty()) {
                                items.add(new Tip(getString(R.string.no_result)));
                            } else {
                                if (!lines.lines.isEmpty()) {
                                    items.add(new Header("线路"));
                                    items.addAll(lines.lines);
                                }
                                if (!stations.stations.isEmpty()) {
                                    items.add(new Header("站点"));
                                    items.addAll(stations.stations);
                                }
                            }
                            adapter.notifyDataSetChanged();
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
                            items.clear();
                            items.add(new Tip(msg + "，请重试"));
                            adapter.notifyDataSetChanged();
                        }
                    });
                }
            }
        });
    }
}
