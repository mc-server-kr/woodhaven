"""사용자 3D 모델(woodhaven_item_collection_v1: models/items/<원본ID>/<원본ID>.json·png)을 팩에 넣는다.
원본 ID 와 플러그인 아이템 ID 가 다른 것은 MAP 으로 잇는다. 모델 파일에는 1인칭 display 가 없어서 여기서 채운다
(인게임 손 위치는 검증 전이라 값은 초기값 — 어긋나면 FP_* 상수만 고치면 된다)."""
import json
from pathlib import Path

HERE = Path(__file__).parent / "models" / "items"

# 원본 ID → 플러그인 아이템 ID
MAP = {
    "root_key_normal": "key_root_1", "root_key_hard": "key_root_2", "root_key_hell": "key_root_3",
    "frost_key_normal": "key_frost_1", "frost_key_hard": "key_frost_2", "frost_key_hell": "key_frost_3",
    # 보스별 강화석 (구간: 고목 1~3, 서리 4~6, 마녀 7~9). 범용 upgrade_stone_* 는 서버 아이템이 아니라서 등록하지 않는다
    "root_upgrade_stone_low": "enhance_stone_1", "root_upgrade_stone_mid": "enhance_stone_2", "root_upgrade_stone_high": "enhance_stone_3",
    "frost_upgrade_stone_low": "enhance_stone_4", "frost_upgrade_stone_mid": "enhance_stone_5", "frost_upgrade_stone_high": "enhance_stone_6",
    "witch_upgrade_stone_low": "enhance_stone_7", "witch_upgrade_stone_mid": "enhance_stone_8", "witch_upgrade_stone_high": "enhance_stone_9",
    # 달빛 마녀: 열쇠 3종, 재료 4종
    "witch_key_normal": "key_moon_1", "witch_key_hard": "key_moon_2", "witch_key_hell": "key_moon_3",
    "witch_arcane_crystal": "boss_moon_dust", "witch_key_fragment": "shard_moon", "witch_essence": "essence_moon", "witch_relic": "relic_moon",
    # 불 보스 이그니스: 열쇠 3종, 재료 4종(불꽃 심장·열쇠 조각·정수·유물), 강화석 3종 (불 구간 +31~+40)
    "ignis_key_normal": "key_fire_1", "ignis_key_hard": "key_fire_2", "ignis_key_hell": "key_fire_3",
    "ignis_flame_heart": "boss_ember_heart", "ignis_key_fragment": "shard_fire", "ignis_essence": "essence_fire", "ignis_relic": "relic_fire",
    "ignis_upgrade_stone_low": "enhance_stone_10", "ignis_upgrade_stone_mid": "enhance_stone_11", "ignis_upgrade_stone_high": "enhance_stone_12",
    # 고목·서리 유물, 탄약, 램프
    "root_relic": "relic_root", "frost_relic": "relic_frost",
    "pistol_ammo": "pistol_ammo", "rifle_ammo": "rifle_ammo", "shotgun_shell": "shotgun_shell",
    "life_lamp": "life_lamp", "combat_lamp": "combat_lamp",
    "frost_crystal": "boss_frost_crystal", "ancient_heartwood": "boss_heartwood",
    "root_key_fragment": "shard_root", "frost_key_fragment": "shard_frost",
    "root_essence": "essence_root", "frost_essence": "essence_frost",
    "pistol": "pistol", "revolver": "revolver", "assault_rifle": "assault_rifle", "shotgun": "shotgun",
    "sniper_rifle": "sniper", "hunting_rifle": "hunting_rifle",
    "forest_warden_sword": "forest_sword", "lumberjack_greataxe": "woodsman_greataxe", "lakeside_harpoon": "lake_harpoon",
    "blacksmith_hammer": "smith_hammer", "frost_dagger": "frost_dagger", "moonlight_rapier": "moonlight_rapier",
    "wolf_fang_machete": "wolf_machete", "steel_greatsword": "steel_claymore", "shadow_dagger": "shadow_dagger",
    "storm_harpoon": "storm_harpoon",
    # 수렵 섬 (hunt_items.py 가 만든다): 그물총·포획 그물·휘슬·제작대 2종·사냥 재료 10종·희귀 전리품 5종
    "capture_gun": "capture_gun",
    "hunter_gun": "hunter_gun",
    "hunter_ammo": "hunter_ammo",
    "moonstone": "moonstone",
    "hunt_stone": "hunt_stone",
    "moonstone_ore": "moonstone_ore",   # 월광석 광석 블록 겉모양 (moonstone_ore.py, HuntMine 이 광맥 칸에 겹쳐 놓는다)
    "capture_dart": "capture_dart",
    "mount_whistle": "mount_whistle",
    "whistle_deer": "whistle_deer",
    "whistle_boar": "whistle_boar",
    "whistle_wolf": "whistle_wolf",
    "whistle_eagle": "whistle_eagle",
    "whistle_shark": "whistle_shark",
    "capture_table": "capture_table",
    "hunt_upgrade_table": "hunt_upgrade_table",
    "deer_hide": "deer_hide",
    "boar_hide": "boar_hide",
    "wolf_pelt": "wolf_pelt",
    "deer_antler": "deer_antler",
    "white_antler": "white_antler",
    "boar_tusk": "boar_tusk",
    "king_tusk": "king_tusk",
    "wolf_fang": "wolf_fang",
    "alpha_fang": "alpha_fang",
    "shark_tooth": "shark_tooth",
    "megalodon_tooth": "megalodon_tooth",
    "eagle_feather": "eagle_feather",
    "golden_feather": "golden_feather",
    "eagle_talon": "eagle_talon",
    "shark_fin": "shark_fin",
    # 물 보스 나르가스 (naga_items.py 가 models/naga_items/<이름>/ 에 만든다): 열쇠 3종, 재료 4종, 강화석 3종 (물 구간 +41~+50)
    "naga_key_normal": "key_water_1", "naga_key_hard": "key_water_2", "naga_key_hell": "key_water_3",
    "naga_key_fragment": "shard_water", "naga_scale": "boss_nargas_scale", "naga_essence": "essence_water", "naga_relic": "relic_water",
    "naga_stone_low": "enhance_stone_13", "naga_stone_mid": "enhance_stone_14", "naga_stone_high": "enhance_stone_15",
}
NAGA = Path(__file__).parent / "models" / "naga_items"
GUNS = {"pistol", "revolver", "assault_rifle", "shotgun", "sniper_rifle", "hunting_rifle", "capture_gun", "hunter_gun"}
MELEE = {"forest_warden_sword", "lumberjack_greataxe", "lakeside_harpoon", "blacksmith_hammer", "frost_dagger",
         "moonlight_rapier", "wolf_fang_machete", "steel_greatsword", "shadow_dagger", "storm_harpoon"}

