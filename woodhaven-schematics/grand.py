"""광장 발전 단계의 큰 상점 건물 (2~3층, 넓은 폭, 앞으로 층마다 튀어나오는 반목조, 박공이 여러 개인 지붕).

생성 좌표: 정면 = 북쪽(z=0 이 1층 정면 벽), x 0..w-1, 깊이 z 0..d-1, y=0 바닥. 상인은 (nx, 1, 1), 판매창은 정면 nx-1..nx+1.
plaza_stages.py 가 상인의 실제 자리에 맞춰 돌리고 옮긴다 (상인 자리는 단계가 바뀌어도 그대로).
층 높이 4: f층 벽 y 4(f-1)+1 .. 4(f-1)+3, 그 위 y 4f 가 들보(다음 층 바닥). 2층은 z=-1, 3층은 z=-2 까지 앞으로 나온다.
"""
from build_woodhaven import Build, COBBLE_MIX, STONE_MIX, lantern, log, slab, stairs, trapdoor

FLOWERS = ("poppy", "oxeye_daisy", "cornflower", "allium", "azure_bluet", "pink_tulip")


def _pick(b, m):
    return b.pick(m) if isinstance(m, list) else m


def _pane(b, x, y, z, along):
    on, off = ("true", "false")
    if along == "x":
        b.set(x, y, z, "glass_pane", east=on, west=on, north=off, south=off, waterlogged="false")
    else:
        b.set(x, y, z, "glass_pane", north=on, south=on, east=off, west=off, waterlogged="false")


STYLES = {
    # ground: 1층 벽 / plaster: 2층 이상 회벽 / frame: 뼈대 원목 / roof: 지붕 계단 재료
    "lumber": dict(ground="spruce_planks", plaster="birch_planks", frame="dark_oak_log", beam="stripped_dark_oak_log",
                   roof="dark_oak", ridge="dark_oak_planks", floor="spruce_planks", found=COBBLE_MIX, banner="green"),
    "mason": dict(ground=STONE_MIX, plaster="calcite", frame="dark_oak_log", beam="stripped_dark_oak_log",
                  roof="deepslate_tile", ridge="deepslate_tiles", floor="polished_andesite", found=STONE_MIX, banner="red"),
    "garden": dict(ground="glass", plaster="white_terracotta", frame="spruce_log", beam="stripped_spruce_log",
                   roof="spruce", ridge="spruce_planks", floor="spruce_planks", found=COBBLE_MIX, banner="lime"),
    "smith": dict(ground=COBBLE_MIX, plaster="calcite", frame="dark_oak_log", beam="stripped_dark_oak_log",
                  roof="dark_oak", ridge="dark_oak_planks", floor="cobblestone", found=COBBLE_MIX, banner="black"),
    "librarian": dict(ground=STONE_MIX, plaster="birch_planks", frame="dark_oak_log", beam="stripped_dark_oak_log",
                      roof="deepslate_tile", ridge="deepslate_tiles", floor="spruce_planks", found=STONE_MIX,
                      banner="light_blue"),
    "dyer": dict(ground="spruce_planks", plaster="white_terracotta", frame="dark_oak_log", beam="stripped_dark_oak_log",
                 roof="mangrove", ridge="mangrove_planks", floor="spruce_planks", found=COBBLE_MIX, banner="magenta"),
    "miner": dict(ground=COBBLE_MIX, plaster="spruce_planks", frame="dark_oak_log", beam="stripped_dark_oak_log",
                  roof="dark_oak", ridge="dark_oak_planks", floor="cobblestone", found=COBBLE_MIX, banner="brown"),
    "fisher": dict(ground="spruce_planks", plaster="calcite", frame="spruce_log", beam="stripped_spruce_log",
                   roof="spruce", ridge="spruce_planks", floor="spruce_planks", found=[("spruce_planks", 1)],
                   banner="cyan"),
    "hunter": dict(ground="spruce_log", plaster="calcite", frame="dark_oak_log", beam="stripped_dark_oak_log",
                   roof="dark_oak", ridge="dark_oak_planks", floor="spruce_planks", found=COBBLE_MIX, banner="green"),
}


