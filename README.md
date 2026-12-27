# 车辆信息（dev.nx.businfo）

Android 4.4.4（API 19）起可用的原生 Holo 风格公交到站查询 App，直连车来了 H5 接口，不套 WebView，零第三方依赖。
设计文档见 [docs/DESIGN.md](docs/DESIGN.md)，接口/页面调研与踩坑记录见 [docs/FINDINGS.md](docs/FINDINGS.md)。

- 应用名：车辆信息　包名：`dev.nx.businfo`
- minSdk 19 / targetSdk 26 / compileSdk 34
- 当前版本：**0.12.2**（versionCode 27）
- **版本规则**：大功能 / 重要修复版本号 +0.1（0.4…0.12）；小功能增强、小修补不 +0.1（如 0.8 → 0.83、0.10 → 0.10.2、0.11 → 0.11.8）；每次发版 versionCode 仍 +1

## 仓库结构（上传 GitHub）

**整个 `D://project//BusWhere` 就是仓库根目录，不是只传 `app/src/main`。** `app/src/main` 只是 Android 源码那一部分：

| 路径 | 内容 | 是否入库 |
|---|---|---|
| `app/src/main/java/`、`res/`、`assets/`、`AndroidManifest.xml` | 全部 Java 代码、布局/样式/字符串/图标、内置地区表 `regions.json`、清单 | 入库 |
| `app/build.gradle`、根 `build.gradle` / `settings.gradle` / `gradle.properties` | Android Studio 工程配置（无 Gradle 时也能用 `tools/build_apk.sh` 构建） | 入库 |
| `tools/` | `build_apk.sh`、`strip_method_parameters.py`、`copy_cn_name.py`、`gen_buspedia_regions.py`、`make_icons.py`、`make_bus_icon.py`、`debug.keystore`（签名密钥，固定不变才能覆盖安装） | 入库 |
| `docs/` | `DESIGN.md`（当前实现说明）、`FINDINGS.md`（调研/踩坑/实测） | 入库 |
| `README.md`、`.gitignore` | 本文件、忽略规则 | 入库 |
| `dist/regions.json` | 巴士派迪地区表（另需提交到 `BusWhere_Info` 仓库的 `update/regions.json`，App 设置页更新按钮拉取它） | 入库 |
| `dist/*.apk`、`dist/*.idsig` | 本地构建产物 | **不入库**（`.gitignore` 忽略；分发用 GitHub Releases 附 `dist/车辆信息-<版本>.apk`） |
| `build/`、`.workbuddy-ai/` | 编译中间产物、本地工作笔记 | 不入库 |

推送：`git remote add origin <仓库地址>` → `git push -u origin main`（当前 git 历史：0.10.2 基线 `c0a8f67` 起逐版提交）。

## 版本记录

- **0.12.2**（换向保留“我的车站”）
  1. 换向时不再直接清空“我的车站”：`swap()` 记住原站名（`pendingMyStationName`），对向线路加载完成后按站名在新方向里找回（同名且非不停靠站），带上新方向的 `targetOrder` / 下一站名重新请求到站时间并滚动到该站；对向没有这一站（单行站等）时保持未选。换向仍不重新自动定位。
- **0.12.1**（修复首页快速甩动切页时上方标签慢一拍）
  1. 原因：`SwipePager` 的 `notifyScrolled` 只在 `onTouchEvent` 的 DOWN 里置 true；正常滑动是 `onInterceptTouchEvent` 拦截接管的手势（DOWN 走了子 View），UP 后开始惯性滚动时 `notifyScrolled` 还是 false，`computeScroll` 不回调 `onPageScrolled`，标签要等动画结束的 `finishScroll → onPageSelected` 才切换（慢慢拖时拖动阶段直接调 `dispatchScrolled`，过半就切，所以只有快速甩动觉得慢）。
  2. 修复：拦截 DOWN 和松手开始滚动时都置 `notifyScrolled = true`，甩动动画过半同样回调 `onPageScrolled`，标签和拖动一样在过半时切换；点 Tab 的平滑滚动仍不触发中间标签。
  3. 设置页“使用位置”说明文字改为“开启后可定位城市，查看附近站点等功能”（版本仍为 0.12.1，未另升版本号）。
