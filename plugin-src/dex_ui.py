"""도감 화면 그림 (글꼴 woodhaven:dex_ui): 분류 고르기(0xE060)와 목록(0xE061) 두 장 + 미등록 칸 아이콘(woodhaven:dex_unknown).
요리 솥처럼 위쪽 6줄(y 0~139)만 그리고 아래 소지품 칸은 투명으로 둔다 → 도감을 연 채 내 인벤토리 아이템을 눌러 제출할 수 있다.
칸 (r, c) 의 왼쪽 위 = (8 + 18c, 18 + 18r). 줄 0 은 제목 띠, 줄 1~4 가 내용, 줄 5 가 버튼, 8번 칸 = 닫기.
분류 카드: 3열 x 4줄 (열 0~2 / 3~5 / 6~8, 줄 1~4). 카드 왼쪽 칸에 진짜 아이콘이 올라오고, 나머지 두 칸에 이름이 그려져 있다.
목록 버튼(줄 5): 열 0~1 분류로, 열 3 이전, 열 4 보기 바꾸기, 열 5 다음, 열 7~8 내 도감.
"""
import io
import json
import random

from PIL import Image, ImageDraw

import table_ui as T

K, W, H = T.K, T.W, T.H
TOP = 139

CATS = ["자연", "나무", "석재·건축", "광물", "색깔", "식물", "해양", "네더·엔드", "레드스톤", "장식·생활", "우드헤이븐", "수렵 동물"]
CAT_COL = [(124, 190, 90, 255), (190, 140, 86, 255), (170, 170, 170, 255), (110, 210, 230, 255), (226, 120, 180, 255),
           (140, 210, 110, 255), (90, 170, 220, 255), (210, 90, 80, 255), (230, 80, 70, 255), (226, 184, 84, 255),
           (240, 200, 90, 255), (200, 150, 100, 255)]


