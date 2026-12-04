"""테라크 3페이즈 패턴용 연출 모델 5종 (Codex FX 27종에 없던 것) → models/terrak_fx_plus/<이름>/ (<이름>.bbmodel, .json, .png) + preview.png
naga_items.py 의 틀(Item: 큐브·재료 타일 아틀라스 256x256, Blockbench 내보내기)을 쓰고, 텍스처 경로만 woodhaven:item/terrak_fx/plus_<이름> 로 바꾼다.
좌표: 16픽셀 = 1칸(배율 1), 바닥 가운데 (8, 0, 8). 아이템 디스플레이는 모델 앞(-z)이 바라보는 쪽을 향한다.
  quicksand_pit : 유사 구덩이 소용돌이 (지름 44px, 나선 팔·가운데 검은 구멍). 코드에서 배율 2.2 → 반지름 약 3칸, 돌린다
  sun_beam      : 태양 광선 한 칸 길이 (z 0~16, 가운데 기준이라 방향과 상관없다). 코드에서 빛줄기 한가운데에 놓고 z 배율 = 길이(칸)
  prison_shell  : 바위 감옥 껍데기에 겹치는 호박빛 균열·모서리 돌 (24px 정육면체 틀). 코드에서 배율 2.1 → 3x3x3 칸 둘레
  sandling      : 모래 하수인 (모래 몸·사암 가면·호박 핵, 키 30px). 보이지 않는 허스크를 따라다닌다
  statue_eyes   : 수호상 눈 한 쌍 (호박빛 아몬드 눈 + 빛살)
"""
import json
import math
import random
from pathlib import Path

from PIL import Image, ImageDraw

import naga_items as ni
from naga_items import Item

HERE = Path(__file__).parent
OUT = HERE / "models" / "terrak_fx_plus"
rnd = random.Random(5)

SAND = (226, 196, 132)
SAND_D = (176, 140, 84)
SANDSTONE = (214, 186, 128)
DARK = (44, 32, 24)
AMBER = (255, 178, 58)
HOT = (255, 230, 140)
STONE = (120, 100, 80)

MODELS = []

# ---------------------------------------------------------------- 1) 유사 구덩이 소용돌이
it = Item("quicksand_pit", "유사 구덩이")
it.mat("sand", SAND, "grain")
it.mat("sand_d", SAND_D, "grain")
it.mat("hole", DARK, "stone")
it.mat("rim", (200, 170, 110), "stone")
R = 22
for ring in range(0, R, 2):  # 바닥 판: 바깥일수록 밝고, 가운데로 갈수록 가라앉는다
    for k in range(max(6, ring * 3)):
        a = k * 2 * math.pi / max(6, ring * 3)
        x, z = 8 + math.cos(a) * ring, 8 + math.sin(a) * ring
        y = 0 if ring > 8 else -0.0
        mat = "hole" if ring < 3 else "sand_d" if ring < 9 else "sand"
        it.cube("floor", f"f{ring}_{k}", [x - 1.1, 0, z - 1.1], [x + 1.1, 0.4 + (0.2 if ring > 14 else 0), z + 1.1], mat)
for arm in range(4):  # 나선 팔 (볼록한 모래 줄기)
    for t in range(26):
        ang = arm * math.pi / 2 + t * 0.22
        r = 3 + t * 0.72
        x, z = 8 + math.cos(ang) * r, 8 + math.sin(ang) * r
        h = 0.6 + 0.9 * math.sin(t / 26 * math.pi)
        it.cube("arms", f"a{arm}_{t}", [x - 0.9, 0.3, z - 0.9], [x + 0.9, 0.3 + h, z + 0.9], "rim" if t % 5 == 0 else "sand_d")
for k in range(16):  # 가장자리 둔덕
    a = k * math.pi / 8
    x, z = 8 + math.cos(a) * 21, 8 + math.sin(a) * 21
    it.cube("lip", f"l{k}", [x - 1.4, 0, z - 1.4], [x + 1.4, 1.2, z + 1.4], "sand")
MODELS.append((it, "스핀하는 소용돌이"))

# ---------------------------------------------------------------- 2) 태양 광선 (한 칸)
it = Item("sun_beam", "태양 광선")
it.mat("core", (255, 250, 220), "glow", True)
it.mat("glow", HOT, "glow", True)
it.mat("outer", AMBER, "glow", True)
it.cube("beam", "core", [6, 2, 0], [10, 6, 16], "core")
it.cube("beam", "glow_x", [5, 2.5, 0], [11, 5.5, 16], "glow")
it.cube("beam", "glow_y", [6.5, 1, 0], [9.5, 7, 16], "glow")
for k in range(4):  # 바깥 빛살 (짧은 고리 조각)
    z0 = k * 4
    it.cube("rays", f"r{k}a", [3.6, 3.6, z0], [12.4, 4.4, z0 + 1.2], "outer")
    it.cube("rays", f"r{k}b", [7.6, -0.4, z0 + 2], [8.4, 8.4, z0 + 3.2], "outer")
