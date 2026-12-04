"""물 보스 '나르가스' 본체 모델 변환기.

Blockbench 프로젝트(models/naga/naga.bbmodel, naga_model.py 가 만든다. Blockbench 에서 고쳐 저장해도 된다)를
마인크래프트 아이템 모델(부위별)로 바꾼다. 이그니스 변환기(ignis_model.py)와 같은 규칙이다.
 - 그룹(부위)마다 모델 하나: models/item/boss/nargas_<부위>.json (+ items/nargas_<부위>.json). 부모-자식 관계는 NargasParts 에 적는다
 - 좌표는 발바닥이 y=-16, 가운데가 x=z=8 이 되게 옮긴다(BossModel 좌표계. 모델 y 0 이 발바닥/꼬리 끝). 앞면은 -Z
 - 부위 상자의 가운데가 모델 가운데(8)에 오게 평행이동하고, 옮긴 양(shift)을 기록해 NargasModel 이 되돌린다
 - 텍스처: nargas_armor(본 텍스처), nargas_glow(발광 텍스처). 발광 재료 칸만 쓰는 큐브는 면 전체를 #1(glow)로 보내고 light_emission 15 를 준다
 - 검사(실패하면 중단): 부위당 150큐브 이하, 좌표 -16..32, 큐브 회전은 ±45° 22.5° 단위 한 축만, 깨진 면 없음
실행: python nargas_model.py   → src/kr/woodhaven/core/NargasParts.java 를 만든다
"""
import json
from pathlib import Path

HERE = Path(__file__).parent
SRC = HERE / "models" / "naga"
YS = -16.0
TEX = 512.0
OK = (-45.0, -22.5, 0.0, 22.5, 45.0)
MAX_CUBES = 150


def load():
    d = json.loads((SRC / "naga.bbmodel").read_text(encoding="utf-8"))
    meta = json.loads((SRC / "naga_meta.json").read_text(encoding="utf-8"))
    return d, meta


def groups(d):
    """그룹을 위에서 아래로 평평하게: [(이름, 가장 가까운 상위 그룹 이름, origin, [원소 uuid])]. 큐브가 없는 그룹(root, hitbox)은 건너뛰고 자식을 위로 잇는다"""
    out = []

    def walk(nodes, parent):
        for g in nodes:
            if not isinstance(g, dict):
                continue
            kids = [c for c in g.get("children", []) if isinstance(c, str)]
            sub = [c for c in g.get("children", []) if isinstance(c, dict)]
            if kids:
                out.append((g["name"], parent, g.get("origin", [0, 0, 0]), kids))
                walk(sub, g["name"])
            else:
                walk(sub, parent)

    walk(d["outliner"], None)
    return out


