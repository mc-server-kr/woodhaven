"""달빛 마녀 전투장 구조물 생성기 → structures/boss_sky_witch.json  (원형 달빛 성당)
참고 그림: 보라색 고딕 대성당 홀 (두 줄 기둥, 2층 회랑, 리브 볼트 천장, 초승달 깃발, 자수정 받침대, 바닥 마법진, 북쪽 계단 제단과 거대한 초승달 문장, 보라 스테인드글라스) + 던전 분위기.
홀 안쪽 반지름 48 (config 전투 반지름 48), 벽 48~51, 섬 반지름 70 (보호 반지름 76). 바닥 윗면 y=0, 천장 최고 28.
섬 한가운데 = 상대 (112, 0, 112) → 월드 (3066, 200, 518). 제단은 북쪽(-Z).
설치: /wh build boss_sky_witch confirm  (서버를 켠 채 게임 안에서 OP)
"""
import json
import math
import random
import sys
from pathlib import Path

CX = CZ = 112
ORIGIN = [2954, 200, 406]
RH = 48          # 홀 안쪽 반지름
RW = 51          # 벽 바깥 반지름
RI = 70          # 섬 반지름
OUT = Path(sys.argv[1]) if len(sys.argv) > 1 else Path(__file__).parent / "src" / "boss_sky_witch.json"
rnd = random.Random(20261119)

B = {}


def put(x, y, z, name):
    B[(int(x), int(y), int(z))] = name


def get_block(x, y, z):
    return B.get((int(x), int(y), int(z)))


def polar(x, z):
    dx, dz = x - CX, z - CZ
    return math.hypot(dx, dz), math.atan2(dz, dx)


def top(r):
    """천장 껍데기 높이: 가운데 28, 벽 쪽 21"""
    return int(21 + 7 * (1 - (min(r, RW) / RW) ** 2))


def brick(x, y, z):
    h = (x * 73856093 ^ y * 19349663 ^ z * 83492791) % 100
    if h < 48:
        return "minecraft:stone_bricks"
    if h < 72:
        return "minecraft:mossy_stone_bricks"
    if h < 92:
        return "minecraft:cracked_stone_bricks"
    return "minecraft:deepslate_bricks"


def cres(dx, dy, R, cut=0.8, off=0.38):
    return dx * dx + dy * dy <= R * R and (dx - R * off) ** 2 + dy * dy > (R * cut) ** 2


def cluster(face):
    return f"minecraft:amethyst_cluster[facing={face},waterlogged=false]"


def at(r, ang, dy=0):
    return int(round(CX + r * math.cos(ang))), int(round(CZ + r * math.sin(ang)))


def angdiff(a, b):
    return (a - b + math.pi) % (2 * math.pi) - math.pi


def facing_in(ang):
    ix, iz = -math.cos(ang), -math.sin(ang)
    if abs(ix) > abs(iz):
        return "east" if ix > 0 else "west"
    return "south" if iz > 0 else "north"


FACES = ((1, 0, "east"), (-1, 0, "west"), (0, 1, "south"), (0, -1, "north"))
PIL = [math.radians(k * 22.5) for k in range(16)]               # 벽기둥
WIN = [math.radians(k * 22.5 + 11.25) for k in range(16)]       # 창
COL = [math.radians(k * 30 + 15) for k in range(12)]            # 본당 기둥 (바깥 단 위, r=46)
PED = [math.radians(k * 30) for k in range(12)]                 # 받침대 (바깥 단 위)

