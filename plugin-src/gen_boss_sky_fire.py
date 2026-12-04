"""불 보스 '용암 군주 이그니스' 전투장 구조물 생성기 → structures/boss_sky_fire.json  (화산 동굴 속 용 둥지, 천장 있음)
구역이 확실히 나뉜다:
 - 전투 구역: 가운데 반지름 40의 평평한 현무암 바닥(윗면 y=0). 가장자리에 빛나는 바닥선(반지름 38~40), 그 바깥에 높이 3칸 담(반지름 40~42).
 - 둥지 구역(전투 밖): 담 바깥 반지름 42~52, 한 단 높은 땅(y 3~6)에 거대한 알, 죽은 용의 등뼈·늑골, 뼈 더미, 보화 무더기.
동굴: 가로 반지름 약 52, 가운데 천장 높이 약 30. 울퉁불퉁한 암벽, 돔 천장, 종유석, 매달린 등불.
빛: 천장 빛돌 격자, 암벽 빛돌 줄, 담 위 빛돌, 바닥선 빛돌, 둥지 균사 덩어리, 등불.
섬 한가운데 = 상대 (112, 0, 112) → 월드 (3366, 200, 518).
설치: /wh build boss_sky_fire confirm  (복사본: /wh build boss_sky_fire confirm 1500 20 0)
"""
import json
import math
import random
import sys
from pathlib import Path

CX = CZ = 112
ORIGIN = [3254, 200, 406]
RP = 40           # 전투 구역(평평한 바닥) 반지름
RB = 42           # 담 바깥 반지름 (40~42 = 담)
WALL_H = 3        # 담 높이 (바닥 위 3칸)
CAV_R, CAV_H = 52, 30   # 동굴 가로 반지름(바닥), 가운데 천장 높이
SHELL = 7         # 암반 두께
OUT = Path(sys.argv[1]) if len(sys.argv) > 1 else Path(__file__).parent / "src" / "boss_sky_fire.json"
rnd = random.Random(20261123)
B = {}


def put(x, y, z, name):
    B[(int(x), int(y), int(z))] = name


def get(x, y, z):
    return B.get((int(x), int(y), int(z)))


def pick(h, table):
    r = h % 100
    for lim, name in table:
        if r < lim:
            return name
    return table[-1][1]


def hs(x, z, s=0):
    return (x * 73856093 ^ z * 19349663 ^ s * 83492791) % 100


FLOOR = [(30, "minecraft:smooth_basalt"), (52, "minecraft:polished_blackstone"), (68, "minecraft:basalt"),
         (82, "minecraft:cracked_polished_blackstone_bricks"), (92, "minecraft:red_nether_bricks"), (97, "minecraft:magma_block"), (100, "minecraft:blackstone")]
NEST = [(18, "minecraft:coal_block"), (50, "minecraft:bone_block"), (72, "minecraft:soul_sand"), (86, "minecraft:red_nether_bricks"), (100, "minecraft:smooth_basalt")]
ROCKS = [(14, "minecraft:blackstone"), (34, "minecraft:basalt"), (66, "minecraft:netherrack"), (82, "minecraft:smooth_basalt"), (92, "minecraft:red_nether_bricks"), (100, "minecraft:tuff")]


def polar(x, z):
    return math.hypot(x - CX, z - CZ), math.atan2(z - CZ, x - CX)


def at(r, ang):
    return int(round(CX + r * math.cos(ang))), int(round(CZ + r * math.sin(ang)))


def rnd_at(rmin, rmax):
    return at(rnd.uniform(rmin, rmax), rnd.random() * 2 * math.pi)


def cav_r(ang):
    return CAV_R + 2.2 * math.sin(5 * ang) + 1.6 * math.sin(11 * ang + 1.3)


def cav_h(ang):
    return CAV_H + 2.0 * math.sin(3 * ang + 0.5)


def ceiling(x, z):
    r, ang = polar(x, z)
    R, H = cav_r(ang), cav_h(ang)
    if r >= R:
        return None
    return int(H * math.sqrt(1 - (r / R) ** 2) + 2 * math.sin(x * 0.31) * math.cos(z * 0.27))


