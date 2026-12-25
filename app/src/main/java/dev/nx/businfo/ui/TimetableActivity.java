package dev.nx.businfo.ui;

import android.app.ActionBar;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

import dev.nx.businfo.R;
import dev.nx.businfo.api.ChelaileApi;
import dev.nx.businfo.core.Ui;
import dev.nx.businfo.model.Models.City;
import dev.nx.businfo.model.Models.TimeSlot;
import dev.nx.businfo.model.Models.TimeTable;
import dev.nx.businfo.store.Prefs;

/**
 * 发车时间预测（首站发车时刻表）：按时段分组（早高峰 / 平峰 / 晚高峰…，每线 3~5 组），
 * 点时段标题展开/收起该时段的预计发车时刻；当前时段默认展开，当前班次高亮。
 * 数据：bus/line!depTimeTable.action（timetable[] 的 fTime/eTime/type/times，以及 currX/currY）。
 */
public class TimetableActivity extends BaseActivity {

    public static final String EXTRA_LINE_ID = "lineId";
    public static final String EXTRA_LINE_NAME = "lineName";
    public static final String EXTRA_START = "startSn";
    public static final String EXTRA_END = "endSn";
    public static final String EXTRA_FIRST = "firstTime";
    public static final String EXTRA_LAST = "lastTime";

    public static Intent intent(Context c, String lineId, String lineName, String startSn, String endSn,
                                String firstTime, String lastTime) {
        Intent i = new Intent(c, TimetableActivity.class);
        i.putExtra(EXTRA_LINE_ID, lineId);
        i.putExtra(EXTRA_LINE_NAME, lineName);
        i.putExtra(EXTRA_START, startSn);
        i.putExtra(EXTRA_END, endSn);
        i.putExtra(EXTRA_FIRST, firstTime);
        i.putExtra(EXTRA_LAST, lastTime);
        return i;
    }

    private String cityId;
    private String lineId;
    private String lineName;
    private String startSn;
    private String endSn;
    private String firstTime;
    private String lastTime;

    private TextView tvRoute;
    private TextView tvMeta;
    private TextView tvTip;
    private LinearLayout slotContainer;

    private TimeTable data;
    private int openIndex = -1;
    private int seq = 0;
    private boolean loading = false;

    private int colorBlue;
    private int colorTextPrimary;
    private int colorTextSecondary;
    private int colorDividerLight;
    private float density;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        City city = Prefs.getCity(this);
        if (city == null) {
            finish();
            return;
        }
        cityId = city.id;
        lineId = getIntent().getStringExtra(EXTRA_LINE_ID);
        lineName = getIntent().getStringExtra(EXTRA_LINE_NAME);
        startSn = getIntent().getStringExtra(EXTRA_START);
        endSn = getIntent().getStringExtra(EXTRA_END);
        firstTime = getIntent().getStringExtra(EXTRA_FIRST);
        lastTime = getIntent().getStringExtra(EXTRA_LAST);
        if (lineId == null || lineId.isEmpty()) {
            finish();
            return;
        }
        density = getResources().getDisplayMetrics().density;
        colorBlue = Ui.themeColor(this, R.attr.appBlue);
        colorTextPrimary = Ui.themeColor(this, R.attr.appTextPrimary);
        colorTextSecondary = Ui.themeColor(this, R.attr.appTextSecondary);
        colorDividerLight = Ui.themeColor(this, R.attr.appDividerLight);

        setContentView(R.layout.activity_timetable);
        ActionBar bar = getActionBar();
        if (bar != null) {
            bar.setDisplayHomeAsUpEnabled(true);
            bar.setTitle(R.string.timetable_title);
        }
        tvRoute = (TextView) findViewById(R.id.tt_route);
        tvMeta = (TextView) findViewById(R.id.tt_meta);
        tvTip = (TextView) findViewById(R.id.tt_tip);
        slotContainer = (LinearLayout) findViewById(R.id.tt_slots);

