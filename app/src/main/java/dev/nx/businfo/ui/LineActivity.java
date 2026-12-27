package dev.nx.businfo.ui;

import android.app.ActionBar;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import dev.nx.businfo.R;
import dev.nx.businfo.api.ChelaileApi;
import dev.nx.businfo.core.ArrivalFormatter;
import dev.nx.businfo.core.BusPedia;
import dev.nx.businfo.core.Locator;
import dev.nx.businfo.core.Perm;
import dev.nx.businfo.core.Poller;
import dev.nx.businfo.core.ArrivalFormatter.TopBus;
import dev.nx.businfo.core.Ui;
import dev.nx.businfo.model.Models.BusInfo;
import dev.nx.businfo.model.Models.City;
import dev.nx.businfo.model.Models.FavoriteLine;
import dev.nx.businfo.model.Models.LineDetail;
import dev.nx.businfo.model.Models.RoadPiece;
import dev.nx.businfo.model.Models.StopOnLine;
import dev.nx.businfo.store.Prefs;
import dev.nx.businfo.ui.view.RefreshSpinner;
import dev.nx.businfo.ui.view.StationIndicatorDrawable;

/**
 * 线路详情：
 * - 顶部：起讫站（一级标题）、首末班/票价，下方"我的车站"最近三辆车（车次号 时间-距离,几站）；
 * - 下方站点列表：圆点靠行顶与站名对齐；到站车辆（state==1）挂在站名右侧，在途车辆（state!=1，开往下一站）
 *   放在前一站行底的在途条（公交车图标 + 车次号，最多 3 个 +N，点开看全部）；
 * - 点车次号（顶部三辆 / 该站车辆弹框）弹菜单：巴士派迪搜索 / 复制车次号 / 即将到站时提醒（占位）；
 * - 点站点行把它设为"我的车站"并重新按该站请求到站预测；星标关注、换向、刷新、自动刷新。
 */
public class LineActivity extends BaseActivity {

    public static final String EXTRA_LINE_ID = "lineId";
    public static final String EXTRA_NAME = "name";
    public static final String EXTRA_START = "startSn";
    public static final String EXTRA_END = "endSn";
    public static final String EXTRA_SN = "sn";
    public static final String EXTRA_NSN = "nsn";
    public static final String EXTRA_TARGET_ORDER = "targetOrder";

    private static final int MENU_STAR = 1;
    private static final int MENU_TIMETABLE = 2;
    private static final int MENU_REFRESH = 3;

    public static Intent intent(Context c, String lineId, String name, String startSn, String endSn,
                                String sn, String nsn, int targetOrder) {
        Intent i = new Intent(c, LineActivity.class);
        i.putExtra(EXTRA_LINE_ID, lineId);
        i.putExtra(EXTRA_NAME, name);
        i.putExtra(EXTRA_START, startSn);
        i.putExtra(EXTRA_END, endSn);
        i.putExtra(EXTRA_SN, sn);
        i.putExtra(EXTRA_NSN, nsn);
        i.putExtra(EXTRA_TARGET_ORDER, targetOrder);
        return i;
    }

    private String cityId;
    private String lineId;
    private String lineName;
    private String startSn;
    private String endSn;
    /** 我的车站：站序 / 站名 / 下一站名（-1 表示还没选） */
    private int myOrder = -1;
    private String mySn;
    private String myNsn;
    private String mySid;

    private TextView tvRoute;
    private TextView tvMeta;
    private TextView tvMyStation;
    private Button btnSameStop;
    private LinearLayout myBusContainer;
    private TextView tvStatus;
    private Button btnSwap;
    private ListView list;

    private LineDetail detail;
    private BaseAdapter adapter;
    /** 每行行底"在途条"里的车（state != 1 的车，正开往下一站），按行下标存；没有为 null。 */
    private List<List<BusInfo>> transitBuses;
    /** 每行在途条开往的站名（与 transitBuses 同下标）。 */
    private String[] transitTargets;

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
    private boolean scrolled = false;
    private boolean statusRetryable = false;
    private boolean myLoading = false;
    private boolean blockError = false;

    /** 自动定位最近车站：超过这个直线距离（米）就不自动选，我的车站保持不显示。 */
    private static final double AUTO_LOCATE_RADIUS_M = 2000;
    /** 自动定位单次定位超时（毫秒）。 */
    private static final long AUTO_LOCATE_TIMEOUT_MS = 15000;

