"""2x2 boss selection and fourth fire enhancement region.
Existing IDs 0..11 preserved; 12 Ignis keys; 13 fire stones.
Java click mapping, font registration and real item icons require server integration.
"""
import random
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

W, H, K = 176, 222, 2
FONT = "C:/Windows/Fonts/malgunbd.ttf"
ART = Path(__file__).parent / "boss_art"

CREAM = (240, 228, 200, 255)
DIM = (176, 160, 132, 255)
GOLD = (226, 184, 84, 255)
GREEN = (92, 176, 96, 255)
GREEN_BG = (56, 120, 64, 255)
GREEN_BD = (178, 236, 150, 255)
RED = (214, 96, 84, 255)
BTN = (33, 25, 20, 255)
BAR = (28, 20, 16, 255)
SLOT = (52, 40, 32, 255)

TIER_COL = [(92, 176, 96, 255), (226, 184, 84, 255), (214, 96, 84, 255)]

# 화면: 제목, 부제, 카드 목록(이름, 설명 줄들, 색(None=기본), 초록 강조), 카드 2장이면 hub=True, 뒤로 버튼 여부, 안내 세 줄
SCREENS = [
    dict(title="강화대", sub="무엇을 할까요?", hub=False, back=False, armor=True,
         cards=[("총 강화", ["손에 든 총을", "+10까지 강화해요"], None, False),
                ("방어구 강화", ["입고 있는 방어구를", "+10까지 강화해요"], None, False),
                ("강화석", ["구간마다 그 보스의", "재료로 만들어요"], None, False),
                ("조합", ["조각 → 결정 → 정수", "합성해요"], None, False)],
         hint=["총 · 방어구 · 강화석 · 조합 중", "하나를 눌러 주세요"]),
    dict(title="총 강화", sub="손에 든 총을 +10까지 올려요", hub=False, back=True,
         cards=[("손에 든 총", ["강화할 총을", "손에 들고 열어요"], None, False),
                ("강화하기", ["확률은 마우스를", "올리면 나와요"], None, True),
                ("필요한 강화석", ["단계마다 개수·돈이 달라요", "성공·실패 모두 소모"], None, False)],
         hint=["실패해도 단계는 그대로예요", "연속 실패하면 확률이 +10%씩 올라요"]),
    dict(title="고목 강화석 만들기", sub="+1~+10강에 쓰는 돌", hub=False, back=True,
         cards=[("하급", ["다이아 3", "금 주괴 8", "돈 1,800원"], TIER_COL[0], False),
                ("중급", ["고목의 정수 1개", "", "돈 4,800원"], TIER_COL[1], False),
                ("상급", ["고목 유물 1", "고목 정수 1", "돈 12,000원"], (196, 120, 230, 255), False)],
         hint=["구간 안에서 하급 1~3 · 중급 4~6 · 상급 7~10단계", "고목의 수호자 재료로 만들어요"]),
    dict(title="열쇠 제작대", sub="어느 보스의 열쇠를 만들까요?", hub=False, back=False,
         cards=[("고목의 수호자", ["숲의 파수꾼"], (116, 206, 96, 255), False),
                ("서리 거인", ["산의 지배자"], (92, 160, 220, 255), False),
                ("달빛 마녀", ["달의 마력"], (176, 126, 236, 255), False)],
         hint=["보스를 고르면 그 보스의", "열쇠 제작 화면이 열려요"]),
    dict(title="고목의 수호자 열쇠", sub="단계를 골라 열쇠를 만들어요", hub=False, back=True,
         cards=[("보통", ["재료 ×1 · 돈 ×1"], TIER_COL[0], False),
                ("어려움", ["재료 ×1.5 · 돈 ×2", "열쇠 조각 3개"], TIER_COL[1], False),
                ("지옥", ["재료 ×2 · 돈 ×3", "조각 6 · 정수 2"], TIER_COL[2], False)],
         hint=["열쇠는 입구 제단에서 입장할 때", "1개 쓰이고, 실패하면 돌려받아요"]),
    dict(title="서리 거인 열쇠", sub="단계를 골라 열쇠를 만들어요", hub=False, back=True,
         cards=[("보통", ["재료 ×1 · 돈 ×1"], TIER_COL[0], False),
                ("어려움", ["재료 ×1.5 · 돈 ×2", "열쇠 조각 3개"], TIER_COL[1], False),
                ("지옥", ["재료 ×2 · 돈 ×3", "조각 6 · 정수 2"], TIER_COL[2], False)],
         hint=["열쇠는 입구 제단에서 입장할 때", "1개 쓰이고, 실패하면 돌려받아요"]),
    dict(title="방어구 강화", sub="입고 있는 방어구를 눌러 강화해요", hub=False, back=True, armor=True,
         cards=[("투구", ["입고 있는 투구", "클릭하면 강화해요"], None, False), ("흉갑", ["입고 있는 흉갑", "클릭하면 강화해요"], None, False),
                ("레깅스", ["입고 있는 레깅스", "클릭하면 강화해요"], None, False), ("부츠", ["입고 있는 부츠", "클릭하면 강화해요"], None, False)],
         hint=["높은 단계일수록 받는 피해가 크게 줄어요", "조각마다 효과가 합쳐져요 (4조각 +10 = -64%)"]),
    dict(title="조합 (1/2)", sub="클릭하면 한 번, Shift+클릭하면 가능한 만큼 합성해요", hub=False, back=True, armor=True, pagebtn="다음 ▶",
         cards=[("고목: 조각→심재", ["열쇠 조각 6개", "→ 심재 1개"], None, False),
                ("서리: 조각→결정", ["열쇠 조각 6개", "→ 결정 1개"], None, False),
                ("고목: 심재→정수", ["심재 10개", "→ 정수 1개"], None, False),
                ("서리: 결정→정수", ["결정 10개", "→ 정수 1개"], None, False)],
         hint=["왼쪽은 고목, 오른쪽은 서리예요", "위 = 조각→재료 / 아래 = 재료→정수"]),
    dict(title="강화석 종류", sub="구간마다 쓰는 강화석이 달라요", hub=False, back=True, armor=True,
         cards=[("고목 강화석", ["+1~+10강용", "고목의 수호자 재료"], (116, 206, 96, 255), False),
                ("서리 강화석", ["+11~+20강용", "서리 거인 재료"], (92, 160, 220, 255), False),
                ("마녀 강화석", ["+21~+30강용", "달빛 마녀 재료"], (176, 126, 236, 255), False)],
         hint=["구간별로 그 보스의 정수·유물로", "하급은 광물로 만들어요"]),
    dict(title="서리 강화석 만들기", sub="+11~+20강에 쓰는 돌", hub=False, back=True,
         cards=[("하급", ["다이아 6", "금 주괴 16", "돈 5,400원"], TIER_COL[0], False),
                ("중급", ["서리의 정수 1개", "", "돈 14,400원"], TIER_COL[1], False),
                ("상급", ["서리 유물 1", "서리 정수 1", "돈 36,000원"], (196, 120, 230, 255), False)],
         hint=["구간 안에서 하급 1~3 · 중급 4~6 · 상급 7~10단계", "서리 거인 재료로 만들어요"]),
    dict(title="마녀 강화석 만들기", sub="+21~+30강에 쓰는 돌", hub=False, back=True,
         cards=[("하급", ["다이아 10", "네더라이트 파편 2", "돈 16,200원"], TIER_COL[0], False),
                ("중급", ["마녀의 정수 1개", "", "돈 43,200원"], TIER_COL[1], False),
                ("상급", ["마녀 유물 1", "마녀 정수 1", "돈 108,000원"], (196, 120, 230, 255), False)],
         hint=["구간 안에서 하급 1~3 · 중급 4~6 · 상급 7~10단계", "달빛 마녀 재료로 만들어요"]),
    dict(title="달빛 마녀 열쇠", sub="단계를 골라 열쇠를 만들어요", hub=False, back=True,
         cards=[("보통", ["재료 ×1 · 돈 ×1"], TIER_COL[0], False),
                ("어려움", ["재료 ×1.5 · 돈 ×2", "열쇠 조각 3개"], TIER_COL[1], False),
                ("지옥", ["재료 ×2 · 돈 ×3", "조각 6 · 정수 2"], TIER_COL[2], False)],
         hint=["열쇠는 입구 제단에서 입장할 때", "1개 쓰이고, 실패하면 돌려받아요"]),
]
PORTRAITS = {3: ["root", "frost", "witch"]}


