#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
生成巴士派迪地区映射表（车来了 cityId -> buspedia regionId）。

用法：
    python tools/gen_buspedia_regions.py            # 抓取并生成
    python tools/gen_buspedia_regions.py --offline  # 不联网，用上次抓到的页面缓存

产出（内容相同）：
    app/src/main/assets/regions.json   App 内置的默认表
    dist/regions.json                  上传到 GitHub 仓库、供 App “更新巴士派迪地区数据” 拉取

数据来源：
    1. https://buspedia.top/region （Nuxt 前端渲染，用无头 Edge --dump-dom 取渲染后的 DOM，
       解析 <a href="/region/<id>">地区名 ...</a>）
    2. https://web.chelaile.net.cn/wwd/ncitylist （车来了城市列表 cityId / cityName）

匹配规则（按顺序，命中即停）：
    1. cityName 原样等于地区名（香港、澳门）
    2. cityName + 市 / 盟 / 地区 等于地区名（北京->北京市、兴安->兴安盟）
    3. 地区名以 cityName 开头（湘西->湘西土家族苗族自治州）；多个候选取名字最短的
    匹配不上的（多为县级市/区县，buspedia 没有对应地区）不写入，App 运行时就不带 region。
"""
import html
import json
import os
import re
import subprocess
import sys
import tempfile
import urllib.request
from datetime import date

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSET_OUT = os.path.join(ROOT, "app", "src", "main", "assets", "regions.json")
DIST_OUT = os.path.join(ROOT, "dist", "regions.json")
CACHE_HTML = os.path.join(tempfile.gettempdir(), "buspedia_region.html")

REGION_URL = "https://buspedia.top/region"
CITY_URL = "https://web.chelaile.net.cn/wwd/ncitylist?s=h5&v=3.3.21&src=webapp_meizu_map&sign=1"
UA = ("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
      "(KHTML, like Gecko) Chrome/120.0 Safari/537.36")

EDGE_CANDIDATES = [
    r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe",
    r"C:\Program Files\Microsoft\Edge\Application\msedge.exe",
    r"C:\Program Files\Google\Chrome\Application\chrome.exe",
    r"C:\Program Files (x86)\Google\Chrome\Application\chrome.exe",
]


def find_browser():
    env = os.environ.get("EDGE") or os.environ.get("CHROME")
    if env and os.path.isfile(env):
        return env
    for p in EDGE_CANDIDATES:
        if os.path.isfile(p):
            return p
    return None


def fetch_text(url, timeout=30):
    req = urllib.request.Request(url, headers={"User-Agent": UA})
    with urllib.request.urlopen(req, timeout=timeout) as r:
        return r.read().decode("utf-8", errors="replace")


def fetch_region_html(offline=False):
    if offline and os.path.isfile(CACHE_HTML):
        return open(CACHE_HTML, encoding="utf-8", errors="replace").read()
    exe = find_browser()
    if not exe:
        if os.path.isfile(CACHE_HTML):
            print("找不到 Edge/Chrome，改用缓存页面：", CACHE_HTML)
            return open(CACHE_HTML, encoding="utf-8", errors="replace").read()
        raise SystemExit("找不到 Edge/Chrome（可用环境变量 EDGE 指定浏览器路径）")
    prof = os.path.join(tempfile.gettempdir(), "edgeprof_genregions")
    cmd = [exe, "--headless=new", "--disable-gpu", "--no-first-run", "--no-default-browser-check",
           "--user-data-dir=" + prof, "--virtual-time-budget=20000", "--dump-dom", REGION_URL]
    out = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, timeout=120).stdout
    doc = out.decode("utf-8", errors="replace")
    if "/region/" not in doc:
        raise SystemExit("抓取 %s 失败：渲染后的页面里没有 /region/ 链接" % REGION_URL)
    open(CACHE_HTML, "w", encoding="utf-8").write(doc)
    return doc


def parse_regions(doc):
    """返回 {regionId: 地区名}。"""
    regions = {}
    for rid, inner in re.findall(r'<a[^>]+href="/region/(\d+)"[^>]*>([\s\S]*?)</a>', doc):
        txt = re.sub(r"<[^>]+>", " ", inner)
        txt = re.sub(r"\s+", " ", html.unescape(txt)).strip()
        if not txt:
            continue
        name = txt.split(" ")[0]
        if rid not in regions:
            regions[rid] = name
    return regions


def fetch_cities():
    data = json.loads(fetch_text(CITY_URL))
    return data["data"]["cityList"]


def match_region(city_name, by_name):
    for cand in (city_name, city_name + "市", city_name + "盟", city_name + "地区"):
        if cand in by_name:
            return cand, by_name[cand]
    hits = [(rn, rid) for rn, rid in by_name.items() if rn.startswith(city_name)]
    if hits:
        hits.sort(key=lambda x: len(x[0]))
        return hits[0]
    return None


def main():
    offline = "--offline" in sys.argv[1:]
    doc = fetch_region_html(offline)
    regions = parse_regions(doc)
    if len(regions) < 100:
        raise SystemExit("地区数量异常（%d），终止" % len(regions))
    by_name = {}
    for rid, name in regions.items():
        by_name.setdefault(name, int(rid))

    cities = fetch_cities()
    mapping = {}
    unmatched = []
    for c in cities:
        cid = str(c.get("cityId") or "").strip()
        cname = (c.get("cityName") or "").strip()
        if not cid or not cname:
            continue
        hit = match_region(cname, by_name)
        if hit:
            mapping[cid] = int(hit[1])
        else:
            unmatched.append(cname)

    # version：地图不变就沿用旧 version，变了 +1
    old_version = 0
    old_map = None
    if os.path.isfile(DIST_OUT):
        try:
            old = json.load(open(DIST_OUT, encoding="utf-8"))
            old_version = int(old.get("version", 0))
            old_map = old.get("map")
        except Exception:
            pass
    version = old_version if old_map == mapping and old_version > 0 else old_version + 1

    out = {
        "version": version,
        "updated": date.today().isoformat(),
        "map": {k: mapping[k] for k in sorted(mapping)},
    }
    text = json.dumps(out, ensure_ascii=False, indent=1) + "\n"
    for p in (ASSET_OUT, DIST_OUT):
        os.makedirs(os.path.dirname(p), exist_ok=True)
        with open(p, "w", encoding="utf-8", newline="\n") as f:
            f.write(text)

    print("buspedia 地区：%d 个" % len(regions))
    print("车来了城市：%d 个，匹配成功 %d 个，未匹配 %d 个" % (len(cities), len(mapping), len(unmatched)))
    print("version=%d updated=%s" % (version, out["updated"]))
    print("写入：%s" % ASSET_OUT)
    print("写入：%s" % DIST_OUT)
    if unmatched:
        print("未匹配（不带 region 即可）：" + "、".join(unmatched[:30]) + (" …" if len(unmatched) > 30 else ""))


if __name__ == "__main__":
    main()
