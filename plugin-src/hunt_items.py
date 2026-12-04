"""수렵 섬 아이템 3D 모델 생성기: 그물총(포획총), 포획 그물, 탈것 휘슬, 포획총 제작대·강화대, 사냥 재료 10종, 희귀 전리품 5종.

models/items/<id>/<id>.json + .png (Blockbench Java 모델, 텍스처 woodhaven:skills/<id>) 로 저장한다.
리소스팩 변환은 item_models.py 가 맡는다 (MAP 에 id 를 넣어 두었다: 총은 손 위치·조준, 나머지는 크기에 맞춘 기본 표시).
좌표 16 단위(가운데 8,8,8), 총은 앞이 -z, 손잡이가 z=13 근처. 텍스처: 64x64 에 8x8 견본, 색마다 질감.
실행: python hunt_items.py
"""
import json
import random
from pathlib import Path

from PIL import Image

HERE = Path(__file__).parent / "models" / "items"


def C(f, t, col, rot=None):
    return (f, t, col, rot)


# ------------------------------------------------------------ 모델 정의: id → (색 {이름: (색, 질감)}, 큐브, gui 회전)

def stack(x0, y0, z0, x1, y1, z1, col, steps, dx=0.0, dy=0.0, dz=0.0, shrink=0.0):
    """같은 단면을 조금씩 옮기며 쌓아 휘어진 모양(엄니·발톱·뿔)을 만든다"""
    out = []
    for i in range(steps):
        s = shrink * i
        sx = s if (x1 - x0) - 2 * s > 0.3 else 0  # 얇은 쪽은 줄이지 않는다
        sz = s if (z1 - z0) - 2 * s > 0.3 else 0
        out.append(C([x0 + dx * i + sx, y0 + dy * i, z0 + dz * i + sz], [x1 + dx * i - sx, y1 + dy * i, z1 + dz * i - sz], col))
    return out


def oct_x(cx, cy, cz, r, x0, x1, col):
    """x 축 방향 팔각 기둥 (두 상자를 엇갈려 둥글게)"""
    k = r * 0.42
    return [C([x0, cy - r, cz - k], [x1, cy + r, cz + k], col), C([x0, cy - k, cz - r], [x1, cy + k, cz + r], col),
            C([x0, cy - r * 0.78, cz - r * 0.78], [x1, cy + r * 0.78, cz + r * 0.78], col)]


def oct_z(cx, cy, cz, r, z0, z1, col):
    k = r * 0.42
    return [C([cx - r, cy - k, z0], [cx + r, cy + k, z1], col), C([cx - k, cy - r, z0], [cx + k, cy + r, z1], col),
            C([cx - r * 0.78, cy - r * 0.78, z0], [cx + r * 0.78, cy + r * 0.78, z1], col)]


def oct_y(cx, cy, cz, r, y0, y1, col):
    k = r * 0.42
    return [C([cx - r, y0, cz - k], [cx + r, y1, cz + k], col), C([cx - k, y0, cz - r], [cx + k, y1, cz + r], col),
            C([cx - r * 0.78, y0, cz - r * 0.78], [cx + r * 0.78, y1, cz + r * 0.78], col)]


def ball(cx, cy, cz, r, col):
    """작은 구슬: 세 축으로 엇갈린 상자"""
    k = r * 0.6
    return [C([cx - r, cy - k, cz - k], [cx + r, cy + k, cz + k], col), C([cx - k, cy - r, cz - k], [cx + k, cy + r, cz + k], col),
            C([cx - k, cy - k, cz - r], [cx + k, cy + k, cz + r], col)]


ITEMS = {}

# ---------------------------------------------------------------- 그물총 (포획총)  * rope 견본은 6번째(인덱스 5) 고정: item_models 의 반동 그물 uv
ITEMS["capture_gun"] = ({
    "metal": ("#3c4146", "plain"), "dark": ("#202326", "plain"), "olive": ("#5d6b3a", "scale"), "wood": ("#7a4f2c", "grain"),
    "wood_dark": ("#5a3820", "grain"), "rope": ("#c9b07a", "net"), "brass": ("#c79a3a", "plain"), "lens": ("#5fb4d8", "plain"),
    "red": ("#b8352d", "plain"), "steel": ("#8a9096", "plain"), "olive_dark": ("#46512b", "scale"), "rubber": ("#151515", "plain")},
    # 기관부와 옆판·나사·장전구
    [C([6.8, 5.5, 4], [9.2, 8.6, 13], "metal"), C([6.6, 6, 5], [6.8, 8.1, 12], "dark"), C([9.2, 6, 5], [9.4, 8.1, 12], "dark"),
     C([6.5, 7.6, 6], [6.7, 7.9, 6.3], "brass"), C([6.5, 7.6, 10.7], [6.7, 7.9, 11], "brass"),
     C([9.3, 7.6, 6], [9.5, 7.9, 6.3], "brass"), C([9.3, 7.6, 10.7], [9.5, 7.9, 11], "brass"),
     C([7.3, 8.6, 5], [8.7, 8.9, 9], "dark"), C([7.5, 8.9, 7.6], [8.5, 9.3, 8.4], "steel"),
     # 손잡이(손가락 홈)와 방아쇠울·방아쇠
     C([7.2, 2, 12], [8.8, 6.5, 14.5], "wood_dark", {"angle": -22.5, "axis": "x", "origin": [8, 6, 13]}),
     C([7.1, 2.6, 11.7], [8.9, 3, 12.2], "rubber", {"angle": -22.5, "axis": "x", "origin": [8, 6, 13]}),
     C([7.1, 3.6, 11.9], [8.9, 4, 12.4], "rubber", {"angle": -22.5, "axis": "x", "origin": [8, 6, 13]}),
     C([7.6, 4.2, 9.8], [8.4, 4.5, 12.6], "dark"), C([7.6, 4.2, 9.6], [8.4, 5.5, 9.9], "dark"),
     C([7.85, 4.6, 10.9], [8.15, 5.6, 11.4], "red"),
     # 뼈대 개머리판
     C([7.2, 7, 13.5], [8.8, 7.8, 21.5], "metal"), C([7.2, 3.8, 15], [8.8, 4.6, 21.5], "metal"),
     C([7, 7.8, 15], [9, 8.6, 19], "wood"), C([7.3, 4.6, 19.5], [8.7, 7, 20.3], "metal"),
     C([6.8, 3.4, 21.4], [9.2, 8.2, 22.6], "rubber")]
    # 굵은 발사관 + 보강 띠 + 벌어진 총구 + 안의 그물 + 추 4개
    + oct_z(8, 7.8, 0, 1.9, -8.5, 4, "olive")
    + [C([5.9, 5.7, z], [10.1, 9.9, z + 0.6], "brass") for z in (-7.2, -3, 1.2)]
    + oct_z(8, 7.8, 0, 2.25, -10, -8.5, "olive_dark") + oct_z(8, 7.8, 0, 2.6, -10.8, -10, "dark")
    + [C([6.4, 6.2, -10.9], [9.6, 9.4, -10.7], "rope")]
    + ball(5.9, 5.7, -11.2, 0.55, "brass") + ball(10.1, 5.7, -11.2, 0.55, "brass")
    + ball(5.9, 9.9, -11.2, 0.55, "brass") + ball(10.1, 9.9, -11.2, 0.55, "brass")
    # 가스통과 밸브
    + oct_z(8, 4.9, 0, 0.8, -6, 2, "steel") + [C([7.6, 3.7, 1], [8.4, 4.3, 1.6], "red")]
    # 옆 그물 드럼 + 크랭크
    + oct_x(0, 7.5, 5, 1.9, 9.8, 11.8, "olive") + oct_x(0, 7.5, 5, 1.5, 11.8, 12.2, "dark")
    + [C([12.2, 7.2, 4.6], [12.7, 7.8, 5.4], "steel"), C([12.4, 7.2, 2.8], [12.9, 7.8, 5], "steel"), C([12.9, 7.1, 2.6], [13.6, 7.9, 3.4], "wood")]
    # 앞 수직 손잡이
    + [C([7.4, 2.4, -4], [8.6, 5.6, -2], "wood"), C([7.3, 2.1, -4.1], [8.7, 2.5, -1.9], "rubber")]
    # 레일·조준경 (받침 2, 통, 앞뒤 렌즈 통)
    + [C([7.4, 9.6, -1], [8.6, 10.1, 10], "dark"), C([7.6, 10.1, 1.5], [8.4, 10.6, 2.3], "dark"), C([7.6, 10.1, 5.2], [8.4, 10.6, 6], "dark")]
    + oct_z(8, 11.3, 0, 0.75, 0.5, 7, "dark") + oct_z(8, 11.3, 0, 1.0, -0.6, 0.5, "dark") + oct_z(8, 11.3, 0, 0.9, 7, 8, "dark")
    + [C([7.4, 10.7, -0.7], [8.6, 11.9, -0.6], "lens")]
    # 멜빵 고리
    + [C([7.8, 4, 14.5], [8.2, 4.6, 15.5], "steel"), C([7.8, 5.6, -7.4], [8.2, 6.1, -6.4], "steel")],
    [20, -66, 0])

