package kr.woodhaven.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.IntConsumer;

import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 무기 스킬 이펙트 모델(woodhaven_weapon_effects_v1). 모델은 정적 큐브라서 여기서 표시 엔티티(ItemDisplay)의
 * 이동·회전·확대·축소·제거를 직접 한다. 기존 스킬 로직(피해·회복·쿨타임)은 건드리지 않고 WeaponSkills 가 효과만 부른다.
 *
 * 모델 좌표: 16단위 = 1블록, 앞 = -Z, 원본 조립 좌표 그대로 (파츠를 다시 중앙에 맞추지 않는다).
 * 배치: 월드 = 대상 + 회전 * (모델 좌표 - anchor) * 배율 / 16. ItemDisplay 는 모델 중심(8,8,8)이 엔티티 위치에 놓이므로
 * 변환 이동값을 (8 - anchor) * 배율 / 16 으로 준다 (회전은 anchor 를 지나는 세로축). 엔티티 yaw 를 플레이어 yaw 로 두면 모델 앞(-Z)이 바라보는 쪽을 향한다
 * (BossModel 과 같은 방식).
 * 함께 움직이는 파츠는 하나의 모델 층으로 합쳐 두었다(weapon_fx.py): 숲의 숨결 잎 8장, 서리 부채꼴 6조각, 회전 베기 칼날 3개, 물살 돌진 전체, 늑대 머리 3부품.
 *
 * 안전: 모든 진입점은 실패해도 스킬을 막지 않는다(예외는 삼킨다). 이펙트는 Run 단위로 한 틱 타이머를 쓰고,
 * 소유자 로그아웃·사망·월드 이동·플러그인 종료 때 표시 엔티티와 타이머를 지운다. config weapon-fx.enabled 로 끄면 기존 파티클만 남는다.
 */
final class WeaponFx implements Listener {

    private static final String NS = "woodhaven";
    static final String TAG = "wh_weapon_fx";
    /** 한 사람이 동시에 가질 수 있는 이펙트 수 (넘으면 가장 오래된 것부터 지운다) */
    private static final int MAX_RUNS = 8;
    /** 모델 anchor [x, y, z] (effect_bindings.json) */
    private static final float[] A_CENTER = {8, 0, 8};
    private static final float[] A_FRONT = {8, 0, 22};

    /** 스킬 이름 (config weapon-fx.disabled-skills 와 /wh fx 에서 쓴다) */
    static final List<String> SKILLS = List.of("forest_sword", "woodsman_greataxe", "lake_harpoon", "smith_hammer",
            "frost_dagger", "moonlight_rapier", "wolf_machete", "steel_claymore", "shadow_dagger", "storm_harpoon");

    private final WoodhavenPlugin plugin;
    private final Map<UUID, List<Run>> runs = new HashMap<>();
    /** 달빛 연격 버프: 소유자 → {만료 시각(ms), 다음 초승달 번호, 마지막 표시 틱} */
    private final Map<UUID, long[]> moon = new HashMap<>();
    private boolean warned;

    WeaponFx(WoodhavenPlugin plugin) {
        this.plugin = plugin;
        plugin.getConfig().addDefault("weapon-fx.enabled", true);
        plugin.getConfig().addDefault("weapon-fx.disabled-skills", List.of());
    }

    boolean enabled(String skill) {
        return plugin.getConfig().getBoolean("weapon-fx.enabled", true)
                && !plugin.getConfig().getStringList("weapon-fx.disabled-skills").contains(skill);
    }

    // ------------------------------------------------------------ 표시 도구

    private static Transformation tf(float[] a, float sx, float sy, float sz, float rotDeg, float up) {
        sx = Math.max(sx, 0.001f);
        sy = Math.max(sy, 0.001f);
        sz = Math.max(sz, 0.001f);
        Quaternionf q = new Quaternionf().rotateY((float) Math.toRadians(rotDeg));
        Vector3f t = new Vector3f((8 - a[0]) * sx / 16f, (8 - a[1]) * sy / 16f, (8 - a[2]) * sz / 16f);
        q.transform(t);
        t.y += up;
        return new Transformation(t, q, new Vector3f(sx, sy, sz), new Quaternionf());
    }

