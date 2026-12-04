package kr.woodhaven.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

/**
 * 생활 램프 / 전투 램프 옵션: 정의, 무작위 굴림, 아이템 PDC 저장, 설명(lore) 표시.
 * 저장 형식: "id:v1:v2|id:v1" (생활은 woodhavencore:life_opts, 전투는 woodhavencore:combat_opts)
 */
final class LampOptions {

    /** 대상: COMMON(그 램프를 쓸 수 있는 모든 아이템), PICKAXE, AXE, SHOVEL, HOE, ROD(낚싯대), WEAPON, ARMOR */
    enum Target { COMMON, PICKAXE, AXE, SHOVEL, HOE, ROD, WEAPON, ARMOR }

    /** 수치 범위: min ~ max, step 단위 */
    record Range(double min, double max, double step) {
        double roll() {
            int steps = (int) Math.round((max - min) / step);
            return Math.round((min + step * ThreadLocalRandom.current().nextInt(steps + 1)) * 1000) / 1000.0;
        }
    }

    record Opt(String id, boolean combat, Target target, String text, Range... ranges) {}

    static final Map<String, Opt> OPTS = new LinkedHashMap<>();

    private static void opt(String id, boolean combat, Target t, String text, Range... r) {
        OPTS.put(id, new Opt(id, combat, t, text, r));
    }

    private static Range r(double min, double max, double step) {
        return new Range(min, max, step);
    }

    static {
        // ---- 생활: 도구 컨셉에 맞게 (농장 동물과 뼛가루는 괭이, 경험치만 모든 도구 공통)
        // 곡괭이=채굴·탄약 재료, 도끼=벌목, 삽=땅파기, 괭이=농사·가축, 낚싯대=낚시 (도구가 하는 일을 직접 키우는 옵션)
        opt("xp_bonus", false, Target.COMMON, "경험치 획득 시 {0}% 확률로 획득량 +{1}", r(20, 50, 1), r(3, 5, 1));
        opt("tool_haste", false, Target.COMMON, "블록을 캘 때마다 {0}초간 성급함", r(3, 8, 1));
        opt("pick_smelt", false, Target.PICKAXE, "광물을 캐면 주괴(구워진 상태)로 드롭 (섬세한 손길과 함께 불가)");
        opt("pick_area", false, Target.PICKAXE, "블록 채굴 시 {0} 1칸 동시 채굴 (야생 한정)", r(0, 1, 1));
        opt("axe_up", false, Target.AXE, "원목 채굴 시 위로 {0}칸까지 원목 동시 채굴 (야생 한정)", r(3, 5, 1));
        opt("axe_extra", false, Target.AXE, "원목 채굴 시 {0}% 확률로 원목 {1}개 추가", r(10, 40, 1), r(1, 2, 1));
        opt("shovel_glass", false, Target.SHOVEL, "모래를 캐면 유리 블록으로 드롭");
        opt("shovel_flint", false, Target.SHOVEL, "자갈 채굴 시 {0}% 확률로 부싯돌 {1}개 추가", r(20, 60, 1), r(1, 3, 1));
        opt("hoe_crop", false, Target.HOE, "농작물 수확 시 {0}% 확률로 작물 {1}개 추가", r(20, 50, 1), r(1, 3, 1));
        opt("hoe_seed", false, Target.HOE, "농작물 수확 시 {0}% 확률로 씨앗 {1}개 추가", r(20, 50, 1), r(1, 3, 1));
        opt("harvest_bonemeal", false, Target.HOE, "농작물 수확 시 {0}% 확률로 뼛가루 {1}개", r(10, 50, 1), r(1, 2, 1));
        opt("hoe_special", false, Target.HOE, "농작물 수확 시 {0}% 확률로 특산 작물(토마토·양배추·옥수수·양파·딸기 중 하나) {1}개", r(5, 25, 1), r(1, 2, 1));
        opt("hoe_xp", false, Target.HOE, "농작물 수확 시 {0}% 확률로 경험치 {1} 획득", r(30, 70, 1), r(3, 8, 1));
        opt("hoe_golden", false, Target.HOE, "농작물 수확 시 {0}% 확률로 수확량 두 배 (이번 수확 작물 전부)", r(3, 12, 1));
        opt("rod_fast", false, Target.ROD, "낚시 입질 대기 시간 {0}% 감소", r(10, 40, 1));
        opt("rod_extra", false, Target.ROD, "물고기를 낚으면 {0}% 확률로 {1}마리 추가", r(10, 40, 1), r(1, 2, 1));
        // ---- 전투 (공통 = 무기·방어구)
        opt("lifesteal", true, Target.COMMON, "생명력 흡수 {0}", r(0.5, 1.5, 0.1));
        opt("crit_chance", true, Target.COMMON, "크리티컬 확률 {0}%", r(1, 10, 0.5));
        opt("crit_damage", true, Target.COMMON, "크리티컬 대미지 {0}%", r(1, 10, 0.5));
        opt("dodge", true, Target.COMMON, "회피 확률 {0}%", r(0.5, 5, 0.1));
        opt("low_hp_attack", true, Target.COMMON, "체력이 {0}% 이하일 때 공격력 +{1}", r(10, 25, 0.1), r(3, 7, 0.1));
        opt("crit_stack", true, Target.COMMON, "크리티컬 공격 시 {0}초간 크리티컬 대미지 +{1}% (최대 5중첩, 크리티컬 옵션 필요)",
                r(5, 20, 1), r(5, 10, 0.1));
        opt("kill_monster", true, Target.WEAPON, "몬스터 처치 시 {0}% 확률로 전리품 {1}개 추가", r(10, 50, 1), r(1, 2, 1));
        opt("attack", true, Target.WEAPON, "공격력 +{0}", r(0.5, 5, 0.1));
        opt("execute", true, Target.WEAPON, "타격 시 {0}% 확률로 체력 {1}% 이하인 대상 즉시 처치 (보스 불가)",
                r(0.1, 3, 0.1), r(10, 30, 1));
        opt("armor_health", true, Target.ARMOR, "체력 +{0}칸", r(0.5, 3, 0.5));
        opt("armor_saturation", true, Target.ARMOR, "피격 시 {0}% 확률로 포화 1초", r(1, 2, 0.1));
    }

