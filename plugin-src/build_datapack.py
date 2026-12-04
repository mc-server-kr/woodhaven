"""우드헤이븐 특수 인챈트 데이터팩 생성기 → woodhaven/datapacks/woodhaven_enchants/

인챈트 자체(이름, 붙는 도구, 최대 레벨)는 데이터팩으로 진짜 인챈트로 등록하고,
실제 효과는 WoodhavenCore 플러그인(EnchantEffects, ToolEnchants, UtilityEnchants ...)이 처리한다.
1.21.10 = data pack format 88.
실행: python build_datapack.py [live]  (기본은 테스트 서버, live 를 붙이면 실제 서버. 서버를 다시 켜야 적용)

어디서 나오는가 (src):
  table  = 마법부여대·주민 거래·전리품 상자 (non_treasure 태그). 약하고 흔한 편의 인챈트
  life   = 생활 램프에서만 (treasure 태그: 위 셋에는 나오지 않는다)
  combat = 전투 램프에서만 (treasure 태그)
램프가 어떤 아이템에 무엇을 주는지는 LampEnchants.java 에 있다. 최대 레벨은 거기와 같아야 한다.
"""
import json
import shutil
import sys
from pathlib import Path

SERVER = "WoodhavenServer" if "live" in sys.argv[1:] else "WoodhavenTestServer"
ROOT = Path(r"C:\Users\junmi") / SERVER / "woodhaven" / "datapacks" / "woodhaven_enchants"

PICK, AXE, SHOVEL, HOE = "#minecraft:pickaxes", "#minecraft:axes", "#minecraft:shovels", "#minecraft:hoes"
MINING, ROD = "#minecraft:enchantable/mining", "#minecraft:enchantable/fishing"
HEAD, CHEST = "#minecraft:enchantable/head_armor", "#minecraft:enchantable/chest_armor"
FEET, DURABLE = "#minecraft:enchantable/foot_armor", "#minecraft:enchantable/durability"
LEGS = "#minecraft:enchantable/leg_armor"
MELEE, RANGED = "#woodhaven:melee", "#woodhaven:ranged"  # 아래 ITEM_TAGS 로 만드는 묶음 태그 (검·도끼 / 활·석궁)

ITEM_TAGS = {
    "melee": ["#minecraft:swords", "#minecraft:axes"],
    "ranged": ["#minecraft:enchantable/bow", "#minecraft:enchantable/crossbow"],
    "all_tools": ["#minecraft:enchantable/mining", "#minecraft:enchantable/fishing"],  # 자석: 곡괭이·도끼·삽·괭이·낚싯대
}

