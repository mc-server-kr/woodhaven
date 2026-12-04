"""Blockbench(Java Block/Item) 내보내기 파일 -> 부위별 리소스팩 모델.
groups(이름 = 부위)의 children 으로 elements 를 나누고, 발바닥이 모델 y=-16 에 오도록 y 를 -16 옮긴다(BossModel 좌표계)."""
import json
from pathlib import Path

HERE = Path(__file__).parent
YSHIFT = -16


def _shift(e):
    e = dict(e)
    e["from"] = [e["from"][0], e["from"][1] + YSHIFT, e["from"][2]]
    e["to"] = [e["to"][0], e["to"][1] + YSHIFT, e["to"][2]]
    rot = e.pop("rotation", None)
    if rot and rot.get("angle"):
        o = rot["origin"]
        rot = dict(rot, origin=[o[0], o[1] + YSHIFT, o[2]])
        e["rotation"] = rot
    e.pop("name", None)
    return e


def files(prefix, folder, ns="woodhaven"):
    src = HERE / "models" / folder
    d = json.loads((src / f"{folder}.json").read_text(encoding="utf-8"))
    out = {}
    tex = f"{ns}:item/boss/{folder}"
    out[f"assets/{ns}/textures/item/boss/{folder}.png"] = (src / f"{folder}.png").read_bytes()
    for g in d["groups"]:
        els = [_shift(d["elements"][i]) for i in g["children"]]
        for e in els:
            for v in e["faces"].values():
                v["texture"] = "#0"
        model = {"texture_size": d["texture_size"], "textures": {"0": tex, "particle": tex}, "elements": els}
        out[f"assets/{ns}/models/item/boss/{prefix}_{g['name']}.json"] = json.dumps(model).encode()
        out[f"assets/{ns}/items/{prefix}_{g['name']}.json"] = json.dumps(
            {"model": {"type": "minecraft:model", "model": f"{ns}:item/boss/{prefix}_{g['name']}"}}).encode()
    return out


def pivots(folder):
    d = json.loads((HERE / "models" / folder / f"{folder}.json").read_text(encoding="utf-8"))
    return {g["name"]: [g["origin"][0], g["origin"][1] + YSHIFT, g["origin"][2]] for g in d["groups"]}


if __name__ == "__main__":
    f = files("root", "root_guardian")
    print(len(f), sorted(k for k in f if "models" in k))
    print(pivots("root_guardian"))
    bad = 0
    for k, v in f.items():
        if "/models/" in k:
            for e in json.loads(v)["elements"]:
                for a in e["from"] + e["to"]:
                    if a < -16 or a > 32: bad += 1
    print("out of range", bad)


# ---------------------------------------------------------------- 보스 스킬 소품 (models/skills)
SKILLS = (["thorn_root", "ice_spear", "ice_meteor", "guardian_seed", "life_fruit", "ice_shackles"]
          + [f"wood_prison_root_0{i}" for i in range(1, 7)]
          + ["spore_cloud", "toxic_ground", "frost_ground", "warmth_aura", "frost_breath_crystals",
             "key_crafting_table", "weapon_upgrade_table"]
          + [f"frost_breath_wave_0{i}" for i in range(1, 6)])
_OK_ANGLES = {0, 22.5, -22.5, 45, -45}


def skill_files(ns="woodhaven"):
    """스킬 소품: 모델 woodhaven:item/skill/<이름>, 아이템 정의 skill_<이름> (ItemDisplay 용)"""
    out = {}
    for n in SKILLS:
        d = json.loads((HERE / "models" / "skills" / f"{n}.json").read_text(encoding="utf-8"))
        tex = f"{ns}:item/skill/{n}"
        els = []
        for e in d["elements"]:
            e = dict(e)
            e.pop("name", None)
            rot = e.get("rotation")
            if rot and rot.get("angle") not in _OK_ANGLES:
                raise ValueError(f"{n}: 지원하지 않는 회전 각도 {rot}")
            for v in e["faces"].values():
                v["texture"] = "#0"
            for a in e["from"] + e["to"]:
                if a < -16 or a > 32:
                    raise ValueError(f"{n}: 좌표 범위 밖 {a}")
            els.append(e)
        model = {"texture_size": d["texture_size"], "textures": {"0": tex, "particle": tex}, "elements": els}
        out[f"assets/{ns}/models/item/skill/{n}.json"] = json.dumps(model).encode()
        out[f"assets/{ns}/items/skill_{n}.json"] = json.dumps(
            {"model": {"type": "minecraft:model", "model": f"{ns}:item/skill/{n}"}}).encode()
        out[f"assets/{ns}/textures/item/skill/{n}.png"] = (HERE / "models" / "skills" / f"{n}.png").read_bytes()
    # 설치형 제작대 아이템(key_table, enhance_table): 같은 3D 모델을 인벤토리·손에서 알맞은 크기로 보이게 하는 display 설정
    disp = {"gui": {"rotation": [30, 225, 0], "translation": [0, -1.5, 0], "scale": [0.5, 0.5, 0.5]},
            "ground": {"translation": [0, 3, 0], "scale": [0.28, 0.28, 0.28]},
            "fixed": {"rotation": [0, 180, 0], "scale": [0.45, 0.45, 0.45]},
            "head": {"translation": [0, 8, 0], "scale": [0.55, 0.55, 0.55]},
            "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 2], "scale": [0.28, 0.28, 0.28]},
            "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [1, 1.5, 0], "scale": [0.3, 0.3, 0.3]}}
    for item_id, src in (("key_table", "key_crafting_table"), ("enhance_table", "weapon_upgrade_table")):
        m = json.loads(out[f"assets/{ns}/models/item/skill/{src}.json"])
        m["display"] = disp
        out[f"assets/{ns}/models/item/skill/{item_id}.json"] = json.dumps(m).encode()
        out[f"assets/{ns}/items/{item_id}.json"] = json.dumps(
            {"model": {"type": "minecraft:model", "model": f"{ns}:item/skill/{item_id}"}}).encode()
    return out
