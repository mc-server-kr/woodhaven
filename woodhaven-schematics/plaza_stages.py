"""광장 발전 2~4단계 구조물 → structures/plaza_stage2.json, plaza_stage3.json, plaza_stage4.json.

마을 목표를 하나 달성할 때마다 플러그인(PlazaStages)이 다음 단계를 자동으로 짓는다. 1단계는 지금 광장 그대로.
단계마다 앞 단계 결과 위에 짓는다. 상점 건물은 단계마다 헐고 더 크게, 그리고 바깥으로 물러나 다시 짓는다
(상인·상점 간판도 함께 옮긴다). 광장은 단계마다 넓어지고, 가운데는 비우고 장식은 가장자리로 보낸다.
  2단계 성장한 광장: 북쪽 상점 3채 → 폭 13~17칸 2층, 바퀴살 바닥(반지름 16), 2단 분수, 남쪽 석조 정문, 게시판 아치
  3단계 번성한 무역항: 북쪽 줄 6칸·서쪽 줄 3칸·동쪽 줄 2~3칸 물러남, 광장 전부 포장(원 반지름 20), 북쪽 아케이드,
                       큰 3단 분수, 가장자리 쌍가로등, 남동쪽 부두·창고·잔교 3개·크레인, 등대, 커진 사냥터 배
  4단계 우드헤이븐 중심항: 북쪽 줄 12칸·서쪽 줄 6칸·동쪽 줄 4~6칸 물러남(원 반지름 24), 모든 상점 3층 + 발코니,
                          석공 건물 시계탑, 가장자리 꽃나무 화단·깃발 줄·가로등, 정문 지붕, 무역선, 갤리온 사냥터 배

광장 원점 (2006, 63, 436) 기준 로컬 좌표 (y=0 광장 바닥, 호수 물 높이 = -1).
상자 단위로 통째로 비우지 않는다: 헐어 낼 앞 단계 건물 블록과 새 건물 자리의 풀·나무만 공기로 바꾼다.
플레이어 건물(PROTECT)과 설계도에 없는 인공 블록은 건드리지 않는다. 물속 기둥은 fills 로 호수 바닥까지 채운다.
npc_mode=listed 라서 이 단계에서 다시 세우는 상점의 상인만 지우고 같은 자리에 새로 세운다.

실행: uv run --with nbtlib --with numpy --with pillow --with litemapy python plaza_stages.py [--live]
  기본은 테스트 서버에만 쓴다. --live 를 주면 실제 서버 structures 에도 쓴다 (본섭 적용 때만).
  previews/plaza_stage{1..4}.png: 실제 월드 + 단계 구조물을 남쪽에서 내려다본 그림
"""
import json
import math
import pickle
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "tools"))

from build_woodhaven import Build, connect_thin, lantern, log, slab, stairs  # noqa: E402
from market_plaza import BUILDINGS, YAW, rotate  # noqa: E402
from hunter_lodge import hunter_lodge as old_hunter  # noqa: E402
import grand  # noqa: E402
import hunt_ship  # noqa: E402
import world_blocks  # noqa: E402

ORIGIN = (2006, 63, 436)
LIVE_WORLD = Path(r"C:\Users\junmi\WoodhavenServer\woodhaven")
CX, CZ, R = 14, 29, 16  # 분수 중심, 원형 광장 반지름
HERE = Path(__file__).resolve().parent
SNAP = HERE / "previews" / "plaza_world_snapshot.pkl"
BOX = (-40, -24, -45, 95, 45, 85)  # 읽어 올 범위: 로컬 x0, y0, z0, x1, y1, z1
# 플레이어 건물 (x0, z0, x1, z1): 이 안에는 아무것도 놓거나 지우지 않는다
PROTECT = [(-16, 3, -6, 10),   # 북서쪽 풀밭 (마법부여·화톳불 공간)
           (-12, 0, -12, 0)]   # 목재상 앞 모루 기둥
ISLANDS = [(-4, 6), (29, 13), (29, 43), (-4, 42), (-4, 20)]  # 광장 풀밭의 나무 섬

# 상인 자리 (실제 월드): 상점 → (돌린 횟수 k, 상인 블록 x, z). k=2 정면 남쪽, k=1 정면 동쪽, k=3 정면 서쪽
SHOPS = {"lumber": (2, -7, -3), "mason": (2, 12, -3), "garden": (2, 30, -3),
         "smith": (1, -9, 18), "librarian": (1, -9, 30), "hunter": (1, -10, 42),
         "miner": (3, 34, 8), "dyer": (3, 33, 37), "fisher": (3, 63, 29)}


def world():
    """실제 서버 월드의 광장 일대 블록 {(lx, ly, lz): "minecraft:..."}. 한 번 읽으면 스냅숏으로 저장"""
    if SNAP.exists() and "--reread" not in sys.argv:
        return pickle.loads(SNAP.read_bytes())
    x0, y0, z0, x1, y1, z1 = BOX
    raw = world_blocks.load_blocks(LIVE_WORLD, ORIGIN[0] + x0, ORIGIN[1] + y0, ORIGIN[2] + z0,
                                   ORIGIN[0] + x1, ORIGIN[1] + y1, ORIGIN[2] + z1)
    w = {(x - ORIGIN[0], y - ORIGIN[1], z - ORIGIN[2]): s for (x, y, z), s in raw.items()}
    SNAP.parent.mkdir(exist_ok=True)
    SNAP.write_bytes(pickle.dumps(w))
    return w


def state(bid, props):
    return "minecraft:" + bid + ("[" + ",".join(f"{k}={v}" for k, v in sorted(props.items())) + "]" if props else "")


def bare(s):
    return s.split("[")[0].replace("minecraft:", "") if s else "air"


PLANTS = ("short_grass", "tall_grass", "fern", "poppy", "dandelion", "oxeye_daisy", "cornflower", "tulip", "allium",
          "azure_bluet", "lily_of_the_valley", "leaf_litter", "wildflowers", "bush", "petals", "sweet_berry",
          "dead_bush", "orchid", "peony", "lilac", "rose_bush", "sunflower")
TERRAIN = {"grass_block", "dirt", "coarse_dirt", "rooted_dirt", "podzol", "stone", "andesite", "diorite", "granite",
           "gravel", "sand", "clay", "moss_block", "tuff", "coal_ore", "copper_ore", "iron_ore", "snow"}


def natural(name):
    """풀·꽃·나무(잎)·땅 — 건물 자리에서 치워도 되는 것"""
    return name in TERRAIN or plant(name) or "leaves" in name or name in ("vine", "moss_carpet") or "mushroom" in name


def plant(name):
    return any(k in name for k in PLANTS)


def protected(x, z):
    return any(b[0] <= x <= b[2] and b[1] <= z <= b[3] for b in PROTECT)


def dist(x, z):
    return math.hypot(x - CX, z - CZ)


# ---------------------------------------------------------------- 상점 건물 (단계마다 다시 짓는다)

OWNED = {}  # 상점 → {자리: 블록 상태}  지금 서 있는 그 상점 건물 (y>=1)


def init_owned():
    """1단계(지금) 상점 건물: market_plaza·hunter_lodge 설계도를 실제 자리로 옮긴 것"""
    for make, sid, k, mp in BUILDINGS:
        b, w, d, _, _ = make()
        connect_thin(b)
        tl = mp(w, d)
        OWNED[sid] = {(tl(x, z)[0], y, tl(x, z)[1]): state(*rotate(bid, props, k))
                      for (x, y, z), (bid, props) in b.b.items() if y >= 1}
    ob = old_hunter(side_extras=False)[0]
    connect_thin(ob)
    tf = lambda x, z: (-9 - z, 36 + x)
    OWNED["hunter"] = {(tf(x, z)[0], y, tf(x, z)[1]): state(*rotate(bid, props, 1))
                       for (x, y, z), (bid, props) in ob.b.items() if y >= 1}
    OWNED["huntship"] = {p: state(bid, props) for p, (bid, props) in hunt_ship.old_ship().b.items()}


def mapping(k, c1, c2):
    """생성 좌표 → 로컬. k=2: (c1-x, c2-z), k=1: (c1-z, c2+x), k=3: (c1+z, c2-x)"""
    if k == 2:
        return lambda x, z: (c1 - x, c2 - z)
    if k == 1:
        return lambda x, z: (c1 - z, c2 + x)
    return lambda x, z: (c1 + z, c2 - x)


def shop_frame(shop, lo, hi, front=None):
    """정면 폭 lo..hi(북쪽 줄은 x, 서·동쪽 줄은 z), 정면 벽 좌표 front(없으면 1단계 자리)로 지을 때의
    (변환, nx, w, 상인 자리). 상인은 판매창 바로 안쪽, 옆 방향 좌표는 1단계와 같다"""
    k, ax, az = SHOPS[shop]
    w = hi - lo + 1
    if k == 2:
        front = az + 1 if front is None else front
        return mapping(2, hi, front), hi - ax, w, (ax, front + 1)
    if k == 1:
        front = ax + 1 if front is None else front
        return mapping(1, front, lo), az - lo, w, (front + 1, az)
    front = ax - 1 if front is None else front
    return mapping(3, front, hi), hi - az, w, (front - 1, az)


KNOWN = set()  # 설계도로 아는 블록 자리 (1단계 설계도 + 앞 단계들) — 나무 베기에서 건물 원목을 빼려고


