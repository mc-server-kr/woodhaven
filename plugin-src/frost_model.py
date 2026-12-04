"""서리 거인 3D 모델 v3 (직육면체 모델, 시안 이미지에 맞춰 묵직하게) + 보스 모델 공용 도구.
build_pack.py 가 frost_model / root_model 의 files() 를 불러다 리소스팩에 넣는다.
좌표는 모델 픽셀(1블록=16). 아이템 모델 허용 범위(-16~32)에 맞춰 발바닥이 y=-16, 키 48픽셀(3블록)이고,
게임에서는 BossModel.SCALE 배로 키운다. 앞면은 -z(북쪽). 부위별로 나눠 움직인다 (다리·팔은 관절 기준 회전).
부위: legl legr torso head arml armr glow(눈·가슴 핵: 항상 밝게)
python frost_model.py 로 정면/옆면 미리보기를 frost_model_preview.png 에 저장한다.
"""
import io
import json
import math
import random
import sys
from pathlib import Path

from PIL import Image, ImageDraw

T = 32  # 텍스처 한 장 크기(픽셀)


# ------------------------------------------------------------ 공용 도구 (root_model.py 도 쓴다)

def box(a, b, tex="stone", north=None, south=None):
    faces = {f: {"texture": f"#{tex}"} for f in ("north", "south", "east", "west", "up", "down")}
    if north:
        faces["north"] = {"texture": f"#{north}"}
    if south:
        faces["south"] = {"texture": f"#{south}"}
    return {"from": [float(v) for v in a], "to": [float(v) for v in b], "faces": faces}


def mirror(els):
    """x 를 16 - x 로 뒤집은 복사본"""
    out = []
    for e in els:
        a, b = e["from"], e["to"]
        out.append({"from": [16 - b[0], a[1], a[2]], "to": [16 - a[0], b[1], b[2]], "faces": e["faces"]})
    return out


def shift_x(els, dx):
    return [{"from": [e["from"][0] + dx, e["from"][1], e["from"][2]], "to": [e["to"][0] + dx, e["to"][1], e["to"][2]],
             "faces": e["faces"]} for e in els]


def squash_x(els, k=0.75, c=1.0):
    """왼쪽 다리를 가운데 틈이 생기게 좁힌다: x' = c + x*k"""
    return [{"from": [c + e["from"][0] * k, e["from"][1], e["from"][2]], "to": [c + e["to"][0] * k, e["to"][1], e["to"][2]],
             "faces": e["faces"]} for e in els]


def resolve_zfight(parts):
    """같은 방향을 보는 면이 같은 평면에서 겹치면 게임에서 깜빡이며 깨진다.
    겹치는 쌍마다 나중 요소의 그 면을 0.03픽셀씩 바깥으로 밀어 어느 쪽이 위인지 정해 준다."""
    els = [e for part in parts.values() for e in part]
    face_axis = {"west": (0, -1), "east": (0, 1), "down": (1, -1), "up": (1, 1), "north": (2, -1), "south": (2, 1)}
    fixed = 0
    for _ in range(6):
        changed = False
        for i, e1 in enumerate(els):
            for e2 in els[i + 1:]:
                for face, (ax, sign) in face_axis.items():
                    v1 = e1["from"][ax] if sign < 0 else e1["to"][ax]
                    v2 = e2["from"][ax] if sign < 0 else e2["to"][ax]
                    if abs(v1 - v2) > 1e-6:
                        continue
                    others = [k for k in range(3) if k != ax]
                    if all(min(e1["to"][k], e2["to"][k]) - max(e1["from"][k], e2["from"][k]) > 1e-6 for k in others):
                        key = "from" if sign < 0 else "to"
                        nv = max(-16.0, min(32.0, e2[key][ax] + sign * 0.03))  # 모델 허용 범위(-16~32)를 넘으면 클라이언트가 모델을 통째로 버린다
                        if abs(nv - e2[key][ax]) > 1e-9:
                            e2[key][ax] = nv
                            changed = True
                            fixed += 1
        if not changed:
            break
    return fixed


def build_files(prefix, parts, textures, ns="woodhaven"):
    """리소스팩 파일: 텍스처, 부위별 모델(models/item/boss/<prefix>_<부위>.json), 아이템 정의(items/<prefix>_<부위>.json)"""
    out = {}
    for name, img in textures.items():
        buf = io.BytesIO()
        img.save(buf, "PNG")
        out[f"assets/{ns}/textures/item/boss/{prefix}_{name}.png"] = buf.getvalue()
    for part, els in parts.items():
        used = {f["texture"][1:] for e in els for f in e["faces"].values()}
        model = {"textures": {t: f"{ns}:item/boss/{prefix}_{t}" for t in sorted(used)}, "elements": els}
        model["textures"]["particle"] = model["textures"][sorted(used)[0]]
        out[f"assets/{ns}/models/item/boss/{prefix}_{part}.json"] = json.dumps(model).encode()
        out[f"assets/{ns}/items/{prefix}_{part}.json"] = json.dumps(
            {"model": {"type": "minecraft:model", "model": f"{ns}:item/boss/{prefix}_{part}"}}).encode()
    return out


