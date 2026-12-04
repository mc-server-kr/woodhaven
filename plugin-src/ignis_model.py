"""불 보스 '이그니스'(드레이크) 모델 변환기.

Blockbench free 형식(.bbmodel)을 마인크래프트 아이템 모델(부위별)로 바꾼다.
 - 그룹(부위)마다 모델 하나: models/item/boss/ignis_<부위>.json (+ items/ignis_<부위>.json)
 - 마인크래프트가 못 쓰는 회전 각도(22.5도 단위, ±45도만 허용)는 가장 가까운 허용 각도로 맞춘다
 - 메시(날개 막)는 얇은 큐브로 근사한다
 - 좌표는 발바닥이 y=-16, 가운데가 x=z=8 이 되게 옮긴 뒤(BossModel 좌표계), 부위마다 -16..32 안에 들어가게 평행이동한다
   (옮긴 만큼은 shift 로 기록해 BossModel 이 되돌린다)
 - 두 장의 텍스처(ignis_armor, ignis_glow)는 모델마다 #0, #1 로 같이 쓴다
실행: python ignis_model.py   → src/kr/woodhaven/core/IgnisParts.java 를 만든다
"""
import base64
import json
from pathlib import Path

HERE = Path(__file__).parent
SRC = HERE / "models" / "ignis" / "ignis_caldera_dragon.bbmodel"
OK = (-45.0, -22.5, 0.0, 22.5, 45.0)
XS, YS, ZS = 8.0, -16.0, 8.0
TEX = 128.0  # 텍스처 가로세로 픽셀  # 좌표 이동 (발바닥 y=-16, 가운데 x=z=8)


def snap(a):
    return min(OK, key=lambda v: abs(v - a))


def load():
    return json.loads(SRC.read_text(encoding="utf-8"))


def groups(d):
    """그룹을 평평하게: [(이름, 부모 이름, origin, [원소 uuid])]"""
    out = []

    def walk(nodes, parent):
        for g in nodes:
            if not isinstance(g, dict):
                continue
            kids = [c for c in g.get("children", []) if isinstance(c, str)]
            out.append((g["name"], parent, g.get("origin", [0, 0, 0]), kids))
            walk(g.get("children", []), g["name"])

    walk(d["outliner"], None)
    return out


def cube(e, tex_ids):
    """원소 하나 -> 마인크래프트 모델 원소 (큐브만). 회전은 허용 각도로 맞춘다"""
    f, t = e["from"], e["to"]
    el = {"from": [f[0] + XS, f[1] + YS, f[2] + ZS], "to": [t[0] + XS, t[1] + YS, t[2] + ZS], "faces": {}}
    rot = e.get("rotation") or [0, 0, 0]
    nz = [(i, v) for i, v in enumerate(rot) if abs(v) > 0.01]
    if nz:
        i, v = max(nz, key=lambda p: abs(p[1]))
        a = snap(v)
        if a != 0:
            o = e.get("origin", [0, 0, 0])
            el["rotation"] = {"angle": a, "axis": "xyz"[i], "origin": [o[0] + XS, o[1] + YS, o[2] + ZS]}
    for name, fc in e["faces"].items():
        tid = fc.get("texture")
        if tid is None:
            continue
        # Blockbench 의 uv 는 텍스처 픽셀(0~64)이라 마인크래프트 모델의 0~16 범위로 줄인다
        face = {"uv": [round(x * 16 / TEX, 4) for x in fc["uv"]], "texture": f"#{int(tid)}"}
        if fc.get("rotation"):
            face["rotation"] = int(fc["rotation"]) % 360
        el["faces"][name] = face
        tex_ids.add(int(tid))
    return el


def mesh_strips(e, tex_ids):
    """날개 막(메시)을 x 방향 띠 여러 개의 얇은 큐브로 근사: 띠마다 앞날·뒷날 가장자리 사이를 채우고,
    높이는 꼭짓점에 맞춘 평면(안쪽 낮고 바깥 높게)을 따라 계단처럼 올라간다"""
    vs = e["vertices"]
    pts = [(v[0], v[2]) for v in vs.values()]
    # 테두리 다각형: 앞날(v0..v4) 따라 바깥으로, 뒷날(v5..v11)로 돌아온다 (이 모델의 꼭짓점 순서)
    names = [f"v{i}" for i in range(12)]
    poly = [(vs[n][0], vs[n][2]) for n in names]
    # 높이 평면 y = y0 + k * |x|  (최소제곱)
    xs = [abs(v[0]) for v in vs.values()]
    ys = [v[1] for v in vs.values()]
    mx_, my_ = sum(xs) / len(xs), sum(ys) / len(ys)
    k = sum((x - mx_) * (y - my_) for x, y in zip(xs, ys)) / sum((x - mx_) ** 2 for x in xs)
    y0 = my_ - k * mx_
    sign = 1 if sum(v[0] for v in vs.values()) > 0 else -1
    xmin, xmax = min(abs(x) for x, _ in poly), max(abs(x) for x, _ in poly)
    cubes = []
    w = 2.0
    cx = xmin
    while cx < xmax - 0.01:
        xc = cx + w / 2
        # 이 x 에서 다각형이 덮는 z 범위
        zs = []
        n = len(poly)
        for i in range(n):
            (x1, z1), (x2, z2) = poly[i], poly[(i + 1) % n]
            a1, a2 = abs(x1), abs(x2)
            if (a1 - xc) * (a2 - xc) <= 0 and a1 != a2:
                zs.append(z1 + (z2 - z1) * (xc - a1) / (a2 - a1))
        if zs:
            zlo, zhi = min(zs), max(zs)
            yc = y0 + k * xc
            x_from, x_to = sorted((sign * cx, sign * (cx + w)))
            faces = {f: {"uv": [16.5, 16.5, 31.5, 18], "texture": 0} for f in ("north", "south", "east", "west", "up", "down")}
            cubes.append(cube({"from": [x_from, yc - 0.3, zlo], "to": [x_to, yc + 0.3, zhi], "origin": [0, 0, 0], "faces": faces}, tex_ids))
        cx += w
    return cubes