def _canvas(seed):
    random.seed(seed)
    img = Image.new("RGBA", (256 * K, 256 * K), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)

    def rect(x0, y0, x1, y1, fill=None, outline=None, width=1):
        d.rectangle([x0 * K, y0 * K, x1 * K - 1, y1 * K - 1], fill=fill, outline=outline, width=max(1, int(width * K)) if outline else 0)

    def text(x, y, s, px, fill, anchor="mm"):
        d.text((x * K + K * .5, y * K + K * .5), s, font=T.font(px), fill=(0, 0, 0, 255), anchor=anchor)
        d.text((x * K, y * K), s, font=T.font(px), fill=fill, anchor=anchor)

    # 낡은 가죽 표지 같은 바탕 + 금박 테두리
    rect(0, 0, W, TOP, fill=(52, 36, 30, 255))
    for _ in range(900):
        x, y = random.randint(0, W - 2), random.randint(0, TOP - 2)
        v = random.randint(-8, 8)
        rect(x, y, x + 1, y + 1, fill=(52 + v, 36 + v // 2, 30 + v // 2, 255))
    rect(1, 1, W - 1, TOP, outline=T.GOLD, width=1)
    rect(3, 3, W - 3, TOP - 2, outline=(120, 90, 50, 255), width=0.5)
    for cx, cy in ((4, 4), (W - 7, 4), (4, TOP - 7), (W - 7, TOP - 7)):  # 모서리 장식
        rect(cx, cy, cx + 3, cy + 3, fill=T.GOLD)
    # 제목 띠 (y 6~17 은 서버가 기본 글꼴로 분류·진행도를 얹는 자리)
    rect(8, 6, W - 8, 34, fill=T.BAR)
    rect(8, 6, W - 8, 17, fill=(24, 17, 12, 255))
    rect(153, 19, 169, 35, fill=T.BTN)
    d.line([(158 * K, 24 * K), (164 * K, 30 * K)], fill=T.CREAM, width=K * 2)
    d.line([(158 * K, 30 * K), (164 * K, 24 * K)], fill=T.CREAM, width=K * 2)
    return img, d, rect, text


def _slot(rect, c, r, edge=(96, 74, 52, 255)):
    x, y = 8 + 18 * c, 18 + 18 * r
    rect(x, y, x + 18, y + 18, fill=(28, 20, 16, 255), outline=edge)
    rect(x + 1, y + 1, x + 17, y + 17, fill=T.SLOT)


def home():
    img, d, rect, text = _canvas(41)
    text(W / 2 - 6, 24.5, "도감", 9, T.GOLD)
    text(W / 2 - 6, 31.5, "분류를 골라 보세요", 5, T.DIM)
    for i, name in enumerate(CATS):
        c0, r = (i % 3) * 3, 1 + i // 3
        x0, y0 = 8 + 18 * c0, 18 + 18 * r
        col = CAT_COL[i]
        rect(x0 + 1, y0 + 1, x0 + 53, y0 + 17, fill=T.BTN, outline=tuple(int(v * .6) for v in col[:3]) + (255,))
        _slot(rect, c0, r, col)
        text(x0 + 36, y0 + 9, name, 5.6 if len(name) <= 4 else 4.6, col)
    # 줄 5: 내 도감 (열 3~5)
    rect(63, 110, 113, 124, fill=T.BTN, outline=T.GOLD)
    text(88, 117, "내 도감 · 보상", 5.5, T.CREAM)
    rect(4, 126, W - 4, TOP, fill=(206, 190, 150, 255))
    text(W / 2, 132.5, "블록·아이템: 아래 인벤토리를 눌러 제출", 4.6, (60, 44, 30, 255))
    return img


def listing():
    img, d, rect, text = _canvas(43)
    text(W / 2 - 6, 24.5, "도감", 9, T.GOLD)
    text(W / 2 - 6, 31.5, "아래 인벤토리 아이템을 눌러 등록", 5, T.DIM)
    for r in range(1, 5):
        for c in range(9):
            _slot(rect, c, r)
    # 줄 5 버튼
    rect(9, 110, 43, 124, fill=T.BTN, outline=(90, 70, 50, 255))
    text(26, 117, "← 분류", 6, T.CREAM)
    for c, s in ((3, "◀"), (5, "▶")):
        x = 8 + 18 * c
        rect(x + 1, 110, x + 17, 124, fill=T.BTN, outline=T.GOLD)
        text(x + 9, 117, s, 7, T.GOLD)
    x = 8 + 18 * 4
    rect(x + 1, 110, x + 17, 124, fill=T.BTN, outline=(110, 200, 230, 255))
    text(x + 9, 117, "보기", 4.6, (150, 220, 240, 255))
    rect(135, 110, 169, 124, fill=T.BTN, outline=T.GOLD)
    text(152, 117, "내 도감", 6, T.CREAM)
    rect(4, 126, W - 4, TOP, fill=(206, 190, 150, 255))
    text(W / 2, 132.5, "반짝이는 칸 = 등록됨 · ? = 아직 없음", 4.6, (60, 44, 30, 255))
    return img


def unknown_icon():
    """미등록 칸: 흐린 상자에 물음표"""
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    d.rectangle([1, 1, 14, 14], fill=(70, 62, 56, 200), outline=(120, 108, 96, 230))
    q = ["..XXXX..", ".XX..XX.", "......XX", ".....XX.", "....XX..", "....XX..", "........", "....XX.."]
    for y, row in enumerate(q):
        for x, ch in enumerate(row):
            if ch == "X":
                img.putpixel((4 + x, 4 + y), (220, 206, 180, 255))
    return img


def _png(im):
    b = io.BytesIO()
    im.save(b, "PNG")
    return b.getvalue()


def files(ns="woodhaven"):
    out = {}
    pages = [home(), listing()]
    bb = pages[0].getbbox()
    providers = [{"type": "space", "advances": {"": -8, "": 9 - (bb[2] * 256 // 512 + 1)}}]
    for i, im in enumerate(pages):
        out[f"assets/{ns}/textures/font/dex_ui{i}.png"] = _png(im)
        providers.append({"type": "bitmap", "file": f"{ns}:font/dex_ui{i}.png", "ascent": 13, "height": 256, "chars": [chr(0xE060 + i)]})
    out[f"assets/{ns}/font/dex_ui.json"] = json.dumps({"providers": providers}).encode()
    out[f"assets/{ns}/textures/item/dex_unknown.png"] = _png(unknown_icon())
    out[f"assets/{ns}/models/item/dex_unknown.json"] = json.dumps(
        {"parent": "minecraft:item/generated", "textures": {"layer0": f"{ns}:item/dex_unknown"}}).encode()
    out[f"assets/{ns}/items/dex_unknown.json"] = json.dumps({"model": {"type": "minecraft:model", "model": f"{ns}:item/dex_unknown"}}).encode()
    return out


if __name__ == "__main__":
    home().crop((0, 0, W * K, 222 * K)).save("dex_home_preview.png")
    listing().crop((0, 0, W * K, 222 * K)).save("dex_list_preview.png")
    print(len(files()))
