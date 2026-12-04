package kr.woodhaven.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntConsumer;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Slime;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

/**
 * 보스 스킬 패턴(고목의 수호자·서리 거인 개편안). Boss 가 체력 구간과 시간에 맞춰 부른다.
 * 소품은 리소스팩의 스킬 모델(woodhaven:skill_<이름>)을 아이템 디스플레이로 띄우고, 피해는 거리 판정으로 준다.
 * 블록은 바꾸지 않는다 (경기장 보호). 띄운 소품·열매는 Fight 에 기록해서 끝날 때 모두 치운다.
 */
final class BossPatterns {

    private static final String NS = "woodhaven";

    private final Boss boss;
    private final WoodhavenPlugin plugin;
    private final Random random = new Random();
    /** 나무 감옥 열쇠(부술 곳) 슬라임 → 갇힌 사람 (본인은 못 부순다) */
    private final Map<UUID, UUID> cageGuard = new HashMap<>();
    /** 감옥·족쇄로 움직임을 막아 둔 사람: 보스전이 끝나거나 나가면 풀어 준다 */
    private final Set<UUID> locked = new HashSet<>();

    /** 달빛 마녀 스킬 이펙트 모델 (config boss.witch-fx 로 끈다. 꺼도 파티클과 판정은 그대로) */
    private final WitchFx fx;
    /** 불 보스 스킬 이펙트 모델 */
    private final IgnisFx ifx;
    /** 마녀 6스킬 이펙트 모델 (witch_fx2.py) */
    private final WitchFx2 fx2;

    BossPatterns(Boss boss, WoodhavenPlugin plugin) {
        this.boss = boss;
        this.plugin = plugin;
        this.fx = new WitchFx(plugin);
        this.ifx = new IgnisFx(plugin);
        this.fx2 = new WitchFx2(plugin);
    }

    // ------------------------------------------------------------ 공통

    private void later(long ticks, Runnable r) {
        plugin.getServer().getScheduler().runTaskLater(plugin, r, Math.max(1, ticks));
    }

