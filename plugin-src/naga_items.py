"""나르가스(물 컨셉 솔로 보스) 아이템 10종 모델 생성기 → models/naga_items/<id>/ (<id>.bbmodel, <id>.json, <id>.png) + naga_items_preview.png
모델은 0~16 칸 안에 세운 작은 큐브 조각(복셀)이고, 큐브 회전은 한 축·22.5° 단위만 쓴다. 텍스처는 256x256 (재료마다 면 방향별 명암 4단계, 한 타일 32x32).
아이템: naga_key_fragment(물결 각인 조각) naga_key_normal/hard/hell(심연의 문열쇠) naga_scale(나르가스의 비늘) naga_essence(심해의 정수)
        naga_relic(가라앉은 왕관) naga_stone_low/mid/high(물방울·파도·해일 강화석)
"""
import base64
import io
import json
import math
import random
import uuid
from pathlib import Path

from PIL import Image, ImageDraw

HERE = Path(__file__).parent
OUT = HERE / "models" / "naga_items"
TS, TILE, DENS = 256, 32, 2
SHADE = (1.2, 1.0, 0.78, 0.5)  # 위 · 앞(북) · 옆/뒤 · 아래
VARIANT = {"up": 0, "north": 1, "east": 2, "west": 2, "south": 2, "down": 3}
FACES = ("north", "east", "south", "west", "up", "down")
NSP = uuid.UUID("6e617267-6974-4000-8000-000000000001")
rnd = random.Random(31)


# ------------------------------------------------------------------ 재료 타일
def noisy(base, sp=8):
    img = Image.new("RGBA", (TILE, TILE))
    for y in range(TILE):
        for x in range(TILE):
            v = rnd.randint(-sp, sp)
            img.putpixel((x, y), tuple(max(0, min(255, c + v)) for c in base) + (255,))
    return img