GRIP = (8, 6, 13)          # 총 손잡이 기준 (모델 중심 8,8,8 에서 (0,-2,+5))
GUN_FP = [1.5, 2.8, -1.5]  # 1인칭 손 기준 위치 (guns3d.py 와 같은 값)
# 우클릭 조준(견착): 모델의 조준점(x=8 고정, y, z)이 화면 정중앙(시선 축)에 오도록 display 이동값을 계산한다.
# 1인칭에서 오른손 기준점은 카메라 기준 (오른쪽 0.56, 아래 0.52, 앞 0.72)블록이고 모델 중심(8,8,8)이 그 위치에 놓이므로
#   tx = -0.56*16 - s*(8-8),  ty = 0.52*16 - s*(y-8),  tz = 0  (단위 1/16 블록, s = 크기)
HAND_X, HAND_Y = 0.56 * 16, 0.52 * 16
AIM_POINT = {  # 조준점 (y, z): 총마다 가늠쇠·조준경 위치
    "pistol": (13.65, 1.5),         # 앞 가늠쇠 끝
    "revolver": (13.18, -4.8),      # 앞 가늠쇠 끝
    "assault_rifle": (15.17, 5.0),  # 반사 조준경 점
    "shotgun": (13.56, -7.5),       # 구슬 가늠쇠
    "hunting_rifle": (19.2, 7.0),   # 조준경 위(통이 시야 한가운데를 가리지 않게)
    "sniper_rifle": (16.83, 7.0),   # 조준경 통 중심
    "capture_gun": (11.6, 1.0),     # 그물총 조준경 위
    "hunter_gun": (11.3, 4.0),      # 사냥꾼의 총 조준경 위 (통이 시야 한가운데를 가리지 않게)
}
HIDE_FP_AIM = {"sniper_rifle"}  # 조준경 화면이 따로 있어서 조준 중 1인칭 모델을 숨긴다
GUN_SCALE = {"pistol": 0.75, "revolver": 0.72, "assault_rifle": 0.5, "shotgun": 0.5, "sniper_rifle": 0.4, "hunting_rifle": 0.46, "capture_gun": 0.5, "hunter_gun": 0.46}
HAND_FP = {"rotation": [0, -90, 25], "translation": [1.13, 3.2, 1.13], "scale": [0.5, 0.5, 0.5]}  # 근접·소품 (바닐라 handheld 값)


