"""상점 품목표(src/shops.yml) 생성기.

색·나무 종류처럼 '세트'인 품목은 빠짐없이 전부 넣기 위해 손으로 쓰지 않고 여기서 만든다.
가격 기준: 가문비 원목 1개 = 50원 (마을 근처에서 나는 것은 싸게, 먼 바이옴·네더 것은 비싸게).
실행: python catalog.py  →  src/shops.yml 덮어씀
"""
from pathlib import Path

COLORS = ["white", "light_gray", "gray", "black", "brown", "red", "orange", "yellow",
          "lime", "green", "cyan", "light_blue", "blue", "purple", "magenta", "pink"]

# 나무: (이름, 원목 아이템, 껍질 벗긴 원목, 판자, 원목 1개 가격)
WOODS = [
    ("oak", "OAK_LOG", "STRIPPED_OAK_LOG", "OAK_PLANKS", 80),
    ("spruce", "SPRUCE_LOG", "STRIPPED_SPRUCE_LOG", "SPRUCE_PLANKS", 60),
    ("birch", "BIRCH_LOG", "STRIPPED_BIRCH_LOG", "BIRCH_PLANKS", 120),
    ("jungle", "JUNGLE_LOG", "STRIPPED_JUNGLE_LOG", "JUNGLE_PLANKS", 150),
    ("acacia", "ACACIA_LOG", "STRIPPED_ACACIA_LOG", "ACACIA_PLANKS", 150),
    ("dark_oak", "DARK_OAK_LOG", "STRIPPED_DARK_OAK_LOG", "DARK_OAK_PLANKS", 150),
    ("mangrove", "MANGROVE_LOG", "STRIPPED_MANGROVE_LOG", "MANGROVE_PLANKS", 150),
    ("cherry", "CHERRY_LOG", "STRIPPED_CHERRY_LOG", "CHERRY_PLANKS", 200),
    ("pale_oak", "PALE_OAK_LOG", "STRIPPED_PALE_OAK_LOG", "PALE_OAK_PLANKS", 300),
    ("crimson", "CRIMSON_STEM", "STRIPPED_CRIMSON_STEM", "CRIMSON_PLANKS", 200),
    ("warped", "WARPED_STEM", "STRIPPED_WARPED_STEM", "WARPED_PLANKS", 200),
    ("bamboo", "BAMBOO_BLOCK", "STRIPPED_BAMBOO_BLOCK", "BAMBOO_PLANKS", 100),
]
# 묘목: (아이템, 개수, 가격) — 짙은 참나무·창백한 참나무는 2x2로 심어야 해서 4개씩
SAPLINGS = [("OAK_SAPLING", 1, 50), ("SPRUCE_SAPLING", 1, 50), ("BIRCH_SAPLING", 1, 100),
            ("JUNGLE_SAPLING", 1, 200), ("ACACIA_SAPLING", 1, 150), ("DARK_OAK_SAPLING", 4, 800),
            ("CHERRY_SAPLING", 1, 200), ("PALE_OAK_SAPLING", 4, 1500), ("MANGROVE_PROPAGULE", 1, 200),
            ("AZALEA", 1, 150), ("FLOWERING_AZALEA", 1, 300), ("BAMBOO", 4, 160),
            ("CRIMSON_FUNGUS", 1, 300), ("WARPED_FUNGUS", 1, 300)]
BOATS = ["OAK_BOAT", "SPRUCE_BOAT", "BIRCH_BOAT", "JUNGLE_BOAT", "ACACIA_BOAT", "DARK_OAK_BOAT",
         "MANGROVE_BOAT", "CHERRY_BOAT", "PALE_OAK_BOAT", "BAMBOO_RAFT"]
SHELVES = [f"{w[0].upper()}_SHELF" for w in WOODS]


def it(material, amount, price, sell=False):
    d = {"material": material, "amount": amount, "price": int(round(price))}
    if sell:
        d["sell"] = True
    return d


# 우드헤이븐 특산 작물: (id, 씨앗 4개 가격, 수확물 1개 판매가)
# 판매가 기준: 한 그루가 1분에 약 10원어치 (토마토 평균 3개/6분, 양배추 1통/8분, 옥수수 2개/6분, 양파 2개/5분, 딸기 3개/8분)
SPECIALTY = [("tomato", 240, 20), ("cabbage", 320, 80), ("corn", 240, 30), ("onion", 200, 25),
             ("strawberry", 300, 25)]


# 레시피 아이템 (우클릭해서 배우면 그 요리·무기를 만들 수 있다): (id, 가격)
FOOD_RECIPES = [("tomato_soup", 400), ("onion_soup", 400), ("cabbage_roll", 500), ("corn_bread", 300),
                ("veggie_stew", 600), ("tomato_pasta", 800), ("corn_chowder", 800), ("fish_platter", 1000),
                ("strawberry_toast", 600), ("onion_pie", 800), ("strawberry_milk", 700), ("honey_corn", 600),
                ("strawberry_cake", 1200)]
WEAPON_RECIPES = [("forest_sword", 4000), ("frost_dagger", 4000), ("lake_harpoon", 4000), ("wolf_machete", 4500),
                  ("woodsman_greataxe", 5000), ("moonlight_rapier", 6000), ("shadow_dagger", 7000),
                  ("smith_hammer", 7500), ("steel_claymore", 7500), ("storm_harpoon", 9000)]