def make_tile(base, kind="flat"):
    img = noisy(base, 7)
    d = ImageDraw.Draw(img)
    dk = tuple(int(c * 0.7) for c in base) + (255,)
    lt = tuple(min(255, int(c * 1.3) + 12) for c in base) + (255,)
    if kind == "stone":
        for y in range(4, TILE, 8):
            for x in range(TILE):
                d.point((x, y + int(1.5 * math.sin(x * 0.5))), fill=dk)
        for _ in range(14):
            d.point((rnd.randrange(TILE), rnd.randrange(TILE)), fill=lt)
    elif kind == "metal":
        for y in range(2, TILE, 6):
            d.line([(0, y), (TILE - 1, y)], fill=lt)
        for _ in range(12):
            d.point((rnd.randrange(TILE), rnd.randrange(TILE)), fill=dk)
    elif kind == "scales":
        for row in range(0, TILE + 4, 4):
            for col in range(-1, TILE // 8 + 2):
                cx = col * 8 + (4 if (row // 4) % 2 else 0)
                d.arc([cx - 4, row - 4, cx + 4, row + 4], 0, 180, fill=dk)
                d.arc([cx - 3, row - 3, cx + 3, row + 3], 200, 340, fill=lt)
    elif kind == "water":
        for y in range(TILE):
            for x in range(TILE):
                f = 1.0 + 0.18 * (1 - y / TILE)
                p = img.getpixel((x, y))
                img.putpixel((x, y), tuple(min(255, int(c * f)) for c in p[:3]) + (255,))
        for _ in range(8):
            d.point((rnd.randrange(TILE), rnd.randrange(TILE)), fill=(240, 252, 255, 255))
    elif kind == "foam":
        for _ in range(16):
            x, y = rnd.randrange(TILE), rnd.randrange(TILE)
            d.ellipse([x, y, x + 3, y + 3], outline=(188, 220, 232, 255))
    elif kind == "glow":
        for x in range(0, TILE, 6):
            d.line([(x, 0), (x + 3, TILE - 1)], fill=(235, 252, 255, 255))
        for _ in range(26):
            d.point((rnd.randrange(TILE), rnd.randrange(TILE)), fill=(255, 255, 255, 255))
    elif kind == "coral":
        for x in range(3, TILE, 8):
            d.line([(x, 0), (x + 2, TILE - 1)], fill=dk, width=2)
        for _ in range(8):
            x, y = rnd.randrange(TILE), rnd.randrange(TILE)
            d.ellipse([x, y, x + 2, y + 2], fill=dk)
    elif kind == "grain":
        for _ in range(30):
            d.point((rnd.randrange(TILE), rnd.randrange(TILE)), fill=rnd.choice((dk, lt)))
    return img


# ------------------------------------------------------------------ 아이템 틀
class Item:
    def __init__(self, iid, label):
        self.id, self.label = iid, label
        self.mats = {}     # 이름 -> (기본색, 종류, 발광 여부)
        self.cubes = []

    def mat(self, name, base, kind="flat", glow=False):
        self.mats[name] = (base, kind, glow)

    def cube(self, group, name, a, b, tex, faces=None, rot=None):
        assert rot is None or (rot[1] % 22.5 == 0 and abs(rot[1]) <= 45 and rot[0] in "xyz"), rot
        for v in list(a) + list(b):
            assert -16 <= v <= 32, (name, a, b)
        self.cubes.append({"name": name, "group": group, "a": [round(v, 3) for v in a], "b": [round(v, 3) for v in b],
                           "tex": tex, "faces": faces or {}, "rot": rot})

    def shape(self, group, name, f, x0=0.0, x1=16.0, y0=0.0, y1=16.0, step=0.5):
        """f(x, y) -> (재료, z앞, z뒤) 또는 None. 가로로 이어진 같은 칸은 한 큐브로 합친다"""
        n = 0
        y = y0
        while y < y1 - 1e-9:
            run = None
            x = x0
            while x < x1 + 1e-9:
                v = f(x + step / 2, y + step / 2) if x < x1 - 1e-9 else None
                if run and v == run[2]:
                    run[1] = x + step
                else:
                    if run:
                        m, z0, z1 = run[2]
                        self.cube(group, f"{name}{n}", [run[0], y, z0], [run[1], y + step, z1], m)
                        n += 1
                    run = [x, x + step, v] if v else None
                x += step
            y += step

    # --- 텍스처
    def order(self):
        return list(self.mats)

    def slot(self, mat, var):
        i = self.order().index(mat) * 4 + var
        return i % 8, i // 8

    def atlas(self):
        img = Image.new("RGBA", (TS, TS), (0, 0, 0, 0))
        for mat, (base, kind, glow) in self.mats.items():
            t0 = make_tile(base, kind)
            for var in range(4):
                t = t0.copy()
                if not glow:
                    px = t.load()
                    for y in range(TILE):
                        for x in range(TILE):
                            r, g, b, a = px[x, y]
                            px[x, y] = (min(255, int(r * SHADE[var])), min(255, int(g * SHADE[var])), min(255, int(b * SHADE[var])), a)
                c, r = self.slot(mat, var)
                img.paste(t, (c * TILE, r * TILE))
        return img

    def face_uv(self, c, f):
        a, b = c["a"], c["b"]
        w = {"north": b[0] - a[0], "south": b[0] - a[0], "east": b[2] - a[2], "west": b[2] - a[2], "up": b[0] - a[0], "down": b[0] - a[0]}[f]
        h = {"north": b[1] - a[1], "south": b[1] - a[1], "east": b[1] - a[1], "west": b[1] - a[1], "up": b[2] - a[2], "down": b[2] - a[2]}[f]
        col, row = self.slot(c["faces"].get(f, c["tex"]), VARIANT[f])
        pw, ph = min(TILE, max(1, round(w * DENS))), min(TILE, max(1, round(h * DENS)))
        ox, oy = col * TILE + (TILE - pw) // 2, row * TILE + (TILE - ph) // 2
        return [ox, oy, ox + pw, oy + ph]

    # --- 내보내기
    def write(self):
        d = OUT / self.id
        d.mkdir(parents=True, exist_ok=True)
        tex = self.atlas()
        buf = io.BytesIO()
        tex.save(buf, "PNG")
        png = buf.getvalue()
        (d / f"{self.id}.png").write_bytes(png)
        u = lambda n: str(uuid.uuid5(NSP, f"{self.id}/{n}"))
        groups = []
        for c in self.cubes:
            if c["group"] not in groups:
                groups.append(c["group"])
        els, bbels = [], []
        for c in self.cubes:
            e = {"name": c["name"], "from": c["a"], "to": c["b"],
                 "faces": {f: {"uv": [v / TS * 16 for v in self.face_uv(c, f)], "texture": "#0"} for f in FACES}}
            be = {"name": c["name"], "uuid": u("c/" + c["name"] + str(len(bbels))), "type": "cube", "from": c["a"], "to": c["b"],
                  "origin": [8, 8, 8], "rotation": [0, 0, 0], "box_uv": False, "rescale": False, "autouv": 0, "color": 0, "locked": False,
                  "faces": {f: {"uv": self.face_uv(c, f), "texture": 0} for f in FACES}}
            if c["rot"]:
                ax, ang, org = c["rot"]
                e["rotation"] = {"angle": ang, "axis": ax, "origin": list(org)}
                be["rotation"] = [ang if ax == "x" else 0, ang if ax == "y" else 0, ang if ax == "z" else 0]
                be["origin"] = list(org)
            els.append(e)
            bbels.append(be)
        gj = [{"name": g, "origin": [8, 8, 8], "children": [i for i, c in enumerate(self.cubes) if c["group"] == g]} for g in groups]
        display = {"gui": {"rotation": [20, 30, 0], "translation": [0, -2, 0], "scale": [0.55, 0.55, 0.55]},
                   "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.25, 0.25, 0.25]},
                   "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [0.5, 0.5, 0.5]},
                   "thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [0.65, 0.65, 0.65]},
                   "thirdperson_lefthand": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [0.65, 0.65, 0.65]}}
        (d / f"{self.id}.json").write_text(json.dumps({
            "credit": "나르가스 아이템", "texture_size": [TS, TS], "textures": {"0": f"woodhaven:item/naga/{self.id}", "particle": f"woodhaven:item/naga/{self.id}"},
            "elements": els, "groups": gj, "display": display}), encoding="utf-8")
        outl = []
        for g in groups:
            outl.append({"name": g, "origin": [8, 8, 8], "uuid": u("g/" + g), "color": 0, "export": True, "visibility": True, "mirror_uv": False,
                         "isOpen": True, "locked": False, "rotation": [0, 0, 0], "children": [b["uuid"] for b, c in zip(bbels, self.cubes) if c["group"] == g]})
        (d / f"{self.id}.bbmodel").write_text(json.dumps({
            "meta": {"format_version": "4.10", "model_format": "java_block", "box_uv": False}, "name": self.id, "model_identifier": self.id,
            "resolution": {"width": TS, "height": TS}, "elements": bbels, "outliner": outl,
            "textures": [{"path": str(d / f"{self.id}.png"), "name": f"{self.id}.png", "folder": "item/naga", "namespace": "woodhaven", "id": "0",
                          "uuid": u("tex"), "source": "data:image/png;base64," + base64.b64encode(png).decode(), "mode": "bitmap",
                          "particle": True, "visible": True, "saved": True}],
            "display": display, "animations": []}), encoding="utf-8")
        return tex


# ------------------------------------------------------------------ 도형 도구
def in_poly(x, y, pts):
    inside = False
    j = len(pts) - 1
    for i in range(len(pts)):
        xi, yi = pts[i]
        xj, yj = pts[j]
        if (yi > y) != (yj > y) and x < (xj - xi) * (y - yi) / (yj - yi + 1e-12) + xi:
            inside = not inside
        j = i
    return inside


def seg_dist(x, y, a, b):
    ax, ay = a
    bx, by = b
    dx, dy = bx - ax, by - ay
    t = max(0, min(1, ((x - ax) * dx + (y - ay) * dy) / (dx * dx + dy * dy + 1e-12)))
    return math.hypot(x - (ax + t * dx), y - (ay + t * dy))


def line_dist(x, y, pts):
    return min(seg_dist(x, y, pts[i], pts[i + 1]) for i in range(len(pts) - 1))


def poly_edge_dist(x, y, pts):
    return min(seg_dist(x, y, pts[i], pts[(i + 1) % len(pts)]) for i in range(len(pts)))


ITEMS = []

# ================================================================== 1) 물결 각인 조각 (열쇠 조각)
it = Item("naga_key_fragment", "물결 각인 조각")
it.mat("stone", (50, 118, 128), "stone")
it.mat("stone_edge", (30, 78, 92), "stone")
it.mat("carve", (118, 190, 194), "stone")
it.mat("glow", (125, 242, 255), "glow", True)
SHARD = [(2.5, 2.0), (12.8, 1.5), (14.2, 6.5), (9.4, 15.2), (6.2, 11.0), (3.6, 8.0)]
CRACK = [(10.2, 14.2), (8.6, 11.4), (9.9, 8.8), (8.0, 5.8), (9.4, 3.0), (8.8, 1.2)]


def f_shard(x, y):
    if not in_poly(x, y, SHARD):
        return None
    if line_dist(x, y, CRACK) < 0.42:
        return ("glow", 6.85, 9.15)
    if poly_edge_dist(x, y, SHARD) < 0.8:
        return ("stone_edge", 7.1, 8.9)
    if abs(y - (5.0 + 0.7 * math.sin(1.3 * x))) < 0.3 or abs(y - (8.3 + 0.7 * math.sin(1.3 * x + 1.0))) < 0.3 or abs(y - (11.4 + 0.5 * math.sin(1.3 * x + 2.0))) < 0.25:
        return ("carve", 6.8, 9.2)
    return ("stone", 7.0, 9.0)


it.shape("shard", "s", f_shard, 2, 15, 1, 16)
ITEMS.append(it)


# ================================================================== 2~4) 심연의 문열쇠 (보통 · 어려움 · 지옥): 실루엣은 같고 색·발광으로 구분
def make_key(tier):
    it = Item(f"naga_key_{('normal', 'hard', 'hell')[tier]}", ("보통", "어려움", "지옥")[tier] + " 심연의 문열쇠")
    metal = ((38, 132, 144), (30, 46, 112), (12, 16, 40))[tier]
    it.mat("metal", metal, "metal")
    it.mat("rim", (198, 212, 226) if tier == 1 else (60, 110, 170) if tier == 2 else (60, 160, 170), "metal")
    it.mat("glow", (125, 242, 255) if tier < 2 else (245, 250, 255), "glow", True)
    it.mat("coral", (226, 112, 124), "coral")
    it.mat("dark", tuple(int(c * 0.55) for c in metal), "metal")
    light = [(8.0, 15.9), (9.6, 13.6), (7.0, 12.0), (9.8, 10.0), (7.4, 8.0), (8.8, 5.0), (7.5, 2.0)]

    def stem_x(y):
        return 8 + 0.8 * math.sin((y - 10.3) * 1.6)

    def f(x, y):
        dx = x - 8
        ro = (abs(dx) <= 4.2 and 9.0 <= y <= 12.5) or (dx * dx + (y - 12.5) ** 2 <= 4.2 ** 2 and y > 12.5)
        ri = (abs(dx) <= 2.6 and 10.3 <= y <= 12.5) or (dx * dx + (y - 12.5) ** 2 <= 2.6 ** 2 and y > 12.5)
        v = None
        if ro and not ri:
            edge = (dx * dx + (y - 12.5) ** 2 > 3.4 ** 2 and y > 12.5) or abs(dx) > 3.3
            v = ("rim" if (tier >= 1 and edge) else "metal", 6.9, 9.1)
        elif 7 <= x < 9 and 0 <= y < 9.6:
            v = ("metal", 7.3, 8.7)
            if tier == 1 and 7.6 <= x < 8.4 and 1.5 <= y < 9.0:
                v = ("glow", 7.3, 8.7)
        elif ri and 10.3 <= y <= 15.6 and abs(x - stem_x(y)) < 0.45:
            v = ("metal", 7.6, 8.4)
            if tier == 1:
                v = ("glow", 7.6, 8.4)
        # 산호 이빨
        for k in range(3):
            y0 = 1.0 + k * 2.4
            if 9 <= x <= 9 + 2.0 * (1 - (y - y0) / 2.0) and y0 <= y < y0 + 2.0:
                v = ("coral", 7.4, 8.6)
        for k in range(2):
            y0 = 2.2 + k * 2.6
            if 7 - 1.5 * (1 - (y - y0) / 1.6) <= x < 7 and y0 <= y < y0 + 1.6:
                v = ("coral", 7.5, 8.5)
        if tier == 0 and abs(x - stem_x(13.2)) < 0.55 and 12.8 <= y < 13.6:  # 보통: 발광 점 1개
            v = ("glow", 7.4, 8.6)
        if tier == 2 and v and v[0] != "coral" and line_dist(x, y, light) < 0.32:  # 지옥: 흰빛 번개
            v = ("glow", v[1], v[2])
        if tier == 1 and v and v[0] == "metal" and ro and (dx * dx + (y - 12.5) ** 2) < 3.0 ** 2 and abs(dx) < 3.0 and False:
            pass
        return v

    it.shape("key", "k", f, 2.5, 13.5, 0, 16.5)
    if tier == 2:  # 머리에 작은 왕관 가시
        it.cube("crown", "spike_c", [7.4, 16.4, 7.3], [8.6, 18.0, 8.7], "metal")
        it.cube("crown", "spike_l", [5.9, 15.7, 7.4], [6.9, 17.2, 8.6], "metal", None, ("z", 22.5, [6.4, 15.7, 8]))
        it.cube("crown", "spike_r", [9.1, 15.7, 7.4], [10.1, 17.2, 8.6], "metal", None, ("z", -22.5, [9.6, 15.7, 8]))
        it.cube("crown", "spike_tip", [7.6, 17.6, 7.6], [8.4, 18.2, 8.4], "glow")
    return it


for t in range(3):
    ITEMS.append(make_key(t))

# ================================================================== 5) 나르가스의 비늘 (부채꼴 방패 모양 큰 물고기 비늘)
it = Item("naga_scale", "나르가스의 비늘")
it.mat("scale_a", (28, 110, 128), "scales")
it.mat("scale_b", (22, 70, 112), "scales")
it.mat("ridge", (60, 150, 160), "metal")
it.mat("edge", (110, 236, 250), "glow", True)
it.mat("crack", (8, 18, 42), "stone")
it.mat("crack_glow", (150, 244, 255), "glow", True)
FAN_C = (8.0, -2.0)


def fan_inside(x, y):
    dx, dy = x - 8, y - 1.0
    if y < 1 or y > 15:
        return False
    half = 6.4 * math.sqrt(min(1.0, (y - 1.0) / 8.0)) if y < 9 else 6.4 * math.sqrt(max(0.0, 1 - ((y - 9.0) / 6.2) ** 2)) * 1.0 + 0.6
    if y >= 9:
        half = min(6.9, 6.9 * math.sqrt(max(0.0, 1 - ((y - 9.0) / 6.2) ** 2)) + 0.0)
        half = max(half, 0.0)
    return abs(dx) <= half


def edge_dist(x, y):
    d = 99
    for sx in (-1, 1):
        for t in range(0, 41):
            yy = 1 + t * 0.35
            if yy > 15:
                break
            half = 6.4 * math.sqrt(min(1.0, (yy - 1.0) / 8.0)) if yy < 9 else 6.9 * math.sqrt(max(0.0, 1 - ((yy - 9.0) / 6.2) ** 2))
            d = min(d, math.hypot(x - (8 + sx * half), y - yy))
    d = min(d, math.hypot(x - 8, y - 15))
    return d


CRACK_S = [(8.0, 14.6), (7.2, 12.0), (8.8, 10.0), (7.4, 7.6), (8.4, 5.0), (8.0, 2.4)]


def f_scale(x, y):
    if not fan_inside(x, y):
        return None
    if line_dist(x, y, CRACK_S) < 0.3:
        return ("crack", 7.75, 8.25) if line_dist(x, y, CRACK_S) > 0.15 else ("crack_glow", 7.7, 8.3)
    d = edge_dist(x, y)
    if d < 0.8:
        return ("edge", 7.0, 9.0)
    r = math.hypot(x - 8, y + 2.0)
    if d < 2.2:
        return ("scale_a", 7.25, 8.75)
    if abs((r % 2.3) - 1.1) < 0.28:
        return ("ridge", 7.05, 8.95)
    return ("scale_b", 7.3, 8.7)


it.shape("scale", "s", f_scale, 1, 15, 0.5, 15.5)
ITEMS.append(it)

# ================================================================== 6) 심해의 정수 (눈물 모양 물방울 구슬 + 소용돌이 + 가는 고리)
it = Item("naga_essence", "심해의 정수")
it.mat("deep", (30, 104, 170), "water")
it.mat("mid", (70, 172, 224), "water")
it.mat("light", (150, 226, 246), "water")
it.mat("glow", (200, 250, 255), "glow", True)
it.mat("silver", (196, 212, 226), "metal")


def orb_r(y):
    if y < 1.2 or y > 15:
        return 0.0
    if y < 6.0:
        return math.sqrt(max(0.0, 4.6 ** 2 - (6.0 - y) ** 2))
    return 4.6 * (1 - (y - 6.0) / 9.0) ** 1.4


y = 1.2
n = 0
while y < 15:
    r = max(0.35, orb_r(y + 0.25))
    m = "deep" if y < 5 else "mid" if y < 9.5 else "light"
    it.cube("orb", f"o{n}a", [8 - r, y, 8 - r], [8 + r, y + 0.5, 8 + r], m)
    it.cube("orb", f"o{n}b", [8 - r, y, 8 - r], [8 + r, y + 0.5, 8 + r], m, None, ("y", 45, [8, y, 8]))
    y += 0.5
    n += 1
for k in range(22):  # 표면을 감아 오르는 소용돌이(발광)
    yy = 1.8 + k * 0.52
    rr = orb_r(yy + 0.25) + 0.05
    ang = k * 0.85
    px, pz = 8 + rr * math.cos(ang), 8 + rr * math.sin(ang)
    it.cube("swirl", f"w{k}", [px - 0.35, yy, pz - 0.35], [px + 0.35, yy + 0.5, pz + 0.35], "glow")
for k in range(10):  # 빛 입자
    ang = rnd.random() * 6.28
    yy = 2.5 + rnd.random() * 9
    rr = orb_r(yy) + 0.12
    px, pz = 8 + rr * math.cos(ang), 8 + rr * math.sin(ang)
    it.cube("spark", f"p{k}", [px - 0.2, yy, pz - 0.2], [px + 0.2, yy + 0.4, pz + 0.2], "glow")
for nm, a, b in (("ring_f", [2.4, 6.2, 2.4], [13.6, 6.7, 3.0]), ("ring_b", [2.4, 6.2, 13.0], [13.6, 6.7, 13.6]),
                 ("ring_l", [2.4, 6.2, 3.0], [3.0, 6.7, 13.0]), ("ring_r", [13.0, 6.2, 3.0], [13.6, 6.7, 13.0])):
    it.cube("ring", nm, a, b, "silver")
ITEMS.append(it)

# ================================================================== 7) 가라앉은 왕관 (유물): 산호뿔 7개 + 비늘 띠 + 진주 + 따개비·해조
it = Item("naga_relic", "가라앉은 왕관")
it.mat("coral", (224, 110, 122), "coral")
it.mat("coral_tip", (250, 206, 194), "coral")
it.mat("band", (24, 84, 104), "scales")
it.mat("plate", (28, 62, 112), "metal")
it.mat("gold", (212, 182, 92), "metal")
it.mat("pearl", (240, 240, 250), "foam")
it.mat("shell", (198, 188, 166), "grain")
it.mat("kelp", (42, 120, 82), "grain")
it.mat("glow", (200, 250, 255), "glow", True)
Y0, Y1 = 3.2, 6.6
it.cube("band", "band_f", [3.6, Y0, 3.2], [12.4, Y1, 4.4], "band")
it.cube("band", "band_b", [3.6, Y0, 11.6], [12.4, Y1, 12.8], "band")
it.cube("band", "band_l", [3.2, Y0, 3.6], [4.4, Y1, 12.4], "band")
it.cube("band", "band_r", [11.6, Y0, 3.6], [12.8, Y1, 12.4], "band")
for nm, cx, cz in (("c1", 4.0, 4.0), ("c2", 12.0, 4.0), ("c3", 4.0, 12.0), ("c4", 12.0, 12.0)):
    it.cube("band", nm, [cx - 0.9, Y0, cz - 0.9], [cx + 0.9, Y1, cz + 0.9], "plate", None, ("y", 45, [cx, Y0, cz]))
for k in range(5):  # 비늘 장식 띠
    it.cube("band", f"plate{k}", [4.3 + k * 1.55, Y0 + 0.4, 2.8], [5.7 + k * 1.55, Y1 - 0.5, 3.2], "plate")
    it.cube("band", f"plate_b{k}", [4.3 + k * 1.55, Y0 + 0.4, 12.8], [5.7 + k * 1.55, Y1 - 0.5, 13.2], "plate")
it.cube("band", "rim_top", [3.4, Y1, 3.0], [12.6, Y1 + 0.5, 13.0], "gold")
it.cube("band", "rim_top_in", [4.6, Y1, 4.2], [11.4, Y1 + 0.5, 11.8], "shell")
HORNS = [(8.0, 4.2, "x", -22.5, 8.6), (5.0, 4.8, "z", 22.5, 7.2), (11.0, 4.8, "z", -22.5, 7.2), (4.4, 8.0, "z", 22.5, 6.4),
         (11.6, 8.0, "z", -22.5, 6.4), (5.6, 11.4, "x", 22.5, 6.8), (10.4, 11.4, "x", 22.5, 6.8)]
for k, (hx, hz, ax, ang, h) in enumerate(HORNS):
    org = [hx, Y1 + 0.5, hz]
    s1, s2 = h * 0.38, h * 0.34
    it.cube("horns", f"h{k}_a", [hx - 0.9, Y1 + 0.5, hz - 0.9], [hx + 0.9, Y1 + 0.5 + s1, hz + 0.9], "coral", None, (ax, ang, org))
    it.cube("horns", f"h{k}_b", [hx - 0.65, Y1 + 0.5 + s1, hz - 0.65], [hx + 0.65, Y1 + 0.5 + s1 + s2, hz + 0.65], "coral", None, (ax, ang, org))
    it.cube("horns", f"h{k}_c", [hx - 0.4, Y1 + 0.5 + s1 + s2, hz - 0.4], [hx + 0.4, Y1 + 0.5 + h - 0.2, hz + 0.4], "coral_tip", None, (ax, ang, org))
    it.cube("horns", f"h{k}_br", [hx - 0.2, Y1 + 0.5 + s1 * 0.7, hz - 1.1], [hx + 0.2, Y1 + 0.5 + s1 * 1.3, hz - 0.8], "coral", None, (ax, ang, org))
it.cube("pearl", "pearl_a", [6.9, 3.4, 1.8], [9.1, 6.0, 3.3], "pearl")
it.cube("pearl", "pearl_b", [6.9, 3.4, 1.8], [9.1, 6.0, 3.3], "pearl", None, ("y", 45, [8, 3.4, 2.55]))
it.cube("pearl", "pearl_shine", [7.2, 5.0, 1.65], [7.8, 5.6, 1.85], "glow")
it.cube("pearl", "clasp", [6.5, 3.0, 3.0], [9.5, 6.4, 3.4], "gold")
for k in range(11):  # 따개비
    hx, hz, *_ = HORNS[rnd.randrange(len(HORNS))]
    yy = Y1 + 0.5 + rnd.random() * 3.0
    it.cube("barnacle", f"b{k}", [hx - 1.0 + rnd.random() * 0.6, yy, hz - 1.0 + rnd.random() * 0.6], [hx - 0.4 + rnd.random() * 0.6, yy + 0.5, hz - 0.4 + rnd.random() * 0.6], "shell")
for k in range(5):  # 띠에 붙은 따개비
    bx = 4.0 + rnd.random() * 8
    it.cube("barnacle", f"bb{k}", [bx, Y0 - 0.3, 2.9], [bx + 0.7, Y0 + 0.5, 3.3], "shell")
for k in range(5):  # 늘어진 해조
    kx = 4.5 + k * 1.7
    for j in range(3):
        it.cube("kelp", f"k{k}{j}", [kx + (j % 2) * 0.2, 0.4 + (2 - j) * 0.9, 12.8], [kx + 0.5 + (j % 2) * 0.2, 1.3 + (2 - j) * 0.9, 13.3], "kelp")
for k in range(3):
    it.cube("kelp", f"ks{k}", [3.0 - 0.2 * k, 0.6 + k * 0.7, 6 + k * 2], [3.4 - 0.2 * k, 3.2, 6.5 + k * 2], "kelp")
ITEMS.append(it)

# ================================================================== 8) 물방울 강화석 (하급)
it = Item("naga_stone_low", "물방울 강화석")
it.mat("rim", (60, 150, 204), "water")
it.mat("body", (140, 220, 244), "water")
it.mat("core", (206, 244, 255), "water")
it.mat("shine", (255, 255, 255), "glow", True)


def drop_r(y):
    if y < 3 or y > 13.5:
        return 0
    if y < 7.5:
        return math.sqrt(max(0, 3.4 ** 2 - (7.5 - y) ** 2))
    return 3.4 * (1 - (y - 7.5) / 6.0) ** 1.3


def f_drop(x, y):
    r = drop_r(y)
    d = abs(x - 8)
    if d >= r or r < 0.2:
        return None
    t = d / r
    zh = 0.6 + 2.4 * math.sqrt(max(0, 1 - t * t))
    if (x - 6.5) ** 2 + (y - 8.5) ** 2 < 0.45:
        return ("shine", 8 - zh - 0.05, 8 + zh)
    return ("rim" if t > 0.78 else "core" if t < 0.35 else "body", 8 - zh, 8 + zh)


it.shape("drop", "d", f_drop, 4, 12, 3, 14)
ITEMS.append(it)

# ================================================================== 9) 파도 강화석 (중급)
it = Item("naga_stone_mid", "파도 강화석")
it.mat("blue", (36, 84, 160), "water")
it.mat("blue_d", (22, 48, 116), "water")
it.mat("foam", (234, 246, 252), "foam")
it.mat("glow", (140, 226, 255), "glow", True)


def wave_h(x):  # 아래 곡선: 왼쪽에서 솟아 오른쪽으로 말린다
    return 3 + 8.5 * math.sin(min(1.0, max(0.0, (x - 1.5) / 9.0)) * math.pi / 2) ** 1.4


def f_wave(x, y):
    if y < 1.5:
        return None
    body = x >= 1.5 and y <= wave_h(x) and x <= 11
    hook = ((x - 11.3) ** 2 + (y - 10.3) ** 2 <= 3.4 ** 2) and not ((x - 11.2) ** 2 + (y - 9.6) ** 2 <= 1.8 ** 2) and x >= 9.5 and y >= 9
    base = (x >= 1.5 and x <= 14.5 and y <= 3.6 and ((x - 8) / 6.5) ** 2 + ((y - 1.5) / 2.3) ** 2 <= 1.0)
    if not (body or hook or base):
        return None
    top = (y > wave_h(x) - 0.9 and body) or hook
    if top:
        return ("foam", 6.5, 9.5)
    if y < 3.6 and base:
        return ("blue_d", 6.8, 9.2)
    if int(y * 1.6) % 3 == 0:
        return ("blue_d", 6.9, 9.1)
    return ("blue", 6.8, 9.2)


it.shape("wave", "w", f_wave, 1, 15, 1, 15)
for k in range(5):
    px, py = 10.8 + k * 0.6, 12.0 + (k % 2) * 1.2
    it.cube("spray", f"sp{k}", [px, py, 7.6 + k * 0.1], [px + 0.5, py + 0.5, 8.1 + k * 0.1], "foam")
ITEMS.append(it)

# ================================================================== 10) 해일 강화석 (상급): 벽처럼 솟는 큰 파도 + 안쪽 번개 코어
it = Item("naga_stone_high", "해일 강화석")
it.mat("navy", (20, 36, 104), "water")
it.mat("teal", (28, 124, 148), "water")
it.mat("foam", (236, 248, 253), "foam")
it.mat("glow", (150, 240, 255), "glow", True)
it.mat("core", (235, 252, 255), "glow", True)
BOLT = [(7.6, 13.4), (9.0, 11.0), (7.4, 9.2), (9.2, 6.8), (7.8, 4.8), (8.6, 2.6)]


def wall_h(x):
    return 2.5 + 12.0 * math.sin(min(1.0, max(0.0, (x - 1.0) / 8.0)) * math.pi / 2) ** 1.2


def f_tsu(x, y):
    if y < 1.0 or y > 15.8:
        return None
    body = 1.0 <= x <= 10.5 and y <= wall_h(x)
    hook = ((x - 11.0) ** 2 + (y - 12.0) ** 2 <= 3.8 ** 2) and not ((x - 11.0) ** 2 + (y - 11.2) ** 2 <= 2.1 ** 2) and x >= 8.5 and y >= 10.5
    base = x >= 1.0 and x <= 15 and y <= 3.2 and ((x - 8) / 7.2) ** 2 + ((y - 1.2) / 2.2) ** 2 <= 1.0
    if not (body or hook or base):
        return None
    if body and line_dist(x, y, BOLT) < 0.55:
        return ("core" if line_dist(x, y, BOLT) < 0.28 else "glow", 6.4, 9.6)
    if hook or (body and y > wall_h(x) - 1.0):
        return ("foam", 6.3, 9.7)
    if y < 3.2 and base:
        return ("teal", 6.7, 9.3)
    return ("navy" if (int(x * 1.3) + int(y * 1.3)) % 3 else "teal", 6.6, 9.4)


it.shape("tsunami", "t", f_tsu, 1, 15.5, 1, 16)
for k in range(6):
    px, py = 11.0 + k * 0.55, 13.0 + (k % 3) * 0.9
    it.cube("spray", f"sp{k}", [px, py, 7.4 + k * 0.1], [px + 0.5, py + 0.5, 7.9 + k * 0.1], "foam")
ITEMS.append(it)

# ================================================================== 11) 조수의 진주 (무기 재료): 푸른 큰 진주
it = Item("naga_tide_pearl", "조수의 진주")
it.mat("deep", (28, 84, 190), "water")
it.mat("mid", (70, 150, 236), "water")
it.mat("light", (170, 220, 255), "water")
it.mat("glow", (230, 252, 255), "glow", True)
it.mat("gold", (212, 182, 92), "metal")
y = 2.0
n = 0
while y < 14:
    r = math.sqrt(max(0.0, 6.0 ** 2 - (y + 0.5 - 8.0) ** 2)) * 0.93
    if r > 0.4:
        m = "deep" if y < 6 else "mid" if y < 10.5 else "light"
        it.cube("pearl", f"p{n}a", [8 - r, y, 8 - r], [8 + r, y + 1, 8 + r], m)
        it.cube("pearl", f"p{n}b", [8 - r, y, 8 - r], [8 + r, y + 1, 8 + r], m, None, ("y", 45, [8, y, 8]))
    y += 1
    n += 1
for k in range(14):  # 속에서 일렁이는 물결(표면 발광 점)
    yy = 4 + k * 0.62
    ang = k * 1.15
    rr = math.sqrt(max(0.0, 6.0 ** 2 - (yy - 8) ** 2)) * 0.93 + 0.1
    it.cube("ripple", f"w{k}", [8 + rr * math.cos(ang) - 0.35, yy, 8 + rr * math.sin(ang) - 0.35], [8 + rr * math.cos(ang) + 0.35, yy + 0.5, 8 + rr * math.sin(ang) + 0.35], "glow")
it.cube("shine", "shine", [5.0, 10.4, 4.0], [6.4, 11.8, 4.8], "glow")
it.cube("ring", "ring_f", [1.6, 7.6, 1.6], [14.4, 8.2, 2.4], "gold")
it.cube("ring", "ring_b", [1.6, 7.6, 13.6], [14.4, 8.2, 14.4], "gold")
it.cube("ring", "ring_l", [1.6, 7.6, 2.4], [2.4, 8.2, 13.6], "gold")
it.cube("ring", "ring_r", [13.6, 7.6, 2.4], [14.4, 8.2, 13.6], "gold")
ITEMS.append(it)

# ================================================================== 12) 심연 산호뿔 (무기 재료): 어두운 산호뿔
it = Item("naga_abyss_coral", "심연 산호뿔")
it.mat("coral", (30, 40, 96), "coral")
it.mat("coral_l", (62, 84, 170), "coral")
it.mat("coral_d", (16, 22, 58), "coral")
it.mat("glow", (120, 240, 255), "glow", True)
it.mat("shell", (198, 188, 166), "grain")
y0 = 1.0
for k in range(9):  # 아래에서 위로 가늘어지며 오른쪽으로 휘는 뿔
    w = 5.2 - k * 0.5
    ox = 8 + 0.14 * k * k * 0.3 - 1.0
    it.cube("horn", f"h{k}a", [ox - w / 2, y0 + k * 1.5, 8 - w / 2], [ox + w / 2, y0 + k * 1.5 + 1.6, 8 + w / 2], "coral" if k % 2 else "coral_d")
    it.cube("horn", f"h{k}b", [ox - w / 2, y0 + k * 1.5, 8 - w / 2], [ox + w / 2, y0 + k * 1.5 + 1.6, 8 + w / 2], "coral" if k % 2 else "coral_d", None, ("y", 45, [ox, y0, 8]))
    it.cube("ridge", f"r{k}", [ox - w / 2 - 0.2, y0 + k * 1.5 + 1.1, 8 - w / 2 - 0.2], [ox + w / 2 + 0.2, y0 + k * 1.5 + 1.5, 8 + w / 2 + 0.2], "coral_l")
it.cube("tip", "tip", [8.6, 14.4, 7.4], [9.6, 15.9, 8.6], "glow")
for k in range(3):
    xx = 6.2 + k * 1.2
    it.cube("branch", f"b{k}", [xx - 0.6, 4.0 + k * 2.4, 5.6], [xx + 0.6, 6.4 + k * 2.4, 6.6], "coral_l", None, ("x", -22.5, [xx, 4.0 + k * 2.4, 6.1]))
for k in range(6):
    bx, by = 5.6 + rnd.random() * 4.5, 1.5 + rnd.random() * 10
    it.cube("shell", f"s{k}", [bx, by, 5.2], [bx + 0.8, by + 0.7, 5.7], "shell")
ITEMS.append(it)

# ================================================================== 13) 고대의 조개 (히든): 따개비가 붙은 소라 껍데기
it = Item("naga_ancient_shell", "고대의 조개")
it.mat("shell", (226, 214, 190), "grain")
it.mat("band", (170, 120, 96), "grain")
it.mat("inner", (240, 150, 170), "water")
it.mat("moss", (60, 120, 86), "grain")
it.mat("barn", (190, 190, 180), "grain")
it.mat("glow", (180, 248, 255), "glow", True)


def f_shell(x, y):
    dx, dy = x - 8.5, y - 8.0
    r = math.hypot(dx, dy)
    a = math.atan2(dy, dx)
    if r > 7.0:
        return None
    # 나선: 반지름이 각도에 따라 늘어난다 (r = 1.0 + 0.55 * (a + 2*pi*k))
    best = 9.9
    for k in range(3):
        rr = 1.0 + 0.55 * ((a % (2 * math.pi)) + 2 * math.pi * k)
        best = min(best, abs(r - rr))
    if best < 0.65 and r < 6.9:
        return ("band", 6.6, 9.4) if int(r * 2) % 2 == 0 else ("shell", 6.4, 9.6)
    if r < 1.2:
        return ("inner", 6.8, 9.2)
    if best < 1.3 and r < 6.9:
        return ("shell", 7.0, 9.0)
    return None


it.shape("shell", "s", f_shell, 1, 16, 1, 15, 0.75)
for k in range(10):
    ang = rnd.random() * 6.28
    rr = 2 + rnd.random() * 4.5
    px, py = 8.5 + rr * math.cos(ang), 8 + rr * math.sin(ang)
    it.cube("barn", f"b{k}", [px - 0.5, py - 0.4, 5.9], [px + 0.5, py + 0.5, 6.5], "barn" if k % 2 else "moss")
it.cube("glow", "g1", [7.6, 7.6, 5.7], [8.4, 8.4, 6.3], "glow")
it.cube("glow", "g2", [11.6, 10.0, 5.9], [12.2, 10.6, 6.3], "glow")
ITEMS.append(it)


# ------------------------------------------------------------------ 미리보기
def render_front(it, tex, S=22):
    W = 16
    img = Image.new("RGB", (W * S, W * S), (18, 28, 42))
    dr = ImageDraw.Draw(img)
    for c in sorted(it.cubes, key=lambda c: -c["a"][2]):
        a, b = c["a"], c["b"]
        x0, y0, x1, y1 = a[0] * S, (W - b[1]) * S, b[0] * S, (W - a[1]) * S
        if c["rot"]:
            px = tex.crop(tuple(it.face_uv(c, "north"))).convert("RGB").resize((1, 1))
            dr.rectangle([x0, y0, x1, y1], fill=px.getpixel((0, 0)))
            continue
        uv = it.face_uv(c, "north")
        t = tex.crop(tuple(uv))
        w, h = max(1, round(x1 - x0)), max(1, round(y1 - y0))
        t = t.resize((w, h), Image.NEAREST)
        img.paste(t.convert("RGB"), (int(x0), int(y0)), t.split()[3])
    return img


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    cols = 5
    S = 22
    rows = (len(ITEMS) + cols - 1) // cols
    sheet = Image.new("RGB", (cols * 16 * S, rows * (16 * S + 18)), (10, 16, 26))
    dr = ImageDraw.Draw(sheet)
    for i, it in enumerate(ITEMS):
        tex = it.write()
        im = render_front(it, tex, S)
        ox, oy = (i % cols) * 16 * S, (i // cols) * (16 * S + 18)
        sheet.paste(im, (ox, oy + 18))
        dr.text((ox + 4, oy + 3), f"{it.id} ({len(it.cubes)})", fill=(200, 230, 240))
        print(it.id, len(it.cubes))
    sheet.save(OUT / "naga_items_preview.png")


if __name__ == "__main__":
    main()