- **0.12**（线路详情：自动定位最近的车站）
  1. 进入线路详情且本次没带“我的车站”（从搜索/收藏/最近进入）、设置里“使用位置”开着且有权限时，进入页面异步定位一次（单次定位 15s 超时），用设备 WGS84 坐标和站点 `wgsLat/wgsLng` 算球面距离，取本线路最近的非不停靠站：≤ 2km 自动设为“我的车站”（带上下文重新请求并滚动到该站）；> 2km 不选，定位失败/超时静默忽略，定位期间不显示“正在定位…”。
  2. 从站点详情进入（带目标站）不覆盖；用户手动点过站点后定位结果作废；换向不重新定位（未返回的定位也作废）；主题切换重建不重复定位。
  3. `StopOnLine` 补解析 `wgsLat/wgsLng`；`Locator.locate` 增加可传超时的重载（默认仍 12s）。
- **0.11.8**（修复附近线路坐标偏差）
  1. `ChelaileApi.getNearby` 调 `bus/stop!encryptedNearlines.action` 时 `gpstype` 从 `1` 改为 `wgs`：设备 `Locator` 拿到的是 WGS84 坐标，而接口 `gpstype=1/0/2` 表示传入的是 BD09（百度坐标，线路详情站点的 `lat/lng` 就是 BD09），`wgs` 才会做 WGS84 换算，所以之前“附近线路”的距离和排序偏约 1.2km。实测（金源世纪城公交场站的 WGS 坐标）：`gpstype=wgs` 返回该站 0m，`gpstype=1` 返回 1km 多外的别的站；站点 BD09 坐标 + `1` 返回 0m；GCJ 坐标 + `gcj` 返回 0m。
- **0.11.7**（切换城市：历史城市、字母分组、行高调窄）
  1. 城市行高调窄：`item_city.xml` 上下 padding 13dp→9dp（行高约 47dp→39dp）。
  2. 热门城市上方新增“历史城市”：保留最近使用的 5 条城市记录（`Prefs` 新增 `city_history`，点选城市时写入：最新在前、按 id 去重、上限 5；老版本没有记录时用 `last_city` 兜底）。
  3. 全部城市按拼音首字母分组：每个字母前加一条分组头（样式同“热门城市/全部城市”），右侧字母索引条点/滑跳到对应分组头；过滤时仍只显示匹配城市。
- **0.11.6**（修复 Android 4.4 点刷新闪退）
  1. 4.4 真机点刷新报 `NoSuchMethodError: android.graphics.drawable.RotateDrawable.setDrawable`：`RotateDrawable.setDrawable()` 是 API 21+ 的方法，0.84 引入的转圈动画在 API 19 上不存在（不是 ROM 问题，是系统版本限制）。
  2. 新增自写的 `ui/view/RotatingDrawable`（只依赖 API 1 的 `Canvas.rotate`/`Drawable` 接口：绕中心按 level 旋转内层图标，转发 alpha/colorFilter/state/tint），`RefreshSpinner` 改用它；首页、线路详情、站点详情的刷新转圈在 4.4 与高版本上一致。
- **0.11.5**（小修补：“已到站”文案精简）
  1. 线路详情顶部“我的车站”最近三辆：已在本站的车（`state=1`、`stopsAway<=0`）只显示“已到站”，不再带“-0米,本站”；“即将到站”（`state=0`）仍按原格式显示（`即将到站-<距离>,本站`），路上车辆格式不变（`ArrivalFormatter.topBusRest`）。
- **0.11.4**（小修补：“同站线路”换回原 Holo 小按钮）
  1. 按用户要求把“同站线路”从 TextView 描边按钮换回 `Button` + `?android:attr/buttonStyleSmall`（0.11.3 的自绘 chip 背景代码删除）；换向按钮居中与头部间距保持 0.11.2/0.11.3 的样子。实测（0.10 截图 912×2128，density≈2.2）该按钮高约 **40dp**，所以“我的车站”行高从 0.11.3 的约 23dp 回到约 40dp（+17dp），选站时头部跳动也从约 7dp 回到约 17dp。
