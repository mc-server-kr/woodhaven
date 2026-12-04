package kr.woodhaven.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

/**
 * 우드헤이븐 커스텀 아이템: 바닐라 아이템 + 리소스팩 모델(woodhaven:<id>) + 이름/설명 + PDC 표식.
 * 리소스팩을 거절해도 기능은 그대로 (모양만 바탕 아이템으로 보임).
 */
final class CustomItems {

    record Def(String id, Material base, String name, NamedTextColor color, List<String> lore) {}

    /** 무기 능력치: 표시값 = 1(기본) + damage, 4(기본) + speed */
    record Weapon(double damage, double speed, double reach, double knockback, double breakSpeed) {}

    static NamespacedKey KEY;
    static final Map<String, Def> DEFS = new LinkedHashMap<>();
    static final Map<String, Weapon> WEAPONS = new LinkedHashMap<>();

    static void init(WoodhavenPlugin plugin) {
        KEY = new NamespacedKey(plugin, "item");
        // 작물: 씨앗과 수확물
        crop("tomato", "토마토", Material.APPLE);
        crop("cabbage", "양배추", Material.BEETROOT);
        crop("corn", "옥수수", Material.BAKED_POTATO); // 당근 바탕이면 당근이 들어가는 조합법에 끼어든다
        crop("onion", "양파", Material.BEETROOT); // 감자 바탕이면 화로에서 구운 감자가 되어버림
        crop("strawberry", "딸기", Material.SWEET_BERRIES);
        crop("pepper", "고추", Material.GLOW_BERRIES);
        crop("garlic", "마늘", Material.BEETROOT);
        crop("blueberry", "블루베리", Material.SWEET_BERRIES);
        crop("rice", "쌀", Material.BEETROOT);
        // 황금 품종: 수확할 때 드물게 하나 섞여 나온다. 요리 재료로 쓰면 요리 등급이 오른다
        for (String c : new String[]{"tomato", "cabbage", "corn", "onion", "strawberry", "pepper", "garlic", "blueberry", "rice"}) {
            Def base = DEFS.get(c);
            def("gold_" + c, base.base(), "황금 " + base.name(), NamedTextColor.GOLD, "아주 드문 황금 품종", "요리 재료로 쓰면 요리 등급이 올라갑니다 (판매가 2.5배)");
        }
        def("compost", Material.CLAY_BALL, "퇴비", NamedTextColor.GREEN, "작물에 우클릭하면 성장이 한 단계 빨라집니다");
        def("watering_can", Material.CLOCK, "물뿌리개 I", NamedTextColor.AQUA, "3×3 농지에 물을 줍니다", "물 블록에 우클릭해서 채우세요");
        def("watering_can_2", Material.CLOCK, "물뿌리개 II", NamedTextColor.GOLD, "3×3 농지에 물을 줍니다", "물 블록에 우클릭해서 채우세요");
        def("watering_can_3", Material.CLOCK, "물뿌리개 III", NamedTextColor.LIGHT_PURPLE, "5×5 농지에 물을 줍니다", "물 블록에 우클릭해서 채우세요");
        def("sprinkler", Material.LIGHTNING_ROD, "스프링클러", NamedTextColor.AQUA, "놓으면 1분마다 둘레 3x3 (8칸)의 작물에 저절로 물을 줍니다",
                "물이 없어도 돼요 (청크가 로드되어 있을 때만 돌아가요)", "바닥에 우클릭해서 놓고, 빈 손 Shift+우클릭으로 회수");
        def("sprinkler_2", Material.LIGHTNING_ROD, "고급 스프링클러", NamedTextColor.GOLD, "1분마다 둘레 5x5 (24칸)의 작물에 물을 줍니다",
                "물이 없어도 돼요 (청크가 로드되어 있을 때만 돌아가요)", "바닥에 우클릭해서 놓고, 빈 손 Shift+우클릭으로 회수");
        def("sprinkler_3", Material.LIGHTNING_ROD, "최고급 스프링클러", NamedTextColor.LIGHT_PURPLE, "1분마다 둘레 7x7 (48칸)의 작물에 물을 줍니다",
                "물이 없어도 돼요 (청크가 로드되어 있을 때만 돌아가요)", "바닥에 우클릭해서 놓고, 빈 손 Shift+우클릭으로 회수");
        def(CookingPot.ITEM_ID, Material.CAULDRON, "요리 솥", NamedTextColor.GOLD, "바닥에 우클릭해서 놓고, 우클릭하면 요리 창이 열립니다",
                "황금 작물이 들어가면 요리 등급이 오르고, 끓일 때 타이밍을 맞추면 더 오를 수 있어요", "빈 손 Shift+우클릭으로 회수");
        // 램프 (오른손에 들고 왼손 아이템에 옵션 1개 부여)
        def("life_lamp", Material.PAPER, "생활 램프", NamedTextColor.GREEN,
                "왼손에 곡괭이·도끼·삽·괭이·낚싯대, 오른손에 램프를 들고 우클릭",
                "생활 옵션 1개(다시 쓰면 바뀜) + 그 도구에 맞는 특수 인챈트 1개(쌓임)");
        def("combat_lamp", Material.PAPER, "전투 램프", NamedTextColor.RED,
                "왼손에 무기·활·방어구, 오른손에 램프를 들고 우클릭",
                "전투 옵션 1개(다시 쓰면 바뀜) + 그 장비에 맞는 특수 인챈트 1개(쌓임)");
        // 보스 재료 (고목의 수호자에게서만 나온다. 쓰임은 마을 장식·다음 조합법: 시제품에서는 아직 모으기만 한다)
        def("boss_heartwood", Material.AMETHYST_SHARD, "고목의 심재", NamedTextColor.GOLD,
                "고목의 수호자에게서 얻은 단단한 속살", "마을 장식과 다음 조합법에 쓰일 재료 (준비 중)");
        def("boss_frost_crystal", Material.PRISMARINE_CRYSTALS, "서리 결정", NamedTextColor.AQUA,
                "서리 거인에게서 얻은 차가운 결정", "다음 조합법에 쓰일 재료 (준비 중)");
        // 보스 열쇠와 진행 재료 (보스 x 단계). 모델은 woodhaven:<id>, 아이콘은 key_icons.py 임시본 → 나중에 사용자 모델로 교체
        String[][] bosses = {{"root", "고목", "고목의 수호자"}, {"frost", "서리", "서리 거인"}, {"moon", "마녀", "달빛 마녀"}, {"fire", "화염", "용암 군주 이그니스"}, {"water", "물결", "심해의 군주 나르가스"}, {"sand", "모래", "모래 신전의 정령 테라크"}};
        def("boss_ember_heart", Material.MAGMA_CREAM, "불꽃 심장", NamedTextColor.RED,
                "용암 군주 이그니스에게서 얻은 타오르는 심장", "열쇠 조각 6개 = 불꽃 심장 1개, 불꽃 심장 10개 = 정수 1개 (강화대 조합)");
        def("boss_nargas_scale", Material.PRISMARINE_CRYSTALS, "나르가스의 비늘", NamedTextColor.DARK_AQUA,
                "심해의 군주 나르가스에게서 얻은 푸른 비늘", "열쇠 조각 6개 = 나르가스의 비늘 1개, 나르가스의 비늘 10개 = 정수 1개 (강화대 조합)");
        def("boss_terrak_core", Material.GLOWSTONE_DUST, "테라크의 태양 핵", NamedTextColor.YELLOW,
                "모래 신전의 정령 테라크의 가슴에서 떨어져 나온 호박빛 핵", "열쇠 조각 6개 = 태양 핵 1개, 태양 핵 10개 = 정수 1개 (강화대 조합)");
        def("boss_moon_dust", Material.GLOW_INK_SAC, "달빛 마녀의 마력 결정", NamedTextColor.LIGHT_PURPLE,
                "달빛 마녀에게서 얻은 마력이 응축된 결정", "열쇠 조각 6개 = 마력 결정 1개, 마력 결정 10개 = 정수 1개 (강화대 조합)");
        String[] tierNames = {"보통", "어려움", "지옥"};
        NamedTextColor[] tierColors = {NamedTextColor.GREEN, NamedTextColor.GOLD, NamedTextColor.RED};
        for (String[] b : bosses) {
            for (int t = 1; t <= 3; t++) {
                def("key_" + b[0] + "_" + t, Material.TRIAL_KEY, b[1] + "의 열쇠 [" + tierNames[t - 1] + "]", tierColors[t - 1],
                        b[2] + "의 방을 여는 열쇠", "입구 제단에서 [" + tierNames[t - 1] + "]로 입장하면 1개 소모됩니다",
                        "보스전에 실패하면 돌려받아요");
            }
            def("shard_" + b[0], Material.DISC_FRAGMENT_5, b[1] + "의 열쇠 조각", NamedTextColor.GREEN,
                    b[2] + "에게서 얻은 조각", "어려움·지옥 열쇠를 만드는 재료 (열쇠 제작대)");
            def("essence_" + b[0], Material.ECHO_SHARD, b[1] + "의 정수", NamedTextColor.GOLD,
                    b[2] + "[어려움]에서 얻는 정수", "지옥 열쇠와 강화석의 재료");
            def("relic_" + b[0], Material.NETHER_STAR, b[1] + "의 유물", NamedTextColor.RED,
                    b[2] + "[지옥]에서 얻는 희귀한 유물", "상급 강화석과 특별한 제작의 재료");
        }
        // 나르가스(물 보스) 전용 이름: 위 공통 이름을 덮어쓴다 (모델링 요청서의 이름과 같다)
        for (int t = 1; t <= 3; t++) {
            def("key_water_" + t, Material.TRIAL_KEY, "심연의 문열쇠 [" + tierNames[t - 1] + "]", tierColors[t - 1],
                    "심해의 군주 나르가스의 신전을 여는 열쇠", "입구 제단에서 [" + tierNames[t - 1] + "]로 입장하면 1개 소모됩니다",
                    "보스전에 실패하면 돌려받아요");
        }
        def("shard_water", Material.DISC_FRAGMENT_5, "물결 각인 조각", NamedTextColor.GREEN,
                "심해의 군주 나르가스에게서 얻은 조각", "어려움·지옥 열쇠를 만드는 재료 (열쇠 제작대)");
        def("essence_water", Material.ECHO_SHARD, "심해의 정수", NamedTextColor.GOLD,
                "심해의 군주 나르가스[어려움]에서 얻는 정수", "지옥 열쇠와 강화석의 재료");
        def("relic_water", Material.NETHER_STAR, "가라앉은 왕관", NamedTextColor.RED,
                "심해의 군주 나르가스[지옥]에서 얻는 희귀한 왕관", "상급 강화석(해일)과 특별한 제작의 재료");
        // 테라크(모래 보스) 전용 이름: 위 공통 이름을 덮어쓴다
        for (int t = 1; t <= 3; t++) {
            def("key_sand_" + t, Material.TRIAL_KEY, "태양 신전의 열쇠 [" + tierNames[t - 1] + "]", tierColors[t - 1],
                    "모래 신전의 정령 테라크의 신전을 여는 열쇠", "입구 제단에서 [" + tierNames[t - 1] + "]로 입장하면 1개 소모됩니다",
                    "보스전에 실패하면 돌려받아요");
        }
        def("shard_sand", Material.DISC_FRAGMENT_5, "태양 각인 조각", NamedTextColor.GREEN,
                "모래 신전의 정령 테라크에게서 얻은 조각", "어려움·지옥 열쇠를 만드는 재료 (열쇠 제작대)");
        def("essence_sand", Material.ECHO_SHARD, "사막의 정수", NamedTextColor.GOLD,
                "모래 신전의 정령 테라크[어려움]에서 얻는 정수", "지옥 열쇠와 강화석의 재료");
        def("relic_sand", Material.NETHER_STAR, "잠든 태양의 원반", NamedTextColor.RED,
                "모래 신전의 정령 테라크[지옥]에서 얻는 신전의 태양 원반", "상급 강화석(태양)과 특별한 제작의 재료");
        // 설치형 제작대: 바닥에 우클릭으로 설치(저장됨), 빈 손 Shift+우클릭으로 회수
        def("key_table", Material.FLETCHING_TABLE, "열쇠 제작대", NamedTextColor.GOLD, "보스 열쇠를 만드는 제작대", "바닥에 우클릭해서 설치, 빈 손 Shift+우클릭으로 회수");
        def("enhance_table", Material.SMITHING_TABLE, "강화대", NamedTextColor.GOLD, "총과 방어구를 강화하고 강화석을 만드는 제작대", "바닥에 우클릭해서 설치, 빈 손 Shift+우클릭으로 회수");
        // 강화석: 강화대에서 보스 재료로 만들고, 총 강화에 쓴다
        // 구간마다 3종: 고목(1~3) +1~+10강, 서리(4~6) +11~+20강, 달빛(7~9) +21~+30강. 구간 안에서 하급 1~3단계, 중급 4~6단계, 상급 7~10단계
        String[] bandNames = {"고목", "서리", "마녀", "업화", "심연", "태양"};
        String[] waterStone = {"물방울 강화석", "파도 강화석", "해일 강화석"}; // 41~50강 (나르가스)
        String[] sandStone = {"모래알 강화석", "사암 강화석", "태양 강화석"}; // 51~60강 (테라크)
        String[] tierLabel = {"하급", "중급", "상급"};
        String[] tierRange = {"1~3", "4~6", "7~10"};
        Material[] stoneBase = {Material.GLOWSTONE_DUST, Material.BLAZE_POWDER, Material.GHAST_TEAR};
        NamedTextColor[] stoneColor = {NamedTextColor.GREEN, NamedTextColor.GOLD, NamedTextColor.LIGHT_PURPLE};
        for (int band = 0; band < bandNames.length; band++) {
            for (int t = 1; t <= 3; t++) {
                def("enhance_stone_" + (band * 3 + t), stoneBase[t - 1], band == 4 ? waterStone[t - 1] : band == 5 ? sandStone[t - 1] : bandNames[band] + "의 " + tierLabel[t - 1] + " 강화석", stoneColor[t - 1],
                        "강화대에서 총·방어구를 +" + (band * 10 + 1) + "~+" + (band * 10 + 10) + "강으로 올릴 때 쓰는 돌",
                        "그 구간의 " + tierRange[t - 1] + "단계에 쓰입니다");
            }
        }
        // 허수아비: 세우면 둘레 3x3 청크가 플레이어 없이도 계속 로드되어 돌아간다
        def("scarecrow", Material.STICK, "허수아비", NamedTextColor.GOLD, "세운 자리 둘레 3x3 청크가 플레이어가 없어도 계속 돌아갑니다",
                "작물이 자라고 농장 장치가 움직여요", "바닥에 우클릭해서 세우고, 빈 손 Shift+우클릭으로 회수");
        // 요리
        def("tomato_soup", Material.BEETROOT_SOUP, "토마토 수프", NamedTextColor.GOLD, "먹으면 잠시 재생");
        def("onion_soup", Material.MUSHROOM_STEW, "양파 수프", NamedTextColor.GOLD, "먹으면 잠시 성급함 (채굴 속도↑)");
        def("cabbage_roll", Material.COOKED_BEEF, "양배추 롤", NamedTextColor.GOLD, "먹으면 잠시 저항");
        def("grilled_corn", Material.BAKED_POTATO, "구운 옥수수", NamedTextColor.GOLD, "든든한 간식");
        def("corn_bread", Material.BREAD, "옥수수빵", NamedTextColor.GOLD, "든든한 빵");
        def("strawberry_cake", Material.CAKE, "딸기 케이크", NamedTextColor.LIGHT_PURPLE, "놓고 함께 나눠 먹는 케이크");
        def("veggie_stew", Material.RABBIT_STEW, "채소 스튜", NamedTextColor.GOLD, "먹으면 잠시 재생");
        def("tomato_pasta", Material.MUSHROOM_STEW, "토마토 파스타", NamedTextColor.GOLD, "먹으면 1분간 힘");
        def("corn_chowder", Material.BEETROOT_SOUP, "옥수수 수프", NamedTextColor.GOLD, "먹으면 1분간 흡수 (추가 체력)");
        def("fish_platter", Material.COOKED_SALMON, "생선 구이 정식", NamedTextColor.GOLD,
                "먹으면 3분간 수중 호흡, 1분간 돌고래의 우아함");
        def("strawberry_toast", Material.BREAD, "딸기잼 토스트", NamedTextColor.GOLD, "먹으면 1분간 신속");
        def("onion_pie", Material.PUMPKIN_PIE, "양파 파이", NamedTextColor.GOLD, "먹으면 1분간 화염 저항");
        def("strawberry_milk", Material.HONEY_BOTTLE, "딸기 우유", NamedTextColor.LIGHT_PURPLE, "마시면 20초간 신속 II");
        def("honey_corn", Material.BAKED_POTATO, "꿀 옥수수", NamedTextColor.GOLD, "먹으면 잠시 강한 재생");
        def("spicy_stew", Material.RABBIT_STEW, "매운 고추 스튜", NamedTextColor.GOLD, "먹으면 90초간 화염 저항, 30초간 힘");
        def("garlic_rice", Material.MUSHROOM_STEW, "마늘 볶음밥", NamedTextColor.GOLD, "먹으면 2분간 추가 체력");
        def("blueberry_pie", Material.PUMPKIN_PIE, "블루베리 파이", NamedTextColor.LIGHT_PURPLE, "먹으면 3분간 야간 투시");
        def("rice_ball", Material.BAKED_POTATO, "주먹밥", NamedTextColor.GOLD, "먹으면 30초간 신속");
        def("curry_rice", Material.BEETROOT_SOUP, "카레라이스", NamedTextColor.GOLD, "먹으면 1분간 힘, 10초간 재생");
        def("garlic_bread", Material.BREAD, "마늘빵", NamedTextColor.GOLD, "먹으면 1분간 점프 강화");
        def("blueberry_smoothie", Material.HONEY_BOTTLE, "블루베리 스무디", NamedTextColor.LIGHT_PURPLE, "마시면 30초간 신속 II");
        def("pepper_chicken", Material.COOKED_CHICKEN, "고추 치킨", NamedTextColor.GOLD, "먹으면 90초간 힘");
        def("rice_porridge", Material.MUSHROOM_STEW, "쌀죽", NamedTextColor.GOLD, "먹으면 15초간 재생, 1분간 흡수");
        def("blueberry_pancake", Material.BREAD, "블루베리 팬케이크", NamedTextColor.LIGHT_PURPLE, "먹으면 3분간 행운");
        // 무기
        weapon("forest_sword", Material.IRON_SWORD, "숲지기의 검", new Weapon(6, -2.4, 0, 0, 0),
                "적을 쓰러뜨리면 체력을 조금 회복");
        weapon("woodsman_greataxe", Material.IRON_AXE, "벌목꾼의 대도끼", new Weapon(9, -3.2, 0, 0, 0.3),
                "무겁고 강하다. 들고 있으면 캐는 속도 +30%");
        weapon("lake_harpoon", Material.IRON_SWORD, "호숫가 작살", new Weapon(5, -2.6, 1.0, 0, 0),
                "공격 거리 +1칸");
        weapon("smith_hammer", Material.IRON_AXE, "대장장이의 망치", new Weapon(11, -3.4, 0, 1.5, 0),
                "매우 느리지만 강하고 멀리 밀쳐낸다");
        weapon("frost_dagger", Material.IRON_SWORD, "서리 단검", new Weapon(3, -1.0, 0, 0, 0),
                "빠르다. 맞은 적이 잠시 느려진다");
        weapon("moonlight_rapier", Material.IRON_SWORD, "달빛 세검", new Weapon(4, -1.6, 0, 0, 0),
                "빠르다. 밤에는 피해 +3");
        weapon("wolf_machete", Material.IRON_SWORD, "늑대이빨 마체테", new Weapon(5, -2.2, 0, 0, 0),
                "25% 확률로 출혈 (3초간 시듦)");
        weapon("steel_claymore", Material.IRON_SWORD, "강철 대검", new Weapon(9, -3.0, 0, 0, 0),
                "묵직한 대검. 휩쓸기 공격");
        weapon("shadow_dagger", Material.IRON_SWORD, "그림자 단검", new Weapon(3, -0.8, 0, 0, 0),
                "아주 빠르다. 처치하면 3초간 투명·신속");
        weapon("storm_harpoon", Material.IRON_SWORD, "폭풍 작살", new Weapon(6, -2.7, 1.0, 0, 0),
                "공격 거리 +1칸. 비가 오면 15% 확률로 번개 (+4 피해)");
        // 총 (당근 낚싯대 바탕: 우클릭에 원래 동작이 없고 내구도 막대로 탄을 보여 준다)
        for (Guns.Gun g : Guns.GUNS.values()) def(g.id(), Material.BOW, g.name(), NamedTextColor.GOLD);
        // 수렵 섬: 사냥 재료·희귀 전리품·포획총(그물총)·포획 그물·휘슬·제작대
        hunt("deer_hide", Material.LEATHER, "사슴 가죽", NamedTextColor.WHITE, "바람 초원의 사슴에게서 얻는다");
        hunt("deer_antler", Material.BONE, "사슴뿔", NamedTextColor.YELLOW, "포획총 강화 재료");
        hunt("boar_hide", Material.RABBIT_HIDE, "멧돼지 가죽", NamedTextColor.WHITE, "뿌리 숲의 멧돼지에게서 얻는다");
        hunt("boar_tusk", Material.QUARTZ, "멧돼지 엄니", NamedTextColor.YELLOW, "포획총 강화 재료");
        hunt("wolf_pelt", Material.WHITE_WOOL, "늑대 털가죽", NamedTextColor.WHITE, "잿빛 협곡의 늑대에게서 얻는다");
        hunt("wolf_fang", Material.FLINT, "늑대 송곳니", NamedTextColor.YELLOW, "포획총 강화 재료");
        hunt("eagle_feather", Material.FEATHER, "독수리 깃털", NamedTextColor.WHITE, "하늘 암봉의 독수리에게서 얻는다");
        hunt("eagle_talon", Material.TURTLE_SCUTE, "독수리 발톱", NamedTextColor.YELLOW, "포획총 강화 재료");
        hunt("shark_tooth", Material.PRISMARINE_SHARD, "상어 이빨", NamedTextColor.WHITE, "푸른 이빨 해역의 상어에게서 얻는다");
        hunt("shark_fin", Material.NAUTILUS_SHELL, "상어 지느러미", NamedTextColor.YELLOW, "포획총 강화 재료");
        hunt("white_antler", Material.BONE, "흰 사슴의 뿔", NamedTextColor.GOLD, "희귀 개체의 전리품");
        hunt("king_tusk", Material.QUARTZ, "큰엄니", NamedTextColor.GOLD, "희귀 개체의 전리품");
        hunt("alpha_fang", Material.FLINT, "우두머리의 송곳니", NamedTextColor.GOLD, "희귀 개체의 전리품");
        hunt("golden_feather", Material.FEATHER, "황금 깃털", NamedTextColor.GOLD, "희귀 개체의 전리품");
        hunt("megalodon_tooth", Material.PRISMARINE_SHARD, "거대 상어의 이빨", NamedTextColor.GOLD, "희귀 개체의 전리품");
        hunt("capture_gun", Material.CARROT_ON_A_STICK, "포획총 (그물총)", NamedTextColor.GOLD, "우클릭으로 포획 그물를 쏜다", "체력을 깎은 수렵 섬 동물을 맞히면 확률로 포획");
        hunt("capture_dart", Material.TRIPWIRE_HOOK, "포획 그물", NamedTextColor.YELLOW, "포획총에 넣어 쏘는 그물");
        hunt("moonstone", Material.PRISMARINE_CRYSTALS, "월광석", NamedTextColor.AQUA, "사냥꾼의 총 강화 재료", "수렵 섬 월광석 광산·바위굴의 광맥에서 캔다");
        hunt("mount_whistle", Material.NAME_TAG, "탈것 휘슬", NamedTextColor.AQUA, "포획한 동물을 부르는 휘슬");
        hunt("capture_scroll", Material.PAPER, "포획 스크롤", NamedTextColor.AQUA, "우클릭: 50% 확률로 그 동물의 휘슬을 얻는다", "실패하면 스크롤이 사라진다");
        NO_MODEL.add("capture_scroll"); // 리소스팩 모델이 아직 없어 바닐라 종이 모양
        hunt("hunt_stone", Material.AMETHYST_SHARD, "사냥 강화석", NamedTextColor.AQUA, "수렵 강화대에서 사냥꾼의 총·포획총을 강화하는 재료", "수렵 제작대에서 월광석 20개로 만든다");  // 모델: hunt_items.py → scroll_items.py 가 팩에 넣는다
        hunt("capture_table", Material.LOOM, "수렵 제작대", NamedTextColor.GOLD, "포획총·사냥꾼의 총·포획 그물·사냥꾼의 탄환을 만드는 제작대", "바닥에 우클릭해서 설치, 빈 손 Shift+우클릭으로 회수");
        hunt("hunt_upgrade_table", Material.GRINDSTONE, "수렵 강화대", NamedTextColor.GOLD, "손에 든 포획총·사냥꾼의 총을 월광석으로 강화하는 제작대", "바닥에 우클릭해서 설치, 빈 손 Shift+우클릭으로 회수");
        def("pistol_ammo", Material.IRON_NUGGET, "권총탄", NamedTextColor.YELLOW, "권총·리볼버에 쓰는 탄약");
        def("hunter_ammo", Material.GOLD_NUGGET, "사냥꾼의 탄환", NamedTextColor.YELLOW, "사냥꾼의 총 전용 탄환 (수렵 제작대·수렵 섬 사냥꾼)");
        def("rifle_ammo", Material.IRON_NUGGET, "소총탄", NamedTextColor.YELLOW, "돌격소총·저격총·사냥용 소총에 쓰는 탄약");
        def("shotgun_shell", Material.IRON_NUGGET, "산탄", NamedTextColor.YELLOW, "산탄총에 쓰는 탄약");
    }

