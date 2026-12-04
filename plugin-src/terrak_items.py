"""테라크(모래 신전의 정령) 아이템 10종 모델 생성기 → models/terrak_items/<id>/ (<id>.json, <id>.png) + terrak_items_preview.png
naga_items.py 의 틀(Item: 복셀 큐브·재료 타일 아틀라스 256x256)을 그대로 쓰고, 텍스처 경로만 woodhaven:item/terrak/<id> 로 내보낸다.
아이템 (괄호 = 서버 아이템 id):
  terrak_key_fragment(shard_sand 태양 각인 조각)  terrak_key_normal/hard/hell(key_sand_1~3 태양 신전의 열쇠)
  terrak_core(boss_terrak_core 테라크의 태양 핵)  terrak_essence(essence_sand 사막의 정수)  terrak_relic(relic_sand 잠든 태양의 원반)
  terrak_stone_low/mid/high(enhance_stone_16~18 모래알·사암·태양 강화석)
실행: python terrak_items.py   (terrak_import.py pack 이 결과를 팩에 넣는다)
"""
import json
import math
from pathlib import Path

from PIL import Image, ImageDraw

import naga_items as ni
from naga_items import FACES, TS, Item, in_poly, line_dist, poly_edge_dist

HERE = Path(__file__).parent
OUT = HERE / "models" / "terrak_items"
SERVER_ID = {
    "terrak_key_fragment": "shard_sand", "terrak_key_normal": "key_sand_1", "terrak_key_hard": "key_sand_2", "terrak_key_hell": "key_sand_3",
    "terrak_core": "boss_terrak_core", "terrak_essence": "essence_sand", "terrak_relic": "relic_sand",
    "terrak_stone_low": "enhance_stone_16", "terrak_stone_mid": "enhance_stone_17", "terrak_stone_high": "enhance_stone_18",
}
DISPLAY = {"gui": {"rotation": [20, 30, 0], "translation": [0, -2, 0], "scale": [0.55, 0.55, 0.55]},
           "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.25, 0.25, 0.25]},
           "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [0.5, 0.5, 0.5]},
           "thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [0.65, 0.65, 0.65]},
           "thirdperson_lefthand": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [0.65, 0.65, 0.65]}}

SANDSTONE = (214, 186, 128)
SAND_DARK = (160, 126, 78)
SAND_LIGHT = (238, 218, 166)
AMBER = (255, 178, 58)
AMBER_HOT = (255, 226, 130)
BASALT = (58, 50, 46)
GOLD = (226, 178, 70)


def export(it):
    d = OUT / it.id
    d.mkdir(parents=True, exist_ok=True)
    tex = it.atlas()
    tex.save(d / f"{it.id}.png")
    els = []
    for c in it.cubes:
        e = {"name": c["name"], "from": c["a"], "to": c["b"],
             "faces": {f: {"uv": [v / TS * 16 for v in it.face_uv(c, f)], "texture": "#0"} for f in FACES}}
        if c["rot"]:
            ax, ang, org = c["rot"]
            e["rotation"] = {"angle": ang, "axis": ax, "origin": list(org)}
        els.append(e)
    tex_id = f"woodhaven:item/terrak/{it.id}"
    (d / f"{it.id}.json").write_text(json.dumps({"credit": "테라크 아이템", "texture_size": [TS, TS],
                                                 "textures": {"0": tex_id, "particle": tex_id}, "elements": els, "display": DISPLAY}),
                                     encoding="utf-8")
    return tex


def sun_dist(x, y, cx, cy):
    return math.hypot(x - cx, y - cy)


ITEMS = []

# ================================================================== 1) 태양 각인 조각: 깨진 사암 판에 호박빛 태양 각인
it = Item("terrak_key_fragment", "태양 각인 조각")
it.mat("stone", SANDSTONE, "stone")
it.mat("edge", SAND_DARK, "stone")
it.mat("carve", (120, 88, 50), "stone")
it.mat("glow", AMBER, "glow", True)
SHARD = [(2.2, 2.4), (13.4, 1.6), (14.4, 7.8), (10.6, 15.0), (5.4, 13.6), (2.8, 8.6)]


