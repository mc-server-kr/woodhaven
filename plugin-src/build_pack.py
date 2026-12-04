"""우드헤이븐 리소스팩 생성기 → plugins/WoodhavenCore/pack.zip

16x16 픽셀 아트를 코드로 그린다 (문자 지도 또는 절차적). 1.21.10 (resource pack format 69) 기준:
assets/woodhaven/items/<id>.json → models/item/<id>.json → textures/item/<id>.png
작물 단계: models/block/<crop>_stage<n>.json (parent minecraft:block/crop) + 같은 이름의 item 정의.
실행: python build_pack.py (테스트 서버) / python build_pack.py live (실제 서버)
"""
import hashlib
import io
import json
import zipfile
from pathlib import Path

from PIL import Image

import sys
# 기본은 테스트 서버에 넣는다. 실제 서버: python build_pack.py live
_SERVER = Path(__file__).resolve().parent.parent
OUT = (_SERVER if "live" in sys.argv[1:] else _SERVER.parent / "WoodhavenTestServer") / "plugins" / "WoodhavenCore" / "pack.zip"
NS = "woodhaven"


def hexc(h, a=255):
    h = h.lstrip("#")
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), a)


def from_map(rows, palette):
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(rows):
        assert len(row) == 16, (row, len(row))
        for x, ch in enumerate(row):
            if ch != ".":
                img.putpixel((x, y), hexc(palette[ch]))
    return img


# ------------------------------------------------------------------ 수확물

PRODUCE = {
    "tomato": (["................",
                ".......gg.......",
                ".....g.gg.g.....",
                "......gGGg......",
                "....rrrggrrr....",
                "...rRRrrrrrrr...",
                "..rRWRrrrrrrrr..",
                "..rRRrrrrrrrrr..",
                "..rrrrrrrrrrrd..",
                "..rrrrrrrrrrrd..",
                "..rrrrrrrrrrdd..",
                "...rrrrrrrrdd...",
                "....rrrrrddd....",
                ".....dddddd.....",
                "................",
                "................"],
               {"r": "#d8342b", "R": "#f06a55", "W": "#ffd0c4", "d": "#9c1f1a", "g": "#4f9a3a", "G": "#2f6b25"}),
    "cabbage": (["................",
                 "................",
                 ".....LLLLLL.....",
                 "...LLlllllLLL...",
                 "..LlllGlllllLL..",
                 "..LllllGllllLL..",
                 ".LllGlllGlllllL.",
                 ".LlllGllGllGllL.",
                 ".LllllGlGlGlllL.",
                 ".LlllllGGGllllL.",
                 "..LlllllGlllll..",
                 "..LLllllllllLL..",
                 "...LLLlllllLL...",
                 ".....LLLLLL.....",
                 "................",
                 "................"],
                {"L": "#3f7a32", "l": "#9fd47a", "G": "#6aa84f"}),
    "corn": (["................",
              ".......h........",
              "......hHh.......",
              ".....hyYyh......",
              ".....yYyYy......",
              "....HyYyYyH.....",
              "....hYyYyYh.....",
              "....HyYyYyH.....",
              "....hYyYyYh.....",
              "....HyYyYyH.....",
              "....hhYyYhh.....",
              ".....hHyHh......",
              "......hHh.......",
              ".......h........",
              "................",
              "................"],
             {"y": "#f2c12e", "Y": "#ffe27a", "h": "#7fb24a", "H": "#4f8030"}),
    "onion": (["................",
               ".......g........",
               ".......g........",
               "......gGg.......",
               "......pPp.......",
               ".....pPppp......",
               "....pPPpppp.....",
               "...pPWPpppdp....",
               "...pPPpppppd....",
               "...ppppppppd....",
               "...ppppppppd....",
               "....pppppdd.....",
               ".....ddddd......",
               "......t.t.......",
               "................",
               "................"],
              {"p": "#c9925a", "P": "#e3b77f", "W": "#f6dfba", "d": "#8a5a2b", "t": "#d8c8a0",
               "g": "#5f9e3c", "G": "#3f7a28"}),
    "strawberry": (["................",
                    "......g.g.......",
                    ".....gGgGg......",
                    "....rrgGgrr.....",
                    "...rRrrrrrrr....",
                    "...rRyrrryrr....",
                    "...rrrrrrrrr....",
                    "...ryrrryrrd....",
                    "....rrrrrrrd....",
                    "....rrryrrd.....",
                    ".....rrrrrd.....",
                    "......rrdd......",
                    ".......dd.......",
                    "................",
                    "................",
                    "................"],
                   {"r": "#e0303d", "R": "#ff7a85", "y": "#ffe08a", "d": "#a01826", "g": "#5aa83a", "G": "#2f6b25"}),
}