def ellipsoid(cx, cy, cz, rx, ry, rz, fn):
    for x in range(int(cx - rx - 1), int(cx + rx + 2)):
        for y in range(int(cy - ry - 1), int(cy + ry + 2)):
            for z in range(int(cz - rz - 1), int(cz + rz + 2)):
                d = ((x - cx) / rx) ** 2 + ((y - cy) / ry) ** 2 + ((z - cz) / rz) ** 2
                if d <= 1:
                    fn(x, y, z, d)


def nest_top(r):
    """둥지 땅 윗면 y: 담 바깥에서 벽 쪽으로 갈수록 한 단씩 높아진다 (3 → 6)"""
    return 3 + min(3, int((r - RB) / 3))


def surf(x, z):
    for y in range(12, -4, -1):
        if (x, y, z) in B and B[(x, y, z)] not in ("minecraft:fire",):
            return y
    return 0


# ================================================================ 1) 동굴: 바닥, 담, 둥지 땅, 암벽, 돔 천장, 바깥 암반
EXT = int(CAV_R + SHELL + 8)
for x in range(CX - EXT, CX + EXT + 1):
    for z in range(CZ - EXT, CZ + EXT + 1):
        r, ang = polar(x, z)
        R, H = cav_r(ang), cav_h(ang)
        h = hs(x, z)
        if r < R:
            yc = ceiling(x, z)
            if r <= RP:  # 전투 구역
                put(x, 0, z, pick(h, FLOOR))
                for y in (-1, -2):
                    put(x, y, z, "minecraft:blackstone")
                put(x, -3, z, "minecraft:basalt")
            elif r <= RB:  # 담
                for y in range(-3, WALL_H + 1):
                    put(x, y, z, "minecraft:polished_blackstone_bricks" if y % 2 == 0 else "minecraft:blackstone")
                put(x, WALL_H, z, "minecraft:gilded_blackstone")
            else:  # 둥지 땅 (한 단 높다)
                top = nest_top(r)
                for y in range(-3, top):
                    put(x, y, z, "minecraft:blackstone")
                put(x, top, z, pick(h, NEST))
            for y in range(yc, yc + SHELL):
                name = pick(hs(x, z, y), ROCKS)
                if y == yc and hs(x, z, 99) < 9:
                    name = "minecraft:magma_block"
                put(x, y, z, name)
        elif r < R + SHELL + 2:
            rr = r - R
            top = int((H + SHELL) * math.sqrt(max(0.0, 1 - (r / (R + SHELL)) ** 2))) + 1
            for y in range(-3, max(top, 8)):
                name = pick(hs(x, z, y), ROCKS)
                if y <= 12 and rr < 3 and hs(x, z, y + 7) < 3:
                    name = "minecraft:magma_block"
                put(x, y, z, name)
        elif r < R + SHELL + 8:
            top = int(3 - (r - (R + SHELL + 2)) * 0.5)
            for y in range(-3, max(top, -2)):
                put(x, y, z, pick(h, ROCKS))

# ================================================================ 2) 전투 구역 꾸밈과 경계
for _ in range(90):
    x, z = rnd_at(6, 36)
    for dx in range(-2, 3):
        for dz in range(-2, 3):
            if dx * dx + dz * dz <= 4 and rnd.random() < 0.7 and polar(x + dx, z + dz)[0] < RP - 3:
                put(x + dx, 0, z + dz, rnd.choice(["minecraft:coal_block", "minecraft:magma_block", "minecraft:blackstone"]))
for k in range(8):  # 방사형 용암 균열
    ang = k * math.pi / 4 + 0.2
    for r in range(11, RP - 4):
        x = int(round(CX + r * math.cos(ang) + math.sin(r * 0.4) * 1.2))
        z = int(round(CZ + r * math.sin(ang) + math.cos(r * 0.4) * 1.2))
        put(x, 0, z, "minecraft:magma_block")
