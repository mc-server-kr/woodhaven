"""수렵 섬 이동 화면 그림 (글꼴 woodhaven:hunt_ui, 글자 0xE070): HuntNav.java 의 칸 배치와 같다.
위 6줄(y 0~139)만 그리고 아래 소지품 칸은 투명. 칸 (r, c) 의 왼쪽 위 = (8 + 18c, 18 + 18r).
줄 0 = 제목 띠 (y 6~17 은 서버가 기본 글꼴로 '지금 있는 곳'을 얹는 자리), 8번 칸 = 닫기.
카드 6장: 줄 1~2 / 3~4 × 열 0~2 / 3~5 / 6~8 — 왼쪽 위 칸에 진짜 아이콘이 올라오고 나머지에 이름·설명이 그려져 있다.
줄 5: 야영지(열 0~2) · 마을로 돌아가기(3~5) · 기본 메뉴(6~8).
"""
import io
import json
from pathlib import Path

from PIL import Image

import dex_ui as D
import table_ui as T

W = T.W
HERE = Path(__file__).parent
CARDS = [("바람 초원", "사슴 · 꽃 초원과 연못", (150, 200, 90, 255), (58, 74, 36, 255)),
         ("뿌리 숲", "멧돼지 · 거목과 진흙터", (196, 150, 92, 255), (60, 44, 28, 255)),
         ("잿빛 협곡", "늑대 · 기둥 절벽과 큰 굴", (176, 184, 196, 255), (44, 48, 56, 255)),
         ("하늘 암봉", "독수리 · 절벽 위 정상", (236, 226, 200, 255), (64, 70, 86, 255)),
         ("이빨 해역", "상어 · 청록 바다와 산호", (110, 214, 222, 255), (24, 62, 74, 255)),
         ("월광석 광산", "총 강화 재료를 캐는 곳", (170, 210, 255, 255), (36, 40, 64, 255))]
BOTTOM = [("야영지로", (226, 184, 84, 255)), ("마을로 돌아가기", (120, 200, 230, 255)), ("기본 메뉴", T.CREAM)]


ART = ["deer", "boar", "wolf", "eagle", "shark", "mine"]  # ui_art/hunt_<이름>.png (컨셉 이미지에서 자른 장면, 광산은 그린 것)


