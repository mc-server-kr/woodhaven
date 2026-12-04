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
 * 테라크 연출 모델(terrak_import.py: woodhaven:terrak_fx_<이름>, 27종)을 ItemDisplay 로 띄운다 (IgnisFx 와 같은 방식).
 * 모델 바닥 가운데가 놓은 자리에 오고, 크기는 fx_manifest 의 기본 배율(TerrakFxParts.SCALE: 게임 속 크기에 맞춘 xyz) x 배수(mult)다.
 * 모델이 없거나 표시에 실패해도 null 을 돌려줄 뿐 패턴(파티클·판정)은 그대로 이어진다.
 */
final class TerrakFx {

    private final WoodhavenPlugin plugin;
    private final java.util.Map<java.util.UUID, String> models = new java.util.HashMap<>();

    TerrakFx(WoodhavenPlugin plugin) {
        this.plugin = plugin;
    }

    private static Transformation tf(String model, float mult, float tiltDeg) {
        float[] s = TerrakFxParts.SCALE.getOrDefault(model, new float[]{1, 1, 1});
        float[] off = TerrakFxParts.OFFSET.getOrDefault(model, new float[]{0, 0});
        float sx = Math.max(0.002f, s[0] * mult), sy = Math.max(0.002f, s[1] * mult), sz = Math.max(0.002f, s[2] * mult);
        Quaternionf q = new Quaternionf().rotateX((float) Math.toRadians(tiltDeg));
        // 모델 바닥(모델 y=0 → 가운데 기준 -0.5칸)을 놓은 자리로 올리고, 덜 옮긴 양(OFFSET)을 되돌린다
        Vector3f t = new Vector3f(off[0] * sx / 16f, 0.5f * sy, off[1] * sz / 16f).rotate(q);
        return new Transformation(t, q, new Vector3f(sx, sy, sz), new Quaternionf());
    }

    ItemDisplay spawn(Boss.Fight f, Location at, String model, float yawDeg, float mult) {
        return spawn(f, at, model, yawDeg, 0f, mult);
    }

    /** tilt: 모델을 앞뒤로 기울인다 (세로로 서는 핵 후광 등) */
    ItemDisplay spawn(Boss.Fight f, Location at, String model, float yawDeg, float tiltDeg, float mult) {
        try {
            Location l = at.clone();
            l.setYaw(yawDeg);
            l.setPitch(0);
            ItemStack it = new ItemStack(Material.PAPER);
            ItemMeta meta = it.getItemMeta();
            meta.setItemModel(new NamespacedKey("woodhaven", "terrak_fx_" + model));
            it.setItemMeta(meta);
            // 예고·연출 모델은 어두운 신전에서도 또렷하게 최대 밝기. 돌·잔해·하수인·거울처럼 '물체'인 것만 주변 밝기를 조금 받는다
            boolean glow = !(model.startsWith("boulder") || model.equals("rubble_heap") || model.equals("ceiling_slab") || model.equals("impact_shards")
                    || model.equals("sandling") || model.equals("sun_mirror") || model.startsWith("platform_shell"));
            ItemDisplay d = l.getWorld().spawn(l, ItemDisplay.class, e -> {
                e.setItemStack(it);
                e.setPersistent(false);
                e.setViewRange(4f);
                e.setDisplayWidth(0f);
                e.setDisplayHeight(0f);
                e.setBrightness(glow ? new Display.Brightness(15, 15) : new Display.Brightness(12, 15));
                e.setTransformation(tf(model, mult, tiltDeg));
            });
            models.put(d.getUniqueId(), model + "|" + tiltDeg);
            f.fx.add(d.getUniqueId());
            return d;
        } catch (Throwable ex) {
            plugin.getLogger().warning("테라크 연출 모델 표시 실패 (패턴은 계속됩니다): " + ex);
            return null;
        }
    }

    /** ticks 동안 부드럽게 이 배수 크기로 바꾼다 */
    void scale(ItemDisplay d, float mult, int ticks) {
        if (d == null || !d.isValid()) return;
        String[] m = models.getOrDefault(d.getUniqueId(), "|0").split("\\|");
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(Math.max(0, ticks));
        d.setTransformation(tf(m[0], mult, Float.parseFloat(m[1])));
    }

    /** 축마다 다른 크기 (배율 1 기준 칸 수) — 태양 광선처럼 길이가 바뀌는 모델 */
    void stretch(ItemDisplay d, float sx, float sy, float sz, int ticks) {
        if (d == null || !d.isValid()) return;
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(Math.max(0, ticks));
        d.setTransformation(new Transformation(new Vector3f(0, 0.5f * sy, 0), new Quaternionf(), new Vector3f(sx, sy, sz), new Quaternionf()));
    }

    /** ticks 동안 부드럽게 옮긴다 (날아가는 바위·떨어지는 천장 조각) */
    void move(ItemDisplay d, Location to, int ticks) {
        if (d == null || !d.isValid()) return;
        d.setTeleportDuration(Math.max(0, Math.min(59, ticks)));
        Location l = to.clone();
        l.setYaw(d.getLocation().getYaw());
        l.setPitch(0);
        d.teleport(l);
    }

    /** 줄어들며 사라진다 */
    void fade(ItemDisplay d, int ticks) {
        if (d == null || !d.isValid()) return;
        scale(d, 0.01f, ticks);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> remove(d), ticks + 2L);
    }

    /** 전투가 끝나 f.fx 로 지워지는 모델들의 기록을 버린다 */
    void forget(java.util.Collection<java.util.UUID> ids) {
        for (java.util.UUID id : ids) models.remove(id);
    }

    void remove(ItemDisplay d) {
        if (d == null) return;
        models.remove(d.getUniqueId());
        if (d.isValid()) d.remove();
    }
}
