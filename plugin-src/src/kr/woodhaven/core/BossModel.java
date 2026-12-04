package kr.woodhaven.core;

import java.util.ArrayList;
import java.util.List;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 보스 3D 모델(서리 거인 frost, 고목의 수호자 root): 부위마다 아이템 디스플레이 하나(리소스팩 모델 woodhaven:<prefix>_부위)를 거인 위치에 겹쳐 놓고,
 * 0.1초마다 위치·방향과 부위별 회전(다리·팔은 관절 기준)을 갱신한다. 실제 몸(체력·피격)은 보이지 않는 철 골렘이다.
 * 모델 좌표는 frost_model.py 와 같다: 발바닥 y=-16, 한가운데 (8, 8), 앞면 -z. 전체를 SCALE 배로 키운다.
 */
final class BossModel implements BossAnim {

    /** 부위 이름, 회전 관절(모델 픽셀 x,y,z; 없으면 null), 항상 밝게 */
    private record Part(String id, double[] pivot, boolean bright) {}

    /** 테라크(돌·모래 정령, terrak_stone_spirit_v1): 다리 없이 모래 소용돌이 위에 떠 있다. 모델 파일 그대로(바닥 y=0, 가운데 8,8, 앞면 -z)라서
     *  관절은 manifest 의 그룹 Origin 그대로. 손에 든 바위(held_boulder)는 오른팔(armr)과 같은 관절로 함께 돈다.
     *  떠 있는 돌(float_stones)·모래 소용돌이(sand_vortex)·허리 바위 고리(orbit_rocks)는 제자리에서 세로축으로 돈다.
     *  보강 부위(terrak_model_plus.py): 가슴판 두 장(plate_l/plate_r)이 핵 노출 때 바깥 경첩을 축으로 앞쪽으로 열리고, 그 뒤의 큰 결정(core_heart)이 드러난다 */
    private static final List<Part> TERRAK_PARTS = List.of(
            new Part("sand_vortex", new double[]{8, 0, 8}, false),
            new Part("float_stones", new double[]{8, 9, 8}, false),
            new Part("orbit_rocks", new double[]{8, 6, 8}, false),
            new Part("torso", null, false),
            new Part("head", null, false),
            new Part("arml", new double[]{20, 22, 8}, false),
            new Part("armr", new double[]{-3, 23, 8}, false),
            new Part("held_boulder", new double[]{-3, 23, 8}, false),
            new Part("glow", null, true),
            new Part("core_heart", null, true),
            new Part("plate_l", new double[]{3.6, 18, 0.2}, false),
            new Part("plate_r", new double[]{12.4, 18, 0.2}, false));

    /** 서리 거인: Blockbench 모델(models/frost_golem)의 그룹 Origin, 발바닥 기준 y를 -16 옮긴 값 */
    private static final List<Part> FROST_PARTS = List.of(
            new Part("legl", new double[]{13, -6, 9}, false),
            new Part("legr", new double[]{3, -6, 9}, false),
            new Part("torso", null, false),
            new Part("head", null, false),
            new Part("arml", new double[]{19, 6, 9}, false),
            new Part("armr", new double[]{-3, 6, 9}, false),
            new Part("glow", null, true));

    /** 고목의 수호자: Blockbench 모델(models/root_guardian)의 그룹 Origin, 발바닥 기준 y를 -16 옮긴 값 */
    private static final List<Part> ROOT_PARTS = List.of(
            new Part("legl", new double[]{13, -5, 9}, false),
            new Part("legr", new double[]{3, -5, 9}, false),
            new Part("torso", null, false),
            new Part("head", null, false),
            new Part("arml", new double[]{19, 5, 9}, false),
            new Part("armr", new double[]{-3, 5, 9}, false),
            new Part("glow", null, true));

    /** 달빛 마녀(최종 슬림 v2): models/moonlight_witch/manifest.json 의 그룹 Origin 에서 발바닥 기준 y 를 -16 옮긴 값.
     *  legl (9.36, 9.04, 8) legr (6.64, 9.04, 8) arml (10.72, 20.34, 8) armr (5.28, 20.34, 8). 지팡이와 보석은 armr 에 들어 있다 */
    private static final List<Part> WITCH_PARTS = List.of(
            new Part("legl", new double[]{9.36, -6.96, 8}, false),
            new Part("legr", new double[]{6.64, -6.96, 8}, false),
            new Part("torso", null, false),
            new Part("head", null, false),
            new Part("arml", new double[]{10.72, 4.34, 8}, false),
            new Part("armr", new double[]{5.28, 4.34, 8}, false),
            new Part("glow", null, true));

