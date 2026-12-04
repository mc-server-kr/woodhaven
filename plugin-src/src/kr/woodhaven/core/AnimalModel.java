package kr.woodhaven.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.joml.Matrix4f;

/**
 * 수렵 섬 동물 모델: 부위마다 ItemDisplay 하나(리소스팩 woodhaven:<종>_m_<부위>, animal_models.py 가 만든다)를 몸(투명한 바닐라 몹) 위치에 겹쳐 놓고,
 * 2틱마다 위치·방향과 부위 회전을 갱신한다. 부모-자식 관절은 AnimalParts 의 순서대로 행렬을 곱한다.
 * 동작: 네발 동물은 속도에 따라 대각선 걸음, 고개 끄덕임, 공격 예고(사슴 고개 숙이기·멧돼지 머리 낮추기·늑대 웅크리기),
 * 독수리는 날갯짓, 상어는 꼬리를 좌우로 친다. 모델 좌표는 BossModel 과 같다 (앞면 -z, 발바닥이 엔티티 위치).
 */
final class AnimalModel {

    private final String species;
    private final float scale;
    private float lift;
    private final List<AnimalParts.P> parts;
    private final List<ItemDisplay> displays = new ArrayList<>();
    private Location last;
    private double phase, amp;
    private int age, windup;
    /** 이로치: 몸 둘레에 반짝이 입자 */
    private final boolean shiny;

    /** 등 윗면 높이(모델 픽셀): 탄 사람이 여기에 앉도록 날고 헤엄치는 탈것의 모델 높이를 맞춘다 */
    private static final Map<String, Float> BACK = Map.of("eagle", 11.6f, "shark", 12.6f);
    /** 앉는 자리(모델 픽셀 z): 독수리는 날개가 붙은 어깨 위, 상어는 등지느러미 바로 뒤. 몸의 기준점이 이 자리에 오게 모델을 민다 */
    private static final Map<String, Float> SEAT_Z = Map.of("eagle", 3f, "shark", 6f);
    private float seatShift;
    /** 탈것 모델 배율 (야생 4배의 절반) */
    static final float MOUNT_SIZE = 2f;
    /**
     * 탄 플레이어는 발 위치(엔티티 좌표)가 탈것의 탑승 지점보다 0.6칸 아래에 놓이고, 앉은 자세의 엉덩이는 발 위치 + 0.6 쯤에 그려진다.
     * 등 윗면을 발 위치에 맞추면 0.6칸 떠 보이므로, 등 윗면 = 발 위치 + 이 값.
     */
    static final float RIDER_HIP = 0.6f;

    AnimalModel(Entity host, String species, boolean rare) {
        this(host, species, rare, false);
    }

    AnimalModel(Entity host, String species, boolean rare, boolean mounted) {
        this.species = species;
        this.shiny = rare;
        this.parts = AnimalParts.ALL.get(species);
        float base = switch (species) {
            case "boar" -> 1.15f;
            case "wolf" -> 1.3f;
            case "eagle" -> 1.3f;
            case "shark" -> 1.7f;
            default -> 1.0f;
        } * (mounted ? MOUNT_SIZE : 4f); // 야생은 4배 (몸 판정도 HuntLife.Species.size 로 같이 키운다), 탈것은 2배
        scale = base * (rare ? 1.4f : 1f);
        if (mounted && BACK.containsKey(species)) { // 탄 사람의 엉덩이가 모델 등 위에 오게
            lift = (float) host.getHeight() + RIDER_HIP - BACK.get(species) / 16f * scale - 0.05f;
            seatShift = (8 - SEAT_Z.get(species)) / 16f;
        } else {
            lift = switch (species) {
                case "shark" -> -0.35f * scale;
                case "eagle" -> -0.2f;
                default -> 0f;
            };
        }
        Location at = host.getLocation();
        for (AnimalParts.P p : parts) {
            ItemStack it = new ItemStack(Material.PAPER);
            ItemMeta meta = it.getItemMeta();
            meta.setItemModel(new NamespacedKey("woodhaven", species + (rare ? "_s" : "") + "_m_" + p.name())); // 이로치는 전용 색 모델
            it.setItemMeta(meta);
            displays.add(host.getWorld().spawn(at, ItemDisplay.class, d -> {
                d.setItemStack(it);
                d.setPersistent(false);
                d.setViewRange(1.2f);
                d.setDisplayWidth(4f);
                d.setDisplayHeight(4f);
                d.setTeleportDuration(2);
                d.setInterpolationDelay(0);
                d.setInterpolationDuration(2);
                d.setBrightness(null);
            }));
        }
        last = at.clone();
        update(host);
    }

    /** 공격 예고 자세를 ticks 동안 */
    void windup(int ticks) {
        windup = ticks;
    }