    private static float lerp(float a, float b, float x) {
        return a + (b - a) * Math.max(0f, Math.min(1f, x));
    }

    /** 표시 엔티티 하나와 모델 anchor */
    private static final class Part {
        final ItemDisplay d;
        final float[] anchor;

        Part(ItemDisplay d, float[] anchor) {
            this.d = d;
            this.anchor = anchor;
        }

        /** dur 틱 동안 부드럽게 이 모양으로 바꾼다 (rotDeg: anchor 를 지나는 세로축 회전, up: 위로 띄우는 블록 수) */
        void set(float sx, float sy, float sz, float rotDeg, float up, int dur) {
            if (!d.isValid()) return;
            d.setInterpolationDelay(0);
            d.setInterpolationDuration(Math.max(0, dur));
            d.setTransformation(tf(anchor, sx, sy, sz, rotDeg, up));
        }

        void remove() {
            if (d.isValid()) d.remove();
        }
    }

    /** 이펙트 하나: 한 틱 타이머와 표시 엔티티 목록. 끝나거나 소유자가 사라지면 전부 지운다 */
    private final class Run {
        final UUID owner;
        final World world;
        final String kind;
        final int life;
        final List<ItemDisplay> displays = new ArrayList<>();
        IntConsumer tick;
        int t;
        BukkitTask task;
        boolean stopped;

        Run(Player p, String kind, int life) {
            this.owner = p.getUniqueId();
            this.world = p.getWorld();
            this.kind = kind;
            this.life = life;
            task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::step, 1, 1);
        }

        private void step() {
            try {
                Player o = plugin.getServer().getPlayer(owner);
                if (o == null || !o.isOnline() || o.isDead() || o.getWorld() != world) {
                    stop();
                    return;
                }
                t++;
                if (tick != null) tick.accept(t);
                if (t >= life) stop();
            } catch (Throwable ex) {
                warn(ex);
                stop();
            }
        }

        Part part(Location at, float yaw, float pitch, String effect, String layer, float[] anchor,
                  float sx, float sy, float sz) {
            Location l = at.clone();
            l.setYaw(yaw);
            l.setPitch(pitch);
            ItemStack it = new ItemStack(Material.PAPER);
            ItemMeta meta = it.getItemMeta();
            meta.setItemModel(new NamespacedKey(NS, "wfx_" + effect + "_" + layer));
            it.setItemMeta(meta);
            ItemDisplay d = world.spawn(l, ItemDisplay.class, e -> {
                e.setItemStack(it);
                e.setPersistent(false);
                e.addScoreboardTag(TAG);
                e.setViewRange(1.5f);
                e.setBrightness(new Display.Brightness(15, 15));
                e.setTransformation(tf(anchor, sx, sy, sz, 0, 0));
            });
            displays.add(d);
            return new Part(d, anchor);
        }

