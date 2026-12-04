package kr.woodhaven.core;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import com.earth2me.essentials.api.Economy;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

/**
 * 서버 메뉴 (Shift+F 또는 /메뉴). 버튼은 여섯 개: 야생 · 집 · 상점 / 보스 · 쓰레기통 · 친구에게 이동.
 * 숙련도(/숙련도)·의뢰(/의뢰 또는 광장 게시판)·도움말은 일부러 넣지 않았다 (업데이트 제안서의 메뉴 기준).
 * 버튼마다 가로 3칸(가운데에 픽셀 아이콘, 양옆은 어두운 칸)이라 어디를 눌러도 된다.
 * 총을 들고 Shift+F 는 매의 눈이라 메뉴가 열리지 않는다 (Guns 가 먼저 처리).
 */
final class Menu implements Listener {

    private static final String[] NAMES = {"야생", "집", "상점", "보스", "쓰레기통", "친구에게 이동"};

    private static final class MenuHolder implements InventoryHolder {
        Inventory inv;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private static final class FriendsHolder implements InventoryHolder {
        Inventory inv;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private final WoodhavenPlugin plugin;
    private final SkillManager skills;

    Menu(WoodhavenPlugin plugin, SkillManager skills) {
        this.plugin = plugin;
        this.skills = skills;
    }

    private static final Material PANE = Material.BLACK_STAINED_GLASS_PANE;

    /** 이미지 메뉴 창 식별용 (슬롯 칸은 이미지 밑에 깔린 클릭 영역일 뿐이다) */
    private static final class ImageHolder implements InventoryHolder {
        Inventory inv;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    /** 리소스팩을 받은 플레이어만 이미지 메뉴를 본다. 못 받았거나 거절했으면 아래 칸 메뉴(openPlain)가 열린다 */
    private final java.util.Set<java.util.UUID> packLoaded = new java.util.HashSet<>();
    private static final net.kyori.adventure.key.Key FONT = net.kyori.adventure.key.Key.key("woodhaven", "menu");
    private static final net.kyori.adventure.key.Key DEFAULT_FONT = net.kyori.adventure.key.Key.key("minecraft", "default");

    @EventHandler
    public void onPack(org.bukkit.event.player.PlayerResourcePackStatusEvent e) {
        if (!PackServer.PACK_ID.equals(e.getID())) return; // 다른 팩의 결과는 상관없다
        switch (e.getStatus()) {
            case SUCCESSFULLY_LOADED -> packLoaded.add(e.getPlayer().getUniqueId());
            case DECLINED, FAILED_DOWNLOAD, INVALID_URL, FAILED_RELOAD, DISCARDED -> packLoaded.remove(e.getPlayer().getUniqueId());
            default -> { }
        }
    }

    @EventHandler
    public void onQuit(org.bukkit.event.player.PlayerQuitEvent e) {
        packLoaded.remove(e.getPlayer().getUniqueId());
    }

    boolean hasPack(Player p) {
        return packLoaded.contains(p.getUniqueId());
    }

    void open(Player p) {
        if (plugin.huntNav != null && HuntNav.inHunt(p)) { // 수렵 섬 안에서는 서식지 이동 화면이 먼저 (기본 메뉴 버튼으로 넘어간다)
            plugin.huntNav.open(p);
            return;
        }
        openMain(p);
    }

    void openMain(Player p) {
        if (packLoaded.contains(p.getUniqueId())) openImage(p);
        else openPlain(p);
    }

    /**
     * 이미지 메뉴: 6줄 상자 창의 제목 자리에 리소스팩 글꼴의 글자 하나(그림 전체)를 놓는다.
     * 제목 글자색을 흰색으로 둬야 그림 색이 어두워지지 않는다. 맨 위 띠 오른쪽에는 기본 글꼴로 소지금·레벨을 쓴다.
     * 칸(아이템)은 그림 밑에 가려져 보이지 않고, 마우스를 올리면 설명(툴팁)만 나온다.
     */
    private void openImage(Player p) {
        ImageHolder h = new ImageHolder();
        SkillType t = heldSkill(p);
        Component title = Component.text("", NamedTextColor.WHITE).font(FONT)
                .append(Component.text(balanceText(p), NamedTextColor.GOLD).font(DEFAULT_FONT))
                .append(Component.text("   " + t.tool + " Lv." + skills.level(p, t), NamedTextColor.GREEN).font(DEFAULT_FONT));
        Inventory inv = Bukkit.createInventory(h, 54, title);
        h.inv = inv;
        String[][] tip = {
                {"야생", "스폰에서 먼 야생의 평평한 땅으로 갑니다"},
                {"집", "왼쪽 클릭: 내 집으로 (/home)", "오른쪽 클릭: 지금 서 있는 곳을 집으로 (/sethome)"},
                {"상점", "상점가 광장으로 갑니다"},
                {"보스", "고목의 투기장으로 이동합니다", "제단을 우클릭하면 보스를 소환할 수 있어요"},
                {"쓰레기통", "닫으면 안의 물건이 사라집니다"},
                {"친구에게 이동", "접속해 있는 친구를 골라 이동을 요청합니다"}};
        // 버튼 하나 = 가로 4칸 x 세로 2칸. 칸마다 같은 설명을 달아서 어디에 올려도 툴팁이 나온다
        for (int r = 0; r < 6; r++) {
            for (int c = 0; c < 8; c++) {
                String[] t2 = tip[(r / 2) * 2 + c / 4];
                String[] lore = java.util.Arrays.copyOfRange(t2, 1, t2.length);
                inv.setItem(r * 9 + c, Gui.hidden(t2[0], NamedTextColor.WHITE, lore));
            }
        }
        inv.setItem(8, Gui.hidden("닫기", NamedTextColor.GRAY));
        inv.setItem(DEX_SLOT_IMG, dexIcon(p)); // 그림 오른쪽 빈 열 맨 아래에 보이는 도감 버튼
        inv.setItem(ENDER_SLOT_IMG, enderIcon()); // 그 바로 위에 엔더상자 버튼
        p.openInventory(inv);
        hideBelow(p);
    }

    /**
     * 이미지 메뉴 아래에 보이는 내 인벤토리 칸을 화면에서만 비운다 (진짜 인벤토리는 그대로, FakeInventory).
     * 서버가 클릭 뒤에 창 내용을 다시 보내면 도로 보이므로, 다음 틱에 한 번 더 비운다
     */
    private void hideBelow(Player p) {
        // 열기가 취소돼서 다른 창이 남아 있을 수 있으니, 지금 열린 창이 이 메뉴일 때만 (그 창의 54번 이후 칸을 숨기면 안 된다)
        if (p.getOpenInventory().getTopInventory().getHolder() instanceof ImageHolder) {
            FakeInventory.hidePlayerSlots(p, 54);
        }
        later(() -> {
            if (p.isOnline() && p.getOpenInventory().getTopInventory().getHolder() instanceof ImageHolder) {
                FakeInventory.hidePlayerSlots(p, 54);
            }
        });
    }

    /** 이미지 메뉴를 닫으면 클라이언트 인벤토리를 진짜 내용으로 다시 맞춘다 */
    @EventHandler
    public void onClose(org.bukkit.event.inventory.InventoryCloseEvent e) {
        if (e.getInventory().getHolder() instanceof ImageHolder && e.getPlayer() instanceof Player p) {
            later(() -> FakeInventory.restore(p));
        }
    }

    private void openPlain(Player p) {
        MenuHolder h = new MenuHolder();
        Inventory inv = Bukkit.createInventory(h, 36, Component.text("WOODHAVEN 메뉴", NamedTextColor.GOLD));
        h.inv = inv;
        for (int i = 0; i < 36; i++) inv.setItem(i, Gui.pane(PANE));
        inv.setItem(4, Gui.icon(Material.NETHER_STAR, "WOODHAVEN", NamedTextColor.GOLD, "Shift+F 로 언제든 열 수 있어요"));
        inv.setItem(8, Gui.icon(Material.BARRIER, "닫기", NamedTextColor.GRAY));

        // 버튼 6개: 위줄 야생·집·상점, 아랫줄 보스·쓰레기통·친구에게 이동. 가운데 칸에 아이콘, 양옆은 이름만 있는 칸
        String[] model = {"menu_wild", "menu_home", "menu_shop", "menu_boss", "menu_trash", "menu_friends"};
        Material[] base = {Material.PAPER, Material.PAPER, Material.PAPER, Material.PAPER, Material.PAPER, Material.PAPER};
        String[][] lore = {
                {"스폰에서 먼 야생의 평평한 땅으로 갑니다"},
                {"!왼쪽 클릭: 내 집으로 (/home)", "!오른쪽 클릭: 지금 서 있는 곳을 집으로 (/sethome)"},
                {"상점가 광장으로 갑니다"},
                {"고목의 투기장으로 이동합니다", "제단을 우클릭하면 보스를 소환할 수 있어요"},
                {"닫으면 안의 물건이 사라집니다"},
                {"접속해 있는 친구 목록에서 골라 이동을 요청합니다"}};
        for (int b = 0; b < 6; b++) {
            int mid = 9 + (b / 3) * 9 + (b % 3) * 3 + 1;
            ItemStack side = Gui.icon(Material.GRAY_STAINED_GLASS_PANE, NAMES[b], NamedTextColor.WHITE, lore[b]);
            inv.setItem(mid - 1, side);
            inv.setItem(mid + 1, side);
            inv.setItem(mid, Gui.model(base[b], model[b], NAMES[b], NamedTextColor.WHITE, lore[b]));
        }

        // 아래 정보 줄: 소지금은 금색, 레벨은 초록
        inv.setItem(30, Gui.model(Material.PAPER, "menu_money", balanceText(p), NamedTextColor.GOLD));
        SkillType t = heldSkill(p);
        int lv = skills.level(p, t);
        inv.setItem(32, Gui.icon(Material.EXPERIENCE_BOTTLE, "Lv. " + lv + " " + t.tool, NamedTextColor.GREEN,
                "/숙련도 에서 자세히 볼 수 있어요"));
        inv.setItem(DEX_SLOT_PLAIN, dexIcon(p));
        inv.setItem(ENDER_SLOT_PLAIN, enderIcon());
        p.openInventory(inv);
    }

    /** 도감 버튼 자리: 이미지 메뉴 오른쪽 아래, 일반 메뉴 아래 줄 오른쪽 */
    private static final int DEX_SLOT_IMG = 53, DEX_SLOT_PLAIN = 34;
    /** 엔더상자 버튼 자리: 이미지 메뉴는 도감 위, 일반 메뉴는 아래 줄 왼쪽 */
    private static final int ENDER_SLOT_IMG = 44, ENDER_SLOT_PLAIN = 28;

    private static ItemStack enderIcon() {
        return Gui.icon(Material.ENDER_CHEST, "엔더상자", NamedTextColor.LIGHT_PURPLE, "어디서든 내 엔더상자를 열어요", "!클릭해서 열기");
    }

    /** 메뉴에서 바로 내 엔더상자를 연다 (엔더상자 블록 없이) */
    private void openEnder(Player p) {
        later(() -> p.openInventory(p.getEnderChest()));
        p.playSound(p.getLocation(), Sound.BLOCK_ENDER_CHEST_OPEN, 0.6f, 1f);
    }

    private ItemStack dexIcon(Player p) {
        String count = plugin.dex == null ? "" : plugin.dex.count(p) + " / " + plugin.dex.total();
        return Gui.icon(Material.WRITABLE_BOOK, "도감", NamedTextColor.GOLD, "!" + count, "칭호: " + (plugin.dex == null ? "없음" : plugin.dex.title(p)),
                "블록·우드헤이븐 아이템을 제출하고 수렵 섬 동물을 모아요", "!클릭해서 열기 (/도감)");
    }

    private static String balanceText(Player p) {
        try {
            return "소지금 " + ShopManager.won(Economy.getMoneyExact(p.getUniqueId()));
        } catch (Exception e) {
            return "소지금 (확인 불가)";
        }
    }

    /** 손에 든 도구의 숙련도, 아니면 레벨이 가장 높은 생활 숙련도 */
    private SkillType heldSkill(Player p) {
        SkillType held = SkillType.ofTool(p.getInventory().getItemInMainHand().getType());
        if (held != null) return held;
        SkillType best = SkillType.AXE;
        for (SkillType t : SkillType.values()) {
            if (t.life() && skills.level(p, t) > skills.level(p, best)) best = t;
        }
        return best;
    }

    // ------------------------------------------------------------ 친구에게 이동

    private void openFriends(Player p) {
        FriendsHolder h = new FriendsHolder();
        Inventory inv = Bukkit.createInventory(h, 54, Component.text("친구에게 이동", NamedTextColor.GOLD));
        h.inv = inv;
        for (int i = 45; i < 54; i++) inv.setItem(i, Gui.pane(PANE));
        int slot = 0;
        for (Player other : Bukkit.getOnlinePlayers()) {
            if (other.equals(p) || slot >= 45) continue;
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta meta = (SkullMeta) head.getItemMeta();
            meta.setOwningPlayer(other);
            meta.displayName(Component.text(other.getName(), NamedTextColor.WHITE)
                    .decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
            List<Component> lore = new ArrayList<>();
            lore.add(Component.text("클릭: 이동 요청 (/tpa)", NamedTextColor.YELLOW)
                    .decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
            lore.add(Component.text("친구가 수락하면 이동합니다", NamedTextColor.GRAY)
                    .decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
            meta.lore(lore);
            head.setItemMeta(meta);
            inv.setItem(slot++, head);
        }
        if (slot == 0) {
            inv.setItem(22, Gui.icon(Material.BARRIER, "지금 접속해 있는 친구가 없어요", NamedTextColor.GRAY));
        }
        inv.setItem(49, Gui.icon(Material.ARROW, "메뉴로", NamedTextColor.WHITE));
        p.openInventory(inv);
    }

    // ------------------------------------------------------------ 이벤트

    /** Shift+F: 메뉴. 총을 들고 있으면 Guns 가 먼저 취소해서(매의 눈) 여기까지 오지 않는다 */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        Player p = e.getPlayer();
        if (!p.isSneaking()) return;
        e.setCancelled(true);
        open(p);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        var holder = e.getView().getTopInventory().getHolder();
        if (!(holder instanceof MenuHolder) && !(holder instanceof FriendsHolder) && !(holder instanceof ImageHolder)) return;
        e.setCancelled(true);
        // 이미지 메뉴: 어디를 눌러도(아래 인벤토리·창 밖 포함) 취소된 클릭 뒤 서버가 내용을 다시 보내므로 다시 비워 보이게
        if (holder instanceof ImageHolder && e.getWhoClicked() instanceof Player hp) hideBelow(hp);
        if (e.getClickedInventory() != e.getView().getTopInventory() || !(e.getWhoClicked() instanceof Player p)) return;
        int slot = e.getRawSlot();
        if (holder instanceof ImageHolder) {
            if (slot == 8) { // 오른쪽 위 ×
                later(p::closeInventory);
                return;
            }
            if (slot == DEX_SLOT_IMG) {
                later(() -> plugin.dex.open(p));
                p.playSound(p.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.8f, 1f);
                return;
            }
            if (slot == ENDER_SLOT_IMG) {
                openEnder(p);
                return;
            }
            int r = slot / 9, c = slot % 9;
            if (c <= 7) run(p, (r / 2) * 2 + c / 4, e.isRightClick()); // 가로 4칸 x 세로 2칸이 버튼 하나
            return;
        }
        if (holder instanceof MenuHolder) {
            if (slot == 8) {
                later(p::closeInventory);
                return;
            }
            if (slot == DEX_SLOT_PLAIN) {
                later(() -> plugin.dex.open(p));
                p.playSound(p.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.8f, 1f);
                return;
            }
            if (slot == ENDER_SLOT_PLAIN) {
                openEnder(p);
                return;
            }
            if (slot < 9 || slot > 26) return;
            int button = ((slot - 9) / 9) * 3 + (slot % 9) / 3;
            run(p, button, e.isRightClick());
        } else {
            if (slot == 49) {
                later(() -> open(p));
                return;
            }
            ItemStack it = e.getCurrentItem();
            if (it == null || it.getType() != Material.PLAYER_HEAD || !(it.getItemMeta() instanceof SkullMeta sm) || sm.getOwningPlayer() == null) {
                return;
            }
            String name = sm.getOwningPlayer().getName();
            if (name == null) return;
            later(() -> {
                p.closeInventory();
                p.performCommand("tpa " + name);
            });
        }
    }

    private void run(Player p, int button, boolean right) {
        switch (button) {
            case 0 -> later(() -> { p.closeInventory(); plugin.teleport(p, "wild"); });
            case 1 -> later(() -> { p.closeInventory(); p.performCommand(right ? "sethome" : "home"); });
            case 2 -> later(() -> { p.closeInventory(); plugin.teleport(p, "shop"); });
            case 3 -> later(() -> { p.closeInventory(); plugin.boss.enter(p); });
            case 4 -> later(() -> Trash.open(p));
            default -> later(() -> openFriends(p));
        }
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.3f);
    }

    /** 클릭 처리가 끝난 다음 틱에 실행한다 (창을 닫거나 다른 창을 여는 일을 클릭 이벤트 안에서 하지 않게) */
    private void later(Runnable r) {
        plugin.getServer().getScheduler().runTask(plugin, r);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        var h = e.getView().getTopInventory().getHolder();
        if (h instanceof MenuHolder || h instanceof FriendsHolder || h instanceof ImageHolder) e.setCancelled(true);
        if (h instanceof ImageHolder && e.getWhoClicked() instanceof Player p) hideBelow(p);
    }
}
