"""서리 거인 전투장 "서리 골렘의 얼음 던전" → structures/boss_sky_frost.json
게임에서: /wh build boss_sky_frost confirm   (공중이라 주변과 상관없이 짓는다. 위치는 아래 CENTER)

225x225 부지, 중심 (112, 112). 하늘에 떠 있는 거대한 빙하 덩어리 속의 던전 보스방 (고목의 수호자 방과 같은 크기·같은 구조).
 - 전투 필드: 반지름 40의 평평한 석영·눈 바닥 (미끄러운 얼음은 쓰지 않는다). 필드 위에는 아무것도 두지 않는다
 - 사이드(반지름 42~62): 바깥으로 갈수록 높아지는 계단식 석조·눈 회랑, 얼음 기둥 열, 들보, 화로
 - 바깥 벽(반지름 64~68): 푸른 얼음 벽, 벽감(영혼 화로), 룬 줄무늬
 - 천장: 가운데 높이 46의 얼음 돔. 얼음 갈비뼈, 늘어진 고드름, 사슬 영혼 등불, 별처럼 박힌 해등 불빛
 - 북쪽: 얼어붙은 서리 골렘의 거대한 석상
 - 남쪽: 얼음 대문과 눈꽃 문장
 - 밖에서 보면 아래가 뾰족한 눈 덮인 빙하 덩어리
섬 바닥(필드) 높이 = CENTER y. 전투가 시작되면 참여자는 가운데에서 남쪽 11칸에 도착하고, 보스는 가운데에서 동쪽 4칸에 나타난다.
"""
import json
import math
import random
import sys
from pathlib import Path

CENTER = (2766, 200, 518)
C = 112
ORIGIN = [CENTER[0] - C, CENTER[1], CENTER[2] - C]
S = 2 * C + 1
R_F = 40.0
R_T = 62.0
R_W = 68.0
R_I = 73.0
UNDER = 16

random.seed(55)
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


def hh(x, z):
    return (x * 73856093 ^ z * 19349663) % 100


HANG = "lantern[hanging=true,waterlogged=false]"
SOULH = "soul_lantern[hanging=true,waterlogged=false]"
CHAIN = "iron_chain[axis=y,waterlogged=false]"
FIRE = "soul_campfire[facing=north,lit=true,signal_fire=false,waterlogged=false]"
SLAB = "stone_brick_slab[type=bottom,waterlogged=false]"
TSLAB = "stone_brick_slab[type=top,waterlogged=false]"
SNOW1 = "snow[layers=1]"
SNOW2 = "snow[layers=2]"
LIGHT = "sea_lantern"


def wall_block(x, y, z):
    r = hh(x * 7 + y * 3, z * 11 + y)
    return ("blue_ice" if r < 25 else "packed_ice" if r < 55 else "stone_bricks" if r < 68 else "cracked_stone_bricks" if r < 78
            else "snow_block" if r < 90 else "deepslate_bricks")


def floor_block(x, z, r):
    h = hh(x * 3 + 1, z * 5 + 2)
    if r < 5:
        return "chiseled_quartz_block" if int(r) % 2 == 0 else "smooth_quartz"
    if 9 <= r < 10 or 19 <= r < 20.2 or 29 <= r < 30.2 or 37 <= r < 38.2:
        return "chiseled_quartz_block" if hh(x, z) < 40 else "quartz_bricks"
    return ("quartz_bricks" if h < 32 else "polished_diorite" if h < 55 else "snow_block" if h < 75 else "stone_bricks" if h < 90
            else "cracked_stone_bricks")


def ceil_y(r):
    return 30 + int(16 * math.sqrt(max(0.0, 1 - (min(r, R_W) / R_W) ** 2)))


