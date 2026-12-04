package kr.woodhaven.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.util.Transformation;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 물 보스 나르가스 3D 모델: 부위마다 ItemDisplay 하나, 부모-자식 관절로 움직인다 (IgnisModel 과 같은 틀).
 * 부위·피벗·옮긴 양은 NargasParts(nargas_model.py 가 만든다). 모델 앞은 -Z (BossModel 과 같음): 표시 방향을 보스가 보는 쪽에 둔다.
 * 연출: 둥둥 뜨기, 가슴 숨쉬기, 꼬리 물결(마디마다 늦게), 지느러미 흔들림, 시전(오른팔 들기), 포효(고개·팔 벌림), 지느러미 점등(setFins).
 * 아직 Boss 에 연결하지 않았다 (미리보기 /wh nmodel 로만 본다). 회전 부호는 게임에서 확인이 필요하다 (가정: +x 회전 = 앞으로 들어 올림).
 */
final class NargasModel implements BossAnim {

    static final float SCALE = 3.5f;
    /** 발바닥(모델 y=-16)이 엔티티 위치에 오도록 올리는 양(SCALE 에 곱하는 비율) */
    private static final float FOOT = 1.5f;
    /** 물속에 떠 있는 느낌으로 바닥에서 띄우는 높이(블록) */
    static final float LIFT = 1.0f;

    private final List<ItemDisplay> displays = new ArrayList<>();
    private final Map<String, Integer> index = new HashMap<>();
    private final Map<String, Vector3f> rot = new HashMap<>();
    private final Map<String, ItemStack> shown = new HashMap<>();
    private final Map<String, Boolean> visible = new HashMap<>();
    private int age, cast, roar, windup;
    private int fins;
    private final Map<String, Matrix4f> lastWorld = new HashMap<>();
    private float lastBob;
    private float lastYaw;
    private Location lastFeet;

    NargasModel(World w, Location feet) {
        for (NargasParts.P p : NargasParts.ALL) {
            ItemStack it = new ItemStack(Material.PAPER);
            ItemMeta meta = it.getItemMeta();
            meta.setItemModel(new NamespacedKey("woodhaven", "nargas_" + p.name()));
            it.setItemMeta(meta);
            boolean on = !p.name().endsWith("_on");
            ItemDisplay d = w.spawn(feet, ItemDisplay.class, e -> {
                e.setItemStack(on ? it : new ItemStack(Material.AIR));
                e.setPersistent(false);
                e.setViewRange(3f);
                e.setDisplayWidth(0f); // 0 이면 화면 밖 판정을 하지 않는다 (몸이 길어서 일부가 잘려 보이는 것을 막는다)
                e.setDisplayHeight(0f);
                e.setTeleportDuration(2);
                e.setInterpolationDelay(0);
                e.setInterpolationDuration(2);
                e.setBrightness(new Display.Brightness(14, 15));
            });
            index.put(p.name(), displays.size());
            displays.add(d);
            rot.put(p.name(), new Vector3f());
            shown.put(p.name(), it);
            visible.put(p.name(), on);
        }
    }

    /** 윤곽선 빛: 분신술에서 진짜 몸을 알아보게 한다 (null 이면 끈다) */
    void setGlow(org.bukkit.Color c) {
        for (ItemDisplay d : displays) {
            if (d.isDead()) continue;
            d.setGlowing(c != null);
            if (c != null) d.setGlowColorOverride(c);
        }
    }

    /** 페이즈 점등: n 개의 등 지느러미를 켠다 (0~4) */
    void setFins(int n) {
        fins = Math.max(0, Math.min(4, n));
        for (int i = 1; i <= 4; i++) {
            show("fin_" + i, i > fins);
            show("fin_" + i + "_on", i <= fins);
        }
    }

    private void show(String part, boolean on) {
        Integer i = index.get(part);
        if (i == null || visible.get(part) == on) return;
        visible.put(part, on);
        ItemDisplay d = displays.get(i);
        if (!d.isDead()) d.setItemStack(on ? shown.get(part) : new ItemStack(Material.AIR));
    }

    @Override
    public void windup(int ticks) {
        windup = ticks;
    }

    /** 시전: 오른팔(삼지창)을 겨눈다 */
    @Override
    public void cast(int ticks) {
        cast = ticks;
    }

    /** 포효: 고개를 젖히고 팔을 벌리고 지느러미를 부풀린다 */
    @Override
    public void roar(int ticks) {
        roar = ticks;
    }

    private void set(String part, float x, float y, float z) {
        Vector3f v = rot.get(part);
        if (v != null) v.set(x, y, z);
    }

    private void add(String part, float x, float y, float z) {
        Vector3f v = rot.get(part);
        if (v != null) v.add(x, y, z);
    }

    private static final String[] TAIL = {"tail_1", "tail_2", "tail_3", "tail_4"};

