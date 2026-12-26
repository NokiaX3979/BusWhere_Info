package dev.nx.businfo.store;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

import dev.nx.businfo.model.Models.City;
import dev.nx.businfo.model.Models.FavoriteLine;
import dev.nx.businfo.model.Models.RecentItem;
import dev.nx.businfo.model.Models.SearchHistoryItem;

/**
 * 所有本地记忆都在 SharedPreferences（businfo_prefs）：
 * last_city / city_history（最近使用的 5 个城市）/ favorites / recent_items / search_history[cityId]
 * / use_location / auto_refresh / refresh_seconds / theme / bp_regions（巴士派迪地区表，手动更新后整体覆盖内置表）
 */
public final class Prefs {

    private static final String NAME = "businfo_prefs";
    private static final String K_CITY = "last_city";
    private static final String K_CITY_HISTORY = "city_history";
    private static final String K_FAV = "favorites";
    private static final String K_RECENT = "recent_items";
    private static final String K_HISTORY = "search_history";
    private static final String K_USE_LOC = "use_location";
    private static final String K_AUTO = "auto_refresh";
    private static final String K_SECONDS = "refresh_seconds";
    private static final String K_THEME = "theme";
    private static final String K_BP_REGIONS = "bp_regions";
    private static final String K_BP_REGIONS_TIME = "bp_regions_time";

    public static final String KIND_LINE = "line";
    public static final String KIND_STATION = "station";

    public static final int MAX_CITY_HISTORY = 5;
    public static final int MAX_FAVORITES = 50;
    public static final int MAX_RECENT = 20;
    public static final int MAX_HISTORY = 20;

    private Prefs() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    // ------------------------------------------------------------------ 上次城市

    public static City getCity(Context c) {
        String s = sp(c).getString(K_CITY, "");
        if (s == null || s.isEmpty()) {
            return null;
        }
        try {
            JSONObject o = new JSONObject(s);
            City city = new City();
            city.id = o.optString("id", "");
            city.name = o.optString("name", "");
            return city.id.isEmpty() ? null : city;
        } catch (Exception e) {
            return null;
        }
    }

    public static void setCity(Context c, String id, String name) {
        try {
            JSONObject o = new JSONObject();
            o.put("id", id);
            o.put("name", name);
            sp(c).edit().putString(K_CITY, o.toString()).apply();
        } catch (Exception ignore) {
        }
    }

