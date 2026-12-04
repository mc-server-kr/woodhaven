"""테라크 보스 모델 보강 부위 (terrak_stone_spirit_v1 의 961큐브 모델에 더한다). 텍스처는 원본 terrak.png 를 그대로 쓰고,
원본 부위에서 재질별 면 UV(어두운 돌·사암·깎인 사암·호박·뜨거운 핵)를 골라 새 큐브에 입힌다. 좌표는 원본과 같다(바닥 y=0, 가운데 8,8, 앞면 -z).

부위 (BossModel 의 TERRAK_PARTS 와 이름이 같아야 한다):
  plate_l / plate_r : 가슴 핵을 덮는 돌 가슴판 두 장. 평소에는 닫혀 핵을 가리고, 핵 노출 때 바깥 경첩(x=3.6 / 12.4)을 축으로 앞쪽으로 열린다
  core_heart        : 가슴판 뒤의 큰 호박 결정 심장 (항상 밝게). 판이 열리면 드러난다
  orbit_rocks       : 허리 아래를 천천히 도는 바위 고리 (호박빛 금이 간 조각)
terrak_import.py 가 files() 로 팩에 넣는다.
"""
import json
import math
import random
from pathlib import Path

SRC = Path(r"C:\Users\junmi\Documents\Codex\2026-11-17\dl\outputs\terrak_stone_spirit_v1\parts")
rnd = random.Random(7)


def _faces(part, prefix):
    m = json.loads((SRC / f"{part}.json").read_text(encoding="utf-8"))
    for e in m["elements"]:
        if e["name"].startswith(prefix):
            return e["faces"]
    raise KeyError(prefix)


def materials():
    return {"dark": _faces("torso", "back_mass"), "sand": _faces("torso", "tapered_abdomen"), "chip": _faces("torso", "chipped_rib"),
            "frame": _faces("torso", "heart_frame"), "amber": _faces("glow", "amber_shard"), "hot": _faces("glow", "heart_center_diamond")}


def cube(name, a, b, mat, mats, rot=None):
    for v in list(a) + list(b):
        assert -16 <= v <= 32, (name, a, b)
    e = {"name": name, "from": [round(v, 4) for v in a], "to": [round(v, 4) for v in b],
         "faces": {f: dict(uv) for f, uv in mats[mat].items()}}
    if rot:
        ax, ang, org = rot
        assert ang % 22.5 == 0 and abs(ang) <= 45
        e["rotation"] = {"angle": ang, "axis": ax, "origin": [round(v, 4) for v in org]}
    return e


def plate(side, mats):
    """가슴판 한 장: 경첩 쪽(바깥)에서 가운데(x=8)까지, 높이 14~22.2, 앞면 z -0.45~0.85. 벽돌처럼 쌓인 조각 + 깨진 모서리 + 호박빛 금"""
    els = []
    x_out, x_in = (3.6, 8.0) if side == "l" else (8.0, 12.4)
    rows = [(14.0, 15.6), (15.6, 17.3), (17.3, 19.0), (19.0, 20.6), (20.6, 22.2)]
    for i, (y0, y1) in enumerate(rows):
        # 가운데 맞닿는 줄은 들쭉날쭉하게 (닫혔을 때 금처럼 보인다)
        jag = (0.25 if i % 2 else -0.2) * (1 if side == "l" else -1)
        a0, a1 = (x_out, x_in + jag) if side == "l" else (x_in + jag, x_out)
        z0 = -0.45 + rnd.random() * 0.12
        els.append(cube(f"plate_{side}_row{i}", [a0, y0, z0], [a1, y1, 0.85], "chip" if i % 2 else "sand", mats))
        # 돌 두께감: 바깥 가장자리 덧댄 테
        ex = (x_out, x_out + 0.7) if side == "l" else (x_out - 0.7, x_out)
        els.append(cube(f"plate_{side}_rim{i}", [ex[0], y0 + 0.1, -0.7], [ex[1], y1 - 0.1, 0.6], "dark", mats))
    # 위아래 덧돌 (상인방처럼)
    els.append(cube(f"plate_{side}_top", [min(x_out, x_in) - 0.1, 22.0, -0.75], [max(x_out, x_in) + 0.1, 22.9, 0.7], "frame", mats))
    els.append(cube(f"plate_{side}_bot", [min(x_out, x_in) - 0.1, 13.3, -0.75], [max(x_out, x_in) + 0.1, 14.2, 0.7], "frame", mats))
    # 새겨진 태양 반쪽 (판 두 장이 닫히면 하나의 원)
    cx = 8.0
    for k in range(7):
        ang = math.pi / 2 + (k / 6) * math.pi * (1 if side == "l" else -1)
        px, py = cx + math.cos(ang) * 2.6, 18.1 + math.sin(ang) * 2.6
        els.append(cube(f"plate_{side}_sun{k}", [px - 0.35, py - 0.35, -0.62], [px + 0.35, py + 0.35, -0.4], "amber", mats))
    # 호박빛 금 (지그재그)
    pts = [(x_out + (0.9 if side == "l" else -0.9), 21.4), (x_out + (1.8 if side == "l" else -1.8), 19.6),
           (x_out + (1.2 if side == "l" else -1.2), 17.8), (x_out + (2.4 if side == "l" else -2.4), 15.4)]
    for k in range(len(pts) - 1):
        (x0, y0), (x1, y1) = pts[k], pts[k + 1]
        for t in range(4):
            px, py = x0 + (x1 - x0) * t / 4, y0 + (y1 - y0) * t / 4
            els.append(cube(f"plate_{side}_crack{k}_{t}", [px - 0.16, py - 0.3, -0.58], [px + 0.16, py + 0.3, -0.42], "hot", mats))
    return els


