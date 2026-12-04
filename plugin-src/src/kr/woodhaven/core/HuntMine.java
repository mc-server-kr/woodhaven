package kr.woodhaven.core;

import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.inventory.ItemStack;

/**
 * 수렵 섬(hunt_reborn) 지형 보호와 월광석 광맥.
 * 섬의 블록은 부수거나 놓을 수 없고(관리자 크리에이티브 제외), hunt_habitats.json 의 "mine.veins" 에 적힌 광맥 칸만 곡괭이로 캘 수 있다.
 * 캐면 월광석(moonstone)이 나오고 그 칸은 기반암(고갈)으로 바뀌었다가 REGROW_MS 뒤에 다시 광석이 된다 (hunt_mine.yml 에 남겨 재시작에도 이어진다).
 * 플레이어가 놓은 블록은 광맥이 될 수 없다 (놓는 것 자체를 막는다).
 */
final class HuntMine implements Listener {

    static final long REGROW_MS = 20 * 60 * 1000L;
    private static final Material SPENT = Material.BEDROCK;

    private final WoodhavenPlugin plugin;
    private final File file;
    private final Set<Long> veins = new HashSet<>();
    private Material ore = Material.DEEPSLATE_DIAMOND_ORE;
    /** 고갈된 칸 → 다시 차오르는 시각 */
    private final Map<Long, Long> spent = new HashMap<>();
    private final Map<UUID, Long> warned = new HashMap<>();
    /** 광맥 칸 → 겹쳐 놓은 월광석 광석 모양 (리소스팩 woodhaven:moonstone_ore, 바닐라 광석 블록을 덮는다) */
    private final Map<Long, UUID> shells = new HashMap<>();