def shop_sign(shop, npc):
    """상점 이름 기둥: 상인에서 정면으로 3칸, 옆으로 3칸 (판매창을 가리지 않게). (Build, 표지판)"""
    k = SHOPS[shop][0]
    out, side, rot = {2: ((0, 1), (1, 0), "0"), 1: ((1, 0), (0, 1), "12"), 3: ((-1, 0), (0, -1), "4")}[k]
    x, z = npc[0] + out[0] * 3 + side[0] * 3, npc[1] + out[1] * 3 + side[1] * 3
    if shop == "fisher":  # 어부는 오두막 안쪽 깊이 서 있어서 부두 마루 위에 세운다
        x, z = 56, 27
    b = Build(f"sign_{shop}", "", "")
    for y in (1, 2):
        log(b, x, y, z, "stripped_dark_oak_log", "y")
    b.set(x, 3, z, "spruce_sign", rotation=rot, waterlogged="false")
    return b, ([x, 3, z], ["", f"[ {SHOP_SIGN[shop]} ]", " · ".join(TITLES[shop][1:]), ""])


class Stage:
    def __init__(self, n, title, cur):
        self.n, self.title, self.cur = n, title, cur
        self.site = Build(f"plaza_stage{n}", title, "", seed=400 + n)
        self.air = set()        # (x, y, z, 원래 블록 상태 또는 None=무엇이든): 공기로 바꿀 자리
        self.fills = []         # 물속 기둥·섬 바닥
        self.signs = []
        self.npcs = []
        self.trees = set()      # 베어 낸 나무 자리 (새 블록으로 덮어도 된다)
        self.npc_at = {}        # 이 단계에서 옮긴 상인 자리 (간판용)

    def post(self, x, z, block="minecraft:spruce_log[axis=y]", top=-1):
        """물 위 구조물 기둥: (x, top, z)부터 아래로 호수 바닥까지 (땅이면 채우지 않는다)"""
        self.fills.append({"box": [x, z, x, z], "top": top, "depth": 40, "block": block})

    def put(self, tl, k, b, dy=0):
        """생성 좌표 Build 를 돌려서 (dy 만큼 올려) 이 단계에 놓는다. 놓은 자리 {pos: state}"""
        connect_thin(b)
        new = {}
        for (x, y, z), (bid, props) in b.b.items():
            lx, lz = tl(x, z)
            rb, rp = rotate(bid, props, k)
            self.site.set(lx, y + dy, lz, rb, **rp)
            new[(lx, y + dy, lz)] = state(rb, rp)
        return new

    def layer(self, key, b):
        """장식 묶음(key)을 이 단계 것으로 바꾼다: 앞 단계의 같은 묶음 중 이번에 없는 블록은 헌다"""
        new = self.put(lambda x, z: (x, z), 0, b)
        for pos, s0 in OWNED.get(key, {}).items():
            if pos not in new:
                self.air.add((*pos, s0))
        OWNED[key] = new
        return new

    def clear_trees(self, new):
        """새 건물 부피에 걸친 나무는 통째로 벤다 (원목에서 이어진 원목·잎, 설계도 원목은 빼고)"""
        xs = [p[0] for p in new]
        zs = [p[2] for p in new]
        ytop = max(p[1] for p in new) + 1
        tree = lambda p: p not in KNOWN and p in self.cur and (
            bare(self.cur[p]).endswith("_log") or "leaves" in bare(self.cur[p]))
        seeds = [p for p in self.cur if min(xs) <= p[0] <= max(xs) and min(zs) <= p[2] <= max(zs)
                 and 1 <= p[1] <= ytop and tree(p) and bare(self.cur[p]).endswith("_log")]
        seen = set(seeds)
        todo = list(seeds)
        while todo:
            x, y, z = todo.pop()
            for dx in (-1, 0, 1):
                for dy in (-1, 0, 1):
                    for dz in (-1, 0, 1):
                        q = (x + dx, y + dy, z + dz)
                        if q not in seen and q[1] >= 0 and tree(q) and abs(q[0] - x) + abs(q[2] - z) <= 2 \
                                and min(xs) - 9 <= q[0] <= max(xs) + 9 and min(zs) - 9 <= q[2] <= max(zs) + 9:
                            seen.add(q)
                            todo.append(q)
        for p in seen:
            self.air.add((*p, self.cur[p]))
        self.trees |= seen

    def clear_nature(self, new):
        """새 건물 부피 안의 풀·나무·흙 (새 블록이 없는 칸)을 비운다"""
        xs = [p[0] for p in new]
        zs = [p[2] for p in new]
        ytop = max(p[1] for p in new)
        for (x, y, z), s in self.cur.items():
            if min(xs) <= x <= max(xs) and min(zs) <= z <= max(zs) and 1 <= y <= ytop + 1 and (x, y, z) not in new:
                if natural(bare(s)):
                    self.air.add((x, y, z, s))

    def huntship(self, stage):
        """사냥터 출항선을 헐고 더 큰 배로 다시 짓는다 (물 밑 옛 선체 자리는 물로)"""
        new = self.put(lambda x, z: (x, z), 0, hunt_ship.grand_ship(stage))
        for (x, y, z), s0 in OWNED["huntship"].items():
            if (x, y, z) in new:
                continue
            if y <= -1:
                self.site.set(x, y, z, "water", level="0")
            else:
                self.air.add((x, y, z, s0))
        OWNED["huntship"] = new
        self.signs.append((list(hunt_ship.SIGN), hunt_ship.SIGN_LINES))

    def shop(self, shop, lo, hi, d, floors, title, front=None, **kw):
        """상점을 헐고 (정면 front 로 물러나) 다시 짓는다. 상인과 상점 이름 기둥도 옮긴다"""
        k = SHOPS[shop][0]
        tl, nx, w, want = shop_frame(shop, lo, hi, front)
        b, npc, signs = grand.house(shop, w, d, floors, nx, title, **kw)
        grand.props(b, shop, w, d, nx)
        new = self.put(tl, k, b)
        for pos, s0 in OWNED.get(shop, {}).items():
            if pos not in new:
                self.air.add((*pos, s0))
        self.clear_trees(new)
        self.clear_nature(new)
        for (x, y, z) in new:  # 물 위로 나간 바닥: 테두리 2칸마다 기둥
            if y == 0 and "water" in bare(self.cur.get((x, -1, z))) and (x + z) % 2 == 0:
                self.post(x, z)
        OWNED[shop] = {p: s for p, s in new.items() if p[1] >= 1}
        lx, lz = tl(npc[0], -1)  # 상인은 판매창 앞 바깥 (찾기 쉽고 바로 클릭)
        assert (lx, lz) == want, (shop, lx, lz, want)
        self.npcs.append({"shop": shop, "pos": [lx, 1, lz], "yaw": YAW[k]})
        self.npc_at[shop] = (lx, lz)
        ix, iz = tl(npc[0], 1)  # 이름 기둥은 1단계처럼 판매창 안쪽 자리를 기준으로
        sb, sg = shop_sign(shop, (ix, iz))
        self.layer("sign:" + shop, sb)
        self.signs.append(sg)
        for p, lines in signs:
            sx, sz = tl(p[0], p[2])
            self.signs.append(([sx, p[1], sz], lines))
        return new


# ---------------------------------------------------------------- 작은 부품

def lamp(site, x, z, h=2):
    """작은 가로등: 가문비 울타리 기둥 + 꼭대기 랜턴"""
    for y in range(1, h + 1):
        site.set(x, y, z, "spruce_fence")
    lantern(site, x, h + 1, z, hanging=False)


def double_lamp(site, x, z, along="x"):
    """쌍가로등: 짙은 참나무 기둥 4칸 + 양팔에 매단 랜턴 + 꼭대기 랜턴"""
    for y in range(1, 4):
        log(site, x, y, z, "stripped_dark_oak_log", "y")
    site.set(x, 4, z, "spruce_fence")
    lantern(site, x, 5, z, hanging=False)
    for d in (-1, 1):
        ax, az = (x + d, z) if along == "x" else (x, z + d)
        site.set(ax, 4, az, "spruce_fence")
        lantern(site, ax, 3, az, hanging=True)


def free(st, x, z, h):
    """(x, 1..h, z) 에 실제 월드·이 단계 블록이 없는지 (풀은 괜찮다)"""
    for y in range(1, h + 1):
        c = st.cur.get((x, y, z))
        if (c and not plant(bare(c))) or (x, y, z) in st.site.b:
            return False
    return not protected(x, z)


def pane_x(site, x0, x1, z, ys, colors):
    for i, x in enumerate(range(x0, x1 + 1)):
        site.set(x, ys[i], z, f"{colors[i % len(colors)]}_stained_glass_pane", east="true", west="true",
                 north="false", south="false", waterlogged="false")


def pane_z(site, z0, z1, x, ys, colors):
    for i, z in enumerate(range(z0, z1 + 1)):
        site.set(x, ys[i], z, f"{colors[i % len(colors)]}_stained_glass_pane", north="true", south="true",
                 east="false", west="false", waterlogged="false")


