"""작물 성장 4단계 32x32 (십자 평면 crop 모델용). 실제 작물처럼: 싹 → 어린 포기 → 꽃·덜 익은 열매 → 수확 직전 모습.
아홉 작물(토마토·양배추·옥수수·양파·딸기·고추·마늘·블루베리·쌀) 모두 여기서 그린다 (farm_art.stages 가 쓴다)."""
import math
import random

from PIL import Image

GD, GM, GL, GY = "#2c6428", "#4a9437", "#7dc34f", "#b9d95c"   # 어두운/중간/밝은 초록, 연두
STEM, STEM_D = "#5f9140", "#3f6a2a"
SOIL = ["#5a3b22", "#46301b", "#6d4a2c"]
WOOD, WOOD_D = "#9a6e3a", "#6f4c26"


def h(c, a=255):
    c = c.lstrip("#")
    return (int(c[0:2], 16), int(c[2:4], 16), int(c[4:6], 16), a)


def px(img, x, y, c):
    x, y = int(round(x)), int(round(y))
    if 0 <= x < 32 and 0 <= y < 32:
        img.putpixel((x, y), c if isinstance(c, tuple) else h(c))


def line(img, x0, y0, x1, y1, c):
    n = int(max(abs(x1 - x0), abs(y1 - y0))) + 1
    for i in range(n + 1):
        t = i / max(1, n)
        px(img, x0 + (x1 - x0) * t, y0 + (y1 - y0) * t, c)


def blade(img, x, y, hgt, lean, cols=(GD, GM, GL), width=1, tip=None):
    """아래(x, y)에서 위로 hgt 칸 자라는 잎·줄기. 위로 갈수록 lean 만큼 휜다"""
    for t in range(hgt + 1):
        f = t / max(1, hgt)
        xx = x + lean * f * f
        yy = y - t
        c = cols[0] if f < 0.3 else cols[1] if f < 0.7 else cols[2]
        for w in range(width):
            px(img, xx + w, yy, c)
    if tip:
        px(img, x + lean, y - hgt, tip)


def leaf(img, x, y, dx, dy, length, cols=(GD, GM, GL)):
    """줄기 (x, y) 에서 (dx, dy) 방향으로 뻗는 잎. 가운데가 가장 두껍다"""
    n = math.hypot(dx, dy) or 1
    ux, uy = dx / n, dy / n
    for t in range(length + 1):
        f = t / max(1, length)
        cx, cy = x + ux * t, y + uy * t
        px(img, cx, cy, cols[1])
        if 0.2 < f < 0.8:
            px(img, cx - uy, cy + ux, cols[2])
            px(img, cx + uy, cy - ux, cols[0])
    px(img, x + ux * length, y + uy * length, cols[2])


def blob(img, cx, cy, rx, ry, cols=(GD, GM, GL), seed=1):
    rnd = random.Random(seed)
    for yy in range(int(cy - ry) - 1, int(cy + ry) + 2):
        for xx in range(int(cx - rx) - 1, int(cx + rx) + 2):
            d = ((xx - cx) / max(0.5, rx)) ** 2 + ((yy - cy) / max(0.5, ry)) ** 2
            if d <= 1.0:
                shade = (xx - cx) * -0.5 + (yy - cy) * -0.9 + rnd.uniform(-0.4, 0.4)
                px(img, xx, yy, cols[2] if shade > 0.8 * ry * 0.5 else cols[0] if shade < -0.8 * ry * 0.5 else cols[1])


def soil(img, n=6, seed=2):
    rnd = random.Random(seed)
    for _ in range(n):
        px(img, rnd.randint(8, 24), 31, rnd.choice(SOIL))


def dot(img, x, y, c, s=1):
    for dx in range(s):
        for dy in range(s):
            px(img, x + dx, y + dy, c)


def flower(img, x, y, petal="#f6f3e8", center="#f2c230"):
    for dx, dy in ((-1, 0), (1, 0), (0, -1), (0, 1)):
        px(img, x + dx, y + dy, petal)
    px(img, x, y, center)


def paste_scaled(img, sprite, w, hgt, pos):
    s = sprite.resize((w, hgt), Image.NEAREST)
    img.alpha_composite(s, pos)


def new():
    return Image.new("RGBA", (32, 32), (0, 0, 0, 0))


def stake(img, x, top):
    for y in range(top, 32):
        px(img, x, y, WOOD if y % 3 else WOOD_D)


