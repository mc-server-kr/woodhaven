"""광장 북동쪽 풀밭(북쪽 길과 광부 오두막 사이)의 요리사 노점 → structures/cook_stall.json.

광장 원점 (2006, 63, 436) 기준 로컬 좌표. 노점 x 21~25, z 5~8 (지붕은 20~26, 4~9), 정면(카운터)은 남쪽 = 분수 쪽.
이 범위(x 20~26, y 1~5, z 4~9)만 비우고 다시 놓는다. 다른 건물·광장은 건드리지 않는다.
실행: python cook_stall.py → 실제 서버·테스트 서버의 plugins/WoodhavenCore/structures/cook_stall.json
게임에서: /wh build cook_stall confirm
"""
import json
from pathlib import Path

ORIGIN = [2006, 63, 436]
X0, X1, Z0, Z1 = 21, 25, 5, 8

palette, blocks = [], []


def put(x, y, z, state):
    if state not in palette:
        palette.append(state)
    blocks.append([x, y, z, palette.index(state)])


# 바닥: 가문비 판자 (풀 대신)
for x in range(X0, X1 + 1):
    for z in range(Z0, Z1 + 1):
        put(x, 0, z, "minecraft:spruce_planks")
# 네 모서리 기둥
for x in (X0, X1):
    for z in (Z0, Z1):
        for y in (1, 2, 3):
            put(x, y, z, "minecraft:stripped_spruce_log[axis=y]")
# 차양: 빨강·하양 줄무늬 양털, 사방으로 한 칸씩 나온다. 가장자리는 계단으로 처마
for x in range(X0 - 1, X1 + 2):
    for z in range(Z0 - 1, Z1 + 2):
        put(x, 4, z, "minecraft:red_wool" if x % 2 == 0 else "minecraft:white_wool")
for x in range(X0 - 1, X1 + 2):
    put(x, 3, Z1 + 1, "minecraft:spruce_slab[type=top]")  # 앞 처마 (카운터 위 그늘)
# 카운터 (남쪽 줄): 통 - 훈연기 - 통, 통 위에 랜턴
put(22, 1, Z1, "minecraft:barrel[facing=up]")
put(23, 1, Z1, "minecraft:smoker[facing=south,lit=true]")
put(24, 1, Z1, "minecraft:barrel[facing=up]")
put(22, 2, Z1, "minecraft:lantern[hanging=false]")
put(24, 2, Z1, "minecraft:lantern[hanging=false]")
# 뒤쪽: 모닥불(연기), 건초, 작업대 대신 장식
put(22, 1, Z0, "minecraft:campfire[facing=south,lit=true,signal_fire=false]")
put(24, 1, Z0, "minecraft:hay_block[axis=y]")
put(24, 2, Z0, "minecraft:decorated_pot[facing=south]")
# 양옆 낮은 울타리 (손님이 앞으로 오게)
for z in (Z0 + 1, Z0 + 2):
    put(X0, 1, z, "minecraft:spruce_fence[east=false,west=false,north=true,south=true]")
    put(X1, 1, z, "minecraft:spruce_fence[east=false,west=false,north=true,south=true]")
# 앞 간판 (차양에 매단 간판, 남쪽을 봄)
put(23, 3, Z1 + 1, "minecraft:spruce_hanging_sign[rotation=0,attached=false]")
# 앞 처마 반 블록은 간판 자리만 비운다
blocks[:] = [b for b in blocks if not (b[0] == 23 and b[1] == 3 and b[2] == Z1 + 1 and palette[b[3]].startswith("minecraft:spruce_slab"))]

data = {
    "name": "요리사 노점",
    "world": "woodhaven",
    "origin": ORIGIN,
    "clear": [[X0 - 1, 1, Z0 - 1, X1 + 1, 5, Z1 + 1]],
    "palette": palette,
    "blocks": blocks,
    "signs": [{"pos": [23, 3, Z1 + 1], "lines": ["요리사", "음식 · 재료", "특제 요리 사요"]}],
    "npcs": [{"shop": "cook", "pos": [23, 1, Z0 + 1], "yaw": 0.0}],
    "bounds": [X0 - 1, 0, Z0 - 1, X1 + 1, 5, Z1 + 1],
}
for server in ("WoodhavenServer", "WoodhavenTestServer"):
    out = Path(r"C:\Users\junmi") / server / "plugins" / "WoodhavenCore" / "structures" / "cook_stall.json"
    out.write_text(json.dumps(data, ensure_ascii=False), encoding="utf-8")
    print(out, len(blocks), "blocks")
