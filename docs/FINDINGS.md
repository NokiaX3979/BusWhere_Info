# 发现 / 调研记录

> 这里放接口调研结论、踩过的坑和实测记录（包括已实现和已放弃的）；当前实现方案以 `docs/DESIGN.md` 为准。

## 1. 附近线路接口踩坑：`lines` 只给前两个站 + 坐标 `gpstype`（0.85 / 0.11.8）

- **只给前两个站返回 `lines`**：`bus/stop!encryptedNearlines.action` 返回 6 个附近站点，只有前 2 个站点的 `lines[]` 有数据，后 4 个 `lines` 为空、`allLineSize=0`（网页版也是这样）；点进站点详情（`bus/stop!encryptedStnDetail.action`）却能看到完整线路。试过给附近接口加 `needAllLines / allLines / lineLimit / lineSize / moreLines / showAllLine / reqSrc / count` 等参数，均无效。
  - 处理（0.85）：`ChelaileApi.getNearby` 里对 `lineNames` 为空的站点逐个调 `getStopDetail` 提取线路名（按名字去重）补回，并按 `cityId|sId` 在内存里缓存（>300 条清空），避免每 15s 轮询都重复请求 4 次；单个站点补全失败不影响整个列表。实测荆州/成都后 4 个站都能补齐（如“大庆路菜场 → 航天科工3-2号线”“南门大桥 → 340/343/35/82/93/…”）。
- **坐标 `gpstype`（0.11.8 修）**：`encryptedNearlines` 的 `gpstype` 决定传入坐标的坐标系——`wgs`=WGS84（服务端换算）、`gcj`=GCJ-02、`1`/`0`/`2`=BD09（百度坐标）。**线路详情站点返回的 `lat/lng` 其实是 BD09**（`gcj2bd(wgs2gcj(wgsLat/wgsLng))` 与 `lat/lng` 逐位相等），`wgsLat/wgsLng` 才是 WGS84。设备定位是 WGS84，所以必须传 `gpstype=wgs`；之前传 `1` 等于把 WGS 当 BD09，距离/排序偏约 1.2km。
  - 荆州实测（金源世纪城公交场站）：站点 WGS 坐标 + `wgs` → 该站 0m；+ `1` → 1km 多外的别的站；站点 BD09 坐标 + `1` → 0m；GCJ 坐标 + `gcj` → 0m。

## 2. 巴士派迪（buspedia.top）搜索页接入（0.10 实现）

- 站点：`https://buspedia.top`，爱好者维护的公交维基（Nuxt 3 + Vuetify 3 的纯前端 SPA，内容全部由浏览器端 JS 渲染，直接抓 HTML 只有壳）。数据接口在 `https://api.buspedia.top/`，响应为 `BDO1` 开头的二进制（XOR，密钥 = 请求头 `Client-Id`，缺省为 `\0`），文本字段还做了混淆（解密后中文和短 id 仍是乱的），且游客限流 20 次/分；**不适合在 App 里直接调接口**，正确做法是交给浏览器打开网页。
- 搜索页参数（`/search`）：
  - `name`：关键词，必填，子串匹配（匹配车牌 `regist`、自编号 `no`、公司、线路名等）。**车牌必须带空格**：`name=吉B B8301` 有结果，`name=吉BB8301` 无结果；只给 `name=B8301` 也能命中多辆车。
  - `filter`：分类，`a`=全部（默认，URL 里省略）、`v`=车辆、`l`=线路、`c`=公司、`m`=车型。
  - `region`：限定地区，可选，数字地区 id（`120`=吉林市、`36`=北京市、`211`=青岛市、`188`=福州市、`261`=长沙市、`317`=成都市、`254`=荆州市、`11`=香港…）。**只影响排序/高亮，不过滤**：该地区的结果 `region_match=true` 排最前，其余仍显示但变灰（`region-outside`）；不传时全国结果按相关度排。例：`https://buspedia.top/search?name=鲁B%2000970D&filter=v&region=211` → 唯一命中“鲁B 00970D 青岛公交集团 / DD928”。
  - 每类结果上限：车辆 36（含历史 `vh` 也占 36）、线路 18、车型 36、公司 18，超出显示“共发现超过 N 条记录…”。