for x in range(CX - 10, CX + 11):
    for z in range(CZ - 10, CZ + 11):
        r = math.hypot(x - CX, z - CZ)
        if r <= 9:
            put(x, 0, z, "minecraft:polished_blackstone" if r > 4 else "minecraft:magma_block")
        elif r <= 10:
            put(x, 0, z, "minecraft:gilded_blackstone")
# 경계: 바닥의 빛나는 선(반지름 38~40) — 빛돌과 도금 흑석이 번갈아
for x in range(CX - RP - 1, CX + RP + 2):
    for z in range(CZ - RP - 1, CZ + RP + 2):
        r, ang = polar(x, z)
        if RP - 2 <= r <= RP:
            k = int(round(ang / (math.pi / 36)))
            put(x, 0, z, "minecraft:gold_block" if (k % 2 == 0 and r > RP - 1.3) else "minecraft:gilded_blackstone")
for k in range(96):  # 담 위 빛돌과 불
    ang = k * 2 * math.pi / 96
    x, z = at(RB - 1, ang)
    if k % 2 == 0:
        put(x, WALL_H + 1, z, "minecraft:polished_blackstone_bricks")
    if k % 6 == 0:
        put(x, WALL_H + 1, z, "minecraft:magma_block")
        put(x, WALL_H + 2, z, "minecraft:fire")

# ================================================================ 3) 천장: 종유석, 매달린 등불, 빛돌 격자
for _ in range(110):
    x, z = rnd_at(4, CAV_R - 3)
    yc = ceiling(x, z)
    if yc is None or yc < 12:
        continue
    L = rnd.randint(3, 9)
    for dy in range(L):
        rad = 1.6 * (1 - dy / L)
        for dx in range(-2, 3):
            for dz in range(-2, 3):
                if dx * dx + dz * dz <= rad * rad + 0.3:
                    put(x + dx, yc - 1 - dy, z + dz, rnd.choice(["minecraft:basalt", "minecraft:blackstone", "minecraft:smooth_basalt"]))
for _ in range(40):  # 매달린 등불
    x, z = rnd_at(10, 46)
    yc = ceiling(x, z)
    if yc is None or yc < 14 or get(x, yc - 1, z):
        continue
    n = rnd.randint(3, 6)
    for dy in range(n):
        put(x, yc - 1 - dy, z, "minecraft:iron_chain[axis=y,waterlogged=false]")
    put(x, yc - 1 - n, z, "minecraft:lantern[hanging=true,waterlogged=false]")