def H(dx, dz):
    r = math.hypot(dx, dz)
    if r <= R_F + 1.6:
        return 0
    u = min(1.0, (r - (R_F + 1.6)) / (R_T - 3 - (R_F + 1.6)))
    base = 1 + 10.5 * u ** 1.05
    ang = math.atan2(dz, dx)
    wob = (1.0 * math.sin(ang * 7 + r * 0.13) + 0.7 * math.sin(ang * 3 - 1.0)) * min(1.0, u * 2) * (1 - u * 0.6)
    h = base + wob
    if abs(dx) <= 8 and dz > 0:
        h = min(h, 1 + u * 7)
    return max(1, int(round(h)))


def top_y(x, z):
    return H(x - C, z - C)


def depth_at(x, z, r):
    return 2 + int(UNDER * max(0.0, 1 - r / R_I) ** 0.85) + (hh(x + 3, z + 9) % 3)


def gallery_block(x, y, z, r, top):
    k = hh(x * 3 + y, z * 5 + 2)
    if top:                                   # 걷는 면은 미끄럽지 않은 돌·눈·석영
        return "quartz_bricks" if k < 28 else "snow_block" if k < 58 else "stone_bricks" if k < 80 else "polished_diorite" if k < 92 else "cracked_stone_bricks"
    return wall_block(x, y, z)


# ============================================================ 필드 바닥 + 회랑 + 아래 빙하 덩어리
for x in range(S):
    for z in range(S):
        dx, dz = x - C, z - C
        r = math.hypot(dx, dz)
        if r > R_I:
            continue
        if r <= R_F + 1.6:
            put(x, 0, z, floor_block(x, z, r))
        else:
            h = H(dx, dz)
            put(x, 0, z, "stone_bricks")
            for y in range(1, h + 1):
                put(x, y, z, gallery_block(x, y, z, r, y == h))
        depth = depth_at(x, z, r)
        for y in range(1, depth + 1):
            g = hh(x * 5 + y, z * 3)
            if y <= 2:
                put(x, -y, z, "packed_ice" if g < 60 else "stone_bricks")
            else:
                put(x, -y, z, "packed_ice" if g < 40 else "blue_ice" if g < 62 else "stone" if g < 80 else "snow_block")

for _ in range(34):                                                       # 아래 고드름 덩어리 (가볍게)
    a = random.random() * math.tau
    rr = random.uniform(8, R_I * 0.85)
    sx, sz = round(C + rr * math.cos(a)), round(C + rr * math.sin(a))
    base = depth_at(sx, sz, math.hypot(sx - C, sz - C))
    length = random.randint(5, 14)
    width = random.uniform(1.6, 3.0)
    for k in range(length):
        rad = width * (1 - k / length)
        y = -(base + k)
        for dx in range(-3, 4):
            for dz in range(-3, 4):
                if dx * dx + dz * dz <= max(0.4, rad) ** 2 and free(sx + dx, y, sz + dz):
                    put(sx + dx, y, sz + dz, "blue_ice" if hh(sx + dx, sz + dz + y) < 50 else "packed_ice")
    if random.random() < 0.35:
        put(sx, -(base + length), sz, LIGHT)

# 필드 룬 불빛 (해등) + 문양
for ring_r, n, off in ((20.6, 12, 0), (29.6, 16, 5), (37.6, 24, 0)):
    for i in range(n):
        a = math.radians(i * 360 / n + off)
        put(round(C + ring_r * math.cos(a)), 0, round(C + ring_r * math.sin(a)), LIGHT)
for k in range(8):
    a = math.radians(k * 45)
    for step in range(1, 5):
        put(round(C + step * math.cos(a)), 0, round(C + step * math.sin(a)), "chiseled_quartz_block" if k % 2 else "smooth_quartz")
put(C, 0, C, LIGHT)

for x in range(S):                                                         # 필드 둘레 낮은 담
    for z in range(S):
        r = math.hypot(x - C, z - C)
        if R_F + 0.1 <= r < R_F + 1.6:
            for y in range(1, 4):
                put(x, y, z, wall_block(x, y, z))
            put(x, 4, z, SLAB)

