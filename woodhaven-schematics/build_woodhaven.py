"""Woodhaven 설계도 생성기.

건물마다 블록을 dict에 쌓은 뒤 .litematic 파일, 미리보기 PNG, 재료 목록을 만든다.
좌표 규칙: 북쪽 = -z (모든 건물의 정면/입구가 북쪽), 동쪽 = +x, y=0 이 1층 바닥 높이.
"""
import json
import random
import sys
from collections import Counter
from pathlib import Path

from litemapy import BlockState, Region, Schematic

MC_DATA_VERSION = 4556  # Minecraft 1.21.10
OUT = Path(__file__).resolve().parent

# 통과 가능한(얇은) 블록: 펜스/판유리 연결 판정에서 '단단한 블록'으로 치지 않는다
THIN = {
    "glass_pane", "spruce_fence", "spruce_trapdoor", "dark_oak_trapdoor", "lantern",
    "poppy", "oxeye_daisy", "fern", "spruce_door", "dark_oak_door", "ladder", "campfire",
    "spruce_slab", "dark_oak_slab", "spruce_stairs", "dark_oak_stairs", "spruce_fence_gate",
    "spruce_sign", "spruce_wall_sign", "water", "firefly_bush", "cornflower", "lily_of_the_valley",
    "azure_bluet", "iron_bars", "allium", "flowering_azalea", "red_carpet", "white_carpet", "yellow_carpet",
    "green_carpet", "light_blue_carpet", "brown_carpet", "red_wall_banner", "yellow_wall_banner",
    "green_wall_banner", "blue_wall_banner",
}


class Build:
    def __init__(self, name, title, description, seed=1):
        self.name, self.title, self.description = name, title, description
        self.b = {}
        self.rng = random.Random(seed)

    def set(self, x, y, z, bid, **props):
        self.b[(x, y, z)] = (bid, props)

    def fill(self, x1, y1, z1, x2, y2, z2, bid, **props):
        for x in range(min(x1, x2), max(x1, x2) + 1):
            for y in range(min(y1, y2), max(y1, y2) + 1):
                for z in range(min(z1, z2), max(z1, z2) + 1):
                    self.set(x, y, z, bid, **props)

    def get(self, x, y, z):
        v = self.b.get((x, y, z))
        return v[0] if v else None

    def remove(self, x, y, z):
        self.b.pop((x, y, z), None)

    def pick(self, mix):
        """mix: [(block, weight), ...] 중 하나를 고른다 (자연스러운 돌 섞기용)."""
        r = self.rng.random() * sum(w for _, w in mix)
        for bid, w in mix:
            r -= w
            if r <= 0:
                return bid
        return mix[-1][0]


# ---------------------------------------------------------------- 공통 부품

def stairs(b, x, y, z, mat, facing, half="bottom"):
    b.set(x, y, z, f"{mat}_stairs", facing=facing, half=half, shape="straight", waterlogged="false")


def slab(b, x, y, z, mat, kind="bottom"):
    b.set(x, y, z, f"{mat}_slab", type=kind, waterlogged="false")


def trapdoor(b, x, y, z, facing, open_=True, half="bottom", mat="spruce"):
    b.set(x, y, z, f"{mat}_trapdoor", facing=facing, half=half, open="true" if open_ else "false",
          powered="false", waterlogged="false")


def door(b, x, y, z, facing, mat="spruce"):
    for half, dy in (("lower", 0), ("upper", 1)):
        b.set(x, y + dy, z, f"{mat}_door", facing=facing, half=half, hinge="left", open="false", powered="false")


def lantern(b, x, y, z, hanging):
    b.set(x, y, z, "lantern", hanging="true" if hanging else "false", waterlogged="false")


def log(b, x, y, z, mat, axis):
    b.set(x, y, z, mat, axis=axis)


OUTWARD = {"west": (-1, 0), "east": (1, 0), "north": (0, -1), "south": (0, 1)}


