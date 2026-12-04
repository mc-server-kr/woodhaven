"""조합법 카드 이미지: Recipes.java 를 읽어 카테고리별 PNG (요리 / 무기 / 총 / 탄약) 를 만든다.

아이콘: 바닐라는 설치된 1.21.10 클라이언트 jar 의 텍스처, 이름은 게임의 ko_kr 언어 파일.
우드헤이븐 아이템은 리소스팩(pack.zip) 그림, 총은 3D 모델 옆모습을 그려서 쓴다.
설계도 가격은 catalog.py 에서. 출력: ../조합법_이미지/*.png
실행: python make_recipe_cards.py
"""
import io
import json
import math
import re
import zipfile
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

HERE = Path(__file__).resolve().parent
SERVER = HERE.parent
OUT = SERVER / "조합법_이미지"
MC = Path.home() / "curseforge" / "minecraft" / "Install"
CLIENT = zipfile.ZipFile(MC / "versions" / "1.21.10" / "1.21.10.jar")
PACK = zipfile.ZipFile(SERVER / "plugins" / "WoodhavenCore" / "pack.zip")
FONT = "C:/Windows/Fonts/malgun.ttf"
FONT_B = "C:/Windows/Fonts/malgunbd.ttf"


def lang():
    idx = json.loads((MC / "versions" / "1.21.10" / "1.21.10.json").read_text())["assetIndex"]["id"]
    objs = json.loads((MC / "assets" / "indexes" / f"{idx}.json").read_text())["objects"]
    h = objs["minecraft/lang/ko_kr.json"]["hash"]
    return json.loads((MC / "assets" / "objects" / h[:2] / h).read_text(encoding="utf-8"))


KO = lang()
JAVA = (HERE / "src" / "kr" / "woodhaven" / "core")


# ---------------------------------------------------------------- 이름

def custom_names():
    s = (JAVA / "CustomItems.java").read_text(encoding="utf-8")
    names = {}
    for m in re.finditer(r'(?:def|weapon)\("(\w+)",\s*Material\.\w+,\s*"([^"]+)"', s):
        names[m.group(1)] = m.group(2)
    for m in re.finditer(r'crop\("(\w+)",\s*"([^"]+)"', s):
        names[m.group(1)] = m.group(2)
        names[m.group(1) + "_seeds"] = m.group(2) + " 씨앗"
    g = (JAVA / "Guns.java").read_text(encoding="utf-8")
    for m in re.finditer(r'new Gun\("(\w+)",\s*"([^"]+)"', g):
        names[m.group(1)] = m.group(2)
    names.update({"pistol_ammo": "권총탄", "rifle_ammo": "소총탄", "shotgun_shell": "산탄"})
    return names


CUSTOM = custom_names()


def name(token):
    if token == "#planks":
        return "아무 나무 판자"
    if token.startswith("M:"):
        mat = token[2:].lower()
        return KO.get(f"item.minecraft.{mat}") or KO.get(f"block.minecraft.{mat}") or mat
    return CUSTOM.get(token, token)


# ---------------------------------------------------------------- 아이콘

ICON = 48
_icons = {}


def _vanilla(mat):
    mat = mat.lower()
    cands = [f"assets/minecraft/textures/item/{mat}.png", f"assets/minecraft/textures/block/{mat}.png",
             f"assets/minecraft/textures/block/{mat}_side.png", f"assets/minecraft/textures/block/{mat}_front.png",
             f"assets/minecraft/textures/block/{mat}_top.png"]
    if mat.endswith("_planks"):
        cands.insert(0, f"assets/minecraft/textures/block/{mat}.png")
    for c in cands:
        try:
            img = Image.open(io.BytesIO(CLIENT.read(c))).convert("RGBA")
            return img.crop((0, 0, img.width, img.width))  # 애니메이션 텍스처는 첫 칸만
        except KeyError:
            continue
    return None


