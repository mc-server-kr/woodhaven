"""광장 발전 단계용 2층 상점 건물 (village_shops.py 의 1층 건물을 같은 자리에서 다시 짓는다).

규칙은 village_shops.py 와 같다: 생성 좌표에서 정면 = 북쪽(z=0), 폭 w·깊이 d 도 원래 건물과 같아서
market_plaza.BUILDINGS 의 좌표 변환을 그대로 쓰고, 상인은 원래와 같은 자리(판매창 안쪽)에 선다.
1층: 건물마다 다른 재료(돌·유리·통나무 등) / 2층: 앞뒤로 한 칸 튀어나온 반목조(회벽 + 짙은 목재 뼈대) / 가파른 박공지붕.
각 함수는 (Build, w, d, 상인 위치, 표지판 목록)을 돌려준다.
"""
from build_woodhaven import (Build, COBBLE_MIX, STONE_MIX, door, hang_lantern, lantern, log, slab, stairs,
                             trapdoor)
from village_shops import flowerbed


def _mix(b, m):
    return b.pick(m) if isinstance(m, list) else m


def townhouse(b, w, d, m, h1=4, h2=4, jetty=True, roof_oh=1):
    """2층 반목조 집. m: found, ground(1층 벽), floor, frame(뼈대 원목), beam(들보), plaster(2층 회벽), roof, ridge.
    1층 벽 y 1..h1-1, 2층 바닥·들보 y=h1, 2층 벽 y h1+1..top-1, 지붕 들보 y=top. 2층은 앞뒤로 한 칸(jetty) 나온다."""
    top = h1 + h2
    mid = (w - 1) // 2
    zf, zb = (-1, d) if jetty else (0, d - 1)
    L, R = -roof_oh, w - 1 + roof_oh

    def ry(x):
        return top + 1 + (x - L if x <= mid else R - x)

    def edge(x, z):
        return x in (0, w - 1) or z in (0, d - 1)

    for x in range(w):
        for z in range(d):
            b.set(x, 0, z, _mix(b, m["found"]) if edge(x, z) else m["floor"])
            if edge(x, z):
                for y in range(1, h1):
                    b.set(x, y, z, _mix(b, m["ground"]))
            elif (x, z) != (w - 2, d - 2):  # 사다리 구멍
                b.set(x, h1, z, m["floor"])
    for x, z in [(0, 0), (w - 1, 0), (0, d - 1), (w - 1, d - 1)]:
        for y in range(1, h1):
            log(b, x, y, z, m["frame"], "y")
    for x in range(w):  # 1층 들보 (2층 바닥 테두리)
        for z in (0, d - 1):
            log(b, x, h1, z, m["beam"], "x")
    for z in range(d):
        for x in (0, w - 1):
            log(b, x, h1, z, m["beam"], "z")
    if jetty:  # 튀어나온 2층 바닥 + 받침 계단
        for z, face in ((zf, "south"), (zb, "north")):
            for x in range(w):
                log(b, x, h1, z, m["beam"], "x")
                if x % 2 == 0:
                    stairs(b, x, h1 - 1, z, m["roof"], face, "top")

    # 2층 벽: 뼈대 기둥(모서리 + 2칸마다) 사이를 회벽으로
    for x in range(w):
        for z in range(zf, zb + 1):
            if not (x in (0, w - 1) or z in (zf, zb)):
                continue
            along_x = z in (zf, zb)
            post = (x in (0, w - 1) and z in (zf, zb)) or (along_x and x % 2 == 0) or (not along_x and (z - zf) % 3 == 0)
            for y in range(h1 + 1, top):
                if post:
                    log(b, x, y, z, m["frame"], "y")
                else:
                    b.set(x, y, z, m["plaster"])
            log(b, x, top, z, m["beam"], "x" if along_x else "z")

    # 박공벽 (회벽, 가운데 뼈대 + 작은 창)
    for z in (zf, zb):
        for x in range(w):
            for y in range(top + 1, ry(x) if x != mid else ry(x) - 1):
                if x == mid:
                    log(b, x, y, z, m["frame"], "y")
                else:
                    b.set(x, y, z, m["plaster"])
        if ry(mid) - 2 > top + 2:
            b.set(mid, top + 2, z, "glass_pane", east="true", west="true", north="false", south="false",
                  waterlogged="false")

    # 지붕
    for x in range(L, R + 1):
        for z in range(zf - roof_oh, zb + roof_oh + 1):
            if x < mid:
                stairs(b, x, ry(x), z, m["roof"], "east")
            elif x > mid:
                stairs(b, x, ry(x), z, m["roof"], "west")
            else:
                b.set(x, ry(x) - 1, z, m["ridge"])
                slab(b, x, ry(x), z, m["roof"])
    for z in range(zf - roof_oh, zb + roof_oh + 1):  # 처마 끝 반블록
        slab(b, L - 1, top + 1, z, m["roof"])
        slab(b, R + 1, top + 1, z, m["roof"])
    for z in (zf - roof_oh, zb + roof_oh):  # 박공 끝 처마 밑 (지붕 계단 아래를 막아 깔끔하게)
        for x in range(L, R + 1):
            if x != mid:
                stairs(b, x, ry(x) - 1, z, m["roof"], "west" if x < mid else "east", "top")

    # 사다리 (뒤쪽 동편 구석, 남쪽 벽에 붙음)
    for y in range(1, h1 + 1):
        b.set(w - 2, y, d - 2, "ladder", facing="north", waterlogged="false")
    return dict(top=top, mid=mid, ry=ry, zf=zf, zb=zb, L=L, R=R, h1=h1)


