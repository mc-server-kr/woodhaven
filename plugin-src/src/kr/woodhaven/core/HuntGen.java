package kr.woodhaven.core;

import java.util.List;
import java.util.Random;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Biome;
import org.bukkit.generator.BiomeProvider;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.generator.WorldInfo;

/**
 * 수렵의 섬 지형 생성기. 서식지 5곳을 타원 영역으로 두고 노이즈로 높이를 만든다 (결정적이라 같은 좌표는 항상 같은 높이).
 * 청크는 플레이어가 갈 때만 만들어지므로 1000x1000 전체를 미리 만들지 않는다.
 * 수면 높이 63 (물 블록은 y<=62), 야영지 바닥은 풀 블록이 y=64 로 평평하다.
 */
final class HuntGen extends ChunkGenerator {

    static final int SEA = 63;          // 해수면 (물 블록은 SEA-1 까지)
    static final int PAD = 64;          // 야영지 바닥 윗면 블록 y
    static final double S = 0.5;        // 맵 축척: 처음 설계(2000x2000)의 절반 -> 1000x1000
    static final int SIZE = 1000;
    static final int CAMP_X = -338, CAMP_Z = 288;

    /** 서식지 영역: 중심, 반지름(타원), 가장자리 높이~중심 높이, 생물 군계 */
    record Region(String id, int cx, int cz, int rx, int rz, int lo, int hi) {}

    private static final Region[] REGIONS = {
        new Region("camp", CAMP_X, CAMP_Z, 130, 100, 64, 70),
        new Region("meadow", -278, 98, 165, 150, 66, 92),
        new Region("forest", 12, 22, 150, 160, 72, 118),
        new Region("grey", -282, -255, 150, 175, 98, 176),
        new Region("cliff", 245, -290, 175, 150, 112, 150),
        // 서식지를 땅으로 잇는 길목 (바다로 끊기지 않게)
        new Region("coast", CAMP_X, 235, 120, 50, 64, 68),
        new Region("valley", -125, 75, 55, 75, 70, 82),
        new Region("pass_w", -240, -75, 75, 55, 80, 110),
        new Region("pass_n", -165, -115, 65, 60, 88, 120),
        new Region("pass_e", 65, -130, 70, 50, 88, 110),
        new Region("pass_e2", 150, -200, 70, 55, 100, 135),
        // 컨셉 이미지의 U자 만: 동쪽 팔(절벽에서 아래로)과 남쪽 암초 섬 줄이 푸른 이빨 해역을 감싼다
        new Region("east_arm", 400, -70, 82, 255, 70, 104),
        new Region("isle", -100, 455, 45, 34, 66, 78),
        new Region("isle", 0, 466, 40, 30, 66, 76),
        new Region("isle", 100, 458, 52, 34, 66, 80),
        new Region("isle", 205, 440, 50, 36, 68, 84),
        new Region("isle", 305, 415, 46, 44, 68, 86),
        new Region("isle", 385, 345, 40, 58, 68, 90),
        // 북서쪽 바다의 작은 섬
        new Region("isle", -440, -430, 36, 30, 66, 82),
        new Region("isle", -372, -466, 28, 24, 66, 78),
        new Region("isle", -468, -338, 22, 28, 66, 76),
    };

    private static Biome biomeFor(String id) {
        return switch (id) {
            case "meadow" -> Biome.MEADOW;
            case "forest", "valley", "pass_e", "pass_e2" -> Biome.FOREST;
            case "grey", "pass_w", "pass_n" -> Biome.TAIGA;
            case "cliff", "east_arm" -> Biome.STONY_PEAKS;
            case "isle" -> Biome.STONY_SHORE;
            default -> Biome.PLAINS;
        };
    }

    static final int SEED = 7312;

    // ---- 값 노이즈 ----
    static double hash(int x, int z, int s) {
        int h = x * 374761393 + z * 668265263 + s * 1442695041;
        h = (h ^ (h >>> 13)) * 1274126177;
        h ^= h >>> 16;
        return (h & 0xffffff) / 16777216.0;
    }

