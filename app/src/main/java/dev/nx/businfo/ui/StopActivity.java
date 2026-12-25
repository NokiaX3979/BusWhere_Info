package dev.nx.businfo.ui;

import android.app.ActionBar;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import dev.nx.businfo.R;
import dev.nx.businfo.api.ChelaileApi;
import dev.nx.businfo.core.ArrivalFormatter;
import dev.nx.businfo.core.Poller;
import dev.nx.businfo.core.Ui;
import dev.nx.businfo.model.Models.City;
import dev.nx.businfo.model.Models.StopLine;
import dev.nx.businfo.store.Prefs;
import dev.nx.businfo.ui.view.RefreshSpinner;

/** 站点详情：经过线路列表（每条线路的到站摘要来自 stnStates），点线路进线路详情。 */
public class StopActivity extends BaseActivity {

    public static final String EXTRA_SID = "sId";
    public static final String EXTRA_SN = "sn";

    private static final int MENU_REFRESH = 1;

    public static Intent intent(Context c, String sId, String sn) {
        Intent i = new Intent(c, StopActivity.class);
        i.putExtra(EXTRA_SID, sId);
        i.putExtra(EXTRA_SN, sn);
        return i;
    }

    private String cityId;
    private String sId;
    private String sn;
    private TextView status;
    private TextView empty;
    private ListView list;
    private final List<StopLine> data = new ArrayList<StopLine>();
    private BaseAdapter adapter;

    private final Poller poller = Poller.create(new Poller.Task() {
        @Override
        public void run() {
            if (resumed) {
                load();
            }
        }
    });
    private int seq = 0;
    private boolean resumed = false;
    private boolean loading = false;
    private int failCount = 0;
    private long lastLoadTime = 0;
    private boolean statusRetryable = false;
    private RefreshSpinner refreshSpinner;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        refreshSpinner = new RefreshSpinner(this);
        City city = Prefs.getCity(this);
        if (city == null) {
            finish();
            return;
        }
        cityId = city.id;
        sId = getIntent().getStringExtra(EXTRA_SID);
        sn = getIntent().getStringExtra(EXTRA_SN);
        if (sId == null || sId.isEmpty()) {
            finish();
            return;
        }
        setContentView(R.layout.activity_stop);
        ActionBar bar = getActionBar();
        if (bar != null) {
            bar.setDisplayHomeAsUpEnabled(true);
            bar.setTitle(sn == null ? "" : sn);
        }
        status = (TextView) findViewById(R.id.status);
        empty = (TextView) findViewById(R.id.empty);
        list = (ListView) findViewById(R.id.list);
        status.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (statusRetryable) {
                    load();
                }
            }
        });

        adapter = new BaseAdapter() {
            @Override
            public int getCount() {
                return data.size();
            }

            @Override
            public Object getItem(int position) {
                return data.get(position);
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                View v = convertView;
                if (v == null) {
                    v = LayoutInflater.from(StopActivity.this).inflate(R.layout.item_stop_line, parent, false);
                }
                StopLine l = data.get(position);
                ((TextView) v.findViewById(R.id.name)).setText(l.name);
                TextView dest = (TextView) v.findViewById(R.id.dest);
                String d = (l.endSn == null || l.endSn.isEmpty()) ? "" : "开往 " + l.endSn;
                dest.setText(d);
                dest.setVisibility(d.isEmpty() ? View.GONE : View.VISIBLE);
                ((TextView) v.findViewById(R.id.arrival)).setText(ArrivalFormatter.forStopLine(l));
                return v;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                StopLine l = data.get(position);
                startActivity(LineActivity.intent(StopActivity.this, l.lineId, l.name, l.startSn, l.endSn,
                        l.targetStationSn, l.nextStationSn, l.targetOrder));
            }
        });
        adapter.notifyDataSetChanged();
        empty.setVisibility(data.isEmpty() && !loading ? View.VISIBLE : View.GONE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (isRecreatingForTheme()) {
            return;
        }
        resumed = true;
        if (Poller.shouldLoadNow(this, lastLoadTime, !data.isEmpty())) {
            load();
        } else {
            schedulePoll();
        }
    }

    @Override
    protected void onPause() {
        resumed = false;
        poller.stop();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        seq++;
        poller.stop();
        if (refreshSpinner != null) {
            refreshSpinner.destroy();
        }
        super.onDestroy();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        MenuItem refreshItem = menu.add(0, MENU_REFRESH, 0, R.string.menu_refresh);
        refreshItem.setIcon(android.R.drawable.ic_popup_sync).setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        refreshSpinner.attach(refreshItem);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        switch (item.getItemId()) {
            case android.R.id.home:
                finish();
                return true;
            case MENU_REFRESH:
                refreshSpinner.start();
                load();
                return true;
            default:
                return super.onOptionsItemSelected(item);
        }
    }

    private void load() {
        if (loading || isFinishing()) {
            if (isFinishing()) {
                refreshSpinner.stop();
            }
            return;
        }
        loading = true;
        final int mySeq = ++seq;
        if (data.isEmpty()) {
            setStatus(getString(R.string.loading), false);
            empty.setVisibility(View.GONE);
            list.setVisibility(View.GONE);
        }
        final String cid = cityId;
        final String sid = sId;
        Ui.IO.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final List<StopLine> res = ChelaileApi.get().getStopDetail(cid, sid);
                    Ui.runOnUi(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing() || mySeq != seq) {
                                return;
                            }
                            loading = false;
                            refreshSpinner.stop();
                            failCount = 0;
                            lastLoadTime = System.currentTimeMillis();
                            data.clear();
                            data.addAll(res);
                            adapter.notifyDataSetChanged();
                            status.setVisibility(View.GONE);
                            statusRetryable = false;
                            empty.setVisibility(data.isEmpty() ? View.VISIBLE : View.GONE);
                            list.setVisibility(data.isEmpty() ? View.GONE : View.VISIBLE);
                            Prefs.addRecent(StopActivity.this, Prefs.KIND_STATION, cityId, sId, sn == null ? "" : sn, "");
                            schedulePoll();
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
                            loading = false;
                            refreshSpinner.stop();
                            failCount++;
                            setStatus(msg + "，点此重试", true);
                            if (data.isEmpty()) {
                                empty.setVisibility(View.GONE);
                                list.setVisibility(View.GONE);
                            }
                            schedulePoll();
                        }
                    });
                }
            }
        });
    }

    /** 顶部状态行：加载中 / 失败可点重试。 */
    private void setStatus(String text, boolean retryable) {
        status.setText(text);
        status.setVisibility(View.VISIBLE);
        statusRetryable = retryable;
    }

    private void schedulePoll() {
        poller.schedule(this, resumed && !isFinishing(), failCount);
    }
}