def pane(b, x, y, z, along):
    if along == "x":
        b.set(x, y, z, "glass_pane", east="true", west="true", north="false", south="false", waterlogged="false")
    else:
        b.set(x, y, z, "glass_pane", north="true", south="true", east="false", west="false", waterlogged="false")


def upper_window(b, g, wall, pos, w, flowers=("poppy", "oxeye_daisy", "cornflower")):
    """2층 창 (2칸 높이) + 덧창 + 창 아래 꽃상자. wall: north/south(pos=x) 또는 west/east(pos=z)"""
    h1, top = g["h1"], g["top"]
    y_lo, y_hi = h1 + 2, top - 1
    if wall in ("north", "south"):
        zw = g["zf"] if wall == "north" else g["zb"]
        out = -1 if wall == "north" else 1
        for y in range(y_lo, y_hi + 1):
            pane(b, pos, y, zw, "x")
            for off in (-1, 1):
                trapdoor(b, pos + off, y, zw + out, wall)
        b.set(pos, h1 + 1, zw + out, "moss_block")
        b.set(pos, h1 + 2, zw + out, flowers[pos % len(flowers)])
        trapdoor(b, pos, h1 + 1, zw + 2 * out, wall)
    else:
        xw = 0 if wall == "west" else w - 1
        out = -1 if wall == "west" else 1
        for y in range(y_lo, y_hi + 1):
            pane(b, xw, y, pos, "z")
            for off in (-1, 1):
                trapdoor(b, xw + out, y, pos + off, wall)
        b.set(xw + out, h1 + 1, pos, "moss_block")
        b.set(xw + out, h1 + 2, pos, flowers[pos % len(flowers)])
        trapdoor(b, xw + 2 * out, h1 + 1, pos, wall)


def ground_window(b, wall, pos, w, d, bars=False):
    """1층 창 (y 2..3)"""
    for y in (2, 3):
        if wall in ("west", "east"):
            x = 0 if wall == "west" else w - 1
            if bars:
                b.set(x, y, pos, "iron_bars")
            else:
                pane(b, x, y, pos, "z")
        else:
            z = 0 if wall == "north" else d - 1
            if bars:
                b.set(pos, y, z, "iron_bars")
            else:
                pane(b, pos, y, z, "x")