    private static double smooth(double t) {
        return t * t * (3 - 2 * t);
    }

    private static double vnoise(double x, double z, int s) {
        int xi = (int) Math.floor(x), zi = (int) Math.floor(z);
        double fx = smooth(x - xi), fz = smooth(z - zi);
        double a = hash(xi, zi, s), b = hash(xi + 1, zi, s), c = hash(xi, zi + 1, s), d = hash(xi + 1, zi + 1, s);
        return (a + (b - a) * fx) + ((c + (d - c) * fx) - (a + (b - a) * fx)) * fz;
    }

    static double fbm(double x, double z, int s, double scale, int oct) {
        double sum = 0, amp = 1, norm = 0;
        for (int i = 0; i < oct; i++) {
            sum += amp * vnoise(x / scale, z / scale, s + i * 31);
            norm += amp;
            amp *= 0.5;
            scale *= 0.5;
        }
        return sum / norm;
    }

    static double clamp01(double v) {
        return v < 0 ? 0 : Math.min(v, 1);
    }

    private static double step(double lo, double hi, double v) {
        return smooth(clamp01((v - lo) / (hi - lo)));
    }

    /** 영역 계산 결과 */
    record Terr(int h, double cover, Region main, boolean pad, double flat) {}


    /** 나무를 심지 않는 장소: 공터와 랜드마크 둘레 (x, z, 반지름) */
    static final int[][] KEEP = {
        {10, 30, 16}, {-50, -40, 14}, {110, 40, 14}, {-250, 170, 9}, {-320, 120, 12}, {-380, 40, 10}, {-300, 5, 10},
        {55, 70, 10}, {-20, 90, 7}, {60, -10, 7}, {100, 110, 7}, {-70, 60, 8}, {90, -70, 8}, {-30, -90, 8},
        {-300, -200, 9}, {-380, -300, 8}, {-210, -330, 8}, {-330, -130, 8}, {-250, -270, 8}, {-345, 15, 8}, {-330, 92, 17}, {-330, 76, 9}, {-250, 168, 12}, {-215, 178, 9}, {-200, 148, 12}, {-299, 123, 8}, {-332, 200, 9},
    };

    /** 하늘 절벽 봉우리 3개: 중심 x, z, 반지름, 높이 보탬 */
    static final int[][] PEAKS = {{215, -335, 85, 100}, {295, -265, 70, 72}, {255, -395, 65, 55}};

    private static double peakBump(int x, int z, double cover) {
        if (cover < 0.5) return 0;
        double sum = 0;
        for (int[] pk : PEAKS) {
            double d = Math.sqrt((double) (x - pk[0]) * (x - pk[0]) + (double) (z - pk[1]) * (z - pk[1])) / pk[2];
            if (d >= 1) continue;
            double rough = 1 + (fbm(x, z, SEED + 61, 22, 3) - 0.5) * 0.35;
            sum += pk[3] * Math.pow(1 - d, 0.75) * rough;
        }
        return sum;
    }