MODELS.append((it, "z 배율로 길이"))

# ---------------------------------------------------------------- 3) 바위 감옥 균열 틀
it = Item("prison_shell", "바위 감옥 균열")
it.mat("stone", SANDSTONE, "stone")
it.mat("stone_d", STONE, "stone")
it.mat("crack", AMBER, "glow", True)
it.mat("hot", HOT, "glow", True)
A, B = -4.0, 20.0  # 24px 정육면체
for cx in (A, B):
    for cz in (A, B):  # 모서리 기둥 돌
        x0, z0 = (cx - 0.6, cz - 0.6) if cx == A else (cx - 1.8, cz - 1.8)
        x0 = cx - 1.2 if cx == B else cx - 0.6
        z0 = cz - 1.2 if cz == B else cz - 0.6
        it.cube("corner", f"c{cx}{cz}", [x0, 0, z0], [x0 + 1.8, 24, z0 + 1.8], "stone_d")
for y in (0, 23):  # 위아래 테
    it.cube("band", f"bx{y}a", [A, y, A - 0.4], [B, y + 1, A + 0.4], "stone")
    it.cube("band", f"bx{y}b", [A, y, B - 0.4], [B, y + 1, B + 0.4], "stone")
    it.cube("band", f"bz{y}a", [A - 0.4, y, A], [A + 0.4, y + 1, B], "stone")
    it.cube("band", f"bz{y}b", [B - 0.4, y, A], [B + 0.4, y + 1, B], "stone")


def crack(face, pts, tag):
    """face: 'n','s','e','w' 바깥 면에 지그재그 균열 (얇은 발광 큐브)"""
    for i in range(len(pts) - 1):
        (u0, v0), (u1, v1) = pts[i], pts[i + 1]
        for t in range(4):
            u, v = u0 + (u1 - u0) * t / 4, v0 + (v1 - v0) * t / 4
            if face == "n":
                a, b = [u - 0.35, v - 0.5, A - 0.55], [u + 0.35, v + 0.5, A - 0.3]
            elif face == "s":
                a, b = [u - 0.35, v - 0.5, B + 0.3], [u + 0.35, v + 0.5, B + 0.55]
            elif face == "w":
                a, b = [A - 0.55, v - 0.5, u - 0.35], [A - 0.3, v + 0.5, u + 0.35]
            else:
                a, b = [B + 0.3, v - 0.5, u - 0.35], [B + 0.55, v + 0.5, u + 0.35]
            it.cube("crack", f"{tag}{i}_{t}", a, b, "hot" if t == 0 else "crack")


for fi, face in enumerate("nsew"):
    pts = [(A + 3 + rnd.random() * 4, 22), (8 + rnd.random() * 4 - 2, 15), (A + 6 + rnd.random() * 8, 9), (8 + rnd.random() * 6, 2)]
    crack(face, pts, f"k{fi}")
    pts2 = [(B - 3, 20), (B - 7, 13), (B - 4, 6)]
    crack(face, pts2, f"j{fi}")
MODELS.append((it, "배율 2.1"))

# ---------------------------------------------------------------- 4) 모래 하수인
it = Item("sandling", "모래 정령")
it.mat("sand", SAND, "grain")
it.mat("sand_d", SAND_D, "grain")
it.mat("mask", SANDSTONE, "stone")
it.mat("mask_d", (150, 116, 70), "stone")
it.mat("eye", AMBER, "glow", True)
it.mat("core", HOT, "glow", True)
for i in range(8):  # 다리 대신 모래 회오리 (아래로 갈수록 가늘다)
    r = 1.2 + i * 0.45
    y = i * 1.4
    a = i * 0.7
    ox, oz = math.cos(a) * 0.6, math.sin(a) * 0.6
    it.cube("swirl", f"s{i}", [8 - r + ox, y, 8 - r + oz], [8 + r + ox, y + 1.5, 8 + r + oz], "sand_d" if i % 2 else "sand")