- **0.11.3**（小修补：换向按钮居中、同站线路改矮按钮）
  1. 头部改成“左列 = 起讫站 + 首末班/票价（竖排），右侧换向按钮整列垂直居中”，按钮中心 = `line_route + line_meta` 总高的一半。
  2. “同站线路”从 Holo `buttonStyleSmall`（约 37dp 高）改为 `TextView` + 自绘圆角描边背景（透明底、1dp `appDivider` 描边、按下填 `appRowPressed`），文字 14sp 不变，上下内边距 3dp（约 23dp 高）、左右 12dp（略变宽）；“我的车站”行高度随之从约 37dp 降到约 23dp，两者同一行。
- **0.11.2**（小修补：线路详情头部间距收紧）
  1. 线路详情顶部“起讫站 + 换向”一栏压缩：头部 `paddingTop` 12dp→4dp、`paddingBottom` 10dp→8dp，起讫站行上下各 2dp（行高 ≈ 换向按钮高 + 4dp），首末班/票价行去掉上边距，分隔线上间距 10dp→6dp。
- **0.11.1**（小修补：在途车辆位置与到站车辆对齐）
  1. 行底在途条从“站名下方左对齐”改为**右侧同一列右对齐**（`layout_gravity=right`、`maxWidth 205dp`、`gravity=right|center_vertical`），和站名右侧的到站车辆上下对齐，扫一眼就能看清每站的车。
- **0.11**（线路详情站点行改版：圆点靠上 + 在途车显示）
  1. 站点行不再把圆点画在行中心：圆点固定在距行顶 14dp，站名与圆点对齐，圆点以下到行底整段作为“本站→下一站”的路段区；行高仍由内容撑开（`minHeight 56dp`，不硬性固定），末站保留 56dp、下方空白。
  2. 到站车（`state=1`）仍挂在站名右侧；“在途车”（`state!=1`，正开往下一站）放在它开往的站的前一行行底的在途条里，样式和到站车一致（`ic_bus` + 车次号，最多 3 个 +N），点开弹“在途车辆 · 开往 X”弹框（点车次号弹菜单）。顺带修正数据语义：`bus.order` 是车正开往/即将到达的站序（带 `targetOrder` 请求实测 `order=2,state=0` 的车到 2 站有倒计时），`distanceToSc` 是距该站剩余距离。
  3. 路况分段重写：行下半段画本段前 `(行高−14)/行高` 权重（按本行行高，精确）；下一行顶部 14dp 是上一段的尾巴，按 56dp 估算取最后 25% 权重，7dp 一块、块中点查颜色（误差 ≤ 3.5dp，行高非 56dp 时另有几 dp 偏差）；不再把整段画两遍。
  4. 圆点描边色、我的车站整行高亮、按下高亮、不停靠站（灰、不可选）规则不变。
- **0.10.2**（小修补：长按确认框按钮位置、设置页巴士派迪区域精简）
  1. 长按确认框按钮调换位置：**左侧放动作按钮，右侧固定“取消”**——收藏线路左侧为“确认”（原来是“取消关注”，和右侧“取消”并排容易分不清），最近使用左侧为“删除”（原来是“取消”在左、“删除”在右），右侧均为“取消”。`BaseListFragment` 改为 `setNegativeButton(动作文字, 删除)` + `setPositiveButton(R.string.cancel, null)`，抽象方法 `deletePositive()` 改名 `deleteActionText()`。
  2. 设置页“巴士派迪地区数据”去掉按钮上方的标题 / 说明 / 状态文字，只在“更新巴士派迪地区数据”按钮下方显示三行：`更新于 <日期>`（手动更新后为拉取时间 `yyyy-MM-dd HH:mm`，内置时显示内置数据日期）、`数据日期 <日期>`、`城市个数: N个`。
