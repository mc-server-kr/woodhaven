"""강화대·열쇠 제작대 화면 시안 (menu_mockup.py 와 같은 나무 + 크림 + 초록 스타일).
사용: python menu_mockup_enhance.py  → mockups/ 에 png 6장
"""
import random
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

S = 4
W, H = 176, 136
FONT = "C:/Windows/Fonts/malgunbd.ttf"
CREAM, DIM, GOLD, GREEN, RED = (240, 228, 200), (176, 160, 132), (226, 184, 84), (92, 176, 96), (214, 96, 84)
GREEN_BG, GREEN_BD, BTN, BAR = (56, 120, 64), (178, 236, 150), (33, 25, 20), (28, 20, 16)
OUT = Path(__file__).parent / "mockups"


class Canvas:
    def __init__(self, title, sub):
        random.seed(11)
        self.img = Image.new("RGB", (W * S, H * S), (58, 40, 28))
        self.d = ImageDraw.Draw(self.img)
        for y in range(0, H, 11):  # 나무 판자 결
            self.rect(0, y, W, y + 11, outline=(46, 32, 22), w=0.5)
            for _ in range(40):
                x = random.randint(0, W - 2)
                self.rect(x, y + random.randint(1, 9), x + random.randint(2, 6), y + 10, fill=(64 + random.randint(-6, 6), 44, 31))
        self.rect(1, 1, W - 1, H - 1, outline=GOLD, w=1)
        self.rect(10, 8, W - 10, 28, fill=BAR)
        self.text(W / 2, 16, title, 9, GOLD)
        self.text(W / 2, 24, sub, 4.6, DIM, shadow=False)

    def rect(self, x0, y0, x1, y1, fill=None, outline=None, w=1):
        self.d.rectangle([x0 * S, y0 * S, x1 * S - 1, y1 * S - 1], fill=fill, outline=outline, width=max(1, int(w * S)))

    def text(self, cx, cy, s, size, fill, shadow=True):
        f = ImageFont.truetype(FONT, int(size * S))
        if shadow:
            self.d.text((cx * S + S * .5, cy * S + S * .5), s, font=f, fill=(0, 0, 0), anchor="mm")
        self.d.text((cx * S, cy * S), s, font=f, fill=fill, anchor="mm")

    def px(self, ox, oy, rows, pal, u=1.0):
        for y, r in enumerate(rows):
            for x, ch in enumerate(r):
                if ch in pal:
                    self.rect(ox + x * u, oy + y * u, ox + (x + 1) * u, oy + (y + 1) * u, fill=pal[ch])

    def button(self, x, y, w, h, icon, label, lines=(), selected=False, locked=False):
        self.rect(x, y, x + w, y + h, fill=GREEN_BG if selected else BTN)
        if selected:
            self.rect(x, y, x + w, y + h, outline=GREEN_BD, w=1.5)
        if icon:
            icon(self, x + (w - 16) / 2, y + 4)
        self.text(x + w / 2, y + 27, label, 5.4 if len(label) < 9 else 4.4, DIM if locked else CREAM)
        for i, (t, c) in enumerate(lines):
            self.text(x + w / 2, y + 33 + i * 5.2, t, 3.7, c, shadow=False)

    def back(self):
        self.rect(10, 112, 40, 128, fill=BTN)
        self.text(25, 120, "← 뒤로", 5, CREAM)

    def save(self, name):
        OUT.mkdir(exist_ok=True)
        self.img.save(OUT / name)
        print("saved", name)


# ---- 16x16 아이콘
def anvil(c, x, y):
    c.px(x, y, ["", "", "..GGGGGGGGGG", ".GGGGGGGGGGGG", "...GGGGGGGG", "....GGGGGG", ".....GGGG", ".....GGGG", "....GGGGGG", "...GGGGGGGG"],
         {"G": (150, 156, 172)})
    c.px(x, y, ["", "", "..LLLLLLLLLL"], {"L": (206, 212, 226)})


def gun(c, x, y):
    c.px(x, y, ["", "", "", "..KKKKKKKKKKK", "..KDDDDDDDDDKK", "..KKKKKKKKKK", "....KK.KK", "....KK", "....KK"],
         {"K": (80, 86, 100), "D": (130, 136, 150)})


def stone(color, hi):
    def f(c, x, y):
        c.px(x, y, ["", "...HHH", "..HCCCCH", ".HCCCCCCH", ".HCCCCCCH", "..HCCCCH", "...HHH"], {"C": color, "H": hi})
    return f


def key(color):
    def f(c, x, y):
        c.px(x, y, ["", "..KKK", ".KK.KK", ".KK.KK", "..KKK", "...K", "...KK", "...K", "...KK"], {"K": color})
    return f


