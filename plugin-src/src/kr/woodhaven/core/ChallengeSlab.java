package kr.woodhaven.core;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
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

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

/**
 * 도전 석판: 나르가스의 난이도별 최단 기록과 노히트(맞지 않고 클리어) 기록을 보여 준다. 내 기록과 서버 상위 3명.
 * 기록은 challenge_nargas.yml 에 저장한다. 석판은 config boss.challenge-slab: [x, y, z] 블록 우클릭이나 /wh boss slab 으로 연다.
 */
final class ChallengeSlab implements Listener {

    private static final String[] TIER = {"보통", "어려움", "지옥"};
    private static final NamedTextColor[] COLOR = {NamedTextColor.GREEN, NamedTextColor.GOLD, NamedTextColor.RED};

    private static final class Holder implements InventoryHolder {
        Inventory inv;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private final WoodhavenPlugin plugin;
    private final File file;
    private YamlConfiguration cfg;

    ChallengeSlab(WoodhavenPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "challenge_nargas.yml");
        this.cfg = YamlConfiguration.loadConfiguration(file);
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    private void save() {
        try {
            cfg.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("도전 석판 기록 저장 실패: " + e);
        }
    }

    /** 클리어 기록. 더 빠르면 최단 기록을 바꾸고, 노히트면 노히트 기록을 남긴다. 기록이 갱신되면 true */
    boolean record(Player p, int tier, int seconds, boolean nohit) {
        String base = "t" + tier + "." + p.getUniqueId();
        boolean better = false;
        int best = cfg.getInt(base + ".best", Integer.MAX_VALUE);
        if (seconds < best) {
            cfg.set(base + ".best", seconds);
            better = true;
        }
        cfg.set(base + ".name", p.getName());
        if (nohit) {
            cfg.set(base + ".nohit", cfg.getInt(base + ".nohit", 0) + 1);
            int nb = cfg.getInt(base + ".nohitBest", Integer.MAX_VALUE);
            if (seconds < nb) cfg.set(base + ".nohitBest", seconds);
        }
        save();
        return better;
    }

    private static String time(int s) {
        return (s / 60) + "분 " + (s % 60) + "초";
    }

    void open(Player p) {
        Holder h = new Holder();
        Inventory inv = Bukkit.createInventory(h, 27, Component.text("도전 석판 - 나르가스", NamedTextColor.DARK_AQUA));
        h.inv = inv;
        for (int i = 0; i < 27; i++) inv.setItem(i, Gui.pane(Material.BLACK_STAINED_GLASS_PANE));
        for (int t = 1; t <= 3; t++) {
            List<String> lore = new ArrayList<>();
            String base = "t" + t + "." + p.getUniqueId();
            int mine = cfg.getInt(base + ".best", -1);
            lore.add(mine > 0 ? "+내 최단 기록  " + time(mine) : "-내 기록 없음");
            int nh = cfg.getInt(base + ".nohit", 0);
            lore.add(nh > 0 ? "+노히트 클리어  " + nh + "번 (최단 " + time(cfg.getInt(base + ".nohitBest")) + ")" : "!노히트 클리어 없음");
            lore.add("!서버 상위 3명");
            ConfigurationSection sec = cfg.getConfigurationSection("t" + t);
            List<int[]> rows = new ArrayList<>();
            List<String> names = new ArrayList<>();
            if (sec != null) {
                for (String key : sec.getKeys(false)) {
                    int b = sec.getInt(key + ".best", -1);
                    if (b > 0) {
                        rows.add(new int[]{b, rows.size()});
                        names.add(sec.getString(key + ".name", key));
                    }
                }
            }
            rows.sort(Comparator.comparingInt(r -> r[0]));
            for (int i = 0; i < Math.min(3, rows.size()); i++) lore.add((i + 1) + ". " + names.get(rows.get(i)[1]) + "  " + time(rows.get(i)[0]));
            if (rows.isEmpty()) lore.add("-아직 기록이 없어요");
            inv.setItem(9 + 2 * t, Gui.icon(Material.PRISMARINE_SHARD, "나르가스 [" + TIER[t - 1] + "]", COLOR[t - 1], lore.toArray(String[]::new)));
        }
        p.openInventory(inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }

    /** config boss.challenge-slab 블록 우클릭 */
    @EventHandler(priority = EventPriority.HIGH)
    public void onBlock(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getClickedBlock() == null) return;
        List<Integer> v = plugin.getConfig().getIntegerList("boss.challenge-slab");
        if (v.size() < 3) return;
        Block b = e.getClickedBlock();
        if (b.getX() != v.get(0) || b.getY() != v.get(1) || b.getZ() != v.get(2)) return;
        e.setUseInteractedBlock(Event.Result.DENY);
        e.setUseItemInHand(Event.Result.DENY);
        open(e.getPlayer());
    }
}
