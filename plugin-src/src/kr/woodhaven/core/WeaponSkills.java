package kr.woodhaven.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

/**
 * 커스텀 무기의 Shift+우클릭 스킬과 전투 숙련도(몬스터 처치 경험치).
 * 스킬은 몬스터(Enemy)에게만 맞는다. 스킬 피해 중에는 DEALING 이 켜져서 램프 옵션·무기 패시브가 다시 붙지 않는다.
 */
final class WeaponSkills implements Listener {

    /** 스킬 피해를 주는 중 (LampEffects / ItemEffects 가 이때의 피해 이벤트는 건너뛴다) */
    static boolean DEALING = false;

    /** 무기별 기본 쿨타임(초). 전투 레벨 배율이 곱해진다 */
    private static final Map<String, Integer> BASE_CD = Map.of(
            "forest_sword", 25, "frost_dagger", 20, "lake_harpoon", 15, "woodsman_greataxe", 30,
            "smith_hammer", 35, "moonlight_rapier", 30, "wolf_machete", 30, "steel_claymore", 25,
            "shadow_dagger", 20, "storm_harpoon", 45);

    static final Map<String, String> NAMES = Map.of(
            "forest_sword", "숲의 숨결", "frost_dagger", "서리 폭발", "lake_harpoon", "물살 돌진",
            "woodsman_greataxe", "내려찍기", "smith_hammer", "지진", "moonlight_rapier", "달빛 연격",
            "wolf_machete", "늑대의 울음", "steel_claymore", "회전 베기", "shadow_dagger", "그림자 걸음",
            "storm_harpoon", "폭풍 부르기");

    private final WoodhavenPlugin plugin;
    private final SkillManager skills;
    /** 스킬 이펙트 모델 (config weapon-fx.enabled 로 끈다). 표시만 하고 피해·회복·쿨타임에는 관여하지 않는다 */
    final WeaponFx fx;
    private final NamespacedKey speedKey;
    /** 무기마다 따로 도는 쿨타임: 플레이어 → (무기 id → 다시 쓸 수 있는 시각) */
    private final Map<UUID, Map<String, Long>> readyAt = new HashMap<>();
    /** 돌진 뒤 낙하 피해 무시 만료 시각 */
    private final Map<UUID, Long> noFallUntil = new HashMap<>();
    /** 그림자 걸음: 다음 근접 한 방 배율과 만료 시각 */
    private final Map<UUID, double[]> ambush = new HashMap<>();
    /** 달빛 연격: 재시전 시 이전 해제 작업이 새 버프를 지우지 않도록 세대 번호 */
    private final Map<UUID, Integer> speedGen = new HashMap<>();

    WeaponSkills(WoodhavenPlugin plugin, SkillManager skills) {
        this.plugin = plugin;
        this.skills = skills;
        this.fx = new WeaponFx(plugin);
        this.speedKey = new NamespacedKey(plugin, "moonlight_speed");
    }

    static boolean has(String id) {
        return id != null && BASE_CD.containsKey(id);
    }

    // ------------------------------------------------------------ 시전

