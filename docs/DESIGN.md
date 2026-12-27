# 车辆信息 · 设计与实现说明（Android 4.4 Holo）

> 状态：**0.12.2**（2026-12-27）。构建方法、仓库结构见根目录 `README.md`，版本记录见 `CHANGELOG.md`；接口调研与踩坑记录见 `docs/FINDINGS.md`。
> 本文只描述**当前实现**与关键决策，不再保留早期思路稿。

## 1. 定位与约束

装老安卓机上的公交到站牌：打开先看关注的线路，附近站点按距离排，搜一下线路/站点就能看它现在跑到哪。

| 项 | 决定 |
| --- | --- |
| 应用名 / 包名 | 车辆信息 / `dev.nx.businfo` |
| minSdk / targetSdk / compileSdk | 19 / 26 / 34（单 APK 兼容 4.4.4 与 Android 14/15/16） |
| 语言 / 依赖 | Java 7 风格，**零第三方依赖**（JSON 用系统 `org.json`，网络用 `HttpsURLConnection`，不引 support/AndroidX、不套 WebView、不用地图 SDK） |
| 数据源 | 车来了 H5 接口直连；城市以 `/wwd/ncitylist` 返回的 476 城为唯一白名单（西安、广州、深圳等不在列表，一律视为未接入、不提供） |
| 实时数据 | 按城市/线路可用：成都、济南、福州、青岛等有车且有车次号；上海、合肥有车但 `licence` 为空；北京返回 `state=-5 暂无车辆信息` |
| 范围外 | 账号、登录、到站推送、桌面小部件、地图画线、**路线规划（换乘）**（车来了网页版换乘规划逻辑太差，不如直接用其他地图软件导航，已放弃，见第 9 节） |

## 2. 技术选型与主题

- **网络**：`Http.get(url)` 走 `HttpsURLConnection`，自定义 `Tls12` 只开 TLSv1.2（4.4.4 默认不启用）；超时 5s/8s，支持 gzip，UA/Referer 固定为网页版。
- **签名与解密**（`api/Crypto`）：`cryptoSign = md5(JSON 去花括号、":"→"="、","→"&" 后拼 "qwihrnbtmj")`，字段顺序即 `JSONObject.put` 顺序；`encryptResult` 是 Base64 的 AES-256-ECB/PKCS5（key `422556651C7F7B2B5C266EED06068230`）。
- **主题**：默认**深色 Holo**（`Theme.Holo`，全黑底 + Holo 蓝/白），设置页可切浅色（`Theme.Holo.Light.DarkActionBar`）。所有颜色走 `attrs.xml` 的 `app*` 主题属性（深/浅两套值在 `styles.xml` 的 `AppTheme` / `AppThemeLight`），布局用 `?attr/appXxx`，代码用 `Ui.themeColor(ctx, R.attr.appXxx)`。
  - 属性：`appBg`、`appRowBg`、`appRowHighlight`（我的车站整行）、`appRowPressed`（按下高亮）、`appTextPrimary`、`appTextSecondary`、`appTextHint`、`appDivider`、`appDividerLight`、`appSectionBg`、`appBlue`。
  - `BaseActivity` 统一在 `onCreate` 里 `setTheme`、`onResume` 发现 `Prefs.isDarkTheme()` 变了就 `recreate()`；子类 `onResume` 用 `isRecreatingForTheme()` 判断后直接 return。
- **线程模型**：`Ui.IO`（3 线程固定池）跑网络，`Ui.runOnUi` 回主线程；页面用 `seq` 丢弃过期回调，回调前检查 `isFinishing()` / `isAdded()`。
- **轮询**：`core/Poller` 统一"间隔取设置值、失败按间隔翻倍退避（封顶 120s）"；页面可见时 `schedule`，`onPause`/隐藏时 `stop`；`Poller.shouldLoadNow()` 决定回到页面是否立刻刷新。
- **主题相关文件**：`ui/BaseActivity`、`values/attrs.xml`、`values/styles.xml`。

## 3. 页面与交互

启动：读不到 `last_city`（首次安装 / 重装 / 清除数据）不进首页，直接打开 `CityActivity`（首次模式，无返回箭头，按返回退出）；选完城市才进 `MainActivity`。

### 3.1 首页 MainActivity

