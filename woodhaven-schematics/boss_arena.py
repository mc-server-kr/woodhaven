"""보스 경기장 "고목의 투기장" → structures/boss_arena.json (+ previews/boss_arena_top.png)
게임에서: /wh build boss_arena confirm   (구역 전체를 비우고 평탄하게 만든 뒤 짓는다. 위치는 아래 CENTER 그대로)

137x137 정사각형 부지(바깥은 풀밭), 중심 (68, 68). 로마 투기장 모양. 이전 크기의 0.75배(전투장 반지름 34, 성벽 높이 20).
 - 전투장: 반지름 34 (Boss 설정 radius). 모래빛 사암 바닥 + 안산암 원·돌벽돌 원, 동서남북 안산암 길
 - 한가운데 3단 제단: 맨 위 마법부여대(제단 블록), 둘레에 영혼 등불 기둥 4개
 - 전투장 둘레 낮은 벽(높이 5) 위에 등불
 - 관중석: 반지름 26~35, 바깥으로 갈수록 높아지는 계단식 좌석(계단 블록)
 - 바깥 성벽: 높이 20, 위에 총안(톱니). 출입구 없음
제단 블록 월드 좌표 = ORIGIN + (68, 3, 68), 구역 중심 = ORIGIN + (68, 0, 68).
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
ARENA_R = 34.8
STAND0 = 35.7
STAND1 = 46.5
WALL1 = 48.0
WALL_H = 20
WALL = "stone_brick_wall[up=true,east=none,north=none,south=none,west=none,waterlogged=false]"
BWALL = "polished_blackstone_brick_wall[up=true,east=none,north=none,south=none,west=none,waterlogged=false]"
SLAB = "stone_brick_slab[type=bottom,waterlogged=false]"
LANTERN = "lantern[hanging=false,waterlogged=false]"
SOUL = "soul_lantern[hanging=false,waterlogged=false]"

random.seed(32)
palette, index = [], {}
blocks = {}


def pal(s):
    if s not in index:
        index[s] = len(palette)
        palette.append(s if s.startswith("minecraft:") else "minecraft:" + s)
    return index[s]


def put(x, y, z, block):
    blocks[(x, y, z)] = pal(block)


def stairs(name, facing, half="bottom"):
    return f"{name}[facing={facing},half={half},shape=straight,waterlogged=false]"


def toward_center(dx, dz):
    if abs(dx) >= abs(dz):
        return "west" if dx > 0 else "east"
    return "north" if dz > 0 else "south"


def hh(x, z):
    return (x * 73856093 ^ z * 19349663) % 100


def sand(x, z):
    r = hh(x * 3 + 1, z * 5 + 2)
    return "smooth_sandstone" if r < 55 else "sandstone" if r < 88 else "cut_sandstone"


def brick(i):
    r = (i * 2654435761) % 100
    return "mossy_stone_bricks" if r < 12 else "cracked_stone_bricks" if r < 20 else "stone_bricks"


def stand_h(r):
    return 5 + int((r - STAND0) // 2)


def gate_off(dx, dz):
    """출입구 줄(중심선에서 3칸 이내, 전투장 벽 바깥쪽)인가"""
    return False


def in_tower(dx, dz):
    for a, o in ((abs(dz), abs(dx)), (abs(dx), abs(dz))):
        if False:
            return True
    return False


for x in range(S):
    for z in range(S):
        dx, dz = x - C, z - C
        r = math.hypot(dx, dz)
        if r <= ARENA_R:                                   # ---- 전투장 바닥
            axis = (abs(dx) <= 1 or abs(dz) <= 1) and r > 9
            if axis:
                put(x, 0, z, "polished_andesite")
            elif 27 <= r < 28:
                put(x, 0, z, "chiseled_stone_bricks")
            elif 14 <= r < 15:
                put(x, 0, z, "polished_andesite")
            elif 31.5 <= r < 32.5:
                put(x, 0, z, "stone_bricks")
            else:
                put(x, 0, z, sand(x, z))
        elif r <= STAND0:                                  # ---- 전투장 벽
            put(x, 0, z, "stone_bricks")
            if gate_off(dx, dz):
                put(x, 0, z, "polished_andesite")
            else:
                for y in range(1, 5):
                    put(x, y, z, brick(x * 17 + z * 5 + y))
                put(x, 5, z, SLAB)
        elif r <= STAND1:                                  # ---- 관중석
            if gate_off(dx, dz):
                put(x, 0, z, "polished_andesite")
            else:
                h = stand_h(r)
                for y in range(0, h):
                    put(x, y, z, "stone_bricks")
                if (r - STAND0) % 2 < 1:
                    put(x, h, z, stairs("stone_brick_stairs", toward_center(dx, dz)))
                else:
                    put(x, h, z, "polished_andesite")
        elif r <= WALL1:                                   # ---- 바깥 성벽
            if gate_off(dx, dz):
                put(x, 0, z, "polished_andesite")
                put(x, 7, z, "chiseled_stone_bricks")
            else:
                for y in range(0, WALL_H):
                    put(x, y, z, brick(x * 13 + z * 7 + y * 3))
                ang = int(math.degrees(math.atan2(dz, dx)) // 3) % 2
                put(x, WALL_H, z, "stone_bricks" if ang == 0 else SLAB)
        else:                                              # ---- 바깥 풀밭 + 길
            on_path = False
            put(x, 0, z, "dirt_path" if on_path else "grass_block")
        # ---- 문루 탑 (4곳)
        if in_tower(dx, dz) and r > 58:
            for y in range(0, 17):
                put(x, y, z, "stone_bricks" if y < 16 else "chiseled_stone_bricks")
            if (x + z) % 2 == 0:
                put(x, 17, z, SLAB)
        # ---- 중앙 3단 제단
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

# 전투장 벽 위 등불: 10도마다 (출입구 근처 제외)
for deg in range(0, 360, 10):
    a = math.radians(deg)
    x, z = round(C + 35.2 * math.cos(a)), round(C + 35.2 * math.sin(a))
    dx, dz = x - C, z - C
    if (abs(dx) <= 5 and abs(dz) > 44) or (abs(dz) <= 5 and abs(dx) > 44):
        continue
    if (x, 5, z) in blocks:
        put(x, 6, z, LANTERN)

# 관중석 등불 기둥: 15도마다 좌석 위 2칸짜리 벽 기둥 + 등불
for deg in range(0, 360, 15):
    a = math.radians(deg)
    x, z = round(C + 45.0 * math.cos(a)), round(C + 45.0 * math.sin(a))
    dx, dz = x - C, z - C
    r = math.hypot(dx, dz)
    if (abs(dx) <= 6 and abs(dz) > 44) or (abs(dz) <= 6 and abs(dx) > 44):
        continue
    h = stand_h(r)
    if (x, h, z) not in blocks:
        continue
    for y in (h + 1, h + 2):
        put(x, y, z, WALL)
    put(x, h + 3, z, LANTERN)

# 제단: 단 위(y=3)의 마법부여대 + 둘레 영혼 등불 기둥 4개
put(C, 3, C, "enchanting_table")
for ox, oz in ((-5, -5), (5, -5), (-5, 5), (5, 5)):
    for y in (2, 3, 4):
        put(C + ox, y, C + oz, BWALL)
    put(C + ox, 5, C + oz, SOUL)

out = {
    "name": "고목의 투기장 (보스: 고목의 수호자)",
    "world": "woodhaven",
    "origin": ORIGIN,
    "clear": [[0, 1, 0, S - 1, 34, S - 1]],
    "fills": [{"box": [0, 0, S - 1, S - 1], "top": -1, "depth": 10, "block": "minecraft:dirt", "surface": "minecraft:dirt"}],
    "palette": palette,
    "blocks": [[x, y, z, i] for (x, y, z), i in sorted(blocks.items(), key=lambda t: (t[0][1], t[0][0], t[0][2]))],
    "signs": [],
    "npcs": [],
    "bounds": [0, 0, 0, S - 1, 34, S - 1],
}
json_out = json.dumps(out, ensure_ascii=False)
target = sys.argv[1] if len(sys.argv) > 1 else "test"
servers = ["WoodhavenTestServer"] + (["WoodhavenServer"] if target == "live" else [])
for server in servers:
    d = Path(r"C:\Users\junmi") / server / "plugins" / "WoodhavenCore" / "structures"
    d.mkdir(parents=True, exist_ok=True)
    (d / "boss_arena.json").write_text(json_out, encoding="utf-8")
print("blocks", len(blocks), "origin", ORIGIN, "altar", [ORIGIN[0] + C, ORIGIN[1] + 3, ORIGIN[2] + C],
      "center", [ORIGIN[0] + C, ORIGIN[1], ORIGIN[2] + C], "->", servers)

from PIL import Image  # noqa: E402

COL = {"stone_bricks": (150, 150, 150), "mossy_stone_bricks": (118, 134, 106), "cracked_stone_bricks": (130, 130, 130),
       "chiseled_stone_bricks": (170, 170, 170), "polished_andesite": (190, 190, 186), "grass_block": (98, 148, 70),
       "dirt_path": (150, 120, 70), "polished_blackstone_bricks": (46, 42, 52), "enchanting_table": (190, 40, 60),
       "lantern": (255, 204, 68), "soul_lantern": (90, 200, 220), "smooth_sandstone": (222, 208, 160),
       "sandstone": (214, 198, 150), "cut_sandstone": (220, 204, 156), "stone_brick_slab": (150, 150, 150),
       "stone_brick_stairs": (140, 140, 140), "stone_brick_wall": (120, 120, 120)}
top = {}
for (x, y, z), i in blocks.items():
    if (x, z) not in top or y > top[(x, z)][0]:
        top[(x, z)] = (y, palette[i].replace("minecraft:", "").split("[")[0])
K = 8
img = Image.new("RGB", (S * K, S * K), (60, 44, 30))
for (x, z), (y, name) in top.items():
    col = COL.get(name, (120, 120, 120))
    shade = min(60, y * 4)
    col = tuple(min(255, c + shade) for c in col)
    for px in range(K):
        for pz in range(K):
            img.putpixel((x * K + px, z * K + pz), col)
prev = Path(__file__).parent / "previews"
prev.mkdir(exist_ok=True)
img.save(prev / "boss_arena_top.png")
print("preview", prev / "boss_arena_top.png")
