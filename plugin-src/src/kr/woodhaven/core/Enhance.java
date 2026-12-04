package kr.woodhaven.core;

import java.math.BigDecimal;
import com.earth2me.essentials.api.Economy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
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

/**
 * 무기·방어구 강화 (총 +1~+10, 방어구 조각마다 +1~+10). 손에 든 총을 강화대(config boss.enhance-table 블록)에서 강화석으로 올린다.
 * 강화석 등급: +1~+3 하급, +4~+6 중급, +7~+10 상급. 단계마다 필요한 강화석 개수와 돈이 다르다(REQ). 확률은 +1~+2 100%, +3 90%, 이후 한 단계마다 10%p씩 내려가
 * +7 50%, +8 40%, +9 30%, +10 20%이고, 실패하면 단계는 그대로 두고 강화석만 사라지며, 연속 실패마다 확률이 +1%p씩 오른다
 * (성공하면 초기화). 단계별 누적 피해 증가 GUN_BONUS (+10이면 +200%).
 * 강화석은 같은 강화대에서 보스 재료로 만든다.
 */
final class Enhance implements Listener {

    static final int MAX = 60;
    /** 방어구도 +60까지, 강화 돈은 총의 절반 */
    static final int ARMOR_MAX = 60;
    /** 구간(보스): 1~10강 고목의 수호자, 11~20강 서리 거인(골렘), 21~30강 달빛 마녀, 31~40 이그니스, 41~50 나르가스, 51~60 테라크 */
    static final String[] BAND_NAME = {"고목", "서리", "마녀", "업화", "심연", "태양"};
    private static final String[] BAND_KEY = {"root", "frost", "moon", "fire", "water", "sand"};

    /** 구간 안의 단계별 곡선(구간 끝 = 1.0 이 되게 나눠 쓴다): 높은 단계일수록 한 단계가 더 크게 오른다 */
    private static final double[] SHAPE_GUN = {0, 0.08, 0.18, 0.30, 0.44, 0.60, 0.80, 1.04, 1.32, 1.64, 2.00};
    /** 총 피해 증가율: +10 = +200%, +20 = +500%, +30 = +1000% (구간 시작값 + 구간 증가량 x 곡선) */
    private static final double[] BAND_GUN_START = {0, 2.0, 5.0, 10.0, 15.0, 23.0}, BAND_GUN_GAIN = {2.0, 3.0, 5.0, 5.0, 8.0, 8.0}; // +40 = +1500%, +50 = +2300% (x24), +60 = +3100% (x32)
    private static NamespacedKey LEVEL, FAILS;

    private final WoodhavenPlugin plugin;
    private final Boss boss;

    Enhance(WoodhavenPlugin plugin, Boss boss) {
        this.plugin = plugin;
        this.boss = boss;
        LEVEL = new NamespacedKey(plugin, "enh_level");
        FAILS = new NamespacedKey(plugin, "enh_fails");
    }

    // ------------------------------------------------------------ 상태 읽기

    static int level(ItemStack it) {
        if (it == null || it.isEmpty() || !it.hasItemMeta() || LEVEL == null) return 0;
        return it.getItemMeta().getPersistentDataContainer().getOrDefault(LEVEL, PersistentDataType.INTEGER, 0);
    }

    /** 총이 쏠 때 곱하는 피해 배율 */
    static double damageMult(ItemStack it) {
        return 1 + gunBonus(level(it));
    }

    /** 목표 단계가 속한 구간 0~2 */
    static int band(int target) {
        return (Math.max(1, Math.min(MAX, target)) - 1) / 10;
    }

    /** 구간 안의 단계 1~10 */
    static int local(int target) {
        return (Math.max(1, Math.min(MAX, target)) - 1) % 10 + 1;
    }

    static double gunBonus(int lv) {
        lv = Math.max(0, Math.min(MAX, lv));
        if (lv == 0) return 0;
        int b = band(lv);
        return BAND_GUN_START[b] + BAND_GUN_GAIN[b] * SHAPE_GUN[local(lv)] / SHAPE_GUN[10];
    }

    private static int fails(ItemStack it) {
        return it.getItemMeta().getPersistentDataContainer().getOrDefault(FAILS, PersistentDataType.INTEGER, 0);
    }

