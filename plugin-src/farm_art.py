"""농사·요리 업그레이드 그림과 모델 (build_pack.py 가 쓴다): 새 작물 4종(고추·마늘·블루베리·쌀), 황금 품종, 퇴비, 물뿌리개,
새 요리 10종, 작물 성장 단계, 요리 솥 3D 모델. 에셋(art32.py 와 같은 CC0 그림)을 색만 바꿔 쓰고 없는 것은 직접 그린다."""
import colorsys
import json
import math
import random

from PIL import Image, ImageDraw

import art32
from art32 import load, recolor, seed_bag, to32, veggies, WARM_LIGHT

NEW_CROPS = ["pepper", "garlic", "blueberry", "rice"]
ALL_CROPS = ["tomato", "cabbage", "corn", "onion", "strawberry"] + NEW_CROPS


def hexc(h, a=255):
    h = h.lstrip("#")
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), a)


# ------------------------------------------------------------------ 작물 수확물 (16x16 원본)
def produce16():
    v = veggies()
    out = {}
    out["pepper"] = v[30]
    out["blueberry"] = blueberry16()
    out["garlic"] = recolor(v[22], hue=0.78, sat=0.22, val=1.25)  # 자색 양파 → 연한 마늘
    out["rice"] = rice16()
    return out


def blueberry16():
    """블루베리: 푸른 열매 세 알이 모인 송이와 잎 (16x16)"""
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    edge, mid, lite, dark = hexc("#1b2468"), hexc("#3946c9"), hexc("#7f93ff"), hexc("#262e8f")
    for cx, cy, r in ((5, 10, 4), (11, 10, 4), (8, 5, 4)):
        d.ellipse([cx - r, cy - r, cx + r - 1, cy + r - 1], fill=mid, outline=edge)
        d.point((cx - 1, cy - 1), fill=lite)
        d.point((cx - 2, cy), fill=lite)
        d.point((cx + 1, cy + 1), fill=dark)
        d.point((cx, cy + 1), fill=hexc("#5a3a7a"))
    d.line([(8, 1), (10, 0)], fill=hexc("#3b8a34"))
    d.rectangle([10, 0, 13, 2], fill=hexc("#58b04a"))
    d.point((13, 2), fill=hexc("#2c6428"))
    return img


def rice16():
    """쌀: 끈으로 묶은 자루 위에 쌀이 수북이 쌓이고 낟알이 흘러내린 그림 (16x16)"""
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    sack, sack_d, sack_l, rice, rice_d, rope = hexc("#b98c52"), hexc("#6b4a26"), hexc("#d8ad72"), hexc("#fbf7e8"), hexc("#d8cfb0"), hexc("#5a3c1f")
    d.rectangle([2, 8, 13, 15], fill=sack, outline=sack_d)
    d.rectangle([3, 9, 4, 14], fill=sack_l)
    d.rectangle([11, 9, 12, 14], fill=hexc("#9c7440"))
    for y in (10, 13):
        for x in range(4, 11):
            if (x + y) % 2:
                d.point((x, y), fill=hexc("#a9814a"))
    d.line([(2, 8), (13, 8)], fill=rope)
    d.point((7, 9), fill=rope)
    d.point((8, 9), fill=rope)
    for x in range(2, 14):
        top = 5 - (2 if 5 <= x <= 10 else 1 if 3 <= x <= 12 else 0)
        for y in range(top, 8):
            d.point((x, y), fill=rice if (x * 3 + y) % 4 else rice_d)
    for x, y in ((6, 3), (9, 4), (4, 5)):
        d.point((x, y), fill=hexc("#ffffff"))
    for x, y in ((14, 14), (15, 15), (1, 15)):
        d.point((x, y), fill=rice_d)
    return img


STAR = ["....#....",
        "....#....",
        "...#Y#...",
        "###YYY###",
        ".#YYWYY#.",
        "..#YYY#..",
        ".#YY#YY#.",
        ".##...##."]


