package kr.woodhaven.core;

import java.io.File;
import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.earth2me.essentials.api.Economy;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

/**
 * 주민 상인: 우클릭하면 원(EssentialsX 잔고)으로 물건을 사는 상점 창을 연다.
 * 카테고리가 있는 상점은 카테고리 선택 화면 → 품목 화면, 품목이 45개를 넘으면 페이지를 나눈다.
 */
public final class ShopManager implements Listener {

    /** custom: 커스텀 아이템 id (없으면 null). buy/sell: 1개 가격 (sell 0 = 팔 수 없음, buy 0 = 살 수 없고 팔기만) */
    record Offer(Material material, String custom, long buy, long sell) {
        /** 한 세트 = 최대 스택 (64, 16, 도구는 1) */
        int set() {
            return material.getMaxStackSize();
        }

        ItemStack stack(int n) {
            if (custom != null && custom.startsWith("enchant:")) return enchantedBook(custom, n);
            return custom != null ? CustomItems.create(custom, n) : new ItemStack(material, n);
        }

        boolean matches(ItemStack it) {
            if (it == null || it.isEmpty()) return false;
            if (custom != null && custom.startsWith("enchant:")) return it.isSimilar(enchantedBook(custom, 1));
            String id = CustomItems.idOf(it);
            return custom != null ? custom.equals(id) : id == null && it.getType() == material;
        }
    }

    /** "enchant:<인챈트>:<레벨>" → 그 인챈트가 담긴 인챈트된 책 (예: enchant:mending:1, enchant:woodhaven:magnet:1) */
    static org.bukkit.enchantments.Enchantment enchantOf(String spec) {
        String rest = spec.substring("enchant:".length());
        int i = rest.lastIndexOf(':');
        if (i < 0) return null;
        NamespacedKey key = NamespacedKey.fromString(rest.substring(0, i));
        return key == null ? null : org.bukkit.Registry.ENCHANTMENT.get(key);
    }

