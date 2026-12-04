"""작물 성장 단계 그림 v2: 9작물 x 4단계 = 36장 (32x32, 십자 평면 모델용 납작한 그림).
구분이 잘 되도록 작물마다 모양(키, 폭, 잎 모양)과 색 포인트를 확실히 다르게 그렸다.
 - 토마토: 지지대에 감긴 키 큰 덩굴, 노란 꽃 -> 초록 열매 -> 빨간 토마토
 - 양배추: 낮고 넓은 푸른 로제트 -> 둥근 큰 통
 - 옥수수: 가장 큰 줄기, 휘어진 긴 잎, 꼭대기 수염, 노란 알이 보이는 옥수수
 - 양파: 흰 밑동 + 속이 빈 초록 대롱 -> 금갈색 둥근 알뿌리
 - 딸기: 낮은 세 잎 덤불, 흰 꽃 -> 빨간 딸기
 - 블루베리: 갈색 가지 -> 둥근 덤불, 파란 열매
 - 마늘: 납작한 칼날 잎, 꼬불꼬불한 꽃대 -> 보라빛 흰 알뿌리
 - 고추: 곧은 줄기 덤불, 하얀 꽃 -> 길쭉한 빨간 고추
 - 쌀(벼): 물 고인 논에 가는 풀 -> 고개 숙인 황금 이삭
실행: python crop_flat2.py [미리보기.png]   빌드: build_pack.py 가 stages() 로 36장을 덮어쓴다"""
import math
import random
import sys

from PIL import Image, ImageDraw

W = 32
CROPS = ["tomato", "cabbage", "corn", "onion", "strawberry", "blueberry", "garlic", "pepper", "rice"]

GD, GM, GL, GY = "#2c6a28", "#4aa238", "#86d052", "#c0d060"        # 초록(어두움~노랑기)
BLUE_D, BLUE_M, BLUE_L = "#2f7a5a", "#4fae80", "#a8e2c0"             # 양배추 푸른 초록
SOIL, SOIL_D = "#5a3b22", "#3e2916"
WOOD, WOOD_D = "#a27a40", "#70502a"


def col(c):
    c = c.lstrip("#")
    return tuple(int(c[i:i + 2], 16) for i in (0, 2, 4)) + (255,)


class Pad:
    def __init__(self):
        self.img = Image.new("RGBA", (W, W), (0, 0, 0, 0))
        self.d = ImageDraw.Draw(self.img)

    def px(self, x, y, c):
        if 0 <= x < W and 0 <= y < W:
            self.img.putpixel((int(x), int(y)), col(c))

    def rect(self, x0, y0, x1, y1, c):
        self.d.rectangle([x0, y0, x1, y1], fill=col(c))

    def ell(self, cx, cy, rx, ry, c, o=None):
        self.d.ellipse([cx - rx, cy - ry, cx + rx, cy + ry], fill=col(c), outline=col(o) if o else None)

    def line(self, pts, c, w=1):
        self.d.line(pts, fill=col(c), width=w)

    def poly(self, pts, c):
        self.d.polygon(pts, fill=col(c))

    def leaf(self, x, y, ang, ln, wd, c, rib=None):
        """(x,y)에서 각도 ang(도, 0=오른쪽, 90=아래, -90=위) 방향으로 길이 ln, 폭 wd 인 잎"""
        a = math.radians(ang)
        dx, dy = math.cos(a), math.sin(a)
        nx, ny = -dy, dx
        mx, my = x + dx * ln * 0.55, y + dy * ln * 0.55
        pts = [(x, y), (mx + nx * wd / 2, my + ny * wd / 2), (x + dx * ln, y + dy * ln), (mx - nx * wd / 2, my - ny * wd / 2)]
        self.d.polygon(pts, fill=col(c))
        if rib:
            self.d.line([(x, y), (x + dx * ln * 0.9, y + dy * ln * 0.9)], fill=col(rib))

    def soil(self, wide=14):
        rnd = random.Random(7)
        for x in range(16 - wide, 16 + wide):
            self.px(x, 31, SOIL if rnd.random() < 0.7 else SOIL_D)
        for x in range(16 - wide + 3, 16 + wide - 3):
            if rnd.random() < 0.35:
                self.px(x, 30, SOIL_D)