        void stop() {
            if (stopped) return;
            stopped = true;
            if (task != null) task.cancel();
            for (ItemDisplay d : displays) if (d.isValid()) d.remove();
            displays.clear();
            List<Run> list = runs.get(owner);
            if (list != null) {
                list.remove(this);
                if (list.isEmpty()) runs.remove(owner);
            }
        }
    }

    private Run begin(Player p, String kind, int life) {
        UUID id = p.getUniqueId();
        List<Run> list = runs.get(id);
        while (list != null && list.size() >= MAX_RUNS) { // 가장 오래된 것부터 지운다 (stop() 이 목록에서 빼고 비면 항목도 지운다)
            list.get(0).stop();
            list = runs.get(id);
        }
        Run r = new Run(p, kind, life);
        runs.computeIfAbsent(id, k -> new ArrayList<>()).add(r);
        return r;
    }

    private void warn(Throwable ex) {
        if (warned) return;
        warned = true;
        plugin.getLogger().warning("무기 스킬 이펙트 모델 표시 실패 (스킬 처리에는 영향 없음): " + ex);
    }

    /** 표시 실패가 스킬을 막지 않게 한다 */
    private void safe(String skill, Runnable body) {
        try {
            if (enabled(skill)) body.run();
        } catch (Throwable ex) {
            warn(ex);
        }
    }

    private static Location feet(Player p, double up) {
        return p.getLocation().add(0, up, 0);
    }

    // ------------------------------------------------------------ 스킬 10종

    /** 숲의 숨결: 잎(8장 묶음)이 휘돌고, 회복 링이 퍼지고, 빛 조각이 떠오른다. radius = 실제 판정 반경 */
    void forestBreath(Player p, double radius) {
        safe("forest_sword", () -> {
            float s = (float) (radius * 16 / 15.7176); // measured_visual_radius_units
            Location at = feet(p, 0.05);
            Run r = begin(p, "forest", 34);
            Part leaves = r.part(at, 0, 0, "forest_breath", "leaves", A_CENTER, s * 0.4f, 1.2f, s * 0.4f);
            Part ring = r.part(at, 0, 0, "forest_breath", "ring", A_CENTER, s * 0.2f, 1.5f, s * 0.2f);
            Part motes = r.part(at, 0, 0, "forest_breath", "motes", A_CENTER, s * 0.6f, 1.2f, s * 0.6f);
            r.tick = t -> {
                float out = t <= 28 ? 1f : Math.max(0.05f, 1f - (t - 28) / 6f);
                float grow = Math.min(1f, t / 8f);
                leaves.set(s * lerp(0.4f, 1f, grow) * out, 2.2f * out, s * lerp(0.4f, 1f, grow) * out, t * 20f, 0.25f, 2);
                float rg = Math.min(1f, t / 9f);
                float rout = t < 14 ? 1f : Math.max(0.03f, 1f - (t - 14) / 5f);
                ring.set(s * lerp(0.2f, 1f, rg) * rout, 1.5f, s * lerp(0.2f, 1f, rg) * rout, 0, 0, 2);
                motes.set(s * 0.8f * out, 1.5f * out, s * 0.8f * out, t * 6f, 0.1f + 1.8f * Math.min(1f, t / 30f), 2);
            };
        });
    }

    /** 내려찍기: 발 앞으로 균열 4개가 차례로 갈라지고 흙 파편이 튄다 */
    void groundSlam(Player p) {
        safe("woodsman_greataxe", () -> {
            final float s = 2.0108f; // scale_for_base_reach (3.5블록)
            Location at = feet(p, 0.04);
            float yaw = p.getLocation().getYaw();
            Run r = begin(p, "slam", 36);
            Part[] crack = new Part[4];
            Part[] debris = new Part[1];
            r.tick = t -> {
                if (t >= 1 && t <= 4) {
                    int k = t - 1;
                    crack[k] = r.part(at, yaw, 0, "ground_slam", "crack" + (k + 1), A_FRONT, s, 0.2f, s);
                    crack[k].set(s, 1.5f, s, 0, 0, 2);
                }
                if (t == 2) debris[0] = r.part(at, yaw, 0, "ground_slam", "debris", A_FRONT, s * 0.8f, s * 0.2f, s * 0.8f);
                if (debris[0] != null && t >= 3 && t <= 14) {
                    float x = (t - 3) / 9f;
                    float up = (float) Math.sin(Math.PI * Math.min(1f, x)) * 1.1f;
                    float sc = t <= 12 ? 1f : 0.3f;
                    debris[0].set(s * sc, s * sc, s * sc, t * 10f, up, 2);
                    if (t == 14) debris[0].remove();
                }
                if (t == 28) for (Part c : crack) if (c != null) c.set(s, 0.05f, s, 0, 0, 6);
            };
        });
    }

    /** 물살 돌진: 물줄기·포말 꼬리가 돌진하는 플레이어를 따라가다가 줄어 사라진다. face = 돌진 방향 */
    void waterDash(Player p, Vector face) {
        safe("lake_harpoon", () -> {
            final float s = 1.6f;
            Location head = feet(p, 0.8);
            head.setDirection(face);
            float yaw = head.getYaw(), pitch = head.getPitch();
            Run r = begin(p, "dash", 16);
            Part trail = r.part(head, yaw, pitch, "water_dash", "all", new float[]{8, 4, -10}, s * 0.5f, s * 0.5f, s * 0.3f);
            trail.d.setTeleportDuration(1);
            r.tick = t -> {
                if (t == 1) trail.set(s, s, s, 0, 0, 2);
                if (t <= 9) {
                    Location l = feet(p, 0.8);
                    l.setYaw(yaw);
                    l.setPitch(pitch);
                    trail.d.teleport(l);
                }
                if (t == 9) trail.set(s * 0.6f, s * 0.6f, s * 0.05f, 0, 0, 5); // 꼬리가 머리 쪽으로 줄어든다
            };
        });
    }

    /** 지진: 안쪽·바깥 충격파가 차례로 퍼지고 돌 파편이 튄다 */
    void earthquake(Player p) {
        safe("smith_hammer", () -> {
            final float s = 4.6892f; // scale_for_base_radius (반경 5)
            Location at = feet(p, 0.03);
            Run r = begin(p, "quake", 34);
            Part[] w = new Part[3]; // 0 안쪽, 1 바깥, 2 파편
            r.tick = t -> {
                if (t == 1) w[0] = r.part(at, 0, 0, "earthquake_wave", "inner", A_CENTER, s * 0.2f, 3f, s * 0.2f);
                if (t == 3) w[1] = r.part(at, 0, 0, "earthquake_wave", "outer", A_CENTER, s * 0.2f, 3f, s * 0.2f);
                if (t == 2) w[2] = r.part(at, 0, 0, "earthquake_wave", "debris", A_CENTER, s * 0.9f, s, s * 0.9f);
                for (int i = 0; i < 2; i++) {
                    if (w[i] == null) continue;
                    int born = i == 0 ? 1 : 3;
                    float g = Math.min(1f, (t - born) / 6f);
                    float out = t < 24 ? 1f : Math.max(0.03f, 1f - (t - 24) / 5f);
                    w[i].set(s * lerp(0.2f, 1f, g) * out, 3f * out, s * lerp(0.2f, 1f, g) * out, 0, 0, 2);
                }
                if (w[2] != null && t >= 3 && t <= 13) {
                    float x = Math.min(1f, (t - 3) / 9f);
                    float sc = t <= 11 ? 1f : 0.3f;
                    w[2].set(s * 0.9f * sc, s * sc, s * 0.9f * sc, t * 8f, (float) Math.sin(Math.PI * x) * 1.2f, 2);
                    if (t == 13) w[2].remove();
                }
            };
        });
    }

    /** 서리 폭발: 앞으로 서리 부채꼴이 퍼지면서 얼음 가시가 솟는다 (모델 부채꼴 반각 55도, 판정은 코사인 0.6 ≈ 53도) */
    void frostBurst(Player p) {
        safe("frost_dagger", () -> {
            final float s = 2.9197f; // scale_for_base_reach (5블록)
            Location at = feet(p, 0.04);
            float yaw = p.getLocation().getYaw();
            Run r = begin(p, "frost", 34);
            Part fan = r.part(at, yaw, 0, "frost_burst", "fan", A_FRONT, s * 0.3f, 0.1f, s * 0.3f);
            r.tick = t -> {
                if (t == 1) fan.set(s * 0.8f, s * 0.6f, s * 0.8f, 0, 0, 3);
                if (t == 4) fan.set(s, s, s, 0, 0, 3);
                if (t == 26) fan.set(s * 0.9f, 0.05f, s * 0.9f, 0, 0, 6);
            };
        });
    }

    /** 달빛 연격: 시전 때 별빛이 잠시 감돌고, 버프 중 무기를 휘두를 때마다 초승달 잔상이 차례로 나온다 (피해 없음) */
    void moonCombo(Player p, int buffTicks) {
        safe("moonlight_rapier", () -> {
            moon.put(p.getUniqueId(), new long[]{System.currentTimeMillis() + buffTicks * 50L, 0, 0});
            final float s = 1.3f;
            Run r = begin(p, "moonstars", 26);
            Part stars = r.part(feet(p, 0.9), 0, 0, "moon_combo", "stars", new float[]{8, 10, 8}, s * 0.4f, s * 0.4f, s * 0.4f);
            r.tick = t -> {
                if (t == 1) stars.set(s, s, s, 0, 0, 3);
                float out = t < 18 ? 1f : Math.max(0.05f, 1f - (t - 18) / 6f);
                if (t > 1) stars.set(s * out, s * out, s * out, t * 14f, 0.1f + t * 0.01f, 2);
            };
        });
    }

    /** 버프 중 근접 공격: 초승달 잔상 하나 (최대 3개 동시, 2틱 간격). 별도 피해·추가 타격 없음 */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMoonHit(EntityDamageByEntityEvent e) {
        if (moon.isEmpty() || WeaponSkills.DEALING || !(e.getDamager() instanceof Player p)
                || e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK || !(e.getEntity() instanceof LivingEntity)) return;
        long[] st = moon.get(p.getUniqueId());
        if (st == null) return;
        if (st[0] < System.currentTimeMillis()) {
            moon.remove(p.getUniqueId());
            return;
        }
        if (!"moonlight_rapier".equals(CustomItems.idOf(p.getInventory().getItemInMainHand()))) return;
        int now = Bukkit.getCurrentTick();
        if (now - st[2] < 2) return;
        safe("moonlight_rapier", () -> {
            List<Run> list = runs.get(p.getUniqueId());
            int live = 0;
            if (list != null) for (Run x : list) if (x.kind.equals("moon")) live++;
            if (live >= 3) return;
            st[2] = now;
            int k = (int) (st[1] % 3) + 1;
            st[1]++;
            final float s = 1.5f;
            Location l = feet(p, 0.9);
            Vector fwd = new Vector(-Math.sin(Math.toRadians(l.getYaw())), 0, Math.cos(Math.toRadians(l.getYaw())));
            l.add(fwd.multiply(0.9));
            float yaw = p.getLocation().getYaw();
            Run r = begin(p, "moon", 9);
            Part c = r.part(l, yaw, 0, "moon_combo", "crescent" + k, new float[]{8, 10, 8}, s * 0.5f, s * 0.5f, s * 0.5f);
            r.tick = t -> {
                if (t == 1) c.set(s, s, s, 0, 0, 2);
                if (t == 5) c.set(s * 0.2f, s * 0.2f, s * 0.2f, 0, 0.1f, 3);
            };
        });
    }

    /** 늑대의 울음: 플레이어 위에 늑대 머리 형상, 발밑에서 울음의 호가 바깥으로 퍼진다. 머리는 반경 8로 키우지 않는다 */
    void wolfHowl(Player p) {
        safe("wolf_machete", () -> {
            final float hs = 0.9f;
            final float arc = 9.0f; // 호 03 의 시각 반경 14.2단위 → 8블록
            float yaw = p.getLocation().getYaw();
            Run r = begin(p, "howl", 40);
            Part head = r.part(feet(p, 2.0), yaw, 0, "wolf_howl", "head", A_CENTER, hs * 0.3f, hs * 0.3f, hs * 0.3f);
            Part[] arcs = new Part[3];
            r.tick = t -> {
                if (t == 1) head.set(hs, hs, hs, 0, 0, 3);
                float out = t < 32 ? 1f : Math.max(0.05f, 1f - (t - 32) / 6f);
                if (t > 1) head.set(hs * out, hs * out, hs * out, 0, (float) Math.sin(t * 0.3) * 0.08f, 2);
                for (int i = 0; i < 3; i++) {
                    int born = 2 + 3 * i;
                    if (t == born) arcs[i] = r.part(feet(p, 0.05), yaw, 0, "wolf_howl", "howl" + (i + 1), A_CENTER, 1.5f, 1.5f, 1.5f);
                    if (t == born + 1 && arcs[i] != null) arcs[i].set(arc, 4f, arc, 0, 0, 9);
                    if (t == born + 11 && arcs[i] != null) arcs[i].set(arc * 1.05f, 0.1f, arc * 1.05f, 0, 0, 4);
                    if (t == born + 15 && arcs[i] != null) arcs[i].remove();
                }
            };
        });
    }

    /** 회전 베기: 칼날 호 3개(한 묶음)가 플레이어 중심으로 빠르게 돌다가 줄어 사라진다 (표시만, 피해는 기존 로직 한 번) */
    void spinningSlash(Player p) {
        safe("steel_claymore", () -> {
            final float s = 4.0876f; // scale_for_base_radius (반경 4)
            Run r = begin(p, "spin", 12);
            Part b = r.part(feet(p, 0.3), 0, 0, "spinning_slash", "blades", A_CENTER, s * 0.5f, 2.2f, s * 0.5f);
            r.tick = t -> {
                float g = Math.min(1f, t / 3f);
                float out = t < 9 ? 1f : Math.max(0.2f, 1f - (t - 8) / 4f);
                b.set(s * lerp(0.5f, 1f, g) * out, 2.2f, s * lerp(0.5f, 1f, g) * out, t * 50f, 0.35f, 2);
            };
        });
    }

    /** 그림자 걸음: 출발 위치와 도착 위치에서 연기가 따로 나타났다가 위로 올라가며 줄어든다 */
    void shadowStep(Player p, Location from, Location to) {
        safe("shadow_dagger", () -> {
            final float s = 1.5f;
            Run r = begin(p, "shadow", 15);
            Part dep = r.part(from, from.getYaw(), 0, "shadow_step", "depart", new float[]{-2, 0, 8}, s * 0.6f, s * 0.6f, s * 0.6f);
            Part arr = r.part(to, to.getYaw(), 0, "shadow_step", "arrive", new float[]{18, 0, 8}, s * 0.6f, s * 0.6f, s * 0.6f);
            r.tick = t -> {
                if (t == 1) {
                    dep.set(s, s, s, 0, 0, 2);
                    arr.set(s, s, s, 0, 0, 2);
                }
                if (t >= 4) {
                    float g = Math.min(1f, (t - 3) / 10f);
                    dep.set(s * (1f - 0.9f * g), s * (1f - 0.9f * g), s * (1f - 0.9f * g), 0, 0.6f * g, 2);
                    arr.set(s * (1f - 0.9f * g), s * (1f - 0.9f * g), s * (1f - 0.9f * g), 0, 0.6f * g, 2);
                }
            };
        });
    }

    /** 폭풍 부르기: 목표 위 구름, 번개는 실제 타격 시점(예약 작업이 도는 1 / 11 / 21틱)에 한 번씩만 표시. 표시만이라 불·블록 피해 없음 */
    void stormCall(Player p, Location target) {
        safe("storm_harpoon", () -> {
            Location g = ground(target);
            final float bx = 1.6f, by = 5.5f, cx = 3.2f, cy = 1.6f;
            Run r = begin(p, "storm", 44);
            Part cloud = r.part(g.clone().add(0, 8.6, 0), 0, 0, "storm_call", "cloud", new float[]{8, 26, 8}, cx * 0.3f, cy * 0.3f, cx * 0.3f);
            Part impact = r.part(g.clone().add(0, 0.05, 0), 0, 0, "storm_call", "impact", A_CENTER, 0.05f, 0.05f, 0.05f);
            Part[] bolt = new Part[3];
            Runnable[] strike = new Runnable[1];
            int[] n = {0};
            strike[0] = () -> {
                int i = n[0]++;
                bolt[i] = r.part(g, 0, 0, "storm_call", "bolt" + (i + 1), A_CENTER, bx, by, bx);
                impact.set(5.5f, 5.5f, 5.5f, i * 40f, 0, 1);
            };
            r.tick = t -> {
                if (t == 1) cloud.set(cx, cy, cx, 0, 0, 4);
                if (t == 1 || t == 11 || t == 21) strike[0].run(); // 기존 번개 피해 작업(runTaskLater 0·10·20)과 같은 틱
                for (int i = 0; i < n[0]; i++) {
                    int at0 = 1 + i * 10;
                    if (t == at0 + 4 && bolt[i] != null) bolt[i].set(0.05f, by, 0.05f, 0, 0, 2);
                    if (t == at0 + 6 && bolt[i] != null) bolt[i].remove();
                    if (t == at0 + 5) impact.set(1.5f, 1.5f, 1.5f, 0, 0, 3);
                }
                if (t == 34) cloud.set(cx * 0.2f, cy * 0.2f, cx * 0.2f, 0, 0, 6);
            };
        });
    }

    /** 목표가 공중이면 아래 땅으로 내려서 번개가 바닥에 닿게 한다 (16칸까지) */
    private static Location ground(Location at) {
        RayTraceResult hit = at.getWorld().rayTraceBlocks(at.clone().add(0, 0.3, 0), new Vector(0, -1, 0), 16, FluidCollisionMode.NEVER, true);
        return hit == null ? at.clone() : hit.getHitPosition().toLocation(at.getWorld());
    }

    // ------------------------------------------------------------ 점검용 미리보기와 정리

    /** /wh fx <스킬>: 쿨타임·피해 없이 모델만 미리 본다 */
    boolean preview(Player p, String skill) {
        Location look = p.getEyeLocation();
        RayTraceResult rt = p.getWorld().rayTraceBlocks(look, look.getDirection(), 20, FluidCollisionMode.NEVER, true);
        Location tgt = rt != null ? rt.getHitPosition().toLocation(p.getWorld()) : look.clone().add(look.getDirection().multiply(20));
        switch (skill) {
            case "forest_sword" -> forestBreath(p, 4);
            case "woodsman_greataxe" -> groundSlam(p);
            case "lake_harpoon" -> waterDash(p, p.getLocation().getDirection().setY(0).normalize());
            case "smith_hammer" -> earthquake(p);
            case "frost_dagger" -> frostBurst(p);
            case "moonlight_rapier" -> moonCombo(p, 100);
            case "wolf_machete" -> wolfHowl(p);
            case "steel_claymore" -> spinningSlash(p);
            case "shadow_dagger" -> {
                Location to = p.getLocation().add(p.getLocation().getDirection().setY(0).normalize().multiply(5));
                shadowStep(p, p.getLocation(), to);
            }
            case "storm_harpoon" -> stormCall(p, tgt);
            default -> {
                return false;
            }
        }
        return true;
    }

    int active() {
        int n = 0;
        for (List<Run> l : runs.values()) n += l.size();
        return n;
    }

    private void forget(UUID id) {
        moon.remove(id);
        List<Run> list = runs.get(id);
        if (list != null) for (Run r : new ArrayList<>(list)) r.stop();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        forget(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        forget(e.getEntity().getUniqueId());
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent e) {
        forget(e.getPlayer().getUniqueId());
    }

    /** 플러그인 종료·재로드: 이펙트를 전부 지우고 혹시 남은 표시 엔티티도 태그로 찾아 지운다 */
    void shutdown() {
        for (List<Run> l : new ArrayList<>(runs.values())) for (Run r : new ArrayList<>(l)) r.stop();
        runs.clear();
        moon.clear();
        for (World w : plugin.getServer().getWorlds()) {
            for (Entity en : w.getEntitiesByClass(ItemDisplay.class)) {
                if (en.getScoreboardTags().contains(TAG)) en.remove();
            }
        }
    }
}
