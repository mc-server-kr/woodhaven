"""Shift+F 메뉴 시안 v2 (짙은 나무 + 크림 글자 + 초록 포인트, 금색은 서버 이름·돈에만).
6줄 상자 화면(176x222) 좌표계를 4배로 그린다. 실제 리소스팩 배경은 같은 좌표계에서 1배로 그리면 된다.
사용: python menu_mockup.py <출력 png>
"""
import random
import sys

from PIL import Image, ImageDraw, ImageFont

S = 4
W, H = 176, 222
FONT = "C:/Windows/Fonts/malgunbd.ttf"

CREAM = (240, 228, 200)
CREAM_DIM = (176, 160, 132)
GOLD = (226, 184, 84)
GREEN = (92, 176, 96)
GREEN_BG = (56, 120, 64)
GREEN_BD = (178, 236, 150)
BTN = (33, 25, 20)
BAR = (28, 20, 16)

random.seed(11)
img = Image.new("RGB", (W * S, H * S), (58, 40, 28))
d = ImageDraw.Draw(img)


def rect(x0, y0, x1, y1, fill=None, outline=None, w=1):
    d.rectangle([x0 * S, y0 * S, x1 * S - 1, y1 * S - 1], fill=fill, outline=outline, width=int(w * S))


def text(cx, cy, s, size, fill, shadow=True):
    f = ImageFont.truetype(FONT, int(size * S))
    if shadow:
        d.text((cx * S + S * 0.5, cy * S + S * 0.5), s, font=f, fill=(0, 0, 0), anchor="mm")
    d.text((cx * S, cy * S), s, font=f, fill=fill, anchor="mm")


# ---- 나무 판자 바탕: 가로 판자 + 엇갈린 이음매 + 결 노이즈
PLANK = 11
for row in range(0, H, PLANK):
    tone = random.randint(-7, 7)
    base = (58 + tone, 40 + tone, 28 + tone)
    rect(0, row, W, min(H, row + PLANK), fill=base)
    d.line([(0, row * S), (W * S, row * S)], fill=(34, 23, 16), width=S)
    cut = random.randint(20, W - 20)
    d.line([(cut * S, row * S), (cut * S, (row + PLANK) * S)], fill=(40, 28, 19), width=S)
for _ in range(14000):
    x, y = random.randrange(W * S), random.randrange(H * S)
    v = random.randint(-9, 9)
    p = img.getpixel((x, y))
    img.putpixel((x, y), tuple(max(0, min(255, c + v)) for c in p))

# ---- 프레임: 바깥은 어두운 나무 테두리, 금색은 얇은 한 줄만
rect(0, 0, W, H, outline=(30, 20, 14), w=3)
rect(3, 3, W - 3, H - 3, outline=GOLD, w=1)

# ---- 헤더: 테두리 없는 어두운 띠. 서버 이름만 금색
rect(10, 8, W - 10, 31, fill=BAR)
text(W / 2, 17, "WOODHAVEN", 9.5, GOLD)
text(W / 2, 26, "메뉴", 5.2, CREAM_DIM, shadow=False)
# 닫기: 우측 상단 작은 ×
for a, b in (((-2.5, -2.5), (2.5, 2.5)), ((-2.5, 2.5), (2.5, -2.5))):
    cx, cy = W - 17, 15
    d.line([((cx + a[0]) * S, (cy + a[1]) * S), ((cx + b[0]) * S, (cy + b[1]) * S)], fill=CREAM_DIM, width=int(1.3 * S))


# ---- 마인크래프트 아이템풍 16x16 픽셀 아이콘
class Sprite:
    def __init__(self):
        self.px = {}

    def put(self, x, y, c):
        self.px[(x, y)] = c

    @staticmethod
    def rows(rows, pal):
        s = Sprite()
        for y, r in enumerate(rows):
            for x, ch in enumerate(r):
                if ch != ".":
                    s.put(x, y, pal[ch])
        return s

    def draw(self, ix, iy):
        for (x, y), c in self.px.items():
            d.rectangle([(ix + x) * S, (iy + y) * S, (ix + x + 1) * S - 1, (iy + y + 1) * S - 1], fill=c)
        # 1픽셀 어두운 윤곽 (마크 아이템처럼)
        for (x, y) in list(self.px):
            for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                if (x + dx, y + dy) not in self.px and 0 <= x + dx < 16 and 0 <= y + dy < 16:
                    d.rectangle([(ix + x + dx) * S, (iy + y + dy) * S, (ix + x + dx + 1) * S - 1, (iy + y + dy + 1) * S - 1],
                                fill=(18, 12, 9))


def tree():
    return Sprite.rows([
        "", "....gGGGGg", "...gGGGGGGg", "..gGGGgGGGGg", "..GGGGGGGgGG", "..GgGGGGGGGG", "..GGGGGGGGgG",
        "...GGgGGGGg", "....gGGGGg", "......BB", "......Bb", "......BB", "......bB", ".....BBBB"],
        {"G": (88, 168, 84), "g": (52, 112, 56), "B": (128, 86, 48), "b": (88, 58, 32)})


def house():
    return Sprite.rows([
        "", "", "......RR", ".....RRRR", "....RRRRRR", "...RRRRRRRR", "..RRRRRRRRRR", ".rRRRRRRRRRRr",
        "..WWWWWWWWWW", "..WWYWDDWYWW", "..WWWWDDWWWW", "..WwWWDDWWwW", "..wwwwDDwwww"],
        {"R": (196, 76, 64), "r": (132, 46, 42), "W": (232, 214, 176), "w": (190, 170, 134),
         "Y": (118, 176, 226), "D": (112, 72, 42)})