    private final List<Part> PARTS;

    /** 확대 배율과 확대 전 모델 키(블록): 두 보스 모두 32픽셀=2블록 모델을 3배로 */
    static float scaleOf(String prefix) {
        return prefix.equals("terrak") ? 4.5f : 3.0f;
    }

    static double heightOf(String prefix) {
        return 2.0;
    }

    /** 모델 바닥(모델 픽셀 y): 예전 모델은 발바닥 y=-16, 테라크는 모델 파일 그대로 y=0 */
    private static double footOf(String prefix) {
        return prefix.equals("terrak") ? 0 : -16;
    }

    private final float SCALE;
    /** 마녀는 바닥에서 살짝 떠 있다 (모델 파일은 발바닥 y=0 기준) */
    private final float lift;

    private final List<ItemDisplay> displays = new ArrayList<>();
    private Location lastPos;
    private double phase;
    private double legAmp, legL, legR, armL, armR;
    /** 남은 틱: 내려찍기 준비(오른팔 번쩍), 내려찍는 중, 두 팔 모으기(시전) */
    private int windup, slam, cast;
    private int age;
    /** 테라크: 손에 바위를 들고 있나, 가슴 핵이 드러나 지친 자세인가, 소용돌이·돌 회전 각도 */
    private boolean boulder = true, exposed;
    private double spin, plateOpen;
    private int smash, smashLen, sweep, sweepLen;
    private float lastYaw;
    private double lastBob;

    private final String prefix;

    BossModel(World w, Location feet, String prefix) {
        this.prefix = prefix;
        SCALE = scaleOf(prefix);
        PARTS = prefix.equals("root") ? ROOT_PARTS : prefix.equals("witch") ? WITCH_PARTS : prefix.equals("terrak") ? TERRAK_PARTS : FROST_PARTS;
        lift = prefix.equals("witch") ? 0.15f * SCALE : prefix.equals("terrak") ? 0.4f : 0f;
        for (Part p : PARTS) {
            ItemStack it = new ItemStack(Material.PACKED_ICE);
            ItemMeta meta = it.getItemMeta();
            meta.setItemModel(new NamespacedKey("woodhaven", prefix + "_" + p.id()));
            it.setItemMeta(meta);
            ItemDisplay d = w.spawn(feet, ItemDisplay.class, e -> {
                e.setItemStack(it);
                e.setPersistent(false);
                e.setViewRange(3f);
                e.setDisplayWidth(prefix.equals("terrak") ? 16f : 14f);
                e.setDisplayHeight(16f);
                e.setTeleportDuration(2);
                e.setInterpolationDelay(0);
                e.setInterpolationDuration(2);
                e.setBrightness(p.bright() ? new Display.Brightness(15, 15) : new Display.Brightness(13, 15));
            });
            displays.add(d);
        }
        lastPos = feet.clone();
    }

    @Override
    public void windup(int ticks) {
        windup = ticks;
    }

    @Override
    public void cast(int ticks) {
        cast = ticks;
    }

    /** 테라크: 오른손의 바위를 보이거나 감춘다 (던지는 순간 감추고, 다시 모으면 보인다) */
    void boulder(boolean show) {
        boulder = show;
    }

    /** 테라크: 두 주먹을 들어 올렸다가(앞 절반) 바닥을 내려찍는다(뒤 절반) — 지진 파동 */
    void smash(int ticks) {
        smash = ticks;
        smashLen = Math.max(2, ticks);
    }

    /** 테라크: 오른팔을 들었다가(앞 절반) 바닥을 따라 휩쓴다(뒤 절반) — 모래 쓸기 */
    void sweep(int ticks) {
        sweep = ticks;
        sweepLen = Math.max(2, ticks);
    }

    /** 테라크: 가슴 핵이 드러난 동안 두 팔을 늘어뜨린 지친 자세 */
    void exposed(boolean on) {
        exposed = on;
    }