# ================================================================ 1) 공중 섬 + 바깥 바위 테라스
for x in range(CX - RI - 1, CX + RI + 2):
    for z in range(CZ - RI - 1, CZ + RI + 2):
        r, a = polar(x, z)
        if r > RI:
            continue
        depth = int(27 * (1 - (r / RI) ** 1.6)) + 3
        for d in range(1, depth + 1):
            h = rnd.random()
            if d >= depth - 2:
                name = "minecraft:crying_obsidian" if h < 0.12 else "minecraft:blackstone"
            elif h < 0.04:
                name = "minecraft:amethyst_block"
            elif h < 0.16:
                name = "minecraft:blackstone"
            elif h < 0.2:
                name = "minecraft:tuff"
            else:
                name = "minecraft:deepslate"
            put(x, -d, z, name)
        if rnd.random() < 0.012:
            put(x, -depth - 1, z, cluster("down"))
        if r >= RW:  # 홀 밖: 거친 자연 바위
            h = (x * 73856093 ^ z * 83492791) % 100
            put(x, 0, z, "minecraft:blackstone" if h < 60 else "minecraft:tuff" if h < 82 else "minecraft:deepslate")
            if RI - 3 < r <= RI - 1.4:
                put(x, 1, z, "minecraft:stone_brick_wall")
            elif r < RI - 6 and rnd.random() < 0.012:
                put(x, 1, z, cluster("up"))
for k in range(8):  # 첨탑
    ang = k * math.pi / 4 + math.pi / 8
    px, pz = at(61, ang)
    for dx in range(-1, 2):
        for dz in range(-1, 2):
            for y in range(1, 24):
                put(px + dx, y, pz + dz, "minecraft:chiseled_deepslate" if y in (1, 12, 22) else "minecraft:deepslate_bricks")
    put(px, 24, pz, "minecraft:amethyst_block")
    put(px, 25, pz, "minecraft:sea_lantern")
    put(px, 26, pz, cluster("up"))
    for dx, dz, fc in FACES:
        put(px + dx, 25, pz + dz, cluster(fc))


# ================================================================ 2) 홀 바닥 + 마법진
def glow_at(dx, dz):
    r = math.hypot(dx, dz)
    if abs(r - 19) <= 0.62 or abs(r - 8) <= 0.55 or abs(r - 33) <= 0.35:
        return True
    for k in range(4):
        ang = k * math.pi / 2
        along = dx * math.cos(ang) + dz * math.sin(ang)
        perp = abs(-dx * math.sin(ang) + dz * math.cos(ang))
        if 0 <= along <= 19 and perp <= max(0.3, 1.4 * (1 - along / 19)):
            return True
        ang2 = ang + math.pi / 4
        al2 = dx * math.cos(ang2) + dz * math.sin(ang2)
        pp2 = abs(-dx * math.sin(ang2) + dz * math.cos(ang2))
        if 0 <= al2 <= 12 and pp2 <= max(0.2, 0.9 * (1 - al2 / 12)):
            return True
    return False


for x in range(CX - RW, CX + RW + 1):
    for z in range(CZ - RW, CZ + RW + 1):
        r, a = polar(x, z)
        if r >= RH:
            continue
        name = brick(x, 0, z)
        if r >= 36:  # 회랑 아래 바깥 복도는 어두운 돌
            name = "minecraft:deepslate_tiles" if (x + z) % 3 else "minecraft:polished_deepslate"
        if r < 36 and glow_at(x - CX, z - CZ):
            put(x, -1, z, "minecraft:sea_lantern")
            put(x, 0, z, "minecraft:purple_stained_glass")
        else:
            put(x, 0, z, name)
for k in range(4):  # 초승달 글리프
    ang = k * math.pi / 2
    gx, gz = CX + 19 * math.cos(ang), CZ + 19 * math.sin(ang)
    for ox in range(-4, 5):
        for oz in range(-4, 5):
            x, z = int(round(gx)) + ox, int(round(gz)) + oz
            lx = ox * math.cos(ang) + oz * math.sin(ang)
            lz = -ox * math.sin(ang) + oz * math.cos(ang)
            put(x, -1, z, "minecraft:sea_lantern")
            put(x, 0, z, "minecraft:smooth_quartz" if cres(lx, lz, 2.9) else "minecraft:deepslate_tiles")


# ================================================================ 3) 벽 + 돔 볼트 천장 + 리브
def rib(r, a):
    if r < 5:
        return 0
    d = ((a + math.pi / 16) % (math.pi / 8)) - math.pi / 16
    if r * abs(math.sin(d)) <= 0.9:
        return 1
    if abs(r - 14) < 0.8 or abs(r - 28) < 0.8 or abs(r - 42) < 0.8:
        return 2
    return 0


