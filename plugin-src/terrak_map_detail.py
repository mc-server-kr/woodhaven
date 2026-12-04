"""테라크 모래 신전(terrak_encounter_v1/map/terrak_temple.schem)을 더 자세하게 꾸민다. terrak_import.py struct 가 구조물로 바꾸기 전에 부른다.
지키는 것 (전투가 바뀌지 않게):
  - 전투 바닥(|x|,|z| <= 47)의 높이와 그 위 공간, 네 갈래 발판 자리, 천장 높이, 입구 복도 통로는 그대로. 바닥은 같은 높이에서 무늬(재질)만 바꾼다
  - 이미 있는 장식(테라코타·발광 블록)은 덮지 않고, 사암 계열 면만 다른 사암·테라코타로 바꾼다
더하는 것:
  1. 벽·기둥 면 조각: 10칸마다 깎은 사암 띠(프리즈), 띠 사이에 테라코타 상형 무늬
  2. 천장 아랫면: 8칸 격자 리브(깎은 사암)와 교차점의 발광 블록(버섯불)
  3. 전투 바닥 모자이크: 가장자리 띠, 가운데 태양에서 모서리로 뻗는 햇살, 반지름 27 고리, 닳은 금
  4. 회랑(기둥 둘레 길): 벽 쪽 모래 더미(+마른 덤불), 무너진 기둥 잔해, 등불(천장에 매단 랜턴)
  5. 회랑 네 모서리 수호상, 전투 공간 위 높은 곳에 사슬 샹들리에, 입구 복도 랜턴
좌표는 맵 좌표(보스 자리 0,_,0, 바닥 블록 y=64).
"""
import math
import random

import numpy as np

FLOOR = 64
COMBAT = 47      # 전투 바닥 반 너비 (이 안의 y>=65 는 건드리지 않는다)
SANDY = {"minecraft:sandstone", "minecraft:smooth_sandstone", "minecraft:cut_sandstone"}


class Map:
    def __init__(self, w, h, l, off, names, vals):
        self.off = off
        self.names = list(names)
        self.idx = {n: i for i, n in enumerate(self.names)}
        self.a = np.array(vals, dtype=np.int32).reshape(h, l, w)
        self.h, self.l, self.w = h, l, w
        self.air = self.idx.get("minecraft:air", None)
        if self.air is None:
            self.air = self.pal("minecraft:air")
        self.changed = 0

    def pal(self, name):
        if name not in self.idx:
            self.idx[name] = len(self.names)
            self.names.append(name)
        return self.idx[name]

    def inb(self, x, y, z):
        return 0 <= x - self.off[0] < self.w and 0 <= y - self.off[1] < self.h and 0 <= z - self.off[2] < self.l

    def get(self, x, y, z):
        if not self.inb(x, y, z):
            return None
        return self.names[self.a[y - self.off[1], z - self.off[2], x - self.off[0]]]

    def set(self, x, y, z, name):
        if not self.inb(x, y, z):
            return False
        self.a[y - self.off[1], z - self.off[2], x - self.off[0]] = self.pal(name)
        self.changed += 1
        return True

    def is_air(self, x, y, z):
        g = self.get(x, y, z)
        return g is not None and g.startswith("minecraft:air")

    def clear_up(self, x, y, z, n):
        """(x,y,z) 부터 위로 n 칸이 비어 있나"""
        return all(self.is_air(x, y + k, z) for k in range(n))

    def ceiling(self, x, z, y0, y1):
        for y in range(y0, y1):
            if not self.is_air(x, y, z):
                return y
        return None

    def vals(self):
        return self.a.ravel().tolist()


def interior(m):
    """신전 안쪽 공기 (전투장 가운데에서 이어진, 벽 안쪽 상자 |x|,|z|<=62, y 65~118 안)"""
    ox, oy, oz = m.off
    air = m.a == m.air
    box = np.zeros_like(air)
    x0, x1 = -62 - ox, 62 - ox + 1
    z0, z1 = -62 - oz, 62 - oz + 1
    box[65 - oy:119 - oy, z0:z1, x0:x1] = True
    air &= box
    reach = np.zeros_like(air)
    reach[80 - oy, 0 - oz, 0 - ox] = True
    for _ in range(400):
        grow = reach.copy()
        grow[1:] |= reach[:-1]
        grow[:-1] |= reach[1:]
        grow[:, 1:] |= reach[:, :-1]
        grow[:, :-1] |= reach[:, 1:]
        grow[:, :, 1:] |= reach[:, :, :-1]
        grow[:, :, :-1] |= reach[:, :, 1:]
        grow &= air
        if (grow == reach).all():
            break
        reach = grow
    return reach


