"""월광석 광석 블록 모양: models/items/moonstone_ore/moonstone_ore.json + .png (16x16).
플러그인(HuntMine)이 광맥 칸(바닐라 deepslate_diamond_ore)마다 이 모델의 아이템 디스플레이를 정확히 겹쳐 놓아 월광석 광석처럼 보이게 한다.
겉면: 깊은 판암 결 위에 푸른 월광석 결정이 박혀 있고, 각 면에서 작은 결정이 1~2픽셀 튀어나온다 (캐면 디스플레이는 사라진다).
실행: python moonstone_ore.py  → item_models.py 가 리소스팩으로 옮긴다 (MAP 의 moonstone_ore)
"""
import json
import random
from pathlib import Path

from PIL import Image

OUT = Path(__file__).parent / "models" / "items" / "moonstone_ore"
DEEP = [(46, 46, 52), (54, 54, 61), (62, 62, 70), (40, 40, 46), (70, 70, 78)]
CRYSTAL = {"dark": (88, 140, 214), "mid": (140, 196, 248), "light": (206, 236, 255), "glow": (246, 252, 255), "lilac": (178, 162, 246)}
# 결정 무리: (x, y) 왼쪽 위 기준 픽셀 무늬. D 진한, M 중간, L 밝은, G 빛, P 보라
CLUSTERS = [(2, 2, ["..M.", ".MLM", "DLGL", ".DMP"]), (9, 1, [".M..", "MLM.", ".DLM", "..D."]),
            (11, 8, ["..MP", ".MLG", "DMLM", ".D.."]), (3, 10, [".M.", "MGL", "DLM", ".D."]), (7, 6, ["M.", "LM"])]


def texture():
    r = random.Random(41)
    img = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            c = DEEP[r.randrange(len(DEEP))] if (x + y * 3) % 7 else DEEP[3]
            if y in (5, 12) and r.random() < 0.6:  # 판암 결 (가로 줄)
                c = DEEP[3]
            img.putpixel((x, y), c + (255,))
    key = {"D": "dark", "M": "mid", "L": "light", "G": "glow", "P": "lilac"}
    for ox, oy, rows in CLUSTERS:
        for dy, row in enumerate(rows):
            for dx, ch in enumerate(row):
                if ch in key:
                    img.putpixel(((ox + dx) % 16, (oy + dy) % 16), CRYSTAL[key[ch]] + (255,))
    return img


def model():
    face = {"uv": [0, 0, 16, 16], "texture": "#0"}
    els = [{"from": [-0.02, -0.02, -0.02], "to": [16.02, 16.02, 16.02], "faces": {d: dict(face) for d in ("north", "south", "east", "west", "up", "down")}}]
    glow = {"uv": [4, 4, 5, 5], "texture": "#0"}   # 텍스처의 빛(G) 픽셀
    light = {"uv": [13, 9, 14, 10], "texture": "#0"}
    # 면마다 튀어나온 작은 결정 (위·옆 4면)
    for f, t, uv in [([4, 16, 4], [5.5, 17.4, 5.5], glow), ([10, 16, 9], [11, 17, 10.5], light),
                     ([3, 3, -1.2], [4.5, 5, 0], glow), ([11, 9, -0.8], [12.5, 10.5, 0], light),
                     ([12, 4, 16], [13.5, 5.5, 17.2], glow), ([4, 10, 16], [5, 11.5, 16.8], light),
                     ([-1.2, 5, 11], [0, 6.5, 12.5], glow), ([16, 11, 3], [17.2, 12.5, 4.5], glow)]:
        els.append({"from": f, "to": t, "faces": {d: dict(uv) for d in ("north", "south", "east", "west", "up", "down")}})
    return {"credit": "woodhaven moonstone_ore.py", "texture_size": [16, 16],
            "textures": {"0": "woodhaven:skills/moonstone_ore", "particle": "woodhaven:skills/moonstone_ore"},
            "elements": els,
            "display": {"gui": {"rotation": [30, 225, 0], "translation": [0, 0, 0], "scale": [0.625, 0.625, 0.625]}}}


if __name__ == "__main__":
    OUT.mkdir(parents=True, exist_ok=True)
    texture().save(OUT / "moonstone_ore.png")
    (OUT / "moonstone_ore.json").write_text(json.dumps(model(), indent=1), encoding="utf-8")
    texture().resize((128, 128), Image.Resampling.NEAREST).save(Path(__file__).parent / "moonstone_ore_preview.png")
    print("ok")
