"""나르가스 P0 연출 모델 20종 생성기 → models/nargas_fx/<id>/ (<id>.bbmodel, <id>.json, <id>.png) + nargas_fx_bindings.json + nargas_fx_preview.png
규칙(제작요청서): 큐브만, 모델당 150큐브 이하, 좌표 -16~32, 전방 +Z, 원점은 바닥 중심(x=8, z=8), 텍스처 128px 1장. 큐브 회전은 한 축·22.5° 단위.
서버가 움직임(회전·확대·이동·사라짐)을 만들고, 모델은 정적 모양이다. 모델은 16픽셀=1블록 기준으로 만들었고 최종 크기는 bindings 의 scale 로 키운다.
"""
import base64
import io
import json
import math
import random
import uuid
from pathlib import Path

from PIL import Image, ImageDraw

import naga_items as ni
from naga_items import FACES, Item, line_dist

HERE = Path(__file__).parent
OUT = HERE / "models" / "nargas_fx"
TS, TILE = 128, 32
NSP = uuid.UUID("6e617267-6678-4000-8000-000000000001")
rnd = random.Random(9)
MAX_CUBES = 150


class Fx(Item):
    def __init__(self, iid, label, view="front"):
        super().__init__(iid, label)
        self.view = view

    def slot(self, mat, var=0):
        i = self.order().index(mat)
        return i % 4, i // 4

    def atlas(self):
        img = Image.new("RGBA", (TS, TS), (0, 0, 0, 0))
        for mat, (base, kind, glow) in self.mats.items():
            c, r = self.slot(mat)
            img.paste(ni.make_tile(base, kind), (c * TILE, r * TILE))
        return img

    def face_uv(self, c, f):
        a, b = c["a"], c["b"]
        w = {"north": b[0] - a[0], "south": b[0] - a[0], "east": b[2] - a[2], "west": b[2] - a[2], "up": b[0] - a[0], "down": b[0] - a[0]}[f]
        h = {"north": b[1] - a[1], "south": b[1] - a[1], "east": b[1] - a[1], "west": b[1] - a[1], "up": b[2] - a[2], "down": b[2] - a[2]}[f]
        col, row = self.slot(c["faces"].get(f, c["tex"]))
        pw, ph = min(TILE, max(1, round(w * 2))), min(TILE, max(1, round(h * 2)))
        ox, oy = col * TILE + (TILE - pw) // 2, row * TILE + (TILE - ph) // 2
        return [ox, oy, ox + pw, oy + ph]

    def shape_xz(self, group, name, f, step=0.5, x0=0.0, x1=16.0, z0=0.0, z1=16.0):
        """바닥(XZ) 도형: f(x, z) -> (재료, y아래, y위) 또는 None. 가로로 이어진 같은 칸은 한 큐브로 합친다"""
        n = 0
        z = z0
        while z < z1 - 1e-9:
            run = None
            x = x0
            while x < x1 + 1e-9:
                v = f(x + step / 2, z + step / 2) if x < x1 - 1e-9 else None
                if run and v == run[2]:
                    run[1] = x + step
                else:
                    if run:
                        m, ya, yb = run[2]
                        self.cube(group, f"{name}{n}", [run[0], ya, z], [run[1], yb, z + step], m)
                        n += 1
                    run = [x, x + step, v] if v else None
                x += step
            z += step

    def sphere(self, group, name, cx, cy, cz, r, matf, step=1.0, hollow=False):
        """옥타곤 단면을 겹친 구. matf(t) t=0(아래)~1(위) -> 재료"""
        n = 0
        y = cy - r
        while y < cy + r - 1e-9:
            dy = abs(y + step / 2 - cy)
            ry = math.sqrt(max(0.0, r * r - dy * dy)) * 0.93
            if ry > 0.3:
                m = matf((y - (cy - r)) / (2 * r))
                if hollow:
                    t = 0.7
                    for k, (a, b) in enumerate((((cx - ry, cz - ry), (cx + ry, cz - ry + t)), ((cx - ry, cz + ry - t), (cx + ry, cz + ry)),
                                                ((cx - ry, cz - ry + t), (cx - ry + t, cz + ry - t)), ((cx + ry - t, cz - ry + t), (cx + ry, cz + ry - t)))):
                        self.cube(group, f"{name}{n}_{k}", [a[0], y, a[1]], [b[0], y + step, b[1]], m)
                        self.cube(group, f"{name}{n}_{k}r", [a[0], y, a[1]], [b[0], y + step, b[1]], m, None, ("y", 45, [cx, y, cz]))
                else:
                    self.cube(group, f"{name}{n}a", [cx - ry, y, cz - ry], [cx + ry, y + step, cz + ry], m)
                    self.cube(group, f"{name}{n}b", [cx - ry, y, cz - ry], [cx + ry, y + step, cz + ry], m, None, ("y", 45, [cx, y, cz]))
            y += step
            n += 1

    def write(self):
        assert len(self.cubes) <= MAX_CUBES, (self.id, len(self.cubes))
        d = OUT / self.id
        d.mkdir(parents=True, exist_ok=True)
        tex = self.atlas()
        buf = io.BytesIO()
        tex.save(buf, "PNG")
        png = buf.getvalue()
        (d / f"{self.id}.png").write_bytes(png)
        u = lambda n: str(uuid.uuid5(NSP, f"{self.id}/{n}"))
        groups = []
        for c in self.cubes:
            if c["group"] not in groups:
                groups.append(c["group"])
        els, bbels = [], []
        for i, c in enumerate(self.cubes):
            e = {"name": c["name"], "from": c["a"], "to": c["b"],
                 "faces": {f: {"uv": [v / TS * 16 for v in self.face_uv(c, f)], "texture": "#0"} for f in FACES}}
            be = {"name": c["name"], "uuid": u(f"c{i}"), "type": "cube", "from": c["a"], "to": c["b"], "origin": [8, 0, 8], "rotation": [0, 0, 0],
                  "box_uv": False, "rescale": False, "autouv": 0, "color": 0, "locked": False,
                  "faces": {f: {"uv": self.face_uv(c, f), "texture": 0} for f in FACES}}
            if c["rot"]:
                ax, ang, org = c["rot"]
                e["rotation"] = {"angle": ang, "axis": ax, "origin": list(org)}
                be["rotation"] = [ang if ax == "x" else 0, ang if ax == "y" else 0, ang if ax == "z" else 0]
                be["origin"] = list(org)
            els.append(e)
            bbels.append(be)
        gj = [{"name": g, "origin": [8, 0, 8], "children": [i for i, c in enumerate(self.cubes) if c["group"] == g]} for g in groups]
        (d / f"{self.id}.json").write_text(json.dumps({"credit": "나르가스 연출", "texture_size": [TS, TS],
                                                       "textures": {"0": f"woodhaven:item/nfx/{self.id}", "particle": f"woodhaven:item/nfx/{self.id}"},
                                                       "elements": els, "groups": gj, "display": {}}), encoding="utf-8")
        outl = [{"name": g, "origin": [8, 0, 8], "uuid": u("g/" + g), "color": 0, "export": True, "visibility": True, "mirror_uv": False, "isOpen": True,
                 "locked": False, "rotation": [0, 0, 0], "children": [b["uuid"] for b, c in zip(bbels, self.cubes) if c["group"] == g]} for g in groups]
        (d / f"{self.id}.bbmodel").write_text(json.dumps({
            "meta": {"format_version": "4.10", "model_format": "java_block", "box_uv": False}, "name": self.id, "model_identifier": self.id,
            "resolution": {"width": TS, "height": TS}, "elements": bbels, "outliner": outl,
            "textures": [{"path": str(d / f"{self.id}.png"), "name": f"{self.id}.png", "folder": "item/nfx", "namespace": "woodhaven", "id": "0",
                          "uuid": u("tex"), "source": "data:image/png;base64," + base64.b64encode(png).decode(), "mode": "bitmap", "particle": True,
                          "visible": True, "saved": True}], "display": {}, "animations": []}), encoding="utf-8")
        return tex


FX = []      # 모델
BIND = []    # 연출 정보 (서버용)


def reg(it, size, anchor, use, **kw):
    FX.append(it)
    BIND.append({"model": it.id, "label": it.label, "final_size_blocks": size, "anchor_px": anchor, "forward": "+Z", "use": use, **kw})


WATER = (40, 130, 200)
CY = (120, 240, 255)


def mats_water(it):
    it.mat("deep", (24, 84, 160), "water")
    it.mat("water", WATER, "water")
    it.mat("light", (140, 222, 246), "water")
    it.mat("foam", (236, 248, 253), "foam")
    it.mat("glow", CY, "glow", True)
    it.mat("core", (240, 252, 255), "glow", True)


# ================================================================== 수압 포격 4종
it = Fx("nfx_cannon_warning", "수압 포격 예고선", "top")
mats_water(it)


def f(x, z):
    dx = x - 8
    if z < 3:
        w = 0.3 + 2.4 * z / 3
        return ("glow", 0.0, 0.5) if abs(dx) <= w else None
    if z > 13:
        w = 0.3 + 2.4 * (16 - z) / 3
        return ("glow", 0.0, 0.5) if abs(dx) <= w else None
    if abs(dx - 0.5 * math.sin(z * 1.2)) < 0.35:
        return ("core", 0.0, 0.6)
    if abs(dx) <= 0.95:
        return ("water", 0.0, 0.4)
    if abs(dx) <= 1.45:
        return ("foam", 0.0, 0.5)
    return None


it.shape_xz("line", "l", f, 0.5, 4, 12, 0, 16)
reg(it, [1.5, 0.1, 24], [8, 0, 0], "바닥의 직선 예고선. 길이 24칸으로 늘려 쓰고 깜빡임", scale=[1.5, 1, 24])

