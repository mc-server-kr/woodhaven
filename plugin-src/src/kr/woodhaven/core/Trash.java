package kr.woodhaven.core;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/** /쓰레기통: 창을 닫을 때 안에 남은 아이템이 사라진다. 닫기 전까지는 꺼낼 수 있고, 닫으면 몇 개를 버렸는지 알려 준다 */
final class Trash implements Listener {

    private static final class Holder implements InventoryHolder {
        private Inventory inv;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    static void open(Player p) {
        Holder h = new Holder();
        h.inv = Bukkit.createInventory(h, 54, Component.text("쓰레기통 - 닫으면 안의 물건이 사라집니다", NamedTextColor.RED));
        p.openInventory(h.inv);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder) || !(e.getPlayer() instanceof Player p)) return;
        int kinds = 0, items = 0;
        for (ItemStack it : e.getInventory().getContents()) {
            if (it == null || it.isEmpty()) continue;
            kinds++;
            items += it.getAmount();
        }
        if (kinds == 0) return;
        p.sendMessage(Component.text("[쓰레기통] ", NamedTextColor.GRAY)
                .append(Component.text(kinds + "종류 " + items + "개를 버렸습니다 (되돌릴 수 없습니다)", NamedTextColor.WHITE)));
        p.playSound(p.getLocation(), Sound.BLOCK_LAVA_EXTINGUISH, 0.4f, 1.4f);
    }
}