# ---------------------------------------------------------------- 사냥꾼의 총 (레버 액션 사냥총: 호두나무 개머리·놋쇠 장식·뿔 상감·조준경·가죽 멜빵)
ITEMS["hunter_gun"] = ({
    "walnut": ("#6a4122", "grain"), "walnut_dark": ("#4a2c16", "grain"), "blued": ("#2b3038", "plain"), "steel": ("#8a9096", "plain"),
    "brass": ("#c99a3a", "plain"), "bone": ("#e6dcc0", "grain"), "leather": ("#7a4d2c", "grain"), "lens": ("#5fb4d8", "plain"),
    "bore": ("#0c0c0e", "plain"), "red": ("#9a2a24", "plain")},
    # 기관부 + 놋쇠 옆판 + 레버 고리 + 방아쇠
    [C([6.9, 6.2, 3], [9.1, 8.8, 11], "blued"), C([6.8, 6.6, 4], [6.9, 8.4, 10], "brass"), C([9.1, 6.6, 4], [9.2, 8.4, 10], "brass"),
     C([7.7, 4.0, 9.5], [8.3, 4.4, 13], "brass"), C([7.7, 4.0, 9.3], [8.3, 6.2, 9.7], "brass"), C([7.7, 4.0, 12.8], [8.3, 6.2, 13.2], "brass"),
     C([7.85, 4.8, 10.6], [8.15, 6.2, 10.9], "steel"),
     # 손목 + 개머리판(아래로 꺾임) + 놋쇠 개머리 끝 + 가죽 볼받이 + 뿔 상감 + 옆 탄 꽂이
     C([7.1, 5.8, 11], [8.9, 8.4, 14.5], "walnut", {"angle": -22.5, "axis": "x", "origin": [8, 7, 12.5]}),
     C([7.0, 4.6, 14.5], [9.0, 8.6, 22], "walnut"), C([7.0, 3.4, 17], [9.0, 4.6, 22], "walnut_dark"),
     C([6.9, 3.3, 22], [9.1, 8.7, 22.8], "brass"),
     C([6.8, 6.4, 15.5], [9.2, 8.0, 18], "leather"),
     C([6.95, 5.2, 18.5], [7.0, 7.4, 21], "bone"), C([9.0, 5.2, 18.5], [9.05, 7.4, 21], "bone")]
    + [C([9.0, 5.3, 15.4 + i * 0.9], [9.4, 6.3, 15.9 + i * 0.9], "brass") for i in range(3)]
    # 앞 개머리 + 총열 + 아래 탄창관 + 놋쇠 띠 + 총구 + 가늠쇠
    + [C([7.1, 6.0, -6], [8.9, 7.8, 3], "walnut"), C([7.2, 5.8, -6.2], [8.8, 6.0, 2.8], "walnut_dark")]
    + oct_z(8, 8.3, 0, 0.75, -15, 3, "blued") + oct_z(8, 6.9, 0, 0.45, -13, -6, "steel")
    + [C([7.0, 6.2, z], [9.0, 9.2, z + 0.6], "brass") for z in (-12.4, -6.6)]
    + oct_z(8, 8.3, 0, 0.9, -15.6, -15, "blued") + [C([7.7, 8.0, -15.65], [8.3, 8.6, -15.6], "bore")]
    + [C([7.8, 9.0, -14.4], [8.2, 9.6, -13.8], "brass"), C([7.85, 9.6, -14.3], [8.15, 9.8, -13.9], "red")]
    # 조준경: 받침 둘 + 통 + 앞 대물렌즈 통 + 뒤 접안 + 조절 꼭지
    + [C([7.5, 8.8, 1], [8.5, 9.7, 1.8], "blued"), C([7.5, 8.8, 6.5], [8.5, 9.7, 7.3], "blued")]
    + oct_z(8, 10.4, 0, 0.75, -1, 9, "blued") + oct_z(8, 10.4, 0, 1.05, -3, -1, "blued") + oct_z(8, 10.4, 0, 0.95, 9, 10.6, "blued")
    + [C([7.3, 9.7, -3.05], [8.7, 11.1, -3.0], "lens"), C([7.7, 11.1, 3.6], [8.3, 11.7, 4.4], "brass"), C([8.75, 10.1, 3.7], [9.3, 10.7, 4.3], "brass")]
    # 가죽 멜빵 + 고리
    + [C([7.85, 3.0, -3], [8.15, 3.3, 17], "leather"), C([7.8, 3.3, -3.2], [8.2, 5.8, -2.8], "steel"), C([7.8, 3.3, 16.8], [8.2, 4.6, 17.2], "steel")],
    [20, -66, 0])