    static NamespacedKey LIFE_KEY, COMBAT_KEY, HEALTH_MOD;

    static void init(WoodhavenPlugin plugin) {
        LIFE_KEY = new NamespacedKey(plugin, "life_opts");
        COMBAT_KEY = new NamespacedKey(plugin, "combat_opts");
        HEALTH_MOD = new NamespacedKey(plugin, "lamp_health");
    }

    // ------------------------------------------------------------ 아이템 종류

    static Target toolKind(Material m) {
        String n = m.name();
        if (n.endsWith("_PICKAXE")) return Target.PICKAXE;
        if (n.endsWith("_AXE")) return Target.AXE;
        if (n.endsWith("_SHOVEL")) return Target.SHOVEL;
        if (n.endsWith("_HOE")) return Target.HOE;
        if (m == Material.FISHING_ROD) return Target.ROD;
        return null;
    }

    static boolean isWeapon(Material m) {
        String n = m.name();
        return n.endsWith("_SWORD") || n.endsWith("_AXE") || m == Material.TRIDENT || m == Material.MACE;
    }

    /** 총(커스텀 아이템)인가: 당근 낚싯대가 바탕이라 재질만으로는 알 수 없다 */
    static boolean isGun(ItemStack it) {
        return it != null && !it.isEmpty() && Guns.GUNS.containsKey(CustomItems.idOf(it));
    }

