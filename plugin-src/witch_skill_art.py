"""달빛 마녀 스킬 도해 (위에서 본 전투장). 모델링 참고용: 어디에 무엇이 어떻게 보이는지 한눈에.
실행: python witch_skill_art.py  →  mockups/witch_skills.png (전체) + mockups/witch_skill_<번호>.png (각 스킬)
"""
import math
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

FONT = "C:/Windows/Fonts/malgunbd.ttf"
OUT = Path(__file__).parent / "mockups"
OUT.mkdir(exist_ok=True)
W = H = 420
BG = (22, 16, 34)
ARENA = (46, 34, 66)
RIM = (140, 100, 200)
MOON = (190, 140, 255)
GREEN = (90, 200, 90)
RED = (230, 90, 90)
CREAM = (240, 230, 210)
DIM = (170, 160, 190)


def f(px):
    return ImageFont.truetype(FONT, px)


def panel(no, title, sub, lines, draw_fn):
    img = Image.new("RGBA", (W, H), BG + (255,))
    d = ImageDraw.Draw(img, "RGBA")
    d.rectangle([2, 2, W - 3, H - 3], outline=RIM, width=2)
    d.text((16, 12), f"{no}. {title}", font=f(26), fill=MOON)
    d.text((16, 46), sub, font=f(15), fill=DIM)
    cx, cy, r = W // 2, 215, 140
    d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=ARENA, outline=RIM, width=3)
    draw_fn(d, cx, cy, r)
    for i, ln in enumerate(lines):
        d.text((16, 362 + i * 20), ln, font=f(15), fill=CREAM)
    return img


def witch(d, x, y, s=1.0):
    d.ellipse([x - 16 * s, y - 16 * s, x + 16 * s, y + 16 * s], fill=(120, 70, 190), outline=(210, 170, 255), width=2)
    d.polygon([(x - 14 * s, y - 10 * s), (x + 14 * s, y - 10 * s), (x, y - 40 * s)], fill=(60, 30, 110), outline=(210, 170, 255))


def player(d, x, y, col=(240, 240, 255), tag=None):
    d.ellipse([x - 8, y - 8, x + 8, y + 8], fill=col, outline=(30, 30, 50), width=2)
    if tag:
        d.text((x + 11, y - 9), tag, font=f(13), fill=col)


def circle(d, x, y, rr, col, fill_a=70, w=3):
    d.ellipse([x - rr, y - rr, x + rr, y + rr], fill=col + (fill_a,), outline=col + (255,), width=w)


def arrow(d, x0, y0, x1, y1, col, w=4):
    d.line([(x0, y0), (x1, y1)], fill=col, width=w)
    a = math.atan2(y1 - y0, x1 - x0)
    for s in (-0.5, 0.5):
        d.line([(x1, y1), (x1 - 14 * math.cos(a + s), y1 - 14 * math.sin(a + s))], fill=col, width=w)


# ------------------------------------------------------------------ 스킬 10종
def s_moonfall(d, cx, cy, r):
    witch(d, cx, cy - 40)
    for (x, y) in ((cx - 70, cy + 20), (cx + 60, cy + 40), (cx + 10, cy - 80)):
        circle(d, x, y, 30, MOON)
        d.line([(x, y - 70), (x, y)], fill=MOON + (160,), width=6)
        player(d, x, y)


def s_crescent(d, cx, cy, r):
    witch(d, cx - 90, cy + 20)
    d.polygon([(cx - 90, cy + 14), (cx + 120, cy - 40), (cx + 120, cy - 10), (cx - 90, cy + 26)], fill=MOON + (90,), outline=MOON + (255,))
    for i in range(4):
        d.arc([cx - 40 + i * 40, cy - 70 + i * -6, cx + 10 + i * 40, cy - 10 + i * -6], 200, 340, fill=CREAM, width=3)
    player(d, cx + 40, cy - 20, RED, "맞음")
    player(d, cx + 40, cy + 80, GREEN, "피함")


def s_starfall(d, cx, cy, r):
    witch(d, cx, cy)
    pts = [(cx - 90, cy - 70), (cx + 80, cy - 90), (cx + 100, cy + 10), (cx - 100, cy + 40), (cx - 20, cy + 100), (cx + 60, cy + 90), (cx - 40, cy - 100), (cx + 10, cy - 50), (cx - 60, cy + 90)]
    for i, (x, y) in enumerate(pts):
        circle(d, x, y, 18, MOON, 60, 2)
        d.text((x - 5, y - 9), str(i + 1), font=f(14), fill=CREAM)
    d.text((cx - 120, cy + 118), "번호 순서대로 8틱 간격", font=f(13), fill=DIM)


def s_blink(d, cx, cy, r):
    witch(d, cx + 90, cy - 70)
    arrow(d, cx + 90, cy - 56, cx - 10, cy + 20, MOON, 3)
    circle(d, cx - 20, cy + 40, 55, RED, 60)
    witch(d, cx - 20, cy + 40, 0.8)
    player(d, cx - 40, cy + 60, RED, "폭발")
    player(d, cx + 70, cy + 80, GREEN, "피함")


def s_mist(d, cx, cy, r):
    witch(d, cx, cy - 20)
    for i in range(14):
        x = cx + math.cos(i * 0.9) * (30 + i * 8)
        y = cy + math.sin(i * 0.9) * (30 + i * 8)
        d.ellipse([x - 30, y - 22, x + 30, y + 22], fill=(120, 60, 160, 60))
    player(d, cx - 70, cy + 50)
    player(d, cx + 60, cy + 40)
    d.text((cx - 70, cy + 100), "시야 흐림 + 둔화 3초", font=f(14), fill=CREAM)


