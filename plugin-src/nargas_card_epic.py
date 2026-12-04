"""나르가스 보스 카드 그림(웅장한 연출판): 3D 렌더한 모델을 외곽선·림라이트·번짐으로 그림처럼 다듬고,
원근이 깊은 가라앉은 신전(거대한 기둥 복도, 룬 후광, 폭풍 구름과 번개, 빛줄기, 떠다니는 잔해, 소용돌이)을 뒤에 깐다.
출력: boss_art/nargas_card_v2.png (3/4 시점)
"""
import math
import random
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageChops, ImageDraw, ImageFilter

import nargas_card3d as c3

HERE = Path(__file__).parent
W, H = 1200, 1300
R = random.Random(7)
VP = (600, 610)  # 소실점


def noise(scale, seed):
    """부드러운 구름 무늬: 거친 난수를 키워 흐리게"""
    rng = np.random.default_rng(seed)
    n = rng.random((H // scale + 2, W // scale + 2)).astype(np.float32)
    img = Image.fromarray((n * 255).astype(np.uint8)).resize((W, H), Image.BICUBIC).filter(ImageFilter.GaussianBlur(scale * 0.5))
    return np.asarray(img).astype(np.float32) / 255


def layer():
    return Image.new("RGBA", (W, H), (0, 0, 0, 0))


def screen(base, over, k=1.0):
    a = np.asarray(base.convert("RGB")).astype(np.float32) / 255
    oa = np.asarray(over.convert("RGBA")).astype(np.float32) / 255
    b = oa[..., :3] * oa[..., 3:4] * k  # 투명한 곳은 더하지 않는다
    return Image.fromarray(np.clip((1 - (1 - a) * (1 - b)) * 255, 0, 255).astype(np.uint8)).convert("RGBA")


def glowline(pts, color, width, blur=8):
    L = layer()
    d = ImageDraw.Draw(L)
    d.line(pts, fill=color + (255,), width=width, joint="curve")
    g = L.filter(ImageFilter.GaussianBlur(blur))
    return L, g


def bolt(x0, y0, x1, y1, seg=14, jit=38, seed=0):
    r = random.Random(seed)
    pts = [(x0, y0)]
    for i in range(1, seg):
        t = i / seg
        pts.append((x0 + (x1 - x0) * t + r.uniform(-jit, jit) * (1 - abs(t - 0.5)), y0 + (y1 - y0) * t))
    pts.append((x1, y1))
    return pts


def background():
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
    t = yy / H
    # 1) 하늘~심연 그라데이션 + 중앙 후광
    top = np.array([8, 10, 44], np.float32)
    mid = np.array([10, 56, 112], np.float32)
    bot = np.array([4, 22, 52], np.float32)
    k = np.clip(t * 2, 0, 1)[..., None]
    k2 = np.clip(t * 2 - 1, 0, 1)[..., None]
    base = top * (1 - k) + mid * k
    base = base * (1 - k2) + bot * k2
    halo = np.clip(1 - np.hypot((xx - 600) / 560, (yy - 430) / 520), 0, 1) ** 1.5
    base += halo[..., None] * np.array([110, 200, 235], np.float32)
    bg = Image.fromarray(np.clip(base, 0, 255).astype(np.uint8)).convert("RGBA")

    # 2) 폭풍 구름 (위쪽): 어두운 덩어리 + 가장자리 푸른 빛
    cl = noise(90, 1) * 0.6 + noise(40, 2) * 0.4
    cmask = np.clip((cl - 0.32) * 4.2, 0, 1) * np.clip(1 - t * 2.4, 0, 1)
    cloud = np.zeros((H, W, 4), np.float32)
    cloud[..., :3] = np.array([6, 10, 34], np.float32)
    cloud[..., 3] = cmask * 235
    rim = np.clip((cl - 0.32) * 4.2, 0, 1) * np.clip(1 - (cl - 0.32) * 4.2 * 1.0, 0, 1)
    cloud[..., :3] += (rim * np.clip(1 - t * 2.4, 0, 1))[..., None] * np.array([90, 170, 255], np.float32)
    bg.alpha_composite(Image.fromarray(np.clip(cloud, 0, 255).astype(np.uint8), "RGBA"))

    # 3) 번개: 구름에서 후광 쪽으로 (두 줄기 + 가지)
    for (x0, y0, x1, y1, sd) in ((190, 0, 330, 520, 1), (1010, 0, 880, 560, 2), (80, 40, 150, 360, 3)):
        pts = bolt(x0, y0, x1, y1, seed=sd)
        core, glow = glowline(pts, (235, 245, 255), 5, 10)
        bg.alpha_composite(glow)
        bg.alpha_composite(glow)
        bg.alpha_composite(core)
        mid_i = len(pts) // 2
        br = bolt(pts[mid_i][0], pts[mid_i][1], pts[mid_i][0] + (120 if sd != 2 else -120), pts[mid_i][1] + 170, seg=8, jit=24, seed=sd + 9)
        c2, g2 = glowline(br, (200, 230, 255), 3, 7)
        bg.alpha_composite(g2)
        bg.alpha_composite(c2)

    # 4) 거대한 룬 후광 (보스 뒤): 겹친 원과 눈금, 삼지창 문양 살
    Rg = layer()
    rd = ImageDraw.Draw(Rg)
    cx, cy = 600, 470
    for rad, wd, al in ((560, 7, 170), (520, 2, 120), (470, 4, 150), (330, 3, 130), (280, 2, 100)):
        rd.ellipse([cx - rad, cy - rad, cx + rad, cy + rad], outline=(140, 235, 255, al), width=wd)
    for i in range(72):
        a = i * math.pi / 36
        r1, r2 = (520, 560) if i % 6 else (500, 585)
        rd.line([(cx + r1 * math.cos(a), cy + r1 * math.sin(a)), (cx + r2 * math.cos(a), cy + r2 * math.sin(a))], fill=(170, 245, 255, 190), width=3)
    for i in range(12):
        a = i * math.pi / 6 + math.pi / 12
        rd.polygon([(cx + 470 * math.cos(a - 0.05), cy + 470 * math.sin(a - 0.05)), (cx + 330 * math.cos(a), cy + 330 * math.sin(a)),
                    (cx + 470 * math.cos(a + 0.05), cy + 470 * math.sin(a + 0.05))], outline=(140, 235, 255, 150))
    bg.alpha_composite(Rg.filter(ImageFilter.GaussianBlur(16)))
    bg.alpha_composite(Rg.filter(ImageFilter.GaussianBlur(3)))
    bg.alpha_composite(Rg)

    # 5) 빛줄기: 후광에서 아래로 퍼지는 부채꼴
    rays = layer()
    rdw = ImageDraw.Draw(rays)
    for i in range(11):
        a = math.radians(70 + i * 4.6 + R.uniform(-1.5, 1.5))
        wdt = R.uniform(30, 70)
        rdw.polygon([(cx - 12, 110), (cx + 12, 110), (cx + math.cos(a) * 1500 + wdt, 110 + math.sin(a) * 1500), (cx + math.cos(a) * 1500 - wdt, 110 + math.sin(a) * 1500)],
                    fill=(150, 235, 255, R.randint(14, 30)))
    bg.alpha_composite(rays.filter(ImageFilter.GaussianBlur(9)))

    # 6) 신전 복도: 원근이 깊은 거대한 기둥 (먼 것부터), 아치 보, 계단
    for i, s in enumerate((0.26, 0.4, 0.58, 0.82, 1.15)):
        L = layer()
        d = ImageDraw.Draw(L)
        fog = 1 - min(1, s * 0.95)                       # 먼 것은 안개에 묻힌다
        col = tuple(int(c0 * (1 - fog * 0.6) + c1 * fog * 0.6) for c0, c1 in zip((10, 26, 52), (34, 88, 132)))
        edge = (120, 225, 255)
        xl, xr = 600 - 600 * s, 600 + 600 * s
        floor_y, top_y = VP[1] + 560 * s, VP[1] - 640 * s
        wcol = 78 * s
        for xc in (xl, xr):
            d.rectangle([xc - wcol, top_y, xc + wcol, floor_y], fill=col + (255,))
            for k in range(1, 4):  # 세로 홈
                d.line([(xc - wcol + 2 * wcol * k / 4, top_y), (xc - wcol + 2 * wcol * k / 4, floor_y)], fill=tuple(max(0, c - 12) for c in col) + (255,), width=max(2, int(5 * s)))
            for yy2 in range(int(top_y), int(floor_y), max(40, int(110 * s))):  # 마디
                d.rectangle([xc - wcol - 8 * s, yy2, xc + wcol + 8 * s, yy2 + 12 * s], fill=tuple(min(255, c + 14) for c in col) + (255,))
            d.rectangle([xc - wcol - 24 * s, top_y - 40 * s, xc + wcol + 24 * s, top_y], fill=tuple(min(255, c + 16) for c in col) + (255,))
            # 안쪽(중앙을 향한) 면에 푸른 림 라이트
            inner = xc + (wcol if xc < 600 else -wcol)
            d.line([(inner, top_y), (inner, floor_y)], fill=edge + (int(255 * (1 - fog * 0.4)),), width=max(3, int(9 * s)))
        # 아치 보 (두 기둥 사이를 잇는 계단식 보)
        d.rectangle([xl - wcol, top_y - 40 * s, xr + wcol, top_y - 8 * s], fill=tuple(min(255, c + 8) for c in col) + (255,))
        d.rectangle([xl + wcol, top_y - 8 * s, xr - wcol, top_y + 30 * s], fill=col + (255,))
        L = L.filter(ImageFilter.GaussianBlur(1.0 + (1 - s) * 2.5))
        a = np.asarray(L).astype(np.float32)
        a[..., 3] *= 0.55 + 0.45 * min(1, s)
        bg.alpha_composite(Image.fromarray(np.clip(a, 0, 255).astype(np.uint8), "RGBA"))
        # 단 사이 안개
        fogL = Image.new("RGBA", (W, H), (30, 95, 140, int(10 + 4 * i)))
        bg.alpha_composite(fogL)

    # 7) 아래: 어두운 심연 바닥과 소용돌이 고리 (보스 꼬리 밑)
    V = layer()
    vd = ImageDraw.Draw(V)
    for k in range(9):
        rx, ry = 120 + k * 52, 26 + k * 11
        vd.ellipse([600 - rx, 1190 - ry, 600 + rx, 1190 + ry], outline=(120, 220, 255, max(30, 190 - k * 18)), width=max(2, 6 - k // 2))
    bg.alpha_composite(V.filter(ImageFilter.GaussianBlur(5)))
    bg.alpha_composite(V)

    # 8) 떠다니는 잔해(돌 블록)와 발광 입자
    D = layer()
    dd = ImageDraw.Draw(D)
    for k in range(26):
        s = R.uniform(0.4, 1.4)
        x, y = R.uniform(30, W - 30), R.uniform(160, 1180)
        w, h = 38 * s, 30 * s
        ang = R.uniform(-0.5, 0.5)
        pts = [(x + math.cos(ang) * dx - math.sin(ang) * dy, y + math.sin(ang) * dx + math.cos(ang) * dy) for dx, dy in ((-w, -h), (w, -h), (w, h), (-w, h))]
        dd.polygon(pts, fill=(18, 44, 76, int(150 * min(1, s))), outline=(110, 215, 245, int(150 * min(1, s))))
    bg.alpha_composite(D.filter(ImageFilter.GaussianBlur(1.4)))
    P = layer()
    pd = ImageDraw.Draw(P)
    for k in range(240):
        x, y, r = R.randrange(W), R.randrange(H), R.choice((2, 3, 3, 4, 5))
        pd.ellipse([x, y, x + r, y + r], fill=(170, 255, 245, R.randint(90, 220)))
    for k in range(60):
        x, y, r = R.randrange(W), R.randrange(H), R.choice((6, 10, 16, 24))
        pd.ellipse([x, y, x + r, y + r], outline=(200, 245, 255, 130), width=2)
    bg.alpha_composite(P.filter(ImageFilter.GaussianBlur(0.6)))

    # 9) 색 보정: 대비를 올리고 가장자리를 어둡게
    a = np.asarray(bg.convert("RGB")).astype(np.float32)
    vig = np.clip(np.hypot((xx - 600) / 760, (yy - 600) / 820), 0, 1.3) ** 2.2
    a *= (1 - 0.55 * np.clip(vig, 0, 1))[..., None]
    a = np.clip((a - 18) * 1.12 + 18, 0, 255)
    return Image.fromarray(a.astype(np.uint8)).convert("RGBA")


def stylize(fig):
    """3D 렌더를 그림처럼: 짙은 외곽선, 림라이트, 발광 번짐, 대비"""
    al = fig.split()[3]
    # 외곽선
    ol = al.filter(ImageFilter.MaxFilter(9)).filter(ImageFilter.GaussianBlur(1.2))
    outline = Image.new("RGBA", fig.size, (4, 10, 30, 0))
    outline.putalpha(ol)
    out = Image.alpha_composite(outline, fig)
    # 림라이트: 오른쪽·위 가장자리를 청백색으로
    a = np.asarray(al.filter(ImageFilter.GaussianBlur(5))).astype(np.float32) / 255
    gy, gx = np.gradient(a)
    light = (-gx * 0.8 + -gy * 0.6)  # 빛은 오른쪽 위에서
    rim = np.clip(light * 14, 0, 1) * np.clip(np.asarray(al).astype(np.float32) / 255, 0, 1)
    o = np.asarray(out).astype(np.float32)
    o[..., 0] += rim * 120
    o[..., 1] += rim * 215
    o[..., 2] += rim * 255
    # 대비·채도
    rgb = o[..., :3]
    lum = rgb.mean(axis=-1, keepdims=True)
    rgb = lum + (rgb - lum) * 1.18
    rgb = (rgb - 110) * 1.14 + 110
    o[..., :3] = np.clip(rgb, 0, 255)
    res = Image.fromarray(np.clip(o, 0, 255).astype(np.uint8), "RGBA")
    # 발광 번짐(bloom): 밝은 청록 부분만
    arr = np.asarray(res).astype(np.float32)
    bright = ((arr[..., 1] > 185) & (arr[..., 2] > 200)).astype(np.float32)
    bm = Image.fromarray((bright * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(14))
    bloom = Image.new("RGBA", fig.size, (110, 235, 255, 0))
    bloom.putalpha(bm.point(lambda v: min(255, int(v * 1.5))))
    bm2 = Image.fromarray((bright * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(40))
    bloom2 = Image.new("RGBA", fig.size, (90, 210, 255, 0))
    bloom2.putalpha(bm2.point(lambda v: min(255, int(v * 1.6))))
    return res, bloom, bloom2


def water_ribbons(front):
    """꼬리를 휘감는 물줄기: 앞쪽/뒤쪽 두 층"""
    L = layer()
    d = ImageDraw.Draw(L)
    for k in range(5):
        ph = k * 1.3
        pts = []
        for i in range(60):
            t = i / 59
            y = 700 + t * 520
            x = 640 + math.sin(t * 7 + ph) * (110 + 70 * t) + math.sin(t * 2.2) * 80
            pts.append((x, y))
        # 앞/뒤 구분: 사인 부호
        seg = []
        for i in range(len(pts) - 1):
            on_front = math.cos((i / 59) * 7 + ph) > 0
            if on_front == front:
                d.line([pts[i], pts[i + 1]], fill=(170, 240, 255, 200), width=int(8 + 10 * (i / 59)))
                d.line([pts[i], pts[i + 1]], fill=(240, 255, 255, 230), width=3)
    g = L.filter(ImageFilter.GaussianBlur(7))
    out = layer()
    out.alpha_composite(g)
    out.alpha_composite(L)
    return out


def compose(yaw, pitch, out):
    bg = background()
    fig = c3.render(yaw, pitch, (880, 1090), offset=(0, 90))
    res, bloom, bloom2 = stylize(fig)
    # 보스 뒤 후광(실루엣 번짐)
    sil = fig.split()[3].filter(ImageFilter.GaussianBlur(60)).point(lambda v: int(v * 0.9))
    aura = Image.new("RGBA", fig.size, (90, 210, 255, 0))
    aura.putalpha(sil)
    bg.alpha_composite(aura)
    bg.alpha_composite(water_ribbons(False))
    bg.alpha_composite(res)
    bg.alpha_composite(water_ribbons(True))
    bg = screen(bg, bloom2, 0.55)
    bg = screen(bg, bloom, 0.7)
    # 보스 주위 번개 호
    arcs = layer()
    ad = ImageDraw.Draw(arcs)
    for sd, (x0, y0, x1, y1) in enumerate(((250, 640, 120, 880), (980, 560, 1100, 820), (300, 330, 170, 200))):
        pts = bolt(x0, y0, x1, y1, seg=9, jit=26, seed=40 + sd)
        ad.line(pts, fill=(225, 245, 255, 235), width=4)
    bg.alpha_composite(arcs.filter(ImageFilter.GaussianBlur(7)))
    bg.alpha_composite(arcs)
    # 필름 결(그레인)과 마무리 선명도
    a = np.asarray(bg.convert("RGB")).astype(np.float32)
    a += np.random.default_rng(3).normal(0, 3.2, a.shape[:2])[..., None]
    img = Image.fromarray(np.clip(a, 0, 255).astype(np.uint8))
    img = img.filter(ImageFilter.UnsharpMask(radius=2, percent=70, threshold=2))
    img.save(out)
    print(out)


if __name__ == "__main__":
    compose(-20, 12, HERE / "boss_art" / "nargas_card_v2.png")
