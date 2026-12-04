package kr.woodhaven.core;

import java.io.File;
import java.io.FileReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/**
 * 월광석 광산의 지하층 해금.
 * 지하 1층은 사냥꾼의 총과 포획총이 모두 +3, 지하 2층은 모두 +6 이상이어야 내려갈 수 있다 (hunt_habitats.json 의 mine.need).
 * 계단 첫 칸(mine.gates)은 실제로는 비어 있고, 아직 못 내려가는 사람에게만 기반암으로 보이게 보내 막는다 (열린 사람은 그냥 걸어 내려간다).
 * 다른 굴로 돌아 들어와도 층 구역(mine.floors) 안에 있으면 광산 입구로 내보낸다.
 * 한 번이라도 도달한 가장 높은 강화 단계를 플레이어에게 남겨, 총을 팔거나 맡겨도 다시 잠기지 않는다.
 */
final class HuntFloors implements Listener {

    private final WoodhavenPlugin plugin;
    private final NamespacedKey bestHunter, bestCapture, openedKey;
    /** 층 → 막는 칸들 */
    private final Map<Integer, List<int[]>> gates = new TreeMap<>();
    /** 막는 칸 → 층 */
    private final Map<Long, Integer> gateAt = new HashMap<>();
    /** 층 → 발 높이 {최소, 최대} 와 칸 기둥 */
    private final Map<Integer, int[]> floorY = new HashMap<>();
    private final Map<Integer, Set<Long>> floorCols = new HashMap<>();
    /** 층 → 필요한 강화 단계 */
    private final Map<Integer, Integer> need = new TreeMap<>();
    private int[] entrance;
    /** 층 → 문 위 이름표 자리, 띄워 둔 이름표 */
    private final Map<Integer, double[]> labelAt = new HashMap<>();
    private final Map<Integer, UUID> labels = new HashMap<>();
    /** 지금 기반암으로 보여 주고 있는 층 */
    private final Map<UUID, Set<Integer>> shown = new HashMap<>();
    private final Map<UUID, Integer> opened = new HashMap<>();
    private final Map<UUID, Long> warned = new HashMap<>();
    private final BlockData bedrock = Bukkit.createBlockData(Material.BEDROCK);

