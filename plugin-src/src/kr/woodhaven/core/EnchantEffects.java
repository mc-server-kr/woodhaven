package kr.woodhaven.core;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Ageable;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/**
 * 우드헤이븐 특수 인챈트의 효과. 인챈트 자체는 데이터팩(woodhaven_enchants)이 등록한다.
 * 자동 제련 · 광역 채굴(3x3) · 자석 · 풍요 · 자동 재파종 · 야간 투시(투구).
 */
final class EnchantEffects implements Listener {

    static Enchantment AUTO_SMELT, EXCAVATE, MAGNET, BOUNTIFUL, REPLANT, NIGHT_VISION;

    /** 야간 투시: 이 주기(틱)마다 효과를 다시 걸고, 효과는 이보다 넉넉히 (10초 미만이면 화면이 깜빡임) */
    private static final int NV_PERIOD = 40, NV_TICKS = 15 * 20;
    /** 투구 덕분에 야간 투시가 걸린 플레이어 (투구를 벗으면 바로 지운다, 물약 효과는 건드리지 않는다) */
    private final Set<UUID> nightVision = new HashSet<>();

    static final Map<Material, Material> SMELT = Map.of(
            Material.RAW_IRON, Material.IRON_INGOT,
            Material.RAW_GOLD, Material.GOLD_INGOT,
            Material.RAW_COPPER, Material.COPPER_INGOT,
            Material.ANCIENT_DEBRIS, Material.NETHERITE_SCRAP,
            Material.COBBLESTONE, Material.STONE,
            Material.COBBLED_DEEPSLATE, Material.DEEPSLATE,
            Material.NETHERRACK, Material.NETHER_BRICK);

    /** 다 자란 바닐라 작물 → 다시 심을 때 쓰는 씨앗 */
    private static final Map<Material, Material> SEEDS = Map.of(
            Material.WHEAT, Material.WHEAT_SEEDS, Material.CARROTS, Material.CARROT,
            Material.POTATOES, Material.POTATO, Material.BEETROOTS, Material.BEETROOT_SEEDS,
            Material.NETHER_WART, Material.NETHER_WART);

    private final WoodhavenPlugin plugin;

