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
 * 마녀 스킬 이펙트 모델(witch_fx2.py: woodhaven:wfx2_<이름>)을 ItemDisplay 로 띄운다.
 * 모델의 기준점(바닥 가운데, 직선형은 시작점)이 놓은 자리에 오고, 모델 앞(+Z)이 dirYaw 쪽을 향한다 (dirYaw = yawOf(dx, dz)).
 * 배율은 균일 배율이다 (16px = 1칸 * 배율).
 *
 * 아이템 표시는 모델을 세로축으로 180도 돌려서 그리므로, 엔티티가 보는 쪽이 모델의 -Z 쪽이 된다. 그래서 yaw 에 180 을 더하고
 * 모아 둔 만큼 되돌리는 이동도 부호를 뒤집는다. 게임에서 방향이 반대로 보이면 config boss.witch-fx2-flip: false 로 끈다.
 */
final class WitchFx2 {

    private final WoodhavenPlugin plugin;

    WitchFx2(WoodhavenPlugin plugin) {
        this.plugin = plugin;
        plugin.getConfig().addDefault("boss.witch-fx2-flip", true);
    }

    private boolean flip() {
        return plugin.getConfig().getBoolean("boss.witch-fx2-flip", true);
    }

    static float yawOf(double dx, double dz) {
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    /** 모델이 표시 위치(엔티티)에서 멀리 떨어지면 클라이언트 모드가 숨기는 일이 있어서, 모델은 가운데로 모아 두고(witch_fx2.py)
     *  모아 둔 만큼을 여기서 변환 이동으로 되돌린다 */
    private Transformation tf(float s, float[] off) {
        float k = flip() ? -1f : 1f;
        return new Transformation(new Vector3f(k * off[0] * s / 16f, 0.5f * s, k * off[1] * s / 16f), new Quaternionf(), new Vector3f(s, s, s), new Quaternionf());
    }

    private final java.util.Map<java.util.UUID, float[]> offsets = new java.util.HashMap<>();

    /** 모델 하나를 at 자리에 세운다 (모델 앞이 dirYaw 쪽). 처음 크기는 scale0, 보스전이 끝나면 f.fx 로 한꺼번에 지워진다. 실패하면 null */
    ItemDisplay spawn(Boss.Fight f, Location at, String model, float dirYaw, float scale0) {
        try {
            Location l = at.clone();
            l.setYaw(flip() ? dirYaw + 180f : dirYaw);
            l.setPitch(0f);
            ItemStack it = new ItemStack(Material.PAPER);
            ItemMeta meta = it.getItemMeta();
            meta.setItemModel(new NamespacedKey("woodhaven", "wfx2_" + model));
            it.setItemMeta(meta);
            final float[] off = WitchFx2Parts.OFFSET.getOrDefault(model, new float[]{0, 0});
            ItemDisplay d = l.getWorld().spawn(l, ItemDisplay.class, e -> {
                e.setItemStack(it);
                e.setPersistent(false);
                e.setViewRange(4f);
                e.setDisplayWidth(0f);
                e.setDisplayHeight(0f);
                e.setBrightness(new Display.Brightness(15, 15));
                e.setTransformation(tf(Math.max(0.02f, scale0), off));
            });
            if (offsets.size() > 2000) offsets.keySet().removeIf(id -> org.bukkit.Bukkit.getEntity(id) == null); // 지워진 표시는 기록도 지운다
            offsets.put(d.getUniqueId(), off);
            f.fx.add(d.getUniqueId());
            return d;
        } catch (Throwable ex) {
            plugin.getLogger().warning("마녀 스킬 이펙트 모델 표시 실패 (패턴은 계속됩니다): " + ex);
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

    /** ticks 동안 이 위치로 부드럽게 이동 (엔티티 위치 보간) */
    void glide(ItemDisplay d, Location to, int ticks) {
        if (d == null || !d.isValid()) return;
        d.setTeleportDuration(Math.max(1, Math.min(59, ticks)));
        Location dest = to.clone(); // teleport 는 방향도 덮어쓰므로 지금 방향을 그대로 쓴다
        dest.setYaw(d.getLocation().getYaw());
        dest.setPitch(d.getLocation().getPitch());
        d.teleport(dest);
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
