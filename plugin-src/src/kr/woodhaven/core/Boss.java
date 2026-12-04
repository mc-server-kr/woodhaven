package kr.woodhaven.core;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import com.earth2me.essentials.api.Economy;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Ravager;
import org.bukkit.entity.Zombie;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityToggleGlideEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

/**
 * 소환 보스 시제품 (업데이트 제안서 4쪽의 방향을 따른 임시 기본값. 확정이 아니다).
 *
 * 구조: 보스마다 정의(Def: 이름·설명·재료·보상)와 경기장(Arena: 제단 블록·구역 중심·반지름)이 있다.
 *       경기장은 config.yml 의 boss.arenas 에 적고, 구조물(structures/boss_arena.json)을 /wh build 로 짓는다.
 *       제단은 주민이 아니라 진짜 블록(마법부여대)이고, 우클릭하면 그 보스의 소환 창이 열린다.
 *
 * 흐름: 제단 우클릭 → 필요한 재료를 확인하는 창 → "소환 확정" → 10초 동안 구역 안에 모인다 →
 *       그때 재료를 낸다 (확정 전에는 재료가 줄지 않는다) → 전투 → 참여한 사람마다 보상.
 * - 한 번에 하나만. 구역 안의 블록은 부서지지 않고(보호), 일반 몬스터도 자연 스폰되지 않는다.
 * - 혼자도 가능 (필수 관문이 아니다). 참여 인원(1~4명)에 맞춰 보스가 '맞아야 하는 피해'가 늘어난다.
 * - 마지막 타격이 아니라 참여한 사람 모두에게 보상. 구역에 오래 있었고(전체의 절반 이상),
 *   피해를 조금이라도 줬거나 보스 가까이에서 함께 싸운(회복·보조 포함) 사람이 대상이다.
 * - 구역이 비면 실패: 재료 절반과 돈 절반을 소환자에게 돌려준다.
 * 새 보스를 만들 때: DEFS 에 Def 추가 + start() 의 보스별 생성 + tickFight() 의 보스별 패턴 + 경기장 구조물·config 항목.
 * 경기장 항목에 build: <구조물 이름> 을 적으면, 서버가 켜질 때 그 맵이 아직 지어져 있지 않으면 structures/<이름>.json 으로 한 번 짓는다 (테라크 신전).
 */
final class Boss implements Listener {

    // ------------------------------------------------------------ 시제품 기본값

    static final int COUNTDOWN = 10;
    static final int MAX_SECONDS = 15 * 60;
    static final int EMPTY_FAIL_SECONDS = 30;
    /** 실제 체력 (속성 상한 1024 이하). 참여 인원별 '맞아야 하는 피해'는 아래 EFFECTIVE_PER_PLAYER 로 맞춘다 */
    static final double BASE_HEALTH = 800;
    /** 참여자 한 명당 쓰러뜨리는 데 필요한 피해량(대략 평소 무기로 4~6분 걸리는 양) */
    static final double EFFECTIVE_PER_PLAYER = 1000;
    static final int MAX_PARTICIPANTS = 4;
    /** 보스전 한 번에 한 사람이 죽을 수 있는 횟수. 이 횟수까지는 경기장에서 바로 되살아나고, 넘기면 그 판에는 더 못 들어온다 */
    static final int MAX_DEATHS = 5;

    record Cost(String label, int amount, Material icon, Predicate<ItemStack> match) {}

    /** 보스 하나의 정의: 소환 창에 보이는 설명과 재료, 보상. 보상 돈은 재료값(약 4천원)보다 4명 합쳐도 낮게 해서 돈이 새로 생기지 않게 한다 */
    record Def(String id, String name, Material icon, List<String> about, List<Cost> costs, long costMoney,
               long rewardMoney, int rewardCount, String rewardId, String rewardName) {}

    static final Def ROOT = new Def("root_guardian", "고목의 수호자", Material.WITHER_SKELETON_SKULL,
            List.of("숲을 지키는 오래된 수호자를 깨웁니다",
                    "혼자도 되지만, 인원(최대 " + MAX_PARTICIPANTS + "명)에 맞춰 더 단단해져요",
                    "경기장의 블록은 부서지지 않습니다",
                    "보스가 나타나기 전에는 재료가 줄지 않습니다",
                    "실패하면 재료와 돈의 절반을 돌려드려요"),
            List.of(new Cost("원목 (아무 종류)", 16, Material.OAK_LOG, it -> Tag.LOGS.isTagged(it.getType())),
                    new Cost("돌 (조약돌·돌)", 16, Material.COBBLESTONE,
                            it -> it.getType() == Material.COBBLESTONE || it.getType() == Material.STONE),
                    new Cost("석탄", 4, Material.COAL, it -> it.getType() == Material.COAL)),
            3000, 2400, 2, "boss_heartwood", "고목의 심재");

    static final Def FROST = new Def("frost_giant", "서리 거인", Material.PACKED_ICE,
            List.of("얼어붙은 산에서 깨어난 거대한 돌 거인입니다",
                    "얼음 파편·서리 장판·땅 내려찍기·눈보라를 피하면서 싸워요",
                    "혼자도 되지만, 인원(최대 " + MAX_PARTICIPANTS + "명)에 맞춰 더 단단해져요",
                    "경기장의 블록은 부서지지 않습니다",
                    "실패하면 재료와 돈의 절반을 돌려드려요"),
            List.of(new Cost("눈 블록", 8, Material.SNOW_BLOCK, it -> it.getType() == Material.SNOW_BLOCK),
                    new Cost("철 주괴", 4, Material.IRON_INGOT, it -> it.getType() == Material.IRON_INGOT),
                    new Cost("석탄", 4, Material.COAL, it -> it.getType() == Material.COAL),
                    new Cost("익힌 소고기", 4, Material.COOKED_BEEF, it -> it.getType() == Material.COOKED_BEEF)),
            4500, 3000, 2, "boss_frost_crystal", "서리 결정");

    /** 달빛 마녀: 공중의 달빛 전투장. 재료는 자수정·금·청금석·엔더 진주 (달빛 가루가 보스 재료) */
    static final Def WITCH = new Def("moon_witch", "달빛 마녀", Material.AMETHYST_CLUSTER,
            List.of("달빛이 비치는 하늘 위에서 깨어난 마녀입니다",
                    "달빛 낙하·초승달 베기·별똥별·순간이동을 피하면서 싸워요",
                    "혼자도 되지만, 인원(최대 " + MAX_PARTICIPANTS + "명)에 맞춰 더 단단해져요",
                    "경기장의 블록은 부서지지 않습니다",
                    "실패하면 재료와 돈의 절반을 돌려드려요"),
            List.of(new Cost("흑요석", 2, Material.OBSIDIAN, it -> it.getType() == Material.OBSIDIAN),
                    new Cost("철 주괴", 2, Material.IRON_INGOT, it -> it.getType() == Material.IRON_INGOT),
                    new Cost("엔더 진주", 2, Material.ENDER_PEARL, it -> it.getType() == Material.ENDER_PEARL)),
            6000, 3600, 2, "boss_moon_dust", "달빛 가루"); // 열쇠 돈 = 고목(3,000)의 2배, 서리(4,500)는 1.5배

    /** 용암 군주 이그니스: 화산 하늘 섬의 불 보스 (꼬리·앞발을 쓰는 드레이크). 재료는 모두 상점에서 살 수 있는 것 */
    static final Def FIRE = new Def("fire_drake", "용암 군주 이그니스", Material.MAGMA_BLOCK,
            List.of("화산 깊은 곳에서 깨어난 용암의 드레이크입니다",
                    "불덩이·불꽃 산탄·용암 분출·운석을 바닥 표시를 보고 피하면서 싸워요",
                    "혼자도 되지만, 인원(최대 " + MAX_PARTICIPANTS + "명)에 맞춰 더 단단해져요",
                    "경기장의 블록은 부서지지 않습니다",
                    "실패하면 재료와 돈의 절반을 돌려드려요"),
            List.of(new Cost("흑요석", 4, Material.OBSIDIAN, it -> it.getType() == Material.OBSIDIAN),
                    new Cost("블레이즈 막대", 2, Material.BLAZE_ROD, it -> it.getType() == Material.BLAZE_ROD),
                    new Cost("마그마 블록", 4, Material.MAGMA_BLOCK, it -> it.getType() == Material.MAGMA_BLOCK)),
            7500, 4200, 2, "boss_ember_heart", "불꽃 심장");

    /** 심해의 군주 나르가스: 가라앉은 해신의 신전을 지키는 물 보스 (3페이즈: 밀물·폭풍·심연). 기본은 혼자 들어가지만 파티도 가능.
     *  재료는 모두 상점에서 살 수 있는 것. 몸은 임시로 크게 키운 엘더 가디언 (모델이 오면 교체) */
    static final Def NARGAS = new Def("abyss_nargas", "심해의 군주 나르가스", Material.PRISMARINE_SHARD,
            List.of("가라앉은 고대 신전을 지키는 해신의 잔재입니다",
                    "수압 포격·소용돌이·낙뢰를 예고 표시를 보고 피하면서 싸워요 (즉사 없음)",
                    "기본은 혼자, 파티(최대 " + MAX_PARTICIPANTS + "명)도 가능해요. 인원에 맞춰 더 단단해져요",
                    "경기장의 블록은 부서지지 않습니다",
                    "실패하면 재료와 돈의 절반을 돌려드려요"),
            List.of(new Cost("프리즈머린 조각", 8, Material.PRISMARINE_SHARD, it -> it.getType() == Material.PRISMARINE_SHARD),
                    new Cost("프리즈머린 수정", 6, Material.PRISMARINE_CRYSTALS, it -> it.getType() == Material.PRISMARINE_CRYSTALS),
                    new Cost("바다 랜턴", 2, Material.SEA_LANTERN, it -> it.getType() == Material.SEA_LANTERN)),
            9000, 4800, 2, "boss_nargas_scale", "나르가스의 비늘");

    /** 모래 신전의 정령 테라크: 지붕 덮인 사암 신전(실내)의 돌·모래 보스. 바위 투척 → 네 갈래 발판 상승 → 하층 모래폭풍 → 가슴 핵 노출이 한 바퀴.
     *  재료는 모두 상점(석공)에서 살 수 있는 것: 사암 16개(1,920원) + 깎인 사암 8개(960원) + 발광석 2개(1,200원) */
    static final Def TERRAK = new Def("sand_terrak", "모래 신전의 정령 테라크", Material.CHISELED_SANDSTONE,
            List.of("모래에 묻힌 태양 신전을 지키는 돌의 정령입니다",
                    "바위 투척·천장 낙석은 바닥 표시를 보고 피하세요 (즉사 없음)",
                    "모래폭풍이 오면 가장 높은 3단 발판 위로! 폭풍이 끝나면 드러나는 가슴 핵이 약점이에요",
                    "혼자도 되지만, 인원(최대 " + MAX_PARTICIPANTS + "명)에 맞춰 더 단단해져요",
                    "경기장의 블록은 부서지지 않습니다",
                    "실패하면 재료와 돈의 절반을 돌려드려요"),
            List.of(new Cost("사암", 16, Material.SANDSTONE, it -> it.getType() == Material.SANDSTONE),
                    new Cost("깎인 사암", 8, Material.CUT_SANDSTONE, it -> it.getType() == Material.CUT_SANDSTONE),
                    new Cost("발광석", 2, Material.GLOWSTONE, it -> it.getType() == Material.GLOWSTONE)),
            10500, 5400, 2, "boss_terrak_core", "테라크의 태양 핵");

    static final Map<String, Def> DEFS = Map.of(ROOT.id(), ROOT, FROST.id(), FROST, WITCH.id(), WITCH, FIRE.id(), FIRE, NARGAS.id(), NARGAS,
            TERRAK.id(), TERRAK);

    /** 보스 이름 색 */
    private static NamedTextColor colorOf(Def d) {
        return d == FROST ? NamedTextColor.AQUA : d == WITCH ? NamedTextColor.LIGHT_PURPLE : d == FIRE ? NamedTextColor.RED : d == NARGAS ? NamedTextColor.DARK_AQUA
                : d == TERRAK ? NamedTextColor.YELLOW : NamedTextColor.GOLD;
    }

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    // ------------------------------------------------------------ 경기장 (config.yml boss.arenas)

    /** 경기장 하나: 제단 블록 좌표, 구역 중심(바닥) 좌표, 반지름. 제단이 가리키는 보스는 boss */
    static final class Arena {
        final String boss, worldName;
        final int ax, ay, az, cx, cy, cz, radius;
        /** 블록·물 보호 반지름 (관중석·바깥 벽까지 포함, 기본은 radius) */
        int protect;
        /** 입구(제단이 있는 허브): 모이는 반지름, 보호 반지름. 제단 좌표(ax,ay,az)는 모든 경기장이 같은 허브 제단을 쓴다 */
        int hubRadius = 14, hubProtect = 26;
        /** 아직 안 지어져 있으면 서버가 켜질 때 지을 구조물 이름 (config build:, 없으면 null)과, 복사본이면 구조물을 옮겨 까는 양 (build-offset: [dx, dy, dz]) */
        String build;
        int[] buildOffset = {0, 0, 0};

        Arena(String boss, String worldName, int[] altar, int[] center, int radius) {
            this.boss = boss;
            this.worldName = worldName;
            ax = altar[0];
            ay = altar[1];
            az = altar[2];
            cx = center[0];
            cy = center[1];
            cz = center[2];
            this.radius = radius;
            this.protect = radius;
        }

        World world() {
            return Bukkit.getWorld(worldName);
        }

        Location center() {
            World w = world();
            return w == null ? null : new Location(w, cx + 0.5, cy, cz + 0.5);
        }

        /** 허브 바닥 한가운데 (제단은 바닥 위 3칸) */
        Location hub() {
            World w = world();
            return w == null ? null : new Location(w, ax + 0.5, ay - 3, az + 0.5);
        }

        /** 보스전이 끝나거나 섬에서 쫓겨났을 때 돌아오는 허브 자리 (제단 남쪽 11칸, 제단을 바라봄) */
        Location hubReturn() {
            Location h = hub();
            if (h == null) return null;
            h.add(0, 1, 11);
            h.setYaw(180);
            return h;
        }

        boolean inHub(Location l) {
            if (l.getWorld() == null || !l.getWorld().getName().equals(worldName)) return false;
            double dx = l.getX() - (ax + 0.5), dz = l.getZ() - (az + 0.5);
            return dx * dx + dz * dz <= (double) hubRadius * hubRadius && l.getY() >= ay - 8 && l.getY() <= ay + 25;
        }

        boolean insideHubProtect(Location l, int margin) {
            if (l.getWorld() == null || !l.getWorld().getName().equals(worldName)) return false;
            double dx = l.getX() - (ax + 0.5), dz = l.getZ() - (az + 0.5);
            double r = hubProtect + margin;
            return dx * dx + dz * dz <= r * r && l.getY() >= ay - 12 && l.getY() <= ay + 45;
        }

        /** 섬 바로 아래 허공으로 떨어졌나 (섬 가장자리 반지름+10 안쪽, 바닥보다 40칸 아래) */
        boolean fellBelow(Location l) {
            if (l.getWorld() == null || !l.getWorld().getName().equals(worldName)) return false;
            double dx = l.getX() - (cx + 0.5), dz = l.getZ() - (cz + 0.5);
            double r = protect + 6;
            return dx * dx + dz * dz <= r * r && l.getY() < cy - 40;
        }

        boolean isAltar(Block b) {
            return b.getX() == ax && b.getY() == ay && b.getZ() == az && b.getWorld().getName().equals(worldName);
        }