    HuntMine(WoodhavenPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "hunt_mine.yml");
        load();
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        for (String k : y.getKeys(false)) {
            try {
                spent.put(Long.parseLong(k), y.getLong(k));
            } catch (NumberFormatException ignored) { }
        }
        Bukkit.getScheduler().runTaskTimer(plugin, this::regrow, 200L, 200L);
        Bukkit.getScheduler().runTaskTimer(plugin, this::dress, 60L, 60L);
    }

    int load() {
        veins.clear();
        File f = new File(plugin.getDataFolder(), "hunt_habitats.json");
        if (!f.exists()) return 0;
        try (Reader r = new FileReader(f, StandardCharsets.UTF_8)) {
            JsonObject root = JsonParser.parseReader(r).getAsJsonObject();
            if (!root.has("mine")) return 0;
            JsonObject m = root.getAsJsonObject("mine");
            Material o = Material.matchMaterial(m.get("ore").getAsString());
            if (o != null) ore = o;
            for (JsonElement e : m.getAsJsonArray("veins")) {
                JsonArray a = e.getAsJsonArray();
                veins.add(key(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()));
            }
        } catch (Exception ex) {
            plugin.getLogger().warning("hunt_habitats.json 광맥 읽기 실패: " + ex);
        }
        return veins.size();
    }

    int veinCount() {
        return veins.size();
    }

    private static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }

    private static int kx(long k) {
        return (int) (k >> 38) << 6 >> 6;
    }

    private static int kz(long k) {
        return (int) ((k >> 12) & 0x3FFFFFF) << 6 >> 6;
    }

    private static int ky(long k) {
        return (int) (k & 0xFFF) << 20 >> 20;
    }

    private static boolean inHunt(Block b) {
        return b.getWorld().getName().equals(HuntLife.WORLD);
    }

    private static boolean admin(Player p) {
        return p.hasPermission("woodhaven.admin") && p.getGameMode() == org.bukkit.GameMode.CREATIVE;
    }

    private void warn(Player p, String msg) {
        long now = System.currentTimeMillis();
        if (now < warned.getOrDefault(p.getUniqueId(), 0L)) return;
        warned.put(p.getUniqueId(), now + 2500);
        p.sendActionBar(Component.text(msg, NamedTextColor.RED));
    }

    // ------------------------------------------------------------ 캐기

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Block b = e.getBlock();
        if (!inHunt(b) || admin(e.getPlayer())) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        long k = key(b.getX(), b.getY(), b.getZ());
        if (!veins.contains(k)) {
            warn(p, "수렵 섬의 지형은 부술 수 없어요 (월광석 광맥만 캘 수 있어요)");
            return;
        }
        if (b.getType() != ore) {
            warnSpent(p, k);
            return;
        }
        ItemStack tool = p.getInventory().getItemInMainHand();
        if (!Tag.ITEMS_PICKAXES.isTagged(tool.getType())) {
            warn(p, "월광석은 곡괭이로 캘 수 있어요");
            return;
        }
        b.setType(SPENT, false);
        unshell(k);
        spent.put(k, System.currentTimeMillis() + REGROW_MS);
        save();
        int n = 1 + (ThreadLocalRandom.current().nextDouble() < 0.35 ? 1 : 0);
        Location at = b.getLocation().add(0.5, 0.5, 0.5);
        for (ItemStack left : p.getInventory().addItem(CustomItems.create("moonstone", n)).values()) b.getWorld().dropItemNaturally(at, left);
        b.getWorld().spawnParticle(Particle.END_ROD, at, 12, 0.3, 0.3, 0.3, 0.03);
        b.getWorld().playSound(at, Sound.BLOCK_AMETHYST_BLOCK_BREAK, 1f, 1.2f);
        p.giveExp(3);
        p.sendActionBar(Component.text("월광석 +" + n + "  (이 광맥은 " + REGROW_MS / 60000 + "분 뒤 다시 차올라요)", NamedTextColor.AQUA));
    }

    /** 기반암은 부수기 이벤트가 오지 않으니, 때리기 시작할 때 남은 시간을 알려 준다 */
    @EventHandler(ignoreCancelled = true)
    public void onDamage(org.bukkit.event.block.BlockDamageEvent e) {
        Block b = e.getBlock();
        if (inHunt(b) && b.getType() == SPENT && veins.contains(key(b.getX(), b.getY(), b.getZ()))) warnSpent(e.getPlayer(), key(b.getX(), b.getY(), b.getZ()));
    }

    private void warnSpent(Player p, long k) {
        long left = spent.getOrDefault(k, 0L) - System.currentTimeMillis();
        warn(p, "다 캔 광맥이에요" + (left > 0 ? " · " + (left / 60000 + 1) + "분 뒤에 다시 차올라요" : ""));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (inHunt(e.getBlock()) && !admin(e.getPlayer())) {
            e.setCancelled(true);
            warn(e.getPlayer(), "수렵 섬에는 블록을 놓을 수 없어요");
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucket(PlayerBucketEmptyEvent e) {
        if (inHunt(e.getBlock()) && !admin(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent e) {
        if (inHunt(e.getBlock()) && !admin(e.getPlayer())) e.setCancelled(true);
    }

    // ------------------------------------------------------------ 광석 겉모양

    /** 3초마다: 로드된 광맥 칸 중 광석인데 겉모양이 없으면 놓고, 고갈됐는데 남아 있으면 치운다 (디스플레이는 저장하지 않아 청크가 내려가면 같이 사라진다) */
    private void dress() {
        World w = Bukkit.getWorld(HuntLife.WORLD);
        if (w == null || w.getPlayers().isEmpty()) return;
        for (long k : veins) {
            int x = kx(k), y = ky(k), z = kz(k);
            if (!w.isChunkLoaded(x >> 4, z >> 4)) {
                shells.remove(k);
                continue;
            }
            UUID u = shells.get(k);
            org.bukkit.entity.Entity e = u == null ? null : Bukkit.getEntity(u);
            boolean isOre = w.getBlockAt(x, y, z).getType() == ore;
            if (isOre && (e == null || !e.isValid())) {
                shell(w, k);
            } else if (!isOre && e != null) {
                unshell(k);
            }
        }
    }

    private void shell(World w, long k) {
        int x = kx(k), y = ky(k), z = kz(k);
        ItemStack look = new ItemStack(Material.PAPER);
        var meta = look.getItemMeta();
        meta.setItemModel(new org.bukkit.NamespacedKey("woodhaven", "moonstone_ore"));
        look.setItemMeta(meta);
        org.bukkit.entity.ItemDisplay d = w.spawn(new Location(w, x + 0.5, y + 0.5, z + 0.5), org.bukkit.entity.ItemDisplay.class, it -> {
            it.setItemStack(look);
            it.setItemDisplayTransform(org.bukkit.entity.ItemDisplay.ItemDisplayTransform.NONE);
            it.setPersistent(false);
            it.setBrightness(new org.bukkit.entity.Display.Brightness(11, 11)); // 어두운 굴에서도 결정이 보이게
            it.setViewRange(0.5f);
        });
        shells.put(k, d.getUniqueId());
    }

    private void unshell(long k) {
        UUID u = shells.remove(k);
        org.bukkit.entity.Entity e = u == null ? null : Bukkit.getEntity(u);
        if (e != null) e.remove();
    }

    // ------------------------------------------------------------ 다시 차오르기

    private void regrow() {
        World w = Bukkit.getWorld(HuntLife.WORLD);
        if (w == null || spent.isEmpty()) return;
        long now = System.currentTimeMillis();
        boolean changed = false;
        Iterator<Map.Entry<Long, Long>> it = spent.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Long, Long> en = it.next();
            if (en.getValue() > now) continue;
            long k = en.getKey();
            int x = kx(k), y = ky(k), z = kz(k);
            if (!w.isChunkLoaded(x >> 4, z >> 4)) continue; // 아무도 없는 곳은 누가 왔을 때 채운다
            Block b = w.getBlockAt(x, y, z);
            if (veins.contains(k) && b.getType() != ore) { // 리로드로 광맥에서 빠진 칸은 건드리지 않는다 // 기반암 (예전 판에서 고갈된 깊은 판암 조약돌도)
                b.setType(ore, false);
                unshell(k);
                shell(w, k); // 겉모양도 바로 (3초 주기를 기다리지 않게)
                w.spawnParticle(Particle.END_ROD, b.getLocation().add(0.5, 0.5, 0.5), 6, 0.3, 0.3, 0.3, 0.01);
            }
            it.remove();
            changed = true;
        }
        if (changed) save();
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<Long, Long> en : spent.entrySet()) y.set(String.valueOf(en.getKey()), en.getValue());
        try {
            y.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("hunt_mine.yml 저장 실패: " + ex);
        }
    }
}