# 우드헤이븐 특제 요리를 사 주는 값 (요리사·농부, 팔기만). 재료 난이도로 정한다:
#   재료 값 = 작물은 자라는 시간·수확량, 우유(30)·꿀(50)·생선(25~30)·고기(20)·버섯(10)처럼 구하기 번거로울수록 높게
#   요리 값 = 재료 값 x1.4 + 재료 가짓수 x4 (5원 단위)
#   단, 상점에서 재료를 사서 만들면 손해가 나도록 상점 재료비의 90%를 넘지 않게 (딸기 우유·딸기 케이크는 이 상한에 걸림)
DISH_SELL = [("tomato_soup", 95), ("onion_soup", 100), ("cabbage_roll", 100), ("veggie_stew", 185),
             ("tomato_pasta", 125), ("corn_chowder", 140), ("fish_platter", 235), ("strawberry_toast", 60),
             ("onion_pie", 100), ("strawberry_milk", 135), ("honey_corn", 125), ("corn_bread", 130),
             ("grilled_corn", 45), ("strawberry_cake", 165)]


def dish_sell():
    return [{"material": f"woodhaven:{d}", "amount": 1, "price": v, "sellonly": True} for d, v in DISH_SELL]


# 사냥 전리품 판매가 (얻기 어려운 정도): 쉬움 1~8 / 보통 15~60 / 어려움 15~80 / 매우 어려움 150~1500. 구매가는 3배
HUNT_SELL = {
    # 쉬움: 흔한 몹, 가축
    "ROTTEN_FLESH": 1, "BONE": 3, "STRING": 3, "SPIDER_EYE": 4, "FEATHER": 2, "INK_SAC": 4, "ARROW": 1,
    "LEATHER": 8, "BEEF": 6, "PORKCHOP": 6, "CHICKEN": 4, "MUTTON": 5, "RABBIT": 6, "RABBIT_HIDE": 5,
    # 보통: 위험하거나 드물게 나오는 것
    "GUNPOWDER": 15, "SLIME_BALL": 25, "PHANTOM_MEMBRANE": 40, "ENDER_PEARL": 50, "GLOW_INK_SAC": 20,
    "RABBIT_FOOT": 60, "ARMADILLO_SCUTE": 30,
    # 어려움: 네더·바다 유적·시련의 방
    "BLAZE_ROD": 80, "MAGMA_CREAM": 50, "BREEZE_ROD": 80, "PRISMARINE_SHARD": 15,
    # 매우 어려움: 드물고 위험함
    "GHAST_TEAR": 200, "TURTLE_SCUTE": 150, "SHULKER_SHELL": 600, "WITHER_SKELETON_SKULL": 1500,
}


# 광부가 사 주는 광물 1개 가격 (팔기만): (아이템, 묶음, 1개 가격)
ORE_SELL = [
    ("RAW_COPPER", 8, 15), ("COPPER_INGOT", 8, 20), ("RAW_IRON", 8, 35), ("IRON_INGOT", 8, 45),
    ("RAW_GOLD", 8, 50), ("GOLD_INGOT", 8, 60), ("REDSTONE", 16, 5), ("LAPIS_LAZULI", 16, 20),
    ("QUARTZ", 16, 10), ("AMETHYST_SHARD", 8, 10), ("GLOWSTONE_DUST", 16, 15), ("FLINT", 16, 3),
    ("DIAMOND", 1, 600), ("EMERALD", 1, 100), ("NETHERITE_SCRAP", 1, 800), ("NETHERITE_INGOT", 1, 4000),
]
# 블록: (블록, 재료, 개수)
BLOCKS_OF = [
    ("RAW_COPPER_BLOCK", "RAW_COPPER", 9), ("COPPER_BLOCK", "COPPER_INGOT", 9), ("RAW_IRON_BLOCK", "RAW_IRON", 9),
    ("IRON_BLOCK", "IRON_INGOT", 9), ("RAW_GOLD_BLOCK", "RAW_GOLD", 9), ("GOLD_BLOCK", "GOLD_INGOT", 9),
    ("REDSTONE_BLOCK", "REDSTONE", 9), ("LAPIS_BLOCK", "LAPIS_LAZULI", 9), ("DIAMOND_BLOCK", "DIAMOND", 9),
    ("EMERALD_BLOCK", "EMERALD", 9), ("NETHERITE_BLOCK", "NETHERITE_INGOT", 9),
    ("QUARTZ_BLOCK", "QUARTZ", 4), ("AMETHYST_BLOCK", "AMETHYST_SHARD", 4), ("GLOWSTONE", "GLOWSTONE_DUST", 4),
]

# 사서의 희귀 인챈트 책: (인챈트, 레벨, 가격). 한 시간 벌이(6천~1만원) 기준으로 1~4시간어치
# 생활램프와 전투램프는 같은 값 (2026-11-17: 8천/1만5천 → 7천)
LAMP_PRICE = 7000

RARE_BOOKS = [
    ("mending", 1, 30000), ("silk_touch", 1, 15000), ("fortune", 3, 20000), ("looting", 3, 15000),
    ("unbreaking", 3, 10000), ("efficiency", 5, 12000), ("sharpness", 5, 12000), ("protection", 4, 10000),
    ("feather_falling", 4, 8000), ("power", 5, 10000), ("infinity", 1, 12000), ("thorns", 3, 8000),
    ("frost_walker", 2, 8000), ("soul_speed", 3, 10000), ("swift_sneak", 3, 20000), ("depth_strider", 3, 6000),
    ("respiration", 3, 6000), ("aqua_affinity", 1, 4000), ("lure", 3, 5000), ("luck_of_the_sea", 3, 8000),
    # 우드헤이븐 특수 인챈트는 책으로 팔지 않는다: 마법부여대(편의 인챈트) 또는 램프(강한 인챈트)에서만 나온다
]

