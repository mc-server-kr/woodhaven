package kr.woodhaven.core;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.kyori.adventure.text.format.NamedTextColor;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/**
 * 설치형 제작대: 아이템 key_table(열쇠 제작대) · enhance_table(강화대)을 들고 바닥에 우클릭하면 그 자리에 모델과 클릭 판정이 세워진다.
 * 설치한 곳은 plugins/WoodhavenCore/tables.yml 에 저장되어 서버가 켜질 때마다 다시 세워진다.
 * 회수: 빈 손으로 Shift+우클릭 (설치한 사람이나 관리자).
 */
final class PlacedTables implements Listener {

    record Entry(String world, int x, int y, int z, String kind, float yaw, String owner) {}

    private final WoodhavenPlugin plugin;
    private final Boss boss;
    private final List<Entry> entries = new ArrayList<>();

    PlacedTables(WoodhavenPlugin plugin, Boss boss) {
        this.plugin = plugin;
        this.boss = boss;
        load();
    }

    private File file() {
        return new File(plugin.getDataFolder(), "tables.yml");
    }

    private void load() {
        entries.clear();
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file());
        for (Map<?, ?> m : y.getMapList("tables")) {
            try {
                entries.add(new Entry(String.valueOf(m.get("world")), ((Number) m.get("x")).intValue(), ((Number) m.get("y")).intValue(),
                        ((Number) m.get("z")).intValue(), String.valueOf(m.get("kind")), ((Number) m.get("yaw")).floatValue(),
                        String.valueOf(m.get("owner"))));
            } catch (RuntimeException e) {
                plugin.getLogger().warning("tables.yml 항목을 건너뜀: " + m);
            }
        }
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        List<Map<String, Object>> out = new ArrayList<>();
        for (Entry e : entries) {
            out.add(Map.of("world", e.world(), "x", e.x(), "y", e.y(), "z", e.z(), "kind", e.kind(), "yaw", e.yaw(), "owner", e.owner()));
        }
        y.set("tables", out);
        try {
            y.save(file());
        } catch (IOException ex) {
            plugin.getLogger().warning("tables.yml 저장 실패: " + ex);
        }
    }

    /** 설치 아이템 id → 종류 */
    private static final Map<String, String> KIND_OF = Map.of("key_table", "key", "enhance_table", "enhance",
            "capture_table", "capture", "hunt_upgrade_table", "hunt_upgrade");
    /** 종류 → 모델 (콜론이 있으면 아직 전용 모델이 없어 바닐라 블록 모양) */
    private static final Map<String, String> MODEL_OF = Map.of("key", "key_crafting_table", "enhance", "weapon_upgrade_table",
            "capture", "capture_table", "hunt_upgrade", "hunt_upgrade_table");
    private static final Map<String, String> NAME_OF = Map.of("key", "열쇠 제작대", "enhance", "강화대",
            "capture", "포획총 제작대", "hunt_upgrade", "포획총 강화대");

    static String itemId(String kind) {
        for (Map.Entry<String, String> en : KIND_OF.entrySet()) if (en.getValue().equals(kind)) return en.getKey();
        return "enhance_table";
    }

    /** 저장된 제작대가 모두 서 있게 한다 (모델과 클릭 판정은 저장되지 않는 엔티티라서 다시 세운다) */
    void ensureAll() {
        for (Entry e : entries) {
            World w = Bukkit.getWorld(e.world());
            if (w == null || !w.isChunkLoaded(e.x() >> 4, e.z() >> 4)) continue;
            boss.progress.ensureAt(new Location(w, e.x() + 0.5, e.y(), e.z() + 0.5), MODEL_OF.getOrDefault(e.kind(), "weapon_upgrade_table"),
                    e.kind(), e.yaw());
        }
    }

    // ------------------------------------------------------------ 설치

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlace(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getClickedBlock() == null) return;
        Player p = e.getPlayer();
        ItemStack hand = p.getInventory().getItemInMainHand();
        String id = CustomItems.idOf(hand);
        if (id == null || !KIND_OF.containsKey(id)) return;
        e.setUseInteractedBlock(Event.Result.DENY);
        e.setUseItemInHand(Event.Result.DENY);
        Block clicked = e.getClickedBlock();
        BlockFace face = e.getBlockFace();
        Block at = clicked.getRelative(face);
        if (!at.getType().isAir() || !at.getRelative(BlockFace.UP).getType().isAir() || !at.getRelative(BlockFace.DOWN).getType().isSolid()) {
            Boss.msg(p, "여기에는 설치할 수 없어요 (바닥이 평평하고 위가 비어 있어야 해요)", NamedTextColor.RED);
            return;
        }
        for (var near : at.getWorld().getNearbyEntities(at.getLocation().add(0.5, 0, 0.5), 2.2, 3, 2.2)) {
            if (boss.progress.isProp(near)) { // 제작대끼리 겹치면 클릭이 엉뚱한 쪽으로 간다
                Boss.msg(p, "다른 제작대와 너무 가까워요 (2칸 이상 띄워 주세요)", NamedTextColor.RED);
                return;
            }
        }
        String kind = KIND_OF.get(id);
        float yaw = Math.round(p.getLocation().getYaw() / 90f) * 90f;
        Entry entry = new Entry(at.getWorld().getName(), at.getX(), at.getY(), at.getZ(), kind, yaw, p.getUniqueId().toString());
        entries.add(entry);
        at.setType(Material.BARRIER, false); // 보이지 않는 충돌 블록 (회수하면 치운다)
        save();
        ensureAll();
        if (p.getGameMode() != GameMode.CREATIVE) hand.setAmount(hand.getAmount() - 1);
        Boss.msg(p, NAME_OF.get(kind) + "를 설치했어요. 우클릭으로 쓰고, 빈 손 Shift+우클릭으로 회수해요", NamedTextColor.GREEN);
    }

    // ------------------------------------------------------------ 회수

    /** 상호작용 엔티티를 Shift+우클릭했을 때. 설치형 제작대면 회수하고 true */
    boolean tryPickup(Player p, Location at) {
        if (!p.getInventory().getItemInMainHand().isEmpty()) return false;
        Entry found = null;
        for (Entry e : entries) {
            if (e.world().equals(at.getWorld().getName()) && e.x() == at.getBlockX() && e.y() == at.getBlockY() && e.z() == at.getBlockZ()) {
                found = e;
                break;
            }
        }
        if (found == null) return false; // 입구 대전당의 고정 제작대 등은 회수할 수 없다
        if (!p.isOp() && !found.owner().equals(p.getUniqueId().toString())) {
            Boss.msg(p, "설치한 사람이나 관리자만 회수할 수 있어요", NamedTextColor.RED);
            return true;
        }
        entries.remove(found);
        save();
        Location base = new Location(at.getWorld(), found.x() + 0.5, found.y(), found.z() + 0.5);
        for (var en : at.getWorld().getNearbyEntities(base, 1.6, 3, 1.6)) {
            if (boss.progress.isProp(en)) en.remove();
        }
        Block b = at.getWorld().getBlockAt(found.x(), found.y(), found.z());
        if (b.getType() == Material.BARRIER) b.setType(Material.AIR, false);
        boss.progress.giveCustom(p, itemId(found.kind()), 1);
        Boss.msg(p, "회수했어요", NamedTextColor.YELLOW);
        return true;
    }
}
