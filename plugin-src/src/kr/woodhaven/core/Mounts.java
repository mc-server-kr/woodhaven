package kr.woodhaven.core;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import org.bukkit.Bukkit;
import org.bukkit.Input;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Hoglin;
import org.bukkit.entity.Horse;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Phantom;
import org.bukkit.entity.Player;
import org.bukkit.entity.Wolf;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

/**
 * 포획한 동물 타기: 휘슬(mount_whistle)을 우클릭하면 그 동물이 나와 바로 태우고, 다시 우클릭하거나 F 로 내리면 돌아간다. Shift 는 가속.
 * 사슴(말)은 바닐라 말 조작을 그대로 쓰고, 나머지는 바닐라에서 조종할 수 없는 몹이라 매 틱 탄 사람의 입력(앞뒤좌우·점프)과
 * 시선으로 속도를 정한다: 멧돼지·늑대는 땅 위, 독수리는 하늘(시선 방향으로 날고 스페이스로 상승), 상어는 물속.
 * 탈것은 저장되지 않는 엔티티이고 다치지 않는다. 휘슬마다 고유 번호가 있어 같은 휘슬(복사본 포함)로는 한 마리만 나온다.
 */
final class Mounts implements Listener {

    private final WoodhavenPlugin plugin;
    private final HuntGear gear;
    private final NamespacedKey mountKey;
    /** 휘슬 번호 → 나와 있는 탈것 */
    private final Map<String, UUID> active = new HashMap<>();
    /** 탈것 → 주인 */
    private final Map<UUID, UUID> owner = new HashMap<>();
    private final Map<UUID, HuntLife.Species> kind = new HashMap<>();
    private final Map<UUID, Boolean> rare = new HashMap<>();
    private final Map<UUID, Long> clickGuard = new HashMap<>();
    /** 탈것 → 모델 (몸은 투명) */
    private final Map<UUID, AnimalModel> models = new HashMap<>();
    /** 탈것 → 앉는 높이를 맞춘 횟수 (탄 직후 몇 번만) */
    private final Map<UUID, Integer> fitted = new HashMap<>();
    private int ticks;

    Mounts(WoodhavenPlugin plugin, HuntGear gear) {
        this.plugin = plugin;
        this.gear = gear;
        mountKey = new NamespacedKey(plugin, "mount_of");
    }

    boolean isMount(Entity e) {
        return e.getPersistentDataContainer().has(mountKey, PersistentDataType.STRING);
    }

    // ------------------------------------------------------------ 부르기·돌려보내기

    @EventHandler(priority = EventPriority.HIGH)
    public void onWhistle(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack it = e.getPlayer().getInventory().getItemInMainHand();
        if (!"mount_whistle".equals(CustomItems.idOf(it))) return;
        e.setCancelled(true);
        use(e.getPlayer(), it);
    }

    /** 이름표 바탕이라 몹에 대고 누르면 이름을 붙이려 한다: 막고 휘슬로 쓴다 */
    @EventHandler(priority = EventPriority.HIGH)
    public void onWhistleEntity(PlayerInteractEntityEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        ItemStack it = e.getPlayer().getInventory().getItemInMainHand();
        if (!"mount_whistle".equals(CustomItems.idOf(it))) return;
        e.setCancelled(true);
        use(e.getPlayer(), it);
    }

    private void use(Player p, ItemStack it) {
        long now = System.currentTimeMillis();
        if (now < clickGuard.getOrDefault(p.getUniqueId(), 0L)) return; // 몹 클릭 + 허공 클릭이 같이 오는 경우
        clickGuard.put(p.getUniqueId(), now + 500);
        var pdc = it.getItemMeta().getPersistentDataContainer();
        String uid = pdc.get(gear.mountUid, PersistentDataType.STRING), sp = pdc.get(gear.mountSpecies, PersistentDataType.STRING);
        if (uid == null || sp == null) return;
        UUID cur = active.get(uid);
        Entity existing = cur == null ? null : Bukkit.getEntity(cur);
        if (existing != null && existing.isValid()) {
            dismiss(existing, true);
            return;
        }
        HuntLife.Species species;
        try {
            species = HuntLife.Species.valueOf(sp);
        } catch (IllegalArgumentException ex) {
            return;
        }
        for (UUID m : owner.keySet()) { // 한 사람당 한 마리
            if (p.getUniqueId().equals(owner.get(m))) {
                Entity old = Bukkit.getEntity(m);
                if (old != null) dismiss(old, false);
                break;
            }
        }
        summon(p, species, pdc.getOrDefault(gear.mountRare, PersistentDataType.BYTE, (byte) 0) == 1, uid);
    }