- 自定义 ActionBar 标题：`城市名 ▾`（白字，点击进 CityActivity 切换城市）。
- 菜单：搜索（`ic_menu_search`）、刷新（`ic_popup_sync`）、更多（`ic_menu_more`）。"更多"点开**自绘 AlertDialog 列表**（设置 / 关于），不用系统溢出弹窗（浅色主题下部分机型溢出弹窗文字会变白）。
- **关于**文案：`车辆信息 v<版本号> by NokiaX` / `数据来源：车来了网页接口` / `城市与实时数据以接口实际返回为准` / `仅供个人学习使用` / `构建日期：yyyy-MM-dd HH:mm`（发版时更新）。
- 3 个 Tab（ActionBar Tabs，四字全称）：**收藏线路**（默认）/ **最近使用** / **附近线路**。原第 4 个 Tab“路线规划”已删除（原因见第 9 节）。
- **跟手滑动切页**：内容区是自写的 `SwipePager`（只用系统 `Scroller`/`VelocityTracker`/`ViewConfiguration`）。3 个 Tab 页各占一个页面容器（`page_0..page_2`），3 个 Fragment 一次性 `add`。拖动时 `scrollTo` 跟手（到头夹紧）；松手若甩动 > 400dp/s 或拖动 > 1/3 屏宽则平滑滚到相邻页（约 200–420ms，目标页以拖动开始时的页为基准，拖过半页不会多翻一页），否则回弹；拖动/惯性滚动中最近一页变化时回调 `onPageScrolled`，首页**过半即切换 ActionBar 标签**（用户手势的拖动和松手后的甩动动画都算，`notifyScrolled` 在拦截 DOWN / 触摸 UP 时置 true；0.12.1 修正：之前拦截接管的手势 UP 后 `notifyScrolled` 还是 false，甩动动画期间不回调 `onPageScrolled`，标签要等动画结束的 `onPageSelected` 才切，看起来慢一拍）；停稳后 `onPageSelected` 通知旧页 `onHidden()`、新页 `onShown()` 并同步标签。点 Tab 调 `setCurrentPage(pos, true)` 平滑滚过去（`notifyScrolled=false`，不触发中间标签闪烁）。竖向滑动交给列表。
- **刷新按钮**：`RefreshSpinner` 把刷新图标本身（`ic_popup_sync`）包进自写的 `RotatingDrawable`（绕中心按 `level` 0~10000 旋转 0~360°，转发 alpha/colorFilter/state/tint；尺寸与静态图标一致，不会被 ROM 改过的 ProgressBar 尺寸挤动其他图标）。**不用系统 `RotateDrawable`**：它的 `setDrawable()` 是 API 21+，Android 4.4 上会 `NoSuchMethodError`（0.84 引入，0.11.6 修复）。首页按**实际刷新完成**停止：`Refreshable.onRefreshRequested(Runnable done)`——附近线路加载真正结束才 `done`，收藏/最近立即 `done`，首页保证至少转 400ms。
- **Tab 页回调**：`Refreshable` = `onShown()` / `onHidden()` / `onRefreshRequested(Runnable done)`，由 MainActivity 在切页、回到前台时调用（Fragment 自身不再处理 onResume/onHiddenChanged）。

### 3.2 城市选择 CityActivity

- 顶部：`使用位置` 开关（默认关，与设置页共用 `use_location`）+ 定位结果文字 + "使用"按钮；下面是过滤输入框 + 城市列表。
- 开关关闭：不申请权限、不定位，显示"使用位置已关闭"。
- 开关打开：6.0+ 未授权先 `requestPermissions`（拒绝则回弹为关 + 提示，不反复弹）；已授权/4.4 用 `Locator` 取经纬度（5 分钟内 lastKnown，否则 `requestSingleUpdate`，网络优先、默认 12s 超时；线路详情自动选站用 15s）；再调 `ncitylist` 带 `lat/lng/gpstype=wgs`，取 `isGpsCity=1` 的城市：
  - `isSupport=1` → "定位到：北京 [使用]"，**不自动切换**，点"使用"才写入；
  - `isSupport=0` → "定位到：西安（暂未接入）"，灰字不可点；
  - 失败 → "无法定位，请手动选择"。
- 列表（0.11.7）：**历史城市**（最近使用的 5 条，最新在前；老版本没有记录时用 `last_city` 兜底）→ **热门城市** → **全部城市**（`isSupport=1`，按拼音排序）。全部城市内按拼音首字母分组，每个字母前加一条字母分组头（"A"、"B"…，样式同"热门城市/全部城市"的 `item_city_header`）；历史/热门里的城市若已不在当前城市列表则跳过。城市行高调窄：`item_city` 上下 padding 13dp→9dp（行高约 47dp→39dp）。过滤时只显示匹配城市（无分组头、无历史/热门）。
- 右侧**字母索引条**：未过滤时显示（字母来自全部城市），按可用高度均分，点/滑跳到该字母分组头（`letterPos` 指向分组头）并高亮；过滤时隐藏。
- 点城市写入 `last_city` 并把该城市记入 `city_history`（最近 5 条、去重、最新在前）；首次模式选完启动 MainActivity 并结束，平时直接结束由 MainActivity `onResume` 重载。