    private static Terr rawTerrain(int x, int z) {
        double warpX = (fbm(x, z, SEED + 3, 110, 3) - 0.5) * 60;
        double warpZ = (fbm(x, z, SEED + 5, 110, 3) - 0.5) * 60;
        double wx = x + warpX, wz = z + warpZ;
        double sumW = 0, sumWH = 0, wsq = 0, best = -1, reach = -9, cliffW = 0, meadowW = 0;
        Region main = null;
        for (Region r : REGIONS) {
            double dx = (wx - r.cx) / r.rx, dz = (wz - r.cz) / r.rz;
            double d = Math.sqrt(dx * dx + dz * dz);
            reach = Math.max(reach, 1 - d);
            double w = clamp01(1 - d);
            if (w <= 0) continue;
            if (r.id.equals("cliff") || r.id.equals("east_arm")) cliffW = Math.max(cliffW, w);
            if (r.id.equals("meadow") || r.id.equals("coast")) meadowW = Math.max(meadowW, w);
            double rough = fbm(x, z, SEED + r.cx, 80, 4);
            double ridge = 1 - Math.abs(fbm(x, z, SEED + r.cz + 9, 90, 3) * 2 - 1);
            double g = r.id.equals("cliff") ? clamp01(0.5 * ridge + 0.7 * (1 - d) * rough * 1.3 + 0.2)
                    : clamp01(0.55 * rough + 0.6 * (1 - d));
            double hh = r.lo + (r.hi - r.lo) * g;
            double ww = w * w + 1e-6;
            sumW += w;
            sumWH += ww * hh;
            wsq += ww;
            if (w > best) { best = w; main = r; }
        }
        double cover = clamp01(Math.min(1, sumW * 2.6) + (fbm(x, z, SEED + 13, 45, 3) - 0.5) * 0.3); // 해안선 요철(만과 곶)
        double land = wsq > 0 ? sumWH / wsq : SEA;
        // 바다 바닥: 해안에서 멀어질수록 깊어진다 (얕은 만 -> 일반 해역 -> 깊은 수로)
        double shelf = clamp01(1 + reach * 1.15);
        double floor = 22 + 34 * Math.pow(shelf, 1.5) + (fbm(x, z, SEED + 11, 60, 3) - 0.5) * 7;
        double h = floor + (land - floor) * step(0.22, 0.5, cover);
        h += peakBump(x, z, cover);
        // 초원: 완만하게 굽이치는 언덕 (달리기 좋은 넓은 비탈)
        if (meadowW > 0.2) h += (fbm(x, z, SEED + 90, 75, 3) - 0.5) * 18 * step(0.2, 0.55, meadowW);
        // 절벽은 계단식 단층으로 깎는다 (넓은 바위턱과 수직 벽)
        if (cliffW > 0.15 && h >= 118) {
            double q = h / 5.0, fl = Math.floor(q);
            double terr = 5 * fl + 5 * step(0.8, 1.0, q - fl);
            h = h + (terr - h) * step(0.15, 0.4, cliffW);
        }
        // 야영지 바닥 평탄화
        Region camp = REGIONS[0];
        double cdx = (x - camp.cx) / 80.0, cdz = (z - camp.cz) / 66.0;
        double cd = Math.sqrt(cdx * cdx + cdz * cdz);
        double flat = 1 - step(0.55, 1.0, cd);
        if (flat > 0) h = h + (PAD - h) * flat;
        return new Terr((int) Math.floor(h), cover, main, flat > 0.5, flat);
    }


    /** 주요 탐방로와 샛길 (야영지 북문 -> 초원 -> 숲 -> 절벽 기슭, 초원 -> 잿빛 산림) */
    private static final int[][][] PATHS = {
        {{-338, 240}, {-332, 190}, {-305, 140}, {-278, 98}, {-235, 62}, {-170, 40}, {-100, 28}, {-30, 14}, {20, -20}, {55, -75}, {75, -125}, {110, -165}, {150, -215}, {182, -258}},
        {{-278, 98}, {-272, 30}, {-255, -40}, {-225, -100}, {-240, -170}, {-270, -230}, {-282, -255}},
    };

    /** 가장 가까운 탐방로까지의 거리 */
    static double pathDist(int x, int z) {
        double best = 1e9;
        for (int[][] pl : PATHS) {
            for (int i = 0; i + 1 < pl.length; i++) {
                double ax = pl[i][0], az = pl[i][1], bx = pl[i + 1][0], bz = pl[i + 1][1];
                double vx = bx - ax, vz = bz - az, wx = x - ax, wz = z - az;
                double t = clamp01((vx * wx + vz * wz) / (vx * vx + vz * vz));
                double dx = ax + vx * t - x, dz = az + vz * t - z;
                best = Math.min(best, Math.sqrt(dx * dx + dz * dz));
            }
        }
        return best;
    }

