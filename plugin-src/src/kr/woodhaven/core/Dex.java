package kr.woodhaven.core;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.earth2me.essentials.api.Economy;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

/**
 * 도감 (/도감, Shift+F 메뉴): 분류 12개 = 블록 10분류(자연·나무·석재·건축·광물·색깔·식물·해양·네더·엔드·레드스톤·장식·생활) + 우드헤이븐 아이템 + 수렵 섬 동물(이로치 포함).
 * 블록·아이템은 도감을 연 채 아래 인벤토리의 아이템을 클릭해 제출(1개 사라짐), 동물은 사냥·포획하면 저절로 등록.
 * 리소스팩이 있으면 그림 창(dex_ui.py: 분류 고르기 0xE060, 목록 0xE061, 위 6줄만 그리고 소지품 칸은 투명), 없으면 같은 칸 배치의 일반 창.
 * 칸 배치: 분류 카드 3열 x 4줄(줄 1~4, 열 0~2/3~5/6~8, 카드 왼쪽 칸에 아이콘), 목록은 줄 1~4 의 36칸, 줄 5 = 분류로(45·46)·이전(48)·보기(49)·다음(50)·내 도감(52·53), 8번 = 닫기.
 * 보상: 전체 등록 수 단계마다 돈·칭호, 분류를 다 채우면 추가 돈 (블록 전체·우드헤이븐·동물은 칭호도). 기록은 플레이어 PDC.
 */
final class Dex implements Listener {

    /** 일반 플레이로 획득할 수 없는 커스텀 아이템은 도감에 넣지 않는다 */
    static final Set<String> NOT_LISTED = Set.of("deer_hide", "deer_antler", "boar_hide", "boar_tusk", "wolf_pelt", "wolf_fang",
            "eagle_feather", "eagle_talon", "shark_tooth", "shark_fin", "white_antler", "king_tusk", "alpha_fang", "golden_feather", "megalodon_tooth", "capture_scroll", "hunt_stone", "key_table", "enhance_table");
    static final String[] CATS = {"자연", "나무", "석재·건축", "광물", "색깔", "식물", "해양", "네더·엔드", "레드스톤", "장식·생활", "우드헤이븐", "수렵 동물"};
    private static final Material[] CAT_ICONS = {Material.GRASS_BLOCK, Material.OAK_LOG, Material.STONE_BRICKS, Material.DIAMOND_ORE,
            Material.RED_WOOL, Material.POPPY, Material.PRISMARINE, Material.NETHERRACK, Material.REDSTONE_BLOCK, Material.LANTERN,
            Material.EMERALD, Material.LEAD};
    static final int WOODHAVEN = 10, ANIMALS = 11;
    private static final Key FONT = Key.key("woodhaven", "dex_ui");

    /** 바닐라 블록 중 얻을 수 없는 것 */
    private static final Set<Material> UNOBTAINABLE = Set.of(Material.BEDROCK, Material.BARRIER, Material.LIGHT, Material.END_PORTAL_FRAME,
            Material.REINFORCED_DEEPSLATE, Material.BUDDING_AMETHYST, Material.SPAWNER, Material.TRIAL_SPAWNER, Material.VAULT,
            Material.PETRIFIED_OAK_SLAB, Material.FARMLAND, Material.DIRT_PATH, Material.FROGSPAWN, Material.CHORUS_PLANT,
            Material.PLAYER_HEAD, Material.SUSPICIOUS_SAND, Material.SUSPICIOUS_GRAVEL, Material.KNOWLEDGE_BOOK);

    record Milestone(int count, long money, String title) {}

    static final List<Milestone> MILESTONES = List.of(
            new Milestone(10, 5_000, "초보 수집가"), new Milestone(25, 10_000, "수집가"), new Milestone(50, 25_000, "열성 수집가"),
            new Milestone(100, 50_000, "도감 탐험가"), new Milestone(200, 100_000, "도감 연구가"), new Milestone(400, 200_000, "박물학자"),
            new Milestone(700, 350_000, "대박물학자"), new Milestone(1000, 500_000, "살아있는 도감"));
    /** 블록 한 분류를 다 채우면 */
    private static final long BLOCK_CAT_BONUS = 50_000;