- **0.10**（删除路线规划 Tab；车次号巴士派迪搜索 + 地区表；文档整理）
  1. 首页删除第 4 个 Tab“路线规划”：`RoutePlanFragment`、`fragment_route_plan.xml`、`activity_main.xml` 的 `page_3`、字符串 `tab_plan` / `route_plan_title` / `route_plan_desc` 一并删除，首页改为 3 个 Tab（收藏线路 / 最近使用 / 附近线路），滑动切页、Tab 切换与刷新转圈逻辑不变。
  2. **决定不做路线规划（换乘）**：车来了网页版的换乘规划逻辑太差，不如直接用其他地图软件导航规划；`docs/FINDINGS.md` 里原来的换乘接口调研整节删除，`README` / `DESIGN` 均注明不再做、首页不保留入口。
  3. 线路详情车次号可点（顶部“我的车站”最近三辆的蓝色车次号 + “该站车辆”弹框每行）：弹菜单，标题 = 车次号，三项：**巴士派迪搜索**（系统默认浏览器打开 `https://buspedia.top/search?name=<车次号>&filter=v[&region=<id>]`，车牌自动在第二位后加空格，如 `闽A07863D` → `闽A 07863D`）/ **复制车次号** / **即将到站时提醒**（未来功能，预留入口，点了提示开发中）。
  4. 巴士派迪地区表（`core/BusPedia`）：内置 `assets/regions.json`（`tools/gen_buspedia_regions.py` 生成：车来了 476 城 → buspedia 395 个地区，匹配 285 条）；设置页新增“巴士派迪地区数据”状态 + **更新巴士派迪地区数据** 按钮：App 不自动更新，点按钮才拉取 `https://raw.githubusercontent.com/NokiaX3979/BusWhere_Info/refs/heads/main/update/regions.json`，校验通过后整体覆盖当前表（存 `bp_regions`），失败保留旧表；内置表作为回退。
  5. `tools/build_apk.sh` 的 `aapt2 link` 加 `-A app/src/main/assets`，把 `regions.json` 打进 APK。
- **0.91**（修复两个 0.9/0.8 遗留问题）
  1. 修复清除数据后启动闪退：0.9 里 `RefreshSpinner` 在 `MainActivity.onCreate` 的“没有城市就跳城市选择页并 finish()”之后才创建，`onDestroy` 调 `refreshSpinner.destroy()` 空指针（LineActivity/StopActivity 同样顺序）。改为在 `super.onCreate` 后立刻创建，并在 `onDestroy` 加空判断。
  2. 修复首页滑动翻页“拖过半页会多翻一页”：`SwipePager` 松手判定翻页目标时原来用当前滚动位置四舍五入当基准页，拖过半页后基准页已经变成下一页、再加一就跳了两页；改为记录拖动开始时的页（`dragStartPage`）作为基准。
- **0.9**（代码清理 + 文档整理，无新功能）
  1. 删除未使用的代码/资源：3 个无用 import、`RefreshSpinner.isSpinning()`、`SwipePager.getCurrentPage()`、字符串 `empty_nearby_fail`/`load_failed`、颜色 `holo_blue_dark`/`text_hint`、`item_search_clear` 的无用 id；模型里只解析不读的字段（`depDesc`、`specialOrder`、`travelTargetOrder`、`mile`、`specialType`、`depTips`、`timeTip`、各 `direction`、`ts`）；无用参数 `loadNearby(force)`、`Http.get(headers)`。
  2. 去重/简化：新增 `BaseActivity`（统一主题设置与切换重建，6 个页面删样板）；新增 `Poller`（三处轮询/退避逻辑共用）；新增 `BaseListFragment<T>`（收藏/最近两页共用空态/适配器/长按删除）；`RefreshSpinner` 去掉多余的 `refreshItem` 字段与 `startSpin/stopSpin` 包装；`LineActivity` 状态提示合并为 `setStatus(text, retryable)`、`contextChanged` 只比站序；`StopActivity` 同理；`CityActivity` 加载逻辑拆成 `loadCities` + `applyCities` 并删空操作；`SearchActivity` 所有行点击统一在 Adapter 内绑定（删掉 ListView `onItemClick`）；`ArrivalFormatter` 抽出 `joinLicences` 并修正注释。
  3. `docs/DESIGN.md` 重写为与 0.9 现状一致的说明（原 442 行“思路稿 + 补丁”里过时的章节、早期设想的类名、旧接口清单、M0~M3 里程碑已删除）。