def build():
    d = load()
    byid = {e["uuid"]: e for e in d["elements"]}
    parts = []
    for name, parent, origin, kids in groups(d):
        if not kids:
            continue
        tex = set()
        els = []
        for k in kids:
            if byid[k].get("type") == "mesh":
                els.extend(mesh_strips(byid[k], tex))
            else:
                els.append(cube(byid[k], tex))
        mn = [min(min(e["from"][i], e["to"][i]) for e in els) for i in range(3)]
        mx = [max(max(e["from"][i], e["to"][i]) for e in els) for i in range(3)]
        # 부위 상자의 가운데가 모델 가운데(8)에 오게 옮긴다: 모델이 표시 위치(엔티티)에서 멀리 떨어지면
        # 클라이언트 모드(Entity Culling 등)가 화면 밖으로 잘못 판단해 숨기는 일이 있어서
        shift = [8.0 - (mn[i] + mx[i]) / 2 for i in range(3)]
        for i in range(3):
            if mx[i] + shift[i] > 32 or mn[i] + shift[i] < -16:
                raise ValueError(f"{name}: 부위가 너무 커서 -16..32 안에 안 들어감 {mn} {mx}")
        for e in els:
            e["from"] = [round(e["from"][i] + shift[i], 4) for i in range(3)]
            e["to"] = [round(e["to"][i] + shift[i], 4) for i in range(3)]
            if "rotation" in e:
                o = e["rotation"]["origin"]
                e["rotation"]["origin"] = [round(o[i] + shift[i], 4) for i in range(3)]
        pivot = [origin[0] + XS, origin[1] + YS, origin[2] + ZS]
        parts.append({"name": name, "parent": parent, "pivot": pivot, "shift": shift, "elements": els})
    return d, parts


def files(ns="woodhaven"):
    d, parts = build()
    out = {}
    for i, t in enumerate(d["textures"][:2]):
        data = base64.b64decode(t["source"].split(",", 1)[1])
        out[f"assets/{ns}/textures/item/boss/ignis_{'armor' if i == 0 else 'glow'}.png"] = data
    texs = {"0": f"{ns}:item/boss/ignis_armor", "1": f"{ns}:item/boss/ignis_glow", "particle": f"{ns}:item/boss/ignis_armor"}
    for p in parts:
        model = {"texture_size": [16, 16], "textures": texs, "elements": p["elements"]}
        out[f"assets/{ns}/models/item/boss/ignis_{p['name']}.json"] = json.dumps(model).encode()
        out[f"assets/{ns}/items/ignis_{p['name']}.json"] = json.dumps(
            {"model": {"type": "minecraft:model", "model": f"{ns}:item/boss/ignis_{p['name']}"}}).encode()
    return out


def java():
    _, parts = build()
    lines = ["package kr.woodhaven.core;", "", "import java.util.List;", "",
             "/** ignis_model.py 가 만든 파일 (직접 고치지 마세요). 불 보스 부위: 이름, 부모, 회전 중심(pivot), 모델을 -16..32 안으로 옮긴 양(shift) */",
             "final class IgnisParts {", "    record P(String name, String parent, float[] pivot, float[] shift) {}", "",
             "    static final List<P> ALL = List.of("]
    for i, p in enumerate(parts):
        par = "null" if p["parent"] is None else f'"{p["parent"]}"'
        piv = ", ".join(f"{v:.4f}f" for v in p["pivot"])
        sh = ", ".join(f"{v:.4f}f" for v in p["shift"])
        lines.append(f'            new P("{p["name"]}", {par}, new float[]{{{piv}}}, new float[]{{{sh}}}){"," if i < len(parts) - 1 else ""}')
    lines += ["    );", "", "    private IgnisParts() {", "    }", "}", ""]
    return "\n".join(lines)


if __name__ == "__main__":
    f = files()
    print(len(f), "files")
    d, parts = build()
    for p in parts:
        print(p["name"], "<-", p["parent"], "pivot", [round(v, 1) for v in p["pivot"]], "shift", [round(v, 1) for v in p["shift"]], len(p["elements"]), "elements")
    (HERE / "src" / "kr" / "woodhaven" / "core" / "IgnisParts.java").write_text(java(), encoding="utf-8")
    print("IgnisParts.java written")