    // ------------------------------------------------------------ 블록 분류 (먼저 맞는 규칙이 이긴다)

    private static final String[] COLORS = {"WHITE_", "ORANGE_", "MAGENTA_", "LIGHT_BLUE_", "YELLOW_", "LIME_", "PINK_", "GRAY_", "LIGHT_GRAY_",
            "CYAN_", "PURPLE_", "BLUE_", "BROWN_", "GREEN_", "RED_", "BLACK_"};
    private static final String[] WOODS = {"OAK", "SPRUCE", "BIRCH", "JUNGLE", "ACACIA", "MANGROVE", "CHERRY", "BAMBOO", "CRIMSON", "WARPED"};
    private static final String[] PLANT = {"LEAVES", "SAPLING", "DANDELION", "POPPY", "ORCHID", "ALLIUM", "AZURE_BLUET", "TULIP", "OXEYE",
            "CORNFLOWER", "LILY_OF_THE_VALLEY", "WITHER_ROSE", "SUNFLOWER", "LILAC", "ROSE_BUSH", "PEONY", "TORCHFLOWER", "PITCHER", "PETALS",
            "SPORE_BLOSSOM", "MUSHROOM", "FERN", "GRASS", "DEAD_BUSH", "VINE", "LICHEN", "CACTUS", "SUGAR_CANE", "LILY_PAD", "MOSS", "AZALEA",
            "DRIPLEAF", "ROOTS", "FUNGUS", "PROPAGULE", "CHORUS_FLOWER", "PUMPKIN", "MELON", "EYEBLOSSOM", "LEAF_LITTER", "BUSH", "WILDFLOWERS",
            "HAY_BLOCK", "WHEAT"};
    private static final String[] NETHER_END = {"NETHER", "BLACKSTONE", "BASALT", "SOUL", "QUARTZ", "GLOWSTONE", "MAGMA", "END_", "PURPUR",
            "CHORUS", "SHROOMLIGHT", "OBSIDIAN", "RESPAWN_ANCHOR", "LODESTONE", "WART", "NYLIUM", "DRAGON", "SHULKER_BOX", "BONE_BLOCK"};
    private static final String[] MINERAL = {"_ORE", "RAW_", "COPPER", "AMETHYST", "ANCIENT_DEBRIS", "IRON_BLOCK", "GOLD_BLOCK", "DIAMOND_BLOCK",
            "EMERALD_BLOCK", "LAPIS_BLOCK", "COAL_BLOCK", "NETHERITE_BLOCK", "REDSTONE_BLOCK"};
    private static final String[] REDSTONE = {"REDSTONE", "PISTON", "OBSERVER", "HOPPER", "DISPENSER", "DROPPER", "REPEATER", "COMPARATOR", "LEVER",
            "BUTTON", "PRESSURE_PLATE", "RAIL", "TNT", "TARGET", "DAYLIGHT", "NOTE_BLOCK", "CRAFTER", "LIGHTNING_ROD", "TRIPWIRE", "SCULK",
            "TRAPPED_CHEST", "IRON_DOOR", "IRON_TRAPDOOR"};
    private static final String[] OCEAN = {"CORAL", "PRISMARINE", "SEA_LANTERN", "SPONGE", "KELP", "TURTLE_EGG", "CONDUIT", "SNIFFER_EGG", "SEAGRASS",
            "SEA_PICKLE"};
    private static final String[] DECOR = {"CHEST", "FURNACE", "SMOKER", "CRAFTING_TABLE", "ANVIL", "BARREL", "LANTERN", "TORCH", "BED", "BOOKSHELF",
            "LECTERN", "POT", "SKULL", "HEAD", "BANNER", "CAMPFIRE", "SIGN", "CAULDRON", "COMPOSTER", "GRINDSTONE", "LOOM", "STONECUTTER",
            "CARTOGRAPHY", "FLETCHING", "SMITHING", "ENCHANTING", "BREWING", "BELL", "BEACON", "JUKEBOX", "SCAFFOLDING", "LADDER", "CHAIN",
            "IRON_BARS", "BEEHIVE", "BEE_NEST", "CANDLE", "CREAKING_HEART", "HEAVY_CORE", "COBWEB", "FROGLIGHT", "SLIME_BLOCK",
            "HONEY", "SHELF", "ROD", "CAKE", "DRIED_GHAST"};
    private static final Set<String> NATURAL = Set.of("STONE", "GRANITE", "DIORITE", "ANDESITE", "DEEPSLATE", "TUFF", "CALCITE", "DIRT", "COARSE_DIRT",
            "ROOTED_DIRT", "GRASS_BLOCK", "PODZOL", "MYCELIUM", "MUD", "CLAY", "SAND", "RED_SAND", "GRAVEL", "SNOW", "SNOW_BLOCK", "POWDER_SNOW",
            "ICE", "PACKED_ICE", "BLUE_ICE", "DRIPSTONE_BLOCK", "POINTED_DRIPSTONE", "COBBLESTONE", "MOSSY_COBBLESTONE", "COBBLED_DEEPSLATE",
            "PALE_MOSS_BLOCK");
    private static final String[] BUILDING = {"BRICK", "STONE", "DEEPSLATE", "TUFF", "GRANITE", "DIORITE", "ANDESITE", "SANDSTONE", "SMOOTH", "POLISHED",
            "CHISELED", "CUT_", "PACKED_MUD", "MUD_BRICK", "CALCITE", "GLASS", "TERRACOTTA", "CONCRETE", "SLAB", "STAIRS", "WALL"};
    /** 식물 이름이 들어 있어도 나무 가공품인 것 */
    private static final String[] WOOD_SHAPES = {"PLANKS", "STEM", "HYPHAE", "WALL", "SLAB", "STAIRS", "FENCE", "DOOR", "SIGN", "BUTTON", "PLATE",
            "POT", "_BLOCK", "MOSAIC", "RAFT", "SHELF", "BRICK", "COBBLE", "STONE"};