def convert_cube(e, glow_slots, tile, errors, where):
    f, t = e["from"], e["to"]
    el = {"from": [round(f[0], 4), round(f[1] + YS, 4), round(f[2], 4)], "to": [round(t[0], 4), round(t[1] + YS, 4), round(t[2], 4)], "faces": {}}
    rot = e.get("rotation") or [0, 0, 0]
    nz = [(i, v) for i, v in enumerate(rot) if abs(v) > 0.01]
    if len(nz) > 1:
        errors.append(f"{where}/{e['name']}: 회전 축이 둘 이상 {rot}")
    if nz:
        i, v = nz[0]
        if min(abs(v - a) for a in OK) > 0.01:
            errors.append(f"{where}/{e['name']}: 회전 각도 {v}")
        o = e.get("origin", [0, 0, 0])
        el["rotation"] = {"angle": v, "axis": "xyz"[i], "origin": [round(o[0], 4), round(o[1] + YS, 4), round(o[2], 4)]}
    glow_faces = 0
    for name, fc in e["faces"].items():
        uv = fc["uv"]
        col, row = int(uv[0] // tile), int(uv[1] // tile)
        is_glow = [col, row] in glow_slots
        glow_faces += is_glow
        el["faces"][name] = {"uv": [round(x * 16 / TEX, 4) for x in uv], "texture": "#1" if is_glow else "#0"}
    if len(el["faces"]) != 6:
        errors.append(f"{where}/{e['name']}: 면이 6개가 아님")
    if glow_faces == 6:
        el["light_emission"] = 15
    elif glow_faces:  # 일부 면만 발광이면 면마다 서로 다른 텍스처를 쓰는 것은 되지만 발광은 요소 단위라 켜지 않는다
        pass
    return el


def build():
    d, meta = load()
    glow_slots = meta["glow_slots"]
    tile = meta["tile"]
    byid = {e["uuid"]: e for e in d["elements"]}
    errors = []
    parts = []
    for name, parent, origin, kids in groups(d):
        els = [convert_cube(byid[k], glow_slots, tile, errors, name) for k in kids]
        if len(els) > MAX_CUBES:
            errors.append(f"{name}: 큐브 {len(els)}개 (최대 {MAX_CUBES})")
        mn = [min(min(e["from"][i], e["to"][i]) for e in els) for i in range(3)]
        mx = [max(max(e["from"][i], e["to"][i]) for e in els) for i in range(3)]
        shift = [8.0 - (mn[i] + mx[i]) / 2 for i in range(3)]
        for i in range(3):
            if mx[i] + shift[i] > 32 or mn[i] + shift[i] < -16:
                errors.append(f"{name}: 부위가 너무 커서 -16..32 안에 안 들어감 {mn} {mx}")
        for e in els:
            e["from"] = [round(e["from"][i] + shift[i], 4) for i in range(3)]
            e["to"] = [round(e["to"][i] + shift[i], 4) for i in range(3)]
            if "rotation" in e:
                o = e["rotation"]["origin"]
                e["rotation"]["origin"] = [round(o[i] + shift[i], 4) for i in range(3)]
        pivot = [origin[0], origin[1] + YS, origin[2]]
        parts.append({"name": name, "parent": parent, "pivot": pivot, "shift": shift, "elements": els})
    return parts, errors


def files(ns="woodhaven"):
    parts, errors = build()
    if errors:
        raise ValueError("nargas_model 검사 실패:\n" + "\n".join(errors[:20]))
    out = {"assets/%s/textures/item/boss/nargas_armor.png" % ns: (SRC / "naga.png").read_bytes(),
           "assets/%s/textures/item/boss/nargas_glow.png" % ns: (SRC / "naga_glow.png").read_bytes()}
    texs = {"0": f"{ns}:item/boss/nargas_armor", "1": f"{ns}:item/boss/nargas_glow", "particle": f"{ns}:item/boss/nargas_armor"}
    for p in parts:
        model = {"texture_size": [16, 16], "textures": texs, "elements": p["elements"]}
        out[f"assets/{ns}/models/item/boss/nargas_{p['name']}.json"] = json.dumps(model).encode()
        out[f"assets/{ns}/items/nargas_{p['name']}.json"] = json.dumps(
            {"model": {"type": "minecraft:model", "model": f"{ns}:item/boss/nargas_{p['name']}"}}).encode()
    return out


def java():
    parts, _ = build()
    lines = ["package kr.woodhaven.core;", "", "import java.util.List;", "",
             "/** nargas_model.py 가 만든 파일 (직접 고치지 마세요). 물 보스 부위: 이름, 부모, 회전 중심(pivot), 모델을 가운데로 옮긴 양(shift). 부모가 앞에 온다 */",
             "final class NargasParts {", "    record P(String name, String parent, float[] pivot, float[] shift) {}", "",
             "    static final List<P> ALL = List.of("]
    for i, p in enumerate(parts):
        par = "null" if p["parent"] is None else f'"{p["parent"]}"'
        piv = ", ".join(f"{v:.4f}f" for v in p["pivot"])
        sh = ", ".join(f"{v:.4f}f" for v in p["shift"])
        lines.append(f'            new P("{p["name"]}", {par}, new float[]{{{piv}}}, new float[]{{{sh}}}){"," if i < len(parts) - 1 else ""}')
    lines += ["    );", "", "    private NargasParts() {", "    }", "}", ""]
    return "\n".join(lines)


if __name__ == "__main__":
    parts, errors = build()
    for p in parts:
        print(p["name"], "<-", p["parent"], "pivot", [round(v, 1) for v in p["pivot"]], "shift", [round(v, 1) for v in p["shift"]], len(p["elements"]), "elements")
    if errors:
        print("검사 실패:")
        for e in errors:
            print(" -", e)
        raise SystemExit(1)
    print(len(files()), "files, 검사 통과")
    (HERE / "src" / "kr" / "woodhaven" / "core" / "NargasParts.java").write_text(java(), encoding="utf-8")
    print("NargasParts.java written")
