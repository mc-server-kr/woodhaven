"""나르가스 보스 카드 그림 (1200x1300): 모델(naga_model.py)을 3/4 시점으로 3D 렌더해 심해 배경에 얹는다.
면마다 텍스처를 평행사변형으로 붙이는 간이 렌더러(직교 투영, 화가 알고리즘)이다. 출력: boss_art/nargas_card_v2.png (정면판은 nargas_card_v2_front.png)
"""
import math
import random
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter

import naga_model as nm

HERE = Path(__file__).parent
W, H = 1200, 1300
FACES = {  # 면 -> (법선, 모서리 4개 [왼위, 오른위, 오른아래, 왼아래] 를 큐브 a(최소), b(최대)에서 고르는 규칙: (x,y,z 각각 'a'/'b'))
    "north": ((0, 0, -1), [("b", "b", "a"), ("a", "b", "a"), ("a", "a", "a"), ("b", "a", "a")]),   # 북쪽 면: 보는 사람 기준 왼쪽이 +x
    "south": ((0, 0, 1), [("a", "b", "b"), ("b", "b", "b"), ("b", "a", "b"), ("a", "a", "b")]),
    "east": ((1, 0, 0), [("b", "b", "b"), ("b", "b", "a"), ("b", "a", "a"), ("b", "a", "b")]),
    "west": ((-1, 0, 0), [("a", "b", "a"), ("a", "b", "b"), ("a", "a", "b"), ("a", "a", "a")]),
    "up": ((0, 1, 0), [("a", "b", "a"), ("b", "b", "a"), ("b", "b", "b"), ("a", "b", "b")]),
    "down": ((0, -1, 0), [("a", "a", "b"), ("b", "a", "b"), ("b", "a", "a"), ("a", "a", "a")]),
}


def rot_cube(pt, rot):
    """큐브 회전(한 축, 도): 기준점 주위로 오른손 방향"""
    if not rot:
        return pt
    ax, ang, org = rot
    a = math.radians(ang)
    x, y, z = pt[0] - org[0], pt[1] - org[1], pt[2] - org[2]
    if ax == "x":
        y, z = y * math.cos(a) - z * math.sin(a), y * math.sin(a) + z * math.cos(a)
    elif ax == "y":
        x, z = x * math.cos(a) + z * math.sin(a), -x * math.sin(a) + z * math.cos(a)
    else:
        x, y = x * math.cos(a) - y * math.sin(a), x * math.sin(a) + y * math.cos(a)
    return (x + org[0], y + org[1], z + org[2])


def camera(yaw, pitch):
    cy, sy, cp, sp = math.cos(math.radians(yaw)), math.sin(math.radians(yaw)), math.cos(math.radians(pitch)), math.sin(math.radians(pitch))

    def f(p):
        x, y, z = p[0] - 8, p[1] - 16, p[2] - 8
        x, z = x * cy + z * sy, -x * sy + z * cy        # 세로축(yaw) 회전
        y, z = y * cp - z * sp, y * sp + z * cp         # 위에서 내려다보는 기울기(pitch)
        return (-x, -y, z)                              # 화면: 오른쪽 = -x (정면에서 +x 가 왼쪽에 보인다), 아래 = +, 깊이 = z
    return f


def collect(cam, tex):
    faces = []
    for c in nm.CUBES:
        a, b = c["a"], c["b"]
        if c["group"].endswith("_on"):
            continue
        for fname, (nrm, corners) in FACES.items():
            pts = [rot_cube(tuple(a[i] if k == "a" else b[i] for i, k in enumerate(co)), c["rot"]) for co in corners]
            n0 = rot_cube(tuple(nrm[i] * 1.0 + 0 for i in range(3)), None)
            # 법선 회전: 기준점 없이 방향만 돌린다
            ctr = tuple((pts[0][i] + pts[2][i]) / 2 for i in range(3))
            if c["rot"]:
                o = rot_cube((0, 0, 0), c["rot"])
                n0 = tuple(rot_cube(nrm, c["rot"])[i] - o[i] for i in range(3)) if False else n0
            sp = [cam(p) for p in pts]
            # 화면에서 시계/반시계로 앞면 판정 (오른쪽 방향 x 아래 방향의 부호)
            ux, uy = sp[1][0] - sp[0][0], sp[1][1] - sp[0][1]
            vx, vy = sp[3][0] - sp[0][0], sp[3][1] - sp[0][1]
            if ux * vy - uy * vx <= 0:
                continue
            depth = sum(p[2] for p in sp) / 4
            faces.append((depth, c, fname, sp))
    faces.sort(key=lambda t: -t[0])
    return faces