def render(path, parts, textures, S=14):
    """정면(앞=-z에서 본 모습)과 옆(+x에서 본 모습) 간이 렌더: 면마다 실제 텍스처를 붙이고 먼 것부터 그린다"""
    W = 44
    img = Image.new("RGB", (2 * W * S, 50 * S), (20, 28, 38))
    els = [e for part in parts.values() for e in part]

    def paste(face, e, rect, ox):
        x0, y0, x1, y1 = rect
        w, h = max(1, int((x1 - x0) * S)), max(1, int((y1 - y0) * S))
        tex = textures[e["faces"][face]["texture"][1:]].convert("RGB").resize((w, h), Image.NEAREST)
        img.paste(tex, (int(ox + x0 * S), int(y0 * S)))
        ImageDraw.Draw(img).rectangle([ox + x0 * S, y0 * S, ox + x0 * S + w - 1, y0 * S + h - 1], outline=(14, 18, 24))

    for e in sorted(els, key=lambda e: -(e["from"][2] + e["to"][2])):
        a, b = e["from"], e["to"]
        paste("north", e, (a[0] + 14, 33 - b[1], b[0] + 14, 33 - a[1]), 0)
    for e in sorted(els, key=lambda e: (e["from"][0] + e["to"][0])):
        a, b = e["from"], e["to"]
        paste("east", e, (-b[2] + 30, 33 - b[1], -a[2] + 30, 33 - a[1]), W * S)
    img.save(path)


# ------------------------------------------------------------ 서리 거인 텍스처

def stone_tex():
    rnd = random.Random(3)
    img = Image.new("RGBA", (T, T))
    d = ImageDraw.Draw(img)
    base = (98, 106, 118)
    for y in range(T):
        for x in range(T):
            v = rnd.randint(-9, 9)
            img.putpixel((x, y), tuple(max(0, min(255, base[i] + v)) for i in range(3)) + (255,))
    mortar = (52, 58, 68, 255)
    for row in range(4):  # 돌벽돌 4줄
        y = row * 8
        d.line([(0, y), (T - 1, y)], fill=mortar)
        off = 0 if row % 2 == 0 else 8
        for x in range(off, T, 16):
            d.line([(x, y), (x, y + 7)], fill=mortar)
    for _ in range(40):  # 눈 부스러기와 얼룩
        img.putpixel((rnd.randrange(T), rnd.randrange(T)), (200, 216, 230, 255) if rnd.random() < 0.5 else (70, 78, 90, 255))
    return img


def ice_tex(base=(146, 204, 240), seed=5):
    rnd = random.Random(seed)
    img = Image.new("RGBA", (T, T))
    d = ImageDraw.Draw(img)
    for y in range(T):
        for x in range(T):
            v = rnd.randint(-10, 10)
            img.putpixel((x, y), tuple(max(0, min(255, base[i] + v)) for i in range(3)) + (255,))
    for g in range(0, T, 8):  # 얼음 정육면체 격자(시안의 복셀 결)
        d.line([(g, 0), (g, T - 1)], fill=tuple(int(c * 0.82) for c in base) + (255,))
        d.line([(0, g), (T - 1, g)], fill=tuple(int(c * 0.82) for c in base) + (255,))
    for _ in range(26):
        img.putpixel((rnd.randrange(T), rnd.randrange(T)), (236, 250, 255, 255))
    return img


def snow_tex():
    rnd = random.Random(9)
    img = Image.new("RGBA", (T, T))
    for y in range(T):
        for x in range(T):
            v = rnd.randint(-6, 6)
            img.putpixel((x, y), (238 + v, 246 + v, 252, 255))
    for _ in range(14):
        img.putpixel((rnd.randrange(T), rnd.randrange(T)), (190, 210, 230, 255))
    return img


def glow_tex(base=(96, 236, 255), seed=11):
    rnd = random.Random(seed)
    img = Image.new("RGBA", (T, T))
    for y in range(T):
        for x in range(T):
            v = rnd.randint(-12, 12)
            img.putpixel((x, y), tuple(max(0, min(255, c + v)) for c in base) + (255,))
    for _ in range(30):
        img.putpixel((rnd.randrange(T), rnd.randrange(T)), (255, 255, 240, 255))
    return img