### 3.3 搜索 SearchActivity

- 顶部搜索框（输入防抖 300ms，IME 搜索键立即搜），`✕` 清空；结果按"线路 / 站点"分组（`clientSearchList.action` type=1、2）。
- **搜索历史（按城市分开存）**：与网页端一致——**只有点了搜索结果（线路或站点）才记一条**，记录条目 `{kind,id,name,startSn,endSn}`，按 `kind+id` 去重、移到最前、每城最多 20 条；输入/发请求不记历史。旧版按关键词存的记录读取时忽略。
- 输入框为空显示历史：`搜索历史（城市名）` + 条目（线路：名 + 起讫站；站点：名 + "站点"）+ 底部居中"清除搜索记录"。点条目直接打开该线路/站点详情并移到最前；右侧 `✕` 删单条。
- 所有行的点击都在 Adapter 里直接绑 `OnClickListener`（不再依赖 ListView 的 `onItemClick`，避免可点击子 View 干扰）。

### 3.4 线路详情 LineActivity

- 入口参数：`lineId`、`name`、`startSn`、`endSn`，可选 `sn / nsn / targetOrder`（从站点详情进入时带上，默认把该站设为"我的车站"并滚动到它）。
- ActionBar：返回、线路名；菜单 **星标（关注/取消关注）**、**时钟（发车时间预测）**、**刷新**。
- 头部：左列竖排 `起点 → 终点`（18sp 加粗，一级标题）和首末班/票价（12sp 次要色，紧贴标题），右侧换向按钮（Holo `buttonStyleSmall`）相对左列**垂直居中**（按钮中心 = 两行文字总高的一半，0.11.3）；头部 `paddingTop 4dp / paddingBottom 8dp`，分隔线上间距 `6dp`。
- “我的车站”行：`tv_my_station`（12sp，`includeFontPadding=false`）与右侧“同站线路”同一行；同站线路是 `Button` + `?android:attr/buttonStyleSmall`（Holo 小按钮，本机实测约 **40dp** 高，0.11.4 换回；0.11.3 曾改成 23dp 的 TextView 描边按钮，已弃用），选站时才显示，行高由它决定（约 40dp）。
- **我的车站**：下方站点列表任意非"不停靠"行可点，点中设为我的车站（整行高亮），标题行显示 `我的车站：站名`，右侧"同站线路"按钮（打开该站的 `StopActivity`）。未选择时整块不显示。
  - 选站后带 `stationName / nextStationName / targetOrder` 重新请求线路详情；请求发出后用户又点了别的站（`order != myOrder`）则丢弃旧结果并重发。
  - **最近三辆车**：带上下文请求返回的 `buses[]` 中，将到该站的车 `travels[0].travelTime` 即到站秒数，已过站的车 `travels` 为空排除；按车辆 `order` 从大到小取前 3，每行 `<车次号> <时间>-<距离>,<几站>`（如 `42277 18分钟-3.8公里,8站`；已在本站的车（`state=1`）只显示 `已到站`；即将到站的车（`state=0`）显示 `即将到站-<距离>,本站`；无编号省略车次号；车次号蓝色加粗、无前置图标）。距离 = 车辆 `distanceToSc` + 按站点数组顺序累加到我的车站的各站 `distanceToSp`。无车显示"附近暂无车辆"。
