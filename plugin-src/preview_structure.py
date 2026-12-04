"""구조물 JSON 간이 미리보기: 위에서 본 모습, 남쪽에서 북쪽으로 본 모습, 비스듬한 모습(깊이 버퍼). 사용: python preview_structure.py <json> <출력 접두어>"""
import json
import math
import sys

import numpy as np
from PIL import Image

COL = [("water", (40, 110, 200)), ("sea_lantern", (210, 250, 245)), ("light_blue_stained_glass", (110, 190, 235)), ("white_stained_glass", (230, 240, 250)),
       ("blue_concrete", (30, 60, 150)), ("yellow_concrete", (220, 190, 60)), ("white_concrete", (240, 240, 240)), ("gold_block", (250, 210, 70)),
       ("dark_prismarine", (40, 90, 80)), ("prismarine_brick", (80, 150, 135)), ("prismarine", (95, 170, 160)), ("mossy_stone", (110, 130, 90)),
       ("cracked_stone", (105, 105, 105)), ("chiseled_stone", (130, 130, 130)), ("stone_brick", (125, 125, 125)), ("polished_andesite", (150, 150, 150)),
       ("diorite", (225, 225, 225)), ("tuff", (95, 100, 90)), ("stone", (115, 115, 115)), ("polished_blackstone", (30, 30, 40)), ("coral", (220, 110, 150)),
       ("green_wool", (50, 130, 60)), ("lime_wool", (110, 200, 60)), ("blue_wool", (40, 70, 160)), ("yellow_wool", (230, 200, 70)), ("light", None)]


def color(name):
    n = name.split("[")[0].replace("minecraft:", "")
    for k, c in COL:
        if k in n:
            return c
    return (150, 150, 150)


def main(path, prefix):
    d = json.load(open(path, encoding="utf-8"))
    pal = [color(n) for n in d["palette"]]
    blocks = [b for b in d["blocks"] if pal[b[3]] is not None]
    xs = [b[0] for b in blocks]
    ys = [b[1] for b in blocks]
    zs = [b[2] for b in blocks]
    x0, x1, y0, y1, z0, z1 = min(xs), max(xs), min(ys), max(ys), min(zs), max(zs)
    # 위에서 본 모습
    S = 6
    top = np.zeros(((z1 - z0 + 1), (x1 - x0 + 1), 3), np.uint8)
    topy = np.full((z1 - z0 + 1, x1 - x0 + 1), -999)
    for x, y, z, i in blocks:
        if y > topy[z - z0, x - x0]:
            topy[z - z0, x - x0] = y
            c = np.array(pal[i], np.float32) * (0.75 + 0.25 * min(1.0, max(0.0, (y + 5) / 40)))
            top[z - z0, x - x0] = c.astype(np.uint8)
    Image.fromarray(top).resize((top.shape[1] * S // 2, top.shape[0] * S // 2), Image.NEAREST).save(prefix + "_top.png")
    # 남쪽에서 북쪽으로 본 모습(가장 가까운 블록)
    W, H = x1 - x0 + 1, y1 - y0 + 1
    el = np.zeros((H, W, 3), np.uint8)
    elz = np.full((H, W), -999)
    for x, y, z, i in blocks:
        if z > elz[y1 - y, x - x0]:
            elz[y1 - y, x - x0] = z
            el[y1 - y, x - x0] = np.array(pal[i], np.float32).astype(np.uint8)
    el[elz == -999] = (20, 40, 70)
    Image.fromarray(el).resize((W * 5, H * 5), Image.NEAREST).save(prefix + "_south.png")
    # 비스듬한 모습: 남서쪽 위에서 본 깊이 버퍼 (점 투영)
    yaw, pit = math.radians(30), math.radians(32)
    cy, sy, cp, sp = math.cos(yaw), math.sin(yaw), math.cos(pit), math.sin(pit)
    cx0, cz0 = (x0 + x1) / 2, (z0 + z1) / 2
    pts = []
    for x, y, z, i in blocks:
        px, py, pz = x - cx0, y, z - cz0
        a, b = px * cy + pz * sy, -px * sy + pz * cy
        u = a
        v = -(py * cp - b * sp)
        dep = py * sp + b * cp
        pts.append((u, v, dep, i, py))
    us = [p[0] for p in pts]
    vs = [p[1] for p in pts]
    sc = 5.2
    Wd, Hd = int((max(us) - min(us)) * sc) + 12, int((max(vs) - min(vs)) * sc) + 12
    img = np.zeros((Hd, Wd, 3), np.uint8)
    img[:] = (14, 30, 56)
    zb = np.full((Hd, Wd), 1e9)
    for u, v, dep, i, py in sorted(pts, key=lambda p: -p[2]):
        px_ = int((u - min(us)) * sc) + 6
        py_ = int((v - min(vs)) * sc) + 6
        c = np.array(pal[i], np.float32) * (0.72 + 0.28 * min(1.0, max(0.0, (py + 8) / 40)))
        img[py_:py_ + int(sc) + 1, px_:px_ + int(sc) + 1] = c.astype(np.uint8)
    Image.fromarray(img).save(prefix + "_iso.png")
    print(Wd, Hd, (x0, x1, y0, y1, z0, z1))


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