    /** 레시피 아이템 (지식의 책): id → (요리/무기 이름, 무기인지) */
    record RecipeInfo(String name, boolean weapon) {}

    static final Map<String, RecipeInfo> RECIPES = new LinkedHashMap<>();
    static String recipeNamespace;

    static Material baseOf(String id) {
        if (id.startsWith("recipe:")) return Material.KNOWLEDGE_BOOK;
        Def d = DEFS.get(id);
        return d == null ? null : d.base();
    }

    private static ItemStack recipeBook(String recipeId, int amount) {
        RecipeInfo r = RECIPES.get(recipeId);
        ItemStack item = new ItemStack(Material.KNOWLEDGE_BOOK, amount);
        org.bukkit.inventory.meta.KnowledgeBookMeta meta = (org.bukkit.inventory.meta.KnowledgeBookMeta) item.getItemMeta();
        meta.addRecipe(new NamespacedKey(recipeNamespace, recipeId));
        meta.setItemModel(new NamespacedKey("woodhaven", r.weapon() ? "recipe_weapon" : "recipe_food"));
        meta.displayName(Component.text((r.weapon() ? "설계도: " : "요리법: ") + r.name(),
                r.weapon() ? NamedTextColor.AQUA : NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(Component.text("우클릭해서 배우면 제작할 수 있다", NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false)));
        meta.getPersistentDataContainer().set(KEY, PersistentDataType.STRING, "recipe:" + recipeId);
        item.setItemMeta(meta);
        return item;
    }

    private static void crop(String id, String name, Material produce) {
        def(id + "_seeds", Material.WHEAT_SEEDS, name + " 씨앗", NamedTextColor.GREEN, "갈아 둔 밭에 심을 수 있다");
        def(id, produce, name, NamedTextColor.WHITE, "우드헤이븐 특산물");
    }

    private static void def(String id, Material base, String name, NamedTextColor color, String... lore) {
        DEFS.put(id, new Def(id, base, name, color, List.of(lore)));
    }

    /** 리소스팩 모델이 아직 없는 아이템: item_model 을 붙이지 않아 바탕 아이템 모양으로 보인다 */
    static final java.util.Set<String> NO_MODEL = new java.util.HashSet<>();

    /** 수렵 섬 아이템 (모델은 hunt_items.py → models/items/<id>) */
    private static void hunt(String id, Material base, String name, NamedTextColor color, String... lore) {
        def(id, base, name, color, lore);
    }

    private static void weapon(String id, Material base, String name, Weapon w, String lore) {
        def(id, base, name, NamedTextColor.AQUA, lore);
        WEAPONS.put(id, w);
    }

    static boolean exists(String id) {
        return id.startsWith("recipe:") ? RECIPES.containsKey(id.substring(7)) : DEFS.containsKey(id);
    }

    static ItemStack create(String id, int amount) {
        if (id.startsWith("recipe:")) return recipeBook(id.substring(7), amount);
        Def d = DEFS.get(id);
        ItemStack item = new ItemStack(d.base(), amount);
        ItemMeta meta = item.getItemMeta();
        if (!NO_MODEL.contains(id)) meta.setItemModel(new NamespacedKey("woodhaven", id.startsWith("watering_can_") ? "watering_can" : id));
        meta.displayName(Component.text(d.name(), d.color()).decoration(TextDecoration.ITALIC, false));
        List<Component> lore = new ArrayList<>();
        for (String l : d.lore()) {
            lore.add(Component.text(l, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        }
        Guns.Gun gun = Guns.GUNS.get(id);
        meta.lore(gun != null ? Guns.lore(gun) : lore);
        meta.getPersistentDataContainer().set(KEY, PersistentDataType.STRING, id);
        if (id.equals("strawberry_milk") || id.equals("blueberry_smoothie")) meta.setMaxStackSize(64); // 바탕(꿀병)은 16개까지라서 늘려 둔다
        if (gun != null) Guns.decorate(meta, gun, new NamespacedKey(KEY.getNamespace(), "gun_ammo"));
        Weapon w = WEAPONS.get(id);
        if (w != null) {
            // 능력치를 직접 지정하면 바탕 아이템의 기본 능력치는 사라지므로 전부 적는다
            add(meta, Attribute.ATTACK_DAMAGE, id, w.damage());
            add(meta, Attribute.ATTACK_SPEED, id, w.speed());
            add(meta, Attribute.ENTITY_INTERACTION_RANGE, id, w.reach());
            add(meta, Attribute.ATTACK_KNOCKBACK, id, w.knockback());
            if (w.breakSpeed() != 0) {
                meta.addAttributeModifier(Attribute.BLOCK_BREAK_SPEED, new AttributeModifier(
                        new NamespacedKey(KEY.getNamespace(), id + "_break_speed"), w.breakSpeed(),
                        AttributeModifier.Operation.MULTIPLY_SCALAR_1, EquipmentSlotGroup.MAINHAND));
            }
        }
        item.setItemMeta(meta);
        return item;
    }

    private static void add(ItemMeta meta, Attribute attr, String id, double amount) {
        if (amount == 0) return;
        meta.addAttributeModifier(attr, new AttributeModifier(
                new NamespacedKey(KEY.getNamespace(), id + "_" + attr.getKey().getKey()), amount,
                AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
    }

    /** 커스텀 아이템이면 id, 아니면 null */
    static String idOf(ItemStack item) {
        if (item == null || item.isEmpty() || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(KEY, PersistentDataType.STRING);
    }
}
