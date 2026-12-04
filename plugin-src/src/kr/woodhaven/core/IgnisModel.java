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
 * 불 보스 '이그니스'(꼬리 달린 드레이크) 3D 모델: 부위마다 ItemDisplay 하나, 부모-자식 관절로 움직인다.
 * 부위·피벗·옮긴 양은 IgnisParts(ignis_model.py 가 만든다). 모델의 머리가 +z 쪽이라 표시 방향을 180도 돌린다.
 * 연출: 숨쉬기, 날개 퍼덕임, 꼬리 물결, 꼬리 휩쓸기(tailSweep), 앞발 내려찍기(stomp), 머리 끄덕임.
 */
final class IgnisModel implements BossAnim {

    static final float SCALE = 3.0f;
    /** 몸 높이: 발바닥(모델 y=-16)이 엔티티 위치에 오도록 올리는 양(블록) */
    private static final float FOOT = 1.5f;

    private final List<ItemDisplay> displays = new ArrayList<>();
    private final Map<String, Integer> index = new HashMap<>();
    private final Map<String, Vector3f> rot = new HashMap<>(); // 부위별 회전(도): x, y, z
    private int age, sweep, stomp, roar;
    /** 마지막 update 에서 쌓은 부위별 행렬 (판정 상자 위치 계산용)과 몸 흔들림 */
    private final Map<String, Matrix4f> lastWorld = new HashMap<>();
    private float lastBob;
    private float lastYaw;
    private Location lastFeet;

    IgnisModel(World w, Location feet) {
        for (IgnisParts.P p : IgnisParts.ALL) {
            ItemStack it = new ItemStack(Material.PACKED_ICE);
            ItemMeta meta = it.getItemMeta();
            meta.setItemModel(new NamespacedKey("woodhaven", "ignis_" + p.name()));
            it.setItemMeta(meta);
            ItemDisplay d = w.spawn(feet, ItemDisplay.class, e -> {
                e.setItemStack(it);
                e.setPersistent(false);
                e.setViewRange(3f);
                e.setDisplayWidth(0f); // 0 이면 화면 밖 판정을 하지 않는다 (모델이 몸통에서 10칸 넘게 뻗어서 머리·꼬리·날개가 잘려 보이는 것을 막는다)
                e.setDisplayHeight(0f);
                e.setTeleportDuration(2);
                e.setInterpolationDelay(0);
                e.setInterpolationDuration(2);
                e.setBrightness(new Display.Brightness(14, 15));
            });
            index.put(p.name(), displays.size());
            displays.add(d);
            rot.put(p.name(), new Vector3f());
        }
    }

    @Override
    public void windup(int ticks) {
        stomp(ticks);
    }

    @Override
    public void cast(int ticks) {
        roar(ticks);
    }

    /** 꼬리 휩쓸기 연출 (tick 동안 꼬리가 한쪽에서 반대쪽으로 크게 휩쓴다) */
    @Override
    public void tailSweep(int ticks) {
        sweep = ticks;
        roar = 0;
    }

    /** 앞발을 들었다 내려찍는 연출 */
    @Override
    public void stomp(int ticks) {
        stomp = ticks;
    }

    /** 포효: 머리를 젖히고 날개를 펼친다 */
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

    private static final String[] TAIL = {"tail_1", "tail_2", "tail_3", "tail_4", "tail_5", "tail_6", "tail_7", "tail_8"};
    private static final String[] NECK = {"neck_1", "neck_2", "neck_3"};