def star_flower(p, x, y, petal="#ffffff", core="#f2c230"):
    for dx, dy in ((0, -1), (1, 0), (0, 1), (-1, 0)):
        p.px(x + dx, y + dy, petal)
    p.px(x, y, core)


# ------------------------------------------------------------------ 토마토: 지지대에 감긴 키 큰 덩굴
def tomato(n):
    p = Pad()
    p.soil(6)
    if n == 0:
        p.line([(16, 31), (16, 25)], GM)
        p.ell(13, 25, 3, 2, GL)
        p.ell(19, 25, 3, 2, GL)
        p.px(16, 24, "#c05a4a")
        return p.img
    h = [0, 17, 27, 28][n]
    top = 31 - h
    p.line([(10, 31), (10, max(2, top - 2))], WOOD_D)       # 지지대
    p.line([(11, 31), (11, max(2, top - 2))], WOOD)
    p.line([(16, 31), (16, top)], GM, 2)
    for i, y in enumerate(range(top + 2, 30, 3)):
        side = -1 if i % 2 == 0 else 1
        p.leaf(16, y, 180 if side < 0 else 0, 7, 4, GM if i % 2 else GD, GL)
        p.leaf(16, y + 1, 150 if side < 0 else 30, 5, 3, GL)
    if n == 2:
        star_flower(p, 21, top + 4, "#ffe14a", "#c08a00")
        star_flower(p, 7, top + 11, "#ffe14a", "#c08a00")
        p.ell(21, 17, 2, 2, "#8fc24a")
        p.ell(8, 21, 2, 2, "#8fc24a")
    if n == 3:
        for x, y in ((8, 14), (22, 10), (21, 20), (7, 24)):
            p.line([(x, y - 3), (x + (3 if x < 16 else -3), y - 4)], GD)
            p.ell(x, y, 3, 3, "#d8342b", "#8f1d18")
            p.px(x - 1, y - 1, "#ff8d80")
    return p.img


# ------------------------------------------------------------------ 양배추: 낮고 넓은 푸른 로제트 -> 둥근 큰 통
def cabbage(n):
    p = Pad()
    p.soil(11)
    if n == 0:
        for x, y in ((12, 27), (19, 27), (16, 25)):
            p.ell(x, y, 3, 2, BLUE_M, BLUE_D)
        return p.img
    if n == 1:
        for x, y, rx in ((9, 26, 5), (23, 26, 5), (16, 22, 6), (13, 27, 5), (19, 27, 5)):
            p.ell(x, y, rx, 3, BLUE_M, BLUE_D)
        p.ell(16, 24, 3, 2, BLUE_L)
        return p.img
    if n == 2:
        for x, y, rx, ry in ((6, 25, 6, 4), (26, 25, 6, 4), (16, 17, 8, 6), (11, 24, 7, 5), (21, 24, 7, 5)):
            p.ell(x, y, rx, ry, BLUE_M, BLUE_D)
        p.ell(16, 21, 6, 5, BLUE_L, BLUE_M)
        return p.img
    # 3: 큰 통
    for x, y, rx, ry in ((5, 26, 6, 4), (27, 26, 6, 4), (9, 22, 7, 6), (23, 22, 7, 6)):
        p.ell(x, y, rx, ry, BLUE_D, "#1f5a40")
    p.ell(16, 19, 11, 11, BLUE_M, BLUE_D)
    p.ell(16, 18, 8, 8, BLUE_L, BLUE_M)
    p.line([(16, 10), (16, 26)], BLUE_M)
    p.line([(10, 18), (22, 18)], BLUE_M)
    p.ell(13, 14, 2, 2, "#ddf6d8")
    return p.img