- **自动定位最近车站（0.12）**：进入线路详情且本次**未带目标站**（从搜索/收藏/最近进入）时，若设置里“使用位置”开着且已有定位权限，进入时异步定位一次（`Locator.locate(ctx, 15000, cb)`，15s 超时），用设备 WGS84 坐标和站点 `wgsLat/wgsLng` 算球面距离（haversine），取最近的非不停靠站：≤ 2km 自动设为“我的车站”（`autoSelectStation`，带上下文重新请求并滚动到该站）；> 2km 或定位失败/超时静默不选（“我的车站”保持不显示，定位期间也不显示“正在定位…”）。从站点详情进入带目标站不覆盖；用户手动点过站点后定位结果作废；**换向不重新定位**（`swap()` 作废未返回的定位）；主题重建（`savedInstanceState != null`）不重复定位。
- **车次号菜单**：顶部最近三辆的车次号是单独的蓝色加粗 TextView（可点），"该站车辆"弹框里每行（车次号）也可点；点击弹 `AlertDialog`，**标题 = 车次号**，三项：**巴士派迪搜索**（系统默认浏览器打开 `https://buspedia.top/search?name=<规范化车次号>&filter=v[&region=<映射id>]`）/ **复制车次号**（`ClipboardManager` + toast "已复制车次号"）/ **即将到站时提醒**（未来规划，先预留入口，点了 toast "即将到站提醒功能开发中，敬请期待"）。没有车次号的车不弹。
- **站点列表（车在哪 + 在途）**：仍是 `ListView` + 每行 `item_station_line.xml`（不用 Canvas 自绘，0.11 改版）；行高仍由内容撑开（`minHeight 56dp`，不硬性固定）。每行左侧自绘背景 `StationIndicatorDrawable`（整行底色 + 竖线 + 圆点）；"我的车站"整行高亮，按下时 `state_pressed` 画 `appRowPressed`。
  - **圆点靠上**：圆点固定在距行顶 `dotY = 14dp`（行 `paddingTop 4dp` + 15sp 站名行高约 20dp，站名与圆点对齐）；圆点以下到行底是"本站→下一站"的路段区；末站不画下半段（保留 56dp，下方空白），首站不画行顶尾巴。
  - **路况着色**：`roads[i]` 是 `stations[i] → stations[i+1]` 的若干段（`{TPC, TVL}`）。行 i 的下半段 `[dotY, 行高]` 画 `roads[i]` 的**前 `(行高 − dotY)/行高` 权重部分**（按本行行高，颜色块长度 = 权重占比 × 行高，精确）；行 i+1 的顶部 `[0, dotY]` 是上一段路的**尾巴**：两站间距按 **56dp 估算**，取 `roads[i]` 最后 `dotY/56dp`（14/56 = 25%）的权重，按 **7dp 分块**（14dp → 2 块），每块取中点位置查颜色（误差 ≤ 半块 3.5dp；行高不是 56dp 时另有几 dp 偏差）。不再像 0.10 那样把整段画两遍。颜色取自网页 CSS：TVL 1 畅通 `#4FB80D`、2 缓慢 `#F08D26`、3 拥堵 `#E62E25`、4 严重拥堵 `#B62315`、-99 特殊路段 `#999999`、0/其它 `#AAAAAA`；圆点描边跟随下方路段（`roads[i]`）第一块颜色，没有路况数据时退回 Holo 蓝。
  - **站点标签**：`stationTags[]`（`{name, color?}`）或 `specialLabel` 显示在站名下方（11sp，默认 `#999999`）："该站不停靠"、"临时停靠"等。
  - **不停靠站**（`special=1`，`order=999`，`specialOrder` 仍连续）：站名灰色、不能设为我的车站，点击 Toast 显示接口 `fakeDesc`（如"该站点车辆暂不停靠，恢复时间未定"）。
  - **到站车辆**（`state == 1`，`bus.order == 站序`）：行右侧显示公交车小图标（`ic_bus`）+ 车次号（最多 3 个，再多 `+N`）；点右侧弹"该站车辆 · 站名"对话框（每行一个编号/无编号车辆，最多 10 行，超出"…共 N 辆"；点车次号弹车次号菜单）；无车留空。
  - **在途车辆**（`state != 1`）：`bus.order = o` 表示车正开往站序 o 的站、在 o−1 与 o 之间（见 §5.3），所以显示在 o 站那一行的**前一行（j−1）行底的在途条** `transit` 里（中间有"该站不停靠"的站时落在最后一个不停靠站的行底，仍紧挨目标站）；样式与到站车辆一致（`ic_bus` + 车次号，最多 3 个 +N，不显示距离/时间），位置也和到站车辆同一列**右对齐**（`layout_gravity=right`、`maxWidth 205dp`，0.11.1）；点开弹"在途车辆 · 开往 X"对话框（X 为目标站名，点车次号同样弹车次号菜单）。`buildTransit()` 在每次加载成功后按站序归组，在途条只在行内出现/消失，不增删行。
- **按 `line.state` 降级**：非 0 时不算到站，顶部"我的车站"下方（或未选站时的块内）只显示文案：`-1 等待发车`、`-2 暂无车辆时间`、`-3 本线路末班时间已过`、`-4 首班未到`、`-5 暂无车辆信息`、`-10 线路调整中`（`desc` 非空优先用 `desc`）。
- **换向**：用 `otherlines[0].lineId` 重新加载另一方向；换向时记住原来的“我的车站”站名，加载后在新方向里按站名找回（对向线路站名相同、顺序相反；只认同名且非不停靠站），找到就带新方向的站序/下一站名重新请求并滚动到该站，找不到（单行站等）保持未选（`pendingMyStationName` + `restoreMyStationAfterSwap`，0.12.2 起；之前是直接清空）。
- 关注：只存 `{cityId, lineId, name, startSn, endSn}`，不缓存线路数据；`lineId` 带方向，换向后的另一方向单独算一条。
- 每次加载成功把线路写入"最近使用"；自动刷新由 `Poller` 控制，刷新失败保留旧数据并在顶部提示"…，点此重试"。