def f_frag(x, y):
    if not in_poly(x, y, SHARD):
        return None
    r = sun_dist(x, y, 8.4, 8.0)
    if r < 1.6:
        return ("glow", 6.8, 9.2)
    if 2.4 < r < 3.0:
        return ("carve", 6.85, 9.15)
    ang = math.atan2(y - 8.0, x - 8.4)
    if 3.0 < r < 5.2 and abs(((ang / (math.pi / 4)) % 1) - 0.5) > 0.42:
        return ("glow", 6.9, 9.1)
    if poly_edge_dist(x, y, SHARD) < 0.8:
        return ("edge", 7.15, 8.85)
    return ("stone", 7.0, 9.0)


it.shape("frag", "s", f_frag, 2, 15, 1, 16)
ITEMS.append(it)


# ================================================================== 2~4) 태양 신전의 열쇠: 손잡이가 햇살 원반, 날은 사암 계단 이빨
def make_key(tier):
    it = Item(f"terrak_key_{('normal', 'hard', 'hell')[tier]}", ("보통", "어려움", "지옥")[tier] + " 태양 신전의 열쇠")
    body = (SANDSTONE, GOLD, BASALT)[tier]
    it.mat("body", body, "metal" if tier == 1 else "stone")
    it.mat("rim", (GOLD if tier == 0 else (255, 214, 120) if tier == 1 else (120, 70, 40)), "metal")
    it.mat("glow", AMBER if tier < 2 else (255, 120, 40), "glow", True)
    it.mat("dark", tuple(int(c * 0.6) for c in body), "stone")
    rays = 8 if tier < 2 else 12

    def f(x, y):
        dx, dy = x - 8, y - 12.0
        r = math.hypot(dx, dy)
        ang = math.atan2(dy, dx)
        v = None
        if r <= 3.6:  # 원반
            if r < 1.3:
                v = ("glow", 6.8, 9.2)
            elif r > 2.9:
                v = ("rim", 6.9, 9.1)
            else:
                v = ("body", 7.0, 9.0)
        elif r <= 5.0 and abs(((ang / (2 * math.pi / rays)) % 1) - 0.5) > 0.34:  # 햇살
            v = ("rim" if tier < 2 else "glow", 7.3, 8.7)
        elif 7 <= x < 9 and 0.5 <= y < 8.6:  # 자루
            v = ("body", 7.3, 8.7)
            if tier == 2 and 7.6 <= x < 8.4 and 2.0 <= y < 8.0:
                v = ("glow", 7.3, 8.7)
        for k in range(3):  # 사암 계단 이빨 (오른쪽, 아래로 갈수록 한 칸씩 길다)
            y0 = 0.6 + k * 2.2
            if 9 <= x < 9 + 1.2 * (3 - k) and y0 <= y < y0 + 1.6:
                v = ("dark" if tier == 2 else "body", 7.4, 8.6)
        return v

    it.shape("key", "k", f, 2.5, 13.5, 0, 17.5)
    if tier >= 1:  # 원반 앞뒤에 핵 보석
        it.cube("gem", "gem_f", [7.3, 11.3, 6.5], [8.7, 12.7, 6.8], "glow")
        it.cube("gem", "gem_b", [7.3, 11.3, 9.2], [8.7, 12.7, 9.5], "glow")
    if tier == 2:  # 지옥: 원반 위 깨진 기둥 두 개
        it.cube("crown", "pillar_l", [5.4, 16.2, 7.4], [6.6, 18.6, 8.6], "rim")
        it.cube("crown", "pillar_r", [9.4, 16.2, 7.4], [10.6, 17.8, 8.6], "rim")
        it.cube("crown", "lintel", [5.0, 18.6, 7.2], [7.4, 19.2, 8.8], "rim", None, ("z", -22.5, [6.2, 18.9, 8]))
    return it


