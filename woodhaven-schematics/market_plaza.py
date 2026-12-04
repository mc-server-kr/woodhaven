"""우드헤이븐 중앙 광장 + 직업별 상점 건물 설계 → 서버 플러그인(WoodhavenCore)용 JSON.

월드 기준점 origin = (2006, 63, 436). 로컬 y=0 이 광장 바닥 블록(월드 63).
- 광장: x -8..40, z -1..45 (서쪽 연못과 북쪽 협곡 앞을 메운 자리), 가운데 분수
- 북쪽 줄 (입구가 남쪽): 목재 창고(목재상), 석공 작업장(건축 자재상), 온실(원예상), 사이 간격 9칸
- 서쪽 (입구가 동쪽): 대장간(대장장이), 도서관(사서)
- 동쪽 (입구가 서쪽): 염색 공방(염색공), 그 북쪽으로 호수 부두와 물 위 낚시 오두막(어부)
- 건물 바닥은 광장과 같은 높이 (상인이 플레이어와 같은 높이에 선다)
- 북쪽 뒤의 협곡을 메우고 가문비나무를 심는다
"""
import json
import sys
from pathlib import Path

from build_woodhaven import Build, connect_thin, lantern, log, save_litematic, slab, stairs
import village_shops as vs

ORIGIN = (2006, 63, 436)
OUT_JSON = Path(r"C:\Users\junmi\WoodhavenServer\plugins\WoodhavenCore\structures\market.json")

CW = {"north": "east", "east": "south", "south": "west", "west": "north"}

FLOOR_MIX = [("stone_bricks", 35), ("cobblestone", 20), ("andesite", 15), ("mossy_cobblestone", 10),
             ("mossy_stone_bricks", 10), ("gravel", 6), ("coarse_dirt", 4)]


def rotate(bid, props, k):
    """블록 상태를 위에서 볼 때 시계 방향으로 90도 x k 회전 (좌표 변환은 따로)."""
    p = dict(props)
    for _ in range(k % 4):
        if p.get("facing") in CW:
            p["facing"] = CW[p["facing"]]
        if p.get("axis") in ("x", "z"):
            p["axis"] = "z" if p["axis"] == "x" else "x"
        if "rotation" in p:
            p["rotation"] = str((int(p["rotation"]) + 4) % 16)
        if bid.endswith("_fence") or bid in ("glass_pane", "iron_bars"):
            p.update({CW[s]: v for s, v in [(s, p.get(s, "false")) for s in ("north", "east", "south", "west")]})
    return bid, p


# 위에서 볼 때 시계 방향 회전 수 → 상인이 바라보는 yaw (생성 좌표에서 상인은 북쪽=정면을 봄)
YAW = {1: -90.0, 2: 0.0, 3: 90.0}

BUILDINGS = [
    # (만드는 함수, 상점 id, 회전, 생성 좌표 → 로컬 좌표)
    (vs.lumber_shed, "lumber", 2, lambda w, d: lambda x, z: (-10 + w - 1 - x, -2 - z)),
    (vs.mason_workshop, "mason", 2, lambda w, d: lambda x, z: (10 + w - 1 - x, -2 - z)),
    (vs.greenhouse, "garden", 2, lambda w, d: lambda x, z: (28 + w - 1 - x, -2 - z)),
    (vs.smithy, "smith", 1, lambda w, d: lambda x, z: (-8 - z, 12 + x)),
    (vs.library, "librarian", 1, lambda w, d: lambda x, z: (-8 - z, 26 + x)),
    (vs.dye_house, "dyer", 3, lambda w, d: lambda x, z: (32 + z, 35 + w - 1 - x)),
    (vs.fishing_hut, "fisher", 3, lambda w, d: lambda x, z: (59 + z, 26 + w - 1 - x)),
    (vs.miner_shed, "miner", 3, lambda w, d: lambda x, z: (33 + z, 6 + w - 1 - x)),
]