def _gun_icon(gid):
    import guns3d
    data = guns3d.build()
    m, at = data["models"][gid], data["atlas"]
    S = 6
    img = Image.new("RGBA", (34 * S, 20 * S), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    quads = []
    for e in m["elements"]:
        f, t = e["from"], e["to"]
        cs = [(x, y) for x in (f[0], t[0]) for y in (f[1], t[1])]
        if "rotation" in e:
            r = e["rotation"]
            a = math.radians(r["angle"])
            ox, oy = r["origin"][0], r["origin"][1]
            cs = [(ox + (x - ox) * math.cos(a) - (y - oy) * math.sin(a), oy + (x - ox) * math.sin(a) + (y - oy) * math.cos(a))
                  for x, y in cs]
        u = e["faces"]["south"]["uv"]
        col = at.getpixel((int((u[0] + 1) * 4), int((u[1] + 1) * 4)))
        pts = [cs[0], cs[1], cs[3], cs[2]]
        quads.append((t[2], [((x + 9) * S, (20 - y) * S) for x, y in pts], col))
    for _, pts, col in sorted(quads, key=lambda q: q[0]):
        d.polygon(pts, fill=col, outline=(20, 20, 22, 255))
    bbox = img.getbbox()
    img = img.crop(bbox)
    side = max(img.size)
    sq = Image.new("RGBA", (side, side), (0, 0, 0, 0))
    sq.alpha_composite(img, ((side - img.width) // 2, (side - img.height) // 2))
    return sq


def icon(token):
    if token in _icons:
        return _icons[token]
    img = None
    if token == "#planks":
        img = _vanilla("OAK_PLANKS")
    elif token.startswith("M:"):
        img = _vanilla(token[2:])
    elif token in ("pistol", "revolver", "assault_rifle", "shotgun", "sniper", "hunting_rifle"):
        img = _gun_icon(token)
    else:
        try:
            img = Image.open(io.BytesIO(PACK.read(f"assets/woodhaven/textures/item/{token}.png"))).convert("RGBA")
        except KeyError:
            img = None
    if img is None:
        img = Image.new("RGBA", (16, 16), (200, 0, 200, 255))
    resample = Image.LANCZOS if img.width > 64 else Image.NEAREST
    img = img.resize((ICON, ICON), resample)
    _icons[token] = img
    return img


# ---------------------------------------------------------------- 조합법 읽기

def parse():
    s = (JAVA / "Recipes.java").read_text(encoding="utf-8")
    s = s[s.index("void register()"):]
    tok = lambda a: "M:" + a.split(".")[1] if a.startswith("Material.") else a.strip('"')
    out = []
    for m in re.finditer(r'dish\("(\w+)",\s*(\d+),\s*(.*?)\);', s, re.S):
        ings = [tok(a.strip()) for a in m.group(3).split(",")]
        out.append({"id": m.group(1), "count": int(m.group(2)), "shapeless": ings, "kind": "food"})
    for m in re.finditer(r'shaped\("(\w+)",\s*(true|false),\s*new String\[\]\{(.*?)\},\s*(.*?)\);', s, re.S):
        rows = re.findall(r'"([^"]*)"', m.group(3))
        pairs = re.findall(r"'(.)',\s*(Material\.\w+|\"#?\w+\")", m.group(4))
        key = {c: tok(v) for c, v in pairs}
        kind = "food" if m.group(2) == "false" else ("gun" if m.group(1) in CUSTOM and m.group(1) in
                                                     ("pistol", "revolver", "assault_rifle", "shotgun", "sniper", "hunting_rifle") else "weapon")
        out.append({"id": m.group(1), "count": 1, "shape": rows, "key": key, "kind": kind})
    for m in re.finditer(r'ammo\("(\w+)",\s*(\d+),\s*(.*?)\);', s, re.S):
        ings = [tok(a.strip()) for a in m.group(3).split(",")]
        out.append({"id": m.group(1), "count": int(m.group(2)), "shapeless": ings, "kind": "ammo"})
    return out


def prices():
    import catalog
    p = {}
    for rid, v in catalog.FOOD_RECIPES:
        p[rid] = ("사서의 요리책", v)
    for rid, v in catalog.WEAPON_RECIPES:
        p[rid] = ("대장장이의 무기 설계도", v)
    for rid, v in catalog.GUN_RECIPES:
        p[rid] = ("대장장이의 총 설계도", v)
    return p


# ---------------------------------------------------------------- 그리기

BG = (32, 34, 40)
CARD = (48, 51, 60)
SLOT = (139, 139, 139)
SLOT_IN = (55, 55, 55)
GOLD = (255, 200, 80)


def f(size, bold=False):
    return ImageFont.truetype(FONT_B if bold else FONT, size)


def slot(img, x, y, size=56):
    d = ImageDraw.Draw(img)
    d.rectangle([x, y, x + size - 1, y + size - 1], fill=SLOT_IN)
    d.line([x, y + size - 1, x + size - 1, y + size - 1], fill=(255, 255, 255), width=2)
    d.line([x + size - 1, y, x + size - 1, y + size - 1], fill=(255, 255, 255), width=2)
    d.line([x, y, x + size - 1, y], fill=(30, 30, 30), width=2)
    d.line([x, y, x, y + size - 1], fill=(30, 30, 30), width=2)


def card(r, price):
    W, H = 620, 270
    img = Image.new("RGB", (W, H), CARD)
    d = ImageDraw.Draw(img)
    title = name(r["id"]) + (f"  x{r['count']}" if r["count"] > 1 else "")
    d.text((18, 12), title, font=f(26, True), fill=(255, 255, 255))
    sub = ("모양 상관없음 (아무 칸에 넣어도 됨)" if "shapeless" in r else "제작대 모양 그대로")
    if price:
        sub += f"  ·  {price[0]} {price[1]:,}원"
    elif r["kind"] == "ammo":
        sub += "  ·  배울 필요 없음"
    d.text((18, 48), sub, font=f(15), fill=(190, 190, 200))
    # 3x3 칸
    gx, gy, S = 18, 80, 58
    grid = [[None] * 3 for _ in range(3)]
    if "shapeless" in r:
        for i, t in enumerate(r["shapeless"]):
            grid[i // 3][i % 3] = t
    else:
        for yy, row in enumerate(r["shape"]):
            for xx, ch in enumerate(row):
                if ch != " ":
                    grid[yy][xx] = r["key"][ch]
    for yy in range(3):
        for xx in range(3):
            slot(img, gx + xx * S, gy + yy * S)
            t = grid[yy][xx]
            if t:
                img.paste(icon(t), (gx + xx * S + 4, gy + yy * S + 4), icon(t))
    # 화살표와 결과
    ax = gx + 3 * S + 18
    d.polygon([(ax, gy + 75), (ax + 34, gy + 75), (ax + 34, gy + 63), (ax + 56, gy + 87), (ax + 34, gy + 111),
               (ax + 34, gy + 99), (ax, gy + 99)], fill=(200, 200, 200))
    rx = ax + 70
    slot(img, rx, gy + 51, 72)
    ri = icon(r["id"]).resize((64, 64), Image.NEAREST)
    img.paste(ri, (rx + 4, gy + 55), ri)
    if r["count"] > 1:
        d.text((rx + 46, gy + 98), str(r["count"]), font=f(20, True), fill=(255, 255, 255), stroke_width=2, stroke_fill=(0, 0, 0))
    # 재료 목록
    counts = {}
    for row in grid:
        for t in row:
            if t:
                counts[t] = counts.get(t, 0) + 1
    lx, ly = rx + 92, 82
    d.text((lx, ly - 4), "재료", font=f(16, True), fill=GOLD)
    for i, (t, n) in enumerate(counts.items()):
        y = ly + 24 + i * 26
        img.paste(icon(t).resize((22, 22), Image.NEAREST), (lx, y), icon(t).resize((22, 22), Image.NEAREST))
        d.text((lx + 28, y), f"{name(t)} x{n}", font=f(15), fill=(230, 230, 230))
    return img


def sheet(title, cards, path):
    cols = 2
    cw, ch = cards[0].size
    pad = 16
    rows = (len(cards) + cols - 1) // cols
    W = cols * cw + (cols + 1) * pad
    H = 80 + rows * ch + (rows + 1) * pad
    img = Image.new("RGB", (W, H), BG)
    d = ImageDraw.Draw(img)
    d.text((pad + 4, 20), title, font=f(34, True), fill=GOLD)
    for i, c in enumerate(cards):
        x = pad + (i % cols) * (cw + pad)
        y = 80 + pad + (i // cols) * (ch + pad)
        img.paste(c, (x, y))
    img.save(path)
    print(path, img.size)


def main():
    OUT.mkdir(exist_ok=True)
    rs = parse()
    pr = prices()
    groups = [("food", "요리 조합법 (사서의 요리책으로 배움)", "요리.png"),
              ("weapon", "무기 조합법 (대장장이의 무기 설계도로 배움)", "무기.png"),
              ("gun", "총 조합법 (대장장이의 총 설계도로 배움)", "총.png"),
              ("ammo", "탄약 조합법 (배울 필요 없음)", "탄약.png")]
    for kind, title, fname in groups:
        cards = [card(r, pr.get(r["id"])) for r in rs if r["kind"] == kind]
        if kind == "food":  # 구운 옥수수: 굽기
            g = Image.new("RGB", cards[0].size, CARD)
            d = ImageDraw.Draw(g)
            d.text((18, 12), name("grilled_corn"), font=f(26, True), fill=(255, 255, 255))
            d.text((18, 48), "화로 · 훈연기 · 모닥불에 굽기  ·  배울 필요 없음", font=f(15), fill=(190, 190, 200))
            for i, t in enumerate(["corn", "M:FURNACE", "M:SMOKER", "M:CAMPFIRE"]):
                slot(g, 18 + i * 70 if i == 0 else 120 + i * 62, 120)
                g.paste(icon(t), ((18 + i * 70 if i == 0 else 120 + i * 62) + 4, 124), icon(t))
            d.polygon([(400, 140), (430, 140), (430, 130), (450, 148), (430, 166), (430, 156), (400, 156)], fill=(200, 200, 200))
            slot(g, 470, 110, 72)
            gi = icon("grilled_corn").resize((64, 64), Image.NEAREST)
            g.paste(gi, (474, 114), gi)
            cards.append(g)
        sheet(title, cards, OUT / fname)


if __name__ == "__main__":
    main()
