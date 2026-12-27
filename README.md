# 车辆信息（dev.nx.businfo）

Android 4.4.4（API 19）起可用的原生 Holo 风格公交到站查询 App，直连车来了 H5 接口，不套 WebView，零第三方依赖。
设计文档见 [docs/DESIGN.md](docs/DESIGN.md)，接口/页面调研与踩坑记录见 [docs/FINDINGS.md](docs/FINDINGS.md)，版本记录见 [CHANGELOG.md](CHANGELOG.md)。

- 应用名：车辆信息　包名：`dev.nx.businfo`
- minSdk 19 / targetSdk 26 / compileSdk 34
- 当前版本：**0.12.2**（versionCode 27）
- **版本规则**：大功能 / 重要修复版本号 +0.1（0.4…0.12）；小功能增强、小修补不 +0.1（如 0.8 → 0.83、0.10 → 0.10.2、0.11 → 0.11.8）；每次发版 versionCode 仍 +1

## 仓库结构

整个 `D:\project\BusWhere` 就是仓库根目录（不是只传 `app/src/main`，那只是 Android 源码部分）。除特别注明外均入库；`build/`、`.workbuddy-ai/`、`dist/*.apk`、`dist/*.idsig` 由 `.gitignore` 忽略，APK 分发走 GitHub Releases（附 `dist/车辆信息-<版本>.apk`）。

```
BusWhere/                          （仓库根）
├─ README.md  CHANGELOG.md  LICENSE  .gitignore
├─ build.gradle  settings.gradle  gradle.properties   （Android Studio 工程配置；无 Gradle 时用 tools/build_apk.sh）
├─ app/
│  ├─ build.gradle
│  └─ src/main/
│     ├─ AndroidManifest.xml
│     ├─ java/dev/nx/businfo/
│     │  ├─ api/    Crypto(签名+MD5+AES)  Tls12  Http  ChelaileApi  ApiException
│     │  ├─ core/   ArrivalFormatter(到站/车次号/路况色)  Poller(轮询+退避)  Locator  Perm  Ui  BusPedia(车次号搜索/地区表)
│     │  ├─ model/  Models（全部数据模型）
│     │  ├─ store/  Prefs
│     │  └─ ui/     BaseActivity  MainActivity  CityActivity  SearchActivity  LineActivity
│     │             StopActivity  TimetableActivity  SettingsActivity  Refreshable
│     │             fragment/ BaseListFragment FavoriteFragment RecentFragment NearbyFragment
│     │             view/ SwipePager  RefreshSpinner  RotatingDrawable  StationIndicatorDrawable
│     ├─ assets/   regions.json（内置巴士派迪地区表）
│     └─ res/       layout / values(attrs/styles/colors/strings) / drawable-*dpi(ic_bus) / mipmap-*dpi
├─ tools/          build_apk.sh  strip_method_parameters.py  copy_cn_name.py  make_icons.py  make_bus_icon.py  gen_buspedia_regions.py  debug.keystore（签名密钥，固定不变才能覆盖安装）
├─ docs/           DESIGN.md（当前实现说明）  FINDINGS.md（调研/踩坑/实测）
├─ dist/           regions.json（巴士派迪地区表）；APK/idsig 本地产物不入库
└─ update/         regions.json（与 dist/regions.json 同内容，供 BusWhere_Info 仓库的 update/regions.json 使用）
```

## 已实现（0.12.2）