- 车辆详情链接 `/bus/<id>`：`id` 是 buspedia 数据库的随机短 id（如 `s3rukq`、`uf8wg6m`，6~8 位 0-9a-z），**与车牌/自编号无关，不是编码，也无法由车牌算出**（md5/sha1 车牌都推不出；`/bus/吉B B8301` 直接访问会跳回首页）。同一辆车 id 稳定（多次搜索都是 `s3rukq`）；历史车辆返回 `id=uid-xxxxx-nnnnnn` 但链接取 `uid`。线路/地区/车型同理（`/line/egvtys`、`/region/120`）。所以 App 无法拼详情页 URL，只能搜索。
- 车来了 `licence` 的形态（决定搜索词）：纯数字自编号（`309`、`47252`）、无空格车牌（`闽A07863D`、`鲁B00970D`）、内部号（`000000A360`）、空（上海/合肥）。车牌格式规则：`^[汉字][A-Z][A-Z0-9]{4,6}$` → 去掉空白后在**第 2 个字符后插一个空格**再搜（实测 `闽A 07863D`、`鲁B 00970D` 唯一命中）；其余原样搜。纯数字自编号容易命中多条（`309` 命中 72 条被截断为 36 条并提示），带 `region` 可把本地结果排前（`309`+`region=210` 济南结果在前）。
- 城市 → region 映射：buspedia 地区列表页 `/region` 有 395 个地区（地级市/自治州/盟/地区 + 港澳台），车来了 `/wwd/ncitylist` 有 476 个城市；按 `名称 / 名称+市 / +盟 / +地区 / 前缀` 匹配能对上 **285** 个（北京 027→36、青岛 009→211、济南 041→210、福州 047→188、长沙 066→261、成都 007→317、吉林 073→120、香港 085→11、荆州 331→254…）。剩下 191 个是县级市/区（义乌、滕州、仁寿、双流…），buspedia 没有对应地区条目 → 不带 `region` 即可（不影响能否搜到，只影响本地排序）。映射表由 `tools/gen_buspedia_regions.py` 离线生成成 `regions.json`（`{version, updated, map:{cityId:regionId}}`，约 4KB）：一份打进 `app/src/main/assets/regions.json` 作内置表，一份 `dist/regions.json` 提交到 GitHub 仓库 `NokiaX3979/BusWhere_Info` 的 `update/regions.json` 供手动更新（已提交，4013 字节，version 1，updated 2026-12-25）。
- App 内实现（0.10）：
  - **只在 LineActivity**：顶部“我的车站”最近三辆的车次号（单独蓝色加粗 TextView，可点）、“该站车辆”弹框里每行（点车次号）；站点行右侧摘要仍是点开弹框；StopActivity 不做搜索。
  - 点车次号弹 `AlertDialog`，标题 = 车次号本身，三个选项：**巴士派迪搜索** / **复制车次号** / **即将到站时提醒**（未来规划，先预留入口，点了 toast“即将到站提醒功能开发中，敬请期待”）。
  - “巴士派迪搜索”用系统默认浏览器打开 `https://buspedia.top/search?name=<规范化车次号>&filter=v[&region=<映射id>]`（`Intent.ACTION_VIEW`，`ActivityNotFoundException` 时 toast）；**不用 App 内 WebView**（Nuxt 3/Vuetify 3 需要现代内核，Android 4.4 自带浏览器跑不了）。
  - “复制车次号”写 `ClipboardManager`（API 19 可用）并 toast；车次号为空时该文本不可点。
  - 搜不到时由 buspedia 页面自己提示“没有找到与 X 相关的结果”，App 不额外处理。
  - **地区表更新**：`BusPedia.REGIONS_URL = https://raw.githubusercontent.com/NokiaX3979/BusWhere_Info/refs/heads/main/update/regions.json`；App **不自动更新**，只在设置页点“更新巴士派迪地区数据”时拉取，校验通过（`map` 非空、key 1~8 位字母数字、value 1~1000000，任何一条不合法整份拒绝）后**整体覆盖**当前表并写 `bp_regions`/`bp_regions_time`；加载优先级 `bp_regions` → `assets/regions.json` → 空表；失败 toast 提示并保留旧表。
  - 真机（0.10，太原 18 路）确认：该站车辆弹框可点、菜单标题为车次号、三项正常、第 3 项 toast 正常；首页 3 Tab 正常。

