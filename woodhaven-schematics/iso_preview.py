"""광장 미리보기: 블록 dict 를 남쪽(호수 쪽) 위에서 비스듬히 내려다본 그림으로 그린다 (PIL, 정육면체 단순화).

render(blocks, path, title): blocks = {(x, y, z): "minecraft:블록[...]"} 로컬 좌표.
화면: 오른쪽 = 동쪽(+x), 위쪽 = 북쪽(-z). 윗면과 남쪽 면, 동쪽 면을 그린다.
"""
from PIL import Image, ImageDraw, ImageFont

KEYS = [  # (이름에 들어간 말, 색) — 앞에 있을수록 먼저 맞춘다
    ("water", (52, 98, 200)), ("sea_lantern", (200, 235, 230)), ("lantern", (255, 205, 70)),
    ("glowstone", (255, 220, 120)), ("campfire", (255, 120, 30)),
    ("flowering_azalea_leaves", (190, 120, 190)), ("azalea_leaves", (90, 140, 50)), ("leaves", (48, 105, 45)),
    ("grass_block", (98, 160, 72)), ("moss", (90, 125, 50)), ("short_grass", (98, 160, 72)), ("fern", (80, 140, 60)),
    ("poppy", (210, 40, 40)), ("tulip", (230, 120, 170)), ("allium", (180, 120, 220)), ("cornflower", (70, 100, 220)),
    ("daisy", (240, 240, 230)), ("bluet", (230, 235, 245)), ("lily_of", (245, 245, 245)), ("dandelion", (240, 210, 40)),
    ("red_wool", (175, 45, 40)), ("red_carpet", (175, 45, 40)), ("red_concrete", (160, 40, 35)),
    ("red_stained", (200, 60, 55)), ("red_wall_banner", (175, 45, 40)), ("red_banner", (175, 45, 40)),
    ("white_concrete", (230, 232, 233)), ("white_wool", (235, 238, 238)), ("white_stained", (240, 240, 240)),
    ("white_carpet", (235, 238, 238)), ("white_terracotta", (210, 180, 160)), ("calcite", (225, 226, 222)),
    ("gold_block", (250, 210, 60)), ("pumpkin", (210, 130, 30)), ("bell", (230, 190, 60)), ("button", (60, 45, 30)), ("lightning_rod", (200, 120, 80)), ("yellow", (240, 200, 50)), ("blue_wool", (60, 70, 170)), ("blue_terracotta", (75, 60, 95)),
    ("lime", (120, 190, 40)), ("green", (85, 110, 30)), ("magenta", (190, 70, 180)), ("light_blue", (60, 170, 220)),
    ("gray_wall_banner", (110, 110, 110)), ("black", (30, 30, 35)), ("brown", (115, 75, 45)),
    ("mangrove", (125, 52, 46)), ("cyan", (22, 135, 145)), ("deepslate_tile", (62, 62, 70)), ("deepslate", (70, 70, 78)),
    ("dark_oak_log", (60, 45, 30)), ("stripped_dark_oak", (95, 70, 50)), ("dark_oak", (66, 45, 25)),
    ("stripped_spruce", (160, 120, 76)), ("spruce_log", (70, 50, 30)), ("spruce", (120, 88, 52)),
    ("birch", (215, 200, 150)), ("oak_log", (105, 82, 50)), ("oak", (160, 130, 80)), ("cherry", (220, 170, 170)),
    ("pale_oak", (220, 215, 205)), ("barrel", (135, 95, 55)), ("bookshelf", (130, 95, 55)), ("hay", (210, 175, 70)),
    ("glass", (195, 225, 235)), ("iron", (150, 150, 150)), ("chain", (90, 90, 100)),
    ("polished_diorite", (215, 215, 215)), ("diorite", (200, 200, 200)), ("smooth_stone", (185, 185, 185)),
    ("chiseled_stone", (135, 135, 135)), ("mossy", (115, 130, 100)), ("cracked", (130, 130, 130)),
    ("stone_brick", (148, 148, 148)), ("polished_andesite", (160, 162, 160)), ("andesite", (140, 140, 140)),
    ("cobble", (122, 122, 122)), ("gravel", (135, 128, 122)), ("dirt_path", (150, 120, 70)),
    ("dirt", (110, 80, 52)), ("podzol", (95, 65, 35)), ("sand", (218, 208, 160)), ("clay", (160, 165, 178)),
    ("tuff", (108, 110, 102)), ("ore", (128, 128, 128)), ("stone", (128, 128, 128)), ("melon", (110, 150, 40)),
    ("pumpkin", (210, 130, 30)), ("anvil", (70, 70, 70)), ("cauldron", (70, 70, 70)), ("rail", (120, 110, 100)),
    ("chest", (160, 110, 40)), ("target", (225, 220, 210)), ("sign", (140, 105, 60)), ("door", (110, 80, 45)),
    ("ladder", (150, 115, 70)), ("trapdoor", (100, 72, 40)),
]
_cache = {}


