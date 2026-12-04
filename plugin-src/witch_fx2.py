"""달빛 마녀 스킬 이펙트 모델 변환기 (v2, 36개): witch_fx_v2/json/fx_*.json + witch_fx_{armor,glow}.png
 -> 리소스팩 아이템 모델 woodhaven:item/skill/wfx2_<이름>, 아이템 woodhaven:wfx2_<이름>  (이름 = fx_ 뗀 것: chain_segment, star_mark ...)
 - 납품 JSON 은 이미 X/Z +8, UV 는 텍스처 크기(128)에 맞춰 0~16 으로 되어 있다
 - 모델마다 바닥 가로세로 상자의 가운데를 모델 가운데(8)로 모은다 (클라이언트 엔티티 컬링 모드 대응). 모은 만큼은 표시할 때 되돌린다.
 - 좌표 -16..32, 큐브 150 이하, 회전 0 검사를 한다
실행: python witch_fx2.py  → WitchFx2Parts.java 를 쓰고 검사 결과를 보여 준다
"""
import json
from pathlib import Path

HERE = Path(__file__).parent
SRC = HERE / "witch_fx_v2"


def names():
    return sorted(p.stem[3:] for p in (SRC / "json").glob("fx_*.json"))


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
    for name in names():
        els = json.loads((SRC / "json" / f"fx_{name}.json").read_text(encoding="utf-8"))["elements"]
        assert len(els) <= 150, (name, "큐브가 150개를 넘음")
        mn, mx = _bbox(els)
        cx, cz = (mn[0] + mx[0]) / 2, (mn[2] + mx[2]) / 2
        models[name] = _shift(els, 8 - cx, 8 - cz)
        offsets[name] = (round(cx - 8, 4), round(cz - 8, 4))
    tex = {0: (SRC / "witch_fx_armor.png").read_bytes(), 1: (SRC / "witch_fx_glow.png").read_bytes()}
    return models, tex, offsets


def java():
    _, _, off = centered()
    lines = ["package kr.woodhaven.core;", "", "import java.util.Map;", "",
             "/** witch_fx2.py 가 만든 파일 (직접 고치지 마세요). 마녀 이펙트 모델을 표시 위치로 모으면서 옮긴 양(모델 단위: x, z) */",
             "final class WitchFx2Parts {", "    static final Map<String, float[]> OFFSET = Map.ofEntries("]
    items = list(off.items())
    for i, (n, (ox, oz)) in enumerate(items):
        lines.append(f'            Map.entry("{n}", new float[]{{{ox}f, {oz}f}}){"," if i < len(items) - 1 else ""}')
    lines += ["    );", "", "    private WitchFx2Parts() {", "    }", "}", ""]
    return chr(10).join(lines)


def files(ns="woodhaven"):
    models, tex, _ = centered()
    out = {f"assets/{ns}/textures/item/skill/wfx2_armor.png": tex[0], f"assets/{ns}/textures/item/skill/wfx2_glow.png": tex[1]}
    texs = {"0": f"{ns}:item/skill/wfx2_armor", "1": f"{ns}:item/skill/wfx2_glow", "particle": f"{ns}:item/skill/wfx2_armor"}
    for name, els in models.items():
        out[f"assets/{ns}/models/item/skill/wfx2_{name}.json"] = json.dumps(
            {"texture_size": [16, 16], "textures": texs, "elements": els}).encode()
        out[f"assets/{ns}/items/wfx2_{name}.json"] = json.dumps(
            {"model": {"type": "minecraft:model", "model": f"{ns}:item/skill/wfx2_{name}"}}).encode()
    return out


if __name__ == "__main__":
    (HERE / "src" / "kr" / "woodhaven" / "core" / "WitchFx2Parts.java").write_text(java(), encoding="utf-8")
    models, _, off = centered()
    for name, els in models.items():
        mn, mx = _bbox(els)
        bad = [a for e in els for a in e["from"] + e["to"] if a < -16 or a > 32]
        rot = sum(1 for e in els if e.get("rotation"))
        print(f"{name:22s} cubes {len(els):3d} off {off[name]} out-of-range {len(bad)} rotated {rot}")
    print(len(models), "models")
