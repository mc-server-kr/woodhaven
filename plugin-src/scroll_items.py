"""포획 스크롤 아이템 그림 생성기 (+ 사냥 강화석 3D 모델, 수렵 화면 그림 hunt_ui 도 같이 넣는다): 동물마다(사슴·멧돼지·늑대·독수리·상어) 양피지 두루마리에 그 동물 실루엣을 그린 32x32 평면 아이템.
희귀(이로치)는 금테·금빛 잉크. 리소스팩 zip 에 바로 넣는다 (textures/item/skills/scroll_<종>[_s].png, models/item, items).
플러그인 HuntGear.scroll() 이 woodhaven:scroll_<종>[_s] 모델을 쓴다.
실행: python scroll_items.py <pack.zip 경로> [미리보기.png]
"""
import io
import json
import sys
import zipfile

from PIL import Image

# 실루엣 (# = 잉크, . = 빈칸). 18 x 14 칸, 두루마리 가운데에 놓는다
ART = {
    "deer": [
        "..#...#...........",
        "..#.#.#.#.........",
        "...###.##.........",
        ".....##...........",
        "....####..........",
        "....#####.........",
        ".....####.........",
        ".....###########..",
        "......###########.",
        "......##########..",
        "......##.....##...",
        "......#.#....#.#..",
        "......#.#....#.#..",
        "......#.#....#.#..",
    ],
    "boar": [
        "..................",
        "..................",
        "........#.#.#.....",
        "......##########..",
        "....#############.",
        "..###############.",
        ".################.",
        "#.###############.",
        ".################.",
        "..#.############..",
        "....##.......##...",
        "....##.......##...",
        "....#.#.....#.#...",
        "..................",
    ],
    "wolf": [
        "...#.#............",
        "...####...........",
        "..#####...........",
        ".######...........",
        "..#####...........",
        "...#####......##..",
        "....############..",
        "....#############.",
        "....###########...",
        ".....##......##...",
        ".....##......##...",
        ".....#.#.....#.#..",
        ".....#.#.....#.#..",
        "..................",
    ],
    "eagle": [
        "..................",
        "#................#",
        "##..............##",
        "###....###.....###",
        ".####..####...####",
        "..#############...",
        "...###########....",
        ".....#######......",
        "......#####.......",
        "......#####.......",
        ".......###........",
        "......#.#.#.......",
        "..................",
        "..................",
    ],
    "shark": [
        "..................",
        "..................",
        "........#.........",
        ".......##.........",
        "......###.........",
        "....##########....",
        "..##############.#",
        ".#################",
        "..#############.##",
        "....#########....#",
        "......#...#.......",
        "..................",
        "..................",
        "..................",
    ],
}

PAPER = (233, 214, 168, 255)
PAPER_DARK = (205, 178, 124, 255)
PAPER_EDGE = (160, 124, 76, 255)
ROD = (110, 70, 38, 255)
ROD_LIGHT = (150, 102, 58, 255)
INK = (64, 42, 26, 255)
GOLD = (214, 168, 52, 255)
GOLD_DARK = (160, 116, 30, 255)


def draw(species, rare):
    im = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    px = im.load()
    x0, x1, y0, y1 = 4, 27, 6, 25  # 양피지
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            edge = x in (x0, x1)
            shade = (x + y * 3) % 7 == 0
            px[x, y] = PAPER_EDGE if edge else (PAPER_DARK if shade else PAPER)
    border = GOLD if rare else PAPER_DARK
    for x in range(x0 + 1, x1):
        px[x, y0 + 1] = border
        px[x, y1 - 1] = border
    for y in range(y0 + 1, y1):
        px[x0 + 1, y] = border
        px[x1 - 1, y] = border
    for yy in (y0 - 2, y0 - 1, y1 + 1, y1 + 2):  # 위아래 말린 막대
        for x in range(x0 - 2, x1 + 3):
            px[x, yy] = ROD_LIGHT if yy in (y0 - 2, y1 + 1) else ROD
    for yy in (y0 - 2, y0 - 1, y1 + 1, y1 + 2):
        for x in (x0 - 3, x1 + 3):
            px[x, yy] = GOLD_DARK if rare else ROD
    art = ART[species]
    ox, oy = x0 + 3, y0 + 3
    ink = GOLD_DARK if rare else INK
    for r, row in enumerate(art):
        for c, ch in enumerate(row):
            if ch == "#":
                px[ox + c, oy + r] = ink
    if rare:  # 반짝이
        for x, y in ((x1 - 3, y0 + 3), (x0 + 3, y1 - 3), (x1 - 4, y1 - 4)):
            px[x, y] = (255, 246, 190, 255)
    return im


def ids():
    for sp in ART:
        for rare in (False, True):
            yield sp, rare, "scroll_" + sp + ("_s" if rare else "")


def inject(pack):
    with zipfile.ZipFile(pack) as z:
        entries = {n: z.read(n) for n in z.namelist()}
    for sp, rare, key in ids():
        buf = io.BytesIO()
        draw(sp, rare).save(buf, "PNG")
        entries[f"assets/woodhaven/textures/item/skills/{key}.png"] = buf.getvalue()
        entries[f"assets/woodhaven/models/item/{key}.json"] = json.dumps(
            {"parent": "minecraft:item/generated", "textures": {"layer0": f"woodhaven:item/skills/{key}"}}).encode()
        entries[f"assets/woodhaven/items/{key}.json"] = json.dumps(
            {"model": {"type": "minecraft:model", "model": f"woodhaven:item/{key}"}}).encode()
    import item_models  # 사냥 강화석 3D 모델 (hunt_items.py 가 만든 models/items/hunt_stone)
    for n, data in item_models.files("woodhaven").items():
        if "hunt_stone" in n:
            entries[n] = data if isinstance(data, bytes) else data.encode()
    import hunt_ui  # 수렵 제작대·강화대·사냥꾼 화면 그림 (사냥 강화석 카드)
    entries.update(hunt_ui.files("woodhaven"))
    tmp = pack + ".tmp"
    with zipfile.ZipFile(tmp, "w", zipfile.ZIP_DEFLATED) as z:
        for n, b in entries.items():
            z.writestr(n, b)
    import os
    os.replace(tmp, pack)


def preview(path):
    sheet = Image.new("RGBA", (32 * 5 * 8, 32 * 2 * 8), (60, 60, 60, 255))
    for i, (sp, rare, key) in enumerate(ids()):
        im = draw(sp, rare).resize((256, 256), Image.NEAREST)
        sheet.alpha_composite(im, ((i // 2) * 256, (i % 2) * 256))
    sheet.save(path)


if __name__ == "__main__":
    if len(sys.argv) > 2:
        preview(sys.argv[2])
    if sys.argv[1] != "-":
        inject(sys.argv[1])
        print("scroll models ->", sys.argv[1])
