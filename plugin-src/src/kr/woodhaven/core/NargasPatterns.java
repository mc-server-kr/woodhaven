package kr.woodhaven.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.IntConsumer;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Drowned;
import org.bukkit.entity.ElderGuardian;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Slime;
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
 * 심해의 군주 나르가스(물 보스)의 패턴과 기믹. 설계 원칙: 즉사·전멸기 없음, 큰 공격은 1~2초 예고 뒤 발동, 한 번에 하나씩,
 * 조작을 뺏는 효과는 짧고 약하게, 시야를 가리는 효과 없음.
 *
 * 1페이즈 「밀물」(100~65%): 수압 포격, 소용돌이 흡입, 익사자 소환, [기믹] 색의 진주
 * 2페이즈 「폭풍」(65~30%): 낙뢰 표식, 물감옥, [기믹] 분신 안개, [기믹] 반사 물대포
 * 3페이즈 「심연」(30~0%): 만조(가짜 물 + 수압), [기믹] 심해의 심장, [기믹] 조수 시계(체력 10% 이하)
 *
 * 물은 진짜 물 블록이 아니라 반투명 블록 디스플레이(가짜 물)로 보여 주고, 물속 판정(감속·약한 피해)은 여기서 직접 계산한다.
 * 모델이 오기 전까지는 파티클과 순정 블록 디스플레이로 표시한다 (모델 요청서 nfx_* 가 오면 교체).
 */
final class NargasPatterns {

    /** 전투 구역 반지름과 만조 수위(바닥 위 칸) */
    static final double RP = 34.0, TIDE_MAX = 2.4; // RP: 전투 구역(평평한 바닥) 반지름. 구조물 gen_boss_sky_water.py 와 같아야 한다
    private static final Color BLUE = Color.fromRGB(70, 160, 255), CYAN = Color.fromRGB(90, 230, 230), YELLOW = Color.fromRGB(255, 230, 80);
    private static final Color[] PEARL = {Color.fromRGB(235, 60, 60), Color.fromRGB(70, 110, 255), Color.fromRGB(80, 220, 90), Color.fromRGB(250, 220, 50)};
    private static final Material[] PEARL_BLOCK = {Material.RED_CONCRETE, Material.BLUE_CONCRETE, Material.LIME_CONCRETE, Material.YELLOW_CONCRETE};
    private static final String[] PEARL_NAME = {"빨강", "파랑", "초록", "노랑"};
    private static final double SHIELD_HITS = 2;

    /** 전투마다 하나: 페이즈와 기믹 상태 */
    static final class State {
        int phase = 1;
        boolean busy;
        final Map<String, Integer> next = new HashMap<>();
        String last;
        // 색의 진주 (1페이즈)
        boolean shield;
        int need, color, shieldCasts, shieldSince;
        // 분신·반사 후 보스가 멈춰 있는 시각(초)
        int stunUntil;
        boolean transition;
        // 만조 (3페이즈)
        boolean tideOn;
        double tideY;
        int tideLayers; // 지금 채워진 진짜 물 층 수
        final Map<UUID, Integer> pressure = new HashMap<>();
        // 심해의 심장
        boolean heartOn;
        final Map<UUID, Integer> airUntil = new HashMap<>();
        // 조수 시계
        boolean clockOn;
        int clockUntil, clockUses;
        // 맞을 수 있는 대상(진주·심장·분신): 보이지 않는 몸에 붙은 판정
        final Map<UUID, Target> targets = new HashMap<>();
        // 연출 모델: 보호막, 분신 모델, 심장 주변, 만조 수면, 조수 시계
        UUID shieldFx, tideFx, clockRing, clockHand, markFx;
        final Map<UUID, NargasModel> decoyModels = new HashMap<>();
        final List<UUID> heartFx = new ArrayList<>();
        final List<UUID> cloudFx = new ArrayList<>();
        boolean propsOn;

        boolean immune() {
            return shield || transition || heartOn;
        }
    }

    /** kind: pearl / heart / decoy */
    static final class Target {
        String kind;
        int idx;
        double hp, max;
        UUID display;
        long lastHit;
    }

    private final Boss boss;
    private final WoodhavenPlugin plugin;
    private final Random random = new Random();
    private final NargasFx nfx;
    private static final String[] PEARL_KEY = {"red", "blue", "green", "yellow"};

    NargasPatterns(Boss boss, WoodhavenPlugin plugin) {
        this.boss = boss;
        this.plugin = plugin;
        this.nfx = new NargasFx(plugin);
    }

    // ------------------------------------------------------------ 연출 모델 도구 (모델이 없거나 꺼져 있으면 null: 패턴은 파티클·판정만으로 계속된다)

    /** 연출 모델 하나를 세운다. dir 은 모델 +Z 가 향할 방향(null 이면 그대로) */
    private ItemDisplay mdl(Boss.Fight f, Location at, Vector dir, String model, float mx, float my, float mz) {
        return nfx.spawn(f.fx, at, dir == null ? 0f : NargasFx.yawFor(dir), model, mx, my, mz);
    }

    private void gone(ItemDisplay d, long ticks) {
        if (d == null) return;
        later(ticks, () -> nfx.remove(d));
    }

    private void anim(Boss.Fight f, String kind) {
        if (!(f.model instanceof NargasModel nm)) return;
        switch (kind) {
            case "cast" -> nm.cast(30);
            case "windup" -> nm.windup(20);
            default -> nm.roar(30);
        }
    }

    private static String animOf(String id) {
        return switch (id) {
            case "cannon", "thunder", "cage", "reflect", "droplets" -> "cast";
            case "summon", "heart" -> "windup";
            default -> "roar";
        };
    }

    /** 전투장 분위기 소품: 바닥 한가운데 삼지창 문양, 공중에 떠다니는 해파리 (전투가 끝나면 함께 지워진다). 2페이즈에는 천장에 폭풍 구름 */
    private void props(Boss.Fight f) {
        State st = f.ng;
        if (st.propsOn || !nfx.on()) return;
        st.propsOn = true;
        final World w = f.center.getWorld();
        mdl(f, new Location(w, f.center.getX(), fy(f) + 0.03, f.center.getZ()), null, "prop_floor_emblem", 1f, 1f, 1f);
        final String[] kinds = {"prop_jellyfish_s", "prop_jellyfish_m", "prop_jellyfish_l", "prop_jellyfish_m", "prop_jellyfish_s", "prop_jellyfish_l"};
        final List<ItemDisplay> jelly = new ArrayList<>();
        final double[] ang = new double[kinds.length], rad = new double[kinds.length], base = new double[kinds.length];
        for (int i = 0; i < kinds.length; i++) {
            ang[i] = Math.PI * 2 * i / kinds.length + random.nextDouble();
            rad[i] = 9 + random.nextDouble() * 10;
            base[i] = fy(f) + 5 + random.nextDouble() * 6;
            jelly.add(mdl(f, new Location(w, f.center.getX() + Math.cos(ang[i]) * rad[i], base[i], f.center.getZ() + Math.sin(ang[i]) * rad[i]), null, kinds[i], 1f, 1f, 1f));
        }
        repeat(f, 0, 6, 1_000_000, n -> { // 천천히 떠다닌다 (전투 구역 안에서만)
            for (int i = 0; i < jelly.size(); i++) {
                ItemDisplay d = jelly.get(i);
                if (d == null || !d.isValid()) continue;
                double a = ang[i] + n * 0.02 * (i % 2 == 0 ? 1 : -1);
                nfx.glide(d, new Location(w, f.center.getX() + Math.cos(a) * rad[i], base[i] + Math.sin(n * 0.12 + i) * 1.2, f.center.getZ() + Math.sin(a) * rad[i], d.getLocation().getYaw(), 0), 8);
            }
        });
    }

    private void clouds(Boss.Fight f, boolean on) {
        State st = f.ng;
        for (UUID id : st.cloudFx) remove(id);
        st.cloudFx.clear();
        if (!on || !nfx.on()) return;
        final World w = f.center.getWorld();
        for (int i = 0; i < 6; i++) {
            double a = Math.PI * 2 * i / 6 + 0.3, r = 6 + random.nextDouble() * 10;
            ItemDisplay c = mdl(f, new Location(w, f.center.getX() + Math.cos(a) * r, fy(f) + 15, f.center.getZ() + Math.sin(a) * r), null, i % 2 == 0 ? "prop_storm_cloud_a" : "prop_storm_cloud_b", 1f, 1f, 1f);
            if (c != null) st.cloudFx.add(c.getUniqueId());
        }
    }

    /** 전투가 끝날 때: 분신 모델을 지우고, 처치했으면 물거품이 되어 가라앉는 연출을 남긴다 */
    void finish(Boss.Fight f, Location deathAt) {
        if (f.ng != null) {
            drainTide(f);
            for (NargasModel m : f.ng.decoyModels.values()) m.remove();
            f.ng.decoyModels.clear();
        }
        if (deathAt != null) gone(nfx.spawn(null, deathAt.clone().add(0, 0.5, 0), 0f, "death_bubbles", 1f, 1f, 1f), 60);
    }

