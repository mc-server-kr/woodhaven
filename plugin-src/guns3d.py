"""총 6종 3D 아이템 모델 (자바 블록 모델 elements) + 공용 재질 텍스처 + 미리보기.

좌표: 16 단위, 총구가 +x, 위가 +y, 두께는 z=8 중심. 손에 들면 총구가 앞을 향하도록 display 를 맞춘다.
재질 텍스처(gun_atlas.png 64x64)는 8x8 칸마다 한 재질 (테두리 + 잔무늬), 면 uv 는 그 칸 전체.
build() → {"models": {id: json}, "atlas": PIL.Image}
"""
import json
import random
from pathlib import Path

from PIL import Image, ImageDraw

# 재질: (칸 번호, 기본색, 무늬)
MATS = {
    "dark": (0, "#2a2d32", "metal"), "metal": (1, "#4b5059", "metal"), "steel": (2, "#8b929c", "metal"),
    "walnut": (3, "#6a4122", "wood"), "oak": (4, "#9b6b3b", "wood"), "poly": (5, "#1f2023", "poly"),
    "brass": (6, "#caa24b", "metal"), "copper": (7, "#b5703a", "metal"), "lens": (8, "#4aa8ff", "lens"),
    "red": (9, "#b5302b", "poly"), "olive": (10, "#56603b", "poly"), "leather": (11, "#7a4d2c", "wood"),
    "chrome": (12, "#c8cdd5", "metal"), "bore": (13, "#0c0c0e", "poly"), "rail": (14, "#383b41", "rail"),
    "glow": (15, "#ff5a3c", "lens"),
}


def _rgb(h):
    return tuple(int(h[i:i + 2], 16) for i in (1, 3, 5))