### 3.5 发车时间预测 TimetableActivity

- 从线路详情 ActionBar 时钟图标进入（`depTable != 1` 时提示"该线路暂无发车时间预测"）。
- 数据 `bus/line!depTimeTable.action`：`timetable[]` 每个时段 `{fTime, eTime, type(1 早高峰 / 2 晚高峰 / 0 平峰), times[]}`（实测线路有 3~5 个时段），`currX` 当前时段下标、`currY` 当前班次下标、`tip` 提示语。
- 顶部：`起点 → 终点`、`首 xx · 末 xx`、提示语；下方按时段分组：标题 `06:00 ~ 10:00` + 早/晚高峰红字标签，点标题展开/收起（单开）；当前时段默认展开，`currY` 蓝色加粗；时刻用三个空格分隔自动换行。加载失败提示可点重试。

### 3.6 站点详情 StopActivity

- 标题 = 站名；ActionBar 刷新（同样 `RefreshSpinner`，加载完成即停）。
- 列表：经过线路（线路名 + 开往终点站 + 到站摘要 `X 站 · 约 Y 分钟 · 车次号`，来自 `stnStates` 第一条 + 最多 3 个编号 +`+N`；`state != 0` 显示降级文案）。点线路进 LineActivity（带该站的 `sn / nsn / targetOrder`）。加载成功把站点写入"最近使用"。
- 状态：顶部状态行（加载中 / 失败点此重试）+ 空态"暂无线路信息"。

### 3.7 设置 SettingsActivity

- **主题**：RadioButton 深色（全黑，默认）/ 浅色，写 `theme`；切换后设置页 `recreate()`，回到首页时 `BaseActivity.onResume` 发现变化也重建。
- **使用位置**：默认关；开启时 6.0+ 未授权则申请，拒绝则回弹为关并提示。
- **自动刷新车辆信息**：默认开；下方 `每 N 秒`（Holo 蓝）+ SeekBar 1~120 秒（步长 1）；取消勾选后滑块和数值变灰不可拖，再勾选恢复上次秒数。
- **巴士派迪地区数据**：按钮上方不放任何文字，只有按钮 **更新巴士派迪地区数据**，按钮下方三行状态：`更新于 <日期>`（手动更新后为拉取时间 `yyyy-MM-dd HH:mm`，内置时显示内置数据日期）/ `数据日期 <日期>` / `城市个数: N个`。App **不自动更新**，只在点按钮时后台拉取 `https://raw.githubusercontent.com/NokiaX3979/BusWhere_Info/refs/heads/main/update/regions.json`，校验通过后**整体覆盖当前使用的表**并写入 `bp_regions`；失败（断网 / 空文件 / 格式不对）toast 提示并保留旧表。按钮期间禁用并显示"更新中…"。
- 即改即存，无保存按钮。

### 3.8 首页各 Tab

- **收藏线路**（`FavoriteFragment`）：当前城市收藏，最新在前，行 = 线路名 + 起讫站 + ★；点击进 LineActivity；长按弹确认框（标题 = 线路名，正文"取消关注这条线路？"，**左"确认" / 右"取消"**）；空态"还没有关注的线路 / 去线路详情点星标就能收藏" + "去搜索"；上限 50。
- **最近使用**（`RecentFragment`）：当前城市最近打开的线路与站点，共用 20 条，按 `kind+id` 去重；行 = 名称 + 起讫站（线路）/ 站点 + 右侧"线路/站点"；长按弹确认框（标题 = 名称，正文"删除这条最近使用记录？"，**左"删除" / 右"取消"**）；空态 + "去搜索"。
- 两个列表的长按确认框统一由 `BaseListFragment` 弹出：左侧 `setNegativeButton` 放动作按钮（"确认"/"删除"），右侧 `setPositiveButton` 固定"取消"。
- **附近线路**（`NearbyFragment`）：受 `use_location` 控制；关着显示引导 + "开启位置" + "去搜索"；开启后权限/定位/加载，失败显示"定位不可用，可直接搜索站点" + "重试"/"去搜索"。行 = 站名 + "N 条线路 · 线路名…（最多 5 个）" + 距离；点击进 StopActivity。
  - **线路摘要补全**：附近接口只给前两个站返回 `lines`（其余 `lines` 为空、`allLineSize=0`，网页版同样）；对线路名为空的站逐个调站点详情提取线路名（去重）补回，按 `cityId|sId` 内存缓存（>300 条清空），单个失败忽略。
