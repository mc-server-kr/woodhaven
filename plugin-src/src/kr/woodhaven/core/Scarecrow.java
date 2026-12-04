package kr.woodhaven.core;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.kyori.adventure.text.format.NamedTextColor;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.file.YamlConfiguration;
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
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 허수아비: 아이템 scarecrow 를 들고 바닥에 우클릭하면 세워진다 (2칸 높이). 세운 허수아비 둘레 3x3 청크는
 * 플레이어가 없어도 계속 로드되어 돌아간다 (플러그인 청크 티켓): 작물이 자라고, 농장 장치·호퍼가 움직이고, 엔티티가 움직인다.
 * 몬스터 스폰은 바닐라 규칙상 플레이어가 있어야 해서 이 기능으로는 늘지 않는다.
 * 설치한 곳은 plugins/WoodhavenCore/scarecrows.yml 에 저장된다. 회수: 빈 손 Shift+우클릭 (설치한 사람이나 관리자).
 * 한 사람이 세울 수 있는 수는 config scarecrow.max-per-player (기본 5, 0이면 제한 없음).
 */
final class Scarecrow implements Listener {

    private static final String TAG = "wh_scarecrow";
    static final String ITEM_ID = "scarecrow";

    record Entry(String world, int x, int y, int z, float yaw, String owner) {}

    private final WoodhavenPlugin plugin;
    private final List<Entry> entries = new ArrayList<>();
    /** 청크 → 그 청크를 붙잡고 있는 허수아비 수 (티켓은 0 → 1 에 걸고 1 → 0 에 푼다) */
    private final Map<String, Integer> tickets = new HashMap<>();
    SpawnProtection protection;

    Scarecrow(WoodhavenPlugin plugin) {
        this.plugin = plugin;
        plugin.getConfig().addDefault("scarecrow.max-per-player", 5);
        load();
    }

    private File file() {
        return new File(plugin.getDataFolder(), "scarecrows.yml");
    }

