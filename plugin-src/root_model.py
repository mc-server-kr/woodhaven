"""고목의 수호자 3D 모델 (직육면체). frost_model.py 와 같은 뼈대(legl legr torso head arml armr glow)를 쓴다.
시안: 이끼 낀 거대한 나무 거인. 나무껍질 몸, 이끼·덩굴·버섯이 덮인 어깨, 가지뿔과 이파리 왕관,
허리의 돌 띠와 나무 룬 판, 주황빛 눈과 가슴 핵, 갈고리처럼 늘어진 큰 손, 뿌리 같은 발.
python root_model.py 로 미리보기를 root_model_preview.png 에 저장한다.
"""
import random
import sys
from pathlib import Path

from PIL import Image, ImageDraw

from frost_model import T, box, build_files, mirror, render, resolve_zfight, shift_x, squash_x, stone_tex


def bark_tex(base=(110, 72, 42), seed=21):
    rnd = random.Random(seed)
    img = Image.new("RGBA", (T, T))
    d = ImageDraw.Draw(img)
    for x in range(T):
        col_v = rnd.randint(-14, 14)
        for y in range(T):
            v = col_v + rnd.randint(-6, 6)
            img.putpixel((x, y), tuple(max(0, min(255, base[i] + v)) for i in range(3)) + (255,))
    for _ in range(10):  # 세로로 갈라진 껍질 줄무늬
        x, y0 = rnd.randrange(T), rnd.randrange(T)
        for y in range(y0, min(T, y0 + rnd.randint(5, 12))):
            img.putpixel((x, y), (58, 36, 22, 255))
    for y in (7, 15, 23, 31):  # 껍질 마디
        d.line([(0, y), (T - 1, y)], fill=(70, 44, 26, 255))
    return img


def moss_tex(base=(96, 130, 44), seed=23):
    rnd = random.Random(seed)
    img = Image.new("RGBA", (T, T))
    for y in range(T):
        for x in range(T):
            v = rnd.randint(-16, 16)
            img.putpixel((x, y), tuple(max(0, min(255, base[i] + v)) for i in range(3)) + (255,))
    for _ in range(40):
        img.putpixel((rnd.randrange(T), rnd.randrange(T)), (150, 190, 70, 255))
    return img


def glow_tex(base, seed):
    rnd = random.Random(seed)
    img = Image.new("RGBA", (T, T))
    for y in range(T):
        for x in range(T):
            v = rnd.randint(-14, 14)
            img.putpixel((x, y), tuple(max(0, min(255, c + v)) for c in base) + (255,))
    for _ in range(26):
        img.putpixel((rnd.randrange(T), rnd.randrange(T)), (255, 250, 200, 255))
    return img