- 收藏、最近两个列表 Tab 共用 `BaseListFragment<T>`（空态、适配器、点击、长按删除确认、切页重载）。

## 4. 本地记忆（SharedPreferences `businfo_prefs`）

| 键 | 类型 | 默认 | 说明 |
| --- | --- | --- | --- |
| `last_city` | JSON 字符串 | 无 | `{id, name}`；读不到时启动直接进城市选择 |
| `city_history` | JSON 数组 | `[]` | 最近使用的城市 `{id, name}`，最新在前、按 id 去重、上限 5（`Prefs.getCityHistory/addCityHistory`）；城市选择页"历史城市"用 |
| `favorites` | JSON 数组 | `[]` | `{cityId, lineId, name, startSn, endSn}`；按 `lineId` 去重、最新在前、上限 50 |
| `recent_items` | JSON 数组 | `[]` | `{kind, cityId, id, name, sub}`；`kind` 为 `line`/`station`，按 `kind+id` 去重、最新在前、上限 20 |
| `search_history` | JSON 对象 | `{}` | 以 `cityId` 为键，值为点选过的条目数组 `{kind, id, name, startSn, endSn}`，按 `kind+id` 去重、上限 20；清除只清当前城市 |
| `theme` | 字符串 | `"dark"` | `dark` 全黑 / `light` 浅色 |
| `use_location` | 布尔 | `false` | 使用位置开关（城市选择页与设置页共用） |
| `auto_refresh` | 布尔 | `true` | 自动刷新车辆信息 |
| `refresh_seconds` | 整数 | `15` | 自动刷新间隔，1~120 |
| `bp_regions` | 字符串 | 无 | 手动更新后的巴士派迪地区表 JSON 原文（完整表，整体覆盖内置表；没有则用 `assets/regions.json`） |
| `bp_regions_time` | 长整 | `0` | 上次更新成功的时间戳（设置页“更新于”显示 `yyyy-MM-dd HH:mm`） |

## 5. 数据源：车来了接口

### 5.1 通用规则

- 域名 `https://web.chelaile.net.cn`，版本 `v=3.3.21`、`src=webapp_meizu_map`、`s=h5`；接口统一 `/api/<handler>?...`，城市列表是 `/wwd/ncitylist`。
- 响应可能包一层 `**YGKJ` … `YGKJ##`；`jsonr.status == "00"` 成功，否则抛 `ApiException`（`errmsg` 或"接口返回异常"）。
- 加密接口：`getData` 字段按网页顺序 `put` 后 `Crypto.sign`，再拼公共参数；响应 `jsonr.data.encryptResult` 解密成 JSON。
- `Tls12` 强制 TLSv1.2；`Http` 超时 5s/8s。

### 5.2 接口清单（已接入）

| 用途 | handler | 关键参数 | 返回（解密后） |
| --- | --- | --- | --- |
| 城市列表 | `/wwd/ncitylist` | 公共参数；可加 `lat/lng/gpstype=wgs` | `data.cityList[]`：`cityId, cityName, pinyin, isHot, isSupport, isGpsCity` |
| 搜索 | `basesearch/client/clientSearchList.action` | `key, type(1 线路/2 站点), cityId` | `data.lines[]`（`lineId,name,startSn,endSn`）、`data.stations[]`（`sId,sn,lat,lng`） |
| 线路详情 | `bus/line!encryptedLineDetail.action` | `lineId`，可选 `stationName,nextStationName,targetOrder`，`vc=1000000,hpGnv=1` + cryptoSign | `{line, stations[], buses[], roads[], otherlines[], targetOrder, depTable, state…}` |
| 发车时刻表 | `bus/line!depTimeTable.action` | `lineId` + cryptoSign | `{timetable:[{fTime,eTime,type,times[]}], currX, currY, tip}` |
| 站点详情 | `bus/stop!encryptedStnDetail.action` | `stationId, destSId=-1` + cryptoSign | `{sn, sId, lines:[{line, targetStation, nextStation, stnStates[]}]}` |
| 附近站点 | `bus/stop!encryptedNearlines.action` | `cityState=2` + cryptoSign、`lat/lng/geo_lat/geo_lng/gpstype=wgs`（设备定位是 WGS84，必须传 `wgs`；接口 `gpstype` 语义：`wgs`=WGS84、`gcj`=GCJ-02、`1`/`0`/`2`=BD09 百度坐标，站点 `lat/lng` 就是 BD09；传错（如把 WGS 当 BD09）距离偏约 1.2km） | `{nearLines:[{sId,sn,distance,lines[]}]}`（只前两个站有 lines） |