SEED_COLORS = {"tomato": ("#f3e2a6", "#b8a466"), "cabbage": ("#6b4a2f", "#3e2a18"), "corn": ("#f2c12e", "#b08a12"),
               "onion": ("#d9b98a", "#8a6a3a"), "strawberry": ("#e8c070", "#a0602a")}


def seeds(light, dark):
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for (x, y) in [(4, 5), (9, 4), (6, 9), (11, 9), (8, 12)]:
        for dx, dy in [(0, 0), (1, 0), (0, 1), (1, 1)]:
            img.putpixel((x + dx, y + dy), hexc(light))
        img.putpixel((x + 1, y + 1), hexc(dark))
    return img


# ------------------------------------------------------------------ 요리

BOWL = {"b": "#6b4a2f", "B": "#9c7448"}


def soup(color, light):
    rows = ["................"] * 5 + [
        "..cccccccccccc..",
        ".ccCCccccCCcccc.",
        ".bBBBBBBBBBBBBb.",
        ".bbBBBBBBBBBBbb.",
        "..bbBBBBBBBBbb..",
        "...bbbbbbbbbb...",
        "....bbbbbbbb....",
    ] + ["................"] * 4
    return from_map(rows, {**BOWL, "c": color, "C": light})


DISHES = {
    "tomato_soup": soup("#d8432b", "#f07a55"),
    "onion_soup": soup("#c08a3e", "#e3b77f"),
    "cabbage_roll": from_map(["................"] * 3 + [
        "....LLLLLLLL....",
        "..LLlllllllllL..",
        ".LlGllGllGllllL.",
        ".LlGllGllGllllL.",
        ".LlGllGllGllllL.",
        "..LLlllllllllL..",
        "....LLLLLLLL....",
    ] + ["................"] * 6, {"L": "#3f7a32", "l": "#a8d88a", "G": "#c98a5a"}),
    "corn_bread": from_map(["................"] * 4 + [
        "....oooooooo....",
        "..ooOOOOOOOOoo..",
        ".oOOyOOOyOOOOOo.",
        ".oOOOOyOOOOyOOo.",
        ".ooOOOOOOOOOOoo.",
        "..oooooooooooo..",
    ] + ["................"] * 6, {"o": "#9c6a2a", "O": "#e8b84a", "y": "#ffe27a"}),
    "strawberry_cake": from_map(["................"] * 2 + [
        "....r..r..r.....",
        "...WWWWWWWWWW...",
        "..WWrWWWWrWWWW..",
        "..WWWWWWWWWWWW..",
        "..CCCCCCCCCCCC..",
        "..cccccccccccc..",
        "..PPPPPPPPPPPP..",
        "..cccccccccccc..",
        "..CCCCCCCCCCCC..",
    ] + ["................"] * 5, {"W": "#fbf3e6", "r": "#e0303d", "C": "#f2d49a", "c": "#e0b870", "P": "#f08a9a"}),
}


def grilled_corn():
    rows, pal = PRODUCE["corn"]
    img = from_map(rows, {**pal, "y": "#d9a020", "Y": "#f0c860", "h": "#8a6a30", "H": "#5a4520"})
    for x, y in [(6, 5), (7, 7), (6, 9), (8, 8), (7, 4)]:
        img.putpixel((x, y), hexc("#5a3a14"))
    return img


# ------------------------------------------------------------------ 무기 (손에 드는 대각선 모양)

SWORD = ["..............OO",
         ".............OBO",
         "............OBWO",
         "...........OBWO.",
         "..........OBWO..",
         ".........OBWO...",
         "........OBWO....",
         ".......OBWO.....",
         "..GG..OBWO......",
         "...GGOBWO.......",
         "....GBWO........",
         "....HGG.........",
         "...HH.GG........",
         "..HH............",
         ".HH.............",
         "P..............."]