    /** 0.1초(2틱)마다 부른다 */
    @Override
    public void update(Location feet) {
        age += 2;
        double t = age;
        for (Vector3f v : rot.values()) v.zero();
        // 숨쉬기와 목·머리 흔들림, 턱 벌림
        float breathe = (float) Math.sin(t * 0.1);
        set("torso", breathe * 0.6f, 0, 0);
        for (int i = 0; i < NECK.length; i++) set(NECK[i], (float) Math.sin(t * 0.06 + i * 0.5) * 2.5f, (float) Math.sin(t * 0.04 + i) * 3f, 0);
        set("head", -breathe * 1.2f, 0, 0);
        set("jaw", Math.max(0f, (float) Math.sin(t * 0.05)) * 3f, 0, 0);
        // 날갯짓: 오른쪽 날개는 z 회전이 음수일 때 올라가고, 왼쪽은 반대 (아래팔은 조금 늦게 따라온다)
        float flap = (float) Math.sin(t * 0.1), flap2 = (float) Math.sin(t * 0.1 - 0.7);
        set("wing_arm_r", 0, 0, -7f * flap);
        set("wing_arm_l", 0, 0, 7f * flap);
        set("wing_forearm_r", 0, 0, -5f * flap2);
        set("wing_forearm_l", 0, 0, 5f * flap2);
        // 꼬리 물결: 마디마다 조금씩 늦게
        for (int i = 0; i < TAIL.length; i++) set(TAIL[i], 0, (float) Math.sin(t * 0.07 + i * 0.6) * 4f, 0);
        if (sweep > 0) { // 꼬리를 한쪽으로 감았다가(앞 40%) 반대쪽으로 크게 휩쓴다
            float prog = 1f - sweep / 40f;
            float ang = prog < 0.4f ? -30f * (prog / 0.4f) : -30f + 60f * Math.min(1f, (prog - 0.4f) / 0.4f);
            set("pelvis", 0, ang * 0.2f, 0);
            for (int i = 0; i < TAIL.length; i++) set(TAIL[i], 0, ang * (i == 0 ? 0.4f : 0.3f), 0);
            sweep -= 2;
        }
        if (stomp > 0) { // 앞발을 번쩍 들었다(앞 60%) 내려찍는다: 앞발은 x 회전이 음수일 때 앞으로 올라간다
            float prog = 1f - stomp / 30f;
            float ang = prog < 0.6f ? -55f * (prog / 0.6f) : -55f * (1f - Math.min(1f, (prog - 0.6f) / 0.2f)) + 12f;
            set("foreleg_upper_r", ang, 0, 0);
            set("foreleg_upper_l", ang, 0, 0);
            set("foreleg_lower_r", -ang * 0.4f, 0, 0);
            set("foreleg_lower_l", -ang * 0.4f, 0, 0);
            set("torso", -4f * (prog < 0.6f ? prog / 0.6f : 0) + 4f * (prog >= 0.6f ? 1f : 0f), 0, 0);
            stomp -= 2;
        }
        if (roar > 0) { // 포효: 목을 들고 턱을 벌리고 날개를 크게 펼친다
            float k = (float) Math.sin(Math.PI * (1f - roar / 30f));
            for (String n : NECK) add(n, -8f * k, 0, 0);
            add("head", -12f * k, 0, 0);
            set("jaw", 30f * k, 0, 0);
            add("wing_arm_r", 0, 0, -16f * k);
            add("wing_arm_l", 0, 0, 16f * k);
            roar -= 2;
        }
        // 부모 순서로 행렬을 쌓는다
        Map<String, Matrix4f> world = new HashMap<>();
        Location at = feet.clone();
        at.setYaw(feet.getYaw()); // 모델의 머리가 +z 쪽이라 표시 방향을 그대로 쓰면 머리가 보스가 보는 쪽을 향한다
        at.setPitch(0);
        float bob = (float) (Math.sin(t * 0.1) * 0.03 * SCALE);
        lastBob = bob;
        lastYaw = at.getYaw();
        lastFeet = feet.clone();
        for (int i = 0; i < IgnisParts.ALL.size(); i++) {
            IgnisParts.P p = IgnisParts.ALL.get(i);
            Vector3f r = rot.get(p.name());
            Matrix4f m = new Matrix4f();
            if (p.parent() != null && world.containsKey(p.parent())) m.set(world.get(p.parent()));
            m.translate(p.pivot()[0], p.pivot()[1], p.pivot()[2])
                    .rotateZ((float) Math.toRadians(r.z)).rotateY((float) Math.toRadians(r.y)).rotateX((float) Math.toRadians(r.x))
                    .translate(-p.pivot()[0], -p.pivot()[1], -p.pivot()[2]);
            world.put(p.name(), new Matrix4f(m));
            lastWorld.put(p.name(), new Matrix4f(m));
            Matrix4f w = new Matrix4f().translate(0, FOOT * SCALE + bob, 0).scale(SCALE / 16f).translate(-8, -8, -8)
                    .mul(m).translate(-p.shift()[0], -p.shift()[1], -p.shift()[2])
                    .translate(8, 8, 8).scale(16f); // 화면에 그려지는 모델은 블록 단위(0.5 가운데)라서 모델 단위로 바꾸는 변환을 뒤에 붙인다
            ItemDisplay d = displays.get(i);
            if (d.isDead()) continue;
            d.teleport(at);
            d.setTransformation(new Transformation(w.getTranslation(new Vector3f()), w.getUnnormalizedRotation(new Quaternionf()),
                    w.getScale(new Vector3f()), new Quaternionf()));
        }
    }

    /** 부위 피벗에서 (dx, dy, dz) 모델 단위만큼 떨어진 점의 월드 위치. 아직 update 가 한 번도 안 불렸으면 null */
    Location anchor(String part, float dx, float dy, float dz) {
        Matrix4f m = lastWorld.get(part);
        IgnisParts.P pp = null;
        for (IgnisParts.P q : IgnisParts.ALL) if (q.name().equals(part)) pp = q;
        if (m == null || pp == null || lastFeet == null) return null;
        Vector3f p = new Vector3f(pp.pivot()[0] + dx, pp.pivot()[1] + dy, pp.pivot()[2] + dz);
        m.transformPosition(p);
        float s = SCALE / 16f;
        Vector3f local = new Vector3f((p.x - 8) * s, FOOT * SCALE + lastBob + (p.y - 8) * s, (p.z - 8) * s);
        new Quaternionf().rotationY((float) -Math.toRadians(lastYaw)).transform(local);
        return lastFeet.clone().add(local.x, local.y, local.z);
    }

    @Override
    public String debug() {
        int valid = 0;
        for (ItemDisplay d : displays) if (d.isValid()) valid++;
        return "ignis 모델 조각 " + displays.size() + "개, 유효 " + valid + "개";
    }

    @Override
    public void remove() {
        for (ItemDisplay d : displays) if (!d.isDead()) d.remove();
        displays.clear();
    }
}
