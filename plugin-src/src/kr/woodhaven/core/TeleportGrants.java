package kr.woodhaven.core;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.permissions.PermissionAttachment;

/**
 * 좌표 이동만 허락: OP 없이 Essentials /tppos (좌표로 이동) 만 쓸 수 있게 한다.
 * 미니맵(Xaero) 웨이포인트 순간이동이 보내는 기본 명령 "/tp @s x y z" (다른 차원이면 "/execute in <차원> run tp @s x y z")도
 * 허락받은 사람에게는 서버가 받아서 그 좌표로 보낸다. 다른 사람·다른 대상으로 가는 /tp 는 여전히 OP 만.
 * 허락한 사람은 config 의 waypoint-tp-players 에 저장된다. /wh tpallow, /wh tpdeny, /wh tplist
 */
final class TeleportGrants implements Listener {

    static final String PERMISSION = "essentials.tppos";

    private final WoodhavenPlugin plugin;
    private final Set<UUID> allowed = new LinkedHashSet<>();
    private final Map<UUID, PermissionAttachment> attached = new HashMap<>();

    TeleportGrants(WoodhavenPlugin plugin) {
        this.plugin = plugin;
        for (String s : plugin.getConfig().getStringList("waypoint-tp-players")) {
            try {
                allowed.add(UUID.fromString(s));
            } catch (IllegalArgumentException ignored) {
            }
        }
        plugin.getServer().getOnlinePlayers().forEach(this::apply);
    }

    boolean allowed(UUID id) {
        return allowed.contains(id);
    }

    Set<UUID> all() {
        return allowed;
    }

    void set(OfflinePlayer p, boolean allow) {
        if (allow) allowed.add(p.getUniqueId());
        else allowed.remove(p.getUniqueId());
        plugin.getConfig().set("waypoint-tp-players", allowed.stream().map(UUID::toString).toList());
        plugin.saveConfig();
        if (p.getPlayer() != null) apply(p.getPlayer());
    }

    private void apply(Player p) {
        PermissionAttachment old = attached.remove(p.getUniqueId());
        if (old != null) p.removeAttachment(old);
        if (allowed.contains(p.getUniqueId())) {
            attached.put(p.getUniqueId(), p.addAttachment(plugin, PERMISSION, true));
        }
        p.updateCommands(); // 명령어 자동완성 목록 갱신
    }

    /** 플러그인 종료: 붙여 둔 권한을 모두 떼어 낸다 (Paper 는 자동으로 떼지 않아, 다시 켜면 거둔 권한이 남을 수 있다) */
    void shutdown() {
        for (Map.Entry<UUID, PermissionAttachment> e : attached.entrySet()) {
            Player p = plugin.getServer().getPlayer(e.getKey());
            if (p != null) p.removeAttachment(e.getValue());
        }
        attached.clear();
    }

    // /tp @s x y z, /minecraft:tp, /teleport, 자기 이름, 앞에 "/execute in <차원> run" 이 붙을 수도 있다
    private static final java.util.regex.Pattern MAP_TP = java.util.regex.Pattern.compile(
            "^/(?:minecraft:)?(?:execute\\s+in\\s+(\\S+)\\s+run\\s+)?(?:minecraft:)?(?:tp|teleport)\\s+(\\S+)"
                    + "\\s+(~?-?[\\d.]*)\\s+(~?-?[\\d.]*)\\s+(~?-?[\\d.]*)\\s*$",
            java.util.regex.Pattern.CASE_INSENSITIVE);

    /** 허락받은 사람이 미니맵으로 보낸 자기 좌표 이동만 대신 처리한다 */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onMapTeleport(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        if (!allowed.contains(p.getUniqueId()) || p.isOp()) return; // OP 는 원래 /tp 를 쓴다
        java.util.regex.Matcher m = MAP_TP.matcher(e.getMessage().trim());
        if (!m.matches()) return;
        String target = m.group(2);
        if (!target.equals("@s") && !target.equalsIgnoreCase(p.getName())) return; // 남을 옮기는 건 OP 만
        World w = p.getWorld();
        if (m.group(1) != null) {
            w = worldOf(m.group(1));
            if (w == null) return;
        }
        Location here = p.getLocation();
        Double x = coord(m.group(3), here.getX()), y = coord(m.group(4), here.getY()), z = coord(m.group(5), here.getZ());
        if (x == null || y == null || z == null) return;
        e.setCancelled(true);
        if (!w.getWorldBorder().isInside(new Location(w, x, 0, z))) {
            p.sendMessage(net.kyori.adventure.text.Component.text("월드 경계 밖입니다.",
                    net.kyori.adventure.text.format.NamedTextColor.RED));
            return;
        }
        p.teleportAsync(new Location(w, x, y, z, here.getYaw(), here.getPitch()));
    }

    private static Double coord(String s, double base) {
        try {
            if (s.startsWith("~")) return base + (s.length() > 1 ? Double.parseDouble(s.substring(1)) : 0);
            return s.isEmpty() ? null : Double.parseDouble(s);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /** 미니맵이 보내는 차원 이름 → 우리 월드 */
    private World worldOf(String dim) {
        String d = dim.toLowerCase().replace("minecraft:", "");
        String main = plugin.getConfig().getString("protection.world", "woodhaven");
        return plugin.getServer().getWorld(switch (d) {
            case "overworld" -> main;
            case "the_nether" -> main + "_nether";
            case "the_end" -> main + "_the_end";
            default -> d;
        });
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        apply(e.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        attached.remove(e.getPlayer().getUniqueId());
    }
}
