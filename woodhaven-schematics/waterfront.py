"""남쪽 물가 광장: 호수 위 데크 + 낚시 잔교 + 사냥꾼 오두막(남서쪽 물가 땅) + 요리사 노점(데크 위).

광장 원점 (2006, 63, 436) 기준 로컬 좌표. 물 높이 = 로컬 -1, 데크 = 로컬 0 (광장 바닥과 같은 높이).
- 데크: x -18..31, z 46..54. 기둥은 실제 호수 바닥 깊이까지만 (실제 서버 월드를 읽어서)
- 잔교: x 13..15, z 55..62, 끝 전망대 x 11..17, z 62..64
- 사냥꾼 오두막: 도서관 남쪽 물가 땅 x -16..-8, z 35..45, 정면은 동쪽 (광장 쪽 길)
- 요리사 노점: 데크 위 x 20..24, z 48..51, 카운터는 북쪽 (광장 쪽)
비우는 범위는 이 구역들뿐. 광장·다른 건물은 건드리지 않는다.
실행: python waterfront.py → structures/waterfront.json (실제·테스트) + previews/waterfront_top.png
게임에서: /wh build waterfront confirm
"""
import json
import math
import sys
from pathlib import Path

from build_woodhaven import Build, connect_thin, lantern, log, slab, stairs
from market_plaza import rotate
from hunter_lodge import hunter_lodge

sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "tools"))
import terrain_map  # noqa: E402

ORIGIN = (2006, 63, 436)
DX0, DX1, DZ0, DZ1 = -18, 31, 46, 54   # 데크
PIER = (13, 15, 55, 62)                # 잔교 x0, x1, z0, z1
LOOK = (11, 17, 62, 64)                # 전망대

site = Build("waterfront", "", "", seed=310)
_cache = {}