    /** 비율을 % 숫자로 (0.0075 → 0.75, 0.03 → 3) */
    static String pct(double v) {
        return new java.math.BigDecimal(v * 100).setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    /** 구간 안 단계(1~10)마다 드는 것: {강화석 등급, 강화석 개수, 돈}. 돈은 구간마다 BAND_MONEY 배. 강화를 한 번 누를 때마다(성공·실패 상관없이) 낸다 */
    private static final int[][] REQ = {
            {1, 1, 600}, {1, 1, 900}, {1, 2, 1500},          // 구간 1~3단계  하급
            {2, 1, 2400}, {2, 1, 3600}, {2, 2, 5400},        // 4~6단계  중급
            {3, 1, 9000}, {3, 1, 13200}, {3, 2, 21000}, {3, 2, 33000}, // 7~10단계  상급
    };
    private static final long[] BAND_MONEY = {2, 3, 4, 5, 6, 7}; // 고목 x2, 서리 x3(고목의 1.5배), 마녀 x4(고목의 2배), ... 태양 x7

    static int stoneTier(int target) {
        return REQ[local(target) - 1][0];
    }

    static int stoneCount(int target) {
        return REQ[local(target) - 1][1];
    }

    static long enhanceMoney(int target) {
        return REQ[local(target) - 1][2] * BAND_MONEY[band(target)];
    }

    /** 강화석 아이템 id: 고목 1~3, 서리 4~6, 달빛 7~9 */
    static String stoneId(int band, int tier) {
        return "enhance_stone_" + (band * 3 + tier);
    }

    /** 고목 구간 강화석 (하위 호환) */
    static String stoneId(int tier) {
        return stoneId(0, tier);
    }

    /** 이 목표 단계에 쓰는 강화석 id / 이름 */
    static String stoneIdFor(int target) {
        return stoneId(band(target), stoneTier(target));
    }

    static String stoneName(int target) {
        return BAND_NAME[band(target)] + " " + TIER_NAME[stoneTier(target) - 1];
    }

    /** 연속 실패 한 번마다 오르는 성공 확률 (성공하면 초기화) */
    static final double PITY = 0.01;

    static double baseChance(int target) {
        int l = local(target);
        return l <= 2 ? 1.0 : Math.max(0.2, 1.2 - 0.1 * l);
    }

    static double chance(ItemStack it, int target) {
        return Math.min(1.0, baseChance(target) + PITY * fails(it));
    }

    static boolean enhanceable(ItemStack it) {
        String id = CustomItems.idOf(it);
        return id != null && !"hunter_gun".equals(id) && (Guns.GUNS.containsKey(id) || CustomItems.WEAPONS.containsKey(id)); // 사냥꾼의 총은 수렵 강화대에서
    }

    /** 다른 강화 방식(수렵 강화대)이 단계를 적는다: 총 피해 배율은 damageMult 가 이 값으로 계산한다 */
    static void writeLevel(org.bukkit.inventory.meta.ItemMeta meta, int lv) {
        meta.getPersistentDataContainer().set(LEVEL, PersistentDataType.INTEGER, lv);
    }

    // ------------------------------------------------------------ 강화석 만들기 (구간마다 그 보스의 재료)

    private static int countMat(Player p, org.bukkit.Material m) {
        int n = 0;
        for (ItemStack it : p.getInventory().getStorageContents()) {
            if (it != null && !it.isEmpty() && !it.hasItemMeta() && it.getType() == m) n += it.getAmount();
        }
        return n;
    }

    private static void takeMat(Player p, org.bukkit.Material m, int n) {
        var inv = p.getInventory();
        for (int i = 0; i < inv.getStorageContents().length && n > 0; i++) {
            ItemStack it = inv.getItem(i);
            if (it == null || it.isEmpty() || it.hasItemMeta() || it.getType() != m) continue;
            int take = Math.min(n, it.getAmount());
            if (take == it.getAmount()) inv.setItem(i, null);
            else it.setAmount(it.getAmount() - take);
            n -= take;
        }
    }

    /** 강화석 만드는 돈 [구간][등급] */
    private static final long[][] STONE_MONEY = {{3600, 9600, 20000}, {5400, 14400, 30000}, {7200, 19200, 40000}, {9000, 24000, 50000}, {10800, 28800, 60000},
            {12600, 33600, 70000}}; // 하급·중급: 서리 = 고목의 1.5배, 마녀 = 2배. 상급(유물 1개 = 강화석 3개): 고목 2만 · 서리 3만 · 마녀 4만 · 불 5만
    /** 상급 강화석은 유물 1개로 이만큼 한꺼번에 만든다 (위 돈은 이 묶음 값) */
    static final int RELIC_BATCH = 3;

    private String essenceId(int band) {
        return "essence_" + BAND_KEY[band];
    }

    private String shardId(int band) {
        return "shard_" + BAND_KEY[band];
    }

    private String relicId(int band) {
        return "relic_" + BAND_KEY[band];
    }

    /** 강화석 레시피 문구: 하급 = 그 보스의 열쇠 조각 1, 중급 = 그 보스의 정수 1, 상급 = 그 보스의 유물 1 (3개 한꺼번에) */
    private List<String> stoneRecipeLines(Player p, int band, int tier) {
        List<String> out = new ArrayList<>();
        long money = STONE_MONEY[band][tier - 1];
        if (tier == 1) {
            int have = boss.progress.countCustom(p, shardId(band));
            out.add((have >= 1 ? "+" : "-") + BAND_NAME[band] + "의 열쇠 조각  " + have + " / 1");
        } else if (tier == 2) {
            int have = boss.progress.countCustom(p, essenceId(band));
            out.add((have >= 1 ? "+" : "-") + BAND_NAME[band] + "의 정수  " + have + " / 1");
        } else {
            int hr = boss.progress.countCustom(p, relicId(band));
            out.add((hr >= 1 ? "+" : "-") + BAND_NAME[band] + "의 유물  " + hr + " / 1  (강화석 " + RELIC_BATCH + "개)");
        }
        out.add((boss.balanceOf(p).compareTo(BigDecimal.valueOf(money)) >= 0 ? "+" : "-") + "돈  " + Boss.num(money) + "원");
        return out;
    }

    boolean craftStone(Player p, int band, int tier) {
        boolean ok;
        if (tier == 1) {
            ok = boss.progress.countCustom(p, shardId(band)) >= 1;
        } else if (tier == 2) {
            ok = boss.progress.countCustom(p, essenceId(band)) >= 1;
        } else {
            ok = boss.progress.countCustom(p, relicId(band)) >= 1;
        }
        long money = STONE_MONEY[band][tier - 1];
        if (!ok || boss.balanceOf(p).compareTo(BigDecimal.valueOf(money)) < 0) {
            Boss.msg(p, "강화석 재료나 돈이 모자라요", NamedTextColor.RED);
            return false;
        }
        try {
            Economy.subtract(p.getUniqueId(), BigDecimal.valueOf(money));
        } catch (Exception e) {
            Boss.msg(p, "돈을 내지 못했어요", NamedTextColor.RED);
            return false;
        }
        if (tier == 1) {
            boss.progress.takeCustom(p, shardId(band), 1);
        } else if (tier == 2) {
            boss.progress.takeCustom(p, essenceId(band), 1);
        } else {
            boss.progress.takeCustom(p, relicId(band), 1);
        }
        int made = tier == 3 ? RELIC_BATCH : 1;
        boss.progress.giveCustom(p, stoneId(band, tier), made);
        Boss.msg(p, "강화석 [" + BAND_NAME[band] + " " + TIER_NAME[tier - 1] + "] " + made + "개를 만들었어요", NamedTextColor.GREEN);
        p.playSound(p.getLocation(), Sound.BLOCK_ANVIL_USE, 0.8f, 1.3f);
        return true;
    }

    /** 한 구간 강화석(하·중·상) 보유 총개수 */
    private int bandStones(Player p, int band) {
        int n = 0;
        for (int t = 1; t <= 3; t++) n += boss.progress.countCustom(p, stoneId(band, t));
        return n;
    }

    // ------------------------------------------------------------ 강화

    /** 방어구 한 조각이 단계마다 줄여 주는 받는 피해 (누적 곡선 ARMOR_BONUS, 4조각 +10이면 64%) */
    private static final double[] SHAPE_ARMOR = {0, 0.007, 0.016, 0.027, 0.040, 0.055, 0.072, 0.091, 0.112, 0.135, 0.160};
    /** 조각당 받는 피해 감소: +10 = 16%, +20 = 18.5%, +30 = 21%, +40 = 22.5% (4조각이면 64% / 74% / 84% / 90%: 뒤로 갈수록 완만) */
    private static final double[] BAND_ARM_START = {0, 0.16, 0.185, 0.21, 0.225, 0.235}, BAND_ARM_GAIN = {0.16, 0.025, 0.025, 0.015, 0.01, 0.005}; // +50 = 23.5% (4조각 94%), +60 = 24% (4조각 96%)

    /** 방어구 한 조각이 단계별로 줄여 주는 받는 피해 (누적) */
    static double armorBonus(int lv) {
        lv = Math.max(0, Math.min(MAX, lv));
        if (lv == 0) return 0;
        int b = band(lv);
        return BAND_ARM_START[b] + BAND_ARM_GAIN[b] * SHAPE_ARMOR[local(lv)] / SHAPE_ARMOR[10];
    }
    private static final String[] ARMOR_SLOT = {"투구", "흉갑", "레깅스", "부츠"};

    static boolean isArmor(ItemStack it) {
        if (it == null || it.isEmpty()) return false;
        String n = it.getType().name();
        return n.endsWith("_HELMET") || n.endsWith("_CHESTPLATE") || n.endsWith("_LEGGINGS") || n.endsWith("_BOOTS");
    }

    private static ItemStack worn(Player p, int k) {
        var inv = p.getInventory();
        return k == 0 ? inv.getHelmet() : k == 1 ? inv.getChestplate() : k == 2 ? inv.getLeggings() : inv.getBoots();
    }

    /** 입고 있는 방어구 강화 단계로 줄어드는 받는 피해 비율 */
    static double armorReduction(Player p) {
        double sum = 0;
        for (ItemStack it : new ItemStack[]{p.getInventory().getHelmet(), p.getInventory().getChestplate(),
                p.getInventory().getLeggings(), p.getInventory().getBoots()}) {
            if (isArmor(it)) sum += armorBonus(level(it));
        }
        return sum;
    }

    /** 강화한 근접 무기는 어디서든 강화 배율만큼 더 아프다 (총은 쏠 때 Guns 가 직접 곱한다) */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMeleeHit(org.bukkit.event.entity.EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player pl)) return;
        ItemStack hand = pl.getInventory().getItemInMainHand();
        String id = CustomItems.idOf(hand);
        if (id == null || !CustomItems.WEAPONS.containsKey(id) || level(hand) <= 0) return;
        e.setDamage(e.getDamage() * damageMult(hand));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onArmorHurt(org.bukkit.event.entity.EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        switch (e.getCause()) {
            case VOID, SUICIDE, KILL, STARVATION -> { return; }
            default -> { }
        }
        double red = armorReduction(p);
        if (red > 0) e.setDamage(e.getDamage() * (1 - red));
    }