    private void load() {
        entries.clear();
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file());
        for (Map<?, ?> m : y.getMapList("scarecrows")) {
            try {
                entries.add(new Entry(String.valueOf(m.get("world")), ((Number) m.get("x")).intValue(), ((Number) m.get("y")).intValue(),
                        ((Number) m.get("z")).intValue(), ((Number) m.get("yaw")).floatValue(), String.valueOf(m.get("owner"))));
            } catch (RuntimeException e) {
                plugin.getLogger().warning("scarecrows.yml 항목을 건너뜀: " + m);
            }
        }
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        List<Map<String, Object>> out = new ArrayList<>();
        for (Entry e : entries) {
            out.add(Map.of("world", e.world(), "x", e.x(), "y", e.y(), "z", e.z(), "yaw", e.yaw(), "owner", e.owner()));
        }
        y.set("scarecrows", out);
        try {
            y.save(file());
        } catch (IOException ex) {
            plugin.getLogger().warning("scarecrows.yml 저장 실패: " + ex);
        }
    }

    // ------------------------------------------------------------ 켜질 때 / 꺼질 때

    /** 저장된 허수아비마다 둘레 청크를 붙잡고, 청크가 로드되면 모델이 빠져 있는지 확인해 다시 세운다 */
    void start() {
        for (Entry e : entries) {
            World w = plugin.getServer().getWorld(e.world());
            if (w == null) continue;
            hold(w, e, true);
            w.getChunkAtAsync(e.x() >> 4, e.z() >> 4).thenAccept(c -> plugin.getServer().getScheduler().runTask(plugin, () -> ensure(w, e)));
        }
        if (!entries.isEmpty()) plugin.getLogger().info("허수아비 " + entries.size() + "개: 둘레 청크를 붙잡았습니다");
    }

    void shutdown() {
        for (Entry e : entries) {
            World w = plugin.getServer().getWorld(e.world());
            if (w != null) hold(w, e, false);
        }
        tickets.clear();
    }

    private static String key(World w, int cx, int cz) {
        return w.getName() + ":" + cx + ":" + cz;
    }

    /** 허수아비 둘레 3x3 청크의 티켓을 걸거나 푼다 */
    private void hold(World w, Entry e, boolean on) {
        int cx = e.x() >> 4, cz = e.z() >> 4;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                String k = key(w, cx + dx, cz + dz);
                if (on) {
                    if (tickets.merge(k, 1, Integer::sum) == 1) w.addPluginChunkTicket(cx + dx, cz + dz, plugin);
                } else {
                    Integer n = tickets.get(k);
                    if (n == null) continue;
                    if (n <= 1) {
                        tickets.remove(k);
                        w.removePluginChunkTicket(cx + dx, cz + dz, plugin);
                    } else {
                        tickets.put(k, n - 1);
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------ 모델과 클릭 판정

    private static Transformation tf() {
        // 모델은 y 0~32, 가운데 (8, 8, 8) 이 엔티티 위치에 놓이므로 0.5 블록 올려서 모델 바닥을 블록 바닥에 맞춘다
        return new Transformation(new Vector3f(0, 0.5f, 0), new Quaternionf(), new Vector3f(1, 1, 1), new Quaternionf());
    }

    private boolean has(World w, Entry e) {
        Location c = new Location(w, e.x() + 0.5, e.y(), e.z() + 0.5);
        for (Entity en : w.getNearbyEntities(c, 0.6, 2.5, 0.6)) {
            if ((en instanceof ItemDisplay || en instanceof Interaction) && en.getScoreboardTags().contains(TAG)) return true;
        }
        return false;
    }

    /** 모델과 클릭 판정 엔티티를 (없을 때만) 세운다. 엔티티는 청크와 함께 저장된다 */
    private void ensure(World w, Entry e) {
        if (has(w, e)) return;
        Location base = new Location(w, e.x() + 0.5, e.y(), e.z() + 0.5, e.yaw(), 0);
        ItemStack it = new ItemStack(Material.PAPER);
        ItemMeta meta = it.getItemMeta();
        meta.setItemModel(new NamespacedKey("woodhaven", ITEM_ID));
        it.setItemMeta(meta);
        w.spawn(base, ItemDisplay.class, d -> {
            d.setItemStack(it);
            d.addScoreboardTag(TAG);
            d.setViewRange(1.0f);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setTransformation(tf());
        });
        w.spawn(base, Interaction.class, i -> {
            i.addScoreboardTag(TAG);
            i.setInteractionWidth(0.9f);
            i.setInteractionHeight(2.0f);
            i.setResponsive(true);
        });
        for (int dy = 0; dy < 2; dy++) {
            Block b = w.getBlockAt(e.x(), e.y() + dy, e.z());
            if (b.getType().isAir()) b.setType(Material.BARRIER, false); // 보이지 않는 충돌 블록
        }
    }

    private void removeModel(World w, Entry e) {
        Location c = new Location(w, e.x() + 0.5, e.y(), e.z() + 0.5);
        for (Entity en : w.getNearbyEntities(c, 0.6, 2.5, 0.6)) {
            if (en.getScoreboardTags().contains(TAG)) en.remove();
        }
        for (int dy = 0; dy < 2; dy++) {
            Block b = w.getBlockAt(e.x(), e.y() + dy, e.z());
            if (b.getType() == Material.BARRIER) b.setType(Material.AIR, false);
        }
    }

    private int countOf(String owner) {
        int n = 0;
        for (Entry e : entries) if (e.owner().equals(owner)) n++;
        return n;
    }

    // ------------------------------------------------------------ 설치

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlace(PlayerInteractEvent ev) {
        if (ev.getHand() != EquipmentSlot.HAND || ev.getAction() != Action.RIGHT_CLICK_BLOCK || ev.getClickedBlock() == null) return;
        Player p = ev.getPlayer();
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (!ITEM_ID.equals(CustomItems.idOf(hand))) return;
        ev.setUseInteractedBlock(Event.Result.DENY);
        ev.setUseItemInHand(Event.Result.DENY);
        Block at = ev.getClickedBlock().getRelative(ev.getBlockFace());
        if (!at.getType().isAir() || !at.getRelative(BlockFace.UP).getType().isAir() || !at.getRelative(BlockFace.DOWN).getType().isSolid()) {
            Boss.msg(p, "여기에는 세울 수 없어요 (바닥이 평평하고 위로 2칸이 비어 있어야 해요)", NamedTextColor.RED);
            return;
        }
        if (protection != null && (!protection.mayModify(p, at) || !protection.mayModify(p, at.getRelative(BlockFace.UP)))) {
            Boss.msg(p, "보호 구역에는 세울 수 없어요", NamedTextColor.RED);
            return;
        }
        int max = plugin.getConfig().getInt("scarecrow.max-per-player", 5);
        String owner = p.getUniqueId().toString();
        if (max > 0 && countOf(owner) >= max && !p.hasPermission("woodhaven.admin")) {
            Boss.msg(p, "허수아비는 한 사람이 " + max + "개까지만 세울 수 있어요", NamedTextColor.RED);
            return;
        }
        for (Entry o : entries) {
            if (o.world().equals(at.getWorld().getName()) && o.x() == at.getX() && o.z() == at.getZ() && Math.abs(o.y() - at.getY()) < 2) {
                Boss.msg(p, "이미 허수아비가 있어요", NamedTextColor.RED);
                return;
            }
        }
        float yaw = Math.round((p.getLocation().getYaw() + 180f) / 90f) * 90f; // 얼굴이 설치한 사람 쪽을 본다
        Entry entry = new Entry(at.getWorld().getName(), at.getX(), at.getY(), at.getZ(), yaw, owner);
        entries.add(entry);
        save();
        ensure(at.getWorld(), entry);
        hold(at.getWorld(), entry, true);
        if (p.getGameMode() != GameMode.CREATIVE) hand.setAmount(hand.getAmount() - 1);
        Boss.msg(p, "허수아비를 세웠어요. 둘레 3x3 청크가 플레이어가 없어도 계속 돌아가요 (회수: 빈 손 Shift+우클릭)", NamedTextColor.GREEN);
        p.playSound(at.getLocation(), org.bukkit.Sound.BLOCK_WOOD_PLACE, 1f, 0.8f);
    }

    // ------------------------------------------------------------ 회수

    @EventHandler(priority = EventPriority.HIGH)
    public void onPickup(PlayerInteractEntityEvent ev) {
        Entity target = ev.getRightClicked();
        if (!target.getScoreboardTags().contains(TAG) || ev.getHand() != EquipmentSlot.HAND) return;
        ev.setCancelled(true);
        Player p = ev.getPlayer();
        if (!p.isSneaking() || !p.getInventory().getItemInMainHand().isEmpty()) {
            Boss.msg(p, "허수아비: 빈 손으로 Shift+우클릭하면 회수해요", NamedTextColor.GRAY);
            return;
        }
        Location l = target.getLocation();
        Entry found = null;
        for (Entry e : entries) {
            if (e.world().equals(l.getWorld().getName()) && e.x() == l.getBlockX() && e.y() == l.getBlockY() && e.z() == l.getBlockZ()) {
                found = e;
                break;
            }
        }
        if (found == null) { // 목록에 없는 남은 모델은 그냥 치운다
            target.remove();
            return;
        }
        if (!found.owner().equals(p.getUniqueId().toString()) && !p.hasPermission("woodhaven.admin")) {
            Boss.msg(p, "다른 사람이 세운 허수아비예요", NamedTextColor.RED);
            return;
        }
        entries.remove(found);
        removeModel(l.getWorld(), found);
        hold(l.getWorld(), found, false);
        save();
        p.getInventory().addItem(CustomItems.create(ITEM_ID, 1)).values().forEach(r -> p.getWorld().dropItemNaturally(p.getLocation(), r));
        Boss.msg(p, "허수아비를 회수했어요", NamedTextColor.YELLOW);
    }

    int count() {
        return entries.size();
    }
}