# ---------------------------------------------------------------- 사냥꾼의 탄환 (놋쇠 탄피 + 둥근 납 탄두 3발을 가죽 띠로 묶음, 한 발은 월광 탄두)
ITEMS["hunter_ammo"] = ({
    "brass": ("#c99a3a", "plain"), "brass_dark": ("#9a7428", "plain"), "lead": ("#5d6168", "plain"), "moon": ("#bfe3ff", "plain"),
    "strap": ("#6b4426", "grain"), "stitch": ("#e8dcc0", "plain")},
    [c for i, x in enumerate((5.2, 8.0, 10.8))
     for c in oct_y(x, 0, 8, 1.15, 2, 9, "brass") + oct_y(x, 0, 8, 1.25, 1.4, 2, "brass_dark")
     + oct_y(x, 0, 8, 0.85, 9, 11.2, "moon" if i == 1 else "lead") + oct_y(x, 0, 8, 0.45, 11.2, 12.0, "moon" if i == 1 else "lead")]
    + [C([3.6, 4.6, 6.4], [12.4, 6.0, 9.6], "strap"), C([7.6, 4.9, 9.6], [8.4, 5.7, 9.7], "stitch")],
    [30, 45, 0])

# ---------------------------------------------------------------- 월광석 (판암 덩어리에서 비스듬히 솟은 푸른빛 수정 다발 5개 + 빛 알갱이)
def _shard(cx, cz, y0, h, w, ang, axis, body, tip, core):
    """수정 한 개: 굵은 몸통 + 가는 끝 + 안쪽 밝은 심. ang 은 22.5 단위 기울기"""
    rot = {"angle": ang, "axis": axis, "origin": [cx, y0, cz]} if ang else None
    return [C([cx - w, y0, cz - w], [cx + w, y0 + h, cz + w], body, rot),
            C([cx - w * 0.55, y0 + h, cz - w * 0.55], [cx + w * 0.55, y0 + h + 2.2, cz + w * 0.55], tip, rot),
            C([cx - w * 0.3, y0 + 0.6, cz + w - 0.05], [cx + w * 0.3, y0 + h - 0.6, cz + w + 0.02], core, rot),
            C([cx - w * 0.2, y0 + h + 2.2, cz - w * 0.2], [cx + w * 0.2, y0 + h + 2.9, cz + w * 0.2], core, rot)]


ITEMS["moonstone"] = ({
    "crystal": ("#a9d8ff", "plain"), "crystal_dark": ("#6f9fe0", "plain"), "glow": ("#f4fbff", "plain"), "lilac": ("#c3b4ff", "plain"),
    "rock": ("#3f424b", "grain"), "rock_light": ("#5d616c", "grain"), "rock_dark": ("#2b2d33", "grain")},
    [C([4, 0.5, 4.5], [12, 2.6, 11.5], "rock"), C([3, 0.5, 6], [13, 2.0, 10], "rock_light"), C([5.5, 0.5, 3], [10.5, 2.2, 13], "rock_dark"),
     C([4.5, 2.6, 5.5], [9, 3.4, 10.5], "rock_light"), C([9, 2.6, 6.5], [11.5, 3.2, 9.5], "rock")]
    + _shard(8, 8, 3, 7.5, 1.5, 0, "x", "crystal", "glow", "glow")
    + _shard(5.6, 7.4, 2.8, 5.0, 1.1, 22.5, "z", "crystal_dark", "crystal", "glow")
    + _shard(10.4, 8.6, 2.8, 5.5, 1.15, -22.5, "z", "crystal", "lilac", "glow")
    + _shard(7.6, 5.6, 2.8, 4.2, 0.95, -22.5, "x", "lilac", "crystal", "glow")
    + _shard(8.6, 10.6, 2.8, 4.0, 0.9, 22.5, "x", "crystal_dark", "glow", "lilac")
    + ball(4.2, 3.4, 10.6, 0.45, "glow") + ball(11.8, 3.2, 5.0, 0.4, "glow") + ball(6.2, 3.3, 4.4, 0.35, "lilac"),
    [30, 45, 0])

# ---------------------------------------------------------------- 사냥 강화석 (월광석 20개를 갈아 만든 둥근 보석 + 놋쇠 띠 + 받침 + 앞면 사슴뿔 문양)
ITEMS["hunt_stone"] = ({
    "gem": ("#9cc9ff", "plain"), "gem_dark": ("#5f86d6", "plain"), "gem_lilac": ("#b9a6ff", "plain"), "glow": ("#f2f9ff", "plain"),
    "brass": ("#c99a3a", "plain"), "brass_dark": ("#8f6a24", "plain"), "bone": ("#efe2bf", "grain"), "leather": ("#6b4426", "grain")},
    # 받침 (놋쇠 잔)
    oct_y(8, 0, 8, 2.6, 0.5, 1.6, "brass_dark") + oct_y(8, 0, 8, 1.6, 1.6, 2.6, "brass")
    # 보석 몸통: 아래에서 위로 넓어졌다 좁아지는 팔각 단
    + oct_y(8, 0, 8, 2.4, 2.6, 3.8, "gem_dark") + oct_y(8, 0, 8, 3.4, 3.8, 5.6, "gem") + oct_y(8, 0, 8, 3.9, 5.6, 8.8, "gem")
    + oct_y(8, 0, 8, 3.3, 8.8, 10.8, "gem_lilac") + oct_y(8, 0, 8, 2.2, 10.8, 12.2, "gem") + oct_y(8, 0, 8, 1.1, 12.2, 13.0, "glow")
    # 가운데 놋쇠 띠 + 리벳
    + oct_y(8, 0, 8, 4.15, 6.6, 7.8, "brass")
    + ball(12.15, 7.2, 8, 0.45, "brass_dark") + ball(3.85, 7.2, 8, 0.45, "brass_dark") + ball(8, 7.2, 3.85, 0.45, "brass_dark")
    # 앞면(남쪽) 사슴뿔 문양
    + [C([7.6, 8.0, 11.75], [8.4, 10.2, 12.05], "bone"),
       C([6.2, 9.6, 11.6], [7.6, 10.2, 11.95], "bone"), C([6.0, 10.2, 11.5], [6.6, 11.4, 11.85], "bone"),
       C([8.4, 9.6, 11.6], [9.8, 10.2, 11.95], "bone"), C([9.4, 10.2, 11.5], [10.0, 11.4, 11.85], "bone"),
       C([7.0, 10.6, 11.4], [7.5, 11.2, 11.7], "bone"), C([8.5, 10.6, 11.4], [9.0, 11.2, 11.7], "bone")]
    # 빛나는 결 (보석 겉면에 살짝 나온 밝은 줄)
    + [C([5.0, 4.4, 4.9], [5.6, 6.2, 5.3], "glow"), C([10.6, 9.0, 5.2], [11.0, 10.4, 5.6], "glow"), C([4.4, 9.2, 9.8], [4.8, 10.2, 10.6], "glow")]
    # 묶은 가죽 끈 (뒤로 늘어짐)
    + [C([7.5, 6.9, 3.4], [8.5, 7.5, 3.85], "leather"), C([7.6, 4.2, 2.8], [8.4, 7.2, 3.3], "leather")]
    + ball(8, 4.0, 3.05, 0.5, "brass"),
    [30, 45, 0])

