"""나르가스 P1·P2 보조 산출물: 전투장 소품 모델(models/nargas_props), 익사자 모델, 분신 텍스처, 화면 이미지(models/nargas_ui)
소품: jellyfish_s/m/l, kelp_a/b, pillar_ruin_a/b/c, coral_pillar, storm_cloud_a/b, floor_emblem, challenge_slab, nargas_drowned
화면: ui_pressure_vignette_1~3 (가운데 완전 투명), ui_pearl_*(16x16 x4) + ui_shield, ui_title_tide/storm/abyss, 보스 카드 그림 boss_art/nargas_card_v2.png, 분신 텍스처 models/naga/naga_clone.png
"""
import json
import math
import random
from pathlib import Path

from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageFont

import nargas_fx as nf
from nargas_fx import Fx, WATER, CY, mats_water, mats_storm
from naga_items import line_dist

HERE = Path(__file__).parent
PROPS = HERE / "models" / "nargas_props"
UI = HERE / "models" / "nargas_ui"
rnd = random.Random(21)
nf.OUT = PROPS
MODELS, BIND = [], []


def reg(it, size, anchor, use, **kw):
    MODELS.append(it)
    BIND.append({"model": it.id, "label": it.label, "final_size_blocks": size, "anchor_px": anchor, "forward": "+Z", "use": use, **kw})


# ================================================================== 해파리 3종
def jelly(iid, label, R, cy, nt, tl, arms, scale, size):
    it = Fx(iid, label)
    it.mat("bell", (110, 180, 250), "water")
    it.mat("bell_l", (190, 232, 255), "water")
    it.mat("glow", (150, 244, 255), "glow", True)
    it.mat("tent", (70, 150, 220), "water")
    it.mat("organ", (255, 190, 230), "glow", True)
    y = cy
    n = 0
    while y < cy + R - 1e-9:
        ry = math.sqrt(max(0.0, R * R - (y + 0.5 - cy) ** 2)) * 0.93
        if ry > 0.4:
            m = "bell_l" if y > cy + R * 0.6 else "bell"
            if ry > 1.6:
                t = 0.8
                for k, (a, b) in enumerate((((8 - ry, 8 - ry), (8 + ry, 8 - ry + t)), ((8 - ry, 8 + ry - t), (8 + ry, 8 + ry)),
                                            ((8 - ry, 8 - ry + t), (8 - ry + t, 8 + ry - t)), ((8 + ry - t, 8 - ry + t), (8 + ry, 8 + ry - t)))):
                    it.cube("bell", f"b{n}_{k}", [a[0], y, a[1]], [b[0], y + 1, b[1]], m)
                    it.cube("bell", f"b{n}_{k}r", [a[0], y, a[1]], [b[0], y + 1, b[1]], m, None, ("y", 45, [8, y, 8]))
            else:
                it.cube("bell", f"b{n}", [8 - ry, y, 8 - ry], [8 + ry, y + 1, 8 + ry], m)
        y += 1
        n += 1
    it.cube("rim", "rim_a", [8 - R * 0.95, cy - 0.7, 8 - R * 0.95], [8 + R * 0.95, cy, 8 + R * 0.95], "bell_l")
    it.cube("rim", "rim_b", [8 - R * 0.95, cy - 0.7, 8 - R * 0.95], [8 + R * 0.95, cy, 8 + R * 0.95], "bell_l", None, ("y", 45, [8, cy, 8]))
    it.cube("organ", "organ", [8 - 1.2, cy + 0.2, 8 - 1.2], [8 + 1.2, cy + 1.8, 8 + 1.2], "organ")
    it.cube("organ", "glow_top", [8 - 1.0, cy + R - 1.4, 8 - 1.0], [8 + 1.0, cy + R - 0.4, 8 + 1.0], "glow")
    for k in range(nt):
        a = k * 2 * math.pi / nt
        px, pz = 8 + R * 0.82 * math.cos(a), 8 + R * 0.82 * math.sin(a)
        L = tl * (0.7 + 0.3 * ((k * 5) % 3) / 2)
        for j in range(int(L)):
            yy = cy - 0.7 - (j + 1)
            if yy < 0:
                break
            dx = 0.5 * math.sin(j * 1.1 + k)
            it.cube("tent", f"t{k}_{j}", [px + dx - 0.3, yy, pz - 0.3], [px + dx + 0.3, yy + 1, pz + 0.3], "glow" if j % 3 == 2 else "tent")
    for k in range(arms):  # 굵고 긴 입팔
        a = k * 2 * math.pi / arms + 0.4
        px, pz = 8 + R * 0.3 * math.cos(a), 8 + R * 0.3 * math.sin(a)
        for j in range(int(tl * 1.2)):
            yy = cy - 0.5 - (j + 1)
            if yy < 0:
                break
            dx = 0.8 * math.sin(j * 0.8 + k * 2)
            it.cube("arms", f"a{k}_{j}", [px + dx - 0.6, yy, pz - 0.6], [px + dx + 0.6, yy + 1, pz + 0.6], "organ" if j % 4 == 3 else "bell_l")
    reg(it, [size, size * 1.4, size], [8, 0, 8], "공중에 떠 있는 발광 해파리. 코드가 둥둥 뜨게 움직인다", scale=[scale] * 3)


