"""무료(CC0) 픽셀 아트 에셋으로 만드는 32x32 아이템 그림 (build_pack.py가 쓴다).

출처 (assets_raw/ 에 원본 보관):
- Crumpaloo "Free 16x16 Food" (CC0) — 채소·과일
- ghostpixxells "Free Pixel foods" (CC0) — 음식 32x32
- JellySquish "Pixel art weapons pack" (CC0) — 무기 32x32
- Copernicus Void "Medieval Tools" (CC0, 단독 재판매 금지) — 무기·도구 32x32
에셋에 없는 것은 색을 바꾸거나 합쳐서 만든다.
"""
import colorsys
from pathlib import Path

from PIL import Image

RAW = Path(__file__).resolve().parent / "assets_raw"


def load(rel):
    return Image.open(RAW / rel).convert("RGBA")


def to32(img):
    """32x32 캔버스 가운데에 놓는다 (16x16은 2배로 키운다)"""
    if img.width <= 16 and img.height <= 16:
        img = img.resize((img.width * 2, img.height * 2), Image.NEAREST)
    out = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    out.alpha_composite(img, ((32 - img.width) // 2, (32 - img.height) // 2))
    return out


def recolor(img, hue=None, sat=None, val=1.0, mask=None):
    """픽셀마다 HSV를 바꾼다. hue: 0~1 로 고정, sat: 채도 고정값, val: 명도 배율. mask(h,s,v)가 True인 픽셀만."""
    out = img.copy()
    px = out.load()
    for y in range(out.height):
        for x in range(out.width):
            r, g, b, a = px[x, y]
            if a == 0:
                continue
            h, s, v = colorsys.rgb_to_hsv(r / 255, g / 255, b / 255)
            if mask and not mask(h, s, v):
                continue
            h2 = h if hue is None else hue
            s2 = s if sat is None else sat
            v2 = min(1.0, v * val)
            r2, g2, b2 = colorsys.hsv_to_rgb(h2, s2, v2)
            px[x, y] = (int(r2 * 255), int(g2 * 255), int(b2 * 255), a)
    return out


GRAY = lambda h, s, v: s < 0.22 and v > 0.3          # 칼날 같은 회색 금속
WARM_LIGHT = lambda h, s, v: v > 0.78 and s < 0.35     # 그릇 안쪽의 밝은 부분


# ------------------------------------------------------------------ 채소 시트 자르기

def sprites(sheet):
    """투명 배경 시트에서 붙어 있는 픽셀 덩어리별로 잘라 (x, y, 이미지) 목록을 돌려준다 (위→아래, 왼→오른쪽)"""
    a = sheet.load()
    w, h = sheet.size
    seen = set()
    out = []
    for y in range(h):
        for x in range(w):
            if (x, y) in seen or a[x, y][3] == 0:
                continue
            stack, pts = [(x, y)], []
            seen.add((x, y))
            while stack:
                cx, cy = stack.pop()
                pts.append((cx, cy))
                for dx in (-1, 0, 1):
                    for dy in (-1, 0, 1):
                        nx, ny = cx + dx, cy + dy
                        if 0 <= nx < w and 0 <= ny < h and (nx, ny) not in seen and a[nx, ny][3] > 0:
                            seen.add((nx, ny))
                            stack.append((nx, ny))
            if len(pts) < 12:
                continue
            xs, ys = [p[0] for p in pts], [p[1] for p in pts]
            out.append((min(xs), min(ys), sheet.crop((min(xs), min(ys), max(xs) + 1, max(ys) + 1))))
    # 줄 단위 정렬 (같은 줄 = y 차이 8 이하)
    out.sort(key=lambda t: (round(t[1] / 17), t[0]))
    return out


def _hex(h):
    h = h.lstrip("#")
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), 255)


