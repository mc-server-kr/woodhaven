package kr.woodhaven.core;

import java.io.File;
import java.io.FileReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import org.bukkit.Bukkit;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

/**
 * 수렵 섬 이동 화면 (/수렵, 수렵 섬 안에서 /메뉴·Shift+F): 서식지 5곳·월광석 광산·야영지로 바로 가고, 마을(광장 배 도착 지점)로 돌아간다.
 * 이동 지점은 hunt_habitats.json 의 "nav" (맵 생성기 hunt_mine.py 가 실제 지형 높이로 적는다).
 * 리소스팩이 있으면 그림 창(hunt_ui.py: 글꼴 woodhaven:hunt_ui 0xE070, 위 6줄만), 없으면 같은 칸 배치의 일반 창.
 * 칸: 카드 6장 = 줄 1~2 / 3~4 × 열 0~2 / 3~5 / 6~8 (그림 창은 카드 전체가 서식지 그림, 일반 창은 왼쪽 위 칸에 휘슬 아이콘), 줄 5 = 야영지 0~2 · 마을로 3~5 · 기본 메뉴 6~8, 8번 칸 = 닫기.
 */
final class HuntNav implements Listener {

    private static final Key FONT = Key.key("woodhaven", "hunt_ui");
    /** 카드 순서 (그림의 카드 순서와 같다) */
    private static final String[] CARDS = {"deer", "boar", "wolf", "eagle", "shark", "mine"};
    private static final String[][] CARD_TEXT = {
            {"넓은 꽃 초원 · 물 마시는 연못", "남쪽 나무다리 앞으로 갑니다"},
            {"거대한 참나무 숲 · 진흙 목욕터", "뿌리 터널 입구로 갑니다"},
            {"기둥 절벽 분지 · 큰 늑대굴", "협곡 입구 쪽 분지로 갑니다"},
            {"절벽 위 정상 풀밭 · 바위기둥 둥지", "정상 남쪽 문 앞으로 갑니다"},
            {"이빨 바위가 둘러싼 청록 해역", "북쪽 해안 선착장으로 갑니다"},
            {"사냥꾼의 총 강화 재료 월광석", "협곡 입구 서쪽 광산 입구로 갑니다"}};
    /** 일반 창(리소스팩 없음)의 카드 아이콘. 그림 창은 카드 전체가 서식지 그림이라 아이콘을 올리지 않는다 */
    private static final String[] CARD_ICON = {"whistle_deer", "whistle_boar", "whistle_wolf", "whistle_eagle", "whistle_shark", "moonstone"};
    private static final Material[] CARD_BASE = {Material.NAME_TAG, Material.NAME_TAG, Material.NAME_TAG, Material.NAME_TAG, Material.NAME_TAG, Material.PRISMARINE_CRYSTALS};

    record Spot(String id, String name, double x, double y, double z, float yaw) {}

    private final WoodhavenPlugin plugin;
    private final Map<String, Spot> spots = new LinkedHashMap<>();
    private final Map<UUID, Long> cooldown = new HashMap<>();

    private static final class Holder implements ImgScreen.Holder {
        Inventory inv;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    HuntNav(WoodhavenPlugin plugin) {
        this.plugin = plugin;
        load();
        Bukkit.getScheduler().runTaskTimer(plugin, this::ensureHunter, 100L, 400L);
    }

    /** 야영지 큰 오두막 안 (맵 생성기 lodge(-475,400) 바닥 72, 문은 남쪽) */
    private static final double[] HUNTER_AT = {-475.5, 73, 396.5};

    private void ensureHunter() {
        World w = Bukkit.getWorld(HuntLife.WORLD);
        if (w == null || plugin.shops() == null || !plugin.shops().shopIds().contains(ShopManager.HUNT_ID)) return;
        Location at = new Location(w, HUNTER_AT[0], HUNTER_AT[1], HUNTER_AT[2], 0, 0);
        if (!w.isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4)) return;
        for (org.bukkit.entity.Entity e : w.getNearbyEntities(at, 16, 8, 16)) {
            if (ShopManager.HUNT_ID.equals(plugin.shops().shopOf(e))) return;
        }
        plugin.shops().spawnKeeper(ShopManager.HUNT_ID, at);
        plugin.getLogger().info("수렵 섬 사냥꾼을 야영지 오두막에 세웠습니다");
    }