def page():
    img, d, rect, text = D._canvas(71)
    K = T.K
    text(W / 2 - 6, 24.5, "수렵의 섬", 9, T.GOLD)
    text(W / 2 - 6, 31.5, "어디로 갈까요?", 5, T.DIM)
    for i, (name, sub, col, bg) in enumerate(CARDS):
        c0, r0 = (i % 3) * 3, 1 + (i // 3) * 2
        x0, y0 = 8 + 18 * c0, 18 + 18 * r0
        rect(x0 + 1, y0 + 1, x0 + 53, y0 + 35, fill=bg, outline=col)
        art = Image.open(HERE / "ui_art" / f"hunt_{ART[i]}.png").convert("RGBA").resize((51 * K, 34 * K), Image.Resampling.LANCZOS)
        img.alpha_composite(art, ((x0 + 1) * K + K // 2, (y0 + 1) * K + K // 2))
        band = Image.new("RGBA", (51 * K, 12 * K), bg[:3] + (215,))
        img.alpha_composite(band, ((x0 + 1) * K + K // 2, (y0 + 23) * K + K // 2))
        rect(x0 + 1, y0 + 1, x0 + 53, y0 + 35, outline=col)
        text(x0 + 27, y0 + 27, name, 5.4 if len(name) <= 4 else 4.8, col)
        text(x0 + 27, y0 + 32.5, sub, 3.6, T.CREAM)
    for j, (name, col) in enumerate(BOTTOM):
        x0 = 8 + 54 * j
        rect(x0 + 1, 110, x0 + 53, 124, fill=T.BTN, outline=col)
        text(x0 + 27, 117, name, 5.2, col)
    rect(4, 126, W - 4, 139, fill=(206, 190, 150, 255))
    text(W / 2, 132.5, "Shift+F · /수렵 으로 언제든 열 수 있어요", 4.6, (60, 44, 30, 255))
    return img


CRAFT = [("포획총", "산 채로 잡는 그물총", (226, 184, 84, 255)), ("포획 그물", "포획총에 넣는 그물 8개", (226, 206, 150, 255)),
         ("사냥꾼의 총", "동물 피해 2.5배 사냥총", (230, 150, 90, 255)), ("사냥꾼의 탄환", "사냥꾼의 총 전용 6발", (200, 200, 120, 255))]


def craft():
    """수렵 제작대 (0xE071): 카드 4장 2x2 = 줄 1~2 / 3~4 × 열 0~3 / 5~8. 왼쪽 위 칸 = 결과 아이콘, 그 아래 줄 열 1~3 = 재료 (진짜 아이템).
    줄 5 = 사냥 강화석 카드 (가로 한 줄): 열 0 = 결과 아이콘, 열 2 = 재료(월광석), 줄 전체 클릭"""
    img, d, rect, text = D._canvas(73)
    text(W / 2 - 6, 24.5, "수렵 제작대", 9, T.GOLD)
    text(W / 2 - 6, 31.5, "카드를 눌러 만들어요 · 재료 칸 숫자 = 필요한 개수", 4.6, T.DIM)
    for k, (name, sub, col) in enumerate(CRAFT):
        r0, c0 = 1 + (k // 2) * 2, 0 if k % 2 == 0 else 5
        x0, y0 = 8 + 18 * c0, 18 + 18 * r0
        rect(x0 + 1, y0 + 1, x0 + 71, y0 + 35, fill=T.BTN, outline=col)
        D._slot(rect, c0, r0, col)
        text(x0 + 45, y0 + 6, name, 5.6 if len(name) <= 4 else 4.8, col)
        text(x0 + 45, y0 + 13, sub, 3.8, T.DIM)
        for c in range(1, 4):
            D._slot(rect, c0 + c, r0 + 1)
        text(x0 + 9, y0 + 27, "재료", 4.2, T.DIM)
    # 사냥 강화석 카드 (줄 5 전체)
    blue = (150, 210, 250, 255)
    rect(9, 109, W - 9, 138, fill=(30, 34, 52, 255), outline=blue)
    D._slot(rect, 0, 5, blue)
    text(8 + 18 + 9, 117, "재료", 4.2, T.DIM)
    D._slot(rect, 2, 5)
    for i in range(3):  # 재료 → 결과 화살표
        d.polygon([((66 + i * 4) * T.K, 113 * T.K), ((68.5 + i * 4) * T.K, 117 * T.K), ((66 + i * 4) * T.K, 121 * T.K)], fill=blue)
    text(128, 114, "사냥 강화석", 6, blue)
    text(128, 121.5, "월광석 20개 → 1개 · Shift+클릭: 여러 개", 3.8, T.CREAM)
    text(W / 2, 132, "사냥꾼의 총·포획총은 수렵 강화대에서 이 강화석으로 강화해요", 4, T.DIM)
    return img


def upgrade():
    """수렵 강화대 (0xE072): 왼쪽 카드(열 0~2) 손에 든 총 (2,1) · 가운데(열 3~5) 필요한 월광석 (2,4) · 오른쪽 카드(열 6~8) 강화 버튼 (2,7)"""
    img, d, rect, text = D._canvas(79)
    text(W / 2 - 6, 24.5, "수렵 강화대", 9, T.GOLD)
    text(W / 2 - 6, 31.5, "총을 손에 들고 열어요", 5, T.DIM)
    blue = (150, 210, 250, 255)
    rect(9, 37, 61, 107, fill=T.BTN, outline=T.GOLD)
    text(35, 43, "지금 총", 5.6, T.GOLD)
    D._slot(rect, 1, 2, T.GOLD)
    text(35, 82, "손에 든 총", 4.2, T.DIM)
    rect(63, 37, 115, 107, fill=(30, 34, 52, 255), outline=blue)
    text(89, 43, "필요한 강화석", 5, blue)
    D._slot(rect, 4, 2, blue)
    for i in range(3):  # 오른쪽을 가리키는 화살표
        d.polygon([((101 + i * 4) * T.K, 59 * T.K), ((103.5 + i * 4) * T.K, 63 * T.K), ((101 + i * 4) * T.K, 67 * T.K)], fill=blue)
    text(89, 82, "사냥 강화석", 4.2, T.DIM)
    text(89, 89, "수렵 제작대에서", 4.2, T.DIM)
    text(89, 96, "월광석 20개 → 1개", 4.2, T.DIM)
    rect(117, 37, 169, 107, fill=(30, 52, 34, 255), outline=T.GREEN)
    text(143, 43, "강화하기", 5.6, T.GREEN)
    D._slot(rect, 7, 2, T.GREEN)
    text(143, 82, "확률 강화", 4.4, T.CREAM)
    text(143, 89, "+20 까지", 4.4, T.CREAM)
    text(143, 96, "+7~+10 실패 땐 하락", 3.8, T.DIM)
    rect(4, 110, W - 4, 139, fill=(206, 190, 150, 255))
    text(W / 2, 117, "포획총: 포획 확률·사거리·그물 피해 (+11~ 희귀 포획)", 4.4, (60, 44, 30, 255))
    text(W / 2, 129, "사냥꾼의 총: 피해 (+10 = +200% · +20 = +500%)", 4.4, (60, 44, 30, 255))
    return img


def hunter():
    """수렵 섬 사냥꾼 (0xE073): 카드 3장 = 열 0~2 / 3~5 / 6~8, 줄 1~4. 줄 2 가운데 칸에 아이콘"""
    img, d, rect, text = D._canvas(83)
    text(W / 2 - 6, 24.5, "수렵 섬 사냥꾼", 9, T.GOLD)
    text(W / 2 - 6, 31.5, "무엇을 도와줄까?", 5, T.DIM)
    cards = [("사고팔기", ["월광석 팔기", "그물·탄환·", "제작대 사기"], (150, 210, 250, 255)),
             ("제작", ["총·그물·탄환", "사냥 강화석", "만들기"], T.GOLD),
             ("강화 안내", ["수렵 강화대를", "설치해서 해요", "(사냥 강화석)"], T.GREEN)]
    for k, (name, lines, col) in enumerate(cards):
        x0 = 8 + 54 * k
        rect(x0 + 1, 37, x0 + 53, 107, fill=T.BTN, outline=col)
        text(x0 + 27, 44, name, 6, col)
        D._slot(rect, k * 3 + 1, 2, col)
        for i, ln in enumerate(lines):
            text(x0 + 27, 80 + i * 8, ln, 4.2, T.CREAM)
    rect(4, 110, W - 4, 139, fill=(206, 190, 150, 255))
    text(W / 2, 124, "야영지 오두막의 사냥꾼", 5, (60, 44, 30, 255))
    return img


def _png(im):
    b = io.BytesIO()
    im.save(b, "PNG")
    return b.getvalue()


PAGES = [page, craft, upgrade, hunter]  # 글자 0xE070 + 번호


def files(ns="woodhaven"):
    out = {}
    ims = [f() for f in PAGES]
    bb = ims[0].getbbox()
    providers = [{"type": "space", "advances": {"": -8, "": 9 - (bb[2] * 256 // 512 + 1)}}]
    for i, im in enumerate(ims):
        out[f"assets/{ns}/textures/font/hunt_ui{i}.png"] = _png(im)
        providers.append({"type": "bitmap", "file": f"{ns}:font/hunt_ui{i}.png", "ascent": 13, "height": 256, "chars": [chr(0xE070 + i)]})
    out[f"assets/{ns}/font/hunt_ui.json"] = json.dumps({"providers": providers}).encode()
    return out


if __name__ == "__main__":
    for f in PAGES:
        f().crop((0, 0, W * T.K, 222 * T.K)).save(f"hunt_ui_{f.__name__}_preview.png")
    print(len(files()))
