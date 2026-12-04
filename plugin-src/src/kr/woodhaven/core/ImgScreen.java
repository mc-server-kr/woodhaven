package kr.woodhaven.core;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/**
 * 강화대·열쇠 제작대의 이미지 창 도우미 (table_ui.py 의 배경 6장). 6줄 상자 창의 제목 자리에 글꼴 woodhaven:table_ui 글자 하나를 놓는다.
 * 카드는 그림 밑에 가려진 투명 칸(Gui.hidden)이고, 줄 2 가운데 열 한 칸만 진짜 아이템 아이콘이 올라온다.
 * 카드 3장이면 열 0~2 / 3~5 / 6~8, 2장(hub)이면 열 1~3 / 5~7, 줄은 1~4. 뒤로 = 줄 5 열 0~1, 닫기 = 8번 칸.
 */
final class ImgScreen implements Listener {

    static final int HUB_ENHANCE = 0, UPGRADE = 1, STONES = 2, HUB_KEY = 3, KEY_ROOT = 4, KEY_FROST = 5, ARMOR = 6, COMBINE = 7, STONE_BANDS = 8, STONES_FROST = 9, STONES_MOON = 10, KEY_MOON = 11, KEY_FIRE = 12, STONES_FIRE = 13, COMBINE2 = 14, KEY_WATER = 15, STONES_WATER = 16, HUB_KEY2 = 17, STONE_BANDS2 = 18, COMBINE3 = 19, POT = 20, KEY_SAND = 21, STONES_SAND = 22;
    private static final Key FONT = Key.key("woodhaven", "table_ui");

    /** 이미지 창을 쓰는 홀더는 이걸 구현한다 (아래 인벤토리 숨기기·드래그 막기에 쓰인다) */
    interface Holder extends InventoryHolder {
    }

    /** 이미지 창이지만 드래그·소지품 칸을 막지 않는 홀더 (요리 솥: 재료를 소지품에서 옮겨 넣어야 한다) */
    interface Free extends Holder {
    }

    private final WoodhavenPlugin plugin;

    ImgScreen(WoodhavenPlugin plugin) {
        this.plugin = plugin;
    }

    static boolean usable(WoodhavenPlugin plugin, Player p) {
        return plugin.menu != null && plugin.menu.hasPack(p);
    }

    static Inventory create(Holder h, int glyph) {
        return create(h, glyph, null);
    }

    /** 제목 줄에 기본 글꼴 글자를 얹는다: 그림 맨 위 띠(y 6~16)가 비어 있어서 거기에 "필요 재화" 같은 값이 보인다.
     *   는 글자 다음에 커서를 창 왼쪽(x 9)으로 되돌리는 간격이다 (build_pack.py) */
    static Inventory create(Holder h, int glyph, Component extra) {
        Component title = Component.text("" + (char) (0xE020 + glyph), NamedTextColor.WHITE).font(FONT);
        if (extra != null) {
            title = title.append(Component.text("", NamedTextColor.WHITE).font(FONT))
                    .append(extra.font(Key.key("minecraft", "default")));
        }
        return Bukkit.createInventory(h, 54, title);
    }

    /** 카드 번호: 카드 위가 아니면 -1 */
    static int card(int slot, boolean hub) {
        int r = slot / 9, c = slot % 9;
        if (r < 1 || r > 4) return -1;
        if (hub) return c >= 1 && c <= 3 ? 0 : c >= 5 && c <= 7 ? 1 : -1;
        return c / 3;
    }

    /** 방어구 화면의 카드 4장(2×2): 위 줄 = 줄 1~2, 아래 줄 = 줄 3~4, 왼쪽 = 열 0~3, 오른쪽 = 열 5~8. 번호는 왼쪽 위부터 */
    static int card4(int slot) {
        int r = slot / 9, c = slot % 9;
        if (r < 1 || r > 4 || (c > 3 && c < 5)) return -1;
        return ((r - 1) / 2) * 2 + (c >= 5 ? 1 : 0);
    }

