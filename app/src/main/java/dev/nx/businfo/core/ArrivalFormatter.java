package dev.nx.businfo.core;

import java.util.ArrayList;
import java.util.List;

import dev.nx.businfo.model.Models.BusInfo;
import dev.nx.businfo.model.Models.LineDetail;
import dev.nx.businfo.model.Models.StopArrival;
import dev.nx.businfo.model.Models.StopLine;
import dev.nx.businfo.model.Models.StopOnLine;

/**
 * 到站文案换算：state 降级、站点详情的到站摘要、"我的车站"最近三辆车、车次号（licence）拼接。
 */
public final class ArrivalFormatter {

    public static final int MAX_SUMMARY_BUSES = 3;
    public static final int MAX_DIALOG_BUSES = 10;

    private ArrivalFormatter() {
    }

    /** 线路状态对应的文案；desc 有值时优先用 desc。 */
    public static String stateText(int state, String desc) {
        if (desc != null && desc.trim().length() > 0) {
            return desc.trim();
        }
        switch (state) {
            case -1:
                return "等待发车";
            case -2:
                return "暂无车辆时间";
            case -3:
                return "本线路末班时间已过";
            case -4:
                return "首班未到";
            case -5:
                return "暂无车辆信息";
            case -10:
                return "线路调整中";
            default:
                return "暂无车辆信息";
        }
    }

    /** 离"我的车站"最近的一辆车。 */
    public static class TopBus {
        public String licence = "";
        public int stopsAway;
        public int etaSec = -1;
        public int distanceM;
        public int state;
    }

    /**
     * "我的车站"最近的三辆车。
     * 需要带 stationName/targetOrder 上下文请求线路详情：将到该站的车 travels[0].travelTime 就是到该站的秒数；
     * 已过该站的车 travels 为空，直接排除。
     */
    public static List<TopBus> topBuses(LineDetail d, int myOrder) {
        List<TopBus> out = new ArrayList<TopBus>();
        if (d == null || d.state != 0 || myOrder <= 0) {
            return out;
        }
        List<BusInfo> picked = new ArrayList<BusInfo>();
        for (BusInfo b : d.buses) {
            if (b.order < 1 || b.order > myOrder) {
                continue;
            }
            if (b.order < myOrder && b.travelTime <= 0) {
                continue;
            }
            picked.add(b);
        }
        // 由近到远：车辆所在站序越大越近
        for (int i = 1; i < picked.size(); i++) {
            BusInfo cur = picked.get(i);
            int j = i - 1;
            while (j >= 0 && picked.get(j).order < cur.order) {
                picked.set(j + 1, picked.get(j));
                j--;
            }
            picked.set(j + 1, cur);
        }
        for (int i = 0; i < picked.size() && i < MAX_SUMMARY_BUSES; i++) {
            BusInfo b = picked.get(i);
            TopBus t = new TopBus();
            t.licence = b.licence == null ? "" : b.licence.trim();
            t.stopsAway = myOrder - b.order;
            t.etaSec = t.stopsAway <= 0 ? 0 : b.travelTime;
            t.state = b.state;
            t.distanceM = distanceToStation(d, b, myOrder);
            out.add(t);
        }
        return out;
    }

    /** 车辆到目标站的距离：中间各站的 distanceToSp 之和 + 车辆到下一站的距离（按站点数组顺序累加，含不停靠站的里程）。 */
    private static int distanceToStation(LineDetail d, BusInfo b, int myOrder) {
        int sum = b.distanceToSc > 0 ? b.distanceToSc : 0;
        int from = -1;
        int to = -1;
        for (int i = 0; i < d.stations.size(); i++) {
            int o = d.stations.get(i).order;
            if (o == b.order) {
                from = i;
            }
            if (o == myOrder) {
                to = i;
            }
        }
        if (from >= 0 && to > from) {
            for (int i = from + 1; i <= to; i++) {
                sum += Math.max(0, d.stations.get(i).distanceToSp);
            }
            return sum;
        }
        for (StopOnLine s : d.stations) {
            if (s.order > b.order && s.order <= myOrder) {
                sum += Math.max(0, s.distanceToSp);
            }
        }
        return sum;
    }

    /** 路段路况颜色（取自车来了网页 CSS 的 .traffic-level-*）。 */
    public static int trafficColor(int tvl) {
        switch (tvl) {
            case 1:
                return 0xFF4FB80D; // 畅通（绿）
            case 2:
                return 0xFFF08D26; // 缓慢（橙黄）
            case 3:
                return 0xFFE62E25; // 拥堵（红）
            case 4:
                return 0xFFB62315; // 严重拥堵（深红）
            case -99:
                return 0xFF999999; // 特殊路段（如该站不停靠，灰）
            default:
                return 0xFFAAAAAA; // 无数据（灰）
        }
    }

