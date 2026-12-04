package kr.woodhaven.core;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 요리 솥: 아이템 cooking_pot 을 들고 바닥에 우클릭하면 세워진다 (허수아비와 같은 방식: 모델 + 클릭 판정 + 보이지 않는 충돌 블록).
 * 우클릭하면 요리 창이 열린다: 재료 3x3 칸에 넣으면 배운 요리가 미리 보이고, [끓이기]를 누르면 아래 띠에서 표시가 좌우로 움직인다.
 * 초록 구간에서 멈추면 요리 등급이 오를 확률이 커진다 (실패해도 요리는 나온다). 요리 숙련도 경험치를 얻는다.
 * 재료는 작업대와 같은 조합법(Recipes)으로 맞추므로 새 조합법 설정이 따로 필요 없다. 요리책으로 배운 요리만 만든다.
 * 설치한 곳은 plugins/WoodhavenCore/pots.yml 에 저장된다. 회수: 빈 손 Shift+우클릭 (설치한 사람이나 관리자).
 */
final class CookingPot implements Listener {

    private static final String TAG = "wh_pot";
    static final String ITEM_ID = "cooking_pot";
    private static final int[] GRID = {10, 11, 12, 19, 20, 21, 28, 29, 30};
    private static final int PREVIEW = 24, BUTTON = 33, INFO = 4, BAR = 36, SIZE = 54, CLOSE = 8;

    record Entry(String world, int x, int y, int z, float yaw, String owner) {}

    private final WoodhavenPlugin plugin;
    private final List<Entry> entries = new ArrayList<>();
    SpawnProtection protection;

    CookingPot(WoodhavenPlugin plugin) {
        this.plugin = plugin;
        load();
    }

    private File file() {
        return new File(plugin.getDataFolder(), "pots.yml");
    }

