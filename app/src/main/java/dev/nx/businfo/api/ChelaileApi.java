package dev.nx.businfo.api;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import dev.nx.businfo.model.Models.BusInfo;
import dev.nx.businfo.model.Models.City;
import dev.nx.businfo.model.Models.Line;
import dev.nx.businfo.model.Models.LineDetail;
import dev.nx.businfo.model.Models.NearbyStop;
import dev.nx.businfo.model.Models.RoadPiece;
import dev.nx.businfo.model.Models.SearchResult;
import dev.nx.businfo.model.Models.Station;
import dev.nx.businfo.model.Models.StopArrival;
import dev.nx.businfo.model.Models.StopLine;
import dev.nx.businfo.model.Models.StopOnLine;
import dev.nx.businfo.model.Models.TimeSlot;
import dev.nx.businfo.model.Models.TimeTable;

/**
 * 车来了 H5 接口。所有方法都是阻塞调用，必须在工作线程里执行。
 */
public final class ChelaileApi {

    private static final String BASE = "https://web.chelaile.net.cn";
    private static final String V = "3.3.21";
    private static final String SRC = "webapp_meizu_map";
    private static final String PREFIX = "**YGKJ";
    private static final String SUFFIX = "YGKJ##";

    private static final ChelaileApi INSTANCE = new ChelaileApi();

    /**
     * 附近站点补全线路名的缓存（key = cityId|sId）。
     * 附近接口只给前两个站返回 lines，其余站 lines 为空（网页版也这样），
     * 这里用站点详情接口逐个补齐并按 sId 缓存，避免每次轮询都重复请求。
     */
    private static final Map<String, List<String>> NEARBY_LINES_CACHE = new HashMap<String, List<String>>();

    private ChelaileApi() {
    }

    public static ChelaileApi get() {
        return INSTANCE;
    }

    // ------------------------------------------------------------------ 城市

    /**
     * 城市列表。带经纬度时会多返回定位城市并标 isGpsCity=1（未接入的城市 isSupport=0）。
     */
    public List<City> fetchCities(Double lat, Double lng) throws Exception {
        StringBuilder url = new StringBuilder(BASE).append("/wwd/ncitylist?s=h5&v=").append(V)
                .append("&src=").append(SRC).append("&sign=1");
        if (lat != null && lng != null) {
            url.append("&lat=").append(lat).append("&lng=").append(lng).append("&gpstype=wgs");
        }
        String raw = Http.get(url.toString()).trim();
        JSONObject root;
        try {
            root = new JSONObject(raw);
        } catch (Exception e) {
            throw new ApiException("城市列表解析失败", e);
        }
        JSONObject data = root.optJSONObject("data");
        if (data == null) {
            String msg = str(root, "msg");
            throw new ApiException(msg.isEmpty() ? "城市列表获取失败" : msg);
        }
        JSONArray arr = data.optJSONArray("cityList");
        List<City> out = new ArrayList<City>();
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) {
                    continue;
                }
                City c = new City();
                c.id = str(o, "cityId");
                c.name = str(o, "cityName");
                c.pinyin = str(o, "pinyin");
                c.hot = o.optInt("isHot", 0) == 1;
                c.support = o.optInt("isSupport", 1) == 1;
                c.gps = o.optInt("isGpsCity", 0) == 1;
                if (!c.id.isEmpty() && !c.name.isEmpty()) {
                    out.add(c);
                }
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ 搜索

