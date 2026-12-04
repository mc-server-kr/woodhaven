"""허수아비 모델 (바닐라 블록 텍스처만 쓴 큐브 조합). 높이 2블록(y 0~32), 앞(-Z)에 호박 얼굴.
서버(Scarecrow.java)가 ItemDisplay 로 세우고, 모델 가운데(8,8,8)가 엔티티 위치라서 0.5블록 올려 바닥에 맞춘다."""
import json

TEX = {
    "wood": "minecraft:block/oak_planks", "dark": "minecraft:block/dark_oak_planks",
    "hay": "minecraft:block/hay_block_side", "hayt": "minecraft:block/hay_block_top",
    "pside": "minecraft:block/pumpkin_side", "pface": "minecraft:block/carved_pumpkin", "ptop": "minecraft:block/pumpkin_top",
    "particle": "minecraft:block/hay_block_side",
}


def cube(frm, to, side, top=None, north=None):
    top = top or side
    north = north or side
    f = {"north": north, "south": side, "east": side, "west": side, "up": top, "down": top}
    return {"from": frm, "to": to, "faces": {k: {"texture": "#" + v} for k, v in f.items()}}


def files(ns="woodhaven"):
    els = [
        cube([7, 0, 7], [9, 30, 9], "wood"),                            # 기둥
        cube([-2, 17, 7.2], [18, 19, 8.8], "wood"),                     # 팔 막대
        cube([4, 10, 6], [12, 22, 10], "hay", "hayt"),                  # 몸통(짚)
        cube([-4.5, 15.5, 6.5], [-1, 20.5, 9.5], "hay", "hayt"),        # 왼손
        cube([17, 15.5, 6.5], [20.5, 20.5, 9.5], "hay", "hayt"),        # 오른손
        cube([4, 22, 4], [12, 30, 12], "pside", "ptop", "pface"),       # 머리(호박, 앞면이 얼굴)
        cube([2, 29.5, 2], [14, 30.5, 14], "dark"),                     # 모자 챙
        cube([5, 30.5, 5], [11, 32, 11], "dark"),                       # 모자 위
    ]
    model = {
        "textures": TEX, "elements": els,
        "display": {"gui": {"rotation": [20, 35, 0], "translation": [0, -3, 0], "scale": [0.42, 0.42, 0.42]},
                    "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.3, 0.3, 0.3]},
                    "fixed": {"rotation": [0, 180, 0], "translation": [0, -3, 0], "scale": [0.45, 0.45, 0.45]},
                    "firstperson_righthand": {"rotation": [0, 30, 0], "translation": [1.5, 1, 1], "scale": [0.3, 0.3, 0.3]},
                    "thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.3, 0.3, 0.3]}},
    }
    return {
        f"assets/{ns}/models/item/scarecrow.json": json.dumps(model),
        f"assets/{ns}/items/scarecrow.json": json.dumps({"model": {"type": "minecraft:model", "model": f"{ns}:item/scarecrow"}}),
    }
