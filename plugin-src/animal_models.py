"""수렵 섬 동물 5종(사슴·멧돼지·늑대·독수리·상어) 큐브 모델 생성기.

부위마다 큐브를 적고, Blockbench 에서 열 수 있는 Java 모델(models/animal_<종>/animal_<종>.json + .png)로 저장한다.
리소스팩 변환은 bb_model.files("<종>_m", "animal_<종>") 가 맡는다 (부위 = 그룹, 발바닥 y=0 → 모델 y=-16).
부위의 부모·회전 축은 src/kr/woodhaven/core/AnimalParts.java 로 적는다 (AnimalModel 이 읽는다).
좌표: 1픽셀 = 1/16블록 (AnimalModel 이 종마다 배율을 곱한다), 가운데 x=8, 앞면 -z, 발바닥 y=0. x·z 는 -16..32, y 는 0..48 안.
몸통은 모서리를 깎은 상자(rbox: 가운데 + 위아래 한 칸 좁은 층), 다리는 허벅지·정강이·발, 머리는 이마·주둥이·턱·눈·귀로 나눈다.
텍스처: 64x64 한 장에 8x8 견본. 색마다 질감(털결·깃털 띠·점·비늘·민무늬)을 그린다.
실행: python animal_models.py
"""
import json
import random
from pathlib import Path

from PIL import Image

HERE = Path(__file__).parent

# 종 → 색 이름 → (색, 질감)
PALETTES = {
    "deer": {"fur": ("#9a6a3c", "fur"), "dark": ("#6e4826", "fur"), "back": ("#7d5530", "fur"), "belly": ("#dcbc8c", "fur"),
             "white": ("#efe6d4", "fur"), "hoof": ("#2b2119", "plain"), "antler": ("#d9c79a", "grain"), "antler_tip": ("#efe4c4", "plain"),
             "nose": ("#241914", "plain"), "eye": ("#0d0d0d", "plain"), "shine": ("#ffffff", "plain"), "ear_in": ("#d8a48a", "plain"),
             "spot": ("#e8d3ad", "plain")},
    "boar": {"fur": ("#4a3527", "fur"), "dark": ("#2e2018", "fur"), "bristle": ("#1c130e", "streak"), "snout": ("#b9867a", "plain"),
             "nostril": ("#3a2420", "plain"), "tusk": ("#f1ead6", "grain"), "hoof": ("#17110d", "plain"), "eye": ("#0a0a0a", "plain"),
             "shine": ("#ffffff", "plain"), "ear": ("#5a4130", "fur"), "mouth": ("#24170f", "plain")},
    "wolf": {"fur": ("#7d7b77", "grizzle"), "dark": ("#4a4847", "grizzle"), "mane": ("#8c857a", "grizzle"), "belly": ("#d8d3c8", "fur"),
             "nose": ("#121212", "plain"), "eye": ("#e0a52a", "plain"), "pupil": ("#0e0e0e", "plain"), "ear_in": ("#6b5d58", "plain"),
             "paw": ("#2f3033", "plain"), "tip": ("#1e1e20", "fur"), "mouth": ("#1c1414", "plain"), "mask": ("#ece8df", "fur")},
    "eagle": {"feather": ("#5a3b22", "feather"), "dark": ("#3c2615", "feather"), "tip": ("#22160c", "feather"), "white": ("#f4f1e8", "feather"),
              "beak": ("#e8b42c", "plain"), "beak_dark": ("#b98618", "plain"), "talon": ("#e2b23a", "scale"), "claw": ("#1a1a1a", "plain"),
              "eye": ("#d08a1c", "plain"), "pupil": ("#0d0d0d", "plain"), "under": ("#7a5634", "feather"), "covert": ("#6e4a2c", "feather")},
    "shark": {"skin": ("#5f7a8c", "scale"), "dark": ("#43586a", "scale"), "belly": ("#e6ecef", "plain"), "fin": ("#4d6577", "scale"),
              "fin_tip": ("#33434f", "plain"), "eye": ("#0c0c0c", "plain"), "mouth": ("#7a2d33", "plain"), "tooth": ("#f7f5ee", "plain"),
              "gill": ("#2f3d47", "plain")},
}