# Four-boss selection, fourth enhancement region, and two new destination screens.
SCREENS[3]["armor"] = True
SCREENS[3]["cards"].append(("이그니스", ["화염의 지배자"], (235,126,57,255), False))
PORTRAITS[3] = ["root", "frost", "witch", "ignis"]
SCREENS[8]["cards"].append(("업화 강화석", ["+31~+40강용", "이그니스 재료"], (235,126,57,255), False))
SCREENS.append(dict(title="이그니스 열쇠", sub="단계를 골라 열쇠를 만들어요", hub=False, back=True,
    cards=[("보통", ["재료·비용은", "마우스를 올려 확인"], TIER_COL[0],False),
           ("어려움", ["재료·비용은", "마우스를 올려 확인"], TIER_COL[1],False),
           ("지옥", ["재료·비용은", "마우스를 올려 확인"], TIER_COL[2],False)],
    hint=["이그니스 입장 열쇠를 만들어요", "필요한 재료는 각 카드에서 확인해요"]))
SCREENS.append(dict(title="업화 강화석 만들기", sub="+31~+40강에 쓰는 돌", hub=False, back=True,
    cards=[("하급", ["재료·비용은", "마우스를 올려 확인"], TIER_COL[0],False),
           ("중급", ["재료·비용은", "마우스를 올려 확인"], TIER_COL[1],False),
           ("상급", ["재료·비용은", "마우스를 올려 확인"], (196,120,230,255),False)],
    hint=["업화 구간 +31~+40용 강화석", "필요한 재료는 각 카드에서 확인해요"]))


