"""Shift+F 메뉴 배경 이미지 (6줄 상자 화면 176x222에 정확히 맞춘다) → 256x256 PNG 의 왼쪽 위에 그린다.
리소스팩 글꼴(woodhaven:menu)의 글자 하나로 쓰여서, 메뉴 창의 제목 자리에 이 그림이 통째로 덮인다.

슬롯 격자 (상자 6줄 화면 좌표): 위 상자 칸 x = 8 + 18*열, y = 18 + 18*줄 (열 0~8, 줄 0~5).
버튼은 이 격자에 맞춘 칸 묶음이다 (왼쪽 열 = 열 0~3, 오른쪽 열 = 열 4~7, 각 2줄). 열 8 은 오른쪽 띠(맨 위 칸이 닫기).
맨 위 띠(y 3~17)의 오른쪽 부분은 플러그인이 기본 글꼴로 소지금·레벨을 써 넣는 자리다 (소지금은 버튼이 아니라 이 띠에만 표시).
아래쪽 연한 띠(y 126~138)는 상자 화면이 자동으로 쓰는 '소지품' 글자가 놓이는 자리라 그 글자가 읽히게 밝게 둔다.
"""
import random
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

import menu_icons

W, H = 176, 222
FONT = "C:/Windows/Fonts/malgunbd.ttf"

CREAM = (240, 228, 200, 255)
CREAM_DIM = (176, 160, 132, 255)
GOLD = (226, 184, 84, 255)
GREEN = (92, 176, 96, 255)
BTN = (33, 25, 20, 255)
BAR = (26, 19, 15, 255)
PARCH = (206, 190, 150, 255)

# 동적 글자(기본 글꼴: 소지금·레벨)가 시작되는 x. 맨 위 띠 전체를 쓴다 (제목은 아래 판으로 옮겼다)
DYN_X = 10
# 버튼: 이름, 아이콘, 칸 위치 (줄, 열) — 줄 0~2 (각 2칸 높이), 열 0~1 (각 4칸 너비)
BUTTONS = [
    ("야생", "menu_wild"), ("집", "menu_home"),
    ("상점", "menu_shop"), ("보스", "menu_boss"),
    ("쓰레기통", "menu_trash"), ("친구에게\n이동", "menu_friends"),
]


def font(size):
    return ImageFont.truetype(FONT, size)


def build():
    random.seed(11)
    img = Image.new("RGBA", (256, 256), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    d.fontmode = "1"  # 안티앨리어싱 없이: 작은 글자가 또렷하게

    def rect(x0, y0, x1, y1, fill=None, outline=None):  # x1,y1 은 포함하지 않는 끝
        d.rectangle([x0, y0, x1 - 1, y1 - 1], fill=fill, outline=outline)

    # 나무 판자 바탕
    for row in range(0, H, 11):
        tone = random.randint(-7, 7)
        rect(0, row, W, min(H, row + 11), fill=(58 + tone, 40 + tone, 28 + tone, 255))
        d.line([(0, row), (W - 1, row)], fill=(34, 23, 16, 255))
        cut = random.randint(20, W - 20)
        d.line([(cut, row), (cut, row + 10)], fill=(40, 28, 19, 255))
    for _ in range(1400):
        x, y = random.randrange(W), random.randrange(H)
        v = random.randint(-9, 9)
        r, g, b, a = img.getpixel((x, y))
        img.putpixel((x, y), (max(0, min(255, r + v)), max(0, min(255, g + v)), max(0, min(255, b + v)), 255))

    # 프레임: 바깥 어두운 테두리 + 얇은 금색 한 줄
    rect(0, 0, W, H, outline=(30, 20, 14, 255))
    rect(1, 1, W - 1, H - 1, outline=(30, 20, 14, 255))
    rect(2, 2, W - 2, H - 2, outline=GOLD)

    # 맨 위 띠: 통째로 동적 글자 자리 (플레이어가 가진 돈과 숙련도 레벨을 기본 글꼴로 써 넣는다)
    rect(4, 3, W - 4, 17, fill=BAR)

    # 머리 띠(칸 줄 0 윗부분은 버튼이 차지하므로 여기서는 닫기 ×만)
    # 버튼 6개: 왼쪽 열 = 열 0~3 (x 8~80), 오른쪽 열 = 열 4~7 (x 80~152), 각 2칸 높이(36px)
    icons = menu_icons.build()
    for i, (label, icon) in enumerate(BUTTONS):
        r, c = divmod(i, 2)
        x0, y0 = 8 + c * 72 + 2, 18 + r * 36 + 2
        rect(x0, y0, x0 + 68, y0 + 32, fill=BTN)
        rect(x0, y0, x0 + 68, y0 + 3, fill=(52, 40, 32, 255))  # 윗면 하이라이트
        img.alpha_composite(icons[icon], (x0 + 5, y0 + 8))
        lines = label.split("\n")
        ty = y0 + 16 - 6 * len(lines) + (0 if len(lines) == 1 else 1)
        for k, line in enumerate(lines):
            d.text((x0 + 27, ty + k * 12), line, font=font(10), fill=CREAM)

    # 오른쪽 띠 (열 8): 맨 위 칸에 닫기 ×, 아래는 기둥 장식
    rect(154, 18, W - 6, H - 96, fill=(46, 33, 24, 255))
    for a, b in (((157, 22), (165, 30)), ((157, 30), (165, 22))):
        d.line([a, b], fill=CREAM_DIM, width=1)
    for y in (54, 72, 90, 108):
        d.rectangle([158, y, 163, y + 1], fill=GOLD)

    # '소지품' 글자가 놓이는 밝은 띠
    rect(4, 126, W - 4, 139, fill=PARCH)

    # 아래 판: 서버 이름과, 다른 창을 여는 명령어 안내 (메뉴에는 버튼을 넣지 않는다).
    # 이 구역에는 플레이어 인벤토리 칸이 있지만 메뉴를 여는 동안 비워 두므로 아이템이 겹치지 않는다
    rect(4, 141, W - 4, H - 4, fill=BAR)
    title = "WOODHAVEN"
    tf = font(15)
    tw = d.textlength(title, font=tf)
    d.text(((W - tw) / 2, 145), title, font=tf, fill=GOLD)
    d.line([(14, 164), (W - 14, 164)], fill=(70, 52, 36, 255))
    tips = [("/의뢰", "오늘의 의뢰 게시판"), ("/마을", "마을 목표 (기부)"), ("/숙련도", "숙련도 · 자동 발동 설정")]
    for k, (cmd, what) in enumerate(tips):
        y = 170 + k * 15
        d.text((12, y), cmd, font=font(10), fill=GREEN)
        d.text((60, y), what, font=font(10), fill=CREAM)
    return img


def advance_px(img):
    """글꼴이 이 글자를 얼마만큼 전진시키는가: 맨 오른쪽 불투명 열 + 1 (오른쪽 투명 열은 폭에서 빠진다) + 1"""
    alpha = img.split()[3]
    cols = [x for x in range(img.width) if alpha.crop((x, 0, x + 1, img.height)).getbbox()]
    return max(cols) + 1 + 1


if __name__ == "__main__":
    im = build()
    out = Path(sys.argv[1] if len(sys.argv) > 1 else "menu_bg_preview.png")
    prev = im.crop((0, 0, W, H)).resize((W * 3, H * 3), Image.NEAREST)
    prev.save(out)
    print("saved", out, "advance", advance_px(im))