    private void summon(Player p, HuntLife.Species sp, boolean isRare, String uid) {
        Location at = p.getLocation();
        if (sp == HuntLife.Species.SHARK && !nearWater(at)) {
            p.sendActionBar(Component.text("상어는 물가에서만 부를 수 있어요", NamedTextColor.RED));
            return;
        }
        if (p.isInsideVehicle()) p.leaveVehicle();
        Mob m = createMount(at, sp, isRare, uid, p.getName(), p);
        if (m == null) return;
        m.addPassenger(p);
        active.put(uid, m.getUniqueId());
        owner.put(m.getUniqueId(), p.getUniqueId());
        kind.put(m.getUniqueId(), sp);
        rare.put(m.getUniqueId(), isRare);
        p.getWorld().playSound(at, org.bukkit.Sound.ITEM_GOAT_HORN_SOUND_0, 0.7f, 1.4f);
        p.sendActionBar(Component.text((isRare ? sp.rareName() : sp.name) + " 탑승 · Shift 가속 · F 내리기", NamedTextColor.GREEN));
    }

    /** 탈것 몸(투명한 바닐라 몹)과 모델을 만든다. owner 가 없으면(점검용) 말의 주인을 정하지 않는다 */
    private Mob createMount(Location at, HuntLife.Species sp, boolean isRare, String uid, String ownerName, Player p) {
        Entity e = at.getWorld().spawnEntity(at, sp.type, org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason.CUSTOM);
        if (!(e instanceof Mob m)) {
            e.remove();
            return null;
        }
        m.setPersistent(false);
        m.setInvulnerable(true);
        m.setRemoveWhenFarAway(false);
        m.getPersistentDataContainer().set(mountKey, PersistentDataType.STRING, uid);
        m.customName(Component.text(ownerName + "의 " + (isRare ? sp.rareName() : sp.name), isRare ? NamedTextColor.GOLD : NamedTextColor.AQUA));
        boolean floating = sp == HuntLife.Species.EAGLE || sp == HuntLife.Species.SHARK; // 모델이 탄 사람 높이에 맞춰 붙으므로 몸은 작게 둔다
        if (!floating) setAttr(m, Attribute.SCALE, AnimalModel.MOUNT_SIZE * (isRare ? 1.4 : 1)); // 탈것은 야생(4배)의 절반, 탑승 높이는 fitSeat 가 다듬는다
        switch (m) {
            case Horse h -> {
                h.setTamed(true);
                if (p != null) h.setOwner(p);
                h.setAdult();
                h.getInventory().setSaddle(new ItemStack(Material.SADDLE));
                h.setColor(isRare ? Horse.Color.WHITE : Horse.Color.CHESTNUT);
                setAttr(h, Attribute.MOVEMENT_SPEED, isRare ? 0.36 : 0.30);
                setAttr(h, Attribute.JUMP_STRENGTH, isRare ? 1.0 : 0.85);
            }
            default -> {
                m.setAware(false); // 바닐라 AI 목표 없음 (물리는 그대로): 속도는 tick 에서 정한다
                if (m instanceof Hoglin hog) {
                    hog.setImmuneToZombification(true);
                    hog.setAdult();
                }
                if (m instanceof Phantom ph) {
                    ph.setShouldBurnInDay(false);
                    ph.setSize(0);
                }
                if (m instanceof Wolf w) w.setAdult();
            }
        }
        m.setInvisible(true);
        models.put(m.getUniqueId(), new AnimalModel(m, sp.name().toLowerCase(), isRare, true));
        return m;
    }