# ---------------------------------------------------------------- 포획 그물 (둘둘 만 그물 + 가죽 띠 + 추)
ITEMS["capture_dart"] = ({
    "rope": ("#c9b07a", "net"), "rope_dark": ("#9c8455", "net"), "brass": ("#c79a3a", "plain"), "strap": ("#6b4426", "grain"),
    "cord": ("#8a7046", "plain"), "tag": ("#e8dcc0", "plain"), "ink": ("#5a2a20", "plain")},
    oct_x(0, 8, 8, 3.2, 3, 13, "rope") + oct_x(0, 8, 8, 3.3, 5.6, 6.2, "rope_dark") + oct_x(0, 8, 8, 3.3, 9.8, 10.4, "rope_dark")
    + oct_x(0, 8, 8, 2.2, 2.6, 3, "rope_dark") + oct_x(0, 8, 8, 2.2, 13, 13.4, "rope_dark")
    + oct_x(0, 8, 8, 3.45, 4.2, 5, "strap") + oct_x(0, 8, 8, 3.45, 11, 11.8, "strap")
    + [C([4.2, 11.3, 7.3], [5, 11.9, 8.7], "brass"), C([11, 11.3, 7.3], [11.8, 11.9, 8.7], "brass")]
    + [C([2.2, 5.8, 4.2], [2.6, 7, 4.6], "cord"), C([13.4, 5.8, 11.4], [13.8, 7, 11.8], "cord"),
       C([2.2, 9, 11.4], [2.6, 10.2, 11.8], "cord"), C([13.4, 9, 4.2], [13.8, 10.2, 4.6], "cord")]
    + ball(2.4, 5.2, 4.4, 0.75, "brass") + ball(13.6, 5.2, 11.6, 0.75, "brass")
    + ball(2.4, 10.8, 11.6, 0.75, "brass") + ball(13.6, 10.8, 4.4, 0.75, "brass")
    + [C([7.2, 4.6, 11.2], [8.8, 5.8, 11.4], "tag"), C([7.6, 5, 11.4], [8.4, 5.4, 11.45], "ink")],
    [30, 45, 0])

# ---------------------------------------------------------------- 탈것 휘슬 (휘어진 뿔피리 + 놋쇠 + 가죽끈 + 깃털 장식)
ITEMS["mount_whistle"] = ({
    "bone": ("#e8dcc0", "grain"), "bone_dark": ("#bfae8a", "grain"), "brass": ("#c79a3a", "plain"), "hole": ("#2a2018", "plain"),
    "cord": ("#7a4f2c", "grain"), "bead": ("#3f8ab0", "plain"), "feather": ("#5a3b22", "feather"), "carve": ("#9c8a66", "plain")},
    oct_z(8, 8, 0, 0.75, 11.6, 13.4, "brass") + oct_z(8, 8, 0, 0.5, 13.4, 13.8, "hole")
    + oct_z(8, 8, 0, 1.0, 9.5, 11.6, "bone") + oct_z(8, 8.2, 0, 1.25, 7.5, 9.5, "bone")
    + oct_z(8, 8.5, 0, 1.5, 5.5, 7.5, "bone_dark") + oct_z(8, 8.9, 0, 1.8, 3.6, 5.5, "bone")
    + oct_z(8, 9.4, 0, 2.2, 2, 3.6, "bone") + oct_z(8, 9.4, 0, 1.8, 1.8, 2, "hole")
    + oct_z(8, 8.2, 0, 1.32, 8.2, 8.6, "carve") + oct_z(8, 8.9, 0, 1.88, 4.4, 4.8, "carve") + oct_z(8, 9.4, 0, 2.3, 3.3, 3.6, "brass")
    + [C([7.7, 9.3, 9.6], [8.3, 11, 10.2], "cord"), C([7.7, 11, 5.4], [8.3, 11.6, 10.2], "cord"), C([7.7, 10.3, 5.4], [8.3, 11, 6]  , "cord"),
       C([7.7, 11.6, 7.4], [8.3, 13.4, 8], "cord")]
    + ball(8, 9.8, 5.7, 0.6, "bead")
    + [C([7.8, 4, 5.4], [8.2, 7, 5.8], "cord"), C([7.2, 2.2, 5.2], [8.8, 4.2, 6], "feather"), C([7.4, 1, 5.3], [8.6, 2.2, 5.9], "feather")],
    [30, 45, 0])

# ---------------------------------------------------------------- 동물별 휘슬 (woodhaven:whistle_<종>, 플러그인이 휘슬 종류에 맞춰 모양을 바꾼다)
def _horn(main, dark, mouth="brass"):
    """뿔피리 몸통: 입구(z 큼) → 벌어진 끝(z 작음), 위로 살짝 휜다"""
    return (oct_z(8, 8, 0, 0.75, 11.6, 13.4, mouth) + oct_z(8, 8, 0, 0.5, 13.4, 13.8, "hole")
            + oct_z(8, 8, 0, 1.0, 9.5, 11.6, main) + oct_z(8, 8.2, 0, 1.25, 7.5, 9.5, main)
            + oct_z(8, 8.5, 0, 1.5, 5.5, 7.5, dark) + oct_z(8, 8.9, 0, 1.8, 3.6, 5.5, main)
            + oct_z(8, 9.4, 0, 2.2, 2, 3.6, main) + oct_z(8, 9.4, 0, 1.8, 1.8, 2, "hole"))


def _cord(bead):
    return ([C([7.7, 9.3, 9.6], [8.3, 11, 10.2], "cord"), C([7.7, 11, 5.4], [8.3, 11.6, 10.2], "cord"), C([7.7, 10.3, 5.4], [8.3, 11, 6], "cord"),
             C([7.8, 4, 5.4], [8.2, 7, 5.8], "cord")] + ball(8, 9.8, 5.7, 0.6, bead))