SCREENS.append(dict(title="조합 (2/2)", sub="클릭하면 한 번, Shift+클릭하면 가능한 만큼 합성해요", hub=False, back=True, armor=True, pagebtn="◀ 이전",
    cards=[("마녀: 조각→마력", ["열쇠 조각 6개", "→ 마력 결정 1개"], None, False),
           ("업화: 조각→심장", ["열쇠 조각 6개", "→ 불꽃 심장 1개"], (235, 126, 57, 255), False),
           ("마녀: 마력→정수", ["마력 결정 10개", "→ 정수 1개"], None, False),
           ("업화: 심장→정수", ["불꽃 심장 10개", "→ 정수 1개"], (235, 126, 57, 255), False)],
    hint=["왼쪽은 마녀, 오른쪽은 이그니스예요", "위 = 조각→재료 / 아래 = 재료→정수"]))



# ---------------------------------------------------------------- 물 보스 나르가스: 기존 화면은 그대로 두고 쪽을 하나씩 더한다
WATER = (64, 170, 200, 255)
SCREENS[3]["pagebtn"] = "다음 ▶"
SCREENS[8]["pagebtn"] = "다음 ▶"
SCREENS[14]["pagebtn"] = "다음 ▶"
SCREENS[7]["title"] = "조합 (1/3)"
SCREENS[14]["title"] = "조합 (2/3)"
SCREENS.append(dict(title="나르가스 열쇠", sub="단계를 골라 열쇠를 만들어요", hub=False, back=True,
    cards=[("보통", ["재료·비용은", "마우스를 올려 확인"], TIER_COL[0], False),
           ("어려움", ["재료·비용은", "마우스를 올려 확인"], TIER_COL[1], False),
           ("지옥", ["재료·비용은", "마우스를 올려 확인"], TIER_COL[2], False)],
    hint=["심연의 문열쇠를 만들어요", "필요한 재료는 각 카드에서 확인해요"]))