    private static boolean has(String n, String[] keys) {
        for (String k : keys) if (n.contains(k)) return true;
        return false;
    }

    static int blockCat(String n) {
        if (NATURAL.contains(n)) return 0;
        if (has(n, OCEAN)) return 6;
        if (n.equals("BROWN_MUSHROOM_BLOCK") || n.equals("RED_MUSHROOM_BLOCK") || n.equals("MUSHROOM_STEM") || n.equals("MOSS_BLOCK")
                || n.equals("HAY_BLOCK") || n.equals("BAMBOO") || has(n, PLANT) && !has(n, WOOD_SHAPES)) return 5;
        if (n.contains("WART") || n.contains("NYLIUM")) return 7;
        if (has(n, REDSTONE) && !n.equals("REDSTONE_BLOCK") && !n.endsWith("REDSTONE_ORE")) return 8;
        for (String c : COLORS) if (n.startsWith(c)) return 4;
        if (n.equals("GLASS") || n.equals("GLASS_PANE") || n.equals("TINTED_GLASS") || n.equals("TERRACOTTA") || n.equals("CANDLE")) return 4;
        if (has(n, MINERAL)) return 3;
        if (has(n, NETHER_END)) return 7;
        if (has(n, WOODS) || n.startsWith("PALE_OAK") || n.startsWith("DARK_OAK") || n.contains("_LOG") || n.contains("PLANKS")) return 1;
        if (has(n, DECOR)) return 9;
        if (has(n, BUILDING)) return 2;
        return 0;
    }

    private final WoodhavenPlugin plugin;
    private final NamespacedKey dexKey, paidKey, titleKey;
    /** 분류별 항목 키 (블록: 재료 이름, 우드헤이븐: 아이템 id, 동물: animal:<종>[_shiny]) */
    private final List<List<String>> entries = new ArrayList<>();
    private final Set<String> allBlocks = new LinkedHashSet<>();
    private final Map<UUID, Set<String>> cache = new HashMap<>();

