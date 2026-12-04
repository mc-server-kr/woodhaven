"""사냥터(수렵의 섬) 출항선: 광장 단계마다 더 크고 웅장하게.

배 가운데 (57, 38) 로컬 = 월드 (2063, 474). 갑판(y=1, 월드 64)과 탑승 구역(x 55..59, z 37..39, 그 위 3칸 비움),
북쪽 부두와 닿는 틈(x 56..58, z 35), 안내 표지판(54, 2, 38)은 hunt.yml 과 HuntWorld 가 쓰는 자리라 단계가 바뀌어도 그대로다.
뱃머리는 동쪽(+x). 물 높이 = -1.
"""
from build_woodhaven import Build, lantern, log

ZC = 38
ZONE = (55, 59, 37, 39)  # 탑승 구역 x0, x1, z0, z1
GANG = (56, 58)          # 북쪽 부두 틈 x
SIGN = (54, 2, 38)
SIGN_LINES = ["수렵의 섬", "행 출항선", "3초 서 있으면", "출발합니다"]
HULL = "dark_oak_planks"


def old_ship():
    """1단계(지금) 배: HuntWorld.ship() 을 그대로 옮긴 것 (sx=57, sz=38, 부두 쪽 북)"""
    b = Build("hunt_ship_1", "", "")
    sx, sz = 57, ZC
    for dx in range(-6, 7):
        hw = (1 if dx == 5 else 0) if dx >= 5 else 2
        for dz in range(-hw, hw + 1):
            x, z = sx + dx, sz + dz
            if abs(dz) <= max(0, hw - 1):
                b.set(x, -1, z, HULL)
            b.set(x, 0, z, HULL)
            b.set(x, 1, z, "spruce_planks")
            if abs(dz) == hw:
                b.set(x, 2, z, HULL)
                b.set(x, 3, z, "spruce_fence")
    for y in (2, 3):
        b.remove(sx, y, sz - 2)
    for dx in range(-2, 3):
        for dz in range(-1, 2):
            b.remove(sx + dx, 2, sz + dz)
            b.set(sx + dx, 1, sz + dz, "blue_terracotta")
    for y in range(2, 11):
        log(b, sx + 3, y, sz, "spruce_log", "y")
    for dx in range(-1, 6):
        if dx != 3:
            for y in range(5, 10):
                b.set(sx + dx, y, sz, "white_wool")
    b.set(sx + 3, 11, sz, "red_wool")
    b.set(sx + 4, 11, sz, "red_wool")
    for dx, dz in ((-5, -2), (-5, 2), (3, -2), (3, 2)):
        lantern(b, sx + dx, 4, sz + dz, hanging=False)
    b.set(*SIGN, "spruce_sign", rotation="4", waterlogged="false")
    return b