it = Fx("nfx_cannon_muzzle", "수압 포격 총구 물보라")
mats_water(it)
it.sphere("core", "c", 8, 8, 8, 2.8, lambda t: "core" if t > 0.4 else "light")
for k, (dx, dy, dz) in enumerate(((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1))):
    for j, (w, a, b) in enumerate(((0.9, 2.6, 5.2), (0.5, 5.2, 7.6))):
        lo, hi = a, b
        c1 = [8 + (dx * lo if dx else -w / 2), 8 + (dy * lo if dy else -w / 2), 8 + (dz * lo if dz else -w / 2)]
        c2 = [8 + (dx * hi if dx else w / 2), 8 + (dy * hi if dy else w / 2), 8 + (dz * hi if dz else w / 2)]
        it.cube("rays", f"r{k}{j}", [min(c1[0], c2[0]), min(c1[1], c2[1]), min(c1[2], c2[2])], [max(c1[0], c2[0]), max(c1[1], c2[1]), max(c1[2], c2[2])],
                "light" if j == 0 else "foam")
for k, (ax, ang) in enumerate((("z", 45), ("z", -45), ("x", 45), ("x", -45), ("y", 45))):
    for j, (w, a, b) in enumerate(((0.8, 2.4, 4.6), (0.45, 4.6, 6.4))):
        if ax == "z":
            it.cube("rays", f"d{k}{j}", [8 - w / 2, 8 + a, 8 - w / 2], [8 + w / 2, 8 + b, 8 + w / 2], "water", None, ("z", ang, [8, 8, 8]))
        elif ax == "x":
            it.cube("rays", f"d{k}{j}", [8 - w / 2, 8 + a, 8 - w / 2], [8 + w / 2, 8 + b, 8 + w / 2], "water", None, ("x", ang, [8, 8, 8]))
        else:
            it.cube("rays", f"d{k}{j}", [8 + a, 8 - w / 2, 8 - w / 2], [8 + b, 8 + w / 2, 8 + w / 2], "water", None, ("y", ang, [8, 8, 8]))
for k in range(18):
    a1, a2 = rnd.random() * 6.28, rnd.random() * 3.14 - 1.57
    rr = 5 + rnd.random() * 3
    px, py, pz = 8 + rr * math.cos(a2) * math.cos(a1), 8 + rr * math.sin(a2), 8 + rr * math.cos(a2) * math.sin(a1)
    s = 0.3 + rnd.random() * 0.4
    it.cube("drops", f"p{k}", [px - s, py - s, pz - s], [px + s, py + s, pz + s], "light")
reg(it, [2, 2, 2], [8, 8, 8], "삼지창 끝에서 터지는 물보라 구", scale=[2, 2, 2])

it = Fx("nfx_cannon_beam", "수압 포격 물대포 한 마디")
mats_water(it)
it.cube("core", "core_a", [6.4, 6.4, 0], [9.6, 9.6, 16], "core")
it.cube("core", "core_b", [6.4, 6.4, 0], [9.6, 9.6, 16], "core", None, ("z", 45, [8, 8, 8]))
for k in range(8):  # 겉 물줄기: 마디마다 세 가닥이 한 칸씩 돌며 소용돌이를 만든다 (양 끝이 같아서 이어 붙여도 끊기지 않는다)
    z0 = k * 2
    for j in range(3):
        idx = (k + j * 3) % 8
        ang = idx * math.pi / 4
        px, py = 8 + 5.2 * math.cos(ang), 8 + 5.2 * math.sin(ang)
        it.cube("swirl", f"s{k}{j}", [px - 1.1, py - 1.1, z0], [px + 1.1, py + 1.1, z0 + 2], "water" if j else "light")
for k in range(8):
    ang = k * math.pi / 4 + 0.4
    px, py = 8 + 3.4 * math.cos(ang), 8 + 3.4 * math.sin(ang)
    it.cube("inner", f"i{k}", [px - 0.7, py - 0.7, k * 2 + 0.5], [px + 0.7, py + 0.7, k * 2 + 2.5], "glow")
reg(it, [2, 2, 6], [8, 8, 0], "물대포 한 마디. 같은 모델을 +Z 방향으로 이어 붙여 쓴다", scale=[2, 2, 6], tile_len_px=16)

it = Fx("nfx_cannon_impact", "수압 포격 착탄 물보라", "top")
mats_water(it)


def f(x, z):
    r = math.hypot(x - 8, z - 8)
    if 5.0 <= r < 7.4:
        return ("foam", 0.0, 0.8) if r > 6.4 else ("light", 0.0, 0.6)
    if 2.6 <= r < 4.0:
        return ("water", 0.0, 0.5)
    if r < 1.6:
        return ("core", 0.0, 1.2)
    return None


it.shape_xz("ring", "r", f, 0.8)
for k in range(8):
    ang = k * math.pi / 4 + 0.2
    px, pz = 8 + 5.8 * math.cos(ang), 8 + 5.8 * math.sin(ang)
    it.cube("spikes", f"sp{k}", [px - 0.5, 0.8, pz - 0.5], [px + 0.5, 3.4, pz + 0.5], "light")
    it.cube("spikes", f"spt{k}", [px - 0.3, 3.4, pz - 0.3], [px + 0.3, 4.6, pz + 0.3], "foam")
for k in range(14):
    ang, rr = rnd.random() * 6.28, 3 + rnd.random() * 5
    px, pz = 8 + rr * math.cos(ang), 8 + rr * math.sin(ang)
    py = 2 + rnd.random() * 5
    s = 0.25 + rnd.random() * 0.3
    it.cube("drops", f"d{k}", [px - s, py, pz - s], [px + s, py + 2 * s, pz + s], "foam")
reg(it, [3, 1, 3], [8, 0, 8], "맞은 자리 물보라. 반경 3칸으로 커지며 사라짐", scale=[3, 3, 3])

# ================================================================== 소용돌이 흡입 4종
SPIRAL_DIR = 1


def spiral_val(x, z, d, arms=2, tight=0.9):
    r = math.hypot(x - 8, z - 8)
    a = math.atan2(z - 8, x - 8)
    return ((a * d * arms / (2 * math.pi) + r * tight / (2 * math.pi) * arms) % 1.0), r


it = Fx("nfx_vortex_mark", "소용돌이 예고 원", "top")
mats_water(it)


def f(x, z):
    v, r = spiral_val(x, z, 1)
    if r > 8:
        return None
    if r > 7.0:
        return ("glow", 0.0, 0.4)
    if r < 1.0:
        return ("core", 0.0, 0.4)
    if v < 0.16:
        return ("glow", 0.0, 0.4)
    return None


it.shape_xz("mark", "m", f, 0.67)
reg(it, [12, 0.1, 12], [8, 0, 8], "바닥 예고 원(안쪽으로 감기는 나선). 반경 6칸", scale=[12, 1, 12])

for tag, d in (("a", 1), ("b", -1)):
    it = Fx(f"nfx_vortex_{tag}", f"소용돌이 원판 {tag.upper()}", "top")
    mats_water(it)

    def f(x, z, d=d):
        v, r = spiral_val(x, z, d)
        if r > 8:
            return None
        if r < 1.2:
            return ("core", 0.0, 0.9)
        if r > 7.2:
            return ("foam", 0.0, 0.7)
        if v < 0.22:
            return ("light", 0.0, 0.8)
        if v < 0.5:
            return ("water", 0.0, 0.6)
        return ("deep", 0.0, 0.5)

    it.shape_xz("disc", "d", f, 1.0)
    reg(it, [12, 0.1, 12], [8, 0, 8], "납작한 원판. A와 B는 나선이 반대라 서로 반대로 돌리면 소용돌이로 보인다", scale=[12, 1, 12], spin=("cw" if d > 0 else "ccw"))

it = Fx("nfx_vortex_burst", "소용돌이 폭발 링", "top")
mats_water(it)


def f(x, z):
    r = math.hypot(x - 8, z - 8)
    a = math.atan2(z - 8, x - 8)
    if 5.0 <= r < 8.0:
        h = 2.4 if math.sin(a * 6) > 0 else 1.2
        return ("foam", 0.0, h + 1.0) if r > 6.6 else ("light", 0.0, h)
    return None


it.shape_xz("ring", "r", f, 1.0)
for k in range(12):
    ang = k * math.pi / 6
    px, pz = 8 + 7.2 * math.cos(ang), 8 + 7.2 * math.sin(ang)
    it.cube("spray", f"s{k}", [px - 0.4, 3.0, pz - 0.4], [px + 0.4, 5.0 + (k % 3) * 0.8, pz + 0.4], "core")
reg(it, [12, 2, 12], [8, 0, 8], "마지막 폭발 링. 반경 6칸까지 커지며 사라짐", scale=[12, 2, 12])

# ================================================================== 익사자 소환 2종
it = Fx("nfx_summon_circle", "익사자 소환진", "top")
mats_water(it)


def f(x, z):
    for cx in (4.2, 11.8):
        r = math.hypot(x - cx, z - 8)
        if 2.6 <= r < 3.6:
            return ("glow", 0.0, 0.4)
        if r < 0.8:
            return ("core", 0.0, 0.5)
    if 7.6 <= x <= 8.4 or (7.0 <= x <= 9.0 and abs(z - 8 - 0.0) < 0.2):
        pass
    if 4.6 <= x <= 11.4 and abs(z - (8 + 1.1 * math.sin(x * 1.3))) < 0.4:
        return ("light", 0.0, 0.4)
    for cx in (4.2, 11.8):
        r = math.hypot(x - cx, z - 8)
        if 0.8 <= r < 2.6 and (int(r * 2) % 2 == 0) and abs(math.sin(math.atan2(z - 8, x - cx) * 3)) > 0.6:
            return ("water", 0.0, 0.3)
    return None


it.shape_xz("circle", "c", f, 0.5)
reg(it, [4, 0.1, 4], [8, 0, 8], "바닥 소환진. 작은 원 두 개가 물결 줄로 이어진다. 반경 2칸", scale=[4, 1, 4])

