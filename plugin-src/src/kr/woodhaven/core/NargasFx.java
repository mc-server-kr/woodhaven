package kr.woodhaven.core;

import java.util.Collection;
import java.util.UUID;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 나르가스 연출 모델(woodhaven:nargas_fx_이름, nargas_fx_pack.py)을 ItemDisplay 로 띄운다 (WitchFx2 와 같은 틀).
 * 모델은 16픽셀 = 1칸 기준이고, 기준점(앵커, 모델 픽셀)과 기본 배율은 NargasFxParts 에 있다. 최종 크기 = 기본 배율 * 호출하는 쪽의 배율.
 * 모델 앞은 +Z 이다. 표시는 보조라서 실패하거나 꺼져 있으면 null 을 돌려주고 패턴(피해·판정·쿨타임)은 계속된다. config boss.nargas-fx 로 끈다.
 * 아직 NargasPatterns 에 연결하지 않았다 (미리보기 /wh nfx 로만 본다). 앞(+Z) 방향과 yaw 의 대응은 게임에서 확인이 필요하다.
 */
final class NargasFx {

    private static final String TAG = "wh_nargas_fx";
    private static final float[] ONE = {1f, 1f, 1f};

    private final WoodhavenPlugin plugin;

    NargasFx(WoodhavenPlugin plugin) {
        this.plugin = plugin;
        plugin.getConfig().addDefault("boss.nargas-fx", true);
    }

    boolean on() {
        return plugin.getConfig().getBoolean("boss.nargas-fx", true);
    }

    static boolean exists(String model) {
        return NargasFxParts.ANCHOR.containsKey(model);
    }

    /** 모델 +Z 가 dir 쪽을 향하게 하는 엔티티 yaw (디스플레이는 엔티티 방향의 반대쪽에 모델 +Z 가 놓인다는 가정: 게임에서 확인) */
    static float yawFor(Vector dir) {
        return (float) Math.toDegrees(Math.atan2(-dir.getX(), dir.getZ())) + 180f;
    }

    /** 변환: 기준점을 지나는 세로축 회전. up 은 위로(칸), fwd 는 앞(+Z)으로(칸) */
    static Transformation tf(String model, float[] mul, float rotDeg, float up, float fwd) {
        float[] a = NargasFxParts.ANCHOR.getOrDefault(model, new float[]{8f, 0f, 8f});
        float[] s = NargasFxParts.SCALE.getOrDefault(model, ONE);
        float sx = Math.max(s[0] * mul[0], 0.001f), sy = Math.max(s[1] * mul[1], 0.001f), sz = Math.max(s[2] * mul[2], 0.001f);
        Quaternionf q = new Quaternionf().rotateY((float) Math.toRadians(rotDeg));
        Vector3f t = new Vector3f((8 - a[0]) * sx / 16f, (8 - a[1]) * sy / 16f, (8 - a[2]) * sz / 16f);
        q.transform(t);
        t.y += up;
        t.z += fwd;
        return new Transformation(t, q, new Vector3f(sx, sy, sz), new Quaternionf());
    }

    /** 모델 하나를 at 자리에 세운다 (mx,my,mz: 기본 배율에 곱하는 배율). 실패하거나 꺼져 있으면 null. sink 에 UUID 를 넣어 두면 전투가 끝날 때 한꺼번에 지운다 */
    ItemDisplay spawn(Collection<UUID> sink, Location at, float yaw, String model, float mx, float my, float mz) {
        if (!on() || at == null || at.getWorld() == null || !exists(model)) return null;
        try {
            Location l = at.clone();
            l.setYaw(yaw);
            l.setPitch(0);
            ItemStack it = new ItemStack(Material.PAPER);
            ItemMeta meta = it.getItemMeta();
            meta.setItemModel(new NamespacedKey("woodhaven", "nargas_fx_" + model));
            it.setItemMeta(meta);
            float[] mul = {mx, my, mz};
            ItemDisplay d = l.getWorld().spawn(l, ItemDisplay.class, e -> {
                e.setItemStack(it);
                e.setPersistent(false);
                e.addScoreboardTag(TAG);
                e.setViewRange(4f);
                e.setDisplayWidth(0f); // 0 이면 화면 밖 판정을 하지 않는다 (모델이 기준점에서 멀리 뻗어도 잘리지 않게)
                e.setDisplayHeight(0f);
                e.setBrightness(new Display.Brightness(15, 15));
                e.setTransformation(tf(model, mul, 0, 0, 0));
            });
            if (sink != null) sink.add(d.getUniqueId());
            return d;
        } catch (Throwable ex) {
            plugin.getLogger().warning("나르가스 연출 모델 표시 실패 (패턴은 계속됩니다): " + ex);
            return null;
        }
    }

    ItemDisplay spawn(Collection<UUID> sink, Location at, float yaw, String model) {
        return spawn(sink, at, yaw, model, 1f, 1f, 1f);
    }

    /** dur 틱 동안 부드럽게 이 모양으로 바꾼다 */
    void set(ItemDisplay d, String model, float mx, float my, float mz, float rotDeg, float up, float fwd, int dur) {
        if (d == null || !d.isValid()) return;
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(Math.max(0, dur));
        d.setTransformation(tf(model, new float[]{mx, my, mz}, rotDeg, up, fwd));
    }

    /** dur 틱 동안 이 위치로 부드럽게 이동 */
    void glide(ItemDisplay d, Location to, int dur) {
        if (d == null || !d.isValid()) return;
        d.setTeleportDuration(Math.max(1, Math.min(59, dur)));
        d.teleport(to);
    }

    /** 같은 자리에서 다른 모델로 바꿔 끼운다 (보호막 금감, 심장 균열, 거울 번쩍임) */
    void swap(ItemDisplay d, String model) {
        if (d == null || !d.isValid() || !exists(model)) return;
        ItemStack it = new ItemStack(Material.PAPER);
        ItemMeta meta = it.getItemMeta();
        meta.setItemModel(new NamespacedKey("woodhaven", "nargas_fx_" + model));
        it.setItemMeta(meta);
        d.setItemStack(it);
    }

    /** 줄여서 사라지게 한다 */
    void fade(ItemDisplay d, String model, float rotDeg, int dur) {
        if (d == null || !d.isValid()) return;
        set(d, model, 0.02f, 0.02f, 0.02f, rotDeg, 0, 0, dur);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (d.isValid()) d.remove();
        }, dur + 2L);
    }

    void remove(ItemDisplay d) {
        if (d != null && d.isValid()) d.remove();
    }
}
