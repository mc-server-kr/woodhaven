package kr.woodhaven.core;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

/**
 * 바닐라에서 64개보다 적게 쌓이는 아이템(양동이·엔더 진주·스프·눈덩이·표지판 등, 내구도 없는 것)을 일반 블록처럼 64개까지 겹치게 한다.
 * 아이템마다 최대 스택 값을 직접 넣어 준다. 주울 때·떨어질 때·상자를 열 때 바로 바꾸고, 가방은 0.5초마다 바꾼 뒤 낱개를 합친다.
 */
final class Stackables implements Listener {

    static final int MAX = 64;

    private static final java.util.Map<Material, Boolean> CACHE = new java.util.EnumMap<>(Material.class);

    /** 바닐라 기본 최대 스택이 64 미만이고 내구도가 없는 아이템 (도구·방어구·활은 내구도와 겹치기가 같이 안 되고, 셜커 상자·가방·인챈트 책은 안에 든 것/상점 매칭 때문에 뺀다) */
    private static boolean stackable(Material m) {
        return CACHE.computeIfAbsent(m, k -> k.isItem() && !k.isAir() && k.getMaxStackSize() < MAX && k.getMaxDurability() == 0
                && k != Material.ENCHANTED_BOOK && k != Material.BUNDLE && !k.name().endsWith("SHULKER_BOX") && !k.name().endsWith("_BUNDLE"));
    }

    private static boolean target(ItemStack it) {
        return it != null && !it.isEmpty() && stackable(it.getType());
    }

    /** 이름·설명·인챈트 같은 것이 없는 평범한 아이템인가 (우리가 넣은 최대 스택 값만 있어도 평범한 것으로 본다) */
    static boolean plain(ItemStack it) {
        if (it == null || it.isEmpty()) return false;
        if (!it.hasItemMeta()) return true;
        ItemStack c = it.clone();
        var m = c.getItemMeta();
        m.setMaxStackSize(null);
        c.setItemMeta(m);
        return !c.hasItemMeta();
    }

    /** 최대 스택 값을 넣는다. 바뀌었으면 true */
    static boolean fix(ItemStack it) {
        if (!target(it)) return false;
        var m = it.getItemMeta();
        if (m.hasMaxStackSize() && m.getMaxStackSize() == MAX) return false;
        m.setMaxStackSize(MAX);
        it.setItemMeta(m);
        return true;
    }

    /** 칸 안의 대상을 모두 바꾸고, 같은 것끼리 앞 칸으로 합친다 */
    static void fixAndMerge(Inventory inv, int from, int to) {
        for (int i = from; i < to; i++) fix(inv.getItem(i));
        for (int i = from; i < to; i++) {
            ItemStack a = inv.getItem(i);
            if (!target(a) || a.getAmount() >= MAX) continue;
            for (int j = i + 1; j < to && a.getAmount() < MAX; j++) {
                ItemStack b = inv.getItem(j);
                if (!target(b) || !a.isSimilar(b)) continue;
                int move = Math.min(MAX - a.getAmount(), b.getAmount());
                a.setAmount(a.getAmount() + move);
                if (b.getAmount() == move) inv.setItem(j, null);
                else b.setAmount(b.getAmount() - move);
            }
        }
    }

    void tick(org.bukkit.Server server) {
        for (Player p : server.getOnlinePlayers()) {
            var inv = p.getInventory();
            fixAndMerge(inv, 0, 36);
            fix(inv.getItemInOffHand());
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent e) {
        ItemStack s = e.getItem().getItemStack();
        if (fix(s)) e.getItem().setItemStack(s);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpawn(ItemSpawnEvent e) {
        ItemStack s = e.getEntity().getItemStack();
        if (fix(s)) e.getEntity().setItemStack(s);
    }

    @EventHandler(ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent e) {
        Inventory top = e.getInventory();
        if (top.getHolder() instanceof org.bukkit.block.Container || top.getHolder() instanceof org.bukkit.block.DoubleChest) {
            fixAndMerge(top, 0, top.getSize());
        }
    }
}