    int load() {
        spots.clear();
        File f = new File(plugin.getDataFolder(), "hunt_habitats.json");
        if (!f.exists()) return 0;
        try (Reader r = new FileReader(f, StandardCharsets.UTF_8)) {
            JsonObject root = JsonParser.parseReader(r).getAsJsonObject();
            if (!root.has("nav")) return 0;
            for (JsonElement e : root.getAsJsonArray("nav")) {
                JsonObject o = e.getAsJsonObject();
                spots.put(o.get("id").getAsString(), new Spot(o.get("id").getAsString(), o.get("name").getAsString(),
                        o.get("x").getAsDouble(), o.get("y").getAsDouble(), o.get("z").getAsDouble(), o.get("yaw").getAsFloat()));
            }
        } catch (Exception ex) {
            plugin.getLogger().warning("hunt_habitats.json 이동 지점 읽기 실패: " + ex);
        }
        return spots.size();
    }

    static boolean inHunt(Player p) {
        return p.getWorld().getName().equals(HuntLife.WORLD);
    }

    // ------------------------------------------------------------ 화면

    private static int cardOf(int slot) {
        int r = slot / 9, c = slot % 9;
        if (r < 1 || r > 4) return -1;
        return ((r - 1) / 2) * 3 + c / 3;
    }

    void open(Player p) {
        boolean pic = ImgScreen.usable(plugin, p);
        Holder h = new Holder();
        Component title = pic
                ? Component.text("" + (char) 0xE070, NamedTextColor.WHITE).font(FONT) // 왼쪽으로 8 당기고 그림, 그 뒤 제목 띠 시작점으로 되돌린다
                        .append(Component.text("", NamedTextColor.WHITE).font(FONT))
                        .append(Component.text(where(p), NamedTextColor.GOLD).font(Key.key("minecraft", "default")))
                : Component.text("수렵의 섬 · 이동", NamedTextColor.DARK_GREEN);
        Inventory inv = Bukkit.createInventory(h, 54, title);
        h.inv = inv;
        if (!pic) for (int i = 0; i < 54; i++) inv.setItem(i, Gui.pane(Material.BLACK_STAINED_GLASS_PANE));
        for (int i = 0; i < CARDS.length; i++) {
            Spot s = spots.get(CARDS[i]);
            String name = s == null ? CARDS[i] : s.name();
            String[] lore = s == null ? new String[]{"이동 지점이 아직 없어요"} : new String[]{CARD_TEXT[i][0], "!" + CARD_TEXT[i][1], "+클릭: 이동"};
            int r0 = 1 + (i / 3) * 2, c0 = (i % 3) * 3;
            for (int dr = 0; dr < 2; dr++) {
                for (int dc = 0; dc < 3; dc++) {
                    int slot = (r0 + dr) * 9 + c0 + dc;
                    if (pic) inv.setItem(slot, Gui.hidden(name, NamedTextColor.GOLD, lore));
                    else if (dr == 0 && dc == 0) inv.setItem(slot, Gui.model(CARD_BASE[i], CARD_ICON[i], name, NamedTextColor.GOLD, lore));
                }
            }
        }
        button(inv, pic, 45, Material.CAMPFIRE, "야영지", NamedTextColor.YELLOW, "섬 남쪽 야영지(도착한 곳)로 갑니다", "+클릭: 이동");
        button(inv, pic, 48, Material.OAK_BOAT, "마을로 돌아가기", NamedTextColor.AQUA, "광장 배가 닿는 곳으로 돌아갑니다", "탈것은 휘슬로 돌아가요", "+클릭: 이동");
        button(inv, pic, 51, Material.COMPASS, "기본 메뉴", NamedTextColor.WHITE, "집·상점·도감 등 원래 메뉴를 엽니다");
        inv.setItem(8, pic ? Gui.hidden("닫기", NamedTextColor.GRAY) : Gui.icon(Material.BARRIER, "닫기", NamedTextColor.GRAY));
        p.openInventory(inv);
    }

