import os, struct, zlib

BLUE = (0x33, 0xB5, 0xE5)
WHITE = (0xFF, 0xFF, 0xFF)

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
    # normalized 0..1 coordinates; returns RGBA
    if not in_round_rect(u, v, 0.04, 0.04, 0.96, 0.96, 0.22):
        return (0, 0, 0, 0)
    white = False
    # bus body
    if in_round_rect(u, v, 0.20, 0.24, 0.80, 0.66, 0.07):
        white = True
    # windows (cut out)
    if in_rect(u, v, 0.26, 0.30, 0.47, 0.44) or in_rect(u, v, 0.53, 0.30, 0.74, 0.44):
        white = False
    # door line
    if in_rect(u, v, 0.485, 0.30, 0.515, 0.62):
        white = False
    # headlights
    if in_circle(u, v, 0.29, 0.585, 0.032) or in_circle(u, v, 0.71, 0.585, 0.032):
        white = False
    # wheels
    if in_circle(u, v, 0.33, 0.70, 0.085) or in_circle(u, v, 0.67, 0.70, 0.085):
        white = True
    if in_circle(u, v, 0.33, 0.70, 0.038) or in_circle(u, v, 0.67, 0.70, 0.038):
        white = False
    # road line
    if in_rect(u, v, 0.20, 0.845, 0.80, 0.885):
        white = True
    return (WHITE if white else BLUE) + (255,)

def render(size):
    ss = 4
    big = size * ss
    out = bytearray(size * size * 4)
    for y in range(size):
        for x in range(size):
            r = g = b = a = 0
            for dy in range(ss):
                for dx in range(ss):
                    u = (x * ss + dx + 0.5) / big
                    v = (y * ss + dy + 0.5) / big
                    pr, pg, pb, pa = sample(u, v)
                    r += pr * pa; g += pg * pa; b += pb * pa; a += pa
            n = ss * ss
            if a == 0:
                px = (0, 0, 0, 0)
            else:
                px = (r // a, g // a, b // a, a // n)
            i = (y * size + x) * 4
            out[i:i + 4] = bytes(px)
    return out

base = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "res")
for folder, size in (("mipmap-mdpi", 48), ("mipmap-hdpi", 72), ("mipmap-xhdpi", 96), ("mipmap-xxhdpi", 144)):
    p = os.path.join(base, folder, "ic_launcher.png")
    write_png(p, size, size, render(size))
    print("wrote", p, size)