    /** 2틱마다 부른다. 몸이 없어졌으면 false (모델을 치워야 함) */
    boolean update(Entity host) {
        if (!host.isValid()) return false;
        age += 2;
        Location at = host.getLocation();
        double dx = at.getX() - last.getX(), dz = at.getZ() - last.getZ();
        double speed = Math.sqrt(dx * dx + dz * dz);
        last = at.clone();
        amp += (Math.min(1, speed / 0.25) * 38 - amp) * 0.4;
        phase += 0.3 + speed * 2.4;
        if (windup > 0) windup -= 2;
        if (shiny && age % 4 == 0) sparkle(at);

        Map<String, Double> ang = new HashMap<>();
        double swing = Math.sin(phase) * amp;
        ang.put("leg_fl", swing);
        ang.put("leg_br", swing);
        ang.put("leg_fr", -swing);
        ang.put("leg_bl", -swing);
        switch (species) {
            case "deer" -> {
                ang.put("neck", windup > 0 ? 45.0 : Math.sin(age * 0.05) * 3);
                ang.put("head", windup > 0 ? 20.0 : Math.sin(age * 0.07 + 1) * 4);
            }
            case "boar" -> ang.put("head", windup > 0 ? 25.0 : Math.sin(age * 0.06) * 4 + Math.sin(phase) * amp * 0.1);
            case "wolf" -> {
                ang.put("head", windup > 0 ? -12.0 : Math.sin(age * 0.06) * 4);
                ang.put("tail", Math.sin(age * 0.2) * 10 - (windup > 0 ? 25 : 0));
                if (windup > 0) ang.put("body", 8.0); // 앞으로 웅크림
            }
            case "eagle" -> {
                double flap = Math.sin(age * (speed > 0.3 ? 0.45 : 0.75)) * (speed > 0.3 ? 18 : 35);
                ang.put("wing_l", flap);
                ang.put("wing_r", -flap);
                ang.put("head", Math.sin(age * 0.05) * 6);
            }
            case "shark" -> {
                double sway = Math.sin(age * (0.25 + speed)) * (14 + Math.min(1, speed / 0.3) * 18);
                ang.put("tail", sway);
                ang.put("tail_fin", sway * 0.9);
                ang.put("head", -sway * 0.25);
            }
            default -> { }
        }

        Location pos = at.clone();
        pos.setPitch(0);
        Map<String, Matrix4f> world = new HashMap<>();
        Matrix4f base = new Matrix4f().translate(0, lift, 0).scale(scale).translate(0, 1.5f, seatShift);
        for (int i = 0; i < parts.size(); i++) {
            AnimalParts.P p = parts.get(i);
            Matrix4f parent = p.parent() == null ? base : world.getOrDefault(p.parent(), base);
            float px = (p.pivot()[0] - 8) / 16f, py = (p.pivot()[1] - 24) / 16f, pz = (p.pivot()[2] - 8) / 16f;
            float a = (float) Math.toRadians(ang.getOrDefault(p.name(), 0.0));
            Matrix4f local = new Matrix4f().translate(px, py, pz);
            switch (p.axis()) {
                case 'z' -> local.rotateZ(a);
                case 'y' -> local.rotateY(a);
                default -> local.rotateX(a);
            }
            local.translate(-px, -py, -pz);
            Matrix4f m = new Matrix4f(parent).mul(local);
            world.put(p.name(), m);
            ItemDisplay d = displays.get(i);
            if (!d.isValid()) continue;
            d.teleport(pos);
            d.setTransformationMatrix(m);
        }
        return true;
    }

    /** 이로치 반짝임: 모델 크기 안의 무작위 자리에서 흰 반짝이(끝 막대)와 작은 불꽃이 피어오른다 */
    private void sparkle(Location at) {
        java.util.concurrent.ThreadLocalRandom r = java.util.concurrent.ThreadLocalRandom.current();
        double w = scale * 0.6, h = scale * (species.equals("eagle") || species.equals("shark") ? 0.8 : 1.3);
        for (int i = 0; i < 3; i++) {
            Location p = at.clone().add(r.nextDouble(-w, w), lift + r.nextDouble(0.2, h), r.nextDouble(-w, w));
            at.getWorld().spawnParticle(i == 0 ? org.bukkit.Particle.END_ROD : org.bukkit.Particle.ELECTRIC_SPARK, p, 1, 0.05, 0.05, 0.05, 0.01);
        }
        if (age % 12 == 0) at.getWorld().spawnParticle(org.bukkit.Particle.WAX_ON, at.clone().add(0, lift + h * 0.6, 0), 4, w * 0.6, h * 0.3, w * 0.6, 0);
    }

    // ------------------------------------------------------------ 점검용

    /** 등 윗면 높이(모델 픽셀): 사슴 등줄기, 멧돼지 어깨 혹, 늑대 등 안장, 독수리 등, 상어 등 */
    private static final Map<String, Float> BACK_ALL = Map.of("deer", 21.4f, "boar", 16.5f, "wolf", 16.7f, "eagle", 11.6f, "shark", 12.6f);

    int parts() {
        return parts.size();
    }

    int liveDisplays() {
        int n = 0;
        for (ItemDisplay d : displays) if (d.isValid()) n++;
        return n;
    }

    double backTopY(Entity host) {
        return host.getLocation().getY() + lift + BACK_ALL.get(species) / 16f * scale;
    }

    /** 몸 위치에서 모델 등 윗면까지 높이 */
    double backOffset() {
        return lift + BACK_ALL.get(species) / 16f * scale;
    }

    /** 날고 헤엄치는 탈것: 실제로 앉은 높이(탄 사람 발 위치, 몸 위치 기준)의 엉덩이 자리에 모델 등이 오게 */
    void fitSeat(double seat) {
        lift = (float) (seat + RIDER_HIP - BACK_ALL.get(species) / 16f * scale - 0.05);
    }

    double maxOffset(Location at) {
        double m = 0;
        for (ItemDisplay d : displays) if (d.isValid()) m = Math.max(m, d.getLocation().distance(at));
        return m;
    }

    void remove() {
        for (ItemDisplay d : displays) if (d.isValid()) d.remove();
        displays.clear();
    }
}