def main():
    site = Build("woodhaven_market_plaza", "우드헤이븐 중앙 광장과 상점가", "서쪽 호숫가 광장, 직업별 상점, 부두", seed=101)

    # ---- 원형 광장 (분수 중심 14, 29, 반지름 16). 원 밖은 풀밭, 동쪽 x 32~ 는 염색 공방·부두 입구 돌바닥
    X0, X1, Z0, Z1 = -8, 40, -1, 45
    cx, cz, R = 14, 29, 16
    dist = lambda x, z: ((x - cx) ** 2 + (z - cz) ** 2) ** 0.5
    wild = ["poppy", "dandelion", "oxeye_daisy", "cornflower", "short_grass", "short_grass", "fern"]
    for x in range(X0, X1 + 1):
        for z in range(Z0, Z1 + 1):
            r = dist(x, z)
            if x > 31:
                site.set(x, 0, z, site.pick(FLOOR_MIX))
            elif r <= R:
                if r > R - 1:
                    site.set(x, 0, z, "mossy_stone_bricks" if (x + z) % 3 == 0 else "polished_andesite")
                elif 7 < r <= 7.9:
                    site.set(x, 0, z, "polished_andesite")
                elif 5.3 < r <= 7:
                    site.set(x, 0, z, "smooth_stone")
                else:
                    site.set(x, 0, z, site.pick(FLOOR_MIX))
            else:
                site.set(x, 0, z, "grass_block", snowy="false")
                if site.rng.random() < 0.08:
                    site.set(x, 1, z, wild[site.rng.randrange(len(wild))])
    # 네 방향 길: 북(석공 작업장), 남(호숫가 계단), 동(부두), 서(도서관). 원 안에서는 바퀴살 무늬
    for z in range(Z0, Z1 + 1):
        for x in (13, 14, 15):
            if dist(x, z) > 7.9:
                site.set(x, 0, z, "stone_bricks")
                site.remove(x, 1, z)
        for x in (12, 16):
            if dist(x, z) > R:
                site.set(x, 0, z, "polished_andesite")
                site.remove(x, 1, z)
    for x in range(X0, X1 + 1):
        for z in (28, 29, 30):
            if dist(x, z) > 7.9:
                site.set(x, 0, z, "stone_bricks")
                site.remove(x, 1, z)
        for z in (27, 31):
            if dist(x, z) > R and x <= 31:
                site.set(x, 0, z, "polished_andesite")
                site.remove(x, 1, z)

    # ---- 큰 분수: 지름 9칸 수반, 가운데 2단 (위층 십자 모양에서 물이 네 방향으로 쏟아짐)
    rim = []
    for x in range(cx - 6, cx + 7):
        for z in range(cz - 6, cz + 7):
            r = dist(x, z)
            if r <= 4.4:
                site.set(x, 0, z, "water", level="0")
                glow = abs(r - 3) < 0.5 and (x == cx or z == cz or abs(x - cx) == abs(z - cz))
                if glow:
                    site.set(x, -1, z, "sea_lantern")
                else:
                    site.set(x, -1, z, "water", level="0")
                site.set(x, -2, z, "stone_bricks")
            elif r <= 5.3:
                site.set(x, 0, z, "stone_bricks")
                site.set(x, 1, z, "chiseled_stone_bricks" if x == cx or z == cz else "stone_bricks")
                rim.append((x, z, abs(abs(x - cx) - abs(z - cz))))
    for x, z, _ in sorted(rim, key=lambda t: t[2])[:4]:  # 테두리 대각선 네 곳 랜턴
        lantern(site, x, 2, z, hanging=False)
    for y in (0, 1):
        site.set(cx, y, cz, "stone_bricks")
    for dx in (-1, 0, 1):  # 위층 받침 3x3
        for dz in (-1, 0, 1):
            site.set(cx + dx, 2, cz + dz, "chiseled_stone_bricks" if dx == dz == 0 else "stone_bricks")
    for dx, dz in [(0, 0), (1, 0), (-1, 0), (0, 1), (0, -1)]:
        site.set(cx + dx, 3, cz + dz, "water", level="0")  # 십자 위 물이 가장자리로 흘러넘친다
    for dx in (-1, 1):
        for dz in (-1, 1):
            site.set(cx + dx, 3, cz + dz, "chiseled_stone_bricks")
            lantern(site, cx + dx, 4, cz + dz, hanging=False)
    # 분수를 바라보는 벤치 네 쌍
    for x, z, face in [(cx - 8, cz - 5, "west"), (cx - 8, cz - 4, "west"), (cx + 8, cz - 5, "east"),
                       (cx + 8, cz - 4, "east"), (cx - 8, cz + 4, "west"), (cx - 8, cz + 5, "west"),
                       (cx + 8, cz + 4, "east"), (cx + 8, cz + 5, "east")]:
        stairs(site, x, 1, z, "spruce", face)

    # ---- 팔걸이 가로등 (기둥 + 울타리 팔 + 매단 랜턴): 원 둘레 8곳, 팔은 분수 쪽으로
    for x, z, dx, dz in [(cx - 10, cz - 10, 1, 0), (cx + 10, cz - 10, -1, 0), (cx - 10, cz + 10, 1, 0),
                         (cx + 10, cz + 10, -1, 0), (cx - 4, cz - 13, 0, 1), (cx + 4, cz - 13, 0, 1),
                         (cx - 4, cz + 13, 0, -1), (cx + 4, cz + 13, 0, -1)]:
        log(site, x, 1, z, "stripped_spruce_log", "y")
        log(site, x, 2, z, "stripped_spruce_log", "y")
        site.set(x, 3, z, "spruce_fence")
        site.set(x + dx, 3, z + dz, "spruce_fence")
        slab(site, x, 4, z, "spruce")
        lantern(site, x + dx, 2, z + dz, hanging=True)

    # ---- 원 밖 풀밭 섬 (나무와 낙엽·들꽃)
    islands = [(-4, 6, "AZALEA"), (29, 13, "AZALEA"), (29, 43, "AZALEA"), (-4, 42, "REDWOOD"), (-4, 20, "REDWOOD")]
    for gx, gz, _ in islands:
        for dx in range(-2, 3):
            for dz in range(-2, 3):
                if abs(dx) + abs(dz) <= 3 and dist(gx + dx, gz + dz) > R:
                    site.set(gx + dx, 0, gz + dz, "grass_block", snowy="false")
                    site.remove(gx + dx, 1, gz + dz)
                    if (dx, dz) != (0, 0) and abs(dx) + abs(dz) >= 2:
                        roll = site.rng.random()
                        if roll < 0.3:
                            site.set(gx + dx, 1, gz + dz, "leaf_litter", facing="north",
                                     segment_amount=str(site.rng.randint(1, 4)))
                        elif roll < 0.5:
                            site.set(gx + dx, 1, gz + dz, "wildflowers", facing="east",
                                     flower_amount=str(site.rng.randint(2, 4)))

    # ---- 호숫가(남쪽) 낮은 울타리, 중심길 끝은 물가로 내려가는 계단
    for x in range(-7, 30):
        if x in (13, 14, 15):
            stairs(site, x, 0, 46, "stone_brick", "north")
            stairs(site, x, -1, 47, "stone_brick", "north")
            continue
        site.set(x, 0, 46, "grass_block", snowy="false")
        site.set(x, 1, 46, "spruce_fence")
        if x in (0, 8, 20, 28):
            lantern(site, x, 2, 46, hanging=False)

    # ---- 상점 앞 소품
    for x, y, z in [(1, 1, -1), (2, 1, -1), (1, 2, -1)]:  # 목재 창고: 통과 원목 더미
        site.set(x, y, z, "barrel", facing="up", open="false")
    for x, y in [(3, 1), (4, 1), (3, 2)]:
        log(site, x, y, -1, "spruce_log", "x")
    site.set(24, 1, -1, "composter", level="0")  # 농부: 호박, 수박, 건초
    site.set(25, 1, -1, "pumpkin")
    site.set(26, 1, -1, "pumpkin")
    site.set(26, 1, 0, "hay_block", axis="y")
    site.set(27, 1, -1, "melon")
    site.set(-7, 1, 22, "anvil", facing="north")  # 대장간: 모루와 담금질 물통
    site.set(-6, 1, 22, "water_cauldron", level="3")
    site.set(-7, 1, 25, "potted_azalea_bush")  # 도서관: 화분
    site.set(-7, 1, 33, "potted_fern")
    # ---- 안내 표지판 (스폰 옆)
    site.set(16, 1, 36, "spruce_sign", rotation="4", waterlogged="false")
    signs = [([16, 1, 36], ["우드헤이븐 광장", "북: 목재·건축·농부", "서: 대장간·도서관", "동: 염색·광부·부두 어부"])]

    # ---- 동쪽 부두 (x 41..52 다리, 53..58 데크, 59~ 낚시 오두막)
    for x in range(41, 59):
        for z in (range(28, 31) if x < 53 else range(25, 34)):
            site.set(x, 0, z, "spruce_planks")
    for x in range(41, 53):
        for z in (27, 31):
            site.set(x, 1, z, "spruce_fence")
    for x in range(53, 59):
        for z in (24, 34):
            site.set(x, 1, z, "spruce_fence")
    for z in list(range(24, 28)) + list(range(31, 35)):
        site.set(53, 1, z, "spruce_fence")
    corners = [(53, 24), (53, 34), (58, 24), (58, 34)]
    for x, z in [(44, 27), (48, 27), (52, 27), (44, 31), (48, 31), (52, 31)] + corners:
        for y in range(-4, 0):
            log(site, x, y, z, "spruce_log", "y")
        if (x, z) in corners:
            lantern(site, x, 2, z, hanging=False)
    stairs(site, 56, 1, 26, "spruce", "east")  # 벤치
    stairs(site, 56, 1, 32, "spruce", "east")

    # ---- 직업별 상점 건물
    npcs = []
    for make, shop, k, mapping in BUILDINGS:
        b, w, d, (nx, ny, nz), b_signs = make()
        to_local = mapping(w, d)
        for (x, y, z), (bid, props) in b.b.items():
            lx, lz = to_local(x, z)
            rb, rp = rotate(bid, props, k)
            site.set(lx, y, lz, rb, **rp)
        lx, lz = to_local(nx, nz)
        npcs.append({"shop": shop, "pos": [lx, ny, lz], "yaw": YAW[k]})
        for (x, y, z), lines in b_signs:
            sx, sz = to_local(x, z)
            signs.append(([sx, y, sz], lines))

    # ---- 북쪽 뒤 협곡 자리에 심을 가문비나무 (메운 뒤 잔디 위)
    trees = [[8, 3, -22, "MEGA_REDWOOD"], [20, 3, -31, "REDWOOD"], [30, 3, -20, "TALL_REDWOOD"],
             [33, 3, -33, "REDWOOD"]] + [[gx, 1, gz, t] for gx, gz, t in islands]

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
        "name": "우드헤이븐 중앙 광장과 상점가",
        "world": "woodhaven",
        "origin": list(ORIGIN),
        "clear": [[-18, 1, -13, 43, 26, 48], [41, 1, 22, 67, 14, 36]],
        "fills": [
            # 광장과 서쪽 건물 바닥 아래 (연못, 빈 공간)
            {"box": [-18, -13, 42, 45], "top": -1, "depth": 12, "block": "minecraft:dirt"},
            # 북쪽 뒤 협곡: 주변 땅 높이(월드 65)까지 흙, 맨 위는 잔디
            {"box": [2, -38, 38, -14], "top": 2, "depth": 50, "block": "minecraft:dirt",
             "surface": "minecraft:grass_block[snowy=false]"},
        ],
        "palette": palette,
        "blocks": blocks,
        "signs": [{"pos": p, "lines": l} for p, l in signs],
        "npcs": npcs,
        "trees": trees,
        "spawn": [14, 1, 37],
        "bounds": [-18, -5, -13, 67, 26, 48],
    }
    # ---- 부분 설치: 건물 사이 광장(x -7..31)과 광부 오두막 자리만. 기존 상점 건물·부두는 건드리지 않는다
    PLAZA_BOX = (-6, 0, 30, 45)  # 건물 처마·간판 줄(x -7, z -1, x 31)은 제외
    MINER_BOX = (32, 4, 41, 13)
    inside = lambda x, z, b: b[0] <= x <= b[2] and b[1] <= z <= b[3]
    keep = [blk for blk in blocks if inside(blk[0], blk[2], PLAZA_BOX) or inside(blk[0], blk[2], MINER_BOX)]
    used = sorted({blk[3] for blk in keep})
    remap = {old: i for i, old in enumerate(used)}
    update = {
        "name": "우드헤이븐 원형 광장·광부 상점 (부분 설치)",
        "world": "woodhaven",
        "origin": list(ORIGIN),
        "clear": [[PLAZA_BOX[0], 1, PLAZA_BOX[1], PLAZA_BOX[2], 22, PLAZA_BOX[3]],
                  [MINER_BOX[0], 1, MINER_BOX[1], MINER_BOX[2], 14, MINER_BOX[3]]],
        "palette": [palette[i] for i in used],
        "blocks": [[x, y, z, remap[i]] for x, y, z, i in keep],
        "signs": [{"pos": p, "lines": l} for p, l in signs
                  if inside(p[0], p[2], PLAZA_BOX) or inside(p[0], p[2], MINER_BOX)],
        "npcs": [n for n in npcs if n["shop"] == "miner"],
        "trees": [[gx, 1, gz, t] for gx, gz, t in islands],
        "spawn": [14, 1, 37],
        "bounds": [MINER_BOX[0], -5, MINER_BOX[1], MINER_BOX[2], 14, MINER_BOX[3]],
    }
    (OUT_JSON.parent / "plaza_update.json").write_text(json.dumps(update, ensure_ascii=False), encoding="utf-8")
    print(f"plaza_update.json: {len(update['blocks'])} blocks, npcs {update['npcs']}")

    OUT_JSON.parent.mkdir(parents=True, exist_ok=True)
    OUT_JSON.write_text(json.dumps(data, ensure_ascii=False), encoding="utf-8")
    print(f"{OUT_JSON.name}: {len(blocks)} blocks, {len(palette)} states")
    for n in npcs:
        print("  npc", n)
    path, size, _ = save_litematic(site)
    print(path.name, size)
    if "--preview" in sys.argv:
        from preview import render
        render(site, Path(__file__).parent / "previews" / "woodhaven_market_plaza.png")


if __name__ == "__main__":
    main()