def rune_tex():
    """돌 바탕에 청록 소용돌이 룬"""
    img = stone_tex()
    d = ImageDraw.Draw(img)
    cy = (96, 232, 255, 255)
    pts = [(5, 5), (26, 5), (26, 26), (8, 26), (8, 10), (21, 10), (21, 21), (13, 21), (13, 15), (17, 15)]
    for a, b in zip(pts, pts[1:]):
        d.line([a, b], fill=cy, width=2)
    return img


def snowflake_tex():
    """얼음 바탕에 청록 눈꽃 (망치 머리)"""
    img = ice_tex((120, 186, 232), 13)
    d = ImageDraw.Draw(img)
    c = T // 2
    for ang in range(0, 180, 30):
        a = math.radians(ang)
        d.line([(c - 12 * math.cos(a), c - 12 * math.sin(a)), (c + 12 * math.cos(a), c + 12 * math.sin(a))], fill=(150, 244, 255, 255), width=2)
    d.rectangle([c - 3, c - 3, c + 3, c + 3], fill=(235, 255, 255, 255))
    return img


TEXTURES = {
    "stone": stone_tex(), "ice": ice_tex(), "ice2": ice_tex((96, 160, 218), 6), "snow": snow_tex(),
    "glow": glow_tex(), "rune": rune_tex(), "flake": snowflake_tex(),
}

# ------------------------------------------------------------ 서리 거인 부위

# 다리 (왼쪽: x 0~8, 오른쪽은 거울)
leg = [
    box((0, -16, 2), (8, -12, 13), "ice"), box((0, -12, 2), (8, -11.4, 13), "snow"),
    box((0.5, -16, 0.4), (2.9, -13, 2), "ice"), box((3.2, -16, 0.4), (5.6, -13, 2), "ice"), box((5.9, -16, 0.4), (8, -13, 2), "ice"),
    box((1, -12, 3.5), (7, -5, 11.5), "ice2"),
    box((0.3, -8, 1.8), (7.7, -1, 12.7), "stone", north="rune"), box((0.3, -1, 1.8), (7.7, -0.3, 12.7), "snow"),
    box((1, -1, 3), (7, 4, 12), "stone"),
]

# 몸통
torso = [
    box((2.5, 3, 3.5), (13.5, 6, 12.5)), box((2, 5, 3), (14, 7, 13), "ice"),
    box((6, 4.5, 2.4), (10, 8, 3), "stone", north="rune"),
    box((5.5, -4, 2.6), (10.5, 5, 3.4), "stone", north="rune"),          # 앞으로 늘어진 룬 돌판
    box((6, -7, 2.7), (7.2, -4, 3.3), "ice"), box((8.8, -8, 2.7), (10, -4, 3.3), "ice"),
    box((3.4, -3, 2.7), (5, 5, 3.5), "ice"), box((11, -3, 2.7), (12.6, 5, 3.5), "ice"),
    box((0, 7, 2), (16, 20, 14), "stone", north="rune"),                  # 가슴
    box((-0.8, 7, 1.5), (1.2, 20, 14.5)), box((14.8, 7, 1.5), (16.8, 20, 14.5)),
    box((1, 17, 1.6), (15, 21, 14.4)), box((1, 21, 1.6), (15, 21.7, 14.4), "snow"),
    box((3, 21.7, 3.5), (13, 23, 12.5)),
    box((4.8, 9.4, 1.8), (11.2, 15.6, 2.2), "ice"),                       # 핵 테두리 (핵은 glow 부위)
]
# 어깨 (왼쪽, 오른쪽은 거울): 돌 견갑 + 눈 + 크고 높은 얼음 덩어리 + 고드름
shoulder = [
    box((-6, 15, 1), (1.5, 22, 15)), box((-6, 22, 1), (1.5, 22.8, 15), "snow"),
    box((-7, 22.8, 3), (-2.5, 29, 8), "ice"), box((-4, 22.8, 6), (-0.5, 30.5, 11), "ice"),
    box((-8, 19, 9), (-3, 26, 14), "ice"), box((-8.6, 22.5, 5), (-5.6, 27, 8.4), "ice"),
    box((-5.5, 22.8, 10), (-1.5, 27.5, 14.2), "ice"),
    box((-5, 11, 1.2), (-3.8, 15, 2.2), "ice"), box((-2.8, 10, 1.2), (-1.6, 15, 2.2), "ice"), box((-0.6, 12, 1.2), (0.6, 15, 2.2), "ice"),
    box((-6.6, 12, 4), (-5.4, 15, 5.2), "ice"), box((-6.6, 12, 9.6), (-5.4, 16, 10.8), "ice"),
]
torso += shoulder + mirror(shoulder)

