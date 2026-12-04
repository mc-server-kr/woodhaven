"""고목의 수호자 전투장 "뿌리의 던전" v5 → structures/boss_sky_root.json
게임에서: /wh build boss_sky_root confirm   (공중이라 주변과 상관없이 짓는다. 위치는 아래 CENTER)

225x225 부지, 중심 (112, 112). 하늘에 떠 있는 거대한 바위 덩어리 속에 지은 던전 보스방.
 - 전투 필드: 반지름 40의 평평한 어두운 돌 바닥. 필드 위에는 아무것도 두지 않는다 (문양 바닥 + 룬 불빛만)
 - 사이드(반지름 42~62): 바깥으로 갈수록 높아지는 계단식 석조 회랑(원형 극장). 굵은 기둥 열, 들보, 화로, 틈새의 거미줄
 - 바깥 벽(반지름 64~68): 높은 던전 벽, 벽감(화로 + 불빛), 룬 줄무늬와 불빛 틈
 - 천장: 가운데 높이 60의 둥근 돔. 뿌리 갈비뼈가 돔을 따라 한가운데로 모이고, 돔에서 뿌리와 사슬 등불이 늘어짐. 별처럼 박힌 불빛
 - 북쪽: 돔을 뚫고 솟은 수호자의 거대한 고목 밑동(속이 빈 아치)
 - 남쪽: 계단 길 끝의 봉인된 대문(크라잉 옵시디언 문틀 + 룬) 위에 나무 문장
 - 밖에서 보면 아래가 뾰족한 거대한 바위 덩어리(떠 있는 던전)
섬 바닥(필드) 높이 = CENTER y. 전투가 시작되면 참여자는 가운데에서 남쪽 11칸에 도착하고, 보스는 가운데에서 동쪽 4칸에 나타난다.
"""
import json
import math
import random
import sys
from pathlib import Path

CENTER = (2466, 200, 518)
C = 112
ORIGIN = [CENTER[0] - C, CENTER[1], CENTER[2] - C]
S = 2 * C + 1
R_F = 40.0        # 전투 필드 반지름 (config radius)
R_T = 62.0        # 회랑(사이드) 바깥 끝
R_W = 68.0        # 던전 바깥 벽 안쪽 반지름 (config protect 70)
R_I = 73.0        # 바위 덩어리 바깥 반지름
UNDER = 16

random.seed(33)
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


LANTERN = "lantern[hanging=false,waterlogged=false]"
HANG = "lantern[hanging=true,waterlogged=false]"
SOULH = "soul_lantern[hanging=true,waterlogged=false]"
SOUL = "soul_lantern[hanging=false,waterlogged=false]"
CHAIN = "iron_chain[axis=y,waterlogged=false]"
FIRE = "soul_campfire[facing=north,lit=true,signal_fire=false,waterlogged=false]"
WOOD = "dark_oak_wood[axis=y]"
LOG = "dark_oak_log[axis=y]"
SLAB = "mossy_stone_brick_slab[type=bottom,waterlogged=false]"
TSLAB = "stone_brick_slab[type=top,waterlogged=false]"
ROOTS = "mangrove_roots[waterlogged=false]"
MROOTS = "muddy_mangrove_roots[axis=y]"
HROOT = "hanging_roots[waterlogged=false]"
FROG = "verdant_froglight[axis=y]"


def wall_block(x, y, z):
    r = hh(x * 7 + y * 3, z * 11 + y)
    return ("stone_bricks" if r < 40 else "mossy_stone_bricks" if r < 56 else "cracked_stone_bricks" if r < 70
            else "deepslate_bricks" if r < 90 else "cracked_deepslate_bricks")


def floor_block(x, z, r):
    h = hh(x * 3 + 1, z * 5 + 2)
    if r < 5:
        return "chiseled_deepslate" if int(r) % 2 == 0 else "polished_deepslate"
    if 9 <= r < 10 or 19 <= r < 20.2 or 29 <= r < 30.2 or 37 <= r < 38.2:
        return "chiseled_stone_bricks" if hh(x, z) < 40 else "mossy_stone_bricks"
    return ("deepslate_tiles" if h < 40 else "polished_deepslate" if h < 62 else "cracked_deepslate_tiles" if h < 78
            else "stone_bricks" if h < 90 else "moss_block")