it = Fx("nfx_summon_bubbles", "거품 기둥")
mats_water(it)
for k in range(34):
    yy = k * 0.46
    ang = k * 2.4
    rr = 1.2 + 2.2 * ((k * 7) % 5) / 5
    px, pz = 8 + rr * math.cos(ang), 8 + rr * math.sin(ang)
    s = (0.35, 0.6, 0.9, 1.3)[k % 4]
    it.cube("bubbles", f"b{k}", [px - s, yy, pz - s], [px + s, yy + 2 * s, pz + s], "light" if k % 3 else "foam")
    if k % 4 == 3:
        it.cube("bubbles", f"bs{k}", [px - s * 0.3, yy + s * 1.3, pz - s * 0.3 - s * 0.3], [px + s * 0.3, yy + s * 1.7, pz - s * 0.3 + s * 0.3], "core")
reg(it, [2, 3, 2], [8, 0, 8], "바닥에서 올라오는 거품 기둥(크고 작은 거품)", scale=[1.5, 3 / 0.5, 1.5])

# ================================================================== 색의 진주 4종 + 맞힘 + 받침대
PEARLS = {"red": ((200, 40, 56), (255, 120, 130)), "blue": ((36, 90, 220), (130, 190, 255)),
          "green": ((36, 170, 90), (140, 240, 170)), "yellow": ((230, 190, 40), (255, 238, 140))}
for nm, (dark, lite) in PEARLS.items():
    it = Fx(f"nfx_pearl_{nm}", f"색의 진주 ({nm})")
    it.mat("dark", dark, "water")
    it.mat("lite", lite, "water")
    it.mat("glow", (255, 255, 255), "glow", True)
    it.mat("silver", (196, 212, 226), "metal")
    it.sphere("pearl", "p", 8, 8, 8, 5.2, lambda t: "dark" if t < 0.35 else "lite" if t > 0.7 else "dark")
    for k in range(12):  # 속에서 일렁이는 물결(표면 발광 점)
        yy = 4 + k * 0.7
        ang = k * 1.1
        rr = math.sqrt(max(0.0, 5.2 ** 2 - (yy - 8) ** 2)) * 0.93 + 0.1
        px, pz = 8 + rr * math.cos(ang), 8 + rr * math.sin(ang)
        it.cube("ripple", f"w{k}", [px - 0.35, yy, pz - 0.35], [px + 0.35, yy + 0.5, pz + 0.35], "glow")
    for q, (a, b) in enumerate((([1.8, 7.7, 1.8], [14.2, 8.3, 2.5]), ([1.8, 7.7, 13.5], [14.2, 8.3, 14.2]), ([1.8, 7.7, 2.5], [2.5, 8.3, 13.5]), ([13.5, 7.7, 2.5], [14.2, 8.3, 13.5]))):
        it.cube("ring", f"ring{q}", a, b, "silver")
    it.cube("shine", "shine", [5.2, 10.6, 4.6], [6.4, 11.8, 5.2], "glow")
    reg(it, [1, 1, 1], [8, 8, 8], f"받침대 위에 뜬 {nm} 진주", scale=[1, 1, 1], color=nm)

it = Fx("nfx_pearl_hit", "진주 맞힘 번쩍임")
mats_water(it)
it.sphere("core", "c", 8, 8, 8, 2.4, lambda t: "core")
for k in range(8):
    ang = k * math.pi / 4
    L = 7.2 if k % 2 == 0 else 5.2
    for j, (w, a, b) in enumerate(((1.1, 2.2, L * 0.55), (0.6, L * 0.55, L))):
        px0, px1 = 8 + a * math.cos(ang), 8 + b * math.cos(ang)
        py0, py1 = 8 + a * math.sin(ang), 8 + b * math.sin(ang)
        if k % 2 == 0:
            xs = (min(px0, px1), max(px0, px1))
            ys = (min(py0, py1), max(py0, py1))
            if abs(math.cos(ang)) > 0.5:
                it.cube("star", f"s{k}{j}", [xs[0], 8 - w / 2, 8 - w / 2], [xs[1], 8 + w / 2, 8 + w / 2], "core")
            else:
                it.cube("star", f"s{k}{j}", [8 - w / 2, ys[0], 8 - w / 2], [8 + w / 2, ys[1], 8 + w / 2], "core")
        else:
            it.cube("star", f"s{k}{j}", [8 - w / 2, 8 + a, 8 - w / 2], [8 + w / 2, 8 + b, 8 + w / 2], "glow", None, ("z", -45 if k in (1, 5) else 45, [8, 8, 8]))
for q in range(12):
    ang = q * math.pi / 6
    it.cube("ring", f"rg{q}", [8 + 6.8 * math.cos(ang) - 0.5, 7.5, 8 + 6.8 * math.sin(ang) - 0.5], [8 + 6.8 * math.cos(ang) + 0.5, 8.5, 8 + 6.8 * math.sin(ang) + 0.5], "light")
reg(it, [2, 2, 2], [8, 8, 8], "진주를 맞혔을 때 퍼지는 번쩍임(색은 서버가 입힌다)", scale=[2, 2, 2])

it = Fx("nfx_pearl_pedestal", "진주 받침대")
it.mat("prism", (28, 74, 76), "stone")
it.mat("prism_l", (44, 112, 110), "stone")
it.mat("glow", CY, "glow", True)
it.mat("deep", (16, 40, 46), "stone")
it.cube("base", "base_a", [1, 0, 1], [15, 2, 15], "prism")
it.cube("base", "base_b", [2.4, 2, 2.4], [13.6, 3.2, 13.6], "prism_l")
it.cube("shaft", "shaft", [4, 3.2, 4], [12, 10.5, 12], "prism")
it.cube("shaft", "shaft_r", [4, 3.2, 4], [12, 10.5, 12], "prism", None, ("y", 45, [8, 3.2, 8]))
for k in range(4):
    a = k * math.pi / 2
    it.cube("shaft", f"rune{k}", [8 + 4.2 * math.cos(a) - 0.5 if k % 2 == 0 else 7.2, 4.5, 8 + 4.2 * math.sin(a) - 0.5 if k % 2 == 1 else 7.2],
            [8 + 4.2 * math.cos(a) + 0.5 if k % 2 == 0 else 8.8, 9.5, 8 + 4.2 * math.sin(a) + 0.5 if k % 2 == 1 else 8.8], "glow")
for nm, a, b in (("top_f", [2.4, 10.5, 2.4], [13.6, 14, 4.6]), ("top_b", [2.4, 10.5, 11.4], [13.6, 14, 13.6]),
                 ("top_l", [2.4, 10.5, 4.6], [4.6, 14, 11.4]), ("top_r", [11.4, 10.5, 4.6], [13.6, 14, 11.4])):
    it.cube("top", nm, a, b, "prism_l")
it.cube("top", "dish", [4.6, 10.5, 4.6], [11.4, 11.6, 11.4], "deep")
it.cube("top", "dish_glow", [6.4, 11.6, 6.4], [9.6, 11.9, 9.6], "glow")
reg(it, [2, 2, 2], [8, 0, 8], "동서남북 진주 받침대(어두운 프리즈머린 기둥, 윗면이 오목하게 파임)", scale=[2, 2, 2])

# ================================================================== 보호막 3종
def shell_mats(it):
    it.mat("wave", (60, 150, 220), "water")
    it.mat("wave_l", (150, 226, 250), "water")
    it.mat("foam", (236, 248, 253), "foam")
    it.mat("glow", CY, "glow", True)
    it.mat("crack", (250, 252, 255), "glow", True)


SH_R = 7.6
SH_LV = (-6.4, -3.4, 0.0, 3.4, 6.4)


def sh_ring(it, group, name, ry, y, h, t, m):
    for k, (p, q) in enumerate((((8 - ry, 8 - ry), (8 + ry, 8 - ry + t)), ((8 - ry, 8 + ry - t), (8 + ry, 8 + ry)),
                                ((8 - ry, 8 - ry + t), (8 - ry + t, 8 + ry - t)), ((8 + ry - t, 8 - ry + t), (8 + ry, 8 + ry - t)))):
        it.cube(group, f"{name}_{k}", [p[0], y, p[1]], [q[0], y + h, q[1]], m)
        it.cube(group, f"{name}_{k}r", [p[0], y, p[1]], [q[0], y + h, q[1]], m, None, ("y", 45, [8, y, 8]))


def sh_rad(dy):
    return math.sqrt(max(0.0, SH_R ** 2 - dy * dy)) * 0.93


def shield_lattice(it, cracked):
    """물결 격자 보호막: 위선 5개(가운데 것은 룬 띠) + 8방향 세로 살 + 교차점 장식 + 위아래 장미 문양"""
    for i, dy in enumerate(SH_LV):
        ry = sh_rad(dy)
        eq = dy == 0.0
        sh_ring(it, "rings", f"r{i}", ry, 8 + dy - (0.55 if eq else 0.35), 1.1 if eq else 0.7, 0.8 if eq else 0.6, "glow" if eq else ("wave_l" if i % 2 else "wave"))
    rnd2 = random.Random(5)
    broken = set(rnd2.sample(range(32), 14)) if cracked else set()
    n = 0
    for g in range(len(SH_LV) - 1):
        y0, y1 = 8 + SH_LV[g] + 0.4, 8 + SH_LV[g + 1] - 0.4
        rm = sh_rad((SH_LV[g] + SH_LV[g + 1]) / 2) * 0.99
        for k in range(8):
            if n not in broken:
                ang = k * math.pi / 4
                px, pz = 8 + rm * math.cos(ang), 8 + rm * math.sin(ang)
                it.cube("ribs", f"rib{n}", [px - 0.3, y0, pz - 0.3], [px + 0.3, y1, pz + 0.3], "foam" if (g + k) % 2 else "wave_l")
            n += 1
    for i, dy in enumerate(SH_LV):
        ry = sh_rad(dy) * 0.99
        for k in range(8):
            ang = k * math.pi / 4
            if cracked and (i + k) % 3 == 0:
                continue
            px, pz = 8 + ry * math.cos(ang), 8 + ry * math.sin(ang)
            sz = 0.55 if dy == 0.0 else 0.42
            it.cube("studs", f"st{i}_{k}", [px - sz, 8 + dy - sz, pz - sz], [px + sz, 8 + dy + sz, pz + sz], "crack" if dy == 0.0 else "foam")
    if not cracked:
        for k in range(4):  # 가운데 띠의 룬 판
            ang = k * math.pi / 2 + math.pi / 4
            px, pz = 8 + sh_rad(0) * 1.0 * math.cos(ang), 8 + sh_rad(0) * 1.0 * math.sin(ang)
            it.cube("runes", f"ru{k}", [px - 0.8, 7.2, pz - 0.8], [px + 0.8, 8.8, pz + 0.8], "crack")
        it.cube("caps", "top", [7, 15.1, 7], [9, 16.0, 9], "crack")
        it.cube("caps", "bot", [7, 0.0, 7], [9, 0.9, 9], "crack")
        for k in range(4):
            sgn = (-1, 1)[k % 2]
            if k < 2:
                it.cube("caps", f"top_a{k}", [8 - 2.6 * (k == 0) - 0.3 * (k == 1), 14.6, 6.9], [8 + 2.6 * (k == 1) + 0.3 * (k == 0), 15.1, 9.1], "foam")
            else:
                it.cube("caps", f"top_b{k}", [6.9, 14.6, 8 - 2.6 * (k == 2) - 0.3 * (k == 3)], [9.1, 15.1, 8 + 2.6 * (k == 3) + 0.3 * (k == 2)], "foam")


