package kr.woodhaven.core;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.GameRule;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

/**
 * 수렵의 섬: 별도 월드 "hunt" (1000x1000). 어부 옆 배의 갑판 구역에 3초 서 있으면 야영지로, 야영지의 귀환선에서는 본섬으로 돌아온다.
 * 좌표·구역은 hunt.yml 에 저장한다. 동물·포획·광맥 시스템은 후속 작업.
 */
final class HuntWorld implements Listener {

    static final String NAME = "hunt";
    private static final int DWELL_TICKS = 60;   // 3초
    private static final int ARRIVE_GRACE_TICKS = 100;

    private record Zone(String world, int x1, int y1, int z1, int x2, int y2, int z2) {
        boolean has(Location l) {
            return l.getWorld() != null && l.getWorld().getName().equals(world)
                    && l.getX() >= x1 && l.getX() < x2 + 1 && l.getY() >= y1 && l.getY() < y2 + 1 && l.getZ() >= z1 && l.getZ() < z2 + 1;
        }
    }

    private final WoodhavenPlugin plugin;
    private final File file;
    private YamlConfiguration cfg;
    World world;
    private Zone mainZone, campZone;
    private Location mainArrive, campArrive;
    private final Map<UUID, Integer> dwell = new HashMap<>();
    private final Map<UUID, Long> grace = new HashMap<>();

