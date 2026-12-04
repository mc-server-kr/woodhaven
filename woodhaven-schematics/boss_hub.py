"""보스 입구(허브) "던전 속 보스방 앞 대전당" v3 → structures/boss_hub.json
게임에서: /wh build boss_hub confirm   (옛 투기장 자리 137x137 구역을 비우고 풀밭으로 돌린 뒤 짓는다)

137x137 부지(바깥은 풀밭), 중심 (68, 68) = 제단 아래. 옛 투기장과 같은 자리·같은 제단 좌표(2466, 73, 218).
밖에서 보면 풀 덮인 큰 돌 언덕(던전), 안은 지붕이 덮인 어두운 대전당:
 - 대전당 안쪽 폭 41(가운데에서 좌우 20), 길이 55(북 27 ~ 남 27). 둥근 천장(가운데 높이 32), 양옆 굵은 기둥 열과 들보
 - 한가운데 3단 제단(맨 위 마법부여대) + 영혼 등불 기둥 4개, 둘레에 보스 색(초록·하늘색·보라) 불빛 고리
 - 북쪽 벽: 3단 단상 위의 거대한 보스방 대문(크라잉 옵시디언 문틀 + 룬) 과 벽 위 문장 세 개(고목의 수호자 나무 · 서리 거인 눈꽃 · 달빛 마녀 초승달)
 - 남쪽: 짧은 아치 복도가 밖으로 이어짐(밖은 풀밭과 흙길), 붉은 융단이 대문까지
 - 천장에서 늘어진 사슬 등불, 양옆 화로, 벽 아래 어두운 돌
제단 블록 좌표 = ORIGIN + (68, 3, 68). 보스전이 끝나면 제단 남쪽 11칸으로 돌아온다.
"""
import json
import math
import random
import sys
from pathlib import Path

CENTER = (2466, 70, 218)
C = 68
ORIGIN = [CENTER[0] - C, CENTER[1], CENTER[2] - C]
S = 2 * C + 1
LANTERN = "lantern[hanging=false,waterlogged=false]"
HANG = "lantern[hanging=true,waterlogged=false]"
SOUL = "soul_lantern[hanging=false,waterlogged=false]"
SOULH = "soul_lantern[hanging=true,waterlogged=false]"
BWALL = "polished_blackstone_brick_wall[up=true,east=none,north=none,south=none,west=none,waterlogged=false]"
FIRE = "soul_campfire[facing=north,lit=true,signal_fire=false,waterlogged=false]"
FROG = "verdant_froglight[axis=y]"
CHAIN = "iron_chain[axis=y,waterlogged=false]"
SLAB = "stone_brick_slab[type=bottom,waterlogged=false]"

random.seed(43)
palette, index = [], {}
blocks = {}


def pal(s):
    if s not in index:
        index[s] = len(palette)
        palette.append(s if s.startswith("minecraft:") else "minecraft:" + s)
    return index[s]


def put(x, y, z, block):
    blocks[(x, y, z)] = pal(block)


def free(x, y, z):
    return (x, y, z) not in blocks


def stairs(name, facing, half="bottom"):
    return f"{name}[facing={facing},half={half},shape=straight,waterlogged=false]"


def toward_center(dx, dz):
    if abs(dx) >= abs(dz):
        return "west" if dx > 0 else "east"
    return "north" if dz > 0 else "south"


def hh(x, z):
    return (x * 73856093 ^ z * 19349663) % 100


def wall_block(x, y, z):
    r = hh(x * 7 + y * 3, z * 11 + y)
    return ("stone_bricks" if r < 50 else "mossy_stone_bricks" if r < 66 else "cracked_stone_bricks" if r < 78
            else "deepslate_bricks" if r < 92 else "mossy_cobblestone")


def floor_block(x, z):
    r = hh(x * 3 + 1, z * 5 + 2)
    return "deepslate_tiles" if r < 45 else "polished_deepslate" if r < 75 else "stone_bricks" if r < 90 else "cracked_deepslate_tiles"


HALF_W = 20          # 대전당 안쪽 반폭 (|dx| <= 20)
HALL_Z = 27          # 대전당 안쪽 북·남 끝 (|dz| <= 27)
DOOR_Z = -31         # 보스방 대문이 붙은 안쪽 면
ARCH = 7             # 대문 아치 반폭
EXIT_HALF = 3        # 남쪽 복도 반폭