def atlas():
    img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    rnd = random.Random(7)
    for name, (n, col, kind) in MATS.items():
        ox, oy = (n % 8) * 8, (n // 8) * 8
        r, g, b = _rgb(col)
        for y in range(8):
            for x in range(8):
                k = rnd.randint(-5, 5)
                if kind == "wood":
                    k += (6 if (y + (x // 3)) % 3 == 0 else -3)  # 나뭇결
                elif kind == "metal":
                    k += 7 if y == 1 else 0  # 위쪽 반사광
                elif kind == "rail":
                    k += 14 if x % 2 == 0 else -6
                elif kind == "lens":
                    k = 40 if (x, y) in ((2, 2), (3, 2), (2, 3)) else k * 2
                edge = x in (0, 7) or y in (0, 7)
                if edge and kind not in ("lens",):
                    k -= 22
                c = tuple(max(0, min(255, v + k)) for v in (r, g, b))
                img.putpixel((ox + x, oy + y), c + (255,))
    return img


def uv(mat):
    n = MATS[mat][0]
    u, v = (n % 8) * 2, (n // 8) * 2  # 64px 텍스처에서 uv 1 = 4px, 한 칸 = 2
    return [u + 0.02, v + 0.02, u + 1.98, v + 1.98]


class Model:
    def __init__(self):
        self.els = []

    def box(self, f, t, mat, faces=None, rot=None):
        """faces: {"east": "lens"} 처럼 면마다 다른 재질. rot: (axis, angle, origin)"""
        faces = faces or {}
        e = {"from": [round(v, 3) for v in f], "to": [round(v, 3) for v in t],
             "faces": {d: {"uv": uv(faces.get(d, mat)), "texture": "#a"}
                       for d in ("north", "south", "east", "west", "up", "down")}}
        if rot:
            e["rotation"] = {"axis": rot[0], "angle": rot[1], "origin": list(rot[2])}
        self.els.append(e)
        return self


def z(th):
    """z=8 중심 두께 th"""
    return 8 - th / 2, 8 + th / 2


def pistol():
    m = Model()
    z0, z1 = z(2.0)
    m.box([4, 9, z0], [13, 11.4, z1], "dark")                        # 슬라이드
    for x in (4.6, 5.4, 6.2):                                         # 슬라이드 홈
        m.box([x, 9.6, z0 - 0.05], [x + 0.35, 11.0, z1 + 0.05], "poly")
    m.box([13, 9.6, 7.55], [13.5, 10.6, 8.45], "steel", {"east": "bore"})  # 총구
    m.box([4.5, 8, 7.1], [12.4, 9, 8.9], "poly")                       # 프레임
    m.box([4.4, 3.6, 7.15], [7.0, 8.2, 8.85], "poly", rot=("z", -22.5, (5.7, 8, 8)))   # 손잡이
    m.box([4.3, 3.3, 7.1], [7.1, 3.8, 8.9], "steel", rot=("z", -22.5, (5.7, 8, 8)))    # 탄창 바닥
    m.box([7.3, 6.6, 7.6], [10.0, 7.0, 8.4], "poly")                    # 방아쇠울 아래
    m.box([9.6, 6.6, 7.6], [10.0, 8.0, 8.4], "poly")                    # 방아쇠울 앞
    m.box([8.1, 7.0, 7.85], [8.5, 8.0, 8.15], "steel")                  # 방아쇠
    m.box([12.3, 11.4, 7.7], [12.8, 11.9, 8.3], "steel")                # 가늠쇠
    m.box([4.4, 11.4, 7.3], [5.3, 11.9, 8.7], "steel")                  # 가늠자
    m.box([10.3, 8.3, z0 - 0.05], [12.3, 8.7, z1 + 0.05], "rail")       # 하부 레일
    return m


def revolver():
    m = Model()
    m.box([9.4, 9.6, 7.3], [16.6, 11.0, 8.7], "chrome", {"east": "bore"})   # 총열
    m.box([9.4, 9.0, 7.6], [15.6, 9.6, 8.4], "steel")                      # 이젝터
    m.box([6.4, 8.5, 6.6], [9.5, 11.5, 9.4], "metal")                      # 실린더
    for y in (9.1, 10.3):
        m.box([6.3, y, 6.5], [9.6, y + 0.5, 9.5], "dark")                  # 실린더 홈
    m.box([4.8, 8.0, 7.2], [9.6, 11.8, 8.8], "chrome")                    # 프레임
    m.box([4.2, 11.0, 7.6], [5.4, 12.4, 8.4], "dark", rot=("z", 22.5, (4.8, 11.5, 8)))  # 공이치기
    m.box([3.4, 3.8, 7.05], [6.4, 8.6, 8.95], "walnut", rot=("z", -22.5, (5.2, 8.2, 8)))  # 손잡이
    m.box([3.3, 3.4, 7.0], [6.5, 3.9, 9.0], "brass", rot=("z", -22.5, (5.2, 8.2, 8)))    # 손잡이 끝
    m.box([6.6, 6.5, 7.6], [9.0, 6.9, 8.4], "chrome")                      # 방아쇠울
    m.box([8.6, 6.5, 7.6], [9.0, 8.0, 8.4], "chrome")
    m.box([7.2, 6.9, 7.85], [7.6, 8.0, 8.15], "dark")                       # 방아쇠
    m.box([15.8, 11.0, 7.75], [16.4, 11.7, 8.25], "brass")                  # 가늠쇠
    return m


def assault_rifle():
    m = Model()
    m.box([-3.5, 6.6, 7.0], [1.0, 10.2, 9.0], "poly")                      # 개머리판
    m.box([-3.7, 6.4, 6.9], [-3.1, 10.4, 9.1], "olive")                     # 개머리 패드
    m.box([1.0, 8.6, 7.4], [3.6, 10.0, 8.6], "dark")                        # 버퍼 튜브
    m.box([3.4, 8.3, 7.0], [11.6, 11.0, 9.0], "metal")                      # 몸통
    m.box([9.0, 9.4, 8.95], [10.6, 10.2, 9.3], "dark")                      # 장전 손잡이
    m.box([11.6, 8.6, 6.9], [17.2, 10.8, 9.1], "olive")                     # 총열 덮개
    for x in (12.4, 13.8, 15.2):
        m.box([x, 9.2, 6.85], [x + 0.8, 10.2, 9.15], "poly")               # 냉각 구멍
    m.box([17.2, 9.3, 7.6], [20.6, 10.1, 8.4], "steel")                     # 총열
    m.box([20.4, 9.0, 7.4], [22.0, 10.4, 8.6], "dark", {"east": "bore"})    # 소염기
    m.box([3.6, 11.0, 7.3], [17.0, 11.5, 8.7], "rail")                      # 위 레일
    m.box([6.0, 11.5, 7.2], [9.4, 13.2, 8.8], "poly", {"east": "lens", "west": "lens"})  # 도트 조준경
    m.box([6.4, 11.9, 7.4], [9.0, 12.8, 8.6], "lens")
    m.box([16.0, 11.5, 7.7], [16.6, 12.6, 8.3], "dark")                     # 가늠쇠
    m.box([7.4, 3.6, 7.3], [9.6, 8.4, 8.7], "dark", rot=("z", 22.5, (8.5, 8.3, 8)))   # 탄창 (앞으로 휨)
    m.box([4.3, 4.6, 7.25], [6.3, 8.4, 8.75], "poly", rot=("z", -22.5, (5.3, 8.3, 8)))  # 손잡이
    m.box([6.3, 7.4, 7.6], [7.6, 7.8, 8.4], "poly")                          # 방아쇠울
    m.box([6.6, 7.8, 7.85], [6.9, 8.4, 8.15], "steel")                       # 방아쇠
    return m


def shotgun():
    m = Model()
    m.box([-2.6, 6.8, 7.0], [1.4, 10.0, 9.0], "walnut")                      # 개머리판
    m.box([1.4, 7.6, 7.15], [3.6, 10.0, 8.85], "walnut")                      # 손목
    m.box([-3.2, 6.6, 6.9], [-2.6, 10.2, 9.1], "poly")                        # 개머리 패드
    m.box([3.4, 8.3, 7.0], [9.2, 10.9, 9.0], "dark")                         # 몸통
    m.box([4.0, 9.2, 8.95], [7.4, 10.2, 9.1], "brass")                       # 탄 배출구
    m.box([9.2, 9.6, 7.35], [20.0, 10.9, 8.65], "metal", {"east": "bore"})   # 총열
    m.box([9.2, 8.3, 7.4], [18.6, 9.6, 8.6], "steel")                         # 탄창 튜브
    m.box([11.0, 7.9, 6.8], [15.6, 9.9, 9.2], "walnut")                       # 펌프
    for x in (11.6, 12.8, 14.0, 15.0):
        m.box([x, 7.85, 6.75], [x + 0.4, 9.95, 9.25], "dark")               # 펌프 홈
    m.box([19.2, 10.9, 7.8], [19.6, 11.3, 8.2], "brass")                      # 구슬 가늠쇠
    m.box([4.4, 5.4, 7.25], [6.2, 8.4, 8.75], "walnut", rot=("z", -22.5, (5.3, 8.3, 8)))  # 손잡이
    m.box([6.2, 7.4, 7.6], [8.2, 7.8, 8.4], "dark")
    m.box([6.8, 7.8, 7.85], [7.1, 8.4, 8.15], "steel")
    return m


def sniper():
    m = Model()
    m.box([-4.6, 7.0, 7.0], [2.8, 10.4, 9.0], "olive")                       # 개머리판
    m.box([-4.8, 6.6, 6.9], [-4.2, 10.6, 9.1], "poly")
    m.box([-2.6, 10.4, 7.2], [1.6, 11.2, 8.8], "poly")                        # 뺨 받침
    m.box([2.8, 8.4, 7.1], [11.0, 10.8, 8.9], "dark")                         # 몸통
    m.box([7.6, 9.4, 8.85], [8.2, 10.0, 10.0], "steel")                       # 노리쇠 손잡이
    m.box([7.5, 9.2, 9.8], [8.3, 10.2, 10.4], "dark")
    m.box([11.0, 8.6, 7.2], [16.4, 10.4, 8.8], "olive")                       # 총열 덮개
    m.box([16.4, 9.3, 7.6], [23.4, 10.1, 8.4], "steel")                       # 긴 총열
    m.box([23.0, 9.0, 7.4], [24.6, 10.4, 8.6], "dark", {"east": "bore"})      # 소음기 끝
    m.box([4.4, 10.8, 7.6], [5.4, 11.7, 8.4], "dark")                         # 조준경 받침
    m.box([9.0, 10.8, 7.6], [10.0, 11.7, 8.4], "dark")
    m.box([3.6, 11.7, 7.25], [11.8, 13.1, 8.75], "poly")                      # 조준경 몸통
    m.box([11.6, 11.3, 6.9], [13.6, 13.5, 9.1], "poly", {"east": "lens"})     # 대물렌즈
    m.box([2.4, 11.5, 7.05], [3.8, 13.3, 8.95], "poly", {"west": "lens"})     # 접안렌즈
    m.box([6.8, 13.1, 7.7], [7.6, 13.6, 8.3], "metal")                        # 조절 다이얼
    m.box([6.8, 6.9, 7.4], [8.8, 8.4, 8.6], "dark")                           # 탄창
    m.box([15.0, 8.0, 7.3], [19.4, 8.4, 7.7], "steel")                        # 접힌 양각대
    m.box([15.0, 8.0, 8.3], [19.4, 8.4, 8.7], "steel")
    m.box([3.6, 5.6, 7.25], [5.4, 8.4, 8.75], "poly", rot=("z", -22.5, (4.5, 8.4, 8)))  # 손잡이
    m.box([5.4, 7.6, 7.6], [6.8, 8.0, 8.4], "dark")
    m.box([5.8, 8.0, 7.85], [6.1, 8.4, 8.15], "steel")
    return m


def hunting_rifle():
    m = Model()
    m.box([-3.6, 6.6, 7.0], [2.6, 10.0, 9.0], "walnut", rot=("z", -22.5, (2.6, 9.6, 8)))  # 개머리
    m.box([-3.8, 6.2, 6.9], [-3.2, 10.2, 9.1], "leather", rot=("z", -22.5, (2.6, 9.6, 8)))
    m.box([2.4, 8.2, 7.2], [6.4, 10.0, 8.8], "walnut")                         # 손목
    m.box([6.4, 8.4, 7.2], [17.0, 9.7, 8.8], "walnut")                         # 앞 개머리
    m.box([5.0, 9.6, 7.25], [10.4, 10.9, 8.75], "metal")                        # 기관부
    m.box([9.8, 9.9, 7.55], [21.6, 10.7, 8.45], "steel", {"east": "bore"})     # 총열
    m.box([16.6, 9.0, 7.5], [17.4, 9.9, 8.5], "brass")                          # 총열 고리
    m.box([20.8, 10.7, 7.8], [21.2, 11.2, 8.2], "brass")                        # 가늠쇠
    m.box([5.6, 11.0, 7.45], [10.6, 12.0, 8.55], "metal", {"east": "lens", "west": "lens"})  # 작은 조준경
    m.box([6.2, 10.9, 7.7], [6.8, 11.0, 8.3], "dark")
    m.box([9.4, 10.9, 7.7], [10.0, 11.0, 8.3], "dark")
    m.box([8.6, 10.2, 8.7], [9.2, 10.8, 9.8], "chrome")                         # 노리쇠
    m.box([4.0, 7.4, 7.6], [6.2, 7.8, 8.4], "dark")                              # 방아쇠울
    m.box([4.6, 7.8, 7.85], [4.9, 8.4, 8.15], "steel")
    m.box([12.0, 7.6, 7.75], [12.6, 8.4, 8.25], "dark")                          # 멜빵 고리
    return m


GUNS = {"pistol": pistol, "revolver": revolver, "assault_rifle": assault_rifle, "shotgun": shotgun,
        "sniper": sniper, "hunting_rifle": hunting_rifle}
# 길이에 따라 손·창 크기 (긴 총은 작게)
SIZE = {"pistol": 1.0, "revolver": 0.95, "assault_rifle": 0.72, "shotgun": 0.72, "sniper": 0.6, "hunting_rifle": 0.66}


def display(id_, aim=False):
    """손에 든 모습. aim=True 는 우클릭 조준(견착) 때 1인칭에서 화면 가운데로 올라온 모습"""
    s = SIZE[id_]
    long_gun = s < 0.9
    fp_t = [-7.0, 4.6 if long_gun else 4.0, 1.0] if aim else [1.5, 2.5 if long_gun else 3.2, -1.5]
    tp_t = [0, 3.5 if long_gun else 3, 1.5]
    return {
        "thirdperson_righthand": {"rotation": [0, 90, 0], "translation": tp_t, "scale": [s * 0.85] * 3},
        "thirdperson_lefthand": {"rotation": [0, -90, 0], "translation": tp_t, "scale": [s * 0.85] * 3},
        "firstperson_righthand": {"rotation": [0, 90, 0], "translation": fp_t, "scale": [s * 0.9] * 3},
        "firstperson_lefthand": {"rotation": [0, -90, 0], "translation": [-v if i == 0 else v for i, v in enumerate(fp_t)],
                                 "scale": [s * 0.9] * 3},
        "gui": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [s * 0.95] * 3},
        "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [s * 0.5] * 3},
        "fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [s] * 3},
        "head": {"rotation": [0, 90, 0], "translation": [0, 0, -4], "scale": [s] * 3},
    }


def ammo_icons():
    """탄약 16x16: 권총탄(짧은 탄 3개), 소총탄(긴 탄 2개), 산탄(빨간 탄피 2개)"""
    def bullet(img, x, y0, h, case, tip):
        cr, tr = _rgb(case), _rgb(tip)
        for y in range(y0, 15):
            for dx in range(3):
                k = 30 if dx == 0 else (-25 if dx == 2 else 0)
                c = cr if y >= y0 + h else tr
                img.putpixel((x + dx, y), tuple(max(0, min(255, v + k)) for v in c) + (255,))
        img.putpixel((x + 1, y0 - 1), tr + (255,))
        for dx in range(3):  # 탄피 바닥 테
            img.putpixel((x + dx, 14), tuple(max(0, v - 45) for v in cr) + (255,))
    icons = {}
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for i, x in enumerate((2, 6, 10)):
        bullet(im, x, 6 + (i % 2), 3, "#caa24b", "#b5703a")
    icons["pistol_ammo"] = im
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for x in (4, 9):
        bullet(im, x, 2, 5, "#caa24b", "#9aa2ac")
    icons["rifle_ammo"] = im
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for x in (3, 9):
        for y in range(4, 15):
            for dx in range(4):
                k = 30 if dx == 0 else (-25 if dx == 3 else 0)
                base = _rgb("#b5302b") if y < 11 else _rgb("#caa24b")
                im.putpixel((x + dx, y), tuple(max(0, min(255, v + k)) for v in base) + (255,))
    icons["shotgun_shell"] = im
    return icons


# 총 소리: 실제 녹음(CC0, sounds_src/gun/*.ogg, make_gun_sounds.py). 발사마다 세 겹을 함께 낸다:
# fire 총성(두 가지 중 무작위) + body 묵직한 저음 + tail 멀리 퍼지는 메아리. 들리는 거리는 총마다 다르다
_RANGE = {"pistol": 32, "revolver": 40, "assault_rifle": 40, "shotgun": 40, "sniper": 96, "hunting_rifle": 56}
# 재장전: 총 → (시작 소리, 끝 소리, 끝 소리 음높이)
_RELOAD = {"pistol": ("pistol_reload", None, 1), "revolver": ("generic_reload", "bolt", 1.3),
           "assault_rifle": ("rifle_reload", "bolt", 1.1), "shotgun": ("shotgun_load", "shotgun_rack", 1),
           "sniper": ("generic_reload", "bolt", 0.9), "hunting_rifle": ("generic_reload", "bolt", 1.0)}


def _f(name, **kw):
    return {"name": f"woodhaven:gun/{name}", **kw}


def sounds_json():
    out = {
        "gun.empty": {"sounds": [{"name": "minecraft:block.lever.click", "type": "event", "pitch": 2.0, "volume": 0.8}]},
        "gun.headshot": {"sounds": [{"name": "minecraft:entity.arrow.hit_player", "type": "event", "pitch": 1.2}]},
        "gun.impact": {"sounds": [{"name": "minecraft:block.stone.hit", "type": "event", "pitch": 1.4, "volume": 0.8}]},
    }
    for g, r in _RANGE.items():
        out[f"gun.{g}.fire"] = {"sounds": [_f(f"{g}_fire1", attenuation_distance=r), _f(f"{g}_fire2", attenuation_distance=r)]}
        out[f"gun.{g}.body"] = {"sounds": [_f(f"{g}_body", attenuation_distance=max(16, r // 2), volume=0.9)]}
        out[f"gun.{g}.tail"] = {"sounds": [_f(f"{g}_tail", attenuation_distance=r * 2, volume=0.45)]}
        start, done, pitch = _RELOAD[g]
        out[f"gun.{g}.reload"] = {"sounds": [_f(start, attenuation_distance=12)]}
        out[f"gun.{g}.reload_done"] = {"sounds": [_f(done, attenuation_distance=12, pitch=pitch, volume=0.7)]
                                       if done else [{"name": "minecraft:intentionally_empty", "type": "event"}]}
    return out


def build(ns="woodhaven"):
    models = {}
    for id_, fn in GUNS.items():
        m = fn()
        # 모델 중심을 x=8 근처로 옮긴다 (긴 총이 한쪽으로 쏠리지 않게)
        xs = [v for e in m.els for v in (e["from"][0], e["to"][0])]
        shift = round(8 - (min(xs) + max(xs)) / 2, 2)
        for e in m.els:
            e["from"][0] += shift
            e["to"][0] += shift
            if "rotation" in e:
                e["rotation"]["origin"][0] += shift
        models[id_] = {"textures": {"a": f"{ns}:item/gun_atlas", "particle": f"{ns}:item/gun_atlas"},
                       "gui_light": "front", "display": display(id_), "elements": m.els}
        aim_disp = display(id_, aim=True)
        if id_ == "sniper":
            for k in ("firstperson_righthand", "firstperson_lefthand"):
                aim_disp[k] = {"rotation": [0, 0, 0], "translation": [0, -80, 0], "scale": [0, 0, 0]}
        models[id_ + "_aim"] = {"parent": f"{ns}:item/{id_}", "display": aim_disp}
    return {"models": models, "atlas": atlas()}


# ------------------------------------------------------------ 미리보기 (옆모습 + 비스듬히)

def _project(pt, view):
    x, y, zz = pt
    if view == "side":
        return x, -y, zz
    # 비스듬히: y축 기준 30도, 위에서 20도
    import math
    a, b = math.radians(-30), math.radians(20)
    x1, z1 = x * math.cos(a) - (zz - 8) * math.sin(a), x * math.sin(a) + (zz - 8) * math.cos(a)
    y1 = y * math.cos(b) - z1 * math.sin(b)
    z2 = y * math.sin(b) + z1 * math.cos(b)
    return x1, -y1, z2


def preview(path):
    import math
    data = build()
    at = data["atlas"]
    scale = 14
    rows = []
    for id_, m in data["models"].items():
        for view in ("side", "iso"):
            img = Image.new("RGBA", (34 * scale, 20 * scale), (54, 57, 63, 255))
            d = ImageDraw.Draw(img)
            quads = []
            for e in m["elements"]:
                f, t = e["from"], e["to"]
                cs = [(x, y, zz) for x in (f[0], t[0]) for y in (f[1], t[1]) for zz in (f[2], t[2])]
                if "rotation" in e:
                    r = e["rotation"]
                    ang = math.radians(r["angle"])
                    ox, oy, oz = r["origin"]
                    rc = []
                    for x, y, zz in cs:
                        dx, dy = x - ox, y - oy
                        rc.append((ox + dx * math.cos(ang) - dy * math.sin(ang), oy + dx * math.sin(ang) + dy * math.cos(ang), zz))
                    cs = rc
                faces = {"south": [1, 3, 7, 5], "north": [0, 4, 6, 2], "up": [2, 6, 7, 3], "down": [0, 1, 5, 4],
                         "east": [4, 5, 7, 6], "west": [0, 2, 3, 1]}
                for fname, idx in faces.items():
                    if view == "side" and fname != "south":
                        continue
                    if view == "iso" and fname not in ("south", "up", "east"):
                        continue
                    u = e["faces"][fname]["uv"]
                    col = at.getpixel((int((u[0] + 1) * 4), int((u[1] + 1) * 4)))
                    shade = {"south": 1.0, "up": 1.15, "east": 0.8}[fname]
                    col = tuple(min(255, int(c * shade)) for c in col[:3])
                    pts = [_project(cs[i], view) for i in idx]
                    depth = sum(p[2] for p in pts) / 4
                    quads.append((depth, [((p[0] + 9) * scale, (p[1] + 18) * scale) for p in pts], col))
            for _, pts, col in sorted(quads, key=lambda q: q[0]):
                d.polygon(pts, fill=col, outline=(15, 15, 18))
            d.text((6, 4), f"{id_} ({view})", fill=(230, 230, 230))
            rows.append(img)
    sheet = Image.new("RGBA", (rows[0].width * 2, rows[0].height * (len(rows) // 2)), (30, 30, 30, 255))
    for i, im in enumerate(rows):
        sheet.alpha_composite(im, ((i % 2) * im.width, (i // 2) * im.height))
    sheet.save(path)


if __name__ == "__main__":
    out = Path(__file__).with_name("guns_preview.png")
    preview(out)
    print(out)


# ------------------------------------------------------------ 저격 조준경 화면 (타이틀 + 전용 글꼴로 화면 전체를 덮는다)

SCOPE_CHAR = ""
SCOPE_H = 160  # 글꼴 높이. 타이틀은 4배로 그려져 화면 세로(가이 크기 2~4)를 다 덮는다


def scope_overlay():
    """1024x256 (4:1): 바깥은 검정, 가운데 둥근 렌즈(투명) + 가는 십자선 하나와 빨간 점 + 렌즈 테두리 그림자"""
    import math
    W, H = 1024, 256
    OX, OY = -5, -2  # 기본 조준점(+)에 맞추려고 십자선을 왼쪽 위로 조금 옮긴다 (그림 픽셀)
    cx, cy, r = W // 2 + OX, H // 2 + OY, 118
    img = Image.new("RGBA", (W, H), (0, 0, 0, 255))
    px = img.load()
    for y in range(H):
        for x in range(W):
            d = math.hypot(x - cx, y - cy)
            if d < r:
                edge = max(0.0, (d - (r - 22)) / 22)  # 렌즈 가장자리로 갈수록 어두워짐
                px[x, y] = (0, 0, 0, int(235 * edge ** 2.2))
            elif d < r + 3:
                px[x, y] = (12, 12, 14, 255)  # 렌즈 테
    d = ImageDraw.Draw(img)
    line = (10, 10, 10, 235)
    d.line([(cx - r, cy), (cx - 12, cy)], fill=line, width=1)
    d.line([(cx + 12, cy), (cx + r, cy)], fill=line, width=1)
    d.line([(cx, cy - r), (cx, cy - 12)], fill=line, width=1)
    d.line([(cx, cy + 12), (cx, cy + r)], fill=line, width=1)
    d.ellipse([cx - 1, cy - 1, cx + 1, cy + 1], fill=(200, 30, 30, 255))  # 가운데 빨간 점
    return img


def scope_font(ns="woodhaven"):
    # 비트맵 글리프의 윗변 = 글줄 y + (7 - ascent). 타이틀 글줄은 화면 중심에서 -10 이라 가운데 맞춤은 ascent = H/2 - 3
    return {"providers": [{"type": "bitmap", "file": f"{ns}:font/scope.png", "height": SCOPE_H,
                           "ascent": SCOPE_H // 2 - 3, "chars": [SCOPE_CHAR]}]}