# 총 설계도 (배우면 제작대에서 만든다): (id, 가격)
GUN_RECIPES = [("pistol", 6000), ("revolver", 9000), ("hunting_rifle", 10000), ("shotgun", 12000),
               ("assault_rifle", 15000), ("sniper", 20000)]


def per(material, amount, unit):
    """개당 가격 unit으로 amount개 묶음"""
    return it(material, amount, unit * amount)


def stone_items():
    groups = [
        # (아이템들, 개당 가격)
        (["STONE", "SMOOTH_STONE"], 15), (["COBBLESTONE"], 5), (["MOSSY_COBBLESTONE"], 20),
        (["STONE_BRICKS", "CRACKED_STONE_BRICKS"], 20), (["MOSSY_STONE_BRICKS", "CHISELED_STONE_BRICKS"], 30),
        (["ANDESITE", "DIORITE", "GRANITE"], 10), (["POLISHED_ANDESITE", "POLISHED_DIORITE", "POLISHED_GRANITE"], 15),
        (["TUFF", "POLISHED_TUFF"], 15), (["TUFF_BRICKS", "CHISELED_TUFF", "CHISELED_TUFF_BRICKS"], 40),
        (["COBBLED_DEEPSLATE", "POLISHED_DEEPSLATE"], 20),
        (["DEEPSLATE_BRICKS", "CRACKED_DEEPSLATE_BRICKS", "DEEPSLATE_TILES", "CRACKED_DEEPSLATE_TILES",
          "CHISELED_DEEPSLATE"], 50),
        (["CALCITE", "DRIPSTONE_BLOCK"], 40),
        (["SANDSTONE", "SMOOTH_SANDSTONE", "CUT_SANDSTONE", "CHISELED_SANDSTONE"], 20),
        (["RED_SANDSTONE", "SMOOTH_RED_SANDSTONE", "CUT_RED_SANDSTONE", "CHISELED_RED_SANDSTONE"], 25),
        (["BLACKSTONE", "POLISHED_BLACKSTONE", "POLISHED_BLACKSTONE_BRICKS", "CRACKED_POLISHED_BLACKSTONE_BRICKS",
          "CHISELED_POLISHED_BLACKSTONE", "GILDED_BLACKSTONE"], 40),
        (["BASALT", "POLISHED_BASALT", "SMOOTH_BASALT"], 30),
        (["QUARTZ_BLOCK", "QUARTZ_BRICKS", "QUARTZ_PILLAR", "CHISELED_QUARTZ_BLOCK", "SMOOTH_QUARTZ"], 60),
    ]
    return [per(m, 16, p) for ms, p in groups for m in ms]


