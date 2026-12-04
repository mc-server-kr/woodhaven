package kr.woodhaven.core;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;

/**
 * 램프가 주는 특수 인챈트. 램프 종류(생활/전투)와 아이템 종류에 맞는 것만 나온다:
 * 곡괭이에는 채굴, 도끼에는 벌목, 삽에는 굴착, 괭이에는 농사, 낚싯대에는 낚시 인챈트.
 * 마법부여대에서 나오는 인챈트(build_datapack.py 의 table)는 여기에 없다. 최대 레벨은 build_datapack.py 와 같아야 한다.
 */
final class LampEnchants {

    enum Kind { PICKAXE, AXE, SHOVEL, HOE, ROD, MELEE, BOW, HELMET, CHEST, LEGS, BOOTS }

    record Def(String id, boolean combat, int max, Set<Kind> kinds) {}

    private static Def life(String id, int max, Kind... kinds) {
        return new Def(id, false, max, EnumSet.copyOf(List.of(kinds)));
    }

    private static Def combat(String id, int max, Kind... kinds) {
        return new Def(id, true, max, EnumSet.copyOf(List.of(kinds)));
    }

    static final List<Def> ALL = List.of(
            // ---- 전투: 검·도끼 (상태 이상)
            combat("lightning", 3, Kind.MELEE), combat("poison_strike", 3, Kind.MELEE), combat("frost_strike", 3, Kind.MELEE),
            combat("bleed", 3, Kind.MELEE), combat("stun", 3, Kind.MELEE),
            // ---- 전투: 활·석궁 (원거리)
            combat("explosive_arrow", 3, Kind.BOW), combat("frost_arrow", 3, Kind.BOW), combat("poison_arrow", 3, Kind.BOW),
            // ---- 전투: 방어구 (부위마다 하나씩 컨셉이 다르다)
            combat("alert", 1, Kind.HELMET), combat("emergency_shield", 3, Kind.CHEST), combat("counter", 3, Kind.CHEST),
            combat("fire_immunity", 3, Kind.LEGS), combat("sprint", 2, Kind.LEGS), combat("landing_shock", 3, Kind.BOOTS),
            // ---- 생활: 곡괭이 (채굴)
            life("auto_smelt", 1, Kind.PICKAXE), life("excavate", 1, Kind.PICKAXE), life("ore_blessing", 3, Kind.PICKAXE),
            life("cave_sight", 1, Kind.PICKAXE),
            // ---- 생활: 도끼 (벌목)
            life("forest_blessing", 3, Kind.AXE), life("auto_plant", 1, Kind.AXE),
            // ---- 생활: 삽 (굴착)
            life("wide_dig", 1, Kind.SHOVEL), life("treasure_dig", 3, Kind.SHOVEL),
            // ---- 생활: 괭이 (농사)
            life("bountiful", 3, Kind.HOE), life("replant", 1, Kind.HOE), life("wide_hand", 1, Kind.HOE),
            life("fertile_touch", 2, Kind.HOE),
            // ---- 생활: 낚싯대 (낚시)
            life("treasure_fishing", 3, Kind.ROD), life("big_catch", 3, Kind.ROD), life("auto_cook", 1, Kind.ROD),
            life("auto_reel", 1, Kind.ROD),
            // ---- 생활: 곡괭이·도끼·삽·괭이·낚싯대 공통 (모든 도구)
            life("magnet", 1, Kind.PICKAXE, Kind.AXE, Kind.SHOVEL, Kind.HOE, Kind.ROD));

    /** 이 아이템이 해당하는 종류들 (도끼는 생활 도구이면서 전투 무기) */
    static Set<Kind> kindsOf(Material m) {
        String n = m.name();
        Set<Kind> k = EnumSet.noneOf(Kind.class);
        if (n.endsWith("_PICKAXE")) k.add(Kind.PICKAXE);
        if (n.endsWith("_AXE")) {
            k.add(Kind.AXE);
            k.add(Kind.MELEE);
        }
        if (n.endsWith("_SHOVEL")) k.add(Kind.SHOVEL);
        if (n.endsWith("_HOE")) k.add(Kind.HOE);
        if (m == Material.FISHING_ROD) k.add(Kind.ROD);
        if (n.endsWith("_SWORD")) k.add(Kind.MELEE); // 검·도끼만 (삼지창·철퇴는 램프 옵션만)
        if (m == Material.BOW || m == Material.CROSSBOW) k.add(Kind.BOW);
        if (n.endsWith("_HELMET") || m == Material.TURTLE_HELMET) k.add(Kind.HELMET);
        if (n.endsWith("_CHESTPLATE")) k.add(Kind.CHEST);
        if (n.endsWith("_LEGGINGS")) k.add(Kind.LEGS);
        if (n.endsWith("_BOOTS")) k.add(Kind.BOOTS);
        return k;
    }

    private static boolean fits(Def d, ItemStack item, boolean combat) {
        if (d.combat() != combat) return false;
        Set<Kind> kinds = LampOptions.isGun(item) ? EnumSet.of(Kind.BOW) : kindsOf(item.getType()); // 총 = 활·석궁과 같은 종류
        return d.kinds().stream().anyMatch(kinds::contains) && Ench.get(d.id()) != null;
    }