# 이로치(희귀 개체) 색: 같은 모양에 색만 바꾼다 → models/animal_<종>_shiny, 리소스팩 woodhaven:<종>_s_m_<부위>
SHINY = {
    "deer": {"fur": "#f2ede2", "dark": "#d9d2c3", "back": "#e6dfcf", "belly": "#ffffff", "white": "#ffffff", "hoof": "#8a7a5a",
             "antler": "#e8c14a", "antler_tip": "#fff1a8", "nose": "#3a2a20", "ear_in": "#f0b8b0", "spot": "#ffffff"},
    "boar": {"fur": "#1a1a1c", "dark": "#0d0d0f", "bristle": "#c9a65a", "snout": "#7a4a5a", "tusk": "#f2c84a", "hoof": "#3a2a10",
             "ear": "#2a2a2e", "mouth": "#000000"},
    "wolf": {"fur": "#1e1e21", "dark": "#0e0e10", "mane": "#e9e7e1", "belly": "#d8d6d0", "eye": "#ff3a2a", "ear_in": "#3a3030",
             "paw": "#0a0a0a", "tip": "#f4f2ec", "mask": "#f4f2ec"},
    "eagle": {"feather": "#d9a72c", "dark": "#a8781a", "tip": "#7a5210", "white": "#fff6d8", "beak": "#f4f0e8", "beak_dark": "#c9c2b0",
              "talon": "#3a3a3a", "claw": "#000000", "under": "#e8bf4a", "covert": "#f0cc5a"},
    "shark": {"skin": "#97aab4", "dark": "#5c6e78", "belly": "#ffffff", "fin": "#7d929d", "fin_tip": "#1f2a33", "mouth": "#9a2a30",
              "gill": "#3a4650"},
}

def C(f, t, col, under=None, rot=None):
    return (f, t, col, under, rot)


def rbox(f, t, col, under=None, r=1.0):
    """모서리를 깎은 상자: 가운데 층 + 위·아래로 r 만큼 좁은 층"""
    (x0, y0, z0), (x1, y1, z1) = f, t
    return [C([x0, y0 + r, z0], [x1, y1 - r, z1], col, under),
            C([x0 + r, y1 - r, z0 + r], [x1 - r, y1, z1 - r], col),
            C([x0 + r, y0, z0 + r], [x1 - r, y0 + r, z1 - r], under or col, under)]


def mx(cubes):
    """x=8 기준 좌우 대칭 사본"""
    out = []
    for f, t, col, under, rot in cubes:
        nf, nt = [16 - t[0], f[1], f[2]], [16 - f[0], t[1], t[2]]
        if rot:
            rot = dict(rot, origin=[16 - rot["origin"][0], rot["origin"][1], rot["origin"][2]])
            if rot["axis"] in ("y", "z"):
                rot["angle"] = -rot["angle"]
        out.append(C(nf, nt, col, under, rot))
    return out


def both(cubes):
    return cubes + mx(cubes)


def leg4(x, z, top, knee, ankle, col, foot, thick=2.0, thigh=2.6, back=False):
    """다리 하나: 허벅지(굵게) + 정강이 + 발. x,z 는 다리 가운데"""
    h, th = thick / 2, thigh / 2
    out = [C([x - th, knee, z - th - (0.4 if back else 0)], [x + th, top, z + th + (0.4 if back else 0)], col),
           C([x - h, ankle, z - h], [x + h, knee, z + h], col),
           C([x - h - 0.15, 0, z - h - 0.25], [x + h + 0.15, ankle, z + h + 0.1], foot)]
    return out