        String s = startSn == null ? "" : startSn;
        String e = endSn == null ? "" : endSn;
        tvRoute.setText(s + " → " + e);
        if (firstTime != null && !firstTime.isEmpty() || lastTime != null && !lastTime.isEmpty()) {
            tvMeta.setText(getString(R.string.timetable_meta, firstTime == null ? "" : firstTime, lastTime == null ? "" : lastTime));
        } else {
            tvMeta.setVisibility(View.GONE);
        }
        tvTip.setText(R.string.timetable_tip);
        tvTip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (data == null) {
                    load();
                }
            }
        });
        load();
    }

    @Override
    protected void onDestroy() {
        seq++;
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

    // ------------------------------------------------------------------ 加载

    private void load() {
        if (loading || isFinishing()) {
            return;
        }
        loading = true;
        final int mySeq = ++seq;
        if (data == null) {
            tvTip.setText(R.string.loading);
        }
        final String cid = cityId;
        final String lid = lineId;
        Ui.IO.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final TimeTable tt = ChelaileApi.get().getTimetable(cid, lid);
                    Ui.runOnUi(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing() || mySeq != seq) {
                                return;
                            }
                            loading = false;
                            onLoaded(tt);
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
                            data = null;
                            slotContainer.removeAllViews();
                            tvTip.setText(msg + "，点此重试");
                        }
                    });
                }
            }
        });
    }

    private void onLoaded(TimeTable tt) {
        data = tt;
        if (tt.tip != null && !tt.tip.isEmpty()) {
            tvTip.setText(tt.tip);
        } else {
            tvTip.setText(R.string.timetable_tip);
        }
        if (tt.slots.isEmpty()) {
            slotContainer.removeAllViews();
            tvTip.setText(getString(R.string.timetable_empty) + (tt.tip == null || tt.tip.isEmpty() ? "" : "（" + tt.tip + "）"));
            return;
        }
        openIndex = (tt.currX >= 0 && tt.currX < tt.slots.size()) ? tt.currX : 0;
        rebuildSlots();
    }

    // ------------------------------------------------------------------ 时段列表

    private void rebuildSlots() {
        slotContainer.removeAllViews();
        if (data == null) {
            return;
        }
        List<TimeSlot> slots = data.slots;
        for (int i = 0; i < slots.size(); i++) {
            final int index = i;
            final TimeSlot slot = slots.get(i);
            final boolean open = index == openIndex;

            LinearLayout header = new LinearLayout(this);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);
            header.setBackgroundResource(android.R.drawable.list_selector_background);
            header.setPadding(dp(14), dp(13), dp(14), dp(13));

            TextView arrow = new TextView(this);
            arrow.setText(open ? "▾" : "▸");
            arrow.setTextSize(15);
            arrow.setTextColor(colorBlue);
            arrow.setGravity(Gravity.CENTER);
            header.addView(arrow, new LinearLayout.LayoutParams(dp(20), LinearLayout.LayoutParams.WRAP_CONTENT));

            TextView range = new TextView(this);
            range.setText(slot.fTime + " ~ " + slot.eTime);
            range.setTextSize(15);
            range.setTextColor(colorTextPrimary);
            header.addView(range, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            if (slot.type == 1 || slot.type == 2) {
                TextView tag = new TextView(this);
                tag.setText(slot.type == 1 ? R.string.timetable_morning_peak : R.string.timetable_evening_peak);
                tag.setTextSize(12);
                tag.setTextColor(0xFFE62E25);
                header.addView(tag, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            }
            header.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openIndex = (openIndex == index) ? -1 : index;
                    rebuildSlots();
                }
            });
            slotContainer.addView(header);

            TextView times = new TextView(this);
            times.setTextSize(14);
            times.setLineSpacing(dp(6), 1f);
            times.setTextColor(colorTextSecondary);
            times.setPadding(dp(14), dp(2), dp(14), dp(12));
            times.setText(buildTimes(slot, open && index == data.currX ? data.currY : -1));
            times.setVisibility(open ? View.VISIBLE : View.GONE);
            slotContainer.addView(times);

            View divider = new View(this);
            divider.setBackgroundColor(colorDividerLight);
            slotContainer.addView(divider, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1));
        }
    }

    /** 时刻用三个空格隔开自然换行；当前班次（currY）蓝色加粗。 */
    private CharSequence buildTimes(TimeSlot slot, int highlight) {
        if (slot.times.isEmpty()) {
            return "暂无发车时间";
        }
        SpannableStringBuilder sb = new SpannableStringBuilder();
        for (int i = 0; i < slot.times.size(); i++) {
            if (i > 0) {
                sb.append("   ");
            }
            int start = sb.length();
            sb.append(slot.times.get(i));
            if (i == highlight) {
                sb.setSpan(new ForegroundColorSpan(colorBlue), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new StyleSpan(Typeface.BOLD), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        return sb;
    }

    private int dp(float v) {
        return (int) (v * density + 0.5f);
    }
}
