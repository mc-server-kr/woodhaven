"""달빛 마녀 스킬 이펙트 모델 47개 (moonlight_witch_skills_v1: models/witch_fx/<모델ID>/<모델ID>.json·png).
조립 모델이 아니라 분리 파츠만 등록한다 (같은 자리에 조립본과 파츠를 겹쳐 표시하지 않기 위해). 아이템 모델 woodhaven:wfx_<모델ID>.
좌표는 원본 조립 좌표 그대로이고, 서버(WitchFx.java)가 effect_bindings.json 의 anchor 로 배치한다. 파츠마다 텍스처가 따로 있다."""
import json
from pathlib import Path

HERE = Path(__file__).parent / "models" / "witch_fx"


def files(ns="woodhaven"):
    out = {}
    for d in sorted(HERE.iterdir()):
        if not d.is_dir():
            continue
        n = d.name
        model = json.loads((d / f"{n}.json").read_text(encoding="utf-8"))
        assert model["textures"]["0"] == f"{ns}:skills/{n}", model["textures"]
        tex = f"{ns}:item/skills/fx/{n}"
        out[f"assets/{ns}/textures/item/skills/fx/{n}.png"] = (d / f"{n}.png").read_bytes()
        m = {"texture_size": model["texture_size"], "textures": {"0": tex, "particle": tex}, "elements": model["elements"]}
        out[f"assets/{ns}/models/item/wfx/{n}.json"] = json.dumps(m)
        out[f"assets/{ns}/items/wfx_{n}.json"] = json.dumps({"model": {"type": "minecraft:model", "model": f"{ns}:item/wfx/{n}"}})
    return out