def shops():
    lumber = {
        "name": "&6목재상", "title": "목재상", "profession": "fletcher",
        "categories": [
            {"name": "원목", "icon": "OAK_LOG", "items": [per(w[1], 16, w[4]) for w in WOODS]},
            {"name": "껍질 벗긴 원목", "icon": "STRIPPED_OAK_LOG", "items": [per(w[2], 16, w[4] * 1.1) for w in WOODS]},
            {"name": "판자", "icon": "OAK_PLANKS", "items": [per(w[3], 16, w[4] * 0.3) for w in WOODS]},
            {"name": "묘목", "icon": "OAK_SAPLING", "items": [it(*s) for s in SAPLINGS]},
        ],
    }
    mason = {
        "name": "&7건축 자재상", "title": "건축 자재상", "profession": "mason",
        "categories": [
            {"name": "돌", "icon": "STONE_BRICKS", "items": stone_items()},
            {"name": "벽돌 · 점토", "icon": "BRICKS", "items":
                [per(m, 16, p) for m, p in [("BRICKS", 30), ("MUD_BRICKS", 25), ("PACKED_MUD", 15), ("MUD", 10),
                                            ("CLAY", 20), ("TERRACOTTA", 20)]]
                + [per(f"{c.upper()}_TERRACOTTA", 16, 25) for c in COLORS]},
            {"name": "콘크리트", "icon": "WHITE_CONCRETE", "items":
                [per(f"{c.upper()}_CONCRETE", 16, 30) for c in COLORS]
                + [per(f"{c.upper()}_CONCRETE_POWDER", 16, 20) for c in COLORS]},
            {"name": "유리", "icon": "GLASS", "items":
                [per("GLASS", 16, 30), per("GLASS_PANE", 16, 12), per("TINTED_GLASS", 4, 100)]
                + [per(f"{c.upper()}_STAINED_GLASS", 16, 35) for c in COLORS]
                + [per(f"{c.upper()}_STAINED_GLASS_PANE", 16, 15) for c in COLORS]},
            {"name": "조명", "icon": "LANTERN", "items":
                [it("LANTERN", 1, 200), it("SOUL_LANTERN", 1, 250), per("TORCH", 16, 10), per("SOUL_TORCH", 16, 15),
                 it("CAMPFIRE", 1, 300), it("SOUL_CAMPFIRE", 1, 350), per("IRON_CHAIN", 4, 120),
                 per("GLOWSTONE", 4, 100), per("SHROOMLIGHT", 4, 120), per("JACK_O_LANTERN", 4, 80),
                 per("CANDLE", 4, 50)]
                + [per(f"{c.upper()}_CANDLE", 4, 55) for c in COLORS]},
            {"name": "흙 · 자연", "icon": "GRASS_BLOCK", "items":
                [per(m, 16, p) for m, p in [("DIRT", 3), ("COARSE_DIRT", 8), ("ROOTED_DIRT", 10), ("GRASS_BLOCK", 20),
                                            ("PODZOL", 15), ("MYCELIUM", 25), ("MOSS_BLOCK", 40), ("MOSS_CARPET", 20),
                                            ("PALE_MOSS_BLOCK", 50), ("PALE_MOSS_CARPET", 25), ("GRAVEL", 5),
                                            ("SAND", 5), ("RED_SAND", 8), ("SNOW_BLOCK", 10), ("ICE", 20),
                                            ("PACKED_ICE", 40)]]
                + [per("POINTED_DRIPSTONE", 4, 50)]},
            {"name": "꽃 · 조경", "icon": "POPPY", "items":
                [per(m, 4, 30) for m in ["DANDELION", "POPPY", "BLUE_ORCHID", "ALLIUM", "AZURE_BLUET", "RED_TULIP",
                                          "ORANGE_TULIP", "WHITE_TULIP", "PINK_TULIP", "OXEYE_DAISY", "CORNFLOWER",
                                          "LILY_OF_THE_VALLEY", "WILDFLOWERS", "PINK_PETALS",
                                          "OPEN_EYEBLOSSOM", "CLOSED_EYEBLOSSOM"]]
                + [per(m, 2, 60) for m in ["SUNFLOWER", "LILAC", "ROSE_BUSH", "PEONY", "TORCHFLOWER", "PITCHER_PLANT"]]
                + [per(m, 4, p) for m, p in [("FERN", 15), ("LARGE_FERN", 25), ("BUSH", 40), ("DEAD_BUSH", 15),
                                             ("LEAF_LITTER", 10), ("LILY_PAD", 40), ("VINE", 20), ("GLOW_LICHEN", 30),
                                             ("HANGING_ROOTS", 20), ("SPORE_BLOSSOM", 150)]]
                + [it("FIREFLY_BUSH", 1, 500)]},
            {"name": "장식 · 소품", "icon": "BARREL", "items":
                [it("BARREL", 1, 120), it("CHEST", 1, 150), it("COMPOSTER", 1, 100), per("HAY_BLOCK", 4, 135),
                 per("SCAFFOLDING", 16, 20), per("LADDER", 16, 10), it("BELL", 1, 2500), it("AMETHYST_CLUSTER", 1, 400),
                 it("FLOWER_POT", 4, 160), it("DECORATED_POT", 1, 150)]
                + [it(s, 1, 250) for s in SHELVES]},
        ],
    }
    farmer = {
        "name": "&a농부", "title": "농부", "profession": "farmer",
        "categories": [
            {"name": "특산 작물", "icon": "PITCHER_POD", "items":
                [it(f"woodhaven:{c}_seeds", 4, p) for c, p, _ in SPECIALTY]
                + [it(f"woodhaven:{c}", 1, v, sell=True) for c, _, v in SPECIALTY]},
            {"name": "씨앗 · 모종", "icon": "WHEAT_SEEDS", "items":
                [per(m, 16, 10) for m in ["WHEAT_SEEDS", "BEETROOT_SEEDS"]]
                + [per(m, 4, p) for m, p in [("PUMPKIN_SEEDS", 30), ("MELON_SEEDS", 30), ("CARROT", 20), ("POTATO", 20),
                                             ("SWEET_BERRIES", 30), ("GLOW_BERRIES", 60), ("COCOA_BEANS", 50),
                                             ("SUGAR_CANE", 30), ("CACTUS", 30), ("BAMBOO", 40), ("NETHER_WART", 100),
                                             ("TORCHFLOWER_SEEDS", 150), ("PITCHER_POD", 150)]]},
            {"name": "수확물", "icon": "WHEAT", "items":
                [per("WHEAT", 16, 15), per("BEETROOT", 16, 15), per("MELON_SLICE", 16, 12),
                 per("PUMPKIN", 4, 60), per("CARVED_PUMPKIN", 4, 70), per("MELON", 2, 120),
                 per("HAY_BLOCK", 4, 135), per("APPLE", 8, 30), per("BREAD", 8, 50), per("EGG", 8, 15),
                 per("HONEY_BOTTLE", 4, 80), per("HONEYCOMB", 4, 60)]},
            {"name": "특제 요리 팔기", "icon": "BEETROOT_SOUP", "items": dish_sell()},
            {"name": "농기구 · 설비", "icon": "IRON_HOE", "items":
                [it("WOODEN_HOE", 1, 30), it("STONE_HOE", 1, 80), it("IRON_HOE", 1, 450), it("SHEARS", 1, 450),
                 it("BUCKET", 1, 650), it("WATER_BUCKET", 1, 680), per("BONE_MEAL", 16, 20), it("COMPOSTER", 1, 100),
                 it("BEEHIVE", 1, 1500), it("CAMPFIRE", 1, 300), it("LEAD", 1, 200), it("SADDLE", 1, 1500),
                 {"material": "woodhaven:scarecrow", "amount": 1, "price": 10000, "nosell": True}]},
        ],
    }
    smith = {
        "name": "&8대장장이", "title": "대장장이", "profession": "toolsmith",
        "categories": [
            {"name": "도구", "icon": "IRON_PICKAXE", "items":
                [it(m, 1, p) for m, p in [("IRON_SWORD", 450), ("IRON_AXE", 650), ("IRON_PICKAXE", 650),
                                          ("IRON_SHOVEL", 250), ("IRON_HOE", 450), ("SHEARS", 450),
                                          ("FLINT_AND_STEEL", 250), ("BUCKET", 650), ("COMPASS", 900), ("CLOCK", 1300),
                                          ("SPYGLASS", 250), ("SHIELD", 350), ("FISHING_ROD", 100)]]},
            {"name": "방어구", "icon": "IRON_CHESTPLATE", "items":
                [it(m, 1, p) for m, p in [("IRON_HELMET", 1100), ("IRON_CHESTPLATE", 1700), ("IRON_LEGGINGS", 1500),
                                          ("IRON_BOOTS", 900), ("CHAINMAIL_HELMET", 900), ("CHAINMAIL_CHESTPLATE", 1400),
                                          ("CHAINMAIL_LEGGINGS", 1250), ("CHAINMAIL_BOOTS", 750)]]},
            {"name": "램프", "icon": "LANTERN", "items":
                [it("woodhaven:life_lamp", 1, LAMP_PRICE), it("woodhaven:combat_lamp", 1, LAMP_PRICE)]},
            {"name": "무기 설계도", "icon": "IRON_SWORD", "items":
                [it(f"woodhaven:recipe:{r}", 1, p) for r, p in WEAPON_RECIPES]},
            {"name": "총 · 탄약", "icon": "CROSSBOW", "items":
                [it(f"woodhaven:recipe:{r}", 1, p) for r, p in GUN_RECIPES]
                + [per("woodhaven:pistol_ammo", 16, 10), per("woodhaven:rifle_ammo", 16, 18),
                   per("woodhaven:shotgun_shell", 8, 25)]},
            {"name": "쇠붙이 · 작업대", "icon": "ANVIL", "items":
                [per("IRON_BLOCK", 1, 1800), per("LIGHTNING_ROD", 1, 150), per("AMETHYST_SHARD", 4, 80),
                 per("OBSIDIAN", 4, 120), per("BONE", 8, 15), per("STICK", 16, 3),
                 per("IRON_INGOT", 4, 200), per("IRON_NUGGET", 16, 25), per("COPPER_INGOT", 8, 40),
                 per("IRON_BARS", 16, 80), it("IRON_DOOR", 1, 450), it("IRON_TRAPDOOR", 1, 850),
                 it("CAULDRON", 1, 1450), it("ANVIL", 1, 6500), it("GRINDSTONE", 1, 300), it("SMITHING_TABLE", 1, 500),
                 it("STONECUTTER", 1, 300), it("BLAST_FURNACE", 1, 1200), it("FURNACE", 1, 100)]},
        ],
    }
    librarian = {
        "name": "&b사서", "title": "사서", "profession": "librarian",
        "categories": [
            {"name": "요리책", "icon": "KNOWLEDGE_BOOK", "items":
                [it(f"woodhaven:recipe:{r}", 1, p) for r, p in FOOD_RECIPES]},
            # 희귀 인챈트 책: 비싸게, 되팔 수 없음 (주민 거래로 얻은 책을 돈으로 바꾸지 못하게)
            {"name": "마법 책", "icon": "ENCHANTED_BOOK", "items":
                [{"material": f"enchant:{e}:{lv}", "amount": 1, "price": v, "nosell": True} for e, lv, v in RARE_BOOKS]},
            {"name": "책 · 소품", "icon": "BOOK", "items":
            [per("BOOK", 4, 100), it("WRITABLE_BOOK", 1, 200), per("PAPER", 16, 20), per("FEATHER", 8, 10),
             per("INK_SAC", 8, 20), per("GLOW_INK_SAC", 4, 80), it("MAP", 1, 250), it("BOOKSHELF", 1, 450),
             it("CHISELED_BOOKSHELF", 1, 600), it("LECTERN", 1, 500), per("ITEM_FRAME", 4, 80),
             per("GLOW_ITEM_FRAME", 4, 150), it("PAINTING", 1, 120), it("ARMOR_STAND", 1, 300), it("NAME_TAG", 1, 1500),
             it("CARTOGRAPHY_TABLE", 1, 400), it("LOOM", 1, 200)]},
        ],
    }
    dyer = {
        "name": "&d염색공", "title": "염색공", "profession": "shepherd",
        "categories": [
            {"name": "양털", "icon": "WHITE_WOOL", "items": [per(f"{c.upper()}_WOOL", 16, 30) for c in COLORS]},
            {"name": "카펫", "icon": "RED_CARPET", "items": [per(f"{c.upper()}_CARPET", 16, 20) for c in COLORS]},
            {"name": "염료", "icon": "RED_DYE", "items": [per(f"{c.upper()}_DYE", 8, 20) for c in COLORS]},
            {"name": "침대", "icon": "RED_BED", "items": [it(f"{c.upper()}_BED", 1, 400) for c in COLORS]},
            {"name": "깃발", "icon": "WHITE_BANNER", "items": [it(f"{c.upper()}_BANNER", 1, 250) for c in COLORS]},
        ],
    }
    fisher = {
        "name": "&3어부", "title": "어부", "profession": "fisherman",
        "categories": [
            {"name": "낚시 · 배", "icon": "FISHING_ROD", "items":
                [it("FISHING_ROD", 1, 150)] + [it(b, 1, 300) for b in BOATS]},
            # 바닐라 물고기 전부 (날것·익힌 것)
            {"name": "물고기", "icon": "COD", "items":
                [per(m, 8, p) for m, p in [("COD", 30), ("SALMON", 40), ("TROPICAL_FISH", 60), ("PUFFERFISH", 50),
                                           ("COOKED_COD", 45), ("COOKED_SALMON", 55)]]},
            # 양동이에 든 물고기·물 생물 (산 채로 풀어 놓기)
            {"name": "물고기 양동이", "icon": "TROPICAL_FISH_BUCKET", "items":
                [it(m, 1, p) for m, p in [("COD_BUCKET", 300), ("SALMON_BUCKET", 350), ("TROPICAL_FISH_BUCKET", 600),
                                          ("PUFFERFISH_BUCKET", 500), ("AXOLOTL_BUCKET", 1200), ("TADPOLE_BUCKET", 300)]]},
            {"name": "해초 · 바다 소품", "icon": "KELP", "items":
                [per(m, 8, p) for m, p in [("KELP", 10), ("DRIED_KELP", 10), ("DRIED_KELP_BLOCK", 50),
                                           ("SEAGRASS", 10), ("SEA_PICKLE", 50), ("LILY_PAD", 40),
                                           ("INK_SAC", 20), ("GLOW_INK_SAC", 80), ("PRISMARINE_CRYSTALS", 30)]]
                + [it("NAUTILUS_SHELL", 1, 300)]},
            {"name": "물가 건축", "icon": "PRISMARINE", "items":
                [per(m, 16, p) for m, p in [("PRISMARINE", 40), ("PRISMARINE_BRICKS", 50), ("DARK_PRISMARINE", 60)]]
                + [per("SEA_LANTERN", 4, 200), per("PRISMARINE_SHARD", 4, 40)]},
            # 나르가스 열쇠 재료(프리즈머린 조각·수정, 바다 랜턴)를 한곳에 모아 둔다
            {"name": "나르가스 재료", "icon": "PRISMARINE_CRYSTALS", "items":
                [per("PRISMARINE_SHARD", 8, 40), per("PRISMARINE_CRYSTALS", 8, 30), it("SEA_LANTERN", 1, 200)]},
        ],
    }
    # 요리사: 요리 재료·바닐라 음식을 사고팔고, 우드헤이븐 특제 요리는 사 주기만 한다 (요리 벌이)
    # 특제 요리 판매가 = 재료 판매가의 약 1.5배. 재료를 상점에서 사서 만들면 항상 손해 (재료 구매가는 판매가의 2.5배)
    cook = {
        "name": "&6요리사", "title": "요리사", "profession": "butcher",
        "categories": [
            {"name": "요리 재료", "icon": "SUGAR", "items":
                [per(m, n, u) for m, n, u in [("SUGAR", 16, 10), ("EGG", 8, 15), ("BOWL", 8, 10), ("GLASS_BOTTLE", 8, 15),
                                              ("COCOA_BEANS", 4, 50), ("BROWN_MUSHROOM", 4, 20), ("RED_MUSHROOM", 4, 20),
                                              ("HONEY_BOTTLE", 4, 80), ("WHEAT", 16, 15)]]},
            {"name": "음식", "icon": "COOKED_BEEF", "items":
                [per(m, n, u) for m, n, u in [("BREAD", 8, 50), ("COOKIE", 8, 15), ("BAKED_POTATO", 8, 25),
                                              ("COOKED_BEEF", 8, 60), ("COOKED_PORKCHOP", 8, 60), ("COOKED_CHICKEN", 8, 40),
                                              ("COOKED_MUTTON", 8, 45), ("COOKED_RABBIT", 8, 45), ("COOKED_COD", 8, 45),
                                              ("COOKED_SALMON", 8, 55), ("MUSHROOM_STEW", 1, 60), ("BEETROOT_SOUP", 1, 50),
                                              ("RABBIT_STEW", 1, 120), ("PUMPKIN_PIE", 4, 80), ("CAKE", 1, 300),
                                              ("GOLDEN_CARROT", 4, 250)]]},
            {"name": "특제 요리 팔기", "icon": "BEETROOT_SOUP", "items": dish_sell()},
        ],
    }
    # 사냥꾼: 사냥·몬스터 전리품과 사냥 도구. 판매가(플레이어가 받는 값)는 얻기 어려운 정도에 비례하고 구매가는 그 3배
    hunt = lambda m, n: per(m, n, HUNT_SELL[m] * 3)
    hunter = {
        "name": "&2사냥꾼", "title": "사냥꾼", "profession": "leatherworker",
        "categories": [
            {"name": "가죽 · 고기", "icon": "LEATHER", "items":
                [hunt(m, n) for m, n in [("LEATHER", 8), ("FEATHER", 16), ("BEEF", 8), ("PORKCHOP", 8), ("CHICKEN", 8),
                                         ("MUTTON", 8), ("RABBIT", 8), ("RABBIT_HIDE", 8), ("RABBIT_FOOT", 1),
                                         ("ARMADILLO_SCUTE", 4), ("TURTLE_SCUTE", 1)]]},
            {"name": "몬스터 전리품 (쉬움)", "icon": "BONE", "items":
                [hunt(m, n) for m, n in [("ROTTEN_FLESH", 16), ("BONE", 16), ("STRING", 16), ("SPIDER_EYE", 8),
                                         ("INK_SAC", 8), ("ARROW", 16)]]},
            {"name": "몬스터 전리품 (보통)", "icon": "GUNPOWDER", "items":
                [hunt(m, n) for m, n in [("GUNPOWDER", 8), ("SLIME_BALL", 8), ("PHANTOM_MEMBRANE", 4),
                                         ("ENDER_PEARL", 4), ("GLOW_INK_SAC", 4)]]},
            {"name": "몬스터 전리품 (어려움)", "icon": "BLAZE_ROD", "items":
                [hunt(m, n) for m, n in [("BLAZE_ROD", 4), ("MAGMA_CREAM", 4), ("BREEZE_ROD", 4), ("PRISMARINE_SHARD", 8),
                                         ("GHAST_TEAR", 1), ("SHULKER_SHELL", 1), ("WITHER_SKELETON_SKULL", 1)]]},
            {"name": "사냥 도구", "icon": "BOW", "items":
                [it("BOW", 1, 300), it("CROSSBOW", 1, 600), per("SPECTRAL_ARROW", 8, 20), it("LEAD", 1, 200),
                 it("NAME_TAG", 1, 1500), per("TARGET", 1, 100)]},
        ],
    }
    # 광부: 석탄과 돌만 판다. 나머지 광물은 사지 않고, 플레이어에게서 사 주기만 한다 (광산 벌이)
    # 판매가는 대장장이·건축 자재상에서 같은 물건을 사는 값보다 항상 낮게 (사서 되팔기 방지)
    sellonly = lambda m, n, unit: {"material": m, "amount": n, "price": unit * n, "sellonly": True}
    miner = {
        "name": "&8광부", "title": "광부", "profession": "armorer",
        "categories": [
            {"name": "석탄", "icon": "COAL", "items":
                [per("COAL", 8, 40), per("CHARCOAL", 8, 40), per("COAL_BLOCK", 1, 360)]},
            {"name": "광물 팔기", "icon": "DIAMOND", "items":
                [sellonly(m, n, u) for m, n, u in ORE_SELL]},
            # 블록 = 들어가는 개수만큼 (9개짜리는 x9, 석영·자수정·발광석은 4개라 x4)
            {"name": "광물 블록 팔기", "icon": "IRON_BLOCK", "items":
                [sellonly(b, 1, dict((m, u) for m, _, u in ORE_SELL)[m] * k) for b, m, k in BLOCKS_OF]},
            {"name": "돌", "icon": "COBBLESTONE", "items":
                [per(m, 16, u) for m, u in [("COBBLESTONE", 5), ("STONE", 15), ("COBBLED_DEEPSLATE", 15),
                                             ("DEEPSLATE", 20), ("ANDESITE", 10), ("DIORITE", 10), ("GRANITE", 10),
                                             ("TUFF", 15), ("CALCITE", 40), ("NETHERRACK", 5), ("BLACKSTONE", 40),
                                             ("BASALT", 30)]] +
                [{"material": "MAGMA_BLOCK", "amount": 1, "price": 0, "buy_final": 200, "sell_final": 60},
                 {"material": "OBSIDIAN", "amount": 1, "price": 0, "buy_final": 300, "sell_final": 90}]},  # 마그마 블록 개당 200원, 흑요석 개당 300원 (2026-11-21)
        ],
    }
    return {"lumber": lumber, "mason": mason, "garden": farmer, "smith": smith, "librarian": librarian,
            "dyer": dyer, "fisher": fisher, "miner": miner, "cook": cook, "hunter": hunter}