    /** Shift+우클릭. 쿨타임 중이어도 true (도구 스킬로 넘어가지 않게) */
    void cast(Player p, String id) {
        long now = System.currentTimeMillis();
        Map<String, Long> ready = readyAt.computeIfAbsent(p.getUniqueId(), k -> new HashMap<>());
        long left = ready.getOrDefault(id, 0L) - now;
        String name = NAMES.get(id);
        if (left > 0) {
            p.sendActionBar(Component.text(name + " 쿨타임 " + (left / 1000 + 1) + "초", NamedTextColor.RED));
            return;
        }
        int lv = skills.level(p, SkillType.COMBAT);
        double pw = SkillType.power(lv);
        double cd = BASE_CD.get(id) * SkillType.COMBAT.cooldownMult(lv);
        boolean ok = switch (id) {
            case "forest_sword" -> forestBreath(p, pw, lv);
            case "frost_dagger" -> frostBurst(p, pw);
            case "lake_harpoon" -> dash(p, pw);
            case "woodsman_greataxe" -> slam(p, pw);
            case "smith_hammer" -> quake(p, pw, lv);
            case "moonlight_rapier" -> moonFlurry(p, pw);
            case "wolf_machete" -> howl(p, pw, lv);
            case "steel_claymore" -> whirlwind(p, pw);
            case "shadow_dagger" -> shadowStep(p, pw, lv);
            case "storm_harpoon" -> {
                if (p.getWorld().hasStorm()) cd *= 0.7;
                yield storm(p, pw, lv);
            }
            default -> false;
        };
        if (!ok) return; // 갈 곳이 없는 순간이동처럼 실패하면 쿨타임을 쓰지 않는다
        ready.put(id, now + Math.round(cd * 1000));
        p.sendActionBar(Component.text(name + "! ", NamedTextColor.GOLD)
                .append(Component.text(String.format("(전투 Lv.%d, 위력 x%.2f, 쿨타임 %.0f초)", lv, pw, cd),
                        NamedTextColor.GRAY)));
    }

    // ------------------------------------------------------------ 공용

    /** 주변 몬스터 (구 거리, 높이 차 maxDy 이하) */
    private static List<LivingEntity> enemies(Player p, Location c, double r, double maxDy) {
        List<LivingEntity> out = new ArrayList<>();
        for (Entity e : c.getWorld().getNearbyEntities(c, r, r, r)) {
            if (e instanceof LivingEntity le && e instanceof Enemy && !(e instanceof Player) && le.isValid()
                    && !le.isDead() && le.getLocation().distanceSquared(c) <= r * r
                    && Math.abs(le.getLocation().getY() - c.getY()) <= maxDy) {
                out.add(le);
            }
        }
        return out;
    }

    /** 바라보는 방향 앞쪽(코사인 minDot 이상)만 */
    private static List<LivingEntity> front(Player p, double r, double minDot) {
        Vector look = p.getLocation().getDirection().setY(0).normalize();
        List<LivingEntity> out = new ArrayList<>();
        for (LivingEntity le : enemies(p, p.getLocation(), r, 3)) {
            Vector to = le.getLocation().toVector().subtract(p.getLocation().toVector()).setY(0);
            if (to.lengthSquared() < 0.01 || to.normalize().dot(look) >= minDot) out.add(le);
        }
        return out;
    }

    /** 스킬 피해. 실제로 맞았으면 true (취소되거나 무적이라 체력이 안 줄면 false) */
    private static boolean hit(Player p, LivingEntity t, double dmg) {
        double before = t.getHealth();
        DEALING = true;
        try {
            t.damage(dmg, p);
        } finally {
            DEALING = false;
        }
        return t.isDead() || t.getHealth() < before;
    }

    private static void knock(LivingEntity t, Location from, double strength, double up) {
        Vector v = t.getLocation().toVector().subtract(from.toVector()).setY(0);
        if (v.lengthSquared() < 0.01) v = new Vector(0, 0, 0);
        else v.normalize().multiply(strength);
        t.setVelocity(t.getVelocity().add(v.setY(up)));
    }

    private static void ring(Player p, Particle particle, double r, int count) {
        Location c = p.getLocation().add(0, 0.3, 0);
        for (int i = 0; i < count; i++) {
            double a = Math.PI * 2 * i / count;
            p.getWorld().spawnParticle(particle, c.clone().add(Math.cos(a) * r, 0, Math.sin(a) * r), 1, 0, 0, 0, 0);
        }
    }

    // ------------------------------------------------------------ 스킬 10종