def h3(x, y, z):
    return ((x * 73856093) ^ (y * 19349663) ^ (z * 83492791)) & 1023


def carve_faces(m, inside):
    """1·2: 벽·기둥 면과 천장 아랫면의 사암 블록만 다른 재질로 바꾼다"""
    ox, oy, oz = m.off
    sandy = np.isin(m.a, [m.idx[n] for n in SANDY if n in m.idx])
    side = np.zeros_like(inside)
    side[:, 1:, :] |= inside[:, :-1, :]
    side[:, :-1, :] |= inside[:, 1:, :]
    side[:, :, 1:] |= inside[:, :, :-1]
    side[:, :, :-1] |= inside[:, :, 1:]
    below = np.zeros_like(inside)
    below[1:] |= inside[:-1]  # 바로 아래 칸이 실내 공기 = 천장 아랫면
    n = 0
    ys, zs, xs = np.nonzero(sandy & (side | below))
    for yi, zi, xi in zip(ys, zs, xs):
        x, y, z = int(xi) + ox, int(yi) + oy, int(zi) + oz
        if y <= FLOOR + 2:
            continue
        if abs(x) <= COMBAT and abs(z) <= COMBAT and y <= 72:  # 전투 바닥 위 엄폐 기둥은 그대로
            continue
        if below[yi, zi, xi] and not side[yi, zi, xi]:  # 천장
            if y < 96:
                continue
            if x % 16 == 0 and z % 16 == 0:  # 천장 버섯불은 16칸마다 (은은한 분위기, 밝은 점과 어두운 면의 대비)
                m.set(x, y, z, "minecraft:shroomlight")
            elif x % 8 == 0 or z % 8 == 0:
                m.set(x, y, z, "minecraft:cut_sandstone")
            n += 1
            continue
        if y > 110:
            continue
        band = y % 10
        if band == 0:
            m.set(x, y, z, "minecraft:chiseled_sandstone")
        elif band == 1 or band == 9:
            m.set(x, y, z, "minecraft:cut_sandstone")
        elif (y // 10) % 2 == 0 and 3 <= band <= 7:  # 상형 무늬 판
            v = h3(x, y // 2, z)
            if v < 90:
                m.set(x, y, z, "minecraft:orange_terracotta")
            elif v < 150:
                m.set(x, y, z, "minecraft:yellow_terracotta")
            elif v < 175:
                m.set(x, y, z, "minecraft:brown_terracotta")
            else:
                continue
        else:
            continue
        n += 1
    return n


def floor_mosaic(m, rnd):
    """3: 전투 바닥(y=64)의 매끄러운 사암 칸만 무늬로 바꾼다 (높이는 그대로)"""
    n = 0
    for x in range(-COMBAT, COMBAT + 1):
        for z in range(-COMBAT, COMBAT + 1):
            if m.get(x, FLOOR, z) != "minecraft:smooth_sandstone" or not m.is_air(x, FLOOR + 1, z):
                continue
            r = math.hypot(x, z)
            edge = max(abs(x), abs(z))
            new = None
            if edge in (43, 44):
                new = "minecraft:orange_terracotta" if ((x + z) // 2) % 4 == 0 else "minecraft:cut_sandstone"
            elif edge == 42 and (x + z) % 4 == 0:
                new = "minecraft:yellow_terracotta"
            elif 19 <= r <= 41 and abs(abs(x) - abs(z)) == 0:
                new = "minecraft:yellow_terracotta"
            elif 19 <= r <= 38 and abs(abs(x) - abs(z)) == 1 and int(r) % 3 == 0:
                new = "minecraft:orange_terracotta"
            elif 26.5 <= r < 27.6:
                new = "minecraft:yellow_terracotta" if int(math.degrees(math.atan2(z, x))) % 15 < 4 else "minecraft:cut_sandstone"
            if new:
                m.set(x, FLOOR, z, new)
                n += 1
    for _ in range(26):  # 닳은 금 (거친 사암 줄)
        x, z = rnd.randint(-40, 40), rnd.randint(-40, 40)
        if math.hypot(x, z) < 20:
            continue
        for _ in range(rnd.randint(4, 9)):
            if m.get(x, FLOOR, z) == "minecraft:smooth_sandstone" and m.is_air(x, FLOOR + 1, z):
                m.set(x, FLOOR, z, "minecraft:sandstone")
                n += 1
            x += rnd.choice((-1, 0, 1))
            z += rnd.choice((-1, 0, 1))
    return n


def in_ring(x, z):
    e = max(abs(x), abs(z))
    if not (49 <= e <= 58):
        return False
    if abs(x) <= 8 and z > 0:  # 입구 복도로 이어지는 길
        return False
    if abs(x) <= 24 and z < -44:  # 북쪽 태양 문과 수호상
        return False
    return True


def ring_floor(m, x, z):
    """회랑 바닥 윗면 높이(그 위가 공기인 가장 높은 칸 +1). 없으면 None"""
    for y in range(FLOOR + 3, FLOOR - 2, -1):
        if not m.is_air(x, y, z) and m.is_air(x, y + 1, z):
            return y + 1
    return None


def sand_piles(m, rnd):
    """4: 회랑 벽 쪽 모래 더미 (가운데 2칸, 둘레 1칸·반 블록), 위에 마른 덤불"""
    n = 0
    spots = []
    for _ in range(400):
        x, z = rnd.randint(-58, 58), rnd.randint(-58, 58)
        if in_ring(x, z) and max(abs(x), abs(z)) >= 54 and all(math.hypot(x - a, z - b) > 9 for a, b in spots):
            spots.append((x, z))
        if len(spots) >= 18:
            break
    for cx, cz in spots:
        rad = rnd.choice((2, 2, 3))
        for dx in range(-rad, rad + 1):
            for dz in range(-rad, rad + 1):
                x, z = cx + dx, cz + dz
                d = math.hypot(dx, dz)
                if d > rad + 0.3 or not in_ring(x, z):
                    continue
                y = ring_floor(m, x, z)
                if y is None or not m.clear_up(x, y, z, 4):
                    continue
                if d < rad * 0.45:
                    m.set(x, y, z, "minecraft:sand")
                    m.set(x, y + 1, z, "minecraft:sand")
                    if rnd.random() < 0.35 and m.is_air(x, y + 2, z):
                        m.set(x, y + 2, z, "minecraft:dead_bush")
                    n += 2
                elif d < rad * 0.8:
                    m.set(x, y, z, "minecraft:sand")
                    if rnd.random() < 0.25:
                        m.set(x, y + 1, z, "minecraft:sandstone_slab[type=bottom]")
                    n += 1
                else:
                    m.set(x, y, z, "minecraft:sandstone_slab[type=bottom]" if rnd.random() < 0.6 else "minecraft:sand")
                    n += 1
    return n, len(spots)


def rubble(m, rnd):
    """4: 무너진 기둥 조각 (누운 기둥 3~5칸 + 흩어진 반 블록·계단)"""
    n = 0
    made = 0
    for _ in range(300):
        if made >= 12:
            break
        x, z = rnd.randint(-57, 57), rnd.randint(-57, 57)
        if not in_ring(x, z):
            continue
        along_x = rnd.random() < 0.5
        ln = rnd.randint(3, 5)
        cells = [(x + (k if along_x else 0), z + (0 if along_x else k)) for k in range(ln)]
        ys = [ring_floor(m, a, b) for a, b in cells]
        if any(y is None for y in ys) or len(set(ys)) != 1 or not all(in_ring(a, b) for a, b in cells):
            continue
        y = ys[0]
        if not all(m.clear_up(a, y, b, 3) for a, b in cells):
            continue
        for k, (a, b) in enumerate(cells):
            m.set(a, y, b, "minecraft:chiseled_sandstone" if k in (0, ln - 1) else "minecraft:cut_sandstone")
            n += 1
        for _ in range(rnd.randint(3, 6)):  # 흩어진 조각
            a, b = x + rnd.randint(-3, 3 + (ln if along_x else 0)), z + rnd.randint(-3, 3 + (0 if along_x else ln))
            if not in_ring(a, b):
                continue
            yy = ring_floor(m, a, b)
            if yy is None or not m.clear_up(a, yy, b, 3):
                continue
            m.set(a, yy, b, rnd.choice(("minecraft:sandstone_slab[type=bottom]", "minecraft:smooth_sandstone_slab[type=bottom]",
                                         "minecraft:sandstone_stairs[facing=north]", "minecraft:sandstone_stairs[facing=east]")))
            n += 1
        made += 1
    return n, made


def ring_lanterns(m):
    """4: 회랑 천장에 매단 랜턴 (가운데 줄 따라 7칸마다, 천장이 바닥 위 4~14칸일 때만)"""
    n = 0
    for e in (53,):
        pts = [(x, -e) for x in range(-e, e + 1, 7)] + [(x, e) for x in range(-e, e + 1, 7)] + \
              [(-e, z) for z in range(-e + 7, e, 7)] + [(e, z) for z in range(-e + 7, e, 7)]
        for x, z in pts:
            if not in_ring(x, z):
                continue
            y0 = ring_floor(m, x, z)
            if y0 is None:
                continue
            c = m.ceiling(x, z, y0, y0 + 15)
            if c is None or c - y0 < 4:
                continue
            m.set(x, c - 1, z, "minecraft:lantern[hanging=true]")
            n += 1
    return n


def statue(m, cx, cz):
    """5: 회랑 수호상 (3x3, 높이 6). 받침 아래 바닥이 고르고 위가 7칸 비어 있을 때만 (회랑 천장이 바닥 위 7~8칸)"""
    y0 = ring_floor(m, cx, cz)
    if y0 is None:
        return 0
    for dx in (-1, 0, 1):
        for dz in (-1, 0, 1):
            if ring_floor(m, cx + dx, cz + dz) != y0 or not m.clear_up(cx + dx, y0, cz + dz, 7):
                return 0
    S, C, H, T = "minecraft:smooth_sandstone", "minecraft:cut_sandstone", "minecraft:chiseled_sandstone", "minecraft:sandstone"
    put = []
    for dx in (-1, 0, 1):
        for dz in (-1, 0, 1):
            put.append((dx, 0, dz, H))  # 받침
            put.append((dx, 1, dz, C if (dx, dz) != (0, 0) else S))  # 무릎·옷자락
    put += [(0, 2, 0, S), (0, 3, 0, C)]  # 몸통
    for s in (-1, 1):
        put += [(s, 2, 0, "minecraft:sandstone_wall"), (s, 3, 0, C)]  # 팔, 어깨
        put += [(0, 2, s, T)]
    put += [(0, 4, 0, H), (-1, 4, 0, "minecraft:yellow_terracotta"), (1, 4, 0, "minecraft:yellow_terracotta"),  # 머리와 두건
            (0, 5, 0, "minecraft:shroomlight")]  # 머리 위 태양 원반
    for dx, dy, dz, name in put:
        m.set(cx + dx, y0 + dy, cz + dz, name)
    return len(put)


def chandeliers(m):
    """5: 전투 공간 위 높은 곳에 매단 사슬 샹들리에 (지붕에서 사슬, 끝에 랜턴과 버섯불 받침). 바닥에서 32칸 이상 위"""
    n = 0
    for x, z in [(-38, -14), (-38, 14), (38, -14), (38, 14), (-14, -38), (14, -38), (-14, 38), (14, 38), (-24, -24), (24, -24), (-24, 24), (24, 24)]:
        roof = m.ceiling(x, z, FLOOR + 30, FLOOR + 60)
        if roof is None:
            continue
        bottom = FLOOR + 34
        if roof - bottom < 3:
            continue
        for y in range(bottom + 1, roof):
            m.set(x, y, z, "minecraft:iron_chain[axis=y]")
        m.set(x, bottom, z, "minecraft:shroomlight")
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            if m.is_air(x + dx, bottom, z + dz):
                m.set(x + dx, bottom, z + dz, "minecraft:sandstone_slab[type=top]")
                m.set(x + dx, bottom - 1, z + dz, "minecraft:lantern[hanging=true]")
        n += 1
    return n


def corridor_lanterns(m):
    n = 0
    for z in range(52, 96, 6):
        for x in (-4, 4):
            y0 = ring_floor(m, x, z)
            if y0 is None:
                continue
            c = m.ceiling(x, z, y0, y0 + 16)
            if c is None or c - y0 < 4:
                continue
            m.set(x, c - 1, z, "minecraft:lantern[hanging=true]")
            n += 1
    return n


LIGHT = "minecraft:light[level=15,waterlogged=false]"


def light(level):
    return f"minecraft:light[level={level},waterlogged=false]"


# 은은한 호박빛 실내 (사용자 피드백 '너무 밝다'): 바닥 평균 8~9·최소 7, 벽·기둥 6~8, 천장 4~6. 보이는 광원(화로·개구리불·샹들리에)과 대비가 생기게
FLOOR_LIGHT, RING_LIGHT, WALL_LIGHT, CEIL_LIGHT, GATE_LIGHT = 10, 9, 9, 4, 13
FLOOR_MIN, WALL_MIN, CEIL_MIN = 7, 6, 3
PLAT_GRID = 3  # 전투 바닥 머리 높이 조명 간격. TerrakPatterns.isLightCell 과 같아야 한다 (바닥 블록 위 2칸, x·z 가 3의 배수)


def lighting(m, inside, rnd):
    """6: 겉모습은 그대로 두고 밝힌다.
    - 보이지 않는 빛 블록(level 15): 전투 바닥 머리 높이(바닥+2)에 3칸 간격, 회랑 머리 위, 천장 쪽 공간 6칸 간격, 입구 복도
      (빛 블록은 통과할 수 있고 시야·투사체 판정에 걸리지 않는다. 발판·감옥이 그 칸을 쓰면 TerrakPatterns 가 블록을 놓았다가 원래대로 되돌린다)
    - 보이는 광원: 전투 바닥 가장자리 띠의 오커 개구리불, 회랑 안쪽 화로(사암 받침 + 버섯불)"""
    ox, oy, oz = m.off
    n_light = n_vis = 0
    for x in range(-45, 46):  # 전투 바닥: 바닥 블록 위 2칸
        for z in range(-45, 46):
            if x % PLAT_GRID or z % PLAT_GRID:
                continue
            if m.is_air(x, FLOOR + 2, z) and m.is_air(x, FLOOR + 1, z):
                m.set(x, FLOOR + 2, z, light(FLOOR_LIGHT))
                n_light += 1
    for x in range(-15, 16, 3):  # 태양문 앞을 조금 더 밝게 (문 쪽 강조)
        for z in range(-47, -41, 2):
            for up in (4, 8, 12):
                if m.is_air(x, FLOOR + up, z):
                    m.set(x, FLOOR + up, z, light(GATE_LIGHT))
                    n_light += 1
    for x in range(-58, 59):  # 회랑: 발 높이 위 1칸, 3칸 간격 (전투 패턴이 쓰지 않는 곳)
        for z in range(-58, 59):
            if x % 3 or z % 3 or max(abs(x), abs(z)) < 47:
                continue
            y0 = ring_floor(m, x, z)
            if y0 is not None and m.clear_up(x, y0, z, 2):
                m.set(x, y0 + 1, z, light(RING_LIGHT))
                n_light += 1
    for x in range(-6, 7, 3):  # 입구 복도
        for z in range(45, 97, 3):
            y0 = ring_floor(m, x, z)
            if y0 is not None and m.clear_up(x, y0, z, 2):
                m.set(x, y0 + 1, z, light(RING_LIGHT))
                n_light += 1
    for x in range(-COMBAT, COMBAT + 1):  # 가장자리 띠의 주황 칸 몇 개를 오커 개구리불로 (높이는 그대로)
        for z in range(-COMBAT, COMBAT + 1):
            if max(abs(x), abs(z)) in (43, 44) and (x + z) % 8 == 0 and m.get(x, FLOOR, z) == "minecraft:orange_terracotta":
                m.set(x, FLOOR, z, "minecraft:ochre_froglight")
                n_vis += 1
    braziers = 0
    for e in (49,):  # 회랑 안쪽 화로 (전투 바닥 가장자리 바로 바깥, 6칸마다)
        pts = [(x, -e) for x in range(-42, 43, 6)] + [(x, e) for x in range(-42, 43, 6)] + [(-e, z) for z in range(-42, 43, 6)] + [(e, z) for z in range(-42, 43, 6)]
        for x, z in pts:
            if not in_ring(x, z):
                continue
            y0 = ring_floor(m, x, z)
            if y0 is None or not m.clear_up(x, y0, z, 4):
                continue
            m.set(x, y0, z, "minecraft:chiseled_sandstone")
            m.set(x, y0 + 1, z, "minecraft:sandstone_wall")
            m.set(x, y0 + 2, z, "minecraft:shroomlight")
            braziers += 1
    n_face = face_lights(m, inside)
    n_fix = 0
    for _ in range(3):  # 계산해 보고 아직 최소(7) 미만인 칸 위에 빛 블록을 하나씩 더 (엄폐 기둥 그늘, 회랑 구석)
        dark = dark_cells(m)
        if not dark:
            break
        for x, y, z in dark:
            for up in ((1,) if y > FLOOR + 1 else (1, 0)):
                if m.is_air(x, y + up, z):
                    m.set(x, y + up, z, light(FLOOR_LIGHT - 2))
                    n_fix += 1
                    break
    return {"빛 블록": n_light, "벽·천장 빛 블록": n_face, "보정 빛 블록": n_fix, "개구리불": n_vis, "화로": braziers}


def face_masks(m, inside):
    """실내 공기 중 벽·기둥·천장 면 바로 앞 칸"""
    solid = ~np.isin(m.a, [i for i, n in enumerate(m.names) if n.split("[")[0] in ("minecraft:air", "minecraft:light")])
    face = np.zeros_like(inside)
    for ax in range(3):
        for d in (1, -1):
            face |= np.roll(solid, d, axis=ax)
    return face & inside & (m.a == m.air)


def face_lights(m, inside):
    """벽·기둥·천장 면을 은은하게 밝힌다: 면 앞 칸 중 아직 최소(벽 6 · 천장 4) 미만인 곳에 약한 빛 블록을 격자(4칸 → 3칸)로 놓는다.
    바닥 밝기와 예고 표시 대비를 그대로 두려고 바닥+8 아래에는 놓지 않는다 (회랑 천장 아래는 회랑 조명이 맡는다)"""
    ox, oy, oz = m.off
    n = 0
    for step in (4, 3, 3):
        L = block_light(m)
        ys0 = np.arange(L.shape[0])[:, None, None] + oy
        ceil = ys0 >= FLOOR + 32
        cand = face_masks(m, inside) & ((ceil & (L < CEIL_MIN)) | (~ceil & (L < WALL_MIN)))
        ys, zs, xs = np.nonzero(cand)
        for yi, zi, xi in zip(ys, zs, xs):
            x, y, z = int(xi) + ox, int(yi) + oy, int(zi) + oz
            if y < FLOOR + 8 or x % step or y % step or z % step:
                continue
            m.set(x, y, z, light(CEIL_LIGHT if y >= FLOOR + 32 else WALL_LIGHT))
            n += 1
    return n


def face_report(m, inside):
    L = block_light(m)
    f = face_masks(m, inside)
    ys = np.arange(L.shape[0])[:, None, None] + m.off[1]
    out = {}
    for lo, hi, name in ((FLOOR + 8, FLOOR + 16, "벽·기둥 아래(바닥+8~16)"), (FLOOR + 16, FLOOR + 32, "벽 위쪽"), (FLOOR + 32, FLOOR + 70, "천장 쪽")):
        v = L[f & (ys >= lo) & (ys < hi)]
        if v.size:
            out[name] = {"칸": int(v.size), "최소": int(v.min()), "평균": round(float(v.mean()), 1)}
    return out


EMIT = {"minecraft:shroomlight": 15, "minecraft:lantern": 15, "minecraft:ochre_froglight": 15, "minecraft:pearlescent_froglight": 15,
        "minecraft:glowstone": 15, "minecraft:sea_lantern": 15}
PASS = ("minecraft:air", "minecraft:light", "minecraft:lantern", "minecraft:iron_chain", "minecraft:dead_bush", "_slab", "_stairs", "_wall")


def block_light(m):
    """블록 빛 계산 (바닐라처럼 칸마다 1씩 줄어든다. 반 블록·계단·벽·사슬·랜턴은 빛이 지나간다고 본다). 하늘빛은 지붕이 있어서 뺀다"""
    em = np.zeros(len(m.names), dtype=np.int16)
    tr = np.zeros(len(m.names), dtype=bool)
    for i, n in enumerate(m.names):
        base = n.split("[")[0]
        em[i] = EMIT.get(base, 0)
        if base == "minecraft:light":
            em[i] = int(n.split("level=")[1].split(",")[0].rstrip("]")) if "level=" in n else 15
        tr[i] = any(base == p or (p.startswith("_") and base.endswith(p)) for p in PASS)
    E = em[m.a]
    T = tr[m.a]
    L = E.copy()
    for _ in range(15):
        nb = np.zeros_like(L)
        nb[1:] = np.maximum(nb[1:], L[:-1])
        nb[:-1] = np.maximum(nb[:-1], L[1:])
        nb[:, 1:] = np.maximum(nb[:, 1:], L[:, :-1])
        nb[:, :-1] = np.maximum(nb[:, :-1], L[:, 1:])
        nb[:, :, 1:] = np.maximum(nb[:, :, 1:], L[:, :, :-1])
        nb[:, :, :-1] = np.maximum(nb[:, :, :-1], L[:, :, 1:])
        L = np.where(T, np.maximum(L, nb - 1), L)
    return L


def floor_cells(m):
    """(구역, x, 서 있는 칸 y, z) 목록: 전투 바닥(바닥 위 첫 칸), 회랑, 입구 복도"""
    out = []
    for x in range(-80, 81):
        for z in range(-80, 97):
            e = max(abs(x), abs(z))
            if e <= 45:
                if m.get(x, FLOOR, z) and not m.is_air(x, FLOOR, z) and m.get(x, FLOOR + 1, z).split("[")[0] in ("minecraft:air", "minecraft:light"):
                    out.append(("전투 바닥", x, FLOOR + 1, z))
            elif in_ring(x, z):
                y0 = ring_floor(m, x, z)
                if y0 is not None and m.get(x, y0, z).split("[")[0] in ("minecraft:air", "minecraft:light"):
                    out.append(("회랑", x, y0, z))
            elif abs(x) <= 5 and 50 <= z <= 95:
                y0 = ring_floor(m, x, z)
                if y0 is not None and m.get(x, y0, z).split("[")[0] in ("minecraft:air", "minecraft:light"):
                    out.append(("입구 복도", x, y0, z))
    return out


def dark_cells(m):
    L = block_light(m)
    ox, oy, oz = m.off
    return [(x, y, z) for _, x, y, z in floor_cells(m) if L[y - oy, z - oz, x - ox] < FLOOR_MIN]


def light_report(m):
    """전투 바닥(바닥 위 첫 칸), 회랑, 입구 복도의 블록 빛 최소·평균"""
    L = block_light(m)
    ox, oy, oz = m.off
    zones = {}
    for k, x, y, z in floor_cells(m):
        zones.setdefault(k, []).append(int(L[y - oy, z - oz, x - ox]))
    return {k: {"칸": len(v), "최소": min(v), "평균": round(sum(v) / len(v), 1)} for k, v in zones.items()}


def detail(w, h, l, off, names, vals, seed=17):
    """구조물 변환 전에 부른다. (names, vals, 보고 문자열) 을 돌려준다"""
    rnd = random.Random(seed)
    m = Map(w, h, l, off, names, vals)
    inside = interior(m)
    rep = {}
    rep["면 조각"] = carve_faces(m, inside)
    rep["바닥 모자이크"] = floor_mosaic(m, rnd)
    placed = 0
    for cx, cz in [(-11, 53), (11, 53), (-28, -53), (28, -53), (-53, -28), (53, -28), (-53, 28), (53, 28), (-30, 53), (30, 53)]:
        if placed < 6 and in_ring(cx, cz) and statue(m, cx, cz):
            placed += 1
    rep["수호상"] = placed
    rep["모래 더미(칸, 곳)"] = sand_piles(m, rnd)
    rep["잔해(칸, 곳)"] = rubble(m, rnd)
    rep["회랑 랜턴"] = ring_lanterns(m)
    rep["샹들리에"] = chandeliers(m)
    rep["복도 랜턴"] = corridor_lanterns(m)
    rep["조명"] = lighting(m, inside, rnd)
    rep["밝기"] = light_report(m)
    rep["면 밝기"] = face_report(m, interior(m))
    return m.names, m.vals(), rep