    /** 最近使用的城市（最新在前，最多 5 条）；老版本升级上来还没有记录时，至少把当前城市算一条。 */
    public static List<City> getCityHistory(Context c) {
        List<City> out = new ArrayList<City>();
        JSONArray arr = readArray(c, K_CITY_HISTORY);
        for (int i = 0; i < arr.length() && out.size() < MAX_CITY_HISTORY; i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) {
                continue;
            }
            City city = new City();
            city.id = o.optString("id", "");
            city.name = o.optString("name", "");
            if (!city.id.isEmpty()) {
                out.add(city);
            }
        }
        if (out.isEmpty()) {
            City last = getCity(c);
            if (last != null) {
                out.add(last);
            }
        }
        return out;
    }

    /** 记一条最近使用的城市：放到最前、按 id 去重、最多 5 条。 */
    public static void addCityHistory(Context c, String id, String name) {
        if (id == null || id.isEmpty()) {
            return;
        }
        try {
            JSONArray out = new JSONArray();
            JSONObject first = new JSONObject();
            first.put("id", id);
            first.put("name", name == null ? "" : name);
            out.put(first);
            JSONArray old = readArray(c, K_CITY_HISTORY);
            for (int i = 0; i < old.length() && out.length() < MAX_CITY_HISTORY; i++) {
                JSONObject o = old.optJSONObject(i);
                if (o == null) {
                    continue;
                }
                String oid = o.optString("id", "");
                if (oid.isEmpty() || oid.equals(id)) {
                    continue;
                }
                out.put(o);
            }
            sp(c).edit().putString(K_CITY_HISTORY, out.toString()).apply();
        } catch (Exception ignore) {
        }
    }

    // ------------------------------------------------------------------ 收藏线路

    public static List<FavoriteLine> getFavorites(Context c, String cityId) {
        List<FavoriteLine> out = new ArrayList<FavoriteLine>();
        JSONArray arr = readArray(c, K_FAV);
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) {
                continue;
            }
            FavoriteLine f = new FavoriteLine();
            f.cityId = o.optString("cityId", "");
            f.lineId = o.optString("lineId", "");
            f.name = o.optString("name", "");
            f.startSn = o.optString("startSn", "");
            f.endSn = o.optString("endSn", "");
            if (cityId == null || cityId.equals(f.cityId)) {
                out.add(f);
            }
        }
        return out;
    }

    public static boolean isFavorite(Context c, String lineId) {
        for (FavoriteLine f : getFavorites(c, null)) {
            if (f.lineId.equals(lineId)) {
                return true;
            }
        }
        return false;
    }

    public static void addFavorite(Context c, FavoriteLine f) {
        List<FavoriteLine> all = getFavorites(c, null);
        JSONArray arr = new JSONArray();
        arr.put(favoriteJson(f));
        int count = 1;
        for (FavoriteLine x : all) {
            if (x.lineId.equals(f.lineId)) {
                continue;
            }
            if (count >= MAX_FAVORITES) {
                break;
            }
            arr.put(favoriteJson(x));
            count++;
        }
        sp(c).edit().putString(K_FAV, arr.toString()).apply();
    }

    public static void removeFavorite(Context c, String lineId) {
        List<FavoriteLine> all = getFavorites(c, null);
        JSONArray arr = new JSONArray();
        for (FavoriteLine x : all) {
            if (!x.lineId.equals(lineId)) {
                arr.put(favoriteJson(x));
            }
        }
        sp(c).edit().putString(K_FAV, arr.toString()).apply();
    }

    private static JSONObject favoriteJson(FavoriteLine f) {
        JSONObject o = new JSONObject();
        try {
            o.put("cityId", f.cityId);
            o.put("lineId", f.lineId);
            o.put("name", f.name);
            o.put("startSn", f.startSn);
            o.put("endSn", f.endSn);
        } catch (Exception ignore) {
        }
        return o;
    }

    // ------------------------------------------------------------------ 最近使用

    public static void addRecent(Context c, String kind, String cityId, String id, String name, String sub) {
        if (id == null || id.isEmpty()) {
            return;
        }
        JSONArray old = readArray(c, K_RECENT);
        JSONArray arr = new JSONArray();
        try {
            JSONObject n = new JSONObject();
            n.put("kind", kind);
            n.put("cityId", cityId);
            n.put("id", id);
            n.put("name", name == null ? "" : name);
            n.put("sub", sub == null ? "" : sub);
            arr.put(n);
        } catch (Exception ignore) {
        }
        int count = 1;
        for (int i = 0; i < old.length() && count < MAX_RECENT; i++) {
            JSONObject o = old.optJSONObject(i);
            if (o == null) {
                continue;
            }
            if (kind.equals(o.optString("kind", "")) && id.equals(o.optString("id", ""))) {
                continue;
            }
            arr.put(o);
            count++;
        }
        sp(c).edit().putString(K_RECENT, arr.toString()).apply();
    }

    public static List<RecentItem> getRecent(Context c, String cityId) {
        List<RecentItem> out = new ArrayList<RecentItem>();
        JSONArray arr = readArray(c, K_RECENT);
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) {
                continue;
            }
            RecentItem r = new RecentItem();
            r.kind = o.optString("kind", "");
            r.cityId = o.optString("cityId", "");
            r.id = o.optString("id", "");
            r.name = o.optString("name", "");
            r.sub = o.optString("sub", "");
            if (cityId == null || cityId.equals(r.cityId)) {
                out.add(r);
            }
        }
        return out;
    }

    public static void removeRecent(Context c, String kind, String id) {
        JSONArray old = readArray(c, K_RECENT);
        JSONArray arr = new JSONArray();
        for (int i = 0; i < old.length(); i++) {
            JSONObject o = old.optJSONObject(i);
            if (o == null) {
                continue;
            }
            if (kind.equals(o.optString("kind", "")) && id.equals(o.optString("id", ""))) {
                continue;
            }
            arr.put(o);
        }
        sp(c).edit().putString(K_RECENT, arr.toString()).apply();
    }

    // ------------------------------------------------------------------ 搜索历史（按城市）

    private static JSONObject historyRoot(Context c) {
        String s = sp(c).getString(K_HISTORY, "{}");
        try {
            return new JSONObject(s == null ? "{}" : s);
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    public static List<SearchHistoryItem> getHistory(Context c, String cityId) {
        List<SearchHistoryItem> out = new ArrayList<SearchHistoryItem>();
        JSONArray arr = historyRoot(c).optJSONArray(cityId);
        if (arr == null) {
            return out;
        }
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) {
                continue;
            }
            SearchHistoryItem h = new SearchHistoryItem();
            h.kind = o.optString("kind", "");
            h.id = o.optString("id", "");
            h.name = o.optString("name", "");
            h.startSn = o.optString("startSn", "");
            h.endSn = o.optString("endSn", "");
            // 旧版按关键词存的记录（只有 kw 字段）直接忽略
            if (!h.kind.isEmpty() && !h.id.isEmpty() && !h.name.isEmpty()) {
                out.add(h);
            }
        }
        return out;
    }

    /** 只有用户点了搜索结果（线路 / 站点）才记一条；同一条目移到最前，每城最多 20 条。 */
    public static void addHistory(Context c, String cityId, String kind, String id, String name, String startSn, String endSn) {
        if (kind == null || kind.isEmpty() || id == null || id.isEmpty() || name == null || name.isEmpty()
                || cityId == null || cityId.isEmpty()) {
            return;
        }
        JSONObject root = historyRoot(c);
        JSONArray old = root.optJSONArray(cityId);
        if (old == null) {
            old = new JSONArray();
        }
        JSONArray arr = new JSONArray();
        try {
            JSONObject n = new JSONObject();
            n.put("kind", kind);
            n.put("id", id);
            n.put("name", name);
            n.put("startSn", startSn == null ? "" : startSn);
            n.put("endSn", endSn == null ? "" : endSn);
            arr.put(n);
        } catch (Exception ignore) {
        }
        int count = 1;
        for (int i = 0; i < old.length() && count < MAX_HISTORY; i++) {
            JSONObject o = old.optJSONObject(i);
            if (o == null) {
                continue;
            }
            if (kind.equals(o.optString("kind", "")) && id.equals(o.optString("id", ""))) {
                continue;
            }
            arr.put(o);
            count++;
        }
        try {
            root.put(cityId, arr);
        } catch (Exception ignore) {
        }
        sp(c).edit().putString(K_HISTORY, root.toString()).apply();
    }

    public static void removeHistory(Context c, String cityId, String kind, String id) {
        JSONObject root = historyRoot(c);
        JSONArray old = root.optJSONArray(cityId);
        if (old == null) {
            return;
        }
        JSONArray arr = new JSONArray();
        for (int i = 0; i < old.length(); i++) {
            JSONObject o = old.optJSONObject(i);
            if (o == null) {
                continue;
            }
            if (kind.equals(o.optString("kind", "")) && id.equals(o.optString("id", ""))) {
                continue;
            }
            arr.put(o);
        }
        try {
            root.put(cityId, arr);
        } catch (Exception ignore) {
        }
        sp(c).edit().putString(K_HISTORY, root.toString()).apply();
    }

    public static void clearHistory(Context c, String cityId) {
        JSONObject root = historyRoot(c);
        root.remove(cityId);
        sp(c).edit().putString(K_HISTORY, root.toString()).apply();
    }

    // ------------------------------------------------------------------ 设置项

    public static boolean isUseLocation(Context c) {
        return sp(c).getBoolean(K_USE_LOC, false);
    }

    public static void setUseLocation(Context c, boolean v) {
        sp(c).edit().putBoolean(K_USE_LOC, v).apply();
    }

    public static boolean isAutoRefresh(Context c) {
        return sp(c).getBoolean(K_AUTO, true);
    }

    public static void setAutoRefresh(Context c, boolean v) {
        sp(c).edit().putBoolean(K_AUTO, v).apply();
    }

    public static int getRefreshSeconds(Context c) {
        int s = sp(c).getInt(K_SECONDS, 15);
        if (s < 1) {
            s = 1;
        }
        if (s > 120) {
            s = 120;
        }
        return s;
    }

    public static void setRefreshSeconds(Context c, int s) {
        if (s < 1) {
            s = 1;
        }
        if (s > 120) {
            s = 120;
        }
        sp(c).edit().putInt(K_SECONDS, s).apply();
    }

    /** 主题：默认深色（全黑 Holo），可选浅色。 */
    public static boolean isDarkTheme(Context c) {
        return !"light".equals(sp(c).getString(K_THEME, "dark"));
    }

    public static void setDarkTheme(Context c, boolean dark) {
        sp(c).edit().putString(K_THEME, dark ? "dark" : "light").apply();
    }

    // ------------------------------------------------------------------ 巴士派迪地区表

    /** 手动更新过的地区表原文（JSON）；没更新过返回空串，调用方回退到内置 assets/regions.json。 */
    public static String getBuspediaRegions(Context c) {
        return sp(c).getString(K_BP_REGIONS, "");
    }

    public static long getBuspediaRegionsTime(Context c) {
        return sp(c).getLong(K_BP_REGIONS_TIME, 0);
    }

    public static void setBuspediaRegions(Context c, String json, long time) {
        sp(c).edit().putString(K_BP_REGIONS, json).putLong(K_BP_REGIONS_TIME, time).apply();
    }

    // ------------------------------------------------------------------ 工具

    private static JSONArray readArray(Context c, String key) {
        String s = sp(c).getString(key, "[]");
        try {
            return new JSONArray(s == null ? "[]" : s);
        } catch (Exception e) {
            return new JSONArray();
        }
    }
}
