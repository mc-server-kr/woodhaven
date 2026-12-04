package kr.woodhaven.core;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 달빛 마녀 스킬 이펙트 모델(moonlight_witch_skills_v1)을 띄우는 도구. 모델은 정적 큐브라서 표시 엔티티(ItemDisplay)의 이동·회전·확대·축소·제거를 여기서 한다.
 *
 * 모델 좌표: 16단위 = 1블록, 앞 = -Z, 파츠는 조립 원본 좌표를 유지한다. 배치: 월드 = 대상 + 회전 * (모델 좌표 - anchor) * 배율 / 16.
 * ItemDisplay 는 모델 중심(8,8,8)이 엔티티 위치에 놓이므로 변환 이동값을 (8 - anchor) * 배율 / 16 으로 준다 (WeaponFx 와 같은 방식).
 * 엔티티 yaw 를 보는 방향으로 두면 모델 앞(-Z)이 그쪽을 향한다. anchor 는 effect_bindings.json 의 값이다.
 * 표시는 보조일 뿐이라서 실패해도 보스 패턴(피해·판정·쿨타임)은 계속된다 (null 을 돌려준다). config boss.witch-fx 로 끌 수 있다.
 */
final class WitchFx {

    /** 파츠: 아이템 모델 woodhaven:wfx_<모델 ID>, 배치 기준 anchor */
    record P(String model, float ax, float ay, float az) {
    }

    // ---- 달빛 낙하
    static final P SIGIL = new P("witch_moonfall_ground_sigil", 8, 0, 8);
    static final P PILLAR = new P("witch_moonfall_light_pillar", 8, 0, 8);
    static final P SPARKS = new P("witch_moonfall_impact_sparks", 8, 0, 8);
    // ---- 초승달 베기
    static final P BLADE = new P("witch_crescent_slash_blade", 8, 11, 2);
    static final P[] BLADE_TAIL = {new P("witch_crescent_slash_tail_01", 8, 11, 2), new P("witch_crescent_slash_tail_02", 8, 11, 2),
            new P("witch_crescent_slash_tail_03", 8, 11, 2)};
    // ---- 별똥별
    static final P STAR = new P("witch_meteor_star_falling_star", 8, 9, 8);
    static final P STAR_TAIL = new P("witch_meteor_star_star_tail", 8, 9, 8);
    static final P STAR_RING = new P("witch_meteor_star_impact_ring", 8, 0, 8);
    static final P STAR_SHARDS = new P("witch_meteor_star_impact_shards", 8, 0, 8);
    // ---- 달빛 순간이동
    static final P VORTEX_OUT = new P("witch_moon_teleport_depart_vortex", -1, 0, 8);
    static final P VORTEX_IN = new P("witch_moon_teleport_arrive_vortex", 17, 0, 8);
    static final P BLAST = new P("witch_moon_teleport_blast_ring", 8, 0, 8);
    // ---- 어둠 안개 (조각 6개: anchor 와 한 변 길이)
    static final P[] CLOUD = {new P("witch_dark_mist_cloud_01", -1, 2, 3), new P("witch_dark_mist_cloud_02", 9, 4, 4),
            new P("witch_dark_mist_cloud_03", 20, 1, 5), new P("witch_dark_mist_cloud_04", 0, 7, 14),
            new P("witch_dark_mist_cloud_05", 11, 9, 15), new P("witch_dark_mist_cloud_06", 22, 7, 16)};
    static final float[] CLOUD_SIZE = {7, 8, 6, 6, 7, 5};
    // ---- 달빛 족쇄
    static final P BIND_SIGIL = new P("witch_moon_shackle_ground_sigil", 8, 0, 8);
    static final P CUFF_L = new P("witch_moon_shackle_cuff_l", 12, 1, 8);
    static final P CUFF_R = new P("witch_moon_shackle_cuff_r", 4, 1, 8);
    static final P CHAIN = new P("witch_moon_shackle_chain", 8, 1, 8);
    // ---- 독 물약 투척
    static final P BOTTLE = new P("witch_poison_potion_potion_bottle", 8, 6, 8);
    static final P SPLASH = new P("witch_poison_potion_splash_wave", 8, 0, 8);
    static final P POISON = new P("witch_poison_potion_poison_cloud", 8, 0, 8);
    // ---- 빗자루 돌진
    static final P BROOM = new P("witch_broom_dash_broom", 8, 6, 3);
    static final P[] DASH_TAIL = {new P("witch_broom_dash_dash_tail_01", 8, 2, -1), new P("witch_broom_dash_dash_tail_02", 8, 2, -1),
            new P("witch_broom_dash_dash_tail_03", 8, 2, -1), new P("witch_broom_dash_dash_tail_04", 8, 2, -1),
            new P("witch_broom_dash_dash_tail_05", 8, 2, -1)};
    static final P WARN = new P("witch_broom_dash_warning_line", 8, 0, 23);
    // ---- 가마솥 (솥마다 anchor 가 다르다: 조립 원본에서 왼쪽·가운데·오른쪽)
    static final P[] POT_BODY = {new P("witch_cauldron_pot_01_body", -4, 0, 8), new P("witch_cauldron_pot_02_body", 8, 0, 8),
            new P("witch_cauldron_pot_03_body", 20, 0, 8)};
    static final P[] POT_LIQUID = {new P("witch_cauldron_pot_01_liquid", -4, 0, 8), new P("witch_cauldron_pot_02_liquid", 8, 0, 8),
            new P("witch_cauldron_pot_03_liquid", 20, 0, 8)};
    static final P[] POT_BUBBLES = {new P("witch_cauldron_pot_01_bubbles", -4, 0, 8), new P("witch_cauldron_pot_02_bubbles", 8, 0, 8),
            new P("witch_cauldron_pot_03_bubbles", 20, 0, 8)};
    static final P POT_POISON = new P("witch_cauldron_poison_radius", 8, 0, 8);
    static final P POT_EXPLODE = new P("witch_cauldron_explosion", 8, 0, 8);
    // ---- 저주 낙인
    static final P BRAND = new P("witch_curse_brand_brand", 8, 5, 8);
    static final P BURST = new P("witch_curse_brand_curse_burst", 8, 0, 8);

