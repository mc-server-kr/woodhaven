package kr.woodhaven.core;

import java.util.HashMap;
import java.util.Map;

import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** 우드헤이븐 전용 인챈트(데이터팩 woodhaven:*) 조회와 공통 도우미 */
final class Ench {

    private static final Map<String, Enchantment> CACHE = new HashMap<>();

    private Ench() {
    }

    /** 데이터팩에 없으면 null (그 인챈트는 없는 것으로 취급) */
    static Enchantment get(String id) {
        return CACHE.computeIfAbsent(id, k -> Registry.ENCHANTMENT.get(new NamespacedKey("woodhaven", k)));
    }

    /** 폐지한 인챈트: 효과를 끄고 램프에서도 안 나오며, 접속할 때 가진 아이템에서 떼어 낸다 (데이터팩 등록은 남겨 두어 옛 아이템이 깨지지 않게 한다) */
    static final String[] RETIRED = {"auto_sawmill"};

    static void stripRetired(org.bukkit.entity.Player p) {
        var inv = p.getInventory();
        java.util.List<ItemStack> all = new java.util.ArrayList<>(java.util.Arrays.asList(inv.getContents()));
        all.addAll(java.util.Arrays.asList(inv.getArmorContents()));
        all.addAll(java.util.Arrays.asList(p.getEnderChest().getContents()));
        for (ItemStack it : all) {
            if (it == null || it.isEmpty()) continue;
            for (String id : RETIRED) {
                Enchantment e = get(id);
                if (e != null && it.getEnchantmentLevel(e) > 0) it.removeEnchantment(e);
            }
        }
    }

    static int level(ItemStack item, String id) {
        if (item == null || item.isEmpty()) return 0;
        Enchantment e = get(id);
        return e == null ? 0 : item.getEnchantmentLevel(e);
    }

    /**
     * 인챈트가 주는 추가 피해. 무기 스킬 피해와 같은 방식(DEALING)이라 램프 옵션·다른 인챈트가 다시 붙지 않고,
     * 무적 시간 때문에 씹히지 않으며 가해자는 처치 기여로 인정된다.
     */
    static void hurt(Player by, org.bukkit.entity.LivingEntity target, double amount) {
        boolean prev = WeaponSkills.DEALING;
        WeaponSkills.DEALING = true;
        try {
            target.setNoDamageTicks(0);
            if (by != null) target.damage(amount, by);
            else target.damage(amount);
        } finally {
            WeaponSkills.DEALING = prev;
        }
    }

    /**
     * 장비가 거는 포션 효과. 이미 더 강하거나 더 오래가는 효과(물약·명령어·무한)가 있으면 건드리지 않는다.
     * 짧게 자주 다시 걸어서 장비를 벗으면 곧 사라지게 하고, 아이콘·입자는 숨긴다.
     */
    static void grant(Player p, PotionEffectType type, int amplifier, int ticks) {
        PotionEffect cur = p.getPotionEffect(type);
        if (cur != null && (cur.isInfinite() || cur.getAmplifier() > amplifier
                || (cur.getAmplifier() == amplifier && cur.getDuration() > ticks))) {
            return;
        }
        p.addPotionEffect(new PotionEffect(type, ticks, amplifier, true, false, false));
    }
}