    /**
     * @param type 1 线路，2 站点
     */
    public SearchResult search(String cityId, String keyword, int type) throws Exception {
        JSONObject p = new JSONObject();
        p.put("key", keyword);
        p.put("type", type);
        p.put("s", "h5");
        p.put("v", V);
        p.put("src", SRC);
        p.put("cityId", cityId);
        p.put("sign", "1");
        JSONObject jr = request("basesearch/client/clientSearchList.action", p);
        JSONObject data = jr.optJSONObject("data");
        SearchResult r = new SearchResult();
        if (data == null) {
            return r;
        }
        JSONArray lines = data.optJSONArray("lines");
        if (lines != null) {
            for (int i = 0; i < lines.length(); i++) {
                JSONObject o = lines.optJSONObject(i);
                if (o == null) {
                    continue;
                }
                Line l = new Line();
                l.lineId = str(o, "lineId");
                l.name = str(o, "name");
                l.startSn = str(o, "startSn");
                l.endSn = str(o, "endSn");
                if (!l.lineId.isEmpty()) {
                    r.lines.add(l);
                }
            }
        }
        JSONArray stations = data.optJSONArray("stations");
        if (stations != null) {
            for (int i = 0; i < stations.length(); i++) {
                JSONObject o = stations.optJSONObject(i);
                if (o == null) {
                    continue;
                }
                Station s = new Station();
                s.sId = str(o, "sId");
                s.sn = str(o, "sn");
                if (!s.sId.isEmpty()) {
                    r.stations.add(s);
                }
            }
        }
        return r;
    }

    // ------------------------------------------------------------------ 线路详情

    public LineDetail getLineDetail(String cityId, String lineId) throws Exception {
        return getLineDetail(cityId, lineId, null, null, -1);
    }

    /**
     * 带"我的车站"上下文：带上 stationName / nextStationName / targetOrder 后，
     * 返回的 buses[].travels[0].travelTime 是到该站的预计秒数（已过该站的车 travels 为空）。
     *
     * @param targetOrder 我的车站站序，<= 0 表示不带上下文（服务端按终点站算）
     */
    public LineDetail getLineDetail(String cityId, String lineId, String stationName, String nextStationName, int targetOrder) throws Exception {
        // 参与签名的字段顺序要和网页一致：lineId, stationName, nextStationName, targetOrder, vc, hpGnv
        JSONObject p = new JSONObject();
        p.put("lineId", lineId);
        if (stationName != null && !stationName.isEmpty()) {
            p.put("stationName", stationName);
        }
        if (nextStationName != null && !nextStationName.isEmpty()) {
            p.put("nextStationName", nextStationName);
        }
        if (targetOrder > 0) {
            p.put("targetOrder", targetOrder);
        }
        p.put("vc", 1000000);
        p.put("hpGnv", "1");
        Crypto.sign(p);
        p.put("s", "h5");
        p.put("v", V);
        p.put("src", SRC);
        p.put("cityId", cityId);
        p.put("sign", "1");
        JSONObject d = decryptData(request("bus/line!encryptedLineDetail.action", p));

        JSONObject lo = d.optJSONObject("line");
        if (lo == null) {
            throw new ApiException("线路数据为空");
        }
        LineDetail detail = new LineDetail();
        detail.lineId = lineId;
        detail.name = str(lo, "name");
        detail.startSn = str(lo, "startSn");
        detail.endSn = str(lo, "endSn");
        detail.firstTime = str(lo, "firstTime");
        detail.lastTime = str(lo, "lastTime");
        detail.price = str(lo, "price");
        detail.desc = str(lo, "desc");
        detail.state = lo.optInt("state", 0);
        detail.depTable = d.optInt("depTable", 0);

        JSONArray sts = d.optJSONArray("stations");
        if (sts != null) {
            for (int i = 0; i < sts.length(); i++) {
                JSONObject o = sts.optJSONObject(i);
                if (o == null) {
                    continue;
                }
                StopOnLine s = new StopOnLine();
                s.sId = str(o, "sId");
                s.sn = str(o, "sn");
                s.order = o.optInt("order", i + 1);
                s.distanceToSp = o.optInt("distanceToSp", 0);
                s.special = o.optInt("special", 0);
                s.specialLabel = str(o, "specialLabel");
                s.fakeDesc = str(o, "fakeDesc");
                // 站点自带两套坐标：lat/lng 是 BD09（百度），wgsLat/wgsLng 是 WGS84；和设备 GPS 算距离要用 wgs
                s.wgsLat = o.optDouble("wgsLat", 0);
                s.wgsLng = o.optDouble("wgsLng", 0);
                JSONArray tags = o.optJSONArray("stationTags");
                if (tags != null) {
                    StringBuilder tagText = new StringBuilder();
                    for (int j = 0; j < tags.length(); j++) {
                        JSONObject tag = tags.optJSONObject(j);
                        if (tag == null) {
                            continue;
                        }
                        String name = str(tag, "name");
                        if (name.isEmpty()) {
                            continue;
                        }
                        if (tagText.length() > 0) {
                            tagText.append(" · ");
                        }
                        tagText.append(name);
                        if (s.tagColor.isEmpty()) {
                            s.tagColor = str(tag, "color");
                        }
                    }
                    s.tagText = tagText.toString();
                }
                if (s.tagText.isEmpty() && !s.specialLabel.isEmpty()) {
                    s.tagText = s.specialLabel;
                }
                detail.stations.add(s);
            }
        }
        detail.targetOrder = d.optInt("targetOrder", detail.stations.size());

        JSONArray roadsArr = d.optJSONArray("roads");
        if (roadsArr != null) {
            for (int i = 0; i < roadsArr.length(); i++) {
                JSONArray seg = roadsArr.optJSONArray(i);
                List<RoadPiece> pieces = new ArrayList<RoadPiece>();
                if (seg != null) {
                    for (int j = 0; j < seg.length(); j++) {
                        JSONObject po = seg.optJSONObject(j);
                        if (po == null) {
                            continue;
                        }
                        RoadPiece rp = new RoadPiece();
                        rp.tvl = po.optInt("TVL", 0);
                        rp.tpc = po.optInt("TPC", 1);
                        pieces.add(rp);
                    }
                }
                detail.roads.add(pieces);
            }
        }

        JSONArray buses = d.optJSONArray("buses");
        if (buses != null) {
            for (int i = 0; i < buses.length(); i++) {
                JSONObject o = buses.optJSONObject(i);
                if (o == null) {
                    continue;
                }
                BusInfo b = new BusInfo();
                b.licence = str(o, "licence").trim();
                b.order = o.optInt("order", -1);
                b.state = o.optInt("state", 0);
                b.distanceToSc = o.optInt("distanceToSc", 0);
                JSONArray travels = o.optJSONArray("travels");
                if (travels != null && travels.length() > 0) {
                    JSONObject t = travels.optJSONObject(0);
                    if (t != null) {
                        b.travelTime = t.optInt("travelTime", -1);
                    }
                }
                if (b.order >= 1) {
                    detail.buses.add(b);
                }
            }
        }

        JSONArray others = d.optJSONArray("otherlines");
        if (others != null && others.length() > 0) {
            JSONObject o = others.optJSONObject(0);
            if (o != null) {
                detail.otherLineId = str(o, "lineId");
                detail.otherStartSn = str(o, "startSn");
                detail.otherEndSn = str(o, "endSn");
            }
        }
        return detail;
    }

