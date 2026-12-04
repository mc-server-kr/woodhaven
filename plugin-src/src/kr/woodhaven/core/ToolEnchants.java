package kr.woodhaven.core;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

import org.bukkit.Location;
import org.bukkit.Material;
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
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/**
 * 도구 인챈트의 효과 (생활 램프 + 마법부여대의 경험 채굴).
 * 광맥의 축복·경험 채굴(곡괭이), 자동 제재·숲의 축복·자동 식목(도끼), 광역 굴착·보물 발굴(삽),
 * 넓은 손·비옥한 손길(괭이), 보물 낚시·대어·자동 손질·자동 회수(낚싯대).
 * 자동 제련·광역 채굴·자석·풍요·자동 재파종·동굴 시야는 EnchantEffects 에 있다.
 */
final class ToolEnchants implements Listener {

    private static final Set<Material> CROPS = EnumSet.of(Material.WHEAT, Material.CARROTS, Material.POTATOES,
            Material.BEETROOTS, Material.NETHER_WART);
    /** 보물 발굴이 나오는 흙·모래 종류 */
    private static final Set<Material> DIGGABLE = EnumSet.of(Material.DIRT, Material.GRASS_BLOCK, Material.COARSE_DIRT,
            Material.PODZOL, Material.MYCELIUM, Material.ROOTED_DIRT, Material.SAND, Material.RED_SAND,
            Material.GRAVEL, Material.CLAY, Material.SOUL_SAND, Material.SOUL_SOIL, Material.MUD);
    private static final Set<Material> FISH = EnumSet.of(Material.COD, Material.SALMON, Material.PUFFERFISH,
            Material.TROPICAL_FISH, Material.COOKED_COD, Material.COOKED_SALMON);
    private static final Material[] DIG_LOOT ={Material.BONE, Material.BONE, Material.BONE, Material.FLINT,
            Material.FLINT, Material.CLAY_BALL, Material.CLAY_BALL, Material.STRING, Material.ARROW,
            Material.BONE_MEAL, Material.GOLD_NUGGET}; // 흙을 놓고 파서 불리는 것이 돈이 되지 않게 가치 낮은 것만
    private static final Material[] FISH_LOOT = {Material.NAME_TAG, Material.NAME_TAG, Material.NAME_TAG,
            Material.SADDLE, Material.SADDLE, Material.SADDLE, Material.NAUTILUS_SHELL, Material.NAUTILUS_SHELL,
            Material.EXPERIENCE_BOTTLE, Material.EXPERIENCE_BOTTLE, Material.EXPERIENCE_BOTTLE};

    private final WoodhavenPlugin plugin;
    private final PlacedTracker placed;
    /** 스폰 보호 구역: 블록을 직접 바꾸는 인챈트(비옥한 손길·자동 식목)가 보호 구역을 건드리지 않게 */
    SpawnProtection protection;
    /** 이번에 부서진 블록이 플레이어가 놓은 것이었는지: 파괴 이벤트(표시가 지워지기 전)에서 기록하고 같은 틱의 드롭 이벤트에서 쓴다 */
    private final Set<Location> placedBreak = new HashSet<>();

    ToolEnchants(WoodhavenPlugin plugin, PlacedTracker placed) {
        this.plugin = plugin;
        this.placed = placed;
    }

    private static boolean chance(double p) {
        return ThreadLocalRandom.current().nextDouble() < p;
    }

    private static boolean matureCrop(Block b) {
        return CROPS.contains(b.getType()) && b.getBlockData() instanceof Ageable a && a.getAge() == a.getMaximumAge();
    }

    // ------------------------------------------------------------ 파괴 (드롭 전)

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Player p = e.getPlayer();
        Block b = e.getBlock();
        Material type = b.getType();
        ItemStack tool = p.getInventory().getItemInMainHand();

        boolean wasPlaced = PlacedTracker.tracked(type) && placed.isPlaced(b);
        if (wasPlaced) {
            Location loc = b.getLocation();
            placedBreak.add(loc);
            plugin.getServer().getScheduler().runTask(plugin, () -> placedBreak.remove(loc));
        }

        // 경험 채굴: 자연 광석을 캘 때만 (돌을 쌓아 경험치를 불리지 못하게)
        int xp = Ench.level(tool, "xp_mining");
        if (xp > 0 && !wasPlaced && SkillManager.isOre(type) && !tool.containsEnchantment(Enchantment.SILK_TOUCH)) {
            e.setExpToDrop(e.getExpToDrop() + xp + ThreadLocalRandom.current().nextInt(xp + 1));
        }