for t in range(3):
    ITEMS.append(make_key(t))

# ================================================================== 5) 테라크의 태양 핵: 사암 받침에 박힌 호박빛 결정 심장 (입체)
it = Item("terrak_core", "테라크의 태양 핵")
it.mat("crystal", AMBER, "glow", True)
it.mat("hot", AMBER_HOT, "glow", True)
it.mat("cradle", SANDSTONE, "stone")
it.mat("cradle_d", SAND_DARK, "stone")
it.mat("basalt", BASALT, "stone")
for i, (w, y0, y1) in enumerate([(2.4, 3.0, 4.0), (3.4, 4.0, 5.5), (4.0, 5.5, 8.5), (3.4, 8.5, 10.0), (2.4, 10.0, 11.0), (1.2, 11.0, 12.5)]):
    it.cube("crystal", f"c{i}", [8 - w, y0, 8 - w], [8 + w, y1, 8 + w], "crystal")
it.cube("crystal", "heart", [6.6, 5.2, 6.6], [9.4, 8.8, 9.4], "hot")
for i, ang in enumerate(range(0, 360, 45)):  # 결정 가시
    rx, rz = math.cos(math.radians(ang)) * 4.2, math.sin(math.radians(ang)) * 4.2
    it.cube("spikes", f"sp{i}", [8 + rx - 0.5, 6.0, 8 + rz - 0.5], [8 + rx + 0.5, 8.6 + (i % 2), 8 + rz + 0.5], "crystal")
for i in range(4):  # 사암 받침 (네 쪽 손톱)
    ang = math.radians(45 + 90 * i)
    cx, cz = 8 + math.cos(ang) * 4.3, 8 + math.sin(ang) * 4.3
    it.cube("cradle", f"claw{i}", [cx - 1.0, 1.0, cz - 1.0], [cx + 1.0, 7.0, cz + 1.0], "cradle")
    it.cube("cradle", f"tip{i}", [cx - 0.6, 7.0, cz - 0.6], [cx + 0.6, 8.2, cz + 0.6], "cradle_d")
it.cube("cradle", "base", [3.5, 0, 3.5], [12.5, 1.2, 12.5], "basalt")
it.cube("cradle", "ring", [4.5, 1.2, 4.5], [11.5, 3.0, 11.5], "cradle")
ITEMS.append(it)

# ================================================================== 6) 사막의 정수: 모래가 도는 호박 구슬과 사암 고리
it = Item("terrak_essence", "사막의 정수")
it.mat("orb", (250, 196, 90), "glow", True)
it.mat("core", AMBER_HOT, "glow", True)
it.mat("ring", SANDSTONE, "stone")
it.mat("sand", SAND_LIGHT, "grain")
R = 4.2
for i in range(-8, 9):  # 구슬: 높이마다 판
    y = 8 + i * 0.5
    h = math.sqrt(max(0, R * R - (i * 0.5) ** 2))
    if h < 0.4:
        continue
    it.cube("orb", f"o{i + 8}", [8 - h, y - 0.25, 8 - h], [8 + h, y + 0.25, 8 + h], "orb")
it.cube("orb", "core", [6.8, 6.8, 6.8], [9.2, 9.2, 9.2], "core")
for i in range(12):  # 기울어진 모래 띠
    ang = i * math.pi / 6
    x, z = 8 + math.cos(ang) * 5.6, 8 + math.sin(ang) * 5.6
    y = 8 + math.sin(ang) * 1.6
    it.cube("band", f"b{i}", [x - 0.6, y - 0.3, z - 0.6], [x + 0.6, y + 0.3, z + 0.6], "sand")
it.cube("ring", "stand", [5, 0, 5], [11, 1.5, 11], "ring")
it.cube("ring", "neck", [6.5, 1.5, 6.5], [9.5, 3.8, 9.5], "ring")
ITEMS.append(it)

