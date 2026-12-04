package kr.woodhaven.core;

import java.util.List;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerInteractEvent;

/** 스폰 광장 보호: 플레이어 파괴/설치, 폭발, 불, 엔더맨, 바깥에서 흘러드는 액체, 피스톤을 막는다. */
final class SpawnProtection implements Listener {

    private final String world;
    private final int[] min = new int[3], max = new int[3];
    /** 보호 구역 바깥으로 이만큼 더 몬스터가 자연 스폰되지 않는다 */
    private final int noMonsterMargin;

    SpawnProtection(ConfigurationSection cfg) {
        world = cfg.getString("world", "woodhaven");
        List<Integer> a = cfg.getIntegerList("min"), b = cfg.getIntegerList("max");
        for (int i = 0; i < 3; i++) {
            min[i] = Math.min(a.get(i), b.get(i));
            max[i] = Math.max(a.get(i), b.get(i));
        }
        noMonsterMargin = cfg.getInt("no-monster-margin", 24);
    }

    /** 몬스터 자연 스폰을 막는다 (스폰알·명령어·스포너 블록은 그대로) */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onMobSpawn(org.bukkit.event.entity.CreatureSpawnEvent e) {
        if (!(e.getEntity() instanceof org.bukkit.entity.Enemy)) return;
        switch (e.getSpawnReason()) {
            case SPAWNER_EGG, COMMAND, CUSTOM, SPAWNER, TRIAL_SPAWNER, BUILD_WITHER, BUILD_IRONGOLEM -> {
                return;
            }
            default -> { }
        }
        Block b = e.getLocation().getBlock();
        int m = noMonsterMargin;
        if (b.getWorld().getName().equals(world)
                && b.getX() >= min[0] - m && b.getX() <= max[0] + m
                && b.getZ() >= min[2] - m && b.getZ() <= max[2] + m) {
            e.setCancelled(true);
        }
    }

    boolean inside(Block b) {
        return b.getWorld().getName().equals(world)
                && b.getX() >= min[0] && b.getX() <= max[0]
                && b.getY() >= min[1] && b.getY() <= max[1]
                && b.getZ() >= min[2] && b.getZ() <= max[2];
    }

    private static boolean bypass(Player p) {
        return p != null && p.hasPermission("woodhaven.admin") && p.getGameMode() == GameMode.CREATIVE;
    }

    private void deny(Player p, Block b, Cancellable e) {
        if (inside(b) && !bypass(p)) {
            e.setCancelled(true);
            if (p != null) {
                p.sendActionBar(Component.text("스폰 광장은 보호 구역입니다", NamedTextColor.RED));
            }
        }
    }

    /** 보호 구역에서도 누구나 놓고 부술 수 있는 블록: 엔더 상자, 셜커 상자 (짐 정리·보관용) */
    private static boolean portable(Material m) {
        return m == Material.ENDER_CHEST || org.bukkit.Tag.SHULKER_BOXES.isTagged(m);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (portable(e.getBlock().getType())) return;
        deny(e.getPlayer(), e.getBlock(), e);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        // 빈 칸(공기)에 놓을 때만: 풀·꽃 같은 광장 장식을 덮어쓰지 못하게
        if (portable(e.getBlockPlaced().getType()) && e.getBlockReplacedState().getType().isAir()) return;
        deny(e.getPlayer(), e.getBlockPlaced(), e);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent e) {
        deny(e.getPlayer(), e.getBlock(), e);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent e) {
        deny(e.getPlayer(), e.getBlock(), e);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onIgnite(BlockIgniteEvent e) {
        if (inside(e.getBlock()) && !bypass(e.getPlayer())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBurn(BlockBurnEvent e) {
        if (inside(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onSpread(BlockSpreadEvent e) {
        if (inside(e.getBlock()) && e.getSource().getType() == Material.FIRE) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent e) {
        e.blockList().removeIf(this::inside);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent e) {
        e.blockList().removeIf(this::inside);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEntityChange(EntityChangeBlockEvent e) {
        // 엔더맨, 파괴수, 좀벌레, 떨어지는 모래·자갈 등 (플레이어 행동은 다른 이벤트에서 처리)
        if (inside(e.getBlock()) && !(e.getEntity() instanceof Player)) {
            // 모루는 관리자가 공중에 놓으면 떨어져야 한다 (모래·자갈이 무너지는 것만 막는다)
            if (e.getEntity() instanceof org.bukkit.entity.FallingBlock fb
                    && fb.getBlockData().getMaterial().name().endsWith("ANVIL")) {
                return;
            }
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onFlow(BlockFromToEvent e) {
        if (inside(e.getToBlock()) && !inside(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent e) {
        if (inside(e.getBlock()) || e.getBlocks().stream().anyMatch(b -> inside(b) || inside(b.getRelative(e.getDirection())))) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent e) {
        if (inside(e.getBlock()) || e.getBlocks().stream().anyMatch(this::inside)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHanging(HangingBreakEvent e) {
        if (inside(e.getEntity().getLocation().getBlock())) {
            if (e instanceof org.bukkit.event.hanging.HangingBreakByEntityEvent by && by.getRemover() instanceof Player p
                    && bypass(p)) {
                return;
            }
            e.setCancelled(true);
        }
    }

    private static final java.util.Set<Material> TILLABLE = java.util.EnumSet.of(Material.GRASS_BLOCK, Material.DIRT,
            Material.COARSE_DIRT, Material.ROOTED_DIRT, Material.DIRT_PATH, Material.PODZOL, Material.MYCELIUM);

    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(PlayerInteractEvent e) {
        Block b = e.getClickedBlock();
        if (b == null || !inside(b)) return;
        if (e.getAction() == Action.PHYSICAL && b.getType() == Material.FARMLAND) {
            e.setCancelled(true); // 밭 밟기
            return;
        }
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || bypass(e.getPlayer()) || e.getItem() == null) return;
        String tool = e.getItem().getType().name();
        // 도끼로 껍질 벗기기, 괭이로 밭 갈기, 삽으로 길 만들기 (도구를 든 채 문·통 여는 것은 그대로 허용)
        if ((tool.endsWith("_AXE") && org.bukkit.Tag.LOGS.isTagged(b.getType()))
                || ((tool.endsWith("_HOE") || tool.endsWith("_SHOVEL")) && TILLABLE.contains(b.getType()))) {
            e.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
            e.getPlayer().sendActionBar(Component.text("스폰 광장은 보호 구역입니다", NamedTextColor.RED));
        }
    }

    /** 스킬 등 플러그인 동작에서 쓰는 검사: 이 블록을 이 플레이어가 바꿔도 되는가 */
    boolean mayModify(Player p, Block b) {
        return !inside(b) || bypass(p);
    }
}
