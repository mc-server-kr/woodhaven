"""물 보스 '심해의 군주 나르가스' 전투장 구조물 생성기 → structures/boss_sky_water.json  (가라앉은 해신의 신전, 하늘 섬)
참고: 둥근 프리즈머린 광장(바닥 가운데 삼지창 문양), 가장자리 계단 턱과 물길, 바다 랜턴 기둥, 삼지창 깃발이 걸린 바깥 벽의 아치,
      북쪽 끝에 큰 계단과 폭포, 해마 석상, 삼지창을 든 해신 좌상(왕좌), 바깥의 산호 정원.
전투 구역: 가운데 반지름 34의 평평한 바닥(윗면 y=0), 천장은 뚫려 있다 (코드 상수 NargasPatterns.RP = 34).
 - 계단 턱 반지름 34~36.5 → 얕은 물길 36.5~40.5 (북·남 다리) → 바깥 벽 40.5~43.5 (높이 14, 아치 창).
 - 북쪽: 벽을 지나 계단(4단) → 단상(y=4) → 반원 신전 벽 + 왕좌 + 해신 석상(삼지창을 든 좌상) + 폭포 + 해마 석상 2개.
 - 산호 기둥 ×6 (반지름 24): 계단식 3단. 3페이즈 만조 때 피신하는 곳 (윗면 y=3). 진주 받침대 ×4 (동서남북 반지름 11).
 - 섬 아래는 둥근 그릇 모양 암반. 섬 한가운데 = 상대 (80, 0, 80) → 월드 (3666, 200, 518).
설치: /wh build boss_sky_water confirm
"""
import json
import math
import random
import sys
from pathlib import Path

CX = CZ = 80
ORIGIN = [3586, 200, 438]
RP = 34          # 전투 구역(평평한 바닥) 반지름
RIM = 36.5       # 계단 턱 바깥
MOAT = 40.5      # 물길 바깥
WALLR = 43.5     # 바깥 벽 바깥
ISL = 78         # 섬 반지름
WALL_H = 14
OUT = Path(sys.argv[1]) if len(sys.argv) > 1 else Path(__file__).parent / "src" / "boss_sky_water.json"
rnd = random.Random(20261124)
B = {}


def put(dx, y, dz, name):
    B[(CX + int(round(dx)), int(y), CZ + int(round(dz)))] = name


def get(dx, y, dz):
    return B.get((CX + int(round(dx)), int(y), CZ + int(round(dz))))


def box(x0, x1, y0, y1, z0, z1, name):
    for x in range(int(x0), int(x1) + 1):
        for y in range(int(y0), int(y1) + 1):
            for z in range(int(z0), int(z1) + 1):
                put(x, y, z, name)


def hs(x, z, s=0):
    return (int(x) * 73856093 ^ int(z) * 19349663 ^ s * 83492791) % 100


def pick(h, table):
    for lim, name in table:
        if h < lim:
            return name
    return table[-1][1]


def at(r, ang):
    return r * math.cos(ang), r * math.sin(ang)


def stairs(face, half="bottom", kind="stone_brick_stairs"):
    return f"minecraft:{kind}[facing={face},half={half},shape=straight,waterlogged=false]"


FLOOR = [(34, "minecraft:prismarine_bricks"), (58, "minecraft:stone_bricks"), (74, "minecraft:prismarine"), (84, "minecraft:mossy_stone_bricks"),
         (94, "minecraft:cracked_stone_bricks"), (100, "minecraft:dark_prismarine")]
WALL = [(50, "minecraft:stone_bricks"), (70, "minecraft:prismarine_bricks"), (82, "minecraft:mossy_stone_bricks"), (92, "minecraft:dark_prismarine"),
        (100, "minecraft:cracked_stone_bricks")]
ROCK = [(28, "minecraft:prismarine"), (50, "minecraft:dark_prismarine"), (76, "minecraft:stone"), (100, "minecraft:tuff")]
TERR = [(40, "minecraft:stone_bricks"), (62, "minecraft:mossy_stone_bricks"), (80, "minecraft:prismarine_bricks"), (92, "minecraft:cracked_stone_bricks"),
        (100, "minecraft:tuff")]
CORAL = ["minecraft:tube_coral_block", "minecraft:brain_coral_block", "minecraft:bubble_coral_block", "minecraft:fire_coral_block", "minecraft:horn_coral_block"]
LANT = "minecraft:sea_lantern"
RAD = int(ISL) + 2
NORTH = -math.pi / 2


def adiff(a, b):
    return (a - b + math.pi) % (2 * math.pi) - math.pi