# ---- 판매가 (플레이어가 상인에게 팔 때 1개 가격)
# 기본은 구매가의 30%. 직접 캐고 기르고 잡는 '벌이' 품목만 아래에 따로 정한다.
# 기준 벌이: 나무·농사·낚시 중 하나를 한 시간 하면 약 6,000~10,000원 (아래 PRICE_SCALE 3배를 곱하면 2~3만원).
SELL_RATIO = 0.3
SELL = {
    # 나무: 원목은 구매가의 35%. 껍질 벗긴 원목도 같은 값 (벗기기만으로는 돈이 안 된다)
    **{w[1]: round(w[4] * 0.35) for w in WOODS}, **{w[2]: round(w[4] * 0.35) for w in WOODS},
    # 농사
    # (2026-11-17 약 2배로: 작물만으로도 벌이가 되게. 가공품은 재료보다 조금 더)
    "WHEAT": 10, "CARROT": 12, "POTATO": 12, "BEETROOT": 10, "MELON_SLICE": 8,
    "HAY_BLOCK": 95, "BREAD": 35, "BAKED_POTATO": 16, "PUMPKIN_PIE": 50,
    "PUMPKIN": 40, "MELON": 75, "APPLE": 15, "EGG": 8, "HONEY_BOTTLE": 40, "HONEYCOMB": 30,
    "SUGAR_CANE": 15, "CACTUS": 15, "SWEET_BERRIES": 15, "GLOW_BERRIES": 30, "COCOA_BEANS": 25, "NETHER_WART": 40,
    # 낚시: 구우면 조금 더 받는다 (날생선 구매가보다는 낮게)
    "COD": 12, "SALMON": 15, "COOKED_COD": 18, "COOKED_SALMON": 22,
    "TROPICAL_FISH": 20, "PUFFERFISH": 15,
    "BONE_MEAL": 2, "BOW": 15, "LEAD": 30, "SPECTRAL_ARROW": 3,
    # 익힌 고기: 사냥꾼의 날고기(구매가 = 판매가 x3)를 사서 굽기만 해서는 이득이 없게
    "COOKED_BEEF": 14, "COOKED_PORKCHOP": 14, "COOKED_CHICKEN": 9, "COOKED_MUTTON": 11, "COOKED_RABBIT": 12,  # 드물게 낚이는 물고기는 조금 더
    # 광산에서 팔 수 있는 것은 석탄과 돌 종류뿐
    "COAL": 15, "CHARCOAL": 10, "COAL_BLOCK": 135, "COBBLESTONE": 1, "STONE": 4, "COBBLED_DEEPSLATE": 4,
    "DEEPSLATE": 5,
}
# 광물과 광물로 만든 물건은 어느 상인에게도 팔 수 없다 (광물은 직접 쓰는 자원)
NOSELL_WORDS = ("COPPER", "IRON", "GOLD", "DIAMOND", "EMERALD", "NETHERITE", "LAPIS", "REDSTONE", "QUARTZ",
                "AMETHYST", "CHAINMAIL", "GLOWSTONE", "BUCKET", "ANVIL", "CAULDRON", "SHEARS", "COMPASS", "CLOCK",
                "LIGHTNING_ROD", "FLINT_AND_STEEL", "BLAST_FURNACE", "SMITHING_TABLE", "SPYGLASS", "BELL", "SHIELD",
                "STONECUTTER", "TINTED_GLASS")