SCREENS.append(dict(title="심연 강화석 만들기", sub="+41~+50강에 쓰는 돌", hub=False, back=True,
    cards=[("하급", ["재료·비용은", "마우스를 올려 확인"], TIER_COL[0], False),
           ("중급", ["재료·비용은", "마우스를 올려 확인"], TIER_COL[1], False),
           ("상급", ["재료·비용은", "마우스를 올려 확인"], (196, 120, 230, 255), False)],
    hint=["심연 구간 +41~+50용 강화석", "필요한 재료는 각 카드에서 확인해요"]))


SCREENS.append(dict(title="열쇠 제작대 (2/2)", sub="어느 보스의 열쇠를 만들까요?", hub=False, back=False, armor=True, pagebtn="◀ 처음",
    cards=[("나르가스", ["심해의 군주"], WATER, False)],
    hint=["보스를 고르면 그 보스의", "열쇠 제작 화면이 열려요"]))
PORTRAITS[17] = ["nargas"]
SCREENS.append(dict(title="강화석 종류 (2/2)", sub="구간마다 쓰는 강화석이 달라요", hub=False, back=True, armor=True, pagebtn="◀ 처음",
    cards=[("심연 강화석", ["+41~+50강용", "나르가스 재료"], WATER, False)],
    hint=["구간별로 그 보스의 정수·유물로", "하급은 열쇠 조각으로 만들어요"]))
SCREENS.append(dict(title="조합 (3/3)", sub="클릭하면 한 번, Shift+클릭하면 가능한 만큼 합성해요", hub=False, back=True, armor=True, pagebtn="◀ 처음",
    cards=[("심연: 조각→비늘", ["열쇠 조각 6개", "→ 비늘 1개"], WATER, False), (None, [], None, False),
           ("심연: 비늘→정수", ["나르가스 비늘 10개", "→ 정수 1개"], WATER, False)],
    hint=["심연 구간(나르가스) 합성이에요", "위 = 조각→재료 / 아래 = 재료→정수"]))


SCREENS.append(dict(title="요리 솥", sub="재료를 넣고 끓여 보세요", hub=False, back=False, pot=True, cards=[], hint=[]))  # 20: 솥 (build_pot)


# ---------------------------------------------------------------- 모래 보스 테라크: 나르가스와 같은 방식으로 2쪽 화면에 한 칸씩 더하고, 열쇠·강화석 화면을 덧붙인다
SAND = (214, 168, 92, 255)
SCREENS[17]["cards"].append(("테라크", ["모래 신전의 정령"], SAND, False))
PORTRAITS[17] = ["nargas", "terrak"]
SCREENS[18]["cards"].append(("태양 강화석", ["+51~+60강용", "테라크 재료"], SAND, False))
SCREENS[19]["cards"][1] = ("태양: 조각→핵", ["열쇠 조각 6개", "→ 태양 핵 1개"], SAND, False)
SCREENS[19]["cards"].append(("태양: 핵→정수", ["태양 핵 10개", "→ 정수 1개"], SAND, False))
SCREENS[19]["hint"] = ["왼쪽은 심연(나르가스), 오른쪽은 태양(테라크)", "위 = 조각→재료 / 아래 = 재료→정수"]
SCREENS.append(dict(title="테라크 열쇠", sub="단계를 골라 열쇠를 만들어요", hub=False, back=True,  # 21: ImgScreen.KEY_SAND
    cards=[("보통", ["재료·비용은", "마우스를 올려 확인"], TIER_COL[0], False),
           ("어려움", ["재료·비용은", "마우스를 올려 확인"], TIER_COL[1], False),
           ("지옥", ["재료·비용은", "마우스를 올려 확인"], TIER_COL[2], False)],
    hint=["태양 신전의 열쇠를 만들어요", "필요한 재료는 각 카드에서 확인해요"]))