def core_heart(mats):
    """가슴 오목한 자리(앞면 z≈0.9~4.8) 안쪽을 채우는 큰 결정 덩어리: 가운데 마름모 + 둘레 결정 기둥"""
    # 원본 glow(호박 조각 z 1.9~3.5, 가운데 마름모 z 1.0~2.3) 뒤쪽을 채워 겹치지 않게 한다
    els = [cube("heart_core", [5.9, 15.3, 3.5], [10.1, 20.9, 3.95], "hot", mats, ("z", 45, [8, 18.1, 3.7]))]
    for k in range(10):
        ang = k * math.pi / 5
        r = 2.9
        px, py = 8 + math.cos(ang) * r, 18.1 + math.sin(ang) * r
        h = 1.2 + (k % 3) * 0.5
        els.append(cube(f"heart_spike{k}", [px - 0.45, py - h / 2, 1.0 + (k % 2) * 0.3], [px + 0.45, py + h / 2, 3.9], "amber" if k % 2 else "hot", mats,
                        ("z", 22.5 if k % 2 else -22.5, [px, py, 2.5])))
    for k in range(12):  # 핵 둘레의 작은 결정 알갱이
        ang = k * math.pi / 6 + 0.2
        px, py = 8 + math.cos(ang) * 3.7, 18.1 + math.sin(ang) * 3.7
        els.append(cube(f"heart_grain{k}", [px - 0.25, py - 0.25, 1.0], [px + 0.25, py + 0.25, 1.8], "hot", mats))
    return els


def orbit_rocks(mats):
    """허리(y 4~11) 둘레 반지름 8~11.5 의 바위 조각 고리. 큰 바위에는 호박 금, 사이사이 모래 알갱이"""
    els = []
    n = 18
    for k in range(n):
        ang = k * 2 * math.pi / n + rnd.random() * 0.15
        r = 8.6 + rnd.random() * 2.6
        y = 5.0 + math.sin(k * 1.7) * 2.2 + rnd.random()
        cx, cz = 8 + math.cos(ang) * r, 8 + math.sin(ang) * r
        s = 0.7 + rnd.random() * 0.8
        mat = "dark" if k % 3 else "sand"
        rot = ("y", rnd.choice((-45, -22.5, 22.5, 45)), [cx, y, cz])
        els.append(cube(f"orbit_rock{k}", [cx - s, y - s * 0.8, cz - s], [cx + s, y + s * 0.8, cz + s], mat, mats, rot))
        if s > 1.1:  # 큰 바위: 위에 작은 돌 하나 + 호박 금
            els.append(cube(f"orbit_cap{k}", [cx - s * 0.5, y + s * 0.8, cz - s * 0.5], [cx + s * 0.5, y + s * 1.3, cz + s * 0.5], "chip", mats, rot))
            els.append(cube(f"orbit_vein{k}", [cx - 0.12, y - s * 0.6, cz - s - 0.05], [cx + 0.12, y + s * 0.6, cz + s + 0.05], "hot", mats, rot))
        for j in range(2):  # 뒤따르는 모래 알갱이
            a2 = ang - 0.12 * (j + 1)
            gx, gz = 8 + math.cos(a2) * r, 8 + math.sin(a2) * r
            gy = y + (rnd.random() - 0.5) * 0.8
            els.append(cube(f"orbit_grain{k}_{j}", [gx - 0.18, gy - 0.18, gz - 0.18], [gx + 0.18, gy + 0.18, gz + 0.18], "sand", mats))
    return els


def parts():
    mats = materials()
    return {"plate_l": plate("l", mats), "plate_r": plate("r", mats), "core_heart": core_heart(mats), "orbit_rocks": orbit_rocks(mats)}


if __name__ == "__main__":
    for k, v in parts().items():
        print(k, len(v))