    /** 换向后要保留的"我的车站"站名（对向线路站名相同、顺序相反，加载后按站名找回）。 */
    private String pendingMyStationName;
    /** 自动定位状态：作废（手动选站/换向）、已处理过结果、待应用的定位坐标。 */
    private boolean autoLocateCancelled = false;
    private boolean autoLocateConsumed = false;
    private Double pendingLat;
    private Double pendingLng;

    private int colorRowBg;
    private int colorRowHighlight;
    private int colorRowPressed;
    private int colorBlue;
    private int colorTextPrimary;
    private int colorTextSecondary;
    private float density;
    /** 圆点距行顶的固定偏移（14dp），站名与圆点对齐；在途车放在圆点以下的路段区。 */
    private float dotY;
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
        lineId = getIntent().getStringExtra(EXTRA_LINE_ID);
        lineName = getIntent().getStringExtra(EXTRA_NAME);
        startSn = getIntent().getStringExtra(EXTRA_START);
        endSn = getIntent().getStringExtra(EXTRA_END);
        mySn = getIntent().getStringExtra(EXTRA_SN);
        myNsn = getIntent().getStringExtra(EXTRA_NSN);
        myOrder = getIntent().getIntExtra(EXTRA_TARGET_ORDER, -1);
        if (myOrder <= 0) {
            myOrder = -1;
        }
        if (lineId == null || lineId.isEmpty()) {
            finish();
            return;
        }
        density = getResources().getDisplayMetrics().density;
        dotY = 14 * density;
        colorRowBg = Ui.themeColor(this, R.attr.appRowBg);
        colorRowHighlight = Ui.themeColor(this, R.attr.appRowHighlight);
        colorRowPressed = Ui.themeColor(this, R.attr.appRowPressed);
        colorBlue = Ui.themeColor(this, R.attr.appBlue);
        colorTextPrimary = Ui.themeColor(this, R.attr.appTextPrimary);
        colorTextSecondary = Ui.themeColor(this, R.attr.appTextSecondary);