    HuntFloors(WoodhavenPlugin plugin) {
        this.plugin = plugin;
        bestHunter = new NamespacedKey(plugin, "hunt_best_hunter");
        bestCapture = new NamespacedKey(plugin, "hunt_best_capture");
        openedKey = new NamespacedKey(plugin, "hunt_floor_open");
        load();
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 40L, 10L);
    }

    int load() {
        gates.clear();
        gateAt.clear();
        floorY.clear();
        floorCols.clear();
        need.clear();
        entrance = null;
        labelAt.clear();
        for (UUID u : labels.values()) {
            org.bukkit.entity.Entity e = Bukkit.getEntity(u);
            if (e != null) e.remove();
        }
        labels.clear();
        File f = new File(plugin.getDataFolder(), "hunt_habitats.json");
        if (!f.exists()) return 0;
        try (Reader r = new FileReader(f, StandardCharsets.UTF_8)) {
            JsonObject root = JsonParser.parseReader(r).getAsJsonObject();
            if (!root.has("mine")) return 0;
            JsonObject m = root.getAsJsonObject("mine");
            JsonArray en = m.getAsJsonArray("entrance");
            entrance = new int[] {en.get(0).getAsInt(), en.get(1).getAsInt(), en.get(2).getAsInt()};
            if (m.has("need")) for (Map.Entry<String, JsonElement> e : m.getAsJsonObject("need").entrySet()) need.put(Integer.parseInt(e.getKey()), e.getValue().getAsInt());
            if (m.has("gates")) for (JsonElement ge : m.getAsJsonArray("gates")) {
                JsonObject g = ge.getAsJsonObject();
                int floor = g.get("floor").getAsInt();
                List<int[]> cells = new ArrayList<>();
                for (JsonElement c : g.getAsJsonArray("cells")) {
                    JsonArray a = c.getAsJsonArray();
                    int[] p = {a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()};
                    cells.add(p);
                    gateAt.put(key(p[0], p[1], p[2]), floor);
                }
                if (!cells.isEmpty()) gates.put(floor, cells);
                if (g.has("label")) {
                    JsonArray a = g.getAsJsonArray("label");
                    labelAt.put(floor, new double[] {a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble()});
                }
            }
            if (m.has("floors")) for (JsonElement fe : m.getAsJsonArray("floors")) {
                JsonObject o = fe.getAsJsonObject();
                int floor = o.get("floor").getAsInt();
                floorY.put(floor, new int[] {o.get("ymin").getAsInt(), o.get("ymax").getAsInt()});
                Set<Long> cols = new HashSet<>();
                for (JsonElement c : o.getAsJsonArray("cols")) cols.add(key(c.getAsJsonArray().get(0).getAsInt(), 0, c.getAsJsonArray().get(1).getAsInt()));
                floorCols.put(floor, cols);
            }
        } catch (Exception ex) {
            plugin.getLogger().warning("hunt_habitats.json 광산 층 읽기 실패: " + ex);
        }
        return gates.size();
    }

    private static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }

    // ------------------------------------------------------------ 해금 상태

    /** 들고 있는 총의 강화 단계로 최고 기록을 올리고, 열린 가장 깊은 층을 돌려준다 */
    private int refresh(Player p) {
        PersistentDataContainer pdc = p.getPersistentDataContainer();
        int hg = pdc.getOrDefault(bestHunter, PersistentDataType.INTEGER, 0), cg = pdc.getOrDefault(bestCapture, PersistentDataType.INTEGER, 0);
        int hg0 = hg, cg0 = cg;
        for (ItemStack it : p.getInventory().getContents()) {
            String id = CustomItems.idOf(it);
            if ("hunter_gun".equals(id)) hg = Math.max(hg, Enhance.level(it));
            else if ("capture_gun".equals(id)) cg = Math.max(cg, plugin.huntGear.level(it));
        }
        if (hg != hg0) pdc.set(bestHunter, PersistentDataType.INTEGER, hg);
        if (cg != cg0) pdc.set(bestCapture, PersistentDataType.INTEGER, cg);
        int open = 0;
        for (Map.Entry<Integer, Integer> e : need.entrySet()) if (Math.min(hg, cg) >= e.getValue()) open = Math.max(open, e.getKey());
        int was = pdc.getOrDefault(openedKey, PersistentDataType.INTEGER, 0);
        if (open > was) {
            pdc.set(openedKey, PersistentDataType.INTEGER, open);
            p.sendMessage(Component.text("[수렵] 월광석 광산 지하 " + open + "층이 열렸어요! 더 깊은 층일수록 광맥이 넓고 촘촘해요.", NamedTextColor.AQUA));
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1.2f);
        }
        opened.put(p.getUniqueId(), open);
        return open;
    }

    /** 관리자용: 최고 기록을 바로 정한다 (테스트) */
    void setBest(Player p, int lv) {
        PersistentDataContainer pdc = p.getPersistentDataContainer();
        pdc.set(bestHunter, PersistentDataType.INTEGER, lv);
        pdc.set(bestCapture, PersistentDataType.INTEGER, lv);
        pdc.set(openedKey, PersistentDataType.INTEGER, 0);
        refresh(p);
    }

    private String needText(Player p, int floor) {
        PersistentDataContainer pdc = p.getPersistentDataContainer();
        return "지하 " + floor + "층은 사냥꾼의 총과 포획총을 모두 +" + need.getOrDefault(floor, 0) + " 강화해야 열려요 (지금 사냥꾼의 총 +"
                + pdc.getOrDefault(bestHunter, PersistentDataType.INTEGER, 0) + " · 포획총 +" + pdc.getOrDefault(bestCapture, PersistentDataType.INTEGER, 0) + ")";
    }

    private void warn(Player p, String msg) {
        long now = System.currentTimeMillis();
        if (now < warned.getOrDefault(p.getUniqueId(), 0L)) return;
        warned.put(p.getUniqueId(), now + 2500);
        p.sendActionBar(Component.text(msg, NamedTextColor.RED));
    }

    // ------------------------------------------------------------ 막기

    /** 0.5초마다: 잠긴 사람 근처 계단 문을 기반암으로 다시 보내고(청크를 다시 받으면 사라지므로), 열린 사람에게는 원래 블록을 돌려준다 */
    private void tick() {
        World w = Bukkit.getWorld(HuntLife.WORLD);
        if (w == null || (gates.isEmpty() && floorY.isEmpty())) return;
        if (!w.getPlayers().isEmpty()) signs(w);
        for (Player p : w.getPlayers()) {
            int open = refresh(p);
            Set<Integer> s = shown.computeIfAbsent(p.getUniqueId(), k -> new HashSet<>());
            Location at = p.getLocation();
            for (Map.Entry<Integer, List<int[]>> g : gates.entrySet()) {
                int floor = g.getKey();
                int[] c = g.getValue().get(g.getValue().size() / 2);
                double d2 = sq(at.getX() - c[0] - 0.5) + sq(at.getY() - c[1]) + sq(at.getZ() - c[2] - 0.5);
                if (open < floor && d2 < 32 * 32) {
                    for (int[] q : g.getValue()) p.sendBlockChange(new Location(w, q[0], q[1], q[2]), bedrock);
                    s.add(floor);
                    if (d2 < 3.5 * 3.5) warn(p, needText(p, floor));
                } else if (s.remove(floor) && w.isChunkLoaded(c[0] >> 4, c[2] >> 4)) { // 청크가 내려갔으면 다시 받을 때 원래 블록이 온다
                    for (int[] q : g.getValue()) p.sendBlockChange(new Location(w, q[0], q[1], q[2]), w.getBlockAt(q[0], q[1], q[2]).getBlockData());
                }
            }
            int in = floorOf(at);
            if (in > open && entrance != null) {
                p.teleport(new Location(w, entrance[0] + 4.5, entrance[1], entrance[2] + 0.5, 90f, 0f));
                p.sendMessage(Component.text("[수렵] " + needText(p, in), NamedTextColor.RED));
            }
        }
    }

    /** 문 위 이름표: 청크가 로드돼 있는데 없으면 띄운다 (저장하지 않아 청크가 내려가면 같이 사라진다) */
    private void signs(World w) {
        for (Map.Entry<Integer, double[]> e : labelAt.entrySet()) {
            int floor = e.getKey();
            double[] l = e.getValue();
            if (!w.isChunkLoaded((int) Math.floor(l[0]) >> 4, (int) Math.floor(l[2]) >> 4)) {
                labels.remove(floor);
                continue;
            }
            UUID u = labels.get(floor);
            org.bukkit.entity.Entity old = u == null ? null : Bukkit.getEntity(u);
            if (old != null && old.isValid()) continue;
            Component text = Component.text("⛏ 지하 " + floor + "층 입구", NamedTextColor.AQUA, net.kyori.adventure.text.format.TextDecoration.BOLD)
                    .append(Component.newline())
                    .append(Component.text("사냥꾼의 총 · 포획총 모두 +" + need.getOrDefault(floor, 0) + " 이상", NamedTextColor.GRAY)
                            .decoration(net.kyori.adventure.text.format.TextDecoration.BOLD, false));
            org.bukkit.entity.TextDisplay d = w.spawn(new Location(w, l[0], l[1], l[2]), org.bukkit.entity.TextDisplay.class, it -> {
                it.text(text);
                it.setBillboard(org.bukkit.entity.Display.Billboard.CENTER);
                it.setPersistent(false);
                it.setBrightness(new org.bukkit.entity.Display.Brightness(15, 15));
                it.setBackgroundColor(org.bukkit.Color.fromARGB(110, 10, 20, 30));
                it.setViewRange(0.4f);
            });
            labels.put(floor, d.getUniqueId());
        }
    }

    private static double sq(double v) {
        return v * v;
    }

    /** 이 자리가 속한 지하층 (아니면 0) */
    private int floorOf(Location l) {
        int x = l.getBlockX(), y = l.getBlockY(), z = l.getBlockZ();
        long col = key(x, 0, z);
        for (Map.Entry<Integer, int[]> e : floorY.entrySet()) {
            int[] yr = e.getValue();
            if (y >= yr[0] && y <= yr[1] && floorCols.getOrDefault(e.getKey(), Set.of()).contains(col)) return e.getKey();
        }
        return 0;
    }

    /** 보이는 기반암을 뚫고 지나가려 해도 (클라이언트가 블록을 아직 못 받았을 때) 막는다 */
    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (gateAt.isEmpty() || !e.hasChangedBlock() || !e.getTo().getWorld().getName().equals(HuntLife.WORLD)) return;
        Location to = e.getTo();
        int x = to.getBlockX(), y = to.getBlockY(), z = to.getBlockZ();
        Integer floor = gateAt.get(key(x, y, z));
        if (floor == null) floor = gateAt.get(key(x, y + 1, z));
        if (floor == null) return;
        if (opened.getOrDefault(e.getPlayer().getUniqueId(), 0) >= floor) return;
        e.setCancelled(true);
        warn(e.getPlayer(), needText(e.getPlayer(), floor));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID u = e.getPlayer().getUniqueId();
        shown.remove(u);
        opened.remove(u);
        warned.remove(u);
    }
}