it = Fx("nfx_shield", "보호막")
shell_mats(it)
shield_lattice(it, False)
reg(it, [8, 8, 8], [8, 8, 8], "보스를 감싸는 물결 격자 보호막(위선 5개, 가운데는 빛나는 룬 띠, 8방향 살과 교차 장식). 지름 8칸", scale=[8 / 0.95, 8 / 0.95, 8 / 0.95])

it = Fx("nfx_shield_cracked", "보호막 (금간 상태)")
shell_mats(it)
shield_lattice(it, True)
CRACK = [(-1.0, 7.0), (1.2, 3.6), (-1.0, 0.5), (2.0, -3.5), (0.2, -7.0)]
for k in range(32):  # 앞쪽 껍질 위에 번개 모양 금(흰빛)
    t = k / 31 * (len(CRACK) - 1)
    i = min(len(CRACK) - 2, int(t))
    f_ = t - i
    px = CRACK[i][0] + (CRACK[i + 1][0] - CRACK[i][0]) * f_
    py = CRACK[i][1] + (CRACK[i + 1][1] - CRACK[i][1]) * f_
    zz = -math.sqrt(max(0.0, 7.7 ** 2 - px * px - py * py))
    it.cube("crack", f"cr{k}", [8 + px - 0.5, 8 + py - 0.5, 8 + zz - 0.55], [8 + px + 0.5, 8 + py + 0.5, 8 + zz + 0.2], "crack")
reg(it, [8, 8, 8], [8, 8, 8], "진주를 한 번 맞혔을 때(살이 끊기고 앞쪽에 흰 금이 번쩍임)", scale=[8 / 0.95, 8 / 0.95, 8 / 0.95])

it = Fx("nfx_shield_break", "보호막 깨짐 파편")
shell_mats(it)
for k in range(70):
    a1, a2 = rnd.random() * 6.28, math.asin(rnd.random() * 2 - 1)
    rr = 6.8 + rnd.random() * 1.6
    px, py, pz = 8 + rr * math.cos(a2) * math.cos(a1), 8 + rr * math.sin(a2), 8 + rr * math.cos(a2) * math.sin(a1)
    s = 0.5 + rnd.random() * 1.0
    dx, dy, dz = abs(px - 8), abs(py - 8), abs(pz - 8)
    if dx >= dy and dx >= dz:
        lo, hi = [px - 0.25, py - s, pz - s], [px + 0.25, py + s, pz + s]
    elif dy >= dz:
        lo, hi = [px - s, py - 0.25, pz - s], [px + s, py + 0.25, pz + s]
    else:
        lo, hi = [px - s, py - s, pz - 0.25], [px + s, py + s, pz + 0.25]
    it.cube("shards", f"f{k}", lo, hi, ("wave", "wave_l", "foam", "crack")[k % 4])
reg(it, [8, 8, 8], [8, 8, 8], "보호막이 깨져 흩어지는 파편(바깥으로 퍼지며 사라짐)", scale=[8 / 0.95, 8 / 0.95, 8 / 0.95])

# ================================================================== 정답 색 표식 (속이 빈 마름모 틀)
it = Fx("nfx_color_mark", "정답 색 표식")
it.mat("mark", (255, 255, 255), "flat", True)
it.mat("edge", (225, 240, 250), "flat", True)


def f(x, y):
    d = abs(x - 8) + abs(y - 8)
    if 6.0 <= d <= 8.0:
        return ("edge" if d > 7.2 else "mark", 6.9, 9.1)
    return None


it.shape("frame", "m", f, 0, 16, 0, 16, 0.5)
reg(it, [1.5, 1.5, 0.15], [8, 8, 8], "보스 머리 위 정답 색 표식(속이 빈 마름모 틀, 색은 서버가 입힌다)", scale=[1.5, 1.5, 1.5], tint=True)


# ======================================================================== P1: 2페이즈 「폭풍」 · 3페이즈 「심연」 · 공통 연출
def shape_yz(self, group, name, f, step=0.5, z0=0.0, z1=16.0, y0=0.0, y1=16.0):
    """옆(YZ) 도형: f(z, y) -> (재료, x왼, x오른). 같은 줄에서 z 방향으로 이어진 같은 칸은 합친다"""
    n = 0
    y = y0
    while y < y1 - 1e-9:
        run = None
        z = z0
        while z < z1 + 1e-9:
            v = f(z + step / 2, y + step / 2) if z < z1 - 1e-9 else None
            if run and v == run[2]:
                run[1] = z + step
            else:
                if run:
                    m, xa, xb = run[2]
                    self.cube(group, f"{name}{n}", [xa, y, run[0]], [xb, y + step, run[1]], m)
                    n += 1
                run = [z, z + step, v] if v else None
            z += step
        y += step


Fx.shape_yz = shape_yz


def mats_storm(it):
    mats_water(it)
    it.mat("bolt", (150, 190, 255), "glow", True)
    it.mat("dark", (14, 24, 54), "stone")
    it.mat("silver", (206, 220, 232), "metal")
    it.mat("mist", (190, 218, 236), "foam")


# ---------------------------------------------------------------- 2페이즈 「폭풍」
it = Fx("nfx_thunder_mark", "낙뢰 표식", "top")
mats_storm(it)
BOLT_G = [(8.0, 4.5), (9.6, 6.7), (6.6, 8.2), (9.4, 10.0), (7.0, 11.8)]


def f(x, z):
    r = math.hypot(x - 8, z - 8)
    if 6.9 <= r < 8.0:
        return ("bolt", 0.0, 0.4)
    if 4.6 <= r < 5.3 and math.sin(math.atan2(z - 8, x - 8) * 8) > -0.2:
        return ("water", 0.0, 0.3)
    if line_dist(x, z, BOLT_G) < 0.55:
        return ("core", 0.0, 0.5)
    return None


it.shape_xz("mark", "m", f, 0.67)
reg(it, [6, 0.1, 6], [8, 0, 8], "바닥 원 표식(번개 문양과 물결). 반경 3칸", scale=[6, 1, 6])

it = Fx("nfx_thunder_bolt", "낙뢰 기둥")
mats_storm(it)
MAIN = [(8.0, 16.0), (10.2, 13.0), (6.4, 10.2), (9.8, 7.0), (6.2, 4.0), (8.0, 0.0)]
BR = [[(10.2, 13.0), (12.8, 11.2), (13.6, 8.4)], [(6.4, 10.2), (3.4, 8.8), (2.6, 6.0)], [(9.8, 7.0), (12.0, 4.4)]]


def bolt(x, y):
    d = min([line_dist(x, y, MAIN)] + [line_dist(x, y, b) * 1.6 for b in BR])
    if d < 0.45:
        return "core"
    if d < 1.0:
        return "bolt"
    return None


it.shape("p1", "a", lambda x, y: ((bolt(x, y), 7.3, 8.7) if bolt(x, y) else None), 0, 16, 0, 16, 1.0)
it.shape_yz("p2", "b", lambda z, y: ((bolt(z, y), 7.3, 8.7) if bolt(z, y) else None), 1.0)
reg(it, [1.6, 10, 1.6], [8, 0, 8], "낙뢰 기둥(지그재그 번개). 높이 10칸", scale=[1.6, 10, 1.6])

it = Fx("nfx_thunder_impact", "낙뢰 충격 링과 균열", "top")
mats_storm(it)
CRK = []
for k in range(8):
    a = k * math.pi / 4 + 0.2
    pts = [(8, 8)]
    for j in range(1, 5):
        a += (0.25 if j % 2 else -0.25)
        pts.append((8 + j * 1.8 * math.cos(a), 8 + j * 1.8 * math.sin(a)))
    CRK.append(pts)


def f(x, z):
    r = math.hypot(x - 8, z - 8)
    if 6.4 <= r < 7.6:
        return ("bolt", 0.0, 0.6)
    d = min(line_dist(x, z, p) for p in CRK)
    if r < 7.6 and d < 0.33:
        return ("dark", 0.0, 0.3)
    if r < 7.6 and d < 0.62:
        return ("bolt", 0.0, 0.4)
    if r < 1.5:
        return ("core", 0.0, 0.8)
    return None


it.shape_xz("ring", "r", f, 0.67)
reg(it, [6, 0.2, 6], [8, 0, 8], "번개가 닿은 자리의 충격 링과 균열. 반경 3칸", scale=[6, 1, 6])