# ============================================================ 돔 천장과 바깥 벽
for x in range(S):
    for z in range(S):
        dx, dz = x - C, z - C
        r = math.hypot(dx, dz)
        if r > R_I:
            continue
        if r < R_W:
            lo = ceil_y(r) + 1
            hi = ceil_y(max(0.0, r - 2.5)) + 3
            for y in range(lo, hi + 1):
                put(x, y, z, wall_block(x, y, z))
        else:
            top = ceil_y(R_W) + 3 - int((r - R_W) * 1.4)
            for y in range(1, top + 1):
                if free(x, y, z):
                    put(x, y, z, wall_block(x, y, z))
        ty = ceil_y(r) + 4 if r < R_W else ceil_y(R_W) + 3 - int((r - R_W) * 1.4)
        if (x, ty, z) in blocks and hh(x, z) < 55:
            put(x, ty, z, "snow_block")

for x in range(S):                                                         # 벽 안쪽 면 장식: 석영 띠와 불빛 틈
    for z in range(S):
        dx, dz = x - C, z - C
        r = math.hypot(dx, dz)
        if R_W - 0.7 <= r < R_W:
            ledge = H(dx, dz)
            put(x, ledge + 5, z, "chiseled_quartz_block")
            put(x, ledge + 6, z, "chiseled_quartz_block")
            put(x, ledge + 15, z, "chiseled_quartz_block")
            deg = math.degrees(math.atan2(dz, dx)) % 360
            if int(deg * 2) % 15 == 0:
                for y in range(ledge + 8, ledge + 14):
                    put(x, y, z, LIGHT)

for i in range(16):                                                        # 벽감 15개 (영혼 화로)
    deg = i * 22.5 + 11.25
    if abs(((deg - 90) + 180) % 360 - 180) < 16:
        continue
    a = math.radians(deg)
    ncx, ncz = C + (R_W + 1.5) * math.cos(a), C + (R_W + 1.5) * math.sin(a)
    ledge = top_y(round(C + (R_W - 1) * math.cos(a)), round(C + (R_W - 1) * math.sin(a)))
    for dx in range(-4, 5):
        for dz in range(-4, 5):
            x, z = round(ncx) + dx, round(ncz) + dz
            if math.hypot(x - ncx, z - ncz) <= 2.6 and math.hypot(x - C, z - C) >= R_W - 0.5:
                for y in range(ledge + 1, ledge + 10):
                    blocks.pop((x, y, z), None)
    bx, bz = round(C + (R_W + 2.4) * math.cos(a)), round(C + (R_W + 2.4) * math.sin(a))
    put(bx, ledge + 1, bz, FIRE)
    put(bx, ledge + 2, bz, "polished_andesite")
    put(bx, ledge + 8, bz, LIGHT)

# ============================================================ 얼음 기둥 열 (반지름 44.5, 돔까지) + 들보
pillars = []
for i in range(20):
    deg = i * 18 + 9
    if abs(((deg - 90) + 180) % 360 - 180) < 14:
        pillars.append(None)
        continue
    a = math.radians(deg)
    px, pz = round(C + 44.5 * math.cos(a)), round(C + 44.5 * math.sin(a))
    by = max(top_y(px + ox, pz + oz) for ox in (-1, 0, 1) for oz in (-1, 0, 1))
    top = ceil_y(44.5) - 1
    pillars.append((px, pz, by, top))
    for ox in (-2, -1, 0, 1, 2):
        for oz in (-2, -1, 0, 1, 2):
            if abs(ox) == 2 and abs(oz) == 2:
                continue
            ring_cell = max(abs(ox), abs(oz)) == 2
            for y in range(top_y(px + ox, pz + oz) + 1, top + 1):
                if ring_cell and y > by + 26:
                    continue
                put(px + ox, y, pz + oz, "blue_ice" if (ring_cell or hh(px + ox, y) < 50) else "packed_ice")
    for y in range(by + 4, top - 2, 7):
        for ox in (-1, 0, 1):
            put(px + ox, y, pz + 2, "chiseled_quartz_block")
            put(px + ox, y, pz - 2, "chiseled_quartz_block")
        put(px, y + 1, pz + 2, LIGHT)
        put(px, y + 1, pz - 2, LIGHT)
    put(px, by + 1, pz - 3 if hh(px, pz) < 50 else pz + 3, FIRE)
