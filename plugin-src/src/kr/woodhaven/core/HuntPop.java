package kr.woodhaven.core;

import java.util.Random;

import org.bukkit.Material;
import org.bukkit.block.data.BlockData;
import org.bukkit.generator.BlockPopulator;
import org.bukkit.generator.LimitedRegion;
import org.bukkit.generator.WorldInfo;

import static org.bukkit.Bukkit.createBlockData;

/**
 * 수렵의 섬 장식: 나무(참나무·자작·가문비), 꽃과 풀, 바위 덩어리, 해저 해초·다시마·산호.
 * 높이는 HuntGen 식에서 바로 구하므로 월드를 읽지 않는다. 한 청크의 앵커만 만들고, 이웃 청크로 넘어가는 잎은 LimitedRegion 이 받아 준다.
 */
final class HuntPop extends BlockPopulator {

    private static final BlockData OAK_LOG = createBlockData("minecraft:oak_log[axis=y]");
    private static final BlockData OAK_LEAF = createBlockData("minecraft:oak_leaves[persistent=true]");
    private static final BlockData BIRCH_LOG = createBlockData("minecraft:birch_log[axis=y]");
    private static final BlockData BIRCH_LEAF = createBlockData("minecraft:birch_leaves[persistent=true]");
    private static final BlockData SPRUCE_LOG = createBlockData("minecraft:spruce_log[axis=y]");
    private static final BlockData SPRUCE_LEAF = createBlockData("minecraft:spruce_leaves[persistent=true]");
    private static final String[] FLOWERS = {"dandelion", "poppy", "cornflower", "azure_bluet", "oxeye_daisy", "allium", "red_tulip", "white_tulip"};
    private static final String[] CORAL = {"tube_coral_block", "brain_coral_block", "bubble_coral_block", "fire_coral_block", "horn_coral_block"};
    private static final String[] FAN = {"tube_coral_fan", "brain_coral_fan", "bubble_coral_fan", "fire_coral_fan", "horn_coral_fan"};

    private static void set(LimitedRegion r, int x, int y, int z, BlockData d) {
        if (r.isInRegion(x, y, z)) r.setBlockData(x, y, z, d);
    }

    private static void set(LimitedRegion r, int x, int y, int z, String d) {
        set(r, x, y, z, createBlockData("minecraft:" + d));
    }