    private void endShield(Boss.Fight f, boolean broken) {
        State st = f.ng;
        if (st.shieldFx == null) return;
        Entity e = Bukkit.getEntity(st.shieldFx);
        st.shieldFx = null;
        if (!(e instanceof ItemDisplay d)) return;
        if (broken) {
            nfx.swap(d, "shield_break");
            nfx.set(d, "shield_break", 1.35f, 1.35f, 1.35f, 0, 0, 0, 10);
            gone(d, 12);
        } else {
            nfx.remove(d);
        }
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

    private boolean live(Boss.Fight f, Mob b) {
        return boss.active(f) && !f.ended && !b.isDead();
    }

    private double fy(Boss.Fight f) {
        return f.center.getY() + 1;
    }

    private Location floorOf(Boss.Fight f, double x, double z) {
        return new Location(f.center.getWorld(), x, fy(f), z);
    }

    private Player pick(List<Player> in) {
        return in.get(random.nextInt(in.size()));
    }

    private boolean ready(Boss.Fight f, String id, int cooldown, int first) {
        State st = f.ng;
        return f.vsec >= st.next.getOrDefault(id, first) && f.vsec >= f.gapUntil;
    }

    private void used(Boss.Fight f, String id, int cooldown, int gap) {
        State st = f.ng;
        st.next.put(id, f.vsec + cooldown);
        f.gapUntil = f.vsec + gap;
        st.last = id;
    }

    private Vector flat(Location from, Location to) {
        Vector v = to.toVector().subtract(from.toVector()).setY(0);
        if (v.lengthSquared() < 1e-6) v = new Vector(1, 0, 0);
        return v.normalize();
    }

    private void line(World w, Location from, Vector dir, double len, double y, Particle.DustOptions opt) {
        for (double d = 1; d <= len; d += 1.0) {
            w.spawnParticle(Particle.DUST, from.getX() + dir.getX() * d, y, from.getZ() + dir.getZ() * d, 1, 0.05, 0.02, 0.05, 0, opt);
        }
    }

    /** 맞을 수 있는 보이지 않는 판정 (진주·심장). hp 는 보스 최대 체력에 대한 비율이 아니라 '보스 체력 기준 값' */
    private Slime hitbox(Boss.Fight f, Location at, int size, double hp, Target t) {
        Slime s = at.getWorld().spawn(at, Slime.class, m -> {
            m.setSize(size);
            m.setAI(false);
            m.setInvisible(true);
            m.setSilent(true);
            m.setPersistent(false);
            m.setRemoveWhenFarAway(false);
            m.setGravity(false);
            m.getAttribute(Attribute.MAX_HEALTH).setBaseValue(1000);
            m.setHealth(1000);
            m.getPersistentDataContainer().set(boss.minionKey, PersistentDataType.BYTE, (byte) 1);
        });
        f.minions.add(s.getUniqueId());
        t.hp = t.max = hp;
        f.ng.targets.put(s.getUniqueId(), t);
        return s;
    }

    private BlockDisplay block(Boss.Fight f, Location at, Material m, float scale, boolean glow, Color glowColor) {
        BlockDisplay d = at.getWorld().spawn(at, BlockDisplay.class, e -> {
            e.setBlock(Bukkit.createBlockData(m));
            e.setPersistent(false);
            e.setViewRange(8f);
            e.setBrightness(new Display.Brightness(15, 15));
            if (glow) {
                e.setGlowing(true);
                e.setGlowColorOverride(glowColor);
            }
            e.setTransformation(new Transformation(new Vector3f(-scale / 2, 0f, -scale / 2), new Quaternionf(), new Vector3f(scale, scale, scale), new Quaternionf()));
        });
        f.fx.add(d.getUniqueId());
        return d;
    }

    private void remove(UUID id) {
        if (id == null) return;
        Entity e = Bukkit.getEntity(id);
        if (e != null) e.remove();
    }

    private void dropTarget(Boss.Fight f, UUID id) {
        NargasModel dm = f.ng.decoyModels.remove(id);
        if (dm != null) dm.remove();
        Target t = f.ng.targets.remove(id);
        if (t != null) {
            remove(t.display);
            f.fx.remove(t.display);
        }
        remove(id);
        f.minions.remove(id);
    }

    // ------------------------------------------------------------ 진행

    /** 1초마다: 페이즈 전환과 패턴 고르기 */
    void tick(Boss.Fight f, Mob b, List<Player> in, double hp) {
        if (f.ng == null) f.ng = new State();
        State st = f.ng;
        if (!st.propsOn) props(f);
        if (f.model instanceof NargasModel nm) nm.setFins(st.phase == 3 && hp <= 0.10 ? 4 : st.phase);
        if (in.isEmpty()) return;
        pressureTick(f, b, in);
        // 페이즈 전환
        if (st.phase == 1 && hp <= 0.65) {
            shift(f, b, 2);
            return;
        }
        if (st.phase == 2 && hp <= 0.30) {
            shift(f, b, 3);
            return;
        }
        // 조수 시계 (3페이즈, 체력 10% 이하): 바쁜 중에도 시간을 센다
        if (st.phase == 3 && hp <= 0.10) clock(f, b, in, hp);
        // 진주가 사라지는 등으로 보호막이 풀리지 못하는 경우를 막는 안전장치: 60초가 지나면 보호막이 약해져 풀린다
        if (st.shield && f.seconds - st.shieldSince > 60) {
            st.shield = false;
            st.busy = false;
            endShield(f, false);
            for (UUID id : new ArrayList<>(st.targets.keySet())) if ("pearl".equals(st.targets.get(id).kind)) dropTarget(f, id);
            boss.announce(f, "보호막이 약해져 사라졌습니다", NamedTextColor.GRAY);
        }
        if (st.transition || st.busy || f.seconds < st.stunUntil) return;
        if (f.vsec < f.gapUntil) return;
        List<String> pool = new ArrayList<>();
        switch (st.phase) {
            case 1 -> {
                if (st.shieldCasts == 0 && f.seconds >= 4) pool.add("shield");
                else if (st.shieldCasts == 1 && hp <= 0.80) pool.add("shield");
                pool.addAll(List.of("cannon", "vortex", "droplets", "thunder"));
            }
            case 2 -> pool.addAll(List.of("thunder", "cage", "clones", "reflect", "droplets", "cannon"));
            default -> pool.addAll(List.of("tide", "heart", "cannon", "thunder", "droplets"));
        }
        if (aliveDrowned(f) < 2) pool.add("summon"); // 소환은 모든 페이즈
        Collections.shuffle(pool, random);
        if (pool.contains("shield")) { // 기믹이 열려 있으면 먼저
            pool.remove("shield");
            pool.add(0, "shield");
        }
        String again = pool.size() > 1 && st.last != null ? st.last : null;
        if (again != null) { // 방금 쓴 것은 맨 뒤로 (다른 것이 모두 쿨타임이면 그래도 쓴다)
            pool.remove(again);
            pool.add(again);
        }
        for (String id : pool) {
            if (!cast(f, b, in, id, hp)) continue;
            break;
        }
    }

    private boolean cast(Boss.Fight f, Mob b, List<Player> in, String id, double hp) {
        State st = f.ng;
        switch (id) {
            case "shield" -> {
                used(f, id, 30, 3);
                shield(f, b);
            }
            case "cannon" -> {
                if (!ready(f, id, 9, 3)) return false;
                used(f, id, 9, 5);
                cannon(f, b, in);
            }
            case "droplets" -> {
                if (!ready(f, id, 10, 0)) return false;
                used(f, id, 10, 4);
                droplets(f, b, in);
            }
            case "vortex" -> {
                if (!ready(f, id, 12, 6)) return false;
                used(f, id, 12, 6);
                vortex(f, b);
            }
            case "summon" -> {
                if (!ready(f, id, 24, 8)) return false;
                used(f, id, 24, 6);
                summon(f, b);
            }
            case "thunder" -> {
                if (!ready(f, id, 11, 3)) return false;
                used(f, id, 11, 6);
                thunder(f, b, in);
            }
            case "cage" -> {
                if (!ready(f, id, 15, 6)) return false;
                used(f, id, 15, 6);
                cage(f, b, in);
            }
            case "clones" -> {
                if (!ready(f, id, 28, 8)) return false;
                used(f, id, 28, 14);
                clones(f, b);
            }
            case "reflect" -> {
                if (!ready(f, id, 24, 12)) return false;
                used(f, id, 24, 8);
                reflect(f, b, in);
            }
            case "tide" -> {
                if (!ready(f, id, 32, 3)) return false;
                used(f, id, 32, 14);
                tide(f, b);
            }
            case "heart" -> {
                if (!ready(f, id, 38, 14)) return false;
                used(f, id, 38, 6);
                heart(f, b, in);
            }
            default -> {
                return false;
            }
        }
        anim(f, animOf(id));
        return true;
    }

    /** 관리자 시험용: 쿨타임·간격과 상관없이 패턴 하나를 바로 쓴다 (페이즈와도 상관없음) */
    boolean force(Boss.Fight f, Mob b, List<Player> in, String id) {
        if (f.ng == null) f.ng = new State();
        if (in.isEmpty()) return false;
        f.ng.next.remove(id);
        f.gapUntil = 0;
        f.ng.busy = false;
        return cast(f, b, in, id, 1.0);
    }

    private int aliveDrowned(Boss.Fight f) {
        int n = 0;
        for (UUID id : f.minions) {
            Entity e = Bukkit.getEntity(id);
            if (e instanceof Drowned d && !d.isDead()) n++;
        }
        return n;
    }

    // ------------------------------------------------------------ 페이즈 전환

    /** 전환 중 2~3초는 보스와 플레이어 모두 무적 (숨 돌릴 틈) */
    private void shift(Boss.Fight f, Mob b, int to) {
        State st = f.ng;
        st.phase = to;
        st.transition = true;
        st.shield = false;
        st.busy = false;
        st.heartOn = false;
        st.clockOn = false;
        World w = f.center.getWorld();
        endShield(f, false);
        endClock(f);
        endHeartFx(f);
        for (UUID id : new ArrayList<>(st.targets.keySet())) dropTarget(f, id);
        final Location rip = new Location(w, f.center.getX(), fy(f) + 0.1, f.center.getZ());
        final ItemDisplay ripple = mdl(f, rip, null, "phase_ripple", 0.2f, 1f, 0.2f);
        nfx.set(ripple, "phase_ripple", 1f, 1f, 1f, 0, 0, 0, 40);
        gone(ripple, 44);
        clouds(f, to == 2); // 2페이즈 동안만 천장에 폭풍 구름
        if (to == 3) mdl(f, rip, null, "altar_crack", 1f, 1f, 1f); // 3페이즈 동안 제단 균열이 남는다 (전투가 끝나면 지워진다)
        boss.announce(f, to == 2 ? "[폭풍] 나르가스가 포효합니다! 하늘이 어두워집니다" : "[심연] 중앙 제단이 깨지며 바닥에 물이 차오릅니다!", to == 2 ? NamedTextColor.DARK_AQUA : NamedTextColor.DARK_BLUE);
        w.playSound(f.center, Sound.ENTITY_ELDER_GUARDIAN_CURSE, 3f, 0.6f);
        for (Player p : boss.inArena(f.arena)) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 70, 4, false, false));
            p.sendActionBar(Component.text("페이즈 전환! 잠시 숨을 돌리세요", NamedTextColor.AQUA));
        }
        repeat(f, 0, 4, 18, n -> { // 천장에서 비가 쏟아진다
            for (int i = 0; i < 40; i++) {
                double a = random.nextDouble() * Math.PI * 2, r = Math.sqrt(random.nextDouble()) * RP;
                w.spawnParticle(Particle.FALLING_WATER, f.center.getX() + Math.cos(a) * r, fy(f) + 10, f.center.getZ() + Math.sin(a) * r, 2, 0.2, 2, 0.2, 0);
            }
            if (n % 6 == 0) w.playSound(f.center, Sound.WEATHER_RAIN, 2f, 0.8f);
        });
        later(20, () -> {
            if (!f.ended) w.strikeLightningEffect(f.center.clone().add(0, 1, 0));
        });
        later(70, () -> {
            st.transition = false;
            f.gapUntil = f.vsec + 2;
            if (to == 3) f.ng.next.put("tide", f.vsec + 1); // 3페이즈는 곧바로 만조로
        });
    }

    // ------------------------------------------------------------ 1페이즈

    /** 수압 포격: 바닥에 파란 선으로 1.5초 예고, 뒤에 직선 물대포 (옆으로 피한다) */
    private void cannon(Boss.Fight f, Mob b, List<Player> in) {
        final Player t = pick(in);
        final Location from = floorOf(f, b.getLocation().getX(), b.getLocation().getZ());
        final Vector dir = flat(from, t.getLocation());
        final double len = 34, y = fy(f) + 0.15;
        final World w = from.getWorld();
        boss.announce(f, "수압 포격! 바닥의 파란 선을 피하세요", NamedTextColor.AQUA);
        b.lookAt(t.getEyeLocation());
        final Particle.DustOptions warn = new Particle.DustOptions(BLUE, 1.6f);
        repeat(f, 0, 5, 6, n -> line(w, from, dir, len, y, warn));
        final ItemDisplay warnMdl = mdl(f, new Location(w, from.getX(), y, from.getZ()), dir, "cannon_warning", 1f, 1f, (float) (len / 24.0));
        gone(warnMdl, 32);
        later(32, () -> {
            if (!live(f, b)) return;
            w.playSound(from, Sound.ENTITY_GUARDIAN_ATTACK, 2f, 0.7f);
            Location tip = f.model instanceof NargasModel nm ? nm.anchor("trident", 0f, 12.5f, 0f) : null;
            gone(mdl(f, tip != null ? tip : b.getLocation().clone().add(dir.clone().multiply(2.5)).add(0, 3, 0), dir, "cannon_muzzle", 1f, 1f, 1f), 8);
            for (int i = 0; i * 6 < len; i++) gone(mdl(f, new Location(w, from.getX() + dir.getX() * 6 * i, y + 1.0, from.getZ() + dir.getZ() * 6 * i), dir, "cannon_beam", 1f, 1f, 1f), 12);
            gone(mdl(f, new Location(w, from.getX() + dir.getX() * len, y, from.getZ() + dir.getZ() * len), null, "cannon_impact", 1f, 1f, 1f), 14);
            for (double d = 1; d <= len; d += 0.7) {
                double px = from.getX() + dir.getX() * d, pz = from.getZ() + dir.getZ() * d;
                w.spawnParticle(Particle.SPLASH, px, y + 0.8, pz, 8, 0.3, 0.4, 0.3, 0.1);
                w.spawnParticle(Particle.BUBBLE_POP, px, y + 0.8, pz, 3, 0.2, 0.3, 0.2, 0.05);
            }
            for (Player q : boss.inArena(f.arena)) {
                Vector v = q.getLocation().toVector().subtract(from.toVector()).setY(0);
                double along = v.dot(dir);
                if (along < 0 || along > len || q.getLocation().getY() - fy(f) > 2.5) continue;
                double side = v.clone().subtract(dir.clone().multiply(along)).length();
                if (side <= 1.7) {
                    q.damage(DROP_DMG, b);
                    q.setVelocity(q.getVelocity().add(dir.clone().multiply(0.5).setY(0.25)));
                }
            }
        });
    }

    /** 물방울 연사: 삼지창 끝에 물방울이 부풀어 오르고(예고), 플레이어를 향해 3연발이 날아간다. 옆으로 움직이면 피한다 */
    private void droplets(Boss.Fight f, Mob b, List<Player> in) {
        final World w = f.center.getWorld();
        final int volleys = f.enraged ? 4 : 3;
        boss.announce(f, "물방울 연사! 멈추지 말고 움직이세요", NamedTextColor.AQUA);
        final List<Drop> drops = new ArrayList<>();
        for (int v = 0; v < volleys; v++) {
            final long at = 10 + v * 14L;
            later(at, () -> { // 삼지창 끝에 물방울이 부풀어 오른다
                if (!live(f, b)) return;
                Location tip = f.model instanceof NargasModel nm ? nm.anchor("trident", 0f, 12.5f, 0f) : null;
                if (tip == null) tip = b.getLocation().clone().add(0, 4, 0);
                final Location tp = tip;
                final ItemDisplay orb = mdl(f, tp, null, "droplet", 0.2f, 0.2f, 0.2f);
                nfx.set(orb, "droplet", 1.5f, 1.5f, 1.5f, 0, 0, 0, 10);
                w.playSound(tp, Sound.BLOCK_BUBBLE_COLUMN_UPWARDS_AMBIENT, 1.2f, 1.6f);
                later(10, () -> {
                    nfx.remove(orb);
                    if (!live(f, b)) return;
                    w.playSound(tp, Sound.ENTITY_GUARDIAN_ATTACK, 1.2f, 1.6f);
                    w.spawnParticle(Particle.SPLASH, tp, 20, 0.3, 0.3, 0.3, 0.1);
                    for (Player p : in) {
                        if (!p.isOnline() || p.isDead()) continue;
                        Vector to = p.getLocation().add(0, 1.0, 0).toVector().subtract(tp.toVector());
                        if (to.lengthSquared() < 1e-6) continue;
                        to.normalize();
                        for (int s = -1; s <= 1; s++) { // 가운데 하나는 정조준, 양옆은 부채꼴
                            double a = Math.toRadians(14 * s);
                            double c = Math.cos(a), sn = Math.sin(a);
                            Vector d = new Vector(to.getX() * c - to.getZ() * sn, to.getY(), to.getX() * sn + to.getZ() * c).multiply(0.85);
                            Drop dr = new Drop(tp.clone(), d, 45);
                            dr.model = mdl(f, tp, d, "droplet", 1f, 1f, 1f);
                            drops.add(dr);
                        }
                    }
                });
            });
        }
        repeat(f, 10, 1, 14 * volleys + 70, n -> {
            for (java.util.Iterator<Drop> it = drops.iterator(); it.hasNext(); ) {
                Drop d = it.next();
                d.pos.add(d.vel);
                d.life--;
                Location l = d.pos.clone();
                if (d.model != null) {
                    l.setYaw(NargasFx.yawFor(d.vel));
                    nfx.glide(d.model, l, 1);
                } else {
                    w.spawnParticle(Particle.DRIPPING_WATER, l, 3, 0.08, 0.08, 0.08, 0);
                }
                w.spawnParticle(Particle.BUBBLE_POP, l, 1, 0.1, 0.1, 0.1, 0.02);
                boolean hit = false;
                for (Player q : boss.inArena(f.arena)) {
                    if (q.getLocation().add(0, 1, 0).distanceSquared(l) <= 1.4) {
                        q.damage(DROP_DMG, b);
                        q.setVelocity(q.getVelocity().add(new Vector(d.vel.getX(), 0, d.vel.getZ()).multiply(0.25).setY(0.15)));
                        hit = true;
                        break;
                    }
                }
                if (hit || d.life <= 0 || l.getBlock().getType().isSolid()) {
                    nfx.remove(d.model);
                    gone(mdl(f, l.clone().add(0, hit ? -1.0 : -0.4, 0), null, "droplet_splash", 1f, 1f, 1f), 8);
                    w.spawnParticle(Particle.SPLASH, l, 25, 0.4, 0.3, 0.4, 0.2);
                    w.playSound(l, Sound.ENTITY_PLAYER_SPLASH, 0.8f, 1.4f);
                    it.remove();
                }
            }
        });
    }

    /** 한 번 맞는 기본 피해(물방울 한 발이 기준, 포격·낙뢰는 같은 값, 소용돌이·반사 포격은 원래 비율대로): 네더라이트 풀세트 +40(받는 피해 -90%, 바닐라 방어 반영)이 보통 난이도에서 맞으면 약 1(반칸) */
    private static final double DROP_DMG = 43;

    private static final class Drop {
        final Location pos;
        final Vector vel;
        int life;
        ItemDisplay model;

        Drop(Location pos, Vector vel, int life) {
            this.pos = pos;
            this.vel = vel;
            this.life = life;
        }
    }

    /** 소용돌이 흡입: 원으로 예고, 약하게 끌어당긴 뒤 중심 범위 피해. 달리면 확실히 벗어난다 */
    private void vortex(Boss.Fight f, Mob b) {
        final Location c = floorOf(f, b.getLocation().getX(), b.getLocation().getZ());
        final World w = c.getWorld();
        boss.announce(f, "소용돌이! 중심에서 멀리 달려 벗어나세요", NamedTextColor.AQUA);
        boss.telegraph(c, 9.0, BLUE, 30);
        gone(mdl(f, c.clone().add(0, 0.1, 0), null, "vortex_mark", 1.5f, 1f, 1.5f), 30);
        later(30, () -> {
            if (!live(f, b)) return;
            w.playSound(c, Sound.ENTITY_ELDER_GUARDIAN_AMBIENT, 2f, 0.5f);
            final ItemDisplay va = mdl(f, c.clone().add(0, 0.2, 0), null, "vortex_a", 0.6f, 1f, 0.6f);
            final ItemDisplay vb = mdl(f, c.clone().add(0, 0.6, 0), null, "vortex_b", 0.6f, 1f, 0.6f);
            repeat(f, 0, 2, 13, n -> { // 서로 반대로 돌리며 커진다
                float s = 0.6f + 0.9f * Math.min(1f, n / 8f);
                nfx.set(va, "vortex_a", s, 1f, s, n * 28f, 0, 0, 2);
                nfx.set(vb, "vortex_b", s, 1f, s, -n * 28f, 0, 0, 2);
            });
            gone(va, 28);
            gone(vb, 28);
            repeat(f, 0, 2, 14, n -> { // 1.4초: 바깥에서도 안쪽으로 강하게 끌려 들어간다 (가까울수록 더 세고, 소용돌이처럼 살짝 돈다). 달리면 벗어난다
                for (Player q : boss.inArena(f.arena)) {
                    Location l = q.getLocation();
                    double d = Math.hypot(l.getX() - c.getX(), l.getZ() - c.getZ());
                    if (d > 14 || d < 1.5) continue;
                    Vector in = c.toVector().subtract(l.toVector()).setY(0).normalize();
                    Vector tan = new Vector(-in.getZ(), 0, in.getX());
                    double k = 0.20 + 0.10 * (1 - d / 14.0);
                    Vector nv = q.getVelocity().add(in.multiply(k)).add(tan.multiply(0.04));
                    if (nv.length() > 1.0) nv.normalize().multiply(1.0);
                    q.setVelocity(nv);
                    if (n % 4 == 0) q.sendActionBar(Component.text("소용돌이에 빨려 들어가요! 중심에서 멀리 달리세요", NamedTextColor.AQUA));
                }
                for (int i = 0; i < 24; i++) {
                    double a = random.nextDouble() * Math.PI * 2, r = 2 + random.nextDouble() * 7;
                    w.spawnParticle(Particle.CLOUD, c.getX() + Math.cos(a) * r, c.getY() + 0.3, c.getZ() + Math.sin(a) * r, 1, 0, 0, 0, 0);
                }
            });
            later(26, () -> {
                if (!live(f, b)) return;
                w.spawnParticle(Particle.EXPLOSION, c.clone().add(0, 0.5, 0), 3, 1.5, 0.3, 1.5, 0);
                w.playSound(c, Sound.ENTITY_GENERIC_EXPLODE, 1.5f, 0.8f);
                final ItemDisplay burst = mdl(f, c.clone().add(0, 0.1, 0), null, "vortex_burst", 0.4f, 1f, 0.4f);
                nfx.set(burst, "vortex_burst", 0.7f, 1f, 0.7f, 0, 0, 0, 10);
                gone(burst, 14);
                for (Player q : boss.inArena(f.arena)) {
                    Location l = q.getLocation();
                    if (Math.hypot(l.getX() - c.getX(), l.getZ() - c.getZ()) <= 3.8) q.damage(DROP_DMG * 8 / 9, b);
                }
            });
        });
    }

    /** 익사자 2마리 소환: 소환하는 동안 보스가 멈춰서 3초 동안 딜 기회 (받는 피해 2배) */
    private void summon(Boss.Fight f, Mob b) {
        final World w = f.center.getWorld();
        boss.announce(f, "익사자가 올라옵니다! 소환하는 동안 보스가 무방비예요", NamedTextColor.DARK_AQUA);
        f.weakUntil = Math.max(f.weakUntil, f.seconds + 4);
        for (int i = 0; i < 2; i++) {
            double a = random.nextDouble() * Math.PI * 2, r = 6 + random.nextDouble() * 6;
            Location at = floorOf(f, f.center.getX() + Math.cos(a) * r, f.center.getZ() + Math.sin(a) * r);
            boss.telegraph(at, 1.8, CYAN, 30);
            gone(mdl(f, at.clone().add(0, 0.1, 0), null, "summon_circle", 1f, 1f, 1f), 30);
            later(30, () -> {
                if (!live(f, b) || aliveDrowned(f) >= 2) return;
                w.spawnParticle(Particle.BUBBLE_COLUMN_UP, at, 40, 0.5, 1, 0.5, 0.1);
                gone(mdl(f, at.clone(), null, "summon_bubbles", 1f, 1f, 1f), 24);
                Drowned d = w.spawn(at, Drowned.class, m -> {
                    m.setPersistent(false);
                    m.setRemoveWhenFarAway(false);
                    m.setShouldBurnInDay(false);
                    m.setCanPickupItems(false);
                    m.getEquipment().clear();
                    m.getAttribute(Attribute.MAX_HEALTH).setBaseValue(60);
                    m.setHealth(60);
                    m.getPersistentDataContainer().set(boss.minionKey, PersistentDataType.BYTE, (byte) 1);
                });
                f.minions.add(d.getUniqueId());
                Player near = boss.inArena(f.arena).stream().findFirst().orElse(null);
                if (near != null) d.setTarget(near);
            });
        }
    }

    // ------------------------------------------------------------ [기믹] 색의 진주

    /** 보스 머리 위 색과 같은 진주 블록을 치면 보호막이 깨진다 (틀리면 보호막이 조금 회복). 보호막이 있는 동안 보스는 피해를 받지 않는다 */
    private void shield(Boss.Fight f, Mob b) {
        State st = f.ng;
        st.shield = true;
        st.busy = true;
        st.shieldCasts++;
        st.shieldSince = f.seconds;
        st.need = (int) SHIELD_HITS;
        st.color = random.nextInt(4);
        final World w = f.center.getWorld();
        boss.announce(f, "보호막이 보스를 감쌌습니다! 머리 위 색과 같은 진주를 치세요 (" + PEARL_NAME[st.color] + ")", NamedTextColor.LIGHT_PURPLE);
        for (int k = 0; k < 4; k++) { // 동서남북 받침대 위 진주 4색 (색은 섞어서)
            double a = Math.PI / 2 * k;
            int color = (k + st.shieldCasts) % 4;
            Location at = new Location(w, f.center.getX() + Math.cos(a) * 11, fy(f) + 3, f.center.getZ() + Math.sin(a) * 11);
            Target t = new Target();
            t.kind = "pearl";
            t.idx = color;
            ItemDisplay pm = mdl(f, at.clone().add(0, 0.7, 0), null, "pearl_" + PEARL_KEY[color], 1.1f, 1.1f, 1.1f);
            if (pm != null) {
                pm.setGlowing(true);
                pm.setGlowColorOverride(PEARL[color]);
                t.display = pm.getUniqueId();
                mdl(f, new Location(w, at.getX(), fy(f), at.getZ()), null, "pearl_pedestal", 1f, 1.4f, 1f); // 받침대
            } else {
                BlockDisplay d = block(f, at.clone().add(0, 0.2, 0), PEARL_BLOCK[color], 1.1f, true, PEARL[color]);
                t.display = d.getUniqueId();
            }
            hitbox(f, at.clone().add(0, 0.9, 0), 2, 1, t);
        }
        final BlockDisplay[] mark = {block(f, b.getLocation().clone().add(0, 5.2, 0), PEARL_BLOCK[st.color], 0.8f, true, PEARL[st.color])};
        f.fx.add(mark[0].getUniqueId());
        final ItemDisplay markM = mdl(f, b.getLocation().clone().add(0, 5.6, 0), null, "pearl_" + PEARL_KEY[st.color], 0.7f, 0.7f, 0.7f); // 머리 위 정답 색 (진주 모델을 작게)
        if (markM != null) {
            mark[0].setBlock(Material.AIR.createBlockData());
            st.markFx = markM.getUniqueId();
        }
        final ItemDisplay shieldM = mdl(f, b.getLocation().clone().add(0, 3.5, 0), null, "shield", 1.35f, 1.35f, 1.35f);
        if (shieldM != null) st.shieldFx = shieldM.getUniqueId();
        repeat(f, 0, 5, 600, n -> {
            if (!st.shield) {
                remove(mark[0].getUniqueId());
                if (markM != null) nfx.remove(markM);
                return;
            }
            Location l = b.getLocation().add(0, 5.2, 0);
            mark[0].teleport(l);
            if (markM != null) {
                markM.teleport(l.clone().add(0, 0.4, 0));
                nfx.swap(markM, "pearl_" + PEARL_KEY[st.color]);
            } else {
                mark[0].setBlock(Bukkit.createBlockData(PEARL_BLOCK[st.color]));
            }
            mark[0].setGlowColorOverride(PEARL[st.color]);
            if (shieldM != null) nfx.set(shieldM, st.need == 1 ? "shield_cracked" : "shield", 1.35f, 1.35f, 1.35f, n * 6f, 0, 0, 5); // 천천히 돈다
            if (n % 2 == 0) {
                for (int i = 0; i < 20; i++) {
                    double a = Math.PI * 2 * i / 20;
                    w.spawnParticle(Particle.DUST, b.getLocation().getX() + Math.cos(a) * 3.2, b.getLocation().getY() + 1.5 + Math.sin(a * 2), b.getLocation().getZ() + Math.sin(a) * 3.2,
                            1, 0, 0, 0, 0, new Particle.DustOptions(Color.fromRGB(150, 190, 255), 1.4f));
                }
            }
        });
    }

    // ------------------------------------------------------------ 2페이즈

    /** 낙뢰 표식: 바닥 원 3~5개, 1.8초 뒤 번개. 원 밖으로 이동한다 */
    private void thunder(Boss.Fight f, Mob b, List<Player> in) {
        final World w = f.center.getWorld();
        int n = 3 + Math.min(2, in.size() - 1) + (f.enraged ? 1 : 0);
        boss.announce(f, "낙뢰 표식! 원 밖으로 이동하세요", NamedTextColor.YELLOW);
        for (int i = 0; i < n; i++) {
            Location base = i < in.size() ? in.get(i).getLocation() : in.get(random.nextInt(in.size())).getLocation();
            double a = random.nextDouble() * Math.PI * 2, r = i < in.size() ? random.nextDouble() * 3 : 4 + random.nextDouble() * 8;
            double x = Math.max(f.center.getX() - RP + 2, Math.min(f.center.getX() + RP - 2, base.getX() + Math.cos(a) * r));
            double z = Math.max(f.center.getZ() - RP + 2, Math.min(f.center.getZ() + RP - 2, base.getZ() + Math.sin(a) * r));
            final Location spot = floorOf(f, x, z);
            boss.telegraph(spot, 3.0, YELLOW, 36);
            gone(mdl(f, spot.clone().add(0, 0.1, 0), null, "thunder_mark", 1f, 1f, 1f), 36);
            later(36, () -> {
                if (!live(f, b)) return;
                w.strikeLightningEffect(spot);
                gone(mdl(f, spot.clone(), null, "thunder_bolt", 1f, 1f, 1f), 6);
                gone(mdl(f, spot.clone().add(0, 0.1, 0), null, "thunder_impact", 1f, 1f, 1f), 14);
                w.spawnParticle(Particle.ELECTRIC_SPARK, spot.clone().add(0, 1, 0), 40, 1.2, 1, 1.2, 0.3);
                for (Player q : boss.inArena(f.arena)) {
                    Location l = q.getLocation();
                    if (Math.hypot(l.getX() - spot.getX(), l.getZ() - spot.getZ()) <= 3.0) q.damage(DROP_DMG, b);
                }
            });
        }
    }

    /** 물감옥: 한 명을 3초 가둔다 (자동 해제). 갇힌 동안 보스는 공격하지 않는다 */
    private void cage(Boss.Fight f, Mob b, List<Player> in) {
        final Player t = pick(in);
        final World w = f.center.getWorld();
        boss.announce(f, t.getName() + " 님 발밑에 물감옥! 3초면 풀려요", NamedTextColor.AQUA);
        t.sendActionBar(Component.text("발밑에 물감옥이 솟아나요! 1.5초 안에 밖으로 피하세요", NamedTextColor.AQUA));
        final Location spot = t.getLocation().clone();
        boss.telegraph(spot, 2.2, CYAN, 30);
        // 발밑에서 바로 솟아난다: 점점 커지며 돌다가 1.5초 뒤에 가둔다
        final ItemDisplay cg = mdl(f, spot.clone(), null, "cage", 0.3f, 0.1f, 0.3f);
        nfx.set(cg, "cage", 1f, 1f, 1f, 180f, 0, 0, 30);
        w.playSound(spot, Sound.BLOCK_BUBBLE_COLUMN_UPWARDS_AMBIENT, 2f, 1.2f);
        repeat(f, 0, 3, 10, n -> {
            for (int i = 0; i < 10; i++) {
                double a = Math.PI * 2 * i / 10 + n * 0.3;
                w.spawnParticle(Particle.BUBBLE_POP, spot.getX() + Math.cos(a) * 1.4, spot.getY() + 0.2 + n * 0.25, spot.getZ() + Math.sin(a) * 1.4, 1, 0, 0, 0, 0);
            }
        });
        f.gapUntil = Math.max(f.gapUntil, f.vsec + 6);
        later(30, () -> {
            if (!live(f, b)) {
                nfx.remove(cg);
                return;
            }
            for (Player q : boss.inArena(f.arena)) {
                Location l = q.getLocation();
                if (Math.hypot(l.getX() - spot.getX(), l.getZ() - spot.getZ()) > 2.2) continue;
                q.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 6, false, false));
                q.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, 60, 128, false, false));
                q.sendActionBar(Component.text("갇혔어요! 3초 뒤 자동으로 풀려요", NamedTextColor.AQUA));
            }
            w.playSound(spot, Sound.BLOCK_BEACON_ACTIVATE, 1.5f, 1.6f);
            nfx.set(cg, "cage", 1f, 1f, 1f, 540f, 0, 0, 60); // 갇힌 동안 계속 돈다
            f.gapUntil = Math.max(f.gapUntil, f.vsec + 4); // 갇힌 동안 보스는 쉰다
            repeat(f, 0, 4, 15, n -> {
                for (int i = 0; i < 16; i++) {
                    double a = Math.PI * 2 * i / 16;
                    w.spawnParticle(Particle.BUBBLE_POP, spot.getX() + Math.cos(a) * 1.6, spot.getY() + 0.2 + n * 0.12, spot.getZ() + Math.sin(a) * 1.6, 1, 0, 0, 0, 0);
                }
            });
            later(60, () -> {
                nfx.remove(cg);
                gone(mdl(f, spot.clone(), null, "cage_break", 1f, 1f, 1f), 10);
            });
        });
    }

    // ------------------------------------------------------------ [기믹] 분신 안개

    /** 보스를 포함해 3곳에 몸이 나타난다. 거품이 올라오는 진짜를 공격한다. 가짜를 치면 깜빡인 뒤 밀려나기만 한다 */
    private void clones(Boss.Fight f, Mob b) {
        State st = f.ng;
        final World w = f.center.getWorld();
        boss.announce(f, "분신 안개! 거품이 올라오는 진짜를 공격하세요", NamedTextColor.LIGHT_PURPLE);
        final double off = random.nextDouble() * Math.PI * 2;
        final Location[] spots = new Location[3];
        for (int i = 0; i < 3; i++) {
            double a = off + Math.PI * 2 * i / 3;
            spots[i] = new Location(w, f.center.getX() + Math.cos(a) * 11, fy(f) + 2.5, f.center.getZ() + Math.sin(a) * 11);
        }
        final int real = random.nextInt(3);
        b.teleport(spots[real]);
        gone(mdl(f, spots[real].clone().add(0, 9.5, 0), null, "clone_bubble", 1.8f, 1.8f, 1.8f), 160); // 진짜 머리 위 큰 거품 (몸이 7칸이라 머리 위로 높이)
        for (Player gp : boss.inArena(f.arena)) gp.sendActionBar(Component.text("머리 위에 거품이 떠 있는 것이 진짜예요!", NamedTextColor.AQUA));
        final List<UUID> decoys = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            if (i == real) continue;
            ElderGuardian g = w.spawn(spots[i], ElderGuardian.class, m -> {
                m.setAI(false);
                m.setGravity(false);
                m.setSilent(true);
                m.setPersistent(false);
                m.setRemoveWhenFarAway(false);
                if (nfx.on()) m.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, PotionEffect.INFINITE_DURATION, 0, false, false)); // 모델을 얹는다
                m.customName(Component.text("나르가스의 분신", NamedTextColor.DARK_AQUA));
                m.setCustomNameVisible(true);
                var sc = m.getAttribute(Attribute.SCALE);
                if (sc != null) sc.setBaseValue(3.5);
                m.getAttribute(Attribute.MAX_HEALTH).setBaseValue(1000);
                m.setHealth(1000);
                m.getPersistentDataContainer().set(boss.minionKey, PersistentDataType.BYTE, (byte) 1);
            });
            f.minions.add(g.getUniqueId());
            if (nfx.on()) {
                final Location dl = spots[i].clone();
                dl.setDirection(f.center.toVector().subtract(dl.toVector()).setY(0));
                final NargasModel dm = new NargasModel(w, dl);
                st.decoyModels.put(g.getUniqueId(), dm);
                final UUID gid = g.getUniqueId();
                repeat(f, 0, 2, 82, n -> {
                    NargasModel cur = st.decoyModels.get(gid);
                    if (cur != null) cur.update(dl);
                });
            }
            Target t = new Target();
            t.kind = "decoy";
            t.hp = t.max = 1;
            st.targets.put(g.getUniqueId(), t);
            decoys.add(g.getUniqueId());
        }
        repeat(f, 0, 5, 40, n -> { // 진짜는 거품, 가짜는 아무것도 없다 (8초)
            w.spawnParticle(Particle.BUBBLE_COLUMN_UP, b.getLocation().add(0, 2.5, 0), 14, 0.4, 1.2, 0.4, 0.1);
            w.spawnParticle(Particle.BUBBLE_COLUMN_UP, b.getLocation().add(0, 8.0, 0), 16, 0.6, 1.0, 0.6, 0.1);
            if (n % 4 == 0) w.spawnParticle(Particle.BUBBLE, b.getLocation().add(0, 5, 0), 8, 0.6, 0.3, 0.6, 0.05);
        });
        f.weakUntil = Math.max(f.weakUntil, f.seconds + 4); // 맞추는 동안 딜 기회
        later(160, () -> {
            if (f.model instanceof NargasModel gm2) gm2.setGlow(null);
            for (UUID id : decoys) dropTarget(f, id);
            if (live(f, b)) w.spawnParticle(Particle.CLOUD, b.getLocation().add(0, 2, 0), 30, 2, 1, 2, 0.05);
        });
    }

    // ------------------------------------------------------------ [기믹] 반사 물대포

    /** 보스가 한 명에게 큰 물대포를 쏜다. 거울 기둥 뒤에 숨으면 반사되어 보스가 그로기(6초, 받는 피해 2배). 그냥 피하면 피해도 딜 타임도 없다 */
    private void reflect(Boss.Fight f, Mob b, List<Player> in) {
        State st = f.ng;
        final Player t = pick(in);
        final World w = f.center.getWorld();
        final Location from = floorOf(f, b.getLocation().getX(), b.getLocation().getZ());
        final Location aim = t.getLocation().clone();
        final Vector dir = flat(from, aim);
        final double len = Math.hypot(aim.getX() - from.getX(), aim.getZ() - from.getZ()) + 6;
        // 거울 기둥 4개 (대각선, 반지름 11): 임시 표시 (모델이 오면 nfx_mirror_pillar)
        final List<Location> mirrors = new ArrayList<>();
        for (int k = 0; k < 4; k++) {
            double a = Math.PI / 2 * k + Math.PI / 4;
            mirrors.add(floorOf(f, f.center.getX() + Math.cos(a) * 11, f.center.getZ() + Math.sin(a) * 11));
        }
        final List<UUID> shown = new ArrayList<>();
        final List<ItemDisplay> pillars = new ArrayList<>();
        for (Location m : mirrors) {
            ItemDisplay pd = mdl(f, m.clone().add(0, 0.1, 0), f.center.toVector().subtract(m.toVector()).setY(0), "mirror_pillar", 1f, 1f, 1f); // 반사면(+Z)이 가운데를 본다
            pillars.add(pd);
            if (pd != null) {
                shown.add(pd.getUniqueId());
                continue;
            }
            BlockDisplay d = block(f, m.clone().add(0, 0.1, 0), Material.LIGHT_BLUE_STAINED_GLASS, 1.6f, true, Color.fromRGB(150, 220, 255));
            d.setTransformation(new Transformation(new Vector3f(-0.8f, 0f, -0.8f), new Quaternionf(), new Vector3f(1.6f, 4f, 1.6f), new Quaternionf()));
            shown.add(d.getUniqueId());
        }
        boss.announce(f, "반사 물대포! 거울 기둥 뒤에 숨으면 반사돼요", NamedTextColor.AQUA);
        b.lookAt(t.getEyeLocation());
        final Particle.DustOptions warn = new Particle.DustOptions(CYAN, 2.0f);
        repeat(f, 0, 5, 8, n -> line(w, from, dir, len, fy(f) + 0.2, warn)); // 2초 예고
        later(42, () -> {
            if (!live(f, b)) {
                for (UUID id : shown) remove(id);
                return;
            }
            // 선 위에서 보스에 가장 가까운 거울 기둥 (선에서 1.4칸 안)
            double hitAt = -1;
            int hitIdx = -1;
            for (int mi = 0; mi < mirrors.size(); mi++) {
                Location m = mirrors.get(mi);
                Vector v = m.toVector().subtract(from.toVector()).setY(0);
                double along = v.dot(dir);
                if (along < 1 || along > len) continue;
                double side = v.clone().subtract(dir.clone().multiply(along)).length();
                if (side <= 1.4 && (hitAt < 0 || along < hitAt)) {
                    hitAt = along;
                    hitIdx = mi;
                }
            }
            for (int mi = 0; mi < shown.size(); mi++) {
                if (mi == hitIdx && pillars.get(mi) != null) {
                    nfx.swap(pillars.get(mi), "mirror_lit"); // 반사되는 순간 번쩍인다
                    final UUID keep = shown.get(mi);
                    later(14, () -> remove(keep));
                } else {
                    remove(shown.get(mi));
                }
            }
            final double beamEnd = hitAt > 0 ? hitAt : len;
            for (int i = 0; i * 6 < beamEnd; i++) gone(mdl(f, new Location(w, from.getX() + dir.getX() * 6 * i, fy(f) + 1.2, from.getZ() + dir.getZ() * 6 * i), dir, "cannon_beam", 1f, 1f, 1f), 12);
            if (hitAt > 0) {
                final Vector back = dir.clone().multiply(-1);
                for (int i = 0; i * 6 < beamEnd; i++) gone(mdl(f, new Location(w, from.getX() + dir.getX() * (beamEnd - 6 * i), fy(f) + 1.8, from.getZ() + dir.getZ() * (beamEnd - 6 * i)), back, "reflect_beam", 1f, 1f, 1f), 14);
                gone(mdl(f, b.getLocation().clone().add(0, 7.2, 0), null, "stun_stars", 1f, 1f, 1f), 120);
            }
            w.playSound(from, Sound.ENTITY_GUARDIAN_ATTACK, 2f, 0.5f);
            final double end = hitAt > 0 ? hitAt : len;
            for (double d = 1; d <= end; d += 0.7) {
                w.spawnParticle(Particle.SPLASH, from.getX() + dir.getX() * d, fy(f) + 0.9, from.getZ() + dir.getZ() * d, 10, 0.4, 0.5, 0.4, 0.1);
            }
            if (hitAt > 0) { // 반사: 같은 선을 따라 보스에게 되돌아온다
                for (double d = end; d >= 1; d -= 0.7) {
                    w.spawnParticle(Particle.END_ROD, from.getX() + dir.getX() * d, fy(f) + 1.4, from.getZ() + dir.getZ() * d, 2, 0.2, 0.2, 0.2, 0.02);
                }
                boss.announce(f, "반사 성공! 나르가스가 그로기 상태예요 (6초, 받는 피해 2배)", NamedTextColor.GOLD);
                st.stunUntil = f.seconds + 6;
                f.weakUntil = Math.max(f.weakUntil, f.seconds + 7);
                w.playSound(b.getLocation(), Sound.ENTITY_ELDER_GUARDIAN_HURT, 2f, 0.8f);
                w.spawnParticle(Particle.ENCHANT, b.getLocation().add(0, 2, 0), 40, 1.5, 1.5, 1.5, 0.5);
                f.gapUntil = Math.max(f.gapUntil, f.vsec + 7);
                return;
            }
            for (Player q : boss.inArena(f.arena)) { // 막지 못했다: 선 위의 사람만 맞는다
                Vector v = q.getLocation().toVector().subtract(from.toVector()).setY(0);
                double along = v.dot(dir);
                if (along < 0 || along > len || q.getLocation().getY() - fy(f) > 2.5) continue;
                double side = v.clone().subtract(dir.clone().multiply(along)).length();
                if (side <= 2.0) q.damage(DROP_DMG * 10 / 9, b);
            }
        });
    }

    // ------------------------------------------------------------ 3페이즈

    /** 만조: 진짜 물이 두 층으로 차올랐다가 빠진다 (수조 벽 안, 윗면 y=2). 산호 기둥 위로 피신하고, 물속에 오래 있으면 수압이 쌓인다 */
    private void tide(Boss.Fight f, Mob b) {
        State st = f.ng;
        if (st.tideOn) return;
        st.tideOn = true;
        st.busy = true;
        final World w = f.center.getWorld();
        boss.announce(f, "만조! 산호 기둥 위로 올라가세요", NamedTextColor.DARK_AQUA);
        w.playSound(f.center, Sound.AMBIENT_UNDERWATER_ENTER, 3f, 0.6f);
        final int total = 95; // 2틱 간격 단계: 첫 층 0.5초 뒤, 둘째 층 3.5초 뒤, 6초 유지, 빠지는 데 약 3초 (총 약 19초)
        repeat(f, 0, 2, total, n -> {
            if (n == 5) {
                setTideLayer(f, 1, true);
                st.tideY = 1.0;
                w.playSound(f.center, Sound.ENTITY_PLAYER_SPLASH, 2f, 0.6f);
            } else if (n == 35) {
                setTideLayer(f, 2, true);
                st.tideY = 2.0;
                w.playSound(f.center, Sound.ENTITY_PLAYER_SPLASH, 2f, 0.5f);
            } else if (n == 75) {
                setTideLayer(f, 2, false);
                st.tideY = 1.0;
            } else if (n == 90) {
                setTideLayer(f, 1, false);
                st.tideY = 0;
            }
            if (n % 5 == 0 && st.tideY > 0) {
                for (int i = 0; i < 20; i++) {
                    double a = random.nextDouble() * Math.PI * 2, r = Math.sqrt(random.nextDouble()) * RP;
                    w.spawnParticle(Particle.BUBBLE, f.center.getX() + Math.cos(a) * r, fy(f) + st.tideY, f.center.getZ() + Math.sin(a) * r, 1, 0.2, 0.1, 0.2, 0);
                }
            }
            if (n == total - 1) {
                drainTide(f);
                st.tideOn = false;
                st.busy = false;
                f.gapUntil = Math.max(f.gapUntil, f.vsec + 3);
                boss.announce(f, "물이 빠졌습니다", NamedTextColor.AQUA);
            }
        });
        // repeat 는 전투가 끝나면 멈추므로, 남은 물은 finish() 에서 따로 치운다
    }

    /** 진짜 물 한 층(1: 바닥 위 첫 칸, 2: 둘째 칸)을 전투 구역(반지름 RP) 안의 빈 칸에만 채우거나 비운다. 물리 갱신 없이 바꿔서 번지거나 튀지 않는다 */
    private void setTideLayer(Boss.Fight f, int layer, boolean on) {
        final World w = f.center.getWorld();
        final int cx = f.center.getBlockX(), cz = f.center.getBlockZ(), y = f.center.getBlockY() + layer;
        final int r = (int) RP;
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                if (dx * dx + dz * dz > RP * RP) continue;
                org.bukkit.block.Block bl = w.getBlockAt(cx + dx, y, cz + dz);
                if (on) {
                    if (bl.getType() == Material.AIR) bl.setType(Material.WATER, false);
                } else if (bl.getType() == Material.WATER) {
                    bl.setType(Material.AIR, false);
                }
            }
        }
        if (on) st(f).tideLayers = Math.max(st(f).tideLayers, layer);
    }

    private State st(Boss.Fight f) {
        return f.ng;
    }

    /** 남은 만조 물을 모두 치운다 (전투 종료·중단 때도 부른다) */
    private void drainTide(Boss.Fight f) {
        State st = f.ng;
        if (st == null || f.center.getWorld() == null) return;
        for (int layer = st.tideLayers; layer >= 1; layer--) setTideLayer(f, layer, false);
        st.tideLayers = 0;
        st.tideY = 0;
    }

    /** 물속 판정: 수위보다 낮은 곳에 있으면 수압이 쌓인다 (감속, 약한 피해). 수면 위로 올라가면 리셋 */
    private void pressureTick(Boss.Fight f, Mob src, List<Player> in) {
        State st = f.ng;
        for (Player p : in) {
            boolean under = false;
            if (st.tideOn && st.tideY > 0.3) {
                Location l = p.getLocation();
                under = l.getY() < fy(f) + st.tideY - 0.2 && Math.hypot(l.getX() - f.center.getX(), l.getZ() - f.center.getZ()) <= RP + 1;
            }
            // 심해의 심장 구역(반지름 6): 공기 방울 기둥을 들른 사람은 8초 동안 안전
            if (st.heartOn) {
                Location l = p.getLocation();
                if (Math.hypot(l.getX() - f.center.getX(), l.getZ() - f.center.getZ()) <= 6 && f.seconds >= st.airUntil.getOrDefault(p.getUniqueId(), 0)) {
                    p.damage(2.0, src);
                    p.sendActionBar(Component.text("산소가 부족해요! 공기 방울 기둥에 들르세요", NamedTextColor.RED));
                }
            }
            int c = st.pressure.getOrDefault(p.getUniqueId(), 0);
            if (!under) {
                if (c > 0) st.pressure.put(p.getUniqueId(), 0);
                continue;
            }
            c++;
            st.pressure.put(p.getUniqueId(), c);
            p.damage(1.5, src);
            if (c >= 6) p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, c >= 12 ? 1 : 0, false, false));
            p.sendActionBar(Component.text("수압 " + c + "초  (수면 위로 올라가세요)", c >= 12 ? NamedTextColor.RED : NamedTextColor.AQUA));
        }
    }

    // ------------------------------------------------------------ [기믹] 심해의 심장

    /** 보스가 무적이 되고, 바닥 한가운데 심해의 심장이 나타난다. 심장 주변(반지름 6)은 산소가 없어서 공기 방울 기둥 3개를 들르며 가서 부순다.
     *  부수면 10초 그로기 (받는 피해 2배). 45초 안에 못 부수면 심장이 사라진다 (시간만 흐른다) */
    private void heart(Boss.Fight f, Mob b, List<Player> in) {
        State st = f.ng;
        st.heartOn = true;
        st.busy = true;
        st.airUntil.clear();
        final World w = f.center.getWorld();
        boss.announce(f, "심해의 심장이 드러났습니다! 공기 방울 기둥에 들러 숨을 쉬며 심장을 부수세요", NamedTextColor.DARK_AQUA);
        Location hl = new Location(w, f.center.getX(), fy(f) + 1.5, f.center.getZ());
        Target ht = new Target();
        ht.kind = "heart";
        ItemDisplay hm = mdl(f, new Location(w, f.center.getX(), fy(f), f.center.getZ()), null, "heart", 1f, 1f, 1f);
        if (hm != null) {
            ht.display = hm.getUniqueId();
        } else {
            BlockDisplay hd = block(f, hl.clone().add(0, -0.4, 0), Material.PRISMARINE, 1.8f, true, Color.fromRGB(60, 200, 255));
            ht.display = hd.getUniqueId();
        }
        final Slime hit = hitbox(f, hl, 3, Boss.BASE_HEALTH * 0.05, ht);
        final List<Location> columns = new ArrayList<>();
        final double off = random.nextDouble() * Math.PI * 2;
        for (int i = 0; i < 3; i++) {
            double a = off + Math.PI * 2 * i / 3;
            columns.add(floorOf(f, f.center.getX() + Math.cos(a) * 11, f.center.getZ() + Math.sin(a) * 11));
        }
        for (Location c : columns) {
            ItemDisplay ac = mdl(f, c.clone().add(0, 0.1, 0), null, "air_column", 1f, 1f, 1f);
            if (ac != null) st.heartFx.add(ac.getUniqueId());
        }
        repeat(f, 0, 4, 20 * 45 / 4, n -> {
            if (!st.heartOn) return;
            if (hm != null && hm.isValid()) { // 박동: 크기가 맥박처럼 커졌다 작아진다
                float pulse = 1f + 0.07f * (float) Math.sin(n * 0.9);
                nfx.set(hm, ht.idx == 0 ? "heart" : "heart_cracked_" + ht.idx, pulse, pulse, pulse, 0, 0, 0, 4);
            }
            for (Location c : columns) {
                w.spawnParticle(Particle.BUBBLE_COLUMN_UP, c.clone().add(0, 1, 0), 12, 0.3, 1.5, 0.3, 0.1);
                for (Player q : boss.inArena(f.arena)) {
                    if (Math.hypot(q.getLocation().getX() - c.getX(), q.getLocation().getZ() - c.getZ()) <= 1.8 && f.seconds >= st.airUntil.getOrDefault(q.getUniqueId(), 0)) {
                        st.airUntil.put(q.getUniqueId(), f.seconds + 8);
                        q.sendActionBar(Component.text("숨을 쉬었어요! 8초 동안 심장 근처에서 버틸 수 있어요", NamedTextColor.GREEN));
                        q.playSound(q.getLocation(), Sound.ENTITY_PLAYER_SPLASH, 1f, 1.4f);
                    }
                }
            }
            w.spawnParticle(Particle.DUST, hl, 10, 0.8, 0.8, 0.8, 0, new Particle.DustOptions(Color.fromRGB(60, 200, 255), 1.8f));
            if (n % 4 == 0) w.playSound(hl, Sound.BLOCK_BEACON_AMBIENT, 1.5f, 0.6f);
        });
        later(20L * 45, () -> {
            if (!st.heartOn || f.ended) return;
            boss.announce(f, "심해의 심장이 가라앉았습니다. 시간이 지났어요", NamedTextColor.GRAY);
            endHeart(f, hit.getUniqueId());
        });
    }

    private void endHeartFx(Boss.Fight f) {
        for (UUID id : f.ng.heartFx) remove(id);
        f.ng.heartFx.clear();
    }

    private void endHeart(Boss.Fight f, UUID id) {
        State st = f.ng;
        endHeartFx(f);
        st.heartOn = false;
        st.busy = false;
        st.airUntil.clear();
        dropTarget(f, id);
        f.gapUntil = Math.max(f.gapUntil, f.vsec + 3);
    }

    // ------------------------------------------------------------ [기믹] 조수 시계

    private void endClock(Boss.Fight f) {
        State st = f.ng;
        remove(st.clockRing);
        remove(st.clockHand);
        st.clockRing = null;
        st.clockHand = null;
    }

    /** 체력 10% 이하: 30초 안에 못 잡으면 보스가 체력 일부를 회복하고 만조를 한 번 더 일으킨다 (최대 3번) */
    private void clock(Boss.Fight f, Mob b, List<Player> in, double hp) {
        State st = f.ng;
        if (!st.clockOn && st.clockUses < 3) {
            st.clockOn = true;
            st.clockUntil = f.seconds + 30;
            ItemDisplay cr = mdl(f, b.getLocation().clone().add(0, 8.0, 0), null, "clock_ring", 1f, 1f, 1f);
            ItemDisplay ch = mdl(f, b.getLocation().clone().add(0, 8.1, 0), null, "clock_hand", 1f, 1f, 1f);
            st.clockRing = cr == null ? null : cr.getUniqueId();
            st.clockHand = ch == null ? null : ch.getUniqueId();
            boss.announce(f, "조수 시계가 돌기 시작했습니다! 30초 안에 쓰러뜨리세요", NamedTextColor.RED);
        }
        if (!st.clockOn) return;
        int left = st.clockUntil - f.seconds;
        if (st.clockHand != null && Bukkit.getEntity(st.clockHand) instanceof ItemDisplay hd2) { // 30초에 한 바퀴
            nfx.set(hd2, "clock_hand", 1f, 1f, 1f, 360f * (1f - Math.max(0, left) / 30f), 0, 0, 20);
            if (st.clockRing != null && Bukkit.getEntity(st.clockRing) instanceof ItemDisplay rd) rd.teleport(b.getLocation().clone().add(0, 8.0, 0));
            hd2.teleport(b.getLocation().clone().add(0, 8.1, 0));
        }
        for (Player p : in) p.sendActionBar(Component.text("조수 시계 " + Math.max(0, left) + "초", left <= 10 ? NamedTextColor.RED : NamedTextColor.AQUA));
        if (left <= 0) {
            st.clockOn = false;
            endClock(f);
            st.clockUses++;
            double max = b.getAttribute(Attribute.MAX_HEALTH).getValue();
            b.setHealth(Math.min(max, b.getHealth() + max * 0.04));
            boss.announce(f, "조수가 되돌아옵니다! 나르가스가 체력을 조금 회복했어요 (" + st.clockUses + "/3)", NamedTextColor.RED);
            f.center.getWorld().playSound(f.center, Sound.ENTITY_ELDER_GUARDIAN_CURSE, 2f, 0.7f);
            st.next.put("tide", f.vsec + 1);
        }
    }

    // ------------------------------------------------------------ 맞았을 때

    /** 진주·심장·분신이 맞았다. dmg = 보스 체력 기준으로 환산한 피해 */
    void targetHit(Boss.Fight f, Mob m, Player by, double dmg) {
        State st = f.ng;
        if (st == null) return;
        Target t = st.targets.get(m.getUniqueId());
        if (t == null) return;
        World w = m.getWorld();
        long now = System.currentTimeMillis();
        switch (t.kind) {
            case "decoy" -> { // 가짜: 깜빡이다가 밀려나기만 한다
                if (now - t.lastHit < 1500) return;
                t.lastHit = now;
                w.playSound(m.getLocation(), Sound.ENTITY_ELDER_GUARDIAN_HURT, 1f, 1.4f);
                by.sendActionBar(Component.text("가짜예요! 거품이 올라오는 진짜를 노리세요", NamedTextColor.YELLOW));
                final Location at = m.getLocation();
                gone(mdl(f, at.clone().add(0, 0.1, 0), null, "clone_flicker", 1f, 1f, 1f), 20);
                repeat(f, 0, 3, 6, n -> w.spawnParticle(Particle.CLOUD, at.clone().add(0, 2, 0), 12, 1, 1, 1, 0.02));
                later(20, () -> {
                    if (f.ended) return;
                    for (Player q : boss.inArena(f.arena)) {
                        Location l = q.getLocation();
                        if (l.distance(at) > 5) continue;
                        Vector away = l.toVector().subtract(at.toVector()).setY(0);
                        if (away.lengthSquared() < 1e-6) away = new Vector(1, 0, 0);
                        q.setVelocity(away.normalize().multiply(0.9).setY(0.35)); // 넉백만, 피해 없음
                    }
                });
            }
            case "pearl" -> {
                if (!st.shield || now - t.lastHit < 400) return;
                t.lastHit = now;
                if (t.idx == st.color) {
                    st.need--;
                    gone(mdl(f, m.getLocation().clone().add(0, 0.2, 0), null, "pearl_hit", 1f, 1f, 1f), 10);
                    if (st.need == 1 && st.shieldFx != null && Bukkit.getEntity(st.shieldFx) instanceof ItemDisplay sd) nfx.swap(sd, "shield_cracked");
                    w.playSound(m.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 2f, 1.3f);
                    w.spawnParticle(Particle.END_ROD, m.getLocation().add(0, 1, 0), 20, 0.4, 0.5, 0.4, 0.1);
                    if (st.need <= 0) {
                        st.shield = false;
                        st.busy = false;
                        endShield(f, true);
                        f.weakUntil = Math.max(f.weakUntil, f.seconds + 9); // 보호막이 깨진 직후 딜 타임
                        for (UUID id : new ArrayList<>(st.targets.keySet())) if ("pearl".equals(st.targets.get(id).kind)) dropTarget(f, id);
                        boss.announce(f, "보호막이 깨졌습니다! 지금 공격하세요 (8초 동안 받는 피해 2배)", NamedTextColor.GOLD);
                        w.playSound(f.center, Sound.BLOCK_GLASS_BREAK, 2f, 0.6f);
                        if (Bukkit.getEntity(f.boss) instanceof Mob bb) w.spawnParticle(Particle.EXPLOSION, bb.getLocation().add(0, 2, 0), 5, 1.5, 1.5, 1.5, 0);
                        f.gapUntil = Math.max(f.gapUntil, f.vsec + 4);
                    } else {
                        st.color = random.nextInt(4);
                        boss.announce(f, "맞았어요! 다음 색: " + PEARL_NAME[st.color] + " (남은 " + st.need + "번)", NamedTextColor.GREEN);
                    }
                } else {
                    st.need = Math.min(3, st.need + 1);
                    w.playSound(m.getLocation(), Sound.BLOCK_ANVIL_LAND, 1f, 1.6f);
                    by.sendActionBar(Component.text("틀렸어요! " + PEARL_NAME[st.color] + " 진주를 치세요 (남은 " + st.need + "번)", NamedTextColor.RED));
                }
            }
            case "heart" -> {
                if (!st.heartOn) return;
                t.hp -= dmg;
                double ratio = t.max > 0 ? t.hp / t.max : 1;
                int stage = ratio < 0.34 ? 2 : ratio < 0.67 ? 1 : 0;
                if (stage > t.idx && t.display != null && Bukkit.getEntity(t.display) instanceof ItemDisplay hdm) {
                    t.idx = stage;
                    nfx.swap(hdm, "heart_cracked_" + stage);
                }
                w.spawnParticle(Particle.DUST, m.getLocation(), 8, 0.5, 0.5, 0.5, 0, new Particle.DustOptions(Color.fromRGB(60, 200, 255), 1.6f));
                w.playSound(m.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_HIT, 1.4f, 0.5f + (float) (1 - Math.max(0, t.hp) / t.max));
                if (t.hp > 0) return;
                w.spawnParticle(Particle.EXPLOSION, m.getLocation(), 4, 1, 1, 1, 0);
                w.playSound(m.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, 2f, 0.6f);
                gone(mdl(f, new Location(w, m.getLocation().getX(), fy(f), m.getLocation().getZ()), null, "heart_break", 1f, 1f, 1f), 24);
                if (Bukkit.getEntity(f.boss) instanceof Mob sb) gone(mdl(f, sb.getLocation().clone().add(0, 7.2, 0), null, "stun_stars", 1f, 1f, 1f), 200);
                boss.announce(f, "심해의 심장이 부서졌습니다! 나르가스가 그로기 상태예요 (10초, 받는 피해 2배)", NamedTextColor.GOLD);
                st.stunUntil = f.seconds + 10;
                f.weakUntil = Math.max(f.weakUntil, f.seconds + 11);
                endHeart(f, m.getUniqueId());
            }
            default -> { }
        }
    }

    /** 몸이 맞을 수 있는지 (보호막·전환 중에는 피해를 받지 않는다) */
    static boolean immune(Boss.Fight f) {
        return f.ng != null && f.ng.immune();
    }
}