    Dex(WoodhavenPlugin plugin) {
        this.plugin = plugin;
        dexKey = new NamespacedKey(plugin, "dex");
        paidKey = new NamespacedKey(plugin, "dex_paid");
        titleKey = new NamespacedKey(plugin, "dex_title");
        for (int i = 0; i < CATS.length; i++) entries.add(new ArrayList<>());
        for (Material m : Material.values()) {
            if (m.isLegacy() || !m.isBlock() || !m.isItem() || m.isAir() || UNOBTAINABLE.contains(m)) continue;
            String n = m.name();
            if (n.contains("COMMAND_BLOCK") || n.startsWith("INFESTED_") || n.startsWith("STRUCTURE_") || n.startsWith("TEST_") || n.equals("JIGSAW")) continue;
            entries.get(blockCat(n)).add(n);
            allBlocks.add(n);
        }
        for (String id : CustomItems.DEFS.keySet()) if (!NOT_LISTED.contains(id)) entries.get(WOODHAVEN).add(id);
        for (HuntLife.Species sp : HuntLife.Species.values()) {
            entries.get(ANIMALS).add("animal:" + sp.name());
            entries.get(ANIMALS).add("animal:" + sp.name() + "_shiny");
        }
    }

    int total() {
        int n = 0;
        for (List<String> l : entries) n += l.size();
        return n;
    }

    // ------------------------------------------------------------ 기록

    private Set<String> of(Player p) {
        return cache.computeIfAbsent(p.getUniqueId(), u -> new LinkedHashSet<>(
                p.getPersistentDataContainer().getOrDefault(dexKey, PersistentDataType.LIST.strings(), List.of())
                        .stream().filter(key -> !NOT_LISTED.contains(key)).toList()));
    }

    private void save(Player p, Set<String> s) {
        p.getPersistentDataContainer().set(dexKey, PersistentDataType.LIST.strings(), new ArrayList<>(s));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        cache.remove(e.getPlayer().getUniqueId());
    }

    int count(Player p) {
        return of(p).size();
    }

    String title(Player p) {
        return p.getPersistentDataContainer().getOrDefault(titleKey, PersistentDataType.STRING, "없음");
    }

    /** 이 아이템이 도감 항목이면 키, 아니면 null */
    private String keyOf(ItemStack it) {
        if (it == null || it.isEmpty()) return null;
        String id = CustomItems.idOf(it);
        if (id != null) return CustomItems.DEFS.containsKey(id) && !NOT_LISTED.contains(id) ? id : null;
        String n = it.getType().name();
        return allBlocks.contains(n) ? n : null;
    }

    private int catOf(String key) {
        if (key.startsWith("animal:")) return ANIMALS;
        if (CustomItems.DEFS.containsKey(key)) return WOODHAVEN;
        return blockCat(key);
    }

    /** 동물: 사냥하거나 포획하면 저절로 */
    void registerAnimal(Player p, HuntLife.Species sp, boolean shiny) {
        add(p, "animal:" + sp.name() + (shiny ? "_shiny" : ""), Component.text((shiny ? "이로치 " : "") + sp.name));
    }