def window(b, wall, pos, y_lo, y_hi, w, shutters=True, flowerbed=True, d=None, flower_y=0):
    """벽에 창문을 낸다. wall: 'west'/'east'(z 위치 pos) 또는 'north'/'south'(x 위치 pos).
    w: 벽의 x(동서벽) 또는 z(남북벽) 좌표. 덧창(덫문)과 창 아래 화단을 함께 단다."""
    dx, dz = OUTWARD[wall]
    along_z = wall in ("west", "east")
    for y in range(y_lo, y_hi + 1):
        if along_z:
            b.set(w, y, pos, "glass_pane", north="true", south="true", east="false", west="false", waterlogged="false")
        else:
            b.set(pos, y, w, "glass_pane", east="true", west="false", north="false", south="false", waterlogged="false")
    def at(off, out=1):
        # 벽 바깥쪽 out칸, 창 중심에서 벽을 따라 off칸
        if along_z:
            return w + dx * out, pos + off
        return pos + off, w + dz * out

    if shutters:
        for y in range(y_lo, y_hi + 1):
            for off in (-1, 1):
                x, z = at(off)
                trapdoor(b, x, y, z, wall)
    if flowerbed:
        flowers = ["poppy", "fern", "oxeye_daisy"]
        for i, off in enumerate((-1, 0, 1)):
            x, z = at(off)
            b.set(x, flower_y, z, "moss_block")
            b.set(x, flower_y + 1, z, flowers[i % 3])
            x2, z2 = at(off, 2)
            trapdoor(b, x2, flower_y, z2, wall)
        for off in (-2, 2):  # 화단 옆 마구리
            x, z = at(off)
            trapdoor(b, x, flower_y, z, {"west": "north", "east": "north", "north": "west", "south": "west"}[wall]
                     if off < 0 else {"west": "south", "east": "south", "north": "east", "south": "east"}[wall])


def gable_house(b, w, d, wall_h, mats, base=0, oh_x=1, oh_z=1, flare=True, jetty=False,
                log_walls=False, corner_notches=False):
    """박공지붕 집 (용마루가 z축 방향, 박공면이 북/남).
    바닥 높이 = base, 벽 = base+1..top, top = base+wall_h (가로 들보 높이)."""
    top = base + wall_h
    mid = (w - 1) // 2
    L, R = -oh_x, w - 1 + oh_x
    zg_front = -1 if jetty else 0
    zg_back = d if jetty else d - 1

    def ry(x):  # x 열의 지붕 계단 높이
        return top + 1 + (x - L if x <= mid else R - x)

    # 기초 + 바닥
    for x in range(w):
        for z in range(d):
            edge = x in (0, w - 1) or z in (0, d - 1)
            for y in range(0, base + 1):
                if edge or y < base:
                    b.set(x, y, z, b.pick(mats["found"]))
            if not edge:
                b.set(x, base, z, mats["floor"])

    # 벽 채움 (지붕 바로 아래까지)
    for x in range(w):
        for z in range(d):
            if not (x in (0, w - 1) or z in (0, d - 1)):
                continue
            gable_side = z in (0, d - 1)
            y_max = (top if (jetty and gable_side) else ry(x) - 1)
            if gable_side and x == mid and not jetty:
                y_max = ry(x) - 2
            for y in range(base + 1, y_max + 1):
                if log_walls and y <= top:
                    log(b, x, y, z, mats["wall"], "z" if x in (0, w - 1) and not gable_side else "x")
                else:
                    b.set(x, y, z, mats["wall"] if y <= top else mats["gable"])

    # 들보 (벽 꼭대기 가로재) + 기둥
    for x in range(w):
        for z in (0, d - 1):
            log(b, x, top, z, mats["beam"], "x")
    for z in range(d):
        for x in (0, w - 1):
            log(b, x, top, z, mats["beam"], "z")
    posts = [(0, 0), (w - 1, 0), (0, d - 1), (w - 1, d - 1)]
    posts += [(x, z) for x in (0, w - 1) for z in range(4, d - 1, 4)]
    for x, z in posts:
        for y in range(base + 1, top + 1):
            log(b, x, y, z, mats["post"], "y")

    # 통나무집 모서리: 층마다 번갈아 튀어나온 통나무 끝
    if corner_notches:
        for (cx, cz) in [(0, 0), (w - 1, 0), (0, d - 1), (w - 1, d - 1)]:
            sx = -1 if cx == 0 else 1
            sz = -1 if cz == 0 else 1
            for y in range(base + 1, top + 1):
                if (y - base) % 2:
                    log(b, cx + sx, y, cz, mats["wall"], "x")
                else:
                    log(b, cx, y, cz + sz, mats["wall"], "z")

    # 돌출 박공 (2층 박공면이 1칸 앞으로 나온 구조) + 받침 계단
    if jetty:
        for zg, face in ((zg_front, "south"), (zg_back, "north")):
            for x in range(w):
                log(b, x, top, zg, mats["beam"], "x")
                for y in range(top + 1, ry(x) if x != mid else ry(x) - 1):
                    b.set(x, y, zg, mats["gable"])
                if x % 2 == 0:
                    stairs(b, x, top - 1, zg, mats["roof"], face, "top")

    # 지붕
    for x in range(L, R + 1):
        for z in range(-oh_z, d + oh_z):
            if x < mid:
                stairs(b, x, ry(x), z, mats["roof"], "east")
            elif x > mid:
                stairs(b, x, ry(x), z, mats["roof"], "west")
            else:
                b.set(x, ry(x) - 1, z, mats["ridge"])
                slab(b, x, ry(x), z, mats["roof"])
    if flare:  # 처마 끝을 반블록으로 한 칸 더 빼서 부드럽게 휘는 지붕선
        for z in range(-oh_z, d + oh_z):
            slab(b, L - 1, top + 1, z, mats["roof"])
            slab(b, R + 1, top + 1, z, mats["roof"])

    return dict(top=top, mid=mid, ry=ry, L=L, R=R)