    /** 0.1초(2틱)마다 부른다 */
    @Override
    public void update(Location feet) {
        age += 2;
        double dx = feet.getX() - lastPos.getX(), dz = feet.getZ() - lastPos.getZ();
        double speed = Math.sqrt(dx * dx + dz * dz); // 2틱 동안 간 거리
        lastPos = feet.clone();
        // 걷기: 속도에 따라 다리·팔이 흔들린다
        double targetAmp = Math.min(1, speed / 0.25) * 32;
        legAmp += (targetAmp - legAmp) * 0.4;
        phase += 0.25 + speed * 2.2;
        double swing = Math.sin(phase) * legAmp;
        double tL = swing, tR = -swing, aL = -swing * 0.6, aR = swing * 0.5 - 6; // 오른팔은 망치 때문에 살짝 내림
        boolean terrak = prefix.equals("terrak"); // 테라크는 아래에서 따로 (던지기 동작)
        if (!terrak && windup > 0) { // 오른팔(망치)을 뒤로 번쩍
            windup -= 2;
            aR = -150;
            if (windup <= 0) slam = 8;
        } else if (!terrak && slam > 0) { // 내려찍기
            slam -= 2;
            aR = 75;
        }
        if (prefix.equals("witch")) { // 마녀: 걷지 않고 떠 있다. 다리는 살짝 흔들리고 지팡이 든 오른팔과 펼친 왼팔이 천천히 흔들린다
            windup = 0;
            slam = 0;
            tL = Math.sin(age * 0.09) * 4;
            tR = -tL;
            aL = -18 + Math.sin(age * 0.07) * 6;
            aR = 6 + Math.sin(age * 0.08) * 4;
        }
        if (prefix.equals("terrak")) { // 테라크: 걷지 않는다. 기본 자세가 바위를 든 투석 준비 자세라서 0 이 '들고 있음'
            tL = 0;
            tR = 0;
            aL = Math.sin(age * 0.06) * 4;
            aR = Math.sin(age * 0.05) * 3;
            if (windup > 0) { // 던지기 직전: 바위를 든 팔을 뒤로 더 젖힌다
                windup -= 2;
                aR = -28;
                if (windup <= 0) slam = 10;
            } else if (slam > 0) { // 던지는 동작: 팔을 앞으로 휘두른다
                slam -= 2;
                aR = 70;
            }
            if (smash > 0) {
                smash -= 2;
                aL = smash > smashLen / 2 ? -75 : 65;
                aR = aL;
            } else if (sweep > 0) {
                sweep -= 2;
                aR = sweep > sweepLen / 2 ? -45 : 85;
            }
            if (exposed) { // 핵 노출: 두 팔을 늘어뜨린다
                aL = 35;
                aR = 45;
            }
            spin += exposed ? 1.5 : 9; // 모래 소용돌이 (노출 중에는 거의 멈춘다)
            plateOpen += ((exposed ? 1 : 0) - plateOpen) * 0.25; // 가슴판이 천천히 열리고 닫힌다
        }
        if (cast > 0) { // 두 팔을 앞으로 모아 올린다 (테라크는 모래폭풍을 부르며 왼손만 펼친다)
            cast -= 2;
            aL = prefix.equals("terrak") ? -60 : -70;
            if (!prefix.equals("terrak")) aR = -70;
        }
        legL += (tL - legL) * 0.5;
        legR += (tR - legR) * 0.5;
        armL += (aL - armL) * 0.5;
        armR += (aR - armR) * ((windup > 0 || slam > 0 || sweep > 0) ? 0.7 : 0.5);
        double bob = Math.sin(age * 0.12) * (prefix.equals("witch") ? 0.05 : prefix.equals("terrak") ? 0.04 : 0.02) * SCALE; // 숨쉬는 듯한 흔들림 (마녀·테라크는 떠 있어서 조금 크게)
        lastBob = bob;
        lastYaw = feet.getYaw();

        Location at = feet.clone();
        at.setYaw(feet.getYaw()); // Blockbench 모델의 앞면(-z)이 거인이 보는 쪽을 향한다
        at.setPitch(0);
        for (int i = 0; i < PARTS.size(); i++) {
            Part p = PARTS.get(i);
            ItemDisplay d = displays.get(i);
            if (d.isDead()) continue;
            double ang = switch (p.id()) {
                case "legl" -> legL;
                case "legr" -> legR;
                case "arml" -> armL;
                case "armr", "held_boulder" -> armR;
                case "sand_vortex" -> spin;
                case "float_stones" -> -spin * 0.35;
                case "orbit_rocks" -> spin * 0.18;
                case "plate_l" -> plateOpen * 70; // 앞쪽(-z)으로 문처럼 열린다
                case "plate_r" -> -plateOpen * 70;
                default -> 0;
            };
            d.teleport(at);
            Transformation tf = transform(p, ang, bob);
            if (p.id().equals("held_boulder") && !boulder) { // 던진 뒤: 바위를 감춘다 (0 크기)
                tf = new Transformation(tf.getTranslation(), tf.getLeftRotation(), new Vector3f(0.001f), tf.getRightRotation());
            } else if (p.id().equals("glow") && exposed) { // 핵 노출: 가슴 핵이 조금 커졌다 작아졌다 한다
                float g = (float) (SCALE * (1.06 + Math.sin(age * 0.5) * 0.04));
                tf = new Transformation(tf.getTranslation(), tf.getLeftRotation(), new Vector3f(g, g, g), tf.getRightRotation());
            }
            d.setTransformation(tf);
        }
    }