# ================================================================== 7) 잠든 태양의 원반: 신전 천장의 태양 원반을 축소한 유물
it = Item("terrak_relic", "잠든 태양의 원반")
it.mat("gold", GOLD, "metal")
it.mat("stone", SANDSTONE, "stone")
it.mat("dark", (120, 88, 50), "stone")
it.mat("glow", AMBER, "glow", True)


def f_relic(x, y):
    r = sun_dist(x, y, 8, 8)
    ang = math.atan2(y - 8, x - 8)
    if r < 1.8:
        return ("glow", 6.6, 9.4)
    if r < 3.4:
        return ("gold", 6.8, 9.2)
    if r < 3.9:
        return ("dark", 6.9, 9.1)
    if r < 5.6:
        if abs(((ang / (math.pi / 6)) % 1) - 0.5) < 0.18:
            return ("glow", 6.95, 9.05)
        return ("stone", 7.0, 9.0)
    if r < 7.6 and abs(((ang / (math.pi / 8)) % 1) - 0.5) > 0.3:
        return ("gold", 7.3, 8.7)
    return None


it.shape("disc", "d", f_relic, 0, 16, 0, 16)
ITEMS.append(it)


# ================================================================== 8~10) 강화석: 모래알(하) · 사암(중) · 태양(상)
def make_stone(tier):
    names = ("terrak_stone_low", "terrak_stone_mid", "terrak_stone_high")
    it = Item(names[tier], ("모래알", "사암", "태양")[tier] + " 강화석")
    it.mat("body", (SAND_LIGHT, SANDSTONE, GOLD)[tier], "stone" if tier < 2 else "metal")
    it.mat("shade", (SANDSTONE, SAND_DARK, (176, 120, 40))[tier], "stone")
    it.mat("glow", (AMBER, AMBER, AMBER_HOT)[tier], "glow", True)
    pts = [(4.0, 2.0), (12.0, 2.0), (14.0, 7.0), (11.0, 14.0), (5.0, 14.0), (2.0, 7.0)] if tier < 2 else \
          [(8.0, 1.0), (13.0, 5.0), (13.0, 11.0), (8.0, 15.0), (3.0, 11.0), (3.0, 5.0)]
    crack = [(5.0, 4.0), (7.5, 7.0), (6.5, 10.0), (9.5, 12.5)]

    def f(x, y):
        if not in_poly(x, y, pts):
            return None
        if tier >= 1 and line_dist(x, y, crack) < (0.35 if tier == 1 else 0.6):
            return ("glow", 6.6, 9.4)
        if tier == 2 and sun_dist(x, y, 8, 8) < 2.0:
            return ("glow", 6.4, 9.6)
        if poly_edge_dist(x, y, pts) < 0.9:
            return ("shade", 6.9, 9.1)
        return ("body", 6.6, 9.4)

    it.shape("stone", "s", f, 1, 15, 0, 16)
    if tier == 0:  # 모래알: 작은 알갱이 몇 개
        for k, (px, py) in enumerate([(3.2, 0.4), (12.2, 0.6), (14.2, 1.8)]):
            it.cube("grain", f"g{k}", [px, py, 7.5], [px + 1, py + 0.8, 8.5], "shade")
    return it


for t in range(3):
    ITEMS.append(make_stone(t))


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    S = 22
    cols = 5
    rows = (len(ITEMS) + cols - 1) // cols
    sheet = Image.new("RGB", (cols * 16 * S, rows * (16 * S + 18)), (40, 30, 20))
    dr = ImageDraw.Draw(sheet)
    for i, it in enumerate(ITEMS):
        tex = export(it)
        im = ni.render_front(it, tex, S)
        ox, oy = (i % cols) * 16 * S, (i // cols) * (16 * S + 18)
        sheet.paste(im, (ox, oy + 18))
        dr.text((ox + 4, oy + 3), f"{it.id} ({len(it.cubes)})", fill=(250, 230, 190))
        print(it.id, len(it.cubes))
    sheet.save(OUT / "terrak_items_preview.png")


if __name__ == "__main__":
    main()