MODELS = {
    "deer": [
        ("body", None, [8, 17, 8], "x",
         rbox([4, 12.5, 2], [12, 21, 14], "fur", "belly")
         + rbox([4.3, 12, -2.5], [11.7, 20.5, 3], "fur", "belly")        # 가슴
         + rbox([4.3, 13.5, 13], [11.7, 21.5, 17.5], "fur", "belly")     # 엉덩이
         + [C([6.5, 21, -1], [9.5, 21.4, 16.5], "back"),                  # 등줄기
            C([5.2, 15, 17.4], [10.8, 20.5, 17.9], "white"),              # 엉덩이 흰 털
            C([7, 18, 17.6], [9, 21, 19.6], "fur"), C([7.2, 17.6, 18], [8.8, 18.4, 19.4], "white"),  # 꼬리
            C([3.8, 16, 4], [4.1, 17, 5.5], "spot"), C([3.8, 18, 8], [4.1, 19, 9.5], "spot"), C([3.8, 15.5, 11], [4.1, 16.5, 12.3], "spot"),
            C([11.9, 16, 4], [12.2, 17, 5.5], "spot"), C([11.9, 18, 8], [12.2, 19, 9.5], "spot"), C([11.9, 15.5, 11], [12.2, 16.5, 12.3], "spot")]),
        ("neck", "body", [8, 19, 1], "x", [
            C([5.8, 18, -3], [10.2, 24, 1.5], "fur", "belly", {"angle": 22.5, "axis": "x", "origin": [8, 19, 1]}),
            C([6.3, 23, -4.5], [9.7, 27.5, -0.5], "fur", "belly", {"angle": 22.5, "axis": "x", "origin": [8, 19, 1]}),
            C([6.7, 18.5, -3.6], [9.3, 25, -3], "belly", None, {"angle": 22.5, "axis": "x", "origin": [8, 19, 1]}),
        ]),
        ("head", "neck", [8, 26, -2], "x",
         [C([5.5, 25, -8], [10.5, 30, -2], "fur", "belly"),
          C([6, 30, -7], [10, 30.6, -3], "back"),
          C([6.3, 25, -11], [9.7, 28.5, -8], "fur", "belly"),
          C([6.6, 25.3, -12], [9.4, 28, -11], "dark"),
          C([7.1, 26.8, -12.25], [8.9, 27.9, -12], "nose"),
          C([6.6, 24.4, -10.5], [9.4, 25.3, -4], "belly")]
         + both([C([5.25, 27.4, -6.8], [5.5, 28.6, -5.4], "eye"), C([5.2, 28.2, -6.6], [5.3, 28.5, -6.2], "shine"),
                 C([2.8, 28.6, -4.6], [5.5, 30.6, -3.2], "fur"), C([3.1, 28.9, -4.75], [5.2, 30.3, -4.6], "ear_in"),
                 C([6.2, 30, -4], [7, 33, -3.2], "antler"), C([5.4, 33, -4], [6.2, 36.5, -3.2], "antler"),
                 C([4.6, 36.5, -4], [5.4, 39, -3.2], "antler_tip"), C([6.2, 33.5, -6], [7, 34.3, -4], "antler"),
                 C([6.2, 34.3, -6.6], [7, 36, -5.8], "antler_tip"), C([2.6, 35, -4], [5.4, 35.8, -3.2], "antler"),
                 C([2.6, 35.8, -4], [3.4, 37.6, -3.2], "antler_tip"), C([5.4, 37.8, -5.4], [6.2, 39.6, -4.6], "antler_tip")])),
        ("leg_fl", "body", [5.5, 13, 1], "x", leg4(5.5, 1, 14, 8, 1.2, "fur", "hoof")),
        ("leg_fr", "body", [10.5, 13, 1], "x", leg4(10.5, 1, 14, 8, 1.2, "fur", "hoof")),
        ("leg_bl", "body", [5.5, 13, 15], "x", leg4(5.5, 15.5, 16, 7, 1.2, "fur", "hoof", thigh=3.0, back=True)),
        ("leg_br", "body", [10.5, 13, 15], "x", leg4(10.5, 15.5, 16, 7, 1.2, "fur", "hoof", thigh=3.0, back=True)),
    ],
    "boar": [
        ("body", None, [8, 11, 8], "x",
         rbox([3, 5.5, 2], [13, 14.5, 13], "fur", "dark")
         + rbox([3.3, 6.5, -0.5], [12.7, 16.5, 6], "fur", "dark")          # 어깨 혹
         + rbox([3.5, 6.5, 12], [12.5, 13.5, 16.5], "fur", "dark")
         + [C([7, 16.5, 0], [9, 18.6, 4], "bristle"), C([7.2, 15.6, 4], [8.8, 17.6, 9], "bristle"),
            C([7.3, 14.4, 9], [8.7, 16, 13.5], "bristle"), C([7.6, 16.2, -0.6], [8.4, 18, 0.2], "bristle"),
            C([7.5, 12, 16.4], [8.5, 14, 17.4], "dark"), C([7.5, 13.4, 17.2], [8.5, 14.4, 18.4], "dark")]),
        ("head", "body", [8, 11, 0], "x",
         [C([4.5, 6.5, -7], [11.5, 13.5, 0], "fur", "dark"),
          C([4.5, 12, -6.2], [11.5, 13.6, -4], "dark"),
          C([5.5, 6.5, -10], [10.5, 10.5, -7], "fur", "dark"),
          C([5.8, 6.7, -10.6], [10.2, 10.2, -10], "snout"),
          C([5.5, 7, -10.1], [10.5, 7.5, -7.5], "mouth")]
         + both([C([3.8, 7, -5], [4.5, 11, -1], "fur"),
                 C([6.6, 8.6, -10.7], [7.6, 9.6, -10.55], "nostril"),
                 C([5, 7.8, -10.7], [6, 10, -9.7], "tusk"), C([4.6, 9.8, -10.5], [5.6, 12.2, -9.7], "tusk"),
                 C([4.6, 11.8, -10.3], [5.4, 12.8, -9.5], "tusk"),
                 C([4.3, 10.4, -5.4], [4.5, 11.4, -4.4], "eye"), C([4.25, 11.1, -5.2], [4.35, 11.35, -4.9], "shine"),
                 C([4.3, 12.5, -3.2], [6.5, 14.2, -1.4], "ear"), C([4.7, 14.2, -2.9], [6, 15.4, -1.8], "ear")])),
        ("leg_fl", "body", [5, 6, 2], "x", leg4(5, 2, 7, 3, 1, "dark", "hoof", thick=2.0, thigh=2.8)),
        ("leg_fr", "body", [11, 6, 2], "x", leg4(11, 2, 7, 3, 1, "dark", "hoof", thick=2.0, thigh=2.8)),
        ("leg_bl", "body", [5, 6, 14], "x", leg4(5, 14, 7.5, 3, 1, "dark", "hoof", thick=2.0, thigh=3.0, back=True)),
        ("leg_br", "body", [11, 6, 14], "x", leg4(11, 14, 7.5, 3, 1, "dark", "hoof", thick=2.0, thigh=3.0, back=True)),
    ],
    "wolf": [  # 긴 다리·깊은 가슴·잘록한 허리, 고개는 낮고 앞으로, 처진 꼬리
        ("body", None, [8, 13, 7], "x",
         rbox([4.2, 9, -3], [11.8, 17, 4.5], "mane", "belly")              # 깊은 가슴
         + [C([3.6, 10.5, -2], [12.4, 16.5, 2], "mane"),                    # 목 둘레 털
            C([4.4, 8.6, -2.5], [11.6, 9.4, 3], "belly"),
            C([5, 10.6, 4], [11, 16, 10], "fur", "belly"),
            C([5.5, 11.6, 9.5], [10.5, 15.6, 13.8], "fur", "belly"),       # 잘록한 허리
            C([5.1, 11, 13], [10.9, 16.2, 16.2], "fur", "belly"),          # 엉덩이
            C([5.7, 16, 2.5], [10.3, 16.7, 14], "dark"),                    # 등 안장
            C([6.2, 16.5, -2.2], [9.8, 17.6, 2.8], "dark")]),               # 어깨 갈기
        ("head", "body", [8, 15, -2.5], "x",
         [C([5.2, 13, -7.5], [10.8, 17.5, -2.5], "fur", "belly"),
          C([5.6, 17.2, -7], [10.4, 17.8, -4], "dark"),
          C([6.6, 13.2, -12.5], [9.4, 15.4, -7.5], "fur"),                  # 긴 주둥이
          C([7.2, 15.2, -12.2], [8.8, 15.7, -7.5], "dark"),                 # 콧등 줄
          C([6.8, 12.4, -12], [9.2, 13.2, -7.5], "mask"),                   # 아래턱
          C([7, 14.4, -12.9], [9, 15.5, -12.4], "nose"),
          C([6.75, 13.15, -12.45], [9.25, 13.45, -8], "mouth")]
         + both([C([4.6, 13, -6.5], [5.2, 16, -2.8], "mask"),              # 볼 마스크
                 C([5.1, 15.5, -7.6], [6.7, 16.2, -7.5], "eye"), C([5.6, 15.6, -7.65], [6.2, 16.1, -7.6], "pupil"),
                 C([5, 16.2, -7.6], [6.9, 16.6, -7.5], "dark"),            # 눈 위 검은 테
                 C([5.2, 17.5, -5], [7.2, 19.5, -3.6], "fur"),            # 크고 뾰족한 귀
                 C([5.5, 19.5, -4.8], [6.9, 21, -3.8], "fur"),
                 C([5.8, 21, -4.6], [6.6, 22.2, -4], "dark"),
                 C([5.5, 17.8, -5.05], [6.9, 20.6, -4.95], "ear_in")])),
        ("tail", "body", [8, 15, 15.8], "x", [                              # 아래로 처진 털 뭉치 꼬리, 끝은 검게
            C([6.6, 12.4, 15.8], [9.4, 15.4, 18.6], "fur"),
            C([6.3, 9.6, 17.4], [9.7, 12.8, 20.4], "fur"),
            C([6.6, 7, 18.8], [9.4, 10, 21.2], "dark"),
            C([7, 5.6, 19.6], [9, 7.2, 21.2], "tip"),
        ]),
        ("leg_fl", "body", [6.4, 12, 1.5], "x", leg4(6.4, 1.5, 12, 6, 1, "fur", "paw", thick=1.6, thigh=2.4)),
        ("leg_fr", "body", [9.6, 12, 1.5], "x", leg4(9.6, 1.5, 12, 6, 1, "fur", "paw", thick=1.6, thigh=2.4)),
        ("leg_bl", "body", [6.4, 12.5, 14], "x", leg4(6.4, 14.5, 13, 5.5, 1, "fur", "paw", thick=1.6, thigh=3.0, back=True)),
        ("leg_br", "body", [9.6, 12.5, 14], "x", leg4(9.6, 14.5, 13, 5.5, 1, "fur", "paw", thick=1.6, thigh=3.0, back=True)),
    ],
    "eagle": [
        ("body", None, [8, 8, 4], "x",
         rbox([5.5, 6, -2], [10.5, 11.5, 4], "feather", "under", 0.8)
         + rbox([5.8, 6.5, 3], [10.2, 11.2, 10], "feather", "under", 0.8)
         + [C([6, 10.9, -0.5], [10, 11.6, 8], "dark"),
            C([5, 7.4, 10], [11, 8.3, 14.5], "white"), C([5.6, 7.6, 14.4], [10.4, 8.2, 16], "white"),
            C([6.8, 7.2, 9.5], [9.2, 8.6, 11], "white")]
         + both([C([5.8, 4.6, 1.6], [7.6, 6.6, 4.2], "under"), C([6.2, 2.8, 2.4], [7.2, 4.8, 3.4], "talon"),
                 C([6, 2.2, 1.6], [7.4, 2.8, 3.8], "talon"), C([6.2, 2, 1.2], [6.6, 2.6, 1.6], "claw"), C([6.8, 2, 1.2], [7.2, 2.6, 1.6], "claw")])),
        ("head", "body", [8, 10, -2], "x",
         [C([6, 9, -6], [10, 13.2, -1.8], "white"),
          C([6.2, 8.5, -2.6], [9.8, 12, -0.4], "white"),
          C([5.9, 12.3, -5.8], [10.1, 12.9, -3.4], "white"),
          C([7, 10, -8.5], [9, 12, -6], "beak"),
          C([7.3, 9.2, -9.1], [8.7, 10.6, -8.3], "beak_dark"),
          C([7.1, 11.7, -6.6], [8.9, 12.2, -5.9], "beak")]
         + both([C([5.75, 11, -5.2], [6, 12, -4.1], "eye"), C([5.7, 11.3, -5], [5.8, 11.8, -4.6], "pupil")])),
        ("wing_l", "body", [5.5, 10, 3], "z", [
            C([-3, 9.5, -0.6], [5.5, 10.8, 7.6], "feather", "under"),
            C([-3, 9.35, 6], [5.5, 10.2, 9.2], "covert"),
            C([-11, 9.6, 0], [-3, 10.6, 7.2], "feather", "under"),
            C([-11, 9.45, 5.8], [-3, 10.2, 8.4], "covert"),
            C([-16, 9.7, 0.4], [-11, 10.3, 1.8], "tip"), C([-16, 9.7, 2.3], [-11, 10.3, 3.7], "tip"),
            C([-15.4, 9.7, 4.2], [-11, 10.3, 5.6], "tip"), C([-14.4, 9.7, 6.1], [-11, 10.3, 7.4], "tip"),
        ]),
        ("wing_r", "body", [10.5, 10, 3], "z", mx([
            C([-3, 9.5, -0.6], [5.5, 10.8, 7.6], "feather", "under"),
            C([-3, 9.35, 6], [5.5, 10.2, 9.2], "covert"),
            C([-11, 9.6, 0], [-3, 10.6, 7.2], "feather", "under"),
            C([-11, 9.45, 5.8], [-3, 10.2, 8.4], "covert"),
            C([-16, 9.7, 0.4], [-11, 10.3, 1.8], "tip"), C([-16, 9.7, 2.3], [-11, 10.3, 3.7], "tip"),
            C([-15.4, 9.7, 4.2], [-11, 10.3, 5.6], "tip"), C([-14.4, 9.7, 6.1], [-11, 10.3, 7.4], "tip"),
        ])),
    ],
    "shark": [
        ("body", None, [8, 8, 2], "y",
         rbox([4, 3.8, -6], [12, 12.2, 10], "skin", "belly", 1.2)
         + [C([4.6, 12, -5], [11.4, 12.6, 9], "dark"),
            C([4.6, 3.4, -5], [11.4, 4, 9], "belly"),
            C([7.5, 12, -2], [8.5, 14, 4.2], "fin"), C([7.5, 14, -0.6], [8.5, 16, 3.2], "fin"),
            C([7.5, 16, 0.6], [8.5, 17.6, 2.6], "fin_tip"),
            C([7.6, 12.4, 7.5], [8.4, 13.6, 9.5], "fin")]
         + both([C([-1, 4.6, -3.5], [4, 5.4, 1.5], "fin"), C([-3, 4.5, -0.5], [-1, 5.1, 2.5], "fin_tip"),
                 C([3.9, 6.5, -5.4], [4.05, 9.5, -5.0], "gill"), C([3.9, 6.6, -4.2], [4.05, 9.4, -3.8], "gill"),
                 C([3.9, 6.8, -3], [4.05, 9.2, -2.6], "gill"),
                 C([4.6, 3.2, 5.5], [6.2, 3.8, 8], "fin")])),
        ("head", "body", [8, 8, -6], "y",
         [C([4.5, 4.5, -13], [11.5, 11.2, -6], "skin", "belly"),
          C([5.2, 11, -12.5], [10.8, 11.6, -6.5], "dark"),
          C([5.4, 5.6, -15.5], [10.6, 10.4, -13], "skin", "belly"),
          C([6.4, 6.6, -16], [9.6, 9.4, -15.5], "skin"),
          C([5.2, 4.2, -12.5], [10.8, 5.2, -7.5], "mouth"),
          C([5.4, 3.6, -12.2], [10.6, 4.2, -7.5], "belly"),
          C([5.3, 5.05, -12.55], [10.7, 5.35, -12.2], "tooth"), C([5.3, 4.05, -12.3], [10.7, 4.3, -12], "tooth")]
         + both([C([4.3, 8.6, -11.2], [4.5, 9.6, -10.2], "eye")])),
        ("tail", "body", [8, 8, 10], "y",
         rbox([5.4, 5.4, 10], [10.6, 10.6, 15], "skin", "belly", 0.8)
         + [C([6.3, 6.3, 15], [9.7, 9.7, 18], "skin", "belly"), C([7.6, 10.6, 11], [8.4, 11.8, 13.5], "fin")]),
        ("tail_fin", "tail", [8, 8, 17], "y", [
            C([7.5, 8, 16], [8.5, 16, 19.5], "fin", None, {"angle": 22.5, "axis": "x", "origin": [8, 8, 17]}),
            C([7.6, 15.5, 18], [8.4, 18, 20.5], "fin_tip", None, {"angle": 22.5, "axis": "x", "origin": [8, 8, 17]}),
            C([7.5, 1.5, 16], [8.5, 8, 18.5], "fin", None, {"angle": -22.5, "axis": "x", "origin": [8, 8, 17]}),
        ]),
    ],
}