for i, p in enumerate(pillars):
    q = pillars[(i + 1) % len(pillars)]
    if not p or not q:
        continue
    n = int(max(abs(q[0] - p[0]), abs(q[1] - p[1])))
    ly = min(p[2], q[2]) + 16
    for s in range(1, n):
        t = s / n
        x, z = round(p[0] + (q[0] - p[0]) * t), round(p[1] + (q[1] - p[1]) * t)
        for y in (ly, ly + 1):
            put(x, y, z, "stone_bricks" if y == ly else "packed_ice")
        put(x, ly + 2, z, TSLAB if s % 2 else SLAB)
        if s % 3 == 0:
            for k in range(1, 5):
                put(x, ly - k, z, CHAIN)
            put(x, ly - 5, z, SOULH)
        elif s % 2 == 0:
            for k in range(1, 2 + s % 4):                                  # 들보에서 늘어진 짧은 고드름
                put(x, ly - k, z, "packed_ice" if k < 2 else "blue_ice")
        if hh(x, z) < 20:
            put(x, ly - 1, z, "cobweb")

# ============================================================ 돔 천장: 얼음 갈비뼈, 고드름, 사슬 영혼 등불, 별빛
for k in range(12):
    ang = math.radians(k * 30 + 15)
    r = R_W - 1.0
    while r > 7:
        x, z = round(C + r * math.cos(ang)), round(C + r * math.sin(ang))
        y = ceil_y(r)
        for ox in (0, 1):
            for oz in (0, 1):
                put(x + ox, y, z + oz, "blue_ice" if hh(x, z) < 70 else "packed_ice")
        if int(r) % 9 == 0:
            for dy in range(1, 4 + k % 3):
                put(x, y - dy, z, "blue_ice")
        r -= 0.7
cy0 = ceil_y(0)                                                            # 돔 한가운데 큰 얼음 결정 덩어리
for dx in range(-4, 5):
    for dz in range(-4, 5):
        for dy in range(0, 6):
            if dx * dx + dz * dz + (dy * 1.5) ** 2 <= 20 and hh(dx + 30, dz + dy) < 88:
                put(C + dx, cy0 - dy, C + dz, "blue_ice" if hh(dx, dz + dy) < 60 else LIGHT)