    static EquipmentSlot armorSlot(Material m) {
        String n = m.name();
        if (n.endsWith("_HELMET") || m == Material.TURTLE_HELMET) return EquipmentSlot.HEAD;
        if (n.endsWith("_CHESTPLATE")) return EquipmentSlot.CHEST;
        if (n.endsWith("_LEGGINGS")) return EquipmentSlot.LEGS;
        if (n.endsWith("_BOOTS")) return EquipmentSlot.FEET;
        return null;
    }

    /** 이 램프로 이 아이템에 붙을 수 있는 옵션 목록 (없으면 빈 목록 = 램프를 쓸 수 없는 아이템) */
    static List<Opt> eligible(ItemStack item, boolean combat) {
        Material m = item.getType();
        List<Opt> out = new ArrayList<>();
        Target tool = toolKind(m);
        boolean weapon = isWeapon(m) || isGun(item), armor = armorSlot(m) != null;
        if (!combat && tool == null) return out;
        if (combat && !weapon && !armor) return out;
        for (Opt o : OPTS.values()) {
            if (o.combat() != combat) continue;
            boolean ok = switch (o.target()) {
                case COMMON -> true;
                case WEAPON -> weapon;
                case ARMOR -> armor;
                default -> o.target() == tool;
            };
            if (ok) out.add(o);
        }
        return out;
    }

    // ------------------------------------------------------------ 굴림 / 저장

    /** 램프 한 번 = 옵션 1개 (다시 쓰면 그 옵션이 새로 바뀐다). 바닐라 인챈트와는 별개 */
    static Map<String, double[]> roll(List<Opt> pool) {
        Opt o = pool.get(ThreadLocalRandom.current().nextInt(pool.size()));
        double[] v = new double[o.ranges().length];
        for (int i = 0; i < v.length; i++) v[i] = o.ranges()[i].roll();
        Map<String, double[]> out = new LinkedHashMap<>();
        out.put(o.id(), v);
        return out;
    }

    static Map<String, double[]> read(ItemStack item, boolean combat) {
        Map<String, double[]> out = new LinkedHashMap<>();
        if (item == null || item.isEmpty() || !item.hasItemMeta()) return out;
        String s = item.getItemMeta().getPersistentDataContainer().get(combat ? COMBAT_KEY : LIFE_KEY,
                PersistentDataType.STRING);
        if (s == null || s.isEmpty()) return out;
        for (String part : s.split("\\|")) {
            String[] f = part.split(":");
            if (!OPTS.containsKey(f[0])) continue; // 없어진 옵션(예: 광물 등급 보너스)은 예전 아이템에 남아 있어도 무시
            double[] v = new double[f.length - 1];
            for (int i = 1; i < f.length; i++) v[i - 1] = Double.parseDouble(f[i]);
            out.put(f[0], v);
        }
        return out;
    }

    static void write(ItemStack item, boolean combat, Map<String, double[]> opts) {
        StringBuilder sb = new StringBuilder();
        opts.forEach((id, v) -> {
            if (sb.length() > 0) sb.append('|');
            sb.append(id);
            for (double d : v) sb.append(':').append(d);
        });
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(combat ? COMBAT_KEY : LIFE_KEY, PersistentDataType.STRING, sb.toString());
        if (combat) applyHealth(item, meta, opts);
        item.setItemMeta(meta);
        refreshLore(item);
    }