    private void load() {
        entries.clear();
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file());
        for (Map<?, ?> m : y.getMapList("pots")) {
            try {
                entries.add(new Entry(String.valueOf(m.get("world")), ((Number) m.get("x")).intValue(), ((Number) m.get("y")).intValue(),
                        ((Number) m.get("z")).intValue(), ((Number) m.get("yaw")).floatValue(), String.valueOf(m.get("owner"))));
            } catch (RuntimeException e) {
                plugin.getLogger().warning("pots.yml 항목을 건너뜀: " + m);
            }
        }
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        List<Map<String, Object>> out = new ArrayList<>();
        for (Entry e : entries) {
            out.add(Map.of("world", e.world(), "x", e.x(), "y", e.y(), "z", e.z(), "yaw", e.yaw(), "owner", e.owner()));
        }
        y.set("pots", out);
        try {
            y.save(file());
        } catch (IOException ex) {
            plugin.getLogger().warning("pots.yml 저장 실패: " + ex);
        }
    }

    // ------------------------------------------------------------ 모델

    void start() {
        for (Entry e : entries) {
            World w = plugin.getServer().getWorld(e.world());
            if (w == null) continue;
            w.getChunkAtAsync(e.x() >> 4, e.z() >> 4).thenAccept(c -> plugin.getServer().getScheduler().runTask(plugin, () -> ensure(w, e)));
        }
        if (!entries.isEmpty()) plugin.getLogger().info("요리 솥 " + entries.size() + "개");
    }

    void shutdown() {
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof PotHolder) p.closeInventory(); // 재료를 돌려준다
        }
    }

    private boolean has(World w, Entry e) {
        Location c = new Location(w, e.x() + 0.5, e.y(), e.z() + 0.5);
        for (Entity en : w.getNearbyEntities(c, 0.6, 1.5, 0.6)) {
            if ((en instanceof ItemDisplay || en instanceof Interaction) && en.getScoreboardTags().contains(TAG)) return true;
        }
        return false;
    }

    private void ensure(World w, Entry e) {
        if (has(w, e)) return;
        Location base = new Location(w, e.x() + 0.5, e.y(), e.z() + 0.5, e.yaw(), 0);
        ItemStack it = new ItemStack(Material.PAPER);
        ItemMeta meta = it.getItemMeta();
        meta.setItemModel(new NamespacedKey("woodhaven", ITEM_ID));
        it.setItemMeta(meta);
        w.spawn(base, ItemDisplay.class, d -> {
            d.setItemStack(it);
            d.addScoreboardTag(TAG);
            d.setViewRange(1.0f);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setTransformation(new Transformation(new Vector3f(0, 0.5f, 0), new Quaternionf(), new Vector3f(1, 1, 1), new Quaternionf()));
        });
        w.spawn(base, Interaction.class, i -> {
            i.addScoreboardTag(TAG);
            i.setInteractionWidth(0.95f);
            i.setInteractionHeight(0.85f);
            i.setResponsive(true);
        });
        Block b = w.getBlockAt(e.x(), e.y(), e.z());
        if (b.getType().isAir()) b.setType(Material.BARRIER, false);
    }

    private void removeModel(World w, Entry e) {
        Location c = new Location(w, e.x() + 0.5, e.y(), e.z() + 0.5);
        for (Entity en : w.getNearbyEntities(c, 0.6, 1.5, 0.6)) {
            if (en.getScoreboardTags().contains(TAG)) en.remove();
        }
        Block b = w.getBlockAt(e.x(), e.y(), e.z());
        if (b.getType() == Material.BARRIER) b.setType(Material.AIR, false);
    }

    // ------------------------------------------------------------ 설치

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlace(PlayerInteractEvent ev) {
        if (ev.getHand() != EquipmentSlot.HAND || ev.getAction() != Action.RIGHT_CLICK_BLOCK || ev.getClickedBlock() == null) return;
        Player p = ev.getPlayer();
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (!ITEM_ID.equals(CustomItems.idOf(hand))) return;
        ev.setUseInteractedBlock(Event.Result.DENY);
        ev.setUseItemInHand(Event.Result.DENY);
        Block at = ev.getClickedBlock().getRelative(ev.getBlockFace());
        if (!at.getType().isAir() || !at.getRelative(BlockFace.DOWN).getType().isSolid()) {
            Boss.msg(p, "여기에는 놓을 수 없어요 (바닥이 평평하고 위가 비어 있어야 해요)", NamedTextColor.RED);
            return;
        }
        if (protection != null && !protection.mayModify(p, at)) {
            Boss.msg(p, "보호 구역에는 놓을 수 없어요", NamedTextColor.RED);
            return;
        }
        for (Entry o : entries) {
            if (o.world().equals(at.getWorld().getName()) && o.x() == at.getX() && o.y() == at.getY() && o.z() == at.getZ()) return;
        }
        float yaw = Math.round((p.getLocation().getYaw() + 180f) / 90f) * 90f;
        Entry entry = new Entry(at.getWorld().getName(), at.getX(), at.getY(), at.getZ(), yaw, p.getUniqueId().toString());
        entries.add(entry);
        save();
        ensure(at.getWorld(), entry);
        if (p.getGameMode() != GameMode.CREATIVE) hand.setAmount(hand.getAmount() - 1);
        Boss.msg(p, "요리 솥을 놓았어요. 우클릭해서 요리하고, 빈 손 Shift+우클릭으로 회수해요", NamedTextColor.GREEN);
        p.playSound(at.getLocation(), Sound.BLOCK_ANVIL_PLACE, 0.6f, 1.4f);
    }

    private Entry entryAt(Location l) {
        for (Entry e : entries) {
            if (e.world().equals(l.getWorld().getName()) && e.x() == l.getBlockX() && e.y() == l.getBlockY() && e.z() == l.getBlockZ()) return e;
        }
        return null;
    }

    /** 솥을 우클릭: 요리 창 / 빈 손 Shift+우클릭: 회수 */
    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEntityEvent ev) {
        Entity target = ev.getRightClicked();
        if (!target.getScoreboardTags().contains(TAG) || ev.getHand() != EquipmentSlot.HAND) return;
        ev.setCancelled(true);
        Entry found = entryAt(target.getLocation());
        if (found == null) { // 목록에 없는 남은 모델은 치운다
            target.remove();
            return;
        }
        use(ev.getPlayer(), found, target.getLocation());
    }

    /** 솥 자리의 투명 블록(배리어)을 직접 우클릭해도 연다: 방금 놓아서 상호작용 판이 아직 클라이언트에 안 갔거나 블록이 먼저 맞아도 된다 */
    @EventHandler(priority = EventPriority.HIGH)
    public void onUseBlock(PlayerInteractEvent ev) {
        if (ev.getHand() != EquipmentSlot.HAND || ev.getAction() != Action.RIGHT_CLICK_BLOCK || ev.getClickedBlock() == null) return;
        Block cb = ev.getClickedBlock();
        if (cb.getType() != Material.BARRIER) return;
        Entry found = entryAt(cb.getLocation());
        if (found == null) return;
        if (ITEM_ID.equals(CustomItems.idOf(ev.getPlayer().getInventory().getItemInMainHand()))) return; // 솥을 들고 있으면 설치 쪽이 처리
        ev.setCancelled(true);
        use(ev.getPlayer(), found, cb.getLocation());
    }

    private void use(Player p, Entry found, Location l) {
        if (p.isSneaking() && p.getInventory().getItemInMainHand().isEmpty()) {
            if (!found.owner().equals(p.getUniqueId().toString()) && !p.hasPermission("woodhaven.admin")) {
                Boss.msg(p, "다른 사람이 놓은 솥이에요", NamedTextColor.RED);
                return;
            }
            entries.remove(found);
            removeModel(l.getWorld(), found);
            save();
            p.getInventory().addItem(CustomItems.create(ITEM_ID, 1)).values().forEach(r -> p.getWorld().dropItemNaturally(p.getLocation(), r));
            Boss.msg(p, "요리 솥을 회수했어요", NamedTextColor.YELLOW);
            return;
        }
        if (protection != null && !protection.mayModify(p, l.getBlock())) {
            Boss.msg(p, "보호 구역의 솥은 쓸 수 없어요", NamedTextColor.RED);
            return;
        }
        open(p);
    }

    // ------------------------------------------------------------ 요리 창

    static final class PotHolder implements ImgScreen.Free {
        Inventory inv;
        BukkitTask task;
        boolean running;
        boolean img; // 이미지 창(리소스팩) 여부: 아니면 회색 유리판으로 채운 옛 모양
        int marker, dir = 1, zone;
        ItemStack result;     // 미리 보이는 결과 (등급 반영 전 기본)
        String resultId;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private static ItemStack pane(Material m, String name) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(Component.text(name, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        it.setItemMeta(meta);
        return it;
    }

    private static ItemStack icon(Material m, String name, NamedTextColor c, String... lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(Component.text(name, c).decoration(TextDecoration.ITALIC, false));
        List<Component> l = new ArrayList<>();
        for (String s : lore) l.add(Component.text(s, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        meta.lore(l);
        it.setItemMeta(meta);
        return it;
    }

    private static boolean isGrid(int slot) {
        for (int g : GRID) if (g == slot) return true;
        return false;
    }

    private static boolean isButton(int slot) {
        return slot >= BUTTON && slot <= BUTTON + 2;
    }

    private void open(Player p) {
        PotHolder h = new PotHolder();
        h.img = ImgScreen.usable(plugin, p);
        Component level = Component.text(Cooking.summary(p), NamedTextColor.GOLD);
        h.inv = h.img ? ImgScreen.create(h, ImgScreen.POT, level)
                : plugin.getServer().createInventory(h, SIZE, Component.text("요리 솥 · " + Cooking.summary(p), NamedTextColor.DARK_GRAY));
        if (h.img) {
            h.inv.setItem(CLOSE, Gui.hidden("닫기", NamedTextColor.GRAY));
        } else {
            for (int i = 0; i < SIZE; i++) {
                if (!isGrid(i)) h.inv.setItem(i, pane(Material.GRAY_STAINED_GLASS_PANE, " "));
            }
        }
        refresh(p, h);
        p.openInventory(h.inv);
        p.playSound(p.getLocation(), Sound.BLOCK_BARREL_OPEN, 0.6f, 1.3f);
    }

    /** 끓이기 단추: 이미지 창에서는 칸 3개(줄 3, 열 6~8)에 같은 설명을 깐다 */
    private void setButton(PotHolder h, ItemStack it) {
        h.inv.setItem(BUTTON, it);
        if (h.img) {
            ItemStack tip = ImgScreen.tip(it);
            h.inv.setItem(BUTTON + 1, tip);
            h.inv.setItem(BUTTON + 2, tip);
        }
    }

    private ItemStack[] matrix(PotHolder h) {
        ItemStack[] m = new ItemStack[9];
        for (int i = 0; i < 9; i++) m[i] = h.inv.getItem(GRID[i]);
        return m;
    }

    /** 칸 내용이 바뀐 뒤: 어떤 요리가 되는지 미리 보여 준다 */
    private void refresh(Player p, PotHolder h) {
        if (!h.img) {
            h.inv.setItem(INFO, icon(Material.BOOK, Cooking.summary(p), NamedTextColor.GOLD,
                    "황금 작물이 들어가면 등급이 올라요", "끓일 때 초록 구간에서 멈추면 한 단계 더 오를 확률이 커져요"));
        }
        h.result = null;
        h.resultId = null;
        ItemStack[] m = matrix(h);
        boolean any = false;
        for (ItemStack it : m) if (it != null && !it.isEmpty()) any = true;
        if (!any) {
            h.inv.setItem(PREVIEW, icon(Material.BARRIER, "재료를 넣어 주세요", NamedTextColor.GRAY, "왼쪽 3x3 칸에 재료를 놓으면 만들 수 있는 요리가 보여요"));
            setButton(h, icon(Material.GRAY_DYE, "끓이기", NamedTextColor.DARK_GRAY));
            return;
        }
        ItemStack res = plugin.getServer().craftItem(m.clone(), p.getWorld(), p);
        String id = res == null ? null : CustomItems.idOf(res);
        if (id == null || !Cooking.isDish(id)) {
            h.inv.setItem(PREVIEW, icon(Material.BARRIER, "만들 수 있는 요리가 없어요", NamedTextColor.RED, "재료 조합을 확인해 주세요"));
            setButton(h, icon(Material.GRAY_DYE, "끓이기", NamedTextColor.DARK_GRAY));
            return;
        }
        if (!Recipes.learned(p, new NamespacedKey(plugin, id))) {
            h.inv.setItem(PREVIEW, icon(Material.BARRIER, "아직 배우지 않은 요리예요", NamedTextColor.RED, "사서에게서 요리책을 사서 우클릭으로 배워요"));
            setButton(h, icon(Material.GRAY_DYE, "끓이기", NamedTextColor.DARK_GRAY));
            return;
        }
        h.result = res;
        h.resultId = id;
        int g = Cooking.gradeFromGold(Cooking.goldCount(m));
        ItemStack show = Cooking.withGrade(res, g);
        h.inv.setItem(PREVIEW, show);
        setButton(h, icon(Material.CAMPFIRE, "끓이기!", NamedTextColor.GOLD, "누르면 아래 띠의 표시가 움직여요", "초록 구간에서 다시 눌러 멈추세요"));
        resetBar(h);
    }

    private void resetBar(PotHolder h) {
        for (int i = 0; i < 9; i++) h.inv.setItem(BAR + i, h.img ? null : pane(Material.GRAY_STAINED_GLASS_PANE, " "));
    }

    private void drawBar(PotHolder h) {
        for (int i = 0; i < 9; i++) {
            boolean zone = i == h.zone || i == h.zone + 1;
            Material m = i == h.marker ? Material.YELLOW_STAINED_GLASS_PANE : zone ? Material.LIME_STAINED_GLASS_PANE : Material.GRAY_STAINED_GLASS_PANE;
            if (h.img && i != h.marker && !zone) {
                h.inv.setItem(BAR + i, null);
            } else {
                h.inv.setItem(BAR + i, pane(m, i == h.marker ? "지금!" : zone ? "여기서 멈추세요" : " "));
            }
        }
    }

    private void startBoil(Player p, PotHolder h) {
        if (h.running || h.result == null) return;
        h.running = true;
        h.marker = 0;
        h.dir = 1;
        h.zone = 1 + java.util.concurrent.ThreadLocalRandom.current().nextInt(6);
        final int[] ticks = {0};
        h.task = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            if (!p.isOnline() || p.getOpenInventory().getTopInventory().getHolder() != h) {
                if (h.task != null) h.task.cancel();
                h.running = false;
                return;
            }
            drawBar(h);
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.4f, 1.2f);
            h.marker += h.dir;
            if (h.marker >= 8 || h.marker <= 0) h.dir = -h.dir;
            if (++ticks[0] > 40) finish(p, h, false); // 시간이 지나면 실패로 끝난다
        }, 0, 2);
        setButton(h, icon(Material.CLOCK, "멈추기!", NamedTextColor.YELLOW, "초록 구간에서 누르세요"));
    }

    private void finish(Player p, PotHolder h, boolean byClick) {
        if (!h.running) return;
        h.running = false;
        if (h.task != null) h.task.cancel();
        boolean hit = byClick && (h.marker == h.zone || h.marker == h.zone + 1);
        ItemStack[] m = matrix(h);
        ItemStack base = h.result;
        if (base == null) {
            refresh(p, h);
            return;
        }
        int lv = Cooking.level(p);
        int grade = Cooking.gradeFromGold(Cooking.goldCount(m));
        double up = (hit ? 0.35 : 0) + Cooking.upgradeChance(lv);
        boolean upgraded = grade < 3 && Cooking.chance(up);
        if (upgraded) grade++;
        int amount = base.getAmount();
        boolean doubled = Cooking.chance(Cooking.doubleChance(lv));
        if (doubled) amount *= 2;
        boolean saved = Cooking.chance(Cooking.saveChance(lv));
        if (!saved) { // 재료를 하나씩 쓴다 (우유 양동이는 빈 양동이로)
            for (int i = 0; i < 9; i++) {
                ItemStack it = h.inv.getItem(GRID[i]);
                if (it == null || it.isEmpty()) continue;
                Material rem = it.getType().getCraftingRemainingItem();
                it.setAmount(it.getAmount() - 1);
                h.inv.setItem(GRID[i], it.getAmount() <= 0 ? null : it);
                if (rem != null) give(p, new ItemStack(rem));
            }
        }
        ItemStack out = Cooking.withGrade(base.clone(), grade);
        out.setAmount(Math.min(out.getMaxStackSize(), amount));
        give(p, out);
        Cooking.addXp(p, 6 + (hit ? 2 : 0));
        p.playSound(p.getLocation(), hit ? Sound.ENTITY_PLAYER_LEVELUP : Sound.BLOCK_BREWING_STAND_BREW, 1f, hit ? 1.6f : 1f);
        StringBuilder msg = new StringBuilder(hit ? "딱 맞췄어요! " : "완성! ");
        if (upgraded) msg.append("등급이 올랐어요! ");
        if (doubled) msg.append("두 배로 나왔어요! ");
        if (saved) msg.append("재료를 아꼈어요! ");
        p.sendActionBar(Component.text(msg.toString().trim(), hit ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
        refresh(p, h);
    }

    private static void give(Player p, ItemStack it) {
        p.getInventory().addItem(it).values().forEach(r -> p.getWorld().dropItemNaturally(p.getLocation(), r));
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof PotHolder h) || !(e.getWhoClicked() instanceof Player p)) return;
        int raw = e.getRawSlot();
        boolean top = raw < SIZE;
        if (top) {
            if (h.running) { // 끓이는 중에는 띠나 버튼으로 멈추기만 가능
                e.setCancelled(true);
                if (isButton(raw) || (raw >= BAR && raw < BAR + 9)) finish(p, h, true);
                return;
            }
            if (!isGrid(raw)) {
                e.setCancelled(true);
                if (h.img && raw == CLOSE) {
                    p.closeInventory();
                } else if (isButton(raw) && h.result != null) {
                    startBoil(p, h);
                }
                return;
            }
        } else if (e.isShiftClick()) { // 아래 가방에서 Shift 클릭: 첫 빈 재료 칸으로 보낸다
            e.setCancelled(true);
            if (h.running) return;
            ItemStack cur = e.getCurrentItem();
            if (cur == null || cur.isEmpty()) return;
            for (int g : GRID) {
                ItemStack in = h.inv.getItem(g);
                if (in == null || in.isEmpty()) {
                    h.inv.setItem(g, cur.clone());
                    e.setCurrentItem(null);
                    break;
                }
                if (in.isSimilar(cur) && in.getAmount() < in.getMaxStackSize()) {
                    int move = Math.min(cur.getAmount(), in.getMaxStackSize() - in.getAmount());
                    in.setAmount(in.getAmount() + move);
                    cur.setAmount(cur.getAmount() - move);
                    e.setCurrentItem(cur.getAmount() <= 0 ? null : cur);
                    if (cur.getAmount() <= 0) break;
                }
            }
        } else if (e.getClick() == ClickType.DOUBLE_CLICK) {
            e.setCancelled(true); // 모으기는 솥 칸의 재료까지 빨아들일 수 있다
        }
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (p.getOpenInventory().getTopInventory().getHolder() == h) refresh(p, h);
        });
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof PotHolder h) || !(e.getWhoClicked() instanceof Player p)) return;
        for (int raw : e.getRawSlots()) {
            if (raw < SIZE && (!isGrid(raw) || h.running)) {
                e.setCancelled(true);
                return;
            }
        }
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (p.getOpenInventory().getTopInventory().getHolder() == h) refresh(p, h);
        });
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder() instanceof PotHolder h) || !(e.getPlayer() instanceof Player p)) return;
        if (h.task != null) h.task.cancel();
        h.running = false;
        for (int g : GRID) { // 넣어 둔 재료를 돌려준다
            ItemStack it = h.inv.getItem(g);
            if (it != null && !it.isEmpty()) give(p, it);
            h.inv.setItem(g, null);
        }
        p.playSound(p.getLocation(), Sound.BLOCK_BARREL_CLOSE, 0.6f, 1.3f);
    }

    int count() {
        return entries.size();
    }
}
