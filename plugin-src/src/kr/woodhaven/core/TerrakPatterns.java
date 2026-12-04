package kr.woodhaven.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Slime;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;

/**
 * 테라크(돌·모래 정령)의 패턴. 설계 원칙은 나르가스와 같다: 즉사 없음, 큰 공격은 1.5~2초 바닥 예고 뒤 발동, 한 번에 하나씩.
 * 경기장은 terrak_encounter_v1/map 의 모래 신전(지붕이 있는 실내, 바닥 90x90). 좌표는 arena_manifest.json 기준(보스 자리 0,0, 바닥 블록 y=64)이고
 * 여기서는 전투 중심(바닥 블록 높이 cy)에서 잰 상대값으로 쓴다.
 *
 * 한 바퀴(가상 초, 난이도가 높을수록 빨리 돈다):
 *  1. 투석 (20초): 손에 바위를 모아 던진다. 바닥 예고 원 → 착탄 → 잔해 더미(잠깐 느려짐). 천장 낙석도 섞인다(정해진 네 곳)
 *  2. 발판 상승 (4초): 네 방향 3단 발판(진짜 블록)이 표시 2초 뒤 한 단씩 솟는다
 *  3. 모래폭풍 예고 (3초) → 모래폭풍 (10초): 발 높이가 바닥+3.8 아래면 계속 피해 (manifest storm: 65~66.8 위험, 67.8 이상 안전 = 3단 위)
 *  4. 핵 노출 (10초): 폭풍이 끝나면 한 발판 옆으로 내려와 가슴 핵을 드러낸다. 핵을 치면 큰 피해, 몸도 이때는 제 피해를 받는다
 *  5. 정리 (3초): 핵이 닫히고 가운데로 돌아가며 발판이 내려간다 → 1로
 * 핵이 닫혀 있는 동안 몸은 돌 갑옷이라 받는 피해가 줄어든다 (ARMOR).
 *
 * 페이즈 (체력): 1페이즈 100~66% 는 위 한 바퀴 그대로. 1의 '투척' 단계에서 쓰는 공격을 페이즈마다 늘린다 (직전 패턴은 다시 고르지 않는다).
 *  2페이즈 66~33% (진입: 포효·천장 먼지·북쪽 문 수호상 눈이 켜짐): 모래 쓸기, 지진 파동, 유사 구덩이, 엄폐 투석
 *  3페이즈 33% 이하 (진입: 태양 봉인문이 빛나고 바닥 태양 모자이크가 켜짐): 태양 광선, 바위 감옥, 모래 하수인. 발판 단계에 모래 강(두 길)
 *  대붕괴: 체력 10% 이하와 격노 때 한 번씩. 난이도가 높을수록 예고가 짧고(보통 1 · 어려움 0.85 · 지옥 0.7배) 개수가 많다.
 */
final class TerrakPatterns {

    /** 단계와 길이(가상 초) */
    static final int THROW = 0, RISE = 1, WARN = 2, STORM = 3, CORE = 4, RESET = 5, MIRROR = 6;
    /** MIRROR(태양 심판)는 시간이 아니라 성공·실패로 끝난다 */
    private static final int[] LEN = {20, 4, 3, 10, 10, 3, 9999};
    /** 핵이 닫혀 있을 때 몸이 받는 피해 배율, 핵을 맞혔을 때 배율 */
    static final double ARMOR = 0.6, CORE_MULT = 3.0, MIRROR_MULT = 4.0;
    /** 모래폭풍: 이 높이(바닥 블록 위 칸) 아래에 발이 있으면 위험. 3단 발판 윗면(바닥+4)만 안전 */
    static final double SAFE_FEET = 3.8;
    /** 전투 바닥 반 너비 (arena bounds ±45) */
    static final double HALF = 45.5;
    private static final Color AMBER = Color.fromRGB(255, 176, 60), SAND = Color.fromRGB(222, 190, 120), RED = Color.fromRGB(240, 90, 40);
    /** 발판 길: 방향(x,z)과 단마다 중심 거리·높이 (arena_manifest platforms: route_1 = -z, 2 = +x, 3 = +z, 4 = -x) */
    private static final int[][] ROUTES = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
    private static final int[] STEP_DIST = {32, 25, 18}, STEP_TOP = {1, 2, 3};
    private static final int PLAT_HALF = 3;
    /** 천장 낙석 자리 (ceiling_drop_zones, 바닥 위 45칸 천장에서 떨어진다) */
    private static final int[][] CEIL = {{-32, 0}, {32, 0}, {0, -36}, {0, 36}};
    private static final int CEIL_Y = 45;
    /** 손에 든 바위의 가운데 (모델 픽셀, held_boulder 그룹의 대략 가운데) */
    private static final double[] HAND = {-9.3, 28, 4.7};
    /** 가슴 핵 (glow 그룹: 앞면 z≈0.9, 높이 14~22) */
    private static final double[] CORE_PT = {8, 18, 0.9};
    private static final String[] BOULDERS = {"boulder_a", "boulder_b", "boulder_c"};

    /** 전투마다 하나 */
    static final class State {
        int stage = THROW, stageAt = 2, cycles;
        int nextThrow = 3, ceilA = 11, ceilB = 16;
        boolean storming, exposed, moving;
        /** 솟아 있는 발판 블록 (월드 좌표) */
        final List<int[]> placed = new ArrayList<>();
        /** 내려가는 중(층마다 늦게 거둔다)이라 아직 남아 있는 발판 블록: 전투가 끝나면 finish 가 바로 되돌린다 */
        final List<int[]> lowering = new ArrayList<>();
        /** 발판·감옥 블록을 놓기 전 그 칸에 있던 것 (보이지 않는 빛 블록 등): 거둘 때 되돌린다 */
        final java.util.Map<Long, BlockData> was = new java.util.HashMap<>();
        /** 잔해 더미: 자리와 사라지는 가상 초 */
        final List<Location> rubble = new ArrayList<>();
        final List<Integer> rubbleUntil = new ArrayList<>();
        final List<ItemDisplay> rubbleFx = new ArrayList<>();
        final List<ItemDisplay> stormFx = new ArrayList<>(), rims = new ArrayList<>();
        UUID core;
        ItemDisplay halo;
        int route;
        /** 페이즈(1~3)와 투척 단계의 다음 공격 시각·직전 공격 */
        int phase = 1, nextPick = 3;
        String last;
        boolean collapse10, collapseRage, collapsePending;
        /** 유사 구덩이: 자리와 끝나는 서버 틱 */
        final List<Location> pits = new ArrayList<>();
        final List<Long> pitUntil = new ArrayList<>();
        /** 바위 감옥: 갇힌 사람 → 껍데기 블록과 풀리는 서버 틱 */
        final java.util.Map<UUID, Prison> prisons = new java.util.HashMap<>();
        /** 모래 하수인 (핵이 드러날 때 살아 있으면 보스를 회복시킨다) */
        final List<UUID> sandlings = new ArrayList<>();
        /** 3페이즈에 켠 바닥 태양 모자이크 (원래 노란 테라코타) */
        final List<int[]> lit = new ArrayList<>();
        /** 모래 강이 흐르는 길 번호 (발판 단계 동안) */
        final List<Integer> river = new ArrayList<>();
        final List<ItemDisplay> riverFx = new ArrayList<>();
        /** 태양 심판(태양 거울): 진행 중이면 그 상태, 다음에 올 바퀴 번호 (3페이즈 진입 직후 한 번, 그 뒤 2바퀴마다) */
        Judgment judgment;
        int mirrorCycle = -1;
        /** 앞 패턴의 예고·판정이 끝나는 서버 틱: 그 전에는 다음 패턴을 고르지 않는다 (예고끼리 겹치지 않게) */
        long busyUntil;
    }

    /** 바위 감옥 하나 */
    static final class Prison {
        final List<int[]> cells = new ArrayList<>();
        long until;
        ItemDisplay shell;
    }

    private final Boss boss;
    private final WoodhavenPlugin plugin;
    private final TerrakFx tfx;
    private final Random random = new Random();

    TerrakPatterns(Boss boss, WoodhavenPlugin plugin) {
        this.boss = boss;
        this.plugin = plugin;
        this.tfx = new TerrakFx(plugin);
    }

    // ------------------------------------------------------------ 공통

    private void later(long ticks, Runnable r) {
        plugin.getServer().getScheduler().runTaskLater(plugin, r, Math.max(1, ticks));
    }

    private boolean live(Boss.Fight f, Mob b) {
        return boss.active(f) && !f.ended && !b.isDead();
    }

    private static BossModel model(Boss.Fight f) {
        return f.model instanceof BossModel m ? m : null;
    }

    /** 전투 중심에서 (x, y, z) 떨어진 자리. y 는 바닥 블록 위로 몇 칸 (1 이면 바닥 윗면) */
    private static Location rel(Boss.Fight f, double x, double y, double z) {
        return f.center.clone().add(x, y, z);
    }

    private static boolean near(Location a, Location b, double r) {
        double dx = a.getX() - b.getX(), dz = a.getZ() - b.getZ();
        return dx * dx + dz * dz <= r * r && Math.abs(a.getY() - b.getY()) <= 3;
    }