_W = {"brass": ("#c79a3a", "plain"), "hole": ("#2a2018", "plain"), "cord": ("#7a4f2c", "grain")}
# 사슴: 사슴뿔 뿔피리 + 위로 뻗은 작은 가지뿔 + 초록 구슬 + 아래 사슴 털 술
ITEMS["whistle_deer"] = (_W | {"antler": ("#d9c79a", "grain"), "antler_dark": ("#a88c5c", "grain"), "tip": ("#efe4c4", "plain"),
                               "bead": ("#4f9a4a", "plain"), "fur": ("#9a6a3c", "fur")},
    _horn("antler", "antler_dark") + _cord("bead")
    + stack(7.6, 10.6, 3.0, 8.4, 11.6, 3.8, "antler", 3, dy=1.0, dz=-0.3, shrink=0.05) + [C([7.7, 13.6, 2.0], [8.3, 14.6, 2.6], "tip")]
    + stack(7.6, 9.9, 6.6, 8.4, 10.8, 7.4, "antler", 2, dy=1.0, dz=0.3) + [C([7.7, 11.8, 7.2], [8.3, 12.6, 7.8], "tip")]
    + [C([7.3, 2.0, 5.1], [8.7, 4.0, 6.1], "fur"), C([7.5, 1.0, 5.3], [8.5, 2.0, 5.9], "fur")],
    [30, 45, 0])
# 멧돼지: 크게 휜 상아 엄니 + 검은 털 감개 + 쇠 띠 + 붉은 구슬
ITEMS["whistle_boar"] = (_W | {"tusk": ("#f1ead6", "grain"), "tusk_dark": ("#d8cba8", "grain"), "bristle": ("#2a1d14", "fur"),
                               "iron": ("#6e737a", "plain"), "bead": ("#b8352d", "plain")},
    _horn("tusk", "tusk_dark", "iron")
    + oct_z(8, 8.5, 0, 1.6, 6.2, 7.2, "bristle") + oct_z(8, 8.95, 0, 1.9, 4.4, 4.9, "iron") + _cord("bead")
    + [C([7.3, 2.0, 5.1], [8.7, 4.0, 6.1], "bristle")],
    [30, 45, 0])
# 늑대: 뼈 피리 + 회색 털 감개 + 매달린 송곳니 + 파란 구슬
ITEMS["whistle_wolf"] = (_W | {"bone": ("#e8dcc0", "grain"), "bone_dark": ("#bfae8a", "grain"), "fur": ("#7d7b77", "grizzle"),
                               "fang": ("#f4eee0", "plain"), "bead": ("#3f8ab0", "plain")},
    _horn("bone", "bone_dark") + oct_z(8, 8.2, 0, 1.45, 8.0, 9.2, "fur") + oct_z(8, 9.4, 0, 2.35, 2.6, 3.2, "fur") + _cord("bead")
    + [C([7.6, 2.6, 5.2], [8.4, 4.0, 6.0], "fang"), C([7.75, 1.6, 5.35], [8.25, 2.6, 5.85], "fang")],
    [30, 45, 0])
# 독수리: 놋쇠 호루라기 + 갈색·흰 깃털 둘 + 금 구슬
ITEMS["whistle_eagle"] = (_W | {"metal": ("#c99a3a", "plain"), "metal_dark": ("#9a7428", "plain"), "feather": ("#5a3b22", "feather"),
                                "feather_w": ("#efe8dc", "feather"), "bead": ("#e8c14a", "plain")},
    _horn("metal", "metal_dark") + _cord("bead")
    + [C([7.6, 1.6, 5.0], [8.4, 4.0, 5.4], "feather"), C([7.5, 0.4, 5.05], [8.5, 1.6, 5.35], "feather_w"),
       C([7.3, 2.0, 5.8], [8.1, 4.2, 6.2], "feather"), C([7.2, 0.9, 5.85], [8.0, 2.0, 6.15], "feather_w")],
    [30, 45, 0])
# 상어: 소라 껍데기 나팔 (나선 띠) + 매달린 상어 이빨 + 청록 구슬
ITEMS["whistle_shark"] = (_W | {"shell": ("#f0d7c0", "grain"), "shell_dark": ("#d98f6a", "scale"), "tooth": ("#f7f5ee", "plain"),
                                "bead": ("#2ec4c0", "plain")},
    _horn("shell", "shell_dark", "shell_dark")
    + oct_z(8, 8.2, 0, 1.32, 8.2, 8.7, "shell_dark") + oct_z(8, 8.9, 0, 1.88, 4.2, 4.7, "shell_dark") + oct_z(8, 9.4, 0, 2.3, 2.6, 3.0, "shell_dark")
    + [C([7.5, 10.9, 3.0], [8.5, 11.9, 4.0], "shell"), C([7.7, 11.9, 3.2], [8.3, 12.5, 3.8], "shell_dark")] + _cord("bead")
    + [C([7.3, 2.6, 5.2], [8.7, 4.0, 5.8], "tooth"), C([7.6, 1.6, 5.3], [8.4, 2.6, 5.7], "tooth")],
    [30, 45, 0])

# ---------------------------------------------------------------- 포획총 제작대
_TABLE = {"plank": ("#8a5a32", "grain"), "plank_dark": ("#64401f", "grain"), "metal": ("#3c4146", "plain"), "olive": ("#5d6b3a", "scale"),
          "rope": ("#c9b07a", "net"), "brass": ("#c79a3a", "plain"), "leather": ("#7d5232", "plain"), "antler": ("#d9c79a", "grain"),
          "seam": ("#4a2e15", "plain"), "steel": ("#8a9096", "plain"), "flame": ("#ffc94a", "plain"), "glass": ("#cfe8f0", "plain")}