未接入：`transfer/transit!integrate.action`（路线规划，已决定不做）、`bus/query!searchMore.action`（地点搜索）、`bus/line!encryptedTsfRealInfos.action`（换乘实时到站）。

### 5.3 关键字段

- `line.state`：0 正常、-1 等待发车、-2 暂无车辆时间、-3 末班已过、-4 首班未到、-5 暂无车辆信息、-10 线路调整。
- 车辆：`licence`（车次号，可空）、`order`（**车正开往/即将到达的站序**，与站点 `order` 对应；不停靠站 `order=999`）、`state`（1 到站，此时 `distanceToSc=0`；0 行驶中，车在 `order−1` 与 `order` 之间）、`travels[0].travelTime`（无站点上下文时到终点站；带上下文时到"我的车站"；已过站为空）、`distanceToSc`（距 `order` 站还剩多少米）。实测（2026-12-25，成都 1 路/荆州 10 路）：带 `targetOrder=2` 请求时 `order=2, state=0` 的车 `travels[0].travelTime` 就是到 2 站的秒数；`state=1` 的车 `order` 即所在站且 `distanceToSc=0`。
- 站点：`sId, sn, order, distanceToSp, special, specialLabel, fakeDesc, stationTags[{name,color}]`；`wgsLat/wgsLng` 是 WGS84 坐标（`lat/lng` 是 BD09 百度坐标，不要和设备 GPS 混用）；`roads[i]` 为第 i 段路况块数组 `{TPC, TVL}`。

### 5.4 巴士派迪（buspedia.top）车次号搜索

- 用途：在 App 里点车次号 → "巴士派迪搜索" → 系统默认浏览器打开 `https://buspedia.top/search?name=<name>&filter=v[&region=<id>]`（爱好者维护的公交维基，收录不全；**不做 App 内 WebView**：Nuxt 3/Vuetify 3 需要现代内核，Android 4.4 自带浏览器跑不了；搜不到时由网页自己提示"没有找到与 X 相关的结果"）。
- 参数：`name` 关键词（子串匹配车牌/自编号/公司/线路名）；`filter=v` 只看车辆；`region` 地区 id（可选，**只影响排序/高亮，不过滤**，本地结果排前、其余变灰）。
- 车次号规范化（`BusPedia.normalizeLicence`）：车牌形态（汉字 + A-Z + 4~6 位字母数字，去空白/·/- 后总长 6~9，如 `闽A07863D`、`鲁B 00970D`）→ 大写并在第 2 个字符后插一个空格（buspedia 车牌统一存成"闽A 07863D"，不带空格搜不到）；纯数字自编号（`309`、`47252`）、内部号（`000000A360`）原样。
- 地区映射表（`BusPedia`）：`车来了 cityId → buspedia regionId`。`tools/gen_buspedia_regions.py` 抓 `https://buspedia.top/region`（无头 Edge 渲染后解析 `/region/<id>`，395 个地区）+ 车来了 `/wwd/ncitylist`（476 城），按 `名称 / +市 / +盟 / +地区 / 前缀` 匹配出 **285** 条（其余 191 个县级市 buspedia 没有地区条目，不带 region）；产出 `app/src/main/assets/regions.json`（内置）与 `dist/regions.json`（提交到本仓库 `update/regions.json`，即 App 更新按钮拉取的远程表），格式 `{version, updated, map:{cityId:regionId}}`。
- 加载优先级：`bp_regions`（用户手动更新过的完整表，整体覆盖）→ `assets/regions.json`（内置，回退）→ 空表（只是不带 region）。校验：`map` 非空、key 为 1~8 位字母数字、value 1~1000000，任何一条不合法整份拒绝并保留旧表。

## 6. 刷新与错误处理

- 自动刷新只在"前台 + 当前页"生效，间隔取 `refresh_seconds`；`auto_refresh` 关闭时只保留手动刷新；失败按 `Poller` 翻倍退避（封顶 120s）。
- 手动刷新：`RefreshSpinner` 旋转刷新图标；线路/站点详情加载完成或失败即停，首页按 `done` 回调 + 最少 400ms。
- 错误文案统一由 `Ui.errorText()` 转中文（`ApiException` 用接口消息；超时/断网/其它各有提示）；列表页失败保留旧数据并提示"…，点此重试"。

## 7. 代码结构