    /** 0.1초(2틱)마다 부른다 */
    @Override
    public void update(Location feet) {
        age += 2;
        double t = age;
        for (Vector3f v : rot.values()) v.zero();
        float breathe = (float) Math.sin(t * 0.1);
        set("chest", breathe * 1.2f, 0, 0);
        set("head", -breathe * 1.5f, (float) Math.sin(t * 0.03) * 3f, 0);
        set("arm_l", (float) Math.sin(t * 0.07) * 3f, 0, -4f + (float) Math.sin(t * 0.05) * 2f);
        set("arm_r", (float) Math.sin(t * 0.06) * 2f, 0, 3f);
        for (int i = 0; i < TAIL.length; i++) set(TAIL[i], 0, (float) Math.sin(t * 0.07 + i * 0.7) * (3f + i * 2.5f), 0);
        for (int i = 1; i <= 4; i++) {
            float sway = (float) Math.sin(t * 0.08 + i * 0.9) * 4f;
            set("fin_" + i, sway, 0, 0);
            set("fin_" + i + "_on", sway, 0, 0);
        }
        if (windup > 0) { // 몸을 살짝 웅크린다
            float k = (float) Math.sin(Math.PI * (1f - windup / 20f));
            add("chest", 6f * k, 0, 0);
            windup -= 2;
        }
        if (cast > 0) { // 오른팔을 앞으로 들어 삼지창을 겨눈다 (앞 30% 들어 올림, 뒤 30% 내림)
            float prog = 1f - cast / 30f;
            float k = prog < 0.3f ? prog / 0.3f : prog > 0.7f ? (1f - prog) / 0.3f : 1f;
            add("arm_r", 70f * k, 0, 0);
            add("chest", -5f * k, 0, 0);
            cast -= 2;
        }
        if (roar > 0) { // 포효: 고개를 젖히고 팔을 벌린다
            float k = (float) Math.sin(Math.PI * (1f - roar / 30f));
            add("head", 14f * k, 0, 0);
            add("chest", 8f * k, 0, 0);
            add("arm_r", 0, 0, 30f * k);
            add("arm_l", 0, 0, -30f * k);
            for (int i = 1; i <= 4; i++) {
                add("fin_" + i, 10f * k, 0, 0);
                add("fin_" + i + "_on", 10f * k, 0, 0);
            }
            roar -= 2;
        }
        Map<String, Matrix4f> world = new HashMap<>();
        Location at = feet.clone();
        at.setPitch(0);
        float bob = (float) (Math.sin(t * 0.1) * 0.04 * SCALE);
        lastBob = bob;
        lastYaw = at.getYaw();
        lastFeet = feet.clone();
        for (int i = 0; i < NargasParts.ALL.size(); i++) {
            NargasParts.P p = NargasParts.ALL.get(i);
            Vector3f r = rot.get(p.name());
            Matrix4f m = new Matrix4f();
            if (p.parent() != null && world.containsKey(p.parent())) m.set(world.get(p.parent()));
            m.translate(p.pivot()[0], p.pivot()[1], p.pivot()[2])
                    .rotateZ((float) Math.toRadians(r.z)).rotateY((float) Math.toRadians(r.y)).rotateX((float) Math.toRadians(r.x))
                    .translate(-p.pivot()[0], -p.pivot()[1], -p.pivot()[2]);
            world.put(p.name(), new Matrix4f(m));
            lastWorld.put(p.name(), new Matrix4f(m));
            Matrix4f w = new Matrix4f().translate(0, FOOT * SCALE + LIFT + bob, 0).scale(SCALE / 16f).translate(-8, -8, -8)
                    .mul(m).translate(-p.shift()[0], -p.shift()[1], -p.shift()[2])
                    .translate(8, 8, 8).scale(16f);
            ItemDisplay d = displays.get(i);
            if (d.isDead()) continue;
            d.teleport(at);
            d.setTransformation(new Transformation(w.getTranslation(new Vector3f()), w.getUnnormalizedRotation(new Quaternionf()),
                    w.getScale(new Vector3f()), new Quaternionf()));
        }
    }

    /** 부위 피벗에서 (dx, dy, dz) 모델 단위만큼 떨어진 점의 월드 위치 (삼지창 끝 등). 아직 update 가 한 번도 안 불렸으면 null */
    Location anchor(String part, float dx, float dy, float dz) {
        Matrix4f m = lastWorld.get(part);
        NargasParts.P pp = null;
        for (NargasParts.P q : NargasParts.ALL) if (q.name().equals(part)) pp = q;
        if (m == null || pp == null || lastFeet == null) return null;
        Vector3f p = new Vector3f(pp.pivot()[0] + dx, pp.pivot()[1] + dy, pp.pivot()[2] + dz);
        m.transformPosition(p);
        float s = SCALE / 16f;
        Vector3f local = new Vector3f((p.x - 8) * s, FOOT * SCALE + LIFT + lastBob + (p.y - 8) * s, (p.z - 8) * s);
        new Quaternionf().rotationY((float) -Math.toRadians(lastYaw)).transform(local);
        return lastFeet.clone().add(local.x, local.y, local.z);
    }

    @Override
    public String debug() {
        int valid = 0;
        for (ItemDisplay d : displays) if (d.isValid()) valid++;
        return "나르가스 모델 조각 " + displays.size() + "개, 유효 " + valid + "개, 점등 지느러미 " + fins;
    }

    @Override
    public void remove() {
        for (ItemDisplay d : displays) if (!d.isDead()) d.remove();
        displays.clear();
    }
}