DAGGER = ["................"] * 4 + [
         "...........OO...",
         "..........OBO...",
         ".........OBWO...",
         "........OBWO....",
         "..GG...OBWO.....",
         "...GG.OBWO......",
         "....GGBWO.......",
         "....HGG.........",
         "...HH.GG........",
         "..HH............",
         ".HH.............",
         "P..............."]
HARPOON = ["............OOO.",
           "...........OBBO.",
           "..........OBWBO.",
           "..........BWBO..",
           ".........BBO.O..",
           "........HB......",
           ".......HH.......",
           "......HH........",
           ".....HH.........",
           "....HH..........",
           "...HH...........",
           "..HH............",
           ".HH.............",
           "HH..............",
           "H...............",
           "................"]
HAMMER = ["..........OOO...",
          ".........OBBBO..",
          "........OBWBBBO.",
          ".......OBWBBBBBO",
          "........OBBBBBO.",
          ".......HOBBBBO..",
          "......HH.OBBO...",
          ".....HH...OO....",
          "....HH..........",
          "...HH...........",
          "..HH............",
          ".HH.............",
          "HH..............",
          "H...............",
          "................",
          "................"]
GREATAXE = ["........OO......",
            ".......OBBO.....",
            "......OBWBBO....",
            ".....OBWBBBBO...",
            ".....OBBBBBBHO..",
            "......OBBBBHHO..",
            ".......OOBHHO...",
            "........HH.OO...",
            ".......HH.......",
            "......HH........",
            ".....HH.........",
            "....HH..........",
            "...HH...........",
            "..HH............",
            ".HH.............",
            "HH.............."]
WEAPONS = {
    "forest_sword": (SWORD, {"O": "#4f6e48", "B": "#cfe3c8", "W": "#f4fbf0", "G": "#5f9e3c", "H": "#6b4a2f",
                             "P": "#3f7a28"}),
    "frost_dagger": (DAGGER, {"O": "#3f7aa0", "B": "#bfe9ff", "W": "#f2fbff", "G": "#c8d4dc", "H": "#2e3a46",
                              "P": "#8fd3ff"}),
    "lake_harpoon": (HARPOON, {"O": "#2f6f6a", "B": "#6fc8b8", "W": "#d8fff6", "H": "#8a6238"}),
    "smith_hammer": (HAMMER, {"O": "#2e2e32", "B": "#6a6a72", "W": "#a8a8b0", "H": "#7a5230"}),
    "woodsman_greataxe": (GREATAXE, {"O": "#3a3a3e", "B": "#9a9aa2", "W": "#e0e0e6", "H": "#6b4a2f"}),
}

# 무기는 art.py의 더 세밀한 그림(10종)으로 대체, 새 요리와 레시피 아이템도 art.py에서
from art import NEW_DISHES, RECIPE_ICONS, WEAPONS  # noqa: E402


# ------------------------------------------------------------------ 작물 단계 (crop 모델: 십자 평면)

def stage(crop, n):
    """n = 0..3 (3 = 다 자람). 아래쪽(16행)이 땅."""
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    green, dark = hexc("#5aa83a"), hexc("#356e24")

    def px(x, y, c):
        if 0 <= x < 16 and 0 <= y < 16:
            img.putpixel((x, y), c)

    heights = {"tomato": [4, 8, 11, 13], "cabbage": [3, 5, 7, 8], "corn": [5, 9, 13, 16],
               "onion": [3, 5, 7, 8], "strawberry": [3, 5, 6, 7]}[crop]
    h = heights[n]
    stems = [2, 6, 9, 13] if crop != "cabbage" else [3, 7, 12]
    for i, sx in enumerate(stems):
        for y in range(16 - h, 16):
            px(sx + (1 if (y + i) % 5 == 0 else 0), y, green if (y + i) % 3 else dark)
        for y in range(16 - h + 1, 16, 3):  # 잎
            px(sx - 1, y, green)
            px(sx + 2, y + 1, dark)
    if crop == "cabbage" and n >= 2:  # 결구
        r = 2 if n == 2 else 4
        for x in range(8 - r, 8 + r):
            for y in range(16 - r * 2 + 1, 16):
                px(x, y, hexc("#9fd47a") if (x + y) % 3 else hexc("#6aa84f"))
    if crop == "onion" and n == 3:
        for x in range(5, 11):
            for y in range(13, 16):
                px(x, y, hexc("#c9925a") if (x + y) % 2 else hexc("#e3b77f"))
    if n == 3:
        fruit = {"tomato": "#d8342b", "corn": "#f2c12e", "strawberry": "#e0303d"}.get(crop)
        if fruit:
            spots = {"tomato": [(3, 6), (10, 5), (7, 9), (12, 8)], "corn": [(3, 4), (10, 6)],
                     "strawberry": [(4, 11), (8, 12), (12, 11)]}[crop]
            for x, y in spots:
                size = (2, 4) if crop == "corn" else (2, 2)
                for dx in range(size[0]):
                    for dy in range(size[1]):
                        px(x + dx, y + dy, hexc(fruit))
    elif n == 2 and crop in ("tomato", "strawberry"):
        for x, y in [(4, 8), (10, 7)] if crop == "tomato" else [(5, 12), (11, 12)]:
            px(x, y, hexc("#a8d06a"))
    return img