def bed(lx, lz):
    """호수 바닥 높이 (로컬 y). 물·해초가 아닌 첫 블록"""
    x, z = ORIGIN[0] + lx, ORIGIN[2] + lz
    k = (x >> 4, z >> 4)
    if k not in _cache:
        _cache[k] = terrain_map.read_chunk(*k)
    for y in range(ORIGIN[1] - 1, ORIGIN[1] - 30, -1):
        name = "air"
        for s in _cache[k]["sections"]:
            if int(s["Y"]) == y >> 4 and "block_states" in s:
                bs = s["block_states"]
                pal = bs["palette"]
                if len(pal) == 1:
                    name = str(pal[0]["Name"])
                else:
                    bits = max(4, math.ceil(math.log2(len(pal))))
                    per = 64 // bits
                    idx = ((y & 15) * 16 + (z & 15)) * 16 + (x & 15)
                    v = int(bs["data"][idx // per]) & 0xFFFFFFFFFFFFFFFF
                    name = str(pal[(v >> ((idx % per) * bits)) & ((1 << bits) - 1)]["Name"])
        if not any(t in name for t in ("water", "seagrass", "kelp", "air")):
            return y - ORIGIN[1]
    return -12


def pillar(lx, lz):
    for y in range(-1, bed(lx, lz), -1):
        log(site, lx, y, lz, "spruce_log", "y")


# ---- 데크 바닥: 가장자리는 돌벽돌 띠, 안쪽은 가문비 판자에 5칸마다 껍질 벗긴 통나무 줄
for x in range(DX0, DX1 + 1):
    for z in range(DZ0, DZ1 + 1):
        edge = x in (DX0, DX1) or z == DZ1
        if edge:
            site.set(x, 0, z, "stone_bricks" if (x + z) % 4 else "mossy_stone_bricks")
        elif (x - DX0) % 5 == 0:
            log(site, x, 0, z, "stripped_spruce_log", "z")
        else:
            site.set(x, 0, z, "spruce_planks")
# 기둥: 바깥 테두리 6칸마다
for x in range(DX0, DX1 + 1, 6):
    pillar(x, DZ1)
    pillar(x, (DZ0 + DZ1) // 2)
pillar(DX1, DZ1)
# 난간: 남쪽·서쪽·동쪽 (잔교 입구는 비움), 6칸마다 랜턴
for x in range(DX0, DX1 + 1):
    if PIER[0] <= x <= PIER[1]:
        continue
    site.set(x, 1, DZ1, "spruce_fence")
    if (x - DX0) % 6 == 0:
        lantern(site, x, 2, DZ1, hanging=False)
for z in range(DZ0 + 1, DZ1):
    for x in (DX0, DX1):
        site.set(x, 1, z, "spruce_fence")
# 남쪽 난간을 보고 앉는 벤치 (등받이 북쪽)
for x0 in (-6, 0, 6, 26):
    for x in (x0, x0 + 1):
        stairs(site, x, 1, DZ1 - 1, "spruce", "north")
# 화분 대신 이끼 화단 몇 곳
for x in (-3, 3, 9, 19, 29):
    site.set(x, 1, DZ0 + 1, "potted_" + ["azalea_bush", "fern", "red_tulip", "cornflower", "oxeye_daisy"][x % 5])

# ---- 낚시 잔교 + 끝 전망대
for x in range(PIER[0], PIER[1] + 1):
    for z in range(PIER[2], PIER[3] + 1):
        site.set(x, 0, z, "spruce_planks")
for z in range(PIER[2], PIER[3] + 1):
    site.set(PIER[0] - 1, 1, z, "spruce_fence")
    site.set(PIER[1] + 1, 1, z, "spruce_fence")
    if z % 4 == 0:
        pillar(PIER[0], z)
        pillar(PIER[1], z)
for x in range(LOOK[0], LOOK[1] + 1):
    for z in range(LOOK[2], LOOK[3] + 1):
        site.set(x, 0, z, "spruce_planks" if (x + z) % 2 else "stripped_spruce_wood")
for x in range(LOOK[0], LOOK[1] + 1):
    site.set(x, 1, LOOK[3] + 1, "spruce_fence")
for z in range(LOOK[2], LOOK[3] + 2):
    site.set(LOOK[0] - 1, 1, z, "spruce_fence")
    site.set(LOOK[1] + 1, 1, z, "spruce_fence")
for x, z in ((LOOK[0] - 1, LOOK[3] + 1), (LOOK[1] + 1, LOOK[3] + 1)):
    lantern(site, x, 2, z, hanging=False)
for x, z in ((LOOK[0], LOOK[3]), (LOOK[1], LOOK[3]), (LOOK[0], LOOK[2]), (LOOK[1], LOOK[2])):
    pillar(x, z)
site.set(PIER[0] - 1, 1, PIER[2], "spruce_fence")
for x in (LOOK[0] + 1, LOOK[1] - 1):  # 전망대 벤치
    stairs(site, x, 1, LOOK[3], "spruce", "north")
site.set(LOOK[0] + 3, 1, LOOK[3], "barrel", facing="up", open="false")  # 미끼 통

# ---- 사냥꾼 과녁 연습장: 데크 서쪽 끝, 과녁은 동쪽(광장 쪽)을 본다
for z in (48, 51):
    site.set(DX0 + 1, 1, z, "hay_block", axis="y")
    site.set(DX0 + 1, 2, z, "hay_block", axis="y")
    site.set(DX0 + 1, 3, z, "target", power="0")
for z in range(47, 54):  # 사로 칸막이
    if z not in (48, 51):
        site.set(DX0 + 1, 1, z, "spruce_fence") if z in (47, 53) else None

# ---- 요리사 노점 (데크 위, 카운터는 북쪽)
CX0, CX1, CZ0, CZ1 = 20, 24, 48, 51
for x in (CX0, CX1):
    for z in (CZ0, CZ1):
        for y in (1, 2, 3):
            log(site, x, y, z, "stripped_spruce_log", "y")
for x in range(CX0 - 1, CX1 + 2):
    for z in range(CZ0 - 1, CZ1 + 2):
        site.set(x, 4, z, "red_wool" if x % 2 == 0 else "white_wool")
for x in range(CX0 - 1, CX1 + 2):
    if x != 22:
        slab(site, x, 3, CZ0 - 1, "spruce", "top")  # 앞 처마
site.set(22, 3, CZ0 - 1, "spruce_hanging_sign", rotation="8", attached="false", waterlogged="false")
site.set(21, 1, CZ0, "barrel", facing="up", open="false")
site.set(22, 1, CZ0, "smoker", facing="north", lit="true")
site.set(23, 1, CZ0, "barrel", facing="up", open="false")
lantern(site, 21, 2, CZ0, hanging=False)
lantern(site, 23, 2, CZ0, hanging=False)
site.set(21, 1, CZ1, "campfire", facing="north", lit="true", signal_fire="false", waterlogged="false")
site.set(23, 1, CZ1, "hay_block", axis="y")
site.set(23, 2, CZ1, "decorated_pot", facing="north", cracked="false", waterlogged="false")
for z in (CZ0 + 1, CZ1 - 1):
    site.set(CX0, 1, z, "spruce_fence")
    site.set(CX1, 1, z, "spruce_fence")
cook_npc = [22, 1, CZ0 + 1]
signs = [([22, 3, CZ0 - 1], ["요리사", "음식 · 재료", "특제 요리 사요"])]

# ---- 사냥꾼 오두막: 생성 좌표 → 정면이 동쪽 (서쪽 상점 줄과 같은 방향, 시계 방향 1번 회전)
lodge, w, d, hnpc, hsigns = hunter_lodge(side_extras=False)
connect_thin(lodge)
tf = lambda x, z: (-9 - z, 36 + x)
for (x, y, z), (bid, props) in lodge.b.items():
    lx, lz = tf(x, z)
    nb, np_ = rotate(bid, props, 1)
    site.set(lx, y, lz, nb, **np_)
for z in range(1, 6):  # 가죽 말리는 걸대: 오두막 남쪽 데크 위
    site.set(-15 + z, 1, 47, "spruce_fence")
    site.set(-15 + z, 2, 47, ["brown_carpet", "white_carpet", "brown_carpet", "light_gray_carpet", "brown_carpet"][z - 1])
hx, hy, hz = hnpc
hunter_npc = [tf(hx, hz)[0], hy, tf(hx, hz)[1]]
for p, lines in hsigns:
    signs.append(([tf(p[0], p[2])[0], p[1], tf(p[0], p[2])[1]], lines))

connect_thin(site)

# ---- JSON
palette, index, blocks = [], {}, []
for (x, y, z), (bid, props) in sorted(site.b.items()):
    s = "minecraft:" + bid + ("[" + ",".join(f"{k}={v}" for k, v in sorted(props.items())) + "]" if props else "")
    if s not in index:
        index[s] = len(palette)
        palette.append(s)
    blocks.append([x, y, z, index[s]])
data = {
    "name": "남쪽 물가 광장 (데크·잔교·사냥꾼·요리사)",
    "world": "woodhaven",
    "origin": list(ORIGIN),
    "clear": [
        [DX0, 1, DZ0, DX1, 6, DZ1],                         # 데크 위 (옛 호숫가 울타리 포함)
        [PIER[0] - 1, 1, PIER[2], PIER[1] + 1, 3, PIER[3]],  # 잔교
        [LOOK[0] - 1, 1, LOOK[2], LOOK[1] + 1, 3, LOOK[3] + 1],
        [-17, 1, 35, -7, 16, 45],                           # 사냥꾼 오두막 터 (도서관 남쪽)
    ],
    "palette": palette,
    "blocks": blocks,
    "signs": [{"pos": p, "lines": l} for p, l in signs],
    "npcs": [{"shop": "hunter", "pos": hunter_npc, "yaw": -90.0}, {"shop": "cook", "pos": cook_npc, "yaw": 180.0}],
    "bounds": [-18, -1, 35, 32, 8, 65],
}
for server in ("WoodhavenServer", "WoodhavenTestServer"):
    out = Path(r"C:\Users\junmi") / server / "plugins" / "WoodhavenCore" / "structures" / "waterfront.json"
    out.write_text(json.dumps(data, ensure_ascii=False), encoding="utf-8")
print("blocks", len(blocks), "hunter", hunter_npc, "cook", cook_npc)

# ---- 위에서 본 미리보기 (가장 높은 블록 색)
from PIL import Image, ImageDraw  # noqa: E402

COL = {"spruce_planks": (122, 90, 54), "stripped_spruce_log": (156, 116, 72), "stone_bricks": (150, 150, 150),
       "mossy_stone_bricks": (118, 134, 106), "spruce_fence": (94, 67, 38), "lantern": (255, 204, 68),
       "red_wool": (176, 46, 38), "white_wool": (233, 236, 236), "spruce_log": (61, 43, 26), "hay_block": (217, 180, 74),
       "target": (230, 230, 230), "dark_oak_stairs": (58, 39, 20), "dark_oak_planks": (62, 42, 22)}
top = {}
for (x, y, z), (bid, _) in site.b.items():
    if (x, z) not in top or y > top[(x, z)][0]:
        top[(x, z)] = (y, bid)
S = 8
xs = [k[0] for k in top]
zs = [k[1] for k in top]
img = Image.new("RGB", ((max(xs) - min(xs) + 3) * S, (max(zs) - min(zs) + 3) * S), (50, 90, 200))
dr = ImageDraw.Draw(img)
for (x, z), (y, bid) in top.items():
    c = COL.get(bid, (110, 80, 50) if "stairs" in bid or "slab" in bid else (140, 120, 100))
    px, pz = (x - min(xs) + 1) * S, (z - min(zs) + 1) * S
    dr.rectangle([px, pz, px + S - 1, pz + S - 1], fill=c)
for (x, y, z), lab in ((hunter_npc, "H"), (cook_npc, "C")):
    px, pz = (x - min(xs) + 1) * S, (z - min(zs) + 1) * S
    dr.ellipse([px, pz, px + S, pz + S], fill=(255, 0, 255))
(Path(__file__).parent / "previews").mkdir(exist_ok=True)
img.save(Path(__file__).parent / "previews" / "waterfront_top.png")
