"""Four-boss 2x2 variant. Logical 176x222, texture 512x512, content 352x444.
Cards: 72x36, at (8,36),(98,36),(8,72),(98,72).
Existing server click handlers and font registration must be updated separately.
"""
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

W, H, K = 176, 222, 2
FONT = "C:/Windows/Fonts/malgunbd.ttf"
ART = Path(__file__).parent / "boss_art"

BG = (17, 26, 21, 255)
PANEL = (24, 36, 29, 255)
LINE = (66, 104, 78, 255)
CREAM = (238, 232, 212, 255)
DIM = (150, 164, 150, 255)

# 이름, 한 줄 소개, 그림 파일, 테두리색, 아직 소환할 수 없는가
BOSSES = [
    ("고목의 수호자", "숲의 파수꾼", "root", (116, 206, 96), False),
    ("서리 거인", "산의 지배자", "frost", (92, 160, 220), False),
    ("달빛 마녀", "달의 마력", "witch", (160, 110, 226), False),
    ("이그니스", "화염의 지배자", "ignis", (235, 126, 57), False),
    ("나르가스", "심해의 군주", "nargas", (64, 170, 200), False),
]


def font(px):
    return ImageFont.truetype(FONT, int(px * K))


def mix(c, f, to=(255, 255, 255)):
    return tuple(int(c[i] + (to[i] - c[i]) * f) for i in range(3)) + (255,)


def build(selected=0):
    img = Image.new("RGBA", (256 * K, 256 * K), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)

    def rect(x0, y0, x1, y1, fill=None, outline=None, width=1):  # 칸 좌표(소수 가능), x1,y1 은 끝 (제외)
        d.rectangle([x0 * K, y0 * K, x1 * K - 1, y1 * K - 1], fill=fill, outline=outline, width=width * K if outline else 0)

    def text(x, y, s, px, fill, anchor="la"):
        d.text((x * K, y * K), s, font=font(px), fill=fill, anchor=anchor)

    # 바탕과 이중 테두리
    rect(0, 0, W, H, fill=BG)
    rect(0, 0, W, H, outline=(8, 13, 10, 255), width=1)
    rect(1.5, 1.5, W - 1.5, H - 1.5, outline=LINE, width=1)
    for cx, cy in ((3, 3), (W - 5, 3), (3, H - 5), (W - 5, H - 5)):  # 모서리 장식
        rect(cx, cy, cx + 2, cy + 2, fill=(120, 170, 120, 255))

    # 제목
    text(W / 2, 11, "보스 던전 입구", 12, CREAM, "mm")
    text(W / 2, 25, "도전할 보스를 선택하세요", 7, DIM, "mm")
    rect(10, 11, 34, 12, fill=LINE)
    rect(W - 34, 11, W - 10, 12, fill=LINE)
    # 닫기 (열 8, 줄 0 = x 152~170, y 18~36)
    rect(153, 19, 169, 35, fill=PANEL, outline=LINE)
    d.line([(158 * K, 24 * K), (164 * K, 30 * K)], fill=CREAM, width=K * 2)
    d.line([(158 * K, 30 * K), (164 * K, 24 * K)], fill=CREAM, width=K * 2)

    # 쪽 넘기기 (열 7, 줄 0 = x 133~151): 보스가 4개를 넘으면 2쪽 이상
    page = selected // 4
    if len(BOSSES) > 4:
        rect(135, 19, 151, 35, fill=PANEL, outline=LINE)
        ax = 143
        pts = [(ax + 3, 27), (ax - 3, 22), (ax - 3, 32)] if page == 0 else [(ax - 3, 27), (ax + 3, 22), (ax + 3, 32)]
        d.polygon([(x * K, y * K) for x, y in pts], fill=CREAM)
        text(143, 40, f"{page + 1}/{(len(BOSSES) + 3) // 4}", 4.2, DIM, "mm")

    # 2x2: slot columns 0..3 / 5..8, rows 1..2 / 3..4 (쪽마다 4장).
    for i, (name, sub, art, col, locked) in enumerate(BOSSES):
        if i // 4 != page:
            continue
        j = i % 4
        x0 = 8 if j % 2 == 0 else 98
        y0 = 36 + 36 * (j // 2)
        x1, y1 = x0 + 72, y0 + 36
        sel = i == selected
        border = mix(col, .35) if sel else mix(col, -.45, (0, 0, 0))
        rect(x0, y0 + 1, x1, y1 - 1, fill=PANEL, outline=border, width=2 if sel else 1)
        pic = Image.open(ART / f"{art}.png").crop((0, 30, 1199, 1277)).resize((27*K, 30*K), Image.LANCZOS).convert("RGBA")
        if locked:
            pic = Image.blend(pic, Image.new("RGBA", pic.size, (8,10,12,255)), .55)
        img.alpha_composite(pic, ((x0+2)*K, (y0+3)*K))
        text(x0+32, y0+10, name, 5.5, CREAM, "lm")
        text(x0+32, y0+20, sub, 4.6, DIM, "lm")
        text(x0+32, y0+28, "준비 중" if locked else "선택됨" if sel else "선택하기", 4.8, col if sel else DIM, "lm")

    # 줄 5 (y 108~126): 선택한 보스 / 입장하기
    rect(8, 109, 114, 125, fill=PANEL, outline=LINE)
    text(12, 117, "선택한 보스", 5.5, DIM, "lm")
    rect(46, 112, 47, 122, fill=LINE)
    text(52, 117, BOSSES[selected][0], 8.5, CREAM, "lm")
    locked_sel = BOSSES[selected][4]
    btn = (58, 78, 62, 255) if locked_sel else (66, 128, 70, 255)
    rect(116, 109, 170, 125, fill=btn, outline=mix(btn, 0.4))
    text(143, 117, "준비 중" if locked_sel else "입장하기", 8, CREAM if not locked_sel else DIM, "mm")

    # 상자 화면의 '소지품' 글자가 놓이는 밝은 띠
    rect(4, 126, W - 4, 139, fill=(184, 200, 180, 255))
    # 아래 안내 판 (플레이어 인벤토리 칸은 메뉴를 여는 동안 비워 둔다)
    rect(4, 141, W - 4, H - 4, fill=PANEL, outline=LINE)
    text(W / 2, 156, "WOODHAVEN", 10, (150, 200, 150, 255), "mm")
    rect(18, 166, W - 18, 167, fill=LINE)
    text(W / 2, 180, "카드를 눌러 보스를 고르고", 7, CREAM, "mm")
    text(W / 2, 192, "입장하기를 누르면", 7, CREAM, "mm")
    text(W / 2, 204, "확인창이 열립니다", 7, DIM, "mm")
    return img


if __name__ == "__main__":
    out = Path(sys.argv[1] if len(sys.argv) > 1 else "boss_ui_preview.png")
    build(0).crop((0, 0, W * K, H * K)).resize((W * 3, H * 3), Image.LANCZOS).save(out)
    print("saved", out)