def _extent(model):
    lo = [99, 99, 99]
    hi = [-99, -99, -99]
    for e in model["elements"]:
        for i in range(3):
            lo[i] = min(lo[i], e["from"][i])
            hi[i] = max(hi[i], e["to"][i])
    return max(hi[i] - lo[i] for i in range(3))


def _gun_display(src, key, aim):
    s = GUN_SCALE[key]
    comp = [0, (8 - GRIP[1]) * s, (8 - GRIP[2]) * s]  # 손잡이가 손 위치에 오도록
    if aim:
        ay, az = AIM_POINT[key]
        fp = [round(-HAND_X, 3), round(HAND_Y - s * (ay - 8), 3), 0.0]
    else:
        fp = [a + b for a, b in zip(GUN_FP, comp)]
    fs = 0.0 if aim and key in HIDE_FP_AIM else s
    d = dict(src.get("display", {}))
    d["firstperson_righthand"] = {"rotation": [0, 0, 0], "translation": fp, "scale": [fs] * 3}
    d["firstperson_lefthand"] = {"rotation": [0, 0, 0], "translation": [-fp[0], fp[1], fp[2]], "scale": [fs] * 3}
    d["thirdperson_righthand"] = {"rotation": [0, 0, 0], "translation": [0, 2.0 + comp[1], 1.0 + comp[2]], "scale": [s] * 3}
    d["thirdperson_lefthand"] = dict(d["thirdperson_righthand"])
    return d


FIRE_POSE = {"capture_gun"}
# 그물이 총구에서 퍼져 나가는 조각 (그물총 텍스처의 rope 견본 uv)
_NET_UV = [10, 0, 12, 2]
_NET_BURST = [([5.5, 6, -14], [10.5, 9.5, -12]), ([4, 5, -16], [6, 7, -14]), ([10, 5, -16], [12, 7, -14]),
              ([4, 9, -16], [6, 11, -14]), ([10, 9, -16], [12, 11, -14]), ([6.5, 6.8, -16], [9.5, 8.8, -14])]


def _fire_model(model, key):
    """반동 자세: 손에서 뒤로 밀리고 총구가 들린다 + 총구 앞으로 그물이 퍼진다"""
    m = json.loads(json.dumps(model))
    for f, t in _NET_BURST:
        m["elements"].append({"from": f, "to": t, "faces": {d: {"uv": _NET_UV, "texture": "#0"} for d in
                                                             ("north", "south", "east", "west", "up", "down")}})
    d = _gun_display(model, key, False)
    fp = d["firstperson_righthand"]
    fp["translation"] = [fp["translation"][0], fp["translation"][1] + 0.8, fp["translation"][2] + 2.5]
    fp["rotation"] = [14, 0, 0]
    d["firstperson_lefthand"] = dict(fp, translation=[-fp["translation"][0], fp["translation"][1], fp["translation"][2]])
    tp = d["thirdperson_righthand"]
    tp["rotation"] = [-18, 0, 0]
    tp["translation"] = [tp["translation"][0], tp["translation"][1] + 0.6, tp["translation"][2] + 1.2]
    d["thirdperson_lefthand"] = dict(tp)
    d["gui"] = model["display"]["gui"]
    m["display"] = d
    return m


ALIASES = {"capture_table": ["skill_capture_table"], "hunt_upgrade_table": ["skill_hunt_upgrade_table"]}  # 같은 모델을 다른 아이템 id 로도 쓸 때 {원본 pid: [별칭...]}