def gold(img):
    """황금 품종: 원래 그림 그대로 두고 오른쪽 위에 금빛 별 하나를 붙인다 (img 는 32x32)"""
    g = img.copy()
    col = {"#": hexc("#8a5a00"), "Y": hexc("#ffd23a"), "W": hexc("#fff6c8")}
    ox, oy = 21, 1
    for y, row in enumerate(STAR):
        for x, ch in enumerate(row):
            if ch in col:
                g.putpixel((ox + x, oy + y), col[ch])
    for x, y in ((18, 8), (30, 11)):  # 작은 반짝이
        g.putpixel((x, y), hexc("#fff6c8"))
        for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            if 0 <= x + dx < 32 and 0 <= y + dy < 32:
                g.putpixel((x + dx, y + dy), hexc("#ffd23a"))
    return g


# ------------------------------------------------------------------ 아이템 그림
def overlay(base, sprite16, size, pos):
    small = sprite16.resize((size, size), Image.NEAREST) if sprite16.width > size else sprite16
    out = base.copy()
    out.alpha_composite(small, pos)
    return out


def compost():
    """퇴비: 나무 양동이에 가득 담긴 검은 흙과 초록 풀, 과일 껍질"""
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    wood, wood_d, wood_l, band = hexc("#9a6e3a"), hexc("#5a3c1f"), hexc("#c08f55"), hexc("#4a4f5a")
    d.polygon([(5, 14), (27, 14), (25, 29), (7, 29)], fill=wood, outline=wood_d)
    for x in (10, 15, 21):
        d.line([(x, 15), (x, 28)], fill=wood_d)
    d.line([(7, 16), (6, 27)], fill=wood_l)
    d.rectangle([6, 17, 26, 18], fill=band)
    d.rectangle([7, 25, 25, 26], fill=band)
    d.ellipse([4, 9, 28, 19], fill=hexc("#3f2a18"), outline=wood_d)
    rnd = random.Random(5)
    for _ in range(46):
        x, y = rnd.randrange(6, 27), rnd.randrange(10, 18)
        if ((x - 16) / 12) ** 2 + ((y - 14) / 5) ** 2 < 1:
            img.putpixel((x, y), hexc(rnd.choice(["#5a3b22", "#2e1d0f", "#6d6a2a", "#7a5230"])))
    for (x0, y0, dx) in ((11, 11, -1), (19, 10, 1), (15, 9, 0)):
        for k in range(6):
            d.point((x0 + dx * k // 2, y0 - k), fill=hexc("#58b04a"))
            d.point((x0 + dx * k // 2 + 1, y0 - k), fill=hexc("#3b8a34"))
    d.arc([18, 8, 26, 14], 200, 340, fill=hexc("#e8c34a"), width=2)
    d.rectangle([8, 12, 10, 13], fill=hexc("#d8342b"))
    return img


def watering_can():
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    body, body_d, body_l, edge = hexc("#4f86b8"), hexc("#35648f"), hexc("#7fb2de"), hexc("#1f3f5f")
    d.rectangle([8, 13, 22, 25], fill=body, outline=edge)
    d.rectangle([9, 14, 11, 24], fill=body_l)
    d.rectangle([19, 14, 21, 24], fill=body_d)
    d.rectangle([9, 11, 21, 13], fill=body_d, outline=edge)                 # 윗 테두리
    d.line([(22, 18), (28, 11)], fill=edge, width=3)                         # 주둥이
    d.line([(22, 18), (28, 11)], fill=body, width=1)
    d.rectangle([27, 8, 30, 11], fill=body_l, outline=edge)                  # 샤워 꼭지
    d.arc([2, 10, 12, 24], 90, 270, fill=edge, width=2)                      # 손잡이
    for (x, y) in ((29, 14), (30, 17), (27, 17), (29, 20), (31, 21)):        # 물방울
        d.point((x, y), fill=hexc("#9be3ff"))
        d.point((x, y + 1), fill=hexc("#5ab6e8"))
    return img


def fried_rice():
    """마늘 볶음밥: 접시에 수북한 노릇한 밥, 마늘 조각, 쪽파, 가운데 달걀 노른자 (32x32)"""
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    d.ellipse([2, 12, 30, 29], fill=hexc("#e9edf0"), outline=hexc("#8d98a5"))
    d.ellipse([5, 14, 27, 26], fill=hexc("#f8fafc"))
    d.ellipse([6, 7, 26, 23], fill=hexc("#e2b45a"), outline=hexc("#9a6a22"))
    rnd = random.Random(8)
    for _ in range(70):
        x, y = rnd.randrange(7, 25), rnd.randrange(8, 22)
        if ((x - 16) / 9.5) ** 2 + ((y - 15) / 7) ** 2 < 1:
            img.putpixel((x, y), hexc(rnd.choice(["#f4d88a", "#c98f36", "#fff0b8", "#e2b45a", "#d9a040"])))
    for x, y in ((11, 12), (19, 11), (14, 17), (21, 16), (9, 16)):
        d.rectangle([x, y, x + 1, y + 1], fill=hexc("#fffbe6"))
    for x, y in ((13, 10), (18, 14), (10, 14), (22, 13)):
        d.rectangle([x, y, x + 1, y], fill=hexc("#5cb84a"))
    d.ellipse([13, 8, 19, 13], fill=hexc("#fffdf5"), outline=hexc("#cfc6a8"))
    d.ellipse([15, 9, 17, 11], fill=hexc("#f0a020"))
    return img


def porridge():
    """쌀죽: 김이 나는 그릇에 담긴 하얀 죽, 가운데 달걀 노른자와 쪽파 (32x32)"""
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    d.polygon([(3, 15), (29, 15), (26, 28), (6, 28)], fill=hexc("#cfe3f2"), outline=hexc("#52708a"))
    d.rectangle([6, 21, 26, 22], fill=hexc("#6f9cc2"))
    d.rectangle([7, 25, 25, 26], fill=hexc("#6f9cc2"))
    d.ellipse([3, 11, 29, 19], fill=hexc("#f6f3e6"), outline=hexc("#52708a"))
    rnd = random.Random(2)
    for _ in range(40):
        x, y = rnd.randrange(6, 27), rnd.randrange(12, 18)
        if ((x - 16) / 12) ** 2 + ((y - 15) / 3.2) ** 2 < 1:
            img.putpixel((x, y), hexc(rnd.choice(["#fffdf4", "#e6dfc8", "#d6ccb0"])))
    d.ellipse([12, 12, 19, 17], fill=hexc("#fffdf5"), outline=hexc("#d6ccb0"))
    d.ellipse([14, 13, 17, 16], fill=hexc("#f0a020"))
    for x, y in ((8, 14), (22, 15), (10, 17), (20, 12)):
        d.rectangle([x, y, x + 1, y], fill=hexc("#5cb84a"))
    for x0 in (11, 16, 21):
        for k in range(8):
            img.putpixel((x0 + int(1.5 * math.sin(k * 0.9)), 9 - k), hexc("#e8eef4") if k % 2 == 0 else hexc("#c8d4de"))
    return img


def dishes():
    g = lambda n: load(f"ghostpixxells/{n}.png")
    p = produce16()
    out = {}
    bowl = g("04_bowl")
    out["spicy_stew"] = overlay(recolor(bowl, hue=0.0, sat=1.0, val=0.72, mask=WARM_LIGHT), p["pepper"], 11, (10, 0))
    out["garlic_rice"] = fried_rice()
    out["blueberry_pie"] = recolor(g("05_apple_pie"), hue=0.66, sat=0.6, val=0.95, mask=lambda h, s, v: s > 0.3)
    rb = recolor(g("11_bun"), hue=0.1, sat=0.05, val=1.35)
    d = ImageDraw.Draw(rb)
    d.rectangle([11, 20, 20, 26], fill=hexc("#1c2a24"))                       # 김
    d.rectangle([12, 21, 19, 22], fill=hexc("#2e4a3c"))
    out["rice_ball"] = rb
    out["curry_rice"] = g("33_curry_dish")
    out["garlic_bread"] = g("49_garlicbread_dish")
    out["blueberry_smoothie"] = recolor(g("61_jam"), hue=0.64, sat=0.6, val=1.2, mask=lambda h, s, v: h > 0.8 or h < 0.05 or s > 0.35)
    out["pepper_chicken"] = recolor(g("85_roastedchicken"), hue=0.01, sat=0.92, val=1.0, mask=lambda h, s, v: s > 0.3)
    out["rice_porridge"] = porridge()
    out["blueberry_pancake"] = overlay(g("80_pancakes_dish"), p["blueberry"], 9, (11, 3))
    return {k: (v if v.size == (32, 32) else to32(v)) for k, v in out.items()}


def items():
    """{아이템 id: 32x32}: 작물(수확물·씨앗), 황금 품종, 퇴비, 물뿌리개, 요리"""
    out = {}
    p = produce16()
    seed_colors = {"pepper": ("#d8342b", "#7a1a14"), "garlic": ("#efe6f2", "#a08ab0"), "blueberry": ("#4a5bd8", "#262e80"), "rice": ("#f2ead0", "#c8b98a")}
    for k, img in p.items():
        out[k] = to32(img)
        out[k + "_seeds"] = seed_bag(img, *seed_colors[k])
    base = {k: to32(v) for k, v in zip(["tomato", "cabbage", "corn", "onion", "strawberry"], [veggies()[i] for i in (26, 13, 14, 16, 25)])}
    base.update({k: out[k] for k in NEW_CROPS})
    for k, img in base.items():
        out["gold_" + k] = gold(img)
    out["compost"] = compost()
    out["watering_can"] = watering_can()
    out.update(dishes())
    return out


# ------------------------------------------------------------------ 작물 성장 단계 (32x32, crop 모델)
def _stems(img, xs, h, light, dark, wide=False):
    d = ImageDraw.Draw(img)
    for i, x in enumerate(xs):
        for y in range(32 - h, 32):
            c = light if (y + i) % 3 else dark
            d.point((x, y), fill=c)
            if wide:
                d.point((x + 1, y), fill=c)
        for y in range(32 - h + 2, 32, 5):
            d.point((x - 1, y), fill=light)
            d.point((x - 2, y + 1), fill=dark)
            d.point((x + (2 if wide else 1), y + 2), fill=light)


def stages():
    """작물 9종의 성장 4단계 (crop_art.py: 현실처럼 싹 → 어린 포기 → 꽃 → 수확 직전)"""
    import crop_art
    v = veggies()
    p = produce16()
    return crop_art.build({"tomato": v[26], "cabbage": v[13], "corn": v[14], "onion": v[16], "strawberry": v[25],
                           "pepper": p["pepper"], "garlic": p["garlic"]})


# ------------------------------------------------------------------ 요리 솥 3D 모델 (바닐라 블록 텍스처 큐브)
def pot_files(ns="woodhaven"):
    TEX = {"log": "minecraft:block/oak_log", "logt": "minecraft:block/oak_log_top", "magma": "minecraft:block/magma",
           "side": "minecraft:block/cauldron_side", "top": "minecraft:block/cauldron_top", "inner": "minecraft:block/cauldron_inner",
           "stew": "minecraft:block/lava_still", "iron": "minecraft:block/iron_block", "particle": "minecraft:block/cauldron_side"}

    def cube(frm, to, side, top=None):
        top = top or side
        f = {"north": side, "south": side, "east": side, "west": side, "up": top, "down": top}
        return {"from": frm, "to": to, "faces": {k: {"texture": "#" + v} for k, v in f.items()}}

    els = [
        cube([1, 0, 6], [15, 3, 10], "log", "logt"),             # 받침 장작 (가로)
        cube([6, 0, 1], [10, 3, 15], "log", "logt"),             # 받침 장작 (세로)
        cube([5, 3, 5], [11, 4, 11], "magma"),                   # 불씨
        cube([3.5, 4, 3.5], [12.5, 5, 12.5], "inner"),           # 솥 바닥
        cube([2, 4, 2], [14, 12, 3.5], "side", "top"),           # 솥 벽 (북)
        cube([2, 4, 12.5], [14, 12, 14], "side", "top"),         # 남
        cube([2, 4, 3.5], [3.5, 12, 12.5], "side", "top"),       # 서
        cube([12.5, 4, 3.5], [14, 12, 12.5], "side", "top"),     # 동
        cube([3.5, 9, 3.5], [12.5, 9.5, 12.5], "stew"),          # 끓는 국물
        cube([0.5, 8, 6.5], [2, 9.5, 9.5], "iron"),              # 손잡이 (서)
        cube([14, 8, 6.5], [15.5, 9.5, 9.5], "iron"),            # 손잡이 (동)
        cube([5, 12, 7.5], [11, 13, 8.5], "iron"),               # 국자 자루
        cube([10, 11, 7], [12.5, 12.5, 9], "iron"),              # 국자 머리
    ]
    model = {
        "textures": TEX, "elements": els,
        "display": {"gui": {"rotation": [30, 35, 0], "translation": [0, -1, 0], "scale": [0.85, 0.85, 0.85]},
                    "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.5, 0.5, 0.5]},
                    "fixed": {"rotation": [0, 180, 0], "translation": [0, -2, 0], "scale": [0.8, 0.8, 0.8]},
                    "firstperson_righthand": {"rotation": [0, 30, 0], "translation": [1.5, 1, 1], "scale": [0.45, 0.45, 0.45]},
                    "thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.4, 0.4, 0.4]}},
    }
    return {
        f"assets/{ns}/models/item/cooking_pot.json": json.dumps(model),
        f"assets/{ns}/items/cooking_pot.json": json.dumps({"model": {"type": "minecraft:model", "model": f"{ns}:item/cooking_pot"}}),
    }


# ------------------------------------------------------------------ 스프링클러 3D 모델
def sprinkler_files(ns="woodhaven"):
    TEX = {"iron": "minecraft:block/iron_block", "copper": "minecraft:block/copper_block", "cut": "minecraft:block/cut_copper",
           "water": "minecraft:block/light_blue_concrete", "stone": "minecraft:block/stone_bricks", "particle": "minecraft:block/iron_block"}

    def cube(frm, to, tex):
        return {"from": frm, "to": to, "faces": {k: {"texture": "#" + tex} for k in ("north", "south", "east", "west", "up", "down")}}

    els = [
        cube([4, 0, 4], [12, 1.5, 12], "stone"),        # 받침
        cube([7, 1.5, 7], [9, 11, 9], "iron"),           # 기둥
        cube([6, 6, 6], [10, 7, 10], "cut"),             # 이음쇠
        cube([5, 11, 5], [11, 13, 11], "copper"),        # 머리
        cube([7, 13, 7], [9, 14, 9], "cut"),             # 꼭지
        cube([2.5, 11.4, 7.4], [5, 12.6, 8.6], "iron"),  # 노즐 4개
        cube([11, 11.4, 7.4], [13.5, 12.6, 8.6], "iron"),
        cube([7.4, 11.4, 2.5], [8.6, 12.6, 5], "iron"),
        cube([7.4, 11.4, 11], [8.6, 12.6, 13.5], "iron"),
        cube([1.5, 11, 7.6], [2.5, 12, 8.4], "water"),   # 분사되는 물 한 방울씩
        cube([13.5, 11, 7.6], [14.5, 12, 8.4], "water"),
        cube([7.6, 11, 1.5], [8.4, 12, 2.5], "water"),
        cube([7.6, 11, 13.5], [8.4, 12, 14.5], "water"),
    ]
    model = {
        "textures": TEX, "elements": els,
        "display": {"gui": {"rotation": [30, 35, 0], "translation": [0, -1, 0], "scale": [0.9, 0.9, 0.9]},
                    "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.5, 0.5, 0.5]},
                    "fixed": {"rotation": [0, 180, 0], "translation": [0, -2, 0], "scale": [0.85, 0.85, 0.85]},
                    "firstperson_righthand": {"rotation": [0, 30, 0], "translation": [1.5, 1, 1], "scale": [0.5, 0.5, 0.5]},
                    "thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.45, 0.45, 0.45]}},
    }
    return {
        f"assets/{ns}/models/item/sprinkler.json": json.dumps(model),
        f"assets/{ns}/items/sprinkler.json": json.dumps({"model": {"type": "minecraft:model", "model": f"{ns}:item/sprinkler"}}),
    }


# ================================================================== 솥·스프링클러 3D 모델 (더 자세히: 위의 같은 이름 함수를 덮어쓴다)
def _model(tex, els):
    return {"textures": tex, "elements": els,
            "display": {"gui": {"rotation": [30, 35, 0], "translation": [0, -1, 0], "scale": [0.85, 0.85, 0.85]},
                        "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.5, 0.5, 0.5]},
                        "fixed": {"rotation": [0, 180, 0], "translation": [0, -2, 0], "scale": [0.8, 0.8, 0.8]},
                        "firstperson_righthand": {"rotation": [0, 30, 0], "translation": [1.5, 1, 1], "scale": [0.45, 0.45, 0.45]},
                        "thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.4, 0.4, 0.4]}}}


def _cube(frm, to, tex, rot=None):
    e = {"from": [round(v, 3) for v in frm], "to": [round(v, 3) for v in to],
         "faces": {k: {"texture": "#" + tex} for k in ("north", "south", "east", "west", "up", "down")}}
    if rot:
        e["rotation"] = {"angle": rot[1], "axis": rot[0], "origin": list(rot[2])}
    return e


def _octa(els, cx, cz, half, y0, y1, tex):
    """팔각 단면 한 층: 네모 하나와 45도 돌린 네모 하나"""
    els.append(_cube([cx - half, y0, cz - half], [cx + half, y1, cz + half], tex))
    els.append(_cube([cx - half, y0, cz - half], [cx + half, y1, cz + half], tex, ("y", 45, (cx, y0, cz))))


def pot_files(ns="woodhaven"):
    TEX = {"log": "minecraft:block/oak_log", "logt": "minecraft:block/oak_log_top", "magma": "minecraft:block/magma",
           "iron": "minecraft:block/iron_block", "black": "minecraft:block/polished_blackstone", "inner": "minecraft:block/blackstone",
           "stew": "minecraft:block/lava_still", "stone": "minecraft:block/cobblestone", "flame": "minecraft:block/orange_concrete",
           "flame2": "minecraft:block/yellow_concrete", "gold": "minecraft:block/gold_block", "wood": "minecraft:block/oak_planks",
           "ash": "minecraft:block/gray_concrete_powder", "particle": "minecraft:block/polished_blackstone"}
    e = []
    # 아궁이: 돌 테두리, 재, 엇갈린 장작, 불꽃
    for (x0, z0, x1, z1) in ((1, 1, 15, 2.6), (1, 13.4, 15, 15), (1, 2.6, 2.6, 13.4), (13.4, 2.6, 15, 13.4)):
        e.append(_cube([x0, 0, z0], [x1, 2.2, z1], "stone"))
    e.append(_cube([2.6, 0, 2.6], [13.4, 0.8, 13.4], "ash"))
    e.append(_cube([2.5, 0.8, 6.2], [13.5, 2.6, 8.4], "log"))
    e.append(_cube([6.2, 0.8, 2.5], [8.4, 2.6, 13.5], "log"))
    e.append(_cube([4, 0.8, 9], [12, 2.2, 10.6], "log", ("y", 22.5, (8, 0.8, 9.8))))
    e.append(_cube([5.5, 2.4, 5.5], [10.5, 3.2, 10.5], "magma"))
    for (x, z, hh, t) in ((6, 6, 2.6, "flame"), (9.5, 6.5, 3.2, "flame2"), (7.5, 9.5, 2.8, "flame"), (10, 10, 2.2, "flame2"), (5.5, 9.5, 2.0, "flame2")):
        e.append(_cube([x, 3.2, z], [x + 1.6, 3.2 + hh, z + 1.6], t))
    # 삼발이 세 개
    for (x, z) in ((2.6, 2.6), (12.2, 2.6), (7.4, 12.6)):
        e.append(_cube([x, 0, z], [x + 1.2, 6.4, z + 1.2], "iron"))
    e.append(_cube([2.6, 5.6, 2.6], [13.4, 6.4, 3.8], "iron"))
    # 솥: 둥근 배 (팔각 층)
    _octa(e, 8, 8, 3.2, 5.6, 6.6, "black")
    _octa(e, 8, 8, 4.6, 6.6, 8.2, "black")
    _octa(e, 8, 8, 5.7, 8.2, 11.2, "black")
    _octa(e, 8, 8, 5.2, 11.2, 12.4, "black")
    e.append(_cube([5.9, 6.8, 2.1], [6.5, 11.6, 2.5], "iron"))              # 쇠띠 두 줄
    e.append(_cube([9.5, 6.8, 2.1], [10.1, 11.6, 2.5], "iron"))
    # 아가리 테두리 (속이 비어 국물이 보인다)
    for (x0, z0, x1, z1) in ((2.2, 2.2, 13.8, 3.4), (2.2, 12.6, 13.8, 13.8), (2.2, 3.4, 3.4, 12.6), (12.6, 3.4, 13.8, 12.6)):
        e.append(_cube([x0, 12.4, z0], [x1, 13.4, z1], "iron"))
    e.append(_cube([3.4, 11.8, 3.4], [12.6, 12.2, 12.6], "stew"))             # 끓는 국물
    for (x, z) in ((5, 5), (10.5, 6), (7, 10.4), (11, 10.8)):                # 올라온 거품/건더기
        e.append(_cube([x, 12.1, z], [x + 1.3, 12.7, z + 1.3], "flame2"))
    # 양쪽 손잡이와 고리, 장식 못
    e.append(_cube([0.4, 9, 7], [2.4, 10.2, 9], "iron"))
    e.append(_cube([13.6, 9, 7], [15.6, 10.2, 9], "iron"))
    for (x, y, z) in ((3.0, 11.6, 2.0), (13.0, 11.6, 2.0), (8, 11.6, 1.8)):
        e.append(_cube([x - 0.4, y, z], [x + 0.4, y + 0.8, z + 0.5], "gold"))
    # 국자: 솥 가장자리에 걸쳐 둔다
    e.append(_cube([8.2, 13.4, 7.6], [13.8, 14.2, 8.4], "wood", ("z", 22.5, (8.2, 13.4, 8))))
    e.append(_cube([4.8, 12.6, 6.8], [8.6, 13.6, 9.2], "iron"))
    return {
        f"assets/{ns}/models/item/cooking_pot.json": json.dumps(_model(TEX, e)),
        f"assets/{ns}/items/cooking_pot.json": json.dumps({"model": {"type": "minecraft:model", "model": f"{ns}:item/cooking_pot"}}),
    }


def sprinkler_files(ns="woodhaven"):
    TEX = {"iron": "minecraft:block/iron_block", "copper": "minecraft:block/copper_block", "cut": "minecraft:block/cut_copper",
           "water": "minecraft:block/light_blue_concrete", "water2": "minecraft:block/cyan_concrete", "stone": "minecraft:block/stone_bricks",
           "red": "minecraft:block/red_concrete", "dark": "minecraft:block/polished_blackstone", "white": "minecraft:block/white_concrete",
           "particle": "minecraft:block/iron_block"}
    e = []
    _octa(e, 8, 8, 4.6, 0, 1.4, "stone")                                    # 받침 (팔각)
    _octa(e, 8, 8, 3.2, 1.4, 2.4, "dark")
    e.append(_cube([6.8, 2.4, 6.8], [9.2, 9.4, 9.2], "iron"))               # 기둥
    e.append(_cube([6.2, 2.4, 6.2], [9.8, 3.4, 9.8], "cut"))                # 아래 이음쇠
    e.append(_cube([6.2, 8.6, 6.2], [9.8, 9.6, 9.8], "cut"))
    # 곁 파이프와 밸브 바퀴
    e.append(_cube([9.2, 4.2, 7.2], [12.6, 5.4, 8.8], "iron"))
    e.append(_cube([12.2, 3.4, 7.0], [13.4, 6.2, 9.0], "cut"))
    e.append(_cube([13.4, 4.0, 7.6], [14.2, 5.6, 8.4], "red"))
    e.append(_cube([13.2, 4.6, 6.4], [14.4, 5.0, 9.6], "red"))
    # 압력계
    e.append(_cube([5.8, 5.4, 4.6], [8.2, 7.8, 6.8], "dark"))
    e.append(_cube([6.2, 5.8, 4.3], [7.8, 7.4, 4.6], "white"))
    e.append(_cube([6.9, 6.0, 4.2], [7.1, 7.2, 4.35], "red"))
    # 머리: 구리 팔각 + 꼭지
    _octa(e, 8, 8, 3.0, 9.6, 11.4, "copper")
    _octa(e, 8, 8, 1.8, 11.4, 12.6, "cut")
    e.append(_cube([7.2, 12.6, 7.2], [8.8, 13.8, 8.8], "iron"))
    # 네 방향 분사 팔 + 노즐 + 물줄기
    def arm(sx, sz, d0, d1, y0, y1, w, t):
        """바깥(sx, sz 방향)으로 d0~d1 칸, 폭 w 의 상자"""
        if sx:
            xa, xb = sorted([8 + sx * d0, 8 + sx * d1])
            e.append(_cube([xa, y0, 8 - w / 2], [xb, y1, 8 + w / 2], t))
        else:
            za, zb = sorted([8 + sz * d0, 8 + sz * d1])
            e.append(_cube([8 - w / 2, y0, za], [8 + w / 2, y1, zb], t))

    for sx, sz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        arm(sx, sz, 1.8, 5.0, 10.4, 11.4, 1.2, "iron")      # 팔
        arm(sx, sz, 5.0, 6.4, 10.0, 11.8, 1.8, "copper")     # 노즐
        arm(sx, sz, 6.8, 7.6, 10.6, 11.4, 0.6, "water")      # 물줄기 (바깥으로 갈수록 아래로)
        arm(sx, sz, 8.4, 9.2, 9.8, 10.6, 0.6, "water2")
        arm(sx, sz, 9.8, 10.6, 8.8, 9.6, 0.6, "water")
        arm(sx, sz, 11.0, 11.8, 7.6, 8.4, 0.6, "water2")
    return {
        f"assets/{ns}/models/item/sprinkler.json": json.dumps(_model(TEX, e)),
        f"assets/{ns}/items/sprinkler.json": json.dumps({"model": {"type": "minecraft:model", "model": f"{ns}:item/sprinkler"}}),
    }


# ================================================================== 스프링클러 3단계 (가는 기둥 + 십자 노즐 머리, 단계마다 색이 다르다)
def sprinkler_files(ns="woodhaven"):
    tiers = [  # (기둥, 머리, 노즐 끝, 물방울, 띠)
        ("iron_block", "copper_block", "cut_copper", "light_blue_concrete", "dark"),
        ("iron_block", "gold_block", "gold_block", "light_blue_concrete", "gold_block"),
        ("purple_concrete", "amethyst_block", "diamond_block", "cyan_concrete", "amethyst_block"),
    ]
    out = {}
    for t, (pole, head, tipt, drop, band) in enumerate(tiers):
        TEX = {"pole": "minecraft:block/" + pole, "head": "minecraft:block/" + head, "tip": "minecraft:block/" + tipt,
               "drop": "minecraft:block/" + drop, "band": "minecraft:block/" + ("polished_blackstone" if band == "dark" else band),
               "base": "minecraft:block/stone_bricks", "particle": "minecraft:block/" + pole}
        e = []
        _octa(e, 8, 8, 2.6, 0, 1.0, "base")                                   # 작은 받침
        e.append(_cube([7, 1.0, 7], [9, 8.6, 9], "pole"))                    # 가는 기둥
        e.append(_cube([6.6, 3.6, 6.6], [9.4, 4.4, 9.4], "band"))            # 이음 띠
        _octa(e, 8, 8, 2.3, 8.6, 10.0, "head")                               # 둥근 머리
        e.append(_cube([7.1, 10.0, 7.1], [8.9, 11.0, 8.9], "tip"))           # 꼭지
        for sx, sz in ((1, 0), (-1, 0), (0, 1), (0, -1)):                     # 십자 노즐
            def arm(d0, d1, y0, y1, w, tex):
                if sx:
                    xa, xb = sorted([8 + sx * d0, 8 + sx * d1])
                    e.append(_cube([xa, y0, 8 - w / 2], [xb, y1, 8 + w / 2], tex))
                else:
                    za, zb = sorted([8 + sz * d0, 8 + sz * d1])
                    e.append(_cube([8 - w / 2, y0, za], [8 + w / 2, y1, zb], tex))
            arm(2.0, 4.6, 8.9, 9.7, 0.9, "head")
            arm(4.6, 5.6, 8.5, 10.1, 1.5, "tip")
            if t >= 1:
                arm(6.0, 6.6, 8.4, 9.0, 0.5, "drop")                         # 물방울 (고급 이상)
            if t >= 2:
                arm(7.4, 8.0, 7.4, 8.0, 0.5, "drop")
        out[f"assets/{ns}/models/item/{['sprinkler', 'sprinkler_2', 'sprinkler_3'][t]}.json"] = json.dumps(_model(TEX, e))
        iid = ['sprinkler', 'sprinkler_2', 'sprinkler_3'][t]
        out[f"assets/{ns}/items/{iid}.json"] = json.dumps({"model": {"type": "minecraft:model", "model": f"{ns}:item/{iid}"}})
    return out
