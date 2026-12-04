"""광장 북서쪽 풀밭(목재 창고 남쪽, 대장간 북쪽)의 사냥꾼 오두막 → structures/hunter_lodge.json.

생성 좌표(정면 = 북쪽 z=0)로 짓고, 180도 돌려 정면이 남쪽(분수 쪽)을 보게 놓는다.
광장 로컬: 건물 x -2..6, z 3..9 (처마 포함 x -3..7, z 2..10), 옆 소품까지 x -6..8, z 1..12.
이 범위만 비우고 다시 놓는다. 다른 건물·광장은 건드리지 않는다.
실행: python hunter_lodge.py → 실제·테스트 서버 structures/hunter_lodge.json + previews/hunter_lodge.png
게임에서: /wh build hunter_lodge confirm
"""
import json
from pathlib import Path

from build_woodhaven import (COBBLE_MIX, Build, chimney, gable_house, hang_lantern, lantern, log, log_pile, stairs,
                             window, connect_thin)
from market_plaza import rotate
import village_shops as vs

ORIGIN = [2006, 63, 436]
XB, ZF = -2, 9  # 생성 x=0 → 로컬 x XB+w-1, 생성 z=0(정면) → 로컬 z ZF


def hunter_lodge(side_extras=True):
    """사냥꾼: 가로 통나무 벽 오두막. 정면 판매창, 옆 과녁(건초 위 과녁 블록), 가죽 말리는 걸대, 장작 더미, 굴뚝."""
    b = Build("hunter", "", "", seed=209)
    w, d, base = 9, 7, 0
    m = dict(found=COBBLE_MIX, floor="spruce_planks", wall="spruce_log", gable="dark_oak_planks",
             beam="stripped_dark_oak_log", post="stripped_spruce_log", roof="dark_oak", ridge="dark_oak_planks")
    g = gable_house(b, w, d, wall_h=4, mats=m, base=base, flare=True, log_walls=True, corner_notches=True)
    top, mid = g["top"], g["mid"]
    window(b, "west", 3, base + 2, base + 3, 0, flowerbed=False)
    window(b, "east", 3, base + 2, base + 3, w - 1, flowerbed=False)
    npc, signs = vs.shop_front(b, g, w, base, 1, [5, 6, 7], ["사냥꾼", "가죽 · 고기 · 전리품"])
    # 정면: 문 위 해골 장식(사냥 전리품), 양옆 랜턴
    b.set(1, top, -1, "skeleton_wall_skull", facing="north")
    # 문 앞 차양 + 디딤 계단
    for x in range(0, 3):
        stairs(b, x, top - 1, -1, "dark_oak", "north", half="top") if x != 1 else None
    stairs(b, 1, 0, -1, "spruce", "north")
    # 안: 훈연기, 작업대 대신 화살 제작대, 상자, 통
    b.set(1, base + 1, d - 2, "smoker", facing="north", lit="true")
    b.set(2, base + 1, d - 2, "fletching_table")
    b.set(w - 2, base + 1, d - 2, "chest", facing="north", type="single", waterlogged="false")
    b.set(w - 3, base + 1, d - 2, "barrel", facing="up", open="false")
    b.set(1, base + 1, 1, "hay_block", axis="y")
    hang_lantern(b, mid, 3, top - 1, g["ry"](mid) - 1)
    # 굴뚝 (뒤쪽 동편)
    chimney(b, w, d - 2, 0, top + 4, COBBLE_MIX)
    if not side_extras:  # 물가 광장에서는 과녁·걸대를 데크 쪽에 따로 둔다
        log_pile(b, w - 2, -3, 3, 2, "x")
        return b, w, d, npc, signs
    # 서쪽 바깥: 과녁 연습장 (건초 2단 + 과녁), 화살 꽂힌 느낌으로 울타리
    for z in (1, 4):
        b.set(-3, 0, z, "hay_block", axis="y")
        b.set(-3, 1, z, "hay_block", axis="y")
        b.set(-3, 2, z, "target", power="0")
    # 동쪽 바깥: 가죽 말리는 걸대 (울타리 + 갈색·하양 카펫)
    for z in range(1, 6):
        b.set(w + 1, 1, z, "spruce_fence")
        b.set(w + 1, 2, z, ["brown_carpet", "white_carpet", "brown_carpet", "light_gray_carpet", "brown_carpet"][z - 1])
    # 앞쪽 장작 더미, 통
    log_pile(b, w - 2, -3, 3, 2, "x")
    b.set(w + 1, 0, -2, "barrel", facing="up", open="false")
    lantern(b, w + 1, 1, -2, hanging=False)
    return b, w, d, npc, signs


def main():
    b, w, d, npc, signs = hunter_lodge()
    connect_thin(b)
    tf = lambda x, z: (XB + w - 1 - x, ZF - z)
    site = Build("hunter_site", "", "")
    for (x, y, z), (bid, props) in b.b.items():
        lx, lz = tf(x, z)
        nb, np_ = rotate(bid, props, 2)
        site.set(lx, y, lz, nb, **np_)
    # 문 앞에서 광장까지 오솔길 (흙길)
    door_x, _ = tf(1, -1)
    for lz in range(ZF + 1, 16):
        site.set(door_x, 0, lz, "dirt_path")
    palette, index, blocks = [], {}, []
    for (x, y, z), (bid, props) in sorted(site.b.items()):
        s = "minecraft:" + bid + ("[" + ",".join(f"{k}={v}" for k, v in sorted(props.items())) + "]" if props else "")
        if s not in index:
            index[s] = len(palette)
            palette.append(s)
        blocks.append([x, y, z, index[s]])
    xs = [k[0] for k in site.b]
    zs = [k[2] for k in site.b]
    nx, ny, nz = npc
    nlx, nlz = tf(nx, nz)
    data = {
        "name": "사냥꾼 오두막",
        "world": "woodhaven",
        "origin": ORIGIN,
        "clear": [[min(xs), 1, min(zs), max(xs), 16, max(zs)]],
        "palette": palette,
        "blocks": blocks,
        "signs": [{"pos": list((*tf(p[0], p[2])[:1], p[1], tf(p[0], p[2])[1])), "lines": l} for p, l in signs],
        "npcs": [{"shop": "hunter", "pos": [nlx, ny, nlz], "yaw": 0.0}],
        "bounds": [min(xs), 0, min(zs), max(xs), 16, max(zs)],
    }
    for server in ("WoodhavenServer", "WoodhavenTestServer"):
        out = Path(r"C:\Users\junmi") / server / "plugins" / "WoodhavenCore" / "structures" / "hunter_lodge.json"
        out.write_text(json.dumps(data, ensure_ascii=False), encoding="utf-8")
    print("blocks", len(blocks), "x", min(xs), max(xs), "z", min(zs), max(zs), "npc", data["npcs"], "signs", data["signs"])
    try:
        from preview import render
        render(b, Path(__file__).parent / "previews" / "hunter_lodge.png")
    except Exception as e:
        print("preview skipped:", e)


if __name__ == "__main__":
    main()