    /**
     * 最近三辆车的文案："<车次号> <需要的时间>-<距离>,<几站>"，
     * 如 "47252 6分钟-1.2公里,3站"；没有编号时省略车次号。
     */
    public static String topBusLine(TopBus b) {
        String rest = topBusRest(b);
        if (b.licence != null && !b.licence.isEmpty()) {
            return b.licence + " " + rest;
        }
        return rest;
    }

    /**
     * 最近三辆车文案里车次号之后的部分：
     * - 已在本站（state==1，stopsAway<=0）只显示"已到站"，不再带"-0米,本站"；
     * - 即将到站（state==0，stopsAway<=0）仍按 "<时间>-<距离>,本站" 显示（如"即将到站-436米,本站"）；
     * - 还在路上的车："<需要的时间>-<距离>,<几站>"。
     */
    public static String topBusRest(TopBus b) {
        if (b.stopsAway <= 0 && b.state == 1) {
            return "已到站";
        }
        String time;
        if (b.stopsAway <= 0) {
            time = "即将到站";
        } else if (b.etaSec > 0) {
            time = Math.max(1, Math.round(b.etaSec / 60f)) + "分钟";
        } else {
            time = "--";
        }
        String stops = b.stopsAway <= 0 ? "本站" : (b.stopsAway + "站");
        return time + '-' + distanceText(b.distanceM) + ',' + stops;
    }

    /** 某站当前停靠/刚过的车辆（bus.order == 站序），按返回顺序。 */
    public static List<BusInfo> busesAtStation(LineDetail d, int stationOrder) {
        List<BusInfo> out = new ArrayList<BusInfo>();
        if (d == null) {
            return out;
        }
        for (BusInfo b : d.buses) {
            if (b.order == stationOrder) {
                out.add(b);
            }
        }
        return out;
    }

    /** 站点列表右侧的车次号摘要：最多 3 个编号 + "+N"；没有编号时返回空串（只显示车辆图标）。 */
    public static String stationLicenceSummary(List<BusInfo> buses) {
        List<String> licences = new ArrayList<String>();
        for (BusInfo b : buses) {
            if (b.licence != null && b.licence.trim().length() > 0) {
                licences.add(b.licence.trim());
            }
        }
        int n = Math.min(licences.size(), MAX_SUMMARY_BUSES);
        return joinLicences(licences, n, buses.size() - n);
    }

    /** 车次号拼接：最多前 n 个用"、"连接，extra 为剩余未列出的数量（>0 时追加 " +N"）。 */
    private static String joinLicences(List<String> licences, int n, int extra) {
        if (licences.isEmpty() || n <= 0) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n && i < licences.size(); i++) {
            if (i > 0) {
                sb.append("、");
            }
            sb.append(licences.get(i));
        }
        if (extra > 0) {
            sb.append(" +").append(extra);
        }
        return sb.toString();
    }

    /** "该站车辆"弹框的逐行内容：每个编号一行，没有编号写"无编号车辆"，最多 10 行。 */
    public static List<String> stationBusDialogLines(List<BusInfo> buses) {
        List<String> out = new ArrayList<String>();
        int limit = Math.min(buses.size(), MAX_DIALOG_BUSES);
        for (int i = 0; i < limit; i++) {
            String lic = buses.get(i).licence == null ? "" : buses.get(i).licence.trim();
            out.add(lic.isEmpty() ? "无编号车辆" : lic);
        }
        if (buses.size() > limit) {
            out.add("…共 " + buses.size() + " 辆");
        }
        return out;
    }

    /** 站点详情里某条经过线路的到站文案（stnStates 第一条 + 最多 3 个车次号）。 */
    public static String forStopLine(StopLine l) {
        if (l.state != 0) {
            return stateText(l.state, l.desc);
        }
        if (l.arrivals.isEmpty()) {
            return "暂无车辆信息";
        }
        String base = stopBase(l.arrivals.get(0));
        List<String> licences = new ArrayList<String>();
        int limit = Math.min(l.arrivals.size(), MAX_SUMMARY_BUSES);
        for (int i = 0; i < limit; i++) {
            String lic = l.arrivals.get(i).licence;
            if (lic != null && lic.trim().length() > 0) {
                licences.add(lic.trim());
            }
        }
        int extra = l.arrivals.size() > MAX_SUMMARY_BUSES ? l.arrivals.size() - MAX_SUMMARY_BUSES : 0;
        String licText = joinLicences(licences, licences.size(), extra);
        return licText.isEmpty() ? base : base + " · " + licText;
    }

    private static String stopBase(StopArrival a) {
        if (a.stopsAway <= 0) {
            return "即将到站";
        }
        if (a.etaSec > 0) {
            return a.stopsAway + " 站 · 约 " + Math.max(1, Math.round(a.etaSec / 60f)) + " 分钟";
        }
        return a.stopsAway + " 站";
    }

    /** 把米格式化成"37米 / 1.2公里"（不足 1 公里用米）。 */
    public static String distanceText(int meters) {
        if (meters < 1000) {
            return meters + "米";
        }
        return String.format(java.util.Locale.US, "%.1f公里", meters / 1000.0);
    }
}