# ------------------------------------------------------------------ 옥수수: 가장 큰 줄기, 휘어진 긴 잎, 수염, 노란 옥수수
def corn(n):
    p = Pad()
    p.soil(7)
    if n == 0:
        p.line([(16, 31), (16, 24)], GM, 2)
        p.px(15, 23, "#f2c230")
        p.px(16, 23, "#f2c230")
        p.px(17, 23, "#f2c230")
        return p.img
    if n == 1:
        for a, ln in ((-80, 13), (-120, 11), (-55, 11)):
            p.leaf(16, 31, a, ln, 3, GM, GL)
        p.line([(16, 31), (16, 20)], GM)
        return p.img
    top = 3 if n == 2 else 1
    p.line([(16, 31), (16, top)], GM, 2)
    p.line([(17, 31), (17, top)], GD)
    for i, y in enumerate(range(top + 6, 31, 5)):
        if i % 2 == 0:
            p.leaf(16, y, -150, 12, 4, GM, GL)
            p.leaf(16, y - 3, -165, 9, 3, GL)
        else:
            p.leaf(16, y, -30, 12, 4, GM, GL)
            p.leaf(16, y - 3, -15, 9, 3, GL)
    if n == 2:
        p.px(15, 2, "#c8d060")
        p.px(16, 1, "#c8d060")
        p.px(17, 2, "#c8d060")
    if n == 3:
        for dx in (-3, -1, 1, 3):  # 수염(꼭대기 꽃술)
            p.line([(16, 4), (16 + dx * 2, 0)], "#d8c070")
        for x, y, sd in ((8, 15, -1), (24, 20, 1)):  # 옥수수 두 개
            p.ell(x, y, 3, 7, "#7fb24a", "#4a7a2a")
            p.rect(x - 1, y - 7, x + 1, y - 2, "#f2c12e")
            p.px(x, y - 7, "#ffe27a")
            p.line([(x, y - 8), (x + sd * 2, y - 10)], "#d8c070")
    return p.img


