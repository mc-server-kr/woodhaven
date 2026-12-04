package kr.woodhaven.core;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/** 숙련도: 경험치/레벨, Shift+우클릭 액티브 스킬(도구, 커스텀 무기는 WeaponSkills), 추가 드롭 패시브. */
final class SkillManager implements Listener {

    /** 다 자란 작물 → 다시 심을 때 하나 빼는 씨앗 */
    private static final Map<Material, Material> SEEDS = Map.of(
            Material.WHEAT, Material.WHEAT_SEEDS,
            Material.CARROTS, Material.CARROT,
            Material.POTATOES, Material.POTATO,
            Material.BEETROOTS, Material.BEETROOT_SEEDS,
            Material.NETHER_WART, Material.NETHER_WART);

    private final WoodhavenPlugin plugin;
    private final PlacedTracker placed;
    /** 스폰 보호 (꺼져 있으면 null) */
    SpawnProtection protection;
    CropManager crops;
    WeaponSkills weapons;
    private final Map<SkillType, NamespacedKey> keys = new EnumMap<>(SkillType.class);
    private final Map<UUID, Map<SkillType, Long>> readyAt = new HashMap<>();
    private final Map<UUID, Map<SkillType, Long>> activeUntil = new HashMap<>();
    /** 놓은 블록을 캔 경우: 직후 BlockDropItemEvent에서 패시브를 주지 않기 위해 잠깐 기억 */
    private final Set<Location> placedBroken = new HashSet<>();
    /** 화면 위 숙련도 경험치 막대 (도구를 쓰는 동안 보이고 3초 뒤 사라짐) */
    private final Map<UUID, BossBar> bars = new HashMap<>();
    private final Map<UUID, Long> barHideAt = new HashMap<>();
    private static final long BAR_SHOW_MS = 3000;
    /** 원목 하나를 벨 때 받는 도끼 숙련 경험치 (스킬로 한꺼번에 쓰러뜨릴 때도 원목마다 받는다) */
    private static final double AXE_LOG_XP = 3;
    private static final int FELL_RADIUS = 40; // 큰 나무도 끝까지 (이어진 같은 종류 원목만 베므로 넉넉하게)

    /** 도구별 설정 키: 자동 발동(BYTE), 특화(STRING dur/cd), 이름 색 순번(INTEGER) + 대표 칭호(STRING, 도구 이름) */
    private final Map<SkillType, NamespacedKey> autoKeys = new EnumMap<>(SkillType.class);
    private final Map<SkillType, NamespacedKey> specKeys = new EnumMap<>(SkillType.class);
    private final Map<SkillType, NamespacedKey> colorKeys = new EnumMap<>(SkillType.class);
    private final NamespacedKey titleKey;