    /** 경사(이웃 칸과의 최대 높이차)로 만든 표면 블록 */
    static Material topFor(int x, int z, Terr t, int slope) {
        int h = t.h;
        String id = t.main == null ? "" : t.main.id;
        if (h < SEA - 1) {
            double n = hash(x >> 1, z >> 1, SEED + 40);
            if (h < 45) return Material.GRAVEL;
            return n < 0.05 ? Material.CLAY : Material.SAND;
        }
        if (t.pad) return Material.GRASS_BLOCK;
        if (h <= SEA + 2 && t.cover < 0.9 && slope < 5) {
            boolean sandy = id.equals("meadow") || id.equals("camp") || id.equals("coast") || id.equals("forest") || id.equals("valley");
            if (sandy) return Material.SAND;
            double r = hash(x, z, SEED + 44);
            return r < 0.45 ? Material.GRAVEL : r < 0.7 ? Material.STONE : r < 0.85 ? Material.ANDESITE : Material.COBBLESTONE;
        }
        if (h >= 210 && slope < 6) return Material.SNOW_BLOCK;
        if (slope >= 4 || ((id.equals("cliff") || id.equals("pass_e2")) && h >= 150)) {
            double n = hash(x >> 1, z >> 1, SEED + 41);
            return n < 0.18 ? Material.ANDESITE : n < 0.3 ? Material.TUFF : n < 0.35 ? Material.MOSSY_COBBLESTONE : n < 0.4 ? Material.CALCITE : Material.STONE;
        }
        double pd = pathDist(x, z);
        if (pd < 2.4) return Material.DIRT_PATH;
        if (pd < 3.4 && hash(x, z, SEED + 42) < 0.5) return Material.COARSE_DIRT;
        double n = hash(x >> 2, z >> 2, SEED + 43);
        return switch (id) {
            case "grey", "pass_w", "pass_n" -> n < 0.3 ? Material.PODZOL : n < 0.38 ? Material.COARSE_DIRT : Material.GRASS_BLOCK;
            case "forest", "valley", "pass_e" -> n < 0.12 ? Material.PODZOL : Material.GRASS_BLOCK;
            default -> Material.GRASS_BLOCK;
        };
    }

    // 길 높이 단면: 길 꼭짓점마다 지형 높이를 구하고, 이웃 꼭짓점과 높이 차를 거리의 1/3 이하로 제한한다 (완만한 오르막)
    private static double[][] profile;

    private static synchronized double[][] profile() {
        if (profile != null) return profile;
        double[][] pr = new double[PATHS.length][];
        for (int k = 0; k < PATHS.length; k++) {
            int[][] pl = PATHS[k];
            double[] hs = new double[pl.length];
            for (int i = 0; i < pl.length; i++) {
                double raw = rawTerrain(pl[i][0], pl[i][1]).h;
                if (i == 0) { hs[i] = k == 0 ? PAD : pr[0][3]; continue; }
                double d = Math.hypot(pl[i][0] - pl[i - 1][0], pl[i][1] - pl[i - 1][1]);
                double lim = d / 3.0;
                hs[i] = Math.max(hs[i - 1] - lim, Math.min(hs[i - 1] + lim, raw));
            }
            pr[k] = hs;
        }
        // 샛길은 시작을 본 길의 해당 높이에 맞춘다
        profile = pr;
        return pr;
    }