    void enhanceHeld(Player p) {
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (!enhanceable(hand)) {
            Boss.msg(p, "강화할 장비를 손에 들고 눌러 주세요", NamedTextColor.RED);
            return;
        }
        enhanceItem(p, hand, false);
    }

    /** 입고 있는 방어구 한 조각(k: 0 투구 1 흉갑 2 레깅스 3 부츠) 강화 */
    void enhanceWorn(Player p, int k) {
        ItemStack it = worn(p, k);
        if (!isArmor(it)) {
            Boss.msg(p, ARMOR_SLOT[k] + "을(를) 입고 눌러 주세요", NamedTextColor.RED);
            return;
        }
        enhanceItem(p, it, true);
    }

    /** 강화 한 번: 그 단계의 강화석과 돈을 내고 확률로 한 단계 올린다. 총이면 이름 뒤에 +N, 방어구면 설명에 +N(받는 피해 감소)을 적는다 */
    /** 관리자 시험용: 손에 든 무기·총(또는 입고 있는 방어구 전부)의 강화 단계를 바로 정한다 (재료·돈·확률 없이) */
    int adminSet(Player p, int level, boolean armorPieces) {
        int n = 0;
        if (armorPieces) {
            for (int k = 0; k < 4; k++) {
                ItemStack it = worn(p, k);
                if (isArmor(it)) {
                    applyLevel(it, Math.min(level, ARMOR_MAX), true);
                    n++;
                }
            }
        } else {
            ItemStack hand = p.getInventory().getItemInMainHand();
            if (enhanceable(hand)) {
                applyLevel(hand, Math.min(level, MAX), false);
                n++;
            }
        }
        return n;
    }

    private void applyLevel(ItemStack it, int target, boolean armor) {
        ItemMeta meta = it.getItemMeta();
        var pdc = meta.getPersistentDataContainer();
        pdc.set(LEVEL, PersistentDataType.INTEGER, target);
        pdc.set(FAILS, PersistentDataType.INTEGER, 0);
        if (!armor) {
            String base = CustomItems.DEFS.get(CustomItems.idOf(it)).name();
            meta.displayName(target > 0 ? Component.text(base + " +" + target, NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false)
                    : Component.text(base, NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false));
        }
        List<Component> lore = meta.lore() == null ? new ArrayList<>() : new ArrayList<>(meta.lore());
        lore.removeIf(c -> net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(c).startsWith("강화 +"));
        if (target > 0) {
            lore.add(Component.text(armor
                    ? "강화 +" + target + "  (받는 피해 -" + pct(armorBonus(target)) + "%)"
                    : "강화 +" + target + "  (피해 +" + Math.round(gunBonus(target) * 100) + "%)", NamedTextColor.GOLD)
                    .decoration(TextDecoration.ITALIC, false));
        }
        meta.lore(lore);
        it.setItemMeta(meta);
    }

