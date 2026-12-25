package dev.nx.businfo.ui.fragment;

import android.Manifest;
import android.app.Fragment;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import dev.nx.businfo.R;
import dev.nx.businfo.api.ChelaileApi;
import dev.nx.businfo.core.ArrivalFormatter;
import dev.nx.businfo.core.Locator;
import dev.nx.businfo.core.Perm;
import dev.nx.businfo.core.Poller;
import dev.nx.businfo.core.Ui;
import dev.nx.businfo.model.Models.City;
import dev.nx.businfo.model.Models.NearbyStop;
import dev.nx.businfo.store.Prefs;
import dev.nx.businfo.ui.Refreshable;
import dev.nx.businfo.ui.SearchActivity;
import dev.nx.businfo.ui.StopActivity;

/**
 * 首页 Tab 3：附近线路。"使用位置"默认关，开启后才申请权限并定位；定位失败可重试或去搜索。
 */
public class NearbyFragment extends Fragment implements Refreshable {

    private ListView list;
    private View empty;
    private TextView emptyText;
    private Button btnMain;
    private Button btnSearch;
    private final List<NearbyStop> data = new ArrayList<NearbyStop>();
    private BaseAdapter adapter;

    private final Poller poller = Poller.create(new Poller.Task() {
        @Override
        public void run() {
            if (resumed && isAdded()) {
                loadNearby();
            }
        }
    });
    private int seq = 0;
    private boolean resumed = false;
    private boolean locating = false;
    private boolean loading = false;
    private boolean permRequesting = false;
    private Double lastLat;
    private Double lastLng;
    private int failCount = 0;
    private String errorMsg;
    private Runnable refreshDone;

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.fragment_list, container, false);
        list = (ListView) root.findViewById(R.id.list);
        empty = root.findViewById(R.id.empty);
        emptyText = (TextView) root.findViewById(R.id.empty_text);
        btnMain = (Button) root.findViewById(R.id.empty_btn);
        btnSearch = (Button) root.findViewById(R.id.empty_btn2);

        btnSearch.setText(R.string.go_search);
        btnSearch.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(getActivity(), SearchActivity.class));
            }
        });
        btnMain.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onMainButton();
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
                    v = LayoutInflater.from(getActivity()).inflate(R.layout.item_stop, parent, false);
                }
                NearbyStop s = data.get(position);
                ((TextView) v.findViewById(R.id.sn)).setText(s.sn);
                StringBuilder sb = new StringBuilder();
                sb.append(s.lineNames.size()).append(" 条线路");
                if (!s.lineNames.isEmpty()) {
                    sb.append(" · ");
                    int n = Math.min(5, s.lineNames.size());
                    for (int i = 0; i < n; i++) {
                        if (i > 0) {
                            sb.append(" / ");
                        }
                        sb.append(s.lineNames.get(i));
                    }
                    if (s.lineNames.size() > n) {
                        sb.append(" …");
                    }
                }
                ((TextView) v.findViewById(R.id.lines)).setText(sb.toString());
                ((TextView) v.findViewById(R.id.distance)).setText(ArrivalFormatter.distanceText(s.distance));
                return v;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                NearbyStop s = data.get(position);
                startActivity(StopActivity.intent(getActivity(), s.sId, s.sn));
            }
        });
        if (getActivity() != null && !Prefs.isUseLocation(getActivity())) {
            updateUi();
        }
        return root;
    }

    // ------------------------------------------------------------------ 生命周期

    @Override
    public void onPause() {
        resumed = false;
        stopPolling();
        super.onPause();
    }

    @Override
    public void onHidden() {
        resumed = false;
        stopPolling();
        finishRefresh();
    }

    @Override
    public void onDestroyView() {
        resumed = false;
        seq++;
        stopPolling();
        finishRefresh();
        super.onDestroyView();
    }

    @Override
    public void onShown() {
        if (getActivity() == null) {
            return;
        }
        resumed = true;
        if (!Prefs.isUseLocation(getActivity())) {
            stopPolling();
            locating = false;
            loading = false;
            errorMsg = null;
            data.clear();
            adapter.notifyDataSetChanged();
            updateUi();
            finishRefresh();
            return;
        }
        if (lastLat != null && lastLng != null) {
            loadNearby();
        } else {
            startLocate();
        }
    }

    @Override
    public void onRefreshRequested(Runnable done) {
        if (getActivity() == null) {
            if (done != null) {
                done.run();
            }
            return;
        }
        if (!Prefs.isUseLocation(getActivity())) {
            Ui.toast(getActivity(), "已关闭位置功能，可在设置中开启");
            if (done != null) {
                done.run();
            }
            return;
        }
        refreshDone = done;
        errorMsg = null;
        if (lastLat != null && lastLng != null) {
            loadNearby();
        } else {
            startLocate();
        }
    }

    /** 手动刷新真正结束（成功/失败/取消）时通知首页停止转圈。 */
    private void finishRefresh() {
        Runnable r = refreshDone;
        refreshDone = null;
        if (r != null) {
            r.run();
        }
    }

    // ------------------------------------------------------------------ 按钮

    private void onMainButton() {
        if (getActivity() == null) {
            return;
        }
        if (!Prefs.isUseLocation(getActivity())) {
            Prefs.setUseLocation(getActivity(), true);
            startLocate();
        } else {
            errorMsg = null;
            if (lastLat != null && lastLng != null) {
                loadNearby();
            } else {
                startLocate();
            }
        }
    }

    // ------------------------------------------------------------------ 定位

    private void startLocate() {
        if (getActivity() == null || locating || permRequesting) {
            return;
        }
        if (Perm.needRuntimeRequest() && !Perm.hasLocation(getActivity())) {
            permRequesting = true;
            requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION}, Perm.REQ_LOCATION);
            return;
        }
        doLocate();
    }

    private void doLocate() {
        locating = true;
        errorMsg = null;
        updateUi();
        Locator.locate(getActivity(), new Locator.Callback() {
            @Override
            public void onLocation(double lat, double lng) {
                locating = false;
                if (!isAdded() || getActivity() == null) {
                    return;
                }
                lastLat = lat;
                lastLng = lng;
                if (Prefs.isUseLocation(getActivity())) {
                    loadNearby();
                } else {
                    updateUi();
                }
            }

            @Override
            public void onFail(String message) {
                locating = false;
                if (!isAdded() || getActivity() == null) {
                    return;
                }
                errorMsg = "定位不可用，可直接搜索站点";
                updateUi();
                finishRefresh();
            }
        });
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        if (requestCode != Perm.REQ_LOCATION) {
            return;
        }
        permRequesting = false;
        if (getActivity() == null) {
            return;
        }
        boolean granted = grantResults.length > 0 && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED;
        if (granted) {
            doLocate();
        } else {
            Prefs.setUseLocation(getActivity(), false);
            locating = false;
            errorMsg = null;
            updateUi();
            finishRefresh();
            Ui.toast(getActivity(), getString(R.string.permission_denied_location));
        }
    }

    // ------------------------------------------------------------------ 加载

    private void loadNearby() {
        if (getActivity() == null) {
            finishRefresh();
            return;
        }
        if (loading) {
            // 正在加载：等这次加载结束时会 finishRefresh
            return;
        }
        if (!Prefs.isUseLocation(getActivity())) {
            finishRefresh();
            return;
        }
        if (lastLat == null || lastLng == null) {
            startLocate();
            return;
        }
        final City city = Prefs.getCity(getActivity());
        if (city == null) {
            finishRefresh();
            return;
        }
        loading = true;
        errorMsg = null;
        if (data.isEmpty()) {
            updateUi();
        }
        final int mySeq = ++seq;
        final double lat = lastLat;
        final double lng = lastLng;
        final String cityId = city.id;
        Ui.IO.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final List<NearbyStop> res = ChelaileApi.get().getNearby(cityId, lat, lng);
                    Ui.runOnUi(new Runnable() {
                        @Override
                        public void run() {
                            if (!isAdded() || mySeq != seq || getActivity() == null) {
                                return;
                            }
                            loading = false;
                            failCount = 0;
                            errorMsg = null;
                            data.clear();
                            data.addAll(res);
                            adapter.notifyDataSetChanged();
                            updateUi();
                            schedulePoll();
                            finishRefresh();
                        }
                    });
                } catch (Throwable t) {
                    final String msg = Ui.errorText(t);
                    Ui.runOnUi(new Runnable() {
                        @Override
                        public void run() {
                            if (!isAdded() || mySeq != seq || getActivity() == null) {
                                return;
                            }
                            loading = false;
                            failCount++;
                            if (data.isEmpty()) {
                                errorMsg = msg;
                            }
                            updateUi();
                            schedulePoll();
                            finishRefresh();
                        }
                    });
                }
            }
        });
    }

    private void schedulePoll() {
        if (getActivity() == null || !isAdded() || !resumed || !Prefs.isUseLocation(getActivity())) {
            poller.stop();
            return;
        }
        poller.schedule(getActivity(), true, failCount);
    }

    private void stopPolling() {
        poller.stop();
    }

    // ------------------------------------------------------------------ 界面状态

    private void updateUi() {
        if (getActivity() == null || emptyText == null) {
            return;
        }
        if (!Prefs.isUseLocation(getActivity())) {
            emptyText.setText(R.string.empty_nearby_off);
            btnMain.setText(R.string.enable_location);
            btnMain.setVisibility(View.VISIBLE);
            btnSearch.setVisibility(View.VISIBLE);
            empty.setVisibility(View.VISIBLE);
            list.setVisibility(View.GONE);
            return;
        }
        if (data.isEmpty()) {
            empty.setVisibility(View.VISIBLE);
            list.setVisibility(View.GONE);
            if (locating) {
                emptyText.setText(R.string.empty_nearby_locating);
                btnMain.setVisibility(View.GONE);
                btnSearch.setVisibility(View.GONE);
            } else if (loading) {
                emptyText.setText(R.string.loading);
                btnMain.setVisibility(View.GONE);
                btnSearch.setVisibility(View.GONE);
            } else if (errorMsg != null) {
                emptyText.setText(errorMsg);
                btnMain.setText(R.string.retry);
                btnMain.setVisibility(View.VISIBLE);
                btnSearch.setVisibility(View.VISIBLE);
            } else {
                emptyText.setText("附近暂无站点");
                btnMain.setText(R.string.retry);
                btnMain.setVisibility(View.VISIBLE);
                btnSearch.setVisibility(View.VISIBLE);
            }
        } else {
            empty.setVisibility(View.GONE);
            list.setVisibility(View.VISIBLE);
        }
    }
}