    static ItemStack enchantedBook(String spec, int n) {
        int level = Integer.parseInt(spec.substring(spec.lastIndexOf(':') + 1));
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK, n);
        org.bukkit.inventory.meta.EnchantmentStorageMeta meta = (org.bukkit.inventory.meta.EnchantmentStorageMeta) book.getItemMeta();
        meta.addStoredEnchant(enchantOf(spec), level, true);
        book.setItemMeta(meta);
        return book;
    }

    record Category(String name, Material icon, List<Offer> offers) {}

    /** flat = 카테고리 없이 품목 화면으로 바로 */
    record Shop(String id, Component name, String title, String profession, List<Category> categories, boolean flat) {}

    /** 상점 창 식별용. category == -1 이면 카테고리 선택 화면 */
    static final class ShopHolder implements InventoryHolder {
        final Shop shop;
        final int category;
        final int page;
        Inventory inv;

        ShopHolder(Shop shop, int category, int page) {
            this.shop = shop;
            this.category = category;
            this.page = page;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private static final DecimalFormat WON = new DecimalFormat("#,##0");
    private static final int PER_PAGE = 45;
    private static final int SLOT_PREV = 45, SLOT_BALANCE = 47, SLOT_BACK = 49, SLOT_NEXT = 53;

    private final WoodhavenPlugin plugin;
    private final NamespacedKey shopKey;
    private final Map<String, Shop> shops = new LinkedHashMap<>();

    ShopManager(WoodhavenPlugin plugin, NamespacedKey shopKey) {
        this.plugin = plugin;
        this.shopKey = shopKey;
    }

    static String won(BigDecimal v) {
        return WON.format(v) + "원";
    }

    static Component plain(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }

    /** 일반 아이템의 {어느 상점에서든 가장 싼 구매가(0 = 살 수 없음), 가장 높은 판매가(0 = 팔 수 없음)} — 의뢰 보상이 이 값으로 정해진다 */
    long[] priceRange(Material m) {
        long buy = 0, sell = 0;
        for (Shop s : shops.values()) {
            for (Category c : s.categories()) {
                for (Offer o : c.offers()) {
                    if (o.custom() != null || o.material() != m) continue;
                    if (o.buy() > 0) buy = buy == 0 ? o.buy() : Math.min(buy, o.buy());
                    sell = Math.max(sell, o.sell());
                }
            }
        }
        return new long[]{buy, sell};
    }

    Set<String> shopIds() {
        return shops.keySet();
    }

    private List<Offer> readOffers(String shopId, List<Map<?, ?>> list) {
        List<Offer> offers = new ArrayList<>();
        for (Map<?, ?> m : list) {
            String name = String.valueOf(m.get("material"));
            String custom = null;
            Material mat;
            if (name.startsWith("enchant:")) {
                custom = name;
                mat = enchantOf(name) != null && name.substring(name.lastIndexOf(':') + 1).matches("[0-9]+")
                        ? Material.ENCHANTED_BOOK : null;
            } else if (name.startsWith("woodhaven:")) {
                custom = name.substring("woodhaven:".length());
                mat = CustomItems.exists(custom) ? CustomItems.baseOf(custom) : null;
            } else {
                mat = Material.matchMaterial(name);
            }
            long buy = m.get("buy") instanceof Number n ? n.longValue() : 0;
            long sell = m.get("sell") instanceof Number n ? n.longValue() : 0;
            // 판매가가 구매가보다 비싸면 사서 되파는 것으로 돈이 복사되므로 막는다
            if (mat == null || !mat.isItem() || buy < 0 || sell < 0 || (buy == 0 && sell == 0) || (buy > 0 && sell > buy)) {
                plugin.getLogger().warning("Invalid offer in shop " + shopId + ": " + m);
                continue;
            }
            offers.add(new Offer(mat, custom, buy, sell));
        }
        return offers;
    }

    void load() {
        shops.clear();
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(), "shops.yml"));
        ConfigurationSection root = cfg.getConfigurationSection("shops");
        if (root == null) {
            return;
        }
        for (String id : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(id);
            String title = s.getString("title", id);
            List<Category> cats = new ArrayList<>();
            boolean flat = !s.isList("categories");
            if (flat) {
                cats.add(new Category(title, Material.CHEST, readOffers(id, s.getMapList("items"))));
            } else {
                for (Map<?, ?> c : s.getMapList("categories")) {
                    Material icon = Material.matchMaterial(String.valueOf(c.get("icon")));
                    @SuppressWarnings("unchecked")
                    List<Map<?, ?>> items = (List<Map<?, ?>>) c.get("items");
                    cats.add(new Category(String.valueOf(c.get("name")), icon == null ? Material.CHEST : icon,
                            readOffers(id, items)));
                }
            }
            Component name = LegacyComponentSerializer.legacyAmpersand().deserialize(s.getString("name", id));
            shops.put(id, new Shop(id, name, title, s.getString("profession", "none"), cats, flat));
        }
    }

    // ------------------------------------------------------------ 상인 소환

    Villager spawnKeeper(String shopId, Location loc) {
        Shop shop = shops.get(shopId);
        return loc.getWorld().spawn(loc, Villager.class, v -> {
            v.setAI(false);
            v.setInvulnerable(true);
            v.setPersistent(true);
            v.setRemoveWhenFarAway(false);
            v.setSilent(true);
            v.setCollidable(false);
            v.setVillagerType(Villager.Type.TAIGA);
            Villager.Profession prof = Registry.VILLAGER_PROFESSION.get(NamespacedKey.minecraft(shop.profession()));
            if (prof != null) {
                v.setProfession(prof);
            }
            v.setVillagerLevel(5);
            v.customName(shop.name());
            v.setCustomNameVisible(true);
            v.setRotation(loc.getYaw(), 0);
            v.getPersistentDataContainer().set(shopKey, PersistentDataType.STRING, shopId);
        });
    }

    /** 의뢰 게시판 NPC: 상인과 같은 방식(우클릭)이지만 상점 대신 의뢰 창이 열린다. shopKey 값은 BOARD_ID */
    static final String BOARD_ID = "board";
    /** 수렵 섬 야영지 오두막의 사냥꾼 (shops.yml 의 hunt_island 상점 + 제작) */
    static final String HUNT_ID = "hunt_island";

    Villager spawnBoard(Location loc) {
        return loc.getWorld().spawn(loc, Villager.class, v -> {
            v.setAI(false);
            v.setInvulnerable(true);
            v.setPersistent(true);
            v.setRemoveWhenFarAway(false);
            v.setSilent(true);
            v.setCollidable(false);
            v.setVillagerType(Villager.Type.TAIGA);
            v.setProfession(Villager.Profession.CARTOGRAPHER);
            v.setVillagerLevel(5);
            v.customName(Component.text("의뢰 게시판", NamedTextColor.GREEN));
            v.setCustomNameVisible(true);
            v.setRotation(loc.getYaw(), 0);
            v.getPersistentDataContainer().set(shopKey, PersistentDataType.STRING, BOARD_ID);
        });
    }

    String shopOf(org.bukkit.entity.Entity e) {
        return e instanceof Villager v ? v.getPersistentDataContainer().get(shopKey, PersistentDataType.STRING) : null;
    }

    @EventHandler(ignoreCancelled = true)
    public void onInteract(PlayerInteractEntityEvent event) {
        String id = shopOf(event.getRightClicked());
        if (id == null) {
            return;
        }
        event.setCancelled(true); // 바닐라 거래 창 대신 상점 창
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (BOARD_ID.equals(id)) {
            if (plugin.quests != null) plugin.quests.openBoard(event.getPlayer());
        } else if (HUNT_ID.equals(id) && plugin.huntGear != null) { // 수렵 섬 사냥꾼: 사고팔기 / 제작 고르기
            plugin.huntGear.openHunter(event.getPlayer());
        } else if (shops.containsKey(id)) {
            open(event.getPlayer(), id);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (shopOf(event.getEntity()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onTransform(EntityTransformEvent event) { // 좀비화, 마녀화 방지
        if (shopOf(event.getEntity()) != null) {
            event.setCancelled(true);
        }
    }

    // ------------------------------------------------------------ 상점 창

    void open(Player player, String shopId) {
        Shop shop = shops.get(shopId);
        if (shop.flat()) {
            openPage(player, shop, 0, 0);
        } else {
            openMenu(player, shop);
        }
    }

    static ItemStack plainItem(Material m, String name) {
        return button(m, name, NamedTextColor.WHITE);
    }

    private static ItemStack button(Material m, String name, NamedTextColor color, String... lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(plain(name, color));
        List<Component> l = new ArrayList<>();
        for (String s : lore) {
            l.add(plain(s, NamedTextColor.GRAY));
        }
        meta.lore(l);
        it.setItemMeta(meta);
        return it;
    }

    private ItemStack balanceItem(Player p) {
        return button(Material.SUNFLOWER, "잔고: " + won(balance(p.getUniqueId())), NamedTextColor.GOLD);
    }

    private void openMenu(Player player, Shop shop) {
        ShopHolder holder = new ShopHolder(shop, -1, 0);
        int n = shop.categories().size();
        int rows = Math.min(6, 2 * ((n + PER_ROW - 1) / PER_ROW) + 1); // 위 여백 + (카테고리 줄 + 빈 줄) 반복
        Inventory inv = Bukkit.createInventory(holder, rows * 9, Component.text(shop.title()));
        holder.inv = inv;
        for (int i = 0; i < shop.categories().size(); i++) {
            Category c = shop.categories().get(i);
            inv.setItem(menuSlot(i, n), button(c.icon(), c.name(), NamedTextColor.YELLOW,
                    c.offers().size() + "가지 품목", "클릭해서 보기"));
        }
        inv.setItem(rows * 9 - 5, balanceItem(player));
        player.openInventory(inv);
    }

    private static final int PER_ROW = 5;

    /** 카테고리 i번(전체 n개) → 칸. 한 줄에 최대 5개를 한 칸씩 띄워 가운데 정렬, 줄 사이도 한 줄 띄운다 */
    private static int menuSlot(int i, int n) {
        int row = i / PER_ROW;
        int inRow = Math.min(PER_ROW, n - row * PER_ROW);
        int startCol = 5 - inRow; // 9칸에 (2*inRow - 1)칸 너비를 가운데로
        return 9 * (1 + row * 2) + startCol + (i % PER_ROW) * 2;
    }

    private static int pages(Category c) {
        return Math.max(1, (c.offers().size() + PER_PAGE - 1) / PER_PAGE);
    }

    private void openPage(Player player, Shop shop, int category, int page) {
        Category c = shop.categories().get(category);
        int total = pages(c);
        ShopHolder holder = new ShopHolder(shop, category, page);
        String title = shop.flat() ? shop.title() : shop.title() + " · " + c.name();
        Inventory inv = Bukkit.createInventory(holder, 54,
                Component.text(total > 1 ? title + " (" + (page + 1) + "/" + total + ")" : title));
        holder.inv = inv;
        for (int i = 0; i < PER_PAGE; i++) {
            int idx = page * PER_PAGE + i;
            if (idx >= c.offers().size()) break;
            Offer o = c.offers().get(idx);
            ItemStack icon = o.stack(1);
            ItemMeta meta = icon.getItemMeta();
            List<Component> lore = new ArrayList<>();
            lore.add(o.buy() > 0 ? plain("구매: " + won(BigDecimal.valueOf(o.buy())) + " / 1개", NamedTextColor.GOLD)
                    : plain("구매 불가 (팔기만 가능)", NamedTextColor.DARK_GRAY));
            lore.add(plain(o.sell() > 0 ? "판매: " + won(BigDecimal.valueOf(o.sell())) + " / 1개" : "판매 불가",
                    o.sell() > 0 ? NamedTextColor.GREEN : NamedTextColor.DARK_GRAY));
            lore.add(Component.empty());
            if (o.buy() > 0) lore.add(plain("좌클릭: 1개 구매", NamedTextColor.GRAY));
            if (o.buy() > 0 && o.set() > 1) {
                lore.add(plain("Shift+좌클릭: " + o.set() + "개 구매 (" + won(BigDecimal.valueOf(o.buy() * o.set())) + ")",
                        NamedTextColor.GRAY));
            }
            if (o.sell() > 0) {
                lore.add(plain("우클릭: 1개 판매", NamedTextColor.GRAY));
                if (o.set() > 1) {
                    lore.add(plain("Shift+우클릭: " + o.set() + "개 판매", NamedTextColor.GRAY));
                }
                lore.add(plain("Ctrl+Q: 가진 것 전부 판매", NamedTextColor.GRAY));
            }
            meta.lore(lore);
            icon.setItemMeta(meta);
            inv.setItem(i, icon);
        }
        ItemStack filler = button(Material.GRAY_STAINED_GLASS_PANE, " ", NamedTextColor.GRAY);
        for (int s = PER_PAGE; s < 54; s++) {
            inv.setItem(s, filler);
        }
        if (page > 0) {
            inv.setItem(SLOT_PREV, button(Material.ARROW, "이전 페이지", NamedTextColor.WHITE));
        }
        if (page + 1 < total) {
            inv.setItem(SLOT_NEXT, button(Material.ARROW, "다음 페이지", NamedTextColor.WHITE));
        }
        if (!shop.flat()) {
            inv.setItem(SLOT_BACK, button(Material.SPRUCE_DOOR, "카테고리로 돌아가기", NamedTextColor.WHITE));
        }
        inv.setItem(SLOT_BALANCE, balanceItem(player));
        player.openInventory(inv);
    }

    private BigDecimal balance(UUID id) {
        try {
            return Economy.getMoneyExact(id);
        } catch (Exception e) {
            return BigDecimal.ZERO;
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof ShopHolder holder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)
                || event.getClickedInventory() != event.getView().getTopInventory()) {
            return;
        }
        int slot = event.getSlot();
        Shop shop = holder.shop;
        if (holder.category < 0) { // 카테고리 선택
            for (int i = 0; i < shop.categories().size(); i++) {
                if (menuSlot(i, shop.categories().size()) == slot) {
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1f);
                    openPage(player, shop, i, 0);
                    return;
                }
            }
            return;
        }
        Category c = shop.categories().get(holder.category);
        if (slot < PER_PAGE) {
            int idx = holder.page * PER_PAGE + slot;
            if (idx < c.offers().size()) {
                Offer o = c.offers().get(idx);
                // 이 네 가지 클릭만 거래 (더블클릭·숫자키·버리기 키는 무시)
                switch (event.getClick()) {
                    case LEFT -> buy(player, o, 1);
                    case SHIFT_LEFT -> buy(player, o, o.set());
                    case RIGHT -> sell(player, o, 1);
                    case SHIFT_RIGHT -> sell(player, o, o.set());
                    // Ctrl+Q: 인벤토리에 있는 이 물건 전부 판매 (Ctrl+클릭은 클라이언트가 서버로 보내지 않음)
                    case CONTROL_DROP -> sell(player, o, Integer.MAX_VALUE);
                    default -> { }
                }
                holder.inv.setItem(SLOT_BALANCE, balanceItem(player));
            }
        } else if (slot == SLOT_PREV && holder.page > 0) {
            openPage(player, shop, holder.category, holder.page - 1);
        } else if (slot == SLOT_NEXT && holder.page + 1 < pages(c)) {
            openPage(player, shop, holder.category, holder.page + 1);
        } else if (slot == SLOT_BACK && !shop.flat()) {
            openMenu(player, shop);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof ShopHolder) {
            event.setCancelled(true);
        }
    }

    private void buy(Player player, Offer offer, int total) {
        UUID id = player.getUniqueId();
        if (offer.buy() <= 0) {
            player.sendMessage(plain("이 물건은 살 수 없습니다. 우클릭으로 팔 수만 있어요.", NamedTextColor.RED));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
            return;
        }
        BigDecimal cost = BigDecimal.valueOf(offer.buy()).multiply(BigDecimal.valueOf(total));
        BigDecimal have = balance(id);
        if (have.compareTo(cost) < 0) {
            player.sendMessage(plain("돈이 부족합니다. 필요: " + won(cost) + " / 잔고: " + won(have), NamedTextColor.RED));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
            return;
        }
        try {
            Economy.subtract(id, cost);
        } catch (Exception e) {
            player.sendMessage(plain("결제에 실패했습니다: " + e.getMessage(), NamedTextColor.RED));
            return;
        }
        int max = offer.material().getMaxStackSize();
        for (int left = total; left > 0; left -= max) {
            ItemStack stack = offer.stack(Math.min(left, max));
            // 인벤토리가 가득 차면 발밑에 떨어뜨린다
            player.getInventory().addItem(stack).values()
                    .forEach(rest -> player.getWorld().dropItemNaturally(player.getLocation(), rest));
        }
        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_YES, 1f, 1f);
        player.sendActionBar(plain("구매 완료: x" + total + " / 잔고: " + won(balance(id)), NamedTextColor.GREEN));
    }

    /** 인벤토리에서 이 품목과 정확히 같은 것을 최대 want개 팔아 잔고에 더한다 (결제 실패 시 되돌림) */
    private void sell(Player player, Offer offer, int want) {
        if (offer.sell() <= 0) {
            player.sendActionBar(plain("이 상인은 이 물건을 사지 않습니다", NamedTextColor.RED));
            return;
        }
        org.bukkit.inventory.PlayerInventory inv = player.getInventory();
        Map<Integer, ItemStack> taken = new LinkedHashMap<>(); // 슬롯 → 원래 스택 (되돌리기용)
        int count = 0;
        double gradeSum = 0;
        for (int slot = 0; slot < 36 && count < want; slot++) {
            ItemStack it = inv.getItem(slot);
            if (!offer.matches(it)) continue;
            taken.put(slot, it.clone());
            int take = Math.min(it.getAmount(), want - count);
            count += take;
            gradeSum += Cooking.priceMult(it) * take; // 요리 등급이 높으면 더 비싸게
            if (take == it.getAmount()) {
                inv.setItem(slot, null);
            } else {
                it.setAmount(it.getAmount() - take);
                inv.setItem(slot, it);
            }
        }
        if (count == 0) {
            player.sendActionBar(plain("팔 물건이 없습니다", NamedTextColor.RED));
            return;
        }
        BigDecimal pay = BigDecimal.valueOf(Math.round(offer.sell() * gradeSum));
        try {
            Economy.add(player.getUniqueId(), pay);
        } catch (Exception e) {
            taken.forEach(inv::setItem); // 되돌리기
            player.sendMessage(plain("판매에 실패했습니다: " + e.getMessage(), NamedTextColor.RED));
            return;
        }
        IncomeLog.record(plugin, player, "상점 판매", pay);
        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_YES, 1f, 1.2f);
        player.sendActionBar(plain(count + "개 판매: +" + won(pay) + " / 잔고: " + won(balance(player.getUniqueId())),
                NamedTextColor.GREEN));
    }

    /** /sell: 상점 판매가(일반 아이템, 어느 상점이든 가장 높은 값)로 인벤토리의 물건을 판다.
     *  mode: hand(손에 든 것 한 스택), blocks(블록 종류만), all(팔 수 있는 모든 것). 이름·마법이 붙은 것과 커스텀 아이템은 건드리지 않는다 */
    void sellCommand(Player player, String mode) {
        org.bukkit.inventory.PlayerInventory inv = player.getInventory();
        Map<Material, Long> price = new java.util.HashMap<>();
        for (Shop s : shops.values()) {
            for (Category c : s.categories()) {
                for (Offer o : c.offers()) {
                    if (o.custom() == null && o.sell() > 0) price.merge(o.material(), o.sell(), Math::max);
                }
            }
        }
        List<Integer> slots = new java.util.ArrayList<>();
        if (mode.equals("hand")) slots.add(inv.getHeldItemSlot());
        else for (int i = 0; i < 36; i++) slots.add(i);
        Map<Integer, ItemStack> taken = new LinkedHashMap<>();
        BigDecimal pay = BigDecimal.ZERO;
        int count = 0;
        Map<Material, Integer> by = new java.util.TreeMap<>();
        for (int slot : slots) {
            ItemStack it = inv.getItem(slot);
            if (it == null || it.isEmpty() || CustomItems.idOf(it) != null) continue;
            Long pr = price.get(it.getType());
            if (pr == null) continue;
            if (mode.equals("blocks") && !it.getType().isBlock()) continue;
            var meta = it.getItemMeta();
            if (meta != null && (meta.hasDisplayName() || meta.hasEnchants())) continue;
            taken.put(slot, it.clone());
            pay = pay.add(BigDecimal.valueOf(pr).multiply(BigDecimal.valueOf(it.getAmount())));
            count += it.getAmount();
            by.merge(it.getType(), it.getAmount(), Integer::sum);
            inv.setItem(slot, null);
        }
        if (count == 0) {
            player.sendMessage(plain(mode.equals("hand") ? "손에 든 물건은 상점에서 사지 않아요" : "팔 수 있는 물건이 없어요 (상점 가격표에 있는 일반 아이템만 팔려요)", NamedTextColor.RED));
            return;
        }
        try {
            Economy.add(player.getUniqueId(), pay);
        } catch (Exception e) {
            taken.forEach(inv::setItem);
            player.sendMessage(plain("판매에 실패했습니다: " + e.getMessage(), NamedTextColor.RED));
            return;
        }
        IncomeLog.record(plugin, player, "상점 판매", pay);
        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_YES, 1f, 1.2f);
        StringBuilder sb = new StringBuilder();
        int shown = 0;
        for (var e : by.entrySet()) {
            if (shown++ == 4) {
                sb.append(" 외 ").append(by.size() - 4).append("종");
                break;
            }
            sb.append(shown > 1 ? ", " : "").append(e.getKey().name().toLowerCase()).append(" ").append(e.getValue());
        }
        player.sendMessage(plain(count + "개 판매: +" + won(pay) + " / 잔고: " + won(balance(player.getUniqueId())) + "  (" + sb + ")", NamedTextColor.GREEN));
    }
}
