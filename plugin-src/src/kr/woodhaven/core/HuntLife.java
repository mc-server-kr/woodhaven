package kr.woodhaven.core;

import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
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
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Hoglin;
import org.bukkit.entity.Horse;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Phantom;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Wolf;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityTameEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

/**
 * 수렵 섬(hunt_reborn) 동물: 서식지 파일(plugins/WoodhavenCore/hunt_habitats.json)의 스폰 후보에, 플레이어가 서식지 가까이 오면 채우고 멀어지면 치운다.
 * 동물은 저장되지 않는 엔티티(setPersistent false)라서 청크가 내려가거나 서버가 꺼지면 사라지고, 다시 가까이 오면 새로 채운다.
 * 모델이 나오기 전까지는 바닐라 몹을 임시 외형으로 쓴다: 사슴=말, 멧돼지=호글린, 늑대=늑대, 독수리=팬텀, 상어=돌고래.
 * 행동: 사슴은 다가오면 무리째 도망, 멧돼지는 건드리거나 바짝 다가가면 돌진, 늑대는 굴 가까이 가거나 한 마리를 때리면 무리째 공격,
 * 독수리는 필드 위를 돌다 덮치고, 상어는 물속 플레이어를 쫓아 문다. 처치하면 사냥 재료가, 희귀 개체는 전리품이 나온다.
 */
final class HuntLife implements Listener {

    static final String WORLD = "hunt_reborn";

    enum Species {
        // 체력: 사냥꾼의 총 한 발(9 x 동물 2.5배 = 22.5, 강화 +10 이면 x3 = 67.5) 기준으로
        // +0 에서 약 15발(12~16)을 맞혀야 체력이 바닥나 포획 확률이 최대가 된다. +5 는 약 9발, +10 은 약 5발 (희귀는 1.8배)
        // 실제로는 받는 피해를 TOUGHNESS(x3) 로 나누므로 발 수도 그만큼 늘어난다
        DEER("사슴", EntityType.HORSE, 2, 2, 315, 0, 0.27, 4),
        BOAR("멧돼지", EntityType.HOGLIN, 2, 2, 360, 5, 0.32, 4),
        WOLF("늑대", EntityType.WOLF, 2, 2, 290, 5, 0.34, 4),
        EAGLE("독수리", EntityType.PHANTOM, 2, 2, 270, 4, 0, 4),
        SHARK("상어", EntityType.DOLPHIN, 2, 2, 360, 0, 0, 4);

        final String name;
        final EntityType type;
        /** 스폰 그룹 하나에 채우는 수, 서식지 전체 최대 수 */
        final int perGroup, cap;
        final double health, attack, speed;
        /** 몸 크기 배율 (판정·모델 모두. 희귀는 여기에 1.4배 더) */
        final double size;

        Species(String name, EntityType type, int perGroup, int cap, double health, double attack, double speed, double size) {
            this.name = name;
            this.type = type;
            this.perGroup = perGroup;
            this.cap = cap;
            this.health = health;
            this.attack = attack;
            this.speed = speed;
            this.size = size;
        }

        static Species of(String habitatId) {
            return switch (habitatId) {
                case "deer" -> DEER;
                case "boar" -> BOAR;
                case "wolf" -> WOLF;
                case "eagle" -> EAGLE;
                case "shark" -> SHARK;
                default -> null;
            };
        }

        String rareName() {
            return switch (this) {
                case DEER -> "흰 사슴";
                case BOAR -> "큰엄니 멧돼지";
                case WOLF -> "잿빛 우두머리";
                case EAGLE -> "황금 독수리";
                case SHARK -> "거대 상어";
            };
        }
    }

    static final class Habitat {
        final String id;
        final Species species;
        final double cx, cz, radius;
        final double fieldY;
        final List<List<double[]>> groups = new ArrayList<>();
        double[] rare;
        double[] den;
        /** 그룹 번호 → 살아 있는 동물 */
        final Map<Integer, Set<UUID>> members = new HashMap<>();
        UUID rareMob;
        boolean rareRolled, active;
        long lastNear;

        Habitat(String id, Species species, double cx, double cz, double radius, double fieldY) {
            this.id = id;
            this.species = species;
            this.cx = cx;
            this.cz = cz;
            this.radius = radius;
            this.fieldY = fieldY;
        }

        double dist2d(Location l) {
            return Math.hypot(l.getX() - cx, l.getZ() - cz);
        }
    }

    /** 서식지 가운데에서 이 거리 안에 플레이어가 오면 동물을 채운다 (필드 반지름에 더함) */
    private static final double ACTIVATE = 96;
    /** 아무도 없이 이만큼 지나면 그 서식지 동물을 치운다 */
    private static final long IDLE_MS = 60_000;
    private static final double RARE_CHANCE = 0.02;
    /** 평소 나오거나 다시 생기는 개체가 이로치일 확률 */
    private static final double SHINY_CHANCE = 0.05;
    /** 야영지: 적대 동물이 들어오지 못하게 */
    private static final double CAMP_X = -450, CAMP_Z = 420, CAMP_R = 80;

