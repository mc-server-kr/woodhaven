package kr.woodhaven.core;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.kyori.adventure.text.format.NamedTextColor;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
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
 * 스프링클러: 아이템 sprinkler 를 들고 바닥에 우클릭하면 세워진다 (CookingPot 과 같은 방식).
 * 1분마다 물 블록이 3칸 안에 있으면 둘레 9x9 의 작물에 물을 준다(농지 수분만 채움).
 * 청크가 로드되어 있을 때만 돈다 (허수아비 둘레는 계속 로드된다). 설치한 곳은 plugins/WoodhavenCore/sprinklers.yml 에 저장된다.
 * 한 사람이 놓을 수 있는 수는 config sprinkler.max-per-player (기본 8, 0이면 제한 없음). 회수: 빈 손 Shift+우클릭.
 */
final class Sprinkler implements Listener {

    private static final String TAG = "wh_sprinkler";
    /** 단계별 아이템: 0 스프링클러(둘레 3x3, 8칸), 1 고급(5x5, 24칸), 2 최고급(7x7, 48칸) */
    static final String[] ITEMS = {"sprinkler", "sprinkler_2", "sprinkler_3"};
    private static final long PERIOD = 20 * 60;

    static int tierOf(String id) {
        for (int i = 0; i < ITEMS.length; i++) if (ITEMS[i].equals(id)) return i;
        return -1;
    }

    record Entry(String world, int x, int y, int z, float yaw, String owner, int tier) {}

    private final WoodhavenPlugin plugin;
    private final CropManager crops;
    private final List<Entry> entries = new ArrayList<>();
    SpawnProtection protection;

    Sprinkler(WoodhavenPlugin plugin, CropManager crops) {
        this.plugin = plugin;
        this.crops = crops;
        plugin.getConfig().addDefault("sprinkler.max-per-player", 30);
        load();
    }

    private File file() {
        return new File(plugin.getDataFolder(), "sprinklers.yml");
    }