    private boolean add(Player p, String key, Component name) {
        Set<String> s = of(p);
        if (!s.add(key)) return false;
        save(p, s);
        p.sendMessage(Component.text("[도감] ", NamedTextColor.GOLD).append(name.color(NamedTextColor.YELLOW))
                .append(Component.text(" 등록! (" + s.size() + "/" + total() + ")", NamedTextColor.YELLOW)));
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.4f);
        rewards(p, s);
        return true;
    }

    private void rewards(Player p, Set<String> s) {
        List<String> paid = new ArrayList<>(p.getPersistentDataContainer().getOrDefault(paidKey, PersistentDataType.LIST.strings(), List.of()));
        boolean changed = false;
        for (Milestone m : MILESTONES) {
            String k = "m" + m.count();
            if (s.size() >= m.count() && !paid.contains(k)) {
                paid.add(k);
                changed = true;
                pay(p, m.money(), m.title(), m.count() + "개 등록");
            }
        }
        for (int c = 0; c < CATS.length; c++) {
            String k = "c" + c;
            if (paid.contains(k) || entries.get(c).isEmpty() || !s.containsAll(entries.get(c))) continue;
            paid.add(k);
            changed = true;
            if (c == WOODHAVEN) pay(p, 300_000, "우드헤이븐 마스터", "우드헤이븐 도감 완성");
            else if (c == ANIMALS) pay(p, 200_000, "수렵의 달인", "수렵 동물 도감 완성");
            else pay(p, BLOCK_CAT_BONUS, null, CATS[c] + " 도감 완성");
        }
        if (!paid.contains("blocks") && s.containsAll(allBlocks)) {
            paid.add("blocks");
            changed = true;
            pay(p, 1_000_000, "블록 박사", "블록 도감 전체 완성");
        }
        if (changed) p.getPersistentDataContainer().set(paidKey, PersistentDataType.LIST.strings(), paid);
    }

    private void pay(Player p, long money, String title, String why) {
        try {
            Economy.add(p.getUniqueId(), BigDecimal.valueOf(money));
        } catch (Exception ex) {
            plugin.getLogger().warning("도감 보상 지급 실패 " + p.getName() + ": " + ex);
        }
        if (title != null) p.getPersistentDataContainer().set(titleKey, PersistentDataType.STRING, title);
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.2f);
        Bukkit.broadcast(Component.text("[도감] ", NamedTextColor.GOLD).append(Component.text(p.getName() + " 님이 " + why + "! "
                + (title != null ? "칭호 「" + title + "」 + " : "") + String.format("%,d", money) + "원", NamedTextColor.AQUA)));
    }

    // ------------------------------------------------------------ 창

    private static final class Holder implements InventoryHolder {
        final int cat, page, filter; // cat -1 = 분류 고르기
        Inventory inv;

        Holder(int cat, int page, int filter) {
            this.cat = cat;
            this.page = page;
            this.filter = filter;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private static final String[] FILTERS = {"전체", "미등록만", "등록만"};
    private static final int PER_PAGE = 36;

    private boolean img(Player p) {
        return ImgScreen.usable(plugin, p);
    }

    private Inventory create(Holder h, Player p, int glyph, String plainTitle, String band) {
        if (img(p)) {
            Component title = Component.text("" + (char) (0xE060 + glyph), NamedTextColor.WHITE).font(FONT)
                    .append(Component.text("", NamedTextColor.WHITE).font(FONT))
                    .append(Component.text(band, NamedTextColor.GOLD).font(Key.key("minecraft", "default")));
            return Bukkit.createInventory(h, 54, title);
        }
        return Bukkit.createInventory(h, 54, Component.text(plainTitle, NamedTextColor.DARK_GREEN));
    }

    private int got(Set<String> s, int cat) {
        int n = 0;
        for (String k : entries.get(cat)) if (s.contains(k)) n++;
        return n;
    }

    void open(Player p) {
        openHome(p, 0);
    }

    private void openHome(Player p, int filter) {
        Set<String> s = of(p);
        boolean pic = img(p);
        Holder h = new Holder(-1, 0, filter);
        Inventory inv = create(h, p, 0, "도감 · 분류 고르기", "전체 " + s.size() + "/" + total() + " · 칭호 " + title(p));
        h.inv = inv;
        if (!pic) for (int i = 0; i < 54; i++) inv.setItem(i, Gui.pane(Material.BLACK_STAINED_GLASS_PANE));
        for (int i = 0; i < CATS.length; i++) {
            int r = 1 + i / 3, c0 = (i % 3) * 3;
            int g = got(s, i), n = entries.get(i).size();
            String[] lore = {(g == n ? "+" : "!") + g + " / " + n + " 등록", "!클릭해서 보기"};
            ItemStack icon = i == ANIMALS ? Gui.model(Material.PAPER, "deer_m_head", CATS[i], NamedTextColor.GOLD, lore)
                    : Gui.icon(CAT_ICONS[i], CATS[i], NamedTextColor.GOLD, lore);
            ItemStack tip = pic ? Gui.hidden(CATS[i], NamedTextColor.GOLD, lore) : Gui.icon(Material.GRAY_STAINED_GLASS_PANE, CATS[i], NamedTextColor.GOLD, lore);
            inv.setItem(r * 9 + c0, icon);
            inv.setItem(r * 9 + c0 + 1, tip);
            inv.setItem(r * 9 + c0 + 2, tip);
        }
        ItemStack info = infoIcon(p, s, pic);
        for (int sl : new int[] {48, 49, 50}) inv.setItem(sl, info);
        inv.setItem(8, pic ? Gui.hidden("닫기", NamedTextColor.GRAY) : Gui.icon(Material.BARRIER, "닫기", NamedTextColor.GRAY));
        p.openInventory(inv);
    }

    private ItemStack infoIcon(Player p, Set<String> s, boolean pic) {
        Milestone next = null;
        for (Milestone m : MILESTONES) if (s.size() < m.count()) { next = m; break; }
        String[] lore = {"!전체 " + s.size() + " / " + total(), "칭호: " + title(p),
                next == null ? "+모든 단계 보상을 받았어요" : "다음 보상: " + next.count() + "개 → " + String.format("%,d", next.money()) + "원 · 「" + next.title() + "」",
                "블록 한 분류 완성 +" + String.format("%,d", BLOCK_CAT_BONUS) + "원 · 블록 전체 +1,000,000원",
                "우드헤이븐 완성 +300,000원 · 수렵 동물 완성 +200,000원",
                "블록·아이템: 아래 인벤토리의 아이템을 클릭해 제출 (1개 사라짐)", "동물: 수렵 섬에서 사냥하거나 포획하면 저절로 등록"};
        return pic ? Gui.hidden("내 도감", NamedTextColor.GOLD, lore) : Gui.icon(Material.WRITABLE_BOOK, "내 도감", NamedTextColor.GOLD, lore);
    }

    private void openList(Player p, int cat, int page, int filter) {
        Set<String> s = of(p);
        boolean pic = img(p);
        List<String> list = new ArrayList<>();
        for (String k : entries.get(cat)) {
            boolean hasIt = s.contains(k);
            if (filter == 1 && hasIt || filter == 2 && !hasIt) continue;
            list.add(k);
        }
        int pages = Math.max(1, (list.size() + PER_PAGE - 1) / PER_PAGE);
        page = Math.floorMod(page, pages);
        Holder h = new Holder(cat, page, filter);
        String band = CATS[cat] + " " + got(s, cat) + "/" + entries.get(cat).size() + " · " + (page + 1) + "/" + pages + "쪽 · " + FILTERS[filter];
        Inventory inv = create(h, p, 1, "도감 · " + band, band);
        h.inv = inv;
        if (!pic) for (int i = 0; i < 54; i++) inv.setItem(i, Gui.pane(Material.BLACK_STAINED_GLASS_PANE));
        for (int i = 0; i < PER_PAGE; i++) {
            int slot = 9 + i;
            if (page * PER_PAGE + i < list.size()) {
                String k = list.get(page * PER_PAGE + i);
                inv.setItem(slot, icon(k, s.contains(k)));
            } else if (!pic) inv.setItem(slot, null);
        }
        ItemStack back = pic ? Gui.hidden("← 분류로", NamedTextColor.YELLOW) : Gui.icon(Material.OAK_DOOR, "← 분류로", NamedTextColor.YELLOW);
        inv.setItem(45, back);
        inv.setItem(46, back);
        inv.setItem(48, pic ? Gui.hidden("이전 쪽", NamedTextColor.YELLOW) : Gui.icon(Material.ARROW, "이전 쪽", NamedTextColor.YELLOW));
        inv.setItem(49, pic ? Gui.hidden("보기: " + FILTERS[filter], NamedTextColor.AQUA, "!클릭해서 바꾸기 (전체 / 미등록만 / 등록만)")
                : Gui.icon(Material.HOPPER, "보기: " + FILTERS[filter], NamedTextColor.AQUA, "!클릭해서 바꾸기 (전체 / 미등록만 / 등록만)"));
        inv.setItem(50, pic ? Gui.hidden("다음 쪽", NamedTextColor.YELLOW) : Gui.icon(Material.ARROW, "다음 쪽", NamedTextColor.YELLOW));
        ItemStack info = infoIcon(p, s, pic);
        inv.setItem(52, info);
        inv.setItem(53, info);
        inv.setItem(8, pic ? Gui.hidden("닫기", NamedTextColor.GRAY) : Gui.icon(Material.BARRIER, "닫기", NamedTextColor.GRAY));
        p.openInventory(inv);
    }

    private ItemStack icon(String k, boolean hasIt) {
        Component name;
        ItemStack it;
        if (k.startsWith("animal:")) {
            String sp = k.substring(7);
            boolean shiny = sp.endsWith("_shiny");
            HuntLife.Species species = HuntLife.Species.valueOf(shiny ? sp.substring(0, sp.length() - 6) : sp);
            name = Component.text(shiny ? "이로치 " + species.name : species.name);
            it = new ItemStack(Material.PAPER);
            ItemMeta m = it.getItemMeta();
            m.setItemModel(new NamespacedKey("woodhaven", species.name().toLowerCase() + (shiny ? "_s" : "") + "_m_head"));
            it.setItemMeta(m);
        } else if (CustomItems.DEFS.containsKey(k)) {
            name = Component.text(CustomItems.DEFS.get(k).name());
            it = CustomItems.create(k, 1);
        } else {
            name = Component.translatable(Material.valueOf(k).translationKey());
            it = new ItemStack(Material.valueOf(k));
        }
        if (!hasIt) { // 미등록: 물음표 칸 (이름은 보여 준다)
            it = new ItemStack(Material.PAPER);
            ItemMeta m = it.getItemMeta();
            m.setItemModel(new NamespacedKey("woodhaven", "dex_unknown"));
            it.setItemMeta(m);
        }
        ItemMeta m = it.getItemMeta();
        m.displayName(name.color(hasIt ? NamedTextColor.GREEN : NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        m.lore(List.of(hasIt ? Component.text("✔ 등록됨", NamedTextColor.GREEN).decoration(TextDecoration.ITALIC, false)
                : Component.text(k.startsWith("animal:") ? "✘ 미등록 · 수렵 섬에서 사냥하거나 포획" : "✘ 미등록 · 아래 인벤토리에서 클릭해 제출",
                NamedTextColor.RED).decoration(TextDecoration.ITALIC, false)));
        m.setEnchantmentGlintOverride(hasIt);
        it.setItemMeta(m);
        it.setAmount(1);
        return it;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder h)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getClickedInventory() != null && e.getClickedInventory() != e.getInventory()) { // 아래 인벤토리: 제출
            ItemStack it = e.getCurrentItem();
            String k = keyOf(it);
            if (k == null) {
                if (it != null && !it.isEmpty()) p.sendActionBar(Component.text("도감에 없는 아이템이에요", NamedTextColor.GRAY));
                return;
            }
            if (of(p).contains(k)) {
                p.sendActionBar(Component.text("이미 등록된 아이템이에요", NamedTextColor.GRAY));
                return;
            }
            Component name = CustomItems.DEFS.containsKey(k) ? Component.text(CustomItems.DEFS.get(k).name())
                    : Component.translatable(Material.valueOf(k).translationKey());
            it.setAmount(it.getAmount() - 1);
            add(p, k, name);
            int c = catOf(k);
            Bukkit.getScheduler().runTask(plugin, () -> openList(p, c, h.cat == c ? h.page : 0, h.filter));
            return;
        }
        int slot = e.getRawSlot();
        if (slot == 8) {
            Bukkit.getScheduler().runTask(plugin, () -> p.closeInventory());
            return;
        }
        if (h.cat < 0) { // 분류 고르기: 카드 3칸 어디를 눌러도
            int r = slot / 9, c = slot % 9;
            if (r < 1 || r > 4) return;
            int cat = (r - 1) * 3 + c / 3;
            if (cat < CATS.length) {
                p.playSound(p.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.8f, 1f);
                Bukkit.getScheduler().runTask(plugin, () -> openList(p, cat, 0, h.filter));
            }
            return;
        }
        Runnable next = switch (slot) {
            case 45, 46 -> () -> openHome(p, h.filter);
            case 48 -> () -> openList(p, h.cat, h.page - 1, h.filter);
            case 50 -> () -> openList(p, h.cat, h.page + 1, h.filter);
            case 49 -> () -> openList(p, h.cat, 0, (h.filter + 1) % FILTERS.length);
            default -> null;
        };
        if (next != null) {
            p.playSound(p.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.6f, 1.2f);
            Bukkit.getScheduler().runTask(plugin, next);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }

    /** 점검용: 분류별 항목 수와 분류마다 몇 개의 예 */
    String stats() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < CATS.length; i++) b.append(CATS[i]).append(' ').append(entries.get(i).size()).append(" · ");
        return b.append("합계 ").append(total()).toString();
    }

    /** 점검용: 분류마다 항목 목록 (로그) */
    void dump() {
        for (int i = 0; i < CATS.length; i++) plugin.getLogger().info("[dex] " + CATS[i] + ": " + String.join(",", entries.get(i)));
    }
}