def render(yaw, pitch, size, scale=None, offset=(0, 0)):
    """z 버퍼 방식: 면마다 화면 평행사변형 안의 픽셀에 텍스처를 입히고, 더 가까운 것만 남긴다"""
    import numpy as np
    tex = nm.atlas()
    ta = np.array(tex)
    cam = camera(yaw, pitch)
    faces = collect(cam, tex)
    xs = [p[0] for _, _, _, sp in faces for p in sp]
    ys = [p[1] for _, _, _, sp in faces for p in sp]
    if scale is None:
        scale = min(size[0] / (max(xs) - min(xs)), size[1] / (max(ys) - min(ys)))
    cx, cy = (max(xs) + min(xs)) / 2, (max(ys) + min(ys)) / 2
    col = np.zeros((H, W, 4), dtype=np.uint8)
    zb = np.full((H, W), np.inf)
    for depth, c, fname, sp in faces:
        P = [((p[0] - cx) * scale + W / 2 + offset[0], (p[1] - cy) * scale + H / 2 + offset[1]) for p in sp]
        Z = [p[2] for p in sp]
        u0, v0, u1, v1 = nm.face_uv(c, fname)
        sw, sh = u1 - u0, v1 - v0
        bx0, by0 = max(0, int(math.floor(min(p[0] for p in P)))), max(0, int(math.floor(min(p[1] for p in P))))
        bx1, by1 = min(W, int(math.ceil(max(p[0] for p in P))) + 1), min(H, int(math.ceil(max(p[1] for p in P))) + 1)
        if bx1 <= bx0 or by1 <= by0:
            continue
        ex, ey = P[1][0] - P[0][0], P[1][1] - P[0][1]
        fx, fy = P[3][0] - P[0][0], P[3][1] - P[0][1]
        det = ex * fy - ey * fx
        if abs(det) < 1e-6:
            continue
        X, Y = np.meshgrid(np.arange(bx0, bx1) + 0.5, np.arange(by0, by1) + 0.5)
        dx, dy = X - P[0][0], Y - P[0][1]
        s_ = (fy * dx - fx * dy) / det
        t_ = (-ey * dx + ex * dy) / det
        inside = (s_ >= 0) & (s_ < 1) & (t_ >= 0) & (t_ < 1)
        if not inside.any():
            continue
        z = Z[0] + s_ * (Z[1] - Z[0]) + t_ * (Z[3] - Z[0])
        uu = np.clip((u0 + s_ * sw).astype(int), u0, u1 - 1)
        vv = np.clip((v0 + t_ * sh).astype(int), v0, v1 - 1)
        rgba = ta[vv, uu]
        ok = inside & (rgba[..., 3] > 0) & (z < zb[by0:by1, bx0:bx1])
        sub_z = zb[by0:by1, bx0:bx1]
        sub_c = col[by0:by1, bx0:bx1]
        sub_z[ok] = z[ok]
        sub_c[ok] = rgba[ok]
    return Image.fromarray(col, "RGBA")


