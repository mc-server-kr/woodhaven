"""열쇠·열쇠 조각·정수·유물 임시 아이콘 (16x16). 사용자가 Blockbench 로 만든 모델이 오면 같은 이름(key_root_1 등)으로 바꿔 끼운다.
build() -> {아이템 id: 16x16 RGBA 이미지}
"""
from PIL import Image

OUT = (30, 24, 20, 255)
TIER = {1: ((196, 136, 72), (124, 82, 42)), 2: ((216, 224, 238), (132, 142, 164)), 3: ((255, 214, 84), (178, 122, 30))}
BOSS = {"root": (104, 204, 96), "frost": (124, 222, 255), "moon": (172, 122, 236), "fire": (255, 128, 44)}
BOSSES = ("root", "frost", "moon", "fire")


def _outline(img):
    px = img.load()
    out = img.copy()
    o = out.load()
    for y in range(16):
        for x in range(16):
            if px[x, y][3] == 0:
                for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                    nx, ny = x + dx, y + dy
                    if 0 <= nx < 16 and 0 <= ny < 16 and px[nx, ny][3] > 0:
                        o[x, y] = OUT
                        break
    return out


def key_icon(boss, tier):
    main, dark = TIER[tier]
    gem = BOSS[boss]
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()

    def put(x, y, c):
        if 0 <= x < 16 and 0 <= y < 16:
            px[x, y] = c + (255,)

    for y in range(16):
        for x in range(16):
            d = ((x - 4.5) ** 2 + (y - 4.5) ** 2) ** 0.5
            if 1.7 <= d <= 3.7:
                put(x, y, main)
            elif d < 1.7:
                put(x, y, gem)
    for i in range(6, 14):
        put(i, i, main)
        put(i + 1, i, main)
        put(i, i + 1, dark)
    for (x, y) in ((11, 13), (12, 14), (13, 11), (14, 12)):
        put(x, y, main)
    put(3, 3, (255, 255, 255))
    return _outline(img)


def shard_icon(boss):
    c = BOSS[boss]
    light = tuple(min(255, v + 70) for v in c)
    dark = tuple(int(v * 0.6) for v in c)
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()
    rows = ["......LL........", ".....LLCC.......", "....LLCCCD......", "...LLCCCCCD.....", "...LCCCCCCDD....",
            "....CCCCCCDD....", "....CCCCCDD.....", ".....CCCDD......", ".....CCDD.......", "......CD........"]
    pal = {"L": light, "C": c, "D": dark}
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch in pal:
                px[x + 1, y + 3] = pal[ch] + (255,)
    return _outline(img)


def essence_icon(boss):
    c = BOSS[boss]
    light = tuple(min(255, v + 80) for v in c)
    dark = tuple(int(v * 0.55) for v in c)
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()
    for y in range(16):
        for x in range(16):
            d = ((x - 7.5) ** 2 + (y - 7.5) ** 2) ** 0.5
            if d <= 5.6:
                px[x, y] = (dark if d > 4.2 else c if d > 2.2 else light) + (255,)
    for (x, y) in ((5, 4), (6, 4), (5, 5)):
        px[x, y] = (255, 255, 255, 255)
    return _outline(img)


def relic_icon(boss):
    c = BOSS[boss]
    stone = (150, 146, 156)
    dark = (96, 92, 104)
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()
    for y in range(2, 14):
        for x in range(4, 12):
            px[x, y] = (stone if (x + y) % 5 else dark) + (255,)
    for (x, y) in ((6, 5), (7, 5), (8, 5), (7, 6), (7, 7), (6, 8), (8, 8), (7, 9), (6, 10), (8, 10)):
        px[x, y] = c + (255,)
    return _outline(img)


STONE = {1: (120, 214, 120), 2: (244, 170, 60), 3: (190, 120, 240)}


def stone_icon(tier):
    c = STONE[tier]
    light = tuple(min(255, v + 80) for v in c)
    dark = tuple(int(v * 0.55) for v in c)
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()
    rows = ["......LL......", ".....LCCL.....", "....LCCCCD....", "...LCCCCCCD...", "..LCCCCCCCCD..", "..CCCCCCCCCD..",
            "...CCCCCCCDD..", "....DCCCCDD...", ".....DDDDD....", "......DD......"]
    pal = {"L": light, "C": c, "D": dark}
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch in pal:
                px[x + 1, y + 3] = pal[ch] + (255,)
    px[5, 5] = (255, 255, 255, 255)
    return _outline(img)


def build():
    out = {}
    for t in range(1, 13):
        out[f"enhance_stone_{t}"] = stone_icon((t - 1) % 3 + 1)
    out["boss_moon_dust"] = shard_icon("moon")  # 달빛 가루 (임시 아이콘)
    out["boss_ember_heart"] = shard_icon("fire")  # 불꽃 심장 (임시 아이콘)
    for b in BOSSES:
        for t in (1, 2, 3):
            out[f"key_{b}_{t}"] = key_icon(b, t)
        out[f"shard_{b}"] = shard_icon(b)
        out[f"essence_{b}"] = essence_icon(b)
        out[f"relic_{b}"] = relic_icon(b)
    return out


if __name__ == "__main__":
    ic = build()
    sheet = Image.new("RGBA", (len(ic) * 68, 68), (60, 44, 32, 255))
    for i, (name, img) in enumerate(ic.items()):
        sheet.alpha_composite(img.resize((64, 64), Image.NEAREST), (i * 68 + 2, 2))
    sheet.save("key_icons_preview.png")
    print("saved key_icons_preview.png", list(ic))