    private static float yawTo(Location from, Location to) {
        double dx = to.getX() - from.getX(), dz = to.getZ() - from.getZ();
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    private static Vector forward(float yaw) {
        double r = Math.toRadians(yaw);
        return new Vector(-Math.sin(r), 0, Math.cos(r));
    }

    /** 이 사람이 모래폭풍에 닿는 높이에 있나 (전투 바닥 안, 발이 바닥+3.8 아래) */
    boolean inStorm(Boss.Fight f, Location l) {
        double dx = l.getX() - f.center.getX(), dz = l.getZ() - f.center.getZ();
        if (Math.abs(dx) > HALF || Math.abs(dz) > HALF) return false;
        double up = l.getY() - f.center.getY();
        return up > 0.5 && up < SAFE_FEET;
    }

    /** l 아래로 처음 나오는 단단한 면(바닥이나 솟은 발판 윗면)의 높이. 점프 중에 노려도 바닥에 표시가 뜨게 */
    private static Location ground(Boss.Fight f, Location l) {
        Location g = l.clone();
        int y = l.getBlockY();
        int min = f.center.getBlockY();
        while (y > min && !f.world.getBlockAt(l.getBlockX(), y - 1, l.getBlockZ()).getType().isSolid()) y--;
        g.setY(Math.max(y, min + 1));
        return g;
    }

    /** 신전 조명용 보이지 않는 빛 블록 (terrak_map_detail.py lighting): 비어 있는 칸으로 본다 */
    private static final BlockData LIGHT_BLOCK = org.bukkit.Bukkit.createBlockData("minecraft:light[level=10]"); // terrak_map_detail.py FLOOR_LIGHT

    private static boolean free(Block b) {
        return b.getType().isAir() || b.getType() == Material.LIGHT;
    }

    /** terrak_map_detail.py 가 전투 바닥 머리 높이에 깐 빛 블록 자리 (바닥 블록 위 2칸, 가운데에서 x·z 가 3의 배수) */
    private static boolean isLightCell(int dx, int up, int dz) {
        return up == 2 && Math.floorMod(dx, 3) == 0 && Math.floorMod(dz, 3) == 0;
    }

    private static long key(Block b) {
        return ((long) b.getX() & 0x3FFFFFF) << 38 | ((long) b.getZ() & 0x3FFFFFF) << 12 | (b.getY() & 0xFFF);
    }

    private void bar(Player p, String text, NamedTextColor c) {
        p.sendActionBar(Component.text(text, c));
    }

    // ------------------------------------------------------------ 진행

    /** 전투를 시작할 때: 지난번에 서버가 갑자기 꺼져 남아 있을지 모르는 발판을 치운다 */
    void begin(Boss.Fight f) {
        f.tk = new State();
        clearPlatforms(f);
        unlightMosaic(f, true);
    }

    /** 가상 1초마다 (Boss.tickFight) */
    void tick(Boss.Fight f, Mob b, List<Player> in, double hp) {
        State st = f.tk;
        if (st == null) return;
        int now = f.vsec;
        long tick = f.world.getFullTime();
        // 잔해 더미: 안에 있으면 잠깐 느려진다 (피해 없음)
        for (int i = st.rubble.size() - 1; i >= 0; i--) {
            if (now >= st.rubbleUntil.get(i)) {
                tfx.fade(st.rubbleFx.get(i), 10);
                st.rubble.remove(i);
                st.rubbleUntil.remove(i);
                st.rubbleFx.remove(i);
                continue;
            }
            for (Player p : in) {
                if (near(p.getLocation(), st.rubble.get(i), 2.4)) p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 30, 1, false, false));
            }
        }
        if (in.isEmpty()) return;
        int ph = hp <= 0.33 ? 3 : hp <= 0.66 ? 2 : 1;
        if (ph > st.phase) toPhase(f, b, ph);
        if (hp <= 0.10 && !st.collapse10) {
            st.collapse10 = true;
            st.collapsePending = true;
        }
        if (f.enraged && !st.collapseRage) {
            st.collapseRage = true;
            st.collapsePending = true;
        }
        if (!st.moving && !st.exposed && st.judgment == null) face(b, in);
        int len = LEN[st.stage] - (st.stage == CORE && hp <= 0.33 ? 2 : 0) + (st.stage == THROW && st.phase >= 2 ? 4 : 0);
        if (now >= st.stageAt + len) {
            if (st.stage == THROW && st.mirrorCycle >= 0 && st.cycles >= st.mirrorCycle) { // 발판·폭풍·핵 노출 대신 태양 심판
                st.mirrorCycle = st.cycles + 2;
                mirrors(f, b);
                return;
            }
            st.stage = st.stage == RESET ? THROW : st.stage + 1;
            st.stageAt = now;
            enter(f, b, in, hp);
            return;
        }
        if (st.stage == THROW) {
            if (now >= st.nextPick && now <= st.stageAt + len - 3 && tick >= st.busyUntil) pick(f, b, in, hp, st.stageAt + len - now);
        } else if (st.stage == STORM && hp <= 0.33 && now == st.stageAt + 4) {
            ceiling(f, b, in, 1); // 체력이 적으면 폭풍 중에도 낮은 발판 쪽에 낙석
        }
    }

    /** 새 단계에 들어설 때 */
    private void enter(Boss.Fight f, Mob b, List<Player> in, double hp) {
        State st = f.tk;
        switch (st.stage) {
            case THROW -> {
                st.cycles++;
                st.nextThrow = f.vsec + 1;
            }
            case RISE -> {
                raise(f, b);
                if (st.phase >= 3) later(70, () -> sandRiver(f, b));
            }
            case WARN -> stormWarn(f, b);
            case STORM -> storm(f, b);
            case CORE -> {
                stopRiver(f);
                sandlingsHeal(f, b);
                expose(f, b, in);
            }
            default -> reset(f, b, in);
        }
    }

    private void face(Mob b, List<Player> in) {
        in.stream().min(Comparator.comparingDouble(p -> p.getLocation().distanceSquared(b.getLocation())))
                .ifPresent(p -> b.setRotation(yawTo(b.getLocation(), p.getLocation()), 0));
    }

    // ------------------------------------------------------------ 1. 바위 투척

    private Location hand(Boss.Fight f, Mob b) {
        BossModel m = model(f);
        Location h = m == null ? null : m.point("held_boulder", HAND[0], HAND[1], HAND[2]);
        return h != null ? h : b.getLocation().add(0, 7, 0);
    }

    /** count 명(또는 같은 사람 근처 여러 곳)을 노려 바위를 던진다 */
    private void throwBoulders(Boss.Fight f, Mob b, List<Player> in, int count) {
        List<Player> pool = new ArrayList<>(in);
        java.util.Collections.shuffle(pool, random);
        List<Location> spots = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            Player t = pool.get(i % pool.size());
            Location s = t.getLocation().clone();
            if (i >= pool.size()) s.add((random.nextDouble() - 0.5) * 8, 0, (random.nextDouble() - 0.5) * 8);
            spots.add(ground(f, s.add(0, 0.5, 0))); // 서 있는 면 (바닥 또는 발판 위)
            bar(t, "바위가 날아옵니다! 주황 원에서 벗어나세요", NamedTextColor.GOLD);
        }
        b.setRotation(yawTo(b.getLocation(), spots.get(0)), 0);
        BossModel m = model(f);
        if (m != null) m.boulder(true);
        // 손에 돌이 모인다 (0.8초)
        ItemDisplay orbit = tfx.spawn(f, hand(f, b).add(0, -1.2, 0), "gather_orbit", random.nextInt(360), 0.3f);
        tfx.scale(orbit, 1f, 10);
        Location hp = hand(f, b);
        hp.getWorld().playSound(hp, Sound.BLOCK_GRINDSTONE_USE, 1.2f, 0.6f);
        hp.getWorld().spawnParticle(Particle.BLOCK, hp, 30, 1.2, 1.2, 1.2, 0, Material.SANDSTONE.createBlockData());
        List<ItemDisplay> marks = new ArrayList<>();
        for (Location s : spots) {
            ItemDisplay mk = tfx.spawn(f, s.clone().add(0, 0.03, 0), "impact_mark", random.nextInt(4) * 90f, 0.3f);
            tfx.scale(mk, 1f, 12);
            marks.add(mk);
            zone(f, s, 3.0, 36, true);
        }
        later(14, () -> {
            if (!live(f, b)) return;
            BossModel mm = model(f);
            if (mm != null) mm.windup(8);
        });
        later(22, () -> { // 던진다
            tfx.fade(orbit, 4);
            if (!live(f, b)) return;
            BossModel mm = model(f);
            if (mm != null) mm.boulder(false);
            Location from = hand(f, b);
            from.getWorld().playSound(from, Sound.ENTITY_IRON_GOLEM_ATTACK, 1.4f, 0.5f);
            for (int i = 0; i < spots.size(); i++) fly(f, b, from, spots.get(i), marks.get(i), i);
        });
        later(46, () -> {
            BossModel mm = model(f);
            if (mm != null && live(f, b)) mm.boulder(true); // 다시 바위를 만들어 쥔다
        });
    }

    /** 바위 하나가 포물선으로 12틱 날아가 착탄한다 */
    private void fly(Boss.Fight f, Mob b, Location from, Location to, ItemDisplay mark, int idx) {
        fly(f, b, from, to, mark, idx, 10, true);
    }

    /** dmg 0 이면 맞는 사람 없이 부서지기만 한다 (엄폐 기둥에 막힌 바위) */
    private void fly(Boss.Fight f, Mob b, Location from, Location to, ItemDisplay mark, int idx, double dmg, boolean heap) {
        final int steps = 6, per = 2;
        float yaw = yawTo(from, to);
        ItemDisplay rock = tfx.spawn(f, from.clone().add(0, -1.5, 0), BOULDERS[(idx + random.nextInt(3)) % 3], yaw, 1f);
        ItemDisplay trail = tfx.spawn(f, from.clone().add(0, -1, 0), "throw_trail", yaw + 180f, 0.8f);
        for (int k = 1; k <= steps; k++) {
            final double t = (double) k / steps;
            later((long) k * per, () -> {
                double arc = Math.sin(Math.PI * t) * 4.0;
                Location p = from.clone().multiply(1 - t).add(to.clone().multiply(t)).add(0, arc - 1.5 * (1 - t), 0);
                tfx.move(rock, p, per);
                tfx.move(trail, p.clone().add(0, 0.5, 0), per);
                p.getWorld().spawnParticle(Particle.FALLING_DUST, p.clone().add(0, 1.5, 0), 6, 0.5, 0.5, 0.5, 0, Material.SAND.createBlockData());
            });
        }
        later((long) steps * per + 1, () -> {
            tfx.remove(rock);
            tfx.remove(trail);
            tfx.fade(mark, 4);
            if (!live(f, b)) return;
            impact(f, b, to, 3.0, dmg, heap);
        });
    }

    /** 착탄: 반경 r 안의 사람에게 피해와 살짝 띄움, 충격 링·파편, 그리고 잔해 더미 */
    private void impact(Boss.Fight f, Mob b, Location at, double r, double dmg, boolean heap) {
        World w = at.getWorld();
        w.playSound(at, Sound.ENTITY_GENERIC_EXPLODE, 1.2f, 0.6f);
        w.playSound(at, Sound.BLOCK_STONE_BREAK, 1.5f, 0.5f);
        w.spawnParticle(Particle.BLOCK, at.clone().add(0, 0.5, 0), 70, r * 0.6, 0.5, r * 0.6, 0, Material.SANDSTONE.createBlockData());
        w.spawnParticle(Particle.DUST, at.clone().add(0, 0.6, 0), 40, r * 0.6, 0.3, r * 0.6, 0, new Particle.DustOptions(SAND, 2f));
        ItemDisplay ring = tfx.spawn(f, at.clone().add(0, 0.03, 0), "impact_ring", random.nextInt(360), 0.4f);
        tfx.scale(ring, 1f, 6);
        later(14, () -> tfx.fade(ring, 8));
        ItemDisplay shards = tfx.spawn(f, at.clone(), "impact_shards", random.nextInt(360), 0.5f);
        tfx.scale(shards, 1f, 5);
        later(12, () -> tfx.fade(shards, 6));
        for (Player q : dmg <= 0 ? List.<Player>of() : boss.inArena(f.arena)) {
            if (near(q.getLocation(), at, r)) {
                q.damage(dmg, b);
                q.setVelocity(q.getVelocity().add(new Vector(0, 0.45, 0)));
            }
        }
        if (heap) {
            State st = f.tk;
            ItemDisplay h = tfx.spawn(f, at.clone().add(0, 0.02, 0), "rubble_heap", random.nextInt(360), 0.2f);
            tfx.scale(h, 1f, 6);
            st.rubble.add(at.clone());
            st.rubbleUntil.add(f.vsec + 14);
            st.rubbleFx.add(h);
        }
    }

    // ------------------------------------------------------------ 천장 낙석

    /** 천장 낙석: 정해진 네 자리 중 사람에게 가까운 count 곳. 바닥 표시 2초 뒤 천장 조각이 떨어진다 */
    private void ceiling(Boss.Fight f, Mob b, List<Player> in, int count) {
        List<int[]> zones = new ArrayList<>(List.of(CEIL));
        zones.sort(Comparator.comparingDouble(z -> in.stream().mapToDouble(p -> rel(f, z[0], 1, z[1]).distanceSquared(p.getLocation())).min().orElse(0)));
        alert(f, "천장 낙석", "붉은 원 밖으로", false);
        for (int i = 0; i < Math.min(count, zones.size()); i++) {
            int[] z = zones.get(i);
            Location spot = ground(f, rel(f, z[0], 4.5, z[1])); // 발판이 솟아 있으면 그 윗면
            ItemDisplay mk = tfx.spawn(f, spot.clone().add(0, 0.03, 0), "ceiling_mark", 0f, 0.3f);
            tfx.scale(mk, 1f, 12);
            zone(f, spot, 3.5, 40, true);
            World w = spot.getWorld();
            for (int k = 0; k < 4; k++) { // 천장에서 부스러기가 떨어진다
                later(k * 8L, () -> {
                    if (live(f, b)) w.spawnParticle(Particle.FALLING_DUST, rel(f, z[0], CEIL_Y - 1, z[1]), 25, 2.5, 0.2, 2.5, 0, Material.SANDSTONE.createBlockData());
                });
            }
            later(28, () -> {
                if (!live(f, b)) {
                    tfx.remove(mk);
                    return;
                }
                ItemDisplay slab = tfx.spawn(f, rel(f, z[0], CEIL_Y - 2, z[1]), "ceiling_slab", random.nextInt(4) * 90f, 1f);
                w.playSound(spot, Sound.BLOCK_DRIPSTONE_BLOCK_BREAK, 2f, 0.5f);
                later(1, () -> tfx.move(slab, spot, 12));
                later(14, () -> {
                    tfx.fade(mk, 4);
                    tfx.fade(slab, 10);
                    if (live(f, b)) impact(f, b, spot, 3.5, 12, true);
                });
            });
        }
    }

    // ------------------------------------------------------------ 2. 발판 상승

    /** 발판 하나(길 r, 단 k)의 칸들: 높이 1..top 의 7x7 */
    private void raise(Boss.Fight f, Mob b) {
        boss.announce(f, "신전 바닥에서 네 갈래 발판이 솟아오릅니다! 가장 높은 3단 발판을 기억하세요", NamedTextColor.YELLOW);
        BossModel m = model(f);
        if (m != null) m.cast(30);
        List<ItemDisplay> marks = new ArrayList<>();
        for (int[] r : ROUTES) {
            for (int k = 0; k < 3; k++) {
                Location c = rel(f, r[0] * STEP_DIST[k], 1.03, r[1] * STEP_DIST[k]);
                ItemDisplay mk = tfx.spawn(f, c, "platform_mark", 0f, 0.4f);
                tfx.scale(mk, 1f, 10);
                marks.add(mk);
            }
        }
        for (int layer = 1; layer <= 3; layer++) {
            final int ly = layer;
            later(40 + (layer - 1) * 8L, () -> {
                if (!live(f, b)) return;
                if (ly == 1) for (ItemDisplay mk : marks) tfx.fade(mk, 6);
                for (int[] r : ROUTES) {
                    for (int k = 0; k < 3; k++) {
                        if (STEP_TOP[k] < ly) continue;
                        placeLayer(f, r[0] * STEP_DIST[k], r[1] * STEP_DIST[k], ly, ly == STEP_TOP[k]);
                        if (ly == 1) {
                            Location c = rel(f, r[0] * STEP_DIST[k], 1, r[1] * STEP_DIST[k]);
                            ItemDisplay dust = tfx.spawn(f, c, "platform_rise_dust", random.nextInt(4) * 90f, 0.6f);
                            tfx.scale(dust, 1f, 10);
                            later(24, () -> tfx.fade(dust, 10));
                        }
                    }
                }
                f.world.playSound(f.center, Sound.BLOCK_PISTON_EXTEND, 2f, 0.5f);
                f.world.playSound(f.center, Sound.BLOCK_GRINDSTONE_USE, 2f, 0.4f);
                if (ly == 3) {
                    for (int[] r : ROUTES) { // 안전한 3단 발판 윗면에 테두리
                        Location top = rel(f, r[0] * STEP_DIST[2], 4.02, r[1] * STEP_DIST[2]);
                        ItemDisplay rim = tfx.spawn(f, top, "safe_platform_rim", 0f, 1f);
                        f.tk.rims.add(rim);
                    }
                }
            });
        }
    }

    /** 발판 한 층을 진짜 블록으로 깐다 (빈 칸에만). 그 칸에 서 있던 사람은 윗면으로 올려 준다 */
    private void placeLayer(Boss.Fight f, int px, int pz, int ly, boolean top) {
        int bx = f.center.getBlockX(), by = f.center.getBlockY(), bz = f.center.getBlockZ();
        BlockData cut = Material.CUT_SANDSTONE.createBlockData(), chis = Material.CHISELED_SANDSTONE.createBlockData();
        for (int dx = -PLAT_HALF; dx <= PLAT_HALF; dx++) {
            for (int dz = -PLAT_HALF; dz <= PLAT_HALF; dz++) {
                Block blk = f.world.getBlockAt(bx + px + dx, by + ly, bz + pz + dz);
                if (!free(blk)) continue;
                f.tk.was.put(key(blk), blk.getBlockData());
                // 윗면은 맵의 올라간 발판(platforms_raised_preview)처럼 대각선 줄무늬
                blk.setBlockData(top && Math.floorMod(px + dx + pz + dz, 5) == 0 ? chis : cut, false);
                f.tk.placed.add(new int[]{blk.getX(), blk.getY(), blk.getZ()});
            }
        }
        for (Player p : boss.inArena(f.arena)) {
            Location l = p.getLocation();
            if (l.getBlockX() < bx + px - PLAT_HALF || l.getBlockX() > bx + px + PLAT_HALF
                    || l.getBlockZ() < bz + pz - PLAT_HALF || l.getBlockZ() > bz + pz + PLAT_HALF) continue;
            if (l.getY() < by + ly + 1 && l.getY() > by + 0.5) p.teleport(l.clone().add(0, by + ly + 1.01 - l.getY(), 0));
        }
    }

    /** 솟은 발판을 위층부터 거둔다 (instant 면 한꺼번에) */
    private void lower(Boss.Fight f, boolean instant) {
        State st = f.tk;
        if (st == null || st.placed.isEmpty()) return;
        List<int[]> cells = new ArrayList<>(st.placed);
        st.placed.clear();
        for (ItemDisplay r : st.rims) tfx.fade(r, 8);
        st.rims.clear();
        cells.sort(Comparator.comparingInt(c -> -c[1]));
        int top = cells.get(0)[1];
        for (int[] c : cells) {
            if (instant) {
                undoCell(f, c);
                continue;
            }
            st.lowering.add(c);
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                if (st.lowering.remove(c)) undoCell(f, c); // 그 사이 finish 가 이미 되돌렸으면 건너뛴다
            }, 1 + (top - c[1]) * 8L);
        }
        if (!instant) {
            f.world.playSound(f.center, Sound.BLOCK_PISTON_CONTRACT, 2f, 0.5f);
            f.world.spawnParticle(Particle.BLOCK, f.center.clone().add(0, 1.5, 0), 200, 30, 1, 30, 0, Material.SANDSTONE.createBlockData());
        }
    }

    /** 발판 블록 한 칸을 놓기 전 상태로 되돌린다 */
    private void undoCell(Boss.Fight f, int[] c) {
        Block blk = f.world.getBlockAt(c[0], c[1], c[2]);
        BlockData old = f.tk.was.remove(key(blk));
        if (blk.getType() == Material.CUT_SANDSTONE || blk.getType() == Material.CHISELED_SANDSTONE) {
            blk.setBlockData(old != null ? old : Material.AIR.createBlockData(), false);
        }
    }

    /** 발판 자리에 남아 있는 발판 블록을 모두 치운다 (서버가 갑자기 꺼졌을 때 남은 것). 맵 원본은 이 자리가 비어 있다 */
    private void clearPlatforms(Boss.Fight f) {
        int bx = f.center.getBlockX(), by = f.center.getBlockY(), bz = f.center.getBlockZ();
        for (int[] r : ROUTES) {
            for (int k = 0; k < 3; k++) {
                for (int ly = 1; ly <= 3; ly++) {
                    for (int dx = -PLAT_HALF; dx <= PLAT_HALF; dx++) {
                        for (int dz = -PLAT_HALF; dz <= PLAT_HALF; dz++) {
                            Block blk = f.world.getBlockAt(bx + r[0] * STEP_DIST[k] + dx, by + ly, bz + r[1] * STEP_DIST[k] + dz);
                            if (blk.getType() != Material.CUT_SANDSTONE && blk.getType() != Material.CHISELED_SANDSTONE) continue;
                            blk.setBlockData(isLightCell(r[0] * STEP_DIST[k] + dx, ly, r[1] * STEP_DIST[k] + dz) ? LIGHT_BLOCK : Material.AIR.createBlockData(), false);
                        }
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------ 3. 모래폭풍

    private void stormWarn(Boss.Fight f, Mob b) {
        BossModel m = model(f);
        if (m != null) m.cast(60);
        for (Player p : boss.inArena(f.arena)) {
            p.showTitle(Title.title(Component.text("모래폭풍이 몰려옵니다!", NamedTextColor.GOLD),
                    Component.text("가장 높은 3단 발판 위로 올라가세요", NamedTextColor.YELLOW)));
            p.playSound(p.getLocation(), Sound.ITEM_ELYTRA_FLYING, 0.8f, 0.6f);
        }
        State st = f.tk;
        // 낮은 층을 덮는 모래 띠: 보스 둘레 소용돌이 하나 + 바닥 둘레에 조각 여러 장 (위험한 높이를 보여 준다)
        ItemDisplay ring = tfx.spawn(f, b.getLocation().clone().add(0, 0.05, 0), "sandstorm_ring", 0f, 0.3f);
        tfx.scale(ring, 1.2f, 50);
        st.stormFx.add(ring);
        int[][] rings = {{13, 6}, {27, 10}, {40, 14}};
        for (int[] rr : rings) {
            double off = random.nextDouble() * Math.PI;
            for (int i = 0; i < rr[1]; i++) {
                double a = off + Math.PI * 2 * i / rr[1];
                Location at = rel(f, Math.cos(a) * rr[0], 1.02, Math.sin(a) * rr[0]);
                if (Math.abs(at.getX() - f.center.getX()) > HALF || Math.abs(at.getZ() - f.center.getZ()) > HALF) continue;
                float yaw = (float) Math.toDegrees(a) + 90f; // 둘레를 따라 흐르는 방향
                ItemDisplay sec = tfx.spawn(f, at, "sandstorm_sector", yaw, 0.2f);
                tfx.scale(sec, 1f, 50);
                st.stormFx.add(sec);
            }
        }
    }

    private void storm(Boss.Fight f, Mob b) {
        State st = f.tk;
        st.storming = true;
        boss.announce(f, "모래폭풍! 3단 발판 위만 안전합니다", NamedTextColor.GOLD);
        final int[] n = {0};
        final org.bukkit.scheduler.BukkitTask[] task = new org.bukkit.scheduler.BukkitTask[1];
        int periods = (int) Math.round(LEN[STORM] * 20 * f.tier.interval / 10.0); // 가상 10초를 실제 틱으로
        task[0] = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            if (!live(f, b) || n[0]++ >= periods) {
                task[0].cancel();
                st.storming = false;
                return;
            }
            World w = f.world;
            for (int i = 0; i < 70; i++) { // 낮은 층 모래 바람
                Location at = rel(f, (random.nextDouble() * 2 - 1) * HALF, 1 + random.nextDouble() * 2.6, (random.nextDouble() * 2 - 1) * HALF);
                w.spawnParticle(Particle.DUST, at, 1, 0.6, 0.1, 0.6, 0, new Particle.DustOptions(SAND, 2.2f));
            }
            for (ItemDisplay d : st.stormFx) { // 띠가 둘레를 따라 돈다
                if (d == null || !d.isValid()) continue;
                d.setTeleportDuration(10);
                d.setRotation(d.getLocation().getYaw() + 14f, 0);
            }
            if (n[0] % 4 == 0) w.playSound(f.center, Sound.ITEM_ELYTRA_FLYING, 1.5f, 0.5f);
            for (Player p : boss.inArena(f.arena)) {
                if (!inStorm(f, p.getLocation())) continue;
                p.damage(2, b);
                p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 30, 0, false, false));
                w.spawnParticle(Particle.FALLING_DUST, p.getLocation().add(0, 1, 0), 12, 0.6, 0.6, 0.6, 0, Material.SAND.createBlockData());
                bar(p, "모래폭풍에 휩쓸리고 있어요! 3단 발판 위로 올라가세요", NamedTextColor.GOLD);
            }
        }, 1, 10);
    }

    // ------------------------------------------------------------ 4. 핵 노출

    /** 폭풍이 끝나면: 사람이 가장 많이 올라가 있는(없으면 가장 가까운) 3단 발판 옆으로 내려와 가슴 핵을 드러낸다 */
    private void expose(Boss.Fight f, Mob b, List<Player> in) {
        State st = f.tk;
        for (ItemDisplay d : st.stormFx) tfx.fade(d, 20);
        st.stormFx.clear();
        int best = 0;
        double bestScore = -1;
        for (int r = 0; r < 4; r++) {
            Location top = rel(f, ROUTES[r][0] * STEP_DIST[2], 4, ROUTES[r][1] * STEP_DIST[2]);
            double score = 0;
            for (Player p : in) {
                double d = p.getLocation().distance(top);
                score += d < 5 ? 10 : 1.0 / (1 + d);
            }
            if (score > bestScore) {
                bestScore = score;
                best = r;
            }
        }
        st.route = best;
        int[] dir = ROUTES[best];
        Location to = rel(f, dir[0] * 10.4, 0.5, dir[1] * 10.4); // 반 칸 내려앉아 핵이 3단 발판 위 사람의 눈높이에 온다
        to.setYaw(yawTo(f.center, rel(f, dir[0] * 20, 0, dir[1] * 20)));
        glide(f, b, to, 24, () -> {
            if (!live(f, b)) return;
            st.exposed = true;
            BossModel m = model(f);
            if (m != null) m.exposed(true);
            later(4, () -> openCore(f, b, CORE_MULT, "가슴 핵이 드러났습니다!", "3단 발판 위에서 핵을 공격하세요 (피해 x" + (int) CORE_MULT + ")"));
        });
    }

    /** 가슴 핵을 연다: 후광, 보이지 않는 판정 슬라임(맞히면 mult 배로 본체에 넘어간다), 알림 */
    private void openCore(Boss.Fight f, Mob b, double mult, String title, String sub) {
        State st = f.tk;
        st.exposed = true;
        BossModel bm = model(f);
        if (bm != null) bm.exposed(true);
        later(4, () -> {
                if (!live(f, b) || !st.exposed || st.core != null || st.judgment != null) return;
                Location core = corePoint(f, b);
                Vector fw = forward(b.getLocation().getYaw());
                st.halo = tfx.spawn(f, core.clone().add(fw.clone().multiply(0.35)).add(0, -1.3, 0), "core_exposure_halo", b.getLocation().getYaw(), 1f);
                Slime s = core.getWorld().spawn(core.clone().add(fw.clone().multiply(0.6)).add(0, -0.8, 0), Slime.class, e -> {
                    e.setSize(3);
                    e.setAI(false);
                    e.setInvisible(true);
                    e.setSilent(true);
                    e.setPersistent(false);
                    e.setRemoveWhenFarAway(false);
                    e.setGravity(false);
                    e.setCollidable(false);
                    e.getAttribute(Attribute.MAX_HEALTH).setBaseValue(1000);
                    e.setHealth(1000);
                    e.getPersistentDataContainer().set(boss.minionKey, PersistentDataType.BYTE, (byte) 1);
                });
                st.core = s.getUniqueId();
                f.minions.add(s.getUniqueId());
                f.hitMult.put(s.getUniqueId(), mult); // Boss.onIgnisHitbox 가 배율을 곱해 본체에 넘긴다
                core.getWorld().playSound(core, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 2f, 0.6f);
                core.getWorld().spawnParticle(Particle.DUST, core, 40, 0.8, 0.8, 0.8, 0, new Particle.DustOptions(AMBER, 2f));
                for (Player p : boss.inArena(f.arena)) {
                    p.showTitle(Title.title(Component.text(title, NamedTextColor.GOLD), Component.text(sub, NamedTextColor.YELLOW)));
                }
            });
    }

    private Location corePoint(Boss.Fight f, Mob b) {
        BossModel m = model(f);
        Location c = m == null ? null : m.point("glow", CORE_PT[0], CORE_PT[1], CORE_PT[2]);
        return c != null ? c : b.getLocation().add(forward(b.getLocation().getYaw()).multiply(2)).add(0, 5.4, 0);
    }

    /** 핵을 맞혔을 때 (Boss.onIgnisHitbox 에서): 불꽃 연출 */
    void coreHit(Boss.Fight f, Entity hitbox) {
        State st = f.tk;
        if (st == null || !hitbox.getUniqueId().equals(st.core)) return;
        Location at = hitbox.getLocation().add(0, hitbox.getHeight() / 2, 0);
        ItemDisplay sp = tfx.spawn(f, at.clone().add(0, -0.5, 0), "core_hit_spark", hitbox.getLocation().getYaw() + random.nextInt(40) - 20, 1f);
        later(6, () -> tfx.remove(sp));
        at.getWorld().spawnParticle(Particle.DUST, at, 10, 0.4, 0.4, 0.4, 0, new Particle.DustOptions(AMBER, 1.6f));
    }

    private void closeCore(Boss.Fight f) {
        State st = f.tk;
        if (st == null) return;
        st.exposed = false;
        BossModel m = model(f);
        if (m != null) m.exposed(false);
        if (st.halo != null) tfx.fade(st.halo, 6);
        st.halo = null;
        if (st.core != null) {
            Entity e = Bukkit.getEntity(st.core);
            f.hitMult.remove(st.core);
            f.minions.remove(st.core);
            if (e != null) e.remove();
            st.core = null;
        }
    }

    // ------------------------------------------------------------ 5. 정리

    private void reset(Boss.Fight f, Mob b, List<Player> in) {
        State st = f.tk;
        Location core = corePoint(f, b);
        closeCore(f);
        ItemDisplay dust = tfx.spawn(f, core.clone().add(0, -1.5, 0), "core_reseal_dust", b.getLocation().getYaw(), 1f);
        later(20, () -> tfx.fade(dust, 10));
        boss.announce(f, "핵이 다시 닫히고 발판이 가라앉습니다", NamedTextColor.GRAY);
        Location home = rel(f, 0, 1, 0);
        home.setYaw(b.getLocation().getYaw());
        glide(f, b, home, 24, null);
        later(30, () -> {
            if (boss.active(f) && !f.ended) lower(f, false);
        });
    }

    /** 몸을 ticks 동안 미끄러지듯 옮긴다 (모델이 몸을 따라온다) */
    private void glide(Boss.Fight f, Mob b, Location to, int ticks, Runnable done) {
        State st = f.tk;
        st.moving = true;
        Location from = b.getLocation().clone();
        final int[] n = {0};
        final org.bukkit.scheduler.BukkitTask[] task = new org.bukkit.scheduler.BukkitTask[1];
        task[0] = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            if (!live(f, b)) {
                task[0].cancel();
                st.moving = false;
                return;
            }
            n[0]++;
            double t = Math.min(1, (double) n[0] / ticks);
            double e = t * t * (3 - 2 * t);
            Location p = from.clone().multiply(1 - e).add(to.clone().multiply(e));
            p.setYaw(to.getYaw());
            p.setPitch(0);
            b.teleport(p);
            if (n[0] % 4 == 0) p.getWorld().spawnParticle(Particle.FALLING_DUST, p.clone().add(0, 0.5, 0), 12, 1.2, 0.3, 1.2, 0, Material.SAND.createBlockData());
            if (t >= 1) {
                task[0].cancel();
                st.moving = false;
                if (done != null) done.run();
            }
        }, 1, 1);
    }



    // ------------------------------------------------------------ 예고 표시 (잘 보이게: 두꺼운 테두리 + 반투명 채움 + 터지기 직전 깜빡임)

    /** 위험은 붉은색, 안전은 초록·하양 계열로 통일 */
    private static final Color DANGER = Color.fromRGB(235, 40, 20), DANGER_FILL = Color.fromRGB(255, 110, 50),
            SAFE = Color.fromRGB(110, 255, 140), FLASH = Color.fromRGB(255, 250, 230);

    /** 원형 예고: 두 겹 테두리(반지름 r 과 r-0.35)와 안쪽을 성기게 채운 점이 0.2초마다 그려지고, 마지막 0.5초는 흰빛·빨강으로 깜빡이며 째깍 소리가 난다.
     *  표시 반지름 = 실제 판정 반지름. c 는 서 있는 면 높이 (ground) */
    void zone(Boss.Fight f, Location c, double r, int ticks, boolean danger) {
        final int[] t = {0};
        final org.bukkit.scheduler.BukkitTask[] task = new org.bukkit.scheduler.BukkitTask[1];
        task[0] = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            if (!boss.active(f) || f.ended || t[0] >= ticks) {
                task[0].cancel();
                return;
            }
            boolean flash = ticks - t[0] <= 10;
            if (danger && ticks - t[0] <= 10 && ticks - t[0] > 6) f.world.playSound(c, Sound.BLOCK_NOTE_BLOCK_HAT, 1.2f, 1.6f); // 터지기 0.5초 전
            Color edge = !danger ? SAFE : flash && (t[0] / 4) % 2 == 0 ? FLASH : DANGER;
            Color fill = !danger ? Color.fromRGB(200, 255, 210) : flash ? DANGER : DANGER_FILL;
            int n = (int) Math.max(28, r * 11);
            for (int k = 0; k < n; k++) {
                double a = k * 2 * Math.PI / n;
                for (double rr : new double[]{r, r - 0.35}) {
                    if (rr <= 0.2) continue;
                    f.world.spawnParticle(Particle.DUST, c.clone().add(Math.cos(a) * rr, 0.15, Math.sin(a) * rr), 1, 0, 0, 0, 0, new Particle.DustOptions(edge, flash ? 2.0f : 1.6f));
                }
            }
            int fillN = (int) Math.min(160, r * r * (flash ? 2.2 : 1.2));
            for (int k = 0; k < fillN; k++) {
                double a = random.nextDouble() * Math.PI * 2, rr = Math.sqrt(random.nextDouble()) * (r - 0.4);
                f.world.spawnParticle(Particle.DUST, c.clone().add(Math.cos(a) * rr, 0.12, Math.sin(a) * rr), 1, 0, 0, 0, 0, new Particle.DustOptions(fill, 1.0f));
            }
            t[0] += 4;
        }, 0, 4);
    }

    /** 부채꼴 예고 (모래 쓸기): 테두리(호와 양쪽 변)와 안쪽 채움, 마지막 0.5초 깜빡임. half 는 반각(도), r 은 판정 반지름 */
    private void sector(Boss.Fight f, Location c, float yaw, double half, double r, int ticks) {
        final int[] t = {0};
        final org.bukkit.scheduler.BukkitTask[] task = new org.bukkit.scheduler.BukkitTask[1];
        task[0] = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            if (!boss.active(f) || f.ended || t[0] >= ticks) {
                task[0].cancel();
                return;
            }
            boolean flash = ticks - t[0] <= 10;
            if (ticks - t[0] <= 10 && ticks - t[0] > 6) f.world.playSound(c, Sound.BLOCK_NOTE_BLOCK_HAT, 1.2f, 1.6f);
            Color edge = flash && (t[0] / 4) % 2 == 0 ? FLASH : DANGER;
            int arc = (int) (r * half / 12);
            for (int k = 0; k <= arc; k++) {
                double ang = yaw - half + 2 * half * k / arc;
                for (double rr : new double[]{r, r - 0.4}) {
                    f.world.spawnParticle(Particle.DUST, c.clone().add(forward((float) ang).multiply(rr)).add(0, 0.15, 0), 1, 0, 0, 0, 0, new Particle.DustOptions(edge, 1.8f));
                }
            }
            for (double d = 1; d <= r; d += 0.6) {
                for (double e : new double[]{-half, half}) {
                    f.world.spawnParticle(Particle.DUST, c.clone().add(forward((float) (yaw + e)).multiply(d)).add(0, 0.15, 0), 1, 0, 0, 0, 0, new Particle.DustOptions(edge, 1.8f));
                }
            }
            int fillN = (int) Math.min(220, r * r * half / 90 * (flash ? 2.0 : 1.1));
            for (int k = 0; k < fillN; k++) {
                double ang = yaw - half + 2 * half * random.nextDouble(), rr = Math.sqrt(random.nextDouble()) * (r - 0.5);
                f.world.spawnParticle(Particle.DUST, c.clone().add(forward((float) ang).multiply(rr)).add(0, 0.12, 0), 1, 0, 0, 0, 0,
                        new Particle.DustOptions(flash ? DANGER : DANGER_FILL, 1.0f));
            }
            t[0] += 4;
        }, 0, 4);
    }

    /** 보스 쪽 기술 신호 (약 1초): 오른손이 호박빛으로 빛나고 모래가 보스 둘레에서 모여든다 */
    private void tell(Boss.Fight f, Mob b, Sound sound) {
        f.world.playSound(b.getLocation(), sound, 2f, 0.6f);
        for (int k = 0; k < 5; k++) {
            later(k * 4L, () -> {
                if (!live(f, b)) return;
                Location h = hand(f, b);
                f.world.spawnParticle(Particle.DUST, h, 18, 0.6, 0.6, 0.6, 0, new Particle.DustOptions(AMBER, 2.2f));
                f.world.spawnParticle(Particle.END_ROD, h, 3, 0.4, 0.4, 0.4, 0.02);
                Location base = b.getLocation();
                for (int i = 0; i < 16; i++) {
                    double a = random.nextDouble() * Math.PI * 2, rr = 4 + random.nextDouble() * 3;
                    Location from = base.clone().add(Math.cos(a) * rr, 0.3 + random.nextDouble() * 3, Math.sin(a) * rr);
                    Vector v = base.clone().add(0, 3, 0).toVector().subtract(from.toVector()).multiply(0.12);
                    f.world.spawnParticle(Particle.FALLING_DUST, from, 0, v.getX(), v.getY(), v.getZ(), 1, Material.SAND.createBlockData());
                }
            });
        }
    }

    /** 화면 알림: 액션바에 기술 이름과 피하는 법 (큰 기술은 타이틀도) */
    private void alert(Boss.Fight f, String name, String how, boolean big) {
        for (Player p : boss.inArena(f.arena)) {
            p.sendActionBar(Component.text("▶ " + name + " — ", NamedTextColor.GOLD).append(Component.text(how, NamedTextColor.YELLOW)));
            if (big) p.showTitle(Title.title(Component.text(name, NamedTextColor.GOLD), Component.text(how, NamedTextColor.YELLOW),
                    Title.Times.times(java.time.Duration.ofMillis(150), java.time.Duration.ofMillis(1600), java.time.Duration.ofMillis(300))));
        }
    }

    // ------------------------------------------------------------ 페이즈와 패턴 선택

    /** 예고 시간(틱): 보통 1 · 어려움 0.85 · 지옥 0.7배 (최소 1초) */
    private static int warn(Boss.Fight f, int ticks) {
        double m = f.tier.id >= 3 ? 0.7 : f.tier.id == 2 ? 0.85 : 1.0;
        return Math.max(20, (int) Math.round(ticks * m));
    }

    /** 투척 단계에서 다음 공격 하나를 고른다: 페이즈별 목록에서 직전 것을 빼고 무작위 (투척은 두 배로 자주) */
    private void pick(Boss.Fight f, Mob b, List<Player> in, double hp, int left) {
        State st = f.tk;
        if (st.collapsePending && left >= 8) { // 대붕괴는 6초쯤 걸려서 투척 단계가 넉넉히 남았을 때만 (아니면 다음 바퀴로)
            st.collapsePending = false;
            st.last = "collapse";
            st.nextPick = f.vsec + 9;
            collapse(f, b, in);
            return;
        }
        List<String> pool = new ArrayList<>(List.of("throw", "throw", "ceil"));
        if (st.phase >= 2) pool.addAll(List.of("sweep", "quake", "pit", "cover"));
        if (st.phase >= 3) {
            pool.addAll(List.of("beam", "prison"));
            if (st.sandlings.stream().noneMatch(id -> Bukkit.getEntity(id) instanceof Mob m && !m.isDead())) pool.add("sandlings");
            if (st.prisons.size() > 0) pool.remove("prison");
            if (left < 11) pool.remove("beam"); // 광선이 발판·폭풍 단계와 겹치지 않게
        }
        pool.removeIf(id -> id.equals(st.last));
        String id = pool.get(random.nextInt(pool.size()));
        st.last = id;
        int gap = st.phase >= 3 || f.enraged ? 3 : 4;
        st.nextPick = f.vsec + gap + (id.equals("beam") ? 6 : id.equals("quake") || id.equals("cover") ? 1 : 0);
        run(f, b, in, id, hp);
    }

    private boolean run(Boss.Fight f, Mob b, List<Player> in, String id, double hp) {
        int busy = switch (id) { // 대략 끝나는 시간(틱): 예고 + 판정
            case "throw", "ceil" -> 50;
            case "sweep" -> warn(f, 30) + 10;
            case "quake" -> warn(f, 30) + (f.tier.id >= 2 ? 3 : 2) * 16 + 26;
            case "pit" -> warn(f, 30) + 60; // 구덩이는 5초 남지만 다른 패턴과는 1초 뒤부터 섞인다
            case "cover" -> warn(f, 50) + 20;
            case "beam" -> warn(f, 40) + (f.tier.id >= 3 ? 120 : 150);
            case "prison" -> warn(f, 40);
            case "collapse" -> warn(f, 60) + 13 * 5 + 20;
            default -> 20;
        };
        f.tk.busyUntil = f.world.getFullTime() + busy;
        switch (id) {
            case "throw" -> throwBoulders(f, b, in, (hp <= 0.5 ? 2 : 1) + (f.tier.id >= 3 ? 1 : 0));
            case "ceil" -> ceiling(f, b, in, hp <= 0.5 ? 2 : 1);
            case "sweep" -> sweep(f, b, in);
            case "quake" -> quake(f, b);
            case "pit" -> quicksand(f, b, in);
            case "cover" -> coverThrow(f, b, in);
            case "beam" -> sunBeam(f, b);
            case "prison" -> prison(f, b, in);
            case "sandlings" -> sandlings(f, b);
            case "collapse" -> collapse(f, b, in);
            case "river" -> sandRiver(f, b);
            default -> {
                return false;
            }
        }
        return true;
    }

    /** 페이즈를 올린다 (체력 구간과 관리자 명령 tphase2/tphase3 이 같이 쓴다) */
    private void toPhase(Boss.Fight f, Mob b, int ph) {
        State st = f.tk;
        if (ph <= st.phase) return;
        st.phase = ph;
        phaseEnter(f, b, ph);
        st.nextPick = Math.max(st.nextPick, f.vsec + 3);
        if (ph >= 3 && st.mirrorCycle < 0) st.mirrorCycle = st.cycles; // 이번 바퀴의 투척 단계가 끝나면 태양 심판
    }

    /** 페이즈 진입 연출 */
    private void phaseEnter(Boss.Fight f, Mob b, int ph) {
        BossModel m = model(f);
        if (m != null) m.cast(40);
        World w = f.world;
        w.playSound(f.center, Sound.ENTITY_WARDEN_ROAR, 3f, 0.6f);
        w.playSound(f.center, Sound.BLOCK_DRIPSTONE_BLOCK_BREAK, 3f, 0.5f);
        for (int i = 0; i < 6; i++) { // 천장에서 먼지가 쏟아진다
            later(i * 6L, () -> {
                if (!live(f, b)) return;
                for (int k = 0; k < 40; k++) {
                    w.spawnParticle(Particle.FALLING_DUST, rel(f, (random.nextDouble() * 2 - 1) * HALF, CEIL_Y - 1, (random.nextDouble() * 2 - 1) * HALF),
                            6, 1.5, 0.2, 1.5, 0, Material.SANDSTONE.createBlockData());
                }
            });
        }
        String title = ph == 2 ? "테라크가 분노합니다!" : "태양 신전이 깨어납니다!";
        String sub = ph == 2 ? "모래 쓸기 · 지진 파동 · 유사 구덩이 · 엄폐 투석" : "태양 광선 · 바위 감옥 · 모래 하수인 · 모래 강";
        for (Player p : boss.inArena(f.arena)) p.showTitle(net.kyori.adventure.title.Title.title(
                Component.text(title, ph == 2 ? NamedTextColor.GOLD : NamedTextColor.YELLOW), Component.text(sub, NamedTextColor.GRAY)));
        if (ph == 2) { // 북쪽 태양문 양옆 수호상의 눈이 켜진다
            for (int sx : new int[]{-15, 15}) {
                Location face = wallFace(f, sx, 9);
                ItemDisplay eyes = tfx.spawn(f, face.clone().add(0, -0.3, 0), "statue_eyes", 0f, 0.2f);
                tfx.scale(eyes, 1.2f, 20);
                w.spawnParticle(Particle.DUST, face, 20, 0.6, 0.3, 0.2, 0, new Particle.DustOptions(AMBER, 1.6f));
            }
        } else { // 태양 봉인문이 빛나고 바닥의 태양 모자이크가 켜진다
            ItemDisplay seal = tfx.spawn(f, wallFace(f, 0, 2), "seal_sun", 0f, 0.3f);
            tfx.scale(seal, 3f, 30);
            lightMosaic(f);
            w.playSound(f.center, Sound.BLOCK_BEACON_ACTIVATE, 3f, 0.6f);
        }
    }

    /** 북쪽 벽(태양문 쪽) 안쪽 면 바로 앞: x 는 가운데에서 옆으로, up 은 바닥 위 높이 */
    private Location wallFace(Boss.Fight f, double x, double up) {
        Location l = rel(f, x, up, -44);
        for (int i = 0; i < 18; i++) {
            if (l.getBlock().getType().isSolid()) return l.add(0, 0, 1.05);
            l.add(0, 0, -1);
        }
        return rel(f, x, up, -47);
    }

    private void lightMosaic(Boss.Fight f) {
        State st = f.tk;
        int bx = f.center.getBlockX(), by = f.center.getBlockY(), bz = f.center.getBlockZ();
        for (int x = -18; x <= 18; x++) {
            for (int z = -18; z <= 18; z++) {
                if (x * x + z * z > 18 * 18) continue;
                Block blk = f.world.getBlockAt(bx + x, by, bz + z);
                if (blk.getType() != Material.YELLOW_TERRACOTTA) continue;
                blk.setType(Material.SHROOMLIGHT, false);
                st.lit.add(new int[]{blk.getX(), blk.getY(), blk.getZ()});
            }
        }
    }

    /** 켠 모자이크를 되돌린다. all 이면 기록이 없어도 가운데 태양 자리의 발광 블록을 모두 되돌린다 (서버가 갑자기 꺼진 뒤) */
    private void unlightMosaic(Boss.Fight f, boolean all) {
        State st = f.tk;
        for (int[] c : st.lit) {
            Block blk = f.world.getBlockAt(c[0], c[1], c[2]);
            if (blk.getType() == Material.SHROOMLIGHT) blk.setType(Material.YELLOW_TERRACOTTA, false);
        }
        st.lit.clear();
        if (!all) return;
        int bx = f.center.getBlockX(), by = f.center.getBlockY(), bz = f.center.getBlockZ();
        for (int x = -18; x <= 18; x++) {
            for (int z = -18; z <= 18; z++) {
                if (x * x + z * z > 18 * 18) continue;
                Block blk = f.world.getBlockAt(bx + x, by, bz + z);
                if (blk.getType() == Material.SHROOMLIGHT) blk.setType(Material.YELLOW_TERRACOTTA, false);
            }
        }
    }

    /** 보스 가슴에서 이 사람 가슴까지 블록에 막혀 있나 (엄폐 판정) */
    private boolean blocked(Location from, Player p) {
        Location to = p.getLocation().add(0, 1.0, 0);
        Vector d = to.toVector().subtract(from.toVector());
        double len = d.length();
        if (len < 0.5) return false;
        var hit = from.getWorld().rayTraceBlocks(from, d.normalize(), len, org.bukkit.FluidCollisionMode.NEVER, true);
        return hit != null && hit.getHitBlock() != null;
    }

    /** 바닥에 서 있나 (점프 중이거나 발판·엄폐 위면 false) */
    private static boolean onFloor(Boss.Fight f, Player p, double maxUp) {
        double up = p.getLocation().getY() - f.center.getY();
        return up > 0.5 && up < maxUp;
    }

    // ------------------------------------------------------------ 2페이즈

    /** 모래 쓸기: 한 사람 쪽 120° 부채꼴(반지름 16)을 바닥 표시 뒤 휩쓴다. 1단 이상 발판 위나 엄폐 기둥 뒤면 안전 */
    private void sweep(Boss.Fight f, Mob b, List<Player> in) {
        Player t = in.get(random.nextInt(in.size()));
        Location c = b.getLocation().clone();
        float yaw = yawTo(c, t.getLocation());
        b.setRotation(yaw, 0);
        int w = warn(f, 30);
        BossModel m = model(f);
        if (m != null) m.sweep(w + 10);
        tell(f, b, Sound.ENTITY_RAVAGER_ROAR);
        alert(f, "모래 쓸기", "붉은 부채꼴 밖 · 1단 이상 발판 위 · 기둥 뒤", false);
        List<ItemDisplay> marks = new ArrayList<>();
        for (int a = -40; a <= 40; a += 40) {
            Vector d = forward(yaw + a);
            ItemDisplay mk = tfx.spawn(f, c.clone().add(d.multiply(8)).add(0, 0.04, 0), "sweep_mark", yaw + a, 0.3f);
            tfx.scale(mk, 1f, 10);
            marks.add(mk);
        }
        sector(f, ground(f, c.clone().add(0, 0.5, 0)), yaw, 60, 16.5, w); // 판정과 같은 반각 60°, 반지름 16.5
        later(w, () -> {
            for (ItemDisplay mk : marks) tfx.fade(mk, 4);
            if (!live(f, b)) return;
            f.world.playSound(c, Sound.ENTITY_RAVAGER_ATTACK, 2f, 0.5f);
            for (int a = -40; a <= 40; a += 40) {
                ItemDisplay dust = tfx.spawn(f, c.clone().add(forward(yaw + a).multiply(8)), "sweep_dust", yaw + a, 0.6f);
                tfx.scale(dust, 1f, 4);
                later(12, () -> tfx.fade(dust, 8));
            }
            Location chest = c.clone().add(0, 2, 0);
            for (Player p : boss.inArena(f.arena)) {
                Location l = p.getLocation();
                double dx = l.getX() - c.getX(), dz = l.getZ() - c.getZ();
                double dist = Math.sqrt(dx * dx + dz * dz);
                if (dist > 16.5 || dist < 0.5) continue;
                double diff = Math.abs(((yawTo(c, l) - yaw) % 360 + 540) % 360 - 180);
                if (diff > 60 || !onFloor(f, p, 1.8) || blocked(chest, p)) continue;
                p.damage(9, b);
                p.setVelocity(new Vector(dx / dist * 1.2, 0.45, dz / dist * 1.2));
            }
        });
    }

    /** 지진 파동: 두 주먹으로 내려찍으면 바닥을 따라 고리 파동이 퍼진다 (보통 2겹, 어려움·지옥 3겹). 점프로 넘거나 발판 위로 */
    private void quake(Boss.Fight f, Mob b) {
        Location c = b.getLocation().clone();
        c.setY(f.center.getY() + 1);
        int w = warn(f, 30);
        BossModel m = model(f);
        if (m != null) m.smash(w * 2);
        tell(f, b, Sound.ENTITY_WARDEN_ATTACK_IMPACT);
        alert(f, "지진 파동", "고리 파동이 오면 점프 · 발판 위로", false);
        ItemDisplay mk = tfx.spawn(f, c.clone().add(0, 0.04, 0), "quake_mark", 0f, 0.3f);
        tfx.scale(mk, 1f, w);
        zone(f, ground(f, c.clone().add(0, 0.5, 0)), 6, w, true);
        int waves = f.tier.id >= 2 ? 3 : 2;
        for (int i = 0; i < waves; i++) {
            final long at = w + i * 16L;
            later(at, () -> {
                if (at == w) tfx.fade(mk, 6);
                if (!live(f, b)) return;
                f.world.playSound(c, Sound.ENTITY_GENERIC_EXPLODE, 2f, 0.5f);
                ItemDisplay wave = tfx.spawn(f, c.clone().add(0, 0.05, 0), "quake_wave", random.nextInt(360), 0.4f);
                tfx.scale(wave, 5.8f, 24);
                later(26, () -> tfx.fade(wave, 6));
                java.util.Set<UUID> hit = new java.util.HashSet<>();
                for (int k = 1; k <= 12; k++) { // 24틱 동안 반지름 3 → 34
                    final double r = 3 + 31.0 * k / 12;
                    later(k * 2L, () -> {
                        if (!live(f, b)) return;
                        int pts = (int) Math.max(36, r * 7);
                        for (int n = 0; n < pts; n++) { // 판정 띠(반지름 r-1.4 ~ r+0.8)의 앞뒤 가장자리를 붉게, 가운데는 모래
                            double ang = n * 2 * Math.PI / pts;
                            for (double e : new double[]{r - 1.4, r + 0.8}) {
                                f.world.spawnParticle(Particle.DUST, c.clone().add(Math.cos(ang) * e, 0.25, Math.sin(ang) * e), 1, 0, 0, 0, 0, new Particle.DustOptions(DANGER, 1.8f));
                            }
                            if (n % 2 == 0) f.world.spawnParticle(Particle.BLOCK, c.clone().add(Math.cos(ang) * (r - 0.3), 0.4, Math.sin(ang) * (r - 0.3)), 1, 0.2, 0.1, 0.2, 0,
                                    Material.SANDSTONE.createBlockData());
                        }
                        for (Player p : boss.inArena(f.arena)) {
                            Location l = p.getLocation();
                            double d = Math.hypot(l.getX() - c.getX(), l.getZ() - c.getZ());
                            if (d < r - 1.4 || d > r + 0.8 || !onFloor(f, p, 1.3) || !hit.add(p.getUniqueId())) continue;
                            p.damage(7, b);
                            p.setVelocity(p.getVelocity().add(new Vector(0, 0.5, 0)));
                        }
                    });
                }
            });
        }
    }

    /** 유사 구덩이: 사람 근처 바닥 몇 곳이 모래 늪이 된다. 안에 있으면 보스 쪽으로 끌려가고 느려지며 조금씩 다친다 */
    private void quicksand(Boss.Fight f, Mob b, List<Player> in) {
        State st = f.tk;
        if (in.isEmpty()) return;
        int count = 2 + f.tier.id;
        int w = warn(f, 30);
        alert(f, "유사 구덩이", "붉은 원(모래 늪) 밖으로", false);
        for (int i = 0; i < count; i++) {
            Player t = in.get(i % in.size());
            Location s = t.getLocation().clone().add((random.nextDouble() - 0.5) * 7, 0, (random.nextDouble() - 0.5) * 7);
            s.setY(f.center.getY() + 1);
            if (Math.abs(s.getX() - f.center.getX()) > HALF - 3 || Math.abs(s.getZ() - f.center.getZ()) > HALF - 3) continue;
            zone(f, s, 3.0, w, true);
            ItemDisplay swirl = tfx.spawn(f, s.clone().add(0, 0.03, 0), "quicksand_pit", random.nextInt(360), 0.1f);
            tfx.scale(swirl, 2.2f, w); // 지름 44픽셀 x 2.2 = 반지름 약 3칸
            later(w, () -> {
                if (!live(f, b)) {
                    tfx.remove(swirl);
                    return;
                }
                st.pits.add(s);
                st.pitUntil.add(f.world.getFullTime() + 100);
                f.world.playSound(s, Sound.BLOCK_SAND_BREAK, 2f, 0.5f);
                final int[] n = {0};
                final org.bukkit.scheduler.BukkitTask[] task = new org.bukkit.scheduler.BukkitTask[1];
                task[0] = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
                    if (!live(f, b) || n[0]++ >= 20) {
                        task[0].cancel();
                        tfx.fade(swirl, 10);
                        int idx = st.pits.indexOf(s);
                        if (idx >= 0) {
                            st.pits.remove(idx);
                            st.pitUntil.remove(idx);
                        }
                        return;
                    }
                    if (swirl != null && swirl.isValid()) swirl.setRotation(swirl.getLocation().getYaw() + 25f, 0);
                    f.world.spawnParticle(Particle.FALLING_DUST, s.clone().add(0, 0.6, 0), 14, 1.6, 0.1, 1.6, 0, Material.SAND.createBlockData());
                    for (Player p : boss.inArena(f.arena)) {
                        Location l = p.getLocation();
                        if (!near(l, s, 3.0) || !onFloor(f, p, 1.6)) continue;
                        Vector pull = b.getLocation().toVector().subtract(l.toVector()).setY(0);
                        if (pull.lengthSquared() > 0.01) p.setVelocity(p.getVelocity().add(pull.normalize().multiply(0.13)));
                        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 12, 2, false, false));
                        if (n[0] % 4 == 0) p.damage(1.5, b);
                        bar(p, "모래 늪에 빠졌어요! 바깥으로 빠져나가세요", NamedTextColor.YELLOW);
                    }
                }, 1, 5);
            });
        }
    }

    /** 엄폐 투석: 모두에게 동시에 큰 바위를 던진다. 던지는 순간 보스 손과 사람 사이가 블록(엄폐 기둥·발판)에 막혀 있으면 바위가 거기서 부서진다 */
    private void coverThrow(Boss.Fight f, Mob b, List<Player> in) {
        int w = warn(f, 50);
        BossModel m = model(f);
        if (m != null) m.boulder(true);
        tell(f, b, Sound.BLOCK_GRINDSTONE_USE);
        alert(f, "엄폐 투석", "모두를 노립니다 — 엄폐 기둥 뒤로 숨으세요", true);
        ItemDisplay orbit = tfx.spawn(f, hand(f, b).add(0, -1.2, 0), "gather_orbit", random.nextInt(360), 0.3f);
        tfx.scale(orbit, 1.6f, w);
        for (int step = 0; step * 10 < w; step++) {
            later(step * 10L, () -> {
                if (!live(f, b)) return;
                Location h = hand(f, b);
                h.getWorld().spawnParticle(Particle.BLOCK, h, 20, 1.5, 1.5, 1.5, 0, Material.SANDSTONE.createBlockData());
                h.getWorld().playSound(h, Sound.BLOCK_GRINDSTONE_USE, 1f, 0.5f);
            });
        }
        later(w - 8L, () -> {
            BossModel mm = model(f);
            if (mm != null && live(f, b)) mm.windup(8);
        });
        later(w, () -> {
            tfx.fade(orbit, 4);
            if (!live(f, b)) return;
            BossModel mm = model(f);
            if (mm != null) mm.boulder(false);
            Location from = hand(f, b);
            f.world.playSound(from, Sound.ENTITY_IRON_GOLEM_ATTACK, 2f, 0.4f);
            int i = 0;
            for (Player p : boss.inArena(f.arena)) {
                Location to = p.getLocation().add(0, 1.0, 0);
                Vector d = to.toVector().subtract(from.toVector());
                var hit = d.lengthSquared() < 0.25 ? null : from.getWorld().rayTraceBlocks(from, d.clone().normalize(), d.length(), org.bukkit.FluidCollisionMode.NEVER, true);
                if (hit != null && hit.getHitBlock() != null) { // 엄폐에 막혔다
                    fly(f, b, from, hit.getHitPosition().toLocation(f.world).add(0, -1, 0), null, i++, 0, false);
                } else {
                    fly(f, b, from, ground(f, p.getLocation().add(0, 0.5, 0)), null, i++, 12, false);
                }
            }
            later(30, () -> {
                BossModel m2 = model(f);
                if (m2 != null && live(f, b)) m2.boulder(true);
            });
        });
    }

    // ------------------------------------------------------------ 3페이즈

    /** 태양 광선: 북쪽 태양문 아래에서 굵은 빛줄기가 바닥을 천천히 가로질러 쓴다 (-50°→+50°). 엄폐 기둥이나 발판 뒤(문에서 보이지 않는 곳)는 안전 */
    private void sunBeam(Boss.Fight f, Mob b) {
        Location o = wallFace(f, 0, 3.5);
        boolean ltr = random.nextBoolean();
        int w = warn(f, 40), sweep = f.tier.id >= 3 ? 120 : 150;
        tell(f, b, Sound.BLOCK_BEACON_POWER_SELECT);
        alert(f, "태양 광선", "빛줄기가 바닥을 쓸고 갑니다 — 기둥이나 발판 뒤로", true);
        ItemDisplay seal = tfx.spawn(f, wallFace(f, 0, 2), "seal_sun", 0f, 0.5f);
        tfx.scale(seal, 2.4f, w);
        f.world.playSound(o, Sound.BLOCK_BEACON_POWER_SELECT, 3f, 0.6f);
        ItemDisplay beam = tfx.spawn(f, o, "sun_beam", 0f, 0.05f);
        final int[] n = {0};
        final org.bukkit.scheduler.BukkitTask[] task = new org.bukkit.scheduler.BukkitTask[1];
        task[0] = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            if (!live(f, b) || n[0] > w + sweep) {
                task[0].cancel();
                tfx.fade(seal, 10);
                tfx.fade(beam, 6);
                return;
            }
            int t = n[0];
            n[0] += 2;
            double prog = t < w ? 0 : (double) (t - w) / sweep;
            double ang = (ltr ? -50 + 100 * prog : 50 - 100 * prog);
            Vector dir = new Vector(-Math.sin(Math.toRadians(ang)), 0, Math.cos(Math.toRadians(ang))); // 0° = 남쪽(전투장 쪽)
            Location far = o.clone().add(dir.clone().multiply(95));
            far.setY(f.center.getY() + 1);
            Vector seg = far.toVector().subtract(o.toVector());
            double len = seg.length();
            var hit = f.world.rayTraceBlocks(o, seg.clone().normalize(), len, org.bukkit.FluidCollisionMode.NEVER, true);
            double reach = hit == null ? len : hit.getHitPosition().distance(o.toVector());
            boolean on = t >= w;
            if (beam != null && beam.isValid()) { // 빛줄기 모델: 문과 닿은 곳 사이 한가운데에 놓고 길이만큼 늘인다 (예고 중에는 가늘게)
                Location mid = o.clone().add(seg.clone().multiply(reach / len / 2)).add(0, -0.25 * (on ? 8 : 0.8), 0);
                mid.setYaw(yawTo(o, far));
                beam.setTeleportDuration(2);
                beam.teleport(mid);
                tfx.stretch(beam, on ? 8f : 0.8f, on ? 8f : 0.8f, (float) reach, 2); // 빛 모델 폭 6픽셀 x 8 = 3칸 (판정 반지름 1.6)
            }
            for (double d = 1; d < reach; d += 1.5) { // 빛줄기 (예고 중에는 가는 선)
                Location pt = o.clone().add(seg.clone().multiply(d / len));
                f.world.spawnParticle(Particle.DUST, pt, on ? 3 : 1, on ? 0.4 : 0, on ? 0.4 : 0, on ? 0.4 : 0, 0,
                        new Particle.DustOptions(on ? AMBER : Color.fromRGB(255, 240, 180), on ? 2.4f : 1.0f));
                if (on && random.nextInt(6) == 0) f.world.spawnParticle(Particle.END_ROD, pt, 1, 0.2, 0.2, 0.2, 0.01);
            }
            if (!on || t % 4 != 0) return;
            for (Player p : boss.inArena(f.arena)) {
                Vector pv = p.getLocation().add(0, 1, 0).toVector().subtract(o.toVector());
                double along = pv.dot(seg) / len;
                if (along < 0 || along > reach) continue;
                Vector closest = seg.clone().multiply(along / len);
                if (pv.clone().subtract(closest).setY(0).length() > 1.6 || blocked(o, p)) continue;
                p.damage(3, b);
                bar(p, "태양 광선에 타고 있어요! 기둥이나 발판 뒤로", NamedTextColor.GOLD);
            }
        }, 1, 2);
    }

    /** 모래 강: 3페이즈 발판 단계에서 네 갈래 길 중 두 곳에 모래가 흘러 그 길의 발판 위 사람을 바깥으로 밀어낸다. 핵이 드러날 때 멈춘다 */
    private void sandRiver(Boss.Fight f, Mob b) {
        State st = f.tk;
        if (!live(f, b) || !st.river.isEmpty() || st.placed.isEmpty()) return; // 발판이 솟아 있을 때만
        List<Integer> routes = new ArrayList<>(List.of(0, 1, 2, 3));
        java.util.Collections.shuffle(routes, random);
        st.river.addAll(routes.subList(0, 2));
        boss.announce(f, "모래 강이 두 갈래 길을 휩씁니다! 모래가 흐르지 않는 길의 발판으로", NamedTextColor.GOLD);
        for (int r : st.river) {
            for (int k = 0; k < 3; k++) {
                Location top = rel(f, ROUTES[r][0] * STEP_DIST[k], STEP_TOP[k] + 1.02, ROUTES[r][1] * STEP_DIST[k]);
                float yaw = (float) Math.toDegrees(Math.atan2(-ROUTES[r][0], ROUTES[r][1])); // +Z 가 바깥쪽
                ItemDisplay ch = tfx.spawn(f, top, "sand_channel", yaw, 0.3f);
                tfx.scale(ch, 0.9f, 20);
                st.riverFx.add(ch);
            }
        }
        final org.bukkit.scheduler.BukkitTask[] task = new org.bukkit.scheduler.BukkitTask[1];
        task[0] = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            if (!live(f, b) || st.river.isEmpty()) {
                task[0].cancel();
                return;
            }
            for (int r : st.river) {
                for (int k = 0; k < 3; k += 1) {
                    f.world.spawnParticle(Particle.FALLING_DUST, rel(f, ROUTES[r][0] * STEP_DIST[k], STEP_TOP[k] + 1.4, ROUTES[r][1] * STEP_DIST[k]),
                            10, 2.5, 0.2, 2.5, 0, Material.SAND.createBlockData());
                }
            }
            for (Player p : boss.inArena(f.arena)) {
                Location l = p.getLocation();
                double dx = l.getX() - f.center.getX(), dz = l.getZ() - f.center.getZ();
                for (int r : st.river) {
                    double along = dx * ROUTES[r][0] + dz * ROUTES[r][1];
                    double perp = Math.abs(dx * ROUTES[r][1] - dz * ROUTES[r][0]);
                    if (along < 13 || along > 37 || perp > 3.6 || l.getY() - f.center.getY() < 1.5) continue;
                    p.setVelocity(new Vector(ROUTES[r][0] * 0.45, 0.12, ROUTES[r][1] * 0.45));
                    p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 15, 1, false, false));
                    bar(p, "모래 강에 떠밀려요! 다른 길의 발판으로", NamedTextColor.GOLD);
                }
            }
        }, 1, 10);
    }

    private void stopRiver(Boss.Fight f) {
        State st = f.tk;
        st.river.clear();
        for (ItemDisplay d : st.riverFx) tfx.fade(d, 10);
        st.riverFx.clear();
    }

    /** 바위 감옥: 한 사람 발밑에 2초 예고 → 그 자리에 남아 있으면 돌 껍데기(진짜 블록)에 갇힌다. 혼자면 2.5초, 파티면 5초 (지옥 +1초).
     *  다른 사람이 껍데기 블록을 좌클릭할 때마다 0.5초씩 빨리 풀린다 */
    private void prison(Boss.Fight f, Mob b, List<Player> in) {
        State st = f.tk;
        List<Player> pool = new ArrayList<>(in);
        pool.removeIf(p -> st.prisons.containsKey(p.getUniqueId()));
        if (pool.isEmpty()) return;
        Player t = pool.get(random.nextInt(pool.size()));
        Location spot = t.getLocation().getBlock().getLocation().add(0.5, 0, 0.5);
        int w = warn(f, 40);
        zone(f, spot, 1.6, w, true);
        bar(t, "▶ 바위 감옥 — 발밑의 붉은 원에서 벗어나세요", NamedTextColor.RED);
        f.world.playSound(spot, Sound.BLOCK_STONE_PLACE, 1.5f, 0.5f);
        later(w, () -> {
            if (!live(f, b) || !t.isOnline() || t.isDead() || st.prisons.containsKey(t.getUniqueId()) || !f.arena.inside(t.getLocation(), 0)) return;
            Location l = t.getLocation();
            if (Math.hypot(l.getX() - spot.getX(), l.getZ() - spot.getZ()) > 1.6 || Math.abs(l.getY() - spot.getY()) > 1.5) return;
            Prison pr = new Prison();
            Location in0 = spot.clone();
            in0.setYaw(l.getYaw());
            in0.setPitch(l.getPitch());
            t.teleport(in0);
            int bx = spot.getBlockX(), by = spot.getBlockY(), bz = spot.getBlockZ();
            for (int dy = 0; dy <= 2; dy++) {
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dy < 2 && dx == 0 && dz == 0) continue;
                        Block blk = f.world.getBlockAt(bx + dx, by + dy, bz + dz);
                        if (!free(blk)) continue;
                        st.was.put(key(blk), blk.getBlockData());
                        blk.setType(dy == 2 ? Material.CUT_SANDSTONE : (dx + dz) % 2 == 0 ? Material.CHISELED_SANDSTONE : Material.SANDSTONE, false);
                        pr.cells.add(new int[]{blk.getX(), blk.getY(), blk.getZ()});
                    }
                }
            }
            pr.until = f.world.getFullTime() + (boss.inArena(f.arena).size() <= 1 ? 50 : 100) + (f.tier.id >= 3 ? 20 : 0);
            pr.shell = tfx.spawn(f, spot.clone().add(0, -0.03, 0), "prison_shell", random.nextInt(4) * 90f, 0.6f); // 껍데기에 겹치는 호박빛 균열
            tfx.scale(pr.shell, 2.1f, 6);
            st.prisons.put(t.getUniqueId(), pr);
            f.world.playSound(spot, Sound.BLOCK_STONE_BREAK, 2f, 0.4f);
            boss.announce(f, t.getName() + " 님이 바위 감옥에 갇혔습니다! 껍데기를 때리면 빨리 풀려요", NamedTextColor.GOLD);
            final org.bukkit.scheduler.BukkitTask[] task = new org.bukkit.scheduler.BukkitTask[1];
            task[0] = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
                if (!live(f, b) || f.world.getFullTime() >= pr.until || !t.isOnline() || t.isDead()) {
                    task[0].cancel();
                    release(f, t.getUniqueId());
                }
            }, 5, 5);
        });
    }

    /** 바위 감옥 껍데기를 좌클릭했을 때 (Boss.onPrisonHit): 갇힌 본인이 아니면 0.5초 빨리 풀린다. 감옥 블록이면 true */
    boolean prisonHit(Boss.Fight f, Player by, Block blk) {
        State st = f.tk;
        if (st == null) return false;
        for (var e : st.prisons.entrySet()) {
            for (int[] c : e.getValue().cells) {
                if (c[0] != blk.getX() || c[1] != blk.getY() || c[2] != blk.getZ()) continue;
                if (!by.getUniqueId().equals(e.getKey())) {
                    e.getValue().until -= 10;
                    f.world.spawnParticle(Particle.BLOCK, blk.getLocation().add(0.5, 0.5, 0.5), 12, 0.3, 0.3, 0.3, 0, blk.getBlockData());
                    f.world.playSound(blk.getLocation(), Sound.BLOCK_STONE_HIT, 1f, 0.8f);
                }
                return true;
            }
        }
        return false;
    }

    private void release(Boss.Fight f, UUID id) {
        State st = f.tk;
        Prison pr = st.prisons.remove(id);
        if (pr == null) return;
        tfx.remove(pr.shell);
        for (int[] c : pr.cells) {
            Block blk = f.world.getBlockAt(c[0], c[1], c[2]);
            Material m = blk.getType();
            BlockData old = st.was.remove(key(blk));
            if (m == Material.CUT_SANDSTONE || m == Material.CHISELED_SANDSTONE || m == Material.SANDSTONE) {
                blk.setBlockData(old != null ? old : Material.AIR.createBlockData(), false);
                f.world.spawnParticle(Particle.BLOCK, blk.getLocation().add(0.5, 0.5, 0.5), 6, 0.3, 0.3, 0.3, 0, Material.SANDSTONE.createBlockData());
            }
        }
        f.world.playSound(f.center, Sound.BLOCK_STONE_BREAK, 1f, 0.7f);
    }

    /** 모래 하수인: 작은 모래 정령(허스크) 2~4마리. 핵이 드러날 때까지 살아 있으면 한 마리마다 보스가 최대 체력의 2%를 되찾는다 */
    private void sandlings(Boss.Fight f, Mob b) {
        State st = f.tk;
        int count = 1 + f.tier.id;
        boss.announce(f, "모래에서 하수인이 일어납니다! 핵이 드러나기 전에 처리하세요 (남으면 보스가 회복)", NamedTextColor.YELLOW);
        BossModel m = model(f);
        if (m != null) m.cast(30);
        for (int i = 0; i < count; i++) {
            double ang = random.nextDouble() * Math.PI * 2, r = 7 + random.nextDouble() * 4;
            Location at = b.getLocation().clone().add(Math.cos(ang) * r, 0, Math.sin(ang) * r);
            at.setY(f.center.getY() + 1);
            f.world.spawnParticle(Particle.BLOCK, at.clone().add(0, 0.5, 0), 40, 0.6, 0.6, 0.6, 0, Material.SAND.createBlockData());
            org.bukkit.entity.Husk h = f.world.spawn(at, org.bukkit.entity.Husk.class, e -> {
                e.customName(Component.text("모래 정령", NamedTextColor.YELLOW));
                e.setCustomNameVisible(true);
                e.setPersistent(false);
                e.setRemoveWhenFarAway(false);
                e.setAdult();
                e.getAttribute(Attribute.MAX_HEALTH).setBaseValue(20 + 10 * f.tier.id);
                e.setHealth(20 + 10 * f.tier.id);
                var sc = e.getAttribute(Attribute.SCALE);
                if (sc != null) sc.setBaseValue(0.85);
                e.getPersistentDataContainer().set(boss.minionKey, PersistentDataType.BYTE, (byte) 1);
                e.getEquipment().clear();
                e.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, PotionEffect.INFINITE_DURATION, 0, false, false)); // 몸은 모델이 대신 보여 준다
            });
            f.minions.add(h.getUniqueId());
            st.sandlings.add(h.getUniqueId());
            ItemDisplay look = tfx.spawn(f, at, "sandling", 0f, 0.4f);
            tfx.scale(look, 0.95f, 10);
            final org.bukkit.scheduler.BukkitTask[] follow = new org.bukkit.scheduler.BukkitTask[1];
            follow[0] = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> { // 허스크를 따라다닌다
                if (!boss.active(f) || f.ended || !h.isValid() || h.isDead() || look == null || !look.isValid()) {
                    follow[0].cancel();
                    if (look != null && look.isValid()) {
                        f.world.spawnParticle(Particle.BLOCK, look.getLocation().add(0, 1, 0), 30, 0.4, 0.8, 0.4, 0, Material.SAND.createBlockData());
                        tfx.remove(look);
                    }
                    return;
                }
                Location hl = h.getLocation();
                hl.setPitch(0);
                look.setTeleportDuration(2);
                look.teleport(hl);
            }, 2, 2);
        }
    }

    private void sandlingsHeal(Boss.Fight f, Mob b) {
        State st = f.tk;
        int alive = 0;
        for (UUID id : st.sandlings) {
            if (Bukkit.getEntity(id) instanceof Mob m && !m.isDead()) {
                alive++;
                f.world.spawnParticle(Particle.FALLING_DUST, m.getLocation().add(0, 1, 0), 30, 0.4, 0.8, 0.4, 0, Material.SAND.createBlockData());
                m.remove();
            }
        }
        if (st.sandlings.isEmpty()) return;
        st.sandlings.clear();
        if (alive == 0) return;
        double max = b.getAttribute(Attribute.MAX_HEALTH).getValue();
        b.setHealth(Math.min(max, b.getHealth() + max * 0.02 * alive));
        boss.announce(f, "남은 모래 하수인 " + alive + "마리가 테라크에게 스며들어 체력을 되찾았습니다", NamedTextColor.RED);
    }

    /** 대붕괴: 전투 바닥을 7칸 칸으로 나눠 안전한 칸만 표시하고, 북쪽 줄부터 차례로 천장 조각이 떨어진다 (체력 10% 이하·격노 때 한 번씩) */
    private void collapse(Boss.Fight f, Mob b, List<Player> in) {
        int w = warn(f, 60);
        boolean[][] safe = new boolean[13][13];
        double ratio = f.tier.id >= 3 ? 0.22 : f.tier.id == 2 ? 0.26 : 0.3;
        for (int i = 0; i < 13; i++) for (int j = 0; j < 13; j++) safe[i][j] = random.nextDouble() < ratio;
        for (Player p : in) { // 누구나 두 칸 안에 안전한 칸이 하나는 있게 (제자리는 빼고)
            int ci = cell(p.getLocation().getX() - f.center.getX()), cj = cell(p.getLocation().getZ() - f.center.getZ());
            List<int[]> near = new ArrayList<>();
            for (int di = -2; di <= 2; di++) for (int dj = -2; dj <= 2; dj++) {
                int i = ci + di, j = cj + dj;
                if ((di != 0 || dj != 0) && i >= 0 && i < 13 && j >= 0 && j < 13) near.add(new int[]{i, j});
            }
            if (!near.isEmpty() && near.stream().noneMatch(c -> safe[c[0]][c[1]])) {
                int[] c = near.get(random.nextInt(near.size()));
                safe[c[0]][c[1]] = true;
            }
        }
        tell(f, b, Sound.ENTITY_WITHER_SPAWN);
        alert(f, "대붕괴", "초록 테두리 칸(안전)으로 — 나머지는 북쪽 줄부터 무너집니다", true);
        f.world.playSound(f.center, Sound.ENTITY_WITHER_BREAK_BLOCK, 2f, 0.5f);
        List<ItemDisplay> rims = new ArrayList<>();
        for (int i = 0; i < 13; i++) for (int j = 0; j < 13; j++) {
            if (!safe[i][j]) continue;
            ItemDisplay rim = tfx.spawn(f, rel(f, -42 + 7 * i, 1.03, -42 + 7 * j), "safe_platform_rim", 0f, 1f);
            rims.add(rim);
            if (rim != null) {
                rim.setGlowing(true);
                rim.setGlowColorOverride(SAFE);
            }
        }
        for (int step = 0; step * 10 < w + 13 * 5; step++) { // 안전한 칸 테두리를 초록 점으로 한 번 더 (사암 바닥과 대비)
            later(step * 10L, () -> {
                if (!live(f, b)) return;
                for (int i = 0; i < 13; i++) for (int jj = 0; jj < 13; jj++) {
                    if (!safe[i][jj]) continue;
                    Location c = rel(f, -42 + 7 * i, 1.1, -42 + 7 * jj);
                    for (int k = -3; k <= 3; k += 2) {
                        for (double[] e : new double[][]{{k, -3.4}, {k, 3.4}, {-3.4, k}, {3.4, k}}) {
                            f.world.spawnParticle(Particle.DUST, c.clone().add(e[0], 0, e[1]), 1, 0, 0, 0, 0, new Particle.DustOptions(SAFE, 1.8f));
                        }
                    }
                }
            });
        }
        for (int j = 0; j < 13; j++) { // 줄 j (북쪽부터)
            final int row = j;
            final long at = w + row * 5L;
            later(at - 12, () -> {
                if (!live(f, b)) return;
                for (int i = 0; i < 13; i++) {
                    if (safe[i][row]) continue;
                    Location c = rel(f, -42 + 7 * i, 1, -42 + 7 * row);
                    for (int k = 0; k < 14; k++) { // 곧 무너질 칸을 붉게 채운다
                        f.world.spawnParticle(Particle.DUST, c.clone().add(random.nextDouble() * 7 - 3.5, 0.15, random.nextDouble() * 7 - 3.5), 1, 0, 0, 0, 0,
                                new Particle.DustOptions(DANGER, 1.6f));
                    }
                    f.world.spawnParticle(Particle.FALLING_DUST, c.clone().add(0, CEIL_Y - 2, 0), 12, 2.5, 0.3, 2.5, 0, Material.SANDSTONE.createBlockData());
                    if ((i + row) % 3 == 0) {
                        ItemDisplay slab = tfx.spawn(f, c.clone().add(0, CEIL_Y - 2, 0), "ceiling_slab", random.nextInt(4) * 90f, 0.9f);
                        later(1, () -> tfx.move(slab, c, 11));
                        later(13, () -> tfx.fade(slab, 8));
                    }
                }
            });
            later(at, () -> {
                if (!live(f, b)) return;
                f.world.playSound(rel(f, 0, 1, -42 + 7 * row), Sound.ENTITY_GENERIC_EXPLODE, 1.6f, 0.6f);
                for (int i = 0; i < 13; i++) {
                    if (safe[i][row]) continue;
                    Location c = rel(f, -42 + 7 * i, 1, -42 + 7 * row);
                    f.world.spawnParticle(Particle.BLOCK, c.clone().add(0, 0.5, 0), 30, 2.5, 0.4, 2.5, 0, Material.SANDSTONE.createBlockData());
                }
                for (Player p : boss.inArena(f.arena)) {
                    Location l = p.getLocation();
                    int ci = cell(l.getX() - f.center.getX()), cj = cell(l.getZ() - f.center.getZ());
                    if (cj != row || ci < 0 || ci > 12 || safe[ci][cj] || l.getY() - f.center.getY() > 8) continue;
                    p.damage(12, b);
                    p.setVelocity(p.getVelocity().add(new Vector(0, 0.4, 0)));
                }
            });
        }
        later(w + 13 * 5L + 20, () -> {
            for (ItemDisplay r : rims) tfx.fade(r, 10);
        });
    }

    /** 전투 바닥 7칸 칸 번호 (가운데 기준 x 또는 z → 0~12) */
    private static int cell(double d) {
        return (int) Math.floor((d + 45.5) / 7.0);
    }


    // ------------------------------------------------------------ 태양 거울 (3페이즈 파훼 기믹, 혼자서 풀 수 있게)

    /** 거울 하나: 놓인 엄폐 기둥, 자리, 지금 방향(0~7, 45°씩)과 맞는 방향 */
    static final class Mirror {
        Location at;
        int idx, correct;
        ItemDisplay look;
        UUID hitbox;
    }

    /** 진행 중인 태양 심판 */
    static final class Judgment {
        final List<Mirror> mirrors = new ArrayList<>();
        final List<ItemDisplay> beams = new ArrayList<>();
        Location source;
        long until;
        int secs;
        boolean done;
        /** 남은 시간 막대와 그걸 보고 있는 사람 */
        net.kyori.adventure.bossbar.BossBar bar;
        final java.util.Set<UUID> viewers = new java.util.HashSet<>();

        void hideBar() {
            if (bar == null) return;
            for (UUID id : viewers) {
                Player p = Bukkit.getPlayer(id);
                if (p != null) p.hideBossBar(bar);
            }
            viewers.clear();
        }
    }

    /** 엄폐 기둥 가운데 (arena_manifest covers) */
    private static final int[][] COVERS = {{-25, -24}, {25, -24}, {-25, 24}, {25, 24}};
    private static final float[] MIRROR_YAW = {0, 45, 90, 135, 180, 225, 270, 315};
    /** 거울 모델 배율 (거울 면 지름 약 3칸, 받침 포함 높이 약 4.9칸)과 바닥에서 거울 면 가운데까지 높이 (모델 18픽셀 x 2.8 / 16) */
    private static final float MIRROR_SCALE = 2.8f;
    private static final double MIRROR_MID = 18 * 2.8 / 16.0;
    /** 태양 심판 시간 계산: 달리기 속도(칸/초), 거울 하나 돌리는 여유(초), 피하는 여유(초), 최소·최대(초) */
    private static final double RUN_SPEED = 5.6, TURN_SECS = 4, DODGE_SECS = 6, MIN_SECS = 25, MAX_SECS = 45;

    /** 태양 심판 중에는 보스가 무적이다 (Boss.onBossDamage) */
    static boolean immune(Boss.Fight f) {
        return f.tk != null && f.tk.judgment != null && !f.tk.judgment.done;
    }

    /** 태양 거울: 테라크가 태양문 앞으로 날아가 태양 심판을 준비한다 (보통 20초 · 어려움 17초 · 지옥 14초, 2명 이상이면 -2초).
     *  엄폐 기둥 2개(2명 이상이면 3개)에 청동 거울이 솟고, 태양문 → 거울 A → 거울 B(→ C) → 보스 핵 순서로 빛을 이어야 한다.
     *  거울을 우클릭할 때마다 45°씩 돈다. 앞 거울이 맞아야 다음 거울까지 빛이 가고, 틀린 거울에서는 빛이 엉뚱한 곳에 맞아 흩어진다(방향 힌트).
     *  그동안 가벼운 바위 투척(4초마다)과 유사 구덩이 1번. 성공하면 12초 동안 핵이 완전히 열린다(x4), 실패하면 신전 전체에 큰 피해(즉사 없음) */
    private void mirrors(Boss.Fight f, Mob b) {
        State st = f.tk;
        if (st.judgment != null) return;
        Judgment j = new Judgment();
        st.judgment = j;
        st.stage = MIRROR;
        st.stageAt = f.vsec;
        boolean party = f.registered.size() >= 2;
        j.source = wallFace(f, 0, 3.5);
        closeCore(f);
        stopRiver(f);
        lower(f, false);
        int n = party ? 3 : 2;
        // 거울을 둘 기둥: 매번 다른 조합 (기둥끼리는 최소 48칸 떨어져 있어 거울 사이 이동이 필요하다).
        // 거울 A 는 사람에게서 가장 먼 기둥은 빼고 고른다
        List<Player> people = boss.inArena(f.arena);
        Location ref = people.isEmpty() ? f.center : people.get(random.nextInt(people.size())).getLocation();
        List<int[]> covers = new ArrayList<>(List.of(COVERS));
        covers.sort(Comparator.comparingDouble(c -> rel(f, c[0], 1, c[1]).distanceSquared(ref)));
        List<int[]> firstPool = new ArrayList<>(covers.subList(0, 3));
        int[] first = firstPool.get(random.nextInt(firstPool.size()));
        covers.remove(first);
        java.util.Collections.shuffle(covers, random);
        covers.add(0, first);
        Location home = rel(f, 0, 2.0, -30);
        home.setYaw(0); // 남쪽(전투장)을 본다
        f.world.playSound(f.center, Sound.BLOCK_BEACON_ACTIVATE, 3f, 0.5f);
        glide(f, b, home, 40, null);
        for (int i = 0; i < n; i++) {
            int[] c = covers.get(i);
            Vector in = new Vector(-c[0], 0, -c[1]).normalize(); // 기둥에서 전투장 가운데 쪽
            Location at = rel(f, c[0] + in.getX() * 5.4, 1, c[1] + in.getZ() * 5.4);
            Mirror m = new Mirror();
            m.at = at;
            m.look = tfx.spawn(f, at.clone().add(0, 0.02, 0), "sun_mirror", 0f, 0.3f);
            tfx.scale(m.look, MIRROR_SCALE, 24);
            f.world.spawnParticle(Particle.BLOCK, at.clone().add(0, 0.8, 0), 90, 1.4, 0.8, 1.4, 0, Material.SANDSTONE.createBlockData());
            f.world.playSound(at, Sound.BLOCK_PISTON_EXTEND, 2f, 0.5f);
            org.bukkit.entity.Interaction box = f.world.spawn(at, org.bukkit.entity.Interaction.class, e -> {
                e.setInteractionWidth(3.2f);
                e.setInteractionHeight(5.0f);
                e.setResponsive(true);
                e.setPersistent(false);
            });
            m.hitbox = box.getUniqueId();
            f.fx.add(box.getUniqueId());
            j.mirrors.add(m);
        }
        // 맞는 방향: 들어오는 빛과 나가는 빛의 가운데 방향 (45° 단위로 가장 가까운 것). 처음 방향은 그와 다르게
        for (int i = 0; i < n; i++) {
            Mirror m = j.mirrors.get(i);
            Location prev = i == 0 ? j.source : j.mirrors.get(i - 1).at.clone().add(0, MIRROR_MID, 0);
            Location next = i == n - 1 ? home.clone().add(0, 5.2, 0) : j.mirrors.get(i + 1).at.clone().add(0, MIRROR_MID, 0);
            Vector a = prev.toVector().subtract(m.at.toVector()).setY(0).normalize();
            Vector c2 = next.toVector().subtract(m.at.toVector()).setY(0).normalize();
            Vector nv = a.add(c2);
            float yaw = (float) Math.toDegrees(Math.atan2(-nv.getX(), nv.getZ()));
            m.correct = Math.floorMod(Math.round(yaw / 45f), 8);
            m.idx = Math.floorMod(m.correct + 2 + random.nextInt(5), 8); // 2~6칸 어긋나게
            if (m.look != null) m.look.setRotation(MIRROR_YAW[m.idx], 0);
        }
        for (int k = 0; k < n + 1; k++) j.beams.add(tfx.spawn(f, j.source, "sun_beam", 0f, 0.05f));
        // 시간: 사람 → 거울 A → B (→ C) 실제 이동 거리를 달리기 속도로 나눠 x1.8, 거울마다 돌리는 여유, 피하는 여유. 난이도 배율, 25~45초
        double path = 0;
        Location from = people.isEmpty() ? f.center : people.stream().min(Comparator.comparingDouble(p -> p.getLocation().distanceSquared(j.mirrors.get(0).at)))
                .map(Player::getLocation).orElse(f.center);
        for (Mirror m : j.mirrors) {
            path += Math.hypot(m.at.getX() - from.getX(), m.at.getZ() - from.getZ());
            from = m.at;
        }
        double tierMul = f.tier.id >= 3 ? 0.8 : f.tier.id == 2 ? 0.9 : 1.0;
        int secs = (int) Math.round(Math.max(MIN_SECS, Math.min(MAX_SECS, (path / RUN_SPEED * 1.8 + n * TURN_SECS + DODGE_SECS) * tierMul)));
        j.secs = secs;
        j.until = f.world.getFullTime() + secs * 20L + 50; // 처음 2.5초는 날아가는 연출
        j.bar = net.kyori.adventure.bossbar.BossBar.bossBar(Component.text("태양 심판까지 " + secs + "초", NamedTextColor.GOLD), 1f,
                net.kyori.adventure.bossbar.BossBar.Color.YELLOW, net.kyori.adventure.bossbar.BossBar.Overlay.PROGRESS);
        for (Player p : people) p.showTitle(Title.title(Component.text("태양 심판", NamedTextColor.GOLD),
                Component.text("거울을 우클릭해 돌려서 태양문의 빛을 테라크의 핵으로 이으세요 (" + secs + "초)", NamedTextColor.YELLOW)));
        final int[] t = {0};
        final org.bukkit.scheduler.BukkitTask[] task = new org.bukkit.scheduler.BukkitTask[1];
        task[0] = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            if (!live(f, b) || j.done || st.judgment != j) {
                task[0].cancel();
                return;
            }
            t[0] += 4;
            List<Player> in = boss.inArena(f.arena);
            boolean reached = drawJudgment(f, b, j);
            if (reached) {
                judged(f, b, j, true);
                task[0].cancel();
                return;
            }
            long left = j.until - f.world.getFullTime();
            if (left <= 0) {
                judged(f, b, j, false);
                task[0].cancel();
                return;
            }
            if (t[0] % 140 == 0 && !in.isEmpty() && t[0] > 80) lightThrow(f, b, in); // 7초마다 가벼운 바위 하나 (이동을 크게 막지 않게)
            for (Player p : in) { // 남은 시간 막대 (경기장 안 사람에게)
                if (j.viewers.add(p.getUniqueId())) p.showBossBar(j.bar);
            }
            float prog = (float) Math.max(0, Math.min(1, left / (j.secs * 20.0 + 50)));
            j.bar.progress(prog);
            j.bar.name(Component.text("태양 심판까지 " + Math.max(0, (left + 19) / 20) + "초", left < 100 ? NamedTextColor.RED : NamedTextColor.GOLD));
            j.bar.color(left < 100 ? net.kyori.adventure.bossbar.BossBar.Color.RED : net.kyori.adventure.bossbar.BossBar.Color.YELLOW);
            if (t[0] % 20 == 0) {
                int lit = 0;
                for (Mirror m : j.mirrors) if (m.idx == m.correct && lit == j.mirrors.indexOf(m)) lit++;
                for (Player p : in) bar(p, "태양 심판까지 " + (left / 20) + "초 · 이어진 거울 " + lit + " / " + j.mirrors.size() + "  (거울 우클릭: 45° 회전)",
                        left < 100 ? NamedTextColor.RED : NamedTextColor.GOLD);
                f.world.spawnParticle(Particle.END_ROD, b.getLocation().add(0, 5, 0), 12, 1.5, 1.5, 1.5, 0.05);
                if (left < 100) f.world.playSound(b.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 2f, 0.5f + (100 - left) / 100f);
            }
        }, 4, 4);
    }

    /** 빛 경로를 그린다. 핵까지 이어졌으면 true */
    private boolean drawJudgment(Boss.Fight f, Mob b, Judgment j) {
        Location from = j.source.clone();
        int seg = 0;
        boolean reached = false;
        for (int i = 0; i <= j.mirrors.size(); i++) {
            boolean last = i == j.mirrors.size();
            Location target = last ? corePoint(f, b) : j.mirrors.get(i).at.clone().add(0, MIRROR_MID, 0);
            if (last) {
                beam(j.beams.get(seg++), from, target, 3.6f);
                reached = true;
                break;
            }
            Mirror m = j.mirrors.get(i);
            beam(j.beams.get(seg++), from, target, 3.2f);
            if (m.look != null) {
                m.look.setGlowing(m.idx == m.correct);
                m.look.setGlowColorOverride(Color.fromRGB(255, 200, 60));
            }
            if (m.idx != m.correct) { // 틀린 방향: 거울 방향대로 반사돼 벽·바닥에 맞고 흩어진다
                Vector d = target.toVector().subtract(from.toVector()).setY(0).normalize();
                Vector nrm = forward(MIRROR_YAW[m.idx]);
                Vector r = d.clone().subtract(nrm.clone().multiply(2 * d.dot(nrm)));
                var hit = f.world.rayTraceBlocks(target, r, 60, org.bukkit.FluidCollisionMode.NEVER, true);
                Location end = hit == null ? target.clone().add(r.clone().multiply(60)) : hit.getHitPosition().toLocation(f.world);
                beam(j.beams.get(seg++), target, end, 1.8f);
                f.world.spawnParticle(Particle.DUST, end, 14, 0.8, 0.8, 0.8, 0, new Particle.DustOptions(AMBER, 2.2f));
                f.world.spawnParticle(Particle.END_ROD, end, 5, 0.5, 0.5, 0.5, 0.05);
                break;
            }
            from = target;
        }
        for (int k = seg; k < j.beams.size(); k++) tfx.stretch(j.beams.get(k), 0.01f, 0.01f, 0.01f, 2); // 쓰지 않는 줄기는 감춘다
        return reached;
    }

    /** 빛줄기 모델 하나를 a 와 b 사이에 놓는다 */
    private void beam(ItemDisplay d, Location a, Location b, float width) {
        if (d == null || !d.isValid()) return;
        Vector v = b.toVector().subtract(a.toVector());
        double len = v.length();
        Location mid = a.clone().add(v.clone().multiply(0.5)).add(0, -0.25 * width, 0);
        mid.setYaw(yawTo(a, b));
        d.setTeleportDuration(3);
        d.teleport(mid);
        tfx.stretch(d, width, width, (float) Math.max(0.1, len), 3);
    }

    /** 거울 우클릭 (Boss.onMirrorClick): 45° 돌린다. 이 전투의 거울이면 true */
    boolean mirrorClick(Boss.Fight f, Player p, Entity box) {
        State st = f.tk;
        if (st == null || st.judgment == null || st.judgment.done) return false;
        for (Mirror m : st.judgment.mirrors) {
            if (!box.getUniqueId().equals(m.hitbox)) continue;
            m.idx = (m.idx + 1) % 8;
            if (m.look != null) {
                m.look.setTeleportDuration(3);
                m.look.setRotation(MIRROR_YAW[m.idx], 0);
            }
            f.world.playSound(m.at, Sound.BLOCK_GRINDSTONE_USE, 1f, m.idx == m.correct ? 1.6f : 1.0f);
            if (m.idx == m.correct) f.world.playSound(m.at, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 2f, 1.2f);
            return true;
        }
        return false;
    }

    /** 태양 심판 끝: 성공이면 테라크가 추락해 12초 동안 핵이 완전히 열리고(x4), 실패면 폭발 */
    private void judged(Boss.Fight f, Mob b, Judgment j, boolean ok) {
        State st = f.tk;
        j.done = true;
        j.hideBar();
        for (ItemDisplay d : j.beams) tfx.fade(d, 8);
        for (Mirror m : j.mirrors) {
            tfx.fade(m.look, 20);
            Entity box = Bukkit.getEntity(m.hitbox);
            if (box != null) box.remove();
        }
        st.judgment = null;
        if (ok) {
            for (Player p : boss.inArena(f.arena)) p.showTitle(Title.title(Component.text("태양의 빛이 핵을 꿰뚫었다!", NamedTextColor.GOLD),
                    Component.text("테라크가 추락합니다 — 12초 동안 핵 피해 x" + (int) MIRROR_MULT, NamedTextColor.YELLOW)));
            f.world.playSound(f.center, Sound.ENTITY_GENERIC_EXPLODE, 3f, 0.5f);
            f.world.playSound(f.center, Sound.BLOCK_BEACON_DEACTIVATE, 3f, 0.6f);
            Location down = b.getLocation().clone();
            down.setY(f.center.getY() - 2.5); // 바닥에 반쯤 박혀 핵이 바닥 위 사람 눈높이(바닥+3)에 온다
            sandlingsHeal(f, b); // 핵 노출과 같이: 남은 하수인은 보스를 회복시키고 흩어진다
            st.stage = CORE;
            st.stageAt = f.vsec + 999; // 핵이 열린 때 다시 맞춘다
            glide(f, b, down, 12, () -> {
                double hpNow = b.getHealth() / b.getAttribute(Attribute.MAX_HEALTH).getValue();
                st.stageAt = f.vsec + 12 - (LEN[CORE] - (hpNow <= 0.33 ? 2 : 0)); // 지금부터 약 12초 (가상 초) 뒤 정리 단계
                f.world.spawnParticle(Particle.BLOCK, b.getLocation().add(0, 0.5, 0), 160, 3, 0.5, 3, 0, Material.SANDSTONE.createBlockData());
                f.world.playSound(b.getLocation(), Sound.ENTITY_IRON_GOLEM_DEATH, 2f, 0.5f);
                openCore(f, b, MIRROR_MULT, "핵이 완전히 열렸습니다!", "지금입니다 — 핵 피해 x" + (int) MIRROR_MULT);
            });
        } else {
            for (Player p : boss.inArena(f.arena)) p.showTitle(Title.title(Component.text("태양 심판!", NamedTextColor.RED), Component.text("빛이 신전을 휩씁니다", NamedTextColor.GOLD)));
            f.world.playSound(f.center, Sound.ENTITY_GENERIC_EXPLODE, 4f, 0.4f);
            for (int k = 0; k < 6; k++) {
                if (live(f, b)) later(k * 3L, () -> f.world.spawnParticle(Particle.FLASH, rel(f, (random.nextDouble() * 2 - 1) * 40, 3, (random.nextDouble() * 2 - 1) * 40), 2, 3, 1, 3, 0, Color.fromRGB(255, 200, 80)));
            }
            double base = 18 * (f.tier.id >= 3 ? 1.6 : f.tier.id == 2 ? 1.3 : 1.0);
            for (Player p : boss.inArena(f.arena)) { // 즉사 없음: 체력 1은 남긴다. 3단 발판 높이 이상이면 절반
                double dmg = base * (p.getLocation().getY() - f.center.getY() >= SAFE_FEET ? 0.5 : 1.0);
                dmg = Math.min(dmg, Math.max(0, p.getHealth() - 1));
                if (dmg > 0) p.damage(dmg);
                p.setVelocity(p.getVelocity().add(new Vector(0, 0.5, 0)));
            }
            st.stage = RESET;
            st.stageAt = f.vsec;
            reset(f, b, boss.inArena(f.arena));
        }
    }

    /** 태양 심판 중 가벼운 바위 한 개 (피해 낮음) */
    private void lightThrow(Boss.Fight f, Mob b, List<Player> in) {
        Player t = in.get(random.nextInt(in.size()));
        Location spot = ground(f, t.getLocation().add(0, 0.5, 0));
        ItemDisplay mk = tfx.spawn(f, spot.clone().add(0, 0.03, 0), "impact_mark", random.nextInt(4) * 90f, 0.5f);
        tfx.scale(mk, 0.8f, 10);
        zone(f, spot, 3.0, 40, true); // 착탄 반지름(3)과 같게
        later(28, () -> {
            if (live(f, b)) fly(f, b, b.getLocation().add(0, 7, 0), spot, mk, random.nextInt(3), 3, false);
        });
    }

    // ------------------------------------------------------------ 바깥에서 부르는 것

    /** 몸이 돌 갑옷 상태인가 (핵이 닫혀 있다): Boss.onBossDamage 가 피해를 ARMOR 배로 줄인다 */
    static boolean armored(Boss.Fight f) {
        return f.tk != null && !f.tk.exposed;
    }

    /** 핵 판정(보이지 않는 슬라임)인가: 닿아도 플레이어를 때리지 않게 Boss.onBossDeals 가 막는다 */
    static boolean isCore(Boss.Fight f, Entity e) {
        return f.tk != null && e != null && e.getUniqueId().equals(f.tk.core);
    }

    /** 관리자 시험용 (/wh boss pat t...): throw ceil sweep quake pit cover beam river prison sandlings collapse, rise storm core (그 단계로), phase2 phase3 (진입 연출) */
    boolean force(Boss.Fight f, Mob b, List<Player> in, String id) {
        State st = f.tk;
        if (st == null) return false;
        switch (id) {
            case "throw" -> throwBoulders(f, b, in, 1);
            case "ceil" -> ceiling(f, b, in, 2);
            case "phase2", "phase3" -> toPhase(f, b, id.equals("phase2") ? 2 : 3);
            case "mirror" -> {
                if (st.stage != THROW && st.stage != RESET || st.exposed || st.moving) return false; // 투척·정리 단계에서만
                mirrors(f, b);
            }
            case "sweep", "quake", "pit", "cover", "beam", "river", "prison", "sandlings", "collapse" -> {
                double hp = b.getHealth() / b.getAttribute(Attribute.MAX_HEALTH).getValue();
                return run(f, b, in, id, hp);
            }
            case "rise", "storm", "core" -> {
                if (st.judgment != null) return false; // 태양 심판 중에는 단계를 바꾸지 않는다 // 그 단계 바로 앞에서 다시 시작한다 (다음 가상 초에 들어간다)
                int target = id.equals("rise") ? RISE : id.equals("storm") ? WARN : CORE;
                if (target >= WARN && st.placed.isEmpty()) {
                    st.stage = THROW; // 발판 없이 폭풍이 오지 않게 발판부터
                } else {
                    st.stage = target - 1;
                }
                st.stageAt = f.vsec - LEN[st.stage];
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    /** 전투가 끝날 때 (승리·실패·중단·서버 종료): 발판을 바로 거두고 핵 판정을 치운다. 연출 모델은 f.fx 로 함께 지워진다 */
    void finish(Boss.Fight f) {
        State st = f.tk;
        if (st == null) return;
        closeCore(f);
        lower(f, true);
        for (int[] c : new ArrayList<>(st.lowering)) undoCell(f, c); // 내려가던 발판
        st.lowering.clear();
        for (UUID id : new ArrayList<>(st.prisons.keySet())) release(f, id); // 바위 감옥(진짜 블록)
        unlightMosaic(f, false);
        if (st.judgment != null) { // 태양 거울 판정 상자 (모델은 f.fx 로 지워진다)
            for (Mirror m : st.judgment.mirrors) {
                Entity box = Bukkit.getEntity(m.hitbox);
                if (box != null) box.remove();
            }
            st.judgment.done = true;
            st.judgment.hideBar();
            st.judgment = null;
        }
        st.river.clear();
        st.riverFx.clear();
        st.pits.clear();
        st.pitUntil.clear();
        st.sandlings.clear(); // 하수인 몸은 f.minions 로 함께 지워진다
        tfx.forget(f.fx);
    }
}