    static Terr terrain(int x, int z) {
        Terr t = rawTerrain(x, z);
        if (t.pad || t.h < SEA - 1) return t;
        double best = 1e9, bh = 0;
        double[][] pr = profile();
        for (int k = 0; k < PATHS.length; k++) {
            int[][] pl = PATHS[k];
            for (int i = 0; i + 1 < pl.length; i++) {
                double ax = pl[i][0], az = pl[i][1], bx = pl[i + 1][0], bz = pl[i + 1][1];
                double vx = bx - ax, vz = bz - az, wx = x - ax, wz = z - az;
                double u = clamp01((vx * wx + vz * wz) / (vx * vx + vz * vz));
                double dx = ax + vx * u - x, dz = az + vz * u - z;
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d < best) { best = d; bh = pr[k][i] + (pr[k][i + 1] - pr[k][i]) * u; }
            }
        }
        if (best > 11) return t;
        double wgt = 1 - step(3.5, 11, best);
        int nh = (int) Math.floor(t.h + (bh - t.h) * wgt);
        return new Terr(nh, t.cover, t.main, t.pad, t.flat);
    }

    private static final ThreadLocal<Object[]> LAST = new ThreadLocal<>();

    private static Terr terrainCached(int x, int z) {
        Object[] c = LAST.get();
        if (c != null && (int) c[0] == x && (int) c[1] == z) return (Terr) c[2];
        Terr t = terrain(x, z);
        LAST.set(new Object[] {x, z, t});
        return t;
    }

    /** 이 좌표의 지표면 높이(윗면 블록 y) */
    static int heightAt(int x, int z) {
        return terrain(x, z).h;
    }

    static Location campSpawn(World w) {
        return new Location(w, CAMP_X + 0.5, PAD + 1, CAMP_Z + 0.5);
    }

    // ---- 생성 ----
    @Override
    public void generateNoise(WorldInfo info, Random random, int chunkX, int chunkZ, ChunkData data) {
        int minY = data.getMinHeight();
        // 이웃 칸 경사를 구하려고 가장자리 한 칸 더 포함한 높이 격자 (18x18)
        Terr[][] tg = new Terr[18][18];
        for (int i = 0; i < 18; i++)
            for (int j = 0; j < 18; j++) tg[i][j] = terrain(chunkX * 16 + i - 1, chunkZ * 16 + j - 1);
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int x = chunkX * 16 + lx, z = chunkZ * 16 + lz;
                Terr t = tg[lx + 1][lz + 1];
                int h = Math.max(minY + 2, Math.min(t.h, data.getMaxHeight() - 10));
                int slope = Math.max(Math.max(Math.abs(h - tg[lx][lz + 1].h), Math.abs(h - tg[lx + 2][lz + 1].h)),
                        Math.max(Math.abs(h - tg[lx + 1][lz].h), Math.abs(h - tg[lx + 1][lz + 2].h)));
                data.setBlock(lx, minY, lz, Material.BEDROCK);
                data.setRegion(lx, minY + 1, lz, lx + 1, h - 3, lz + 1, Material.STONE);
                Material top = topFor(x, z, t, slope);
                Material under = top == Material.SAND || top == Material.GRAVEL || top == Material.CLAY ? top
                        : (slope >= 3 || top == Material.STONE || top == Material.ANDESITE || top == Material.TUFF
                           || top == Material.SNOW_BLOCK || top == Material.CALCITE || top == Material.MOSSY_COBBLESTONE) ? Material.STONE
                        : Material.DIRT;
                data.setRegion(lx, h - 3, lz, lx + 1, h, lz + 1, under);
                data.setBlock(lx, h, lz, top);
                if (h < SEA - 1) data.setRegion(lx, h + 1, lz, lx + 1, SEA, lz + 1, Material.WATER);
            }
        }
    }

    @Override
    public java.util.List<org.bukkit.generator.BlockPopulator> getDefaultPopulators(World world) {
        return java.util.List.of(new HuntPop());
    }

    @Override
    public BiomeProvider getDefaultBiomeProvider(WorldInfo info) {
        return new BiomeProvider() {
            @Override
            public Biome getBiome(WorldInfo wi, int x, int y, int z) {
                Terr t = terrainCached(x, z);
                if (t.h < SEA - 1) return t.h < 40 ? Biome.DEEP_OCEAN : Biome.OCEAN;
                if (t.h <= SEA + 1 && t.cover < 0.8 && !t.pad) return Biome.BEACH;
                return t.main != null ? biomeFor(t.main.id) : Biome.PLAINS;
            }

            @Override
            public List<Biome> getBiomes(WorldInfo wi) {
                return List.of(Biome.PLAINS, Biome.MEADOW, Biome.FOREST, Biome.TAIGA, Biome.STONY_PEAKS,
                        Biome.OCEAN, Biome.DEEP_OCEAN, Biome.BEACH);
            }
        };
    }

    @Override
    public Location getFixedSpawnLocation(World world, Random random) {
        return campSpawn(world);
    }
}