        boolean insideProtect(Location l, int margin) {
            if (l.getWorld() == null || !l.getWorld().getName().equals(worldName)) return false;
            double dx = l.getX() - (cx + 0.5), dz = l.getZ() - (cz + 0.5);
            double r = protect + margin;
            return dx * dx + dz * dz <= r * r && l.getY() >= cy - 50 && l.getY() <= cy + 90;
        }

        /** 구역(반지름 + margin 칸, 바닥 아래 8칸~위 30칸) 안인가 */
        boolean inside(Location l, int margin) {
            if (l.getWorld() == null || !l.getWorld().getName().equals(worldName)) return false;
            double dx = l.getX() - (cx + 0.5), dz = l.getZ() - (cz + 0.5);
            double r = radius + margin;
            return dx * dx + dz * dz <= r * r && l.getY() >= cy - 8 && l.getY() <= cy + 30;
        }
    }

    private final List<Arena> arenas = new ArrayList<>();

    private static int[] ints(Object o) {
        if (!(o instanceof List<?> l) || l.size() < 3) return null;
        int[] out = new int[3];
        for (int i = 0; i < 3; i++) {
            if (!(l.get(i) instanceof Number n)) return null;
            out[i] = n.intValue();
        }
        return out;
    }

    private void loadArenas() {
        arenas.clear();
        for (Map<?, ?> m : plugin.getConfig().getMapList("boss.arenas")) {
            String boss = String.valueOf(m.get("boss"));
            int[] altar = ints(m.get("altar")), center = ints(m.get("center"));
            if (!DEFS.containsKey(boss) || altar == null || center == null || m.get("world") == null) {
                plugin.getLogger().warning("boss.arenas 항목을 건너뜀 (boss/world/altar/center 확인): " + m);
                continue;
            }
            int radius = m.get("radius") instanceof Number n ? n.intValue() : 24;
            Arena ar = new Arena(boss, String.valueOf(m.get("world")), altar, center, radius);
            if (m.get("protect") instanceof Number pn) ar.protect = Math.max(radius, pn.intValue());
            if (m.get("hub-radius") instanceof Number hn) ar.hubRadius = Math.max(4, hn.intValue());
            if (m.get("hub-protect") instanceof Number hp) ar.hubProtect = Math.max(ar.hubRadius, hp.intValue());
            if (m.get("build") != null) ar.build = String.valueOf(m.get("build"));
            int[] bo = ints(m.get("build-offset"));
            if (bo != null) ar.buildOffset = bo;
            arenas.add(ar);
        }
    }

    /** 메뉴의 보스 버튼: 보스 입구(허브) 제단 앞으로 이동 */
    void enter(Player p) {
        Location l = arenas.isEmpty() ? null : arenas.get(0).hubReturn();
        if (l == null) {
            msg(p, "아직 열려 있는 보스 입구가 없습니다", NamedTextColor.RED);
            return;
        }
        p.teleport(l);
        msg(p, "보스 입구로 이동했습니다. 한가운데 제단을 우클릭하세요", NamedTextColor.GREEN);
    }

    /** 이 보스의 전투 섬 */
    Arena arenaOf(Def d) {
        for (Arena a : arenas) if (a.boss.equals(d.id())) return a;
        return null;
    }