    private final WoodhavenPlugin plugin;
    final NamespacedKey speciesKey, habitatKey, groupKey, rareKey;
    private final Map<String, Habitat> habitats = new LinkedHashMap<>();
    /** 멧돼지: 화난 개체 → 언제까지 */
    private final Map<UUID, Long> provoked = new HashMap<>();
    /** 늑대 무리(서식지): 화난 시각까지 */
    private final Map<String, Long> packAngry = new HashMap<>();
    private final Map<UUID, Long> nextAct = new HashMap<>();
    /** 동물 → 겹쳐 놓은 모델 (몸인 바닐라 몹은 투명) */
    private final Map<UUID, AnimalModel> models = new HashMap<>();
    private int ticks;

    HuntLife(WoodhavenPlugin plugin) {
        this.plugin = plugin;
        speciesKey = new NamespacedKey(plugin, "hunt_species");
        habitatKey = new NamespacedKey(plugin, "hunt_habitat");
        groupKey = new NamespacedKey(plugin, "hunt_group");
        rareKey = new NamespacedKey(plugin, "hunt_rare");
        load();
    }

    // ------------------------------------------------------------ 서식지 파일

    int load() {
        habitats.clear();
        File f = new File(plugin.getDataFolder(), "hunt_habitats.json");
        if (!f.exists()) {
            plugin.getLogger().warning("hunt_habitats.json 이 없어 수렵 섬 동물을 스폰하지 않습니다");
            return 0;
        }
        try (FileReader r = new FileReader(f, StandardCharsets.UTF_8)) {
            JsonObject root = JsonParser.parseReader(r).getAsJsonObject();
            for (JsonElement el : root.getAsJsonArray("habitats")) {
                JsonObject o = el.getAsJsonObject();
                String id = o.get("id").getAsString();
                Species sp = Species.of(id);
                if (sp == null || !o.has("field")) continue;
                JsonObject field = o.getAsJsonObject("field");
                JsonArray c = field.getAsJsonArray("center"), size = field.getAsJsonArray("size");
                double fy = field.has("y") ? field.get("y").getAsDouble() : field.has("water_y") ? field.get("water_y").getAsDouble() : 64;
                Habitat h = new Habitat(id, sp, c.get(0).getAsDouble(), c.get(1).getAsDouble(),
                        Math.max(size.get(0).getAsDouble(), size.get(1).getAsDouble()) / 2, fy);
                for (JsonElement g : o.getAsJsonArray("spawn_groups")) {
                    List<double[]> pts = new ArrayList<>();
                    for (JsonElement p : g.getAsJsonObject().getAsJsonArray("points")) pts.add(vec(p));
                    if (!pts.isEmpty()) h.groups.add(pts);
                }
                if (o.has("rare") && o.get("rare").isJsonArray()) h.rare = vec(o.get("rare"));
                if (o.has("den")) h.den = vec(o.getAsJsonObject("den").get("mouth"));
                habitats.put(id, h);
            }
        } catch (IOException | RuntimeException e) {
            plugin.getLogger().warning("hunt_habitats.json 을 읽지 못했습니다: " + e);
        }
        return habitats.size();
    }

    private static double[] vec(JsonElement e) {
        JsonArray a = e.getAsJsonArray();
        return new double[] {a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble()};
    }

    // ------------------------------------------------------------ 조회