    private void repeat(Boss.Fight f, long delay, long period, int times, IntConsumer body) {
        final int[] n = {0};
        final BukkitTask[] t = new BukkitTask[1];
        t[0] = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            if (!boss.active(f) || f.ended || n[0] >= times) {
                t[0].cancel();
                return;
            }
            body.accept(n[0]++);
        }, Math.max(1, delay), period);
    }

    /** 바닥 윗면에 놓인 같은 가로세로 자리 (전장 바닥은 평평하고 중심 좌표는 바닥 블록 높이) */
    private Location floorOf(Boss.Fight f, Location l) {
        return new Location(l.getWorld(), l.getX(), f.center.getY() + 1, l.getZ());
    }

    private boolean live(Boss.Fight f, Mob b) {
        return boss.active(f) && !f.ended && !b.isDead();
    }

    private Player pick(List<Player> in) {
        return in.get(random.nextInt(in.size()));
    }

    private static Vector dirTo(Location from, Location to) {
        Vector v = to.toVector().subtract(from.toVector()).setY(0);
        return v.lengthSquared() < 1e-6 ? new Vector(1, 0, 0) : v.normalize();
    }

    private static boolean near(Location a, Location b, double r) {
        double dx = a.getX() - b.getX(), dz = a.getZ() - b.getZ();
        return dx * dx + dz * dz <= r * r && Math.abs(a.getY() - b.getY()) <= 3;
    }

    private static Transformation tf(float sx, float sy, float sz, float yawDeg, float tiltDeg) {
        return tf(sx, sy, sz, yawDeg, tiltDeg, 0);
    }

    /** lift: 엔티티 위치보다 위로 더 띄우는 높이(블록) */
    private static Transformation tf(float sx, float sy, float sz, float yawDeg, float tiltDeg, float lift) {
        Quaternionf q = new Quaternionf().rotateY((float) Math.toRadians(yawDeg)).rotateX((float) Math.toRadians(tiltDeg));
        // 모델 밑면(모델 y=0 → 중심 기준 -0.5블록)이 엔티티 위치에 오도록 올린다
        Vector3f t = new Vector3f(0, 0.5f * sy, 0).rotate(q).add(0, lift, 0);
        return new Transformation(t, q, new Vector3f(sx, sy, sz), new Quaternionf());
    }

    /** 모델 안의 한 점(px,py,pz; 모델 픽셀)이 엔티티 위치에 오도록 놓는 변환 (숨결처럼 입 위치를 기준으로 할 때) */
    private static Transformation tfPivot(float s, float yawDeg, float tiltDeg, float px, float py, float pz) {
        Quaternionf q = new Quaternionf().rotateY((float) Math.toRadians(yawDeg)).rotateX((float) Math.toRadians(tiltDeg));
        Vector3f m = new Vector3f((px - 8) / 16f * s, (py - 8) / 16f * s, (pz - 8) / 16f * s);
        Vector3f t = new Vector3f(m).rotate(q).negate();
        return new Transformation(t, q, new Vector3f(s, s, s), new Quaternionf());
    }

    /** 바닥에 delay 틱 뒤에 솟았다가 life 틱 뒤 가라앉는 깔개/영역 소품 (서리 장판 등) */
    void pad(Boss.Fight f, Location spot, String model, float scale, int delay, int life) {
        later(delay, () -> {
            if (!boss.active(f) || f.ended) return;
            rise(f, spot.clone().add(0, 0.03, 0), model, scale, random.nextInt(4) * 90, 0, 8, life);
        });
    }

    /** 소품 하나를 띄운다 (at 이 모델 밑면) */
    private ItemDisplay prop(Boss.Fight f, Location at, String model, float sx, float sy, float sz, float yaw, float tilt) {
        ItemStack it = new ItemStack(Material.PACKED_ICE);
        ItemMeta meta = it.getItemMeta();
        meta.setItemModel(new NamespacedKey(NS, "skill_" + model));
        it.setItemMeta(meta);
        Location l = at.clone();
        l.setYaw(0);
        l.setPitch(0);
        ItemDisplay d = l.getWorld().spawn(l, ItemDisplay.class, e -> {
            e.setItemStack(it);
            e.setPersistent(false);
            e.setViewRange(2f);
            e.setDisplayWidth(8f);
            e.setDisplayHeight(10f);
            e.setBrightness(new Display.Brightness(15, 15));
            e.setTransformation(tf(sx, sy, sz, yaw, tilt));
        });
        f.fx.add(d.getUniqueId());
        return d;
    }

    /** 땅에서 솟았다가 lifeTicks 뒤 가라앉는 소품 */
    private ItemDisplay rise(Boss.Fight f, Location at, String model, float s, float yaw, float tilt, int riseTicks, int lifeTicks) {
        ItemDisplay d = prop(f, at, model, s, 0.02f * s, s, yaw, tilt);
        later(2, () -> {
            if (d.isDead()) return;
            d.setInterpolationDelay(0);
            d.setInterpolationDuration(riseTicks);
            d.setTransformation(tf(s, s, s, yaw, tilt));
        });
        later(lifeTicks, () -> sink(d, s, yaw, tilt));
        return d;
    }

    private void sink(ItemDisplay d, float s, float yaw, float tilt) {
        if (d.isDead()) return;
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(8);
        d.setTransformation(tf(s, 0.02f * s, s, yaw, tilt));
        later(9, () -> {
            if (!d.isDead()) d.remove();
        });
    }

    private void hold(Player p, Location c) {
        Location pl = p.getLocation();
        double dx = pl.getX() - c.getX(), dz = pl.getZ() - c.getZ();
        if (pl.getWorld() != c.getWorld() || dx * dx + dz * dz > 1.4 * 1.4 || Math.abs(pl.getY() - c.getY()) > 2) {
            Location back = c.clone();
            back.setYaw(pl.getYaw());
            back.setPitch(pl.getPitch());
            p.teleport(back);
        }
    }

    private void lock(Player p, int ticks) {
        locked.add(p.getUniqueId());
        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, 6, false, false));
        p.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, ticks, 200, false, false));
    }

    private void unlock(Player p) {
        locked.remove(p.getUniqueId());
        p.removePotionEffect(PotionEffectType.SLOWNESS);
        p.removePotionEffect(PotionEffectType.JUMP_BOOST);
    }

    /** 보스 몸이 아닌 가짜 몸(부술 수 있는 슬라임): 보이지 않고 움직이지 않는다 */
    private Slime hitbox(Boss.Fight f, Location at, int size, double health) {
        Slime s = at.getWorld().spawn(at, Slime.class, m -> {
            m.setSize(size);
            m.setAI(false);
            m.setInvisible(true);
            m.setSilent(true);
            m.setPersistent(false);
            m.setRemoveWhenFarAway(false);
            m.getAttribute(Attribute.MAX_HEALTH).setBaseValue(health);
            m.setHealth(health);
            m.getPersistentDataContainer().set(boss.minionKey, PersistentDataType.BYTE, (byte) 1);
        });
        f.minions.add(s.getUniqueId());
        return s;
    }

    /** c 를 중심으로 반지름 r 고리에 소품 n개를 솟게 한다. tilt 가 0 이 아니면 바깥쪽으로 기울여 세운다 (r=0, n=1 이면 가운데 하나) */
    void ring(Boss.Fight f, Location c, String model, float scale, double r, int n, float tilt, int life) {
        double off = random.nextDouble() * Math.PI * 2;
        for (int i = 0; i < n; i++) {
            double ang = off + Math.PI * 2 * i / n;
            Vector dir = new Vector(Math.cos(ang), 0, Math.sin(ang));
            Location spot = c.clone().add(dir.clone().multiply(r));
            float yaw = tilt != 0 ? (float) Math.toDegrees(Math.atan2(-dir.getX(), -dir.getZ())) : random.nextInt(360);
            rise(f, spot, model, scale, yaw, tilt, 5, life);
        }
    }

    /** 직선 패턴: 각 방향으로 count 칸, 칸마다 2틱 간격으로 소품이 솟고 닿으면 피해 */
    private void line(Boss.Fight f, Mob b, Location origin, List<Vector> dirs, int count, String model, float scale,
            boolean aim, float tilt, double dmg, boolean frozen, Color warn) {
        double y = origin.getY();
        Set<UUID> hit = new HashSet<>();
        for (Vector dir : dirs) {
            float yaw = aim ? (float) Math.toDegrees(Math.atan2(-dir.getX(), -dir.getZ())) : 0;
            for (int i = 0; i < count; i++) {
                Location spot = origin.clone().add(dir.clone().multiply(3 + i * 2.4));
                spot.setY(y);
                boss.telegraph(spot, 1.5, warn);
                final int idx = i;
                later(30 + i * 2L, () -> {
                    if (!live(f, b)) return;
                    rise(f, spot, model, scale, aim ? yaw : random.nextInt(360), aim ? tilt : 0, 5, 26);
                    World w = spot.getWorld();
                    w.spawnParticle(Particle.BLOCK, spot, 14, 0.6, 0.2, 0.6,
                            (frozen ? Material.PACKED_ICE : Material.PODZOL).createBlockData());
                    if (idx % 2 == 0) w.playSound(spot, frozen ? Sound.BLOCK_GLASS_BREAK : Sound.BLOCK_ROOTS_BREAK, 0.8f, 0.7f);
                    for (Player p : boss.inArena(f.arena)) {
                        if (hit.contains(p.getUniqueId()) || !near(p.getLocation(), spot, 1.8)) continue;
                        hit.add(p.getUniqueId());
                        p.damage(dmg, b);
                        p.setVelocity(p.getVelocity().add(new Vector(0, 0.55, 0)));
                        if (frozen) boss.freeze(p, 60, 1, 100);
                    }
                });
            }
        }
    }

    // ------------------------------------------------------------ 고목의 수호자

    /** 가시 뿌리 줄: 노린 방향으로 가시가 일직선으로 차례로 솟는다 */
    void thornLine(Boss.Fight f, Mob b, List<Player> in) {
        Player t = pick(in);
        Vector dir = dirTo(b.getLocation(), t.getLocation());
        boss.announce(f, "수호자가 땅속 뿌리를 뻗습니다! 옆으로 비켜서 피하세요", NamedTextColor.GREEN);
        if (f.model != null) f.model.cast(30);
        line(f, b, b.getLocation(), List.of(dir), 9, "thorn_root", 2.6f, false, 0, 11, false, Color.fromRGB(120, 200, 80));
    }

    /** 가시 뿌리 십자(강화): 네 방향 동시, 대각선 사이가 안전 */
    void thornCross(Boss.Fight f, Mob b) {
        double base = random.nextBoolean() ? 0 : Math.PI / 4;
        List<Vector> dirs = new ArrayList<>();
        for (int i = 0; i < 4; i++) dirs.add(new Vector(Math.cos(base + i * Math.PI / 2), 0, Math.sin(base + i * Math.PI / 2)));
        boss.announce(f, "뿌리가 사방으로 뻗습니다! 갈래 사이로 피하세요", NamedTextColor.GREEN);
        if (f.model != null) f.model.cast(30);
        line(f, b, b.getLocation(), dirs, 8, "thorn_root", 2.6f, false, 0, 11, false, Color.fromRGB(120, 200, 80));
    }

    /** 씨앗 폭탄: 최대 세 명의 발밑에 씨앗이 박히고 3초 뒤 폭발. 겹치면 여러 번 맞는다 */
    void seedBomb(Boss.Fight f, Mob b, List<Player> in) {
        List<Player> pool = new ArrayList<>(in);
        java.util.Collections.shuffle(pool, random);
        List<Player> targets = pool.subList(0, Math.min(3, pool.size()));
        boss.announce(f, "씨앗이 박혔습니다! 서로 떨어지세요", NamedTextColor.GREEN);
        if (f.model != null) f.model.cast(24);
        List<Location> spots = new ArrayList<>();
        for (Player t : targets) {
            Location spot = t.getLocation().clone();
            spots.add(spot);
            t.sendActionBar(Component.text("발밑에 씨앗! 3초 뒤 폭발합니다", NamedTextColor.GREEN));
            boss.telegraph(spot, 4.2, Color.fromRGB(255, 150, 40));
            rise(f, spot, "guardian_seed", 2.0f, random.nextInt(360), 0, 6, 62);
        }
        later(60, () -> {
            if (!live(f, b)) return;
            for (Location spot : spots) {
                World w = spot.getWorld();
                w.spawnParticle(Particle.EXPLOSION, spot, 4, 1.5, 0.2, 1.5, 0);
                w.spawnParticle(Particle.BLOCK, spot.clone().add(0, 0.5, 0), 50, 1.8, 0.4, 1.8, Material.OAK_LEAVES.createBlockData());
                w.playSound(spot, Sound.ENTITY_GENERIC_EXPLODE, 1f, 1.1f);
            }
            for (Player p : boss.inArena(f.arena)) { // 겹친 곳에 서 있으면 겹친 만큼 한꺼번에 맞는다
                int hits = 0;
                for (Location spot : spots) if (near(p.getLocation(), spot, 4.2)) hits++;
                if (hits == 0) continue;
                p.damage(12 * hits, b);
                p.setVelocity(p.getVelocity().add(new Vector(0, 0.5, 0)));
            }
        });
    }

    /** 포자 구름: 경기장 세 곳에 독 구름이 6초 머문다 */
    void spore(Boss.Fight f, Mob b, List<Player> in) {
        List<Location> spots = new ArrayList<>();
        spots.add(pick(in).getLocation().clone());
        for (int i = 0; i < 2; i++) {
            double ang = random.nextDouble() * Math.PI * 2, r = 6 + random.nextDouble() * (f.arena.radius * 0.6);
            Location s = f.center.clone().add(Math.cos(ang) * r, 0, Math.sin(ang) * r);
            s.setY(b.getLocation().getY());
            spots.add(s);
        }
        boss.announce(f, "독 포자 구름이 피어오릅니다! 구름을 피하세요", NamedTextColor.GREEN);
        if (f.model != null) f.model.cast(24);
        for (Location spot : spots) boss.telegraph(spot, 3.5, Color.fromRGB(140, 220, 80));
        later(30, () -> {
            if (!boss.active(f) || f.ended) return;
            for (Location spot : spots) {
                final float yaw = random.nextInt(4) * 90;
                rise(f, spot.clone().add(0, 0.03, 0), "toxic_ground", 3.7f, yaw, 0, 8, 130);
                ItemDisplay cloud = rise(f, spot.clone().add(0, 0.5, 0), "spore_cloud", 4.0f, yaw, 0, 12, 130);
                repeat(f, 20, 20, 5, n -> {
                    if (cloud.isDead()) return;
                    cloud.setInterpolationDelay(0);
                    cloud.setInterpolationDuration(20);
                    cloud.setTransformation(tf(4.0f, 4.0f, 4.0f, yaw + 90f * (n + 1), 0));
                });
            }
        });
        repeat(f, 30, 10, 12, n -> {
            for (Location spot : spots) {
                World w = spot.getWorld();
                w.spawnParticle(Particle.DUST, spot.clone().add(0, 1.0, 0), 40, 2.4, 0.9, 2.4, 0,
                        new Particle.DustOptions(Color.fromRGB(110, 200, 70), 1.8f));
                w.spawnParticle(Particle.SPORE_BLOSSOM_AIR, spot.clone().add(0, 1.4, 0), 12, 2.4, 0.8, 2.4, 0);
            }
            for (Player p : boss.inArena(f.arena)) {
                for (Location spot : spots) {
                    if (near(p.getLocation(), spot, 3.5)) {
                        p.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 50, 0));
                        p.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, 100, 0));
                        p.sendActionBar(Component.text("독 포자에 중독됩니다!", NamedTextColor.GREEN));
                        break;
                    }
                }
            }
        });
    }

    /** 도약 착지: 한 명의 위치로 뛰어올라 내려앉는다 */
    void leap(Boss.Fight f, Mob b, List<Player> in) {
        Player t = pick(in);
        Location spot = t.getLocation().clone();
        spot.setY(b.getLocation().getY());
        boss.telegraph(spot, 6, Color.RED);
        t.sendActionBar(Component.text("수호자가 당신을 향해 뛰어오릅니다!", NamedTextColor.RED));
        boss.announce(f, "수호자가 뛰어오릅니다! 붉은 원 밖으로 달리세요", NamedTextColor.RED);
        if (f.model != null) f.model.windup(30);
        later(30, () -> {
            if (!live(f, b)) return;
            b.teleport(spot);
            World w = spot.getWorld();
            w.spawnParticle(Particle.EXPLOSION, spot, 6, 3, 0.3, 3, 0);
            w.spawnParticle(Particle.BLOCK, spot, 70, 3, 0.4, 3, Material.PODZOL.createBlockData());
            w.playSound(spot, Sound.ENTITY_GENERIC_EXPLODE, 1.3f, 0.6f);
            ring(f, spot, "thorn_root", 2.6f, 5.2, 12, 0, 34);
            for (Player p : boss.inArena(f.arena)) {
                if (near(p.getLocation(), spot, 6)) {
                    p.damage(11, b);
                    p.setVelocity(p.getVelocity().add(new Vector(0, 0.8, 0)));
                }
            }
        });
    }

    /** 생명 열매: 열매 세 개. 15초 안에 다 못 부수면 보스가 체력 5%를 되찾는다 */
    void fruits(Boss.Fight f, Mob b) {
        boss.announce(f, "생명 열매가 돋아났습니다! 15초 안에 부수세요", NamedTextColor.GOLD);
        if (f.model != null) f.model.cast(30);
        List<Slime> boxes = new ArrayList<>();
        List<ItemDisplay> shown = new ArrayList<>();
        double y = b.getLocation().getY();
        for (int i = 0; i < 3; i++) {
            double ang = (i * 120 + random.nextInt(60)) * Math.PI / 180, r = 8 + random.nextDouble() * (f.arena.radius * 0.45);
            Location at = f.center.clone().add(Math.cos(ang) * r, 0, Math.sin(ang) * r);
            at.setY(y);
            boxes.add(hitbox(f, at, 3, 26));
            shown.add(rise(f, at, "life_fruit", 2.0f, random.nextInt(360), 0, 10, 310));
            at.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, at.clone().add(0, 1, 0), 20, 0.6, 0.6, 0.6, 0);
        }
        repeat(f, 5, 5, 60, n -> {
            for (int i = 0; i < boxes.size(); i++) { // 부서진 열매는 터뜨리고 치운다
                if (boxes.get(i).isDead() && !shown.get(i).isDead()) {
                    Location l = shown.get(i).getLocation();
                    l.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, l.clone().add(0, 1, 0), 25, 0.5, 0.6, 0.5, 0);
                    l.getWorld().playSound(l, Sound.BLOCK_AZALEA_LEAVES_BREAK, 1f, 0.8f);
                    shown.get(i).remove();
                }
            }
        });
        later(305, () -> {
            if (!live(f, b)) return;
            int left = 0;
            for (Slime s : boxes) {
                if (!s.isDead()) {
                    left++;
                    s.remove();
                }
            }
            for (ItemDisplay d : shown) if (!d.isDead()) d.remove();
            if (left == 0) {
                boss.announce(f, "생명 열매를 모두 부쉈습니다!", NamedTextColor.GREEN);
                return;
            }
            double max = b.getAttribute(Attribute.MAX_HEALTH).getValue();
            b.setHealth(Math.min(max, b.getHealth() + max * 0.05));
            b.getWorld().spawnParticle(Particle.HEART, b.getLocation().add(0, 3, 0), 20, 1.5, 1.5, 1.5, 0);
            boss.announce(f, "남은 열매가 보스를 치유했습니다! (체력 5% 회복)", NamedTextColor.RED);
        });
    }

    /** 회전 뿌리: 두 줄기 뿌리가 보스 둘레를 돈다. 점프로 넘거나 방향을 읽어 피한다 */
    void spin(Boss.Fight f, Mob b) {
        boss.announce(f, "수호자가 뿌리를 휘두릅니다! 점프로 넘으세요", NamedTextColor.GREEN);
        if (f.model != null) f.model.cast(30);
        double[] dist = {3, 5.5, 8, 10.5, 13};
        final double base = random.nextDouble() * 360;
        World w = b.getWorld();
        for (int arm = 0; arm < 2; arm++) { // 경고: 처음 위치에 선
            for (double d : dist) {
                Location p = b.getLocation().add(Math.cos(Math.toRadians(base + arm * 180)) * d, 0.1, Math.sin(Math.toRadians(base + arm * 180)) * d);
                w.spawnParticle(Particle.DUST, p, 4, 0.3, 0, 0.3, 0, new Particle.DustOptions(Color.fromRGB(255, 160, 40), 1.5f));
            }
        }
        final List<ItemDisplay> roots = new ArrayList<>();
        final Map<UUID, Integer> cool = new HashMap<>();
        later(30, () -> {
            if (!live(f, b)) return;
            for (int arm = 0; arm < 2; arm++) {
                for (double d : dist) {
                    ItemDisplay r = rise(f, b.getLocation(), "thorn_root", 2.2f, random.nextInt(360), 0, 6, 150);
                    r.setTeleportDuration(2);
                    roots.add(r);
                }
            }
        });
        repeat(f, 32, 2, 70, n -> {
            if (roots.isEmpty() || b.isDead()) return;
            double ang = base + n * 6.0;
            double gy = b.getLocation().getY();
            int k = 0;
            for (int arm = 0; arm < 2; arm++) {
                for (double d : dist) {
                    double a = Math.toRadians(ang + arm * 180);
                    Location pos = b.getLocation().add(Math.cos(a) * d, 0, Math.sin(a) * d);
                    pos.setY(gy);
                    ItemDisplay r = roots.get(k++);
                    if (!r.isDead()) r.teleport(pos);
                    for (Player p : boss.inArena(f.arena)) {
                        Location pl = p.getLocation();
                        if (pl.getY() - gy > 0.9) continue; // 점프로 넘었다
                        double dx = pl.getX() - pos.getX(), dz = pl.getZ() - pos.getZ();
                        if (dx * dx + dz * dz > 1.5 * 1.5 || cool.getOrDefault(p.getUniqueId(), -99) > n - 10) continue;
                        cool.put(p.getUniqueId(), n);
                        p.damage(9, b);
                        Vector away = new Vector(dx, 0, dz);
                        if (away.lengthSquared() > 1e-6) p.setVelocity(away.normalize().multiply(0.8).setY(0.4));
                    }
                }
            }
        });
    }

    /** 나무 감옥: 한 명을 뿌리가 가둔다. 감옥 밖에 있는 열쇠를 동료가 부수면 풀려난다 (본인은 못 부순다) */
    /** 뿌리 감옥: 한 사람의 발밑에 원을 표시하고 2초 뒤, 그때 원 안에 서 있는 사람(가장 가운데에 가까운 한 명)이 갇힌다. 원 밖으로 벗어나면 피한다 */
    void cage(Boss.Fight f, Mob b, List<Player> in) {
        Player target = pick(in);
        Location c = target.getLocation().clone();
        boss.announce(f, target.getName() + " 님 발밑에 뿌리 감옥이 맺힙니다! 2초 안에 원 밖으로 벗어나세요", NamedTextColor.GREEN);
        target.sendActionBar(Component.text("발밑에 뿌리 감옥! 2초 안에 원 밖으로 피하세요", NamedTextColor.GREEN));
        if (f.model != null) f.model.cast(30);
        boss.telegraph(c, 2.4, Color.fromRGB(120, 200, 80), 40);
        later(40, () -> {
            if (!live(f, b)) return;
            Player victim = null;
            double best = Double.MAX_VALUE;
            for (Player p : boss.inArena(f.arena)) {
                if (locked.contains(p.getUniqueId()) || !near(p.getLocation(), c, 2.4)) continue;
                double d2 = p.getLocation().distanceSquared(c);
                if (d2 < best) {
                    best = d2;
                    victim = p;
                }
            }
            if (victim == null) {
                boss.announce(f, "뿌리 감옥을 피했습니다!", NamedTextColor.GREEN);
                return;
            }
            cageOn(f, b, victim, c);
        });
    }

    private void cageOn(Boss.Fight f, Mob b, Player victim, Location c) {
        boss.announce(f, victim.getName() + " 님이 뿌리 감옥에 갇혔습니다! 감옥 곁의 뿌리 덩어리를 부수세요", NamedTextColor.GREEN);
        final List<ItemDisplay> pillars = new ArrayList<>();
        final Slime[] key = new Slime[1];
        final boolean[] open = {false};
        Runnable release = () -> {
            if (open[0]) return;
            open[0] = true;
            if (key[0] != null) {
                cageGuard.remove(key[0].getUniqueId());
                key[0].remove();
            }
            if (boss.active(f) && victim.isOnline()) {
                unlock(victim);
                victim.sendActionBar(Component.text("감옥에서 풀려났습니다!", NamedTextColor.GREEN));
            }
            for (ItemDisplay d : pillars) sink(d, 2.4f, 0, 0);
            c.getWorld().playSound(c, Sound.BLOCK_ROOTS_BREAK, 1.2f, 0.6f);
        };
        for (int i = 1; i <= 6; i++) {
            final int idx = i;
            later(i * 2L, () -> {
                if (open[0] || !live(f, b)) return;
                pillars.add(rise(f, c, "wood_prison_root_0" + idx, 2.4f, 0, 0, 8, 220));
            });
        }
        lock(victim, 230);
        Vector away = dirTo(c, b.getLocation());
        Location kl = c.clone().add(away.multiply(2.7));
        key[0] = hitbox(f, kl, 3, 30);
        cageGuard.put(key[0].getUniqueId(), victim.getUniqueId());
        c.getWorld().playSound(c, Sound.BLOCK_ROOTS_PLACE, 1.2f, 0.6f);
        repeat(f, 2, 2, 100, n -> {
            if (open[0]) return;
            if (key[0] == null) return;
            if (key[0].isDead() || !victim.isOnline() || victim.isDead() || n >= 99) {
                release.run();
                return;
            }
            hold(victim, c);
            victim.sendActionBar(Component.text("뿌리 감옥! 동료가 부숴 줄 때까지 기다리세요", NamedTextColor.GREEN));
            key[0].getWorld().spawnParticle(Particle.HAPPY_VILLAGER, key[0].getLocation().add(0, 1, 0), 3, 0.4, 0.5, 0.4, 0);
        });
        later(260, release);
    }

    /** 보스전이 끝났을 때(또는 접속을 끊을 때) 묶어 둔 사람을 푼다 */
    /** 지금 이동 불가(속박) 상태인 사람이 있나: 이동 불가·띄우기 패턴이 겹치지 않게 보스가 확인한다 */
    boolean anyLocked(Boss.Fight f) {
        for (UUID id : locked) {
            Player p = org.bukkit.Bukkit.getPlayer(id);
            if (p != null && f.arena.inside(p.getLocation(), 6)) return true;
        }
        return false;
    }

    void release(Player p) {
        if (locked.contains(p.getUniqueId())) unlock(p);
    }

    /** 이 전투(맵)에서 묶어 둔 사람과 감옥 열쇠만 정리한다 (다른 맵의 전투는 그대로) */
    void endFight(Boss.Fight f) {
        for (UUID id : new ArrayList<>(locked)) {
            Player p = plugin.getServer().getPlayer(id);
            if (p == null) {
                locked.remove(id);
            } else if (f.arena.inside(p.getLocation(), 6)) {
                unlock(p);
            }
        }
        cageGuard.values().removeIf(id -> {
            Player p = plugin.getServer().getPlayer(id);
            return p == null || f.arena.inside(p.getLocation(), 6);
        });
    }

    /** 본인은 자기 감옥 열쇠를 못 부순다 */
    void cageGuard(EntityDamageByEntityEvent e) {
        UUID victim = cageGuard.get(e.getEntity().getUniqueId());
        if (victim == null) return;
        Entity d = e.getDamager();
        if (d instanceof Projectile pr && pr.getShooter() instanceof Entity s) d = s;
        if (d.getUniqueId().equals(victim)) {
            e.setCancelled(true);
            if (d instanceof Player p) p.sendActionBar(Component.text("스스로는 감옥을 부술 수 없습니다. 동료에게 맡기세요", NamedTextColor.RED));
        }
    }

    // ------------------------------------------------------------ 서리 거인

    /** 얼음 창: 노린 방향 앞쪽에 세 갈래로 얼음 창이 차례로 솟는다 */
    void iceSpears(Boss.Fight f, Mob b, List<Player> in) {
        Player t = pick(in);
        Vector dir = dirTo(b.getLocation(), t.getLocation());
        List<Vector> dirs = new ArrayList<>();
        for (int i = -1; i <= 1; i++) dirs.add(dir.clone().rotateAroundY(Math.toRadians(i * 30)));
        boss.announce(f, "거인이 얼음 창을 뻗습니다! 갈래 사이로 피하세요", NamedTextColor.AQUA);
        if (f.model != null) f.model.cast(30);
        line(f, b, b.getLocation(), dirs, 7, "ice_spear", 2.5f, true, -18, 10, true, Color.fromRGB(120, 200, 255));
    }

    /** 서리 족쇄: 한 명의 발밑에 경고 원이 뜨고 1.5초 뒤 족쇄가 맺힌다. 그 사이 원 밖으로 벗어나면 피한다 (확정 속박이 아님).
     *  원 안에 남은 사람은 5초 묶이고, 곁에 동료가 서 있으면 두 배 빨리 풀린다 */
    void shackle(Boss.Fight f, Mob b, List<Player> in) {
        shackle(f, b, in, false);
    }

    /** 달빛 족쇄: 서리 족쇄와 같은 방식(2초 경고 뒤 그 자리에 있는 사람만, 곁에 동료가 서면 빨리 풀림), 얼음 대신 달빛 */
    void moonBind(Boss.Fight f, Mob b, List<Player> in) {
        shackle(f, b, in, true);
    }

    private void shackle(Boss.Fight f, Mob b, List<Player> in, boolean moon) {
        Player target = pick(in);
        Location spot = target.getLocation().clone();
        String what = moon ? "달빛 족쇄" : "서리 족쇄";
        NamedTextColor col = moon ? NamedTextColor.LIGHT_PURPLE : NamedTextColor.AQUA;
        boss.announce(f, target.getName() + " 님 발밑에 " + what + "가 맺힙니다! 2초 안에 원 밖으로 벗어나세요", col);
        target.sendActionBar(Component.text("발밑에 " + what + "! 2초 안에 원 밖으로 피하세요", col));
        if (f.model != null) f.model.cast(moon ? 10 : 30);
        boss.telegraph(spot, moon ? 3.9 : 2.6, moon ? MOON : Color.fromRGB(120, 200, 255), 40);
        // 달빛 족쇄: 바닥 마법진(반경 2.6)이 2초 동안 퍼지며 돈다
        final ItemDisplay sigil = moon ? fx.spawn(f, spot.clone().add(0, 0.05, 0), 0, WitchFx.BIND_SIGIL, 1.2f, 1f, 1.2f) : null;
        if (sigil != null) later(2, () -> fx.set(sigil, WitchFx.BIND_SIGIL, 4.284f, 1f, 4.284f, 120, 0, 0, 36));
        later(40, () -> {
            if (!live(f, b)) {
                fx.remove(sigil);
                return;
            }
            World w = spot.getWorld();
            w.spawnParticle(moon ? Particle.END_ROD : Particle.SNOWFLAKE, spot.clone().add(0, 0.5, 0), 40, 1.2, 0.4, 1.2, 0.05);
            w.playSound(spot, moon ? Sound.BLOCK_AMETHYST_BLOCK_BREAK : Sound.BLOCK_GLASS_BREAK, 1f, 1.2f);
            boolean any = false;
            for (Player p : boss.inArena(f.arena)) {
                if (near(p.getLocation(), spot, moon ? 3.9 : 2.6) && !locked.contains(p.getUniqueId())) {
                    shackleOn(f, b, p, moon, any ? null : sigil);
                    any = true;
                }
            }
            if (!any) {
                boss.announce(f, what + "를 피했습니다!", NamedTextColor.GREEN);
                fx.fade(sigil, WitchFx.BIND_SIGIL, 120, 6);
            }
        });
    }

    private void shackleOn(Boss.Fight f, Mob b, Player victim, boolean moon, ItemDisplay sigil) {
        Location c = victim.getLocation().clone();
        String what = moon ? "달빛 족쇄" : "서리 족쇄";
        NamedTextColor col = moon ? NamedTextColor.LIGHT_PURPLE : NamedTextColor.AQUA;
        boss.announce(f, victim.getName() + " 님이 " + what + "에 묶였습니다! 곁에 서서 도와 주세요", col);
        ItemDisplay cuffs = moon ? null : rise(f, c, "ice_shackles", 2.0f, victim.getLocation().getYaw() + 180, 0, 6, 160);
        // 달빛 족쇄: 발목 고리 둘과 사슬 (조립 원본 좌표 그대로, 같은 anchor 로 한 덩어리처럼 배율 1.2)
        final ItemDisplay[] mc = new ItemDisplay[3];
        if (moon) {
            float y = victim.getLocation().getYaw() + 180;
            mc[0] = fx.spawn(f, c.clone().add(0, 0.05, 0), y, WitchFx.CUFF_L, 1.2f, 1.2f, 1.2f);
            mc[1] = fx.spawn(f, c.clone().add(0, 0.05, 0), y, WitchFx.CUFF_R, 1.2f, 1.2f, 1.2f);
            mc[2] = fx.spawn(f, c.clone().add(0, 0.05, 0), y, WitchFx.CHAIN, 1.2f, 1.2f, 1.2f);
        }
        final Runnable dropModels = () -> {
            if (cuffs != null) sink(cuffs, 2.0f, 0, 0);
            fx.fade(mc[0], WitchFx.CUFF_L, 0, 6);
            fx.fade(mc[1], WitchFx.CUFF_R, 0, 6);
            fx.fade(mc[2], WitchFx.CHAIN, 0, 6);
            fx.fade(sigil, WitchFx.BIND_SIGIL, 120, 6);
        };
        lock(victim, 130);
        if (!moon) victim.setFreezeTicks(Math.max(victim.getFreezeTicks(), 120));
        final int[] left = {100};
        final boolean[] open = {false};
        repeat(f, 5, 5, 40, n -> {
            if (open[0]) return;
            if (!victim.isOnline() || victim.isDead()) {
                open[0] = true;
                dropModels.run();
                return;
            }
            boolean ally = false;
            for (Player p : boss.inArena(f.arena)) {
                if (!p.equals(victim) && near(p.getLocation(), c, 3)) {
                    ally = true;
                    break;
                }
            }
            left[0] -= ally ? 10 : 5;
            if (!moon) victim.setFreezeTicks(Math.max(victim.getFreezeTicks(), 60));
            else c.getWorld().spawnParticle(Particle.END_ROD, c.clone().add(0, 1, 0), 4, 0.5, 0.8, 0.5, 0.01);
            hold(victim, c);
            victim.sendActionBar(Component.text(ally ? "동료가 도와주고 있습니다!" : what + "! 곁에 동료가 서면 빨리 풀립니다", col));
            if (left[0] <= 0 || !victim.isOnline() || victim.isDead()) {
                open[0] = true;
                unlock(victim);
                if (!moon) victim.setFreezeTicks(0);
                c.getWorld().playSound(c, moon ? Sound.BLOCK_AMETHYST_BLOCK_BREAK : Sound.BLOCK_GLASS_BREAK, 1.2f, 0.9f);
                c.getWorld().spawnParticle(moon ? Particle.END_ROD : Particle.SNOWFLAKE, c.clone().add(0, 1, 0), 40, 0.8, 0.8, 0.8, 0.05);
                if (cuffs != null) sink(cuffs, 2.0f, victim.getLocation().getYaw() + 180, 0);
                dropModels.run();
            }
        });
        later(170, () -> {
            if (!open[0]) {
                open[0] = true;
                if (boss.active(f) && victim.isOnline()) unlock(victim);
                dropModels.run();
            }
        });
    }

    /** 냉기 숨결: 방향을 정하고 2초 뒤 부채꼴로 숨을 뿜는다 */
    void breath(Boss.Fight f, Mob b, List<Player> in) {
        Player t = pick(in);
        Location from = b.getLocation().clone();
        Vector dir = dirTo(from, t.getLocation());
        double len = 16, half = Math.toRadians(28);
        boss.announce(f, "거인이 숨을 들이쉽니다! 부채꼴 밖으로 피하세요", NamedTextColor.AQUA);
        if (f.model != null) f.model.cast(50);
        World w = from.getWorld();
        repeat(f, 1, 4, 10, n -> { // 방향이 고정된 경고선
            for (int s = -1; s <= 1; s += 2) {
                Vector edge = dir.clone().rotateAroundY(half * s);
                for (double d = 2; d <= len; d += 1.5) {
                    w.spawnParticle(Particle.DUST, from.clone().add(edge.clone().multiply(d)).add(0, 0.2, 0), 1, 0, 0, 0, 0,
                            new Particle.DustOptions(Color.fromRGB(120, 200, 255), 1.3f));
                }
            }
            for (double a = -half; a <= half; a += 0.12) {
                w.spawnParticle(Particle.DUST, from.clone().add(dir.clone().rotateAroundY(a).multiply(len)).add(0, 0.2, 0), 1, 0, 0, 0, 0,
                        new Particle.DustOptions(Color.fromRGB(120, 200, 255), 1.3f));
            }
        });
        // 얼음 기류 모델: 입(보스 머리 앞)에서 바라보는 방향으로, 5겹이 2틱 간격으로 차례로 나타난다
        final float yaw = (float) Math.toDegrees(Math.atan2(-dir.getX(), -dir.getZ()));
        final Location mouth = from.clone().add(dir.clone().multiply(2.0)).add(0, 3.6, 0);
        mouth.setYaw(0);
        mouth.setPitch(0);
        for (int k = 1; k <= 6; k++) {
            final String model = k <= 5 ? "frost_breath_wave_0" + k : "frost_breath_crystals";
            later(40 + k * 2L, () -> {
                if (!live(f, b)) return;
                ItemStack it = new ItemStack(Material.PACKED_ICE);
                ItemMeta meta = it.getItemMeta();
                meta.setItemModel(new NamespacedKey(NS, "skill_" + model));
                it.setItemMeta(meta);
                ItemDisplay d = mouth.getWorld().spawn(mouth, ItemDisplay.class, e -> {
                    e.setItemStack(it);
                    e.setPersistent(false);
                    e.setViewRange(2f);
                    e.setDisplayWidth(24f);
                    e.setDisplayHeight(24f);
                    e.setBrightness(new Display.Brightness(15, 15));
                    e.setTransformation(tfPivot(11f, yaw, -13f, 8, 10, 14));
                });
                f.fx.add(d.getUniqueId());
                later(34, () -> {
                    if (!d.isDead()) d.remove();
                });
            });
        }
        repeat(f, 40, 10, 3, n -> {
            if (b.isDead()) return;
            for (double d = 2; d <= len; d += 2) {
                for (double a = -half; a <= half; a += 0.2) {
                    w.spawnParticle(Particle.SNOWFLAKE, from.clone().add(dir.clone().rotateAroundY(a).multiply(d)).add(0, 1.2, 0), 1, 0.2, 0.3, 0.2, 0.02);
                }
            }
            w.playSound(from, Sound.ENTITY_PLAYER_HURT_FREEZE, 1f, 0.6f);
            for (Player p : boss.inArena(f.arena)) {
                Vector v = p.getLocation().toVector().subtract(from.toVector()).setY(0);
                double dist = v.length();
                if (dist > len || Math.abs(p.getLocation().getY() - from.getY()) > 3) continue;
                if (dist > 0.5 && v.normalize().dot(dir) < Math.cos(half)) continue;
                p.damage(5, b);
                boss.freeze(p, 40, 1, 80);
                p.setVelocity(p.getVelocity().add(dir.clone().multiply(0.25)));
            }
        });
    }

    /** 도넛 충격파: 번갈아 안쪽(4칸 안)이 안전하거나 바깥(8칸 밖)이 안전하다 */
    void donut(Boss.Fight f, Mob b, boolean innerSafe) {
        Location spot = b.getLocation().clone();
        if (innerSafe) {
            boss.telegraph(spot, 14, Color.RED);
            boss.telegraph(spot, 4, Color.LIME);
            boss.announce(f, "거인에게 바짝 붙으세요! 가까이가 안전합니다", NamedTextColor.RED);
        } else {
            boss.telegraph(spot, 8, Color.RED);
            boss.announce(f, "거인이 주먹을 들어올립니다! 멀리 떨어지세요", NamedTextColor.RED);
        }
        if (f.model != null) f.model.windup(30);
        later(30, () -> {
            if (!live(f, b)) return;
            World w = spot.getWorld();
            w.spawnParticle(Particle.EXPLOSION, spot, 6, 3, 0.3, 3, 0);
            w.spawnParticle(Particle.BLOCK, spot, 80, 4, 0.4, 4, Material.PACKED_ICE.createBlockData());
            w.playSound(spot, Sound.ENTITY_GENERIC_EXPLODE, 1.2f, 0.6f);
            if (innerSafe) {
                ring(f, spot, "ice_spear", 2.6f, 13.2, 24, -12, 36);
                ring(f, spot, "ice_spear", 2.0f, 4.6, 10, -12, 36);
            } else {
                ring(f, spot, "ice_spear", 2.6f, 7.4, 16, -12, 36);
            }
            for (Player p : boss.inArena(f.arena)) {
                Location pl = p.getLocation();
                double dx = pl.getX() - spot.getX(), dz = pl.getZ() - spot.getZ(), d2 = dx * dx + dz * dz;
                if (Math.abs(pl.getY() - spot.getY()) > 3) continue;
                boolean hit = innerSafe ? d2 > 16 && d2 <= 196 : d2 <= 64;
                if (hit) {
                    p.damage(14, b);
                    p.setVelocity(p.getVelocity().add(new Vector(0, 0.9, 0)));
                }
            }
        });
    }

    /** 연속 내려찍기: 세 번 연달아 충격파가 안쪽에서 바깥으로 퍼진다 */
    void chain(Boss.Fight f, Mob b) {
        Location spot = b.getLocation().clone();
        boss.telegraph(spot, 12, Color.RED);
        boss.announce(f, "거인이 땅을 연달아 내려찍습니다! 바깥으로 빠지세요", NamedTextColor.RED);
        if (f.model != null) f.model.windup(30);
        double[][] band = {{0, 4}, {4, 8}, {8, 12}};
        for (int i = 0; i < 3; i++) {
            final double lo = band[i][0], hi = band[i][1];
            later(30 + i * 12L, () -> {
                if (!live(f, b)) return;
                World w = spot.getWorld();
                w.spawnParticle(Particle.BLOCK, spot, 60, hi / 2, 0.3, hi / 2, Material.PACKED_ICE.createBlockData());
                w.playSound(spot, Sound.ENTITY_GENERIC_EXPLODE, 1f, 0.7f);
                ring(f, spot, "ice_spear", 2.4f, hi - 1.5, (int) Math.max(8, hi * 2), -12, 30);
                for (double a = 0; a < 360; a += 12) {
                    w.spawnParticle(Particle.SNOWFLAKE, spot.clone().add(Math.cos(Math.toRadians(a)) * hi, 0.3, Math.sin(Math.toRadians(a)) * hi), 2, 0.2, 0.1, 0.2, 0.02);
                }
                for (Player p : boss.inArena(f.arena)) {
                    Location pl = p.getLocation();
                    double dx = pl.getX() - spot.getX(), dz = pl.getZ() - spot.getZ(), d2 = dx * dx + dz * dz;
                    if (Math.abs(pl.getY() - spot.getY()) > 3 || d2 < lo * lo || d2 > hi * hi) continue;
                    p.damage(8, b);
                    p.setVelocity(p.getVelocity().add(new Vector(0, 0.7, 0)));
                }
            });
        }
    }

    /** 눈보라 + 온기: 10초 동안 온기 구역 세 곳 밖에 있으면 계속 얼어붙는다 */
    void warmth(Boss.Fight f, Mob b) {
        List<Location> zones = new ArrayList<>();
        double y = b.getLocation().getY();
        for (int tries = 0; zones.size() < 3 && tries < 40; tries++) {
            double ang = random.nextDouble() * Math.PI * 2, r = 4 + random.nextDouble() * (f.arena.radius * 0.55);
            Location s = f.center.clone().add(Math.cos(ang) * r, 0, Math.sin(ang) * r);
            s.setY(y);
            boolean far = true;
            for (Location z : zones) if (z.distanceSquared(s) < 12 * 12) far = false;
            if (far) zones.add(s);
        }
        boss.announce(f, "눈보라가 몰아칩니다! 온기 구역(불꽃)으로 들어가세요", NamedTextColor.AQUA);
        for (Location z : zones) rise(f, z.clone().add(0, 0.03, 0), "warmth_aura", 3.9f, 0, 0, 10, 210);
        if (f.model != null) f.model.cast(40);
        repeat(f, 10, 10, 20, n -> {
            for (Location z : zones) {
                World w = z.getWorld();
                for (double a = 0; a < 360; a += 20) {
                    w.spawnParticle(Particle.FLAME, z.clone().add(Math.cos(Math.toRadians(a)) * 3.2, 0.2, Math.sin(Math.toRadians(a)) * 3.2), 1, 0, 0.05, 0, 0.01);
                }
                w.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, z.clone().add(0, 0.5, 0), 2, 0.5, 0.2, 0.5, 0.01);
            }
            for (Player p : boss.inArena(f.arena)) {
                boolean warm = false;
                for (Location z : zones) if (near(p.getLocation(), z, 3.2)) warm = true;
                if (warm) {
                    p.setFreezeTicks(0);
                    p.sendActionBar(Component.text("온기 구역입니다", NamedTextColor.GOLD));
                } else {
                    p.setFreezeTicks(Math.max(p.getFreezeTicks(), 120));
                    p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 30, 0));
                    p.damage(1.5);
                    p.getWorld().spawnParticle(Particle.SNOWFLAKE, p.getLocation().add(0, 1.5, 0), 30, 2, 1.2, 2, 0.05);
                    p.sendActionBar(Component.text("눈보라에 얼어붙습니다! 온기 구역으로!", NamedTextColor.AQUA));
                }
            }
        });
    }

    /** 얼음 운석: 하늘에서 얼음덩이 여러 개가 떨어진다. 붉은 원을 보고 피한다 */
    void meteors(Boss.Fight f, Mob b, List<Player> in) {
        final double R = 4.0; // 낙하 범위 반지름
        final int T = 44; // 떨어지기까지 틱(2.2초): 붉은 원을 보고 벗어날 시간
        boss.announce(f, "하늘에서 큰 얼음이 떨어집니다! 붉은 원 밖으로 벗어나세요", NamedTextColor.AQUA);
        if (f.model != null) f.model.cast(30);
        double y = b.getLocation().getY();
        List<Location> spots = new ArrayList<>();
        for (Player p : in) {
            if (spots.size() < 3) spots.add(p.getLocation().clone());
        }
        while (spots.size() < 5) {
            double ang = random.nextDouble() * Math.PI * 2, r = random.nextDouble() * (f.arena.radius * 0.7);
            spots.add(f.center.clone().add(Math.cos(ang) * r, 0, Math.sin(ang) * r));
        }
        for (Location spot : spots) {
            spot.setY(y);
            // 붉은 경고 원: 바깥 원은 그대로, 안쪽 원이 커지면서 떨어질 때를 알려 준다
            repeat(f, 1, 4, T / 4, n -> {
                World w = spot.getWorld();
                double inner = R * (n + 1) / (T / 4.0);
                for (int k = 0; k < 40; k++) {
                    double ang = k * Math.PI / 20;
                    w.spawnParticle(Particle.DUST, spot.clone().add(Math.cos(ang) * R, 0.15, Math.sin(ang) * R), 1, 0, 0, 0, 0,
                            new Particle.DustOptions(Color.RED, 2.0f));
                    w.spawnParticle(Particle.DUST, spot.clone().add(Math.cos(ang) * inner, 0.15, Math.sin(ang) * inner), 1, 0, 0, 0, 0,
                            new Particle.DustOptions(Color.fromRGB(255, 150, 60), 1.6f));
                }
            });
            // 엔티티는 땅에 두고 모델만 하늘에서 내려오게 한다 (높이 올린 엔티티는 화면에서 가려질 수 있다)
            final float yaw = random.nextInt(360), size = 3.0f;
            ItemDisplay m = prop(f, spot, "ice_meteor", size, size, size, yaw, 0);
            m.setDisplayHeight(44f);
            m.setDisplayWidth(10f);
            m.setViewRange(4f);
            m.setTransformation(tf(size, size, size, yaw, 0, 34));
            later(3, () -> {
                if (m.isDead()) return;
                m.setInterpolationDelay(0);
                m.setInterpolationDuration(T - 3);
                m.setTransformation(tf(size, size, size, yaw + 160, 0, 0));
            });
            later(T, () -> {
                if (!live(f, b)) return;
                if (!m.isDead()) m.remove();
                World w = spot.getWorld();
                w.spawnParticle(Particle.EXPLOSION, spot, 5, 2, 0.2, 2, 0);
                w.spawnParticle(Particle.BLOCK, spot, 90, 2.5, 0.5, 2.5, Material.PACKED_ICE.createBlockData());
                w.spawnParticle(Particle.SNOWFLAKE, spot, 70, 2.2, 0.6, 2.2, 0.1);
                w.playSound(spot, Sound.BLOCK_GLASS_BREAK, 1.5f, 0.5f);
                w.playSound(spot, Sound.ENTITY_GENERIC_EXPLODE, 1f, 0.7f);
                for (Player p : boss.inArena(f.arena)) {
                    if (near(p.getLocation(), spot, R)) {
                        p.damage(10, b);
                        boss.freeze(p, 80, 1, 120);
                        p.setVelocity(p.getVelocity().add(new Vector(0, 0.6, 0)));
                    }
                }
            });
        }
    }

    // ------------------------------------------------------------ 달빛 마녀 (모델 이펙트는 WitchFx: 판정·피해·타이밍은 그대로)

    private static final Color MOON = Color.fromRGB(176, 126, 236);

    private void moonRing(World w, Location at, double r, int n) {
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n;
            w.spawnParticle(Particle.END_ROD, at.clone().add(Math.cos(a) * r, 0.2, Math.sin(a) * r), 1, 0, 0, 0, 0.01);
        }
    }

    /** 달빛 낙하: 최대 3명의 발밑에 마법진(moonfall_mark)이 퍼지고 1.5초 뒤 하늘에서 빛기둥(column)이 내려와 피해를 주고 띄운다.
     *  충돌: impact + debris, 잔류: afterglow */
    void moonfall(Boss.Fight f, Mob b, List<Player> in) {
        List<Player> pool = new ArrayList<>(in);
        java.util.Collections.shuffle(pool, random);
        boss.announce(f, "달빛이 쏟아집니다! 발밑 원 밖으로 피하세요", NamedTextColor.LIGHT_PURPLE);
        for (Player p : pool.subList(0, Math.min(3, pool.size()))) {
            Location spot = floorOf(f, p.getLocation());
            p.sendActionBar(Component.text("발밑에 달빛! 2초 안에 피하세요", NamedTextColor.LIGHT_PURPLE));
            boss.telegraph(spot, 4.5, MOON, 40);
            final ItemDisplay mark = fx2.spawn(f, spot.clone().add(0, 0.05, 0), "moonfall_mark", random.nextInt(4) * 90f, 0.8f);
            later(2, () -> fx2.scale(mark, 6.0f, 12)); // 반경 4.5
            later(40, () -> {
                if (!live(f, b)) {
                    fx2.remove(mark);
                    return;
                }
                World w = spot.getWorld();
                w.spawnParticle(Particle.END_ROD, spot.clone().add(0, 3, 0), 60, 0.9, 3, 0.9, 0.02);
                w.playSound(spot, Sound.ENTITY_EVOKER_CAST_SPELL, 1f, 1.4f);
                final ItemDisplay column = fx2.spawn(f, spot.clone(), "moonfall_column", 0f, 1.5f);
                later(1, () -> fx2.scale(column, 8.571f, 3)); // 높이 15칸
                final ItemDisplay impact = fx2.spawn(f, spot.clone().add(0, 0.05, 0), "moonfall_impact", 0f, 1.5f);
                final ItemDisplay debris = fx2.spawn(f, spot.clone().add(0, 0.1, 0), "moonfall_debris", 0f, 1.2f);
                later(1, () -> {
                    fx2.scale(impact, 6.0f, 5);
                    fx2.scale(debris, 4.5f, 5);
                });
                final ItemDisplay glow = fx2.spawn(f, spot.clone().add(0, 0.05, 0), "moonfall_afterglow", 0f, 1.5f);
                later(4, () -> fx2.scale(glow, 6.0f, 6));
                later(10, () -> {
                    fx2.fade(column, 4);
                    fx2.fade(mark, 4);
                });
                later(14, () -> {
                    fx2.fade(impact, 4);
                    fx2.fade(debris, 4);
                });
                later(50, () -> fx2.fade(glow, 10));
                for (Player q : boss.inArena(f.arena)) {
                    if (!near(q.getLocation(), spot, 4.5)) continue;
                    q.damage(11, b);
                    q.setVelocity(q.getVelocity().add(new Vector(0, 0.8, 0)));
                }
            });
        }
    }

    /** 초승달 베기: 마녀에서 한 명을 향해 긴 예고선(crescent_warning)이 그어지고 2초 뒤 초승달 칼날(blade)이 선을 따라 22칸 날아간다
     *  (뒤에 trail, 선 위의 사람이 맞으면 hit, 끝에서 dissolve) */
    void crescent(Boss.Fight f, Mob b, List<Player> in) {
        Player t = pick(in);
        Location base = b.getLocation().clone().add(0, 1.0, 0);
        Vector dir = dirTo(base, t.getLocation());
        final double len = 22;
        final float yaw = WitchFx2.yawOf(dir.getX(), dir.getZ());
        final Location floor = floorOf(f, base);
        boss.announce(f, "초승달이 베어 갑니다! 선에서 벗어나세요", NamedTextColor.LIGHT_PURPLE);
        final Vector lateral = new Vector(-dir.getZ(), 0, dir.getX()); // 예고선: 폭이 넓어진 만큼 세 줄을 나란히 (옆으로 2.1칸씩)
        final ItemDisplay[] warn = new ItemDisplay[3];
        for (int i = 0; i < 3; i++) warn[i] = fx2.spawn(f, floor.clone().add(lateral.clone().multiply((i - 1) * 2.1)).add(0, 0.03, 0), "crescent_warning", yaw, 14.667f); // 길이 22칸
        later(40, () -> {
            for (ItemDisplay w0 : warn) fx2.remove(w0);
            if (!live(f, b)) return;
            World w = base.getWorld();
            final Location end = floor.clone().add(dir.clone().multiply(len));
            final ItemDisplay blade = fx2.spawn(f, floor.clone().add(0, 0.2, 0), "crescent_blade", yaw, 5.4f);
            final ItemDisplay trail = fx2.spawn(f, floor.clone().add(0, 0.2, 0), "crescent_trail", yaw, 5.4f);
            later(1, () -> {
                fx2.glide(blade, end.clone().add(0, 0.2, 0), 6);
                fx2.glide(trail, end.clone().add(0, 0.2, 0), 6);
            });
            later(8, () -> {
                fx2.fade(blade, 3);
                fx2.fade(trail, 3);
                if (!live(f, b)) return;
                final ItemDisplay d = fx2.spawn(f, end.clone().add(0, 0.05, 0), "crescent_dissolve", 0f, 1.2f);
                fx2.scale(d, 5.7f, 5);
                later(12, () -> fx2.fade(d, 6));
            });
            for (double d = 2; d <= len; d += 1.2) {
                w.spawnParticle(Particle.END_ROD, base.clone().add(dir.clone().multiply(d)), 2, 0.2, 0.3, 0.2, 0.02);
            }
            w.playSound(base, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1.4f, 0.7f);
            for (Player q : boss.inArena(f.arena)) {
                Vector v = q.getLocation().toVector().subtract(base.toVector());
                v.setY(0);
                double along = v.dot(dir);
                if (along < 0 || along > len) continue;
                double side = v.clone().subtract(dir.clone().multiply(along)).length();
                if (side <= 3.15 && Math.abs(q.getLocation().getY() - base.getY()) <= 4) {
                    q.damage(10, b);
                    final ItemDisplay hit = fx2.spawn(f, q.getLocation().clone().add(0, 0.5, 0), "crescent_hit", 0f, 1.2f);
                    later(1, () -> fx2.scale(hit, 2.72f, 4));
                    later(10, () -> fx2.fade(hit, 4));
                }
            }
        });
    }

    /** 별똥별: 전투장 곳곳에 9개의 표식(star_mark)이 차례로 뜨고, 각각 하늘에서 별(falling_star + tail)이 떨어져
     *  착지 충격(impact + fragments)과 바닥 자국(crater)을 남기며 피해를 준다 */
    void starfall(Boss.Fight f, Mob b) {
        boss.announce(f, "별똥별이 쏟아집니다! 원 밖으로 피하세요", NamedTextColor.LIGHT_PURPLE);
        Location c = floorOf(f, f.center);
        for (int i = 0; i < 9; i++) {
            double ang = random.nextDouble() * Math.PI * 2, r = 4 + random.nextDouble() * 30;
            Location spot = c.clone().add(Math.cos(ang) * r, 0, Math.sin(ang) * r);
            later(i * 8L, () -> {
                if (!live(f, b)) return;
                boss.telegraph(spot, 4.2, MOON, 40);
                final ItemDisplay mark = fx2.spawn(f, spot.clone().add(0, 0.05, 0), "star_mark", random.nextInt(4) * 90f, 0.8f);
                later(2, () -> fx2.scale(mark, 5.6f, 10)); // 반경 4.2
                // 떨어지는 별과 꼬리: 마지막 10틱 동안 12칸 위에서 내려온다
                final float ss = 2.24f;
                final ItemDisplay[] star = new ItemDisplay[2];
                final float tailUp = 10 * ss / 16f; // 꼬리는 별 위에 붙는다
                final float spin = random.nextInt(360);
                later(30, () -> {
                    if (!live(f, b)) return;
                    Location top = spot.clone().add(0, 12, 0);
                    star[0] = fx2.spawn(f, top, "falling_star", spin, ss);
                    star[1] = fx2.spawn(f, top.clone().add(0, tailUp, 0), "star_tail", spin, 2.4f);
                    later(1, () -> {
                        fx2.glide(star[0], spot.clone().add(0, 0.1, 0), 9);
                        fx2.glide(star[1], spot.clone().add(0, 0.1 + tailUp, 0), 9);
                    });
                });
                later(40, () -> {
                    fx2.remove(star[0]);
                    fx2.remove(star[1]);
                    fx2.fade(mark, 3);
                    if (!live(f, b)) return;
                    World w = spot.getWorld();
                    final ItemDisplay impact = fx2.spawn(f, spot.clone().add(0, 0.05, 0), "star_impact", 0f, 1.2f);
                    final ItemDisplay shards = fx2.spawn(f, spot.clone().add(0, 0.1, 0), "star_fragments", 0f, 1.0f);
                    final ItemDisplay crater = fx2.spawn(f, spot.clone().add(0, 0.03, 0), "star_crater", 0f, 1.2f);
                    later(1, () -> {
                        fx2.scale(impact, 5.6f, 4);
                        fx2.scale(shards, 4.2f, 4);
                        fx2.scale(crater, 5.6f, 6);
                    });
                    later(9, () -> {
                        fx2.fade(impact, 4);
                        fx2.fade(shards, 4);
                    });
                    later(70, () -> fx2.fade(crater, 10));
                    w.spawnParticle(Particle.END_ROD, spot.clone().add(0, 4, 0), 30, 0.4, 4, 0.4, 0.02);
                    w.spawnParticle(Particle.EXPLOSION, spot, 2, 0.8, 0.2, 0.8, 0);
                    w.playSound(spot, Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 1.5f);
                    for (Player q : boss.inArena(f.arena)) if (near(q.getLocation(), spot, 4.2)) {
                            q.damage(9, b);
                            q.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 1)); // 충격에 맞으면 3초 둔화
                        }
                });
            });
        }
    }

    /** 달빛 순간이동: 한 명 근처에 착지 원이 뜨고 1.5초 뒤 출발 자리에 소용돌이가 사라지고 도착 자리에 소용돌이와 폭발 링(반경 5.5)이 나타난다 */
    void blink(Boss.Fight f, Mob b, List<Player> in) {
        Player t = pick(in);
        double ang = random.nextDouble() * Math.PI * 2, r = 6 + random.nextDouble() * 6;
        Location spot = t.getLocation().clone().add(Math.cos(ang) * r, 0, Math.sin(ang) * r);
        Vector off = spot.toVector().subtract(f.center.toVector()).setY(0);
        double lim = f.arena.radius - 6;
        if (off.length() > lim) { // 섬 가장자리 밖이면 안쪽으로
            off.normalize().multiply(lim);
            spot = f.center.clone().add(off);
            spot.setY(t.getLocation().getY());
        }
        final Location land = spot;
        boss.announce(f, "마녀가 " + t.getName() + " 님 근처로 순간이동합니다! 착지 원 밖으로 피하세요", NamedTextColor.LIGHT_PURPLE);
        boss.telegraph(land, 5.5, MOON, 30);
        later(30, () -> {
            if (!live(f, b)) return;
            World w = land.getWorld();
            Location old = b.getLocation().clone();
            final float vs = 3.0f; // 마녀 키(약 6블록)에 맞춘 소용돌이 배율
            final ItemDisplay out = fx.spawn(f, old, old.getYaw(), WitchFx.VORTEX_OUT, vs, vs, vs); // 출발 위치
            w.spawnParticle(Particle.PORTAL, b.getLocation().add(0, 1.5, 0), 40, 0.5, 1, 0.5, 0.3);
            Location to = land.clone();
            to.setYaw(b.getLocation().getYaw());
            b.teleport(to);
            final ItemDisplay in2 = fx.spawn(f, land, to.getYaw(), WitchFx.VORTEX_IN, 0.6f, 0.6f, 0.6f); // 도착 위치: 커지며 나타남
            final ItemDisplay blast = fx.spawn(f, land.clone().add(0, 0.05, 0), 0, WitchFx.BLAST, 1.5f, 1f, 1.5f);
            later(1, () -> {
                fx.set(in2, WitchFx.VORTEX_IN, vs, vs, vs, 90, 0, 0, 6);
                fx.set(blast, WitchFx.BLAST, 5.312f, 1f, 5.312f, 0, 0, 0, 6); // 반경 5.5
                fx.fade(out, WitchFx.VORTEX_OUT, 90, 8);
            });
            later(14, () -> {
                fx.fade(in2, WitchFx.VORTEX_IN, 180, 6);
                fx.fade(blast, WitchFx.BLAST, 0, 6);
            });
            moonRing(w, land, 5.5, 40);
            w.spawnParticle(Particle.EXPLOSION, land.clone().add(0, 1, 0), 3, 1.5, 0.5, 1.5, 0);
            w.playSound(land, Sound.ENTITY_ENDERMAN_TELEPORT, 1.2f, 0.6f);
            w.playSound(land, Sound.ENTITY_GENERIC_EXPLODE, 1f, 1.1f);
            for (Player q : boss.inArena(f.arena)) {
                if (!near(q.getLocation(), land, 5.5)) continue;
                q.damage(12, b);
                Vector away = q.getLocation().toVector().subtract(land.toVector()).setY(0);
                if (away.lengthSquared() < 1e-6) away = new Vector(1, 0, 0);
                q.setVelocity(away.normalize().multiply(0.9).setY(0.45));
            }
        });
    }

    /** 어둠 안개: 전투장 곳곳에 어두운 구름이 떠서 3초 동안 전원이 앞이 흐려지고 느려진다 (피해 없음). 구름은 12개까지, 성기게 배치 */
    void darkMist(Boss.Fight f, Mob b) {
        boss.announce(f, "어둠 안개가 깔립니다! 시야가 흐려집니다", NamedTextColor.LIGHT_PURPLE);
        for (Player p : boss.inArena(f.arena)) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 60, 0, false, false));
            p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 0, false, false));
            p.getWorld().spawnParticle(Particle.WITCH, p.getLocation().add(0, 1, 0), 30, 1.5, 1, 1.5, 0.05);
        }
        b.getWorld().playSound(b.getLocation(), Sound.ENTITY_WITCH_CELEBRATE, 1.5f, 0.6f);
        Location c = f.center.clone().add(0, 1, 0);
        for (int k = 0; k < 12; k++) {
            final int idx = k % 6;
            double ang = random.nextDouble() * Math.PI * 2, r = 4 + random.nextDouble() * (f.arena.radius - 10);
            Location at = c.clone().add(Math.cos(ang) * r, 0.5 + random.nextDouble() * 3, Math.sin(ang) * r);
            final float full = 4.0f * 16f / WitchFx.CLOUD_SIZE[idx]; // 한 변 약 4블록
            final ItemDisplay cloud = fx.spawn(f, at, random.nextInt(4) * 90f, WitchFx.CLOUD[idx], full * 0.3f, full * 0.3f, full * 0.3f);
            if (cloud == null) continue;
            later(1, () -> {
                fx.set(cloud, WitchFx.CLOUD[idx], full, full, full, 30, 0, 0, 10);
                fx.glide(cloud, at.clone().add((random.nextDouble() - 0.5) * 6, 0.5, (random.nextDouble() - 0.5) * 6), 55);
            });
            later(54, () -> fx.fade(cloud, WitchFx.CLOUD[idx], 60, 8));
        }
    }

    // ------------------------------------------------------------ 마녀만의 스킬

    /** 독 물약 투척: 최대 4명을 향해 물약병(potion_bottle)이 날아가 터지고(splash + bottle_shards), 그 자리에 4초 동안
     *  독 구름(poison_residue + poison_cloud a/b/c)이 남는다 */
    void potions(Boss.Fight f, Mob b, List<Player> in) {
        List<Player> pool = new ArrayList<>(in);
        java.util.Collections.shuffle(pool, random);
        boss.announce(f, "마녀가 독 물약을 던집니다! 떨어지는 곳에서 피하세요", NamedTextColor.DARK_GREEN);
        Location hand = b.getLocation().clone().add(0, 4.5, 0);
        for (Player p : pool.subList(0, Math.min(4, pool.size()))) {
            Location spot = floorOf(f, p.getLocation());
            boss.telegraph(spot, 4.2, Color.fromRGB(80, 200, 80), 40);
            final int flight = 40; // 병이 날아가는 시간 = 경고 시간(2초): 병이 닿는 순간 터진다
            final float bs = 1.9f; // 병 높이 약 1.4블록
            final double lift = 6 * bs / 16.0; // 병 중심을 경로에 맞춘다 (모델 원점은 바닥)
            final ItemDisplay bottle = fx2.spawn(f, hand.clone().subtract(0, lift, 0), "potion_bottle", 0f, bs);
            for (int t = 1; t <= flight; t++) {
                final int tt = t;
                later(t, () -> {
                    if (!live(f, b)) {
                        fx2.remove(bottle);
                        return;
                    }
                    double k = tt / (double) flight;
                    Location at = hand.clone().add(spot.clone().subtract(hand).toVector().multiply(k));
                    at.add(0, Math.sin(Math.PI * k) * 5, 0);
                    spot.getWorld().spawnParticle(Particle.DUST, at, 3, 0.1, 0.1, 0.1, 0, new Particle.DustOptions(Color.fromRGB(60, 190, 70), 1.6f));
                    fx2.glide(bottle, at.clone().subtract(0, lift, 0), 1);
                });
            }
            later(40, () -> {
                fx2.remove(bottle); // 적중 후 병 제거
                if (!live(f, b)) return;
                World w = spot.getWorld();
                final ItemDisplay splash = fx2.spawn(f, spot.clone().add(0, 0.05, 0), "poison_splash", 0f, 1.0f);
                final ItemDisplay shards = fx2.spawn(f, spot.clone().add(0, 0.1, 0), "bottle_shards", 0f, 1.0f);
                later(1, () -> {
                    fx2.scale(splash, 5.6f, 5); // 반경 4.2
                    fx2.scale(shards, 4.2f, 5);
                });
                later(10, () -> {
                    fx2.fade(splash, 4);
                    fx2.fade(shards, 4);
                });
                // 잔류: 독 구름 장판 + 구름 덩어리 3개 (4초)
                final List<ItemDisplay> left = new ArrayList<>();
                final ItemDisplay residue = fx2.spawn(f, spot.clone().add(0, 0.05, 0), "poison_residue", random.nextInt(4) * 90f, 1.0f);
                left.add(residue);
                final String[] cl = {"poison_cloud_a", "poison_cloud_b", "poison_cloud_c"};
                for (int i = 0; i < 3; i++) {
                    double a = random.nextDouble() * Math.PI * 2, r = 0.75 + random.nextDouble() * 1.5;
                    left.add(fx2.spawn(f, spot.clone().add(Math.cos(a) * r, 0.05, Math.sin(a) * r), cl[i], random.nextInt(4) * 90f, 1.0f));
                }
                later(6, () -> {
                    fx2.scale(residue, 5.6f, 8);
                    for (int i = 1; i < left.size(); i++) fx2.scale(left.get(i), 5.04f, 8);
                });
                later(72, () -> {
                    for (ItemDisplay d : left) fx2.fade(d, 8);
                });
                w.spawnParticle(Particle.SPLASH, spot.clone().add(0, 0.6, 0), 60, 1.2, 0.5, 1.2, 0.1);
                w.playSound(spot, Sound.ENTITY_SPLASH_POTION_BREAK, 1.3f, 0.8f);
                for (Player q : boss.inArena(f.arena)) {
                    if (!near(q.getLocation(), spot, 4.2)) continue;
                    q.damage(8, b);
                    q.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 60, 0));
                }
            });
            repeat(f, 50, 10, 4, n -> { // 독 구름: 4초
                World w = spot.getWorld();
                w.spawnParticle(Particle.DUST, spot.clone().add(0, 0.5, 0), 14, 1.2, 0.3, 1.2, 0, new Particle.DustOptions(Color.fromRGB(60, 160, 60), 1.8f));
                for (Player q : boss.inArena(f.arena)) {
                    if (!near(q.getLocation(), spot, 4.2)) continue;
                    q.damage(2.5, b);
                    q.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 20, 0, false, false));
                }
            });
        }
    }

    /** 빗자루 돌진: 넓은 경고선(폭 3, 최대 24)이 2초 표시되고, 마녀가 빗자루를 타고 선을 따라 돌진하며 꼬리가 뒤에 남는다. 스친 사람은 옆으로 날아간다 */
    void broom(Boss.Fight f, Mob b, List<Player> in) {
        Player t = pick(in);
        Location start = b.getLocation().clone();
        Vector dir = dirTo(start, t.getLocation());
        double room = f.arena.radius - 5;
        double len = 24;
        Vector off = start.toVector().subtract(f.center.toVector()).setY(0);
        for (double d = len; d > 6; d -= 2) { // 끝이 섬 밖으로 나가지 않게 줄인다
            Vector end = off.clone().add(dir.clone().multiply(d));
            if (end.length() <= room) {
                len = d;
                break;
            }
            len = d - 2;
        }
        // 벽(단단한 블록)에 막힌다: 길 위 폭 3블록, 마녀 몸 높이(1~3칸)에 블록이 있으면 그 앞 2칸에서 멈춘다
        final Vector sideDir = new Vector(-dir.getZ(), 0, dir.getX());
        for (double d = 2; d <= len; d += 1.0) {
            boolean blocked = false;
            for (double w = -1.5; w <= 1.5 && !blocked; w += 1.5) {
                Location c = start.clone().add(dir.clone().multiply(d)).add(sideDir.clone().multiply(w));
                for (int h = 1; h <= 3; h++) {
                    if (!c.clone().add(0, h, 0).getBlock().isPassable()) {
                        blocked = true;
                        break;
                    }
                }
            }
            if (blocked) {
                len = Math.max(0, d - 2);
                break;
            }
        }
        final double L = Math.max(3, len);
        final float yaw = WitchFx.yawOf(dir);
        boss.announce(f, "마녀가 빗자루를 타고 돌진합니다! 선에서 벗어나세요", NamedTextColor.LIGHT_PURPLE);
        // 경고선: 폭 3블록, 길이는 실제 돌진 길이에 맞춰 Z 배율을 줄인다
        final ItemDisplay warn = fx.spawn(f, start.clone().add(0, 0.05, 0), yaw, WitchFx.WARN, 7.559f, 1f, (float) (12.8 * L / 24.0));
        later(40, () -> fx.fade(warn, WitchFx.WARN, 0, 3));
        for (int step = 0; step < 4; step++) {
            later(step * 10L, () -> {
                if (!live(f, b)) return;
                for (double d = 2; d <= L; d += 1.0) {
                    for (double w = -1.5; w <= 1.5; w += 1.5) {
                        Vector side = new Vector(-dir.getZ(), 0, dir.getX()).multiply(w);
                        start.getWorld().spawnParticle(Particle.DUST, start.clone().add(dir.clone().multiply(d)).add(side).add(0, 0.2, 0), 1, 0, 0, 0, 0,
                                new Particle.DustOptions(Color.fromRGB(150, 90, 220), 1.5f));
                    }
                }
            });
        }
        Set<UUID> hit = new HashSet<>();
        final int steps = 14;
        final float bsc = 3.0f; // 마녀 모델(3배)에 맞춘 빗자루 배율
        final ItemDisplay[] broom = new ItemDisplay[1];
        repeat(f, 40, 1, steps, n -> {
            Location at = start.clone().add(dir.clone().multiply(L * (n + 1) / steps));
            at.setYaw(start.getYaw());
            b.teleport(at);
            if (n == 0) broom[0] = fx.spawn(f, at.clone().add(0, 1.3, 0), yaw, WitchFx.BROOM, bsc, bsc, bsc); // 마녀 골반 아래
            else fx.glide(broom[0], at.clone().add(0, 1.3, 0), 1);
            if (n % 2 == 0) { // 이동 궤적을 따라 꼬리 조각 5종을 번갈아 남긴다
                final int k = (n / 2) % 5;
                final ItemDisplay tail = fx.spawn(f, at.clone().add(0, 1.0, 0), yaw, WitchFx.DASH_TAIL[k], bsc, bsc, bsc);
                later(8, () -> fx.fade(tail, WitchFx.DASH_TAIL[k], 0, 4));
            }
            if (n == steps - 1) later(4, () -> fx.fade(broom[0], WitchFx.BROOM, 0, 5));
            World w = at.getWorld();
            w.spawnParticle(Particle.CLOUD, at.clone().add(0, 1, 0), 8, 0.6, 0.6, 0.6, 0.02);
            w.spawnParticle(Particle.WITCH, at.clone().add(0, 1.5, 0), 6, 0.5, 0.5, 0.5, 0.05);
            if (n % 3 == 0) w.playSound(at, Sound.ENTITY_PHANTOM_FLAP, 1.2f, 0.7f);
            for (Player q : boss.inArena(f.arena)) {
                if (hit.contains(q.getUniqueId()) || !near(q.getLocation(), at, 2.6)) continue;
                hit.add(q.getUniqueId());
                q.damage(14, b);
                Vector side = new Vector(-dir.getZ(), 0, dir.getX());
                if (side.dot(q.getLocation().toVector().subtract(at.toVector())) < 0) side.multiply(-1);
                q.setVelocity(side.normalize().multiply(1.0).setY(0.4));
            }
        });
    }

    /** 가마솥: 전투장에 가마솥 3개(몸체·액체·거품 모델, 독 반경 3.5)가 나타나 끓는다. 12초 동안 남은 가마솥마다 마녀가 매초 체력을 1% 회복하고 곁의 사람이 독 피해를 입는다.
     *  모두 부수면 회복이 멈추고, 남은 가마솥은 터져서(폭발 모델) 마녀가 크게 회복한다 */
    void cauldron(Boss.Fight f, Mob b) {
        boss.announce(f, "마녀가 가마솥을 끓입니다! 가마솥을 부수지 않으면 마녀가 회복해요", NamedTextColor.DARK_GREEN);
        Location c = f.center.clone().add(0, 1, 0);
        final int count = 3;
        final Slime[] pot = new Slime[count];
        final BlockDisplay[] show = new BlockDisplay[count];   // 모델이 꺼져 있을 때의 대체 표시
        final ItemDisplay[][] part = new ItemDisplay[count][4]; // 몸체, 액체, 거품, 독 반경
        final Location[] spot = new Location[count];
        final float ps = 4.328f; // 몸체 높이 2.4블록
        double base = random.nextDouble() * Math.PI * 2;
        for (int i = 0; i < count; i++) {
            double ang = base + i * Math.PI * 2 / count, r = 9 + random.nextDouble() * 5; // 세 개를 모두 부술 수 있게 한가운데 가까이
            spot[i] = c.clone().add(Math.cos(ang) * r, 0, Math.sin(ang) * r);
            pot[i] = hitbox(f, spot[i], 5, 40);
            part[i][0] = fx.spawn(f, spot[i], 0, WitchFx.POT_BODY[i], ps * 0.5f, ps * 0.5f, ps * 0.5f);
            part[i][1] = fx.spawn(f, spot[i], 0, WitchFx.POT_LIQUID[i], ps * 0.5f, ps * 0.5f, ps * 0.5f);
            part[i][2] = fx.spawn(f, spot[i], 0, WitchFx.POT_BUBBLES[i], ps * 0.5f, ps * 0.5f, ps * 0.5f);
            part[i][3] = fx.spawn(f, spot[i].clone().add(0, 0.05, 0), 0, WitchFx.POT_POISON, 1.5f, 1f, 1.5f);
            if (part[i][0] == null) { // 모델을 못 띄우면 예전처럼 바닐라 가마솥 블록
                show[i] = spot[i].getWorld().spawn(spot[i].clone().add(-1.2, 0, -1.2), BlockDisplay.class, d -> {
                    d.setBlock(Material.CAULDRON.createBlockData());
                    d.setPersistent(false);
                    d.setViewRange(2f);
                    d.setTransformation(new Transformation(new org.joml.Vector3f(0, 0, 0), new org.joml.Quaternionf(),
                            new org.joml.Vector3f(2.4f, 2.4f, 2.4f), new org.joml.Quaternionf()));
                });
                f.fx.add(show[i].getUniqueId());
            }
            final int idx = i;
            later(1, () -> {
                fx.set(part[idx][0], WitchFx.POT_BODY[idx], ps, ps, ps, 0, 0, 0, 8);
                fx.set(part[idx][1], WitchFx.POT_LIQUID[idx], ps, ps, ps, 0, 0, 0, 8);
                fx.set(part[idx][2], WitchFx.POT_BUBBLES[idx], ps, ps, ps, 0, 0, 0, 8);
                fx.set(part[idx][3], WitchFx.POT_POISON, 3.598f, 1f, 3.598f, 0, 0, 0, 8); // 독 반경 3.5
            });
            boss.telegraph(spot[i], 3.5, Color.fromRGB(60, 170, 60), 30);
        }
        final int seconds = 15;
        final boolean[] allGone = {false};
        repeat(f, 20, 20, seconds, n -> {
            int alive = 0;
            for (int i = 0; i < count; i++) {
                if (pot[i] == null || pot[i].isDead()) {
                    if (show[i] != null && show[i].isValid()) show[i].remove();
                    for (int k = 0; k < 4; k++) fx.fade(part[i][k], k == 0 ? WitchFx.POT_BODY[i] : k == 1 ? WitchFx.POT_LIQUID[i] : k == 2 ? WitchFx.POT_BUBBLES[i] : WitchFx.POT_POISON, 0, 5);
                    part[i] = new ItemDisplay[4];
                    continue;
                }
                alive++;
                World w = spot[i].getWorld();
                // 액체가 올라갔다 내려가고(위아래), 거품은 몸체 위로 커졌다 작아졌다 한다
                float up = (float) (0.12 * Math.sin(n * 1.7));
                fx.set(part[i][1], WitchFx.POT_LIQUID[i], ps, ps, ps, 0, up, 0, 18);
                float bub = n % 2 == 0 ? 1.0f : 1.25f;
                fx.set(part[i][2], WitchFx.POT_BUBBLES[i], ps * bub, ps * bub, ps * bub, 0, 0, 0, 18);
                w.spawnParticle(Particle.DUST, spot[i].clone().add(0, 2.4, 0), 12, 0.7, 0.3, 0.7, 0, new Particle.DustOptions(Color.fromRGB(70, 190, 70), 1.8f));
                w.spawnParticle(Particle.BUBBLE_POP, spot[i].clone().add(0, 2.2, 0), 8, 0.7, 0.2, 0.7, 0.02);
                for (Player q : boss.inArena(f.arena)) {
                    if (near(q.getLocation(), spot[i], 3.5)) {
                        q.damage(3, b);
                        q.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 40, 0, false, false));
                    }
                }
            }
            if (alive > 0 && !b.isDead()) {
                double max = b.getAttribute(Attribute.MAX_HEALTH).getValue();
                b.setHealth(Math.min(max, b.getHealth() + max * 0.01 * alive));
                b.getWorld().spawnParticle(Particle.HEART, b.getLocation().add(0, 8, 0), alive, 0.6, 0.4, 0.6, 0);
            }
            if (alive == 0 && !allGone[0]) {
                allGone[0] = true;
                boss.announce(f, "가마솥을 모두 부쉈습니다!", NamedTextColor.GREEN);
            }
            if (n == seconds - 1) finishCauldron(f, b, pot, show, part, spot);
        });
    }

    private void finishCauldron(Boss.Fight f, Mob b, Slime[] pot, BlockDisplay[] show, ItemDisplay[][] part, Location[] spot) {
        int left = 0;
        for (int i = 0; i < pot.length; i++) {
            boolean alive = pot[i] != null && !pot[i].isDead();
            if (alive) {
                left++;
                World w = spot[i].getWorld();
                final ItemDisplay boom = fx.spawn(f, spot[i].clone().add(0, 0.1, 0), 0, WitchFx.POT_EXPLODE, 2.0f, 2.0f, 2.0f);
                final int idx = i;
                later(1, () -> fx.set(boom, WitchFx.POT_EXPLODE, 6.0f, 6.0f, 6.0f, 0, 0, 0, 5)); // 반경 3.5
                later(9, () -> fx.fade(boom, WitchFx.POT_EXPLODE, 0, 4));
                w.spawnParticle(Particle.EXPLOSION, spot[i].clone().add(0, 1.5, 0), 3, 0.6, 0.4, 0.6, 0);
                w.playSound(spot[i], Sound.ENTITY_GENERIC_EXPLODE, 1f, 0.8f);
                for (Player q : boss.inArena(f.arena)) if (near(q.getLocation(), spot[i], 4)) q.damage(14, b);
                pot[i].remove();
            }
            for (int k = 0; k < 4; k++) fx.remove(part[i][k]);
            if (show[i] != null && show[i].isValid()) show[i].remove();
        }
        if (left > 0 && !b.isDead()) {
            double max = b.getAttribute(Attribute.MAX_HEALTH).getValue();
            b.setHealth(Math.min(max, b.getHealth() + max * 0.05 * left));
            boss.announce(f, "남은 가마솥이 터지고 마녀가 크게 회복했습니다! (" + left + "개)", NamedTextColor.RED);
        }
    }

    /** 저주 낙인: 두 사람의 머리 위에 낙인이 뜬다. 5초 안에 두 사람이 서로 3칸 안으로 모이면 풀리고, 떨어져 있으면 저주가 터져 둘 다 큰 피해와 시듦을 받는다 */
    void curse(Boss.Fight f, Mob b, List<Player> in) {
        if (in.size() < 2) { // 혼자서는 모일 사람이 없으니 대신 달빛 낙하
            moonfall(f, b, in);
            return;
        }
        List<Player> pool = new ArrayList<>(in);
        java.util.Collections.shuffle(pool, random);
        Player a = pool.get(0), c = pool.get(1);
        boss.announce(f, a.getName() + " 님과 " + c.getName() + " 님에게 저주 낙인! 5초 안에 서로 곁으로 모이세요", NamedTextColor.DARK_PURPLE);
        final float bs = 2.864f; // 낙인 폭 1.5블록
        final List<Player> marked = List.of(a, c);
        final ItemDisplay[] brand = new ItemDisplay[2];
        for (int i = 0; i < 2; i++) {
            Player p = marked.get(i);
            p.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 110, 0, false, false));
            p.sendActionBar(Component.text("저주 낙인! 5초 안에 낙인 받은 동료 곁으로 가세요", NamedTextColor.DARK_PURPLE));
            p.playSound(p.getLocation(), Sound.ENTITY_WITCH_CELEBRATE, 1f, 0.7f);
            brand[i] = fx.spawn(f, p.getLocation().add(0, 2.6, 0), p.getLocation().getYaw() + 180, WitchFx.BRAND, bs * 0.4f, bs * 0.4f, bs * 0.4f);
        }
        later(1, () -> {
            for (int i = 0; i < 2; i++) fx.set(brand[i], WitchFx.BRAND, bs, bs, bs, 0, 0, 0, 6);
        });
        final boolean[] done = {false};
        final Runnable burst = () -> { // 해제·발동 때 낙인을 거두고 저주 폭발 표시 (반경 1.5)
            for (int i = 0; i < 2; i++) {
                fx.fade(brand[i], WitchFx.BRAND, 0, 4);
                if (!marked.get(i).isOnline()) continue;
                final ItemDisplay bu = fx.spawn(f, marked.get(i).getLocation().add(0, 0.1, 0), 0, WitchFx.BURST, 1.0f, 1.0f, 1.0f);
                later(1, () -> fx.set(bu, WitchFx.BURST, 2.57f, 2.57f, 2.57f, 0, 0, 0, 4));
                later(9, () -> fx.fade(bu, WitchFx.BURST, 0, 4));
            }
        };
        repeat(f, 5, 5, 20, n -> {
            if (done[0] || !a.isOnline() || !c.isOnline()) return;
            double dist = a.getLocation().distance(c.getLocation());
            int steps = 12;
            for (int i = 0; i <= steps; i++) {
                Location pt = a.getLocation().clone().add(c.getLocation().clone().subtract(a.getLocation()).toVector().multiply(i / (double) steps)).add(0, 1.2, 0);
                pt.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, pt, 1, 0, 0, 0, 0);
            }
            for (int i = 0; i < 2; i++) { // 낙인이 머리 위를 따라다닌다
                Player p = marked.get(i);
                p.getWorld().spawnParticle(Particle.WITCH, p.getLocation().add(0, 2.4, 0), 6, 0.3, 0.2, 0.3, 0.02);
                fx.glide(brand[i], p.getLocation().add(0, 2.6, 0), 5);
            }
            if (dist <= 3.0) {
                done[0] = true;
                boss.announce(f, "저주가 풀렸습니다!", NamedTextColor.GREEN);
                for (Player p : marked) {
                    p.removePotionEffect(PotionEffectType.GLOWING);
                    p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.4f);
                }
                burst.run();
            }
        });
        later(100, () -> {
            if (done[0] || !live(f, b)) {
                if (!done[0]) {
                    done[0] = true;
                    for (int i = 0; i < 2; i++) fx.remove(brand[i]);
                }
                return;
            }
            done[0] = true;
            boss.announce(f, "저주가 터집니다!", NamedTextColor.DARK_PURPLE);
            burst.run();
            for (Player p : marked) {
                if (!p.isOnline()) continue;
                p.removePotionEffect(PotionEffectType.GLOWING);
                p.getWorld().spawnParticle(Particle.SOUL, p.getLocation().add(0, 1, 0), 40, 0.6, 0.8, 0.6, 0.05);
                p.getWorld().playSound(p.getLocation(), Sound.ENTITY_WITHER_HURT, 1f, 0.6f);
                p.damage(18, b);
                p.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 100, 0));
            }
        });
    }

    // ------------------------------------------------------------ 불 보스(이그니스) 스킬 4가지: 모두 2초 예고 뒤에 터진다 (이펙트 모델 + 파티클)

    private static final Color FIRE_ORANGE = Color.fromRGB(255, 110, 20);
    private static final Color FIRE_RED = Color.fromRGB(235, 40, 20);

    private static Particle.DustOptions dust(Color c, float size) {
        return new Particle.DustOptions(c, size);
    }

    /** 마인크래프트 방향(yaw)으로: 모델의 +z 가 (dx, dz) 쪽을 향하게 */
    private static float yawOf(double dx, double dz) {
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    /** 투사체 한 발: 모델(model)이 from 에서 d 방향으로 speed 칸/틱 날아가며 닿으면 터진다. 모델 +Z 가 진행 방향이고 중심 높이(centerY 모델 단위)를 투사체 위치에 맞춘다 */
    private void shootFireball(Boss.Fight f, Mob b, Location from, Vector d, double speed, int range, float dmg, String model, float scale, float centerY) {
        final Location pos = from.clone();
        final Vector dn = d.clone().normalize();
        final Vector step = dn.clone().multiply(speed);
        final float yaw = yawOf(dn.getX(), dn.getZ()), pitch = (float) -Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, dn.getY()))));
        final double lift = centerY * scale / 16.0;
        final ItemDisplay m = ifx.spawn(f, pos.clone().subtract(0, lift, 0), model, yaw, pitch, scale);
        if (m != null) m.setTeleportDuration(1);
        final boolean[] done = {false};
        repeat(f, 1, 1, range, n -> {
            if (done[0]) return;
            pos.add(step);
            World w = pos.getWorld();
            if (m != null && m.isValid()) {
                Location at = pos.clone().subtract(0, lift, 0);
                at.setYaw(yaw);
                at.setPitch(pitch);
                m.teleport(at);
            }
            boolean boom = pos.getBlock().getType().isSolid() || n == range - 1;
            for (Player q : boss.inArena(f.arena)) {
                if (q.getLocation().add(0, 1, 0).distanceSquared(pos) <= 2.9) { // 반경 약 1.7칸
                    q.damage(dmg, b);
                    q.setFireTicks(40);
                    q.setVelocity(step.clone().normalize().multiply(0.6).setY(0.3));
                    boom = true;
                    break;
                }
            }
            if (boom) {
                done[0] = true;
                w.spawnParticle(Particle.EXPLOSION, pos, 1, 0, 0, 0, 0);
                w.playSound(pos, Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 1.3f);
                ifx.remove(m);
            }
        });
        later(range + 2L, () -> ifx.remove(m));
    }

    /** 보스 입 근처(불덩이가 나가는 자리) */
    private static Location mouthOf(Mob b) {
        return b.getLocation().clone().add(0, 3.2, 0);
    }

    /** 불덩이 연사(투사체): 3발을 0.4초 간격으로, 쏘는 순간의 플레이어를 노리고 쏜다 */
    void fireShot(Boss.Fight f, Mob b, List<Player> in) {
        boss.announce(f, "이그니스가 불덩이를 연달아 쏩니다! 움직이며 피하세요", NamedTextColor.GOLD);
        for (int i = 0; i < 3; i++) {
            later(i * 8L, () -> {
                if (!live(f, b)) return;
                final List<Player> now = boss.inArena(f.arena);
                if (now.isEmpty()) return;
                Location from = mouthOf(b);
                Vector d = pick(now).getLocation().add(0, 1, 0).toVector().subtract(from.toVector());
                from.getWorld().playSound(from, Sound.ENTITY_BLAZE_SHOOT, 1.4f, 0.6f);
                shootFireball(f, b, from, d, 1.0, 45, 8, "fireball", IgnisFx.FIREBALL, 4f);
            });
        }
    }

    /** 불꽃 산탄(투사체): 한 명을 향해 5발을 부채꼴(14도 간격)로 동시에 쏜다 */
    void fireVolley(Boss.Fight f, Mob b, List<Player> in) {
        boss.announce(f, "이그니스가 불꽃을 흩뿌립니다! 불덩이 사이로 피하세요", NamedTextColor.GOLD);
        final Location from = mouthOf(b);
        final Vector d = pick(in).getLocation().add(0, 1, 0).toVector().subtract(from.toVector());
        later(16, () -> {
            if (!live(f, b)) return;
            from.getWorld().playSound(from, Sound.ENTITY_BLAZE_SHOOT, 1.6f, 0.5f);
            for (int k = -2; k <= 2; k++) {
                shootFireball(f, b, from, d.clone().rotateAroundY(Math.toRadians(14 * k)), 0.9, 40, 7, "flame_pellet", IgnisFx.PELLET, 2.5f);
            }
        });
    }

    /** 불기둥 하나: 모델(fire_pillars)이 솟았다가 사라진다 */
    private void pillarFx(Boss.Fight f, Location s, float size) {
        final ItemDisplay p = ifx.spawn(f, s.clone().add(0, 0.05, 0), "fire_pillars", random.nextInt(4) * 90f, 0.3f * IgnisFx.PILLAR * size);
        later(1, () -> ifx.scale(p, IgnisFx.PILLAR * size, 5));
        later(20, () -> ifx.fade(p, 8));
    }

    /** 용암 장판 한 번(위치 공격): 바닥에 예고 원이 뜨고 warn 틱 뒤 불기둥이 솟는다 (반경 3, 피해 10, 띄움) */
    private void lavaBurst(Boss.Fight f, Mob b, List<Location> spots, int warn) {
        final List<ItemDisplay> marks = new ArrayList<>();
        for (Location base : spots) {
            ItemDisplay mk = ifx.spawn(f, base.clone().add(0, 0.05, 0), "eruption_mark", random.nextInt(4) * 90f, 0.3f * IgnisFx.MARK);
            marks.add(mk);
            later(1, () -> ifx.scale(mk, IgnisFx.MARK, Math.min(14, warn)));
            boss.telegraph(base, 3.0, FIRE_RED, warn);
        }
        later(warn, () -> {
            if (!live(f, b)) return;
            for (ItemDisplay mk : marks) ifx.remove(mk);
            for (Location s : spots) {
                s.getWorld().playSound(s, Sound.ENTITY_GENERIC_EXPLODE, 1.2f, 0.7f);
                final ItemDisplay pool = ifx.spawn(f, s.clone().add(0, 0.05, 0), "lava_pool", random.nextInt(4) * 90f, IgnisFx.MARK);
                later(30, () -> ifx.fade(pool, 10));
                pillarFx(f, s, 1f);
                for (Player q : boss.inArena(f.arena)) {
                    if (near(q.getLocation(), s, 3.0)) {
                        q.damage(10, b);
                        q.setFireTicks(60);
                        q.setVelocity(new Vector(0, 0.9, 0));
                    }
                }
            }
        });
    }

    private Location spotNear(Boss.Fight f, Player p, double spread) {
        Location base = p.getLocation().clone().add((random.nextDouble() - 0.5) * spread, 0, (random.nextDouble() - 0.5) * spread);
        base.setY(f.center.getY());
        return base;
    }

    /** 용암 분출(위치 공격): 플레이어 근처 4곳에 장판이 깔리고 1.5초 뒤 불기둥이 솟는다 */
    void lavaEruption(Boss.Fight f, Mob b, List<Player> in, int count) {
        boss.announce(f, "용암이 분출합니다! 표시된 " + count + "곳에서 벗어나세요", NamedTextColor.RED);
        final List<Location> spots = new ArrayList<>();
        for (int i = 0; i < count; i++) spots.add(spotNear(f, in.get(i % in.size()), 6));
        lavaBurst(f, b, spots, 30);
    }

    /** 운석 낙하(위치 공격): 플레이어 근처 3곳에 착탄 예고 원이 뜨고, 2초 뒤부터 0.35초 간격으로 하늘에서 운석이 떨어져 터진다 (반경 4, 피해 11) */
    void meteorFall(Boss.Fight f, Mob b, List<Player> in) {
        boss.announce(f, "하늘에서 운석이 떨어집니다! 표시된 3곳을 피하세요", NamedTextColor.DARK_RED);
        final List<Location> marks = new ArrayList<>();
        final List<ItemDisplay> rings = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            Location m = spotNear(f, pick(in), 4);
            marks.add(m);
            ItemDisplay ring = ifx.spawn(f, m.clone().add(0, 0.05, 0), "marker_ring", 0f, 0.3f * IgnisFx.MARKER);
            rings.add(ring);
            later(1, () -> ifx.scale(ring, IgnisFx.MARKER, 10));
            boss.telegraph(m, 4.0, FIRE_RED, 40);
        }
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            final Location m = marks.get(i);
            final long hit = 40 + i * 7L;
            later(hit - 8, () -> { // 운석이 하늘에서 8틱 동안 떨어진다
                if (!live(f, b)) return;
                ItemDisplay met = ifx.spawn(f, m.clone().add(0, 16, 0), IgnisFx.METEOR_MODEL[idx], 0f, IgnisFx.METEOR);
                if (met != null) {
                    met.setTeleportDuration(8);
                    later(1, () -> {
                        if (met.isValid()) met.teleport(m.clone().add(0, 0.05, 0));
                    });
                    later(9, () -> ifx.remove(met));
                }
            });
            later(hit, () -> {
                if (!live(f, b)) return;
                World w = m.getWorld();
                w.spawnParticle(Particle.EXPLOSION, m.clone().add(0, 1, 0), 3, 1, 0.5, 1, 0);
                w.spawnParticle(Particle.LAVA, m.clone().add(0, 1, 0), 20, 2, 0.5, 2, 0);
                w.spawnParticle(Particle.FLAME, m.clone().add(0, 0.5, 0), 40, 2, 0.4, 2, 0.05);
                w.playSound(m, Sound.ENTITY_GENERIC_EXPLODE, 1.3f, 0.8f);
                ifx.fade(rings.get(idx), 6);
                for (Player q : boss.inArena(f.arena)) {
                    if (near(q.getLocation(), m, 4.0)) {
                        q.damage(11, b);
                        q.setFireTicks(50);
                        q.setVelocity(new Vector(0, 0.6, 0));
                    }
                }
            });
        }
    }

    /** 불덩이 난사(격노 전용, 투사체): 보스 둘레로 16발씩 3번(4.5도씩 돌려서) 쏴서 사이사이 틈만 남긴다 */
    void fireBarrage(Boss.Fight f, Mob b, List<Player> in) {
        boss.announce(f, "이그니스가 사방으로 불덩이를 난사합니다! 불덩이 사이 틈으로 피하세요", NamedTextColor.DARK_RED);
        final Location from = mouthOf(b);
        for (int wave = 0; wave < 3; wave++) {
            final int wv = wave;
            later(20 + wave * 14L, () -> {
                if (!live(f, b)) return;
                from.getWorld().playSound(from, Sound.ENTITY_BLAZE_SHOOT, 1.8f, 0.4f);
                for (int k = 0; k < 16; k++) {
                    Vector d = new Vector(0, 0, 1).rotateAroundY(Math.toRadians(22.5 * k + 11.25 * wv));
                    d.setY(-0.12);
                    shootFireball(f, b, from, d, 0.8, 45, 8, "fireball", IgnisFx.FIREBALL, 4f);
                }
            });
        }
    }

    /** 용암 분출 연쇄(격노 전용, 위치 공격): 플레이어 주변 세 곳에서 1.2초 예고 뒤 분출, 서로 다른 자리에서 연속 세 번 */
    void lavaChain(Boss.Fight f, Mob b, List<Player> in) {
        boss.announce(f, "용암이 연달아 분출합니다! 계속 움직이세요", NamedTextColor.RED);
        for (int round = 0; round < 3; round++) {
            later(round * 30L, () -> {
                if (!live(f, b)) return;
                final List<Location> spots = new ArrayList<>();
                final List<Player> now = boss.inArena(f.arena);
                if (now.isEmpty()) return;
                for (int i = 0; i < 3; i++) spots.add(spotNear(f, now.get(random.nextInt(now.size())), 8));
                lavaBurst(f, b, spots, 24);
            });
        }
    }

    /** 사슬 레이저 통로(마녀): 마녀는 전장 중앙에 서고, 바닥을 따라 낮은 보라색 사슬(chain_segment 를 이어 붙인 줄)이 평행하게 쓸고 지나간다 (점프로 넘는다).
     *  사슬은 1.5초마다 한 줄씩 전투장 가장자리에서 나오고, 줄마다 가로·세로 방향과 진행 방향이 다르다 (나오기 1초 전에 chain_warning 이 깜빡인다).
     *  닿으면 피해 7 + 시듦 5초, 맞은 자리에 chain_hit. 줄이 반대편에 닿으면 chain_break */
    void chainLasers(Boss.Fight f, Mob b, List<Player> in) {
        if (!f.seals.isEmpty() || f.away) return; // 결계 전장 중이거나 이미 물러나 있으면 겹치지 않는다
        final double R = Math.min(33, f.arena.radius - 6);
        final int N = 6, GAP = 30; // 줄 수, 줄 사이 간격(틱)
        final double speed = 4.0; // 칸/초
        final int lead = 40, cross = (int) Math.ceil(2 * R / speed * 20);
        final int total = lead + (N - 1) * GAP + cross + 10;
        final double cx = f.center.getX(), cz = f.center.getZ(), fy = f.center.getY() + 1;
        final int pieces = (int) Math.ceil(2 * R / 6.0);
        final float ps = (float) (2 * R / (1.5 * pieces)); // 한 조각 배율: 길이 1.5 * 배율
        final double plen = 2 * R / pieces;
        final boolean[] alongX = new boolean[N]; // true: X 방향으로 뻗은 줄 (z 쪽으로 이동)
        final int[] sign = new int[N];
        boolean ax = random.nextBoolean();
        for (int k = 0; k < N; k++) {
            alongX[k] = ax;
            ax = !ax;
            sign[k] = random.nextBoolean() ? 1 : -1;
        }
        boss.announce(f, "마녀가 전장 중앙에서 보라색 사슬을 쏟아냅니다! 가장자리에서 깜빡이는 사슬을 보고 점프로 넘으세요", NamedTextColor.DARK_PURPLE);
        final World w = f.center.getWorld();
        // 마녀는 전장 중앙에 서서 사슬을 쓴다. 그대로 맞을 수 있어서 피가 닳는다 (근접·원거리 모두)
        final boolean away = b.teleport(f.center.clone().add(0, 1, 0));
        f.away = true; // 사슬이 끝날 때까지 다른 사슬 패턴이 겹치지 않게
        f.gapUntil = Math.max(f.gapUntil, f.vsec + total / 20 + 4);
        later(total, () -> f.away = false);
        final List<List<ItemDisplay>> chain = new ArrayList<>();
        final List<List<ItemDisplay>> warnPieces = new ArrayList<>();
        for (int k = 0; k < N; k++) {
            chain.add(new ArrayList<>());
            warnPieces.add(new ArrayList<>());
        }
        final Map<UUID, Integer> last = new HashMap<>();
        repeat(f, 1, 2, total / 2, n -> {
            int tick = n * 2;
            for (int k = 0; k < N; k++) {
                int start = lead + k * GAP; // 이 줄이 움직이기 시작하는 틱
                double edge = -sign[k] * R;
                if (tick < start - 40 || tick > start + cross) continue;
                final float yaw = alongX[k] ? WitchFx2.yawOf(1, 0) : WitchFx2.yawOf(0, 1);
                if (tick < start) { // 가장자리에서 깜빡이는 예고: 2초 뒤 출발
                    List<ItemDisplay> wp = warnPieces.get(k);
                    if (wp.isEmpty()) {
                        for (int j = 0; j < pieces; j++) {
                            double a = -R + j * plen;
                            wp.add(fx2.spawn(f, new Location(w, alongX[k] ? cx + a : cx + edge * 0.97, fy + 0.02, alongX[k] ? cz + edge * 0.97 : cz + a), "chain_warning", yaw, ps));
                        }
                    }
                    if (tick % 4 == 0) for (ItemDisplay d : wp) if (d != null && d.isValid()) d.setBrightness(new Display.Brightness(tick % 8 == 0 ? 15 : 4, tick % 8 == 0 ? 15 : 4));
                    continue;
                }
                for (ItemDisplay d : warnPieces.get(k)) fx2.remove(d);
                warnPieces.get(k).clear();
                double pos = edge + sign[k] * speed * (tick - start) / 20.0;
                List<ItemDisplay> cl = chain.get(k);
                if (Math.abs(pos) >= R) { // 반대편 가장자리에 닿으면 부서져 사라진다
                    if (!cl.isEmpty()) {
                        for (ItemDisplay d : cl) fx2.remove(d);
                        cl.clear();
                        final ItemDisplay br = fx2.spawn(f, new Location(w, alongX[k] ? cx : cx + pos, fy, alongX[k] ? cz + pos : cz), "chain_break", yaw, 3f);
                        later(14, () -> fx2.fade(br, 6));
                    }
                    continue;
                }
                double x = alongX[k] ? cx : cx + pos, z = alongX[k] ? cz + pos : cz;
                if (cl.isEmpty()) {
                    for (int j = 0; j < pieces; j++) {
                        double a = -R + j * plen;
                        ItemDisplay d = fx2.spawn(f, new Location(w, alongX[k] ? cx + a : x, fy, alongX[k] ? z : cz + a), "chain_segment", yaw, ps);
                        if (d != null) d.setTeleportDuration(2);
                        cl.add(d);
                    }
                } else {
                    for (int j = 0; j < cl.size(); j++) {
                        double a = -R + j * plen;
                        fx2.glide(cl.get(j), new Location(w, alongX[k] ? cx + a : x, fy, alongX[k] ? z : cz + a), 2);
                    }
                }
                if (random.nextInt(3) == 0) {
                    double t = (random.nextDouble() * 2 - 1) * R;
                    w.spawnParticle(Particle.END_ROD, alongX[k] ? cx + t : x, fy + 0.4, alongX[k] ? z : cz + t, 1, 0.05, 0.05, 0.05, 0.01);
                }
                // 닿으면 피해와 시듦 (사슬 상자: 길이 전체, 두께 0.8, 높이 0~0.8)
                org.bukkit.util.BoundingBox box = alongX[k]
                        ? new org.bukkit.util.BoundingBox(cx - R, fy, z - 0.4, cx + R, fy + 0.8, z + 0.4)
                        : new org.bukkit.util.BoundingBox(x - 0.4, fy, cz - R, x + 0.4, fy + 0.8, cz + R);
                for (Player q : boss.inArena(f.arena)) {
                    if (!q.getBoundingBox().overlaps(box)) continue;
                    Integer lt = last.get(q.getUniqueId());
                    if (lt != null && n - lt < 10) continue;
                    last.put(q.getUniqueId(), n);
                    q.damage(7, b);
                    q.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 100, 1));
                    q.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, 1)); // 사슬에 걸려 2초 둔화
                    w.playSound(q.getLocation(), Sound.BLOCK_CHAIN_BREAK, 1.2f, 0.6f);
                    w.playSound(q.getLocation(), Sound.ENTITY_WITHER_HURT, 0.6f, 1.4f);
                    final ItemDisplay hit = fx2.spawn(f, q.getLocation().clone().add(0, 0.5, 0), "chain_hit", 0f, 1.0f);
                    later(1, () -> fx2.scale(hit, 2.24f, 4));
                    later(10, () -> fx2.fade(hit, 4));
                }
            }
            if (tick % 20 == 0) w.playSound(f.center, Sound.BLOCK_CHAIN_PLACE, 1.0f, 0.5f);
            if (n == total / 2 - 1) {
                for (List<ItemDisplay> cl : chain) for (ItemDisplay d : cl) fx2.remove(d);
                for (List<ItemDisplay> cl : warnPieces) for (ItemDisplay d : cl) fx2.remove(d);
            }
        });
    }

    /** 결계를 떠받치는 봉인석 SEALS개를 전투장 안쪽에 흩어 놓는다 (겉모습 seal_stone). lifeTicks 뒤 남은 것은 치운다 */
    private void placeSeals(Boss.Fight f, double R, int lifeTicks) {
        final World w = f.center.getWorld();
        final double cx = f.center.getX(), cz = f.center.getZ(), fy = f.center.getY() + 1;
        f.wardBroken = false;
        final List<UUID> mine = new ArrayList<>();
        final double sealOff = random.nextDouble() * Math.PI * 2;
        for (int i = 0; i < SEALS; i++) {
            double ang = sealOff + Math.PI * 2 * i / SEALS, r = 9 + random.nextDouble() * Math.max(1, R - 17);
            Location at = new Location(w, cx + Math.cos(ang) * r, fy, cz + Math.sin(ang) * r);
            Slime box = hitbox(f, at, 3, 1000);
            Boss.Seal st = new Boss.Seal();
            st.left = st.max = Boss.BASE_HEALTH * SEAL_HP;
            ItemDisplay shown = fx2.spawn(f, at, "seal_stone", random.nextInt(4) * 90f, 2.2f);
            if (shown != null) st.display = shown.getUniqueId();
            f.seals.put(box.getUniqueId(), st);
            mine.add(box.getUniqueId());
        }
        w.playSound(f.center, Sound.BLOCK_AMETHYST_CLUSTER_PLACE, 2f, 0.6f);
        // 봉인석 위치를 멀리서도 보이게 하는 빛기둥
        repeat(f, 0, 10, lifeTicks / 10, n -> {
            for (UUID id : mine) {
                Entity s = Bukkit.getEntity(id);
                if (s == null || s.isDead() || !f.seals.containsKey(id)) continue;
                for (double dy = 2.0; dy < 9; dy += 0.6) w.spawnParticle(Particle.END_ROD, s.getLocation().add(0, dy, 0), 1, 0.05, 0.05, 0.05, 0);
            }
        });
        later(lifeTicks, () -> {
            for (UUID id : mine) {
                Boss.Seal st = f.seals.remove(id);
                if (st == null) continue;
                Entity s = Bukkit.getEntity(id);
                if (s != null) s.remove();
                Entity d = st.display == null ? null : Bukkit.getEntity(st.display);
                if (d != null) d.remove();
            }
        });
    }

    /** 결계 전장(마녀): 먼저 3초 동안 경고한다 (초록 안전 구역은 안을 채워서, 사슬 격자와 봉인석 자리를 그대로 미리 보여 준다).
     *  그 뒤 바닥 전체가 보라색 사슬 격자(barrier_grid_segment)로 덮이고, 안전 구역(safe_circle) 밖에 있는 사람은 0.5초마다 피해와 시듦을 받는다.
     *  구역은 5초마다 다른 곳으로 옮겨 가며 (첫 구역은 경고 때 보여 준 그대로, 다음부터는 2초 예고), 봉인석(seal_stone)을 모두 부수면 풀린다
     *  (collapse, 보스에게 vulnerability_aura) */
    void chainField(Boss.Fight f, Mob b, List<Player> in) {
        if (!f.seals.isEmpty() || f.away) return;
        final double RR = f.arena.radius - 2, R = Math.min(33, f.arena.radius - 6), pr = 4.0;
        final double cx = f.center.getX(), cz = f.center.getZ(), fy = f.center.getY() + 1;
        final int ROUNDS = 3, STEPS = 20;
        final int safeCount = Math.max(3, Math.min(5, in.size() + 1));
        final World w = f.center.getWorld();
        f.away = true; // 경고 동안 다른 사슬 패턴이 끼어들지 않게
        f.gapUntil = Math.max(f.gapUntil, f.vsec + 3 + ROUNDS * STEPS / 4 + 3);
        final List<double[]> pockets = new ArrayList<>();
        pickPockets(pockets, safeCount, cx, cz, RR, pr);
        final List<ItemDisplay> shown = new ArrayList<>(); // 안전 구역 모델 + 사슬 격자 조각
        for (double[] q : pockets) {
            ItemDisplay sc = fx2.spawn(f, new Location(w, q[0], fy + 0.03, q[1]), "safe_circle", random.nextInt(4) * 90f, 1.0f);
            shown.add(sc);
            fx2.scale(sc, 5.333f, 6); // 반경 4.0
        }
        boss.announce(f, "마녀가 결계를 펼치려 합니다! 3초 뒤 초록 안전 구역 밖은 사슬로 뒤덮입니다. 봉인석 " + SEALS + "개를 부수면 결계가 풀립니다", NamedTextColor.DARK_PURPLE);
        placeSeals(f, R, 60 + 10 + ROUNDS * STEPS * 5 + 10); // 봉인석도 경고 때부터 보인다
        // 경고(3초): 안전 구역은 초록으로 채우고, 사슬 격자 자리는 보라색 점선으로 미리 보여 준다
        repeat(f, 0, 5, 12, n -> {
            drawSafe(w, fy, pockets, pr);
            if (n % 2 == 0) {
                final Particle.DustOptions grid = new Particle.DustOptions(Color.fromRGB(150, 80, 255), 1.3f);
                for (double o = -RR; o <= RR; o += 4) {
                    double half = Math.sqrt(Math.max(0, RR * RR - o * o));
                    for (double a = -half; a <= half; a += 2.5) {
                        if (!inPockets(pockets, pr + 0.3, cx + a, cz + o)) w.spawnParticle(Particle.DUST, cx + a, fy + 0.15, cz + o, 1, 0, 0, 0, 0, grid);
                        if (!inPockets(pockets, pr + 0.3, cx + o, cz + a)) w.spawnParticle(Particle.DUST, cx + o, fy + 0.15, cz + a, 1, 0, 0, 0, 0, grid);
                    }
                }
            }
            w.spawnParticle(Particle.PORTAL, b.getLocation().add(0, 1.5, 0), 30, 1.2, 1.5, 1.2, 0.4);
            if (n % 4 == 0) w.playSound(f.center, Sound.BLOCK_BEACON_POWER_SELECT, 2f, 0.6f + 0.15f * (n / 4));
        });
        later(60, () -> {
            f.away = false;
            if (!live(f, b)) {
                for (ItemDisplay d : shown) fx2.remove(d);
                return;
            }
            chainFieldStart(f, b, pockets, shown, RR, pr, safeCount, ROUNDS, STEPS);
        });
    }

    /** 경고가 끝난 뒤 실제 결계 전장: 첫 안전 구역은 경고 때 보여 준 그대로 */
    private void chainFieldStart(Boss.Fight f, Mob b, List<double[]> pockets, List<ItemDisplay> shown, double RR, double pr, int safeCount, int ROUNDS, int STEPS) {
        final double cx = f.center.getX(), cz = f.center.getZ(), fy = f.center.getY() + 1;
        final int LIVE_AT = 8; // 2번째 구역부터: 새 구역을 미리 보여 주는 유예 2초
        final World w = f.center.getWorld();
        final Runnable clear = () -> {
            for (ItemDisplay d : shown) fx2.remove(d);
            shown.clear();
        };
        repeat(f, 0, 5, ROUNDS * STEPS, n -> {
            if (f.wardBroken) {
                clear.run();
                return;
            }
            int t = n % STEPS;
            boolean first = n < STEPS;
            if (t == 0 && !first) { // 새 안전 구역 (서로 10칸 이상 떨어뜨린다)
                clear.run();
                pockets.clear();
                pickPockets(pockets, safeCount, cx, cz, RR, pr);
                for (double[] q : pockets) {
                    ItemDisplay sc = fx2.spawn(f, new Location(w, q[0], fy + 0.03, q[1]), "safe_circle", random.nextInt(4) * 90f, 1.0f);
                    shown.add(sc);
                    fx2.scale(sc, 5.333f, 6); // 반경 4.0
                }
                w.playSound(f.center, Sound.BLOCK_BEACON_ACTIVATE, 1.5f, 1.6f);
            }
            drawSafe(w, fy, pockets, pr); // 안전 구역은 항상 초록으로 채워서 보인다
            int liveAt = first ? 0 : LIVE_AT;
            if (t == liveAt) { // 사슬 격자가 내려앉는다
                for (double o = -RR; o <= RR; o += 4) {
                    double half = Math.sqrt(Math.max(0, RR * RR - o * o));
                    for (double[] seg : freeRuns(cx, cz, o, half, true, pockets, pr)) gridLine(f, shown, w, seg[0], fy, cz + o, true, seg[1]);
                    for (double[] seg : freeRuns(cx, cz, o, half, false, pockets, pr)) gridLine(f, shown, w, cx + o, fy, seg[0], false, seg[1]);
                }
                w.playSound(f.center, Sound.BLOCK_CHAIN_PLACE, 2f, 0.5f);
            }
            if (t >= liveAt && t % 2 == 0) { // 0.5초마다: 안전 구역 밖의 사람
                for (Player q : boss.inArena(f.arena)) {
                    Location l = q.getLocation();
                    if (inPockets(pockets, pr, l.getX(), l.getZ())) continue;
                    q.damage(6, b);
                    q.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 60, 0));
                    w.playSound(l, Sound.BLOCK_CHAIN_BREAK, 1f, 0.7f);
                }
            }
            if (t == STEPS - 1) clear.run();
        });
    }

    /** 서로 10칸 이상 떨어진 안전 구역 중심 (전장 안쪽) */
    private void pickPockets(List<double[]> out, int count, double cx, double cz, double RR, double pr) {
        for (int tries = 0; tries < 60 && out.size() < count; tries++) {
            double ang = random.nextDouble() * Math.PI * 2, r = Math.sqrt(random.nextDouble()) * (RR - pr - 1);
            double px = cx + Math.cos(ang) * r, pz = cz + Math.sin(ang) * r;
            boolean ok = true;
            for (double[] q : out) if (Math.hypot(q[0] - px, q[1] - pz) < 10) ok = false;
            if (ok) out.add(new double[]{px, pz});
        }
    }

    private boolean inPockets(List<double[]> pockets, double r, double x, double z) {
        for (double[] q : pockets) if (Math.hypot(x - q[0], z - q[1]) <= r) return true;
        return false;
    }

    /** 안전 구역을 초록 입자로 채워서 그린다 (원 테두리 + 안쪽 가득) */
    private void drawSafe(World w, double fy, List<double[]> pockets, double pr) {
        final Particle.DustOptions rim = new Particle.DustOptions(Color.fromRGB(60, 255, 120), 1.8f);
        final Particle.DustOptions fill = new Particle.DustOptions(Color.fromRGB(110, 255, 150), 1.5f);
        for (double[] q : pockets) {
            for (int k = 0; k < 32; k++) {
                double a = Math.PI * 2 * k / 32;
                w.spawnParticle(Particle.DUST, q[0] + Math.cos(a) * pr, fy + 0.12, q[1] + Math.sin(a) * pr, 1, 0, 0, 0, 0, rim);
            }
            for (int k = 0; k < 40; k++) {
                double a = random.nextDouble() * Math.PI * 2, r = Math.sqrt(random.nextDouble()) * (pr - 0.2);
                w.spawnParticle(Particle.DUST, q[0] + Math.cos(a) * r, fy + 0.1, q[1] + Math.sin(a) * r, 1, 0, 0, 0, 0, fill);
            }
        }
    }


    /** 사슬 격자 한 줄: 가운데 center, 길이 len 을 barrier_grid_segment 여러 조각으로 이어 붙인다 (조각 길이 = 1.5 * 배율) */
    private void gridLine(Boss.Fight f, List<ItemDisplay> out, World w, double x, double y, double z, boolean alongX, double len) {
        int n = Math.max(1, (int) Math.ceil(len / 6.0));
        float s = (float) (len / (1.5 * n));
        double piece = len / n;
        float yaw = alongX ? WitchFx2.yawOf(1, 0) : WitchFx2.yawOf(0, 1);
        for (int j = 0; j < n; j++) {
            double a = -len / 2 + j * piece;
            out.add(fx2.spawn(f, new Location(w, alongX ? x + a : x, y + 0.02, alongX ? z : z + a), "barrier_grid_segment", yaw, s));
        }
    }

    /** 선(가로면 z=cz+o, 아니면 x=cx+o)에서 안전 구역 원을 뺀 나머지 구간들: {가운데 좌표, 길이} */
    private List<double[]> freeRuns(double cx, double cz, double o, double half, boolean alongX, List<double[]> pockets, double pr) {
        double base = alongX ? cx : cz, fixed = alongX ? cz + o : cx + o;
        List<double[]> cuts = new ArrayList<>();
        for (double[] q : pockets) {
            double perp = (alongX ? q[1] : q[0]) - fixed;
            if (Math.abs(perp) >= pr) continue;
            double d = Math.sqrt(pr * pr - perp * perp) + 0.3, c = alongX ? q[0] : q[1];
            cuts.add(new double[]{c - d, c + d});
        }
        cuts.sort((a, c) -> Double.compare(a[0], c[0]));
        List<double[]> runs = new ArrayList<>();
        double pos = base - half;
        for (double[] c : cuts) {
            if (c[0] > pos) runs.add(new double[]{(pos + Math.min(c[0], base + half)) / 2, Math.min(c[0], base + half) - pos});
            pos = Math.max(pos, c[1]);
        }
        if (pos < base + half) runs.add(new double[]{(pos + base + half) / 2, base + half - pos});
        runs.removeIf(r -> r[1] < 0.6);
        return runs;
    }

    /** 봉인석 개수와 체력(보스 최대 체력 대비 비율: 보스에게 줄 피해로 이만큼) */
    private static final int SEALS = 3;
    private static final double SEAL_HP = 0.03;

    /** 봉인석이 피해를 받았다(보스 체력 기준 값). 체력이 다하면 부서지고(seal_broken), 셋 다 부서지면 사슬 결계가 풀리며(barrier_collapse)
     *  보스가 8초 동안 두 배 피해를 입는다 (vulnerability_aura) */
    void sealHit(Boss.Fight f, Slime s, double dmg) {
        Boss.Seal st = f.seals.get(s.getUniqueId());
        if (st == null || f.ended) return;
        World w = s.getWorld();
        Location l = s.getLocation().add(0, 0.8, 0);
        st.left -= dmg;
        if (st.left > 0) {
            w.spawnParticle(Particle.WITCH, l, 8, 0.5, 0.5, 0.5, 0.1);
            w.playSound(l, Sound.BLOCK_AMETHYST_BLOCK_HIT, 1.2f, (float) (0.6 + 0.9 * (1 - st.left / st.max)));
            if (random.nextInt(3) == 0) { // 맞을 때마다 번쩍이면 너무 많아서 가끔
                final ItemDisplay hit = fx2.spawn(f, s.getLocation().add(0, 0.3, 0), "seal_hit", 0f, 1.2f);
                later(1, () -> fx2.scale(hit, 2.08f, 3));
                later(6, () -> fx2.fade(hit, 3));
            }
            return;
        }
        f.seals.remove(s.getUniqueId());
        Entity d = st.display == null ? null : Bukkit.getEntity(st.display);
        if (d != null) d.remove();
        final Location at = s.getLocation();
        s.remove();
        final ItemDisplay broken = fx2.spawn(f, at.clone().add(0, 0.1, 0), "seal_broken", 0f, 1.2f);
        later(1, () -> fx2.scale(broken, 3f, 5));
        later(16, () -> fx2.fade(broken, 6));
        w.spawnParticle(Particle.END_ROD, l, 40, 0.6, 0.8, 0.6, 0.15);
        w.playSound(l, Sound.BLOCK_AMETHYST_BLOCK_BREAK, 2f, 0.7f);
        w.playSound(l, Sound.BLOCK_AMETHYST_CLUSTER_BREAK, 2f, 0.9f);
        if (!f.seals.isEmpty()) {
            boss.announce(f, "봉인석이 부서졌습니다! 남은 봉인석 " + f.seals.size() + "개", NamedTextColor.LIGHT_PURPLE);
            return;
        }
        f.wardBroken = true;
        f.weakUntil = f.seconds + 9; // 전투 시계가 1초 단위라 최소 8초가 보장되게 여유를 둔다
        boss.announce(f, "결계가 풀렸습니다! 마녀가 무방비 상태입니다. 8초 동안 받는 피해가 두 배가 됩니다", NamedTextColor.GOLD);
        final ItemDisplay collapse = fx2.spawn(f, floorOf(f, f.center).add(0, 0.05, 0), "barrier_collapse", 0f, 2f);
        later(1, () -> fx2.scale(collapse, 12f, 8));
        later(20, () -> fx2.fade(collapse, 8));
        if (Bukkit.getEntity(f.boss) instanceof Mob bm && !bm.isDead()) {
            Location c = bm.getLocation().add(0, bm.getHeight() / 2, 0);
            w.playSound(c, Sound.ENTITY_WITHER_BREAK_BLOCK, 1.5f, 1.4f);
            final ItemDisplay aura = fx2.spawn(f, floorOf(f, bm.getLocation()).add(0, 0.05, 0), "vulnerability_aura", 0f, 1.5f);
            later(1, () -> fx2.scale(aura, 5.333f, 8)); // 반경 4
            later(170, () -> fx2.fade(aura, 8));
            repeat(f, 0, 10, 16, n -> w.spawnParticle(Particle.ENCHANT, c, 25, 1.2, 1.2, 1.2, 0.5));
        }
    }
}