    /** 줄 5의 버튼: 세 칸 다 누를 수 있고, 첫 칸에 아이콘 */
    private static void button(Inventory inv, boolean pic, int first, Material icon, String name, NamedTextColor color, String... lore) {
        inv.setItem(first, Gui.icon(icon, name, color, lore));
        for (int i = 1; i < 3; i++) inv.setItem(first + i, pic ? Gui.hidden(name, color, lore) : Gui.icon(icon, name, color, lore));
    }

    /** 제목 띠에 지금 있는 곳 */
    private String where(Player p) {
        Location l = p.getLocation();
        Spot best = null;
        double bd = 160;
        for (Spot s : spots.values()) {
            double d = Math.hypot(l.getX() - s.x(), l.getZ() - s.z());
            if (d < bd) {
                bd = d;
                best = s;
            }
        }
        return best == null ? "수렵의 섬" : "지금: " + best.name() + " 근처";
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != e.getInventory()) return;
        int slot = e.getRawSlot();
        if (slot == 8) {
            later(p::closeInventory);
            return;
        }
        int card = cardOf(slot);
        if (card >= 0) {
            go(p, spots.get(CARDS[card]));
        } else if (slot >= 45 && slot <= 47) {
            go(p, spots.get("camp"));
        } else if (slot >= 48 && slot <= 50) {
            home(p);
        } else if (slot >= 51 && slot <= 53) {
            later(() -> plugin.menu.openMain(p));
        }
    }

    private void later(Runnable r) {
        Bukkit.getScheduler().runTask(plugin, r);
    }

    // ------------------------------------------------------------ 이동

    private boolean ready(Player p) {
        long now = System.currentTimeMillis();
        if (now < cooldown.getOrDefault(p.getUniqueId(), 0L)) {
            p.sendActionBar(Component.text("잠시 뒤에 다시 이동할 수 있어요", NamedTextColor.RED));
            return false;
        }
        cooldown.put(p.getUniqueId(), now + 3000);
        return true;
    }

    private void go(Player p, Spot s) {
        World w = Bukkit.getWorld(HuntLife.WORLD);
        if (s == null || w == null) {
            p.sendMessage(Component.text("수렵 섬 이동 지점을 찾을 수 없어요", NamedTextColor.RED));
            return;
        }
        if (!ready(p)) return;
        Location to = safe(new Location(w, s.x(), s.y(), s.z(), s.yaw(), 0));
        later(() -> {
            p.closeInventory();
            if (p.isInsideVehicle()) p.leaveVehicle(); // 탈것을 탄 채로는 이동되지 않는다 (탈것은 휘슬로 다시 부른다)
            p.teleportAsync(to).thenAccept(ok -> {
                if (!ok) return;
                p.playSound(to, Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 1.3f);
                p.sendActionBar(Component.text(s.name() + "(으)로 왔어요", NamedTextColor.GREEN));
            });
        });
    }

    /** 저장된 높이에 발과 머리 칸이 비어 있지 않으면(지형이 바뀐 경우) 그 칸의 맨 위로 */
    private static Location safe(Location l) {
        Block feet = l.getBlock();
        if (feet.isPassable() && feet.getRelative(BlockFace.UP).isPassable() && !feet.getRelative(BlockFace.DOWN).isPassable()) return l;
        int y = l.getWorld().getHighestBlockYAt(l.getBlockX(), l.getBlockZ(), HeightMap.MOTION_BLOCKING_NO_LEAVES);
        Location out = l.clone();
        out.setY(y + 1);
        return out;
    }

    private void home(Player p) {
        if (!ready(p)) return;
        Location to = plugin.hunt == null ? null : plugin.hunt.mainArrive();
        if (to == null) {
            World main = Bukkit.getWorld(plugin.getConfig().getString("protection.world", "woodhaven"));
            if (main == null) main = Bukkit.getWorlds().get(0);
            to = main.getSpawnLocation();
        }
        Location dest = to;
        later(() -> {
            p.closeInventory();
            if (p.isInsideVehicle()) p.leaveVehicle();
            p.teleportAsync(dest).thenAccept(ok -> {
                if (ok) p.sendActionBar(Component.text("마을로 돌아왔어요", NamedTextColor.GREEN));
            });
        });
    }
}