ITEMS["capture_table"] = (_TABLE,
    # 상판(널 4장 + 이음매)과 다리·가새
    [C([0, 10, 1], [16, 12, 15], "plank")] + [C([0.01, 11.6, z], [15.99, 12.05, z + 0.25], "seam") for z in (4.4, 7.9, 11.4)]
    + [C([0.6, 0, 1.6], [2.6, 10, 3.6], "plank_dark"), C([13.4, 0, 1.6], [15.4, 10, 3.6], "plank_dark"),
       C([0.6, 0, 12.4], [2.6, 10, 14.4], "plank_dark"), C([13.4, 0, 12.4], [15.4, 10, 14.4], "plank_dark"),
       C([1, 2.5, 3.6], [2.2, 3.5, 12.4], "plank_dark"), C([13.8, 2.5, 3.6], [15, 3.5, 12.4], "plank_dark"),
       C([2.6, 8.6, 1.8], [13.4, 10, 2.6], "plank_dark"),
       # 서랍 + 손잡이
       C([4, 8.8, 1.4], [12, 9.9, 1.8], "plank"), C([7.2, 9.1, 1.1], [8.8, 9.5, 1.4], "brass"),
       # 아래 선반 + 그물 뭉치 + 밧줄 사리 + 가죽 두루마리
       C([2.6, 3, 3.6], [13.4, 4, 12.4], "plank")]
    + oct_x(0, 6, 7, 2, 3.4, 9, "rope") + oct_y(11.4, 0, 9.5, 1.6, 4, 5.4, "rope") + oct_y(11.4, 0, 9.5, 0.7, 4, 5.45, "seam")
    + oct_x(0, 4.9, 5, 0.9, 9.6, 13, "leather")
    # 상판 위: 그물총(누워 있음), 바이스, 공구, 그물 뭉치
    + oct_z(4.5, 13.2, 0, 1.1, 2.5, 10, "olive") + [C([3.5, 12, 9.5], [5.5, 13.8, 13], "metal"), C([3.9, 12, 13], [5.1, 13, 14.6], "plank_dark")]
    + [C([10, 12, 2.2], [13, 13, 4.2], "metal"), C([10.8, 13, 2.4], [12.2, 14.6, 4], "steel"), C([12.6, 13.4, 3], [14.8, 13.8, 3.4], "steel"),
       C([8, 12, 11], [9.2, 12.6, 14], "plank_dark"), C([7.8, 12, 13.6], [9.4, 13.4, 14.2], "steel")]
    + ball(11.5, 13.2, 9, 1.2, "rope")
    # 뒤판 + 걸린 그물(격자) + 뿔 장식 + 등불
    + [C([0.5, 12, 14.4], [15.5, 21, 15], "plank_dark"), C([0.3, 20.6, 14.2], [15.7, 21.4, 15.2], "plank")]
    + [C([2 + i * 2.4, 13.5, 14.15], [2.35 + i * 2.4, 19.5, 14.4], "rope") for i in range(6)]
    + [C([2, 13.5 + j * 1.5, 14.15], [14.4, 13.85 + j * 1.5, 14.4], "rope") for j in range(5)]
    + [C([6.4, 21.4, 14.2], [9.6, 22.4, 15], "plank"),
       C([5.6, 22.4, 14.4], [6.4, 25, 14.9], "antler"), C([9.6, 22.4, 14.4], [10.4, 25, 14.9], "antler"),
       C([4, 24, 14.4], [5.6, 24.7, 14.9], "antler"), C([10.4, 24, 14.4], [12, 24.7, 14.9], "antler"),
       C([3.4, 24.7, 14.4], [4.1, 26, 14.9], "antler"), C([11.9, 24.7, 14.4], [12.6, 26, 14.9], "antler"),
       C([14.2, 17, 13.2], [14.6, 20.6, 14.2], "metal"), C([13.6, 15, 12.6], [15.2, 17, 14.2], "glass"),
       C([14, 15.4, 13], [14.8, 16.6, 13.8], "flame")],
    [30, 225, 0])

# ---------------------------------------------------------------- 포획총 강화대
ITEMS["hunt_upgrade_table"] = ({
    "stone": ("#7d7d7d", "scale"), "stone_dark": ("#5a5a5a", "scale"), "iron": ("#4a4f55", "plain"), "iron_light": ("#8a9096", "plain"),
    "wood": ("#7a4f2c", "grain"), "wheel": ("#a59f94", "scale"), "tusk": ("#f1ead6", "grain"), "feather": ("#5a3b22", "feather"),
    "water": ("#3f76e4", "plain"), "mortar": ("#9a9a92", "plain"), "ember": ("#ff8a2a", "plain"), "coal": ("#2a2a2a", "plain")},
    # 돌 받침(벽돌 줄눈) + 위 판
    [C([0, 0, 1], [16, 8, 15], "stone")]
    + [C([-0.01, y, 1], [16.01, y + 0.25, 15], "mortar") for y in (2.6, 5.3)]
    + [C([x, 0, 0.99], [x + 0.25, 8, 1.01], "mortar") for x in (4, 9, 13)]
    + [C([0.5, 8, 1.5], [15.5, 9, 14.5], "stone_dark")]
    # 모루: 받침발·허리·몸·면·뿔·꼬리
    + [C([2.6, 9, 3.6], [10.4, 10, 12.4], "iron"), C([3.6, 10, 5], [9.4, 12, 11], "iron"), C([3, 12, 3.6], [10, 14, 12.4], "iron"),
       C([2.2, 14, 3], [10.8, 15.6, 13], "iron_light"), C([10.8, 14.2, 6.2], [12.6, 15.4, 9.8], "iron_light"),
       C([12.6, 14.5, 7], [13.8, 15.2, 9], "iron_light"), C([0.8, 14.4, 6], [2.2, 15.4, 10], "iron"),
       C([3.6, 15.6, 6.8], [7.6, 16.2, 9.2], "iron_light")]
    # 숫돌 바퀴 + 틀 + 손잡이
    + [C([11.2, 9, 3], [15.2, 10, 13], "wood"), C([11.4, 10, 4], [12, 15, 5], "wood"), C([11.4, 10, 11], [12, 15, 12], "wood")]
    + oct_x(0, 14, 8, 3.6, 12.2, 14.6, "wheel") + oct_x(0, 14, 8, 1, 11.6, 15.2, "iron")
    + [C([15.2, 13.6, 7.6], [15.8, 17, 8.4], "iron"), C([15.8, 16.4, 7.6], [17.2, 17, 8.4], "wood")]
    # 물통 + 망치 + 숯불 화로 + 전리품
    + oct_y(1.8, 0, 2.6, 1.5, 9, 11.5, "wood") + oct_y(1.8, 0, 2.6, 1.15, 11, 11.4, "water")
    + [C([4.5, 15.6, 11.5], [9.5, 16.4, 12.3], "wood"), C([8.6, 15.6, 10.6], [10.2, 17.2, 13.2], "iron")]
    + [C([12.6, 9, 12.6], [15.4, 10.4, 14.6], "iron"), C([12.9, 10.4, 12.9], [15.1, 10.8, 14.3], "coal"),
       C([13.3, 10.8, 13.2], [14.7, 11.1, 14], "ember")]
    + [C([0.8, 9, 13], [3, 10.2, 14.8], "tusk"), C([1.2, 10.2, 13.4], [2.8, 11.6, 14.4], "tusk"), C([1.6, 11.6, 13.6], [2.6, 12.6, 14.2], "tusk"),
       C([5.4, 9, 13.2], [9.6, 9.6, 14.8], "feather"), C([6, 9.6, 13.4], [9, 9.9, 14.6], "feather")],
    [30, 225, 0])


def material(name, pal, cubes):
    ITEMS[name] = (pal, cubes, [30, 45, 0])