def chimney(b, x, z, y0, y_top, mix):
    for y in range(y0, y_top + 1):
        b.set(x, y, z, b.pick(mix))
    b.set(x, y_top + 1, z, "campfire", lit="true", signal_fire="false", facing="north", waterlogged="false")


def log_pile(b, x0, z0, length, height, along, mat="spruce_log"):
    """눕힌 통나무 더미. along 방향으로 length칸, 높이 height칸."""
    for i in range(length):
        for y in range(height):
            x, z = (x0 + i, z0) if along == "x" else (x0, z0 + i)
            log(b, x, y, z, mat, along)


def hang_lantern(b, x, z, y_lantern, y_ceiling):
    """y_ceiling 블록 아래로 울타리를 늘어뜨려 y_lantern 높이에 랜턴을 단다."""
    for y in range(y_lantern + 1, y_ceiling):
        b.set(x, y, z, "spruce_fence")
    lantern(b, x, y_lantern, z, hanging=True)


# ---------------------------------------------------------------- 건물들

COBBLE_MIX = [("cobblestone", 6), ("mossy_cobblestone", 3)]
STONE_MIX = [("stone_bricks", 5), ("cobblestone", 3), ("mossy_stone_bricks", 2), ("mossy_cobblestone", 1)]


def starter_cabin():
    b = Build("woodhaven_01_starter_cabin", "우드헤이븐 01 - 첫 오두막",
              "7x9 개척기 오두막. 초반 재료(가문비, 조약돌)만 사용.", seed=11)
    w, d = 7, 9
    m = dict(found=COBBLE_MIX, floor="spruce_planks", wall="spruce_planks", gable="spruce_planks",
             beam="stripped_spruce_log", post="spruce_log", roof="spruce", ridge="spruce_planks")
    g = gable_house(b, w, d, wall_h=4, mats=m, flare=True)
    top, mid = g["top"], g["mid"]
    door(b, mid, 1, 0, "south")
    window(b, "west", 6, 2, 3, 0)
    window(b, "east", 2, 2, 3, w - 1)
    window(b, "north", mid, top + 2, top + 2, 0, shutters=False, flowerbed=False)  # 다락 박공창
    window(b, "south", mid, 2, 3, d - 1, flowerbed=False)
    # 현관 포치 (5x2) + 계단
    b.fill(mid - 2, 0, -2, mid + 2, 0, -1, "spruce_planks")
    for x in (mid - 2, mid + 2):
        b.fill(x, 1, -2, x, 3, -2, "spruce_fence")
        b.set(x, 1, -1, "spruce_fence")
    for x in range(mid - 2, mid + 3):
        for z in (-2, -1):
            slab(b, x, 4, z, "spruce")
    lantern(b, mid + 1, 3, -2, hanging=True)
    for x in range(mid - 1, mid + 2):
        stairs(b, x, 0, -3, "spruce", "north")
    # 굴뚝 (동쪽 벽 바깥) + 장작 더미
    chimney(b, w, d - 2, 0, top + 4, COBBLE_MIX)
    log_pile(b, w, 5, 2, 2, "z")
    b.set(w, 0, d - 1, "barrel", facing="up", open="false")
    # 실내 조명: 용마루에서 울타리로 매단 랜턴
    hang_lantern(b, mid, d // 2, top, g["ry"](mid) - 1)
    return b


def main_house(light_walls=False):
    suffix = "_light" if light_walls else ""
    title = "우드헤이븐 02 - 본집" + (" (밝은 벽)" if light_walls else "")
    b = Build("woodhaven_02_main_house" + suffix, title,
              "11x13 본집. 석재 2단 기초, 돌출 박공, 짙은 참나무 지붕, 2층 다락.", seed=22)
    w, d = 11, 13
    wall = "birch_planks" if light_walls else "spruce_planks"
    m = dict(found=STONE_MIX, floor="spruce_planks", wall=wall, gable=wall,
             beam="stripped_spruce_log", post="spruce_log", roof="dark_oak", ridge="dark_oak_planks")
    g = gable_house(b, w, d, wall_h=5, mats=m, base=1, oh_x=1, oh_z=2, flare=True, jetty=True)
    top, mid, base = g["top"], g["mid"], 1
    door(b, mid, base + 1, 0, "south")
    # 1층 창
    for z in (3, d - 4):
        window(b, "west", z, base + 2, base + 3, 0, flower_y=0)
    window(b, "east", 3, base + 2, base + 3, w - 1, flower_y=0)
    window(b, "east", d - 3, base + 2, base + 3, w - 1, flower_y=0, flowerbed=False)
    window(b, "north", mid - 3, base + 2, base + 3, 0, flowerbed=False)
    window(b, "north", mid + 3, base + 2, base + 3, 0, flowerbed=False)
    window(b, "south", mid, base + 2, base + 3, d - 1, flowerbed=False)
    # 2층 박공창 (돌출면)
    for x in (mid - 2, mid, mid + 2):
        window(b, "north", x, top + 2, top + 2, -1, shutters=False, flowerbed=False)
        window(b, "south", x, top + 2, top + 2, d, shutters=False, flowerbed=False)
    # 2층 다락 바닥 + 사다리
    b.fill(1, top, 1, w - 2, top, d - 2, "spruce_planks")
    for y in range(base + 1, top + 1):
        b.set(1, y, d - 2, "ladder", facing="east", waterlogged="false")
    # 현관 포치 (5x3, 돌출 박공 아래에서 앞으로) + 2단 계단
    b.fill(mid - 2, 0, -3, mid + 2, 0, -1, "cobblestone")
    b.fill(mid - 2, base, -3, mid + 2, base, -1, "spruce_planks")
    for x in (mid - 2, mid + 2):
        b.fill(x, base + 1, -3, x, top - 1, -3, "spruce_fence")
        b.fill(x, base + 1, -2, x, base + 1, -2, "spruce_fence")
    for x in range(mid - 2, mid + 3):
        for z in (-3, -2):
            slab(b, x, top - 1, z, "dark_oak")
    lantern(b, mid - 1, top - 2, -3, hanging=True)
    lantern(b, mid + 1, top - 2, -3, hanging=True)
    for x in range(mid - 1, mid + 2):
        stairs(b, x, base, -4, "spruce", "north")
        stairs(b, x, 0, -5, "spruce", "north")
        b.set(x, 0, -4, "cobblestone")
    # 굴뚝 (동쪽 벽 바깥, 용마루 높이까지)
    chimney(b, w, d // 2, 0, g["ry"](mid) - 1, STONE_MIX)
    b.set(w, 0, d // 2 + 1, "barrel", facing="up", open="false")
    log_pile(b, 1, d, 3, 2, "x")
    # 조명: 1층은 다락 바닥 아래, 2층은 용마루에서
    lantern(b, mid, top - 1, 4, hanging=True)
    lantern(b, mid, top - 1, d - 5, hanging=True)
    hang_lantern(b, mid, d // 2, top + 2, g["ry"](mid) - 1)
    return b


def lumberjack_lodge():
    b = Build("woodhaven_03_lumberjack_lodge", "우드헤이븐 03 - 벌목꾼 숙소",
              "7x9 통나무집. 가로 통나무 벽, 튀어나온 모서리, 반층 다락.", seed=33)
    w, d = 7, 9
    m = dict(found=COBBLE_MIX, floor="spruce_planks", wall="spruce_log", gable="spruce_planks",
             beam="stripped_spruce_log", post="stripped_spruce_log", roof="spruce", ridge="spruce_planks")
    g = gable_house(b, w, d, wall_h=6, mats=m, flare=False, log_walls=True, corner_notches=True)
    top, mid = g["top"], g["mid"]
    door(b, mid, 1, 0, "south")
    window(b, "west", 2, 2, 2, 0, flowerbed=False)
    window(b, "west", 6, 2, 2, 0, flowerbed=False)
    window(b, "east", 2, 2, 2, w - 1, flowerbed=False)
    window(b, "east", 6, 5, 5, w - 1, shutters=False, flowerbed=False)
    window(b, "north", mid, top + 2, top + 2, 0, shutters=False, flowerbed=False)
    window(b, "south", mid, 5, 5, d - 1, shutters=False, flowerbed=False)
    # 반층 다락 (뒤쪽 절반) + 사다리
    b.fill(1, 4, d // 2, w - 2, 4, d - 2, "spruce_planks")
    for y in range(1, 5):
        b.set(1, y, d // 2 - 1, "ladder", facing="east", waterlogged="false")
    # 문 위 작은 차양 + 디딤돌
    for x in range(mid - 1, mid + 2):
        stairs(b, x, 3, -1, "spruce", "south")
        stairs(b, x, 0, -1, "spruce", "north")
    lantern(b, mid + 1, 2, -1, hanging=True)
    # 굴뚝, 장작 더미(서쪽 처마 아래), 장작 패는 그루터기
    chimney(b, w + 1, 5, 0, top + 4, COBBLE_MIX)
    b.set(w, 1, 5, "cobblestone")  # 굴뚝과 벽 연결
    b.set(w, 2, 5, "cobblestone")
    log_pile(b, -2, 2, 5, 3, "z")
    log(b, w + 1, 0, 1, "stripped_spruce_log", "y")  # 그루터기
    log(b, w + 2, 0, 2, "spruce_log", "x")
    log(b, w + 3, 0, 2, "spruce_log", "x")
    b.set(w + 2, 0, 0, "barrel", facing="up", open="false")
    hang_lantern(b, mid, 2, 3, g["ry"](mid) - 1)
    lantern(b, mid, 5, d - 3, hanging=False)  # 다락 바닥 위
    return b


def fishing_hut():
    b = Build("woodhaven_04_fishing_hut", "우드헤이븐 04 - 낚시 오두막",
              "5x7 물가 오두막 + 부두 데크. 기둥은 물 깊이에 맞춰 연장.", seed=44)
    w, d = 5, 7
    m = dict(found=[("spruce_planks", 1)], floor="spruce_planks", wall="spruce_planks", gable="spruce_planks",
             beam="stripped_spruce_log", post="spruce_log", roof="spruce", ridge="spruce_planks")
    g = gable_house(b, w, d, wall_h=3, mats=m, flare=False)
    top, mid = g["top"], g["mid"]
    door(b, mid, 1, 0, "south")
    window(b, "west", 3, 2, 2, 0, flowerbed=False)
    window(b, "east", 3, 2, 2, w - 1, flowerbed=False)
    window(b, "south", mid, 2, 2, d - 1, shutters=False, flowerbed=False)
    # 앞쪽 부두 데크 7x4
    b.fill(-1, 0, -4, w, 0, -1, "spruce_planks")
    # 물속 기둥 (집 모서리 + 데크 끝)
    for x, z in [(0, 0), (w - 1, 0), (0, d - 1), (w - 1, d - 1), (-1, -4), (w, -4), (-1, -1), (w, -1)]:
        for y in (-2, -1):
            log(b, x, y, z, "spruce_log", "y")
    # 난간 (정면 가운데는 배 대는 곳이라 비움)
    for z in range(-4, 0):
        b.set(-1, 1, z, "spruce_fence")
        b.set(w, 1, z, "spruce_fence")
    for x in range(-1, w + 1):
        if abs(x - mid) > 1:
            b.set(x, 1, -4, "spruce_fence")
    lantern(b, -1, 2, -4, hanging=False)
    lantern(b, w, 2, -4, hanging=False)
    b.set(w - 1, 1, -2, "barrel", facing="up", open="false")
    b.set(w - 1, 1, -3, "barrel", facing="up", open="false")
    stairs(b, 0, 1, -2, "spruce", "east")  # 벤치
    hang_lantern(b, mid, d // 2, top, g["ry"](mid) - 1)
    return b


# ---------------------------------------------------------------- 후처리 / 출력

def connect_thin(b):
    """펜스와 판유리의 연결 상태를 이웃 블록에 맞춰 정리한다."""
    for (x, y, z), (bid, props) in list(b.b.items()):
        if bid not in ("spruce_fence", "glass_pane", "iron_bars"):
            continue
        new = dict(props)
        for side, (dx, dz) in OUTWARD.items():
            nb = b.get(x + dx, y, z + dz)
            joins = nb == bid or (nb is not None and nb not in THIN)
            new[side] = "true" if joins else "false"
        if bid in ("spruce_fence", "iron_bars"):
            new["waterlogged"] = "false"
        b.b[(x, y, z)] = (bid, new)


def save_litematic(b):
    xs, ys, zs = zip(*b.b)
    x0, y0, z0 = min(xs), min(ys), min(zs)
    W, H, Ln = max(xs) - x0 + 1, max(ys) - y0 + 1, max(zs) - z0 + 1
    reg = Region(0, 0, 0, W, H, Ln)
    for (x, y, z), (bid, props) in b.b.items():
        reg[x - x0, y - y0, z - z0] = BlockState("minecraft:" + bid, **props)
    schem = Schematic(name=b.title, author="Woodhaven", description=b.description,
                      regions={b.name: reg}, mc_version=MC_DATA_VERSION)
    path = OUT / f"{b.name}.litematic"
    schem.save(str(path))
    return path, (W, H, Ln), (x0, y0, z0)


# 원목 환산 (판자 1 = 원목 1/4). 대략적인 채집 목표용.
PLANK_COST = {"planks": 1, "stairs": 1.5, "slab": 0.5, "fence": 5 / 3, "trapdoor": 3, "door": 2, "barrel": 7}


def materials(b):
    c = Counter()
    for bid, props in b.b.values():
        if bid.endswith("_door") and props.get("half") == "upper":
            continue
        c[bid] += 1
    logs = Counter()
    for bid, n in c.items():
        for wood in ("spruce", "dark_oak", "birch"):
            if bid.startswith(wood + "_") or bid.startswith("stripped_" + wood):
                if bid.endswith("_log"):
                    logs[wood] += n
                else:
                    kind = bid[len(wood) + 1:]
                    logs[wood] += PLANK_COST.get(kind, 0) * n / 4
        if bid == "barrel":
            logs["spruce"] += 7 * n / 4
        if bid == "ladder":
            logs["spruce"] += 7 / 6 * n / 4
    return c, {k: round(v) for k, v in logs.items()}


def main():
    builds = [starter_cabin(), main_house(), main_house(light_walls=True), lumberjack_lodge(), fishing_hut()]
    report = {}
    for b in builds:
        connect_thin(b)
        path, size, origin = save_litematic(b)
        c, logs = materials(b)
        report[b.name] = dict(title=b.title, size=size, origin=origin, materials=dict(c.most_common()), logs=logs)
        print(f"{path.name}: size {size}, blocks {sum(c.values())}, logs {logs}")
        if "--preview" in sys.argv:
            from preview import render
            render(b, OUT / "previews" / f"{b.name}.png")
    (OUT / "materials.json").write_text(json.dumps(report, ensure_ascii=False, indent=1), encoding="utf-8")


if __name__ == "__main__":
    main()