## 3. 已放弃：路线规划（换乘）（0.10 决定不做）

- 结论：**不做路线规划（换乘）**。车来了网页版的换乘规划逻辑太差，给出的方案还不如用户自己用其他地图软件（高德 / 百度等）导航规划，因此首页不保留“路线规划”Tab，App 内也不再提供任何换乘 / 路径规划入口，导航规划交给专门的地图软件。
- 处理：0.10 删除了首页第 4 个 Tab（`RoutePlanFragment`、`fragment_route_plan.xml`、`activity_main.xml` 的 `page_3` 及字符串 `tab_plan` / `route_plan_title` / `route_plan_desc`）；之前记在本文件里的换乘接口调研（`transfer/transit!integrate.action`、`bus/query!searchMore.action`、`bus/line!encryptedTsfRealInfos.action` 等）已整节删除，不再维护、不再接入。

## 4. 车辆字段语义：`order` 是“正开往的站”，`state` 区分到站/在途（2026-12-25 实测，0.11 起按此显示）

- 带 `targetOrder=2` 请求成都 1 路：`order=2, state=0` 的车 `travels[0].travelTime=107s`（到 2 站的秒数）；`order=11` 的车到 11 站 39s → **`order` 是车正开往/即将到达的站序**，不是刚过的站。
- `state=1`：到站，`distanceToSc=0`；`state=0`：行驶中，车在 `order−1` 与 `order` 之间，`distanceToSc` 是距 `order` 站剩余米数（荆州 10 路：state=1 的车 order 即所在站且 dist=0；state=0 的车 order=14 dist=375 等）。
- 站点 `distanceToSp` = 从上一站到本站的距离。
- 显示规则：`bus.order == s.order && state==1` 为到站车（站名右侧）；`state!=1 && order==o` 为开往 o 站的在途车（放在 o 站前一行的行底在途条）。站点坐标 `lat/lng` 是 BD09、`wgsLat/wgsLng` 是 WGS84（见第 1 节）。

## 5. `RotateDrawable.setDrawable` 是 API 21+（Android 4.4 点刷新闪退，0.11.6 修复）

- 4.4 真机 logcat：`NoSuchMethodError: android.graphics.drawable.RotateDrawable.setDrawable` at `RefreshSpinner.applySpinning`。
- `data/api-versions.xml`：`RotateDrawable` 类 since 1，但 `setDrawable` since 21 / removed 23（23 起继承自 `DrawableWrapper`，`DrawableWrapper` since 23）；API 19 上只有 XML `<rotate>` + `setLevel()`，Java 侧没有任何设置方法。
- 修复：自写 `ui/view/RotatingDrawable`（`Canvas.rotate` 绕中心按 level 旋转，转发 alpha/colorFilter/state/tint），`RefreshSpinner` 改用它，不依赖 API 21+ 方法；首页、线路详情、站点详情的刷新转圈在 4.4 与高版本上一致。

## 6. 运行时内存实测（2026-12-27，Android 14 / 魅族 21 Pro，0.12.1）

- 冷启动首页：TOTAL PSS 52.2 MB（Java Heap 2.5、Native Heap 10.4、Graphics 32.4（全屏 EGL 缓冲，912×2128×4 ≈ 7.8MB/块）、Code 2.2；Views 145、Activities 1）。
- 打开线路详情：PSS 51.9 MB（Java 4.1、Native 13.8；Views 283、Activities 2）。
- 连续进出线路详情 20 次（不等 GC）：PSS 峰值 ~85 MB、Java 16.4 MB、Native 26~29 MB、Activities 12、Views 1663——是还没被 GC 回收的 Activity 对象及其原生资源（每个 Activity 约 1 MB 原生资源），不是泄漏。
- 等 ~30 秒 GC 后：Activities 1、Views 145、Java 2.7 MB、Native Alloc 16.5 MB（冷启动 15.7 MB）、PSS 34.7~38.6 MB；Native 的 PSS 偏高主要是分配器留着的 free 页（Heap Size 42 MB / Free 20 MB）。
- 结论：无泄漏，自身 Java 堆 2.5~4 MB；可选优化：`LineActivity.getView` 每次 bind 新建 `StationIndicatorDrawable`（4 个 Paint）+ `Seg`/`ArrayList`，每 15s 刷新重绑可见 10 行，可改为复用降低 GC 抖动。