# ================================================================ 1) 섬 암반 + 바깥 바닥 + 광장 + 물길
for dx in range(-RAD, RAD + 1):
    for dz in range(-RAD, RAD + 1):
        r = math.hypot(dx, dz)
        ang = math.atan2(dz, dx)
        if r > ISL + 0.5 * math.sin(5 * ang) + 0.6 * math.sin(11 * ang):
            continue
        depth = int(16 * (1 - (r / ISL) ** 1.4)) + 4
        for dy in range(1, depth + 1):
            put(dx, -dy, dz, pick(hs(dx, dz, dy), ROCK))
        if r <= RP:
            put(dx, 0, dz, pick(hs(dx, dz), FLOOR))
        elif r <= RIM:  # 수조 벽: 만조 때 진짜 물을 가둔다 (윗면 y=3, 물은 y=2까지)
            put(dx, 0, dz, "minecraft:stone_bricks")
            for y in (1, 2):
                put(dx, y, dz, pick(hs(dx, dz, y + 31), WALL))
            put(dx, 3, dz, "minecraft:stone_brick_slab[type=bottom,waterlogged=false]" if hs(dx, dz, 3) < 55 else "minecraft:prismarine_brick_slab[type=bottom,waterlogged=false]")
        elif r <= MOAT:
            put(dx, -1, dz, "minecraft:prismarine_bricks")
            put(dx, 0, dz, "minecraft:water")
        elif r > WALLR:
            put(dx, 0, dz, pick(hs(dx, dz, 5), TERR))

# 광장 무늬: 바깥 어두운 테두리, 청록 고리, 십자 길, 바다 랜턴 점
for dx in range(-RP, RP + 1):
    for dz in range(-RP, RP + 1):
        r = math.hypot(dx, dz)
        if r > RP:
            continue
        if 33.0 < r <= RP:
            put(dx, 0, dz, "minecraft:dark_prismarine")
        elif 30.0 < r <= 30.9 or 20.0 < r <= 20.8:
            put(dx, 0, dz, "minecraft:prismarine")
        elif abs(dx) <= 1 or abs(dz) <= 1:
            put(dx, 0, dz, "minecraft:prismarine_bricks" if (abs(dx) + abs(dz)) % 4 else "minecraft:prismarine")
for ring, n in ((30.4, 40), (20.4, 28)):
    for k in range(n):
        x, z = at(ring, k * 2 * math.pi / n)
        put(x, 0, z, LANT)
for k in range(24):  # 가운데 길 위 바다 랜턴 줄
    for sgn in (-1, 1):
        put(0, 0, sgn * (12 + k), LANT if k % 4 == 0 else "minecraft:prismarine")

# 가운데 삼지창 문양: 파란 원판 + 금빛 테두리 + 흰 삼지창 (끝이 북쪽, 해신 석상 쪽)
for dx in range(-11, 12):
    for dz in range(-11, 12):
        r = math.hypot(dx, dz)
        if r <= 9.2:
            put(dx, 0, dz, "minecraft:blue_concrete")
        elif r <= 10.2:
            put(dx, 0, dz, "minecraft:yellow_concrete")
TRI = set()
for v in range(-7, 7):  # 자루
    TRI.add((0, v))
for u in range(-4, 5):  # 가로대
    TRI.add((u, 2))
for u in (-4, 0, 4):  # 세 갈래
    for v in range(2, 8 if u == 0 else 7):
        TRI.add((u, v))
for u, v in ((-5, 5), (-3, 5), (-1, 6), (1, 6), (3, 5), (5, 5), (-5, 6), (5, 6), (-4, 7), (4, 7), (0, 8), (-1, 7), (1, 7)):  # 화살촉
    TRI.add((u, v))
for u, v in TRI:
    put(u, 0, -v + 1, "minecraft:white_concrete")

# 계단 턱 랜턴: 일정 간격으로 돌 기둥 + 바다 랜턴
for k in range(32):
    ang = k * 2 * math.pi / 32
    if abs(adiff(ang, NORTH)) < 0.2 or abs(adiff(ang, math.pi / 2)) < 0.2:
        continue
    x, z = at(RIM - 1.2, ang)
    put(x, 4, z, "minecraft:stone_brick_wall")
    put(x, 5, z, LANT)

# ================================================================ 2) 북·남 다리 (물길 위)
for sgn in (-1, 1):
    for dz in range(int(RIM) - 1, int(MOAT) + 2):
        for dx in range(-3, 4):
            put(dx, -1, sgn * dz, "minecraft:stone_bricks")
            put(dx, 0, sgn * dz, "minecraft:stone_bricks" if dx % 2 == 0 else "minecraft:prismarine_bricks")
        for dx in (-4, 4):
            put(dx, 0, sgn * dz, "minecraft:stone_bricks")
            put(dx, 1, sgn * dz, "minecraft:stone_brick_wall")
        if dz % 3 == 0:
            for dx in (-4, 4):
                put(dx, 2, sgn * dz, LANT)