def ceil_y(r):
    """둥근 돔: 가운데 46, 바깥 벽 근처 30"""
    return 30 + int(16 * math.sqrt(max(0.0, 1 - (min(r, R_W) / R_W) ** 2)))


def H(dx, dz):
    """회랑(사이드) 높이: 필드 0 → 바깥으로 계단식으로 최대 약 12, 끝 단은 평평한 통로"""
    r = math.hypot(dx, dz)
    if r <= R_F + 1.6:
        return 0
    u = min(1.0, (r - (R_F + 1.6)) / (R_T - 3 - (R_F + 1.6)))
    base = 1 + 10.5 * u ** 1.05
    ang = math.atan2(dz, dx)
    wob = (1.0 * math.sin(ang * 7 + r * 0.13) + 0.7 * math.sin(ang * 3 - 1.0)) * min(1.0, u * 2) * (1 - u * 0.6)
    h = base + wob
    if abs(dx) <= 8 and dz > 0:                       # 남쪽 대문으로 이어지는 길
        h = min(h, 1 + u * 7)
    return max(1, int(round(h)))


def top_y(x, z):
    return H(x - C, z - C)


def depth_at(x, z, r):
    return 2 + int(UNDER * max(0.0, 1 - r / R_I) ** 0.85) + (hh(x + 3, z + 9) % 3)


def gallery_block(x, y, z, r, top):
    k = hh(x * 3 + y, z * 5 + 2)
    if top:
        ring = int(r) // 3
        if ring % 4 == 0:
            return "polished_deepslate" if k < 50 else "deepslate_tiles"
        return "stone_bricks" if k < 45 else "mossy_stone_bricks" if k < 70 else "cracked_stone_bricks" if k < 85 else "moss_block"
    return wall_block(x, y, z)


# ============================================================ 필드 바닥 + 회랑 + 바위 덩어리 아래쪽
for x in range(S):
    for z in range(S):
        dx, dz = x - C, z - C
        r = math.hypot(dx, dz)
        if r > R_I:
            continue
        if r <= R_F + 1.6:
            put(x, 0, z, floor_block(x, z, r))
        else:
            h = H(dx, dz) if r < R_W else H(dx, dz)
            put(x, 0, z, "deepslate_bricks")
            for y in range(1, h + 1):
                put(x, y, z, gallery_block(x, y, z, r, y == h))
        depth = depth_at(x, z, r)
        for y in range(1, depth + 1):
            if y <= 2:
                put(x, -y, z, "deepslate_bricks" if hh(x, z + y) < 60 else "cracked_deepslate_bricks")
            else:
                g = hh(x * 5 + y, z * 3)
                put(x, -y, z, "stone" if g < 45 else "deepslate" if g < 72 else "andesite" if g < 82 else "tuff")
        if r > 16 and hh(x * 7, z * 13) < 4:
            for k in range(random.randint(1, 5)):
                put(x, -(depth + 1 + k), z, ROOTS if k % 3 else HROOT)

for _ in range(30):                                                       # 아래 종유석 (가볍게)
    a = random.random() * math.tau
    rr = random.uniform(8, R_I * 0.85)
    sx, sz = round(C + rr * math.cos(a)), round(C + rr * math.sin(a))
    base = depth_at(sx, sz, math.hypot(sx - C, sz - C))
    length = random.randint(4, 12)
    width = random.uniform(1.6, 3.0)
    for k in range(length):
        rad = width * (1 - k / length)
        y = -(base + k)
        for dx in range(-3, 4):
            for dz in range(-3, 4):
                if dx * dx + dz * dz <= max(0.4, rad) ** 2 and free(sx + dx, y, sz + dz):
                    put(sx + dx, y, sz + dz, "deepslate" if hh(sx + dx, sz + dz + y) < 55 else "stone")
    if random.random() < 0.4:
        put(sx, -(base + length), sz, "shroomlight")

# 필드 룬 불빛 (바닥에 박힌 불빛 + 영혼 등불)
for ring_r, n, off in ((20.6, 12, 0), (29.6, 16, 5), (37.6, 24, 0)):
    for i in range(n):
        a = math.radians(i * 360 / n + off)
        put(round(C + ring_r * math.cos(a)), 0, round(C + ring_r * math.sin(a)), FROG if i % 2 else "sea_lantern")