    /** 이 램프로 이 아이템에 인챈트를 줄 수 있는 종류인가 (이미 다 붙어 있어도 true) */
    static boolean supports(ItemStack item, boolean combat) {
        return ALL.stream().anyMatch(d -> fits(d, item, combat));
    }

    /** 지금 새로 붙을 수 있는 것: 아직 없고, 이미 붙은 인챈트와 같이 붙을 수 있는 것 */
    static List<Def> candidates(ItemStack item, boolean combat) {
        List<Def> out = new ArrayList<>();
        for (Def d : ALL) {
            if (!fits(d, item, combat)) continue;
            Enchantment e = Ench.get(d.id());
            if (item.getEnchantmentLevel(e) > 0) continue;
            boolean conflict = item.getEnchantments().keySet().stream().anyMatch(have -> have.conflictsWith(e));
            if (!conflict) out.add(d);
        }
        return out;
    }

    /** 마법부여대에서 나오는 인챈트와 그 대표 아이템 (build_datapack.py 의 table 과 같아야 한다) */
    private static final String[][] TABLE_SAMPLES = {{"night_vision", "IRON_HELMET"}, {"swiftness", "IRON_BOOTS"},
            {"leaping", "IRON_BOOTS"}, {"xp_mining", "IRON_PICKAXE"}, {"quick_hands", "IRON_SHOVEL"},
            {"self_repair", "IRON_SWORD"}, {"satiety", "IRON_CHESTPLATE"}};
    private static final Material[] SAMPLE = {Material.IRON_PICKAXE, Material.IRON_AXE, Material.IRON_SHOVEL,
            Material.IRON_HOE, Material.FISHING_ROD, Material.IRON_SWORD, Material.BOW, Material.IRON_HELMET,
            Material.IRON_CHESTPLATE, Material.IRON_LEGGINGS, Material.IRON_BOOTS};

    /** 관리자 점검 (/wh enchtest): 등록 여부, 붙는 아이템, 마법부여대 등장 여부(보물=안 나옴), 램프 후보 */
    @SuppressWarnings("deprecation")
    static List<String> selfTest() {
        List<String> out = new ArrayList<>();
        int bad = 0;
        for (Def d : ALL) {
            Enchantment e = Ench.get(d.id());
            if (e == null) {
                out.add("§c없음(데이터팩 확인): " + d.id());
                bad++;
                continue;
            }
            boolean fits = false;
            for (Kind k : d.kinds()) {
                for (Material m : SAMPLE) if (kindsOf(m).contains(k) && e.canEnchantItem(new ItemStack(m))) fits = true;
            }
            if (!fits) { out.add("§c어떤 아이템에도 안 붙음: " + d.id()); bad++; }
            if (!e.isTreasure()) { out.add("§c마법부여대에 나올 수 있음(램프 전용이어야 함): " + d.id()); bad++; }
            if (e.getMaxLevel() != d.max()) { out.add("§c최대 레벨 불일치: " + d.id() + " " + e.getMaxLevel() + "≠" + d.max()); bad++; }
        }
        for (String[] t : TABLE_SAMPLES) {
            Enchantment e = Ench.get(t[0]);
            if (e == null) { out.add("§c없음(데이터팩 확인): " + t[0]); bad++; continue; }
            if (e.isTreasure()) { out.add("§c마법부여대에 안 나옴(나와야 함): " + t[0]); bad++; }
            if (!e.canEnchantItem(new ItemStack(Material.valueOf(t[1])))) { out.add("§c안 붙음: " + t[0] + " ← " + t[1]); bad++; }
        }
        StringBuilder pools = new StringBuilder();
        for (Material m : SAMPLE) {
            int life = candidates(new ItemStack(m), false).size(), combat = candidates(new ItemStack(m), true).size();
            pools.append(m.name().replace("IRON_", "").toLowerCase()).append(' ').append(life).append('/').append(combat).append("  ");
        }
        out.add("램프 후보 수 (생활/전투): " + pools);
        out.add(bad == 0 ? "§a인챈트 점검 통과: 램프 전용 " + ALL.size() + "종 + 마법부여대 " + TABLE_SAMPLES.length + "종"
                : "§c문제 " + bad + "건");
        return out;
    }

    /** 후보 중 하나를 골라 붙이고 돌려준다 (없으면 null). 레벨은 낮을수록 잘 나온다 */
    static Def give(ItemStack item, boolean combat, int[] levelOut) {
        List<Def> pool = candidates(item, combat);
        if (pool.isEmpty()) return null;
        Def d = pool.get(ThreadLocalRandom.current().nextInt(pool.size()));
        int lv = 1;
        while (lv < d.max() && ThreadLocalRandom.current().nextDouble() < 0.35) lv++;
        item.addUnsafeEnchantment(Ench.get(d.id()), lv);
        levelOut[0] = lv;
        return d;
    }
}