SCREENS.append(dict(title="태양 강화석 만들기", sub="+51~+60강에 쓰는 돌", hub=False, back=True,  # 22: ImgScreen.STONES_SAND
    cards=[("하급", ["재료·비용은", "마우스를 올려 확인"], TIER_COL[0], False),
           ("중급", ["재료·비용은", "마우스를 올려 확인"], TIER_COL[1], False),
           ("상급", ["재료·비용은", "마우스를 올려 확인"], (196, 120, 230, 255), False)],
    hint=["태양 구간 +51~+60용 강화석", "필요한 재료는 각 카드에서 확인해요"]))

def font(px):
    return ImageFont.truetype(FONT, int(px * K))


def build(n):
    sc = SCREENS[n]
    if sc.get("pot"):
        return build_pot()
    random.seed(11)
    img = Image.new("RGBA", (256 * K, 256 * K), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)

    def rect(x0, y0, x1, y1, fill=None, outline=None, width=1):
        d.rectangle([x0 * K, y0 * K, x1 * K - 1, y1 * K - 1], fill=fill, outline=outline, width=max(1, int(width * K)) if outline else 0)

    def text(x, y, s, px, fill, anchor="mm"):
        d.text((x * K + K * .5, y * K + K * .5), s, font=font(px), fill=(0, 0, 0, 255), anchor=anchor)
        d.text((x * K, y * K), s, font=font(px), fill=fill, anchor=anchor)

    # 나무 판자 바탕
    rect(0, 0, W, H, fill=(58, 40, 28, 255))
    for y in range(0, H, 11):
        rect(0, y, W, y + 11, outline=(46, 32, 22, 255), width=0.5)
        for _ in range(60):
            x = random.randint(0, W - 2)
            rect(x, y + random.randint(1, 9), x + random.randint(2, 6), y + 10, fill=(64 + random.randint(-6, 6), 44, 31, 255))
    rect(1, 1, W - 1, H - 1, outline=GOLD, width=1)

    # 제목 띠. 맨 위 y 6~17 은 서버가 기본 글꼴로 "필요 재화" 같은 값을 얹는 자리라 비워 둔다
    rect(8, 6, W - 8, 34, fill=BAR)
    rect(8, 6, W - 8, 17, fill=(24, 17, 12, 255))
    text(W / 2 - 6, 24.5, sc["title"], 9, GOLD)
    text(W / 2 - 6, 31.5, sc["sub"], 5, DIM)
    rect(153, 19, 169, 35, fill=BTN)
    d.line([(158 * K, 24 * K), (164 * K, 30 * K)], fill=CREAM, width=K * 2)
    d.line([(158 * K, 30 * K), (164 * K, 24 * K)], fill=CREAM, width=K * 2)

    # 카드
    cards = sc["cards"]
    for i, (name, lines, col, green) in enumerate(cards):
        if name is None:  # 빈 칸
            continue
        if sc.get("six"):  # 3열 x 2줄 카드: 왼쪽 위 칸에 아이콘, 오른쪽에 짧은 이름, 아래에 두 줄 설명
            ax = 8 + 54 * (i % 3)
            ay = 36 + 36 * (i // 3)
            border6 = tuple(int(v * .55) for v in col[:3]) + (255,) if col else (90, 70, 50, 255)
            rect(ax + 1, ay + 1, ax + 53, ay + 35, fill=BTN, outline=border6)
            if n in PORTRAITS:  # 보스 고르는 화면: 아이콘 칸에 보스 얼굴 그림 (서버는 이 칸에 아이템을 올리지 않는다)
                pic = Image.open(ART / f"{PORTRAITS[n][i]}.png").crop((0, 30, 1199, 1277)).resize((16 * K, 16 * K), Image.LANCZOS).convert("RGBA")
                img.alpha_composite(pic, ((ax + 2) * K, (ay + 2) * K))
            else:
                rect(ax + 2, ay + 2, ax + 18, ay + 18, fill=SLOT)
            text(ax + 21, ay + 10, name, 6.2 if len(name) <= 4 else 5.0, col if col else CREAM, "lm")
            for j, ln in enumerate(lines[:2]):
                text(ax + 5, ay + 24 + j * 6.5, ln, 4.3, DIM, "lm")
            continue
        if sc.get("armor"):
            ax = 8 if i % 2 == 0 else 98
            ay = 36 + 36 * (i // 2)
            border = tuple(int(v*.55) for v in col[:3]) + (255,) if col else (90,70,50,255)
            rect(ax, ay+1, ax+72, ay+35, fill=BTN, outline=border)
            if n in PORTRAITS:
                pic=Image.open(ART/f"{PORTRAITS[n][i]}.png").crop((0,30,1199,1277)).resize((27*K,30*K),Image.LANCZOS).convert("RGBA")
                img.alpha_composite(pic,((ax+2)*K,(ay+3)*K))
                text(ax+32,ay+10,name,5.5,CREAM,"lm")
                for j,ln in enumerate(lines[:2]): text(ax+32,ay+20+j*7,ln,4.6,DIM,"lm")
            else:
                rect(ax+1,ay+1,ax+17,ay+17,fill=SLOT)
                if n==8 and i==3:
                    # Native pixel-art flame accent; real item icon remains server-owned.
                    rect(ax+65,ay+5,ax+69,ay+12,fill=(207,75,30,255))
                    rect(ax+66,ay+2,ax+68,ay+10,fill=(242,141,47,255))
                    rect(ax+66,ay+8,ax+68,ay+12,fill=(255,214,109,255))
                text(ax+22,ay+10,name,7.5 if len(name)<8 else 6,CREAM,"lm")
                for j,ln in enumerate(lines[:2]): text(ax+4,ay+24+j*6.5,ln,4.6,DIM,"lm")
            continue
        x0 = (8 + 18 + 54 * i + 2) if sc["hub"] and i == 0 else (8 + 90 + 2) if sc["hub"] else (8 + 54 * i + 2)
        if sc["hub"] and i == 1:
            x0 = 8 + 18 * 5 + 2
        x1 = x0 + 50
        y0, y1 = 38, 106
        rect(x0, y0, x1, y1, fill=GREEN_BG if green else BTN)
        if green:
            rect(x0, y0, x1, y1, outline=GREEN_BD, width=1.5)
        elif col:
            rect(x0, y0, x1, y1, outline=tuple(int(c * .55) for c in col[:3]) + (255,), width=1)
        if n in PORTRAITS:  # 보스 그림
            pic = Image.open(ART / f"{PORTRAITS[n][i]}.png").crop((0, 30, 1199, 1277)).resize((46 * K, 46 * K), Image.LANCZOS).convert("RGBA")
            img.alpha_composite(pic, ((x0 + 2) * K, (y0 + 2) * K))
        else:  # 진짜 아이템이 올라올 아이콘 칸 (줄 2 가운데 열 = y 54~72)
            cx = (x0 + x1) / 2
            rect(cx - 9, 54, cx + 9, 72, fill=SLOT)
        ty = y0 + 54 if n in PORTRAITS else y0 + 38
        text((x0 + x1) / 2, ty, name, 7.5 if len(name) < 7 else 6, col if col and n != 3 else CREAM)
        for j, ln in enumerate(lines):
            text((x0 + x1) / 2, ty + 8.5 + j * 6.2, ln, 4.6, DIM)

    # 뒤로 (줄 5, 열 0~1 = x 8~44, y 108~126)
    if sc["back"]:
        rect(9, 110, 43, 124, fill=BTN, outline=(90, 70, 50, 255))
        text(26, 117, "← 뒤로", 6.5, CREAM)

    # 페이지 넘김 (줄 5, 열 7~8 = x 134~170): 조합 화면이 두 장이다
    if sc.get("pagebtn"):
        rect(135, 110, 169, 124, fill=BTN, outline=GOLD)
        text(152, 117, sc["pagebtn"], 6.5, CREAM)

    # 상자 화면의 '소지품' 글자가 놓이는 밝은 띠
    rect(4, 126, W - 4, 139, fill=(206, 190, 150, 255))
    # 아래 안내 판 (플레이어 인벤토리 칸은 창을 여는 동안 비워 둔다)
    rect(4, 141, W - 4, H - 4, fill=BAR, outline=(90, 70, 50, 255))
    text(W / 2, 158, "WOODHAVEN", 10, GOLD)
    rect(18, 168, W - 18, 169, fill=(90, 70, 50, 255))
    for j, ln in enumerate(sc["hint"]):
        text(W / 2, 184 + j * 13, ln, 7, CREAM if j == 0 else DIM)
    bounded = Image.new("RGBA", img.size, (0,0,0,0))
    bounded.alpha_composite(img.crop((0,0,W*K,H*K)), (0,0))
    return bounded


def build_pot():
    """요리 솥 화면 (6줄 상자 창, 위쪽 6줄만 그리고 아래 소지품 칸은 투명으로 둔다).
    칸 위치: 칸 (r, c) 의 왼쪽 위 = (8 + 18c, 18 + 18r). 재료 3x3 = 줄 1~3 열 1~3, 결과 = (2, 6), 끓이기 = (3, 6~8), 타이밍 띠 = 줄 4, 닫기 = 8번"""
    random.seed(23)
    img = Image.new("RGBA", (256 * K, 256 * K), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)

    def rect(x0, y0, x1, y1, fill=None, outline=None, width=1):
        d.rectangle([x0 * K, y0 * K, x1 * K - 1, y1 * K - 1], fill=fill, outline=outline, width=max(1, int(width * K)) if outline else 0)

    def text(x, y, s, px, fill, anchor="mm"):
        d.text((x * K + K * .5, y * K + K * .5), s, font=font(px), fill=(0, 0, 0, 255), anchor=anchor)
        d.text((x * K, y * K), s, font=font(px), fill=fill, anchor=anchor)

    def slot(c, r, glow=None):
        x, y = 8 + 18 * c, 18 + 18 * r
        rect(x, y, x + 18, y + 18, fill=(28, 20, 16, 255), outline=glow or (96, 74, 52, 255))
        rect(x + 1, y + 1, x + 17, y + 17, fill=SLOT)

    # 나무 판자 바탕 (위쪽 139 줄까지)
    top = 139
    rect(0, 0, W, top, fill=(58, 40, 28, 255))
    for y in range(0, top, 11):
        rect(0, y, W, min(top, y + 11), outline=(46, 32, 22, 255), width=0.5)
        for _ in range(60):
            x = random.randint(0, W - 2)
            y1 = min(top, y + 10)
            rect(x, min(y + random.randint(1, 9), y1 - 1), x + random.randint(2, 6), y1, fill=(64 + random.randint(-6, 6), 44, 31, 255))
    rect(1, 1, W - 1, top, outline=GOLD, width=1)

    # 제목 띠 (맨 위 y 6~17 은 서버가 기본 글꼴로 숙련도를 얹는 자리)
    rect(8, 6, W - 8, 34, fill=BAR)
    rect(8, 6, W - 8, 17, fill=(24, 17, 12, 255))
    text(W / 2 - 6, 24.5, "요리 솥", 9, GOLD)
    text(W / 2 - 6, 31.5, "재료를 넣고 끓여 보세요", 5, DIM)
    rect(153, 19, 169, 35, fill=BTN)
    d.line([(158 * K, 24 * K), (164 * K, 30 * K)], fill=CREAM, width=K * 2)
    d.line([(158 * K, 30 * K), (164 * K, 24 * K)], fill=CREAM, width=K * 2)

    # 재료 3x3: 아궁이 불빛이 도는 따뜻한 틀
    rect(23, 35, 83, 91, fill=(40, 28, 22, 255), outline=(150, 96, 52, 255))
    for r in range(1, 4):
        for c in range(1, 4):
            slot(c, r)
    # 가운데: 솥과 불꽃, 화살표
    px0, py0 = 88, 38
    rect(px0 + 3, py0 + 5, px0 + 25, py0 + 14, fill=(38, 36, 44, 255), outline=(18, 16, 22, 255))         # 솥
    rect(px0, py0 + 2, px0 + 28, py0 + 6, fill=(70, 68, 80, 255), outline=(18, 16, 22, 255))               # 테두리
    rect(px0 + 4, py0 + 3, px0 + 24, py0 + 5, fill=(226, 120, 40, 255))                                    # 끓는 국물
    rect(px0 + 6, py0 + 14, px0 + 9, py0 + 17, fill=(90, 70, 52, 255))
    rect(px0 + 19, py0 + 14, px0 + 22, py0 + 17, fill=(90, 70, 52, 255))
    for fx, fh in ((px0 + 8, 5), (px0 + 12, 7), (px0 + 16, 5)):                                            # 불꽃
        rect(fx, py0 + 17, fx + 3, py0 + 17 + fh, fill=(242, 141, 47, 255))
        rect(fx + 1, py0 + 18, fx + 2, py0 + 17 + fh - 1, fill=(255, 214, 109, 255))
    for i in range(6):                                                                                       # 화살표 →
        rect(88 + i * 4, 62, 91 + i * 4, 64, fill=GOLD)
    rect(110, 59, 114, 67, fill=GOLD)
    rect(113, 57, 116, 69, fill=GOLD)

    # 결과 칸
    slot(6, 2, GOLD)
    text(152, 55, "완성", 5.5, GOLD)
    text(152, 62, "요리", 5.5, GOLD)
    for c in range(7, 9):
        pass
    # 끓이기 단추 (줄 3, 열 6~8)
    rect(116, 72, 170, 90, fill=(52, 96, 56, 255), outline=GREEN_BD, width=1.5)
    rect(118, 74, 134, 90 - 2, fill=(40, 70, 44, 255))
    text(152, 82, "끓이기", 7, CREAM)

    # 타이밍 띠 (줄 4): 위에 초록 구간·노란 표시가 아이템 칸으로 올라온다
    rect(8, 90, 170, 108, fill=(24, 17, 12, 255), outline=(150, 96, 52, 255))
    for i in range(9):
        rect(9 + 18 * i, 91, 8 + 18 * i + 17, 107, fill=(44, 34, 28, 255))
        d.line([((8 + 18 * i + 9) * K, 99 * K), ((8 + 18 * i + 9) * K, 105 * K)], fill=(70, 56, 44, 255), width=K)
    text(W / 2, 94, "타이밍 띠", 4.2, DIM)

    # 안내 (줄 5)
    rect(8, 108, 170, 126, fill=BAR, outline=(90, 70, 50, 255))
    text(W / 2, 114, "황금 작물을 넣으면 요리 등급 ★이 올라가요", 5.2, CREAM)
    text(W / 2, 121, "띠에서 초록 구간에 멈추면 한 단계 더 올라갈 수 있어요", 4.6, DIM)

    # 상자 화면의 '소지품' 글자가 놓이는 밝은 띠 (아래 칸은 투명: 진짜 소지품 칸이 보인다)
    rect(4, 126, W - 4, 139, fill=(206, 190, 150, 255))
    bounded = Image.new("RGBA", img.size, (0, 0, 0, 0))
    bounded.alpha_composite(img.crop((0, 0, W * K, H * K)), (0, 0))
    return bounded


if __name__ == "__main__":
    out = Path(sys.argv[1] if len(sys.argv) > 1 else "mockups")
    out.mkdir(exist_ok=True)
    for i in range(len(SCREENS)):
        build(i).crop((0, 0, W * K, H * K)).resize((W * 3, H * 3), Image.LANCZOS).save(out / f"ui_{i}.png")
    print("saved", len(SCREENS))
