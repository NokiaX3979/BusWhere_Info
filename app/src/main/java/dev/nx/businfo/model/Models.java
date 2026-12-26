package dev.nx.businfo.model;

import java.util.ArrayList;
import java.util.List;

/** 全部数据模型，放在一个类里方便引用。 */
public final class Models {

    private Models() {
    }

    public static class City {
        public String id;
        public String name;
        public String pinyin;
        public boolean hot;
        public boolean support = true;
        public boolean gps;
    }

    public static class Line {
        public String lineId;
        public String name;
        public String startSn;
        public String endSn;
    }

    public static class Station {
        public String sId;
        public String sn;
    }

    public static class StopOnLine {
        public String sId;
        public String sn;
        public int order;
        public int distanceToSp;
        /** 1 = 特殊站点（如"该站不停靠"） */
        public int special;
        public String specialLabel = "";
        /** 站名下方的小标签，如"该站不停靠" / "临时停靠"；多个用" · "连接 */
        public String tagText = "";
        /** 标签颜色（#RRGGBB），空串用默认灰色 */
        public String tagColor = "";
        /** 特殊站点的说明文字（如"该站点车辆暂不停靠，恢复时间未定"） */
        public String fakeDesc = "";
        /** 站点坐标 WGS84（接口的 wgsLat/wgsLng；lat/lng 是 BD09 百度坐标，不要混用）；缺失为 0 */
        public double wgsLat;
        public double wgsLng;
    }

    /** 路段路况：TVL 1 畅通 / 2 缓慢 / 3 拥堵 / 4 严重拥堵 / -99 特殊（不停靠）/ 0 无数据 */
    public static class RoadPiece {
        public int tvl;
        public int tpc;
    }

    public static class BusInfo {
        public String licence;
        public int order;
        public int state;
        public int travelTime = -1;
        public int distanceToSc;
    }

    public static class LineDetail {
        public String lineId;
        public String name;
        public String startSn;
        public String endSn;
        public String firstTime;
        public String lastTime;
        public String price;
        public String desc;
        public String otherLineId;
        public String otherStartSn;
        public String otherEndSn;
        public int state;
        public int targetOrder;
        /** 1 = 有发车时间预测（发车时刻表） */
        public int depTable;
        public final List<StopOnLine> stations = new ArrayList<StopOnLine>();
        public final List<BusInfo> buses = new ArrayList<BusInfo>();
        /** 每段路况：roads.get(i) 是 stations[i] -> stations[i+1] 之间的若干段，可为空 */
        public final List<List<RoadPiece>> roads = new ArrayList<List<RoadPiece>>();
    }

    public static class StopArrival {
        public int stopsAway;
        public int etaSec;
        public String licence;
    }

    public static class StopLine {
        public String lineId;
        public String name;
        public String startSn;
        public String endSn;
        public String desc;
        public String targetStationSn;
        public String nextStationSn;
        public int targetOrder;
        public int state;
        public final List<StopArrival> arrivals = new ArrayList<StopArrival>();
    }

    public static class NearbyStop {
        public String sId;
        public String sn;
        public int distance;
        public final List<String> lineNames = new ArrayList<String>();
    }

    public static class FavoriteLine {
        public String cityId;
        public String lineId;
        public String name;
        public String startSn;
        public String endSn;
    }

    public static class RecentItem {
        public String kind;
        public String cityId;
        public String id;
        public String name;
        public String sub;
    }

    /** 搜索历史条目：用户实际点选过的搜索结果（线路 / 站点），与网页端一致 */
    public static class SearchHistoryItem {
        public String kind = "";
        public String id = "";
        public String name = "";
        public String startSn = "";
        public String endSn = "";
    }

    /** 发车时刻表的一个时段（早高峰/平峰/晚高峰，数量因线路而异） */
    public static class TimeSlot {
        public String fTime = "";
        public String eTime = "";
        /** 1 早高峰，2 晚高峰，其它为 0 */
        public int type;
        public final List<String> times = new ArrayList<String>();
    }

    public static class TimeTable {
        public String tip = "";
        /** 当前时段下标 / 当前时段内当前班次下标，无则 -1 */
        public int currX = -1;
        public int currY = -1;
        public final List<TimeSlot> slots = new ArrayList<TimeSlot>();
    }

    public static class SearchResult {
        public final List<Line> lines = new ArrayList<Line>();
        public final List<Station> stations = new ArrayList<Station>();
    }
}