    /** 숲지기의 검: 주변 4칸 피해, 맞힌 수만큼 회복 (한 번에 최대 ♥3, 만렙 ♥5) */
    private boolean forestBreath(Player p, double pw, int lv) {
        double r = SkillType.maxed(lv) ? 6 : 4;
        int hits = 0;
        for (LivingEntity t : enemies(p, p.getLocation(), r, 3)) if (hit(p, t, 6 * pw)) hits++;
        double heal = Math.min(hits * 2, SkillType.maxed(lv) ? 10 : 6);
        double max = p.getAttribute(Attribute.MAX_HEALTH).getValue();
        p.setHealth(Math.min(max, p.getHealth() + heal));
        fx.forestBreath(p, r);
        ring(p, Particle.HAPPY_VILLAGER, r, 40);
        p.getWorld().spawnParticle(Particle.CHERRY_LEAVES, p.getLocation().add(0, 1, 0), 60, r / 2, 0.8, r / 2, 0);
        p.playSound(p.getLocation(), Sound.BLOCK_AZALEA_LEAVES_BREAK, 1.2f, 0.8f);
        return true;
    }

    /** 서리 단검: 앞 부채꼴 5칸, 거의 멈추게 + 피해 */
    private boolean frostBurst(Player p, double pw) {
        int ticks = (int) Math.round((2 + pw) * 20);
        for (LivingEntity t : front(p, 5, 0.6)) {
            if (hit(p, t, 4 * pw)) t.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, 6));
        }
        fx.frostBurst(p);
        Vector look = p.getLocation().getDirection().setY(0).normalize();
        for (int d = 1; d <= 5; d++) {
            p.getWorld().spawnParticle(Particle.SNOWFLAKE, p.getLocation().add(look.clone().multiply(d)).add(0, 1, 0),
                    12, 0.4 * d / 2, 0.4, 0.4 * d / 2, 0.02);
        }
        p.playSound(p.getLocation(), Sound.BLOCK_GLASS_BREAK, 1f, 1.6f);
        return true;
    }

    /** 호숫가 작살: 돌진 (물속 2배), 지나가며 맞힌 적 1회씩 */
    private boolean dash(Player p, double pw) {
        boolean water = p.isInWater();
        Vector dir = p.getLocation().getDirection();
        if (!water) dir.setY(Math.max(-0.1, Math.min(0.25, dir.getY())));
        Vector face = dir.clone().normalize();
        p.setVelocity(dir.normalize().multiply(water ? 2.6 : 1.5));
        fx.waterDash(p, face);
        noFallUntil.put(p.getUniqueId(), System.currentTimeMillis() + 2000);
        World w = p.getWorld();
        Set<UUID> done = new HashSet<>();
        double dmg = 6 * pw;
        for (int i = 1; i <= 8; i++) {
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                if (!p.isOnline() || p.isDead() || p.getWorld() != w) return;
                w.spawnParticle(water ? Particle.BUBBLE : Particle.SPLASH, p.getLocation().add(0, 1, 0), 10, 0.3, 0.3, 0.3, 0);
                for (LivingEntity t : enemies(p, p.getLocation(), 2.2, 2.5)) {
                    if (done.add(t.getUniqueId())) hit(p, t, dmg);
                }
            }, i);
        }
        p.playSound(p.getLocation(), Sound.ITEM_TRIDENT_RIPTIDE_1, 1f, 1f);
        return true;
    }

    /** 벌목꾼의 대도끼: 앞 3.5칸 큰 피해 + 띄우기 */
    private boolean slam(Player p, double pw) {
        for (LivingEntity t : front(p, 3.5, 0.3)) {
            if (hit(p, t, 12 * pw)) knock(t, p.getLocation(), 0.3, 0.9);
        }
        fx.groundSlam(p);
        Vector look = p.getLocation().getDirection().setY(0).normalize();
        p.getWorld().spawnParticle(Particle.EXPLOSION, p.getLocation().add(look.multiply(2)), 2, 0.5, 0.1, 0.5, 0);
        p.playSound(p.getLocation(), Sound.ENTITY_ZOMBIE_BREAK_WOODEN_DOOR, 1f, 0.7f);
        return true;
    }

    /** 대장장이의 망치: 주변 5칸 피해 + 기절(구속·나약함) + 넉백 */
    private boolean quake(Player p, double pw, int lv) {
        int ticks = SkillType.maxed(lv) ? 60 : 40;
        for (LivingEntity t : enemies(p, p.getLocation(), 5, 3)) {
            if (!hit(p, t, 8 * pw)) continue;
            t.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, 3));
            t.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, ticks, 1));
            knock(t, p.getLocation(), 1.2, 0.35);
        }
        fx.earthquake(p);
        ring(p, Particle.CAMPFIRE_COSY_SMOKE, 3, 30);
        p.getWorld().spawnParticle(Particle.EXPLOSION, p.getLocation(), 3, 1.5, 0.1, 1.5, 0);
        p.playSound(p.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 0.6f);
        return true;
    }

    /** 달빛 세검: 잠깐 공격 속도 2배 (밤에는 1.6배 오래) */
    private boolean moonFlurry(Player p, double pw) {
        long t = p.getWorld().getTime();
        boolean night = t >= 13000 && t <= 23000;
        int ticks = (int) Math.round(5 * (0.5 + 0.5 * pw) * (night ? 1.6 : 1) * 20);
        AttributeInstance speed = p.getAttribute(Attribute.ATTACK_SPEED);
        if (speed == null) return false;
        speed.removeModifier(speedKey);
        // MULTIPLY_SCALAR_1: 최종값 x(1+1.0) = 2배
        speed.addTransientModifier(new AttributeModifier(speedKey, 1.0, AttributeModifier.Operation.MULTIPLY_SCALAR_1,
                EquipmentSlotGroup.ANY));
        int gen = speedGen.merge(p.getUniqueId(), 1, Integer::sum);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (speedGen.getOrDefault(p.getUniqueId(), 0) == gen) {
                clearSpeed(p);
                if (p.isOnline()) {
                    p.sendActionBar(Component.text("[스킬] ", NamedTextColor.GOLD).append(Component.text("달빛 연격 지속 시간이 끝났습니다", NamedTextColor.YELLOW)));
                }
            }
        }, ticks);
        p.sendActionBar(Component.text("[스킬] ", NamedTextColor.GOLD)
                .append(Component.text("달빛 연격 발동! " + Math.round(ticks / 20.0) + "초 동안 공격 속도 2배", NamedTextColor.GREEN)));
        fx.moonCombo(p, ticks);
        p.getWorld().spawnParticle(Particle.END_ROD, p.getLocation().add(0, 1, 0), 30, 0.4, 0.6, 0.4, 0.05);
        p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.2f, 1.4f);
        return true;
    }

    private void clearSpeed(Player p) {
        AttributeInstance speed = p.getAttribute(Attribute.ATTACK_SPEED);
        if (speed != null) speed.removeModifier(speedKey);
    }

    /** 늑대이빨 마체테: 주변 8칸 출혈 + 약한 피해, 본인 신속 */
    private boolean howl(Player p, double pw, int lv) {
        int amp = SkillType.maxed(lv) ? 1 : 0;
        for (LivingEntity t : enemies(p, p.getLocation(), 8, 4)) {
            if (hit(p, t, 3 * pw)) t.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 100, amp));
        }
        p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 100, 1));
        fx.wolfHowl(p);
        p.getWorld().spawnParticle(Particle.DAMAGE_INDICATOR, p.getLocation().add(0, 1, 0), 30, 3, 0.5, 3, 0.1);
        p.playSound(p.getLocation(), Sound.ENTITY_RAVAGER_ROAR, 0.8f, 1.6f);
        return true;
    }

    /** 강철 대검: 360도 회전 베기 */
    private boolean whirlwind(Player p, double pw) {
        for (LivingEntity t : enemies(p, p.getLocation(), 4, 3)) {
            if (hit(p, t, 10 * pw)) knock(t, p.getLocation(), 0.8, 0.25);
        }
        fx.spinningSlash(p);
        Location c = p.getLocation().add(0, 1, 0);
        for (int i = 0; i < 8; i++) {
            double a = Math.PI * 2 * i / 8;
            p.getWorld().spawnParticle(Particle.SWEEP_ATTACK, c.clone().add(Math.cos(a) * 2, 0, Math.sin(a) * 2), 1);
        }
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1.2f, 0.8f);
        return true;
    }

    /** 그림자 단검: 바라보는 적의 뒤로 순간이동, 다음 근접 한 방 피해 x(1+위력) */
    private boolean shadowStep(Player p, double pw, int lv) {
        double range = SkillType.maxed(lv) ? 16 : 10;
        Location eye = p.getEyeLocation();
        // 블록과 엔티티를 함께 검사해서 벽 뒤 적은 고르지 않는다
        RayTraceResult r = p.getWorld().rayTrace(eye, eye.getDirection(), range, FluidCollisionMode.NEVER, true, 0.4,
                e -> e instanceof LivingEntity && (e instanceof Enemy || plugin.boss.isFightTarget(e)) && e != p);
        if (r == null || !(r.getHitEntity() instanceof LivingEntity target)) {
            p.sendActionBar(Component.text("바라보는 곳에 몬스터가 없습니다", NamedTextColor.GRAY));
            return false;
        }
        Vector away = target.getLocation().toVector().subtract(p.getLocation().toVector()).setY(0);
        if (away.lengthSquared() < 0.01) away = p.getLocation().getDirection().setY(0);
        away.normalize();
        Location dest = null;
        for (double side : new double[]{1.3, -1.3}) { // 뒤가 막혀 있으면 앞쪽
            Location c = target.getLocation().add(away.clone().multiply(side));
            if (safeSpot(target, c)) {
                dest = c;
                break;
            }
        }
        if (dest == null) {
            p.sendActionBar(Component.text("순간이동할 자리가 없습니다", NamedTextColor.GRAY));
            return false;
        }
        Location from = p.getLocation().clone();
        Vector face = target.getLocation().toVector().subtract(dest.toVector());
        dest.setDirection(face.lengthSquared() < 0.01 ? away.clone().multiply(-1) : face);
        p.getWorld().spawnParticle(Particle.LARGE_SMOKE, p.getLocation().add(0, 1, 0), 20, 0.3, 0.5, 0.3, 0.02);
        if (!p.teleport(dest)) return false;
        fx.shadowStep(p, from, dest);
        p.setFallDistance(0);
        ambush.put(p.getUniqueId(), new double[]{1 + pw, System.currentTimeMillis() + 5000});
        p.getWorld().spawnParticle(Particle.LARGE_SMOKE, dest.clone().add(0, 1, 0), 20, 0.3, 0.5, 0.3, 0.02);
        p.playSound(dest, Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 1.4f);
        return true;
    }

    /** 순간이동 자리: 발·머리 칸이 비어 있고 발밑이 단단하며, 대상에서 그 자리까지 벽이 없음 */
    private static boolean safeSpot(LivingEntity target, Location c) {
        Block feet = c.getBlock(), head = feet.getRelative(0, 1, 0), below = feet.getRelative(0, -1, 0);
        if (!feet.isPassable() || !head.isPassable() || feet.isLiquid() || head.isLiquid()) return false;
        if (!below.getType().isSolid() || below.getType() == org.bukkit.Material.MAGMA_BLOCK) return false;
        if (!c.getWorld().getWorldBorder().isInside(c)) return false;
        Location from = target.getLocation().add(0, 1, 0);
        Vector d = c.clone().add(0, 1, 0).toVector().subtract(from.toVector());
        double len = d.length();
        return len < 0.01 || c.getWorld().rayTraceBlocks(from, d.normalize(), len, FluidCollisionMode.NEVER, true) == null;
    }

    /** 폭풍 작살: 앞 20칸 지점에 번개 3번 (불·블록 피해 없음, 겉모습만) */
    private boolean storm(Player p, double pw, int lv) {
        Location eye = p.getEyeLocation();
        World w = p.getWorld();
        RayTraceResult r = w.rayTrace(eye, eye.getDirection(), 20, FluidCollisionMode.NEVER, true, 0.4,
                e -> e instanceof LivingEntity && (e instanceof Enemy || plugin.boss.isFightTarget(e)) && e != p);
        Location at = r != null ? r.getHitPosition().toLocation(w)
                : eye.clone().add(eye.getDirection().multiply(20));
        double dmg = 8 * pw;
        fx.stormCall(p, at);
        for (int i = 0; i < 3; i++) {
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                if (!p.isOnline() || p.isDead() || p.getWorld() != w) return;
                w.strikeLightningEffect(at);
                for (LivingEntity t : enemies(p, at, 2.5, 3)) {
                    t.setNoDamageTicks(0); // 세 번 모두 맞도록 (이 스킬의 연타에만)
                    hit(p, t, dmg);
                }
            }, i * 10L);
        }
        return true;
    }

    // ------------------------------------------------------------ 이벤트

    /** 그림자 걸음 뒤 첫 근접 공격 (스킬 피해·처형에는 쓰이지 않는다) */
    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onMelee(EntityDamageByEntityEvent e) {
        if (DEALING || !(e.getDamager() instanceof Player p)
                || e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        if (!(e.getEntity() instanceof Enemy) || e.getEntity() instanceof Player) return; // 몬스터에게만 (PvP 제외)
        double[] a = ambush.remove(p.getUniqueId());
        if (a == null || a[1] < System.currentTimeMillis()) return;
        e.setDamage(e.getDamage() * a[0]);
        p.getWorld().spawnParticle(Particle.CRIT, e.getEntity().getLocation().add(0, 1, 0), 25, 0.3, 0.4, 0.3, 0.3);
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT, 1f, 0.8f);
    }

    /** 돌진 뒤 낙하 피해만 무시 */
    @EventHandler(ignoreCancelled = true)
    public void onFall(EntityDamageEvent e) {
        if (e.getCause() != EntityDamageEvent.DamageCause.FALL || !(e.getEntity() instanceof Player p)) return;
        Long until = noFallUntil.get(p.getUniqueId());
        if (until != null && until >= System.currentTimeMillis()) {
            e.setCancelled(true);
            p.setFallDistance(0);
        }
    }

    /** 전투 경험치: 몬스터 처치 = 최대 체력 / 2.5, 스포너 몹은 25% */
    @EventHandler
    public void onKill(EntityDeathEvent e) {
        LivingEntity dead = e.getEntity();
        Player p = dead.getKiller();
        if (p == null || !(dead instanceof Enemy) || dead instanceof Player) return;
        AttributeInstance hp = dead.getAttribute(Attribute.MAX_HEALTH);
        double xp = (hp == null ? 20 : hp.getValue()) / 2.5;
        CreatureSpawnEvent.SpawnReason why = dead.getEntitySpawnReason();
        if (why == CreatureSpawnEvent.SpawnReason.SPAWNER || why == CreatureSpawnEvent.SpawnReason.TRIAL_SPAWNER) {
            xp *= 0.25;
        }
        skills.addXp(p, SkillType.COMBAT, xp);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        forget(e.getEntity());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        forget(e.getPlayer()); // 쿨타임(readyAt)은 남겨서 재접속으로 초기화되지 않게
    }

    private void forget(Player p) {
        clearSpeed(p);
        speedGen.merge(p.getUniqueId(), 1, Integer::sum); // 세대를 올려 예약된 해제 작업이 새 버프를 건드리지 않게
        ambush.remove(p.getUniqueId());
        noFallUntil.remove(p.getUniqueId());
    }

    /** 플러그인 종료: 달빛 연격 공격속도 버프를 남기지 않는다 */
    void shutdown() {
        fx.shutdown();
        plugin.getServer().getOnlinePlayers().forEach(this::clearSpeed);
    }
}