- 启动：读不到 `last_city`（首次安装 / 重装 / 清应用数据）直接弹城市选择页，选完才进首页
- 首页 3 个 Tab（Holo ActionBar Tabs，跟手左右滑动 + 惯性翻页）：**收藏线路**（默认）/ **最近使用** / **附近线路**；整体深色 Holo 主题（全黑底 + Holo 蓝/白），设置页可切浅色
- 不做路线规划（换乘）：车来了网页版换乘规划逻辑太差，不如用其他地图软件导航，首页不保留入口（见 `docs/DESIGN.md` 第 9 节）
- 收藏线路：线路详情 ActionBar 星标关注 / 取消；首页点击进入，长按弹确认框（标题 = 线路名，左“确认”/右“取消”）取消关注；只存 id 和名称，不缓存线路数据
- 最近使用：打开过的线路和站点（共用 20 条，按 `kind + id` 去重，只显示当前城市），长按弹确认框（左“删除”/右“取消”）
- 附近线路：受"使用位置"开关控制（默认关）；开启后走权限分支（6.0+ 运行时申请，4.4 安装时授予）→ 定位 → 附近站点列表
- 城市选择：使用位置开关 + 定位城市（`ncitylist` 带 `lat/lng/gpstype=wgs`，`isGpsCity=1 且 isSupport=1` 才可用，点"使用"才切换）+ 历史城市（最近 5 条）/ 热门城市 / 全部城市（按拼音首字母分组头）+ 过滤 + 右侧 A-Z 字母索引（跳到分组头）
- 搜索：线路 / 站点分组结果；输入框为空显示**当前城市**的搜索历史（只记点选过的线路/站点，点条目直接打开详情），每条右侧"✕"删单条，最下方居中"清除搜索记录"清空当前城市
- 线路详情：进入时自动定位最近的车站（使用位置开着 + 有权限 + 未带目标站；≤2km 自动设为我的车站，15s 超时，换向不重算）；换向保留“我的车站”（按站名在对向线路找回，找不到保持未选）；ActionBar 星标/时钟（发车时间预测）/刷新；顶部"我的车站"最近三辆车（`车次号 时间-距离,几站`，点车次号弹菜单）；站点列表圆点靠行顶与站名对齐、左侧竖线按路况着色（畅通/缓慢/拥堵/不停靠灰，行顶 14dp 尾巴按 56dp 估算 + 7dp 分块），站名下方显示"该站不停靠"/"临时停靠"标签（点"该站不停靠"的站提示 `fakeDesc`）；到站车辆（`state=1`）在站名右侧标公交车图标 + 车次号（最多 3 个 + `+N`，点开看全部），在途车辆（`state!=1`）在开往站的前一行行底在途条显示（同样只显示车次号，点开“在途车辆 · 开往 X”）；点站点行设为我的车站并重新请求；按 `line.state` 降级文案
- 站点详情：经过线路 + 到站摘要；点线路进线路详情并定位到该站
- 车次号菜单（线路详情）：点顶部最近三辆或“该站车辆”弹框里的车次号 → 标题为车次号的菜单：巴士派迪搜索（系统浏览器打开 buspedia.top 搜索页）/ 复制车次号 / 即将到站时提醒（占位）
- 设置页：主题（深色全黑 / 浅色）、使用位置（默认关）、自动刷新车辆信息（默认开 + 15 秒，滑块 1~120 秒）、巴士派迪地区数据（只有“更新巴士派迪地区数据”按钮 + 下方三行状态：更新于 / 数据日期 / 城市个数，不自动更新），即改即存
- 自动刷新：仅前台、仅当前页面，间隔取设置值；关闭后只保留手动刷新；失败按间隔翻倍退避（封顶 120s）
- 记忆（SharedPreferences `businfo_prefs`）：`last_city` / `city_history`（最近 5 个城市）/ `favorites` / `recent_items` / `search_history[cityId]` / `theme` / `use_location` / `auto_refresh` / `refresh_seconds` / `bp_regions` + `bp_regions_time`（手动更新后的巴士派迪地区表）

## 构建

本机没有 Gradle，用 `tools/build_apk.sh` 直接调用 `D:\soft` 下的 build-tools 34 出包：

```bash
bash tools/build_apk.sh
# 产物：dist/车辆信息-0.12.2.apk（同内容英文名 dist/businfo-0.12.2.apk）
```

依赖（可用环境变量 `SDK_BT` / `ANDROID_JAR` / `JAVA_HOME` 覆盖）：

- build-tools 34：`D:\soft\android-14`（aapt2 / zipalign / lib/d8.jar / lib/apksigner.jar）
- 平台：`D:\soft\platform34b\android-34\android.jar`
- JDK：Zulu 21

说明：

- 签名用的是 `tools/debug.keystore`（自动生成，alias `androiddebugkey`，密码 `android`），v1 + v2 + v3。
- `tools/strip_method_parameters.py`（D8 崩溃的来龙去脉）：
  - JDK 21 起，javac 会给匿名内部类构造器 / 桥接方法的合成参数写 `MethodParameters` 属性，参数名是空的（class 文件里是 `<no name> final mandated`，JVM 规范允许）；JDK 17 及更早不会写。
  - build-tools 34.0.0 自带的 D8（R8 8.2.2-dev）读这个属性时默认参数名非空，对 null 调 `String.length()` 直接 NPE（`com.android.tools.r8.graph.u2.<init>`）。这是 D8 的 bug，任何带匿名类的 Java 代码用 JDK 21+ 编译都会中招。
  - 本机实测：javac 21/25 都会生成；`-g:none`、`-XDnoEmitMethodParameters` 都关不掉；R8 8.2.2-dev、8.3.37 崩溃，8.5.35 起（8.7.18 / 8.8.18 / 9.0.48 / 9.6.3 均验证）正常。
  - 三种解法：① 用 **JDK 17** 编译（最省事，不生成该属性）；② 换 **R8 8.5+ 的 d8.jar**（`D8_JAR=/path/to/r8-9.6.3.jar bash tools/build_apk.sh`，或升级 build-tools / AGP 8.7+ 自带的新 R8）；③ 保持现状，编译后剥掉 `MethodParameters`（脚本默认做法，离线可用，不影响运行）。