# ================================================================ 3) 바깥 벽: 아치 창, 기둥, 깃발
def banner(dx0, dz0, tx, tz, y0):
    """삼지창 깃발: 파란 양모에 노란 삼지창. (tx, tz) = 가로 방향 단위벡터"""
    pat = ["X.X.X", "X.X.X", "XXXXX", "..X..", "..X..", "..X..", "..X.."]
    for row, line in enumerate(pat):
        for col, ch in enumerate(line):
            put(dx0 + (col - 2) * tx, y0 + len(pat) - 1 - row, dz0 + (col - 2) * tz, "minecraft:yellow_wool" if ch == "X" else "minecraft:blue_wool")
    for col in range(5):  # 아래 삼각 끝
        pass
    put(dx0, y0 - 1, dz0, "minecraft:blue_wool")


WIN = [math.radians(k * 18 + 9) for k in range(20)]
for dx in range(-RAD, RAD + 1):
    for dz in range(-RAD, RAD + 1):
        r = math.hypot(dx, dz)
        if not (MOAT < r <= WALLR):
            continue
        ang = math.atan2(dz, dx)
        north = abs(adiff(ang, NORTH)) < 0.2
        south = abs(adiff(ang, math.pi / 2)) < 0.2
        if (north or south) and abs(dx) <= 6:  # 문: 폭 13, 위가 둥글다
            top = 9 + int(math.sqrt(max(0.0, 7 ** 2 - dx * dx)) * 0.55)
        else:
            top = -99
        w = min(WIN, key=lambda q: abs(adiff(ang, q)))
        tang = abs(r * math.sin(adiff(ang, w)))
        for y in range(-1, WALL_H):
            if y >= 1 and y <= top:
                if south:  # 남쪽 문은 닫힌 검은 대문 (밖과 완전히 끊는다)
                    put(dx, y, dz, "minecraft:chiseled_polished_blackstone" if (y % 4 == 0 or abs(dx) % 5 == 0) else "minecraft:polished_blackstone_bricks")
                continue  # 북쪽 문 구멍 (신전 홀로 이어진다)
            if 1 <= y <= 10 and not (north or south):  # 아치 창 (위가 뾰족)
                hw = 2.4 if y <= 7 else 2.4 * math.sqrt(max(0.0, 1 - ((y - 7) / 3.6) ** 2))
                if tang <= hw:
                    put(dx, y, dz, "minecraft:cyan_stained_glass" if r < WALLR - 1.2 else "minecraft:deepslate_tiles")  # 창: 어두운 청록 유리, 바깥은 막힘
                    continue
            put(dx, y, dz, pick(hs(dx, dz, y + 7), WALL))
        put(dx, WALL_H, dz, "minecraft:stone_brick_slab[type=bottom,waterlogged=false]" if hs(dx, dz, 3) < 55 else "minecraft:prismarine_brick_slab[type=bottom,waterlogged=false]")
# 창 아래 가로띠와 바다 랜턴, 안쪽 깃발
for k in range(20):
    ang = k * math.pi / 10
    if abs(adiff(ang, NORTH)) < 0.35 or abs(adiff(ang, math.pi / 2)) < 0.35:
        continue
    x, z = at(MOAT + 0.5, ang)
    put(x, 11, z, LANT)
    if k % 2 == 0:
        tx, tz = -math.sin(ang), math.cos(ang)
        bx, bz = at(MOAT + 0.1, ang)
        banner(bx, bz, tx, tz, 3)
# 큰 기둥(필론) 8개: 바깥 벽을 따라, 위에 바다 랜턴
for k in range(10):
    ang = NORTH + math.radians(36 + k * 36)
    if abs(adiff(ang, math.pi / 2)) < 0.3:
        continue
    px, pz = at(MOAT + 1.5, ang)
    for ox in range(-2, 3):
        for oz in range(-2, 3):
            if abs(ox) == 2 and abs(oz) == 2:
                continue
            for y in range(-1, 20):
                put(px + ox, y, pz + oz, "minecraft:chiseled_stone_bricks" if y in (0, 6, 12) else pick(hs(px + ox, pz + oz, y), WALL))
    for ox in range(-1, 2):
        for oz in range(-1, 2):
            put(px + ox, 20, pz + oz, "minecraft:stone_bricks")
            put(px + ox, 21, pz + oz, LANT)
    put(px, 22, pz, "minecraft:prismarine_brick_slab[type=bottom,waterlogged=false]")