def front(b, g, w, door_x, win_xs, title, banner="red"):
    """정면: 문, 판매창(계산대 + 뚫린 창), 2층 간판과 양옆 깃발. 상인 위치와 표지판을 돌려준다"""
    h1, mid, zf = g["h1"], g["mid"], g["zf"]
    door(b, door_x, 1, 0, "south")
    for x in win_xs:
        log(b, x, 1, 0, "stripped_spruce_log", "x")
        for y in range(2, h1):
            b.remove(x, y, 0)
    lantern(b, win_xs[-1], 2, 0, hanging=False)
    hang_lantern(b, win_xs[len(win_xs) // 2], 2, 3, h1)
    sign = (mid, h1 + 2, zf - 1)
    b.set(*sign, "spruce_wall_sign", facing="north", waterlogged="false")
    for x in (mid - 1, mid + 1):
        b.set(x, top_banner_y(g), zf - 1, f"{banner}_wall_banner", facing="north")
    cx = win_xs[len(win_xs) // 2]
    return (cx, 1, 1), [(sign, title)]


def top_banner_y(g):
    return g["top"] - 1


def chimney(b, x, z, y0, y_top, mix):
    for y in range(y0, y_top + 1):
        b.set(x, y, z, b.pick(mix))
    b.set(x, y_top + 1, z, "campfire", lit="true", signal_fire="false", facing="north", waterlogged="false")


def upper_room(b, g, w, d, items):
    """2층 안 소품: (x, z, 블록) 목록 + 가운데 랜턴"""
    h1 = g["h1"]
    for x, z, bid, props in items:
        b.set(x, h1 + 1, z, bid, **props)
    lantern(b, g["mid"], h1 + 1, d - 3, hanging=False)


PLASTER = "calcite"
DARK = dict(frame="dark_oak_log", beam="stripped_dark_oak_log")


# ---------------------------------------------------------------- 상점별

def lumber_shed():
    """목재상: 1층은 기둥만 있는 트인 목재 창고(원목 더미), 2층은 회벽 다락, 짙은 참나무 지붕"""
    b = Build("lumber2", "", "", seed=301)
    w, d = 11, 9
    m = dict(found=COBBLE_MIX, ground="spruce_planks", floor="spruce_planks", plaster=PLASTER, roof="dark_oak",
             ridge="dark_oak_planks", **DARK)
    g = townhouse(b, w, d, m, h1=5, h2=4)
    for x in (0, w - 1):  # 옆벽을 기둥만 남기고 튼다
        for z in range(1, d - 1):
            if z not in (4,):
                for y in range(1, g["h1"]):
                    b.remove(x, y, z)
    woods = ["dark_oak_log", "birch_log", "oak_log", "cherry_log", "spruce_log", "pale_oak_log"]
    for i, z in enumerate(range(2, d - 2)):
        for y in (1, 2):
            for x in (1, 2, w - 3):
                log(b, x, y, z, woods[(i + y + x) % len(woods)], "z")
    npc, signs = front(b, g, w, 2, [6, 7, 8], ["목재상", "나무 · 묘목"], banner="green")
    for z in (3, 6):
        upper_window(b, g, "west", z, w)
        upper_window(b, g, "east", z, w)
    for x in (3, 7):
        upper_window(b, g, "south", x, w)
    upper_room(b, g, w, d, [(1, 2, "barrel", dict(facing="up", open="false")),
                            (1, 3, "barrel", dict(facing="up", open="false"))])
    log(b, w + 1, 1, 2, "stripped_spruce_log", "y")  # 장작 패는 그루터기
    for i in range(3):
        log(b, w + 1, 1, 4 + i, "spruce_log", "x")
    # 도르래 들보: 박공 꼭대기에서 앞으로 나온 원목 + 쇠사슬 + 매달린 통
    ytop = g["ry"](g["mid"]) - 2
    log(b, g["mid"], ytop, g["zf"] - 1, "stripped_dark_oak_log", "z")
    log(b, g["mid"], ytop, g["zf"] - 2, "stripped_dark_oak_log", "z")
    return b, w, d, npc, signs


def mason_workshop():
    """건축 자재상: 1층 석재 벽돌, 2층 회벽, 심층암 기와 지붕, 앞에 석재 견본과 석재 절단기"""
    b = Build("mason2", "", "", seed=302)
    w, d = 9, 9
    m = dict(found=STONE_MIX, ground=STONE_MIX, floor="polished_andesite", plaster=PLASTER, roof="deepslate_tile",
             ridge="deepslate_tiles", **DARK)
    g = townhouse(b, w, d, m)
    ground_window(b, "west", 4, w, d)
    ground_window(b, "east", 6, w, d)
    npc, signs = front(b, g, w, 1, [5, 6, 7], ["건축 자재상", "돌 · 유리 · 조명"], banner="gray")
    for z in (3, 6):
        upper_window(b, g, "west", z, w)
        upper_window(b, g, "east", z, w)
    upper_window(b, g, "north", 1, w)
    upper_window(b, g, "north", 7, w)
    samples = ["stone_bricks", "calcite", "tuff_bricks", "deepslate_tiles", "mossy_stone_bricks", "polished_andesite"]
    for i, z in enumerate(range(1, 7)):
        b.set(-2, 1, z, samples[i])
        if i % 2 == 0:
            b.set(-2, 2, z, samples[(i + 3) % len(samples)])
    b.set(w + 1, 1, 1, "stonecutter", facing="north")
    for z in range(2, d - 2):
        b.set(w - 2, 1, z, samples[z % len(samples)])
    chimney(b, 1, d - 1, 1, g["ry"](1) + 2, STONE_MIX)
    upper_room(b, g, w, d, [(1, 2, "bookshelf", {}), (2, 2, "crafting_table", {})])
    return b, w, d, npc, signs


def greenhouse():
    """원예상: 1층은 유리 온실, 2층은 회벽 씨앗 창고. 안팎 화단"""
    b = Build("garden2", "", "", seed=303)
    w, d = 9, 9
    m = dict(found=COBBLE_MIX, ground="glass", floor="spruce_planks", plaster="white_terracotta", roof="spruce",
             ridge="spruce_planks", frame="spruce_log", beam="stripped_spruce_log")
    g = townhouse(b, w, d, m)
    npc, signs = front(b, g, w, 1, [5, 6, 7], ["농부", "작물 · 씨앗 · 농기구"], banner="lime")
    for z in range(3, d - 2):
        flowerbed(b, [1, 2], z, y=0)
        flowerbed(b, [w - 3], z, y=0, flowers=("allium", "azure_bluet", "poppy", "cornflower"))
    b.set(4, 1, d - 2, "flowering_azalea")
    for z in (3, 6):
        upper_window(b, g, "west", z, w, flowers=("allium", "azure_bluet"))
        upper_window(b, g, "east", z, w, flowers=("allium", "azure_bluet"))
    upper_window(b, g, "north", 1, w, flowers=("poppy", "allium"))
    upper_window(b, g, "north", 7, w, flowers=("poppy", "allium"))
    flowerbed(b, [-2, -1], -1)
    flowerbed(b, [w, w + 1], -1, flowers=("allium", "poppy"))
    b.set(-1, 1, 4, "composter", level="0")
    b.set(w, 0, 6, "moss_block")
    b.set(w, 1, 6, "firefly_bush")
    upper_room(b, g, w, d, [(1, 2, "hay_block", dict(axis="y")), (2, 2, "barrel", dict(facing="up", open="false"))])
    return b, w, d, npc, signs


def smithy():
    """대장장이: 1층 조약돌(쇠창살 창), 2층 회벽, 크고 높은 굴뚝, 화덕·모루"""
    b = Build("smith2", "", "", seed=304)
    w, d = 9, 9
    m = dict(found=COBBLE_MIX, ground=COBBLE_MIX, floor="cobblestone", plaster=PLASTER, roof="dark_oak",
             ridge="dark_oak_planks", **DARK)
    g = townhouse(b, w, d, m)
    for z in (3, 5):
        ground_window(b, "west", z, w, d, bars=True)
        ground_window(b, "east", z, w, d, bars=True)
    npc, signs = front(b, g, w, 1, [5, 6, 7], ["대장장이", "도구 · 쇠붙이"], banner="black")
    for z in (3, 6):
        upper_window(b, g, "west", z, w)
    upper_window(b, g, "north", 1, w)
    upper_window(b, g, "north", 7, w)
    # 뒤쪽 바깥 2x2 굴뚝 (용마루보다 높게)
    yt = g["ry"](g["mid"]) + 2
    for x in (w - 3, w - 2):
        for z in (d, d + 1):
            for y in range(1, yt):
                b.set(x, y, z, b.pick(COBBLE_MIX))
    b.set(w - 2, yt, d + 1, "campfire", lit="true", signal_fire="false", facing="north", waterlogged="false")
    b.set(w - 3, 1, d - 2, "lava_cauldron")
    b.set(2, 1, d - 3, "anvil", facing="east")
    b.set(1, 1, d - 2, "blast_furnace", facing="east", lit="false")
    b.set(3, 1, d - 2, "grindstone", face="floor", facing="north")
    b.set(-1, 1, 3, "water_cauldron", level="3")
    b.set(-1, 1, 5, "anvil", facing="north")
    upper_room(b, g, w, d, [(1, 2, "chest", dict(facing="east", type="single", waterlogged="false"))])
    return b, w, d, npc, signs


def library():
    """사서: 1층 석재, 2층 자작나무 판자, 층마다 책장. 3층 높이의 가파른 지붕"""
    b = Build("library2", "", "", seed=305)
    w, d = 7, 9
    m = dict(found=STONE_MIX, ground=STONE_MIX, floor="spruce_planks", plaster="birch_planks", roof="deepslate_tile",
             ridge="deepslate_tiles", **DARK)
    g = townhouse(b, w, d, m, h1=4, h2=5)
    for z in (3, 6):
        ground_window(b, "west", z, w, d)
        ground_window(b, "east", z, w, d)
        upper_window(b, g, "west", z, w)
        upper_window(b, g, "east", z, w)
    for z in range(4, d - 2):
        for y in (1, 2):
            b.set(1, y, z, "bookshelf")
        for y in (g["h1"] + 1, g["h1"] + 2):
            b.set(1, y, z, "bookshelf")
    b.set(3, 1, d - 2, "lectern", facing="north", has_book="false", powered="false")
    npc, signs = front(b, g, w, 1, [3, 4, 5], ["사서", "책 · 실내 소품"], banner="light_blue")
    return b, w, d, npc, signs


def dye_house():
    """염색공: 1층 가문비, 2층 회벽, 빨강·하양 줄무늬 차양과 색색 깃발, 양털 걸대"""
    b = Build("dyer2", "", "", seed=306)
    w, d = 9, 9
    m = dict(found=COBBLE_MIX, ground="spruce_planks", floor="spruce_planks", plaster=PLASTER, roof="spruce",
             ridge="spruce_planks", **DARK)
    g = townhouse(b, w, d, m)
    ground_window(b, "west", 4, w, d)
    npc, signs = front(b, g, w, 1, [5, 6, 7], ["염색공", "양털 · 염료"], banner="magenta")
    h1 = g["h1"]
    for i, x in enumerate(range(4, 9)):  # 판매창 위 줄무늬 차양 (튀어나온 2층 아래)
        b.set(x, h1 - 1, -2, "red_carpet" if i % 2 == 0 else "white_carpet")
        slab(b, x, h1 - 2, -2, "spruce", "top")
    for z in (3, 6):
        upper_window(b, g, "west", z, w)
        upper_window(b, g, "east", z, w)
    for z, color in ((3, "green"), (5, "blue")):
        b.set(w, 3, z, f"{color}_wall_banner", facing="east")
    for z in range(1, 7):
        b.set(w + 2, 1, z, "spruce_fence")
        b.set(w + 2, 2, z, ["white_carpet", "yellow_carpet", "green_carpet", "red_carpet", "light_blue_carpet",
                            "brown_carpet"][z - 1])
    for z in range(2, 6):
        b.set(1, 1, z, "water_cauldron", level="3")
    b.set(w - 3, 1, d - 2, "loom", facing="north")
    for x, wl in zip(range(2, 5), ["white_wool", "red_wool", "yellow_wool"]):
        b.set(x, 1, d - 2, wl)
    upper_room(b, g, w, d, [(1, 2, "white_wool", {}), (1, 3, "light_blue_wool", {}), (2, 2, "yellow_wool", {})])
    return b, w, d, npc, signs


def miner_shed():
    """광부: 1층 조약돌, 2층 가문비 판자, 옆 광석 진열과 레일"""
    b = Build("miner2", "", "", seed=307)
    w, d = 7, 7
    m = dict(found=COBBLE_MIX, ground=COBBLE_MIX, floor="cobblestone", plaster="spruce_planks", roof="dark_oak",
             ridge="dark_oak_planks", **DARK)
    g = townhouse(b, w, d, m)
    ground_window(b, "west", 3, w, d, bars=True)
    npc, signs = front(b, g, w, 1, [3, 4, 5], ["광부", "광물 · 석탄 · 돌"], banner="brown")
    upper_window(b, g, "west", 3, w)
    upper_window(b, g, "east", 3, w)
    for i, ore in enumerate(["coal_ore", "iron_ore", "copper_ore", "gold_ore", "redstone_ore", "lapis_ore"]):
        b.set(w + 1, 1 + i // 3, 1 + i % 3, ore)
    for z in range(-3, 1):
        b.set(w + 2, 1, z, "rail", shape="north_south", waterlogged="false")
    b.set(w + 2, 1, 1, "barrel", facing="up", open="false")
    b.set(1, 1, d - 2, "chest", facing="north", type="single", waterlogged="false")
    chimney(b, 1, d, 1, g["ry"](1) + 2, COBBLE_MIX)
    return b, w, d, npc, signs


def fishing_hut():
    """어부: 물 위 2층 오두막 (기둥은 호수 바닥까지 — 설치할 때 fills 로 채운다)"""
    b = Build("fisher2", "", "", seed=308)
    w, d = 7, 7
    m = dict(found=[("spruce_planks", 1)], ground="spruce_planks", floor="spruce_planks", plaster=PLASTER,
             roof="spruce", ridge="spruce_planks", **DARK)
    g = townhouse(b, w, d, m, h1=4, h2=3)
    ground_window(b, "west", 3, w, d)
    ground_window(b, "east", 3, w, d)
    door(b, 3, 1, 0, "south")
    for x in (2, 3, 4):
        log(b, x, 1, 3, "stripped_spruce_log", "x")
    lantern(b, 4, 2, 3, hanging=False)
    b.set(1, 1, 5, "barrel", facing="up", open="false")
    b.set(5, 1, 5, "barrel", facing="up", open="false")
    sign = (g["mid"], g["h1"] + 1, g["zf"] - 1)
    b.set(*sign, "spruce_wall_sign", facing="north", waterlogged="false")
    upper_window(b, g, "west", 3, w)
    upper_window(b, g, "east", 3, w)
    return b, w, d, (3, 1, 4), [(sign, ["어부", "물가의 물건"])]


def hunter_lodge():
    """사냥꾼: 1층 가로 통나무 벽, 2층 회벽, 짙은 참나무 지붕, 굴뚝"""
    b = Build("hunter2", "", "", seed=309)
    w, d = 9, 7
    m = dict(found=COBBLE_MIX, ground="spruce_log", floor="spruce_planks", plaster=PLASTER, roof="dark_oak",
             ridge="dark_oak_planks", **DARK)
    g = townhouse(b, w, d, m)
    for x in range(w):  # 통나무 벽은 눕힌다
        for z in range(d):
            for y in range(1, g["h1"]):
                if b.get(x, y, z) == "spruce_log" and (x, z) not in [(0, 0), (w - 1, 0), (0, d - 1), (w - 1, d - 1)]:
                    log(b, x, y, z, "spruce_log", "x" if z in (0, d - 1) else "z")
    ground_window(b, "west", 3, w, d)
    ground_window(b, "east", 3, w, d)
    npc, signs = front(b, g, w, 1, [5, 6, 7], ["사냥꾼", "가죽 · 고기 · 전리품"], banner="green")
    b.set(1, 3, -1, "skeleton_wall_skull", facing="north")
    b.set(1, 1, d - 2, "smoker", facing="north", lit="true")
    b.set(2, 1, d - 2, "fletching_table")
    b.set(w - 3, 1, d - 2, "barrel", facing="up", open="false")
    upper_window(b, g, "west", 3, w)
    upper_window(b, g, "east", 3, w)
    chimney(b, w, d - 2, 0, g["ry"](w - 1) + 3, COBBLE_MIX)
    return b, w, d, npc, signs