def background(seed=5):
    """심해 신전 배경: 깊이별 층(먼 신전 실루엣 → 룬 원·빛줄기 → 산호·해저 → 해파리·물고기·거품) + 안개"""
    import numpy as np
    r = random.Random(seed)
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
    t = yy / H
    d = np.hypot((xx - W / 2) / W, (yy - H * 0.42) / H)
    glow = np.clip(0.55 - d, 0, 1)
    base = np.stack([6 + 22 * (1 - t) + 40 * glow, 20 + 64 * (1 - t) + 80 * glow, 44 + 84 * (1 - t) + 90 * glow], axis=-1)
    # 위에서 일렁이는 빛 무늬(caustics)
    cau = np.sin(xx * 0.021 + np.sin(yy * 0.013) * 2.2) + np.sin(yy * 0.017 - xx * 0.009 + np.sin(xx * 0.011) * 2.0) + np.sin((xx + yy) * 0.012)
    cau = np.clip(cau - 1.3, 0, 1.2) * np.clip(1 - t * 1.5, 0, 1) * 55
    base += cau[..., None] * np.array([0.55, 0.85, 1.0])
    bg = Image.fromarray(np.clip(base, 0, 255).astype(np.uint8), "RGB").convert("RGBA")

    def layer():
        return Image.new("RGBA", (W, H), (0, 0, 0, 0))

    def fogmix(c, k):  # 먼 것일수록 배경색에 가깝게
        bgc = (22, 74, 112)
        return tuple(int(c[i] * (1 - k) + bgc[i] * k) for i in range(3))

    def pillar(dr, x, base_y, w, h, col, broken):
        top = base_y - h
        dr.rectangle([x, top, x + w, base_y], fill=col + (255,))
        for yline in range(int(top), int(base_y), 36):  # 기둥 마디
            dr.rectangle([x - 4, yline, x + w + 4, yline + 8], fill=tuple(min(255, c + 12) for c in col) + (255,))
        for k in range(1, 4):  # 세로 홈
            dr.line([(x + w * k / 4, top + 6), (x + w * k / 4, base_y)], fill=tuple(max(0, c - 14) for c in col) + (255,), width=3)
        dr.rectangle([x - 10, base_y - 22, x + w + 10, base_y], fill=tuple(min(255, c + 8) for c in col) + (255,))
        if broken:
            for k in range(5):
                bw = w / 5
                dr.rectangle([x + k * bw, top - r.randint(6, 40), x + (k + 1) * bw, top], fill=col + (255,))
        else:
            dr.rectangle([x - 14, top - 26, x + w + 14, top], fill=tuple(min(255, c + 16) for c in col) + (255,))
            dr.rectangle([x - 22, top - 40, x + w + 22, top - 26], fill=tuple(min(255, c + 8) for c in col) + (255,))

    # 1) 먼 신전: 거대한 기둥 줄과 아치 (깊이 3단계: 흐릿하고 푸른 것부터)
    for depth, (k, blur) in enumerate(((0.78, 5), (0.6, 3), (0.42, 1.6))):
        L = layer()
        dr = ImageDraw.Draw(L)
        n = 6 - depth
        for i in range(n):
            x = int(40 + i * (W - 160) / (n - 1) + r.randint(-30, 30))
            hh = r.randint(560, 820) - depth * 60
            pillar(dr, x, 1180 - depth * 40, 70 + depth * 18, hh, fogmix((38, 78, 108), k), r.random() < 0.4)
        if depth == 0:  # 가장 먼 곳에 아치
            for ax in (210, 590, 970):
                dr.arc([ax - 190, 380, ax + 190, 760], 180, 360, fill=fogmix((46, 90, 120), k) + (255,), width=38)
        L = L.filter(ImageFilter.GaussianBlur(blur))
        L.putalpha(L.split()[3].point(lambda v, dd=depth: int(v * (0.5 + 0.18 * dd))))
        bg.alpha_composite(L)

    # 2) 보스 뒤 룬 원: 파도 무늬 눈금이 있는 큰 청록 원 (은은하게 발광)
    R = layer()
    rd = ImageDraw.Draw(R)
    cx, cy = W // 2, 560
    for rad, wd, al in ((470, 5, 120), (430, 2, 90), (300, 3, 100), (250, 2, 70)):
        rd.ellipse([cx - rad, cy - rad, cx + rad, cy + rad], outline=(110, 230, 255, al), width=wd)
    for k in range(48):
        a = k * math.pi / 24
        r1, r2 = (430, 470) if k % 4 else (410, 490)
        rd.line([(cx + r1 * math.cos(a), cy + r1 * math.sin(a)), (cx + r2 * math.cos(a), cy + r2 * math.sin(a))], fill=(130, 240, 255, 130), width=3)
    for k in range(8):  # 안쪽 살
        a = k * math.pi / 4
        rd.line([(cx + 250 * math.cos(a), cy + 250 * math.sin(a)), (cx + 430 * math.cos(a), cy + 430 * math.sin(a))], fill=(110, 230, 255, 70), width=2)
    bg.alpha_composite(R.filter(ImageFilter.GaussianBlur(10)))
    bg.alpha_composite(R)

    # 3) 빛줄기
    ov = layer()
    od = ImageDraw.Draw(ov)
    for k in range(8):
        x0 = 60 + k * 150 + r.randint(-20, 20)
        od.polygon([(x0, 0), (x0 + 70, 0), (x0 + 300, H), (x0 + 120, H)], fill=(130, 225, 255, 20))
    bg.alpha_composite(ov.filter(ImageFilter.GaussianBlur(7)))

    # 4) 해저: 돌벽돌 바닥 + 산호 + 켈프 (아래쪽 좌우)
    F = layer()
    fd = ImageDraw.Draw(F)
    for x in range(-20, W + 20, 44):
        hgt = 70 + int(30 * math.sin(x * 0.011)) + r.randint(-8, 8)
        fd.rectangle([x, H - hgt, x + 44, H], fill=(16, 36, 58, 255), outline=(30, 62, 88, 255))
    for k in range(10):  # 바닥 돌 조각
        bx = r.randint(0, W - 70)
        fd.rectangle([bx, H - 130 - r.randint(0, 30), bx + r.randint(40, 90), H - 80], fill=(22, 48, 70, 255), outline=(36, 74, 102, 255))

    def coral(dr, x, y, cols, size, depth_n):
        stack = [(x, y, 0.0, size)]
        while stack and depth_n > 0:
            nx = []
            for (px, py, ang, sz) in stack:
                for br in ((-1, 1) if sz > size * 0.45 else (0,)):
                    a2 = ang + br * r.uniform(0.2, 0.6)
                    ln = sz * r.uniform(0.9, 1.4)
                    ex, ey = px + math.sin(a2) * ln, py - math.cos(a2) * ln
                    dr.line([(px, py), (ex, ey)], fill=cols[r.randrange(len(cols))] + (255,), width=max(6, int(sz * 0.5)))
                    dr.rectangle([ex - sz * 0.35, ey - sz * 0.35, ex + sz * 0.35, ey + sz * 0.35], fill=cols[r.randrange(len(cols))] + (255,))
                    nx.append((ex, ey, a2, sz * 0.78))
            stack = nx
            depth_n -= 1

    for cx0, pal in ((90, [(226, 112, 124), (250, 190, 180), (186, 82, 110)]), (1110, [(120, 110, 226), (176, 150, 255), (80, 150, 220)]),
                     (300, [(236, 142, 96), (255, 200, 150)]), (930, [(226, 112, 124), (110, 200, 230)])):
        coral(fd, cx0, H - 70, pal, 34 if cx0 in (90, 1110) else 24, 4)
    for kx in (20, 160, 1060, 1180, 640):  # 켈프
        for j in range(14):
            sway = 16 * math.sin(j * 0.7 + kx)
            fd.rectangle([kx + sway, H - 90 - j * 34, kx + sway + 14, H - 90 - j * 34 + 40], fill=(34, 112, 84, 255))
    bg.alpha_composite(F.filter(ImageFilter.GaussianBlur(1.2)))

    # 5) 해파리와 물고기 (멀리, 은은하게 발광)
    J = layer()
    jd = ImageDraw.Draw(J)
    for (jx, jy, js) in ((170, 300, 0.9), (1050, 220, 1.2), (980, 560, 0.7), (110, 700, 0.6), (240, 120, 0.5)):
        bw, bh = 90 * js, 60 * js
        jd.pieslice([jx - bw, jy - bh, jx + bw, jy + bh], 180, 360, fill=(120, 200, 255, 120), outline=(190, 240, 255, 170))
        for k in range(7):
            tx = jx - bw + k * (2 * bw / 6)
            pts = [(tx, jy)] + [(tx + 10 * js * math.sin(i * 0.9 + k), jy + i * 16 * js) for i in range(1, 8)]
            jd.line(pts, fill=(150, 225, 255, 140), width=max(2, int(4 * js)))
    for k in range(18):  # 먼 물고기 떼
        fx0, fy0 = 300 + (k % 6) * 38 + r.randint(-8, 8), 850 + (k // 6) * 30 + r.randint(-6, 6)
        jd.polygon([(fx0, fy0), (fx0 + 20, fy0 - 6), (fx0 + 20, fy0 + 6)], fill=(28, 70, 100, 200))
        jd.polygon([(fx0 + 20, fy0), (fx0 + 28, fy0 - 6), (fx0 + 28, fy0 + 6)], fill=(28, 70, 100, 200))
    bg.alpha_composite(J.filter(ImageFilter.GaussianBlur(1.6)))

    # 6) 거품·플랑크톤
    P = layer()
    pd_ = ImageDraw.Draw(P)
    for k in range(110):
        bx, by, br = r.randrange(W), r.randrange(H), r.choice((3, 5, 8, 12, 18))
        pd_.ellipse([bx, by, bx + br, by + br], outline=(190, 240, 255, 150), width=2)
    for k in range(160):
        bx, by = r.randrange(W), r.randrange(H)
        pd_.ellipse([bx, by, bx + 3, by + 3], fill=(170, 255, 245, 190))
    bg.alpha_composite(P)

    # 7) 아래쪽 안개와 가장자리 어둡게
    arr = np.array(bg).astype(np.float32)
    fog = np.clip((t - 0.72) / 0.28, 0, 1) ** 1.6 * 0.55
    arr[..., :3] = arr[..., :3] * (1 - fog[..., None]) + np.array([10, 40, 70]) * fog[..., None]
    vig = np.clip(np.hypot((xx - W / 2) / (W * 0.62), (yy - H / 2) / (H * 0.62)), 0, 1.4) ** 2.4
    arr[..., :3] *= (1 - 0.5 * np.clip(vig, 0, 1))[..., None]
    return Image.fromarray(np.clip(arr, 0, 255).astype(np.uint8), "RGBA")


def compose(yaw, pitch, out):
    fig = render(yaw, pitch, (980, 1180), offset=(0, 20))
    al = fig.split()[3].filter(ImageFilter.GaussianBlur(46)).point(lambda v: int(v * 0.75))
    aura = Image.new("RGBA", fig.size, (110, 220, 255, 0))
    aura.putalpha(al)
    bg = background()
    bg.alpha_composite(aura)
    bg.alpha_composite(fig)
    bg.convert("RGB").save(out)
    print(out)


if __name__ == "__main__":
    compose(-20, 12, HERE / "boss_art" / "nargas_card_v2.png")
    compose(0, 6, HERE / "boss_art" / "nargas_card_v2_front.png")