    /** 세로축으로 도는 부위 (테라크의 소용돌이·떠 있는 돌·바위 고리, 경첩으로 열리는 가슴판) */
    private static boolean spins(Part p) {
        return switch (p.id()) {
            case "sand_vortex", "float_stones", "orbit_rocks", "plate_l", "plate_r" -> true;
            default -> false;
        };
    }

    private Transformation transform(Part p, double angleDeg, double bob) {
        float s = SCALE;
        Quaternionf q = spins(p) ? new Quaternionf().rotateY((float) Math.toRadians(angleDeg)) : new Quaternionf().rotateX((float) Math.toRadians(angleDeg));
        // 바닥(예전 모델 y=-16 → 중심 기준 -1.5블록, 테라크 y=0 → -0.5블록)이 엔티티 위치에 오도록 올린다
        Vector3f t = new Vector3f(0, (float) ((8 - footOf(prefix)) / 16.0) * s + (float) bob + lift, 0);
        if (p.pivot() != null) {
            Vector3f pv = new Vector3f((float) (p.pivot()[0] - 8) / 16f * s, (float) (p.pivot()[1] - 8) / 16f * s,
                    (float) (p.pivot()[2] - 8) / 16f * s);
            Vector3f rotated = new Vector3f(pv).rotate(q);
            t.add(pv).sub(rotated);
        }
        return new Transformation(t, q, new Vector3f(s, s, s), new Quaternionf());
    }

    /** 모델 안의 한 점(모델 픽셀)이 지금 월드 어디에 있나. 팔 부위를 주면 그 팔의 관절 회전을 반영한다 (테라크 손의 바위 자리 등).
     *  아이템 디스플레이는 모델 앞면(-z)이 보는 쪽을 향하므로 x·z 를 뒤집은 뒤 몸 방향(yaw)으로 돌린다 */
    Location point(String part, double px, double py, double pz) {
        if (lastPos == null) return null;
        float s = SCALE;
        Vector3f v = new Vector3f((float) (px - 8) / 16f * s, (float) (py - 8) / 16f * s, (float) (pz - 8) / 16f * s);
        for (Part p : PARTS) {
            if (!p.id().equals(part) || p.pivot() == null || spins(p)) continue;
            double ang = part.equals("arml") ? armL : part.equals("armr") || part.equals("held_boulder") ? armR : 0;
            Vector3f pv = new Vector3f((float) (p.pivot()[0] - 8) / 16f * s, (float) (p.pivot()[1] - 8) / 16f * s, (float) (p.pivot()[2] - 8) / 16f * s);
            v.sub(pv).rotate(new Quaternionf().rotateX((float) Math.toRadians(ang))).add(pv);
        }
        v.add(0, (float) ((8 - footOf(prefix)) / 16.0) * s + (float) lastBob + lift, 0);
        Vector3f w = new Vector3f(-v.x, v.y, -v.z);
        new Quaternionf().rotationY((float) -Math.toRadians(lastYaw)).transform(w);
        return lastPos.clone().add(w.x, w.y, w.z);
    }

    /** 점검용: 모델 조각 수와 살아 있는 수, 첫 조각의 위치 */
    @Override
    public String debug() {
        int valid = 0;
        for (ItemDisplay d : displays) if (d.isValid()) valid++;
        ItemDisplay first = displays.isEmpty() ? null : displays.get(0);
        return prefix + " 모델 조각 " + displays.size() + "개, 유효 " + valid + "개, 첫 조각 위치 "
                + (first == null ? "-" : first.getLocation().getBlockX() + "," + first.getLocation().getBlockY() + "," + first.getLocation().getBlockZ());
    }

    @Override
    public void remove() {
        for (ItemDisplay d : displays) {
            if (!d.isDead()) d.remove();
        }
        displays.clear();
    }
}