NOSELL_EXACT = {"LANTERN", "SOUL_LANTERN"}


SELL.update(HUNT_SELL)


def can_sell(material):
    if material.startswith("woodhaven:recipe:") or material.endswith(("_lamp", "_ammo", "_shell")):
        return False  # 레시피·램프·탄약은 되팔 수 없다
    return material not in NOSELL_EXACT and not any(w in material for w in NOSELL_WORDS)


# 경제 규모 배율 (2026-11-18): 나무·농사·낚시 한 시간 벌이를 약 6~10천원에서 약 2~3만원으로 (처음엔 5배였다가 3배로). 구매가·판매가를 같은 비율로 올려서
# 사서 되파는 차익이 생기지 않고, 책·설계도·램프처럼 "몇 시간어치"로 정한 값도 그대로 몇 시간어치가 된다.
# 보스 보상·열쇠 값, 의뢰 보상, 마을 목표도 같은 배율로 올렸다 (Boss.java, Quests.java).
PRICE_SCALE = 3


def unit_prices(i):
    buy, sell = _unit_prices(i)
    buy *= PRICE_SCALE
    sell *= PRICE_SCALE
    if buy > 0 and sell >= buy:
        sell = buy - 1
    return buy, sell


def _unit_prices(i):
    """묶음 가격 → 1개 구매가/판매가. 판매가는 항상 구매가보다 낮아서 사서 되파는 것으로는 돈을 벌 수 없다."""
    unit = i["price"] / i["amount"]
    if i.get("sellonly"):  # 광부의 광물: 살 수 없고 팔기만
        return 0, max(1, round(unit))
    if i.get("nosell") or not can_sell(i["material"]):
        return max(1, round(unit)), 0
    if i.get("sell"):  # 특산물처럼 판매가가 기준인 품목: 구매는 판매가의 2.5배
        return max(1, round(unit * 2.5)), max(1, int(unit))
    buy = max(1, round(unit))
    sell = SELL.get(i["material"], buy * SELL_RATIO)
    return buy, max(0, min(int(sell), buy - 1))