# id: (이름, 붙는 아이템 태그, 최대 레벨, 나오는 곳, 같이 못 붙는 인챈트, 슬롯)
ENCHANTS = {
    # ---- 마법부여대 (7)
    "night_vision": ("야간 투시", HEAD, 1, "table", None, ["head"]),
    "swiftness": ("신속", FEET, 2, "table", None, ["feet"]),
    "leaping": ("도약", FEET, 2, "table", None, ["feet"]),
    "xp_mining": ("경험 채굴", PICK, 3, "table", None, ["mainhand"]),
    "quick_hands": ("빠른 손", MINING, 2, "table", None, ["mainhand"]),
    "self_repair": ("자가 수리", DURABLE, 3, "table", None, ["any"]),
    "satiety": ("포만감", CHEST, 3, "table", None, ["chest"]),
    # ---- 생활 램프 (18)
    "auto_smelt": ("자동 제련", PICK, 1, "life", "minecraft:silk_touch", ["mainhand"]),
    "excavate": ("광역 채굴", PICK, 1, "life", None, ["mainhand"]),
    "magnet": ("자석", "#woodhaven:all_tools", 1, "life", None, ["mainhand"]),
    "ore_blessing": ("광맥의 축복", PICK, 3, "life", "minecraft:silk_touch", ["mainhand"]),
    "cave_sight": ("동굴 시야", PICK, 1, "life", None, ["mainhand"]),
    "auto_sawmill": ("자동 제재", AXE, 1, "life", "minecraft:silk_touch", ["mainhand"]),
    "forest_blessing": ("숲의 축복", AXE, 3, "life", "minecraft:silk_touch", ["mainhand"]),
    "auto_plant": ("자동 식목", AXE, 1, "life", None, ["mainhand"]),
    "wide_dig": ("광역 굴착", SHOVEL, 1, "life", None, ["mainhand"]),
    "treasure_dig": ("보물 발굴", SHOVEL, 3, "life", "minecraft:silk_touch", ["mainhand"]),
    "bountiful": ("풍요", HOE, 3, "life", None, ["mainhand"]),
    "replant": ("자동 재파종", HOE, 1, "life", None, ["mainhand"]),
    "wide_hand": ("넓은 손", HOE, 1, "life", None, ["mainhand"]),
    "fertile_touch": ("비옥한 손길", HOE, 2, "life", None, ["mainhand"]),
    "treasure_fishing": ("보물 낚시", ROD, 3, "life", None, ["mainhand"]),
    "big_catch": ("대어", ROD, 3, "life", None, ["mainhand"]),
    "auto_cook": ("자동 손질", ROD, 1, "life", None, ["mainhand"]),
    "auto_reel": ("자동 회수", ROD, 1, "life", None, ["mainhand"]),
    # ---- 전투 램프 (14)
    "lightning": ("번개", MELEE, 3, "combat", None, ["mainhand"]),
    "poison_strike": ("독 타격", MELEE, 3, "combat", None, ["mainhand"]),
    "frost_strike": ("빙결", MELEE, 3, "combat", None, ["mainhand"]),
    "bleed": ("출혈", MELEE, 3, "combat", None, ["mainhand"]),
    "stun": ("기절", MELEE, 3, "combat", None, ["mainhand"]),
    "explosive_arrow": ("폭발 화살", RANGED, 3, "combat", None, ["mainhand"]),
    "frost_arrow": ("빙결 화살", RANGED, 3, "combat", None, ["mainhand"]),
    "poison_arrow": ("독 화살", RANGED, 3, "combat", None, ["mainhand"]),
    "alert": ("경계", HEAD, 1, "combat", None, ["head"]),
    "emergency_shield": ("응급 보호막", CHEST, 3, "combat", None, ["chest"]),
    "counter": ("반격", CHEST, 3, "combat", None, ["chest"]),
    "fire_immunity": ("화염 면역", LEGS, 3, "combat", None, ["legs"]),
    "sprint": ("질주", LEGS, 2, "combat", None, ["legs"]),
    "landing_shock": ("착지 충격파", FEET, 3, "combat", None, ["feet"]),
}


def main():
    if ROOT.exists():
        shutil.rmtree(ROOT)
    (ROOT / "data" / "woodhaven" / "enchantment").mkdir(parents=True)
    (ROOT / "data" / "minecraft" / "tags" / "enchantment").mkdir(parents=True)
    (ROOT / "data" / "woodhaven" / "tags" / "item").mkdir(parents=True)
    for name, values in ITEM_TAGS.items():
        (ROOT / "data" / "woodhaven" / "tags" / "item" / f"{name}.json").write_text(
            json.dumps({"values": values}), encoding="utf-8")
    (ROOT / "pack.mcmeta").write_text(json.dumps(
        {"pack": {"description": "Woodhaven enchantments", "pack_format": 88, "min_format": 88, "max_format": 88}}),
        encoding="utf-8")
    for id_, (name, items, max_level, src, exclusive, slots) in ENCHANTS.items():
        data = {
            "description": {"text": name},
            "supported_items": items,
            "weight": 2,
            "max_level": max_level,
            # 마법부여대에 나오는 것은 약해서 낮은 레벨(5~)부터, 램프 전용은 마법부여대에 안 나오므로 값은 의미 없다
            "min_cost": {"base": 5 if src == "table" else 15, "per_level_above_first": 9},
            "max_cost": {"base": 45 if src == "table" else 65, "per_level_above_first": 9},
            "anvil_cost": 4,
            "slots": slots,
        }
        if exclusive:
            data["exclusive_set"] = exclusive
        (ROOT / "data" / "woodhaven" / "enchantment" / f"{id_}.json").write_text(
            json.dumps(data, ensure_ascii=False, indent=1), encoding="utf-8")
    # non_treasure 태그 하나가 마법부여대·주민 거래·전리품 상자를 모두 담당한다. 램프 전용은 treasure 태그라 그 셋에 안 나온다.
    tags = Path(ROOT / "data" / "minecraft" / "tags" / "enchantment")
    for tag, src in (("non_treasure", "table"), ("treasure", None)):
        values = [f"woodhaven:{i}" for i, e in ENCHANTS.items() if (e[3] == "table") == (src == "table")]
        (tags / f"{tag}.json").write_text(json.dumps({"replace": False, "values": values}), encoding="utf-8")
    print(ROOT, {s: sum(1 for e in ENCHANTS.values() if e[3] == s) for s in ("table", "life", "combat")})


if __name__ == "__main__":
    main()