for k in range(8):
    a = math.radians(k * 45)
    for step in range(1, 5):
        put(round(C + step * math.cos(a)), 0, round(C + step * math.sin(a)), "chiseled_deepslate" if k % 2 else "polished_deepslate")
put(C, 0, C, FROG)

# 필드 둘레 낮은 돌담 (높이 3 + 판돌)
for x in range(S):
    for z in range(S):
        r = math.hypot(x - C, z - C)
        if R_F + 0.1 <= r < R_F + 1.6:
            for y in range(1, 4):
                put(x, y, z, wall_block(x, y, z))
            put(x, 4, z, SLAB)

# ============================================================ 둥근 돔 천장과 바깥 벽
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
                put(x, y, z, wall_block(x, y, z) if hh(x, z + y) < 80 else "mossy_cobblestone")
        else:
            top = ceil_y(R_W) + 3 - int((r - R_W) * 1.4)
            for y in range(1, top + 1):
                if free(x, y, z):
                    put(x, y, z, wall_block(x, y, z))
        # 맨 위쪽 바깥 표면: 이끼
        if r <= R_I:
            ty = ceil_y(r) + 4 if r < R_W else ceil_y(R_W) + 3 - int((r - R_W) * 1.4)
            if (x, ty, z) in blocks and hh(x, z) < 45:
                put(x, ty, z, "moss_block")

# ---- 바깥 벽 안쪽 면 장식: 가로 띠와 불빛 틈
for x in range(S):
    for z in range(S):
        dx, dz = x - C, z - C
        r = math.hypot(dx, dz)
        if R_W - 0.7 <= r < R_W:
            ledge = H(dx, dz)
            put(x, ledge + 5, z, "chiseled_deepslate")
            put(x, ledge + 6, z, "chiseled_deepslate")
            put(x, ledge + 15, z, "chiseled_deepslate")
            deg = math.degrees(math.atan2(dz, dx)) % 360
            if int(deg * 2) % 15 == 0:
                for y in range(ledge + 8, ledge + 14):
                    put(x, y, z, FROG)

# ---- 벽감 16개 (화로 + 불빛): 바깥 벽 안쪽에 파 넣는다
for i in range(16):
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
    put(bx, ledge + 2, bz, "polished_deepslate")
    put(bx, ledge + 8, bz, FROG)

# ============================================================ 굵은 기둥 열 (반지름 44, 돔까지 닿는다) + 회랑 들보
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
                put(px + ox, y, pz + oz, wall_block(px + ox, y, pz + oz))
    for y in range(by + 4, top - 2, 7):                                    # 기둥 띠와 불빛
        for ox in (-1, 0, 1):
            put(px + ox, y, pz + 2, "chiseled_deepslate")
            put(px + ox, y, pz - 2, "chiseled_deepslate")
        put(px, y + 1, pz + 2, FROG)
        put(px, y + 1, pz - 2, FROG)
    put(px, by + 1, pz - 3 if hh(px, pz) < 50 else pz + 3, FIRE)
for i, p in enumerate(pillars):                                            # 이웃 기둥 사이 들보 (높이 by+16)
    q = pillars[(i + 1) % len(pillars)]
    if not p or not q:
        continue
    n = int(max(abs(q[0] - p[0]), abs(q[1] - p[1])))
    ly = min(p[2], q[2]) + 16
    for s in range(1, n):
        t = s / n
        x, z = round(p[0] + (q[0] - p[0]) * t), round(p[1] + (q[1] - p[1]) * t)
        for y in (ly, ly + 1):
            put(x, y, z, wall_block(x, y, z))
        put(x, ly + 2, z, TSLAB if s % 2 else SLAB)
        if s % 3 == 0:
            for k in range(1, 5):
                put(x, ly - k, z, CHAIN)
            put(x, ly - 5, z, SOULH)
        elif s % 2 == 0:
            put(x, ly - 1, z, HROOT)
        if hh(x, z) < 20:
            put(x, ly - 1, z, "cobweb")

# ============================================================ 돔 천장: 뿌리 갈비뼈, 늘어진 뿌리, 사슬 등불, 별 불빛
for k in range(12):
    ang = math.radians(k * 30 + 15)
    r = R_W - 1.0
    while r > 7:
        x, z = round(C + r * math.cos(ang)), round(C + r * math.sin(ang))
        y = ceil_y(r)
        for ox in (0, 1):
            for oz in (0, 1):
                put(x + ox, y, z + oz, WOOD if hh(x, z) < 75 else MROOTS)
        if int(r) % 9 == 0:
            for dy in range(1, 4 + k % 3):
                put(x, y - dy, z, HROOT)
        r -= 0.7