def hide(fur, edge, extra=None, kind="fur"):
    """펼친 가죽: 물결치는 가장자리 + 다리 자리 4개 + 가운데 등줄 + 털 뭉치"""
    pal = {"hide": (fur, kind), "edge": (edge, "fur"), "inner": ("#d9b896", "plain"), "back": (extra or fur, kind)}
    cubes = [C([3, 7.6, 3], [13, 8.4, 13], "hide"), C([2.2, 7.65, 4.5], [3, 8.35, 11.5], "hide"), C([13, 7.65, 4.5], [13.8, 8.35, 11.5], "hide"),
             C([4.5, 7.65, 2.2], [11.5, 8.35, 3], "hide"), C([4.5, 7.65, 13], [11.5, 8.35, 13.8], "hide"),
             C([1, 7.7, 1.6], [3.4, 8.3, 4], "hide"), C([12.6, 7.7, 1.6], [15, 8.3, 4], "hide"),
             C([1, 7.7, 12], [3.4, 8.3, 14.4], "hide"), C([12.6, 7.7, 12], [15, 8.3, 14.4], "hide"),
             C([6.8, 8.4, 3], [9.2, 8.8, 13], "back"), C([3.2, 7.5, 3.2], [12.8, 7.6, 12.8], "inner"),
             C([1.8, 7.75, 1.2], [2.6, 8.25, 2], "edge"), C([13.4, 7.75, 1.2], [14.2, 8.25, 2], "edge"),
             C([1.8, 7.75, 14], [2.6, 8.25, 14.8], "edge"), C([13.4, 7.75, 14], [14.2, 8.25, 14.8], "edge"),
             C([6.4, 7.7, 0.6], [9.6, 8.5, 2.4], "hide"), C([7.2, 7.7, 13.6], [8.8, 8.3, 15.6], "edge"),
             C([4.5, 8.4, 5], [5.5, 8.7, 6], "edge"), C([10.5, 8.4, 9], [11.5, 8.7, 10], "edge"), C([5, 8.4, 10], [6, 8.7, 11], "edge")]
    return pal, cubes


material("deer_hide", *hide("#9a6a3c", "#d8b88a", "#7d5530"))
material("boar_hide", *hide("#4a3527", "#1f1510", "#1c130e"))
_wp = hide("#7d7b77", "#d8d3c8", "#4a4847", "grizzle")
material("wolf_pelt", _wp[0] | {"dark": ("#38393b", "grizzle"), "eye": ("#e0a52a", "plain")},
         _wp[1] + [C([5.8, 7.6, -1], [10.2, 9.2, 1.4], "hide"), C([6.6, 7.6, -2.6], [9.4, 8.6, -1], "edge"),
                   C([5.6, 9.2, 0], [6.8, 10.6, 1], "dark"), C([9.2, 9.2, 0], [10.4, 10.6, 1], "dark"),
                   C([6.2, 8.9, -0.9], [7, 9.3, -0.7], "eye"), C([9, 8.9, -0.9], [9.8, 9.3, -0.7], "eye")])


def antler(main, tip, base, gold=None):
    pal = {"antler": (main, "grain"), "tip": (tip, "plain"), "base": (base, "grain"), "gold": (gold or base, "plain")}
    cubes = (oct_y(8, 0, 8, 1.3, 0.5, 2.6, "base") + oct_y(8, 0, 8, 1.4, 2.6, 3.1, "gold" if gold else "base")
             + stack(7.2, 3, 7.2, 8.8, 5, 8.8, "antler", 3, dy=2, dz=-0.4, shrink=0.08)
             + stack(7.4, 9, 6, 8.6, 11, 7.2, "antler", 3, dy=2, dz=-0.5, dx=0.2, shrink=0.05)
             + [C([8.2, 15, 4.4], [9.2, 17, 5.4], "tip")]
             + stack(8.8, 6, 7.4, 10.2, 7, 8.4, "antler", 3, dx=1.2, dy=0.8)
             + [C([12.4, 8.4, 7.5], [13.2, 10.6, 8.3], "tip")]
             + stack(5.4, 9.5, 7, 7.4, 10.5, 8, "antler", 2, dx=-1.6, dy=0.6) + [C([3.6, 11, 7.1], [4.4, 13.4, 7.9], "tip")]
             + [C([8.8, 12, 5.8], [11, 12.8, 6.6], "antler"), C([10.6, 12.8, 5.8], [11.4, 14.6, 6.6], "tip")])
    return pal, cubes


material("deer_antler", *antler("#d9c79a", "#efe4c4", "#8a6a44"))
material("white_antler", *antler("#f6f2ea", "#ffffff", "#c9a65a", "#e8c14a"))


def tusk(color, root, big=False):
    pal = {"tusk": (color, "grain"), "root": (root, "grain"), "ring": ("#c9a65a", "plain"), "tip": ("#fffbea", "plain")}
    r = 1.5 if big else 1.2
    cubes = oct_y(8, 0, 9, r + 0.4, 1, 3.2, "root") + ([C([6.2, 3.2, 7.2], [9.8, 3.7, 10.8], "ring")] if big else [])
    y, z = 3.2, 9.0
    for i in range(7 if big else 6):
        rr = r * (1 - i * 0.12)
        cubes += oct_y(8, 0, z, rr, y, y + 1.8, "tusk")
        y += 1.6
        z -= 0.45 + i * 0.18
    cubes += [C([7.6, y, z - 0.4], [8.4, y + 0.9, z + 0.4], "tip")]
    return pal, cubes


material("boar_tusk", *tusk("#f1ead6", "#8a6a44"))
material("king_tusk", *tusk("#f6ecc8", "#c9a65a", True))


def fang(color, gum, dark=False):
    pal = {"fang": (color, "grain"), "gum": (gum, "plain"), "root": ("#bfb49a", "grain"), "cord": ("#5a3820", "plain"), "bead": ("#b8352d" if dark else "#3f8ab0", "plain")}
    cubes = oct_y(8, 0, 8, 1.3, 9.5, 11.5, "gum") + oct_y(8, 0, 8, 0.9, 11.5, 12.6, "root")
    y, r = 9.5, 1.15
    for i in range(5):
        cubes += oct_y(8, 0, 8 - i * 0.18, r, y - 1.4, y, "fang")
        y -= 1.4
        r *= 0.78
    cubes += [C([7.85, 12.6, 7.85], [8.15, 14.4, 8.15], "cord"), C([4, 14.2, 7.85], [12, 14.5, 8.15], "cord")]
    cubes += ball(4.2, 14.35, 8, 0.6, "bead") + ball(11.8, 14.35, 8, 0.6, "bead")
    return pal, cubes


material("wolf_fang", *fang("#efe7d2", "#7a2d33"))
material("alpha_fang", *fang("#d9d2c0", "#2a1414", True))


def tooth(color, root, big=False):
    pal = {"tooth": (color, "grain"), "root": (root, "plain"), "edge": ("#d8d2bc", "plain")}
    w0, h = (4, 2) if big else (3, 1.6)
    cubes = [C([8 - w0, 11, 7], [8 + w0, 13.4 if big else 12.8, 9], "root")]
    y, w = 11, w0
    for i in range(6 if big else 5):
        cubes.append(C([8 - w, y - h, 7.15], [8 + w, y, 8.85], "tooth"))
        cubes += [C([8 - w - 0.25, y - h + 0.3, 7.6], [8 - w, y - 0.3, 8.4], "edge"), C([8 + w, y - h + 0.3, 7.6], [8 + w + 0.25, y - 0.3, 8.4], "edge")]
        y -= h
        w *= 0.72
    return pal, cubes


material("shark_tooth", *tooth("#f7f5ee", "#c9c2b0"))
material("megalodon_tooth", *tooth("#f2ead0", "#e8c14a", True))