    private void load() {
        entries.clear();
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file());
        for (Map<?, ?> m : y.getMapList("sprinklers")) {
            try {
                entries.add(new Entry(String.valueOf(m.get("world")), ((Number) m.get("x")).intValue(), ((Number) m.get("y")).intValue(),
                        ((Number) m.get("z")).intValue(), ((Number) m.get("yaw")).floatValue(), String.valueOf(m.get("owner")),
                        m.get("tier") instanceof Number t ? t.intValue() : 0));
            } catch (RuntimeException e) {
                plugin.getLogger().warning("sprinklers.yml 항목을 건너뜀: " + m);
            }
        }
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        List<Map<String, Object>> out = new ArrayList<>();
        for (Entry e : entries) {
            out.add(Map.of("world", e.world(), "x", e.x(), "y", e.y(), "z", e.z(), "yaw", e.yaw(), "owner", e.owner(), "tier", e.tier()));
        }
        y.set("sprinklers", out);
        try {
            y.save(file());
        } catch (IOException ex) {
            plugin.getLogger().warning("sprinklers.yml 저장 실패: " + ex);
        }
    }

    void start() {
        for (Entry e : entries) {
            World w = plugin.getServer().getWorld(e.world());
            if (w == null) continue;
            w.getChunkAtAsync(e.x() >> 4, e.z() >> 4).thenAccept(c -> plugin.getServer().getScheduler().runTask(plugin, () -> ensure(w, e)));
        }
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, PERIOD, PERIOD);
        if (!entries.isEmpty()) plugin.getLogger().info("스프링클러 " + entries.size() + "개");
    }

    // ------------------------------------------------------------ 물 주기

    private void tick() {
        for (Entry e : entries) {
            World w = plugin.getServer().getWorld(e.world());
            if (w == null || !w.isChunkLoaded(e.x() >> 4, e.z() >> 4)) continue;
            Location c = new Location(w, e.x() + 0.5, e.y() + 0.9, e.z() + 0.5);
            int n = crops.waterShape(new Location(w, e.x(), e.y(), e.z()), e.tier());
            int r = e.tier() + 1;
            w.spawnParticle(Particle.FALLING_WATER, c, 24 + 18 * e.tier(), r + 0.3, 0.3, r + 0.3, 0);
            w.spawnParticle(Particle.SPLASH, c.clone().add(0, 0.3, 0), 10, 0.3, 0.1, 0.3, 0.1);
            if (n > 0) w.playSound(c, Sound.WEATHER_RAIN, 0.4f, 1.6f);
        }
    }

    // ------------------------------------------------------------ 모델

    private boolean has(World w, Entry e) {
        Location c = new Location(w, e.x() + 0.5, e.y(), e.z() + 0.5);
        for (Entity en : w.getNearbyEntities(c, 0.6, 1.5, 0.6)) {
            if ((en instanceof ItemDisplay || en instanceof Interaction) && en.getScoreboardTags().contains(TAG)) return true;
        }
        return false;
    }

    private void ensure(World w, Entry e) {
        if (has(w, e)) return;
        Location base = new Location(w, e.x() + 0.5, e.y(), e.z() + 0.5, e.yaw(), 0);
        ItemStack it = new ItemStack(Material.PAPER);
        ItemMeta meta = it.getItemMeta();
        meta.setItemModel(new NamespacedKey("woodhaven", ITEMS[Math.max(0, Math.min(2, e.tier()))]));
        it.setItemMeta(meta);
        w.spawn(base, ItemDisplay.class, d -> {
            d.setItemStack(it);
            d.addScoreboardTag(TAG);
            d.setViewRange(1.0f);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setTransformation(new Transformation(new Vector3f(0, 0.5f, 0), new Quaternionf(), new Vector3f(1, 1, 1), new Quaternionf()));
        });
        w.spawn(base, Interaction.class, i -> {
            i.addScoreboardTag(TAG);
            i.setInteractionWidth(0.5f);
            i.setInteractionHeight(0.8f);
            i.setResponsive(true);
        });
        Block b = w.getBlockAt(e.x(), e.y(), e.z());
        if (b.getType().isAir()) b.setType(Material.BARRIER, false);
    }

    private void removeModel(World w, Entry e) {
        Location c = new Location(w, e.x() + 0.5, e.y(), e.z() + 0.5);
        for (Entity en : w.getNearbyEntities(c, 0.6, 1.5, 0.6)) {
            if (en.getScoreboardTags().contains(TAG)) en.remove();
        }
        Block b = w.getBlockAt(e.x(), e.y(), e.z());
        if (b.getType() == Material.BARRIER) b.setType(Material.AIR, false);
    }

    private int countOf(String owner) {
        int n = 0;
        for (Entry e : entries) if (e.owner().equals(owner)) n++;
        return n;
    }

    // ------------------------------------------------------------ 설치 / 회수

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlace(PlayerInteractEvent ev) {
        if (ev.getHand() != EquipmentSlot.HAND || ev.getAction() != Action.RIGHT_CLICK_BLOCK || ev.getClickedBlock() == null) return;
        Player p = ev.getPlayer();
        ItemStack hand = p.getInventory().getItemInMainHand();
        int tier = tierOf(CustomItems.idOf(hand));
        if (tier < 0) return;
        ev.setUseInteractedBlock(Event.Result.DENY);
        ev.setUseItemInHand(Event.Result.DENY);
        Block at = ev.getClickedBlock().getRelative(ev.getBlockFace());
        Block below = at.getRelative(BlockFace.DOWN);
        for (Entry o : entries) {
            if (o.world().equals(at.getWorld().getName()) && o.x() == at.getX() && o.y() == at.getY() && o.z() == at.getZ()) return;
        }
        if (!at.getType().isAir() || !below.getType().isSolid() || below.getType() == Material.FARMLAND) {
            Boss.msg(p, "여기에는 놓을 수 없어요 (밭이 아닌 단단한 바닥 위, 위가 비어 있어야 해요)", NamedTextColor.RED);
            return;
        }
        if (protection != null && !protection.mayModify(p, at)) {
            Boss.msg(p, "보호 구역에는 놓을 수 없어요", NamedTextColor.RED);
            return;
        }
        int max = plugin.getConfig().getInt("sprinkler.max-per-player", 8);
        String owner = p.getUniqueId().toString();
        if (max > 0 && countOf(owner) >= max && !p.hasPermission("woodhaven.admin")) {
            Boss.msg(p, "스프링클러는 한 사람이 " + max + "개까지만 놓을 수 있어요", NamedTextColor.RED);
            return;
        }
        float yaw = Math.round((p.getLocation().getYaw() + 180f) / 90f) * 90f;
        Entry entry = new Entry(at.getWorld().getName(), at.getX(), at.getY(), at.getZ(), yaw, owner, tier);
        entries.add(entry);
        save();
        ensure(at.getWorld(), entry);
        if (p.getGameMode() != GameMode.CREATIVE) hand.setAmount(hand.getAmount() - 1);
        Boss.msg(p, "스프링클러를 놓았어요. 1분마다 " + (tier == 0 ? "둘레 3x3" : tier == 1 ? "둘레 5x5" : "둘레 7x7") + " 작물에 물을 줘요 (회수: 빈 손 Shift+우클릭)", NamedTextColor.GREEN);
        p.playSound(at.getLocation(), Sound.BLOCK_COPPER_PLACE, 1f, 1f);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPickup(PlayerInteractEntityEvent ev) {
        Entity target = ev.getRightClicked();
        if (!target.getScoreboardTags().contains(TAG) || ev.getHand() != EquipmentSlot.HAND) return;
        ev.setCancelled(true);
        Player p = ev.getPlayer();
        if (!p.isSneaking() || !p.getInventory().getItemInMainHand().isEmpty()) {
            Boss.msg(p, "스프링클러: 빈 손으로 Shift+우클릭하면 회수해요", NamedTextColor.GRAY);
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
            Boss.msg(p, "다른 사람이 놓은 스프링클러예요", NamedTextColor.RED);
            return;
        }
        entries.remove(found);
        removeModel(l.getWorld(), found);
        save();
        p.getInventory().addItem(CustomItems.create(ITEMS[Math.max(0, Math.min(2, found.tier()))], 1)).values().forEach(r -> p.getWorld().dropItemNaturally(p.getLocation(), r));
        Boss.msg(p, "스프링클러를 회수했어요", NamedTextColor.YELLOW);
    }

    int count() {
        return entries.size();
    }
}