```
app/src/main/java/dev/nx/businfo/
├─ api/    Crypto(签名+MD5+AES)  Tls12  Http  ChelaileApi  ApiException
├─ core/   ArrivalFormatter(到站/车次号/路况色)  Poller(轮询+退避)  Locator  Perm  Ui(线程池/提示/主题色)
│          BusPedia(车次号规范化/搜索URL/巴士派迪地区表)
├─ model/  Models（City, Line, Station, StopOnLine, BusInfo, LineDetail, RoadPiece,
│                  StopArrival, StopLine, NearbyStop, FavoriteLine, RecentItem,
│                  SearchHistoryItem, TimeSlot, TimeTable, SearchResult）
├─ store/  Prefs（全部本地记忆）
└─ ui/     BaseActivity  MainActivity  CityActivity  SearchActivity  LineActivity
           StopActivity  TimetableActivity  SettingsActivity  Refreshable
           fragment/ BaseListFragment  FavoriteFragment  RecentFragment  NearbyFragment
           view/     SwipePager  RefreshSpinner  RotatingDrawable  StationIndicatorDrawable
app/src/main/assets/regions.json   内置巴士派迪地区表（tools/gen_buspedia_regions.py 生成）
```

- `ui` 只调 `ChelaileApi` 与 `Prefs`；除附近线路的线路名缓存外不做内存缓存，列表数据每次实时拉取。
- `ArrivalFormatter` 负责：state 文案、`topBuses/topBusLine`（最近三辆）、`busesAtStation/stationLicenceSummary/stationBusDialogLines`（站点车辆）、`forStopLine`（站点详情到站摘要）、`trafficColor`、`distanceText`。

## 8. 构建与版本

- 本机没有 Gradle：`bash tools/build_apk.sh` 依次做 aapt2 compile/link → `javac --release 8` → `tools/strip_method_parameters.py` → d8 → 塞入 classes.dex → zipalign → apksigner（v1+v2+v3，`tools/debug.keystore`），产物 `dist/车辆信息-<版本>.apk`（英文名 `businfo-<版本>.apk`，由 `tools/copy_cn_name.py` 复制）。
- 依赖：`D:\soft\android-14`（build-tools 34）、`D:\soft\platform34b\android-34\android.jar`、Zulu 21（可用 `SDK_BT` / `ANDROID_JAR` / `JAVA_HOME` / `D8_JAR` 覆盖）。
- **javac 21 与旧 D8 的坑**：JDK 21 会给匿名类/桥接方法的合成参数写 `<no name> mandated` 的 `MethodParameters`，build-tools 34 自带 D8（R8 8.2.2-dev）解析时 NPE；`strip_method_parameters.py` 在 d8 前剥掉该属性（不影响运行）。替代方案：JDK 17 编译，或换 R8 8.5+ 的 d8.jar（`D8_JAR=...`）。
- **版本规则**：大功能 / 重要修复 versionName +0.1（0.4…0.9→0.10→0.11→0.12）；小功能增强、小修补不 +0.1（如 0.8→0.83、0.85→0.9 为清理+整理、0.10→0.10.2、0.11→0.11.8）；每次发版 versionCode +1。当前 **0.12.2 / versionCode 27**。改版本要同步 `tools/build_apk.sh`、`AndroidManifest.xml`、`app/build.gradle` 和关于页文案（含构建日期到分钟）。

## 9. 已放弃 / 后续计划

- **路线规划（换乘）已放弃（0.10 决定）**：车来了网页版的换乘规划逻辑太差，不如用户自己用其他地图软件导航规划；首页第 4 个 Tab 与 `RoutePlanFragment`、占位布局已删除，之前的接口调研记录也已删除，后续不再做。原计划里的 `transfer/transit!integrate.action`、`bus/query!searchMore.action`、`bus/line!encryptedTsfRealInfos.action` 均不接入。
- **0.10~0.12.2 已完成**：巴士派迪车次号搜索 + 地区表（§5.4）；线路详情站点行改版（圆点靠上 + 在途车，§3.4）；附近线路坐标修正（`gpstype=wgs`，0.11.8）；自动定位最近车站（0.12）；换向保留“我的车站”（0.12.2）。
- 后续候选：
  - **到站提醒**：车次号菜单已预留“即将到站时提醒”入口。新版安卓后台保活限制多（8.0+ 前台服务 + 常驻通知、Doze 熄屏断网需引导“忽略电池优化”、13+ 通知权限、国产 ROM 自启动/后台冻结），建议先做“仅前台提醒”（复用 `Poller`），再做“前台服务 + 常驻通知 + 白名单引导”。
  - 桌面小部件、正式图标（当前为 `tools/make_icons.py` 生成的临时图标）。
- 参考：运行时内存实测见 `docs/FINDINGS.md` 第 6 节（无泄漏；Java 堆 2.5~4 MB）。