    /** 조합 화면의 카드 6장(3열 x 2줄): 줄 1~2 / 3~4, 열 0~2 / 3~5 / 6~8. 번호는 왼쪽 위부터 */
    static int card6(int slot) {
        int r = slot / 9, c = slot % 9;
        if (r < 1 || r > 4) return -1;
        return ((r - 1) / 2) * 3 + c / 3;
    }

    static void card6(Inventory inv, int k, ItemStack tip, ItemStack icon) {
        int row0 = 1 + (k / 3) * 2, col0 = (k % 3) * 3;
        for (int r = 0; r < 2; r++) for (int c = 0; c < 3; c++) inv.setItem((row0 + r) * 9 + col0 + c, tip);
        if (icon != null) inv.setItem(row0 * 9 + col0, icon);
    }

    /** 방어구 카드 k 에 투명 설명 칸을 깔고, 카드 왼쪽 위 칸에 아이콘을 올린다 */
    static void card4(Inventory inv, int k, ItemStack tip, ItemStack icon) {
        int row0 = 1 + (k / 2) * 2, col0 = k % 2 == 0 ? 0 : 5;
        for (int r = 0; r < 2; r++) for (int c = 0; c < 4; c++) inv.setItem((row0 + r) * 9 + col0 + c, tip);
        if (icon != null) inv.setItem(row0 * 9 + col0, icon);
    }

    static boolean back(int slot) {
        return slot / 9 == 5 && slot % 9 <= 1;
    }

    static boolean close(int slot) {
        return slot == 8;
    }

    /** k번째 카드에 투명 설명 칸을 깔고, icon 이 있으면 줄 2 가운데 칸에 올린다 */
    static void card(Inventory inv, boolean hub, int k, ItemStack tip, ItemStack icon) {
        int first = hub ? (k == 0 ? 1 : 5) : k * 3;
        for (int r = 1; r <= 4; r++) for (int c = 0; c < 3; c++) inv.setItem(r * 9 + first + c, tip);
        if (icon != null) inv.setItem(2 * 9 + first + 1, icon);
    }

    /** 진짜 아이템 it 의 이름·설명을 그대로 가진 투명 칸 (카드 전체에 깔아서 어디에 올려도 같은 설명이 나온다) */
    static ItemStack tip(ItemStack it) {
        ItemStack t = it.clone();
        t.setType(org.bukkit.Material.GRAY_STAINED_GLASS_PANE);
        t.setAmount(1);
        org.bukkit.inventory.meta.ItemMeta m = t.getItemMeta();
        m.setItemModel(new org.bukkit.NamespacedKey("woodhaven", "menu_blank"));
        if (m instanceof org.bukkit.inventory.meta.Damageable d) { // 총의 탄 막대(내구도)가 칸마다 비쳐 보이지 않게
            d.setDamage(0);
            d.setMaxDamage(null);
        }
        t.setItemMeta(m);
        return t;
    }

    static void addCommon(Inventory inv, boolean withBack) {
        inv.setItem(8, Gui.hidden("닫기", NamedTextColor.GRAY));
        if (withBack) {
            ItemStack b = Gui.hidden("뒤로", NamedTextColor.YELLOW);
            inv.setItem(45, b);
            inv.setItem(46, b);
        }
    }

    /** 그림 창 아래의 내 인벤토리 칸을 화면에서만 비운다 (진짜 인벤토리는 그대로) */
    void hideBelow(Player p) {
        if (p.getOpenInventory().getTopInventory().getHolder() instanceof Holder) FakeInventory.hidePlayerSlots(p, 54);
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (p.isOnline() && p.getOpenInventory().getTopInventory().getHolder() instanceof Holder) {
                FakeInventory.hidePlayerSlots(p, 54);
            }
        });
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Holder && !(e.getView().getTopInventory().getHolder() instanceof Free)) e.setCancelled(true);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (e.getInventory().getHolder() instanceof Holder && e.getPlayer() instanceof Player p) {
            plugin.getServer().getScheduler().runTask(plugin, () -> FakeInventory.restore(p));
        }
    }
}