- 工程同时带了 `settings.gradle` / `build.gradle`（AGP 7.4.2，无依赖），可直接用 Android Studio 打开；Manifest 里保留了 `package` 属性给 aapt2 用。
- `tools/make_icons.py`：生成临时启动图标（蓝底白色公交），以后换正式图标时替换 `res/mipmap-*/ic_launcher.png`。
- `tools/gen_buspedia_regions.py`：重新生成巴士派迪地区表 `app/src/main/assets/regions.json` 与 `dist/regions.json`（无头 Edge/Chrome 渲染 `https://buspedia.top/region` + 车来了城市列表；`--offline` 用上次页面缓存）；改了表要把 `dist/regions.json` 提交到 GitHub 仓库的 `update/regions.json`。
- APK 产物不入库（`.gitignore` 忽略 `dist/*.apk`、`dist/*.idsig`），本地构建产物在 `dist/`；需要分发时把 `dist/车辆信息-<版本>.apk` 作为 GitHub Release 附件上传。

## 数据源要点

- 接口：`https://web.chelaile.net.cn`，`/wwd/ncitylist`、`/api/basesearch/client/clientSearchList.action`、`/api/bus/line!encryptedLineDetail.action`、`/api/bus/stop!encryptedStnDetail.action`、`/api/bus/stop!encryptedNearlines.action`
- 加密接口：请求带 `cryptoSign = md5(JSON 去花括号、':'→'='、','→'&' + "qwihrnbtmj")`；响应 `encryptResult` 为 Base64 的 AES-256-ECB/PKCS5Padding 密文
- 城市以城市列表为唯一白名单（476 城）；西安不在列表里（`isSupport=0`），不提供
- 实时车辆与车次号按城市可用：成都/济南/福州等有车有编号，上海/合肥有车无编号，北京目前返回 `state=-5 暂无车辆信息`
- 线路详情带 `stationName/nextStationName/targetOrder` 请求时，`buses[].travels[0].travelTime` 就是到"我的车站"的秒数；`bus.order` 是车正开往/即将到达的站序，`state=1` 为到站（`distanceToSc=0`）、`state=0` 为行驶中（在 `order−1` 与 `order` 之间，`distanceToSc` 为距 `order` 站剩余米数）；到站距离 = `distanceToSc` + 中间各站 `distanceToSp` 之和
- 坐标：设备定位是 WGS84；附近接口 `encryptedNearlines` 的 `gpstype` 必须传 `wgs`（`1/0/2` 表示 BD09、`gcj` 表示 GCJ-02，传错距离偏约 1.2km，0.11.8 修）；线路详情站点 `lat/lng` 是 BD09、`wgsLat/wgsLng` 是 WGS84（0.12 自动选最近站用后者）

## 已知限制

- 图标是临时的（`tools/make_icons.py` 生成），以后换正式图标时替换 `res/mipmap-*/ic_launcher.png`。
- 不做路线规划（换乘）：车来了网页版换乘规划逻辑太差，不如直接用其他地图软件导航；首页没有路线规划入口，相关调研记录已删除（见 `docs/DESIGN.md` 第 9 节）。
- 巴士派迪是爱好者维护的 wiki，收录不全；纯数字车次号（如 `309`、`47252`）搜索容易命中多条（网页每类上限 36 条并提示），车牌格式最准。
- 到站提醒未实现：车次号菜单里的“即将到站时提醒”目前只是占位 toast；新版安卓后台保活限制多（前台服务 + 常驻通知 + 忽略电池优化白名单），后续如要做建议先做“仅前台提醒”。
- 仅个人学习使用，接口来自车来了网页版公开脚本，协议变动时只需改 `api/Crypto.java` 与 `api/ChelaileApi.java`。