def feather(vane, shaft, tip, gold=False):
    pal = {"vane": (vane, "feather"), "shaft": (shaft, "plain"), "tip": (tip, "feather"), "down": ("#e8dcc0" if not gold else "#fff6d8", "fur")}
    cubes = [C([7.75, 0.5, 7.75], [8.25, 15.5, 8.25], "shaft"), C([7.4, 0.5, 7.4], [8.6, 2, 8.6], "down")]
    for i, (y0, y1, w) in enumerate([(2, 4, 1.4), (4, 6, 2.0), (6, 8, 2.3), (8, 10, 2.3), (10, 12, 2.0), (12, 13.6, 1.5)]):
        cubes += [C([8.25, y0, 7.85], [8.25 + w, y1, 8.15], "vane" if i % 2 == 0 else "tip" if i == 5 else "vane"),
                  C([7.75 - w * 0.85, y0 + 0.3, 7.85], [7.75, y1 + 0.3, 8.15], "vane")]
    cubes += [C([8.25, 13.6, 7.85], [9.2, 15, 8.15], "tip"), C([7, 13.9, 7.85], [7.75, 15.2, 8.15], "tip"),
              C([8.25, 7.2, 7.84], [10.5, 7.5, 8.16], "tip"), C([5.8, 9.6, 7.84], [7.75, 9.9, 8.16], "tip")]
    return pal, cubes


material("eagle_feather", *feather("#5a3b22", "#e8dcc0", "#2a1a0e"))
material("golden_feather", *feather("#e8b42c", "#fff3c4", "#fff1a8", True))
material("eagle_talon", {"claw": ("#1a1a1a", "plain"), "toe": ("#e2b23a", "scale"), "leg": ("#d8a830", "scale"), "feather": ("#5a3b22", "feather")},
         oct_y(8, 0, 8, 1.4, 9, 13, "leg") + oct_y(8, 0, 8, 1.8, 12.5, 14.5, "feather")
         + stack(7.3, 7.6, 6.6, 8.7, 9, 8, "toe", 3, dz=-1.3, dy=-0.5) + stack(7.5, 6.2, 2.8, 8.5, 7.2, 3.8, "claw", 3, dy=-0.9, dz=-0.3, shrink=0.12)
         + stack(8.6, 7.6, 7.3, 10, 9, 8.7, "toe", 3, dx=1.2, dy=-0.5) + stack(12, 6.2, 7.5, 13, 7.2, 8.5, "claw", 3, dy=-0.9, dx=0.3, shrink=0.12)
         + stack(6, 7.6, 7.3, 7.4, 9, 8.7, "toe", 3, dx=-1.2, dy=-0.5) + stack(3, 6.2, 7.5, 4, 7.2, 8.5, "claw", 3, dy=-0.9, dx=-0.3, shrink=0.12)
         + stack(7.3, 7.8, 9, 8.7, 9, 10.4, "toe", 2, dz=1.2, dy=-0.5) + stack(7.5, 6.6, 11.6, 8.5, 7.6, 12.6, "claw", 2, dy=-0.9, shrink=0.1))
material("shark_fin", {"fin": ("#4d6577", "scale"), "tip": ("#33434f", "plain"), "flesh": ("#d9a3a0", "plain"), "belly": ("#e6ecef", "plain"),
                       "scar": ("#8a9aa6", "plain")},
         [C([2.5, 1.5, 7.2], [13.5, 2.6, 8.8], "flesh"), C([2.8, 2.6, 7.3], [13.2, 3, 8.7], "belly")]
         + stack(3, 3, 7.3, 13, 4.6, 8.7, "fin", 6, dx=1.05, dy=1.6, shrink=0)
         + [C([9.5, 12.6, 7.4], [12.6, 14.2, 8.6], "tip"), C([11.2, 14.2, 7.5], [13, 15, 8.5], "tip"),
            C([6, 6, 7.25], [9, 6.3, 8.75], "scar"), C([8, 8.5, 7.25], [10.5, 8.8, 8.75], "scar")])


# ------------------------------------------------------------ 텍스처·저장

def texture(pal, seed):
    img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    rnd = random.Random(seed)
    slots = {}
    for i, (name, (hexc, kind)) in enumerate(pal.items()):
        cx, cy = (i % 8) * 8, (i // 8) * 8
        r, g, b = int(hexc[1:3], 16), int(hexc[3:5], 16), int(hexc[5:7], 16)
        for y in range(8):
            for x in range(8):
                j = rnd.randint(-5, 5)
                if kind == "fur":
                    j += 9 if (x + (y // 2)) % 3 == 0 else (-7 if (x * 2 + y) % 5 == 0 else 0)
                elif kind == "grizzle":
                    q = rnd.random()
                    j += 28 if q < 0.16 else (-26 if q < 0.32 else 0)
                elif kind == "feather":
                    j += 10 if y % 3 == 0 else (-8 if y % 3 == 2 else 0)
                elif kind == "scale":
                    j += 8 if (x + y) % 2 == 0 else -4
                elif kind == "grain":
                    j += 10 if y % 2 == 0 else -6
                elif kind == "net":  # 그물코: 격자 줄은 밝게, 칸은 어둡게
                    j += 14 if (x % 3 == 0 or y % 3 == 0) else -34
                else:
                    j //= 2
                img.putpixel((cx + x, cy + y), (max(0, min(255, r + j)), max(0, min(255, g + j)), max(0, min(255, b + j)), 255))
        slots[name] = (i % 8, i // 8)
    return img, slots


def build(key):
    pal, cubes, gui_rot = ITEMS[key]
    out = HERE / key
    out.mkdir(parents=True, exist_ok=True)
    img, slots = texture(pal, sum(map(ord, key)))
    img.save(out / f"{key}.png")
    elements = []
    for f, t, col, rot in cubes:
        assert all(a < b for a, b in zip(f, t)), (key, f, t)
        assert all(-16 <= v <= 32 for v in list(f) + list(t)), (key, f, t)
        c, r = slots[col]
        uv = [c * 2, r * 2, c * 2 + 2, r * 2 + 2]
        e = {"from": f, "to": t, "faces": {d: {"uv": uv, "texture": "#0"} for d in ("north", "south", "east", "west", "up", "down")}}
        if rot:
            e["rotation"] = rot
        elements.append(e)
    model = {"credit": "woodhaven hunt_items.py", "texture_size": [64, 64],
             "textures": {"0": f"woodhaven:skills/{key}", "particle": f"woodhaven:skills/{key}"},
             "elements": elements,
             "groups": [{"name": key, "origin": [8, 8, 8], "color": 0, "children": list(range(len(elements)))}],
             "display": {"gui": {"rotation": gui_rot, "translation": [0, 0, 0], "scale": [0.6, 0.6, 0.6]}}}
    (out / f"{key}.json").write_text(json.dumps(model, indent=1), encoding="utf-8")
    return len(elements)


if __name__ == "__main__":
    print({k: build(k) for k in ITEMS})