def cyl_rings(it, group, name, r, y0, y1, step, matf, hollow=True):
    n = 0
    y = y0
    while y < y1 - 1e-9:
        t = 0.7
        s = r * 0.93
        m = matf((y - y0) / (y1 - y0))
        for k, (a, b) in enumerate((((8 - s, 8 - s), (8 + s, 8 - s + t)), ((8 - s, 8 + s - t), (8 + s, 8 + s)),
                                    ((8 - s, 8 - s + t), (8 - s + t, 8 + s - t)), ((8 + s - t, 8 - s + t), (8 + s, 8 + s - t)))):
            it.cube(group, f"{name}{n}_{k}", [a[0], y, a[1]], [b[0], y + step, b[1]], m)
            it.cube(group, f"{name}{n}_{k}r", [a[0], y, a[1]], [b[0], y + step, b[1]], m, None, ("y", 45, [8, y, 8]))
        y += step
        n += 1


it = Fx("nfx_cage", "물감옥")
mats_storm(it)
CG_R = 6.0
# 바닥: 어두운 프리즈머린 팔각 판 + 빛나는 룬 테두리와 룬 눈금 + 안쪽 물웅덩이
it.cube("base", "plate", [2.0, 0, 2.0], [14.0, 0.7, 14.0], "dark")
it.cube("base", "plate_r", [2.0, 0, 2.0], [14.0, 0.7, 14.0], "dark", None, ("y", 45, [8, 0, 8]))
sh_ring(it, "base", "rim", 5.6, 0.7, 0.3, 0.5, "glow")
for k in range(8):
    ang = k * math.pi / 4 + math.pi / 8
    px, pz = 8 + 4.2 * math.cos(ang), 8 + 4.2 * math.sin(ang)
    it.cube("base", f"tick{k}", [px - 0.5, 0.7, pz - 0.5], [px + 0.5, 0.95, pz + 0.5], "core")
it.cube("pool", "pool", [3.2, 0.7, 3.2], [12.8, 1.2, 12.8], "water")
it.cube("pool", "pool_r", [3.2, 0.7, 3.2], [12.8, 1.2, 12.8], "light", None, ("y", 45, [8, 0.7, 8]))
# 기둥 8개: 3마디(번갈아 색) + 아래 받침과 위 머리 장식
for k in range(8):
    ang = k * math.pi / 4
    px, pz = 8 + CG_R * math.cos(ang), 8 + CG_R * math.sin(ang)
    for j, (y0, y1) in enumerate(((0.7, 4.9), (4.9, 9.1), (9.1, 13.3))):
        it.cube("post", f"p{k}_{j}", [px - 0.4, y0, pz - 0.4], [px + 0.4, y1, pz + 0.4], "foam" if j % 2 == 0 else "light")
    it.cube("post", f"pf{k}", [px - 0.8, 0.7, pz - 0.8], [px + 0.8, 1.6, pz + 0.8], "silver")
    it.cube("post", f"pc{k}", [px - 0.7, 13.3, pz - 0.7], [px + 0.7, 14.2, pz + 0.7], "silver")
# 물 띠 3개(속이 빈 고리, 높이마다 색을 달리 해서 일렁이는 느낌)와 위쪽 빛 고리
for i, (y, m) in enumerate(((3.0, "water"), (6.6, "light"), (10.2, "water"))):
    sh_ring(it, "band", f"b{i}", 5.6, y, 0.7, 0.45, m)
sh_ring(it, "band", "top", 6.0, 14.2, 0.8, 0.5, "glow")
# 위쪽: 기둥 끝이 안쪽으로 모이는 계단 창살 + 꼭대기 물방울 구슬
for k in range(8):
    ang = k * math.pi / 4
    for j, (rr, y0, y1) in enumerate(((5.0, 15.0, 16.4), (3.4, 16.4, 17.6))):
        px, pz = 8 + rr * math.cos(ang), 8 + rr * math.sin(ang)
        it.cube("crown", f"c{k}_{j}", [px - 0.4, y0, pz - 0.4], [px + 0.4, y1, pz + 0.4], "foam" if j == 0 else "core")
it.sphere("orb", "o", 8, 18.2, 8, 1.7, lambda t: "core" if t > 0.6 else "light", step=1.1)
for k in range(10):
    a2, yy = rnd.random() * 6.28, 1.8 + rnd.random() * 11
    rr = 0.8 + rnd.random() * 3.6
    px, pz = 8 + rr * math.cos(a2), 8 + rr * math.sin(a2)
    s2 = 0.3 + rnd.random() * 0.45
    it.cube("bubbles", f"b{k}", [px - s2, yy, pz - s2], [px + s2, yy + 2 * s2, pz + s2], "core" if k % 3 == 0 else "light")
reg(it, [2.5, 3, 2.5], [8, 0, 8], "플레이어를 가두는 물감옥(룬 받침 위 8기둥, 물 띠 3겹, 위로 모이는 창살과 꼭대기 구슬, 안쪽 거품). 지름 2.5칸, 높이 3.4칸", scale=[2.5 / 0.8, 3 / 1.0, 2.5 / 0.8])

it = Fx("nfx_cage_break", "물감옥 파열 거품")
mats_storm(it)
for k in range(46):
    a1, yy = rnd.random() * 6.28, rnd.random() * 15
    rr = 4 + rnd.random() * 4.0
    px, pz = 8 + rr * math.cos(a1), 8 + rr * math.sin(a1)
    s = 0.3 + rnd.random() * 0.8
    it.cube("bubbles", f"b{k}", [px - s, yy, pz - s], [px + s, yy + 2 * s, pz + s], ("light", "foam", "core", "water")[k % 4])
for k in range(10):
    a1 = k * math.pi / 5
    it.cube("splash", f"s{k}", [8 + 6.8 * math.cos(a1) - 0.5, 0, 8 + 6.8 * math.sin(a1) - 0.5], [8 + 6.8 * math.cos(a1) + 0.5, 1.6, 8 + 6.8 * math.sin(a1) + 0.5], "foam")
for k in range(8):  # 터져 나가는 고리 조각
    a1 = k * math.pi / 4 + 0.2
    px, pz = 8 + 5.4 * math.cos(a1), 8 + 5.4 * math.sin(a1)
    it.cube("ringbits", f"rb{k}", [px - 1.2, 5 + (k % 3) * 3, pz - 0.4], [px + 1.2, 5.8 + (k % 3) * 3, pz + 0.4], "water", None, ("y", 45 if k % 2 else 0, [px, 6, pz]))
reg(it, [3, 3, 3], [8, 0, 8], "감옥이 풀리며 터지는 거품. 지름 3칸", scale=[3 / 0.9, 3 / 1.0, 3 / 0.9])

it = Fx("nfx_clone_bubble", "분신 머리 위 거품 3개")
mats_storm(it)
for nm, cx, cy, cz, r in (("a", 8, 4, 8, 3.4), ("b", 10.6, 9.8, 7.2, 2.6), ("c", 5.8, 12.6, 8.8, 2.0)):
    it.sphere(nm, nm, cx, cy, cz, r, lambda t: "core" if t > 0.78 else "light" if t > 0.3 else "water", step=1.0)
    it.cube(nm + "_s", nm + "_shine", [cx - r * 0.5, cy + r * 0.3, cz - r - 0.15], [cx - r * 0.2, cy + r * 0.6, cz - r * 0.8], "core")
reg(it, [1.2, 2, 1.2], [8, 0, 8], "진짜 분신 머리 위 거품 3개 묶음. 높이 2칸", scale=[1.2, 2, 1.2])

it = Fx("nfx_clone_flicker", "가짜 분신 깜빡임 링", "top")
mats_storm(it)


def f(x, z):
    r = math.hypot(x - 8, z - 8)
    a = math.atan2(z - 8, x - 8)
    rr = 6.0 + 1.2 * math.sin(a * 5)
    if abs(r - rr) < 0.65:
        return ("light", 0.0, 0.6)
    if abs(r - (rr - 2.0)) < 0.35 and math.sin(a * 3) > 0:
        return ("water", 0.0, 0.4)
    return None


it.shape_xz("ring", "r", f, 0.67)
for k in range(8):
    a = k * math.pi / 4 + 0.3
    it.cube("drops", f"d{k}", [8 + 7.4 * math.cos(a) - 0.4, 0.6, 8 + 7.4 * math.sin(a) - 0.4], [8 + 7.4 * math.cos(a) + 0.4, 2.2, 8 + 7.4 * math.sin(a) + 0.4], "foam")
reg(it, [4, 1, 4], [8, 0, 8], "가짜 분신을 맞혔을 때 깜빡이는 물결 실루엣 링. 반경 2칸", scale=[4 / 1.0, 1, 4 / 1.0])

it = Fx("nfx_fog", "물안개 덩어리")
mats_storm(it)
for k in range(30):
    a, rr = rnd.random() * 6.28, rnd.random() * 5.5
    px, pz = 8 + rr * math.cos(a), 8 + rr * math.sin(a)
    sx, sz, sy = 1.2 + rnd.random() * 2.6, 1.2 + rnd.random() * 2.6, 0.8 + rnd.random() * 1.8
    y0 = rnd.random() * 2.5
    it.cube("mist", f"m{k}", [px - sx / 2, y0, pz - sz / 2], [px + sx / 2, y0 + sy, pz + sz / 2], "mist" if k % 3 else "foam")
reg(it, [4, 2, 4], [8, 0, 8], "분신 구간에 깔리는 낮은 물안개 덩어리(선택). 지름 4칸", scale=[4 / 1.0, 2 / 0.3, 4 / 1.0])