    Species speciesOf(Entity e) {
        String s = e.getPersistentDataContainer().get(speciesKey, PersistentDataType.STRING);
        if (s == null) return null;
        try {
            return Species.valueOf(s);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    boolean isRare(Entity e) {
        return e.getPersistentDataContainer().getOrDefault(rareKey, PersistentDataType.BYTE, (byte) 0) == 1;
    }

    /** 포획으로 데려간 동물: 추적에서 빼고 없앤다 */
    void takeAway(Entity e) {
        forget(e);
        e.remove();
    }

    private void forget(Entity e) {
        String hid = e.getPersistentDataContainer().get(habitatKey, PersistentDataType.STRING);
        Habitat h = hid == null ? null : habitats.get(hid);
        if (h != null) {
            boolean member = false;
            for (Set<UUID> s : h.members.values()) member |= s.remove(e.getUniqueId());
            if (e.getUniqueId().equals(h.rareMob)) h.rareMob = null;
            if (member) Bukkit.getScheduler().runTaskLater(plugin, () -> respawnOne(h), 100L); // 잡힌 만큼 5초 뒤 한 마리
        }
        provoked.remove(e.getUniqueId());
        nextAct.remove(e.getUniqueId());
        AnimalModel model = models.remove(e.getUniqueId());
        if (model != null) model.remove();
    }

    /** 2틱마다: 모델을 몸에 맞춰 움직인다. 몸이 사라졌으면 모델도 치운다 */
    void animate() {
        Iterator<Map.Entry<UUID, AnimalModel>> it = models.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, AnimalModel> en = it.next();
            Entity e = Bukkit.getEntity(en.getKey());
            if (e == null || !en.getValue().update(e)) {
                en.getValue().remove();
                it.remove();
            }
        }
    }

    String status() {
        StringBuilder sb = new StringBuilder();
        for (Habitat h : habitats.values()) {
            int n = 0;
            for (Set<UUID> s : h.members.values()) n += s.size();
            sb.append(h.species.name).append(h.active ? " 활성 " : " 대기 ").append(n).append("마리")
                    .append(h.rareMob != null ? " +희귀" : "").append(" · ");
        }
        return sb.length() == 0 ? "서식지 없음" : sb.toString();
    }

    // ------------------------------------------------------------ 매 10틱

    void tick() {
        World w = Bukkit.getWorld(WORLD);
        if (w == null) return;
        ticks++;
        List<Player> players = w.getPlayers();
        long now = System.currentTimeMillis();
        if (ticks % 4 == 0) {
            for (Habitat h : habitats.values()) {
                boolean near = false;
                for (Player p : players) {
                    if (h.dist2d(p.getLocation()) < h.radius + ACTIVATE) {
                        near = true;
                        break;
                    }
                }
                if (near) {
                    h.lastNear = now;
                    h.active = true;
                    populate(w, h, players);
                } else if (h.active && now - h.lastNear > IDLE_MS) {
                    clear(h);
                }
            }
        }
        for (Habitat h : habitats.values()) {
            if (!h.active) continue;
            for (Map.Entry<Integer, Set<UUID>> en : h.members.entrySet()) {
                Iterator<UUID> it = en.getValue().iterator();
                while (it.hasNext()) {
                    Entity e = Bukkit.getEntity(it.next());
                    if (!(e instanceof Mob m) || !e.isValid()) {
                        it.remove();
                        continue;
                    }
                    behave(h, m, players, now);
                }
            }
            if (h.rareMob != null) {
                Entity e = Bukkit.getEntity(h.rareMob);
                if (e instanceof Mob m && e.isValid()) behave(h, m, players, now);
                else h.rareMob = null;
            }
        }
    }

    private void populate(World w, Habitat h, List<Player> players) {
        int total = 0;
        for (Set<UUID> s : h.members.values()) {
            s.removeIf(u -> {
                Entity e = Bukkit.getEntity(u);
                return e == null || !e.isValid();
            });
            total += s.size();
        }
        for (; total < h.species.cap; total++) { // 서식지 전체 최대 수까지, 한 마리씩 서로 먼 자리에
            Object[] spot = pickSpot(w, h, players);
            if (spot == null) break;
            int g = (Integer) spot[1];
            Mob m = spawn(w, h, (Location) spot[0], g, ThreadLocalRandom.current().nextDouble() < SHINY_CHANCE);
            if (m == null) break;
            h.members.computeIfAbsent(g, k -> new HashSet<>()).add(m.getUniqueId());
        }
        if (!h.rareRolled && h.rare != null) {
            h.rareRolled = true;
            if (ThreadLocalRandom.current().nextDouble() < RARE_CHANCE) {
                Location at = spawnSpot(w, h, h.rare);
                if (at != null && !tooClose(at, players, 12)) {
                    Mob m = spawn(w, h, at, -1, true);
                    if (m != null) h.rareMob = m.getUniqueId();
                }
            }
        }
    }

    /** 잡히거나 포획된 자리를 채운다: 가장 적은 무리에, 플레이어에게서 가장 먼 스폰 지점 */
    private void respawnOne(Habitat h) {
        World w = Bukkit.getWorld(WORLD);
        if (w == null || !h.active || h.groups.isEmpty()) return;
        int total = 0;
        for (int g = 0; g < h.groups.size(); g++) {
            Set<UUID> s = h.members.computeIfAbsent(g, k -> new HashSet<>());
            s.removeIf(u -> {
                Entity e = Bukkit.getEntity(u);
                return e == null || !e.isValid();
            });
            total += s.size();
        }
        if (total >= h.species.cap) return;
        Object[] spot = pickSpot(w, h, w.getPlayers());
        if (spot == null) return;
        int g = (Integer) spot[1];
        Mob m = spawn(w, h, (Location) spot[0], g, ThreadLocalRandom.current().nextDouble() < SHINY_CHANCE);
        if (m != null) h.members.computeIfAbsent(g, k -> new HashSet<>()).add(m.getUniqueId());
    }

    /**
     * 새 동물 자리 {위치, 무리 번호}: 플레이어 16칸 밖의 스폰 지점 중 이미 있는 동물에게서 가장 먼 곳.
     * 4배 크기라 같은 무리 지점(반경 9칸)에 둘이 나오면 한 덩어리로 겹쳐 보여, 무리를 가리지 않고 서로 떨어뜨린다.
     */
    private static Object[] pickSpot(World w, Habitat h, List<Player> players) {
        List<Location> others = new ArrayList<>();
        for (Set<UUID> s : h.members.values()) {
            for (UUID u : s) {
                Entity e = Bukkit.getEntity(u);
                if (e != null && e.isValid()) others.add(e.getLocation());
            }
        }
        Entity rareE = h.rareMob == null ? null : Bukkit.getEntity(h.rareMob);
        if (rareE != null && rareE.isValid()) others.add(rareE.getLocation());
        Object[] best = null;
        double bestD = -1;
        for (int g = 0; g < h.groups.size(); g++) {
            for (double[] p : h.groups.get(g)) {
                Location at = spawnSpot(w, h, p);
                if (at == null || tooClose(at, players, 16)) continue;
                double d = Double.MAX_VALUE;
                for (Location o : others) d = Math.min(d, Math.hypot(o.getX() - at.getX(), o.getZ() - at.getZ()));
                d += ThreadLocalRandom.current().nextDouble(3); // 같은 거리면 매번 같은 자리가 되지 않게
                if (d > bestD) {
                    bestD = d;
                    best = new Object[]{at, g};
                }
            }
        }
        return best;
    }

    private static boolean tooClose(Location at, List<Player> players, double r) {
        for (Player p : players) {
            if (p.getLocation().distanceSquared(at) < r * r) return true;
        }
        return false;
    }

    /** 스폰 좌표를 실제 블록에 맞춘다: 지상 동물은 그 칸의 가장 높은 단단한 블록 위, 독수리는 횃대 위 공중, 상어는 물속 */
    private static Location spawnSpot(World w, Habitat h, double[] p) {
        int x = (int) Math.floor(p[0]), z = (int) Math.floor(p[2]);
        if (!w.isChunkLoaded(x >> 4, z >> 4)) return null;
        switch (h.species) {
            case EAGLE -> {
                return new Location(w, x + 0.5, p[1] + 3, z + 0.5);
            }
            case SHARK -> {
                for (int y = 58; y >= 32; y--) {
                    if (w.getBlockAt(x, y, z).getType() == Material.WATER && w.getBlockAt(x, y + 1, z).getType() == Material.WATER) {
                        return new Location(w, x + 0.5, y, z + 0.5);
                    }
                }
                return null;
            }
            default -> {
                int y = w.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
                Material top = w.getBlockAt(x, y, z).getType();
                if (top == Material.WATER || top == Material.LAVA || !top.isSolid()) return null;
                if (!w.getBlockAt(x, y + 1, z).isPassable() || !w.getBlockAt(x, y + 2, z).isPassable()) return null;
                return new Location(w, x + 0.5, y + 1, z + 0.5);
            }
        }
    }

    private Mob spawn(World w, Habitat h, Location at, int group, boolean rare) {
        Species sp = h.species;
        at.setYaw(ThreadLocalRandom.current().nextFloat() * 360f);
        Entity e = w.spawnEntity(at, sp.type, org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason.CUSTOM);
        if (!(e instanceof Mob m)) {
            e.remove();
            return null;
        }
        m.setPersistent(false);
        m.setRemoveWhenFarAway(false);
        var pdc = m.getPersistentDataContainer();
        pdc.set(speciesKey, PersistentDataType.STRING, sp.name());
        pdc.set(habitatKey, PersistentDataType.STRING, h.id);
        pdc.set(groupKey, PersistentDataType.INTEGER, group);
        if (rare) pdc.set(rareKey, PersistentDataType.BYTE, (byte) 1);
        double mult = rare ? 1.8 : 1;
        setAttr(m, Attribute.MAX_HEALTH, sp.health * mult);
        m.setHealth(sp.health * mult);
        if (sp.attack > 0) setAttr(m, Attribute.ATTACK_DAMAGE, sp.attack * (rare ? 1.6 : 1));
        if (sp.speed > 0) setAttr(m, Attribute.MOVEMENT_SPEED, sp.speed * (rare ? 1.15 : 1));
        if (sp.size != 1 || rare) setAttr(m, Attribute.SCALE, sp.size * (rare ? 1.4 : 1));
        if (rare) {
            m.customName(Component.text(sp.rareName(), NamedTextColor.GOLD));
            m.setCustomNameVisible(true);
        }
        switch (m) {
            case Horse horse -> {
                horse.setTamed(false);
                horse.setColor(rare ? Horse.Color.WHITE : Horse.Color.CHESTNUT);
                horse.setStyle(rare ? Horse.Style.NONE : Horse.Style.WHITE_DOTS);
            }
            case Hoglin hog -> {
                hog.setImmuneToZombification(true);
                hog.setIsAbleToBeHunted(false);
            }
            case Phantom ph -> {
                ph.setShouldBurnInDay(false);
                ph.setSize(rare ? 4 : 2);
                ph.setAnchorLocation(new Location(w, h.cx, h.fieldY + 3, h.cz)); // 너무 높이 돌지 않게 낮게 (팬텀은 기준점 위로 몇 칸 떠서 돈다)
            }
            case Wolf wolf -> wolf.setAngry(false);
            default -> { }
        }
        m.setInvisible(true); // 겉모습은 모델이 맡는다
        models.put(m.getUniqueId(), new AnimalModel(m, sp.name().toLowerCase(), rare));
        return m;
    }

    private static void setAttr(LivingEntity e, Attribute a, double v) {
        AttributeInstance in = e.getAttribute(a);
        if (in != null) in.setBaseValue(v);
    }

    private void clear(Habitat h) {
        for (Set<UUID> s : h.members.values()) {
            for (UUID u : s) {
                Entity e = Bukkit.getEntity(u);
                if (e != null) e.remove();
                provoked.remove(u);
                nextAct.remove(u);
                AnimalModel model = models.remove(u);
                if (model != null) model.remove();
            }
            s.clear();
        }
        if (h.rareMob != null) {
            Entity e = Bukkit.getEntity(h.rareMob);
            if (e != null) e.remove();
            AnimalModel model = models.remove(h.rareMob);
            if (model != null) model.remove();
            h.rareMob = null;
        }
        h.active = false;
        h.rareRolled = false;
        packAngry.remove(h.id);
    }

    void shutdown() {
        for (Habitat h : habitats.values()) clear(h);
        for (AnimalModel m : models.values()) m.remove();
        models.clear();
    }

    // ------------------------------------------------------------ 행동

    private void behave(Habitat h, Mob m, List<Player> players, long now) {
        Location l = m.getLocation();
        double d = h.dist2d(l);
        double leash = h.radius * 1.4 + 10;
        if (d > leash + 40 || Math.hypot(l.getX() - CAMP_X, l.getZ() - CAMP_Z) < CAMP_R) { // 너무 멀리 나갔으면 서식지로 되돌린다
            double[] p = h.groups.isEmpty() ? new double[] {h.cx, h.fieldY, h.cz} : h.groups.get(0).get(0);
            Location back = spawnSpot(m.getWorld(), h, p);
            if (back != null) m.teleport(back);
            m.setTarget(null);
            return;
        }
        if (d > leash) {
            m.setTarget(null);
            m.getPathfinder().moveTo(new Location(l.getWorld(), h.cx, l.getY(), h.cz), 1.4);
            return;
        }
        Player near = nearest(players, l, 40);
        switch (h.species) {
            case DEER -> { // 평소엔 도망, 맞았거나 바짝 다가오면 뿔로 들이받기
                if (near == null) return;
                double dist = near.getLocation().distance(l);
                if (!near.isSneaking() && dist < 3) provoke(m, now, 12_000);
                boolean angry = provoked.getOrDefault(m.getUniqueId(), 0L) > now;
                if (angry) {
                    if (dist < 7 && ready(m, now)) attack(h.species, m, near, now);
                    else if (ready(m, now)) m.getPathfinder().moveTo(near.getLocation(), 1.7);
                    return;
                }
                double scare = near.isSneaking() ? 7 : 14;
                if (dist > scare || !ready(m, now)) return;
                flee(h, m, near.getLocation());
                nextAct.put(m.getUniqueId(), now + 1500);
            }
            case BOAR -> { // 건드리거나 바짝 다가가면 돌진
                if (near != null && !near.isSneaking() && near.getLocation().distance(l) < 5) provoke(m, now, 20_000);
                if (provoked.getOrDefault(m.getUniqueId(), 0L) < now) {
                    if (m.getTarget() != null) m.setTarget(null);
                    return;
                }
                if (near != null) {
                    if (m.getTarget() != near) m.setTarget(near);
                    double dist = near.getLocation().distance(l);
                    if (dist < 12 && dist > 2.5 && ready(m, now) && m.isOnGround()) attack(h.species, m, near, now);
                }
            }
            case WOLF -> {
                if (near != null && (near.getLocation().distance(l) < 8
                        || (h.den != null && Math.hypot(near.getLocation().getX() - h.den[0], near.getLocation().getZ() - h.den[2]) < 16))) {
                    packAngry.put(h.id, now + 25_000);
                }
                Wolf wolf = (Wolf) m;
                if (packAngry.getOrDefault(h.id, 0L) > now && near != null) {
                    wolf.setAngry(true);
                    if (wolf.getTarget() != near) wolf.setTarget(near);
                    double dist = near.getLocation().distance(l);
                    if (dist > 3 && dist < 9 && ready(m, now) && m.isOnGround()) attack(h.species, m, near, now); // 덮치기
                } else if (wolf.isAngry()) {
                    wolf.setAngry(false);
                    wolf.setTarget(null);
                }
            }
            case EAGLE -> {
                if (m.getTarget() instanceof Player t && h.dist2d(t.getLocation()) > h.radius * 1.6) m.setTarget(null);
                if (l.getY() > h.fieldY + 16) { // 필드 위 16칸보다 높이 올라가면 끌어내린다
                    Vector v = m.getVelocity();
                    m.setVelocity(new Vector(v.getX(), Math.min(v.getY(), -0.35), v.getZ()));
                }
            }
            case SHARK -> {
                Player prey = null;
                double best = 24 * 24;
                for (Player p : players) {
                    if (!p.isInWater() || p.getGameMode() == org.bukkit.GameMode.SPECTATOR || p.getGameMode() == org.bukkit.GameMode.CREATIVE) continue;
                    double ds = p.getLocation().distanceSquared(l);
                    if (ds < best && h.dist2d(p.getLocation()) < h.radius * 1.3) {
                        best = ds;
                        prey = p;
                    }
                }
                if (prey == null) return;
                if (!ready(m, now)) return;
                if (best < 7 * 7) attack(h.species, m, prey, now); // 물기 돌진
                else m.getPathfinder().moveTo(prey.getLocation(), 1.8);
            }
        }
    }

    private boolean ready(Mob m, long now) {
        return now >= nextAct.getOrDefault(m.getUniqueId(), 0L);
    }

    /**
     * 동물마다 하나뿐인 공격 패턴: 예고(소리·화난 표시, 약 0.5초) → 돌진/도약 → 0.3초 뒤 가까이 있으면 피해와 밀쳐내기.
     * 사슴 뿔 들이받기 · 멧돼지 돌진 · 늑대 덮치기(구속) · 상어 물기 돌진. 독수리는 팬텀의 급강하를 그대로 쓴다.
     */
    private void attack(Species sp, Mob m, Player t, long now) {
        boolean rare = isRare(m);
        long cool = switch (sp) {
            case DEER -> 4000;
            case BOAR -> 3500;
            case WOLF -> 4000;
            default -> 3000;
        };
        nextAct.put(m.getUniqueId(), now + cool);
        m.getPathfinder().stopPathfinding();
        AnimalModel model = models.get(m.getUniqueId());
        if (model != null) model.windup(18);
        Location l = m.getLocation();
        org.bukkit.Sound warn = switch (sp) {
            case DEER -> org.bukkit.Sound.ENTITY_HORSE_ANGRY;
            case BOAR -> org.bukkit.Sound.ENTITY_HOGLIN_ANGRY;
            case WOLF -> org.bukkit.Sound.ENTITY_WOLF_GROWL;
            default -> org.bukkit.Sound.ENTITY_DOLPHIN_ATTACK;
        };
        m.getWorld().playSound(l, warn, 1.2f, sp == Species.SHARK ? 0.5f : 0.8f);
        m.getWorld().spawnParticle(org.bukkit.Particle.ANGRY_VILLAGER, l.clone().add(0, m.getHeight() + 0.4, 0), 3, 0.3, 0.1, 0.3, 0);
        long windup = sp == Species.WOLF ? 8L : 10L;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!m.isValid() || !t.isValid() || t.getWorld() != m.getWorld()) return;
            Vector to = t.getLocation().toVector().subtract(m.getLocation().toVector());
            if (to.lengthSquared() < 0.01) return;
            Vector v;
            if (sp == Species.SHARK) v = to.normalize().multiply(1.3);
            else {
                to.setY(0).normalize();
                v = switch (sp) {
                    case WOLF -> to.multiply(0.95).setY(0.42);
                    case DEER -> to.multiply(1.15).setY(0.15);
                    default -> to.multiply(1.25).setY(0.2);
                };
            }
            m.setVelocity(v);
            m.getWorld().spawnParticle(org.bukkit.Particle.CLOUD, m.getLocation(), 6, 0.3, 0.1, 0.3, 0.02);
            Bukkit.getScheduler().runTaskLater(plugin, () -> strike(sp, m, t, rare), 6L);
        }, windup);
    }

    private void strike(Species sp, Mob m, Player t, boolean rare) {
        if (!m.isValid() || !t.isValid() || t.getWorld() != m.getWorld()) return;
        double reach = sp == Species.SHARK ? 3.0 : 2.6;
        if (m.getLocation().distance(t.getLocation()) > reach + m.getWidth() / 2) return;
        double dmg = switch (sp) {
            case DEER -> rare ? 8 : 5;
            case BOAR -> rare ? 10 : 6;
            case WOLF -> rare ? 7 : 4;
            default -> rare ? 8 : 5;
        };
        double kb = switch (sp) {
            case DEER -> 1.3;
            case BOAR -> 1.1;
            default -> 0.4;
        };
        t.damage(dmg, m);
        Vector push = t.getLocation().toVector().subtract(m.getLocation().toVector()).setY(0);
        if (push.lengthSquared() > 0.01) t.setVelocity(t.getVelocity().add(push.normalize().multiply(kb).setY(0.35)));
        if (sp == Species.WOLF) t.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.SLOWNESS, 40, 0));
        m.getWorld().playSound(t.getLocation(), sp == Species.SHARK ? org.bukkit.Sound.ENTITY_EVOKER_FANGS_ATTACK
                : org.bukkit.Sound.ENTITY_PLAYER_ATTACK_KNOCKBACK, 1f, 0.8f);
    }

    private static Player nearest(List<Player> players, Location l, double r) {
        Player best = null;
        double bd = r * r;
        for (Player p : players) {
            if (p.getGameMode() == org.bukkit.GameMode.SPECTATOR) continue;
            double d = p.getLocation().distanceSquared(l);
            if (d < bd) {
                bd = d;
                best = p;
            }
        }
        return best;
    }

    /** 위협에서 멀어지는 쪽으로 달아나되, 서식지 밖으로는 나가지 않게 가장자리에서 꺾는다 */
    private static void flee(Habitat h, Mob m, Location from) {
        Location l = m.getLocation();
        Vector away = l.toVector().subtract(from.toVector()).setY(0);
        if (away.lengthSquared() < 0.01) away = new Vector(1, 0, 0);
        away.normalize().multiply(16);
        double tx = l.getX() + away.getX(), tz = l.getZ() + away.getZ();
        double dx = tx - h.cx, dz = tz - h.cz, dd = Math.hypot(dx, dz);
        if (dd > h.radius * 0.95) { // 가장자리: 중심 방향으로 꺾기
            tx = h.cx + dx / dd * h.radius * 0.6 + away.getZ() * 0.5;
            tz = h.cz + dz / dd * h.radius * 0.6 - away.getX() * 0.5;
        }
        m.getPathfinder().moveTo(new Location(l.getWorld(), tx, l.getY(), tz), 2.3);
    }

    private void provoke(Entity e, long now, long ms) {
        provoked.put(e.getUniqueId(), now + ms);
    }

    // ------------------------------------------------------------ 이벤트

    /** 화나지 않은 멧돼지·늑대는 먼저 덤비지 않고, 사슴·상어는 바닐라 표적을 쓰지 않는다 */
    @EventHandler(ignoreCancelled = true)
    public void onTarget(EntityTargetLivingEntityEvent e) {
        Species sp = speciesOf(e.getEntity());
        if (sp == null || e.getTarget() == null) return;
        long now = System.currentTimeMillis();
        boolean allow = switch (sp) {
            case BOAR -> provoked.getOrDefault(e.getEntity().getUniqueId(), 0L) > now;
            case WOLF -> {
                String hid = e.getEntity().getPersistentDataContainer().get(habitatKey, PersistentDataType.STRING);
                yield hid != null && packAngry.getOrDefault(hid, 0L) > now;
            }
            case EAGLE -> e.getTarget() instanceof Player;
            default -> false;
        };
        if (!allow) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.MONITOR)
    public void onHurt(EntityDamageByEntityEvent e) {
        Species sp = speciesOf(e.getEntity());
        if (sp == null) return;
        Player attacker = e.getDamager() instanceof Player p ? p
                : e.getDamager() instanceof Projectile pr && pr.getShooter() instanceof Player p2 ? p2 : null;
        if (attacker == null) return;
        long now = System.currentTimeMillis();
        String hid = e.getEntity().getPersistentDataContainer().get(habitatKey, PersistentDataType.STRING);
        Habitat h = hid == null ? null : habitats.get(hid);
        switch (sp) {
            case BOAR -> provoke(e.getEntity(), now, 20_000);
            case WOLF -> {
                if (hid != null) packAngry.put(hid, now + 25_000);
            }
            case DEER -> provoke(e.getEntity(), now, 12_000); // 맞은 사슴은 맞서서 뿔로 들이받는다
            default -> { }
        }
    }

    /** 수렵 섬 동물이 받는 피해를 이만큼 나눈다 = 체력이 이 배수인 것과 같다 (체력 속성은 서버 상한 1024 라서 피해 쪽을 줄인다).
     *  x3: 사냥꾼의 총 +0 약 45발 · +10 약 15발 · +20 약 8발 (희귀는 1.8배) */
    static final double TOUGHNESS = 3.0;

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onTough(org.bukkit.event.entity.EntityDamageEvent e) {
        if (speciesOf(e.getEntity()) == null || !(e.getEntity() instanceof org.bukkit.entity.LivingEntity le)) return;
        if (e.getDamage() < le.getHealth() + 100) e.setDamage(e.getDamage() / TOUGHNESS); // 램프 즉사(남은 체력 + 100)는 나누지 않는다
        // 포획총을 왼손에 든 사람의 공격, 그리고 포획총(그물) 자체로는 죽지 않고 체력 1이 남는다 (포획 확률 최대로 만들기)
        if (e instanceof EntityDamageByEntityEvent be && attackerOf(be) instanceof Player p && e.getDamage() >= le.getHealth() - 1
                && ("capture_gun".equals(CustomItems.idOf(p.getInventory().getItemInOffHand())) || "capture_gun".equals(CustomItems.idOf(p.getInventory().getItemInMainHand())))) {
            if (le.getHealth() <= 1) e.setCancelled(true);
            else e.setDamage(le.getHealth() - 1);
        }
    }

    private static Entity attackerOf(EntityDamageByEntityEvent e) {
        return e.getDamager() instanceof Projectile pr && pr.getShooter() instanceof Entity s ? s : e.getDamager();
    }

    /** 잡아도 아이템은 떨어지지 않는다 (바닐라 드롭·사냥 재료 모두 없음, 경험치만). 도감 등록은 그대로 */
    @EventHandler
    public void onDeath(EntityDeathEvent e) {
        Species sp = speciesOf(e.getEntity());
        if (sp == null) return;
        boolean rare = isRare(e.getEntity());
        forget(e.getEntity());
        if (e.getEntity().getKiller() != null && plugin.dex != null) plugin.dex.registerAnimal(e.getEntity().getKiller(), sp, rare);
        e.getDrops().clear();
        e.setDroppedExp(rare ? 40 : 8);
    }

    // ------------------------------------------------------------ 수렵 섬 규칙: 사냥꾼의 총·그물총·그물만

    /** 수렵 섬에서 쓸 수 있는 무기. 갑옷은 제한하지 않는다 */
    static final Set<String> ALLOWED = Set.of("hunter_gun", "capture_gun", "capture_dart");
    private final Map<UUID, Long> warned = new HashMap<>();

    private void warn(Player p) {
        long now = System.currentTimeMillis();
        if (now < warned.getOrDefault(p.getUniqueId(), 0L)) return;
        warned.put(p.getUniqueId(), now + 3000);
        p.sendActionBar(Component.text("수렵 섬에서는 사냥꾼의 총·그물총만 쓸 수 있어요", NamedTextColor.RED));
    }

    private static boolean inHunt(Entity e) {
        return e.getWorld().getName().equals(WORLD);
    }

    /** 플레이어가 주는 피해: 손에 든 것이 허용된 무기일 때만 (총은 쏜 사람이 직접 피해를 주는 방식이라 같은 검사로 걸러진다) */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onRuleDamage(EntityDamageByEntityEvent e) {
        if (!inHunt(e.getEntity()) || !(e.getDamager() instanceof Player p)) return;
        if (p.getGameMode() == org.bukkit.GameMode.CREATIVE && p.isOp() && p.isSneaking()) return; // 관리자 시험용
        String id = CustomItems.idOf(p.getInventory().getItemInMainHand());
        if (id != null && ALLOWED.contains(id)) return;
        e.setCancelled(true);
        warn(p);
    }

    /** 활·석궁·삼지창·물약·눈덩이 등 플레이어 발사체 금지 */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onRuleLaunch(org.bukkit.event.entity.ProjectileLaunchEvent e) {
        if (!inHunt(e.getEntity()) || !(e.getEntity().getShooter() instanceof Player p)) return;
        e.setCancelled(true);
        warn(p);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onRuleBow(org.bukkit.event.entity.EntityShootBowEvent e) {
        if (!inHunt(e.getEntity()) || !(e.getEntity() instanceof Player p)) return;
        e.setCancelled(true);
        warn(p);
    }

    /** 야생 동물은 길들이거나 타거나 묶을 수 없다 (포획총으로만) */
    @EventHandler(ignoreCancelled = true)
    public void onTame(EntityTameEvent e) {
        if (speciesOf(e.getEntity()) != null) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onInteract(PlayerInteractEntityEvent e) {
        if (speciesOf(e.getRightClicked()) != null) e.setCancelled(true);
    }
}