def build(sprites):
    """sprites: {'tomato','cabbage','corn','onion','strawberry','pepper','garlic'} 16x16 수확물 그림. {crop_stageN: 32x32}"""
    out = {}

    def put(crop, n, img):
        out[f"{crop}_stage{n}"] = img

    # ---------------- 토마토: 줄기 + 말뚝, 노란 꽃, 빨간 열매
    for n in range(4):
        im = new()
        soil(im, 5, 10 + n)
        if n == 0:
            blade(im, 16, 31, 5, 0, (STEM_D, STEM, STEM))
            leaf(im, 16, 27, -1, -0.6, 4)
            leaf(im, 16, 27, 1, -0.6, 4)
        elif n == 1:
            blade(im, 16, 31, 12, 1, (STEM_D, STEM, STEM))
            for y, s in ((27, 5), (23, 5), (19, 4)):
                leaf(im, 16, y, -1, -0.5, s)
                leaf(im, 16 + 0.3, y - 2, 1, -0.5, s)
            leaf(im, 17, 19, 0, -1, 3)
        else:
            stake(im, 21, 6 if n == 2 else 3)
            top = 21 if n == 2 else 26
            blade(im, 17, 31, top, 2, (STEM_D, STEM, STEM))
            for i, y in enumerate(range(28, 31 - top, -4)):
                s = 7 if n == 3 else 6
                leaf(im, 17, y, -1.2, -0.5, s)
                leaf(im, 17, y - 2, 1.2, -0.5, s)
            if n == 2:
                flower(im, 9, 16, "#f6d34a", "#d89a10")
                flower(im, 24, 12, "#f6d34a", "#d89a10")
                dot(im, 12, 22, "#8fc24a", 2)
                dot(im, 22, 17, "#8fc24a", 2)
            else:
                paste_scaled(im, sprites["tomato"], 8, 8, (7, 14))
                paste_scaled(im, sprites["tomato"], 8, 8, (21, 11))
                paste_scaled(im, sprites["tomato"], 8, 8, (9, 22))
                dot(im, 24, 20, "#9cc84a", 3)
        put("tomato", n, im)

    # ---------------- 양배추: 로제트 → 둥근 결구
    for n in range(4):
        im = new()
        soil(im, 4, 20 + n)
        if n == 0:
            leaf(im, 16, 30, -1, -0.7, 4)
            leaf(im, 16, 30, 1, -0.7, 4)
        elif n == 1:
            for dx, dy in ((-1.2, -0.6), (1.2, -0.6), (-0.5, -1), (0.5, -1)):
                leaf(im, 16, 30, dx, dy, 6)
        elif n == 2:
            for dx, dy in ((-1.3, -0.4), (1.3, -0.4), (-0.9, -0.9), (0.9, -0.9), (-0.3, -1), (0.3, -1)):
                leaf(im, 16, 30, dx, dy, 8)
            blob(im, 16, 26, 3, 3, ("#6aa84f", "#9fd47a", "#c4ec9c"), 4)
        else:
            for dx, dy in ((-1.4, -0.3), (1.4, -0.3), (-1.0, -0.8), (1.0, -0.8)):
                leaf(im, 16, 30, dx, dy, 9, ("#2f6b2a", "#4f9a3a", "#7dc34f"))
            paste_scaled(im, sprites["cabbage"], 16, 16, (8, 16))
            for dx in (-1, 1):  # 앞쪽 겉잎
                leaf(im, 16, 31, dx * 1.2, -0.5, 7, ("#2f6b2a", "#4f9a3a", "#7dc34f"))
        put("cabbage", n, im)

    # ---------------- 옥수수: 곧은 줄기와 휘어진 잎 → 옥수수자루와 수염
    for n in range(4):
        im = new()
        soil(im, 5, 30 + n)
        if n == 0:
            blade(im, 16, 31, 6, 1, (GD, GM, GL))
        elif n == 1:
            blade(im, 14, 31, 9, -3)
            blade(im, 17, 31, 11, 0)
            blade(im, 20, 31, 9, 3)
        else:
            top = 19 if n == 2 else 28
            blade(im, 16, 31, top, 0, (STEM_D, STEM, STEM), width=2)
            for i, y in enumerate(range(29, 31 - top, -4)):
                s = 9 if n == 3 else 8
                side = -1 if i % 2 == 0 else 1
                leaf(im, 16 + (0 if side < 0 else 1), y, side * 1.2, -0.7, s)
            if n == 3:
                paste_scaled(im, sprites["corn"], 7, 11, (19, 12))
                paste_scaled(im, sprites["corn"].transpose(Image.FLIP_LEFT_RIGHT), 7, 11, (6, 17))
                for dx in (-3, -1, 1, 3):  # 꼭대기 수꽃
                    line(im, 16, 3, 16 + dx, 0, "#d8c070")
        put("corn", n, im)

    # ---------------- 양파: 속 빈 파 줄기 → 반쯤 드러난 구근
    for n in range(4):
        im = new()
        soil(im, 4, 40 + n)
        g = (GD, "#5fae3f", GL)
        if n == 0:
            blade(im, 16, 31, 5, 0, g)
        elif n == 1:
            for x, lean, hh in ((13, -2, 8), (16, 0, 10), (19, 2, 8)):
                blade(im, x, 31, hh, lean, g)
        elif n == 2:
            for x, lean, hh in ((11, -3, 11), (14, -1, 14), (17, 1, 14), (20, 3, 11), (16, 0, 12)):
                blade(im, x, 31, hh, lean, g)
            blob(im, 16, 30, 3, 1.5, ("#b88a52", "#d9b98a", "#ecd2a8"), 3)
        else:
            for x, lean, hh in ((12, -6, 13), (15, -4, 15), (18, 5, 14), (21, 7, 12)):
                blade(im, x, 28, hh, lean, (GD, "#8fb040", GY), tip="#c9b45a")
            paste_scaled(im, sprites["onion"], 12, 12, (10, 19))
        put("onion", n, im)

    # ---------------- 딸기: 세잎 → 흰 꽃 → 빨간 열매
    def trifoliate(im, x, y, s=2):
        blob(im, x, y - s, s, s, (GD, GM, GL), x)
        blob(im, x - s - 1, y, s, s - 0.3, (GD, GM, GL), x + 1)
        blob(im, x + s + 1, y, s, s - 0.3, (GD, GM, GL), x + 2)
    for n in range(4):
        im = new()
        soil(im, 4, 50 + n)
        if n == 0:
            line(im, 16, 31, 16, 28, STEM)
            trifoliate(im, 16, 27, 2)
        elif n == 1:
            for x, y, s in ((11, 27, 2), (16, 25, 3), (21, 27, 2)):
                line(im, 16, 31, x, y + 1, STEM)
                trifoliate(im, x, y, s)
        else:
            for x, y, s in ((10, 26, 3), (16, 23, 3), (22, 26, 3)):
                line(im, 16, 31, x, y + 1, STEM)
                trifoliate(im, x, y, s)
            if n == 2:
                for x, y in ((8, 19), (21, 18), (14, 15)):
                    line(im, x, y + 1, x + (1 if x < 16 else -1), 26, STEM)
                    flower(im, x, y)
            else:
                for x, y in ((6, 21), (23, 20), (14, 18)):
                    line(im, x + 3, y, x + 3, y - 2, STEM)
                    paste_scaled(im, sprites["strawberry"], 7, 7, (x, y))
                flower(im, 19, 14)
        put("strawberry", n, im)

    # ---------------- 고추: 곁가지 → 흰 꽃 → 매달린 고추
    for n in range(4):
        im = new()
        soil(im, 4, 60 + n)
        if n == 0:
            blade(im, 16, 31, 5, 0, (STEM_D, STEM, STEM))
            leaf(im, 16, 28, -1, -0.5, 3)
            leaf(im, 16, 28, 1, -0.5, 3)
        elif n == 1:
            blade(im, 16, 31, 12, 0, (STEM_D, STEM, STEM))
            for y in (27, 23, 19):
                leaf(im, 16, y, -1.2, -0.6, 4)
                leaf(im, 16, y - 1, 1.2, -0.6, 4)
        else:
            top = 19 if n == 2 else 24
            blade(im, 16, 31, top, 0, (STEM_D, STEM, STEM))
            for y in range(28, 31 - top, -3):
                leaf(im, 16, y, -1.3, -0.6, 6)
                leaf(im, 16, y - 1, 1.3, -0.6, 6)
            if n == 2:
                flower(im, 8, 17)
                flower(im, 24, 14)
                flower(im, 11, 11)
            else:
                red = sprites["pepper"]
                green = sprites["pepper"].copy()
                gp = green.load()
                for yy in range(green.height):
                    for xx in range(green.width):
                        r, g, b, a = gp[xx, yy]
                        if a and r > 120 and g < 90:
                            gp[xx, yy] = (int(g * 0.5 + 60), min(255, r - 40), 50, a)
                paste_scaled(im, red, 8, 8, (5, 16))
                paste_scaled(im, green, 8, 8, (22, 13))
                paste_scaled(im, red, 8, 8, (21, 21))
                paste_scaled(im, red, 8, 8, (9, 8))
        put("pepper", n, im)

    # ---------------- 마늘: 납작한 잎 → 끝이 노랗게 마른 잎과 구근
    for n in range(4):
        im = new()
        soil(im, 4, 70 + n)
        g = ("#3a7a30", GM, "#8fd060")
        if n == 0:
            blade(im, 16, 31, 5, 0, g)
        elif n == 1:
            for x, lean, hh in ((13, -2, 8), (16, 0, 10), (19, 2, 8)):
                blade(im, x, 31, hh, lean, g, width=2)
        elif n == 2:
            for x, lean, hh in ((10, -3, 12), (13, -1, 15), (17, 1, 15), (20, 3, 12), (15, 0, 11)):
                blade(im, x, 31, hh, lean, g, width=2)
        else:
            for x, lean, hh in ((10, -5, 14), (13, -3, 17), (17, 3, 17), (20, 6, 14)):
                blade(im, x, 28, hh, lean, ("#4a8a35", "#9fbf48", "#d6c45a"), width=2, tip="#c8b050")
            paste_scaled(im, sprites["garlic"], 12, 12, (10, 20))
        put("garlic", n, im)

    # ---------------- 블루베리: 가지 → 흰 종 모양 꽃 → 푸른 열매 송이
    def twig(im, x0, y0, x1, y1):
        line(im, x0, y0, x1, y1, WOOD)
        px(im, x0, y0, WOOD_D)
    for n in range(4):
        im = new()
        soil(im, 4, 80 + n)
        if n == 0:
            twig(im, 16, 31, 16, 25)
            leaf(im, 16, 26, -1, -0.5, 3)
            leaf(im, 16, 26, 1, -0.5, 3)
        elif n == 1:
            for x, hh in ((13, 8), (16, 11), (19, 8)):
                twig(im, 16, 31, x, 31 - hh)
                leaf(im, x, 31 - hh + 2, -1, -0.5, 3)
                leaf(im, x, 31 - hh + 4, 1, -0.5, 3)
        else:
            top = 17 if n == 2 else 22
            for x, hh in ((9, top - 5), (13, top), (19, top), (23, top - 5)):
                twig(im, 16, 31, x, 31 - hh)
            blob(im, 16, 31 - top + 6, 9, top // 2.2, (GD, GM, GL), 7)
            if n == 2:
                for x, y in ((9, 16), (16, 12), (22, 17), (13, 20)):
                    px(im, x, y, "#fbfaf2")
                    px(im, x, y + 1, "#e6dfe8")
            else:
                for x, y in ((10, 16), (15, 11), (21, 15), (13, 22), (20, 22), (8, 23)):
                    dot(im, x, y, "#3a49c8", 3)
                    px(im, x, y, "#a3b2ff")
                    px(im, x + 1, y + 2, "#202a80")
                dot(im, 17, 17, "#8aa0d8", 2)
        put("blueberry", n, im)

    # ---------------- 쌀(벼): 어린 모 → 무성한 잎 → 고개 숙인 황금 이삭
    for n in range(4):
        im = new()
        soil(im, 3, 90 + n)
        g = (GD, GM, GL)
        if n == 0:
            for x, lean in ((14, -1), (16, 0), (18, 1)):
                blade(im, x, 31, 5, lean, g)
        elif n == 1:
            for x, lean in ((9, -2), (12, -1), (15, 0), (17, 0), (20, 1), (23, 2)):
                blade(im, x, 31, 9, lean, g)
        elif n == 2:
            for i, x in enumerate((7, 10, 13, 16, 19, 22, 25)):
                blade(im, x, 31, 17 + (i % 3), (-3, -2, -1, 0, 1, 2, 3)[i], g)
        else:
            for i, x in enumerate((6, 9, 12, 15, 18, 21, 24)):
                hh = 21 + (i % 3)
                lean = (-2, -1, 0, 1, 1, 2, 3)[i]
                blade(im, x, 31, hh, lean, ("#3a7a30", "#8fb040", "#c8c85a"))
                tx, ty = x + lean, 31 - hh                               # 이삭이 무거워 고개를 숙인다
                for k in range(8):
                    gx, gy = tx + k * 0.45 + 1, ty - 1 + (k * k) * 0.09
                    px(im, gx, gy, "#e8c34a")
                    px(im, gx, gy + 1, "#c79a2a")
        put("rice", n, im)
    return out