# ================================================================ 4) 북쪽: 계단 → 단상 → 반원 신전 벽 → 왕좌와 해신 석상 → 폭포 → 해마
TERRACE_Y = 4
for dz in range(-52, -43):  # 계단 4단
    k = int((-44 - dz) // 2)
    h = min(TERRACE_Y, k + 1)
    for dx in range(-6, 7):
        for y in range(1, h + 1):
            put(dx, y, dz, "minecraft:stone_bricks" if y < h else "minecraft:prismarine_bricks")
    for sx in (-7, 7):
        for y in range(1, h + 2):
            put(sx, y, dz, "minecraft:stone_brick_wall" if y > 1 else "minecraft:stone_bricks")
        if dz % 2 == 0:
            put(sx, h + 2, dz, LANT)
APSE_C = -54
for dx in range(-24, 25):
    for dz in range(-74, -44):
        ra = math.hypot(dx, dz - APSE_C)
        if dz <= APSE_C and ra <= 17.5 or (dz > APSE_C and abs(dx) <= 17 and dz < -51):
            for y in range(1, TERRACE_Y + 1):
                put(dx, y, dz, "minecraft:stone_bricks" if y < TERRACE_Y else pick(hs(dx, dz, 9), FLOOR))
# 반원 벽: 높이 30, 아치 창 (뒤에서 푸른 유리가 빛난다)
for dx in range(-24, 25):
    for dz in range(-80, -44):
        ra = math.hypot(dx, dz - APSE_C)
        if not (17.5 < ra <= 20.5) or dz > APSE_C + 1:
            continue
        ang = math.atan2(dz - APSE_C, dx)
        for y in range(1, 31):
            win = False
            if 6 <= y <= 22:
                w2 = min((math.radians(180 + k * 20) for k in range(0, 10)), key=lambda q: abs(adiff(ang, q)))
                tg = abs(ra * math.sin(adiff(ang, w2)))
                hw = 2.0 if y <= 17 else 2.0 * math.sqrt(max(0.0, 1 - ((y - 17) / 5.0) ** 2))
                win = tg <= hw
            if win:
                put(dx, y, dz, "minecraft:light_blue_stained_glass")
                put(dx, y, dz - 1 if dz - APSE_C < 0 else dz, "minecraft:sea_lantern" if y % 3 == 0 and False else "minecraft:light_blue_stained_glass")
            else:
                put(dx, y, dz, pick(hs(dx, dz, y + 11), WALL))
        put(dx, 31, dz, "minecraft:stone_brick_slab[type=bottom,waterlogged=false]")
for dz in range(-52, -44):  # 단상 양옆 짧은 벽
    pass

SZ = -60  # 석상 기준 z (lz 양수 = 남쪽)


def S(x0, x1, y0, y1, z0, z1, name):
    box(x0, x1, y0, y1, SZ + z0, SZ + z1, name) if False else box(x0, x1, y0, y1, SZ + z0, SZ + z1, name)


STONE = "minecraft:stone_bricks"
SMOOTH = "minecraft:polished_andesite"
GOLD = "minecraft:gold_block"
PRIS = "minecraft:prismarine"
WHITE = "minecraft:diorite"
BY = TERRACE_Y + 1
# 받침 2단
S(-9, 9, BY, BY + 2, -8, 6, STONE)
S(-7, 7, BY + 3, BY + 4, -7, 5, SMOOTH)
for x in range(-9, 10):
    put(x, BY + 2, SZ + 6, "minecraft:chiseled_stone_bricks")
# 왕좌: 등받이(위가 둥글다)와 팔걸이, 방석
S(-5, 5, BY + 5, BY + 6, -6, 4, STONE)
for y in range(BY + 5, BY + 27):
    hw = 6 if y < BY + 21 else max(2, int(6 - (y - (BY + 21)) * 0.8))
    S(-hw, hw, y, y, -9, -7, STONE if (y + 1) % 5 else "minecraft:chiseled_stone_bricks")
S(-7, -6, BY + 5, BY + 9, -7, 3, STONE)
S(6, 7, BY + 5, BY + 9, -7, 3, STONE)
S(-7, -6, BY + 10, BY + 10, -7, 3, "minecraft:stone_brick_slab[type=bottom,waterlogged=false]")
S(6, 7, BY + 10, BY + 10, -7, 3, "minecraft:stone_brick_slab[type=bottom,waterlogged=false]")
for y in range(BY + 5, BY + 25, 4):  # 등받이 세로 홈에 바다 랜턴
    S(-6, -6, y, y + 1, -6, -6, PRIS)
    S(6, 6, y, y + 1, -6, -6, PRIS)
# 다리(허벅지, 정강이, 발)
S(-4, -1, BY + 7, BY + 9, -4, 2, SMOOTH)
S(1, 4, BY + 7, BY + 9, -4, 2, SMOOTH)
S(-4, -1, BY + 4, BY + 9, 2, 3, SMOOTH)
S(1, 4, BY + 4, BY + 9, 2, 3, SMOOTH)
S(-4, -1, BY + 3, BY + 3, 2, 5, SMOOTH)
S(1, 4, BY + 3, BY + 3, 2, 5, SMOOTH)
# 몸통, 허리띠, 어깨
S(-4, 4, BY + 10, BY + 21, -7, -3, SMOOTH)
S(-4, 4, BY + 10, BY + 11, -3, -3, GOLD)
S(-3, 3, BY + 18, BY + 20, -2, -2, "minecraft:chiseled_stone_bricks")
S(-6, 6, BY + 19, BY + 21, -7, -3, STONE)
# 왼팔(동쪽): 무릎에 얹음 / 오른팔(서쪽): 삼지창을 든다
S(5, 6, BY + 11, BY + 19, -6, -4, SMOOTH)
S(4, 6, BY + 10, BY + 11, -4, 1, SMOOTH)
S(-7, -6, BY + 14, BY + 19, -6, -4, SMOOTH)
S(-9, -6, BY + 14, BY + 16, -5, -1, SMOOTH)
S(-9, -8, BY + 13, BY + 17, -2, -1, SMOOTH)
# 머리: 얼굴, 코, 눈, 수염과 콧수염, 머리카락, 왕관
S(-2, 2, BY + 22, BY + 27, -7, -3, SMOOTH)
S(0, 0, BY + 24, BY + 25, -2, -2, SMOOTH)
put(-1, BY + 25, SZ - 2, "minecraft:polished_blackstone")
put(1, BY + 25, SZ - 2, "minecraft:polished_blackstone")
S(-2, 2, BY + 23, BY + 23, -2, -2, WHITE)
for k, (hw, y0, y1) in enumerate(((2, BY + 18, BY + 22), (1, BY + 14, BY + 17), (0, BY + 12, BY + 13))):
    S(-hw, hw, y0, y1, -3, -2, WHITE)
S(-3, 3, BY + 26, BY + 29, -8, -3, WHITE)
S(-3, 3, BY + 22, BY + 25, -8, -8, WHITE)
S(-3, 3, BY + 29, BY + 30, -8, -3, GOLD)
for i, hx in enumerate((-3, -2, 0, 2, 3)):
    S(hx, hx, BY + 31, BY + 31 + (3 if hx == 0 else 2), -6, -6, GOLD)
S(0, 0, BY + 30, BY + 30, -3, -3, LANT)
# 삼지창: 자루(오른손), 가로대, 세 갈래와 발광 끝
S(-9, -8, BY + 6, BY + 46, -2, -1, PRIS)
for y in range(BY + 12, BY + 46, 6):
    S(-9, -8, y, y, -2, -1, "minecraft:dark_prismarine")
S(-13, -4, BY + 47, BY + 48, -2, -1, PRIS)
for tx in (-13, -9, -5):
    S(tx, tx, BY + 49, BY + 53, -2, -1, PRIS)
    S(tx, tx, BY + 54, BY + 55, -2, -1, LANT)
S(-14, -14, BY + 48, BY + 50, -2, -1, PRIS)
S(-4, -4, BY + 48, BY + 50, -2, -1, PRIS)

# 폭포: 벽 안쪽 양옆에서 흘러내리는 유리 줄기와 아래 물받이
for sx in (-1, 1):
    for dy in range(1, 27):
        for ox in (0, 1):
            put(sx * 13 + ox * sx, TERRACE_Y + dy, -66, "minecraft:cyan_stained_glass")
        if dy % 5 == 0:
            put(sx * 13, TERRACE_Y + dy, -67, LANT)
    for ox in range(-3, 4):
        for oz in range(-3, 4):
            put(sx * 13 + ox, TERRACE_Y, -63 + oz, "minecraft:prismarine_bricks")
            put(sx * 13 + ox, TERRACE_Y + 1, -63 + oz, "minecraft:water" if abs(ox) <= 2 and abs(oz) <= 2 else "minecraft:stone_brick_wall")


def seahorse(cx, cz, face):
    """해마 석상 (face: +1 이면 남쪽, -1 이면 북쪽을 본다)"""
    base_y = TERRACE_Y + 1
    for ox in range(-2, 3):
        for oz in range(-2, 3):
            put(cx + ox, base_y, cz + oz, "minecraft:dark_prismarine")
            put(cx + ox, base_y + 1, cz + oz, "minecraft:prismarine_bricks")
    y0 = base_y + 2
    for i in range(0, 16):
        t = i / 15
        zo = int(round(2.4 * math.sin(t * math.pi * 1.5)))
        th = 1 if i > 11 else 2
        for ox in range(-th + 1, th):
            for oz in range(0, th + 1):
                put(cx + ox, y0 + i, cz + (zo + oz) * face, PRIS if (i + ox) % 5 else "minecraft:prismarine_bricks")
    for i in range(0, 6):  # 꼬리 말림
        put(cx, y0 + 1 - (i == 0), cz + face * (3 - i // 2), PRIS)
    for i in range(5, 11):  # 등지느러미
        put(cx, y0 + i, cz - face * 2, "minecraft:dark_prismarine")
    hz = cz + face * 3
    for i in range(1, 5):  # 주둥이
        put(cx, y0 + 15, hz + face * i, PRIS)
    put(cx, y0 + 16, hz + face * 1, "minecraft:prismarine_bricks")
    put(cx + 1, y0 + 16, hz + face * 1, LANT)
    put(cx - 1, y0 + 16, hz + face * 1, LANT)


seahorse(-12, -49, 1)
seahorse(12, -49, 1)

# ================================================================ 5) 산호 기둥 ×6 (만조 피신처), 진주 받침대 ×4
for k in range(6):
    px, pz = at(24, math.pi * 2 * k / 6 + math.pi / 6)
    for dy, rad in ((1, 3.0), (2, 2.2), (3, 1.5)):
        for ox in range(-3, 4):
            for oz in range(-3, 4):
                if math.hypot(ox, oz) <= rad:
                    put(px + ox, dy, pz + oz, rnd.choice(CORAL))
    put(px, 4, pz, LANT)
for k in range(4):
    px, pz = at(11, math.pi / 2 * k)
    for dy in (1, 2):
        put(px, dy, pz, "minecraft:dark_prismarine")
    put(px, 3, pz, LANT)

# ================================================================ 6) 바깥 산호 정원, 해초, 무너진 기둥
for k in range(46):
    ang = rnd.random() * 2 * math.pi
    r = rnd.uniform(WALLR + 3, ISL - 4)
    if -2.5 < ang < -0.6 and False:
        continue
    px, pz = at(r, ang)
    if pz < -42 and abs(px) < 26:  # 북쪽 신전 구역은 비운다
        continue
    kind = rnd.random()
    if kind < 0.45:  # 산호 덩어리
        for i in range(rnd.randint(2, 5)):
            h = rnd.randint(1, 5)
            ox, oz = rnd.randint(-2, 2), rnd.randint(-2, 2)
            c = rnd.choice(CORAL)
            for y in range(1, h + 1):
                put(px + ox, y, pz + oz, c)
            if rnd.random() < 0.3:
                put(px + ox, h + 1, pz + oz, LANT)
    elif kind < 0.8:  # 해초(초록 양모 줄기)
        for i in range(rnd.randint(2, 4)):
            ox, oz = rnd.randint(-2, 2), rnd.randint(-2, 2)
            for y in range(1, rnd.randint(5, 11)):
                put(px + ox + int(round(math.sin(y * 0.8 + i))), y, pz + oz, "minecraft:green_wool" if y % 4 else "minecraft:lime_wool")
    else:  # 무너진 기둥
        h = rnd.randint(4, 10)
        for y in range(1, h + 1):
            for ox in range(0, 2):
                for oz in range(0, 2):
                    put(px + ox, y, pz + oz, "minecraft:chiseled_stone_bricks" if y % 4 == 0 else pick(hs(px + ox, pz + oz, y), WALL))
        if rnd.random() < 0.6:
            put(px, h + 1, pz, "minecraft:stone_brick_slab[type=bottom,waterlogged=false]")


# ================================================================ 6b) 광장 방사선, 벽 장식(벽기둥·처마), 계단 카펫
for k in range(16):  # 바닥 방사선: 가운데 문양에서 가장자리까지 어두운 줄과 바다 랜턴
    ang = k * math.pi / 8
    for r in range(11, 33):
        x, z = at(r, ang)
        put(x, 0, z, LANT if r % 5 == 0 else "minecraft:dark_prismarine")
for k in range(48):  # 바깥 고리 파도 무늬
    ang = k * math.pi / 24
    for r in (31.6, 32.4):
        x, z = at(r, ang)
        put(x, 0, z, "minecraft:prismarine" if k % 2 else "minecraft:dark_prismarine")
for k in range(20):  # 벽기둥(창 사이)과 기둥머리·받침
    ang = k * math.pi / 10
    if abs(adiff(ang, NORTH)) < 0.3 or abs(adiff(ang, math.pi / 2)) < 0.3:
        continue
    for off in (-0.04, 0.0, 0.04):
        for rr in (MOAT - 1.0, MOAT - 0.2):
            x, z = at(rr, ang + off)
            for y in range(1, 13):
                put(x, y, z, "minecraft:chiseled_stone_bricks" if y in (1, 6, 12) else pick(hs(x, z, y + 3), WALL))
for dx in range(-RAD, RAD + 1):  # 처마: 벽 위쪽 두 줄을 돌출시킨 장식 띠
    for dz in range(-RAD, RAD + 1):
        r = math.hypot(dx, dz)
        if MOAT - 0.9 < r <= MOAT and not (abs(math.atan2(dz, dx) - NORTH) < 0.2 and abs(dx) <= 7):
            put(dx, 12, dz, "minecraft:chiseled_stone_bricks")
            put(dx, 13, dz, "minecraft:prismarine_bricks")
for dz in range(-52, -43):  # 계단 위 파란 카펫
    k = int((-44 - dz) // 2)
    h = min(TERRACE_Y, k + 1)
    for dx in range(-2, 3):
        put(dx, h + 1, dz, "minecraft:blue_carpet")

# ================================================================ 6c) 지붕: 주 홀의 리브 볼트 돔 (최고 높이 y=28), 푸른 유리 칸과 바다 랜턴 천창
DOME_H = 13
RIBS = 16


def dome_y(r):
    return WALL_H + 1 + int(round(DOME_H * math.sqrt(max(0.0, 1 - (min(r, WALLR) / WALLR) ** 2))))


for dx in range(-int(WALLR), int(WALLR) + 1):
    for dz in range(-int(WALLR), int(WALLR) + 1):
        r = math.hypot(dx, dz)
        if r > WALLR:
            continue
        ang = math.atan2(dz, dx)
        top = dome_y(r)
        low = dome_y(min(WALLR, r + 1.0)) - 1  # 바깥 이웃 높이까지 채워 틈이 없게
        d = ((ang + math.pi / RIBS) % (2 * math.pi / RIBS)) - math.pi / RIBS
        on_rib = r * abs(math.sin(d)) <= 1.0
        on_ring = any(abs(r - rr) < 0.9 for rr in (12, 24, 36))
        for y in range(min(low, top), top + 1):
            if r < 4.2:
                name = "minecraft:light_blue_stained_glass"      # 가운데 천창
            elif 4.2 <= r < 5.2:
                name = LANT
            elif on_rib or on_ring:
                name = "minecraft:dark_prismarine" if on_ring else "minecraft:prismarine_bricks"
            elif r < 34 and hs(dx, dz, 41) < 78:
                name = "minecraft:light_blue_stained_glass" if hs(dx, dz, 42) < 80 else "minecraft:blue_stained_glass"
            else:
                name = pick(hs(dx, dz, y), WALL)
            put(dx, y, dz, name)
# 샹들리에: 두 고리에서 사슬로 매달린 바다 랜턴 (가운데 큰 것 하나)
for ring, n, chain in ((18, 16, 5), (30, 16, 4)):
    for k in range(n):
        ang = k * 2 * math.pi / n + math.pi / n
        x, z = at(ring, ang)
        t = dome_y(ring) - 1
        for y in range(t, t - chain, -1):
            put(x, y, z, "minecraft:iron_chain[axis=y,waterlogged=false]")
        put(x, t - chain, z, LANT)
        for ox, oz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            put(x + ox, t - chain, z + oz, "minecraft:prismarine_brick_stairs[facing=south,half=top,shape=straight,waterlogged=false]")
for y in range(dome_y(0) - 1, dome_y(0) - 9, -1):
    put(0, y, 0, "minecraft:iron_chain[axis=y,waterlogged=false]")
for ox in range(-2, 3):
    for oz in range(-2, 3):
        if abs(ox) + abs(oz) <= 3:
            put(ox, dome_y(0) - 9, oz, LANT if abs(ox) + abs(oz) <= 1 else "minecraft:prismarine_bricks")

# ================================================================ 6d) 북쪽 신전 지붕: 반원 돔(뒤)과 둥근 볼트(앞), 양옆 벽
AP_Z = APSE_C
for dx in range(-24, 25):
    for dz in range(-80, -43):
        bz = 21.0 if dz <= AP_Z else 10.0
        rho = math.hypot(dx / 21.0, (dz - AP_Z) / bz)
        if rho > 1.0:
            continue
        top = 31 + int(round(9 * math.sqrt(max(0.0, 1 - rho * rho))))
        low = 31 + int(round(9 * math.sqrt(max(0.0, 1 - min(1.0, rho + 0.06) ** 2)))) - 1
        d2 = (math.atan2(dz - AP_Z, dx) + math.pi / 12) % (math.pi / 6) - math.pi / 12
        rib = math.hypot(dx, dz - AP_Z) * abs(math.sin(d2)) <= 0.9 and rho > 0.12
        for y in range(min(low, top), top + 1):
            put(dx, y, dz, "minecraft:dark_prismarine" if rib else ("minecraft:light_blue_stained_glass" if hs(dx, dz, 61) < 50 and rho < 0.8 else pick(hs(dx, dz, y), WALL)))
for sx in (-1, 1):  # 단상 양옆 벽(앞부분)
    for dz in range(-54, -43):
        for y in range(5, 31):
            put(sx * 20, y, dz, pick(hs(sx * 20, dz, y + 2), WALL))
for k in range(5):  # 신전 천장 중앙 샹들리에
    ax, az = (-8 + k * 4), -58
    t = 38
    for y in range(t, t - 6, -1):
        put(ax, y, az, "minecraft:iron_chain[axis=y,waterlogged=false]")
    put(ax, t - 6, az, LANT)

# ================================================================ 7) 빛: 보이지 않는 빛 블록 (밤에도 전체가 보이게)
for dx in range(-int(WALLR), int(WALLR) + 1, 6):
    for dz in range(-int(WALLR), int(WALLR) + 1, 6):
        if math.hypot(dx, dz) <= WALLR:
            for y in (5, 12, 20):
                if not get(dx, y, dz):
                    put(dx, y, dz, "minecraft:light[level=7,waterlogged=false]")
for dx in range(-18, 19, 6):
    for dz in range(-72, -52, 6):
        for y in (12, 24):
            if not get(dx, y, dz):
                put(dx, y, dz, "minecraft:light[level=7,waterlogged=false]")

# ================================================================ 심해 팔레트: 어둡고 차가운 돌, 밖이 보이는 유리 없음
DARK = {
    "stone_bricks": "deepslate_bricks", "stone_brick_slab": "deepslate_brick_slab", "stone_brick_wall": "deepslate_brick_wall",
    "stone_brick_stairs": "deepslate_brick_stairs", "mossy_stone_bricks": "deepslate_tiles", "cracked_stone_bricks": "cracked_deepslate_bricks",
    "chiseled_stone_bricks": "chiseled_deepslate", "stone": "deepslate", "mossy_stone": "deepslate", "polished_andesite": "polished_deepslate",
    "diorite": "andesite", "gold_block": "waxed_oxidized_copper", "white_concrete": "light_blue_concrete", "yellow_concrete": "cyan_concrete",
    "yellow_wool": "cyan_wool", "green_wool": "green_terracotta", "lime_wool": "green_wool",
    "light_blue_stained_glass": "deepslate_tiles", "blue_stained_glass": "deepslate_tiles", "white_stained_glass": "deepslate_tiles",
    "fire_coral_block": "dead_fire_coral_block", "horn_coral_block": "dead_horn_coral_block",
    "prismarine_brick_slab": "dark_prismarine_slab", "prismarine_brick_stairs": "dark_prismarine_stairs",
}
KEEP_BRIGHT = {"prismarine_bricks": 4, "prismarine": 5}  # 일부만 청록 프리즈머린으로 남겨 포인트를 준다


def dark(x, y, z, name):
    base = name.split("[")[0].replace("minecraft:", "")
    state = name[len("minecraft:" + base):]
    if base in KEEP_BRIGHT:
        return name if (x * 7 + y * 13 + z * 17) % KEEP_BRIGHT[base] == 0 else "minecraft:dark_prismarine"
    if base in DARK:
        return "minecraft:" + DARK[base] + state
    return name


for k_, v_ in list(B.items()):
    B[k_] = dark(k_[0], k_[1], k_[2], v_)

# ================================================================ 내보내기
PAL = []
IDX = {}
blocks = []
for (x, y, z), name in B.items():
    if name not in IDX:
        IDX[name] = len(PAL)
        PAL.append(name)
    blocks.append([x, y, z, IDX[name]])
xs = [b[0] for b in blocks]
ys = [b[1] for b in blocks]
zs = [b[2] for b in blocks]
bounds = [min(xs) - 2, min(ys) - 2, min(zs) - 2, max(xs) + 2, max(ys) + 6, max(zs) + 2]
data = {
    "name": "심해의 군주 나르가스 전투장 (가라앉은 해신의 신전: 광장 + 물길 + 해신 석상)", "world": "woodhaven", "origin": ORIGIN,
    "clear": [bounds, [0, -24, 0, 160, 72, 160]],
    "palette": PAL, "blocks": blocks, "signs": [], "npcs": [], "bounds": bounds,
}
OUT.parent.mkdir(parents=True, exist_ok=True)
OUT.write_text(json.dumps(data, ensure_ascii=False), encoding="utf-8")
print(OUT, len(blocks), "blocks,", len(PAL), "palette, bounds", bounds, "max y", max(ys), "min y", min(ys))