def texture(species, shiny=False):
    pal = dict(PALETTES[species])
    if shiny:
        pal = {k: (SHINY[species].get(k, c), kind) for k, (c, kind) in pal.items()}
    img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    rnd = random.Random(sum(map(ord, species)))
    slots = {}
    for i, (name, (hexc, kind)) in enumerate(pal.items()):
        cx, cy = (i % 8) * 8, (i // 8) * 8
        r, g, b = int(hexc[1:3], 16), int(hexc[3:5], 16), int(hexc[5:7], 16)
        for y in range(8):
            for x in range(8):
                j = rnd.randint(-6, 6)
                if kind == "fur":
                    j += 9 if (x + (y // 2)) % 3 == 0 else (-7 if (x * 2 + y) % 5 == 0 else 0)
                elif kind == "grizzle":  # 늑대 털: 흰 털끝과 검은 털이 섞인 얼룩
                    q = rnd.random()
                    j += 28 if q < 0.16 else (-26 if q < 0.32 else 0)
                    j += 6 if (x + y * 2) % 5 == 0 else 0
                elif kind == "streak":
                    j += 14 if x % 2 == 0 else -6
                elif kind == "feather":
                    j += 10 if y % 3 == 0 else (-8 if y % 3 == 2 else 0)
                    j += -6 if (x + y) % 4 == 0 else 0
                elif kind == "scale":
                    j += 8 if (x + y) % 2 == 0 else -4
                elif kind == "grain":
                    j += 10 if y % 2 == 0 else -6
                else:
                    j //= 2
                img.putpixel((cx + x, cy + y), (max(0, min(255, r + j)), max(0, min(255, g + j)), max(0, min(255, b + j)), 255))
        slots[name] = (i % 8, i // 8)
    return img, slots


def uv(slots, col):
    c, r = slots[col]
    return [c * 2, r * 2, c * 2 + 2, r * 2 + 2]


def build(species, shiny=False):
    folder = f"animal_{species}" + ("_shiny" if shiny else "")
    out = HERE / "models" / folder
    out.mkdir(parents=True, exist_ok=True)
    img, slots = texture(species, shiny)
    img.save(out / f"{folder}.png")
    elements, groups = [], []
    for name, parent, pivot, axis, cubes in MODELS[species]:
        kids = []
        for f, t, col, under, rot in cubes:
            assert all(a < b for a, b in zip(f, t)), (species, name, f, t)
            for k, v in enumerate(list(f) + list(t)):
                lo, hi = (0, 48) if k % 3 == 1 else (-16, 32)
                assert lo <= v <= hi, (species, name, f, t)
            faces = {d: {"uv": uv(slots, col), "texture": "#0"} for d in ("north", "south", "east", "west", "up")}
            faces["down"] = {"uv": uv(slots, under or col), "texture": "#0"}
            e = {"name": name, "from": f, "to": t, "faces": faces}
            if rot:
                e["rotation"] = rot
            kids.append(len(elements))
            elements.append(e)
        groups.append({"name": name, "origin": pivot, "color": 0, "children": kids})
    model = {"credit": "woodhaven animal_models.py", "texture_size": [64, 64],
             "textures": {"0": folder, "particle": folder}, "elements": elements, "groups": groups}
    (out / f"{folder}.json").write_text(json.dumps(model, indent=1), encoding="utf-8")
    return [(name, parent, pivot, axis) for name, parent, pivot, axis, _ in MODELS[species]], len(elements)


def java(parts_by_species):
    lines = ["package kr.woodhaven.core;", "", "import java.util.List;", "import java.util.Map;", "",
             "/** animal_models.py 가 만든 파일 (직접 고치지 마세요). 동물 모델 부위: 이름, 부모, 회전 중심(모델 픽셀, 발바닥 y=0), 회전 축. 부모가 앞에 온다 */",
             "final class AnimalParts {", "    record P(String name, String parent, float[] pivot, char axis) {}", "",
             "    static final Map<String, List<P>> ALL = Map.of("]
    entries = []
    for sp, parts in parts_by_species.items():
        ps = ",\n".join(
            f'                    new P("{n}", {("\"" + p + "\"") if p else "null"}, new float[]{{{pv[0]}f, {pv[1]}f, {pv[2]}f}}, \'{ax}\')'
            for n, p, pv, ax in parts)
        entries.append(f'            "{sp}", List.of(\n{ps})')
    lines.append(",\n".join(entries))
    lines += ["    );", "", "    private AnimalParts() {", "    }", "}", ""]
    (HERE / "src" / "kr" / "woodhaven" / "core" / "AnimalParts.java").write_text("\n".join(lines), encoding="utf-8")


def files(ns="woodhaven"):
    import bb_model
    out = {}
    for sp in MODELS:
        out.update(bb_model.files(sp + "_m", f"animal_{sp}", ns))
        out.update(bb_model.files(sp + "_s_m", f"animal_{sp}_shiny", ns))
    return out


if __name__ == "__main__":
    built = {sp: build(sp) for sp in MODELS}
    for sp in MODELS:
        build(sp, True)
    java({sp: b[0] for sp, b in built.items()})
    print({sp: f"{len(b[0])}부위 {b[1]}큐브" for sp, b in built.items()})