    /**
     * 점검 (/wh hl mounttest, 콘솔 가능): 수렵 섬 야영지 옆(상어는 해역 물속)에 5종 탈것을 하나씩 세우고 보이지 않는 갑옷 거치대를 태워
     * 모델 부위가 모두 붙는지, 앉는 자리와 모델 등 높이 차이, 몸을 옮기면 모델이 따라오는지, 치운 뒤 남는 조각이 없는지 적는다.
     * 조종 입력(WASD·Shift)은 플레이어가 있어야 해서 여기서는 보지 못한다.
     */
    void selftest(org.bukkit.command.CommandSender s) {
        org.bukkit.World w = Bukkit.getWorld(HuntLife.WORLD);
        if (w == null) {
            s.sendMessage("hunt_reborn 월드가 없습니다");
            return;
        }
        int i = 0;
        for (HuntLife.Species sp : HuntLife.Species.values()) {
            Location at;
            if (sp == HuntLife.Species.SHARK) {
                at = new Location(w, 290.5, 50, 300.5);
                w.getChunkAt(at).load();
            } else {
                double x = -470.5 + i * 14, z = 380.5;
                w.getChunkAt((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4).load();
                int y = w.getHighestBlockYAt((int) Math.floor(x), (int) Math.floor(z), org.bukkit.HeightMap.MOTION_BLOCKING_NO_LEAVES) + 1;
                at = new Location(w, x, y + (sp == HuntLife.Species.EAGLE ? 6 : 0), z);
            }
            i++;
            Mob m = createMount(at, sp, false, "selftest-" + sp, "점검", null);
            if (m == null) {
                s.sendMessage(sp.name + ": 몸을 만들지 못함");
                continue;
            }
            org.bukkit.entity.ArmorStand rider = w.spawn(at, org.bukkit.entity.ArmorStand.class, a -> {
                a.setInvisible(true);
                a.setPersistent(false);
                a.setSmall(true);
            });
            boolean seated = m.addPassenger(rider);
            AnimalModel model = models.get(m.getUniqueId());
            Location start = at.clone();
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                StringBuilder r = new StringBuilder(sp.name).append(": ");
                if (!m.isValid() || model == null) {
                    s.sendMessage(r.append("몸이나 모델이 사라짐").toString());
                    return;
                }
                model.update(m);
                r.append("부위 ").append(model.liveDisplays()).append('/').append(model.parts());
                r.append(" · 투명 ").append(m.isInvisible() ? "O" : "X");
                r.append(" · 탑승 ").append(seated && m.getPassengers().contains(rider) ? "O" : "X");
                m.teleport(start.clone().add(4, sp == HuntLife.Species.SHARK ? 0 : 1, 0), io.papermc.paper.entity.TeleportFlag.EntityState.RETAIN_PASSENGERS);
                model.update(m);
                r.append(String.format(" · 이동 후 모델 위치 차이 %.2f칸", model.maxOffset(m.getLocation())));
                rider.remove();
                dismiss(m, false);
                r.append(" · 정리 후 남은 조각 ").append(model.liveDisplays());
                s.sendMessage(r.toString());
                plugin.getLogger().info("[mounttest] " + r);
            }, 10L + i * 2L);
        }
    }

    private static boolean nearWater(Location l) {
        Block b = l.getBlock();
        for (int dx = -3; dx <= 3; dx++)
            for (int dz = -3; dz <= 3; dz++)
                for (int dy = -2; dy <= 1; dy++)
                    if (b.getRelative(dx, dy, dz).getType() == Material.WATER) return true;
        return false;
    }

    private void dismiss(Entity m, boolean sound) {
        UUID id = m.getUniqueId();
        AnimalModel model = models.remove(id);
        if (model != null) model.remove();
        fitted.remove(id);
        UUID who = owner.remove(id);
        HuntLife.Species sp = kind.remove(id);
        rare.remove(id);
        active.values().remove(id);
        Player p = who == null ? null : Bukkit.getPlayer(who);
        if (p != null && sp == HuntLife.Species.EAGLE && !p.isOnGround()) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 200, 0, false, false, true));
        }
        if (sound) m.getWorld().spawnParticle(org.bukkit.Particle.CLOUD, m.getLocation().add(0, 1, 0), 15, 0.4, 0.5, 0.4, 0.02);
        releasing = true;
        try {
            m.eject();
        } finally {
            releasing = false;
        }
        m.remove();
    }

    private static void setAttr(LivingEntity e, Attribute a, double v) {
        AttributeInstance in = e.getAttribute(a);
        if (in != null) in.setBaseValue(v);
    }

    // ------------------------------------------------------------ 매 틱 조종

    void tick() {
        if (++ticks % 2 == 0) {
            Iterator<Map.Entry<UUID, AnimalModel>> mi = models.entrySet().iterator();
            while (mi.hasNext()) {
                Map.Entry<UUID, AnimalModel> en = mi.next();
                Entity e = Bukkit.getEntity(en.getKey());
                if (e == null || !en.getValue().update(e)) {
                    en.getValue().remove();
                    mi.remove();
                }
            }
        }
        Iterator<Map.Entry<UUID, UUID>> it = owner.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, UUID> en = it.next();
            Entity m = Bukkit.getEntity(en.getKey());
            Player p = Bukkit.getPlayer(en.getValue());
            if (m == null || !m.isValid() || p == null || !m.getPassengers().contains(p)) {
                if (m != null && m.isValid()) {
                    releasing = true;
                    try {
                        m.eject();
                    } finally {
                        releasing = false;
                    }
                    m.remove();
                }
                UUID id = en.getKey();
                it.remove();
                active.values().remove(id);
                if (p != null && kind.get(id) == HuntLife.Species.EAGLE && !p.isOnGround()) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 200, 0, false, false, true));
                }
                kind.remove(id);
                rare.remove(id);
                continue;
            }
            HuntLife.Species sp = kind.get(m.getUniqueId());
            if (ticks % 5 == 0) fitSeat(p, m, sp);
            if (sp == HuntLife.Species.DEER && m instanceof Horse h) { // 말은 바닐라 조작: Shift 를 누르는 동안만 빠르게
                boolean r = rare.getOrDefault(m.getUniqueId(), false);
                setAttr(h, Attribute.MOVEMENT_SPEED, (r ? 0.36 : 0.30) * (p.getCurrentInput().isSneak() ? 1.6 : 1));
                continue;
            }
            if (sp == null) continue;
            steer(p, (Mob) m, sp, rare.getOrDefault(m.getUniqueId(), false));
        }
    }

    /**
     * 탄 직후 실제 앉은 높이를 재서 모델 등과 맞춘다 (바닐라 몹의 탑승 높이는 종마다 달라 2.5배 모델과 어긋난다).
     * 땅 위 동물은 몸 크기(SCALE)를 비율로 고쳐 다리가 땅에 붙은 채 앉는 높이를 맞추고, 날고 헤엄치는 동물은 모델 높이를 앉는 높이에 맞춘다.
     */
    private void fitSeat(Player p, Entity m, HuntLife.Species sp) {
        UUID id = m.getUniqueId();
        int n = fitted.getOrDefault(id, 0);
        AnimalModel model = models.get(id);
        if (n >= 3 || model == null || sp == null) return;
        fitted.put(id, n + 1);
        double seat = p.getLocation().getY() - m.getLocation().getY();
        if (seat < 0.1) return;
        if (sp == HuntLife.Species.EAGLE || sp == HuntLife.Species.SHARK) {
            model.fitSeat(seat);
            return;
        }
        double want = model.backOffset() - AnimalModel.RIDER_HIP; // 탄 사람 발 위치가 여기면 엉덩이가 등 위에 놓인다
        if (Math.abs(seat - want) < 0.08 || !(m instanceof LivingEntity le)) return;
        AttributeInstance a = le.getAttribute(Attribute.SCALE);
        // 앉는 높이 = 탑승 지점(몸 크기에 비례) - 0.6 이므로, 0.6 을 더한 값끼리의 비율로 크기를 고친다
        if (a != null) a.setBaseValue(Math.max(0.5, Math.min(6, a.getBaseValue() * (want + AnimalModel.RIDER_HIP) / (seat + AnimalModel.RIDER_HIP))));
    }

    private static void steer(Player p, Mob m, HuntLife.Species sp, boolean isRare) {
        Input in = p.getCurrentInput();
        float yaw = p.getLocation().getYaw();
        double rad = Math.toRadians(yaw);
        Vector fwd = new Vector(-Math.sin(rad), 0, Math.cos(rad));
        Vector left = new Vector(Math.cos(rad), 0, Math.sin(rad));
        double f = (in.isForward() ? 1 : 0) - (in.isBackward() ? 1 : 0);
        double s = (in.isLeft() ? 1 : 0) - (in.isRight() ? 1 : 0);
        double boost = (isRare ? 1.2 : 1) * (in.isSneak() ? 1.6 : in.isSprint() ? 1.3 : 1); // Shift = 가속
        Vector v = m.getVelocity();
        switch (sp) {
            case EAGLE -> {
                Vector dir = p.getLocation().getDirection();
                Vector nv = f > 0 ? dir.multiply(0.95 * boost) : f < 0 ? dir.multiply(-0.3) : new Vector(0, -0.03, 0);
                if (s != 0) nv.add(left.clone().multiply(0.35 * s));
                if (in.isJump()) nv.setY(nv.getY() + 0.4);
                Location ml = m.getLocation(); // 땅에서 25칸 위까지만
                int ground = ml.getWorld().getHighestBlockYAt(ml.getBlockX(), ml.getBlockZ(), org.bukkit.HeightMap.MOTION_BLOCKING_NO_LEAVES);
                if (ml.getY() > ground + 25 && nv.getY() > 0) nv.setY(-0.05);
                m.setVelocity(nv);
                m.setRotation(yaw, p.getLocation().getPitch());
            }
            case SHARK -> {
                if (m.isInWater()) {
                    Vector dir = p.getLocation().getDirection();
                    Vector nv = f > 0 ? dir.multiply(0.8 * boost) : new Vector(0, 0, 0);
                    if (s != 0) nv.add(left.clone().multiply(0.3 * s));
                    if (in.isJump()) nv.setY(0.3);
                    m.setVelocity(nv);
                } else { // 물 밖: 느리게 기어감
                    Vector mv = fwd.multiply(f * 0.08).add(left.multiply(s * 0.05));
                    m.setVelocity(new Vector(mv.getX(), v.getY(), mv.getZ()));
                }
                m.setRotation(yaw, 0);
            }
            default -> { // 멧돼지·늑대: 땅 위
                double speed = (sp == HuntLife.Species.WOLF ? 0.62 : 0.55) * boost;
                Vector mv = fwd.multiply(f).add(left.multiply(s));
                if (mv.lengthSquared() > 0) mv.normalize().multiply(speed);
                double vy = v.getY();
                if (in.isJump() && m.isOnGround()) vy = 0.5;
                m.setVelocity(new Vector(mv.getX(), vy, mv.getZ()));
                m.setRotation(yaw, 0);
            }
        }
    }

    // ------------------------------------------------------------ 정리

    @EventHandler
    public void onDismount(EntityDismountEvent e) {
        if (!isMount(e.getDismounted())) return;
        Entity m = e.getDismounted();
        // Shift 는 가속이라 Shift 로 내리는 것은 막는다 (내리기는 F). 순간이동·사망 등 다른 이유로 내리는 것은 그대로
        if (!releasing && e.getEntity() instanceof Player p && p.isValid() && !p.isDead() && p.getCurrentInput().isSneak()) {
            e.setCancelled(true);
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (m.isValid() && m.getPassengers().isEmpty()) dismiss(m, true);
        });
    }

    /** 우리가 내려 주는 중 (dismiss 의 eject 가 막히지 않게) */
    private boolean releasing;

    /** F: 탈것에서 내리기 (총 재장전 등 다른 F 동작보다 먼저) */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onSwap(org.bukkit.event.player.PlayerSwapHandItemsEvent e) {
        Entity v = e.getPlayer().getVehicle();
        if (v == null || !isMount(v)) return;
        e.setCancelled(true);
        dismiss(v, true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        dropOwned(e.getPlayer());
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent e) {
        dropOwned(e.getPlayer());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        dropOwned(e.getPlayer());
    }

    private void dropOwned(Player p) {
        for (UUID m : new java.util.ArrayList<>(owner.keySet())) {
            if (p.getUniqueId().equals(owner.get(m))) {
                Entity en = Bukkit.getEntity(m);
                if (en != null) dismiss(en, false);
                else owner.remove(m);
            }
        }
    }

    /** 탈것은 다치지 않고, 아무도 겨냥하지 않는다 */
    @EventHandler(ignoreCancelled = true)
    public void onHurt(EntityDamageEvent e) {
        if (isMount(e.getEntity())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onTarget(EntityTargetEvent e) {
        if (isMount(e.getEntity())) e.setCancelled(true);
    }

    void shutdown() {
        for (UUID m : new java.util.ArrayList<>(owner.keySet())) {
            Entity en = Bukkit.getEntity(m);
            if (en != null) {
                en.eject();
                en.remove();
            }
        }
        for (AnimalModel model : models.values()) model.remove();
        models.clear();
        owner.clear();
        active.clear();
        kind.clear();
        rare.clear();
    }
}