for ang in range(0, 360, 60):
    a = math.radians(ang)
    for rr in (9, 16, 23):
        x, z = round(C + rr * math.cos(a)), round(C + rr * math.sin(a))
        cy = ceil_y(rr)
        for dy in range(1, 11 + rr // 4):
            put(x, cy - dy, z, CHAIN)
        put(x, cy - 11 - rr // 4, z, SOULH)
for _ in range(46):                                                        # 돔에서 늘어진 큰 고드름
    a = random.random() * math.tau
    rr = random.uniform(12, 60)
    x, z = round(C + rr * math.cos(a)), round(C + rr * math.sin(a))
    cy = ceil_y(rr)
    length = random.randint(7, 20)
    for dy in range(1, length):
        w = 1 if dy < length * 0.55 else 0
        for ox in range(0, 1 + w):
            for oz in range(0, 1 + w):
                put(x + ox, cy - dy, z + oz, "packed_ice" if dy < length * 0.4 else "blue_ice")
    put(x, cy - length, z, LIGHT if random.random() < 0.3 else "blue_ice")
for _ in range(260):                                                       # 별처럼 박힌 불빛
    a = random.random() * math.tau
    rr = random.uniform(2, R_W - 3)
    x, z = round(C + rr * math.cos(a)), round(C + rr * math.sin(a))
    put(x, ceil_y(rr), z, LIGHT)
for _ in range(100):                                                       # 얼어붙은 거미줄
    a = random.random() * math.tau
    rr = random.uniform(10, R_W - 2)
    x, z = round(C + rr * math.cos(a)), round(C + rr * math.sin(a))
    y = ceil_y(rr) - 1
    if free(x, y, z):
        put(x, y, z, "cobweb")

# ============================================================ 북쪽: 얼어붙은 서리 골램 석상
sx0, sz0 = C, C - 52
TH = top_y(sx0, sz0)
def box(x0, y0, z0, x1, y1, z1, fn):
    for x in range(x0, x1 + 1):
        for y in range(y0, y1 + 1):
            for z in range(z0, z1 + 1):
                put(x, y, z, fn(x, y, z))


def ice_fn(x, y, z):
    k = hh(x * 3 + y, z * 5)
    return "blue_ice" if k < 25 else "packed_ice" if k < 65 else "stone_bricks" if k < 85 else "snow_block"


base = TH + 1
box(sx0 - 9, base - 1, sz0 - 6, sx0 + 9, base, sz0 + 6, lambda x, y, z: "stone_bricks" if y == base - 1 else "polished_andesite")   # 받침
box(sx0 - 7, base + 1, sz0 - 3, sx0 - 2, base + 9, sz0 + 3, ice_fn)       # 왼다리
box(sx0 + 2, base + 1, sz0 - 3, sx0 + 7, base + 9, sz0 + 3, ice_fn)       # 오른다리
box(sx0 - 8, base + 10, sz0 - 4, sx0 + 8, base + 21, sz0 + 4, ice_fn)     # 몸통
box(sx0 - 13, base + 12, sz0 - 3, sx0 - 9, base + 22, sz0 + 3, ice_fn)    # 왼팔
box(sx0 + 9, base + 12, sz0 - 3, sx0 + 13, base + 22, sz0 + 3, ice_fn)    # 오른팔
box(sx0 - 15, base + 23, sz0 - 4, sx0 - 8, base + 26, sz0 + 4, ice_fn)    # 어깨
box(sx0 + 8, base + 23, sz0 - 4, sx0 + 15, base + 26, sz0 + 4, ice_fn)
box(sx0 - 4, base + 22, sz0 - 3, sx0 + 4, base + 29, sz0 + 3, ice_fn)     # 머리
for ex in (-2, 2):                                                          # 눈 (해등)
    put(sx0 + ex, base + 26, sz0 + 4, LIGHT)
    put(sx0 + ex, base + 25, sz0 + 4, LIGHT)
for y in range(base + 12, base + 20):                                       # 가슴 룬
    put(sx0, y, sz0 + 5, LIGHT if y % 2 == 0 else "blue_ice")
for dx in range(-3, 4):
    put(sx0 + dx, base + 15, sz0 + 5, LIGHT if abs(dx) != 1 else "blue_ice")
for dx in range(-8, 9):                                                     # 어깨 위 눈
    for dz in range(-4, 5):
        if free(sx0 + dx, base + 22, sz0 + dz):
            put(sx0 + dx, base + 22, sz0 + dz, "snow_block")
put(sx0 - 11, base + 11, sz0 + 4, "packed_ice")
box(sx0 - 14, base, sz0 - 3, sx0 - 8, base, sz0 + 3, lambda x, y, z: "stone_bricks")
for dx in (-12, 12):                                                        # 손 앞 영혼 화로
    put(sx0 + dx, base + 1, sz0 + 6, FIRE)

# ============================================================ 남쪽: 얼음 대문 + 눈꽃 문장
gz = C + int(R_W) - 1
ledge_s = top_y(C, gz)
for dx in range(-9, 10):
    for dz in range(0, 4):
        for y in range(ledge_s + 1, ledge_s + 17):
            blocks.pop((C + dx, y, gz + dz), None)
for dx in range(-8, 9):
    for y in range(ledge_s + 1, ledge_s + 17):
        inner = abs(dx) <= 6 and y <= ledge_s + 7 + int(math.sqrt(max(0, 36 - dx * dx)))
        outer = abs(dx) <= 8 and y <= ledge_s + 7 + int(math.sqrt(max(0, 64 - dx * dx)))
        if outer and not inner:
            put(C + dx, y, gz, "blue_ice" if (dx + y) % 5 else "chiseled_quartz_block")
            put(C + dx, y, gz - 1, "packed_ice")
        elif inner:
            frame = abs(dx) >= 5 or y == ledge_s + 1 or y >= ledge_s + 7 + int(math.sqrt(max(0, 36 - dx * dx)))
            put(C + dx, y, gz + 1, "blue_ice" if frame else "packed_ice")
for y, blk in ((ledge_s + 3, LIGHT), (ledge_s + 5, "blue_ice"), (ledge_s + 7, LIGHT), (ledge_s + 9, "blue_ice")):
    for dx in (-3, 0, 3):
        put(C + dx, y, gz + 1, blk)
for dx in (-7, 7):
    put(C + dx, ledge_s + 1, gz - 2, FIRE)
FLAKE = ["X..X..X", ".X.X.X.", "..XXX..", "XXXCXXX", "..XXX..", ".X.X.X.", "X..X..X"]
EY = ledge_s + 16
for ex in range(-5, 6):
    for ey in range(-1, 9):
        put(C + ex, EY + ey, gz - 1, "polished_deepslate" if not (abs(ex) == 5 or ey in (-1, 8)) else "quartz_bricks")
for ey, row in enumerate(FLAKE):
    for ex, ch in enumerate(row):
        if ch != ".":
            put(C + ex - 3, EY + (6 - ey) + 1, gz - 2, LIGHT if ch == "C" else "blue_ice")

# ============================================================ 회랑 화로, 눈, 거미줄
for deg in range(0, 360, 10):
    if abs(((deg - 90) + 180) % 360 - 180) < 10:
        continue
    a = math.radians(deg)
    for rr, kind in ((52.0, 0), (58.0, 1)):
        if abs(rr - 52) < 1 and abs(((deg - 270) + 180) % 360 - 180) < 30:
            continue
        x, z = round(C + rr * math.cos(a)), round(C + rr * math.sin(a))
        y0 = top_y(x, z)
        if free(x, y0 + 1, z) and hh(x, z) < 55:
            if kind == 0:
                put(x, y0 + 1, z, "polished_andesite")
                put(x, y0 + 2, z, FIRE)
            elif deg % 20 == 0:
                put(x, y0 + 1, z, "packed_ice")
                put(x, y0 + 2, z, "blue_ice")
for x in range(S):
    for z in range(S):
        r = math.hypot(x - C, z - C)
        if R_F + 2 < r < R_W - 1:
            y0 = top_y(x, z)
            if free(x, y0 + 1, z):
                k = hh(x * 17 + 3, z * 29 + 5)
                if k < 12:
                    put(x, y0 + 1, z, SNOW2 if k < 5 else SNOW1)
                elif k < 14:
                    put(x, y0 + 1, z, "cobweb")

out = {
    "name": "서리 거인 전투장 (서리 골렘의 얼음 던전)",
    "world": "woodhaven",
    "origin": ORIGIN,
    "clear": [[C - 76, -50, C - 76, C + 76, 96, C + 76]],
    "palette": palette,
    "blocks": [[x, y, z, i] for (x, y, z), i in sorted(blocks.items(), key=lambda t: (t[0][1], t[0][0], t[0][2]))],
    "signs": [],
    "npcs": [],
    "bounds": [C - 76, -50, C - 76, C + 76, 96, C + 76],
}
json_out = json.dumps(out, ensure_ascii=False)
target = sys.argv[1] if len(sys.argv) > 1 else "test"
servers = ["WoodhavenTestServer"] + (["WoodhavenServer"] if target == "live" else [])
for server in servers:
    d = Path(r"C:\Users\junmi") / server / "plugins" / "WoodhavenCore" / "structures"
    d.mkdir(parents=True, exist_ok=True)
    (d / "boss_sky_frost.json").write_text(json_out, encoding="utf-8")
print("blocks", len(blocks), "origin", ORIGIN, "center", list(CENTER), "-> ", servers)