- **0.85**（修复附近线路后几个站不显示线路；新增调研记录）
  1. 附近线路接口只给前两个站返回 `lines`（网页版同样如此，后 4 个站 `lines` 为空、`allLineSize=0`）。现在对 `lineNames` 为空的站逐个调站点详情（`encryptedStnDetail.action`）提取线路名（按名字去重）补回，并按 `cityId|sId` 在内存缓存（>300 条清空），避免每次轮询重复请求；单个站点补全失败不影响整个列表。
  2. 新增 `docs/FINDINGS.md`：记录附近接口这个坑（同批记录的网页版路线规划调研已在 0.10 决定不做后删除）。
- **0.84**（刷新转圈改进、构建日期到分钟）
  1. 刷新"转圈"改为把刷新图标本身（`ic_popup_sync`）包进 `RotateDrawable` 连续旋转（`RefreshSpinner`）：尺寸与静态图标完全一致，不再像 `ProgressBar` 小转圈那样因 ROM 尺寸不同把左边的搜索图标挤动位置；首页、线路详情、站点详情共用。
  2. 首页刷新按实际完成停止：`Refreshable.onRefreshRequested(Runnable done)`，附近线路在加载真正结束（成功/失败/取消）时回调 `done`，收藏/最近等本地数据立即回调，由首页保证最少转 400ms 再停；线路/站点详情仍是加载完成即停。
  3. 关于页构建日期精确到分钟（如 `构建日期：2026-12-25 00:57`）。
- **0.83**（小增强：标签跟随、触摸反馈、刷新转圈、关于页）
  1. 首页拖动翻页时，页面滑过一半就切换 ActionBar 标签（`SwipePager.onPageScrolled` → `setSelectedNavigationItem`，停稳后再通知页面刷新）；点 Tab 平滑滚动不触发中间标签闪烁。
  2. 触摸反馈：列表行改用系统 `selectableItemBackground`（点击有按下高亮，不再被不透明底色盖住），行底色移到 ListView 上；线路站点行按下也有高亮（`StationIndicatorDrawable` 支持 `state_pressed`）；ListView / ScrollView 显式 `overScrollMode="ifContentScrolls"` 打开滑到底的蓝色 overscroll 光晕。
  3. 刷新按钮点击后换成 Holo 小转圈（`ProgressBar` 作为菜单项 actionView），刷新结束（首页固定 800ms）后换回刷新图标；线路/站点详情是加载完成即停止。
  4. 关于页文案：`车辆信息 v0.83 by NokiaX` / `数据来源：车来了网页接口` / `城市与实时数据以接口实际返回为准` / `仅供个人学习使用` / `构建日期：2026-12-25`。
- **0.8**（跟手滑动翻页、搜索历史规则、同站线路）
  1. 首页改为跟手拖动的横向分页容器 `SwipePager`（纯系统 API：`Scroller` + `VelocityTracker` + `ViewConfiguration`，不引 support/AndroidX 库）：拖动时页面跟手移动（到头夹紧），松手后按甩动速度（>400dp/s）或拖动距离（>1/3 屏宽）决定翻到相邻页，否则回弹；点 Tab 也是平滑滚过去；竖向滑动仍交给列表。
  2. 搜索历史规则与网页端一致：只有点了搜索结果（线路 / 站点）才记一条（按 `lineId` / `sId` 去重、每城最多 20 条）；输入/搜索本身不再记历史。点历史条目直接打开该线路/站点详情并移到最前（之前点历史无反应的问题一并修掉）；右侧 ✕ 删单条、底部清除全部不变。旧版按关键词存的记录读取时忽略。
  3. 线路详情"我的车站"标题行右侧新增"同站线路"按钮（选了我的车站才显示），点击打开该站的站点详情（StopActivity）。
