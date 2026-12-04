"""작물 성장 4단계 입체(3D) 모델: 9작물 x 4단계 = 36개. 큐브만 쓰고 한 큐브는 한 축 22.5° 단위(±45°)로만 돌린다 (자바 블록 모델 규칙).
모델은 16x16x16 칸 안에 서고 바닥이 y=0 이다. 서버는 ItemDisplay 로 밭 한 칸 가운데에 띄운다 (CropManager).
텍스처는 색 타일 8x8 을 모은 작은 한 장(crops3d.png, 64x32)이고 모든 모델이 같이 쓴다.
실행: python crop_models.py [미리보기.png]  → 모델 36개의 큐브 수 점검과 미리보기"""
import json
import math
import random
import sys

from PIL import Image

NS = "woodhaven"
# 타일: 이름 -> (기본색, 흔들림). 순서가 atlas 위치(8열)
TILES = [
    ("leaf_d", "#2f6b2a", 10), ("leaf_m", "#4a9437", 10), ("leaf_l", "#7dc34f", 10), ("leaf_y", "#b9c85a", 12),
    ("stem", "#5f9140", 8), ("wood", "#9a6e3a", 10), ("wood_d", "#6f4c26", 8), ("white", "#f4f1e6", 6),
    ("yellow", "#f2c230", 8), ("tomato_r", "#d8342b", 10), ("tomato_g", "#8fc24a", 8), ("corn", "#f2c12e", 10),
    ("husk", "#7fb24a", 10), ("tassel", "#d8c070", 8), ("cab_l", "#9fd47a", 8), ("cab_c", "#c9eaa6", 8),
    ("onion", "#d9b98a", 8), ("onion_w", "#efe6cf", 6), ("garlic", "#e6dcec", 6), ("straw_r", "#e0303d", 10),
    ("seed", "#f2d27a", 14), ("pep_r", "#c8281e", 10), ("pep_g", "#4a9a30", 10), ("berry", "#3946c9", 10),
    ("berry_l", "#8aa0e8", 8), ("rice", "#e8c34a", 10), ("rice_d", "#c79a2a", 8), ("soil", "#5a3b22", 8),
    ("brown", "#7a5230", 8), ("cab_d", "#4f9a3a", 8), ("petal", "#f6e8f0", 6), ("garlic_d", "#b89ac0", 8),
]
IDX = {n: i for i, (n, _, _) in enumerate(TILES)}


def hexc(c):
    c = c.lstrip("#")
    return tuple(int(c[i:i + 2], 16) for i in (0, 2, 4))


