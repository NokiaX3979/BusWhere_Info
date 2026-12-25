import os, struct, zlib

BLUE = (0x33, 0xB5, 0xE5)

def write_png(path, w, h, pixels):
    def chunk(tag, data):
        c = struct.pack(">I", len(data)) + tag + data
        return c + struct.pack(">I", zlib.crc32(tag + data) & 0xffffffff)
    raw = b"".join(b"\x00" + bytes(pixels[y * w * 4:(y + 1) * w * 4]) for y in range(h))
    png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b"")
    with open(path, "wb") as f:
        f.write(png)

def in_round_rect(x, y, x0, y0, x1, y1, r):
    if x < x0 or x > x1 or y < y0 or y > y1:
        return False
    cx = min(max(x, x0 + r), x1 - r)
    cy = min(max(y, y0 + r), y1 - r)
    return (x - cx) ** 2 + (y - cy) ** 2 <= r * r

def in_rect(x, y, x0, y0, x1, y1):
    return x0 <= x <= x1 and y0 <= y <= y1

def in_circle(x, y, cx, cy, r):
    return (x - cx) ** 2 + (y - cy) ** 2 <= r * r

def sample(u, v):
    # 公交车正面剪影（Holo 蓝）
    body = in_round_rect(u, v, 0.12, 0.08, 0.88, 0.80, 0.12)
    wheel = in_round_rect(u, v, 0.18, 0.74, 0.36, 0.96, 0.08) or in_round_rect(u, v, 0.64, 0.74, 0.82, 0.96, 0.08)
    if wheel:
        return BLUE + (255,)
    if not body:
        return (0, 0, 0, 0)
    # 挡风玻璃（镂空）
    if in_round_rect(u, v, 0.22, 0.18, 0.78, 0.50, 0.04):
        return (0, 0, 0, 0)
    # 车灯（镂空）
    if in_circle(u, v, 0.29, 0.65, 0.06) or in_circle(u, v, 0.71, 0.65, 0.06):
        return (0, 0, 0, 0)
    # 中间格栅线（镂空）
    if in_rect(u, v, 0.44, 0.58, 0.56, 0.72):
        return (0, 0, 0, 0)
    return BLUE + (255,)

def render(size):
    ss = 4
    big = size * ss
    out = bytearray(size * size * 4)
    for y in range(size):
        for x in range(size):
            r = g = b = a = 0
            for dy in range(ss):
                for dx in range(ss):
                    pr, pg, pb, pa = sample((x * ss + dx + 0.5) / big, (y * ss + dy + 0.5) / big)
                    r += pr * pa; g += pg * pa; b += pb * pa; a += pa
            n = ss * ss
            px = (0, 0, 0, 0) if a == 0 else (r // a, g // a, b // a, a // n)
            i = (y * size + x) * 4
            out[i:i + 4] = bytes(px)
    return out

base = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "res")
for folder, size in (("drawable-mdpi", 18), ("drawable-hdpi", 27), ("drawable-xhdpi", 36), ("drawable-xxhdpi", 54)):
    d = os.path.join(base, folder)
    os.makedirs(d, exist_ok=True)
    p = os.path.join(d, "ic_bus.png")
    write_png(p, size, size, render(size))
    print("wrote", p, size)