    private void enhanceItem(Player p, ItemStack hand, boolean armor) {
        int cur = level(hand);
        int cap = armor ? ARMOR_MAX : MAX;
        if (cur >= cap) {
            Boss.msg(p, "이미 최대 강화(+" + cap + ")예요", NamedTextColor.YELLOW);
            return;
        }
        int target = cur + 1, tier = stoneTier(target), need = stoneCount(target);
        long fee = armor ? enhanceMoney(target) / 2 : enhanceMoney(target);
        if (boss.progress.countCustom(p, stoneIdFor(target)) < need) {
            Boss.msg(p, "강화석 [" + stoneName(target) + "] " + need + "개가 필요해요", NamedTextColor.RED);
            return;
        }
        if (boss.balanceOf(p).compareTo(BigDecimal.valueOf(fee)) < 0) {
            Boss.msg(p, "강화 비용 " + Boss.num(fee) + "원이 모자라요", NamedTextColor.RED);
            return;
        }
        try {
            Economy.subtract(p.getUniqueId(), BigDecimal.valueOf(fee));
        } catch (Exception e) {
            Boss.msg(p, "돈을 내지 못했어요", NamedTextColor.RED);
            return;
        }
        if (boss.progress.takeCustom(p, stoneIdFor(target), need) == null) { // 위에서 확인했으니 일어나지 않지만, 그래도 돈은 돌려준다
            try {
                Economy.add(p.getUniqueId(), BigDecimal.valueOf(fee));
            } catch (Exception ignored) {
            }
            Boss.msg(p, "강화석이 모자라요", NamedTextColor.RED);
            return;
        }
        double ch = chance(hand, target);
        boolean success = ThreadLocalRandom.current().nextDouble() < ch;
        ItemMeta meta = hand.getItemMeta();
        var pdc = meta.getPersistentDataContainer();
        World w = p.getWorld();
        if (success) {
            pdc.set(LEVEL, PersistentDataType.INTEGER, target);
            pdc.set(FAILS, PersistentDataType.INTEGER, 0);
            if (!armor) {
                String base = CustomItems.DEFS.get(CustomItems.idOf(hand)).name();
                meta.displayName(Component.text(base + " +" + target, NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false));
            }
            List<Component> lore = meta.lore() == null ? new ArrayList<>() : new ArrayList<>(meta.lore());
            lore.removeIf(c -> net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(c).startsWith("강화 +"));
            lore.add(Component.text(armor
                    ? "강화 +" + target + "  (받는 피해 -" + pct(armorBonus(target)) + "%)"
                    : "강화 +" + target + "  (피해 +" + Math.round(gunBonus(target) * 100) + "%)", NamedTextColor.GOLD)
                    .decoration(TextDecoration.ITALIC, false));
            meta.lore(lore);
            hand.setItemMeta(meta);
            Boss.msg(p, "강화 성공! +" + target + " (확률 " + Math.round(ch * 100) + "%)", NamedTextColor.GREEN);
            p.playSound(p.getLocation(), Sound.BLOCK_ANVIL_USE, 1f, 1.4f);
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.2f);
            w.spawnParticle(Particle.HAPPY_VILLAGER, p.getLocation().add(0, 1.5, 0), 25, 0.6, 0.6, 0.6, 0);
        } else {
            pdc.set(FAILS, PersistentDataType.INTEGER, pdc.getOrDefault(FAILS, PersistentDataType.INTEGER, 0) + 1);
            hand.setItemMeta(meta);
            Boss.msg(p, "강화 실패… 단계는 그대로예요 (확률 " + Math.round(ch * 100) + "%, 다음엔 +1%p)", NamedTextColor.RED);
            p.playSound(p.getLocation(), Sound.BLOCK_GRINDSTONE_USE, 1f, 0.7f);
            w.spawnParticle(Particle.SMOKE, p.getLocation().add(0, 1.5, 0), 20, 0.4, 0.4, 0.4, 0.02);
        }
    }

    // ------------------------------------------------------------ 강화대 창 (고르기 → 총 강화 / 방어구 강화 / 강화석 만들기)
    // 리소스팩이 있으면 이미지 창(table_ui.py), 없으면 27칸 기본 창. 두 창의 구성은 같다.
    // 카드 번호: 가로 3장(총·방어구·강화석 / 총·버튼·강화석 / 하급·중급·상급)은 기본 창 11·13·15번 칸, 방어구 화면은 4장(10·12·14·16번 칸)

    private static class EnhHolder implements InventoryHolder {
        final String screen; // hub | enhance | armor | stone
        final boolean img;
        Inventory inv;

        EnhHolder(String screen, boolean img) {
            this.screen = screen;
            this.img = img;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private static final class EnhImgHolder extends EnhHolder implements ImgScreen.Holder {
        EnhImgHolder(String screen) {
            super(screen, true);
        }
    }

    private static final String[] TIER_NAME = {"하급", "중급", "상급"};

    private Inventory screen(Player p, String kind, int glyph, String title) {
        return screen(p, kind, glyph, title, null);
    }

    /** extra: 그림 맨 위 띠(또는 일반 창 제목 뒤)에 보여 줄 필요 재화 한 줄 */
    private Inventory screen(Player p, String kind, int glyph, String title, Component extra) {
        return screen(p, kind, glyph, title, extra, false);
    }

    /** forceText: 그림이 아직 없는 화면(물 강화석, 5개가 된 강화석 종류·조합)은 글자 화면으로 연다 */
    private Inventory screen(Player p, String kind, int glyph, String title, Component extra, boolean forceText) {
        boolean img = ImgScreen.usable(plugin, p) && !forceText;
        EnhHolder h = img ? new EnhImgHolder(kind) : new EnhHolder(kind, false);
        Inventory inv;
        if (img) {
            inv = ImgScreen.create((ImgScreen.Holder) h, glyph, extra);
            ImgScreen.addCommon(inv, !kind.equals("hub"));
        } else {
            inv = Bukkit.createInventory(h, 27, extra == null ? Component.text(title, NamedTextColor.GOLD)
                    : Component.text(title + "  ", NamedTextColor.GOLD).append(extra));
            for (int i = 0; i < 27; i++) inv.setItem(i, Gui.pane(Material.BLACK_STAINED_GLASS_PANE));
            if (!kind.equals("hub")) inv.setItem(18, Gui.icon(Material.ARROW, "뒤로", NamedTextColor.YELLOW, "강화대 첫 화면으로"));
        }
        h.inv = inv;
        return inv;
    }

    /** k번째 카드에 아이템 놓기. 이미지 창이면 카드 전체에 같은 설명이 나오고 아이콘은 한 칸에만 올라온다 */
    private static void place(Inventory inv, int k, ItemStack it) {
        EnhHolder h = (EnhHolder) inv.getHolder();
        if (h.img) ImgScreen.card(inv, false, k, ImgScreen.tip(it), it);
        else inv.setItem(11 + 2 * k, it);
    }

    /** 방어구 화면의 k번째 카드 (2×2) */
    private static void placeArmor(Inventory inv, int k, ItemStack it) {
        EnhHolder h = (EnhHolder) inv.getHolder();
        if (h.img) ImgScreen.card4(inv, k, ImgScreen.tip(it), it);
        else inv.setItem(10 + 2 * k, it);
    }

    /** 조합 화면의 k번째 카드 (3열 x 2줄) */
    private static void placeSix(Inventory inv, int k, ItemStack it) {
        EnhHolder h = (EnhHolder) inv.getHolder();
        if (h.img) ImgScreen.card6(inv, k, ImgScreen.tip(it), it);
        else inv.setItem(10 + k, it);
    }

    private void show(Player p, Inventory inv) {
        p.openInventory(inv);
        if (inv.getHolder() instanceof EnhImgHolder) boss.img.hideBelow(p);
    }

    /** 강화대를 열면 먼저 나오는 고르기 화면 (2×2): 총 강화 / 방어구 강화 / 강화석 / 조합 */
    void open(Player p) {
        Inventory inv = screen(p, "hub", ImgScreen.HUB_ENHANCE, "강화대");
        ItemStack hand = p.getInventory().getItemInMainHand();
        placeArmor(inv, 0, Gui.icon(Material.ANVIL, "강화", NamedTextColor.GREEN,
                "손에 든 무기·총을 +1~+" + MAX + "까지 강화해요", "+" + MAX + "이면 피해 +" + Math.round(gunBonus(MAX) * 100) + "% (+10 +" + Math.round(gunBonus(10) * 100) + "% · +20 +" + Math.round(gunBonus(20) * 100) + "%)",
                enhanceable(hand) ? "!지금 든 장비: +" + level(hand) : "-강화할 무기나 총을 손에 들어 주세요", "!클릭하면 강화 화면이 열려요"));
        placeArmor(inv, 1, Gui.icon(Material.IRON_CHESTPLATE, "방어구 강화", NamedTextColor.GREEN,
                "입고 있는 방어구를 +1~+" + ARMOR_MAX + "까지 강화해요 (돈은 총의 절반)", "조각마다 +" + ARMOR_MAX + "이면 받는 피해 -" + pct(armorBonus(ARMOR_MAX)) + "% (4조각이면 -" + pct(armorBonus(ARMOR_MAX) * 4) + "%)",
                "!지금 받는 피해 -" + String.format("%.1f", armorReduction(p) * 100) + "%", "!클릭하면 방어구 강화 화면이 열려요"));
        placeArmor(inv, 2, Gui.model(Material.GLOWSTONE_DUST, stoneId(1), "강화석", NamedTextColor.AQUA,
                "구간마다 그 보스의 재료로 만들어요 (고목 1~10 · 서리 11~20 · 마녀 21~30 · 불 31~40 · 물 41~50 · 태양 51~60강)",
                "!보유 고목 " + bandStones(p, 0) + " · 서리 " + bandStones(p, 1) + " · 마녀 " + bandStones(p, 2) + " · 불 " + bandStones(p, 3) + " · 물 " + bandStones(p, 4)
                        + " · 태양 " + bandStones(p, 5), "!클릭하면 강화석 종류를 골라요"));
        placeArmor(inv, 3, Gui.model(Material.DISC_FRAGMENT_5, "shard_root", "조합", NamedTextColor.GOLD,
                "열쇠 조각 " + COMBINE_SHARDS + "개 → 결정 1개", "결정 " + COMBINE_CRYSTALS + "개 → 정수 1개",
                "!클릭하면 조합 화면이 열려요"));
        show(p, inv);
    }

    // ------------------------------------------------------------ 조합 (조각 → 결정 → 정수)

    /** 열쇠 조각 6개 = 결정(고목의 심재 / 서리 결정) 1개, 결정 10개 = 정수 1개. 같은 보스끼리만 */
    static final int COMBINE_SHARDS = 6, COMBINE_CRYSTALS = 10;
    /** {들어가는 것, 개수, 나오는 것, 들어가는 이름, 나오는 이름} (카드 번호 순: 고목 조각→심재, 고목 심재→정수, 서리 조각→결정, 서리 결정→정수) */
    private static final String[][] COMBINE = {
            {"shard_root", "6", "boss_heartwood", "고목의 열쇠 조각", "고목의 심재"},
            {"boss_heartwood", "10", "essence_root", "고목의 심재", "고목의 정수"},
            {"shard_frost", "6", "boss_frost_crystal", "서리의 열쇠 조각", "서리 결정"},
            {"boss_frost_crystal", "10", "essence_frost", "서리 결정", "서리의 정수"},
            {"shard_moon", "6", "boss_moon_dust", "마녀의 열쇠 조각", "마력 결정"},
            {"boss_moon_dust", "10", "essence_moon", "마력 결정", "마녀의 정수"},
            {"shard_fire", "6", "boss_ember_heart", "화염의 열쇠 조각", "불꽃 심장"},
            {"boss_ember_heart", "10", "essence_fire", "불꽃 심장", "화염의 정수"},
            {"shard_water", "6", "boss_nargas_scale", "물결 각인 조각", "나르가스의 비늘"},
            {"boss_nargas_scale", "10", "essence_water", "나르가스의 비늘", "심해의 정수"},
            {"shard_sand", "6", "boss_terrak_core", "태양 각인 조각", "테라크의 태양 핵"},
            {"boss_terrak_core", "10", "essence_sand", "테라크의 태양 핵", "사막의 정수"},
    };
    private static final Material[] COMBINE_ICON = {Material.DISC_FRAGMENT_5, Material.AMETHYST_SHARD, Material.DISC_FRAGMENT_5, Material.PRISMARINE_CRYSTALS,
            Material.DISC_FRAGMENT_5, Material.GLOW_INK_SAC, Material.DISC_FRAGMENT_5, Material.MAGMA_CREAM,
            Material.DISC_FRAGMENT_5, Material.PRISMARINE_CRYSTALS, Material.DISC_FRAGMENT_5, Material.GLOWSTONE_DUST};

    void openCombine(Player p) {
        openCombine(p, 0);
    }

    /** 조합 화면: 한 페이지에 보스 둘(왼쪽·오른쪽), 같은 보스의 합성이 위(조각→재료)·아래(재료→정수)로 놓인다. 2페이지 */
    void openCombine(Player p, int page) {
        Inventory inv = screen(p, page == 0 ? "combine" : page == 1 ? "combine2" : "combine3", page == 0 ? ImgScreen.COMBINE : page == 1 ? ImgScreen.COMBINE2 : ImgScreen.COMBINE3, "조합", null, false); // 그림은 한 쪽에 보스 둘(2x2), 3쪽
        EnhHolder h = (EnhHolder) inv.getHolder();
        for (int k = 0; k < (h.img ? 4 : COMBINE.length); k++) {
            int rec = h.img ? (page * 2 + k % 2) * 2 + k / 2 : k; // 카드 k: 왼쪽 위 = 첫 보스의 조각→재료, 오른쪽 위 = 둘째 보스, 아래 줄 = 재료→정수
            if (rec >= COMBINE.length) continue;
            String[] r = COMBINE[rec];
            int need = Integer.parseInt(r[1]), have = boss.progress.countCustom(p, r[0]), can = have / need;
            ItemStack it = Gui.model(COMBINE_ICON[rec], r[2], r[3] + " → " + r[4], can > 0 ? NamedTextColor.GREEN : NamedTextColor.GRAY,
                    r[3] + " " + need + "개 → " + r[4] + " 1개",
                    (can > 0 ? "+" : "-") + "보유 " + r[3] + " " + have + "개 (" + can + "번 합성 가능)",
                    "!보유 " + r[4] + " " + boss.progress.countCustom(p, r[2]) + "개", "!클릭: 1번 · Shift+클릭: 가능한 만큼");
            if (h.img) ImgScreen.card4(inv, k, ImgScreen.tip(it), it); // 카드 왼쪽 위 칸에 재료 아이템 그림
            else inv.setItem(k < 7 ? 10 + k : 12 + k, it); // 글자 화면: 위 줄 7칸(10~16) + 아래 줄(19~)
        }
        show(p, inv);
    }

    /** 합성. all 이면 가능한 만큼 한꺼번에. 성공하면 true */
    boolean combine(Player p, int k, boolean all) {
        String[] r = COMBINE[k];
        int need = Integer.parseInt(r[1]), have = boss.progress.countCustom(p, r[0]);
        int times = all ? have / need : (have >= need ? 1 : 0);
        if (times <= 0) {
            Boss.msg(p, r[3] + "이(가) " + (need - have) + "개 모자라요", NamedTextColor.RED);
            return false;
        }
        if (boss.progress.takeCustom(p, r[0], times * need) == null) {
            Boss.msg(p, r[3] + "이(가) 모자라요", NamedTextColor.RED);
            return false;
        }
        boss.progress.giveCustom(p, r[2], times);
        Boss.msg(p, r[4] + " " + times + "개를 만들었어요", NamedTextColor.GREEN);
        p.playSound(p.getLocation(), Sound.BLOCK_SMITHING_TABLE_USE, 0.8f, 1.3f);
        return true;
    }

    /** 총 강화 화면: 손에 든 총, 강화 버튼, 필요한 강화석 */
    /** 총 강화 화면 맨 위 띠: 다음 단계에 필요한 강화석과 돈 (모자라면 빨강) */
    private Component needLine(Player p, ItemStack hand) {
        if (!enhanceable(hand) || level(hand) >= MAX) return null;
        int target = level(hand) + 1, tier = stoneTier(target), need = stoneCount(target);
        long fee = enhanceMoney(target);
        boolean st = boss.progress.countCustom(p, stoneIdFor(target)) >= need;
        boolean mo = boss.balanceOf(p).compareTo(BigDecimal.valueOf(fee)) >= 0;
        return Component.text("필요 ", NamedTextColor.GRAY)
                .append(Component.text(stoneName(target) + "석 " + need + "개", st ? NamedTextColor.GREEN : NamedTextColor.RED))
                .append(Component.text(" · ", NamedTextColor.GRAY))
                .append(Component.text(Boss.num(fee) + "원", mo ? NamedTextColor.GREEN : NamedTextColor.RED));
    }

    /** 방어구 강화 화면 맨 위 띠: 가진 강화석 */
    private Component haveLine(Player p) {
        return Component.text("강화석 ", NamedTextColor.GRAY)
                .append(Component.text("고목 " + bandStones(p, 0) + " · 서리 " + bandStones(p, 1) + " · 마녀 " + bandStones(p, 2), NamedTextColor.WHITE));
    }

    void openEnhance(Player p) {
        ItemStack hand = p.getInventory().getItemInMainHand();
        Inventory inv = screen(p, "enhance", ImgScreen.UPGRADE, "강화", needLine(p, hand));
        boolean can = enhanceable(hand) && level(hand) < MAX;
        if (enhanceable(hand)) {
            int cur = level(hand);
            ItemStack prev = hand.clone();
            ItemMeta pm = prev.getItemMeta();
            List<Component> lore = pm.lore() == null ? new ArrayList<>() : new ArrayList<>(pm.lore());
            lore.add(Component.empty());
            if (cur >= MAX) {
                lore.add(Component.text("최대 강화입니다", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false));
            } else {
                int target = cur + 1;
                lore.add(Component.text("다음: +" + target + "  성공 확률 " + Math.round(chance(hand, target) * 100) + "%", NamedTextColor.AQUA)
                        .decoration(TextDecoration.ITALIC, false));
            }
            pm.lore(lore);
            prev.setItemMeta(pm);
            place(inv, 0, prev);
        } else {
            place(inv, 0, Gui.icon(Material.BARRIER, "강화할 장비가 없어요", NamedTextColor.RED, "강화할 무기나 총을 손에 들고 강화대를 우클릭하세요"));
        }
        if (can) {
            int target = level(hand) + 1, tier = stoneTier(target), need = stoneCount(target);
            long fee = enhanceMoney(target);
            int have = boss.progress.countCustom(p, stoneIdFor(target));
            boolean money = boss.balanceOf(p).compareTo(BigDecimal.valueOf(fee)) >= 0;
            place(inv, 2, Gui.model(Material.GLOWSTONE_DUST, stoneIdFor(target), "필요한 강화석 [" + stoneName(target) + "] " + need + "개",
                    NamedTextColor.AQUA, (have >= need ? "+" : "-") + "보유 " + have + "개", (money ? "+" : "-") + "돈 " + Boss.num(fee) + "원",
                    "강화 한 번마다 (성공·실패와 상관없이)"));
            place(inv, 1, have >= need && money
                    ? Gui.icon(Material.ANVIL, "강화하기  (+" + level(hand) + " → +" + target + ")", NamedTextColor.GREEN,
                            "성공 확률 " + Math.round(chance(hand, target) * 100) + "%",
                            "강화석 [" + stoneName(target) + "] " + need + "개 + 돈 " + Boss.num(fee) + "원이 쓰입니다")
                    : Gui.icon(Material.BARRIER, have < need ? "강화석이 모자라요" : "돈이 모자라요", NamedTextColor.RED,
                            "필요: 강화석 [" + stoneName(target) + "] " + need + "개 + 돈 " + Boss.num(fee) + "원"));
        } else {
            place(inv, 1, Gui.icon(Material.BARRIER, enhanceable(hand) ? "최대 강화예요" : "강화할 수 없어요", NamedTextColor.RED));
        }
        show(p, inv);
    }

    /** 방어구 강화 화면: 입고 있는 투구·흉갑·레깅스·부츠. 한 조각을 누르면 바로 한 번 강화한다 */
    void openArmor(Player p) {
        Inventory inv = screen(p, "armor", ImgScreen.ARMOR, "방어구 강화", haveLine(p));
        for (int k = 0; k < 4; k++) {
            ItemStack it = worn(p, k);
            if (!isArmor(it)) {
                placeArmor(inv, k, Gui.icon(Material.BARRIER, ARMOR_SLOT[k] + " 없음", NamedTextColor.RED, ARMOR_SLOT[k] + "을(를) 입으면 강화할 수 있어요"));
                continue;
            }
            int cur = level(it);
            ItemStack prev = it.clone();
            ItemMeta pm = prev.getItemMeta();
            List<Component> lore = pm.lore() == null ? new ArrayList<>() : new ArrayList<>(pm.lore());
            lore.add(Component.empty());
            if (cur >= ARMOR_MAX) {
                lore.add(Component.text("최대 강화입니다", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false));
            } else {
                int target = cur + 1, tier = stoneTier(target), need = stoneCount(target), have = boss.progress.countCustom(p, stoneIdFor(target));
                long fee = enhanceMoney(target) / 2;
                lore.add(Component.text("클릭: +" + cur + " → +" + target + "  성공 확률 " + Math.round(chance(it, target) * 100) + "%", NamedTextColor.AQUA)
                        .decoration(TextDecoration.ITALIC, false));
                lore.add(Component.text("강화석 [" + stoneName(target) + "] " + need + "개 (보유 " + have + "개)", have >= need ? NamedTextColor.GREEN : NamedTextColor.RED)
                        .decoration(TextDecoration.ITALIC, false));
                lore.add(Component.text("돈 " + Boss.num(fee) + "원", boss.balanceOf(p).compareTo(BigDecimal.valueOf(fee)) >= 0 ? NamedTextColor.GREEN : NamedTextColor.RED)
                        .decoration(TextDecoration.ITALIC, false));
            }
            pm.lore(lore);
            prev.setItemMeta(pm);
            placeArmor(inv, k, prev);
        }
        show(p, inv);
    }

    /** 강화석 종류 고르기 (2×2 카드 중 3장): 고목 1~10강 / 서리 11~20강 / 달빛 21~30강 */
    void openStoneBands(Player p) {
        openStoneBands(p, 0);
    }

    /** 강화석 종류 고르기: 그림 화면은 한 쪽에 4종씩 2쪽 (고목·서리·마녀·불 / 물·태양), 글자 화면은 한 화면에 6종 */
    void openStoneBands(Player p, int page) {
        Inventory inv = screen(p, page == 0 ? "stoneband" : "stoneband2", page == 0 ? ImgScreen.STONE_BANDS : ImgScreen.STONE_BANDS2, "강화석 종류", null, false);
        int[] from = {1, 11, 21, 31, 41, 51};
        boolean bimg = ((EnhHolder) inv.getHolder()).img;
        for (int b = 0; b < BAND_NAME.length; b++) {
            if (bimg && (b < page * 4 || b >= page * 4 + 4)) continue;
            ItemStack bandItem = Gui.model(Material.GLOWSTONE_DUST, stoneId(b, 1), BAND_NAME[b] + " 강화석", NamedTextColor.AQUA,
                    "+" + from[b] + "~+" + (from[b] + 9) + "강에 쓰는 강화석", new String[]{"고목의 수호자", "서리 거인(골렘)", "달빛 마녀", "용암 군주 이그니스", "심해의 군주 나르가스", "모래 신전의 정령 테라크"}[b] + "의 재료로 만들어요",
                    "!보유 하급 " + boss.progress.countCustom(p, stoneId(b, 1)) + " · 중급 " + boss.progress.countCustom(p, stoneId(b, 2))
                            + " · 상급 " + boss.progress.countCustom(p, stoneId(b, 3)), "!클릭하면 만들기 화면이 열려요");
            if (bimg) ImgScreen.card4(inv, b - page * 4, ImgScreen.tip(bandItem), bandItem);
            else inv.setItem(11 + b, bandItem);
        }
        show(p, inv);
    }

    /** 강화석 만들기 화면 (구간별): 하급·중급·상급 */
    void openStones(Player p, int band) {
        int glyph = band == 0 ? ImgScreen.STONES : band == 1 ? ImgScreen.STONES_FROST : band == 2 ? ImgScreen.STONES_MOON : band == 3 ? ImgScreen.STONES_FIRE
                : band == 4 ? ImgScreen.STONES_WATER : ImgScreen.STONES_SAND;
        Inventory inv = screen(p, "stone" + band, glyph, BAND_NAME[band] + " 강화석 만들기", null, false);
        Material[] stoneBase = {Material.GLOWSTONE_DUST, Material.BLAZE_POWDER, Material.GHAST_TEAR};
        for (int t = 1; t <= 3; t++) {
            List<String> lore = new ArrayList<>(stoneRecipeLines(p, band, t));
            lore.add("!보유 " + boss.progress.countCustom(p, stoneId(band, t)) + "개");
            lore.add("!클릭하면 만듭니다");
            place(inv, t - 1, Gui.model(stoneBase[t - 1], stoneId(band, t), "강화석 [" + BAND_NAME[band] + " " + TIER_NAME[t - 1] + "] 만들기", NamedTextColor.AQUA,
                    lore.toArray(String[]::new)));
        }
        show(p, inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof EnhHolder h)) return;
        e.setCancelled(true);
        if (h.img && e.getWhoClicked() instanceof Player hp) boss.img.hideBelow(hp);
        if (e.getClickedInventory() != e.getView().getTopInventory() || !(e.getWhoClicked() instanceof Player p)) return;
        int slot = e.getRawSlot();
        boolean hub = h.screen.equals("hub"), six = false,
                quad = hub || h.screen.equals("armor") || h.screen.startsWith("stoneband") || h.screen.startsWith("combine");
        boolean back, close = false;
        int card;
        if (h.img) {
            card = six ? ImgScreen.card6(slot) : quad ? ImgScreen.card4(slot) : ImgScreen.card(slot, false);
            back = ImgScreen.back(slot);
            close = ImgScreen.close(slot);
        } else {
            back = slot == 18;
            card = h.screen.startsWith("combine") ? (COMBINE.length > 8 ? (slot >= 10 && slot <= 16 ? slot - 10 : slot >= 19 && slot <= 11 + COMBINE.length ? slot - 12 : -1) : (slot >= 9 && slot <= 16 ? slot - 9 : -1))
                    : h.screen.equals("stoneband") ? (slot >= 11 && slot < 11 + BAND_NAME.length ? slot - 11 : -1)
                    : quad ? (slot >= 10 && slot <= 16 && slot % 2 == 0 ? (slot - 10) / 2 : -1)
                    : slot == 11 ? 0 : slot == 13 ? 1 : slot == 15 ? 2 : -1;
        }
        final int k = card;
        final boolean isBack = back, isClose = close, shift = e.isShiftClick(), nextPage = h.img && (h.screen.startsWith("combine") || h.screen.startsWith("stoneband")) && (slot == 52 || slot == 53);
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (p.getOpenInventory().getTopInventory() != h.inv) return; // 그 사이 창을 닫았거나 바꿨다
            if (isClose) {
                p.closeInventory();
                return;
            }
            if (nextPage) {
                if (h.screen.startsWith("stoneband")) openStoneBands(p, h.screen.equals("stoneband") ? 1 : 0);
                else openCombine(p, ((h.screen.equals("combine") ? 0 : h.screen.equals("combine2") ? 1 : 2) + 1) % 3);
                return;
            }
            if (isBack && !hub) {
                if (h.screen.startsWith("stone") && !h.screen.startsWith("stoneband")) openStoneBands(p, h.img ? (h.screen.charAt(5) - '0') / 4 : 0);
                else open(p);
                return;
            }
            switch (h.screen) {
                case "hub" -> {
                    if (k == 0) openEnhance(p);
                    else if (k == 1) openArmor(p);
                    else if (k == 2) openStoneBands(p);
                    else if (k == 3) openCombine(p);
                }
                case "stoneband", "stoneband2" -> {
                    int bd = (h.img && h.screen.equals("stoneband2") ? 4 : 0) + k;
                    if (k >= 0 && k <= (h.img ? 3 : BAND_NAME.length - 1) && bd < BAND_NAME.length) openStones(p, bd);
                }
                case "combine", "combine2", "combine3" -> {
                    int page = h.screen.equals("combine2") ? 1 : h.screen.equals("combine3") ? 2 : 0;
                    int rec = !h.img ? k : (k >= 0 && k < 4 ? (page * 2 + k % 2) * 2 + k / 2 : -1);
                    if (rec >= 0 && rec < COMBINE.length) {
                        combine(p, rec, shift);
                        openCombine(p, page);
                    }
                }
                case "enhance" -> {
                    if (k == 1) {
                        enhanceHeld(p);
                        openEnhance(p);
                    }
                }
                case "armor" -> {
                    if (k >= 0 && k <= 3) {
                        enhanceWorn(p, k);
                        openArmor(p);
                    }
                }
                case "stone0", "stone1", "stone2", "stone3", "stone4", "stone5" -> {
                    int band = h.screen.charAt(5) - '0';
                    if (k >= 0 && k <= 2) {
                        craftStone(p, band, k + 1);
                        openStones(p, band);
                    }
                }
                default -> { }
            }
        });
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof EnhHolder) e.setCancelled(true);
    }

    /** 입구 대전당의 강화대 블록(config boss.enhance-table) 우클릭 */
    @EventHandler(priority = EventPriority.HIGH)
    public void onBlock(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getClickedBlock() == null) return;
        List<Integer> v = plugin.getConfig().getIntegerList("boss.enhance-table");
        if (v.size() < 3 || boss.arenas().isEmpty()) return;
        Block b = e.getClickedBlock();
        World w = Bukkit.getWorld(boss.arenas().get(0).worldName);
        if (w == null || !b.getWorld().equals(w) || b.getX() != v.get(0) || b.getY() != v.get(1) || b.getZ() != v.get(2)) return;
        e.setUseInteractedBlock(Event.Result.DENY);
        e.setUseItemInHand(Event.Result.DENY);
        open(e.getPlayer());
    }
}