    @Override
    public void populate(WorldInfo info, Random unused, int cx, int cz, LimitedRegion r) {
        for (int gx = 0; gx < 4; gx++) {
            for (int gz = 0; gz < 4; gz++) {
                int x = cx * 16 + gx * 4 + (int) (HuntGen.hash(cx * 4 + gx, cz * 4 + gz, 11) * 4);
                int z = cz * 16 + gz * 4 + (int) (HuntGen.hash(cx * 4 + gx, cz * 4 + gz, 12) * 4);
                if (Math.abs(x) > 495 || Math.abs(z) > 495) continue;
                HuntGen.Terr t = HuntGen.terrain(x, z);
                if (t.pad() || t.flat() > 0.01) continue;
                boolean keep = false;
                for (int[] k : HuntGen.KEEP) if (Math.abs(x - k[0]) <= k[2] && Math.abs(z - k[1]) <= k[2]) { keep = true; break; }
                if (keep) continue;
                double roll = HuntGen.hash(x, z, 13), roll2 = HuntGen.hash(x, z, 14);
                int h = t.h();
                if (h < HuntGen.SEA - 1) {
                    water(r, x, z, h, roll, roll2);
                    continue;
                }
                if (h <= HuntGen.SEA + 2) continue; // 해변
                String id = t.main() == null ? "" : t.main().id();
                int slope = slope(x, z, h);
                double path = HuntGen.pathDist(x, z);
                if (slope >= 4 || path < 4.5) {
                    if (slope >= 4 && roll < 0.05 && h < 215) boulder(r, x, h + 1, z, roll2);
                    continue;
                }
                switch (id) {
                    case "forest", "valley", "pass_e" -> {
                        if (roll < 0.5) oak(r, x, h + 1, z, roll2, roll < 0.07);
                        else if (roll < 0.6) bush(r, x, h + 1, z);
                        else if (roll < 0.7) plant(r, x, h + 1, z, "fern");
                        else if (roll < 0.8) plant(r, x, h + 1, z, "short_grass");
                        else if (roll < 0.83) plant(r, x, h + 1, z, roll2 < 0.5 ? "brown_mushroom" : "red_mushroom");
                    }
                    case "grey", "pass_w", "pass_n" -> {
                        if (roll < 0.46) spruce(r, x, h + 1, z, roll2);
                        else if (roll < 0.52 && h < 190) boulder(r, x, h + 1, z, roll2);
                        else if (roll < 0.62) plant(r, x, h + 1, z, "fern");
                        else if (roll < 0.66) bush(r, x, h + 1, z);
                    }
                    case "cliff", "pass_e2", "east_arm" -> {
                        if (h < 140 && roll < 0.14) spruce(r, x, h + 1, z, roll2);
                        else if (h < 215 && roll < 0.05) boulder(r, x, h + 1, z, roll2);
                    }
                    case "isle" -> {
                        if (roll < 0.1) spruce(r, x, h + 1, z, roll2);
                        else if (roll < 0.22) boulder(r, x, h + 1, z, roll2);
                    }
                    case "meadow", "coast" -> {
                        // 꽃은 8x8 구역마다 한 종류로 무리 지어 핀다
                        String drift = FLOWERS[(int) (HuntGen.hash(x >> 3, z >> 3, 18) * FLOWERS.length) % FLOWERS.length];
                        String drift2 = FLOWERS[(int) (HuntGen.hash(x >> 3, z >> 3, 19) * FLOWERS.length) % FLOWERS.length];
                        if (roll < 0.05) plant(r, x, h + 1, z, "pink_petals[flower_amount=" + (1 + (int) (roll2 * 4)) + ",facing=north]");
                        else if (roll < 0.4) plant(r, x, h + 1, z, roll2 < 0.7 ? drift : drift2);
                        else if (roll < 0.52) tall(r, x, h + 1, z);
                        else if (roll < 0.9) plant(r, x, h + 1, z, "short_grass");
                    }
                    default -> { }
                }
            }
        }
    }

    private static int slope(int x, int z, int h) {
        return Math.max(Math.max(Math.abs(h - HuntGen.heightAt(x + 1, z)), Math.abs(h - HuntGen.heightAt(x - 1, z))),
                Math.max(Math.abs(h - HuntGen.heightAt(x, z + 1)), Math.abs(h - HuntGen.heightAt(x, z - 1))));
    }

    private static void plant(LimitedRegion r, int x, int y, int z, String name) {
        set(r, x, y, z, name);
    }

    private static void tall(LimitedRegion r, int x, int y, int z) {
        set(r, x, y, z, "tall_grass[half=lower]");
        set(r, x, y + 1, z, "tall_grass[half=upper]");
    }

    private static void bush(LimitedRegion r, int x, int y, int z) {
        for (int[] d : new int[][] {{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}}) set(r, x + d[0], y, z + d[1], OAK_LEAF);
        set(r, x, y + 1, z, OAK_LEAF);
    }

    private static void boulder(LimitedRegion r, int x, int y, int z, double rnd) {
        int rad = 1 + (int) (rnd * 2.5);
        BlockData[] mix = {createBlockData("minecraft:stone"), createBlockData("minecraft:cobblestone"),
                createBlockData("minecraft:mossy_cobblestone"), createBlockData("minecraft:andesite")};
        for (int dx = -rad; dx <= rad; dx++)
            for (int dy = -rad; dy <= rad; dy++)
                for (int dz = -rad; dz <= rad; dz++) {
                    if (dx * dx + dy * dy + dz * dz > rad * rad + 1 || dy + rad < 0) continue;
                    if (y + dy < y - 1) continue;
                    int k = (int) (HuntGen.hash(x + dx, z + dz + dy * 7, 15) * mix.length);
                    set(r, x + dx, y + dy + (rad - 1), z + dz, mix[k % mix.length]);
                }
    }