def sag(n, hi, lo):
    """길이 n 줄의 높이 목록: 양 끝 hi, 가운데 lo (가운데가 처진 줄)"""
    return [hi if (i < n // 4 or i >= n - n // 4) else lo for i in range(n)]


def pole(site, x, z, h):
    for y in range(1, h + 1):
        site.set(x, y, z, "spruce_fence")
    lantern(site, x, h + 1, z, hanging=False)


def stall(s, x0, z0, goods, colors=("red_wool", "white_wool")):
    """4x3 줄무늬 노점: 기둥 4개, 양털 줄무늬 지붕, 북쪽 매대"""
    x1, z1 = x0 + 3, z0 + 2
    for x in (x0, x1):
        for z in (z0, z1):
            for y in (1, 2):
                s.set(x, y, z, "spruce_fence")
    for x in range(x0, x1 + 1):
        for z in range(z0 - 1, z1 + 1):
            s.set(x, 3, z, colors[(x - x0) % 2])
    for i, x in enumerate((x0 + 1, x0 + 2)):
        g = goods[i % len(goods)]
        s.set(x, 1, z0, g, **{"hay_block": {"axis": "y"}, "barrel": {"facing": "up", "open": "false"}}.get(g, {}))


def pier(st, x0, x1, z0, z1, lamps=True):
    """남쪽으로 뻗은 잔교 (x0..x1 폭, z0..z1). 양옆 울타리, 기둥, 끝 랜턴"""
    s = st.site
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            s.set(x, 0, z, "spruce_planks" if (z - z0) % 5 else "stripped_spruce_log", **({} if (z - z0) % 5 else {"axis": "x"}))
    for z in range(z0, z1 + 1):
        s.set(x0 - 1, 1, z, "spruce_fence")
        s.set(x1 + 1, 1, z, "spruce_fence")
        if (z - z0) % 3 == 1:
            st.post(x0, z)
            st.post(x1, z)
    for x in range(x0 - 1, x1 + 2):
        s.set(x, 1, z1 + 1, "spruce_fence")
        s.set(x, 0, z1 + 1, "spruce_planks")
        st.post(x, z1 + 1)
    if lamps:
        for z in range(z0 + 3, z1 + 2, 4):
            lantern(s, x0 - 1, 2, z, hanging=False)
            lantern(s, x1 + 1, 2, z, hanging=False)
    s.set(x0, 1, z1, "barrel", facing="up", open="false")
    s.set(x1, 1, z1 - 2, "barrel", facing="up", open="false")


def ship(st, x0, zc, L=21, masts=((8, 15), (14, 12)), cabin=True):
    """범선: 뱃머리 동쪽. 길이 L (x0..x0+L-1), 폭 7. 물 높이(-1) 아래로 선체 2칸"""
    s = st.site
    HULL = "dark_oak_planks"

    def half_width(i):
        if i < 2:
            return 2
        if i > L - 6:
            return max(0, 3 - (i - (L - 6)))
        return 3

    for i in range(L):
        x = x0 + i
        hw = half_width(i)
        for dz in range(-hw, hw + 1):
            z = zc + dz
            for y in (-3, -2):
                if abs(dz) <= hw - (1 if y == -3 else 0):
                    s.set(x, y, z, HULL)
            if abs(dz) == hw:
                for y in (-1, 0, 1):
                    s.set(x, y, z, HULL if y < 1 else "stripped_dark_oak_log", **({} if y < 1 else {"axis": "x"}))
                s.set(x, 2, z, "spruce_fence")
            else:
                s.set(x, -1, z, HULL)
                s.set(x, 0, z, "spruce_planks")
    s.set(x0 + L - 1, 1, zc, HULL)
    for i in range(1, 5):  # 기움돛대
        s.set(x0 + L - 1 + i, 2 + i // 2, zc, "spruce_fence")
    if cabin:  # 선미 선실
        for i in range(0, 4):
            for dz in range(-2, 3):
                x, z = x0 + i, zc + dz
                if abs(dz) == 2 or i in (0, 3):
                    for y in (1, 2):
                        s.set(x, y, z, "spruce_planks")
                s.set(x, 3, z, "dark_oak_planks")
                if abs(dz) == 2 or i == 0:
                    s.set(x, 4, z, "spruce_fence")
        s.set(x0 + 3, 1, zc, "spruce_door", facing="east", half="lower", hinge="left", open="false", powered="false")
        s.set(x0 + 3, 2, zc, "spruce_door", facing="east", half="upper", hinge="left", open="false", powered="false")
        lantern(s, x0 + 1, 4, zc, hanging=False)
    for mo, h in masts:  # 돛대와 돛 (하양 양털, 가운데 빨간 줄)
        mx = x0 + mo
        for y in range(1, h + 1):
            log(s, mx, y, zc, "spruce_log", "y")
        for y in (h - 1, h - 6):
            for dz in range(-4, 5):
                s.set(mx, y, zc + dz, "spruce_fence")
            for yy in range(y - 4, y):
                for dz in range(-3, 4):
                    s.set(mx + 1, yy, zc + dz, "red_wool" if dz == 0 else "white_wool")
        lantern(s, mx, h + 1, zc, hanging=False)
    s.set(x0 + L - 3, 1, zc, "barrel", facing="up", open="false")
    s.set(x0 + L - 4, 1, zc + 1, "barrel", facing="up", open="false")
    s.set(x0 + 6, 1, zc - 1, "chest", facing="south", type="single", waterlogged="false")


def rowboat(s, x0, z0):
    """작은 나룻배 (3x6, 뱃머리 동쪽)"""
    for i in range(6):
        hw = 1 if 0 < i < 5 else 0
        for dz in range(-hw, hw + 1):
            s.set(x0 + i, -1, z0 + dz, "spruce_slab", type="top", waterlogged="false")
            if abs(dz) == hw and hw:
                s.set(x0 + i, 0, z0 + dz, "spruce_trapdoor", facing="north" if dz < 0 else "south", half="bottom",
                      open="true", powered="false", waterlogged="false")
    for x, f in ((x0, "west"), (x0 + 5, "east")):
        s.set(x, 0, z0, "spruce_trapdoor", facing=f, half="bottom", open="true", powered="false", waterlogged="false")
    s.set(x0 + 2, 0, z0, "spruce_slab", type="bottom", waterlogged="false")


# ---------------------------------------------------------------- 광장 부품

def radial_floor(s, R=R, zmax=43):
    """바퀴살 무늬 바닥 (분수 둘레 ~ 원 가장자리, 남쪽은 정문 앞 zmax 까지). 바닥(y=0)만 바꾼다"""
    for x in range(CX - R, CX + R + 1):
        for z in range(CZ - R, min(CZ + R, zmax) + 1):
            r = dist(x, z)
            if r <= 5.3 or r > R or protected(x, z):
                continue
            ang = math.degrees(math.atan2(z - CZ, x - CX))
            a1 = ang % 45
            perp = r * math.sin(math.radians(min(a1, 45 - a1)))  # 가장 가까운 바퀴살(45도 간격)까지 거리
            a2 = (ang + 22.5) % 45
            perp2 = r * math.sin(math.radians(min(a2, 45 - a2)))
            if r <= 6.4:
                b = "smooth_stone"
            elif r <= 7.9:
                b = "polished_diorite"
            elif r > R - 1:
                b = "chiseled_stone_bricks" if (x + z) % 4 == 0 else "stone_bricks"
            elif perp <= 1.3:
                b = "polished_diorite"
            elif any(abs(r - rr) <= 0.5 for rr in range(12, R - 2, 6)):
                b = "smooth_stone"
            elif perp2 <= 0.5 and r > 9:
                b = "polished_andesite"
            else:
                b = s.pick([("stone_bricks", 6), ("polished_andesite", 3), ("andesite", 1)])
            s.set(x, 0, z, b)


def fountain2(st):
    """2단 분수: 옛 가운데 장식을 헐고, 받침 기둥 + 중간 그릇(물) + 기둥 꼭대기 물줄기"""
    s = st.site
    for dx in (-1, 0, 1):
        for dz in (-1, 0, 1):
            for y in (2, 3, 4):
                st.air.add((CX + dx, y, CZ + dz, None))
    for x in range(CX - 4, CX + 5):
        for z in range(CZ - 4, CZ + 5):
            if dist(x, z) <= 4.4:
                for y in range(1, 7):
                    st.air.add((x, y, z, "force"))  # 옛 분수에서 흘러내리던 물
    for dx in range(-3, 4):
        for dz in range(-3, 4):
            r = math.hypot(dx, dz)
            if r <= 3.2:
                s.set(CX + dx, 2, CZ + dz, "stone_bricks")
            if 2.3 < r <= 3.2:
                slab(s, CX + dx, 3, CZ + dz, "stone_brick")
            elif r <= 2.3 and (dx, dz) != (0, 0):
                s.set(CX + dx, 3, CZ + dz, "water", level="0")
    for dx in (-1, 0, 1):
        for dz in (-1, 0, 1):
            s.set(CX + dx, 1, CZ + dz, "chiseled_stone_bricks" if dx == dz == 0 else "stone_bricks")
    for y in range(3, 6):
        s.set(CX, y, CZ, "chiseled_stone_bricks" if y == 5 else "stone_bricks")
    for (dx, dz), f in (((1, 0), "west"), ((-1, 0), "east"), ((0, 1), "north"), ((0, -1), "south")):
        stairs(s, CX + dx, 5, CZ + dz, "stone_brick", f, "top")
    s.set(CX, 6, CZ, "water", level="0")
    for dx, dz in ((3, 0), (-3, 0), (0, 3), (0, -3)):
        s.set(CX + dx, 3, CZ + dz, "chiseled_stone_bricks")
        lantern(s, CX + dx, 4, CZ + dz, hanging=False)


def fountain3(st):
    """큰 3단 분수: 수반을 반지름 6.4로 넓히고 (테두리 2칸 높이), 맨 위 3단 그릇을 올린다"""
    s = st.site
    for x in range(CX - 9, CX + 10):
        for z in range(CZ - 9, CZ + 10):
            r = dist(x, z)
            if r <= 6.4:
                if r > 4.4:  # 넓어진 물: 옛 테두리 자리
                    s.set(x, 0, z, "water", level="0")
                    s.set(x, -1, z, "water", level="0")
                    s.set(x, -2, z, "sea_lantern" if abs(r - 5.5) < 0.5 and (x - CX) * (z - CZ) == 0 else "stone_bricks")
                    st.air.add((x, 1, z, None))
                    st.air.add((x, 2, z, None))
            elif r <= 7.4:
                s.set(x, -1, z, "stone_bricks")
                s.set(x, 0, z, "stone_bricks")
                card = x == CX or z == CZ or abs(x - CX) == abs(z - CZ)
                s.set(x, 1, z, "chiseled_stone_bricks" if card else "stone_bricks")
            elif r <= 8.4:
                s.set(x, 0, z, "polished_diorite")
    for x in range(CX - 4, CX + 5):
        for z in range(CZ - 4, CZ + 5):
            if dist(x, z) <= 3.5:
                for y in range(4, 9):
                    st.air.add((x, y, z, "force"))  # 2단 분수 꼭대기에서 흘러내리던 물
    for k in range(8):  # 테두리 위 랜턴 8개
        a = math.radians(45 * k + 22.5)
        lantern(s, round(CX + 6.9 * math.cos(a)), 2, round(CZ + 6.9 * math.sin(a)), hanging=False)
    for y in (6, 7):  # 가운데 기둥 연장 + 맨 위 그릇 (3x3 바닥, 십자 물)
        s.set(CX, y, CZ, "stone_bricks")
    for dx in (-1, 0, 1):
        for dz in (-1, 0, 1):
            s.set(CX + dx, 8, CZ + dz, "chiseled_stone_bricks" if (dx, dz) == (0, 0) else "stone_bricks")
            if abs(dx) + abs(dz) == 2:
                s.set(CX + dx, 9, CZ + dz, "chiseled_stone_bricks")
                lantern(s, CX + dx, 10, CZ + dz, hanging=False)
            else:
                s.set(CX + dx, 9, CZ + dz, "water", level="0")
    for (dx, dz), f in (((1, 0), "west"), ((-1, 0), "east"), ((0, 1), "north"), ((0, -1), "south")):
        stairs(s, CX + dx, 7, CZ + dz, "stone_brick", f, "top")


def gate(st):
    """남쪽 정문: 3x3 석탑 두 개 (x 9..11, 17..19, z 44..46) + 아치 + 빨간 깃발"""
    s = st.site
    STONE = [("stone_bricks", 6), ("mossy_stone_bricks", 2), ("cracked_stone_bricks", 1)]
    wall = dict(east="none", west="none", north="none", south="none", up="true", waterlogged="false")
    for tx in (9, 17):
        for x in range(tx, tx + 3):
            for z in range(44, 47):
                s.set(x, 0, z, "stone_bricks")
                for y in range(1, 9):
                    corner = x in (tx, tx + 2) and z in (44, 46)
                    s.set(x, y, z, "polished_andesite" if corner and y in (1, 8) else s.pick(STONE))
                if (x + z) % 2 == 0 and not (x == tx + 1 and z == 45):
                    s.set(x, 9, z, "stone_brick_wall", **wall)
        s.set(tx + 1, 9, 45, "stone_bricks")
        lantern(s, tx + 1, 10, 45, hanging=False)
        for z, face in ((43, "north"), (47, "south")):
            s.set(tx + 1, 6, z, "red_wall_banner", facing=face)
    for z in (44, 45, 46):  # 아치: 통로 x 12..16, 높이 5칸
        for x in range(12, 17):
            for y in (7, 8):
                s.set(x, y, z, "chiseled_stone_bricks" if (x == 14 and y == 7 and z != 45) else s.pick(STONE))
            if x in (12, 16):
                s.set(x, 6, z, "stone_bricks")
                stairs(s, x, 5, z, "stone_brick", "west" if x == 12 else "east", "top")
            elif x in (13, 15):
                stairs(s, x, 6, z, "stone_brick", "west" if x == 13 else "east", "top")
            else:
                slab(s, x, 6, z, "stone_brick", "top")
    for x in range(12, 17, 2):
        slab(s, x, 9, 45, "stone_brick")
        s.set(x, 9, 44, "stone_brick_wall", **wall)
        s.set(x, 9, 46, "stone_brick_wall", **wall)
    s.set(14, 6, 45, "stone_bricks")
    s.set(14, 5, 45, "iron_chain", axis="y", waterlogged="false")
    lantern(s, 14, 4, 45, hanging=True)
    s.set(14, 8, 43, "spruce_wall_sign", facing="north", waterlogged="false")
    st.signs.append(([14, 8, 43], ["우드헤이븐", "광장 · 항구"]))
    s.set(14, 8, 47, "spruce_wall_sign", facing="south", waterlogged="false")
    st.signs.append(([14, 8, 47], ["우드헤이븐", "광장으로"]))
    for x in range(12, 17):
        for z in (44, 45, 46):
            s.set(x, 0, z, "polished_andesite" if x in (12, 16) else "stone_bricks")
    for x in range(9, 20):
        st.air.add((x, 1, 46, "minecraft:spruce_fence"))  # 옛 호숫가 울타리가 남아 있으면


def board_arch(st):
    """의뢰 게시판 아치 (게시판 상인 북쪽, 북쪽 길 위). 아래 2칸은 지나갈 수 있다"""
    s = st.site
    for x in (12, 16):
        for y in range(1, 5):
            log(s, x, y, 19, "stripped_dark_oak_log", "y")
        lantern(s, x, 6, 19, hanging=False)
    for x in range(13, 16):
        for y in (3, 4):
            s.set(x, y, 19, "spruce_planks")
    for x in range(11, 18):
        slab(s, x, 5, 19, "dark_oak")
        stairs(s, x, 5, 18, "dark_oak", "south")
        stairs(s, x, 5, 20, "dark_oak", "north")
    for x in (13, 14, 15):
        s.set(x, 4, 20, "spruce_wall_sign", facing="south", waterlogged="false")
        s.set(x, 4, 18, "spruce_wall_sign", facing="north", waterlogged="false")
    st.signs += [([13, 4, 20], ["", "오늘의", "의뢰"]), ([14, 4, 20], ["", "의뢰 게시판", "우클릭: 상인"]),
                 ([15, 4, 20], ["", "마을 목표", "/의뢰"]), ([14, 4, 18], ["", "의뢰 게시판", "남쪽 상인"])]


def arcade(s, x0, x1, zf):
    """북쪽 줄 건물 사이 아케이드 (x0..x1, z zf..zf-10): 1층은 트인 통로, 2층은 회벽 방, 지붕"""
    zb = zf - 10
    for x in range(x0, x1 + 1):
        for z in range(zb, zf + 1):
            s.set(x, 0, z, "stone_bricks" if (x + z) % 3 else "polished_andesite")
        for z in (zf, zb):
            for y in (1, 2, 3):
                if x in (x0, x1):
                    log(s, x, y, z, "dark_oak_log", "y")
            if x not in (x0, x1):
                stairs(s, x, 3, z, "dark_oak", "west" if x == x0 + 1 else "east" if x == x1 - 1 else "south", "top")
        for z in range(zb, zf + 1):
            log(s, x, 4, z, "stripped_dark_oak_log", "z")
            for y in (5, 6, 7):
                if z in (zf, zb):
                    if x in (x0, x1):
                        log(s, x, y, z, "dark_oak_log", "y")
                    elif y == 6 and (x - x0) % 2 == 1:
                        s.set(x, y, z, "glass_pane", east="true", west="true", north="false", south="false",
                              waterlogged="false")
                    else:
                        s.set(x, y, z, "calcite")
            log(s, x, 8, z, "stripped_dark_oak_log", "z")
            slab(s, x, 9, z, "deepslate_tile")
    s.set((x0 + x1) // 2, 3, zf - 5, "iron_chain", axis="y", waterlogged="false")
    lantern(s, (x0 + x1) // 2, 2, zf - 5, hanging=True)


def pave(st, x0, x1, z0, z1, R):
    """광장 바닥 (x0..x1, z0..z1) 중 원(R) 밖을 격자 무늬로 포장한다. 나무 섬은 흙과 테두리만 남기고,
    포장한 칸 위의 풀·꽃은 치운다. 건물은 이 뒤에 지어서 제 바닥으로 덮는다"""
    s = st.site
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            if dist(x, z) <= R + 0.01 or protected(x, z):
                continue
            g = bare(st.cur.get((x, 0, z)))
            if g in ("water", "air") or "sign" in g:
                continue
            near = min(math.hypot(x - ix, z - iz) for ix, iz in ISLANDS)
            if near <= 1.5:
                continue
            if near <= 2.5:
                s.set(x, 0, z, "mossy_stone_bricks")
                if not st.cur.get((x, 1, z)) or plant(bare(st.cur.get((x, 1, z)))):
                    slab(s, x, 1, z, "stone_brick")
                continue
            if dist(x, z) <= R + 1:
                b = "polished_andesite"
            elif (x + z) % 6 == 0 or (x - z) % 6 == 0:
                b = "stone_bricks"
            else:
                b = s.pick([("polished_andesite", 5), ("andesite", 2), ("cobblestone", 1)])
            s.set(x, 0, z, b)
            for y in (1, 2):
                c = st.cur.get((x, y, z))
                if c and plant(bare(c)):
                    st.air.add((x, y, z, c))


def rim_lamps(st, R, step, x0, x1, z0, z1):
    """원 가장자리 바로 바깥에 쌍가로등 (길·다른 것과 겹치면 건너뜀). 이번 단계 가로등 묶음 Build 를 돌려준다"""
    b = Build("lamps", "", "")
    for k in range(int(360 / step)):
        a = math.radians(step / 2 + step * k)
        x, z = round(CX + (R + 1.5) * math.cos(a)), round(CZ + (R + 1.5) * math.sin(a))
        if not (x0 + 1 <= x <= x1 - 1 and z0 + 1 <= z <= z1 - 1) or 11 <= x <= 17 or 26 <= z <= 32:
            continue
        if all(free(st, x + dx, z, 5) for dx in (-1, 0, 1)) and not any(
                abs(p[0] - x) <= 2 and abs(p[2] - z) <= 2 for p in b.b):
            double_lamp(b, x, z)
    return b


def flower_bed(b, cx, cz, seed):
    """5x5 꽃나무 화단 (모서리 깎음): 돌벽돌 반블록 테두리, 꽃, 가운데 진달래 나무"""
    FLOW = ["allium", "pink_tulip", "cornflower", "oxeye_daisy", "azure_bluet", "poppy", "lily_of_the_valley",
            "red_tulip"]
    for dx in range(-2, 3):
        for dz in range(-2, 3):
            if abs(dx) == 2 and abs(dz) == 2:
                continue
            x, z = cx + dx, cz + dz
            if abs(dx) == 2 or abs(dz) == 2:
                b.set(x, 0, z, "stone_bricks")
                slab(b, x, 1, z, "stone_brick")
            else:
                b.set(x, 0, z, "grass_block", snowy="false")
                if (dx, dz) != (0, 0):
                    b.set(x, 1, z, FLOW[(dx * 3 + dz + seed) % len(FLOW)])
    for y in (1, 2, 3, 4):
        log(b, cx, y, cz, "oak_log", "y")
    for dx in range(-2, 3):
        for dz in range(-2, 3):
            for y in (4, 5, 6):
                if (dx, dz) == (0, 0) and y < 6 or abs(dx) + abs(dz) > (3 if y == 5 else 2):
                    continue
                b.set(cx + dx, y, cz + dz, "flowering_azalea_leaves" if (dx + dz + y) % 2 else "azalea_leaves",
                      distance="1", persistent="true", waterlogged="false")


def lighthouse(st, LX=67, LZ=16):
    """등대: 어부 오두막 북동쪽 물 위 바위섬. 어부 부두 북쪽에서 다리로 잇는다"""
    s = st.site
    ROCK = [("stone", 4), ("cobblestone", 3), ("mossy_cobblestone", 2), ("andesite", 2)]
    for dx in range(-5, 6):
        for dz in range(-5, 6):
            r = math.hypot(dx, dz)
            if r <= 5.2:
                x, z = LX + dx, LZ + dz
                s.set(x, -1, z, s.pick(ROCK))
                s.set(x, 0, z, s.pick(ROCK) if r > 3.6 else "stone_bricks")
                if 4.2 < r <= 5.2 and s.rng.random() < 0.35:
                    s.set(x, 1, z, s.pick(ROCK))
                st.fills.append({"box": [x, z, x, z], "top": -2, "depth": 40, "block": "minecraft:cobblestone"})
    TOP = 18
    for y in range(1, TOP + 1):
        band = y in (5, 6, 11, 12, 17)
        for dx in range(-2, 3):
            for dz in range(-2, 3):
                r = math.hypot(dx, dz)
                if 1.2 < r <= 2.3:
                    s.set(LX + dx, y, LZ + dz, "red_concrete" if band else "white_concrete")
    for y in range(1, TOP + 2):
        s.set(LX, y, LZ - 1, "ladder", facing="south", waterlogged="false")
    s.set(LX - 2, 1, LZ, "spruce_door", facing="east", half="lower", hinge="left", open="false", powered="false")
    s.set(LX - 2, 2, LZ, "spruce_door", facing="east", half="upper", hinge="left", open="false", powered="false")
    for y in (4, 8, 13):
        s.set(LX + 2, y, LZ, "glass_pane", north="true", south="true", east="false", west="false", waterlogged="false")
        s.set(LX, y, LZ + 2, "glass_pane", east="true", west="true", north="false", south="false", waterlogged="false")
    for dx in range(-3, 4):
        for dz in range(-3, 4):
            r = math.hypot(dx, dz)
            x, z = LX + dx, LZ + dz
            if r <= 3.3 and (dx, dz) != (0, -1):
                s.set(x, TOP + 1, z, "dark_oak_planks" if r > 1.2 else "stone_bricks")
            if 2.5 < r <= 3.3:
                s.set(x, TOP + 2, z, "spruce_fence")
    for dx in range(-1, 2):
        for dz in range(-1, 2):
            for y in range(TOP + 2, TOP + 5):
                x, z = LX + dx, LZ + dz
                if (dx, dz) == (0, 0):
                    s.set(x, y, z, "sea_lantern" if y > TOP + 2 else "stone_bricks")
                elif abs(dx) + abs(dz) == 2:
                    log(s, x, y, z, "stripped_dark_oak_log", "y")
                elif (dx, dz) != (0, -1):
                    s.set(x, y, z, "glass")
    top = TOP + 5
    for dx in range(-2, 3):
        for dz in range(-2, 3):
            x, z = LX + dx, LZ + dz
            ring = max(abs(dx), abs(dz))
            face = "south" if dz == -ring else "north" if dz == ring else "east" if dx == -ring else "west"
            if ring == 2:
                slab(s, x, top, z, "dark_oak") if abs(dx) == 2 and abs(dz) == 2 else stairs(s, x, top, z, "dark_oak", face)
            elif ring == 1:
                s.set(x, top, z, "dark_oak_planks")
                if abs(dx) == 1 and abs(dz) == 1:
                    s.set(x, top + 1, z, "dark_oak_planks")
                else:
                    stairs(s, x, top + 1, z, "dark_oak", face)
            else:
                for y in (top, top + 1):
                    s.set(x, y, z, "dark_oak_planks")
                s.set(x, top + 2, z, "lightning_rod", facing="up", powered="false", waterlogged="false")
    for z in range(15, 24):  # 다리: 어부 부두 북쪽 끝에서 북쪽으로, 다시 동쪽으로 섬까지
        for x in (55, 56, 57):
            s.set(x, 0, z, "spruce_planks")
        s.set(54, 1, z, "spruce_fence")
        if z >= 19:
            s.set(58, 1, z, "spruce_fence")
        if z % 4 == 0:
            st.post(55, z)
            st.post(57, z)
    for x in range(55, LX - 3):
        for z in (15, 16, 17):
            s.set(x, 0, z, "spruce_planks")
        s.set(x, 1, 14, "spruce_fence")
        if x > 57:
            s.set(x, 1, 18, "spruce_fence")
        if x % 4 == 0:
            st.post(x, 15)
            st.post(x, 17)
    for z in range(14, 19):
        s.set(54, 1, z, "spruce_fence")
    for x, z in ((54, 14), (58, 19), (62, 14), (62, 18)):
        lantern(s, x, 2, z, hanging=False)
    for x in (55, 56, 57):
        st.air.add((x, 1, 24, None))  # 부두 북쪽 울타리를 다리 입구만큼 튼다
    s.set(LX - 4, 1, LZ - 1, "spruce_sign", rotation="12", waterlogged="false")
    st.signs.append(([LX - 4, 1, LZ - 1], ["우드헤이븐", "등대", "", "사다리로 전망대"]))


WHARF = (34, 60, 46, 58)  # 남동쪽 호수 위 부두 x0, x1, z0, z1


def wharf(st):
    """남동쪽 호수 위 큰 부두 + 데크에서 건너오는 길 + 남쪽 잔교 3개 + 창고 + 크레인"""
    s = st.site
    x0, x1, z0, z1 = WHARF
    piers = (41, 49, 57)
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            if protected(x, z):
                continue
            edge = x in (x0, x1) or z in (z0, z1)
            if edge:
                s.set(x, 0, z, "stone_bricks" if (x + z) % 4 else "mossy_stone_bricks")
            elif (x - x0) % 6 == 0:
                log(s, x, 0, z, "stripped_spruce_log", "z")
            else:
                s.set(x, 0, z, "spruce_planks")
            if (x - x0) % 4 == 0 and (z - z0) % 4 == 0 or (edge and (x + z) % 3 == 0):
                st.post(x, z, "minecraft:stone_bricks" if edge else "minecraft:spruce_log[axis=y]")
    for x in range(x0, x1 + 1):  # 난간 (북·남·동쪽), 잔교 입구는 비움
        if not any(abs(x - p) <= 1 for p in piers):
            s.set(x, 1, z1, "spruce_fence")
        if x >= 44:
            s.set(x, 1, z0, "spruce_fence")
        if (x - x0) % 4 == 2:
            for z in (z0, z1):
                if (x, 1, z) in s.b:
                    lantern(s, x, 2, z, hanging=False)
    for z in range(z0, z1 + 1):
        s.set(x1, 1, z, "spruce_fence")
        if (z - z0) % 4 == 2:
            lantern(s, x1, 2, z, hanging=False)
    for x in (32, 33):  # 데크 동쪽 끝(x 31)에서 부두로 건너오는 길
        for z in range(47, 54):
            s.set(x, 0, z, "spruce_planks")
    for z in range(47, 54):
        st.air.add((31, 1, z, None))
        st.air.add((31, 2, z, None))
    for p in piers:
        pier(st, p - 1, p + 1, z1 + 1, 67)
    # 창고: 정면이 서쪽(데크 쪽)인 2층 건물, x 38..49, z 47..55
    b, _, signs = grand.house("lumber", 9, 12, 2, 4, ["항구 창고", "우드헤이븐 무역항"], door_x=1)
    tl = mapping(3, 38, 55)
    st.put(tl, 3, b)
    for p, lines in signs:
        sx, sz = tl(p[0], p[2])
        st.signs.append(([sx, p[1], sz], lines))
    for x, z, h in ((36, 48, 2), (36, 49, 1), (37, 48, 1), (36, 55, 2), (37, 56, 1), (51, 48, 2), (52, 48, 1),
                    (51, 56, 1)):
        for y in range(1, h + 1):
            s.set(x, y, z, "barrel", facing="up", open="false")
    s.set(37, 1, 55, "hay_block", axis="y")
    # 크레인: 부두 남쪽 끝 (x 53, z 57), 팔은 남쪽 물 위로
    for y in range(1, 11):
        log(s, 53, y, 57, "dark_oak_log", "y")
    for z in range(56, 64):
        log(s, 53, 11, z, "stripped_dark_oak_log", "z")
    s.set(53, 10, 58, "spruce_fence")
    for y in range(5, 11):
        s.set(53, y, 63, "iron_chain", axis="y", waterlogged="false")
    s.set(53, 4, 63, "barrel", facing="up", open="false")
    lantern(s, 53, 12, 57, hanging=False)


def south_piers(st):
    """남쪽 물길 잔교 2개 (데크 남쪽 난간에서, z 55..60)"""
    for px in (-8, 26):
        for x in (px - 1, px, px + 1):
            st.air.add((x, 1, 54, None))
        pier(st, px - 1, px + 1, 55, 60)


def harbor_shed(st):
    """데크 서쪽 어시장 지붕 (x -9..-1, z 48..52): 기둥과 지붕만 있는 트인 창고, 상자 더미"""
    s = st.site
    for x in (-9, -5, -1):
        for z in (48, 52):
            for y in range(1, 4):
                log(s, x, y, z, "dark_oak_log", "y")
    for x in range(-9, 0):
        for z in (48, 52):
            log(s, x, 4, z, "stripped_dark_oak_log", "x")
    for z in range(48, 53):
        for x in (-9, -1):
            log(s, x, 4, z, "stripped_dark_oak_log", "z")
    for x in range(-10, 1):
        for z, y, face in ((47, 4, "south"), (48, 5, "south"), (49, 6, "south"), (51, 6, "north"),
                           (52, 5, "north"), (53, 4, "north")):
            stairs(s, x, y, z, "spruce", face)
        s.set(x, 6, 50, "spruce_planks")
        slab(s, x, 7, 50, "spruce")
    for x in (-9, -1):
        for z in (49, 50, 51):
            s.set(x, 5, z, "spruce_planks")
    for x, z, h in [(-8, 49, 2), (-7, 49, 1), (-8, 51, 1), (-3, 49, 2), (-2, 49, 1), (-2, 51, 2), (-3, 51, 1)]:
        for y in range(1, h + 1):
            s.set(x, y, z, "barrel", facing="up", open="false")
    s.set(-6, 1, 51, "hay_block", axis="y")
    s.set(-4, 1, 51, "hay_block", axis="y")
    lantern(s, -5, 3, 50, hanging=True)
    s.set(-5, 5, 48, "spruce_wall_sign", facing="north", waterlogged="false")
    st.signs.append(([-5, 5, 48], ["어시장", "", "우드헤이븐 무역항"]))


# ================================================================ 단계

def ground_y(cur, x, z):
    """그 칸의 땅 높이 (흙·돌·풀 블록 중 가장 위, 없으면 0)"""
    ys = [y for y in range(-2, 8) if bare(cur.get((x, y, z))) in TERRAIN]
    return max(ys) if ys else 0


def back_house(st, key, style, k, c1, c2, w, d, floors):
    """가게가 아닌 집 (뒤쪽 마을). 땅 높이에 맞춰 올려 짓고, 밑은 흙으로 채운다"""
    tl = mapping(k, c1, c2)
    b, _, _ = grand.house(style, w, d, floors, w // 2, None, shop_front=False, seed=len(key) * 7)
    foot = [tl(x, z) for x in range(w) for z in range(d)]
    gys = [ground_y(st.cur, x, z) for x, z in foot]
    dy = max(0, min(4, sorted(gys)[len(gys) // 2]))
    new = st.put(tl, k, b, dy)
    OWNED[key] = new
    st.clear_trees(new)
    st.clear_nature(new)
    for x, z in foot:
        if dy > 0:
            st.fills.append({"box": [x, z, x, z], "top": dy - 1, "depth": 6, "block": "minecraft:dirt"})


def alley(st, x0, x1, zf, zb):
    """북쪽 줄 건물 사이 골목 (x0..x1, z zb..zf): 땅 높이 그대로 돌길, 입구에 등"""
    s = st.site
    for x in range(x0, x1 + 1):
        for z in range(zb, zf + 1):
            gy = ground_y(st.cur, x, z)
            s.set(x, gy, z, "cobblestone" if (x + z) % 3 else "stone_bricks")
            for y in range(gy + 1, gy + 4):
                c = st.cur.get((x, y, z))
                if c and natural(bare(c)) and (x, y, z) not in s.b:
                    st.air.add((x, y, z, c))
    lamp(s, x0, zf - 1, 3)
    lamp(s, x1, zb + 1, 3)


SHOP_COLOR = {"lumber": "#7BC043", "mason": "#D9D9D9", "garden": "#A8E05F", "smith": "#B0B0B0",
              "librarian": "#6EC6FF", "dyer": "#E58BFF", "miner": "#D9A066", "fisher": "#4FD1C5",
              "hunter": "#9CCC65"}


def labels(stage, npc_at):
    """떠 있는 큰 글자 간판 (가게 이름은 상인 머리 위, 장소 이름은 그 위쪽 하늘에)"""
    out = []
    for shop, (x, z) in npc_at.items():
        out.append({"pos": [x + 0.5, 3.35, z + 0.5], "text": SHOP_SIGN[shop], "sub": " · ".join(TITLES[shop][1:]),
                    "color": SHOP_COLOR[shop], "scale": 1.3})
    out.append({"pos": [14.5, 3.4, 21.5], "text": "의뢰 게시판", "sub": "하루 의뢰 · 마을 목표", "color": "#FFD34D",
                "scale": 1.3})
    out.append({"pos": [22.5, 5.6, 49.5], "text": "요리사", "sub": "음식 · 재료", "color": "#FF9F43", "scale": 1.3})
    out.append({"pos": [57.5, 4.7, 35.5], "text": "수렵의 섬 행 배", "sub": "파란 갑판에 3초 서 있기", "color": "#5DADE2",
                "scale": 1.4})
    out.append({"pos": [CX + 0.5, 8.0 if stage < 3 else 12.5, CZ + 0.5], "text": "우드헤이븐 광장",
                "color": "#FFE9A8", "scale": 2.4})
    if stage >= 2:
        out.append({"pos": [14.5, 3.9, 45.5], "text": "정문", "sub": "데크 · 잔교 · 항구", "color": "#FFFFFF", "scale": 1.2})
    if stage >= 3:
        out += [{"pos": [67.5, 27.0, 16.5], "text": "등대", "color": "#FF6B6B", "scale": 2.0},
                {"pos": [36.5, 5.5, 51.5], "text": "항구 창고", "color": "#D9A066", "scale": 1.4},
                {"pos": [-4.5, 8.6, 50.5], "text": "어시장", "color": "#4FD1C5", "scale": 1.4},
                {"pos": [55.5, 5.0, 51.5], "text": "수산시장" if stage >= 4 else "무역 부두", "color": "#5DADE2",
                 "scale": 1.5}]
    return out


# 단계별 상점 줄: 상점 → (정면 폭 lo, hi, 정면 벽 좌표, 깊이)
ROWS = {
    2: {"lumber": (-14, -2, -2, 11), "mason": (7, 17, -2, 11), "garden": (26, 36, -2, 11)},
    3: {"lumber": (-14, -2, -8, 11), "mason": (7, 17, -8, 11), "garden": (26, 36, -8, 11),
        "smith": (11, 19, -11, 11), "librarian": (26, 33, -11, 10), "miner": (3, 14, 36, 10), "dyer": (32, 45, 34, 8)},
    4: {"lumber": (-14, -2, -14, 11), "mason": (7, 17, -14, 11), "garden": (26, 36, -14, 11),
        "smith": (11, 19, -14, 10), "librarian": (26, 33, -14, 10), "miner": (3, 14, 39, 10), "dyer": (32, 45, 36, 8),
        "hunter": (38, 45, -14, 9)},
}
ALLEYS = [(0, 5), (20, 24)]  # 북쪽 줄 건물 사이 골목 x (처마를 빼고 걸어 다니는 길)
# 뒤쪽 마을 집: (이름, 모양, k, c1, c2, 폭, 깊이, 층) — mapping(k, c1, c2) 로 놓는다 (북쪽 줄 뒤는 정면이 남쪽)
BACK = {
    3: [("house_n1", "garden", 2, -5, -34, 9, 7, 2), ("house_n2", "librarian", 2, 16, -34, 9, 7, 2),
        ("house_n3", "dyer", 2, 36, -34, 9, 7, 2)],
    4: [("house_e1", "fisher", 3, 52, 4, 9, 7, 2), ("house_e2", "garden", 3, 52, 13, 8, 7, 2)],
}
# 1단계 광장 소품 (market_plaza.py): 3단계에서 광장이 넓어지면 치운다
MARKET_PROPS = {(1, 1, -1): "barrel", (2, 1, -1): "barrel", (1, 2, -1): "barrel", (3, 1, -1): "spruce_log",
                (4, 1, -1): "spruce_log", (3, 2, -1): "spruce_log", (24, 1, -1): "composter", (25, 1, -1): "pumpkin",
                (26, 1, -1): "pumpkin", (26, 1, 0): "hay_block", (27, 1, -1): "melon", (-7, 1, 22): "anvil",
                (-6, 1, 22): "water_cauldron", (-7, 1, 25): "potted_azalea_bush", (-7, 1, 33): "potted_fern"}
# 단계별 광장: 바닥 범위 x0, x1, z0, z1 과 원 반지름
PLAZA = {2: (-7, 31, -1, 43, 16), 3: (-10, 35, -7, 43, 20), 4: (-13, 38, -13, 43, 24)}
TITLES = {"lumber": ["목재상", "나무 · 묘목"], "mason": ["건축 자재상", "돌 · 유리 · 조명"],
          "garden": ["농부", "작물 · 씨앗 · 농기구"], "smith": ["대장장이", "도구 · 쇠붙이"],
          "librarian": ["사서", "책 · 실내 소품"], "dyer": ["염색공", "양털 · 염료"], "miner": ["광부", "광물 · 석탄 · 돌"],
          "fisher": ["어부", "물가의 물건"], "hunter": ["사냥꾼", "가죽 · 고기 · 전리품"]}


def stage2(cur):
    st = Stage(2, "광장 2단계: 성장한 광장", cur)
    s = st.site
    x0, x1, z0, z1, r = PLAZA[2]
    radial_floor(s, r)
    for shop, (lo, hi, front, d) in ROWS[2].items():
        st.shop(shop, lo, hi, d, 2, TITLES[shop], front=front, open_sides=shop == "lumber")
    fountain2(st)
    lamps = Build("lamps", "", "")
    for k in range(8):  # 작은 가로등 8개: 원 가장자리 (바퀴살 사이)
        a = math.radians(22.5 + 45 * k)
        lamp(lamps, round(CX + 15 * math.cos(a)), round(CZ + 15 * math.sin(a)))
    st.layer("lamps", lamps)
    gate(st)
    board_arch(st)
    st.huntship(2)
    st.labels = labels(2, {**INNER_NPC_OUT, **st.npc_at})
    for x in (-7, 5, 27):  # 데크 북쪽 쌍가로등
        double_lamp(s, x, 48)
    return st


def stage3(cur):
    st = Stage(3, "광장 3단계: 번성한 무역항", cur)
    s = st.site
    x0, x1, z0, z1, r = PLAZA[3]
    pave(st, x0, x1, z0, z1, r)
    radial_floor(s, r)
    for shop, (lo, hi, front, d) in ROWS[3].items():
        st.shop(shop, lo, hi, d, 2, TITLES[shop], front=front, open_sides=shop == "lumber")
    for p, s0 in MARKET_PROPS.items():  # 1단계 소품: 넓어진 광장 한가운데에 남지 않게 치운다
        st.air.add((*p, s0))
    for ax0, ax1 in ALLEYS:
        alley(st, ax0, ax1, -8, -18)
    for h in BACK[3]:
        back_house(st, *h)
    fountain3(st)
    st.layer("lamps", rim_lamps(st, r, 20, x0, x1, z0, z1))
    wharf(st)
    south_piers(st)
    harbor_shed(st)
    lighthouse(st)
    st.huntship(3)
    st.labels = labels(3, {**INNER_NPC_OUT, **NPC_NOW, **st.npc_at})
    for xs, goods in ((0, ("melon", "pumpkin")), (5, ("hay_block", "barrel"))):  # 데크 줄무늬 노점
        stall(s, xs, 49, goods)
    return st


def stage4(cur):
    st = Stage(4, "광장 4단계: 우드헤이븐 중심항", cur)
    s = st.site
    x0, x1, z0, z1, r = PLAZA[4]
    pave(st, x0, x1, z0, z1, r)
    radial_floor(s, r)
    for shop, (lo, hi, front, d) in ROWS[4].items():
        st.shop(shop, lo, hi, d, 3, TITLES[shop], front=front, balcony=True, tower=shop == "mason",
                open_sides=shop == "lumber")
    new = st.shop("fisher", 25, 33, 9, 3, TITLES["fisher"], balcony=True)
    for (x, y, z) in new:  # 물 위 어부 건물 기둥: 바닥 테두리 3칸마다
        if y == 0 and (x in (62, 70) or z in (25, 33)) and (x + z) % 3 == 0:
            st.post(x, z)
    for x in range(59, 62):  # 어부 건물 앞 마루 (옛 부두와 잇는다)
        for z in range(25, 34):
            s.set(x, 0, z, "spruce_planks")
            if x == 60 and z % 3 == 0:
                st.post(x, z)
    for ax0, ax1 in ALLEYS:
        alley(st, ax0, ax1, -14, -24)
    for h in BACK[4]:
        back_house(st, *h)
    # ---- 분수 조명: 중간 그릇 바닥을 바다 랜턴으로
    for dx in range(-2, 3):
        for dz in range(-2, 3):
            if 1.0 <= math.hypot(dx, dz) <= 2.3 and (dx + dz) % 2 == 0:
                s.set(CX + dx, 2, CZ + dz, "sea_lantern")
    # ---- 가장자리 장식: 꽃나무 화단 (광장 네 귀퉁이 쪽), 쌍가로등, 깃발 줄
    deco = Build("deco", "", "")
    beds = [(x0 + 4, z0 + 4), (x1 - 4, z0 + 4), (x0 + 4, 22), (x1 - 4, 20), (x0 + 4, 39)]
    for i, (bx, bz) in enumerate(beds):
        if all(free(st, bx + dx, bz + dz, 6) for dx in range(-2, 3) for dz in range(-2, 3)):
            flower_bed(deco, bx, bz, i * 5)
    COLORS = ("red", "white", "yellow", "white", "blue", "white")
    zl = z0 + 7  # 북쪽 줄: 건물 앞 마당 위
    poles = [x for x in (x0 + 2, 4, 24, x1 - 2) if free(st, x, zl, 9)]
    for x in poles:
        pole(deco, x, zl, 8)
    for a, b in zip(poles, poles[1:]):
        pane_x(deco, a + 1, b - 1, zl, sag(b - a - 1, 8, 7), COLORS)
    for xl in (x0 + 6, x1 - 6):  # 서·동쪽 줄: 북쪽 줄에서 서·동쪽 길 앞까지
        zs = [z for z in (zl, 6, 18, 25) if free(st, xl, z, 9)]
        for z in zs:
            pole(deco, xl, z, 8)
        for a, b in zip(zs, zs[1:]):
            pane_z(deco, a + 1, b - 1, xl, sag(b - a - 1, 8, 7), COLORS)
    for px in (-4, 32):  # 정문 양옆 깃발 줄
        pole(deco, px, 45, 7)
    pane_x(deco, -3, 8, 45, sag(12, 7, 6), COLORS)
    pane_x(deco, 20, 31, 45, sag(12, 7, 6), COLORS)
    st.layer("deco", deco)
    st.layer("lamps", rim_lamps(st, r, 15, x0, x1, z0, z1))
    # ---- 정문 지붕: 두 탑 위를 잇는 짙은 참나무 박공 지붕
    for x in range(8, 21):
        for z, y, face in ((43, 10, "south"), (44, 11, "south"), (46, 11, "north"), (47, 10, "north")):
            stairs(s, x, y, z, "dark_oak", face)
        s.set(x, 11, 45, "dark_oak_planks")
        slab(s, x, 12, 45, "dark_oak")
        if 12 <= x <= 16:
            for z in (44, 45, 46):
                s.set(x, 10, z, "spruce_planks")
    # ---- 무역선: 부두 동쪽에 댄다. 사냥터 배는 갤리온으로
    wx0, wx1, wz0, wz1 = WHARF
    for z in (51, 52, 53):
        st.air.add((wx1, 1, z, None))
        st.air.add((wx1, 2, z, None))
        s.set(wx1 + 1, 0, z, "spruce_planks")
    ship(st, wx1 + 2, 52)
    st.huntship(4)
    for bx, bz in ((-4, 57), (20, 57), (61, 62), (61, 66)):
        rowboat(s, bx, bz)
    # ---- 수산시장 노점 (부두 북동쪽), 부두 가로등
    for sx_ in (51, 56):
        stall(s, sx_, 48, ("barrel", "hay_block"), colors=("blue_wool", "white_wool"))
        stall(s, sx_, 53, ("barrel", "barrel"), colors=("cyan_wool", "white_wool"))
    for x in (38, 46, 54):
        if free(st, x, 57, 5):
            double_lamp(s, x, 57)
    st.labels = labels(4, {**INNER_NPC_OUT, **NPC_NOW, **st.npc_at})
    return st


# ================================================================ 광장 안내판 (1단계부터 계속 서 있다)

# 이정표: 분수 대각선 네 곳. 표지판이 보는 쪽에 서서 읽으면, 읽는 사람이 보는 방향(↑)에 있는 것들
DIRECTIONS = {
    "south": ["↑ 북쪽", "목재상 · 건축", "농부 · 의뢰 게시판", ""],
    "north": ["↑ 남쪽", "데크 · 정문 · 잔교", "요리사 · 어시장", ""],
    "east": ["↑ 서쪽", "대장간 · 도서관", "사냥꾼 (남서 물가)", ""],
    "west": ["↑ 동쪽", "염색공 · 광부", "부두 · 어부", "수렵의 섬 배"],
}
SIGNPOSTS = [(21, 36), (7, 36), (7, 22), (21, 22)]
# 1단계 건물에서 상인이 서는 판매창 앞 바깥 자리 (어부는 오두막 정면 x 59 앞 부두)
INNER_NPC_OUT = {"lumber": (-7, -1), "mason": (12, -1), "garden": (30, -1), "smith": (-7, 18), "librarian": (-7, 30),
                 "hunter": (-8, 42), "miner": (32, 8), "dyer": (31, 37), "fisher": (58, 29)}
NPC_NOW = {}  # 단계를 만들어 가며 지금 상인 자리 (앞 단계에서 옮긴 것 포함)
SHOP_SIGN = {"lumber": "목재상", "mason": "건축 자재상", "garden": "농부", "smith": "대장장이", "librarian": "사서",
             "hunter": "사냥꾼", "miner": "광부", "dyer": "염색공", "fisher": "어부"}


def plaza_signs(cur):
    """상점마다 판매창 옆 앞쪽에 이름 기둥, 분수 둘레에 이정표 4개. 비어 있는 자리만 쓴다"""
    s = Build("plaza_signs", "", "")
    signs = []
    OUT = {"north": (0, -1), "south": (0, 1), "west": (-1, 0), "east": (1, 0)}
    for x, z in SIGNPOSTS:
        for y in (1, 2, 3):
            log(s, x, y, z, "stripped_spruce_log", "y")
        lantern(s, x, 4, z, hanging=False)
        for face, lines in DIRECTIONS.items():
            dx, dz = OUT[face]
            s.set(x + dx, 2, z + dz, "spruce_wall_sign", facing=face, waterlogged="false")
            signs.append(([x + dx, 2, z + dz], lines))
    for shop, (k, ax, az) in SHOPS.items():
        sb, sg = shop_sign(shop, (ax, az))
        s.b.update(sb.b)
        OWNED["sign:" + shop] = {p: state(bid, props) for p, (bid, props) in sb.b.items()}
        signs.append(sg)
    bad = [(p, cur[p]) for p in s.b if p in cur and not plant(bare(cur[p])) and bare(cur[p]) != s.b[p][0]]
    assert not bad, f"안내판 자리에 이미 블록이 있음: {bad}"
    pal, idx, blocks = [], {}, []
    for (x, y, z), (bid, props) in sorted(s.b.items(), key=lambda t: (t[0][1], t[0][0], t[0][2])):
        st_ = state(bid, props)
        if st_ not in idx:
            idx[st_] = len(pal)
            pal.append(st_)
        blocks.append([x, y, z, idx[st_]])
    xs, ys, zs = zip(*[b[:3] for b in blocks])
    return {"name": "광장 안내판 (상점 이름 기둥 · 이정표)", "world": "woodhaven", "origin": list(ORIGIN), "clear": [],
            "fills": [], "palette": pal, "blocks": blocks, "signs": [{"pos": p, "lines": l} for p, l in signs],
            "npcs": [], "npc_mode": "listed", "trees": [],
            "bounds": [min(xs), min(ys), min(zs), max(xs), max(ys), max(zs)]}


def plaza_labels(cur):
    """지금(1단계) 광장용: 상인을 판매창 앞 바깥으로 옮기고 떠 있는 간판을 세운다 (블록은 바꾸지 않는다)"""
    for shop, (x, z) in INNER_NPC_OUT.items():
        for y in (1, 2):
            c = cur.get((x, y, z))
            assert c is None or plant(bare(c)), f"{shop} 상인 자리 ({x},{y},{z}) 에 블록: {c}"
    npcs = [{"shop": shop, "pos": [x, 1, z], "yaw": YAW[SHOPS[shop][0]]} for shop, (x, z) in INNER_NPC_OUT.items()]
    xs = [n["pos"][0] for n in npcs] + [v[1] for v in SHOPS.values()]
    zs = [n["pos"][2] for n in npcs] + [v[2] for v in SHOPS.values()]
    return {"name": "광장 간판·상인 자리 (1단계)", "world": "woodhaven", "origin": list(ORIGIN), "clear": [], "fills": [],
            "palette": [], "blocks": [], "signs": [], "npcs": npcs, "npc_mode": "listed", "trees": [],
            "labels": labels(1, INNER_NPC_OUT), "label_group": "plaza",
            "bounds": [min(xs) - 2, 0, min(zs) - 2, max(xs) + 12, 30, max(zs) + 2]}


# ================================================================ 출력

def build_json(st):
    """헐 블록: 지금 월드(앞 단계까지)에 블록이 있고, 원래 블록과 같을 때(None 이면 무엇이든)만 공기로"""
    s = st.site
    cur = st.cur
    for p in [p for p in s.b if protected(p[0], p[2])]:
        del s.b[p]
    air_pos = set()
    for x, y, z, old in st.air:
        if (x, y, z) in s.b or protected(x, z):
            continue
        c = cur.get((x, y, z))
        if old == "force":  # 흐르는 물처럼 미리 알 수 없는 것이 남아 있을 수 있는 칸: 무조건 비운다
            air_pos.add((x, y, z))
            continue
        if c is None:
            continue
        if old is None or bare(c) == bare(old) or ("fence" in bare(old) and "fence" in bare(c)):
            air_pos.add((x, y, z))
    blocks_all = [((x, y, z), state(bid, props)) for (x, y, z), (bid, props) in s.b.items()]
    blocks_all += [(p, "minecraft:air") for p in air_pos]
    blocks_all.sort(key=lambda t: (t[0][1], t[0][0], t[0][2]))  # 아래층부터 (차례로 지을 때 자연스럽게)
    palette, index, blocks = [], {}, []
    for (x, y, z), st_ in blocks_all:
        if st_ not in index:
            index[st_] = len(palette)
            palette.append(st_)
        blocks.append([x, y, z, index[st_]])
    for sg in st.signs:
        assert tuple(sg[0]) in s.b and "sign" in s.b[tuple(sg[0])][0], f"표지판 자리에 표지판이 없음: {sg}"
    xs = [b[0] for b in blocks]
    ys = [b[1] for b in blocks]
    zs = [b[2] for b in blocks]
    return {
        "name": st.title,
        "world": "woodhaven",
        "origin": list(ORIGIN),
        "clear": [],
        "fills": [f for f in st.fills if not protected(f["box"][0], f["box"][1])],
        "palette": palette,
        "blocks": blocks,
        "signs": [{"pos": list(p), "lines": l} for p, l in st.signs],
        "npcs": st.npcs,
        "npc_mode": "listed",
        "trees": [],
        "labels": getattr(st, "labels", []),
        "label_group": "plaza",
        "bounds": [min(xs), min(ys), min(zs), max(xs), max(ys), max(zs)],
    }, len(air_pos)


def foreign(st, known):
    """새 블록이 덮는 자리 중 지금 월드에 있는데 우리가 모르는 인공 블록 (플레이어가 둔 것일 수 있다)"""
    out = []
    for (x, y, z), (bid, _) in st.site.b.items():
        c = st.cur.get((x, y, z))
        if c is None or (x, y, z) in known or (x, y, z) in st.trees:
            continue
        n = bare(c)
        if natural(n) or n in ("water", "seagrass", "kelp", "kelp_plant", "tall_seagrass") or n == bid:
            continue
        out.append(((x, y, z), n, bid))
    return out


def base_positions():
    """1단계(지금 광장)를 만든 설계도들의 블록 자리"""
    pos = set()
    root = Path(r"C:\Users\junmi\WoodhavenServer\plugins\WoodhavenCore\structures")
    for name in ("market", "waterfront", "cook_stall", "plaza_update"):
        j = json.loads((root / f"{name}.json").read_text(encoding="utf-8"))
        ox, oy, oz = j["origin"]
        for b in j["blocks"]:
            pos.add((b[0] + ox - ORIGIN[0], b[1] + oy - ORIGIN[1], b[2] + oz - ORIGIN[2]))
    return pos


def apply(cur, data):
    """단계 JSON 을 월드 dict 에 덮어쓴다 (fills 포함): 다음 단계의 기준·미리보기용"""
    pal = data["palette"]
    for f in data["fills"]:
        x0, z0, x1, z1 = f["box"]
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                for y in range(f["top"], max(f["top"] - f["depth"], BOX[1] - 1), -1):  # 읽어 온 범위 밑은 모른다
                    c = cur.get((x, y, z))
                    if c is not None and not any(k in c for k in ("water", "seagrass", "kelp")):
                        break
                    cur[(x, y, z)] = f["block"]
    for x, y, z, i in data["blocks"]:
        if pal[i] == "minecraft:air":
            cur.pop((x, y, z), None)
        else:
            cur[(x, y, z)] = pal[i]


def main():
    import iso_preview
    w = world()
    init_owned()
    known = KNOWN
    known |= base_positions() | {p for o in OWNED.values() for p in o}
    for o in OWNED.values():  # 1단계 건물 자리 안은 옛 설계와 조금 달라도 그 건물의 일부로 본다
        xs, zs = [p[0] for p in o], [p[2] for p in o]
        known |= {p for p in w if min(xs) <= p[0] <= max(xs) and min(zs) <= p[2] <= max(zs) and p[1] >= 1}
    servers = ["WoodhavenTestServer"] + (["WoodhavenServer"] if "--live" in sys.argv else [])
    cur = dict(w)
    signs = plaza_signs(cur)
    known |= {tuple(b[:3]) for b in signs["blocks"]}
    for server in servers:
        out = Path(r"C:\Users\junmi") / server / "plugins" / "WoodhavenCore" / "structures" / "plaza_signs.json"
        out.write_text(json.dumps(signs, ensure_ascii=False), encoding="utf-8")
    print(f"plaza_signs: 블록 {len(signs['blocks'])}, 표지판 {len(signs['signs'])}")
    stage1 = plaza_labels(cur)
    for server in servers:
        out = Path(r"C:\Users\junmi") / server / "plugins" / "WoodhavenCore" / "structures" / "plaza_labels.json"
        out.write_text(json.dumps(stage1, ensure_ascii=False), encoding="utf-8")
    print(f"plaza_labels: 간판 {len(stage1['labels'])}, 상인 {len(stage1['npcs'])}")
    apply(cur, signs)  # 안내판은 1단계부터 서 있으므로 단계 설계도는 그 자리를 피한다 (설계도에 없는 블록으로 취급)
    iso_preview.render(cur, HERE / "previews" / "plaza_stage1.png", "1단계 · 지금 광장 (+안내판)")
    for make in (stage2, stage3, stage4):
        st = make(cur)
        connect_thin(st.site)
        bad = foreign(st, known)
        for p, _, _ in bad:  # 플레이어가 둔 것일 수 있으니 그 자리는 건드리지 않는다
            st.site.remove(*p)
        data, n_air = build_json(st)
        print(f"stage{st.n}: 블록 {len(data['blocks'])} (헐기 {n_air}), 기둥 {len(data['fills'])}, 상인 "
              f"{[n['shop'] for n in data['npcs']]}, bounds {data['bounds']}")
        if bad:
            print(f"  설계도에 없는 블록이 있어 비워 둔 자리 {len(bad)}곳: {bad[:10]}")
        for server in servers:
            out = Path(r"C:\Users\junmi") / server / "plugins" / "WoodhavenCore" / "structures" / f"plaza_stage{st.n}.json"
            out.write_text(json.dumps(data, ensure_ascii=False), encoding="utf-8")
        apply(cur, data)
        known |= {(b[0], b[1], b[2]) for b in data["blocks"]}
        NPC_NOW.update(st.npc_at)
        iso_preview.render(cur, HERE / "previews" / f"plaza_stage{st.n}.png", st.title.replace("광장 ", ""))


if __name__ == "__main__":
    main()
