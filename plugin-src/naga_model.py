"""나르가스(물 컨셉 솔로 보스) Blockbench 모델 생성기.
상체는 인간형 해신, 하체는 뱀장어 꼬리. 산호뿔 왕관, 비늘 갑옷(갈라진 틈에서 청록 발광), 오른손 삼지창, 등 지느러미 4장.
키 32픽셀(2블록, 발끝=꼬리 끝 y=0), 앞면은 -Z. 큐브 회전은 한 축·22.5° 단위만 쓴다. 텍스처는 512x512 (재료 16종 x 면 방향별 명암 4단계, 한 타일 64x64).
자세: 상체와 꼬리 윗부분은 곧게 서고, 꼬리 아랫부분은 뒤로 90° 꺾여 눕는 L자.
본 구조: root > body > (chest > (head > crown, arm_r > trident, arm_l > hand_l, fin_1), fin_2, tail_1 > (tail_2 > (fin_3, tail_3 > (fin_4, tail_4)))), hitbox
출력(models/naga/): naga.bbmodel (Blockbench 프로젝트, 본 계층·애니메이션 8개 포함), naga.json (자바 블록 내보내기, 본마다 평평한 그룹),
naga.png (본 텍스처), naga_glow.png (발광 부분만), naga_preview.png (정면·옆·뒤 간이 미리보기)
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
OUT = HERE / "models" / "naga"
TS = 512    # 텍스처 크기
TILE = 64   # 타일 크기 (모델 1픽셀 = 텍스처 4픽셀)
DENS = 4
NS = uuid.UUID("6e617267-6173-4000-8000-000000000001")


def uid(name):
    return str(uuid.uuid5(NS, name))


# ------------------------------------------------------------------ 텍스처 타일 (재료 16종 x 면 방향별 명암 4단계)
rnd = random.Random(77)


def noisy(base, spread=9):
    img = Image.new("RGBA", (TILE, TILE))
    for y in range(TILE):
        for x in range(TILE):
            v = rnd.randint(-spread, spread)
            img.putpixel((x, y), tuple(max(0, min(255, c + v)) for c in base) + (255,))
    return img


def speckle(img, color, n):
    for _ in range(n):
        img.putpixel((rnd.randrange(TILE), rnd.randrange(TILE)), color + (255,))
    return img


def scales(base, edge, hi, r=8):
    img = noisy(base, 5)
    d = ImageDraw.Draw(img)
    for row in range(-1, TILE // (r // 2) + 2):
        for col in range(-1, TILE // (2 * r) + 2):
            cx = col * 2 * r + (r if row % 2 else 0)
            cy = row * (r // 2)
            d.arc([cx - r, cy - r, cx + r, cy + r], 0, 180, fill=edge + (255,), width=2)
            d.arc([cx - r + 2, cy - r + 2, cx + r - 2, cy + r - 2], 205, 335, fill=hi + (255,))
            d.point([(cx, cy + r // 2 + 1)], fill=hi + (255,))
    return img


def glow_tile(base=(112, 240, 255)):
    img = noisy(base, 10)
    d = ImageDraw.Draw(img)
    for x in range(0, TILE, 8):
        d.line([(x, 0), (x + 4, TILE - 1)], fill=(190, 252, 255, 255))
    return speckle(img, (245, 255, 255), 50)


def cracks():
    img = scales((16, 36, 78), (8, 18, 46), (34, 78, 124))
    d = ImageDraw.Draw(img)
    for pts, w in (([(4, 0), (12, 14), (6, 26), (20, 40), (14, 52), (26, 63)], 3), ([(46, 2), (40, 18), (52, 30), (42, 46), (56, 63)], 2),
                   ([(12, 14), (28, 18)], 1), ([(40, 18), (30, 30)], 1)):
        for a, b in zip(pts, pts[1:]):
            d.line([a, b], fill=(120, 244, 255, 255), width=w)
    return img


def belly():
    img = noisy((156, 214, 224), 6)
    d = ImageDraw.Draw(img)
    for y in range(3, TILE, 8):
        d.line([(0, y), (TILE - 1, y)], fill=(104, 168, 186, 255), width=2)
        d.line([(0, y + 2), (TILE - 1, y + 2)], fill=(196, 238, 244, 255))
    return img


def coral(base=(226, 112, 124)):
    img = noisy(base, 8)
    d = ImageDraw.Draw(img)
    for x in range(4, TILE, 10):
        d.line([(x, 0), (x + 3, TILE - 1)], fill=(176, 74, 94, 255), width=2)
    for _ in range(22):
        x, y = rnd.randrange(TILE), rnd.randrange(TILE)
        d.ellipse([x, y, x + 2, y + 2], fill=(150, 56, 78, 255))
    return img


def fin():
    img = noisy((44, 152, 176), 6)
    d = ImageDraw.Draw(img)
    for x in range(-8, TILE + 8, 8):
        d.line([(x, TILE - 1), (TILE // 2 + (x - TILE // 2) // 4, 0)], fill=(14, 64, 96, 255), width=2)
    for y in range(6, TILE, 14):
        d.line([(0, y), (TILE - 1, y - 4)], fill=(90, 206, 222, 255))
    return img


def plate():
    img = noisy((20, 44, 86), 5)
    d = ImageDraw.Draw(img)
    d.rectangle([0, 0, TILE - 1, TILE - 1], outline=(52, 186, 196, 255), width=2)
    d.rectangle([4, 4, TILE - 5, TILE - 5], outline=(10, 22, 52, 255), width=2)
    for p in ((8, 8), (TILE - 9, 8), (8, TILE - 9), (TILE - 9, TILE - 9)):
        d.ellipse([p[0] - 2, p[1] - 2, p[0] + 2, p[1] + 2], fill=(120, 214, 220, 255))
    return img


def metal():
    img = noisy((84, 150, 140), 8)
    d = ImageDraw.Draw(img)
    for y in range(5, TILE, 16):
        d.line([(0, y), (TILE - 1, y)], fill=(212, 182, 92, 255), width=3)
    for _ in range(30):
        x, y = rnd.randrange(TILE), rnd.randrange(TILE)
        d.rectangle([x, y, x + 3, y + 2], fill=(52, 112, 108, 255))
    return img


def skin():
    img = noisy((52, 128, 150), 7)
    d = ImageDraw.Draw(img)
    for _ in range(8):
        x = rnd.randrange(TILE)
        d.line([(x, 0), (x + rnd.randint(-6, 6), TILE - 1)], fill=(40, 104, 126, 255))
    return speckle(img, (120, 200, 210), 24)


MATS = {  # 재료 이름: 기본 타일
    "skin": skin(),
    "scale_d": scales((18, 40, 84), (8, 20, 48), (40, 96, 138)),
    "scale_t": scales((24, 112, 128), (12, 60, 84), (70, 170, 178)),
    "belly": belly(),
    "glow": glow_tile(),
    "coral": coral(),
    "coral_tip": coral((250, 204, 192)),
    "metal": metal(),
    "fin": fin(),
    "bone": speckle(noisy((22, 62, 88), 6), (60, 120, 140), 20),
    "hair": speckle(noisy((14, 28, 62), 6), (40, 84, 130), 20),
    "eye": glow_tile((220, 255, 255)),
    "crack": cracks(),
    "plate": plate(),
    "pole": speckle(noisy((34, 74, 84), 6), (70, 130, 130), 24),
    "hand": speckle(noisy((76, 156, 166), 7), (140, 210, 214), 24),
}
ORDER = list(MATS)
GLOW_TILES = {"glow", "eye", "crack"}  # 발광(밝기 고정). crack 은 밝은 선만 발광 텍스처에 들어간다
SHADE = (1.2, 1.0, 0.78, 0.5)          # 위 · 앞(북) · 옆/뒤 · 아래
VARIANT = {"up": 0, "north": 1, "east": 2, "west": 2, "south": 2, "down": 3}


def slot(mat, var):
    i = ORDER.index(mat) * 4 + var
    return i % 8, i // 8


def shaded(mat, var):
    img = MATS[mat].copy()
    if mat in GLOW_TILES:
        return img
    f = SHADE[var]
    px = img.load()
    for y in range(TILE):
        for x in range(TILE):
            r, g, b, a = px[x, y]
            px[x, y] = (min(255, int(r * f)), min(255, int(g * f)), min(255, int(b * f)), a)
    return img


def atlas(only=None):
    img = Image.new("RGBA", (TS, TS), (0, 0, 0, 0))
    for mat in ORDER:
        if only is not None and mat not in only:
            continue
        for var in range(4):
            t = shaded(mat, var)
            if only is not None and mat == "crack":  # 밝은 선만
                px = t.load()
                for y in range(TILE):
                    for x in range(TILE):
                        if px[x, y][1] < 200:
                            px[x, y] = (0, 0, 0, 0)
            c, r = slot(mat, var)
            img.paste(t, (c * TILE, r * TILE))
    return img


# ------------------------------------------------------------------ 큐브 정의
FACES = ("north", "east", "south", "west", "up", "down")
CUBES = []  # dict(name, group, a, b, tex, faces, rot=(axis, angle, origin))


def cube(group, name, a, b, tex, faces=None, rot=None):
    assert rot is None or rot[1] % 22.5 == 0 and rot[0] in "xyz", rot
    CUBES.append({"name": name, "group": group, "a": a, "b": b, "tex": tex, "faces": faces or {}, "rot": rot})


def mirror(group, name, a, b, tex, faces=None, rot=None):
    cube(group, name, a, b, tex, faces, rot)
    m = lambda p: [16 - p[0], p[1], p[2]]
    ra = [16 - b[0], a[1], a[2]]
    rb = [16 - a[0], b[1], b[2]]
    mr = None
    if rot:
        mr = (rot[0], -rot[1] if rot[0] != "x" else rot[1], m(rot[2]))
    cube(group, name + "_m", ra, rb, tex, faces, mr)


# ---- 꼬리: 마디마다 얇게 썬 비늘 고리 + 배 줄무늬 + 등 능선
def seg(group, nm, y0, y1, cx0, cx1, w0, w1, d0, d1, n, tex):
    h = (y1 - y0) / n
    alt = "scale_t" if tex == "scale_d" else "scale_d"
    for i in range(n):
        yb = y0 + i * h
        t = (yb + h / 2 - y0) / (y1 - y0)
        cx = cx0 + (cx1 - cx0) * t
        w = w0 + (w1 - w0) * t
        d = d0 + (d1 - d0) * t
        cube(group, f"{nm}_{i}", [cx - w / 2, yb, 8 - d / 2], [cx + w / 2, yb + h, 8 + d / 2], tex if i % 2 == 0 else alt)
        cube(group, f"{nm}_ring{i}", [cx - w / 2 - 0.25, yb + h - 0.45, 8 - d / 2 - 0.25], [cx + w / 2 + 0.25, yb + h, 8 + d / 2 + 0.25], "plate")
        cube(group, f"{nm}_belly{i}", [cx - w * 0.18, yb, 8 - d / 2 - 0.15], [cx + w * 0.18, yb + h - 0.45, 8 - d / 2], "belly")
        cube(group, f"{nm}_ridge{i}", [cx - 0.35, yb + 0.1, 8 + d / 2], [cx + 0.35, yb + h - 0.1, 8 + d / 2 + 0.4], "bone")


seg("tail_1", "t1", 12.5, 17, 8, 8, 5.6, 6.6, 4.4, 5, 3, "scale_d")
seg("tail_2", "t2", 8, 12.5, 8.3, 8.1, 4.2, 5.4, 3.4, 4.2, 3, "scale_t")
seg("tail_3", "t3", 4, 8, 8.6, 8.4, 3, 4.2, 2.8, 3.4, 3, "scale_d")
seg("tail_4", "t4", 0.8, 4, 8.3, 8.5, 1.6, 2.8, 1.6, 2.4, 3, "scale_t")
cube("tail_4", "fluke_c", [6.9, 0, 7.5], [10.1, 1.2, 8.5], "fin")
mirror("tail_4", "fluke_a", [5.8, 0, 7.6], [6.9, 0.8, 8.4], "fin")
mirror("tail_4", "fluke_b", [4.7, 0.2, 7.7], [5.8, 0.7, 8.3], "fin")
cube("tail_4", "fluke_spine", [8.1, 0.2, 7.3], [8.7, 1.4, 8.7], "bone")
cube("tail_4", "tail_tipglow", [7.9, 1.2, 7.6], [9.1, 1.9, 8.4], "glow")

# ---- 허리 · 띠
cube("body", "waist", [5, 17, 6], [11, 19.5, 10], "scale_d")
cube("body", "waist_abs_a", [5.4, 17.3, 5.8], [10.6, 17.9, 6], "plate")
cube("body", "waist_abs_b", [5.2, 18.1, 5.8], [10.8, 18.6, 6], "plate")
cube("body", "belt", [4.6, 18.6, 5.6], [11.4, 19.6, 10.4], "plate")
cube("body", "belt_gem", [7.1, 18.4, 5.45], [8.9, 19.5, 5.6], "glow")
cube("body", "belt_gem_frame", [6.7, 18.2, 5.4], [9.3, 19.7, 5.5], "metal")
cube("body", "tassel_a", [6.6, 15.2, 5.15], [7.4, 18.4, 5.45], "fin")
cube("body", "tassel_b", [8.6, 15.4, 5.15], [9.4, 18.4, 5.45], "fin")
mirror("body", "hip_fin", [3.9, 17.2, 6.6], [5, 19.4, 9.4], "fin")
mirror("body", "hip_spike", [3.2, 18.0, 7.4], [3.9, 19.0, 8.6], "coral", {"up": "coral_tip"})

# ---- 가슴: 비늘판을 층층이 겹친 갑옷 + 가운데 갈라진 틈(발광)
cube("chest", "chest_main", [3.6, 19.5, 5.6], [12.4, 25, 10.4], "scale_d", {"north": "crack"})
for r in range(4):
    y = 19.9 + r * 1.25
    mirror("chest", f"chest_plate{r}", [3.8 + (r % 2) * 0.6, y, 5.3], [6.9, y + 1.2, 5.6], "scale_t" if r % 2 == 0 else "scale_d")
cube("chest", "chest_glow_a", [7.5, 20.2, 5.46], [8.5, 24.6, 5.6], "glow")
cube("chest", "chest_glow_b", [6.9, 22.6, 5.46], [7.5, 23.4, 5.6], "glow")
cube("chest", "chest_glow_c", [8.5, 21.4, 5.46], [9.1, 22.2, 5.6], "glow")
cube("chest", "chest_glow_d", [7.0, 20.4, 5.46], [7.5, 21.0, 5.6], "glow")
cube("chest", "chest_glow_e", [8.5, 23.6, 5.46], [9.1, 24.3, 5.6], "glow")
mirror("chest", "rib_a", [12.4, 20.3, 6], [12.75, 21.2, 10], "plate")
mirror("chest", "rib_b", [12.4, 21.7, 6], [12.75, 22.6, 10], "plate")
mirror("chest", "rib_c", [12.4, 23.1, 6], [12.75, 24, 10], "plate")
cube("chest", "spine", [7.4, 20, 10.4], [8.6, 24.6, 10.9], "bone")
for r in range(3):
    y = 20 + r * 1.6
    mirror("chest", f"back_plate{r}", [4.2 + (r % 2) * 0.5, y, 10.4], [7.4, y + 1.4, 10.75], "plate")
cube("chest", "collar", [3.2, 24.6, 5.1], [12.8, 25.6, 10.9], "plate")
mirror("chest", "collar_v", [6.3, 24.4, 5.0], [7.7, 25.7, 5.4], "metal")
cube("chest", "collar_back", [4, 25.6, 10.5], [12, 26.1, 10.9], "plate")
mirror("chest", "pauldron_top", [12, 24.8, 5], [15, 26.2, 11], "scale_t")
mirror("chest", "pauldron_mid", [12.4, 23.6, 5.2], [15.2, 24.8, 10.8], "plate")
mirror("chest", "pauldron_low", [12.8, 22.6, 5.4], [15.3, 23.6, 10.6], "scale_t")
mirror("chest", "pauldron_under", [12.4, 22.2, 5.6], [15.0, 22.6, 10.4], "plate")
mirror("chest", "shoulder_ball", [11.9, 22.0, 6.4], [14.6, 23.9, 9.6], "scale_t")
mirror("chest", "shoulder_fill", [12.2, 23.0, 5.5], [12.9, 26.0, 10.5], "scale_t")
mirror("chest", "pauldron_rim", [11.8, 26.2, 5.1], [15.2, 26.6, 10.9], "metal")
mirror("chest", "pauldron_spike", [13.2, 26.6, 7.5], [14.4, 29, 8.5], "coral", {"up": "coral_tip"}, ("z", -22.5, [13.8, 26.6, 8]))
mirror("chest", "pauldron_spike_s", [12.4, 26.6, 6], [13.2, 28.4, 6.8], "coral", {"up": "coral_tip"}, ("x", -22.5, [12.8, 26.6, 6.4]))

# ---- 머리: 얼굴 윤곽(턱·이마·코) + 귀지느러미 + 아가미 + 갈기
cube("head", "head_main", [5.75, 25.2, 5.75], [10.25, 29.5, 10.25], "skin")
cube("head", "neck", [6.6, 24.8, 6.6], [9.4, 25.4, 9.4], "skin")
cube("head", "jaw", [6.6, 25.0, 5.5], [9.4, 25.9, 6.2], "skin")
cube("head", "chin_frill", [7.2, 24.2, 5.5], [8.8, 25.0, 6.2], "coral", {"up": "coral_tip"})
cube("head", "nose", [7.7, 26.5, 5.5], [8.3, 27.3, 5.7], "skin")
mirror("head", "eye", [6.15, 27.15, 5.62], [7.55, 28.15, 5.75], "eye")
mirror("head", "pupil", [6.7, 27.35, 5.75], [7.1, 28.0, 5.8], "hair")
mirror("head", "lash", [5.95, 28.15, 5.55], [7.7, 28.4, 5.66], "hair")
mirror("head", "lash_tip", [5.6, 28.0, 5.55], [6.0, 28.6, 5.66], "hair")
mirror("head", "bang", [6.0, 28.85, 5.4], [7.5, 29.55, 5.7], "hair")
mirror("head", "bang_low", [5.5, 27.4, 5.42], [6.1, 29.0, 5.7], "hair")
mirror("head", "side_lock", [5.0, 23.0, 5.9], [5.7, 28.0, 6.6], "hair")
mirror("head", "blush", [6.0, 26.6, 5.46], [6.9, 27.0, 5.52], "coral")
mirror("head", "cheek", [5.4, 26.2, 6.1], [5.75, 27.4, 7.6], "plate")
for i in range(3):
    mirror("head", f"gill{i}", [5.65, 26.2 + i * 0.7, 7.6], [5.75, 26.7 + i * 0.7, 9.4], "bone")
mirror("head", "ear_fin_1", [4.5, 27.6, 7.4], [5.75, 29.6, 9], "fin")
mirror("head", "ear_fin_2", [3.7, 27, 7.6], [4.5, 28.6, 8.8], "fin")
mirror("head", "ear_fin_3", [3.1, 26.4, 7.8], [3.7, 27.6, 8.6], "bone")
cube("head", "mane", [5.6, 25.6, 9.9], [10.4, 29.6, 11.1], "hair")
for i, (x, y0) in enumerate(((5.9, 22.6), (6.9, 21.4), (7.9, 20.6), (8.9, 21.4), (9.5, 22.6))):
    cube("head", f"mane_strand{i}", [x, y0, 10.5], [x + 0.8, 26, 11.4], "hair")

# ---- 산호뿔 왕관 (가지가 갈라진다)
cube("crown", "crown_front", [5.5, 29.5, 5.5], [10.5, 30.1, 6.1], "plate")
cube("crown", "crown_back", [5.5, 29.5, 9.9], [10.5, 30.1, 10.5], "plate")
mirror("crown", "crown_side", [5.5, 29.5, 6.1], [6.1, 30.1, 9.9], "plate")
cube("crown", "crown_trunk", [7.3, 30.1, 7.3], [8.7, 31.2, 8.7], "coral")
cube("crown", "crown_top", [7.5, 31.2, 7.5], [8.5, 32, 8.5], "coral_tip")
mirror("crown", "crown_branch", [6.2, 30.3, 7.4], [7.3, 31.4, 8.6], "coral", {"up": "coral_tip"}, ("z", 22.5, [7.2, 30.3, 8]))
mirror("crown", "crown_branch_tip", [5.5, 31.3, 7.6], [6.3, 32, 8.4], "coral_tip", None, ("z", 22.5, [6.3, 31.3, 8]))
mirror("crown", "crown_outer", [5.4, 30.1, 7.5], [6.1, 31.3, 8.5], "coral", {"up": "coral_tip"}, ("z", 45, [6.1, 30.1, 8]))
cube("crown", "crown_f1", [7.4, 30.1, 6.0], [8.6, 31.2, 6.9], "coral", {"up": "coral_tip"}, ("x", -22.5, [8, 30.1, 6.5]))
cube("crown", "crown_f2", [7.6, 31, 5.5], [8.4, 31.9, 6.2], "coral_tip", None, ("x", -22.5, [8, 31, 6]))
cube("crown", "crown_b1", [7.4, 30.1, 9.1], [8.6, 31.2, 10.0], "coral", {"up": "coral_tip"}, ("x", 22.5, [8, 30.1, 9.5]))
cube("crown", "crown_b2", [7.6, 31, 9.8], [8.4, 31.9, 10.5], "coral_tip", None, ("x", 22.5, [8, 31, 10]))
cube("crown", "crown_pearl", [7.6, 29.7, 5.35], [8.4, 30.4, 5.5], "eye")

# ---- 오른팔 + 삼지창
cube("arm_r", "arm_r_upper", [12.4, 21.8, 6.8], [14.4, 24.2, 9.2], "scale_t")
cube("arm_r", "arm_r_mid", [12.45, 19.6, 6.85], [14.35, 21.8, 9.15], "scale_d")
cube("arm_r", "arm_r_elbow_fin", [14.4, 20.2, 7.4], [15.3, 21.8, 8.6], "fin")
cube("arm_r", "arm_r_gauntlet_a", [12.3, 18.4, 6.7], [14.5, 19.6, 9.3], "plate")
cube("arm_r", "arm_r_gauntlet_b", [12.2, 17.6, 6.6], [14.6, 18.4, 9.4], "metal")
cube("arm_r", "hand_r_palm", [12.7, 16.6, 6.8], [14.3, 17.6, 9.2], "hand")
for i, z in enumerate((6.55, 7.1)):
    cube("arm_r", f"hand_r_f{i}", [12.9, 15.7, z], [14.1, 16.6, z + 0.55], "hand")
cube("arm_r", "hand_r_f2", [12.9, 15.7, 8.35], [14.1, 16.6, 8.9], "hand")
cube("arm_r", "hand_r_thumb", [13.6, 16.0, 9.2], [14.4, 17.2, 9.7], "hand")
for i in range(4):
    y = 4 + i * 6.4
    cube("trident", f"pole{i}", [13, y, 7.5], [14, y + 6.4, 8.5], "pole")
    cube("trident", f"pole_ring{i}", [12.85, y - 0.3, 7.35], [14.15, y + 0.3, 8.65], "metal")
cube("trident", "pole_cap", [12.8, 3, 7.3], [14.2, 4, 8.7], "metal")
cube("trident", "pole_cap_tip", [13.2, 2.2, 7.7], [13.8, 3, 8.3], "metal")
cube("trident", "pole_wrap", [12.8, 14.6, 7.3], [14.2, 16.4, 8.7], "plate")
cube("trident", "head_collar_a", [12.5, 29.5, 7], [14.5, 30.0, 9], "metal")
cube("trident", "head_collar_b", [12.8, 30.0, 7.3], [14.2, 30.5, 8.7], "plate")
cube("trident", "prong_c1", [13.1, 30.5, 7.6], [13.9, 31.3, 8.4], "metal")
cube("trident", "prong_c2", [13.25, 31.3, 7.75], [13.75, 31.85, 8.25], "metal")
cube("trident", "prong_barb_l", [12.8, 30.8, 7.7], [13.1, 31.4, 8.3], "metal")
cube("trident", "prong_barb_r", [13.9, 30.8, 7.7], [14.2, 31.4, 8.3], "metal")
cube("trident", "prong_l1", [12.2, 30.3, 7.7], [12.9, 31.2, 8.3], "metal")
cube("trident", "prong_l2", [12.0, 31.2, 7.8], [12.6, 31.9, 8.2], "metal")
cube("trident", "prong_r1", [14.1, 30.3, 7.7], [14.8, 31.2, 8.3], "metal")
cube("trident", "prong_r2", [14.4, 31.2, 7.8], [15.0, 31.9, 8.2], "metal")
cube("trident", "prong_glow_c", [13.3, 31.85, 7.8], [13.7, 32, 8.2], "glow")
cube("trident", "prong_glow_l", [12.1, 31.8, 7.85], [12.5, 32, 8.15], "glow")
cube("trident", "prong_glow_r", [14.5, 31.8, 7.85], [14.9, 32, 8.15], "glow")
cube("trident", "tassel_a", [12.4, 26.5, 7.6], [12.8, 29.5, 8.4], "fin")
cube("trident", "tassel_b", [14.2, 27.2, 7.6], [14.6, 29.5, 8.4], "fin")
cube("trident", "tassel_c", [12.2, 24.8, 7.7], [12.5, 27, 8.3], "fin")

# ---- 왼팔 + 맨손 (손가락 마디까지)
cube("arm_l", "arm_l_upper", [1.6, 21.8, 6.8], [3.6, 24.2, 9.2], "scale_t")
cube("arm_l", "arm_l_mid", [1.65, 19.6, 6.85], [3.55, 21.8, 9.15], "scale_d")
cube("arm_l", "arm_l_elbow_fin", [0.7, 20.2, 7.4], [1.6, 21.8, 8.6], "fin")
cube("arm_l", "arm_l_bracer_a", [1.5, 18.4, 6.7], [3.7, 19.6, 9.3], "plate")
cube("arm_l", "arm_l_bracer_b", [1.4, 17.6, 6.6], [3.8, 18.4, 9.4], "metal")
cube("hand_l", "hand_l_palm", [1.7, 16.2, 6.2], [3.5, 17.6, 9.4], "hand")
for i in range(4):
    x = 1.7 + i * 0.46
    cube("hand_l", f"hand_l_f{i}a", [x, 15.2, 6.1], [x + 0.4, 16.2, 6.9], "hand")
    cube("hand_l", f"hand_l_f{i}b", [x, 14.5, 5.9], [x + 0.4, 15.2, 6.6], "hand")
cube("hand_l", "hand_l_thumb_a", [3.5, 15.8, 6.4], [4.1, 17, 7.2], "hand")
cube("hand_l", "hand_l_thumb_b", [3.9, 15.2, 6.2], [4.4, 15.9, 6.8], "hand")


# ---- 등 지느러미 4장 (페이즈마다 하나씩 빛난다: 가장자리의 glow 큐브)
def dorsal(group, y0, h, zb, d):
    cube(group, f"{group}_root_a", [7.4, y0, zb - 0.4], [8.6, y0 + h * 0.5, zb + 0.4], "bone")
    cube(group, f"{group}_root_b", [7.5, y0 + h * 0.5, zb - 0.2], [8.5, y0 + h * 0.8, zb + 0.3], "bone")
    cube(group, f"{group}_p1", [7.6, y0, zb], [8.4, y0 + h, zb + d * 0.5], "fin")
    cube(group, f"{group}_p2", [7.6, y0 + h * 0.2, zb + d * 0.5], [8.4, y0 + h * 0.85, zb + d * 0.8], "fin")
    cube(group, f"{group}_p3", [7.6, y0 + h * 0.45, zb + d * 0.8], [8.4, y0 + h * 0.7, zb + d], "fin")
    cube(group, f"{group}_s1", [7.5, y0, zb + d * 0.5 - 0.15], [8.5, y0 + h * 0.9, zb + d * 0.5 + 0.15], "bone")
    cube(group, f"{group}_s2", [7.5, y0 + h * 0.2, zb + d * 0.8 - 0.15], [8.5, y0 + h * 0.75, zb + d * 0.8 + 0.15], "bone")
    cube(group, f"{group}_s3", [7.5, y0 + h * 0.45, zb + d - 0.15], [8.5, y0 + h * 0.7, zb + d + 0.1], "bone")
    cube(group, f"{group}_tip", [7.7, y0 + h, zb], [8.3, y0 + h + 0.5, zb + d * 0.5], "coral_tip")
    cube(group, f"{group}_glow_l", [7.5, y0 + 0.3, zb + 0.2], [7.6, y0 + h - 0.3, zb + d * 0.45], "glow")
    cube(group, f"{group}_glow_r", [8.4, y0 + 0.3, zb + 0.2], [8.5, y0 + h - 0.3, zb + d * 0.45], "glow")


dorsal("fin_1", 21, 8.5, 10.9, 3.2)
dorsal("fin_2", 15.2, 5.5, 10.8, 2.6)
dorsal("fin_3", 8.6, 4.4, 9.9, 2.2)
dorsal("fin_4", 4.4, 3.4, 9.6, 1.8)


# ======================================================================== 3차: 디테일 층 (작은 큐브를 많이 쌓는다)
R = random.Random(2026)


def tail_scales(group, nm, y0, y1, cx0, cx1, w0, w1, d0, d1, n):
    """꼬리 마디마다 비늘 조각 2줄(엇갈림): 앞 2 · 옆 4 · 뒤 2 = 줄당 8개"""
    h = (y1 - y0) / n
    for i in range(n):
        yb = y0 + i * h
        t = (yb + h / 2 - y0) / (y1 - y0)
        cx, w, d = cx0 + (cx1 - cx0) * t, w0 + (w1 - w0) * t, d0 + (d1 - d0) * t
        for row in range(2):
            ya, hh = yb + 0.05 + row * h * 0.5, h * 0.42
            off = 0 if row == 0 else w * 0.09
            tx = "scale_t" if (i + row) % 2 == 0 else "scale_d"
            ww = w * 0.24
            for sgn in (-1, 1):
                xc = cx + sgn * w * 0.33 + off
                cube(group, f"{nm}_sf{i}{row}{sgn}", [xc - ww / 2, ya, 8 - d / 2 - 0.3], [xc + ww / 2, ya + hh, 8 - d / 2 - 0.02], tx)
                xb = cx + sgn * w * 0.3 + off
                cube(group, f"{nm}_sb{i}{row}{sgn}", [xb - ww / 2, ya, 8 + d / 2 + 0.02], [xb + ww / 2, ya + hh, 8 + d / 2 + 0.3], tx)
                for zs in (-1, 1):
                    zc = 8 + zs * d * 0.22 + off * 0.5
                    x0 = cx + sgn * (w / 2 + 0.02)
                    x1 = cx + sgn * (w / 2 + 0.3)
                    cube(group, f"{nm}_ss{i}{row}{sgn}{zs}", [min(x0, x1), ya, zc - ww * 0.4], [max(x0, x1), ya + hh, zc + ww * 0.4], tx)


tail_scales("tail_1", "t1", 12.5, 17, 8, 8, 5.6, 6.6, 4.4, 5, 3)
tail_scales("tail_2", "t2", 8, 12.5, 8.3, 8.1, 4.2, 5.4, 3.4, 4.2, 3)
tail_scales("tail_3", "t3", 4, 8, 8.6, 8.4, 3, 4.2, 2.8, 3.4, 3)
tail_scales("tail_4", "t4", 0.8, 4, 8.3, 8.5, 1.6, 2.8, 1.6, 2.4, 3)
# 꼬리 옆 리본 지느러미 (마디마다 한 쌍)
for grp, nm, y0, y1, cx0, cx1, w0, w1, n in (("tail_1", "t1", 12.5, 17, 8, 8, 5.6, 6.6, 3), ("tail_2", "t2", 8, 12.5, 8.3, 8.1, 4.2, 5.4, 3),
                                              ("tail_3", "t3", 4, 8, 8.6, 8.4, 3, 4.2, 3)):
    h = (y1 - y0) / n
    for i in range(n):
        yb = y0 + i * h
        t = (yb + h / 2 - y0) / (y1 - y0)
        cx, w = cx0 + (cx1 - cx0) * t, w0 + (w1 - w0) * t
        for sgn in (-1, 1):
            xe = cx + sgn * (w / 2 + 0.3)
            cube(grp, f"{nm}_rib{i}{sgn}", [min(xe, xe + sgn * 0.9), yb + 0.2, 7.7], [max(xe, xe + sgn * 0.9), yb + h - 0.2, 8.3], "fin")
            cube(grp, f"{nm}_ribtip{i}{sgn}", [min(xe + sgn * 0.9, xe + sgn * 1.3), yb + 0.4, 7.8], [max(xe + sgn * 0.9, xe + sgn * 1.3), yb + h - 0.5, 8.2], "bone")

# 가슴 비늘판 위의 작은 비늘 + 리벳
for r in range(4):
    y = 19.9 + r * 1.25
    for k in range(2):
        mirror("chest", f"cscale{r}{k}", [4.0 + k * 1.4 + (r % 2) * 0.6, y + 0.15, 5.16], [5.3 + k * 1.4 + (r % 2) * 0.6, y + 0.65, 5.3], "plate")
        mirror("chest", f"cscale_b{r}{k}", [4.0 + k * 1.4 + (r % 2) * 0.6, y + 0.65, 5.16], [5.3 + k * 1.4 + (r % 2) * 0.6, y + 1.1, 5.3], "coral_tip" if (r + k) % 4 == 0 else "scale_t")
for r in range(3):
    for k in range(2):
        mirror("chest", f"bscale{r}{k}", [4.4 + k * 1.4, 20 + r * 1.6 + 0.1, 10.75], [5.6 + k * 1.4, 20 + r * 1.6 + 1.2, 10.9], "scale_t")
for r in range(3):  # 옆구리 비늘
    for z in (6.4, 8.2):
        mirror("chest", f"sscale{r}{int(z)}", [12.75, 20.3 + r * 1.4, z], [13.0, 21.2 + r * 1.4, z + 1.4], "scale_t")
for k in range(5):  # 어깨 리벳
    mirror("chest", f"rivet{k}", [12.1 + (k % 2) * 0.4, 26.6, 5.4 + k * 1.2], [12.6 + (k % 2) * 0.4, 27.0, 5.9 + k * 1.2], "metal")
for k in range(7):  # 어깨 따개비(작은 산호 덩이)
    x, z = 12.4 + R.random() * 2.2, 5.6 + R.random() * 4.6
    s = 0.4 + R.random() * 0.4
    mirror("chest", f"barnacle{k}", [x, 26.6, z], [x + s, 26.6 + 0.4 + R.random() * 0.5, z + s], "coral", {"up": "coral_tip"})
for k in range(4):  # 갑옷 아랫단 술
    mirror("chest", f"hem{k}", [3.9 + k * 0.95, 18.9, 5.5], [4.7 + k * 0.95, 19.5, 5.62], "plate")

# 머리: 이빨 · 입술 · 콧구멍 · 눈썹 · 수염지느러미 · 볼 비늘
cube("head", "lip", [7.2, 25.6, 5.4], [8.8, 25.9, 5.5], "coral")
for k in range(4):
    mirror("head", f"cheek_scale{k}", [5.55, 26.0 + k * 0.5, 6.2 + (k % 2) * 0.7], [5.7, 26.45 + k * 0.5, 6.9 + (k % 2) * 0.7], "scale_t")
for k in range(3):  # 수염지느러미 (길게 늘어진다)
    mirror("head", f"whisker{k}", [5.0 - k * 0.5, 24.4 - k * 1.1, 6.0], [5.4 - k * 0.5, 25.6 - k * 0.7, 6.6], "fin", None, ("z", 22.5, [5.4 - k * 0.5, 25.6, 6.3]))
for k in range(4):
    cube("head", f"mane_top{k}", [5.9 + k * 1.2, 29.5, 10.0], [6.7 + k * 1.2, 30.1 + (k % 2) * 0.4, 10.8], "hair")
for k in range(4):
    cube("head", f"mane_low{k}", [6.2 + k * 0.9, 19.6 + (k % 2) * 0.7, 10.9], [6.8 + k * 0.9, 22.2 + (k % 2) * 0.7, 11.5], "hair")
cube("head", "hair_tie_a", [5.7, 25.7, 10.8], [10.3, 26.2, 11.6], "metal")
cube("head", "hair_tie_b", [6, 23.2, 10.9], [10, 23.6, 11.6], "metal")

# 산호 왕관: 복셀 가지 (각 자리에서 위로 자라며 갈라진다)
for k in range(7):
    ang = k * 2 * math.pi / 7 + 0.3
    bx, bz = 8 + 2.5 * math.cos(ang), 8 + 2.5 * math.sin(ang)
    x, y, z = bx, 30.1, bz
    for step in range(R.randint(2, 3)):
        s = 0.62 - step * 0.07
        cube("crown", f"coral{k}_{step}", [x - s / 2, y, z - s / 2], [x + s / 2, y + 0.55, z + s / 2], "coral", {"up": "coral_tip"} if step >= 2 else None)
        y += 0.5
        if step == 1:
            for sgn in (-1, 1):
                fx, fz = x + sgn * 0.45 * math.sin(ang), z - sgn * 0.45 * math.cos(ang)
                cube("crown", f"coral{k}_f{sgn}", [fx - 0.2, y - 0.1, fz - 0.2], [fx + 0.2, min(31.95, y + 0.55), fz + 0.2], "coral_tip")
        x += (R.random() - 0.5) * 0.3
        z += (R.random() - 0.5) * 0.3
for k in range(6):  # 왕관 테두리 보석/진주
    cube("crown", f"crown_gem{k}", [5.7 + k * 0.8, 29.9, 5.4], [6.2 + k * 0.8, 30.35, 5.5], "eye" if k % 2 == 0 else "metal")

# 삼지창: 나선 장식 · 룬 발광 · 창머리 장식
for k in range(12):
    y = 6 + k * 1.9
    a = (k % 4) * math.pi / 2
    px, pz = 13.5 + 0.6 * math.cos(a), 8 + 0.6 * math.sin(a)
    cube("trident", f"spiral{k}", [px - 0.28, y, pz - 0.28], [px + 0.28, y + 0.7, pz + 0.28], "metal" if k % 3 else "plate")
for k in range(5):
    cube("trident", f"rune{k}", [13.25, 8 + k * 4.4, 7.4], [13.75, 9 + k * 4.4, 7.5], "glow")
for k in range(4):
    cube("trident", f"scroll{k}", [12.4 + (k % 2) * 1.5, 29.0 + (k // 2) * 0.35, 7.7], [12.9 + (k % 2) * 1.5, 29.5 + (k // 2) * 0.35, 8.3], "metal")
cube("trident", "head_jewel", [13.25, 29.6, 6.85], [13.75, 30.2, 7.0], "glow")
cube("trident", "head_jewel_b", [13.25, 29.6, 9.0], [13.75, 30.2, 9.15], "glow")
for k in range(3):
    cube("trident", f"wrap{k}", [12.9, 9 + k * 0.5 + 5, 7.4], [14.1, 9.4 + k * 0.5 + 5, 8.6], "hair")

# 팔: 비늘 · 가시 · 손톱
for k in range(3):
    cube("arm_r", f"arm_r_scale{k}", [12.35, 20 + k * 1.3, 6.55], [14.45, 20.9 + k * 1.3, 6.8], "scale_t")
    cube("arm_r", f"arm_r_scale_b{k}", [12.35, 20 + k * 1.3, 9.2], [14.45, 20.9 + k * 1.3, 9.45], "scale_t")
    cube("arm_l", f"arm_l_scale{k}", [1.55, 20 + k * 1.3, 6.55], [3.65, 20.9 + k * 1.3, 6.8], "scale_t")
    cube("arm_l", f"arm_l_scale_b{k}", [1.55, 20 + k * 1.3, 9.2], [3.65, 20.9 + k * 1.3, 9.45], "scale_t")
for k in range(3):
    cube("arm_r", f"arm_r_spike{k}", [14.5, 18.6 + k * 0.4, 7.6 + k * 0.4], [15.1 + k * 0.2, 19.0 + k * 0.4, 8.0 + k * 0.4], "coral_tip")
    cube("arm_l", f"arm_l_spike{k}", [0.9 - k * 0.2, 18.6 + k * 0.4, 7.6 + k * 0.4], [1.5, 19.0 + k * 0.4, 8.0 + k * 0.4], "coral_tip")
for k in range(4):
    cube("hand_l", f"claw{k}", [1.75 + k * 0.46, 14.0, 5.75], [2.1 + k * 0.46, 14.5, 6.2], "bone")
for k in range(3):
    cube("arm_r", f"hand_r_claw{k}", [13.0, 15.3, 6.45 + k * 0.5 if k < 2 else 8.9], [13.9, 15.7, 6.8 + k * 0.5 if k < 2 else 9.2], "bone")

# 허리 치마(앞뒤·옆 판) + 허리띠 징
for k in range(5):
    cube("body", f"skirt_f{k}", [4.8 + k * 1.25, 15.8 - (k % 2) * 0.8, 5.55], [5.9 + k * 1.25, 17.1, 5.7], "plate")
    cube("body", f"skirt_b{k}", [4.8 + k * 1.25, 15.8 - (k % 2) * 0.8, 10.3], [5.9 + k * 1.25, 17.1, 10.45], "plate")
for k in range(6):
    cube("body", f"belt_stud{k}", [4.8 + k * 1.1, 19.0, 5.4], [5.2 + k * 1.1, 19.4, 5.52], "metal")

# 지느러미 살(rays): 막 위에 갈라지는 가시를 부채꼴로
for grp, y0, h, zb, d in (("fin_1", 21, 8.5, 10.9, 3.2), ("fin_2", 15.2, 5.5, 10.8, 2.6), ("fin_3", 8.6, 4.4, 9.9, 2.2), ("fin_4", 4.4, 3.4, 9.6, 1.8)):
    for k in range(5):
        yy = y0 + h * (0.1 + k * 0.17)
        cube(grp, f"{grp}_ray{k}", [7.55, yy, zb + d * 0.1], [8.45, yy + 0.25, zb + d * (0.55 + 0.1 * k)], "bone", None, ("x", 22.5 * (1 if k % 2 else -1), [8, yy, zb + d * 0.1]) if k in (1, 3) else None)
    for k in range(4):
        cube(grp, f"{grp}_saw{k}", [7.6, y0 + h * (0.55 + 0.12 * k), zb + d - 0.1], [8.4, y0 + h * (0.65 + 0.12 * k), zb + d + 0.35 - k * 0.05], "fin")
    cube(grp, f"{grp}_crest", [7.5, y0 + h + 0.5, zb + 0.2], [8.5, y0 + h + 0.9, zb + d * 0.4], "coral_tip")


# ======================================================================== 곡선 꼬리: 허리에서 내려오며 22.5°씩 천천히 휘어 뒤로 눕는다
# 꼬리를 12조각으로 나눠 조각마다 피치(수직에서 뒤로 기운 각도)를 주고, 조각 중심을 이은 경로를 따라 배치한다.
# 큐브 회전은 ±45°까지만 되므로 45°를 넘는 조각은 큐브를 90° 축 교환한 뒤 나머지 각도만 회전한다.
CUBES[:] = [c for c in CUBES if c["group"] not in ("tail_1", "tail_2", "tail_3", "tail_4", "fin_3", "fin_4")]
LEN_K = 1.5
FLIP = {"down": "north", "up": "south", "south": "down", "north": "up", "east": "east", "west": "west"}
SLICES = []  # 위(허리)에서 아래(꼬리 끝) 순서


def add_slices(group, nm, y0, y1, cx0, cx1, w0, w1, d0, d1, n, tex):
    h = (y1 - y0) / n
    alt = "scale_t" if tex == "scale_d" else "scale_d"
    for i in reversed(range(n)):
        t = (i * h + h / 2) / (y1 - y0)
        SLICES.append({"group": group, "nm": f"{nm}{i}", "i": i, "h": h * LEN_K, "cx": cx0 + (cx1 - cx0) * t, "w": w0 + (w1 - w0) * t,
                       "d": d0 + (d1 - d0) * t, "tex": tex if i % 2 == 0 else alt})


add_slices("tail_1", "t1", 12.5, 17, 8, 8, 5.6, 6.6, 4.4, 5, 3, "scale_d")
add_slices("tail_2", "t2", 8, 12.5, 8.3, 8.1, 4.2, 5.4, 3.4, 4.2, 3, "scale_t")
add_slices("tail_3", "t3", 4, 8, 8.6, 8.4, 3, 4.2, 2.8, 3.4, 3, "scale_d")
add_slices("tail_4", "t4", 0.8, 4, 8.3, 8.5, 1.6, 2.8, 1.6, 2.4, 3, "scale_t")
THETA = [0, 0, 0, 22.5, 22.5, 45, 45, 67.5, 67.5, 90, 90, 90]
assert len(THETA) == len(SLICES)


def place(group, name, a, b, tex, faces, th, C):
    """조각 로컬 상자(x 절대, y·z 는 조각 중심 기준)를 월드로 옮겨 큐브로 등록"""
    cy, cz = C
    if th <= 45:
        rot = ("x", -th, [8, cy, cz]) if th else None
        cube(group, name, [a[0], cy + a[1], cz + a[2]], [b[0], cy + b[1], cz + b[2]], tex, faces, rot)
    else:
        ff = {FLIP[f]: (faces or {}).get(f, tex) for f in FACES}
        rot = ("x", 90 - th, [8, cy, cz]) if th < 90 else None
        cube(group, name, [a[0], cy + a[2], cz - b[1]], [b[0], cy + b[2], cz - a[1]], tex, ff, rot)


PIV = {}
py, pz = 17.0, 8.0
for idx, sl in enumerate(SLICES):
    th = THETA[idx]
    r = math.radians(th)
    ty, tz = -math.cos(r), math.sin(r)        # 꼬리 진행 방향
    by, bz = math.sin(r), math.cos(r)         # 등(뒤) 방향
    h, cx, w, d, tex, g, nm = sl["h"], sl["cx"], sl["w"], sl["d"], sl["tex"], sl["group"], sl["nm"]
    if g not in PIV:
        PIV[g] = (cx, py, pz)
    C = (py + ty * h / 2, pz + tz * h / 2)
    sl["C"] = C
    sl["B"] = (by, bz)
    P = lambda *a: place(g, f"{nm}_{a[0]}", a[1], a[2], a[3], a[4] if len(a) > 4 else None, th, C)
    P("main", [cx - w / 2, -h / 2 - 0.35, -d / 2], [cx + w / 2, h / 2 + 0.35, d / 2], tex)
    P("ring", [cx - w / 2 - 0.25, h / 2 - 0.5, -d / 2 - 0.25], [cx + w / 2 + 0.25, h / 2, d / 2 + 0.25], "plate")
    P("belly", [cx - w * 0.18, -h / 2, -d / 2 - 0.15], [cx + w * 0.18, h / 2 - 0.5, -d / 2], "belly")
    P("ridge", [cx - 0.35, -h / 2 + 0.1, d / 2], [cx + 0.35, h / 2 - 0.1, d / 2 + 0.4], "bone")
    for row in range(2):
        ya, hh = -h / 2 + 0.05 + row * h * 0.5, h * 0.42
        off = 0 if row == 0 else w * 0.09
        tx = "scale_t" if (idx + row) % 2 == 0 else "scale_d"
        ww = w * 0.24
        for sgn in (-1, 1):
            xc = cx + sgn * w * 0.33 + off
            P(f"sf{row}{sgn}", [xc - ww / 2, ya, -d / 2 - 0.3], [xc + ww / 2, ya + hh, -d / 2 - 0.02], tx)
            xb = cx + sgn * w * 0.3 + off
            P(f"sb{row}{sgn}", [xb - ww / 2, ya, d / 2 + 0.02], [xb + ww / 2, ya + hh, d / 2 + 0.3], tx)
            for zs in (-1, 1):
                zc = zs * d * 0.22 + off * 0.5
                x0, x1 = cx + sgn * (w / 2 + 0.02), cx + sgn * (w / 2 + 0.3)
                P(f"ss{row}{sgn}{zs}", [min(x0, x1), ya, zc - ww * 0.4], [max(x0, x1), ya + hh, zc + ww * 0.4], tx)
    if g != "tail_4":  # 옆 리본 지느러미
        for sgn in (-1, 1):
            xe = cx + sgn * (w / 2 + 0.3)
            P(f"rib{sgn}", [min(xe, xe + sgn * 0.9), -h / 2 + 0.2, -0.3], [max(xe, xe + sgn * 0.9), h / 2 - 0.2, 0.3], "fin")
            P(f"ribtip{sgn}", [min(xe + sgn * 0.9, xe + sgn * 1.3), -h / 2 + 0.4, -0.2], [max(xe + sgn * 0.9, xe + sgn * 1.3), h / 2 - 0.5, 0.2], "bone")
    # 등 지느러미 fin_3 (조각 4) · fin_4 (조각 7)
    fg = {4: "fin_3", 7: "fin_4"}.get(idx)
    if fg:
        PIV[fg] = (8, C[0] + by * d / 2, C[1] + bz * d / 2)
        Q = lambda nn, a, b, tx: place(fg, f"{fg}_{nn}", a, b, tx, None, th, C)
        Q("root", [7.4, -h / 2, d / 2 - 0.1], [8.6, h / 2, d / 2 + 0.5], "bone")
        Q("p1", [7.6, -h / 2, d / 2 + 0.3], [8.4, h / 2 + 1.2, d / 2 + 1.6], "fin")
        Q("p2", [7.6, -h / 2 + 0.4, d / 2 + 1.6], [8.4, h / 2 + 0.6, d / 2 + 2.5], "fin")
        Q("p3", [7.6, -0.2, d / 2 + 2.5], [8.4, h / 2 - 0.2, d / 2 + 3.1], "fin")
        Q("s1", [7.5, -h / 2, d / 2 + 1.5], [8.5, h / 2 + 1.0, d / 2 + 1.8], "bone")
        Q("s2", [7.5, -h / 2 + 0.4, d / 2 + 2.45], [8.5, h / 2 + 0.4, d / 2 + 2.7], "bone")
        Q("tip", [7.7, h / 2 + 1.2, d / 2 + 0.3], [8.3, h / 2 + 1.7, d / 2 + 1.6], "coral_tip")
        Q("glow_l", [7.5, -h / 2 + 0.2, d / 2 + 0.4], [7.6, h / 2 + 0.9, d / 2 + 1.5], "glow")
        Q("glow_r", [8.4, -h / 2 + 0.2, d / 2 + 0.4], [8.5, h / 2 + 0.9, d / 2 + 1.5], "glow")
    py, pz = py + ty * h, pz + tz * h
    if idx == len(SLICES) - 1:  # 꼬리 끝 지느러미
        hl = h / 2
        T = lambda nn, a, b, tx: place("tail_4", f"fluke_{nn}", a, b, tx, None, th, C)
        T("c", [6.9, -hl - 1.4, -0.5], [10.1, -hl + 0.2, 0.5], "fin")
        T("a", [5.8, -hl - 1.2, -0.4], [6.9, -hl + 0.3, 0.4], "fin")
        T("b", [4.7, -hl - 0.9, -0.4], [5.8, -hl + 0.4, 0.4], "fin")
        T("a_m", [10.1, -hl - 1.2, -0.4], [11.2, -hl + 0.3, 0.4], "fin")
        T("b_m", [11.2, -hl - 0.9, -0.4], [12.3, -hl + 0.4, 0.4], "fin")
        T("spine", [8.1, -hl - 1.2, -0.7], [8.7, -hl + 0.2, 0.7], "bone")
        T("glow", [7.9, -hl - 0.1, -0.5], [9.1, -hl + 0.7, 0.5], "glow")

for k, g in (("tail_2", "tail_2"), ("tail_3", "tail_3"), ("tail_4", "tail_4")):
    pass
PIVOTS = dict(PIV)
print("tail path end", round(py, 2), round(pz, 2), "pivots", {k: tuple(round(v, 2) for v in p) for k, p in PIVOTS.items()})


# ======================================================================== 팔 자세: 두 팔을 앞으로 굽힌다
# 오른팔(+x)은 팔꿈치를 굽혀 삼지창을 몸 앞에서 움켜쥐고, 왼팔(-x)은 손바닥을 펴 앞으로 내민다
CUBES[:] = [c for c in CUBES if c["group"] not in ("arm_r", "arm_l", "hand_l")]
TZ = -4.3  # 삼지창을 몸 앞으로 (자루 중심 z = 8 + TZ = 3.7)
for c in CUBES:
    if c["group"] == "trident":
        c["a"] = [c["a"][0], c["a"][1], c["a"][2] + TZ]
        c["b"] = [c["b"][0], c["b"][1], c["b"][2] + TZ]
        if c["rot"]:
            o = c["rot"][2]
            c["rot"] = (c["rot"][0], c["rot"][1], [o[0], o[1], o[2] + TZ])

# 오른팔
cube("arm_r", "arm_r_upper", [12.4, 20.4, 6.8], [14.4, 24.2, 9.2], "scale_t")
for k in range(3):
    cube("arm_r", f"arm_r_scale{k}", [12.35, 21.0 + k * 1.05, 6.55], [14.45, 21.8 + k * 1.05, 6.8], "scale_d")
    cube("arm_r", f"arm_r_scale_b{k}", [12.35, 21.0 + k * 1.05, 9.2], [14.45, 21.8 + k * 1.05, 9.45], "scale_d")
cube("arm_r", "arm_r_elbow", [12.3, 19.2, 6.6], [14.5, 20.5, 9.4], "plate")
cube("arm_r", "arm_r_elbow_fin", [14.5, 19.5, 7.6], [15.4, 20.9, 8.8], "fin")
for k in range(2):
    cube("arm_r", f"arm_r_spike{k}", [14.5, 19.1 + k * 0.7, 7.0 + k * 1.2], [15.1 + k * 0.2, 19.5 + k * 0.7, 7.4 + k * 1.2], "coral_tip")
cube("arm_r", "arm_r_fore", [12.5, 19.1, 4.6], [14.3, 20.5, 6.8], "scale_t")
for k in range(2):
    cube("arm_r", f"arm_r_fore_scale{k}", [12.45, 20.5, 4.9 + k * 1.0], [14.35, 20.75, 5.7 + k * 1.0], "scale_d")
cube("arm_r", "arm_r_gauntlet_a", [12.4, 18.9, 5.0], [14.4, 20.7, 6.2], "plate")
cube("arm_r", "arm_r_gauntlet_b", [12.3, 18.8, 4.45], [14.5, 20.8, 5.0], "metal")
cube("arm_r", "hand_r_palm", [12.6, 18.8, 2.7], [14.4, 20.4, 4.45], "hand")
for k in range(4):  # 자루를 감아 쥔 손가락: 앞쪽에 가로로 쌓인다
    cube("arm_r", f"hand_r_f{k}", [12.65, 18.85 + k * 0.4, 2.2], [14.35, 19.2 + k * 0.4, 2.7], "hand")
    cube("arm_r", f"hand_r_nail{k}", [12.55, 18.9 + k * 0.4, 2.3], [12.65, 19.15 + k * 0.4, 2.6], "bone")
cube("arm_r", "hand_r_thumb", [12.9, 19.5, 4.45], [14.1, 20.2, 5.0], "hand")
cube("arm_r", "hand_r_thumb_tip", [13.0, 20.2, 4.2], [14.0, 20.5, 4.7], "hand")

# 왼팔 + 펼친 손 (손바닥을 위로, 손가락을 앞으로 살짝 말아 내민다)
cube("arm_l", "arm_l_upper", [1.6, 20.4, 6.8], [3.6, 24.2, 9.2], "scale_t")
for k in range(3):
    cube("arm_l", f"arm_l_scale{k}", [1.55, 21.0 + k * 1.05, 6.55], [3.65, 21.8 + k * 1.05, 6.8], "scale_d")
    cube("arm_l", f"arm_l_scale_b{k}", [1.55, 21.0 + k * 1.05, 9.2], [3.65, 21.8 + k * 1.05, 9.45], "scale_d")
cube("arm_l", "arm_l_elbow", [1.5, 19.2, 6.6], [3.7, 20.5, 9.4], "plate")
cube("arm_l", "arm_l_elbow_fin", [0.6, 19.5, 7.6], [1.5, 20.9, 8.8], "fin")
for k in range(2):
    cube("arm_l", f"arm_l_spike{k}", [0.9 - k * 0.2, 19.1 + k * 0.7, 7.0 + k * 1.2], [1.5, 19.5 + k * 0.7, 7.4 + k * 1.2], "coral_tip")
cube("arm_l", "arm_l_fore", [1.7, 19.1, 4.6], [3.5, 20.5, 6.8], "scale_t")
for k in range(2):
    cube("arm_l", f"arm_l_fore_scale{k}", [1.65, 20.5, 4.9 + k * 1.0], [3.55, 20.75, 5.7 + k * 1.0], "scale_d")
cube("arm_l", "arm_l_bracer_a", [1.6, 18.9, 5.0], [3.6, 20.7, 6.2], "plate")
cube("arm_l", "arm_l_bracer_b", [1.5, 18.8, 4.45], [3.7, 20.8, 5.0], "metal")
cube("hand_l", "hand_l_palm", [1.65, 19.0, 2.7], [3.55, 19.9, 4.45], "hand")
for i in range(4):
    x = 1.7 + i * 0.46
    ln = (0, 0.2, 0.3, 0.1)[i]
    cube("hand_l", f"hand_l_f{i}a", [x, 19.0, 1.6 - ln], [x + 0.4, 19.6, 2.7], "hand")
    cube("hand_l", f"hand_l_f{i}b", [x, 19.2, 0.9 - ln], [x + 0.4, 19.9, 1.6 - ln], "hand")
    cube("hand_l", f"hand_l_f{i}c", [x, 19.5, 0.5 - ln], [x + 0.4, 20.2, 0.9 - ln], "bone")
cube("hand_l", "hand_l_thumb_a", [3.55, 19.1, 3.0], [4.15, 19.8, 4.0], "hand")
cube("hand_l", "hand_l_thumb_b", [3.95, 19.3, 2.3], [4.45, 19.9, 3.0], "hand")
cube("hand_l", "hand_l_thumb_c", [4.1, 19.5, 1.9], [4.5, 20.1, 2.3], "bone")

# ======================================================================== 얼굴 다듬기: 갸름한 턱선, 또렷한 눈, 쓸어넘긴 앞머리
KEEP_HEAD = ("neck", "mane", "ear_fin", "gill", "hair_tie")
CUBES[:] = [c for c in CUBES if c["group"] != "head" or c["name"].startswith(KEEP_HEAD)]
cube("head", "head_main", [5.55, 25.4, 5.6], [10.45, 29.5, 10.3], "skin")
cube("head", "face_front", [5.9, 25.2, 5.56], [10.1, 29.0, 5.66], "hand")           # 얼굴 앞판 (피부를 밝게)
cube("head", "chin", [6.9, 24.6, 5.5], [9.1, 25.6, 6.4], "hand")
cube("head", "chin_tip", [7.5, 24.25, 5.65], [8.5, 24.7, 6.3], "hand")
mirror("head", "jaw_line", [5.7, 25.0, 5.55], [6.9, 26.0, 6.3], "skin")
mirror("head", "cheekbone", [5.85, 26.6, 5.5], [6.7, 27.1, 5.7], "hand")
cube("head", "nose_bridge", [7.7, 26.4, 5.5], [8.3, 27.9, 5.7], "hand")
cube("head", "nose_tip", [7.6, 26.1, 5.45], [8.4, 26.6, 5.65], "hand")
cube("head", "lips", [7.15, 25.5, 5.45], [8.85, 25.8, 5.55], "coral")
mirror("head", "lip_corner", [6.85, 25.65, 5.47], [7.15, 25.9, 5.55], "coral")
mirror("head", "eye", [6.15, 27.25, 5.5], [7.5, 28.0, 5.7], "eye")
mirror("head", "pupil", [6.65, 27.4, 5.44], [7.05, 27.95, 5.5], "hair")
mirror("head", "eye_shine", [7.0, 27.7, 5.44], [7.3, 27.95, 5.5], "glow")
mirror("head", "eyelid", [6.05, 27.95, 5.46], [7.6, 28.2, 5.64], "hair", None, ("z", 22.5, [7.6, 28.0, 5.55]))
mirror("head", "brow", [6.1, 28.6, 5.46], [7.7, 28.85, 5.62], "hair", None, ("z", 22.5, [7.7, 28.6, 5.55]))
mirror("head", "tear_mark", [6.35, 26.85, 5.48], [6.6, 27.2, 5.56], "glow")
cube("head", "hair_cap", [5.35, 29.2, 5.5], [10.65, 29.8, 10.6], "hair")
mirror("head", "temple_hair", [5.35, 27.2, 5.45], [5.85, 29.3, 6.4], "hair")
cube("head", "fringe_a", [6.4, 28.95, 5.35], [9.1, 29.45, 5.6], "hair", None, ("z", -22.5, [9.1, 29.0, 5.4]))
cube("head", "fringe_b", [5.9, 28.9, 5.35], [7.2, 29.4, 5.55], "hair", None, ("z", -22.5, [7.2, 28.95, 5.4]))
mirror("head", "side_lock", [5.0, 22.6, 5.8], [5.5, 28.0, 6.6], "hair")
mirror("head", "side_lock_tip", [5.1, 21.4, 5.9], [5.45, 22.6, 6.4], "hair")

# ======================================================================== 얼굴을 작은 큐브로 쌓는다 (10x10 칸 픽셀 얼굴 + 입체 이목구비)
DROP = ("face_front", "cheekbone", "tear_mark", "eye", "pupil", "eye_shine", "eyelid", "brow", "lips", "lip_corner", "nose_bridge", "nose_tip")
CUBES[:] = [c for c in CUBES if not (c["group"] == "head" and (c["name"] in DROP or c["name"].rstrip("_m") in DROP))]
FACE_MAP = [  # 왼쪽 절반 5열(바깥→안쪽) x 10행(위→아래), 오른쪽은 거울. 무표정: 눈·코·입 없이 매끈한 얼굴 (이마에만 옆머리)
    "hhsss",
    "hssss",
    "sssss",
    "sssss",
    "sssss",
    "sssss",
    "sssss",
    "sssss",
    "sssss",
    "sssks",
]
FACE_TEX = {"s": "hand", "k": "skin", "h": "hair", "b": "hair", "E": "eye", "P": "hair", "G": "glow", "n": "skin", "l": "coral", "c": "coral_tip"}
FACE_Z = {"n": 5.3, "b": 5.34, "l": 5.33, "E": 5.42, "P": 5.36, "h": 5.38, "G": 5.4, "c": 5.38}
CELL_W, CELL_H = 0.42, 0.4
for r, row in enumerate(FACE_MAP):
    for c_, ch in enumerate(row):
        x0 = 5.9 + c_ * CELL_W
        y1 = 28.9 - r * CELL_H
        zf = FACE_Z.get(ch, 5.42)
        mirror("head", f"fp{r}{c_}", [x0, y1 - CELL_H, zf], [x0 + CELL_W, y1, 5.5], FACE_TEX[ch])
# 입체감 보강: 콧대 · 코끝 · 눈썹 뼈 · 입술 윗선
# 볼 옆 작은 비늘 5줄, 이마 보석, 귀 장식
for k in range(5):
    mirror("head", f"face_scale{k}", [5.5, 25.4 + k * 0.62, 5.72 + (k % 2) * 0.2], [5.95, 25.9 + k * 0.62, 6.1 + (k % 2) * 0.2], "scale_t")
cube("head", "forehead_gem", [7.7, 29.0, 5.3], [8.3, 29.5, 5.4], "eye")
cube("head", "forehead_gem_l", [7.2, 29.15, 5.34], [7.6, 29.45, 5.4], "glow")
cube("head", "forehead_gem_r", [8.4, 29.15, 5.34], [8.8, 29.45, 5.4], "glow")
for k in range(3):
    mirror("head", f"earring{k}", [5.3, 25.8 - k * 0.5, 7.9], [5.6, 26.2 - k * 0.5, 8.3], "metal" if k != 1 else "glow")
# 머리카락 가닥: 앞머리와 옆 가닥을 더 잘게
for k in range(4):
    mirror("head", f"fringe_strand{k}", [6.2 + k * 0.5, 28.95 + (k % 2) * 0.3, 5.3], [6.6 + k * 0.5, 29.6 - (k % 2) * 0.1, 5.5], "hair")
for k in range(3):
    mirror("head", f"front_lock{k}", [5.2 - k * 0.15, 24.0 + k * 1.2, 5.5 + k * 0.1], [5.6 - k * 0.15, 27.0 + k * 0.8, 6.0 + k * 0.1], "hair")

# ======================================================================== 서버 연결용 정리: 머리를 head + face(자식)로 나누고, 지느러미 점등 상태(fin_N_on)를 만든다
FACE_PREFIX = ("fp", "nose_", "brow_bone", "lash_wing", "upper_lip_line", "forehead_gem", "face_scale", "earring", "fringe_strand", "front_lock")
for c in CUBES:
    if c["group"] == "head" and c["name"].startswith(FACE_PREFIX):
        c["group"] = "face"
ON_MAT = {"fin": "glow", "bone": "eye", "coral_tip": "coral_tip", "glow": "glow"}
for fg in ("fin_1", "fin_2", "fin_3", "fin_4"):
    for c in [c for c in CUBES if c["group"] == fg]:
        on = dict(c)
        on["name"] = c["name"] + "_on"
        on["group"] = fg + "_on"
        on["tex"] = ON_MAT.get(c["tex"], c["tex"])
        on["faces"] = {k: ON_MAT.get(v, v) for k, v in c["faces"].items()}
        CUBES.append(on)

# ------------------------------------------------------------------ 본 (이름, 부모, 피벗)
BONES = [
    ("root", None, (8, 0, 8)),
    ("body", "root", (8, 17.25, 8)),
    ("chest", "body", (8, 19.5, 8)),
    ("head", "chest", (8, 25, 8)),
    ("crown", "head", (8, 29.5, 8)),
    ("face", "head", (8, 25, 8)),
    ("arm_r", "chest", (13.4, 24.0, 8)),
    ("trident", "arm_r", (13.5, 19.5, 3.7)),
    ("arm_l", "chest", (2.6, 24.0, 8)),
    ("hand_l", "arm_l", (2.6, 19.5, 4.0)),
    ("fin_1", "chest", (8, 21, 10.9)),
    ("fin_2", "body", (8, 15.2, 10.8)),
    ("tail_1", "body", (8, 17, 8)),
    ("tail_2", "tail_1", PIVOTS["tail_2"]),
    ("fin_3", "tail_2", PIVOTS["fin_3"]),
    ("tail_3", "tail_2", PIVOTS["tail_3"]),
    ("fin_4", "tail_3", PIVOTS["fin_4"]),
    ("fin_1_on", "chest", (8, 21, 10.9)),
    ("fin_2_on", "body", (8, 15.2, 10.8)),
    ("fin_3_on", "tail_2", PIVOTS["fin_3"]),
    ("fin_4_on", "tail_3", PIVOTS["fin_4"]),
    ("tail_4", "tail_3", PIVOTS["tail_4"]),
    ("hitbox", "root", (8, 0, 8)),
]
BONE = {n: (p, o) for n, p, o in BONES}


def face_uv(c, f):
    a, b = c["a"], c["b"]
    w = {"north": b[0] - a[0], "south": b[0] - a[0], "east": b[2] - a[2], "west": b[2] - a[2], "up": b[0] - a[0], "down": b[0] - a[0]}[f]
    h = {"north": b[1] - a[1], "south": b[1] - a[1], "east": b[1] - a[1], "west": b[1] - a[1], "up": b[2] - a[2], "down": b[2] - a[2]}[f]
    col, row = slot(c["faces"].get(f, c["tex"]), VARIANT[f])
    ox, oy = col * TILE, row * TILE
    pw, ph = min(TILE, max(1, round(w * DENS))), min(TILE, max(1, round(h * DENS)))
    ox += (TILE - pw) // 2  # 타일 가운데를 쓴다 (얇은 면이 테두리선만 가져가지 않게)
    oy += (TILE - ph) // 2
    return [ox, oy, ox + pw, oy + ph]


def elem_faces(c):
    return {f: {"uv": face_uv(c, f), "texture": 0} for f in FACES}


# ------------------------------------------------------------------ 애니메이션 (Blockbench 키프레임)
def kf(channel, t, x, y, z, interp="catmullrom"):
    return {"channel": channel, "time": t, "x": x, "y": y, "z": z, "interp": interp}


def wave(amp, period, phase=0.0, steps=8):
    return [kf("rotation", period * i / steps, 0, round(amp * math.sin(2 * math.pi * i / steps + phase), 2), 0) for i in range(steps + 1)]


def idle():
    a = {"body": [kf("position", 0, 0, 0, 0), kf("position", 1, 0, 0.6, 0), kf("position", 2, 0, 0, 0)]}
    for i, t in enumerate(("tail_1", "tail_2", "tail_3", "tail_4")):
        a[t] = [kf("rotation", s * 0.25 * 2, 0, round((3 + i) * math.sin(2 * math.pi * s / 8 - i * 0.7), 2), 0) for s in range(9)]
    a["fin_1"] = [kf("rotation", 0, 0, 0, 0), kf("rotation", 1, 3, 0, 0), kf("rotation", 2, 0, 0, 0)]
    return 2.0, "loop", a


def walk():
    a = {"body": [kf("rotation", 0, 0, -3, 0), kf("rotation", 0.5, 0, 3, 0), kf("rotation", 1, 0, -3, 0)]}
    for i, t in enumerate(("tail_1", "tail_2", "tail_3", "tail_4")):
        a[t] = [kf("rotation", s * 0.125, 0, round((9 + 3 * i) * math.sin(2 * math.pi * s / 8 - i * 0.9), 2), 0) for s in range(9)]
    a["arm_l"] = [kf("rotation", 0, -15, 0, 6), kf("rotation", 0.5, 15, 0, 6), kf("rotation", 1, -15, 0, 6)]
    return 1.0, "loop", a


def cast_beam():
    return 1.6, "once", {
        "arm_r": [kf("rotation", 0, 0, 0, 0), kf("rotation", 0.4, 80, 0, 0), kf("rotation", 1.1, 85, 0, 0), kf("rotation", 1.6, 0, 0, 0)],
        "trident": [kf("rotation", 0, 0, 0, 0), kf("rotation", 0.4, 0, 0, 0), kf("rotation", 1.6, 0, 0, 0)],
        "chest": [kf("rotation", 0, 0, 0, 0), kf("rotation", 0.4, -8, 0, 0), kf("rotation", 1.6, 0, 0, 0)],
        "head": [kf("rotation", 0, 0, 0, 0), kf("rotation", 0.4, 6, 0, 0), kf("rotation", 1.6, 0, 0, 0)],
    }


def vortex():
    return 2.0, "loop", {
        "root": [kf("rotation", 0, 0, 0, 0), kf("rotation", 1, 0, 180, 0), kf("rotation", 2, 0, 360, 0)],
        "arm_r": [kf("rotation", 0, 0, 0, 60), kf("rotation", 2, 0, 0, 60)],
        "arm_l": [kf("rotation", 0, 0, 0, -60), kf("rotation", 2, 0, 0, -60)],
        "tail_2": [kf("rotation", 0, 0, 14, 0), kf("rotation", 1, 0, -14, 0), kf("rotation", 2, 0, 14, 0)],
    }


def summon():
    return 1.8, "once", {
        "arm_l": [kf("rotation", 0, 0, 0, 0), kf("rotation", 0.5, -40, 0, -10), kf("rotation", 1.2, -40, 0, -10), kf("rotation", 1.8, 0, 0, 0)],
        "hand_l": [kf("rotation", 0, 0, 0, 0), kf("rotation", 0.5, -25, 0, 0), kf("rotation", 1.8, 0, 0, 0)],
        "head": [kf("rotation", 0, 0, 0, 0), kf("rotation", 0.5, 12, 0, 0), kf("rotation", 1.8, 0, 0, 0)],
        "body": [kf("position", 0, 0, 0, 0), kf("position", 0.5, 0, -0.8, 0), kf("position", 1.8, 0, 0, 0)],
    }


def stun():
    return 2.0, "loop", {
        "head": [kf("rotation", 0, 30, 0, 8), kf("rotation", 1, 34, 0, 10), kf("rotation", 2, 30, 0, 8)],
        "chest": [kf("rotation", 0, 18, 0, 0), kf("rotation", 2, 18, 0, 0)],
        "arm_r": [kf("rotation", 0, 6, 0, -8), kf("rotation", 2, 6, 0, -8)],
        "arm_l": [kf("rotation", 0, 6, 0, 8), kf("rotation", 2, 6, 0, 8)],
        "tail_2": [kf("rotation", 0, 0, 6, 0), kf("rotation", 2, 0, 6, 0)],
        "body": [kf("position", 0, 0, -1.2, 0), kf("position", 2, 0, -1.2, 0)],
    }


def rage():
    return 1.8, "once", {
        "chest": [kf("rotation", 0, 0, 0, 0), kf("rotation", 0.5, -22, 0, 0), kf("rotation", 1.2, -22, 0, 0), kf("rotation", 1.8, 0, 0, 0)],
        "head": [kf("rotation", 0, 0, 0, 0), kf("rotation", 0.5, -28, 0, 0), kf("rotation", 1.2, -28, 0, 0), kf("rotation", 1.8, 0, 0, 0)],
        "arm_r": [kf("rotation", 0, 0, 0, 0), kf("rotation", 0.5, 0, 0, 55), kf("rotation", 1.2, 0, 0, 55), kf("rotation", 1.8, 0, 0, 0)],
        "arm_l": [kf("rotation", 0, 0, 0, 0), kf("rotation", 0.5, 0, 0, -55), kf("rotation", 1.2, 0, 0, -55), kf("rotation", 1.8, 0, 0, 0)],
        "fin_1": [kf("scale", 0, 1, 1, 1), kf("scale", 0.5, 1.3, 1.3, 1.3), kf("scale", 1.8, 1, 1, 1)],
        "fin_2": [kf("scale", 0, 1, 1, 1), kf("scale", 0.5, 1.3, 1.3, 1.3), kf("scale", 1.8, 1, 1, 1)],
    }


def death():
    return 3.0, "hold", {
        "root": [kf("position", 0, 0, 0, 0), kf("position", 3, 0, -10, 0)],
        "chest": [kf("rotation", 0, 0, 0, 0), kf("rotation", 2, 25, 0, 0)],
        "head": [kf("rotation", 0, 0, 0, 0), kf("rotation", 2, 40, 0, 12)],
        "arm_r": [kf("rotation", 0, 0, 0, 0), kf("rotation", 2, 15, 0, -20)],
        "arm_l": [kf("rotation", 0, 0, 0, 0), kf("rotation", 2, 15, 0, 20)],
        "tail_3": [kf("rotation", 0, 0, 0, 0), kf("rotation", 3, 0, 25, 0)],
        "fin_1": [kf("scale", 0, 1, 1, 1), kf("scale", 3, 0.2, 0.2, 0.2)],
    }


ANIMS = {"idle": idle(), "walk": walk(), "cast_beam": cast_beam(), "vortex": vortex(), "summon": summon(),
         "stun": stun(), "rage": rage(), "death": death()}


def animations():
    out = []
    for name, (length, loop, bones) in ANIMS.items():
        animators = {}
        for b, kfs in bones.items():
            keys = []
            for k in kfs:
                keys.append({"channel": k["channel"], "data_points": [{"x": k["x"], "y": k["y"], "z": k["z"]}],
                             "uuid": uid(f"{name}/{b}/{k['channel']}/{k['time']}"), "time": k["time"], "color": -1,
                             "interpolation": k["interp"]})
            animators[uid("bone/" + b)] = {"name": b, "type": "bone", "keyframes": keys}
        out.append({"uuid": uid("anim/" + name), "name": name, "loop": loop, "override": False, "length": length,
                    "snapping": 24, "selected": False, "anim_time_update": "", "blend_weight": "", "start_delay": "",
                    "loop_delay": "", "animators": animators})
    return out


# ------------------------------------------------------------------ 내보내기
def png_b64(img):
    buf = io.BytesIO()
    img.save(buf, "PNG")
    return buf.getvalue()


def bb_elements():
    out = []
    for c in CUBES:
        e = {"name": c["name"], "uuid": uid("cube/" + c["name"]), "type": "cube", "from": c["a"], "to": c["b"],
             "origin": list(BONE[c["group"]][1]), "rotation": [0, 0, 0], "box_uv": False, "rescale": False, "autouv": 0,
             "color": 0, "locked": False, "faces": elem_faces(c)}
        if c["rot"]:
            ax, ang, org = c["rot"]
            e["rotation"] = [ang if ax == "x" else 0, ang if ax == "y" else 0, ang if ax == "z" else 0]
            e["origin"] = list(org)
        out.append(e)
    return out


def outliner(parent):
    kids = []
    for n, p, o in BONES:
        if p != parent:
            continue
        children = outliner(n)
        children = [uid("cube/" + c["name"]) for c in CUBES if c["group"] == n] + children
        kids.append({"name": n, "origin": list(o), "uuid": uid("bone/" + n), "color": 0, "export": True, "visibility": not n.endswith("_on"),
                     "mirror_uv": False, "isOpen": n in ("root", "body", "chest"), "locked": False, "rotation": [0, 0, 0],
                     "children": children})
    return kids


def write():
    OUT.mkdir(parents=True, exist_ok=True)
    tex = atlas()
    (OUT / "naga.png").write_bytes(png_b64(tex))
    (OUT / "naga_glow.png").write_bytes(png_b64(atlas(GLOW_TILES)))
    glow_slots = [list(slot(m, v)) for m in ORDER if m in GLOW_TILES for v in range(4)]
    (OUT / "naga_meta.json").write_text(json.dumps({"tile": TILE, "tex": TS, "glow_slots": glow_slots}), encoding="utf-8")
    bb = {
        "meta": {"format_version": "4.10", "model_format": "java_block", "box_uv": False},
        "name": "naga", "model_identifier": "naga", "resolution": {"width": TS, "height": TS},
        "elements": bb_elements(), "outliner": outliner(None),
        "textures": [{"path": str(OUT / "naga.png"), "name": "naga.png", "folder": "boss", "namespace": "woodhaven", "id": "0",
                      "uuid": uid("tex"), "source": "data:image/png;base64," + base64.b64encode(png_b64(tex)).decode(),
                      "mode": "bitmap", "particle": True, "visible": True, "saved": True}],
        "display": {}, "animations": animations(),
    }
    (OUT / "naga.bbmodel").write_text(json.dumps(bb), encoding="utf-8")
    # 자바 블록 내보내기 (본마다 평평한 그룹, bb_model.files 가 읽는 형식)
    elements, groups = [], []
    for n, p, o in BONES:
        idx = []
        for c in CUBES:
            if c["group"] != n:
                continue
            e = {"name": c["name"], "from": c["a"], "to": c["b"],
                 "faces": {f: {"uv": [v / TS * 16 for v in face_uv(c, f)], "texture": "#0"} for f in FACES}}
            if c["rot"]:
                ax, ang, org = c["rot"]
                e["rotation"] = {"angle": ang, "axis": ax, "origin": list(org)}
            idx.append(len(elements))
            elements.append(e)
        if idx:
            groups.append({"name": n, "origin": list(o), "children": idx})
    (OUT / "naga.json").write_text(json.dumps({"credit": "나르가스 (물 컨셉 솔로 보스)", "texture_size": [TS, TS],
                                               "textures": {"0": "woodhaven:item/boss/naga", "particle": "woodhaven:item/boss/naga"},
                                               "elements": elements, "groups": groups, "display": {}}), encoding="utf-8")
    return len(CUBES)


def preview(S=16):
    """정면(-Z에서)·옆(+X에서)·뒤(+Z에서) 간이 미리보기. 면마다 실제 텍스처를 붙이고 먼 것부터 그린다. x축으로 회전한 큐브는 평균색 다각형으로 그린다"""
    tex = atlas()
    W, H = 30, 34
    img = Image.new("RGB", (3 * W * S, H * S), (16, 26, 40))
    dr = ImageDraw.Draw(img)

    def avg(c, face):
        px = tex.crop(tuple(face_uv(c, face)))
        r, g, b, a = [sum(ch) / max(1, px.width * px.height) for ch in zip(*[p for p in px.getdata()])]
        return (int(r), int(g), int(b))

    def corners(c):  # (y, z) 4점, 회전 반영
        a, b = c["a"], c["b"]
        pts = [(a[1], a[2]), (a[1], b[2]), (b[1], b[2]), (b[1], a[2])]
        if c["rot"] and c["rot"][0] == "x":
            ang = math.radians(c["rot"][1])
            oy, oz = c["rot"][2][1], c["rot"][2][2]
            out = []
            for y, z in pts:
                dy, dz = y - oy, z - oz
                out.append((oy + dy * math.cos(ang) - dz * math.sin(ang), oz + dy * math.sin(ang) + dz * math.cos(ang)))
            return out
        return pts

    def paste(c, face, rect, ox):
        u = face_uv(c, face)
        x0, y0, x1, y1 = rect
        w, h = max(1, round((x1 - x0) * S)), max(1, round((y1 - y0) * S))
        t = tex.crop(tuple(u)).resize((w, h), Image.NEAREST)
        img.paste(t.convert("RGB"), (int(ox + x0 * S), int(y0 * S)), t.split()[3])

    def rotated(c):
        return c["rot"] is not None and c["rot"][0] == "x"

    for c in sorted(CUBES, key=lambda c: -c["a"][2]):
        a, b = c["a"], c["b"]
        if rotated(c):
            ys = [p[0] for p in corners(c)]
            dr.rectangle([(a[0] + 7) * S, (H - 1 - max(ys)) * S, (b[0] + 7) * S, (H - 1 - min(ys)) * S], fill=avg(c, "north"))
        else:
            paste(c, "north", (a[0] + 7, H - 1 - b[1], b[0] + 7, H - 1 - a[1]), 0)
    for c in sorted(CUBES, key=lambda c: (c["a"][0] + c["b"][0])):
        a, b = c["a"], c["b"]
        if rotated(c):
            dr.polygon([(W * S + (-z + 28) * S, (H - 1 - y) * S) for y, z in corners(c)], fill=avg(c, "east"))
        else:
            paste(c, "east", (-b[2] + 28, H - 1 - b[1], -a[2] + 28, H - 1 - a[1]), W * S)
    for c in sorted(CUBES, key=lambda c: (c["a"][2] + c["b"][2])):
        a, b = c["a"], c["b"]
        if rotated(c):
            ys = [p[0] for p in corners(c)]
            dr.rectangle([2 * W * S + (-b[0] + 23) * S, (H - 1 - max(ys)) * S, 2 * W * S + (-a[0] + 23) * S, (H - 1 - min(ys)) * S], fill=avg(c, "south"))
        else:
            paste(c, "south", (-b[0] + 23, H - 1 - b[1], -a[0] + 23, H - 1 - a[1]), 2 * W * S)
    img.save(OUT / "naga_preview.png")


if __name__ == "__main__":
    n = write()
    preview()
    xs = [v for c in CUBES for v in (c["a"][0], c["b"][0])]
    ys = [v for c in CUBES for v in (c["a"][1], c["b"][1])]
    zs = [v for c in CUBES for v in (c["a"][2], c["b"][2])]
    print(n, "cubes; bounds x", min(xs), max(xs), "y", min(ys), max(ys), "z", min(zs), max(zs), "->", OUT)
