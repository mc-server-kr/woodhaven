"""광장 상점 건물: 직업마다 콘셉트가 다른 건물 7채.

모두 생성 좌표(정면 = 북쪽, z=0 이 정면 벽, 박공이 정면)로 만든다. 정면에는 판매창(계산대 + 뚫린 창)과
문이 있고, 상인은 판매창 안쪽에 서서 밖을 본다. 각 함수는 (Build, w, d, 상인 위치, 표지판 목록)을 돌려준다.
"""
from build_woodhaven import (Build, COBBLE_MIX, STONE_MIX, door, gable_house, hang_lantern, lantern, log, slab,
                             stairs, window)


def shop_front(b, g, w, base, door_x, win_xs, title):
    """정면(z=0)에 문, 판매창, 간판을 단다. 상인 위치와 표지판을 돌려준다."""
    top, mid = g["top"], g["mid"]
    door(b, door_x, base + 1, 0, "south")
    if base >= 1:
        stairs(b, door_x, base, -1, "spruce", "south")
    for x in win_xs:
        log(b, x, base + 1, 0, "stripped_spruce_log", "x")  # 계산대
        for y in range(base + 2, top):
            b.remove(x, y, 0)
    cx = win_xs[len(win_xs) // 2]
    lantern(b, win_xs[-1], base + 2, 0, hanging=False)
    b.set(mid, top + 1, -1, "spruce_wall_sign", facing="north", waterlogged="false")
    hang_lantern(b, mid, 3 if w > 7 else 2, top - 1, g["ry"](mid) - 1)
    return (cx, base + 1, 1), [((mid, top + 1, -1), title)]


def flowerbed(b, xs, z, y=0, flowers=("poppy", "oxeye_daisy", "fern", "cornflower", "lily_of_the_valley")):
    for i, x in enumerate(xs):
        b.set(x, y, z, "moss_block")
        b.set(x, y + 1, z, flowers[i % len(flowers)])


def lumber_shed():
    """목재상: 옆벽이 트인 목재 창고. 안에 여러 나무 원목이 쌓여 있다."""
    b = Build("lumber", "", "", seed=201)
    w, d, base = 11, 9, 0
    m = dict(found=COBBLE_MIX, floor="spruce_planks", wall="spruce_planks", gable="spruce_planks",
             beam="stripped_spruce_log", post="spruce_log", roof="spruce", ridge="spruce_planks")
    g = gable_house(b, w, d, wall_h=4, mats=m, base=base, flare=True)
    top = g["top"]
    for x in (0, w - 1):  # 옆벽을 기둥만 남기고 튼다
        for z in range(1, d - 1):
            if z not in (4, 8):
                for y in range(base + 1, top):
                    b.remove(x, y, z)
    woods = ["dark_oak_log", "birch_log", "oak_log", "cherry_log", "spruce_log", "pale_oak_log"]
    for i, z in enumerate(range(2, d - 1)):
        for y in (base + 1, base + 2):
            for x in (1, 2, w - 3, w - 2):
                log(b, x, y, z, woods[(i + y + x) % len(woods)], "z")
    npc, signs = shop_front(b, g, w, base, 2, [6, 7, 8], ["목재상", "나무 · 묘목"])
    log(b, w + 1, 1, 2, "stripped_spruce_log", "y")  # 장작 패는 그루터기
    for i in range(3):
        log(b, w + 1, 1, 4 + i, "spruce_log", "x")
    return b, w, d, npc, signs


def mason_workshop():
    """건축 자재상: 석재 벽돌 벽에 짙은 심층암 지붕, 앞에 석재 견본과 석재 절단기."""
    b = Build("mason", "", "", seed=202)
    w, d, base = 9, 9, 0
    m = dict(found=COBBLE_MIX, floor="polished_andesite", wall="stone_bricks", gable="stone_bricks",
             beam="stripped_spruce_log", post="spruce_log", roof="deepslate_tile", ridge="deepslate_tiles")
    g = gable_house(b, w, d, wall_h=4, mats=m, base=base, flare=True)
    window(b, "west", 4, base + 2, base + 3, 0, flowerbed=False)
    window(b, "east", 6, base + 2, base + 3, w - 1, flowerbed=False)
    npc, signs = shop_front(b, g, w, base, 1, [5, 6, 7], ["건축 자재상", "돌 · 유리 · 조명"])
    samples = ["stone_bricks", "calcite", "tuff_bricks", "deepslate_tiles", "mossy_stone_bricks", "polished_andesite"]
    for i, z in enumerate(range(1, 7)):  # 서쪽 바깥 석재 견본 더미
        b.set(-2, 1, z, samples[i])
        if i % 2 == 0:
            b.set(-2, 2, z, samples[(i + 3) % len(samples)])
    b.set(w + 1, 1, 1, "stonecutter", facing="north")
    for z in range(2, d - 1):  # 실내 진열
        b.set(w - 2, base + 1, z, samples[z % len(samples)])
    return b, w, d, npc, signs


def greenhouse():
    """원예상: 유리 벽 온실. 안팎으로 화단."""
    b = Build("garden", "", "", seed=203)
    w, d, base = 9, 9, 0
    m = dict(found=COBBLE_MIX, floor="spruce_planks", wall="glass", gable="spruce_planks",
             beam="stripped_spruce_log", post="spruce_log", roof="spruce", ridge="spruce_planks")
    g = gable_house(b, w, d, wall_h=4, mats=m, base=base, flare=True)
    npc, signs = shop_front(b, g, w, base, 1, [5, 6, 7], ["농부", "작물 · 씨앗 · 농기구"])
    for z in range(3, d - 1):  # 실내 화단 두 줄
        flowerbed(b, [1, 2], z, y=base)
        flowerbed(b, [w - 3, w - 2], z, y=base, flowers=("allium", "azure_bluet", "poppy", "cornflower"))
    b.set(4, base + 1, d - 2, "flowering_azalea")
    flowerbed(b, [-2, -1], -1)  # 정면 양옆 화단 (문과 판매창 앞은 비움)
    flowerbed(b, [w, w + 1], -1, flowers=("allium", "poppy"))
    b.set(-1, 1, 4, "composter", level="0")
    b.set(w, 1, 6, "firefly_bush")
    b.set(w, 0, 6, "moss_block")
    return b, w, d, npc, signs


def smithy():
    """대장장이: 조약돌 벽, 쇠창살 창, 큰 굴뚝, 안에 용암 가마솥과 모루."""
    b = Build("smith", "", "", seed=204)
    w, d, base = 9, 9, 0
    m = dict(found=COBBLE_MIX, floor="cobblestone", wall="cobblestone", gable="spruce_planks",
             beam="stripped_spruce_log", post="spruce_log", roof="spruce", ridge="spruce_planks")
    g = gable_house(b, w, d, wall_h=4, mats=m, base=base, flare=False)
    for z in (3, 6):
        for x in (0, w - 1):
            for y in (base + 2, base + 3):
                b.set(x, y, z, "iron_bars")
    npc, signs = shop_front(b, g, w, base, 1, [5, 6, 7], ["대장장이", "도구 · 쇠붙이"])
    # 뒤쪽 2x2 굴뚝 (용마루보다 높게)
    for x in (w - 3, w - 2):
        for z in (d - 3, d - 2):
            for y in range(base + 1, g["ry"](g["mid"]) + 2):
                b.set(x, y, z, b.pick(COBBLE_MIX))
    b.set(w - 3, base + 1, d - 3, "lava_cauldron")  # 화덕 (불빛)
    b.set(w - 2, g["ry"](g["mid"]) + 2, d - 2, "campfire", lit="true", signal_fire="false", facing="north",
          waterlogged="false")
    b.set(2, base + 1, d - 3, "anvil", facing="east")
    b.set(1, base + 1, d - 2, "blast_furnace", facing="east", lit="false")
    b.set(3, base + 1, d - 2, "grindstone", face="floor", facing="north")
    b.set(-1, 1, 3, "water_cauldron", level="3")  # 담금질 물통
    b.set(-1, 1, 5, "anvil", facing="north")
    return b, w, d, npc, signs


def library():
    """사서: 밝은 자작나무 벽의 2층 도서관. 층마다 책장."""
    b = Build("library", "", "", seed=205)
    w, d, base = 7, 9, 0
    m = dict(found=STONE_MIX, floor="spruce_planks", wall="birch_planks", gable="birch_planks",
             beam="stripped_dark_oak_log", post="dark_oak_log", roof="dark_oak", ridge="dark_oak_planks")
    g = gable_house(b, w, d, wall_h=8, mats=m, base=base, flare=True)
    top = g["top"]
    for z in (2, 6):
        for x, side in ((0, "west"), (w - 1, "east")):
            window(b, side, z, base + 2, base + 3, x, flowerbed=False)
            window(b, side, z, base + 6, base + 7, x, shutters=False, flowerbed=False)
    b.fill(1, base + 4, 3, w - 2, base + 4, d - 2, "spruce_planks")  # 2층 바닥 (앞쪽은 트임)
    for y in range(base + 1, base + 5):
        b.set(w - 2, y, 2, "ladder", facing="west", waterlogged="false")
    for z in range(4, d - 1):  # 책장
        for y in (base + 1, base + 2):
            b.set(1, y, z, "bookshelf")
        for y in (base + 5, base + 6):
            b.set(1, y, z, "bookshelf")
            b.set(w - 2, y, z, "bookshelf")
    b.set(w - 2, base + 1, 5, "chiseled_bookshelf", facing="west", slot_0_occupied="false",
          slot_1_occupied="false", slot_2_occupied="false", slot_3_occupied="false", slot_4_occupied="false",
          slot_5_occupied="false")
    b.set(3, base + 1, d - 2, "lectern", facing="north", has_book="false", powered="false")
    npc, signs = shop_front(b, g, w, base, 1, [3, 4, 5], ["사서", "책 · 실내 소품"])
    lantern(b, 3, base + 5, d - 2, hanging=False)
    return b, w, d, npc, signs


def dye_house():
    """염색공: 빨강·하양 줄무늬 차양, 색색 깃발, 양털 말리는 걸대."""
    b = Build("dyer", "", "", seed=206)
    w, d, base = 9, 9, 0
    m = dict(found=COBBLE_MIX, floor="spruce_planks", wall="spruce_planks", gable="spruce_planks",
             beam="stripped_spruce_log", post="spruce_log", roof="spruce", ridge="spruce_planks")
    g = gable_house(b, w, d, wall_h=4, mats=m, base=base, flare=True)
    top = g["top"]
    window(b, "west", 4, base + 2, base + 3, 0, flowerbed=False)
    npc, signs = shop_front(b, g, w, base, 1, [5, 6, 7], ["염색공", "양털 · 염료"])
    for i, x in enumerate(range(4, 9)):  # 줄무늬 차양
        b.set(x, top, -1, "red_wool" if i % 2 == 0 else "white_wool")
        slab(b, x, top - 1, -2, "spruce", "top")
        b.set(x, top, -2, "red_carpet" if i % 2 == 0 else "white_carpet")
    for x, color in ((0, "red"), (2, "yellow")):  # 정면 깃발
        b.set(x, top - 1, -1, f"{color}_wall_banner", facing="north")
    for z, color in ((2, "green"), (6, "blue")):
        b.set(w, top - 1, z, f"{color}_wall_banner", facing="east")
    for z in range(1, 7):  # 동쪽 바깥 양털 걸대
        b.set(w + 2, 1, z, "spruce_fence")
        b.set(w + 2, 2, z, ["white_carpet", "yellow_carpet", "green_carpet", "red_carpet", "light_blue_carpet",
                            "brown_carpet"][z - 1])
    for z in range(2, 6):
        b.set(1, base + 1, z, "water_cauldron", level="3")  # 염료 통
    b.set(w - 2, base + 1, d - 2, "loom", facing="north")
    for x, wl in zip(range(2, 6), ["white_wool", "red_wool", "yellow_wool", "green_wool"]):
        b.set(x, base + 1, d - 2, wl)
    return b, w, d, npc, signs


def fishing_hut():
    """어부: 부두 끝 물 위 오두막 (기둥은 물속으로)."""
    b = Build("fisher", "", "", seed=207)
    w, d, base = 7, 7, 0
    m = dict(found=[("spruce_planks", 1)], floor="spruce_planks", wall="spruce_planks", gable="spruce_planks",
             beam="stripped_spruce_log", post="spruce_log", roof="spruce", ridge="spruce_planks")
    g = gable_house(b, w, d, wall_h=3, mats=m, base=base, flare=False)
    for x, z in [(0, 0), (w - 1, 0), (0, d - 1), (w - 1, d - 1), (3, d - 1)]:
        for y in range(-4, 0):
            log(b, x, y, z, "spruce_log", "y")
    window(b, "west", 3, 2, 2, 0, flowerbed=False)
    window(b, "east", 3, 2, 2, w - 1, flowerbed=False)
    door(b, 3, 1, 0, "south")
    for x in (2, 3, 4):  # 안쪽 계산대
        log(b, x, 1, 3, "stripped_spruce_log", "x")
    lantern(b, 4, 2, 3, hanging=False)
    b.set(1, 1, 5, "barrel", facing="up", open="false")
    b.set(5, 1, 5, "barrel", facing="up", open="false")
    mid, top = g["mid"], g["top"]
    b.set(mid, top + 1, -1, "spruce_wall_sign", facing="north", waterlogged="false")
    hang_lantern(b, 3, 5, top, g["ry"](3) - 1)
    return b, w, d, (3, 1, 4), [((mid, top + 1, -1), ["어부", "물가의 물건"])]


def miner_shed():
    """광부: 돌벽 광산 오두막. 옆에 광석 진열과 레일."""
    b = Build("miner", "", "", seed=208)
    w, d, base = 7, 7, 0
    m = dict(found=COBBLE_MIX, floor="cobblestone", wall="cobblestone", gable="spruce_planks",
             beam="stripped_spruce_log", post="spruce_log", roof="spruce", ridge="spruce_planks")
    g = gable_house(b, w, d, wall_h=4, mats=m, base=base, flare=False)
    window(b, "west", 3, base + 2, base + 3, 0, flowerbed=False)
    npc, signs = shop_front(b, g, w, base, 1, [3, 4, 5], ["광부", "광물 · 석탄 · 돌"])
    for i, ore in enumerate(["coal_ore", "iron_ore", "copper_ore", "gold_ore", "redstone_ore", "lapis_ore"]):
        b.set(w + 1, 1 + i // 3, 1 + i % 3, ore)  # 옆 광석 진열 (두 단)
    for z in range(-3, 1):
        b.set(w + 2, 1, z, "rail", shape="north_south", waterlogged="false")
    b.set(w + 2, 1, 1, "barrel", facing="up", open="false")
    for x in (1, w - 2):
        b.set(x, base + 1, d - 2, "chest", facing="north", type="single", waterlogged="false")
    return b, w, d, npc, signs