# 머리: 돌 투구 + 눈 + 얼음 수염 + 왕관 결정
head = [
    box((4.2, 22, 4.2), (11.8, 28, 11.8)),
    box((3.6, 27.5, 3.6), (12.4, 29, 12.4), "stone"), box((3.6, 29, 3.6), (12.4, 29.5, 12.4), "snow"),
    box((6.2, 28.2, 3.2), (9.8, 31, 4.2), "stone", north="rune"),
    box((3.4, 22.5, 6), (4.2, 27, 10)), box((11.8, 22.5, 6), (12.6, 27, 10)),
    box((5, 19.5, 3.6), (11, 22.2, 5), "snow"),
    box((5.3, 16.5, 3.8), (10.7, 19.8, 5), "ice"), box((6.2, 13.5, 3.9), (9.8, 16.8, 4.8), "ice"), box((7, 11, 4), (9, 13.8, 4.6), "snow"),
    box((4.4, 20, 4.4), (5.6, 23, 5.6), "ice"), box((10.4, 20, 4.4), (11.6, 23, 5.6), "ice"),
    box((4.3, 29.5, 5), (5.9, 31.6, 6.6), "ice"), box((7.2, 29.5, 6.4), (8.8, 32, 8), "ice"), box((10.1, 29.5, 5), (11.7, 31.6, 6.6), "ice"),
]

# 팔 (왼쪽, 오른쪽은 거울): 굵은 얼음 팔 + 돌 팔꿈치 + 큰 주먹
arm = [
    box((-5.5, 6, 4.5), (0, 15, 11.5), "ice"),
    box((-6.2, 3, 4), (0.7, 7.6, 12), "stone"), box((-6.2, 7.6, 4), (0.7, 8.2, 12), "snow"),
    box((-6, -6, 4.2), (0.5, 3, 11.8), "ice2"),
    box((-6.4, -8.4, 3.8), (0.9, -5.6, 12.2), "stone"),
    box((-6.5, -13, 3.5), (1.2, -8.4, 12.5), "ice"),
    box((-6.5, -16, 3.5), (-4.3, -13, 5.6), "ice"), box((-3.9, -16, 3.5), (-1.7, -13, 5.6), "ice"), box((-1.3, -16, 3.5), (1, -13, 5.6), "ice"),
]
arm = shift_x(arm, -2)  # 팔을 몸에서 바깥으로 벌려 실루엣이 사람 모양이 되게
arm_r = mirror(arm)
for e in arm_r:  # 오른팔은 주먹이 높이 있고(팔뚝·손목·주먹·손가락을 5픽셀 올림) 아래에 망치 머리가 놓인다
    if e["to"][1] <= 3.1:
        e["from"][1] += 5
        e["to"][1] += 5
hammer = [
    box((17.4, -10, 7.2), (19.2, -3.4, 8.8), "stone"),
    box((13.2, -16, 2.2), (23.8, -10, 13.8), "ice", north="flake", south="flake"),
    box((12.6, -16.2 + 0.2, 1.8), (24.4, -15.2, 14.2), "stone"),
    box((12.6, -10.4, 1.8), (24.4, -9.6, 14.2), "stone"),
    box((12.6, -15.5, 1.8), (13.6, -10, 14.2), "stone"), box((23.4, -15.5, 1.8), (24.4, -10, 14.2), "stone"),
]

leg = squash_x(leg)  # 두 다리 사이에 틈
hammer = shift_x(hammer, 2)

glow = [
    box((5.4, 24.4, 4.0), (6.9, 25.8, 4.4), "glow"), box((9.1, 24.4, 4.0), (10.6, 25.8, 4.4), "glow"),   # 눈
    box((5.8, 10.4, 1.5), (10.2, 14.6, 1.9), "glow"),                                                     # 가슴 핵
]

PARTS = {"legl": leg, "legr": mirror(leg), "torso": torso, "head": head, "arml": arm, "armr": arm_r + hammer, "glow": glow}
ZFIGHT_FIXED = resolve_zfight(PARTS)


def files(ns="woodhaven"):
    return build_files("frost", PARTS, TEXTURES, ns)


if __name__ == "__main__":
    out = Path(sys.argv[1] if len(sys.argv) > 1 else "frost_model_preview.png")
    render(out, PARTS, TEXTURES)
    print("z-fight fixed", ZFIGHT_FIXED, "saved", out, {k: len(v) for k, v in PARTS.items()})