def s_bind(d, cx, cy, r):
    witch(d, cx, cy - 80)
    circle(d, cx - 20, cy + 30, 45, MOON, 70)
    for a in range(0, 360, 60):
        x = cx - 20 + 45 * math.cos(math.radians(a))
        y = cy + 30 + 45 * math.sin(math.radians(a))
        d.line([(x, y - 30), (x, y)], fill=MOON, width=5)
    player(d, cx - 20, cy + 30, RED, "속박")
    player(d, cx + 40, cy + 40, GREEN, "동료 곁이면 빨리 풀림")


def s_potions(d, cx, cy, r):
    witch(d, cx, cy - 100, 0.8)
    for (x, y) in ((cx - 80, cy + 20), (cx + 70, cy + 40), (cx - 10, cy + 90), (cx + 40, cy - 20)):
        d.arc([min(cx, x), min(cy - 100, y) - 40, max(cx, x), max(cy - 100, y)], 200, 340, fill=GREEN, width=3)
        circle(d, x, y, 26, GREEN, 70)
        player(d, x, y)
    d.text((cx - 110, cy + 118), "터진 뒤 4초 독 구름", font=f(14), fill=CREAM)


def s_broom(d, cx, cy, r):
    witch(d, cx - 100, cy + 50)
    d.polygon([(cx - 100, cy + 34), (cx + 100, cy - 60), (cx + 108, cy - 30), (cx - 100, cy + 66)], fill=(150, 90, 220, 70), outline=MOON + (255,))
    arrow(d, cx - 90, cy + 50, cx + 100, cy - 45, CREAM, 3)
    player(d, cx - 20, cy - 10, RED, "날아감")
    player(d, cx + 10, cy + 90, GREEN, "피함")


def s_cauldron(d, cx, cy, r):
    witch(d, cx, cy - 10, 0.8)
    for a in (20, 140, 260):
        x = cx + 90 * math.cos(math.radians(a))
        y = cy + 90 * math.sin(math.radians(a))
        circle(d, x, y, 36, GREEN, 50, 2)
        d.ellipse([x - 16, y - 12, x + 16, y + 14], fill=(40, 40, 50), outline=GREEN, width=3)
        arrow(d, x, y - 14, cx + (x - cx) * 0.35, cy + (y - cy) * 0.35 - 10, (230, 120, 120), 2)
    d.text((cx - 120, cy + 118), "남으면 마녀 회복 · 부수세요", font=f(14), fill=CREAM)


def s_curse(d, cx, cy, r):
    witch(d, cx, cy - 90, 0.8)
    a, b = (cx - 80, cy + 30), (cx + 80, cy + 50)
    d.line([a, b], fill=(120, 80, 220), width=4)
    player(d, *a, (170, 120, 255), "낙인")
    player(d, *b, (170, 120, 255), "낙인")
    circle(d, cx, cy + 40, 36, GREEN, 40, 2)
    d.text((cx - 70, cy + 100), "5초 안에 3칸 안으로 모이기", font=f(14), fill=CREAM)


SKILLS = [
    ("달빛 낙하", "달빛 스킬 · 띄움", ["발밑 원 → 1.5초 뒤 달빛이 떨어짐", "원 안 피해 11 + 띄움, 최대 3명"], s_moonfall),
    ("초승달 베기", "달빛 스킬", ["마녀 → 한 명 방향 긴 선, 2초 뒤 베기", "선 위 피해 10"], s_crescent),
    ("별똥별", "달빛 스킬", ["원 9개가 8틱 간격으로 뜨고 1.5초 뒤 낙하", "원 안 피해 9"], s_starfall),
    ("달빛 순간이동", "달빛 스킬 · 밀침", ["착지 원 5.5칸 → 1.5초 뒤 마녀가 이동·폭발", "피해 12 + 밀치며 띄움"], s_blink),
    ("어둠 안개", "달빛 스킬 · 33% 이하", ["전원 시야 흐림·둔화 3초", "피해 없음"], s_mist),
    ("달빛 족쇄", "달빛 스킬 · 속박 · 33% 이하", ["발밑 원 → 2초 뒤 그 자리 사람 이동 불가", "곁에 동료가 서면 빨리 풀림"], s_bind),
    ("독 물약 투척", "마녀 스킬", ["최대 4명 위치로 물약이 날아와 터짐", "피해 8 + 독, 4초 독 구름"], s_potions),
    ("빗자루 돌진", "마녀 스킬 · 66% 이하 · 날려보냄", ["넓은 선 2초 표시 → 마녀가 끝까지 돌진", "스친 사람 피해 14 + 옆으로 날려보냄"], s_broom),
    ("가마솥", "마녀 스킬 · 66% 이하", ["가마솥 3개가 12초 끓음: 남은 수만큼 마녀 매초 1% 회복", "부수면 회복 중단, 남으면 폭발·크게 회복"], s_cauldron),
    ("저주 낙인", "마녀 스킬 · 33% 이하", ["두 명에게 낙인, 5초 안에 서로 3칸 안으로 모이기", "실패하면 둘 다 피해 18 + 시듦"], s_curse),
]


def main():
    imgs = []
    for i, (t, sub, lines, fn) in enumerate(SKILLS, 1):
        img = panel(i, t, sub, lines, fn)
        img.save(OUT / f"witch_skill_{i:02d}.png")
        imgs.append(img)
    cols = 5
    rows = (len(imgs) + cols - 1) // cols
    sheet = Image.new("RGBA", (cols * W, rows * H), BG + (255,))
    for i, im in enumerate(imgs):
        sheet.alpha_composite(im, ((i % cols) * W, (i // cols) * H))
    sheet.save(OUT / "witch_skills.png")
    print("saved", len(imgs))


if __name__ == "__main__":
    main()