def ceil_y(dx):
    """둥근 천장: 옆벽 높이 22, 가운데 32"""
    return 22 + int(10 * math.sqrt(max(0.0, 1 - (min(abs(dx), HALF_W) / HALF_W) ** 2)))


def env(dx, dz):
    """겉에서 본 언덕 높이: 대전당 직사각형에서 멀어질수록 깎여 내려간다"""
    cx = max(-HALF_W, min(HALF_W, dx))
    cz = max(-HALL_Z, min(HALL_Z, dz))
    d = math.hypot(dx - cx, dz - cz)
    return ceil_y(cx) + 3 - 3.1 * d


def in_hall(dx, dz):
    return abs(dx) <= HALF_W and abs(dz) <= HALL_Z


def door_carve(dx, dz, y):
    """북쪽 벽 속으로 파 들어간 대문 감실"""
    return abs(dx) <= ARCH and DOOR_Z < dz < -HALL_Z and 1 <= y <= 10 + int(math.sqrt(max(0, ARCH ** 2 - dx * dx))) + 1


def exit_carve(dx, dz, y):
    """남쪽 복도"""
    return abs(dx) <= EXIT_HALF and HALL_Z <= dz <= HALL_Z + 12 and 1 <= y <= 6 + int(math.sqrt(max(0, EXIT_HALF ** 2 - dx * dx)))


# ============================================================ 바깥 풀밭 바닥 (+ 남쪽 흙길)
for x in range(S):
    for z in range(S):
        dx, dz = x - C, z - C
        on_path = abs(dx) <= 1 and dz > HALL_Z + 8
        put(x, 0, z, "dirt_path" if on_path else "grass_block")

# ============================================================ 언덕(던전 몸통)과 속이 빈 대전당
for x in range(S):
    for z in range(S):
        dx, dz = x - C, z - C
        e = env(dx, dz) + (hh(x, z) % 3 - 1) * 0.6
        if e < 1:
            continue
        top = int(e)
        hall = in_hall(dx, dz)
        c = ceil_y(dx) if hall else 0
        for y in range(1, top + 1):
            if hall and y <= c:
                continue
            if door_carve(dx, dz, y) or exit_carve(dx, dz, y):
                continue
            if y == top:
                put(x, y, z, "grass_block" if hh(x, z) < 72 else "moss_block")
            else:
                put(x, y, z, wall_block(x, y, z))
        # 대전당 바닥
        if hall:
            put(x, 0, z, floor_block(x, z))
        # 복도 바닥
        if abs(dx) <= EXIT_HALF and HALL_Z < dz <= HALL_Z + 12 and e > 6:
            put(x, 0, z, "polished_deepslate")

# 벽 아래쪽(높이 4)은 어두운 심층암 벽돌, 안쪽 벽 장식 띠
for dz in range(-HALL_Z, HALL_Z + 1):
    for sx in (-1, 1):
        for y in range(1, 5):
            put(C + sx * (HALF_W + 1), y, C + dz, "deepslate_bricks" if y < 4 else "chiseled_deepslate")
for dx in range(-HALF_W, HALF_W + 1):
    for y in range(1, 5):
        if abs(dx) > ARCH + 1:
            put(C + dx, y, C - HALL_Z - 1, "deepslate_bricks" if y < 4 else "chiseled_deepslate")
        if abs(dx) > EXIT_HALF:
            put(C + dx, y, C + HALL_Z + 1, "deepslate_bricks" if y < 4 else "chiseled_deepslate")

# ============================================================ 대전당 한가운데: 3단 제단과 보스 색 불빛 고리
for x in range(C - 12, C + 13):
    for z in range(C - 12, C + 13):
        dx, dz = x - C, z - C
        r = math.hypot(dx, dz)
        if r <= 3.5:
            for y in (1, 2):
                put(x, y, z, "polished_blackstone_bricks")
        elif r <= 4.6:
            put(x, 1, z, "polished_blackstone_bricks")
            put(x, 2, z, stairs("polished_blackstone_brick_stairs", toward_center(dx, dz)))
        elif r <= 7.5:
            put(x, 1, z, "polished_andesite" if r > 5.6 else "chiseled_stone_bricks")
        elif r <= 8.8:
            put(x, 1, z, stairs("stone_brick_stairs", toward_center(dx, dz)))
        elif 9.5 <= r < 10.5:
            put(x, 0, z, "chiseled_stone_bricks")
        elif 14 <= r < 15:
            put(x, 0, z, "polished_andesite") if r > 0 else None