it.cube("body", "torso", [4.5, 11, 5.5], [11.5, 20, 10.5], "sand")
it.cube("body", "chest", [5, 15, 5.0], [11, 19.5, 5.6], "sand_d")
it.cube("body", "core", [7, 15.5, 4.5], [9, 17.5, 5.1], "core")
for k in range(6):  # 몸에 붙은 모래 덩이
    x, y, z = 4.5 + rnd.random() * 7, 11 + rnd.random() * 8, rnd.choice((5.2, 10.3))
    it.cube("body", f"lump{k}", [x - 0.7, y - 0.7, z - 0.5], [x + 0.7, y + 0.7, z + 0.5], "sand_d")
for s, x0 in ((-1, 1.5), (1, 11.5)):  # 팔: 모래 덩어리 세 마디
    for j in range(3):
        y = 18.5 - j * 3.2
        w = 1.6 - j * 0.15
        it.cube("arm", f"arm{s}{j}", [x0 + (0 if s < 0 else 0) , y - 2.6, 7 - w], [x0 + 3, y, 7 + w + 0.4], "sand" if j % 2 == 0 else "sand_d")
it.cube("arm", "fistl", [1.0, 9.0, 6.0], [4.0, 11.5, 9.0], "mask_d")
it.cube("arm", "fistr", [12.0, 9.0, 6.0], [15.0, 11.5, 9.0], "mask_d")
it.cube("head", "head", [5, 20, 5.5], [11, 26, 10.5], "sand")
it.cube("head", "mask", [4.5, 20.5, 5.0], [11.5, 26.5, 5.6], "mask")
it.cube("head", "mask_top", [4.0, 26.5, 4.8], [12.0, 28.0, 7.0], "mask_d")
it.cube("head", "crest", [7.2, 28.0, 5.2], [8.8, 30.5, 6.6], "mask")
it.cube("head", "eye_l", [5.6, 23.0, 4.8], [7.4, 24.0, 5.1], "eye")
it.cube("head", "eye_r", [8.6, 23.0, 4.8], [10.4, 24.0, 5.1], "eye")
it.cube("head", "mouth", [6.6, 21.2, 4.8], [9.4, 21.7, 5.1], "mask_d")
MODELS.append((it, "키 약 1.9칸"))

# ---------------------------------------------------------------- 5) 수호상 눈 한 쌍
it = Item("statue_eyes", "수호상 눈")
it.mat("eye", AMBER, "glow", True)
it.mat("hot", HOT, "glow", True)
it.mat("ray", (255, 200, 90), "glow", True)
for s in (-1, 1):
    cx = 8 + s * 4.5
    for k, (w, h) in enumerate([(3.6, 0.6), (3.0, 1.2), (2.0, 1.8)]):  # 아몬드 모양
        it.cube("eye", f"e{s}{k}", [cx - w, 4 - h / 2 - 0.6 * k + 0.6, 7.4], [cx + w, 4 + h / 2 + 0.6 * k - 0.6 + 0.6, 8.0], "eye" if k < 2 else "hot")
    it.cube("eye", f"pupil{s}", [cx - 0.7, 3.5, 7.2], [cx + 0.7, 4.9, 7.5], "hot")
    for k in range(6):  # 빛살
        a = k * math.pi / 3 + 0.3
        x, y = cx + math.cos(a) * 5.0, 4.2 + math.sin(a) * 3.2
        it.cube("rays", f"r{s}{k}", [x - 0.3, y - 0.3, 7.6], [x + 0.3, y + 0.3, 7.9], "ray")
MODELS.append((it, "배율 1.2"))

# ---------------------------------------------------------------- 6) 청동 태양 거울 (태양 거울 기믹: 우클릭할 때마다 45° 돈다)
it = Item("sun_mirror", "청동 태양 거울")
it.mat("bronze", (176, 116, 52), "metal")
it.mat("bronze_d", (120, 76, 34), "metal")
it.mat("sand", SANDSTONE, "stone")
it.mat("mirror", (250, 236, 190), "glow", True)
it.mat("sun", AMBER, "glow", True)
# 게임에서는 배율 2.8: 거울 면 지름 약 3칸, 받침 포함 높이 약 4.9칸 (멀리서도 보이고 우클릭하기 쉽게)
it.cube("base", "plinth", [1, 0, 1], [15, 2, 15], "sand")
it.cube("base", "plinth2", [2.5, 2, 2.5], [13.5, 3.2, 13.5], "bronze_d")
for k in range(4):  # 받침 발톱
    a = k * math.pi / 2 + math.pi / 4
    x, z = 8 + math.cos(a) * 5.4, 8 + math.sin(a) * 5.4
    it.cube("base", f"claw{k}", [x - 1, 3.2, z - 1], [x + 1, 5.2, z + 1], "bronze")