def ring_tex():
    """나이테: 가슴 핵 테두리"""
    img = Image.new("RGBA", (T, T))
    for y in range(T):
        for x in range(T):
            d = ((x - 15.5) ** 2 + (y - 15.5) ** 2) ** 0.5
            col = [(240, 196, 92), (190, 130, 60), (150, 98, 50), (200, 140, 70), (120, 78, 40)][int(d // 3.4) % 5]
            img.putpixel((x, y), col + (255,))
    return img


def treerune_tex():
    """이끼 낀 돌 위의 나무 문양 판"""
    img = stone_tex().convert("RGBA")
    pix = img.load()
    for y in range(T):
        for x in range(T):
            r, g, b, a = pix[x, y]
            pix[x, y] = (int(r * 0.9), min(255, int(g * 1.06)), int(b * 0.85), 255)
    d = ImageDraw.Draw(img)
    c = (216, 226, 200, 255)
    d.line([(16, 27), (16, 12)], fill=c, width=2)      # 줄기
    d.line([(16, 17), (9, 9)], fill=c, width=2)         # 가지
    d.line([(16, 15), (23, 8)], fill=c, width=2)
    d.line([(16, 11), (16, 5)], fill=c, width=2)
    d.line([(9, 28), (23, 28)], fill=c, width=2)        # 뿌리
    return img


def mush_tex():
    img = Image.new("RGBA", (T, T), (196, 72, 52, 255))
    rnd = random.Random(31)
    for _ in range(9):
        x, y = rnd.randrange(T - 3), rnd.randrange(T - 3)
        ImageDraw.Draw(img).rectangle([x, y, x + 2, y + 2], fill=(246, 236, 220, 255))
    return img


def stem_tex():
    img = Image.new("RGBA", (T, T), (232, 220, 190, 255))
    return img


TEXTURES = {
    "bark": bark_tex(), "bark2": bark_tex((84, 54, 32), 25), "moss": moss_tex(), "leaf": moss_tex((64, 140, 52), 27),
    "vine": moss_tex((46, 96, 36), 29), "stone": stone_tex(), "plate": treerune_tex(), "ring": ring_tex(),
    "glowo": glow_tex((255, 176, 56), 33), "glowg": glow_tex((176, 240, 70), 35), "cap": mush_tex(), "stem": stem_tex(),
}

# 다리: 뿌리 같은 발 + 굵은 나무 기둥 (왼쪽, 오른쪽은 거울)
leg = [
    box((-0.5, -16, 1.5), (8.5, -11, 13.5), "bark2"),
    box((-1, -16, 0), (1.6, -12.6, 2.4), "bark"), box((1.9, -16, -0.6), (4.5, -12.6, 2), "bark"), box((4.8, -16, 0), (7.6, -12.6, 2.4), "bark"),
    box((-1.6, -16, 4), (0.2, -12, 7), "bark"), box((-1.6, -16, 8), (0.2, -12.6, 11), "bark"),
    box((0, -11, 2.5), (8, -3, 12.5), "bark"), box((-0.2, -3, 2.3), (8.2, -1, 12.7), "moss"),
    box((0.8, -1, 3), (7.2, 4, 12), "bark2"), box((0.4, -11.6, 2.1), (7.6, -10, 12.9), "moss"),
    box((6.5, -8, 1.8), (7.5, -3, 3.4), "vine"),
]

torso = [
    box((2.5, 3, 3.5), (13.5, 6, 12.5), "bark2"),
    box((0.5, 5, 2.4), (15.5, 8.2, 13.6), "stone"),                          # 허리 돌 띠
    box((6, 4.4, 1.8), (10, 8.6, 2.4), "plate", north="plate"),              # 띠 가운데 문양 판
    box((2, 5.2, 1.9), (4.2, 8, 2.5), "plate", north="plate"), box((11.8, 5.2, 1.9), (14, 8, 2.5), "plate", north="plate"),
    box((6.4, -4, 2.5), (9.6, 4.4, 3.3), "plate", north="plate"),            # 늘어진 돌판
    box((3.2, -2, 2.6), (5.6, 4.4, 3.4), "plate", north="plate"), box((10.4, -2, 2.6), (12.8, 4.4, 3.4), "plate", north="plate"),
    box((1.5, -2, 2.7), (2.8, 5, 3.1), "vine"), box((13.2, -4, 2.7), (14.5, 5, 3.1), "vine"),
    box((3.6, 0, 3.4), (4.4, 5, 3.9), "vine"), box((7.4, 0, 3.4), (8.2, 4, 3.9), "vine"), box((11.6, -1, 3.4), (12.4, 5, 3.9), "vine"),
    box((0, 8.2, 2), (16, 21, 14), "bark"),                                  # 가슴
    box((-0.8, 8.2, 1.5), (1.4, 20, 14.5), "bark2"), box((14.6, 8.2, 1.5), (16.8, 20, 14.5), "bark2"),
    box((1.5, 12, 1.5), (4.5, 19, 2.2), "bark2"), box((11.5, 10, 1.5), (14.5, 17, 2.2), "bark2"),
    box((1, 17.5, 1.6), (15, 21.5, 14.4), "bark2"),
    box((3, 21.5, 3.5), (13, 23.5, 12.5), "moss"),
    box((4.8, 9.6, 1.6), (11.2, 16.4, 2.2), "ring"),                         # 핵 테두리 (핵은 glow 부위)
]
shoulder = [
    box((-6.2, 15, 1), (1.5, 22, 15), "bark2"),
    box((-7, 22, 0.4), (2, 24.2, 15.6), "moss"),                             # 두툼한 이끼
    box((-7.4, 24.2, 2), (-2.4, 27.4, 9), "leaf"), box((-4.4, 24.2, 6), (0.6, 28.6, 13), "leaf"),
    box((-8, 20, 8), (-4, 24, 13), "moss"),
    box((-6, 24.2, 11), (-5.2, 25.6, 11.8), "stem"), box((-6.6, 25.6, 10.4), (-4.6, 26.8, 12.4), "cap"),     # 버섯
    box((-3.4, 24.2, 3.6), (-2.6, 25.4, 4.4), "stem"), box((-4, 25.4, 3), (-2, 26.6, 5), "cap"),
    box((-6, 11, 1.2), (-5.2, 15, 1.8), "vine"), box((-3.6, 9, 1.2), (-2.8, 15, 1.8), "vine"), box((-1.2, 12, 1.2), (-0.4, 15, 1.8), "vine"),
    box((-7.2, 13, 5), (-6.6, 20, 5.6), "vine"), box((-7.2, 14, 10), (-6.6, 20, 10.6), "vine"),
]
torso += shoulder + mirror(shoulder)

head = [
    box((4.2, 22, 4.2), (11.8, 28, 11.8), "bark"),                           # 얼굴
    box((3.6, 27.5, 3.6), (12.4, 29, 12.4), "bark2"),
    box((3.2, 22.5, 6), (4.2, 27, 10), "bark2"), box((11.8, 22.5, 6), (12.8, 27, 10), "bark2"),
    box((4.8, 19.6, 3.6), (11.2, 22.2, 5.4), "moss"),                        # 이끼 수염
    box((5.4, 16.6, 3.8), (10.6, 19.8, 5), "vine"), box((6.4, 13.4, 3.9), (9.6, 16.8, 4.8), "moss"), box((7.2, 11, 4), (8.8, 13.8, 4.6), "vine"),
    box((4.4, 20, 4.4), (5.2, 24, 5.2), "vine"), box((10.8, 20, 4.4), (11.6, 24, 5.2), "vine"),
    box((4.4, 29, 4.4), (6, 31.2, 6), "bark"), box((10, 29, 4.4), (11.6, 31.2, 6), "bark"),           # 가지뿔
    box((3.4, 30.4, 3.6), (4.8, 31.8, 5), "bark2"), box((11.2, 30.4, 3.6), (12.6, 31.8, 5), "bark2"),
    box((6.6, 29.4, 5), (9.4, 31.4, 8), "bark2"),
    box((7.4, 29.4, 6.5), (14.2, 31.8, 13), "leaf"),                         # 이파리 왕관(한쪽으로 기울어짐)
    box((1.6, 29.4, 6.5), (6.4, 31.4, 11.5), "leaf"),
]

arm = [
    box((-5.6, 6, 4.4), (0, 15, 11.6), "bark"),
    box((-6.3, 3.6, 3.9), (0.8, 8, 12.1), "moss"),
    box((-6.1, -6, 4.1), (0.6, 3.6, 11.9), "bark2"),
    box((-6.4, -8, 3.8), (0.9, -6, 12.2), "moss"),
    box((-6.6, -11, 3.6), (1.2, -8, 12.4), "bark"),                          # 손바닥
    box((-6.6, -16, 3.6), (-5, -11, 5.2), "bark2"), box((-4.4, -16, 3.6), (-2.8, -11, 5.2), "bark2"),
    box((-2.2, -16, 3.6), (-0.6, -11, 5.2), "bark2"), box((-0.2, -15, 3.6), (1.2, -11, 5.2), "bark2"),
    box((-6.2, -15, 9.4), (-4.8, -11, 11), "bark2"), box((-3.6, -16, 9.4), (-2.2, -11, 11), "bark2"), box((-1, -15, 9.4), (0.4, -11, 11), "bark2"),
    box((-5.9, -3, 3.9), (-5.4, 3, 4.2), "glowg"),                           # 팔의 초록 빛 줄기
]

glow = [
    box((5.4, 24.4, 4.0), (6.9, 25.8, 4.4), "glowo"), box((9.1, 24.4, 4.0), (10.6, 25.8, 4.4), "glowo"),
    box((6, 10.8, 1.3), (10, 15.2, 1.7), "glowo"),
    box((3.0, 9, 1.4), (3.6, 15, 1.7), "glowg"), box((12.4, 11, 1.4), (13, 17, 1.7), "glowg"),
]

leg = squash_x(leg)
arm = shift_x(arm, -2)
PARTS = {"legl": leg, "legr": mirror(leg), "torso": torso, "head": head, "arml": arm, "armr": mirror(arm), "glow": glow}
ZFIGHT_FIXED = resolve_zfight(PARTS)


def files(ns="woodhaven"):
    return build_files("root", PARTS, TEXTURES, ns)


if __name__ == "__main__":
    out = Path(sys.argv[1] if len(sys.argv) > 1 else "root_model_preview.png")
    render(out, PARTS, TEXTURES)
    print("z-fight fixed", ZFIGHT_FIXED, "saved", out, {k: len(v) for k, v in PARTS.items()})