    EnchantEffects(WoodhavenPlugin plugin) {
        this.plugin = plugin;
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::tickNightVision, NV_PERIOD, NV_PERIOD);
    }

    private void tickNightVision() {
        PotionEffectType type = PotionEffectType.NIGHT_VISION;
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            UUID id = p.getUniqueId();
            PotionEffect cur = p.getPotionEffect(type);
            // 투구의 야간 투시, 또는 곡괭이를 들고 있을 때의 동굴 시야 (같은 효과라서 한 곳에서 관리)
            if (level(p.getInventory().getHelmet(), NIGHT_VISION) > 0
                    || Ench.level(p.getInventory().getItemInMainHand(), "cave_sight") > 0) {
                // 물약·명령어로 받은 더 긴(무한 포함) 효과가 있으면 그대로 둔다
                if (cur == null || ours(cur) || (!cur.isInfinite() && cur.getDuration() <= NV_TICKS)) {
                    p.addPotionEffect(new PotionEffect(type, NV_TICKS, 0, true, false, true));
                    nightVision.add(id);
                }
            } else if (nightVision.remove(id) && cur != null && ours(cur)) {
                p.removePotionEffect(type); // 투구가 건 효과만 지운다
            }
        }
        nightVision.removeIf(id -> plugin.getServer().getPlayer(id) == null);
    }

    /** 투구가 건 효과인가: 은은함(ambient)·입자 없음은 물약(입자 있음)과 구분되는 표시 */
    private static boolean ours(PotionEffect e) {
        return e.isAmbient() && !e.hasParticles() && !e.isInfinite() && e.getDuration() <= NV_TICKS;
    }

    static boolean load(java.util.logging.Logger log) {
        AUTO_SMELT = get("auto_smelt");
        EXCAVATE = get("excavate");
        MAGNET = get("magnet");
        BOUNTIFUL = get("bountiful");
        REPLANT = get("replant");
        NIGHT_VISION = get("night_vision"); // 없어도 나머지는 동작 (level()이 null을 0으로 본다)
        boolean ok = AUTO_SMELT != null && EXCAVATE != null && MAGNET != null && BOUNTIFUL != null && REPLANT != null;
        if (!ok) log.warning("Woodhaven enchantments not found: is the woodhaven_enchants datapack enabled?");
        return ok;
    }

    private static Enchantment get(String id) {
        return Registry.ENCHANTMENT.get(new NamespacedKey("woodhaven", id));
    }

    static int level(ItemStack tool, Enchantment e) {
        return e == null || tool == null || tool.isEmpty() ? 0 : tool.getEnchantmentLevel(e);
    }

    /** 자석이면 인벤토리로, 아니면 땅에 떨어뜨린다 */
    static void give(Player p, Location at, ItemStack stack) {
        if (level(p.getInventory().getItemInMainHand(), MAGNET) > 0 || BreakGuard.PICKUP.contains(p.getUniqueId())) {
            p.getInventory().addItem(stack).values().forEach(r -> at.getWorld().dropItemNaturally(at, r));
        } else {
            at.getWorld().dropItemNaturally(at, stack);
        }
    }

    /**
     * 스킬·램프가 따로 만들어 주는 보너스 드롭에도 도구의 변환 인챈트를 적용한다 (일반 드롭은 onDrop 이 처리):
     * 자동 제련(원석→주괴 등), 자동 제재(원목→판자). 이미 변환된 것은 그대로 둔다.
     */
    static ItemStack convertBonus(ItemStack tool, ItemStack s) {
        if (CustomItems.idOf(s) != null) return s;
        if (level(tool, AUTO_SMELT) > 0) {
            Material smelted = SMELT.get(s.getType());
            if (smelted != null) return new ItemStack(smelted, s.getAmount());
        }
        if (false /* 자동 제재 폐지 */ && Tag.LOGS.isTagged(s.getType())) {
            Material planks = ToolEnchants.planksOf(s.getType());
            if (planks != null) return new ItemStack(planks, Math.min(64, s.getAmount() * 4));
        }
        return s;
    }

    /** 풍요: 레벨마다 1/3 확률로 하나 더 */
    static int bountifulExtra(ItemStack tool) {
        int extra = 0;
        for (int i = 0; i < level(tool, BOUNTIFUL); i++) {
            if (ThreadLocalRandom.current().nextDouble() < 1.0 / 3) extra++;
        }
        return extra;
    }

    private static boolean matureCrop(org.bukkit.block.data.BlockData d, Material type) {
        return SEEDS.containsKey(type) && d instanceof Ageable a && a.getAge() == a.getMaximumAge();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrop(BlockDropItemEvent e) {
        Player p = e.getPlayer();
        ItemStack tool = p.getInventory().getItemInMainHand();
        Material type = e.getBlockState().getType();
        List<Item> items = e.getItems();
        Location at = e.getBlock().getLocation().add(0.5, 0.3, 0.5);

        if (matureCrop(e.getBlockState().getBlockData(), type)) {
            // 자동 재파종: 떨어지는 씨앗 하나를 써서 다음 틱에 다시 심는다
            if (level(tool, REPLANT) > 0) {
                Material seed = SEEDS.get(type);
                for (Item it : items) {
                    ItemStack s = it.getItemStack();
                    if (s.getType() == seed) {
                        s.setAmount(s.getAmount() - 1);
                        it.setItemStack(s);
                        Block b = e.getBlock();
                        Ageable fresh = (Ageable) e.getBlockState().getBlockData().clone();
                        fresh.setAge(0);
                        plugin.getServer().getScheduler().runTask(plugin, () -> {
                            Material below = b.getRelative(BlockFace.DOWN).getType();
                            if (b.getType().isAir() && (below == Material.FARMLAND || below == Material.SOUL_SAND)) {
                                b.setBlockData(fresh);
                            } else {
                                give(p, at, new ItemStack(seed)); // 다시 심지 못하면 씨앗을 돌려준다
                            }
                        });
                        break;
                    }
                }
                items.removeIf(it -> it.getItemStack().getAmount() <= 0);
            }
            // 풍요: 첫 번째 수확물을 더 준다
            int extra = bountifulExtra(tool);
            if (extra > 0 && !items.isEmpty()) {
                ItemStack bonus = items.get(0).getItemStack().clone();
                bonus.setAmount(extra);
                give(p, at, bonus);
            }
        }

        // 자동 제련
        if (level(tool, AUTO_SMELT) > 0) {
            for (Item it : items) {
                ItemStack s = it.getItemStack();
                Material smelted = SMELT.get(s.getType());
                if (smelted != null && CustomItems.idOf(s) == null) {
                    it.setItemStack(new ItemStack(smelted, s.getAmount()));
                }
            }
        }

        // 자석: 남김없이 인벤토리로 (가득 차면 원래대로 떨어진다)
        if (level(tool, MAGNET) > 0 || BreakGuard.PICKUP.contains(p.getUniqueId())) {
            List<Item> keep = new ArrayList<>();
            for (Item it : items) {
                var rest = p.getInventory().addItem(it.getItemStack());
                if (!rest.isEmpty()) {
                    it.setItemStack(rest.values().iterator().next());
                    keep.add(it);
                }
            }
            items.retainAll(keep);
        }
    }

    private static boolean stoneLike(Material m) {
        return Tag.BASE_STONE_OVERWORLD.isTagged(m) || Tag.BASE_STONE_NETHER.isTagged(m) || m == Material.END_STONE;
    }

    /**
     * 광역 채굴·램프·스킬이 함께 캐는 추가 블록은 도구를 닳게 하지 않는다 (한 번 캐면 처음 블록의 1만 닳음).
     * 추가 블록은 모두 BreakGuard.ACTIVE 동안 Player#breakBlock 으로 부서진다.
     */
    @EventHandler(ignoreCancelled = true)
    public void onExtraDamage(org.bukkit.event.player.PlayerItemDamageEvent e) {
        if (BreakGuard.ACTIVE.contains(e.getPlayer().getUniqueId())) e.setCancelled(true);
    }

    /** 광역 채굴: 돌 종류를 캐면 바라보는 방향에 수직인 3x3을 함께 캔다 (웅크리면 한 칸만) */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Player p = e.getPlayer();
        if (BreakGuard.ACTIVE.contains(p.getUniqueId()) || p.isSneaking()) return;
        ItemStack tool = p.getInventory().getItemInMainHand();
        Block center = e.getBlock();
        if (level(tool, EXCAVATE) == 0 || !stoneLike(center.getType())) return;
        List<Block> targets = new ArrayList<>();
        float pitch = p.getLocation().getPitch();
        BlockFace f = p.getFacing();
        for (int a = -1; a <= 1; a++) {
            for (int c = -1; c <= 1; c++) {
                if (a == 0 && c == 0) continue;
                targets.add(Math.abs(pitch) > 50 ? center.getRelative(a, 0, c)
                        : (f == BlockFace.NORTH || f == BlockFace.SOUTH) ? center.getRelative(a, c, 0)
                        : center.getRelative(0, c, a));
            }
        }
        Material held = tool.getType();
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!p.isOnline()) return;
            BreakGuard.ACTIVE.add(p.getUniqueId());
            try {
                for (Block b : targets) {
                    if (p.getInventory().getItemInMainHand().getType() != held) break; // 곡괭이가 부서짐
                    if (stoneLike(b.getType())) p.breakBlock(b); // 보호 구역·내구도·드롭은 바닐라 경로 그대로
                }
            } finally {
                BreakGuard.ACTIVE.remove(p.getUniqueId());
            }
        });
    }
}
