"""이그니스 스킬 이펙트 모델 변환기 (v3): fx_v3/json/fx_*.json + fx_v3/ignis_fx_{armor,glow}.png
 -> 리소스팩 아이템 모델 woodhaven:item/skill/ignis_<이름>, 아이템 woodhaven:ignis_fx_<이름>  (이름 = fx_ 뗀 것: tail_arc, shock_ring ...)
 - 납품 JSON 은 이미 X/Z +8, UV 는 텍스처 크기(128)에 맞춰 0~16 으로 되어 있다 (UV 가 64 고정이던 옛 변환기와 다름)
 - 모델마다 바닥 가로세로 상자의 가운데를 모델 가운데(8)로 모은다 (클라이언트 엔티티 컬링 모드 대응). 모은 만큼은 표시할 때 되돌린다.
 - 좌표 -16..32, 큐브 150 이하, 회전 0 검사를 한다
실행: python ignis_fx.py  → IgnisFxParts.java 를 쓰고 검사 결과를 보여 준다
"""
import json
from pathlib import Path

HERE = Path(__file__).parent
SRC = HERE / "fx_v3"
NAMES = ["fireball", "flame_pellet", "eruption_mark", "lava_pool", "fire_pillars", "marker_ring", "meteor_a", "meteor_b", "meteor_c"]


def _bbox(els):
    mn = [min(min(e["from"][i], e["to"][i]) for e in els) for i in range(3)]
    mx = [max(max(e["from"][i], e["to"][i]) for e in els) for i in range(3)]
    return mn, mx


def _shift(els, dx, dz):
    out = []
    for e in els:
        e = json.loads(json.dumps(e))
        e["from"][0] += dx
        e["to"][0] += dx
        e["from"][2] += dz
        e["to"][2] += dz
        if "rotation" in e:
            e["rotation"]["origin"][0] += dx
            e["rotation"]["origin"][2] += dz
        out.append(e)
    return out


def centered():
    """(모델들, 텍스처 파일 2장, 옮긴 양(offset))"""
    models, offsets = {}, {}
    for name in NAMES:
        els = json.loads((SRC / "json" / f"fx_{name}.json").read_text(encoding="utf-8"))["elements"]
        assert len(els) <= 150, (name, "큐브가 150개를 넘음")
        mn, mx = _bbox(els)
        cx, cz = (mn[0] + mx[0]) / 2, (mn[2] + mx[2]) / 2
        models[name] = _shift(els, 8 - cx, 8 - cz)
        offsets[name] = (round(cx - 8, 4), round(cz - 8, 4))
    tex = {0: (SRC / "ignis_fx_armor.png").read_bytes(), 1: (SRC / "ignis_fx_glow.png").read_bytes()}
    return models, tex, offsets


def java():
    _, _, off = centered()
    lines = ["package kr.woodhaven.core;", "", "import java.util.Map;", "",
             "/** ignis_fx.py 가 만든 파일 (직접 고치지 마세요). 이펙트 모델을 표시 위치로 모으면서 옮긴 양(모델 단위: x, z) */",
             "final class IgnisFxParts {", "    static final Map<String, float[]> OFFSET = Map.ofEntries("]
    items = list(off.items())
    for i, (n, (ox, oz)) in enumerate(items):
        lines.append(f'            Map.entry("{n}", new float[]{{{ox}f, {oz}f}}){"," if i < len(items) - 1 else ""}')
    lines += ["    );", "", "    private IgnisFxParts() {", "    }", "}", ""]
    return chr(10).join(lines)


def files(ns="woodhaven"):
    models, tex, _ = centered()
    out = {f"assets/{ns}/textures/item/skill/ignis_fx_armor.png": tex[0], f"assets/{ns}/textures/item/skill/ignis_fx_glow.png": tex[1]}
    texs = {"0": f"{ns}:item/skill/ignis_fx_armor", "1": f"{ns}:item/skill/ignis_fx_glow", "particle": f"{ns}:item/skill/ignis_fx_armor"}
    for name, els in models.items():
        out[f"assets/{ns}/models/item/skill/ignis_{name}.json"] = json.dumps(
            {"texture_size": [16, 16], "textures": texs, "elements": els}).encode()
        out[f"assets/{ns}/items/ignis_fx_{name}.json"] = json.dumps(
            {"model": {"type": "minecraft:model", "model": f"{ns}:item/skill/ignis_{name}"}}).encode()
    return out


if __name__ == "__main__":
    (HERE / "src" / "kr" / "woodhaven" / "core" / "IgnisFxParts.java").write_text(java(), encoding="utf-8")
    models, _, _ = centered()
    for name, els in models.items():
        mn, mx = _bbox(els)
        bad = [a for e in els for a in e["from"] + e["to"] if a < -16 or a > 32]
        rot = sum(1 for e in els if e.get("rotation"))
        print(f"{name:12s} cubes {len(els):3d} min {[round(v - 8 if i != 1 else v, 1) for i, v in enumerate(mn)]} max {[round(v - 8 if i != 1 else v, 1) for i, v in enumerate(mx)]} out-of-range {len(bad)} rotated {rot}")