    private static void oak(LimitedRegion r, int x, int y, int z, double rnd, boolean big) {
        boolean birch = rnd > 0.82;
        BlockData log = birch ? BIRCH_LOG : OAK_LOG, leaf = birch ? BIRCH_LEAF : OAK_LEAF;
        int ht = (big ? 13 : 7) + (int) (rnd * 5);
        // 나무 밑이 풀/흙이어야 하고 윗칸이 비어 있어야 한다 (생성기가 만든 표면이라 별도 확인 없이 높이만 쓴다)
        for (int i = 0; i < ht; i++) {
            set(r, x, y + i, z, log);
            if (big) { set(r, x + 1, y + i, z, log); set(r, x, y + i, z + 1, log); set(r, x + 1, y + i, z + 1, log); }
        }
        int rad = big ? 5 : 3;
        for (int dy = -2; dy <= 2; dy++) {
            int rr = dy >= 1 ? rad - 1 : rad;
            if (dy == 2) rr = Math.max(1, rad - 2);
            for (int dx = -rr; dx <= rr; dx++)
                for (int dz = -rr; dz <= rr; dz++) {
                    if (Math.abs(dx) == rr && Math.abs(dz) == rr && HuntGen.hash(x + dx, z + dz + dy, 16) < 0.5) continue;
                    if (dx == 0 && dz == 0 && dy < 1) continue;
                    set(r, x + dx, y + ht - 1 + dy, z + dz, leaf);
                }
        }
    }

    private static void spruce(LimitedRegion r, int x, int y, int z, double rnd) {
        int ht = 12 + (int) (rnd * 11);
        for (int i = 0; i < ht; i++) set(r, x, y + i, z, SPRUCE_LOG);
        for (int dy = 2; dy <= ht + 1; dy++) {
            int up = ht + 1 - dy;
            int rr = up % 3 == 0 ? Math.min(4, 1 + up / 3) : Math.min(4, up / 3);
            if (dy == ht + 1) rr = 0;
            for (int dx = -rr; dx <= rr; dx++)
                for (int dz = -rr; dz <= rr; dz++) {
                    if (Math.abs(dx) + Math.abs(dz) > rr + (rr > 1 ? 1 : 0)) continue;
                    if (dx == 0 && dz == 0 && dy <= ht - 1) continue;
                    set(r, x + dx, y + dy, z + dz, SPRUCE_LEAF);
                }
        }
    }

    private static void water(LimitedRegion r, int x, int z, int h, double roll, double roll2) {
        int depth = HuntGen.SEA - 1 - h;
        if (depth < 2 || h < 24) return;
        double reef = HuntGen.fbm(x, z, HuntGen.SEED + 77, 40, 3);
        if (reef > 0.58 && depth >= 4 && depth <= 24) {
            if (roll < 0.38) { // 산호 바위
                set(r, x, h, z, CORAL[(int) (roll2 * CORAL.length) % CORAL.length]);
                if (roll < 0.14) set(r, x, h + 1, z, CORAL[(int) (roll2 * 31) % CORAL.length]);
                else if (roll < 0.26) set(r, x, h + 1, z, FAN[(int) (roll2 * 31) % FAN.length] + "[waterlogged=true]");
            } else if (roll < 0.5) set(r, x, h + 1, z, "sea_pickle[pickles=" + (1 + (int) (roll2 * 4)) + ",waterlogged=true]");
            return;
        }
        if (roll < 0.22) set(r, x, h + 1, z, "seagrass");
        else if (roll < 0.3 && depth >= 5) { // 다시마
            int len = 3 + (int) (roll2 * Math.min(10, depth - 2));
            for (int i = 1; i < len && h + i < HuntGen.SEA - 1; i++) set(r, x, h + i, z, "kelp_plant");
            set(r, x, Math.min(h + len, HuntGen.SEA - 2), z, "kelp[age=" + (int) (roll2 * 20) + "]");
        }
    }
}