def tree(c, x, y):
    c.px(x, y, ["", "...GGGG", "..GGGGGG", ".GGGGGGGG", ".GGGGGGGG", "..GGGGGG", "....TT", "....TT", "....TT"],
         {"G": (80, 160, 84), "T": (110, 76, 44)})


def ice(c, x, y):
    c.px(x, y, ["", ".....C", "....CCC", "...CCWCC", "..CCCWCCC", "...CCWCC", "....CCC", ".....C"], {"C": (150, 214, 240), "W": (230, 250, 255)})


def sun(c, x, y):
    c.px(x, y, ["", "...GG", "..GGGG", ".GGGGGG", ".GGGGGG", "..GGGG", "...GG"], {"G": (236, 188, 70)})


def ok(t):
    return (t, GREEN)


def no(t):
    return (t, RED)


def note(t):
    return (t, DIM)


# 1) 강화대 첫 화면
c = Canvas("강화대", "무엇을 할까요?")
c.button(20, 42, 60, 62, anvil, "강화", [note("손에 든 총을"), note("+5까지 강화"), ok("지금: 라이플 +2")], selected=True)
c.button(96, 42, 60, 62, stone((90, 200, 230), (190, 240, 250)), "강화석", [note("보스 재료로"), note("강화석 만들기"), ok("하급 3 · 중급 1 · 상급 0")])
c.save("1_enhance_hub.png")

# 2) 강화 화면
c = Canvas("강화", "손에 든 총을 +5까지 올려요")
c.button(12, 40, 46, 60, gun, "라이플 +2", [note("다음 +3"), ok("성공 80%")])
c.button(65, 40, 46, 60, anvil, "강화하기", [ok("+2 → +3"), note("강화석 1개 사용")], selected=True)
c.button(118, 40, 46, 60, stone((236, 150, 60), (255, 214, 140)), "강화석 [중급]", [ok("보유 1개"), note("성공·실패 모두 소모")])
c.back()
c.text(130, 120, "실패해도 단계는 그대로 · 연속 실패 시 확률 +10%", 3.7, DIM, shadow=False)
c.save("2_enhance_upgrade.png")

# 3) 강화석 만들기
c = Canvas("강화석 만들기", "보스 재료로 만들어요")
c.button(12, 40, 46, 66, stone((90, 200, 230), (190, 240, 250)), "하급", [ok("고목의 심재 3/3"), ok("돈 300원"), note("보유 3개")], selected=True)
c.button(65, 40, 46, 66, stone((236, 150, 60), (255, 214, 140)), "중급", [ok("정수 2/2"), ok("돈 1,000원"), note("보유 1개")])
c.button(118, 40, 46, 66, stone((196, 120, 230), (240, 200, 255)), "상급", [no("유물 0/1"), ok("정수 2/2"), no("돈 3,000원")])
c.back()
c.save("3_enhance_stones.png")

# 4) 열쇠 제작대 첫 화면: 보스 고르기
c = Canvas("열쇠 제작대", "어느 보스의 열쇠를 만들까요?")
c.button(20, 42, 60, 62, tree, "뿌리의 수호자", [ok("보통 열쇠 2개"), note("어려움 0 · 지옥 0"), ok("클리어: 보통")], selected=True)
c.button(96, 42, 60, 62, ice, "서리 거인", [no("잠김"), note("뿌리의 수호자"), note("[보통]을 먼저 깨기")], locked=True)
c.save("4_key_hub.png")

# 5) 보스별 열쇠 제작 화면
for fname, title, icon, rows in (
    ("5a_key_root_guardian.png", "뿌리의 수호자 열쇠", tree, [
        [ok("고목의 심재 5/5"), ok("돈 500원"), note("보유 2개")],
        [ok("고목의 심재 10/10"), ok("열쇠 조각 3/3"), note("돈 1,000원"), no("잠김")],
        [no("고목의 심재 5/15"), no("조각 0/6 · 정수 0/2"), no("잠김")]]),
    ("5b_key_frost_giant.png", "서리 거인 열쇠", ice, [
        [ok("서리 결정 5/5"), ok("돈 800원"), note("보유 0개")],
        [no("잠김: 보통을 먼저 깨기")],
        [no("잠김")]]),
):
    c = Canvas(title, "단계를 골라 열쇠를 만들어요")
    names = [("[보통]", (92, 176, 96)), ("[어려움]", (226, 184, 84)), ("[지옥]", (214, 96, 84))]
    for i, (n, col) in enumerate(names):
        c.button(12 + i * 53, 40, 46, 66, key(col), n, rows[i], selected=(i == 0), locked=(i > 0 and fname.startswith("5b")))
    c.back()
    c.save(fname)