def atlas():
    img = Image.new("RGBA", (64, 32), (0, 0, 0, 255))
    rnd = random.Random(12)
    for i, (_, col, sp) in enumerate(TILES):
        base = hexc(col)
        x0, y0 = (i % 8) * 8, (i // 8) * 8
        for y in range(8):
            for x in range(8):
                v = rnd.randint(-sp, sp)
                img.putpixel((x0 + x, y0 + y), tuple(max(0, min(255, c + v)) for c in base) + (255,))
    return img


class Model:
    def __init__(self):
        self.els = []

    def box(self, x0, y0, z0, x1, y1, z1, tile, rot=None):
        a = [round(min(x0, x1), 3), round(min(y0, y1), 3), round(min(z0, z1), 3)]
        b = [round(max(x0, x1), 3), round(max(y0, y1), 3), round(max(z0, z1), 3)]
        for v in a + b:
            assert -16 <= v <= 32, (a, b)
        i = IDX[tile]
        uv = [(i % 8) * 2, (i // 8) * 4, (i % 8) * 2 + 2, (i // 8) * 4 + 4]
        e = {"from": a, "to": b, "faces": {f: {"uv": uv, "texture": "#0"} for f in ("north", "south", "east", "west", "up", "down")}}
        if rot:
            axis, ang, org = rot
            assert ang % 22.5 == 0 and abs(ang) <= 45
            e["rotation"] = {"angle": ang, "axis": axis, "origin": [round(v, 3) for v in org]}
        self.els.append(e)

    @staticmethod
    def _slim(e):
        """보이지 않는 면을 뺀다: 아래 면(위에서 내려다보는 밭 작물이라 안 보인다)과 면적이 아주 작은 옆면(얇은 잎의 가장자리).
        작물이 수백 개 모이는 밭에서 그려야 할 면 수를 크게 줄인다 (유리창처럼 속이 비어 보이지 않게 위·긴 옆면은 남긴다)"""
        a, b = e["from"], e["to"]
        dx, dy, dz = b[0] - a[0], b[1] - a[1], b[2] - a[2]
        area = {"north": dx * dy, "south": dx * dy, "east": dz * dy, "west": dz * dy, "up": dx * dz, "down": dx * dz}
        tiny = max(dx, dy, dz) <= 1.6 # 열매·꽃술 같은 작은 조각은 모양을 지키려고 위·옆면을 다 남긴다
        thin = not tiny and min(dx, dy, dz) <= 0.6 # 납작한 잎·줄기: 넓은 두 면만 남기고 가장자리는 뺀다
        big = max(area, key=area.get)
        pair = {"north": "south", "south": "north", "east": "west", "west": "east", "up": "down", "down": "up"}
        faces = {}
        for f, v in e["faces"].items():
            if f == "down":
                continue
            if thin and f not in (big, pair[big]):
                continue
            if not tiny and area[f] < 0.75:
                continue
            faces[f] = v
        out = dict(e)
        out["faces"] = faces
        return out

    def json(self):
        assert len(self.els) <= 150, len(self.els)
        els = [self._slim(e) for e in self.els]
        return {"texture_size": [64, 32], "textures": {"0": f"{NS}:block/crops3d", "particle": f"{NS}:block/crops3d"}, "elements": els}


# ------------------------------------------------------------------ 부품
DIRS = [("+x", 0), ("+x", 45), ("+x", -45), ("-x", 0), ("-x", 45), ("-x", -45), ("+z", 0), ("-z", 0)]


def leaf(m, bx, by, bz, length, width, k, tile, droop=1.0, thick=0.5, segs=2):
    """줄기(bx,by,bz)에서 k 방향(0~7)으로 뻗는 납작한 잎. 끝쪽은 droop 만큼 아래로 처진다 (계단식)"""
    d, ang = DIRS[k % 8]
    seg = length / segs
    for s in range(segs):
        o0, o1 = s * seg, (s + 1) * seg + (0.3 if s < segs - 1 else 0)
        y0 = by - s * droop
        w = width * (1 - 0.25 * s)
        if d == "+x":
            m.box(bx + o0, y0, bz - w / 2, bx + o1, y0 + thick, bz + w / 2, tile, ("y", ang, (bx, y0, bz)) if ang else None)
        elif d == "-x":
            m.box(bx - o1, y0, bz - w / 2, bx - o0, y0 + thick, bz + w / 2, tile, ("y", ang, (bx, y0, bz)) if ang else None)
        elif d == "+z":
            m.box(bx - w / 2, y0, bz + o0, bx + w / 2, y0 + thick, bz + o1, tile)
        else:
            m.box(bx - w / 2, y0, bz - o1, bx + w / 2, y0 + thick, bz - o0, tile)


def stem(m, x, z, y0, y1, w=1.0, tile="stem"):
    m.box(x - w / 2, y0, z - w / 2, x + w / 2, y1, z + w / 2, tile)


def cube(m, cx, cy, cz, s, tile, sy=None):
    sy = sy or s
    m.box(cx - s / 2, cy, cz - s / 2, cx + s / 2, cy + sy, cz + s / 2, tile)


def stake(m, x, z, top):
    m.box(x - 0.5, 0, z - 0.5, x + 0.5, top, z + 0.5, "wood")
    m.box(x - 0.6, top - 0.6, z - 0.6, x + 0.6, top, z + 0.6, "wood_d")


def flower(m, x, y, z, tile="white"):
    cube(m, x, y, z, 1.4, tile, 0.8)
    cube(m, x, y + 0.5, z, 0.6, "yellow", 0.6)


def blades(m, specs, tile="leaf_m", w=0.9, thick=0.9, tip=None):
    """곧게 선 가는 잎(파·마늘·벼): specs = [(x, z, 높이, 기울기 x, 기울기 z)]. 위로 갈수록 한 칸씩 기울어지는 계단"""
    for x, z, hgt, lx, lz in specs:
        n = max(2, int(hgt // 2.5))
        for i in range(n):
            f0, f1 = i / n, (i + 1) / n
            ox0, oz0 = lx * f0 * f0, lz * f0 * f0
            ox1, oz1 = lx * f1 * f1, lz * f1 * f1
            t = tile if f1 < 0.75 else (tip or tile)
            m.box(x + min(ox0, ox1) - w / 2, hgt * f0, z + min(oz0, oz1) - thick / 2,
                  x + max(ox0, ox1) + w / 2, hgt * f1, z + max(oz0, oz1) + thick / 2, t)


# ------------------------------------------------------------------ 작물
def tomato(n):
    m = Model()
    if n == 0:
        stem(m, 8, 8, 0, 3, 0.8)
        leaf(m, 8, 3, 8, 3, 1.5, 0, "leaf_m", 0.4, segs=1)
        leaf(m, 8, 3, 8, 3, 1.5, 3, "leaf_m", 0.4, segs=1)
    elif n == 1:
        stem(m, 8, 8, 0, 8, 0.9)
        for i, y in enumerate((3, 5, 7)):
            leaf(m, 8, y, 8, 4, 2, (i * 3) % 8, "leaf_m")
            leaf(m, 8, y, 8, 4, 2, (i * 3 + 4) % 8, "leaf_l")
    else:
        top = 11 if n == 2 else 14
        stake(m, 11.5, 8, top + 2)
        stem(m, 8, 8, 0, top, 1.0)
        m.box(8.4, top - 3, 7.8, 11.2, top - 2.6, 8.2, "stem")  # 줄기를 말뚝에 묶은 끈
        for i, y in enumerate(range(3, top + 1, 3)):
            L = 5.5 if n == 3 else 5
            leaf(m, 8, y, 8, L, 2.6, (i * 3) % 8, "leaf_m")
            leaf(m, 8, y + 1, 8, L, 2.6, (i * 3 + 4) % 8, "leaf_d")
        leaf(m, 8, top, 8, 3, 2, 6, "leaf_l", 0.3)
        if n == 2:
            flower(m, 3.5, top - 3, 6, "yellow")
            flower(m, 12.5, top - 5, 9.5, "yellow")
            cube(m, 4.5, 4, 9.5, 1.8, "tomato_g")
            cube(m, 11.5, 5, 6, 1.8, "tomato_g")
        else:
            for x, y, z, t in ((3.5, 5, 8, "tomato_r"), (12.5, 4, 6.5, "tomato_r"), (5, 8, 11.5, "tomato_r"), (10.5, 9, 4.5, "tomato_r"), (12, 8, 10.5, "tomato_g")):
                cube(m, x, y, z, 3, t, 2.6)
                cube(m, x, y + 2.6, z, 1.4, "leaf_d", 0.5)  # 꼭지
    return m


def cabbage(n):
    m = Model()
    if n == 0:
        leaf(m, 8, 0.5, 8, 2.5, 1.8, 0, "leaf_m", 0, segs=1)
        leaf(m, 8, 0.5, 8, 2.5, 1.8, 3, "leaf_l", 0, segs=1)
    elif n == 1:
        for k in range(0, 8, 2):
            leaf(m, 8, 0.5, 8, 4, 2.4, k, "leaf_m", 0.3)
        for k in (1, 5):
            leaf(m, 8, 1.3, 8, 3, 2.2, k, "leaf_l", 0.3)
    elif n == 2:
        for k in range(8):
            leaf(m, 8, 0.5, 8, 5.5, 3, k, "cab_d" if k % 2 else "leaf_m", 0.7)
        for k in range(4):
            leaf(m, 8, 2.2, 8, 3.5, 2.6, k * 2 + 1, "leaf_l", 0.4)
        cube(m, 8, 1.5, 8, 3.5, "cab_l", 2.5)
    else:
        for k in range(8):
            leaf(m, 8, 0.5, 8, 7.5, 3.6, k, "cab_d" if k % 2 else "leaf_m", 1.2)
        for k in range(8):
            leaf(m, 8, 2.5, 8, 5.2, 3.0, k, "leaf_l" if k % 2 else "leaf_m", 0.8)
        # 둥근 결구: 쌓은 큐브로 공 모양
        for (s, y, t) in ((7, 2, "cab_l"), (9, 4, "cab_l"), (9, 7, "cab_c"), (7, 10, "cab_c"), (4.5, 12, "cab_c")):
            h = {2: 2, 4: 3, 7: 3, 10: 2, 12: 1.6}[y]
            cube(m, 8, y, 8, s, t, h)
            m.box(8 - s / 2, y, 8 - s / 2, 8 + s / 2, y + h, 8 + s / 2, t, ("y", 45, (8, y, 8)))
    return m


def corn(n):
    m = Model()
    if n == 0:
        blades(m, [(8, 8, 5, 1, 0)], "leaf_m", 0.9, 0.9)
    elif n == 1:
        blades(m, [(5.5, 8, 8, -3.5, 0), (8, 8, 10, 0, 0), (10.5, 8, 8, 3.5, 0), (8, 6, 7, 0, -2.5), (8, 10, 7, 0, 2.5)], "leaf_m", 0.9, 0.9, "leaf_l")
    else:
        top = 12 if n == 2 else 16
        stem(m, 8, 8, 0, top, 1.2)
        for i, y in enumerate(range(2, top - 1, 3)):
            L = 8 if n == 3 else 7
            k = (0, 3, 6, 7)[i % 4]
            leaf(m, 8, y + 1, 8, L, 1.6, k, "leaf_m" if i % 2 else "leaf_d", -0.5, segs=3)
            leaf(m, 8, y + 1, 8, L - 1, 1.6, (k + 3) % 8, "leaf_m", -0.4, segs=3)
        if n == 3:
            for x, y, z in ((10.2, 8, 8), (5.8, 10, 8.4)):
                cube(m, x, y, z, 2.4, "corn", 4.5)
                cube(m, x, y + 4.5, z, 2.8, "husk", 1.6)
                cube(m, x, y + 6, z, 1.2, "tassel", 1.4)
                cube(m, x, y - 1, z, 2.8, "husk", 1.2)
            for dx, dz in ((-2, 0), (2, 0), (0, -2), (0, 2), (0, 0)):
                m.box(8 + dx - 0.3, top, 8 + dz - 0.3, 8 + dx + 0.3, top + 1.4, 8 + dz + 0.3, "tassel")
    return m


def onion(n):
    m = Model()
    if n == 0:
        blades(m, [(8, 8, 4, 0, 0)], "leaf_l", 0.9, 0.9)
    elif n == 1:
        blades(m, [(6.8, 8, 6, -1.5, 0), (8, 8, 7.5, 0, 0), (9.2, 8, 6, 1.5, 0)], "leaf_m", 0.9, 0.9)
    elif n == 2:
        blades(m, [(6, 8, 8, -2, 0), (7.2, 7, 10, -1, 0), (8.8, 9, 10, 1, 0), (10, 8, 8, 2, 0), (8, 8, 9, 0, 1)], "leaf_m", 0.9, 0.9)
        m.box(6.8, 0, 6.8, 9.2, 1.3, 9.2, "onion")
    else:
        blades(m, [(6, 8, 8, -4, 0), (7.4, 7, 10, -3, 0), (8.8, 9, 10, 3, 0), (10, 8, 8, 4, 1)], "leaf_d", 0.9, 0.9, "leaf_y")
        for (s, y, h, t) in ((4.4, 0, 1.2, "onion"), (6, 1.2, 1.4, "onion"), (5.6, 2.6, 1.2, "onion_w"), (3.4, 3.8, 1.1, "onion_w"), (1.6, 4.9, 1.0, "onion_w")):
            cube(m, 8, y, 8, s, t, h)
            m.box(8 - s / 2, y, 8 - s / 2, 8 + s / 2, y + h, 8 + s / 2, t, ("y", 45, (8, y, 8)))
    return m


def strawberry(n):
    m = Model()

    def trifoliate(x, y, z, s=2.6, tile="leaf_m"):
        m.box(x - s / 2, y, z - s / 2 - s * 0.55, x + s / 2, y + 0.5, z + s / 2 - s * 0.55, tile)
        m.box(x - s * 1.05, y - 0.2, z - s / 2 + s * 0.35, x - s * 0.05, y + 0.3, z + s / 2 + s * 0.35, tile)
        m.box(x + s * 0.05, y - 0.2, z - s / 2 + s * 0.35, x + s * 1.05, y + 0.3, z + s / 2 + s * 0.35, tile)
        stem(m, x, z, y - 1.2, y, 0.5)
    if n == 0:
        trifoliate(8, 2.2, 8, 2.2)
    elif n == 1:
        for x, z in ((6, 8), (10, 7), (8, 10.5)):
            trifoliate(x, 2.4, z, 2.6)
    else:
        for x, z, t in ((5, 8, "leaf_d"), (11, 7, "leaf_m"), (8, 11, "leaf_m"), (8, 5, "leaf_l")):
            trifoliate(x, 2.8, z, 3.2, t)
        m.box(7.5, 0, 7.5, 8.5, 2.5, 8.5, "stem")
        if n == 2:
            for x, z in ((4, 5), (12, 11), (6, 12)):
                stem(m, x, z, 2, 5.5, 0.4)
                flower(m, x, 5.5, z)
        else:
            for x, z in ((3.2, 6), (12.8, 9), (6, 13), (10, 3.2)):
                stem(m, x, z, 3, 4.6, 0.4)
                cube(m, x, 0.8, z, 2.6, "straw_r", 3)
                m.box(x - 0.2, 1.2, z - 1.3, x + 0.2, 1.7, z - 0.8, "seed")
                m.box(x + 0.6, 2, z + 0.3, x + 1.0, 2.5, z + 0.8, "seed")
                cube(m, x, 3.8, z, 1.8, "leaf_d", 0.5)
            flower(m, 8.5, 5.5, 8)
    return m


def pepper(n):
    m = Model()
    if n == 0:
        stem(m, 8, 8, 0, 4, 0.8)
        leaf(m, 8, 3.6, 8, 3, 1.6, 0, "leaf_m", 0.4, segs=1)
        leaf(m, 8, 3.6, 8, 3, 1.6, 3, "leaf_m", 0.4, segs=1)
    elif n == 1:
        stem(m, 8, 8, 0, 9, 0.9)
        for i, y in enumerate((3, 5, 7, 9)):
            leaf(m, 8, y, 8, 3.8, 2, (i * 3) % 8, "leaf_m", 0.4)
            leaf(m, 8, y, 8, 3.8, 2, (i * 3 + 4) % 8, "leaf_l", 0.4)
    else:
        top = 11 if n == 2 else 13
        stem(m, 8, 8, 0, top, 1.1)
        for dx in (-1, 1):  # 곁가지
            m.box(8 + dx * 0.6, 5, 8 - 0.4, 8 + dx * 3.2, 5.8, 8 + 0.4, "stem")
        for i, y in enumerate(range(3, top + 1, 2)):
            leaf(m, 8, y, 8, 5, 2.4, (i * 3) % 8, "leaf_m" if i % 2 else "leaf_d", 0.5)
            leaf(m, 8, y, 8, 5, 2.4, (i * 3 + 4) % 8, "leaf_m", 0.5)
        if n == 2:
            flower(m, 3.5, 7, 8)
            flower(m, 12.5, 8, 6.5)
            flower(m, 6, top - 1, 11.5)
        else:
            for x, y, z, t in ((3.5, 5, 8.5, "pep_r"), (12.5, 6, 7, "pep_g"), (5.5, 4.5, 4.5, "pep_r"), (10.8, 3.5, 11.5, "pep_r"), (8, 8, 12, "pep_g")):
                cube(m, x, y, z, 1.7, t, 4)
                cube(m, x, y - 1.2, z, 1.1, t, 1.4)
                cube(m, x, y + 4, z, 1.9, "leaf_d", 0.6)
    return m


def garlic(n):
    m = Model()
    if n == 0:
        blades(m, [(8, 8, 4, 0, 0)], "leaf_m", 1.1, 0.5)
    elif n == 1:
        blades(m, [(6.8, 8, 6, -1.5, 0), (8, 8, 8, 0, 0), (9.2, 8, 6, 1.5, 0)], "leaf_m", 1.3, 0.5)
    elif n == 2:
        blades(m, [(5.8, 8, 9, -2.5, 0), (7.2, 8, 12, -1, 0), (8.8, 8, 12, 1, 0), (10.2, 8, 9, 2.5, 0), (8, 8, 10, 0, 0)], "leaf_m", 1.5, 0.5)
        m.box(7, 0, 7, 9, 1, 9, "garlic")
    else:
        blades(m, [(5.5, 8, 10, -4, 0), (7, 8, 13, -2.5, 0), (9, 8, 13, 2.5, 0), (10.5, 8, 10, 4, 0)], "leaf_d", 1.5, 0.5, "leaf_y")
        for (s, y, h, t) in ((3.6, 0, 1.0, "garlic_d"), (5.4, 1.0, 1.6, "garlic"), (5.0, 2.6, 1.2, "garlic"), (3.2, 3.8, 1.0, "garlic"), (1.3, 4.8, 1.2, "garlic_d")):
            cube(m, 8, y, 8, s, t, h)
            m.box(8 - s / 2, y, 8 - s / 2, 8 + s / 2, y + h, 8 + s / 2, t, ("y", 45, (8, y, 8)))
        for dx in (-1.2, 0, 1.2):  # 뿌리
            m.box(8 + dx - 0.2, -0.8, 7.8, 8 + dx + 0.2, 0, 8.2, "brown")
    return m


def blueberry(n):
    m = Model()
    if n == 0:
        stem(m, 8, 8, 0, 5, 0.7, "wood")
        leaf(m, 8, 4.5, 8, 3, 1.8, 0, "leaf_m", 0.3, segs=1)
        leaf(m, 8, 4.5, 8, 3, 1.8, 3, "leaf_l", 0.3, segs=1)
    elif n == 1:
        for x, h in ((6.5, 6), (8, 9), (9.5, 6)):
            stem(m, x, 8, 0, h, 0.7, "wood")
        for x, y in ((5.5, 6), (8, 9), (10.5, 6), (7, 4), (9, 4)):
            cube(m, x, y, 8, 2.8, "leaf_m", 1.5)
    else:
        top = 11 if n == 2 else 13
        for x, h, z in ((5.5, top - 3, 8), (8, top, 8), (10.5, top - 3, 8), (7, top - 4, 6), (9, top - 4, 10)):
            stem(m, x, z, 0, h, 0.9, "wood")
        cy = top * 0.3
        # 듬성듬성한 잎 덩어리 (열매가 보이도록 틈을 둔다)
        for (x, y, z, s, t) in ((8, cy, 8, 6, "leaf_d"), (5.2, cy + 2.5, 8, 3.6, "leaf_m"), (10.8, cy + 2.5, 8, 3.6, "leaf_m"), (8, cy + 2.5, 5.2, 3.6, "leaf_m"),
                                 (8, cy + 2.5, 10.8, 3.6, "leaf_m"), (8, cy + 5, 8, 5.5, "leaf_m"), (6, cy + 7.5, 7, 3.4, "leaf_l"), (10, cy + 7.2, 9, 3.4, "leaf_l")):
            cube(m, x, y, z, s, t, 2.6)
            m.box(x - s / 2, y, z - s / 2, x + s / 2, y + 2.6, z + s / 2, t, ("y", 45, (x, y, z)))
        if n == 2:
            for x, y, z in ((3.6, cy + 3, 8), (12.4, cy + 3.5, 8.6), (8, cy + 6, 3.6), (7, cy + 4, 12.4), (8, cy + 10, 8)):
                cube(m, x, y, z, 1.6, "petal", 1.5)
                cube(m, x, y - 0.8, z, 0.7, "white", 0.8)
        else:
            for x, y, z in ((3.0, cy + 2, 8), (13, cy + 3, 7.5), (8, cy + 4, 2.8), (6.5, cy + 1.5, 13.2), (10.5, cy + 3, 12.8), (3.6, cy + 6, 5.5), (12.6, cy + 7, 10), (8, cy + 10, 8)):
                cube(m, x, y, z, 2.3, "berry", 2.3)
                cube(m, x + 1.5, y - 1.0, z + 0.8, 1.9, "berry", 1.9)
                cube(m, x - 1.2, y - 0.6, z + 1.2, 1.6, "berry_l", 1.6)
                m.box(x - 0.3, y + 2.2, z - 0.3, x + 0.3, y + 2.7, z + 0.3, "leaf_d")
    return m


def rice(n):
    m = Model()
    if n == 0:
        blades(m, [(6.5, 8, 4, -1, 0), (8, 8, 5, 0, 0), (9.5, 8, 4, 1, 0)], "leaf_l", 0.7, 0.7)
    elif n == 1:
        sp = [(x, 8 + (i % 2) * 0.8, 8 + (i % 3) * 0.2, (-2, -1, 0, 0, 1, 2)[i], 0) for i, x in enumerate((4.5, 6.2, 7.5, 8.8, 10.2, 11.8))]
        blades(m, [(x, z, 9 + (i % 2), lx, lz) for i, (x, z, _, lx, lz) in enumerate(sp)], "leaf_m", 0.7, 0.7)
    elif n == 2:
        xs = (3.5, 5.2, 6.8, 8.2, 9.6, 11, 12.5)
        blades(m, [(x, 6.5 + (i % 3) * 1.4, 14 + (i % 3) * 1.2, (-4, -3, -1.5, 0, 1.5, 3, 4)[i], (-1, 0.5, 0, 1, 0, -0.5, 1)[i]) for i, x in enumerate(xs)], "leaf_m", 0.7, 0.7, "leaf_l")
    else:
        xs = (3.5, 5.2, 6.8, 8.2, 9.6, 11, 12.5)
        for i, x in enumerate(xs):
            hgt = 12 + (i % 3) * 1.5
            lx = (-3, -2, -1, 0, 1.5, 2.5, 3.5)[i]
            z = 6.5 + (i % 3) * 1.4
            blades(m, [(x, z, hgt, lx, 0)], "leaf_m", 0.7, 0.7, "leaf_y")
            tx = x + lx                                              # 무거운 이삭: 끝이 아래로 굽는 황금 낟알 줄
            for k, (dx, dy, s) in enumerate(((0.3, 0.2, 1.0), (1.0, 0.3, 1.1), (1.8, -0.3, 1.1), (2.4, -1.4, 1.0), (2.6, -2.6, 0.9), (2.5, -3.6, 0.8))):
                t = "rice" if k % 2 == 0 else "rice_d"
                m.box(tx + dx - s / 2, hgt + dy, z - s / 2, tx + dx + s / 2, hgt + dy + 1.1, z + s / 2, t)
    return m


CROPS = {"tomato": tomato, "cabbage": cabbage, "corn": corn, "onion": onion, "strawberry": strawberry,
         "pepper": pepper, "garlic": garlic, "blueberry": blueberry, "rice": rice}


def build_all():
    return {f"{c}_stage{n}": fn(n) for c, fn in CROPS.items() for n in range(4)}


def files(ns=NS):
    import io
    out = {}
    buf = io.BytesIO()
    atlas().save(buf, "PNG")
    out[f"assets/{ns}/textures/block/crops3d.png"] = buf.getvalue()
    for id_, m in build_all().items():
        out[f"assets/{ns}/models/block/{id_}.json"] = json.dumps(m.json())
        out[f"assets/{ns}/items/{id_}.json"] = json.dumps({"model": {"type": "minecraft:model", "model": f"{ns}:block/{id_}"}})
    return out


# ------------------------------------------------------------------ 미리보기 (점 투영 깊이 버퍼)
def render(m, yaw=35, pit=28, S=20):
    import numpy as np
    pts = []
    at = atlas()
    for e in m.els:
        a, b = e["from"], e["to"]
        u = e["faces"]["north"]["uv"]
        px = at.getpixel((int(u[0] * 4) + 2, int(u[1] * 2) + 2))[:3]
        n = [max(2, int((b[i] - a[i]) / 0.3) + 1) for i in range(3)]
        g = np.array(np.meshgrid(*[np.linspace(a[i], b[i], n[i]) for i in range(3)], indexing="ij")).reshape(3, -1).T
        mask = np.zeros(len(g), bool)
        for i in range(3):
            mask |= np.isclose(g[:, i], a[i]) | np.isclose(g[:, i], b[i])
        g = g[mask]
        r = e.get("rotation")
        if r:
            org = np.array(r["origin"], float)
            t = math.radians(r["angle"])
            ax = "xyz".index(r["axis"])
            i, j = [k for k in range(3) if k != ax]
            d = g - org
            ci, cj = d[:, i].copy(), d[:, j].copy()
            d[:, i] = ci * math.cos(t) - cj * math.sin(t)
            d[:, j] = ci * math.sin(t) + cj * math.cos(t)
            g = d + org
        for p in g:
            pts.append((p, px))
    P = np.array([p for p, _ in pts]) - np.array([8, 0, 8])
    C = np.array([c for _, c in pts], float)
    cy, sy, cp, sp = math.cos(math.radians(yaw)), math.sin(math.radians(yaw)), math.cos(math.radians(pit)), math.sin(math.radians(pit))
    x = P[:, 0] * cy + P[:, 2] * sy
    z = -P[:, 0] * sy + P[:, 2] * cy
    y = P[:, 1]
    uu, vv, dep = x, -(y * cp - z * sp), y * sp + z * cp
    W = Hh = 20 * S
    img = np.full((Hh, W, 3), (150, 205, 235), np.uint8)
    for k in np.argsort(-dep):
        px_, py_ = int(uu[k] * S + W / 2), int(vv[k] * S + Hh * 0.78)
        if 0 <= px_ < W - S and 0 <= py_ < Hh - S:
            shade = 0.82 + 0.18 * max(0.0, min(1.0, (y[k] / 16)))
            img[py_:py_ + S // 2, px_:px_ + S // 2] = (C[k] * shade).astype(np.uint8)
    return Image.fromarray(img)


if __name__ == "__main__":
    allm = build_all()
    for k, m in allm.items():
        print(k, len(m.els))
    if len(sys.argv) > 1:
        crops = list(CROPS)
        S = 14
        sheet = Image.new("RGB", (4 * 20 * S, len(crops) * 20 * S))
        for ci, c in enumerate(crops):
            for n in range(4):
                sheet.paste(render(allm[f"{c}_stage{n}"], S=S), (n * 20 * S, ci * 20 * S))
        sheet.save(sys.argv[1])