        if (matureCrop(b)) {
            // 비옥한 손길: 주변 덜 자란 작물이 한 단계 자란다
            int fertile = Ench.level(tool, "fertile_touch");
            if (fertile > 0) {
                for (int dx = -2; dx <= 2; dx++) {
                    for (int dz = -2; dz <= 2; dz++) {
                        Block n = b.getRelative(dx, 0, dz);
                        if (CROPS.contains(n.getType()) && n.getBlockData() instanceof Ageable a
                                && a.getAge() < a.getMaximumAge() && chance(0.5)
                                && (protection == null || protection.mayModify(p, n))) {
                            a.setAge(Math.min(a.getMaximumAge(), a.getAge() + fertile));
                            n.setBlockData(a);
                        }
                    }
                }
            }
            // 넓은 손: 주변 3x3의 다 자란 작물도 함께 수확 (자동 재파종·풍요가 그대로 적용된다)
            if (Ench.level(tool, "wide_hand") > 0 && !BreakGuard.ACTIVE.contains(p.getUniqueId())) {
                List<Block> around = new ArrayList<>();
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        Block n = b.getRelative(dx, 0, dz);
                        if ((dx != 0 || dz != 0) && matureCrop(n)) around.add(n);
                    }
                }
                breakLater(p, around, tool.getType(), ToolEnchants::matureCrop);
            }
        }

        // 자동 식목: 나무 밑동을 베면 인벤토리의 묘목을 하나 심는다
        if (Tag.LOGS.isTagged(type) && Ench.level(tool, "auto_plant") > 0 && Tag.DIRT.isTagged(b.getRelative(BlockFace.DOWN).getType())) {
            Material sapling = saplingOf(type);
            if (sapling != null) {
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    if (!p.isOnline() || !b.getType().isAir() || !Tag.DIRT.isTagged(b.getRelative(BlockFace.DOWN).getType())) return;
                    if (p.getInventory().removeItem(new ItemStack(sapling, 1)).isEmpty()) b.setType(sapling);
                });
            }
        }
    }

    /** 광역 굴착: 흙·모래 종류를 캐면 바라보는 방향에 수직인 3x3을 함께 판다 (웅크리면 한 칸만) */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onShovel(BlockBreakEvent e) {
        Player p = e.getPlayer();
        ItemStack tool = p.getInventory().getItemInMainHand();
        if (Ench.level(tool, "wide_dig") == 0 || p.isSneaking() || BreakGuard.ACTIVE.contains(p.getUniqueId())) return;
        Block center = e.getBlock();
        if (!Tag.MINEABLE_SHOVEL.isTagged(center.getType())) return;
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
        breakLater(p, targets, tool.getType(), x -> Tag.MINEABLE_SHOVEL.isTagged(x.getType())
                && x.getType().getHardness() >= 0 && !(x.getState(false) instanceof org.bukkit.block.TileState));
    }

    /** 다음 틱에 추가 블록을 플레이어가 캔 것처럼 부순다 (내구도는 EnchantEffects.onExtraDamage 가 면제, 보호 구역은 이벤트로 막힘) */
    private void breakLater(Player p, List<Block> blocks, Material held, java.util.function.Predicate<Block> valid) {
        if (blocks.isEmpty()) return;
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!p.isOnline()) return;
            BreakGuard.ACTIVE.add(p.getUniqueId());
            try {
                for (Block x : blocks) {
                    if (p.getInventory().getItemInMainHand().getType() != held) break;
                    if (valid.test(x)) p.breakBlock(x);
                }
            } finally {
                BreakGuard.ACTIVE.remove(p.getUniqueId());
            }
        });
    }

    // ------------------------------------------------------------ 드롭

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onDrop(BlockDropItemEvent e) {
        Player p = e.getPlayer();
        ItemStack tool = p.getInventory().getItemInMainHand();
        Material type = e.getBlockState().getType();
        List<Item> items = e.getItems();
        boolean wasPlaced = placedBreak.remove(e.getBlock().getLocation());
        if (items.isEmpty()) return;
        boolean silk = tool.containsEnchantment(Enchantment.SILK_TOUCH);
        Location at = e.getBlock().getLocation().add(0.5, 0.3, 0.5);

        // 광맥의 축복: 자연 광석이 확률로 하나 더
        int ore = Ench.level(tool, "ore_blessing");
        if (ore > 0 && !wasPlaced && !silk && SkillManager.isOre(type) && chance(ore * 0.12)) {
            ItemStack bonus = items.get(0).getItemStack().clone();
            bonus.setAmount(1);
            EnchantEffects.give(p, at, bonus);
        }

        if (Tag.LOGS.isTagged(type)) {
            // 숲의 축복: 자연 원목이 확률로 하나 더
            int forest = Ench.level(tool, "forest_blessing");
            ItemStack bonus = null;
            if (forest > 0 && !wasPlaced && !silk && chance(forest * 0.12)) {
                bonus = items.get(0).getItemStack().clone();
                bonus.setAmount(1);
            }
            // 자동 제재: 원목이 판자(1개당 4개)로 바로 나온다
            Material planks = planksOf(type);
            if (false /* 자동 제재 폐지 */ && planks != null) {
                for (Item it : items) {
                    ItemStack s = it.getItemStack();
                    if (Tag.LOGS.isTagged(s.getType()) && CustomItems.idOf(s) == null) {
                        it.setItemStack(new ItemStack(planks, Math.min(64, s.getAmount() * 4)));
                    }
                }
                if (bonus != null) bonus = new ItemStack(planks, 4);
            }
            if (bonus != null) EnchantEffects.give(p, at, bonus);
        }

        // 보물 발굴: 흙·모래를 파면 확률로 잡동사니 보물
        int dig = Ench.level(tool, "treasure_dig");
        if (dig > 0 && !silk && DIGGABLE.contains(type) && chance(dig * 0.02)) {
            EnchantEffects.give(p, at, new ItemStack(DIG_LOOT[ThreadLocalRandom.current().nextInt(DIG_LOOT.length)]));
        }
    }

    // ------------------------------------------------------------ 낚시

    @EventHandler(ignoreCancelled = true)
    public void onFish(PlayerFishEvent e) {
        // 바닐라는 물고기·보물·잡동사니 모두 CAUGHT_FISH 로 온다
        if (e.getState() != PlayerFishEvent.State.CAUGHT_FISH) return;
        if (!(e.getCaught() instanceof Item caught)) return;
        Player p = e.getPlayer();
        ItemStack rod = e.getHand() == EquipmentSlot.OFF_HAND ? p.getInventory().getItemInOffHand()
                : p.getInventory().getItemInMainHand();
        boolean reel = Ench.level(rod, "auto_reel") > 0;
        Location at = caught.getLocation();
        ItemStack main = caught.getItemStack();

        {
            // 자동 손질: 대구·연어는 구워진 채로
            if (Ench.level(rod, "auto_cook") > 0) {
                Material cooked = switch (main.getType()) {
                    case COD -> Material.COOKED_COD;
                    case SALMON -> Material.COOKED_SALMON;
                    default -> null;
                };
                if (cooked != null) {
                    main = new ItemStack(cooked, main.getAmount());
                    caught.setItemStack(main);
                }
            }
            // 대어: 물고기가 확률로 한 마리 더 (보물·잡동사니는 복제하지 않는다)
            int big = Ench.level(rod, "big_catch");
            if (big > 0 && FISH.contains(main.getType()) && chance(big * 0.15)) {
                ItemStack extra = main.clone();
                extra.setAmount(1);
                deliver(p, at, extra, reel);
            }
            // 보물 낚시: 확률로 보물 하나
            int treasure = Ench.level(rod, "treasure_fishing");
            if (treasure > 0 && chance(treasure * 0.08)) {
                deliver(p, at, new ItemStack(FISH_LOOT[ThreadLocalRandom.current().nextInt(FISH_LOOT.length)]), reel);
            }
        }
        // 자동 회수: 낚은 것이 바로 인벤토리로
        if (reel) {
            deliver(p, at, main, true);
            caught.remove();
        }
    }

    private static void deliver(Player p, Location at, ItemStack stack, boolean toInventory) {
        if (toInventory) {
            p.getInventory().addItem(stack).values().forEach(r -> p.getWorld().dropItemNaturally(p.getLocation(), r));
        } else {
            EnchantEffects.give(p, at, stack);
        }
    }

    // ------------------------------------------------------------ 나무 종류

    /** 원목 → 같은 종류의 판자 (껍질 벗긴 원목, 나무, 진홍·뒤틀린 줄기 포함) */
    static Material planksOf(Material log) {
        return Material.matchMaterial(speciesOf(log) + "_PLANKS");
    }

    private static Material saplingOf(Material log) {
        String sp = speciesOf(log);
        if (sp.equals("MANGROVE")) return Material.MANGROVE_PROPAGULE;
        return Material.matchMaterial(sp + "_SAPLING");
    }

    private static String speciesOf(Material log) {
        return log.name().replace("STRIPPED_", "").replace("_LOG", "").replace("_WOOD", "")
                .replace("_STEM", "").replace("_HYPHAE", "");
    }
}
