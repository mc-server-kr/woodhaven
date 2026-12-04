package kr.woodhaven.core;

import java.util.concurrent.ThreadLocalRandom;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.potion.PotionEffectType;

/**
 * 마법부여대에서 나오는 편의 인챈트의 효과 (장비를 입거나 들고 있는 동안 걸리는 것).
 * 신속 · 도약(신발) · 빠른 손(도구) · 자가 수리(모든 내구도 아이템) · 포만감(흉갑).
 * 야간 투시는 EnchantEffects, 경험 채굴은 ToolEnchants 에 있다.
 */
final class UtilityEnchants implements Listener {

    private static final EquipmentSlot[] GEAR = {EquipmentSlot.HAND, EquipmentSlot.OFF_HAND, EquipmentSlot.HEAD,
            EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private final WoodhavenPlugin plugin;
    private int beat;

    UtilityEnchants(WoodhavenPlugin plugin) {
        this.plugin = plugin;
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 20, 20);
    }

    private void tick() {
        beat++;
        boolean repair = beat % 5 == 0; // 5초마다
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            var inv = p.getInventory();
            int swift = Ench.level(inv.getBoots(), "swiftness");
            if (swift > 0) Ench.grant(p, PotionEffectType.SPEED, swift - 1, 60);
            int leap = Ench.level(inv.getBoots(), "leaping");
            if (leap > 0) Ench.grant(p, PotionEffectType.JUMP_BOOST, leap - 1, 60);
            int haste = Ench.level(inv.getItemInMainHand(), "quick_hands");
            if (haste > 0) Ench.grant(p, PotionEffectType.HASTE, haste - 1, 60);
            if (repair) selfRepair(p);
        }
    }

    /** 자가 수리: 5초마다 레벨만큼 내구도 회복 (수선보다 훨씬 느리다). 총 같은 커스텀 아이템은 제외 */
    private static void selfRepair(Player p) {
        var inv = p.getInventory();
        for (EquipmentSlot slot : GEAR) {
            ItemStack it = inv.getItem(slot);
            int lv = Ench.level(it, "self_repair");
            if (lv == 0 || CustomItems.idOf(it) != null) continue;
            if (!(it.getItemMeta() instanceof Damageable d) || d.getDamage() <= 0) continue;
            d.setDamage(Math.max(0, d.getDamage() - lv));
            it.setItemMeta(d);
            inv.setItem(slot, it);
        }
    }

    /** 포만감: 흉갑을 입으면 배고픔이 줄어들 때 레벨마다 25% 확률로 줄지 않는다 */
    @EventHandler(ignoreCancelled = true)
    public void onFood(FoodLevelChangeEvent e) {
        if (!(e.getEntity() instanceof Player p) || e.getFoodLevel() >= p.getFoodLevel()) return;
        int lv = Ench.level(p.getInventory().getChestplate(), "satiety");
        if (lv > 0 && ThreadLocalRandom.current().nextDouble() < lv * 0.25) e.setCancelled(true);
    }
}
