package dev.nx.businfo.core;

import android.content.Context;
import android.net.Uri;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;

import dev.nx.businfo.api.ApiException;
import dev.nx.businfo.api.Http;
import dev.nx.businfo.store.Prefs;

/**
 * 巴士派迪（buspedia.top）：
 * - 车次号 -> 搜索页 URL（交给系统浏览器打开，不套 WebView）；
 * - 车来了 cityId -> buspedia regionId 的映射表：默认读内置的 assets/regions.json；
 *   用户在设置页手动“更新巴士派迪地区数据”后，用拉到的完整表整体覆盖（存 SharedPreferences，
 *   之后优先用它；内置表保持不变，作为回退）。
 */
public final class BusPedia {

    public static final String SEARCH_BASE = "https://buspedia.top/search";
    /** GitHub 仓库里的 regions.json；只在用户点“更新巴士派迪地区数据”时访问一次。 */
    public static final String REGIONS_URL =
            "https://raw.githubusercontent.com/NokiaX3979/BusWhere_Info/refs/heads/main/update/regions.json";

    private static final String ASSET_NAME = "regions.json";

    /** 当前生效的表（内置或已更新），首次使用时加载。 */
    private static Map<String, Integer> table;
    private static int version;
    private static String updated = "";
    private static boolean fromRemote;
    private static long fetchedAt;

    private BusPedia() {
    }

    /** 当前地区表的信息（设置页展示用）。 */
    public static final class Info {
        public int version;
        public String updated = "";
        public int count;
        public boolean fromRemote;
        public long fetchedAt;
    }

    // ------------------------------------------------------------------ 映射表

    public static Info getInfo(Context ctx) {
        ensureLoaded(ctx);
        synchronized (BusPedia.class) {
            Info info = new Info();
            info.version = version;
            info.updated = updated;
            info.count = table == null ? 0 : table.size();
            info.fromRemote = fromRemote;
            info.fetchedAt = fetchedAt;
            return info;
        }
    }

    /** 当前城市对应的 buspedia 地区 id；没有映射返回 0（搜索时不带 region）。 */
    public static int getRegionId(Context ctx, String cityId) {
        if (cityId == null || cityId.isEmpty()) {
            return 0;
        }
        ensureLoaded(ctx);
        synchronized (BusPedia.class) {
            Integer v = table == null ? null : table.get(cityId);
            return v == null ? 0 : v;
        }
    }

    private static void ensureLoaded(Context ctx) {
        synchronized (BusPedia.class) {
            if (table != null) {
                return;
            }
            Context app = ctx.getApplicationContext();
            // 1) 用户手动更新过的表（整体覆盖内置表）
            String saved = Prefs.getBuspediaRegions(app);
            if (saved != null && !saved.isEmpty() && apply(saved, true, Prefs.getBuspediaRegionsTime(app))) {
                return;
            }
            // 2) 内置表（assets/regions.json）
            String asset = readAsset(app, ASSET_NAME);
            if (asset != null && apply(asset, false, 0)) {
                return;
            }
            // 3) 兜底：空表（只是搜索不带 region，不影响能不能搜到）
            table = new HashMap<String, Integer>();
            version = 0;
            updated = "";
            fromRemote = false;
            fetchedAt = 0;
        }
    }

