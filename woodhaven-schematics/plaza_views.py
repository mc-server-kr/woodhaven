"""테스트 서버용: 광장을 1~4단계 중 아무 모습으로나 바로 바꾸는 구조물 → structures/plaza_view{1..4}.json (테스트 서버만).

plaza_stages.py 가 만든 단계 설계도를 실제 월드(스냅숏) 위에 차례로 덮어 단계별 모습을 계산하고,
어느 단계에서든 바뀌는 칸 전체를 그 단계의 블록(없으면 공기)으로 맞춘다. 순서와 상관없이 몇 번이든 바꿀 수 있다.
게임에서: /wh build plaza_view3 confirm  (마을 목표 진행 기록은 바뀌지 않는다)
실행: uv run --with nbtlib --with numpy --with litemapy python plaza_views.py  (plaza_stages.py 를 먼저 실행)
"""
import json
from pathlib import Path

import plaza_stages as ps

TEST = Path(r"C:\Users\junmi\WoodhavenTestServer\plugins\WoodhavenCore\structures")
NAMES = ["1단계 · 지금 광장", "2단계 · 성장한 광장", "3단계 · 번성한 무역항", "4단계 · 우드헤이븐 중심항"]


def base_signs():
    """1단계 설계도들의 표지판 (로컬 좌표 → 글)"""
    out = {}
    root = Path(r"C:\Users\junmi\WoodhavenServer\plugins\WoodhavenCore\structures")
    for name in ("market", "waterfront", "cook_stall", "plaza_update"):
        j = json.loads((root / f"{name}.json").read_text(encoding="utf-8"))
        ox, oy, oz = j["origin"]
        for s in j["signs"]:
            p = s["pos"]
            out[(p[0] + ox - ps.ORIGIN[0], p[1] + oy - ps.ORIGIN[1], p[2] + oz - ps.ORIGIN[2])] = s["lines"]
    return out


def main():
    cur = dict(ps.world())
    ps.apply(cur, json.loads((TEST / "plaza_signs.json").read_text(encoding="utf-8")))  # 안내판은 모든 단계에 있다
    views = [dict(cur)]
    signs = [base_signs()]
    for n in (2, 3, 4):
        data = json.loads((TEST / f"plaza_stage{n}.json").read_text(encoding="utf-8"))
        ps.apply(cur, data)
        views.append(dict(cur))
        sg = dict(signs[-1])
        for s in data["signs"]:
            sg[tuple(s["pos"])] = s["lines"]
        signs.append(sg)
    changed = {p for p in set().union(*views) if len({v.get(p) for v in views}) > 1}
    # 분수 둘레: 물줄기는 월드에서 흘러 생긴 것이라 설계도에 없다. 칸 전체를 맞춰야 앞 단계 물줄기가 남지 않는다
    changed |= {(x, y, z) for x in range(ps.CX - 8, ps.CX + 9) for z in range(ps.CZ - 8, ps.CZ + 9) for y in range(1, 11)
                if ps.dist(x, z) <= 7.5}
    npcs = [{"shop": k, "pos": [x, 1, z], "yaw": ps.YAW[r]} for k, (r, x, z) in ps.SHOPS.items()]
    for i, view in enumerate(views):
        pal, idx, blocks = [], {}, []
        for p in sorted(changed, key=lambda t: (t[1], t[0], t[2])):
            s = view.get(p, "minecraft:air")
            if s not in idx:
                idx[s] = len(pal)
                pal.append(s)
            blocks.append([*p, idx[s]])
        xs, ys, zs = zip(*[b[:3] for b in blocks])
        data = {"name": f"광장 보기: {NAMES[i]} (테스트용)", "world": "woodhaven", "origin": list(ps.ORIGIN), "clear": [],
                "fills": [], "palette": pal, "blocks": blocks,
                "signs": [{"pos": list(p), "lines": l} for p, l in signs[i].items()
                          if p in changed and "sign" in view.get(p, "")],
                "npcs": npcs, "npc_mode": "listed", "trees": [],
                "bounds": [min(xs), min(ys), min(zs), max(xs), max(ys), max(zs)]}
        (TEST / f"plaza_view{i + 1}.json").write_text(json.dumps(data, ensure_ascii=False), encoding="utf-8")
        print(f"plaza_view{i + 1}: 블록 {len(blocks)}, 표지판 {len(data['signs'])}")


if __name__ == "__main__":
    main()