def files(ns="woodhaven"):
    out = {}
    for key, pid in MAP.items():
        base = HERE / key if (HERE / key).exists() else NAGA / key
        model = json.loads((base / f"{key}.json").read_text(encoding="utf-8"))
        tex = model["textures"]["0"]
        assert tex in (f"{ns}:skills/{key}", f"{ns}:item/naga/{key}"), tex
        # 블록 아틀라스는 textures/item·block 아래만 묶으므로 item/ 밑으로 옮기고 모델의 참조도 바꾼다
        model["textures"] = {"0": f"{ns}:item/skills/{key}", "particle": f"{ns}:item/skills/{key}"}
        out[f"assets/{ns}/textures/item/skills/{key}.png"] = (base / f"{key}.png").read_bytes()
        disp = dict(model.get("display", {}))
        # 큰 모델이 칸을 넘지 않게 GUI 크기를 줄인다
        g = dict(disp.get("gui", {}))
        if g:
            sc = min(g["scale"][0], 17.0 / _extent(model))
            g["scale"] = [round(sc, 3)] * 3
            disp["gui"] = g
        if key in GUNS:
            model["display"] = _gun_display(model, key, False)
            model["display"]["gui"] = disp["gui"]
            out[f"assets/{ns}/models/item/{pid}.json"] = json.dumps(model)
            aim = dict(model)
            aim["display"] = _gun_display(model, key, True)
            aim["display"]["gui"] = disp["gui"]
            out[f"assets/{ns}/models/item/{pid}_aim.json"] = json.dumps(aim)
            cases = [{"when": "aim", "model": {"type": "minecraft:model", "model": f"{ns}:item/{pid}_aim"}}]
            if key in FIRE_POSE:  # 쏘는 순간 반동 자세 (플러그인이 custom_model_data "fire" 를 잠깐 건다)
                out[f"assets/{ns}/models/item/{pid}_fire.json"] = json.dumps(_fire_model(model, key))
                cases.append({"when": "fire", "model": {"type": "minecraft:model", "model": f"{ns}:item/{pid}_fire"}})
            out[f"assets/{ns}/items/{pid}.json"] = json.dumps({
                "hand_animation_on_swap": False,
                "model": {"type": "minecraft:select", "property": "minecraft:custom_model_data", "index": 0,
                          "cases": cases,
                          "fallback": {"type": "minecraft:model", "model": f"{ns}:item/{pid}"}}})
            continue
        if key in MELEE:
            hand = {"rotation": [0, -90, 55], "translation": [0, 2.0, 0.5], "scale": [0.5, 0.5, 0.5]}
            disp["thirdperson_righthand"] = hand
            disp["thirdperson_lefthand"] = {"rotation": [0, 90, -55], "translation": [0, 2.0, 0.5], "scale": [0.5, 0.5, 0.5]}
            disp["firstperson_righthand"] = dict(HAND_FP)
            disp["firstperson_lefthand"] = {"rotation": [0, 90, -25], "translation": [-1.13, 3.2, 1.13], "scale": [0.5, 0.5, 0.5]}
        else:
            ext = _extent(model)
            b = round(min(0.55, 11.0 / ext), 3)  # 아이템 크기(큐브 범위)에 맞춘 기본 배율: 큰 모델일수록 작게
            defaults = {
                "ground": {"rotation": [0, 0, 0], "translation": [0, 2.5, 0], "scale": [round(b * 0.55, 3)] * 3},
                "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [b] * 3},
                "thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 2.0, 0.5], "scale": [round(b * 0.8, 3)] * 3},
                "thirdperson_lefthand": {"rotation": [0, 0, 0], "translation": [0, 2.0, 0.5], "scale": [round(b * 0.8, 3)] * 3},
            }
            if "ground" in disp and "fixed" in disp:  # 이전에 받은 모델(표시 변환이 이미 있음)은 예전 값 그대로 둔다
                fps = 0.45
            else:  # gui 만 들어 있는 새 모델: 손·바닥·액자 값을 크기에 맞춰 채운다
                fps = round(b * 0.9, 3)
                for k, v in defaults.items():
                    disp.setdefault(k, v)
            disp["firstperson_righthand"] = {"rotation": [0, -90, 25], "translation": [1.13, 3.2, 1.13], "scale": [fps] * 3}
            disp["firstperson_lefthand"] = {"rotation": [0, 90, -25], "translation": [-1.13, 3.2, 1.13], "scale": [fps] * 3}
        model["display"] = disp
        out[f"assets/{ns}/models/item/{pid}.json"] = json.dumps(model)
        out[f"assets/{ns}/items/{pid}.json"] = json.dumps({"model": {"type": "minecraft:model", "model": f"{ns}:item/{pid}"}})
    for src, als in ALIASES.items():
        for a in als:
            out[f"assets/{ns}/models/item/{a}.json"] = out[f"assets/{ns}/models/item/{src}.json"]
            out[f"assets/{ns}/items/{a}.json"] = json.dumps({"model": {"type": "minecraft:model", "model": f"{ns}:item/{a}"}})
    return out