# 빛: 눈에 안 보이는 light 블록을 공중에 격자로 (발광 블록은 쓰지 않는다). 전투 구역과 둥지, 위쪽까지 골고루
for lvl_y in (2, 9, 16, 23):
    for gx in range(-50, 51, 5):
        for gz in range(-50, 51, 5):
            x, z = CX + gx + (2 if (gz // 5) % 2 else 0), CZ + gz
            yc = ceiling(x, z)
            if yc is not None and lvl_y < yc - 1 and not get(x, lvl_y, z):
                put(x, lvl_y, z, "minecraft:light[level=15,waterlogged=false]")


# ================================================================ 4) 용 둥지 (담 바깥 한 단 높은 땅)
EGGS = [(k * 2 * math.pi / 10 + 0.15 + rnd.uniform(-0.1, 0.1), rnd.uniform(46, 50)) for k in range(10)]
for k, (ang, rr) in enumerate(EGGS):
    ex, ez = at(rr, ang)
    big = k in (2, 7)
    rx, ry = (4.0, 5.2) if big else (2.8, 3.8)
    base = surf(ex, ez)
    cy = base + 1 + ry
    rot = rnd.random() * 6.28

    def shell(x, y, z, d, ex=ex, ez=ez, rot=rot):
        if d > 0.55:
            stripe = int((y * 2 + math.atan2(z - ez, x - ex) * 2.2 + rot * 3)) % 5 == 0
            put(x, y, z, "minecraft:crying_obsidian" if stripe else "minecraft:nether_wart_block")
        else:
            put(x, y, z, "minecraft:magma_block")
    ellipsoid(ex, cy, ez, rx, ry, rx, shell)
    for dx in range(-5, 6):
        for dz in range(-5, 6):
            if dx * dx + dz * dz <= 25 and rnd.random() < 0.8:
                sx, sz = ex + dx, ez + dz
                if polar(sx, sz)[0] > RB + 1 and get(sx, surf(sx, sz), sz) in ("minecraft:coal_block", "minecraft:bone_block", "minecraft:soul_sand", "minecraft:blackstone", "minecraft:basalt"):
                    put(sx, surf(sx, sz), sz, rnd.choice(["minecraft:bone_block", "minecraft:coal_block", "minecraft:soul_sand", "minecraft:blackstone"]))

SPINE0, SPINE1 = math.radians(200), math.radians(340)
n = 0
ang = SPINE0
while ang < SPINE1:
    x, z = at(CAV_R - 2.5, ang)
    b0 = surf(x, z) + 1
    hgt = 6 + int(3 * math.sin(n * 0.6))
    for y in range(b0, b0 + hgt):
        put(x, y, z, "minecraft:bone_block")
    if n % 2 == 0:
        for t_ in [i * math.pi / 14 for i in range(15)]:
            rr = (CAV_R - 3) - 6.5 * math.sin(t_)
            rx_, rz_ = at(rr, ang)
            put(rx_, surf(rx_, rz_) + 1 + int(7 * math.sin(t_ * 0.9)), rz_, "minecraft:bone_block")
    ang += math.radians(6)
    n += 1

for _ in range(80):  # 뼈 더미와 해골
    x, z = rnd_at(44, 51.5)
    y = surf(x, z) + 1
    if get(x, y, z) or polar(x, z)[0] <= RB + 1:
        continue
    for dy in range(rnd.randint(1, 3)):
        put(x, y + dy, z, "minecraft:bone_block")
    if rnd.random() < 0.45:
        put(x, y + 3, z, rnd.choice(["minecraft:skeleton_skull[rotation=%d]" % rnd.randrange(16), "minecraft:wither_skeleton_skull[rotation=%d]" % rnd.randrange(16)]))

HX, HZ = at(46, -math.pi / 2)
hb = surf(HX, HZ)
ellipsoid(HX, hb, HZ, 6.5, 4.5, 6.5, lambda x, y, z, d: put(x, y, z, "minecraft:gold_block" if d < 0.5 else rnd.choice(
    ["minecraft:raw_gold_block", "minecraft:gilded_blackstone", "minecraft:amethyst_block", "minecraft:gold_block"])) if y >= hb else None)
for _ in range(14):
    x, z = rnd_at(45, 51)
    y = surf(x, z) + 1
    for dx in range(-1, 2):
        for dz in range(-1, 2):
            if abs(dx) + abs(dz) <= 1 + rnd.randint(0, 1) and not get(x + dx, y, z + dz) and polar(x + dx, z + dz)[0] > RB + 1:
                put(x + dx, y, z + dz, rnd.choice(["minecraft:gold_block", "minecraft:raw_gold_block", "minecraft:gilded_blackstone"]))

for _ in range(18):  # 둥지 불씨
    x, z = rnd_at(44, 51.5)
    y = surf(x, z)
    if polar(x, z)[0] <= RB + 1:
        continue
    if get(x, y, z) in ("minecraft:coal_block", "minecraft:soul_sand") and not get(x, y + 1, z):
        put(x, y, z, "minecraft:netherrack")
        put(x, y + 1, z, "minecraft:fire")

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
    "name": "용암 군주 이그니스 전투장 (화산 동굴 용 둥지: 전투 구역 + 둥지 구역)", "world": "woodhaven", "origin": ORIGIN,
    "clear": [bounds, [34, -8, 34, 190, 60, 190]],
    "palette": PAL, "blocks": blocks, "signs": [], "npcs": [], "bounds": bounds,
}
OUT.parent.mkdir(parents=True, exist_ok=True)
OUT.write_text(json.dumps(data, ensure_ascii=False), encoding="utf-8")
print(OUT, len(blocks), "blocks,", len(PAL), "palette, bounds", bounds, "max y", max(ys), "ceiling max y", max(ys))