it.cube("post", "post", [6.9, 3.2, 6.9], [9.1, 9.5, 9.1], "bronze")
it.cube("post", "yoke_l", [-1.6, 8.5, 7.3], [0.2, 19, 8.7], "bronze_d")
it.cube("post", "yoke_r", [15.8, 8.5, 7.3], [17.6, 19, 8.7], "bronze_d")
it.cube("post", "yoke_b", [-1.6, 7.6, 7.3], [17.6, 9.2, 8.7], "bronze_d")
RM = 8.5  # 거울 원판 (앞뒤 모두 거울면)
CY = 18.0
for row in range(-9, 10):
    y = CY + row
    half = math.sqrt(max(0, RM * RM - row * row))
    if half < 0.6:
        continue
    rim = math.sqrt(max(0, (RM - 1.1) ** 2 - row * row))
    it.cube("disc", f"rim{row}", [8 - half, y - 0.5, 7.2], [8 + half, y + 0.5, 8.8], "bronze")
    if rim > 0.5:
        it.cube("disc", f"face{row}", [8 - rim, y - 0.5, 6.9], [8 + rim, y + 0.5, 9.1], "mirror")
it.cube("disc", "sun_f", [6.6, CY - 1.4, 6.7], [9.4, CY + 1.4, 6.9], "sun")
it.cube("disc", "sun_b", [6.6, CY - 1.4, 9.1], [9.4, CY + 1.4, 9.3], "sun")
for k in range(12):  # 원판 둘레 햇살 장식
    a = k * math.pi / 6
    x, y = 8 + math.cos(a) * (RM + 1.1), CY + math.sin(a) * (RM + 1.1)
    it.cube("rays", f"ray{k}", [x - 0.6, y - 0.6, 7.5], [x + 0.6, y + 0.6, 8.5], "bronze")
MODELS.append((it, "배율 2.8 (높이 약 4.9칸)"))


def export(it):
    ni.OUT = OUT
    tex = it.write()
    d = OUT / it.id
    j = json.loads((d / f"{it.id}.json").read_text(encoding="utf-8"))
    tid = f"woodhaven:item/terrak_fx/plus_{it.id}"
    j["textures"] = {"0": tid, "particle": tid}
    j["credit"] = "테라크 연출 (terrak_fx_plus.py)"
    j.pop("display", None)
    j.pop("groups", None)
    (d / f"{it.id}.json").write_text(json.dumps(j), encoding="utf-8")
    bb = json.loads((d / f"{it.id}.bbmodel").read_text(encoding="utf-8"))
    for t in bb.get("textures", []):
        t["folder"] = "item/terrak_fx"
        t["name"] = f"plus_{it.id}.png"
    (d / f"{it.id}.bbmodel").write_text(json.dumps(bb), encoding="utf-8")
    return tex


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    S = 12
    sheet = Image.new("RGB", (len(MODELS) * 48 * S, 48 * S + 20), (30, 24, 20))
    dr = ImageDraw.Draw(sheet)
    for i, (it, note) in enumerate(MODELS):
        tex = export(it)
        # 위에서 본 그림 (큐브 윗면 색)
        img = Image.new("RGB", (48 * S, 48 * S), (30, 24, 20))
        d2 = ImageDraw.Draw(img)
        for c in sorted(it.cubes, key=lambda c: c["b"][1]):
            uv = it.face_uv(c, "up")
            col = tex.crop(tuple(uv)).convert("RGB").resize((1, 1)).getpixel((0, 0))
            x0, z0 = (c["a"][0] + 16) * S, (c["a"][2] + 16) * S
            x1, z1 = (c["b"][0] + 16) * S, (c["b"][2] + 16) * S
            d2.rectangle([x0, z0, x1, z1], fill=col)
        if it.id in ("sandling", "statue_eyes", "prison_shell", "sun_mirror"):  # 앞에서 본 그림
            img = Image.new("RGB", (48 * S, 48 * S), (30, 24, 20))
            d2 = ImageDraw.Draw(img)
            for c in sorted(it.cubes, key=lambda c: -c["a"][2]):
                uv = it.face_uv(c, "north")
                col = tex.crop(tuple(uv)).convert("RGB").resize((1, 1)).getpixel((0, 0))
                x0, y0 = (c["a"][0] + 16) * S, (32 - c["b"][1]) * S
                x1, y1 = (c["b"][0] + 16) * S, (32 - c["a"][1]) * S
                d2.rectangle([x0, y0, x1, y1], fill=col)
        sheet.paste(img, (i * 48 * S, 20))
        dr.text((i * 48 * S + 4, 4), f"{it.id} ({len(it.cubes)}) {note}", fill=(250, 230, 190))
        print(it.id, len(it.cubes))
    sheet.save(OUT / "preview.png")


if __name__ == "__main__":
    main()
