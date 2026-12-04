package kr.woodhaven.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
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
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 보스 진행: 난이도 단계(보통·어려움·지옥), 클리어 기록과 해금, 보스 순서 잠금, 열쇠와 열쇠 제작대.
 * 기록은 플레이어 PDC(boss clear_<보스>_<단계>)에 저장한다. 열쇠는 입구 제단에서 입장할 때 1개 소모(보스가 나타나는 순간)이고,
 * 보통 열쇠는 기존 입장 재료+돈만으로 만들 수 있다(첫 열쇠가 막히지 않게). 어려움·지옥 열쇠에는 열쇠 조각·정수가 더 든다.
 */
final class BossProgress implements Listener {

    /** 난이도 단계. 체력은 balance_dps.py 의 총 DPS 표(명중·회피 60% 가정)로 맞췄다: 보통 = 초반~중반 장비(사냥 1~25, +0~+3)로 혼자 약 6분,
     *  어려움 = 후반 장비(사냥 40, +7)로 약 7분, 지옥 = 만렙 장비(사냥 50, +10, 매의 눈)로 약 8분 (격노 11분 전에 끝나게).
     *  방어구 강화는 조각마다 받는 피해가 +10에서 -16%(누적 곡선, Enhance.ARMOR_BONUS)라서 4조각 +10이면 -64% 이고, 총은 +10에서 피해 +200%(Enhance.GUN_BONUS). dmg 는 그만큼을 감안해 올렸다:
     *  어려움 2.0 (+7 세트 -36% → 실제 약 1.3배), 지옥 4.0 (+10 세트 -64% → 실제 약 1.75배), 강화 안 한 방어구면 표기 배율 그대로 맞는다.
     *  hpPerPlayer: 참여자 1명당 맞춰야 하는 유효 체력, dmg: 보스가 주는 피해 배율, interval: 패턴 간격 배율(작을수록 자주),
     *  maxDeaths: 1인당 죽을 수 있는 횟수, enrageSec: 이 시간(초)이 지나면 격노(0이면 없음) */
    enum Tier {
        NORMAL(1, "보통", 5000, 1.0, 1.0, 5, 0, NamedTextColor.GREEN),
        HARD(2, "어려움", 12500, 2.0, 0.8, 3, 0, NamedTextColor.GOLD),
        HELL(3, "지옥", 52000, 4.0, 0.9, 1, 300, NamedTextColor.RED);

        final int id;
        final String label;
        final double hpPerPlayer, dmg, interval;

        /** 보스별 체력(1인당): 고목의 수호자는 보통 6천 · 어려움 1만 2천 · 지옥 2만 5천,
         *  서리 거인은 보통 1만 5천에서 시작해 어려움 3만 · 지옥 6만. 그 밖의 보스는 난이도 기본값 */
        double hpFor(String bossId) {
            if ("sand_terrak".equals(bossId)) { // 나르가스 다음 보스: +51~+60 장비 기준 (총 x24 → x32). 핵이 닫혀 있는 동안 몸은 피해 x0.6, 핵은 x3 (임시값)
                return this == NORMAL ? 100000 : this == HARD ? 170000 : 250000;
            }
            if ("abyss_nargas".equals(bossId)) { // 이그니스(+31~+40) 다음 보스: +41~+50 장비 기준 (임시값, 강화 확장 뒤 다시 맞춘다)
                return this == NORMAL ? 80000 : this == HARD ? 140000 : 200000;
            }
            if ("fire_drake".equals(bossId)) { // 마녀(+21~+30) 다음 보스: 장비가 더 강하다고 보고 마녀보다 위
                return this == NORMAL ? 40000 : this == HARD ? 80000 : 150000;
            }
            if ("moon_witch".equals(bossId)) {
                // +20~+30강 장비 기준 (총 피해 x6~x11): 고목·서리와 같은 비율로 맞춘 값
                return this == NORMAL ? 25000 : this == HARD ? 50000 : 100000;
            }
            if ("root_guardian".equals(bossId)) {
                return this == NORMAL ? 6000 : this == HARD ? 12000 : 25000;
            } else if ("frost_giant".equals(bossId)) {
                return this == NORMAL ? 15000 : this == HARD ? 30000 : 60000;
            }
            return hpPerPlayer;
        }
        final int maxDeaths, enrageSec;
        final NamedTextColor color;