    /** 방어구 체력 옵션은 아이템 능력치로 넣는다 (기본 방어력은 유지) */
    private static void applyHealth(ItemStack item, ItemMeta meta, Map<String, double[]> opts) {
        EquipmentSlot slot = armorSlot(item.getType());
        if (slot == null) return;
        if (!meta.hasAttributeModifiers()) {
            // 능력치를 하나라도 직접 넣으면 바닐라 기본 방어력이 사라지므로 기본값을 먼저 복사한다
            item.getType().getDefaultAttributeModifiers(slot).forEach(meta::addAttributeModifier);
        }
        // 부위마다 다른 키: 같은 키면 여러 방어구의 체력이 합쳐지지 않고 덮어써진다
        NamespacedKey key = new NamespacedKey(HEALTH_MOD.getNamespace(), HEALTH_MOD.getKey() + "_" + slot.name().toLowerCase());
        var existing = meta.getAttributeModifiers(Attribute.MAX_HEALTH);
        if (existing != null) {
            new ArrayList<>(existing).stream().filter(m -> m.getKey().equals(key))
                    .forEach(m -> meta.removeAttributeModifier(Attribute.MAX_HEALTH, m));
        }
        double[] hp = opts.get("armor_health");
        if (hp != null) {
            meta.addAttributeModifier(Attribute.MAX_HEALTH, new AttributeModifier(key, hp[0] * 2,
                    AttributeModifier.Operation.ADD_NUMBER, slot.getGroup()));
        }
    }

    static String describe(String id, double[] v) {
        Opt o = OPTS.get(id);
        String t = o.text();
        for (int i = 0; i < v.length; i++) {
            String val;
            if (id.equals("pick_area")) val = v[i] == 0 ? "상·하" : "상·하·좌·우";
            else val = v[i] == Math.floor(v[i]) ? String.valueOf((long) v[i]) : String.valueOf(v[i]);
            t = t.replace("{" + i + "}", val);
        }
        return t;
    }

    private static final String LIFE_HEAD = "◆ 생활 옵션", COMBAT_HEAD = "◆ 전투 옵션", LINE = "  ▸ ";

    static void refreshLore(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        PlainTextComponentSerializer plain = PlainTextComponentSerializer.plainText();
        List<Component> lore = new ArrayList<>();
        if (meta.lore() != null) {
            for (Component c : meta.lore()) {
                String s = plain.serialize(c);
                if (!s.equals(LIFE_HEAD) && !s.equals(COMBAT_HEAD) && !s.startsWith(LINE)) lore.add(c);
            }
        }
        item.setItemMeta(meta);
        for (boolean combat : new boolean[]{false, true}) {
            Map<String, double[]> opts = read(item, combat);
            if (opts.isEmpty()) continue;
            lore.add(Component.text(combat ? COMBAT_HEAD : LIFE_HEAD, combat ? NamedTextColor.RED : NamedTextColor.GREEN)
                    .decoration(TextDecoration.ITALIC, false));
            opts.forEach((id, v) -> lore.add(Component.text(LINE + describe(id, v), NamedTextColor.GRAY)
                    .decoration(TextDecoration.ITALIC, false)));
        }
        meta = item.getItemMeta();
        meta.lore(lore);
        item.setItemMeta(meta);
    }

    /** 장비 전체(손 + 방어구)의 전투 옵션 첫 번째 수치 합계 */
    static double sum(org.bukkit.entity.Player p, String id, int index) {
        return combine(p, id, index, false);
    }

    /** 장비 중 가장 큰 값 (크리티컬 중첩처럼 합치면 안 되는 옵션) */
    static double max(org.bukkit.entity.Player p, String id, int index) {
        return combine(p, id, index, true);
    }

    private static double combine(org.bukkit.entity.Player p, String id, int index, boolean useMax) {
        double total = 0;
        var inv = p.getInventory();
        ItemStack[] gear = {inv.getItemInMainHand(), inv.getHelmet(), inv.getChestplate(), inv.getLeggings(),
                inv.getBoots()};
        for (int i = 0; i < gear.length; i++) {
            ItemStack it = gear[i];
            if (it == null || it.isEmpty()) continue;
            // 무기 옵션은 손에 든 무기만, 방어구 옵션은 입은 방어구만
            if (i == 0 && !isWeapon(it.getType()) && !isGun(it)) continue;
            if (i > 0 && armorSlot(it.getType()) == null) continue;
            double[] v = read(it, true).get(id);
            if (v != null && v.length > index) total = useMax ? Math.max(total, v[index]) : total + v[index];
        }
        return total;
    }
}
