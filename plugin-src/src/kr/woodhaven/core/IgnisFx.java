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
 * 이그니스 스킬 이펙트 모델(ignis_fx.py: woodhaven:ignis_fx_<이름>)을 ItemDisplay 로 띄운다.
 * 모델의 기준점(바닥 가운데)이 놓은 자리에 오고, 배율은 모델 단위가 아니라 "한 칸 = 1" 기준 균일 배율이다.
 * 모델이 어떤 크기로 만들어졌는지(반지름 등)는 호출하는 쪽이 배율 상수로 맞춘다.
 */
final class IgnisFx {

    /** 게임 속 크기에 맞춘 배율: 모델 반지름(모델 단위) * 배율 / 16 = 칸 */
    static final float FIREBALL = 1.8f;     // 불덩이(fireball): 지름 약 0.9칸. 모델 중심 높이 4 (원점은 바닥)
    static final float PELLET = 1.76f;      // 산탄 알(flame_pellet): 지름 약 0.55칸. 모델 중심 높이 2.5
    static final float MARK = 4.0f;         // 분출 예고(eruption_mark)와 용암 장판(lava_pool): 반지름 3칸
    static final float PILLAR = 4.8f;       // 불기둥(fire_pillars): 반지름 약 2.8칸, 높이 약 8.4칸
    static final float MARKER = 12.8f;      // 운석 착탄 표식(marker_ring): 반지름 4칸
    static final float METEOR = 4.8f;       // 운석(meteor_a/b/c): 지름 약 3칸
    /** 운석 모델 바닥(모델 단위): 착탄 때 바닥이 땅에 닿도록 (새 모델은 모두 바닥이 0) */
    static final float[] METEOR_MIN_Y = {0f, 0f, 0f};
    static final String[] METEOR_MODEL = {"meteor_a", "meteor_b", "meteor_c"};

    private final WoodhavenPlugin plugin;

    IgnisFx(WoodhavenPlugin plugin) {
        this.plugin = plugin;
    }

    /** 모델이 표시 위치(엔티티)에서 멀리 떨어지면 클라이언트 모드가 숨기는 일이 있어서, 모델은 가운데로 모아 두고(ignis_fx.py)
     *  모아 둔 만큼을 여기서 변환 이동으로 되돌린다 */
    private static Transformation tf(float s, float[] off) {
        return new Transformation(new Vector3f(off[0] * s / 16f, 0.5f * s, off[1] * s / 16f), new Quaternionf(), new Vector3f(s, s, s), new Quaternionf());
    }

    private final java.util.Map<java.util.UUID, float[]> offsets = new java.util.HashMap<>();

    /** 모델 하나를 at 자리에 yawDeg 방향으로 세운다. 처음 크기는 scale0, 보스전이 끝나면 f.fx 로 한꺼번에 지워진다 */
    ItemDisplay spawn(Boss.Fight f, Location at, String model, float yawDeg, float scale0) {
        return spawn(f, at, model, yawDeg, 0f, scale0);
    }

    /** pitch: 양수면 아래를 본다 (날아가는 투사체의 +Z 를 진행 방향에 맞출 때) */
    ItemDisplay spawn(Boss.Fight f, Location at, String model, float yawDeg, float pitchDeg, float scale0) {
        try {
            Location l = at.clone();
            l.setYaw(yawDeg);
            l.setPitch(pitchDeg);
            ItemStack it = new ItemStack(Material.PAPER);
            ItemMeta meta = it.getItemMeta();
            meta.setItemModel(new NamespacedKey("woodhaven", "ignis_fx_" + model));
            it.setItemMeta(meta);
            ItemDisplay d = l.getWorld().spawn(l, ItemDisplay.class, e -> {
                e.setItemStack(it);
                e.setPersistent(false);
                e.setViewRange(4f);
                e.setDisplayWidth(0f);
                e.setDisplayHeight(0f);
                e.setBrightness(new Display.Brightness(15, 15));
                e.setTransformation(tf(Math.max(0.02f, scale0), IgnisFxParts.OFFSET.getOrDefault(model, new float[]{0, 0})));
            });
            offsets.put(d.getUniqueId(), IgnisFxParts.OFFSET.getOrDefault(model, new float[]{0, 0}));
            f.fx.add(d.getUniqueId());
            return d;
        } catch (Throwable ex) {
            plugin.getLogger().warning("이그니스 스킬 이펙트 모델 표시 실패 (패턴은 계속됩니다): " + ex);
            return null;
        }
    }

    /** ticks 동안 부드럽게 이 크기로 바꾼다 */
    void scale(ItemDisplay d, float s, int ticks) {
        if (d == null || !d.isValid()) return;
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(Math.max(0, ticks));
        d.setTransformation(tf(Math.max(0.02f, s), offsets.getOrDefault(d.getUniqueId(), new float[]{0, 0})));
    }

    /** 줄어들며 사라진다 */
    void fade(ItemDisplay d, int ticks) {
        if (d == null || !d.isValid()) return;
        scale(d, 0.02f, ticks);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (d.isValid()) d.remove();
        }, ticks + 2L);
    }

    void remove(ItemDisplay d) {
        if (d != null && d.isValid()) d.remove();
    }
}