    private static final String TAG = "wh_witch_fx";

    private final WoodhavenPlugin plugin;

    WitchFx(WoodhavenPlugin plugin) {
        this.plugin = plugin;
        plugin.getConfig().addDefault("boss.witch-fx", true);
    }

    boolean on() {
        return plugin.getConfig().getBoolean("boss.witch-fx", true);
    }

    static float yawOf(org.bukkit.util.Vector dir) {
        return (float) Math.toDegrees(Math.atan2(-dir.getX(), dir.getZ()));
    }

    /** 변환: 회전은 anchor 를 지나는 세로축, up 은 위로(블록), fwd 는 앞(-Z)으로(블록) */
    static Transformation tf(P p, float sx, float sy, float sz, float rotDeg, float up, float fwd) {
        sx = Math.max(sx, 0.001f);
        sy = Math.max(sy, 0.001f);
        sz = Math.max(sz, 0.001f);
        Quaternionf q = new Quaternionf().rotateY((float) Math.toRadians(rotDeg));
        Vector3f t = new Vector3f((8 - p.ax()) * sx / 16f, (8 - p.ay()) * sy / 16f, (8 - p.az()) * sz / 16f);
        q.transform(t);
        t.y += up;
        t.z -= fwd;
        return new Transformation(t, q, new Vector3f(sx, sy, sz), new Quaternionf());
    }

    /** 파츠 하나를 세운다. 실패하거나 꺼져 있으면 null. 엔티티는 보스전이 끝날 때 f.fx 로 한꺼번에 지워진다 */
    ItemDisplay spawn(Boss.Fight f, Location at, float yaw, P p, float sx, float sy, float sz) {
        if (!on() || at == null || at.getWorld() == null) return null;
        try {
            Location l = at.clone();
            l.setYaw(yaw);
            l.setPitch(0);
            ItemStack it = new ItemStack(Material.PAPER);
            ItemMeta meta = it.getItemMeta();
            meta.setItemModel(new NamespacedKey("woodhaven", "wfx_" + p.model()));
            it.setItemMeta(meta);
            ItemDisplay d = l.getWorld().spawn(l, ItemDisplay.class, e -> {
                e.setItemStack(it);
                e.setPersistent(false);
                e.addScoreboardTag(TAG);
                e.setViewRange(2.5f);
                e.setBrightness(new Display.Brightness(15, 15));
                e.setTransformation(tf(p, sx, sy, sz, 0, 0, 0));
            });
            f.fx.add(d.getUniqueId());
            return d;
        } catch (Throwable ex) {
            plugin.getLogger().warning("마녀 스킬 이펙트 모델 표시 실패 (패턴은 계속됩니다): " + ex);
            return null;
        }
    }

    /** dur 틱 동안 부드럽게 이 모양으로 바꾼다 (null 이면 아무것도 안 한다) */
    void set(ItemDisplay d, P p, float sx, float sy, float sz, float rotDeg, float up, float fwd, int dur) {
        if (d == null || !d.isValid()) return;
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(Math.max(0, dur));
        d.setTransformation(tf(p, sx, sy, sz, rotDeg, up, fwd));
    }

    /** dur 틱 동안 이 위치로 부드럽게 이동 (엔티티 위치 보간) */
    void glide(ItemDisplay d, Location to, int dur) {
        if (d == null || !d.isValid()) return;
        d.setTeleportDuration(Math.max(1, Math.min(59, dur)));
        d.teleport(to);
    }

    /** 줄여서 사라지게 한다: dur 틱 동안 아주 작게 만든 뒤 제거 */
    void fade(ItemDisplay d, P p, float rotDeg, int dur) {
        if (d == null || !d.isValid()) return;
        set(d, p, 0.02f, 0.02f, 0.02f, rotDeg, 0, 0, dur);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (d.isValid()) d.remove();
        }, dur + 2L);
    }

    void remove(ItemDisplay d) {
        if (d != null && d.isValid()) d.remove();
    }
}