# ------------------------------------------------------------------ 양파: 흰 밑동 + 속 빈 초록 대롱 -> 금갈색 알뿌리
def onion(n):
    p = Pad()
    p.soil(9)
    if n == 0:
        p.line([(16, 31), (16, 22)], GL, 2)
        p.px(16, 31, "#efe6cf")
        p.px(15, 31, "#efe6cf")
        return p.img
    if n == 1:
        for x, h in ((12, 14), (15, 17), (18, 17), (21, 13)):
            p.line([(x, 31), (x + (-1 if x < 16 else 1), 31 - h)], GL, 2)
        p.ell(16, 30, 4, 1, "#efe6cf")
        return p.img
    if n == 2:
        for x, h, bend in ((10, 18, -2), (14, 22, -1), (18, 22, 1), (22, 18, 2)):
            p.line([(x, 28), (x + bend, 31 - h)], GM, 2)
        p.ell(16, 29, 5, 3, "#e6c27a", "#b98a40")
        p.px(14, 28, "#fff1c8")
        return p.img
    for x, h, bend in ((8, 16, -6), (13, 20, -4), (19, 20, 4), (24, 16, 6)):  # 쓰러지며 노랗게 마른 대
        p.line([(x, 27), (x + bend // 2, 31 - h)], GY, 2)
        p.line([(x + bend // 2, 31 - h), (x + bend, 31 - h + 3)], "#d8c050", 2)
    p.ell(16, 26, 7, 6, "#d9a441", "#9a6a20")
    p.poly([(16, 17), (14, 21), (18, 21)], "#d9a441")
    p.px(13, 24, "#ffe08a")
    p.px(14, 23, "#ffe08a")
    for x in range(12, 21, 2):
        p.px(x, 31, "#e8dcc0")
    return p.img


# ------------------------------------------------------------------ 딸기: 낮은 세 잎 덤불, 흰 꽃 -> 빨간 딸기
def strawberry(n):
    p = Pad()
    p.soil(11)

    def trefoil(x, y, s, c=GM):
        for dx in (-s, 0, s):
            p.ell(x + dx, y - (1 if dx == 0 else 0), max(2, s - 0), max(2, s - 1), c, GD)
        p.px(x, y + 2, GD)

    if n == 0:
        trefoil(16, 27, 2, GL)
        return p.img
    if n == 1:
        trefoil(10, 27, 3)
        trefoil(21, 27, 3)
        trefoil(16, 23, 3, GL)
        return p.img
    for x, y in ((6, 26), (13, 24), (21, 24), (27, 26), (16, 20), (10, 21), (23, 21)):
        trefoil(x, y, 3, GM if (x + y) % 2 else GL)
    if n == 2:
        for x, y in ((7, 18), (15, 14), (24, 17), (20, 11)):
            p.line([(x, y + 4), (x, y + 1)], GD)
            star_flower(p, x, y)
    else:
        for x, y in ((6, 25), (13, 20), (22, 20), (27, 25), (17, 27)):
            p.poly([(x - 3, y - 3), (x + 3, y - 3), (x, y + 4)], "#d8242f")
            p.ell(x, y - 2, 3, 2, "#d8242f")
            p.px(x - 1, y - 2, "#ffd84a")
            p.px(x + 1, y, "#ffd84a")
            p.px(x, y - 4, GD)
            p.px(x - 1, y - 4, GM)
            p.px(x + 1, y - 4, GM)
    return p.img


# ------------------------------------------------------------------ 블루베리: 갈색 가지 -> 둥근 덤불, 파란 열매
def blueberry(n):
    p = Pad()
    p.soil(8)
    if n == 0:
        p.line([(16, 31), (16, 25)], WOOD_D)
        p.ell(14, 25, 2, 1, GM)
        p.ell(18, 24, 2, 1, GM)
        p.px(16, 23, "#f090c0")
        return p.img
    if n == 1:
        p.line([(16, 31), (16, 17)], WOOD_D, 2)
        for x, y in ((13, 22), (19, 20), (14, 18), (18, 25), (16, 16)):
            p.ell(x, y, 2, 1, GM, GD)
        return p.img
    p.line([(16, 31), (16, 20)], WOOD_D, 3)
    p.line([(16, 24), (9, 18)], WOOD_D)
    p.line([(16, 24), (23, 18)], WOOD_D)
    r = 9
    p.ell(16, 15, r, r, GD)
    p.ell(14, 14, 7, 7, GM)
    p.ell(12, 12, 4, 3, GL)
    if n == 2:
        for x, y in ((11, 17), (20, 12), (17, 19), (9, 13)):
            p.px(x, y, "#fde6f0")
            p.px(x, y + 1, "#f090c0")
    else:
        for x, y in ((9, 14), (13, 19), (20, 14), (23, 18), (16, 11), (18, 20), (12, 9), (21, 8)):
            p.ell(x, y, 2, 2, "#3946c9", "#1c2478")
            p.px(x - 1, y - 1, "#9fb0ff")
    return p.img


# ------------------------------------------------------------------ 마늘: 납작한 칼날 잎, 꼬불한 꽃대 -> 보라빛 흰 알뿌리
def garlic(n):
    p = Pad()
    p.soil(9)
    if n == 0:
        p.leaf(15, 31, -100, 10, 2, "#79b855")
        p.leaf(17, 31, -80, 10, 2, "#79b855")
        p.px(15, 31, "#b89ac0")
        p.px(16, 31, "#b89ac0")
        p.px(17, 31, "#b89ac0")
        return p.img
    if n == 1:
        for x, a, ln in ((12, -105, 15), (15, -95, 18), (18, -85, 18), (21, -75, 15)):
            p.leaf(x, 31, a, ln, 4, "#79b855", "#a8dc80")
        p.rect(13, 30, 20, 31, "#c9b2d0")
        return p.img
    for x, a, ln in ((9, -112, 17), (13, -100, 21), (19, -80, 21), (23, -68, 17)):
        p.leaf(x, 31, a, ln, 4, "#6aae48" if n == 2 else "#b8c458", "#a8dc80")
    # 꼬불한 꽃대
    pts = [(16, 31), (16, 22), (18, 18), (15, 14), (17, 10)]
    p.line(pts, "#4a8a2c", 2)
    if n == 2:
        p.ell(17, 8, 2, 3, "#8cc060")
    else:
        p.ell(17, 7, 4, 4, "#f2ecf6", "#b89ac0")
        for dx, dy in ((-3, 2), (3, 2), (0, -3)):
            p.px(17 + dx, 7 + dy, "#b89ac0")
        p.ell(16, 28, 6, 4, "#e9dff0", "#b89ac0")  # 땅 위로 보이는 알뿌리
        for x in (13, 16, 19):
            p.line([(x, 25), (x, 31)], "#b89ac0")
    return p.img


# ------------------------------------------------------------------ 고추: 곧은 줄기 덤불, 하얀 꽃 -> 길쭉한 빨간 고추
def pepper(n):
    p = Pad()
    p.soil(7)
    if n == 0:
        p.line([(16, 31), (16, 26)], "#7a4a8a")
        p.ell(14, 25, 3, 2, "#2f7a30", "#1d4a1e")
        p.ell(19, 25, 3, 2, "#2f7a30", "#1d4a1e")
        return p.img
    h = [0, 16, 24, 25][n]
    top = 31 - h
    p.line([(16, 31), (16, top)], "#3f7a30", 2)
    for i, y in enumerate(range(top + 1, 30, 3)):
        side = -1 if i % 2 == 0 else 1
        p.leaf(16, y, 180 if side < 0 else 0, 8, 5, "#2f7a30" if i % 2 else "#3f9a38", "#6fd060")
        p.leaf(16, y + 1, 145 if side < 0 else 35, 5, 3, "#4fb248")
    if n == 2:
        for x, y in ((9, top + 9), (22, top + 5)):
            star_flower(p, x, y)
            p.px(x, y + 2, "#2f7a30")
        for x, y in ((8, 23), (23, 20)):
            p.line([(x, y - 1), (x, y + 5)], "#4fb248", 2)
    if n == 3:
        for x, y, s in ((8, 12, 1), (24, 9, -1), (7, 21, 1), (24, 19, -1), (15, 4, 1)):
            p.line([(x, y), (x + s, y + 7)], "#d8261c", 3)
            p.line([(x + s, y + 7), (x + 2 * s, y + 9)], "#a81810", 2)
            p.px(x, y - 1, "#2f7a30")
            p.px(x - 1, y + 1, "#ff9080")
    return p.img


# ------------------------------------------------------------------ 쌀(벼): 물 고인 논, 가는 풀 -> 고개 숙인 황금 이삭
def rice(n):
    p = Pad()
    water, water_l = "#5faee0", "#a8d8f5"
    # 논물
    for x in range(2, 30):
        p.px(x, 31, water)
        if x % 3 == 0:
            p.px(x, 30, water_l)
    if n == 0:
        for x in (10, 12, 14, 16, 18, 20, 22):
            p.line([(x, 30), (x + (x - 16) // 3, 21 + (x % 3))], GL)
        return p.img
    if n == 1:
        for x in range(7, 26, 2):
            p.line([(x, 30), (x + (x - 16) // 3, 17 + (x % 3))], GM)
        return p.img
    for x in range(5, 28, 2):
        h = 22 + (x % 3) * 2
        sway = (x - 16) // 3
        top = 31 - h
        p.line([(x, 30), (x + sway, top)], GM if n == 2 else "#a8b84a")
        if n == 2:
            p.line([(x + sway, top), (x + sway + 2, top + 3)], GL)
        else:  # 고개 숙인 황금 이삭
            p.line([(x + sway, top), (x + sway + 3, top + 2), (x + sway + 4, top + 6)], "#e8c34a", 2)
            p.px(x + sway + 4, top + 7, "#f6dc7a")
            p.px(x + sway + 3, top + 5, "#c79a2a")
    return p.img


MAKERS = {"tomato": tomato, "cabbage": cabbage, "corn": corn, "onion": onion, "strawberry": strawberry,
          "blueberry": blueberry, "garlic": garlic, "pepper": pepper, "rice": rice}


def stages():
    """{'tomato_stage0': 이미지, ...} 36장"""
    return {f"{c}_stage{n}": MAKERS[c](n) for c in CROPS for n in range(4)}


def sheet(path, S=5):
    bg = (150, 205, 235, 255)
    img = Image.new("RGBA", (4 * W * S + 6, len(CROPS) * W * S), bg)
    for r, c in enumerate(CROPS):
        for n in range(4):
            im = MAKERS[c](n).resize((W * S, W * S), Image.NEAREST)
            img.alpha_composite(im, (n * W * S + 6, r * W * S))
    img.save(path)


if __name__ == "__main__":
    out = sys.argv[1] if len(sys.argv) > 1 else "crops_v2_preview.png"
    sheet(out)
    print("saved", out, len(stages()))