def mirror_pillar(it, lit):
    it.mat("prism", (24, 64, 68), "stone")
    it.mat("prism_l", (44, 104, 104), "stone")
    it.mat("silver", (206, 222, 234) if not lit else (255, 255, 255), "metal", lit)
    it.mat("glow", CY, "glow", True)
    it.mat("shine", (255, 255, 255), "glow", True)
    it.cube("base", "base", [1, 0, 3], [15, 3, 13], "prism")
    it.cube("base", "base2", [2.5, 3, 4], [13.5, 5, 12], "prism_l")
    it.cube("shaft", "back", [3, 5, 4.5], [13, 29, 10.6], "prism")
    it.cube("shaft", "top", [2, 29, 3.5], [14, 32, 12.5], "prism_l")
    it.cube("shaft", "side_l", [2.2, 5, 4.4], [3, 29, 12], "prism_l")
    it.cube("shaft", "side_r", [13, 5, 4.4], [13.8, 29, 12], "prism_l")
    it.cube("mirror", "plate", [3.2, 6, 10.6], [12.8, 28.2, 11.4], "silver")
    it.cube("mirror", "frame_t", [2.8, 28.2, 10.4], [13.2, 29.2, 11.6], "prism_l")
    it.cube("mirror", "frame_b", [2.8, 5.0, 10.4], [13.2, 6.0, 11.6], "prism_l")
    for k in range(3):  # 은빛 면에 비스듬한 반사 줄
        it.cube("mirror", f"streak{k}", [4 + k * 3.2, 9 + k * 3.5, 11.4], [5.6 + k * 3.2, 17 + k * 3.5, 11.55], "shine" if lit else "prism_l", None, ("z", 22.5, [4.8 + k * 3.2, 13 + k * 3.5, 11.4]))
    if lit:
        for k in range(10):  # 번쩍이는 광채
            a = k * math.pi / 5
            it.cube("halo", f"h{k}", [8 + 7.4 * math.cos(a) - 0.5, 17 + 11 * math.sin(a) - 0.5, 11.6], [8 + 7.4 * math.cos(a) + 0.5, 17 + 11 * math.sin(a) + 0.5, 12.6], "glow")


it = Fx("nfx_mirror_pillar", "거울 기둥")
mirror_pillar(it, False)
reg(it, [2, 4, 2], [8, 0, 8], "반사 물대포용 거울 기둥(정면 +Z에 은빛 반사면, 뒤는 어두운 프리즈머린). 폭 2칸 높이 4칸", scale=[2, 2, 2])
it = Fx("nfx_mirror_lit", "거울 기둥 (번쩍임)")
mirror_pillar(it, True)
reg(it, [2, 4, 2], [8, 0, 8], "반사되는 순간 번쩍이는 거울 기둥", scale=[2, 2, 2])

it = Fx("nfx_reflect_beam", "반사된 물대포 한 마디")
it.mat("core", (255, 255, 255), "glow", True)
it.mat("silver", (206, 222, 236), "metal")
it.mat("sil_d", (140, 164, 190), "metal")
it.mat("glow", (200, 235, 255), "glow", True)
it.cube("core", "core_a", [6.4, 6.4, 0], [9.6, 9.6, 16], "core")
it.cube("core", "core_b", [6.4, 6.4, 0], [9.6, 9.6, 16], "core", None, ("z", 45, [8, 8, 8]))
for k in range(8):
    for j in range(3):
        idx = (k + j * 3) % 8
        ang = idx * math.pi / 4
        px, py = 8 + 5.2 * math.cos(ang), 8 + 5.2 * math.sin(ang)
        it.cube("swirl", f"s{k}{j}", [px - 1.1, py - 1.1, k * 2], [px + 1.1, py + 1.1, k * 2 + 2], "silver" if j else "sil_d")
for k in range(8):
    ang = k * math.pi / 4 + 0.4
    px, py = 8 + 3.4 * math.cos(ang), 8 + 3.4 * math.sin(ang)
    it.cube("inner", f"i{k}", [px - 0.7, py - 0.7, k * 2 + 0.5], [px + 0.7, py + 0.7, k * 2 + 2.5], "glow")
reg(it, [2, 2, 6], [8, 8, 0], "거울에 튕겨 나온 물대포 한 마디(수압 포격과 같은 규격, 은빛). +Z로 이어 붙인다", scale=[2, 2, 6], tile_len_px=16)

it = Fx("nfx_stun_stars", "그로기 별과 물방울", "top")
mats_storm(it)
for k in range(5):
    a = k * 2 * math.pi / 5
    px, pz = 8 + 5.6 * math.cos(a), 8 + 5.6 * math.sin(a)
    it.cube("stars", f"s{k}a", [px - 1.6, 7.4, pz - 0.4], [px + 1.6, 8.6, pz + 0.4], "core")
    it.cube("stars", f"s{k}b", [px - 0.4, 7.4, pz - 1.6], [px + 0.4, 8.6, pz + 1.6], "core")
    it.cube("stars", f"s{k}c", [px - 0.4, 6.4, pz - 0.4], [px + 0.4, 9.6, pz + 0.4], "bolt")
    it.cube("stars", f"s{k}d", [px - 1.1, 7.6, pz - 1.1], [px + 1.1, 8.4, pz + 1.1], "bolt", None, ("y", 45, [px, 7.6, pz]))
    a2 = a + math.pi / 5
    qx, qz = 8 + 5.6 * math.cos(a2), 8 + 5.6 * math.sin(a2)
    it.cube("drops", f"d{k}", [qx - 0.45, 6.6, qz - 0.45], [qx + 0.45, 8.6, qz + 0.45], "light")
    it.cube("drops", f"dt{k}", [qx - 0.25, 8.6, qz - 0.25], [qx + 0.25, 9.4, qz + 0.25], "foam")
for k in range(20):
    a = k * math.pi / 10
    it.cube("ring", f"r{k}", [8 + 5.6 * math.cos(a) - 0.25, 7.8, 8 + 5.6 * math.sin(a) - 0.25], [8 + 5.6 * math.cos(a) + 0.25, 8.2, 8 + 5.6 * math.sin(a) + 0.25], "water")
reg(it, [3, 1, 3], [8, 8, 8], "그로기 때 머리 위를 도는 별과 물방울. 코드가 돌린다", scale=[3 / 1.0, 1, 3 / 1.0])

# ---------------------------------------------------------------- 3페이즈 「심연」
it = Fx("nfx_tide_surface", "수면 한 칸 판", "top")
mats_storm(it)


def f(x, z):
    w = math.sin(x * math.pi / 4) + math.sin(z * math.pi / 4 + 1.0)
    if w > 1.2:
        return ("light", 0.0, 1.0)
    if w > 0.2:
        return ("water", 0.0, 0.9)
    if w < -1.3:
        return ("foam", 0.0, 1.0)
    return ("deep", 0.0, 0.85)


it.shape_xz("surf", "s", f, 1.0)
reg(it, [6, 0.1, 6], [8, 0, 8], "수면 한 칸 판(이어 붙여도 어긋나지 않는 반복 무늬). 폭 6칸", scale=[6, 1, 6], tile="seamless")

it = Fx("nfx_tide_edge", "수면 가장자리 파도 마루")
mats_storm(it)
for x in range(16):
    h = 2.2 + 1.6 * math.sin(x * math.pi / 4)
    it.cube("crest", f"c{x}", [x, 0, 5.5], [x + 1, h, 10.5], "foam")
    it.cube("crest", f"cw{x}", [x, 0, 3.5], [x + 1, max(1.0, h * 0.5), 5.5], "light")
    it.cube("crest", f"cb{x}", [x, 0, 10.5], [x + 1, max(1.0, h * 0.4), 12.5], "water")
    if x % 2 == 0:
        it.cube("spray", f"sp{x}", [x + 0.2, h, 6.5 + (x % 4) * 0.4], [x + 0.8, h + 1.0 + (x % 3) * 0.4, 7.3 + (x % 4) * 0.4], "foam")
reg(it, [6, 1, 1], [0, 0, 8], "수면 가장자리 파도 마루(거품 띠). X 방향으로 이어 붙여 원형 담 안쪽을 따라 배치. 길이 6칸", scale=[6, 1, 1], tile="seamless_x")

it = Fx("nfx_wave_crest", "솟는 큰 파도")
mats_storm(it)


def wh(x):
    return 2 + 11 * math.sin(min(1.0, max(0.0, (x - 1) / 9)) * math.pi / 2) ** 1.2


def f(x, y):
    body = 1 <= x <= 11 and y <= wh(x)
    hook = ((x - 11.5) ** 2 + (y - 12) ** 2 <= 3.6 ** 2) and not ((x - 11.5) ** 2 + (y - 11.2) ** 2 <= 2.0 ** 2) and x >= 9.5 and y >= 10.5
    if not (body or hook) or y < 0:
        return None
    if hook or (body and y > wh(x) - 1.0):
        return ("foam", 5.5, 10.5)
    return ("water" if (int(x) + int(y)) % 3 else "deep", 6.2, 9.8)


it.shape("wave", "w", f, 0, 16, 0, 16, 1.0)
reg(it, [8, 8, 2], [8, 0, 8], "물이 차오를 때 한 번 솟았다 가라앉는 큰 파도(선택). 폭 8칸", scale=[8 / 1.0, 8 / 1.0, 2])