- **0.7**（发车时间预测、滑动切页、提示文案）
  1. 线路详情 ActionBar 在星标和刷新之间新增时钟图标 → 打开"发车时间预测"页（`TimetableActivity`）：调 `bus/line!depTimeTable.action`，按时段（`fTime ~ eTime`，`type` 1 早高峰 / 2 晚高峰 / 其它平峰）分组展示预计发车时刻；当前时段默认展开、当前班次（`currX/currY`）蓝色加粗；点时段标题展开/收起；`depTable != 1` 时提示"该线路暂无发车时间预测"。
  2. 点"该站不停靠"的站改为提示接口 `fakeDesc` 的文字（如"该站点车辆暂不停靠，恢复时间未定"）。
  3. 首页支持左右滑动切换 4 个 Tab（横向滑动超过阈值时取消子 View 按压，松手切到相邻 Tab）。
- **0.6**（线路路况与站点特殊状态）
  1. 线路详情站点列表左侧竖线按路段路况着色（数据来自线路详情 `roads`，颜色取自网页 CSS）：畅通绿 `#4FB80D`、缓慢橙黄 `#F08D26`、拥堵红 `#E62E25`、严重拥堵深红 `#B62315`、特殊路段（不停靠）灰 `#999999`、无数据灰 `#AAAAAA`；一段路由多段组成时按 `TPC` 权重分段着色；圆点描边跟随该站下方路段的颜色，没有路况数据时退回 Holo 蓝。
  2. 站名下方显示站点标签（`stationTags` / `specialLabel`）：如"该站不停靠"（带 `color` 时用该颜色）、"临时停靠"（默认灰色 `#999999`）。
  3. "该站不停靠"的站（`special=1`，`order=999`）站名变灰、不能设为"我的车站"（点了提示）；站点顺序按 `specialOrder` 排列，到站距离按站点数组顺序累加（含不停靠站的里程）。
- **0.5**（实机反馈修复与优化）
  1. 修复深色主题下标题栏城市名变黑（自定义标题文字颜色被误替换，恢复白色）。
  2. 修复浅色主题"更多"菜单文字与底色重叠：首页不再用系统溢出弹窗，"更多"改为自绘 `AlertDialog` 列表（设置 / 关于）。
  3. 线路详情：起讫站与首末班/票价之间留白收紧；"我的车站"最近三辆车去掉前置公交车图标；标题行去掉"（点下方站点可更换）"，未选择"我的车站"时整块（标题 + 内容）不显示。
- **0.4**（实机反馈修改）
  1. 线路详情改版：顶部首末班/票价下方新增"我的车站"最近三辆车（`<车次号> <时间>-<距离>,<几站>`，如 `47252 6分钟-1.2公里,3站`）；下方站点列表只在车辆当前所在站显示公交车图标 + 车次号（最多 3 个 + `+N`，点开"该站车辆"弹框看全部）；点任意站点行把它设为"我的车站"并按该站重新请求到站预测（从站点详情进入时默认选中该站）。
  2. 新增深色 Holo 主题（全黑底 + Holo 蓝/白，默认），设置页可切回浅色；颜色统一走主题属性（`attrs.xml` 的 `app*`），所有页面跟随。
  3. 线路详情起讫站标题加大到 18sp 加粗，与 12sp 的首末班/票价拉开层级。
  4. 城市选择页右侧新增字母索引条（只在"全部城市"列表显示，按拼音首字母跳转）。
  5. 设置页新增"主题"分组：深色（全黑，默认）/ 浅色。
- **0.3**：初版（首页 4 Tab、收藏、最近使用、附近、搜索历史、线路/站点详情、设置页、自动刷新、城市选择与定位）。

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

## 目录

```
BusWhere/                          （仓库根，上传 GitHub 用整个目录）
├─ README.md  .gitignore
├─ build.gradle  settings.gradle  gradle.properties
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
├─ tools/          build_apk.sh  strip_method_parameters.py  copy_cn_name.py  make_icons.py  make_bus_icon.py  gen_buspedia_regions.py  debug.keystore
├─ docs/           DESIGN.md  FINDINGS.md
└─ dist/           regions.json（提交到 BusWhere_Info 仓库的 update/regions.json）；APK 产物不入库
```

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