def house(shop, w, d, floors, nx, title, door_x=None, balcony=False, tower=False, open_sides=False, seed=0,
          shop_front=True):
    """큰 상점 건물. 돌려주는 값: (Build, 상인 생성 좌표 (nx, 1, 1), 표지판 [(pos, lines)])"""
    m = STYLES[shop]
    b = Build(f"{shop}_{floors}", "", "", seed=500 + seed + floors * 7 + w)
    top = 4 * floors
    zf = [0] + [-(f - 1) for f in range(1, floors + 1)]  # zf[f]: f층 정면 z
    if door_x is None:  # 가게가 아닌 집은 가운데 문
        door_x = (nx - 3 if nx - 3 >= 1 else nx + 3) if shop_front else nx

    # ---- 바닥·기초
    for x in range(w):
        for z in range(d):
            edge = x in (0, w - 1) or z in (0, d - 1)
            b.set(x, 0, z, _pick(b, m["found"]) if edge else m["floor"])

    # ---- 층마다 벽·들보·바닥
    for f in range(1, floors + 1):
        y0 = 4 * (f - 1)
        z0 = zf[f]
        for x in range(w):
            for z in range(z0, d):
                if not (x in (0, w - 1) or z in (z0, d - 1)):
                    continue
                along_x = z in (z0, d - 1)
                corner = x in (0, w - 1) and z in (z0, d - 1)
                for y in range(y0 + 1, y0 + 4):
                    if f == 1:
                        post = corner or (along_x and x % 4 == 0) or (not along_x and z % 4 == 0)
                        if post:
                            log(b, x, y, z, m["frame"], "y")
                        else:
                            b.set(x, y, z, _pick(b, m["ground"]))
                    else:
                        post = corner or (along_x and x % 2 == 0) or (not along_x and (z - z0) % 3 == 0)
                        if post:
                            log(b, x, y, z, m["frame"], "y")
                        else:
                            b.set(x, y, z, m["plaster"])
                log(b, x, y0 + 4, z, m["beam"], "x" if along_x else "z")
        if f >= 2:  # 바닥 (사다리 구멍 빼고) + 튀어나온 줄 받침
            for x in range(1, w - 1):
                for z in range(z0 + 1, d - 1):
                    if (x, z) != (w - 2, d - 2):
                        b.set(x, y0, z, m["floor"])
            for x in range(w):
                log(b, x, y0, z0, m["beam"], "x")
                if x % 2 == 0:
                    stairs(b, x, y0 - 1, z0, m["roof"], "south", "top")
    for y in range(1, top + 1):  # 사다리 (뒤쪽 동편 구석)
        b.set(w - 2, y, d - 2, "ladder", facing="north", waterlogged="false")

    # ---- 1층 정면: 문, 판매창, 처마 밑 랜턴
    for y in (1, 2):
        b.set(door_x, y, 0, "spruce_door", facing="south", half="lower" if y == 1 else "upper", hinge="left",
              open="false", powered="false")
    if shop_front:
        for x in (nx - 1, nx, nx + 1):
            log(b, x, 1, 0, "stripped_spruce_log", "x")
            for y in (2, 3):
                b.remove(x, y, 0)
        lantern(b, nx + 1, 2, 0, hanging=False)
    else:
        for x in (nx - 2, nx + 2):
            if 0 < x < w - 1:
                for y in (2, 3):
                    _pane(b, x, y, 0, "x")
    if floors >= 2:
        for x in range(1, w - 1, 3):
            if abs(x - nx) > 1 and x != door_x:
                lantern(b, x, 3, -1, hanging=True)  # 2층 튀어나온 바닥 밑
    if open_sides:  # 목재 창고: 옆벽을 기둥만 남기고 튼다
        for x in (0, w - 1):
            for z in range(1, d - 1):
                if z % 4:
                    for y in (1, 2, 3):
                        b.remove(x, y, z)

    # ---- 창: 옆벽은 층마다 3칸 간격, 정면은 2층부터 (간판 자리 빼고), 창 아래 꽃상자
    sign = (nx, 6, zf[2] - 1) if floors >= 2 else (nx, 3, -1)
    for f in range(1, floors + 1):
        y0 = 4 * (f - 1)
        for z in range(zf[f] + 2, d - 1, 3):
            for x, out in ((0, -1), (w - 1, 1)):
                if f == 1 and open_sides:
                    continue
                for y in (y0 + 2, y0 + 3):
                    _pane(b, x, y, z, "z")
                if f >= 2:
                    trapdoor(b, x + out, y0 + 2, z - 1, "west" if out < 0 else "east")
                    trapdoor(b, x + out, y0 + 2, z + 1, "west" if out < 0 else "east")
        if f >= 2:
            for x in range(1, w - 1, 2):
                if x == nx or (f == 2 and abs(x - nx) <= 1):
                    continue
                if x % 4 != (nx + 2) % 4:
                    continue
                for y in (y0 + 2, y0 + 3):
                    _pane(b, x, y, zf[f], "x")
                b.set(x, y0 + 1, zf[f] - 1, "moss_block")
                b.set(x, y0 + 2, zf[f] - 1, FLOWERS[(x + f) % len(FLOWERS)])
                trapdoor(b, x, y0 + 1, zf[f] - 2, "north")
        for x in range(1, w - 1, 4):  # 뒷벽 창
            if x != w - 2:
                for y in (y0 + 2, y0 + 3):
                    _pane(b, x, y, d - 1, "x")
    if shop_front:
        b.set(*sign, "spruce_wall_sign", facing="north", waterlogged="false")
    for x in ((nx - 1, nx + 1) if floors >= 2 else ()):
        b.set(x, 7, zf[2] - 1, f"{m['banner']}_wall_banner", facing="north")

    # ---- 발코니 (맨 위층 정면 가운데)
    if balcony and floors >= 3:
        y0 = 4 * (floors - 1)
        zb = zf[floors] - 1
        for x in range(nx - 2, nx + 3):
            for z in (zb, zb - 1):
                b.set(x, y0, z, m["floor"])
            stairs(b, x, y0 - 1, zb - 1, m["roof"], "south", "top")
            b.set(x, y0 + 1, zb - 1, "spruce_fence")
        for x in (nx - 2, nx + 2):
            b.set(x, y0 + 1, zb, "spruce_fence")
            lantern(b, x, y0 + 2, zb - 1, hanging=False)
        for y in (y0 + 1, y0 + 2):
            b.set(nx, y, zf[floors], "spruce_door", facing="north", half="lower" if y == y0 + 1 else "upper",
                  hinge="left", open="false", powered="false")

    # ---- 지붕: 폭이 넓으면 박공 여러 개 (정면에서 보면 뾰족한 지붕이 나란히)
    nb = 1 if w <= 11 else 2 if w <= 19 else 3
    edges = [round(i * w / nb) for i in range(nb + 1)]
    zr0, zr1 = zf[floors] - 1, d
    ridge_top = 0
    for i in range(nb):
        a, c = edges[i], edges[i + 1] - 1
        L = a - 1 if i == 0 else a
        R = c + 1 if i == nb - 1 else c
        m1, m2 = (L + R) // 2, (L + R + 1) // 2

        def ry(x, L=L, R=R):
            return top + 1 + min(x - L, R - x)

        ridge_top = max(ridge_top, ry(m1))
        for x in range(L, R + 1):
            for z in range(zr0, zr1 + 1):
                if x < m1:
                    stairs(b, x, ry(x), z, m["roof"], "east")
                elif x > m2:
                    stairs(b, x, ry(x), z, m["roof"], "west")
                else:
                    b.set(x, ry(x) - 1, z, m["ridge"])
                    slab(b, x, ry(x), z, m["roof"])
        for z in (zf[floors], d - 1):  # 박공벽 + 창
            for x in range(max(a, 0), min(c, w - 1) + 1):
                for y in range(top + 1, ry(x)):
                    if x in (m1, m2) and y < ry(x) - 1:
                        log(b, x, y, z, m["frame"], "y")
                    elif y <= ry(x) - 1 and not (x in (m1, m2) and y == ry(x) - 1):
                        b.set(x, y, z, m["plaster"])
            if ry(m1) - top >= 4:
                gx = m1 - 1 if m1 == m2 else m1
                for gx2 in ({m1 - 1, m2 + 1} if ry(m1) - top >= 5 else {gx}):
                    if a <= gx2 <= c:
                        _pane(b, gx2, top + 2, z, "x")
        for z in range(zr0, zr1 + 1):
            if i == 0:
                slab(b, L - 1, top + 1, z, m["roof"])
            if i == nb - 1:
                slab(b, R + 1, top + 1, z, m["roof"])
    # 굴뚝 (뒤쪽 서편)
    for y in range(1, ridge_top + 2):
        b.set(1, y, d - 1, b.pick(STONE_MIX))
    b.set(1, ridge_top + 2, d - 1, "campfire", lit="true", signal_fire="false", facing="north", waterlogged="false")

    # ---- 시계탑 (정면 가운데에서 솟는 탑, 마을 회관용)
    if tower:
        tx0, tx1 = nx - 2, nx + 2
        tz0, tz1 = zf[floors] + 1, zf[floors] + 5
        t0 = top + 1
        t1 = ridge_top + 8
        for x in range(tx0, tx1 + 1):
            for z in range(tz0, tz1 + 1):
                for y in range(t0, t1 + 1):
                    edge = x in (tx0, tx1) or z in (tz0, tz1)
                    if edge:
                        corner = x in (tx0, tx1) and z in (tz0, tz1)
                        b.set(x, y, z, "stone_bricks" if corner else "calcite")
                    else:
                        b.remove(x, y, z)
        cy = t1 - 3  # 시계판: 정면(북) 3x3
        for dx in (-1, 0, 1):
            for dy in (-1, 0, 1):
                b.set(nx + dx, cy + dy, tz0, "white_concrete" if (dx, dy) != (0, 0) else "black_concrete")
        b.set(nx, cy + 1, tz0 - 1, "dark_oak_button", face="wall", facing="north", powered="false")
        b.set(nx + 1, cy, tz0 - 1, "dark_oak_button", face="wall", facing="north", powered="false")
        for x in range(tx0, tx1 + 1):  # 종루: 사방이 트인 층 + 종
            for z in range(tz0, tz1 + 1):
                if x in (tx0, tx1) and z in (tz0, tz1):
                    for y in (t1 + 1, t1 + 2, t1 + 3):
                        log(b, x, y, z, "stripped_dark_oak_log", "y")
                b.set(x, t1 + 4, z, "dark_oak_planks")
        b.set(nx, t1 + 3, tz0 + 2, "bell", attachment="ceiling", facing="north", powered="false")
        for k in range(0, 3):  # 뾰족 지붕
            for x in range(tx0 - 1 + k, tx1 + 2 - k):
                for z in range(tz0 - 1 + k, tz1 + 2 - k):
                    if x in (tx0 - 1 + k, tx1 + 1 - k) or z in (tz0 - 1 + k, tz1 + 1 - k):
                        face = ("south" if z == tz0 - 1 + k else "north" if z == tz1 + 1 - k
                                else "east" if x == tx0 - 1 + k else "west")
                        stairs(b, x, t1 + 5 + k, z, "deepslate_tile", face)
        b.set(nx, t1 + 8, tz0 + 2, "deepslate_tiles")
        b.set(nx, t1 + 9, tz0 + 2, "lightning_rod", facing="up", powered="false", waterlogged="false")
        b.set(nx - 2, cy, tz0 - 1, "red_wall_banner", facing="north")
        b.set(nx + 2, cy, tz0 - 1, "red_wall_banner", facing="north")
    return b, (nx, 1, 1), [(sign, title)] if shop_front else []