def heart(it, cracks, gap):
    it.mat("core", (160, 244, 255), "glow", True)
    it.mat("crys", (40, 150, 220), "water")
    it.mat("crys_d", (24, 90, 170), "water")
    it.mat("coral", (224, 110, 122), "coral")
    it.mat("coral_tip", (250, 206, 194), "coral")
    it.mat("rock", (40, 70, 84), "stone")
    it.mat("crack", (8, 24, 48), "stone")
    it.mat("crack_g", (235, 252, 255), "glow", True)
    it.cube("base", "base_a", [3, 0, 3], [13, 2, 13], "rock")
    it.cube("base", "base_b", [4, 2, 4], [12, 3, 12], "rock", None, ("y", 45, [8, 2, 8]))
    # 크리스털 심장: 마름모(아래가 둥글고 위가 뾰족한 모양)
    ys = [(3, 5.6), (4, 6.5), (5, 7.2), (6, 7.6), (7, 7.8), (8, 7.6), (9, 7.0), (10, 6.0), (11, 4.8), (12, 3.4), (13, 2.0), (14, 0.8)]
    for k, (y, h) in enumerate(ys):
        s = h * 0.5 * 1.0
        m = "core" if 6 <= y <= 9 and h > 3 and k % 2 == 0 else ("crys" if k % 2 else "crys_d")
        it.cube("heart", f"h{k}a", [8 - s, y + 0.0, 8 - s], [8 + s, y + 1, 8 + s], m)
        it.cube("heart", f"h{k}b", [8 - s, y + 0.0, 8 - s], [8 + s, y + 1, 8 + s], m, None, ("y", 45, [8, y, 8]))
    for k in range(6):  # 바깥을 감싸는 산호뿔
        a = k * math.pi / 3 + 0.2
        hx, hz = 8 + 5.4 * math.cos(a), 8 + 5.4 * math.sin(a)
        ax, ang = ("x", -22.5 * math.sin(a) if False else 22.5)[0], 22.5
        tilt = ("z", -22.5 if math.cos(a) > 0 else 22.5, [hx, 2.5, hz]) if abs(math.cos(a)) > 0.5 else ("x", 22.5 if math.sin(a) > 0 else -22.5, [hx, 2.5, hz])
        it.cube("horns", f"hn{k}a", [hx - 0.9, 2.5, hz - 0.9], [hx + 0.9, 6.5, hz + 0.9], "coral", None, tilt)
        it.cube("horns", f"hn{k}b", [hx - 0.6, 6.5, hz - 0.6], [hx + 0.6, 10.0, hz + 0.6], "coral", None, tilt)
        it.cube("horns", f"hn{k}c", [hx - 0.35, 10.0, hz - 0.35], [hx + 0.35, 12.0, hz + 0.35], "coral_tip", None, tilt)
    for k in range(cracks):  # 맞을 때마다 늘어나는 금 (앞면 +Z 쪽 표면)
        t = k / max(1, cracks - 1)
        yy = 4 + 9 * t
        xx = 8 + 1.8 * math.sin(k * 1.9)
        zz = 8 + math.sqrt(max(0.0, (max(1.0, ys[min(len(ys) - 1, int(yy - 3))][1] * 0.5 * 1.0)) ** 2 - (xx - 8) ** 2)) + 0.1
        it.cube("cracks", f"cr{k}", [xx - 0.35, yy, zz - 0.15], [xx + 0.35, yy + 1.1, zz + 0.4], "crack_g" if k % 2 else "crack")


it = Fx("nfx_heart", "심해의 심장")
heart(it, 0, False)
reg(it, [3, 3, 3], [8, 0, 8], "바닥에서 박동하는 푸른 심장 수정(산호뿔이 감쌈). 서버가 박동(확대 축소)시킨다. 높이 3칸", scale=[3, 3 / 0.9, 3])
it = Fx("nfx_heart_cracked_1", "심해의 심장 (금 1단계)")
heart(it, 5, False)
reg(it, [3, 3, 3], [8, 0, 8], "한 번 맞은 상태: 균열 5개", scale=[3, 3 / 0.9, 3])
it = Fx("nfx_heart_cracked_2", "심해의 심장 (금 2단계)")
heart(it, 14, True)
reg(it, [3, 3, 3], [8, 0, 8], "두 번 맞은 상태: 균열 14개", scale=[3, 3 / 0.9, 3])

it = Fx("nfx_heart_break", "심장 파편")
heart_mats = lambda: None
it.mat("core", (160, 244, 255), "glow", True)
it.mat("crys", (40, 150, 220), "water")
it.mat("crys_d", (24, 90, 170), "water")
it.mat("coral", (224, 110, 122), "coral")
it.mat("rock", (40, 70, 84), "stone")
for k in range(44):
    a1, a2 = rnd.random() * 6.28, rnd.random() * 1.6 - 0.2
    rr = 2 + rnd.random() * 5.5
    px, py, pz = 8 + rr * math.cos(a1) * math.cos(a2), 4 + rr * math.sin(a2) + 3, 8 + rr * math.sin(a1) * math.cos(a2)
    s = 0.4 + rnd.random() * 1.0
    it.cube("shards", f"f{k}", [px - s * 0.6, py - s, pz - s * 0.6], [px + s * 0.6, py + s, pz + s * 0.6], ("crys", "crys_d", "coral", "core", "rock")[k % 5],
            None, ("y", 22.5 * (k % 3), [px, py, pz]) if k % 3 else None)
for k in range(14):
    a = rnd.random() * 6.28
    rr = 4 + rnd.random() * 4
    px, pz = 8 + rr * math.cos(a), 8 + rr * math.sin(a)
    it.cube("dust", f"d{k}", [px - 0.25, 1 + rnd.random() * 12, pz - 0.25], [px + 0.25, 1.6 + rnd.random() * 12, pz + 0.25], "core")
reg(it, [4, 3, 4], [8, 0, 8], "부서져 흩어지는 심장 파편. 지름 4칸", scale=[4 / 1.0, 3 / 0.9, 4 / 1.0])

it = Fx("nfx_air_column", "공기 방울 기둥")
mats_storm(it)
for k in range(36):
    yy = k * 0.44
    a = k * 2.1
    rr = 0.8 + 1.6 * ((k * 5) % 4) / 4
    px, pz = 8 + rr * math.cos(a), 8 + rr * math.sin(a)
    s = (0.5, 1.0, 0.7, 1.5)[k % 4]
    it.cube("bubbles", f"b{k}", [px - s, yy, pz - s], [px + s, yy + 2 * s, pz + s], "foam" if k % 3 == 0 else "light")
    if k % 4 == 3:
        it.cube("bubbles", f"bs{k}", [px - s * 0.35, yy + s * 1.2, pz - s - 0.1], [px + s * 0.35, yy + s * 1.7, pz - s + 0.2], "core")
reg(it, [1.4, 4, 1.4], [8, 0, 8], "위로 오르는 큰·작은 공기 방울 기둥. 높이 4칸", scale=[1.4 / 0.6, 4 / 1.0, 1.4 / 0.6])

it = Fx("nfx_clock_ring", "조수 시계 고리", "top")
mats_storm(it)


def f(x, z):
    r = math.hypot(x - 8, z - 8)
    if 6.4 <= r < 7.6:
        a = math.atan2(z - 8, x - 8)
        return ("water" if math.sin(a * 15) > -0.3 else "light", 0.0, 0.6)
    return None


it.shape_xz("ring", "r", f, 1.0)
for k in range(30):
    a = k * math.pi / 15
    big = k % 5 == 0
    L = 1.5 if big else 0.9
    cx, cz = 8 + 6.9 * math.cos(a), 8 + 6.9 * math.sin(a)
    it.cube("ticks", f"t{k}", [cx - (0.55 if big else 0.35), 0.6, cz - (0.55 if big else 0.35)], [cx + (0.55 if big else 0.35), 0.6 + L, cz + (0.55 if big else 0.35)], "core" if big else "bolt")
reg(it, [4, 1, 4], [8, 0, 8], "보스 머리 위 조수 시계 고리(눈금 30개, 5칸마다 큰 눈금). 지름 4칸", scale=[4 / 1.0, 1, 4 / 1.0])

it = Fx("nfx_clock_hand", "조수 시계 바늘", "top")
mats_storm(it)
it.mat("tip", (255, 255, 255), "glow", True)
it.cube("hand", "shaft", [7.4, 0, 8], [8.6, 1.2, 21], "glow")
it.cube("hand", "shaft_l", [7.0, 0.1, 9], [7.4, 1.1, 19], "water")
it.cube("hand", "shaft_r", [8.6, 0.1, 9], [9.0, 1.1, 19], "water")
it.cube("hand", "arrow_a", [6.6, 0, 20], [9.4, 1.2, 22], "tip")
it.cube("hand", "arrow_b", [7.4, 0, 22], [8.6, 1.2, 24], "tip")
it.cube("hand", "tail", [7.0, 0, 4.5], [9.0, 1.2, 8], "light")
it.cube("hand", "hub", [6.8, 0, 6.8], [9.2, 1.6, 9.2], "core")
it.cube("hand", "hub_r", [6.8, 0, 6.8], [9.2, 1.6, 9.2], "core", None, ("y", 45, [8, 0, 8]))
reg(it, [0.2, 0.1, 2], [8, 0, 8], "조수 시계 바늘(+Z가 가리키는 쪽, 회전 중심은 모델 가운데). 길이 2칸", scale=[2, 2, 2])

it = Fx("nfx_pressure_ring", "수압 링", "top")
mats_storm(it)


def f(x, z):
    r = math.hypot(x - 8, z - 8)
    a = math.atan2(z - 8, x - 8)
    if 6.6 <= r < 7.9:
        return ("deep", 0.0, 0.5)
    if 4.4 <= r < 5.2 and math.sin(a * 6) > -0.4:
        return ("water", 0.0, 0.4)
    if 2.2 <= r < 2.8 and math.sin(a * 4) > 0.2:
        return ("light", 0.0, 0.3)
    return None


it.shape_xz("ring", "r", f, 0.67)
reg(it, [3, 0.1, 3], [8, 0, 8], "물속에 오래 있는 플레이어 발밑 수압 링(선택, 단계마다 색이 진해짐은 서버가 처리). 반경 1.5칸", scale=[3, 1, 3])

# ---------------------------------------------------------------- 공통 연출
it = Fx("nfx_phase_ripple", "페이즈 전환 충격파", "top")
mats_storm(it)


def f(x, z):
    r = math.hypot(x - 8, z - 8)
    a = math.atan2(z - 8, x - 8)
    jag = 0.35 * math.sin(a * 9)
    for rc, w, m in ((3.0, 0.5, "core"), (5.1, 0.6, "light"), (7.3, 0.7, "water")):
        if abs(r - rc - jag) < w:
            return (m, 0.0, 0.5)
    return None


it.shape_xz("rip", "r", f, 0.67)
for k in range(12):
    a = k * math.pi / 6
    it.cube("rays", f"r{k}", [8 + 4.0 * math.cos(a) - 0.3, 0, 8 + 4.0 * math.sin(a) - 0.3], [8 + 4.0 * math.cos(a) + 0.3, 0.5, 8 + 4.0 * math.sin(a) + 0.3], "foam")