        setContentView(R.layout.activity_line);
        ActionBar bar = getActionBar();
        if (bar != null) {
            bar.setDisplayHomeAsUpEnabled(true);
            bar.setTitle(lineName == null ? "" : lineName);
        }
        tvRoute = (TextView) findViewById(R.id.line_route);
        tvMeta = (TextView) findViewById(R.id.line_meta);
        tvMyStation = (TextView) findViewById(R.id.tv_my_station);
        btnSameStop = (Button) findViewById(R.id.btn_same_stop);
        btnSameStop.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // 同站线路：直接打开该站的站点详情（等价于网页版"同站线路"）
                if (mySid != null && !mySid.isEmpty() && mySn != null && !mySn.isEmpty()) {
                    startActivity(StopActivity.intent(LineActivity.this, mySid, mySn));
                }
            }
        });
        myBusContainer = (LinearLayout) findViewById(R.id.my_bus_container);
        tvStatus = (TextView) findViewById(R.id.line_status);
        btnSwap = (Button) findViewById(R.id.btn_swap);
        list = (ListView) findViewById(R.id.list);

        btnSwap.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                swap();
            }
        });
        tvStatus.setOnClickListener(new View.OnClickListener() {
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
                return detail == null ? 0 : detail.stations.size();
            }

            @Override
            public Object getItem(int position) {
                return detail.stations.get(position);
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                View v = convertView;
                if (v == null) {
                    v = LayoutInflater.from(LineActivity.this).inflate(R.layout.item_station_line, parent, false);
                }
                final int pos = position;
                final StopOnLine s = detail.stations.get(pos);
                final boolean isMine = myOrder > 0 && s.order == myOrder;
                final boolean skipped = s.special != 0;
                Seg top = pos > 0 ? buildSeg(detail, pos - 1) : null;
                Seg bottom = pos < detail.stations.size() - 1 ? buildSeg(detail, pos) : null;
                int dotColor = colorBlue;
                if (skipped) {
                    dotColor = 0xFF999999;
                } else if (bottom != null && bottom.colors.length > 0) {
                    dotColor = bottom.colors[0];
                } else if (top != null && top.colors.length > 0) {
                    dotColor = top.colors[top.colors.length - 1];
                }
                // 背景里画"竖线 + 圆点"：竖线按路段路况着色，"我的车站"整行高亮
                v.setBackgroundDrawable(new StationIndicatorDrawable(
                        density, dotY, pos == 0, pos == detail.stations.size() - 1, isMine,
                        isMine ? colorRowHighlight : colorRowBg, colorRowPressed, colorBlue, isMine ? colorRowHighlight : colorRowBg, dotColor,
                        top == null ? null : top.colors, top == null ? null : top.weights,
                        bottom == null ? null : bottom.colors, bottom == null ? null : bottom.weights));
                TextView nameView = (TextView) v.findViewById(R.id.name);
                nameView.setText(s.sn);
                nameView.setTextColor(skipped ? 0xFF999999 : colorTextPrimary);
                TextView tagView = (TextView) v.findViewById(R.id.tag);
                if (s.tagText != null && !s.tagText.isEmpty()) {
                    tagView.setVisibility(View.VISIBLE);
                    tagView.setText(s.tagText);
                    tagView.setTextColor(parseColor(s.tagColor, 0xFF999999));
                } else {
                    tagView.setVisibility(View.GONE);
                }

                // 到站车辆（state==1，车已在本站）；在途车（state!=1）由 buildTransit 归到"开往下一站"那一行的行底
                final List<BusInfo> atStation = new ArrayList<BusInfo>();
                for (BusInfo b : ArrivalFormatter.busesAtStation(detail, s.order)) {
                    if (b.state == 1) {
                        atStation.add(b);
                    }
                }
                TextView busesView = (TextView) v.findViewById(R.id.buses);
                if (atStation.isEmpty()) {
                    busesView.setVisibility(View.GONE);
                    busesView.setOnClickListener(null);
                } else {
                    busesView.setVisibility(View.VISIBLE);
                    busesView.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_bus, 0, 0, 0);
                    busesView.setText(ArrivalFormatter.stationLicenceSummary(atStation));
                    busesView.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View view) {
                            showBusesDialog("该站车辆 · " + s.sn, atStation);
                        }
                    });
                }
                // 行底在途条：开往下一站、还在路上的车，和到站车辆一样只显示车次号
                final List<BusInfo> transit = transitAt(pos);
                TextView transitView = (TextView) v.findViewById(R.id.transit);
                if (transit == null || transit.isEmpty()) {
                    transitView.setVisibility(View.GONE);
                    transitView.setOnClickListener(null);
                } else {
                    transitView.setVisibility(View.VISIBLE);
                    transitView.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_bus, 0, 0, 0);
                    transitView.setText(ArrivalFormatter.stationLicenceSummary(transit));
                    final String target = transitTargetAt(pos);
                    transitView.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View view) {
                            showBusesDialog(target.isEmpty() ? "在途车辆" : "在途车辆 · 开往 " + target, transit);
                        }
                    });
                }
                v.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        if (skipped) {
                            // 优先显示接口给的说明（fakeDesc，如"该站点车辆暂不停靠，恢复时间未定"）
                            String msg = s.fakeDesc != null && !s.fakeDesc.isEmpty() ? s.fakeDesc
                                    : (s.tagText != null && !s.tagText.isEmpty() ? s.tagText : "该站不停靠");
                            Ui.toast(LineActivity.this, msg);
                            return;
                        }
                        selectMyStation(pos);
                    }
                });
                return v;
            }
        };
        list.setAdapter(adapter);
        updateHeader();
        updateMyStationBlock();

        // 自动定位最近的车站：使用位置开着 + 有权限 + 本次进入没带目标站（从搜索/收藏/最近进入）；
        // 只在进入页面时定位一次（15s 超时），换向不重新定位
        if (savedInstanceState == null && myOrder <= 0 && Prefs.isUseLocation(this) && Perm.hasLocation(this)) {
            startAutoLocate();
        }
    }

    // ------------------------------------------------------------------ 生命周期

    @Override
    protected void onResume() {
        super.onResume();
        if (isRecreatingForTheme()) {
            return;
        }
        resumed = true;
        if (Poller.shouldLoadNow(this, lastLoadTime, detail != null)) {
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

    // ------------------------------------------------------------------ 菜单

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(0, MENU_STAR, 0, "关注").setIcon(android.R.drawable.btn_star_big_off)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        menu.add(0, MENU_TIMETABLE, 1, R.string.timetable_title)
                .setIcon(android.R.drawable.ic_menu_recent_history)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        MenuItem refreshItem = menu.add(0, MENU_REFRESH, 2, R.string.menu_refresh);
        refreshItem.setIcon(android.R.drawable.ic_popup_sync).setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        refreshSpinner.attach(refreshItem);
        return true;
    }

    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        MenuItem star = menu.findItem(MENU_STAR);
        if (star != null) {
            boolean fav = Prefs.isFavorite(this, lineId);
            star.setIcon(fav ? android.R.drawable.btn_star_big_on : android.R.drawable.btn_star_big_off);
            star.setTitle(fav ? "取消关注" : "关注");
        }
        return super.onPrepareOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        switch (item.getItemId()) {
            case android.R.id.home:
                finish();
                return true;
            case MENU_STAR:
                toggleFavorite();
                return true;
            case MENU_TIMETABLE:
                openTimetable();
                return true;
            case MENU_REFRESH:
                blockError = false;
                refreshSpinner.start();
                load();
                return true;
            default:
                return super.onOptionsItemSelected(item);
        }
    }

    // ------------------------------------------------------------------ 关注 / 换向

    /** 发车时间预测（发车时刻表）：只有 depTable == 1 的线路有。 */
    private void openTimetable() {
        if (detail != null && detail.depTable == 0) {
            Ui.toast(this, "该线路暂无发车时间预测");
            return;
        }
        String st = detail != null && detail.startSn != null && !detail.startSn.isEmpty() ? detail.startSn : startSn;
        String en = detail != null && detail.endSn != null && !detail.endSn.isEmpty() ? detail.endSn : endSn;
        String ft = detail != null ? detail.firstTime : "";
        String lt = detail != null ? detail.lastTime : "";
        startActivity(TimetableActivity.intent(this, lineId, lineName, st, en, ft, lt));
    }

    private void toggleFavorite() {
        if (Prefs.isFavorite(this, lineId)) {
            Prefs.removeFavorite(this, lineId);
            Ui.toast(this, getString(R.string.favorite_removed));
        } else {
            String n = lineName;
            String s = startSn;
            String e = endSn;
            if (detail != null) {
                if (n == null || n.isEmpty()) {
                    n = detail.name;
                }
                if (s == null || s.isEmpty()) {
                    s = detail.startSn;
                }
                if (e == null || e.isEmpty()) {
                    e = detail.endSn;
                }
            }
            FavoriteLine f = new FavoriteLine();
            f.cityId = cityId;
            f.lineId = lineId;
            f.name = n == null ? "" : n;
            f.startSn = s == null ? "" : s;
            f.endSn = e == null ? "" : e;
            Prefs.addFavorite(this, f);
            Ui.toast(this, getString(R.string.favorite_added));
        }
        invalidateOptionsMenu();
    }

    private void swap() {
        if (detail == null) {
            return;
        }
        if (detail.otherLineId == null || detail.otherLineId.isEmpty()) {
            Ui.toast(this, "暂无对向线路");
            return;
        }
        lineId = detail.otherLineId;
        lineName = detail.name;
        startSn = detail.otherStartSn;
        endSn = detail.otherEndSn;
        // 换向：对向线路站名相同、顺序相反，记住原来的"我的车站"站名，加载后按站名找回（找不到再清空）；
        // 换向不重新自动定位，还没回来的定位结果也作废
        pendingMyStationName = myOrder > 0 ? mySn : null;
        myOrder = -1;
        mySn = null;
        myNsn = null;
        mySid = null;
        autoLocateCancelled = true;
        pendingLat = null;
        pendingLng = null;
        detail = null;
        scrolled = false;
        failCount = 0;
        blockError = false;
        myLoading = false;
        adapter.notifyDataSetChanged();
        updateHeader();
        updateMyStationBlock();
        load();
        invalidateOptionsMenu();
    }

    /**
     * 换向加载完成后按站名把原来的"我的车站"在新方向里找回（同名且非不停靠站）；
     * 找到就带上新方向的站序/下一站名重新请求并滚动到该站，找不到（单行站等）保持未选。
     */
    private void restoreMyStationAfterSwap(LineDetail d) {
        if (pendingMyStationName == null || pendingMyStationName.isEmpty()) {
            return;
        }
        String name = pendingMyStationName;
        pendingMyStationName = null;
        int pos = -1;
        for (int i = 0; i < d.stations.size(); i++) {
            StopOnLine s = d.stations.get(i);
            if (s.special == 0 && name.equals(s.sn)) {
                pos = i;
                break;
            }
        }
        if (pos < 0) {
            return;
        }
        StopOnLine s = d.stations.get(pos);
        myOrder = s.order;
        mySn = s.sn;
        mySid = s.sId;
        myNsn = (pos + 1 < d.stations.size()) ? d.stations.get(pos + 1).sn : "";
        scrolled = false;
        blockError = false;
        myLoading = true;
        load();
    }

    /** 点站点行：设为"我的车站"，按该站重新请求到站预测。 */
    private void selectMyStation(int pos) {
        if (detail == null || pos < 0 || pos >= detail.stations.size()) {
            return;
        }
        StopOnLine s = detail.stations.get(pos);
        if (myOrder == s.order) {
            return;
        }
        autoLocateConsumed = true;
        myOrder = s.order;
        mySn = s.sn;
        mySid = s.sId;
        myNsn = (pos + 1 < detail.stations.size()) ? detail.stations.get(pos + 1).sn : "";
        scrolled = true;
        blockError = false;
        myLoading = true;
        adapter.notifyDataSetChanged();
        updateMyStationBlock();
        load();
    }

    // ------------------------------------------------------------------ 自动定位最近的车站

    /**
     * 进入线路详情（未带目标站）时定位一次（15s 超时），把本线路离当前位置最近的非不停靠站自动设为"我的车站"；
     * 最近站超过 2km 不选（我的车站保持不显示），定位失败/超时静默忽略。换向不重新定位。
     */
    private void startAutoLocate() {
        Locator.locate(this, AUTO_LOCATE_TIMEOUT_MS, new Locator.Callback() {
            @Override
            public void onLocation(double lat, double lng) {
                if (isFinishing() || autoLocateCancelled || autoLocateConsumed) {
                    return;
                }
                pendingLat = lat;
                pendingLng = lng;
                applyAutoLocate();
            }

            @Override
            public void onFail(String message) {
                // 超时或定位不可用：不自动选站，也不提示
            }
        });
    }

    /** 定位结果和线路详情都就绪后，选最近站；用户已手动选站则放弃。 */
    private void applyAutoLocate() {
        if (autoLocateCancelled || autoLocateConsumed || pendingLat == null || pendingLng == null || detail == null) {
            return;
        }
        if (myOrder > 0) {
            autoLocateConsumed = true;
            return;
        }
        double lat = pendingLat;
        double lng = pendingLng;
        int bestPos = -1;
        double bestDist = Double.MAX_VALUE;
        for (int i = 0; i < detail.stations.size(); i++) {
            StopOnLine s = detail.stations.get(i);
            if (s.special != 0 || s.order <= 0 || s.wgsLat == 0 || s.wgsLng == 0) {
                continue;
            }
            double d = distanceMeters(lat, lng, s.wgsLat, s.wgsLng);
            if (d < bestDist) {
                bestDist = d;
                bestPos = i;
            }
        }
        autoLocateConsumed = true;
        pendingLat = null;
        pendingLng = null;
        if (bestPos < 0 || bestDist > AUTO_LOCATE_RADIUS_M) {
            return;
        }
        autoSelectStation(bestPos);
    }

    /** 自动选中最近站：和点站点行一样带上下文重新请求，但保留"首次加载后滚动到该站"。 */
    private void autoSelectStation(int pos) {
        StopOnLine s = detail.stations.get(pos);
        if (myOrder == s.order) {
            return;
        }
        myOrder = s.order;
        mySn = s.sn;
        mySid = s.sId;
        myNsn = (pos + 1 < detail.stations.size()) ? detail.stations.get(pos + 1).sn : "";
        scrolled = false;
        blockError = false;
        myLoading = true;
        adapter.notifyDataSetChanged();
        updateMyStationBlock();
        load();
    }

    /** 两点球面距离（米），两点都是 WGS84（设备定位和站点的 wgsLat/wgsLng）。 */
    private static double distanceMeters(double lat1, double lng1, double lat2, double lng2) {
        double r = 6371000.0;
        double p1 = Math.toRadians(lat1);
        double p2 = Math.toRadians(lat2);
        double dp = p2 - p1;
        double dl = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dp / 2) * Math.sin(dp / 2)
                + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) * Math.sin(dl / 2);
        return 2 * r * Math.asin(Math.min(1.0, Math.sqrt(a)));
    }

    // ------------------------------------------------------------------ 加载

    private void load() {
        if (loading || isFinishing()) {
            if (isFinishing()) {
                refreshSpinner.stop();
            }
            return;
        }
        loading = true;
        final int mySeq = ++seq;
        if (detail == null) {
            setStatus(getString(R.string.loading), false);
            myLoading = true;
            updateMyStationBlock();
        }
        final String cid = cityId;
        final String lid = lineId;
        final String sn = mySn;
        final String nsn = myNsn;
        final int order = myOrder;
        Ui.IO.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final LineDetail d = ChelaileApi.get().getLineDetail(cid, lid, sn, nsn, order);
                    Ui.runOnUi(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing() || mySeq != seq) {
                                return;
                            }
                            loading = false;
                            refreshSpinner.stop();
                            if (contextChanged(order)) {
                                // 请求发出后用户又点了别的站，丢弃旧上下文的结果并重新加载
                                load();
                                return;
                            }
                            failCount = 0;
                            lastLoadTime = System.currentTimeMillis();
                            onLoaded(d);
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
                            if (contextChanged(order)) {
                                load();
                                return;
                            }
                            failCount++;
                            myLoading = false;
                            blockError = true;
                            setStatus(msg + "，点此重试", true);
                            updateMyStationBlock();
                            schedulePoll();
                        }
                    });
                }
            }
        });
    }

    /** 请求发出后用户又点了别的站（站序唯一确定站名与下一站，只需比较站序）。 */
    private boolean contextChanged(int order) {
        return order != myOrder;
    }

    private void onLoaded(LineDetail d) {
        detail = d;
        lineName = d.name;
        myLoading = false;
        blockError = false;
        restoreMyStationAfterSwap(d);
        if (myOrder > 0) {
            int mineIdx = indexOfOrder(myOrder);
            if (mineIdx < 0 || d.stations.get(mineIdx).special != 0) {
                // 站序对不上（例如来自不停靠的站）时清空"我的车站"
                myOrder = -1;
                mySn = null;
                myNsn = null;
                mySid = null;
            }
        }
        if (myOrder > 0) {
            // 用服务端返回的站序校准我的车站名字（换向/数据更新后更稳）
            int idx = indexOfOrder(myOrder);
            if (idx >= 0) {
                mySn = d.stations.get(idx).sn;
                mySid = d.stations.get(idx).sId;
                myNsn = (idx + 1 < d.stations.size()) ? d.stations.get(idx + 1).sn : "";
            }
        }
        applyAutoLocate();
        buildTransit(d);
        adapter.notifyDataSetChanged();
        updateHeader();
        updateMyStationBlock();
        tvStatus.setVisibility(View.GONE);
        statusRetryable = false;
        invalidateOptionsMenu();

        // 写入"最近使用"（线路）
        Prefs.addRecent(this, Prefs.KIND_LINE, cityId, lineId, d.name, d.startSn + " → " + d.endSn);

        // 首次进入且已指定我的车站：滚动到该站
        if (!scrolled && myOrder > 0) {
            scrolled = true;
            int pos = indexOfOrder(myOrder);
            if (pos > 0) {
                list.setSelection(Math.min(pos, d.stations.size() - 1));
            }
        }
        schedulePoll();
    }

    private static final class Seg {
        int[] colors;
        float[] weights;
    }

    /** 第 segIndex 段路况（stations[segIndex] -> stations[segIndex+1]）的颜色与权重；没有数据返回 null。 */
    private static Seg buildSeg(LineDetail d, int segIndex) {
        if (d == null || segIndex < 0 || segIndex >= d.roads.size()) {
            return null;
        }
        List<RoadPiece> pieces = d.roads.get(segIndex);
        if (pieces == null || pieces.isEmpty()) {
            return null;
        }
        int n = pieces.size();
        Seg seg = new Seg();
        seg.colors = new int[n];
        seg.weights = new float[n];
        for (int i = 0; i < n; i++) {
            RoadPiece rp = pieces.get(i);
            seg.colors[i] = ArrivalFormatter.trafficColor(rp.tvl);
            seg.weights[i] = rp.tpc > 0 ? rp.tpc : 1;
        }
        return seg;
    }

    private static int parseColor(String s, int fallback) {
        if (s == null || s.trim().isEmpty()) {
            return fallback;
        }
        try {
            return android.graphics.Color.parseColor(s.trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    private int indexOfOrder(int order) {
        if (detail == null) {
            return -1;
        }
        for (int i = 0; i < detail.stations.size(); i++) {
            if (detail.stations.get(i).order == order) {
                return i;
            }
        }
        return -1;
    }

    /**
     * 归组"在途车"（state != 1 的车）：车 order=o 表示正开往站序为 o 的站（带上下文请求时 travels[0].travelTime
     * 就是到 o 站的秒数），它在前一站与 o 站之间，所以放在 o 站那一行（下标 j）的前一行（j-1）的行底在途条里。
     * 中间有"该站不停靠"的站（order=999）时，在途条落在 j-1（最后一个不停靠站的行底），仍然紧挨着目标站。
     */
    private void buildTransit(LineDetail d) {
        int n = d.stations.size();
        transitBuses = new ArrayList<List<BusInfo>>(n);
        transitTargets = new String[n];
        for (int i = 0; i < n; i++) {
            transitBuses.add(null);
        }
        for (BusInfo b : d.buses) {
            if (b.state == 1 || b.order <= 0 || b.order == 999) {
                continue;
            }
            int j = indexOfOrder(b.order);
            if (j <= 0) {
                continue;
            }
            List<BusInfo> group = transitBuses.get(j - 1);
            if (group == null) {
                group = new ArrayList<BusInfo>();
                transitBuses.set(j - 1, group);
            }
            group.add(b);
            transitTargets[j - 1] = d.stations.get(j).sn;
        }
    }

    private List<BusInfo> transitAt(int pos) {
        if (transitBuses == null || pos < 0 || pos >= transitBuses.size()) {
            return null;
        }
        return transitBuses.get(pos);
    }

    private String transitTargetAt(int pos) {
        if (transitTargets == null || pos < 0 || pos >= transitTargets.length) {
            return "";
        }
        return transitTargets[pos] == null ? "" : transitTargets[pos];
    }

    private void updateHeader() {
        ActionBar bar = getActionBar();
        if (bar != null) {
            bar.setTitle(lineName == null ? "" : lineName);
        }
        if (detail != null) {
            tvRoute.setText(detail.startSn + " → " + detail.endSn);
            StringBuilder meta = new StringBuilder();
            if (detail.firstTime != null && !detail.firstTime.isEmpty()) {
                meta.append("首班 ").append(detail.firstTime);
            }
            if (detail.lastTime != null && !detail.lastTime.isEmpty()) {
                if (meta.length() > 0) {
                    meta.append(" · ");
                }
                meta.append("末班 ").append(detail.lastTime);
            }
            if (detail.price != null && !detail.price.isEmpty()) {
                if (meta.length() > 0) {
                    meta.append(" · ");
                }
                meta.append(detail.price);
            }
            tvMeta.setText(meta.toString());
            tvMeta.setVisibility(meta.length() > 0 ? View.VISIBLE : View.GONE);
        } else {
            if (startSn != null && endSn != null && !startSn.isEmpty() && !endSn.isEmpty()) {
                tvRoute.setText(startSn + " → " + endSn);
            } else {
                tvRoute.setText("");
            }
            tvMeta.setVisibility(View.GONE);
        }
    }

    /** "我的车站"标题 + 最近三辆车 / 状态文案。 */
    private void updateMyStationBlock() {
        if (myBusContainer == null) {
            return;
        }
        myBusContainer.removeAllViews();
        boolean hasMine = myOrder > 0 && mySn != null && !mySn.isEmpty();
        // 没选"我的车站"时整行隐藏（标题 + 内容都不占位）
        tvMyStation.setVisibility(hasMine ? View.VISIBLE : View.GONE);
        btnSameStop.setVisibility(hasMine && mySid != null && !mySid.isEmpty() ? View.VISIBLE : View.GONE);
        if (hasMine) {
            tvMyStation.setText("我的车站：" + mySn);
        }
        if (detail != null && detail.state != 0) {
            addBusLine(ArrivalFormatter.stateText(detail.state, detail.desc), false);
            return;
        }
        if (!hasMine) {
            return;
        }
        if (myLoading) {
            addBusLine(getString(R.string.loading), false);
            return;
        }
        if (blockError) {
            addBusLine("加载失败，点此重试", true);
            return;
        }
        if (detail == null) {
            return;
        }
        List<TopBus> list = ArrivalFormatter.topBuses(detail, myOrder);
        if (list.isEmpty()) {
            addBusLine("附近暂无车辆", false);
            return;
        }
        for (TopBus b : list) {
            addTopBusRow(b);
        }
    }

    /** 状态/提示行（灰色；加载失败时可点重试）。 */
    private void addBusLine(String text, boolean clickableRetry) {
        TextView tv = new TextView(this);
        tv.setTextSize(13);
        tv.setTextColor(clickableRetry ? colorBlue : colorTextSecondary);
        int pad = (int) (3 * density);
        tv.setPadding(0, pad, 0, pad);
        tv.setText(text);
        if (clickableRetry) {
            tv.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    blockError = false;
                    load();
                }
            });
        }
        myBusContainer.addView(tv);
    }

    /** "我的车站"最近三辆车的一行：车次号（蓝色加粗、可点弹菜单）+ 时间-距离,站数；没有车次号只显示后半段。 */
    private void addTopBusRow(TopBus b) {
        String rest = ArrivalFormatter.topBusRest(b);
        int pad = (int) (3 * density);
        final String lic = b.licence == null ? "" : b.licence.trim();
        if (lic.isEmpty()) {
            TextView tv = new TextView(this);
            tv.setTextSize(14);
            tv.setTextColor(colorTextPrimary);
            tv.setPadding(0, pad, 0, pad);
            tv.setText(rest);
            myBusContainer.addView(tv);
            return;
        }
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, pad, 0, pad);
        TextView licView = new TextView(this);
        licView.setTextSize(14);
        licView.setTextColor(colorBlue);
        licView.setTypeface(Typeface.DEFAULT_BOLD);
        licView.setText(lic);
        licView.setPadding(0, 0, (int) (5 * density), 0);
        licView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showLicenceMenu(lic);
            }
        });
        TextView restView = new TextView(this);
        restView.setTextSize(14);
        restView.setTextColor(colorTextPrimary);
        restView.setText(rest);
        row.addView(licView);
        row.addView(restView);
        myBusContainer.addView(row);
    }

    /** 顶部状态行：加载中（灰色）/ 失败可点重试（蓝色）。 */
    private void setStatus(String text, boolean retryable) {
        tvStatus.setText(text);
        tvStatus.setTextColor(retryable ? colorBlue : colorTextSecondary);
        tvStatus.setVisibility(View.VISIBLE);
        statusRetryable = retryable;
    }

    private void schedulePoll() {
        poller.schedule(this, resumed && !isFinishing(), failCount);
    }

    /** 车辆列表弹框（该站车辆 / 在途车辆）：每行一辆车，点车次号弹菜单（无编号车辆点了没反应）。 */
    private void showBusesDialog(String title, final List<BusInfo> buses) {
        final List<String> lines = ArrivalFormatter.stationBusDialogLines(buses);
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setItems(lines.toArray(new String[lines.size()]), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which >= 0 && which < buses.size() && which < ArrivalFormatter.MAX_DIALOG_BUSES) {
                            String lic = buses.get(which).licence == null ? "" : buses.get(which).licence.trim();
                            if (!lic.isEmpty()) {
                                showLicenceMenu(lic);
                            }
                        }
                    }
                })
                .setPositiveButton(R.string.confirm, null)
                .show();
    }

    // ------------------------------------------------------------------ 车次号菜单

    /** 点车次号：标题为车次号，菜单 巴士派迪搜索 / 复制车次号 / 即将到站时提醒（预留）。 */
    private void showLicenceMenu(final String licence) {
        final String lic = licence == null ? "" : licence.trim();
        if (lic.isEmpty()) {
            return;
        }
        final String[] items = new String[]{
                getString(R.string.buspedia_search),
                getString(R.string.copy_licence),
                getString(R.string.remind_arrival)
        };
        new AlertDialog.Builder(this)
                .setTitle(lic)
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) {
                            openBuspedia(lic);
                        } else if (which == 1) {
                            copyLicence(lic);
                        } else {
                            // 到站提醒属未来规划，先预留入口
                            Ui.toast(LineActivity.this, getString(R.string.remind_not_ready));
                        }
                    }
                })
                .show();
    }

    /** 用系统默认浏览器打开巴士派迪搜索页（不做 App 内 WebView：现代前端页面在 4.4 自带浏览器里跑不起来）。 */
    private void openBuspedia(String licence) {
        String url = BusPedia.searchUrl(this, cityId, licence);
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException e) {
            Ui.toast(this, getString(R.string.no_browser));
        }
    }

    private void copyLicence(String licence) {
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("车次号", licence));
        }
        Ui.toast(this, getString(R.string.licence_copied));
    }
}
