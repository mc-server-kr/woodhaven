package kr.woodhaven.core;

import java.util.ArrayList;
import java.util.List;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/**
 * 관리자용 /wh items: 우드헤이븐 커스텀 아이템을 종류별 탭으로 보고 클릭해서 받는 창 (크리에이티브 탭 대신).
 * 아래 줄: 이전 / 탭 7개(보스·열쇠·강화, 총·탄약, 무기·도구, 램프, 작물·요리, 레시피, 전체) / 다음.
 */
final class ItemBrowser implements Listener {

    private static final String[] CATS = {"보스·열쇠·강화", "총·탄약", "무기·도구", "램프", "작물·요리", "레시피", "전체"};
    private static final Material[] CAT_ICONS = {Material.TRIAL_KEY, Material.CROSSBOW, Material.IRON_SWORD, Material.LANTERN,
            Material.WHEAT, Material.BOOK, Material.CHEST};

    static final class Holder implements InventoryHolder {
        final int cat, page;
        Inventory inv;

        Holder(int cat, int page) {
            this.cat = cat;
            this.page = page;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private static boolean isBoss(String id) {
        return id.startsWith("key_") || id.startsWith("shard_") || id.startsWith("essence_") || id.startsWith("relic_")
                || id.startsWith("enhance_") || id.startsWith("boss_");
    }

    private static boolean isGun(String id) {
        return Guns.GUNS.containsKey(id) || Guns.AMMO.containsKey(id) || id.startsWith("ammo");
    }

    private static int category(String id) {
        if (id.startsWith("recipe:")) return 5;
        if (isBoss(id)) return 0;
        if (isGun(id)) return 1;
        if (CustomItems.WEAPONS.containsKey(id)) return 2;
        if (id.endsWith("_lamp")) return 3;
        return 4;
    }

    private static List<String> ids(int cat) {
        List<String> all = new ArrayList<>(CustomItems.DEFS.keySet());
        CustomItems.RECIPES.keySet().forEach(r -> all.add("recipe:" + r));
        if (cat >= CATS.length - 1) return all;
        all.removeIf(id -> category(id) != cat);
        return all;
    }

    void open(Player p, int page) {
        open(p, 0, page);
    }

    void open(Player p, int cat, int page) {
        cat = Math.max(0, Math.min(cat, CATS.length - 1));
        List<String> all = ids(cat);
        int pages = Math.max(1, (all.size() + 44) / 45);
        Holder h = new Holder(cat, Math.max(0, Math.min(page, pages - 1)));
        Inventory inv = Bukkit.createInventory(h, 54,
                Component.text("우드헤이븐 아이템 · " + CATS[cat] + " (" + (h.page + 1) + "/" + pages + ")"));
        h.inv = inv;
        for (int i = 0; i < 45 && h.page * 45 + i < all.size(); i++) {
            inv.setItem(i, CustomItems.create(all.get(h.page * 45 + i), 1));
        }
        if (h.page > 0) inv.setItem(45, ShopManager.plainItem(Material.ARROW, "이전 페이지"));
        for (int c = 0; c < CATS.length; c++) {
            inv.setItem(46 + c, Gui.icon(CAT_ICONS[c], (c == h.cat ? "▶ " : "") + CATS[c], c == h.cat ? NamedTextColor.GOLD : NamedTextColor.WHITE,
                    "!" + ids(c).size() + "개"));
        }
        if (h.page + 1 < pages) inv.setItem(53, ShopManager.plainItem(Material.ARROW, "다음 페이지"));
        p.openInventory(inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Holder h)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != e.getView().getTopInventory()) return;
        int slot = e.getSlot();
        if (slot == 45) {
            open(p, h.cat, h.page - 1);
        } else if (slot == 53) {
            open(p, h.cat, h.page + 1);
        } else if (slot >= 46 && slot <= 52) {
            open(p, slot - 46, 0);
        } else if (slot < 45) {
            ItemStack it = e.getCurrentItem();
            if (it == null || it.isEmpty()) return;
            String id = CustomItems.idOf(it);
            // 좌클릭 1개, Shift+클릭 한 세트
            int n = e.isShiftClick() ? it.getType().getMaxStackSize() : 1;
            p.getInventory().addItem(CustomItems.create(id, n));
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }
}