for n, rr in ((12, 12.0), (24, 16.5)):                                      # 초록·하늘색·보라가 번갈아 박힌 불빛
    for i in range(n):
        a = math.radians(i * 360 / n + 7.5)
        x, z = round(C + rr * math.cos(a)), round(C + rr * math.sin(a))
        put(x, 0, z, (FROG, "sea_lantern", "amethyst_block")[i % 3])
put(C, 3, C, "enchanting_table")
for ox, oz in ((-5, -5), (5, -5), (-5, 5), (5, 5)):
    for y in (2, 3, 4):
        put(C + ox, y, C + oz, BWALL)
    put(C + ox, 5, C + oz, SOUL)

# ============================================================ 붉은 융단: 남쪽 복도에서 보스방 대문까지 (제단 주변은 비킨다)
for dz in range(-HALL_Z + 6, HALL_Z + 8):
    r_ = abs(dz)
    for dx in range(-2, 3):
        x, z = C + dx, C + dz
        if math.hypot(dx, dz) < 9.6:
            continue
        put(x, 1, z, "red_carpet" if abs(dx) <= 1 else "black_carpet")

# ============================================================ 북쪽 보스방 대문: 3단 단상 + 크라잉 옵시디언 문틀 + 룬
for dz in range(-HALL_Z, -HALL_Z + 6):
    for dx in range(-10, 11):
        k = dz + HALL_Z                        # 0..5 (북쪽일수록 높음)
        top = 3 if k <= 1 else 2 if k <= 3 else 1
        for y in range(1, top + 1):
            put(C + dx, y, C + dz, "polished_blackstone_bricks" if y == top else "stone_bricks")
bz = C + DOOR_Z
DOOR_BASE = 4
for dx in range(-ARCH - 1, ARCH + 2):                                         # 감실 테두리
    for y in range(DOOR_BASE, DOOR_BASE + 21):
        inner = abs(dx) <= ARCH and y <= DOOR_BASE + 10 + int(math.sqrt(max(0, ARCH ** 2 - dx * dx)))
        outer = abs(dx) <= ARCH + 1 and y <= DOOR_BASE + 10 + int(math.sqrt(max(0, (ARCH + 1) ** 2 - dx * dx)))
        if outer and not inner:
            for dz in (-HALL_Z - 1, -HALL_Z):
                put(C + dx, y, C + dz, "polished_blackstone_bricks" if (dx + y) % 5 else "chiseled_polished_blackstone")
for dx in range(-ARCH, ARCH + 1):                                             # 감실 바닥
    for dz in range(DOOR_Z + 1, -HALL_Z):
        put(C + dx, 1, C + dz, "polished_blackstone_bricks")
        put(C + dx, 2, C + dz, "polished_blackstone_bricks")
        put(C + dx, 3, C + dz, "polished_blackstone_bricks")
for dx in range(-6, 7):                                                       # 대문 판
    for y in range(DOOR_BASE, DOOR_BASE + 15):
        frame = abs(dx) == 6 or y in (DOOR_BASE, DOOR_BASE + 14)
        put(C + dx, y, bz, "crying_obsidian" if frame else "black_concrete")
for y, blk in ((DOOR_BASE + 3, FROG), (DOOR_BASE + 5, "sea_lantern"), (DOOR_BASE + 7, "amethyst_block"),
               (DOOR_BASE + 9, FROG), (DOOR_BASE + 11, "sea_lantern")):
    for dx in (-3, 0, 3):
        put(C + dx, y, bz, blk)
put(C, DOOR_BASE + 7, bz + 1, "chiseled_polished_blackstone")
for dx in (-ARCH + 1, ARCH - 1):                                              # 대문 양옆 불
    put(C + dx, DOOR_BASE, C + DOOR_Z + 2, FIRE)