    /** 허브(제단 주변)에 있는 사람들: 소환 때 함께 섬으로 간다 */
    List<Player> hubPlayers(Arena a) {
        List<Player> out = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!p.isDead() && p.getGameMode() != GameMode.SPECTATOR && a.inHub(p.getLocation())) out.add(p);
        }
        return out;
    }

    private boolean busy(Arena a) {
        return fights.containsKey(a) || pendings.containsKey(a) || startings.contains(a) || returning.contains(a);
    }

    /** 이 보스의 맵 중 지금 비어 있는 첫 번째 (모두 쓰는 중이면 null) */
    private Arena freeArena(Def d) {
        for (Arena a : arenas) if (a.boss.equals(d.id()) && a.center() != null && built(a) && !busy(a)) return a;
        return null;
    }

    /** config 에 build: 가 적힌 경기장 중 아직 안 지어진 것을 짓는다. 서버가 오래 멈추지 않게 한 곳씩 차례로:
     *  청크를 먼저 비동기로 불러 두고(없으면 만든다) 다 오면 한 번에 깔고, 40틱 뒤 다음 경기장으로 넘어간다 */
    private void autoBuild() {
        buildNext(new java.util.ArrayDeque<>(arenas.stream().filter(a -> a.build != null && a.world() != null).toList()));
    }

    private void buildNext(java.util.Deque<Arena> queue) {
        Arena a = queue.poll();
        if (a == null) return;
        Runnable next = () -> plugin.getServer().getScheduler().runTaskLater(plugin, () -> buildNext(queue), 40);
        java.io.File file = new java.io.File(plugin.getDataFolder(), "structures/" + a.build + ".json");
        if (!file.exists()) {
            plugin.getLogger().warning("경기장 구조물 파일이 없어 짓지 못했습니다: " + file.getPath());
            next.run();
            return;
        }
        World w = a.world();
        if (w.isChunkGenerated(a.cx >> 4, a.cz >> 4)) { // 평소 부팅: 가운데 청크 하나만 불러 지어져 있는지 본다
            w.getChunkAtAsync(a.cx >> 4, a.cz >> 4).whenComplete((c, ex) -> plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (ex == null && built(a)) next.run();
                else paste(a, file, next);
            }));
            return;
        }
        paste(a, file, next);
    }

    private void paste(Arena a, java.io.File file, Runnable next) {
        World w = a.world();
        int r = a.protect + 8;
        List<java.util.concurrent.CompletableFuture<org.bukkit.Chunk>> chunks = new ArrayList<>();
        for (int x = (a.cx - r) >> 4; x <= (a.cx + r) >> 4; x++) {
            for (int z = (a.cz - r) >> 4; z <= (a.cz + r) >> 4; z++) chunks.add(w.getChunkAtAsync(x, z, true));
        }
        java.util.concurrent.CompletableFuture.allOf(chunks.toArray(java.util.concurrent.CompletableFuture[]::new)).whenComplete((v, ex) ->
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    try {
                        if (ex != null) {
                            plugin.getLogger().warning("[보스 경기장] " + a.build + " 청크를 불러오지 못해 건너뜀: " + ex);
                        } else if (built(a) || busy(a)) {
                            return; // 이미 지어져 있다 (평소 부팅)
                        } else {
                            plugin.getLogger().info("[보스 경기장] " + a.boss + " 맵(" + a.cx + ", " + a.cy + ", " + a.cz + ")이 아직 없어 짓습니다 (청크 " + chunks.size() + "개)");
                            plugin.getLogger().info("[보스 경기장] " + plugin.paster().paste(file, a.buildOffset[0], a.buildOffset[1], a.buildOffset[2]));
                        }
                    } catch (Exception e) {
                        plugin.getLogger().severe("[보스 경기장] " + a.build + " 짓기 실패: " + e);
                    } finally {
                        next.run();
                    }
                }));
    }

    /** 이 맵이 월드에 실제로 지어져 있나 (복사본을 아직 안 지었으면 빈 하늘로 보내지 않게 건너뛴다) */
    private boolean built(Arena a) {
        World w = a.world();
        if (w == null || !w.isChunkGenerated(a.cx >> 4, a.cz >> 4)) return false;
        return !w.getBlockAt(a.cx, a.cy - 1, a.cz).getType().isAir() || !w.getBlockAt(a.cx, a.cy, a.cz).getType().isAir();
    }

    /** 관리자 점검: 불 보스 모델을 내 앞에 60초 동안 세워 본다 (연출 4가지가 번갈아 나온다) */
    void previewIgnis(Player p) {
        Location at = p.getLocation().add(p.getLocation().getDirection().setY(0).normalize().multiply(26));
        at.setY(p.getLocation().getY());
        at.setYaw(p.getLocation().getYaw() + 180f); // 나를 바라보게
        IgnisModel m = new IgnisModel(p.getWorld(), at);
        msg(p, "불 보스 모델 미리보기 (60초): " + m.debug(), NamedTextColor.GOLD);
        final int[] n = {0};
        final org.bukkit.scheduler.BukkitTask[] task = new org.bukkit.scheduler.BukkitTask[1];
        task[0] = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            n[0]++;
            m.update(at);
            if (n[0] % 60 == 20) m.tailSweep(40);
            if (n[0] % 60 == 40) m.stomp(30);
            if (n[0] % 60 == 0) m.roar(30);
            if (n[0] >= 600 || !p.isOnline()) {
                task[0].cancel();
                m.remove();
            }
        }, 1, 2);
    }

    boolean active(Fight f) {
        return f != null && fights.get(f.arena) == f;
    }

    private Fight fightForBoss(Entity e) {
        if (e == null) return null;
        for (Fight f : fights.values()) if (f.boss.equals(e.getUniqueId())) return f;
        return null;
    }

    private Fight fightForMinion(Entity e) {
        if (e == null) return null;
        for (Fight f : fights.values()) if (f.minions.contains(e.getUniqueId())) return f;
        return null;
    }

    /** 이 위치가 속한 맵의 전투 (margin 칸 여유) */
    private Fight fightAt(Location l, int margin) {
        for (Fight f : fights.values()) if (f.arena.inside(l, margin)) return f;
        return null;
    }

    private Arena arenaNear(Location l) {
        for (Arena a : arenas) if (a.insideProtect(l, 6) && !a.inHub(l)) return a;
        return null;
    }

    List<Arena> arenas() {
        return arenas;
    }

    /** 이 위치에서 가장 가까운(maxDist 칸 이내) 경기장 */
    Arena nearest(Location l, double maxDist) {
        Arena best = null;
        double bd = maxDist * maxDist;
        for (Arena a : arenas) {
            Location c = a.center();
            if (c == null || !c.getWorld().equals(l.getWorld())) continue;
            double d = c.distanceSquared(l);
            if (d <= bd) {
                bd = d;
                best = a;
            }
        }
        return best;
    }

    private Arena arenaAt(Location l, int margin) {
        for (Arena a : arenas) if (a.insideProtect(l, margin) || a.insideHubProtect(l, margin)) return a;
        return null;
    }

    // ------------------------------------------------------------ 상태

    private static final class AltarHolder implements InventoryHolder {
        Inventory inv;
        Arena arena;
        Def def;
        BossProgress.Tier tier = BossProgress.Tier.NORMAL;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private static final class Pending {
        UUID summoner;
        Arena arena;
        Def def;
        int left;
        BukkitTask task;
        /** 입장하기를 누를 때 미리 받아 둔 열쇠 (취소되면 돌려준다) */
        ItemStack key;
        BossProgress.Tier tier = BossProgress.Tier.NORMAL;
    }

    private static final class Paid {
        final List<ItemStack> items = new ArrayList<>();
        long money;
        /** 열쇠로 입장한 경우의 열쇠 (실패하면 그대로 돌려준다) */
        ItemStack key;
    }

    static final class Fight {
        UUID summoner;
        Arena arena;
        Def def;
        Location center;
        World world;
        UUID boss;
        /** 보상 받을 수 있는 등록 참여자 (최대 MAX_PARTICIPANTS). 시작할 때 구역에 있던 사람 + 중간에 합류한 사람, 4명까지.
         *  난이도도 이 인원수에 맞춰 계속 갱신된다 (한 명으로 시작해 나중에 합류해도 난이도를 피할 수 없다) */
        final Set<UUID> registered = new java.util.LinkedHashSet<>();
        int seconds, emptySeconds;
        boolean p66, p33, p50, ended;
        BossBar bar;
        BukkitTask task;
        Paid paid;
        final Map<UUID, Integer> present = new HashMap<>(), near = new HashMap<>();
        final Map<UUID, Double> dealt = new HashMap<>();
        final Set<UUID> viewers = new HashSet<>();
        final List<UUID> minions = new ArrayList<>();
        BossAnim model;
        /** 불 보스의 머리·목·꼬리 판정 상자(보이지 않는 슬라임)와 부위별 피해 배율 */
        final Map<String, org.bukkit.entity.Slime> hitboxes = new java.util.LinkedHashMap<>();
        final Map<UUID, Double> hitMult = new HashMap<>();
        BukkitTask modelTask;
        final Map<UUID, Integer> deaths = new HashMap<>();
        final Set<UUID> out = new HashSet<>();
        final Set<UUID> revive = new HashSet<>();
        /** 패턴이 띄운 소품(디스플레이)들: 끝날 때 모두 치운다 */
        final List<UUID> fx = new ArrayList<>();
        BossProgress.Tier tier = BossProgress.Tier.NORMAL;
        /** 난이도의 패턴 간격 배율을 반영한 '가상 시간'(초). 패턴 주기는 이 값으로 센다 */
        int vsec;
        boolean enraged;
        /** 패턴별 다시 쓸 수 있는 가상 시간(초)과, 패턴이 한꺼번에 겹치지 않게 하는 공통 간격 */
        final Map<String, Integer> nextAt = new HashMap<>();
        int gapUntil;
        /** 이동 불가·띄우기 패턴은 이 시각 전에는 시작하지 않는다 */
        int ccUntil;
        /** 사슬 결계의 봉인석(보이지 않는 슬라임): 모두 부수면 결계가 풀리고 보스가 weakUntil(초)까지 두 배 피해를 입는다 */
        final Map<UUID, Seal> seals = new HashMap<>();
        boolean wardBroken;
        int weakUntil;
        /** 나르가스(물 보스)의 페이즈·기믹 상태 */
        NargasPatterns.State ng;
        /** 이번 전투에서 보스(와 그 정령)에게 맞은 횟수 (노히트 판정) */
        final Map<UUID, Integer> hitsTaken = new HashMap<>();
        /** 사슬 레이저 동안 마녀가 전장 위로 물러나 있는 중 */
        boolean away;
        /** 마녀가 방금 쓴 스킬 (같은 것이 연달아 나오지 않게) */
        String lastPattern;
        /** 테라크의 단계(투척·발판·폭풍·핵 노출)와 솟은 발판 */
        TerrakPatterns.State tk;
    }

    /** 봉인석 하나: 남은 체력(보스 체력 기준 값), 겉모습(블록 표시) */
    static final class Seal {
        double left, max;
        UUID display;
    }

    private final WoodhavenPlugin plugin;
    final NamespacedKey minionKey;
    private final NamespacedKey bossKey, clearsKey, rewardDayKey, rewardPaidKey;
    private final Random random = new Random();
    /** 맵(경기장)마다 진행 중인 전투. 같은 보스의 맵이 여러 개라 동시에 여러 판이 돌 수 있다 */
    final Map<Arena, Fight> fights = new java.util.LinkedHashMap<>();
    /** 참여자를 섬으로 옮기는 중 (이동이 끝나기 전에 다른 소환을 막는다) */
    private final Set<Arena> startings = new HashSet<>();
    /** 승리 뒤 사람들을 입구로 돌려보내는 동안(8초)은 그 맵을 새 전투가 못 쓰게 잡아 둔다 */
    private final Set<Arena> returning = new HashSet<>();
    private final BossPatterns patterns;
    private final NargasPatterns nargas;
    private final TerrakPatterns terrak;
    /** 도전 석판 (나르가스 기록) */
    final ChallengeSlab slab;
    final BossProgress progress;
    final Enhance enhance;
    final PlacedTables tables;
    final ImgScreen img;
    private final Map<Arena, Pending> pendings = new HashMap<>();

    Boss(WoodhavenPlugin plugin) {
        this.plugin = plugin;
        bossKey = new NamespacedKey(plugin, "boss");
        minionKey = new NamespacedKey(plugin, "boss_minion");
        clearsKey = new NamespacedKey(plugin, "boss_clears");
        rewardDayKey = new NamespacedKey(plugin, "boss_reward_day");
        rewardPaidKey = new NamespacedKey(plugin, "boss_reward_paid");
        patterns = new BossPatterns(this, plugin);
        nargas = new NargasPatterns(this, plugin);
        terrak = new TerrakPatterns(this, plugin);
        slab = new ChallengeSlab(plugin);
        img = new ImgScreen(plugin);
        progress = new BossProgress(plugin, this);
        enhance = new Enhance(plugin, this);
        tables = new PlacedTables(plugin, this);
        loadArenas();
        plugin.getServer().getScheduler().runTaskLater(plugin, this::autoBuild, 60);
    }

    private boolean isBoss(Entity e) {
        return e != null && e.getPersistentDataContainer().has(bossKey, PersistentDataType.BYTE);
    }

    /** 총·무기 스킬이 맞힐 수 있는 보스전 대상 (보스 몸, 정령, 생명 열매·감옥 열쇠) */
    boolean isFightTarget(Entity e) {
        return isBoss(e) || isMinion(e);
    }

    private boolean isMinion(Entity e) {
        return e != null && e.getPersistentDataContainer().has(minionKey, PersistentDataType.BYTE);
    }

    static void msg(Player p, String text, NamedTextColor color) {
        p.sendMessage(Component.text("[보스] ", NamedTextColor.GOLD).append(Component.text(text, color)));
    }

    static String num(long v) {
        return String.format("%,d", v);
    }

    private static boolean bypass(Player p) {
        return p.hasPermission("woodhaven.admin") && p.getGameMode() == GameMode.CREATIVE;
    }

    // ------------------------------------------------------------ 재료 확인·지불

    private int count(Player p, Predicate<ItemStack> match) {
        int n = 0;
        for (ItemStack it : p.getInventory().getStorageContents()) {
            if (it != null && !it.isEmpty() && Stackables.plain(it) && match.test(it)) n += it.getAmount();
        }
        return n;
    }

    private BigDecimal balance(Player p) {
        try {
            return Economy.getMoneyExact(p.getUniqueId());
        } catch (Exception e) {
            return BigDecimal.ZERO;
        }
    }

    /** 열쇠 재료 개수: 보통 x1, 어려움 x1.5, 지옥 x2 (돈은 x1·x2·x3 그대로) */
    static int materialAmount(Cost c, int tier) {
        double m = tier >= 3 ? 2.0 : tier == 2 ? 1.5 : 1.0;
        return (int) Math.round(c.amount() * m);
    }

    List<String> missing(Player p, Def d, int mult) {
        List<String> out = new ArrayList<>();
        for (Cost c : d.costs()) {
            int need = materialAmount(c, mult);
            int have = count(p, c.match());
            if (have < need) out.add(c.label() + " " + (need - have) + "개 부족");
        }
        long money = d.costMoney() * mult;
        if (balance(p).compareTo(BigDecimal.valueOf(money)) < 0) out.add("돈 " + num(money) + "원 필요");
        return out;
    }

    private Paid pay(Player p, Def d, int mult) {
        if (!missing(p, d, mult).isEmpty()) return null;
        Paid paid = new Paid();
        for (Cost c : d.costs()) {
            int left = materialAmount(c, mult);
            var inv = p.getInventory();
            for (int i = 0; i < inv.getStorageContents().length && left > 0; i++) {
                ItemStack it = inv.getItem(i);
                if (it == null || it.isEmpty() || !Stackables.plain(it) || !c.match().test(it)) continue;
                int take = Math.min(left, it.getAmount());
                ItemStack part = it.clone();
                part.setAmount(take);
                paid.items.add(part);
                if (take == it.getAmount()) inv.setItem(i, null);
                else {
                    it.setAmount(it.getAmount() - take);
                    inv.setItem(i, it);
                }
                left -= take;
            }
        }
        long money = d.costMoney() * mult;
        try {
            Economy.subtract(p.getUniqueId(), BigDecimal.valueOf(money));
            paid.money = money;
        } catch (Exception e) {
            give(p, paid.items, 1.0);
            return null;
        }
        return paid;
    }

    /** 열쇠 제작대용: 재료와 돈을 mult 배로 내기 */
    boolean payCosts(Player p, Def d, int mult) {
        return pay(p, d, mult) != null;
    }

    int countPlain(Player p, Predicate<ItemStack> match) {
        return count(p, match);
    }

    BigDecimal balanceOf(Player p) {
        return balance(p);
    }

    /**
     * 낸 재료를 fraction 만큼 돌려준다. 같은 종류는 합친 뒤에 내림해서(여러 스택에 나눠 냈어도 손해가 없게) 준다.
     * 인벤토리가 가득하면 발밑에 떨어뜨린다
     */
    private void give(Player p, List<ItemStack> items, double fraction) {
        Map<Material, Integer> total = new java.util.EnumMap<>(Material.class);
        for (ItemStack it : items) total.merge(it.getType(), it.getAmount(), Integer::sum);
        total.forEach((m, amount) -> {
            int left = (int) Math.floor(amount * fraction);
            while (left > 0) {
                ItemStack back = new ItemStack(m, Math.min(left, m.getMaxStackSize()));
                left -= back.getAmount();
                p.getInventory().addItem(back).values().forEach(r -> p.getWorld().dropItemNaturally(p.getLocation(), r));
            }
        });
    }

    // ------------------------------------------------------------ 제단 (진짜 블록) 과 소환 창

    /** 제단 블록 우클릭: 그 경기장 보스의 소환 창. 창 디자인은 나중에 이미지로 바꿀 수 있게 이 한 곳에 모아 둔다 */
    @EventHandler(priority = EventPriority.HIGH)
    public void onAltarClick(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getClickedBlock() == null) return;
        Block b = e.getClickedBlock();
        for (Arena a : arenas) {
            if (a.isAltar(b)) {
                e.setUseInteractedBlock(Event.Result.DENY); // 마법부여대 기본 창 대신
                e.setUseItemInHand(Event.Result.DENY);
                openSelect(e.getPlayer(), a);
                return;
            }
        }
    }

    void openAltar(Player p, Arena a) {
        openAltar(p, a, DEFS.get(a.boss));
    }

    void openAltar(Player p, Arena a, Def d) {
        if (d == null) return;
        openAltar(p, a, d, progress.recommendedTier(p, d));
    }

    void openAltar(Player p, Arena a, Def d, BossProgress.Tier tier) {
        if (d == null) return;
        AltarHolder h = new AltarHolder();
        h.arena = a;
        h.def = d;
        h.tier = tier;
        Inventory inv = Bukkit.createInventory(h, 27, Component.text(d.name() + "의 제단 · " + tier.label, tier.color));
        h.inv = inv;
        for (int i = 0; i < 27; i++) inv.setItem(i, Gui.pane(Material.BLACK_STAINED_GLASS_PANE));
        List<String> about = new ArrayList<>(d.about());
        about.add(0, "입장하는 사람 혼자 던전으로 이동해 싸웁니다 (파티 입장은 아직 없어요)");
        inv.setItem(4, Gui.icon(d.icon(), d.name(), NamedTextColor.GOLD, about.toArray(String[]::new)));
        // 난이도 단계 선택
        Material[] tierIcons = {Material.GREEN_CONCRETE, Material.ORANGE_CONCRETE, Material.RED_CONCRETE};
        for (BossProgress.Tier t : BossProgress.Tier.values()) {
            String lock = progress.lockReason(p, d, t.id);
            List<String> lore = new ArrayList<>();
            lore.add("보스 체력 (1인당) " + num((long) t.hpFor(d.id())));
            lore.add("보스 피해 x" + t.dmg + " · 패턴 간격 x" + t.interval);
            lore.add("죽음 허용 " + t.maxDeaths + "번 (1인당)");
            if (t.enrageSec > 0) lore.add("!" + (t.enrageSec / 60) + "분이 지나면 보스가 격노합니다");
            lore.add(lock != null ? "-잠김: " + lock : (t == tier ? "+선택됨" : "!클릭해서 선택"));
            inv.setItem(9 + t.id, Gui.icon(lock != null ? Material.BARRIER : tierIcons[t.id - 1],
                    (t == tier ? "▶ " : "") + t.label, t.color, lore.toArray(String[]::new)));
        }
        // 필요한 열쇠
        String keyId = BossProgress.keyId(d.id(), tier.id);
        int have = progress.countCustom(p, keyId);
        inv.setItem(14, Gui.model(Material.TRIAL_KEY, keyId, "필요한 열쇠: " + d.name() + " [" + tier.label + "]", tier.color,
                (have > 0 ? "+" : "-") + "보유 " + have + "개",
                have > 0 ? "입장하면 보스가 나타나는 순간 1개 쓰입니다" : "열쇠 제작대에서 만들 수 있어요",
                "보스전에 실패하면 열쇠를 돌려받아요"));
        String lockNow = progress.lockReason(p, d, tier.id);
        boolean full = freeArena(d) == null; // 이 보스의 맵이 모두 사용 중
        boolean ok = lockNow == null && have > 0 && !full;
        inv.setItem(16, full
                ? Gui.icon(Material.BARRIER, "지금은 입장할 수 없어요", NamedTextColor.RED, "이 보스의 전투방이 모두 사용 중이에요. 잠시 뒤에 다시 와 주세요")
                : lockNow != null ? Gui.icon(Material.BARRIER, "입장할 수 없어요", NamedTextColor.RED, "-" + lockNow)
                : !ok ? Gui.icon(Material.BARRIER, "열쇠가 없어요", NamedTextColor.RED, "열쇠 제작대에서 열쇠를 만들어 오세요")
                : Gui.icon(Material.EMERALD, "입장하기", NamedTextColor.GREEN,
                        "누르면 나 혼자 비어 있는 전투방으로 이동합니다",
                        COUNTDOWN + "초 뒤에 방 한가운데에 보스가 나타납니다",
                        "열쇠는 보스가 나타나는 순간 1개 쓰이고, 그 전에 취소되면 돌려받아요"));
        p.openInventory(inv);
    }

    // ------------------------------------------------------------ 보스 고르는 창 (이미지 UI)

    /** 제단 창에 나오는 보스 순서 (boss_ui.py 의 카드 순서와 같다). 아직 정의가 없는 보스는 "준비 중" */
    private static final List<String> ORDER = List.of("root_guardian", "frost_giant", "moon_witch", "fire_drake", "abyss_nargas", "sand_terrak");
    private static final List<String> ORDER_NAMES = List.of("고목의 수호자", "서리 거인", "달빛 마녀", "용암 군주 이그니스", "심해의 군주 나르가스", "모래 신전의 정령 테라크");
    private static final net.kyori.adventure.key.Key UI_FONT = net.kyori.adventure.key.Key.key("woodhaven", "boss_ui");

    private static final class SelectHolder implements InventoryHolder {
        Inventory inv;
        Arena arena;
        int sel;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    /** 제단 우클릭: 리소스팩이 있으면 그림 창(카드 3장), 없으면 바로 소환 확인창 */
    void openSelect(Player p, Arena a) {
        if (plugin.menu == null || !plugin.menu.hasPack(p)) {
            openAltar(p, a);
            return;
        }
        openSelect(p, a, Math.max(0, ORDER.indexOf(a.boss)));
    }

    private void openSelect(Player p, Arena a, int sel) {
        SelectHolder h = new SelectHolder();
        h.arena = a;
        h.sel = sel;
        Component title = Component.text("" + (char) (0xE010 + sel), NamedTextColor.WHITE).font(UI_FONT);
        Inventory inv = Bukkit.createInventory(h, 54, title);
        h.inv = inv;
        // 카드 4장(2x2) = 왼쪽 열 0~3 / 오른쪽 열 5~8, 위 줄 1~2 / 아래 줄 3~4. 그림 아래에 가려져 있고 마우스를 올리면 설명만 나온다.
        // 보스가 4개를 넘으면 2쪽 이상: 쪽마다 4장, 오른쪽 위 "다음 쪽" 칸(7번)으로 넘긴다
        final int page = sel / 4;
        for (int k = page * 4; k < Math.min(ORDER.size(), page * 4 + 4); k++) {
            Def d = DEFS.get(ORDER.get(k));
            List<String> lore = new ArrayList<>();
            if (d == null) {
                lore.add("아직 준비 중인 보스예요");
            } else {
                lore.addAll(d.about());
                StringBuilder cost = new StringBuilder("재료:");
                for (Cost c : d.costs()) cost.append(" ").append(c.label()).append(" ").append(c.amount()).append(",");
                lore.add(cost + " 돈 " + num(d.costMoney()) + "원");
            }
            ItemStack tip = Gui.hidden(ORDER_NAMES.get(k), NamedTextColor.WHITE, lore.toArray(String[]::new));
            int idx = k % 4, row0 = 1 + (idx / 2) * 2, col0 = idx % 2 == 0 ? 0 : 5; // 2x2: 카드 하나 = 열 4 x 줄 2
            for (int r = 0; r < 2; r++) for (int c = 0; c < 4; c++) inv.setItem((row0 + r) * 9 + col0 + c, tip);
        }
        boolean ready = DEFS.containsKey(ORDER.get(sel));
        for (int c = 0; c < 6; c++) {
            inv.setItem(45 + c, Gui.hidden("선택한 보스: " + ORDER_NAMES.get(sel), NamedTextColor.WHITE));
        }
        ItemStack go = Gui.hidden(ready ? "입장하기" : "준비 중", ready ? NamedTextColor.GREEN : NamedTextColor.GRAY,
                ready ? new String[]{"누르면 재료를 확인하는 창이 열립니다"} : new String[]{"아직 입장할 수 없는 보스예요"});
        for (int c = 6; c < 9; c++) inv.setItem(45 + c, go);
        inv.setItem(8, Gui.hidden("닫기", NamedTextColor.GRAY));
        if (ORDER.size() > 4) inv.setItem(7, Gui.hidden(page == 0 ? "다음 쪽 (다음 보스)" : "이전 쪽", NamedTextColor.WHITE));
        p.openInventory(inv);
        hideBelow(p);
    }

    /** 그림 창 아래의 내 인벤토리 칸을 화면에서만 비운다 (Menu 와 같은 방식, 진짜 인벤토리는 그대로) */
    private void hideBelow(Player p) {
        if (p.getOpenInventory().getTopInventory().getHolder() instanceof SelectHolder) FakeInventory.hidePlayerSlots(p, 54);
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (p.isOnline() && p.getOpenInventory().getTopInventory().getHolder() instanceof SelectHolder) {
                FakeInventory.hidePlayerSlots(p, 54);
            }
        });
    }

    @EventHandler
    public void onSelectClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof SelectHolder h)) return;
        e.setCancelled(true);
        if (e.getWhoClicked() instanceof Player hp) hideBelow(hp);
        if (e.getClickedInventory() != e.getView().getTopInventory() || !(e.getWhoClicked() instanceof Player p)) return;
        int slot = e.getRawSlot(), r = slot / 9, c = slot % 9;
        if (slot == 8) {
            plugin.getServer().getScheduler().runTask(plugin, () -> p.closeInventory());
        } else if (slot == 7 && ORDER.size() > 4) {
            final int to = h.sel / 4 == 0 ? 4 : 0;
            plugin.getServer().getScheduler().runTask(plugin, () -> openSelect(p, h.arena, to));
        } else if (r >= 1 && r <= 4 && c != 4) {
            int k = ((r - 1) / 2) * 2 + (c >= 5 ? 1 : 0) + (h.sel / 4) * 4;
            if (k >= ORDER.size()) return;
            if (!DEFS.containsKey(ORDER.get(k))) {
                msg(p, ORDER_NAMES.get(k) + "은(는) 아직 준비 중이에요", NamedTextColor.YELLOW);
            } else if (k != h.sel) {
                plugin.getServer().getScheduler().runTask(plugin, () -> openSelect(p, h.arena, k));
            }
        } else if (r == 5 && c >= 6) {
            if (DEFS.containsKey(ORDER.get(h.sel))) {
                plugin.getServer().getScheduler().runTask(plugin, () -> openAltar(p, h.arena, DEFS.get(ORDER.get(h.sel))));
            } else {
                msg(p, "아직 입장할 수 없는 보스예요", NamedTextColor.YELLOW);
            }
        }
    }

    @EventHandler
    public void onSelectDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof SelectHolder) e.setCancelled(true);
    }

    @EventHandler
    public void onSelectClose(org.bukkit.event.inventory.InventoryCloseEvent e) {
        if (e.getInventory().getHolder() instanceof SelectHolder && e.getPlayer() instanceof Player p) {
            plugin.getServer().getScheduler().runTask(plugin, () -> FakeInventory.restore(p));
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof AltarHolder h)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != e.getView().getTopInventory() || !(e.getWhoClicked() instanceof Player p)) return;
        int slot = e.getRawSlot();
        if (slot >= 10 && slot <= 12) {
            BossProgress.Tier picked = BossProgress.Tier.of(slot - 9);
            plugin.getServer().getScheduler().runTask(plugin, () -> openAltar(p, h.arena, h.def, picked));
        } else if (slot == 16) {
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                p.closeInventory();
                startCountdown(p, h.arena, h.def, h.tier);
            });
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof AltarHolder) e.setCancelled(true);
    }

    // ------------------------------------------------------------ 소환 (카운트다운)

    List<Player> inArena(Arena a) {
        List<Player> out = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!p.isDead() && p.getGameMode() != GameMode.SPECTATOR && a.inside(p.getLocation(), 0)) out.add(p);
        }
        return out;
    }

    /** 입장하기: 열쇠를 미리 받아 두고, 입구 제단 주변의 사람들이 지금 바로 전투방으로 이동한다. 도착하면 방 안에서 카운트다운이 시작된다 */
    private void startCountdown(Player p, Arena hubArena, Def d, BossProgress.Tier tier) {
        if (d == null) return;
        if (arenaOf(d) == null || arenaOf(d).center() == null) {
            msg(p, "이 보스의 전투방이 아직 준비되지 않았습니다", NamedTextColor.RED);
            return;
        }
        Arena a = freeArena(d);
        if (a == null) {
            msg(p, "이 보스의 전투방이 모두 사용 중이에요. 잠시 뒤에 다시 와 주세요", NamedTextColor.YELLOW);
            return;
        }
        String lock = progress.lockReason(p, d, tier.id);
        if (lock != null) {
            msg(p, lock, NamedTextColor.RED);
            return;
        }
        List<Player> go = new ArrayList<>(List.of(p)); // 파티 시스템이 생기기 전까지는 입장하는 사람 혼자 이동한다
        if (!a.inHub(p.getLocation())) {
            msg(p, "입구 제단 주변에 있어야 입장할 수 있어요", NamedTextColor.YELLOW);
            return;
        }
        ItemStack key = progress.takeCustom(p, BossProgress.keyId(d.id(), tier.id), 1);
        if (key == null) {
            msg(p, "열쇠가 없어요. 열쇠 제작대에서 만들어 오세요", NamedTextColor.RED);
            return;
        }
        Location entry = a.center().add(0, 1, 11);
        entry.setYaw(180);
        startings.add(a);
        List<java.util.concurrent.CompletableFuture<Boolean>> moves = new ArrayList<>();
        for (Player m : go) moves.add(m.teleportAsync(entry));
        java.util.concurrent.CompletableFuture.allOf(moves.toArray(java.util.concurrent.CompletableFuture[]::new)).whenComplete((v, ex) ->
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    startings.remove(a);
                    boolean ok = ex == null && p.isOnline();
                    for (var m : moves) ok &= m.isDone() && !m.isCompletedExceptionally() && Boolean.TRUE.equals(m.getNow(false));
                    if (!ok) {
                        for (Player m : go) if (m.isOnline() && a.insideProtect(m.getLocation(), 6)) m.teleport(a.hubReturn());
                        returnKey(p.getUniqueId(), key);
                        msg(p, "전투방으로 이동하지 못해 입장이 취소됐습니다 (열쇠는 돌려드렸어요)", NamedTextColor.RED);
                        return;
                    }
                    Pending pe = new Pending();
                    pe.summoner = p.getUniqueId();
                    pe.arena = a;
                    pe.def = d;
                    pe.tier = tier;
                    pe.key = key;
                    pe.left = COUNTDOWN;
                    pe.task = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> tickPending(a), 20, 20);
                    pendings.put(a, pe);
                    for (Player in : inArena(a)) {
                        in.sendMessage(Component.text("[보스] ", NamedTextColor.GOLD)
                                .append(Component.text(p.getName() + " 님이 " + d.name() + " [" + tier.label + "]의 방에 입장했습니다! " + COUNTDOWN
                                        + "초 뒤에 한가운데에 보스가 나타납니다. 준비하세요", NamedTextColor.YELLOW)));
                    }
                }));
    }

    /** 미리 받아 둔 열쇠를 돌려준다 (접속 중이 아니면 기록만 남긴다) */
    private void returnKey(UUID owner, ItemStack key) {
        if (key == null) return;
        Player o = Bukkit.getPlayer(owner);
        if (o == null) {
            saveRefund(owner, key);
            return;
        }
        o.getInventory().addItem(key).values().forEach(r -> o.getWorld().dropItemNaturally(o.getLocation(), r));
    }

    private java.io.File refundFile() {
        return new java.io.File(plugin.getDataFolder(), "boss_refunds.yml");
    }

    /** 접속해 있지 않은 사람의 열쇠 환급: 파일에 적어 두었다가 다음 접속 때 돌려준다 */
    private void saveRefund(UUID owner, ItemStack key) {
        var y = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(refundFile());
        List<ItemStack> list = new ArrayList<>();
        var cur = y.getList(owner.toString());
        if (cur != null) for (Object o : cur) if (o instanceof ItemStack s) list.add(s);
        list.add(key);
        y.set(owner.toString(), list);
        try {
            y.save(refundFile());
        } catch (java.io.IOException ex) {
            plugin.getLogger().warning("보스 열쇠 환급 기록 실패 " + owner + ": " + ex);
        }
    }

    @EventHandler
    public void onJoinRefund(org.bukkit.event.player.PlayerJoinEvent e) {
        Player p = e.getPlayer();
        var y = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(refundFile());
        var cur = y.getList(p.getUniqueId().toString());
        if (cur == null || cur.isEmpty()) return;
        for (Object o : cur) {
            if (o instanceof ItemStack s) p.getInventory().addItem(s).values().forEach(r -> p.getWorld().dropItemNaturally(p.getLocation(), r));
        }
        y.set(p.getUniqueId().toString(), null);
        try {
            y.save(refundFile());
        } catch (java.io.IOException ex) {
            plugin.getLogger().warning("보스 열쇠 환급 기록 정리 실패 " + p.getUniqueId() + ": " + ex);
        }
        msg(p, "이전 보스전에서 돌려받지 못한 열쇠를 돌려드렸어요", NamedTextColor.YELLOW);
    }

    /** /포기: 보스전(또는 시작 전 카운트다운) 중에 스스로 나간다. 전투 중에는 열쇠가 돌아오지 않고 이번 판에는 다시 못 들어온다 */
    void giveUp(Player p) {
        UUID id = p.getUniqueId();
        Fight f = fightAt(p.getLocation(), 0);
        if (f != null && !f.ended && f.registered.contains(id) && !f.out.contains(id)) {
            f.out.add(id);
            p.teleport(f.arena.hubReturn());
            boolean back = false;
            if (id.equals(f.summoner) && f.paid != null && f.paid.key != null) { // 입장한 사람이 포기하면 열쇠를 돌려준다
                returnKey(id, f.paid.key);
                f.paid.key = null;
                back = true;
            }
            msg(p, "보스전을 포기하고 입구로 돌아왔어요" + (back ? " (열쇠는 돌려드렸어요)" : "") + " (이번 판에는 다시 들어갈 수 없어요)", NamedTextColor.YELLOW);
            if (f.out.containsAll(f.registered)) { // 모두 포기하면 보스가 물러난다
                f.paid = null;
                fail(f, "모두 포기해서 보스가 물러났습니다", 0);
            }
            return;
        }
        Arena pa = arenaNear(p.getLocation());
        Pending pe = pa == null ? null : pendings.get(pa);
        if (pe != null) {
            if (pe.summoner.equals(id)) {
                cancelPending(pe.arena, true);
                msg(p, "입장을 취소했어요. 열쇠를 돌려드렸어요", NamedTextColor.YELLOW);
            } else {
                p.teleport(pe.arena.hubReturn());
                msg(p, "입구로 돌아왔어요", NamedTextColor.YELLOW);
            }
            return;
        }
        msg(p, "지금은 포기할 보스전이 없어요", NamedTextColor.GRAY);
    }

    /** toHub: 방 안에 있는 사람들을 입구로 돌려보낸다 (전투가 시작되는 경우에는 false) */
    private void cancelPending(Arena a, boolean toHub) {
        Pending pe = pendings.get(a);
        if (pe == null) return;
        pe.task.cancel();
        pendings.remove(a);
        if (pe.key != null) {
            returnKey(pe.summoner, pe.key);
            pe.key = null;
        }
        if (toHub) returnToHub(pe.arena, 0);
    }

    private void tickPending(Arena a) {
        Pending pe = pendings.get(a);
        if (pe == null) return;
        Player s = Bukkit.getPlayer(pe.summoner);
        if (s == null || !s.isOnline()) {
            cancelPending(a, true);
            return;
        }
        pe.left--;
        List<Player> in = inArena(pe.arena);
        for (Player p : in) {
            p.sendActionBar(Component.text("보스 등장까지 " + Math.max(0, pe.left) + "초  ·  입장 " + in.size() + "명", NamedTextColor.YELLOW));
        }
        if (pe.left > 0) return;
        ItemStack key = pe.key;
        pe.key = null;
        cancelPending(a, false);
        if (in.isEmpty() || !in.contains(s)) {
            returnKey(pe.summoner, key);
            msg(s, "입장한 사람이 방 안에 있어야 해요. 취소됐습니다 (열쇠는 돌려드렸어요)", NamedTextColor.YELLOW);
            returnToHub(pe.arena, 0);
            return;
        }
        Paid paid = new Paid();
        paid.key = key;
        try {
            beginFight(s, pe.arena, pe.def, in, paid, pe.tier);
        } catch (RuntimeException ex) {
            plugin.getLogger().severe("보스 생성 실패: " + ex);
            Fight cf = fights.get(pe.arena);
            if (cf != null) cleanup(cf);
            returnKey(pe.summoner, key);
            returnToHub(pe.arena, 0);
            msg(s, "보스를 불러오지 못했어요. 열쇠는 돌려드렸습니다", NamedTextColor.RED);
        }
    }

    // ------------------------------------------------------------ 전투

    /** 관리자 시험용: 재료 없이, 가까운 경기장(없으면 지금 서 있는 곳을 임시 경기장으로)에서 시작 */
    void force(Player admin) {
        force(admin, null, 1);
    }

    void force(Player admin, String id, int tierId) {
        Def d = id == null ? ROOT : DEFS.getOrDefault(id, ROOT);
        if (arenaOf(d) == null) {
            msg(admin, "이 보스의 전투 섬이 등록되어 있지 않습니다 (config.yml boss.arenas)", NamedTextColor.RED);
            return;
        }
        Arena a = freeArena(d);
        if (a == null) {
            msg(admin, "이 보스의 전투방이 모두 사용 중입니다 (/wh boss stop 으로 중단)", NamedTextColor.YELLOW);
            return;
        }
        List<Player> in = List.of(admin);
        start(admin, a, d, in, null, BossProgress.Tier.of(tierId));
    }

    static final String PATTERN_NAMES = "thorn cross seed spore leap fruit spin cage spear shackle breath donut donut2 chain warm meteor slam chains cfield(마녀) fireshot volley erupt fmeteor barrage lavachain (이그니스) ncannon nvortex nsummon nshield nthunder ncage nclones nreflect ntide nheart (나르가스) tthrow tceil tsweep tquake tpit tcover tbeam triver tprison tsandlings tcollapse trise tstorm tcore tphase2 tphase3 tmirror (테라크)";

    /** 관리자 시험용: 진행 중인 보스전에서 패턴 하나를 바로 쓴다 (체력 구간과 상관없이). 모르는 이름이면 false */
    boolean runPattern(Player admin, String name) {
        Fight f = fightAt(admin.getLocation(), 6);
        if (f == null && !fights.isEmpty()) f = fights.values().iterator().next();
        if (f == null || f.ended || !(Bukkit.getEntity(f.boss) instanceof Mob b) || b.isDead()) return false;
        List<Player> in = inArena(f.arena);
        if (in.isEmpty()) return false;
        switch (name) {
            case "thorn" -> patterns.thornLine(f, b, in);
            case "cross" -> patterns.thornCross(f, b);
            case "seed" -> patterns.seedBomb(f, b, in);
            case "spore" -> patterns.spore(f, b, in);
            case "leap" -> patterns.leap(f, b, in);
            case "fruit" -> patterns.fruits(f, b);
            case "spin" -> patterns.spin(f, b);
            case "cage" -> patterns.cage(f, b, in);
            case "spear" -> patterns.iceSpears(f, b, in);
            case "shackle" -> patterns.shackle(f, b, in);
            case "breath" -> patterns.breath(f, b, in);
            case "donut" -> patterns.donut(f, b, true);
            case "donut2" -> patterns.donut(f, b, false);
            case "chain" -> patterns.chain(f, b);
            case "warm" -> patterns.warmth(f, b);
            case "meteor" -> patterns.meteors(f, b, in);
            case "slam" -> slam(f, b, in.get(0));
            case "chains" -> patterns.chainLasers(f, b, in);
            case "cfield" -> patterns.chainField(f, b, in);
            case "fireshot" -> patterns.fireShot(f, b, in);
            case "volley" -> patterns.fireVolley(f, b, in);
            case "erupt" -> patterns.lavaEruption(f, b, in, 4);
            case "fmeteor" -> patterns.meteorFall(f, b, in);
            case "barrage" -> patterns.fireBarrage(f, b, in);
            case "lavachain" -> patterns.lavaChain(f, b, in);
            default -> { // 나르가스: ncannon nvortex nsummon nshield nthunder ncage nclones nreflect ntide nheart / 테라크: tthrow tceil trise tstorm tcore
                if (f.def == TERRAK) return name.startsWith("t") && terrak.force(f, b, in, name.substring(1));
                return f.def == NARGAS && name.startsWith("n") && nargas.force(f, b, in, name.substring(1));
            }
        }
        return true;
    }

    /** 참여자를 전투 섬으로 옮기고, 모두 도착하면 전투를 시작한다. 하나라도 실패하면 모두 입구로 되돌리고 재료를 돌려준다 */
    private void start(Player summoner, Arena a, Def d, List<Player> participants, Paid paid, BossProgress.Tier tier) {
        Location entry = a.center().add(0, 1, 11);
        entry.setYaw(180);
        List<Player> go = new ArrayList<>(participants);
        if (!go.contains(summoner)) go.add(summoner);
        startings.add(a);
        List<java.util.concurrent.CompletableFuture<Boolean>> moves = new ArrayList<>();
        for (Player p : go) moves.add(p.teleportAsync(entry));
        java.util.concurrent.CompletableFuture.allOf(moves.toArray(java.util.concurrent.CompletableFuture[]::new)).whenComplete((v, ex) ->
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    startings.remove(a);
                    boolean ok = ex == null && summoner.isOnline();
                    for (var m : moves) ok &= m.isDone() && !m.isCompletedExceptionally() && Boolean.TRUE.equals(m.getNow(false));
                    if (!ok) {
                        for (Player p : go) if (p.isOnline() && a.insideProtect(p.getLocation(), 6)) p.teleport(a.hubReturn());
                        refund(summoner, paid);
                        msg(summoner, "섬으로 이동하지 못해 소환이 취소됐습니다. 재료는 돌려드렸어요", NamedTextColor.RED);
                        return;
                    }
                    List<Player> arrived = new ArrayList<>();
                    for (Player p : go) if (p.isOnline() && !p.isDead()) arrived.add(p);
                    beginFight(summoner, a, d, arrived, paid, tier);
                }));
    }

    private void refund(Player s, Paid paid) {
        if (paid == null) return;
        if (paid.money > 0) {
            try {
                Economy.add(s.getUniqueId(), BigDecimal.valueOf(paid.money));
            } catch (Exception e) {
                plugin.getLogger().warning("보스 환급 실패 " + s.getUniqueId() + " " + paid.money + "원: " + e);
            }
        }
        give(s, paid.items, 1.0);
    }

    /** 섬에 남아 있는 사람을 입구로 돌려보낸다 (delayTicks 0 이면 지금 바로, 서버가 꺼질 때도 쓴다) */
    private void returnToHub(Arena a, long delayTicks) {
        Runnable r = () -> {
            Fight cur = fights.get(a);
            Location hub = a.hubReturn();
            if (hub == null) return;
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (!a.insideProtect(p.getLocation(), 6)) continue;
                if (cur != null && cur.arena == a && cur.registered.contains(p.getUniqueId())) continue; // 새 전투 참여자
                p.teleport(hub);
            }
        };
        if (delayTicks <= 0) {
            r.run();
            return;
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (a.insideProtect(p.getLocation(), 6)) {
                p.sendMessage(Component.text("[보스] ", NamedTextColor.GOLD)
                        .append(Component.text((delayTicks / 20) + "초 뒤에 보스 입구로 돌아갑니다", NamedTextColor.YELLOW)));
            }
        }
        returning.add(a);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            try {
                r.run();
            } finally {
                returning.remove(a);
            }
        }, delayTicks);
    }

    /** 섬 밖 허공으로 떨어진 사람: 부활 횟수가 남았으면 섬 입구로, 아니면(또는 참여자가 아니면) 보스 입구로 */
    private void rescue(Fight f, Player p) {
        p.setFallDistance(0);
        UUID id = p.getUniqueId();
        if (!f.registered.contains(id) || f.out.contains(id)) {
            p.teleport(f.arena.hubReturn());
            return;
        }
        int n = f.deaths.merge(id, 1, Integer::sum);
        if (n <= f.tier.maxDeaths) {
            Location l = f.center.clone().add(0, 1, 11);
            l.setYaw(180);
            p.teleport(l);
            p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 60, 4, false, false));
            int left = f.tier.maxDeaths - n;
            msg(p, "섬 아래로 떨어졌습니다! 남은 부활 " + left + "번", left == 0 ? NamedTextColor.RED : NamedTextColor.YELLOW);
        } else {
            f.out.add(id);
            p.teleport(f.arena.hubReturn());
            msg(p, "쓰러진 횟수를 모두 썼습니다. 이번 보스전에는 더 들어갈 수 없어요", NamedTextColor.RED);
        }
    }

    /** 서버가 꺼진 사이 섬에 남은 사람이 접속하면(전투가 없으면) 입구로 보낸다 */
    @EventHandler
    public void onJoin(org.bukkit.event.player.PlayerJoinEvent e) {
        Player p = e.getPlayer();
        for (Arena a : arenas) {
            if (!a.insideProtect(p.getLocation(), 6) || a.inHub(p.getLocation())) continue;
            Fight f = fights.get(a);
            if (f != null && f.arena == a && f.registered.contains(p.getUniqueId()) && !f.out.contains(p.getUniqueId())) return;
            Location hub = a.hubReturn();
            if (hub != null) plugin.getServer().getScheduler().runTask(plugin, () -> p.teleport(hub));
            return;
        }
    }

    private void beginFight(Player summoner, Arena a, Def d, List<Player> participants, Paid paid, BossProgress.Tier tier) {
        Location center = a.center();
        World w = center.getWorld();
        Location at = center.clone().add(0, 1, 0); // 전투방 한가운데 바닥 (지붕이 있어서 가장 높은 블록을 찾으면 안 된다)
        Mob r = spawnBody(d, w, at);
        Fight f = new Fight();
        f.summoner = summoner.getUniqueId();
        f.arena = a;
        f.def = d;
        f.center = center.clone();
        f.world = w;
        f.boss = r.getUniqueId();
        if (d == FROST || d == ROOT || d == WITCH || d == FIRE || d == NARGAS || d == TERRAK) { // 보이지 않는 몸 위에 3D 모델을 얹는다
            r.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, PotionEffect.INFINITE_DURATION, 0, false, false));
            f.model = d == NARGAS ? new NargasModel(w, r.getLocation()) : d == FIRE ? new IgnisModel(w, r.getLocation())
                    : new BossModel(w, r.getLocation(), d == FROST ? "frost" : d == WITCH ? "witch" : d == TERRAK ? "terrak" : "root");
            if (d == FIRE) spawnIgnisHitboxes(f, w, r.getLocation());
            f.modelTask = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> tickModel(f), 1, 2);
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> { // 점검 로그: 보스 몸은 안 보이는데 모델이 안 뜨는 경우를 찾기 위해
                Entity be = Bukkit.getEntity(f.boss);
                plugin.getLogger().info("[보스 모델] " + f.def.name() + " " + (f.model == null ? "모델 없음" : f.model.debug())
                        + " / 보스 몸 위치 " + (be == null ? "-" : be.getLocation().getBlockX() + "," + be.getLocation().getBlockY() + "," + be.getLocation().getBlockZ()));
            }, 60);
        }
        for (Player p : participants) {
            if (f.registered.size() < MAX_PARTICIPANTS) f.registered.add(p.getUniqueId());
        }
        if (f.registered.isEmpty()) f.registered.add(summoner.getUniqueId());
        f.paid = paid;
        f.tier = tier;
        if (d == TERRAK) terrak.begin(f);
        r.customName(Component.text(d.name() + " [" + tier.label + "]", colorOf(d)));
        f.bar = BossBar.bossBar(Component.text(d.name() + " [" + tier.label + "]", tier.color), 1f, BossBar.Color.GREEN, BossBar.Overlay.NOTCHED_10);
        fights.put(a, f);
        for (Player p : participants) {
            p.showTitle(Title.title(Component.text(d.name() + " [" + tier.label + "]", tier.color),
                    Component.text("함께 쓰러뜨리세요! (참여 " + f.registered.size() + "명)", NamedTextColor.YELLOW)));
            p.playSound(p.getLocation(), d == NARGAS ? Sound.ENTITY_ELDER_GUARDIAN_CURSE : d == FROST || d == FIRE || d == TERRAK ? Sound.ENTITY_WARDEN_ROAR : d == WITCH ? Sound.ENTITY_EVOKER_PREPARE_SUMMON : Sound.ENTITY_RAVAGER_ROAR, 1f, 0.7f);
        }
        f.task = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> tickFight(f), 20, 20);
    }

    /** 보스의 몸: 고목의 수호자는 파괴수, 서리 거인은 크게 키운 철 골렘(돌 거인) */
    private Mob spawnBody(Def d, World w, Location at) {
        if (d == NARGAS) return w.spawn(at, org.bukkit.entity.ElderGuardian.class, b -> setupBody(b, d)); // 임시 몸: 크게 키운 엘더 가디언 (AI 없이 패턴으로만 움직인다)
        if (d == WITCH) return w.spawn(at, org.bukkit.entity.Witch.class, b -> setupBody(b, d)); // 크게 키운 마녀 (AI 없이 패턴과 순간이동으로만 움직인다)
        return w.spawn(at, org.bukkit.entity.IronGolem.class, b -> setupBody(b, d)); // 고목·서리는 보이지 않는 철 골렘 몸 + 3D 모델
    }

    private void setupBody(Mob b, Def d) {
        b.customName(Component.text(d.name(), colorOf(d)));
        b.setCustomNameVisible(true);
        b.setPersistent(false);
        b.setRemoveWhenFarAway(false);
        b.getAttribute(Attribute.MAX_HEALTH).setBaseValue(BASE_HEALTH);
        b.setHealth(BASE_HEALTH);
        b.getAttribute(Attribute.KNOCKBACK_RESISTANCE).setBaseValue(1.0);
        b.getAttribute(Attribute.FOLLOW_RANGE).setBaseValue(48);
        if (b instanceof Ravager r) r.setCanJoinRaid(false);
        if (b instanceof org.bukkit.entity.Witch wi) {
            wi.setCanJoinRaid(false);
            wi.setAI(false); // 스스로 움직이거나 물약을 던지지 않는다. 피해는 전부 패턴이 준다
            var sc = wi.getAttribute(Attribute.SCALE);
            if (sc != null) sc.setBaseValue(3.0);
        }
        if (b instanceof org.bukkit.entity.Guardian gd) {
            gd.setAI(false); // 스스로 움직이거나 광선을 쏘지 않는다. 피해는 전부 패턴이 준다
            gd.setGravity(false);
            var sc = gd.getAttribute(Attribute.SCALE);
            if (sc != null) sc.setBaseValue(3.5);
        }
        if (b instanceof org.bukkit.entity.IronGolem g) {
            g.setPlayerCreated(false);
            var scale = g.getAttribute(Attribute.SCALE);
            if (scale != null) scale.setBaseValue(d == FIRE ? 1.9 : d == TERRAK ? 3.3 // 테라크: 모델 키 약 8.9칸 (31.6픽셀 x 4.5배)
                    : BossModel.heightOf(d == ROOT ? "root" : "frost") * BossModel.scaleOf(d == ROOT ? "root" : "frost") / 2.7); // 모델 키(블록 x 배율)에 맞춘다
            if (d == TERRAK) { // 떠 있는 보스: 스스로 걷거나 때리지 않는다. 움직임과 피해는 모두 패턴이 준다
                g.setAI(false);
                g.setGravity(false);
                g.setCollidable(false); // 사람에게 밀려 자리를 벗어나지 않게
            }
            var dmg = g.getAttribute(Attribute.ATTACK_DAMAGE);
            if (dmg != null) dmg.setBaseValue(d == FROST || d == FIRE ? 14 : 12);
            var spd = g.getAttribute(Attribute.MOVEMENT_SPEED);
            if (spd != null && d == ROOT) spd.setBaseValue(0.16); // 고목은 느리게 (철 골렘 기본 0.25)
        }
        b.getPersistentDataContainer().set(bossKey, PersistentDataType.BYTE, (byte) 1);
    }

    private void tickModel(Fight f) {
        if (f.ended || f.model == null) return;
        if (Bukkit.getEntity(f.boss) instanceof Mob b && !b.isDead()) {
            f.model.update(b.getLocation());
            if (f.model instanceof IgnisModel im) followIgnisHitboxes(f, im);
        }
    }

    /** 부위 이름, 피벗에서 떨어진 점(모델 단위), 슬라임 크기, 피해 배율 (머리는 약점) */
    private static final Object[][] IGNIS_BOXES = {
            {"head", 0f, 2.5f, 7f, 4, 1.0}, {"neck_3", 0f, 0.5f, 3.5f, 3, 1.0}, {"neck_2", 0f, 0.5f, 3f, 3, 1.0},
            {"tail_3", 0f, 0f, -2.5f, 3, 1.0}, {"tail_5", 0f, 0f, -2.5f, 3, 1.0}, {"tail_7", 0f, 0f, -2.5f, 3, 1.0}};

    /** 이그니스는 몸 어디를 맞혀도 총의 헤드샷 판정(추가 피해와 띠링 소리)이 난다: 보스 본체와 판정 상자 모두 */
    boolean alwaysHeadshot(Entity e) {
        if (e == null) return false;
        for (Fight f : fights.values()) {
            if (f.def != FIRE) continue;
            if (f.boss.equals(e.getUniqueId()) || f.hitMult.containsKey(e.getUniqueId())) return true;
        }
        return false;
    }

    private void spawnIgnisHitboxes(Fight f, World w, Location at) {
        for (Object[] b : IGNIS_BOXES) {
            org.bukkit.entity.Slime s = w.spawn(at, org.bukkit.entity.Slime.class, m -> {
                m.setSize((Integer) b[4]);
                m.setAI(false);
                m.setInvisible(true);
                m.setSilent(true);
                m.setPersistent(false);
                m.setRemoveWhenFarAway(false);
                m.setGravity(false);
                m.setCollidable(false);
                m.getAttribute(Attribute.MAX_HEALTH).setBaseValue(1000);
                m.setHealth(1000);
                m.getPersistentDataContainer().set(minionKey, PersistentDataType.BYTE, (byte) 1);
            });
            f.minions.add(s.getUniqueId());
            f.hitboxes.put((String) b[0], s);
            f.hitMult.put(s.getUniqueId(), (Double) b[5]);
        }
    }

    private void followIgnisHitboxes(Fight f, IgnisModel im) {
        for (Object[] b : IGNIS_BOXES) {
            org.bukkit.entity.Slime s = f.hitboxes.get((String) b[0]);
            if (s == null || s.isDead()) continue;
            Location l = im.anchor((String) b[0], (Float) b[1], (Float) b[2], (Float) b[3]);
            if (l != null) s.teleport(l.subtract(0, s.getHeight() / 2.0, 0));
        }
    }

    /** 판정 상자(머리·목·꼬리)를 맞추면 피해를 보스 본체에 (부위 배율로) 전달한다. 상자 자체는 다치지 않는다 */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onIgnisHitbox(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof org.bukkit.entity.Slime hs)) return;
        Fight hf = null;
        for (Fight x : fights.values()) if (x.hitMult.containsKey(hs.getUniqueId())) hf = x;
        if (hf == null) return;
        e.setCancelled(true);
        if (!(e instanceof EntityDamageByEntityEvent be) || hf.ended) return;
        if (Bukkit.getEntity(hf.boss) instanceof org.bukkit.entity.LivingEntity lb && !lb.isDead()) {
            lb.damage(e.getDamage() * hf.hitMult.get(hs.getUniqueId()), be.getDamager());
            hs.getWorld().spawnParticle(org.bukkit.Particle.CRIT, hs.getLocation().add(0, hs.getHeight() / 2, 0), 6, 0.3, 0.3, 0.3, 0.1);
            if (hf.def == TERRAK) terrak.coreHit(hf, hs); // 테라크 가슴 핵
        }
    }

    private void tickFight(Fight f) {
        if (!active(f) || f.ended) return;
        Entity be = Bukkit.getEntity(f.boss);
        if (!(be instanceof Mob b) || b.isDead()) {
            fail(f, "보스가 사라졌습니다", 0.5);
            return;
        }
        f.seconds++;
        if (f.tier.enrageSec > 0 && f.seconds >= f.tier.enrageSec && !f.enraged) {
            f.enraged = true;
            announce(f, "보스가 격노했습니다! 받는 피해가 크게 늘어납니다", NamedTextColor.RED);
        }
        // 다른 월드로 넘어갔다면(포털 등) 되돌린다
        if (!b.getWorld().equals(f.world)) b.teleport(f.center.clone().add(4, 0, 0));
        for (Player p : new ArrayList<>(Bukkit.getOnlinePlayers())) {
            if (f.arena.fellBelow(p.getLocation())) rescue(f, p);
        }
        List<Player> in = inArena(f.arena);
        for (Player p : new ArrayList<>(in)) { // 죽음 횟수를 다 쓴 사람은 이 판에 다시 들어올 수 없다
            if (!f.out.contains(p.getUniqueId())) continue;
            in.remove(p);
            msg(p, "이번 보스전에서는 " + f.tier.maxDeaths + "번 다 쓰러져서 더 들어갈 수 없습니다", NamedTextColor.RED);
            p.teleport(f.arena.hubReturn());
        }
        // 보스바: 경기장 안의 사람에게만
        Set<UUID> now = new HashSet<>();
        for (Player p : in) {
            now.add(p.getUniqueId());
            if (p.isGliding() && noGlideHere(p)) p.setGliding(false); // 활강 중에 들어왔으면 멈춘다
            // 자리가 남아 있으면 중간에 합류한 사람도 등록 (최대 4명, 난이도도 함께 올라간다)
            if (f.registered.size() < MAX_PARTICIPANTS && f.registered.add(p.getUniqueId())) {
                msg(p, "전투에 합류했습니다! (참여 " + f.registered.size() + "명)", NamedTextColor.YELLOW);
            }
            if (f.viewers.add(p.getUniqueId())) p.showBossBar(f.bar);
            f.present.merge(p.getUniqueId(), 1, Integer::sum);
            if (p.getLocation().distanceSquared(b.getLocation()) <= 16.0 * 16.0) f.near.merge(p.getUniqueId(), 1, Integer::sum);
        }
        for (UUID id : new ArrayList<>(f.viewers)) {
            if (!now.contains(id)) {
                Player p = Bukkit.getPlayer(id);
                if (p != null) p.hideBossBar(f.bar);
                f.viewers.remove(id);
            }
        }
        double max = b.getAttribute(Attribute.MAX_HEALTH).getValue();
        double hp = b.getHealth() / max;
        f.bar.progress((float) Math.max(0, Math.min(1, hp)));
        f.bar.color(hp > 0.66 ? BossBar.Color.GREEN : hp > 0.33 ? BossBar.Color.YELLOW : BossBar.Color.RED);
        // 막대 이름에 체력 숫자: 실제 체력(800)이 아니라 참여 인원을 반영한 유효 체력으로 보여 준다
        long totalHp = Math.round(f.tier.hpFor(f.def.id()) * Math.max(1, f.registered.size()));
        long curHp = Math.max(0, Math.round(Math.max(0, Math.min(1, hp)) * totalHp));
        f.bar.name(Component.text(f.def.name() + " [" + f.tier.label + "]  " + num(curHp) + " / " + num(totalHp), f.tier.color));

        f.emptySeconds = in.isEmpty() ? f.emptySeconds + 1 : 0;
        if (f.emptySeconds >= EMPTY_FAIL_SECONDS) {
            fail(f, "경기장에 아무도 없어서 보스가 물러났습니다", 0.5);
            return;
        }
        if (f.seconds >= MAX_SECONDS) {
            fail(f, "시간이 다 되어 보스가 물러났습니다", 0.5);
            return;
        }
        // 경기장을 벗어나면 되돌린다
        double lim = f.arena.radius + 6;
        if (b.getLocation().distanceSquared(f.center) > lim * lim) {
            b.teleport(f.center.clone().add(4, 0, 0));
        }
        // 가장 가까운 플레이어를 노린다 (주민 같은 것에 한눈팔지 않게)
        if (!in.isEmpty() && !(b.getTarget() instanceof Player)) {
            in.stream().min(Comparator.comparingDouble(p -> p.getLocation().distanceSquared(b.getLocation()))).ifPresent(b::setTarget);
        }
        if ((f.def == WITCH || f.def == NARGAS) && !in.isEmpty()) { // AI 가 없는 마녀·나르가스는 가장 가까운 사람 쪽을 바라본다 (모델이 몸 방향을 따라간다)
            in.stream().min(Comparator.comparingDouble(p -> p.getLocation().distanceSquared(b.getLocation())))
                    .ifPresent(p -> b.lookAt(p.getEyeLocation()));
        }
        int target = (int) (f.seconds / f.tier.interval);
        while (f.vsec < target) { // 난이도가 높을수록 같은 패턴이 더 자주 돈다 (건너뛰는 초가 없게 하나씩 센다)
            f.vsec++;
            if (f.def == FIRE) firePatterns(f, b, in, hp, f.vsec);
            else if (f.def == NARGAS) nargas.tick(f, b, in, hp);
            else if (f.def == TERRAK) terrak.tick(f, b, in, hp);
            else if (f.def == FROST) frostPatterns(f, b, in, hp, f.vsec);
            else if (f.def == WITCH) moonPatterns(f, b, in, hp, f.vsec);
            else rootPatterns(f, b, in, hp, f.vsec);
        }
    }

    /** 패턴 간 최소 간격(가상 초): 한 패턴이 시작되면 이 시간 동안 다른 패턴은 시작하지 않는다 */
    private static final int PATTERN_GAP = 2;

    /** 패턴별 쿨타임: 가상 시간 기준이라 난이도가 높을수록 실제로는 더 짧다. first = 처음 쓸 수 있는 시각 */
    private boolean ready(Fight f, String id, int cooldown, int first) {
        return ready(f, id, cooldown, first, CC_NONE);
    }

    /** cc: 이동 불가·띄우기 패턴의 종류. 이런 패턴끼리는 붙지 않게, 하나가 시작되면 일정 시간 다른 것이 못 시작하고,
     *  누가 속박되어 있는 동안에도 시작하지 않는다 (한 번에 이동 불가나 띄우기가 몰려 오지 않게) */
    private boolean ready(Fight f, String id, int cooldown, int first, int cc) {
        if (f.vsec < f.nextAt.getOrDefault(id, first) || f.vsec < f.gapUntil) return false;
        if (cc != CC_NONE && (f.vsec < f.ccUntil || patterns.anyLocked(f))) return false;
        f.nextAt.put(id, f.vsec + cooldown);
        f.gapUntil = f.vsec + PATTERN_GAP;
        if (cc != CC_NONE) f.ccUntil = f.vsec + (cc == CC_LOCK ? CC_GAP_LOCK : CC_GAP_KNOCK);
        return true;
    }

    private static final int CC_NONE = 0, CC_KNOCK = 1, CC_LOCK = 2;
    /** 띄우기·밀치기 패턴 뒤 / 속박 패턴 뒤에 다른 이동 불가·띄우기 패턴이 시작하기까지 걸리는 가상 시간(초) */
    private static final int CC_GAP_KNOCK = 4, CC_GAP_LOCK = 8;

    // ------------------------------------------------------------ 불 보스(이그니스) 패턴

    private void firePatterns(Fight f, Mob b, List<Player> in, double hp, int s) {
        if (in.isEmpty()) return;
        // 투사체(불덩이)와 위치 공격만. 처음부터: 불덩이 연사, 불꽃 산탄, 용암 분출(3곳, 66% 이하 4곳). 66% 이하: 운석 낙하. 33% 이하: 분출·운석이 더 자주. 격노(300초): 불덩이 난사, 용암 분출 연쇄(각 한 번)
        if (ready(f, "fireshot", 11, 3, CC_NONE)) {
            if (f.model != null) f.model.roar(24);
            patterns.fireShot(f, b, in);
        }
        if (ready(f, "volley", 16, 9, CC_NONE)) {
            if (f.model != null) f.model.roar(24);
            patterns.fireVolley(f, b, in);
        }
        if (ready(f, "erupt", hp <= 0.33 ? 14 : 20, 8, CC_NONE)) {
            if (f.model != null) f.model.stomp(30);
            patterns.lavaEruption(f, b, in, hp <= 0.66 ? 4 : 3);
        }
        if (hp <= 0.66 && ready(f, "fmeteor", hp <= 0.33 ? 16 : 24, 12, CC_NONE)) {
            if (f.model != null) f.model.roar(30);
            patterns.meteorFall(f, b, in);
        }
        if (f.enraged && ready(f, "barrage", 999999, 0, CC_NONE)) {
            if (f.model != null) f.model.roar(40);
            patterns.fireBarrage(f, b, in);
        }
        if (f.enraged && ready(f, "lavachain", 999999, 0, CC_NONE)) {
            if (f.model != null) f.model.roar(30);
            patterns.lavaChain(f, b, in);
        }
    }

    // ------------------------------------------------------------ 달빛 마녀 패턴

    private void moonPatterns(Fight f, Mob b, List<Player> in, double hp, int s) {
        if (in.isEmpty()) return;
        // 마녀 스킬 7가지: 처음부터 독 물약·초승달 베기·달빛 낙하, 66% 이하에서 사슬 레이저·별똥별·달빛 속박, 33% 이하에서 결계 전장.
        // (빗자루 돌진·순간이동·어둠 안개·저주 낙인은 쓰지 않는다. 코드는 남겨 두었다)
        // 한꺼번에 몰아 쓰고 한참 쉬지 않도록: 쿨타임이 찬 스킬 중 하나를 무작위로(방금 쓴 것은 피해서) 골라 하나씩 쓰고, 쓴 뒤 짧은 간격만 둔다.
        // 체력이 낮을수록 쿨타임과 간격이 줄어 더 자주 나온다
        double fast = hp <= 0.33 ? 0.7 : hp <= 0.66 ? 0.85 : 1.0;
        List<String> pool = new ArrayList<>(List.of("potions", "crescent", "moonfall"));
        if (hp <= 0.66) pool.addAll(List.of("chains", "starfall", "moonbind"));
        if (hp <= 0.33) pool.add("cfield");
        java.util.Collections.shuffle(pool, random);
        if (pool.size() > 1) pool.remove(f.lastPattern);
        for (String id : pool) {
            boolean ok = switch (id) {
                case "potions" -> ready(f, id, (int) (14 * fast), 3);
                case "crescent" -> ready(f, id, (int) (12 * fast), 3);
                case "moonfall" -> ready(f, id, (int) (13 * fast), 3, CC_KNOCK);
                case "chains" -> ready(f, id, (int) (32 * fast), 6);
                case "starfall" -> ready(f, id, (int) (18 * fast), 8);
                case "moonbind" -> ready(f, id, (int) (28 * fast), 10, CC_LOCK);
                default -> ready(f, id, (int) (38 * fast), 6); // cfield
            };
            if (!ok) continue;
            f.lastPattern = id;
            if (f.model != null) f.model.cast(10); // 시전 모션 0.5초 (예전 1.2초): 경고 시간은 그대로
            switch (id) {
                case "potions" -> patterns.potions(f, b, in);
                case "crescent" -> patterns.crescent(f, b, in);
                case "moonfall" -> patterns.moonfall(f, b, in);
                case "chains" -> patterns.chainLasers(f, b, in);
                case "starfall" -> patterns.starfall(f, b);
                case "moonbind" -> patterns.moonBind(f, b, in);
                default -> patterns.chainField(f, b, in);
            }
            f.gapUntil = Math.max(f.gapUntil, f.vsec + Math.max(3, (int) Math.round(5 * fast))); // 긴 패턴이 정한 간격은 그대로 둔다
            break;
        }
    }

    private void rootPatterns(Fight f, Mob b, List<Player> in, double hp, int s) {
        if (!in.isEmpty()) {
            // 위에 적힌 것이 먼저 정해진다. 속박(감옥)은 우선순위가 가장 낮고 쿨타임이 길다
            if (ready(f, "slam", 12, 6, CC_KNOCK)) slam(f, b, in.get(random.nextInt(in.size())));
            if (hp > 0.33) {
                if (ready(f, "thorn", 14, 2, CC_KNOCK)) patterns.thornLine(f, b, in);
            } else if (ready(f, "cross", 16, 3)) {
                patterns.thornCross(f, b);
            }
            if (ready(f, "seed", 18, 10, CC_KNOCK)) patterns.seedBomb(f, b, in);
            if (hp <= 0.66) {
                if (ready(f, "spore", 16, 9)) patterns.spore(f, b, in);
                if (ready(f, "leap", 20, 13, CC_KNOCK)) patterns.leap(f, b, in);
                // 생명 열매(고목 회복 패턴)는 뺐다
            }
            if (hp <= 0.33) {
                if (ready(f, "spin", 24, 5, CC_KNOCK)) patterns.spin(f, b);
                if (ready(f, "cage", 30, 12, CC_LOCK)) patterns.cage(f, b, in);
            }
        }
        if (hp <= 0.66 && !f.p66) {
            f.p66 = true;
            summonMinions(f, b);
        }
        if (hp <= 0.33 && !f.p33) {
            f.p33 = true;
            summonMinions(f, b);
        }
    }

    // ------------------------------------------------------------ 서리 거인 패턴

    private void frostPatterns(Fight f, Mob b, List<Player> in, double hp, int s) {
        b.getWorld().spawnParticle(Particle.SNOWFLAKE, b.getLocation().add(0, 2.5, 0), 14, 1.3, 1.6, 1.3, 0.02);
        if (!in.isEmpty()) {
            if (hp > 0.66) {
                if (ready(f, "icicle", 7, 7)) icicles(f, b, in);
                if (ready(f, "zone", 10, 4)) frostZone(f, b, in);
                if (ready(f, "spear", 13, 6, CC_KNOCK)) patterns.iceSpears(f, b, in);
            } else {
                if (ready(f, "icicle", 9, 9)) icicles(f, b, in);
                if (ready(f, "breath", 12, 5)) patterns.breath(f, b, in);
                if (ready(f, "meteor", hp > 0.33 ? 18 : 13, 7, CC_KNOCK)) patterns.meteors(f, b, in); // 66% 이하부터, 분노 구간에서는 더 자주
                if (hp > 0.33) {
                    if (ready(f, "zone", 14, 4)) frostZone(f, b, in);
                    if (ready(f, "donut", 15, 9, CC_KNOCK)) patterns.donut(f, b, (s / 15) % 2 == 0);
                    if (ready(f, "shackle", 28, 11, CC_LOCK)) patterns.shackle(f, b, in);
                } else {
                    if (ready(f, "chain", 16, 9, CC_KNOCK)) patterns.chain(f, b);
                    if (ready(f, "warm", 26, 2)) patterns.warmth(f, b);
                }
            }
        }
        if (hp <= 0.66 && !f.p66) {
            f.p66 = true;
            summonFrostMinions(f, b);
        }
        if (hp <= 0.33 && !f.p33) {
            f.p33 = true;
            summonFrostMinions(f, b);
        }
    }

    void announce(Fight f, String text, NamedTextColor color) {
        for (Player p : inArena(f.arena)) {
            p.sendMessage(Component.text("[보스] ", NamedTextColor.GOLD).append(Component.text(text, color)));
        }
    }

    /** 경고 원 (파랑): spot 에 반지름 r, 30틱 동안 두 번 그린다 */
    void telegraph(Location spot, double r, org.bukkit.Color color) {
        telegraph(spot, r, color, 30);
    }

    /** 경고 원: 0.5초 간격으로 ticks 동안 계속 그린다 (속박 패턴은 2초라 40틱) */
    void telegraph(Location spot, double r, org.bukkit.Color color, int ticks) {
        World w = spot.getWorld();
        for (int step = 0; step * 10 < ticks; step++) {
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                int n = (int) Math.max(24, r * 8);
                for (int a = 0; a < n; a++) {
                    double ang = a * 2 * Math.PI / n;
                    w.spawnParticle(Particle.DUST, spot.clone().add(Math.cos(ang) * r, 0.1, Math.sin(ang) * r), 1, 0, 0, 0, 0,
                            new Particle.DustOptions(color, 1.4f));
                }
            }, step * 10L);
        }
    }

    void freeze(Player p, int slowTicks, int slowLevel, int freezeTicks) {
        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, slowTicks, slowLevel));
        p.setFreezeTicks(Math.max(p.getFreezeTicks(), freezeTicks));
    }

    /** 얼음 파편: 최대 3명의 발밑에 경고 원이 뜨고, 1.5초 뒤 솟아오른다 */
    private void icicles(Fight f, Mob b, List<Player> in) {
        List<Player> pool = new ArrayList<>(in);
        java.util.Collections.shuffle(pool, random);
        if (f.model != null) f.model.cast(24);
        for (Player target : pool.subList(0, Math.min(3, pool.size()))) {
            Location spot = target.getLocation().clone();
            target.sendActionBar(Component.text("발밑에 얼음이 맺힙니다! 피하세요!", NamedTextColor.AQUA));
            telegraph(spot, 2.5, org.bukkit.Color.AQUA);
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                if (!active(f) || f.ended || b.isDead()) return;
                spot.getWorld().spawnParticle(Particle.SNOWFLAKE, spot, 60, 1.2, 1.5, 1.2, 0.1);
                spot.getWorld().spawnParticle(Particle.BLOCK, spot, 40, 1.2, 0.6, 1.2, Material.ICE.createBlockData());
                spot.getWorld().playSound(spot, Sound.BLOCK_GLASS_BREAK, 1.2f, 0.6f);
                patterns.ring(f, spot, "ice_spear", 2.3f, 1.8, 6, -12, 34);
                patterns.ring(f, spot, "ice_spear", 3.0f, 0, 1, 0, 34);
                for (Player p : inArena(f.arena)) {
                    Location pl = p.getLocation();
                    if (Math.abs(pl.getY() - spot.getY()) <= 3 && pl.distanceSquared(spot) <= 2.5 * 2.5) {
                        p.damage(8, b);
                        freeze(p, 80, 2, 140);
                    }
                }
            }, 30);
        }
    }

    /** 서리 장판: 경고 뒤 8초 동안 지속. 안에 있으면 느려지고 얼어붙는다 */
    private void frostZone(Fight f, Mob b, List<Player> in) {
        Location spot = in.isEmpty() ? b.getLocation().clone()
                : in.get(random.nextInt(in.size())).getLocation().clone();
        telegraph(spot, 4, org.bukkit.Color.fromRGB(120, 200, 255));
        announce(f, "바닥이 얼어붙기 시작합니다! 장판 밖으로 벗어나세요", NamedTextColor.AQUA);
        patterns.pad(f, spot, "frost_ground", 4.4f, 30, 170);
        if (f.model != null) f.model.cast(24);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!active(f) || f.ended) return;
            final int[] left = {16};
            final BukkitTask[] task = new BukkitTask[1];
            task[0] = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
                if (!active(f) || f.ended || left[0]-- <= 0) {
                    task[0].cancel();
                    return;
                }
                World w = spot.getWorld();
                w.spawnParticle(Particle.SNOWFLAKE, spot.clone().add(0, 0.3, 0), 40, 3.5, 0.2, 3.5, 0.01);
                for (Player p : inArena(f.arena)) {
                    Location pl = p.getLocation();
                    if (Math.abs(pl.getY() - spot.getY()) <= 3 && pl.distanceSquared(spot) <= 16.0) {
                        freeze(p, 30, 1, 100);
                        p.damage(1.5);
                    }
                }
            }, 0, 10);
        }, 30);
    }

    /** 체력 66%·33%에 서리 정령(스트레이) 2마리 */
    private void summonFrostMinions(Fight f, Mob b) {
        announce(f, "거인이 서리 정령들을 불러냈습니다!", NamedTextColor.AQUA);
        for (int i = 0; i < 2; i++) {
            Location at = b.getLocation().add(random.nextInt(9) - 4, 0, random.nextInt(9) - 4);
            at.setY(b.getLocation().getY());
            org.bukkit.entity.Stray s = at.getWorld().spawn(at, org.bukkit.entity.Stray.class, m -> {
                m.customName(Component.text("서리 정령", NamedTextColor.AQUA));
                m.setCustomNameVisible(true);
                m.setPersistent(false);
                m.setRemoveWhenFarAway(false);
                m.getAttribute(Attribute.MAX_HEALTH).setBaseValue(16);
                m.setHealth(16);
                m.getPersistentDataContainer().set(minionKey, PersistentDataType.BYTE, (byte) 1);
            });
            f.minions.add(s.getUniqueId());
        }
    }

    /** 내려찍기: 표시된 자리에서 1.5초 뒤 충격파. 피하면 맞지 않는다 */
    private void slam(Fight f, Mob b, Player target) {
        Location spot = target.getLocation().clone();
        World w = spot.getWorld();
        if (f.model != null) f.model.windup(30);
        target.sendActionBar(Component.text("발밑이 흔들립니다! 피하세요!", NamedTextColor.RED));
        for (int step = 0; step < 3; step++) {
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                for (int a = 0; a < 24; a++) {
                    double ang = a * Math.PI / 12;
                    w.spawnParticle(Particle.DUST, spot.clone().add(Math.cos(ang) * 4, 0.1, Math.sin(ang) * 4), 1, 0, 0, 0, 0,
                            new Particle.DustOptions(org.bukkit.Color.RED, 1.4f));
                }
            }, step * 10L);
        }
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!active(f) || f.ended || b.isDead()) return;
            w.spawnParticle(Particle.EXPLOSION, spot, 3, 1.5, 0.2, 1.5, 0);
            w.playSound(spot, Sound.ENTITY_GENERIC_EXPLODE, 1f, 0.8f);
            patterns.ring(f, spot, "thorn_root", 2.3f, 3.4, 8, 0, 34);
            for (Player p : inArena(f.arena)) {
                Location pl = p.getLocation();
                if (Math.abs(pl.getY() - spot.getY()) <= 3 && pl.distanceSquared(spot) <= 16.0) { // 경고 원(반지름 4) 안
                    p.damage(10, b);
                    p.setVelocity(p.getVelocity().add(new Vector(0, 0.8, 0)));
                }
            }
        }, 30);
    }

    /** 체력 66%·33%에 새싹 정령 3마리 */
    private void summonMinions(Fight f, Mob b) {
        if (f.model != null) f.model.cast(30);
        for (Player p : inArena(f.arena)) {
            p.sendMessage(Component.text("[보스] ", NamedTextColor.GOLD)
                    .append(Component.text("수호자가 새싹 정령들을 불러냈습니다!", NamedTextColor.GREEN)));
        }
        for (int i = 0; i < 3; i++) {
            Location at = b.getLocation().add(random.nextInt(7) - 3, 0, random.nextInt(7) - 3);
            at.setY(b.getLocation().getY());
            Zombie z = at.getWorld().spawn(at, Zombie.class, m -> {
                m.setBaby();
                m.customName(Component.text("새싹 정령", NamedTextColor.GREEN));
                m.setCustomNameVisible(true);
                m.setPersistent(false);
                m.setRemoveWhenFarAway(false);
                m.setShouldBurnInDay(false);
                m.getAttribute(Attribute.MAX_HEALTH).setBaseValue(12);
                m.setHealth(12);
                m.getPersistentDataContainer().set(minionKey, PersistentDataType.BYTE, (byte) 1);
            });
            f.minions.add(z.getUniqueId());
        }
    }

    // ------------------------------------------------------------ 끝

    private void cleanup(Fight f) {
        f.ended = true;
        if (f.task != null) f.task.cancel();
        if (f.modelTask != null) f.modelTask.cancel();
        if (f.def == NARGAS && f.ng != null) nargas.finish(f, Bukkit.getEntity(f.boss) instanceof Mob nb && nb.isDead() ? nb.getLocation() : null);
        if (f.def == TERRAK) terrak.finish(f); // 솟은 발판(진짜 블록)을 바로 거둔다
        if (f.model != null) f.model.remove();
        Entity be = Bukkit.getEntity(f.boss);
        if (be != null) be.remove();
        for (UUID id : f.minions) {
            Entity m = Bukkit.getEntity(id);
            if (m != null) m.remove();
        }
        for (UUID id : f.fx) {
            Entity m = Bukkit.getEntity(id);
            if (m != null) m.remove();
        }
        f.fx.clear();
        patterns.endFight(f);
        for (UUID id : f.viewers) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) p.hideBossBar(f.bar);
        }
        f.viewers.clear();
        if (fights.get(f.arena) == f) fights.remove(f.arena);
    }

    /** 실패·중단: 보스를 치우고 낸 재료와 돈을 fraction 만큼 소환자에게 돌려준다 */
    private void fail(Fight f, String reason, double fraction) {
        if (f == null || f.ended) return;
        List<Player> in = inArena(f.arena);
        cleanup(f);
        for (Player p : in) {
            p.sendMessage(Component.text("[보스] ", NamedTextColor.GOLD).append(Component.text(reason + ".", NamedTextColor.RED)));
        }
        returnToHub(f.arena, 0);
        if (f.paid == null) return;
        if (f.paid.key != null) { // 열쇠로 입장한 경우: 실패하면 열쇠를 그대로 돌려준다
            returnKey(f.summoner, f.paid.key);
            Player ks = Bukkit.getPlayer(f.summoner);
            if (ks != null) msg(ks, "열쇠를 돌려드렸어요. 다시 도전해 보세요", NamedTextColor.YELLOW);
            return;
        }
        long money = Math.round(f.paid.money * fraction);
        if (money > 0) { // 돈은 접속 중이 아니어도 돌려줄 수 있다
            try {
                Economy.add(f.summoner, BigDecimal.valueOf(money));
            } catch (Exception e) {
                plugin.getLogger().warning("보스 실패 환급 실패 " + f.summoner + " " + money + "원: " + e);
            }
        }
        Player s = Bukkit.getPlayer(f.summoner);
        if (s != null) {
            give(s, f.paid.items, fraction);
            msg(s, "재료와 돈의 " + Math.round(fraction * 100) + "%를 돌려드렸어요. 다시 도전해 보세요", NamedTextColor.YELLOW);
        } else {
            // 시제품의 한계: 접속을 끊은 사람에게는 아이템을 못 돌려준다 (돈만 환급). 기록만 남긴다
            plugin.getLogger().warning("보스 환급: 소환자가 오프라인이라 재료는 돌려주지 못함 " + f.summoner);
        }
    }

    private void win(Fight f) {
        if (f == null || f.ended) return;
        Def d = f.def;
        int total = Math.max(1, f.seconds);
        double dealtSum = f.dealt.values().stream().mapToDouble(Double::doubleValue).sum();
        List<Player> winners = new ArrayList<>();
        for (UUID id : f.registered) { // 보상은 등록된 참여자(최대 4명)만
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            boolean stayed = f.present.getOrDefault(id, 0) >= total * 0.5; // 전투의 절반 이상 구역에 있었고
            boolean hit = dealtSum > 0 && f.dealt.getOrDefault(id, 0.0) / dealtSum >= 0.02;
            boolean together = f.near.getOrDefault(id, 0) >= total * 0.3; // 피해가 적어도 가까이서 함께 싸운(회복·보조) 사람
            if (stayed && (hit || together)) winners.add(p);
        }
        cleanup(f);
        returnToHub(f.arena, 160);
        Component line = Component.text("[보스] ", NamedTextColor.GOLD).append(Component.text(
                d.name() + "을(를) 쓰러뜨렸습니다! (" + (f.seconds / 60) + "분 " + (f.seconds % 60) + "초, 참여 " + winners.size() + "명)",
                NamedTextColor.GREEN));
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (f.arena.inside(p.getLocation(), 20)) p.sendMessage(line);
        }
        String today = LocalDate.now(KST).toString();
        BossProgress.Tier tier = f.tier;
        String sid = BossProgress.shortId(d.id());
        // 열쇠 조각은 참여한 사람마다 같은 개수를 받는다 (나누면 파티일수록 다음 열쇠 값이 모자라서)
        int[] shardEach = new int[Math.max(1, winners.size())];
        java.util.Arrays.fill(shardEach, 3);
        long moneyBase = d.rewardMoney() * (tier.id == 3 ? 4 : tier.id == 2 ? 2 : 1) * BOSS_MONEY_MULT;
        int idx = 0;
        for (Player p : winners) {
            var pdc = p.getPersistentDataContainer();
            int cnt = d.rewardCount() * tier.id;
            progress.giveCustom(p, d.rewardId(), cnt);
            StringBuilder msg = new StringBuilder(d.rewardName() + " " + cnt + "개");
            if (shardEach[idx] > 0) {
                progress.giveCustom(p, "shard_" + sid, shardEach[idx]);
                msg.append(", 열쇠 조각 ").append(shardEach[idx]).append("개");
            }
            boolean qualified = true; // 동행으로 들어온 사람도 같은 보상을 받는다 (돈만 받고 재료가 빠지지 않게). 앞 단계 기록만 아래에서 따로 막는다
            if (tier.id >= 2 && qualified) {
                int es = tier.id == 2 ? 2 : 5; // 어려움만/지옥만 계속 돌아도 다음 열쇠와 강화석이 이어지게 맞춘 값
                progress.giveCustom(p, "essence_" + sid, es);
                msg.append(", 정수 ").append(es).append("개");
            }
            if (tier.id == 3 && qualified) {
                progress.giveCustom(p, "relic_" + sid, 2);
                msg.append(d == NARGAS ? ", 가라앉은 왕관 2개" : d == TERRAK ? ", 잠든 태양의 원반 2개" : ", 유물 2개");
            }
            if (d == NARGAS) { // 도전 석판 기록
                boolean clean = f.hitsTaken.getOrDefault(p.getUniqueId(), 0) == 0;
                boolean better = slab.record(p, tier.id, f.seconds, clean);
                msg.append(" · 도전 석판 ").append(better ? "최단 기록 갱신!" : "기록").append(clean ? " · 노히트 클리어!" : "");
            }
            msg.append("를 받았어요");
            // 돈은 클리어할 때마다 전액 (하루 제한 없음)
            long extra = moneyBase;
            if (extra > 0) {
                try {
                    Economy.add(p.getUniqueId(), BigDecimal.valueOf(extra));
                    IncomeLog.record(plugin, p, "보스", BigDecimal.valueOf(extra));
                    msg.append(", 돈 ").append(num(extra)).append("원");
                } catch (Exception e) {
                    plugin.getLogger().warning("보스 보상 지급 실패 " + p.getName() + ": " + e);
                }
            }
            pdc.set(clearsKey, PersistentDataType.INTEGER, pdc.getOrDefault(clearsKey, PersistentDataType.INTEGER, 0) + 1);
            // 클리어 기록은 앞 단계 기록이 있는 사람만 (동행으로 순서 잠금을 건너뛰지 못하게)
            if (progress.lockReason(p, d, tier.id) == null) {
                boolean first = !progress.cleared(p, d.id(), tier.id);
                progress.markCleared(p, d.id(), tier.id);
                if (first) msg.append(" · [" + tier.label + "] 첫 클리어 기록!");
            } else {
                msg.append(" · 앞 단계 기록이 없어 이번 클리어는 기록되지 않아요");
            }
            msg(p, msg.toString(), NamedTextColor.GREEN);
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
            idx++;
        }
    }

    /** 관리자: 진행 중인 보스전·소환 준비를 중단 (재료는 절반 돌려줌) */
    boolean stop() {
        boolean any = false;
        for (Arena a : new ArrayList<>(pendings.keySet())) {
            cancelPending(a, true);
            any = true;
        }
        for (Fight f : new ArrayList<>(fights.values())) {
            fail(f, "관리자가 보스전을 중단했습니다", 0.5);
            any = true;
        }
        return any;
    }

    /** 서버가 꺼질 때: 보스를 치우고, 낸 재료는 전부 돌려준다 (서버 사정이므로) */
    void shutdown() {
        for (Arena a : new ArrayList<>(pendings.keySet())) cancelPending(a, true);
        for (Fight f : new ArrayList<>(fights.values())) fail(f, "서버가 꺼집니다", 1.0);
    }

    // ------------------------------------------------------------ 경기장 보호

    /** 전투장 안과 그 위아래 공중(보호 구역)에서는 겉날개 활강을 쓸 수 없다. 관리자(크리에이티브)는 예외 */
    private boolean noGlideHere(Player p) {
        if (bypass(p)) return false;
        for (Arena a : arenas) if (a.insideProtect(p.getLocation(), 0)) return true;
        return false;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onGlide(EntityToggleGlideEvent e) {
        if (e.isGliding() && e.getEntity() instanceof Player p && noGlideHere(p)) {
            e.setCancelled(true);
            p.sendActionBar(Component.text("보스 전투장에서는 겉날개를 쓸 수 없습니다", NamedTextColor.RED));
        }
    }

    /** 경기장은 지은 그대로 유지한다: 관리자(크리에이티브)가 아니면 부수거나 놓을 수 없다 */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (arenaAt(e.getBlock().getLocation(), 2) != null && !bypass(e.getPlayer())) {
            e.setCancelled(true);
            e.getPlayer().sendActionBar(Component.text("보스 경기장은 보호 구역입니다", NamedTextColor.RED));
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (arenaAt(e.getBlockPlaced().getLocation(), 2) != null && !bypass(e.getPlayer())) {
            e.setCancelled(true);
            e.getPlayer().sendActionBar(Component.text("보스 경기장은 보호 구역입니다", NamedTextColor.RED));
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent e) {
        e.blockList().removeIf(b -> arenaAt(b.getLocation(), 2) != null);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent e) {
        e.blockList().removeIf(b -> arenaAt(b.getLocation(), 2) != null);
    }

    /** 경기장 안에는 일반 몬스터가 자연 스폰되지 않는다 (보스가 만든 정령은 해당 없음) */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent e) {
        if (e.getSpawnReason() == CreatureSpawnEvent.SpawnReason.NATURAL && e.getEntity() instanceof Enemy
                && arenaAt(e.getLocation(), 6) != null) {
            e.setCancelled(true);
        }
    }

    /** 경기장 밖에서 흘러드는 물·용암, 양동이, 피스톤 차단 */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onFlow(org.bukkit.event.block.BlockFromToEvent e) {
        if (arenaAt(e.getToBlock().getLocation(), 2) != null) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBucket(org.bukkit.event.player.PlayerBucketEmptyEvent e) {
        if (arenaAt(e.getBlock().getLocation(), 2) != null && !bypass(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPistonExtend(org.bukkit.event.block.BlockPistonExtendEvent e) {
        if (arenaAt(e.getBlock().getLocation(), 2) != null
                || e.getBlocks().stream().anyMatch(b -> arenaAt(b.getRelative(e.getDirection()).getLocation(), 2) != null)) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPistonRetract(org.bukkit.event.block.BlockPistonRetractEvent e) {
        if (arenaAt(e.getBlock().getLocation(), 2) != null
                || e.getBlocks().stream().anyMatch(b -> arenaAt(b.getLocation(), 2) != null)) {
            e.setCancelled(true);
        }
    }

    // ------------------------------------------------------------ 전투 이벤트

    /** 참여 인원에 맞춰 받는 피해를 줄인다 (체력 속성은 1024까지라서 피해량 쪽을 조정) */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBossDamage(EntityDamageEvent e) {
        Fight f = isBoss(e.getEntity()) ? fightForBoss(e.getEntity()) : null;
        if (f == null) return;
        if (f.def == TERRAK && TerrakPatterns.immune(f)) { // 태양 심판 준비 중
            e.setCancelled(true);
            if (e instanceof EntityDamageByEntityEvent ib && ib.getDamager() instanceof Player ip) {
                ip.sendActionBar(Component.text("태양 심판 중에는 피해가 들어가지 않아요! 거울을 돌려 빛을 핵으로 이으세요", NamedTextColor.GOLD));
            }
            return;
        }
        if (f.def == NARGAS && NargasPatterns.immune(f)) { // 색의 진주 보호막·페이즈 전환·심해의 심장 동안은 피해를 받지 않는다
            e.setCancelled(true);
            if (e instanceof EntityDamageByEntityEvent ib && ib.getDamager() instanceof Player ip) {
                ip.sendActionBar(Component.text("보호 중이에요! 기믹을 풀어야 피해를 줄 수 있어요", NamedTextColor.LIGHT_PURPLE));
            }
            return;
        }
        // 등록된 참여자가 많을수록 같은 공격이 덜 먹힌다 (합류하면 그때부터 더 단단해진다)
        double dmg = e.getDamage();
        // 근접 무기도 보스전에서 총과 비슷하게 통하도록: 직접 때릴 때(스킬 포함) 보정 + 무기 강화 배율
        if (e instanceof EntityDamageByEntityEvent be && be.getDamager() instanceof Player pl) {
            ItemStack hand = pl.getInventory().getItemInMainHand();
            String hid = CustomItems.idOf(hand);
            if (hid != null && CustomItems.WEAPONS.containsKey(hid)) dmg *= MELEE_BOSS_MULT; // 강화 배율은 Enhance.onMeleeHit 에서 이미 붙는다
        }
        if (f.seconds < f.weakUntil) dmg *= 2; // 결계를 깨뜨린 직후 무방비
        if (f.def == TERRAK && TerrakPatterns.armored(f)) dmg *= TerrakPatterns.ARMOR; // 핵이 닫혀 있으면 돌 갑옷
        e.setDamage(dmg * BASE_HEALTH / (f.tier.hpFor(f.def.id()) * Math.max(1, f.registered.size())));
    }

    /** 나르가스의 진주·심장·분신: 보스와 같은 기준으로 환산한 피해를 넘긴다 (원래 피해는 받지 않는다) */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onNargasTarget(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Mob m)) return;
        Fight nf = null;
        for (Fight x : fights.values()) if (x.ng != null && x.ng.targets.containsKey(m.getUniqueId())) nf = x;
        if (nf == null) return;
        e.setCancelled(true);
        if (!(e instanceof EntityDamageByEntityEvent be) || nf.ended) return;
        Entity d = be.getDamager();
        if (d instanceof Projectile pr && pr.getShooter() instanceof Entity sh) d = sh;
        if (!(d instanceof Player pl) || e.getDamage() <= 0) return;
        double dmg = e.getDamage();
        String hid = CustomItems.idOf(pl.getInventory().getItemInMainHand());
        if (d == be.getDamager() && hid != null && CustomItems.WEAPONS.containsKey(hid)) dmg *= MELEE_BOSS_MULT;
        nargas.targetHit(nf, m, pl, dmg * BASE_HEALTH / (nf.tier.hpFor(nf.def.id()) * Math.max(1, nf.registered.size())));
    }

    /** 임시 몸(엘더 가디언)은 AI 가 없어서 가만히 서 있으면 바닐라 가디언처럼 근접으로 때린 사람에게 가시 피해 2를 준다. 보스전의 가디언(본체·진주·심장·분신)은 막는다 */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onGuardianThorns(EntityDamageByEntityEvent e) {
        if (e.getCause() != EntityDamageEvent.DamageCause.THORNS || !(e.getDamager() instanceof org.bukkit.entity.Guardian g)) return;
        boolean ours = isBoss(g);
        for (Fight x : fights.values()) if (!ours && x.ng != null && x.ng.targets.containsKey(g.getUniqueId())) ours = true;
        if (ours) e.setCancelled(true);
    }

    /** 봉인석은 보스와 같은 기준으로 피해를 받는다 (강화·난이도·인원 반영, 근접·총 모두). 강화 배율이 붙은 뒤에 읽으려고 가장 늦게 처리 */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSealHit(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof org.bukkit.entity.Slime s)) return;
        Fight sf = null;
        for (Fight x : fights.values()) if (x.seals.containsKey(s.getUniqueId())) sf = x;
        if (sf == null) return;
        e.setCancelled(true);
        if (!(e instanceof EntityDamageByEntityEvent be) || sf.ended) return;
        Entity d = be.getDamager();
        if (d instanceof Projectile pr && pr.getShooter() instanceof Entity sh) d = sh;
        if (!(d instanceof Player pl)) return;
        double dmg = e.getDamage();
        String hid = CustomItems.idOf(pl.getInventory().getItemInMainHand());
        if (d == be.getDamager() && hid != null && CustomItems.WEAPONS.containsKey(hid)) dmg *= MELEE_BOSS_MULT;
        patterns.sealHit(sf, s, dmg * BASE_HEALTH / (sf.tier.hpFor(sf.def.id()) * Math.max(1, sf.registered.size())));
    }

    /** 근접 무기가 보스에게 주는 피해 보정 (가까이 붙어야 해서 총보다 위험한 만큼) */
    private static final double MELEE_BOSS_MULT = 3.0;
    /** 보스 클리어 돈 보상 배수 (난이도 배수와 별개) */
    private static final long BOSS_MONEY_MULT = 20;

    /** 보스별 피해 강화: 강화 +30·+40 무기만으로 너무 빨리 끝나지 않게, 후반 보스는 갑옷 없이는 버티기 어렵게 한다 */
    private static double bossDmgMult(Def d) {
        return d == WITCH ? 1.5 : d == FIRE ? 2.5 : 1.0;
    }

    /** 나르가스(와 테라크)는 난이도마다 따로: 보통 1, 어려움 1.5, 지옥 2 (난이도 기본 배율 보통 1 · 어려움 2 · 지옥 4 에 더해서 곱한다) */
    private static double bossDmgMult(Def d, BossProgress.Tier t) {
        if (d == NARGAS || d == TERRAK) return t.id == 1 ? 1.0 : t.id == 2 ? 1.5 : 1.5;
        return bossDmgMult(d);
    }

    /** 난이도(와 격노)에 따라 보스와 정령이 플레이어에게 주는 피해를 키운다 */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBossDeals(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victim)) return;
        Fight f = isBoss(e.getDamager()) ? fightForBoss(e.getDamager()) : isMinion(e.getDamager()) ? fightForMinion(e.getDamager()) : null;
        if (f == null || f.ended) return;
        if (TerrakPatterns.isCore(f, e.getDamager())) { // 핵 판정 슬라임은 닿아도 때리지 않는다
            e.setCancelled(true);
            return;
        }
        f.hitsTaken.merge(victim.getUniqueId(), 1, Integer::sum);
        double m = f.tier.dmg * (f.enraged ? 1.5 : 1.0) * bossDmgMult(f.def, f.tier);
        if (m != 1.0) e.setDamage(e.getDamage() * m);
    }

    /** 보스와 정령은 포털로 다른 월드에 가지 못한다 */
    @EventHandler(ignoreCancelled = true)
    public void onPortal(org.bukkit.event.entity.EntityPortalEvent e) {
        if (isBoss(e.getEntity()) || isMinion(e.getEntity())) e.setCancelled(true);
    }

    /** 누가 얼마나 때렸는지 (참여 판정용) */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBossHit(EntityDamageByEntityEvent e) {
        Fight f = isBoss(e.getEntity()) ? fightForBoss(e.getEntity()) : null;
        if (f == null) return;
        Entity d = e.getDamager();
        if (d instanceof Projectile pr && pr.getShooter() instanceof Entity s) d = s;
        if (d instanceof Player p) f.dealt.merge(p.getUniqueId(), e.getFinalDamage(), Double::sum);
    }

    /** 보스전 중 경기장에서 죽으면 아이템·경험치를 지키고, 5번째까지는 경기장에서 바로 되살아난다 */
    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerDeath(org.bukkit.event.entity.PlayerDeathEvent e) {
        Player p = e.getEntity();
        Fight f = fightAt(p.getLocation(), 0);
        if (f == null || f.ended) return;
        e.setKeepInventory(true);
        e.setKeepLevel(true);
        e.getDrops().clear();
        e.setDroppedExp(0);
        int n = f.deaths.merge(p.getUniqueId(), 1, Integer::sum);
        if (n <= f.tier.maxDeaths) {
            f.revive.add(p.getUniqueId());
            int left = f.tier.maxDeaths - n;
            msg(p, "쓰러졌습니다! 남은 부활 " + left + "번", left == 0 ? NamedTextColor.RED : NamedTextColor.YELLOW);
        } else {
            f.out.add(p.getUniqueId());
            msg(p, "쓰러진 횟수를 모두 썼습니다. 이번 보스전에는 더 들어갈 수 없어요", NamedTextColor.RED);
        }
    }

    /** 테라크 태양 거울: 우클릭하면 45° 돈다 */
    @EventHandler
    public void onMirrorClick(org.bukkit.event.player.PlayerInteractEntityEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || !(e.getRightClicked() instanceof org.bukkit.entity.Interaction box)) return;
        for (Fight f : fights.values()) {
            if (f.def == TERRAK && !f.ended && terrak.mirrorClick(f, e.getPlayer(), box)) {
                e.setCancelled(true);
                return;
            }
        }
    }

    /** 테라크 바위 감옥: 다른 사람이 껍데기 블록을 좌클릭하면 빨리 풀린다 (블록 자체는 경기장 보호로 부서지지 않는다) */
    @EventHandler
    public void onPrisonHit(PlayerInteractEvent e) {
        if (e.getAction() != Action.LEFT_CLICK_BLOCK || e.getClickedBlock() == null) return;
        Fight f = fightAt(e.getClickedBlock().getLocation(), 4);
        if (f != null && f.def == TERRAK && !f.ended) terrak.prisonHit(f, e.getPlayer(), e.getClickedBlock());
    }

    /** 나무 감옥 열쇠: 갇힌 본인은 못 부순다 */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onCageHit(EntityDamageByEntityEvent e) {
        patterns.cageGuard(e);
    }

    /** 생명 열매·감옥 열쇠 슬라임은 죽어도 쪼개지지 않는다 */
    @EventHandler
    public void onSlimeSplit(org.bukkit.event.entity.SlimeSplitEvent e) {
        if (isMinion(e.getEntity())) e.setCancelled(true);
    }

    @EventHandler
    public void onRespawn(org.bukkit.event.player.PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        Fight f = null;
        for (Fight x : fights.values()) if (x.revive.contains(p.getUniqueId())) f = x;
        if (f == null || f.ended || !f.revive.remove(p.getUniqueId())) return;
        Location l = f.center.clone().add(0, 1, 11);
        l.setYaw(180);
        e.setRespawnLocation(l);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 60, 4, false, false));
        }, 2);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(EntityDeathEvent e) {
        if (isMinion(e.getEntity())) {
            e.getDrops().clear();
            e.setDroppedExp(0);
        } else if (isBoss(e.getEntity())) {
            e.getDrops().clear();
            e.setDroppedExp(0);
            win(fightForBoss(e.getEntity()));
        }
    }

    /** 보스와 정령은 블록을 부수거나 바꾸지 못한다 (경기장 보호) */
    @EventHandler(ignoreCancelled = true)
    public void onChangeBlock(EntityChangeBlockEvent e) {
        if (isBoss(e.getEntity()) || isMinion(e.getEntity())) e.setCancelled(true);
    }

    /** 보스는 플레이어만 노린다 */
    @EventHandler(ignoreCancelled = true)
    public void onTarget(EntityTargetLivingEntityEvent e) {
        if ((isBoss(e.getEntity()) || isMinion(e.getEntity())) && !(e.getTarget() instanceof Player)) e.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        patterns.release(e.getPlayer());
        for (Arena a : new ArrayList<>(pendings.keySet())) {
            Pending pe = pendings.get(a);
            if (pe != null && pe.summoner.equals(e.getPlayer().getUniqueId())) cancelPending(a, true);
        }
    }
}
