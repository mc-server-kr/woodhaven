"""무기 스킬 이펙트 모델 (woodhaven_weapon_effects_v1: models/fx/<효과>/<효과>.json·png).
조립 모델의 그룹(parts)을 서버에서 함께 움직이는 묶음(층)으로 합쳐 모델 하나로 만든다: 층마다 아이템 모델 woodhaven:wfx_<효과>_<층>.
좌표는 원본 조립 좌표 그대로(재중앙화 없음)이고, 서버(WeaponFx.java)가 anchor 를 빼서 배치한다.
텍스처는 조립 모델의 아틀라스(item/skills/fx_<효과>.png)를 그대로 쓰고 층마다 UV 가 겹치지 않는다."""
import json
from pathlib import Path

HERE = Path(__file__).parent / "models" / "fx"

# 효과 → {층 이름: [그룹 이름...]}. 서버 WeaponFx.java 가 같은 이름을 쓴다
LAYERS = {
    "forest_breath": {"leaves": [f"leaves_0{i}" for i in range(1, 9)], "ring": ["healing_ring"], "motes": ["motes"]},
    "ground_slam": {"crack1": ["crack_01"], "crack2": ["crack_02"], "crack3": ["crack_03"], "crack4": ["crack_04"],
                    "debris": ["debris"]},
    "water_dash": {"all": ["trail_01", "trail_02", "trail_03", "trail_04", "trail_05", "crest", "spray"]},
    "earthquake_wave": {"outer": ["outer_wave"], "inner": ["inner_wave"], "debris": ["debris"]},
    "frost_burst": {"fan": ["fan_01", "fan_02", "fan_03", "fan_04", "fan_05", "fan_edge"]},
    "moon_combo": {"crescent1": ["crescent_01"], "crescent2": ["crescent_02"], "crescent3": ["crescent_03"], "stars": ["stars"]},
    "wolf_howl": {"head": ["head", "eyes", "muzzle"], "howl1": ["howl_01"], "howl2": ["howl_02"], "howl3": ["howl_03"]},
    "spinning_slash": {"blades": ["blade_arc_01", "blade_arc_02", "blade_arc_03"]},
    "shadow_step": {"depart": ["depart"], "arrive": ["arrive"]},
    "storm_call": {"cloud": ["cloud"], "bolt1": ["bolt_01"], "bolt2": ["bolt_02"], "bolt3": ["bolt_03"], "impact": ["impact"]},
}


def files(ns="woodhaven"):
    out = {}
    for effect, layers in LAYERS.items():
        base = HERE / effect
        model = json.loads((base / f"{effect}.json").read_text(encoding="utf-8"))
        tex = f"{ns}:item/skills/fx_{effect}"
        out[f"assets/{ns}/textures/item/skills/fx_{effect}.png"] = (base / f"{effect}.png").read_bytes()
        groups = {g["name"]: g["children"] for g in model["groups"]}
        used = set()
        for layer, names in layers.items():
            idx = []
            for n in names:
                idx += groups[n]
            assert not (used & set(idx)), f"{effect}.{layer}: 층끼리 겹침"
            used |= set(idx)
            els = [dict(model["elements"][i]) for i in sorted(idx)]
            m = {"texture_size": model["texture_size"], "textures": {"0": tex, "particle": tex}, "elements": els}
            out[f"assets/{ns}/models/item/wfx/{effect}_{layer}.json"] = json.dumps(m)
            out[f"assets/{ns}/items/wfx_{effect}_{layer}.json"] = json.dumps(
                {"model": {"type": "minecraft:model", "model": f"{ns}:item/wfx/{effect}_{layer}"}})
        assert used == set(range(len(model["elements"]))), f"{effect}: 어느 층에도 안 든 큐브가 있음"
    return out