        Tier(int id, String label, double hp, double dmg, double interval, int maxDeaths, int enrageSec, NamedTextColor color) {
            this.id = id;
            this.label = label;
            this.hpPerPlayer = hp;
            this.dmg = dmg;
            this.interval = interval;
            this.maxDeaths = maxDeaths;
            this.enrageSec = enrageSec;
            this.color = color;
        }

        static Tier of(int id) {
            for (Tier t : values()) if (t.id == id) return t;
            return NORMAL;
        }
    }

    /** 보스 순서 잠금: 키 보스의 [보통]은 값 보스의 [보통]을 깬 사람만 입장·제작 (마녀는 만들 때 추가) */
    static final Map<String, String> PREREQ = Map.of("frost_giant", "root_guardian", "moon_witch", "frost_giant", "fire_drake", "moon_witch", "abyss_nargas", "fire_drake",
            "sand_terrak", "abyss_nargas");
    private static final String[] BOSS_ORDER = {"root_guardian", "frost_giant", "moon_witch", "fire_drake", "abyss_nargas", "sand_terrak"};

    private final WoodhavenPlugin plugin;
    private final Boss boss;
    private final NamespacedKey propKey, kindKey;

    BossProgress(WoodhavenPlugin plugin, Boss boss) {
        this.plugin = plugin;
        this.boss = boss;
        propKey = new NamespacedKey(plugin, "hub_prop");
        kindKey = new NamespacedKey(plugin, "hub_prop_kind");
        // 예전에 만든 config.yml 에는 제작대 좌표가 없어서 클릭 판정이 세워지지 않았다 → 없으면 기본 좌표를 쓴다
        plugin.getConfig().addDefault("boss.key-table", List.of(2460, 71, 234));
        plugin.getConfig().addDefault("boss.enhance-table", List.of(2472, 71, 234));
        // 열쇠 제작대·강화대 모델: 저장되지 않는 디스플레이라서 서버가 켜질 때와 이후 주기적으로 없으면 다시 세운다
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::ensureProps, 100, 200);
    }

    // ------------------------------------------------------------ 제작대 모델 (입구 대전당)

    /** 제작대 자리의 청크가 켜질 때(플레이어가 가까이 왔을 때) 바로 세운다 */
    @EventHandler
    public void onChunkLoad(org.bukkit.event.world.ChunkLoadEvent e) {
        plugin.getServer().getScheduler().runTaskLater(plugin, boss.tables::ensureAll, 5);
        if (boss.arenas().isEmpty() || !e.getWorld().getName().equals(boss.arenas().get(0).worldName)) return;
        for (String cfg : new String[]{"boss.key-table", "boss.enhance-table"}) {
            List<Integer> v = plugin.getConfig().getIntegerList(cfg);
            if (v.size() >= 3 && (v.get(0) >> 4) == e.getChunk().getX() && (v.get(2) >> 4) == e.getChunk().getZ()) {
                plugin.getServer().getScheduler().runTaskLater(plugin, this::ensureProps, 5);
                return;
            }
        }
    }

    void ensureProps() {
        ensureProp("boss.key-table", "key_crafting_table", "key");
        ensureProp("boss.enhance-table", "weapon_upgrade_table", "enhance");
        boss.tables.ensureAll();
    }

    /** 제작대 자리에 모델 디스플레이와 클릭 판정(상호작용 엔티티)을 하나씩 세운다. 정면이 남쪽(광장 쪽)을 보게 한다.
     *  보이지 않는 배리어 블록은 서바이벌에서 클릭이 블록에 닿지 않아서, 클릭은 상호작용 엔티티가 받는다 */
    private void ensureProp(String cfg, String model, String kind) {
        List<Integer> v = plugin.getConfig().getIntegerList(cfg);
        if (v.size() < 3 || boss.arenas().isEmpty()) return;
        World w = Bukkit.getWorld(boss.arenas().get(0).worldName);
        if (w == null) return;
        ensureAt(new Location(w, v.get(0) + 0.5, v.get(1), v.get(2) + 0.5), model, kind, 180f);
    }

    boolean isProp(Entity e) {
        return e.getPersistentDataContainer().has(propKey, PersistentDataType.BYTE);
    }

    /** at(블록 바닥 중심)에 제작대 모델과 클릭 판정이 하나씩 서 있게 한다. yawDeg: 플레이어가 바라보는 방향 기준(모델 정면이 그 반대를 봄) */
    void ensureAt(Location at, String model, String kind, float yawDeg) {
        World w = at.getWorld();
        if (!w.isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4)) return;
        boolean hasDisplay = false, hasHit = false;
        for (Entity e : w.getNearbyEntities(at, 0.7, 3, 0.7)) { // 바로 이 자리의 것만 (가까이 놓인 다른 제작대의 엔티티와 헷갈리지 않게)
            Byte tag = e.getPersistentDataContainer().get(propKey, PersistentDataType.BYTE);
            if (tag == null) continue;
            if (e instanceof ItemDisplay && tag == 1) hasDisplay = true;
            if (e instanceof Interaction && tag == 2) hasHit = true;
        }
        if (!hasDisplay) {
            ItemStack it = new ItemStack(Material.PACKED_ICE);
            ItemMeta meta = it.getItemMeta();
            boolean vanilla = model.contains(":"); // 전용 모델이 아직 없는 제작대: 바닐라 블록 모양, 블록 크기 그대로
            meta.setItemModel(vanilla ? NamespacedKey.fromString(model) : new NamespacedKey("woodhaven", "skill_" + model));
            it.setItemMeta(meta);
            float s = vanilla ? 1.0f : 1.6f;
            Quaternionf q = new Quaternionf().rotateY((float) Math.toRadians(-yawDeg));
            Vector3f tr = new Vector3f(0, 0.5f * s + 0.02f, 0).rotate(q);
            w.spawn(at, ItemDisplay.class, d -> {
                d.setItemStack(it);
                d.setPersistent(false);
                d.setViewRange(2f);
                d.setDisplayWidth(4f);
                d.setDisplayHeight(5f);
                d.setBrightness(new Display.Brightness(13, 15));
                d.getPersistentDataContainer().set(propKey, PersistentDataType.BYTE, (byte) 1);
                d.setTransformation(new Transformation(tr, q, new Vector3f(s, s, s), new Quaternionf()));
            });
        }
        if (!hasHit) {
            w.spawn(at, Interaction.class, i -> {
                i.setInteractionWidth(1.4f);
                i.setInteractionHeight(2.2f);
                i.setResponsive(true);
                i.setPersistent(false);
                i.getPersistentDataContainer().set(propKey, PersistentDataType.BYTE, (byte) 2);
                i.getPersistentDataContainer().set(kindKey, PersistentDataType.STRING, kind);
            });
        }
    }

    /** 제작대 모델을 우클릭 (빈 손 Shift+우클릭이면 설치형 제작대 회수) */
    @EventHandler
    public void onPropClick(org.bukkit.event.player.PlayerInteractEntityEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || !(e.getRightClicked() instanceof Interaction i)) return;
        if (i.getPersistentDataContainer().getOrDefault(propKey, PersistentDataType.BYTE, (byte) 0) != 2) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        if (p.isSneaking() && boss.tables.tryPickup(p, i.getLocation())) return;
        String kind = i.getPersistentDataContainer().get(kindKey, PersistentDataType.STRING);
        if ("key".equals(kind)) openKeyTable(p);
        else if ("enhance".equals(kind)) boss.enhance.open(p);
        else if ("capture".equals(kind) && plugin.huntGear != null) plugin.huntGear.openCraft(p);
        else if ("hunt_upgrade".equals(kind) && plugin.huntGear != null) plugin.huntGear.openUpgrade(p);
    }

    // ------------------------------------------------------------ 기록과 해금

    private NamespacedKey clearKey(String bossId, int tier) {
        return new NamespacedKey(plugin, "clear_" + bossId + "_" + tier);
    }

    boolean cleared(Player p, String bossId, int tier) {
        return p.getPersistentDataContainer().getOrDefault(clearKey(bossId, tier), PersistentDataType.INTEGER, 0) > 0;
    }

    void markCleared(Player p, String bossId, int tier) {
        var pdc = p.getPersistentDataContainer();
        pdc.set(clearKey(bossId, tier), PersistentDataType.INTEGER, pdc.getOrDefault(clearKey(bossId, tier), PersistentDataType.INTEGER, 0) + 1);
    }

    /** 입장·열쇠 제작이 막혀 있는 이유 (null 이면 가능) */
    String lockReason(Player p, Boss.Def d, int tier) {
        String pre = PREREQ.get(d.id());
        if (pre != null && !cleared(p, pre, 1)) return Boss.DEFS.get(pre).name() + " [보통]을 먼저 깨야 해요";
        if (tier > 1 && !cleared(p, d.id(), tier - 1)) return d.name() + " [" + Tier.of(tier - 1).label + "]을 먼저 깨야 해요";
        return null;
    }

    /** 처음 열 때 기본으로 고를 단계: 열려 있는 가장 높은 단계 */
    Tier recommendedTier(Player p, Boss.Def d) {
        Tier best = Tier.NORMAL;
        for (Tier t : Tier.values()) if (lockReason(p, d, t.id) == null) best = t;
        return best;
    }

    // ------------------------------------------------------------ 열쇠와 재료 (커스텀 아이템)

    // ---- 귀속: 정수·유물은 버리거나 상자·다른 사람에게 옮길 수 없다 (한 사람에게 몰아주기 방지)
    private static boolean soulbound(ItemStack it) {
        if (it == null || it.isEmpty()) return false;
        String id = CustomItems.idOf(it);
        return id != null && (id.startsWith("essence_") || id.startsWith("relic_"));
    }

    /** 상자·통·호퍼·수레 같은 보관함인지 (셜커 상자는 제외) (우리 GUI·제작대·가방은 해당 안 됨) */
    private static boolean storage(Inventory inv) {
        if (inv == null) return false;
        InventoryHolder h = inv.getHolder();
        if (h instanceof org.bukkit.block.ShulkerBox) return false; // 셜커 상자는 내 물건 보관용이라 허용
        return h instanceof org.bukkit.block.BlockState || h instanceof org.bukkit.block.DoubleChest || h instanceof Entity;
    }

    @EventHandler(ignoreCancelled = true)
    public void onSoulDrop(org.bukkit.event.player.PlayerDropItemEvent e) {
        if (!soulbound(e.getItemDrop().getItemStack())) return;
        e.setCancelled(true);
        Boss.msg(e.getPlayer(), "정수와 유물은 버리거나 넘길 수 없어요", NamedTextColor.YELLOW);
    }

    @EventHandler(ignoreCancelled = true)
    public void onSoulMove(InventoryClickEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (!storage(top) || top.getHolder() instanceof Player) return;
        boolean bad = false;
        if (e.getClickedInventory() == top) {
            bad = soulbound(e.getCursor()) || (e.getClick().isKeyboardClick() && e.getHotbarButton() >= 0
                    && soulbound(e.getWhoClicked().getInventory().getItem(e.getHotbarButton())));
        } else if (e.isShiftClick()) {
            bad = soulbound(e.getCurrentItem());
        }
        if (bad) {
            e.setCancelled(true);
            if (e.getWhoClicked() instanceof Player p) Boss.msg(p, "정수와 유물은 셜커 상자에만 넣을 수 있어요", NamedTextColor.YELLOW);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onSoulDrag(InventoryDragEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (!storage(top) || !soulbound(e.getOldCursor())) return;
        for (int s : e.getRawSlots()) {
            if (s < top.getSize()) {
                e.setCancelled(true);
                return;
            }
        }
    }

    static String shortId(String bossId) {
        return bossId.startsWith("root") ? "root" : bossId.startsWith("moon") ? "moon" : bossId.startsWith("fire") ? "fire" : bossId.startsWith("abyss") ? "water"
                : bossId.startsWith("sand") ? "sand" : "frost";
    }

    static String keyId(String bossId, int tier) {
        return "key_" + shortId(bossId) + "_" + tier;
    }

    static int shardsNeed(int tier) {
        return tier == 2 ? 2 : tier == 3 ? 3 : 0;
    }

    static int essenceNeed(int tier) {
        return 0;
    }

    int countCustom(Player p, String id) {
        int n = 0;
        for (ItemStack it : p.getInventory().getStorageContents()) {
            if (it != null && !it.isEmpty() && id.equals(CustomItems.idOf(it))) n += it.getAmount();
        }
        return n;
    }

    /** 커스텀 아이템 n개를 빼고 한 개짜리 복사본을 돌려준다 (모자라면 null, 아무것도 빼지 않는다) */
    ItemStack takeCustom(Player p, String id, int n) {
        if (countCustom(p, id) < n) return null;
        ItemStack sample = null;
        int left = n;
        var inv = p.getInventory();
        for (int i = 0; i < inv.getStorageContents().length && left > 0; i++) {
            ItemStack it = inv.getItem(i);
            if (it == null || it.isEmpty() || !id.equals(CustomItems.idOf(it))) continue;
            if (sample == null) {
                sample = it.clone();
                sample.setAmount(1);
            }
            int take = Math.min(left, it.getAmount());
            if (take == it.getAmount()) inv.setItem(i, null);
            else it.setAmount(it.getAmount() - take);
            left -= take;
        }
        return sample;
    }

    void giveCustom(Player p, String id, int amount) {
        ItemStack item = CustomItems.create(id, amount);
        p.getInventory().addItem(item).values().forEach(r -> p.getWorld().dropItemNaturally(p.getLocation(), r));
    }

    // ------------------------------------------------------------ 열쇠 제작

    /** 제작이 안 되는 이유들 (비어 있으면 가능) */
    List<String> craftProblems(Player p, Boss.Def d, Tier t) {
        List<String> out = new ArrayList<>();
        String lock = lockReason(p, d, t.id);
        if (lock != null) out.add(lock);
        out.addAll(boss.missing(p, d, t.id));
        String sh = "shard_" + shortId(d.id()), es = "essence_" + shortId(d.id());
        int needS = shardsNeed(t.id), needE = essenceNeed(t.id);
        if (needS > 0 && countCustom(p, sh) < needS) out.add("열쇠 조각 " + (needS - countCustom(p, sh)) + "개 부족");
        if (needE > 0 && countCustom(p, es) < needE) out.add("정수 " + (needE - countCustom(p, es)) + "개 부족");
        return out;
    }

    boolean craft(Player p, Boss.Def d, Tier t) {
        List<String> problems = craftProblems(p, d, t);
        if (!problems.isEmpty()) {
            Boss.msg(p, "열쇠를 만들 수 없어요: " + problems.get(0), NamedTextColor.RED);
            return false;
        }
        if (!boss.payCosts(p, d, t.id)) {
            Boss.msg(p, "재료와 돈을 내지 못했어요", NamedTextColor.RED);
            return false;
        }
        String sh = "shard_" + shortId(d.id()), es = "essence_" + shortId(d.id());
        if (shardsNeed(t.id) > 0) takeCustom(p, sh, shardsNeed(t.id));
        if (essenceNeed(t.id) > 0) takeCustom(p, es, essenceNeed(t.id));
        giveCustom(p, keyId(d.id(), t.id), 1);
        Boss.msg(p, d.name() + " [" + t.label + "] 열쇠를 만들었어요!", NamedTextColor.GREEN);
        p.playSound(p.getLocation(), org.bukkit.Sound.BLOCK_SMITHING_TABLE_USE, 1f, 1f);
        return true;
    }

    // ------------------------------------------------------------ 열쇠 제작대 (창)

    // 열쇠 제작대: 보스 고르는 첫 화면 → 보스별 열쇠 화면. 리소스팩이 있으면 이미지 창(table_ui.py), 없으면 27칸 기본 창

    private static class TableHolder implements InventoryHolder {
        final String bossId; // null 이면 보스 고르는 첫 화면
        final boolean img;
        int page; // 첫 화면의 쪽 (한 쪽에 보스 4명)
        Inventory inv;

        TableHolder(String bossId, boolean img) {
            this.bossId = bossId;
            this.img = img;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private static final class TableImgHolder extends TableHolder implements ImgScreen.Holder {
        TableImgHolder(String bossId) {
            super(bossId, true);
        }
    }

    private Inventory tableScreen(Player p, String bossId, int glyph, String title) {
        // 첫 화면은 한 쪽에 보스 4명(2x2)씩 쪽을 넘긴다. 나르가스 열쇠 화면도 그림 화면으로 연다 (팩이 없으면 글자 화면)
        boolean img = glyph >= 0 && ImgScreen.usable(plugin, p);
        TableHolder h = img ? new TableImgHolder(bossId) : new TableHolder(bossId, false);
        Inventory inv;
        if (img) {
            inv = ImgScreen.create((ImgScreen.Holder) h, glyph);
            ImgScreen.addCommon(inv, bossId != null);
        } else {
            inv = Bukkit.createInventory(h, 27, Component.text(title, NamedTextColor.GOLD));
            for (int i = 0; i < 27; i++) inv.setItem(i, Gui.pane(Material.BLACK_STAINED_GLASS_PANE));
            if (bossId != null) inv.setItem(18, Gui.icon(Material.ARROW, "뒤로", NamedTextColor.YELLOW, "보스 고르는 화면으로"));
        }
        h.inv = inv;
        return inv;
    }

    /** k번째 카드에 아이템 놓기 (hub = 보스 고르는 화면: 카드 2장, 아이콘은 그림에 있어서 올리지 않는다) */
    private static void tablePlace(Inventory inv, boolean hub, int k, ItemStack it) {
        TableHolder h = (TableHolder) inv.getHolder();
        if (h.img) {
            if (hub) ImgScreen.card4(inv, k, ImgScreen.tip(it), null); // 보스 고르는 화면은 2x2 (아이콘은 그림에 있다)
            else ImgScreen.card(inv, false, k, ImgScreen.tip(it), it);
        } else inv.setItem(hub ? 10 + 2 * k : 11 + 2 * k, it);
    }

    private void tableShow(Player p, Inventory inv) {
        p.openInventory(inv);
        if (inv.getHolder() instanceof TableImgHolder) boss.img.hideBelow(p);
    }

    private static int glyphOf(String bossId) {
        return "frost_giant".equals(bossId) ? ImgScreen.KEY_FROST : "moon_witch".equals(bossId) ? ImgScreen.KEY_MOON : "fire_drake".equals(bossId) ? ImgScreen.KEY_FIRE : "abyss_nargas".equals(bossId) ? ImgScreen.KEY_WATER
                : "sand_terrak".equals(bossId) ? ImgScreen.KEY_SAND : ImgScreen.KEY_ROOT;
    }

    /** 열쇠 제작대 첫 화면: 보스를 고른다 */
    void openKeyTable(Player p) {
        openKeyTable(p, 0);
    }

    /** page: 쪽 (그림 화면은 한 쪽에 4명, 글자 화면은 한 화면에 모두) */
    void openKeyTable(Player p, int page) {
        Inventory inv = tableScreen(p, null, page == 0 ? ImgScreen.HUB_KEY : ImgScreen.HUB_KEY2, "열쇠 제작대");
        TableHolder th = (TableHolder) inv.getHolder();
        if (!th.img) page = 0;
        th.page = page;
        for (int b = 0; b < BOSS_ORDER.length; b++) {
            if (th.img && (b < page * 4 || b >= page * 4 + 4)) continue; // 그림 화면은 쪽마다 4칸
            Boss.Def d = Boss.DEFS.get(BOSS_ORDER[b]);
            if (d == null) continue;
            List<String> lore = new ArrayList<>();
            for (Tier t : Tier.values()) {
                lore.add((cleared(p, d.id(), t.id) ? "+" : "!") + "[" + t.label + "] 열쇠 " + countCustom(p, keyId(d.id(), t.id)) + "개"
                        + (cleared(p, d.id(), t.id) ? "  (클리어)" : ""));
            }
            String lock = lockReason(p, d, 1);
            lore.add(lock != null ? "-잠김: " + lock : "!클릭하면 열쇠 제작 화면이 열려요");
            tablePlace(inv, true, th.img ? b - page * 4 : b, Gui.model(Material.TRIAL_KEY, keyId(d.id(), recommendedTier(p, d).id), d.name(), NamedTextColor.GOLD,
                    lore.toArray(String[]::new)));
        }
        tableShow(p, inv);
    }

    /** 한 보스의 열쇠 제작 화면: 보통·어려움·지옥 */
    void openKeyTable(Player p, Boss.Def d) {
        Inventory inv = tableScreen(p, d.id(), glyphOf(d.id()), d.name() + " 열쇠");
        for (Tier t : Tier.values()) {
            List<String> lore = new ArrayList<>();
            for (Boss.Cost c : d.costs()) {
                int have = boss.countPlain(p, c.match()), need = Boss.materialAmount(c, t.id);
                lore.add((have >= need ? "+" : "-") + c.label() + "  " + have + " / " + need);
            }
            long money = d.costMoney() * t.id;
            lore.add((boss.balanceOf(p).compareTo(java.math.BigDecimal.valueOf(money)) >= 0 ? "+" : "-") + "돈  " + Boss.num(money) + "원");
            if (shardsNeed(t.id) > 0) {
                int have = countCustom(p, "shard_" + shortId(d.id()));
                lore.add((have >= shardsNeed(t.id) ? "+" : "-") + "열쇠 조각  " + have + " / " + shardsNeed(t.id));
            }
            if (essenceNeed(t.id) > 0) {
                int have = countCustom(p, "essence_" + shortId(d.id()));
                lore.add((have >= essenceNeed(t.id) ? "+" : "-") + "정수  " + have + " / " + essenceNeed(t.id));
            }
            lore.add("!보유 열쇠 " + countCustom(p, keyId(d.id(), t.id)) + "개");
            String lock = lockReason(p, d, t.id);
            lore.add(lock != null ? "-잠김: " + lock : "+클릭하면 제작합니다");
            tablePlace(inv, false, t.id - 1, Gui.model(Material.TRIAL_KEY, keyId(d.id(), t.id), d.name() + " 열쇠 [" + t.label + "]", t.color,
                    lore.toArray(String[]::new)));
        }
        tableShow(p, inv);
    }

    @EventHandler
    public void onTableClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof TableHolder h)) return;
        e.setCancelled(true);
        if (h.img && e.getWhoClicked() instanceof Player hp) boss.img.hideBelow(hp);
        if (e.getClickedInventory() != e.getView().getTopInventory() || !(e.getWhoClicked() instanceof Player p)) return;
        int slot = e.getRawSlot();
        boolean hub = h.bossId == null;
        boolean back, close = false;
        int card;
        if (h.img) {
            card = hub ? ImgScreen.card4(slot) : ImgScreen.card(slot, false);
            back = ImgScreen.back(slot);
            close = ImgScreen.close(slot);
        } else {
            back = slot == 18;
            card = hub ? (slot >= 10 && slot <= 18 && slot % 2 == 0 ? (slot - 10) / 2 : -1) : slot == 11 ? 0 : slot == 13 ? 1 : slot == 15 ? 2 : -1;
        }
        final int k = card;
        final boolean isBack = back, isClose = close, nextPage = h.img && hub && (slot == 52 || slot == 53);
        final int pages = (BOSS_ORDER.length + 3) / 4;
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (p.getOpenInventory().getTopInventory() != h.inv) return; // 그 사이 창을 닫았거나 바꿨다
            if (isClose) {
                p.closeInventory();
                return;
            }
            if (nextPage) {
                openKeyTable(p, (h.page + 1) % pages);
                return;
            }
            if (hub) {
                int bi = h.img ? h.page * 4 + k : k;
                Boss.Def d = k >= 0 && bi < BOSS_ORDER.length ? Boss.DEFS.get(BOSS_ORDER[bi]) : null;
                if (d != null) openKeyTable(p, d);
                return;
            }
            if (isBack) {
                int bi = List.of(BOSS_ORDER).indexOf(h.bossId);
                openKeyTable(p, h.img && bi >= 0 ? bi / 4 : 0);
                return;
            }
            Boss.Def d = Boss.DEFS.get(h.bossId);
            if (d == null || k < 0 || k > 2) return;
            craft(p, d, Tier.of(k + 1));
            openKeyTable(p, d);
        });
    }

    @EventHandler
    public void onTableDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof TableHolder) e.setCancelled(true);
    }

    /** 입구 대전당의 열쇠 제작대 블록(config boss.key-table) 우클릭 */
    @EventHandler(priority = EventPriority.HIGH)
    public void onTableBlock(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getClickedBlock() == null) return;
        List<Integer> v = plugin.getConfig().getIntegerList("boss.key-table");
        if (v.size() < 3 || boss.arenas().isEmpty()) return;
        Block b = e.getClickedBlock();
        World w = Bukkit.getWorld(boss.arenas().get(0).worldName);
        if (w == null || !b.getWorld().equals(w) || b.getX() != v.get(0) || b.getY() != v.get(1) || b.getZ() != v.get(2)) return;
        e.setUseInteractedBlock(Event.Result.DENY);
        e.setUseItemInHand(Event.Result.DENY);
        openKeyTable(e.getPlayer());
    }
}