    /** 解析并替换当前表；格式不合法返回 false 且不动旧表。 */
    private static boolean apply(String json, boolean remote, long time) {
        try {
            JSONObject root = new JSONObject(json);
            JSONObject mapObj = root.optJSONObject("map");
            if (mapObj == null || mapObj.length() == 0) {
                return false;
            }
            Map<String, Integer> m = new HashMap<String, Integer>();
            Iterator<String> keys = mapObj.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                int v = mapObj.optInt(k, -1);
                if (!validCityId(k) || v <= 0 || v > 1000000) {
                    return false;
                }
                m.put(k, v);
            }
            table = m;
            version = root.optInt("version", 0);
            updated = root.optString("updated", "");
            fromRemote = remote;
            fetchedAt = time;
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean validCityId(String k) {
        if (k == null || k.isEmpty() || k.length() > 8) {
            return false;
        }
        for (int i = 0; i < k.length(); i++) {
            char c = k.charAt(i);
            if (!(c >= '0' && c <= '9') && !(c >= 'a' && c <= 'z') && !(c >= 'A' && c <= 'Z')) {
                return false;
            }
        }
        return true;
    }

    private static String readAsset(Context app, String name) {
        InputStream in = null;
        try {
            in = app.getAssets().open(name);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) {
                bos.write(buf, 0, n);
            }
            return new String(bos.toByteArray(), "UTF-8");
        } catch (Exception e) {
            return null;
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Exception ignore) {
                }
            }
        }
    }

    /**
     * 设置页“更新巴士派迪地区数据”：阻塞拉取 REGIONS_URL，校验通过后整体覆盖当前表并持久化。
     * 失败抛异常（网络问题或格式不对），旧表保持不变。
     */
    public static Info update(Context ctx) throws Exception {
        Context app = ctx.getApplicationContext();
        String raw;
        try {
            raw = Http.get(REGIONS_URL);
        } catch (IOException e) {
            throw new ApiException("更新失败：无法连接更新地址（" + e.getMessage() + "）", e);
        }
        if (raw == null || raw.trim().isEmpty()) {
            throw new ApiException("更新失败：更新地址返回为空");
        }
        synchronized (BusPedia.class) {
            long now = System.currentTimeMillis();
            if (!apply(raw.trim(), true, now)) {
                throw new ApiException("更新失败：地区数据格式不正确");
            }
            Prefs.setBuspediaRegions(app, raw.trim(), now);
            Info info = new Info();
            info.version = version;
            info.updated = updated;
            info.count = table.size();
            info.fromRemote = true;
            info.fetchedAt = now;
            return info;
        }
    }

    // ------------------------------------------------------------------ 车次号 -> 搜索 URL

    /**
     * 规范化车次号作为搜索关键词：
     * - 车牌形态（汉字 + 字母 + 4~6 位字母数字，如 闽A07863D、鲁B 00970D）：去掉空白后在第二个字符后插一个空格
     *   （buspedia 车牌统一存成“闽A 07863D”，不带空格搜不到）；
     * - 纯数字自编号（309、47252）、内部号（000000A360）等原样返回（只去掉首尾空白）。
     */
    public static String normalizeLicence(String licence) {
        if (licence == null) {
            return "";
        }
        String s = licence.trim();
        StringBuilder compact = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!Character.isWhitespace(c) && c != '·' && c != '-' && c != '•') {
                compact.append(c);
            }
        }
        if (compact.length() >= 6 && compact.length() <= 9) {
            char c0 = compact.charAt(0);
            char c1 = compact.charAt(1);
            boolean plate = c0 >= 0x4E00 && c0 <= 0x9FFF && c1 >= 'A' && c1 <= 'Z';
            for (int i = 2; i < compact.length() && plate; i++) {
                char c = compact.charAt(i);
                if (!(c >= '0' && c <= '9') && !(c >= 'A' && c <= 'Z')) {
                    plate = false;
                }
            }
            if (plate) {
                String up = compact.toString().toUpperCase(Locale.US);
                return up.substring(0, 2) + " " + up.substring(2);
            }
        }
        return s;
    }

    /** 搜索页 URL：name=<规范化车次号>&filter=v[&region=<映射id>]。 */
    public static String searchUrl(Context ctx, String cityId, String licence) {
        String name = normalizeLicence(licence);
        Uri.Builder b = Uri.parse(SEARCH_BASE).buildUpon();
        b.appendQueryParameter("name", name);
        b.appendQueryParameter("filter", "v");
        int region = getRegionId(ctx, cityId);
        if (region > 0) {
            b.appendQueryParameter("region", String.valueOf(region));
        }
        return b.build().toString();
    }

    /** 时间戳格式化为“yyyy-MM-dd HH:mm”。 */
    public static String formatTime(long millis) {
        if (millis <= 0) {
            return "";
        }
        return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date(millis));
    }
}