for x in range(CX - RW - 1, CX + RW + 2):
    for z in range(CZ - RW - 1, CZ + RW + 2):
        r, a = polar(x, z)
        if r >= RW:
            continue
        t0 = top(r)
        put(x, t0, z, "minecraft:deepslate_tiles")
        put(x, t0 - 1, z, "minecraft:deepslate_tiles" if (x + z) % 3 else "minecraft:deepslate_bricks")
        if r < RH:
            rb = rib(r, a)
            if rb:
                put(x, t0 - 2, z, "minecraft:polished_andesite")
                if rb == 2:
                    put(x, t0 - 3, z, "minecraft:polished_andesite")
        else:
            for y in range(1, t0):
                put(x, y, z, brick(x, y, z))
            # 첨두 아치 스테인드글라스 (창 16개)
            w = min(WIN, key=lambda q: abs(angdiff(a, q)))
            tang = abs(r * math.sin(angdiff(a, w)))
            for y in range(11, 20):
                hw = 2.6 if y <= 14 else 2.6 * math.sqrt(max(0.0, 1 - ((y - 14) / 5.2) ** 2))
                if tang <= hw:
                    put(x, y, z, "minecraft:purple_stained_glass" if r < RW - 1 else "minecraft:sea_lantern")
for x in range(CX - RH, CX + RH + 1):  # 벽기둥: 안쪽으로 튀어나옴
    for z in range(CZ - RH, CZ + RH + 1):
        r, a = polar(x, z)
        if 45 <= r < RH:
            p = min(PIL, key=lambda q: abs(angdiff(a, q)))
            if abs(r * math.sin(angdiff(a, p))) <= 1.6:
                for y in range(1, top(r) - 1):
                    put(x, y, z, "minecraft:chiseled_stone_bricks" if y in (1, 2, 8, 9) else brick(x, y, z))
for ring, n in ((12, 16), (24, 16), (34, 16)):  # 천장 조명
    for k in range(n):
        x, z = at(ring, (k + 0.5) * 2 * math.pi / n)
        put(x, top(ring) - 1, z, "minecraft:sea_lantern")
t0 = top(0)  # 천장 중앙 초승달 문장
for dx in range(-6, 7):
    for dz in range(-6, 7):
        rr = math.hypot(dx, dz)
        if rr <= 5.6:
            put(CX + dx, t0 - 2, CZ + dz, "minecraft:chiseled_stone_bricks" if rr > 4.9 else "minecraft:deepslate_bricks")
            put(CX + dx, t0 - 3, CZ + dz, "minecraft:smooth_quartz" if cres(dx, dz, 3.8) else "minecraft:deepslate_bricks")
for k in range(4):  # 샹들리에
    x, z = at(14, math.radians(45 + k * 90))
    tt = top(14)
    for y in range(tt - 3, tt - 9, -1):
        put(x, y, z, "minecraft:iron_chain[axis=y,waterlogged=false]")
    put(x, tt - 9, z, "minecraft:sea_lantern")
    put(x, tt - 10, z, cluster("down"))
    for dx, dz, fc in FACES:
        put(x + dx, tt - 9, z + dz, cluster(fc))

# ================================================================ 4) 3칸 벽 + 그 뒤 회랑 (r 36~48): 전투장(r<36)과 확실히 나뉜다. 걸어 올라갈 수 없다(3칸)
WALL_R = 36      # 전투 바닥 반지름 = 벽이 시작하는 곳
WALL_T = 2.5     # 벽 두께


def th(r):
    return 3