def props(b, shop, w, d, nx):
    """1층 안·밖 소품 (상점마다)"""
    if shop == "lumber":
        woods = ["dark_oak_log", "birch_log", "oak_log", "cherry_log", "spruce_log", "pale_oak_log"]
        for i, z in enumerate(range(3, d - 2)):
            for y in (1, 2):
                for x in (1, 2, 3):
                    if x != nx:
                        log(b, x, y, z, woods[(i + y + x) % len(woods)], "z")
        for i in range(3):
            log(b, w + 1, 1, 3 + i, "spruce_log", "x")
    elif shop == "mason":
        samples = ["stone_bricks", "calcite", "tuff_bricks", "deepslate_tiles", "mossy_stone_bricks", "polished_andesite"]
        for i, z in enumerate(range(3, d - 2)):
            b.set(w - 3, 1, z, samples[i % len(samples)])
        b.set(2, 1, d - 3, "stonecutter", facing="north")
    elif shop == "garden":
        for z in range(3, d - 2):
            for x in (1, 2, w - 4, w - 3):
                b.set(x, 0, z, "moss_block")
                b.set(x, 1, z, FLOWERS[(x + z) % len(FLOWERS)])
        b.set(w // 2, 1, d - 3, "flowering_azalea")
    elif shop == "smith":
        b.set(w - 3, 1, d - 3, "lava_cauldron")
        b.set(2, 1, d - 3, "anvil", facing="east")
        b.set(1, 1, d - 2, "blast_furnace", facing="east", lit="true")
        b.set(3, 1, d - 2, "grindstone", face="floor", facing="north")
    elif shop == "librarian":
        for z in range(3, d - 2):
            for y in (1, 2):
                b.set(1, y, z, "bookshelf")
        for f in range(2, 4):
            for z in range(2, d - 2):
                for y in (4 * (f - 1) + 1, 4 * (f - 1) + 2):
                    b.set(1, y, z, "bookshelf")
        b.set(3, 1, d - 3, "lectern", facing="north", has_book="false", powered="false")
    elif shop == "dyer":
        for z in range(3, d - 2):
            b.set(1, 1, z, "water_cauldron", level="3")
        for x, wl in zip(range(3, 7), ["white_wool", "red_wool", "yellow_wool", "light_blue_wool"]):
            b.set(x, 1, d - 3, wl)
        b.set(w - 3, 1, d - 3, "loom", facing="north")
    elif shop == "miner":
        for i, ore in enumerate(["coal_ore", "iron_ore", "copper_ore", "gold_ore", "redstone_ore", "lapis_ore"]):
            b.set(1 + i, 1, d - 3, ore)
        b.set(w - 3, 1, d - 3, "chest", facing="north", type="single", waterlogged="false")
    elif shop == "fisher":
        b.set(1, 1, d - 3, "barrel", facing="up", open="false")
        b.set(w - 3, 1, d - 3, "barrel", facing="up", open="false")
    elif shop == "hunter":
        b.set(1, 1, d - 3, "smoker", facing="north", lit="true")
        b.set(2, 1, d - 3, "fletching_table")