def grand_ship(stage):
    """단계별 출항선 (stage 2, 3, 4)"""
    spec = {
        2: dict(x0=46, L=21, stern=5, fore=0, masts=[(52, 14, 2), (61, 12, 2)], grand=0),
        3: dict(x0=46, L=28, stern=5, fore=5, masts=[(52, 17, 3), (62, 19, 3), (68, 13, 2)], grand=1),
        4: dict(x0=45, L=32, stern=7, fore=5, masts=[(53, 21, 3), (63, 24, 4), (70, 16, 2)], grand=2),
    }[stage]
    x0, L, stern, fore, grand = spec["x0"], spec["L"], spec["stern"], spec["fore"], spec["grand"]
    b = Build(f"hunt_ship_{stage}", "", "", seed=700 + stage)

    def hw(i):
        if i < 2:
            return 2
        if i > L - 6:
            return max(0, 3 - (i - (L - 6)))
        return 3

    trim = "gold_block" if grand >= 2 else "stripped_dark_oak_log"
    for i in range(L):
        x = x0 + i
        h = hw(i)
        for dz in range(-h, h + 1):
            z = ZC + dz
            if abs(dz) <= max(0, h - 1):
                b.set(x, -3, z, HULL)
            for y in (-2, -1):
                b.set(x, y, z, HULL)
            if abs(dz) == h:
                b.set(x, 0, z, trim, **({"axis": "x"} if "log" in trim else {}))
                b.set(x, 1, z, HULL)
                b.set(x, 2, z, HULL)
                b.set(x, 3, z, "spruce_fence")
                if i % 4 == 2 and grand >= 1:
                    lantern(b, x, 4, z, hanging=False)
            else:
                b.set(x, 0, z, HULL)
                b.set(x, 1, z, "spruce_planks")
    # 부두 틈과 탑승 구역 (자리 고정)
    for x in range(GANG[0], GANG[1] + 1):
        b.set(x, 1, ZC - 3, "spruce_planks")
        for y in (2, 3, 4):
            b.remove(x, y, ZC - 3)
    for x in range(ZONE[0], ZONE[1] + 1):
        for z in range(ZONE[2], ZONE[3] + 1):
            b.set(x, 1, z, "blue_terracotta")
    for x in range(ZONE[0] - 1, ZONE[1] + 2):  # 구역 둘레 금빛 테두리 (4단계) / 자작 테두리
        for z in (ZONE[2] - 1, ZONE[3] + 1):
            b.set(x, 1, z, "gold_block" if grand >= 2 else "stripped_birch_log", **({"axis": "x"} if grand < 2 else {}))

    # 선미루: 선실(창) + 위 갑판, 4단계는 2층
    xs1 = x0 + stern - 1
    for x in range(x0, xs1 + 1):
        h = hw(x - x0)
        for dz in range(-h, h + 1):
            z = ZC + dz
            wall = x in (x0, xs1) or abs(dz) == h
            for y in (2, 3):
                if wall:
                    b.set(x, y, z, "spruce_planks" if abs(dz) != h else HULL)
                else:
                    b.remove(x, y, z)
            b.set(x, 4, z, "dark_oak_planks")
            if wall:
                b.set(x, 5, z, "spruce_fence")
    for dz in (-1, 1):
        for y in (2, 3):
            b.set(x0, y, ZC + dz, "glass_pane", north="true", south="true", east="false", west="false",
                  waterlogged="false")
    b.set(xs1, 2, ZC, "spruce_door", facing="east", half="lower", hinge="left", open="false", powered="false")
    b.set(xs1, 3, ZC, "spruce_door", facing="east", half="upper", hinge="left", open="false", powered="false")
    for y in (2, 3, 4):  # 선미루로 오르는 사다리
        b.set(xs1 + 1, y, ZC + 2, "ladder", facing="east", waterlogged="false")
    b.remove(xs1, 5, ZC + 2)
    for dz in (-2, 2):
        lantern(b, x0, 6, ZC + dz, hanging=False)
    lantern(b, x0 + 1, 3, ZC, hanging=True)
    if grand >= 1:  # 키 (선미 바깥 가운데)
        for y in (-2, -1, 0, 1):
            b.set(x0 - 1, y, ZC, HULL)
        b.set(x0 - 1, 2, ZC, "red_wall_banner", facing="west")
    if grand >= 2:  # 2층 선장실 + 선미 깃발과 큰 등
        xt1 = x0 + 3
        for x in range(x0, xt1 + 1):
            for dz in range(-2, 3):
                z = ZC + dz
                wall = x in (x0, xt1) or abs(dz) == 2
                for y in (5, 6):
                    if wall:
                        b.set(x, y, z, "spruce_planks")
                    else:
                        b.remove(x, y, z)
                b.set(x, 7, z, "dark_oak_planks")
                if wall:
                    b.set(x, 8, z, "spruce_fence")
        for dz in (-1, 1):
            for y in (5, 6):
                b.set(x0, y, ZC + dz, "glass_pane", north="true", south="true", east="false", west="false",
                      waterlogged="false")
        b.set(xt1, 5, ZC, "spruce_door", facing="east", half="lower", hinge="left", open="false", powered="false")
        b.set(xt1, 6, ZC, "spruce_door", facing="east", half="upper", hinge="left", open="false", powered="false")
        for dz in (-2, 2):
            b.set(x0 - 1, 5, ZC + dz, "red_wall_banner", facing="west")
            lantern(b, x0, 9, ZC + dz, hanging=False)
        b.set(x0 - 1, 6, ZC, "sea_lantern")
    # 앞갑판루 (뱃머리 쪽 높은 갑판)
    if fore:
        xf0 = x0 + L - fore - 1
        for x in range(xf0, x0 + L):
            h = hw(x - x0)
            for dz in range(-h, h + 1):
                z = ZC + dz
                b.set(x, 2, z, "spruce_planks" if abs(dz) < h else HULL)
                if abs(dz) == h or x == xf0:
                    b.set(x, 3, z, "spruce_fence")
                else:
                    b.remove(x, 3, z)
        b.remove(xf0, 3, ZC)
        b.set(xf0 - 1, 2, ZC, "spruce_stairs", facing="east", half="bottom", shape="straight", waterlogged="false")
    # 기움돛대 + 선수상
    xb = x0 + L - 1
    b.set(xb, 2, ZC, HULL)
    for i in range(1, 5 + grand * 2):
        b.set(xb + i, 3 + i // 2, ZC, "spruce_fence")
    if grand >= 1:
        b.set(xb + 1, 1, ZC, "gold_block" if grand >= 2 else HULL)
        if grand >= 2:
            b.set(xb + 1, 2, ZC, "carved_pumpkin", facing="east")
    # 돛대·돛: 아래 단일수록 넓다. 가운데 세로줄과 (4단계) 가로줄은 빨강
    for mx, h, tiers in spec["masts"]:
        for y in range(2, h + 1):
            log(b, mx, y, ZC, "spruce_log", "y")
        for k in range(tiers):
            ytop = h - 1 - 5 * k
            half = min(4, 2 + k)
            for dz in range(-half - 1, half + 2):
                b.set(mx, ytop, ZC + dz, "spruce_fence")
            for y in range(ytop - 4, ytop):
                for dz in range(-half, half + 1):
                    red = dz == 0 or (grand >= 2 and y == ytop - 2)
                    b.set(mx + 1, y, ZC + dz, "red_wool" if red else "white_wool")
        b.set(mx, h + 1, ZC, "spruce_fence")
        lantern(b, mx, h + 2, ZC, hanging=False)
        for i in range(1, 3 + grand):  # 깃발
            b.set(mx + i, h, ZC, "red_wool" if i % 2 else "white_wool")
        if grand >= 1:  # 망대
            for dx in (-1, 0, 1):
                for dz in (-1, 0, 1):
                    if (dx, dz) != (0, 0):
                        b.set(mx + dx, h - 3, ZC + dz, "spruce_trapdoor", facing="north", half="top", open="false",
                              powered="false", waterlogged="false")
    # 세로돛: 옆(광장 쪽)에서도 돛이 넓게 보이게 뱃머리 삼각돛과 (3단계부터) 선미 세로돛
    mf, hf, _ = spec["masts"][-1]
    for y in range(4, hf - 2):
        for x in range(mf + 2, min(mf + 2 + (hf - 3 - y), xb + 3)):
            b.set(x, y, ZC, "white_wool")
    if grand >= 1:
        m0, h0, _ = spec["masts"][0]
        for y in range(7, h0 - 5):
            for x in range(max(xs1 + 1, m0 - 1 - (y - 6)), m0):
                b.set(x, y, ZC, "red_wool" if y == 10 else "white_wool")
    for y in (2, 3, 4):  # 탑승 구역 위는 비운다
        for x in range(ZONE[0], ZONE[1] + 1):
            for z in range(ZONE[2], ZONE[3] + 1):
                b.remove(x, y, z)
    b.set(*SIGN, "spruce_sign", rotation="4", waterlogged="false")
    return b