for x in range(CX - RH, CX + RH + 1):
    for z in range(CZ - RH, CZ + RH + 1):
        r, a = polar(x, z)
        if WALL_R <= r < RH:
            t = th(r)
            for y in range(1, t + 1):
                if y == t and r < WALL_R + WALL_T:
                    put(x, y, z, "minecraft:polished_deepslate")  # 벽 윗면
                elif y == t:
                    put(x, y, z, ("minecraft:stone_bricks" if (x + z) % 4 else "minecraft:mossy_stone_bricks"))
                else:
                    put(x, y, z, "minecraft:deepslate_bricks" if r < WALL_R + WALL_T else "minecraft:stone_bricks")
for k in range(48):  # 벽 바닥선: 자수정 블록 띠로 경계를 보여 준다
    ang = k * 2 * math.pi / 48
    gx, gz = at(WALL_R - 1, ang)
    put(gx, 0, gz, "minecraft:amethyst_block")
for ang in PIL:  # 벽 위 결정과 등불
    gx, gz = at(WALL_R + 1, ang)
    put(gx, 3, gz, "minecraft:sea_lantern")
    put(gx, 4, gz, cluster("up"))
for k in range(24):
    gx, gz = at(WALL_R + 1, (k + 0.5) * 2 * math.pi / 24)
    if get_block(gx, 4, gz) is None:
        put(gx, 4, gz, "minecraft:purple_candle[candles=3,lit=true,waterlogged=false]")

# ================================================================ 5) 본당 기둥 12개 + 초승달 깃발 + 받침대
for ang in COL:
    px, pz = CX + 42 * math.cos(ang), CZ + 42 * math.sin(ang)
    ix, iz = int(round(px)), int(round(pz))
    tt = top(42)
    for dx in range(-1, 2):
        for dz in range(-1, 2):
            for y in range(1, tt - 1):
                put(ix + dx, y, iz + dz, "minecraft:chiseled_stone_bricks" if y <= 2 else brick(ix + dx, y, iz + dz))
    for dx in range(-2, 3):
        for dz in range(-2, 3):
            put(ix + dx, tt - 3, iz + dz, "minecraft:stone_bricks")
            put(ix + dx, tt - 2, iz + dz, "minecraft:polished_andesite")
    ux, uz = -math.cos(ang), -math.sin(ang)
    vx, vz = -math.sin(ang), math.cos(ang)
    for wi in (-1, 0, 1):
        for y in range(9, 20):
            if y <= 10 and wi != 0:
                continue
            put(round(px + ux * 2.2 + vx * wi), y, round(pz + uz * 2.2 + vz * wi), "minecraft:purple_wool")
    for wi, y in ((-1, 14), (-1, 15), (0, 15), (-1, 16), (0, 13), (-1, 13)):
        put(round(px + ux * 2.9 + vx * wi), y, round(pz + uz * 2.9 + vz * wi), "minecraft:white_wool")
for ang in PED:
    px, pz = at(40, ang)
    for dx in range(0, 2):
        for dz in range(0, 2):
            put(px + dx, 3, pz + dz, "minecraft:chiseled_stone_bricks")
            put(px + dx, 4, pz + dz, "minecraft:chiseled_stone_bricks")
    put(px, 5, pz, "minecraft:sea_lantern")
    put(px, 6, pz, cluster("up"))
    put(px + 1, 5, pz, cluster("up"))
    put(px, 5, pz + 1, cluster("up"))

# ================================================================ 6) 북쪽 제단 (-Z)
EZ = -45  # 제단 문장판 (벽 안쪽 면)
for dx in range(-13, 14):  # 곡면 벽과 문장판 사이를 메운다
    for dz in range(EZ, -40):
        if math.hypot(dx, dz) < RH:
            for y in range(1, top(abs(dx)) - 1):
                put(CX + dx, y, CZ + dz, brick(CX + dx, y, CZ + dz))