def yaml(shop_map):
    out = ["# 이 파일은 catalog.py가 만든다. 품목을 바꾸려면 catalog.py를 고치고 다시 실행하세요.",
           "# 가격 단위는 원, 1개 기준. buy: 구매가(0이면 살 수 없고 팔기만), sell: 판매가(0이면 팔 수 없음).",
           "# 게임에서 /wh reload 로 다시 불러옵니다.", "", "shops:"]

    PRICE_MULT = 2  # 2026-11-21: 상점가 전체 2배

    def items(lst, ind):
        rows = []
        for i in lst:
            if "buy_final" in i:  # 배율을 거치지 않고 최종 가격을 직접 정한 품목
                buy, sell = i["buy_final"], i["sell_final"]
            else:
                buy, sell = unit_prices(i)
                buy, sell = buy * PRICE_MULT, sell * PRICE_MULT
            rows.append(f"{ind}- {{material: \"{i['material']}\", buy: {buy}, sell: {sell}}}")
        return rows

    for sid, s in shop_map.items():
        out += [f"  {sid}:", f'    name: "{s["name"]}"', f'    title: "{s["title"]}"', f"    profession: {s['profession']}"]
        if "categories" in s:
            out.append("    categories:")
            for c in s["categories"]:
                out += [f'      - name: "{c["name"]}"', f"        icon: {c['icon']}", "        items:"]
                out += items(c["items"], "          ")
        else:
            out.append("    items:")
            out += items(s["items"], "      ")
        out.append("")
    return "\n".join(out)


if __name__ == "__main__":
    data = shops()
    Path(__file__).with_name("src").joinpath("shops.yml").write_text(yaml(data), encoding="utf-8")
    for sid, s in data.items():
        cats = s.get("categories") or [{"name": "-", "items": s["items"]}]
        print(sid, " / ".join(f"{c['name']} {len(c['items'])}" for c in cats))