reg(it, [24, 0.2, 24], [8, 0, 8], "가운데에서 바깥으로 퍼지는 넓은 물결 링. 반경 12칸", scale=[24 / 1.0, 1, 24 / 1.0])

it = Fx("nfx_altar_crack", "제단 균열과 구멍", "top")
mats_storm(it)
AC = []
for k in range(9):
    a = k * 2 * math.pi / 9 + 0.15
    pts = [(8 + 2.6 * math.cos(a), 8 + 2.6 * math.sin(a))]
    for j in range(1, 5):
        a += (0.2 if j % 2 else -0.22)
        pts.append((8 + (2.6 + j * 1.3) * math.cos(a), 8 + (2.6 + j * 1.3) * math.sin(a)))
    AC.append(pts)


def f(x, z):
    r = math.hypot(x - 8, z - 8)
    if r < 2.2:
        return ("dark", 0.0, 0.3)
    if r < 3.0:
        return ("core", 0.0, 0.5)
    d = min(line_dist(x, z, p) for p in AC)
    if d < 0.3:
        return ("dark", 0.0, 0.3)
    if d < 0.6:
        return ("glow", 0.0, 0.4)
    return None


it.shape_xz("crack", "c", f, 0.67)
reg(it, [8, 0.1, 8], [8, 0, 8], "2→3 전환, 제단 둘레의 방사형 균열과 아래에서 푸른 빛이 새는 구멍. 반경 4칸", scale=[8, 1, 8])

it = Fx("nfx_death_bubbles", "처치 물거품")
mats_storm(it)
for nm, cx, cy, cz, r in (("a", 8, 3.6, 8, 3.4), ("b", 4.6, 7.2, 10, 2.5), ("c", 11.6, 10.4, 6.2, 2.1)):
    it.sphere(nm, nm, cx, cy, cz, r, lambda t: "core" if t > 0.8 else "light" if t > 0.3 else "water", step=1.0)
for k in range(30):
    a, yy = rnd.random() * 6.28, 1 + rnd.random() * 14
    rr = 1 + rnd.random() * 6
    px, pz = 8 + rr * math.cos(a), 8 + rr * math.sin(a)
    s = 0.25 + rnd.random() * 0.55
    it.cube("small", f"b{k}", [px - s, yy, pz - s], [px + s, yy + 2 * s, pz + s], "foam" if k % 2 else "light")
reg(it, [4, 6, 4], [8, 0, 8], "처치 때 물거품이 되어 가라앉는 크고 작은 거품 덩어리. 높이 6칸", scale=[4 / 1.0, 6 / 1.0, 4 / 1.0])

it = Fx("nfx_entrance_seal", "입구 물 장막")
mats_storm(it)
for x in range(16):
    for j, (y0, y1, m) in enumerate(((0, 6.5 + (x % 3), "water"), (6.5 + (x % 3), 13 + (x % 4) * 0.5, "light" if x % 2 else "deep"), (13 + (x % 4) * 0.5, 17.5 + (x % 5) * 0.4, "water"))):
        it.cube("curtain", f"c{x}{j}", [x, y0, 7.3], [x + 1, y1, 8.7], m)
    it.cube("foam", f"f{x}", [x - 0.1, 17.5 + (x % 5) * 0.4, 6.8], [x + 1.1, 19 + (x % 3) * 0.5, 9.2], "foam")
    if x % 3 == 0:
        it.cube("streak", f"s{x}", [x + 0.3, 3 + (x % 4) * 2, 6.9], [x + 0.7, 9 + (x % 4) * 2, 7.3], "core")
reg(it, [4, 5, 1], [8, 0, 8], "입장 시 입구를 막는 세로로 흐르는 물 커튼(위쪽에 거품). 폭 4칸 높이 5칸", scale=[4 / 1.0, 4 / 1.0, 1])


# ================================================================== 물방울 연사
it = Fx("nfx_droplet", "물방울 (날아가는 탄)")
mats_water(it)
NS = 13
for i in range(NS):  # 앞(+Z)이 둥글고 뒤가 뾰족한 물방울: 2칸 두께 조각을 뒤에서 앞으로 쌓는다
    t = (i + 0.5) / NS
    rr = 4.3 * (t ** 0.8) * math.sqrt(max(0.0, 1 - t ** 4.2))
    if rr < 0.35:
        continue
    z0 = 1.5 + i * 0.95
    m = "core" if t > 0.88 else "light" if t > 0.62 else "water" if t > 0.3 else "deep"
    it.cube("body", f"d{i}a", [8 - rr, 8 - rr, z0], [8 + rr, 8 + rr, z0 + 0.95], m)
    it.cube("body", f"d{i}b", [8 - rr, 8 - rr, z0], [8 + rr, 8 + rr, z0 + 0.95], m, None, ("z", 45, [8, 8, z0]))
it.cube("shine", "hl1", [6.4, 9.2, 11.2], [7.6, 10.6, 12.4], "foam")
it.cube("shine", "hl2", [8.0, 10.4, 11.0], [8.8, 11.0, 11.6], "foam")
for k, (dx, dy, dz, sz) in enumerate(((1.2, 0.4, 0.3, 0.5), (-1.0, -0.6, -0.3, 0.4), (0.3, -1.2, 0.0, 0.35))):  # 꼬리에 흩날리는 물방울
    it.cube("trail", f"t{k}", [8 + dx - sz, 8 + dy - sz, 0.2 + dz], [8 + dx + sz, 8 + dy + sz, 0.2 + dz + 2 * sz], "foam")
reg(it, [1.2, 1.2, 1.4], [8, 8, 8], "날아가는 물방울 탄(앞이 둥글고 꼬리가 뾰족, 흰 하이라이트). 모델 +Z 가 진행 방향. 길이 1.4칸", scale=[1.4, 1.4, 1.4])

it = Fx("nfx_droplet_splash", "물방울 터짐")
mats_water(it)
sh_ring(it, "ring", "r", 5.4, 0.0, 0.7, 0.6, "water")
sh_ring(it, "ring", "r2", 3.4, 0.7, 0.6, 0.5, "light")
it.cube("spout", "col", [6.8, 0.7, 6.8], [9.2, 5.4, 9.2], "light")
it.cube("spout", "col2", [7.4, 5.4, 7.4], [8.6, 7.4, 8.6], "foam")
for k in range(8):  # 왕관처럼 튀는 물줄기
    a1 = k * math.pi / 4
    px, pz = 8 + 4.2 * math.cos(a1), 8 + 4.2 * math.sin(a1)
    h = 3.4 + (k % 2) * 2.0
    it.cube("crown", f"w{k}", [px - 0.45, 0.7, pz - 0.45], [px + 0.45, 0.7 + h, pz + 0.45], "water")
    it.cube("crown", f"wt{k}", [px - 0.4, 0.7 + h, pz - 0.4], [px + 0.4, 1.5 + h, pz + 0.4], "foam")
for k in range(10):
    a1 = k * 0.628 + 0.3
    rr = 2.5 + (k % 3) * 1.6
    px, pz = 8 + rr * math.cos(a1), 8 + rr * math.sin(a1)
    yy = 7.2 + (k % 4) * 1.4
    it.cube("drops", f"s{k}", [px - 0.45, yy, pz - 0.45], [px + 0.45, yy + 0.9, pz + 0.45], "core" if k % 3 == 0 else "foam")
reg(it, [1.6, 1.6, 1.6], [8, 0, 8], "물방울이 터질 때 튀는 물 왕관(바닥 고리, 가운데 물기둥, 8갈래 물줄기). 지름 1.6칸", scale=[1.6, 1.6, 1.6])


# ------------------------------------------------------------------ 미리보기
def render(it, tex, S=14):
    W = 16
    my = max([16] + [c["b"][1] for c in it.cubes])
    S0 = S
    if it.view != "top" and my > 16:
        S = S * 16 / my  # 키가 큰 모델은 한 칸에 다 들어오게 줄인다
    img = Image.new("RGB", (W * S0, W * S0), (18, 28, 42))
    dr = ImageDraw.Draw(img)
    top = it.view == "top"
    order = sorted(it.cubes, key=(lambda c: c["b"][1]) if top else (lambda c: -c["a"][2]))
    for c in order:
        a, b = c["a"], c["b"]
        if top:
            x0, y0, x1, y1 = a[0] * S, a[2] * S, b[0] * S, b[2] * S
            face = "up"
        else:
            x0, y0, x1, y1 = a[0] * S, (W - b[1]) * S, b[0] * S, (W - a[1]) * S
            face = "north"
        if c["rot"]:
            px = tex.crop(tuple(it.face_uv(c, face))).convert("RGB").resize((1, 1)).getpixel((0, 0))
            dr.rectangle([x0, y0, x1, y1], fill=px)
            continue
        t = tex.crop(tuple(it.face_uv(c, face)))
        w, h = max(1, round(x1 - x0)), max(1, round(y1 - y0))
        t = t.resize((w, h), Image.NEAREST)
        img.paste(t.convert("RGB"), (int(x0), int(y0)), t.split()[3])
    return img


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    cols, S = 5, 14
    rows = (len(FX) + cols - 1) // cols
    sheet = Image.new("RGB", (cols * 16 * S, rows * (16 * S + 16)), (10, 16, 26))
    dr = ImageDraw.Draw(sheet)
    for i, it in enumerate(FX):
        tex = it.write()
        ox, oy = (i % cols) * 16 * S, (i // cols) * (16 * S + 16)
        sheet.paste(render(it, tex, S), (ox, oy + 16))
        dr.text((ox + 3, oy + 2), f"{it.id[4:]} ({len(it.cubes)}) {'top' if it.view == 'top' else ''}", fill=(200, 230, 240))
        print(it.id, len(it.cubes))
    sheet.save(OUT / "nargas_fx_preview.png")
    (OUT / "nargas_fx_bindings.json").write_text(json.dumps({"forward": "+Z", "unit": "16px = 1 block", "models": BIND}, ensure_ascii=False, indent=1), encoding="utf-8")


if __name__ == "__main__":
    main()