for dx in range(-16, 17):
    for dz in range(EZ + 1, EZ + 16):
        if math.hypot(dx, dz) >= RH:
            continue
        height = max(0, 5 - (dz - EZ - 1) // 3)
        for y in range(1, height + 1):
            put(CX + dx, y, CZ + dz, "minecraft:stone_bricks" if y < height else "minecraft:smooth_stone")
for ddx in range(-12, 13):
    for dy in range(-12, 13):
        rr = math.hypot(ddx, dy)
        y = 15 + dy
        if rr <= 11.4 and y >= 6:
            put(CX + ddx, y, CZ + EZ, "minecraft:polished_blackstone" if rr > 10.3 else "minecraft:deepslate_tiles")
            if cres(ddx, dy, 8.4):
                put(CX + ddx, y, CZ + EZ + 1, "minecraft:smooth_quartz")
for sx in (-14, 14):
    for dz in range(0, 3):
        for dy in range(1, 4):
            put(CX + sx + (dz % 2), dy + 5, CZ + EZ + 4 + dz, "minecraft:amethyst_block")
        put(CX + sx + (dz % 2), 9, CZ + EZ + 4 + dz, cluster("up"))

# ================================================================ 7) 던전 분위기
for k in range(16):  # 감옥 벽감 (북쪽 제단 앞은 비운다)
    ang = WIN[k]
    if abs(angdiff(ang, -math.pi / 2)) < 0.3:
        continue
    for rr in (RH, RH + 1):
        for off in (-1, 0, 1):
            x = int(round(CX + rr * math.cos(ang) - off * math.sin(ang)))
            z = int(round(CZ + rr * math.sin(ang) + off * math.cos(ang)))
            for y in (1, 2, 3):
                if rr == RH:
                    put(x, y, z, "minecraft:iron_bars")
                else:
                    B.pop((x, y, z), None)
    x, z = at(RH + 1, ang)
    put(x, 1, z, "minecraft:bone_block")
    put(x, 2, z, "minecraft:skeleton_skull[rotation=%d]" % rnd.randrange(16))
    put(x, 3, z, "minecraft:soul_lantern[hanging=true,waterlogged=false]")
for ang in PIL:  # 영혼 횃불
    x, z = at(RH - 1.6, ang)
    put(x, 6, z, "minecraft:soul_wall_torch[facing=%s]" % facing_in(ang))
for k in range(16):  # 쇠사슬 랜턴
    ang = (k + 0.5) * 2 * math.pi / 16
    for ring in (20, 32):
        x, z = at(ring, ang)
        tt = top(ring) - 2
        for y in range(tt, tt - 4, -1):
            put(x, y, z, "minecraft:iron_chain[axis=y,waterlogged=false]")
        put(x, tt - 4, z, "minecraft:soul_lantern[hanging=true,waterlogged=false]")
for _ in range(110):  # 높은 곳 거미줄
    x, z = at(rnd.uniform(30, 47), rnd.random() * 2 * math.pi)
    y = top(math.hypot(x - CX, z - CZ)) - 3
    if (x, y, z) not in B:
        put(x, y, z, "minecraft:cobweb")
for _ in range(60):  # 회랑 촛불
    x, z = at(rnd.uniform(37, 47), rnd.random() * 2 * math.pi)
    t = th(math.hypot(x - CX, z - CZ))
    if B.get((x, t, z), "").endswith("bricks") and (x, t + 1, z) not in B:
        put(x, t + 1, z, "minecraft:purple_candle[candles=%d,lit=true,waterlogged=false]" % rnd.randint(1, 3))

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
bounds = [min(xs) - 2, min(ys) - 2, min(zs) - 2, max(xs) + 2, max(ys) + 4, max(zs) + 2]
data = {
    "name": "달빛 마녀 전투장 (원형 달빛 성당 · 공중 섬)", "world": "woodhaven", "origin": ORIGIN,
    "clear": [bounds, [36, -34, 36, 188, 34, 188]],  # 이전(더 큰) 판이 남아 있어도 같이 치운다
     "palette": PAL, "blocks": blocks, "signs": [], "npcs": [], "bounds": bounds,
}
OUT.parent.mkdir(parents=True, exist_ok=True)
OUT.write_text(json.dumps(data, ensure_ascii=False), encoding="utf-8")
print(OUT, len(blocks), "blocks,", len(PAL), "palette, bounds", bounds, "maxy", max(ys), "miny", min(ys))