cy0 = ceil_y(0)                                                           # 돔 한가운데 큰 뿌리 덩어리와 불빛
for dx in range(-4, 5):
    for dz in range(-4, 5):
        for dy in range(0, 5):
            if dx * dx + dz * dz + (dy * 1.5) ** 2 <= 20 and hh(dx + 30, dz + dy) < 85:
                put(C + dx, cy0 - dy, C + dz, WOOD if hh(dx, dz + dy) < 70 else "shroomlight")
for ang in range(0, 360, 60):
    a = math.radians(ang)
    for rr in (9, 16, 23):
        x, z = round(C + rr * math.cos(a)), round(C + rr * math.sin(a))
        cy = ceil_y(rr)
        for dy in range(1, 11 + rr // 4):
            put(x, cy - dy, z, CHAIN)
        put(x, cy - 11 - rr // 4, z, SOULH)
for _ in range(34):                                                       # 돔에서 늘어진 뿌리 기둥
    a = random.random() * math.tau
    rr = random.uniform(12, 60)
    x, z = round(C + rr * math.cos(a)), round(C + rr * math.sin(a))
    cy = ceil_y(rr)
    length = random.randint(7, 20)
    for dy in range(1, length):
        put(x, cy - dy, z, LOG if dy < length - 2 else HROOT)
        if dy < length // 2 and hh(x + dy, z) < 60:
            put(x + 1, cy - dy, z, MROOTS)
    put(x, cy - length, z, "shroomlight")
for _ in range(260):                                                      # 별처럼 박힌 불빛
    a = random.random() * math.tau
    rr = random.uniform(2, R_W - 3)
    x, z = round(C + rr * math.cos(a)), round(C + rr * math.sin(a))
    put(x, ceil_y(rr), z, FROG)
for _ in range(120):                                                      # 거미줄
    a = random.random() * math.tau
    rr = random.uniform(10, R_W - 2)
    x, z = round(C + rr * math.cos(a)), round(C + rr * math.sin(a))
    y = ceil_y(rr) - 1
    if free(x, y, z):
        put(x, y, z, "cobweb")

# ============================================================ 북쪽: 돔을 뚫고 솟은 수호자의 고목 밑동
tx, tz = C, C - 56
TH = top_y(tx, tz)
for dx in range(-9, 10):
    for dz in range(-9, 10):
        rr = math.hypot(dx, dz)
        if rr > 8.0:
            continue
        top_ = ceil_y(math.hypot(tx + dx - C, tz + dz - C)) + 9
        for y in range(1, top_ + 1):
            width_here = 8.0 - 2.4 * (y / top_)
            if rr <= width_here:
                put(tx + dx, y, tz + dz, WOOD if rr > 4.2 else LOG)
        if rr < 3.4:
            for y in range(TH + 1, TH + 13):
                blocks.pop((tx + dx, y, tz + dz), None)
                put(tx + dx, y, tz + dz, "air")
for dx in range(-2, 3):
    for y in range(TH + 1, TH + 9 - abs(dx)):
        for dz in range(3, 10):
            blocks.pop((tx + dx, y, tz + dz), None)
            put(tx + dx, y, tz + dz, "air")
put(tx, TH + 10, tz, SOULH)
for ox in (-3, 3):
    put(tx + ox, TH + 1, tz + 3, "shroomlight")
for ang in range(30, 151, 20):                                            # 비탈을 타고 흘러내리는 굵은 뿌리
    a = math.radians(ang)
    for step in range(8, 26):
        rx, rz = round(tx + step * math.cos(a)), round(tz + step * math.sin(a))
        if math.hypot(rx - C, rz - C) <= R_F + 1.8:
            break
        for ox in (-1, 0, 1):
            for oz in (-1, 0, 1):
                s1 = top_y(rx + ox, rz + oz)
                put(rx + ox, s1 + 1, rz + oz, ROOTS if (ox + oz + step) % 2 else MROOTS)

# ============================================================ 남쪽: 계단 길 끝의 봉인된 대문 + 나무 문장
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
            put(C + dx, y, gz, "polished_blackstone_bricks" if (dx + y) % 5 else "chiseled_polished_blackstone")
            put(C + dx, y, gz - 1, "polished_blackstone_bricks")
        elif inner:
            frame = abs(dx) >= 5 or y == ledge_s + 1 or y >= ledge_s + 7 + int(math.sqrt(max(0, 36 - dx * dx)))
            put(C + dx, y, gz + 1, "crying_obsidian" if frame else "black_concrete")
for y, blk in ((ledge_s + 3, FROG), (ledge_s + 5, "sea_lantern"), (ledge_s + 7, "amethyst_block"), (ledge_s + 9, FROG)):
    for dx in (-3, 0, 3):
        put(C + dx, y, gz + 1, blk)
for dx in (-7, 7):
    put(C + dx, ledge_s + 1, gz - 2, FIRE)
TREE = ["..LLL..", ".LLLLL.", "LLLLLLL", ".LLLLL.", "...T...", "...T...", "..TTT.."]
EY = ledge_s + 16
for ex in range(-5, 6):
    for ey in range(-1, 9):
        put(C + ex, EY + ey, gz - 1, "polished_blackstone" if not (abs(ex) == 5 or ey in (-1, 8)) else "mossy_stone_bricks")
for ey, row in enumerate(TREE):
    for ex, ch in enumerate(row):
        if ch == ".":
            continue
        ux = ex - 3
        put(C + ux, EY + (6 - ey) + 1, gz - 2, "dark_oak_log[axis=y]" if ch == "T" else ("emerald_block" if hh(ux + 9, ey) < 50 else "moss_block"))

# ============================================================ 회랑 바닥 군데군데 화로와 폐허
for deg in range(0, 360, 10):
    if abs(((deg - 90) + 180) % 360 - 180) < 10:
        continue
    a = math.radians(deg)
    for rr, kind in ((52.0, 0), (58.0, 1)):
        x, z = round(C + rr * math.cos(a)), round(C + rr * math.sin(a))
        y0 = top_y(x, z)
        if free(x, y0 + 1, z) and hh(x, z) < 55:
            if kind == 0:
                put(x, y0 + 1, z, "polished_deepslate")
                put(x, y0 + 2, z, FIRE)
            elif deg % 20 == 0:
                put(x, y0 + 1, z, "mossy_stone_bricks")
                put(x, y0 + 2, z, SLAB)
for x in range(S):                                                         # 이끼·거미줄·덩굴 (회랑에만)
    for z in range(S):
        r = math.hypot(x - C, z - C)
        if R_F + 2 < r < R_W - 1:
            y0 = top_y(x, z)
            if free(x, y0 + 1, z):
                k = hh(x * 17 + 3, z * 29 + 5)
                if k < 6:
                    put(x, y0 + 1, z, "moss_carpet")
                elif k < 8:
                    put(x, y0 + 1, z, "cobweb")

# ============================================================ 옛 설계(v4)의 부유섬·돌다리 흔적 지우기
OLD_ISLETS = [(20, -8, 11), (75, 10, 9), (130, -3, 12), (185, 14, 9), (240, -10, 11), (290, 6, 10), (335, -4, 9)]
clear = [[C - 76, -50, C - 76, C + 76, 96, C + 76]]
for ang, oy, rad in OLD_ISLETS:
    a = math.radians(ang)
    ix, iz = round(C + 96 * math.cos(a)), round(C + 96 * math.sin(a))
    clear.append([ix - rad - 4, oy - 26, iz - rad - 4, ix + rad + 4, oy + 34, iz + rad + 4])
    if (ang, oy, rad) in ((20, -8, 11), (130, -3, 12), (240, -10, 11)):    # 옛 돌다리 구간
        ex, ez = C + 70 * math.cos(a), C + 70 * math.sin(a)
        fx, fz = ix - (rad - 1) * math.cos(a), iz - (rad - 1) * math.sin(a)
        clear.append([round(min(ex, fx)) - 4, -30, round(min(ez, fz)) - 4, round(max(ex, fx)) + 4, 40, round(max(ez, fz)) + 4])

out = {
    "name": "고목의 수호자 전투장 (뿌리의 던전)",
    "world": "woodhaven",
    "origin": ORIGIN,
    "clear": clear,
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
    (d / "boss_sky_root.json").write_text(json_out, encoding="utf-8")
print("blocks", len(blocks), "origin", ORIGIN, "center", list(CENTER), "-> ", servers)