# ============================================================ 북쪽 벽 위 문장 세 개 (고목의 수호자 · 서리 거인 · 달빛 마녀)
TREE = ["..LLL..", ".LLLLL.", "LLLLLLL", ".LLLLL.", "...T...", "...T...", "..TTT.."]
FLAKE = ["X..X..X", ".X.X.X.", "..XXX..", "XXXCXXX", "..XXX..", ".X.X.X.", "X..X..X"]
MOON = ["..XXX..", ".XX....", "XX.....", "XX.....", "XX.....", ".XX....", "..XXX.."]
EMB_Y = 21
wz = C - HALL_Z - 1
for cxo, art, plate in ((-10, TREE, "mossy_stone_bricks"), (0, FLAKE, "polished_blackstone_bricks"), (10, MOON, "polished_blackstone_bricks")):
    for ex in range(-4, 5):
        for ey in range(-1, 8):
            put(C + cxo + ex, EMB_Y + ey, wz, plate if (abs(ex) == 4 or ey in (-1, 7)) else "polished_blackstone")
    for ey, row in enumerate(art):
        for ex, ch in enumerate(row):
            if ch == ".":
                continue
            ux = ex - 3
            if art is TREE:
                blk = "dark_oak_log[axis=y]" if ch == "T" else ("emerald_block" if hh(ux + 9, ey) < 50 else "moss_block")
            elif art is FLAKE:
                blk = "sea_lantern" if ch == "C" else "blue_ice"
            else:
                blk = "amethyst_block" if hh(ux + 3, ey) < 70 else "purple_concrete"
            put(C + cxo + ux, EMB_Y + (6 - ey), wz + 1, blk)