    HuntWorld(WoodhavenPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "hunt.yml");
    }

    // ------------------------------------------------------------------ 시작

    void start() {
        load();
        world = Bukkit.getWorld(NAME);
        if (world == null) {
            world = new WorldCreator(NAME).generator(new HuntGen()).environment(World.Environment.NORMAL).createWorld();
        }
        if (world == null) {
            plugin.getLogger().warning("수렵 월드를 만들지 못했습니다");
            return;
        }
        load(); // 좌표의 월드가 열린 뒤에 다시 읽는다 (처음 load()는 hunt 월드가 아직 없어서 null)
        world.setSpawnLocation(HuntGen.CAMP_X, HuntGen.PAD + 1, HuntGen.CAMP_Z);
        world.setGameRule(GameRule.DO_MOB_SPAWNING, false);
        world.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
        world.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
        world.setGameRule(GameRule.KEEP_INVENTORY, true);
        world.setGameRule(GameRule.DO_FIRE_TICK, false);
        world.setGameRule(GameRule.MOB_GRIEFING, false);
        world.setTime(6000);
        world.setStorm(false);
        var border = world.getWorldBorder();
        border.setCenter(0, 0);
        border.setSize(HuntGen.SIZE);
        border.setWarningDistance(16);
        border.setDamageBuffer(2);
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 20L, 10L);
        plugin.getLogger().info("수렵 월드 준비됨 (" + NAME + ", 경계 " + HuntGen.SIZE + "x" + HuntGen.SIZE + ")" + (campZone == null ? " - 야영지 미건설: /wh hunt build camp confirm" : ""));
    }

    /** 마을 광장 배가 닿는 곳 (수렵 섬 이동 화면의 '마을로 돌아가기'). 아직 정하지 않았으면 null */
    Location mainArrive() {
        return mainArrive == null ? null : mainArrive.clone();
    }

    // ------------------------------------------------------------------ 저장·불러오기

    private void load() {
        cfg = YamlConfiguration.loadConfiguration(file);
        mainZone = readZone("main.zone");
        campZone = readZone("camp.zone");
        mainArrive = readLoc("main.arrive");
        campArrive = readLoc("camp.arrive");
    }

    private void save() {
        try {
            cfg.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("hunt.yml 저장 실패: " + ex);
        }
    }

    private Zone readZone(String path) {
        List<Integer> v = cfg.getIntegerList(path + ".box");
        String w = cfg.getString(path + ".world");
        if (v.size() != 6 || w == null) return null;
        return new Zone(w, v.get(0), v.get(1), v.get(2), v.get(3), v.get(4), v.get(5));
    }

    private void writeZone(String path, Zone z) {
        cfg.set(path + ".world", z.world);
        cfg.set(path + ".box", List.of(z.x1, z.y1, z.z1, z.x2, z.y2, z.z2));
    }

    private Location readLoc(String path) {
        String w = cfg.getString(path + ".world");
        World ww = w == null ? null : Bukkit.getWorld(w);
        if (ww == null) return null;
        return new Location(ww, cfg.getDouble(path + ".x"), cfg.getDouble(path + ".y"), cfg.getDouble(path + ".z"),
                (float) cfg.getDouble(path + ".yaw"), 0f);
    }

    private void writeLoc(String path, Location l) {
        cfg.set(path + ".world", l.getWorld().getName());
        cfg.set(path + ".x", l.getX());
        cfg.set(path + ".y", l.getY());
        cfg.set(path + ".z", l.getZ());
        cfg.set(path + ".yaw", l.getYaw());
    }

    // ------------------------------------------------------------------ 왕복 이동

    private void tick() {
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID id = p.getUniqueId();
            Long g = grace.get(id);
            if (g != null) {
                if (now < g) { dwell.remove(id); continue; }
                grace.remove(id);
            }
            Location l = p.getLocation();
            boolean toHunt = mainZone != null && mainZone.has(l) && campArrive != null;
            boolean toMain = campZone != null && campZone.has(l) && mainArrive != null;
            if (!toHunt && !toMain) {
                if (dwell.remove(id) != null) p.sendActionBar(Component.text("출발을 취소했어요", NamedTextColor.GRAY));
                continue;
            }
            int t = dwell.merge(id, 10, Integer::sum);
            if (t < DWELL_TICKS) {
                int left = (DWELL_TICKS - t + 19) / 20;
                p.sendActionBar(Component.text((toHunt ? "수렵의 섬으로 출발" : "본섬으로 귀환") + " " + left + "초 · 갑판 밖으로 나가면 취소", NamedTextColor.AQUA));
                continue;
            }
            dwell.remove(id);
            grace.put(id, now + ARRIVE_GRACE_TICKS * 50L);
            Location to = toHunt ? campArrive : mainArrive;
            p.teleportAsync(to).thenAccept(ok -> {
                if (!ok) return;
                p.playSound(to, Sound.ENTITY_PLAYER_SPLASH_HIGH_SPEED, 0.6f, 1.2f);
                p.sendActionBar(Component.text(toHunt ? "수렵의 섬에 도착했어요" : "본섬으로 돌아왔어요", NamedTextColor.GREEN));
            });
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        dwell.remove(e.getPlayer().getUniqueId());
        grace.remove(e.getPlayer().getUniqueId());
    }

    // ------------------------------------------------------------------ 월드 보호

    private boolean inHunt(Block b) {
        return world != null && b.getWorld().equals(world);
    }

    private boolean admin(Player p) {
        return p.hasPermission("woodhaven.admin") && p.getGameMode() == org.bukkit.GameMode.CREATIVE;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (inHunt(e.getBlock()) && !admin(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (inHunt(e.getBlock()) && !admin(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucket(PlayerBucketEmptyEvent e) {
        if (inHunt(e.getBlock()) && !admin(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent e) {
        if (inHunt(e.getBlock()) && !admin(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onTrample(org.bukkit.event.player.PlayerInteractEvent e) {
        if (e.getAction() == org.bukkit.event.block.Action.PHYSICAL && e.getClickedBlock() != null && inHunt(e.getClickedBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onHangingBreak(org.bukkit.event.hanging.HangingBreakByEntityEvent e) {
        if (world != null && e.getEntity().getWorld().equals(world)
                && !(e.getRemover() instanceof Player p && admin(p))) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onStand(org.bukkit.event.player.PlayerArmorStandManipulateEvent e) {
        if (world != null && e.getRightClicked().getWorld().equals(world) && !admin(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPiston(org.bukkit.event.block.BlockPistonExtendEvent e) {
        if (inHunt(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) {
        if (world != null && e.getLocation().getWorld().equals(world)) e.blockList().clear();
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent e) {
        if (inHunt(e.getBlock())) e.blockList().clear();
    }

    @EventHandler(ignoreCancelled = true)
    public void onBurn(BlockBurnEvent e) {
        if (inHunt(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onIgnite(BlockIgniteEvent e) {
        if (inHunt(e.getBlock()) && (e.getPlayer() == null || !admin(e.getPlayer()))) e.setCancelled(true);
    }

    // ------------------------------------------------------------------ 명령

    void command(CommandSender s, String[] a) {
        String sub = a.length >= 2 ? a[1] : "";
        switch (sub) {
            case "info" -> {
                s.sendMessage("수렵 월드: " + (world == null ? "없음" : world.getName()) + " / 야영지 "
                        + (campZone == null ? "미건설" : "건설됨") + " / 본섬 배 " + (mainZone == null ? "미건설" : "건설됨"));
                if (campArrive != null) s.sendMessage("야영지 도착: " + fmt(campArrive));
                if (mainArrive != null) s.sendMessage("본섬 도착: " + fmt(mainArrive));
            }
            case "go" -> {
                if (!(s instanceof Player p)) { s.sendMessage("플레이어만 쓸 수 있습니다"); return; }
                p.teleportAsync(campArrive != null ? campArrive : HuntGen.campSpawn(world));
            }
            case "home" -> {
                if (!(s instanceof Player p)) { s.sendMessage("플레이어만 쓸 수 있습니다"); return; }
                if (mainArrive == null) { s.sendMessage("본섬 배가 아직 없습니다"); return; }
                p.teleportAsync(mainArrive);
            }
            case "build" -> {
                String what = a.length >= 3 ? a[2] : "";
                boolean confirm = a.length >= 4 && a[3].equals("confirm");
                if (!confirm) {
                    s.sendMessage("야영지/배 범위를 덮어씁니다. /wh hunt build camp|main|cliff confirm");
                    return;
                }
                if (world == null) { s.sendMessage("수렵 월드가 없습니다"); return; }
                if (what.equals("camp")) s.sendMessage(buildCamp());
                else if (what.equals("main")) s.sendMessage(buildMain(null, null));
                else if (what.equals("cliff")) {
                    s.sendMessage(HuntCliff.build(world, cfg));
                    save();
                } else if (what.equals("sites")) {
                    HuntSites.buildAsync(plugin, world, cfg, msg -> { save(); s.sendMessage(msg); plugin.getLogger().info(msg); });
                } else if (what.equals("all")) {
                    s.sendMessage(buildCamp());
                    plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                        s.sendMessage(HuntCliff.build(world, cfg));
                        save();
                        HuntSites.buildAsync(plugin, world, cfg, msg -> { save(); s.sendMessage(msg); plugin.getLogger().info(msg); });
                    }, 40L);
                }
                else s.sendMessage("camp, main, cliff, sites, all");
            }
            case "boat" -> {
                if (a.length < 4) { s.sendMessage("/wh hunt boat <x> <z>  (본섬 물 위에 배를 직접 놓음)"); return; }
                try {
                    s.sendMessage(buildMain(Integer.parseInt(a[2]), Integer.parseInt(a[3])));
                } catch (NumberFormatException ex) {
                    s.sendMessage("좌표는 숫자로");
                }
            }
            default -> s.sendMessage("/wh hunt info | go | home | build camp|main confirm | boat <x> <z>");
        }
    }

    private static String fmt(Location l) {
        return l.getWorld().getName() + " " + l.getBlockX() + " " + l.getBlockY() + " " + l.getBlockZ();
    }

    // ------------------------------------------------------------------ 건설 도구

    private static void put(World w, int x, int y, int z, String data) {
        w.getBlockAt(x, y, z).setBlockData(Bukkit.createBlockData(data), false);
    }

    private static void put(World w, int x, int y, int z, Material m) {
        w.getBlockAt(x, y, z).setType(m, false);
    }

    private static void box(World w, int x1, int y1, int z1, int x2, int y2, int z2, String data) {
        var bd = Bukkit.createBlockData(data);
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++)
            for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++)
                for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++)
                    w.getBlockAt(x, y, z).setBlockData(bd, false);
    }

    private static void sign(World w, int x, int y, int z, String data, String... lines) {
        put(w, x, y, z, data);
        if (w.getBlockAt(x, y, z).getState() instanceof Sign sg) {
            var side = sg.getSide(Side.FRONT);
            for (int i = 0; i < lines.length && i < 4; i++) side.line(i, Component.text(lines[i]));
            sg.update(true, false);
        }
    }

    /** 배 한 척: 가운데 (sx, sz), 갑판 바닥 y=64 (서는 높이 65), 길이 13 (x 방향). gapSide: 부두가 닿는 쪽 (-1=북, +1=남) */
    private static void ship(World w, int sx, int sz, int gapSide, String signTop, String signBottom) {
        box(w, sx - 6, 63, sz - 3, sx + 6, 74, sz + 3, "minecraft:air");
        for (int dx = -6; dx <= 6; dx++) {
            int hw = dx >= 5 ? (dx == 5 ? 1 : 0) : 2;
            for (int dz = -hw; dz <= hw; dz++) {
                int x = sx + dx, z = sz + dz;
                if (Math.abs(dz) <= Math.max(0, hw - 1)) put(w, x, 62, z, "minecraft:dark_oak_planks");
                put(w, x, 63, z, "minecraft:dark_oak_planks");
                put(w, x, 64, z, "minecraft:spruce_planks");
                if (Math.abs(dz) == hw) {
                    put(w, x, 65, z, "minecraft:dark_oak_planks");
                    put(w, x, 66, z, "minecraft:spruce_fence");
                }
            }
        }
        // 부두와 닿는 쪽 난간 틈
        box(w, sx, 65, sz + gapSide * 2, sx, 66, sz + gapSide * 2, "minecraft:air");
        // 탑승 구역 표시
        box(w, sx - 2, 65, sz - 1, sx + 2, 65, sz + 1, "minecraft:air");
        for (int dx = -2; dx <= 2; dx++) for (int dz = -1; dz <= 1; dz++) put(w, sx + dx, 64, sz + dz, "minecraft:blue_terracotta");
        // 돛대와 돛
        for (int y = 65; y <= 73; y++) put(w, sx + 3, y, sz, "minecraft:spruce_log[axis=y]");
        for (int dx = -1; dx <= 5; dx++) for (int y = 68; y <= 72; y++) {
            if (dx == 3) continue; // 돛대 자리
            put(w, sx + dx, y, sz, "minecraft:white_wool");
        }
        put(w, sx + 3, 74, sz, "minecraft:red_wool");
        put(w, sx + 4, 74, sz, "minecraft:red_wool");
        // 등불
        for (int[] p : new int[][] {{-5, -2}, {-5, 2}, {3, -2}, {3, 2}}) {
            if (sz + p[1] == sz + gapSide * 2 && sx + p[0] == sx) continue;
            put(w, sx + p[0], 67, sz + p[1], "minecraft:lantern[hanging=false]");
        }
        sign(w, sx - 3, 65, sz, "minecraft:spruce_sign[rotation=4]", signTop, signBottom, "3초 서 있으면", "출발합니다");
    }

    /** 부두: z 방향으로 x 가운데 px, 너비 3, 널빤지 y=64 */
    private static void pier(World w, int px, int zFrom, int zTo) {
        int lo = Math.min(zFrom, zTo), hi = Math.max(zFrom, zTo);
        for (int z = lo; z <= hi; z++) {
            box(w, px - 1, 65, z, px + 1, 68, z, "minecraft:air");
            for (int dx = -1; dx <= 1; dx++) put(w, px + dx, 64, z, "minecraft:spruce_planks");
            if (z % 4 == 0) {
                for (int dx : new int[] {-1, 1}) {
                    int y = 63;
                    while (y > 20 && !w.getBlockAt(px + dx, y, z).getType().isSolid()) {
                        put(w, px + dx, y, z, "minecraft:stripped_spruce_log[axis=y]");
                        y--;
                    }
                    put(w, px + dx, 65, z, "minecraft:spruce_fence");
                    put(w, px + dx, 66, z, "minecraft:lantern[hanging=false]");
                }
            }
        }
    }

    // ------------------------------------------------------------------ 야영지

    private String buildCamp() {
        World w = world;
        int cx = HuntGen.CAMP_X, cz = HuntGen.CAMP_Z;
        final int G = HuntGen.PAD; // 풀 블록 y
        // 놓을 곳 주변 청크를 먼저 만든다
        for (int x = cx - 70; x <= cx + 70; x += 16) for (int z = cz - 70; z <= cz + 110; z += 16) w.getChunkAt(x >> 4, z >> 4);
        // 남쪽 물가 찾기 (가운데 x 줄을 따라)
        int pierX = cx;
        int waterZ = -1;
        for (int z = cz + 40; z < cz + 200; z++) {
            if (HuntGen.heightAt(pierX, z) < HuntGen.SEA - 1) { waterZ = z; break; }
        }
        if (waterZ < 0) return "야영지 남쪽에서 바다를 찾지 못했습니다";
        // 배가 놓일 자리: 7x13 바닥 전부 수심 3 이상
        int shipZ = waterZ + 6;
        boolean found = false;
        for (; shipZ < waterZ + 60 && !found; shipZ++) {
            boolean ok = true;
            for (int dx = -6; dx <= 6 && ok; dx++) for (int dz = -3; dz <= 3 && ok; dz++)
                if (HuntGen.heightAt(pierX + dx, shipZ + dz) > HuntGen.SEA - 4) ok = false;
            found = ok;
        }
        shipZ--;
        if (!found) return "야영지 남쪽에 배를 놓을 만큼 깊은 바다가 없습니다";
        // 야영지 주변을 평평하게 정리 (지면 위 장애물 제거)
        box(w, cx - 45, G + 1, cz - 50, cx + 45, G + 14, cz + 40, "minecraft:air");

        // 광장: 자갈 원형 바닥과 모닥불
        for (int dx = -7; dx <= 7; dx++) for (int dz = -7; dz <= 7; dz++) {
            double d = Math.sqrt(dx * dx + dz * dz);
            if (d <= 7) put(w, cx + dx, G, cz + dz, d < 3 ? "minecraft:coarse_dirt" : (((dx + dz) & 1) == 0 ? "minecraft:gravel" : "minecraft:dirt_path"));
        }
        put(w, cx, G, cz, "minecraft:cobblestone");
        put(w, cx, G + 1, cz, "minecraft:campfire[lit=true,facing=north]");
        for (int[] s : new int[][] {{-2, 0, 1}, {2, 0, 3}, {0, -2, 2}, {0, 2, 0}}) { // 통나무 의자
            String f = s[2] == 1 ? "east" : s[2] == 3 ? "west" : s[2] == 2 ? "south" : "north";
            put(w, cx + s[0], G + 1, cz + s[1], "minecraft:spruce_stairs[facing=" + f + ",half=bottom]");
        }
        // 텐트 4개
        tent(w, cx - 18, cz + 10, G, "minecraft:white_wool");
        tent(w, cx + 12, cz + 10, G, "minecraft:red_wool");
        tent(w, cx - 18, cz + 22, G, "minecraft:green_wool");
        tent(w, cx + 12, cz + 22, G, "minecraft:white_wool");
        // 관리인 오두막 (북서쪽)
        cabin(w, cx - 30, cz - 16, G);
        // 마구간 (북동쪽)
        stable(w, cx + 16, cz - 16, G);
        // 안내 게시판
        {
            put(w, cx + 8, G + 1, cz - 9, "minecraft:spruce_fence");
            put(w, cx + 8, G + 2, cz - 9, "minecraft:spruce_fence");
            put(w, cx + 12, G + 1, cz - 9, "minecraft:spruce_fence");
            put(w, cx + 12, G + 2, cz - 9, "minecraft:spruce_fence");
            box(w, cx + 8, G + 3, cz - 9, cx + 12, G + 3, cz - 9, "minecraft:spruce_planks");
            for (int x = cx + 9; x <= cx + 11; x++) sign(w, x, G + 2, cz - 8, "minecraft:spruce_wall_sign[facing=south]",
                    x == cx + 9 ? "수렵 안내" : x == cx + 10 ? "서식지를 찾아" : "동물을 만나세요",
                    x == cx + 9 ? "" : x == cx + 10 ? "초원 · 숲 · 산림" : "절벽 · 바다", "", "");
        }
        // 북쪽 오솔길과 목조 출입문 (초원 방향)
        for (int z = cz - 8; z >= cz - 46; z--) {
            for (int dx = -2; dx <= 2; dx++) {
                put(w, cx + dx, G, z, Math.abs(dx) == 2 ? "minecraft:coarse_dirt" : "minecraft:dirt_path");
            }
            if (z % 8 == 0) { put(w, cx - 3, G + 1, z, "minecraft:spruce_fence"); put(w, cx - 3, G + 2, z, "minecraft:lantern[hanging=false]"); }
        }
        int gz = cz - 48;
        for (int dx : new int[] {-3, 3}) for (int y = 1; y <= 5; y++) put(w, cx + dx, G + y, gz, "minecraft:spruce_log[axis=y]");
        box(w, cx - 3, G + 6, gz, cx + 3, G + 6, gz, "minecraft:spruce_log[axis=x]");
        box(w, cx - 2, G + 5, gz, cx + 2, G + 5, gz, "minecraft:spruce_fence");
        put(w, cx, G + 5, gz, "minecraft:lantern[hanging=true]");
        sign(w, cx + 1, G + 4, gz - 1, "minecraft:spruce_wall_sign[facing=north]", "바람 초원", "사슴 서식지 →", "", "");
        // 부두와 귀환선
        pier(w, pierX, cz + 44, shipZ - 3);
        ship(w, pierX, shipZ, -1, "귀환선", "본섬 우드헤이븐");
        // 야영지 구역 표지
        sign(w, pierX + 2, 65, cz + 50, "minecraft:spruce_sign[rotation=0]", "수렵의 섬", "야영지", "귀환은 배 갑판에서", "");

        campZone = new Zone(NAME, pierX - 2, 65, shipZ - 1, pierX + 2, 67, shipZ + 1);
        campArrive = new Location(w, pierX + 0.5, 65, cz + 52.5, 180f, 0f);
        writeZone("camp.zone", campZone);
        writeLoc("camp.arrive", campArrive);
        cfg.set("camp.center", List.of(cx, G, cz));
        cfg.set("camp.ship", List.of(pierX, shipZ));
        save();
        return "야영지를 지었습니다. 도착 " + fmt(campArrive) + " / 귀환 구역 " + shipZ;
    }

    private static void tent(World w, int cx, int cz, int g, String wool) {
        // 5 x 6 A자 텐트: 지붕 높이 4, 앞뒤는 열려 있다
        for (int dx = -2; dx <= 3; dx++) {
            put(w, cx + dx, g + 4, cz, wool);
            for (int s : new int[] {-1, 1}) put(w, cx + dx, g + 3, cz + s, wool);
            for (int s : new int[] {-2, 2}) { put(w, cx + dx, g + 1, cz + s, wool); put(w, cx + dx, g + 2, cz + s, wool); }
        }
        for (int dx : new int[] {-2, 3}) for (int s : new int[] {-1, 1}) put(w, cx + dx, g + 2, cz + s, wool); // 앞뒤 삼각 막음 일부
        put(w, cx + 2, g + 1, cz, "minecraft:red_bed[facing=east,part=foot]");
        put(w, cx + 3, g + 1, cz, "minecraft:red_bed[facing=east,part=head]");
        put(w, cx - 1, g + 1, cz, "minecraft:lantern[hanging=false]");
        put(w, cx - 3, g + 1, cz, "minecraft:spruce_fence");
        put(w, cx - 3, g + 2, cz, "minecraft:lantern[hanging=false]");
    }

    private static void cabin(World w, int cx, int cz, int g) {
        // 7 x 6, 문은 남쪽(광장 쪽)
        for (int dx = -3; dx <= 3; dx++) for (int dz = -2; dz <= 3; dz++) {
            put(w, cx + dx, g, cz + dz, "minecraft:spruce_planks");
            boolean edge = Math.abs(dx) == 3 || dz == -2 || dz == 3;
            for (int y = 1; y <= 3; y++) {
                if (!edge) continue;
                boolean corner = Math.abs(dx) == 3 && (dz == -2 || dz == 3);
                put(w, cx + dx, g + y, cz + dz, corner ? "minecraft:spruce_log[axis=y]" : "minecraft:spruce_planks");
            }
        }
        // 창문과 문
        for (int dx : new int[] {-2, 2}) put(w, cx + dx, g + 2, cz + 3, "minecraft:glass_pane");
        put(w, cx, g + 1, cz + 3, "minecraft:spruce_door[facing=south,half=lower]");
        put(w, cx, g + 2, cz + 3, "minecraft:spruce_door[facing=south,half=upper]");
        for (int dz : new int[] {0, 1}) { put(w, cx - 3, g + 2, cz + dz, "minecraft:glass_pane"); put(w, cx + 3, g + 2, cz + dz, "minecraft:glass_pane"); }
        // 지붕 (남북 경사)
        for (int dx = -4; dx <= 4; dx++) {
            put(w, cx + dx, g + 4, cz - 3, "minecraft:spruce_stairs[facing=south,half=bottom]");
            put(w, cx + dx, g + 4, cz + 4, "minecraft:spruce_stairs[facing=north,half=bottom]");
            put(w, cx + dx, g + 5, cz - 2, "minecraft:spruce_stairs[facing=south,half=bottom]");
            put(w, cx + dx, g + 5, cz + 3, "minecraft:spruce_stairs[facing=north,half=bottom]");
            for (int dz = -1; dz <= 2; dz++) put(w, cx + dx, g + 4, cz + dz, "minecraft:spruce_planks");
            for (int dz = -1; dz <= 2; dz++) put(w, cx + dx, g + 5 + (dz == -1 || dz == 2 ? 0 : 1), cz + dz, dz == -1 || dz == 2 ? "minecraft:spruce_stairs[facing=" + (dz == -1 ? "south" : "north") + ",half=bottom]" : "minecraft:spruce_slab[type=bottom]");
        }
        // 내부 가구와 간판
        put(w, cx - 2, g + 1, cz - 1, "minecraft:crafting_table");
        put(w, cx - 1, g + 1, cz - 1, "minecraft:barrel[facing=up]");
        put(w, cx + 2, g + 1, cz - 1, "minecraft:red_bed[facing=north,part=foot]");
        put(w, cx + 2, g + 1, cz - 2 + 0, "minecraft:red_bed[facing=north,part=head]");
        put(w, cx, g + 3, cz + 1, "minecraft:lantern[hanging=true]");
        sign(w, cx + 2, g + 2, cz + 4, "minecraft:spruce_wall_sign[facing=south]", "수렵 관리인", "", "", "");
    }

    private static void stable(World w, int cx, int cz, int g) {
        for (int dx = -4; dx <= 4; dx++) for (int dz = -2; dz <= 2; dz++) put(w, cx + dx, g, cz + dz, "minecraft:coarse_dirt");
        for (int dx : new int[] {-4, 4}) for (int dz : new int[] {-2, 2}) for (int y = 1; y <= 3; y++) put(w, cx + dx, g + y, cz + dz, "minecraft:spruce_log[axis=y]");
        for (int dx = -4; dx <= 4; dx++) for (int dz = -2; dz <= 2; dz++) put(w, cx + dx, g + 4, cz + dz, "minecraft:spruce_slab[type=bottom]");
        for (int dx = -3; dx <= 3; dx++) { put(w, cx + dx, g + 1, cz - 2, "minecraft:spruce_planks"); put(w, cx + dx, g + 2, cz - 2, "minecraft:spruce_planks"); }
        for (int dz = -1; dz <= 1; dz++) { put(w, cx - 4, g + 1, cz + dz, "minecraft:spruce_fence"); put(w, cx + 4, g + 1, cz + dz, "minecraft:spruce_fence"); }
        put(w, cx - 3, g + 1, cz - 1, "minecraft:hay_block");
        put(w, cx + 3, g + 1, cz - 1, "minecraft:hay_block");
        put(w, cx, g + 1, cz - 1, "minecraft:water_cauldron[level=3]");
        put(w, cx, g + 3, cz + 2, "minecraft:lantern[hanging=true]");
        sign(w, cx, g + 2, cz + 3, "minecraft:spruce_sign[rotation=0]", "마구간", "", "", "");
    }

    // ------------------------------------------------------------------ 본섬 배

    /** 본섬 어부 옆 물 위에 배를 놓는다. sx/sz 가 null 이면 어부 둘레에서 알맞은 물을 찾는다 */
    private String buildMain(Integer sxArg, Integer szArg) {
        World w = Bukkit.getWorld(plugin.getConfig().getString("protection.world", "woodhaven"));
        if (w == null) return "본섬 월드를 찾지 못했습니다";
        int fx = 2069, fz = 465; // 어부 (market.json: 광장 기준점 + [63,1,29])
        int sx, sz;
        if (sxArg != null && szArg != null) {
            sx = sxArg;
            sz = szArg;
            if (!waterFootprint(w, sx, sz)) return "그 자리는 배가 놓일 만큼 물이 넓거나 깊지 않습니다 (수심 3 이상 13x7)";
        } else {
            int[] site = findSite(w, fx, fz);
            if (site == null) return "어부 둘레 100칸 안에 배를 놓을 물이 없습니다. /wh hunt boat <x> <z> 로 직접 정해 주세요";
            sx = site[0];
            sz = site[1];
        }
        // 육지가 가까운 쪽 찾기
        int gapDir = 0, landZ = 0, best = 999;
        for (int dir : new int[] {-1, 1}) {
            for (int d = 3; d < 60; d++) {
                int z = sz + dir * d;
                int top = w.getHighestBlockYAt(sx, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
                Material m = w.getBlockAt(sx, top, z).getType();
                if (m != Material.WATER && top >= 62) {
                    if (d < best) { best = d; gapDir = dir; landZ = z; }
                    break;
                }
            }
        }
        if (gapDir == 0) return "배 근처에서 육지를 찾지 못했습니다";
        ship(w, sx, sz, gapDir, "수렵의 섬", "행 출항선");
        pier(w, sx, sz + gapDir * 3, landZ);
        mainZone = new Zone(w.getName(), sx - 2, 65, sz - 1, sx + 2, 67, sz + 1);
        int midZ = sz + gapDir * Math.max(4, best / 2 + 1);
        mainArrive = new Location(w, sx + 0.5, 65, midZ + 0.5, gapDir < 0 ? 0f : 180f, 0f);
        writeZone("main.zone", mainZone);
        writeLoc("main.arrive", mainArrive);
        cfg.set("main.ship", List.of(sx, sz));
        save();
        return "본섬 배를 놓았습니다: 배 " + sx + "," + sz + " / 도착 " + fmt(mainArrive) + " / 어부와 거리 "
                + (int) Math.hypot(sx - fx, sz - fz);
    }

    private boolean waterFootprint(World w, int sx, int sz) {
        for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                int x = sx + dx, z = sz + dz;
                int top = w.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
                if (top != 62 || w.getBlockAt(x, 62, z).getType() != Material.WATER || w.getBlockAt(x, 60, z).getType() != Material.WATER)
                    return false;
            }
        }
        return true;
    }

    private int[] findSite(World w, int fx, int fz) {
        for (int r = 6; r <= 100; r += 3) {
            for (int dx = -r; dx <= r; dx += 3) {
                for (int dz = -r; dz <= r; dz += 3) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    if (waterFootprint(w, fx + dx, fz + dz)) return new int[] {fx + dx, fz + dz};
                }
            }
        }
        return null;
    }
}