def color(s):
    n = s.split("[")[0].replace("minecraft:", "")
    if n not in _cache:
        _cache[n] = next((c for k, c in KEYS if k in n), (200, 0, 200))
    return _cache[n]


THIN = ("fence", "pane", "lantern", "chain", "banner", "sign", "carpet", "trapdoor", "ladder", "rail", "poppy",
        "tulip", "allium", "cornflower", "daisy", "bluet", "lily", "short_grass", "fern", "torch", "door", "wall",
        "rod", "dandelion", "bush", "petals", "litter", "button", "flower")


def render(blocks, path, title, area=(-28, -24, 84, 70), ymin=-3, S=10):
    x0, z0, x1, z1 = area
    TOP, SIDE = S * 0.55, S * 0.85  # 윗면 세로 길이, 옆면 높이
    ymax = 30
    W = int((x1 - x0 + 2) * S + 4)
    H = int((z1 - z0 + 2) * TOP + (ymax - ymin + 2) * SIDE)
    img = Image.new("RGB", (W, H), (28, 52, 30))
    d = ImageDraw.Draw(img)
    oy = (ymax + 1) * SIDE

    def scr(x, y, z):
        return (x - x0) * S + 2, (z - z0) * TOP - y * SIDE + oy

    sel = {p: s for p, s in blocks.items() if x0 <= p[0] <= x1 and z0 <= p[2] <= z1 and ymin <= p[1] <= ymax}
    for (x, y, z) in sorted(sel, key=lambda p: (p[2], p[1], p[0])):
        s = sel[(x, y, z)]
        above = sel.get((x, y + 1, z))
        south = sel.get((x, y, z + 1))
        east = sel.get((x + 1, y, z))
        water = "water" in s
        c = color(s)
        px, py = scr(x, y, z)
        thin = any(k in s for k in THIN)
        if thin:  # 얇은 블록은 작게
            d.rectangle([px + S * 0.3, py - SIDE * 0.9, px + S * 0.7, py + TOP], fill=c)
            continue
        if above is None or "water" not in s and any(k in above for k in THIN) or (water and "water" not in above):
            d.polygon([(px, py - SIDE), (px + S, py - SIDE), (px + S, py - SIDE + TOP), (px, py - SIDE + TOP)],
                      fill=c)
        if not water and (south is None or any(k in south for k in THIN) or "water" in south):
            cs = tuple(int(v * 0.72) for v in c)
            d.polygon([(px, py - SIDE + TOP), (px + S, py - SIDE + TOP), (px + S, py + TOP), (px, py + TOP)],
                      fill=cs, outline=tuple(int(v * 0.6) for v in c))
    try:
        font = ImageFont.truetype("malgun.ttf", 28)
    except OSError:
        font = ImageFont.load_default()
    d.rectangle([0, 0, W, 44], fill=(20, 20, 20))
    d.text((12, 6), title, fill=(240, 230, 200), font=font)
    img.save(path)