jelly("prop_jellyfish_s", "해파리 (소)", 4.4, 9, 6, 8, 0, 1.0, 1.0)
jelly("prop_jellyfish_m", "해파리 (중)", 5.4, 10, 8, 8, 2, 2.0, 2.0)
jelly("prop_jellyfish_l", "해파리 (대)", 6.6, 12, 9, 9, 3, 3.0, 3.0)


# ================================================================== 켈프 2종
def kelp_strand(it, nm, cx, cz, H, seed):
    r = random.Random(seed)
    y = 0.0
    k = 0
    while y < H:
        w = 1.4 - 0.7 * y / H
        ox = 0.8 * math.sin(y * 0.35 + seed)
        oz = 0.5 * math.cos(y * 0.3 + seed)
        it.cube("kelp", f"{nm}s{k}", [cx + ox - w / 2, y, cz + oz - w / 2], [cx + ox + w / 2, y + 1.5, cz + oz + w / 2], "kelp" if k % 2 else "kelp_l")
        if k % 2 == 1 and y < H - 3:
            side = 1 if (k // 2) % 2 else -1
            it.cube("leaf", f"{nm}l{k}", [cx + ox + (w / 2 if side > 0 else -w / 2 - 2.6), y + 0.4, cz + oz - 0.5], [cx + ox + (w / 2 + 2.6 if side > 0 else -w / 2), y + 1.6, cz + oz + 0.5],
                    "kelp_d", None, ("z", 22.5 * (-side), [cx + ox, y + 0.5, cz + oz]))
            it.cube("leaf", f"{nm}t{k}", [cx + ox + (w / 2 + 2.4 if side > 0 else -w / 2 - 3.6), y + 1.0, cz + oz - 0.3],
                    [cx + ox + (w / 2 + 3.6 if side > 0 else -w / 2 - 2.4), y + 2.0, cz + oz + 0.3], "kelp_l", None, ("z", 45 * (-side), [cx + ox, y + 0.5, cz + oz]))
        y += 1.5
        k += 1


def kelp_mats(it):
    it.mat("kelp", (44, 128, 88), "grain")
    it.mat("kelp_l", (92, 190, 120), "grain")
    it.mat("kelp_d", (28, 90, 64), "grain")


it = Fx("prop_kelp_a", "켈프 A")
kelp_mats(it)
kelp_strand(it, "a", 8, 8, 30, 1)
reg(it, [1, 2, 1], [8, 0, 8], "담 아래에서 흔들리는 켈프(외줄기). 코드가 살랑이게 한다", scale=[1, 1, 1])
it = Fx("prop_kelp_b", "켈프 B")
kelp_mats(it)
for i, (cx, cz, H) in enumerate(((5, 7, 22), (9.5, 9, 30), (11.5, 6, 16))):
    kelp_strand(it, f"b{i}", cx, cz, H, 3 + i)
reg(it, [1, 2, 1], [8, 0, 8], "켈프 세 줄기 묶음", scale=[1, 1, 1])


# ================================================================== 무너진 신전 기둥·석상 3종
def stone_mats(it):
    it.mat("stone", (150, 160, 160), "stone")
    it.mat("stone_d", (96, 108, 112), "stone")
    it.mat("moss", (60, 120, 86), "grain")
    it.mat("shell", (198, 188, 166), "grain")
    it.mat("glow", CY, "glow", True)
    it.mat("coral", (224, 110, 122), "coral")


it = Fx("prop_pillar_ruin_a", "무너진 기둥 A")
stone_mats(it)
it.cube("base", "plinth_a", [1, 0, 1], [15, 2, 15], "stone_d")
it.cube("base", "plinth_b", [2, 2, 2], [14, 3.5, 14], "stone")
for tier, (y0, y1) in enumerate(((3.5, 9), (9, 14), (14, 18))):
    it.cube("shaft", f"core{tier}", [4, y0, 4], [12, y1, 12], "stone")
    it.cube("shaft", f"core{tier}r", [4, y0, 4], [12, y1, 12], "stone", None, ("y", 45, [8, y0, 8]))
    it.cube("shaft", f"ring{tier}", [3.4, y1 - 0.6, 3.4], [12.6, y1, 12.6], "stone_d")
for k in range(8):  # 세로 홈
    a = k * math.pi / 4
    it.cube("flute", f"f{k}", [8 + 4.9 * math.cos(a) - 0.4, 3.6, 8 + 4.9 * math.sin(a) - 0.4], [8 + 4.9 * math.cos(a) + 0.4, 17.5 - (k % 3), 8 + 4.9 * math.sin(a) + 0.4], "stone_d")
for k, (x, z, h) in enumerate(((4, 4, 3), (6.5, 4.5, 4.5), (9, 4, 2), (11, 5, 3.5), (4.5, 7, 2), (10.5, 8, 4.8), (5, 10, 3), (8, 10.5, 4.2), (11, 11, 2.2))):  # 부러진 윗부분
    it.cube("broken", f"br{k}", [x - 1.1, 18, z - 1.1], [x + 1.1, 18 + h, z + 1.1], "stone" if k % 2 else "stone_d")
for k in range(10):
    a, yy = rnd.random() * 6.28, 3.5 + rnd.random() * 13
    px, pz = 8 + 5.2 * math.cos(a), 8 + 5.2 * math.sin(a)
    it.cube("moss", f"m{k}", [px - 0.5, yy, pz - 0.5], [px + 0.5, yy + 0.8, pz + 0.5], "moss" if k % 3 else "shell")
for k in range(8):
    a = rnd.random() * 6.28
    px, pz = 8 + (6.5 + rnd.random() * 1.2) * math.cos(a), 8 + (6.5 + rnd.random() * 1.2) * math.sin(a)
    s = 0.5 + rnd.random() * 0.8
    it.cube("rubble", f"r{k}", [px - s, 2, pz - s], [px + s, 2 + s, pz + s], "stone_d" if k % 2 else "stone", None, ("y", 22.5 * (k % 3), [px, 2, pz]) if k % 3 else None)
reg(it, [1, 1.4, 1], [8, 0, 8], "무너진 신전 기둥(윗부분이 부러짐). 담 바깥 장식", scale=[1.5, 1.5, 1.5])

it = Fx("prop_pillar_ruin_b", "쓰러진 기둥 B")
stone_mats(it)
for seg, (x0, x1) in enumerate(((0.5, 5.2), (5.8, 10.0), (11.0, 15.5))):
    for k, (ry, y0) in enumerate(((3.6, 0.2),)):
        for rr in (ry, ry * 0.7):
            pass
        it.cube("drum", f"d{seg}a", [x0, y0, 4.4], [x1, y0 + 7.2, 11.6], "stone" if seg % 2 else "stone_d")
        it.cube("drum", f"d{seg}b", [x0, y0, 4.4], [x1, y0 + 7.2, 11.6], "stone" if seg % 2 else "stone_d", None, ("x", 45, [(x0 + x1) / 2, 3.8, 8]))
        it.cube("drum", f"d{seg}c", [x0 - 0.3, y0 + 0.3, 4.1], [x0 + 0.5, y0 + 6.9, 11.9], "stone_d")
for k in range(8):  # 부러진 끝
    it.cube("broken", f"br{k}", [14.2 + (k % 3) * 0.5, 0.2 + (k // 3) * 2.4, 4.4 + k * 0.9], [15.8, 2.2 + (k // 3) * 2.4, 5.2 + k * 0.9], "stone_d")
for k in range(10):
    x = 1 + rnd.random() * 13
    it.cube("moss", f"m{k}", [x, 7.4, 5 + rnd.random() * 5], [x + 1.2, 8.1, 6 + rnd.random() * 5], "moss" if k % 3 else "shell")
for k in range(6):
    x = 1 + rnd.random() * 13
    it.cube("kelp", f"k{k}", [x, 1.5, 11.5], [x + 0.5, 4.5 + (k % 3), 12.0], "moss")
for k in range(5):
    x = 1.5 + k * 3
    it.cube("flute", f"f{k}", [x, 7.0, 6], [x + 0.5, 7.4, 10], "stone_d")
for k in range(6):
    it.cube("rubble", f"r{k}", [rnd.random() * 13, 0, 1 + rnd.random() * 2], [rnd.random() * 1.4 + 1.5 + k * 2, 1.2, 3.4 + rnd.random()], "stone")
reg(it, [1, 0.5, 1], [8, 0, 8], "쓰러져 세 조각으로 쪼개진 기둥(이끼·따개비)", scale=[1.5, 1.5, 1.5])

it = Fx("prop_pillar_ruin_c", "해신 석상 파편 C")
stone_mats(it)
it.cube("base", "plinth", [2, 0, 2], [14, 3, 14], "stone_d")
it.cube("torso", "chest", [3.5, 3, 5], [12.5, 13, 11], "stone")
it.cube("torso", "chest_r", [3.5, 3, 5], [12.5, 13, 11], "stone", None, ("y", 22.5, [8, 3, 8]))
it.cube("torso", "belt", [3.2, 3, 4.8], [12.8, 4.5, 11.2], "stone_d")
for k in range(3):
    it.cube("scales", f"sc{k}", [4 + k * 2.8, 6 + (k % 2) * 2, 4.6], [6.4 + k * 2.8, 8 + (k % 2) * 2, 5], "stone_d")
it.cube("shoulder", "sh_l", [1, 11, 5], [4, 14, 11], "stone_d")
it.cube("shoulder", "sh_r", [12, 11, 5], [15, 13.5, 11], "stone_d")
it.cube("head", "head", [5, 13, 5.5], [11, 19, 10.5], "stone")
it.cube("head", "brow", [5.2, 16, 5.2], [10.8, 16.8, 5.6], "stone_d")
it.cube("head", "nose", [7.4, 14.4, 5], [8.6, 16.2, 5.5], "stone")
it.cube("head", "beard", [6, 11.5, 5.2], [10, 14, 5.8], "stone_d")
for k in range(4):
    it.cube("head", f"hair{k}", [4.6 + k * 1.9, 17, 9], [5.8 + k * 1.9, 19.5 - (k % 2) * 1.2, 11], "stone_d")
it.cube("crown", "crown_base", [4.8, 19, 5.3], [11.2, 20, 10.7], "stone_d")
it.cube("crown", "crown_1", [5.4, 20, 7], [6.6, 22.5, 8.6], "stone")
it.cube("crown", "crown_2", [9.4, 20, 7], [10.6, 21.5, 8.6], "stone")
it.cube("trident", "shaft", [13, 5, 6.5], [14.2, 18, 7.7], "stone_d")
it.cube("trident", "prong_stub", [12.6, 18, 6.3], [14.6, 20, 7.9], "stone", None, ("z", 22.5, [13.6, 18, 7.1]))
it.cube("trident", "arm", [12, 8, 4.8], [14.6, 11.4, 7.8], "stone")
for k in range(12):
    a = rnd.random() * 6.28
    px, py, pz = 8 + 5 * math.cos(a), 3 + rnd.random() * 15, 8 + 4.4 * math.sin(a)
    it.cube("moss", f"m{k}", [px - 0.5, py, pz - 0.5], [px + 0.5, py + 0.7, pz + 0.5], ("moss", "shell", "coral")[k % 3])
for k in range(3):
    it.cube("crack", f"cr{k}", [5 + k * 2.6, 8 + k, 4.8], [5.4 + k * 2.6, 12 + k, 5.1], "stone_d", None, ("z", 22.5 if k % 2 else -22.5, [5.2 + k * 2.6, 10, 5]))
it.cube("glow", "eye_l", [6.2, 16.8, 5.3], [7.2, 17.4, 5.5], "glow")
it.cube("glow", "eye_r", [8.8, 16.8, 5.3], [9.8, 17.4, 5.5], "glow")
reg(it, [1.2, 1.4, 1], [8, 0, 8], "해신 석상 파편(머리·어깨·삼지창 자루 조각). 담 바깥 장식", scale=[1.5, 1.5, 1.5])

# ================================================================== 산호 기둥
it = Fx("prop_coral_pillar", "산호 기둥")
it.mat("rock", (70, 96, 108), "stone")
it.mat("coral", (224, 110, 122), "coral")
it.mat("coral_tip", (250, 206, 194), "coral")
it.mat("coral_b", (110, 150, 230), "coral")
it.mat("glow", CY, "glow", True)
for tier, (x0, x1, y0, y1) in enumerate(((1, 15, 0, 5), (3, 13, 5, 10), (5, 11, 10, 15))):
    it.cube("tier", f"t{tier}a", [x0, y0, x0], [x1, y1, x1], "rock")
    it.cube("tier", f"t{tier}b", [x0 + 0.5, y0, x0 + 0.5], [x1 - 0.5, y1, x1 - 0.5], "rock", None, ("y", 45, [8, y0, 8]))
    for k in range(5 + tier * 0):
        a = k * 2 * math.pi / 5 + tier
        px, pz = 8 + (x1 - x0) / 2 * math.cos(a) * 0.95, 8 + (x1 - x0) / 2 * math.sin(a) * 0.95
        h = 4 + (k + tier) % 3 * 1.6
        tilt = ("z", -22.5 if math.cos(a) > 0 else 22.5, [px, y1, pz]) if abs(math.cos(a)) > 0.5 else ("x", 22.5 if math.sin(a) > 0 else -22.5, [px, y1, pz])
        it.cube("coral", f"c{tier}{k}a", [px - 0.9, y1, pz - 0.9], [px + 0.9, y1 + h * 0.6, pz + 0.9], "coral" if k % 2 else "coral_b", None, tilt)
        it.cube("coral", f"c{tier}{k}b", [px - 0.55, y1 + h * 0.6, pz - 0.55], [px + 0.55, y1 + h, pz + 0.55], "coral_tip", None, tilt)
for k in range(10):
    a = rnd.random() * 6.28
    px, pz = 8 + 6 * math.cos(a), 8 + 6 * math.sin(a)
    it.cube("poly", f"p{k}", [px - 0.4, 0.5 + rnd.random() * 4, pz - 0.4], [px + 0.4, 1.2 + rnd.random() * 4, pz + 0.4], "glow")
reg(it, [1.5, 2, 1.5], [8, 0, 8], "산호 기둥 장식(3단 계단식)", scale=[1.5, 1.5, 1.5])


# ================================================================== 폭풍 구름 2종
def cloud(iid, label, lumps, seed):
    it = Fx(iid, label)
    it.mat("cloud", (58, 68, 100), "foam")
    it.mat("cloud_l", (110, 124, 160), "foam")
    it.mat("cloud_d", (34, 40, 66), "foam")
    it.mat("bolt", (160, 200, 255), "glow", True)
    r = random.Random(seed)
    for k, (cx, cy, cz, rr) in enumerate(lumps):
        it.sphere(f"l{k}", f"l{k}", cx, cy, cz, rr, lambda t: "cloud_l" if t > 0.65 else "cloud" if t > 0.3 else "cloud_d", step=1.4)
    for k in range(10):  # 구름 속 번개 무늬
        x, y, z = 3 + r.random() * 10, 2.5 + r.random() * 4, 3 + r.random() * 10
        it.cube("veins", f"v{k}", [x, y, z], [x + 1.6, y + 0.5, z + 0.5], "bolt", None, ("z", 22.5 * (1 if k % 2 else -1), [x, y, z]))
    return it


it = cloud("prop_storm_cloud_a", "폭풍 구름 A", ((8, 6, 8, 5.2), (3.6, 5, 8.5, 3.6), (12.4, 5.4, 7.6, 3.8), (7, 4.4, 3.6, 3.0), (9.4, 4.6, 12.6, 3.2)), 1)
reg(it, [6, 3, 6], [8, 0, 8], "2페이즈 천장에 몰려오는 구름 덩어리(푸른 번개 무늬). 높이 10칸 위에 배치", scale=[6, 6, 6])
it = cloud("prop_storm_cloud_b", "폭풍 구름 B", ((5, 5.4, 8, 4.4), (11, 5, 8.4, 4.6), (8, 4.2, 4.5, 3.2), (8, 4.4, 12, 3.4), (3, 4, 4, 2.4), (13, 4, 12.4, 2.6)), 2)
reg(it, [6, 3, 6], [8, 0, 8], "구름 덩어리 B(더 납작하고 넓다)", scale=[6, 6, 6])

# ================================================================== 바닥 삼지창 문양
it = Fx("prop_floor_emblem", "바닥 삼지창 문양", "top")
mats_water(it)


def f(x, z):
    r = math.hypot(x - 8, z - 8)
    a = math.atan2(z - 8, x - 8)
    if 7.0 <= r < 8.0:
        return ("water", 0.0, 0.4)
    if 5.6 <= r < 6.1 and math.sin(a * 12) > -0.3:
        return ("light", 0.0, 0.3)
    dx = abs(x - 8)
    if dx < 0.55 and 5.5 <= z <= 13.5:
        return ("core", 0.0, 0.5)
    if dx < 0.5 and 2.5 <= z < 5.5:
        return ("core", 0.0, 0.5)
    if 4.8 <= dx <= 5.4 and 3.5 <= z < 7.0:
        return ("glow", 0.0, 0.5)
    if dx <= 5.4 and 6.8 <= z < 7.5:
        return ("glow", 0.0, 0.5)
    if dx < 0.55 and 13.5 < z < 14.5:
        return ("glow", 0.0, 0.4)
    return None


it.shape_xz("emblem", "e", f, 0.5)
reg(it, [10, 0.1, 10], [8, 0, 8], "바닥 중앙의 삼지창 문양(납작). 반경 5칸. 삼지창 끝이 -Z", scale=[10, 1, 10])

# ================================================================== 도전 석판
it = Fx("prop_challenge_slab", "도전 석판")
stone_mats(it)
it.mat("rune", (160, 244, 255), "glow", True)
it.cube("base", "step_a", [1.5, 0, 4.5], [14.5, 2, 11.5], "stone_d")
it.cube("base", "step_b", [2.8, 2, 5.4], [13.2, 4, 10.6], "stone")
it.cube("slab", "body", [3.6, 4, 6.4], [12.4, 26, 9.6], "stone")
it.cube("slab", "top_a", [4.4, 26, 6.6], [11.6, 28, 9.4], "stone")
it.cube("slab", "top_b", [5.6, 28, 6.8], [10.4, 29.4, 9.2], "stone_d")
it.cube("slab", "edge_l", [3.2, 4, 6.2], [3.8, 25, 9.8], "stone_d")
it.cube("slab", "edge_r", [12.2, 4, 6.2], [12.8, 25, 9.8], "stone_d")
for k in range(5):  # 파도 새김띠
    for x in range(4):
        it.cube("carve", f"w{k}{x}", [4.2 + x * 2.0, 6 + k * 3.6 + (x % 2) * 0.5, 6.0], [5.8 + x * 2.0, 6.8 + k * 3.6 + (x % 2) * 0.5, 6.4], "stone_d")
RUNES = ((8, 24.0), (8, 21.0), (6.8, 12.5), (9.2, 12.5), (8, 15.8))
for k, (x, y) in enumerate(RUNES):
    it.cube("rune", f"r{k}a", [x - 0.9, y, 5.9], [x + 0.9, y + 0.5, 6.4], "rune")
    it.cube("rune", f"r{k}b", [x - 0.25, y - 1.2, 5.9], [x + 0.25, y + 1.6, 6.4], "rune")
for k in range(3):
    it.cube("crack", f"cr{k}", [10 + k * 0.4, 14 + k * 3, 5.95], [10.4 + k * 0.4, 18 + k * 3, 6.3], "stone_d", None, ("z", 22.5 if k % 2 else -22.5, [10.2, 16, 6]))
for k in range(8):
    x = 3.5 + rnd.random() * 9
    it.cube("shell", f"s{k}", [x, 4 + rnd.random() * 20, 5.8], [x + 0.9, 4.7 + rnd.random() * 20, 6.3], "shell" if k % 2 else "moss")
reg(it, [1.1, 1.8, 0.6], [8, 0, 8], "도전 석판(입구 옆). 파도 새김과 발광 룬, 정면 -Z", scale=[1, 1, 1])

# ================================================================== 익사자 (사람 크기, 해초가 감긴 가라앉은 병사)
it = Fx("nargas_drowned", "익사자")
it.mat("skin", (96, 148, 142), "grain")
it.mat("skin_d", (64, 108, 106), "grain")
it.mat("rust", (116, 92, 70), "metal")
it.mat("rust_d", (74, 58, 46), "metal")
it.mat("kelp", (44, 128, 88), "grain")
it.mat("cloth", (52, 76, 80), "grain")
it.mat("eye", (150, 244, 255), "glow", True)
it.mat("shell", (198, 188, 166), "grain")
it.cube("head", "head", [4, 24, 4], [12, 32, 12], "skin")
it.cube("head", "jaw", [4.6, 22.6, 4.2], [11.4, 24, 11.4], "skin_d")
it.cube("head", "eye_l", [5.2, 27.4, 3.7], [7.2, 29, 4.1], "eye")
it.cube("head", "eye_r", [8.8, 27.4, 3.7], [10.8, 29, 4.1], "eye")
it.cube("head", "brow", [4.8, 29, 3.8], [11.2, 29.8, 4.2], "skin_d")
it.cube("head", "mouth", [6, 24.6, 3.8], [10, 25.6, 4.2], "skin_d")
for k in range(4):
    it.cube("head", f"tooth{k}", [6.4 + k, 25.6, 3.7], [6.9 + k, 26.4, 4.0], "shell")
it.cube("head", "helm", [3.6, 30.4, 3.6], [12.4, 32, 12.4], "rust")
it.cube("head", "helm_side_l", [3.4, 26, 4], [4.2, 31, 11], "rust")
it.cube("head", "helm_crest", [7.2, 32, 5], [8.8, 32, 11], "rust_d")
it.cube("head", "helm_crest_b", [7.4, 31.6, 5], [8.6, 32, 9], "rust_d")
for k in range(4):
    it.cube("head", f"hair{k}", [4.2 + k * 2.2, 22, 11.6], [5.2 + k * 2.2, 29, 12.4], "kelp")
it.cube("body", "torso", [4, 12, 6], [12, 22.6, 10], "cloth")
it.cube("body", "chest_plate", [4.4, 15, 5.5], [11.6, 22.4, 6.1], "rust")
it.cube("body", "chest_plate_b", [5, 13.5, 5.5], [11, 15, 6.1], "rust_d")
for k in range(4):
    it.cube("body", f"rib{k}", [5 + k * 1.4, 17 + (k % 2), 5.2], [5.8 + k * 1.4, 21 - (k % 2), 5.5], "skin_d")
it.cube("body", "belt", [3.8, 12, 5.6], [12.2, 13.4, 10.4], "rust_d")
for k in range(4):
    it.cube("body", f"rag{k}", [4.2 + k * 2, 8.5 - (k % 2) * 1.5, 5.8], [5.6 + k * 2, 12, 6.4], "cloth")
it.cube("body", "shoulder_pad", [11.6, 21.2, 5.2], [14.6, 23.4, 10.8], "rust")
for k in range(6):  # 해초 늘어짐
    x = 4 + k * 1.3
    it.cube("kelp", f"k{k}", [x, 9 - (k % 3) * 1.5, 10.2], [x + 0.7, 22 - (k % 2) * 3, 10.8], "kelp")
it.cube("arm_r", "arm_r_up", [11.8, 19.5, 6.2], [14.8, 22.4, 9.8], "skin")
it.cube("arm_r", "arm_r_fore", [12, 19.6, 9.8], [14.6, 22.2, 19], "skin_d")
it.cube("arm_r", "hand_r", [11.8, 19.2, 19], [14.8, 22.6, 22], "skin")
for k in range(3):
    it.cube("arm_r", f"claw_r{k}", [12 + k * 1.1, 19.4, 22], [12.6 + k * 1.1, 20.6, 23.2], "shell")
it.cube("arm_r", "arm_r_kelp", [12.4, 21.8, 12], [14.4, 22.6, 16], "kelp")
it.cube("arm_l", "arm_l_up", [1.2, 19.5, 6.2], [4.2, 22.4, 9.8], "skin")
it.cube("arm_l", "arm_l_fore", [1.4, 19.6, 9.8], [4.0, 22.2, 17], "skin_d")
it.cube("arm_l", "hand_l", [1.2, 19.2, 17], [4.2, 22.6, 20], "skin")
for k in range(3):
    it.cube("arm_l", f"claw_l{k}", [1.4 + k * 1.1, 19.4, 20], [2.0 + k * 1.1, 20.6, 21.2], "shell")
it.cube("arm_l", "bracer", [1.3, 19.6, 12], [4.1, 22.3, 14], "rust")
for nm, x0 in (("l", 8.0), ("r", 4.0)):
    it.cube("leg_" + nm, f"leg_{nm}", [x0, 2, 6.2], [x0 + 4, 12, 10], "skin")
    it.cube("leg_" + nm, f"shin_{nm}", [x0 + 0.2, 0, 6.4], [x0 + 3.8, 3, 10], "skin_d")
    it.cube("leg_" + nm, f"foot_{nm}", [x0 - 0.2, 0, 4.2], [x0 + 4.2, 1.6, 10], "rust_d")
    it.cube("leg_" + nm, f"greave_{nm}", [x0 - 0.1, 5, 5.8], [x0 + 4.1, 9, 6.4], "rust")
for k in range(10):  # 따개비와 해초
    x = 2 + rnd.random() * 12
    y = 4 + rnd.random() * 26
    it.cube("shell", f"sh{k}", [x, y, 4.0], [x + 0.8, y + 0.7, 4.5], "shell")
BONES = {"head": [8, 24, 8], "body": [8, 12, 8], "arm_r": [13.3, 21, 8], "arm_l": [2.7, 21, 8], "leg_r": [6, 12, 8], "leg_l": [10, 12, 8]}
reg(it, [1, 2, 1], [8, 0, 8], "익사자 전용 모델(해초가 감긴 가라앉은 병사, 사람 크기). 본: head body arm_l arm_r leg_l leg_r", scale=[1, 1, 1], bones=BONES)

# ================================================================== 분신 텍스처 (본체 UV 그대로, 푸른 물결 반투명)
clone_note = "naga_clone.png"
try:
    base = Image.open(HERE / "models" / "naga" / "naga.png").convert("RGBA")
    px = base.load()
    out = Image.new("RGBA", base.size)
    op = out.load()
    for y in range(base.size[1]):
        for x in range(base.size[0]):
            r, g, b, a = px[x, y]
            if a == 0:
                continue
            lum = (r * 0.3 + g * 0.5 + b * 0.2)
            wave = 0.82 + 0.18 * math.sin(y * 0.55 + x * 0.12)
            nr, ng, nb = int(30 + lum * 0.2 * wave), int(110 + lum * 0.6 * wave), int(170 + lum * 0.5 * wave)
            op[x, y] = (min(255, nr), min(255, ng), min(255, nb), 170)
    out.save(HERE / "models" / "naga" / "naga_clone.png")
except Exception as ex:  # noqa: BLE001
    clone_note = f"실패: {ex}"


# ================================================================== 화면 이미지
def ui_images():
    UI.mkdir(parents=True, exist_ok=True)
    # 수압 비네트 3단계: 가운데 완전 투명 (시야 가림 금지)
    W, H = 512, 288
    for st, (inner, alpha) in enumerate(((0.62, 90), (0.55, 140), (0.48, 190)), 1):
        img = Image.new("RGBA", (W, H))
        px = img.load()
        for y in range(H):
            for x in range(W):
                dx, dy = (x - W / 2) / (W / 2), (y - H / 2) / (H / 2)
                d = math.hypot(dx, dy)
                if d <= inner:
                    continue
                t = min(1.0, (d - inner) / (1.35 - inner))
                wave = 0.88 + 0.12 * math.sin(math.atan2(dy, dx) * 14 + d * 18)
                a = int(alpha * (t ** 1.4) * wave)
                px[x, y] = (int(24 + 30 * (1 - t)), int(96 + 40 * (1 - t)), int(168 + 30 * (1 - t)), max(0, min(255, a)))
        img.save(UI / f"ui_pressure_vignette_{st}.png")
    # 색 진주 아이콘 4색 + 보호막 아이콘 (16x16)
    cols = {"red": ((200, 40, 56), (255, 140, 150)), "blue": ((36, 90, 220), (140, 196, 255)), "green": ((36, 170, 90), (150, 244, 180)), "yellow": ((230, 190, 40), (255, 240, 150))}
    for nm, (dk, lt) in cols.items():
        img = Image.new("RGBA", (16, 16))
        px = img.load()
        for y in range(16):
            for x in range(16):
                d = math.hypot(x - 7.5, y - 7.5)
                if d <= 6.4:
                    f = 1 - (d / 6.4) * 0.5 - ((y - 3) / 14) * 0.3
                    t = max(0.0, min(1.0, f))
                    px[x, y] = tuple(int(dk[i] + (lt[i] - dk[i]) * t) for i in range(3)) + (255,)
                elif d <= 7.2:
                    px[x, y] = (30, 40, 60, 255)
        for p in ((5, 4), (6, 4), (5, 5)):
            px[p] = (255, 255, 255, 255)
        img.save(UI / f"ui_pearl_{nm}.png")
    img = Image.new("RGBA", (16, 16))
    px = img.load()
    for y in range(16):
        for x in range(16):
            d = math.hypot(x - 7.5, y - 7.5)
            if 5.2 <= d <= 7.2:
                px[x, y] = (110, 220, 250, 255) if (x + y) % 5 else (230, 250, 255, 255)
            elif d < 5.2:
                px[x, y] = (40, 120, 200, 150) if int(y + 2 * math.sin(x * 0.9)) % 4 else (120, 200, 250, 150)
    img.save(UI / "ui_shield.png")
    # 페이즈 제목 3장 「밀물」「폭풍」「심연」
    f = ImageFont.truetype("C:/Windows/Fonts/malgunbd.ttf", 150)
    titles = (("tide", "밀물", (96, 226, 236), (20, 100, 150)), ("storm", "폭풍", (170, 190, 255), (70, 50, 160)), ("abyss", "심연", (110, 150, 240), (10, 20, 80)))
    for key, txt, c1, c2 in titles:
        img = Image.new("RGBA", (1024, 256), (0, 0, 0, 0))
        glow = Image.new("RGBA", img.size, (0, 0, 0, 0))
        gd = ImageDraw.Draw(glow)
        gd.text((512, 118), txt, font=f, fill=c1 + (255,), anchor="mm", stroke_width=10, stroke_fill=c1 + (255,))
        glow = glow.filter(ImageFilter.GaussianBlur(14))
        img = Image.alpha_composite(img, glow)
        d = ImageDraw.Draw(img)
        d.text((512, 118), txt, font=f, fill=(255, 255, 255, 255), anchor="mm", stroke_width=7, stroke_fill=c2 + (255,))
        for yy, wid in ((214, 330), (226, 200)):  # 물결 밑줄
            pts = [(512 - wid + i * 8, yy + 4 * math.sin(i * 0.6)) for i in range(int(wid / 4) + 1)]
            d.line(pts, fill=c1 + (230,), width=4)
        for sx in (-1, 1):
            d.polygon([(512 + sx * 300, 118), (512 + sx * 262, 100), (512 + sx * 262, 136)], fill=c1 + (230,))
        img.save(UI / f"ui_title_{key}.png")


ui_images()


# ================================================================== 보스 카드 그림 (모델 정면을 크게 그린 새 버전)
def card():
    import naga_model as nm
    W, H = 1200, 1300
    bg = Image.new("RGBA", (W, H))
    px = bg.load()
    for y in range(H):
        for x in range(W):
            t = y / H
            d = math.hypot((x - W / 2) / W, (y - H * 0.45) / H)
            px[x, y] = (int(8 + 26 * (1 - t) + 30 * max(0, 0.5 - d)), int(24 + 70 * (1 - t) + 60 * max(0, 0.5 - d)), int(48 + 90 * (1 - t) + 60 * max(0, 0.5 - d)), 255)
    ov = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    d = ImageDraw.Draw(ov)
    for k in range(7):  # 위에서 내려오는 빛줄기
        x0 = 140 + k * 160
        d.polygon([(x0, 0), (x0 + 80, 0), (x0 + 280, H), (x0 + 140, H)], fill=(120, 220, 255, 16))
    ov = ov.filter(ImageFilter.GaussianBlur(6))
    for k in range(60):
        bx, by, br = rnd.randrange(W), rnd.randrange(H), rnd.choice((4, 6, 9, 14))
        ImageDraw.Draw(ov).ellipse([bx, by, bx + br, by + br], outline=(180, 235, 255, 150), width=2)
    bg.alpha_composite(ov)
    S = 36
    fig = Image.new("RGBA", (16 * S, 32 * S), (0, 0, 0, 0))
    fd = ImageDraw.Draw(fig)
    tex = nm.atlas()
    for c in sorted(nm.CUBES, key=lambda c: -c["a"][2]):
        a, b = c["a"], c["b"]
        x0, y0, x1, y1 = a[0] * S, (32 - b[1]) * S, b[0] * S, (32 - a[1]) * S
        uv = nm.face_uv(c, "north")
        t = tex.crop(tuple(uv))
        if c["rot"]:
            col = t.convert("RGB").resize((1, 1)).getpixel((0, 0))
            fd.rectangle([x0, y0, x1, y1], fill=col + (255,))
            continue
        w, h = max(1, round(x1 - x0)), max(1, round(y1 - y0))
        tt = t.resize((w, h), Image.NEAREST)
        fig.paste(tt, (int(x0), int(y0)), tt.split()[3])
    al = fig.split()[3].filter(ImageFilter.GaussianBlur(46)).point(lambda v: int(v * 0.75))
    aura = Image.new("RGBA", fig.size, (110, 220, 255, 0))
    aura.putalpha(al)
    ox, oy = (W - fig.width) // 2 - 20, H - fig.height - 40
    bg.alpha_composite(aura, (ox, oy))
    bg.alpha_composite(fig, (ox, oy))
    bg.convert("RGB").save(HERE / "boss_art" / "nargas_card_v2.png")


try:
    card()
    card_note = "ok"
except Exception as ex:  # noqa: BLE001
    card_note = f"실패: {ex}"


# ------------------------------------------------------------------ 저장·미리보기
def main():
    PROPS.mkdir(parents=True, exist_ok=True)
    cols, S = 5, 14
    rows = (len(MODELS) + cols - 1) // cols
    sheet = Image.new("RGB", (cols * 16 * S, rows * (16 * S + 16)), (10, 16, 26))
    dr = ImageDraw.Draw(sheet)
    for i, it in enumerate(MODELS):
        tex = it.write()
        ox, oy = (i % cols) * 16 * S, (i // cols) * (16 * S + 16)
        sheet.paste(nf.render(it, tex, S), (ox, oy + 16))
        dr.text((ox + 3, oy + 2), f"{it.id} ({len(it.cubes)})", fill=(200, 230, 240))
        print(it.id, len(it.cubes))
    sheet.save(PROPS / "nargas_props_preview.png")
    (PROPS / "nargas_props_bindings.json").write_text(json.dumps({"forward": "+Z", "unit": "16px = 1 block", "models": BIND}, ensure_ascii=False, indent=1), encoding="utf-8")
    print("clone texture:", clone_note, "| card:", card_note)


if __name__ == "__main__":
    main()