def seed_bag(produce16, seed, seed_dark):
    """32x32 씨앗 봉지: 크래프트지 봉지, 접힌 입구, 입구 안 씨앗, 앞면 라벨에 작물 그림"""
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    px = img.load()
    out_c, paper, shade, light = _hex("#4a3218"), _hex("#c89a5a"), _hex("#a87a40"), _hex("#e0bc80")
    label, label_edge = _hex("#f4ead2"), _hex("#b8a070")
    x0, x1, y0, y1 = 6, 25, 9, 30                        # 봉지 몸통
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            edge = x in (x0, x1) or y == y1
            c = out_c if edge else (shade if x >= x1 - 3 else light if x <= x0 + 2 else paper)
            px[x, y] = c
    for x in range(x0, x1 + 1):                          # 입구: 톱니 모양 접힌 테두리
        top = y0 - (1 if x % 3 == 0 else 0)
        px[x, top] = out_c
        px[x, top + 1] = light if x % 3 else paper
    for x in range(x0 + 2, x1 - 1):                      # 입구 안 씨앗 더미
        for y in range(y0 - 4, y0):
            if (x - 16) ** 2 / 64 + (y - (y0 - 1)) ** 2 / 9 <= 1.0:
                px[x, y] = _hex(seed) if (x + y) % 3 else _hex(seed_dark)
    for x in range(x0 + 3, x1 - 2):                      # 라벨
        for y in range(14, 28):
            px[x, y] = label_edge if x in (x0 + 3, x1 - 3) or y in (14, 27) else label
    small = produce16.resize((12, 12), Image.NEAREST) if produce16.width > 12 or produce16.height > 12 else produce16
    img.alpha_composite(small, (16 - small.width // 2, 21 - small.height // 2))
    return img


def veggies():
    sheet = load("crumpaloo/Fruits And Veggies 2.png")
    sp = [s[2] for s in sprites(sheet)]
    return sp


# ------------------------------------------------------------------ 결과물

def build():
    """{아이템 id: 32x32 이미지}"""
    out = {}
    v = veggies()
    # 시트 순서 (6열): 0 파인애플 1 포도 2 배 3 칸탈루프 4 오렌지 5 라즈베리 / 6 산딸기 7 호박 8 배 9 블루베리 10 라임 11 브로콜리
    # 12 당근 13 양배추 14 옥수수 15 버섯 16 흰 양파 17 콩 / 18 호박류 19 고구마 20 순무 21 피망 22 자색 양파 23 사과
    # 24 바나나 25 딸기 26 토마토 27 레몬 28 풋사과 29 수박 / 30 고추 31 체리
    pick = {"cabbage": 13, "corn": 14, "onion": 16, "strawberry": 25, "tomato": 26}
    produce16 = {}
    for k, i in pick.items():
        produce16[k] = v[i]
        out[k] = to32(v[i])

    # 씨앗: 열린 종이 봉지 + 앞면에 작물 그림 + 입구로 보이는 씨앗
    seed_colors = {"tomato": ("#f3e2a6", "#b8a466"), "cabbage": ("#5a3e26", "#2e1e12"),
                   "corn": ("#f2c12e", "#a87a10"), "onion": ("#2a2a2a", "#555555"),
                   "strawberry": ("#e8c070", "#9a6a2a")}
    for k, img16 in produce16.items():
        out[k + "_seeds"] = seed_bag(img16, *seed_colors[k])
    kernel = lambda h, s, val: 0.08 < h < 0.2 and s > 0.3   # 노란 낟알 (초록 껍질 제외)
    out["grilled_corn"] = to32(recolor(produce16["corn"], hue=0.07, sat=0.85, val=0.62, mask=kernel))
    out["honey_corn"] = to32(recolor(produce16["corn"], hue=0.075, sat=1.0, val=1.15, mask=kernel))

    g = lambda n: load(f"ghostpixxells/{n}.png")
    out["tomato_pasta"] = g("94_spaghetti")
    out["strawberry_cake"] = g("90_strawberrycake")
    out["fish_platter"] = g("89_salmon_dish")
    out["onion_pie"] = g("05_apple_pie")
    out["corn_bread"] = recolor(g("65_loafbread"), hue=0.13, mask=lambda h, s, val: s > 0.3)
    out["strawberry_toast"] = recolor(g("48_garlicbread"), hue=0.98, sat=0.8, val=0.9,
                                      mask=lambda h, s, val: 0.1 < h < 0.45 and val > 0.55)
    out["strawberry_milk"] = recolor(g("61_jam"), hue=0.95, sat=0.35, val=1.35,
                                     mask=lambda h, s, val: h > 0.8 or h < 0.05)
    out["cabbage_roll"] = recolor(g("18_burrito"), hue=0.27, sat=0.5, mask=lambda h, s, val: 0.05 < h < 0.18)
    bowl = g("04_bowl")
    for k, (hue, sat) in {"tomato_soup": (0.02, 0.85), "onion_soup": (0.08, 0.7), "corn_chowder": (0.13, 0.55),
                          "veggie_stew": (0.06, 0.75)}.items():
        out[k] = recolor(bowl, hue=hue, sat=sat, val=0.95, mask=WARM_LIGHT)
    lamp = g("32_curry")
    out["life_lamp"] = recolor(lamp, hue=0.36, mask=lambda h, s, val: s > 0.25)
    out["combat_lamp"] = recolor(lamp, hue=0.0, mask=lambda h, s, val: s > 0.25)

    j = lambda n: load(f"jellysquish/JellySquish Weapons Pack/{n}.png")
    m = lambda n: load(f"medieval/Medieval Tools/{n}.png")
    out["forest_sword"] = j("sword")
    out["frost_dagger"] = recolor(j("green_knife"), hue=0.55, sat=0.45, val=1.1, mask=lambda h, s, val: s > 0.15)
    out["lake_harpoon"] = j("spear")
    out["storm_harpoon"] = recolor(j("spear"), hue=0.14, sat=0.8, val=1.1, mask=lambda h, s, val: s > 0.2)
    out["smith_hammer"] = j("Hammer")
    out["woodsman_greataxe"] = m("War Axe") if (RAW / "medieval/Medieval Tools/War Axe.png").exists() else m("Hammer")
    out["moonlight_rapier"] = recolor(m("Sword"), hue=0.75, sat=0.25, val=1.1, mask=GRAY)
    out["wolf_machete"] = j("saw_blade_sword")
    out["steel_claymore"] = j("arched_sword")
    out["shadow_dagger"] = recolor(j("red_knife"), hue=0.77, val=0.75, mask=lambda h, s, val: s > 0.2)
    return out


def stages():
    """작물 성장 단계 32x32 (crop 모델: 십자 평면). 다 자란 단계에는 실제 수확물 그림을 얹는다."""
    from build_pack import stage as stage16
    v = veggies()
    fruit = {"cabbage": v[13], "corn": v[14], "onion": v[16], "strawberry": v[25], "tomato": v[26]}
    out = {}
    for crop, img in fruit.items():
        for n in range(4):
            base = stage16(crop, min(n, 2)).resize((32, 32), Image.NEAREST)
            if n == 3:
                if crop in ("cabbage", "onion"):      # 땅 위에 한 통
                    base.alpha_composite(img, (8, 32 - img.height))
                elif crop == "corn":                  # 키 큰 줄기에 옥수수 두 자루
                    base.alpha_composite(img, (2, 2))
                    base.alpha_composite(img.transpose(Image.FLIP_LEFT_RIGHT), (16, 8))
                else:                                 # 토마토·딸기 열매 세 개
                    small = img.resize((img.width * 3 // 4, img.height * 3 // 4), Image.NEAREST)
                    for x, y in ((2, 10), (17, 6), (10, 18)):
                        base.alpha_composite(small, (x, y))
            out[f"{crop}_stage{n}"] = base
    return out