def emerald():
    return Sprite.rows([
        "", "", "......eEEe", ".....eELLEe", "....eELLEEEe", "...eELLEEEEEe", "...eEEEEEEEEe", "...eEEEEEEEEe",
        "....eEEEEEEe", ".....eEEEEe", "......eEEe", ".......ee"],
        {"E": (64, 204, 104), "e": (26, 116, 56), "L": (176, 250, 196)})


def sword():
    s = Sprite()
    for i in range(9):
        s.put(5 + i, 10 - i, (228, 234, 242))
        s.put(6 + i, 10 - i, (150, 160, 182))
    s.put(14, 1, (228, 234, 242))
    for k in range(5):
        s.put(2 + k, 9 + k, GOLD)
    s.put(3, 12, (128, 86, 48))
    s.put(2, 13, (128, 86, 48))
    s.put(1, 14, GOLD)
    return s


def ingots():
    return Sprite.rows([
        "", "", "", "", "....LLLLLLLL", "...LYYYYYYYL", "..LYYYYYYYYL", "..OOOOOOOOOO", "..OYYYYYYYYo",
        "..OYYYYYYYYo", "..oooooooooo"],
        {"L": (255, 234, 148), "Y": (242, 192, 72), "O": (214, 150, 40), "o": (150, 100, 28)})


def bin_():
    s = Sprite()
    for x in range(3, 13):
        s.put(x, 3, (206, 212, 226))
        s.put(x, 4, (170, 176, 192))
    for x in range(6, 10):
        s.put(x, 2, (104, 110, 126))
    for y in range(5, 14):
        for x in range(4, 12):
            s.put(x, y, (104, 110, 126) if x in (6, 9) else (150, 156, 172))
    for x in range(4, 12):
        s.put(x, 13, (70, 74, 90))
    return s


def head(s, x0, y0, hair, skin):
    pat = ["hhhhhhhh", "hhhhhhhh", "hKKKKKKh", "KWIKKIWK", "KKKKKKKK", "KKKmmKKK", "KKKKKKKK"]
    pal = {"h": hair, "K": skin, "W": (240, 240, 240), "I": (60, 80, 150), "m": (170, 100, 90)}
    for y, r in enumerate(pat):
        for x, ch in enumerate(r):
            s.put(x0 + x, y0 + y, pal[ch])


def friends():
    s = Sprite()
    head(s, 0, 5, (96, 64, 36), (214, 160, 120))
    head(s, 8, 6, (200, 160, 60), (196, 140, 100))
    return s


def book():
    s = Sprite()
    for y in range(2, 14):
        for x in range(3, 13):
            s.put(x, y, (140, 92, 52))
    for y in range(2, 14):
        s.put(3, y, (96, 60, 32))
        s.put(4, y, (96, 60, 32))
    for y in range(3, 13):
        s.put(12, y, (236, 226, 196))
    for y in range(5, 9):
        for x in range(6, 11):
            s.put(x, y, (236, 226, 196))
    for y in range(13, 16):
        s.put(9, y, GREEN)
    return s


def trophy():
    s = Sprite()
    for y, w in zip(range(2, 8), (5, 5, 4, 4, 3, 3)):
        for x in range(8 - w, 8 + w):
            s.put(x, y, (255, 236, 150) if x == 8 - w + 1 else (240, 196, 70))
    for p in ((1, 3), (1, 4), (1, 5), (2, 3), (2, 5)):
        s.put(*p, (214, 150, 40))
        s.put(15 - p[0], p[1], (214, 150, 40))
    for y in (8, 9, 10):
        s.put(7, y, (214, 150, 40))
        s.put(8, y, (214, 150, 40))
    for x in range(4, 12):
        s.put(x, 11, (214, 150, 40))
        s.put(x, 12, (128, 86, 48))
    return s


# ---- 버튼 9개: 이동 기능이 첫 줄에
BUTTONS = [
    ("야생", tree, 6), ("집", house, 6), ("상점", emerald, 6),
    ("숙련도", sword, 6), ("소지금", ingots, 6), ("아이템 버리기", bin_, 5),
    ("친구에게 이동", friends, 5), ("도움말", book, 6), ("랭킹", trophy, 6),
]
SELECTED = 3  # 마우스를 올린 버튼 예시 (숙련도)
bw, bh, gx, gy = 46, 44, 7, 6
x0, y0 = 14, 38
for i, (label, make, fsize) in enumerate(BUTTONS):
    r, c = divmod(i, 3)
    bx, by = x0 + c * (bw + gx), y0 + r * (bh + gy)
    if i == SELECTED:
        rect(bx, by, bx + bw, by + bh, fill=GREEN_BG)
        rect(bx, by, bx + bw, by + bh, outline=GREEN_BD, w=1.5)
    else:
        rect(bx, by, bx + bw, by + bh, fill=BTN)
    make().draw(bx + (bw - 16) / 2, by + 6)
    text(bx + bw / 2, by + bh - 8, label, fsize, CREAM)

# ---- 하단 정보 바: 테두리 없이. 돈은 금색, 레벨은 초록
rect(14, 196, W - 14, 214, fill=BAR)
ingot = ingots()
ox, oy = 18, 198
for (x, y), c in ingot.px.items():  # 작은 금괴 아이콘 (절반 크기)
    d.rectangle([(ox + x * 0.5) * S, (oy + (y - 3) * 0.5) * S, (ox + x * 0.5 + 0.5) * S, (oy + (y - 3) * 0.5 + 0.5) * S], fill=c)
text(62, 205, "소지금 4,190원", 6, GOLD, shadow=False)
text(139, 205, "Lv. 50 곡괭이", 5.4, GREEN, shadow=False)

img.save(sys.argv[1])
print("saved", img.size)