# ============================================================ 굵은 기둥 열 + 들보 (양옆 dx = ±12, dz 간격 10)
col_zs = (-22, -12, 12, 22)
for sx in (-1, 1):
    px = C + sx * 12
    for dz in col_zs:
        pz = C + dz
        top = ceil_y(12) - 1
        for ox in (-1, 0, 1):
            for oz in (-1, 0, 1):
                put(px + ox, 0, pz + oz, "polished_andesite")
                for y in range(1, top + 1):
                    put(px + ox, y, pz + oz, wall_block(px + ox, y, pz + oz))
                put(px + ox, top + 1, pz + oz, "chiseled_stone_bricks")
        for y in range(5, top - 2, 6):
            put(px + sx * -2, y, pz, FROG if (y // 6) % 2 else "sea_lantern")
        put(px, 1, pz + 2, FIRE)                                                # 기둥 곁 화로
    for dz in range(col_zs[0], col_zs[-1] + 1):                                 # 들보(양옆 가로)
        if abs(dz) <= 2:
            continue
        if any(abs(dz - c) <= 1 for c in col_zs):
            continue
        by = ceil_y(12) - 5
        put(px, by, C + dz, "stone_bricks")
        put(px, by + 1, C + dz, "mossy_stone_bricks")
        if dz % 5 == 0:
            put(px, by - 1, C + dz, HANG)

# ============================================================ 천장에서 늘어진 사슬 등불
for sx in (-6, 6):
    for dz in (-16, 0, 16):
        cy = ceil_y(sx)
        for y in range(cy - 7, cy + 1):
            put(C + sx, y, C + dz, CHAIN)
        put(C + sx, cy - 8, C + dz, SOULH)
for dz in (-8, 8):
    cy = ceil_y(0)
    for y in range(cy - 9, cy + 1):
        put(C, y, C + dz, CHAIN)
    put(C, cy - 10, C + dz, SOULH)

# 양쪽 가장자리 화로 받침 (dx = ±17)
for sx in (-1, 1):
    for dz in range(-24, 25, 8):
        if free(C + sx * 17, 1, C + dz):
            put(C + sx * 17, 1, C + dz, "polished_blackstone_bricks")
            put(C + sx * 17, 2, C + dz, "polished_blackstone_bricks")
            put(C + sx * 17, 3, C + dz, FIRE)

# ============================================================ 열쇠 제작대와 강화대 (제단 남쪽, 융단 양옆). 나중에 모델로 바꿀 자리
put(C - 6, 1, C + 16, "barrier")                    # 열쇠 제작대: 보이지 않는 블록 + 제작대 모델 (config boss.key-table)
put(C + 6, 1, C + 16, "barrier")                    # 강화대 (config boss.enhance-table)
for sx in (-6, 6):
    put(C + sx - 1, 1, C + 16, SOUL)
    put(C + sx + 1, 1, C + 16, SOUL)

# ============================================================ 남쪽 복도 입구 테두리 (밖에서 보이는 문)
gz = C + HALL_Z + 12
for sx in (-1, 1):
    for y in range(1, 11):
        for oz in (0, 1):
            put(C + sx * (EXIT_HALF + 1), y, gz + oz, "polished_blackstone_bricks" if y % 4 else "chiseled_polished_blackstone")
for dx in range(-EXIT_HALF - 1, EXIT_HALF + 2):
    for oz in (0, 1):
        put(C + dx, 10, gz + oz, "chiseled_polished_blackstone")
put(C - EXIT_HALF - 1, 11, gz, FIRE)
put(C + EXIT_HALF + 1, 11, gz, FIRE)
for dz in range(HALL_Z + 3, HALL_Z + 12, 4):                                    # 복도 천장 등불
    put(C, 8, C + dz, HANG)

# 바깥 풀밭: 풀과 꽃 + 길 옆 등불 기둥
for x in range(S):
    for z in range(S):
        dx, dz = x - C, z - C
        if (x, 0, z) in blocks and (x, 1, z) not in blocks and env(dx, dz) < 1 and abs(dx) > 1:
            k = hh(x * 13, z * 7)
            if k < 14:
                put(x, 1, z, "short_grass")
            elif k == 14:
                put(x, 1, z, "fern")
            elif k == 15:
                put(x, 1, z, "azure_bluet")
            elif k == 16:
                put(x, 1, z, "poppy")
            elif k == 17:
                put(x, 1, z, "flowering_azalea")
for dz in range(HALL_Z + 16, S - C - 2, 8):
    for sx in (-3, 3):
        for y in (1, 2):
            put(C + sx, y, C + dz, "stone_brick_wall[up=true,east=none,north=none,south=none,west=none,waterlogged=false]")
        put(C + sx, 3, C + dz, LANTERN)

# 나무: 언덕과 길을 피해 둘레 풀밭에
trees = []
for _ in range(80):
    tx, tz = random.randint(6, S - 7), random.randint(6, S - 7)
    dx, dz = tx - C, tz - C
    if env(dx, dz) > -8 or (abs(dx) < 7 and dz > 0):
        continue
    if any(math.hypot(tx - a, tz - b) < 9 for a, b, _ in trees):
        continue
    trees.append((tx, tz, "BIG_TREE" if random.random() < 0.25 else ("BIRCH" if random.random() < 0.3 else "TREE")))
    if len(trees) >= 22:
        break

out = {
    "name": "보스 입구 (던전 속 보스방 앞 대전당)",
    "world": "woodhaven",
    "origin": ORIGIN,
    "clear": [[0, 1, 0, S - 1, 50, S - 1]],
    "fills": [{"box": [0, 0, S - 1, S - 1], "top": -1, "depth": 10, "block": "minecraft:dirt", "surface": "minecraft:dirt"}],
    "palette": palette,
    "blocks": [[x, y, z, i] for (x, y, z), i in sorted(blocks.items(), key=lambda t: (t[0][1], t[0][0], t[0][2]))],
    "signs": [],
    "npcs": [],
    "trees": [[tx, 1, tz, tt] for tx, tz, tt in trees],
    "bounds": [0, 0, 0, S - 1, 50, S - 1],
}
json_out = json.dumps(out, ensure_ascii=False)
target = sys.argv[1] if len(sys.argv) > 1 else "test"
servers = ["WoodhavenTestServer"] + (["WoodhavenServer"] if target == "live" else [])
for server in servers:
    d = Path(r"C:\Users\junmi") / server / "plugins" / "WoodhavenCore" / "structures"
    d.mkdir(parents=True, exist_ok=True)
    (d / "boss_hub.json").write_text(json_out, encoding="utf-8")
print("blocks", len(blocks), "trees", len(trees), "origin", ORIGIN, "altar", [ORIGIN[0] + C, ORIGIN[1] + 3, ORIGIN[2] + C], "->", servers)