CROPS = ["tomato", "cabbage", "corn", "onion", "strawberry"]


def png(img):
    buf = io.BytesIO()
    img.save(buf, "PNG")
    return buf.getvalue()


def main():
    files = {}

    def item(id_, img, parent="minecraft:item/generated"):
        files[f"assets/{NS}/textures/item/{id_}.png"] = png(img)
        files[f"assets/{NS}/models/item/{id_}.json"] = json.dumps(
            {"parent": parent, "textures": {"layer0": f"{NS}:item/{id_}"}})
        files[f"assets/{NS}/items/{id_}.json"] = json.dumps(
            {"model": {"type": "minecraft:model", "model": f"{NS}:item/{id_}"}})

    for crop, (rows, pal) in PRODUCE.items():
        item(crop, from_map(rows, pal))
        item(f"{crop}_seeds", seeds(*SEED_COLORS[crop]))
    for id_, (rows, pal) in {**NEW_DISHES, **RECIPE_ICONS}.items():
        item(id_, from_map(rows, pal))
    for id_, img in DISHES.items():
        item(id_, img)
    item("grilled_corn", grilled_corn())
    for id_, (rows, pal) in WEAPONS.items():
        item(id_, from_map(rows, pal), parent="minecraft:item/handheld")
    for crop in CROPS:
        for n in range(4):
            id_ = f"{crop}_stage{n}"
            files[f"assets/{NS}/textures/block/{id_}.png"] = png(stage(crop, n))
            files[f"assets/{NS}/models/block/{id_}.json"] = json.dumps(
                {"parent": "minecraft:block/crop", "textures": {"crop": f"{NS}:block/{id_}"}})
            files[f"assets/{NS}/items/{id_}.json"] = json.dumps(
                {"model": {"type": "minecraft:model", "model": f"{NS}:block/{id_}"}})
    # 무료(CC0) 에셋 기반 32x32 그림으로 덮어쓴다 (art32.py)
    import art32
    for id_, img in art32.build().items():
        files[f"assets/{NS}/textures/item/{id_}.png"] = png(img)
    for id_, img in art32.stages().items():
        files[f"assets/{NS}/textures/block/{id_}.png"] = png(img)
    # 농사·요리 업그레이드 (farm_art.py): 새 작물 4종·황금 품종·퇴비·물뿌리개·새 요리 10종, 작물 성장 단계, 요리 솥 모델
    import farm_art
    for id_, img in farm_art.items().items():
        item(id_, img)
    for id_, img in farm_art.stages().items():
        files[f"assets/{NS}/textures/block/{id_}.png"] = png(img)
        files[f"assets/{NS}/models/block/{id_}.json"] = json.dumps(
            {"parent": "minecraft:block/crop", "textures": {"crop": f"{NS}:block/{id_}"}})
        files[f"assets/{NS}/items/{id_}.json"] = json.dumps(
            {"model": {"type": "minecraft:model", "model": f"{NS}:block/{id_}"}})
    import crop_flat2  # 작물 성장 단계 그림 v2 (2026-11-25): 작물마다 모양·색이 확실히 다르게 다시 그렸다. 위의 납작한 그림을 덮어쓴다
    for id_, img in crop_flat2.stages().items():
        files[f"assets/{NS}/textures/block/{id_}.png"] = png(img)
    # 작물 3D 모델(crop_models.py)은 쓰지 않는다 (2026-11-25 되돌림): 위의 납작한 십자 모델을 그대로 쓴다.
    # 다시 쓰려면 아래 두 줄의 주석을 풀면 된다.
    # import crop_models
    # files.update(crop_models.files(NS))
    files.update(farm_art.pot_files(NS))
    files.update(farm_art.sprinkler_files(NS))
    # 총: 3D 모델(guns3d.py) + 공용 재질 텍스처, 탄약 아이콘, 총소리(sounds.json)
    import guns3d
    g3 = guns3d.build(NS)
    files[f"assets/{NS}/textures/item/gun_atlas.png"] = png(g3["atlas"])
    for id_, model in g3["models"].items():
        files[f"assets/{NS}/models/item/{id_}.json"] = json.dumps(model)
        if id_.endswith("_aim"):
            continue
        # 조준 중(커스텀 모델 데이터 문자열 "aim")이면 견착 모델. 탄·조준이 바뀌어도 손을 다시 들어 올리지 않는다
        files[f"assets/{NS}/items/{id_}.json"] = json.dumps({
            "hand_animation_on_swap": False,
            "model": {"type": "minecraft:select", "property": "minecraft:custom_model_data", "index": 0,
                      "cases": [{"when": "aim", "model": {"type": "minecraft:model", "model": f"{NS}:item/{id_}_aim"}}],
                      "fallback": {"type": "minecraft:model", "model": f"{NS}:item/{id_}"}}})
    for id_, img in guns3d.ammo_icons().items():
        item(id_, img)
    # Shift+F 메뉴·숙련도 창 아이콘 (menu_icons.py)
    import menu_icons
    for id_, img in menu_icons.build().items():
        item(id_, img)
    import key_icons  # 열쇠·조각·정수·유물 임시 아이콘 (사용자 모델로 교체 예정)
    for id_, img in key_icons.build().items():
        item(id_, img)
    import item_models  # 사용자 3D 모델(열쇠·강화석·재료·총·근접 무기): 위의 임시 그림·총 모델을 덮어쓴다
    files.update(item_models.files(NS))
    import scarecrow_model  # 허수아비 모델 (바닐라 텍스처 큐브)
    files.update(scarecrow_model.files(NS))
    import witch_skill_fx  # 달빛 마녀 스킬 이펙트 모델 47개 (wfx_witch_*)
    files.update(witch_skill_fx.files(NS))
    import weapon_fx  # 무기 스킬 이펙트 모델 (wfx_<효과>_<층>)
    files.update(weapon_fx.files(NS))
    # Shift+F 메뉴 배경 (menu_bg.py): 글꼴 woodhaven:menu 의 글자 하나()가 6줄 상자 창을 통째로 덮는다.
    # 글자 윗변 = 제목 글줄 y(6) + 7 - ascent 이므로 ascent 13 이면 창 맨 위(0)에 닿고,
    # 제목은 창 안쪽 x=8 에서 시작하므로 (-8)로 창 왼쪽 끝에 맞춘다.
    #  은 이 글자를 지난 뒤 기본 글꼴 글자(소지금·레벨)를 DYN_X 에 놓기 위해 되돌리는 간격.
    import menu_bg
    bg = menu_bg.build()
    files[f"assets/{NS}/textures/font/menu.png"] = png(bg)
    files[f"assets/{NS}/font/menu.json"] = json.dumps({"providers": [
        {"type": "space", "advances": {"": -8, "": menu_bg.DYN_X - menu_bg.advance_px(bg)}},
        {"type": "bitmap", "file": f"{NS}:font/menu.png", "ascent": 13, "height": 256, "chars": [""]}]})
    # 보스 소환 제단 UI (boss_ui.py): 같은 방식, 2배 해상도 그림(512)을 높이 256 으로. 고른 카드마다 그림이 하나씩
    import boss_ui
    boss_providers = [{"type": "space", "advances": {"": -8}}]
    for i in range(len(boss_ui.BOSSES)):
        files[f"assets/{NS}/textures/font/boss_ui{i}.png"] = png(boss_ui.build(i))
        boss_providers.append({"type": "bitmap", "file": f"{NS}:font/boss_ui{i}.png", "ascent": 13, "height": 256,
                               "chars": [chr(0xE010 + i)]})
    files[f"assets/{NS}/font/boss_ui.json"] = json.dumps({"providers": boss_providers})
    # 강화대·열쇠 제작대 UI (table_ui.py): 같은 방식. 화면마다 글자가 하나씩 (0xE020 + 번호)
    import table_ui
    # : 글자 다음에 커서를 창 안쪽 x=9 로 되돌려 제목 띠에 기본 글꼴 값을 쓰게 한다 (글자 폭 = 불투명 열 수 x 256/512 + 1)
    tb = table_ui.build(0).split()[3].getbbox()
    table_providers = [{"type": "space", "advances": {"": -8, "": 9 - (tb[2] * 256 // 512 + 1)}}]
    for i in range(len(table_ui.SCREENS)):
        files[f"assets/{NS}/textures/font/table_ui{i}.png"] = png(table_ui.build(i))
        table_providers.append({"type": "bitmap", "file": f"{NS}:font/table_ui{i}.png", "ascent": 13, "height": 256,
                                "chars": [chr(0xE020 + i)]})
    files[f"assets/{NS}/font/table_ui.json"] = json.dumps({"providers": table_providers})
    # 서리 거인 3D 모델 (frost_model.py): 부위별 아이템 모델 woodhaven:frost_<부위>
    import bb_model
    files.update(bb_model.files("frost", "frost_golem", NS))
    files.update(bb_model.skill_files(NS))
    files.update(bb_model.files("root", "root_guardian", NS))
    import ignis_model
    files.update(ignis_model.files(NS))  # 불 보스 이그니스: woodhaven:ignis_<부위>
    import ignis_fx
    files.update(ignis_fx.files(NS))  # 이그니스 스킬 이펙트: woodhaven:ignis_fx_<이름>
    import nargas_model, nargas_fx_pack
    files.update(nargas_model.files(NS))  # 물 보스 나르가스 본체: woodhaven:nargas_<부위>
    files.update(nargas_fx_pack.files(NS))  # 나르가스 연출·소품 60개: woodhaven:nargas_fx_<이름>
    import witch_fx2
    files.update(witch_fx2.files(NS))  # 마녀 6스킬 이펙트 36개: woodhaven:wfx2_<이름>
    files.update(bb_model.files("witch", "moonlight_witch", NS))  # 달빛 마녀: woodhaven:witch_<부위> (최종 슬림 v2)
    import dex_ui
    files.update(dex_ui.files(NS))  # 도감 화면 그림(글꼴 woodhaven:dex_ui) + 미등록 칸 아이콘
    import hunt_ui
    files.update(hunt_ui.files(NS))  # 수렵 섬 이동 화면 그림(글꼴 woodhaven:hunt_ui)
    import animal_models
    files.update(animal_models.files(NS))  # 수렵 섬 동물 5종: woodhaven:<종>_m_<부위>
    files[f"assets/{NS}/sounds.json"] = json.dumps(guns3d.sounds_json())
    for ogg in sorted((Path(__file__).with_name("sounds_src") / "gun").glob("*.ogg")):
        files[f"assets/{NS}/sounds/gun/{ogg.name}"] = ogg.read_bytes()
    files[f"assets/{NS}/textures/font/scope.png"] = png(guns3d.scope_overlay())
    files[f"assets/{NS}/font/scope.json"] = json.dumps(guns3d.scope_font(NS))
    files["pack.mcmeta"] = json.dumps({"pack": {"description": "Woodhaven", "pack_format": 69,
                                                "min_format": 69, "max_format": 69}}, ensure_ascii=False)

    OUT.parent.mkdir(parents=True, exist_ok=True)
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w", zipfile.ZIP_DEFLATED) as z:
        for name in sorted(files):  # 같은 내용이면 같은 해시가 나오도록 정렬, 시간 고정
            info = zipfile.ZipInfo(name, date_time=(2026, 1, 1, 0, 0, 0))
            info.compress_type = zipfile.ZIP_DEFLATED
            z.writestr(info, files[name])
    OUT.write_bytes(buf.getvalue())
    print(f"{OUT} {len(files)} files, sha1 {hashlib.sha1(buf.getvalue()).hexdigest()}")

    # 미리보기 시트 (8배 확대)
    names = [n for n in files if n.endswith(".png")]
    sheet = Image.new("RGBA", (len(names) * 136, 136), (40, 40, 40, 255))
    for i, n in enumerate(sorted(names)):
        img = Image.open(io.BytesIO(files[n])).resize((128, 128), Image.NEAREST)
        sheet.alpha_composite(img, (i * 136 + 4, 4))
    sheet.save(Path(__file__).with_name("pack_preview.png"))


if __name__ == "__main__":
    main()
