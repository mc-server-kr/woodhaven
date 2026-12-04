"""나르가스 연출 모델(nargas_fx.py, nargas_extras.py 가 만든다)을 리소스팩 아이템 모델로 바꾼다.
 - 모델마다: assets/woodhaven/models/item/nargas_fx/<이름>.json, items/nargas_fx_<이름>.json, textures/item/nargas_fx/<이름>.png
 - 이름 = 파일 이름에서 nfx_ 를 뗀 것 (cannon_warning, vortex_a, pearl_red ...). 소품은 prop_<이름> 그대로. 익사자(nargas_drowned, 6부위)는 이번 범위에서 제외
 - 좌표는 이미 x/z 가운데 8, 바닥 y=0 이고 UV 는 0~16 이다. 기준점(anchor_px)과 배율(scale)은 bindings 에서 가져와 NargasFxParts.java 에 적는다
 - 검사(실패하면 중단): 큐브 150 이하, 좌표 -16..32, 회전 한 축·22.5° 단위·±45°, 텍스처 참조 #0 뿐
실행: python nargas_fx_pack.py   → src/kr/woodhaven/core/NargasFxParts.java 를 만든다
"""
import json
from pathlib import Path

HERE = Path(__file__).parent
DIRS = [HERE / "models" / "nargas_fx", HERE / "models" / "nargas_props"]
SKIP = {"nargas_drowned"}


def short(mid):
    return mid[4:] if mid.startswith("nfx_") else mid


def collect():
    out, errors = [], []
    for d in DIRS:
        b = json.loads((d / ("nargas_fx_bindings.json" if d.name == "nargas_fx" else "nargas_props_bindings.json")).read_text(encoding="utf-8"))
        for m in b["models"]:
            if m["model"] in SKIP:
                continue
            mj = json.loads((d / m["model"] / f"{m['model']}.json").read_text(encoding="utf-8"))
            els = mj["elements"]
            if len(els) > 150:
                errors.append(f"{m['model']}: 큐브 {len(els)}개")
            for e in els:
                for v in e["from"] + e["to"]:
                    if v < -16 or v > 32:
                        errors.append(f"{m['model']}/{e['name']}: 좌표 {v}")
                        break
                r = e.get("rotation")
                if r and (r["angle"] % 22.5 or abs(r["angle"]) > 45):
                    errors.append(f"{m['model']}/{e['name']}: 회전 {r}")
                for fc in e["faces"].values():
                    if fc["texture"] != "#0":
                        errors.append(f"{m['model']}/{e['name']}: 텍스처 {fc['texture']}")
            out.append((m, mj, (d / m["model"] / f"{m['model']}.png").read_bytes()))
    return out, errors


def files(ns="woodhaven"):
    items, errors = collect()
    if errors:
        raise ValueError("nargas_fx_pack 검사 실패:\n" + "\n".join(errors[:20]))
    out = {}
    for m, mj, png in items:
        n = short(m["model"])
        tex = f"{ns}:item/nargas_fx/{n}"
        model = {"texture_size": [16, 16], "textures": {"0": tex, "particle": tex}, "elements": mj["elements"]}
        out[f"assets/{ns}/models/item/nargas_fx/{n}.json"] = json.dumps(model).encode()
        out[f"assets/{ns}/items/nargas_fx_{n}.json"] = json.dumps({"model": {"type": "minecraft:model", "model": f"{ns}:item/nargas_fx/{n}"}}).encode()
        out[f"assets/{ns}/textures/item/nargas_fx/{n}.png"] = png
    return out


def java():
    items, _ = collect()
    lines = ["package kr.woodhaven.core;", "", "import java.util.Map;", "",
             "/** nargas_fx_pack.py 가 만든 파일 (직접 고치지 마세요). 연출 모델 이름 -> 기준점(모델 픽셀)과 기본 배율(16픽셀=1칸 기준 xyz). 모델 id 는 woodhaven:nargas_fx_<이름> */",
             "final class NargasFxParts {", "    static final Map<String, float[]> ANCHOR = Map.ofEntries("]
    a = [f'            Map.entry("{short(m["model"])}", new float[]{{{", ".join(f"{v:.3f}f" for v in m["anchor_px"])}}})' for m, _, _ in items]
    lines.append(",\n".join(a))
    lines += ["    );", "", "    static final Map<String, float[]> SCALE = Map.ofEntries("]
    sc = []
    for m, _, _ in items:
        s = m["scale"]
        sc.append(f'            Map.entry("{short(m["model"])}", new float[]{{{", ".join(f"{v:.4f}f" for v in s)}}})')
    lines.append(",\n".join(sc))
    lines += ["    );", "", "    private NargasFxParts() {", "    }", "}", ""]
    return "\n".join(lines)


if __name__ == "__main__":
    items, errors = collect()
    print(len(items), "models")
    if errors:
        print("검사 실패:")
        for e in errors:
            print(" -", e)
        raise SystemExit(1)
    f = files()
    print(len(f), "files, 검사 통과")
    (HERE / "src" / "kr" / "woodhaven" / "core" / "NargasFxParts.java").write_text(java(), encoding="utf-8")
    print("NargasFxParts.java written")