    SkillManager(WoodhavenPlugin plugin, PlacedTracker placed) {
        this.plugin = plugin;
        this.placed = placed;
        this.titleKey = new NamespacedKey(plugin, "skill_title");
        for (SkillType t : SkillType.values()) {
            String n = t.name().toLowerCase();
            keys.put(t, new NamespacedKey(plugin, "xp_" + n));
            autoKeys.put(t, new NamespacedKey(plugin, "auto_" + n));
            specKeys.put(t, new NamespacedKey(plugin, "spec_" + n));
            colorKeys.put(t, new NamespacedKey(plugin, "color_" + n));
        }
        // 곡괭이 마스터(Lv.50): 곡괭이를 들고 있는 동안 성급함 8 (증폭값 7). 3초짜리를 1초마다 갱신해서 내려놓으면 곧 사라진다
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            for (Player q : plugin.getServer().getOnlinePlayers()) {
                if (SkillType.ofTool(q.getInventory().getItemInMainHand().getType()) == SkillType.PICKAXE
                        && level(q, SkillType.PICKAXE) >= SkillType.MAX_LEVEL) {
                    q.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.HASTE, 60, 7, true, false, true));
                }
            }
        }, 20, 20);
    }

    // ------------------------------------------------------------ 도구별 설정 (자동 발동·특화·칭호·이름 색)

    /** 자동 발동을 켜 두었는가 (기본 꺼짐). 실제로 발동하려면 Lv.30 이상이어야 한다 */
    boolean autoEnabled(Player p, SkillType t) {
        return t.autoCapable() && p.getPersistentDataContainer().getOrDefault(autoKeys.get(t), PersistentDataType.BYTE, (byte) 0) == 1;
    }

    void setAuto(Player p, SkillType t, boolean on) {
        p.getPersistentDataContainer().set(autoKeys.get(t), PersistentDataType.BYTE, (byte) (on ? 1 : 0));
    }

    /** Lv.40 특화: "dur"(지속형: 지속 시간 +50%) / "cd"(신속형: 쿨타임 -30%) / "" (선택 안 함) */
    String spec(Player p, SkillType t) {
        return level(p, t) < SkillType.SPEC_LEVEL ? ""
                : p.getPersistentDataContainer().getOrDefault(specKeys.get(t), PersistentDataType.STRING, "");
    }

    void setSpec(Player p, SkillType t, String spec) {
        p.getPersistentDataContainer().set(specKeys.get(t), PersistentDataType.STRING, spec);
    }

    long cooldownOf(Player p, SkillType t, int lv) {
        long ms = t.cooldownMs(lv);
        return "cd".equals(spec(p, t)) ? Math.round(ms * 0.7) : ms;
    }

    int durationOf(Player p, SkillType t, int lv) {
        int sec = t.durationSec(lv);
        return "dur".equals(spec(p, t)) ? (int) Math.round(sec * 1.5) : sec;
    }

    /** 대표 칭호로 달고 있는 도구 이름 (없으면 null). 그 도구가 Lv.50 이어야 보인다 */
    SkillType titleTool(Player p) {
        String n = p.getPersistentDataContainer().get(titleKey, PersistentDataType.STRING);
        if (n == null) return null;
        try {
            SkillType t = SkillType.valueOf(n);
            return t.life() && level(p, t) >= SkillType.COSMETIC_LEVEL ? t : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    void setTitleTool(Player p, SkillType t) {
        if (t == null) p.getPersistentDataContainer().remove(titleKey);
        else p.getPersistentDataContainer().set(titleKey, PersistentDataType.STRING, t.name());
        applyTitle(p);
    }

    /** 대표 칭호를 접속자 목록(Tab)의 이름 뒤에 붙인다 */
    void applyTitle(Player p) {
        SkillType t = titleTool(p);
        p.playerListName(t == null ? null : Component.text(p.getName() + " ")
                .append(Component.text("[" + t.tool + " 달인]", NamedTextColor.GOLD)));
    }

    private static final NamedTextColor[] NAME_COLORS = {NamedTextColor.GOLD, NamedTextColor.AQUA, NamedTextColor.GREEN,
            NamedTextColor.LIGHT_PURPLE, NamedTextColor.RED, NamedTextColor.WHITE};

    /** Lv.50 꾸미기: 손에 든 그 도구의 이름 색을 다음 색으로 바꾼다 (기본 이름은 그대로, 색만 입힌다). 성공하면 색 이름을 돌려준다 */
    String cycleToolColor(Player p, SkillType t) {
        ItemStack held = p.getInventory().getItemInMainHand();
        if (SkillType.ofTool(held.getType()) != t) return null;
        // 커스텀 무기(대도끼·망치 등)와, 모루로 이름을 붙인 도구는 건드리지 않는다. 우리가 입힌 색(기본 이름)만 바꾼다
        if (CustomItems.idOf(held) != null) return "!우드헤이븐 전용 무기에는 쓸 수 없어요";
        var current = held.getItemMeta().displayName();
        if (current != null && !(current instanceof net.kyori.adventure.text.TranslatableComponent tc
                && tc.key().equals(held.getType().translationKey()))) {
            return "!이름이 따로 붙은 도구에는 쓸 수 없어요";
        }
        int next = (p.getPersistentDataContainer().getOrDefault(colorKeys.get(t), PersistentDataType.INTEGER, -1) + 1) % NAME_COLORS.length;
        p.getPersistentDataContainer().set(colorKeys.get(t), PersistentDataType.INTEGER, next);
        var meta = held.getItemMeta();
        meta.displayName(Component.translatable(held.getType().translationKey(), NAME_COLORS[next])
                .decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
        held.setItemMeta(meta);
        return COLOR_NAMES[next];
    }

    private static final String[] COLOR_NAMES = {"금색", "하늘색", "초록색", "보라색", "빨간색", "흰색"};

    // ------------------------------------------------------------ 분류

    static boolean isOre(Material m) {
        return m.name().endsWith("_ORE") || m == Material.ANCIENT_DEBRIS;
    }

    private static String oreFamily(Material m) {
        return m.name().replace("DEEPSLATE_", "");
    }

    /** 광석 희귀도에 비례한 경험치 */
    private static double oreXp(Material m) {
        return switch (oreFamily(m)) {
            case "COAL_ORE", "COPPER_ORE" -> 2;
            case "REDSTONE_ORE" -> 3;
            case "IRON_ORE" -> 4;
            case "LAPIS_ORE" -> 5;
            case "GOLD_ORE" -> 6;
            case "DIAMOND_ORE" -> 15;
            case "EMERALD_ORE" -> 20;
            case "ANCIENT_DEBRIS" -> 25;
            default -> 1.5; // 네더 석영, 네더 금
        };
    }

    /** 작물 한 칸 수확 경험치: 한 번에 여러 개 나오는 작물은 낮게, 하나만 나오는 작물은 높게 */
    private static double cropXp(Material m) {
        return switch (m) {
            case WHEAT, BEETROOTS -> 2;      // 밀 1개, 비트 1개
            case PUMPKIN -> 3;               // 호박 1개
            case MELON -> 1.5;               // 수박 조각 3~7개
            default -> 1;                    // 당근·감자 2~5개, 네더 사마귀 2~4개
        };
    }

    /** 낚시 경험치: 나올 확률이 낮을수록 높게 (바닐라 확률 기준) */
    private static double fishXp(ItemStack caught) {
        return switch (caught.getType()) {
            case COD -> 4;                   // 약 51%
            case SALMON -> 6;                // 약 21%
            case PUFFERFISH -> 8;            // 약 11%
            case TROPICAL_FISH -> 20;        // 약 2%
            case ENCHANTED_BOOK, NAME_TAG, NAUTILUS_SHELL, SADDLE -> 15; // 보물, 약 5%
            case BOW, FISHING_ROD -> caught.getEnchantments().isEmpty() ? 3 : 15;
            default -> 3;                    // 잡동사니, 약 10%
        };
    }

    /** 나무 종류: SPRUCE_LOG, STRIPPED_SPRUCE_WOOD → SPRUCE */
    private static String species(Material m) {
        return m.name().replace("STRIPPED_", "").replace("_LOG", "").replace("_WOOD", "")
                .replace("_STEM", "").replace("_HYPHAE", ""); // 네더 진홍·뒤틀린 줄기

    }

    private static boolean matureCrop(Block b) {
        return SEEDS.containsKey(b.getType()) && b.getBlockData() instanceof Ageable a && a.getAge() == a.getMaximumAge();
    }

    // ------------------------------------------------------------ 경험치 / 레벨

    double xp(Player p, SkillType t) {
        return p.getPersistentDataContainer().getOrDefault(keys.get(t), PersistentDataType.DOUBLE, 0.0);
    }

    int level(Player p, SkillType t) {
        return SkillType.levelOf(xp(p, t));
    }

    /** 관리자 테스트용: 그 레벨의 시작 경험치로 맞춘다 */
    void setLevel(Player p, SkillType t, int level) {
        double xp = 0;
        for (int l = 1; l < level; l++) xp += SkillType.need(l);
        p.getPersistentDataContainer().set(keys.get(t), PersistentDataType.DOUBLE, xp);
    }

    void addXp(Player p, SkillType t, double amount) {
        if (amount <= 0) return;
        PersistentDataContainer pdc = p.getPersistentDataContainer();
        double before = xp(p, t);
        double after = before + amount;
        pdc.set(keys.get(t), PersistentDataType.DOUBLE, after);
        int lv0 = SkillType.levelOf(before), lv1 = SkillType.levelOf(after);
        if (lv1 > lv0) {
            boolean max = SkillType.maxed(lv1);
            p.showTitle(Title.title(Component.text(t.tool + (max ? " 숙련 만렙!" : " 숙련 Lv." + lv1), NamedTextColor.GOLD),
                    Component.text(max ? "만렙 특전: " + t.mastery : t.skill + ": " + t.describe(lv1),
                            NamedTextColor.YELLOW),
                    Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(3), Duration.ofMillis(700))));
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.2f);
            p.sendMessage(Component.text("[숙련도] " + t.tool + " Lv." + lv1 + " 달성! " + t.skill + " → "
                    + t.describe(lv1), NamedTextColor.GOLD));
            // 생활 도구: Lv.10/20/30/40/50 에 새로 열린 기능을 알려 준다 (/숙련도 에서 설정)
            if (t.life()) {
                for (int m = 10; m <= 50; m += 10) {
                    if (lv0 < m && lv1 >= m) {
                        p.sendMessage(Component.text("[숙련도] 새 기능: " + t.perks()[m / 10] + "  (/숙련도 에서 설정)", NamedTextColor.AQUA));
                    }
                }
            }
        }
        showBar(p, t, after, amount);
    }

    private static final Map<SkillType, BossBar.Color> BAR_COLOR = Map.of(
            SkillType.AXE, BossBar.Color.GREEN, SkillType.PICKAXE, BossBar.Color.BLUE,
            SkillType.HOE, BossBar.Color.YELLOW, SkillType.SHOVEL, BossBar.Color.WHITE,
            SkillType.FISHING, BossBar.Color.PURPLE, SkillType.COMBAT, BossBar.Color.RED,
            SkillType.HUNTING, BossBar.Color.PINK);

    private static String num(double v) {
        return v == Math.floor(v) ? String.valueOf((long) v) : String.format("%.1f", v);
    }

    private void showBar(Player p, SkillType t, double xp, double gained) {
        int lv = SkillType.levelOf(xp);
        boolean max = lv >= SkillType.MAX_LEVEL;
        float progress = max ? 1f : (float) Math.min(1.0, SkillType.progress(xp) / SkillType.need(lv));
        Component title = Component.text(t.tool + " 숙련 Lv." + lv + "   ", NamedTextColor.WHITE)
                .append(Component.text(max ? "MAX" : (int) SkillType.progress(xp) + " / " + (int) SkillType.need(lv),
                        NamedTextColor.YELLOW))
                .append(Component.text("   +" + num(gained), NamedTextColor.GREEN));
        UUID id = p.getUniqueId();
        BossBar bar = bars.get(id);
        if (bar == null) {
            bar = BossBar.bossBar(title, progress, BAR_COLOR.get(t), BossBar.Overlay.NOTCHED_10);
            bars.put(id, bar);
        } else {
            bar.name(title).progress(progress).color(BAR_COLOR.get(t));
        }
        p.showBossBar(bar);
        long hideAt = System.currentTimeMillis() + BAR_SHOW_MS;
        barHideAt.put(id, hideAt);
        BossBar shown = bar;
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (barHideAt.getOrDefault(id, 0L) <= System.currentTimeMillis()) {
                p.hideBossBar(shown);
            }
        }, BAR_SHOW_MS / 50 + 2);
    }

    // ------------------------------------------------------------ 액티브 스킬

    private boolean active(Player p, SkillType t) {
        // 블록을 캐는 스킬(도끼·곡괭이·삽)은 웅크리면 자동이든 수동이든 한 칸만 캔다 (건축할 때 편하게)
        if (p.isSneaking() && (t == SkillType.AXE || t == SkillType.PICKAXE || t == SkillType.SHOVEL)) return false;
        if (autoOn(p, t)) return true;
        Long until = activeUntil.getOrDefault(p.getUniqueId(), Map.of()).get(t);
        return until != null && until > System.currentTimeMillis();
    }

    /**
     * 자동 발동: Lv.30 이상이고 /숙련도 에서 켜 둔 도구는 Shift+우클릭 없이 항상 발동한다 (기본은 꺼짐).
     * 블록을 캐는 스킬은 웅크리면 한 칸만 캔다. 추가로 캐는 블록은 내구도를 쓰지 않는다.
     */
    private boolean autoOn(Player p, SkillType t) {
        return t.autoCapable() && level(p, t) >= SkillType.AUTO_LEVEL && autoEnabled(p, t)
                && (t == SkillType.FISHING || !p.isSneaking());
    }

    /** 괭이 스킬이 켜진 동안 1초마다 주변을 수확하는 플레이어 (중복 타이머 방지) */
    private final Set<UUID> harvesting = new HashSet<>();

    private void startHarvesting(Player p) {
        UUID id = p.getUniqueId();
        if (!harvesting.add(id)) return; // 이미 도는 중이면 지속 시간만 늘어난다
        plugin.getServer().getScheduler().runTaskTimer(plugin, task -> {
            // 재접속하면 Player 객체가 바뀌므로 매번 UUID로 다시 찾는다
            Player cur = plugin.getServer().getPlayer(id);
            if (cur == null || !active(cur, SkillType.HOE)) {
                harvesting.remove(id);
                task.cancel();
                return;
            }
            if (SkillType.ofTool(cur.getInventory().getItemInMainHand().getType()) == SkillType.HOE) {
                harvest(cur, level(cur, SkillType.HOE));
            }
        }, 20, 20);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || !event.getPlayer().isSneaking()) return;
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player p = event.getPlayer();
        ItemStack held = p.getInventory().getItemInMainHand();
        String weapon = CustomItems.idOf(held);
        if (weapons != null && WeaponSkills.has(weapon)) { // 대도끼·망치도 도끼 스킬이 아니라 무기 스킬
            event.setCancelled(true);
            weapons.cast(p, weapon);
            return;
        }
        SkillType t = SkillType.ofTool(held.getType());
        if (t == null) return;
        event.setCancelled(true); // 껍질 벗기기, 밭 갈기, 길 만들기, 낚싯대 던지기 대신 스킬
        long now = System.currentTimeMillis();
        Map<SkillType, Long> ready = readyAt.computeIfAbsent(p.getUniqueId(), k -> new EnumMap<>(SkillType.class));
        long left = ready.getOrDefault(t, 0L) - now;
        if (left > 0) {
            p.sendActionBar(Component.text(t.skill + " 쿨타임 " + (left / 1000 + 1) + "초", NamedTextColor.RED));
            return;
        }
        int lv = level(p, t);
        ready.put(t, now + cooldownOf(p, t, lv));
        int sec = durationOf(p, t, lv);
        Map<SkillType, Long> act = activeUntil.computeIfAbsent(p.getUniqueId(), k -> new EnumMap<>(SkillType.class));
        String msg;
        switch (t) {
            case AXE -> {
                act.put(t, now + sec * 1000L);
                msg = sec + "초 동안 베는 나무가 한 그루씩 끝까지 통째로 쓰러집니다";
            }
            case PICKAXE -> {
                act.put(t, now + sec * 1000L);
                msg = sec + "초 동안 광맥을 통째로 캐고 광석이 항상 하나 더 나옵니다 (광맥당 최대 "
                        + t.maxBlocks(lv) + "블록)";
            }
            case HOE -> {
                act.put(t, now + sec * 1000L);
                int side = t.radius(lv) * 2 + 1;
                msg = sec + "초 동안 괭이를 들고 다니면 주변 " + side + "x" + side
                        + " 작물을 자동으로 수확하고 다시 심습니다 (지금 " + harvest(p, lv) + "개)";
                startHarvesting(p);
            }
            case SHOVEL, FISHING -> {
                act.put(t, now + sec * 1000L);
                int side = SkillType.digRadius(lv) * 2 + 1;
                msg = sec + "초 동안 " + (t == SkillType.SHOVEL ? "수평 " + side + "x" + side + "으로 팝니다"
                        : "입질이 빨라지고 자주 두 마리를 낚습니다");
            }
            default -> msg = "";
        }
        p.playSound(p.getLocation(), Sound.BLOCK_ENCHANTMENT_TABLE_USE, 0.8f, 1.4f);
        p.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, p.getLocation().add(0, 1, 0), 15, 0.5, 0.5, 0.5);
        p.sendActionBar(Component.text(t.skill + "! " + msg, NamedTextColor.GREEN));
        if (sec > 0 && !msg.isEmpty()) notifyActive(p, t.tool + " · " + t.skill, sec, () -> act.getOrDefault(t, 0L), () -> ready.getOrDefault(t, 0L));
    }

    /**
     * 지속형 액티브 스킬: 쓰면 핫바 위(액션바)로 알리고, 지속 시간이 끝나면 끝났다고(다시 쓸 수 있기까지 남은 시간과 함께) 알린다.
     * 지속 중에 다시 써서 시간이 늘어났으면 마지막 타이머가 한 번만 알린다. until/readyAt 은 밀리초 시각.
     */
    void notifyActive(Player p, String name, int sec, java.util.function.LongSupplier until, java.util.function.LongSupplier readyAt) {
        p.sendActionBar(Component.text("[스킬] ", NamedTextColor.GOLD)
                .append(Component.text(name + " 발동! " + sec + "초 동안 지속됩니다", NamedTextColor.GREEN)));
        UUID id = p.getUniqueId();
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            Player cur = plugin.getServer().getPlayer(id);
            if (cur == null || !cur.isOnline()) return;
            long now = System.currentTimeMillis();
            if (until.getAsLong() > now + 300) return;
            long cd = readyAt.getAsLong() - now;
            cur.sendActionBar(Component.text("[스킬] ", NamedTextColor.GOLD)
                    .append(Component.text(name + " 지속 시간이 끝났습니다", NamedTextColor.YELLOW))
                    .append(Component.text(cd > 0 ? " (다시 쓰기까지 " + (cd / 1000 + 1) + "초)" : " (다시 쓸 수 있어요)", NamedTextColor.GRAY)));
            cur.playSound(cur.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 0.6f, 0.7f);
        }, sec * 20L + 2);
    }

    /**
     * start와 이어진 블록을 26방향으로 찾는다 (start 제외, 놓은 블록 제외).
     * safeTree 가 true(나무 베기)면, 이어진 원목 중에 플레이어가 놓은 원목(건축물)이 하나라도 닿아 있을 때는
     * 나무인지 불확실하므로 아무것도 베지 않는다. 잎이 있다는 것만으로는 안전을 보장하지 않는다.
     */
    private List<Block> connected(Block start, java.util.function.Predicate<Block> match, int max, boolean safeTree) {
        List<Block> found = new ArrayList<>();
        Set<Block> seen = new HashSet<>();
        ArrayDeque<Block> queue = new ArrayDeque<>();
        queue.add(start);
        seen.add(start);
        while (!queue.isEmpty() && found.size() < max) {
            Block b = queue.poll();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        Block n = b.getRelative(dx, dy, dz);
                        // 같은 종류 원목이 이어져 있는데 그중 하나가 플레이어가 놓은 것이면 건축물일 수 있다 (다른 종류는 베지 않으니 상관없다)
                        if (safeTree && match.test(n) && placed.isPlaced(n)) return List.of();
                        if (seen.add(n) && match.test(n) && !placed.isPlaced(n)) {
                            found.add(n);
                            queue.add(n);
                            if (found.size() >= max) return found;
                        }
                    }
                }
            }
        }
        return found;
    }

    private int harvest(Player p, int lv) {
        // Lv.20 편의: 스킬로 수확한 작물은 바로 인벤토리로
        boolean pickup = lv >= SkillType.CONVENIENCE_LEVEL;
        if (pickup) BreakGuard.PICKUP.add(p.getUniqueId());
        try {
            return harvestNow(p, lv);
        } finally {
            if (pickup) BreakGuard.PICKUP.remove(p.getUniqueId());
        }
    }

    private int harvestNow(Player p, int lv) {
        int r = SkillType.HOE.radius(lv), count = 0;
        double gained = 0;
        ItemStack tool = p.getInventory().getItemInMainHand();
        Block center = p.getLocation().getBlock();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                for (int dy = -1; dy <= 1; dy++) {
                    Block b = center.getRelative(dx, dy, dz);
                    if (!matureCrop(b) || (protection != null && !protection.mayModify(p, b))) continue;
                    Material seed = SEEDS.get(b.getType());
                    gained += cropXp(b.getType());
                    List<ItemStack> drops = new ArrayList<>(b.getDrops(tool, p));
                    ItemStack produce = drops.stream().filter(d -> d.getType() != seed).findFirst().map(ItemStack::clone).orElse(null);
                    for (ItemStack d : drops) { // 다시 심는 데 씨앗 하나 사용
                        if (d.getType() == seed && d.getAmount() > 0) {
                            d.setAmount(d.getAmount() - 1);
                            break;
                        }
                    }
                    Ageable a = (Ageable) b.getBlockData();
                    a.setAge(0);
                    b.setBlockData(a);
                    Location at = b.getLocation().add(0.5, 0.3, 0.5);
                    // 일반 수확과 같은 보너스: 풍요 인챈트, 램프 옵션(작물·씨앗·뼛가루). 드롭은 자석이 있으면 바로 인벤토리로
                    int extra = EnchantEffects.bountifulExtra(tool);
                    if (extra > 0 && produce != null) {
                        ItemStack more = produce.clone();
                        more.setAmount(extra);
                        drops.add(more);
                    }
                    if (crops != null && crops.lamps != null) crops.lamps.cropBonus(p, at, produce, new ItemStack(seed));
                    drops.stream().filter(d -> d.getAmount() > 0).forEach(d -> EnchantEffects.give(p, at, d));
                    b.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, at, 3, 0.2, 0.2, 0.2);
                    count++;
                }
            }
        }
        if (crops != null) {
            gained += crops.harvestArea(p, center, r); // 특산 작물도 같은 반경에서 수확·재파종
        }
        addXp(p, SkillType.HOE, gained);
        return count;
    }

    // ------------------------------------------------------------ 블록 이벤트

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (PlacedTracker.tracked(event.getBlockPlaced().getType())) {
            placed.mark(event.getBlockPlaced());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        placed.move(event.getBlocks(), event.getDirection());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        placed.move(event.getBlocks(), event.getDirection());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Player p = event.getPlayer();
        Block b = event.getBlock();
        Material type = b.getType();
        boolean wasPlaced = PlacedTracker.tracked(type) && placed.unmark(b);
        if (wasPlaced) {
            placedBroken.add(b.getLocation());
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> placedBroken.remove(b.getLocation()), 2);
            return;
        }
        SkillType tool = SkillType.ofTool(p.getInventory().getItemInMainHand().getType());
        // 스킬이 부수는 추가 블록도 이 이벤트를 거치며 경험치를 받지만, 스킬을 다시 일으키지는 않는다
        boolean chain = !BreakGuard.ACTIVE.contains(p.getUniqueId());

        if (Tag.LOGS.isTagged(type) && tool == SkillType.AXE) {
            addXp(p, SkillType.AXE, AXE_LOG_XP);
            if (chain && active(p, SkillType.AXE)) {
                int alv = level(p, SkillType.AXE); // 지속 시간 동안 계속 (한 번 쓰고 끝나지 않음)
                String sp = species(type);
                int max = SkillType.AXE.maxBlocks(alv);
                later(p, () -> connected(b, x -> Tag.LOGS.isTagged(x.getType()) && species(x.getType()).equals(sp)
                        && Math.abs(x.getX() - b.getX()) <= FELL_RADIUS && Math.abs(x.getZ() - b.getZ()) <= FELL_RADIUS, max, true),
                        x -> Tag.LOGS.isTagged(x.getType()));
            }
        } else if (isOre(type) && tool == SkillType.PICKAXE) {
            addXp(p, SkillType.PICKAXE, oreXp(type));
            if (chain && active(p, SkillType.PICKAXE)) {
                int plv = level(p, SkillType.PICKAXE); // 지속 시간 동안 계속 (한 번 쓰고 끝나지 않음)
                String fam = oreFamily(type);
                int max = SkillType.PICKAXE.maxBlocks(plv);
                later(p, () -> connected(b, x -> isOre(x.getType()) && oreFamily(x.getType()).equals(fam), max, false),
                        x -> isOre(x.getType()));
            }
        } else if (tool == SkillType.PICKAXE && (Tag.BASE_STONE_OVERWORLD.isTagged(type)
                || Tag.BASE_STONE_NETHER.isTagged(type) || type == Material.END_STONE)) { // 오버월드·네더·엔드 돌
            addXp(p, SkillType.PICKAXE, 0.1);
        } else if (matureCrop(b) || type == Material.PUMPKIN || type == Material.MELON) {
            addXp(p, SkillType.HOE, cropXp(type)); // 손으로 수확해도 농사 숙련
        } else if (tool == SkillType.SHOVEL && Tag.MINEABLE_SHOVEL.isTagged(type)) {
            addXp(p, SkillType.SHOVEL, 0.5);
            if (chain && active(p, SkillType.SHOVEL)) {
                List<Block> targets = plane(p, b);
                later(p, () -> targets, x -> Tag.MINEABLE_SHOVEL.isTagged(x.getType()));
            }
        }
    }

    /**
     * 원래 블록이 실제로 부서진 다음 틱에 추가 블록들을 플레이어가 캔 것처럼 부순다
     * (Player#breakBlock: 내구도·인챈트·드롭·이벤트를 바닐라 그대로 처리). 도구가 부서지면 멈춘다.
     */
    private void later(Player p, java.util.function.Supplier<List<Block>> targets,
                       java.util.function.Predicate<Block> stillValid) {
        Material held = p.getInventory().getItemInMainHand().getType();
        SkillType st = SkillType.ofTool(held);
        // Lv.20 편의: 스킬로 캔 것은 바로 인벤토리로
        boolean pickup = st != null && level(p, st) >= SkillType.CONVENIENCE_LEVEL;
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!p.isOnline()) return;
            BreakGuard.ACTIVE.add(p.getUniqueId());
            if (pickup) BreakGuard.PICKUP.add(p.getUniqueId());
            try {
                for (Block x : targets.get()) {
                    if (p.getInventory().getItemInMainHand().getType() != held) break; // 도구가 부서졌거나 바뀜
                    if (stillValid.test(x)) p.breakBlock(x);
                }
            } finally {
                BreakGuard.ACTIVE.remove(p.getUniqueId());
                BreakGuard.PICKUP.remove(p.getUniqueId());
            }
        });
    }

    /** 삽 스킬: 바라보는 방향에 수직인 3x3 면 (만렙 5x5, 가운데 제외) */
    private List<Block> plane(Player p, Block center) {
        // 수평 한 층만 판다: 어느 쪽을 보고 있어도 캔 블록과 같은 높이의 (2r+1) x (2r+1)
        List<Block> out = new ArrayList<>();
        int r = SkillType.digRadius(level(p, SkillType.SHOVEL));
        for (int a = -r; a <= r; a++) {
            for (int c = -r; c <= r; c++) {
                if (a == 0 && c == 0) continue;
                Block n = center.getRelative(a, 0, c);
                if (Tag.MINEABLE_SHOVEL.isTagged(n.getType())) out.add(n);
            }
        }
        return out;
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(BlockDropItemEvent event) {
        Player p = event.getPlayer();
        Material type = event.getBlockState().getType();
        if (placedBroken.remove(event.getBlock().getLocation()) || event.getItems().isEmpty()) return;
        SkillType t = Tag.LOGS.isTagged(type) ? SkillType.AXE
                : isOre(type) ? SkillType.PICKAXE
                : SEEDS.containsKey(type) || type == Material.MELON ? SkillType.HOE : null;
        if (t == null) return;
        // 섬세한 손길로 광석 블록 자체가 나오면 추가 드롭 없음 (광석 블록 복제 방지)
        if (t == SkillType.PICKAXE && event.getItems().get(0).getItemStack().getType() == type) return;
        // 덜 자란 작물을 심자마자 캐서 추가 드롭을 얻는 것을 막는다
        if (SEEDS.containsKey(type) && !(event.getBlockState().getBlockData() instanceof Ageable a
                && a.getAge() == a.getMaximumAge())) return;
        // 곡괭이 스킬 지속 중에는 추가 드롭이 항상 발동
        double chance = t == SkillType.PICKAXE && active(p, t) ? 1 : t.passiveChance(level(p, t));
        if (ThreadLocalRandom.current().nextDouble() < chance) {
            Item first = event.getItems().get(0);
            ItemStack bonus = first.getItemStack().clone();
            bonus.setAmount(1);
            // 스킬 보너스도 일반 드롭과 같게: 자동 제련·자동 제재가 적용되고, 자석이 있으면 바로 인벤토리로
            EnchantEffects.give(p, first.getLocation(), EnchantEffects.convertBonus(p.getInventory().getItemInMainHand(), bonus));
            p.playSound(p.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.6f, 1.6f);
        }
    }

    // ------------------------------------------------------------ 낚시

    @EventHandler(ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        Player p = event.getPlayer();
        if (event.getState() == PlayerFishEvent.State.BITE && level(p, SkillType.FISHING) >= SkillType.CONVENIENCE_LEVEL) {
            // Lv.20 편의: 입질 알림 (찌를 안 보고 있어도 알 수 있게)
            p.sendActionBar(Component.text("입질이 왔어요!", NamedTextColor.AQUA));
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.7f, 1.6f);
        } else if (event.getState() == PlayerFishEvent.State.FISHING && active(p, SkillType.FISHING)) {
            event.getHook().setWaitTime(40, 120); // 기본 100~600틱
        } else if (event.getState() == PlayerFishEvent.State.CAUGHT_FISH && event.getCaught() instanceof Item caught) {
            ItemStack stack = caught.getItemStack();
            boolean fish = Tag.ITEMS_FISHES.isTagged(stack.getType());
            addXp(p, SkillType.FISHING, fishXp(stack));
            int flv = level(p, SkillType.FISHING);
            double passive = SkillType.FISHING.passiveChance(flv);
            // 스킬 중: 패시브 +30% (최소 50%)
            double chance = !active(p, SkillType.FISHING) ? passive : Math.max(0.5, passive + 0.3);
            if (fish && ThreadLocalRandom.current().nextDouble() < chance) {
                ItemStack extra = stack.clone();
                extra.setAmount(1);
                p.getInventory().addItem(extra).values().forEach(r -> p.getWorld().dropItemNaturally(p.getLocation(), r));
                p.sendActionBar(Component.text("한 마리 더 낚았습니다!", NamedTextColor.AQUA));
            }
        }
    }

    @EventHandler
    public void onJoin(org.bukkit.event.player.PlayerJoinEvent event) {
        applyTitle(event.getPlayer()); // 달아 둔 칭호를 접속자 목록에 다시 붙인다
        Ench.stripRetired(event.getPlayer()); // 폐지한 인챈트(자동 제재)를 가진 아이템에서 뗀다
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        activeUntil.remove(event.getPlayer().getUniqueId());
        bars.remove(event.getPlayer().getUniqueId());
        barHideAt.remove(event.getPlayer().getUniqueId());
    }

    // ------------------------------------------------------------ /숙련도

    void show(Player p) {
        p.sendMessage(Component.text("── 숙련도 ──", NamedTextColor.GOLD));
        for (SkillType t : SkillType.values()) {
            double xp = xp(p, t);
            int lv = SkillType.levelOf(xp);
            String bar;
            if (lv >= SkillType.MAX_LEVEL) {
                bar = "MAX (만렙 특전: " + t.mastery + ")";
            } else {
                int filled = (int) Math.floor(SkillType.progress(xp) / SkillType.need(lv) * 10);
                bar = "■".repeat(filled) + "□".repeat(10 - filled) + " " + (int) SkillType.progress(xp) + "/"
                        + (int) SkillType.need(lv);
            }
            p.sendMessage(Component.text(String.format("%s Lv.%d  %s", t.tool, lv, bar), NamedTextColor.YELLOW)
                    .append(Component.text("  " + t.skill + ": " + t.describe(lv), NamedTextColor.GRAY)));
        }
        p.sendMessage(Component.text("도구나 커스텀 무기를 들고 Shift+우클릭, 활·석궁·총은 Shift+좌클릭으로 스킬을 씁니다. "
                + "전투는 몬스터, 사냥은 동물 사냥과 원거리 명중으로 오릅니다.",
                NamedTextColor.DARK_GRAY));
    }
}