    // ------------------------------------------------------------------ 发车时刻表（发车时间预测）

    /**
     * 发车时间预测：每个时段一组（早高峰/平峰/晚高峰），每组里是预计发车时刻列表。
     * 时段数量因线路而异（实测 3~5 个）。
     */
    public TimeTable getTimetable(String cityId, String lineId) throws Exception {
        JSONObject p = new JSONObject();
        p.put("lineId", lineId);
        Crypto.sign(p);
        p.put("s", "h5");
        p.put("v", V);
        p.put("src", SRC);
        p.put("cityId", cityId);
        p.put("sign", "1");
        JSONObject jr = request("bus/line!depTimeTable.action", p);
        JSONObject data = jr.optJSONObject("data");
        if (data == null) {
            throw new ApiException("暂无发车时间预测");
        }
        String enc = str(data, "encryptResult");
        if (!enc.isEmpty()) {
            data = new JSONObject(Crypto.decrypt(enc));
        }
        TimeTable tt = new TimeTable();
        tt.tip = str(data, "tip");
        tt.currX = data.optInt("currX", -1);
        tt.currY = data.optInt("currY", -1);
        JSONArray arr = data.optJSONArray("timetable");
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) {
                    continue;
                }
                TimeSlot slot = new TimeSlot();
                slot.fTime = str(o, "fTime");
                slot.eTime = str(o, "eTime");
                slot.type = o.optInt("type", 0);
                JSONArray times = o.optJSONArray("times");
                if (times != null) {
                    for (int j = 0; j < times.length(); j++) {
                        String t = times.optString(j, "");
                        if (t != null && !t.isEmpty() && !"null".equals(t)) {
                            slot.times.add(t);
                        }
                    }
                }
                tt.slots.add(slot);
            }
        }
        return tt;
    }

    // ------------------------------------------------------------------ 站点详情

    public List<StopLine> getStopDetail(String cityId, String sId) throws Exception {
        JSONObject p = new JSONObject();
        p.put("stationId", sId);
        p.put("destSId", "-1");
        Crypto.sign(p);
        p.put("s", "h5");
        p.put("v", V);
        p.put("src", SRC);
        p.put("cityId", cityId);
        p.put("sign", "1");
        JSONObject d = decryptData(request("bus/stop!encryptedStnDetail.action", p));

        List<StopLine> out = new ArrayList<StopLine>();
        JSONArray lines = d.optJSONArray("lines");
        if (lines == null) {
            return out;
        }
        for (int i = 0; i < lines.length(); i++) {
            JSONObject o = lines.optJSONObject(i);
            if (o == null) {
                continue;
            }
            JSONObject lo = o.optJSONObject("line");
            if (lo == null) {
                continue;
            }
            StopLine sl = new StopLine();
            sl.lineId = str(lo, "lineId");
            sl.name = str(lo, "name");
            sl.startSn = str(lo, "startSn");
            sl.endSn = str(lo, "endSn");
            sl.desc = str(lo, "desc");
            sl.state = lo.optInt("state", 0);
            JSONObject ts = o.optJSONObject("targetStation");
            if (ts != null) {
                sl.targetStationSn = str(ts, "sn");
                sl.targetOrder = ts.optInt("order", -1);
            }
            JSONObject ns = o.optJSONObject("nextStation");
            if (ns != null) {
                sl.nextStationSn = str(ns, "sn");
            }
            JSONArray states = o.optJSONArray("stnStates");
            if (states != null) {
                for (int j = 0; j < states.length(); j++) {
                    JSONObject st = states.optJSONObject(j);
                    if (st == null) {
                        continue;
                    }
                    StopArrival a = new StopArrival();
                    a.stopsAway = st.optInt("value", 0);
                    a.etaSec = st.optInt("travelTime", -1);
                    a.licence = str(st, "licence").trim();
                    sl.arrivals.add(a);
                }
            }
            if (!sl.lineId.isEmpty()) {
                out.add(sl);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ 附近

    public List<NearbyStop> getNearby(String cityId, double lat, double lng) throws Exception {
        JSONObject p = new JSONObject();
        p.put("cityState", "2");
        Crypto.sign(p);
        p.put("s", "h5");
        p.put("v", V);
        p.put("src", SRC);
        p.put("cityId", cityId);
        p.put("sign", "1");
        p.put("lat", String.valueOf(lat));
        p.put("lng", String.valueOf(lng));
        p.put("geo_lat", String.valueOf(lat));
        p.put("geo_lng", String.valueOf(lng));
        // 设备定位是 WGS84：必须传 gpstype=wgs 让服务端做 WGS→GCJ 转换；
        // 传 1/0/2 会被当成 GCJ 直接和站点的 GCJ 坐标比较，距离和排序偏 500m~1km（实测：站点自身 WGS 坐标 + wgs → 0m，+ 1 → 偏 1km 多）
        p.put("gpstype", "wgs");
        JSONObject d = decryptData(request("bus/stop!encryptedNearlines.action", p));

        List<NearbyStop> out = new ArrayList<NearbyStop>();
        JSONArray near = d.optJSONArray("nearLines");
        if (near == null) {
            return out;
        }
        for (int i = 0; i < near.length(); i++) {
            JSONObject o = near.optJSONObject(i);
            if (o == null) {
                continue;
            }
            NearbyStop ns = new NearbyStop();
            ns.sId = str(o, "sId");
            ns.sn = str(o, "sn");
            ns.distance = o.optInt("distance", 0);
            JSONArray lines = o.optJSONArray("lines");
            if (lines != null) {
                for (int j = 0; j < lines.length(); j++) {
                    JSONObject ln = lines.optJSONObject(j);
                    if (ln == null) {
                        continue;
                    }
                    JSONObject lo = ln.optJSONObject("line");
                    if (lo != null) {
                        String name = str(lo, "name");
                        if (!name.isEmpty()) {
                            ns.lineNames.add(name);
                        }
                    }
                }
            }
            if (!ns.sId.isEmpty() && !ns.sn.isEmpty()) {
                out.add(ns);
            }
        }
        // 附近接口只给前两个站带 lines，后面的站用站点详情补齐线路名
        for (NearbyStop ns : out) {
            if (!ns.lineNames.isEmpty()) {
                continue;
            }
            String key = cityId + "|" + ns.sId;
            List<String> cached = cacheGetLines(key);
            if (cached != null) {
                ns.lineNames.addAll(cached);
                continue;
            }
            try {
                List<StopLine> detailLines = getStopDetail(cityId, ns.sId);
                List<String> names = new ArrayList<String>();
                for (StopLine sl : detailLines) {
                    if (sl.name != null && !sl.name.isEmpty() && !names.contains(sl.name)) {
                        names.add(sl.name);
                    }
                }
                cachePutLines(key, names);
                ns.lineNames.addAll(names);
            } catch (Exception ignore) {
                // 单个站点补全失败不影响整个附近列表
            }
        }
        return out;
    }

    private static synchronized List<String> cacheGetLines(String key) {
        List<String> v = NEARBY_LINES_CACHE.get(key);
        return v == null ? null : new ArrayList<String>(v);
    }

    private static synchronized void cachePutLines(String key, List<String> names) {
        if (NEARBY_LINES_CACHE.size() > 300) {
            NEARBY_LINES_CACHE.clear();
        }
        NEARBY_LINES_CACHE.put(key, new ArrayList<String>(names));
    }

    // ------------------------------------------------------------------ 内部工具

    /** 发一次 action 请求并返回 jsonr 对象（status 必须为 "00"）。 */
    private JSONObject request(String handler, JSONObject params) throws Exception {
        String raw = Http.get(BASE + "/api/" + handler + "?" + query(params));
        String body = unwrap(raw);
        JSONObject root;
        try {
            root = new JSONObject(body);
        } catch (Exception e) {
            throw new ApiException("数据解析失败", e);
        }
        JSONObject jr = root.optJSONObject("jsonr");
        if (jr == null) {
            throw new ApiException("接口返回异常");
        }
        String status = str(jr, "status");
        if (!"00".equals(status)) {
            String msg = str(jr, "errmsg");
            if (msg.isEmpty()) {
                msg = "接口返回异常（" + status + "）";
            }
            throw new ApiException(msg);
        }
        return jr;
    }

    private JSONObject decryptData(JSONObject jr) throws Exception {
        JSONObject data = jr.optJSONObject("data");
        if (data == null) {
            throw new ApiException("接口无数据");
        }
        String enc = str(data, "encryptResult");
        if (enc.isEmpty()) {
            throw new ApiException("接口无数据");
        }
        try {
            return new JSONObject(Crypto.decrypt(enc));
        } catch (Exception e) {
            throw new ApiException("数据解密失败", e);
        }
    }

    private static String unwrap(String raw) {
        String t = raw == null ? "" : raw.trim();
        if (t.startsWith(PREFIX)) {
            t = t.substring(PREFIX.length());
        }
        if (t.endsWith(SUFFIX)) {
            t = t.substring(0, t.length() - SUFFIX.length());
        }
        return t.trim();
    }

    private static String query(JSONObject params) throws UnsupportedEncodingException {
        StringBuilder sb = new StringBuilder();
        JSONArray names = params.names();
        if (names == null) {
            return "";
        }
        for (int i = 0; i < names.length(); i++) {
            String k = names.optString(i);
            String v = params.optString(k, "");
            if (sb.length() > 0) {
                sb.append('&');
            }
            sb.append(URLEncoder.encode(k, "UTF-8")).append('=').append(URLEncoder.encode(v, "UTF-8"));
        }
        return sb.toString();
    }

    private static String str(JSONObject o, String key) {
        String v = o.optString(key, "");
        if (v == null || "null".equals(v)) {
            return "";
        }
        return v;
    }
}
